package com.example.aikeyboard.ime

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.example.aikeyboard.AppGraph
import com.example.aikeyboard.core.dictation.AppCategories
import com.example.aikeyboard.core.dictation.AppCategory
import com.example.aikeyboard.core.dictation.DictationPipeline
import com.example.aikeyboard.core.dictation.DictationSettings
import com.example.aikeyboard.core.dictation.PersonalDictionary
import com.example.aikeyboard.core.dictation.Pcm
import com.example.aikeyboard.core.dictation.Polished
import com.example.aikeyboard.core.dictation.VoiceTemplate
import com.example.aikeyboard.core.dictation.VoiceTemplates
import com.example.aikeyboard.core.dictation.Wav
import com.example.aikeyboard.core.provider.LlmException
import com.example.aikeyboard.core.provider.ProviderCatalog
import com.example.aikeyboard.core.provider.needsSettings
import com.example.aikeyboard.core.provider.userMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** What the voice panel and the bar above the keys show. */
sealed interface DictationState {
    data object Idle : DictationState

    data class Listening(
        /** Live words from the phone's recogniser; empty with AI dictation, which transcribes afterwards. */
        val partial: String = "",
        val level: Float = 0f,
        val elapsedMs: Long = 0,
        /** Text is selected: what you say edits it instead of being typed. */
        val editing: Boolean = false,
        val template: VoiceTemplate = VoiceTemplates.clean,
        /** AI dictation (Whisper) is running; false = the phone's own recogniser. */
        val ai: Boolean = true,
    ) : DictationState

    data class Working(val stage: Stage, val editing: Boolean = false) : DictationState {
        enum class Stage { Transcribing, Polishing }
    }

    /** The text is in the field; [raw] is what was heard, kept in memory so it can be re-shaped. */
    data class Done(
        val raw: String,
        val text: String,
        val template: VoiceTemplate,
        val enhanced: Boolean,
        val note: String?,
        /** The selected text was edited by voice: Undo brings it back; nothing to re-shape. */
        val edited: Boolean = false,
    ) : DictationState

    data class Error(
        val message: String,
        /** The audio is still in memory: retry the upload without speaking again. */
        val canRetry: Boolean = false,
        val openSettings: Boolean = false,
    ) : DictationState
}

/** The voice panel replaces the keys while listening, working or showing an error. */
val DictationState.showsPanel: Boolean
    get() = this is DictationState.Listening || this is DictationState.Working || this is DictationState.Error

/**
 * Voice typing, end to end. Records speech (or uses the phone's recogniser), has it transcribed, polishes the
 * text with the user's AI provider and types it into the field, then offers Undo, "as spoken" and
 * re-shaping with other templates. With text selected, speech becomes an edit instruction instead and the
 * edited text replaces the selection. Listening ends only when the user taps ■ or Cancel.
 * Main thread only. Audio is held in memory just until it has been transcribed.
 */
class DictationController(
    private val context: Context,
    private val scope: CoroutineScope,
    private val text: TextController,
    private val graph: AppGraph,
    private val packageName: () -> String?,
    /** AI is allowed in this field (not blocked, locked, password or incognito). */
    private val aiAllowed: () -> Boolean,
) {
    private class Session(
        val ai: Boolean,
        val fieldAi: Boolean,
        /** Text selected when the mic was tapped: what is said edits it. */
        val selection: TextController.Selection?,
        val category: AppCategory,
        var template: VoiceTemplate,
    ) {
        val editing get() = selection != null
    }

    /** [replaced] is the selection a voice edit replaced, so Undo can put it back. */
    private class Inserted(val text: String, val replaced: String? = null)

    private val _state = MutableStateFlow<DictationState>(DictationState.Idle)
    val state: StateFlow<DictationState> = _state

    private val pipeline: DictationPipeline by lazy { graph.newPipeline() }
    private val recorder = AudioRecorder(scope)
    private var phone: VoiceInput? = null
    private var phoneActive = false
    private var phoneStartedAt = 0L
    private var session: Session? = null
    private var inserted: Inserted? = null
    private var lastAudio: ByteArray? = null
    private var job: Job? = null
    private var dismissJob: Job? = null
    private var starting = false

    fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    /** Mic button: starts listening; while listening it does nothing, so only ■ or Cancel ends it. */
    fun start() {
        if (starting || _state.value is DictationState.Working || _state.value is DictationState.Listening) return
        starting = true
        dismissJob?.cancel()
        // Read the selection now, before anything else can move the cursor.
        val selected = text.selection()
        scope.launch {
            try {
                graph.settings.awaitLoaded()
                val d = graph.settings.settings.value.dictation
                val fieldAi = aiAllowed()
                val s = Session(
                    ai = fieldAi && chooseAi(d), fieldAi = fieldAi,
                    selection = selected?.takeIf { d.commandMode && fieldAi },
                    category = AppCategories.of(packageName()), template = VoiceTemplates.find(d.template),
                )
                session = s
                inserted = null
                lastAudio = null
                if (s.ai) startRecording(d, s) else startPhone(d, s)
            } finally {
                starting = false
            }
        }
    }

    /** Auto picks AI dictation only when the transcription provider is ready, so first use never dead-ends. */
    private suspend fun chooseAi(d: DictationSettings): Boolean = when (d.engine) {
        DictationSettings.Engine.Ai -> true
        DictationSettings.Engine.Phone -> false
        DictationSettings.Engine.Auto -> {
            val info = ProviderCatalog.find(d.sttProviderId)
            info != null && info.canTranscribe && (
                !graph.keys.get(info.id).isNullOrBlank() ||
                    (!info.keyRequired && !graph.settings.settings.value.baseUrls[info.id].isNullOrBlank())
                )
        }
    }

    // ---- recording -------------------------------------------------------------------------------

    private fun startRecording(d: DictationSettings, s: Session) {
        val startedAt = SystemClock.elapsedRealtime()
        _state.value = DictationState.Listening(editing = s.editing, template = s.template)
        recorder.start(
            silenceStopMs = 0, maxSeconds = d.maxRecordingSeconds,
            onLevel = { level ->
                (_state.value as? DictationState.Listening)?.let {
                    _state.value = it.copy(level = level, elapsedMs = SystemClock.elapsedRealtime() - startedAt)
                }
            },
            onFinished = { result -> onRecorded(result, s) },
        )
    }

    private fun onRecorded(result: AudioRecorder.Result?, s: Session) {
        if (_state.value !is DictationState.Listening) return // cancelled meanwhile
        if (result == null) {
            _state.value = DictationState.Error("Couldn't use the microphone — is another app recording?")
            return
        }
        if (!result.speechHeard && !Pcm.hasSpeech(result.pcm)) {
            _state.value = DictationState.Error("Didn't hear anything — tap the mic to try again")
            return
        }
        val d = graph.settings.settings.value.dictation
        var pcm = Pcm.trim(result.pcm)
        if (d.quietBoost) pcm = Pcm.normalize(pcm)
        transcribe(Wav.encode(pcm), s)
    }

    private fun transcribe(wav: ByteArray, s: Session) {
        _state.value = DictationState.Working(DictationState.Working.Stage.Transcribing, s.editing)
        job?.cancel()
        job = scope.launch {
            try {
                val raw = pipeline.transcribe(wav)
                lastAudio = null
                if (raw.isBlank()) {
                    _state.value = DictationState.Error("Didn't catch that — tap the mic to try again")
                } else {
                    handleTranscript(raw, s)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: LlmException) {
                lastAudio = wav
                _state.value = DictationState.Error(e.userMessage(), canRetry = !e.needsSettings, openSettings = e.needsSettings)
            } catch (e: Exception) {
                lastAudio = wav
                _state.value = DictationState.Error("Something went wrong — try again", canRetry = true)
            }
        }
    }

    // ---- the phone's own recogniser (no key needed; also used where AI is blocked) ------------------

    private fun startPhone(d: DictationSettings, s: Session) {
        val p = phone ?: VoiceInput(context, ::onPhoneText).also { phone = it; mirror(it) }
        phoneActive = true
        phoneStartedAt = SystemClock.elapsedRealtime()
        _state.value = DictationState.Listening(editing = s.editing, template = s.template, ai = false)
        // The dictionary doubles as recognition hints, so the phone's recogniser also learns your names.
        val terms = PersonalDictionary.parse(d.dictionary).map { it.written }
        p.start(language = d.languageHint, terms = terms)
    }

    private fun mirror(p: VoiceInput) {
        scope.launch {
            p.state.collect { v ->
                if (!phoneActive) return@collect
                val s = session ?: return@collect
                when (v) {
                    is VoiceInput.State.Listening ->
                        _state.value = DictationState.Listening(
                            v.partial, v.level, SystemClock.elapsedRealtime() - phoneStartedAt, s.editing, s.template, ai = false,
                        )
                    is VoiceInput.State.Error -> { phoneActive = false; _state.value = DictationState.Error(v.message) }
                    VoiceInput.State.Idle -> Unit // the result callback follows
                }
            }
        }
    }

    private fun onPhoneText(spoken: String) {
        phoneActive = false
        val s = session ?: return
        job?.cancel()
        job = scope.launch { handleTranscript(spoken, s) }
    }

    // ---- after the words are known ---------------------------------------------------------------------

    private suspend fun handleTranscript(raw: String, s: Session) {
        val d = graph.settings.settings.value.dictation
        s.selection?.let { sel ->
            // Speech is an instruction for the selected text; the edited text replaces it straight away.
            _state.value = DictationState.Working(DictationState.Working.Stage.Polishing, editing = true)
            val edited = pipeline.voiceEdit(raw, sel.text)
            if (!edited.enhanced) {
                _state.value = DictationState.Error(edited.note ?: "Couldn't make that edit — try again")
                return
            }
            if (!text.replaceSelection(sel, edited.text)) {
                _state.value = DictationState.Error("The selected text changed — select it again and retry")
                return
            }
            inserted = Inserted(edited.text, replaced = sel.text)
            _state.value = DictationState.Done(raw, edited.text, s.template, enhanced = true, note = null, edited = true)
            scheduleDismiss()
            return
        }
        if (!s.fieldAi) { // AI is off in this field: type what was heard, cleaned up on the phone only
            insert(Polished(pipeline.asSpoken(raw), enhanced = false), raw, s)
            return
        }
        _state.value = DictationState.Working(DictationState.Working.Stage.Polishing)
        val before = if (d.sendFieldContext) text.beforeCursor(300) else null
        insert(pipeline.polish(raw, s.template, s.category, before), raw, s)
    }

    private fun separator(template: VoiceTemplate): String {
        val last = text.beforeCursor(1)?.lastOrNull() ?: return ""
        return when {
            !template.isPlain -> if (last == '\n') "" else "\n"
            last.isWhitespace() -> ""
            else -> " "
        }
    }

    private fun insert(p: Polished, raw: String, s: Session) {
        if (p.text.isBlank()) {
            _state.value = DictationState.Error("Didn't catch that — tap the mic to try again")
            return
        }
        val out = separator(s.template) + p.text
        text.commit(out)
        inserted = Inserted(out)
        _state.value = DictationState.Done(raw, p.text, s.template, p.enhanced, p.note)
        scheduleDismiss()
    }

    // ---- what the user can do ------------------------------------------------------------------------------

    /** Stop listening and process what was said. */
    fun stop() {
        if (_state.value !is DictationState.Listening) return
        if (session?.ai == true) recorder.stop() else phone?.stop()
    }

    /** Pick the template for this recording (the default lives in Settings › Voice). */
    fun setTemplate(t: VoiceTemplate) {
        session?.template = t
        (_state.value as? DictationState.Listening)?.let { _state.value = it.copy(template = t) }
    }

    /** Re-send the audio that failed to upload. */
    fun retry() {
        val wav = lastAudio
        val s = session
        if (wav != null && s != null) transcribe(wav, s) else start()
    }

    /** Take the dictated text back out of the field. */
    fun undo() {
        val i = inserted ?: return dismiss()
        if (text.beforeCursor(i.text.length) == i.text) {
            text.deleteBefore(i.text.length)
            i.replaced?.let(text::commit)
            inserted = null
            dismiss()
        } else {
            _state.value = DictationState.Error("Text changed — can't undo")
        }
    }

    /** Swap the inserted text for what was literally heard (no AI). */
    fun asSpoken() {
        val d = _state.value as? DictationState.Done ?: return
        if (d.edited) return
        swap(Polished(pipeline.asSpoken(d.raw), enhanced = false), d.raw, d.template)
    }

    /** Re-shape the same transcript with another template (notes, to-do list, email…), without recording again. */
    fun reshape(template: VoiceTemplate) {
        val d = _state.value as? DictationState.Done ?: return
        if (d.edited) return
        val s = session ?: return
        dismissJob?.cancel()
        _state.value = DictationState.Working(DictationState.Working.Stage.Polishing)
        job?.cancel()
        job = scope.launch {
            swap(pipeline.polish(d.raw, template, s.category, null), d.raw, template)
        }
    }

    private fun swap(p: Polished, raw: String, template: VoiceTemplate) {
        val i = inserted
        if (i == null || text.beforeCursor(i.text.length) != i.text) {
            _state.value = DictationState.Error("Text changed — can't re-shape it")
            return
        }
        text.deleteBefore(i.text.length)
        val out = separator(template) + p.text
        text.commit(out)
        inserted = Inserted(out)
        _state.value = DictationState.Done(raw, p.text, template, p.enhanced, p.note)
        scheduleDismiss()
    }

    private fun scheduleDismiss() {
        dismissJob?.cancel()
        dismissJob = scope.launch {
            delay(15_000)
            if (_state.value is DictationState.Done) _state.value = DictationState.Idle
        }
    }

    /** Close the bar or error; the text stays. */
    fun dismiss() {
        dismissJob?.cancel()
        if (_state.value !is DictationState.Listening && _state.value !is DictationState.Working) {
            _state.value = DictationState.Idle
        }
    }

    /** Stop everything and drop the audio. Nothing is typed. */
    fun cancel() {
        recorder.cancel()
        phoneActive = false
        phone?.cancel()
        job?.cancel(); job = null
        dismissJob?.cancel()
        lastAudio = null
        starting = false
        _state.value = DictationState.Idle
    }

    fun destroy() {
        cancel()
        phone?.destroy()
        phone = null
    }
}
