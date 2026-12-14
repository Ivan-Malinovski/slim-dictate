// Added for Slim Dictate.
package dev.patrickgold.florisboard.dictate.jev

/** Find a single differing name inside an otherwise matching passage. Never send surrounding screen text. */
object ScreenOverlap {
    // Two independent passage matches (or a split spelling) already provide local evidence.
    const val MAX_DEVIATION = 0.25
    private val token = Regex("""[\p{L}\p{N}]+(?:[-’'][\p{L}\p{N}]+|\.\d+)*""")
    private val name = Regex("""\p{Lu}[\p{L}-]{3,23}""")
    private val version = Regex("""\d{1,2}(?:\.\d{1,2})?""")
    private val contrast = Regex("""\b(?:versus|vs|instead|rather|not|compare|from|older|other|actually|ikke|eller|fremfor)\b""", RegexOption.IGNORE_CASE)

    fun find(text: String, lines: List<String>): List<TermRepair.Candidate> {
        val spoken = token.findAll(text).toList()
        if (spoken.size < 6) return emptyList()
        val words = spoken.map { it.value.lowercase() }
        val starts = (2 until words.size).groupBy { words[it - 2] to words[it - 1] }
        val matches = mutableMapOf<Int, TermRepair.Candidate>()
        val readings = mutableSetOf<Int>()
        val passages = mutableListOf<List<Int>>()
        val disputed = mutableSetOf<Int>()
        var remaining = 12000
        for (line in lines) {
            if (remaining <= 0) break
            val visible = token.findAll(line.take(2000)).toList()
            remaining -= visible.size
            val lower = visible.map { it.value.lowercase() }
            val passage = mutableListOf<Int>()
            for (j in 2 until visible.size) {
                val expected = visible[j].value
                val number = version.matches(expected)
                if (!number && !name.matches(expected)) continue
                val positions = starts[lower[j - 2] to lower[j - 1]] ?: continue
                if (positions.size > 6) continue
                for (i in positions) {
                    if (words[i] == lower[j]) {
                        disputed.add(i)
                        continue
                    }
                    var left = 2
                    while (left < minOf(12, i, j) && words[i-left-1] == lower[j-left-1]) left++
                    val split = !number && i + 1 < words.size && (words[i] + words[i+1]).let { it == lower[j] || it == lower[j] + "e" } &&
                        text.substring(spoken[i].range.last + 1, spoken[i+1].range.first) == " "
                    val next = i + if (split) 2 else 1
                    var right = 0
                    while (right < 6 && next + right < words.size && j + 1 + right < lower.size &&
                        words[next+right] == lower[j+1+right]) right++
                    val end = spoken[next-1].range.last + 1
                    val atEnd = (next == words.size || text[end] in ".!?") &&
                        (j == visible.lastIndex || line[visible[j].range.last + 1] in ".!?")
                    if (left + right < 6 || (right < 2 && !(left >= 7 && atEnd))) continue
                    var start = spoken[i].range.first
                    var replacement = expected
                    if (number) {
                        // Only a model suffix in an almost verbatim reading, never an amount or a comparison.
                        val nearby = words.subList(maxOf(0, i - 16), minOf(words.size, i + 12))
                        if (left < 9 || !version.matches(words[i]) || nearby.any { contrast.matches(it) } ||
                            nearby.count { version.matches(it) } != 1 || !name.matches(visible[j-1].value) ||
                            !visible[j-2].value.first().isUpperCase() || words[i-1].let { it in listOf("version", "number", "page", "chapter") }
                        ) continue
                        start = spoken[i-1].range.first
                        replacement = visible[j-1].value + " " + expected
                    } else if (!split && (words[i].first() != lower[j].first() ||
                        !name.matches(spoken[i].value) || left + right < 8)) continue
                    val c = TermRepair.Candidate(1.0, start, end, text.substring(start, end), replacement)
                    if (split) readings.add(i)
                    passage.add(i)
                    if (matches.put(i, c)?.term?.let { it != replacement } == true) disputed.add(i)
                }
            }
            if (passage.size > 1) passages.add(passage)
        }
        for (passage in passages) {
            // One isolated difference might be intentional. Require independent alignment at
            // another position in the same passage before changing an otherwise valid fact.
            for (i in passage) {
                if (passage.any { it !in disputed && kotlin.math.abs(it - i) >= 8 }) readings.add(i)
            }
        }
        return matches.filterKeys { it in readings && it !in disputed }.values.take(3)
    }

    fun question(c: TermRepair.Candidate) = JevQuestion(
        """In a dictated reading, is there evidence the speaker deliberately deviates from the written passage by saying "${c.heard}" instead of "${c.term}"? The surrounding words match the written passage verbatim.""",
        "There is an explicit contrast or deliberate change.",
        "No indication the speaker intentionally deviated.",
    )
}
