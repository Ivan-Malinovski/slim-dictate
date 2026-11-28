// Added for Slim Dictate (see README.md).

package dev.patrickgold.florisboard.app.settings.slim

import dev.patrickgold.florisboard.dictate.data.history.DictateHistoryEntry
import dev.patrickgold.florisboard.dictate.data.history.DictateHistorySource
import dev.patrickgold.florisboard.dictate.provider.LocalModelKind
import dev.patrickgold.florisboard.dictate.styles.AppStyle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SlimScreenPlanTest {
    private fun entry(
        text: String,
        createdAt: Long,
        source: String = DictateHistorySource.OVERLAY,
        failed: Boolean = false,
    ) = DictateHistoryEntry(
        text = text,
        createdAt = createdAt,
        providerId = "local",
        providerName = "On the phone",
        model = "model",
        language = "",
        durationSecs = 3,
        audioPath = null,
        audioBytes = 0,
        source = source,
        reworded = false,
        failed = failed,
    )

    @Test fun aTransducerOnThePhoneIgnoresTheLanguage() =
        assertFalse(SlimScreenPlan.languageMatters(onDevice = true, LocalModelKind.NEMO_TRANSDUCER, inPillMenu = false))
    @Test fun whisperUsesTheLanguage() =
        assertTrue(SlimScreenPlan.languageMatters(onDevice = true, LocalModelKind.WHISPER, inPillMenu = false))
    @Test fun anOnlineEngineUsesTheLanguage() =
        assertTrue(SlimScreenPlan.languageMatters(onDevice = false, LocalModelKind.NEMO_TRANSDUCER, inPillMenu = false))
    @Test fun languagesInThePillMenuStayReachable() =
        assertTrue(SlimScreenPlan.languageMatters(onDevice = true, LocalModelKind.NEMO_TRANSDUCER, inPillMenu = true))

    @Test fun onThePhoneWordsNeedTheNameFix() {
        assertTrue(SlimScreenPlan.customWordsUsed(onDevice = true, cleanupOn = true, nameFixOn = true, hasCleanupKey = true))
        assertFalse(SlimScreenPlan.customWordsUsed(onDevice = true, cleanupOn = false, nameFixOn = true, hasCleanupKey = true))
        assertFalse(SlimScreenPlan.customWordsUsed(onDevice = true, cleanupOn = true, nameFixOn = false, hasCleanupKey = true))
        assertFalse(SlimScreenPlan.customWordsUsed(onDevice = true, cleanupOn = true, nameFixOn = true, hasCleanupKey = false))
    }
    @Test fun anOnlineEngineTakesTheWords() = assertTrue(
        SlimScreenPlan.customWordsUsed(onDevice = false, cleanupOn = false, nameFixOn = false, hasCleanupKey = false),
    )

    @Test fun theNewestDictationIsCopied() = assertEquals(
        LastDictation("second", 2),
        SlimScreenPlan.lastDictation(true, listOf(entry("first", 1), entry("second", 2)), true, "other"),
    )
    @Test fun failedAndImportedEntriesAreSkipped() = assertEquals(
        LastDictation("spoken", 1),
        SlimScreenPlan.lastDictation(
            true,
            listOf(
                entry("spoken", 1),
                entry("broken", 2, failed = true),
                entry("file", 3, source = DictateHistorySource.IMPORT),
            ),
            false,
            "",
        ),
    )
    @Test fun withoutHistoryTheRememberedTextIsCopied() = assertEquals(
        LastDictation("kept", null),
        SlimScreenPlan.lastDictation(false, listOf(entry("old", 1)), true, "kept"),
    )
    @Test fun aSourceThatIsOffIsNotRead() =
        assertNull(SlimScreenPlan.lastDictation(false, listOf(entry("old", 1)), false, "kept"))

    @Test fun savedTimeIsRoundedDown() {
        assertEquals(SavedTime(59.0, "seconds saved"), SlimScreenPlan.savedTime(59))
        assertEquals(SavedTime(1.0, "minute saved"), SlimScreenPlan.savedTime(119))
        assertEquals(SavedTime(59.0, "minutes saved"), SlimScreenPlan.savedTime(3599))
        assertEquals(SavedTime(1.0, "hour saved"), SlimScreenPlan.savedTime(3600))
        assertEquals(SavedTime(1.5, "hours saved"), SlimScreenPlan.savedTime(5700))
        assertEquals(SavedTime(0.0, "seconds saved"), SlimScreenPlan.savedTime(-4))
    }

    private val plain = AppStyle("Chat")
    private val own = AppStyle("Chat", tone = "Like a pirate")

    @Test fun aChosenToneIsRecognised() {
        ToneChoice.entries.filter { it.tone.isNotEmpty() }.forEach {
            val chosen = SlimScreenPlan.withTone(plain, it)
            assertEquals(it, SlimScreenPlan.toneOf(chosen))
            assertTrue(chosen.enabled)
        }
    }
    @Test fun aStyleThatIsOffLeavesTheWords() =
        assertEquals(ToneChoice.AsSaid, SlimScreenPlan.toneOf(own.copy(enabled = false)))
    @Test fun anythingElseIsTheUsersOwn() = assertEquals(ToneChoice.Own, SlimScreenPlan.toneOf(own))
    @Test fun asSaidKeepsTheTextAndSwitchesOff() =
        assertEquals(own.copy(enabled = false), SlimScreenPlan.withTone(own, ToneChoice.AsSaid))
    @Test fun asSaidKeepsTheLayoutOn() = assertEquals(
        own.copy(tone = "", sentencesOnLines = true),
        SlimScreenPlan.withTone(own.copy(sentencesOnLines = true), ToneChoice.AsSaid),
    )
    @Test fun choosingWhatIsChosenChangesNothing() {
        val off = plain.copy(enabled = false)
        assertEquals(off, SlimScreenPlan.withTone(off, ToneChoice.AsSaid))
        assertEquals(own, SlimScreenPlan.withTone(own, ToneChoice.Own))
    }
    @Test fun replacingAWrittenToneIsAskedAbout() {
        assertTrue(SlimScreenPlan.replacesOwnTone(own, ToneChoice.Casual))
        assertTrue(SlimScreenPlan.replacesOwnTone(own.copy(sentencesOnLines = true), ToneChoice.AsSaid))
        assertFalse(SlimScreenPlan.replacesOwnTone(own, ToneChoice.AsSaid))
        assertFalse(SlimScreenPlan.replacesOwnTone(own, ToneChoice.Own))
        assertFalse(SlimScreenPlan.replacesOwnTone(plain, ToneChoice.Casual))
    }

    @Test
    fun aFoldedPhoneKeepsOneColumnAndAnUnfoldedOneSplits() {
        // The Fold8's cover screen, then its inner screen upright and on its side, less the rail and the margins.
        assertFalse(SlimScreenPlan.sideTabs(555))
        assertFalse(SlimScreenPlan.twoColumns(515f))
        assertTrue(SlimScreenPlan.sideTabs(704))
        assertTrue(SlimScreenPlan.twoColumns(572f))
        assertTrue(SlimScreenPlan.twoColumns(805f))
    }
}
