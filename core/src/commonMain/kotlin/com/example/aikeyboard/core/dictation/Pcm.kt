package com.example.aikeyboard.core.dictation

import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * 16-bit mono PCM helpers for dictation. Audio lives only in memory: nothing here touches a file,
 * and the recording is dropped as soon as it has been transcribed.
 */
object Pcm {
    const val SAMPLE_RATE = 16_000

    /** Loudness decisions are made on 20 ms frames. */
    const val FRAME_SAMPLES = SAMPLE_RATE / 1000 * 20

    /** Never treat anything quieter than this (RMS on the 16-bit scale) as speech. */
    const val MIN_SPEECH_RMS = 120.0

    /** Speech must stay loud for this many frames in a row (60 ms), so clicks and bumps don't count. */
    private const val MIN_SPEECH_FRAMES = 3

    fun rms(samples: ShortArray, from: Int = 0, to: Int = samples.size): Double {
        if (to <= from) return 0.0
        var sum = 0.0
        for (i in from until to) {
            val s = samples[i].toDouble()
            sum += s * s
        }
        return sqrt(sum / (to - from))
    }

    fun peak(samples: ShortArray): Int {
        var p = 0
        for (s in samples) p = max(p, abs(s.toInt()))
        return p
    }

    /** Microphone meter, 0..1 on a log scale (about 50 = silence, 3000 = loud speech). */
    fun level(rms: Double): Float =
        if (rms <= 50.0) 0f else (ln(rms / 50.0) / ln(3000.0 / 50.0)).toFloat().coerceIn(0f, 1f)

    private fun frameLevels(pcm: ShortArray): DoubleArray {
        val frames = (pcm.size + FRAME_SAMPLES - 1) / FRAME_SAMPLES
        return DoubleArray(frames) { i -> rms(pcm, i * FRAME_SAMPLES, min(pcm.size, (i + 1) * FRAME_SAMPLES)) }
    }

    /**
     * Loudness above which a frame counts as speech: three times the room's noise floor (the quietest
     * tenth of the clip), but never above a quarter of the loudest frame, so a clip that is all speech
     * still passes.
     */
    private fun speechThreshold(levels: DoubleArray): Double {
        val sorted = levels.sortedArray()
        val floor = sorted[(sorted.size / 10).coerceAtMost(sorted.size - 1)]
        return max(min(floor * 3.0, sorted.last() * 0.25), MIN_SPEECH_RMS)
    }

    /** Samples that hold speech (first to last run of loud frames), or null when the clip is silence. */
    fun speechRange(pcm: ShortArray): IntRange? {
        val levels = frameLevels(pcm)
        if (levels.isEmpty()) return null
        val threshold = speechThreshold(levels)
        var first = -1
        var last = -1
        var run = 0
        for (i in levels.indices) {
            if (levels[i] > threshold) {
                run++
                if (run >= MIN_SPEECH_FRAMES) {
                    if (first < 0) first = i - run + 1
                    last = i
                }
            } else {
                run = 0
            }
        }
        if (first < 0) return null
        return (first * FRAME_SAMPLES) until min(pcm.size, (last + 1) * FRAME_SAMPLES)
    }

    fun hasSpeech(pcm: ShortArray): Boolean = speechRange(pcm) != null

    /** Cuts leading and trailing silence (keeping [padMs] around the speech); shorter uploads are faster. */
    fun trim(pcm: ShortArray, padMs: Int = 250): ShortArray {
        val range = speechRange(pcm) ?: return pcm
        val pad = SAMPLE_RATE / 1000 * padMs
        val from = max(0, range.first - pad)
        val to = min(pcm.size, range.last + 1 + pad)
        return if (from == 0 && to == pcm.size) pcm else pcm.copyOfRange(from, to)
    }

    /**
     * "Quiet voice" boost: scales soft or whispered speech up toward [targetPeak] (a fraction of full
     * scale) so the recogniser hears it, by at most [maxGainDb]. Loud audio is left alone.
     */
    fun normalize(pcm: ShortArray, targetPeak: Double = 0.8, maxGainDb: Double = 24.0): ShortArray {
        val p = peak(pcm)
        if (p == 0) return pcm
        val gain = (targetPeak * Short.MAX_VALUE / p).coerceIn(1.0, 10.0.pow(maxGainDb / 20.0))
        if (gain <= 1.0) return pcm
        return ShortArray(pcm.size) { i ->
            (pcm[i] * gain).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
    }

    fun durationMs(samples: Int): Long = samples * 1000L / SAMPLE_RATE
}

/** Minimal WAV container (44-byte header + PCM), accepted by every transcription API. */
object Wav {
    fun encode(pcm: ShortArray, sampleRate: Int = Pcm.SAMPLE_RATE): ByteArray {
        val dataBytes = pcm.size * 2
        val out = ByteArray(44 + dataBytes)
        fun ascii(at: Int, s: String) = s.forEachIndexed { i, c -> out[at + i] = c.code.toByte() }
        fun int32(at: Int, v: Int) { for (i in 0..3) out[at + i] = (v shr (8 * i) and 0xFF).toByte() }
        fun int16(at: Int, v: Int) { for (i in 0..1) out[at + i] = (v shr (8 * i) and 0xFF).toByte() }
        ascii(0, "RIFF"); int32(4, 36 + dataBytes); ascii(8, "WAVE")
        ascii(12, "fmt "); int32(16, 16); int16(20, 1) /* PCM */; int16(22, 1) /* mono */
        int32(24, sampleRate); int32(28, sampleRate * 2); int16(32, 2); int16(34, 16)
        ascii(36, "data"); int32(40, dataBytes)
        for (i in pcm.indices) int16(44 + i * 2, pcm[i].toInt())
        return out
    }
}

/**
 * Decides when to stop recording by itself: after [silenceMs] of quiet once speech has been heard, or
 * when nothing but silence arrives for [noSpeechMs]. [silenceMs] <= 0 means "stop only when told".
 */
class Endpointer(private val silenceMs: Int, private val noSpeechMs: Int = 10_000) {
    var speechHeard = false
        private set

    private var noiseFloor = 80.0
    private var voicedMs = 0
    private var silentMs = 0
    private var elapsedMs = 0

    /** Feed the next [n] samples of [frame]; true means recording should stop now. */
    fun feed(frame: ShortArray, n: Int): Boolean {
        val ms = n * 1000 / Pcm.SAMPLE_RATE
        elapsedMs += ms
        val level = Pcm.rms(frame, 0, n)
        val loud = level > max(noiseFloor * 3.0, Pcm.MIN_SPEECH_RMS)
        if (loud) {
            voicedMs += ms
            silentMs = 0
            if (voicedMs >= 100) speechHeard = true
        } else {
            voicedMs = 0
            silentMs += ms
            // Follow the room's noise: down fast, up slowly. Speech never raises the floor.
            noiseFloor = if (level < noiseFloor) noiseFloor * 0.8 + level * 0.2 else noiseFloor * 0.995 + level * 0.005
        }
        if (silenceMs <= 0) return false
        return if (speechHeard) silentMs >= silenceMs else elapsedMs >= noSpeechMs
    }
}
