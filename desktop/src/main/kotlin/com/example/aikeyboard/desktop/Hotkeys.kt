package com.example.aikeyboard.desktop

import com.example.aikeyboard.core.dictation.DictationStyle
import com.example.aikeyboard.core.dictation.VoiceTemplate
import kotlinx.serialization.Serializable

/** The keys that can be part of a hotkey. Every other key is [Other]: it only matters for ignoring accidents. */
@Serializable
enum class Key(val symbol: String) {
    Ctrl("⌃"), Alt("⌥"), Shift("⇧"), Cmd("⌘"), Space("Space"), Esc("Esc"), Other("?");

    /** How the key is written: Mac symbols on a Mac, words on Windows and Linux (the ⌘ position is the Windows key). */
    fun label(mac: Boolean): String = if (mac) symbol else when (this) {
        Ctrl -> "Ctrl"
        Alt -> "Alt"
        Shift -> "Shift"
        Cmd -> "Win"
        else -> symbol
    }

    companion object {
        val modifiers = listOf(Ctrl, Alt, Shift, Cmd)
    }
}

@Serializable
enum class ModeKind {
    /** Speak and the text is typed where the cursor is. */
    Dictate,
    /** Select text, speak what to change ("make it shorter"), and the selection is replaced. */
    Edit,
}

/**
 * One way of using the voice hotkey: the keys that start it and what it does. Holding more keys switches to the
 * mode with the bigger chord, so ⌃⌥ can mean "dictate" and ⌃⌥⇧ "dictate formally" without lifting a finger.
 */
@Serializable
data class HotkeyMode(
    val id: String,
    val name: String,
    val chord: Set<Key>,
    val kind: ModeKind = ModeKind.Dictate,
    val template: String = VoiceTemplate.PLAIN_ID,
    /** null = the style set for the kind of app you are typing in. */
    val style: DictationStyle? = null,
    val enabled: Boolean = true,
) {
    /** "⌃⌥" on a Mac, "Ctrl+Win" on Windows. */
    fun chordLabel(mac: Boolean = Platform.isMac): String =
        chord.sortedBy { it.ordinal }.joinToString(if (mac) "" else "+") { it.label(mac) }
}

object DefaultModes {
    // Mac (and Linux): ⌃⌥, and ⇧ or ⌘ added for the other modes.
    val dictate = HotkeyMode("dictate", "Dictate", setOf(Key.Ctrl, Key.Alt))
    val formal = HotkeyMode("formal", "Formal", setOf(Key.Ctrl, Key.Alt, Key.Shift), style = DictationStyle.Formal)
    val edit = HotkeyMode("edit", "Edit selection", setOf(Key.Ctrl, Key.Alt, Key.Cmd), kind = ModeKind.Edit)
    val all = listOf(dictate, formal, edit)

    // Windows: Ctrl+Alt is AltGr on many keyboard layouts (it would fire while typing "@" or "€"), so the default is
    // Ctrl+Win instead, with Shift or Alt added for the other modes. Letting go of Win after Ctrl was held does not
    // open the Start menu.
    val windows = listOf(
        HotkeyMode("dictate", "Dictate", setOf(Key.Ctrl, Key.Cmd)),
        HotkeyMode("formal", "Formal", setOf(Key.Ctrl, Key.Cmd, Key.Shift), style = DictationStyle.Formal),
        HotkeyMode("edit", "Edit selection", setOf(Key.Ctrl, Key.Cmd, Key.Alt), kind = ModeKind.Edit),
    )

    fun forThisComputer(): List<HotkeyMode> = if (Platform.isWindows) windows else all
}

/** A warning about keys that clash with something the system does, or null. Shown when the user picks keys. */
fun chordWarning(chord: Set<Key>, windows: Boolean): String? {
    val mods = chord.filter { it in Key.modifiers }.toSet()
    return when {
        mods.size < 2 -> "Use at least two keys (for example Ctrl and Shift) so it can't fire by accident."
        windows && mods == setOf(Key.Ctrl, Key.Alt) -> "Ctrl+Alt is AltGr on many keyboard layouts, so this may fire while you type characters like @ or €."
        windows && (mods == setOf(Key.Ctrl, Key.Shift) || mods == setOf(Key.Alt, Key.Shift)) -> "Windows uses this to switch keyboard layouts if you have more than one."
        !windows && mods == setOf(Key.Ctrl, Key.Shift) -> null
        else -> null
    }
}

/**
 * Captures a new hotkey: the user holds the keys they want and lets go. Whatever modifier keys were down together at
 * the most is the chord. One key alone is refused (too easy to hit by accident), and Esc cancels.
 */
class ChordRecorder {
    sealed interface Result {
        data class Done(val chord: Set<Key>) : Result
        data object TooFewKeys : Result
        data object Cancelled : Result
    }

    private val down = mutableSetOf<Key>()
    private val seen = linkedSetOf<Key>()

    fun keyDown(key: Key): Result? {
        if (key == Key.Esc) return Result.Cancelled
        if (key in Key.modifiers) { down += key; seen += key }
        return null
    }

    fun keyUp(key: Key): Result? {
        down -= key
        if (down.isNotEmpty() || seen.isEmpty()) return null
        return if (seen.size >= 2) Result.Done(seen.toSet()) else Result.TooFewKeys
    }
}

/** What the hotkey machinery asks the app to do. */
sealed interface HotkeyEvent {
    data class Start(val mode: HotkeyMode) : HotkeyEvent

    /** More keys were added while holding: the bigger chord's mode takes over. */
    data class Upgrade(val mode: HotkeyMode) : HotkeyEvent

    /** A quick tap: keep listening hands-free until the hotkey is pressed again. */
    data object Lock : HotkeyEvent

    /** A quick double tap: open the dialog (tone, format, mode); listening goes on hands-free. */
    data object Dialog : HotkeyEvent

    /** Finish and type. */
    data object Stop : HotkeyEvent

    /** Esc, or the keys were pressed by accident (Cmd-Tab, window shortcuts). Nothing is typed. */
    data object Cancel : HotkeyEvent
}

/**
 * Turns raw key presses into [HotkeyEvent]s. Pure logic with no clock or OS access (the caller passes the time),
 * so it is fully unit-tested.
 *
 * - Hold the chord: listening starts; release all its keys: it ends (push to talk).
 * - Tap the chord (shorter than [tapMs]): hands-free until the chord is pressed again.
 * - Tap it twice quickly (the second press within [doubleTapMs] of the first tap): the dialog opens instead, with the
 *   same tone / format / mode choices as hovering the pill; the next press then finishes.
 * - Any other key within [accidentMs] of starting cancels, so Cmd-Tab and friends never type anything.
 * - Esc cancels at any time.
 * - The chord must match exactly: extra keys held (⌃⌥ plus a letter) never start a session.
 */
class ChordTracker(
    private val modes: () -> List<HotkeyMode>,
    private val tapMs: Long = 300,
    private val accidentMs: Long = 400,
    private val doubleTapMs: Long = 450,
) {
    private sealed interface Phase {
        data object Idle : Phase
        class Held(val mode: HotkeyMode, val since: Long) : Phase
        class Locked(val mode: HotkeyMode, val since: Long, var dialogOpen: Boolean = false) : Phase
    }

    private var phase: Phase = Phase.Idle
    private val pressed = mutableSetOf<Key>()
    private var others = 0
    /** After a stop or cancel, ignore chords until every key has been let go. */
    private var waitForRelease = false

    val isActive: Boolean @Synchronized get() = phase !is Phase.Idle

    /** Modifier keys currently down (used to wait before typing, so the typed text isn't turned into shortcuts). */
    val modifiersDown: Boolean @Synchronized get() = pressed.any { it in Key.modifiers }

    private fun enabled() = modes().filter { it.enabled && it.chord.isNotEmpty() }

    private fun exactMatch(): HotkeyMode? = if (others > 0) null else enabled().firstOrNull { it.chord == pressed }

    private fun isChordKey(key: Key) = enabled().any { key in it.chord }

    @Synchronized
    fun keyDown(key: Key, nowMs: Long): HotkeyEvent? {
        if (key == Key.Other || (key != Key.Esc && !isChordKey(key))) {
            others++
            val held = phase as? Phase.Held
            if (held != null && nowMs - held.since < accidentMs) return cancel()
            return null
        }
        if (key == Key.Esc) {
            pressed += key
            return if (phase !is Phase.Idle) cancel() else null
        }
        pressed += key
        return when (val p = phase) {
            Phase.Idle -> {
                val match = if (waitForRelease) null else exactMatch()
                if (match != null) {
                    phase = Phase.Held(match, nowMs)
                    HotkeyEvent.Start(match)
                } else null
            }
            is Phase.Held -> {
                val bigger = exactMatch()
                if (bigger != null && bigger.chord.size > p.mode.chord.size && bigger.chord.containsAll(p.mode.chord)) {
                    phase = Phase.Held(bigger, p.since)
                    HotkeyEvent.Upgrade(bigger)
                } else null
            }
            is Phase.Locked -> if (exactMatch() != null) {
                if (!p.dialogOpen && nowMs - p.since < doubleTapMs) {
                    p.dialogOpen = true // a quick second tap: show the dialog and keep listening
                    HotkeyEvent.Dialog
                } else {
                    phase = Phase.Idle
                    waitForRelease = true
                    HotkeyEvent.Stop
                }
            } else null
        }
    }

    @Synchronized
    fun keyUp(key: Key, nowMs: Long): HotkeyEvent? {
        if (key == Key.Other || (key != Key.Esc && !isChordKey(key) && key !in pressed)) {
            if (others > 0) others--
        } else {
            pressed -= key
        }
        if (pressed.isEmpty() && others == 0) waitForRelease = false
        val p = phase as? Phase.Held ?: return null
        // Push to talk ends when every key of the chord is up (letting go in any order).
        if (p.mode.chord.none { it in pressed }) {
            return if (nowMs - p.since < tapMs) {
                phase = Phase.Locked(p.mode, nowMs)
                HotkeyEvent.Lock
            } else {
                phase = Phase.Idle
                waitForRelease = pressed.isNotEmpty() || others > 0
                HotkeyEvent.Stop
            }
        }
        return null
    }

    /** The overlay's buttons (Done / Cancel) end a session without the keyboard. */
    @Synchronized
    fun reset() {
        phase = Phase.Idle
        waitForRelease = pressed.isNotEmpty() || others > 0
    }

    private fun cancel(): HotkeyEvent {
        phase = Phase.Idle
        waitForRelease = true
        return HotkeyEvent.Cancel
    }
}
