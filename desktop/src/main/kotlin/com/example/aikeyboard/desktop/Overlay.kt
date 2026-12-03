package com.example.aikeyboard.desktop

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.rememberWindowState
import com.example.aikeyboard.core.dictation.AppCategory
import com.example.aikeyboard.core.dictation.DictationStyle
import com.example.aikeyboard.core.dictation.VoiceTemplate
import com.example.aikeyboard.core.dictation.VoiceTemplates
import kotlinx.coroutines.delay
import java.awt.GraphicsEnvironment
import java.awt.Toolkit

object OverlayColors {
    val surface = Color(0xF2161616)
    val card = Color(0xF21E1E1E)
    val text = Color(0xFFEDEDED)
    val muted = Color(0xFF9A9A9A)
    val accent = Color(0xFF00E676)
    val busy = Color(0xFFFFC857)
    val error = Color(0xFFFF6B6B)
}

class OverlayActions(
    val onStop: () -> Unit = {},
    val onCancel: () -> Unit = {},
    val onStyle: (DictationStyle?) -> Unit = {},
    val onTemplate: (VoiceTemplate) -> Unit = {},
    val onOpenSettings: () -> Unit = {},
)

private val OverlayScheme = darkColorScheme(
    primary = OverlayColors.accent, onPrimary = Color.Black,
    surface = OverlayColors.card, onSurface = OverlayColors.text,
    secondaryContainer = Color(0xFF1F4D36), onSecondaryContainer = OverlayColors.text,
    outline = Color(0xFF3A3A3A),
)

/** Compact pill widths per phase; the window is only as wide as it needs to be so it blocks as little as possible. */
private fun pillWidth(ui: OverlayUi) = when (ui.phase) {
    Phase.Listening -> if (ui.locked) 214.dp else 188.dp
    Phase.Transcribing, Phase.Polishing -> 168.dp
    Phase.Done -> 210.dp
    Phase.Error -> 380.dp
    Phase.Idle -> 0.dp
}

/** Wide enough for the tone row on one line and tall enough for every chip row and the buttons. */
val ExpandedSize = DpSize(468.dp, 440.dp)

fun overlaySize(ui: OverlayUi, expanded: Boolean): DpSize =
    if (expanded) ExpandedSize else DpSize(pillWidth(ui), 44.dp)

/** The overlay window: bottom-centre of the main screen, always on top, never taking keyboard focus. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun OverlayWindow(ui: OverlayUi, bottomMargin: Int, actions: OverlayActions) {
    var hovered by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(false) }
    LaunchedEffect(hovered) {
        if (hovered) expanded = true else { delay(450); expanded = false } // linger so a quick slip off the card doesn't collapse it
    }
    val size = overlaySize(ui, expanded && ui.phase != Phase.Idle)
    val bounds = remember { screenBounds() }
    // Bottom-centre; the bottom edge stays put while the window grows upward on hover.
    val position = WindowPosition(
        (bounds.x + (bounds.width - size.width.value) / 2f).dp,
        (bounds.y + bounds.height - bottomMargin - size.height.value).dp,
    )
    val state = rememberWindowState(size = size, position = position)
    LaunchedEffect(size, position) {
        state.size = size
        state.position = position
    }
    Window(
        onCloseRequest = {},
        state = state,
        visible = ui.phase != Phase.Idle,
        undecorated = true,
        transparent = true,
        resizable = false,
        focusable = false,
        alwaysOnTop = true,
        title = "Typosaurus overlay",
    ) {
        Box(
            Modifier.fillMaxSize()
                .onPointerEvent(PointerEventType.Enter) { hovered = true }
                .onPointerEvent(PointerEventType.Exit) { hovered = false },
        ) {
            OverlayContent(ui, expanded, actions)
        }
    }
}

private data class ScreenBounds(val x: Float, val y: Float, val width: Float, val height: Float)

/** The usable area of the main screen (without the menu bar and Dock). */
private fun screenBounds(): ScreenBounds = runCatching {
    val config = GraphicsEnvironment.getLocalGraphicsEnvironment().defaultScreenDevice.defaultConfiguration
    val b = config.bounds
    val i = Toolkit.getDefaultToolkit().getScreenInsets(config)
    ScreenBounds(
        (b.x + i.left).toFloat(), (b.y + i.top).toFloat(),
        (b.width - i.left - i.right).toFloat(), (b.height - i.top - i.bottom).toFloat(),
    )
}.getOrDefault(ScreenBounds(0f, 0f, 1440f, 900f))

@Composable
fun OverlayContent(ui: OverlayUi, expanded: Boolean, actions: OverlayActions) {
    MaterialTheme(colorScheme = OverlayScheme) {
        Column(
            Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Bottom,
        ) {
            if (expanded) {
                DetailCard(ui, actions, Modifier.weight(1f, fill = false))
                Spacer(Modifier.height(6.dp))
            }
            Pill(ui, actions)
        }
    }
}

// ---- the pill ---------------------------------------------------------------------------------------------

@Composable
private fun Pill(ui: OverlayUi, actions: OverlayActions) {
    Row(
        Modifier.width(pillWidth(ui)).height(44.dp).clip(RoundedCornerShape(22.dp)).background(OverlayColors.surface)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        when (ui.phase) {
            Phase.Listening -> {
                Waveform(ui.levels, Modifier.weight(1f).height(26.dp))
                if (ui.locked) {
                    Spacer(Modifier.width(8.dp))
                    Icon(Icons.Default.Lock, "Hands-free", Modifier.size(14.dp), tint = OverlayColors.muted)
                }
            }
            Phase.Transcribing, Phase.Polishing -> {
                Dots(OverlayColors.busy)
                Spacer(Modifier.width(10.dp))
                Text(if (ui.phase == Phase.Transcribing) "Transcribing" else "Polishing", color = OverlayColors.text, fontSize = 13.sp)
            }
            Phase.Done -> {
                Icon(Icons.Default.Check, null, Modifier.size(16.dp), tint = OverlayColors.accent)
                Spacer(Modifier.width(8.dp))
                Text("Typed · ⌘Z undoes it", color = OverlayColors.text, fontSize = 12.sp, maxLines = 1)
            }
            Phase.Error -> {
                Icon(Icons.Default.ErrorOutline, null, Modifier.size(16.dp), tint = OverlayColors.error)
                Spacer(Modifier.width(8.dp))
                Text(
                    ui.message.orEmpty(), Modifier.weight(1f).then(if (ui.openSettings) Modifier.clickable(onClick = actions.onOpenSettings) else Modifier),
                    color = OverlayColors.text, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            Phase.Idle -> Unit
        }
    }
}

/** Scrolling loudness bars, newest on the right. */
@Composable
fun Waveform(levels: List<Float>, modifier: Modifier = Modifier, bars: Int = 30) {
    Canvas(modifier) {
        val barWidth = 3.dp.toPx()
        val gap = (size.width - bars * barWidth) / (bars - 1).coerceAtLeast(1)
        val minH = 3.dp.toPx()
        val shown = (List(maxOf(0, bars - levels.size)) { 0f } + levels.takeLast(bars))
        shown.forEachIndexed { i, level ->
            val h = minH + (size.height - minH) * level.coerceIn(0f, 1f)
            val age = (i + 1f) / bars // older bars fade out toward the left
            drawRoundRect(
                color = OverlayColors.accent.copy(alpha = 0.25f + 0.75f * age),
                topLeft = Offset(i * (barWidth + gap), (size.height - h) / 2f),
                size = Size(barWidth, h),
                cornerRadius = CornerRadius(barWidth / 2f),
            )
        }
    }
}

@Composable
private fun Dots(color: Color) {
    val transition = rememberInfiniteTransition(label = "dots")
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(3) { i ->
            val alpha by transition.animateFloat(
                0.25f, 1f,
                infiniteRepeatable(tween(600, delayMillis = i * 150, easing = LinearEasing), RepeatMode.Reverse),
                label = "dot$i",
            )
            Box(Modifier.size(7.dp).clip(CircleShape).background(color.copy(alpha = alpha)))
        }
    }
}

// ---- the hover card -----------------------------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailCard(ui: OverlayUi, actions: OverlayActions, modifier: Modifier = Modifier) {
    Column(
        modifier.width(ExpandedSize.width).clip(RoundedCornerShape(18.dp)).background(OverlayColors.card).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(ui.mode?.name ?: "Typosaurus", color = OverlayColors.accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(
                "  ·  ${if (ui.category == AppCategory.Other && ui.phase == Phase.Listening) "style follows the app" else ui.category.label}",
                color = OverlayColors.muted, fontSize = 12.sp,
            )
            Spacer(Modifier.weight(1f))
            val hint = when {
                ui.phase != Phase.Listening -> ""
                ui.locked -> "Hands-free · press the hotkey again to finish"
                else -> "Release the hotkey to finish"
            }
            Text(hint, color = OverlayColors.muted, fontSize = 11.sp)
        }

        // What has been heard so far; the newest words stay in view.
        val scroll = rememberScrollState()
        val shown = when {
            ui.phase == Phase.Done -> ui.result
            ui.heard.isNotEmpty() -> ui.heard + if (ui.working || ui.phase == Phase.Listening) " …" else ""
            else -> ""
        }
        LaunchedEffect(shown) { scroll.animateScrollTo(scroll.maxValue) }
        Box(
            Modifier.fillMaxWidth().heightIn(min = 76.dp, max = 112.dp).clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF111111)).padding(10.dp).verticalScroll(scroll),
        ) {
            Text(
                shown.ifEmpty { if (ui.phase == Phase.Listening) "Listening… start speaking" else "" },
                color = if (shown.isEmpty()) OverlayColors.muted else OverlayColors.text,
                fontSize = 14.sp, lineHeight = 20.sp,
            )
        }

        if (ui.phase == Phase.Listening || ui.phase == Phase.Transcribing) {
            ChipGroup("Tone") {
                ToneChip("Auto", ui.style == null && ui.mode?.style == null) { actions.onStyle(null) }
                listOf(DictationStyle.Casual, DictationStyle.Natural, DictationStyle.Formal, DictationStyle.Raw).forEach { s ->
                    ToneChip(s.label, ui.style == s || (ui.style == null && ui.mode?.style == s)) { actions.onStyle(s) }
                }
            }
            ChipGroup("Format") {
                VoiceTemplates.all.forEach { t ->
                    ToneChip("${t.icon} ${t.name}", ui.template.id == t.id) { actions.onTemplate(t) }
                }
            }
        }

        if (ui.phase == Phase.Listening) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = actions.onCancel) {
                    Icon(Icons.Default.Close, null, Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("Cancel")
                }
                TextButton(onClick = actions.onStop) {
                    Icon(Icons.Default.Check, null, Modifier.size(16.dp), tint = OverlayColors.accent)
                    Spacer(Modifier.width(4.dp)); Text("Insert", color = OverlayColors.accent)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChipGroup(label: String, content: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.Top) {
        Text(label, Modifier.width(52.dp).padding(top = 8.dp), color = OverlayColors.muted, fontSize = 11.sp)
        FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            content()
        }
    }
}

@Composable
private fun ToneChip(text: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected, onClick = onClick,
        label = { Text(text, fontSize = 11.sp, maxLines = 1) },
        modifier = Modifier.height(28.dp),
        colors = FilterChipDefaults.filterChipColors(
            containerColor = Color.Transparent, labelColor = OverlayColors.muted,
            selectedContainerColor = Color(0xFF1F4D36), selectedLabelColor = OverlayColors.text,
        ),
    )
}
