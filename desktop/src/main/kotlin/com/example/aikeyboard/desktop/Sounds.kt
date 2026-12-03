package com.example.aikeyboard.desktop

import java.util.concurrent.Executors
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.LineEvent
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin

/** The moments that make a sound. */
enum class Cue {
    /** Listening has started. */
    Start,
    /** Listening has ended (you let go, tapped Insert, or cancelled). */
    Stop,
    /** The text was typed into the app. */
    Inserted,
    /** A correction of yours was added to the dictionary. */
    Learned,
    /** Something went wrong. */
    Error,
}

/**
 * The cues are made up in code (soft sine tones with a smooth start and end), so there are no audio files to
 * ship and nothing to click or pop: every cue starts and ends at silence.
 */
object Tones {
    const val RATE = 44_100

    private class Note(val hz: Double, val ms: Int, val gain: Double, val endHz: Double = hz, val delayMs: Int = 0)

    private val notes: Map<Cue, List<Note>> = mapOf(
        // a quick rising "blip": ready
        Cue.Start to listOf(Note(659.25, 60, 0.22), Note(880.0, 90, 0.22, delayMs = 45)),
        // the same two notes falling: done listening
        Cue.Stop to listOf(Note(880.0, 70, 0.20), Note(659.25, 110, 0.20, delayMs = 60)),
        // a rising "bubble pop": the text arrived
        Cue.Inserted to listOf(Note(620.0, 95, 0.26, endHz = 1180.0), Note(1568.0, 60, 0.10, delayMs = 60)),
        // a little sparkle: learned something
        Cue.Learned to listOf(Note(1046.5, 90, 0.20), Note(1318.5, 90, 0.20, delayMs = 60), Note(1568.0, 150, 0.20, delayMs = 120)),
        // two low notes falling
        Cue.Error to listOf(Note(330.0, 100, 0.22), Note(262.0, 160, 0.22, delayMs = 110)),
    )

    fun durationMs(cue: Cue): Int = notes.getValue(cue).maxOf { it.delayMs + it.ms }

    /** 16-bit mono samples at [RATE]. */
    fun synthesize(cue: Cue): ShortArray {
        val list = notes.getValue(cue)
        val out = DoubleArray(durationMs(cue) * RATE / 1000)
        for (n in list) {
            val start = n.delayMs * RATE / 1000
            val len = n.ms * RATE / 1000
            var phase = 0.0
            for (i in 0 until len) {
                val t = i.toDouble() / len
                phase += 2 * PI * (n.hz + (n.endHz - n.hz) * t) / RATE
                val attack = minOf(1.0, i / (0.006 * RATE)) // 6 ms fade in
                val release = minOf(1.0, (len - i) / (0.012 * RATE)) // 12 ms fade out
                val body = exp(-4.0 * t) * (1 - t.pow(6))
                out[start + i] += sin(phase) * n.gain * attack * release * body.coerceAtLeast(0.0)
            }
        }
        val peak = out.maxOf { abs(it) }
        val scale = if (peak > 0.9) 0.9 / peak else 1.0
        return ShortArray(out.size) { (out[it] * scale * Short.MAX_VALUE).toInt().coerceIn(-32767, 32767).toShort() }
    }
}

fun interface CuePlayer {
    fun play(cue: Cue)
}

/** Plays the cues through the default speakers, quietly in the background. No audio device simply means silence. */
class JavaSoundCues : CuePlayer {
    private val format = AudioFormat(Tones.RATE.toFloat(), 16, 1, true, false)
    private val data: Map<Cue, ByteArray> = Cue.entries.associateWith { cue ->
        val samples = Tones.synthesize(cue)
        ByteArray(samples.size * 2).also { bytes ->
            samples.forEachIndexed { i, s ->
                bytes[2 * i] = (s.toInt() and 0xFF).toByte()
                bytes[2 * i + 1] = (s.toInt() shr 8).toByte()
            }
        }
    }
    private val executor = Executors.newSingleThreadExecutor { r -> Thread(r, "typosaurus-cues").apply { isDaemon = true } }

    override fun play(cue: Cue) {
        val bytes = data[cue] ?: return
        executor.execute {
            try {
                val clip = AudioSystem.getClip()
                clip.open(format, bytes, 0, bytes.size)
                clip.addLineListener { if (it.type == LineEvent.Type.STOP) clip.close() }
                clip.start()
            } catch (_: Exception) {
                // no sound hardware or the device is busy: stay silent
            }
        }
    }
}
