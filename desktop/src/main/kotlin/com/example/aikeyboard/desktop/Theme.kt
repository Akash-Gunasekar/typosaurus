package com.example.aikeyboard.desktop

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.example.aikeyboard.core.action.AppSettings
import com.example.aikeyboard.core.theme.PaletteColors
import com.example.aikeyboard.core.theme.Palettes

/** The user's palette in the current mode, as Compose colours, for the overlay and the settings window. */
class OverlayTheme(val dark: Boolean, c: PaletteColors) {
    // The overlay floats over other apps, so its surfaces are a touch translucent.
    val surface = Color(c.background).copy(alpha = 0.95f)
    val card = Color(c.card).copy(alpha = 0.97f)
    val background = Color(c.background)
    val well = Color(c.well)
    val text = Color(c.text)
    val muted = Color(c.muted)
    val accent = Color(c.accent)
    val onAccent = Color(c.onAccent)
    val selected = Color(c.selected)
    val border = Color(c.border)
    val busy = if (dark) Color(0xFFFFC857) else Color(0xFFB45309)
    val error = if (dark) Color(0xFFFF6B6B) else Color(0xFFC62828)

    val colorScheme: ColorScheme = if (dark) {
        darkColorScheme(
            primary = accent, onPrimary = onAccent, background = background, surface = Color(c.card), onSurface = text,
            onBackground = text, surfaceVariant = Color(c.key), secondaryContainer = selected, onSecondaryContainer = text,
            outline = border, error = error,
        )
    } else {
        lightColorScheme(
            primary = accent, onPrimary = onAccent, background = background, surface = Color(c.card), onSurface = text,
            onBackground = text, surfaceVariant = well, secondaryContainer = selected, onSecondaryContainer = text,
            outline = border, error = error,
        )
    }
}

val LocalOverlay = staticCompositionLocalOf { OverlayTheme(true, Palettes.find(null).dark) }

/** Light or dark follows Settings (Light by default, or Dark, or System); the palette is the user's choice. */
fun overlayTheme(config: DesktopConfig, systemDark: Boolean): OverlayTheme {
    val dark = when (config.mode) {
        AppSettings.Theme.System -> systemDark
        AppSettings.Theme.Light -> false
        AppSettings.Theme.Dark -> true
    }
    return OverlayTheme(dark, Palettes.find(config.app.palette).colors(dark))
}
