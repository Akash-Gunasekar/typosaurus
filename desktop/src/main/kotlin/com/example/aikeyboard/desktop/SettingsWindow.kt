package com.example.aikeyboard.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Palette
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.rememberWindowState
import com.example.aikeyboard.core.action.AppSettings
import com.example.aikeyboard.core.action.LanguageNames
import com.example.aikeyboard.core.dictation.DictationSettings
import com.example.aikeyboard.core.dictation.DictationStyle
import com.example.aikeyboard.core.dictation.PersonalDictionary
import com.example.aikeyboard.core.dictation.Snippet
import com.example.aikeyboard.core.dictation.VoiceTemplates
import com.example.aikeyboard.core.provider.BaseUrlPolicy
import com.example.aikeyboard.core.provider.ProviderCatalog
import com.example.aikeyboard.core.provider.ProviderInfo
import kotlinx.coroutines.launch

internal val SttLanguages = listOf(
    "auto", "en", "ta", "hi", "te", "ml", "kn", "mr", "bn", "gu", "pa", "ur", "es", "fr", "de", "it", "pt",
    "nl", "ru", "ja", "ko", "zh", "ar", "tr", "id", "th", "vi", "pl", "sv",
)

internal fun languageLabel(code: String) = if (code == "auto") "Auto-detect" else "${LanguageNames.resolve(code)} ($code)"

/** A sensible starting model for the text-polish step of each provider. */
private val SuggestedModels = mapOf(
    "openai" to "gpt-4o-mini", "anthropic" to "claude-haiku-5-5", "groq" to "llama-3.3-70b-versatile",
    "openrouter" to "openai/gpt-4o-mini",
)

/** The pages of the main window. */
enum class Page(val label: String, val icon: ImageVector) {
    Home("Home", Icons.Default.Home),
    Speech("Speech to text", Icons.Default.Mic),
    Polish("AI polish", Icons.Default.AutoAwesome),
    Hotkeys("Hotkeys & modes", Icons.Default.Keyboard),
    Dictionary("Dictionary & snippets", Icons.AutoMirrored.Filled.MenuBook),
    Appearance("Appearance & sounds", Icons.Default.Palette),
    Keys("Keys & privacy", Icons.Default.Lock),
}

/**
 * The Typosaurus window: a home screen with what is set up and how to use it, and a page for each part (speech
 * models, AI polish, hotkeys, dictionary, appearance, keys). Opened from the tray, the overlay, or at first launch.
 */
@Composable
fun MainWindow(
    store: ConfigStore,
    keys: KeyStore,
    hotkeyStatus: String?,
    theme: OverlayTheme,
    speech: SpeechServices,
    /** Checks that a provider's key works (lists its models) and says what happened. */
    testProvider: suspend (String) -> String = { "" },
    /** Listens for the next keys the user holds and reports them; used to change a hotkey. */
    recordChord: ((ChordRecorder.Result) -> Unit) -> Unit = {},
    /** "Start when I sign in" (Windows only). */
    autostart: WindowsAutostart? = null,
    initialPage: Page = Page.Home,
    onRunSetup: () -> Unit = {},
    onClose: () -> Unit,
) {
    Window(onCloseRequest = onClose, title = "Typosaurus Voice", state = rememberWindowState(size = DpSize(1040.dp, 760.dp))) {
      CompositionLocalProvider(LocalOverlay provides theme) {
        MaterialTheme(colorScheme = theme.colorScheme, typography = AppTypography) {
            Surface(Modifier.fillMaxSize(), color = theme.background) {
                var page by remember(initialPage) { mutableStateOf(initialPage) }
                Row(Modifier.fillMaxSize()) {
                    Sidebar(page) { page = it }
                    Column(
                        Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(horizontal = 32.dp, vertical = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        when (page) {
                            Page.Home -> HomeScreen(store, keys, hotkeyStatus, speech, onOpen = { page = it }, onRunSetup = onRunSetup)
                            Page.Speech -> SpeechScreen(store, keys, speech, testProvider)
                            Page.Polish -> PolishSection(store, keys, testProvider)
                            Page.Hotkeys -> { HotkeysSection(store, hotkeyStatus, autostart); HorizontalDivider(); ModesTab(store, hotkeyStatus, recordChord) }
                            Page.Dictionary -> DictionaryTab(store)
                            Page.Appearance -> AppearanceSection(store)
                            Page.Keys -> KeysSection(store, keys, testProvider)
                        }
                    }
                }
            }
        }
      }
    }
}

@Composable
private fun Sidebar(page: Page, onPick: (Page) -> Unit) {
    val t = LocalOverlay.current
    Column(
        Modifier.width(230.dp).fillMaxHeight().background(t.well).padding(vertical = 20.dp, horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(Modifier.padding(start = 8.dp, bottom = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(t.accent), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.GraphicEq, null, tint = t.onAccent, modifier = Modifier.size(20.dp))
            }
            Column(Modifier.padding(start = 10.dp)) {
                Text("Typosaurus", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                Text("Voice", style = MaterialTheme.typography.bodySmall, color = t.muted)
            }
        }
        Page.entries.forEach { p ->
            val selected = p == page
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(if (selected) t.selected else Color.Transparent)
                    .clickable { onPick(p) }.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(p.icon, null, tint = if (selected) t.accent else t.muted, modifier = Modifier.size(20.dp))
                Text(p.label, Modifier.padding(start = 12.dp), fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
            }
        }
    }
}

@Composable
internal fun PageTitle(title: String, subtitle: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = LocalOverlay.current.muted)
    }
}

@Composable
internal fun Title(text: String) = Text(text, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)

@Composable
internal fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = LocalOverlay.current.muted)
}

@Composable
internal fun <T> Dropdown(label: String, current: String, options: List<Pair<String, T>>, onPick: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column {
        Hint(label)
        Box {
            OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) { Text(current.ifBlank { "—" }) }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                options.forEach { (text, value) -> DropdownMenuItem(text = { Text(text) }, onClick = { open = false; onPick(value) }) }
            }
        }
    }
}

/**
 * One provider's key: paste it, Save, and Test that it works. The key goes to the system's secure store (never to the
 * settings file). Providers with their own address (Ollama Cloud, a custom endpoint) also get a base URL field.
 */
@Composable
internal fun ApiKeyRow(provider: ProviderInfo, store: ConfigStore, keys: KeyStore, testProvider: suspend (String) -> String) {
    val scope = rememberCoroutineScope()
    val cfg by store.config.collectAsState()
    var saved by remember(provider.id) { mutableStateOf<Boolean?>(null) }
    var input by remember(provider.id) { mutableStateOf("") }
    var message by remember(provider.id) { mutableStateOf<String?>(null) }
    var busy by remember(provider.id) { mutableStateOf(false) }
    LaunchedEffect(provider.id) { saved = !keys.get(provider.id).isNullOrBlank() }
    val label = if (provider.id == "anthropic") "Anthropic (Claude)" else provider.displayName
    Surface(tonalElevation = 1.dp, shape = MaterialTheme.shapes.medium) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                Hint(
                    when {
                        saved == true -> "✓ key saved"
                        provider.keyRequired -> "no key yet"
                        else -> "key optional"
                    },
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    input, { input = it }, Modifier.weight(1f), singleLine = true, label = { Text("Paste your $label API key") },
                    visualTransformation = PasswordVisualTransformation(),
                )
                Button(enabled = input.isNotBlank() && !busy, onClick = {
                    scope.launch {
                        message = try {
                            keys.set(provider.id, input); input = ""; saved = true; "Saved."
                        } catch (e: KeyStoreException) {
                            e.message
                        } catch (e: Exception) {
                            "Couldn't save the key."
                        }
                    }
                }) { Text("Save") }
                OutlinedButton(enabled = (saved == true || !provider.keyRequired) && !busy, onClick = {
                    scope.launch { busy = true; message = "Testing…"; message = testProvider(provider.id); busy = false }
                }) { Text("Test") }
                if (saved == true) OutlinedButton(onClick = { scope.launch { keys.delete(provider.id); saved = false; message = "Removed." } }) { Text("Remove") }
            }
            if (provider.baseUrlEditable) {
                var base by remember(provider.id, cfg.app.baseUrls[provider.id]) { mutableStateOf(cfg.app.baseUrls[provider.id] ?: provider.defaultBaseUrl) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(base, { base = it }, Modifier.weight(1f), singleLine = true, label = { Text("Address (OpenAI-compatible, ends in /v1)") })
                    OutlinedButton(onClick = {
                        val problem = BaseUrlPolicy.validate(base)
                        if (problem != null) message = problem
                        else { store.updateApp { it.copy(baseUrls = it.baseUrls + (provider.id to base.trim())) }; message = "Address saved." }
                    }) { Text("Save address") }
                }
            }
            message?.let { Hint(it) }
        }
    }
}

@Composable
private fun AppearanceSection(store: ConfigStore) {
    val cfg by store.config.collectAsState()
    val app = cfg.app
    PageTitle("Appearance & sounds", "How Typosaurus looks and sounds.")
    Title("Appearance")
    Hint("Light is the default (the Android keyboard's light look). Pick a palette; every one has a dark and a light version (shown left and right). It applies to the overlay and this window.")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AppSettings.Theme.entries.forEach { mode ->
            FilterChip(
                selected = cfg.mode == mode, onClick = { store.update { it.copy(mode = mode) } },
                label = { Text(if (mode == AppSettings.Theme.System) "System" else mode.name) },
            )
        }
    }
    PaletteGrid(app.palette, { id -> store.updateApp { it.copy(palette = id) } })

    HorizontalDivider()
    Title("Sounds and learning")
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Sounds")
            Hint("A soft blip when listening starts and stops, a pop when the text is typed, and a sparkle when a word is learned.")
        }
        Switch(cfg.sounds, { v -> store.update { it.copy(sounds = v) } })
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Learn from my corrections")
            Hint(
                "After text is typed, Typosaurus looks at the text box for up to a minute. If you fix a word (say “cloud” to " +
                    "“Claude”) it is added to your dictionary and a pop-up tells you, with Undo. It needs the Accessibility " +
                    "permission, skips password boxes, works only in apps that share their text, and keeps nothing but the learned word.",
            )
        }
        Switch(cfg.learnCorrections, { v -> store.update { it.copy(learnCorrections = v) } })
    }
}

@Composable
private fun KeysSection(store: ConfigStore, keys: KeyStore, testProvider: suspend (String) -> String) {
    val cfg by store.config.collectAsState()
    val app = cfg.app
    PageTitle("Keys & privacy", "Your API keys and what leaves this computer.")
    Title("Privacy")
    Row(verticalAlignment = Alignment.Top) {
        Checkbox(app.consentGiven, { v -> store.updateApp { it.copy(consentGiven = v) } })
        Text(
            PrivacyText,
            style = MaterialTheme.typography.bodyMedium,
        )
    }

    HorizontalDivider()
    Title("API keys")
    Hint(
        "Everyone uses their own keys. Yours are kept in ${Platform.keyStorage} and sent only to the provider they belong to. " +
            "Environment variables such as ANTHROPIC_API_KEY, OPENAI_API_KEY, GROQ_API_KEY or FISH_API_KEY also work. Cloud speech " +
            "recognition can use OpenAI, Groq, Fish Audio or a custom Whisper endpoint; the AI polish can use any of the AI providers, including Claude.",
    )
    ProviderCatalog.all.forEach { p -> ApiKeyRow(p, store, keys, testProvider) }
    SpeechCatalog.extraKeyProviders.forEach { (id, name) -> SimpleKeyRow(id, name, keys) }
}

internal const val PrivacyText =
    "I understand: models that run on this computer and Windows speech keep my voice here. If I pick a cloud speech " +
        "service, a short audio clip of my speech goes straight from this computer to it, and when AI polish is on the text goes " +
        "to the AI provider I choose, over HTTPS. There is no Typosaurus server, nothing is stored, and audio is dropped from " +
        "memory once transcribed."

@Composable
private fun HotkeysSection(store: ConfigStore, hotkeyStatus: String?, autostart: WindowsAutostart?) {
    val cfg by store.config.collectAsState()
    PageTitle("Hotkeys & modes", "Hold the keys, speak, let go: the polished text is typed where your cursor is.")
    Title(if (Platform.isMac) "Hotkeys and permissions" else "Hotkeys")
    val dictateKeys = cfg.modes.firstOrNull { it.id == "dictate" && it.enabled }?.chordLabel()
    Hint(
        if (hotkeyStatus == null) {
            "Hotkeys are active. Hold ${dictateKeys ?: "your dictate keys"} and speak; let go and the polished text is typed. " +
                "Tap it quickly for hands-free, double-tap to open the dialog (tone, format, ask, edit). Esc cancels. " +
                "Change the keys in the Hotkeys & modes tab."
        } else "Hotkeys are not active: $hotkeyStatus",
    )
    if (Platform.isWindows) {
        Hint(
            "On Windows no special permission is needed for hotkeys. Allow microphone access for desktop apps in Settings › Privacy & security › Microphone. " +
                "Typing into an app that runs as administrator only works if Typosaurus runs as administrator too. The default keys are Ctrl+Win, " +
                "not Ctrl+Alt, which is AltGr on many keyboards.",
        )
        if (autostart != null) {
            var onSignIn by remember { mutableStateOf(autostart.isEnabled()) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Start when I sign in")
                    Hint(if (autostart.available) "Adds a small launcher to your Startup folder." else "Available in the installed app or the packaged jar (not from a build folder).")
                }
                Switch(onSignIn, { v -> if (v) { onSignIn = autostart.enable() } else { autostart.disable(); onSignIn = false } }, enabled = autostart.available)
            }
        }
    }
    if (Platform.isMac) {
        Hint("macOS needs three permissions for the app that launches this one (Terminal, your IDE, or Typosaurus Voice): Input Monitoring (to see the hotkey), Accessibility (to type), and Microphone.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = MacPermissions::openInputMonitoring) { Text("Input Monitoring") }
            OutlinedButton(onClick = MacPermissions::openAccessibility) { Text("Accessibility") }
            OutlinedButton(onClick = MacPermissions::openMicrophone) { Text("Microphone") }
        }
        Hint("Restart the app after allowing Input Monitoring.")
    }
}

/**
 * The AI rewrite after speech-to-text. It works on the transcript whichever speech model made it (Windows, a local
 * model or a cloud service), so the speech choice and the polish choice are independent.
 */
@Composable
internal fun PolishSection(store: ConfigStore, keys: KeyStore, testProvider: suspend (String) -> String, compact: Boolean = false) {
    val cfg by store.config.collectAsState()
    val app = cfg.app
    val d = app.dictation
    fun dictation(change: (DictationSettings) -> DictationSettings) = store.updateApp { it.copy(dictation = change(it.dictation)) }
    if (!compact) PageTitle("AI polish", "After any speech model has written down what you said, an AI can tidy it: no “um”s, proper punctuation, your tone.")
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Polish what I say")
            Hint("Removes “um”s, keeps your corrections' final wording, fixes punctuation, and applies the tone. Off types the words as spoken (still with the local clean-up and your dictionary).")
        }
        Switch(d.polish, { v -> dictation { it.copy(polish = v) } })
    }
    val providers = ProviderCatalog.all
    val polishProvider = providers.firstOrNull { it.id == app.defaultProviderId }
    Dropdown("Polish with", polishProvider?.displayName.orEmpty(), providers.map { it.displayName to it.id }) { id ->
        store.updateApp { it.copy(defaultProviderId = id) }
    }
    polishProvider?.let { ApiKeyRow(it, store, keys, testProvider) }
    var model by remember(app.defaultProviderId, app.defaultModels) { mutableStateOf(app.modelFor(app.defaultProviderId).orEmpty()) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(model, { model = it }, Modifier.weight(1f), singleLine = true, label = { Text("Model") }, placeholder = { Text(SuggestedModels[app.defaultProviderId].orEmpty()) })
        Button(onClick = {
            val value = model.trim().ifBlank { SuggestedModels[app.defaultProviderId].orEmpty() }
            store.updateApp { it.copy(defaultModels = it.defaultModels + (app.defaultProviderId to value)) }
        }) { Text("Save model") }
    }
    Hint("A fast, cheap model feels best (for example Claude Haiku, GPT-4o mini or a Groq Llama).")
}

@Composable
private fun ModesTab(store: ConfigStore, hotkeyStatus: String?, recordChord: ((ChordRecorder.Result) -> Unit) -> Unit) {
    val t = LocalOverlay.current
    val cfg by store.config.collectAsState()
    val mac = Platform.isMac
    var recordingId by remember { mutableStateOf<String?>(null) }
    var note by remember { mutableStateOf<Pair<String, String>?>(null) } // mode id to message
    Title("Hotkeys")
    Hint(
        "Hold the keys of a mode and speak; let go and the polished text is typed automatically. A quick tap keeps listening hands-free until you press them again; " +
            "a quick double tap opens the dialog (the same one you get by hovering the pill) so you can change the tone, ask the AI, or switch to editing. " +
            "Adding a key while holding switches to the mode with the bigger set of keys. Your modes: " +
            cfg.modes.filter { it.enabled }.joinToString("; ") { "${it.name} = ${it.chordLabel(mac)}" } + ".",
    )
    fun change(id: String, f: (HotkeyMode) -> HotkeyMode) = store.update { c -> c.copy(modes = c.modes.map { if (it.id == id) f(it) else it }) }

    val duplicates = cfg.modes.filter { it.enabled }.groupBy { it.chord }.filter { it.value.size > 1 }.values.flatten().map { it.id }.toSet()
    cfg.modes.forEach { mode ->
        Surface(tonalElevation = 2.dp, shape = MaterialTheme.shapes.medium) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(mode.name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    Text(mode.chordLabel(mac), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
                    Switch(mode.enabled, { v -> change(mode.id) { it.copy(enabled = v) } }, Modifier.padding(start = 12.dp))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Hint("Keys  ")
                    Key.modifiers.forEach { key ->
                        Checkbox(key in mode.chord, { on -> change(mode.id) { it.copy(chord = if (on) it.chord + key else it.chord - key) } })
                        Text(key.label(mac), Modifier.padding(end = 10.dp))
                    }
                }
                val recording = recordingId == mode.id
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(enabled = hotkeyStatus == null, onClick = {
                        if (recording) {
                            recordingId = null; recordChord { }; return@OutlinedButton
                        }
                        recordingId = mode.id; note = null
                        recordChord { result ->
                            recordingId = null
                            when (result) {
                                is ChordRecorder.Result.Done -> {
                                    val clash = store.config.value.modes.firstOrNull { it.enabled && it.id != mode.id && it.chord == result.chord }
                                    if (clash != null) {
                                        note = mode.id to "${clash.name} already uses ${clash.chordLabel(mac)}. Pick different keys."
                                    } else {
                                        change(mode.id) { it.copy(chord = result.chord) }
                                        note = chordWarning(result.chord, Platform.isWindows)?.let { mode.id to it }
                                    }
                                }
                                ChordRecorder.Result.TooFewKeys -> note = mode.id to "Hold at least two keys together, then let go."
                                ChordRecorder.Result.Cancelled -> Unit
                            }
                        }
                    }) { Text(if (recording) "Hold the new keys, then let go (Esc cancels)" else "Change keys…") }
                    if (hotkeyStatus != null) Hint("Hotkeys aren't active, so tick the keys here instead.")
                }
                note?.takeIf { it.first == mode.id }?.let { Text(it.second, color = t.error, style = MaterialTheme.typography.bodySmall) }
                if (mode.id in duplicates) Text("Another mode uses the same keys.", color = t.error, style = MaterialTheme.typography.bodySmall)
                if (mode.kind == ModeKind.Dictate) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(Modifier.weight(1f)) {
                            Dropdown(
                                "Tone", mode.style?.label ?: "Auto (follows the app)",
                                listOf<Pair<String, DictationStyle?>>("Auto (follows the app)" to null) + DictationStyle.entries.map { it.label to it },
                            ) { s -> change(mode.id) { it.copy(style = s) } }
                        }
                        Box(Modifier.weight(1f)) {
                            Dropdown(
                                "Format", VoiceTemplates.find(mode.template).let { "${it.icon} ${it.name}" },
                                VoiceTemplates.all.map { "${it.icon} ${it.name}" to it.id },
                            ) { id -> change(mode.id) { it.copy(template = id) } }
                        }
                    }
                } else {
                    Hint("Select text in any app, hold these keys, say what to change (“make it shorter”, “fix the grammar”), and let go: the selection is replaced.")
                }
            }
        }
    }
    OutlinedButton(onClick = { store.update { it.copy(modes = DefaultModes.forThisComputer()) } }) { Text("Reset to defaults") }
}

@Composable
private fun DictionaryTab(store: ConfigStore) {
    val cfg by store.config.collectAsState()
    val d = cfg.app.dictation
    fun dictation(change: (DictationSettings) -> DictationSettings) = store.updateApp { it.copy(dictation = change(it.dictation)) }

    PageTitle("Dictionary & snippets", "Words to spell your way, and phrases that expand into longer text.")
    Title("Personal dictionary")
    Hint("Names and terms to spell correctly. Add a “heard as” spelling to fix a recurring mis-hearing. Words you correct after text is typed are added here automatically.")
    if (d.dictionary.isEmpty()) Hint("Nothing here yet.")
    d.dictionary.forEachIndexed { index, line ->
        val entry = PersonalDictionary.parse(listOf(line)).firstOrNull()
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(entry?.written ?: line, fontWeight = FontWeight.SemiBold)
                if (entry != null && entry.heard.isNotEmpty()) Hint("heard as: ${entry.heard.joinToString(", ")}")
            }
            IconButton(onClick = { dictation { it.copy(dictionary = it.dictionary.filterIndexed { i, _ -> i != index }) } }) {
                Icon(Icons.Default.Close, "Remove from dictionary")
            }
        }
    }
    var heard by remember { mutableStateOf("") }
    var written by remember { mutableStateOf("") }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(heard, { heard = it }, Modifier.weight(1f), singleLine = true, label = { Text("Heard as (optional)") }, placeholder = { Text("cloud") })
        OutlinedTextField(written, { written = it }, Modifier.weight(1f), singleLine = true, label = { Text("Should be") }, placeholder = { Text("Claude") })
        Button(enabled = written.isNotBlank(), onClick = {
            val line = if (heard.isBlank()) written.trim() else "${heard.trim()} => ${written.trim()}"
            dictation { it.copy(dictionary = (it.dictionary + line).distinct()) }
            heard = ""; written = ""
        }) { Text("Add") }
    }

    HorizontalDivider()
    Title("Snippets")
    Hint("Say the phrase and the full text is typed. The text is expanded on this computer and never sent to the AI.")
    d.snippets.forEach { sn ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("“${sn.trigger}”")
                Hint(sn.text.replace('\n', ' ').take(120))
            }
            IconButton(onClick = { dictation { it.copy(snippets = it.snippets - sn) } }) { Icon(Icons.Default.Close, "Remove snippet") }
        }
    }
    var trigger by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    OutlinedTextField(trigger, { trigger = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("When I say…") })
    OutlinedTextField(body, { body = it }, Modifier.fillMaxWidth(), minLines = 2, label = { Text("Type this") })
    Button(enabled = trigger.isNotBlank() && body.isNotBlank(), onClick = {
        dictation { it.copy(snippets = it.snippets + Snippet(trigger.trim(), body)) }
        trigger = ""; body = ""
    }) { Text("Add snippet") }
}
