package com.example.aikeyboard.core.dictation

import kotlinx.serialization.Serializable

/** Everything about AI dictation (Settings › Voice). Stored inside [com.example.aikeyboard.core.action.AppSettings]. */
@Serializable
data class DictationSettings(
    /** Auto: AI dictation when the transcription provider has a key, otherwise the phone's own recogniser. */
    val engine: Engine = Engine.Auto,
    val sttProviderId: String = "groq",
    /** Blank = the provider's default transcription model. */
    val sttModel: String = "",
    /** ISO code such as "en" or "ta"; "auto" lets the model detect the language. */
    val language: String = "auto",

    /** Polish the transcript with the AI provider (filler words, self-corrections, style, templates). */
    val polish: Boolean = true,
    /** null = the default provider from Settings › Providers. */
    val polishProviderId: String? = null,
    val template: String = VoiceTemplate.PLAIN_ID,
    /** AppCategory name -> style. */
    val styles: Map<String, DictationStyle> = emptyMap(),

    /** Boost soft or whispered speech before it is sent. */
    val quietBoost: Boolean = true,
    /**
     * Stop by itself after this much silence. 0 (the default) means never: listening continues through pauses
     * until the user taps ■ (insert) or Cancel (discard).
     */
    val silenceStopMs: Int = 0,
    /** Safety limit for one recording. */
    val maxRecordingSeconds: Int = 600,

    /** With text selected, speaking edits it ("make it shorter") instead of typing over it. */
    val commandMode: Boolean = true,
    /** Send the last few words before the cursor so the AI can continue naturally. Off by default. */
    val sendFieldContext: Boolean = false,

    /** Lines: `Word` or `mis-heard, other => Word`. See [PersonalDictionary]. */
    val dictionary: List<String> = emptyList(),
    val snippets: List<Snippet> = emptyList(),
) {
    enum class Engine { Auto, Ai, Phone }

    fun styleFor(category: AppCategory): DictationStyle =
        styles[category.name] ?: AppCategories.defaultStyle(category)

    /** The language code to send, or null for automatic detection. */
    val languageHint: String? get() = language.trim().lowercase().takeIf { it.isNotEmpty() && it != "auto" }
}
