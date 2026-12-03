package com.example.aikeyboard.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.Density
import com.example.aikeyboard.core.dictation.AppCategory
import com.example.aikeyboard.core.dictation.DictationStyle
import com.example.aikeyboard.core.dictation.VoiceTemplates
import com.example.aikeyboard.core.theme.Contrast
import com.example.aikeyboard.core.theme.Palettes
import org.jetbrains.skia.EncodedImageFormat
import org.junit.Test
import java.io.File
import kotlin.math.abs
import kotlin.math.sin
import kotlin.test.assertTrue

/**
 * Renders the overlay offscreen in every palette, dark and light. Always checks that something is drawn and that
 * light really is light; writes PNGs when OVERLAY_SHOT_DIR is set.
 */
@OptIn(ExperimentalComposeUiApi::class)
class OverlayShotsTest {
    private val waves = List(44) { i -> (0.15f + 0.8f * abs(sin(i * 0.45f)) * (0.4f + 0.6f * ((i % 7) / 7f))).coerceIn(0f, 1f) }

    private val listening = OverlayUi(
        phase = Phase.Listening, mode = DefaultModes.dictate, levels = waves, category = AppCategory.Work,
        heard = "So the plan for Monday is to ship the new onboarding, and then we review the numbers with the team",
    )

    private fun theme(paletteId: String, dark: Boolean) = OverlayTheme(dark, Palettes.find(paletteId).colors(dark))

    private fun save(name: String, bytes: ByteArray) {
        System.getenv("OVERLAY_SHOT_DIR")?.let { File(it).apply { mkdirs() }.resolve("$name.png").writeBytes(bytes) }
    }

    /** Renders [content] and returns the PNG plus the colour of the pixel at ([probeX], [probeY]) in device pixels. */
    private fun render(widthDp: Int, heightDp: Int, probeX: Int, probeY: Int, content: @androidx.compose.runtime.Composable () -> Unit): Pair<ByteArray, Int> {
        val scene = ImageComposeScene(width = widthDp * 2, height = heightDp * 2, density = Density(2f), content = content)
        val image = scene.render()
        val bytes = image.encodeToData(EncodedImageFormat.PNG)!!.bytes
        val pixel = IntArray(1)
        image.toComposeImageBitmap().readPixels(pixel, startX = probeX, startY = probeY, width = 1, height = 1)
        scene.close()
        return bytes to pixel[0]
    }

    private fun overlay(name: String, ui: OverlayUi, expanded: Boolean, t: OverlayTheme, probe: Boolean = false): Int {
        val size = overlaySize(ui, expanded)
        // probe a spot inside the hover card's text well (expanded) or the pill's left padding (compact)
        val (bytes, pixel) = render(size.width.value.toInt(), size.height.value.toInt(), if (expanded) 60 else 24, if (expanded) 110 else (size.height.value.toInt()), ) {
            OverlayContent(ui, expanded, OverlayActions(), t)
        }
        assertTrue(bytes.size > 500, "$name rendered nothing")
        save(name, bytes)
        return pixel
    }

    private fun luminance(argb: Int): Double {
        val c = argb.toLong() and 0xFFFFFFFFL
        return Contrast.luminance(0xFF000000L or c)
    }

    @Test fun everyPaletteRendersInDarkAndLight() {
        for (p in Palettes.all) for (dark in listOf(true, false)) {
            val mode = if (dark) "dark" else "light"
            val pixel = overlay("matrix-${p.id}-$mode", listening, expanded = true, t = theme(p.id, dark))
            // the card is drawn in the palette's own surface colours, so light mode must actually be light
            val lum = luminance(pixel)
            if (dark) assertTrue(lum < 0.2, "${p.id} dark card is too bright ($lum)")
            else assertTrue(lum > 0.6, "${p.id} light card is too dark ($lum)")
        }
    }

    @Test fun pillStatesInDefaultAndLight() {
        for (dark in listOf(true, false)) {
            val mode = if (dark) "dark" else "light"
            val t = theme(Palettes.DEFAULT_ID, dark)
            overlay("pill-listening-$mode", listening.copy(heard = ""), false, t)
            overlay("pill-locked-$mode", listening.copy(locked = true), false, t)
            overlay("pill-transcribing-$mode", listening.copy(phase = Phase.Transcribing), false, t)
            overlay("pill-polishing-$mode", listening.copy(phase = Phase.Polishing), false, t)
            overlay("pill-done-$mode", listening.copy(phase = Phase.Done, result = "Typed"), false, t)
            overlay("pill-error-$mode", listening.copy(phase = Phase.Error, message = "API key rejected — check Settings", openSettings = true), false, t)
            overlay("card-formal-notes-$mode", listening.copy(mode = DefaultModes.formal, style = DictationStyle.Formal, template = VoiceTemplates.notes, working = true), true, t)
        }
    }

    @Test fun paletteGridRenders() {
        for (dark in listOf(true, false)) {
            val t = theme(Palettes.DEFAULT_ID, dark)
            val (bytes, _) = render(760, 420, 2, 2) {
                CompositionLocalProvider(LocalOverlay provides t) {
                    MaterialTheme(colorScheme = t.colorScheme) {
                        Box(
                            Modifier.background(t.background).padding(16.dp),
                        ) { PaletteGrid(Palettes.DEFAULT_ID, {}) }
                    }
                }
            }
            assertTrue(bytes.size > 500)
            save("palette-grid-${if (dark) "dark" else "light"}", bytes)
        }
    }
}
