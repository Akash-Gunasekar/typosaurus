package com.example.aikeyboard.desktop

import com.example.aikeyboard.core.provider.FilePart
import com.example.aikeyboard.core.provider.HttpEngine
import com.example.aikeyboard.core.provider.LlmException
import com.example.aikeyboard.core.provider.ProviderRegistry
import com.example.aikeyboard.core.provider.Transcriber
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString
import java.io.File
import java.net.ServerSocket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private val json = Json { ignoreUnknownKeys = true }

/** The "text" field of a JSON answer, or null when [body] is not that. */
internal fun jsonText(body: String): String? =
    runCatching { json.parseToJsonElement(body.trim()).jsonObject["text"]?.jsonPrimitive?.contentOrNull }.getOrNull()

/** Whistle sometimes closes with a stray quote; drop one that has no partner. */
internal fun tidyTranscript(text: String): String {
    var t = text.trim()
    if (t.endsWith('"') && t.count { it == '"' } % 2 == 1) t = t.dropLast(1).trim()
    return t
}

private fun freePort(): Int = ServerSocket(0).use { it.localPort }

private fun notReady(m: SpeechModel) =
    LlmException(LlmException.Kind.Config, "${m.name} isn't installed yet — open Typosaurus › Speech to finish the download")

/**
 * A local program that loads a model once and then answers many requests (whisper.cpp's server, sherpa-onnx's
 * WebSocket server). Started on first use, restarted when the model changes or the program has died.
 */
private class LocalServer(private val name: String) {
    private val lock = Mutex()
    private var process: Process? = null
    private var key: String? = null
    var port: Int = 0
        private set

    suspend fun ensure(key: String, command: (port: Int) -> List<String>, ready: suspend (port: Int) -> Boolean): Int = lock.withLock {
        process?.takeIf { it.isAlive && this.key == key }?.let { return port }
        stopLocked()
        val p = freePort()
        val started = withContext(Dispatchers.IO) {
            // sherpa-onnx writes a log.txt into its working folder; keep that out of the install and the project folders.
            ProcessBuilder(command(p)).directory(File(System.getProperty("java.io.tmpdir"))).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start()
        }
        process = started; this.key = key; port = p
        // Loading a big model takes a while on a slow disk; give it up to two minutes.
        repeat(240) {
            if (!started.isAlive) { stopLocked(); throw LlmException(LlmException.Kind.Unknown, "$name stopped while loading the model") }
            if (runCatching { ready(p) }.getOrDefault(false)) return p
            delay(500)
        }
        stopLocked()
        throw LlmException(LlmException.Kind.Timeout, "$name took too long to load the model")
    }

    private fun stopLocked() {
        runCatching { process?.destroyForcibly() }
        process = null; key = null
    }

    fun stop() { runCatching { process?.destroyForcibly() }; process = null; key = null }
}

/** Whisper models through whisper.cpp's `whisper-server`, which keeps the model in memory between recordings. */
class WhisperCppTranscriber(private val installer: ModelInstaller, private val http: OkHttpClient) {
    private val server = LocalServer("whisper.cpp")
    // 4 threads: more were slower in benchmarks (they land on efficiency cores and everyone waits for the slowest).
    private val threads = LocalSpeech.defaultThreads()

    suspend fun transcribe(m: SpeechModel, wav: ByteArray, language: String?, prompt: String?): String {
        val exe = installer.exe(SpeechCatalog.whisperCpp) ?: throw notReady(m)
        val model = File(installer.modelDir(m), m.files.first().path).takeIf { it.isFile } ?: throw notReady(m)
        val port = server.ensure(
            m.id,
            { p -> listOf(exe.path, "-m", model.path, "--host", "127.0.0.1", "--port", "$p", "-t", "$threads", "-l", if (m.englishOnly) "en" else "auto") },
            { p -> withContext(Dispatchers.IO) { http.newCall(Request.Builder().url("http://127.0.0.1:$p/").build()).execute().use { it.code < 500 } } },
        )
        val form = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("file", "speech.wav", wav.toRequestBody("audio/wav".toMediaType()))
            .addFormDataPart("response_format", "json")
            .addFormDataPart("temperature", "0")
            .apply {
                WhisperSpeed.requestFields(wav).forEach { (k, v) -> addFormDataPart(k, v) }
                language?.takeIf { it.isNotBlank() && !m.englishOnly }?.let { addFormDataPart("language", it) }
                prompt?.takeIf { it.isNotBlank() }?.let { addFormDataPart("prompt", it) }
            }.build()
        val body = withContext(Dispatchers.IO) {
            http.newCall(Request.Builder().url("http://127.0.0.1:$port/inference").post(form).build()).execute().use { r ->
                if (!r.isSuccessful) throw LlmException(LlmException.Kind.Server, "whisper.cpp answered ${r.code}")
                r.body?.string().orEmpty()
            }
        }
        return jsonText(body)?.trim() ?: throw LlmException(LlmException.Kind.Server, "Unreadable answer from whisper.cpp")
    }

    fun stop() = server.stop()
}

/**
 * Parakeet and Moonshine through sherpa-onnx's WebSocket server. Each recording is sent as one binary message
 * (sample rate and byte count as little-endian ints, then float samples) and the server answers with JSON.
 */
class SherpaTranscriber(private val installer: ModelInstaller, private val http: OkHttpClient) {
    private val server = LocalServer("sherpa-onnx")
    private val threads = Runtime.getRuntime().availableProcessors().coerceIn(2, 8)

    private fun modelArgs(m: SpeechModel, dir: File): List<String> {
        fun f(name: String) = File(dir, name).path
        return when {
            m.id.startsWith("parakeet") -> listOf(
                "--encoder=${f("encoder.int8.onnx")}", "--decoder=${f("decoder.int8.onnx")}", "--joiner=${f("joiner.int8.onnx")}",
                "--tokens=${f("tokens.txt")}", "--model-type=nemo_transducer",
            )
            else -> listOf(
                "--moonshine-preprocessor=${f("preprocess.onnx")}", "--moonshine-encoder=${f("encode.int8.onnx")}",
                "--moonshine-uncached-decoder=${f("uncached_decode.int8.onnx")}", "--moonshine-cached-decoder=${f("cached_decode.int8.onnx")}",
                "--tokens=${f("tokens.txt")}",
            )
        }
    }

    suspend fun transcribe(m: SpeechModel, wav: ByteArray): String {
        val offline = installer.exe(SpeechCatalog.sherpa) ?: throw notReady(m)
        val exe = File(offline.parentFile, "sherpa-onnx-offline-websocket-server.exe").takeIf { it.isFile } ?: throw notReady(m)
        val dir = installer.modelDir(m)
        val port = server.ensure(
            m.id,
            { p -> listOf(exe.path, "--port=$p", "--num-threads=$threads") + modelArgs(m, dir) },
            { p -> withContext(Dispatchers.IO) { runCatching { ServerSocketProbe.open(p) }.getOrDefault(false) } },
        )
        val answer = send(port, floatPayload(wav))
        return jsonText(answer)?.trim() ?: throw LlmException(LlmException.Kind.Server, "Unreadable answer from sherpa-onnx")
    }

    private suspend fun send(port: Int, payload: ByteString): String = suspendCancellableCoroutine { cont ->
        val ws = http.newWebSocket(
            Request.Builder().url("ws://127.0.0.1:$port").build(),
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) { webSocket.send(payload) }
                override fun onMessage(webSocket: WebSocket, text: String) {
                    webSocket.send("Done")
                    webSocket.close(1000, null)
                    if (cont.isActive) cont.resume(text)
                }
                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    if (cont.isActive) cont.resumeWithException(LlmException(LlmException.Kind.Network, "Couldn't reach sherpa-onnx", cause = t))
                }
            },
        )
        cont.invokeOnCancellation { ws.cancel() }
    }

    fun stop() = server.stop()

    companion object {
        /** 16-bit PCM WAV (44-byte header, as [com.example.aikeyboard.core.dictation.Wav] writes) to sherpa's message. */
        internal fun floatPayload(wav: ByteArray): ByteString {
            val pcm = ByteBuffer.wrap(wav, 44, wav.size - 44).order(ByteOrder.LITTLE_ENDIAN)
            val n = (wav.size - 44) / 2
            val out = ByteBuffer.allocate(8 + n * 4).order(ByteOrder.LITTLE_ENDIAN)
            out.putInt(16_000).putInt(n * 4)
            repeat(n) { out.putFloat(pcm.getShort() / 32768f) }
            return out.array().toByteString()
        }
    }
}

internal object ServerSocketProbe {
    fun open(port: Int): Boolean = java.net.Socket().use { s ->
        s.connect(java.net.InetSocketAddress("127.0.0.1", port), 300); true
    }
}

/** Whistle on the Cactus engine: a small model, so it is simply run once per recording. */
class WhistleTranscriber(private val installer: ModelInstaller) {
    suspend fun transcribe(m: SpeechModel, wav: ByteArray): String {
        val exe = installer.exe(SpeechCatalog.cactus) ?: throw notReady(m)
        val model = File(installer.modelDir(m), "whistle.cact").takeIf { it.isFile } ?: throw notReady(m)
        val out = runWithWav(wav) { file -> listOf(exe.path, "--model", model.path, "--audio", file.path) }
        val line = out.lines().lastOrNull { it.trimStart().startsWith("{") && "\"text\"" in it }
            ?: throw LlmException(LlmException.Kind.Server, "Whistle didn't return text")
        return tidyTranscript(jsonText(line).orEmpty())
    }
}

/** Writes [wav] to a temporary file, runs the command and returns its output (deleting the file either way). */
private suspend fun runWithWav(wav: ByteArray, timeoutSec: Long = 120, command: (File) -> List<String>): String = withContext(Dispatchers.IO) {
    val file = File.createTempFile("typosaurus-", ".wav")
    try {
        file.writeBytes(wav)
        val p = ProcessBuilder(command(file)).redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader(Charsets.UTF_8).readText()
        if (!p.waitFor(timeoutSec, TimeUnit.SECONDS)) { p.destroyForcibly(); throw LlmException(LlmException.Kind.Timeout, "Timed out") }
        out
    } finally {
        file.delete()
    }
}

/**
 * Windows' own recogniser (System.Speech, in every Windows 10 and 11). It reads the recording from a temporary WAV
 * file in its own long-lived PowerShell, so it never holds up the shell that reads text boxes.
 */
class WindowsSpeech(private val shell: ShellRunner = PowerShellSession(setup = script, timeoutMs = 120_000)) {
    suspend fun transcribe(wav: ByteArray, language: String?): String {
        val file = withContext(Dispatchers.IO) { File.createTempFile("typosaurus-", ".wav").apply { writeBytes(wav) } }
        try {
            val answer = shell.run("TypoListen '${file.path.replace("'", "''")}' '${language.orEmpty().take(8)}'")
                ?: throw LlmException(LlmException.Kind.Unknown, "Windows speech recognition didn't answer")
            return when (answer.firstOrNull()) {
                'T' -> decode(answer.drop(1))
                'N' -> throw LlmException(LlmException.Kind.Config, "No speech language is installed in Windows — add one in Settings › Time & language › Speech, or pick another model")
                else -> throw LlmException(LlmException.Kind.Unknown, "Windows speech recognition failed: ${decode(answer.drop(1))}")
            }
        } finally {
            withContext(Dispatchers.IO) { file.delete() }
        }
    }

    /** The recognisers installed in Windows, e.g. "English (United Kingdom)"; empty when there are none or this isn't Windows. */
    suspend fun languages(): List<String> =
        shell.run("TypoSpeechLanguages")?.let(::decode)?.split('|')?.filter { it.isNotBlank() }.orEmpty()

    private fun decode(b64: String) = runCatching { String(Base64.getDecoder().decode(b64), Charsets.UTF_8) }.getOrDefault("")

    companion object {
        val script = """
            ${'$'}ErrorActionPreference = 'Stop'
            [Console]::OutputEncoding = [System.Text.Encoding]::UTF8
            Add-Type -AssemblyName System.Speech
            function TypoB64([string]${'$'}s) { [Convert]::ToBase64String([Text.Encoding]::UTF8.GetBytes(${'$'}s)) }
            ${'$'}script:typoEngine = ${'$'}null
            ${'$'}script:typoCulture = ''
            function TypoSpeechLanguages {
                try { TypoB64 ((([System.Speech.Recognition.SpeechRecognitionEngine]::InstalledRecognizers()) | ForEach-Object { ${'$'}_.Culture.DisplayName }) -join '|') } catch { TypoB64 '' }
            }
            # T<Base64 text>, N = no recogniser installed, E<Base64 message>
            function TypoListen([string]${'$'}path, [string]${'$'}lang) {
                try {
                    ${'$'}all = [System.Speech.Recognition.SpeechRecognitionEngine]::InstalledRecognizers()
                    if (${'$'}all.Count -eq 0) { return 'N' }
                    ${'$'}pick = ${'$'}all | Where-Object { ${'$'}lang -ne '' -and ${'$'}_.Culture.TwoLetterISOLanguageName -eq ${'$'}lang } | Select-Object -First 1
                    if (-not ${'$'}pick) { ${'$'}pick = ${'$'}all | Where-Object { ${'$'}_.Culture.Name -eq [Globalization.CultureInfo]::CurrentUICulture.Name } | Select-Object -First 1 }
                    if (-not ${'$'}pick) { ${'$'}pick = ${'$'}all[0] }
                    if (${'$'}script:typoEngine -eq ${'$'}null -or ${'$'}script:typoCulture -ne ${'$'}pick.Culture.Name) {
                        if (${'$'}script:typoEngine -ne ${'$'}null) { ${'$'}script:typoEngine.Dispose() }
                        ${'$'}script:typoEngine = New-Object System.Speech.Recognition.SpeechRecognitionEngine(${'$'}pick)
                        ${'$'}script:typoEngine.LoadGrammar((New-Object System.Speech.Recognition.DictationGrammar))
                        ${'$'}script:typoCulture = ${'$'}pick.Culture.Name
                    }
                    ${'$'}e = ${'$'}script:typoEngine
                    ${'$'}e.SetInputToWaveFile(${'$'}path)
                    ${'$'}words = New-Object System.Collections.Generic.List[string]
                    while (${'$'}r = ${'$'}e.Recognize()) { ${'$'}words.Add(${'$'}r.Text) }
                    ${'$'}e.SetInputToNull()
                    'T' + (TypoB64 (${'$'}words -join ' '))
                } catch { 'E' + (TypoB64 ${'$'}_.Exception.Message) }
            }
        """.trimIndent()
    }
}

/** Fish Audio's speech-to-text API. The model is chosen with a header, not a form field. */
class FishTranscriber(private val keys: KeyStore, private val http: HttpEngine, private val model: String) : Transcriber {
    override suspend fun transcribe(audio: ByteArray, language: String?, prompt: String?): String {
        val key = keys.get("fish") ?: throw LlmException(LlmException.Kind.Config, "Add your Fish Audio API key in Typosaurus › Speech")
        val fields = buildMap {
            put("ignore_timestamps", "true")
            put("diarize", "false")
            put("tag_audio_events", "false")
            language?.takeIf { it.isNotBlank() }?.let { put("language", it) }
        }
        val body = http.upload("https://api.fish.audio/v1/asr", mapOf("Authorization" to "Bearer $key", "model" to model), fields, FilePart("audio", "speech.wav", "audio/wav", audio))
        return jsonText(body)?.trim() ?: throw LlmException(LlmException.Kind.Server, "Unreadable response from Fish Audio")
    }
}

/**
 * The speech-to-text the user picked in Typosaurus › Speech, as one [Transcriber] for the dictation pipeline. Nothing
 * picked yet means the cloud provider that has a key, otherwise Windows speech. A local model that isn't installed
 * (or a local engine that fails) falls back to Windows speech, so dictation keeps working.
 */
class SpeechRouter(
    private val config: () -> DesktopConfig,
    private val installer: ModelInstaller,
    private val registry: ProviderRegistry,
    private val keys: KeyStore,
    private val http: HttpEngine,
    private val windows: WindowsSpeech?,
    /** The engine that ships in the installer (null in a build without it). */
    private val builtIn: LocalSpeech? = null,
) : Transcriber {
    private val builtInClient by lazy { builtIn?.transcriber(http) }
    val hasBuiltIn: Boolean get() = builtIn?.available == true

    private val client = OkHttpClient.Builder().connectTimeout(5, TimeUnit.SECONDS).readTimeout(120, TimeUnit.SECONDS).build()
    private val whisper = WhisperCppTranscriber(installer, client)
    private val sherpa = SherpaTranscriber(installer, client)
    private val whistle = WhistleTranscriber(installer)

    /** The model in use: the user's choice, or the default described above. */
    suspend fun current(): SpeechModel {
        SpeechCatalog.find(config().speechModel)?.takeIf { it in SpeechCatalog.available(hasBuiltIn) }?.let { return it }
        // Nothing picked: the engine that came with the installer (unless it was switched off), else a cloud key, else Windows.
        if (hasBuiltIn && config().localSpeech) return SpeechCatalog.builtIn
        val d = config().app.dictation
        val cloud = SpeechCatalog.all.firstOrNull { it.cloudProvider == d.sttProviderId && (d.sttModel.isBlank() || it.cloudModel == d.sttModel) }
        if (cloud != null && !keys.get(d.sttProviderId).isNullOrBlank()) return cloud
        return if (windows != null) SpeechCatalog.windows else cloud ?: SpeechCatalog.all.first { it.kind == EngineKind.Cloud }
    }

    override suspend fun transcribe(audio: ByteArray, language: String?, prompt: String?): String {
        val m = current()
        if (m.isLocal && !installer.isInstalled(m) && windows != null) return windows.transcribe(audio, language)
        return try {
            run(m, audio, language, prompt)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if ((m.isLocal || m.kind == EngineKind.Bundled) && windows != null) windows.transcribe(audio, language) else throw e
        }
    }

    private suspend fun run(m: SpeechModel, audio: ByteArray, language: String?, prompt: String?): String = when (m.kind) {
        EngineKind.Windows -> windows?.transcribe(audio, language) ?: throw LlmException(LlmException.Kind.Config, "Windows speech recognition is only on Windows")
        EngineKind.Bundled -> builtInClient?.transcribe(audio, language, prompt) ?: throw LlmException(LlmException.Kind.Config, "This copy of Typosaurus has no built-in speech engine — pick another model in Speech to text")
        EngineKind.WhisperCpp -> whisper.transcribe(m, audio, language, prompt)
        EngineKind.Sherpa -> sherpa.transcribe(m, audio)
        EngineKind.Whistle -> whistle.transcribe(m, audio)
        EngineKind.Cloud -> when (m.cloudProvider) {
            "fish" -> FishTranscriber(keys, http, m.cloudModel).transcribe(audio, language, prompt)
            else -> registry.transcriber(m.cloudProvider!!, m.cloudModel).transcribe(audio, language, prompt)
        }
    }

    /** Loads a local model in the background right after it is picked, so the first recording isn't slow. */
    suspend fun warmUp() {
        val m = current()
        if (m.kind == EngineKind.Bundled) { runCatching { builtIn?.ensureRunning() }; return }
        if (!m.isLocal || !installer.isInstalled(m)) return
        runCatching { run(m, silence, null, null) }
    }

    fun stop() { whisper.stop(); sherpa.stop(); builtIn?.stop() }

    private val silence: ByteArray = com.example.aikeyboard.core.dictation.Wav.encode(ShortArray(16_000))
}
