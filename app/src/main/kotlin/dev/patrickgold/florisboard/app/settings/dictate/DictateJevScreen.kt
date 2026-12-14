package dev.patrickgold.florisboard.app.settings.dictate

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.patrickgold.florisboard.app.FlorisPreferenceStore
import dev.patrickgold.florisboard.app.LocalNavController
import dev.patrickgold.florisboard.app.settings.slim.SlimButton
import dev.patrickgold.florisboard.app.settings.slim.SlimCard
import dev.patrickgold.florisboard.app.settings.slim.SlimColumns
import dev.patrickgold.florisboard.app.settings.slim.SlimGroup
import dev.patrickgold.florisboard.app.settings.slim.SlimPage
import dev.patrickgold.florisboard.app.settings.slim.SlimRowShape
import dev.patrickgold.florisboard.app.settings.slim.SlimSectionLabel
import dev.patrickgold.florisboard.app.settings.slim.SlimSwitchRow
import dev.patrickgold.florisboard.app.setup.KeyCheck
import dev.patrickgold.florisboard.app.setup.SlimSetupPlan
import dev.patrickgold.florisboard.app.setup.saveOpenRouterKey
import dev.patrickgold.florisboard.dictate.jev.DictateJev
import dev.patrickgold.florisboard.dictate.openrouter.OpenRouterSignIn
import dev.patrickgold.florisboard.dictate.openrouter.SignInFailure
import dev.patrickgold.florisboard.dictate.openrouter.SignInState
import dev.patrickgold.jetpref.datastore.model.PreferenceData
import dev.patrickgold.jetpref.datastore.model.collectAsState
import dev.patrickgold.jetpref.material.ui.JetPrefAlertDialog
import kotlinx.coroutines.launch

/** What to say when a sign-in ended without a key; shared with the setup. */
internal fun signInProblem(reason: SignInFailure): String = when (reason) {
    SignInFailure.Cancelled -> "Sign-in was cancelled."
    SignInFailure.TimedOut -> "The sign-in took too long. Try again."
    SignInFailure.NoBrowser -> "No browser could be opened. Paste a key instead."
    SignInFailure.NoConnection -> "The sign-in did not get through. Check the connection and try again."
    is SignInFailure.Refused -> "OpenRouter did not complete the sign-in (HTTP ${reason.httpCode}). Try again."
}

/** Local addition, "Smart cleanup": Jev in front of the LLM, plus the spoken cancel and send words. */
@Composable
fun DictateJevScreen() {
    val navController = LocalNavController.current
    SlimPage(
        title = "Smart cleanup",
        subtitle = "Speak freely. It tidies up before the text appears.",
        onBack = { navController.popBackStack() },
    ) {
        val prefs by FlorisPreferenceStore
        val scope = rememberCoroutineScope()
        val enabled by prefs.dictate.jevEnabled.collectAsState()
        val fillers by prefs.dictate.jevHybrid.collectAsState()
        val names by prefs.dictate.jevTermRepair.collectAsState()
        val conversation by prefs.dictate.jevConversation.collectAsState()
        val screen by prefs.dictate.jevScreenVocab.collectAsState()
        val learn by prefs.dictate.jevLearnWords.collectAsState()
        val corrections by prefs.dictate.jevLearnCorrections.collectAsState()
        val times by prefs.dictate.jevTimes.collectAsState()
        val ahead by prefs.dictate.jevCleanAhead.collectAsState()
        val accounts by prefs.dictate.providerAccounts.collectAsState()
        val jevKey by prefs.dictate.jevApiKey.collectAsState()
        val savedKey = remember(accounts, jevKey) { DictateJev.apiKey(prefs) }

        fun set(pref: PreferenceData<Boolean>, value: Boolean) {
            scope.launch { pref.set(value) }
        }

        SlimColumns(
            start = {
                ExampleCard(
                    enabled = enabled,
                    connected = savedKey.isNotEmpty(),
                    onChange = { set(prefs.dictate.jevEnabled, it) },
                )
            },
            end = {
                SlimSectionLabel("What gets fixed")
                SlimGroup {
                    SlimSwitchRow(
                        "Ums and uhs",
                        summary = "Cuts them and stutters without rewriting. Off: the AI model does it.",
                        checked = fillers,
                        enabled = enabled,
                        onCheckedChange = { set(prefs.dictate.jevHybrid, it) },
                    )
                    SlimSwitchRow(
                        "Words and names",
                        summary = "Fixes words and names it heard wrong",
                        checked = names,
                        enabled = enabled,
                        onCheckedChange = { set(prefs.dictate.jevTermRepair, it) },
                    )
                    SlimSwitchRow(
                        "Use words on screen",
                        summary = "Checks matching words and names with OpenRouter.",
                        checked = screen,
                        enabled = enabled && names,
                        onCheckedChange = { set(prefs.dictate.jevScreenVocab, it) },
                    )
                    SlimSwitchRow(
                        "Conversation context",
                        summary = "Send up to six topic terms from this window and recent dictations to OpenRouter. " +
                            "Terms stay in memory for three minutes and may carry across chats in the same window.",
                        checked = conversation,
                        enabled = enabled && names && screen,
                        onCheckedChange = {
                            if (!it) DictateJev.forgetContext()
                            set(prefs.dictate.jevConversation, it)
                        },
                    )
                    SlimSwitchRow(
                        "Learn new names",
                        summary = "A name on your screen is saved after three fixes",
                        checked = learn,
                        enabled = enabled && names && screen,
                        onCheckedChange = { set(prefs.dictate.jevLearnWords, it) },
                    )
                    SlimSwitchRow(
                        "Learn from your corrections",
                        summary = "Fix a wrong word right after the floating button types it. Jev sees that sentence.",
                        checked = corrections,
                        enabled = enabled,
                        onCheckedChange = { set(prefs.dictate.jevLearnCorrections, it) },
                    )
                    SlimSwitchRow(
                        "Afternoon times",
                        summary = "“Four thirty” becomes 16:30, unless you say a.m.",
                        checked = times,
                        enabled = enabled,
                        onCheckedChange = { set(prefs.dictate.jevTimes, it) },
                    )
                }

                SlimSectionLabel("Speed")
                SlimGroup {
                    SlimSwitchRow(
                        "Clean while you talk",
                        summary = "Ready sooner. Sends your text at each pause, even if you then cancel. " +
                            "Needs live text (not Whisper).",
                        checked = ahead,
                        enabled = enabled,
                        onCheckedChange = { set(prefs.dictate.jevCleanAhead, it) },
                    )
                }

                // These two work on the phone, with or without the rest.
                SlimSectionLabel("Voice commands")
                SlimGroup {
                    WordCommand(
                        title = "End with this to throw it away",
                        hint = "cancel, annuller",
                        enabledPref = prefs.dictate.cancelWordEnabled,
                        wordsPref = prefs.dictate.cancelWords,
                    )
                    WordCommand(
                        title = "End with this to send it",
                        summary = "The word is removed and Enter is pressed",
                        hint = "submit",
                        enabledPref = prefs.dictate.submitWordEnabled,
                        wordsPref = prefs.dictate.submitWord,
                    )
                }
            },
            endShift = (-4).dp,
            below = {
                SlimSectionLabel("AI cleanup")
                AccountCard(savedKey)
            },
        )
    }
}

/** What the cleanup does, shown on a made-up sentence, with the main switch under it. */
@Composable
private fun ColumnScope.ExampleCard(enabled: Boolean, connected: Boolean, onChange: (Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    SlimCard(modifier = Modifier.padding(top = 20.dp)) {
        Text("You say", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = colors.onSurfaceVariant)
        Text(
            "um, can we, uh, meet at four thirty",
            modifier = Modifier.padding(top = 6.dp),
            fontSize = 16.sp,
            lineHeight = 23.sp,
            color = colors.onSurfaceVariant,
        )
        Text(
            "It types",
            modifier = Modifier.padding(top = 14.dp),
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = colors.onSurfaceVariant,
        )
        Surface(
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            shape = RoundedCornerShape(16.dp),
            color = colors.primaryContainer,
            contentColor = colors.onPrimaryContainer,
        ) {
            Text(
                "Can we meet at 16:30?",
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                fontSize = 18.sp,
                lineHeight = 24.sp,
                fontWeight = FontWeight.Bold,
            )
        }
        HorizontalDivider(modifier = Modifier.padding(top = 14.dp), color = colors.outlineVariant)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .toggleable(value = enabled, role = Role.Switch, onValueChange = onChange)
                .padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Tidy up my dictation",
                modifier = Modifier.weight(1f),
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
            )
            Switch(checked = enabled, onCheckedChange = null, modifier = Modifier.padding(vertical = 8.dp))
        }
        if (enabled && !connected) {
            Text(
                "Not working yet: it needs an OpenRouter account. Connect one below.",
                modifier = Modifier.padding(top = 6.dp),
                fontSize = 14.sp,
                lineHeight = 20.sp,
                color = colors.error,
            )
        }
    }
}

/** A spoken command: its switch, and the word or words that trigger it. */
@Composable
private fun WordCommand(
    title: String,
    hint: String,
    summary: String? = null,
    enabledPref: PreferenceData<Boolean>,
    wordsPref: PreferenceData<String>,
) {
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme
    val enabled by enabledPref.collectAsState()
    // The field owns its text: reading each keystroke back from the preference would move the cursor.
    var words by rememberSaveable { mutableStateOf(wordsPref.get()) }

    Column {
        SlimSwitchRow(
            title,
            summary = summary,
            checked = enabled,
            onCheckedChange = { scope.launch { enabledPref.set(it) } },
        )
        if (enabled) {
            Surface(modifier = Modifier.fillMaxWidth(), shape = SlimRowShape, color = colors.surfaceContainer) {
                TextField(
                    value = words,
                    onValueChange = {
                        words = it
                        scope.launch { wordsPref.set(it) }
                    },
                    modifier = Modifier.fillMaxWidth().padding(start = 18.dp, end = 16.dp, bottom = 14.dp),
                    singleLine = true,
                    placeholder = { Text(hint) },
                    shape = RoundedCornerShape(14.dp),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = colors.surfaceContainerHighest,
                        unfocusedContainerColor = colors.surfaceContainerHighest,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                    ),
                )
            }
        }
    }
}

/** The OpenRouter account the online fixes run on: sign in, or paste a key. */
@Composable
private fun ColumnScope.AccountCard(savedKey: String) {
    val prefs by FlorisPreferenceStore
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme
    val signIn by OpenRouterSignIn.state.collectAsState()
    var pasting by remember { mutableStateOf(false) }

    // The outcome stays until the screen is left.
    DisposableEffect(Unit) { onDispose { OpenRouterSignIn.dismiss() } }

    SlimCard {
        Text(
            "Everything under “What gets fixed” runs online with your own OpenRouter account. Your text " +
                "is sent there. Voice commands work without it.",
            fontSize = 15.sp,
            lineHeight = 22.sp,
        )
        val status = when (val current = signIn) {
            is SignInState.Waiting -> "Waiting for the browser."
            SignInState.Finishing -> "Checking…"
            is SignInState.Failed -> signInProblem(current.reason)
            is SignInState.Done ->
                if (current.check == KeyCheck.NoCredit) "Signed in. The account has no credit."
                else if (current.check == KeyCheck.Ok) "Signed in."
                else "Signed in. The test request did not get through."
            SignInState.Idle ->
                if (savedKey.isEmpty()) null else "Connected. Key saved: ${SlimSetupPlan.maskKey(savedKey)}"
        }
        if (status != null) {
            Text(
                status,
                modifier = Modifier.padding(top = 10.dp),
                fontSize = 15.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (signIn is SignInState.Failed) colors.error else colors.onSurface,
            )
        }
        val waiting = signIn is SignInState.Waiting
        SlimButton(
            when {
                waiting -> "Cancel sign-in"
                savedKey.isNotEmpty() -> "Sign in again"
                else -> "Sign in with OpenRouter"
            },
            onClick = { if (waiting) OpenRouterSignIn.cancel() else OpenRouterSignIn.start(context) },
            modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
            quiet = waiting || savedKey.isNotEmpty(),
            enabled = signIn != SignInState.Finishing,
        )
        TextButton(
            onClick = {
                OpenRouterSignIn.cancel()
                pasting = true
            },
            modifier = Modifier.padding(top = 4.dp).align(Alignment.CenterHorizontally),
        ) { Text(if (savedKey.isEmpty()) "Paste a key instead" else "Change the key") }
    }

    if (pasting) {
        // Never saved state: a key does not belong in the instance state.
        var key by remember { mutableStateOf("") }
        JetPrefAlertDialog(
            title = "OpenRouter key",
            confirmLabel = "Save",
            onConfirm = {
                val entered = key.trim()
                if (entered.isNotEmpty()) scope.launch { saveOpenRouterKey(entered) }
                pasting = false
            },
            neutralLabel = if (savedKey.isEmpty()) null else "Remove key",
            onNeutral = {
                scope.launch {
                    prefs.dictate.jevApiKey.set("")
                    val updated = prefs.dictate.providerAccounts.get().edit("openrouter") { it.copy(apiKey = "") }
                    prefs.dictate.providerAccounts.set(updated)
                }
                pasting = false
            },
            dismissLabel = "Cancel",
            onDismiss = { pasting = false },
        ) {
            TextField(
                value = key,
                onValueChange = { key = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                placeholder = { Text("sk-or-…") },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            )
        }
    }
}
