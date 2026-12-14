package dev.patrickgold.florisboard.dictate.jev

/** Constants and question texts for the Jev gate. */
object JevConfig {
    const val API_BASE = "https://openrouter.ai/api"
    const val MODEL = "typesafe/jev-1.14"

    const val THRESHOLD = 0.5
    const val CAPITALIZE_THRESHOLD = 0.5 // new_sentence at/above: capitalise the first letter
    const val LOWERCASE_BELOW = 0.2 // at/below: lowercase it (a clear continuation)
    const val DELETE_THRESHOLD = 0.7 // hybrid: a word is deleted when its probability reaches this
    const val MAX_DELETE_WORDS = 120
    const val TERM_SIMILARITY = 0.78
    /** On-screen names are a better bet than a random vocabulary word, so they match more loosely (same first letter). */
    const val SCREEN_SIMILARITY = 0.6
    // Slim Dictate: ordinary screen words need stronger evidence than names.
    const val SCREEN_WORD_SIMILARITY = 0.85
    const val SCREEN_WORD_SOUND_SIMILARITY = 0.75
    const val TERM_THRESHOLD = 0.8
    /** Jev takes all candidates in one batched request, so this can be generous. */
    const val TERM_MAX = 30
    /** Two words match by sound when their consonant skeletons are at least this similar. */
    const val PHONETIC_SIMILARITY = 0.8
    const val TIME_THRESHOLD = 0.8
    const val TIME_MAX = 8

    /** Total time all Jev steps may take together; later steps are skipped, earlier results kept. */
    const val BUDGET_MS = 6000L
    const val CALL_TIMEOUT_MS = 3000L

    /** Spoken hesitations. Seeing one, the gate asks about deletions without waiting for the "disfluent" flag. */
    val FILLERS = setOf("um", "umm", "uh", "uhh", "uhm", "erm", "ehm", "hmm", "øh", "øhh", "øhm")

    /** A hand edit is counted as a fixed mishearing when Jev puts it at this or above. */
    const val CORRECTION_THRESHOLD = 0.7

    /** A trailing "cancel" or "submit" inside a sentence is obeyed when Jev puts it at this or above. */
    const val COMMAND_THRESHOLD = 0.5

    const val CONTEXT = "This is an automatic speech recognition transcript of dictation."

    /** name -> (question, yes criterion, no criterion). */
    val QUESTIONS: Map<String, Triple<String, String, String>> = linkedMapOf(
        "misheard" to Triple(
            "Does the transcript contain words or names that look mis-transcribed, such as sound-alike errors?",
            "Some words look wrong for the context, or a proper name or technical term is garbled.",
            "The words all make sense in context.",
        ),
        "broken" to Triple(
            "Is the transcript cut off mid-sentence, or missing punctuation that makes it hard to read?",
            "It stops abruptly or is a run-on without sentence structure.",
            "It reads as complete, readable sentences.",
        ),
        "mixed_language" to Triple(
            "Does the transcript mix Danish and English in a way that may have been garbled?",
            "Danish and English are mixed and some of it looks mangled.",
            "It is in one language, or the mixing looks clean.",
        ),
        "disfluent" to Triple(
            "Does the transcript contain filler words, stutters or repeated words that should be removed?",
            "There are fillers, false starts or repeated words.",
            "There are none.",
        ),
        // Beyond fillers: a whole phrase said twice, or something taken back ("actually", "I mean"): Wispr Flow's Backtrack.
        "restated" to Triple(
            "Does the speaker repeat or restate a whole phrase or sentence they just said, or correct themselves " +
                "(for example 'actually', 'I mean', 'no wait', 'sorry'), so that one of the versions should be dropped?",
            "Part of it says the same thing twice, or the speaker takes something back and says it again differently.",
            "Nothing is said twice and nothing is taken back.",
        ),
        // Numbers, amounts, dates and ages said as words: write them as digits (inverse text normalisation).
        "numbers" to Triple(
            "Does the transcript contain numbers, amounts, prices, percentages, dates, ages or quantities written out " +
                "in words (for example 'twenty five', 'three hundred', 'fifty kroner') that would normally be written as digits?",
            "Some numbers are written as words and should be digits.",
            "Numbers are already digits, or there are none, or they are only the pronoun 'one' or fixed expressions like 'a couple'.",
        ),
        // A spoken enumeration that should come out as a list.
        "list" to Triple(
            "Does the speaker enumerate several items or steps in sequence, such as 'first, second, third', " +
                "'one, two, three', 'bullet' or a list of things to buy, which would read better as a list?",
            "It contains an enumeration of items or steps that is meant as a list.",
            "It has no enumeration; any 'first' or 'second' is ordinary prose.",
        ),
        // Not a problem flag: only decides the case of the first letter (hybrid mode).
        "new_sentence" to Triple(
            "Does the transcript begin a new sentence, as opposed to continuing a sentence that started earlier?",
            "It starts a new sentence or thought that stands on its own.",
            "It reads as the middle of a sentence, a continuation that begins with a conjunction, preposition or fragment.",
        ),
    )

    /** Questions that count as "needs the LLM" when they reach [THRESHOLD]. */
    val PROBLEM_FLAGS = setOf("misheard", "broken", "mixed_language", "disfluent", "restated", "list", "numbers")
}
