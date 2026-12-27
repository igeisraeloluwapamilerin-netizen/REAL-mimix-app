package com.mediaisrael.mistudio

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

private val MxPanel = Color(0xFF0F1828)
private val MxStrip = Color(0xFF151F33)
private val MxStripOn = Color(0xFF1C2B47)
private val MxTrack = Color(0xFF0A111E)
private val MxGreen = Color(0xFF22C55E)
private val MxYellow = Color(0xFFFACC15)
private val MxRed = Color(0xFFEF4444)
private val MxMuted = Color(0xFF8B97A8)
private val MxBlue = Color(0xFF3B82F6)

/** One channel of the mixing console. */
class MixCh(val id: String, val label: String, val level: (() -> Float)?, val vol: Float, val muted: Boolean, val nr: Int?)

private fun dbText(v: Float): String = if (v <= 0.002f) "-\u221E" else String.format(Locale.US, "%.1f dB", 20.0 * Math.log10(v.toDouble()))

/** Vertical level meter. */
@Composable
fun VMeter(level: (() -> Float)?, height: Dp) {
    val peak = remember { floatArrayOf(0f) }
    Canvas(Modifier.width(10.dp).height(height).clip(RoundedCornerShape(3.dp)).background(MxTrack)) {
        val l = (level?.invoke() ?: 0f).coerceIn(0f, 1f)
        peak[0] = maxOf(l, peak[0] - 0.012f)
        val n = 24; val gap = 2f; val seg = (size.height - gap * (n - 1)) / n
        for (i in 0 until n) {
            val lo = i / n.toFloat(); val hi = (i + 1) / n.toFloat()
            val col = when { hi > 0.88f -> MxRed; hi > 0.68f -> MxYellow; else -> MxGreen }
            val lit = hi <= l + 0.001f || (peak[0] > lo && peak[0] <= hi)
            val y = size.height - (i + 1) * seg - i * gap
            drawRect(if (lit) col else Color(0xFF1B2740), Offset(0f, y), Size(size.width, seg))
        }
    }
}

/** Vertical fader: drag or tap anywhere on the track. */
@Composable
fun VFader(value: Float, onChange: (Float) -> Unit, height: Dp, muted: Boolean = false) {
    val cb = rememberUpdatedState(onChange)
    Box(Modifier.width(38.dp).height(height)
        .pointerInput(Unit) { detectTapGestures { o -> cb.value((1f - o.y / size.height).coerceIn(0f, 1f)) } }
        .pointerInput(Unit) {
            detectVerticalDragGestures(
                onDragStart = { o -> cb.value((1f - o.y / size.height).coerceIn(0f, 1f)) },
                onVerticalDrag = { change, _ -> change.consume(); cb.value((1f - change.position.y / size.height).coerceIn(0f, 1f)) })
        }) {
        Canvas(Modifier.fillMaxSize()) {
            val cx = size.width / 2f
            val padV = 12f
            val th = size.height - padV * 2f
            drawRoundRect(MxTrack, Offset(cx - 3f, padV), Size(6f, th), CornerRadius(3f, 3f))
            val y = padV + th * (1f - value.coerceIn(0f, 1f))
            drawRoundRect(if (muted) Color(0xFF5B6678) else MxBlue, Offset(cx - 3f, y), Size(6f, padV + th - y), CornerRadius(3f, 3f))
            for (i in 0..10) {
                val ty = padV + th * i / 10f
                drawRect(Color(0xFF3A4A66), Offset(cx - 14f, ty - 0.5f), Size(if (i % 5 == 0) 9f else 5f, 1f))
            }
            drawRoundRect(Color(0xFFE5EAF3), Offset(cx - 15f, y - 8f), Size(30f, 16f), CornerRadius(5f, 5f))
            drawRect(Color(0xFF334155), Offset(cx - 11f, y - 0.75f), Size(22f, 1.5f))
        }
    }
}

@Composable
private fun MixerStrip(ch: MixCh, selected: Boolean, master: Boolean, onSelect: () -> Unit, onVol: (Float) -> Unit, onMute: () -> Unit) {
    Column(Modifier.width(80.dp).clip(RoundedCornerShape(14.dp)).background(if (selected) MxStripOn else MxStrip)
        .clickable(onClick = onSelect).padding(horizontal = 8.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(ch.label, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 2,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.height(30.dp).fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            VMeter(ch.level, 150.dp)
            VFader(ch.vol, onVol, 150.dp, ch.muted)
        }
        Text(dbText(if (ch.muted) 0f else ch.vol), color = if (ch.muted) MxMuted else Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        Box(Modifier.fillMaxWidth().height(32.dp).clip(RoundedCornerShape(8.dp)).background(if (ch.muted) MxRed else Color(0xFF243350)).clickable(onClick = onMute),
            contentAlignment = Alignment.Center) {
            Text(if (ch.muted) "MUTED" else "MUTE", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        }
        if (!master) Text("SETTINGS", color = if (selected) MxBlue else MxMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
    }
}

/** The mixing console: input channels scroll sideways, the master channel stays on the right. */
@Composable
fun MixerConsole(chs: List<MixCh>, master: MixCh, selected: String, onSelect: (String) -> Unit, onVol: (String, Float) -> Unit, onMute: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MxPanel).padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            chs.forEach { c -> MixerStrip(c, selected == c.id, false, { onSelect(c.id) }, { onVol(c.id, it) }, { onMute(c.id) }) }
            if (chs.isEmpty()) Box(Modifier.height(150.dp).padding(16.dp), contentAlignment = Alignment.Center) { Text("No audio channels", color = MxMuted, fontSize = 12.sp) }
        }
        MixerStrip(master, false, true, {}, { onVol("master", it) }, { onMute("master") })
    }
}

/** Settings of the selected channel: noise reduction, pan and the equaliser. */
@Composable
fun ChannelDetail(ch: MixCh, onNr: (Int) -> Unit, onLocked: () -> Unit) {
    val st = remember(ch.id) { MixerFx.strip(ch.id) }
    val locked = Biz.locked("audio_studio_enabled")
    var pan by remember(ch.id) { mutableStateOf(st.pan) }
    var eqOn by remember(ch.id) { mutableStateOf(st.eqOn) }
    var lo by remember(ch.id) { mutableStateOf(st.low) }
    var mid by remember(ch.id) { mutableStateOf(st.mid) }
    var hi by remember(ch.id) { mutableStateOf(st.high) }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MxPanel).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(ch.label.uppercase(Locale.getDefault()), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        if (ch.nr != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Noise reduction", color = MxMuted, fontSize = 12.sp, modifier = Modifier.padding(end = 4.dp))
                listOf("Off", "On", "Strong").forEachIndexed { i, t -> Chip(t, ch.nr == i) { onNr(i) } }
            }
        }
        if (locked) {
            BBtn("PAN AND EQUALIZER: PRO", Color(0xFFE11D48), Modifier.fillMaxWidth()) { onLocked() }
        } else {
            Adj("Pan  (L to R)", pan, -1f..1f) { pan = it; st.pan = it }
            Chip(if (eqOn) "EQUALIZER ON" else "EQUALIZER OFF", eqOn) { eqOn = !eqOn; st.eqOn = eqOn }
            if (eqOn) {
                Adj("Bass 120 Hz (dB)", lo, -12f..12f) { lo = it; st.low = it }
                Adj("Mid 1 kHz (dB)", mid, -12f..12f) { mid = it; st.mid = it }
                Adj("Treble 6 kHz (dB)", hi, -12f..12f) { hi = it; st.high = it }
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Flat" to floatArrayOf(0f, 0f, 0f), "Voice boost" to floatArrayOf(-3f, 3f, 2f), "Warm" to floatArrayOf(3f, 0f, -2f),
                        "Bright" to floatArrayOf(-1f, 0f, 4f), "Podcast" to floatArrayOf(2f, 2f, 1f), "Music" to floatArrayOf(3f, -1f, 3f)).forEach { (nm, v) ->
                        Chip(nm, false) { lo = v[0]; mid = v[1]; hi = v[2]; st.low = v[0]; st.mid = v[1]; st.high = v[2] }
                    }
                }
            }
        }
    }
}
