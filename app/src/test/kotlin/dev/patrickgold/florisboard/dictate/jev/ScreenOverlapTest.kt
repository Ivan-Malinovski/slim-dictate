// Added for Slim Dictate.
package dev.patrickgold.florisboard.dictate.jev

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ScreenOverlapTest {
    private val source = "Check whether GitHub Actions is correctly signing the APK before publishing it to Forgejo? " +
        "I have already installed it on my Samsung Galaxy Z Fold 8."
    private val heard = source.replace("Forgejo", "F-Droid").replace("Fold 8", "Fold 4")

    @Test fun modelNamesAndVersions() {
        val terms = ConversationContext.extract(listOf("Samsung Galaxy Z Fold 8", "Android 16", "GPT-5", "Qwen 3.7 Flash"))
        for (t in listOf("Samsung Galaxy Z Fold 8", "Fold 8", "Android 16", "GPT-5", "Qwen 3.7 Flash")) assertTrue(t in terms, t)
        assertFalse("8" in terms)
        assertTrue(ConversationContext.candidates("a Fold 4", terms).none { it.term.contains("8") })
        assertTrue(MeaningCheck.changedNumber("GPT-4", "GPT-5"))
        assertFalse(MeaningCheck.safe("I bought a Fold 4.", "I bought a Fold 8."))
    }

    @Test fun readingAndSplitName() {
        for (input in listOf(heard, heard.replace("F-Droid", "Forge Joe"))) {
            val candidates = ScreenOverlap.find(input, listOf(source))
            assertEquals(listOf("Forgejo", "Fold 8"), candidates.map { it.term })
            assertEquals(source, TermRepair.apply(input, candidates))
        }
    }

    @Test fun ambiguousAndShortMatches() {
        assertTrue(ScreenOverlap.find("I like my Fold 4", listOf("I like my Fold 8")).isEmpty())
        assertTrue(ScreenOverlap.find(heard, listOf(source, heard)).isEmpty())
        assertTrue(ScreenOverlap.find(source.replace("Fold 8", "Fold 4"), listOf(source)).isEmpty())
        val prefix = "Actually no, keep it in place. Allow 6 hints when using this service. "
        assertEquals(2, ScreenOverlap.find(prefix + heard, listOf(source)).size)
        val comparison = "I compared the Fold 8 and installed it on my Samsung Galaxy Z Fold 4."
        assertTrue(ScreenOverlap.find(comparison, listOf(comparison.replace("Fold 4", "Fold 8"))).isEmpty())
        val price = "I was shopping at the store and I paid 4 dollars for bread."
        assertTrue(ScreenOverlap.find(price, listOf(price.replace("4", "8"))).isEmpty())
    }

    @Test fun reversal() {
        val both = "Move the extraction into a separate coroutine. Let's keep it where it is for now."
        val raw = both.replace(". Let's", ". Actually, no, let's")
        assertFalse(MeaningCheck.safe(raw, both))
        assertTrue(MeaningCheck.safe(raw, "Let's keep the extraction where it is for now."))
        assertTrue(MeaningCheck.safe(raw, raw))
    }

    @Test fun localEvidenceNeedsApproval() = runBlocking {
        val overlap = ScreenOverlap.find(heard, listOf(source))
        suspend fun check(p: Double): JevGate.Outcome {
            val decider = JevDecider { state, qs, _ ->
                assertFalse(state.toString().contains(source))
                JevAnswers(qs.keys.associateWith { if (it == "t0" || it == "t1") p else 0.0 }, null)
            }
            return JevGate(decider, false, true, false, emptyList(), topic = overlap.map { it.term }, overlaps = overlap).run(heard)
        }
        assertEquals(heard, check(0.98).text)
        assertEquals(heard, check(0.26).text)
        assertEquals(heard, check(0.5).text)
        assertEquals(source, check(0.1).text)
    }

    @Test fun syntheticLive() = runBlocking {
        val key = System.getenv("SLIM_CONTEXT_TEST_KEY") ?: return@runBlocking
        val overlap = ScreenOverlap.find(heard, listOf(source))
        val out = JevGate(JevClient(key), true, true, true, emptyList(), ScreenVocabulary.extract(listOf(source)),
            topic = (overlap.map { it.term } + ConversationContext().hints("test", listOf(source), heard)).distinct().take(6),
            overlaps = overlap).run(heard)
        println("OVERLAP| ${out.text} | ${out.log}")
    }
}
