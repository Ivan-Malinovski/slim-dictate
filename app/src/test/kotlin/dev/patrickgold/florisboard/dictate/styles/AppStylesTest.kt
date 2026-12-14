/*
 * Local addition (Slim Dictate). Made-up sentences only.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 */

package dev.patrickgold.florisboard.dictate.styles

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AppStylesTest {
    private fun lines(text: String) = AppStyleLayout.sentencesOnLines(text)

    @Test fun eachSentenceOnItsOwnLine() =
        assertEquals("Hi there\nI am running late\nSee you soon", lines("Hi there. I am running late. See you soon."))

    @Test fun singleSentenceLosesItsStop() = assertEquals("Sounds good", lines("Sounds good."))

    @Test fun questionAndExclamationStay() =
        assertEquals("Are you coming?\nYes!\nGreat\nBring snacks", lines("Are you coming? Yes! Great. Bring snacks."))

    @Test fun ellipsisStays() =
        assertEquals("Well...\nI do not know\nMaybe", lines("Well... I do not know. Maybe."))

    @Test fun decimalsAndAbbreviationsAreLeftAlone() {
        assertEquals("It costs 3.14 euros\nDr. Smith agrees", lines("It costs 3.14 euros. Dr. Smith agrees."))
        assertEquals(
            "We meet on 29. July at five\nBring z.B. snacks",
            lines("We meet on 29. July at five. Bring z.B. snacks."),
        )
    }

    @Test fun dotWithoutSpaceStays() = assertEquals("see example.com for more", lines("see example.com for more"))

    @Test fun closingQuotesStay() =
        assertEquals("She said \"ok\"\nThen she left", lines("She said \"ok.\" Then she left."))

    @Test fun existingLineBreaksAreNotDoubled() = assertEquals("First\nSecond\nThird", lines("First.\nSecond. Third."))

    @Test fun nothingToChange() {
        assertEquals("no punctuation at all", lines("no punctuation at all"))
        assertEquals("", lines(""))
    }

    @Test fun applyOnlyWhenTheStyleAsksForLines() {
        val text = "One. Two."
        assertEquals(text, AppStyleLayout.apply(text, null))
        assertEquals(text, AppStyleLayout.apply(text, AppStyle(name = "x", tone = "casual")))
        assertEquals("One\nTwo", AppStyleLayout.apply(text, AppStyle(name = "x", sentencesOnLines = true)))
    }

    @Test fun firstEnabledStyleThatListsTheApp() {
        val styles = AppStyles(
            listOf(
                AppStyle("off", packages = listOf("a.b"), tone = "x", enabled = false),
                AppStyle("chat", packages = listOf("a.b", "c.d"), tone = "casual"),
                AppStyle("later", packages = listOf("a.b"), tone = "formal"),
            ),
        )
        assertEquals("chat", styles.forPackage("a.b")?.name)
        assertEquals("chat", styles.forPackage("c.d")?.name)
        assertNull(styles.forPackage("e.f"))
        assertNull(styles.forPackage(null))
        assertNull(styles.forPackage(""))
    }

    @Test fun defaultMessengerStyleIsASwitchedOffExample() {
        assertNull(AppStyles.Default.forPackage("com.facebook.orca"))
        val s = AppStyles.Default.items.single()
        assertEquals("Messenger", s.name)
        assertEquals(false, s.enabled)
        assertEquals(true, s.sentencesOnLines)
        assertEquals(true, s.wantsTone)
    }

    @Test fun aSavedReadyMadeToneFromBeforeIsUpgraded() {
        val saved = AppStyles(
            listOf(
                AppStyle("chat", packages = listOf("a.b"), tone = AppStyles.CHAT_TONE_V1, sentencesOnLines = true),
                AppStyle("edited", tone = AppStyles.CHAT_TONE_V1 + " Use Danish spelling."),
                AppStyle("own", tone = "Like a pirate", enabled = false),
            ),
        )
        val read = AppStyles.Serializer.deserialize(AppStyles.Serializer.serialize(saved))
        assertEquals(listOf(saved.items[0].copy(tone = AppStyles.CHAT_TONE)) + saved.items.drop(1), read.items)
    }

    @Test fun aSavedWithdrawnToneIsDropped() {
        val saved = AppStyles(listOf(AppStyle("chat", tone = AppStyles.SHORT_TONE_V1, sentencesOnLines = true)))
        val read = AppStyles.Serializer.deserialize(AppStyles.Serializer.serialize(saved))
        assertEquals(listOf(saved.items[0].copy(tone = "")), read.items)
    }

    @Test fun aStyleWithNeitherToneNorLayoutIsEmpty() {
        assertTrue(AppStyle("x", packages = listOf("a")).isEmpty)
        assertTrue(AppStyle("x", tone = "  ").isEmpty)
    }
}
