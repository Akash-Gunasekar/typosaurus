package com.example.aikeyboard.core.dictation

import com.example.aikeyboard.core.provider.ApiKeys
import com.example.aikeyboard.core.provider.LlmException
import com.example.aikeyboard.core.provider.OkHttpEngine
import com.example.aikeyboard.core.provider.OpenAiTranscriber
import com.example.aikeyboard.core.provider.ProviderCatalog
import com.example.aikeyboard.core.provider.ProviderRegistry
import com.example.aikeyboard.core.action.AppSettings
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Before
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TranscriptionUploadTest {
    private lateinit var server: MockWebServer
    private val http = OkHttpEngine(OkHttpClient())

    @Before fun setUp() { server = MockWebServer().also { it.start() } }
    @After fun tearDown() { server.shutdown() }

    private fun base() = server.url("/v1").toString().trimEnd('/')

    @Test fun postsMultipartWithModelLanguagePromptAndWavFile() = runTest {
        server.enqueue(MockResponse().setBody("""{"text":"  Hello there. "}"""))
        val t = OpenAiTranscriber(base(), { "secret" }, "whisper-large-v3-turbo", http)
        val wav = Wav.encode(shortArrayOf(1, 2, 3))
        assertEquals("Hello there.", t.transcribe(wav, "en", "Vocabulary: Typosaurus."))

        val req = server.takeRequest()
        assertEquals("/v1/audio/transcriptions", req.path)
        assertEquals("Bearer secret", req.getHeader("Authorization"))
        assertTrue(req.getHeader("Content-Type")!!.startsWith("multipart/form-data"))
        val body = req.body.readUtf8()
        assertTrue("name=\"model\"" in body && "whisper-large-v3-turbo" in body)
        assertTrue("name=\"language\"" in body && "name=\"prompt\"" in body && "Vocabulary: Typosaurus." in body)
        assertTrue("name=\"response_format\"" in body && "json" in body)
        assertTrue("name=\"file\"; filename=\"speech.wav\"" in body && "audio/wav" in body && "RIFF" in body)
    }

    @Test fun omitsLanguageAndPromptWhenNotGiven() = runTest {
        server.enqueue(MockResponse().setBody("""{"text":"ok"}"""))
        OpenAiTranscriber(base(), { null }, "whisper-1", http).transcribe(ByteArray(4), null, null)
        val req = server.takeRequest()
        val body = req.body.readUtf8()
        assertFalse("name=\"language\"" in body || "name=\"prompt\"" in body)
        assertEquals(null, req.getHeader("Authorization"))
    }

    @Test fun httpErrorsBecomeProviderErrors() = runTest {
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":{"message":"Invalid API key"}}"""))
        val e = assertFailsWith<LlmException> { OpenAiTranscriber(base(), { "k" }, "m", http).transcribe(ByteArray(4), null, null) }
        assertEquals(LlmException.Kind.Auth, e.kind)
        server.enqueue(MockResponse().setBody("not json"))
        val e2 = assertFailsWith<LlmException> { OpenAiTranscriber(base(), { "k" }, "m", http).transcribe(ByteArray(4), null, null) }
        assertEquals(LlmException.Kind.Server, e2.kind)
    }

    @Test fun registryBuildsTranscribersOnlyForProvidersThatCanTranscribe() = runTest {
        val registry = ProviderRegistry(ApiKeys { "k" }, { AppSettings(baseUrls = mapOf("custom" to base())) }, http)
        server.enqueue(MockResponse().setBody("""{"text":"hi"}"""))
        assertEquals("hi", registry.transcriber("custom", "").transcribe(ByteArray(2), null, null))
        assertTrue("whisper-1" in server.takeRequest().body.readUtf8()) // custom endpoints default to whisper-1
        val e = assertFailsWith<LlmException> { registry.transcriber("anthropic") }
        assertEquals(LlmException.Kind.Config, e.kind)
        assertTrue(ProviderCatalog.find("groq")!!.canTranscribe && ProviderCatalog.find("openai")!!.canTranscribe)
        assertFalse(ProviderCatalog.find("openrouter")!!.canTranscribe)
    }
}
