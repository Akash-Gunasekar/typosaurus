package com.example.aikeyboard.core.theme

import kotlin.math.pow

/**
 * The colours of one look in one mode, as 0xAARRGGBB. Every palette has a dark and a light variant, so the desktop
 * app looks right whichever the system uses. (The Android keyboard keeps its own theme.)
 *
 * - [background]: the base (overlay pill, settings window)
 * - [card]: sheets, lists, the hover card
 * - [key]: raised controls (a step away from [background] so they stay visible)
 * - [well]: inset areas such as text boxes
 * - [accent]: buttons, active elements, waveform; readable as text on [background] and [card]
 * - [onAccent]: text and icons on top of [accent]
 * - [selected]: selected chips and highlights (text on it stays readable)
 */
data class PaletteColors(
    val background: Long,
    val card: Long,
    val key: Long,
    val well: Long,
    val text: Long,
    val muted: Long,
    val accent: Long,
    val onAccent: Long,
    val selected: Long,
    val border: Long,
)

data class ColorPalette(
    val id: String,
    val name: String,
    val blurb: String,
    val dark: PaletteColors,
    val light: PaletteColors,
) {
    fun colors(dark: Boolean): PaletteColors = if (dark) this.dark else light
}

/** The palettes the user can choose in the desktop app's Settings. */
object Palettes {
    /** The Typosaurus look from the Android keyboard: neon teal on charcoal, slate blue on cream. */
    const val DEFAULT_ID = "typosaurus"

    val all: List<ColorPalette> = listOf(
        ColorPalette(
            id = "typosaurus", name = "Typosaurus", blurb = "The Android keyboard's own look, in dark and light.",
            // Exactly the Android theme's colours. Only the light accent is one step deeper than the keyboard's
            // slate blue (4A90E2), which is just 2.8:1 on the cream background; this one passes 4.5:1.
            dark = PaletteColors(
                background = 0xFF121212,
                card = 0xFF1E1E1E,
                key = 0xFF2A2E33,
                well = 0xFF0E0E0E,
                text = 0xFFE0E0E0,
                muted = 0xFFA8AFB8,
                accent = 0xFF00E676,
                onAccent = 0xFF121212,
                selected = 0xFF004021,
                border = 0xFF3A3F45,
            ),
            light = PaletteColors(
                background = 0xFFF1EDE5,
                card = 0xFFFFFFFF,
                key = 0xFFFFFFFF,
                well = 0xFFE9EEF4,
                text = 0xFF2C3E50,
                muted = 0xFF5D6D7E,
                accent = 0xFF2B6CB8,
                onAccent = 0xFFFFFFFF,
                selected = 0xFFDCEBFB,
                border = 0xFFC9D2DC,
            ),
        ),
        ColorPalette(
            id = "neon_teal", name = "Neon Teal", blurb = "High-energy and techy. Reads at a glance.",
            dark = PaletteColors(
                background = 0xFF121212,
                card = 0xFF1E1E1E,
                key = 0xFF2A2E33,
                well = 0xFF0E0E0E,
                text = 0xFFE6E6E6,
                muted = 0xFF9A9A9A,
                accent = 0xFF00E676,
                onAccent = 0xFF0A0A0A,
                selected = 0xFF1F4D36,
                border = 0xFF3A3F45,
            ),
            light = PaletteColors(
                background = 0xFFF4F7F5,
                card = 0xFFFFFFFF,
                key = 0xFFFFFFFF,
                well = 0xFFE9EFEC,
                text = 0xFF15211B,
                muted = 0xFF566660,
                accent = 0xFF007A3D,
                onAccent = 0xFFFFFFFF,
                selected = 0xFFCFF3DE,
                border = 0xFFD3DCD7,
            ),
        ),
        ColorPalette(
            id = "deep_emerald", name = "Deep Emerald", blurb = "Calmer green. Trust, wellbeing, finance.",
            dark = PaletteColors(
                background = 0xFF0E1512,
                card = 0xFF14201B,
                key = 0xFF1D2C26,
                well = 0xFF0B100E,
                text = 0xFFE6F0EB,
                muted = 0xFF8DA69A,
                accent = 0xFF34D399,
                onAccent = 0xFF06130D,
                selected = 0xFF1B4636,
                border = 0xFF2A3D35,
            ),
            light = PaletteColors(
                background = 0xFFF3F8F5,
                card = 0xFFFFFFFF,
                key = 0xFFFFFFFF,
                well = 0xFFE6EFEA,
                text = 0xFF14231C,
                muted = 0xFF56665F,
                accent = 0xFF047857,
                onAccent = 0xFFFFFFFF,
                selected = 0xFFCDEFE0,
                border = 0xFFD0DCD5,
            ),
        ),
        ColorPalette(
            id = "midnight_indigo", name = "Midnight Indigo", blurb = "Cool and quiet. Focus and productivity.",
            dark = PaletteColors(
                background = 0xFF0F1220,
                card = 0xFF171B30,
                key = 0xFF232845,
                well = 0xFF0B0E1A,
                text = 0xFFE8EAF6,
                muted = 0xFF8E94B8,
                accent = 0xFF8B9BFF,
                onAccent = 0xFF0B0F26,
                selected = 0xFF2A3170,
                border = 0xFF303660,
            ),
            light = PaletteColors(
                background = 0xFFF5F6FC,
                card = 0xFFFFFFFF,
                key = 0xFFFFFFFF,
                well = 0xFFE8EAF6,
                text = 0xFF161A33,
                muted = 0xFF5A6086,
                accent = 0xFF4F46E5,
                onAccent = 0xFFFFFFFF,
                selected = 0xFFDDE0FF,
                border = 0xFFD3D7EA,
            ),
        ),
        ColorPalette(
            id = "ocean_cyan", name = "Ocean Cyan", blurb = "Fresh and modern. Made for live audio.",
            dark = PaletteColors(
                background = 0xFF0A1519,
                card = 0xFF10222A,
                key = 0xFF183440,
                well = 0xFF071014,
                text = 0xFFE4F4F7,
                muted = 0xFF84A9B3,
                accent = 0xFF22D3EE,
                onAccent = 0xFF03181D,
                selected = 0xFF124B58,
                border = 0xFF214652,
            ),
            light = PaletteColors(
                background = 0xFFF2F8FA,
                card = 0xFFFFFFFF,
                key = 0xFFFFFFFF,
                well = 0xFFE3EFF3,
                text = 0xFF0E1F26,
                muted = 0xFF55707B,
                accent = 0xFF0E7490,
                onAccent = 0xFFFFFFFF,
                selected = 0xFFCDEBF2,
                border = 0xFFCFDEE4,
            ),
        ),
        ColorPalette(
            id = "graphite_amber", name = "Graphite & Amber", blurb = "Warm, like studio gear. Friendly but serious.",
            dark = PaletteColors(
                background = 0xFF171512,
                card = 0xFF221F1A,
                key = 0xFF2E2A23,
                well = 0xFF100F0C,
                text = 0xFFF3EEE6,
                muted = 0xFFA39A8A,
                accent = 0xFFFFB547,
                onAccent = 0xFF1A1100,
                selected = 0xFF5A3F12,
                border = 0xFF40392E,
            ),
            light = PaletteColors(
                background = 0xFFFAF7F2,
                card = 0xFFFFFFFF,
                key = 0xFFFFFFFF,
                well = 0xFFF0EAE0,
                text = 0xFF241F16,
                muted = 0xFF6F6555,
                accent = 0xFFB45309,
                onAccent = 0xFFFFFFFF,
                selected = 0xFFFBE5C0,
                border = 0xFFE1D8C8,
            ),
        ),
        ColorPalette(
            id = "violet_slate", name = "Violet Slate", blurb = "Distinctive without looking playful.",
            dark = PaletteColors(
                background = 0xFF14111C,
                card = 0xFF1D1928,
                key = 0xFF29233A,
                well = 0xFF0E0B14,
                text = 0xFFEEE9F7,
                muted = 0xFF9A90B3,
                accent = 0xFFB79CFF,
                onAccent = 0xFF150B2E,
                selected = 0xFF3B2A6B,
                border = 0xFF3A3352,
            ),
            light = PaletteColors(
                background = 0xFFF7F5FC,
                card = 0xFFFFFFFF,
                key = 0xFFFFFFFF,
                well = 0xFFECE8F6,
                text = 0xFF1D1730,
                muted = 0xFF645B82,
                accent = 0xFF6D28D9,
                onAccent = 0xFFFFFFFF,
                selected = 0xFFE4DAFB,
                border = 0xFFDCD5EA,
            ),
        ),
        ColorPalette(
            id = "coral", name = "Coral on Charcoal", blurb = "Warm and approachable. Fits the dino.",
            dark = PaletteColors(
                background = 0xFF1A1517,
                card = 0xFF251D20,
                key = 0xFF33292D,
                well = 0xFF120E10,
                text = 0xFFF6ECEE,
                muted = 0xFFB09AA0,
                accent = 0xFFFF7A8A,
                onAccent = 0xFF2A0A10,
                selected = 0xFF5C2530,
                border = 0xFF4A3A3F,
            ),
            light = PaletteColors(
                background = 0xFFFCF6F7,
                card = 0xFFFFFFFF,
                key = 0xFFFFFFFF,
                well = 0xFFF5E9EB,
                text = 0xFF2A1A1E,
                muted = 0xFF786168,
                accent = 0xFFC81E4A,
                onAccent = 0xFFFFFFFF,
                selected = 0xFFFBD9E0,
                border = 0xFFEAD6DA,
            ),
        ),
        ColorPalette(
            id = "soft_teal", name = "Soft Teal", blurb = "Calm and clean, at home in light mode.",
            dark = PaletteColors(
                background = 0xFF0D1716,
                card = 0xFF13211F,
                key = 0xFF1C2F2C,
                well = 0xFF0A1110,
                text = 0xFFE3F2F0,
                muted = 0xFF86A8A3,
                accent = 0xFF2DD4BF,
                onAccent = 0xFF021A17,
                selected = 0xFF164E47,
                border = 0xFF244440,
            ),
            light = PaletteColors(
                background = 0xFFFBFBF9,
                card = 0xFFFFFFFF,
                key = 0xFFFFFFFF,
                well = 0xFFF1F1ED,
                text = 0xFF17191C,
                muted = 0xFF666B71,
                accent = 0xFF0F766E,
                onAccent = 0xFFFFFFFF,
                selected = 0xFFCDEBE6,
                border = 0xFFE0E0DA,
            ),
        ),
        ColorPalette(
            id = "classic_blue", name = "Classic Blue", blurb = "The original slate blue and cream look.",
            dark = PaletteColors(
                background = 0xFF121212,
                card = 0xFF1E1E1E,
                key = 0xFF2A2E33,
                well = 0xFF0E0E0E,
                text = 0xFFE0E0E0,
                muted = 0xFFA8AFB8,
                accent = 0xFF4A90E2,
                onAccent = 0xFF081018,
                selected = 0xFF1C3F66,
                border = 0xFF3A3F45,
            ),
            light = PaletteColors(
                background = 0xFFF1EDE5,
                card = 0xFFFFFFFF,
                key = 0xFFFFFFFF,
                well = 0xFFE9EEF4,
                text = 0xFF2C3E50,
                muted = 0xFF5D6D7E,
                accent = 0xFF2B6CB8,
                onAccent = 0xFFFFFFFF,
                selected = 0xFFDCEBFB,
                border = 0xFFD6DDE5,
            ),
        ),
    )

    /** The palette with [id], or the default when it is unknown (an older or newer settings file). */
    fun find(id: String?): ColorPalette = all.firstOrNull { it.id == id } ?: all.first { it.id == DEFAULT_ID }
}

/** WCAG contrast between two colours (1 to 21). 4.5 is comfortable for text, 3 for large text and graphics. */
object Contrast {
    private fun channel(v: Int): Double {
        val c = v / 255.0
        return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    }

    fun luminance(argb: Long): Double {
        val r = ((argb shr 16) and 0xFF).toInt()
        val g = ((argb shr 8) and 0xFF).toInt()
        val b = (argb and 0xFF).toInt()
        return 0.2126 * channel(r) + 0.7152 * channel(g) + 0.0722 * channel(b)
    }

    fun ratio(a: Long, b: Long): Double {
        val x = luminance(a)
        val y = luminance(b)
        return (maxOf(x, y) + 0.05) / (minOf(x, y) + 0.05)
    }
}
