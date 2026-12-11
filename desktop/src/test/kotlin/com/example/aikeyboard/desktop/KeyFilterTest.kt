package com.example.aikeyboard.desktop

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

private const val CTRL = 29
private const val WIN = 3675
private const val BACKSPACE = 14
private const val L = 38

/** Raw key events through [KeyFilter] into [ChordTracker], the way GlobalHotkeys wires them. */
private class Keyboard {
    val filter = KeyFilter()
    val tracker = ChordTracker({ DefaultModes.windows })
    var now = 0L
    val events = mutableListOf<HotkeyEvent>()
    val held = mutableSetOf<Key>()

    private fun feed(out: List<Pair<Key, Boolean>>) {
        for ((key, isDown) in out) (if (isDown) tracker.keyDown(key, now) else tracker.keyUp(key, now))?.let(events::add)
    }
    fun down(code: Int, key: Key) { if (key in Key.modifiers) held += key; feed(filter.pressed(code, key, now, held.toSet())) }
    fun up(code: Int, key: Key) { held -= key; feed(filter.released(code, now, held.toSet())) }
    /** Windows auto-repeat: the key-down event again and again while it is held. */
    fun hold(code: Int, key: Key, ms: Long) {
        down(code, key)
        var t = 0L
        while (t < ms) { now += 33; t += 33; down(code, key) }
    }
    fun pause(ms: Long) { now += ms }
}

class KeyFilterTest {
    @Test fun repeatsOfAHeldKeyAreDropped() {
        val f = KeyFilter()
        assertEquals(listOf(Key.Other to true), f.pressed(BACKSPACE, Key.Other, 0, emptySet()))
        repeat(30) { i -> assertEquals(emptyList(), f.pressed(BACKSPACE, Key.Other, 500L + i * 33, emptySet())) }
        assertEquals(listOf(Key.Other to false), f.released(BACKSPACE, 1_500, emptySet()))
        assertEquals(emptyList(), f.released(BACKSPACE, 1_600, emptySet()), "a second release is ignored")
    }

    @Test fun theHotkeyStillWorksAfterHoldingAnotherKey() {
        // The bug: holding Backspace left the tracker thinking a key was still down, so Ctrl+Win never started again.
        val k = Keyboard()
        k.hold(BACKSPACE, Key.Other, 2_000)
        k.up(BACKSPACE, Key.Other)
        k.pause(1_000)
        k.down(CTRL, Key.Ctrl); k.pause(50); k.down(WIN, Key.Cmd)
        assertIs<HotkeyEvent.Start>(k.events.lastOrNull())
    }

    @Test fun aKeyWhoseReleaseWasLostStopsBlockingTheHotkey() {
        // Win+L: the L key goes up on the lock screen, where the app can't see it.
        val k = Keyboard()
        k.down(WIN, Key.Cmd); k.down(L, Key.Other)
        k.held -= Key.Cmd
        k.pause(60_000) // back from the lock screen later
        k.down(CTRL, Key.Ctrl); k.pause(50); k.down(WIN, Key.Cmd)
        assertIs<HotkeyEvent.Start>(k.events.lastOrNull())
    }

    @Test fun aLostModifierReleaseIsRecoveredFromTheModifierState() {
        val f = KeyFilter()
        f.pressed(CTRL, Key.Ctrl, 0, setOf(Key.Ctrl))
        // The next event says Ctrl is no longer held: its release was missed.
        val out = f.pressed(BACKSPACE, Key.Other, 100, emptySet())
        assertEquals(listOf(Key.Ctrl to false, Key.Other to true), out)
    }

    @Test fun aLongPushToTalkHoldStillEndsWhenTheKeysAreLetGo() {
        val k = Keyboard()
        k.down(CTRL, Key.Ctrl); k.pause(50)
        k.hold(WIN, Key.Cmd, 20_000) // Windows repeats only the last key pressed: Ctrl goes quiet
        assertIs<HotkeyEvent.Start>(k.events.first())
        k.up(WIN, Key.Cmd); k.up(CTRL, Key.Ctrl)
        assertIs<HotkeyEvent.Stop>(k.events.last())
        assertEquals(1, k.events.count { it is HotkeyEvent.Stop })
    }

    @Test fun normalTypingNeverStartsOrBlocksDictation() {
        val k = Keyboard()
        repeat(50) { k.down(BACKSPACE, Key.Other); k.pause(40); k.up(BACKSPACE, Key.Other); k.pause(40) }
        assertTrue(k.events.isEmpty())
        k.down(CTRL, Key.Ctrl); k.pause(50); k.down(WIN, Key.Cmd)
        assertIs<HotkeyEvent.Start>(k.events.single())
    }
}
