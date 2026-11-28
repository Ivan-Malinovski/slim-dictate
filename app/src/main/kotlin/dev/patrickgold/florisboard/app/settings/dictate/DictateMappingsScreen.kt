/*
 * Copyright (C) 2026 DevEmperor (Dictate)
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 */

// Modified for Slim Dictate (see README.md).

package dev.patrickgold.florisboard.app.settings.dictate

import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import dev.patrickgold.florisboard.R
import dev.patrickgold.florisboard.app.settings.search.settingsSearchAnchor
import dev.patrickgold.florisboard.app.FlorisPreferenceStore
import dev.patrickgold.florisboard.dictate.data.mappings.DictateMappings
import dev.patrickgold.florisboard.dictate.data.mappings.DictateMappingsText
import dev.patrickgold.florisboard.lib.compose.FlorisScreen
import dev.patrickgold.florisboard.lib.compose.SwitchRow
import dev.patrickgold.jetpref.datastore.model.collectAsState
import dev.patrickgold.jetpref.datastore.ui.Preference
import dev.patrickgold.jetpref.datastore.ui.PreferenceGroup
import dev.patrickgold.jetpref.material.ui.JetPrefAlertDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.florisboard.lib.android.showLongToast
import org.florisboard.lib.compose.FlorisIconButton
import org.florisboard.lib.compose.florisDialogScroll
import org.florisboard.lib.compose.stringRes

/**
 * Manager for the custom find-and-replace dictionary (issue #129): a list of `from → to` rules applied
 * deterministically to every finished transcript before it is inserted. Distinct from "Custom words",
 * which only biases the speech model's prompt. Each rule can match whole words only and/or case-sensitively.
 */
@Composable
fun DictateMappingsScreen() = FlorisScreen {
    title = "Word replacements"
    // Show the keyboard-test field so find-and-replace rules can be tried out live (same as the other
    // dictate settings pages).
    previewFieldVisible = true
    iconSpaceReserved = true

    val prefs by FlorisPreferenceStore
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val mappings by prefs.dictate.customMappings.collectAsState()

    // Index of the rule being edited; -1 = adding a new one; null = dialog closed. Declared out here
    // because the overflow menu and the content share it.
    var editingIndex by remember { mutableStateOf<Int?>(null) }
    // Rules read out of a file, waiting for the user to confirm what they would do (issue #389).
    var pendingImport by remember { mutableStateOf<DictateMappingsText.ImportReport?>(null) }

    fun write(updated: DictateMappings) {
        scope.launch { prefs.dictate.customMappings.set(updated) }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val report = withContext(Dispatchers.IO) {
                readText(context, uri)?.let { DictateMappingsText.plan(prefs.dictate.customMappings.get(), it) }
            }
            when {
                report == null -> context.showLongToast(R.string.dictate__file_unreadable)
                report.added.isEmpty() && report.alreadyKnown == 0 ->
                    context.showLongToast(R.string.dictate__mappings_import_empty)
                else -> pendingImport = report
            }
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/tab-separated-values"),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val text = DictateMappingsText.format(prefs.dictate.customMappings.get().items)
            val ok = withContext(Dispatchers.IO) { writeText(context, uri, text) }
            context.showLongToast(
                if (ok) R.string.dictate__file_export_done else R.string.dictate__file_export_failed,
            )
        }
    }

    actions {
        var menuExpanded by remember { mutableStateOf(false) }
        FlorisIconButton(
            onClick = { menuExpanded = true },
            icon = Icons.Default.MoreVert,
        )
        DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
            DropdownMenuItem(
                leadingIcon = { Icon(Icons.Default.FileDownload, contentDescription = null) },
                text = { Text(stringRes(R.string.dictate__mappings_import)) },
                onClick = {
                    menuExpanded = false
                    // A rules file is tab-separated text; the octet-stream fallback is there because
                    // plenty of SAF providers hand any unfamiliar extension over as opaque bytes.
                    importLauncher.launch(arrayOf("text/*", "application/octet-stream"))
                },
            )
            DropdownMenuItem(
                leadingIcon = { Icon(Icons.Default.FileUpload, contentDescription = null) },
                text = { Text(stringRes(R.string.dictate__mappings_export)) },
                onClick = {
                    menuExpanded = false
                    exportLauncher.launch(context.getString(R.string.dictate__mappings_export_filename))
                },
            )
        }
    }

    content {
        // --- Local addition: add a rule right here, no dialog; the list below is alphabetical ---------------
        val colors = MaterialTheme.colorScheme
        var newFrom by remember { mutableStateOf("") }
        var newTo by remember { mutableStateOf("") }
        var query by remember { mutableStateOf("") }
        val toFocus = remember { FocusRequester() }
        val keyboard = LocalSoftwareKeyboardController.current

        fun addRule() {
            val from = newFrom.trim()
            if (from.isEmpty()) return
            val same = mappings.items.indexOfFirst { it.from.equals(from, ignoreCase = true) }
            // Saying the same thing again changes what it becomes instead of adding a second rule.
            write(
                if (same >= 0) mappings.set(same, mappings.items[same].copy(to = newTo.trim()))
                else mappings.add(DictateMappings.Mapping(from = from, to = newTo.trim())),
            )
            newFrom = ""
            newTo = ""
            keyboard?.hide()
        }

        Card(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth(),
            shape = RoundedCornerShape(28.dp),
            colors = CardDefaults.cardColors(containerColor = colors.primaryContainer, contentColor = colors.onPrimaryContainer),
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text("Add a replacement", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    "When the dictation contains the first, it is written as the second.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onPrimaryContainer.copy(alpha = 0.75f),
                    modifier = Modifier.padding(top = 2.dp, bottom = 12.dp),
                )
                OutlinedTextField(
                    value = newFrom,
                    onValueChange = { newFrom = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Heard as") },
                    placeholder = { Text("Next Cloud") },
                    shape = RoundedCornerShape(16.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next, capitalization = KeyboardCapitalization.None),
                    keyboardActions = KeyboardActions(onNext = { toFocus.requestFocus() }),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = newTo,
                    onValueChange = { newTo = it },
                    modifier = Modifier.fillMaxWidth().focusRequester(toFocus),
                    singleLine = true,
                    label = { Text("Write instead") },
                    placeholder = { Text("Nextcloud") },
                    shape = RoundedCornerShape(16.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done, capitalization = KeyboardCapitalization.None),
                    keyboardActions = KeyboardActions(onDone = { addRule() }),
                )
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = { addRule() },
                    enabled = newFrom.isNotBlank(),
                    modifier = Modifier.align(Alignment.End),
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Add")
                }
            }
        }

        val rules = mappings.items
        if (rules.isEmpty()) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                IconDisc(Icons.Default.SwapHoriz, container = colors.secondaryContainer, content = colors.onSecondaryContainer, size = 56)
                Spacer(Modifier.height(12.dp))
                Text("No replacements yet", style = MaterialTheme.typography.titleSmall)
                Text(
                    "Add the first one above, for a name the speech model keeps spelling wrong.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        } else {
            SectionLabel("${rules.size} ${if (rules.size == 1) "rule" else "rules"}")
            if (rules.size > 6) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth(),
                    singleLine = true,
                    placeholder = { Text("Search rules") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    shape = RoundedCornerShape(28.dp),
                )
            }
            val q = query.trim()
            // Alphabetical by what is heard, so a rule is easy to find. Only the display is sorted: the stored order is
            // the order the rules run in, and the index here is the rule's real position in it.
            rules.withIndex().sortedBy { it.value.from.lowercase() }
                .filter { q.isEmpty() || it.value.from.contains(q, ignoreCase = true) || it.value.to.contains(q, ignoreCase = true) }
                .forEach { (index, m) ->
                    Card(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth().clickable { editingIndex = index },
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = colors.surfaceContainer),
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(m.from, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f, fill = false))
                                Icon(
                                    Icons.AutoMirrored.Filled.ArrowForward,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                    tint = colors.primary,
                                )
                                Text(
                                    m.to.ifBlank { "(removed)" },
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (m.to.isBlank()) colors.onSurfaceVariant else colors.onSurface,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                            }
                            // Only what differs from the usual (whole word, any case) is worth a line.
                            val notes = listOfNotNull(
                                if (!m.wholeWord) stringRes(R.string.dictate__mappings_opt_substring) else null,
                                if (m.matchCase) stringRes(R.string.dictate__mappings_opt_casesensitive) else null,
                            )
                            if (notes.isNotEmpty()) {
                                Text(
                                    notes.joinToString(" · "),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 4.dp),
                                )
                            }
                        }
                    }
                }
        }
        Spacer(Modifier.height(16.dp))

        pendingImport?.let { report ->
            ImportMappingsDialog(
                report = report,
                onDismiss = { pendingImport = null },
                onConfirm = {
                    pendingImport = null
                    write(report.merged)
                    scope.launch {
                        context.showLongToast(
                            R.string.dictate__mappings_import_done,
                            "count" to report.added.size,
                        )
                    }
                },
            )
        }

        editingIndex?.let { idx ->
            val existing = mappings.items.getOrNull(idx)
            MappingEditorDialog(
                mapping = existing ?: DictateMappings.Mapping(from = "", to = ""),
                onDismiss = { editingIndex = null },
                onSave = { m ->
                    write(if (existing != null) mappings.set(idx, m) else mappings.add(m))
                    editingIndex = null
                },
                onDelete = if (existing != null) {
                    { write(mappings.removeAt(idx)); editingIndex = null }
                } else {
                    null
                },
            )
        }
    }
}

// Slim Dictate: the Dictionary tab opens this editor too.
@Composable
internal fun MappingEditorDialog(
    mapping: DictateMappings.Mapping,
    onDismiss: () -> Unit,
    onSave: (DictateMappings.Mapping) -> Unit,
    onDelete: (() -> Unit)?,
) {
    var from by remember { mutableStateOf(mapping.from) }
    var to by remember { mutableStateOf(mapping.to) }
    var matchCase by remember { mutableStateOf(mapping.matchCase) }
    var wholeWord by remember { mutableStateOf(mapping.wholeWord) }

    JetPrefAlertDialog(
        scrollModifier = florisDialogScroll(),
        title = stringRes(R.string.dictate__mappings_editor_title),
        confirmLabel = stringRes(R.string.action__ok),
        dismissLabel = stringRes(R.string.action__cancel),
        neutralLabel = if (onDelete != null) stringRes(R.string.action__delete) else null,
        onConfirm = {
            // Empty "from" rules are skipped at apply time; an empty "to" is valid (removes the word).
            onSave(mapping.copy(from = from.trim(), to = to, matchCase = matchCase, wholeWord = wholeWord))
        },
        onDismiss = onDismiss,
        onNeutral = { onDelete?.invoke() },
    ) {
        Column {
            OutlinedTextField(
                value = from,
                onValueChange = { from = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text(stringRes(R.string.dictate__mappings_field_from)) },
                placeholder = { Text(stringRes(R.string.dictate__mappings_field_from_placeholder)) },
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = to,
                onValueChange = { to = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text(stringRes(R.string.dictate__mappings_field_to)) },
                placeholder = { Text(stringRes(R.string.dictate__mappings_field_to_placeholder)) },
            )
            Spacer(Modifier.height(4.dp))
            SwitchRow(
                title = stringRes(R.string.dictate__mappings_wholeword_title),
                summary = stringRes(R.string.dictate__mappings_wholeword_summary),
                checked = wholeWord,
                onCheckedChange = { wholeWord = it },
            )
            SwitchRow(
                title = stringRes(R.string.dictate__mappings_matchcase_title),
                summary = stringRes(R.string.dictate__mappings_matchcase_summary),
                checked = matchCase,
                onCheckedChange = { matchCase = it },
            )
        }
    }
}

/**
 * What an imported rules file would do, before it does it.
 *
 * Rules are cheap — no tokens, no length limit — so this dialog is shorter than the word list's. It is
 * still a dialog rather than a toast, because a file can carry hundreds of rules that rewrite every
 * transcript from here on, and "undo" for that is deleting them one at a time.
 */
@Composable
private fun ImportMappingsDialog(
    report: DictateMappingsText.ImportReport,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    JetPrefAlertDialog(
        // Same width as the word-list dialogs; a rule is wider than a word and wraps badly otherwise.
        modifier = Modifier.fillMaxWidth(0.96f),
        properties = DialogProperties(usePlatformDefaultWidth = false),
        scrollModifier = florisDialogScroll(),
        title = stringRes(R.string.dictate__mappings_import_title),
        confirmLabel = stringRes(R.string.action__add),
        dismissLabel = stringRes(R.string.action__cancel),
        onConfirm = onConfirm,
        onDismiss = onDismiss,
    ) {
        Column {
            Text(stringRes(R.string.dictate__mappings_import_message, "count" to report.added.size))
            if (report.alreadyKnown > 0) {
                Text(
                    modifier = Modifier.padding(top = 4.dp),
                    text = stringRes(R.string.dictate__mappings_import_known, "count" to report.alreadyKnown),
                )
            }
            if (report.unusable > 0) {
                Text(
                    modifier = Modifier.padding(top = 4.dp),
                    text = stringRes(R.string.dictate__mappings_import_unusable, "count" to report.unusable),
                )
            }
            if (report.added.isNotEmpty()) {
                Text(
                    modifier = Modifier.padding(top = 8.dp),
                    text = report.added.take(6).joinToString("\n") { "${it.from}  \u2192  ${it.to.ifBlank { "\u2205" }}" } +
                        if (report.added.size > 6) "\n…" else "",
                    fontStyle = FontStyle.Italic,
                )
            }
            Text(
                modifier = Modifier.padding(top = 8.dp),
                text = stringRes(R.string.dictate__mappings_import_format),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
