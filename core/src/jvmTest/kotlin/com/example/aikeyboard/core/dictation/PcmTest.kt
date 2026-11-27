package com.example.aikeyboard.core.dictation

import kotlin.math.PI
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

internal fun tone(ms: Int, amplitude: Int, hz: Double = 220.0): ShortArray =
    ShortArray(ms * Pcm.SAMPLE_RATE / 1000) { i -> (amplitude * sin(2 * PI * hz * i / Pcm.SAMPLE_RATE)).toInt().toShort() }

internal fun quiet(ms: Int, amplitude: Int = 20): ShortArray = tone(ms, amplitude, 50.0)

class PcmTest {
    @Test fun silenceHasNoSpeech() {
        assertFalse(Pcm.hasSpeech(quiet(2000)))
        assertNull(Pcm.speechRange(ShortArray(0)))
    }

    @Test fun speechIsFoundBetweenSilence() {
        val clip = quiet(1000) + tone(1000, 4000) + quiet(1000)
        val range = assertNotNull(Pcm.speechRange(clip))
        // starts near 1.0 s and ends near 2.0 s (frame granularity: 20 ms)
        assertTrue(range.first in 15_000..17_000, "start ${range.first}")
        assertTrue(range.last in 31_000..33_000, "end ${range.last}")
    }

    @Test fun clipThatIsAllSpeechStillCounts() {
        assertTrue(Pcm.hasSpeech(tone(1500, 5000)))
    }

    @Test fun whisperQuietSpeechIsStillSpeech() {
        assertTrue(Pcm.hasSpeech(quiet(1000, 15) + tone(800, 500) + quiet(1000, 15)))
    }

    @Test fun shortClickIsNotSpeech() {
        assertFalse(Pcm.hasSpeech(quiet(1000) + tone(40, 8000) + quiet(1000)))
    }

    @Test fun trimKeepsPaddingAroundSpeech() {
        val clip = quiet(2000) + tone(1000, 4000) + quiet(2000)
        val trimmed = Pcm.trim(clip, padMs = 250)
        val ms = Pcm.durationMs(trimmed.size)
        assertTrue(ms in 1400..1600, "trimmed to $ms ms")
    }

    @Test fun trimLeavesSilenceUntouched() {
        val s = quiet(1000)
        assertEquals(s.size, Pcm.trim(s).size)
    }

    @Test fun normalizeBoostsQuietAudioButNotBeyondTheCap() {
        val soft = tone(500, 2000)
        val boosted = Pcm.normalize(soft, targetPeak = 0.8, maxGainDb = 24.0)
        val peak = Pcm.peak(boosted)
        assertTrue(peak in 20_000..26_300, "peak $peak")
        // 24 dB is about 15.8x: a very quiet clip gets at most that
        assertTrue(Pcm.peak(Pcm.normalize(tone(500, 20))) <= 20 * 16)
    }

    @Test fun normalizeLeavesLoudAudioAndSilenceAlone() {
        val loud = tone(500, 30_000)
        assertTrue(loud === Pcm.normalize(loud))
        val zero = ShortArray(100)
        assertTrue(zero === Pcm.normalize(zero))
    }

    @Test fun normalizeNeverOverflows() {
        val boosted = Pcm.normalize(shortArrayOf(1000, -1000, 100), targetPeak = 1.0, maxGainDb = 40.0)
        assertTrue(boosted.all { it in Short.MIN_VALUE..Short.MAX_VALUE })
    }

    @Test fun levelMeterIsMonotonicAndBounded() {
        assertEquals(0f, Pcm.level(10.0))
        assertEquals(1f, Pcm.level(100_000.0))
        assertTrue(Pcm.level(500.0) < Pcm.level(1500.0))
    }

    @Test fun wavHeaderIsValid() {
        val wav = Wav.encode(shortArrayOf(1, -2, 3))
        assertEquals(44 + 6, wav.size)
        assertEquals("RIFF", wav.decodeToString(0, 4))
        assertEquals("WAVE", wav.decodeToString(8, 12))
        assertEquals("fmt ", wav.decodeToString(12, 16))
        assertEquals("data", wav.decodeToString(36, 40))
        fun i32(at: Int) = (0..3).sumOf { (wav[at + it].toInt() and 0xFF) shl (8 * it) }
        fun i16(at: Int) = (0..1).sumOf { (wav[at + it].toInt() and 0xFF) shl (8 * it) }
        assertEquals(36 + 6, i32(4))
        assertEquals(1, i16(20)) // PCM
        assertEquals(1, i16(22)) // mono
        assertEquals(16_000, i32(24))
        assertEquals(32_000, i32(28))
        assertEquals(16, i16(34))
        assertEquals(6, i32(40))
        // samples are little-endian two's complement
        assertEquals(1, i16(44))
        assertEquals(0xFFFE, i16(46))
    }

    // ---- endpointing -------------------------------------------------------------------------

    private fun run(e: Endpointer, pcm: ShortArray): Int? {
        var at = 0
        while (at + Pcm.FRAME_SAMPLES <= pcm.size) {
            val frame = pcm.copyOfRange(at, at + Pcm.FRAME_SAMPLES)
            at += Pcm.FRAME_SAMPLES
            if (e.feed(frame, frame.size)) return Pcm.durationMs(at).toInt()
        }
        return null
    }

    @Test fun stopsAfterSilenceFollowingSpeech() {
        val e = Endpointer(silenceMs = 1500)
        val stopAt = run(e, quiet(500) + tone(1500, 4000) + quiet(3000))
        assertTrue(e.speechHeard)
        assertTrue(stopAt != null && stopAt in 3400..3600, "stopped at $stopAt")
    }

    @Test fun doesNotStopWhileSpeaking() {
        val e = Endpointer(silenceMs = 1500)
        assertNull(run(e, tone(5000, 4000)))
    }

    @Test fun shortPausesDoNotStop() {
        val e = Endpointer(silenceMs = 1500)
        assertNull(run(e, tone(1000, 4000) + quiet(800) + tone(1000, 4000) + quiet(800)))
    }

    @Test fun givesUpWhenNobodySpeaks() {
        val e = Endpointer(silenceMs = 1500, noSpeechMs = 4000)
        val stopAt = run(e, quiet(10_000))
        assertFalse(e.speechHeard)
        assertTrue(stopAt != null && stopAt in 3900..4100, "stopped at $stopAt")
    }

    @Test fun autoStopOffNeverStops() {
        val e = Endpointer(silenceMs = 0)
        assertNull(run(e, tone(500, 4000) + quiet(20_000)))
    }
}
