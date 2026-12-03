package com.example.aikeyboard.ime

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.SystemClock
import com.example.aikeyboard.core.dictation.Endpointer
import com.example.aikeyboard.core.dictation.Pcm
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max

/**
 * Captures 16 kHz mono speech from the microphone into memory. Nothing is written to disk. Stops when
 * [stop] is called, at the length limit, or, only if the user asked for it, after silence (see [Endpointer]). Call every method from the main thread.
 */
class AudioRecorder(private val scope: CoroutineScope) {

    class Result(val pcm: ShortArray, val speechHeard: Boolean, val hitLimit: Boolean)

    private var job: Job? = null
    @Volatile private var stopRequested = false

    val isRecording: Boolean get() = job?.isActive == true

    /**
     * [onLevel] gets a 0..1 loudness about 12 times a second; [onFinished] gets the audio, or null when the
     * microphone could not be opened. Neither is called after [cancel].
     */
    @SuppressLint("MissingPermission") // checked by the caller before recording starts
    fun start(silenceStopMs: Int, maxSeconds: Int, onLevel: (Float) -> Unit, onFinished: (Result?) -> Unit) {
        cancel()
        stopRequested = false
        job = scope.launch(Dispatchers.IO) {
            val minBuffer = AudioRecord.getMinBufferSize(Pcm.SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            val record = if (minBuffer > 0) runCatching {
                AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION, Pcm.SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, max(minBuffer, Pcm.SAMPLE_RATE), // ~0.5 s of headroom
                )
            }.getOrNull() else null
            if (record == null || record.state != AudioRecord.STATE_INITIALIZED) {
                record?.release()
                ensureActive()
                withContext(Dispatchers.Main) { onFinished(null) }
                return@launch
            }

            val maxSamples = maxSeconds.coerceIn(5, 600) * Pcm.SAMPLE_RATE
            var samples = ShortArray(Pcm.SAMPLE_RATE * 10)
            var count = 0
            val chunk = ShortArray(Pcm.FRAME_SAMPLES * 2) // 40 ms
            val endpointer = Endpointer(silenceStopMs)
            var lastLevelAt = 0L
            try {
                record.startRecording()
                while (isActive && !stopRequested && count < maxSamples) {
                    val read = record.read(chunk, 0, chunk.size)
                    if (read < 0) break // device error: keep what we have
                    if (read == 0) continue
                    if (count + read > samples.size) samples = samples.copyOf(minOf(maxSamples, samples.size * 2))
                    val take = minOf(read, samples.size - count)
                    System.arraycopy(chunk, 0, samples, count, take)
                    count += take
                    val now = SystemClock.elapsedRealtime()
                    if (now - lastLevelAt >= 80) {
                        lastLevelAt = now
                        val level = Pcm.level(Pcm.rms(chunk, 0, read))
                        scope.launch { onLevel(level) } // scope runs on Main
                    }
                    if (endpointer.feed(chunk, read)) break
                }
            } finally {
                runCatching { record.stop() }
                record.release()
            }
            ensureActive() // cancelled: drop the audio, call nothing
            val result = Result(samples.copyOf(count), endpointer.speechHeard, count >= maxSamples)
            withContext(Dispatchers.Main) { onFinished(result) }
        }
    }

    /** Finish now; the audio recorded so far is delivered to `onFinished`. */
    fun stop() { stopRequested = true }

    /** Abandon the recording; the audio is discarded and no callback runs. */
    fun cancel() {
        job?.cancel()
        job = null
    }
}
