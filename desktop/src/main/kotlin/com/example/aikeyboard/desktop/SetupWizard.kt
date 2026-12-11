package com.example.aikeyboard.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.rememberWindowState

private enum class Step(val label: String) { Welcome("Welcome"), Privacy("Privacy"), Speech("Speech"), Polish("AI polish"), Done("Ready") }

/**
 * First run, and "Run setup again": welcome, the privacy notice, the speech model (each choice confirmed before
 * anything is downloaded, used or sent), the optional AI polish, and how to start. Closing it early keeps what was
 * chosen; Windows speech covers dictation until a model is ready.
 */
@Composable
fun SetupWizard(
    store: ConfigStore,
    keys: KeyStore,
    theme: OverlayTheme,
    speech: SpeechServices,
    testProvider: suspend (String) -> String,
    onFinish: () -> Unit,
) {
    fun finish() {
        store.update { it.copy(setupDone = true) }
        onFinish()
    }
    Window(onCloseRequest = ::finish, title = "Set up Typosaurus Voice", state = rememberWindowState(size = DpSize(860.dp, 760.dp))) {
        CompositionLocalProvider(LocalOverlay provides theme) {
            MaterialTheme(colorScheme = theme.colorScheme, typography = AppTypography) {
                Surface(Modifier.fillMaxSize(), color = theme.background) {
                    var step by remember { mutableStateOf(Step.Welcome) }
                    val cfg by store.config.collectAsState()
                    val installing by speech.installer.progress.collectAsState()
                    Column(Modifier.fillMaxSize()) {
                        Steps(step)
                        Column(
                            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 40.dp, vertical = 24.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            when (step) {
                                Step.Welcome -> Welcome()
                                Step.Privacy -> Privacy(store)
                                Step.Speech -> SpeechStep(store, keys, speech, testProvider)
                                Step.Polish -> { PolishIntro(); PolishSection(store, keys, testProvider, compact = true) }
                                Step.Done -> DoneStep(store, speech)
                            }
                        }
                        HorizontalDivider()
                        Row(Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (step != Step.Welcome) TextButton(onClick = { step = Step.entries[step.ordinal - 1] }) { Text("Back") }
                            Box(Modifier.weight(1f))
                            when (step) {
                                Step.Done -> Button(onClick = ::finish) { Text("Start using Typosaurus") }
                                Step.Privacy -> Button(enabled = cfg.app.consentGiven, onClick = { step = Step.Speech }) { Text("Continue") }
                                Step.Speech -> Button(enabled = cfg.speechModel != null || speech.router.hasBuiltIn || installing.values.any { !it.failed }, onClick = { step = Step.Polish }) { Text("Continue") }
                                Step.Polish -> Button(onClick = { step = Step.Done }) { Text("Continue") }
                                Step.Welcome -> Button(onClick = { step = Step.Privacy }) { Text("Get started") }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Steps(current: Step) {
    val t = LocalOverlay.current
    Row(Modifier.fillMaxWidth().background(t.well).padding(horizontal = 28.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Step.entries.forEachIndexed { i, s ->
            val done = s.ordinal <= current.ordinal
            Box(Modifier.size(24.dp).clip(RoundedCornerShape(50)).background(if (done) t.accent else t.border), contentAlignment = Alignment.Center) {
                Text("${i + 1}", color = if (done) t.onAccent else t.muted, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            }
            Text(s.label, Modifier.padding(start = 8.dp, end = 8.dp), fontWeight = if (s == current) FontWeight.SemiBold else FontWeight.Normal, color = if (done) t.text else t.muted)
            if (i < Step.entries.lastIndex) Box(Modifier.weight(1f).height(2.dp).background(if (s.ordinal < current.ordinal) t.accent else t.border))
        }
    }
}

@Composable
private fun Welcome() {
    val t = LocalOverlay.current
    Box(Modifier.size(64.dp).clip(RoundedCornerShape(18.dp)).background(t.accent), contentAlignment = Alignment.Center) {
        Icon(Icons.Default.GraphicEq, null, tint = t.onAccent, modifier = Modifier.size(36.dp))
    }
    Text("Welcome to Typosaurus Voice", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
    Text(
        "Hold a hotkey, speak, and let go: Typosaurus writes down what you said, tidies it up, and types it into whatever app you're in.",
        style = MaterialTheme.typography.bodyLarge,
    )
    listOf(
        "1.  Choose how your voice becomes text: Windows' built-in recogniser, a free model that runs on this computer, or a cloud service.",
        "2.  Optionally choose an AI that polishes the text — it works with whichever speech model you pick.",
        "3.  Start dictating in any app.",
    ).forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
    Hint("Nothing is downloaded or sent anywhere until you confirm it.")
}

@Composable
private fun Privacy(store: ConfigStore) {
    val cfg by store.config.collectAsState()
    Text("Your voice, your choice", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
    Text(
        "Windows speech and the downloadable models run entirely on this computer. Cloud services and AI polish send data only to the " +
            "company you pick, with your own key. There is no Typosaurus account, server or sign-in.",
        style = MaterialTheme.typography.bodyMedium,
    )
    Row(verticalAlignment = Alignment.Top) {
        Checkbox(cfg.app.consentGiven, { v -> store.updateApp { it.copy(consentGiven = v) } })
        Text(PrivacyText, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 12.dp))
    }
}

@Composable
private fun SpeechStep(store: ConfigStore, keys: KeyStore, speech: SpeechServices, testProvider: suspend (String) -> String) {
    val cfg by store.config.collectAsState()
    val installed by speech.installer.installed.collectAsState()
    val current by produceState<SpeechModel?>(null, cfg.speechModel, installed) { value = speech.router.current() }
    Text("How should Typosaurus hear you?", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
    Text(
        "Pick one. You'll be asked to confirm before anything is downloaded. Downloads continue in the background, so you can carry on with setup.",
        style = MaterialTheme.typography.bodyMedium,
    )
    val featured = if (Platform.isWindows) listOf("builtin", "parakeet-v3", "whisper-turbo", "whistle", "moonshine-tiny", "windows", "groq-turbo", "openai-4o", "fish")
    else listOf("groq-turbo", "openai-4o", "fish", "custom")
    val offered = SpeechCatalog.available(speech.router.hasBuiltIn)
    featured.mapNotNull { SpeechCatalog.find(it) }.filter { it in offered }.forEach { ModelCard(it, store, keys, speech, current, testProvider) }
    Hint("More models (Whisper small and base, Moonshine base, your own server) are in Typosaurus › Speech to text.")
}

@Composable
private fun PolishIntro() {
    Text("Polish the text with AI?", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
    Hint("Polish works on the text from any speech model — Windows, local or cloud. You can skip this and add a key later.")
}

@Composable
private fun DoneStep(store: ConfigStore, speech: SpeechServices) {
    val cfg by store.config.collectAsState()
    val progress by speech.installer.progress.collectAsState()
    val dictate = cfg.modes.firstOrNull { it.id == "dictate" && it.enabled }
    val mac = Platform.isMac
    Text("You're ready", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
    Text("Click into any text box, hold ${dictate?.chordLabel(mac) ?: "your hotkey"}, speak, and let go.", style = MaterialTheme.typography.bodyLarge)
    progress.entries.firstOrNull { !it.value.failed }?.let { (id, p) ->
        Hint("${SpeechCatalog.find(id)?.name} is still downloading (${(p.fraction * 100).toInt()}%). Windows speech is used until it's done.")
    }
    var sample by remember { mutableStateOf("") }
    OutlinedTextField(sample, { sample = it }, Modifier.fillMaxWidth().heightIn(min = 120.dp), placeholder = { Text("Try it here.") })
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        cfg.modes.filter { it.enabled }.forEach { mode ->
            Column(Modifier.width(150.dp)) {
                Text(mode.chordLabel(mac), color = LocalOverlay.current.accent, fontWeight = FontWeight.Bold)
                Hint(mode.name)
            }
        }
    }
    Hint("Typosaurus lives in the system tray (near the clock). Open it from there to change anything.")
}
