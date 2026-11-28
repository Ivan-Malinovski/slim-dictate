/*
 * Modified for Slim Dictate (see README.md).
 *
 * Copyright (C) 2026 DevEmperor (Dictate)
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 */

package dev.patrickgold.florisboard.dictate.recognition

import android.content.Context
import android.speech.SpeechRecognizer
import dev.patrickgold.florisboard.appContext
import dev.patrickgold.florisboard.dictate.DictateController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * One voice-input request (issue #67), shared by both entry points — the system [DictateRecognitionService]
 * and the [RecognitionActivity]. It drives the normal recording/transcription pipeline via
 * [DictateController] (which routes output through [RecognitionSink] → [RecognitionBridge]) and adds the
 * one thing those entry points need on top: **endpointing** — deciding when to stop recording.
 *
 * Recording stops on the first of:
 *  - the user going quiet for [END_SILENCE_MS] after speech was detected (amplitude-based, via
 *    [DictateController.audioLevel]),
 *  - the caller calling [stop] (e.g. a "done" button / `onStopListening`),
 *  - [NO_SPEECH_TIMEOUT_MS] with no speech at all (→ [SpeechRecognizer.ERROR_SPEECH_TIMEOUT]),
 *  - the [MAX_RECORDING_MS] hard cap.
 *
 * All host callbacks are invoked on the main thread. Terminal outcomes ([Host.onResults]/[Host.onError])
 * fire exactly once.
 */
class RecognitionSession(
    private val appContext: Context,
    private val host: Host,
    /** The caller's field is a password or incognito field: keep the dictation out of the history (#383). */
    private val sensitiveField: Boolean = false,
) {
    /** Receives lifecycle + result callbacks; the service maps these to its `RecognitionService.Callback`,
     *  the activity updates its UI and returns an activity result. Only [onResults]/[onError] are required. */
    interface Host {
        /** The microphone is open: what the caller says from now on is heard. */
        fun onReadyForSpeech() {}
        fun onBeginningOfSpeech() {}
        fun onEndOfSpeech() {}
        fun onRmsChanged(rmsdB: Float) {}
        fun onPartial(text: String) {}
        fun onResults(text: String)
        fun onError(code: Int)
    }

    private val buffer = StringBuilder()
    private val scope = CoroutineScope(Dispatchers.Main.immediate + Job())
    private var watchdog: Job? = null
    private var beginningSent = false
    private var stopping = false
    private var completed = false

    /** Whether the controller accepted this request; until then a cancel has nothing to cancel. */
    private var requested = false

    fun start() {
        watchdog = scope.launch {
            // Local addition: the popup can be what starts the process, and until the settings are loaded
            // they read as defaults (a cloud provider without a key).
            appContext.appContext().value.preferenceStoreLoaded.first { it }
            // Registered first: the start reports its own failures through the bridge.
            val previous = RecognitionBridge.register(this@RecognitionSession)
            if (!DictateController.startRecognition(appContext, sensitiveField)) {
                if (!completed) refuse(previous)
                return@launch
            }
            requested = true
            val startedMs = System.currentTimeMillis()
            var speechStarted = false
            var lastLoudMs = 0L
            var ready = false
            var lastLive = ""
            // Poll the level rather than collecting it: audioLevel is a StateFlow, and once the user goes
            // quiet it settles on a constant value (exactly 0f) and stops emitting — so a collect-driven
            // check would freeze exactly when the silence timer needs to run.
            while (isActive && !completed && !stopping) {
                // Ready once the recorder runs, not when the request arrived: audio focus and Bluetooth come
                // first, and a caller that prompts "speak now" on ready would lose the first words (#489).
                if (!ready && DictateController.state.value is DictateController.UiState.Recording) {
                    ready = true
                    host.onReadyForSpeech()
                }
                val level = DictateController.audioLevel.value
                val now = System.currentTimeMillis()
                host.onRmsChanged(level * 10f - 2f) // rough dB-ish for the caller's level meter
                if (level >= SPEECH_LEVEL) {
                    if (!speechStarted) {
                        speechStarted = true
                        markBeginning()
                    }
                    lastLoudMs = now
                }
                // Live text moving counts as speech too (local addition): a quiet voice stays under the level.
                val live = DictateController.interimText.value
                if (live != lastLive) {
                    lastLive = live
                    if (live.isNotBlank()) {
                        if (!speechStarted) {
                            speechStarted = true
                            markBeginning()
                        }
                        lastLoudMs = now
                    }
                }
                val elapsed = now - startedMs
                when {
                    speechStarted && now - lastLoudMs >= END_SILENCE_MS -> { stop(); return@launch }
                    !speechStarted && elapsed >= NO_SPEECH_TIMEOUT_MS -> {
                        failAndCancel(SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
                        return@launch
                    }
                    elapsed >= MAX_RECORDING_MS -> { stop(); return@launch }
                }
                delay(POLL_INTERVAL_MS)
            }
        }
    }

    /**
     * Re-sends the audio kept from a failed attempt instead of capturing a new one (issue #409), so the
     * voice-input surfaces can offer the retry the keyboard's error chip already has. No endpointing
     * watchdog runs — nothing is being recorded — and the outcome still arrives through [onOutcome], so
     * the host sees the same callbacks a spoken attempt produces. Returns false when nothing is kept.
     */
    fun resend(): Boolean {
        RecognitionBridge.register(this)
        requested = true
        if (!DictateController.resendRecognition(appContext)) {
            RecognitionBridge.unregister(this)
            return false
        }
        // The recording is already over; a host drawing a level meter must not be left waiting for speech.
        host.onEndOfSpeech()
        return true
    }

    /** Stop capturing and transcribe; the outcome arrives asynchronously via [onOutcome]. */
    fun stop() {
        if (stopping || completed) return
        // Stopped before anything was recorded: there is nothing to wait for.
        if (!requested) {
            refuse()
            return
        }
        stopping = true
        watchdog?.cancel()
        host.onEndOfSpeech()
        if (!DictateController.stopRecognition(appContext)) onOutcome("recordingFailed")
    }

    /** Abandon the recording without transcribing (the caller cancelled / went away). */
    fun cancel() {
        if (completed) return
        completed = true
        watchdog?.cancel()
        scope.cancel()
        RecognitionBridge.unregister(this)
        if (requested) DictateController.cancelRecognition()
    }

    /** Ends a request that did not start a recording. Leaves any dictation that is running alone. */
    private fun refuse(previous: RecognitionSession? = null) {
        completed = true
        watchdog?.cancel()
        RecognitionBridge.unregister(this)
        // The dictation that was in the way still reports to its own session.
        previous?.let { RecognitionBridge.register(it) }
        host.onError(SpeechRecognizer.ERROR_CLIENT)
        scope.cancel()
    }

    // --- RecognitionBridge callbacks -------------------------------------------------------------

    internal fun onResultText(text: String) {
        buffer.append(text)
    }

    internal fun onPartialText(text: String) {
        if (completed) return
        markBeginning()
        host.onPartial(text)
    }

    internal fun onOutcome(outcome: String) {
        if (completed) return
        completed = true
        watchdog?.cancel()
        scope.cancel()
        RecognitionBridge.unregister(this)
        when (outcome) {
            "success" -> {
                val text = buffer.toString().trim()
                if (text.isNotEmpty()) host.onResults(text) else host.onError(SpeechRecognizer.ERROR_NO_MATCH)
            }
            "noSpeech", "promptEcho" -> host.onError(SpeechRecognizer.ERROR_NO_MATCH)
            "apiError" -> host.onError(SpeechRecognizer.ERROR_NETWORK)
            "recordingFailed" -> host.onError(SpeechRecognizer.ERROR_AUDIO)
            "cancelled" -> Unit // the caller aborted; nothing to deliver
            else -> host.onError(SpeechRecognizer.ERROR_CLIENT)
        }
    }

    private fun markBeginning() {
        if (!beginningSent) {
            beginningSent = true
            host.onBeginningOfSpeech()
        }
    }

    private fun failAndCancel(code: Int) {
        if (completed) return
        completed = true
        watchdog?.cancel()
        scope.cancel()
        RecognitionBridge.unregister(this)
        DictateController.cancelRecognition()
        host.onError(code)
    }

    companion object {
        /** How often the endpointing watchdog samples the level (the controller updates it every 50 ms). */
        private const val POLL_INTERVAL_MS = 100L

        /** Audio level (0..1, from [DictateController.audioLevel]) above which we count "speech". */
        private const val SPEECH_LEVEL = 0.10f

        /** Auto-stop this long after the user stops speaking (endpointing). */
        private const val END_SILENCE_MS = 3_000L

        /** If nothing is ever said, give up after this long. */
        private const val NO_SPEECH_TIMEOUT_MS = 8_000L

        /** Hard cap on a single recognition recording (3 minutes). */
        private const val MAX_RECORDING_MS = 180_000L
    }
}
