/*
 * Local addition (pill-only build): live text for an on-device *offline* model such as Parakeet.
 *
 * Parakeet cannot emit anything before it has seen audio to decode, but it is fast (a few percent of
 * real time on a phone), so this wraps it in the same [RealtimeSession] seam the streaming models use:
 * while the user speaks, the audio since the last pause is decoded again every few hundred milliseconds
 * and reported as a partial; at a pause (Silero VAD) the segment is decoded once more and settled. What
 * is settled is exactly what a batch dictation would have produced, so the final text loses nothing.
 */

package dev.patrickgold.florisboard.dictate.provider

import android.os.SystemClock
import android.util.Log
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.SileroVadModelConfig
import com.k2fsa.sherpa.onnx.Vad
import com.k2fsa.sherpa.onnx.VadModelConfig
import dev.patrickgold.florisboard.dictate.audio.AudioDecode
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

class LocalPseudoRealtimeSession(
    private val modelDir: File,
    private val callbacks: RealtimeCallbacks,
    private val numThreads: Int = 4,
) : RealtimeSession {
    private val worker = Executors.newSingleThreadExecutor { r ->
        Thread(r, "stt-pseudo-live").apply { isDaemon = true }
    }
    private var recognizer: OfflineRecognizer? = null
    private var vad: Vad? = null

    // Audio since the last settled segment, and the bookkeeping that decides when to decode it.
    private var segment = FloatArray(RATE * 16)
    private var segmentLen = 0
    private var speechSeen = false
    private var decodedLen = 0
    private var lastDecodeEnd = 0L
    private var lastPartial = ""
    private val carry = FloatArray(VAD_WINDOW)
    private var carryLen = 0

    private val pending = AtomicInteger(0)

    // For the one-line summary at the end: counts and timings only, never text.
    private var partials = 0
    private var finals = 0
    private var decodes = 0
    private var decodeMsTotal = 0L
    private var decodeMsMax = 0L
    private var audioSamples = 0L
    private val startedAt = SystemClock.elapsedRealtime()
    @Volatile private var ended = false
    @Volatile private var cancelled = false
    @Volatile private var failed = false

    /** Closes itself after answering [finish], and only after every frame sent before it. */
    override val endsWithAnswer: Boolean get() = true

    init {
        worker.execute {
            try {
                recognizer = RecognizerCache.acquire(modelDir, numThreads, "")
                val vadFile = File(modelDir, LocalTranscriptionProvider.VAD)
                if (vadFile.exists()) {
                    vad = Vad(
                        config = VadModelConfig().apply {
                            sileroVadModelConfig = SileroVadModelConfig(
                                model = vadFile.absolutePath,
                                threshold = 0.5f,
                                minSilenceDuration = 0.45f,
                                minSpeechDuration = 0.25f,
                                windowSize = VAD_WINDOW,
                                // Bounds what one decode has to chew: a segment past this is settled and a new one begins.
                                maxSpeechDuration = MAX_SEGMENT_SECONDS,
                            )
                            sampleRate = RATE
                            numThreads = 1
                        },
                    )
                }
            } catch (t: Throwable) {
                fail(t)
            }
        }
    }

    override fun sendAudio(pcm16: ByteArray, len: Int) {
        if (ended || failed) return
        // Decoding falling behind must not queue audio without bound; the batch fallback on stop still has the WAV.
        if (pending.get() >= MAX_PENDING_CHUNKS) return
        val samples = toFloatSamples(pcm16, len)
        if (samples.isEmpty()) return
        pending.incrementAndGet()
        try {
            worker.execute {
                pending.decrementAndGet()
                feed(samples)
            }
        } catch (t: Throwable) {
            pending.decrementAndGet() // the executor was already shut down (finish/cancel raced us)
        }
    }

    private fun feed(samples: FloatArray) {
        if (cancelled || failed || recognizer == null) return
        try {
            append(samples)
            val v = vad
            if (v != null) {
                feedVad(v, samples)
                if (v.isSpeechDetected()) speechSeen = true
            } else {
                speechSeen = true // no VAD file: every frame counts, and the length cap settles segments
            }
            var settled = segmentLen >= MAX_SEGMENT_SAMPLES
            if (v != null && !v.empty()) {
                while (!v.empty()) v.pop()
                settled = true // speech, then a pause: this segment is over
            }
            if (settled) {
                settleSegment()
                return
            }
            if (!speechSeen) {
                // Nothing said yet: keep only a little lead-in so silence does not pile up.
                if (segmentLen > PREROLL_SAMPLES) {
                    System.arraycopy(segment, segmentLen - PREROLL_SAMPLES, segment, 0, PREROLL_SAMPLES)
                    segmentLen = PREROLL_SAMPLES
                }
                return
            }
            // Decoding takes a while and the next one waits for it to end, so a slow phone only updates less often.
            if (segmentLen - decodedLen >= MIN_NEW_SAMPLES &&
                SystemClock.elapsedRealtime() - lastDecodeEnd >= PARTIAL_GAP_MS
            ) {
                val text = decode()
                lastDecodeEnd = SystemClock.elapsedRealtime()
                decodedLen = segmentLen
                if (text.isNotBlank() && text != lastPartial) {
                    lastPartial = text
                    partials++
                    callbacks.onPartial(text)
                }
            }
        } catch (t: Throwable) {
            fail(t)
        }
    }

    private fun append(samples: FloatArray) {
        audioSamples += samples.size
        if (segmentLen + samples.size > segment.size) segment = segment.copyOf(maxOf(segment.size * 2, segmentLen + samples.size))
        System.arraycopy(samples, 0, segment, segmentLen, samples.size)
        segmentLen += samples.size
    }

    /** The VAD takes exactly [VAD_WINDOW] samples at a time; the remainder waits for the next frame. */
    private fun feedVad(v: Vad, samples: FloatArray) {
        var i = 0
        while (i < samples.size) {
            val take = minOf(VAD_WINDOW - carryLen, samples.size - i)
            System.arraycopy(samples, i, carry, carryLen, take)
            carryLen += take
            i += take
            if (carryLen == VAD_WINDOW) {
                v.acceptWaveform(carry.copyOf())
                carryLen = 0
            }
        }
    }

    private fun decode(): String {
        val rec = recognizer ?: return ""
        val t0 = SystemClock.elapsedRealtime()
        val stream = rec.createStream()
        return try {
            stream.acceptWaveform(segment.copyOf(segmentLen), RATE)
            rec.decode(stream)
            rec.getResult(stream).text.trim()
        } finally {
            stream.release()
            val ms = SystemClock.elapsedRealtime() - t0
            decodes++
            decodeMsTotal += ms
            if (ms > decodeMsMax) decodeMsMax = ms
        }
    }

    /** Decodes what is left of the current segment once more, reports it as settled, and starts the next one. */
    private fun settleSegment() {
        val text = if (speechSeen) decode() else ""
        segmentLen = 0
        decodedLen = 0
        speechSeen = false
        lastPartial = ""
        lastDecodeEnd = SystemClock.elapsedRealtime()
        if (text.isNotBlank()) {
            finals++
            callbacks.onFinalSegment(text)
        }
    }

    override fun finish() {
        if (ended) return
        ended = true
        // Frames already queued still decode: the executor is FIFO and only [cancelled] short-circuits it.
        worker.execute {
            if (!failed && recognizer != null) {
                try {
                    // A very short word may not have reached the VAD's minimum; a buffer of silence decodes to nothing.
                    if (segmentLen >= MIN_FINAL_SAMPLES) {
                        speechSeen = true
                        settleSegment()
                    }
                } catch (t: Throwable) {
                    failed = true
                    callbacks.onError(t)
                }
            }
            release()
            callbacks.onClosed()
        }
        worker.shutdown()
    }

    override fun cancel() {
        if (ended) return
        ended = true
        cancelled = true
        worker.execute {
            release()
            callbacks.onClosed()
        }
        worker.shutdown()
    }

    private fun fail(t: Throwable) {
        if (failed) return
        failed = true
        callbacks.onError(t)
    }

    /** Frees the VAD and hands the shared recognizer back. Worker thread only. */
    private fun release() {
        Log.i(
            "DictateLive",
            "session audioMs=${audioSamples * 1000 / RATE} partials=$partials finals=$finals decodes=$decodes " +
                "decodeMsAvg=${if (decodes > 0) decodeMsTotal / decodes else 0} decodeMsMax=$decodeMsMax " +
                "vad=${vad != null} cancelled=$cancelled failed=$failed",
        )
        runCatching { vad?.release() }
        vad = null
        if (recognizer != null) {
            recognizer = null
            RecognizerCache.endUse()
        }
    }

    private fun toFloatSamples(pcm16: ByteArray, len: Int): FloatArray {
        val count = len.coerceAtMost(pcm16.size) / 2
        val out = FloatArray(count)
        for (i in 0 until count) {
            val lo = pcm16[i * 2].toInt() and 0xFF
            val hi = pcm16[i * 2 + 1].toInt()
            out[i] = ((hi shl 8) or lo) / 32768f
        }
        return out
    }

    private companion object {
        const val RATE = AudioDecode.TARGET_SAMPLE_RATE
        const val VAD_WINDOW = 512
        const val MAX_SEGMENT_SECONDS = 12f
        const val MAX_SEGMENT_SAMPLES = (MAX_SEGMENT_SECONDS * RATE).toInt() + RATE
        const val PREROLL_SAMPLES = RATE / 2
        const val MIN_NEW_SAMPLES = RATE * 4 / 10
        const val MIN_FINAL_SAMPLES = RATE / 5
        const val PARTIAL_GAP_MS = 300L
        const val MAX_PENDING_CHUNKS = 80
    }
}
