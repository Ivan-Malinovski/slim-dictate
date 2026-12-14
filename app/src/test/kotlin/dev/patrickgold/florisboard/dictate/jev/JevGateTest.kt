package dev.patrickgold.florisboard.dictate.jev

import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The order of the gate's requests, with a stand-in for Jev. Made-up sentences. */
class JevGateTest {
    private class Call(val kind: String, val state: Map<String, Any>)

    /** [answer] gets the kind of request, its transcript and the question name. */
    private class Fake(private val answer: (String, String, String) -> Double) : JevDecider {
        val calls = ArrayList<Call>()

        override suspend fun decide(state: Map<String, Any>, questions: Map<String, JevQuestion>, timeoutMs: Long): JevAnswers {
            val kind = kindOf(questions.keys)
            val text = state.getValue("transcript") as String
            synchronized(calls) { calls.add(Call(kind, state)) }
            return JevAnswers(questions.keys.associateWith { answer(kind, text, it) }, null)
        }

        val kinds get() = calls.map { it.kind }
    }

    private fun gate(client: JevDecider, vocabulary: List<String> = emptyList()) =
        JevGate(client, hybrid = true, termRepair = true, times = true, vocabulary = vocabulary)

    private fun run(client: JevDecider, text: String, vocabulary: List<String> = emptyList()) =
        runBlocking { gate(client, vocabulary).run(text) }

    @Test fun aCleanSentenceTakesOneRequest() {
        val jev = Fake { _, _, q -> if (q == "new_sentence") 0.9 else 0.0 }
        val out = run(jev, "we leave on Friday")
        assertEquals("We leave on Friday", out.text)
        assertFalse(out.needsLlm)
        assertEquals(listOf("flags"), jev.kinds)
    }

    @Test fun theFirstRequestsRunAtTheSameTime() = runBlocking {
        // Each request waits until all three have started: this only finishes if none waits for another.
        val started = java.util.concurrent.atomic.AtomicInteger()
        val all = CompletableDeferred<Unit>()
        val jev = JevDecider { _, questions, _ ->
            if (started.incrementAndGet() == 3) all.complete(Unit)
            all.await()
            JevAnswers(questions.keys.associateWith { 0.0 }, null)
        }
        val out = withTimeout(2000) { gate(jev, listOf("Proxmox")).run("um the proxmok node") }
        assertEquals(3, started.get())
        assertFalse("gate_error" in out.log)
    }

    @Test fun aNameAndATimeAreBothWrittenIn() {
        val jev = Fake { kind, _, q -> if (kind == "terms" || q.endsWith("_pm")) 0.95 else 0.0 }
        val out = run(jev, "restart proxmok at half past four please", listOf("Proxmox"))
        assertEquals("restart Proxmox at 16:30 please", out.text)
        assertEquals(setOf("terms", "flags"), jev.kinds.toSet())
    }

    @Test fun aFixedNameAsksTheFlagsAgain() {
        val jev = Fake { kind, text, q ->
            when {
                kind == "terms" -> 0.95
                q == "misheard" -> if ("proxmok" in text) 0.9 else 0.0
                else -> 0.0
            }
        }
        val out = run(jev, "restart proxmok today", listOf("Proxmox"))
        assertEquals("restart Proxmox today", out.text)
        assertFalse(out.needsLlm)
        assertEquals(2, jev.kinds.count { it == "flags" })
    }

    @Test fun anUnchangedTextIsNotAskedAgain() {
        val jev = Fake { _, _, q -> if (q == "misheard") 0.9 else 0.0 }
        assertTrue(run(jev, "restart the node today").needsLlm)
        assertEquals(listOf("flags"), jev.kinds)
    }

    @Test fun visibleFillersAreRemovedWithoutAThirdRound() {
        val jev = Fake { kind, _, q ->
            if (kind == "delete") (if (q == "w1") 0.9 else 0.0) else if (q == "disfluent") 0.9 else 0.0
        }
        val out = run(jev, "um we leave on Friday")
        assertEquals("we leave on Friday", out.text)
        assertFalse(out.needsLlm)
        assertEquals(1, jev.kinds.count { it == "delete" })
        assertEquals(1, jev.kinds.count { it == "flags" })
    }

    @Test fun hiddenFillersAreStillAskedAfterTheFlag() {
        val jev = Fake { kind, _, q ->
            if (kind == "delete") (if (q == "w1") 0.9 else 0.0) else if (q == "disfluent") 0.9 else 0.0
        }
        val out = run(jev, "so we leave on Friday")
        assertEquals("we leave on Friday", out.text)
        assertEquals(listOf("flags", "delete"), jev.kinds)
    }

    @Test fun deletionIsAskedAgainWhenANameChangedTheText() {
        val jev = Fake { kind, _, q ->
            when (kind) {
                "terms" -> 0.95
                "delete" -> if (q == "w1") 0.9 else 0.0
                else -> if (q == "disfluent") 0.9 else 0.0
            }
        }
        val out = run(jev, "um restart proxmok today", listOf("Proxmox"))
        assertEquals("restart Proxmox today", out.text)
        val deletions = jev.calls.filter { it.kind == "delete" }.map { it.state.getValue("transcript") as String }
        assertTrue(deletions.last().contains("Proxmox"))
    }

    @Test fun anUnneededDeletionRequestIsNotWaitedFor() = runBlocking {
        val jev = JevDecider { _, questions, _ ->
            if (kindOf(questions.keys) == "delete") delay(60_000)
            JevAnswers(questions.keys.associateWith { 0.0 }, null)
        }
        val out = withTimeout(2000) { gate(jev).run("um we leave on Friday") }
        assertFalse("gate_error" in out.log)
    }

    @Test fun aRestatementGoesToTheModelAsSpoken() {
        val jev = Fake { _, _, q -> if (q == "disfluent" || q == "restated") 0.9 else 0.0 }
        val out = run(jev, "um ask Anna no wait Maria")
        assertEquals("um ask Anna no wait Maria", out.text)
        assertTrue(out.needsLlm)
    }

    @Test fun aFailedFlagRequestKeepsTheFixedName() {
        val jev = JevDecider { _, questions, _ ->
            if (kindOf(questions.keys) == "flags") throw IOException("offline")
            JevAnswers(questions.keys.associateWith { 0.95 }, null)
        }
        val out = run(jev, "restart proxmok today", listOf("Proxmox"))
        assertEquals("restart Proxmox today", out.text)
        assertTrue(out.needsLlm)
    }

    @Test fun aFailedNameRequestDoesNotStopTheRest() {
        val jev = JevDecider { _, questions, _ ->
            if (kindOf(questions.keys) == "terms") throw IOException("offline")
            JevAnswers(questions.keys.associateWith { 0.0 }, null)
        }
        val out = run(jev, "restart proxmok today", listOf("Proxmox"))
        assertEquals("restart proxmok today", out.text)
        assertFalse(out.needsLlm)
    }

    // --- command words

    private fun rules(text: String) = LocalTextRules.apply(text, true, setOf("cancel"), true, "submit")

    @Test fun aCommandOnItsOwnIsNotInASentence() {
        for (t in listOf("Cancel.", "submit", "Never mind. Cancel.", "Is that right? Submit.", "Done!\nsubmit")) {
            assertNull(rules(t).inSentence, t)
        }
    }

    @Test fun aCommandAfterOtherWordsIsInTheSentence() {
        assertEquals("cancel", rules("Tell them I had to cancel.").inSentence)
        assertEquals("Cancel", rules("okay, Cancel").inSentence)
        assertEquals("submit", rules("Remember to press submit").inSentence)
    }

    private fun confirm(text: String, p: Double?) = runBlocking {
        val jev = JevDecider { _, _, _ -> if (p == null) throw IOException("offline") else JevAnswers(mapOf("command" to p), null) }
        CommandCheck.confirm(jev, text, rules(text)).result
    }

    @Test fun aRejectedCommandStaysInTheText() {
        val cancel = confirm("Tell them I had to cancel.", 0.1)
        assertFalse(cancel.cancelled)
        assertEquals("Tell them I had to cancel.", cancel.text)
        val submit = confirm("Remember to press submit", 0.1)
        assertFalse(submit.submit)
        assertEquals("Remember to press submit", submit.text)
    }

    @Test fun aConfirmedOrUnansweredCommandIsObeyed() {
        assertTrue(confirm("scrap that cancel", 0.9).cancelled)
        assertTrue(confirm("scrap that cancel", null).cancelled)
        val submit = confirm("see you there submit", 0.9)
        assertTrue(submit.submit)
        assertEquals("see you there", submit.text)
    }

    @Test fun aStandaloneCommandIsNotAskedAbout() = runBlocking {
        val jev = JevDecider { _, _, _ -> error("must not be asked") }
        assertTrue(CommandCheck.confirm(jev, "Never mind. Cancel.", rules("Never mind. Cancel.")).result.cancelled)
    }

    private companion object {
        fun kindOf(names: Set<String>) = when {
            names.first().startsWith("t0") -> "terms"
            names.first().startsWith("w") -> "delete"
            else -> "flags"
        }
    }
}
