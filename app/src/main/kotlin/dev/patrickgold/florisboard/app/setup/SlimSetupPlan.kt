// Added for Slim Dictate (see README.md).
// The decisions of the setup steps, kept free of Android so the desktop JVM tests can check them.

package dev.patrickgold.florisboard.app.setup

import dev.patrickgold.florisboard.dictate.provider.LocalModelCatalog
import dev.patrickgold.florisboard.dictate.provider.LocalModelSpec

/** The setup steps, in order. The route and the saved position hold the [ordinal]. */
enum class SlimStep { Welcome, Model, Microphone, Accessibility, Cleanup, Preferences, Try }

/** The accessibility service. Switched on in Android is not the same as running: after an update it can stall. */
enum class ServiceStatus {
    Off,
    /** Switched on, and not connected yet. It needs a moment before this counts as [Stalled]. */
    Starting,
    /** Switched on in Android, and not running. Switching it off and on again repairs it. */
    Stalled,
    Running,
}

/** Something dictation into other apps still needs; [step] is where it is repaired. */
enum class SlimMissing(val step: SlimStep) {
    Model(SlimStep.Model),
    Microphone(SlimStep.Microphone),
    Service(SlimStep.Accessibility),
}

/** What the test request with an OpenRouter key said. */
sealed interface KeyCheck {
    data object Ok : KeyCheck
    data object Rejected : KeyCheck
    data object NoCredit : KeyCheck
    /** Neither yes nor no. [httpCode] is null when there was no answer at all. */
    data class Failed(val httpCode: Int?) : KeyCheck
}

object SlimSetupPlan {
    /** The on-device models offered for [language]; the first one is the recommendation. */
    fun modelPicks(language: String): List<LocalModelSpec> {
        val bare = language.lowercase().substringBefore('-').substringBefore('_')
        return if (bare in LocalModelCatalog.FLUID_SPEECH_PRO.languages) {
            listOf(LocalModelCatalog.FLUID_SPEECH_PRO, LocalModelCatalog.PARAKEET_ULTRA)
        } else {
            LocalModelCatalog.onboardingPicks(bare)
        }
    }

    fun serviceStatus(enabled: Boolean, running: Boolean, waitedLongEnough: Boolean): ServiceStatus = when {
        running -> ServiceStatus.Running
        !enabled -> ServiceStatus.Off
        waitedLongEnough -> ServiceStatus.Stalled
        else -> ServiceStatus.Starting
    }

    fun missing(modelReady: Boolean, micGranted: Boolean, service: ServiceStatus): List<SlimMissing> = buildList {
        if (!modelReady) add(SlimMissing.Model)
        if (!micGranted) add(SlimMissing.Microphone)
        if (service == ServiceStatus.Off || service == ServiceStatus.Stalled) add(SlimMissing.Service)
    }

    /**
     * Whether the setup opens by itself when the app starts. A setup that was begun is resumed. One that was
     * never begun stays closed on a phone where everything needed is already there, as after an update.
     */
    fun opensAtStart(done: Boolean, savedStep: Int, nothingMissing: Boolean): Boolean =
        !done && (savedStep > 0 || !nothingMissing)

    /** The step to show first: the one asked for, else where an unfinished setup stopped, else the start. */
    fun firstStep(requested: Int, done: Boolean, savedStep: Int): SlimStep =
        SlimStep.entries.getOrNull(requested)
            ?: SlimStep.entries.getOrNull(if (done) 0 else savedStep)
            ?: SlimStep.Welcome

    fun keyCheck(httpCode: Int?): KeyCheck = when (httpCode) {
        401, 403 -> KeyCheck.Rejected
        402 -> KeyCheck.NoCredit
        else -> KeyCheck.Failed(httpCode)
    }

    /** A pasted key often brings spaces or a line break with it. */
    fun cleanKey(raw: String): String = raw.filterNot { it.isWhitespace() }

    /** Enough of the key to tell which one it is, and never the whole of it. */
    fun maskKey(key: String): String = if (key.length <= 12) "••••" else "${key.take(6)}…${key.takeLast(4)}"
}
