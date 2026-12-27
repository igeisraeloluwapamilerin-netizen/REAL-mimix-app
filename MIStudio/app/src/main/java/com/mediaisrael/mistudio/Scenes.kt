package com.mediaisrael.mistudio

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject

/** A saved composition: the main input plus the overlays that are on air with it. */
data class SceneDef(val name: String, val input: String, val overlays: List<String>)

object SceneStore {
    fun toJson(list: List<SceneDef>): String {
        val arr = JSONArray()
        list.forEach { s -> arr.put(JSONObject().put("n", s.name).put("i", s.input).put("o", JSONArray(s.overlays))) }
        return arr.toString()
    }
    fun fromJson(t: String?): List<SceneDef> {
        val out = ArrayList<SceneDef>()
        try {
            val arr = JSONArray(t ?: "[]")
            for (k in 0 until arr.length()) {
                val o = arr.getJSONObject(k)
                val ov = o.optJSONArray("o")
                val names = ArrayList<String>()
                if (ov != null) for (j in 0 until ov.length()) names.add(ov.optString(j))
                out.add(SceneDef(o.optString("n"), o.optString("i"), names))
            }
        } catch (e: Exception) { }
        return out
    }
}

private val ScCard = Color(0xFF151F33)
private val ScBtn = Color(0xFF243350)
private val ScMuted = Color(0xFF8B97A8)
private val ScRed = Color(0xFFE11D48)
private val ScGreen = Color(0xFF22C55E)
private val ScPurple = Color(0xFF7C3AED)
private val ScBlue = Color(0xFF3B82F6)

@Composable
fun ScenesPanel(
    scenes: List<SceneDef>, selected: String, liveName: String, message: String, frameOf: (String) -> ImageBitmap?,
    onSelect: (String) -> Unit, onTake: (String, String) -> Unit, onAdd: () -> Unit, onUpdate: (String) -> Unit, onRemove: (String) -> Unit
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            scenes.forEach { s ->
                val live = s.name == liveName
                val sel = s.name == selected
                val border = when { live -> ScRed; sel -> ScGreen; else -> Color.Transparent }
                Column(Modifier.width(132.dp).clip(RoundedCornerShape(12.dp)).background(ScCard).border(BorderStroke(2.dp, border), RoundedCornerShape(12.dp))
                    .clickable { onSelect(s.name) }) {
                    Box(Modifier.fillMaxWidth().height(64.dp).background(Color.Black)) {
                        Thumb({ frameOf(s.input) })
                    }
                    Column(Modifier.padding(8.dp)) {
                        Text(s.name, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(s.input + if (s.overlays.isNotEmpty()) "  +${s.overlays.size}" else "", color = ScMuted, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (live) Box(Modifier.fillMaxWidth().background(ScRed).padding(vertical = 2.dp), contentAlignment = Alignment.Center) {
                        Text("LIVE", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Box(Modifier.width(132.dp).height(112.dp).clip(RoundedCornerShape(12.dp)).border(1.5.dp, ScMuted, RoundedCornerShape(12.dp)).clickable { onAdd() },
                contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("+", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text("ADD SCENE", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        val cur = scenes.firstOrNull { it.name == selected }
        if (cur != null) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BBtn("TAKE  (CUT)", ScPurple, Modifier.weight(1f)) { onTake(cur.name, "CUT") }
                BBtn("TAKE  (FADE)", ScBlue, Modifier.weight(1f)) { onTake(cur.name, "FADE") }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BBtn("SAVE CURRENT STUDIO", ScBtn, Modifier.weight(1f)) { onUpdate(cur.name) }
                BBtn("REMOVE", ScRed, Modifier.weight(1f)) { onRemove(cur.name) }
            }
        }
        if (message.isNotEmpty()) Text(message, color = Color(0xFFFBBF24), fontSize = 11.sp)
    }
}
