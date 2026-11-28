// Added for Slim Dictate (see README.md).
// The Settings tab: the settings people change, named in plain words. Everything else is under "Advanced",
// which leads to upstream's screens.

package dev.patrickgold.florisboard.app.settings.slim

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.patrickgold.florisboard.R
import dev.patrickgold.florisboard.app.FlorisPreferenceStore
import dev.patrickgold.florisboard.app.LocalNavController
import dev.patrickgold.florisboard.app.Routes
import dev.patrickgold.florisboard.dictate.DictateLanguages
import dev.patrickgold.florisboard.dictate.importer.TranscribeShareActivity
import dev.patrickgold.florisboard.dictate.provider.LocalModelCatalog
import dev.patrickgold.florisboard.dictate.provider.ProviderRegistry
import dev.patrickgold.florisboard.lib.util.launchUrl
import dev.patrickgold.jetpref.datastore.model.collectAsState
import org.florisboard.lib.compose.stringRes

@Composable
fun SlimSettingsScreen() = SlimPage(title = "Settings") {
    val prefs by FlorisPreferenceStore
    val context = LocalContext.current
    val navController = LocalNavController.current

    val providerId by prefs.dictate.transcriptionProviderId.collectAsState()
    val accounts by prefs.dictate.providerAccounts.collectAsState()
    val languageInMenu by prefs.dictate.floatingButtonMenuLanguage.collectAsState()
    val languages by prefs.dictate.inputLanguages.collectAsState()
    val cleanupOn by prefs.dictate.jevEnabled.collectAsState()
    val onDevice = providerId == ProviderRegistry.LOCAL.id
    val localModel = accounts.getOrEmpty(ProviderRegistry.LOCAL.id).transcriptionModel
        .ifBlank { ProviderRegistry.LOCAL.defaultTranscriptionModel.orEmpty() }
    val detectLabel = stringRes(R.string.dictate__language_detect)

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) context.startActivity(TranscribeShareActivity.intentFor(context, uri))
    }

    SlimColumns(
        start = {
            SlimSectionLabel("Dictating")
            SlimGroup {
                SlimRow(
                    "Floating button",
                    summary = "How it looks and when it shows",
                    onClick = { navController.navigate(Routes.Settings.DictateFloatingButton) },
                )
                SlimRow(
                    "Speech engine",
                    summary = if (onDevice) "On this phone, private" else "An online service",
                    onClick = { navController.navigate(Routes.Settings.DictateProviders) },
                )
                // Only where it changes something: several models on the phone take no language.
                if (SlimScreenPlan.languageMatters(onDevice, LocalModelCatalog.kindOf(localModel), languageInMenu)) {
                    SlimRow(
                        "Languages",
                        summary = DictateLanguages.parseSelection(languages).joinToString(", ") {
                            if (it.code == DictateLanguages.DETECT) detectLabel else it.displayName()
                        },
                        onClick = { navController.navigate(Routes.Settings.DictateLanguages) },
                    )
                }
                SlimRow(
                    "Recording",
                    summary = "Microphone, pauses and silence",
                    onClick = { navController.navigate(Routes.Settings.DictateRecording) },
                )
                SlimRow(
                    "Typing",
                    summary = "Sending, vibration and speed",
                    onClick = { navController.navigate(Routes.Settings.DictateOutput) },
                )
            }
        },
        end = {
            SlimSectionLabel("Your writing")
            SlimGroup {
                SlimRow(
                    "Smart cleanup",
                    summary = "Removes ums and fixes names",
                    chip = if (cleanupOn) "On" else null,
                    onClick = { navController.navigate(Routes.Settings.DictateJev) },
                )
                // A hint sent to online speech engines; the models on the phone do not take one.
                if (!onDevice) {
                    SlimRow(
                        "Punctuation",
                        summary = "How commas and capitals come out",
                        onClick = { navController.navigate(Routes.Settings.DictateFormatting) },
                    )
                }
                SlimRow(
                    "Rewrite with one tap",
                    summary = "Your own commands for editing text",
                    onClick = { navController.navigate(Routes.Settings.DictateRewording) },
                )
            }

            SlimSectionLabel("More")
            SlimGroup {
                SlimRow("History", onClick = { navController.navigate(Routes.Settings.DictateHistory) })
                SlimRow("Statistics", onClick = { navController.navigate(Routes.Settings.DictateStats) })
                SlimRow(
                    "Turn an audio file into text",
                    onClick = { filePicker.launch(TranscribeShareActivity.MIME_TYPES) },
                )
                SlimRow("Setup guide", onClick = { navController.navigate(Routes.Setup.Slim(step = 0)) })
                // Help is this fork's README (upstream's wiki describes features that are not here).
                SlimRow("Help", onClick = { context.launchUrl(R.string.dictate__wiki_url) })
                SlimRow(
                    "Advanced",
                    summary = "Keys, AI models and app options",
                    onClick = { navController.navigate(Routes.Settings.SlimAdvanced) },
                )
            }
        },
    )
}

@Composable
fun SlimAdvancedScreen() {
    val navController = LocalNavController.current
    SlimPage(title = "Advanced", onBack = { navController.popBackStack() }, maxWidth = 640.dp) {
        SlimGroup(modifier = Modifier.padding(top = 20.dp)) {
            SlimRow(
                "All dictation settings",
                summary = "Speech and rewriting services, keys and the rest",
                onClick = { navController.navigate(Routes.Settings.Dictate) },
            )
            SlimRow(
                "App options",
                summary = "Theme, language of the app and backups",
                onClick = { navController.navigate(Routes.Settings.Other) },
            )
            SlimRow("About", onClick = { navController.navigate(Routes.Settings.About) })
        }
    }
}
