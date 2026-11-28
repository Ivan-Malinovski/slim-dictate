package dev.patrickgold.florisboard.app.settings.dictate

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Login
import androidx.compose.material.icons.filled.Spellcheck
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import dev.patrickgold.florisboard.app.FlorisPreferenceStore
import dev.patrickgold.florisboard.app.setup.KeyCheck
import dev.patrickgold.florisboard.app.setup.SlimSetupPlan
import dev.patrickgold.florisboard.dictate.jev.DictateJev
import dev.patrickgold.florisboard.dictate.openrouter.OpenRouterSignIn
import dev.patrickgold.florisboard.dictate.openrouter.SignInFailure
import dev.patrickgold.florisboard.dictate.openrouter.SignInState
import dev.patrickgold.florisboard.lib.compose.FlorisScreen
import dev.patrickgold.jetpref.datastore.model.collectAsState
import dev.patrickgold.jetpref.datastore.ui.Preference
import dev.patrickgold.jetpref.datastore.ui.PreferenceGroup
import dev.patrickgold.jetpref.datastore.ui.SwitchPreference

/** What to say when a sign-in ended without a key; shared with the setup. */
internal fun signInProblem(reason: SignInFailure): String = when (reason) {
    SignInFailure.Cancelled -> "Sign-in was cancelled."
    SignInFailure.TimedOut -> "The sign-in took too long. Try again."
    SignInFailure.NoBrowser -> "No browser could be opened. Paste a key instead."
    SignInFailure.NoConnection -> "The sign-in did not get through. Check the connection and try again."
    is SignInFailure.Refused -> "OpenRouter did not complete the sign-in (HTTP ${reason.httpCode}). Try again."
}

/** Local addition: Jev in front of the LLM, plus the spoken cancel/submit words. */
@Composable
fun DictateJevScreen() = FlorisScreen {
    title = "Jev & spoken words"
    previewFieldVisible = false
    iconSpaceReserved = true

    val prefs by FlorisPreferenceStore

    content {
        val context = LocalContext.current
        // Grouped by what it does, summaries short enough to read in full.
        PreferenceGroup(title = "Cleanup") {
            SwitchPreference(
                prefs.dictate.jevEnabled,
                icon = Icons.Default.Tune,
                title = "Jev gate",
                summary = "Ask Jev first; the LLM only runs if something is still wrong.",
            )
            SwitchPreference(
                prefs.dictate.jevHybrid,
                icon = Icons.Default.AutoFixHigh,
                title = "Remove fillers",
                summary = "Delete um, uh and stutters. No rewriting.",
                enabledIf = { prefs.dictate.jevEnabled isEqualTo true },
            )
            SwitchPreference(
                prefs.dictate.jevTimes,
                icon = Icons.Default.AccessTime,
                title = "Clock times default to PM",
                summary = "4.30 becomes 16:30. An explicit a.m. or p.m. is kept.",
                enabledIf = { prefs.dictate.jevEnabled isEqualTo true },
            )
        }
        PreferenceGroup(title = "Names") {
            SwitchPreference(
                prefs.dictate.jevTermRepair,
                icon = Icons.Default.Spellcheck,
                title = "Fix misheard names",
                summary = "Match near-misses against your custom words.",
                enabledIf = { prefs.dictate.jevEnabled isEqualTo true },
            )
            SwitchPreference(
                prefs.dictate.jevScreenVocab,
                icon = Icons.Default.Visibility,
                title = "Use names on screen",
                summary = "Names you can see help the fix. Matching stays on the phone.",
                enabledIf = { prefs.dictate.jevEnabled isEqualTo true && prefs.dictate.jevTermRepair isEqualTo true },
            )
            SwitchPreference(
                prefs.dictate.jevLearnWords,
                icon = Icons.Default.School,
                title = "Learn from the screen",
                summary = "A name corrected three times joins your custom words.",
                enabledIf = { prefs.dictate.jevScreenVocab isEqualTo true },
            )
        }
        PreferenceGroup(title = "Spoken words") {
            SwitchPreference(
                prefs.dictate.cancelWordEnabled,
                icon = Icons.Default.Cancel,
                title = "Cancel word",
                summary = "Ending a dictation with it throws the dictation away.",
            )
            TextInputPreference(
                pref = prefs.dictate.cancelWords,
                icon = Icons.Default.Cancel,
                title = "Cancel words",
                placeholder = "cancel, annuller",
                keyboardType = KeyboardType.Text,
                enabledIf = { prefs.dictate.cancelWordEnabled isEqualTo true },
            )
            SwitchPreference(
                prefs.dictate.submitWordEnabled,
                icon = Icons.Default.Send,
                title = "Submit word",
                summary = "Ending a dictation with it removes it and presses Enter.",
            )
            TextInputPreference(
                pref = prefs.dictate.submitWord,
                icon = Icons.Default.Send,
                title = "Submit words",
                placeholder = "submit",
                keyboardType = KeyboardType.Text,
                enabledIf = { prefs.dictate.submitWordEnabled isEqualTo true },
            )
        }
        PreferenceGroup(title = "Connection") {
            val signIn by OpenRouterSignIn.state.collectAsState()
            val accounts by prefs.dictate.providerAccounts.collectAsState()
            val jevKey by prefs.dictate.jevApiKey.collectAsState()
            val savedKey = remember(accounts, jevKey) { DictateJev.apiKey(prefs) }
            Preference(
                icon = Icons.Default.Login,
                title = "Sign in with OpenRouter",
                summary = when (val current = signIn) {
                    is SignInState.Waiting -> "Waiting for the browser. Tap to cancel."
                    SignInState.Finishing -> "Checking…"
                    is SignInState.Failed -> signInProblem(current.reason)
                    is SignInState.Done ->
                        if (current.check == KeyCheck.NoCredit) "Signed in. The account has no credit."
                        else if (current.check == KeyCheck.Ok) "Signed in."
                        else "Signed in. The test request did not get through."
                    SignInState.Idle ->
                        if (savedKey.isEmpty()) "No key to copy."
                        else "Key saved: ${SlimSetupPlan.maskKey(savedKey)}. Signing in replaces it."
                },
                onClick = {
                    when (signIn) {
                        is SignInState.Waiting -> OpenRouterSignIn.cancel()
                        SignInState.Finishing -> Unit
                        else -> OpenRouterSignIn.start(context)
                    }
                },
            )
            // The outcome stays until the screen is left.
            DisposableEffect(Unit) { onDispose { OpenRouterSignIn.dismiss() } }
            TextInputPreference(
                pref = prefs.dictate.jevApiKey,
                icon = Icons.Default.Key,
                title = "Jev API key (OpenRouter)",
                placeholder = "sk-or-…",
                isSecret = true,
                notSetSummary = "Not set: using the OpenRouter account's key",
            )
        }
    }
}
