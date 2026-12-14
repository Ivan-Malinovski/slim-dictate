// Added for Slim Dictate (see README.md).

package dev.patrickgold.florisboard.dictate.jev

/**
 * What the user changed in a dictation after it was inserted. Fed the field's text each time it changes, it keeps
 * the latest version that is still recognisably the dictation, and reports the small swaps in it: one to three
 * words replaced by words that look or sound alike. Rewrites, additions and deletions are not corrections.
 * Whether a swap fixed a mishearing or changed the meaning is not decided here (see [CorrectionLearning]).
 */
class CorrectionWatch(dictated: String) {
    /** [heard] was dictated and the user wrote [meant]; [before] and [after] are the sentences around them. */
    data class Swap(val heard: String, val meant: String, val before: String, val after: String)

    private val inserted = dictated.trim()
    private val words = tokens(inserted)

    // The field around the dictation, once a text containing it verbatim has been seen.
    private var prefix: String? = null
    private var suffix = ""
    private var source: String? = null

    /** The swaps in the latest version of the dictation; empty when it is unchanged or was rewritten. */
    var swaps: List<Swap> = emptyList()
        private set

    /** False when there is nothing that could be watched. */
    val usable: Boolean get() = words.isNotEmpty() && words.size <= MAX_DICTATED_WORDS

    /**
     * The field [from] now reads [text]. Returns false when watching should end: the field was emptied (the
     * message was sent) after the dictation had been seen in it.
     */
    fun onText(from: String?, text: String): Boolean {
        if (!usable || text.length > MAX_FIELD_CHARS) return true
        if (source != null && from != null && from != source) return true
        if (text.isBlank()) return source == null && prefix == null
        if (prefix == null) {
            val at = text.lastIndexOf(inserted)
            if (at >= 0) {
                prefix = text.substring(0, at)
                suffix = text.substring(at + inserted.length)
                source = from
                swaps = emptyList()
                return true
            }
        }
        val head = prefix
        val anchored = head != null && text.length >= head.length + suffix.length &&
            text.startsWith(head) && text.endsWith(suffix)
        val segment = if (anchored) text.substring(head!!.length, text.length - suffix.length) else text
        val now = tokens(segment)
        if (now.isEmpty()) return true
        val matches = commonWords(words, now)
        val recognisable = matches.size * 2 >= words.size ||
            (anchored && inserted.length <= MAX_SPELLED_CHECK && segment.length <= inserted.length * 2 &&
                TermRepair.ratio(TermRepair.squash(inserted), TermRepair.squash(segment)) >= 0.5)
        if (!recognisable) return true
        if (source == null) source = from
        swaps = diff(segment, now, matches, anchored)
        return true
    }

    private fun diff(segment: String, now: List<Word>, matches: List<Pair<Int, Int>>, anchored: Boolean): List<Swap> {
        val out = ArrayList<Swap>()
        var lastOld = -1
        var lastNew = -1
        for (k in 0..matches.size) {
            val (old, new) = if (k < matches.size) matches[k] else words.size to now.size
            val oldRange = lastOld + 1 until old
            val newRange = lastNew + 1 until new
            val atStart = k == 0
            val atEnd = k == matches.size
            // At an edge the new words are only known to belong to the dictation when the field around it is.
            if (!oldRange.isEmpty() && !newRange.isEmpty() && oldRange.count() <= MAX_WORDS &&
                (anchored || (!atStart && !atEnd))
            ) {
                // At an edge the user may also have typed more; take as many of the new words as fit best.
                val choices = when {
                    atEnd -> (1..minOf(newRange.count(), MAX_WORDS)).map { newRange.first until newRange.first + it }
                    atStart -> (1..minOf(newRange.count(), MAX_WORDS)).map { newRange.last - it + 1..newRange.last }
                    newRange.count() <= MAX_WORDS -> listOf(newRange)
                    else -> emptyList()
                }
                choices.mapNotNull { swap(segment, now, oldRange, it, atEnd) }
                    .maxByOrNull { it.first }
                    ?.let { out.add(it.second) }
            }
            if (k < matches.size) {
                // The same word with new capitals inside it ("caldav" -> "CalDAV") is a correction of the name.
                val heard = words[old].text
                val meant = now[new].text
                if (heard != meant && meant.drop(1).any { it.isUpperCase() } && meant.any { it.isLowerCase() }) {
                    out.add(Swap(heard, meant, sentenceAround(inserted, words[old].start), sentenceAround(segment, now[new].start)))
                }
                lastOld = old
                lastNew = new
            }
        }
        // Many changes at once is a rewrite.
        return if (out.size > MAX_SWAPS) emptyList() else out
    }

    /** The swap and how alike its two sides are, or null when it does not look like a mishearing. */
    private fun swap(segment: String, now: List<Word>, old: IntRange, new: IntRange, atEnd: Boolean): Pair<Double, Swap>? {
        val heard = inserted.substring(words[old.first].start, words[old.last].end)
        val meant = segment.substring(now[new.first].start, now[new.last].end)
        if (!joined(inserted, words, old) || !joined(segment, now, new)) return null
        // Numbers are what was said, or how the user likes them written; neither teaches a word.
        if ((heard + meant).any { it.isDigit() }) return null
        val a = TermRepair.squash(heard)
        val b = TermRepair.squash(meant)
        if (a.length < 2 || b.length < MIN_MEANT || heard.equals(meant, ignoreCase = true)) return null
        // A last word with its end deleted is a word being erased or retyped.
        if (atEnd && a.startsWith(b) && a != b) return null
        val spelled = TermRepair.ratio(a, b)
        val sa = TermRepair.skeleton(heard)
        val sb = TermRepair.skeleton(meant)
        val sounded = if (sa.length >= 2 && sb.length >= 2) TermRepair.ratio(sa, sb) else 0.0
        if (spelled < MIN_SPELLED && sounded < MIN_SOUNDED) return null
        return maxOf(spelled, sounded) to
            Swap(heard, meant, sentenceAround(inserted, words[old.first].start), sentenceAround(segment, now[new.first].start))
    }

    private class Word(val text: String, val start: Int, val end: Int)

    private companion object {
        const val MAX_DICTATED_WORDS = 300
        const val MAX_FIELD_CHARS = 4000
        const val MAX_WORDS = 3
        /** Up to here a dictation with few whole words left is still compared letter by letter. */
        const val MAX_SPELLED_CHECK = 200
        const val MAX_SWAPS = 3
        const val MIN_MEANT = 3
        // Loose on purpose ("Shivon" for "Siobhan" is 0.46): this only drops rewrites, Jev makes the call.
        const val MIN_SPELLED = 0.45
        const val MIN_SOUNDED = 0.75
        const val MAX_SENTENCE = 300

        val wordRe = Regex("[\\p{L}\\p{N}_'’-]+")

        fun tokens(text: String): List<Word> =
            wordRe.findAll(text).map { Word(it.value, it.range.first, it.range.last + 1) }.toList()

        /** Whether the words of [range] stand together, with no punctuation between them. */
        fun joined(text: String, words: List<Word>, range: IntRange): Boolean =
            (range.first until range.last).all { text.substring(words[it].end, words[it + 1].start).isBlank() }

        /** The longest common run of words, case aside, as index pairs. */
        fun commonWords(a: List<Word>, b: List<Word>): List<Pair<Int, Int>> {
            val n = Array(a.size + 1) { IntArray(b.size + 1) }
            for (i in a.indices.reversed()) {
                for (j in b.indices.reversed()) {
                    n[i][j] = if (a[i].text.equals(b[j].text, ignoreCase = true)) {
                        n[i + 1][j + 1] + 1
                    } else {
                        maxOf(n[i + 1][j], n[i][j + 1])
                    }
                }
            }
            val out = ArrayList<Pair<Int, Int>>()
            var i = 0
            var j = 0
            while (i < a.size && j < b.size) {
                when {
                    a[i].text.equals(b[j].text, ignoreCase = true) -> {
                        out.add(i to j)
                        i++
                        j++
                    }
                    n[i + 1][j] >= n[i][j + 1] -> i++
                    else -> j++
                }
            }
            return out
        }

        /** The sentence of [text] that holds position [at], cut to a sensible length around it. */
        fun sentenceAround(text: String, at: Int): String {
            var from = at
            while (from > 0 && text[from - 1] !in ".?!\n" && at - from < MAX_SENTENCE / 2) from--
            var to = at
            while (to < text.length && text[to] !in ".?!\n" && to - at < MAX_SENTENCE / 2) to++
            if (to < text.length && text[to] in ".?!") to++
            return text.substring(from, to).trim()
        }
    }
}
