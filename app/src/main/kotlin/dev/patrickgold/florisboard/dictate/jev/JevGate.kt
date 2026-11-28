package dev.patrickgold.florisboard.dictate.jev

/**
 * Jev in front of the LLM (hybrid mode):
 *  1. term repair (custom words, confirmed by Jev),
 *  2. one Jev call: problem flags, clock times and "is this a new sentence",
 *  3. if "disfluent": Jev deletes fillers/stutters word by word, then re-checks the cleaned text,
 *  4. the LLM is only needed when something other than fillers is still flagged,
 *  5. the first letter is cased from the "new sentence" answer.
 * Every step is best effort: an error keeps the text so far, and a failed gate lets the LLM run as it did
 * before (see [Outcome.needsLlm]).
 */
class JevGate(
    private val client: JevClient,
    private val hybrid: Boolean,
    private val termRepair: Boolean,
    private val times: Boolean,
    private val vocabulary: List<String>,
    private val screenVocabulary: List<String> = emptyList(),
) {
    /** [fromScreen]: names that were corrected to a word seen on screen (and are not custom words yet). */
    class Outcome(val text: String, val needsLlm: Boolean, val log: String, val fromScreen: List<String> = emptyList())

    suspend fun run(input: String): Outcome {
        val started = (System.nanoTime() / 1_000_000)
        val left = { JevConfig.BUDGET_MS - ((System.nanoTime() / 1_000_000) - started) }
        val timeout = { minOf(JevConfig.CALL_TIMEOUT_MS, left().coerceAtLeast(300L)) }
        val log = StringBuilder()
        var text = input
        val fromScreen = ArrayList<String>()
        try {
            if (termRepair && (vocabulary.isNotEmpty() || screenVocabulary.isNotEmpty()) && left() > 600) {
                try {
                    // Matched locally against the custom words and the on-screen names; only the names that
                    // actually matched something are told to Jev, never the screen's vocabulary as a whole.
                    val cands = TermRepair.find(text, vocabulary, screenVocabulary)
                    log.append("screen=${screenVocabulary.size} cands=${cands.size} ")
                    if (cands.isNotEmpty()) {
                        val a = client.decide(
                            mapOf("transcript" to text, "known_names" to (vocabulary + cands.map { it.term }).distinct()),
                            TermRepair.questions(cands, onScreen = screenVocabulary.toSet() - vocabulary.toSet()),
                            timeout(),
                        )
                        val accepted = cands.filterIndexed { i, _ -> (a.probs["t$i"] ?: 0.0) >= JevConfig.TERM_THRESHOLD }
                        if (accepted.isNotEmpty()) text = TermRepair.apply(text, accepted)
                        val screenOnly = screenVocabulary.toSet() - vocabulary.toSet()
                        accepted.filter { it.term in screenOnly }.forEach { fromScreen.add(it.term) }
                        log.append("terms=${accepted.size}/${cands.size} ")
                        // Numbers only, never the words: similarity / Jev probability / source (C custom, S screen).
                        log.append(
                            "cand=" + cands.mapIndexed { i, c ->
                                "%.2f/%.2f/%s".format(c.similarity, a.probs["t$i"] ?: 0.0, (if (c.term in vocabulary) "C" else "S") + (if (c.soundsAlike) "P" else ""))
                            } + " ",
                        )
                    }
                } catch (e: Exception) {
                    log.append("terms_error=${e.javaClass.simpleName} ") // must not stop the rest
                }
            }

            val timeCands = if (times) ClockTimes.find(text) else emptyList()
            val probs = ask(text, timeCands, timeout())
            if (timeCands.isNotEmpty()) {
                val (normalized, decisions) = ClockTimes.apply(text, timeCands, probs)
                text = normalized
                log.append("times=${decisions.count { it.replacement != null }}/${decisions.size} ")
            }
            val newSentence = probs.remove("new_sentence")
            var hits = JevConfig.PROBLEM_FLAGS.filter { (probs[it] ?: 0.0) >= JevConfig.THRESHOLD }.toSet()
            log.append("flags=$hits ")
            // The "numbers" answer was given for the text as spoken: a time that has just become digits may have been
            // the only number in it, and then there is nothing left for the LLM to do.
            if ("numbers" in hits && timeCands.isNotEmpty() && text != input && left() > 600) {
                try {
                    val again = ask(text, emptyList(), timeout())
                    if ((again["numbers"] ?: 0.0) < JevConfig.THRESHOLD) hits = hits - "numbers"
                    log.append("recheck_numbers=${again["numbers"]?.let { "%.2f".format(it) }} ")
                } catch (e: Exception) {
                    log.append("recheck_error=${e.javaClass.simpleName} ")
                }
            }

            // A restatement or self-correction ("Anna, no wait, Maria") is no job for deleting words one by one: that
            // kept "wait" and dropped "Anna". The LLM gets the text as spoken instead.
            if (hybrid && "disfluent" in hits && "restated" !in hits && left() > 600) {
                try {
                    val cleaned = deleteFillers(text, timeout())
                    val changed = cleaned != text.trim()
                    text = cleaned
                    hits = hits - "disfluent"
                    if (hits.isNotEmpty() && changed && left() > 600) {
                        // With the fillers gone, does anything still look wrong? Cleaning can fix what looked broken.
                        val after = ask(cleaned, emptyList(), timeout())
                        after.remove("new_sentence")
                        hits = JevConfig.PROBLEM_FLAGS.filter { (after[it] ?: 0.0) >= JevConfig.THRESHOLD }.toSet() - "disfluent"
                    }
                } catch (e: Exception) {
                    log.append("clean_error=${e.javaClass.simpleName} ") // the uncleaned text stays
                }
            }
            if (hybrid && newSentence != null && text.isNotBlank()) text = setFirstLetter(text, newSentence)
            return Outcome(text, needsLlm = hits.isNotEmpty(), log = log.toString(), fromScreen = fromScreen)
        } catch (e: Exception) {
            // The gate itself failed: keep what we have and let the LLM run as it did without Jev.
            return Outcome(text, needsLlm = true, log = log.append("gate_error=${e.javaClass.simpleName}").toString())
        }
    }

    private suspend fun ask(text: String, timeCands: List<ClockTimes.Candidate>, timeoutMs: Long): MutableMap<String, Double> {
        val qs = LinkedHashMap<String, JevQuestion>()
        for ((name, t) in JevConfig.QUESTIONS) {
            if (name == "new_sentence" && !hybrid) continue
            qs[name] = JevQuestion("${JevConfig.CONTEXT} ${t.first}", t.second, t.third)
        }
        qs.putAll(ClockTimes.questions(timeCands))
        return LinkedHashMap(client.decide(mapOf("transcript" to text), qs, timeoutMs).probs)
    }

    private fun norm(w: String) = w.replace(Regex("[^\\p{L}\\p{N}_]+"), "").lowercase()

    /** Jev decides word by word which fillers, stutters and false starts to drop. No text is generated. */
    private suspend fun deleteFillers(text: String, timeoutMs: Long): String {
        val words = text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty() || words.size > JevConfig.MAX_DELETE_WORDS) throw IllegalStateException("size")
        val qs = LinkedHashMap<String, JevQuestion>()
        words.forEachIndexed { i, w ->
            qs["w${i + 1}"] = JevQuestion(
                "${JevConfig.CONTEXT} The words are numbered, one per line. Should word ${i + 1} (\"$w\") be deleted: " +
                    "a filler such as um/uh/øh, a word repeated by a stutter, or a false start that is restated?",
                "It is a filler, a repeated word from a stutter, or an abandoned false start.",
                "It is a meaningful word the speaker intended.",
            )
        }
        val numbered = words.mapIndexed { i, w -> "${i + 1}: $w" }.joinToString("\n")
        val probs = client.decide(mapOf("transcript" to numbered), qs, timeoutMs).probs
        var drop = words.indices.filter { (probs["w${it + 1}"] ?: 0.0) >= JevConfig.DELETE_THRESHOLD }.toMutableSet()
        // A repeated phrase ("the the", "we should, we should") with any word flagged: drop the first copy, keep
        // the last. Jev often flags only some of the words, which would otherwise leave half a phrase.
        for (n in 3 downTo 1) {
            for (i in 0..(words.size - 2 * n)) {
                val first = (i until i + n).map { norm(words[it]) }
                val second = (i + n until i + 2 * n).map { norm(words[it]) }
                val span = (i until i + 2 * n).toSet()
                if (first == second && first.all { it.isNotEmpty() } && drop.any { it in span }) {
                    drop = (drop - (i + n until i + 2 * n).toSet() + (i until i + n).toSet()).toMutableSet()
                }
            }
        }
        val kept = words.filterIndexed { i, _ -> i !in drop }.toMutableList()
        if (kept.isEmpty() || drop.size > words.size / 2.0) throw IllegalStateException("too much")
        val last = words.last()
        if ((words.size - 1) in drop && last.last() in ".?!" && kept.last().last() !in ".?!,") {
            kept[kept.size - 1] = kept.last() + last.last() // keep the sentence end when the last word was a filler
        }
        return kept.joinToString(" ")
    }

    /** Capitalise when Jev says the text starts a sentence, lowercase when it clearly continues one. */
    private fun setFirstLetter(text: String, p: Double): String {
        val m = Regex("[\\p{L}\\p{N}_]").find(text) ?: return text
        val i = m.range.first
        val word = Regex("[\\p{L}\\p{N}_'’-]+").find(text, i)?.value ?: return text
        if (p >= JevConfig.CAPITALIZE_THRESHOLD && word[0].isLowerCase()) {
            return text.substring(0, i) + word[0].uppercaseChar() + text.substring(i + 1)
        }
        val firstWords = vocabulary.map { it.trim().split(Regex("\\s+")).first().lowercase() }.toSet()
        val protected = word == "I" || word.startsWith("I'") || word.startsWith("I’") ||
            word.drop(1).any { it.isUpperCase() } || word.lowercase() in firstWords
        if (p <= JevConfig.LOWERCASE_BELOW && word[0].isUpperCase() && !protected) {
            return text.substring(0, i) + word[0].lowercaseChar() + text.substring(i + 1)
        }
        return text
    }
}
