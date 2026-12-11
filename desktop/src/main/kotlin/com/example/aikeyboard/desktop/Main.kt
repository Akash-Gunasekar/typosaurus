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
import com.example.aikeyboard.core.provider.LlmException
import com.example.aikeyboard.core.provider.OkHttpEngine
import com.example.aikeyboard.core.provider.ProviderRegistry
import com.example.aikeyboard.core.provider.ResilientStreamer
import com.example.aikeyboard.core.provider.userMessage
import com.github.kwhat.jnativehook.GlobalScreen
import com.github.kwhat.jnativehook.keyboard.NativeKeyEvent
import com.github.kwhat.jnativehook.keyboard.NativeKeyListener
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.util.logging.Level
import java.util.logging.Logger

/** Listens for keys system-wide (needs "Input Monitoring" on macOS) and feeds them to the [ChordTracker]. */
class GlobalHotkeys(private val tracker: ChordTracker, private val onEvent: (HotkeyEvent) -> Unit) : NativeKeyListener {
    @Volatile private var recorder: ChordRecorder? = null
    @Volatile private var onRecorded: ((ChordRecorder.Result) -> Unit)? = null

    /**
     * Listens for the next keys the user holds (to pick a new hotkey) instead of acting on them. Calling it with a
     * callback that ignores the result, or [cancelRecording], stops listening.
     */
    fun record(onResult: (ChordRecorder.Result) -> Unit) {
        tracker.reset()
        recorder = ChordRecorder()
        onRecorded = onResult
    }

    fun cancelRecording() { recorder = null; onRecorded = null }

    private fun feedRecorder(r: ChordRecorder, result: ChordRecorder.Result?) {
        if (result == null) return
        val callback = onRecorded
        cancelRecording()
        tracker.reset()
        callback?.invoke(result)
    }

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

    override fun nativeKeyPressed(e: NativeKeyEvent) {
        val key = map(e.keyCode)
        recorder?.let { feedRecorder(it, it.keyDown(key)); return }
        tracker.keyDown(key, System.currentTimeMillis())?.let(onEvent)
    }

    override fun nativeKeyReleased(e: NativeKeyEvent) {
        val key = map(e.keyCode)
        recorder?.let { feedRecorder(it, it.keyUp(key)); return }
        tracker.keyUp(key, System.currentTimeMillis())?.let(onEvent)
    }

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
    // On Windows one long-lived PowerShell does the Windows-only work: encrypting keys, finding the app in front, reading text boxes.
    val shell: PowerShellSession? = if (Platform.isWindows) PowerShellSession() else null
    val keys = defaultKeyStore(shell)
    val detector = AppDetector(shell)
    val http = OkHttpEngine()
    val registry = ProviderRegistry(keys, { store.config.value.app }, http)
    // Built-in speech recognition (Windows installer): used while "Recognize speech on this computer" is on.
    val localSpeech = LocalSpeech(logFile = java.io.File(Platform.configDir(), "whisper-server.log"))
    val localTranscriber = localSpeech.transcriber(http)
    fun useLocalSpeech() = localSpeech.available && store.config.value.localSpeech
    val pipeline = DictationPipeline(
        { id, model -> if (useLocalSpeech()) localTranscriber else registry.transcriber(id, model) },
        ResilientStreamer(registry), { store.config.value.app },
    )
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    // Load the model in the background now, so the first dictation doesn't wait for it.
    if (useLocalSpeech()) scope.launch { runCatching { localSpeech.ensureRunning() } }
    Runtime.getRuntime().addShutdownHook(Thread { localSpeech.stop() })
    val tracker = ChordTracker({ store.config.value.modes })
    val cues: CuePlayer = JavaSoundCues()
    fun cue(c: Cue) { if (store.config.value.sounds) cues.play(c) }
    lateinit var watcher: CorrectionWatcher
    val session = DictationSession(
        scope, pipeline, { store.config.value },
        if (System.getenv("TYPOSAURUS_DEMO_MIC") == "1") DemoMic() else JavaSoundMic(), ClipboardOutput(),
        appCategory = detector::category,
        modifiersDown = { tracker.modifiersDown },
        cue = ::cue,
        cueGateMs = { if (store.config.value.sounds) Tones.durationMs(Cue.Start) else 0 },
        // Once the text is in the app, watch the text box for a while: a word the user fixes is learned.
        onInserted = { typed -> if (store.config.value.learnCorrections) watcher.watch(typed) },
    )
    val learning = LearningCoordinator(store, session, ::cue)
    val fieldReader: FieldReader = when {
        Platform.isMac -> MacFieldReader()
        shell != null -> WindowsFieldReader(shell)
        else -> NoFieldReader
    }
    watcher = CorrectionWatcher(scope, fieldReader) { learning.learned(it) }
    val autostart = if (Platform.isWindows) WindowsAutostart() else null
    autostart?.refresh() // keep an enabled launcher pointing at this copy after an update or reinstall
    // "Test" next to a key: asks the provider for its models, which also proves the key works.
    val testProvider: suspend (String) -> String = { id ->
        try {
            "Connected — ${registry.get(id).listModels().size} models available."
        } catch (e: LlmException) {
            // A speech-only server (whisper.cpp, faster-whisper) answers but has no model list: that's fine for dictation.
            if (id == "custom" && e.httpCode == 404) "Reachable. It has no model list, which is normal for a speech-only server: dictation can still use it."
            else e.userMessage()
        } catch (e: Exception) {
            "Couldn't connect."
        }
    }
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
                Item("Quit", onClick = { hotkeys.stop(); shell?.stop(); localSpeech.stop(); exitApplication() })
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
        if (settingsOpen) {
            SettingsWindow(
                store, keys, status, theme, testProvider = testProvider,
                recordChord = { onResult -> hotkeys.record(onResult) }, autostart = autostart, localSpeechAvailable = localSpeech.available,
            ) { hotkeys.cancelRecording(); settingsOpen = false }
        }
    }
}
