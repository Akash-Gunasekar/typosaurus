package com.example.aikeyboard.desktop

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream

/** How a speech model runs. */
enum class EngineKind { Windows, Cloud, WhisperCpp, Sherpa, Whistle, Bundled }

enum class Unpack { None, Zip, TarBz2 }

/** One file to fetch; [path] is where it goes inside the runtime's or model's folder. */
data class FileDownload(val url: String, val path: String, val sizeMb: Int, val unpack: Unpack = Unpack.None)

/** The program a local model runs on. Downloaded once and shared by every model that needs it. */
data class SpeechRuntime(val id: String, val name: String, val source: String, val license: String, val files: List<FileDownload>, val exe: String)

/** One choice in Settings › Speech: a Windows feature, a model that runs on this computer, or a cloud service. */
data class SpeechModel(
    val id: String,
    val kind: EngineKind,
    val name: String,
    val maker: String,
    val blurb: String,
    val languages: String,
    val englishOnly: Boolean = false,
    /** Where the model files come from, for the download confirmation ("Hugging Face", "GitHub"). */
    val source: String = "",
    val license: String = "",
    val runtime: SpeechRuntime? = null,
    val files: List<FileDownload> = emptyList(),
    /** Cloud models: the provider (its key lives in the key store under this id) and the model name it expects. */
    val cloudProvider: String? = null,
    val cloudModel: String = "",
    val tag: String? = null,
    /** Rough scores out of 5, for the bars on each card. */
    val accuracy: Int = 3,
    val speed: Int = 3,
) {
    val isLocal: Boolean get() = kind == EngineKind.WhisperCpp || kind == EngineKind.Sherpa || kind == EngineKind.Whistle
    val modelMb: Int get() = files.sumOf { it.sizeMb }
}

object SpeechCatalog {
    private const val HF = "https://huggingface.co"

    val whisperCpp = SpeechRuntime(
        "whisper.cpp", "whisper.cpp", "GitHub (ggml-org/whisper.cpp)", "MIT",
        listOf(FileDownload("https://github.com/ggml-org/whisper.cpp/releases/download/b5907/whisper-bin-x64.zip", "whisper-bin-x64.zip", 9, Unpack.Zip)),
        exe = "whisper-server.exe",
    )
    val sherpa = SpeechRuntime(
        "sherpa-onnx", "sherpa-onnx", "GitHub (k2-fsa/sherpa-onnx)", "Apache-2.0",
        listOf(
            FileDownload(
                "https://github.com/k2-fsa/sherpa-onnx/releases/download/v2.0.4/sherpa-onnx-v2.0.4-win-x64-shared-MT-Release-no-tts.tar.bz2",
                "sherpa-onnx.tar.bz2", 31, Unpack.TarBz2,
            ),
        ),
        exe = "sherpa-onnx-offline.exe",
    )
    val cactus = SpeechRuntime(
        "cactus", "Cactus engine", "Hugging Face (Cactus-Compute/cactus)", "Apache-2.0",
        listOf(FileDownload("$HF/Cactus-Compute/cactus/resolve/main/releases/4.0.0/windows-x86_64/cactus.exe", "cactus.exe", 2)),
        exe = "cactus.exe",
    )

    private fun hf(repo: String, vararg files: Pair<String, Int>) = files.map { (name, mb) -> FileDownload("$HF/$repo/resolve/main/$name", name, mb) }

    val windows = SpeechModel(
        "windows", EngineKind.Windows, "Windows speech recognition", "Microsoft",
        "Built into Windows: nothing to download, works offline, nothing leaves this computer. Less accurate than the models below, " +
            "so it is the fallback when no other model is set up.",
        "The speech languages installed in Windows", accuracy = 2, speed = 4, tag = "No download",
    )

    /** The Whisper base model and whisper.cpp that ship inside the Windows installer: ready with nothing to download. */
    val builtIn = SpeechModel(
        "builtin", EngineKind.Bundled, "Whisper base (built in)", "OpenAI",
        "Ships inside the installer, so it works right after installing: offline, private and free. A good all-rounder in many languages.",
        "99 languages", license = "MIT", accuracy = 3, speed = 3, tag = "Built in",
    )

    val all: List<SpeechModel> = listOf(
        builtIn,
        windows,
        SpeechModel(
            "parakeet-v3", EngineKind.Sherpa, "Parakeet TDT 0.6B v3", "NVIDIA",
            "Top of the open speech leaderboards and very fast on an ordinary CPU. Punctuation and capitals included.",
            "English and 24 European languages", source = "Hugging Face (csukuangfj/sherpa-onnx-nemo-parakeet-tdt-0.6b-v3-int8)", license = "CC-BY-4.0",
            runtime = sherpa,
            files = hf("csukuangfj/sherpa-onnx-nemo-parakeet-tdt-0.6b-v3-int8", "encoder.int8.onnx" to 623, "decoder.int8.onnx" to 12, "joiner.int8.onnx" to 7, "tokens.txt" to 1),
            tag = "Recommended", accuracy = 5, speed = 4,
        ),
        SpeechModel(
            "whisper-turbo", EngineKind.WhisperCpp, "Whisper large-v3 turbo", "OpenAI",
            "The most accurate Whisper that is still quick, compressed to run on a CPU. Best for languages beyond Europe.",
            "99 languages", source = "Hugging Face (ggerganov/whisper.cpp)", license = "MIT", runtime = whisperCpp,
            files = hf("ggerganov/whisper.cpp", "ggml-large-v3-turbo-q5_0.bin" to 548), tag = "Most languages", accuracy = 5, speed = 2,
        ),
        SpeechModel(
            "whisper-small", EngineKind.WhisperCpp, "Whisper small", "OpenAI",
            "A good balance of accuracy and speed in many languages.",
            "99 languages", source = "Hugging Face (ggerganov/whisper.cpp)", license = "MIT", runtime = whisperCpp,
            files = hf("ggerganov/whisper.cpp", "ggml-small.bin" to 465), accuracy = 4, speed = 3,
        ),
        SpeechModel(
            "whisper-base-en", EngineKind.WhisperCpp, "Whisper base (English)", "OpenAI",
            "Small and quick, for English only.",
            "English", englishOnly = true, source = "Hugging Face (ggerganov/whisper.cpp)", license = "MIT", runtime = whisperCpp,
            files = hf("ggerganov/whisper.cpp", "ggml-base.en.bin" to 142), accuracy = 3, speed = 4,
        ),
        SpeechModel(
            "moonshine-base", EngineKind.Sherpa, "Moonshine base", "Useful Sensors",
            "Built for live speech: starts fast on short phrases and stays light on the CPU.",
            "English", englishOnly = true, source = "Hugging Face (csukuangfj/sherpa-onnx-moonshine-base-en-int8)", license = "MIT", runtime = sherpa,
            files = hf(
                "csukuangfj/sherpa-onnx-moonshine-base-en-int8",
                "preprocess.onnx" to 14, "encode.int8.onnx" to 48, "uncached_decode.int8.onnx" to 117, "cached_decode.int8.onnx" to 96, "tokens.txt" to 1,
            ),
            accuracy = 4, speed = 5,
        ),
        SpeechModel(
            "moonshine-tiny", EngineKind.Sherpa, "Moonshine tiny", "Useful Sensors",
            "The fastest English model here; fine for short messages on older laptops.",
            "English", englishOnly = true, source = "Hugging Face (csukuangfj/sherpa-onnx-moonshine-tiny-en-int8)", license = "MIT", runtime = sherpa,
            files = hf(
                "csukuangfj/sherpa-onnx-moonshine-tiny-en-int8",
                "preprocess.onnx" to 7, "encode.int8.onnx" to 18, "uncached_decode.int8.onnx" to 51, "cached_decode.int8.onnx" to 44, "tokens.txt" to 1,
            ),
            tag = "Fastest", accuracy = 3, speed = 5,
        ),
        SpeechModel(
            "whistle", EngineKind.Whistle, "Whistle", "Cactus (Needle)",
            "A 16 MB model from the makers of Needle, running on the Cactus engine. Tiny download, surprisingly good English.",
            "English, German, French, Spanish, Italian, Dutch, Polish", source = "Hugging Face (Cactus-Compute/whistle)", license = "Apache-2.0",
            runtime = cactus, files = hf("Cactus-Compute/whistle", "whistle.cact" to 17), tag = "Smallest", accuracy = 3, speed = 5,
        ),
        SpeechModel(
            "groq-turbo", EngineKind.Cloud, "Groq Whisper large-v3 turbo", "Groq",
            "Whisper in the cloud, almost instant. Needs a Groq API key (there is a free tier).",
            "99 languages", cloudProvider = "groq", cloudModel = "whisper-large-v3-turbo", accuracy = 5, speed = 5, tag = "Fastest cloud",
        ),
        SpeechModel(
            "groq-v3", EngineKind.Cloud, "Groq Whisper large-v3", "Groq",
            "The full Whisper large-v3, a little slower and a little more accurate than turbo.",
            "99 languages", cloudProvider = "groq", cloudModel = "whisper-large-v3", accuracy = 5, speed = 4,
        ),
        SpeechModel(
            "openai-4o", EngineKind.Cloud, "OpenAI gpt-4o-transcribe", "OpenAI",
            "OpenAI's most accurate transcription model. Needs an OpenAI API key.",
            "Many languages", cloudProvider = "openai", cloudModel = "gpt-4o-transcribe", accuracy = 5, speed = 3,
        ),
        SpeechModel(
            "openai-mini", EngineKind.Cloud, "OpenAI gpt-4o-mini-transcribe", "OpenAI",
            "Cheaper and quicker than gpt-4o-transcribe.",
            "Many languages", cloudProvider = "openai", cloudModel = "gpt-4o-mini-transcribe", accuracy = 4, speed = 4,
        ),
        SpeechModel(
            "fish", EngineKind.Cloud, "Fish Audio Transcribe 2 Pro", "Fish Audio",
            "Fish Audio's speech-to-text service. Needs a Fish Audio API key.",
            "39 languages", cloudProvider = "fish", cloudModel = "transcribe-2-pro", accuracy = 5, speed = 3,
        ),
        SpeechModel(
            "custom", EngineKind.Cloud, "Your own Whisper server", "Custom",
            "Any OpenAI-compatible /audio/transcriptions endpoint (a self-hosted faster-whisper, LocalAI, vLLM…). Set its address under Keys.",
            "Depends on the server", cloudProvider = "custom", cloudModel = "whisper-1", accuracy = 4, speed = 3,
        ),
    )

    /** What this computer can run: the local engines and Windows speech are Windows builds; the built-in one only if this copy has it. */
    fun available(hasBuiltIn: Boolean): List<SpeechModel> =
        all.filter { (Platform.isWindows || it.kind == EngineKind.Cloud) && (it.kind != EngineKind.Bundled || hasBuiltIn) }

    fun find(id: String?): SpeechModel? = all.firstOrNull { it.id == id }

    /** Display names for the cloud providers' keys that are not in the shared provider list. */
    val extraKeyProviders = mapOf("fish" to "Fish Audio")
}

/** Progress of one install: [fraction] 0..1, or a finished/failed state. */
data class InstallProgress(val fraction: Float, val label: String, val error: String? = null) {
    val failed: Boolean get() = error != null
}

/**
 * Downloads local models and the programs they run on into `%LOCALAPPDATA%\Typosaurus\speech` (not the roaming profile:
 * these are large). A folder counts as installed once a marker file is written after every file has arrived, so a
 * cancelled or broken download is never mistaken for a working model.
 */
class ModelInstaller(
    private val scope: CoroutineScope,
    val root: File = defaultRoot(),
    private val open: (String) -> HttpURLConnection = { URI(it).toURL().openConnection() as HttpURLConnection },
) {
    private val _progress = MutableStateFlow<Map<String, InstallProgress>>(emptyMap())
    /** Installs in progress or failed, by model id. */
    val progress: StateFlow<Map<String, InstallProgress>> = _progress
    private val _installed = MutableStateFlow(scan())
    /** Model ids that are ready to use. */
    val installed: StateFlow<Set<String>> = _installed
    private val jobs = mutableMapOf<String, Job>()

    fun runtimeDir(r: SpeechRuntime) = File(root, "runtimes/${r.id}")
    fun modelDir(m: SpeechModel) = File(root, "models/${m.id}")

    private fun complete(dir: File) = File(dir, ".complete").isFile

    fun isInstalled(m: SpeechModel): Boolean = when {
        m.kind == EngineKind.Windows || m.kind == EngineKind.Cloud || m.kind == EngineKind.Bundled -> true
        else -> complete(modelDir(m)) && m.runtime?.let { complete(runtimeDir(it)) } != false
    }

    private fun scan(): Set<String> = SpeechCatalog.all.filter { it.isLocal && isInstalled(it) }.map { it.id }.toSet()

    /** The runtime's program (found anywhere inside its folder, since archives nest it differently), or null. */
    fun exe(r: SpeechRuntime): File? = runtimeDir(r).takeIf { complete(it) }?.walkTopDown()?.firstOrNull { it.isFile && it.name.equals(r.exe, ignoreCase = true) }

    /** What still has to be downloaded for [m], in MB (0 when installed). */
    fun downloadMb(m: SpeechModel): Int =
        (if (complete(modelDir(m))) 0 else m.modelMb) + (m.runtime?.takeIf { !complete(runtimeDir(it)) }?.files?.sumOf { it.sizeMb } ?: 0)

    fun install(m: SpeechModel, onDone: (Boolean) -> Unit = {}) {
        if (!m.isLocal || jobs[m.id]?.isActive == true) return
        val job = scope.launch(Dispatchers.IO) {
            val runtime = m.runtime
            val totalMb = downloadMb(m).coerceAtLeast(1)
            var doneBytes = 0L
            fun report(label: String, extra: Long = 0) {
                val f = ((doneBytes + extra).toFloat() / (totalMb * 1_048_576f)).coerceIn(0f, 0.99f)
                _progress.update { it + (m.id to InstallProgress(f, label)) }
            }
            try {
                if (runtime != null && !complete(runtimeDir(runtime))) {
                    doneBytes += fetchAll(runtimeDir(runtime), runtime.files, "Downloading ${runtime.name}") { label, n -> report(label, n) }
                }
                if (!complete(modelDir(m))) {
                    doneBytes += fetchAll(modelDir(m), m.files, "Downloading ${m.name}") { label, n -> report(label, n) }
                }
                _progress.update { it - m.id }
                _installed.value = scan()
                withContext(Dispatchers.Default) { onDone(true) }
            } catch (e: CancellationException) {
                _progress.update { it - m.id }
                throw e
            } catch (e: Exception) {
                _progress.update { it + (m.id to InstallProgress(0f, "", e.message ?: "Download failed")) }
                withContext(Dispatchers.Default) { onDone(false) }
            }
        }
        jobs[m.id] = job
    }

    fun cancel(m: SpeechModel) {
        jobs.remove(m.id)?.cancel()
        _progress.update { it - m.id }
    }

    /** Deletes the model's files; a runtime no other installed model needs is removed too. */
    fun remove(m: SpeechModel) {
        cancel(m)
        modelDir(m).deleteRecursively()
        val runtime = m.runtime
        if (runtime != null && SpeechCatalog.all.none { it.id != m.id && it.runtime == runtime && complete(modelDir(it)) }) {
            runtimeDir(runtime).deleteRecursively()
        }
        _installed.value = scan()
    }

    /** Downloads [files] into [dir] and unpacks archives, then marks it complete. Returns the bytes downloaded. */
    private suspend fun fetchAll(dir: File, files: List<FileDownload>, label: String, onBytes: (String, Long) -> Unit): Long {
        dir.mkdirs()
        var total = 0L
        for (f in files) {
            val target = File(dir, f.path)
            if (f.unpack == Unpack.None && target.isFile && target.length() > 0) continue
            total += download(f.url, target) { n -> onBytes("$label…", total + n) }
            when (f.unpack) {
                Unpack.None -> Unit
                Unpack.Zip -> { onBytes("Unpacking…", total); unzip(target, dir); target.delete() }
                Unpack.TarBz2 -> { onBytes("Unpacking…", total); untar(target, dir); target.delete() }
            }
        }
        File(dir, ".complete").writeText("ok")
        return total
    }

    private suspend fun download(url: String, target: File, onBytes: (Long) -> Unit): Long = withContext(Dispatchers.IO) {
        target.parentFile.mkdirs()
        val part = File(target.path + ".part")
        val c = open(url)
        c.connectTimeout = 20_000
        c.readTimeout = 60_000
        c.instanceFollowRedirects = true
        c.setRequestProperty("User-Agent", "Typosaurus-Voice")
        try {
            if (c.responseCode !in 200..299) throw IllegalStateException("Download failed (HTTP ${c.responseCode}) from ${URI(url).host}")
            var n = 0L
            c.inputStream.use { input ->
                part.outputStream().use { out ->
                    val buf = ByteArray(256 * 1024)
                    var lastReport = 0L
                    while (true) {
                        ensureActive()
                        val r = input.read(buf)
                        if (r < 0) break
                        out.write(buf, 0, r)
                        n += r
                        if (n - lastReport > 1_048_576) { onBytes(n); lastReport = n }
                    }
                }
            }
            if (target.exists()) target.delete()
            if (!part.renameTo(target)) throw IllegalStateException("Couldn't save ${target.name}")
            n
        } finally {
            c.disconnect()
            part.delete()
        }
    }

    private fun unzip(zip: File, dir: File) {
        val base = dir.canonicalFile
        ZipInputStream(zip.inputStream().buffered()).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                val out = File(dir, e.name).canonicalFile
                if (!out.path.startsWith(base.path)) continue // a path that climbs out of the folder
                if (e.isDirectory) out.mkdirs() else { out.parentFile.mkdirs(); out.outputStream().use { z.copyTo(it) } }
            }
        }
    }

    /** `tar` ships with Windows 10 (1803) and later and reads .tar.bz2. */
    private fun untar(archive: File, dir: File) {
        val p = ProcessBuilder("tar", "-xjf", archive.path, "-C", dir.path).redirectErrorStream(true).start()
        p.inputStream.readAllBytes()
        if (!p.waitFor(5, TimeUnit.MINUTES) || p.exitValue() != 0) throw IllegalStateException("Couldn't unpack ${archive.name}")
    }

    companion object {
        fun defaultRoot(): File = if (Platform.isWindows) {
            File(System.getenv("LOCALAPPDATA") ?: "${System.getProperty("user.home")}/AppData/Local", "Typosaurus/speech")
        } else File(Platform.configDir(), "speech")
    }
}
