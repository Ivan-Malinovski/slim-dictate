package dev.patrickgold.florisboard.dictate.jev

/**
 * Ambiguous clock times default to PM ("4.30" -> "16:30"), with English and Danish word forms
 * ("four thirty", "half past four", "halv fem", "kvart over fire"). Local matching finds candidates;
 * Jev confirms each one in context and the code applies it.
 */
object ClockTimes {
    class Candidate(val start: Int, val end: Int, val heard: String, val hour: Int, val minute: String)

    class Decision(val heard: String, val pm: Double, val am: Double, val replacement: String?)

    private val EN_NUMBERS: Map<Int, String> = buildMap {
        val low = ("zero one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen " +
            "sixteen seventeen eighteen nineteen").split(" ")
        low.forEachIndexed { i, w -> put(i, w) }
        for ((tens, word) in listOf(20 to "twenty", 30 to "thirty", 40 to "forty", 50 to "fifty")) {
            put(tens, word)
            for (ones in 1..9) put(tens + ones, "$word ${low[ones]}")
        }
    }

    private val DA_NUMBERS: Map<Int, String> = buildMap {
        val low = ("nul en to tre fire fem seks syv otte ni ti elleve tolv tretten fjorten femten seksten sytten " +
            "atten nitten").split(" ")
        low.forEachIndexed { i, w -> put(i, w) }
        for ((tens, word) in listOf(20 to "tyve", 30 to "tredive", 40 to "fyrre", 50 to "halvtreds")) {
            put(tens, word)
            for (ones in 1..9) put(tens + ones, "${low[ones]}og$word")
        }
    }

    private fun numberPattern(words: Collection<String>): String =
        "(?:" + words.sortedByDescending { it.length }.joinToString("|") { it.replace(" ", "[ -]+") } + ")"

    private fun normWord(w: String): String = w.lowercase().replace(Regex("[ -]+"), " ")

    private class WordRegexes(val regex: Regex, val values: Map<String, Int>, val hours: Map<String, Int>, val danish: Boolean)

    private val wordRegexes: List<WordRegexes> by lazy {
        listOf(EN_NUMBERS to false, DA_NUMBERS to true).map { (numbers, danish) ->
            val values = HashMap<String, Int>()
            numbers.forEach { (n, word) -> values[word] = n }
            if (danish) values["et"] = 1
            val hours = values.filterValues { it in 1..12 }
            val hp = numberPattern(hours.keys)
            val mp = numberPattern(values.keys)
            val relative = if (danish) {
                "(?<relative>halv|kvart\\s+over|kvart\\s+i)\\s+(?<rh>$hp)"
            } else {
                "(?<relative>half\\s+past|quarter\\s+past|quarter\\s+to)\\s+(?<rh>$hp)"
            }
            // "ten past five", "twenty to six" / "ti over fem", "ti i fem": minutes before or after an hour.
            val minutesForm = if (danish) {
                "(?<mn>$mp)(?:\\s+minutter?)?\\s+(?<dir>over|i)\\s+(?<mh>$hp)"
            } else {
                "(?<mn>$mp)(?:\\s+minutes?)?\\s+(?<dir>past|after|to|till|before)\\s+(?<mh>$hp)"
            }
            val pattern = "(?i)(?<![\\p{L}\\p{N}_-])(?:$relative|$minutesForm|(?<h>$hp)(?:[ -]+(?<m>$mp)|\\s+o['’]clock)?)(?![\\p{L}\\p{N}_-])"
            WordRegexes(Regex(pattern), values, hours, danish)
        }
    }

    private fun MatchResult.named(name: String): String? =
        (groups as MatchNamedGroupCollection)[name]?.value

    private fun wordTimeCandidates(text: String): List<Candidate> {
        val found = ArrayList<Candidate>()
        for (w in wordRegexes) {
            for (match in w.regex.findAll(text)) {
                val relativeRaw = match.named("relative")
                val minutesRaw = match.named("mn")
                val hour: Int
                val minute: Int
                if (minutesRaw != null) {
                    val mins = w.values[normWord(minutesRaw)] ?: continue
                    if (mins !in 1..29) continue
                    val base = w.hours[normWord(match.named("mh")!!)] ?: continue
                    val past = match.named("dir")!!.lowercase().let { it == "past" || it == "after" || it == "over" }
                    hour = if (past) base else Math.floorMod(base - 2, 12) + 1
                    minute = if (past) mins else 60 - mins
                } else if (relativeRaw != null) {
                    val relative = normWord(relativeRaw)
                    var h = w.hours[normWord(match.named("rh")!!)] ?: continue
                    var mi = if (relative == "halv" || relative == "half past") 30 else 15
                    if (relative == "halv" || relative == "kvart i" || relative == "quarter to") {
                        h = Math.floorMod(h - 2, 12) + 1
                        if (relative != "halv") mi = 45
                    }
                    hour = h
                    minute = mi
                } else {
                    hour = w.hours[normWord(match.named("h")!!)] ?: continue
                    minute = match.named("m")?.let { w.values[normWord(it)] } ?: 0
                }
                found.add(Candidate(match.range.first, match.range.last + 1, match.value, hour, "%02d".format(minute)))
            }
        }
        // Prefer full expressions over the hour words inside them, across both languages.
        val chosen = ArrayList<Candidate>()
        for (c in found.sortedByDescending { it.end - it.start }) {
            if (chosen.all { c.end <= it.start || c.start >= it.end }) chosen.add(c)
        }
        return chosen
    }

    private val numeric = Regex("(?<![\\p{L}\\p{N}_.:/+\\-])(?<h>0?[1-9]|1[01])(?:[.:](?<m>[0-5]\\d))?(?![\\p{L}\\p{N}_:/]|\\.\\d)")
    private val bareHours: Set<String> by lazy {
        (EN_NUMBERS.filterKeys { it in 1..12 }.values + DA_NUMBERS.filterKeys { it in 1..12 }.values + "et").toSet()
    }
    private val clockCue = Regex(
        "(?i)\\b(?:at|by|until|around|before|after|from|between|klokken|kl\\.?|ved|omkring|efter|før|til|fra)\\s*$",
    )
    private val ampmFollows = Regex("(?i)^\\s*[ap]\\s*\\.?\\s*m\\.?(?![\\p{L}\\p{N}_])")

    /** Numeric and spelled-out candidates (hours 1-11); Jev confirms clock meaning and half-day. */
    fun find(text: String, max: Int = JevConfig.TIME_MAX): List<Candidate> {
        val found = ArrayList<Candidate>()
        for (m in numeric.findAll(text)) {
            found.add(Candidate(m.range.first, m.range.last + 1, m.value, m.named("h")!!.toInt(), m.named("m") ?: "00"))
        }
        for (c in wordTimeCandidates(text)) {
            // Twelve is no half-day question (noon), but a spoken one is still a time: "twelve thirty", "quarter to
            // one". A bare "twelve" is far too often a quantity.
            if (c.hour == 12 && c.heard.lowercase() in bareHours) continue
            if (c.hour > 12) continue
            // Avoid asking about every English "to" or Danish "en": bare word hours need a clock cue.
            if (c.heard.lowercase() in bareHours && !clockCue.containsMatchIn(text.substring(0, c.start))) continue
            found.add(c)
        }
        found.sortBy { it.start }
        return found.filter { !ampmFollows.containsMatchIn(text.substring(it.end)) }.take(max)
    }

    fun questions(cands: List<Candidate>): Map<String, JevQuestion> {
        val out = LinkedHashMap<String, JevQuestion>()
        cands.forEachIndexed { i, c ->
            if (c.hour == 12) {
                val target = "12:${c.minute}"
                out["time_${i}_x"] = JevQuestion(
                    instructions = "${JevConfig.CONTEXT} Consider ONLY the occurrence \"${c.heard}\" at character offsets " +
                        "${c.start}:${c.end} (zero-based, end exclusive). Should code replace it with \"$target\"? " +
                        "Replace only a time of day, never a decimal, price, duration, date, quantity, list number, " +
                        "score, version, address or identifier. If an explicit AM/PM marker applies to this time, " +
                        "always answer false: keep it verbatim. The transcript may be Danish, English or a mix.",
                    yes = "This is a clock time without an AM/PM marker and \"$target\" expresses the intended time.",
                    no = "It is not a clock time, has an explicit AM/PM marker, or is uncertain.",
                )
                return@forEachIndexed
            }
            for (period in listOf("pm", "am")) {
                val target = "%02d:%s".format(c.hour + if (period == "pm") 12 else 0, c.minute)
                val rule = if (period == "pm") {
                    "The speaker usually means PM when no half-day is stated: assume afternoon/evening for an " +
                        "otherwise ambiguous clock time. Do not choose PM if the context indicates morning or after midnight."
                } else {
                    "Choose AM only when the context explicitly indicates morning or after midnight. " +
                        "For example, 'at 1:30 after midnight' is 01:30 and should be converted. " +
                        "An ambiguous clock time defaults to PM, so do not choose AM for it."
                }
                out["time_${i}_$period"] = JevQuestion(
                    instructions = "${JevConfig.CONTEXT} Consider ONLY the occurrence \"${c.heard}\" at character offsets " +
                        "${c.start}:${c.end} (zero-based, end exclusive). Should code replace it with \"$target\"? $rule " +
                        "Replace only a time of day, never a decimal, price, duration, date, quantity, list number, " +
                        "score, version, address or identifier. Bare hours may count as clock times when context " +
                        "makes that clear. If an explicit AM/PM marker (a.m., p.m., am, pm, etc.) applies to this " +
                        "time, including a shared marker on a time range, always answer false: keep it verbatim. " +
                        "Only literal AM/PM abbreviations count as those markers: words like 'morning' and " +
                        "'om morgenen' instead call for AM conversion. A standalone H.MM or H:MM expression " +
                        "with no other context is a clock time by this speaker's convention and defaults to PM. " +
                        "The transcript may be Danish, English or a mix.",
                    yes = "This is a clock time without an AM/PM marker and \"$target\" expresses the intended time.",
                    no = "It is not a clock time, has an explicit AM/PM marker, indicates the other half-day, or is uncertain.",
                )
            }
        }
        return out
    }

    /** Applies the confident answers (exactly one of PM/AM at or above the threshold). Removes the time answers from [probs]. */
    fun apply(text: String, cands: List<Candidate>, probs: MutableMap<String, Double>): Pair<String, List<Decision>> {
        val accepted = ArrayList<Triple<Int, Int, String>>()
        val decisions = ArrayList<Decision>()
        cands.forEachIndexed { i, c ->
            if (c.hour == 12) {
                val x = probs.remove("time_${i}_x") ?: 0.0
                var target12: String? = null
                if (x >= JevConfig.TIME_THRESHOLD) {
                    target12 = "12:${c.minute}"
                    accepted.add(Triple(c.start, c.end, target12))
                }
                decisions.add(Decision(c.heard, x, 0.0, target12))
                return@forEachIndexed
            }
            val pm = probs.remove("time_${i}_pm") ?: 0.0
            val am = probs.remove("time_${i}_am") ?: 0.0
            var target: String? = null
            if ((pm >= JevConfig.TIME_THRESHOLD) != (am >= JevConfig.TIME_THRESHOLD)) {
                target = "%02d:%s".format(c.hour + if (pm >= JevConfig.TIME_THRESHOLD) 12 else 0, c.minute)
                accepted.add(Triple(c.start, c.end, target))
            }
            decisions.add(Decision(c.heard, pm, am, target))
        }
        var out = text
        for ((s, e, t) in accepted.reversed()) out = out.substring(0, s) + t + out.substring(e)
        return out to decisions
    }
}
