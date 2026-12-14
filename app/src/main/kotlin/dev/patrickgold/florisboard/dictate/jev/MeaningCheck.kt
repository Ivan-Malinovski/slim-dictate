// Added for Slim Dictate.
package dev.patrickgold.florisboard.dictate.jev

/** Small safeguards for the built-in cleanup prompt. Custom prompts can intentionally rewrite text. */
object MeaningCheck {
    const val REVISION = "When the speaker reverses an instruction, remove the withdrawn action, including its verb. " +
        "Keep the subject and the final decision together. If the replacement uses 'it', resolve it using the " +
        "original subject. Never leave contradictory instructions by just removing 'actually, no' or 'no wait'. " +
        "If the scope is uncertain keep the reversal explicit. Preserve all unrelated details."
    const val EXPLICIT = " Example: 'Move the backup to another server. Actually no, leave it where it is.' " +
        "becomes 'Leave the backup where it is.' Keep the noun, discard the withdrawn action."

    private val reversal = Regex("""\b(?:actually[ ,]+no|no[ ,]+wait|scratch that|nej[ ,]+vent)\b""", RegexOption.IGNORE_CASE)
    private val word = Regex("""[\p{L}\p{N}]+""")
    private val version = Regex("""\b[\p{L}]{2,20}[ -]?\d+(?:\.\d+)*\b""")
    private val digits = Regex("""\d+(?:\.\d+)*""")

    fun revised(text: String) = reversal.containsMatchIn(text)

    fun changedNumber(before: String, after: String): Boolean {
        fun numbers(text: String) = digits.findAll(text).map { it.value }.toList()
        return numbers(before) != numbers(after)
    }

    fun safe(before: String, after: String): Boolean {
        // Preserve the model number when both versions name the same product.
        fun versions(text: String) = version.findAll(text.lowercase()).groupBy(
            { it.value.takeWhile(Char::isLetter) }, { digits.find(it.value)!!.value },
        )
        if (before.any(Char::isDigit)) {
            val old = versions(before)
            if (versions(after).any { (name, values) -> old[name]?.let { !it.containsAll(values) } == true }) return false
        }
        val cue = reversal.find(before) ?: return true
        if (revised(after)) return true
        fun words(s: String) = word.findAll(s.lowercase()).map { it.value }.toList()
        val left = words(before.take(cue.range.first)).takeLast(5)
        val right = words(before.drop(cue.range.last + 1)).take(5)
        if (left.size < 3 || right.size < 3) return true
        val output = " " + words(after).joinToString(" ") + " "
        // A retained ending and a retained restart with no reversal often contradict each other.
        return !output.contains(" " + left.joinToString(" ") + " ") ||
            !output.contains(" " + right.take(3).joinToString(" ") + " ")
    }
}
