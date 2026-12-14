package dev.patrickgold.florisboard.dictate.jev

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CorrectionTest {
    private fun watch(dictated: String, vararg texts: String): CorrectionWatch {
        val w = CorrectionWatch(dictated)
        texts.forEach { w.onText("app", it) }
        return w
    }

    private fun CorrectionWatch.pairs() = swaps.map { it.heard to it.meant }

    @Test
    fun `a fixed word is seen`() {
        val w = watch("I restarted Proxmok today.", "I restarted Proxmok today.", "I restarted Proxmox today.")
        assertEquals(listOf("Proxmok" to "Proxmox"), w.pairs())
        assertEquals("I restarted Proxmok today.", w.swaps.single().before)
        assertEquals("I restarted Proxmox today.", w.swaps.single().after)
    }

    @Test
    fun `only the sentence with the fix is kept`() {
        val said = "Morning all. The kal dav server is down. Back soon."
        val w = watch(said, said, said.replace("kal dav", "CalDAV"))
        assertEquals(listOf("kal dav" to "CalDAV"), w.pairs())
        assertEquals("The kal dav server is down.", w.swaps.single().before)
        assertEquals("The CalDAV server is down.", w.swaps.single().after)
    }

    @Test
    fun `typing the fix letter by letter ends with the whole word`() {
        val w = watch(
            "Ask Shivon about it", "Ask Shivon about it", "Ask  about it", "Ask S about it", "Ask Sio about it",
            "Ask Siobhan about it",
        )
        assertEquals(listOf("Shivon" to "Siobhan"), w.pairs())
    }

    @Test
    fun `text around the dictation does not matter`() {
        val w = watch(
            "check onrate", "Hi there. check onrate Thanks", "Hi there. check Unraid Thanks",
        )
        assertEquals(listOf("onrate" to "Unraid"), w.pairs())
    }

    @Test
    fun `the first and last word can be fixed`() {
        assertEquals(listOf("Onrate" to "Unraid"), watch("Onrate is up", "Onrate is up", "Unraid is up").pairs())
        assertEquals(listOf("onrate" to "Unraid"), watch("restart onrate", "restart onrate", "restart Unraid please").pairs())
    }

    @Test
    fun `a one word dictation retyped is seen`() {
        val w = watch("Proxmok", "Proxmok", "P", "Prox", "Proxmox")
        assertEquals(listOf("Proxmok" to "Proxmox"), w.pairs())
    }

    @Test
    fun `capitals inside a name count and other capitals do not`() {
        assertEquals(listOf("caldav" to "CalDAV"), watch("the caldav one", "the caldav one", "the CalDAV one").pairs())
        assertEquals(emptyList(), watch("ok see you", "ok see you", "OK See you").pairs())
    }

    @Test
    fun `a sent message keeps what was learned and ends the watch`() {
        val w = watch("restart onrate now", "restart onrate now", "restart Unraid now")
        assertFalse(w.onText("app", ""))
        assertEquals(listOf("onrate" to "Unraid"), w.pairs())
    }

    @Test
    fun `a hint or another message afterwards changes nothing`() {
        val w = watch("restart onrate now", "restart onrate now", "restart Unraid now", "Message", "see you at lunch")
        assertEquals(listOf("onrate" to "Unraid"), w.pairs())
    }

    @Test
    fun `another field is ignored`() {
        val w = watch("restart onrate now", "restart onrate now")
        w.onText("other", "restart Unraid now")
        assertEquals(emptyList(), w.pairs())
    }

    @Test
    fun `erasing is not a correction`() {
        val said = "we meet at the harbour"
        assertEquals(emptyList(), watch(said, said, "we meet at the harbou", "we meet at the harb").pairs())
    }

    @Test
    fun `rewrites additions and numbers are not corrections`() {
        val said = "we meet at the station on Tuesday"
        assertEquals(emptyList(), watch(said, said, "let us just talk on the phone instead").pairs())
        assertEquals(emptyList(), watch(said, said, "we meet at the big station on Tuesday").pairs())
        assertEquals(emptyList(), watch(said, said, "we meet at the airport on Tuesday").pairs())
        assertEquals(emptyList(), watch("room 12 please", "room 12 please", "room 21 please").pairs())
    }

    @Test
    fun `a fix taken back is forgotten`() {
        val said = "restart onrate now"
        assertEquals(emptyList(), watch(said, said, "restart Unraid now", said).pairs())
    }

    @Test
    fun `without the field around it only a fix between two words counts`() {
        // The text never arrived verbatim: the user had already changed it.
        assertEquals(listOf("onrate" to "Unraid"), watch("please restart onrate now", "Hi, please restart Unraid now").pairs())
        assertEquals(emptyList(), watch("please restart onrate", "Hi, please restart Unraid").pairs())
    }

    private fun swap(heard: String, meant: String) = CorrectionWatch.Swap(heard, meant, "x $heard", "x $meant")

    @Test
    fun `a fix is used from the second time`() {
        var fixes = CorrectionLearning.add(emptyList(), listOf(swap("onrate", "Unraid")))
        assertEquals(emptyList(), CorrectionLearning.find("restart onrate", fixes))
        fixes = CorrectionLearning.add(CorrectionLearning.parse(CorrectionLearning.serialize(fixes)), listOf(swap("Onrate", "Unraid")))
        val found = CorrectionLearning.find("Onrate and onrate, not onrates or Unraid", fixes)
        assertEquals(listOf("Onrate", "onrate"), found.map { it.heard })
        assertTrue(found.all { it.term == "Unraid" && it.learned })
    }

    @Test
    fun `changing a fix back removes it and another replacement starts again`() {
        val twice = CorrectionLearning.add(emptyList(), listOf(swap("onrate", "Unraid"), swap("onrate", "Unraid")))
        assertEquals(emptyList(), CorrectionLearning.add(twice, listOf(swap("Unraid", "onrate"))))
        assertEquals(
            listOf(CorrectionLearning.Fix("onrate", "on rate", 1)),
            CorrectionLearning.add(twice, listOf(swap("onrate", "on rate"))),
        )
    }

    @Test
    fun `new capitals are not taken for a fix changed back`() {
        val fixes = CorrectionLearning.add(emptyList(), listOf(swap("caldav", "CalDAV"), swap("caldav", "CalDAV")))
        assertEquals(listOf(CorrectionLearning.Fix("caldav", "CalDAV", 3)), CorrectionLearning.add(fixes, listOf(swap("caldav", "CalDAV"))))
    }

    @Test
    fun `only what Jev takes for a mishearing is kept`() = runBlocking {
        val swaps = listOf(swap("onrate", "Unraid"), swap("Tuesday", "Thursday"))
        val jev = JevDecider { _, qs, _ -> JevAnswers(qs.keys.associateWith { if (it == "c0") 0.95 else 0.1 }, null) }
        assertEquals(listOf(swaps[0]), CorrectionLearning.judge(jev, swaps))
        assertEquals(emptyList(), CorrectionLearning.judge({ _, _, _ -> throw java.io.IOException() }, swaps))
    }

    @Test
    fun `the gate asks Jev before applying a learned fix`() = runBlocking {
        val fixes = listOf(CorrectionLearning.Fix("onrate", "Unraid", 2))
        for ((p, expected) in listOf(0.95 to "Restart Unraid now.", 0.2 to "Restart onrate now.")) {
            val jev = JevDecider { _, qs, _ -> JevAnswers(qs.keys.associateWith { if (it == "t0") p else 0.0 }, null) }
            val out = JevGate(
                jev, hybrid = false, termRepair = false, times = false, vocabulary = emptyList(), corrections = fixes,
            ).run("Restart onrate now.")
            assertEquals(expected, out.text)
        }
    }
}
