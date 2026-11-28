// Added for Slim Dictate (see README.md).
// The setup steps: one decision per screen, progress dots, nothing that cannot be skipped and come back to.

package dev.patrickgold.florisboard.app.setup

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.patrickgold.florisboard.app.FlorisPreferenceStore
import dev.patrickgold.florisboard.app.LocalNavController
import dev.patrickgold.florisboard.app.Routes
import dev.patrickgold.florisboard.app.settings.dictate.IconDisc
import dev.patrickgold.florisboard.dictate.provider.LocalModelCatalog
import dev.patrickgold.florisboard.dictate.provider.LocalModelDownloads
import dev.patrickgold.florisboard.lib.compose.LocalPreviewFieldController
import kotlinx.coroutines.launch

/** What a page can ask of the setup around it. */
internal class SlimNav(
    /** Opened to repair one thing: there is no next step, and finishing it returns to Home. */
    val single: Boolean,
    /** True until the setup has been finished or closed once. */
    val firstRun: Boolean,
    val next: () -> Unit,
    val goTo: (SlimStep) -> Unit,
    /** Marks the setup as seen and returns to Home. */
    val close: () -> Unit,
    /** True the first time it is asked in this visit to the setup, so the pill is switched on only once. */
    val claimPillOffer: () -> Boolean,
) {
    fun continueLabel(): String = if (single) "Done" else "Continue"
}

@Composable
fun SlimOnboardingScreen(requestedStep: Int, single: Boolean) {
    val prefs by FlorisPreferenceStore
    val context = LocalContext.current
    val navController = LocalNavController.current
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val previewField = LocalPreviewFieldController.current
    SideEffect { previewField?.isVisible = false }

    val firstRun = rememberSaveable { !prefs.internal.slimSetupDone.get() }
    var index by rememberSaveable {
        mutableIntStateOf(
            SlimSetupPlan.firstStep(
                requestedStep,
                done = prefs.internal.slimSetupDone.get(),
                savedStep = prefs.internal.slimSetupStep.get(),
            ).ordinal,
        )
    }
    val steps = SlimStep.entries
    var pillOffered by rememberSaveable { mutableStateOf(false) }

    fun leave() {
        focusManager.clearFocus()
        // Naming the route makes a double tap harmless: a second call finds nothing to pop.
        navController.popBackStack<Routes.Setup.Slim>(inclusive = true)
    }

    fun close() {
        scope.launch {
            if (!single) {
                prefs.internal.slimSetupDone.set(true)
                prefs.internal.slimSetupStep.set(0)
            }
            leave()
        }
    }

    fun goTo(step: SlimStep) {
        focusManager.clearFocus()
        index = step.ordinal
        // Only a first setup is resumed; a rerun from Home starts at the beginning again.
        if (!single && firstRun) scope.launch { prefs.internal.slimSetupStep.set(step.ordinal) }
    }

    BackHandler(enabled = !single && index > 0) { goTo(steps[index - 1]) }

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            // Kept to one readable column on an unfolded foldable.
            .wrapContentWidth(Alignment.CenterHorizontally)
            .widthIn(max = 600.dp),
    ) {
        SetupHeader(
            index = index,
            showBack = single || index > 0,
            showDots = !single,
            onBack = { if (single) leave() else goTo(steps[index - 1]) },
            onClose = { close() },
        )
        if (index > SlimStep.Model.ordinal || (single && index != SlimStep.Model.ordinal)) DownloadStrip()
        AnimatedContent(
            targetState = index,
            modifier = Modifier.weight(1f),
            transitionSpec = {
                val direction = if (targetState > initialState) 1 else -1
                (slideInHorizontally { direction * it / 4 } + fadeIn()) togetherWith
                    (slideOutHorizontally { -direction * it / 4 } + fadeOut())
            },
            label = "setup step",
        ) { shown ->
            val step = steps[shown]
            // A page on its way out can still be tapped; only the page in front moves the setup on.
            val nav = SlimNav(
                single = single,
                firstRun = firstRun,
                next = {
                    if (index == step.ordinal) {
                        if (single || step == steps.last()) close() else goTo(steps[step.ordinal + 1])
                    }
                },
                goTo = { goTo(it) },
                close = { close() },
                claimPillOffer = { (!pillOffered).also { pillOffered = true } },
            )
            when (step) {
                SlimStep.Welcome -> WelcomePage(nav)
                SlimStep.Model -> ModelPage(nav)
                SlimStep.Microphone -> MicrophonePage(nav)
                SlimStep.Accessibility -> AccessibilityPage(nav)
                SlimStep.Cleanup -> CleanupPage(nav)
                SlimStep.Preferences -> PreferencesPage(nav)
                SlimStep.Try -> TryPage(nav)
            }
        }
    }
}

@Composable
private fun SetupHeader(
    index: Int,
    showBack: Boolean,
    showDots: Boolean,
    onBack: () -> Unit,
    onClose: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(48.dp)) {
            if (showBack) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
            }
        }
        Row(
            modifier = Modifier.weight(1f).semantics {
                if (showDots) contentDescription = "Step ${index + 1} of ${SlimStep.entries.size}"
            },
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showDots) {
                SlimStep.entries.forEach { step ->
                    val width by animateDpAsState(if (step.ordinal == index) 24.dp else 8.dp, label = "dot")
                    val colors = MaterialTheme.colorScheme
                    Box(
                        Modifier.size(width = width, height = 8.dp).background(
                            color = when {
                                step.ordinal == index -> colors.primary
                                step.ordinal < index -> colors.primary.copy(alpha = 0.45f)
                                else -> colors.outlineVariant
                            },
                            shape = CircleShape,
                        ),
                    )
                }
            }
        }
        Box(Modifier.size(48.dp)) {
            IconButton(onClick = onClose) {
                Icon(Icons.Default.Close, contentDescription = "Close setup")
            }
        }
    }
}

/** The model download goes on while the other steps are taken; this keeps it in sight. */
@Composable
private fun DownloadStrip() {
    val context = LocalContext.current
    val downloads by LocalModelDownloads.state.collectAsState()
    val download = downloads.values.firstOrNull() ?: return
    val spec = remember(download.modelId) { LocalModelCatalog.byId(download.modelId) } ?: return
    val failed = download.error != null
    val colors = MaterialTheme.colorScheme
    Surface(
        color = if (failed) colors.errorContainer else colors.surfaceContainerHigh,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 4.dp)
            .then(if (failed) Modifier.clickable { LocalModelDownloads.start(context, spec) } else Modifier),
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Text(
                if (failed) "The download of ${spec.displayName} failed. Tap to try again."
                else "Downloading ${spec.displayName} · ${download.percent} %",
                style = MaterialTheme.typography.labelLarge,
            )
            if (!failed) {
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(progress = { download.percent / 100f }, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

/** The shape every step shares: icon, title, one line, the step's own content, and the buttons at the bottom. */
@Composable
internal fun SlimPage(
    title: String,
    subtitle: String,
    primary: String,
    onPrimary: () -> Unit,
    primaryEnabled: Boolean = true,
    secondary: String? = null,
    onSecondary: () -> Unit = {},
    icon: ImageVector? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Spacer(Modifier.height(4.dp))
            if (icon != null) IconDisc(icon, container = colors.primaryContainer, content = colors.onPrimaryContainer, size = 56)
            Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant)
            content()
            Spacer(Modifier.width(1.dp))
        }
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Button(
                onClick = onPrimary,
                enabled = primaryEnabled,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            ) {
                Text(primary, style = MaterialTheme.typography.titleSmall)
            }
            if (secondary != null) {
                TextButton(onClick = onSecondary, modifier = Modifier.fillMaxWidth()) { Text(secondary) }
            }
        }
    }
}
