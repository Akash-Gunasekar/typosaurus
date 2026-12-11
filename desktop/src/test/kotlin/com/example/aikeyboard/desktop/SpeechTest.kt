package com.example.aikeyboard.desktop

import com.example.aikeyboard.core.dictation.Wav
import com.example.aikeyboard.core.provider.ProviderRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SpeechTest {
    private fun tempRoot() = Files.createTempDirectory("typo-speech").toFile()

    /** A folder that looks like the installer's whisper folder, so [LocalSpeech.available] is true. */
    private fun builtInEngine(): LocalSpeech {
        val dir = tempRoot()
        File(dir, "whisper-server.exe").writeText("x"); File(dir, LocalSpeech.MODEL_FILE).writeText("x")
        return LocalSpeech(dir)
    }

    @Test fun `catalog ids are unique and local models say where their files come from`() {
        val ids = SpeechCatalog.all.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        SpeechCatalog.all.filter { it.isLocal }.forEach { m ->
            assertTrue(m.files.isNotEmpty(), m.id)
            assertTrue(m.runtime != null, m.id)
            assertTrue(m.source.isNotBlank() && m.license.isNotBlank(), m.id)
            assertTrue(m.files.all { it.url.startsWith("https://") }, m.id)
        }
        SpeechCatalog.all.filter { it.kind == EngineKind.Cloud }.forEach { assertTrue(it.cloudProvider != null && it.cloudModel.isNotBlank(), it.id) }
    }

    @Test fun `reads the text field of an engine answer`() {
        assertEquals("Hello there.", jsonText("""{"lang": "", "text": "Hello there.", "tokens": []}"""))
        assertEquals(" hi\n", jsonText("""{"text":" hi\n"}"""))
        assertNull(jsonText("not json"))
    }

    @Test fun `drops a stray closing quote but keeps quoted speech`() {
        assertEquals("by Friday.", tidyTranscript("by Friday.\""))
        assertEquals("He said \"hi\"", tidyTranscript("He said \"hi\""))
    }

    @Test fun `sherpa message is sample rate, byte count, then float samples`() {
        val wav = Wav.encode(shortArrayOf(0, 16384, -32768))
        val b = ByteBuffer.wrap(SherpaTranscriber.floatPayload(wav).toByteArray()).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(16_000, b.getInt())
        assertEquals(12, b.getInt())
        assertEquals(0f, b.getFloat())
        assertEquals(0.5f, b.getFloat())
        assertEquals(-1f, b.getFloat())
    }

    @Test fun `a model counts as installed only when its files and engine are complete`() {
        val root = tempRoot()
        val installer = ModelInstaller(CoroutineScope(Dispatchers.Unconfined), root)
        val m = SpeechCatalog.find("whistle")!!
        assertFalse(installer.isInstalled(m))
        assertEquals(m.modelMb + m.runtime!!.files.sumOf { it.sizeMb }, installer.downloadMb(m))
        installer.modelDir(m).mkdirs(); File(installer.modelDir(m), ".complete").writeText("ok")
        assertFalse(installer.isInstalled(m))
        assertEquals(m.runtime!!.files.sumOf { it.sizeMb }, installer.downloadMb(m))
        installer.runtimeDir(m.runtime!!).mkdirs(); File(installer.runtimeDir(m.runtime!!), ".complete").writeText("ok")
        assertTrue(installer.isInstalled(m))
        assertTrue(SpeechCatalog.windows.let(installer::isInstalled))
        installer.remove(m)
        assertFalse(installer.isInstalled(m))
        assertFalse(installer.runtimeDir(m.runtime!!).exists())
        root.deleteRecursively()
    }

    @Test fun `with nothing picked and no cloud key, Windows speech is used`() = runBlocking {
        val store = ConfigStore(tempRoot())
        val keys = object : KeyStore {
            override suspend fun get(providerId: String): String? = null
            override suspend fun set(providerId: String, key: String) = Unit
            override suspend fun delete(providerId: String) = Unit
        }
        val registry = ProviderRegistry(keys, { store.config.value.app })
        val router = SpeechRouter({ store.config.value }, ModelInstaller(CoroutineScope(Dispatchers.Unconfined), tempRoot()), registry, keys, com.example.aikeyboard.core.provider.OkHttpEngine(), WindowsSpeech { null })
        assertEquals("windows", router.current().id)
        val withBuiltIn = SpeechRouter({ store.config.value }, ModelInstaller(CoroutineScope(Dispatchers.Unconfined), tempRoot()), registry, keys, com.example.aikeyboard.core.provider.OkHttpEngine(), WindowsSpeech { null }, builtInEngine())
        assertEquals("builtin", withBuiltIn.current().id)
        store.update { it.copy(localSpeech = false) }
        assertEquals("windows", withBuiltIn.current().id)
        store.update { it.copy(localSpeech = true) }
        store.update { it.copy(speechModel = "parakeet-v3") }
        assertEquals(if (Platform.isWindows) "parakeet-v3" else "windows", router.current().id)
    }

    /**
     * Runs every local engine through the app's own code on a real recording. Needs a folder laid out like
     * [ModelInstaller.root] with the engines downloaded and a `clip.wav` (16 kHz mono) saying the sentence below:
     * set TYPOSAURUS_SPEECH_PROBE to it. Skipped otherwise.
     */
    @Test fun `local engines transcribe a real recording`() = runBlocking {
        val probe = System.getenv("TYPOSAURUS_SPEECH_PROBE")?.let(::File)
        assumeTrue(probe != null && File(probe, "clip.wav").isFile)
        val wav = File(probe, "clip.wav").readBytes()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val installer = ModelInstaller(scope, probe!!)
        val keys = object : KeyStore {
            override suspend fun get(providerId: String): String? = null
            override suspend fun set(providerId: String, key: String) = Unit
            override suspend fun delete(providerId: String) = Unit
        }
        var pick = "windows"
        val config = { DesktopConfig(speechModel = pick) }
        val router = SpeechRouter(config, installer, ProviderRegistry(keys, { config().app }), keys, com.example.aikeyboard.core.provider.OkHttpEngine(), WindowsSpeech())
        try {
            for (id in listOf("whisper-base-en", "moonshine-tiny", "parakeet-v3", "whistle", "windows")) {
                val m = SpeechCatalog.find(id)!!
                if (!installer.isInstalled(m)) { println("skip $id (not in probe)"); continue }
                pick = id
                val started = System.currentTimeMillis()
                val first = router.transcribe(wav, "en", null)
                val mid = System.currentTimeMillis()
                router.transcribe(wav, "en", null)
                println("$id: first ${mid - started} ms, again ${System.currentTimeMillis() - mid} ms: $first")
                assertTrue("quarterly report" in first.lowercase(), "$id heard: $first")
            }
        } finally {
            router.stop()
        }
    }
}
