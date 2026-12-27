package com.mediaisrael.mistudio

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.net.Uri
import android.os.Bundle
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.BackHandler
import kotlin.concurrent.thread
import kotlinx.coroutines.flow.collectLatest
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import android.view.Surface
import android.view.TextureView
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val Bg = Color(0xFF070B12)
private val Surf = Color(0xFF0F1622)
private val Surf2 = Color(0xFF182234)
private val Blue = Color(0xFF3B82F6)
private val Red = Color(0xFFE11D48)
private val Green = Color(0xFF10B981)
private val Muted = Color(0xFF8B97A8)

data class Input(val name: String, val type: String, val host: String = "", val uri: String = "")
data class Xf(val w: Float = 1f, val h: Float = 1f, val x: Float = 0f, val y: Float = 0f,
              val text: String = "", val size: Float = 40f, val color: Long = 0xFFFFFFFFL,
              val style: String = "plain", val text2: String = "", val accent: Long = 0xFF3B82F6L,
              val tpl: String = "", val font: String = "bold", val bg: Long = 0xFF000000L, val bgA: Float = 0.85f)

/* ---------- Graphic templates (titles, lower thirds, tickers) ---------- */

data class Tpl(val id: String, val label: String, val style: String, val font: String, val color: Long, val accent: Long,
               val bg: Long, val bgA: Float, val size: Float, val y: Float, val sample: String, val sample2: String)

private val PLAIN_TPLS_BASE = listOf(
    Tpl("plain", "Classic", "plain", "bold", 0xFFFFFFFFL, 0xFF3B82F6L, 0xFF000000L, 0.85f, 40f, 0.2f, "Welcome", ""),
    Tpl("banner", "Banner", "plain", "bold", 0xFFFFFFFFL, 0xFFE11D48L, 0xFF0B1F44L, 0.92f, 34f, 0.2f, "Welcome to our live service", "Join us today"),
    Tpl("box", "Box", "plain", "bold", 0xFFFFFFFFL, 0xFF3B82F6L, 0xFF000000L, 0.75f, 34f, 0.2f, "Special Announcement", ""),
    Tpl("tag", "Tag", "plain", "bold", 0xFFFFFFFFL, 0xFFE11D48L, 0xFF000000L, 0.85f, 32f, 0.2f, "LIVE NOW", ""),
    Tpl("outline", "Outline", "plain", "bold", 0xFFFFFFFFL, 0xFF3B82F6L, 0xFF000000L, 0.85f, 52f, 0.2f, "SUNDAY SERVICE", ""),
    Tpl("neon", "Neon", "plain", "bold", 0xFFFFFFFFL, 0xFFEC4899L, 0xFF000000L, 0.85f, 46f, 0.2f, "Welcome", ""),
    Tpl("verse", "Verse", "plain", "serif", 0xFFFFFFFFL, 0xFFD4AF37L, 0xFF000000L, 0.85f, 30f, 0.2f, "The Lord is my shepherd; I shall not want.", "Psalm 23:1"),
    Tpl("headline", "Headline", "plain", "condensed", 0xFFFFFFFFL, 0xFFF59E0BL, 0xFF000000L, 0.85f, 50f, 0.2f, "BREAKING NEWS", "Stay tuned"),
    Tpl("bug", "Corner tag", "plain", "bold", 0xFFFFFFFFL, 0xFFE11D48L, 0xFF000000L, 0.85f, 18f, 0f, "LIVE", "")
)
private val LOWER_TPLS_BASE = listOf(
    Tpl("classic", "Classic", "lower", "bold", 0xFFFFFFFFL, 0xFF3B82F6L, 0xFF000000L, 0.85f, 40f, 0f, "Pastor John", "Preaching: Faith"),
    Tpl("modern", "News", "lower", "bold", 0xFFFFFFFFL, 0xFFE11D48L, 0xFF000000L, 0.88f, 40f, 0f, "Pastor John", "Preaching: Faith"),
    Tpl("glass", "Glass", "lower", "bold", 0xFFFFFFFFL, 0xFF06B6D4L, 0xFF0B1F44L, 0.6f, 40f, 0f, "Pastor John", "Preaching: Faith"),
    Tpl("minimal", "Minimal", "lower", "bold", 0xFFFFFFFFL, 0xFFF59E0BL, 0xFF000000L, 0.85f, 40f, 0f, "Pastor John", "Preaching: Faith"),
    Tpl("pill", "Pill", "lower", "bold", 0xFFFFFFFFL, 0xFF8B5CF6L, 0xFF000000L, 0.8f, 40f, 0f, "Pastor John", "Preaching: Faith")
)
private val TICKER_TPLS = listOf(
    Tpl("classic", "Classic", "ticker", "bold", 0xFFFFFFFFL, 0xFF3B82F6L, 0xFF000000L, 0.9f, 40f, 0f, "Welcome to our live stream. Like, share and subscribe!", ""),
    Tpl("news", "News", "ticker", "bold", 0xFFFFFFFFL, 0xFFE11D48L, 0xFF000000L, 0.9f, 40f, 0f, "Welcome to our live stream. Like, share and subscribe!", "LIVE"),
    Tpl("light", "Light", "ticker", "bold", 0xFF111827L, 0xFF3B82F6L, 0xFFFFFFFFL, 0.95f, 40f, 0f, "Welcome to our live stream. Like, share and subscribe!", ""),
    Tpl("accent", "Bold", "ticker", "bold", 0xFFFFFFFFL, 0xFFE11D48L, 0xFF000000L, 0.9f, 40f, 0f, "Welcome to our live stream. Like, share and subscribe!", ""),
    Tpl("glass", "Glass", "ticker", "bold", 0xFFFFFFFFL, 0xFF06B6D4L, 0xFF0B1F44L, 0.65f, 40f, 0f, "Welcome to our live stream. Like, share and subscribe!", "")
,
    Tpl("ticker_gold", "Gold", "ticker", "serif", 0xFFFDE68AL, 0xFFD4AF37L, 0xFF292524L, 0.92f, 40f, 0f, "Welcome to MI MIX broadcast", ""),
    Tpl("ticker_green", "Green", "ticker", "bold", 0xFFFFFFFFL, 0xFF16A34AL, 0xFF052E16L, 0.92f, 40f, 0f, "Stay connected with us", ""),
    Tpl("ticker_blue", "Blue Night", "ticker", "bold", 0xFFFFFFFFL, 0xFF2563EBL, 0xFF172554L, 0.92f, 40f, 0f, "Thanks for watching", ""),
    Tpl("ticker_orange", "Orange Alert", "ticker", "bold", 0xFFFFFFFFL, 0xFFF97316L, 0xFF431407L, 0.92f, 40f, 0f, "Important announcement", "ALERT"),
    Tpl("ticker_purple", "Purple", "ticker", "bold", 0xFFFFFFFFL, 0xFF8B5CF6L, 0xFF2E1065L, 0.92f, 40f, 0f, "Your programme continues shortly", ""),
    Tpl("ticker_cyan", "Cyan", "ticker", "bold", 0xFFFFFFFFL, 0xFF06B6D4L, 0xFF083344L, 0.92f, 40f, 0f, "Live from the studio", "LIVE"),
    Tpl("ticker_maroon", "Maroon", "ticker", "bold", 0xFFFFFFFFL, 0xFFBE123CL, 0xFF4C0519L, 0.92f, 40f, 0f, "Breaking update", "BREAKING"),
    Tpl("ticker_slate", "Slate", "ticker", "bold", 0xFFFFFFFFL, 0xFF64748BL, 0xFF0F172AL, 0.92f, 40f, 0f, "Programme information", ""),
    Tpl("ticker_white", "White Clean", "ticker", "bold", 0xFF111827L, 0xFFE2E8F0L, 0xFFFFFFFFL, 0.98f, 40f, 0f, "Welcome everyone", ""),
    Tpl("ticker_pink", "Pink", "ticker", "bold", 0xFFFFFFFFL, 0xFFEC4899L, 0xFF500724L, 0.92f, 40f, 0f, "Special guest joining us", ""),
    Tpl("ticker_forest", "Forest", "ticker", "bold", 0xFFFFFFFFL, 0xFF4ADE80L, 0xFF14532DL, 0.92f, 40f, 0f, "Good news and updates", ""),
    Tpl("ticker_royal", "Royal", "ticker", "bold", 0xFFFFFFFFL, 0xFF818CF8L, 0xFF1E1B4BL, 0.92f, 40f, 0f, "Now streaming in MI MIX", ""),
    Tpl("ticker_amber", "Amber", "ticker", "bold", 0xFF1F2937L, 0xFFFBBF24L, 0xFFFFFBEBL, 0.98f, 40f, 0f, "Coming up next", "NEXT"),
    Tpl("ticker_minimal", "Minimal", "ticker", "bold", 0xFFFFFFFFL, 0xFF94A3B8L, 0xFF111827L, 0.72f, 40f, 0f, "A clean minimal message", ""),
    Tpl("ticker_sport", "Sports", "ticker", "bold", 0xFFFFFFFFL, 0xFF16A34AL, 0xFF052E16L, 0.94f, 40f, 0f, "HOME 2 - 1 AWAY  |  FULL TIME", "SPORTS"),
    Tpl("ticker_event", "Event", "ticker", "bold", 0xFFFFFFFFL, 0xFF0EA5E9L, 0xFF082F49L, 0.92f, 40f, 0f, "Thank you for attending today's event", ""),
    Tpl("ticker_worship", "Worship", "ticker", "serif", 0xFFFFFFFFL, 0xFFD4AF37L, 0xFF292524L, 0.9f, 40f, 0f, "Let everything that has breath praise the Lord", ""),
    Tpl("ticker_church", "Church Notice", "ticker", "bold", 0xFFFFFFFFL, 0xFF10B981L, 0xFF064E3BL, 0.92f, 40f, 0f, "Our service begins shortly", "NOTICE"),
    Tpl("ticker_live_red", "Live Red", "ticker", "bold", 0xFFFFFFFFL, 0xFFDC2626L, 0xFF450A0AL, 0.95f, 40f, 0f, "We are live now", "ON AIR")
)
private val PLAIN_TPLS: List<Tpl> by lazy { PLAIN_TPLS_BASE + Gfx2.TEXTS }
private val LOWER_TPLS: List<Tpl> by lazy { LOWER_TPLS_BASE + Gfx2.TITLES }
private fun tplsFor(style: String): List<Tpl> = when (style) { "lower" -> LOWER_TPLS; "ticker" -> TICKER_TPLS; "sticker" -> Gfx2.STICKERS; else -> PLAIN_TPLS }
private fun tplOf(style: String, id: String): Tpl { val l = tplsFor(style); return l.firstOrNull { it.id == id } ?: l.first() }
private fun applyTpl(cur: Xf, t: Tpl): Xf {
    val old = tplOf(cur.style, cur.tpl)
    return cur.copy(tpl = t.id, font = t.font, color = t.color, accent = t.accent, bg = t.bg, bgA = t.bgA,
        size = if (cur.size == old.size) t.size else cur.size, y = if (cur.y == old.y) t.y else cur.y)
}
private fun usesBg(style: String, tpl: String): Boolean = Gfx2.looks[tpl]?.bgUsed ?: when (style) {
    "lower" -> tpl != "minimal"
    "ticker" -> tpl != "accent"
    else -> tpl == "banner" || tpl == "box"
}
private fun posPreset(x: Xf, which: Int): Float = when {
    x.style == "plain" && x.tpl == "bug" -> floatArrayOf(0f, 0.42f, 0.86f)[which]
    x.style == "lower" -> floatArrayOf(-0.78f, -0.40f, 0f)[which]
    x.style == "ticker" -> floatArrayOf(-0.9f, -0.45f, 0f)[which]
    else -> floatArrayOf(-0.36f, 0f, 0.36f)[which]
}
private fun yRangeOf(x: Xf): ClosedFloatingPointRange<Float> = when {
    x.style == "plain" && x.tpl == "bug" -> -0.05f..0.9f
    x.style == "plain" || x.style == "sticker" -> -0.5f..0.5f
    else -> -0.95f..0.05f
}
private val TEXT_COLORS = listOf(0xFFFFFFFFL, 0xFF111827L, 0xFFFACC15L, 0xFFF97316L, 0xFFEF4444L, 0xFFEC4899L, 0xFF22C55EL, 0xFF38BDF8L)
private val ACCENT_COLORS = listOf(0xFF3B82F6L, 0xFFE11D48L, 0xFF10B981L, 0xFFF59E0BL, 0xFF8B5CF6L, 0xFFEC4899L, 0xFF06B6D4L, 0xFFD4AF37L, 0xFFFFFFFFL, 0xFF000000L)
private val BG_COLORS = listOf(0xFF000000L, 0xFF0B1F44L, 0xFF111827L, 0xFF7F1D1DL, 0xFF14532DL, 0xFF4C1D95L, 0xFFFFFFFFL)

private fun typeColor(t: String) = when (t) {
    "Camera" -> Blue; "Screen" -> Color(0xFF06B6D4); "Image" -> Color(0xFFF59E0B); "Video" -> Color(0xFF8B5CF6); "Titles" -> Green; else -> Muted
}

private fun recommendedBitrateKbps(resolution: String, frameRate: String, platform: String): Int {
    if (platform == "Facebook") return 4000
    val f = frameRate.toIntOrNull() ?: 30
    val high = f > 30
    var base = when (resolution) {
        "360p" -> if (high) 1200 else 800
        "480p" -> if (high) 2500 else 1800
        "1080p" -> if (high) 8000 else 5500
        "1440p" -> if (high) 14000 else 9000
        "4K" -> if (high) 30000 else 18000
        else -> if (high) 5000 else 3500
    }
    if (f <= 20) base = base * 4 / 5
    return base
}

fun loadBitmap(ctx: Context, uri: Uri): Bitmap? = try {
    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
    var s = 1
    while (o.outWidth / s > 2000 || o.outHeight / s > 2000) s *= 2
    val o2 = BitmapFactory.Options().apply { inSampleSize = s }
    val bmp = ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o2) }
    val deg = ctx.contentResolver.openInputStream(uri)?.use {
        when (ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)) { 6 -> 90; 3 -> 180; 8 -> 270; else -> 0 }
    } ?: 0
    if (bmp != null && deg != 0) Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(deg.toFloat()) }, true) else bmp
} catch (e: Exception) { null }

fun videoThumb(ctx: Context, uri: Uri): Bitmap? = try {
    val r = MediaMetadataRetriever(); r.setDataSource(ctx, uri)
    val b = r.getFrameAtTime(0); r.release(); b
} catch (e: Exception) { null }

class MainActivity : ComponentActivity() {
    override fun onResume() { super.onResume(); Biz.onResume(applicationContext) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Android 15 and newer always draw behind the system bars. Light icons on dark bars, and the content is padded below.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        val prefs = getSharedPreferences("mistudio", Context.MODE_PRIVATE)
        Biz.init(applicationContext)
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            try { prefs.edit().putString("last_crash", (e.toString() + "\n" + e.stackTrace.take(8).joinToString("\n")).take(1500)).commit() } catch (x: Exception) { }
            // A failure inside a background engine thread (encoder, audio, network) must not close the whole app.
            if (t.isDaemon && t.name != "main") { EngineFault.last = e.toString(); return@setDefaultUncaughtExceptionHandler }
            prev?.uncaughtException(t, e)
        }
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Blue, background = Bg, surface = Surf)) {
                var mode by remember { mutableStateOf("home") }
                SideEffect {
                    // Follows the phone's own auto-rotate setting: locked phone = stays as it is (portrait), auto-rotate on = rotates.
                    requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_FULL_USER
                }
                var splash by remember { mutableStateOf(true) }
                var crash by remember { mutableStateOf(prefs.getString("last_crash", null)) }
                var openId by remember { mutableStateOf<String?>(null) }
                var webStart by remember { mutableStateOf(false) }
                val last = remember(mode, splash) { ProjectStore.latest(this@MainActivity) }
                LaunchedEffect(Unit) { delay(1600); splash = false }
                Box(Modifier.fillMaxSize().background(Bg).windowInsetsPadding(WindowInsets.safeDrawing)) {
                if (splash) Splash() else when (mode) {
                    "studio" -> Studio(openId, startWeb = webStart, onWebStarted = { webStart = false }) { mode = "home" }
                    "camera" -> CameraMode(onNet = { mode = "netcam" }) { mode = "home" }
                    "netcam" -> InternetCamera { mode = "camera" }
                    else -> Home(crash, { prefs.edit().remove("last_crash").apply(); crash = null }, last, { id -> openId = id; mode = "studio" }) { openId = null; if (it == "iphone") { webStart = true; mode = "studio" } else mode = it }
                }
                if (!splash) LoginGate()
                }
            }
        }
    }
}

@Composable
fun Splash() {
    var go by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { go = true }
    val a by animateFloatAsState(if (go) 1f else 0f, tween(900), label = "splash")
    Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF0E1C38), Bg))), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Image(painterResource(R.drawable.ic_logo), contentDescription = null, modifier = Modifier.size(180.dp).scale(0.8f + 0.2f * a).alpha(a).clip(RoundedCornerShape(38.dp)))
        Spacer(Modifier.height(18.dp))
        Text("MI MIX", color = Color.White.copy(alpha = a), fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
        Text("MOBILE BROADCAST PRODUCTION", color = Muted.copy(alpha = a), fontSize = 11.sp)
    }
}

/** Older versions saved the plain-RTMP YouTube address (port 1935, often blocked on mobile networks); use RTMPS on 443. */
fun migrateIngestUrl(u: String): String {
    val t = u.trim()
    return if (t.startsWith("rtmp://", ignoreCase = true) && t.contains("youtube.com", ignoreCase = true)) "rtmps://a.rtmps.youtube.com:443/live2" else t
}

@Composable
fun Studio(openId: String?, startWeb: Boolean = false, onWebStarted: () -> Unit = {}, onHome: () -> Unit = {}) {
    val ctx = LocalContext.current
    val act = ctx as ComponentActivity
    val scope = rememberCoroutineScope()
    val prefs = remember { ctx.getSharedPreferences("mistudio", Context.MODE_PRIVATE) }
    val land = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val inputs = remember { mutableStateListOf<Input>() }
    var pvw by remember { mutableStateOf(-1) }
    var pgm by remember { mutableStateOf(-1) }
    var streamState by remember { mutableStateOf("") }
    var engine by remember { mutableStateOf<StreamEngine?>(null) }
    var recordEngine by remember { mutableStateOf<ProgramRecorder?>(null) }
    var recording by remember { mutableStateOf(false) }
    var recordingPaused by remember { mutableStateOf(false) }
    var recordingSecs by remember { mutableStateOf(0) }
    var recordMessage by remember { mutableStateOf("") }
    var showRecordings by remember { mutableStateOf(false) }
    var pendingRecordStart by remember { mutableStateOf(false) }
    val recordStoragePermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) pendingRecordStart = true else recordMessage = "STORAGE ACCESS DENIED"
    }
    var lastRecording by remember { mutableStateOf<String?>(null) }
    var kbps by remember { mutableStateOf(0) }
    var dropped by remember { mutableStateOf(0) }
    val live = streamState == "LIVE"
    val busy = streamState.isNotEmpty() && !streamState.startsWith("ERROR")
    LocalView.current.keepScreenOn = busy
    var secs by remember { mutableStateOf(0) }
    var showUpgrade by remember { mutableStateOf(false) }
    var upgradeMsg by remember { mutableStateOf("") }
    var showAdd by remember { mutableStateOf(false) }
    var showAudio by remember { mutableStateOf(false) }
    var headphoneMonitorEnabled by remember { mutableStateOf(false) }
    var headphoneMonitorMessage by remember { mutableStateOf("") }
    var monitorSpeaker by remember { mutableStateOf(false) }
    var showStream by remember { mutableStateOf(false) }
    var showEnd by remember { mutableStateOf(false) }
    var showMi by remember { mutableStateOf(false) }
    var screenCapture by remember { mutableStateOf<ScreenCaptureSource?>(null) }
    var showIpCam by remember { mutableStateOf(false) }
    var showScan by remember { mutableStateOf(false) }
    var showGfx by remember { mutableStateOf(false) }
    var gfxName by remember { mutableStateOf("") }
    var showAdjust by remember { mutableStateOf(false) }
    var scanning by remember { mutableStateOf(false) }
    var ipText by remember { mutableStateOf("") }
    var platform by remember { mutableStateOf(prefs.getString("platform", "YouTube") ?: "YouTube") }
    var url by remember { mutableStateOf(migrateIngestUrl(prefs.getString("url", "rtmps://a.rtmps.youtube.com:443/live2") ?: "")) }
    var key by remember { mutableStateOf("") }
    var bitrate by remember { mutableStateOf(prefs.getString("bitrate", "4500") ?: "4500") }
    var res by remember { mutableStateOf(prefs.getString("res", "720p") ?: "720p") }
    var fps by remember { mutableStateOf(prefs.getString("fps", "30") ?: "30") }
    var gfx by remember { mutableStateOf(prefs.getString("gfx", "gpu") ?: "gpu") }
    var pgmScale by remember { mutableStateOf(prefs.getFloat("pgmScale", 1f).coerceIn(0.4f, 1f)) }
    var blackSecs by remember { mutableStateOf(0) }
    var vfps by remember { mutableStateOf(0) }
    var vNote by remember { mutableStateOf("") }
    var projId by remember { mutableStateOf(openId ?: "auto-${System.currentTimeMillis()}") }
    var projName by remember { mutableStateOf("") }
    var lastSave by remember { mutableStateOf("") }
    var showProjects by remember { mutableStateOf(false) }
    var saveName by remember { mutableStateOf("") }
    val owner = remember { KeepAliveOwner() }

    val xf = remember { mutableStateMapOf<String, Xf>() }
    val overlay = remember { mutableStateMapOf<String, Boolean>() }
    val overlayT = remember { mutableMapOf<String, Long>() }
    val frames = remember { mutableStateMapOf<String, ImageBitmap>() }
    val status = remember { mutableStateMapOf<String, String>() }
    val camFront = remember { mutableStateMapOf<String, Boolean>() }
    val levels = remember { mutableStateMapOf<String, Float>() }
    // Every level carries the time it arrived, so a source that dies shows an empty meter instead of a frozen one.
    val lvT = remember { java.util.concurrent.ConcurrentHashMap<String, Long>() }
    val lvTick = remember { mutableStateOf(0L) }
    fun lvSet(n: String, v: Float) { levels[n] = v; lvT[n] = System.nanoTime() }
    fun lv(n: String): Float { lvTick.value; return if (System.nanoTime() - (lvT[n] ?: 0L) > 600_000_000L) 0f else (levels[n] ?: 0f) }
    var audioWarn by remember { mutableStateOf("") }
    var audioNote by remember { mutableStateOf("") }
    val audioNoteT = remember { longArrayOf(0L) }
    fun vibrateAlert() {
        try {
            val vib = ctx.getSystemService(Context.VIBRATOR_SERVICE) as android.os.Vibrator
            vib.vibrate(android.os.VibrationEffect.createWaveform(longArrayOf(0, 250, 120, 250, 120, 250), -1))
        } catch (_: Exception) { }
    }
    val vols = remember { mutableStateMapOf<String, Float>() }
    val mutes = remember { mutableStateMapOf<String, Boolean>() }
    val nrMap = remember { mutableStateMapOf<String, Int>() }
    val found = remember { mutableStateListOf<Found>() }
    var master by remember { mutableStateOf(1f) }
    var masterMute by remember { mutableStateOf(false) }
    val aclients = remember { mutableMapOf<String, AudioSrc>() }
    val stoppers = remember { mutableMapOf<String, () -> Unit>() }
    val videoPlayers = remember { mutableMapOf<String, VideoFrameSource>() }
    val videoAudioPlayers = remember { mutableMapOf<String, VideoAudioFeed>() }
    var micDevId by remember { mutableStateOf(-2) }
    var micOk by remember { mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) }
    val micPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { micOk = it }
    val headphoneMonitor = remember { HeadphoneMonitor(ctx) { n -> if (masterMute || mutes[n] == true) 0f else master * (vols[n] ?: 0.8f) } }
    var webName by remember { mutableStateOf("") }
    var webCode by remember { mutableStateOf("") }
    var showWebCam by remember { mutableStateOf(false) }
    var webRtc by remember { mutableStateOf<WebRtcCam?>(null) }
    DisposableEffect(Unit) { onDispose { webRtc?.stop() } }
    val meter = remember { MicMeter { lvSet("main", it) }.also { m -> m.tap = { b, n, r -> engine?.feed("main", b, n, r); recordEngine?.feed("main", b, n, r); headphoneMonitor.feed("main", b, n, r) } } }
    var devs by remember { mutableStateOf(usbInputs(ctx)) }
    var micGainDb by remember { mutableStateOf(0) }

    val tick = remember { mutableStateOf(0L) }
    var ovVer by remember { mutableStateOf(0) }
    val anim = remember { Animatable(0f) }
    val ftbAnim = remember { Animatable(0f) }
    var ftbOn by remember { mutableStateOf(false) }
    var tType by remember { mutableStateOf("") }
    var tFrom by remember { mutableStateOf(-1) }
    var tTo by remember { mutableStateOf(-1) }
    var tSpeed by remember { mutableStateOf(1000) }
    val ovOrder = remember { mutableStateListOf<String>() }
    var ovSel by remember { mutableStateOf("") }
    var bottomTab by remember { mutableStateOf("Inputs") }
    var showLeave by remember { mutableStateOf(false) }
    var showPanel by remember { mutableStateOf("") }
    val scenes = remember { mutableStateListOf<SceneDef>() }
    var sceneSel by remember { mutableStateOf("") }
    var sceneLive by remember { mutableStateOf("") }
    var sceneMsg by remember { mutableStateOf("") }
    val tStyle = remember { mutableStateMapOf("FADE" to 0, "MERGE" to 0, "ZOOM" to 0, "WIPE" to 0) }
    var tStyleNow by remember { mutableStateOf(0) }
    var tPickGroup by remember { mutableStateOf("") }
    val adjMap = remember { mutableStateMapOf<String, ColorAdj>() }
    var showPicture by remember { mutableStateOf(false) }
    var showRecSettings by remember { mutableStateOf(false) }
    var micChannel by remember { mutableStateOf(0) }
    val hasTicker = inputs.any { it.type == "Titles" && xf[it.name]?.style == "ticker" && overlay[it.name] == true } ||
        (showGfx && xf[gfxName]?.style == "ticker")

    LaunchedEffect(busy) { secs = 0; while (busy) { delay(1000); secs++ } }
    LaunchedEffect(recording, recordingPaused) { while (recording && !recordingPaused) { delay(1000); recordingSecs++ } }
    LaunchedEffect(pvw, pgm, tFrom, tTo, tType) {
        val active = setOfNotNull(
            inputs.getOrNull(pvw)?.takeIf { it.type == "Video" }?.name,
            inputs.getOrNull(pgm)?.takeIf { it.type == "Video" }?.name,
            if (tType.isNotEmpty()) inputs.getOrNull(tFrom)?.takeIf { it.type == "Video" }?.name else null,
            if (tType.isNotEmpty()) inputs.getOrNull(tTo)?.takeIf { it.type == "Video" }?.name else null
        )
        videoPlayers.forEach { (name, player) -> if (name in active) player.start() else player.stop() }
    }
    LaunchedEffect(busy, pgm, recording, headphoneMonitorEnabled, inputs.size) {
        val activeAudio = if (busy || recording || headphoneMonitorEnabled) {
            buildSet {
                inputs.getOrNull(pgm)?.takeIf { it.type == "Video" }?.name?.let { add(it) }
                inputs.filter { it.type == "Audio" }.forEach { add(it.name) }
            }
        } else emptySet()
        videoAudioPlayers.forEach { (name, player) -> if (name in activeAudio) player.start() else player.stop() }
    }
    LaunchedEffect(headphoneMonitorEnabled, monitorSpeaker) {
        headphoneMonitor.allowSpeaker = monitorSpeaker
        if (headphoneMonitorEnabled) {
            headphoneMonitor.stop()
            val started = headphoneMonitor.start()
            headphoneMonitorMessage = if (started) "Headphone monitoring is on" else "Connect a headset, or turn on Phone speaker, to enable monitoring"
            if (!started) headphoneMonitorEnabled = false
        } else { headphoneMonitor.stop(); if (headphoneMonitorMessage == "Headphone monitoring is on") headphoneMonitorMessage = "" }
    }
    LaunchedEffect(micDevId) { if (micDevId != -2 && !micOk) micPerm.launch(Manifest.permission.RECORD_AUDIO) }
    LaunchedEffect(Unit) { RecSettings.load(ctx) }
    LaunchedEffect(webName) {
        while (webName.isNotEmpty()) {
            delay(1500)
            val last = webRtc?.lastFrameMs ?: 0L
            if (System.currentTimeMillis() - last > 4000 && status[webName] == "Live") status[webName] = "Waiting for phone"
        }
    }
    // iRig, headset mic and USB sound cards are picked up automatically when plugged in.
    DisposableEffect(Unit) {
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
        val pick = { d: android.media.AudioDeviceInfo ->
            val usb = d.type != android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET
            if (micOk && (micDevId == -2 || micDevId == -1) && !(usb && Biz.locked("usb_audio_enabled"))) { micDevId = d.id; nrMap["main"] = 0; meter.nr = 0 }
        }
        val cb = object : android.media.AudioDeviceCallback() {
            override fun onAudioDevicesAdded(added: Array<out android.media.AudioDeviceInfo>) {
                devs = usbInputs(ctx)
                val ext = usbInputs(ctx)
                added.firstOrNull { a -> ext.any { u -> u.id == a.id } }?.let { pick(it) }
            }
            override fun onAudioDevicesRemoved(removed: Array<out android.media.AudioDeviceInfo>) {
                devs = usbInputs(ctx)
                if (removed.any { it.id == micDevId }) {
                    micDevId = -1
                    audioNote = "External microphone unplugged. Now using the phone microphone."; audioNoteT[0] = System.currentTimeMillis()
                    vibrateAlert()
                }
            }
        }
        am.registerAudioDeviceCallback(cb, android.os.Handler(android.os.Looper.getMainLooper()))
        usbInputs(ctx).firstOrNull()?.let { pick(it) }
        onDispose { am.unregisterAudioDeviceCallback(cb) }
    }
    LaunchedEffect(projId) {
        scenes.clear(); scenes.addAll(SceneStore.fromJson(prefs.getString("scenes_$projId", "[]")))
        sceneSel = ""; sceneLive = ""; sceneMsg = ""
    }
    LaunchedEffect(busy, recording) { val heavy = busy && recording; VideoLoad.maxW = if (heavy) 960f else 1280f; VideoLoad.maxH = if (heavy) 540f else 720f }
    LaunchedEffect(Biz.isPro, Biz.config) {
        if (Biz.locked("audio_studio_enabled")) MixerFx.reset()
        if (Biz.locked("advanced_color_enabled")) adjMap.keys.toList().forEach { k -> adjMap[k]?.let { ad -> adjMap[k] = ad.copy(temperature = 0f, tint = 0f, hue = 0f, bw = false, vignette = 0f) } }
    }
    LaunchedEffect(micOk, micDevId, micChannel) { if (micOk && micDevId != -2) { meter.channelMode = micChannel; meter.inputGain = Math.pow(10.0, micGainDb / 20.0).toFloat(); meter.start(usbInputs(ctx).firstOrNull { it.id == micDevId }) } else { meter.stop(); levels["main"] = 0f } }
    LaunchedEffect(busy) { var last = 0L; while (busy) { delay(1000); engine?.let { e -> val b = e.pub.bytesSent; kbps = ((b - last) * 8 / 1000).toInt(); last = b; dropped = e.dropped; vfps = e.videoFps(); vNote = e.videoNote() } } }
    LaunchedEffect(busy, recording) { while (busy || recording) { delay(1000); blackSecs = maxOf(engine?.blackSeconds() ?: 0, recordEngine?.blackSeconds() ?: 0) }; blackSecs = 0 }
    LaunchedEffect(ovVer, hasTicker) {
        val end = System.nanoTime() + 800_000_000L
        while (hasTicker || System.nanoTime() < end) { androidx.compose.runtime.withFrameNanos { tick.value = it } }
    }
    DisposableEffect(Unit) { onDispose { screenCapture?.stop(); try { ctx.stopService(Intent(ctx, ScreenCaptureForegroundService::class.java)) } catch (_: Exception) {}; headphoneMonitor.stop(); meter.stop(); engine?.stop(); recordEngine?.stop(); stoppers.values.forEach { it() }; videoPlayers.values.forEach { it.stop() }; videoPlayers.clear(); videoAudioPlayers.values.forEach { it.stop() }; videoAudioPlayers.clear(); LiveService.stop(ctx); owner.destroy() } }

    fun eff(n: String): Float = if (masterMute || mutes[n] == true) 0f else master * (vols[n] ?: 0.8f)
    fun refreshAudio() { aclients.forEach { (n, a) -> a.volume = eff(n) } }
    fun applyNr(n: String) { val v = nrMap[n] ?: 1; if (n == "main") meter.nr = v else aclients[n]?.nr = v }
    fun masterLevel(): Float {
        var m = lv("main") * eff("main")
        inputs.forEach {
            if (it.type == "Camera") m = maxOf(m, lv(it.name))
            else if (it.type == "Video" || it.type == "Audio") m = maxOf(m, lv(it.name) * eff(it.name))
        }
        return m
    }
    /** "" = fine. Judged from the clock, so it still works when a source dies without any message. */
    fun micProblem(): String {
        if (micDevId == -2 || !micOk || mutes["main"] == true) return ""
        val now = System.nanoTime()
        if (now - meter.lastDataNs > 1_500_000_000L) return "NO AUDIO"
        if (now - meter.lastSignalNs > 5_000_000_000L) return "NO SIGNAL"
        return ""
    }
    fun camAudioProblem(): String {
        val now = System.nanoTime()
        return inputs.filter { it.type == "Camera" && aclients.containsKey(it.name) && mutes[it.name] != true }
            .filter { val t = lvT[it.name]; t != null && now - t > 3_000_000_000L }.joinToString { it.name }
    }
    LaunchedEffect(Unit) { while (true) { delay(70); lvTick.value = System.nanoTime() } }
    LaunchedEffect(Unit) {
        var prev = ""
        while (true) {
            delay(500)
            val parts = ArrayList<String>()
            val mp = micProblem(); if (mp.isNotEmpty()) parts.add("MIC $mp")
            val cp = camAudioProblem(); if (cp.isNotEmpty()) parts.add("$cp AUDIO LOST")
            audioWarn = parts.joinToString("  \u2022  ")
            if (audioWarn.isNotEmpty() && prev.isEmpty() && (busy || recording)) vibrateAlert()
            prev = audioWarn
            if (audioNote.isNotEmpty() && System.currentTimeMillis() - audioNoteT[0] > 10_000L) audioNote = ""
        }
    }
    fun ovVisible(n: String): Boolean = overlay[n] == true || (System.nanoTime() - (overlayT[n] ?: 0L)) < 600_000_000L
    fun ovP(n: String): Float { val t = ((System.nanoTime() - (overlayT[n] ?: 0L)) / 500_000_000f).coerceIn(0f, 1f); return if (overlay[n] == true) t else 1f - t }
    fun toggleOverlay(n: String) { overlayT[n] = System.nanoTime(); overlay[n] = overlay[n] != true; ovVer++ }
    /** Overlay-capable inputs in drawing order (first = bottom layer). */
    fun ovSorted(): List<Input> = inputs.filter { it.type != "Camera" && it.type != "Audio" }
        .sortedBy { c -> ovOrder.indexOf(c.name).let { if (it < 0) 10_000 + inputs.indexOf(c) else it } }
    fun ovMoveOrder(name: String, dir: Int) {
        val names = ovSorted().map { it.name }.toMutableList()
        val i = names.indexOf(name); val j = i + dir
        if (i < 0 || j !in names.indices) return
        java.util.Collections.swap(names, i, j)
        ovOrder.clear(); ovOrder.addAll(names); ovVer++
    }
    fun saveScenes() { prefs.edit().putString("scenes_$projId", SceneStore.toJson(scenes.toList())).apply() }
    fun snapshotScene(name: String): SceneDef? {
        val main = inputs.getOrNull(if (pgm in inputs.indices) pgm else pvw)?.name ?: return null
        return SceneDef(name, main, ovSorted().filter { overlay[it.name] == true }.map { it.name })
    }

    fun layerOf(i: Int): SLayer? = inputs.getOrNull(i)?.takeIf { it.type != "Audio" }?.let { SLayer(if (it.host == "web") "WebCamera" else it.type, frames[it.name]?.asAndroidBitmap(), xf[it.name] ?: Xf(), 1f, it.name, status[it.name] ?: "", adjMap[it.name]) }
    fun overlays(): List<SLayer> {
        val ov = ArrayList<SLayer>()
        ovSorted().forEach { o ->
            val i = inputs.indexOf(o)
            if (i != pgm && ovVisible(o.name)) {
                ov.add(SLayer(if (o.host == "web") "WebCamera" else o.type, frames[o.name]?.asAndroidBitmap(), xf[o.name] ?: Xf(), ovP(o.name), o.name, "", adjMap[o.name]))
            }
        }
        return ov
    }
    fun sceneNow(): StreamScene {
        val g = ArrayList<SGroup>()
        if (tType.isEmpty()) layerOf(pgm)?.let { g.add(SGroup(listOf(it))) }
        else {
            val p = anim.value; val a = listOfNotNull(layerOf(tFrom)); val b = listOfNotNull(layerOf(tTo))
            g.addAll(Fx.plan(tType, tStyleNow, p, a, b))
        }
        val ov = overlays(); if (ov.isNotEmpty()) g.add(SGroup(ov))
        return StreamScene(g, ftbAnim.value)
    }
    fun previewScene(): StreamScene = StreamScene(listOf(SGroup(listOfNotNull(layerOf(pvw)))), 0f)

    fun doTransition(type: String) {
        if (tType.isNotEmpty() || pvw !in inputs.indices) return
        if (type == "CUT" || pgm !in inputs.indices) { val t = pvw; pvw = pgm; pgm = t; return }
        val styleIdx = tStyle[type] ?: 0
        if (styleIdx >= Biz.freeTransitionStyles()) { upgradeMsg = "This transition style is part of MI MIX PRO."; showUpgrade = true; return }
        tFrom = pgm; tTo = pvw; tStyleNow = styleIdx; tType = type
        scope.launch {
            anim.snapTo(0f); anim.animateTo(1f, tween(tSpeed, easing = LinearEasing))
            pgm = tTo; pvw = tFrom; tType = ""
        }
    }
    fun toggleFtb() { ftbOn = !ftbOn; scope.launch { ftbAnim.animateTo(if (ftbOn) 1f else 0f, tween(900)) } }

    fun addInput(i: Input) { inputs.add(i); if (pvw == -1 && i.type != "Titles") pvw = inputs.size - 1 }
    fun removeInput(k: Int) {
        val inp = inputs.getOrNull(k) ?: return
        stoppers.remove(inp.name)?.invoke(); videoPlayers.remove(inp.name)?.stop(); videoAudioPlayers.remove(inp.name)?.stop(); aclients.remove(inp.name); frames.remove(inp.name)
        inputs.removeAt(k); ovOrder.remove(inp.name)
        if (inp.host == "web") { webRtc?.stop(); webRtc = null; webName = "" }
        fun fix(v: Int) = if (v == k) -1 else if (v > k) v - 1 else v
        pvw = fix(pvw); pgm = fix(pgm); if (pvw == -1 && inputs.isNotEmpty() && pgm != 0) pvw = 0
    }
    fun wireAudio(name: String, a: AudioSrc) {
        a.volume = eff(name); a.nr = nrMap[name] ?: 1
        a.tap = { b, n, r -> engine?.feed(name, b, n, r); recordEngine?.feed(name, b, n, r); headphoneMonitor.feed(name, b, n, r) }
        aclients[name] = a
    }
    fun addWireless(addr: String, forced: String? = null) {
        val a0 = addr.trim().split(Regex("\\s+")).first().removePrefix("http://").removePrefix("https://").trimEnd('/')
        val host = a0.substringBefore(":")
        val port = a0.substringAfter(":", "8080").toIntOrNull() ?: 8080
        val name = forced ?: "MI Camera ${inputs.size + 1}"
        addInput(Input(name, "Camera", a0))
        val c = H264Client(host, port, { b -> frames[name] = b.asImageBitmap() }, { m -> status[name] = m })
        val a = AudioClient(host, port + 1) { lv -> lvSet(name, lv) }
        wireAudio(name, a); stoppers[name] = { c.stop(); a.stop() }; c.start(); a.start()
    }
    fun addIpCam(raw: String, forced: String? = null) {
        val r = raw.trim().removePrefix("http://").removePrefix("https://"); if (r.isEmpty()) return
        val hp = r.substringBefore("/"); var path = "/" + r.substringAfter("/", "")
        val hostPort = if (":" in hp.substringAfter("@")) hp else "$hp:8080"
        if (path == "/") path = "/video"
        val v = "http://$hostPort$path"
        val name = forced ?: "IP Camera ${inputs.size + 1}"
        addInput(Input(name, "Camera", hostPort, v))
        val c = MjpegClient(v, { b -> frames[name] = b.asImageBitmap() }, { m -> status[name] = m })
        c.start()
        if (path == "/video") {
            val a = WavClient("http://$hostPort/audio.wav") { lv -> lvSet(name, lv) }
            wireAudio(name, a); a.start(); stoppers[name] = { c.stop(); a.stop() }
        } else stoppers[name] = { c.stop() }
    }
    fun startLocalFor(name: String, front: Boolean) {
        stoppers.remove(name)?.invoke()
        stoppers[name] = startLocalCamera(owner, ctx, front, { b -> frames[name] = b.asImageBitmap() },
            { msg -> act.runOnUiThread { if (inputs.any { it.name == name }) status[name] = msg } })
    }
    fun addLocalNow(forced: String? = null, front: Boolean = false) {
        val name = forced ?: "Phone Camera ${inputs.size + 1}"
        addInput(Input(name, "Camera", if (front) "local:front" else "local"))
        camFront[name] = front
        // The front camera is shown like a mirror (your left hand appears on the left). Turn it off in ADJUST if you want it un-mirrored.
        if (!adjMap.containsKey(name)) adjMap[name] = ColorAdj(flipH = front)
        startLocalFor(name, front)
    }
    fun addWebCamera() {
        webRtc?.stop()
        val code = (100000..999999).random().toString()
        val name = if (inputs.any { it.name == "MI MIX Web Camera" }) "MI MIX Web Camera ${inputs.size + 1}" else "MI MIX Web Camera"
        webName = name; webCode = code
        addInput(Input(name, "Camera", "web"))
        status[name] = "Waiting for phone"
        val w = WebRtcCam(ctx, code, { bmp -> frames[name] = bmp.asImageBitmap(); status[name] = "Live" }, { st -> status[name] = st })
        webRtc = w
        w.start()
        showWebCam = true
    }
    LaunchedEffect(startWeb) { if (startWeb) { addWebCamera(); onWebStarted() } }
    fun flipLocal(name: String) {
        val i = inputs.indexOfFirst { it.name == name }
        if (i < 0) return
        val front = camFront[name] != true
        camFront[name] = front
        adjMap[name] = (adjMap[name] ?: ColorAdj()).copy(flipH = front)
        inputs[i] = inputs[i].copy(host = if (front) "local:front" else "local")
        status[name] = "Switching camera..."
        startLocalFor(name, front)
    }
    fun addExternalCamera(forced: String? = null) {
        val name = forced ?: "USB Webcam ${inputs.size + 1}"
        addInput(Input(name, "Camera", "external"))
        status[name] = "Connecting..."
        stoppers[name] = startExternalCamera(owner, ctx,
            { b -> act.runOnUiThread { if (inputs.any { it.name == name }) frames[name] = b.asImageBitmap() } },
            { msg -> act.runOnUiThread { if (inputs.any { it.name == name }) status[name] = msg } })
    }
    fun addVideo(name: String, uri: Uri) {
        status[name] = "Loading"
        addInput(Input(name, "Video", "", uri.toString()))
        val player = VideoFrameSource(ctx, uri, { bmp ->
            act.runOnUiThread { if (inputs.any { it.name == name }) frames[name] = bmp.asImageBitmap() }
        }, { message ->
            act.runOnUiThread { if (inputs.any { it.name == name }) status[name] = message }
        })
        videoPlayers[name] = player
        val audio = VideoAudioFeed(ctx, uri, { samples, count, sampleRate -> lvSet(name, shortLevel(samples, count)); engine?.feed(name, samples, count, sampleRate); recordEngine?.feed(name, samples, count, sampleRate); headphoneMonitor.feed(name, samples, count, sampleRate) }) { message ->
            act.runOnUiThread { if (inputs.any { it.name == name }) status[name] = message }
        }
        videoAudioPlayers[name] = audio
    }
    fun addAudio(name: String, uri: Uri) {
        addInput(Input(name, "Audio", "", uri.toString()))
        status[name] = "Ready"
        val audio = VideoAudioFeed(ctx, uri, { samples, count, sampleRate ->
            lvSet(name, shortLevel(samples, count))
            engine?.feed(name, samples, count, sampleRate)
            recordEngine?.feed(name, samples, count, sampleRate)
            headphoneMonitor.feed(name, samples, count, sampleRate)
        }) { message -> act.runOnUiThread { if (inputs.any { it.name == name }) status[name] = message } }
        videoAudioPlayers[name] = audio
    }
    val camPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) addLocalNow() }
    fun addLocal() {
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) addLocalNow()
        else camPerm.launch(Manifest.permission.CAMERA)
    }
    val screenCaptureLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val data = result.data
        if (result.resultCode == android.app.Activity.RESULT_OK && data != null) {
            try {
                if (Build.VERSION.SDK_INT >= 26) ContextCompat.startForegroundService(ctx, Intent(ctx, ScreenCaptureForegroundService::class.java))
                else ctx.startService(Intent(ctx, ScreenCaptureForegroundService::class.java))
                scope.launch {
                    delay(350)
                    val name = "Screen Capture ${inputs.count { it.type == "Screen" } + 1}"
                    val source = ScreenCaptureSource(ctx, result.resultCode, data, { bmp ->
                        act.runOnUiThread { if (inputs.any { it.name == name }) frames[name] = bmp.asImageBitmap() }
                    }, { message -> act.runOnUiThread { if (inputs.any { it.name == name }) status[name] = message } })
                    screenCapture?.stop(); screenCapture = source
                    addInput(Input(name, "Screen", "projection"))
                    status[name] = "Screen capture active"
                    stoppers[name] = { source.stop(); if (screenCapture === source) screenCapture = null; try { ctx.stopService(Intent(ctx, ScreenCaptureForegroundService::class.java)) } catch (_: Exception) {} }
                }
            } catch (e: Exception) { status["screen-capture"] = "Could not start screen capture: ${e.message ?: "permission error"}" }
        } else status["screen-capture"] = "Screen sharing was cancelled"
    }
    fun requestScreenCapture() {
        val manager = ctx.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as android.media.projection.MediaProjectionManager
        screenCaptureLauncher.launch(manager.createScreenCaptureIntent())
    }
    fun startScan() {
        found.clear(); scanning = true
        scanCameras({ f -> if (found.none { it.ip == f.ip }) found.add(f) }, { scanning = false })
    }
    fun addImage(bmp: Bitmap, forced: String? = null) {
        val name = forced ?: "Picture ${inputs.size + 1}"
        val path = ProjectStore.saveBitmap(ctx, bmp) ?: ""
        frames[name] = bmp.asImageBitmap(); addInput(Input(name, "Image", "", path))
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            status["picture-import"] = "Loading"
            thread(name = "mi-picture-import", isDaemon = true) {
                val bitmap = loadBitmap(ctx, uri)
                act.runOnUiThread {
                    if (bitmap != null) { addImage(bitmap); status.remove("picture-import") }
                    else status["picture-import"] = "Could not open picture"
                }
            }
        }
    }
    val vpicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            val name = "Video ${inputs.size + 1}"
            status[name] = "Loading"
            thread(name = "mi-video-import", isDaemon = true) {
                val mime = ctx.contentResolver.getType(uri) ?: "video/mp4"
                val ext = android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: "mp4"
                val path = ProjectStore.copyMedia(ctx, uri, ext)
                val u = if (path != null) Uri.fromFile(File(path)) else uri
                act.runOnUiThread {
                    addVideo(name, u)
                    if (path == null) status[name] = "Using selected media"
                }
            }
        }
    }
    val apicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            val name = "Audio ${inputs.size + 1}"
            status[name] = "Loading"
            thread(name = "mi-audio-import", isDaemon = true) {
                val mime = ctx.contentResolver.getType(uri) ?: "audio/*"
                val ext = android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: "m4a"
                val path = ProjectStore.copyMedia(ctx, uri, ext)
                val u = if (path != null) Uri.fromFile(File(path)) else uri
                act.runOnUiThread { addAudio(name, u) }
            }
        }
    }
    fun openGfx(name: String) { gfxName = name; showGfx = true }
    fun newGfxName(style: String): String {
        val base = when (style) { "lower" -> "Title"; "ticker" -> "Ticker"; "sticker" -> "Sticker"; else -> "Text" }
        var n = inputs.size + 1
        while (inputs.any { it.name == "$base $n" }) n++
        return "$base $n"
    }
    fun createGraphic(style: String) {
        val maxG = Biz.maxGraphics()
        if (maxG != null && inputs.count { it.type == "Titles" } >= maxG) {
            upgradeMsg = "Free plan allows $maxG title/graphic. Upgrade to MI MIX PRO for unlimited titles, lower thirds and tickers."; showUpgrade = true; return
        }
        val t = tplsFor(style).first()
        val name = newGfxName(style)
        xf[name] = applyTpl(Xf(text = t.sample, text2 = t.sample2, style = style), t)
        addInput(Input(name, "Titles"))
        // The graphic stays hidden until the operator presses it on the main screen.
        openGfx(name)
    }

    fun projectJson(name: String): JSONObject {
        val j = JSONObject(); j.put("version", 1); j.put("name", name); j.put("savedAt", System.currentTimeMillis())
        val arr = JSONArray()
        inputs.forEach { arr.put(JSONObject().put("name", it.name).put("type", it.type).put("host", it.host).put("uri", it.uri)) }
        j.put("inputs", arr)
        val xs = JSONObject()
        xf.forEach { (k, v) -> xs.put(k, JSONObject().put("w", v.w.toDouble()).put("h", v.h.toDouble()).put("x", v.x.toDouble()).put("y", v.y.toDouble())
            .put("text", v.text).put("size", v.size.toDouble()).put("color", v.color).put("style", v.style).put("text2", v.text2).put("accent", v.accent)
            .put("tpl", v.tpl).put("font", v.font).put("bg", v.bg).put("bgA", v.bgA.toDouble())) }
        j.put("xf", xs)
        val ov = JSONObject(); overlay.forEach { (k, v) -> ov.put(k, v) }; j.put("overlay", ov)
        val vo = JSONObject(); vols.forEach { (k, v) -> vo.put(k, v.toDouble()) }
        val mu = JSONObject(); mutes.forEach { (k, v) -> mu.put(k, v) }
        val nr = JSONObject(); nrMap.forEach { (k, v) -> nr.put(k, v) }
        j.put("mixer", JSONObject().put("master", master.toDouble()).put("masterMute", masterMute).put("micDevId", micDevId).put("vols", vo).put("mutes", mu).put("nr", nr))
        j.put("stream", JSONObject().put("platform", platform).put("url", url).put("bitrate", bitrate).put("res", res).put("fps", fps))
        j.put("pvw", pvw); j.put("pgm", pgm)
        return j
    }
    fun clearAll() {
        stoppers.values.forEach { try { it() } catch (e: Exception) { } }
        videoPlayers.values.forEach { try { it.stop() } catch (e: Exception) { } }
        videoAudioPlayers.values.forEach { try { it.stop() } catch (e: Exception) { } }
        videoPlayers.clear(); videoAudioPlayers.clear(); stoppers.clear(); aclients.clear(); inputs.clear(); frames.clear(); xf.clear(); overlay.clear(); overlayT.clear(); status.clear(); levels.clear()
        pvw = -1; pgm = -1; tType = ""
    }
    fun restore(j: JSONObject) {
        clearAll()
        projName = j.optString("name", "")
        j.optJSONObject("mixer")?.let { m ->
            master = m.optDouble("master", 1.0).toFloat(); masterMute = m.optBoolean("masterMute", false); micDevId = m.optInt("micDevId", -2)
            m.optJSONObject("vols")?.let { o -> o.keys().forEach { k -> vols[k] = o.getDouble(k).toFloat() } }
            m.optJSONObject("mutes")?.let { o -> o.keys().forEach { k -> mutes[k] = o.getBoolean(k) } }
            m.optJSONObject("nr")?.let { o -> o.keys().forEach { k -> nrMap[k] = o.getInt(k) } }
        }
        j.optJSONObject("stream")?.let { st ->
            platform = st.optString("platform", platform); url = st.optString("url", url); bitrate = st.optString("bitrate", bitrate)
            res = st.optString("res", res); fps = st.optString("fps", fps)
        }
        j.optJSONObject("xf")?.let { o -> o.keys().forEach { k ->
            val x = o.getJSONObject(k)
            xf[k] = Xf(x.optDouble("w", 1.0).toFloat(), x.optDouble("h", 1.0).toFloat(), x.optDouble("x", 0.0).toFloat(), x.optDouble("y", 0.0).toFloat(),
                x.optString("text", ""), x.optDouble("size", 40.0).toFloat(), x.optLong("color", 0xFFFFFFFFL), x.optString("style", "plain"), x.optString("text2", ""), x.optLong("accent", 0xFF3B82F6L),
                x.optString("tpl", ""), x.optString("font", "bold"), x.optLong("bg", 0xFF000000L), x.optDouble("bgA", 0.85).toFloat())
        } }
        j.optJSONObject("overlay")?.let { o -> o.keys().forEach { k -> overlay[k] = o.optBoolean(k, false) } }
        val arr = j.optJSONArray("inputs")
        if (arr != null) for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val name = o.getString("name"); val type = o.getString("type"); val host = o.optString("host", ""); val uri = o.optString("uri", "")
            when (type) {
                "Camera" -> if (host.startsWith("local")) { if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) addLocalNow(name, host == "local:front") }
                    else if (host == "external") addExternalCamera(name)
                    else if (uri.startsWith("http")) addIpCam(uri, name) else addWireless(host, name)
                "Image" -> { BitmapFactory.decodeFile(uri)?.let { frames[name] = it.asImageBitmap() }; inputs.add(Input(name, type, host, uri)) }
                "Video" -> addVideo(name, Uri.parse(uri))
                "Audio" -> addAudio(name, Uri.parse(uri))
                else -> inputs.add(Input(name, type, host, uri))
            }
        }
        pvw = j.optInt("pvw", -1).let { if (it in inputs.indices) it else -1 }
        pgm = j.optInt("pgm", -1).let { if (it in inputs.indices) it else -1 }
    }
    fun saveProject(id: String, name: String) {
        ProjectStore.save(ctx, id, projectJson(name))
        lastSave = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date())
    }
    val notifPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 && ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    LaunchedEffect(Unit) {
        openId?.let { id -> ProjectStore.load(ctx, id)?.let { restore(it) } }
        snapshotFlow { projectJson(projName).toString() }.collectLatest {
            delay(1500)
            if (inputs.isNotEmpty()) { saveProject(projId, if (projName.isEmpty()) "Auto-saved session" else projName); ProjectStore.pruneAutos(ctx) }
        }
    }
    BackHandler(enabled = busy) { act.moveTaskToBack(true) }

    fun startLive() {
        if (key.isBlank() || url.isBlank()) return
        Biz.blockReason("stream")?.let { upgradeMsg = it; showUpgrade = true; return }
        if (pgm !in inputs.indices && pvw in inputs.indices) { val t = pvw; pvw = pgm; pgm = t }
        prefs.edit().putString("platform", platform).putString("url", url).putString("bitrate", bitrate).putString("res", res).putString("fps", fps).putString("gfx", gfx).apply()
        engine?.stop()
        val fb = platform == "Facebook"
        val kbps = (bitrate.toIntOrNull() ?: recommendedBitrateKbps(res, fps, platform)).coerceIn(300, 60000)
        val vbr = (if (fb) minOf(kbps, 4000) else kbps) * 1000
        val fpsOut = (if (fb) 30 else (fps.toIntOrNull() ?: 30).coerceIn(5, 60)).let { if (Biz.aboveHdLocked()) minOf(it, 30) else it }
        val resEff = Biz.capResolution(res)
        val (rw, rh) = when (resEff) {
            "360p" -> 640 to 360
            "480p" -> 848 to 480
            "1080p" -> 1920 to 1080
            "1440p" -> 2560 to 1440
            "4K" -> 3840 to 2160
            else -> 1280 to 720
        }
        val (w, h) = if (fb && rw > 1280) 1280 to 720 else rw to rh
        if (resEff != res) { upgradeMsg = "Free plan streams up to 720p. Upgrade to MI MIX PRO for 1080p and higher."; showUpgrade = true }
        val e = StreamEngine({ sceneNow() }, { n -> eff(n) }) { st ->
            streamState = st
            if (st.startsWith("ERROR")) {
                videoAudioPlayers.values.forEach { it.stop() }
                LiveService.stop(ctx)
            }
        }
        engine = e; streamState = "Connecting..."
        LiveService.start(ctx, "studio")
        vfps = 0; vNote = ""
        e.start(url.trim(), key.trim(), w, h, fpsOut, vbr, gfx == "safe", false)
    }
    fun stopLive() { engine?.stop(); engine = null; videoAudioPlayers.values.forEach { it.stop() }; streamState = ""; LiveService.stop(ctx) }
    fun startRecording() {
        if (recording) return
        Biz.blockReason("record")?.let { upgradeMsg = it; showUpgrade = true; return }
        if (Build.VERSION.SDK_INT <= 28 && ContextCompat.checkSelfPermission(ctx, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            recordStoragePermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            return
        }
        if (pgm !in inputs.indices && pvw in inputs.indices) { pgm = pvw; pvw = -1 }
        if (pgm !in inputs.indices) { recordMessage = "NO OUTPUT SOURCE"; return }
        val rc = RecSettings.current()
        val (w, h) = RecSettings.dims(rc.res)
        val vbrRec = RecSettings.videoKbps(rc) * 1000
        recordMessage = "Preparing recording…"; recordingSecs = 0; recordingPaused = false
        try {
            LiveService.start(ctx, "recording")
            val rec = ProgramRecorder(ctx, { sceneNow() }, { n -> eff(n) }, w, h, rc.fps, vbrRec, false, rc.audioKbps, rc.mono) { saved, error ->
                act.runOnUiThread {
                    recording = false; recordingPaused = false; recordEngine = null
                    if (saved != null) { lastRecording = saved; recordMessage = error?.takeIf { it.isNotBlank() } ?: "Saved recording successfully." }
                    else recordMessage = "Recording failed: ${error ?: "Unknown error"}"
                    if (!busy) LiveService.stop(ctx)
                }
            }
            recordEngine = rec
            recording = true
            recordMessage = "Recording program output"
            rec.start()
        } catch (e: Throwable) {
            recording = false; recordingPaused = false; recordEngine = null
            recordMessage = "Recording could not start: ${e.message ?: e.javaClass.simpleName}"
            if (!busy) LiveService.stop(ctx)
        }
    }
    fun stopRecording() { if (!recording) return; recordMessage = "Finalizing MP4…"; recordEngine?.stop() }
    fun toggleRecordingPause() { if (!recording) return; if (recordingPaused) recordEngine?.resume() else recordEngine?.pause(); recordingPaused = !recordingPaused }
    LaunchedEffect(pendingRecordStart) { if (pendingRecordStart) { pendingRecordStart = false; startRecording() } }
    // Free-plan limits: count usage every second and stop automatically when the allowance is used up.
    LaunchedEffect(secs, busy) {
        if (busy && secs > 0) {
            Biz.addUsage("stream", 1)
            val left = Biz.remainingSecs("stream", secs)
            if (left != null && left <= 0) { stopLive(); upgradeMsg = Biz.limitReachedMessage("stream"); showUpgrade = true }
        }
    }
    LaunchedEffect(recordingSecs, recording) {
        if (recording && recordingSecs > 0) {
            Biz.addUsage("record", 1)
            val left = Biz.remainingSecs("record", recordingSecs)
            if (left != null && left <= 0) { stopRecording(); upgradeMsg = Biz.limitReachedMessage("record"); showUpgrade = true }
        }
    }

    val outVideo = if (tType.isEmpty()) inputs.getOrNull(pgm)?.takeIf { it.type == "Video" } else null
    val pvwVideo = inputs.getOrNull(pvw)?.takeIf { it.type == "Video" }
    val output: @Composable (Modifier) -> Unit = { m ->
        Monitor(if (live) "OUTPUT • LIVE" else "OUTPUT", Red, m, { sceneNow() }, { tick.value }, outVideo, outVideo?.let { xf[it.name] } ?: Xf(), eff(outVideo?.name ?: ""), pgm !in inputs.indices)
    }
    val preview: @Composable (Modifier) -> Unit = { m ->
        Monitor("PREVIEW", Green, m, { previewScene() }, { tick.value }, pvwVideo, pvwVideo?.let { xf[it.name] } ?: Xf(), 0f, pvw !in inputs.indices)
    }
    fun takeScene(name: String, type: String) {
        val sc = scenes.firstOrNull { it.name == name } ?: return
        val i = inputs.indexOfFirst { it.name == sc.input }
        if (i < 0) { sceneMsg = "${sc.input} is not in this project"; return }
        pvw = i
        doTransition(type)
        if (type != "CUT" && tType.isEmpty()) return
        ovSorted().forEach { o -> if ((overlay[o.name] == true) != (o.name in sc.overlays)) toggleOverlay(o.name) }
        sceneLive = name; sceneMsg = ""
    }
    fun goHome() {
        if (busy) stopLive()
        if (recording) stopRecording()
        if (inputs.isNotEmpty()) saveProject(projId, if (projName.isEmpty()) "Auto-saved session" else projName)
        onHome()
    }
    fun requestHome() { if (busy || recording) showLeave = true else goHome() }
    BackHandler(enabled = !busy && !showLeave) { requestHome() }
    val homeBtn: @Composable () -> Unit = {
        Box(Modifier.size(38.dp).clip(CircleShape).background(Surf2).clickable { requestHome() }, contentAlignment = Alignment.Center) {
            Text("\u2302", color = Color.White, fontSize = 22.sp)
        }
    }
    val recTimer: @Composable () -> Unit = {
        if (recording) Text("\u25CF %02d:%02d".format(recordingSecs / 60, recordingSecs % 60), color = if (recordingPaused) Muted else Red, fontSize = 13.sp,
            fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false, modifier = Modifier.background(Color(0x33E11D48), RoundedCornerShape(20.dp)).padding(horizontal = 10.dp, vertical = 8.dp))
    }
    val cutButton: @Composable () -> Unit = {
        BBtn("CUT  \u2192  OUTPUT", Color(0xFF7C3AED), Modifier.fillMaxWidth()) { doTransition("CUT") }
    }
    val transPanel: @Composable (Boolean) -> Unit = { compact ->
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color(0xFF0F1828)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("TRANSITION", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            fun nm(g: String) = Fx.names[g]?.getOrNull(tStyle[g] ?: 0) ?: ""
            if (compact) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TBtn("CUT", Blue, Modifier.weight(1f).height(40.dp)) { doTransition("CUT") }
                    TrBtn("FADE", nm("FADE"), Surf2, Modifier.weight(1.3f), { doTransition("FADE") }, { tPickGroup = "FADE" })
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TrBtn("MERGE", nm("MERGE"), Surf2, Modifier.weight(1f), { doTransition("MERGE") }, { tPickGroup = "MERGE" })
                    TrBtn("ZOOM", nm("ZOOM"), Surf2, Modifier.weight(1f), { doTransition("ZOOM") }, { tPickGroup = "ZOOM" })
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TBtn("CUT", Blue, Modifier.weight(1f).height(40.dp)) { doTransition("CUT") }
                    TrBtn("FADE", nm("FADE"), Surf2, Modifier.weight(1.25f), { doTransition("FADE") }, { tPickGroup = "FADE" })
                    TrBtn("MERGE", nm("MERGE"), Surf2, Modifier.weight(1.25f), { doTransition("MERGE") }, { tPickGroup = "MERGE" })
                    TrBtn("ZOOM", nm("ZOOM"), Surf2, Modifier.weight(1.25f), { doTransition("ZOOM") }, { tPickGroup = "ZOOM" })
                }
            }
            TBtn("FTB  (FADE TO BLACK)", if (ftbOn) Red else Surf2, Modifier.fillMaxWidth()) { toggleFtb() }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Duration", color = Muted, fontSize = 11.sp)
                Slider(value = tSpeed.toFloat(), onValueChange = { tSpeed = (Math.round(it / 100f) * 100).coerceIn(200, 3000) }, valueRange = 200f..3000f,
                    modifier = Modifier.weight(1f), colors = SliderDefaults.colors(thumbColor = Blue, activeTrackColor = Blue, inactiveTrackColor = Surf2))
                Text("%.1fs".format(tSpeed / 1000f), color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }
    }

    Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF0B1424), Bg))).padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (!land) {
        // Header: logo, name and live status only. Projects and recordings are on the home screen.
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val statusText = if (live) "\u25CF LIVE %02d:%02d".format(secs / 60, secs % 60) else "OFFLINE"
            val titleBlock: @Composable RowScope.() -> Unit = {
                homeBtn()
                Spacer(Modifier.width(10.dp))
                Image(painterResource(R.drawable.ic_logo), contentDescription = null, modifier = Modifier.size(36.dp).clip(RoundedCornerShape(9.dp)))
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text("MI MIX", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                    if (lastSave.isNotEmpty()) Text("Auto-saved $lastSave", color = Muted, fontSize = 10.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                }
                Text("Live Studio", color = Color(0xFFA78BFA), fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false,
                    modifier = Modifier.background(Color(0x337C3AED), RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 4.dp))
            }
            val statusPill: @Composable () -> Unit = {
                Text(statusText, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false,
                    modifier = Modifier.background(if (live) Red else Surf2, RoundedCornerShape(20.dp)).padding(horizontal = 12.dp, vertical = 5.dp))
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                titleBlock()
                Spacer(Modifier.width(8.dp))
                statusPill()
            }
        }
        }
        BizBar(Biz.remainingSecs("stream", if (busy) secs else 0), Biz.remainingSecs("record", if (recording) recordingSecs else 0))
        if (busy || streamState.startsWith("ERROR")) Text(
            if (busy) "$streamState  •  $kbps kbps  •  video $vfps fps  •  dropped $dropped" + (if (blackSecs >= 4) "  •  PROGRAMME BLACK" else "") else "$streamState   (tap to dismiss)",
            color = if (busy) Muted else Red, fontSize = 11.sp, modifier = Modifier.clickable { if (!busy) { streamState = ""; engine = null } })
        if (!recording && recordMessage.isNotBlank() && listOf("fail", "could not", "denied", "error", "no space").any { recordMessage.contains(it, ignoreCase = true) })
            Text(recordMessage, color = Red, fontSize = 11.sp, modifier = Modifier.clickable { recordMessage = "" })
        val seekableMedia = inputs.filter { it.type == "Video" || it.type == "Audio" }
        val ovs = inputs.filter { it.type != "Camera" && it.type != "Audio" }
        // Keep the source list simple: no category/filter strip that hides inputs.
        val shown = inputs.withIndex().toList()

        fun persistScale() { prefs.edit().putFloat("pgmScale", pgmScale).apply() }
        val monitorSizeBar: @Composable () -> Unit = {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("MONITOR SIZE", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                BBtn("−", Surf2, Modifier.width(44.dp)) { pgmScale = (pgmScale - 0.1f).coerceAtLeast(0.4f); persistScale() }
                Slider(
                    value = pgmScale, onValueChange = { pgmScale = it }, onValueChangeFinished = { persistScale() },
                    valueRange = 0.4f..1f, modifier = Modifier.weight(1f),
                    colors = SliderDefaults.colors(thumbColor = Blue, activeTrackColor = Blue, inactiveTrackColor = Surf2)
                )
                BBtn("+", Surf2, Modifier.width(44.dp)) { pgmScale = (pgmScale + 0.1f).coerceAtMost(1f); persistScale() }
                Text("${(pgmScale * 100).toInt()}%", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }
        val seekBlock: @Composable () -> Unit = {
            if (seekableMedia.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    seekableMedia.forEach { media ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(media.name, color = Muted, fontSize = 10.sp, maxLines = 1, modifier = Modifier.weight(1f))
                            BBtn("−10s", Surf2, Modifier.width(76.dp)) {
                                videoPlayers[media.name]?.seekBy(-10_000L)
                                videoAudioPlayers[media.name]?.seekBy(-10_000L)
                            }
                            BBtn("+10s", Surf2, Modifier.width(76.dp)) {
                                videoPlayers[media.name]?.seekBy(10_000L)
                                videoAudioPlayers[media.name]?.seekBy(10_000L)
                            }
                        }
                    }
                }
            }
        }
        val inputCell: @Composable (Int, Input) -> Unit = { i, inp ->
            Box(Modifier.fillMaxWidth().height(if (land) 56.dp else 66.dp).clip(RoundedCornerShape(8.dp))
                .background(Brush.linearGradient(listOf(typeColor(inp.type).copy(alpha = 0.3f), Surf)))
                .border(2.dp, if (i == pgm) Red else if (i == pvw) Green else Surf2, RoundedCornerShape(8.dp))
                .clickable { if (inp.type == "Titles") toggleOverlay(inp.name) else pvw = i }) {
                Thumb { frames[inp.name] }
                Text("${i + 1}", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.TopStart).padding(6.dp))
                if (inp.type == "Titles") {
                    val on = overlay[inp.name] == true
                    Text((xf[inp.name]?.text ?: "").replace("\n", " "), color = Color.White.copy(alpha = 0.85f), fontSize = 10.sp, maxLines = 2, modifier = Modifier.align(Alignment.Center).padding(horizontal = 8.dp))
                    Box(Modifier.align(Alignment.TopEnd).padding(4.dp).clip(RoundedCornerShape(6.dp)).background(Color(0x66000000)).clickable { openGfx(inp.name) }.padding(horizontal = 6.dp, vertical = 2.dp)) {
                        Text("\u270E EDIT", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    }
                } else Text(inp.type, color = typeColor(inp.type), fontSize = 9.sp, modifier = Modifier.align(Alignment.TopEnd).padding(6.dp))
                if (inp.type == "Camera" && inp.host.startsWith("local")) {
                    // Tiny switch on the right edge, away from the middle of the tile, so tapping the tile never flips the camera.
                    Box(Modifier.align(Alignment.CenterEnd).padding(end = 3.dp).size(22.dp).clip(CircleShape).background(Color(0x99000000))
                        .clickable { flipLocal(inp.name) }, contentAlignment = Alignment.Center) {
                        Text("\u21C4", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(inp.name, color = Color.White, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    val tag: String = if (inp.type == "Titles") (if (overlay[inp.name] == true) "\u25CF ON AIR" else "") else if (inp.type == "Camera" || inp.type == "Video" || inp.type == "Audio") (status[inp.name] ?: "") else ""
                    if (tag.isNotEmpty()) Text(tag, color = if (inp.type == "Titles") Red else Green, fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        fontWeight = if (inp.type == "Titles") FontWeight.Bold else FontWeight.Normal, modifier = Modifier.padding(start = 6.dp))
                }
            }
        }
        val micRow: @Composable () -> Unit = {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val warnText = if (audioWarn.isNotEmpty()) audioWarn else audioNote
            if (warnText.isNotEmpty()) Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Color(0xFFB91C1C)).padding(horizontal = 10.dp, vertical = 7.dp)) {
                Text("\u26A0  SOUND PROBLEM:  " + warnText + (if (audioWarn.isNotEmpty()) "  \u2022  check the cable or device" else ""), color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                val micOff = micDevId == -2
                val micMuted = mutes["main"] == true
                val micWarn = audioWarn.startsWith("MIC")
                Box(Modifier.clip(RoundedCornerShape(8.dp)).background(if (micOff) Surf2 else if (micMuted) Red else if (micWarn) Color(0xFFDC2626) else Green)
                    .clickable { if (micOff) showAudio = true else mutes["main"] = !micMuted }.padding(horizontal = 10.dp, vertical = 8.dp)) {
                    Text(if (micOff) "MAIN MIC OFF" else if (micMuted) "MIC MUTED" else if (micWarn) "MIC " + audioWarn.substringAfter("MIC ").substringBefore("  ") else "MIC LIVE", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                Box(Modifier.weight(1f)) { Meter({ masterLevel() }) }
                Chip("MIXER", false) { showAudio = true }
                Chip("REC \u2699", false) { showRecSettings = true }
            }
            // One small meter per sound source (phone mic or iRig / USB, video and audio files, wireless cameras).
            val srcs = ArrayList<Pair<String, String>>()
            if (micDevId != -2) srcs.add("main" to (if (micDevId == -1) "PHONE MIC" else (devs.firstOrNull { it.id == micDevId }?.productName?.toString()?.take(12)?.uppercase() ?: "EXT MIC")))
            inputs.forEach { c -> if ((c.type == "Camera" && aclients.containsKey(c.name)) || c.type == "Video" || c.type == "Audio") srcs.add(c.name to c.name.uppercase().take(12)) }
            if (srcs.size >= 2) srcs.take(4).forEach { (sid, slabel) ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(slabel, color = Muted, fontSize = 9.sp, maxLines = 1, modifier = Modifier.width(80.dp))
                    Box(Modifier.weight(1f)) { Meter({ lv(sid) }) }
                }
            }
            }
        }
        val actionRow: @Composable () -> Unit = {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                BBtn("+ INPUT", Surf2, Modifier.weight(1f)) { showAdd = true }
                BBtn(if (recording) "STOP REC" else "REC", if (recording) Red else Color(0xFFB91C1C), Modifier.weight(1f)) { if (recording) stopRecording() else startRecording() }
                if (recording) BBtn(if (recordingPaused) "RESUME" else "PAUSE", Surf2, Modifier.weight(1f)) { toggleRecordingPause() }
                recTimer()
                BBtn(if (busy) "END LIVE" else "GO LIVE", Red, Modifier.weight(1.4f)) { if (busy) showEnd = true else showStream = true }
            }
        }

        val toolOnPvw: ((ColorAdj) -> ColorAdj) -> Unit = { f -> inputs.getOrNull(pvw)?.let { adjMap[it.name] = f(adjMap[it.name] ?: ColorAdj()) } }

        val inputsTab: @Composable () -> Unit = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    shown.forEach { (i, inp) -> Box(Modifier.width(124.dp)) { inputCell(i, inp) } }
                    Box(Modifier.width(124.dp).height(66.dp).clip(RoundedCornerShape(8.dp)).border(1.5.dp, Muted, RoundedCornerShape(8.dp)).clickable { showAdd = true },
                        contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("+", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                            Text("ADD INPUT", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                inputs.getOrNull(pvw)?.let { sel ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${pvw + 1}.  ${sel.name}", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        BBtn("ADJUST", Surf2, Modifier.width(96.dp)) { showAdjust = true }
                        BBtn("REMOVE", Red, Modifier.width(96.dp)) { removeInput(pvw) }
                    }
                }
            }
        }
        val overlaysTab: @Composable () -> Unit = {
            val ovItems = ovSorted().reversed().map { o -> OvItem(o.name, o.type, (xf[o.name]?.text ?: "").replace("\n", " "), overlay[o.name] == true) }
            OverlayPanel(ovItems, ovSel, { ovSel = it }, { toggleOverlay(it) },
                { n -> ovSorted().forEach { o -> if (o.name != n && overlay[o.name] == true) toggleOverlay(o.name) }; if (overlay[n] != true) toggleOverlay(n) },
                { ovSorted().forEach { o -> if (overlay[o.name] == true) toggleOverlay(o.name) } },
                { n -> val i = inputs.indexOfFirst { it.name == n }; if (i >= 0) { if (inputs[i].type == "Titles") openGfx(n) else { pvw = i; showAdjust = true } } },
                { n, d -> ovMoveOrder(n, d) },
                { n, dx, dy -> val cur = xf[n] ?: Xf(); xf[n] = cur.copy(x = (cur.x + dx).coerceIn(-0.95f, 0.95f), y = (cur.y + dy).coerceIn(-0.95f, 0.95f)) },
                { n ->
                    val cur = xf[n] ?: Xf()
                    val isT = inputs.firstOrNull { it.name == n }?.type == "Titles"
                    xf[n] = cur.copy(x = 0f, y = if (isT) tplOf(cur.style, cur.tpl).y else 0f)
                },
                { n -> val i = inputs.indexOfFirst { it.name == n }; if (i >= 0) removeInput(i); ovSel = "" },
                { showAdd = true })
        }
        val scenesTab: @Composable () -> Unit = {
            ScenesPanel(scenes.toList(), sceneSel, sceneLive, sceneMsg, { n -> frames[n] },
                { n -> sceneSel = n; scenes.firstOrNull { it.name == n }?.let { s -> val i = inputs.indexOfFirst { it.name == s.input }; if (i >= 0) pvw = i } },
                { n, t -> takeScene(n, t) },
                {
                    var k = scenes.size + 1
                    while (scenes.any { it.name == "Scene $k" }) k++
                    val s = snapshotScene("Scene $k")
                    if (s == null) sceneMsg = "Add an input first" else { scenes.add(s); sceneSel = s.name; sceneMsg = ""; saveScenes() }
                },
                { n -> val idx = scenes.indexOfFirst { it.name == n }; val s = snapshotScene(n); if (idx >= 0 && s != null) { scenes[idx] = s; saveScenes() } },
                { n -> scenes.removeAll { it.name == n }; if (sceneSel == n) sceneSel = ""; if (sceneLive == n) sceneLive = ""; saveScenes() })
        }
        val toolsTab: @Composable () -> Unit = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val tools = listOf<Pair<String, () -> Unit>>(
                    "ADJUST" to { if (pvw in inputs.indices) showAdjust = true },
                    "PICTURE" to { showPicture = true },
                    "MIRROR" to { toolOnPvw { it.copy(flipH = !it.flipH) } },
                    "FLIP" to { toolOnPvw { it.copy(flipV = !it.flipV) } },
                    "ROTATE" to { toolOnPvw { it.copy(rotate = (it.rotate + 90) % 360) } })
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    tools.forEach { (nm, f) -> BBtn(nm, Surf2, Modifier.width(104.dp)) { f() } }
                }
                monitorSizeBar()
                seekBlock()
            }
        }
        val bottomPanel: @Composable (Modifier, Boolean) -> Unit = { mod, inner ->
            Column(mod.clip(RoundedCornerShape(16.dp)).background(Color(0xFF0F1828)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip("Inputs  ${inputs.size}", bottomTab == "Inputs") { bottomTab = "Inputs" }
                    Chip("Overlays  ${ovSorted().count { overlay[it.name] == true }}/${ovSorted().size}", bottomTab == "Overlays") { bottomTab = "Overlays" }
                    Chip("Scenes  ${scenes.size}", bottomTab == "Scenes") { bottomTab = "Scenes" }
                    Chip("Editing Tools", bottomTab == "Tools") { bottomTab = "Tools" }
                }
                val body: @Composable () -> Unit = { when (bottomTab) { "Inputs" -> inputsTab(); "Overlays" -> overlaysTab(); "Scenes" -> scenesTab(); else -> toolsTab() } }
                if (inner) Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) { body() } else body()
            }
        }

        val transMini: @Composable () -> Unit = {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0xFF0F1828)).padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    TrBtnMini("FADE", Surf2, Modifier.weight(1f), { doTransition("FADE") }, { tPickGroup = "FADE" })
                    TrBtnMini("MERGE", Surf2, Modifier.weight(1f), { doTransition("MERGE") }, { tPickGroup = "MERGE" })
                    TrBtnMini("ZOOM", Surf2, Modifier.weight(1f), { doTransition("ZOOM") }, { tPickGroup = "ZOOM" })
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TBtn("FTB", if (ftbOn) Red else Surf2, Modifier.width(60.dp)) { toggleFtb() }
                    Slider(value = tSpeed.toFloat(), onValueChange = { tSpeed = (Math.round(it / 100f) * 100).coerceIn(200, 3000) }, valueRange = 200f..3000f,
                        modifier = Modifier.weight(1f).height(32.dp), colors = SliderDefaults.colors(thumbColor = Blue, activeTrackColor = Blue, inactiveTrackColor = Surf2))
                    Text("%.1fs".format(tSpeed / 1000f), color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        val dock: @Composable (Modifier) -> Unit = { mod ->
            Column(mod.clip(RoundedCornerShape(14.dp)).background(Color(0xFF0F1828)).padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Chip("Inputs  ${inputs.size}", bottomTab == "Inputs") { bottomTab = "Inputs" }
                        Chip("Overlays  ${ovSorted().count { overlay[it.name] == true }}/${ovSorted().size}", bottomTab == "Overlays") { bottomTab = "Overlays" }
                        Chip("Scenes  ${scenes.size}", bottomTab == "Scenes") { bottomTab = "Scenes" }
                        Chip("Tools", bottomTab == "Tools") { bottomTab = "Tools" }
                    }
                    Chip("MANAGE \u25B4", false) { showPanel = bottomTab }
                }
                Row(Modifier.fillMaxWidth().height(56.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    val addTile: @Composable (String, () -> Unit) -> Unit = { label, act ->
                        Box(Modifier.width(112.dp).fillMaxHeight().clip(RoundedCornerShape(8.dp)).border(1.5.dp, Muted, RoundedCornerShape(8.dp)).clickable { act() }, contentAlignment = Alignment.Center) {
                            Text("+  $label", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    when (bottomTab) {
                        "Inputs" -> {
                            shown.forEach { (i, inp) -> Box(Modifier.width(124.dp)) { inputCell(i, inp) } }
                            addTile("ADD INPUT") { showAdd = true }
                        }
                        "Overlays" -> {
                            ovSorted().reversed().forEach { o ->
                                val on = overlay[o.name] == true
                                Row(Modifier.width(158.dp).fillMaxHeight().clip(RoundedCornerShape(10.dp)).background(if (o.name == ovSel) Color(0xFF1F3258) else Color(0xFF151F33))
                                    .clickable { ovSel = o.name; showPanel = "Overlays" }.padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Column(Modifier.weight(1f)) {
                                        Text(o.name, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text((xf[o.name]?.text ?: "").replace("\n", " ").ifEmpty { o.type }, color = Muted, fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    Box(Modifier.clip(RoundedCornerShape(8.dp)).background(if (on) Red else Color(0xFF243350)).clickable { toggleOverlay(o.name) }.padding(horizontal = 9.dp, vertical = 8.dp)) {
                                        Text(if (on) "ON AIR" else "OFF", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                            addTile("OVERLAY") { showAdd = true }
                        }
                        "Scenes" -> {
                            scenes.forEach { s ->
                                val live = s.name == sceneLive
                                Row(Modifier.width(176.dp).fillMaxHeight().clip(RoundedCornerShape(10.dp)).background(Color(0xFF151F33))
                                    .border(2.dp, if (live) Red else if (s.name == sceneSel) Green else Color.Transparent, RoundedCornerShape(10.dp))
                                    .clickable { sceneSel = s.name; val i = inputs.indexOfFirst { it.name == s.input }; if (i >= 0) pvw = i }.padding(horizontal = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Column(Modifier.weight(1f)) {
                                        Text(s.name, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(s.input + if (s.overlays.isNotEmpty()) "  +${s.overlays.size}" else "", color = Muted, fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    Box(Modifier.clip(RoundedCornerShape(8.dp)).background(Color(0xFF7C3AED)).clickable { takeScene(s.name, "CUT") }.padding(horizontal = 10.dp, vertical = 8.dp)) {
                                        Text("TAKE", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                            addTile("SCENE") {
                                var k = scenes.size + 1
                                while (scenes.any { it.name == "Scene $k" }) k++
                                val s = snapshotScene("Scene $k")
                                if (s == null) sceneMsg = "Add an input first" else { scenes.add(s); sceneSel = s.name; sceneMsg = ""; saveScenes() }
                            }
                        }
                        else -> {
                            listOf<Pair<String, () -> Unit>>(
                                "ADJUST" to { if (pvw in inputs.indices) showAdjust = true },
                                "PICTURE" to { showPicture = true },
                                "MIRROR" to { toolOnPvw { it.copy(flipH = !it.flipH) } },
                                "FLIP" to { toolOnPvw { it.copy(flipV = !it.flipV) } },
                                "ROTATE" to { toolOnPvw { it.copy(rotate = (it.rotate + 90) % 360) } },
                                "MIXER" to { showAudio = true },
                                "REC \u2699" to { showRecSettings = true }
                            ).forEach { (nm, f) -> BBtn(nm, Surf2, Modifier.width(96.dp)) { f() } }
                        }
                    }
                }
            }
        }
        if (showPanel.isNotEmpty()) Sheet({ showPanel = "" }, when (showPanel) { "Inputs" -> "Inputs"; "Overlays" -> "Overlays"; "Scenes" -> "Scenes"; else -> "Editing Tools" }) {
            when (showPanel) { "Inputs" -> inputsTab(); "Overlays" -> overlaysTab(); "Scenes" -> scenesTab(); else -> toolsTab() }
        }

        if (land) {
            Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { preview(Modifier) }
                    cutButton()
                }
                Box(Modifier.weight(1.55f).fillMaxHeight(), contentAlignment = Alignment.Center) { output(Modifier) }
                Column(Modifier.weight(0.95f).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        homeBtn()
                        Image(painterResource(R.drawable.ic_logo), contentDescription = null, modifier = Modifier.size(26.dp).clip(RoundedCornerShape(7.dp)))
                        Text("MI MIX", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false, modifier = Modifier.weight(1f))
                        Text(if (live) "\u25CF LIVE %02d:%02d".format(secs / 60, secs % 60) else "OFFLINE", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false,
                            modifier = Modifier.background(if (live) Red else Surf2, RoundedCornerShape(20.dp)).padding(horizontal = 10.dp, vertical = 4.dp))
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        BBtn(if (busy) "END LIVE" else "GO LIVE", Red, Modifier.weight(1.2f)) { if (busy) showEnd = true else showStream = true }
                        BBtn(if (recording) "STOP" else "REC", if (recording) Red else Color(0xFFB91C1C), Modifier.weight(1f)) { if (recording) stopRecording() else startRecording() }
                    }
                    if (recording) BBtn(if (recordingPaused) "RESUME" else "PAUSE", Surf2, Modifier.fillMaxWidth()) { toggleRecordingPause() }
                    recTimer()
                    transMini()
                    micRow()
                }
            }
            dock(Modifier.fillMaxWidth())
        } else {
            Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { output(Modifier.fillMaxWidth(pgmScale)) }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        preview(Modifier.fillMaxWidth())
                        cutButton()
                    }
                    Box(Modifier.weight(1f)) { transPanel(true) }
                }
                bottomPanel(Modifier.fillMaxWidth(), false)
            }
            micRow()
            actionRow()
        }
    }

    if (showWebCam) Sheet({ showWebCam = false }, "MI MIX Web Camera") {
        val link = CamLink.PAGE_URL + "?c=" + webCode
        val qr = remember(link) { CamLink.qrBitmap(link).asImageBitmap() }
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Image(qr, contentDescription = null, modifier = Modifier.size(220.dp).clip(RoundedCornerShape(12.dp)).background(Color.White).padding(8.dp))
        }
        Text("Code  ${webCode.take(3)} ${webCode.drop(3)}", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text("Any phone: scan the QR code with its camera. A phone with MI MIX: open Camera, then CONNECT WITH A CODE.", color = Muted, fontSize = 11.sp)
        Text(link, color = Muted, fontSize = 11.sp)
        Text(status[webName] ?: "", color = Green, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BBtn("COPY LINK", Blue, Modifier.weight(1f)) {
                (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText("MI MIX", link))
            }
            BBtn("CLOSE", Surf2, Modifier.weight(1f)) { showWebCam = false }
        }
    }
    if (showLeave) Sheet({ showLeave = false }, "Leave studio?") {
        BBtn("STOP AND LEAVE", Red, Modifier.fillMaxWidth()) { showLeave = false; goHome() }
        BBtn("STAY", Surf2, Modifier.fillMaxWidth()) { showLeave = false }
    }
    if (showUpgrade) UpgradeSheet(upgradeMsg) { showUpgrade = false }
    MaintenanceGate()
    if (showRecordings) Sheet({ showRecordings = false }, "Recordings") {
        RecordingsContent(ctx) { message -> recordMessage = message }
    }
    if (showProjects) Sheet({ showProjects = false }, "Projects") {
        OutlinedTextField(saveName, { saveName = it }, label = { Text("Project name, e.g. Sunday Service") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        BBtn("SAVE PROJECT", Blue, Modifier.fillMaxWidth()) {
            if (saveName.isNotBlank()) {
                projName = saveName.trim()
                projId = "p-" + projName.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifEmpty { "project" }
                saveProject(projId, projName); saveName = ""
            }
        }
        BBtn("NEW EMPTY PROJECT", Surf2, Modifier.fillMaxWidth()) {
            if (inputs.isNotEmpty()) saveProject(projId, if (projName.isEmpty()) "Auto-saved session" else projName)
            clearAll(); projId = "auto-${System.currentTimeMillis()}"; projName = ""; showProjects = false
        }
        Text("SAVED WORK", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        ProjectsContent(ctx, projId) { id -> ProjectStore.load(ctx, id)?.let { projId = id; restore(it) }; showProjects = false }
    }
    if (showAdd) Sheet({ showAdd = false }, "Add Input") {
        Text("CAMERA INPUTS", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AddCard("◉", "This Phone", Modifier.weight(1f)) { showAdd = false; addLocal() }
            AddCard("⌁", "MI MIX Camera", Modifier.weight(1f)) { showAdd = false; startScan(); showScan = true }
            AddCard("◍", "MI MIX Web Camera", Modifier.weight(1f)) { showAdd = false; addWebCamera() }
        }
        Text("VIDEO INPUTS", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AddCard("▶", "Video File", Modifier.weight(1f)) { showAdd = false; vpicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) }
            AddCard("▣", "Screen Capture", Modifier.weight(1f)) { showAdd = false; requestScreenCapture() }
        }
        Text("AUDIO INPUTS", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AddCard("◉", "Microphone", Modifier.weight(1f)) { showAdd = false; showAudio = true }
            AddCard("▥", "Audio Device", Modifier.weight(1f)) { showAdd = false; showAudio = true }
            AddCard("♫", "Audio File", Modifier.weight(1f)) { showAdd = false; apicker.launch("audio/*") }
        }
        Text("GRAPHICS & OVERLAYS", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AddCard("T", "Title", Modifier.weight(1f)) { showAdd = false; createGraphic("lower") }
            AddCard("A", "Text", Modifier.weight(1f)) { showAdd = false; createGraphic("plain") }
            AddCard("≋", "Ticker", Modifier.weight(1f)) { showAdd = false; createGraphic("ticker") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AddCard("▧", "Image / Logo", Modifier.weight(1f)) { showAdd = false; picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
        }
        status["screen-capture"]?.takeIf { it.isNotBlank() }?.let { Text(it, color = Muted, fontSize = 10.sp) }
    }
    if (showIpCam) Sheet({ showIpCam = false }, "IP Camera") {
        OutlinedTextField(ipText, { ipText = it }, label = { Text("Address or full URL") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        BBtn("ADD CAMERA", Blue, Modifier.fillMaxWidth()) { if (ipText.isNotBlank()) { addIpCam(ipText); showIpCam = false } }
    }
    if (showScan) Sheet({ showScan = false }, "MI MIX Camera") {
        val miCams = found.filter { it.kind == "MI Camera" }
        Text(if (scanning) "Searching for MI MIX cameras on this Wi-Fi..." else if (miCams.isEmpty()) "No MI MIX camera found. On the other phone open MI MIX and tap Camera. Both phones must use the same Wi-Fi." else "MI MIX CAMERAS FOUND", color = Muted, fontSize = 12.sp)
        miCams.forEach { f ->
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Surf2)
                .clickable { if (f.kind == "MI Camera") addWireless(f.ip) else addIpCam(f.ip); showScan = false }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("📷", fontSize = 18.sp); Spacer(Modifier.width(10.dp))
                Column { Text(f.kind, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold); Text(f.ip, color = Muted, fontSize = 11.sp) }
            }
        }
        if (!scanning) BBtn("SCAN AGAIN", Surf2, Modifier.fillMaxWidth()) { startScan() }
        Text("The other phone is on a different Wi-Fi or mobile data?", color = Muted, fontSize = 11.sp)
        BBtn("DIFFERENT WI-FI: USE A CODE", Blue, Modifier.fillMaxWidth()) { showScan = false; addWebCamera() }
    }
    if (showGfx && inputs.any { it.name == gfxName }) PinnedSheet({ showGfx = false }, "Graphic editor", pinned = {
        val cur = xf[gfxName] ?: Xf()
        val on = overlay[gfxName] == true
        Monitor(if (on) "PREVIEW  \u2022  ON AIR" else "PREVIEW  \u2022  hidden", if (on) Red else Green, Modifier.fillMaxWidth(), {
            val g = ArrayList<SGroup>()
            layerOf(pgm)?.let { g.add(SGroup(listOf(it))) }
            g.add(SGroup(listOf(SLayer("Titles", null, xf[gfxName] ?: cur, 1f, gfxName, ""))))
            StreamScene(g, 0f)
        }, { tick.value }, null, cur, 0f, false)
        BBtn(if (on) "HIDE FROM OUTPUT" else "SHOW ON OUTPUT", if (on) Red else Green, Modifier.fillMaxWidth()) { toggleOverlay(gfxName) }
    }) {
        val cur = xf[gfxName] ?: Xf()

        GlSection("TEMPLATE") {
            val curTpl = tplOf(cur.style, cur.tpl).id
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                tplsFor(cur.style).forEach { t -> TplCard(t, curTpl == t.id) { xf[gfxName] = applyTpl(cur, t) } }
            }
        }
        GlSection("TEXT") {
            OutlinedTextField(cur.text, { xf[gfxName] = cur.copy(text = it) },
                label = { Text(when (cur.style) { "lower" -> "Name, e.g. Pastor John"; "ticker" -> "Scrolling message"; "sticker" -> "Emoji or short word"; else -> "Text" }) },
                modifier = Modifier.fillMaxWidth())
            if (cur.style == "lower") OutlinedTextField(cur.text2, { xf[gfxName] = cur.copy(text2 = it) }, label = { Text("Role or message, e.g. Preaching: Faith") }, modifier = Modifier.fillMaxWidth())
            if (cur.style == "sticker") {
                OutlinedTextField(cur.text2, { xf[gfxName] = cur.copy(text2 = it) }, label = { Text("Small label under the sticker (optional)") }, modifier = Modifier.fillMaxWidth())
                GlLabel("Quick emoji")
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Gfx2.QUICK_EMOJI.forEach { em -> Box(Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(Surf2).clickable { xf[gfxName] = cur.copy(text = em) }, contentAlignment = Alignment.Center) { Text(em, fontSize = 22.sp) } }
                }
            }
            if (cur.style == "plain") OutlinedTextField(cur.text2, { xf[gfxName] = cur.copy(text2 = it) }, label = { Text("Subtitle (optional)") }, modifier = Modifier.fillMaxWidth())
            if (cur.style == "ticker" && tplOf(cur.style, cur.tpl).id == "news") OutlinedTextField(cur.text2, { xf[gfxName] = cur.copy(text2 = it) }, label = { Text("Label, e.g. LIVE") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            GlLabel("Font")
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("bold" to "Bold", "regular" to "Regular", "serif" to "Serif", "mono" to "Mono", "condensed" to "Condensed", "italic" to "Italic").forEach { (id, label) ->
                    Chip(label, cur.font == id) { xf[gfxName] = cur.copy(font = id) }
                }
            }
            Adj("Size", cur.size, if (cur.style == "plain" || cur.style == "sticker") 12f..150f else 20f..90f) { xf[gfxName] = cur.copy(size = it) }
        }
        GlSection("COLORS") {
            GlLabel("Text")
            ColorRow(cur.color, TEXT_COLORS) { xf[gfxName] = cur.copy(color = it) }
            GlLabel("Accent")
            ColorRow(cur.accent, ACCENT_COLORS) { xf[gfxName] = cur.copy(accent = it) }
            if (usesBg(cur.style, tplOf(cur.style, cur.tpl).id)) {
                GlLabel("Background")
                ColorRow(cur.bg, BG_COLORS) { xf[gfxName] = cur.copy(bg = it) }
                Adj("Background opacity", cur.bgA, 0f..1f) { xf[gfxName] = cur.copy(bgA = it) }
            }
        }
        GlSection("POSITION") {
            val names = listOf("Top", "Middle", "Bottom")
            val sel = names.getOrNull((0..2).firstOrNull { kotlin.math.abs(posPreset(cur, it) - cur.y) < 0.02f } ?: -1) ?: ""
            Seg(names, sel) { n -> xf[gfxName] = cur.copy(y = posPreset(cur, names.indexOf(n))) }
            val yr = yRangeOf(cur)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TBtn("\u25B2 UP", Surf2, Modifier.weight(1f)) { xf[gfxName] = cur.copy(y = (cur.y - 0.02f).coerceIn(yr.start, yr.endInclusive)) }
                TBtn("\u25BC DOWN", Surf2, Modifier.weight(1f)) { xf[gfxName] = cur.copy(y = (cur.y + 0.02f).coerceIn(yr.start, yr.endInclusive)) }
                TBtn("\u25C0 LEFT", Surf2, Modifier.weight(1f)) { xf[gfxName] = cur.copy(x = (cur.x - 0.02f).coerceIn(-0.45f, 0.85f)) }
                TBtn("RIGHT \u25B6", Surf2, Modifier.weight(1f)) { xf[gfxName] = cur.copy(x = (cur.x + 0.02f).coerceIn(-0.45f, 0.85f)) }
            }
            Adj("Up / down  (left = higher)", cur.y.coerceIn(yr.start, yr.endInclusive), yr) { xf[gfxName] = cur.copy(y = it) }
            Adj("Left / right", cur.x.coerceIn(-0.45f, 0.85f), -0.45f..0.85f) { xf[gfxName] = cur.copy(x = it) }
        }
        BBtn("DONE", Blue, Modifier.fillMaxWidth()) { showGfx = false }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BBtn("DUPLICATE", Surf2, Modifier.weight(1f)) {
                val copyName = newGfxName(cur.style)
                xf[copyName] = cur
                addInput(Input(copyName, "Titles"))
                openGfx(copyName)
            }
            BBtn("REMOVE", Red, Modifier.weight(1f)) {
                val idx = inputs.indexOfFirst { it.name == gfxName }
                val n = gfxName
                showGfx = false
                if (idx >= 0) removeInput(idx)
                overlay.remove(n); overlayT.remove(n); xf.remove(n); ovVer++
            }
        }
    }
    if (showAdjust && pvw in inputs.indices) {
        val inp = inputs[pvw]
        val cur = xf[inp.name] ?: Xf()
        PinnedSheet({ showAdjust = false }, "Adjust: ${inp.name}", pinned = {
            Monitor("ADJUST PREVIEW", Green, Modifier.fillMaxWidth(), { StreamScene(listOf(SGroup(listOfNotNull(layerOf(pvw)))), 0f) }, { tick.value }, null, cur, 0f, pvw !in inputs.indices)
        }) {
            Adj("Width", cur.w, 0.1f..3f) { xf[inp.name] = cur.copy(w = it) }
            Adj("Height", cur.h, 0.1f..3f) { xf[inp.name] = cur.copy(h = it) }
            Adj("Move left / right", cur.x, -1f..1f) { xf[inp.name] = cur.copy(x = it) }
            Adj("Move up / down", cur.y, -1f..1f) { xf[inp.name] = cur.copy(y = it) }
            if (inp.type == "Image") {
                Text("Logo position", color = Muted, fontSize = 11.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Chip("Top left", false) { xf[inp.name] = cur.copy(w = 0.22f, h = 0.22f, x = -0.36f, y = -0.35f) }
                    Chip("Top right", false) { xf[inp.name] = cur.copy(w = 0.22f, h = 0.22f, x = 0.36f, y = -0.35f) }
                    Chip("Bottom left", false) { xf[inp.name] = cur.copy(w = 0.22f, h = 0.22f, x = -0.36f, y = 0.35f) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Chip("Bottom right", false) { xf[inp.name] = cur.copy(w = 0.22f, h = 0.22f, x = 0.36f, y = 0.35f) }
                    Chip("Full screen", false) { xf[inp.name] = cur.copy(w = 1f, h = 1f, x = 0f, y = 0f) }
                }
            }
            if (inp.type == "Camera" && inp.host.startsWith("local")) {
                GlLabel("Camera on this phone")
                Seg(listOf("Back", "Front"), if (camFront[inp.name] == true) "Front" else "Back") { v ->
                    if ((v == "Front") != (camFront[inp.name] == true)) flipLocal(inp.name)
                }
                val mirrored = adjMap[inp.name]?.flipH == true
                Chip(if (mirrored) "MIRROR VIEW: ON (like a mirror)" else "MIRROR VIEW: OFF (as viewers see you)", mirrored) {
                    adjMap[inp.name] = (adjMap[inp.name] ?: ColorAdj()).copy(flipH = !mirrored)
                }
            }
            if (inp.type == "Titles") BBtn("OPEN GRAPHIC EDITOR", Blue, Modifier.fillMaxWidth()) { showAdjust = false; openGfx(inp.name) }
            if (inp.type != "Camera") Chip(if (overlay[inp.name] == true) "Overlay is ON (tap to hide)" else "Show on Output as overlay", overlay[inp.name] == true) { toggleOverlay(inp.name) }
            BBtn("RESET", Surf2, Modifier.fillMaxWidth()) { xf[inp.name] = Xf(text = cur.text, text2 = cur.text2, style = cur.style, accent = cur.accent, tpl = cur.tpl, font = cur.font, bg = cur.bg, bgA = cur.bgA) }
            BBtn("REMOVE INPUT", Red, Modifier.fillMaxWidth()) { showAdjust = false; removeInput(pvw) }
        }
    }
    if (tPickGroup.isNotEmpty()) TransitionPicker(tPickGroup, tStyle[tPickGroup] ?: 0, Biz.freeTransitionStyles(),
        { i -> tStyle[tPickGroup] = i; tPickGroup = "" },
        { tPickGroup = ""; upgradeMsg = "More transition styles are part of MI MIX PRO."; showUpgrade = true }) { tPickGroup = "" }
    if (showPicture) PictureSheet(inputs.filter { it.type != "Audio" && it.type != "Titles" }.map { it.name }, inputs.getOrNull(pvw)?.name ?: "", adjMap,
        { showPicture = false; upgradeMsg = "Advanced colour tools are part of MI MIX PRO."; showUpgrade = true }, { showPicture = false }) { selName ->
        val idx = inputs.indexOfFirst { it.name == selName }
        val inp = inputs.getOrNull(idx)
        Monitor("PICTURE", Green, Modifier.fillMaxWidth(), { StreamScene(listOf(SGroup(listOfNotNull(if (idx >= 0) layerOf(idx) else null))), 0f) }, { tick.value },
            inp?.takeIf { it.type == "Video" }, inp?.let { xf[it.name] } ?: Xf(), 0f, inp == null)
    }
    if (showRecSettings) RecSettingsSheet({ showRecSettings = false }) { showRecSettings = false; upgradeMsg = "Choosing recording quality is part of MI MIX PRO."; showUpgrade = true }
    val lockAudio: () -> Unit = { showAudio = false; upgradeMsg = "Audio studio (equalizer and pan) is part of MI MIX PRO."; showUpgrade = true }
    if (showAudio) Sheet({ showAudio = false }, "Audio Mixer") {
        var selCh by remember { mutableStateOf("main") }
        val chs = ArrayList<MixCh>()
        if (micDevId != -2) chs.add(MixCh("main", "MIC", { lv("main") * eff("main") }, vols["main"] ?: 0.8f, mutes["main"] == true, nrMap["main"] ?: 1))
        inputs.forEach { c ->
            if (c.type == "Camera" && aclients.containsKey(c.name)) chs.add(MixCh(c.name, c.name, { lv(c.name) }, vols[c.name] ?: 0.8f, mutes[c.name] == true, nrMap[c.name] ?: 1))
            if (c.type == "Video" || c.type == "Audio") chs.add(MixCh(c.name, c.name, { lv(c.name) * eff(c.name) }, vols[c.name] ?: 0.8f, mutes[c.name] == true, null))
        }
        val masterCh = MixCh("master", "MASTER", { masterLevel() }, master, masterMute, null)
        MixerConsole(chs, masterCh, selCh, { selCh = it },
            { id, v -> if (id == "master") master = v else vols[id] = v; refreshAudio() },
            { id -> if (id == "master") masterMute = !masterMute else mutes[id] = mutes[id] != true; refreshAudio() })
        chs.firstOrNull { it.id == selCh }?.let { sel -> ChannelDetail(sel, { n -> nrMap[sel.id] = n; applyNr(sel.id) }, lockAudio) }
        Text("INPUT SOURCE", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Chip("Off", micDevId == -2) { micDevId = -2 }
            Chip("Phone Mic", micDevId == -1) { micDevId = -1 }
            devs.forEach { d ->
                Chip(d.productName.toString(), micDevId == d.id) {
                    if (d.type != android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET && Biz.locked("usb_audio_enabled")) { showAudio = false; upgradeMsg = "USB sound card and mixer input is part of MI MIX PRO."; showUpgrade = true }
                    else micDevId = d.id
                }
            }
        }
        if (micDevId != -2) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Input gain", color = Muted, fontSize = 11.sp, modifier = Modifier.padding(end = 2.dp))
                listOf(0, 6, 12, 18).forEach { db -> Chip(if (db == 0) "0 dB" else "+$db dB", micGainDb == db) { micGainDb = db; meter.inputGain = Math.pow(10.0, db / 20.0).toFloat() } }
            }
        }
        if (micDevId >= 0) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Chip("Auto / mono", micChannel == 0) { micChannel = 0 }
                Chip("Channel 1", micChannel == 1) { micChannel = 1 }
                Chip("Channel 2", micChannel == 2) { micChannel = 2 }
                Chip("1 + 2 mixed", micChannel == 3) { micChannel = 3 }
            }
        }
        MixerGlobal()
        Text("MONITOR", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Headphones", color = Color.White, fontSize = 13.sp, modifier = Modifier.weight(1f))
            Chip(if (headphoneMonitorEnabled) "ON" else "OFF", headphoneMonitorEnabled) { headphoneMonitorEnabled = !headphoneMonitorEnabled }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Phone speaker", color = Color.White, fontSize = 13.sp, modifier = Modifier.weight(1f))
            Chip(if (monitorSpeaker) "ON" else "OFF", monitorSpeaker) { monitorSpeaker = !monitorSpeaker }
        }
        if (headphoneMonitorMessage.isNotBlank()) Text(headphoneMonitorMessage, color = Muted, fontSize = 11.sp)
    }
    if (showEnd) Sheet({ showEnd = false }, "End live stream?") {
        BBtn("END LIVE", Red, Modifier.fillMaxWidth()) { stopLive(); showEnd = false }
        BBtn("KEEP STREAMING", Surf2, Modifier.fillMaxWidth()) { showEnd = false }
    }
    if (showStream) Sheet({ showStream = false }, "Go Live") {
        val outputOk = pgm in inputs.indices
        val audioOk = micDevId == -2 || micOk
        val ready = key.isNotBlank() && url.isNotBlank() && outputOk && audioOk
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.clip(RoundedCornerShape(20.dp)).background(if (ready) Green else Color(0xFFB45309)).padding(horizontal = 12.dp, vertical = 5.dp)) {
                Text(if (ready) "READY TO GO LIVE" else "SETUP NEEDED", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.weight(1f))
            Text("$res \u00B7 $fps fps \u00B7 $bitrate kbps", color = Muted, fontSize = 11.sp)
        }
        Monitor("OUTPUT", Red, Modifier.fillMaxWidth(), { sceneNow() }, { tick.value }, outVideo, outVideo?.let { xf[it.name] } ?: Xf(), 0f, !outputOk)
        if (!outputOk && pvw in inputs.indices) BBtn("SEND PREVIEW TO OUTPUT", Color(0xFF8B5CF6), Modifier.fillMaxWidth()) { val t = pvw; pvw = pgm; pgm = t }

        GlSection("1  \u00B7  DESTINATION") {
            Seg(listOf("YouTube", "Facebook", "Custom"), platform) { p ->
                platform = p
                url = when (p) {
                    "YouTube" -> "rtmps://a.rtmps.youtube.com:443/live2"
                    "Facebook" -> "rtmps://live-api-s.facebook.com:443/rtmp/"
                    else -> ""
                }
            }
            OutlinedTextField(url, { url = it }, label = { Text("Server URL") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(key, { key = it }, label = { Text("Stream key (paste)") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
        }

        GlSection("2  \u00B7  QUALITY") {
            GlLabel("Resolution")
            Seg(listOf("360p", "480p", "720p"), res) { res = it }
            Seg(listOf("1080p", "1440p", "4K"), res, label = { (if (it == "4K") "4K (2160p)" else it) + (if (Biz.aboveHdLocked()) " PRO" else "") }) {
                if (Biz.aboveHdLocked()) { upgradeMsg = "Streaming above HD (720p) is part of MI MIX PRO."; showUpgrade = true } else res = it
            }
            GlLabel("Frame rate (fps)")
            Seg(listOf("15", "20", "24", "25"), fps) { fps = it }
            Seg(listOf("30", "50", "60"), fps, label = { if (it != "30" && Biz.aboveHdLocked()) "$it PRO" else it }) {
                if (it != "30" && Biz.aboveHdLocked()) { upgradeMsg = "Frame rates above 30 fps are part of MI MIX PRO."; showUpgrade = true } else fps = it
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    GlLabel("Bitrate")
                    Text("$bitrate kbps", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
                Chip("AUTO ${recommendedBitrateKbps(res, fps, platform)}", false) {
                    bitrate = recommendedBitrateKbps(res, fps, platform).toString()
                }
            }
            OutlinedTextField(bitrate, { v -> bitrate = v.filter { it.isDigit() }.take(6) }, label = { Text("Type any bitrate (kbps)") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("800", "1500", "2500", "3500", "4500", "6000", "9000", "13000", "20000", "34000").forEach { b -> Chip(b, bitrate == b) { bitrate = b } }
            }
            GlLabel("Picture engine")
            Seg(listOf("gpu", "safe"), gfx, label = { if (it == "gpu") "Fast (GPU)" else "Safe mode" }) { gfx = it }
            val pm = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
            if (!pm.isIgnoringBatteryOptimizations(ctx.packageName)) ToggleRow("Allow background running (recommended)", false) {
                try { ctx.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + ctx.packageName))) } catch (e: Exception) { }
            }
        }

        GlSection("3  \u00B7  READY CHECK") {
            listOf(key.isNotBlank() to "Stream key entered", url.isNotBlank() to "Server URL set", outputOk to "Something is on Output", audioOk to "Audio input ready").forEach { (ok, t) ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (ok) "\u2713" else "\u2717", color = if (ok) Green else Muted, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(16.dp))
                    Text(t, color = if (ok) Green else Muted, fontSize = 13.sp)
                }
            }
        }
        if (streamState.startsWith("ERROR")) Text(streamState, color = Red, fontSize = 12.sp)
        BBtn(if (key.isBlank()) "PASTE STREAM KEY" else "GO LIVE", if (key.isBlank()) Surf2 else Red, Modifier.fillMaxWidth()) { if (key.isNotBlank()) { startLive(); showStream = false } }
    }
}

@Composable
fun VideoLayer(uri: String, volume: Float) {
    val ctx = LocalContext.current
    val player = remember { MediaPlayer() }
    var ratio by remember { mutableStateOf(16f / 9f) }
    DisposableEffect(Unit) { onDispose { try { player.release() } catch (e: Exception) { } } }
    LaunchedEffect(volume) { try { player.setVolume(volume, volume) } catch (e: Exception) { } }
    val fit = if (ratio < 16f / 9f) Modifier.fillMaxHeight() else Modifier.fillMaxWidth()
    AndroidView(modifier = fit.aspectRatio(ratio), factory = { c ->
        TextureView(c).apply {
            surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                    try {
                        player.setDataSource(ctx, Uri.parse(uri))
                        player.setSurface(Surface(st))
                        player.isLooping = true
                        player.setVolume(volume, volume)
                        player.setOnVideoSizeChangedListener { _, vw, vh -> if (vh > 0) ratio = vw.toFloat() / vh }
                        player.setOnPreparedListener { it.start() }
                        player.prepareAsync()
                    } catch (e: Exception) { }
                }
                override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) { }
                override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean = true
                override fun onSurfaceTextureUpdated(st: SurfaceTexture) { }
            }
        }
    })
}

/** Paints with the same SceneDrawer the stream uses, so the monitors show exactly what viewers see. */
@Composable
fun Monitor(label: String, accent: Color, modifier: Modifier, scene: () -> StreamScene, tick: () -> Long, video: Input?, videoXf: Xf, vol: Float, empty: Boolean) {
    val drawer = remember { SceneDrawer() }
    Box(modifier.aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp)).background(Color(0xFF05080D)).border(2.dp, accent, RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            tick()
            drawIntoCanvas { c -> drawer.draw(c.nativeCanvas, size.width.toInt(), size.height.toInt(), scene(), false) }
        }
        if (empty) Text("No input", color = Muted, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        Text(label, color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.align(Alignment.TopStart).padding(6.dp).background(accent, RoundedCornerShape(4.dp)).padding(horizontal = 5.dp, vertical = 1.dp))
    }
}

@Composable
fun Thumb(frame: () -> ImageBitmap?) {
    val f = frame()
    if (f != null) Image(bitmap = f, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
}

@Composable
fun AddCard(emoji: String, label: String, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.heightIn(min = 88.dp).clip(RoundedCornerShape(14.dp))
        .background(Brush.verticalGradient(listOf(Color(0xFF1C2A40), Color(0xFF121C2B))))
        .border(1.dp, Color(0xFF293B55), RoundedCornerShape(14.dp))
        .clickable(onClick = onClick).padding(horizontal = 6.dp, vertical = 13.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Text(emoji, color = Color(0xFF78B7FF), fontSize = 27.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(7.dp))
        Text(label, color = Color(0xFFF2F6FC), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, maxLines = 2)
    }
}

/** Segmented audio meter with peak hold. Reads the level only while drawing, so it never recomposes the screen. */
@Composable
fun Meter(level: () -> Float) {
    val peak = remember { floatArrayOf(0f) }
    Canvas(Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(3.dp)).background(Color(0xFF0B1220))) {
        val l = level().coerceIn(0f, 1f)
        peak[0] = maxOf(l, peak[0] - 0.012f)
        val n = 28; val gap = 2f; val w = (size.width - gap * (n - 1)) / n
        for (i in 0 until n) {
            val hi = (i + 1) / n.toFloat(); val lo = i / n.toFloat()
            val col = when { hi > 0.88f -> Red; hi > 0.68f -> Color(0xFFFACC15); else -> Green }
            val lit = hi <= l + 0.001f || (peak[0] > lo && peak[0] <= hi)
            drawRect(if (lit) col else Color(0xFF1E2B40), Offset(i * (w + gap), 0f), Size(w, size.height))
        }
    }
}

@Composable
fun Strip(label: String, level: (() -> Float)?, vol: Float, muted: Boolean, onLabel: String, nr: Int?, onNr: (Int) -> Unit, onVol: (Float) -> Unit, onMute: () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Surf2).padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text(if (muted) "MUTED" else onLabel, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(if (muted) Red else Green).clickable { onMute() }.padding(horizontal = 10.dp, vertical = 4.dp))
        }
        if (level != null) Meter(level)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Slider(vol, onVol, Modifier.weight(1f))
            Text("${(vol * 100).toInt()}%", color = Muted, fontSize = 11.sp)
        }
        if (nr != null) Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Noise reduction", color = Muted, fontSize = 11.sp)
            listOf("Off", "On", "Strong").forEachIndexed { i, t -> Chip(t, nr == i) { onNr(i) } }
        }
    }
}

@Composable
fun Adj(label: String, v: Float, r: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Column {
        Text("$label   ${"%.2f".format(v)}", color = Muted, fontSize = 11.sp)
        Slider(v, onChange, valueRange = r)
    }
}

@Composable
fun TBtn(text: String, color: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(modifier.height(34.dp).clip(RoundedCornerShape(6.dp)).background(color).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Text(text, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
    }
}

@Composable
fun BBtn(text: String, color: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(modifier.height(46.dp).clip(RoundedCornerShape(10.dp)).background(color).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Text(text, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false, overflow = TextOverflow.Clip)
    }
}

@Composable
private fun TplCard(t: Tpl, selected: Boolean, onClick: () -> Unit) {
    Column(
        Modifier.width(92.dp).clip(RoundedCornerShape(10.dp)).background(if (selected) Blue.copy(alpha = 0.22f) else Surf2)
            .border(2.dp, if (selected) Blue else Color.Transparent, RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(Modifier.fillMaxWidth().height(30.dp).clip(RoundedCornerShape(6.dp)).background(Color(t.bg).copy(alpha = 0.9f))) {
            Box(Modifier.align(Alignment.CenterStart).width(6.dp).fillMaxHeight().background(Color(t.accent)))
            Text(if (t.style == "sticker") t.sample else "Aa", color = Color(t.color), fontSize = if (t.style == "sticker") 16.sp else 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.Center), maxLines = 1)
        }
        Text(t.label, color = if (selected) Color.White else Muted, fontSize = 11.sp, maxLines = 1)
    }
}

@Composable
private fun ColorRow(selected: Long, colors: List<Long>, onPick: (Long) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        colors.forEach { c ->
            Box(Modifier.size(32.dp).clip(CircleShape).background(Color(c))
                .border(2.dp, if (selected == c) Color.White else Muted.copy(alpha = 0.4f), CircleShape).clickable { onPick(c) })
        }
    }
}

@Composable
private fun GlSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Bg.copy(alpha = 0.55f)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(title, color = Blue, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        content()
    }
}

@Composable
private fun GlLabel(text: String) {
    Text(text, color = Muted, fontSize = 11.sp)
}

/** Equal-width segmented selector so every option lines up and fills the row. */
@Composable
private fun Seg(options: List<String>, selected: String, label: (String) -> String = { it }, onSelect: (String) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { o ->
            val on = o == selected
            Box(
                Modifier.weight(1f).height(38.dp).clip(RoundedCornerShape(10.dp))
                    .background(if (on) Blue else Surf2).clickable { onSelect(o) },
                contentAlignment = Alignment.Center
            ) {
                Text(label(o), color = if (on) Color.White else Muted, fontSize = 12.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal, textAlign = TextAlign.Center, maxLines = 1)
            }
        }
    }
}

@Composable
private fun ToggleRow(text: String, on: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Surf2).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text, color = Color.White, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Text(if (on) "ON" else "OFF", color = if (on) Green else Muted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun Chip(text: String, on: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(modifier.clip(RoundedCornerShape(20.dp)).background(if (on) Blue else Surf2).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 6.dp), contentAlignment = Alignment.Center) {
        Text(text, color = if (on) Color.White else Muted, fontSize = 12.sp, maxLines = 1, softWrap = false)
    }
}

@Composable
fun PinnedSheet(onDismiss: () -> Unit, title: String, pinned: @Composable ColumnScope.() -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val cfg = LocalConfiguration.current
    val maxH = (cfg.screenHeightDp * 0.92f).dp
    val side = cfg.screenWidthDp > cfg.screenHeightDp
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxWidth().padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
            Column(Modifier.widthIn(max = if (side) 780.dp else 560.dp).fillMaxWidth().heightIn(max = maxH).clip(RoundedCornerShape(16.dp)).background(Surf).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                if (side) {
                    Row(Modifier.fillMaxWidth().weight(1f, fill = false), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) { pinned() }
                        Column(Modifier.weight(1.1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) { content() }
                    }
                } else {
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) { pinned() }
                    Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) { content() }
                }
            }
        }
    }
}

@Composable
fun Sheet(onDismiss: () -> Unit, title: String, content: @Composable ColumnScope.() -> Unit) {
    val maxH = (LocalConfiguration.current.screenHeightDp * 0.92f).dp
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
        Box(Modifier.fillMaxWidth().padding(horizontal = if (isLandscape) 18.dp else 10.dp), contentAlignment = Alignment.Center) {
            Column(Modifier.widthIn(max = if (isLandscape) 900.dp else 560.dp).fillMaxWidth().heightIn(max = maxH).clip(RoundedCornerShape(16.dp)).background(Surf).padding(16.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                content()
            }
        }
    }
}
