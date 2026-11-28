package dev.patrickgold.florisboard.dictate.jev

/**
 * Counts how often a name seen on screen was the confirmed correction of a mishearing. At [AFTER] times it
 * becomes a custom word, so the next time it is matched without the screen (and without the accessibility read).
 */
object JevLearning {
    const val AFTER = 3
    private const val MAX_TRACKED = 200

    fun parse(raw: String): LinkedHashMap<String, Int> {
        val out = LinkedHashMap<String, Int>()
        for (line in raw.lines()) {
            val tab = line.lastIndexOf('\t')
            if (tab <= 0) continue
            val n = line.substring(tab + 1).trim().toIntOrNull() ?: continue
            out[line.substring(0, tab)] = n
        }
        return out
    }

    fun serialize(counts: Map<String, Int>): String = counts.entries.joinToString("\n") { "${it.key}\t${it.value}" }

    /**
     * Adds one to each of [terms] (once per dictation). Returns the new tally and the terms that reached [AFTER]
     * and are not already in [known]; those leave the tally.
     */
    fun update(counts: Map<String, Int>, terms: Collection<String>, known: Collection<String>): Pair<LinkedHashMap<String, Int>, List<String>> {
        val out = LinkedHashMap(counts)
        val learned = ArrayList<String>()
        val knownLower = known.map { it.lowercase() }.toSet()
        for (term in terms.distinctBy { it.lowercase() }) {
            if (term.lowercase() in knownLower) continue
            val key = out.keys.firstOrNull { it.equals(term, ignoreCase = true) } ?: term
            val n = (out[key] ?: 0) + 1
            if (n >= AFTER) {
                out.remove(key)
                learned.add(term)
            } else {
                out[key] = n
            }
        }
        while (out.size > MAX_TRACKED) out.remove(out.keys.first())
        return out to learned
    }
}
