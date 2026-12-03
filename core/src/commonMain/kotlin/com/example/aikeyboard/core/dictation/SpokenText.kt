package com.example.aikeyboard.core.dictation

/**
 * Local clean-up of a transcript, with no AI call: drops filler words and stutters, turns a few spoken
 * commands into formatting, and capitalises sentences. It is the "As spoken" style, the offline path,
 * and the fallback whenever the AI polish is unavailable, so dictated words are never lost.
 */
object SpokenText {
    private val filler = Regex(
        """(,\s*)?\b(?:um+|uh+|uhm+|erm+)\b(?!-)(\s*[,;])?""",
        RegexOption.IGNORE_CASE,
    )
    private val stutter = Regex(
        """\b(i|a|the|to|of|and|in|is|it|we|you|my|so|but|that|for|on)\s+\1\b""",
        RegexOption.IGNORE_CASE,
    )
    private val newParagraph = Regex("""\s*\bnew paragraph\b[.,]?\s*""", RegexOption.IGNORE_CASE)
    private val newLine = Regex("""\s*\bnew line\b[.,]?\s*""", RegexOption.IGNORE_CASE)
    private val questionMark = Regex("""\s*\bquestion mark\b[.,!]*""", RegexOption.IGNORE_CASE)
    private val exclamation = Regex("""\s*\bexclamation (?:mark|point)\b[.,!]*""", RegexOption.IGNORE_CASE)

    fun clean(raw: String): String {
        var s = raw.trim()
        if (s.isEmpty()) return s
        s = filler.replace(s) { m -> if (m.groups[1] != null && m.groups[2] != null) "," else "" }
        repeat(3) {
            val next = stutter.replace(s) { m -> m.groupValues[1] }
            if (next == s) return@repeat
            s = next
        }
        s = newParagraph.replace(s, "\n\n")
        s = newLine.replace(s, "\n")
        s = questionMark.replace(s, "?")
        s = exclamation.replace(s, "!")
        s = s.replace(Regex("""[ \t]{2,}"""), " ")
            .replace(Regex("""[ \t]+([,.;:!?])"""), "$1")
            .replace(Regex("""[ \t]*\n[ \t]*"""), "\n")
            .trim()
            .trimStart(',', ';')
            .trim()
        return capitalizeSentences(s)
    }

    /** Capitalises the first letter, and the first letter after `. ` `? ` `! ` or a line break. */
    fun capitalizeSentences(text: String): String {
        val out = StringBuilder(text.length)
        var capNext = true
        var sentenceEnded = false
        var letters = 0 // letters in the current word, so "p.m. tomorrow" and "e.g. this" don't start a sentence
        for (c in text) {
            when {
                c == '\n' -> { capNext = true; sentenceEnded = false; letters = 0; out.append(c) }
                c.isWhitespace() -> { if (sentenceEnded) capNext = true; letters = 0; out.append(c) }
                c == '?' || c == '!' -> { sentenceEnded = true; out.append(c) }
                c == '.' -> { sentenceEnded = letters > 2; out.append(c) }
                else -> {
                    out.append(if (capNext && c.isLowerCase()) c.uppercaseChar() else c)
                    if (c.isLetter()) letters++
                    capNext = false
                    sentenceEnded = false
                }
            }
        }
        return out.toString()
    }
}
