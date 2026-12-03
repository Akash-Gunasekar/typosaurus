package com.example.aikeyboard.desktop

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.application
import androidx.compose.ui.window.isTraySupported
import com.example.aikeyboard.core.dictation.DictationPipeline
import com.example.aikeyboard.core.provider.OkHttpEngine
import com.example.aikeyboard.core.provider.ProviderRegistry
import com.example.aikeyboard.core.provider.ResilientStreamer
import com.github.kwhat.jnativehook.GlobalScreen
import com.github.kwhat.jnativehook.keyboard.NativeKeyEvent
import com.github.kwhat.jnativehook.keyboard.NativeKeyListener
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.util.logging.Level
import java.util.logging.Logger

/** Listens for keys system-wide (needs "Input Monitoring" on macOS) and feeds them to the [ChordTracker]. */
class GlobalHotkeys(private val tracker: ChordTracker, private val onEvent: (HotkeyEvent) -> Unit) : NativeKeyListener {

    /** Null when listening; otherwise why not. */
    fun start(): String? = try {
        Logger.getLogger(GlobalScreen::class.java.`package`.name).apply { level = Level.OFF; useParentHandlers = false }
        GlobalScreen.registerNativeHook()
        GlobalScreen.addNativeKeyListener(this)
        null
    } catch (e: Throwable) {
        e.message?.takeIf { it.isNotBlank() } ?: "the system refused keyboard access"
    }

    fun stop() {
        runCatching {
            GlobalScreen.removeNativeKeyListener(this)
            GlobalScreen.unregisterNativeHook()
        }
    }

    override fun nativeKeyPressed(e: NativeKeyEvent) { tracker.keyDown(map(e.keyCode), System.currentTimeMillis())?.let(onEvent) }
    override fun nativeKeyReleased(e: NativeKeyEvent) { tracker.keyUp(map(e.keyCode), System.currentTimeMillis())?.let(onEvent) }

    private fun map(code: Int): Key = when (code) {
        NativeKeyEvent.VC_CONTROL -> Key.Ctrl
        NativeKeyEvent.VC_ALT -> Key.Alt
        NativeKeyEvent.VC_SHIFT -> Key.Shift
        NativeKeyEvent.VC_META -> Key.Cmd
        NativeKeyEvent.VC_SPACE -> Key.Space
        NativeKeyEvent.VC_ESCAPE -> Key.Esc
        else -> Key.Other
    }
}

/** A small round menu-bar icon drawn in code (a dot with waveform bars), tinted by what the app is doing. */
private fun trayIcon(color: java.awt.Color): BitmapPainter {
    val size = 44
    val image = BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB)
    val g = image.createGraphics()
    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
    g.color = java.awt.Color(22, 22, 22)
    g.fillOval(2, 2, size - 4, size - 4)
    g.color = color
    listOf(10 to 8, 17 to 16, 24 to 24, 31 to 16, 38 to 8).forEachIndexed { _, (x, h) ->
        g.fillRoundRect(x - 3, size / 2 - h / 2, 5, h, 5, 5)
    }
    g.dispose()
    return BitmapPainter(image.toComposeImageBitmap())
}

fun main() {
    System.setProperty("apple.awt.UIElement", "true") // menu-bar app: no Dock icon
    val store = ConfigStore()
    val keys = defaultKeyStore()
    val registry = ProviderRegistry(keys, { store.config.value.app }, OkHttpEngine())
    val pipeline = DictationPipeline({ id, model -> registry.transcriber(id, model) }, ResilientStreamer(registry), { store.config.value.app })
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val tracker = ChordTracker({ store.config.value.modes })
    val cues: CuePlayer = JavaSoundCues()
    fun cue(c: Cue) { if (store.config.value.sounds) cues.play(c) }
    lateinit var watcher: CorrectionWatcher
    val session = DictationSession(
        scope, pipeline, { store.config.value },
        if (System.getenv("TYPOSAURUS_DEMO_MIC") == "1") DemoMic() else JavaSoundMic(), ClipboardOutput(),
        modifiersDown = { tracker.modifiersDown },
        cue = ::cue,
        cueGateMs = { if (store.config.value.sounds) Tones.durationMs(Cue.Start) else 0 },
        // Once the text is in the app, watch the text box for a while: a word the user fixes is learned.
        onInserted = { typed -> if (store.config.value.learnCorrections) watcher.watch(typed) },
    )
    val learning = LearningCoordinator(store, session, ::cue)
    watcher = CorrectionWatcher(scope, if (Platform.isMac) MacFieldReader() else NoFieldReader) { learning.learned(it) }
    val hotkeyStatus = MutableStateFlow<String?>(null)
    val hotkeys = GlobalHotkeys(tracker) { event ->
        when (event) {
            is HotkeyEvent.Start -> { watcher.stop(); session.start(event.mode) }
            is HotkeyEvent.Upgrade -> session.upgrade(event.mode)
            HotkeyEvent.Lock -> session.lock()
            HotkeyEvent.Dialog -> session.openDialog()
            HotkeyEvent.Stop -> session.stop()
            HotkeyEvent.Cancel -> session.cancel()
        }
    }

    application {
        val ui by session.ui.collectAsState()
        val cfg by store.config.collectAsState()
        val status by hotkeyStatus.collectAsState()
        val systemDark = isSystemInDarkTheme()
        val theme = remember(cfg.mode, cfg.app.palette, systemDark) { overlayTheme(cfg, systemDark) }
        // First run: open the settings so the privacy notice and a key can be set.
        var settingsOpen by remember { mutableStateOf(!cfg.app.consentGiven) }
        LaunchedEffect(Unit) { hotkeyStatus.value = hotkeys.start() }

        val icon = remember(ui.phase) {
            trayIcon(
                when (ui.phase) {
                    Phase.Listening -> java.awt.Color(0, 230, 118)
                    Phase.Transcribing, Phase.Polishing -> java.awt.Color(255, 200, 87)
                    Phase.Error -> java.awt.Color(255, 107, 107)
                    else -> java.awt.Color(190, 190, 190)
                },
            )
        }
        if (isTraySupported) {
            Tray(icon = icon, tooltip = "Typosaurus Voice", menu = {
                Item("Settings…", onClick = { settingsOpen = true })
                Separator()
                Item("Quit", onClick = { hotkeys.stop(); exitApplication() })
            })
        }

        OverlayWindow(
            ui, cfg.overlayBottomMargin,
            OverlayActions(
                onStop = { tracker.reset(); session.stop() },
                onCancel = { tracker.reset(); session.cancel() },
                onStyle = session::setStyle,
                onTemplate = session::setTemplate,
                onOpenSettings = { settingsOpen = true },
                onUndoLearned = { session.ui.value.learned?.let(learning::undo) },
                onMode = session::upgrade,
            ),
            theme,
            modes = cfg.modes,
        )
        if (settingsOpen) SettingsWindow(store, keys, status, theme) { settingsOpen = false }
    }
}
