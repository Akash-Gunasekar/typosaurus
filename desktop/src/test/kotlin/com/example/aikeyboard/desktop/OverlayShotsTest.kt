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
import kotlin.random.Random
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
    private fun render(
        widthDp: Int, heightDp: Int, probeX: Int, probeY: Int,
        // animations run on the frame clock, so the scene is stepped through these moments (default: settled after 1.5 s)
        frames: List<Long> = listOf(0L, 100_000_000L, 1_700_000_000L, 3_400_000_000L),
        content: @androidx.compose.runtime.Composable () -> Unit,
    ): Pair<ByteArray, Int> {
        val scene = ImageComposeScene(width = widthDp * 2, height = heightDp * 2, density = Density(2f), content = content)
        var image = scene.render(frames.first())
        for (t in frames.drop(1)) image = scene.render(t)
        val bytes = image.encodeToData(EncodedImageFormat.PNG)!!.bytes
        // the colour of the first opaque pixel going down the column (the surface of the card or the pill), not a guess at coordinates
        val column = IntArray(heightDp * 2)
        image.toComposeImageBitmap().readPixels(column, startX = probeX, startY = 0, width = 1, height = heightDp * 2)
        scene.close()
        val surface = column.firstOrNull { (it ushr 24) >= 0xE0 } ?: 0
        return bytes to surface
    }

    private fun overlay(name: String, ui: OverlayUi, expanded: Boolean, t: OverlayTheme, frames: List<Long> = listOf(0L, 100_000_000L, 1_700_000_000L, 3_400_000_000L)): Int {
        val modes = DefaultModes.all
        val size = overlaySize(ui, expanded)
        // probe a spot inside the hover card's text well (expanded) or the pill's left padding (compact)
        val (bytes, pixel) = render(size.width.value.toInt(), size.height.value.toInt(), if (expanded) 60 else size.width.value.toInt(), 0, frames) {
            OverlayContent(ui, expanded, OverlayActions(), t, modes = modes)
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
            assertTrue((pixel ushr 24) >= 0xE0, "${p.id} $mode: no opaque card found in the render")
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
                    MaterialTheme(colorScheme = t.colorScheme, typography = AppTypography) {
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

    @Test fun theDialogOpenedWithADoubleTap() {
        for (dark in listOf(true, false)) {
            val mode = if (dark) "dark" else "light"
            val t = theme(Palettes.DEFAULT_ID, dark)
            overlay("dialog-pinned-$mode", listening.copy(locked = true, pinned = true, heard = "How do I politely decline the invite for Friday"), true, t)
            overlay("dialog-ask-$mode", listening.copy(locked = true, pinned = true, template = VoiceTemplates.ask, heard = "How do I politely decline the invite for Friday"), true, t)
        }
    }

    @Test fun newStatesAndMidAnimationFrames() {
        val cloud = com.example.aikeyboard.core.dictation.Correction("cloud", "Claude")
        val typedText = "I asked Claude to draft the email, then review the numbers with the team."
        for (dark in listOf(true, false)) {
            val mode = if (dark) "dark" else "light"
            val t = theme(Palettes.DEFAULT_ID, dark)
            overlay("learning-$mode", OverlayUi(phase = Phase.Learning), false, t)
            overlay("learned-$mode", OverlayUi(phase = Phase.Learned, learned = cloud), false, t)
            overlay("done-card-$mode", listening.copy(phase = Phase.Done, result = typedText), true, t)
            // 0.35 s after the text was typed: bubbles are rising and the words are popping in
            overlay("bubbles-mid-$mode", listening.copy(phase = Phase.Done, result = typedText), true, t, frames = listOf(0L, 120_000_000L, 360_000_000L))
            // 0.25 s after new words arrive: some have popped in, the rest are still on their way
            overlay("words-mid-$mode", listening, true, t, frames = listOf(0L, 250_000_000L))
        }
    }

    /** Frame sequences (written only when OVERLAY_SHOT_DIR is set) that are assembled into the README animation. */
    @Test fun animationSequences() {
        val dir = System.getenv("OVERLAY_SHOT_DIR") ?: return
        val t = theme(Palettes.DEFAULT_ID, false) // the default look is light
        val cloud = com.example.aikeyboard.core.dictation.Correction("cloud", "Claude")
        val typedText = "I asked Claude to draft the email, then review the numbers with the team."

        fun sequence(prefix: String, widthDp: Int, heightDp: Int, state: androidx.compose.runtime.MutableState<OverlayUi>, expanded: Boolean, steps: List<Pair<Long, OverlayUi?>>) {
            val scene = ImageComposeScene(width = widthDp * 2, height = heightDp * 2, density = Density(2f)) {
                OverlayContent(state.value, expanded, OverlayActions(), t)
            }
            steps.forEachIndexed { n, (nanos, next) ->
                if (next != null) state.value = next
                val image = scene.render(nanos)
                File(dir).apply { mkdirs() }.resolve("$prefix-${n.toString().padStart(3, '0')}.png")
                    .writeBytes(image.encodeToData(EncodedImageFormat.PNG)!!.bytes)
            }
            scene.close()
        }

        // 1) listening, then the text is typed: the words bubble in and bubbles rise
        val state1 = androidx.compose.runtime.mutableStateOf(listening.copy(heard = "So the plan for Monday is to ship the new onboarding"))
        val size1 = ExpandedSize
        val steps1 = mutableListOf<Pair<Long, OverlayUi?>>()
        for (k in 0 until 16) steps1 += (k * 50_000_000L) to (if (k == 0) null else state1.value.copy(levels = waves.shuffled(Random(k)), heard = if (k > 8) "So the plan for Monday is to ship the new onboarding, and then we review the numbers with the team" else state1.value.heard))
        val doneUi = listening.copy(phase = Phase.Done, result = typedText)
        for (k in 0 until 34) steps1 += (800_000_000L + k * 50_000_000L) to (if (k == 0) doneUi else null)
        sequence("anim-typed", size1.width.value.toInt(), size1.height.value.toInt(), state1, true, steps1)

        // 2) a correction is learned: "Learning…" then "Added to dictionary", with a pop and bubbles
        val state2 = androidx.compose.runtime.mutableStateOf(OverlayUi(phase = Phase.Learning))
        val steps2 = mutableListOf<Pair<Long, OverlayUi?>>()
        for (k in 0 until 14) steps2 += (k * 50_000_000L) to null
        for (k in 0 until 40) steps2 += (700_000_000L + k * 50_000_000L) to (if (k == 0) OverlayUi(phase = Phase.Learned, learned = cloud) else null)
        sequence("anim-learned", 440, 104, state2, false, steps2)
    }
}
