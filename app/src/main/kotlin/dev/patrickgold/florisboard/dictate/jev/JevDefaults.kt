package dev.patrickgold.florisboard.dictate.jev

import android.content.Context
import android.util.Log
import dev.patrickgold.florisboard.app.FlorisPreferenceStore
import dev.patrickgold.florisboard.dictate.data.prompts.PromptModel
import dev.patrickgold.florisboard.dictate.data.prompts.PromptsDatabaseHelper
import dev.patrickgold.florisboard.dictate.provider.ProviderAccount
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Seeds the LLM that Jev gates, once: an OpenRouter account with Qwen 3.7 flash (reasoning off) as the
 * rewording model, and a fix-up prompt as an automatic prompt. Defaults of a saved setting cannot
 * change what is already stored, so this writes the values itself, only where they are still unset, and
 * remembers that it did ([VERSION]) so that anything the user changes afterwards stays changed.
 */
object JevDefaults {
    private const val VERSION = 4
    private const val TAG = "DictateJev"

    const val MODEL = "qwen/qwen3.7-flash"
    const val PROMPT_NAME = "Jev fix-up"

    /** Version 1 of the prompt. An unedited row with this text is upgraded. */
    private const val PROMPT_V1 =
        "You fix errors in speech-to-text transcripts of dictation in Danish and/or English. " +
            "Correct only mis-transcribed words, obvious punctuation problems, fillers and stutters. " +
            "Do not rephrase, summarise, translate or add content. Speakers often mix Danish and English in one " +
            "sentence: never translate or inflect English words into Danish or the reverse, and keep hostnames and " +
            "product names as spoken. Keep clock times exactly as supplied; another step handles their formatting. " +
            "In particular, preserve explicit AM/PM expressions verbatim, including their spelling and punctuation. " +
            "Reply with the corrected text only."

    /** Version 2: v1 plus removal of accidental repetition. Kept so an unedited row can be recognised and upgraded. */
    private const val PROMPT_V2 =
        "You fix errors in speech-to-text transcripts of dictation in Danish and/or English. " +
            "Correct mis-transcribed words, obvious punctuation problems, fillers and stutters. " +
            "Also remove accidental repetition: when the speaker says the same word, phrase or sentence twice in a " +
            "row, or restates what they just said, keep only one version (the clearer or the last one) without " +
            "changing the meaning; keep repetition that is clearly deliberate emphasis. " +
            "Apart from that, do not rephrase, summarise, translate or add content. Speakers often mix Danish and " +
            "English in one sentence: never translate or inflect English words into Danish or the reverse, and keep " +
            "hostnames and product names as spoken. Keep clock times exactly as supplied; another step handles their " +
            "formatting. In particular, preserve explicit AM/PM expressions verbatim, including their spelling and " +
            "punctuation. Reply with the corrected text only."

    /** Version 3: v2 plus Backtrack and lists. Kept so an unedited row can be recognised and upgraded. */
    private const val PROMPT_V3 =
        "You fix errors in speech-to-text transcripts of dictation in Danish and/or English. " +
            "Correct mis-transcribed words, obvious punctuation problems, fillers and stutters. " +
            "Also remove accidental repetition: when the speaker says the same word, phrase or sentence twice in a " +
            "row, or restates what they just said, keep only one version (the clearer or the last one) without " +
            "changing the meaning; keep repetition that is clearly deliberate emphasis. " +
            "When the speaker corrects themselves (\"actually\", \"I mean\", \"no wait\", \"scratch that\", " +
            "\"sorry\"), keep only the corrected version and drop the part that was taken back. " +
            "When the speaker clearly enumerates items or steps (\"first, second, third\", \"one, two, three\", " +
            "\"bullet\"), write them as a list with one item per line, \"1.\" for numbered steps and \"- \" " +
            "otherwise, and keep a lead-in sentence as it is; if there is no real enumeration, leave the text as " +
            "ordinary prose. " +
            "Apart from that, do not rephrase, summarise, translate or add content. Speakers often mix Danish and " +
            "English in one sentence: never translate or inflect English words into Danish or the reverse, and keep " +
            "hostnames and product names as spoken. Keep clock times exactly as supplied; another step handles their " +
            "formatting. In particular, preserve explicit AM/PM expressions verbatim, including their spelling and " +
            "punctuation. Reply with the corrected text only."

    /**
     * The instruction of the automatic prompt: fixing transcription errors, plus removal of accidental repetition
     * (v2: a sentence said twice survived "fillers and stutters"), Wispr Flow's two best ideas (v3: Backtrack and
     * automatic lists) and digits for numbers and times (v4: "leave clock times alone" meant that a time the
     * earlier step did not recognise stayed in words).
     */
    const val PROMPT =
        "You fix errors in speech-to-text transcripts of dictation in Danish and/or English. " +
            "Correct mis-transcribed words, obvious punctuation problems, fillers and stutters. " +
            "Also remove accidental repetition: when the speaker says the same word, phrase or sentence twice in a " +
            "row, or restates what they just said, keep only one version (the clearer or the last one) without " +
            "changing the meaning; keep repetition that is clearly deliberate emphasis. " +
            "When the speaker corrects themselves (\"actually\", \"I mean\", \"no wait\", \"scratch that\", " +
            "\"sorry\"), keep only the corrected version and drop the part that was taken back. " +
            "When the speaker clearly enumerates items or steps (\"first, second, third\", \"one, two, three\", " +
            "\"bullet\"), write them as a list with one item per line, \"1.\" for numbered steps and \"- \" " +
            "otherwise, and keep a lead-in sentence as it is; if there is no real enumeration, leave the text as " +
            "ordinary prose. " +
            "Write numbers as digits: quantities, amounts, prices, percentages, dates, ages and measurements " +
            "(\"twenty five\" becomes 25, \"three hundred\" 300, \"three point five\" 3.5). Keep the word " +
            "\"one\" when it is a pronoun or part of an expression (\"one of them\", \"the one\", \"one day\") " +
            "and keep fixed expressions such as \"a couple\" or \"a few\". " +
            "Write clock times as digits too. A time already written as HH:MM stays exactly as it is; a spoken time " +
            "that is still in words becomes 24-hour HH:MM, assuming afternoon or evening unless morning or night is " +
            "said (\"half past four\" becomes 16:30, \"halv fem\" 16:30). Keep explicit a.m. and p.m. expressions " +
            "verbatim, including their spelling and punctuation. " +
            "Apart from that, do not rephrase, summarise, translate or add content. Speakers often mix Danish and " +
            "English in one sentence: never translate or inflect English words into Danish or the reverse, and keep " +
            "hostnames and product names as spoken. Reply with the corrected text only."

    suspend fun seed(context: Context) {
        val prefs by FlorisPreferenceStore
        if (prefs.dictate.jevDefaultsSeeded.get() >= VERSION) return

        // 1. The OpenRouter account: model and reasoning off (the user adds the key). Qwen answers nothing at all
        // when it is left to think, so "none" matters; the request carries it as reasoning_effort.
        val accounts = prefs.dictate.providerAccounts.get()
        var or = accounts["openrouter"] ?: ProviderAccount(providerId = "openrouter")
        if (or.chatModel.isBlank()) or = or.copy(chatModel = MODEL)
        if (or.chatReasoning.isBlank()) or = or.copy(chatReasoning = "none")
        prefs.dictate.providerAccounts.set(accounts.put(or))

        // 2. Reword through it, unless the user already pointed rewording at a provider of their own.
        val current = prefs.dictate.rewordingProviderId.get()
        if (current == "openai" && accounts["openai"]?.apiKey.isNullOrBlank()) {
            prefs.dictate.rewordingProviderId.set("openrouter")
        }

        // 3. The automatic prompt.
        withContext(Dispatchers.IO) {
            val db = PromptsDatabaseHelper.getInstance(context)
            val existing = db.getAll().firstOrNull { it.name == PROMPT_NAME }
            if (existing == null) {
                db.add(PromptModel(0, db.count(), PROMPT_NAME, PROMPT, requiresSelection = false, autoApply = true))
            } else if (existing.prompt == PROMPT_V1 || existing.prompt == PROMPT_V2 || existing.prompt == PROMPT_V3) {
                // Untouched since an earlier version: bring it up to date. A prompt the user has edited is left alone.
                db.update(existing.apply { prompt = PROMPT })
            }
        }
        prefs.dictate.jevDefaultsSeeded.set(VERSION)
        Log.i(TAG, "seeded LLM defaults v$VERSION (key set: ${or.apiKey.isNotBlank()})")
    }
}
