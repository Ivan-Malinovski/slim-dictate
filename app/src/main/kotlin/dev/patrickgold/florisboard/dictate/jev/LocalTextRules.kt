package dev.patrickgold.florisboard.dictate.jev

/** Spoken "cancel" drops a dictation; a trailing spoken "submit" is stripped and Enter pressed. No network. */
object LocalTextRules {
    class Result(val text: String, val cancelled: Boolean, val submit: Boolean)

    private val trailing = Regex("[^\\p{L}\\p{N}]+$")
    private val splitter = Regex("[^\\p{L}\\p{N}_]+")

    fun endsWithCancel(text: String, words: Set<String>): Boolean {
        val tail = text.trim().replace(trailing, "")
        return tail.isNotEmpty() && tail.split(splitter).last().lowercase() in words
    }

    fun apply(text: String, cancelEnabled: Boolean, cancelWords: Set<String>, submitEnabled: Boolean, submitWord: String): Result {
        if (cancelEnabled && cancelWords.isNotEmpty() && endsWithCancel(text, cancelWords)) return Result("", true, false)
        val word = submitWord.trim()
        if (submitEnabled && word.isNotEmpty()) {
            val re = Regex("(?i)[\\s,;:]*\\b${Regex.escape(word)}\\b[\\s.!?]*$")
            if (re.containsMatchIn(text)) return Result(text.replace(re, ""), false, true)
        }
        return Result(text, false, false)
    }
}
