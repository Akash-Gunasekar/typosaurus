package com.example.aikeyboard.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.aikeyboard.core.theme.ColorPalette
import com.example.aikeyboard.core.theme.PaletteColors
import com.example.aikeyboard.core.theme.Palettes

/** Three-column grid of palettes; each card shows its dark (left) and light (right) version. */
@Composable
fun PaletteGrid(selectedId: String, onPick: (String) -> Unit, modifier: Modifier = Modifier) {
    val selected = Palettes.find(selectedId).id
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Palettes.all.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { p -> PaletteCard(p, p.id == selected, Modifier.weight(1f)) { onPick(p.id) } }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun PaletteCard(p: ColorPalette, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    val ring = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
    Column(modifier.clip(shape).border(if (selected) 2.5.dp else 1.dp, ring, shape).clickable(onClick = onClick)) {
        Row(Modifier.fillMaxWidth().height(62.dp)) {
            Half(p.dark, Modifier.weight(1f))
            Half(p.light, Modifier.weight(1f))
        }
        Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(p.name, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                Text(p.blurb, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f), maxLines = 2, fontSize = 11.sp)
            }
            if (selected) Icon(Icons.Default.Check, "Selected", Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun Half(c: PaletteColors, modifier: Modifier) {
    Box(modifier.height(62.dp).background(Color(c.background)).padding(8.dp)) {
        Text("Aa", color = Color(c.text), fontSize = 13.sp)
        Row(Modifier.align(Alignment.BottomStart), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom) {
            listOf(8, 14, 22, 12, 18, 9, 15).forEach { h ->
                Box(Modifier.width(3.dp).height(h.dp).clip(RoundedCornerShape(2.dp)).background(Color(c.accent)))
            }
        }
        Box(Modifier.align(Alignment.BottomEnd).size(14.dp).clip(CircleShape).background(Color(c.accent)))
    }
}
