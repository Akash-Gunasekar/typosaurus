package com.example.aikeyboard.core.dictation

import kotlin.math.max

/**
 * Cuts a continuous recording into utterances at pauses, so each can be transcribed while the user is still
 * talking (the live text in the desktop overlay) and only the last one is left to wait for at the end.
 *
 * A segment ends after [pauseMs] of silence that follows at least [minSpeechMs] of speech, or when it reaches
 * [maxSegmentMs] (the transcription APIs cap file size). Silence-only stretches are dropped, so nothing is
 * uploaded for them and memory stays flat.
 */
class Segmenter(
    private val pauseMs: Int = 700,
    private val minSpeechMs: Int = 400,
    private val maxSegmentMs: Int = 25_000,
) {
    private var buffer = ShortArray(Pcm.SAMPLE_RATE * 8)
    private var size = 0
    private var noiseFloor = 80.0
    private var voicedMs = 0
    private var silentMs = 0

    private val keepSilenceSamples = Pcm.SAMPLE_RATE / 2

    /** Feed the next [length] samples of [frame]. Returns a finished segment when this frame completes one. */
    fun feed(frame: ShortArray, length: Int): ShortArray? {
        append(frame, length)
        val ms = length * 1000 / Pcm.SAMPLE_RATE
        val level = Pcm.rms(frame, 0, length)
        val loud = level > max(noiseFloor * 3.0, Pcm.MIN_SPEECH_RMS)
        if (loud) {
            voicedMs += ms
            silentMs = 0
        } else {
            silentMs += ms
            noiseFloor = if (level < noiseFloor) noiseFloor * 0.8 + level * 0.2 else noiseFloor * 0.995 + level * 0.005
        }

        val durationMs = Pcm.durationMs(size).toInt()
        if (voicedMs >= minSpeechMs && silentMs >= pauseMs) return cut()
        if (durationMs >= maxSegmentMs) return if (voicedMs > 0) cut() else { reset(); null }
        // Nothing said yet: keep only the last half second, so the first word of the next utterance is not clipped.
        if (voicedMs == 0 && size > Pcm.SAMPLE_RATE * 2) {
            System.arraycopy(buffer, size - keepSilenceSamples, buffer, 0, keepSilenceSamples)
            size = keepSilenceSamples
        }
        return null
    }

    /** The recording ended: whatever speech is still buffered (null if there is none). */
    fun flush(): ShortArray? = if (voicedMs >= 100) cut() else { reset(); null }

    /** Milliseconds of audio waiting for the next pause. */
    val pendingMs: Long get() = Pcm.durationMs(size)

    private fun cut(): ShortArray? {
        val segment = Pcm.trim(buffer.copyOf(size))
        reset()
        return if (Pcm.hasSpeech(segment)) segment else null
    }

    private fun reset() {
        size = 0
        voicedMs = 0
        silentMs = 0
    }

    private fun append(frame: ShortArray, length: Int) {
        if (size + length > buffer.size) buffer = buffer.copyOf(max(buffer.size * 2, size + length))
        System.arraycopy(frame, 0, buffer, size, length)
        size += length
    }
}

/**
 * Whisper-family models sometimes invent a few stock phrases for near-silence ("Thanks for watching!").
 * Short segments that are exactly one of those are dropped. Plain "thank you" is deliberately not listed:
 * people really say it.
 */
object Hallucinations {
    private val stock = setOf(
        "thanks for watching", "thank you for watching", "please subscribe", "subscribe to my channel",
        "subtitles by the amaraorg community", "you", "bye", "bye bye",
    )

    fun isNoise(text: String, segmentMs: Long): Boolean {
        if (segmentMs > 2_500) return false
        val normal = text.lowercase().filter { it.isLetterOrDigit() || it == ' ' }.trim().replace(Regex("\\s+"), " ")
        return normal.isEmpty() || normal in stock
    }
}
