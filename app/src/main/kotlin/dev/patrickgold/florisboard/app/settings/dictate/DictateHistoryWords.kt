/*
 * Local addition: save words from a history entry, either as custom words (the speech model's vocabulary) or as
 * a word replacement. Opened from the entry's detail dialog.
 */

package dev.patrickgold.florisboard.app.settings.dictate

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import dev.patrickgold.florisboard.app.FlorisPreferenceStore
import dev.patrickgold.florisboard.dictate.data.mappings.DictateMappings
import dev.patrickgold.florisboard.dictate.data.prompts.CustomWordList
import dev.patrickgold.jetpref.material.ui.JetPrefAlertDialog
import kotlinx.coroutines.launch
import org.florisboard.lib.compose.florisDialogScroll

/** The punctuation around a word is not part of it: "Chen." is saved as "Chen". Inner marks (O'Brien) stay. */
private fun String.asWord(): String = trim { !it.isLetterOrDigit() }

/**
 * Pick words from [text] by tapping them, then save them. Tapping the word next to the selection extends it,
 * so a name of several words ("Next Cloud") is one selection; a replacement needs exactly that phrase.
 * [heardText] is the version before any rewording, when there is one, offered because that is what the speech
 * model actually heard.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SaveWordsDialog(text: String, heardText: String?, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefsStore by FlorisPreferenceStore
    val dictate = prefsStore.dictate
    val colors = MaterialTheme.colorScheme

    var useHeard by remember { mutableStateOf(false) }
    val source = if (useHeard && heardText != null) heardText else text
    val words = remember(source) { source.split(' ', '\n', '\t').map { it.asWord() }.filter { it.isNotEmpty() } }

    // The selection is a run of neighbouring words, start..end inclusive.
    var start by remember(source) { mutableStateOf(-1) }
    var end by remember(source) { mutableStateOf(-1) }
    var instead by remember { mutableStateOf("") }

    fun tap(i: Int) {
        when {
            start < 0 -> { start = i; end = i }
            i == end + 1 -> end = i
            i == start - 1 -> start = i
            i == start && start == end -> { start = -1; end = -1 }
            i == start -> start += 1
            i == end -> end -= 1
            else -> { start = i; end = i }
        }
    }

    val phrase = if (start >= 0) words.subList(start, end + 1).joinToString(" ") else ""

    fun toast(message: String) = Toast.makeText(context, message, Toast.LENGTH_SHORT).show()

    fun saveCustomWord() {
        scope.launch {
            val report = CustomWordList.plan(dictate.customWords.get(), phrase)
            when {
                report.merged != null -> {
                    dictate.customWords.set(report.merged!!)
                    toast("Saved “$phrase” as a custom word")
                    start = -1; end = -1
                }
                report.alreadyKnown > 0 -> toast("“$phrase” is already a custom word")
                report.didNotFit > 0 -> toast("The custom word list is full")
                else -> toast("That cannot be a custom word")
            }
        }
    }

    fun saveReplacement() {
        val to = instead.trim()
        if (phrase.isEmpty() || to.isEmpty()) return
        scope.launch {
            val mappings = dictate.customMappings.get()
            val same = mappings.items.indexOfFirst { it.from.equals(phrase, ignoreCase = true) }
            dictate.customMappings.set(
                if (same >= 0) mappings.set(same, mappings.items[same].copy(to = to))
                else mappings.add(DictateMappings.Mapping(from = phrase, to = to)),
            )
            toast("“$phrase” → “$to”" + if (same >= 0) " (updated)" else "")
            start = -1; end = -1
            instead = ""
        }
    }

    JetPrefAlertDialog(
        scrollModifier = florisDialogScroll(),
        title = "Save words",
        dismissLabel = "Done",
        onDismiss = onDismiss,
    ) {
        Column {
            Text(
                "Tap a word, or several next to each other, to save them.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
            if (heardText != null) {
                Row(modifier = Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !useHeard, onClick = { useHeard = false }, label = { Text("Result") })
                    FilterChip(selected = useHeard, onClick = { useHeard = true }, label = { Text("As heard") })
                }
            }
            Spacer(Modifier.height(8.dp))
            Column(modifier = Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState())) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    words.forEachIndexed { i, word ->
                        FilterChip(
                            selected = start >= 0 && i in start..end,
                            onClick = { tap(i) },
                            label = { Text(word) },
                        )
                    }
                }
            }
            if (phrase.isNotEmpty()) {
                Spacer(Modifier.height(14.dp))
                Text(phrase, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                FilledTonalButton(onClick = { saveCustomWord() }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.MenuBook, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Save as custom word")
                }
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = instead,
                    onValueChange = { instead = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Or write instead") },
                    shape = RoundedCornerShape(16.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done, capitalization = KeyboardCapitalization.None),
                    keyboardActions = KeyboardActions(onDone = { saveReplacement() }),
                )
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = { saveReplacement() },
                    enabled = instead.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Default.SwapHoriz, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Add replacement")
                }
            }
        }
    }
}
