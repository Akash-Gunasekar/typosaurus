package com.example.aikeyboard.desktop

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import com.example.aikeyboard.core.dictation.AppCategory
import com.example.aikeyboard.core.dictation.DictationStyle
import com.example.aikeyboard.core.dictation.VoiceTemplates
import org.jetbrains.skia.EncodedImageFormat
import org.junit.Test
import java.io.File
import kotlin.math.abs
import kotlin.math.sin
import kotlin.test.assertTrue

/**
 * Renders the overlay offscreen so its look can be checked without a display. Always checks that something is drawn;
 * writes PNGs when OVERLAY_SHOT_DIR is set.
 */
@OptIn(ExperimentalComposeUiApi::class)
class OverlayShotsTest {
    private val waves = List(44) { i -> (0.15f + 0.8f * abs(sin(i * 0.45f)) * (0.4f + 0.6f * ((i % 7) / 7f))).coerceIn(0f, 1f) }

    private fun render(name: String, ui: OverlayUi, expanded: Boolean) {
        val size = overlaySize(ui, expanded)
        val scene = ImageComposeScene(
            width = (size.width.value * 2).toInt(), height = (size.height.value * 2).toInt(), density = Density(2f),
        ) { OverlayContent(ui, expanded, OverlayActions()) }
        val image = scene.render()
        val bytes = image.encodeToData(EncodedImageFormat.PNG)!!.bytes
        scene.close()
        assertTrue(bytes.size > 500, "$name rendered nothing")
        System.getenv("OVERLAY_SHOT_DIR")?.let { File(it).apply { mkdirs() }.resolve("$name.png").writeBytes(bytes) }
    }

    private val listening = OverlayUi(
        phase = Phase.Listening, mode = DefaultModes.dictate, levels = waves, category = AppCategory.Work,
        heard = "So the plan for Monday is to ship the new onboarding, and then we review the numbers with the team",
    )

    @Test fun states() {
        render("1-listening-compact", listening.copy(heard = ""), expanded = false)
        render("2-listening-hover", listening, expanded = true)
        render("3-listening-hover-formal-notes", listening.copy(mode = DefaultModes.formal, style = DictationStyle.Formal, template = VoiceTemplates.notes, working = true), expanded = true)
        render("4-locked", listening.copy(locked = true), expanded = false)
        render("5-transcribing", listening.copy(phase = Phase.Transcribing), expanded = false)
        render("6-polishing", listening.copy(phase = Phase.Polishing), expanded = false)
        render("7-done", listening.copy(phase = Phase.Done, result = "So the plan for Monday is to ship the new onboarding, then review the numbers with the team."), expanded = false)
        render("8-done-hover", listening.copy(phase = Phase.Done, result = "So the plan for Monday is to ship the new onboarding, then review the numbers with the team."), expanded = true)
        render("9-error", listening.copy(phase = Phase.Error, message = "API key rejected — check Settings", openSettings = true), expanded = false)
    }
}
