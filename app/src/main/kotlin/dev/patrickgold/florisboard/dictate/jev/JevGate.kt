package dev.patrickgold.florisboard.dictate.jev

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/**
 * Jev in front of the LLM (hybrid mode). Requests that do not depend on each other go out at the same time:
 *  1. term repair (custom words and the user's own earlier fixes, confirmed by Jev), the problem flags, clock times and "is this a new sentence",
 *     and filler removal when the text visibly has fillers or doubled words,
 *  2. the accepted names and times are written in,
 *  3. if "disfluent": Jev deletes fillers/stutters word by word (asked now, if the answer from 1 does not fit),
 *  4. if the text has changed and something is still flagged, the flags are asked once more,
 *  5. the LLM is only needed when something other than fillers is still flagged,
 *  6. the first letter is cased from the "new sentence" answer.
 * Every step is best effort: an error keeps the text so far, and a failed gate lets the LLM run as it did
 * before (see [Outcome.needsLlm]).
 */
class JevGate(
    private val client: JevDecider,
    private val hybrid: Boolean,
    private val termRepair: Boolean,
    private val times: Boolean,
    private val vocabulary: List<String>,
    private val screenVocabulary: List<String> = emptyList(),
    private val corrections: List<CorrectionLearning.Fix> = emptyList(),
    private val topic: List<String> = emptyList(),
    private val overlaps: List<TermRepair.Candidate> = emptyList(),
) {
    /**
     * [fromScreen]: names that were corrected to a word seen on screen (and are not custom words yet).
     * [flags]: what Jev still finds wrong with [text]; empty if the gate failed.
     */
    class Outcome(
        val text: String,
        val needsLlm: Boolean,
        val log: String,
        val fromScreen: List<String> = emptyList(),
        val flags: Set<String> = emptySet(),
    )

    suspend fun run(input: String): Outcome {
        val started = (System.nanoTime() / 1_000_000)
        val left = { JevConfig.BUDGET_MS - ((System.nanoTime() / 1_000_000) - started) }
        val timeout = { minOf(JevConfig.CALL_TIMEOUT_MS, left().coerceAtLeast(300L)) }
        val log = StringBuilder()
        var text = input
        val fromScreen = ArrayList<String>()
        try {
            return coroutineScope {
                val matching = termRepair && (vocabulary.isNotEmpty() || screenVocabulary.isNotEmpty())
                // Matched locally against the custom words and the on-screen terms; only the terms that
                // actually matched something are told to Jev, never the screen's vocabulary as a whole.
                val matched = if (matching) TermRepair.find(input, vocabulary, screenVocabulary) else emptyList()
                // A fix the user has made before beats a guess by similarity over the same words.
                val learned = CorrectionLearning.find(input, corrections)
                // Slim Dictate: a full product name takes precedence over its individual screen tokens.
                // Keep learned/custom spellings first. A partial name must never expand to a longer one.
                val contextual = if (termRepair && topic.isNotEmpty()) {
                    ConversationContext.candidates(input, topic).filter { it.term !in screenVocabulary && it.term !in vocabulary }
                } else emptyList()
                val cands = mutableListOf<TermRepair.Candidate>()
                for (c in learned + matched.filter { it.term in vocabulary } + overlaps + contextual + matched) {
                    if (cands.size == JevConfig.TERM_MAX) break
                    if (c !in overlaps && !c.learned && c.term !in vocabulary &&
                        MeaningCheck.changedNumber(c.heard, c.term)) continue
                    if (cands.none { c.start < it.end && it.start < c.end }) cands.add(c)
                }
                val bundled = matched.isEmpty() && learned.isEmpty() && cands.isNotEmpty()
                if (matching) log.append("screen=${screenVocabulary.size} ")
                if (matching || learned.isNotEmpty()) log.append("cands=${cands.size} learned=${learned.size} ")
                val timeCands = if (times) ClockTimes.find(input) else emptyList()

                val termsCall = if (cands.isEmpty() || bundled) null else async { attempt { askTerms(input, cands, timeout()) } }
                val flagsCall = async {
                    attempt { ask(input, timeCands, timeout(), if (bundled) cands else emptyList()) }
                }
                // Asked ahead only when it is very likely to be needed, since it is a question for every word.
                val deleteCall = if (hybrid && looksDisfluent(input)) {
                    async { attempt { deleteFillers(input, timeout()) } }
                } else {
                    null
                }

                var accepted = emptyList<TermRepair.Candidate>()
                val termAnswers = if (bundled) flagsCall.await() else termsCall?.await()
                termAnswers?.onSuccess { found ->
                    accepted = cands.filterIndexed { i, candidate ->
                        val p = found["t$i"] ?: return@filterIndexed false
                        // A reading match asks about intentional deviation. Missing/uncertain answers keep speech.
                        if (candidate in overlaps) p <= ScreenOverlap.MAX_DEVIATION else p >= JevConfig.TERM_THRESHOLD
                    }
                    val screenOnly = screenVocabulary.toSet() - vocabulary.toSet()
                    accepted.filter { it !in overlaps && it.term in screenOnly && ScreenVocabulary.isNameLike(it.term) }.forEach { fromScreen.add(it.term) }
                    log.append("terms=${accepted.size}/${cands.size} ")
                    // Numbers only, never the words: similarity / Jev probability / source (C custom, S screen).
                    log.append(
                        "cand=" + cands.mapIndexed { i, c ->
                            "%.2f/%.2f/%s".format(c.similarity, found["t$i"] ?: 0.0, (if (c.learned) "L" else if (c.term in vocabulary) "C" else "S") + (if (c.soundsAlike) "P" else ""))
                        } + " ",
                    )
                }?.onFailure { log.append("terms_error=${it.javaClass.simpleName} ") } // must not stop the rest
                // The names are written in even if the other request fails.
                text = TermRepair.apply(input, accepted)

                val probs = flagsCall.await().getOrThrow()
                if (timeCands.isNotEmpty()) {
                    // Names and times were both found in the text as spoken, so they are written in together.
                    val (_, decisions) = ClockTimes.apply(input, timeCands, probs)
                    val timeEdits = timeCands.zip(decisions).mapNotNull { (c, d) ->
                        val replacement = d.replacement ?: return@mapNotNull null
                        if (accepted.any { c.start < it.end && it.start < c.end }) return@mapNotNull null
                        TermRepair.Candidate(1.0, c.start, c.end, c.heard, replacement)
                    }
                    text = TermRepair.apply(input, accepted + timeEdits)
                    log.append("times=${timeEdits.size}/${decisions.size} ")
                }
                val newSentence = probs.remove("new_sentence")
                var hits = flagged(probs)
                log.append("flags=$hits ")

                // A restatement or self-correction ("Anna, no wait, Maria") is no job for deleting words one by one: that
                // kept "wait" and dropped "Anna". The LLM gets the text as spoken instead.
                var cleaned = false
                if (hybrid && "disfluent" in hits && "restated" !in hits && left() > 600) {
                    // The answer asked ahead is for the text as spoken; after a name or time edit it is asked again.
                    val deletion = if (deleteCall != null && text == input) {
                        deleteCall.await()
                    } else {
                        val current = text
                        attempt { deleteFillers(current, timeout()) }
                    }
                    deletion.onSuccess {
                        // Surrounding space is not a change worth another question.
                        if (it != text.trim()) text = it
                        hits = hits - "disfluent"
                        cleaned = true
                    }.onFailure { log.append("clean_error=${it.javaClass.simpleName} ") } // the uncleaned text stays
                }
                deleteCall?.cancel()

                // The flags were answered for the text as spoken. A corrected name, a time now in digits or removed
                // fillers can leave nothing for the LLM to do. A restatement goes to the LLM whatever the answer.
                if (!bundled && text != input && hits.isNotEmpty() && "restated" !in hits && left() > 600) {
                    val current = text
                    attempt { ask(current, emptyList(), timeout()) }.onSuccess { after ->
                        after.remove("new_sentence")
                        hits = flagged(after)
                        if (cleaned) hits = hits - "disfluent"
                        log.append("recheck=$hits ")
                    }.onFailure { log.append("recheck_error=${it.javaClass.simpleName} ") }
                }
                if (hybrid && newSentence != null && text.isNotBlank()) text = setFirstLetter(text, newSentence)
                Outcome(text, needsLlm = hits.isNotEmpty(), log = log.toString(), fromScreen = fromScreen, flags = hits)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The gate itself failed: keep what we have and let the LLM run as it did without Jev.
            return Outcome(text, needsLlm = true, log = log.append("gate_error=${e.javaClass.simpleName}").toString())
        }
    }

    /** A failed request as a value, so that it does not take down the requests running beside it. */
    private suspend fun <T> attempt(block: suspend () -> T): Result<T> =
        try {
            Result.success(block())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }

    private fun flagged(probs: Map<String, Double>): Set<String> =
        JevConfig.PROBLEM_FLAGS.filter { (probs[it] ?: 0.0) >= JevConfig.THRESHOLD }.toSet()

    private fun looksDisfluent(text: String): Boolean {
        val words = text.trim().split(Regex("\\s+")).map { norm(it) }
        if (words.size > JevConfig.MAX_DELETE_WORDS) return false
        return words.any { it in JevConfig.FILLERS } || words.zipWithNext().any { (a, b) -> a.isNotEmpty() && a == b }
    }

    private fun topicState(): Map<String, Any> =
        if (topic.isEmpty()) emptyMap() else mapOf("topic_terms" to topic)

    private fun termQuestions(cands: List<TermRepair.Candidate>): Map<String, JevQuestion> {
        val questions = TermRepair.questions(cands, onScreen = screenVocabulary.toSet() - vocabulary.toSet())
        if (topic.isEmpty() && overlaps.isEmpty()) return questions
        return cands.mapIndexed { i, candidate ->
            val key = "t$i"
            val q = questions.getValue(key)
            val named = candidate.term in topic && ' ' in candidate.term && !candidate.learned && candidate.term !in vocabulary
            key to when {
                candidate in overlaps -> ScreenOverlap.question(candidate)
                named -> ConversationContext.question(candidate)
                else -> JevQuestion(q.instructions + " " + ConversationContext.GUIDANCE, q.yes, q.no)
            }
        }.toMap()
    }

    private suspend fun askTerms(text: String, cands: List<TermRepair.Candidate>, timeoutMs: Long): Map<String, Double> =
        client.decide(
            mapOf("transcript" to text, "known_terms" to (vocabulary + cands.map { it.term }).distinct()) + topicState(),
            termQuestions(cands),
            timeoutMs,
        ).probs

    private suspend fun ask(text: String, timeCands: List<ClockTimes.Candidate>, timeoutMs: Long, bundled: List<TermRepair.Candidate> = emptyList()): MutableMap<String, Double> {
        val qs = LinkedHashMap<String, JevQuestion>()
        for ((name, t) in JevConfig.QUESTIONS) {
            if (name == "new_sentence" && !hybrid) continue
            qs[name] = JevQuestion("${JevConfig.CONTEXT} ${t.first}", t.second, t.third)
        }
        qs.putAll(ClockTimes.questions(timeCands))
        if (bundled.isNotEmpty()) qs.putAll(termQuestions(bundled))
        return LinkedHashMap(client.decide(mapOf("transcript" to text) + topicState(), qs, timeoutMs).probs)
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
