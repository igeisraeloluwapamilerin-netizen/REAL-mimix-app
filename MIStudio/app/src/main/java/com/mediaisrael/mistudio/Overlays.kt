package com.mediaisrael.mistudio

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val OvCard = Color(0xFF151F33)
private val OvCardOn = Color(0xFF1F3258)
private val OvBtn = Color(0xFF243350)
private val OvMuted = Color(0xFF8B97A8)
private val OvRed = Color(0xFFE11D48)
private val OvGreen = Color(0xFF10B981)
private val OvBlue = Color(0xFF3B82F6)

/** One overlay in the list. Items are passed top layer first. */
class OvItem(val name: String, val type: String, val text: String, val on: Boolean)

/**
 * Overlay manager. Every control calls the real studio function it is wired to:
 * show/hide fades the overlay on the live output without touching the stream.
 */
@Composable
fun OverlayPanel(
    items: List<OvItem>, selected: String,
    onSelect: (String) -> Unit, onToggle: (String) -> Unit, onOnly: (String) -> Unit, onHideAll: () -> Unit,
    onEdit: (String) -> Unit, onMove: (String, Int) -> Unit, onNudge: (String, Float, Float) -> Unit, onReset: (String) -> Unit,
    onRemove: (String) -> Unit, onAdd: () -> Unit
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BBtn("+ ADD OVERLAY", OvBlue, Modifier.weight(1f)) { onAdd() }
            BBtn("HIDE ALL", OvBtn, Modifier.weight(1f)) { onHideAll() }
        }
        if (items.isEmpty()) Text("No overlays yet", color = OvMuted, fontSize = 12.sp)
        items.forEachIndexed { pos, it ->
            val sel = it.name == selected
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (sel) OvCardOn else OvCard)
                .clickable { onSelect(it.name) }.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("${items.size - pos}", color = OvMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Column(Modifier.weight(1f)) {
                    Text(it.name, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val sub = if (it.text.isNotEmpty()) it.text else it.type
                    Text(sub, color = OvMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Box(Modifier.clip(RoundedCornerShape(8.dp)).background(if (it.on) OvRed else OvBtn).clickable { onToggle(it.name) }.padding(horizontal = 12.dp, vertical = 7.dp)) {
                    Text(if (it.on) "ON AIR" else "OFF", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        val cur = items.firstOrNull { it.name == selected }
        if (cur != null) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(OvCard).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(cur.name.uppercase(), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BBtn(if (cur.on) "HIDE FROM OUTPUT" else "SHOW ON OUTPUT", if (cur.on) OvRed else OvGreen, Modifier.weight(1f)) { onToggle(cur.name) }
                    BBtn("SWITCH TO THIS", OvBtn, Modifier.weight(1f)) { onOnly(cur.name) }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BBtn(if (cur.type == "Titles") "EDIT CONTENT" else "ADJUST", OvBtn, Modifier.weight(1f)) { onEdit(cur.name) }
                    BBtn("\u25B2 LAYER", OvBtn, Modifier.weight(1f)) { onMove(cur.name, 1) }
                    BBtn("\u25BC LAYER", OvBtn, Modifier.weight(1f)) { onMove(cur.name, -1) }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BBtn("\u25C0", OvBtn, Modifier.weight(1f)) { onNudge(cur.name, -0.05f, 0f) }
                    BBtn("\u25B2", OvBtn, Modifier.weight(1f)) { onNudge(cur.name, 0f, -0.05f) }
                    BBtn("\u25BC", OvBtn, Modifier.weight(1f)) { onNudge(cur.name, 0f, 0.05f) }
                    BBtn("\u25B6", OvBtn, Modifier.weight(1f)) { onNudge(cur.name, 0.05f, 0f) }
                    BBtn("RESET", OvBtn, Modifier.weight(1.3f)) { onReset(cur.name) }
                }
                BBtn("REMOVE OVERLAY", OvRed, Modifier.fillMaxWidth()) { onRemove(cur.name) }
            }
        }
    }
}
