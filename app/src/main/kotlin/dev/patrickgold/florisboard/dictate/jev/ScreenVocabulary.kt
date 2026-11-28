package dev.patrickgold.florisboard.dictate.jev

/**
 * Turns the visible text of the screen into extra vocabulary for the misheard-name fix: names and
 * identifiers (Nextcloud, Kubernetes, docker-compose, example.com), not ordinary words. Runs on the phone;
 * the screen text never leaves it.
 */
object ScreenVocabulary {
    private val tokenRe = Regex("[\\p{L}\\p{N}][\\p{L}\\p{N}'’._-]*")

    /**
     * Name-like tokens of [texts], most frequent first. A capitalised word is dropped when the same word also
     * appears in lower case on the screen ("Please" / "please": an ordinary word that began a sentence);
     * identifiers with symbols, digits or inner capitals are always kept;
     * words already in [exclude] (the custom words) are dropped too.
     */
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
        return counts.entries
            .filter { (tok, _) -> isNameLike(tok) && !(isPlainCapitalized(tok) && tok.lowercase() in lowerSeen) && tok.lowercase() !in excluded }
            .sortedByDescending { it.value }
            .take(max)
            .map { it.key }
    }

    /** "Please", "Messages": a capital and then only lower-case letters, so it may just have begun a sentence. */
    private fun isPlainCapitalized(t: String): Boolean = t[0].isUpperCase() && t.drop(1).all { it.isLowerCase() }

    private fun isNameLike(t: String): Boolean =
        t[0].isUpperCase() || t.drop(1).any { it.isUpperCase() || it.isDigit() || it in "_-." }
}
