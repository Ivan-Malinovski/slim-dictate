// Added for Slim Dictate (see README.md).
// What the setup steps and Home's "Finish setup" card read from, and write to, the phone.

package dev.patrickgold.florisboard.app.setup

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.patrickgold.florisboard.app.FlorisPreferenceModel
import dev.patrickgold.florisboard.app.FlorisPreferenceStore
import dev.patrickgold.florisboard.app.settings.dictate.isOverlayServiceEnabled
import dev.patrickgold.florisboard.dictate.jev.JevClient
import dev.patrickgold.florisboard.dictate.jev.JevHttpException
import dev.patrickgold.florisboard.dictate.jev.JevQuestion
import dev.patrickgold.florisboard.dictate.overlay.DictateAccessibilityService
import dev.patrickgold.florisboard.dictate.provider.LocalModelManager
import dev.patrickgold.florisboard.dictate.provider.LocalModelSpec
import dev.patrickgold.florisboard.dictate.provider.ProviderRegistry
import dev.patrickgold.jetpref.datastore.model.collectAsState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

private const val POLL_MS = 500L

/** Polls before an enabled service that has not connected counts as stalled (two seconds). */
private const val STALL_POLLS = 4

private const val KEY_TEST_TIMEOUT_MS = 10_000L

fun hasPermission(context: Context, permission: String): Boolean =
    ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

fun hasMic(context: Context): Boolean = hasPermission(context, Manifest.permission.RECORD_AUDIO)

/** Android 12 and earlier show notifications without asking. */
fun hasNotifications(context: Context): Boolean =
    Build.VERSION.SDK_INT < 33 || hasPermission(context, Manifest.permission.POST_NOTIFICATIONS)

/** Whether the chosen transcription provider can work: a key where it needs one, a downloaded model on-device. */
fun transcriptionReady(context: Context, prefs: FlorisPreferenceModel): Boolean = isProviderConfigured(
    accounts = prefs.dictate.providerAccounts.get(),
    providerId = prefs.dictate.transcriptionProviderId.get(),
    isModelInstalled = { LocalModelManager.isInstalled(context, it) },
)

/** Android hides other apps unless the manifest asks for them; its launcher query covers a keyboard app. */
fun isSwiftKeyInstalled(context: Context): Boolean =
    listOf("com.touchtype.swiftkey", "com.touchtype.swiftkey.beta").any { name ->
        runCatching { context.packageManager.getPackageInfo(name, 0) }.isSuccess
    }

/**
 * Asked once at app start. A phone that already has everything is marked as set up, so that updating the app
 * does not walk anybody through steps they have taken.
 */
suspend fun claimStartSetup(context: Context, prefs: FlorisPreferenceModel): Boolean {
    val done = prefs.internal.slimSetupDone.get()
    if (done) return false
    val nothingMissing = transcriptionReady(context, prefs) && hasMic(context) && isOverlayServiceEnabled(context)
    val opens = SlimSetupPlan.opensAtStart(done, prefs.internal.slimSetupStep.get(), nothingMissing)
    if (!opens) prefs.internal.slimSetupDone.set(true)
    return opens
}

/** The on-device model chosen in the setup, which takes over as soon as it is on disk. */
object SlimModelChoice {
    /** Held in memory like the download it waits for: both end with the process. */
    @Volatile
    var pending: String? = null

    /** Called for every finished download. Only the model asked for in the setup changes anything. */
    suspend fun applyPending(spec: LocalModelSpec) {
        if (pending != spec.id) return
        use(spec)
    }

    /** Transcribe on the phone with [spec] from now on. */
    suspend fun use(spec: LocalModelSpec) {
        val prefs by FlorisPreferenceStore
        val local = ProviderRegistry.LOCAL.id
        prefs.dictate.providerAccounts.set(
            prefs.dictate.providerAccounts.get().edit(local) {
                if (spec.isStreaming) it.copy(realtimeModel = spec.id) else it.copy(transcriptionModel = spec.id)
            },
        )
        prefs.dictate.transcriptionProviderId.set(local)
        pending = null
    }
}

/** Stores an OpenRouter key, pasted or from signing in, and switches on what uses it. */
suspend fun saveOpenRouterKey(key: String) {
    val prefs by FlorisPreferenceStore
    val dictate = prefs.dictate
    val updated = dictate.providerAccounts.get().edit("openrouter") { it.copy(apiKey = key) }
    dictate.providerAccounts.set(updated)
    // A key set on the Jev screen would win over this one; the key entered last is the one meant.
    dictate.jevApiKey.set("")
    dictate.jevEnabled.set(true)
    // The rewording default asks for an OpenAI key. Without one, rewording uses this key.
    if (dictate.rewordingProviderId.get() == "openai" && updated["openai"]?.apiKey.isNullOrBlank()) {
        dictate.rewordingProviderId.set("openrouter")
    }
}

/** One tiny request with made-up text. It proves the key, the account's credit and the endpoint at once. */
suspend fun checkOpenRouterKey(key: String): KeyCheck = try {
    JevClient(key).decide(
        state = mapOf("text" to "Hello there."),
        questions = mapOf("greeting" to JevQuestion("Is the text a greeting?", "It greets.", "It does not greet.")),
        timeoutMs = KEY_TEST_TIMEOUT_MS,
    )
    KeyCheck.Ok
} catch (e: CancellationException) {
    throw e
} catch (e: JevHttpException) {
    SlimSetupPlan.keyCheck(e.code)
} catch (e: Exception) {
    SlimSetupPlan.keyCheck(null)
}

data class SlimStatus(val modelReady: Boolean, val micGranted: Boolean, val service: ServiceStatus) {
    val missing: List<SlimMissing> get() = SlimSetupPlan.missing(modelReady, micGranted, service)
}

/**
 * The live state of everything dictation needs. Polled while the screen is in front, because Android tells an
 * app neither that a permission changed nor that its accessibility service connected.
 */
@Composable
fun rememberSlimStatus(): SlimStatus {
    val context = LocalContext.current
    val prefs by FlorisPreferenceStore
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val accounts by prefs.dictate.providerAccounts.collectAsState()
    val providerId by prefs.dictate.transcriptionProviderId.collectAsState()

    fun service(polls: Int) = SlimSetupPlan.serviceStatus(
        enabled = isOverlayServiceEnabled(context),
        running = DictateAccessibilityService.isRunning,
        waitedLongEnough = polls >= STALL_POLLS,
    )

    var status by remember { mutableStateOf(SlimStatus(transcriptionReady(context, prefs), hasMic(context), service(0))) }
    LaunchedEffect(lifecycle, accounts, providerId) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var polls = 0
            // A service already known to be stalled stays so across a restart of this loop.
            if (status.service == ServiceStatus.Stalled) polls = STALL_POLLS
            while (true) {
                status = SlimStatus(transcriptionReady(context, prefs), hasMic(context), service(polls))
                polls = if (isOverlayServiceEnabled(context) && !DictateAccessibilityService.isRunning) polls + 1 else 0
                delay(POLL_MS)
            }
        }
    }
    return status
}
