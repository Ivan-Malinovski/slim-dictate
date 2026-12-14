package dev.patrickgold.florisboard.dictate.jev

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlin.test.Test

/**
 * Does cleaning up while the user talks shorten the wait after stop, and what does it do to the text? Compares the
 * cleanup of the whole text with the cleanup of its sentences, on made-up dictations with expected results.
 * Runs only when JEV_KEY is set in the environment.
 */
class CleanupBenchTest {
    private class Case(
        val group: String,
        val text: String,
        val has: List<String> = emptyList(),
        val hasNot: List<String> = emptyList(),
        val same: Boolean = false,
        val list: Boolean = false,
    ) {
        fun passes(out: String): Boolean {
            if (same) return out.trim() == text
            // A list is either laid out as one or left as prose, never half of each.
            if (list) {
                val marked = out.lines().count { Regex("^\\s*(\\d+[.)]|[-•*])\\s").containsMatchIn(it) }
                if (marked == 1 || marked == 2) return false
            }
            return has.all { Bench.word(it).containsMatchIn(out) } && hasNot.none { Bench.word(it).containsMatchIn(out) }
        }
    }

    private val vocabulary = listOf("Proxmox", "CalDAV", "Tailscale")

    private val cases = listOf(
        Case("clean", "Can you send me the invoice when you get a chance?", same = true),
        Case("clean", "The package arrived this morning. Everything looks fine. I will set it up tonight.", same = true),
        Case("clean", "Jeg kommer lidt senere i dag. Toget er forsinket igen. Kan du starte mødet uden mig?", same = true),
        Case("clean", "Thanks for the quick reply. That works for me. Let us talk again next week.", same = true),
        Case("clean", "Husk at tage nøglerne med. Døren smækker bag dig. Jeg er hjemme til aftensmad.", same = true),
        Case(
            "clean",
            "I wanted to give you a short update on the kitchen. The cabinets arrived on Monday. " +
                "Two of the doors had scratches on them. I took pictures and sent them to the shop. " +
                "The floor has to wait until the doors are replaced. Otherwise we risk damaging it. " +
                "We are still within the budget. Let me know if anything is unclear.",
            same = true,
        ),

        Case("filler", "Um I think we should, we should move the meeting to Thursday.", hasNot = listOf("um", "we should, we should"), has = listOf("Thursday")),
        Case("filler", "The report is uh almost done. I just need to um check the figures. Then it is yours.", has = listOf("figures", "yours"), hasNot = listOf("uh", "um")),
        Case("filler", "Øh jeg tror vi tager bilen i morgen. Det er øhm nemmere med alle tingene.", has = listOf("bilen", "nemmere"), hasNot = listOf("øh", "øhm")),
        Case("filler", "I I looked at the contract. It seems fine to me. We can uh sign it on Friday.", has = listOf("contract", "Friday"), hasNot = listOf("I I", "uh")),
        Case(
            "filler",
            "So um I looked at the budget yesterday evening. The travel costs are much higher than we planned. " +
                "Most of it is the two flights in March. I think we can um save some money by taking the train. " +
                "The hotel is fine as it is. Can you check the prices before Friday? Then we decide on Monday.",
            has = listOf("budget", "train", "Monday"), hasNot = listOf("um"),
        ),

        Case("fix1", "Let's meet on Tuesday, no wait, Wednesday at the office.", has = listOf("Wednesday", "office"), hasNot = listOf("Tuesday", "no wait")),
        Case("fix1", "Send it to Maria, I mean Anna, before lunch.", has = listOf("Anna", "lunch"), hasNot = listOf("Maria", "I mean")),
        Case("fix1", "Vi ses mandag, nej undskyld, tirsdag efter arbejde.", has = listOf("tirsdag"), hasNot = listOf("mandag", "undskyld")),

        Case("fix2", "Let's meet at the station on Tuesday. No wait, Wednesday works better. I will bring the signed papers. Remember your passport.", has = listOf("Wednesday", "passport"), hasNot = listOf("Tuesday", "no wait")),
        Case("fix2", "Send the report to Maria. Actually, send it to Anna instead. She is waiting for it.", has = listOf("Anna", "waiting"), hasNot = listOf("Maria", "actually")),
        Case("fix2", "We need four chairs for the guests. Make that six. They can go in the back room.", has = listOf("six|6", "back room"), hasNot = listOf("four|4", "make that")),
        Case("fix2", "Book the table for Friday. Hmm, Saturday is probably better. Ask for a seat by the window.", has = listOf("Saturday", "window"), hasNot = listOf("Friday", "hmm")),
        Case("fix2", "The meeting starts at nine. Sorry, I meant ten. Please be on time.", has = listOf("ten|10(:00)?"), hasNot = listOf("nine|9(:00)?", "sorry")),
        Case("fix2", "Jeg henter børnene på fredag. Nej, det bliver torsdag. Du skal ikke gøre noget.", has = listOf("torsdag"), hasNot = listOf("fredag", "nej")),
        Case("fix2", "I will call the plumber tomorrow. Scratch that. The landlord will do it. I just have to be home.", has = listOf("landlord", "home"), hasNot = listOf("scratch that", "I will call the plumber")),
        // Not corrections: the words that usually take something back, used normally.
        Case("fix2", "Did you like the film? No, I fell asleep halfway. Actually the ending was good.", same = true),

        Case("number", "We sold three hundred and twenty tickets. That is about forty percent more than last year. The goal was two hundred and fifty.", has = listOf("320", "40 ?%|40 percent", "250")),
        Case("number", "The rent goes up by four hundred and fifty kroner from January.", has = listOf("450")),
        Case("number", "Vi er fireogtyve til festen. Bestil derfor tredive kuverter.", has = listOf("24", "30")),
        Case("number", "The flat is eighty five square metres. It costs twelve thousand a month. The deposit is thirty six thousand.", has = listOf("85", "12[,. ]?000", "36[,. ]?000")),
        Case("number", "I finished the report. It has twenty three pages. Please read it before the weekend.", has = listOf("23", "weekend")),

        Case("time", "We meet at half past four by the entrance.", has = listOf("16:30")),
        Case("time", "Toget går klokken kvart over syv. Vær der i god tid.", has = listOf("0?7:15|19:15")),
        Case("time", "Call me at a quarter to three. I am free until then.", has = listOf("14:45")),

        Case("list", "Here is what we need before the trip. First, book the ferry. Second, renew the insurance. Third, ask the neighbour about the cat. That is all for now.", has = listOf("ferry", "insurance", "cat", "all for now"), list = true),
        Case("list", "Shopping list. Number one, oat milk. Number two, coffee beans. Number three, dish soap.", has = listOf("oat milk", "coffee beans", "dish soap"), list = true),
        Case("list", "There are three things to fix. One, the login page crashes. Two, the search is slow. Three, the logo is blurry.", has = listOf("login", "search", "logo"), list = true),
        Case("list", "The first time I saw it I was impressed. Second thoughts came later. Still, we bought it.", same = true),

        Case("name", "I restarted proxmok this morning. The backup runs again.", has = listOf("Proxmox", "backup")),
        Case("name", "The phone syncs over kal dav. It works on tail scale too.", has = listOf("CalDAV", "Tailscale")),

        Case("mixed", "Jeg har kigget på serveren i morges. Backup jobbet fejlede igen. Den siger disk full. Jeg rydder op i de gamle snapshots i aften. Så kører vi det igen i morgen.", has = listOf("serveren", "snapshots", "morgen")),
        Case(
            "mixed",
            "Quick status from my side. The new design is um ready for review. We fixed twelve bugs this week. " +
                "The release was planned for Monday. No wait, it is Tuesday. Please test it on your own phone.",
            has = listOf("review", "12", "Tuesday", "phone"), hasNot = listOf("um", "Monday", "no wait"),
        ),
    )

    private class Result(val case: Case, val parts: List<String>, val whole: Bench.Run, val runs: List<Bench.Run>)

    /** A sentence that takes something back belongs with the one before it. */
    private val takesBack = Regex(
        "(?i)^(no\\b|nej\\b|actually\\b|i mean\\b|sorry\\b|scratch that\\b|or rather\\b|make that\\b|eller\\b|hmm\\b|undskyld\\b)",
    )

    private fun chunks(text: String): List<String> {
        val out = ArrayList<String>()
        for (s in text.split(Regex("(?<=[.!?…])\\s+"))) {
            if (out.isNotEmpty() && takesBack.containsMatchIn(s)) out[out.lastIndex] = out.last() + " " + s else out.add(s)
        }
        return out
    }

    private fun words(s: String) = s.split(Regex("\\s+")).size

    private fun join(runs: List<Bench.Run>) = runs.joinToString(" ") { it.text.trim() }

    /**
     * The wait after stop when each part is sent as soon as the sentence after it has been said (that one might take
     * it back) and the pause after that has been noticed. The user taps stop [gap] after the last word.
     */
    private fun partedWait(r: Result, gap: Double): Double {
        var spoken = 0.0
        val ends = r.parts.map { spoken += words(it) / WORDS_PER_SECOND * 1000; spoken }
        val stop = spoken + gap
        var wait = r.runs.last().ms.toDouble()
        for (i in 0 until r.parts.size - 1) wait = maxOf(wait, ends[i + 1] + PAUSE + r.runs[i].ms - stop)
        return wait
    }

    /** Whether Jev, asked about the whole text, saw something that single sentences cannot get right. */
    private fun needsWhole(r: Result): Boolean {
        fun flagged(p: Map<String, Double>, name: String) = (p[name] ?: 0.0) >= JevConfig.THRESHOLD
        if (r.parts.size == 1) return false
        if (flagged(r.whole.probs, "list")) return true
        // Something is taken back, but in no single part: it reaches across a boundary.
        return flagged(r.whole.probs, "restated") && r.runs.none { flagged(it.probs, "restated") }
    }

    @Test
    fun whileTalking() {
        if (Bench.key.isEmpty()) return
        val results = runBlocking(Dispatchers.Default) {
            Bench.clean("Warm up the connections.")
            val limit = Semaphore(3)
            (0 until ROUNDS).flatMap { round -> cases.map { round to it } }.map { (_, case) ->
                async {
                    limit.withPermit {
                        val parts = chunks(case.text)
                        val whole = Bench.clean(case.text, vocabulary)
                        Result(case, parts, whole, parts.map { Bench.clean(it, vocabulary) })
                    }
                }
            }.awaitAll()
        }
        report(results)
    }

    /**
     * The built "clean while you talk" against the real models: the early pass starts when the app would start it
     * after the last word, the stop comes [gap] after that word, and the wait from the stop to the text is timed.
     */
    @Test
    fun earlyRequests() {
        if (Bench.key.isEmpty()) return
        class Timed(val case: Case, val gap: Long, val today: Bench.Run, val early: Bench.Run, val stats: RequestMemo.Stats)
        val gaps = listOf(1000L, 1500L, 2500L)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val timed = runBlocking(Dispatchers.Default) {
            Bench.clean("Warm up the connections.")
            val limit = Semaphore(5)
            (0 until EARLY_ROUNDS).flatMap { cases.flatMap { c -> gaps.map { c to it } } }.map { (case, gap) ->
                async {
                    limit.withPermit {
                        val memo = RequestMemo(scope)
                        val pass = launch(RequestMemo.Ahead) { Bench.clean(case.text, vocabulary, memo = memo) }
                        delay(gap - EARLY_START)
                        pass.cancel() // the stop
                        val early = Bench.clean(case.text, vocabulary, memo = memo)
                        pass.join()
                        val stats = memo.clear()
                        Timed(case, gap, Bench.clean(case.text, vocabulary), early, stats)
                    }
                }
            }.awaitAll()
        }
        println("BENCH| dictations=${cases.size} rounds=$EARLY_ROUNDS jevCost=$%.4f".format(Bench.jevCost.sum()))
        println("BENCH| early pass starts ${EARLY_START} ms after the last word (pause noticed + the app's delay)")
        println("BENCH| %-30s %4s %-22s %-22s %-13s %-13s %s".format("", "n", "wait today mean/median", "wait early mean/median", "right today", "right early", "sent/used"))
        for ((label, keep) in listOf<Pair<String, (Timed) -> Boolean>>("all" to { true }, "model needed" to { it.today.llm })) {
            for (gap in gaps) {
                val set = timed.filter { it.gap == gap && keep(it) && !it.today.failed && !it.early.failed }
                fun ms(f: (Timed) -> Long) = set.map(f).sorted().let { "%5.0f / %-5d".format(it.average(), it[it.size / 2]) }
                println(
                    "BENCH| %-30s %4d %-22s %-22s %-13s %-13s %d/%d".format(
                        "$label, stop after $gap ms", set.size, ms { it.today.ms }, ms { it.early.ms },
                        "${set.count { it.case.passes(it.today.text) }}/${set.size}",
                        "${set.count { it.case.passes(it.early.text) }}/${set.size}",
                        set.sumOf { it.stats.sent }, set.sumOf { it.stats.used },
                    ),
                )
            }
        }
        println("BENCH| runs with errors, of ${timed.size}: today ${timed.count { it.today.failed }}, early ${timed.count { it.early.failed }}")
    }

    /** What sending at every pause costs, if each sentence ends in one, next to cleaning once. */
    @Test
    fun costOfEveryPause() {
        if (Bench.key.isEmpty()) return
        fun measure(texts: List<String>): Pair<List<Bench.Run>, Double> {
            val before = Bench.jevCost.sum()
            val runs = runBlocking(Dispatchers.Default) {
                val limit = Semaphore(4)
                texts.map { async { limit.withPermit { Bench.clean(it, vocabulary) } } }.awaitAll()
            }
            return runs to Bench.jevCost.sum() - before
        }
        // Not [chunks]: a pause can come before a sentence that takes something back.
        val sentences = cases.map { it.text.split(Regex("(?<=[.!?…])\\s+")) }
        for ((label, keep) in listOf<Pair<String, (List<String>) -> Boolean>>("all" to { true }, "3+ sentences" to { it.size >= 3 })) {
            val set = sentences.filter(keep)
            val (once, onceCost) = measure(set.map { it.joinToString(" ") })
            val (each, eachCost) = measure(set.flatMap { s -> (1..s.size).map { s.take(it).joinToString(" ") } })
            println(
                "BENCH| %-13s dictations=%d pauses=%d | model calls once=%d every pause=%d | Jev cost once=$%.5f every pause=$%.5f".format(
                    label, set.size, each.size, once.count { it.llm }, each.count { it.llm }, onceCost, eachCost,
                ),
            )
        }
    }

    private fun report(results: List<Result>) {
        val failed = results.count { r -> r.whole.failed || r.runs.any { it.failed } }
        println("BENCH| dictations=${cases.size} rounds=$ROUNDS runs=${results.size} withErrors=$failed jevCost=$%.4f".format(Bench.jevCost.sum()))

        println("BENCH| --- correct results (passed/total) by group: whole | sentences | sentences with fallback")
        for ((group, rs) in results.groupBy { it.case.group } + ("ALL" to results)) {
            val w = rs.count { it.case.passes(it.whole.text) }
            val p = rs.count { it.case.passes(join(it.runs)) }
            val g = rs.count { it.case.passes(if (needsWhole(it)) it.whole.text else join(it.runs)) }
            println("BENCH| %-7s %3d/%-3d | %3d/%-3d | %3d/%-3d".format(group, w, rs.size, p, rs.size, g, rs.size))
        }

        fun stats(name: String, ms: List<Double>) {
            val s = ms.sorted()
            if (s.isEmpty()) return
            println(
                "BENCH| %-44s n=%-3d mean=%5.0f median=%5.0f p90=%5.0f".format(
                    name, s.size, s.average(), s[s.size / 2], s[(s.size * 9) / 10],
                ),
            )
        }
        val llm = results.filter { it.whole.llm }
        val long = llm.filter { it.parts.size >= 3 }
        for ((label, set) in listOf("all" to results, "model needed" to llm, "model needed, 3+ sentences" to long)) {
            println("BENCH| --- wait after stop in ms, $label")
            stats("whole (today)", set.map { it.whole.ms.toDouble() })
            for (gap in listOf(500.0, 1000.0, 1500.0)) {
                println("BENCH|   user taps stop ${gap.toInt()} ms after the last word:")
                stats("  whole text cleaned at the last pause", set.map { maxOf(0.0, it.whole.ms - (gap - PAUSE)) })
                stats("  sentences", set.map { partedWait(it, gap) })
                stats(
                    "  sentences with fallback",
                    set.map { if (needsWhole(it)) it.whole.ms.toDouble() else partedWait(it, gap) },
                )
            }
        }
        println("BENCH| fallback used in ${results.count { needsWhole(it) }}/${results.size} runs")
        println(
            "BENCH| model calls: whole=${results.count { it.whole.llm }} sentences=${results.sumOf { r -> r.runs.count { it.llm } }}",
        )

        println("BENCH| --- answers thrown away by FixCheck")
        results.flatMap { r -> (listOf(r.whole to r.case.text) + r.runs.zip(r.parts)) }
            .filter { it.first.rejected != null }
            .groupBy { it.second }
            .forEach { (input, hits) ->
                println("BENCH| ${hits.size}x in : ${Bench.line(input)}")
                println("BENCH|    out: ${Bench.line(hits.first().first.rejected!!)}")
            }

        println("BENCH| --- wrong results (one example per dictation and design)")
        for ((case, rs) in results.groupBy { it.case }) {
            val designs = listOf<Pair<String, (Result) -> String>>(
                "whole" to { it.whole.text },
                "sentences" to { join(it.runs) },
                "fallback" to { if (needsWhole(it)) it.whole.text else join(it.runs) },
            )
            val bad = designs.mapNotNull { (name, out) ->
                val wrong = rs.filter { !case.passes(out(it)) }
                if (wrong.isEmpty()) null else "BENCH|   $name ${wrong.size}/${rs.size}: ${Bench.line(out(wrong.first()))}"
            }
            if (bad.isNotEmpty()) {
                println("BENCH| [${case.group}] ${case.text}")
                bad.forEach { println(it) }
            }
        }
    }

    private companion object {
        const val ROUNDS = 5
        const val WORDS_PER_SECOND = 2.5
        const val PAUSE = 450.0
        const val EARLY_ROUNDS = 4
        /** The model's 450 ms of silence plus DictateController's 250 ms before it sends. */
        const val EARLY_START = 700L
    }
}
