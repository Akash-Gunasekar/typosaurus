package com.example.aikeyboard.desktop

import com.example.aikeyboard.core.provider.HttpEngine
import com.example.aikeyboard.core.provider.LlmException
import com.example.aikeyboard.core.provider.OpenAiTranscriber
import com.example.aikeyboard.core.provider.Transcriber
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Speech recognition on this computer: the installer ships whisper.cpp's `whisper-server` and the Whisper "base"
 * model (see docs/local-speech-to-text.md). This starts the server on a private loopback port when it is first
 * needed, reuses one that is already answering there (for example left over after the app was force-closed), and
 * stops it when the app quits. Audio never leaves the computer and no API key is needed.
 */
class LocalSpeech(
    /** Folder holding whisper-server(.exe), its libraries and [MODEL_FILE]; null when this build has none. */
    private val dir: File? = bundledDir(),
    val port: Int = DEFAULT_PORT,
    private val threads: Int = defaultThreads(),
    private val logFile: File? = null,
    private val isServing: (String) -> Boolean = ::answers,
    private val launch: (List<String>, File, File?) -> Process = ::startProcess,
) {
    val baseUrl: String get() = "http://127.0.0.1:$port/v1"

    private val exe: File? get() = dir?.let { d -> listOf("whisper-server.exe", "whisper-server").map { File(d, it) }.firstOrNull { it.isFile } }
    private val model: File? get() = dir?.let { File(it, MODEL_FILE) }?.takeIf { it.isFile }

    /** True when this copy of the app has the built-in speech engine. */
    val available: Boolean get() = exe != null && model != null

    private val lock = Mutex()
    @Volatile private var process: Process? = null

    /** The command that starts the server; settings tuned for a fast reply on an ordinary laptop CPU. */
    internal fun command(): List<String>? {
        val server = exe ?: return null
        val weights = model ?: return null
        return listOf(
            server.path, "--host", "127.0.0.1", "--port", port.toString(),
            "--inference-path", "/v1/audio/transcriptions",
            "-m", weights.path, "-l", "auto", "-t", threads.toString(),
            "-bs", "1", "-bo", "1", // greedy decoding: much faster, same text for dictation
        )
    }

    /** Starts the server if nothing answers on [port] yet, and waits until it does. */
    suspend fun ensureRunning(timeoutMs: Long = 20_000) = lock.withLock {
        val root = "http://127.0.0.1:$port/"
        if (withContext(Dispatchers.IO) { isServing(root) }) return@withLock
        val cmd = command() ?: throw LlmException(LlmException.Kind.Config, "This copy of Typosaurus has no built-in speech engine. Pick another transcription provider in Settings.")
        if (process?.isAlive != true) {
            process = withContext(Dispatchers.IO) { launch(cmd, dir!!, logFile) }
        }
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (process?.isAlive == false) {
                throw LlmException(LlmException.Kind.Server, "The built-in speech engine stopped while starting${logFile?.let { " (see ${it.path})" }.orEmpty()}.")
            }
            if (withContext(Dispatchers.IO) { isServing(root) }) return@withLock
            delay(200)
        }
        throw LlmException(LlmException.Kind.Timeout, "The built-in speech engine took too long to start.")
    }

    /** A Whisper-compatible client for the local server, starting it first when needed. */
    fun transcriber(http: HttpEngine): Transcriber {
        val client = OpenAiTranscriber(baseUrl, { null }, "whisper-1", http)
        return object : Transcriber {
            override suspend fun transcribe(audio: ByteArray, language: String?, prompt: String?): String {
                ensureRunning()
                return client.transcribe(audio, language, prompt)
            }
        }
    }

    /** Stops the server this app started (one it found already running is left alone). */
    fun stop() {
        process?.let { p ->
            p.destroy()
            if (!p.waitFor(2, java.util.concurrent.TimeUnit.SECONDS)) p.destroyForcibly()
        }
        process = null
    }

    companion object {
        const val DEFAULT_PORT = 8178
        const val MODEL_FILE = "ggml-base.bin"

        /** `<app>/app/resources/whisper` in an installed copy; TYPOSAURUS_WHISPER_DIR overrides it (development). */
        fun bundledDir(): File? =
            (System.getenv("TYPOSAURUS_WHISPER_DIR")?.let(::File)
                ?: System.getProperty("compose.application.resources.dir")?.let { File(it, "whisper") })
                ?.takeIf { it.isDirectory }

        /** Four threads were fastest on a 12-thread laptop (more threads land on slow efficiency cores). */
        fun defaultThreads(cores: Int = Runtime.getRuntime().availableProcessors()): Int = (cores / 2).coerceIn(1, 4)

        private fun answers(url: String): Boolean = runCatching {
            val c = URL(url).openConnection() as HttpURLConnection
            c.connectTimeout = 300
            c.readTimeout = 1000
            try { c.responseCode in 200..499 } finally { c.disconnect() }
        }.getOrDefault(false)

        private fun startProcess(cmd: List<String>, workDir: File, log: File?): Process =
            ProcessBuilder(cmd).directory(workDir).redirectErrorStream(true).apply {
                if (log != null) { log.parentFile?.mkdirs(); redirectOutput(log) } else redirectOutput(ProcessBuilder.Redirect.DISCARD)
            }.start()
    }
}
