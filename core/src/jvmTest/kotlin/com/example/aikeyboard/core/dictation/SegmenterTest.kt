package com.example.aikeyboard.core.dictation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SegmenterTest {
    /** Feeds [pcm] in 20 ms frames; returns every segment emitted along the way. */
    private fun feedAll(s: Segmenter, pcm: ShortArray): List<ShortArray> {
        val out = mutableListOf<ShortArray>()
        var at = 0
        while (at + Pcm.FRAME_SAMPLES <= pcm.size) {
            s.feed(pcm.copyOfRange(at, at + Pcm.FRAME_SAMPLES), Pcm.FRAME_SAMPLES)?.let { out += it }
            at += Pcm.FRAME_SAMPLES
        }
        return out
    }

    @Test fun anUtteranceIsEmittedAfterAPause() {
        val s = Segmenter()
        val segs = feedAll(s, quiet(500) + tone(1500, 4000) + quiet(1000))
        assertEquals(1, segs.size)
        val ms = Pcm.durationMs(segs[0].size)
        assertTrue(ms in 1500..2400, "segment is $ms ms") // speech plus a little padding, no long silences
        assertNull(s.flush())
    }

    @Test fun twoUtterancesGiveTwoSegmentsInOrder() {
        val segs = feedAll(Segmenter(), tone(1000, 4000) + quiet(1000) + tone(800, 3000, hz = 400.0) + quiet(1000))
        assertEquals(2, segs.size)
        assertTrue(Pcm.peak(segs[0]) > Pcm.peak(segs[1]))
    }

    @Test fun aShortBreathDoesNotSplitASentence() {
        val segs = feedAll(Segmenter(), tone(1000, 4000) + quiet(400) + tone(1000, 4000) + quiet(1000))
        assertEquals(1, segs.size)
    }

    @Test fun theTailIsFlushedWhenRecordingEnds() {
        val s = Segmenter()
        assertTrue(feedAll(s, tone(1200, 4000)).isEmpty()) // still talking: no pause yet
        val tail = assertNotNull(s.flush())
        assertTrue(Pcm.hasSpeech(tail))
        assertNull(s.flush()) // nothing left
    }

    @Test fun silenceIsNeverUploadedAndMemoryStaysFlat() {
        val s = Segmenter()
        assertTrue(feedAll(s, quiet(60_000)).isEmpty())
        assertTrue(s.pendingMs <= 2_100, "buffered ${s.pendingMs} ms of silence")
        assertNull(s.flush())
    }

    @Test fun veryLongSpeechIsCutAtTheLimit() {
        val segs = feedAll(Segmenter(maxSegmentMs = 5_000), tone(12_000, 4000))
        assertEquals(2, segs.size)
        segs.forEach { assertTrue(Pcm.durationMs(it.size) <= 5_300) }
    }

    @Test fun theFirstWordAfterSilenceIsNotClipped() {
        val segs = feedAll(Segmenter(), quiet(5_000) + tone(1000, 4000) + quiet(1000))
        assertEquals(1, segs.size)
        assertTrue(Pcm.durationMs(segs[0].size) >= 1000)
    }

    @Test fun stockWhisperHallucinationsAreDroppedOnlyWhenShort() {
        assertTrue(Hallucinations.isNoise("Thanks for watching!", 1500))
        assertTrue(Hallucinations.isNoise("You", 1000))
        assertTrue(Hallucinations.isNoise("...", 1000))
        assertTrue(!Hallucinations.isNoise("Thanks for watching!", 6000))
        assertTrue(!Hallucinations.isNoise("Thank you.", 1200)) // people really say this
        assertTrue(!Hallucinations.isNoise("Meet me at five.", 1200))
    }
}
