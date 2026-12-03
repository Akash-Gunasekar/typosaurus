package com.example.aikeyboard.desktop

import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font

/**
 * DM Sans (SIL Open Font License, see resources/fonts/OFL.txt): the desktop app's typeface. It is bundled in four
 * weights, so the look is the same on every computer. (The Android keyboard keeps its own font, Inter.) Arrows,
 * ⌃⌥⇧⌘ and emoji are not in DM Sans and come from the system's fonts automatically.
 */
val AppFont = FontFamily(
    Font(resource = "fonts/DMSans-Regular.ttf", weight = FontWeight.Normal),
    Font(resource = "fonts/DMSans-Medium.ttf", weight = FontWeight.Medium),
    Font(resource = "fonts/DMSans-SemiBold.ttf", weight = FontWeight.SemiBold),
    Font(resource = "fonts/DMSans-Bold.ttf", weight = FontWeight.Bold),
)

/** Material text styles with DM Sans; headings a little heavier than the default. */
val AppTypography: Typography = Typography().let { t ->
    Typography(
        displayLarge = t.displayLarge.copy(fontFamily = AppFont, fontWeight = FontWeight.Bold),
        displayMedium = t.displayMedium.copy(fontFamily = AppFont, fontWeight = FontWeight.Bold),
        displaySmall = t.displaySmall.copy(fontFamily = AppFont, fontWeight = FontWeight.Bold),
        headlineLarge = t.headlineLarge.copy(fontFamily = AppFont, fontWeight = FontWeight.Bold),
        headlineMedium = t.headlineMedium.copy(fontFamily = AppFont, fontWeight = FontWeight.Bold),
        headlineSmall = t.headlineSmall.copy(fontFamily = AppFont, fontWeight = FontWeight.SemiBold),
        titleLarge = t.titleLarge.copy(fontFamily = AppFont, fontWeight = FontWeight.SemiBold),
        titleMedium = t.titleMedium.copy(fontFamily = AppFont, fontWeight = FontWeight.SemiBold),
        titleSmall = t.titleSmall.copy(fontFamily = AppFont, fontWeight = FontWeight.SemiBold),
        bodyLarge = t.bodyLarge.copy(fontFamily = AppFont),
        bodyMedium = t.bodyMedium.copy(fontFamily = AppFont),
        bodySmall = t.bodySmall.copy(fontFamily = AppFont),
        labelLarge = t.labelLarge.copy(fontFamily = AppFont, fontWeight = FontWeight.Medium),
        labelMedium = t.labelMedium.copy(fontFamily = AppFont, fontWeight = FontWeight.Medium),
        labelSmall = t.labelSmall.copy(fontFamily = AppFont, fontWeight = FontWeight.Medium),
    )
}
