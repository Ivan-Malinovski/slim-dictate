package dev.patrickgold.florisboard.dictate.jev

// Slim Dictate: keep separate limits so common words cannot displace names and identifiers.
object ScreenVocabulary {
    private val tokenRe = Regex("[\\p{L}\\p{N}][\\p{L}\\p{N}'’._-]*")

    /** Most frequent first within each group. Only close matches leave the phone. */
    fun extract(texts: List<String>, exclude: Collection<String> = emptyList(), max: Int = 150): List<String> {
        val counts = LinkedHashMap<String, Int>()
        val lowerSeen = HashSet<String>()
        for (t in texts) {
            for (m in tokenRe.findAll(t)) {
                val tok = m.value.trim('.', '-', '_', '\'', '’')
                if (tok.length < 4 || tok.length > 32 || !tok[0].isLetter()) continue
                counts[tok] = (counts[tok] ?: 0) + 1
                if (tok == tok.lowercase()) lowerSeen.add(tok)
            }
        }
        val excluded = exclude.map { it.lowercase() }.toSet()
        val (names, words) = counts.entries
            .filter { (tok, _) -> tok.lowercase() !in excluded && !(isPlainCapitalized(tok) && tok.lowercase() in lowerSeen) }
            .sortedByDescending { it.value }
            .map { it.key }
            .partition(::isNameLike)
        return names.take(max) + words.take(max)
    }

    /** "Please", "Messages": a capital and then only lower-case letters, so it may just have begun a sentence. */
    private fun isPlainCapitalized(t: String): Boolean = t[0].isUpperCase() && t.drop(1).all { it.isLowerCase() }

    internal fun isNameLike(t: String): Boolean = t.isNotEmpty() && (
        t[0].isUpperCase() || t.drop(1).any { it.isUpperCase() || it.isDigit() || it in "_-." })
}
