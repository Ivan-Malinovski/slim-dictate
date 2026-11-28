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

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.patrickgold.florisboard.app.FlorisPreferenceStore
import dev.patrickgold.florisboard.app.LocalNavController
import dev.patrickgold.florisboard.app.Routes
import dev.patrickgold.florisboard.dictate.styles.AppStyle
import dev.patrickgold.florisboard.dictate.styles.AppStyles
import dev.patrickgold.florisboard.lib.compose.FlorisScreen
import dev.patrickgold.jetpref.datastore.model.collectAsState
import dev.patrickgold.jetpref.material.ui.JetPrefListItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.florisboard.lib.compose.FlorisCanvasIcon
import org.florisboard.lib.compose.florisScrollbar
import org.florisboard.lib.compose.rippleClickable

/** Starting points for the tone box: tapping one fills it, and it can be edited from there. */
private val TonePresets = listOf(
    "Casual" to AppStyles.CHAT_TONE,
    "Professional" to "Clear and polite, complete sentences, no slang. Do not make it longer.",
    "Short and direct" to "As short as it can be while keeping everything that was said. Drop pleasantries and padding.",
)

/** The list of styles: what each one is for, an on/off switch, and a way to add one. */
@Composable
fun DictateStylesScreen() = FlorisScreen {
    title = "Styles per app"
    previewFieldVisible = false
    iconSpaceReserved = true

    val prefs by FlorisPreferenceStore

    content {
        val navController = LocalNavController.current
        val coroutineScope = rememberCoroutineScope()
        val styles by prefs.dictate.appStyles.collectAsState()

        Text(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            text = "A style changes how a dictation reads in the apps you give it: the tone the model " +
                "writes in, and whether each sentence goes on its own line without a full stop. " +
                "An app with no style is left as it is.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        for ((index, style) in styles.items.withIndex()) {
            Card(
                modifier = Modifier
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .fillMaxWidth()
                    .clickable { navController.navigate(Routes.Settings.DictateStyleEdit(index)) },
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            ) {
                Row(
                    modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            style.name.ifBlank { "Untitled" },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            summaryOf(style),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Switch(
                        checked = style.enabled,
                        onCheckedChange = { on ->
                            coroutineScope.launch { prefs.dictate.appStyles.set(styles.set(index, style.copy(enabled = on))) }
                        },
                    )
                }
            }
        }
        Button(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            onClick = { navController.navigate(Routes.Settings.DictateStyleEdit(-1)) },
        ) {
            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.size(8.dp))
            Text("Add a style")
        }
        Spacer(Modifier.height(16.dp))
    }
}

private fun summaryOf(style: AppStyle): String {
    val apps = style.packages.size.let { if (it == 0) "No apps yet" else "$it ${if (it == 1) "app" else "apps"}" }
    val parts = buildList {
        add(apps)
        if (style.wantsTone) add("tone")
        if (style.sentencesOnLines) add("a sentence per line")
    }
    return parts.joinToString(" · ")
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
