package dev.patrickgold.florisboard.dictate.jev

/**
 * Fixes names the speech model mishears ("proxmok" -> Proxmox) using the user's custom words as the
 * vocabulary: local fuzzy matching finds candidates, Jev confirms each in context, code applies it.
 */
object TermRepair {
    class Candidate(
        val similarity: Double,
        val start: Int,
        val end: Int,
        val heard: String,
        val term: String,
        val soundsAlike: Boolean = false,
        /** A fix the user has made before (see [CorrectionLearning]). */
        val learned: Boolean = false,
    )

    private val nonWord = Regex("[^\\p{L}\\p{N}]+")
    private val wordRe = Regex("[\\p{L}\\p{N}_'’-]+")

    fun squash(s: String): String = s.lowercase().replace(nonWord, "")

    /**
     * A rough "how it sounds" key: the consonants, with voicing and a few spellings folded together, vowels
     * dropped. "Onrate" and "Unraid" both give "nrt", "Next Cloud" and "Nextcloud" both "nkstklt", "Proxmok" and
     * "Proxmox" are one letter apart. Deliberately crude (no language knowledge beyond English-ish digraphs and
     * the Danish letters): it only has to find candidates, and Jev decides in context.
     */
    fun skeleton(word: String): String {
        var s = java.text.Normalizer.normalize(word.lowercase(), java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
        s = s.replace("æ", "e").replace("ø", "o").replace("å", "a").replace("ß", "s").filter { it.isLetter() }
        s = s.replace("tch", "X").replace("sch", "X").replace("ch", "X").replace("sh", "X")
            .replace("ph", "f").replace("ck", "k").replace("qu", "kw").replace("th", "t")
            .replace("q", "X").replace("j", "X").replace("x", "ks").replace("z", "s")
            .replace(Regex("c(?=[eiy])"), "s").replace("c", "k")
            .replace("h", "")
        s = s.replace(Regex("[aeiouy]"), "")
            .replace("b", "p").replace("d", "t").replace("g", "k").replace("v", "f")
        return s.replace(Regex("(.)\\1+"), "$1")
    }

    /** difflib.SequenceMatcher.ratio() without junk handling: 2*M / (len(a)+len(b)). */
    fun ratio(a: String, b: String): Double {
        if (a.isEmpty() && b.isEmpty()) return 1.0
        return 2.0 * matching(a, 0, a.length, b, 0, b.length) / (a.length + b.length)
    }

    private fun matching(a: String, alo: Int, ahi: Int, b: String, blo: Int, bhi: Int): Int {
        // Longest common block; ties go to the earliest in a, then the earliest in b (as difflib does).
        var bestI = alo
        var bestJ = blo
        var bestSize = 0
        var prev = IntArray(bhi - blo + 1)
        for (i in alo until ahi) {
            val cur = IntArray(bhi - blo + 1)
            for (j in blo until bhi) {
                if (a[i] == b[j]) {
                    val k = prev[j - blo] + 1
                    cur[j - blo + 1] = k
                    if (k > bestSize) {
                        bestSize = k
                        bestI = i - k + 1
                        bestJ = j - k + 1
                    }
                }
            }
            prev = cur
        }
        if (bestSize == 0) return 0
        return bestSize +
            matching(a, alo, bestI, b, blo, bestJ) +
            matching(a, bestI + bestSize, ahi, b, bestJ + bestSize, bhi)
    }

    /** Runs of 1-3 words that look like a vocabulary term but are not written exactly as it; best first, no overlaps. */
    fun find(text: String, terms: List<String>, screenTerms: List<String> = emptyList()): List<Candidate> {
        val words = wordRe.findAll(text).map { it.range.first to it.range.last + 1 }.toList()
        // Slim Dictate: ordinary words never enter the loose name or multi-word matching paths.
        val (names, ordinary) = screenTerms.partition(ScreenVocabulary::isNameLike)
        val ordinarySet = ordinary.toHashSet()
        val byInitial = ordinary.filter { it.length >= 4 }.groupBy { it.first() }
        val sounds = mutableMapOf<String, String>()
        // Custom spellings win a clash.
        val known = (names + terms).associateBy { squash(it) }
        val squashedTerms = terms.map { it to squash(it) }.filter { it.second.length >= 4 }
        val squashedScreen = names.map { it to squash(it) }.filter { it.second.length >= 4 }
        val skeletons = (names + terms).distinct().map { it to skeleton(it) }.filter { it.second.length >= 3 }
        val found = ArrayList<Candidate>()
        for (i in words.indices) {
            for (n in 1..3) {
                if (i + n > words.size) break
                val win = words.subList(i, i + n)
                if (win.zipWithNext().any { (a, b) -> text.substring(a.second, b.first).isNotBlank() }) break
                val heard = text.substring(win.first().first, win.last().second)
                val key = squash(heard)
                if (key.length < 4) continue
                val best: Pair<Double, String> = known[key]?.let { 1.0 to it } ?: run {
                    val custom = squashedTerms.filter { Math.abs(key.length - it.second.length) <= 1 }
                        .map { ratio(key, it.second) to it.first }
                        .filter { it.first >= JevConfig.TERM_SIMILARITY }
                        .maxByOrNull { it.first }
                    // A name that is visible on screen: looser, but it must start with the same letter.
                    val screen = squashedScreen.filter { Math.abs(key.length - it.second.length) <= 2 && it.second[0] == key[0] }
                        .map { ratio(key, it.second) to it.first }
                        .filter { it.first >= JevConfig.SCREEN_SIMILARITY }
                        .maxByOrNull { it.first }
                    listOfNotNull(custom, screen).maxByOrNull { it.first } ?: (0.0 to "")
                }
                // By sound: the same consonants, spelled however the speech model chose to spell them.
                val heardSkeleton = skeleton(heard)
                val sound = if (heardSkeleton.length >= 3) {
                    // Skeletons of about the same length: a window that swallowed a neighbouring word is no match.
                    skeletons.filter { Math.abs(heardSkeleton.length - it.second.length) <= 1 }
                        .map { ratio(heardSkeleton, it.second) to it.first }
                        // An inflection ("proxmoxes" for "Proxmox") is the same word, not a mishearing.
                        .filter { it.first >= JevConfig.PHONETIC_SIMILARITY && it.second != heard && !isInflection(key, squash(it.second)) }
                        .maxByOrNull { it.first }
                } else {
                    null
                }
                val pick = listOfNotNull(best.takeIf { it.first > 0.0 }, sound).maxByOrNull { it.first }
                if (pick != null && heard != pick.second) {
                    found.add(
                        Candidate(pick.first, win.first().first, win.last().second, heard, pick.second, soundsAlike = sound != null),
                    )
                }
            }
        }
        // Preserve name/custom matches first. Avoid case changes, inflections and weak sound matches.
        val contextual = if (ordinary.isEmpty()) emptyList() else words.mapNotNull { (start, end) ->
            val heard = text.substring(start, end)
            val key = heard.lowercase()
            if (key.length < 4 || key in ordinarySet || key in known || !key.all { it.isLetter() }) return@mapNotNull null
            val options = byInitial[key.first()] ?: return@mapNotNull null
            val sound = skeleton(key)
            options.asSequence()
                .filter { kotlin.math.abs(it.length - key.length) <= 1 && !isInflection(key, it) }
                .mapNotNull { term ->
                    val score = ratio(key, term)
                    val sameSound = sound.length >= 3 && sounds.getOrPut(term) { skeleton(term) } == sound
                    if (score >= JevConfig.SCREEN_WORD_SIMILARITY ||
                        (sameSound && score >= JevConfig.SCREEN_WORD_SOUND_SIMILARITY)
                    ) {
                        Candidate(score, start, end, heard, term, soundsAlike = sameSound)
                    } else null
                }.maxByOrNull { it.similarity }
        }
        val chosen = ArrayList<Candidate>()
        for (c in found.sortedByDescending { it.similarity } + contextual.sortedByDescending { it.similarity }) {
            if (chosen.size == JevConfig.TERM_MAX) break
            if (chosen.all { c.end <= it.start || c.start >= it.end }) chosen.add(c)
        }
        return chosen
    }

    private fun isInflection(a: String, b: String): Boolean = a.startsWith(b) || b.startsWith(a)

    fun questions(cands: List<Candidate>, onScreen: Set<String> = emptySet()): Map<String, JevQuestion> =
        cands.mapIndexed { i, c ->
            val visible = if (c.term in onScreen) {
                " The suggested word appears on screen. Visibility alone is weak evidence."
            } else {
                ""
            } + (if (c.soundsAlike) " The two sound alike when spoken." else "") +
                if (c.learned) {
                    " The speaker has corrected \"${c.heard}\" to \"${c.term}\" in earlier dictations."
                } else {
                    ""
                }
            "t$i" to JevQuestion(
                instructions = "${JevConfig.CONTEXT} Is \"${c.heard}\" a mishearing of the word, name or identifier " +
                    "\"${c.term}\" in this sentence? Keep the original if it already makes sense.$visible",
                yes = "The proposed spelling fits the speaker's intended meaning and fixes a recognition error.",
                no = "The original wording fits, the replacement changes the meaning, or the evidence is uncertain.",
            )
        }.toMap()

    fun apply(text: String, accepted: List<Candidate>): String {
        var out = text
        for (c in accepted.sortedByDescending { it.start }) out = out.substring(0, c.start) + c.term + out.substring(c.end)
        return out
    }
}
