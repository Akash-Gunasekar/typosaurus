package com.example.aikeyboard.desktop

import com.example.aikeyboard.core.dictation.Pcm
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.awt.Robot
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.StringSelection
import java.awt.event.KeyEvent
import java.util.concurrent.TimeUnit
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.DataLine
import javax.sound.sampled.TargetDataLine

/** Where speech comes from. Frames are 16 kHz mono 16-bit samples; the callback runs on the capture thread. */
interface MicSource {
    /** False when no microphone is available or access was refused. */
    fun start(onFrame: (ShortArray, Int) -> Unit): Boolean
    fun stop()
}

/** Where the finished text goes. */
interface TextOutput {
    /** Type [text] into the focused app. */
    suspend fun paste(text: String)

    /** The text currently selected in the focused app, or null. */
    suspend fun copySelection(): String?
}

/**
 * A made-up "voice" (a pulsing tone) for demos and tests on machines without a microphone. Enabled with the
 * environment variable TYPOSAURUS_DEMO_MIC=1.
 */
class DemoMic : MicSource {
    @Volatile private var running = false

    override fun start(onFrame: (ShortArray, Int) -> Unit): Boolean {
        running = true
        Thread({
            var t = 0L
            val frame = ShortArray(Pcm.FRAME_SAMPLES)
            while (running) {
                val loudness = 0.35 + 0.65 * kotlin.math.abs(kotlin.math.sin(t / 9.0)) * (0.6 + 0.4 * kotlin.math.sin(t / 3.1))
                for (i in frame.indices) frame[i] = (4500 * loudness * kotlin.math.sin(2 * Math.PI * 190 * (t * frame.size + i) / Pcm.SAMPLE_RATE)).toInt().toShort()
                onFrame(frame, frame.size)
                t++
                Thread.sleep(20)
            }
        }, "typosaurus-demo-mic").apply { isDaemon = true; start() }
        return true
    }

    override fun stop() { running = false }
}

/** The microphone through javax.sound (macOS asks for permission the first time). */
class JavaSoundMic : MicSource {
    private var line: TargetDataLine? = null
    private var thread: Thread? = null
    @Volatile private var running = false

    override fun start(onFrame: (ShortArray, Int) -> Unit): Boolean {
        stop()
        val format = AudioFormat(Pcm.SAMPLE_RATE.toFloat(), 16, 1, true, false)
        val l = try {
            AudioSystem.getLine(DataLine.Info(TargetDataLine::class.java, format)) as TargetDataLine
        } catch (e: Exception) {
            return false
        }
        try {
            l.open(format, Pcm.SAMPLE_RATE) // about half a second of buffer
            l.start()
        } catch (e: Exception) {
            runCatching { l.close() }
            return false
        }
        line = l
        running = true
        thread = Thread({
            val bytes = ByteArray(Pcm.FRAME_SAMPLES * 2)
            val samples = ShortArray(Pcm.FRAME_SAMPLES)
            while (running) {
                val read = l.read(bytes, 0, bytes.size)
                if (read <= 0) continue
                val n = read / 2
                for (i in 0 until n) samples[i] = ((bytes[2 * i + 1].toInt() shl 8) or (bytes[2 * i].toInt() and 0xFF)).toShort()
                onFrame(samples, n)
            }
        }, "typosaurus-mic").apply { isDaemon = true; start() }
        return true
    }

    override fun stop() {
        running = false
        line?.let { runCatching { it.stop(); it.close() } }
        line = null
        thread = null
    }
}

/**
 * Types by pasting: the text goes on the clipboard, Cmd/Ctrl+V is sent, and the previous clipboard text is put
 * back. Needs the "Accessibility" permission on macOS.
 */
class ClipboardOutput : TextOutput {
    private val clipboard get() = Toolkit.getDefaultToolkit().systemClipboard
    private val shortcutKey = if (Platform.isMac) KeyEvent.VK_META else KeyEvent.VK_CONTROL

    private fun previousText(): String? =
        runCatching { if (clipboard.isDataFlavorAvailable(DataFlavor.stringFlavor)) clipboard.getData(DataFlavor.stringFlavor) as String else null }.getOrNull()

    private fun restore(previous: String?) {
        if (previous != null) runCatching { clipboard.setContents(StringSelection(previous), null) }
    }

    private fun chord(letter: Int) {
        val robot = Robot().apply { autoDelay = 8 }
        robot.keyPress(shortcutKey)
        robot.keyPress(letter)
        robot.keyRelease(letter)
        robot.keyRelease(shortcutKey)
    }

    override suspend fun paste(text: String) = withContext(Dispatchers.IO) {
        val previous = previousText()
        clipboard.setContents(StringSelection(text), null)
        delay(40)
        chord(KeyEvent.VK_V)
        delay(250) // the target app reads the clipboard asynchronously
        restore(previous)
    }

    override suspend fun copySelection(): String? = withContext(Dispatchers.IO) {
        val previous = previousText()
        val marker = "\u0000typosaurus-${System.nanoTime()}"
        clipboard.setContents(StringSelection(marker), null)
        delay(30)
        chord(KeyEvent.VK_C)
        var copied: String? = null
        for (attempt in 0 until 10) {
            delay(40)
            val now = previousText()
            if (now != null && now != marker) { copied = now; break }
        }
        restore(previous)
        copied?.takeIf { it.isNotBlank() }
    }
}

/** Which app is in front, so the style can follow (casual in Messages, formal in Mail). macOS only. */
object FrontApp {
    suspend fun bundleId(): String? {
        if (!Platform.isMac) return null
        return withContext(Dispatchers.IO) {
            runCatching {
                val p = ProcessBuilder(
                    "/usr/bin/osascript", "-e",
                    "tell application \"System Events\" to get bundle identifier of first application process whose frontmost is true",
                ).start()
                val out = p.inputStream.bufferedReader().readText().trim()
                if (p.waitFor(2, TimeUnit.SECONDS) && p.exitValue() == 0) out.takeIf { it.isNotBlank() } else { p.destroyForcibly(); null }
            }.getOrNull()
        }
    }
}

/** Shortcuts to the macOS privacy panes the hotkey and paste need. */
object MacPermissions {
    private fun open(pane: String) {
        if (Platform.isMac) runCatching { ProcessBuilder("/usr/bin/open", "x-apple.systempreferences:com.apple.preference.security?$pane").start() }
    }

    fun openInputMonitoring() = open("Privacy_ListenEvent")
    fun openAccessibility() = open("Privacy_Accessibility")
    fun openMicrophone() = open("Privacy_Microphone")
}
