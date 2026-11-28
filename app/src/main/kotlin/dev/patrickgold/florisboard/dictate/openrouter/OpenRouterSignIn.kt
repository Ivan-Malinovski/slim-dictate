// Added for Slim Dictate (see README.md).
// One sign-in at a time, kept outside any screen: it goes on while the browser is in front, and saves the key
// even if the screen that started it is gone.

package dev.patrickgold.florisboard.dictate.openrouter

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import androidx.core.net.toUri
import dev.patrickgold.florisboard.app.FlorisAppActivity
import dev.patrickgold.florisboard.app.setup.KeyCheck
import dev.patrickgold.florisboard.app.setup.checkOpenRouterKey
import dev.patrickgold.florisboard.app.setup.saveOpenRouterKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException

sealed interface SignInState {
    data object Idle : SignInState

    /** The browser has the sign-in page. */
    data class Waiting(val url: String) : SignInState

    /** Approved; fetching and testing the key. */
    data object Finishing : SignInState

    /** The key is saved. [check] says whether a test request with it worked. */
    data class Done(val check: KeyCheck) : SignInState

    data class Failed(val reason: SignInFailure) : SignInState
}

sealed interface SignInFailure {
    data object Cancelled : SignInFailure
    data object TimedOut : SignInFailure
    data object NoBrowser : SignInFailure
    data object NoConnection : SignInFailure
    data class Refused(val httpCode: Int) : SignInFailure
}

object OpenRouterSignIn {
    private const val TAG = "OpenRouterSignIn"

    /** Long enough to create an account on the way. */
    private const val WAIT_MS = 15 * 60_000L
    private const val RETRY_MS = 1_500L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null
    private var listening: LoopbackCallback? = null
    private val mutable = MutableStateFlow<SignInState>(SignInState.Idle)
    val state: StateFlow<SignInState> = mutable.asStateFlow()

    /** Starts over, whatever an earlier sign-in was doing. [activity] only opens the browser. */
    fun start(activity: Context) {
        val app = activity.applicationContext
        // Frees the port at once, so the new sign-in can have it.
        cancel()
        val oauth = OpenRouterOAuth()
        val pkce = Pkce.create()
        val token = randomToken()
        job = scope.launch {
            var callback: LoopbackCallback? = null
            try {
                // Sockets stay off the main thread.
                val port = withContext(Dispatchers.IO) { LoopbackCallback.open().also { callback = it }.port }
                val server = checkNotNull(callback)
                listening = server
                val url = oauth.authUrl(port, pkce, token)
                if (!openBrowser(activity, url)) {
                    fail(SignInFailure.NoBrowser)
                    return@launch
                }
                mutable.value = SignInState.Waiting(url)
                // Never the address, the code or the key.
                Log.i(TAG, "waiting for the browser")
                val answer = withTimeoutOrNull(WAIT_MS) { Answer(server.await(token)) }
                when {
                    answer == null -> fail(SignInFailure.TimedOut)
                    answer.code == null -> {
                        returnToApp(app)
                        fail(SignInFailure.Cancelled)
                    }
                    else -> {
                        mutable.value = SignInState.Finishing
                        returnToApp(app)
                        finish(oauth, answer.code, pkce)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: OpenRouterAuthException) {
                fail(SignInFailure.Refused(e.code))
            } catch (e: Exception) {
                Log.w(TAG, "sign-in error: ${e.javaClass.simpleName}")
                fail(SignInFailure.NoConnection)
            } finally {
                callback?.close()
            }
        }
    }

    /** Shows the sign-in page again, for a tab that was closed. */
    fun reopen(activity: Context) {
        val waiting = mutable.value as? SignInState.Waiting ?: return
        if (!openBrowser(activity, waiting.url)) {
            cancel()
            fail(SignInFailure.NoBrowser)
        }
    }

    fun cancel() {
        job?.cancel()
        job = null
        listening?.close()
        listening = null
        mutable.value = SignInState.Idle
    }

    /** Forgets a finished sign-in once its outcome has been shown. */
    fun dismiss() {
        val current = mutable.value
        if (current is SignInState.Done || current is SignInState.Failed) mutable.value = SignInState.Idle
    }

    /** Tells a refusal (no code) apart from no answer in time. */
    private class Answer(val code: String?)

    private suspend fun finish(oauth: OpenRouterOAuth, code: String, pkce: Pkce) {
        val key = try {
            oauth.exchange(code, pkce)
        } catch (e: OpenRouterAuthException) {
            throw e
        } catch (e: IOException) {
            // The network can need a moment when the app has just come back to the front.
            delay(RETRY_MS)
            oauth.exchange(code, pkce)
        }
        // All of the settings or none: a cancel must not leave half of them behind.
        withContext(NonCancellable) { saveOpenRouterKey(key) }
        currentCoroutineContext().ensureActive()
        val check = checkOpenRouterKey(key)
        Log.i(TAG, "signed in, key test ${check.javaClass.simpleName}")
        mutable.value = SignInState.Done(check)
    }

    private fun fail(reason: SignInFailure) {
        Log.i(TAG, "sign-in ended: $reason")
        mutable.value = SignInState.Failed(reason)
    }

    /**
     * Opens [url] as a browser tab on top of the app (a "custom tab"; the empty session extra asks for one
     * without the support library). A browser that knows no such tabs opens it the ordinary way.
     */
    private fun openBrowser(activity: Context, url: String): Boolean {
        val intent = Intent(Intent.ACTION_VIEW, url.toUri())
            .putExtras(Bundle().apply { putBinder("android.support.customtabs.extra.SESSION", null) })
        if (activity !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            activity.startActivity(intent)
            true
        } catch (e: ActivityNotFoundException) {
            false
        }
    }

    /**
     * Brings the app back over the browser tab. Android may refuse a start from the background; the page the
     * browser shows then says to go back.
     */
    private fun returnToApp(app: Context) {
        runCatching {
            app.startActivity(Intent(app, FlorisAppActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}
