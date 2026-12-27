package com.mediaisrael.mistudio

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val S2Blue = Color(0xFF3B82F6)
private val S2Red = Color(0xFFE11D48)
private val S2Surf2 = Color(0xFF182234)
private val S2Muted = Color(0xFF8B97A8)
private val S2Amber = Color(0xFFFBBF24)

/* ================= Recording settings ================= */

data class RecCfg(val res: String = "720p", val fps: Int = 24, val kbps: Int = 0, val audioKbps: Int = 128, val mono: Boolean = false)

object RecSettings {
    var res = "720p"; var fps = 24; var kbps = 0; var audioKbps = 128; var mono = false

    fun load(ctx: Context) {
        val p = ctx.getSharedPreferences("mistudio", Context.MODE_PRIVATE)
        res = p.getString("rec_res", "720p") ?: "720p"; fps = p.getInt("rec_fps", 24); kbps = p.getInt("rec_kbps", 0)
        audioKbps = p.getInt("rec_akbps", 128); mono = p.getBoolean("rec_mono", false)
    }
    fun save(ctx: Context) {
        ctx.getSharedPreferences("mistudio", Context.MODE_PRIVATE).edit().putString("rec_res", res).putInt("rec_fps", fps)
            .putInt("rec_kbps", kbps).putInt("rec_akbps", audioKbps).putBoolean("rec_mono", mono).apply()
    }
    /** Free users always record with the safe basic settings; Pro users get what they chose. */
    fun current(): RecCfg = if (Biz.locked("recording_advanced_enabled")) RecCfg() else RecCfg(res, fps, kbps, audioKbps, mono)
    fun dims(res: String): Pair<Int, Int> = when (res) { "480p" -> 854 to 480; "1080p" -> 1920 to 1080; else -> 1280 to 720 }
    fun videoKbps(c: RecCfg): Int = if (c.kbps > 0) c.kbps else when (c.res) { "480p" -> 1500; "1080p" -> 5000; else -> 2500 }
}

@Composable
private fun LabelText(t: String) { Text(t, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold) }

@Composable
fun RecSettingsSheet(onDismiss: () -> Unit, onLocked: () -> Unit) {
    val ctx = LocalContext.current
    val locked = Biz.locked("recording_advanced_enabled")
    var res by remember { mutableStateOf(RecSettings.res) }
    var fps by remember { mutableStateOf(RecSettings.fps) }
    var kbps by remember { mutableStateOf(RecSettings.kbps) }
    var ak by remember { mutableStateOf(RecSettings.audioKbps) }
    var mono by remember { mutableStateOf(RecSettings.mono) }
    fun commit(block: () -> Unit) { if (locked) onLocked() else { block(); RecSettings.res = res; RecSettings.fps = fps; RecSettings.kbps = kbps; RecSettings.audioKbps = ak; RecSettings.mono = mono; RecSettings.save(ctx) } }
    val shown = if (locked) RecCfg() else RecCfg(res, fps, kbps, ak, mono)
    val vk = RecSettings.videoKbps(shown)
    Sheet(onDismiss, "Recording settings") {
        if (locked) {
            BBtn("UNLOCK WITH PRO", S2Red, Modifier.fillMaxWidth()) { onLocked() }
        }
        LabelText("Resolution")
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { listOf("480p", "720p", "1080p").forEach { r -> Chip(r, shown.res == r) { commit { res = r } } } }
        LabelText("Frame rate")
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { listOf(24, 25, 30).forEach { f -> Chip("$f fps", shown.fps == f) { commit { fps = f } } } }
        LabelText("Video quality (bitrate)")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(0, 1500, 2500, 4000, 6000, 8000).forEach { k -> Chip(if (k == 0) "Auto" else "${k / 1000f} Mbps", shown.kbps == k) { commit { kbps = k } } }
        }
        LabelText("Audio quality")
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { listOf(96, 128, 192, 256).forEach { k -> Chip("$k kbps", shown.audioKbps == k) { commit { ak = k } } } }
        LabelText("Audio channels")
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Chip("Stereo", !shown.mono) { commit { mono = false } }
            Chip("Mono", shown.mono) { commit { mono = true } }
        }
    }
}

/* ================= Picture / colour tools ================= */

private val looks: List<Pair<String, ColorAdj>> = listOf(
    "Natural" to ColorAdj(),
    "Vivid" to ColorAdj(contrast = 1.1f, saturation = 1.35f),
    "Cinematic" to ColorAdj(brightness = -0.04f, contrast = 1.2f, saturation = 0.85f, temperature = 0.15f, vignette = 0.35f),
    "Warm" to ColorAdj(temperature = 0.4f, saturation = 1.05f),
    "Cool" to ColorAdj(temperature = -0.4f),
    "Faded" to ColorAdj(brightness = 0.05f, contrast = 0.85f, saturation = 0.8f),
    "High contrast" to ColorAdj(contrast = 1.45f, saturation = 1.1f),
    "Black & white" to ColorAdj(bw = true, contrast = 1.1f),
    "Sepia" to ColorAdj(saturation = 0.25f, temperature = 0.7f, contrast = 1.05f)
)

@Composable
fun PictureSheet(names: List<String>, start: String, adjMap: SnapshotStateMap<String, ColorAdj>, onLocked: () -> Unit, onDismiss: () -> Unit,
                 preview: @Composable (String) -> Unit) {
    var sel by remember { mutableStateOf(if (start in names) start else names.firstOrNull() ?: "") }
    val pro = !Biz.locked("advanced_color_enabled")
    if (names.isEmpty()) {
        Sheet(onDismiss, "Picture and colour") { Text("No camera or video input", color = S2Muted, fontSize = 13.sp) }
        return
    }
    PinnedSheet(onDismiss, "Picture and colour", pinned = {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            names.forEach { n -> Chip(n, sel == n) { sel = n } }
        }
        preview(sel)
    }) {
        val a = adjMap[sel] ?: ColorAdj()
        fun set(n: ColorAdj) { adjMap[sel] = n }
        LabelText("Looks")
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            looks.forEachIndexed { i, (nm, l) ->
                Chip(if (i > 0 && !pro) "$nm (PRO)" else nm, false) {
                    if (i > 0 && !pro) onLocked() else set(l.copy(flipH = a.flipH, flipV = a.flipV, rotate = a.rotate))
                }
            }
        }
        Adj("Brightness", a.brightness, -0.5f..0.5f) { set(a.copy(brightness = it)) }
        Adj("Contrast", a.contrast, 0.5f..1.8f) { set(a.copy(contrast = it)) }
        Adj("Saturation", a.saturation, 0f..2f) { set(a.copy(saturation = it)) }
        if (pro) {
            Adj("Temperature", a.temperature, -1f..1f) { set(a.copy(temperature = it)) }
            Adj("Tint", a.tint, -1f..1f) { set(a.copy(tint = it)) }
            Adj("Hue", a.hue, -180f..180f) { set(a.copy(hue = it)) }
            Adj("Vignette", a.vignette, 0f..1f) { set(a.copy(vignette = it)) }
            Chip(if (a.bw) "BLACK AND WHITE: ON" else "BLACK AND WHITE: OFF", a.bw) { set(a.copy(bw = !a.bw)) }
        } else {
            BBtn("TEMPERATURE, TINT, HUE, VIGNETTE, B&W AND LOOKS: PRO", S2Red, Modifier.fillMaxWidth()) { onLocked() }
        }
        LabelText("Orientation")
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Chip(if (a.flipH) "MIRROR: ON" else "MIRROR", a.flipH) { set(a.copy(flipH = !a.flipH)) }
            Chip(if (a.flipV) "FLIP UPSIDE DOWN: ON" else "FLIP UPSIDE DOWN", a.flipV) { set(a.copy(flipV = !a.flipV)) }
            Chip("ROTATE 90\u00B0  (${a.rotate}\u00B0)", a.rotate != 0) { set(a.copy(rotate = (a.rotate + 90) % 360)) }
        }
        BBtn("RESET THIS INPUT", S2Surf2, Modifier.fillMaxWidth()) { adjMap.remove(sel) }
    }
}

/* ================= Transitions ================= */

@Composable
fun TrBtn(label: String, sub: String, color: Color, modifier: Modifier = Modifier, onGo: () -> Unit, onMore: () -> Unit) {
    Row(modifier.height(40.dp).clip(RoundedCornerShape(8.dp)).background(color)) {
        Column(Modifier.weight(1f).fillMaxHeight().clickable(onClick = onGo), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            Text(sub, color = Color(0xCCFFFFFF), fontSize = 8.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box(Modifier.width(22.dp).fillMaxHeight().background(Color(0x33000000)).clickable(onClick = onMore), contentAlignment = Alignment.Center) {
            Text("\u25BE", color = Color.White, fontSize = 14.sp)
        }
    }
}

@Composable
fun TrBtnMini(label: String, color: Color, modifier: Modifier = Modifier, onGo: () -> Unit, onMore: () -> Unit) {
    Row(modifier.height(36.dp).clip(RoundedCornerShape(8.dp)).background(color)) {
        Box(Modifier.weight(1f).fillMaxHeight().clickable(onClick = onGo), contentAlignment = Alignment.Center) {
            Text(label, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
        Box(Modifier.width(20.dp).fillMaxHeight().background(Color(0x33000000)).clickable(onClick = onMore), contentAlignment = Alignment.Center) {
            Text("\u25BE", color = Color.White, fontSize = 12.sp)
        }
    }
}

@Composable
fun TransitionPicker(group: String, current: Int, freeCount: Int, onPick: (Int) -> Unit, onLocked: () -> Unit, onDismiss: () -> Unit) {
    Sheet(onDismiss, "$group styles") {
        (Fx.names[group] ?: emptyList()).forEachIndexed { i, n ->
            Fx.sections[group]?.firstOrNull { it.first == i }?.let { Text(it.second, color = S2Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
            val lock = i >= freeCount
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(if (i == current) S2Blue else S2Surf2)
                .clickable { if (lock) onLocked() else onPick(i) }.padding(horizontal = 12.dp, vertical = 10.dp)) {
                Text("${i + 1}.  $n", color = Color.White, fontSize = 13.sp, modifier = Modifier.weight(1f))
                if (lock) Text("PRO", color = S2Amber, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/* ================= Audio studio ================= */

@Composable
fun MixerGlobal() {
    var mono by remember { mutableStateOf(MixerFx.mono) }
    var lim by remember { mutableStateOf(MixerFx.limiter) }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("OUTPUT", color = S2Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        Chip(if (mono) "MONO" else "STEREO", true) { mono = !mono; MixerFx.mono = mono }
        Chip(if (lim) "LIMITER ON" else "LIMITER OFF", lim) { lim = !lim; MixerFx.limiter = lim }
    }
}

@Composable
fun StudioControls(name: String, onLocked: () -> Unit) {
    val st = remember(name) { MixerFx.strip(name) }
    val locked = Biz.locked("audio_studio_enabled")
    var open by remember(name) { mutableStateOf(false) }
    var pan by remember(name) { mutableStateOf(st.pan) }
    var eqOn by remember(name) { mutableStateOf(st.eqOn) }
    var lo by remember(name) { mutableStateOf(st.low) }
    var mid by remember(name) { mutableStateOf(st.mid) }
    var hi by remember(name) { mutableStateOf(st.high) }
    Chip(if (open) "HIDE AUDIO STUDIO" else if (locked) "AUDIO STUDIO: EQ AND PAN (PRO)" else "AUDIO STUDIO: EQ AND PAN", open) { if (locked) onLocked() else open = !open }
    if (open && !locked) {
        Adj("Pan (left to right)", pan, -1f..1f) { pan = it; st.pan = it }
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
