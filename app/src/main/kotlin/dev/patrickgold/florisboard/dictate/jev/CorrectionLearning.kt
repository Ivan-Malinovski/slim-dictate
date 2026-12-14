// Added for Slim Dictate (see README.md).

package dev.patrickgold.florisboard.dictate.jev

import kotlinx.coroutines.CancellationException

/**
 * The fixes the user keeps making: "heard X, meant Y". A swap seen by [CorrectionWatch] is counted once Jev says
 * it fixed a mishearing. From [AFTER] times on, a later "X" is offered to Jev with the sentence it stands in, and
 * replaced only if Jev agrees. Nothing is ever replaced blindly.
 */
object CorrectionLearning {
    const val AFTER = 2
    private const val MAX_STORED = 100

    data class Fix(val heard: String, val meant: String, val count: Int)

    /** "heard<TAB>meant<TAB>count" lines. */
    fun parse(raw: String): List<Fix> = raw.lines().mapNotNull { line ->
        val parts = line.split('\t')
        if (parts.size != 3 || parts[0].isBlank() || parts[1].isBlank()) return@mapNotNull null
        Fix(parts[0], parts[1], parts[2].trim().toIntOrNull() ?: return@mapNotNull null)
    }

    fun serialize(fixes: List<Fix>): String = fixes.joinToString("\n") { "${it.heard}\t${it.meant}\t${it.count}" }

    /**
     * [fixes] with each of [swaps] counted. Changing a word back removes the fix that wrote it; a different
     * replacement for the same word starts again.
     */
    fun add(fixes: List<Fix>, swaps: List<CorrectionWatch.Swap>): List<Fix> {
        val out = ArrayList(fixes)
        for (swap in swaps) {
            val heard = swap.heard.replace(Regex("\\s+"), " ")
            val meant = swap.meant.replace(Regex("\\s+"), " ")
            // The reverse of a stored fix (not just the same word in other capitals) takes it back.
            if (out.removeAll { it.meant.equals(heard, ignoreCase = true) && it.heard.equals(meant, ignoreCase = true) && it.meant != meant }) {
                continue
            }
            val at = out.indexOfFirst { it.heard.equals(heard, ignoreCase = true) }
            val old = if (at >= 0) out.removeAt(at) else null
            val count = if (old?.meant == meant) old.count + 1 else 1
            out.add(Fix(heard, meant, count))
        }
        // The oldest unconfirmed ones make room first.
        while (out.size > MAX_STORED) out.removeAt(out.indexOfFirst { it.count < AFTER }.coerceAtLeast(0))
        return out
    }

    /** The places in [text] where a confirmed fix could apply. */
    fun find(text: String, fixes: List<Fix>): List<TermRepair.Candidate> {
        val found = ArrayList<TermRepair.Candidate>()
        for (fix in fixes) {
            if (fix.count < AFTER) continue
            val words = fix.heard.split(' ').joinToString("\\s+") { Regex.escape(it) }
            val re = Regex("(?<![\\p{L}\\p{N}_'’-])$words(?![\\p{L}\\p{N}_'’-])", RegexOption.IGNORE_CASE)
            for (m in re.findAll(text)) {
                if (m.value == fix.meant) continue
                found.add(TermRepair.Candidate(1.0, m.range.first, m.range.last + 1, m.value, fix.meant, learned = true))
            }
        }
        return found
    }

    /** The swaps Jev takes for fixed mishearings; none when it cannot be asked. */
    suspend fun judge(client: JevDecider, swaps: List<CorrectionWatch.Swap>): List<CorrectionWatch.Swap> {
        if (swaps.isEmpty()) return emptyList()
        val questions = swaps.mapIndexed { i, s ->
            "c$i" to JevQuestion(
                "A person dictated text with speech recognition and then edited it by hand. \"dictated_$i\" is what " +
                    "the recogniser wrote and \"edited_$i\" is the text after the edit: \"${s.heard}\" was replaced by " +
                    "\"${s.meant}\". Did the person fix a mishearing (they had said \"${s.meant}\", and it was " +
                    "written wrongly), rather than change what they wanted to say?",
                "The two sound alike when spoken, and the replacement is what the person must have said.",
                "The person picked a different word, name, day or meaning, or rephrased.",
            )
        }.toMap()
        val state = LinkedHashMap<String, Any>()
        swaps.forEachIndexed { i, s ->
            state["dictated_$i"] = s.before
            state["edited_$i"] = s.after
        }
        return try {
            val probs = client.decide(state, questions, JevConfig.CALL_TIMEOUT_MS).probs
            swaps.filterIndexed { i, _ -> (probs["c$i"] ?: 0.0) >= JevConfig.CORRECTION_THRESHOLD }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }
    }
}
