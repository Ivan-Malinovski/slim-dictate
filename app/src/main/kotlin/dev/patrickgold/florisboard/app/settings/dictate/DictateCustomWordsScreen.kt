/*
 * Local addition: a Custom words screen in the style of the replacements screen. Add a word in one field, see how
 * much of the prompt budget is used, tap a word to take it out. The old text editor, with import and export, is
 * still one tap away at the bottom (CustomWordsSection).
 */

package dev.patrickgold.florisboard.app.settings.dictate

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.patrickgold.florisboard.app.FlorisPreferenceStore
import dev.patrickgold.florisboard.dictate.data.prompts.CustomWordList
import dev.patrickgold.florisboard.lib.compose.FlorisScreen
import dev.patrickgold.jetpref.datastore.model.collectAsState
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DictateCustomWordsScreen() = FlorisScreen {
    title = "Custom words"
    previewFieldVisible = true
    iconSpaceReserved = true

    val prefs by FlorisPreferenceStore

    content {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val colors = MaterialTheme.colorScheme
        val keyboard = LocalSoftwareKeyboardController.current
        val raw by prefs.dictate.customWords.collectAsState()
        val words = remember(raw) { CustomWordList.parse(raw) }
        val tokens = remember(words) { CustomWordList.estimateTokens(words) }
        var input by remember { mutableStateOf("") }

        fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()

        fun add() {
            val text = input.trim()
            if (text.isEmpty()) return
            scope.launch {
                val report = CustomWordList.plan(prefs.dictate.customWords.get(), text)
                when {
                    report.merged != null -> {
                        prefs.dictate.customWords.set(report.merged!!)
                        input = ""
                        keyboard?.hide()
                    }
                    report.alreadyKnown > 0 -> toast("Already in the list")
                    report.didNotFit > 0 -> toast("The list is full")
                    else -> toast("That cannot be a custom word")
                }
            }
        }

        fun remove(word: String) {
            scope.launch {
                val current = prefs.dictate.customWords.get()
                // Written back the way the list was: one word per line stays one word per line.
                val separator = if (current.contains('\n')) "\n" else ", "
                prefs.dictate.customWords.set(CustomWordList.parse(current).filterNot { it == word }.joinToString(separator))
            }
        }

        Card(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth(),
            shape = RoundedCornerShape(28.dp),
            colors = CardDefaults.cardColors(containerColor = colors.primaryContainer, contentColor = colors.onPrimaryContainer),
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text("Add a word", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    "Names and terms the speech model should spell right. Several at once: separate them with commas.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onPrimaryContainer.copy(alpha = 0.75f),
                    modifier = Modifier.padding(top = 2.dp, bottom = 12.dp),
                )
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Word or name") },
                    placeholder = { Text("Unraid") },
                    shape = RoundedCornerShape(16.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done, capitalization = KeyboardCapitalization.None),
                    keyboardActions = KeyboardActions(onDone = { add() }),
                )
                Spacer(Modifier.height(12.dp))
                Button(onClick = { add() }, enabled = input.isNotBlank(), modifier = Modifier.align(Alignment.End)) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Add")
                }
            }
        }

        if (words.isEmpty()) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                IconDisc(Icons.Default.MenuBook, container = colors.secondaryContainer, content = colors.onSecondaryContainer, size = 56)
                Spacer(Modifier.height(12.dp))
                Text("No custom words yet", style = MaterialTheme.typography.titleSmall)
                Text(
                    "Add a name above, or save one from a dictation in History.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        } else {
            SectionLabel("${words.size} ${if (words.size == 1) "word" else "words"}")
            Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                LinearProgressIndicator(
                    progress = { (tokens.toFloat() / CustomWordList.TOKEN_BUDGET).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                    color = if (tokens >= CustomWordList.WARN_TOKENS) colors.error else colors.primary,
                )
                Text(
                    "About $tokens of ${CustomWordList.TOKEN_BUDGET} tokens of the speech prompt",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    // Alphabetical here; the list itself keeps its order.
                    words.sortedBy { it.lowercase() }.forEach { word ->
                        InputChip(
                            selected = false,
                            onClick = { remove(word) },
                            label = { Text(word) },
                            trailingIcon = { Icon(Icons.Default.Close, contentDescription = "Remove $word", modifier = Modifier.size(16.dp)) },
                        )
                    }
                }
                Text(
                    "Tap a word to remove it.",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }

        // The text editor with import and export, for long lists.
        SectionLabel("Edit as text, import, export")
        CustomWordsSection(prefs.dictate.customWords)
        Spacer(Modifier.height(16.dp))
    }
}
