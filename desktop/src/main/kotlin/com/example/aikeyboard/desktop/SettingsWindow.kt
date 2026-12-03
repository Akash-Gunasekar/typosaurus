package com.example.aikeyboard.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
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
import com.example.aikeyboard.core.provider.ProviderCatalog
import kotlinx.coroutines.launch

private val SttLanguages = listOf(
    "auto", "en", "ta", "hi", "te", "ml", "kn", "mr", "bn", "gu", "pa", "ur", "es", "fr", "de", "it", "pt",
    "nl", "ru", "ja", "ko", "zh", "ar", "tr", "id", "th", "vi", "pl", "sv",
)

private fun languageLabel(code: String) = if (code == "auto") "Auto-detect" else "${LanguageNames.resolve(code)} ($code)"

/** A sensible starting model for the text-polish step of each provider. */
private val SuggestedModels = mapOf(
    "openai" to "gpt-4o-mini", "anthropic" to "claude-haiku-5-5", "groq" to "llama-3.3-70b-versatile",
    "openrouter" to "openai/gpt-4o-mini",
)

@Composable
fun SettingsWindow(
    store: ConfigStore,
    keys: KeyStore,
    hotkeyStatus: String?,
    theme: OverlayTheme,
    onClose: () -> Unit,
) {
    Window(onCloseRequest = onClose, title = "Typosaurus Voice — Settings", state = rememberWindowState(size = DpSize(760.dp, 760.dp))) {
      CompositionLocalProvider(LocalOverlay provides theme) {
        MaterialTheme(colorScheme = theme.colorScheme, typography = AppTypography) {
            Surface(Modifier.fillMaxSize()) {
                var tab by remember { mutableStateOf(0) }
                Column(Modifier.fillMaxSize()) {
                    TabRow(tab) {
                        listOf("General", "Hotkeys & modes", "Dictionary & snippets").forEachIndexed { i, t ->
                            Tab(tab == i, { tab = i }, text = { Text(t) })
                        }
                    }
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        when (tab) {
                            0 -> GeneralTab(store, keys, hotkeyStatus)
                            1 -> ModesTab(store)
                            else -> DictionaryTab(store)
                        }
                    }
                }
            }
        }
      }
    }
}

@Composable
private fun Title(text: String) = Text(text, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = LocalOverlay.current.muted)
}

@Composable
private fun <T> Dropdown(label: String, current: String, options: List<Pair<String, T>>, onPick: (T) -> Unit) {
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

/** Key entry for one provider; the key goes to the Keychain (or a private file), never to the settings file. */
@Composable
private fun KeyField(providerId: String, keys: KeyStore) {
    val scope = rememberCoroutineScope()
    var saved by remember(providerId) { mutableStateOf<Boolean?>(null) }
    var input by remember(providerId) { mutableStateOf("") }
    LaunchedEffect(providerId) { saved = !keys.get(providerId).isNullOrBlank() }
    val name = ProviderCatalog.find(providerId)?.displayName ?: providerId
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Hint(if (saved == true) "✓ $name key is saved" else "No $name key yet")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                input, { input = it }, Modifier.weight(1f), singleLine = true, label = { Text("$name API key") },
                visualTransformation = PasswordVisualTransformation(),
            )
            Button(enabled = input.isNotBlank(), onClick = {
                scope.launch { keys.set(providerId, input); input = ""; saved = true }
            }) { Text("Save") }
            if (saved == true) OutlinedButton(onClick = { scope.launch { keys.delete(providerId); saved = false } }) { Text("Remove") }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GeneralTab(store: ConfigStore, keys: KeyStore, hotkeyStatus: String?) {
    val cfg by store.config.collectAsState()
    val app = cfg.app
    val d = app.dictation
    fun dictation(change: (DictationSettings) -> DictationSettings) = store.updateApp { it.copy(dictation = change(it.dictation)) }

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

    HorizontalDivider()
    Title("Privacy")
    Row(verticalAlignment = Alignment.Top) {
        Checkbox(app.consentGiven, { v -> store.updateApp { it.copy(consentGiven = v) } })
        Text(
            "I understand: when I use voice typing, a short audio clip of my speech goes straight from this computer to the " +
                "transcription provider I choose below, and the text goes to the AI provider I choose, over HTTPS. There is no " +
                "Typosaurus server, nothing is stored, and audio is dropped from memory once transcribed.",
            style = MaterialTheme.typography.bodyMedium,
        )
    }

    HorizontalDivider()
    Title("Hotkeys and permissions")
    Hint(
        if (hotkeyStatus == null) "Hotkeys are active. Hold ⌃⌥ and speak; release and the polished text is typed. Tap it quickly for hands-free, double-tap to open the dialog (tone, format, ask, edit). Esc cancels."
        else "Hotkeys are not active: $hotkeyStatus",
    )
    if (Platform.isMac) {
        Hint("macOS needs three permissions for the app that launches this one (Terminal, your IDE, or Typosaurus Voice): Input Monitoring (to see the hotkey), Accessibility (to type), and Microphone.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = MacPermissions::openInputMonitoring) { Text("Input Monitoring") }
            OutlinedButton(onClick = MacPermissions::openAccessibility) { Text("Accessibility") }
            OutlinedButton(onClick = MacPermissions::openMicrophone) { Text("Microphone") }
        }
        Hint("Restart the app after allowing Input Monitoring.")
    }

    HorizontalDivider()
    Title("Speech recognition")
    val stt = ProviderCatalog.find(d.sttProviderId)?.takeIf { it.canTranscribe } ?: ProviderCatalog.all.first { it.canTranscribe }
    Dropdown("Transcription provider", stt.displayName, ProviderCatalog.all.filter { it.canTranscribe }.map { it.displayName to it.id }) { id ->
        dictation { it.copy(sttProviderId = id, sttModel = "") }
    }
    KeyField(stt.id, keys)
    Hint("Model (Groq whisper-large-v3-turbo is fast; whisper-large-v3 and gpt-4o-transcribe are the most accurate)")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val current = d.sttModel.ifBlank { stt.transcriptionModels.first() }
        stt.transcriptionModels.forEach { m ->
            FilterChip(selected = current == m, onClick = { dictation { it.copy(sttModel = if (m == stt.transcriptionModels.first()) "" else m) } }, label = { Text(m) })
        }
    }
    Dropdown("Language you speak", languageLabel(d.language), SttLanguages.map { languageLabel(it) to it }) { l -> dictation { it.copy(language = l) } }

    HorizontalDivider()
    Title("AI polish")
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Polish what I say")
            Hint("Removes “um”s, keeps your corrections' final wording, fixes punctuation, and applies the tone. Off types the words as spoken.")
        }
        Switch(d.polish, { v -> dictation { it.copy(polish = v) } })
    }
    val providers = ProviderCatalog.all
    Dropdown("Polish with", providers.firstOrNull { it.id == app.defaultProviderId }?.displayName.orEmpty(), providers.map { it.displayName to it.id }) { id ->
        store.updateApp { it.copy(defaultProviderId = id) }
    }
    KeyField(app.defaultProviderId, keys)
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
private fun ModesTab(store: ConfigStore) {
    val t = LocalOverlay.current
    val cfg by store.config.collectAsState()
    Title("Hotkeys")
    Hint("Hold the keys of a mode and speak; let go and the polished text is typed automatically. A quick tap keeps listening hands-free until you press them again; a quick double tap opens the dialog (the same one you get by hovering the pill) so you can change the tone, ask the AI, or switch to editing. Add a key while holding to switch to a bigger mode (hold ⌃⌥, then add ⇧ for Formal). While listening, hover the pill to change the tone or format for just that dictation.")
    fun change(id: String, f: (HotkeyMode) -> HotkeyMode) = store.update { c -> c.copy(modes = c.modes.map { if (it.id == id) f(it) else it }) }

    val duplicates = cfg.modes.filter { it.enabled }.groupBy { it.chord }.filter { it.value.size > 1 }.values.flatten().map { it.id }.toSet()
    cfg.modes.forEach { mode ->
        Surface(tonalElevation = 2.dp, shape = MaterialTheme.shapes.medium) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(mode.name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    Text(mode.chordLabel, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
                    Switch(mode.enabled, { v -> change(mode.id) { it.copy(enabled = v) } }, Modifier.padding(start = 12.dp))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Hint("Keys  ")
                    Key.modifiers.forEach { key ->
                        Checkbox(key in mode.chord, { on -> change(mode.id) { it.copy(chord = if (on) it.chord + key else it.chord - key) } })
                        Text(key.symbol, Modifier.padding(end = 10.dp))
                    }
                }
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
    OutlinedButton(onClick = { store.update { it.copy(modes = DefaultModes.all) } }) { Text("Reset to defaults") }
}

@Composable
private fun DictionaryTab(store: ConfigStore) {
    val cfg by store.config.collectAsState()
    val d = cfg.app.dictation
    fun dictation(change: (DictationSettings) -> DictationSettings) = store.updateApp { it.copy(dictation = change(it.dictation)) }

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
