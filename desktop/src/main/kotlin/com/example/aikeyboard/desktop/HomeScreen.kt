package com.example.aikeyboard.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.aikeyboard.core.provider.ProviderCatalog

/** The first page: is it ready, what it uses to hear and to polish, how to use it, and a box to try it in. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(store: ConfigStore, keys: KeyStore, hotkeyStatus: String?, speech: SpeechServices, onOpen: (Page) -> Unit, onRunSetup: () -> Unit) {
    val t = LocalOverlay.current
    val cfg by store.config.collectAsState()
    val mac = Platform.isMac
    val dictate = cfg.modes.firstOrNull { it.id == "dictate" && it.enabled }
    val progress by speech.installer.progress.collectAsState()
    val installed by speech.installer.installed.collectAsState()
    val current by produceState<SpeechModel?>(null, cfg.speechModel, cfg.app.dictation.sttProviderId, installed) { value = speech.router.current() }
    val polishProvider = ProviderCatalog.find(cfg.app.defaultProviderId)
    val polishKey by produceState<Boolean?>(null, cfg.app.defaultProviderId) { value = !keys.get(cfg.app.defaultProviderId).isNullOrBlank() }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Speak. It types.", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text(
            "Typosaurus listens while you hold the hotkey and types polished text wherever your cursor is: email, chat, documents, code.",
            style = MaterialTheme.typography.bodyLarge, color = t.muted,
        )
    }

    // Status
    val ready = hotkeyStatus == null && cfg.app.consentGiven
    Surface(shape = RoundedCornerShape(16.dp), color = t.card, modifier = Modifier.fillMaxWidth().border(1.dp, t.border, RoundedCornerShape(16.dp))) {
        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(14.dp).clip(CircleShape).background(if (ready) Color(0xFF22C55E) else t.error))
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Text(
                    when {
                        !cfg.app.consentGiven -> "Finish setup to start dictating"
                        hotkeyStatus != null -> "Hotkeys aren't working"
                        else -> "Ready — hold ${dictate?.chordLabel(mac) ?: "your hotkey"} and speak"
                    },
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                )
                Hint(
                    when {
                        !cfg.app.consentGiven -> "Setup takes a minute: pick a speech model and, if you like, an AI to polish the text."
                        hotkeyStatus != null -> hotkeyStatus
                        else -> "Let go and the text is typed. Tap once for hands-free, double-tap for the dialog, Esc to cancel."
                    },
                )
            }
            if (!cfg.app.consentGiven) OutlinedButton(onClick = onRunSetup) { Text("Start setup") }
        }
    }

    // What it uses
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        val m = current
        val p = m?.let { progress[it.id] }
        InfoCard(
            Modifier.weight(1f), Icons.Default.Mic, "Speech to text",
            m?.name ?: "…",
            when {
                m == null -> ""
                p != null && !p.failed -> "Downloading… ${(p.fraction * 100).toInt()}% — Windows speech fills in meanwhile"
                m.isLocal && !speech.installer.isInstalled(m) -> "Not downloaded yet — using Windows speech for now"
                m.isLocal -> "On this computer · private · offline"
                m.kind == EngineKind.Windows -> "Built into Windows · offline"
                else -> "Cloud · ${m.maker}"
            },
            progress = p?.takeIf { !it.failed }?.fraction,
        ) { onOpen(Page.Speech) }
        InfoCard(
            Modifier.weight(1f), Icons.Default.AutoAwesome, "AI polish",
            if (!cfg.app.dictation.polish) "Off" else polishProvider?.displayName ?: "—",
            when {
                !cfg.app.dictation.polish -> "Typed as spoken, with the local clean-up"
                polishKey == false -> "Add a ${polishProvider?.displayName} key to turn it on"
                else -> cfg.app.modelFor(cfg.app.defaultProviderId)?.let { "Model: $it" } ?: "Tidies whatever the speech model heard"
            },
        ) { onOpen(Page.Polish) }
    }

    // How to use
    Title("Your hotkeys")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        cfg.modes.filter { it.enabled }.forEach { mode ->
            Surface(shape = RoundedCornerShape(12.dp), color = t.card, modifier = Modifier.border(1.dp, t.border, RoundedCornerShape(12.dp))) {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                    Text(mode.chordLabel(mac), color = t.accent, fontWeight = FontWeight.Bold)
                    Hint(mode.name)
                }
            }
        }
    }

    Title("Try it here")
    var sample by remember { mutableStateOf("") }
    OutlinedTextField(
        sample, { sample = it }, Modifier.fillMaxWidth().heightIn(min = 110.dp),
        placeholder = { Text("Click here, hold ${dictate?.chordLabel(mac) ?: "the hotkey"} and say something like “remind me to call Priya tomorrow at ten”.") },
    )

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = onRunSetup) { Text("Run setup again") }
        TextButton(onClick = { onOpen(Page.Hotkeys) }) { Text("Change hotkeys") }
        TextButton(onClick = { onOpen(Page.Dictionary) }) { Text("Teach it words") }
    }
}

@Composable
private fun InfoCard(modifier: Modifier, icon: ImageVector, label: String, value: String, detail: String, progress: Float? = null, onClick: () -> Unit) {
    val t = LocalOverlay.current
    Surface(onClick = onClick, shape = RoundedCornerShape(16.dp), color = t.card, modifier = modifier.border(1.dp, t.border, RoundedCornerShape(16.dp))) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(32.dp).clip(RoundedCornerShape(9.dp)).background(t.selected), contentAlignment = Alignment.Center) {
                    Icon(icon, null, tint = t.accent, modifier = Modifier.size(18.dp))
                }
                Text(label, Modifier.padding(start = 10.dp).weight(1f), color = t.muted, style = MaterialTheme.typography.labelLarge)
                Text("Change ›", color = t.accent, style = MaterialTheme.typography.labelLarge)
            }
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            progress?.let { LinearProgressIndicator(progress = { it }, modifier = Modifier.fillMaxWidth()) }
            Hint(detail)
        }
    }
}
