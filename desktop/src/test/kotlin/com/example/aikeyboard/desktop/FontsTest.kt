package com.example.aikeyboard.desktop

import org.jetbrains.skia.Data
import org.jetbrains.skia.FontMgr
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class FontsTest {
    private val files = listOf("Regular", "Medium", "SemiBold", "Bold").map { "fonts/DMSans-$it.ttf" }

    private fun bytes(path: String): ByteArray =
        assertNotNull(javaClass.classLoader.getResourceAsStream(path), "$path is missing from the app's resources").use { it.readBytes() }

    @Test fun theFontFilesAreBundled() {
        for (f in files) assertTrue(bytes(f).size > 20_000, "$f is too small")
        assertTrue(String(bytes("fonts/OFL.txt")).contains("SIL Open Font License"), "the licence must ship with the font")
    }

    @Test fun eachWeightLoadsAsADMSansTypeface() {
        val weights = mutableListOf<Int>()
        for (f in files) {
            val face = assertNotNull(FontMgr.default.makeFromData(Data.makeFromBytes(bytes(f))), "$f does not load")
            assertTrue(face.familyName.startsWith("DM Sans"), "unexpected family ${face.familyName}")
            weights += face.fontStyle.weight
            // Latin and Latin-Extended letters are in the font itself, so accents don't come from another face
            for (ch in listOf('a', 'Z', '7', 'é', 'ñ', 'ł', 'ğ')) assertTrue(face.getUTF32Glyph(ch.code).toInt() != 0, "$f has no '$ch'")
        }
        assertEquals(listOf(400, 500, 600, 700), weights)
    }

    @Test fun textStylesUseTheNewFont() {
        assertEquals(AppFont, AppTypography.bodyMedium.fontFamily)
        assertEquals(AppFont, AppTypography.titleSmall.fontFamily)
        assertEquals(AppFont, AppTypography.labelSmall.fontFamily)
    }
}
