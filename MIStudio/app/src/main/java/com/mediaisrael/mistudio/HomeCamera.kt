package com.mediaisrael.mistudio

import android.Manifest
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.os.Build
import android.util.Size
import android.view.Surface
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import java.util.concurrent.Executors
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.delay

/* ---------- MI MIX shared look for Home + Camera Mode ---------- */

private val HcNavy = Color(0xFF0E1C38)
private val HcInk = Color(0xFF070B12)
private val HcCard = Color(0xFF0F1626)
private val HcCard2 = Color(0xFF161F33)
private val HcLine = Color(0xFF22304A)
private val HcDim = Color(0xFF8B97A8)
private val HcPurple = Color(0xFF8B5CF6)
private val HcOrange = Color(0xFFF59E0B)
private val HcBlue = Color(0xFF3B82F6)
private val HcGreen = Color(0xFF10B981)
private val HcRed = Color(0xFFE11D48)

/** Small line icons drawn with Canvas so no icon library is needed. */
@Composable
private fun Ico(kind: String, color: Color, size: Dp = 22.dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val sw = w * 0.09f
        val st = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        when (kind) {
            "studio" -> {
                drawRoundRect(color, Offset(w * 0.08f, h * 0.16f), androidx.compose.ui.geometry.Size(w * 0.84f, h * 0.56f), CornerRadius(w * 0.1f), style = st)
                val p = Path().apply { moveTo(w * 0.43f, h * 0.30f); lineTo(w * 0.43f, h * 0.58f); lineTo(w * 0.65f, h * 0.44f); close() }
                drawPath(p, color)
                drawLine(color, Offset(w * 0.3f, h * 0.86f), Offset(w * 0.7f, h * 0.86f), sw, StrokeCap.Round)
            }
            "play" -> {
                drawCircle(color, w * 0.42f, Offset(w * 0.5f, h * 0.5f), style = st)
                val p = Path().apply { moveTo(w * 0.42f, h * 0.33f); lineTo(w * 0.42f, h * 0.67f); lineTo(w * 0.70f, h * 0.5f); close() }
                drawPath(p, color)
            }
            "folder" -> {
                val p = Path().apply {
                    moveTo(w * 0.08f, h * 0.28f); lineTo(w * 0.38f, h * 0.28f); lineTo(w * 0.48f, h * 0.40f)
                    lineTo(w * 0.92f, h * 0.40f); lineTo(w * 0.92f, h * 0.80f); lineTo(w * 0.08f, h * 0.80f); close()
                }
                drawPath(p, color, style = st)
            }
            "camera" -> {
                drawRoundRect(color, Offset(w * 0.08f, h * 0.28f), androidx.compose.ui.geometry.Size(w * 0.84f, h * 0.56f), CornerRadius(w * 0.1f), style = st)
                drawCircle(color, w * 0.17f, Offset(w * 0.5f, h * 0.56f), style = st)
                drawLine(color, Offset(w * 0.32f, h * 0.18f), Offset(w * 0.48f, h * 0.18f), sw, StrokeCap.Round)
            }
            "wifi" -> {
                for (i in 1..3) {
                    val r = w * 0.16f * i
                    drawArc(color, 225f, 90f, false, Offset(w / 2f - r, h * 0.80f - r), androidx.compose.ui.geometry.Size(2f * r, 2f * r), style = st)
                }
                drawCircle(color, sw * 0.8f, Offset(w / 2f, h * 0.80f))
            }
            "home" -> {
                val p = Path().apply {
                    moveTo(w * 0.1f, h * 0.48f); lineTo(w * 0.5f, h * 0.14f); lineTo(w * 0.9f, h * 0.48f)
                    moveTo(w * 0.2f, h * 0.42f); lineTo(w * 0.2f, h * 0.84f); lineTo(w * 0.8f, h * 0.84f); lineTo(w * 0.8f, h * 0.42f)
                }
                drawPath(p, color, style = st)
            }
            "menu" -> {
                for (i in 0..2) {
                    drawLine(color, Offset(w * 0.15f, h * (0.28f + 0.22f * i)), Offset(w * 0.85f, h * (0.28f + 0.22f * i)), sw, StrokeCap.Round)
                }
            }
            "full" -> {
                val a = w * 0.18f; val b = w * 0.82f; val l = w * 0.26f
                drawLine(color, Offset(a, a), Offset(a + l, a), sw, StrokeCap.Round); drawLine(color, Offset(a, a), Offset(a, a + l), sw, StrokeCap.Round)
                drawLine(color, Offset(b, a), Offset(b - l, a), sw, StrokeCap.Round); drawLine(color, Offset(b, a), Offset(b, a + l), sw, StrokeCap.Round)
                drawLine(color, Offset(a, b), Offset(a + l, b), sw, StrokeCap.Round); drawLine(color, Offset(a, b), Offset(a, b - l), sw, StrokeCap.Round)
                drawLine(color, Offset(b, b), Offset(b - l, b), sw, StrokeCap.Round); drawLine(color, Offset(b, b), Offset(b, b - l), sw, StrokeCap.Round)
            }
            "flip" -> {
                val cx = w / 2f; val cy = h / 2f; val r = w * 0.34f; val s = w * 0.11f
                drawArc(color, 200f, 120f, false, Offset(cx - r, cy - r), androidx.compose.ui.geometry.Size(2f * r, 2f * r), style = st)
                drawArc(color, 20f, 120f, false, Offset(cx - r, cy - r), androidx.compose.ui.geometry.Size(2f * r, 2f * r), style = st)
                for (deg in floatArrayOf(320f, 140f)) {
                    val rad = Math.toRadians(deg.toDouble())
                    val px = cx + r * cos(rad).toFloat(); val py = cy + r * sin(rad).toFloat()
                    val tx = -sin(rad).toFloat(); val ty = cos(rad).toFloat()
                    val nx = cos(rad).toFloat(); val ny = sin(rad).toFloat()
                    val p = Path().apply {
                        moveTo(px + tx * s * 1.4f, py + ty * s * 1.4f)
                        lineTo(px + nx * s, py + ny * s)
                        lineTo(px - nx * s, py - ny * s)
                        close()
                    }
                    drawPath(p, color)
                }
            }
            "chev" -> {
                val p = Path().apply { moveTo(w * 0.36f, h * 0.20f); lineTo(w * 0.66f, h * 0.50f); lineTo(w * 0.36f, h * 0.80f) }
                drawPath(p, color, style = st)
            }
            else -> { }
        }
    }
}

@Composable
private fun NavCard(title: String, subtitle: String, accent: Color, accent2: Color, icon: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier.fillMaxWidth().height(72.dp).shadow(6.dp, shape, false).clip(shape)
            .background(Brush.horizontalGradient(listOf(accent.copy(alpha = 0.22f), accent2.copy(alpha = 0.10f), HcCard)))
            .border(1.dp, accent.copy(alpha = 0.5f), shape).clickable(onClick = onClick).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(accent.copy(alpha = 0.22f)), contentAlignment = Alignment.Center) {
            Ico(icon, accent, 24.dp)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, color = HcDim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Ico("chev", accent, 20.dp)
    }
}

@Composable
private fun HomeTile(title: String, icon: String, accent: Color, modifier: Modifier = Modifier, sub: String = "", onClick: () -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Column(modifier.height(148.dp).clip(shape).background(Brush.linearGradient(listOf(accent.copy(alpha = 0.34f), Color(0xFF101A2D))))
        .border(1.dp, accent.copy(alpha = 0.40f), shape).clickable(onClick = onClick).padding(18.dp),
        verticalArrangement = Arrangement.SpaceBetween) {
        Box(Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(accent.copy(alpha = 0.28f)), contentAlignment = Alignment.Center) {
            if (icon == "help") Text("?", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold) else Ico(icon, Color.White, 26.dp)
        }
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            if (sub.isNotEmpty()) Text(sub, color = HcDim, fontSize = 12.sp)
        }
    }
}

@Composable
private fun MenuRow(glyph: String, label: String, sub: String = "", accent: Color = Color.White, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0xFF182234)).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.size(36.dp).clip(RoundedCornerShape(11.dp)).background(accent.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
            Text(glyph, color = accent, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        }
        Column(Modifier.weight(1f)) {
            Text(label, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            if (sub.isNotEmpty()) Text(sub, color = HcDim, fontSize = 11.sp)
        }
        Text("\u203A", color = HcDim, fontSize = 20.sp)
    }
}

@Composable
private fun HeroCard(title: String, c1: Color, c2: Color, onClick: () -> Unit) {
    val shape = RoundedCornerShape(28.dp)
    Box(Modifier.fillMaxWidth().height(184.dp).clip(shape).background(Brush.linearGradient(listOf(c1, c2))).clickable(onClick = onClick).padding(horizontal = 26.dp, vertical = 22.dp)) {
        Column(Modifier.align(Alignment.CenterStart), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.ExtraBold)
            Text("Live production", color = Color(0xCCFFFFFF), fontSize = 14.sp)
        }
        Box(Modifier.align(Alignment.CenterEnd).size(76.dp).clip(CircleShape).background(Color(0x33FFFFFF)), contentAlignment = Alignment.Center) {
            Ico("studio", Color.White, 38.dp)
        }
    }
}

@Composable
fun Home(crash: String?, onDismissCrash: () -> Unit, last: ProjectStore.Info?, onOpenProject: (String) -> Unit, onPick: (String) -> Unit) {
    val ctx = LocalContext.current
    var showProjects by remember { mutableStateOf(false) }
    var showRecordings by remember { mutableStateOf(false) }
    var showHelp by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    var showAccount by remember { mutableStateOf(false) }
    var showOwner by remember { mutableStateOf(false) }
    val projectCount = remember(showProjects) { ProjectStore.list(ctx).count { it.count > 0 } }
    val version = remember { try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "" } catch (e: Exception) { "" } }
    BoxWithConstraints(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(HcNavy, HcInk)))) {
        val land = maxWidth > maxHeight
        val logo = if (maxHeight < 420.dp) 84.dp else if (land) 110.dp else 124.dp

        Canvas(Modifier.fillMaxSize()) {
            val w = this.size.width; val h = this.size.height
            val a = Path().apply { moveTo(0f, h * 0.90f); cubicTo(w * 0.30f, h * 0.80f, w * 0.55f, h * 1.02f, w, h * 0.88f) }
            drawPath(a, HcPurple.copy(alpha = 0.35f), style = Stroke(width = 3f, cap = StrokeCap.Round))
            val b = Path().apply { moveTo(0f, h * 0.95f); cubicTo(w * 0.35f, h * 0.88f, w * 0.60f, h * 1.05f, w, h * 0.94f) }
            drawPath(b, HcOrange.copy(alpha = 0.30f), style = Stroke(width = 3f, cap = StrokeCap.Round))
        }

        val crashBanner: @Composable ColumnScope.() -> Unit = {
            if (crash != null) {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0xFF3B0A14)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("The app closed unexpectedly last time", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Text(crash, color = Color(0xFFFCA5A5), fontSize = 10.sp)
                    SmallChip("Dismiss", false) { onDismissCrash() }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
        val brand: @Composable ColumnScope.() -> Unit = {
            Image(painterResource(R.drawable.ic_logo), contentDescription = null, modifier = Modifier.size(logo).clip(RoundedCornerShape(logo * 0.21f)))
            Spacer(Modifier.height(12.dp))
            Text("MI MIX", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
            Text("MOBILE BROADCAST PRODUCTION", color = HcDim, fontSize = 10.sp, letterSpacing = 1.sp)
        }
        val topBar: @Composable ColumnScope.() -> Unit = {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Image(painterResource(R.drawable.ic_logo), contentDescription = null, modifier = Modifier.size(58.dp).clip(RoundedCornerShape(16.dp)))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("MI MIX", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
                    Text("MOBILE BROADCAST PRODUCTION", color = HcDim, fontSize = 10.sp, letterSpacing = 1.sp)
                }
                Box(Modifier.size(50.dp).clip(CircleShape).background(HcPurple.copy(alpha = 0.35f)).border(1.dp, HcPurple, CircleShape).clickable { showMenu = true },
                    contentAlignment = Alignment.Center) {
                    val initial = if (BizSettings.configured && Biz.email.isNotEmpty()) Biz.email.first().uppercaseChar().toString() else "\u2630"
                    Text(initial, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        val actions: @Composable ColumnScope.() -> Unit = {
            HeroCard("Studio", HcBlue, HcPurple) { onPick("studio") }
            if (last != null) {
                Spacer(Modifier.height(16.dp))
                NavCard("Continue last session", "${last.count} inputs  \u2022  ${ProjectStore.fmt(last.savedAt)}", HcPurple, HcOrange, "play") { onOpenProject(last.id) }
            }
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                HomeTile("Projects", "folder", HcPurple, Modifier.weight(1f), if (projectCount > 0) "$projectCount saved" else "Saved sessions") { showProjects = true }
                HomeTile("Recordings", "play", HcOrange, Modifier.weight(1f), "Saved videos") { showRecordings = true }
            }
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                HomeTile("MI MIX Camera", "camera", HcBlue, Modifier.weight(1f), "Use this phone as a camera") { onPick("camera") }
                HomeTile("MI MIX Web Camera", "wifi", HcGreen, Modifier.weight(1f), "Any phone, no app needed") { onPick("iphone") }
            }
        }
        val footer: @Composable ColumnScope.() -> Unit = {
            Spacer(Modifier.height(18.dp))
            Text(if (version.isNotBlank()) "Version $version" else "MI MIX", color = HcDim, fontSize = 11.sp)
        }

        if (land) {
            Box(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(0.8f).fillMaxHeight(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) { brand() }
                Column(Modifier.weight(1.2f).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    crashBanner(); actions(); footer()
                }
            }
            Box(Modifier.align(Alignment.TopEnd).padding(16.dp).size(44.dp).clip(CircleShape).background(HcPurple.copy(alpha = 0.35f)).border(1.dp, HcPurple, CircleShape).clickable { showMenu = true },
                contentAlignment = Alignment.Center) {
                val initial = if (BizSettings.configured && Biz.email.isNotEmpty()) Biz.email.first().uppercaseChar().toString() else "\u2630"
                Text(initial, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            }
            }
        } else {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.Top, horizontalAlignment = Alignment.CenterHorizontally) {
                topBar()
                Spacer(Modifier.height(26.dp))
                crashBanner()
                actions()
                footer()
            }
        }
    }
    if (showProjects) Sheet({ showProjects = false }, "Saved projects") { ProjectsContent(ctx, "") { id -> showProjects = false; onOpenProject(id) } }
    if (showRecordings) Sheet({ showRecordings = false }, "Recordings") { RecordingsContent(ctx) { } }
    if (showHelp) HelpCenterSheet { showHelp = false }
    if (showMenu) Sheet({ showMenu = false }, if (BizSettings.configured && Biz.email.isNotEmpty()) Biz.email else "MI MIX") {
        MenuRow("\u2302", "Home", accent = HcBlue) { showMenu = false }
        MenuRow("?", "Help Center", accent = HcGreen) { showMenu = false; showHelp = true }
        MenuRow("\u25A4", "Projects", accent = HcPurple) { showMenu = false; showProjects = true }
        MenuRow("\u25B6", "Recordings", accent = HcOrange) { showMenu = false; showRecordings = true }
        if (BizSettings.configured) {
            MenuRow("\u2605", if (Biz.isPro) "MI MIX PRO" else "Go Pro", if (Biz.isPro) "Active until ${Biz.expiryLabel()}" else "", HcGreen) { showMenu = false; showAccount = true }
            if (Biz.isAdmin) MenuRow("\u2699", "Owner", accent = HcPurple) { showMenu = false; showOwner = true }
            if (Biz.email.isNotEmpty()) MenuRow("\u21AA", "Sign out", accent = Color(0xFFE11D48)) { showMenu = false; Biz.signOut() }
        }
        Text("Version $version", color = HcDim, fontSize = 11.sp)
    }
    if (showAccount) UpgradeSheet("") { showAccount = false }
    if (showOwner && Biz.isAdmin) OwnerSheet { showOwner = false }
}

/* ---------- Camera Mode ---------- */

@Composable
private fun RoundIcon(kind: String, onClick: () -> Unit) {
    Box(Modifier.size(34.dp).clip(CircleShape).background(Color(0x99000000)).border(1.dp, HcLine, CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Ico(kind, Color.White, 18.dp)
    }
}

@Composable
private fun CamCard(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(HcCard).border(1.dp, HcLine, RoundedCornerShape(14.dp)).padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) { content() }
}

@Composable
private fun StatusPill(on: Boolean) {
    val c = if (on) HcGreen else HcRed
    Box(Modifier.clip(RoundedCornerShape(10.dp)).background(c.copy(alpha = 0.18f)).border(1.dp, c.copy(alpha = 0.6f), RoundedCornerShape(10.dp)).padding(horizontal = 8.dp, vertical = 2.dp)) {
        Text(if (on) "ON" else "OFF", color = c, fontSize = 10.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun SelChip(text: String, on: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier.height(34.dp).clip(shape)
            .background(if (on) Brush.horizontalGradient(listOf(HcPurple, HcOrange)) else Brush.horizontalGradient(listOf(HcCard2, HcCard2)))
            .border(1.dp, if (on) Color.Transparent else HcLine, shape).clickable(onClick = onClick).padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = if (on) Color.White else HcDim, fontSize = 12.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal, maxLines = 1)
    }
}

@Composable
private fun BarButton(text: String, bg: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(modifier.height(38.dp).clip(RoundedCornerShape(10.dp)).background(bg).clickable(onClick = onClick).padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
        Text(text, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
fun CameraMode(onNet: () -> Unit = {}, onBack: () -> Unit) {
    BackHandler { onBack() }
    val ctx = LocalContext.current
    val act = ctx as ComponentActivity
    fun has(p: String) = ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED
    val owner = remember { KeepAliveOwner() }
    var camOk by remember { mutableStateOf(has(Manifest.permission.CAMERA)) }
    var micOk by remember { mutableStateOf(has(Manifest.permission.RECORD_AUDIO)) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        camOk = it[Manifest.permission.CAMERA] == true || has(Manifest.permission.CAMERA)
        micOk = it[Manifest.permission.RECORD_AUDIO] == true || has(Manifest.permission.RECORD_AUDIO)
    }
    LaunchedEffect(Unit) { if (!camOk || !micOk) launcher.launch(if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS) else arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)) }
    val server = remember { H264Server() }
    var preview by remember { mutableStateOf<ImageBitmap?>(null) }
    var quality by remember { mutableStateOf(1) }
    var showUpgrade by remember { mutableStateOf(false) }
    var upMsg by remember { mutableStateOf("") }
    val qualityEff = if (Biz.aboveHdLocked()) minOf(quality, 1) else quality
    var front by remember { mutableStateOf(false) }
    var stats by remember { mutableStateOf("") }
    var level by remember { mutableStateOf(0f) }
    var audioDev by remember { mutableStateOf(-1) }
    var connected by remember { mutableStateOf(0) }
    var autoRotate by remember { mutableStateOf(false) }
    var fullscreen by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    val devs = remember { usbInputs(ctx) }
    var ips by remember { mutableStateOf(localIps()) }
    LocalView.current.keepScreenOn = true
    BackHandler(enabled = fullscreen) { fullscreen = false }

    LaunchedEffect(Unit) { var t = 0; while (true) { connected = server.clientCount; if (t++ % 3 == 0) ips = localIps(); delay(1000) } }

    DisposableEffect(Unit) {
        onDispose { act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED; owner.destroy() }
    }
    DisposableEffect(autoRotate) {
        act.requestedOrientation = if (autoRotate) ActivityInfo.SCREEN_ORIENTATION_FULL_USER else ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        onDispose { }
    }
    DisposableEffect(camOk) {
        if (camOk) { server.start(); LiveService.start(ctx, "camera") }
        onDispose { server.stop(); LiveService.stop(ctx) }
    }
    DisposableEffect(micOk, audioDev) {
        val a = AudioServer(devs.firstOrNull { it.id == audioDev }, { level = it })
        if (micOk) a.start()
        onDispose { a.stop() }
    }
    DisposableEffect(camOk, qualityEff, front) {
        if (!camOk) return@DisposableEffect onDispose { }
        val opts = listOf(Triple(Size(640, 360), 1_200_000, 0), Triple(Size(1280, 720), 3_000_000, 0), Triple(Size(1920, 1080), 5_000_000, 0),
            Triple(Size(2560, 1440), 8_000_000, 0), Triple(Size(3840, 2160), 14_000_000, 0))
        val (target, bitrate, _) = opts[qualityEff]
        val exec = Executors.newSingleThreadExecutor()
        val future = ProcessCameraProvider.getInstance(ctx)
        var provider: ProcessCameraProvider? = null
        var enc: CamEncoder? = null
        future.addListener({
            val p = future.get(); provider = p
            val pv = Preview.Builder().setTargetResolution(target).build()
            pv.setSurfaceProvider(exec) { req ->
                val e = CamEncoder(req.resolution.width, req.resolution.height, bitrate, server) { stats = it }
                try {
                    e.start(); enc = e
                    req.setTransformationInfoListener(exec) { info -> e.rot = info.rotationDegrees }
                    req.provideSurface(e.surface, exec) { e.stop() }
                } catch (ex: Exception) { stats = "Encoder error: ${ex.message}"; req.willNotProvideSurface() }
            }
            var n = 0
            val an = ImageAnalysis.Builder().setTargetResolution(Size(1280, 720))
                .setTargetRotation(Surface.ROTATION_90)
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
            an.setAnalyzer(exec) { img ->
                try {
                    if (++n % 2 == 0) {
                        val pl = img.planes
                        val nv = buildNv21(img.width, img.height, pl[0].buffer, pl[0].rowStride, pl[1].buffer, pl[1].rowStride, pl[1].pixelStride, pl[2].buffer, pl[2].rowStride, pl[2].pixelStride)
                        nv21ToBitmap(nv, img.width, img.height, 60)?.let { preview = rotateBmp(it, img.imageInfo.rotationDegrees).asImageBitmap() }
                    }
                } finally { img.close() }
            }
            p.unbindAll()
            p.bindToLifecycle(owner, if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA, pv, an)
        }, ContextCompat.getMainExecutor(ctx))
        onDispose { provider?.unbindAll(); enc?.stop(); exec.shutdown() }
    }

    val previewBox: @Composable (Modifier) -> Unit = { m ->
        Box(m.clip(RoundedCornerShape(14.dp)).background(Color.Black).border(1.dp, HcLine, RoundedCornerShape(14.dp))) {
            val p = preview
            if (p != null) Image(bitmap = p, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
            else Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(if (camOk) "Starting camera\u2026" else "Allow camera permission", color = HcDim, fontSize = 13.sp)
            }
            val liveOn = connected > 0
            Row(
                Modifier.align(Alignment.TopStart).padding(10.dp).clip(RoundedCornerShape(10.dp)).background(Color(0x99000000)).padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(if (liveOn) HcRed else HcOrange))
                Spacer(Modifier.width(6.dp))
                Text(if (liveOn) "LIVE" else "READY", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
            Row(Modifier.align(Alignment.TopEnd).padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RoundIcon("flip") { front = !front }
                RoundIcon("full") { fullscreen = !fullscreen }
            }
        }
    }

    val header: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(R.drawable.ic_logo), contentDescription = null, modifier = Modifier.size(32.dp).clip(RoundedCornerShape(8.dp)))
            Spacer(Modifier.width(8.dp))
            Column {
                Text("MI MIX", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                Text("Mobile Broadcast Production", color = HcDim, fontSize = 9.sp, maxLines = 1)
            }
            Spacer(Modifier.weight(1f))
            Box(Modifier.clip(RoundedCornerShape(10.dp)).background(HcOrange.copy(alpha = 0.16f)).border(1.dp, HcOrange.copy(alpha = 0.6f), RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 4.dp)) {
                Text("CAMERA MODE", color = HcOrange, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            }
            Spacer(Modifier.width(8.dp))
            RoundIcon("home") { onBack() }
            Spacer(Modifier.width(6.dp))
            Box {
                RoundIcon("menu") { menuOpen = true }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(text = { Text(if (autoRotate) "Auto-rotate: ON" else "Auto-rotate: OFF") }, onClick = { autoRotate = !autoRotate; menuOpen = false })
                    DropdownMenuItem(text = { Text("Minimize (keeps running)") }, onClick = { menuOpen = false; act.moveTaskToBack(true) })
                }
            }
        }
    }

    if (showUpgrade) UpgradeSheet(upMsg) { showUpgrade = false }
    val panel: @Composable ColumnScope.() -> Unit = {
        val parts = stats.split("\u2022").map { it.trim() }
        val isErr = stats.startsWith("Encoder error")
        val targetRes = when (qualityEff) { 0 -> "640 \u00D7 360"; 2 -> "1920 \u00D7 1080"; 3 -> "2560 \u00D7 1440"; 4 -> "3840 \u00D7 2160"; else -> "1280 \u00D7 720" }
        CamCard {
            Text("DIFFERENT WI-FI OR MOBILE DATA?", color = HcDim, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            Text("If the studio phone is on another network, connect this phone with a code instead.", color = Color.White, fontSize = 11.sp)
            BarButton("CONNECT WITH A CODE", HcBlue, Modifier.fillMaxWidth()) { onNet() }
        }
        CamCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Ico("camera", HcOrange, 18.dp)
                Spacer(Modifier.width(6.dp))
                Text("VIDEO", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                StatusPill(camOk && !isErr)
            }
            if (isErr) Text(stats, color = Color(0xFFFCA5A5), fontSize = 11.sp)
            else if (!camOk) Text("Waiting for camera permission", color = HcDim, fontSize = 11.sp)
            else Text(
                (parts.getOrNull(0)?.replace("x", " \u00D7 ") ?: targetRes) + "  |  " + (parts.getOrNull(1)?.uppercase() ?: "\u2014 FPS") + "  |  " + (parts.getOrNull(2) ?: "\u2014 Mbps"),
                color = Color.White, fontSize = 12.sp, maxLines = 2
            )
        }
        CamCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(if (micOk) HcGreen else HcRed))
                Spacer(Modifier.width(8.dp))
                Text("AUDIO", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                StatusPill(micOk)
            }
            if (micOk) Meter({ level }) else Text("Allow microphone permission", color = HcDim, fontSize = 11.sp)
        }
        CamCard {
            Text("AUDIO SOURCE", color = HcDim, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SelChip("Phone Mic", audioDev == -1) { audioDev = -1 }
                devs.forEach { d -> SelChip(d.productName.toString(), audioDev == d.id) { audioDev = d.id } }
            }
        }
        CamCard {
            Text("VIDEO QUALITY", color = HcDim, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("360p", "720p", "1080p", "1440p", "4K").forEachIndexed { i, l ->
                    val lock = i >= 2 && Biz.aboveHdLocked()
                    SelChip(if (lock) "$l PRO" else l, qualityEff == i, Modifier.weight(1f)) {
                        if (lock) { upMsg = "Camera quality above HD (720p) is part of MI MIX PRO."; showUpgrade = true } else quality = i
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SelChip(if (front) "Front camera" else "Back camera", false, Modifier.weight(1f)) { front = !front }
            }
        }
    }

    val bottomBar: @Composable (Boolean) -> Unit = { land ->
        val linked = connected > 0
        val info: @Composable RowScope.() -> Unit = {
            Ico("wifi", if (linked) HcGreen else HcOrange, 22.dp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(ips, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(7.dp).clip(CircleShape).background(if (linked) HcGreen else HcOrange))
                    Spacer(Modifier.width(5.dp))
                    Text(if (linked) "Studio phone connected" else "Waiting for Studio phone", color = if (linked) HcGreen else HcDim, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(HcCard).border(1.dp, HcLine, RoundedCornerShape(14.dp)).padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (land) Row(verticalAlignment = Alignment.CenterVertically) {
                info()
                Spacer(Modifier.width(8.dp))
                BarButton("MINIMIZE", HcCard2) { act.moveTaskToBack(true) }
                Spacer(Modifier.width(8.dp))
                BarButton("STOP CAMERA", HcRed) { onBack() }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) { info() }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BarButton("MINIMIZE", HcCard2, Modifier.weight(1f)) { act.moveTaskToBack(true) }
                    BarButton("STOP CAMERA", HcRed, Modifier.weight(1f)) { onBack() }
                }
            }
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(HcNavy, HcInk)))) {
        val land = maxWidth > maxHeight
        if (fullscreen) {
            previewBox(Modifier.fillMaxSize())
        } else {
            Column(Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                header()
                if (land) {
                    Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        previewBox(Modifier.weight(0.66f).fillMaxHeight())
                        Column(Modifier.weight(0.34f).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) { panel() }
                    }
                } else {
                    previewBox(Modifier.fillMaxWidth().aspectRatio(16f / 9f))
                    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) { panel() }
                }
                bottomBar(land)
            }
        }
    }
}
