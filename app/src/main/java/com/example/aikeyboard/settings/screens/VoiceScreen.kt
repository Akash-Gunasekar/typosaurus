package com.example.aikeyboard.settings.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.navigation.NavController
import com.example.aikeyboard.core.action.LanguageNames
import com.example.aikeyboard.core.dictation.AppCategory
import com.example.aikeyboard.core.dictation.DictationSettings
import com.example.aikeyboard.core.dictation.DictationStyle
import com.example.aikeyboard.core.dictation.Snippet
import com.example.aikeyboard.core.dictation.VoiceTemplates
import com.example.aikeyboard.core.provider.ProviderCatalog
import com.example.aikeyboard.settings.SettingsViewModel

private val SttLanguages = listOf(
    "auto", "en", "ta", "hi", "te", "ml", "kn", "mr", "bn", "gu", "pa", "ur", "es", "fr", "de", "it", "pt",
    "nl", "ru", "ja", "ko", "zh", "ar", "tr", "id", "th", "vi", "pl", "sv",
)

private fun languageLabel(code: String) = if (code == "auto") "Auto-detect" else "${LanguageNames.resolve(code)} ($code)"

private fun engineLabel(e: DictationSettings.Engine) = when (e) {
    DictationSettings.Engine.Auto -> "Auto — AI when a transcription key is set"
    DictationSettings.Engine.Ai -> "AI dictation (Whisper)"
    DictationSettings.Engine.Phone -> "Phone recogniser (free, no key)"
}

/** Settings › Voice: AI dictation, polish styles, templates, personal dictionary and snippets. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VoiceScreen(vm: SettingsViewModel, nav: NavController) {
    val ctx = LocalContext.current
    val cfg by vm.settings.collectAsState()
    val keys by vm.configuredKeys.collectAsState()
    val d = cfg.dictation
    fun update(change: (DictationSettings) -> DictationSettings) = vm.update { it.copy(dictation = change(it.dictation)) }

    fun micGranted() = ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    var micOk by remember { mutableStateOf(micGranted()) }
    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        micOk = granted
        vm.message.value = if (granted) "Microphone allowed" else "Voice typing needs the microphone permission"
    }
    LaunchedEffect(Unit) { micOk = micGranted() }

    val sttProviders = ProviderCatalog.all.filter { it.canTranscribe }
    val stt = ProviderCatalog.find(d.sttProviderId)?.takeIf { it.canTranscribe } ?: sttProviders.first()
    val sttReady = stt.id in keys || !stt.keyRequired

    ScreenScaffold("Voice", nav, vm) {
        Hint("Tap 🎤 on the keyboard and speak. Typosaurus transcribes your voice, removes “um”s, fixes self-corrections and writes it in the style that suits the app. Hold the mic to talk and let go to finish.")
        if (!micOk) OutlinedButton(onClick = { micLauncher.launch(Manifest.permission.RECORD_AUDIO) }) { Text("Allow microphone") }

        // ---- engine and transcription ---------------------------------------------------------------
        SectionTitle("Speech recognition")
        DropdownField("Engine", engineLabel(d.engine), DictationSettings.Engine.entries.map { engineLabel(it) to it }) { e -> update { it.copy(engine = e) } }
        DropdownField("Transcription provider", stt.displayName, sttProviders.map { it.displayName to it.id }) { id -> update { it.copy(sttProviderId = id, sttModel = "") } }
        if (sttReady) {
            Hint("✓ ${stt.displayName} is ready. Your voice is sent there as a short audio clip and deleted as soon as it is transcribed; Typosaurus never stores it.")
        } else {
            Hint("Add your ${stt.displayName} API key to use AI dictation. Until then the phone's own recogniser is used.")
            Button(onClick = { nav.navigate("provider/${stt.id}") }) { Text("Add ${stt.displayName} key") }
        }
        Hint("Model")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val current = d.sttModel.ifBlank { stt.transcriptionModels.first() }
            stt.transcriptionModels.forEach { m ->
                FilterChip(selected = current == m, onClick = { update { it.copy(sttModel = if (m == stt.transcriptionModels.first()) "" else m) } }, label = { Text(m) })
            }
        }
        if (stt.id == "custom") {
            var model by remember(d.sttModel) { mutableStateOf(d.sttModel) }
            OutlinedTextField(model, { model = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Model name (default whisper-1)") })
            Button(onClick = { update { it.copy(sttModel = model.trim()) } }) { Text("Save model") }
        }
        DropdownField("Language you speak", languageLabel(d.language), SttLanguages.map { languageLabel(it) to it }) { l -> update { it.copy(language = l) } }
        Hint("Auto-detect handles mixed languages. Choosing your language is faster and more accurate, and also guides the phone's recogniser.")
        Hint("For the most accurate words use Groq with whisper-large-v3 (chosen above), speak your language setting, and add names you use to the dictionary below.")

        // ---- polish ------------------------------------------------------------------------------------------
        HorizontalDivider()
        SectionTitle("AI polish")
        SwitchRow("Polish what I say", "Removes filler words and false starts, fixes punctuation, and applies the style below. Off types the words as spoken.", d.polish) { v -> update { it.copy(polish = v) } }
        val providers = ProviderCatalog.all
        val defaultName = providers.firstOrNull { it.id == cfg.defaultProviderId }?.displayName ?: cfg.defaultProviderId
        DropdownField(
            "Polish with", providers.firstOrNull { it.id == d.polishProviderId }?.displayName ?: "Default provider ($defaultName)",
            listOf<Pair<String, String?>>("Default provider ($defaultName)" to null) + providers.map { it.displayName to it.id },
        ) { id -> update { it.copy(polishProviderId = id) } }
        Hint("A fast, cheap model feels best here (for example Groq Llama or GPT-4o mini). Set the model under Providers.")
        DropdownField("Default template", VoiceTemplates.find(d.template).let { "${it.icon} ${it.name}" }, VoiceTemplates.all.map { "${it.icon} ${it.name}" to it.id }) { id -> update { it.copy(template = id) } }
        Hint("Templates shape what you say: notes, meeting notes, to-do list, email, message or summary. Pick one while recording, or re-shape the same words afterwards from the bar above the keys.")

        SectionTitle("Style by app")
        Hint("The keyboard checks which kind of app you are typing in and writes accordingly. Only the kind (never the app's name) is sent. “As spoken” makes no AI call.")
        AppCategory.entries.forEach { c ->
            DropdownField(c.label, d.styleFor(c).label, DictationStyle.entries.map { it.label to it }) { st -> update { it.copy(styles = it.styles + (c.name to st)) } }
        }

        // ---- recording ---------------------------------------------------------------------------------------
        HorizontalDivider()
        SectionTitle("Recording")
        SwitchRow("Quiet-voice boost", "Lifts soft or whispered speech so it is recognised.", d.quietBoost) { v -> update { it.copy(quietBoost = v) } }
        Hint("Listening continues through pauses until you tap ■ to insert or Cancel to discard. If you want it to finish by itself, choose how long a silence ends it:")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0 to "Never", 3000 to "3 s", 5000 to "5 s", 10000 to "10 s").forEach { (ms, label) ->
                FilterChip(selected = d.silenceStopMs == ms, onClick = { update { it.copy(silenceStopMs = ms) } }, label = { Text(label) })
            }
        }
        Hint("Longest recording")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(180 to "3 min", 300 to "5 min", 600 to "10 min").forEach { (s, label) ->
                FilterChip(selected = d.maxRecordingSeconds == s, onClick = { update { it.copy(maxRecordingSeconds = s) } }, label = { Text(label) })
            }
        }
        SwitchRow("Voice edits", "With text selected, say what to change (“make it shorter”, “fix the grammar”) instead of typing over it.", d.commandMode) { v -> update { it.copy(commandMode = v) } }
        SwitchRow("Use text before the cursor", "Sends the last few words you typed with your dictation so the AI can continue naturally. Off by default.", d.sendFieldContext) { v -> update { it.copy(sendFieldContext = v) } }

        // ---- dictionary --------------------------------------------------------------------------------------
        HorizontalDivider()
        SectionTitle("Personal dictionary")
        Hint("Names and terms to spell correctly, one per line. To fix a recurring mis-hearing write: type a saurus => Typosaurus")
        var dictionary by remember(d.dictionary) { mutableStateOf(d.dictionary.joinToString("\n")) }
        OutlinedTextField(dictionary, { dictionary = it }, Modifier.fillMaxWidth(), minLines = 4, label = { Text("Words and fixes") })
        Button(onClick = {
            update { it.copy(dictionary = dictionary.lines().map(String::trim).filter(String::isNotEmpty)) }
            vm.message.value = "Dictionary saved"
        }) { Text("Save dictionary") }

        // ---- snippets ----------------------------------------------------------------------------------------
        HorizontalDivider()
        SectionTitle("Snippets")
        Hint("Voice shortcuts: say the phrase and the full text is typed. The text is expanded on your phone and never sent to the AI.")
        d.snippets.forEach { sn ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
                    Text("“${sn.trigger}”")
                    Hint(sn.text.replace('\n', ' ').take(90))
                }
                IconButton(onClick = { update { it.copy(snippets = it.snippets - sn) } }) { Icon(Icons.Default.Close, "Remove snippet") }
            }
        }
        var trigger by remember { mutableStateOf("") }
        var body by remember { mutableStateOf("") }
        OutlinedTextField(trigger, { trigger = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("When I say…") })
        OutlinedTextField(body, { body = it }, Modifier.fillMaxWidth(), minLines = 2, label = { Text("Type this") })
        Button(enabled = trigger.isNotBlank() && body.isNotBlank(), onClick = {
            update { it.copy(snippets = it.snippets + Snippet(trigger.trim(), body)) }
            trigger = ""; body = ""
        }) { Text("Add snippet") }

        // ---- try it ------------------------------------------------------------------------------------------
        HorizontalDivider()
        SectionTitle("Try it")
        Hint("Select Typosaurus as your keyboard, tap the field, then tap 🎤.")
        var sample by remember { mutableStateOf("") }
        OutlinedTextField(sample, { sample = it }, Modifier.fillMaxWidth(), minLines = 3)
    }
}
