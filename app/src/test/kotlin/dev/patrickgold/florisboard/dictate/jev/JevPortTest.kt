package dev.patrickgold.florisboard.dictate.jev

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Expected values come from the reference Python implementation, run on the same (made-up) sentences. */
class JevPortTest {
    private fun times(text: String) = ClockTimes.find(text).map { listOf(it.start, it.end, it.heard, it.hour, it.minute) }

    @Test fun numericTime() = assertEquals(listOf(listOf(14, 18, "4.30", 4, "30")), times("Let's meet at 4.30 tomorrow"))
    @Test fun danishHalf() = assertEquals(listOf(listOf(15, 23, "halv fem", 4, "30")), times("vi ses klokken halv fem"))
    @Test fun englishWords() = assertEquals(listOf(listOf(15, 26, "four thirty", 4, "30")), times("the call is at four thirty"))
    @Test fun quarterTo() = assertEquals(listOf(listOf(12, 27, "quarter to five", 4, "45")), times("we leave at quarter to five"))
    @Test fun kvartOver() = assertEquals(listOf(listOf(0, 15, "kvart over fire", 4, "15")), times("kvart over fire er fint"))
    @Test fun priceIsStillACandidate() = assertEquals(listOf(listOf(9, 13, "3.50", 3, "50")), times("it costs 3.50 dollars today"))
    @Test fun explicitPmIsExcluded() = assertEquals(emptyList(), times("see you at 4 pm"))
    @Test fun twoTimes() = assertEquals(
        listOf(listOf(8, 21, "half past six", 6, "30"), listOf(28, 33, "seven", 7, "00")),
        times("meet at half past six or at seven"),
    )
    @Test fun noClockCueNoCandidate() = assertEquals(emptyList(), times("I have two apples and to the shop"))
    @Test fun twelveIsNotAmbiguous() = assertEquals(emptyList(), times("klokken tolv og fem minutter"))

    private val terms = listOf("Proxmox", "CalDAV", "Calino", "Tailscale", "Home Assistant")
    private fun found(text: String) = TermRepair.find(text, terms).map { listOf(it.start, it.end, it.heard, it.term) }

    @Test fun repairsThreeNames() = assertEquals(
        listOf(listOf(21, 28, "cal dav", "CalDAV"), listOf(33, 43, "tail scale", "Tailscale"), listOf(4, 11, "proxmok", "Proxmox")),
        found("the proxmok node and cal dav and tail scale"),
    )
    @Test fun repairsMultiWordTerm() = assertEquals(
        listOf(listOf(5, 19, "home assistent", "Home Assistant"), listOf(27, 33, "kalino", "Calino")),
        found("open home assistent on the kalino box"),
    )
    @Test fun nothingToRepair() = assertEquals(emptyList(), found("nothing relevant here at all"))
    @Test fun inflectionIsLeftAlone() = assertEquals(emptyList(), found("Proxmox is fine but proxmoxes are not"))
    @Test fun similarityMatchesDifflib() {
        assertEquals(0.8571, Math.round(TermRepair.ratio("proxmok", "proxmox") * 10000) / 10000.0)
        assertEquals(0.8333, Math.round(TermRepair.ratio("kalino", "calino") * 10000) / 10000.0)
    }

    @Test fun cancelWord() {
        val w = setOf("cancel")
        assertTrue(LocalTextRules.endsWithCancel("send it. Cancel.", w))
        assertTrue(LocalTextRules.endsWithCancel("okay, cancel!", w))
        assertFalse(LocalTextRules.endsWithCancel("cancel that order please", w))
    }

    @Test fun submitWord() {
        val r = LocalTextRules.apply("Send the report, submit.", true, setOf("cancel"), true, "submit")
        assertTrue(r.submit); assertFalse(r.cancelled); assertEquals("Send the report", r.text)
        val c = LocalTextRules.apply("Never mind, cancel", true, setOf("cancel"), true, "submit")
        assertTrue(c.cancelled); assertEquals("", c.text)
        val n = LocalTextRules.apply("Please resubmit the form", true, setOf("cancel"), true, "submit")
        assertFalse(n.submit); assertEquals("Please resubmit the form", n.text)
    }
}

class JevLearningTest {
    @Test fun learnsOnTheThirdConfirmedCorrection() {
        var counts = LinkedHashMap<String, Int>()
        val known = listOf("Proxmox")
        var learned: List<String>
        for (n in 1..2) {
            val r = JevLearning.update(counts, listOf("Audiobookshelf"), known); counts = r.first; learned = r.second
            assertEquals(emptyList(), learned)
        }
        val third = JevLearning.update(counts, listOf("audiobookshelf"), known)
        assertEquals(listOf("audiobookshelf"), third.second)
        assertTrue(third.first.isEmpty())
    }

    @Test fun knownWordsAreNeverTallied() {
        val r = JevLearning.update(emptyMap(), listOf("proxmox"), listOf("Proxmox"))
        assertTrue(r.first.isEmpty()); assertTrue(r.second.isEmpty())
    }

    @Test fun tallyRoundTrips() {
        val tally = linkedMapOf("Unraid" to 2, "Home Assistant" to 1)
        assertEquals(tally, JevLearning.parse(JevLearning.serialize(tally)))
    }
}

class ScreenVocabularyTest {
    @Test fun keepsWordsNamesAndIdentifiers() {
        val screen = listOf(
            "Please send the report to Jellyfin before Friday",
            "please check docker-compose and the Kubernetes cluster at example.com",
            "Messages Settings Back",
        )
        val v = ScreenVocabulary.extract(screen)
        assertTrue("Jellyfin" in v); assertTrue("Kubernetes" in v)
        assertTrue("docker-compose" in v); assertTrue("example.com" in v)
        assertFalse("Please" in v)      // also appears as "please": an ordinary word
        assertTrue("send" in v)        // plain lowercase word
        assertFalse("4.30" in v)
    }

    @Test fun excludesCustomWords() {
        assertEquals(listOf("Jellyfin", "wrote", "about"), ScreenVocabulary.extract(listOf("Jellyfin wrote about Proxmox"), exclude = listOf("proxmox")))
    }

    @Test fun ordinaryMatchesAreStricter() {
        fun matches(heard: String, term: String) = TermRepair.find(heard, emptyList(), listOf(term))
        assertEquals("deployment", matches("check the deploymant", "deployment").single().term)
        assertTrue(matches("baskit", "basket").single().soundsAlike)
        assertTrue(matches("Basket", "basket").isEmpty())
        assertTrue(matches("baskets", "basket").isEmpty())
        assertTrue(matches("butter", "better").single().soundsAlike)
        assertTrue(matches("butter", "bitterly").isEmpty())
        assertTrue(matches("jella feen", "jellyfin").isEmpty())
        assertTrue(matches("deploy ment", "deployment").isEmpty())
    }

    @Test fun separateLimitsAndCustomPriority() {
        val screen = ScreenVocabulary.extract(listOf("report report review Jellyfin"), max = 1)
        assertEquals(listOf("Jellyfin", "report"), screen)
        assertEquals("Report", TermRepair.find("report", listOf("Report"), screen).single().term)
    }

    @Test fun soundAlikesRequireContextualApproval() = kotlinx.coroutines.runBlocking {
        val toast = "Please spread some butter on my toast."
        val feeling = "I feel much butter today."
        val client = JevDecider { state, questions, _ ->
            val probability = when (state["transcript"]) {
                toast -> 0.07
                feeling -> 0.95
                else -> 0.0
            }
            JevAnswers(questions.keys.associateWith { if (it == "t0") probability else 0.0 }, null)
        }
        val gate = JevGate(client, false, true, false, emptyList(), listOf("better"))
        assertEquals(toast, gate.run(toast).text)
        assertEquals("I feel much better today.", gate.run(feeling).text)
    }

    @Test fun ordinaryMatchesStayOutOfLearning() = kotlinx.coroutines.runBlocking {
        var checked = false
        val client = JevDecider { state, questions, _ ->
            if ("t0" in questions) {
                checked = true
                assertFalse(state.toString().contains("unrelated"))
                assertTrue(questions.getValue("t0").instructions.contains("on screen"))
            }
            JevAnswers(questions.keys.associateWith { if (it == "t0") 1.0 else 0.0 }, null)
        }
        val result = JevGate(client, false, true, false, emptyList(), listOf("deployment", "unrelated"))
            .run("check the deploymant")
        assertTrue(checked)
        assertEquals("check the deployment", result.text)
        assertTrue(result.fromScreen.isEmpty())
    }

    @Test fun screenNameRepairsMishearing() {
        val screen = ScreenVocabulary.extract(listOf("Chat with Jellyfin"))
        val found = TermRepair.find("open jellifin on the TV", emptyList(), screen).map { it.heard to it.term }
        assertEquals(listOf("jellifin" to "Jellyfin"), found)
    }

    @Test fun skeletonsFoldSoundAlikes() {
        assertEquals(TermRepair.skeleton("Onrate"), TermRepair.skeleton("Unraid"))
        assertEquals(TermRepair.skeleton("Jella Feen"), TermRepair.skeleton("Jellyfin"))
        assertEquals(TermRepair.skeleton("tail scale"), TermRepair.skeleton("Tailscale"))
        assertEquals(TermRepair.skeleton("kalino"), TermRepair.skeleton("Calino"))
    }

    @Test fun findsSoundAlikes() {
        val onrate = TermRepair.find("I use Onrate for my NAS", listOf("Unraid"))
        assertEquals(listOf("Onrate" to "Unraid"), onrate.map { it.heard to it.term })
        assertTrue(onrate.single().soundsAlike)
        assertEquals(listOf("Jella Feen" to "Jellyfin"), TermRepair.find("I watch it on Jella Feen and", listOf("Jellyfin")).map { it.heard to it.term })
        // unrelated words stay out
        assertEquals(emptyList(), TermRepair.find("I bought some bread and a fresh lemon", listOf("Unraid", "Jellyfin", "Proxmox")).map { it.heard })
    }

    @Test fun looseMatchForOnScreenNames() {
        // 0.71 similar: below the custom-word cutoff, above the on-screen one, and the first letter agrees.
        assertEquals(listOf("Jella Feen" to "Jellyfin"), TermRepair.find("I watch it on Jella Feen and", emptyList(), listOf("Jellyfin")).map { it.heard to it.term })
        // as a custom word the spelling is too far off (cutoff 0.78), but by sound it is the same name
        assertEquals(listOf("Jella Feen"), TermRepair.find("I watch it on Jella Feen and", listOf("Jellyfin")).map { it.heard })
        // a different first letter never matches loosely
        assertEquals(emptyList(), TermRepair.find("tell Bella Feen", emptyList(), listOf("Jellyfin")).map { it.heard })
    }
}

class ClockTimesMoreTest {
    private fun times(t: String) = ClockTimes.find(t).map { listOf(it.start, it.end, it.heard, it.hour, it.minute) }

    @Test fun minutesPast() = assertEquals(listOf(listOf(14, 27, "ten past five", 5, "10")), times("Let's meet at ten past five"))
    @Test fun minutesTo() = assertEquals(listOf(listOf(20, 33, "twenty to six", 5, "40")), times("the train leaves at twenty to six"))
    @Test fun fiveToFive() = assertEquals(listOf(listOf(11, 23, "five to five", 4, "55")), times("we meet at five to five"))
    @Test fun twelveThirty() = assertEquals(listOf(listOf(15, 28, "twelve thirty", 12, "30")), times("the call is at twelve thirty"))
    @Test fun quarterToOne() = assertEquals(listOf(listOf(12, 26, "quarter to one", 12, "45")), times("we leave at quarter to one"))
    @Test fun danishPast() = assertEquals(listOf(listOf(15, 26, "ti over fem", 5, "10")), times("vi ses klokken ti over fem"))
    @Test fun danishTo() = assertEquals(listOf(listOf(15, 23, "ti i fem", 4, "50")), times("vi ses klokken ti i fem"))
    @Test fun bareTwelveIsNotATime() = assertEquals(emptyList(), times("there were twelve people at the table"))

    @Test fun twelveIsReplacedWithoutAHalfDay() {
        val cands = ClockTimes.find("the call is at twelve thirty")
        val probs = ClockTimes.questions(cands).keys.associateWith { 0.95 }.toMutableMap()
        val (text, decisions) = ClockTimes.apply("the call is at twelve thirty", cands, probs)
        assertEquals("the call is at 12:30", text)
        assertEquals("12:30", decisions.single().replacement)
    }
}
