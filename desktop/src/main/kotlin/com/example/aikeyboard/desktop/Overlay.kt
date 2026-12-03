package com.example.aikeyboard.desktop

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.filled.AutoStories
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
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
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

class OverlayActions(
    val onStop: () -> Unit = {},
    val onCancel: () -> Unit = {},
    val onStyle: (DictationStyle?) -> Unit = {},
    val onTemplate: (VoiceTemplate) -> Unit = {},
    val onOpenSettings: () -> Unit = {},
    val onUndoLearned: () -> Unit = {},
    /** Switch to another hotkey mode (for example from Dictate to Edit selection) for this recording. */
    val onMode: (HotkeyMode) -> Unit = {},
)

/** A back-ease-out: overshoots a little and settles, which is what makes things look like they "pop". */
private val Overshoot = Easing { x ->
    val t = x - 1f
    t * t * (2.6f * t + 1.6f) + 1f
}

/** The pill is as wide as its content needs; the width animates between states. */
private fun pillWidth(ui: OverlayUi): Dp = when (ui.phase) {
    Phase.Listening -> if (ui.locked) 214.dp else 188.dp
    Phase.Transcribing, Phase.Polishing -> 168.dp
    Phase.Done -> 210.dp
    Phase.Error -> 380.dp
    Phase.Learning -> 262.dp
    Phase.Learned -> 430.dp
    Phase.Idle -> 188.dp
}

/** The compact window is as wide as the widest pill, so the pill can grow and shrink smoothly inside it. */
private val CompactWidth = 440.dp

/** Wide enough for the tone row on one line and tall enough for every chip row and the buttons. */
val ExpandedSize = DpSize(468.dp, 486.dp)

/** The "added to dictionary" pop-up gets headroom, so its bubbles have room to rise. */
private val ToastSize = DpSize(CompactWidth, 104.dp)

fun overlaySize(ui: OverlayUi, expanded: Boolean): DpSize = when {
    expanded -> ExpandedSize
    ui.phase == Phase.Learned -> ToastSize
    else -> DpSize(CompactWidth, 44.dp)
}

private val cardPhases = setOf(Phase.Listening, Phase.Transcribing, Phase.Polishing, Phase.Done)

/**
 * The overlay window: bottom-centre of the main screen, always on top, never taking keyboard focus. It stays alive
 * a moment after a dictation ends so the exit animation can play, and the hover card gets a moment to close.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun OverlayWindow(ui: OverlayUi, bottomMargin: Int, actions: OverlayActions, theme: OverlayTheme, modes: List<HotkeyMode> = emptyList()) {
    val active = ui.phase != Phase.Idle

    var hovered by remember { mutableStateOf(false) }
    var lingering by remember { mutableStateOf(false) }
    LaunchedEffect(hovered) {
        if (hovered) lingering = true else { delay(450); lingering = false } // a quick slip off the card doesn't close it
    }
    // The dialog stays open after a double tap and shows the typed text for a few seconds; otherwise it follows the mouse.
    val wantsCard = ui.phase in cardPhases && (lingering || ui.pinned || ui.phase == Phase.Done)

    var bigWindow by remember { mutableStateOf(false) }
    LaunchedEffect(wantsCard) { if (wantsCard) bigWindow = true else { delay(280); bigWindow = false } }

    var windowVisible by remember { mutableStateOf(false) }
    LaunchedEffect(active) { if (active) windowVisible = true else { delay(360); windowVisible = false } }

    // While the exit animation plays the overlay keeps showing what it showed last.
    var lastUi by remember { mutableStateOf(ui) }
    SideEffect { if (active) lastUi = ui }

    val size = overlaySize(ui, bigWindow)
    val bounds = remember { screenBounds() }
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
        visible = windowVisible,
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
            OverlayContent(if (active) ui else lastUi, wantsCard, actions, theme, visible = active, modes = modes)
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

/**
 * The overlay itself. [visible] drives the entrance (a springy pop from the bottom edge) and the exit; [expanded]
 * slides the hover card open above the pill.
 */
@Composable
fun OverlayContent(ui: OverlayUi, expanded: Boolean, actions: OverlayActions, theme: OverlayTheme, visible: Boolean = true, modes: List<HotkeyMode> = emptyList()) {
    CompositionLocalProvider(LocalOverlay provides theme) {
        MaterialTheme(colorScheme = theme.colorScheme, typography = AppTypography) {
            AnimatedVisibility(
                visible = visible,
                modifier = Modifier.fillMaxSize(),
                enter = scaleIn(spring(dampingRatio = 0.62f, stiffness = 520f), initialScale = 0.5f, transformOrigin = TransformOrigin(0.5f, 1f)) + fadeIn(tween(120)),
                exit = scaleOut(tween(200), targetScale = 0.85f, transformOrigin = TransformOrigin(0.5f, 1f)) + fadeOut(tween(200)),
            ) {
                Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                    AnimatedVisibility(
                        visible = expanded,
                        enter = fadeIn(tween(170)) + slideInVertically(spring(dampingRatio = 0.78f, stiffness = 420f)) { it / 5 } + expandVertically(spring(stiffness = 500f)),
                        exit = fadeOut(tween(110)) + slideOutVertically(tween(170)) { it / 6 } + shrinkVertically(tween(170)),
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            DetailCard(ui, actions, modes)
                            Spacer(Modifier.height(6.dp))
                        }
                    }
                    Pill(ui, actions)
                }
            }
        }
    }
}

// ---- the pill ---------------------------------------------------------------------------------------------

private data class PillState(val phase: Phase, val locked: Boolean)

@Composable
private fun Pill(ui: OverlayUi, actions: OverlayActions) {
    val t = LocalOverlay.current
    val width by animateDpAsState(pillWidth(ui), spring(dampingRatio = 0.8f, stiffness = 380f), label = "pillWidth")
    val shape = RoundedCornerShape(22.dp)
    Box(contentAlignment = Alignment.Center) {
        Row(
            Modifier.width(width).height(44.dp).clip(shape).background(t.surface).border(1.dp, t.border, shape).padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            AnimatedContent(
                targetState = PillState(ui.phase, ui.locked),
                transitionSpec = {
                    (fadeIn(tween(180)) + slideInVertically(spring(dampingRatio = 0.8f, stiffness = 500f)) { it / 3 }) togetherWith fadeOut(tween(90))
                },
                contentAlignment = Alignment.Center,
                label = "pillBody",
            ) { s -> PillBody(ui, s.phase, actions) }
        }
        // Bubbles float up from the pill when text is typed or a word is learned.
        val burst: Any? = when (ui.phase) {
            Phase.Done -> "done:${ui.result.length}"
            Phase.Learned -> "learned:${ui.learned}"
            else -> null
        }
        Bubbles(burst, t.accent, Modifier.matchParentSize())
    }
}

@Composable
private fun PillBody(ui: OverlayUi, phase: Phase, actions: OverlayActions) {
    val t = LocalOverlay.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        when (phase) {
            Phase.Listening -> {
                Waveform(ui.levels, Modifier.weight(1f).height(26.dp))
                if (ui.locked) {
                    Spacer(Modifier.width(8.dp))
                    Icon(Icons.Default.Lock, "Hands-free", Modifier.size(14.dp), tint = t.muted)
                }
            }
            Phase.Transcribing, Phase.Polishing -> {
                Dots(t.busy)
                Spacer(Modifier.width(10.dp))
                Text(if (phase == Phase.Transcribing) "Transcribing" else "Polishing", color = t.text, fontSize = 13.sp)
            }
            Phase.Done -> {
                PopIcon(Icons.Default.Check, t.accent)
                Spacer(Modifier.width(8.dp))
                Text("Typed · ${Platform.undoShortcut} undoes it", color = t.text, fontSize = 12.sp, maxLines = 1)
            }
            Phase.Error -> {
                PopIcon(Icons.Default.ErrorOutline, t.error)
                Spacer(Modifier.width(8.dp))
                Text(
                    ui.message.orEmpty(),
                    Modifier.weight(1f).then(if (ui.openSettings) Modifier.clickable(onClick = actions.onOpenSettings) else Modifier),
                    color = t.text, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            Phase.Learning -> {
                Dots(t.busy)
                Spacer(Modifier.width(10.dp))
                Text("Learning your correction", color = t.text, fontSize = 13.sp)
            }
            Phase.Learned -> {
                PopIcon(Icons.Default.AutoStories, t.accent)
                Spacer(Modifier.width(8.dp))
                Text("Added to dictionary", color = t.muted, fontSize = 12.sp, maxLines = 1)
                Spacer(Modifier.width(8.dp))
                Text(
                    ui.learned?.let { if (it.caseOnly) it.written else "${it.heard} → ${it.written}" }.orEmpty(),
                    Modifier.weight(1f), color = t.accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                TextButton(onClick = actions.onUndoLearned, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) {
                    Text("Undo", color = t.text, fontSize = 12.sp)
                }
            }
            Phase.Idle -> Unit
        }
    }
}

/** An icon that pops in with a little overshoot. */
@Composable
private fun PopIcon(icon: ImageVector, tint: Color) {
    val scale = remember { Animatable(0f) }
    LaunchedEffect(Unit) { scale.animateTo(1f, tween(380, easing = Overshoot)) }
    Icon(icon, null, Modifier.size(16.dp).graphicsLayer { scaleX = scale.value; scaleY = scale.value }, tint = tint)
}

/** Scrolling loudness bars, newest on the right. */
@Composable
fun Waveform(levels: List<Float>, modifier: Modifier = Modifier, bars: Int = 30) {
    val t = LocalOverlay.current
    Canvas(modifier) {
        val barWidth = 3.dp.toPx()
        val gap = (size.width - bars * barWidth) / (bars - 1).coerceAtLeast(1)
        val minH = 3.dp.toPx()
        val shown = (List(maxOf(0, bars - levels.size)) { 0f } + levels.takeLast(bars))
        shown.forEachIndexed { i, level ->
            val h = minH + (size.height - minH) * level.coerceIn(0f, 1f)
            val age = (i + 1f) / bars // older bars fade out toward the left
            drawRoundRect(
                color = t.accent.copy(alpha = 0.25f + 0.75f * age),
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
            val pulse by transition.animateFloat(
                0f, 1f,
                infiniteRepeatable(tween(600, delayMillis = i * 150, easing = LinearEasing), RepeatMode.Reverse),
                label = "dot$i",
            )
            Box(
                Modifier.size(7.dp).graphicsLayer { translationY = -pulse * 3.dp.toPx() }.clip(CircleShape)
                    .background(color.copy(alpha = 0.25f + 0.75f * pulse)),
            )
        }
    }
}

/**
 * Ring-shaped bubbles that rise from the pill and pop. Starts again whenever [trigger] changes (and not at all
 * while it is null).
 */
@Composable
private fun Bubbles(trigger: Any?, color: Color, modifier: Modifier = Modifier) {
    val progress = remember { Animatable(1f) }
    LaunchedEffect(trigger) {
        if (trigger != null) {
            progress.snapTo(0f)
            progress.animateTo(1f, tween(1_000, easing = LinearOutSlowInEasing))
        }
    }
    val seeds = remember { Random(7).let { r -> List(11) { Triple(r.nextFloat(), r.nextFloat(), r.nextFloat()) } } }
    Canvas(modifier) {
        val p = progress.value
        if (p >= 1f) return@Canvas
        seeds.forEach { (x, speed, sizeSeed) ->
            val cx = size.width * (0.12f + 0.76f * x) + sin(p * 2f * PI.toFloat() * (1f + speed) + x * 9f) * 7.dp.toPx()
            // they leave from the top edge of the pill, so they never sit on top of its text
            val cy = -2.dp.toPx() - p * (30.dp.toPx() + speed * 50.dp.toPx())
            val radius = (2.5f + sizeSeed * 4f).dp.toPx() * (0.55f + 0.45f * (1f - p))
            val alpha = (minOf(1f, p * 8f) * (1f - p) * 0.95f).coerceIn(0f, 1f) // fade in, then pop away
            drawCircle(color.copy(alpha = alpha), radius, Offset(cx, cy), style = Stroke(1.6.dp.toPx()))
        }
    }
}

// ---- the hover card -----------------------------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailCard(ui: OverlayUi, actions: OverlayActions, modes: List<HotkeyMode>, modifier: Modifier = Modifier) {
    val t = LocalOverlay.current
    Column(
        modifier.width(ExpandedSize.width).clip(RoundedCornerShape(18.dp)).background(t.card).border(1.dp, t.border, RoundedCornerShape(18.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(ui.mode?.name ?: "Typosaurus", color = t.accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(
                "  ·  ${if (ui.category == AppCategory.Other && ui.phase == Phase.Listening) "style follows the app" else ui.category.label}",
                color = t.muted, fontSize = 12.sp,
            )
            Spacer(Modifier.weight(1f))
            val hint = when {
                ui.phase == Phase.Done -> "Typed"
                ui.phase != Phase.Listening -> ""
                ui.pinned -> "Dialog open · press the hotkey to insert"
                ui.locked -> "Hands-free · press the hotkey again to finish"
                else -> "Release the hotkey to finish"
            }
            Text(hint, color = t.muted, fontSize = 11.sp)
        }

        // What has been heard so far; each new word bubbles in, and the newest stay in view.
        val scroll = rememberScrollState()
        val shown = if (ui.phase == Phase.Done) ui.result else ui.heard
        LaunchedEffect(shown) { scroll.animateScrollTo(scroll.maxValue) }
        Box(
            Modifier.fillMaxWidth().heightIn(min = 76.dp, max = 112.dp).clip(RoundedCornerShape(12.dp))
                .background(t.well).padding(10.dp).verticalScroll(scroll),
        ) {
            when {
                shown.isEmpty() -> Text(
                    if (ui.phase == Phase.Listening) "Listening… start speaking" else "",
                    color = t.muted, fontSize = 14.sp, lineHeight = 20.sp,
                )
                ui.phase == Phase.Done -> key(ui.result) { BubbleWords(shown, t.text, staggerMs = 26) }
                else -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    BubbleWords(shown, t.text, staggerMs = 38)
                    if (ui.working || ui.phase == Phase.Listening) Dots(t.muted)
                }
            }
        }

        if (ui.phase == Phase.Listening || ui.phase == Phase.Transcribing) {
            val choices = modes.filter { it.enabled }
            if (ui.phase == Phase.Listening && choices.size > 1) {
                ChipGroup("Mode") {
                    choices.forEach { m -> ToneChip(m.name, ui.mode?.id == m.id) { actions.onMode(m) } }
                }
            }
            ChipGroup("Tone") {
                ToneChip("Auto", ui.style == null && ui.mode?.style == null) { actions.onStyle(null) }
                listOf(DictationStyle.Casual, DictationStyle.Natural, DictationStyle.Formal, DictationStyle.Raw).forEach { s ->
                    ToneChip(s.label, ui.style == s || (ui.style == null && ui.mode?.style == s)) { actions.onStyle(s) }
                }
            }
            ChipGroup("Format") {
                VoiceTemplates.all.forEach { tpl ->
                    ToneChip("${tpl.icon} ${tpl.name}", ui.template.id == tpl.id) { actions.onTemplate(tpl) }
                }
            }
        }

        if (ui.phase == Phase.Listening) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = actions.onCancel) {
                    Icon(Icons.Default.Close, null, Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("Cancel")
                }
                TextButton(onClick = actions.onStop) {
                    Icon(Icons.Default.Check, null, Modifier.size(16.dp), tint = t.accent)
                    Spacer(Modifier.width(4.dp)); Text("Insert", color = t.accent)
                }
            }
        }
    }
}

/**
 * The words laid out in order, each one popping in (rising, growing, with a little overshoot) a beat after the one
 * before. Words that are already on screen stay still; only new ones animate, so a long dictation doesn't replay.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BubbleWords(text: String, color: Color, staggerMs: Int, maxWords: Int = 64) {
    val t = LocalOverlay.current
    val all = remember(text) { text.split(Regex("\\s+")).filter { it.isNotEmpty() } }
    val shown = if (all.size > maxWords) all.takeLast(maxWords) else all
    val dropped = all.size - shown.size
    val before = remember { intArrayOf(0) } // how many words were on screen before this update
    val firstNew = before[0]
    SideEffect { before[0] = shown.size }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        if (dropped > 0) Text("…", color = t.muted, fontSize = 14.sp, lineHeight = 20.sp)
        shown.forEachIndexed { i, word ->
            key(dropped + i) { BubbleWord(word, color, delayMs = if (i >= firstNew) (i - firstNew) * staggerMs else 0) }
        }
    }
}

@Composable
private fun BubbleWord(word: String, color: Color, delayMs: Int) {
    val p = remember { Animatable(0f) }
    LaunchedEffect(Unit) { p.animateTo(1f, tween(380, delayMillis = delayMs, easing = Overshoot)) }
    Text(
        word, color = color, fontSize = 14.sp, lineHeight = 20.sp,
        modifier = Modifier.graphicsLayer {
            alpha = p.value.coerceIn(0f, 1f)
            val s = 0.62f + 0.38f * p.value
            scaleX = s; scaleY = s
            translationY = (1f - p.value) * 16.dp.toPx()
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChipGroup(label: String, content: @Composable () -> Unit) {
    val t = LocalOverlay.current
    Row(verticalAlignment = Alignment.Top) {
        Text(label, Modifier.width(52.dp).padding(top = 8.dp), color = t.muted, fontSize = 11.sp)
        FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            content()
        }
    }
}

@Composable
private fun ToneChip(text: String, selected: Boolean, onClick: () -> Unit) {
    val t = LocalOverlay.current
    FilterChip(
        selected = selected, onClick = onClick,
        label = { Text(text, fontSize = 11.sp, maxLines = 1) },
        modifier = Modifier.height(28.dp),
        colors = FilterChipDefaults.filterChipColors(
            containerColor = Color.Transparent, labelColor = t.muted,
            selectedContainerColor = t.selected, selectedLabelColor = t.text,
        ),
    )
}
