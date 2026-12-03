package com.example.aikeyboard.desktop

import com.example.aikeyboard.core.dictation.Correction
import com.example.aikeyboard.core.dictation.Corrections
import com.example.aikeyboard.core.dictation.InsertedRegion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit
import kotlin.time.TimeSource

/** What the focused text box holds right now. */
sealed interface FieldRead {
    data class Text(val value: String) : FieldRead

    /** A password box: never read. */
    data object Secure : FieldRead

    /** The app doesn't expose its text (many web and Electron apps), or nothing is focused. */
    data object Unsupported : FieldRead
}

fun interface FieldReader {
    suspend fun read(): FieldRead
}

object NoFieldReader : FieldReader {
    override suspend fun read(): FieldRead = FieldRead.Unsupported
}

/**
 * Reads the focused text box of the frontmost app through the macOS accessibility interface (the same
 * "Accessibility" permission that typing needs). Password boxes are reported as [FieldRead.Secure] and never read.
 */
class MacFieldReader : FieldReader {
    private val script = listOf(
        "tell application \"System Events\"",
        "set frontProc to first application process whose frontmost is true",
        "try",
        "set el to value of attribute \"AXFocusedUIElement\" of frontProc",
        "on error",
        "return \"$UNSUPPORTED\"",
        "end try",
        "try",
        "if (value of attribute \"AXSubrole\" of el) is \"AXSecureTextField\" then return \"$SECURE\"",
        "end try",
        "try",
        "set v to value of attribute \"AXValue\" of el",
        "if v is missing value then return \"$UNSUPPORTED\"",
        "return v as text",
        "on error",
        "return \"$UNSUPPORTED\"",
        "end try",
        "end tell",
    )

    override suspend fun read(): FieldRead = withContext(Dispatchers.IO) {
        runCatching {
            val command = mutableListOf("/usr/bin/osascript")
            script.forEach { command += listOf("-e", it) }
            val p = ProcessBuilder(command).redirectErrorStream(false).start()
            val out = p.inputStream.bufferedReader().readText()
            if (!p.waitFor(2, TimeUnit.SECONDS)) { p.destroyForcibly(); return@runCatching FieldRead.Unsupported }
            when (val text = out.removeSuffix("\n")) {
                SECURE -> FieldRead.Secure
                UNSUPPORTED, "" -> FieldRead.Unsupported
                else -> FieldRead.Text(text)
            }
        }.getOrDefault(FieldRead.Unsupported)
    }

    private companion object {
        const val SECURE = "__TYPOSAURUS_SECURE__"
        const val UNSUPPORTED = "__TYPOSAURUS_UNSUPPORTED__"
    }
}

/**
 * After text has been typed for the user, keeps an eye on the text box for a while. When the user fixes a word and
 * stops editing for [settleMs], the fix is reported as a [Correction]. Only the typed text and what the box holds
 * around it are compared, in memory; nothing is stored except the learned pair, and watching ends when the user
 * moves to another field or app, when the box is a password box, or after [watchMs].
 */
class CorrectionWatcher(
    private val scope: CoroutineScope,
    private val reader: FieldReader,
    private val pollMs: Long = 700,
    private val settleMs: Long = 1_200,
    private val watchMs: Long = 60_000,
    private val startDelayMs: Long = 450,
    private val onCorrection: suspend (Correction) -> Unit,
) {
    private var job: Job? = null

    fun watch(typed: String) {
        job?.cancel()
        job = scope.launch { run(typed) }
    }

    fun stop() {
        job?.cancel()
        job = null
    }

    private suspend fun run(typed: String) {
        delay(startDelayMs) // the other app applies the paste
        val first = reader.read() as? FieldRead.Text ?: return
        val region = InsertedRegion.anchor(first.value, typed) ?: return
        val clock = TimeSource.Monotonic
        val started = clock.markNow()
        var baseline = typed
        var last = typed
        var changedAt = clock.markNow()
        while (started.elapsedNow().inWholeMilliseconds < watchMs) {
            delay(pollMs)
            val now = reader.read() as? FieldRead.Text ?: return
            val current = region.locate(now.value) ?: return // moved on
            if (current != last) { last = current; changedAt = clock.markNow() }
            if (current != baseline && changedAt.elapsedNow().inWholeMilliseconds >= settleMs) {
                val found = Corrections.learn(baseline, current)
                baseline = current
                found.forEach { onCorrection(it) }
            }
        }
    }
}

/** Adds a learned correction to the dictionary, shows the popup, and undoes it on request. */
class LearningCoordinator(
    private val store: ConfigStore,
    private val session: DictationSession,
    private val cue: (Cue) -> Unit,
    private val learningMs: Long = 650,
) {
    suspend fun learned(c: Correction) {
        val before = store.config.value.app.dictation.dictionary
        if (Corrections.merge(before, c) == before) return // already known: nothing to say
        session.showLearning()
        delay(learningMs)
        store.updateApp { app -> app.copy(dictation = app.dictation.copy(dictionary = Corrections.merge(app.dictation.dictionary, c))) }
        session.showLearned(c)
        cue(Cue.Learned)
    }

    fun undo(c: Correction) {
        store.updateApp { app -> app.copy(dictation = app.dictation.copy(dictionary = Corrections.remove(app.dictation.dictionary, c))) }
        session.dismissLearned()
    }
}
