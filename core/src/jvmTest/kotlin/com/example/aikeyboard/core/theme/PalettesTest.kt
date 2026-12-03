package com.example.aikeyboard.core.theme

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class PalettesTest {
    private val modes = Palettes.all.flatMap { p -> listOf(p to false, p to true) }
    private fun label(p: ColorPalette, dark: Boolean) = "${p.id} ${if (dark) "dark" else "light"}"

    @Test fun idsAreUniqueAndTheDefaultExists() {
        assertEquals(Palettes.all.size, Palettes.all.map { it.id }.toSet().size)
        assertEquals(9, Palettes.all.size)
        assertEquals(Palettes.DEFAULT_ID, Palettes.find(Palettes.DEFAULT_ID).id)
    }

    @Test fun unknownIdsFallBackToTheDefault() {
        assertEquals(Palettes.DEFAULT_ID, Palettes.find("from_the_future").id)
        assertEquals(Palettes.DEFAULT_ID, Palettes.find(null).id)
    }

    @Test fun textIsEasyToReadOnEverySurface() {
        for ((p, dark) in modes) {
            val c = p.colors(dark)
            val w = label(p, dark)
            assertTrue(Contrast.ratio(c.text, c.background) >= 7.0, "$w: text on background")
            assertTrue(Contrast.ratio(c.text, c.card) >= 7.0, "$w: text on card")
            assertTrue(Contrast.ratio(c.muted, c.background) >= 4.5, "$w: muted on background")
            assertTrue(Contrast.ratio(c.muted, c.card) >= 4.5, "$w: muted on card")
            assertTrue(Contrast.ratio(c.text, c.selected) >= 4.5, "$w: text on selected")
        }
    }

    @Test fun theAccentWorksAsTextAndAsAButtonInBothModes() {
        for ((p, dark) in modes) {
            val c = p.colors(dark)
            val w = label(p, dark)
            assertTrue(Contrast.ratio(c.accent, c.background) >= 4.5, "$w: accent on background")
            assertTrue(Contrast.ratio(c.accent, c.card) >= 4.5, "$w: accent on card")
            assertTrue(Contrast.ratio(c.onAccent, c.accent) >= 4.5, "$w: text on accent")
            assertTrue(Contrast.ratio(c.accent, c.key) >= 3.0, "$w: accent on key")
        }
    }

    @Test fun lightVariantsAreReallyLightAndDarkOnesReallyDark() {
        for (p in Palettes.all) {
            assertTrue(Contrast.luminance(p.light.background) > 0.8, "${p.id} light background")
            assertTrue(Contrast.luminance(p.light.text) < 0.1, "${p.id} light text")
            assertTrue(Contrast.luminance(p.dark.background) < 0.05, "${p.id} dark background")
            assertTrue(Contrast.luminance(p.dark.text) > 0.6, "${p.id} dark text")
            assertNotEquals(p.dark.accent, p.light.accent, "${p.id}: the light accent is darker so it stays readable")
        }
    }

    @Test fun keysStandOutFromTheKeyboardBackgroundInDarkMode() {
        for (p in Palettes.all) assertTrue(Contrast.ratio(p.dark.key, p.dark.background) >= 1.2, "${p.id} dark key")
    }

    @Test fun contrastMathMatchesKnownValues() {
        assertEquals(21.0, Contrast.ratio(0xFF000000, 0xFFFFFFFF), 0.01)
        assertEquals(1.0, Contrast.ratio(0xFF808080, 0xFF808080), 0.001)
    }
}
