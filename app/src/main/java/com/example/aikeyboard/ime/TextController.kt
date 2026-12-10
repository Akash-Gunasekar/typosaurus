package com.example.aikeyboard.ime

import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import com.example.aikeyboard.core.runner.Captured
import com.example.aikeyboard.core.runner.TextPort

/**
 * [TextPort] over a host app's InputConnection. Every call tolerates null / partial data, which
 * host apps return freely (see the compatibility table in the docs).
 */
class TextController(private val ic: () -> InputConnection?) : TextPort {

    override fun commit(text: String) { ic()?.commitText(text, 1) }

    override fun beforeCursor(n: Int): String? = ic()?.getTextBeforeCursor(n, 0)?.toString()

    /** Selection range reported by the host through onUpdateSelection; apps that can't return selected text still report it. */
    var selStart = -1
    var selEnd = -1

    class Selection(val start: Int, val end: Int, val text: String)

    /** The selected text and where it is, or null when nothing is selected. */
    fun selection(): Selection? {
        val conn = ic() ?: return null
        val ex = conn.getExtractedText(ExtractedTextRequest(), 0)
        var start = selStart
        var end = selEnd
        if (ex != null && ex.selectionEnd != ex.selectionStart) {
            start = ex.startOffset + minOf(ex.selectionStart, ex.selectionEnd)
            end = ex.startOffset + maxOf(ex.selectionStart, ex.selectionEnd)
        }
        if (start < 0 || end <= start) return null
        val selected = conn.getSelectedText(0)?.toString()?.takeIf { it.isNotEmpty() }
            ?: ex?.text?.toString()?.let { t ->
                val s = start - ex.startOffset
                val e = end - ex.startOffset
                if (s >= 0 && e <= t.length) t.substring(s, e) else null
            }
            ?: return null
        return if (selected.isBlank()) null else Selection(start, end, selected)
    }

    /** Replaces [sel] with [result] if that text is still there; the cursor ends after [result]. */
    fun replaceSelection(sel: Selection, result: String): Boolean {
        val conn = ic() ?: return false
        conn.finishComposingText()
        conn.beginBatchEdit()
        try {
            conn.setSelection(sel.start, sel.end)
            val now = conn.getSelectedText(0)?.toString()
            if (now != null && now != sel.text) return false // the field changed while listening
            return conn.commitText(result, 1)
        } finally {
            conn.endBatchEdit()
        }
    }

    override fun deleteBefore(count: Int) { ic()?.deleteSurroundingText(count, 0) }

    override fun capture(maxChars: Int): Captured? {
        val conn = ic() ?: return null

        conn.getSelectedText(0)?.toString()?.takeIf { it.isNotBlank() }
            ?.let { return Captured(it.take(maxChars), Captured.Mode.Selection, truncated = it.length > maxChars) }

        val full = wholeField(conn)
        if (full != null && full.isNotBlank() && full.length <= maxChars) {
            return Captured(full, Captured.Mode.WholeField)
        }
        val before = conn.getTextBeforeCursor(maxChars, 0)?.toString()
        return before?.takeIf { it.isNotBlank() }
            ?.let { Captured(it, Captured.Mode.BeforeCursor, truncated = it.length >= maxChars || (full?.length ?: 0) > maxChars) }
    }

    /** The complete field text, or null when the host can't provide all of it (WebViews, partial extraction). */
    private fun wholeField(conn: InputConnection): String? {
        val ex = conn.getExtractedText(ExtractedTextRequest(), 0) ?: return null
        if (ex.startOffset != 0 || ex.partialStartOffset > 0) return null
        return ex.text?.toString()
    }

    override fun replace(captured: Captured, result: String): Boolean {
        val conn = ic() ?: return false
        conn.finishComposingText() // some apps re-apply composing text and would duplicate the result
        conn.beginBatchEdit()
        try {
            return when (captured.mode) {
                Captured.Mode.Selection -> {
                    if (conn.getSelectedText(0)?.toString() != captured.text) return false
                    conn.commitText(result, 1) // replaces the selection
                }
                Captured.Mode.BeforeCursor -> {
                    val now = conn.getTextBeforeCursor(captured.text.length, 0)?.toString()
                    if (now != captured.text) return false // user kept typing
                    conn.deleteSurroundingText(captured.text.length, 0)
                    conn.commitText(result, 1)
                }
                Captured.Mode.WholeField -> {
                    if (wholeField(conn) != captured.text) return false
                    conn.setSelection(0, captured.text.length)
                    conn.commitText(result, 1)
                }
                Captured.Mode.Clipboard -> conn.commitText(result, 1)
            }
        } finally {
            conn.endBatchEdit()
        }
    }
}
