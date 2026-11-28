/*
 * Copyright (C) 2021-2025 The FlorisBoard Contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

// Modified for Slim Dictate (see README.md).

package dev.patrickgold.florisboard.app.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.Accessibility
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Adjust
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.FilledIconButton
import androidx.compose.ui.text.style.TextOverflow
import dev.patrickgold.florisboard.app.settings.dictate.AccessibilityDisclosureDialog
import dev.patrickgold.florisboard.app.settings.dictate.ActionCard
import dev.patrickgold.florisboard.app.settings.dictate.BannerTone
import dev.patrickgold.florisboard.app.settings.dictate.IconDisc
import dev.patrickgold.florisboard.app.settings.dictate.QuickTile
import dev.patrickgold.florisboard.app.settings.dictate.SectionLabel
import dev.patrickgold.florisboard.app.settings.dictate.StatusBanner
import dev.patrickgold.florisboard.app.settings.dictate.TileRow
import dev.patrickgold.florisboard.app.settings.dictate.wordCount
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.Assignment
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SentimentSatisfiedAlt
import androidx.compose.material.icons.filled.SmartButton
import androidx.compose.material.icons.filled.Spellcheck
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.patrickgold.florisboard.app.settings.dictate.isOverlayServiceEnabled
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.patrickgold.florisboard.R
import dev.patrickgold.florisboard.app.LocalNavController
import dev.patrickgold.florisboard.app.PreferenceRecovery
import dev.patrickgold.florisboard.app.Routes
import dev.patrickgold.florisboard.dictate.data.stats.DictateStats
import dev.patrickgold.florisboard.lib.compose.FlorisScreen
import dev.patrickgold.florisboard.lib.util.InputMethodUtils
import dev.patrickgold.florisboard.lib.util.launchUrl
import dev.patrickgold.jetpref.datastore.model.collectAsState
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material3.IconButton
import dev.patrickgold.florisboard.dictate.importer.TranscribeShareActivity
import dev.patrickgold.jetpref.datastore.ui.Preference
import dev.patrickgold.jetpref.material.ui.JetPrefAlertDialog
import kotlinx.coroutines.launch
import java.text.NumberFormat
import org.florisboard.lib.android.showLongToast
import org.florisboard.lib.compose.FlorisErrorCard
import org.florisboard.lib.compose.FlorisIconButton
import org.florisboard.lib.compose.FlorisWarningCard
import org.florisboard.lib.compose.stringRes

@Composable
fun HomeScreen() = FlorisScreen {
    title = "Slim Dictate"
    navigationIconVisible = false
    previewFieldVisible = false

    val navController = LocalNavController.current
    val context = LocalContext.current

    content {
        val isCollapsed by prefs.internal.homeIsBetaToolboxCollapsed.collectAsState()

        // Pill-only build: there is no keyboard to enable. The one thing that must be on is the
        // accessibility service, so ask for it above everything else until it is.
        val lifecycleOwner = LocalLifecycleOwner.current
        var pillServiceOn by remember { mutableStateOf(isOverlayServiceEnabled(context)) }
        // Without the microphone the pill shows but cannot record, and nothing says why. The keyboard's setup
        // flow used to ask for it; this build has no such flow, so Home does.
        val micOk = { ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED }
        var micGranted by remember { mutableStateOf(micOk()) }
        val requestMic = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            micGranted = micOk()
        }
        DisposableEffect(lifecycleOwner) {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) {
                    pillServiceOn = isOverlayServiceEnabled(context)
                    micGranted = micOk()
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }
        var showDisclosure by remember { mutableStateOf(false) }
        if (!pillServiceOn) {
            ActionCard(
                icon = Icons.Default.Accessibility,
                title = "Turn on Slim Dictate in Accessibility",
                text = "Without it there is no floating pill, and SwiftKey voice input can lose your text.",
                button = "Turn on",
                onClick = { showDisclosure = true },
            )
        }
        if (showDisclosure) {
            AccessibilityDisclosureDialog(onDismiss = { showDisclosure = false })
        }

        // Local addition: the time saved and the number of dictations come next.
        // Passive dictation-stats summary (issue #142): appears once the user has dictated, taps through
        // to the full statistics screen. No interruption — just a glanceable "time saved".
        val statDictations by prefs.dictate.statsDictations.collectAsState()
        val statWords by prefs.dictate.statsWords.collectAsState()
        val statSpoken by prefs.dictate.statsSpokenSeconds.collectAsState()
        if (statDictations > 0L) {
            val saved = DictateStats.savedSeconds(statWords, statSpoken)
            Card(
                modifier = Modifier
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .fillMaxWidth()
                    .clickable { navController.navigate(Routes.Settings.DictateStats) },
                shape = RoundedCornerShape(28.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                ),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(Icons.Default.Schedule, contentDescription = null, modifier = Modifier.size(24.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        // Small "saved" label so it's clear the figure is time saved, not usage time.
                        Text(
                            stringRes(R.string.dictate__stats_time_saved),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.75f),
                        )
                        // Emphasized time + count on one line.
                        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                homeDuration(saved.toLong()),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                "· ${NumberFormat.getIntegerInstance().format(statDictations)} ${stringRes(R.string.dictate__stats_dictations)}",
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(bottom = 2.dp),
                            )
                        }
                    }
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                }
            }
        }


        // The setup wizard picked the transcription provider; this build has none. A cloud provider that is
        // active without a key fails every dictation with "No API key set", even when an on-device model is
        // installed, because choosing a model does not choose the provider.
        val providerAccounts by prefs.dictate.providerAccounts.collectAsState()
        val activeTranscriptionId by prefs.dictate.transcriptionProviderId.collectAsState()
        val activeAccount = providerAccounts.getOrEmpty(activeTranscriptionId)
        if (activeAccount.apiKey.isBlank() && activeAccount.requiresCredential) {
            StatusBanner(
                icon = Icons.Default.Key,
                tone = BannerTone.Problem,
                text = "The active transcription provider needs an API key. Tap to pick the on-device one.",
                onClick = { navController.navigate(Routes.Settings.DictateProviders) },
            )
        }
        // Hidden by dragging the pill to the bottom of the screen: say so, and offer the way back.
        val pillOn by prefs.dictate.floatingButtonEnabled.collectAsState()
        val snoozeUntil by prefs.dictate.floatingButtonSnoozeUntil.collectAsState()
        val homeScope = rememberCoroutineScope()
        if (pillOn && snoozeUntil > System.currentTimeMillis()) {
            StatusBanner(
                icon = Icons.Default.VisibilityOff,
                tone = BannerTone.Notice,
                text = "The pill is hidden until " +
                    java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date(snoozeUntil)) +
                    ". Tap to show it now.",
                onClick = { homeScope.launch { prefs.dictate.floatingButtonSnoozeUntil.set(0L) } },
            )
        }
        if (!micGranted) {
            StatusBanner(
                icon = Icons.Default.MicOff,
                tone = BannerTone.Problem,
                text = "Microphone access is off, so nothing can be recorded. Tap to allow.",
                onClick = {
                    val wanted = buildList {
                        add(Manifest.permission.RECORD_AUDIO)
                        if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
                    }
                    requestMic.launch(wanted.toTypedArray())
                },
            )
        }

        // Settings that could not be read at start were kept instead of written over (#383). This is the
        // way back to them, offered until they are restored or discarded.
        val settingsUnreadable by PreferenceRecovery.pending.collectAsState()
        var showRecoveryDialog by remember { mutableStateOf(false) }
        val recoveryScope = rememberCoroutineScope()
        if (settingsUnreadable) {
            StatusBanner(
                icon = Icons.Default.ErrorOutline,
                tone = BannerTone.Problem,
                text = stringRes(R.string.dictate__settings_unreadable_card),
                onClick = { showRecoveryDialog = true },
            )
        }
        if (showRecoveryDialog) {
            JetPrefAlertDialog(
                title = stringRes(R.string.dictate__settings_unreadable_title),
                confirmLabel = stringRes(R.string.action__restore),
                onConfirm = {
                    showRecoveryDialog = false
                    recoveryScope.launch {
                        PreferenceRecovery.restore(context).onFailure {
                            context.showLongToast(R.string.dictate__settings_restore_failed)
                        }
                    }
                },
                // Delete, not Discard: several translations of Discard read the same as Cancel beside it.
                neutralLabel = stringRes(R.string.action__delete),
                onNeutral = {
                    showRecoveryDialog = false
                    PreferenceRecovery.discard(context)
                },
                dismissLabel = stringRes(R.string.action__cancel),
                onDismiss = { showRecoveryDialog = false },
            ) {
                Text(stringRes(R.string.dictate__settings_unreadable_message))
            }
        }

        // --- Local addition: the things used most, one tap from the start screen ---------------------------
        val mappings by prefs.dictate.customMappings.collectAsState()
        val customWordsRaw by prefs.dictate.customWords.collectAsState()
        val jevOn by prefs.dictate.jevEnabled.collectAsState()
        val rules = mappings.items
        val colors = MaterialTheme.colorScheme
        Card(
            modifier = Modifier
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .fillMaxWidth()
                .clickable { navController.navigate(Routes.Settings.DictateMappings) },
            shape = RoundedCornerShape(28.dp),
            colors = CardDefaults.cardColors(
                containerColor = colors.primaryContainer,
                contentColor = colors.onPrimaryContainer,
            ),
        ) {
            Row(
                modifier = Modifier.padding(start = 20.dp, end = 12.dp, top = 18.dp, bottom = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                IconDisc(Icons.Default.SwapHoriz, container = colors.primary, content = colors.onPrimary, size = 48)
                Column(modifier = Modifier.weight(1f)) {
                    Text("Word replacements", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        if (rules.isEmpty()) "Fix words the speech model keeps getting wrong"
                        else "${rules.size} ${if (rules.size == 1) "rule" else "rules"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onPrimaryContainer.copy(alpha = 0.8f),
                    )
                    if (rules.isNotEmpty()) {
                        Text(
                            rules.takeLast(2).reversed().joinToString("   ·   ") { "${it.from} \u2192 ${it.to.ifBlank { "\u2205" }}" },
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onPrimaryContainer.copy(alpha = 0.65f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                FilledIconButton(onClick = { navController.navigate(Routes.Settings.DictateMappings) }) {
                    Icon(Icons.Default.Add, contentDescription = "Add a replacement")
                }
            }
        }
        TileRow(
            first = {
                QuickTile(
                    icon = Icons.Default.Spellcheck,
                    title = "Custom words",
                    summary = wordCount(customWordsRaw).let { if (it == 0) "Names to spell right" else "$it ${if (it == 1) "word" else "words"}" },
                    onClick = { navController.navigate(Routes.Settings.DictateCustomWords) },
                    modifier = it,
                )
            },
            second = {
                QuickTile(
                    icon = Icons.Default.Tune,
                    title = "Jev & spoken words",
                    summary = if (jevOn) "Cleanup on" else "Cleanup off",
                    onClick = { navController.navigate(Routes.Settings.DictateJev) },
                    modifier = it,
                )
            },
        )
        TileRow(
            first = {
                QuickTile(
                    icon = if (pillOn && !pillServiceOn) Icons.Default.ErrorOutline else Icons.Default.Adjust,
                    title = "Floating pill",
                    // The pill needs both its own switch and the accessibility service.
                    summary = when {
                        !pillOn -> "Off"
                        !pillServiceOn -> "Needs accessibility"
                        snoozeUntil > System.currentTimeMillis() -> "Hidden for now"
                        else -> "On"
                    },
                    onClick = { navController.navigate(Routes.Settings.DictateFloatingButton) },
                    modifier = it,
                )
            },
            second = {
                QuickTile(
                    icon = Icons.Default.History,
                    title = "History",
                    summary = "Past dictations",
                    onClick = { navController.navigate(Routes.Settings.DictateHistory) },
                    modifier = it,
                )
            },
        )
        Spacer(Modifier.height(8.dp))

        // Milestone celebrations are shown on the keyboard (Smartbar nudge), consistent with rate/donate
        // (issue #142) — see DictateController.showMilestoneNudge. Not surfaced here.

        /*Card(modifier = Modifier.padding(8.dp)) {
            Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "Welcome to the 0.4 alpha series!",
                        style = MaterialTheme.typography.subtitle1,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(modifier = Modifier.weight(1.0f))
                    IconButton(onClick = { this@content.prefs.internal.homeIsBetaToolboxCollapsed.set(!isCollapsed) }) {
                        Icon(
                            painter = painterResource(if (isCollapsed) {
                                R.drawable.ic_keyboard_arrow_down
                            } else {
                                R.drawable.ic_keyboard_arrow_up
                            }),
                            contentDescription = null,
                        )
                    }
                }
                if (!isCollapsed) {
                    Text("0.4 will be quite a big release and finally work on adding support for word suggestion and inline autocorrect within the keyboard UI, at first for Latin-based languages. Additionally general improvements and bug fixes will also be made.\n")
                    Text("Currently the alpha releases are preparations for the suggestions implementation and general improvements and bug fixes.\n")
                    Spacer(modifier = Modifier.height(16.dp))
                    Text("Note that this release does not contain support for word suggestions (will show the current word plus numbers as a placeholder).", color = Color.Red)
                    Text("Please DO NOT file an issue for this. It is already more than known and a major goal for implementation in 0.4.0. Thank you!\n")
                    Spacer(modifier = Modifier.height(16.dp))
                }
            }
        }*/
        // "Transcribe a file" (issue #301) reachable in one tap from the top, without going through
        // the Dictate screen first. The labelled row stays there as well: this icon is what the
        // settings search cannot find and what nobody discovers who does not already know about it.
        val dictateContext = LocalContext.current
        val transcribePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                dictateContext.startActivity(TranscribeShareActivity.intentFor(dictateContext, uri))
            }
        }
        SectionLabel("All settings")
        Preference(
            icon = Icons.Default.Mic,
            title = stringRes(R.string.dictate__title),
            onClick = { navController.navigate(Routes.Settings.Dictate) },
            trailing = {
                IconButton(onClick = { transcribePicker.launch(TranscribeShareActivity.MIME_TYPES) }) {
                    Icon(
                        imageVector = Icons.Default.AudioFile,
                        contentDescription = stringRes(R.string.dictate__import_menu),
                    )
                }
            },
        )
        Preference(
            icon = Icons.Outlined.Build,
            title = stringRes(R.string.settings__other__title),
            onClick = { navController.navigate(Routes.Settings.Other) },
        )
        // Slim Dictate: help is this fork's README (upstream's wiki describes features that are not here).
        Preference(
            icon = Icons.AutoMirrored.Outlined.HelpOutline,
            title = stringRes(R.string.settings__help__title),
            onClick = { context.launchUrl(R.string.dictate__wiki_url) },
        )
        Preference(
            icon = Icons.Outlined.Info,
            title = stringRes(R.string.about__title),
            onClick = { navController.navigate(Routes.Settings.About) },
        )
    }
}

/** Compact duration for the home stats card / milestone text: `3h`, `3h 12m`, `12m`, `45s`. */
private fun homeDuration(totalSeconds: Long): String {
    val s = totalSeconds.coerceAtLeast(0L)
    val h = s / 3600
    val m = (s % 3600) / 60
    return when {
        h > 0 -> if (m > 0) "${h}h ${m}m" else "${h}h"
        m > 0 -> "${m}m"
        else -> "${s}s"
    }
}
