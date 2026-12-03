package com.example.aikeyboard.desktop

import com.example.aikeyboard.core.action.AppSettings
import com.example.aikeyboard.core.dictation.AppCategories
import com.example.aikeyboard.core.dictation.DictationPipeline
import com.example.aikeyboard.core.dictation.DictationSettings
import com.example.aikeyboard.core.dictation.DictationStyle
import com.example.aikeyboard.core.dictation.Pcm
import com.example.aikeyboard.core.dictation.VoiceTemplates
import com.example.aikeyboard.core.provider.ChatRequest
import com.example.aikeyboard.core.provider.LlmEvent
import com.example.aikeyboard.core.provider.LlmException
import com.example.aikeyboard.core.provider.LlmProvider
import com.example.aikeyboard.core.provider.ResilientStreamer
import com.example.aikeyboard.core.provider.Transcriber
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private fun tone(ms: Int, amplitude: Int = 4000, hz: Double = 220.0) =
    ShortArray(ms * Pcm.SAMPLE_RATE / 1000) { i -> (amplitude * sin(2 * PI * hz * i / Pcm.SAMPLE_RATE)).toInt().toShort() }

private fun quiet(ms: Int) = tone(ms, 20, 50.0)

class SessionTest {
    private class FakeMic(val opens: Boolean = true) : MicSource {
        @Volatile private var sink: ((ShortArray, Int) -> Unit)? = null
        var stopped = false
        override fun start(onFrame: (ShortArray, Int) -> Unit): Boolean { sink = onFrame; stopped = false; return opens }
        override fun stop() { stopped = true }

        /** Feeds [pcm] as 20 ms frames, like the microphone would. */
        fun say(pcm: ShortArray) {
            // the session opens the mic asynchronously after start()
            val deadline = System.currentTimeMillis() + 3_000
            while (sink == null && System.currentTimeMillis() < deadline) Thread.sleep(5)
            var at = 0
            while (at + Pcm.FRAME_SAMPLES <= pcm.size) {
                sink?.invoke(pcm.copyOfRange(at, at + Pcm.FRAME_SAMPLES), Pcm.FRAME_SAMPLES)
                at += Pcm.FRAME_SAMPLES
            }
        }
    }

    private class FakeOutput(var selection: String? = null) : TextOutput {
        val pasted = mutableListOf<String>()
        override suspend fun paste(text: String) { pasted += text }
        override suspend fun copySelection(): String? = selection
    }

    private class FakeStt(val script: List<() -> String>) : Transcriber {
        val prompts = mutableListOf<String?>()
        private var calls = 0
        override suspend fun transcribe(audio: ByteArray, language: String?, prompt: String?): String {
            prompts += prompt
            return script.getOrElse(calls++) { { "" } }()
        }
    }

    private class FakeLlm(val reply: (ChatRequest) -> String) : LlmProvider {
        override val id = "openai"
        val requests = mutableListOf<ChatRequest>()
        override suspend fun listModels() = emptyList<String>()
        override fun stream(request: ChatRequest): Flow<LlmEvent> = flow {
            requests += request
            emit(LlmEvent.Delta(reply(request)))
            emit(LlmEvent.Done("stop"))
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    @After fun tearDown() { scope.cancel() }

    private val config = DesktopConfig(
        app = AppSettings(defaultProviderId = "openai", defaultModels = mapOf("openai" to "m"), consentGiven = true, dictation = DictationSettings(quietBoost = false)),
    )

    private fun session(
        mic: FakeMic, out: FakeOutput, stt: FakeStt, llm: FakeLlm = FakeLlm { "unused" }, bundle: String? = "com.apple.mail",
    ): DictationSession {
        val pipeline = DictationPipeline({ _, _ -> stt }, ResilientStreamer({ llm }, sleep = {}), { config.app })
        return DictationSession(
            scope, pipeline, { config }, mic, out, appCategory = { AppCategories.ofBundle(bundle) },
            resultVisibleMs = 30, errorVisibleMs = 600,
        )
    }

    private fun <T> waitFor(what: String, check: () -> T?): T = runBlocking {
        withTimeout(8_000) {
            var v = check()
            while (v == null) { delay(10); v = check() }
            v
        }
    }

    @Test fun textAppearsLiveAtPausesAndTheWholeThingIsPolishedAndTypedOnStop() {
        val mic = FakeMic(); val out = FakeOutput()
        val stt = FakeStt(listOf({ "um hello there" }, { "how are you" }))
        val llm = FakeLlm { "Hello there, how are you?" }
        val s = session(mic, out, stt, llm)

        s.start(DefaultModes.dictate)
        mic.say(quiet(300) + tone(1200) + quiet(1000)) // first sentence, then a pause
        // the first utterance is transcribed while the user is still holding the key
        waitFor("live text") { s.ui.value.heard.takeIf { it.isNotEmpty() } }
        assertEquals("um hello there", s.ui.value.heard)
        assertEquals(Phase.Listening, s.ui.value.phase)
        assertTrue(out.pasted.isEmpty())

        mic.say(tone(1000, hz = 330.0))
        s.stop() // the tail is flushed and transcribed, then polished
        waitFor("typed") { out.pasted.firstOrNull() }
        assertEquals(listOf("Hello there, how are you?"), out.pasted)
        // the second call got the first utterance as context
        assertTrue(stt.prompts[1]!!.contains("um hello there"), stt.prompts.toString())
        // the AI saw the cleaned transcript and the mail style (formal) for the frontmost app
        val req = llm.requests.single()
        assertTrue("Hello there how are you" in req.user.replace(",", ""), req.user)
        assertTrue("Polished, professional" in req.system, req.system)
        waitFor("done") { s.ui.value.phase.takeIf { it == Phase.Idle } }
        assertTrue(mic.stopped)
    }

    @Test fun aHotkeyModeCanForceTheToneAndTheOverlayCanChangeIt() {
        val mic = FakeMic(); val out = FakeOutput()
        val llm = FakeLlm { "Hi." }
        val s = session(mic, out, FakeStt(listOf({ "hi" })), llm, bundle = "com.apple.mail")
        s.start(DefaultModes.dictate.copy(style = DictationStyle.Casual))
        s.setTemplate(VoiceTemplates.notes) // chosen on the hover card
        mic.say(tone(1000) + quiet(1000))
        s.stop()
        waitFor("typed") { out.pasted.firstOrNull() }
        val sys = llm.requests.single().system
        assertTrue("Relaxed texting" in sys, "mode tone beats the app's default")
        assertTrue("bullet-point notes" in sys, "template chosen in the overlay is used")
    }

    @Test fun cancelTypesNothingAndStopsTheMic() {
        val mic = FakeMic(); val out = FakeOutput()
        val s = session(mic, out, FakeStt(listOf({ "x" })))
        s.start(DefaultModes.dictate)
        mic.say(tone(1000) + quiet(1000))
        s.cancel()
        assertEquals(Phase.Idle, s.ui.value.phase)
        assertTrue(mic.stopped)
        runBlocking { delay(300) }
        assertTrue(out.pasted.isEmpty())
    }

    @Test fun silenceGivesADidntCatchThatMessage() {
        val mic = FakeMic(); val out = FakeOutput()
        val s = session(mic, out, FakeStt(emptyList()))
        s.start(DefaultModes.dictate)
        mic.say(quiet(1500))
        s.stop()
        val ui = waitFor("error") { s.ui.value.takeIf { it.phase == Phase.Error } }
        assertTrue(ui.message!!.contains("Didn't catch"))
        assertTrue(out.pasted.isEmpty())
    }

    @Test fun whisperInventedPhrasesOnShortClipsAreDropped() {
        val mic = FakeMic(); val out = FakeOutput()
        val s = session(mic, out, FakeStt(listOf({ "Thanks for watching!" })))
        s.start(DefaultModes.dictate)
        mic.say(tone(700) + quiet(1000))
        s.stop()
        waitFor("error") { s.ui.value.takeIf { it.phase == Phase.Error } }
        assertTrue(out.pasted.isEmpty())
    }

    @Test fun aRejectedKeyPointsToSettings() {
        val mic = FakeMic(); val out = FakeOutput()
        val s = session(mic, out, FakeStt(listOf({ throw LlmException(LlmException.Kind.Auth, "bad key") })))
        s.start(DefaultModes.dictate)
        mic.say(tone(1000) + quiet(1000))
        s.stop()
        val ui = waitFor("error") { s.ui.value.takeIf { it.phase == Phase.Error } }
        assertTrue(ui.openSettings)
        assertTrue(ui.message!!.contains("API key"))
    }

    @Test fun aMissingMicrophoneIsExplained() {
        val s = session(FakeMic(opens = false), FakeOutput(), FakeStt(emptyList()))
        s.start(DefaultModes.dictate)
        val ui = waitFor("error") { s.ui.value.takeIf { it.phase == Phase.Error } }
        assertTrue(ui.message!!.contains("microphone"))
    }

    @Test fun aFailingAiStillTypesWhatWasSaidWithANotice() {
        val mic = FakeMic(); val out = FakeOutput()
        val llm = FakeLlm { throw LlmException(LlmException.Kind.Auth, "bad key") }
        val s = session(mic, out, FakeStt(listOf({ "um send it today" })), llm)
        s.start(DefaultModes.dictate)
        mic.say(tone(1000) + quiet(1000))
        s.stop()
        waitFor("typed") { out.pasted.firstOrNull() }
        assertEquals("Send it today", out.pasted.single())
        val ui = waitFor("note") { s.ui.value.takeIf { it.message != null } }
        assertTrue(ui.message!!.contains("as spoken"))
    }

    @Test fun voiceEditReplacesTheSelection() {
        val mic = FakeMic(); val out = FakeOutput(selection = "This sentence is far too long for what it says.")
        val llm = FakeLlm { "Too long." }
        val s = session(mic, out, FakeStt(listOf({ "make it shorter" })), llm)
        s.start(DefaultModes.edit)
        mic.say(tone(1000) + quiet(1000))
        s.stop()
        waitFor("typed") { out.pasted.firstOrNull() }
        assertEquals(listOf("Too long."), out.pasted)
        assertTrue("This sentence is far too long" in llm.requests.single().user)
    }

    @Test fun voiceEditWithoutASelectionSaysSo() {
        val mic = FakeMic(); val out = FakeOutput(selection = null)
        val s = session(mic, out, FakeStt(listOf({ "make it shorter" })))
        s.start(DefaultModes.edit)
        mic.say(tone(1000) + quiet(1000))
        s.stop()
        val ui = waitFor("error") { s.ui.value.takeIf { it.phase == Phase.Error } }
        assertTrue(ui.message!!.contains("Select some text"))
        assertTrue(out.pasted.isEmpty())
    }

    @Test fun theDialogStaysOpenUntilItIsClosedAndAnyModeCanBeChosenFromIt() {
        val mic = FakeMic(); val out = FakeOutput()
        val s = session(mic, out, FakeStt(listOf({ "hello" })))
        s.start(DefaultModes.dictate)
        waitFor("listening") { s.ui.value.takeIf { it.phase == Phase.Listening } }
        assertFalse(s.ui.value.pinned)
        s.openDialog()
        assertTrue(s.ui.value.pinned && s.ui.value.locked)
        // the dialog's Mode chips can switch in any direction, not just to a bigger chord
        s.upgrade(DefaultModes.edit)
        assertEquals("Edit selection", s.ui.value.mode!!.name)
        s.upgrade(DefaultModes.dictate)
        assertEquals("Dictate", s.ui.value.mode!!.name)
        assertTrue(s.ui.value.pinned)
        s.cancel()
        assertFalse(s.ui.value.pinned)
    }

    @Test fun askAiFromTheDialogTypesTheAnswerNotTheQuestion() {
        val mic = FakeMic(); val out = FakeOutput()
        val llm = FakeLlm { "Thanks for thinking of me, but I can't make it this time." }
        val s = session(mic, out, FakeStt(listOf({ "um how do i politely decline the invite" })), llm)
        s.start(DefaultModes.dictate)
        s.openDialog()
        s.setTemplate(com.example.aikeyboard.core.dictation.VoiceTemplates.ask) // chosen in the dialog
        mic.say(tone(1500) + quiet(1000))
        s.stop()
        waitFor("typed") { out.pasted.firstOrNull() }
        assertEquals(listOf("Thanks for thinking of me, but I can't make it this time."), out.pasted)
        assertTrue("request or a question" in llm.requests.single().system)
        assertTrue("how do i politely decline the invite" in llm.requests.single().user.lowercase())
    }

    @Test fun upgradingTheModeWhileListeningChangesTheTone() {
        val mic = FakeMic(); val out = FakeOutput()
        val llm = FakeLlm { "Hello." }
        val s = session(mic, out, FakeStt(listOf({ "hello" })), llm, bundle = "com.apple.MobileSMS")
        s.start(DefaultModes.dictate)
        s.upgrade(DefaultModes.formal)
        assertEquals("Formal", s.ui.value.mode!!.name)
        mic.say(tone(1000) + quiet(1000))
        s.stop()
        waitFor("typed") { out.pasted.firstOrNull() }
        assertTrue("Polished, professional" in llm.requests.single().system)
    }

    // ---- sounds and the post-insert hook ---------------------------------------------------------------------------------

    private fun soundSession(mic: FakeMic, out: FakeOutput, stt: FakeStt, cues: MutableList<Cue>, inserted: MutableList<String>, gateMs: Int = 0, llm: FakeLlm = FakeLlm { "Hello there." }): DictationSession {
        val pipeline = DictationPipeline({ _, _ -> stt }, ResilientStreamer({ llm }, sleep = {}), { config.app })
        return DictationSession(
            scope, pipeline, { config }, mic, out,
            resultVisibleMs = 30, errorVisibleMs = 600,
            cue = { synchronized(cues) { cues += it } }, cueGateMs = { gateMs }, onInserted = { synchronized(inserted) { inserted += it } },
        )
    }

    @Test fun soundsPlayAtStartWhenListeningEndsAndWhenTheTextIsTyped() {
        val mic = FakeMic(); val out = FakeOutput(); val cues = mutableListOf<Cue>(); val inserted = mutableListOf<String>()
        val s = soundSession(mic, out, FakeStt(listOf({ "hello there" })), cues, inserted)
        s.start(DefaultModes.dictate)
        mic.say(tone(1000) + quiet(1000))
        s.stop()
        waitFor("typed") { out.pasted.firstOrNull() }
        waitFor("cues") { synchronized(cues) { if (cues.size >= 3) cues.toList() else null } }
        assertEquals(listOf(Cue.Start, Cue.Stop, Cue.Inserted), synchronized(cues) { cues.toList() })
        // the typed text is handed on so corrections can be watched for
        assertEquals(listOf("Hello there."), synchronized(inserted) { inserted.toList() })
    }

    @Test fun cancelPlaysTheStopSoundAndTypesNothing() {
        val mic = FakeMic(); val out = FakeOutput(); val cues = mutableListOf<Cue>(); val inserted = mutableListOf<String>()
        val s = soundSession(mic, out, FakeStt(listOf({ "x" })), cues, inserted)
        s.start(DefaultModes.dictate)
        mic.say(tone(500))
        waitFor("start blip") { synchronized(cues) { if (Cue.Start in cues) true else null } }
        s.cancel()
        assertEquals(listOf(Cue.Start, Cue.Stop), synchronized(cues) { cues.toList() })
        assertTrue(inserted.isEmpty())
    }

    @Test fun anErrorPlaysTheErrorSound() {
        val cues = mutableListOf<Cue>()
        val s = soundSession(FakeMic(opens = false), FakeOutput(), FakeStt(emptyList()), cues, mutableListOf())
        s.start(DefaultModes.dictate)
        waitFor("error") { s.ui.value.takeIf { it.phase == Phase.Error } }
        assertEquals(listOf(Cue.Error), synchronized(cues) { cues.toList() })
    }

    @Test fun theStartBlipIsNotMistakenForSpeech() {
        // 140 ms of loud sound (the blip leaking into the microphone), then silence
        val blipThenSilence = tone(140) + quiet(1500)
        val withGate = FakeStt(listOf({ "Thank you" }))
        val s1 = soundSession(FakeMic().also { m -> /* say after start */ }, FakeOutput(), withGate, mutableListOf(), mutableListOf(), gateMs = 200)
        val mic1 = FakeMic(); val s = soundSession(mic1, FakeOutput(), withGate, mutableListOf(), mutableListOf(), gateMs = 200)
        s.start(DefaultModes.dictate)
        mic1.say(blipThenSilence)
        s.stop()
        waitFor("error") { s.ui.value.takeIf { it.phase == Phase.Error } }
        assertEquals(0, withGate.prompts.size, "the blip must not be sent for transcription")
        s1.cancel()

        // without the gate the same audio would have been transcribed
        val noGate = FakeStt(listOf({ "Hello" }))
        val mic2 = FakeMic(); val s2 = soundSession(mic2, FakeOutput(), noGate, mutableListOf(), mutableListOf(), gateMs = 0)
        s2.start(DefaultModes.dictate)
        mic2.say(blipThenSilence)
        s2.stop()
        waitFor("transcribed") { if (noGate.prompts.isNotEmpty()) true else null }
    }
}
