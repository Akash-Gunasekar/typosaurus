package com.example.aikeyboard.desktop

import com.example.aikeyboard.core.dictation.AppCategory
import com.example.aikeyboard.core.dictation.Correction
import com.example.aikeyboard.core.dictation.DictationPipeline
import com.example.aikeyboard.core.dictation.DictationStyle
import com.example.aikeyboard.core.dictation.Hallucinations
import com.example.aikeyboard.core.dictation.Pcm
import com.example.aikeyboard.core.dictation.Segmenter
import com.example.aikeyboard.core.dictation.VoiceTemplate
import com.example.aikeyboard.core.dictation.VoiceTemplates
import com.example.aikeyboard.core.dictation.Wav
import com.example.aikeyboard.core.provider.LlmException
import com.example.aikeyboard.core.provider.needsSettings
import com.example.aikeyboard.core.provider.userMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class Phase {
    Idle, Listening, Transcribing, Polishing, Done, Error,

    /** A correction was noticed and is being added to the dictionary. */
    Learning,

    /** "Added to dictionary: heard → written", with Undo. */
    Learned,
}

/** Everything the overlay shows. */
data class OverlayUi(
    val phase: Phase = Phase.Idle,
    val mode: HotkeyMode? = null,
    /** Hands-free: a quick tap was made, so listening goes on until the hotkey is pressed again. */
    val locked: Boolean = false,
    /** The dialog was opened with a double tap: it stays open (hovering is not needed) until you insert or cancel. */
    val pinned: Boolean = false,
    /** Recent loudness, newest last, for the scrolling waveform. */
    val levels: List<Float> = emptyList(),
    /** Words recognised so far (finished utterances). */
    val heard: String = "",
    /** An utterance is being transcribed right now. */
    val working: Boolean = false,
    /** What was typed (or the edited selection). */
    val result: String = "",
    /** An error, or a short notice such as "AI polish timed out — typed as spoken". */
    val message: String? = null,
    val openSettings: Boolean = false,
    /** Choices made in the overlay for this recording; null = follow the mode. */
    val style: DictationStyle? = null,
    val template: VoiceTemplate = VoiceTemplates.clean,
    val category: AppCategory = AppCategory.Other,
    /** The correction just learned (while [phase] is [Phase.Learned]). */
    val learned: Correction? = null,
) {
    val isActive: Boolean get() = phase == Phase.Listening || phase == Phase.Transcribing || phase == Phase.Polishing
}

/**
 * One dictation, from hotkey to typed text. Audio is cut at pauses and each utterance is transcribed while the
 * user is still talking (that is the live text); when they finish only the last bit is left to wait for, then the
 * whole text is polished (style, template) and typed into the focused app.
 */
class DictationSession(
    private val scope: CoroutineScope,
    private val pipeline: DictationPipeline,
    private val config: () -> DesktopConfig,
    private val mic: MicSource,
    private val output: TextOutput,
    /** Which kind of app is in front when dictation starts (so the tone can follow it). */
    private val appCategory: suspend () -> AppCategory = { AppCategory.Other },
    /** True while a modifier key is still held; typing waits for this to clear so ⌘V isn't turned into ⌃⌥⌘V. */
    private val modifiersDown: () -> Boolean = { false },
    private val resultVisibleMs: Long = 2_600,
    private val errorVisibleMs: Long = 4_000,
    private val maxRecordingMs: Long = 10 * 60_000,
    /** Plays the sound for a moment (a no-op when sounds are off). */
    private val cue: (Cue) -> Unit = {},
    /** How long the "listening" blip lasts; the microphone is muted for that long so the cue is not transcribed. */
    private val cueGateMs: () -> Int = { 0 },
    /** Called with the typed text once it is in the app (the desktop app starts watching for corrections). */
    private val onInserted: (String) -> Unit = {},
    private val learnedVisibleMs: Long = 5_000,
) {
    private val _ui = MutableStateFlow(OverlayUi())
    val ui: StateFlow<OverlayUi> = _ui

    private var job: Job? = null
    private var learnJob: Job? = null
    private var finish: CompletableDeferred<Boolean>? = null
    @Volatile private var mode: HotkeyMode? = null

    val isActive: Boolean get() = _ui.value.isActive

    fun start(initial: HotkeyMode) {
        job?.cancel()
        mic.stop()
        mode = initial
        learnJob?.cancel()
        val done = CompletableDeferred<Boolean>()
        finish = done
        _ui.value = OverlayUi(phase = Phase.Listening, mode = initial, template = VoiceTemplates.find(initial.template))
        job = scope.launch { run(done) }
    }

    /** More keys were added while holding: switch to the bigger chord's mode (kept even if a key is let go first). */
    fun upgrade(next: HotkeyMode) {
        if (!isActive) return
        mode = next
        _ui.update { it.copy(mode = next, template = if (it.template.id == VoiceTemplates.find(it.mode?.template).id) VoiceTemplates.find(next.template) else it.template) }
    }

    fun lock() { if (isActive) _ui.update { it.copy(locked = true) } }

    /** A double tap of the hotkey: keep listening hands-free and open the dialog (tone, format, mode) until it is closed. */
    fun openDialog() { if (isActive) _ui.update { it.copy(locked = true, pinned = true) } }

    /** Finish and type. */
    fun stop() { finish?.complete(true) }

    /** Drop everything; nothing is typed. */
    fun cancel() {
        if (isActive) cue(Cue.Stop)
        finish?.complete(false)
        job?.cancel()
        job = null
        mic.stop()
        _ui.value = OverlayUi()
    }

    fun setStyle(style: DictationStyle?) = _ui.update { it.copy(style = style) }

    fun setTemplate(template: VoiceTemplate) = _ui.update { it.copy(template = template) }

    private suspend fun run(done: CompletableDeferred<Boolean>) = coroutineScope {
        val frames = Channel<ShortArray>(Channel.UNLIMITED)
        val segments = Channel<ShortArray>(Channel.UNLIMITED)
        val heard = mutableListOf<String>()
        var lastError: LlmException? = null
        var micLoudest = 0.0

        if (!mic.start { frame, n -> frames.trySend(frame.copyOf(n)) }) {
            fail("Couldn't open the microphone. Allow it in System Settings › Privacy & Security › Microphone.", openSettings = false)
            return@coroutineScope
        }
        val category = async { appCategory() }
        val gateFrames = cueGateMs() / 20
        ensureActive() // cancelled while the microphone was opening: no start blip after the stop blip
        cue(Cue.Start)

        val processor = launch(Dispatchers.Default) {
            val segmenter = Segmenter()
            var samples = 0L
            var peak = 0f
            var loudest = 0.0
            var count = 0
            var skipped = 0
            for (frame in frames) {
                if (skipped < gateFrames) { skipped++; continue } // the start blip is playing: don't record it
                val rms = Pcm.rms(frame)
                loudest = maxOf(loudest, rms)
                peak = maxOf(peak, Pcm.level(rms))
                if (++count % 2 == 0) { // one bar every 40 ms
                    val level = peak
                    peak = 0f
                    _ui.update { it.copy(levels = (it.levels + level).takeLast(MAX_BARS)) }
                }
                segmenter.feed(frame, frame.size)?.let { segments.send(it) }
                samples += frame.size
                if (samples * 1000L / Pcm.SAMPLE_RATE >= maxRecordingMs) done.complete(true)
            }
            segmenter.flush()?.let { segments.send(it) }
            micLoudest = loudest
            segments.close()
        }

        val worker = launch {
            var previous = ""
            for (segment in segments) {
                _ui.update { it.copy(working = true) }
                try {
                    val audio = if (config().app.dictation.quietBoost) Pcm.normalize(segment) else segment
                    val text = pipeline.transcribe(Wav.encode(audio), previous)
                    if (text.isNotBlank() && !Hallucinations.isNoise(text, Pcm.durationMs(segment.size))) {
                        heard += text
                        previous = text
                        _ui.update { it.copy(heard = heard.joinToString(" ")) }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: LlmException) {
                    lastError = e
                } catch (e: Exception) {
                    lastError = LlmException(LlmException.Kind.Unknown, "failed")
                }
                _ui.update { it.copy(working = false) }
            }
        }

        val insert = try {
            done.await()
        } finally {
            mic.stop()
            frames.close()
        }
        if (insert) cue(Cue.Stop)
        if (!insert) {
            processor.cancel(); worker.cancel()
            return@coroutineScope
        }

        _ui.update { it.copy(phase = Phase.Transcribing, working = true) }
        processor.join()
        worker.join()
        _ui.update { it.copy(working = false) }

        val raw = heard.joinToString(" ").trim()
        if (raw.isEmpty()) {
            val e = lastError
            fail(e?.userMessage() ?: nothingHeardMessage(micLoudest), openSettings = e?.needsSettings == true)
            return@coroutineScope
        }

        val ui = _ui.value
        val active = mode ?: return@coroutineScope
        val text: String
        var note: String? = null
        when (active.kind) {
            ModeKind.Dictate -> {
                _ui.update { it.copy(phase = Phase.Polishing) }
                val polished = pipeline.polish(
                    raw, ui.template, category.await(),
                    styleOverride = ui.style ?: active.style,
                )
                text = polished.text
                note = polished.note
            }
            ModeKind.Edit -> {
                _ui.update { it.copy(phase = Phase.Polishing) }
                awaitModifiersReleased()
                val selected = output.copySelection()
                if (selected == null) {
                    fail("Select some text first, then hold the edit hotkey and say what to change.", openSettings = false)
                    return@coroutineScope
                }
                val edited = pipeline.voiceEdit(raw, selected)
                if (!edited.enhanced) {
                    fail(edited.note ?: "Couldn't make that edit.", openSettings = false)
                    return@coroutineScope
                }
                text = edited.text
            }
        }
        if (text.isBlank()) {
            fail("Nothing to type.", openSettings = false)
            return@coroutineScope
        }

        awaitModifiersReleased()
        output.paste(text)
        val where = category.await()
        _ui.update { it.copy(phase = Phase.Done, result = text, message = note, category = where) }
        cue(Cue.Inserted)
        onInserted(text)
        delay(resultVisibleMs)
        if (_ui.value.phase == Phase.Done) _ui.value = OverlayUi()
    }

    private suspend fun awaitModifiersReleased() {
        var waited = 0
        while (modifiersDown() && waited < 1_500) { delay(25); waited += 25 }
    }

    /** A correction was noticed: show "learning…" (ignored while a dictation is in progress). */
    fun showLearning() {
        if (isActive) return
        _ui.value = OverlayUi(phase = Phase.Learning)
    }

    /** The correction was added to the dictionary: show it for a few seconds, with Undo. */
    fun showLearned(correction: Correction) {
        if (isActive) return
        _ui.value = OverlayUi(phase = Phase.Learned, learned = correction)
        learnJob?.cancel()
        learnJob = scope.launch {
            delay(learnedVisibleMs)
            if (_ui.value.phase == Phase.Learned) _ui.value = OverlayUi()
        }
    }

    fun dismissLearned() {
        learnJob?.cancel()
        if (_ui.value.phase == Phase.Learned || _ui.value.phase == Phase.Learning) _ui.value = OverlayUi()
    }

    private suspend fun fail(message: String, openSettings: Boolean) {
        cue(Cue.Error)
        _ui.update { it.copy(phase = Phase.Error, message = message, openSettings = openSettings, working = false) }
        delay(errorVisibleMs)
        if (_ui.value.phase == Phase.Error) _ui.value = OverlayUi()
    }

    private companion object {
        const val MAX_BARS = 44
    }
}

/** RMS below this for a whole recording is digital silence: a muted or switched-off microphone, not a quiet room. */
internal const val SILENT_MIC_RMS = 5.0

/** What to say when nothing was recognized: a muted microphone needs a different fix than mumbling. */
internal fun nothingHeardMessage(loudestRms: Double): String =
    if (loudestRms < SILENT_MIC_RMS) {
        if (Platform.isWindows) "Your microphone is silent. It may be muted: press the mic-mute key (often F4) or unmute it in Sound settings."
        else "Your microphone is silent. It may be muted or switched off in your sound settings."
    } else "Didn't catch that — hold the hotkey and speak."
