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
        assertEquals(10, Palettes.all.size)
        assertEquals(Palettes.DEFAULT_ID, Palettes.find(Palettes.DEFAULT_ID).id)
    }

    @Test fun theDefaultIsTheAndroidKeyboardTheme() {
        val p = Palettes.find(null)
        assertEquals("typosaurus", p.id)
        // dark: the Android theme's charcoal, key grey, off-white text and neon teal
        assertEquals(0xFF121212, p.dark.background)
        assertEquals(0xFF1E1E1E, p.dark.card)
        assertEquals(0xFF2A2E33, p.dark.key)
        assertEquals(0xFFE0E0E0, p.dark.text)
        assertEquals(0xFF00E676, p.dark.accent)
        // light: the cream background and charcoal text, in the slate-blue family
        assertEquals(0xFFF1EDE5, p.light.background)
        assertEquals(0xFF2C3E50, p.light.text)
        assertEquals(0xFF5D6D7E, p.light.muted)
        val blue = p.light.accent
        assertTrue(((blue and 0xFF) > ((blue shr 16) and 0xFF)) && ((blue and 0xFF) > ((blue shr 8) and 0xFF)), "light accent is blue")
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
