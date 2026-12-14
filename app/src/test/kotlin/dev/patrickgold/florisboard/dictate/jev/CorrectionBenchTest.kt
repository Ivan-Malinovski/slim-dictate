package dev.patrickgold.florisboard.dictate.jev

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlin.test.Test

/**
 * Does learning from corrections work with the real models, on made-up sentences? First: which hand edits are taken
 * for fixed mishearings. Second: is a learned fix applied where it belongs and nowhere else, compared with no
 * learning and with the word added to the dictionary by hand. Runs only when JEV_KEY is set in the environment.
 */
class CorrectionBenchTest {
    /** [before] was dictated and edited into [after]; [misheard] says what a person would call the edit. */
    private class Edit(val before: String, val after: String, val misheard: Boolean)

    private fun fix(before: String, heard: String, meant: String) = Edit(before, before.replace(heard, meant), true)
    private fun change(before: String, old: String, new: String) = Edit(before, before.replace(old, new), false)

    private val edits = listOf(
        fix("I restarted Proxmok this morning.", "Proxmok", "Proxmox"),
        fix("The phone syncs over kal dav now.", "kal dav", "CalDAV"),
        fix("Can you check onrate before you leave?", "onrate", "Unraid"),
        fix("It runs on tail scale only.", "tail scale", "Tailscale"),
        fix("Ask Shivon about the contract.", "Shivon", "Siobhan"),
        fix("The film is on jelly fin already.", "jelly fin", "Jellyfin"),
        fix("I asked Cloud to write the script.", "Cloud", "Claude"),
        fix("Push it to get hub tonight.", "get hub", "GitHub"),
        fix("The sequel query is far too slow.", "sequel", "SQL"),
        fix("We met Kasper at the harbour.", "Kasper", "Casper"),
        fix("Put the photos in a mitch folder.", "a mitch", "Immich"),
        fix("The caddy file is on the reverse proxy and Baikal runs on janky boy.", "janky boy", "jankyboi"),
        fix("Please meat me outside the station.", "meat", "meet"),
        fix("The whether looks awful for Saturday.", "whether", "weather"),
        fix("Their going to be late again.", "Their", "They're"),
        fix("We need to by more coffee.", "by", "buy"),
        fix("Jeg har taget et snap shot af serveren.", "snap shot", "snapshot"),
        fix("Vi skal have bakke op af billederne.", "bakke op", "backup"),
        fix("Send det til Aske Lillegård i dag.", "Lillegård", "Lillegaard"),
        fix("Mødet med Mette Møller er flyttet.", "Møller", "Møhler"),
        fix("Den nye router fra Ubi quiti virker fint.", "Ubi quiti", "Ubiquiti"),
        fix("I use hyper land on the old laptop.", "hyper land", "Hyprland"),
        fix("The meeting with Jorn went well.", "Jorn", "Jørn"),
        fix("She works as a para legal in town.", "para legal", "paralegal"),
        fix("The kernel update broke in video again.", "in video", "Nvidia"),
        fix("Open the pull request on for jay ho.", "for jay ho", "Forgejo"),

        change("Let us meet on Tuesday morning.", "Tuesday", "Thursday"),
        change("I will call you tomorrow.", "call", "text"),
        change("The dinner was really good.", "good", "great"),
        change("Send it to Maria when you can.", "Maria", "Marianne"),
        change("We will arrive on Monday.", "Monday", "Sunday"),
        change("I looked at the report.", "looked", "look"),
        change("Can you join the meeting?", "meeting", "meetings"),
        change("I can make it on Friday.", "can", "can't"),
        change("He said his car was fine.", "his", "her"),
        change("That sounds nice to me.", "nice", "fine"),
        change("We should paint the kitchen white.", "white", "wine red"),
        change("Please send the invoice today.", "today", "tonight"),
        change("I am happy with the offer.", "happy", "unhappy"),
        change("The train leaves from the north gate.", "north", "south"),
        change("Ask John to bring the ladder.", "John", "Joan"),
        change("We will take the bus there.", "bus", "car"),
        change("It costs about a hundred kroner.", "hundred", "thousand"),
        change("I think we are done.", "think", "thought"),
        change("They are coming over for lunch.", "lunch", "brunch"),
        change("The shop is open until late.", "late", "later"),
        change("Jeg kommer på onsdag.", "onsdag", "torsdag"),
        change("Vi tager bilen derud.", "bilen", "bussen"),
        change("Det var en god film.", "god", "dårlig"),
        change("Husk at købe mælk.", "mælk", "smør"),
        change("Mødet er i lokale tre.", "lokale", "lokalet"),
        change("I love the new design.", "love", "like"),
        change("Move it to the left side.", "left", "right"),
        change("The kids are at school.", "kids", "kid"),
    )

    /** A learned fix, sentences where it must be applied and sentences where the words must stay. */
    private class Learned(val heard: String, val meant: String, val apply: List<String>, val keep: List<String>)

    private val learned = listOf(
        Learned(
            "onrate", "Unraid",
            listOf("Can you restart onrate tonight?", "The onrate array is almost full.", "I put the files on onrate."),
            listOf("The onrate for new members is lower."),
        ),
        Learned(
            "cloud", "Claude",
            listOf("I asked cloud to fix the script.", "What did cloud say about the bug?", "Let cloud write the first draft."),
            listOf("The cloud backup failed again.", "There is not a cloud in the sky.", "We moved the photos to the cloud."),
        ),
        Learned(
            "Shivon", "Siobhan",
            listOf("Tell Shivon I am running late.", "Shivon sent the contract yesterday."),
            emptyList(),
        ),
        Learned(
            "sequel", "SQL",
            listOf("The sequel database needs an index.", "Can you write the sequel for that report?"),
            listOf("The sequel was better than the first film.", "They are filming a sequel next year."),
        ),
        Learned(
            "caddy", "Kaddi",
            listOf("I am having lunch with caddy on Friday.", "Ask caddy if she can make it."),
            listOf("Restart caddy on the proxy server.", "The golf caddy carried the clubs."),
        ),
        Learned(
            "a mitch", "Immich",
            listOf("The photos are uploaded to a mitch.", "Open a mitch and share the album."),
            listOf("I met a Mitch at the party."),
        ),
        Learned(
            "pie", "pi",
            listOf("Open a new pie session in the terminal.", "The pie agent finished the task."),
            listOf("I baked an apple pie yesterday.", "Save me a slice of pie."),
        ),
        Learned(
            "marker", "Marco",
            listOf("I will ask marker to drive us home.", "Did marker call you back?"),
            listOf("Can I borrow your red marker?", "Put a marker on the map."),
        ),
        Learned(
            "bakke op", "backup",
            listOf("Vi skal have taget bakke op af serveren.", "Min bakke op fejlede i nat."),
            listOf("Vi skal bakke op om forslaget."),
        ),
        Learned(
            "janky boy", "jankyboi",
            listOf("Copy the film to janky boy.", "Is janky boy still running the parity check?"),
            emptyList(),
        ),
    )

    private suspend fun <T, R> List<T>.parallel(block: suspend (T) -> R): List<R> {
        val limit = Semaphore(4)
        return kotlinx.coroutines.coroutineScope { map { async { limit.withPermit { block(it) } } }.awaitAll() }
    }

    @Test
    fun whichEditsAreMishearings() {
        if (Bench.key.isEmpty()) return
        class Seen(val edit: Edit, val swaps: List<CorrectionWatch.Swap>, val probs: List<Double>)
        val seen = runBlocking(Dispatchers.Default) {
            edits.parallel { e ->
                val watch = CorrectionWatch(e.before)
                watch.onText("app", e.before)
                watch.onText("app", e.after)
                val probs = if (watch.swaps.isEmpty()) {
                    emptyList()
                } else {
                    (0 until ROUNDS).map {
                        val jev = Bench.Recording()
                        CorrectionLearning.judge(jev, watch.swaps)
                        jev.first["c0"] ?: Double.NaN
                    }
                }
                Seen(e, watch.swaps, probs)
            }
        }
        println("BENCH| --- hand edits: local filter, then Jev's probability for each of $ROUNDS calls")
        for (s in seen) {
            println(
                "BENCH| %s %-60s %s".format(
                    if (s.edit.misheard) "MIS " else "CHG ", s.edit.after,
                    if (s.swaps.isEmpty()) "dropped by the local filter" else s.probs.joinToString(" ") { "%.2f".format(it) },
                ),
            )
        }
        for (truth in listOf(true, false)) {
            val set = seen.filter { it.edit.misheard == truth }
            val passed = set.filter { it.swaps.isNotEmpty() }
            println("BENCH| ${if (truth) "mishearings" else "changes of mind"}: ${set.size}, passed the local filter: ${passed.size}")
            for (t in listOf(0.5, 0.6, 0.7, 0.8, 0.9)) {
                val calls = passed.sumOf { s -> s.probs.count { it >= t } }
                println("BENCH|   learned at threshold $t: %.1f of ${set.size}".format(calls.toDouble() / ROUNDS))
            }
        }
    }

    @Test
    fun learnedFixesInContext() {
        if (Bench.key.isEmpty()) return
        class Try(val fix: Learned, val text: String, val apply: Boolean)
        class Outcome(val t: Try, val none: Bench.Run, val word: Bench.Run, val learned: Bench.Run)
        val tries = learned.flatMap { l -> l.apply.map { Try(l, it, true) } + l.keep.map { Try(l, it, false) } }
        val outcomes = runBlocking(Dispatchers.Default) {
            (0 until ROUNDS).flatMap { tries }.parallel { t ->
                Outcome(
                    t,
                    Bench.clean(t.text),
                    Bench.clean(t.text, vocabulary = listOf(t.fix.meant)),
                    Bench.clean(t.text, corrections = listOf(CorrectionLearning.Fix(t.fix.heard, t.fix.meant, CorrectionLearning.AFTER))),
                )
            }
        }
        // Right: the learned spelling appears where it should, and the words stay where they should. Case counts.
        fun right(t: Try, out: String) =
            if (t.apply) t.fix.meant in out else Bench.word(Regex.escape(t.fix.heard)).containsMatchIn(out)
        println("BENCH| --- learned fixes in context, $ROUNDS rounds: right results / total")
        println("BENCH| %-34s %-14s %-18s %-14s".format("", "no learning", "word added by hand", "learned fix"))
        for ((apply, label) in listOf(true to "must be replaced", false to "must be left alone")) {
            val set = outcomes.filter { it.t.apply == apply }
            println(
                "BENCH| %-34s %-14s %-18s %-14s".format(
                    label,
                    "${set.count { right(it.t, it.none.text) }}/${set.size}",
                    "${set.count { right(it.t, it.word.text) }}/${set.size}",
                    "${set.count { right(it.t, it.learned.text) }}/${set.size}",
                ),
            )
        }
        println("BENCH| --- per sentence: right results for no learning / word / learned, and Jev's probability with the learned fix")
        for ((text, os) in outcomes.groupBy { it.t.text }) {
            val t = os.first().t
            println(
                "BENCH| %s %d/%d/%d p=%.2f  %s -> %s".format(
                    if (t.apply) "REPL" else "KEEP",
                    os.count { right(t, it.none.text) }, os.count { right(t, it.word.text) }, os.count { right(t, it.learned.text) },
                    os.map { it.learned.probs["t0"] ?: Double.NaN }.average(), text,
                    Bench.line(os.first().learned.text),
                ),
            )
        }
        println("BENCH| jevCost=$%.4f".format(Bench.jevCost.sum()))
    }

    private companion object {
        const val ROUNDS = 5
    }
}
