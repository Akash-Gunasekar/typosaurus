package com.example.aikeyboard.core.dictation

/**
 * A fix the user made to dictated text: [heard] is what the recogniser wrote, [written] what the user changed it to.
 * Case-only changes ("claude" to "Claude") are kept as a spelling to remember, not as a replacement rule.
 */
data class Correction(val heard: String, val written: String) {
    val caseOnly: Boolean get() = heard != written && heard.equals(written, ignoreCase = true)
}

/**
 * Learns from the user editing text that was just typed for them. Works on plain strings: the caller (the desktop
 * app reads the focused text field, a keyboard could read its input connection) supplies the typed text and what
 * the field holds later. Nothing here stores or sends text; only the small [Correction] pairs come out.
 */
object Corrections {
    private val edge = charArrayOf('.', ',', ';', ':', '!', '?', '"', '\'', '(', ')', '[', ']', '“', '”', '‘', '’', '…', '—', '-')

    private fun tokens(s: String): List<String> = s.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    private fun bare(t: String): String = t.trim(*edge)
    private fun key(t: String): String = bare(t).lowercase()

    /**
     * The corrections between [typed] (what was inserted) and [current] (the same region after editing). Only
     * replacements of up to [maxWords] words by up to [maxWords] words count, and only when the new text still looks
     * like a better spelling of the old (see [maxDistance]); rewording ("good" to "excellent"), deleting, adding
     * and punctuation changes are ignored.
     */
    fun learn(typed: String, current: String, maxWords: Int = 3, maxDistance: Double = 0.6): List<Correction> {
        val a = tokens(typed)
        val b = tokens(current)
        if (a.isEmpty() || b.isEmpty() || a.size > MAX_TOKENS || b.size > MAX_TOKENS) return emptyList()
        val ka = a.map(::key)
        val kb = b.map(::key)

        // Longest common subsequence of the words, then the stretches between matches are the edits.
        val n = ka.size
        val m = kb.size
        val lcs = Array(n + 1) { IntArray(m + 1) }
        for (i in n - 1 downTo 0) for (j in m - 1 downTo 0) {
            lcs[i][j] = if (ka[i] == kb[j]) lcs[i + 1][j + 1] + 1 else maxOf(lcs[i + 1][j], lcs[i][j + 1])
        }

        val out = linkedSetOf<Correction>()
        var i = 0
        var j = 0
        val oldRun = mutableListOf<String>()
        val newRun = mutableListOf<String>()
        fun flush() {
            if (oldRun.isNotEmpty() && newRun.isNotEmpty() && oldRun.size <= maxWords) {
                if (newRun.size <= maxWords) {
                    candidate(oldRun, newRun, maxDistance)?.let { out += it }
                } else if (newRun.size > oldRun.size) {
                    // Words typed after the fix ran into the edit: the replacement is at one end of the run.
                    listOf(newRun.take(oldRun.size), newRun.takeLast(oldRun.size))
                        .mapNotNull { candidate(oldRun, it, maxDistance) }
                        .minByOrNull { levenshtein(it.heard.lowercase(), it.written.lowercase()) }
                        ?.let { out += it }
                }
            }
            oldRun.clear(); newRun.clear()
        }
        while (i < n || j < m) {
            when {
                i < n && j < m && ka[i] == kb[j] -> {
                    flush()
                    // same word, different capitalisation: a spelling to remember
                    if (bare(a[i]) != bare(b[j])) out += Correction(bare(a[i]), bare(b[j]))
                    i++; j++
                }
                j < m && (i == n || lcs[i][j + 1] >= lcs[i + 1][j]) -> newRun += b[j++]
                else -> oldRun += a[i++]
            }
        }
        flush()
        if (out.isNotEmpty()) return out.toList()

        // Repeated small words ("a") can confuse the matching above; fall back to the one stretch that differs.
        var head = 0
        while (head < n && head < m && ka[head] == kb[head]) head++
        var tail = 0
        while (tail < n - head && tail < m - head && ka[n - 1 - tail] == kb[m - 1 - tail]) tail++
        val oldMid = a.subList(head, n - tail)
        val newMid = b.subList(head, m - tail)
        if (oldMid.isNotEmpty() && newMid.isNotEmpty() && oldMid.size <= maxWords && newMid.size <= maxWords) {
            candidate(oldMid, newMid, maxDistance)?.let { return listOf(it) }
        }
        return emptyList()
    }

    private fun candidate(old: List<String>, new: List<String>, maxDistance: Double): Correction? {
        val heard = old.joinToString(" ") { bare(it).ifEmpty { it } }.trim()
        val written = new.joinToString(" ") { bare(it).ifEmpty { it } }.trim()
        if (heard.isEmpty() || written.isEmpty() || heard == written) return null
        if (heard.equals(written, ignoreCase = true)) return Correction(heard, written) // only the case changed
        val a = heard.lowercase().filter { !it.isWhitespace() }
        val b = written.lowercase().filter { !it.isWhitespace() }
        if (a.isEmpty() || b.isEmpty()) return null
        val distance = levenshtein(a, b).toDouble() / maxOf(a.length, b.length)
        return if (distance <= maxDistance) Correction(heard, written) else null
    }

    private fun levenshtein(a: String, b: String): Int {
        var prev = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val cur = IntArray(b.length + 1)
            cur[0] = i
            for (j in 1..b.length) {
                cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            }
            prev = cur
        }
        return prev[b.length]
    }

    // ---- dictionary lines ---------------------------------------------------------------------------------------

    /** The dictionary line for [c]: `heard => written`, or just the spelling for a case-only change. */
    fun line(c: Correction): String = if (c.caseOnly) c.written else "${c.heard} => ${c.written}"

    /**
     * [lines] with [c] added. An older rule for the same mis-hearing is replaced; if the dictionary already holds
     * this exact entry the list is returned unchanged (so the caller can tell nothing new was learned).
     */
    fun merge(lines: List<String>, c: Correction): List<String> {
        val new = line(c)
        if (lines.any { it.trim() == new }) return lines
        if (c.caseOnly) {
            return if (lines.any { it.trim() == c.written }) lines else lines + new
        }
        val parsed = lines.map { it to PersonalDictionary.parse(listOf(it)).firstOrNull() }
        val kept = parsed.filterNot { (_, e) -> e != null && e.heard.any { it.equals(c.heard, ignoreCase = true) } }.map { it.first }
        return kept + new
    }

    /** [lines] without the entry for [c] (the popup's Undo). */
    fun remove(lines: List<String>, c: Correction): List<String> = lines.filterNot { it.trim() == line(c) }

    private const val MAX_TOKENS = 1_500
}

/**
 * Finds the typed text again inside a text field's contents after the user has edited it, by remembering a little
 * of the text on either side. If those anchors disappear (the user moved on or deleted around it), [locate] gives null
 * and watching should stop.
 */
class InsertedRegion private constructor(private val prefix: String, private val suffix: String, private val maxLength: Int) {

    fun locate(field: String): String? {
        var from = 0
        while (true) {
            val at = if (prefix.isEmpty()) 0 else field.indexOf(prefix, from)
            if (at < 0) return null
            val start = at + prefix.length
            val end = if (suffix.isEmpty()) field.length else field.indexOf(suffix, start)
            if (end >= start && end - start <= maxLength) return field.substring(start, end)
            if (prefix.isEmpty()) return null
            from = at + 1
        }
    }

    companion object {
        /** Anchors [typed] inside [field]; null when the field does not contain it (the app changed the text). */
        fun anchor(field: String, typed: String, context: Int = 24): InsertedRegion? {
            if (typed.isEmpty()) return null
            val at = field.lastIndexOf(typed)
            if (at < 0) return null
            val end = at + typed.length
            return InsertedRegion(
                field.substring(maxOf(0, at - context), at),
                field.substring(end, minOf(field.length, end + context)),
                maxLength = typed.length * 3 + 200,
            )
        }
    }
}
