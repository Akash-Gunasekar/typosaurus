package com.example.aikeyboard.ime.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.aikeyboard.core.action.Action
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import com.example.aikeyboard.core.dictation.VoiceTemplate
import com.example.aikeyboard.core.dictation.VoiceTemplates
import com.example.aikeyboard.ime.DictationState

/** One clipboard entry; [sensitive] entries (passwords, codes) are shown masked. */
data class ClipItem(val text: String, val sensitive: Boolean = false)

/** Emoji tapped recently in this keyboard session (in memory only). */
private object EmojiRecents {
    val items = mutableStateListOf<String>()
    fun add(e: String) { items.remove(e); items.add(0, e); while (items.size > 32) items.removeAt(items.lastIndex) }
}

@Composable
fun EmojiPanel(height: Dp, onEmoji: (String) -> Unit, onBackspace: () -> Unit, onAbc: () -> Unit) {
    var tab by remember { mutableIntStateOf(if (EmojiRecents.items.isEmpty()) 1 else 0) }
    Column(Modifier.fillMaxWidth().height(height)) {
        LazyRow(Modifier.fillMaxWidth().height(40.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
            itemsIndexed(Emoji.categories) { i, c ->
                Box(
                    Modifier.size(40.dp).clip(RoundedCornerShape(8.dp))
                        .background(if (i == tab) MaterialTheme.colorScheme.primary.copy(alpha = 0.2f) else MaterialTheme.colorScheme.background)
                        .clickable { tab = i },
                    contentAlignment = Alignment.Center,
                ) { Text(c.icon, fontSize = 20.sp) }
            }
        }
        val list = if (tab == 0) EmojiRecents.items.toList() else Emoji.categories[tab].emoji
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (list.isEmpty()) {
                Text("Emoji you use show up here", Modifier.align(Alignment.Center), color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
            } else {
                LazyVerticalGrid(GridCells.Adaptive(44.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(4.dp)) {
                    items(list) { e ->
                        Box(
                            Modifier.aspectRatio(1f).clip(RoundedCornerShape(8.dp)).clickable { EmojiRecents.add(e); onEmoji(e) },
                            contentAlignment = Alignment.Center,
                        ) { Text(e, fontSize = 26.sp, textAlign = TextAlign.Center) }
                    }
                }
            }
        }
        PanelBottomRow(onAbc, onBackspace)
    }
}

@Composable
fun ClipboardPanel(
    height: Dp,
    items: List<ClipItem>,
    aiReply: Action?,
    onPaste: (ClipItem) -> Unit,
    onAiReply: (Action, ClipItem) -> Unit,
    onRemove: (ClipItem) -> Unit,
    onClear: () -> Unit,
    onBackspace: () -> Unit,
    onAbc: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().height(height)) {
        Row(Modifier.fillMaxWidth().height(40.dp).padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.ContentPaste, null, Modifier.size(18.dp))
            Text("  Clipboard", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            if (items.isNotEmpty()) TextButton(onClick = onClear) { Text("Clear all") }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (items.isEmpty()) {
                Text(
                    "Copy text in any app and it shows up here.\nKept in memory only — never saved or uploaded.",
                    Modifier.align(Alignment.Center).padding(16.dp), textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f), fontSize = 13.sp,
                )
            } else {
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(items, key = { it.text }) { item ->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surface)
                                .clickable { onPaste(item) }.padding(start = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                if (item.sensitive) "•••••••• (hidden)" else item.text,
                                Modifier.weight(1f).padding(vertical = 10.dp), maxLines = 2, overflow = TextOverflow.Ellipsis, fontSize = 14.sp,
                            )
                            if (aiReply != null && !item.sensitive) {
                                IconButton(onClick = { onAiReply(aiReply, item) }) { Icon(Icons.AutoMirrored.Filled.Reply, "AI reply to this") }
                            }
                            IconButton(onClick = { onRemove(item) }) { Icon(Icons.Default.Close, "Remove", Modifier.size(18.dp)) }
                        }
                    }
                }
            }
        }
        PanelBottomRow(onAbc, onBackspace)
    }
}

/** "More" panel: every AI shortcut as a tile, plus Settings. */
@Composable
fun AiMenuPanel(height: Dp, actions: List<Action>, enabled: Boolean, onAction: (Action) -> Unit, onOpenSettings: () -> Unit, onAbc: () -> Unit) {
    Column(Modifier.fillMaxWidth().height(height)) {
        LazyVerticalGrid(GridCells.Fixed(4), Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            itemsIndexed(actions, key = { _, a -> a.id }) { i, a ->
                Tile(a.icon, a.name, enabled, Modifier.popIn(i, stepMs = 30, from = 0.6f)) { onAction(a) }
            }
        }
        if (!enabled) Text("AI is off in this field", Modifier.padding(horizontal = 12.dp), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
        PanelBottomRow(onAbc, onBackspace = null, onSettings = onOpenSettings)
    }
}

@Composable
private fun Tile(icon: String, label: String, enabled: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.primary.copy(alpha = if (enabled) 0.14f else 0.05f))
            .clickable(enabled = enabled, onClick = onClick).padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(icon, fontSize = 22.sp)
        Text(label, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 4.dp))
    }
}

/** Height of the voice panel: much shorter than the keys, so it reads as hands-free rather than something to hold. */
val VoicePanelHeight = 124.dp

/**
 * Listening, working and error states in a short strip that takes the place of the keys. Templates are
 * left out here; the bar shown after inserting offers them.
 */
@Composable
fun VoicePanel(
    height: Dp,
    state: DictationState,
    onStop: () -> Unit,
    onStart: () -> Unit,
    onRetry: () -> Unit,
    onCancel: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val faint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
    Column(Modifier.fillMaxWidth().height(height).padding(horizontal = 16.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        when (state) {
            is DictationState.Listening -> {
                val seconds = state.elapsedMs / 1000
                val clock = "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
                if (state.partial.isNotEmpty() && !state.editing) {
                    Text(state.partial, textAlign = TextAlign.Center, fontSize = 15.sp, lineHeight = 20.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                } else {
                    Text(
                        if (state.editing) "✏️ Say how to change the selected text" else "Listening…  $clock",
                        textAlign = TextAlign.Center, fontSize = 15.sp, lineHeight = 20.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        if (state.ai) "Keeps listening through pauses · tap ■ to insert"
                        else "Phone recogniser · tap ■ to insert · add a Groq key for better accuracy",
                        Modifier.clickable(enabled = !state.ai, onClick = onOpenSettings),
                        textAlign = TextAlign.Center, fontSize = 11.sp, lineHeight = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = faint,
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    TextButton(onClick = onCancel, Modifier.width(88.dp)) { Text("Cancel") }
                    val pulse by animateFloatAsState(1f + state.level * 0.25f, label = "mic")
                    Box(
                        Modifier.size(52.dp).scale(pulse).clip(CircleShape).background(MaterialTheme.colorScheme.primary).clickable(onClick = onStop),
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.Default.Stop, "Stop and insert", tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(28.dp)) }
                    // Same width as Cancel so the stop button stays centred.
                    Text("Hands-free", Modifier.width(88.dp), fontSize = 11.sp, textAlign = TextAlign.Center, color = faint, maxLines = 1)
                }
            }
            is DictationState.Working -> {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CircularProgressIndicator(Modifier.size(28.dp))
                    Text(
                        when {
                            state.stage == DictationState.Working.Stage.Transcribing -> "Transcribing…"
                            state.editing -> "Editing the selection…"
                            else -> "Polishing…"
                        },
                        fontSize = 15.sp,
                    )
                    TextButton(onClick = onCancel) { Text("Cancel") }
                }
            }
            is DictationState.Error -> {
                Text(
                    state.message, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.error,
                    fontSize = 14.sp, lineHeight = 18.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(44.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary).clickable(onClick = if (state.canRetry) onRetry else onStart),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            if (state.canRetry) Icons.Default.Refresh else Icons.Default.Mic,
                            if (state.canRetry) "Try again" else "Speak again", tint = MaterialTheme.colorScheme.onPrimary,
                        )
                    }
                    if (state.openSettings) OutlinedButton(onClick = onOpenSettings) { Text("Settings") }
                    TextButton(onClick = onCancel) { Text("Back to keyboard") }
                }
            }
            DictationState.Idle, is DictationState.Done -> Unit
        }
    }
}

/** After dictating: undo, see what was literally said, or re-shape the same words with another template. */
@Composable
fun DictationBar(
    state: DictationState.Done,
    onUndo: () -> Unit,
    onAsSpoken: () -> Unit,
    onReshape: (VoiceTemplate) -> Unit,
    onClose: () -> Unit,
) {
    Row(Modifier.fillMaxWidth().height(48.dp).padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        AssistChip(onClick = onUndo, label = { Text("Undo") }, leadingIcon = { Icon(Icons.AutoMirrored.Filled.Undo, null) })
        LazyRow(Modifier.weight(1f).padding(start = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            state.note?.let { note ->
                item { Text(note, Modifier.widthIn(max = 190.dp), fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.error) }
                item { AssistChip(onClick = { onReshape(state.template) }, label = { Text("Retry AI") }) }
            }
            if (state.edited) item { Text("Selection edited", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)) }
            if (state.enhanced && !state.edited) item { AssistChip(onClick = onAsSpoken, label = { Text("As spoken") }) }
            if (!state.edited) items(VoiceTemplates.all.filter { it.id != state.template.id }) { t ->
                AssistChip(onClick = { onReshape(t) }, label = { Text("${t.icon} ${t.name}") })
            }
        }
        IconButton(onClick = onClose) { Icon(Icons.Default.Close, "Dismiss") }
    }
}

@Composable
private fun PanelBottomRow(onAbc: () -> Unit, onBackspace: (() -> Unit)?, onSettings: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().height(44.dp).padding(horizontal = 4.dp, vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(
            Modifier.width(72.dp).height(40.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surface).clickable(onClick = onAbc),
            contentAlignment = Alignment.Center,
        ) { Text("ABC", fontSize = 14.sp) }
        Spacer(Modifier.weight(1f))
        if (onSettings != null) {
            Row(
                Modifier.height(40.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surface)
                    .clickable(onClick = onSettings).padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) { Icon(Icons.Default.Settings, null, Modifier.size(20.dp)); Text("  Settings", fontSize = 14.sp) }
        }
        if (onBackspace != null) {
            Box(
                Modifier.width(72.dp).height(40.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surface).clickable(onClick = onBackspace),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.AutoMirrored.Filled.Backspace, "Backspace") }
        }
    }
}

private object Emoji {
    class Category(val icon: String, val emoji: List<String>)

    private fun c(icon: String, all: String) = Category(icon, all.split(' ').filter { it.isNotBlank() })

    val categories = listOf(
        Category("🕘", emptyList()), // recents
        c("😀", "😀 😃 😄 😁 😆 😅 🤣 😂 🙂 🙃 😉 😊 😇 🥰 😍 🤩 😘 😗 😚 😙 😋 😛 😜 🤪 😝 🤑 🤗 🤭 🤫 🤔 🤐 🤨 😐 😑 😶 😏 😒 🙄 😬 😮‍💨 🤥 😌 😔 😪 🤤 😴 😷 🤒 🤕 🤢 🤮 🥵 🥶 🥴 😵 🤯 🤠 🥳 😎 🤓 🧐 😕 😟 🙁 😮 😯 😲 😳 🥺 😦 😧 😨 😰 😥 😢 😭 😱 😖 😣 😞 😓 😩 😫 🥱 😤 😡 😠 🤬 😈 👿 💀 💩 🤡 👻 👽 🤖"),
        c("👋", "👋 🤚 🖐 ✋ 🖖 👌 🤌 🤏 ✌️ 🤞 🤟 🤘 🤙 👈 👉 👆 👇 ☝️ 👍 👎 ✊ 👊 🤛 🤜 👏 🙌 👐 🤲 🤝 🙏 ✍️ 💅 🤳 💪 🦾 👀 👁 👄 🧠 🫶 🙋 🙇 🤦 🤷 💁 🙆 🙅 🧑‍💻 👨‍👩‍👧 👶 🧒 👦 👧 🧑 👨 👩 🧓 👴 👵"),
        c("❤️", "❤️ 🧡 💛 💚 💙 💜 🖤 🤍 🤎 💔 ❣️ 💕 💞 💓 💗 💖 💘 💝 💟 ♥️ 💋 💯 💢 💥 💫 💦 💨 🔥 ✨ ⭐ 🌟 ⚡ 🎉 🎊 🎈 🎁 🏆 🥇 👑 💎"),
        c("🐶", "🐶 🐱 🐭 🐹 🐰 🦊 🐻 🐼 🐨 🐯 🦁 🐮 🐷 🐸 🐵 🙈 🙉 🙊 🐔 🐧 🐦 🐤 🦆 🦅 🦉 🐺 🐴 🦄 🐝 🦋 🐌 🐞 🐢 🐍 🐙 🐬 🐳 🐟 🐠 🦈 🐘 🦒 🐄 🐕 🐈 🌸 🌹 🌺 🌻 🌼 🌷 🌱 🌲 🌳 🌴 🌵 🍀 🍁 🍂 🌍 🌙 ☀️ ⛅ 🌧 ⛈ ❄️ 🌈 🌊"),
        c("🍔", "🍏 🍎 🍐 🍊 🍋 🍌 🍉 🍇 🍓 🫐 🍒 🍑 🥭 🍍 🥥 🥝 🍅 🥑 🥦 🥕 🌽 🌶 🥔 🍞 🥐 🧀 🥚 🍳 🥞 🥓 🍗 🍖 🌭 🍔 🍟 🍕 🥪 🌮 🌯 🥗 🍝 🍜 🍲 🍛 🍣 🍱 🥟 🍚 🍙 🍦 🍰 🎂 🍩 🍪 🍫 🍬 ☕ 🍵 🧃 🥤 🍺 🍻 🥂 🍷"),
        c("⚽", "⚽ 🏀 🏈 ⚾ 🎾 🏐 🏉 🎱 🏓 🏸 🏏 🥊 ⛳ 🏹 🎣 🏋️ 🚴 🏊 🧘 🏃 🎯 🎮 🎲 🧩 🎨 🎬 🎤 🎧 🎸 🎹 🥁 🎻 📚 ✏️ 📝 💼 📅 📌 📎"),
        c("🚗", "🚗 🚕 🚙 🚌 🏎 🚓 🚑 🚒 🚚 🚲 🛵 🏍 ✈️ 🚀 🛸 🚁 ⛵ 🚢 🚆 🚇 🚉 🏠 🏡 🏢 🏥 🏦 🏨 🏫 ⛪ 🕌 🛕 🗽 🗼 🏰 🎡 🏖 🏝 ⛰ 🌋 🗺 🧭 ⛽ 🚦"),
        c("💡", "💡 📱 💻 ⌨️ 🖥 🖨 🖱 📷 📸 📹 🎥 📞 ☎️ 📺 📻 ⏰ ⌛ 🔋 🔌 💰 💵 💳 🧾 ✉️ 📧 📦 📮 🗂 📁 📊 📈 📉 🔒 🔑 🔨 🛠 ⚙️ 🧲 💊 🩺 🧸 🛒"),
        c("🔣", "✅ ☑️ ✔️ ❌ ❎ ➕ ➖ ✖️ ➗ ❓ ❗ ‼️ ⁉️ ⚠️ 🚫 ⛔ 🔞 ♻️ 🔁 🔄 ▶️ ⏸ ⏹ ⏺ ⏭ ⏮ 🔼 🔽 ⬆️ ⬇️ ⬅️ ➡️ ↗️ ↘️ 🆗 🆕 🆒 🆓 🔴 🟠 🟡 🟢 🔵 🟣 ⚫ ⚪ 🟥 🟩 🟦 ©️ ®️ ™️ #️⃣ *️⃣ 🔟 💲 ℹ️"),
    )
}
