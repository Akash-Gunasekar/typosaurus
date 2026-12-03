package com.example.aikeyboard.desktop

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ChordTrackerTest {
    private var modes = DefaultModes.all
    private val t = ChordTracker({ modes })

    private fun down(key: Key, at: Long) = t.keyDown(key, at)
    private fun up(key: Key, at: Long) = t.keyUp(key, at)

    @Test fun holdingTheChordListensAndReleasingFinishes() {
        assertNull(down(Key.Ctrl, 0))
        assertEquals(HotkeyEvent.Start(DefaultModes.dictate), down(Key.Alt, 10))
        assertTrue(t.isActive)
        assertNull(up(Key.Alt, 1_500)) // one key still down: still listening
        assertEquals(HotkeyEvent.Stop, up(Key.Ctrl, 1_520))
        assertFalse(t.isActive)
    }

    @Test fun aQuickTapGoesHandsFreeAndTheNextPressFinishes() {
        down(Key.Ctrl, 0); down(Key.Alt, 10)
        up(Key.Alt, 120)
        assertEquals(HotkeyEvent.Lock, up(Key.Ctrl, 140))
        assertTrue(t.isActive)
        down(Key.Ctrl, 5_000)
        assertEquals(HotkeyEvent.Stop, down(Key.Alt, 5_020))
        assertNull(up(Key.Alt, 5_100)); assertNull(up(Key.Ctrl, 5_110))
        assertFalse(t.isActive)
    }

    @Test fun aQuickDoubleTapOpensTheDialogAndKeepsListening() {
        down(Key.Ctrl, 0); down(Key.Alt, 10)
        up(Key.Alt, 100)
        assertEquals(HotkeyEvent.Lock, up(Key.Ctrl, 120)) // first tap: hands-free
        down(Key.Ctrl, 260)
        assertEquals(HotkeyEvent.Dialog, down(Key.Alt, 275)) // second tap, 155 ms after the first
        assertTrue(t.isActive)
        assertNull(up(Key.Alt, 330)); assertNull(up(Key.Ctrl, 340))
        assertTrue(t.isActive)
    }

    @Test fun afterTheDialogIsOpenTheNextPressFinishes() {
        down(Key.Ctrl, 0); down(Key.Alt, 10); up(Key.Alt, 100); up(Key.Ctrl, 120)
        down(Key.Ctrl, 260); down(Key.Alt, 275); up(Key.Alt, 330); up(Key.Ctrl, 340)
        down(Key.Ctrl, 400) // even a quick third press finishes: the dialog is already open
        assertEquals(HotkeyEvent.Stop, down(Key.Alt, 415))
        assertFalse(t.isActive)
    }

    @Test fun aSlowSecondTapStillFinishesInsteadOfOpeningTheDialog() {
        down(Key.Ctrl, 0); down(Key.Alt, 10); up(Key.Alt, 100); up(Key.Ctrl, 120)
        down(Key.Ctrl, 900)
        assertEquals(HotkeyEvent.Stop, down(Key.Alt, 915)) // more than 450 ms after the first tap
    }

    @Test fun escClosesAnOpenDialogWithoutTyping() {
        down(Key.Ctrl, 0); down(Key.Alt, 10); up(Key.Alt, 100); up(Key.Ctrl, 120)
        down(Key.Ctrl, 260); down(Key.Alt, 275); up(Key.Alt, 330); up(Key.Ctrl, 340)
        assertEquals(HotkeyEvent.Cancel, down(Key.Esc, 1_000))
        assertFalse(t.isActive)
    }

    @Test fun aHeldChordNeverOpensTheDialog() {
        down(Key.Ctrl, 0); down(Key.Alt, 10)
        assertEquals(HotkeyEvent.Stop, run { up(Key.Alt, 1_000); up(Key.Ctrl, 1_010) })
    }

    @Test fun addingAKeyWhileHoldingSwitchesToTheBiggerMode() {
        down(Key.Ctrl, 0); down(Key.Alt, 10)
        assertEquals(HotkeyEvent.Upgrade(DefaultModes.formal), down(Key.Shift, 600))
        // letting go of the extra key first does not downgrade or stop
        assertNull(up(Key.Shift, 1_200))
        assertNull(up(Key.Alt, 1_250))
        assertEquals(HotkeyEvent.Stop, up(Key.Ctrl, 1_260))
    }

    @Test fun commandAddsTheEditMode() {
        down(Key.Ctrl, 0); down(Key.Alt, 5)
        assertEquals(HotkeyEvent.Upgrade(DefaultModes.edit), down(Key.Cmd, 700))
    }

    @Test fun pressingSimultaneouslyStillEndsInTheBiggestMode() {
        down(Key.Ctrl, 0)
        assertEquals(HotkeyEvent.Start(DefaultModes.dictate), down(Key.Alt, 2))
        assertEquals(HotkeyEvent.Upgrade(DefaultModes.formal), down(Key.Shift, 4))
    }

    @Test fun anotherKeySoonAfterStartingIsAnAccident() {
        down(Key.Ctrl, 0); down(Key.Alt, 10)
        assertEquals(HotkeyEvent.Cancel, down(Key.Other, 150)) // e.g. ⌃⌥ + arrow for window management
        assertFalse(t.isActive)
        assertNull(up(Key.Other, 200)); assertNull(up(Key.Alt, 210)); assertNull(up(Key.Ctrl, 220))
    }

    @Test fun otherKeysLaterDoNotCancel() {
        down(Key.Ctrl, 0); down(Key.Alt, 10)
        assertNull(down(Key.Other, 2_000))
        assertTrue(t.isActive)
    }

    @Test fun escCancelsAnActiveSessionAndIsIgnoredOtherwise() {
        assertNull(down(Key.Esc, 0)); up(Key.Esc, 5)
        down(Key.Ctrl, 100); down(Key.Alt, 110)
        assertEquals(HotkeyEvent.Cancel, down(Key.Esc, 900))
        assertFalse(t.isActive)
    }

    @Test fun anExtraKeyAlreadyDownMeansNoMatch() {
        down(Key.Other, 0)
        down(Key.Ctrl, 10)
        assertNull(down(Key.Alt, 20))
        assertFalse(t.isActive)
    }

    @Test fun afterACancelTheChordCannotRestartUntilEverythingIsReleased() {
        down(Key.Ctrl, 0); down(Key.Alt, 10)
        down(Key.Esc, 900)
        up(Key.Esc, 910)
        up(Key.Alt, 950)
        assertNull(down(Key.Alt, 1_000)) // Ctrl is still down: no restart
        up(Key.Alt, 1_050); up(Key.Ctrl, 1_060)
        down(Key.Ctrl, 2_000)
        assertEquals(HotkeyEvent.Start(DefaultModes.dictate), down(Key.Alt, 2_010))
    }

    @Test fun disabledModesAndEmptyChordsNeverStart() {
        modes = DefaultModes.all.map { if (it.id == "dictate") it.copy(enabled = false) else it }
        down(Key.Ctrl, 0)
        assertNull(down(Key.Alt, 10))
        modes = listOf(DefaultModes.dictate.copy(chord = emptySet()))
        assertNull(down(Key.Shift, 20))
    }

    @Test fun customChordsWork() {
        modes = listOf(HotkeyMode("x", "Custom", setOf(Key.Cmd, Key.Shift)))
        down(Key.Cmd, 0)
        assertEquals(HotkeyEvent.Start(modes[0]), down(Key.Shift, 5))
    }

    @Test fun modifiersDownIsReportedForTheTypingDelay() {
        assertFalse(t.modifiersDown)
        down(Key.Ctrl, 0)
        assertTrue(t.modifiersDown)
        up(Key.Ctrl, 10)
        assertFalse(t.modifiersDown)
    }

    @Test fun resetEndsASessionFromTheOverlayButtons() {
        down(Key.Ctrl, 0); down(Key.Alt, 10)
        t.reset()
        assertFalse(t.isActive)
        assertNull(up(Key.Alt, 800)); assertNull(up(Key.Ctrl, 810))
    }

    @Test fun chordLabelsUseMacSymbolsOnAMacAndWordsElsewhere() {
        assertEquals("⌃⌥", DefaultModes.dictate.chordLabel(mac = true))
        assertEquals("⌃⌥⇧", DefaultModes.formal.chordLabel(mac = true))
        assertEquals("⌃⌥⌘", DefaultModes.edit.chordLabel(mac = true))
        assertEquals("Ctrl+Alt", DefaultModes.dictate.chordLabel(mac = false))
        assertEquals("Ctrl+Win", DefaultModes.windows[0].chordLabel(mac = false))
        assertEquals("Ctrl+Shift+Win", DefaultModes.windows[1].chordLabel(mac = false))
        assertEquals("Ctrl+Alt+Win", DefaultModes.windows[2].chordLabel(mac = false))
    }

    @Test fun theWindowsDefaultsNeverUseAltAloneSoAltGrTypingIsSafe() {
        modes = DefaultModes.windows
        // AltGr arrives as Ctrl + Alt: no default mode is exactly that
        down(Key.Ctrl, 0)
        assertNull(down(Key.Alt, 5))
        assertFalse(t.isActive)
        up(Key.Alt, 50); up(Key.Ctrl, 60)
    }

    @Test fun theWindowsDefaultsWorkLikeTheMacOnes() {
        modes = DefaultModes.windows
        down(Key.Ctrl, 0)
        assertEquals(HotkeyEvent.Start(DefaultModes.windows[0]), down(Key.Cmd, 10))
        assertEquals(HotkeyEvent.Upgrade(DefaultModes.windows[1]), down(Key.Shift, 500))
        up(Key.Shift, 1_000); up(Key.Cmd, 1_010)
        assertEquals(HotkeyEvent.Stop, up(Key.Ctrl, 1_020))
        // a double tap opens the dialog here too
        down(Key.Cmd, 2_000); down(Key.Ctrl, 2_010); up(Key.Ctrl, 2_100); up(Key.Cmd, 2_110)
        down(Key.Ctrl, 2_250)
        assertEquals(HotkeyEvent.Dialog, down(Key.Cmd, 2_270))
    }
}
