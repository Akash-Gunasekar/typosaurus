package com.example.aikeyboard.core.dictation

import kotlinx.serialization.Serializable

/** A voice shortcut: saying [trigger] types [text] (an address, a link, a canned reply). */
@Serializable
data class Snippet(val trigger: String, val text: String)

/**
 * Snippet expansion. The expansion text is never sent to the AI: spoken triggers are swapped for
 * placeholders like `[[S1]]` before the transcript goes out, and the real text is put back afterwards.
 */
object Snippets {
    class Protected(val text: String, val slots: Map<Int, String>)

    private val placeholder = Regex("""\[\[\s*S(\d+)\s*]]""")
    private val trailingPunctuation = charArrayOf('.', '!', '?', ',', ';', ':')

    private fun words(s: String) = s.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }

    fun protect(text: String, snippets: List<Snippet>): Protected {
        val usable = snippets.filter { it.trigger.isNotBlank() && it.text.isNotEmpty() }
            .sortedByDescending { it.trigger.length } // longest first, so "my work email" beats "my email"
        if (usable.isEmpty()) return Protected(text, emptyMap())

        // The whole utterance is the trigger: expand it exactly, without the full stop the recogniser added.
        val bare = words(text.trim().trimEnd(*trailingPunctuation)).joinToString(" ")
        usable.firstOrNull { words(it.trigger).joinToString(" ").equals(bare, ignoreCase = true) }?.let {
            return Protected("[[S1]]", mapOf(1 to it.text))
        }

        var out = text
        val slots = linkedMapOf<Int, String>()
        for (s in usable) {
            val pattern = Regex(
                "\\b" + words(s.trigger).joinToString("\\s+") { Regex.escape(it) } + "\\b",
                RegexOption.IGNORE_CASE,
            )
            out = pattern.replace(out) {
                val id = slots.size + 1
                slots[id] = s.text
                "[[S$id]]"
            }
        }
        return Protected(out, slots)
    }

    fun restore(text: String, slots: Map<Int, String>): String =
        placeholder.replace(text) { m -> slots[m.groupValues[1].toInt()] ?: m.value }

    /** True when every placeholder survived the AI's rewrite exactly once. */
    fun intact(text: String, slots: Map<Int, String>): Boolean {
        val found = placeholder.findAll(text).map { it.groupValues[1].toInt() }.toList()
        return found.size == slots.size && found.toSet() == slots.keys
    }
}
