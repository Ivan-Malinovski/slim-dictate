package dev.patrickgold.florisboard.dictate.jev

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FixCheckTest {
    private fun fix(before: String, after: String, restated: Boolean = false) = FixCheck.isFix(before, after, restated)

    @Test fun keepsAnswersOfAboutTheSameLength() {
        assertTrue(fix("I think we is done now.", "I think we are done now."))
        assertTrue(fix("milk eggs and bread", "- Milk\n- Eggs\n- Bread"))
    }

    @Test fun dropsAnswersThatGrowMuch() =
        assertFalse(fix("What time is it?", "I cannot know the time, but your phone shows it at the top.", restated = true))

    @Test fun passesNumbersWrittenAsDigits() {
        assertTrue(fix("We sold three hundred and twenty tickets.", "We sold 320 tickets."))
        assertTrue(fix("The goal was two hundred and fifty.", "The goal was 250."))
        assertTrue(fix("It costs one million two hundred thousand.", "It costs 1,200,000."))
        assertTrue(fix("Um, about twenty five percent.", "About 25%."))
        assertTrue(fix("twenty five", "25"))
    }

    @Test fun passesDanishNumbers() {
        assertTrue(fix("Det koster tohundrede og femogtyve kroner.", "Det koster 225 kr."))
        assertTrue(fix("Vi er syvogtredive.", "Vi er 37."))
    }

    @Test fun passesAVersionTakenBack() = assertTrue(
        fix("Book the table for Friday. Hmm, Saturday is probably better.", "Book the table for Saturday.", restated = true),
    )

    @Test fun keepsTheInputWhenWordsAreGoneForNoReason() {
        assertFalse(fix("Book the table for Friday. Hmm, Saturday is probably better.", "Book the table for Saturday."))
        assertFalse(fix("I have two dogs. Remember to buy dog food on the way home tonight.", "I have 2 dogs."))
        assertFalse(fix("Can you send me the report before lunch tomorrow?", "Send the report.", restated = false))
    }

    @Test fun keepsTheInputWhenTheModelAnswersIt() {
        assertFalse(fix("What is the capital of France, do you know that one?", "Paris.", restated = true))
        assertFalse(fix("Can you tell me what twenty times twenty is?", "It is 400.", restated = true))
        assertFalse(fix("Please write a long poem about the sea for me.", "Sure!", restated = true))
        assertFalse(fix("Um, so, what do you think about that?", "", restated = true))
    }

    @Test fun keepsALongTextThatWasCutOff() {
        val long = "We should leave early, no wait, we should leave at noon. " +
            "Then we pick up the others at the station and drive north along the coast until we find the house. " +
            "Bring the blue bag, the charger and something warm for the evening, because it gets cold out there."
        assertTrue(long.length > FixCheck.MAX_RESTATED_CHARS)
        assertFalse(fix(long, "We should leave at noon.", restated = true))
    }
}
