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

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.patrickgold.florisboard.R
import dev.patrickgold.florisboard.app.FlorisPreferenceStore
import dev.patrickgold.florisboard.app.LocalNavController
import dev.patrickgold.florisboard.app.PreferenceRecovery
import dev.patrickgold.florisboard.app.Routes
import dev.patrickgold.florisboard.app.settings.slim.LastDictation
import dev.patrickgold.florisboard.app.settings.slim.SlimButton
import dev.patrickgold.florisboard.app.settings.slim.SlimCard
import dev.patrickgold.florisboard.app.settings.slim.SlimChevron
import dev.patrickgold.florisboard.app.settings.slim.SlimColumns
import dev.patrickgold.florisboard.app.settings.slim.SlimGroup
import dev.patrickgold.florisboard.app.settings.slim.SlimPage
import dev.patrickgold.florisboard.app.settings.slim.SlimRow
import dev.patrickgold.florisboard.app.settings.slim.SlimScreenPlan
import dev.patrickgold.florisboard.app.settings.slim.SlimTab
import dev.patrickgold.florisboard.app.settings.slim.openSlimTab
import dev.patrickgold.florisboard.app.setup.ServiceStatus
import dev.patrickgold.florisboard.app.setup.SlimMissing
import dev.patrickgold.florisboard.app.setup.SlimStatus
import dev.patrickgold.florisboard.app.setup.rememberSlimStatus
import dev.patrickgold.florisboard.app.setup.slimMissingText
import dev.patrickgold.florisboard.dictate.data.history.DictateHistoryEntry
import dev.patrickgold.florisboard.dictate.data.history.DictateHistoryStore
import dev.patrickgold.florisboard.dictate.data.stats.DictateStats
import dev.patrickgold.florisboard.dictate.provider.LocalModelDownloads
import dev.patrickgold.jetpref.datastore.model.collectAsState
import dev.patrickgold.jetpref.material.ui.JetPrefAlertDialog
import java.text.DateFormat
import java.text.NumberFormat
import java.util.Date
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import org.florisboard.lib.android.showLongToast
import org.florisboard.lib.compose.stringRes

/**
 * Slim Dictate's start page: what still needs fixing, teaching it a word or a shortcut, getting the last
 * dictation back, and the time saved. Everything else is behind the tabs.
 */
@Composable
fun HomeScreen() = SlimPage {
    val prefs by FlorisPreferenceStore
    val navController = LocalNavController.current
    val status = rememberSlimStatus()
    val pillOn by prefs.dictate.floatingButtonEnabled.collectAsState()
    val snoozeUntil by prefs.dictate.floatingButtonSnoozeUntil.collectAsState()
    val snoozed = pillOn && snoozeUntil > System.currentTimeMillis()

    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            "Slim Dictate",
            modifier = Modifier.semantics { heading() },
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
        )
        val running = status.service == ServiceStatus.Running
        if (!pillOn || (running && !snoozed)) {
            ButtonStateChip(on = pillOn) { navController.navigate(Routes.Settings.DictateFloatingButton) }
        }
    }

    SlimColumns(
        start = {
            // Settings that could not be read at start were kept instead of written over (#383). This is the way back
            // to them, offered until they are restored or discarded.
            SettingsRecoveryCard()
            SetupCard(status)

            // Hidden by dragging the button to the bottom of the screen: say so, and offer the way back.
            if (snoozed) {
                val scope = rememberCoroutineScope()
                SlimCard(modifier = Modifier.padding(top = 20.dp), soft = true) {
                    Text(
                        "The button is hidden until ${DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(snoozeUntil))}",
                        fontSize = 18.sp,
                        lineHeight = 24.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    SlimButton(
                        "Show it now",
                        onClick = { scope.launch { prefs.dictate.floatingButtonSnoozeUntil.set(0L) } },
                        modifier = Modifier.padding(top = 14.dp),
                    )
                }
            }

            SlimCard(modifier = Modifier.padding(top = 20.dp)) {
                Text(
                    "Got a word wrong?",
                    modifier = Modifier.semantics { heading() },
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    "Teach it once, so it gets it right next time.",
                    modifier = Modifier.padding(top = 6.dp),
                    fontSize = 15.sp,
                    lineHeight = 22.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    SlimButton(
                        "Add a word",
                        onClick = {
                            navController.openSlimTab(SlimTab.Dictionary, Routes.Settings.SlimDictionary(tab = 0, add = true))
                        },
                        modifier = Modifier.weight(1f),
                    )
                    SlimButton(
                        "Add a shortcut",
                        onClick = {
                            navController.openSlimTab(SlimTab.Dictionary, Routes.Settings.SlimDictionary(tab = 1, add = true))
                        },
                        modifier = Modifier.weight(1f),
                        quiet = true,
                    )
                }
            }
        },
        end = {
            SlimGroup(modifier = Modifier.padding(top = 12.dp)) {
                CopyLastRow()
                SlimRow(
                    "History",
                    onClick = { navController.navigate(Routes.Settings.DictateHistory) },
                    icon = Icons.Outlined.History,
                )
            }

            StatsCard()
        },
        // The first card starts 20 down, the group beside it 12.
        endShift = 8.dp,
    )
}

/** Whether the floating button is switched on; a tap opens its settings. */
@Composable
private fun ButtonStateChip(on: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (on) colors.primaryContainer else colors.surfaceContainer,
        contentColor = if (on) colors.onPrimaryContainer else colors.onSurfaceVariant,
    ) {
        Row(
            modifier = Modifier.heightIn(min = 44.dp).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(if (on) colors.onPrimaryContainer else colors.outline),
            )
            Text(if (on) "Button is on" else "Button is off", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** What dictation still needs, each with the one setup step that repairs it. Gone when nothing is left. */
@Composable
private fun SetupCard(status: SlimStatus) {
    val missing = status.missing
    if (missing.isEmpty()) return
    val navController = LocalNavController.current
    val downloads by LocalModelDownloads.state.collectAsState()
    val percent = downloads.values.firstOrNull { it.error == null }?.percent

    SlimCard(modifier = Modifier.padding(top = 20.dp), soft = true) {
        Text(
            if (missing.size == 1) "One thing to finish" else "${missing.size} things to finish",
            modifier = Modifier.semantics { heading() },
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
        )
        missing.forEach { item ->
            Column(modifier = Modifier.padding(top = 12.dp)) {
                Text(slimMissingText(item, status.service, percent), fontSize = 15.sp, lineHeight = 22.sp)
                SlimButton(
                    when (item) {
                        SlimMissing.Model -> if (percent != null) "See download" else "Choose a model"
                        SlimMissing.Microphone -> "Allow microphone"
                        SlimMissing.Service -> "Turn it on"
                    },
                    onClick = { navController.navigate(Routes.Setup.Slim(step = item.step.ordinal, single = true)) },
                    modifier = Modifier.padding(top = 10.dp),
                )
            }
        }
    }
}

/** Copies the newest dictation. The text itself is never shown here. */
@Composable
private fun CopyLastRow() {
    val prefs by FlorisPreferenceStore
    val context = LocalContext.current
    val historyEnabled by prefs.dictate.historyEnabled.collectAsState()
    val rememberEnabled by prefs.dictate.rememberLastDictation.collectAsState()
    val remembered by prefs.dictate.lastDictation.collectAsState()
    val history by remember(historyEnabled) {
        if (historyEnabled) DictateHistoryStore.flow(context) else flowOf(emptyList<DictateHistoryEntry>())
    }.collectAsState(initial = emptyList())
    val last = SlimScreenPlan.lastDictation(historyEnabled, history, rememberEnabled, remembered) ?: return

    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(2_000)
            copied = false
        }
    }
    SlimRow(
        if (copied) "Copied" else "Copy last dictation",
        onClick = {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            copied = runCatching {
                clipboard.setPrimaryClip(ClipData.newPlainText("Dictate", last.text))
            }.isSuccess
        },
        icon = if (copied) Icons.Default.Check else Icons.Outlined.ContentCopy,
        summary = spokenAt(last),
        chevron = false,
    )
}

private fun spokenAt(last: LastDictation): String? {
    val at = last.createdAt ?: return null
    return if (DateUtils.isToday(at)) {
        "Spoken at ${DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(at))}"
    } else {
        "Spoken on ${DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(at))}"
    }
}

/** The time saved so far, once there is something to count. Opens the full statistics. */
@Composable
private fun StatsCard() {
    val prefs by FlorisPreferenceStore
    val navController = LocalNavController.current
    val dictations by prefs.dictate.statsDictations.collectAsState()
    val words by prefs.dictate.statsWords.collectAsState()
    val spoken by prefs.dictate.statsSpokenSeconds.collectAsState()
    if (dictations <= 0L) return
    val saved = SlimScreenPlan.savedTime(DictateStats.savedSeconds(words, spoken).toLong())
    val colors = MaterialTheme.colorScheme

    Surface(
        onClick = { navController.navigate(Routes.Settings.DictateStats) },
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
        shape = RoundedCornerShape(22.dp),
        color = colors.surfaceContainer,
    ) {
        Row(
            modifier = Modifier.padding(18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                NumberFormat.getNumberInstance().format(saved.amount),
                fontSize = 40.sp,
                lineHeight = 44.sp,
                letterSpacing = (-1).sp,
                fontWeight = FontWeight.ExtraBold,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(saved.unit, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "${NumberFormat.getIntegerInstance().format(dictations)} " +
                        "${if (dictations == 1L) "dictation" else "dictations"} so far",
                    modifier = Modifier.padding(top = 2.dp),
                    fontSize = 14.sp,
                    color = colors.onSurfaceVariant,
                )
            }
            SlimChevron()
        }
    }
}

@Composable
private fun SettingsRecoveryCard() {
    val context = LocalContext.current
    val settingsUnreadable by PreferenceRecovery.pending.collectAsState()
    var showDialog by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme

    if (settingsUnreadable) {
        Surface(
            onClick = { showDialog = true },
            modifier = Modifier.fillMaxWidth().padding(top = 20.dp),
            shape = RoundedCornerShape(28.dp),
            color = colors.errorContainer,
            contentColor = colors.onErrorContainer,
        ) {
            Text(
                stringRes(R.string.dictate__settings_unreadable_card),
                modifier = Modifier.padding(22.dp),
                fontSize = 15.sp,
                lineHeight = 22.sp,
            )
        }
    }
    if (showDialog) {
        JetPrefAlertDialog(
            title = stringRes(R.string.dictate__settings_unreadable_title),
            confirmLabel = stringRes(R.string.action__restore),
            onConfirm = {
                showDialog = false
                scope.launch {
                    PreferenceRecovery.restore(context).onFailure {
                        context.showLongToast(R.string.dictate__settings_restore_failed)
                    }
                }
            },
            // Delete, not Discard: several translations of Discard read the same as Cancel beside it.
            neutralLabel = stringRes(R.string.action__delete),
            onNeutral = {
                showDialog = false
                PreferenceRecovery.discard(context)
            },
            dismissLabel = stringRes(R.string.action__cancel),
            onDismiss = { showDialog = false },
        ) {
            Text(stringRes(R.string.dictate__settings_unreadable_message))
        }
    }
}
