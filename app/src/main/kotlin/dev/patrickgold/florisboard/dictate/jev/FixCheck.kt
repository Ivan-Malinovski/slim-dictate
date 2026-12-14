// Added for Slim Dictate (see README.md).

package dev.patrickgold.florisboard.dictate.jev

/**
 * Behind the Jev gate the language model only fixes, so an answer far from the input's length is a rewrite (or an
 * answer to the dictation) and the input stays. Some fixes do make a short text less than half as long: numbers
 * written as digits, and a version that the speaker took back. Those pass when the answer adds no words of its own.
 */
object FixCheck {
    private const val MIN_RATIO = 0.5
    private const val MAX_RATIO = 1.5

    /** Longer than this, a self-correction cannot honestly halve the text, and a cut off answer would lose much. */
    const val MAX_RESTATED_CHARS = 200

    private val WORD = Regex("[\\p{L}\\p{M}\\p{N}]+")

    /** Words that may go when a number turns into digits, in English and Danish. */
    private val NUMBER_WORDS = (
        "zero one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen sixteen " +
            "seventeen eighteen nineteen twenty thirty forty fifty sixty seventy eighty ninety hundred thousand " +
            "million billion first second third fourth fifth sixth seventh eighth ninth tenth eleventh twelfth " +
            "thirteenth fourteenth fifteenth sixteenth seventeenth eighteenth nineteenth twentieth thirtieth " +
            "half quarter past a and point percent per cent dollar dollars euro euros pound pounds o clock minus " +
            "nul en et to tre fire fem seks syv otte ni ti elleve tolv tretten fjorten femten seksten sytten atten " +
            "nitten tusind tusinde millioner milliard milliarder første anden andet tredje fjerde femte sjette " +
            "syvende ottende niende tiende halv kvart og komma procent kroner"
        ).split(' ').toSet()

    /** Danish writes "femogtyve" and "tohundrede" as one word. */
    private val DANISH_COMPOUND = Regex(
        "(?:(?:en|et|to|tre|fire|fem|seks|syv|otte|ni)og)?" +
            "(?:tyve|tredive|fyrre|halvtreds|tres|halvfjerds|firs|halvfems)(?:nde|ende)?|" +
            "(?:en|et|to|tre|fire|fem|seks|syv|otte|ni)?(?:hundrede|tusinde?)",
    )

    /** Short forms that come with digits and were not said as such. */
    private val UNIT_SIGNS = setOf("kr", "km", "kg", "cm", "mm", "am", "pm")

    /** Whether [after] is a fix of [before]. [restated]: Jev heard the speaker take something back or say it twice. */
    fun isFix(before: String, after: String, restated: Boolean): Boolean {
        if (before.isBlank()) return true
        val ratio = after.length.toDouble() / before.length
        if (ratio in MIN_RATIO..MAX_RATIO) return true
        if (ratio > MAX_RATIO) return false
        val old = words(before)
        val new = words(after)
        if (new.isEmpty()) return false
        val said = old.toSet()
        if (new.any { w -> w.none(Char::isDigit) && w !in said && w !in UNIT_SIGNS }) return false
        if (restated && before.length <= MAX_RESTATED_CHARS) return true
        // Otherwise only numbers and fillers may be gone.
        val kept = new.toMutableList()
        return old.all { kept.remove(it) || it in NUMBER_WORDS || it in JevConfig.FILLERS || DANISH_COMPOUND.matches(it) }
    }

    private fun words(s: String) = WORD.findAll(s).map { it.value.lowercase() }.toList()
}
