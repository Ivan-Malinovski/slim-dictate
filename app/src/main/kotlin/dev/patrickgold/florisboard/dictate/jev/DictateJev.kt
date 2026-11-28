package dev.patrickgold.florisboard.dictate.jev

import android.util.Log
import dev.patrickgold.florisboard.dictate.overlay.DictateAccessibilityService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import dev.patrickgold.florisboard.app.FlorisPreferenceModel
import dev.patrickgold.florisboard.dictate.customWordList

/** Glue between the preferences, the controller and the Jev gate / local rules. */
object DictateJev {
    /** The key Jev is called with: the one set on the Smart cleanup screen, else the OpenRouter account's. */
    fun apiKey(prefs: FlorisPreferenceModel): String =
        prefs.dictate.jevApiKey.get().trim()
            .ifBlank { prefs.dictate.providerAccounts.get()["openrouter"]?.apiKey.orEmpty().trim() }

    private fun cancelWords(prefs: FlorisPreferenceModel): Set<String> =
        prefs.dictate.cancelWords.get().split(',', '\n', ';').map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()

    fun localRules(prefs: FlorisPreferenceModel, text: String): LocalTextRules.Result =
        LocalTextRules.apply(
            text,
            prefs.dictate.cancelWordEnabled.get(),
            cancelWords(prefs),
            prefs.dictate.submitWordEnabled.get(),
            prefs.dictate.submitWord.get(),
        ).also { if (it.cancelled || it.submit) Log.i(TAG, "rules cancelled=${it.cancelled} submit=${it.submit}") }

    /** Runs the Jev steps on [text]; null when Jev is off or there is no key (the LLM chain then runs as before). */
    suspend fun gate(prefs: FlorisPreferenceModel, text: String): JevGate.Outcome? {
        if (!prefs.dictate.jevEnabled.get()) return null
        val key = apiKey(prefs)
        if (key.isBlank()) {
            Log.i(TAG, "gate skipped: no key")
            return null
        }
        val t0 = System.nanoTime()
        val custom = customWordList(prefs)
        var screen = emptyList<String>()
        if (prefs.dictate.jevTermRepair.get() && prefs.dictate.jevScreenVocab.get()) {
            screen = withContext(Dispatchers.IO) {
                runCatching { ScreenVocabulary.extract(DictateAccessibilityService.visibleTexts(), exclude = custom) }
                    .getOrDefault(emptyList())
            }
        }
        val out = JevGate(
            client = JevClient(key),
            hybrid = prefs.dictate.jevHybrid.get(),
            termRepair = prefs.dictate.jevTermRepair.get(),
            times = prefs.dictate.jevTimes.get(),
            vocabulary = custom,
            screenVocabulary = screen,
        ).run(text)
        if (prefs.dictate.jevLearnWords.get() && out.fromScreen.isNotEmpty()) learn(prefs, out.fromScreen, custom)
        // Never the text itself: step counts, flags, sizes and timing only.
        Log.i(
            TAG,
            "gate ms=${(System.nanoTime() - t0) / 1_000_000} needsLlm=${out.needsLlm} changed=${out.text != text} " +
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
