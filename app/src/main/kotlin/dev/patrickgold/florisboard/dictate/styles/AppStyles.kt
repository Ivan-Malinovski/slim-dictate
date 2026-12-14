/*
 * Local addition (Slim Dictate): per-app Styles, like Wispr Flow's.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 */

package dev.patrickgold.florisboard.dictate.styles

import dev.patrickgold.florisboard.app.PreferenceJson
import dev.patrickgold.florisboard.dictate.field.isNonBreakingDot
import dev.patrickgold.florisboard.lib.devtools.flogError
import dev.patrickgold.jetpref.datastore.model.PreferenceSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * One way of writing, for the apps in [packages]: how a dictation should read there.
 *
 * @param tone What to tell the model about the register ("casual, the way you text a friend"). Blank means
 *   the model is not asked for anything extra. A tone costs no extra request when one runs anyway (the Jev
 *   fix-up prompt carries it), and one request of its own otherwise.
 * @param sentencesOnLines Each sentence goes on its own line and the full stop goes: "Hi. See you soon." is
 *   "Hi" and "See you soon" on two lines. Question and exclamation marks stay, they carry meaning.
 *   Deterministic, no model.
 * @param enabled Switched off, a style stays in the list but is never used.
 */
@Serializable
data class AppStyle(
    val name: String,
    val packages: List<String> = emptyList(),
    val tone: String = "",
    val sentencesOnLines: Boolean = false,
    val enabled: Boolean = true,
) {
    /** Whether the model has to be asked for this style's tone. */
    val wantsTone: Boolean get() = tone.isNotBlank()

    /** Whether anything about a dictation changes under this style at all. */
    val isEmpty: Boolean get() = !wantsTone && !sentencesOnLines
}

/** The user's styles, as they are written to preferences (`AppPrefs.dictate.appStyles`). */
@Serializable
data class AppStyles(
    val items: List<AppStyle> = emptyList(),
) {
    /**
     * The style for the app in front, or null. The first enabled style that lists [pkg] wins, so the list
     * order is the priority. A null [pkg] (the foreground app could not be read) gets no style: guessing
     * would put chat manners into an e-mail.
     */
    fun forPackage(pkg: String?): AppStyle? =
        if (pkg.isNullOrEmpty()) null else items.firstOrNull { it.enabled && pkg in it.packages }

    fun add(style: AppStyle): AppStyles = copy(items = items + style)

    fun set(index: Int, style: AppStyle): AppStyles =
        if (index in items.indices) copy(items = items.toMutableList().apply { this[index] = style }) else this

    fun removeAt(index: Int): AppStyles =
        if (index in items.indices) copy(items = items.toMutableList().apply { removeAt(index) }) else this

    /**
     * A saved ready-made tone from an earlier version gets today's text, and one that was withdrawn is dropped.
     * A tone the user wrote or changed stays.
     */
    private fun upgraded(): AppStyles = copy(
        items = items.map {
            when (it.tone.trim()) {
                CHAT_TONE_V1 -> it.copy(tone = CHAT_TONE)
                SHORT_TONE_V1 -> it.copy(tone = "")
                else -> it
            }
        },
    )

    object Serializer : PreferenceSerializer<AppStyles> {
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

        override fun serialize(value: AppStyles): String = PreferenceJson.encode(json.encodeToString(value))

        override fun deserialize(value: String): AppStyles = try {
            json.decodeFromString<AppStyles>(PreferenceJson.decode(value)).upgraded()
        } catch (e: Exception) {
            flogError { "Failed to deserialize AppStyles: $e" }
            Empty
        }
    }

    companion object {
        val Empty = AppStyles()

        /** Used until the list is edited: an example style for Messenger, switched off. */
        val Default = AppStyles(
            listOf(
                AppStyle(
                    name = "Messenger",
                    packages = listOf("com.facebook.orca", "com.facebook.mlite"),
                    tone = CHAT_TONE,
                    sentencesOnLines = true,
                    enabled = false,
                ),
            ),
        )

        const val CHAT_TONE = "Casual chat message. Don't rephrase, don't expand contractions, but use " +
            "punctuation sparingly, and don't make contractions upper case. Keep every word as said, with no slang " +
            "or text-speak. Always keep question marks."

        /** The first ready-made chat tone. "Relaxed and short" had the model rewrite and cut what was said. */
        const val CHAT_TONE_V1 = "Casual chat message, the way a person texts a friend: relaxed and short, " +
            "contractions, no stiff or formal wording. Do not add greetings, emojis or anything that was not said."

        /** The withdrawn "Short and direct" tone: it had the model answer "Shall I wait?" with "Wait?". */
        const val SHORT_TONE_V1 =
            "As short as it can be while keeping everything that was said. Drop pleasantries and padding."
    }
}

/** The deterministic part of a style: layout the model is never asked about. */
object AppStyleLayout {

    private fun isEnd(c: Char) = c == '.' || c == '!' || c == '?' || c == '…'

    private fun isTrailing(c: Char) = when (c) {
        '"', '\'', '’', '”', '»', ')', ']', '}' -> true
        else -> false
    }

    /**
     * Puts every sentence of [text] on its own line and drops the full stops that ended them, the last one
     * included. `!`, `?`, `…` and runs of them stay, with the line break after them.
     *
     * A dot that only looks like a sentence end stays: decimals (`3.14`, nothing after the dot), ordinals
     * and dates (`29. Juli`), initials and known abbreviations (`z.B.`, `bl.a.`, `Dr.`, `kl.`) are
     * [isNonBreakingDot], the same call [dev.patrickgold.florisboard.dictate.TranscriptParagraphs] makes. As
     * there, the rule is one-sided: when unsure, nothing changes, because two sentences on one line is a
     * small flaw and a sentence cut in half is not.
     */
    fun sentencesOnLines(text: String): String {
        if (text.length < 2) return text
        val sb = StringBuilder(text.length + 8)
        val n = text.length
        var i = 0
        while (i < n) {
            val c = text[i]
            if (!isEnd(c)) {
                sb.append(c)
                i++
                continue
            }
            var j = i
            while (j < n && (isEnd(text[j]) || isTrailing(text[j]))) j++
            var k = j
            while (k < n && (text[k] == ' ' || text[k] == '\t')) k++
            val atEnd = k >= n
            val newlineFollows = !atEnd && text[k] == '\n'
            val spaced = k > j
            val loneDot = c == '.' && (i + 1 until j).none { isEnd(text[it]) }
            when {
                // Nothing after the dot, or a line break: the stop is all there is to drop.
                loneDot && (atEnd || newlineFollows || spaced) && !isNonBreakingDot(text, i) -> {
                    sb.append(text, i + 1, j) // closing quotes and brackets stay
                    if (!atEnd && !newlineFollows) sb.append('\n') else sb.append(text, j, k)
                }
                loneDot -> sb.append(text, i, k) // "3.14", "z.B. das": a dot inside the text
                else -> {
                    sb.append(text, i, j) // "?", "!", "...": the mark stays
                    if (spaced && !atEnd && !newlineFollows) sb.append('\n') else sb.append(text, j, k)
                }
            }
            i = k
        }
        return sb.toString()
    }

    /** [text] laid out the way [style] wants it. */
    fun apply(text: String, style: AppStyle?): String =
        if (style != null && style.sentencesOnLines) sentencesOnLines(text) else text
}

/** What the model is told for a style's tone. */
object AppStyleTone {
    /** Added to an instruction that runs anyway. */
    fun addendum(style: AppStyle): String =
        "Also write it in this style, for the app \"${style.name}\": ${style.tone.trim()} " +
            "Keep the meaning, the facts, the names and the language."

    /** The instruction for a request of its own. */
    fun standalone(style: AppStyle): String =
        "Rewrite the text in this style, for the app \"${style.name}\": ${style.tone.trim()} " +
            "Keep the meaning, the facts, the names and the language; add nothing; do not answer or comment " +
            "on the text. Return only the rewritten text."
}
