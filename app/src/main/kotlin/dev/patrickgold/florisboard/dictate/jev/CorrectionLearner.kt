// Added for Slim Dictate (see README.md).

package dev.patrickgold.florisboard.dictate.jev

import android.util.Log
import dev.patrickgold.florisboard.app.FlorisPreferenceStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Runs one [CorrectionWatch] at a time: from the moment the floating button has inserted a dictation until the
 * field is emptied, something else is written into it, or [WATCH_MS] have passed. The field's text is held in
 * memory for that long only. Logs carry counts, never text.
 */
object CorrectionLearner {
    private const val WATCH_MS = 60_000L
    private const val TAG = "DictateLearn"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val saving = Mutex()

    @Volatile
    private var watch: CorrectionWatch? = null
    private var timeout: Job? = null
    private var seen = 0

    fun isOn(): Boolean {
        val prefs by FlorisPreferenceStore
        return prefs.dictate.jevEnabled.get() && prefs.dictate.jevLearnCorrections.get() &&
            DictateJev.apiKey(prefs).isNotBlank()
    }

    /** [dictated] was just inserted; [field] is the field's whole text now, if it could be read. */
    @Synchronized
    fun start(dictated: String, field: String) {
        finish()
        val next = CorrectionWatch(dictated)
        if (!next.usable) return
        if (field.isNotBlank()) next.onText(null, field)
        watch = next
        seen = 0
        timeout = scope.launch {
            delay(WATCH_MS)
            // Not through [finish] from inside: that would cancel the job that is running it.
            end(next)
        }
    }

    /** Cheap while nothing is watched: it is called for every text change on the phone. */
    fun watching(): Boolean = watch != null

    @Synchronized
    fun onText(source: String, text: String) {
        val current = watch ?: return
        seen++
        if (!current.onText(source, text)) finish()
    }

    /** Ends the watch, if any, and learns from what it saw. Called before anything else is written to a field. */
    @Synchronized
    fun finish() {
        val current = watch ?: return
        timeout?.cancel()
        end(current)
    }

    @Synchronized
    private fun end(ending: CorrectionWatch) {
        if (watch !== ending) return
        watch = null
        timeout = null
        val swaps = ending.swaps
        // Counts only. "events=0" says the app did not report its text changes.
        Log.i(TAG, "watch ended events=$seen swaps=${swaps.size}")
        if (swaps.isEmpty()) return
        scope.launch { learn(swaps) }
    }

    private suspend fun learn(swaps: List<CorrectionWatch.Swap>) {
        val prefs by FlorisPreferenceStore
        val key = DictateJev.apiKey(prefs)
        if (!isOn()) return
        val fixed = CorrectionLearning.judge(JevClient(key), swaps)
        if (fixed.isNotEmpty()) {
            saving.withLock {
                val updated = CorrectionLearning.add(CorrectionLearning.parse(prefs.dictate.jevCorrections.get()), fixed)
                prefs.dictate.jevCorrections.set(CorrectionLearning.serialize(updated))
            }
        }
        Log.i(TAG, "judged swaps=${swaps.size} mishearings=${fixed.size}")
    }
}
