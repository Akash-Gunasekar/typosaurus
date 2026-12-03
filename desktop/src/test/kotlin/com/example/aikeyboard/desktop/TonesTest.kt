package com.example.aikeyboard.desktop

import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class TonesTest {
    @Test fun everyCueHasASoundOfTheRightLength() {
        for (cue in Cue.entries) {
            val samples = Tones.synthesize(cue)
            assertEquals(Tones.durationMs(cue) * Tones.RATE / 1000, samples.size, cue.name)
            assertTrue(Tones.durationMs(cue) in 100..400, "${cue.name} lasts ${Tones.durationMs(cue)} ms")
        }
    }

    @Test fun cuesAreAudibleButQuiet() {
        for (cue in Cue.entries) {
            val s = Tones.synthesize(cue)
            val peak = s.maxOf { abs(it.toInt()) } / 32767.0
            val rms = sqrt(s.sumOf { it.toDouble() * it } / s.size) / 32767.0
            assertTrue(peak in 0.08..0.9, "${cue.name} peak $peak")
            assertTrue(rms > 0.02, "${cue.name} is too faint (rms $rms)")
        }
    }

    @Test fun cuesStartAndEndInSilenceSoTheyNeverClick() {
        for (cue in Cue.entries) {
            val s = Tones.synthesize(cue)
            assertTrue(abs(s.first().toInt()) < 400, "${cue.name} starts at ${s.first()}")
            assertTrue(s.takeLast(40).all { abs(it.toInt()) < 400 }, "${cue.name} ends abruptly")
            // no sudden jumps between neighbouring samples
            val biggestStep = s.toList().zipWithNext { a, b -> abs(a - b) }.max()
            assertTrue(biggestStep < 4_500, "${cue.name} jumps by $biggestStep")
        }
    }

    @Test fun eachCueSoundsDifferent() {
        val sounds = Cue.entries.map { Tones.synthesize(it).toList() }
        assertEquals(sounds.size, sounds.toSet().size)
        assertNotEquals(Tones.synthesize(Cue.Start).toList(), Tones.synthesize(Cue.Stop).toList())
    }

    @Test fun theStartBlipIsShortSoLittleSpeechIsMuted() {
        assertTrue(Tones.durationMs(Cue.Start) <= 150)
    }
}
