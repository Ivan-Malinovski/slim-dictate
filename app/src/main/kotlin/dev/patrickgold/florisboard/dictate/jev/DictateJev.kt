package dev.patrickgold.florisboard.dictate.jev

import android.util.Log
import dev.patrickgold.florisboard.dictate.overlay.DictateAccessibilityService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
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

    /** Runs the Jev steps on [text]; null when Jev is off or there is no key (the LLM chain then runs as before). */
    suspend fun gate(prefs: FlorisPreferenceModel, text: String): JevGate.Outcome? {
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
        if (prefs.dictate.jevTermRepair.get() && prefs.dictate.jevScreenVocab.get()) {
            val read = screenReads.async {
                runCatching { ScreenVocabulary.extract(DictateAccessibilityService.visibleTexts(), exclude = custom) }
                    .getOrDefault(emptyList())
            }
            try {
                screen = withTimeoutOrNull(350L) { read.await() } ?: run {
                    Log.w(TAG, "screen read timed out")
                    emptyList()
                }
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
            "gate ahead=$ahead ms=${(System.nanoTime() - t0) / 1_000_000} needsLlm=${out.needsLlm} changed=${out.text != text} " +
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
