package com.example.aikeyboard.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** What the speech pages need: the installer, the router (which model is in use) and Windows speech. */
class SpeechServices(
    val installer: ModelInstaller,
    val router: SpeechRouter,
    val windows: WindowsSpeech?,
    private val scope: CoroutineScope,
) {
    /** Makes [m] the speech model; a cloud model also becomes the transcription provider in the shared settings. */
    fun use(store: ConfigStore, m: SpeechModel) {
        store.update { c ->
            val d = c.app.dictation
            c.copy(
                speechModel = m.id,
                app = if (m.cloudProvider != null && m.cloudProvider != "fish") c.app.copy(dictation = d.copy(sttProviderId = m.cloudProvider, sttModel = m.cloudModel)) else c.app,
            )
        }
        scope.launch { router.warmUp() }
    }

    /** Downloads [m] if needed, then uses it. */
    fun installAndUse(store: ConfigStore, m: SpeechModel) {
        if (!m.isLocal || installer.isInstalled(m)) return use(store, m)
        installer.install(m) { ok -> if (ok) use(store, m) }
    }
}

/**
 * Speech to text: Windows' own recogniser, models that run on this computer (downloaded from Hugging Face on
 * request), and cloud services with the user's key. Whatever is picked, the AI polish works on its text.
 */
@Composable
fun SpeechScreen(store: ConfigStore, keys: KeyStore, speech: SpeechServices, testProvider: suspend (String) -> String) {
    val cfg by store.config.collectAsState()
    val d = cfg.app.dictation
    PageTitle(
        "Speech to text",
        "Pick what turns your voice into text. Models on this computer are private and free; cloud services are the most accurate but need a key.",
    )
    val current by produceState<SpeechModel?>(null, cfg.speechModel, cfg.app.dictation.sttProviderId) { value = speech.router.current() }
    current?.let { m ->
        val installed = speech.installer.isInstalled(m)
        Hint(
            if (m.isLocal && !installed) "Selected: ${m.name}. It isn't downloaded yet, so Windows speech is used until it is."
            else "In use: ${m.name} (${m.maker}).",
        )
    }
    Dropdown("Language you speak", languageLabel(d.language), SttLanguages.map { languageLabel(it) to it }) { l ->
        store.updateApp { it.copy(dictation = it.dictation.copy(language = l)) }
    }
    Hint("English-only models ignore this. Auto-detect works with the multilingual models and the cloud.")

    val models = SpeechCatalog.available(speech.router.hasBuiltIn)
    if (Platform.isWindows) {
        Title("Ready to use")
        models.filter { it.kind == EngineKind.Bundled }.forEach { ModelCard(it, store, keys, speech, current, testProvider) }
        ModelCard(SpeechCatalog.windows, store, keys, speech, current, testProvider)
        Title("On this computer — private, free, works offline")
        Hint("Downloaded once, then nothing leaves your computer. Files are kept in ${speech.installer.root.path}.")
        models.filter { it.isLocal }.forEach { ModelCard(it, store, keys, speech, current, testProvider) }
    }
    Title("Cloud — uses your own API key")
    models.filter { it.kind == EngineKind.Cloud }.forEach { ModelCard(it, store, keys, speech, current, testProvider) }
}

@Composable
internal fun ModelCard(
    m: SpeechModel,
    store: ConfigStore,
    keys: KeyStore,
    speech: SpeechServices,
    current: SpeechModel?,
    testProvider: suspend (String) -> String,
) {
    val t = LocalOverlay.current
    val progressMap by speech.installer.progress.collectAsState()
    val installedIds by speech.installer.installed.collectAsState()
    val progress = progressMap[m.id]
    val installed = !m.isLocal || m.id in installedIds
    val inUse = current?.id == m.id
    var confirm by remember { mutableStateOf(false) }
    Surface(
        shape = RoundedCornerShape(14.dp), color = t.card,
        modifier = Modifier.fillMaxWidth().border(if (inUse) 2.dp else 1.dp, if (inUse) t.accent else t.border, RoundedCornerShape(14.dp)),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(m.name, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleSmall)
                        m.tag?.let { Pill(it) }
                    }
                    Hint("${m.maker} · ${m.languages}")
                }
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Meter("Accuracy", m.accuracy)
                    Meter("Speed", m.speed)
                }
            }
            Text(m.blurb, style = MaterialTheme.typography.bodyMedium)
            if (m.isLocal) {
                val need = speech.installer.downloadMb(m)
                Hint(
                    if (installed) "Downloaded · ${m.modelMb} MB from ${m.source}, ${m.license} licence"
                    else "$need MB to download from ${m.source} (${m.license})" +
                        (m.runtime?.takeIf { need > m.modelMb }?.let { ", including the ${it.name} engine" } ?: ""),
                )
            }
            if (m.kind == EngineKind.Cloud) CloudKey(m, store, keys, testProvider)

            when {
                progress != null && !progress.failed -> {
                    LinearProgressIndicator(progress = { progress.fraction }, modifier = Modifier.fillMaxWidth())
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Hint("${progress.label} ${(progress.fraction * 100).toInt()}%")
                        Box(Modifier.weight(1f))
                        TextButton(onClick = { speech.installer.cancel(m) }) { Text("Cancel") }
                    }
                }
                else -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (inUse && installed) {
                        Icon(Icons.Default.CheckCircle, null, tint = t.accent, modifier = Modifier.size(18.dp))
                        Text("In use", color = t.accent, fontWeight = FontWeight.SemiBold)
                    } else if (installed && m.kind != EngineKind.Windows && m.kind != EngineKind.Cloud) {
                        Button(onClick = { speech.use(store, m) }) { Text("Use this model") }
                    } else {
                        Button(onClick = { confirm = true }) {
                            Text(
                                when {
                                    m.isLocal -> "Download and use"
                                    else -> "Use this"
                                },
                            )
                        }
                    }
                    if (m.isLocal && installed) OutlinedButton(onClick = { speech.installer.remove(m) }) { Text("Remove") }
                    progress?.error?.let { Text(it, color = t.error, style = MaterialTheme.typography.bodySmall) }
                }
            }
        }
    }
    if (confirm) {
        ConfirmModelDialog(m, speech, onDismiss = { confirm = false }) {
            confirm = false
            speech.installAndUse(store, m)
        }
    }
}

@Composable
private fun Pill(text: String) {
    val t = LocalOverlay.current
    Box(Modifier.clip(RoundedCornerShape(50)).background(t.selected).padding(horizontal = 8.dp, vertical = 2.dp)) {
        Text(text, style = MaterialTheme.typography.labelSmall, color = t.accent, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun Meter(label: String, score: Int) {
    val t = LocalOverlay.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = t.muted, modifier = Modifier.padding(end = 6.dp))
        repeat(5) { i ->
            Box(Modifier.padding(start = 2.dp).width(10.dp).height(5.dp).clip(RoundedCornerShape(2.dp)).background(if (i < score) t.accent else t.border))
        }
    }
}

/** The key (and for a custom server, the address) a cloud model needs, right on its card. */
@Composable
private fun CloudKey(m: SpeechModel, store: ConfigStore, keys: KeyStore, testProvider: suspend (String) -> String) {
    val id = m.cloudProvider ?: return
    val provider = com.example.aikeyboard.core.provider.ProviderCatalog.find(id)
    if (provider != null) ApiKeyRow(provider, store, keys, testProvider)
    else SimpleKeyRow(id, SpeechCatalog.extraKeyProviders[id] ?: id, keys)
}

/** A key field for a speech service that isn't one of the AI providers (Fish Audio). */
@Composable
internal fun SimpleKeyRow(id: String, label: String, keys: KeyStore) {
    val scope = rememberCoroutineScope()
    var saved by remember(id) { mutableStateOf<Boolean?>(null) }
    var input by remember(id) { mutableStateOf("") }
    var message by remember(id) { mutableStateOf<String?>(null) }
    LaunchedEffect(id) { saved = !keys.get(id).isNullOrBlank() }
    Surface(tonalElevation = 1.dp, shape = MaterialTheme.shapes.medium) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                Hint(if (saved == true) "✓ key saved" else "no key yet")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    input, { input = it }, Modifier.weight(1f), singleLine = true, label = { Text("Paste your $label API key") },
                    visualTransformation = PasswordVisualTransformation(),
                )
                Button(enabled = input.isNotBlank(), onClick = {
                    scope.launch {
                        message = try {
                            keys.set(id, input); input = ""; saved = true; "Saved."
                        } catch (e: Exception) {
                            e.message ?: "Couldn't save the key."
                        }
                    }
                }) { Text("Save") }
                if (saved == true) OutlinedButton(onClick = { scope.launch { keys.delete(id); saved = false; message = "Removed." } }) { Text("Remove") }
            }
            message?.let { Hint(it) }
        }
    }
}

/**
 * Asks before anything is downloaded or sent: what will be fetched (each file, its size, where it comes from and its
 * licence) for a local model, that Windows' recogniser will be used, or where recordings go for a cloud service.
 */
@Composable
internal fun ConfirmModelDialog(m: SpeechModel, speech: SpeechServices, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    val languages by produceState(emptyList<String>(), m.id) { if (m.kind == EngineKind.Windows) value = speech.windows?.languages().orEmpty() }
    val title: String
    val confirmLabel: String
    val lines = mutableListOf<String>()
    when (m.kind) {
        EngineKind.Windows -> {
            title = "Use Windows speech recognition?"
            confirmLabel = "Use Windows speech"
            lines += "Typosaurus will use the speech recogniser built into Windows. Nothing is downloaded and your voice stays on this computer."
            lines += if (languages.isEmpty()) "Checking the speech languages installed in Windows…" else "Installed speech languages: ${languages.joinToString(", ")}."
            lines += "It is less accurate than the downloadable models, and you can switch any time in Typosaurus › Speech to text."
        }
        EngineKind.Cloud -> {
            title = "Send recordings to ${m.maker}?"
            confirmLabel = "Use ${m.maker}"
            lines += "While you dictate, short clips of your voice go over HTTPS from this computer straight to ${m.maker} (${m.cloudModel}), using your own API key."
            lines += "Typosaurus has no server and keeps nothing. ${m.maker}'s own privacy terms apply to the audio."
        }
        else -> {
            title = if (m.kind == EngineKind.WhisperCpp) "Download the Whisper model?" else "Download ${m.name} from Hugging Face?"
            confirmLabel = "Download and use"
            lines += "Typosaurus will download and set up:"
            m.runtime?.takeIf { speech.installer.exe(it) == null }?.let { r ->
                lines += "•  ${r.name} engine — ${r.files.sumOf { it.sizeMb }} MB from ${r.source}, ${r.license} licence"
            }
            lines += "•  ${m.name} by ${m.maker} — ${m.modelMb} MB from ${m.source}, ${m.license} licence"
            lines += "Saved in ${speech.installer.root.path}. After the download it runs entirely on this computer: your voice never leaves it."
            lines += "You can keep using Typosaurus meanwhile (Windows speech fills in until the download finishes)."
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { lines.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) } } },
        confirmButton = { Button(onClick = onConfirm) { Text(confirmLabel) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
