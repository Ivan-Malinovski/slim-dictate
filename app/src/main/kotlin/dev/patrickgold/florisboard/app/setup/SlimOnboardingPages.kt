// Added for Slim Dictate (see README.md).
// The seven setup pages. A page only offers to go on as "done" when its step really works.

package dev.patrickgold.florisboard.app.setup

import android.Manifest
import android.app.Activity
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Accessibility
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.net.toUri
import androidx.core.os.ConfigurationCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.patrickgold.florisboard.app.FlorisPreferenceStore
import dev.patrickgold.florisboard.app.LocalNavController
import dev.patrickgold.florisboard.app.Routes
import dev.patrickgold.florisboard.app.settings.dictate.modelLanguagesAndSize
import dev.patrickgold.florisboard.app.settings.dictate.modelSizeLabel
import dev.patrickgold.florisboard.app.settings.dictate.openAccessibilitySettings
import dev.patrickgold.florisboard.app.settings.dictate.signInProblem
import dev.patrickgold.florisboard.dictate.data.prompts.CustomWordList
import dev.patrickgold.florisboard.dictate.jev.DictateJev
import dev.patrickgold.florisboard.dictate.openrouter.OpenRouterOAuth
import dev.patrickgold.florisboard.dictate.openrouter.OpenRouterSignIn
import dev.patrickgold.florisboard.dictate.openrouter.SignInState
import dev.patrickgold.florisboard.dictate.provider.LocalModelCatalog
import dev.patrickgold.florisboard.dictate.provider.LocalModelDownloads
import dev.patrickgold.florisboard.dictate.provider.LocalModelManager
import dev.patrickgold.florisboard.dictate.provider.LocalModelSpec
import dev.patrickgold.florisboard.dictate.provider.ProviderRegistry
import dev.patrickgold.florisboard.dictate.ui.DictateWaveform
import dev.patrickgold.florisboard.lib.util.launchUrl
import dev.patrickgold.jetpref.datastore.model.PreferenceData
import dev.patrickgold.jetpref.datastore.model.collectAsState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

private const val OPENROUTER = "openrouter"
private const val OPENROUTER_KEYS_URL = "https://openrouter.ai/settings/keys"

// --- 1. Welcome ---

@Composable
internal fun WelcomePage(nav: SlimNav) {
    SlimPage(
        title = "Speak instead of typing",
        subtitle = "Slim Dictate puts your words into the text field of any app.",
        primary = "Get started",
        onPrimary = nav.next,
        secondary = "Skip setup",
        onSecondary = nav.close,
    ) {
        Spacer(Modifier.height(8.dp))
        PillDemo()
        Spacer(Modifier.height(8.dp))
        Text(
            "Setup takes a few minutes. Most of it is one download.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** A made-up message field with the pill next to it, played in a loop: tap, speak, the words appear. */
@Composable
private fun PillDemo() {
    val words = remember { "Running ten minutes late. Save me a seat!".split(' ') }
    var listening by remember { mutableStateOf(false) }
    var shown by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            shown = 0
            listening = false
            delay(1_100)
            listening = true
            delay(2_200)
            listening = false
            delay(350)
            for (count in 1..words.size) {
                shown = count
                delay(90)
            }
            delay(2_600)
        }
    }
    val colors = MaterialTheme.colorScheme
    Card(
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(containerColor = colors.surfaceContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.End) {
            Surface(
                shape = RoundedCornerShape(50),
                color = if (listening) colors.primaryContainer else colors.primary,
                contentColor = if (listening) colors.onPrimaryContainer else colors.onPrimary,
                modifier = Modifier.size(width = if (listening) 132.dp else 52.dp, height = 52.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (listening) {
                        DictateWaveform(Modifier.padding(horizontal = 16.dp).fillMaxWidth().height(26.dp))
                    } else {
                        Icon(Icons.Default.Mic, contentDescription = null)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = colors.surface,
                modifier = Modifier.fillMaxWidth().heightIn(min = 76.dp),
            ) {
                Text(
                    text = if (shown == 0) "Message" else words.take(shown).joinToString(" "),
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (shown == 0) colors.onSurfaceVariant else colors.onSurface,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }
    }
}

// --- 2. Speech model ---

/** The phone's first language, as the best guess at what will be spoken. */
private fun phoneLanguage(context: Context): String =
    ConfigurationCompat.getLocales(context.resources.configuration)[0]?.language
        ?: Locale.getDefault().language

/** One line that tells the offered models apart. */
private fun modelNote(spec: LocalModelSpec): String? = when (spec.id) {
    LocalModelCatalog.FLUID_SPEECH_PRO.id -> "Fewer errors, a little slower"
    LocalModelCatalog.PARAKEET_ULTRA.id -> "A little faster and smaller"
    else -> null
}

@Composable
internal fun ModelPage(nav: SlimNav) {
    val context = LocalContext.current
    val prefs by FlorisPreferenceStore
    val scope = rememberCoroutineScope()
    val navController = LocalNavController.current
    val accounts by prefs.dictate.providerAccounts.collectAsState()
    val providerId by prefs.dictate.transcriptionProviderId.collectAsState()
    val downloads by LocalModelDownloads.state.collectAsState()
    val installedTick by LocalModelDownloads.installedTick.collectAsState()

    val onDevice = providerId == ProviderRegistry.LOCAL.id
    val chosenLocalId = accounts.getOrEmpty(ProviderRegistry.LOCAL.id).transcriptionModel
        .ifBlank { ProviderRegistry.LOCAL.defaultTranscriptionModel.orEmpty() }
    val activeId = chosenLocalId.takeIf { onDevice && LocalModelManager.isInstalled(context, it) }
    val picks = remember { SlimSetupPlan.modelPicks(phoneLanguage(context)) }
    // A model chosen elsewhere is listed too, so that it shows as the one in use.
    val shown = (picks + listOfNotNull(activeId?.let { LocalModelCatalog.byId(it) })).distinctBy { it.id }
    val installed = remember(installedTick, shown.map { it.id }) {
        shown.filter { LocalModelManager.isInstalled(context, it.id) }.map { it.id }.toSet()
    }

    var selectedId by rememberSaveable {
        mutableStateOf(activeId ?: SlimModelChoice.pending ?: picks.first().id)
    }
    val selected = shown.firstOrNull { it.id == selectedId } ?: picks.first()
    val download = downloads[selected.id]
    val downloading = download != null && download.error == null
    val cloudName = if (!onDevice && transcriptionReady(context, prefs)) {
        ProviderRegistry.byId(providerId)?.displayName ?: "your own server"
    } else {
        null
    }

    SlimPage(
        icon = Icons.Default.Download,
        title = "Choose a speech model",
        subtitle = "It turns your voice into text on this phone. Your audio stays here.",
        primary = when {
            downloading -> nav.continueLabel()
            selected.id == activeId -> nav.continueLabel()
            selected.id in installed -> "Use this model"
            else -> "Download · ${modelSizeLabel(selected.totalBytes)}"
        },
        onPrimary = {
            when {
                downloading -> {
                    SlimModelChoice.pending = selected.id
                    nav.next()
                }
                selected.id == activeId -> nav.next()
                selected.id in installed -> scope.launch {
                    SlimModelChoice.use(selected)
                    nav.next()
                }
                else -> {
                    SlimModelChoice.pending = selected.id
                    LocalModelDownloads.clearError(selected.id)
                    LocalModelDownloads.start(context, selected)
                    nav.next()
                }
            }
        },
        secondary = when {
            downloading || selected.id == activeId -> null
            cloudName != null -> "Keep $cloudName"
            else -> "Skip for now"
        },
        onSecondary = nav.next,
    ) {
        shown.forEach { spec ->
            ModelChoiceCard(
                spec = spec,
                recommended = spec.id == picks.first().id,
                selected = spec.id == selected.id,
                status = when {
                    spec.id == activeId -> "In use"
                    spec.id in installed -> "Downloaded"
                    else -> null
                },
                percent = downloads[spec.id]?.takeIf { it.error == null }?.percent,
                failed = downloads[spec.id]?.error != null,
                onClick = {
                    selectedId = spec.id
                    // While something downloads, the tapped model is the one that takes over afterwards.
                    if (downloads[spec.id]?.error == null && spec.id in downloads) SlimModelChoice.pending = spec.id
                },
            )
        }
        if (selected.id !in installed && !downloading) {
            Text(
                "Use Wi-Fi if you can. The download goes on while you finish the setup.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (cloudName != null) {
            CheckRow("$cloudName is set up and in use now.")
        }
        TextButton(onClick = {
            SlimModelChoice.pending = null
            navController.navigate(Routes.Settings.DictateProviders)
        }) {
            Text("Other models or cloud providers")
        }
    }
}

@Composable
private fun ModelChoiceCard(
    spec: LocalModelSpec,
    recommended: Boolean,
    selected: Boolean,
    status: String?,
    percent: Int?,
    failed: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (selected) colors.secondaryContainer else colors.surfaceContainer,
        ),
        border = if (selected) BorderStroke(2.dp, colors.primary) else null,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
                .padding(12.dp),
        ) {
            RadioButton(selected = selected, onClick = null, modifier = Modifier.padding(top = 2.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                if (recommended) {
                    Surface(shape = CircleShape, color = colors.primary, contentColor = colors.onPrimary) {
                        Text(
                            "Recommended",
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                }
                Text(spec.displayName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                modelNote(spec)?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                Text(
                    modelLanguagesAndSize(spec),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
                when {
                    percent != null -> {
                        Spacer(Modifier.height(8.dp))
                        LinearProgressIndicator(progress = { percent / 100f }, modifier = Modifier.fillMaxWidth())
                        Text("Downloading · $percent %", style = MaterialTheme.typography.bodySmall)
                    }
                    failed -> Text(
                        "The download failed. Check the connection and try again.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.error,
                    )
                    status != null -> Text(
                        status,
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.primary,
                    )
                }
            }
        }
    }
}

// --- 3. Microphone ---

@Composable
internal fun MicrophonePage(nav: SlimNav) {
    val context = LocalContext.current
    val prefs by FlorisPreferenceStore
    val scope = rememberCoroutineScope()
    var micGranted by remember { mutableStateOf(hasMic(context)) }
    var notificationsGranted by remember { mutableStateOf(hasNotifications(context)) }
    // Android stops showing its dialog after the second "no"; from then on only app settings can change it.
    var blocked by rememberSaveable { mutableStateOf(false) }
    OnResume {
        micGranted = hasMic(context)
        notificationsGranted = hasNotifications(context)
    }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        micGranted = hasMic(context)
        notificationsGranted = hasNotifications(context)
        val activity = context as? Activity
        blocked = !micGranted && activity != null &&
            !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= 33 && Manifest.permission.POST_NOTIFICATIONS in result) {
            scope.launch {
                prefs.internal.notificationPermissionState.set(
                    if (notificationsGranted) NotificationPermissionState.GRANTED else NotificationPermissionState.DENIED,
                )
            }
        }
    }

    fun ask() {
        val wanted = buildList {
            add(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        }
        launcher.launch(wanted.toTypedArray())
    }

    SlimPage(
        icon = Icons.Default.Mic,
        title = "Allow the microphone",
        subtitle = "Slim Dictate records only while you dictate.",
        primary = when {
            micGranted -> nav.continueLabel()
            blocked -> "Open app settings"
            else -> "Allow access"
        },
        onPrimary = {
            when {
                micGranted -> nav.next()
                blocked -> openAppInfo(context)
                else -> ask()
            }
        },
        secondary = if (micGranted) null else "Skip for now",
        onSecondary = nav.next,
    ) {
        PermissionRow(Icons.Default.Mic, "Microphone", "To hear you. Required.", micGranted)
        PermissionRow(
            Icons.Default.Notifications,
            "Notifications",
            "Shows download progress and recording status. Optional.",
            notificationsGranted,
        )
        if (blocked && !micGranted) {
            Note("Android no longer asks. In app settings, open Permissions → Microphone and allow it.")
        }
        if (micGranted && !notificationsGranted) {
            TextButton(onClick = {
                val activity = context as? Activity
                if (Build.VERSION.SDK_INT >= 33 && activity != null &&
                    prefs.internal.notificationPermissionState.get() == NotificationPermissionState.DENIED &&
                    !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.POST_NOTIFICATIONS)
                ) {
                    openAppInfo(context)
                } else {
                    ask()
                }
            }) {
                Text("Allow notifications")
            }
        }
    }
}

// --- 4. Accessibility ---

@Composable
internal fun AccessibilityPage(nav: SlimNav) {
    val context = LocalContext.current
    val prefs by FlorisPreferenceStore
    val scope = rememberCoroutineScope()
    val status = rememberSlimStatus()
    val pillOn by prefs.dictate.floatingButtonEnabled.collectAsState()
    var openedSettings by rememberSaveable { mutableStateOf(false) }
    var helpWanted by rememberSaveable { mutableStateOf(false) }
    val running = status.service == ServiceStatus.Running

    // Turning the service on during the setup is asking for the pill. A rerun leaves the user's choice alone, and
    // so does coming back to this page after switching the pill off.
    LaunchedEffect(running) {
        if (!running) return@LaunchedEffect
        val firstTime = nav.claimPillOffer()
        if (openedSettings || (nav.firstRun && firstTime)) {
            prefs.dictate.floatingButtonSnoozeUntil.set(0L)
            prefs.dictate.floatingButtonEnabled.set(true)
        }
    }

    fun openSettings() {
        openedSettings = true
        openAccessibilitySettings(context)
    }

    SlimPage(
        icon = Icons.Default.Accessibility,
        title = "Turn on accessibility",
        subtitle = "This is what lets Slim Dictate type into other apps.",
        primary = when (status.service) {
            ServiceStatus.Running -> nav.continueLabel()
            ServiceStatus.Starting -> "Checking…"
            else -> "Open accessibility settings"
        },
        primaryEnabled = status.service != ServiceStatus.Starting,
        onPrimary = { if (running) nav.next() else openSettings() },
        secondary = if (running) null else "Skip for now",
        onSecondary = nav.next,
    ) {
        if (running) {
            CheckRow("Accessibility is on and running.")
            SwitchRow("Show the floating pill", "A button that appears when you type.", pillOn) {
                scope.launch {
                    // Asking for the pill also ends a snooze.
                    if (it) prefs.dictate.floatingButtonSnoozeUntil.set(0L)
                    prefs.dictate.floatingButtonEnabled.set(it)
                }
            }
        }
        PointRow(Icons.Default.TouchApp, "A floating pill appears in text fields. Tap it and speak.")
        PointRow(Icons.Default.TextFields, "Your words go into the app you are in.")
        PointRow(Icons.Default.Keyboard, "Voice input from keyboards such as SwiftKey works reliably.")
        PointRow(
            Icons.Default.Visibility,
            "It reads the focused field to place the text. With text cleanup on, it also reads the visible " +
                "screen to check spelling. OpenRouter gets matching words and names, plus up to six topic " +
                "terms if you turn on Conversation context. You can switch these features off.",
        )
        if (!running) {
            Note("In the list, open Installed apps or Downloaded apps, choose Slim Dictate and turn it on.")
        }
        if (status.service == ServiceStatus.Stalled) {
            Note(
                "It is on, but not running. Android sometimes does this after an update. " +
                    "Turn it off and on again.",
                problem = true,
            )
        }
        if (Build.VERSION.SDK_INT >= 33 && status.service == ServiceStatus.Off) {
            if (!openedSettings && !helpWanted) {
                TextButton(onClick = { helpWanted = true }) { Text("Android won't let you turn it on?") }
            }
            AnimatedVisibility(openedSettings || helpWanted) {
                RestrictedSettingsHelp(onAppInfo = { openAppInfo(context) })
            }
        }
    }
}

/** Android 13 and later guard accessibility for apps installed from a file; this is the way through. */
@Composable
private fun RestrictedSettingsHelp(onAppInfo: () -> Unit) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                "Blocked by \"Restricted setting\"?",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            val steps = listOf(
                "Try to turn it on once, so Android shows the warning. Close it.",
                "Open the app info page with the button below.",
                "Tap ⋮ at the top right, then Allow restricted settings.",
                "Come back here and turn on accessibility.",
            )
            steps.forEachIndexed { index, text ->
                Text("${index + 1}. $text", style = MaterialTheme.typography.bodyMedium)
            }
            TextButton(onClick = onAppInfo) { Text("Open app info") }
        }
    }
}

// --- 5. Text cleanup ---

@Composable
internal fun CleanupPage(nav: SlimNav) {
    val context = LocalContext.current
    val prefs by FlorisPreferenceStore
    val scope = rememberCoroutineScope()
    val accounts by prefs.dictate.providerAccounts.collectAsState()
    val jevApiKey by prefs.dictate.jevApiKey.collectAsState()
    val providerId by prefs.dictate.transcriptionProviderId.collectAsState()
    val savedKey = remember(accounts, jevApiKey) { DictateJev.apiKey(prefs) }
    var replacing by rememberSaveable { mutableStateOf(false) }
    // A key is a secret: it is held for this screen only, never in saved state.
    var typed by remember { mutableStateOf("") }
    var checking by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<KeyCheck?>(null) }
    // Signing in is the offered way; pasting a key is behind one tap.
    var pasting by rememberSaveable { mutableStateOf(false) }
    val signIn by OpenRouterSignIn.state.collectAsState()
    val entering = savedKey.isEmpty() || replacing
    val signingIn = entering && !pasting
    val busy = signIn == SignInState.Finishing
    val onDevice = providerId == ProviderRegistry.LOCAL.id

    // The sign-in saves the key itself; this page only takes over what its test said.
    LaunchedEffect(signIn) {
        val done = signIn as? SignInState.Done ?: return@LaunchedEffect
        result = done.check
        typed = ""
        replacing = false
        pasting = false
        OpenRouterSignIn.dismiss()
    }

    suspend fun save(key: String) {
        saveOpenRouterKey(key)
        typed = ""
        replacing = false
        pasting = false
    }

    fun check(raw: String) {
        val key = SlimSetupPlan.cleanKey(raw)
        if (key.isEmpty() || checking) return
        typed = key
        checking = true
        result = null
        scope.launch {
            val answer = checkOpenRouterKey(key)
            if (answer == KeyCheck.Ok || answer == KeyCheck.NoCredit) save(key)
            result = answer
            checking = false
        }
    }

    SlimPage(
        icon = Icons.Default.AutoAwesome,
        title = "Clean up your text",
        subtitle = "Optional. Removes filler words and fixes times and names.",
        primary = when {
            !entering -> nav.continueLabel()
            checking || (signingIn && busy) -> "Checking…"
            !signingIn -> "Check and save"
            signIn is SignInState.Waiting -> "Open the sign-in page again"
            else -> "Sign in with OpenRouter"
        },
        primaryEnabled = when {
            !entering -> true
            signingIn -> !busy
            else -> !checking && typed.isNotBlank()
        },
        onPrimary = {
            when {
                !entering -> nav.next()
                !signingIn -> check(typed)
                signIn is SignInState.Waiting -> OpenRouterSignIn.reopen(context)
                else -> {
                    result = null
                    OpenRouterSignIn.start(context)
                }
            }
        },
        secondary = when {
            !entering -> null
            replacing -> "Keep the saved key"
            onDevice -> "Skip, keep everything on the phone"
            else -> "Skip"
        },
        onSecondary = {
            // Leaving this way is saying no to a sign-in that is still waiting.
            if (entering) OpenRouterSignIn.cancel()
            if (replacing) {
                replacing = false
                pasting = false
                typed = ""
                result = null
            } else {
                nav.next()
            }
        },
    ) {
        BeforeAfter()
        Note(
            "With OpenRouter connected, the text of each dictation goes there. Jev, a small checking model, fixes " +
                "fillers, times and names. A Qwen model rewrites only when that is needed. This uses your " +
                "OpenRouter credit." + if (onDevice) " Your audio stays on the phone." else "",
        )
        if (!entering) {
            CheckRow("Key saved: ${SlimSetupPlan.maskKey(savedKey)}")
            TextButton(onClick = {
                replacing = true
                result = null
            }) {
                Text("Replace key")
            }
        } else if (signingIn) {
            when (val current = signIn) {
                is SignInState.Waiting -> {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Note("Approve Slim Dictate in the browser. This page notices when you have.")
                    TextButton(onClick = { OpenRouterSignIn.cancel() }) { Text("Cancel sign-in") }
                }
                SignInState.Finishing -> LinearProgressIndicator(Modifier.fillMaxWidth())
                else -> {
                    if (current is SignInState.Failed) Note(signInProblem(current.reason), problem = true)
                    Note(
                        "No key to copy. OpenRouter asks you to approve, and suggests a spending limit of " +
                            "$${OpenRouterOAuth.SUGGESTED_LIMIT_USD} for this app, which you can change.",
                    )
                }
            }
            TextButton(onClick = {
                OpenRouterSignIn.cancel()
                pasting = true
                result = null
            }) {
                Text("Paste a key instead")
            }
        } else {
            OutlinedTextField(
                value = typed,
                onValueChange = {
                    typed = it
                    result = null
                },
                label = { Text("OpenRouter API key") },
                singleLine = true,
                enabled = !checking,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(onDone = { check(typed) }),
                trailingIcon = {
                    IconButton(onClick = { readClipboard(context)?.let { check(it) } }, enabled = !checking) {
                        Icon(Icons.Default.ContentPaste, contentDescription = "Paste and check")
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
            TextButton(onClick = { context.launchUrl(OPENROUTER_KEYS_URL) }) {
                Text("Get a key at openrouter.ai")
            }
            TextButton(onClick = {
                pasting = false
                typed = ""
                result = null
            }) {
                Text("Sign in instead")
            }
        }
        when (val answer = result) {
            null -> Unit
            KeyCheck.Ok -> Unit
            KeyCheck.NoCredit -> Note(
                "The key is saved, but the account has no credit. Add credit at openrouter.ai.",
                problem = true,
            )
            KeyCheck.Rejected -> Note("OpenRouter did not accept this key. Copy it again.", problem = true)
            is KeyCheck.Failed -> {
                val problem =
                    if (answer.httpCode == null) "No answer from OpenRouter. Check the connection."
                    else "The check failed (HTTP ${answer.httpCode}). Try again later."
                if (!entering) {
                    // After a sign-in the key is already saved; only its test did not get through.
                    Note("The key is saved. $problem", problem = true)
                } else {
                    Note(problem, problem = true)
                    TextButton(onClick = {
                        scope.launch {
                            save(SlimSetupPlan.cleanKey(typed))
                            result = null
                        }
                    }) {
                        Text("Save without checking")
                    }
                }
            }
        }
    }
}

@Composable
private fun BeforeAfter() {
    val colors = MaterialTheme.colorScheme
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = colors.surfaceContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("You say", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
            Text(
                "um can we meet at three thirty and uh bring the slides",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
            )
            Spacer(Modifier.height(4.dp))
            Text("You get", style = MaterialTheme.typography.labelMedium, color = colors.primary)
            Text("Can we meet at 15:30 and bring the slides?", style = MaterialTheme.typography.bodyLarge)
        }
    }
}

// --- 6. Preferences ---

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PreferencesPage(nav: SlimNav) {
    val prefs by FlorisPreferenceStore
    val scope = rememberCoroutineScope()
    val customWords by prefs.dictate.customWords.collectAsState()
    val cancelOn by prefs.dictate.cancelWordEnabled.collectAsState()
    val cancelWords by prefs.dictate.cancelWords.collectAsState()
    val submitOn by prefs.dictate.submitWordEnabled.collectAsState()
    val submitWord by prefs.dictate.submitWord.collectAsState()
    val screenNames by prefs.dictate.jevScreenVocab.collectAsState()
    val accounts by prefs.dictate.providerAccounts.collectAsState()
    val jevApiKey by prefs.dictate.jevApiKey.collectAsState()
    val hasKey = remember(accounts, jevApiKey) { DictateJev.apiKey(prefs).isNotEmpty() }
    var field by rememberSaveable { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }

    /** Adds what is in the field. False when some of it could not be added, so the user can see why. */
    suspend fun addWords(): Boolean {
        if (field.isBlank()) return true
        val report = CustomWordList.plan(prefs.dictate.customWords.get(), field)
        report.merged?.let { prefs.dictate.customWords.set(it) }
        message = when {
            report.didNotFit > 0 -> "The list is full. ${report.didNotFit} did not fit."
            report.unusable > 0 -> "Names are short. Separate them with commas."
            report.accepted.isEmpty() && report.alreadyKnown > 0 -> "Already in the list."
            else -> null
        }
        val fits = report.didNotFit == 0 && report.unusable == 0
        if (fits) field = ""
        return fits
    }

    SlimPage(
        icon = Icons.Default.Tune,
        title = "Make it yours",
        subtitle = "All of this can be changed later.",
        primary = nav.continueLabel(),
        onPrimary = {
            val hadProblem = message != null
            scope.launch {
                // A second tap moves on, even if something in the field could not be added.
                if (addWords() || hadProblem) nav.next()
            }
        },
    ) {
        OutlinedTextField(
            value = field,
            onValueChange = {
                field = it
                message = null
            },
            label = { Text("Names and special words") },
            supportingText = { Text(message ?: "Separate several with commas.") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Words,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = { scope.launch { addWords() } }),
            modifier = Modifier.fillMaxWidth(),
        )
        val words = CustomWordList.parse(customWords)
        if (words.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                words.forEach { word ->
                    InputChip(
                        selected = false,
                        onClick = {
                            val separator = if ('\n' in customWords) "\n" else ", "
                            val rest = CustomWordList.parse(customWords).filterNot { it == word }
                            scope.launch { prefs.dictate.customWords.set(rest.joinToString(separator)) }
                        },
                        label = { Text(word) },
                        trailingIcon = {
                            Icon(Icons.Default.Close, contentDescription = "Remove $word", Modifier.size(18.dp))
                        },
                    )
                }
            }
        }
        PrefSwitchRow(
            "Say \"$cancelWords\" to discard",
            "A dictation that ends with it is thrown away.",
            cancelOn,
            prefs.dictate.cancelWordEnabled,
        )
        PrefSwitchRow(
            "Say \"$submitWord\" to send",
            "End with it to press Enter. Floating pill only.",
            submitOn,
            prefs.dictate.submitWordEnabled,
        )
        if (hasKey) {
            PrefSwitchRow(
                "Use words and names on screen",
                "Reads the visible text once after a dictation.",
                screenNames,
                prefs.dictate.jevScreenVocab,
            )
        }
    }
}

// --- 7. Try it ---

@Composable
internal fun TryPage(nav: SlimNav) {
    val context = LocalContext.current
    val prefs by FlorisPreferenceStore
    val scope = rememberCoroutineScope()
    val status = rememberSlimStatus()
    val pillOn by prefs.dictate.floatingButtonEnabled.collectAsState()
    val downloads by LocalModelDownloads.state.collectAsState()
    var text by rememberSaveable { mutableStateOf("") }
    val swiftKey = remember { isSwiftKeyInstalled(context) }
    val missing = status.missing

    SlimPage(
        icon = Icons.Default.Mic,
        title = if (missing.isEmpty()) "Try it" else "Almost there",
        subtitle = if (missing.isEmpty()) {
            "Tap the box. Tap the floating pill, say a sentence, then tap the pill again."
        } else {
            "Finish these to dictate. Home also shows what is left."
        },
        primary = "Finish",
        onPrimary = nav.next,
    ) {
        missing.forEach { item ->
            val percent = downloads.values.firstOrNull { it.error == null }?.percent
            MissingRow(slimMissingText(item, status.service, percent)) { nav.goTo(item.step) }
        }
        if (status.service == ServiceStatus.Running && !pillOn) {
            SwitchRow("Show the floating pill", "It is off now.", false) {
                scope.launch {
                    // Asking for the pill also ends a snooze.
                    if (it) prefs.dictate.floatingButtonSnoozeUntil.set(0L)
                    prefs.dictate.floatingButtonEnabled.set(it)
                }
            }
        }
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            placeholder = { Text("Your words appear here") },
            minLines = 4,
            modifier = Modifier.fillMaxWidth(),
        )
        if (swiftKey) {
            PointRow(
                Icons.Default.Keyboard,
                "Using SwiftKey? In SwiftKey settings → Rich input, turn off Multimodal Voice Typing. " +
                    "Then its microphone button opens Slim Dictate.",
            )
        }
    }
}

/** What to call something that is still missing; shared with Home's card. */
internal fun slimMissingText(item: SlimMissing, service: ServiceStatus, downloadPercent: Int?): String = when (item) {
    SlimMissing.Model ->
        if (downloadPercent != null) "The speech model is still downloading ($downloadPercent %)"
        else "Choose a speech model"
    SlimMissing.Microphone -> "Allow the microphone"
    SlimMissing.Service ->
        if (service == ServiceStatus.Stalled) "Accessibility is on but not running. Turn it off and on."
        else "Turn on Slim Dictate in Accessibility"
}

// --- Shared pieces ---

@Composable
private fun OnResume(block: () -> Unit) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val current by rememberUpdatedState(block)
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { current() }
    }
}

private fun openAppInfo(context: Context) {
    runCatching {
        context.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}

private fun readClipboard(context: Context): String? {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
    return clipboard.primaryClip
        ?.takeIf { it.itemCount > 0 }
        ?.getItemAt(0)
        ?.coerceToText(context)
        ?.toString()
}

@Composable
private fun PointRow(icon: ImageVector, text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun CheckRow(text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Default.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Text(text, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun Note(text: String, problem: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = if (problem) colors.error else colors.onSurfaceVariant,
    )
}

@Composable
private fun PermissionRow(icon: ImageVector, title: String, text: String, granted: Boolean) {
    val colors = MaterialTheme.colorScheme
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = colors.surfaceContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null)
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(text, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
            Icon(
                Icons.Default.CheckCircle,
                contentDescription = if (granted) "Allowed" else null,
                tint = if (granted) colors.primary else Color.Transparent,
            )
        }
    }
}

@Composable
private fun MissingRow(text: String, onFix: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = colors.errorContainer, contentColor = colors.onErrorContainer),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onFix),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Default.ErrorOutline, contentDescription = null)
            Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text("Fix", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun SwitchRow(title: String, text: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun PrefSwitchRow(title: String, text: String, checked: Boolean, pref: PreferenceData<Boolean>) {
    val scope = rememberCoroutineScope()
    SwitchRow(title, text, checked) { scope.launch { pref.set(it) } }
}
