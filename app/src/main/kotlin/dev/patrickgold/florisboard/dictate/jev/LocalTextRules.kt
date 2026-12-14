package dev.patrickgold.florisboard.dictate.jev

/** Spoken "cancel" drops a dictation; a trailing spoken "submit" is stripped and Enter pressed. No network. */
object LocalTextRules {
    /**
     * [inSentence]: the command word, when it follows other words of the same sentence ("I had to cancel"), so
     * that it may be meant as a word. Null when it stands on its own, or when there was no command.
     */
    class Result(val text: String, val cancelled: Boolean, val submit: Boolean, val inSentence: String? = null)

    private val trailing = Regex("[^\\p{L}\\p{N}]+$")
    private val splitter = Regex("[^\\p{L}\\p{N}_]+")

    fun endsWithCancel(text: String, words: Set<String>): Boolean {
        val tail = text.trim().replace(trailing, "")
        return tail.isNotEmpty() && tail.split(splitter).last().lowercase() in words
    }

    fun apply(text: String, cancelEnabled: Boolean, cancelWords: Set<String>, submitEnabled: Boolean, submitWord: String): Result {
        if (cancelEnabled && cancelWords.isNotEmpty() && endsWithCancel(text, cancelWords)) {
            val tail = text.trim().replace(trailing, "")
            val said = tail.split(splitter).last()
            return Result("", true, false, said.takeIf { continuesSentence(tail.dropLast(said.length)) })
        }
        val word = submitWord.trim()
        if (submitEnabled && word.isNotEmpty()) {
            val re = Regex("(?i)[\\s,;:]*\\b${Regex.escape(word)}\\b[\\s.!?]*$")
            if (re.containsMatchIn(text)) {
                val rest = text.replace(re, "")
                return Result(rest, false, true, word.takeIf { continuesSentence(rest) })
            }
        }
        return Result(text, false, false)
    }

    /** True when [before] has words and does not end a sentence. */
    private fun continuesSentence(before: String): Boolean {
        val head = before.trimEnd(' ', '\t', ',', ';', ':')
        return head.isNotEmpty() && head.last() !in ".?!…\n"
    }
}
