package com.example.aikeyboard.core.dictation

/**
 * A word the user wants spelled a certain way. [heard] lists wrong spellings the recogniser tends to
 * produce ("type a saurus" for Typosaurus); it may be empty.
 */
data class DictionaryEntry(val written: String, val heard: List<String> = emptyList())

/**
 * The personal dictionary (Wispr Flow's "Dictionary"). Stored as plain lines: `Typosaurus` or
 * `type a saurus, typo saurus => Typosaurus`. It is used three ways: as a vocabulary hint for the
 * transcription model, as exact replacements on the transcript, and as spellings the AI must keep.
 */
object PersonalDictionary {
    private val arrows = listOf("=>", "->", "→")

    fun parse(lines: List<String>): List<DictionaryEntry> = lines.mapNotNull { line ->
        val l = line.trim()
        if (l.isEmpty()) return@mapNotNull null
        val arrow = arrows.firstOrNull { it in l }
        if (arrow == null) {
            DictionaryEntry(l)
        } else {
            val written = l.substringAfter(arrow).trim()
            val heard = l.substringBefore(arrow).split(',').map { it.trim() }.filter { it.isNotEmpty() }
            if (written.isEmpty()) null else DictionaryEntry(written, heard)
        }
    }.distinctBy { it.written.lowercase() to it.heard }

    /** Short vocabulary sentence for the transcription model's `prompt` field; null when there is nothing to say. */
    fun transcriptionPrompt(entries: List<DictionaryEntry>, maxChars: Int = 500, previousText: String? = null): String? {
        val vocabulary = StringBuilder("Vocabulary: ")
        var first = true
        // With text before it, leave room (about 100 characters) for that context.
        val vocabularyBudget = if (previousText.isNullOrBlank()) maxChars else maxChars - 100
        for (e in entries.map { it.written }.distinct()) {
            val add = (if (first) "" else ", ") + e
            if (vocabulary.length + add.length + 1 > vocabularyBudget) break
            vocabulary.append(add); first = false
        }
        val vocab = if (first) "" else vocabulary.append('.').toString()
        // What was said just before continues the sentence: it helps the model with names, casing and punctuation.
        val context = previousText?.trim()?.takeLast(maxOf(0, minOf(200, maxChars - vocab.length - 1))).orEmpty()
        return listOf(vocab, context).filter { it.isNotEmpty() }.joinToString(" ").ifEmpty { null }
    }

    /**
     * The phone's recogniser returns several guesses. Prefer the one that contains the most of the user's own
     * [terms] (names, jargon); otherwise keep the recogniser's first choice.
     */
    fun pickBest(candidates: List<String>, terms: List<String>): String? {
        val usable = candidates.filter { it.isNotBlank() }
        if (usable.size < 2 || terms.isEmpty()) return usable.firstOrNull()
        val wanted = terms.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.distinct()
        fun score(c: String): Int { val l = c.lowercase(); return wanted.count { it in l } }
        return usable.maxByOrNull { score(it) * 10 - usable.indexOf(it) }
    }

    /** Swaps known mis-hearings for the written form (whole words, any case). */
    fun applyReplacements(text: String, entries: List<DictionaryEntry>): String {
        var out = text
        for (e in entries) for (heard in e.heard) {
            out = patternFor(heard).replace(out) { e.written }
        }
        return out
    }

    private fun isWordChar(c: Char) = c.isLetterOrDigit() || c == '_'

    private fun patternFor(phrase: String): Regex {
        val words = phrase.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val body = words.joinToString("\\s+") { Regex.escape(it) }
        val start = if (isWordChar(phrase.trim().first())) "\\b" else ""
        val end = if (isWordChar(phrase.trim().last())) "\\b" else ""
        return Regex(start + body + end, RegexOption.IGNORE_CASE)
    }
}
