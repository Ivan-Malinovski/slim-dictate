// Added for Slim Dictate (see README.md).
// The Dictionary tab: the words to spell right and the spoken shortcuts, which upstream keeps on two settings
// screens. Those screens are still one tap away, for text editing, search, import and export.

package dev.patrickgold.florisboard.app.settings.slim

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.patrickgold.florisboard.app.FlorisPreferenceStore
import dev.patrickgold.florisboard.app.LocalNavController
import dev.patrickgold.florisboard.app.Routes
import dev.patrickgold.florisboard.app.settings.dictate.MappingEditorDialog
import dev.patrickgold.florisboard.dictate.data.mappings.DictateMappings
import dev.patrickgold.florisboard.dictate.data.prompts.CustomWordList
import dev.patrickgold.florisboard.dictate.jev.CorrectionLearning
import dev.patrickgold.florisboard.dictate.provider.ProviderRegistry
import dev.patrickgold.jetpref.datastore.model.collectAsState
import kotlinx.coroutines.launch

@Composable
fun SlimDictionaryScreen(startTab: Int, add: Boolean) = SlimPage(
    title = "Dictionary",
    subtitle = "Teach Slim Dictate your names and shortcuts.",
) {
    var tab by rememberSaveable { mutableIntStateOf(startTab.coerceIn(0, 1)) }
    // Opened to add something: do that once, not again after a rotation or a return to the tab.
    var addPending by rememberSaveable { mutableStateOf(add) }

    SlimSegments(
        options = listOf("My words", "Shortcuts"),
        selected = tab,
        onSelect = { tab = it },
        modifier = Modifier.padding(top = 20.dp).widthIn(max = 480.dp),
    )
    if (tab == 0) {
        Words(startAdding = addPending, onAddStarted = { addPending = false })
    } else {
        Shortcuts(startAdding = addPending, onAddStarted = { addPending = false })
    }
}

@Composable
private fun Words(startAdding: Boolean, onAddStarted: () -> Unit) {
    val prefs by FlorisPreferenceStore
    val context = LocalContext.current
    val navController = LocalNavController.current
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme
    val focus = remember { FocusRequester() }
    val raw by prefs.dictate.customWords.collectAsState()
    val words = remember(raw) { CustomWordList.parse(raw).sortedBy { it.lowercase() } }
    var input by rememberSaveable { mutableStateOf("") }

    val providerId by prefs.dictate.transcriptionProviderId.collectAsState()
    val accounts by prefs.dictate.providerAccounts.collectAsState()
    val cleanupOn by prefs.dictate.jevEnabled.collectAsState()
    val nameFixOn by prefs.dictate.jevTermRepair.collectAsState()
    val screenNamesOn by prefs.dictate.jevScreenVocab.collectAsState()
    val learningOn by prefs.dictate.jevLearnWords.collectAsState()
    val cleanupKey by prefs.dictate.jevApiKey.collectAsState()
    val rawFixes by prefs.dictate.jevCorrections.collectAsState()
    val fixes = remember(rawFixes) { CorrectionLearning.parse(rawFixes).asReversed() }
    // The same key choice as DictateJev.apiKey.
    val hasKey = cleanupKey.isNotBlank() || !accounts["openrouter"]?.apiKey.isNullOrBlank()
    val used = SlimScreenPlan.customWordsUsed(
        onDevice = providerId == ProviderRegistry.LOCAL.id,
        cleanupOn = cleanupOn,
        nameFixOn = nameFixOn,
        hasCleanupKey = hasKey,
    )

    LaunchedEffect(startAdding) {
        if (startAdding) {
            focus.requestFocus()
            onAddStarted()
        }
    }

    fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()

    fun addWords() {
        val text = input.trim()
        if (text.isEmpty()) return
        scope.launch {
            val report = CustomWordList.plan(prefs.dictate.customWords.get(), text)
            val merged = report.merged
            when {
                merged != null -> {
                    prefs.dictate.customWords.set(merged)
                    input = ""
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

    fun forget(fix: CorrectionLearning.Fix) {
        scope.launch {
            val current = CorrectionLearning.parse(prefs.dictate.jevCorrections.get())
            prefs.dictate.jevCorrections.set(CorrectionLearning.serialize(current.filterNot { it.heard == fix.heard }))
        }
    }

    SlimColumns(
        start = {
            if (!used) {
                SlimNotice(
                    "Your phone's speech engine needs Smart cleanup, with an OpenRouter account, to use these words.",
                    action = "Set up",
                    onAction = { navController.navigate(Routes.Settings.DictateJev) },
                    modifier = Modifier.padding(top = 16.dp),
                )
            }

            SlimSectionLabel("Add a name or word")
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                TextField(
                    value = input,
                    onValueChange = { input = it },
                    modifier = Modifier.weight(1f).focusRequester(focus),
                    singleLine = true,
                    placeholder = { Text("For example, Siobhan") },
                    shape = RoundedCornerShape(18.dp),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = colors.surfaceContainer,
                        unfocusedContainerColor = colors.surfaceContainer,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                    ),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { addWords() }),
                )
                SlimButton("Add", onClick = { addWords() }, enabled = input.isNotBlank())
            }
        },
        end = {
            SlimSectionLabel("Your words")
            if (words.isEmpty()) {
                EmptyList("No words yet. The ones you add show up here.")
            } else {
                SlimGroup {
                    words.forEach { word -> RemovableRow(word, onRemove = { remove(word) }) }
                }
            }

            if (fixes.isNotEmpty()) {
                SlimSectionLabel("From your corrections")
                SlimGroup {
                    fixes.forEach { fix ->
                        RemovableRow(
                            "${fix.heard} → ${fix.meant}",
                            summary = if (fix.count < CorrectionLearning.AFTER) "Seen once, not used yet" else null,
                            onRemove = { forget(fix) },
                        )
                    }
                }
            }
        },
        below = {
            // Learning takes names read from the screen, so it needs every one of these.
            if (cleanupOn && nameFixOn && screenNamesOn && learningOn && hasKey) {
                SlimCard(modifier = Modifier.padding(top = 12.dp), soft = true) {
                    Text("It learns as you go", fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "When a name on your screen has been fixed three times, it gets added here.",
                        modifier = Modifier.padding(top = 4.dp),
                        fontSize = 15.sp,
                        lineHeight = 22.sp,
                    )
                }
            }

            SlimRow(
                "Edit as text, import or export",
                onClick = { navController.navigate(Routes.Settings.DictateCustomWords) },
                modifier = Modifier.padding(top = 12.dp),
                shape = RoundedCornerShape(22.dp),
            )
        },
    )
}

@Composable
private fun RemovableRow(title: String, onRemove: () -> Unit, summary: String? = null) {
    val colors = MaterialTheme.colorScheme
    Surface(modifier = Modifier.fillMaxWidth(), shape = SlimRowShape, color = colors.surfaceContainer) {
        Row(
            modifier = Modifier.heightIn(min = 60.dp).padding(start = 18.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                if (summary != null) Text(summary, fontSize = 14.sp, color = colors.onSurfaceVariant)
            }
            IconButton(onClick = onRemove) {
                Icon(Icons.Default.Close, contentDescription = "Remove $title", tint = colors.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun Shortcuts(startAdding: Boolean, onAddStarted: () -> Unit) {
    val prefs by FlorisPreferenceStore
    val navController = LocalNavController.current
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme
    val mappings by prefs.dictate.customMappings.collectAsState()
    // The shortcut being edited; -1 is a new one, null is no dialog.
    var editing by rememberSaveable { mutableStateOf<Int?>(null) }

    LaunchedEffect(startAdding) {
        if (startAdding) {
            editing = -1
            onAddStarted()
        }
    }

    fun write(updated: DictateMappings) {
        scope.launch { prefs.dictate.customMappings.set(updated) }
    }

    SlimColumns(
        start = {
            Text(
                "Say the short phrase. Slim Dictate types the long one.",
                modifier = Modifier.padding(start = 4.dp, top = 20.dp),
                fontSize = 15.sp,
                lineHeight = 22.sp,
                color = colors.onSurfaceVariant,
            )
        },
        end = {
            if (mappings.items.isEmpty()) {
                EmptyList("No shortcuts yet.", modifier = Modifier.padding(top = 12.dp))
            } else {
                SlimGroup(modifier = Modifier.padding(top = 12.dp)) {
                    mappings.items.forEachIndexed { index, mapping ->
                        Surface(
                            onClick = { editing = index },
                            modifier = Modifier.fillMaxWidth(),
                            shape = SlimRowShape,
                            color = colors.surfaceContainer,
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
                                Text("You say “${mapping.from}”", fontSize = 14.sp, color = colors.onSurfaceVariant)
                                Text(
                                    mapping.to.ifBlank { "Nothing (the words are removed)" },
                                    modifier = Modifier.padding(top = 4.dp),
                                    fontSize = 17.sp,
                                    lineHeight = 23.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }
            }
        },
        // The explanation starts 20 down, the list beside it 12.
        endShift = 8.dp,
        below = {
            SlimButton(
                "New shortcut",
                onClick = { editing = -1 },
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                icon = Icons.Default.Add,
            )
            SlimRow(
                "Search, import or export",
                onClick = { navController.navigate(Routes.Settings.DictateMappings) },
                modifier = Modifier.padding(top = 12.dp),
                shape = RoundedCornerShape(22.dp),
            )
        },
    )

    editing?.let { index ->
        val existing = mappings.items.getOrNull(index)
        MappingEditorDialog(
            mapping = existing ?: DictateMappings.Mapping(from = "", to = ""),
            onDismiss = { editing = null },
            onSave = { saved ->
                if (saved.from.isNotBlank()) {
                    // A new shortcut for a phrase that already has one replaces it.
                    val target = if (existing != null) {
                        index
                    } else {
                        mappings.items.indexOfFirst { it.from.equals(saved.from, ignoreCase = true) }
                    }
                    write(if (target >= 0) mappings.set(target, saved) else mappings.add(saved))
                }
                editing = null
            },
            onDelete = if (existing != null) {
                { write(mappings.removeAt(index)); editing = null }
            } else {
                null
            },
        )
    }
}

@Composable
private fun EmptyList(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier = modifier.padding(start = 4.dp),
        fontSize = 15.sp,
        lineHeight = 22.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
