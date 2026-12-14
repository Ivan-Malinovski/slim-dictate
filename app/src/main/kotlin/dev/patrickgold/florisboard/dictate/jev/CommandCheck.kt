package dev.patrickgold.florisboard.dictate.jev

import kotlinx.coroutines.CancellationException

/**
 * Asks Jev whether a "cancel" or "submit" at the end of a sentence was said to the app or belongs to the
 * sentence. A command that stands on its own is obeyed without asking. With no answer, the word is obeyed, as it
 * is without Jev.
 */
object CommandCheck {
    class Checked(val result: LocalTextRules.Result, val probability: Double?)

    fun question(word: String, cancel: Boolean): JevQuestion {
        val effect = if (cancel) "throws the whole dictation away" else "sends the message and is not written down"
        return JevQuestion(
            instructions = "${JevConfig.CONTEXT} The speaker can end a dictation by saying \"$word\" to the dictation " +
                "app, which $effect. Is the final word \"$word\" of the transcript that command, rather than a word " +
                "that belongs to what the speaker is writing?",
            yes = "The text before it is complete without it, and the word is added at the end as an order to the app.",
            no = "The word is part of the sentence, which would be incomplete or mean something else without it.",
        )
    }

    /** [heard] is what the local rules made of [text]. A command that Jev rejects leaves [text] as it was. */
    suspend fun confirm(client: JevDecider, text: String, heard: LocalTextRules.Result): Checked {
        val word = heard.inSentence ?: return Checked(heard, null)
        val p = try {
            client.decide(
                mapOf("transcript" to text),
                mapOf("command" to question(word, heard.cancelled)),
                JevConfig.CALL_TIMEOUT_MS,
            ).probs["command"]
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
        if (p == null || p >= JevConfig.COMMAND_THRESHOLD) return Checked(heard, p)
        return Checked(LocalTextRules.Result(text, cancelled = false, submit = false), p)
    }
}
