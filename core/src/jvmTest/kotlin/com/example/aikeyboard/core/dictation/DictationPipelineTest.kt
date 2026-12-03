package com.example.aikeyboard.core.dictation

import com.example.aikeyboard.core.action.AppSettings
import com.example.aikeyboard.core.provider.ChatRequest
import com.example.aikeyboard.core.provider.LlmEvent
import com.example.aikeyboard.core.provider.LlmException
import com.example.aikeyboard.core.provider.LlmProvider
import com.example.aikeyboard.core.provider.ResilientStreamer
import com.example.aikeyboard.core.provider.Transcriber
import com.example.aikeyboard.core.runner.MetricEvent
import com.example.aikeyboard.core.runner.MetricsSink
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DictationPipelineTest {
    private class FakeTranscriber(val text: String = "um hello world") : Transcriber {
        var language: String? = "unset"; var prompt: String? = null; var calls = 0
        override suspend fun transcribe(audio: ByteArray, language: String?, prompt: String?): String {
            calls++; this.language = language; this.prompt = prompt; return text
        }
    }

    private class FakeLlm(val script: (ChatRequest) -> Flow<LlmEvent>) : LlmProvider {
        override val id = "openai"
        val requests = mutableListOf<ChatRequest>()
        override suspend fun listModels() = emptyList<String>()
        override fun stream(request: ChatRequest): Flow<LlmEvent> { requests += request; return script(request) }
    }

    private fun reply(text: String) = { _: ChatRequest -> flow { emit(LlmEvent.Delta(text)); emit(LlmEvent.Done("stop")) } }

    private val events = mutableListOf<MetricEvent>()

    private fun pipeline(
        cfg: AppSettings,
        llm: FakeLlm = FakeLlm(reply("Hello, world.")),
        stt: FakeTranscriber = FakeTranscriber(),
        polishTimeoutMs: Long = 25_000,
    ) = DictationPipeline(
        transcribers = { _, _ -> stt },
        streamer = ResilientStreamer({ llm }, sleep = {}),
        settings = { cfg },
        metrics = MetricsSink { events += it },
        polishTimeoutMs = polishTimeoutMs,
    )

    private fun cfg(d: DictationSettings = DictationSettings(), consent: Boolean = true) = AppSettings(
        defaultProviderId = "openai", defaultModels = mapOf("openai" to "gpt-x"), consentGiven = consent, dictation = d,
    )

    // ---- transcribe ----------------------------------------------------------------------------

    @Test fun transcribeSendsLanguageAndDictionaryHintAndFixesMishearings() = runTest {
        val stt = FakeTranscriber("I use type a saurus daily")
        val p = pipeline(cfg(DictationSettings(language = "en", dictionary = listOf("type a saurus => Typosaurus"))), stt = stt)
        assertEquals("I use Typosaurus daily", p.transcribe(ByteArray(10)))
        assertEquals("en", stt.language)
        assertEquals("Vocabulary: Typosaurus.", stt.prompt)
        assertEquals("dictation_stt", (events.single() as MetricEvent.Request).actionId)
    }

    @Test fun transcribeAutoLanguageSendsNull() = runTest {
        val stt = FakeTranscriber()
        pipeline(cfg(), stt = stt).transcribe(ByteArray(1))
        assertNull(stt.language)
    }

    @Test fun nothingIsSentWithoutConsent() = runTest {
        val stt = FakeTranscriber()
        val e = assertFailsWith<LlmException> { pipeline(cfg(consent = false), stt = stt).transcribe(ByteArray(1)) }
        assertEquals(LlmException.Kind.Config, e.kind)
        assertEquals(0, stt.calls)
    }

    // ---- polish --------------------------------------------------------------------------------

    @Test fun polishSendsCleanedTranscriptWithStyleAndCategory() = runTest {
        val llm = FakeLlm(reply("Hello, world."))
        val out = pipeline(cfg(), llm).polish("um hello world", VoiceTemplates.clean, AppCategory.Chat)
        assertEquals("Hello, world.", out.text)
        assertTrue(out.enhanced)
        assertEquals("openai · gpt-x", out.via)
        val req = llm.requests.single()
        assertTrue("<transcript>\nHello world\n</transcript>" in req.user, req.user) // fillers already gone locally
        assertTrue("Relaxed texting" in req.system && "messaging app" in req.system)
        assertEquals("dictation_polish", (events.single() as MetricEvent.Request).actionId)
    }

    @Test fun asSpokenStyleNeverCallsTheAi() = runTest {
        val llm = FakeLlm(reply("SHOULD NOT BE USED"))
        val d = DictationSettings(styles = mapOf("Other" to DictationStyle.Raw))
        val out = pipeline(cfg(d), llm).polish("um hello world", VoiceTemplates.clean, AppCategory.Other)
        assertEquals("Hello world", out.text)
        assertFalse(out.enhanced)
        assertTrue(llm.requests.isEmpty())
    }

    @Test fun polishOffNeverCallsTheAiForPlainDictation() = runTest {
        val llm = FakeLlm(reply("x"))
        val out = pipeline(cfg(DictationSettings(polish = false)), llm).polish("hello world", VoiceTemplates.clean, AppCategory.Other)
        assertEquals("Hello world", out.text)
        assertTrue(llm.requests.isEmpty())
    }

    @Test fun aTemplateStillUsesTheAiWhenPolishIsOff() = runTest {
        val llm = FakeLlm(reply("- buy milk"))
        val out = pipeline(cfg(DictationSettings(polish = false)), llm).polish("buy milk", VoiceTemplates.notes, AppCategory.Other)
        assertEquals("- buy milk", out.text)
        assertTrue("bullet-point notes" in llm.requests.single().system)
    }

    @Test fun withoutConsentTheTextStaysOnThePhone() = runTest {
        val llm = FakeLlm(reply("x"))
        val out = pipeline(cfg(consent = false), llm).polish("hello world", VoiceTemplates.clean, AppCategory.Other)
        assertEquals("Hello world", out.text)
        assertFalse(out.enhanced)
        assertTrue(out.note!!.contains("privacy"))
        assertTrue(llm.requests.isEmpty())
    }

    @Test fun snippetTextNeverLeavesThePhoneAndIsRestored() = runTest {
        val llm = FakeLlm { r -> flow { emit(LlmEvent.Delta("Please email " + Regex("\\[\\[S1]]").find(r.user)!!.value + ".")); emit(LlmEvent.Done("stop")) } }
        val d = DictationSettings(snippets = listOf(Snippet("my email", "me@example.com")))
        val out = pipeline(cfg(d), llm).polish("please email my email", VoiceTemplates.clean, AppCategory.Other)
        assertEquals("Please email me@example.com.", out.text)
        assertFalse("me@example.com" in llm.requests.single().user + llm.requests.single().system)
    }

    @Test fun aDroppedSnippetPlaceholderFallsBackToLocalText() = runTest {
        val llm = FakeLlm(reply("Please email someone."))
        val d = DictationSettings(snippets = listOf(Snippet("my email", "me@example.com")))
        val out = pipeline(cfg(d), llm).polish("please email my email", VoiceTemplates.clean, AppCategory.Other)
        assertEquals("Please email me@example.com", out.text)
        assertFalse(out.enhanced)
    }

    @Test fun providerFailureFallsBackToTheSpokenWordsWithANotice() = runTest {
        val llm = FakeLlm { flow { throw LlmException(LlmException.Kind.Auth, "bad key") } }
        val out = pipeline(cfg(), llm).polish("hello world", VoiceTemplates.clean, AppCategory.Other)
        assertEquals("Hello world", out.text)
        assertFalse(out.enhanced)
        assertTrue(out.note!!.contains("API key") && out.note!!.contains("as spoken"), out.note)
        assertEquals(LlmException.Kind.Auth, (events.single() as MetricEvent.Request).errorKind)
    }

    @Test fun missingModelFallsBackToo() = runTest {
        val noModel = AppSettings(defaultProviderId = "openai", consentGiven = true)
        val out = pipeline(noModel).polish("hello world", VoiceTemplates.clean, AppCategory.Other)
        assertEquals("Hello world", out.text)
        assertTrue(out.note!!.contains("model"))
    }

    @Test fun slowProviderTimesOutIntoLocalText() = runTest {
        val llm = FakeLlm { flow { delay(60_000); emit(LlmEvent.Delta("late")) } }
        val out = pipeline(cfg(), llm, polishTimeoutMs = 1_000).polish("hello world", VoiceTemplates.clean, AppCategory.Other)
        assertEquals("Hello world", out.text)
        assertTrue(out.note!!.contains("timed out"))
    }

    @Test fun aRunawayRewriteOfPlainDictationIsRejected() = runTest {
        val llm = FakeLlm(reply("Sure! " + "blah ".repeat(100)))
        val out = pipeline(cfg(), llm).polish("hello world", VoiceTemplates.clean, AppCategory.Other)
        assertEquals("Hello world", out.text)
        assertFalse(out.enhanced)
    }

    @Test fun chattyWrappersAreStripped() = runTest {
        val out = pipeline(cfg(), FakeLlm(reply("Here is the text:\n\"Hello, world.\""))).polish("hello world", VoiceTemplates.clean, AppCategory.Other)
        assertEquals("Hello, world.", out.text)
    }

    @Test fun fieldContextIsSentOnlyWhenEnabled() = runTest {
        val off = FakeLlm(reply("Ok."))
        pipeline(cfg(), off).polish("ok", VoiceTemplates.clean, AppCategory.Other, beforeCursor = "Dear Sam, ")
        assertFalse("Dear Sam" in off.requests.single().user)
        val on = FakeLlm(reply("Ok."))
        pipeline(cfg(DictationSettings(sendFieldContext = true)), on).polish("ok", VoiceTemplates.clean, AppCategory.Other, beforeCursor = "Dear Sam, ")
        assertTrue("Dear Sam" in on.requests.single().user)
    }

    @Test fun aHotkeyCanForceTheStyle() = runTest {
        val llm = FakeLlm(reply("Hello."))
        pipeline(cfg(), llm).polish("hello", VoiceTemplates.clean, AppCategory.Chat, styleOverride = DictationStyle.Formal)
        assertTrue("Polished, professional" in llm.requests.single().system) // not the casual style set for chats
        val raw = FakeLlm(reply("never"))
        val out = pipeline(cfg(), raw).polish("um hello", VoiceTemplates.clean, AppCategory.Chat, styleOverride = DictationStyle.Raw)
        assertEquals("Hello", out.text)
        assertTrue(raw.requests.isEmpty())
    }

    @Test fun transcribeCarriesThePreviousTextAsContext() = runTest {
        val stt = FakeTranscriber("next part")
        pipeline(cfg(DictationSettings(dictionary = listOf("Typosaurus"))), stt = stt).transcribe(ByteArray(2), previousText = "So the first part ended with")
        assertEquals("Vocabulary: Typosaurus. So the first part ended with", stt.prompt)
        val noDict = FakeTranscriber()
        pipeline(cfg(), stt = noDict).transcribe(ByteArray(2), previousText = "Earlier words")
        assertEquals("Earlier words", noDict.prompt)
    }

    @Test fun voiceEditAppliesTheSpokenInstructionToTheSelection() = runTest {
        val llm = FakeLlm(reply("Short."))
        val out = pipeline(cfg(), llm).voiceEdit("um make it shorter", "This is a very long sentence indeed.")
        assertEquals("Short.", out.text)
        assertTrue(out.enhanced)
        val req = llm.requests.single()
        assertTrue("Instruction: Make it shorter" in req.user && "This is a very long sentence indeed." in req.user, req.user)
        assertEquals("dictation_voice_edit", (events.single() as MetricEvent.Request).actionId)
    }

    @Test fun aFailedVoiceEditLeavesTheSelectionAlone() = runTest {
        val llm = FakeLlm { flow { throw LlmException(LlmException.Kind.RateLimit, "slow down") } }
        val out = pipeline(cfg(), llm).voiceEdit("shorter", "keep me")
        assertEquals("keep me", out.text)
        assertFalse(out.enhanced)
        assertTrue(out.note!!.contains("Rate limit"))
        assertFalse(pipeline(cfg(consent = false), FakeLlm(reply("x"))).voiceEdit("shorter", "keep me").enhanced)
    }

    @Test fun askAiAnswersEvenWhenPolishIsOffAndIsNotLimitedToTheLengthOfTheQuestion() = runTest {
        val long = "Sure. " + "Here is a detailed answer. ".repeat(20)
        val llm = FakeLlm(reply(long))
        val out = pipeline(cfg(DictationSettings(polish = false)), llm).polish("how do i politely decline", VoiceTemplates.ask, AppCategory.Work)
        assertEquals(long.trim(), out.text.trim())
        assertTrue(out.enhanced)
        val sys = llm.requests.single().system
        assertTrue("request or a question" in sys && "workplace chat" in sys, sys)
    }

    @Test fun blankTranscriptIsNotSentAnywhere() = runTest {
        val llm = FakeLlm(reply("x"))
        val out = pipeline(cfg(), llm).polish("  um  ", VoiceTemplates.clean, AppCategory.Other)
        assertEquals("", out.text)
        assertTrue(llm.requests.isEmpty())
    }
}

class AsSpokenTest {
    @Test fun appliesDictionarySnippetsAndFillerCleanupWithoutAnyAi() {
        val cfg = AppSettings(
            dictation = DictationSettings(
                dictionary = listOf("type a saurus => Typosaurus"),
                snippets = listOf(Snippet("my email", "me@example.com")),
            ),
        )
        val p = DictationPipeline({ _, _ -> error("no stt") }, ResilientStreamer({ error("no llm") }), { cfg })
        assertEquals("Email Typosaurus at me@example.com", p.asSpoken("um email type a saurus at my email"))
    }
}
