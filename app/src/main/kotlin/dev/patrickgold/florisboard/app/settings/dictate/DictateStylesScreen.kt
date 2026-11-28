/*
 * Local addition (Slim Dictate): per-app Styles, like Wispr Flow's.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 */

package dev.patrickgold.florisboard.app.settings.dictate

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.patrickgold.florisboard.app.FlorisPreferenceStore
import dev.patrickgold.florisboard.app.LocalNavController
import dev.patrickgold.florisboard.app.Routes
import dev.patrickgold.florisboard.app.settings.slim.SlimButton
import dev.patrickgold.florisboard.app.settings.slim.SlimCard
import dev.patrickgold.florisboard.app.settings.slim.SlimGroup
import dev.patrickgold.florisboard.app.settings.slim.SlimPage
import dev.patrickgold.florisboard.app.settings.slim.SlimRow
import dev.patrickgold.florisboard.app.settings.slim.SlimScreenPlan
import dev.patrickgold.florisboard.app.settings.slim.ToneChoice
import dev.patrickgold.florisboard.dictate.provider.ProviderRegistry
import dev.patrickgold.florisboard.dictate.provider.rewordingBlocker
import dev.patrickgold.florisboard.dictate.provider.rewordingKeyFor
import dev.patrickgold.florisboard.dictate.styles.AppStyle
import dev.patrickgold.florisboard.lib.compose.FlorisScreen
import dev.patrickgold.jetpref.datastore.model.collectAsState
import dev.patrickgold.jetpref.material.ui.JetPrefAlertDialog
import dev.patrickgold.jetpref.material.ui.JetPrefListItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.florisboard.lib.compose.FlorisCanvasIcon
import org.florisboard.lib.compose.florisScrollbar
import org.florisboard.lib.compose.rippleClickable

/** Starting points for the tone box: tapping one fills it, and it can be edited from there. */
private val TonePresets = ToneChoice.entries.filter { it.tone.isNotEmpty() }.map { it.label to it.tone }

/**
 * The Tone tab: one chip per style, the ready-made tones as cards with an example of each, and the way to the
 * editor for everything else (own tone, apps, layout).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DictateStylesScreen() = SlimPage(
    title = "Sound right\nin every app",
    subtitle = "Pick an app, then pick how your words should come out.",
) {
    val prefs by FlorisPreferenceStore
    val navController = LocalNavController.current
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme
    val styles by prefs.dictate.appStyles.collectAsState()
    var chosen by rememberSaveable { mutableIntStateOf(0) }
    val index = chosen.coerceIn(0, (styles.items.size - 1).coerceAtLeast(0))
    val style = styles.items.getOrNull(index)
    // A tone the user wrote is not dropped on one tap: this holds the choice until they confirm it.
    var replacing by remember { mutableStateOf<ToneChoice?>(null) }

    ToneNeedsAi()

    FlowRow(
        modifier = Modifier.fillMaxWidth().padding(top = 20.dp).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        styles.items.forEachIndexed { i, item ->
            val selected = i == index
            Surface(
                modifier = Modifier
                    .clip(CircleShape)
                    .selectable(selected = selected, role = Role.Tab, onClick = { chosen = i }),
                shape = CircleShape,
                color = if (selected) colors.onSurface else colors.surfaceContainer,
                contentColor = if (selected) colors.background else colors.onSurface,
                border = BorderStroke(1.dp, if (selected) colors.onSurface else colors.outlineVariant),
            ) {
                Box(
                    modifier = Modifier.heightIn(min = 44.dp).padding(horizontal = 18.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(item.name.ifBlank { "Untitled" }, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        Surface(
            onClick = { navController.navigate(Routes.Settings.DictateStyleEdit(-1)) },
            modifier = Modifier.size(44.dp),
            shape = CircleShape,
            color = colors.background,
            border = BorderStroke(1.dp, colors.outlineVariant),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Add, contentDescription = "Add an app", modifier = Modifier.size(20.dp))
            }
        }
    }

    if (style == null) {
        SlimCard(modifier = Modifier.padding(top = 20.dp)) {
            Text("No apps yet", fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text(
                "Add one to give it its own tone. Other apps get your words as you say them.",
                modifier = Modifier.padding(top = 6.dp),
                fontSize = 15.sp,
                lineHeight = 22.sp,
                color = colors.onSurfaceVariant,
            )
            SlimButton(
                "Add an app",
                onClick = { navController.navigate(Routes.Settings.DictateStyleEdit(-1)) },
                modifier = Modifier.padding(top = 16.dp),
                icon = Icons.Default.Add,
            )
        }
        return@SlimPage
    }

    fun write(updated: AppStyle) {
        scope.launch { prefs.dictate.appStyles.set(styles.set(index, updated)) }
    }

    if (!style.enabled) {
        SlimCard(modifier = Modifier.padding(top = 16.dp), soft = true) {
            Text(
                "${style.name.ifBlank { "This style" }} is switched off",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                "Its apps get your words as you say them. Pick a tone to switch it on.",
                modifier = Modifier.padding(top = 4.dp),
                fontSize = 15.sp,
                lineHeight = 22.sp,
            )
            SlimButton("Switch on", onClick = { write(style.copy(enabled = true)) }, modifier = Modifier.padding(top = 14.dp))
        }
    }

    val current = SlimScreenPlan.toneOf(style)
    Column(
        modifier = Modifier.padding(top = 20.dp).selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        for (choice in ToneChoice.entries) {
            // The user's own tone is listed only while it is the one in use.
            if (choice == ToneChoice.Own && current != ToneChoice.Own) continue
            ToneCard(
                label = choice.label,
                example = if (choice == ToneChoice.Own) style.tone.trim() else choice.example,
                selected = choice == current,
                onClick = {
                    when {
                        choice == ToneChoice.Own -> navController.navigate(Routes.Settings.DictateStyleEdit(index))
                        SlimScreenPlan.replacesOwnTone(style, choice) -> replacing = choice
                        else -> write(SlimScreenPlan.withTone(style, choice))
                    }
                },
            )
        }
    }

    SlimGroup(modifier = Modifier.padding(top = 12.dp)) {
        SlimRow("Write your own tone", onClick = { navController.navigate(Routes.Settings.DictateStyleEdit(index)) })
        SlimRow(
            "Apps and layout",
            summary = summaryOf(style),
            onClick = { navController.navigate(Routes.Settings.DictateStyleEdit(index)) },
        )
    }

    replacing?.let { choice ->
        JetPrefAlertDialog(
            title = "Replace your own tone?",
            confirmLabel = "Replace",
            onConfirm = {
                write(SlimScreenPlan.withTone(style, choice))
                replacing = null
            },
            dismissLabel = "Cancel",
            onDismiss = { replacing = null },
        ) {
            Text("The tone you wrote for ${style.name.ifBlank { "this style" }} will be removed.")
        }
    }
}

/** A tone is written by a rewriting model. Says so when none can be asked, with the way to set one up. */
@Composable
private fun ColumnScope.ToneNeedsAi() {
    val prefs by FlorisPreferenceStore
    val navController = LocalNavController.current
    val rewordingOn by prefs.dictate.rewordingEnabled.collectAsState()
    val rewordingId by prefs.dictate.rewordingProviderId.collectAsState()
    val transcriptionId by prefs.dictate.transcriptionProviderId.collectAsState()
    val accounts by prefs.dictate.providerAccounts.collectAsState()

    // The same check the dictation makes before it asks for a rewording.
    val account = accounts.getOrEmpty(rewordingId)
    val preset = if (account.isCustom) {
        ProviderRegistry.custom(account.customBaseUrl, realtime = account.customRealtime)
    } else {
        ProviderRegistry.byId(account.providerId) ?: ProviderRegistry.OPENAI
    }
    val key = rewordingKeyFor(account, accounts.getOrEmpty(transcriptionId))
    val noModel = rewordingBlocker(account, preset, key) != null
    if (!noModel && rewordingOn) return

    SlimCard(modifier = Modifier.padding(top = 20.dp), soft = true) {
        Text("Tones need AI cleanup", fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text(
            if (noModel) {
                "An online AI model writes the tone. Connect an OpenRouter account to use it. " +
                    "A sentence per line works without it."
            } else {
                "AI rewriting is switched off, so no tone is applied. A sentence per line still works."
            },
            modifier = Modifier.padding(top = 4.dp),
            fontSize = 15.sp,
            lineHeight = 22.sp,
        )
        SlimButton(
            if (noModel) "Open Smart cleanup" else "Open rewriting settings",
            onClick = {
                navController.navigate(if (noModel) Routes.Settings.DictateJev else Routes.Settings.DictateRewording)
            },
            modifier = Modifier.padding(top = 14.dp),
        )
    }
}

@Composable
private fun ToneCard(label: String, example: String, selected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(24.dp)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
        shape = shape,
        color = colors.surfaceContainer,
        border = BorderStroke(2.dp, if (selected) colors.primary else Color.Transparent),
    ) {
        Column(modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, modifier = Modifier.weight(1f), fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Box(
                    Modifier
                        .size(22.dp)
                        .border(
                            width = if (selected) 7.dp else 2.dp,
                            color = if (selected) colors.primary else colors.onSurfaceVariant,
                            shape = CircleShape,
                        ),
                )
            }
            Surface(
                modifier = Modifier.padding(top = 10.dp),
                shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomEnd = 16.dp, bottomStart = 4.dp),
                color = colors.surfaceContainerHighest,
            ) {
                Text(
                    example,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    fontSize = 15.sp,
                    lineHeight = 21.sp,
                )
            }
        }
    }
}

private fun summaryOf(style: AppStyle): String {
    val apps = style.packages.size.let { if (it == 0) "No apps yet" else "$it ${if (it == 1) "app" else "apps"}" }
    return if (style.sentencesOnLines) "$apps · a sentence per line" else apps
}

/** One style: its name, tone, layout and apps. [index] is -1 for a new one. Saved with the button. */
@Composable
fun DictateStyleEditScreen(index: Int) = FlorisScreen {
    title = if (index < 0) "New style" else "Edit style"
    previewFieldVisible = false
    scrollable = false

    val prefs by FlorisPreferenceStore

    content {
        val context = LocalContext.current
        val navController = LocalNavController.current
        val coroutineScope = rememberCoroutineScope()
        val styles by prefs.dictate.appStyles.collectAsState()

        // Read once: the screen edits a copy and only the Save button writes it back.
        val initial = remember { styles.items.getOrNull(index) ?: AppStyle(name = "") }
        var name by remember { mutableStateOf(initial.name) }
        var tone by remember { mutableStateOf(initial.tone) }
        var lines by remember { mutableStateOf(initial.sentencesOnLines) }
        var enabled by remember { mutableStateOf(initial.enabled) }
        var selected by remember { mutableStateOf(initial.packages.toSet()) }
        var search by remember { mutableStateOf("") }

        val installed by produceState<List<InstalledApp>?>(initialValue = null, initial) {
            value = withContext(Dispatchers.IO) { loadInstalledApps(context, initial.packages.toSet()) }
        }
        // Your own choices on top, once, against the selection the screen opened with.
        val ordered = remember(installed) {
            installed?.sortedWith(compareBy({ it.pkg !in initial.packages }, { it.label.lowercase() }))
        }
        val filtered = remember(ordered, search) {
            val term = search.trim().lowercase()
            if (term.isEmpty()) ordered else ordered?.filter {
                it.label.lowercase().contains(term) || it.pkg.lowercase().contains(term)
            }
        }

        val listState = rememberLazyListState()
        Column(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                modifier = Modifier.weight(1f).florisScrollbar(listState, isVertical = true),
                state = listState,
            ) {
                item {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                        OutlinedTextField(
                            modifier = Modifier.fillMaxWidth(),
                            value = name,
                            onValueChange = { name = it },
                            label = { Text("Name") },
                            singleLine = true,
                            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                                capitalization = KeyboardCapitalization.Sentences,
                            ),
                        )
                        Spacer(Modifier.height(12.dp))
                        OutlinedTextField(
                            modifier = Modifier.fillMaxWidth(),
                            value = tone,
                            onValueChange = { tone = it },
                            label = { Text("Tone, in plain words") },
                            placeholder = { Text("Casual, the way you text a friend") },
                            supportingText = { Text("Blank: the model is not asked for a tone.") },
                            minLines = 3,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for ((label, text) in TonePresets) {
                                AssistChip(onClick = { tone = text }, label = { Text(label) })
                            }
                        }
                    }
                }
                item {
                    JetPrefListItem(
                        modifier = Modifier.rippleClickable { enabled = !enabled },
                        text = "Use this style",
                        secondaryText = "Off: these apps get your words as you say them.",
                        trailing = { Switch(checked = enabled, onCheckedChange = null) },
                    )
                }
                item {
                    JetPrefListItem(
                        modifier = Modifier.rippleClickable { lines = !lines },
                        text = "A sentence per line",
                        secondaryText = "New line instead of a full stop. Question and exclamation marks stay.",
                        trailing = { Switch(checked = lines, onCheckedChange = null) },
                    )
                }
                item {
                    Text(
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
                        text = "Apps (${selected.size})",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                item {
                    OutlinedTextField(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                        value = search,
                        onValueChange = { search = it },
                        placeholder = { Text("Search apps") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        singleLine = true,
                    )
                }
                if (filtered == null) {
                    item {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) { CircularProgressIndicator() }
                    }
                } else {
                    items(filtered, key = { it.pkg }) { app ->
                        JetPrefListItem(
                            modifier = Modifier.rippleClickable {
                                selected = if (app.pkg in selected) selected - app.pkg else selected + app.pkg
                            },
                            icon = {
                                if (app.icon != null) {
                                    FlorisCanvasIcon(drawable = app.icon, modifier = Modifier.size(32.dp))
                                } else {
                                    Spacer(modifier = Modifier.size(32.dp))
                                }
                            },
                            text = app.label,
                            secondaryText = app.pkg,
                            singleLineSecondaryText = true,
                            trailing = { Checkbox(checked = app.pkg in selected, onCheckedChange = null) },
                        )
                    }
                }
                item { Spacer(Modifier.height(8.dp)) }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (index >= 0) {
                    OutlinedButton(onClick = {
                        coroutineScope.launch { prefs.dictate.appStyles.set(styles.removeAt(index)) }
                        navController.popBackStack()
                    }) { Text("Delete") }
                }
                Spacer(Modifier.weight(1f))
                Button(
                    enabled = name.isNotBlank(),
                    onClick = {
                        val style = initial.copy(
                            name = name.trim(),
                            tone = tone.trim(),
                            sentencesOnLines = lines,
                            enabled = enabled,
                            packages = selected.sorted(),
                        )
                        coroutineScope.launch {
                            prefs.dictate.appStyles.set(if (index < 0) styles.add(style) else styles.set(index, style))
                        }
                        navController.popBackStack()
                    },
                ) { Text("Save") }
            }
        }
    }
}
