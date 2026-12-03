package com.example.aikeyboard.core.dictation

import com.example.aikeyboard.core.action.Action

/**
 * What the spoken words become. Granola turns rough notes plus a transcript into a structured note with a
 * template; here the same transcript can be re-shaped into any template after it has been inserted.
 */
data class VoiceTemplate(
    val id: String,
    val name: String,
    val icon: String,
    /** How to shape the text; "" for the plain dictation template, which only follows the style. */
    val shape: String,
    val maxTokens: Int = 1024,
) {
    val isPlain: Boolean get() = id == PLAIN_ID

    companion object {
        const val PLAIN_ID = "clean"

        /** The spoken words are a question or request, and the answer is typed instead of the words. */
        const val ASK_ID = "ask"
    }
}

object VoiceTemplates {
    val clean = VoiceTemplate(VoiceTemplate.PLAIN_ID, "Dictation", "✍️", shape = "")
    val notes = VoiceTemplate(
        "notes", "Notes", "📝", maxTokens = 1536,
        shape = "Shape it as short bullet-point notes ('- ' bullets), one idea per bullet, keeping every fact, name, number and date.",
    )
    val meeting = VoiceTemplate(
        "meeting", "Meeting notes", "🗒️", maxTokens = 2048,
        shape = "Shape it as meeting notes with these headings, omitting any that have nothing under them: " +
            "'Summary' (2–3 sentences), 'Decisions' (bullets), 'Action items' (bullets: task — owner — due date, only what was said).",
    )
    val todo = VoiceTemplate(
        "todo", "To-do list", "✅", maxTokens = 1024,
        shape = "Shape it as a checklist, one task per line, each starting with '- [ ] ' and phrased as a short imperative. Keep due dates and names that were mentioned.",
    )
    val email = VoiceTemplate(
        "email", "Email", "✉️", maxTokens = 2048,
        shape = "Shape it as an email body: a greeting (use the recipient's name only if it was said, otherwise 'Hi,'), short paragraphs, and a closing such as 'Thanks,' without a name. No subject line.",
    )
    val message = VoiceTemplate(
        "message", "Message", "💬", maxTokens = 512,
        shape = "Shape it as one short chat message that says the same thing in as few words as possible.",
    )
    val summary = VoiceTemplate(
        "summary", "Summary", "🔎", maxTokens = 512,
        shape = "Summarise it in one to three sentences that keep the key facts, names and numbers.",
    )

    /** Not a re-shaping of what was said but an answer to it: "what's a polite way to decline?" types the reply. */
    val ask = VoiceTemplate(
        VoiceTemplate.ASK_ID, "Ask AI", "🤖", maxTokens = 2048,
        shape = "Treat what was said as a request or question and write the answer or the finished text.",
    )

    val all: List<VoiceTemplate> = listOf(clean, notes, meeting, todo, email, message, summary, ask)

    fun find(id: String?): VoiceTemplate = all.firstOrNull { it.id == id } ?: clean
}

/** Ad-hoc actions that ride on the normal shortcut runner (preview, accept, undo). */
object DictationActions {
    /**
     * Voice edit ("Command Mode"): the user selects text and says what to change. The spoken instruction
     * arrives as `{arg}`; the selected text is the data.
     */
    val voiceEdit = Action(
        id = "voice_edit", name = "Voice edit", icon = "🎙️", keyword = "voiceedit", inToolbar = false,
        temperature = 0.3, maxTokens = 2048,
        systemPrompt = "You are a text editor. Apply the spoken instruction to the text and return the edited text. " +
            "The instruction was dictated, so it may be informal or contain filler words; follow its intent. " +
            "Keep everything the instruction does not mention, including the language. " + Action.DATA_NOTE +
            " Return ONLY the edited text, with no quotes, notes or explanations.",
        userTemplate = "Instruction: {arg}\n\n<text>\n{text}\n</text>",
    )
}
