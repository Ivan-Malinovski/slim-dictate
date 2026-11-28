// Added for Slim Dictate (see README.md).
// The decisions behind the redesigned screens, kept free of Android so the desktop JVM tests can check them.

package dev.patrickgold.florisboard.app.settings.slim

import dev.patrickgold.florisboard.dictate.data.history.DictateHistoryEntry
import dev.patrickgold.florisboard.dictate.data.history.DictateHistorySource
import dev.patrickgold.florisboard.dictate.provider.LocalModelKind
import dev.patrickgold.florisboard.dictate.styles.AppStyle
import dev.patrickgold.florisboard.dictate.styles.AppStyles

/** What "Copy last dictation" copies. [createdAt] is null when only the text was remembered. */
data class LastDictation(val text: String, val createdAt: Long?)

/** The time saved, in the largest unit that reads well. */
data class SavedTime(val amount: Double, val unit: String)

/** The tones offered as ready-made choices. [AsSaid] asks for none, [Own] is anything the user wrote. */
enum class ToneChoice(val label: String, val tone: String, val example: String) {
    AsSaid("As you say it", "", "Hey, could you send me the file when you get a chance?"),
    Casual("Casual", AppStyles.CHAT_TONE, "hey, can you send me the file when you get a sec?"),
    Professional(
        "Professional",
        "Clear and polite, complete sentences, no slang. Do not make it longer.",
        "Could you please send me the file when you have a moment?",
    ),
    Short(
        "Short and direct",
        "As short as it can be while keeping everything that was said. Drop pleasantries and padding.",
        "Please send me the file.",
    ),
    Own("Your own tone", "", ""),
}

object SlimScreenPlan {
    /** A window this wide (an unfolded foldable, a tablet, a phone on its side) gets the tabs at the side. */
    fun sideTabs(windowWidthDp: Int): Boolean = windowWidthDp >= 600

    /** Whether a page whose content is this wide has room for two columns. */
    fun twoColumns(contentWidthDp: Float): Boolean = contentWidthDp >= 540f

    /**
     * Whether the language setting changes anything for this speech engine. Some on-device model kinds decode
     * the audio without being told a language. [inPillMenu] keeps the setting reachable for someone who put
     * languages in the floating button's menu.
     */
    fun languageMatters(onDevice: Boolean, localKind: LocalModelKind, inPillMenu: Boolean): Boolean =
        inPillMenu || !onDevice ||
            (localKind != LocalModelKind.NEMO_TRANSDUCER && localKind != LocalModelKind.DOLPHIN)

    /**
     * Whether anything reads the custom words. The speech models on the phone take no word list, so there they
     * only work through the online cleanup's name fixing.
     */
    fun customWordsUsed(onDevice: Boolean, cleanupOn: Boolean, nameFixOn: Boolean, hasCleanupKey: Boolean): Boolean =
        !onDevice || (cleanupOn && nameFixOn && hasCleanupKey)

    /**
     * The newest dictation: from the history when it is kept (not a failed one, not an imported file), else the
     * remembered text. A source that is switched off is not read.
     */
    fun lastDictation(
        historyEnabled: Boolean,
        history: List<DictateHistoryEntry>,
        rememberEnabled: Boolean,
        remembered: String,
    ): LastDictation? {
        val entry = if (!historyEnabled) null else history
            .filter { !it.failed && it.source != DictateHistorySource.IMPORT && it.text.isNotBlank() }
            .maxByOrNull { it.createdAt }
        return when {
            entry != null -> LastDictation(entry.text, entry.createdAt)
            rememberEnabled && remembered.isNotBlank() -> LastDictation(remembered, null)
            else -> null
        }
    }

    /** Whole seconds and minutes; hours to one decimal. Rounded down, so the figure never overstates. */
    fun savedTime(seconds: Long): SavedTime {
        val s = seconds.coerceAtLeast(0L)
        fun of(amount: Double, unit: String) = SavedTime(amount, if (amount == 1.0) "$unit saved" else "${unit}s saved")
        return when {
            s >= 3600 -> of((s / 360) / 10.0, "hour")
            s >= 60 -> of((s / 60).toDouble(), "minute")
            else -> of(s.toDouble(), "second")
        }
    }

    /** The tone [style] gives its apps now. A style that is switched off leaves the words as they are said. */
    fun toneOf(style: AppStyle): ToneChoice {
        if (!style.enabled || !style.wantsTone) return ToneChoice.AsSaid
        val tone = style.tone.trim()
        return ToneChoice.entries.firstOrNull { it.tone.isNotEmpty() && it.tone == tone } ?: ToneChoice.Own
    }

    /**
     * [style] with a ready-made tone chosen. "As you say it" switches the style off and keeps its text, unless
     * the style also lays sentences out, which stays on with no tone. Choosing what is already chosen, or
     * [ToneChoice.Own] (written in the editor), changes nothing.
     */
    fun withTone(style: AppStyle, choice: ToneChoice): AppStyle = when {
        choice == toneOf(style) || choice == ToneChoice.Own -> style
        choice != ToneChoice.AsSaid -> style.copy(tone = choice.tone, enabled = true)
        style.sentencesOnLines -> style.copy(tone = "", enabled = true)
        else -> style.copy(enabled = false)
    }

    /** Whether choosing [choice] would drop a tone the user wrote, which is worth asking about first. */
    fun replacesOwnTone(style: AppStyle, choice: ToneChoice): Boolean {
        val written = style.tone.trim()
        if (written.isEmpty() || ToneChoice.entries.any { it.tone == written }) return false
        return withTone(style, choice).tone != style.tone
    }
}
