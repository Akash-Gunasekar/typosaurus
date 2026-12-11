package com.example.aikeyboard.desktop

import com.example.aikeyboard.core.provider.LlmException
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LocalSpeechTest {
    private fun engineDir(withModel: Boolean = true): File = Files.createTempDirectory("typosaurus-whisper").toFile().apply {
        File(this, "whisper-server.exe").writeText("")
        if (withModel) File(this, LocalSpeech.MODEL_FILE).writeText("")
    }

    /** A fake process that is alive until destroyed. */
    private class FakeProcess : Process() {
        var alive = true
        override fun getOutputStream() = java.io.OutputStream.nullOutputStream()
        override fun getInputStream() = java.io.InputStream.nullInputStream()
        override fun getErrorStream() = java.io.InputStream.nullInputStream()
        override fun waitFor(): Int = 0
        override fun exitValue(): Int = 0
        override fun isAlive(): Boolean = alive
        override fun destroy() { alive = false }
    }

    @Test fun availableOnlyWithServerAndModel() {
        assertTrue(LocalSpeech(engineDir()).available)
        assertFalse(LocalSpeech(engineDir(withModel = false)).available)
        assertFalse(LocalSpeech(dir = null).available)
        assertNull(LocalSpeech(dir = null).command())
    }

    @Test fun commandListensOnlyOnThisComputerWithTheOpenAiPath() {
        val dir = engineDir()
        val cmd = LocalSpeech(dir, port = 8178, threads = 4).command()!!
        assertEquals(File(dir, "whisper-server.exe").path, cmd.first())
        fun arg(name: String) = cmd[cmd.indexOf(name) + 1]
        assertEquals("127.0.0.1", arg("--host"))
        assertEquals("8178", arg("--port"))
        assertEquals("/v1/audio/transcriptions", arg("--inference-path"))
        assertEquals(File(dir, LocalSpeech.MODEL_FILE).path, arg("-m"))
        assertEquals("auto", arg("-l"))
        assertEquals("4", arg("-t"))
        assertEquals("1", arg("-bs"))
        assertEquals("http://127.0.0.1:8178/v1", LocalSpeech(dir, port = 8178).baseUrl)
    }

    @Test fun reusesAServerThatIsAlreadyAnswering() = runBlocking {
        var launches = 0
        val speech = LocalSpeech(engineDir(), isServing = { true }, launch = { _, _, _ -> launches++; FakeProcess() })
        speech.ensureRunning()
        assertEquals(0, launches)
    }

    @Test fun startsTheServerOnceAndWaitsUntilItAnswers() = runBlocking {
        var launches = 0
        var checks = 0
        val process = FakeProcess()
        val speech = LocalSpeech(engineDir(), isServing = { checks++ >= 3 }, launch = { _, _, _ -> launches++; process })
        speech.ensureRunning()
        speech.ensureRunning()
        assertEquals(1, launches)
        speech.stop()
        assertFalse(process.alive)
    }

    @Test fun reportsAServerThatDiesWhileStarting() = runBlocking {
        val dead = FakeProcess().apply { alive = false }
        val speech = LocalSpeech(engineDir(), isServing = { false }, launch = { _, _, _ -> dead })
        val e = assertFailsWith<LlmException> { speech.ensureRunning(timeoutMs = 2_000) }
        assertEquals(LlmException.Kind.Server, e.kind)
    }

    @Test fun withoutAnEngineItAsksForAnotherProvider() = runBlocking {
        val e = assertFailsWith<LlmException> { LocalSpeech(dir = null, isServing = { false }).ensureRunning() }
        assertEquals(LlmException.Kind.Config, e.kind)
    }

    /** Real engine, run by hand: TYPOSAURUS_WHISPER_DIR=<engine folder> TYPOSAURUS_TEST_WAV=<16 kHz speech .wav>. */
    @Test fun theRealEngineTranscribesSpeech() = runBlocking {
        val dir = System.getenv("TYPOSAURUS_WHISPER_DIR")?.let(::File)
        val wav = System.getenv("TYPOSAURUS_TEST_WAV")?.let(::File)
        org.junit.Assume.assumeTrue(dir != null && wav != null && wav.isFile)
        val speech = LocalSpeech(dir, port = 8179)
        try {
            val text = speech.transcriber(com.example.aikeyboard.core.provider.OkHttpEngine()).transcribe(wav!!.readBytes(), null, null)
            assertTrue("report" in text.lowercase(), text)
        } finally {
            speech.stop()
        }
    }

    @Test fun usesAtMostFourThreads() {
        assertEquals(4, LocalSpeech.defaultThreads(12))
        assertEquals(4, LocalSpeech.defaultThreads(32))
        assertEquals(2, LocalSpeech.defaultThreads(4))
        assertEquals(1, LocalSpeech.defaultThreads(1))
    }
}

class NothingHeardTest {
    @Test fun aSilentMicrophoneIsCalledOut() {
        assertTrue("silent" in nothingHeardMessage(0.0))
        assertTrue("silent" in nothingHeardMessage(SILENT_MIC_RMS - 0.1))
    }

    @Test fun aQuietButWorkingMicrophoneGetsTheUsualHint() {
        assertEquals("Didn't catch that — hold the hotkey and speak.", nothingHeardMessage(400.0))
    }
}
