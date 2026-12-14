package dev.patrickgold.florisboard.dictate.jev

import android.util.Log
import dev.patrickgold.florisboard.dictate.overlay.DictateAccessibilityService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import dev.patrickgold.florisboard.app.FlorisPreferenceModel
import dev.patrickgold.florisboard.dictate.customWordList

/** Glue between the preferences, the controller and the Jev gate / local rules. */
object DictateJev {
    // Slim Dictate: a single blocking accessibility call can outlast the traversal budget.
    // Keep at most one running and let cleanup proceed without screen names if Android stalls.
    private val screenReads = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

    /** The key Jev is called with: the one set on the Smart cleanup screen, else the OpenRouter account's. */
    fun apiKey(prefs: FlorisPreferenceModel): String =
        prefs.dictate.jevApiKey.get().trim()
            .ifBlank { prefs.dictate.providerAccounts.get()["openrouter"]?.apiKey.orEmpty().trim() }

    /** Jev, with what was already asked while the user talked answered from memory (see [RequestMemo]). */
    private fun client(key: String): JevDecider = RequestMemo.shared.decider(JevClient(key), id = key.hashCode())

    private fun cancelWords(prefs: FlorisPreferenceModel): Set<String> =
        prefs.dictate.cancelWords.get().split(',', '\n', ';').map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()

    /** The spoken command words. With Jev on, one that is part of a sentence is checked first ([CommandCheck]). */
    suspend fun commands(prefs: FlorisPreferenceModel, text: String): LocalTextRules.Result {
        val heard = LocalTextRules.apply(
            text,
            prefs.dictate.cancelWordEnabled.get(),
            cancelWords(prefs),
            prefs.dictate.submitWordEnabled.get(),
            prefs.dictate.submitWord.get(),
        )
        if (!heard.cancelled && !heard.submit) return heard
        val key = if (prefs.dictate.jevEnabled.get()) apiKey(prefs) else ""
        val t0 = System.nanoTime()
        val checked = if (key.isBlank()) CommandCheck.Checked(heard, null) else CommandCheck.confirm(client(key), text, heard)
        // Flags, the probability and timing only, never the text.
        Log.i(
            TAG,
            "rules cancelled=${checked.result.cancelled} submit=${checked.result.submit} " +
                "inSentence=${heard.inSentence != null} p=${checked.probability?.let { "%.2f".format(it) }} " +
                "ms=${(System.nanoTime() - t0) / 1_000_000}",
        )
        return checked.result
    }

    private val conversation = ConversationContext { android.os.SystemClock.elapsedRealtime() }
    fun forgetContext() = conversation.clear()
    fun remember(editor: String, text: String) {
        if (editor.substringBefore('/') == DictateAccessibilityService.foregroundPackage.value) {
            conversation.remember(editor, text)
            screenReads.launch(Dispatchers.Default) {
                delay(ConversationContext.TTL_MS)
                conversation.expire()
            }
        }
    }

    private class Vocabulary(val editor: String?, val words: List<String>, val hints: List<String>, val overlaps: List<TermRepair.Candidate>)

    private fun readVocabulary(contextual: Boolean, custom: List<String>, text: String): Vocabulary? {
        val (editor, lines) = if (contextual) {
            DictateAccessibilityService.conversationScreen() ?: return null
        } else null to DictateAccessibilityService.visibleTexts()
        val words = ScreenVocabulary.extract(lines, exclude = custom)
        val hints = if (editor != null) conversation.hints(editor, lines, text) else emptyList()
        val overlaps = if (editor != null) ScreenOverlap.find(text, lines) else emptyList()
        val ranked = (overlaps.map { it.term } + hints).distinct().take(6)
        return Vocabulary(editor, words, ranked, overlaps)
    }

    /** Runs the Jev steps on [text]; null when Jev is off or there is no key. */
    suspend fun gate(
        prefs: FlorisPreferenceModel, text: String, allowContext: Boolean, onContext: (String, List<String>) -> Unit,
    ): JevGate.Outcome? {
        if (!prefs.dictate.jevEnabled.get()) return null
        val key = apiKey(prefs)
        if (key.isBlank()) {
            Log.i(TAG, "gate skipped: no key")
            return null
        }
        val t0 = System.nanoTime()
        Log.i(TAG, "gate start ahead=${RequestMemo.isAhead()}")
        val custom = customWordList(prefs)
        var screen = emptyList<String>()
        var hints = emptyList<String>()
        var overlaps = emptyList<TermRepair.Candidate>()
        val contextual = allowContext && prefs.dictate.jevConversation.get()
        if (prefs.dictate.jevTermRepair.get() && prefs.dictate.jevScreenVocab.get()) {
            val read = screenReads.async { runCatching { readVocabulary(contextual, custom, text) }.getOrNull() }
            try {
                val result = withTimeoutOrNull(350L) { read.await() }
                if (result != null) {
                    screen = result.words
                    hints = result.hints
                    overlaps = result.overlaps
                    result.editor?.let { onContext(it, hints) }
                } else Log.w(TAG, "screen read unavailable or timed out")
            } finally {
                read.cancel()
            }
        }
        val out = JevGate(
            client = client(key),
            hybrid = prefs.dictate.jevHybrid.get(),
            termRepair = prefs.dictate.jevTermRepair.get(),
            times = prefs.dictate.jevTimes.get(),
            vocabulary = custom,
            screenVocabulary = screen,
            topic = hints,
            overlaps = overlaps,
            corrections = if (prefs.dictate.jevLearnCorrections.get()) {
                CorrectionLearning.parse(prefs.dictate.jevCorrections.get())
            } else {
                emptyList()
            },
        ).run(text)
        // An early pass counts nothing: the same names come round again when the dictation ends.
        val ahead = RequestMemo.isAhead()
        if (!ahead && prefs.dictate.jevLearnWords.get() && out.fromScreen.isNotEmpty()) learn(prefs, out.fromScreen, custom)
        // Never the text itself: step counts, flags, sizes and timing only.
        Log.i(
            TAG,
            "gate ahead=$ahead ms=${(System.nanoTime() - t0) / 1_000_000} hints=${hints.size} overlaps=${overlaps.size} needsLlm=${out.needsLlm} changed=${out.text != text} " +
                "chars=${text.length}->${out.text.length} ${out.log}",
        )
        return out
    }

    /** Tallies names that Jev corrected to a word seen on screen; the third time one becomes a custom word. */
    private suspend fun learn(prefs: FlorisPreferenceModel, terms: List<String>, custom: List<String>) {
        val (counts, learned) = JevLearning.update(JevLearning.parse(prefs.dictate.jevLearnCounts.get()), terms, custom)
        prefs.dictate.jevLearnCounts.set(JevLearning.serialize(counts))
        if (learned.isNotEmpty()) {
            prefs.dictate.customWords.set((custom + learned).joinToString(", "))
            // The count only, not the word.
            Log.i(TAG, "learned ${learned.size} new custom word(s) after ${JevLearning.AFTER} confirmed corrections")
        }
    }

    private const val TAG = "DictateJev"
}
