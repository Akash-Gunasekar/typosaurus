package com.example.aikeyboard.core.dictation

import com.example.aikeyboard.core.action.AppSettings
import com.example.aikeyboard.core.action.PromptRenderer
import com.example.aikeyboard.core.provider.ChatRequest
import com.example.aikeyboard.core.provider.LlmEvent
import com.example.aikeyboard.core.provider.LlmException
import com.example.aikeyboard.core.provider.ProviderCatalog
import com.example.aikeyboard.core.provider.ResilientStreamer
import com.example.aikeyboard.core.provider.Transcriber
import com.example.aikeyboard.core.provider.userMessage
import com.example.aikeyboard.core.runner.MetricEvent
import com.example.aikeyboard.core.runner.MetricsSink
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import kotlin.time.TimeSource

/** What [DictationPipeline.polish] produced. [text] is always usable: on any AI failure it is the local clean-up. */
data class Polished(
    val text: String,
    /** True when the AI rewrote the transcript. */
    val enhanced: Boolean,
    /** Why the AI step was skipped or failed, for a one-line notice. */
    val note: String? = null,
    /** "provider · model", for display. */
    val via: String = "",
)

/**
 * Speech → text in two steps, so the transcript can be re-shaped (Granola-style templates) without
 * recording again: [transcribe] sends the audio to a Whisper-compatible endpoint, [polish] cleans it up
 * locally and, unless the style is "As spoken", has the user's AI provider write it properly.
 * Audio and text go only to the providers the user chose; nothing is stored here.
 */
class DictationPipeline(
    private val transcribers: (providerId: String, model: String?) -> Transcriber,
    private val streamer: ResilientStreamer,
    private val settings: () -> AppSettings,
    private val metrics: MetricsSink = MetricsSink.None,
    private val polishTimeoutMs: Long = 25_000,
    private val transcribeTimeoutMs: Long = 60_000,
) {
    private val clock = TimeSource.Monotonic

    /**
     * Raw transcript of [wav] with the personal dictionary's known mis-hearings fixed; "" when nothing was said.
     * [previousText] is what was transcribed just before (a continuing recording), passed as context.
     */
    suspend fun transcribe(wav: ByteArray, previousText: String? = null): String {
        val cfg = settings()
        if (!cfg.consentGiven) throw LlmException(LlmException.Kind.Config, "Open the app and accept the privacy notice first")
        val d = cfg.dictation
        val entries = PersonalDictionary.parse(d.dictionary)
        val model = d.sttModel.ifBlank { ProviderCatalog.find(d.sttProviderId)?.transcriptionModels?.firstOrNull().orEmpty() }
        val started = clock.markNow()
        var failure: LlmException? = null
        try {
            val text = withTimeout(transcribeTimeoutMs) {
                transcribers(d.sttProviderId, d.sttModel).transcribe(wav, d.languageHint, PersonalDictionary.transcriptionPrompt(entries, previousText = previousText))
            }
            return PersonalDictionary.applyReplacements(text, entries)
        } catch (e: TimeoutCancellationException) {
            failure = LlmException(LlmException.Kind.Timeout, "Timed out")
            throw failure
        } catch (e: LlmException) {
            failure = e
            throw e
        } finally {
            metrics.record(
                MetricEvent.Request(
                    d.sttProviderId, model, "dictation_stt", null, started.elapsedNow().inWholeMilliseconds,
                    failure?.kind, failure?.httpCode,
                ),
            )
        }
    }

    /** The transcript as spoken: dictionary, filler-word clean-up and snippets, with no AI and nothing sent anywhere. */
    fun asSpoken(raw: String): String {
        val d = settings().dictation
        val local = SpokenText.clean(PersonalDictionary.applyReplacements(raw, PersonalDictionary.parse(d.dictionary)))
        val protected = Snippets.protect(local, d.snippets)
        return Snippets.restore(protected.text, protected.slots)
    }

    /** Local clean-up for [raw], then the AI rewrite for the chosen [template] and the style of [category]. */
    suspend fun polish(
        raw: String,
        template: VoiceTemplate,
        category: AppCategory,
        beforeCursor: String? = null,
        /** Use this style instead of the one set for [category] (a hotkey that always means "formal"). */
        styleOverride: DictationStyle? = null,
    ): Polished {
        val cfg = settings()
        val d = cfg.dictation
        val entries = PersonalDictionary.parse(d.dictionary)
        val local = SpokenText.clean(PersonalDictionary.applyReplacements(raw, entries))
        val protected = Snippets.protect(local, d.snippets)
        fun plain(note: String? = null) = Polished(Snippets.restore(protected.text, protected.slots), enhanced = false, note = note)

        val style = styleOverride ?: d.styleFor(category)
        if (local.isBlank()) return plain()
        // "As spoken" with the plain template is the offline path: nothing leaves the phone.
        if (template.isPlain && (!d.polish || style == DictationStyle.Raw)) return plain()
        if (!cfg.consentGiven) return plain("Accept the privacy notice in the app to use AI polish")

        val providerId = d.polishProviderId?.takeIf { it.isNotBlank() } ?: cfg.defaultProviderId
        var via = ""
        val spec = DictationPrompts.Spec(
            style, category, template, entries, hasPlaceholders = protected.slots.isNotEmpty(),
            beforeCursor = beforeCursor?.takeIf { d.sendFieldContext },
        )
        val system = DictationPrompts.system(spec)
        val user = DictationPrompts.user(protected.text, spec.beforeCursor)
        val maxTokens = maxOf(template.maxTokens, protected.text.length / 3 + 256).coerceAtMost(4096)

        fun requestFor(id: String): ChatRequest {
            val model = cfg.modelFor(id)
                ?: throw LlmException(LlmException.Kind.Config, "Choose a model for ${ProviderCatalog.find(id)?.displayName ?: id} in Settings")
            if (id == providerId) via = "$id · $model"
            return ChatRequest(
                model = model, system = system, user = user, temperature = 0.2, maxTokens = maxTokens,
                stream = cfg.streaming, quirks = cfg.quirksFor(id, model),
            )
        }

        val started = clock.markNow()
        var failure: LlmException? = null
        try {
            val sb = StringBuilder()
            withTimeout(polishTimeoutMs) {
                streamer.stream(providerId, cfg.fallbackProviderId, ::requestFor).collect { e ->
                    if (e is LlmEvent.Delta) sb.append(e.text)
                }
            }
            val out = PromptRenderer.clean(sb.toString(), protected.text)
            if (out.isBlank()) return plain("AI returned nothing — inserted as spoken")
            if (!Snippets.intact(out, protected.slots)) return plain("AI changed a snippet — inserted as spoken")
            // A plain dictation should never grow much; if it did, the model went off-script.
            if (template.isPlain && out.length > protected.text.length * 2 + 80) return plain("AI added too much — inserted as spoken")
            return Polished(Snippets.restore(out, protected.slots), enhanced = true, via = via)
        } catch (e: TimeoutCancellationException) {
            failure = LlmException(LlmException.Kind.Timeout, "Timed out")
            return plain("AI polish timed out — inserted as spoken")
        } catch (e: CancellationException) {
            throw e
        } catch (e: LlmException) {
            failure = e
            return plain("${e.userMessage()} — inserted as spoken")
        } catch (e: Exception) {
            failure = LlmException(LlmException.Kind.Unknown, "failed")
            return plain("AI polish failed — inserted as spoken")
        } finally {
            val model = cfg.modelFor(providerId).orEmpty()
            metrics.record(
                MetricEvent.Request(
                    providerId, model, "dictation_polish", null, started.elapsedNow().inWholeMilliseconds,
                    failure?.kind, failure?.httpCode,
                ),
            )
        }
    }

    /**
     * Voice edit: apply the spoken [instruction] to [selected]. When the AI could not do it, [Polished.enhanced] is
     * false and [Polished.text] is the unchanged selection, so callers must not replace the selection then.
     */
    suspend fun voiceEdit(instruction: String, selected: String): Polished {
        val cfg = settings()
        val d = cfg.dictation
        val spoken = SpokenText.clean(PersonalDictionary.applyReplacements(instruction, PersonalDictionary.parse(d.dictionary)))
        if (spoken.isBlank() || selected.isBlank()) return Polished(selected, enhanced = false)
        if (!cfg.consentGiven) return Polished(selected, enhanced = false, note = "Accept the privacy notice in the app to use voice edits")

        val providerId = d.polishProviderId?.takeIf { it.isNotBlank() } ?: cfg.defaultProviderId
        val action = DictationActions.voiceEdit
        val (system, user) = PromptRenderer.render(action, mapOf("text" to selected.take(4000), "arg" to spoken))
        var via = ""
        fun requestFor(id: String): ChatRequest {
            val model = cfg.modelFor(id)
                ?: throw LlmException(LlmException.Kind.Config, "Choose a model for ${ProviderCatalog.find(id)?.displayName ?: id} in Settings")
            if (id == providerId) via = "$id · $model"
            return ChatRequest(
                model = model, system = system, user = user, temperature = action.temperature, maxTokens = action.maxTokens,
                stream = cfg.streaming, quirks = cfg.quirksFor(id, model),
            )
        }

        val started = clock.markNow()
        var failure: LlmException? = null
        try {
            val sb = StringBuilder()
            withTimeout(polishTimeoutMs) {
                streamer.stream(providerId, cfg.fallbackProviderId, ::requestFor).collect { e ->
                    if (e is LlmEvent.Delta) sb.append(e.text)
                }
            }
            val out = PromptRenderer.clean(sb.toString(), selected)
            return if (out.isBlank()) Polished(selected, enhanced = false, note = "AI returned nothing")
            else Polished(out, enhanced = true, via = via)
        } catch (e: TimeoutCancellationException) {
            failure = LlmException(LlmException.Kind.Timeout, "Timed out")
            return Polished(selected, enhanced = false, note = "The edit timed out — try again")
        } catch (e: CancellationException) {
            throw e
        } catch (e: LlmException) {
            failure = e
            return Polished(selected, enhanced = false, note = e.userMessage())
        } catch (e: Exception) {
            failure = LlmException(LlmException.Kind.Unknown, "failed")
            return Polished(selected, enhanced = false, note = "The edit failed — try again")
        } finally {
            metrics.record(
                MetricEvent.Request(
                    providerId, cfg.modelFor(providerId).orEmpty(), "dictation_voice_edit", null,
                    started.elapsedNow().inWholeMilliseconds, failure?.kind, failure?.httpCode,
                ),
            )
        }
    }
}
