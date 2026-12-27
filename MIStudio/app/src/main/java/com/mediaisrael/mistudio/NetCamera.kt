package com.mediaisrael.mistudio

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat

/**
 * Different Wi-Fi mode of "MI MIX Camera": this phone becomes a camera for a studio phone that is on another network.
 * It opens the same camera page as the Web Camera (same look, same controls) inside the app and pairs with the
 * 6 digit code that the studio phone shows. The studio side is identical to the Web Camera.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun InternetCamera(onBack: () -> Unit) {
    BackHandler { onBack() }
    val ctx = LocalContext.current
    fun has(p: String) = ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED
    var camOk by remember { mutableStateOf(has(Manifest.permission.CAMERA)) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { camOk = it || has(Manifest.permission.CAMERA) }
    LaunchedEffect(Unit) { if (!camOk) launcher.launch(Manifest.permission.CAMERA) }
    var code by remember { mutableStateOf("") }
    var started by remember { mutableStateOf(false) }
    val wvRef = remember { arrayOfNulls<WebView>(1) }
    LocalView.current.keepScreenOn = true

    DisposableEffect(started) {
        val s = started
        if (s) LiveService.start(ctx, "camera")
        onDispose { if (s) LiveService.stop(ctx) }
    }
    DisposableEffect(Unit) { onDispose { try { wvRef[0]?.destroy() } catch (_: Exception) { } } }

    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF0E1C38), Color(0xFF070B12))))) {
        if (!started) {
            Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Image(painterResource(R.drawable.ic_logo), contentDescription = null, modifier = Modifier.size(84.dp).clip(RoundedCornerShape(20.dp)))
                Spacer(Modifier.height(12.dp))
                Text("MI MIX Camera", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
                Text("DIFFERENT WI-FI", color = Color(0xFFF59E0B), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(14.dp))
                Text("On the studio phone open + INPUT, then MI MIX Camera, then DIFFERENT WI-FI. Type the 6 digit code here.",
                    color = Color(0xFF8B97A8), fontSize = 12.sp, textAlign = TextAlign.Center)
                Spacer(Modifier.height(18.dp))
                BasicTextField(
                    value = code, onValueChange = { code = it.filter { ch -> ch.isDigit() }.take(6) },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    textStyle = TextStyle(color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, letterSpacing = 8.sp),
                    cursorBrush = SolidColor(Color.White),
                    modifier = Modifier.width(250.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xFF0F1626))
                        .border(1.dp, Color(0xFF22304A), RoundedCornerShape(14.dp)).padding(14.dp)
                )
                Spacer(Modifier.height(14.dp))
                val ready = camOk && code.length >= 4
                Box(Modifier.width(250.dp).height(48.dp).clip(RoundedCornerShape(12.dp))
                    .background(if (ready) Brush.horizontalGradient(listOf(Color(0xFF8B5CF6), Color(0xFFF59E0B))) else Brush.horizontalGradient(listOf(Color(0xFF161F33), Color(0xFF161F33))))
                    .clickable(enabled = ready) { started = true }, contentAlignment = Alignment.Center) {
                    Text("CONNECT", color = if (ready) Color.White else Color(0xFF8B97A8), fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                }
                if (!camOk) { Spacer(Modifier.height(10.dp)); Text("Allow the camera permission to continue.", color = Color(0xFFFCA5A5), fontSize = 12.sp) }
                Spacer(Modifier.height(14.dp))
                Text("BACK", color = Color(0xFF8B97A8), fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { onBack() }.padding(10.dp))
            }
        } else {
            AndroidView(modifier = Modifier.fillMaxSize(), factory = { c ->
                WebView(c).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.mediaPlaybackRequiresUserGesture = false
                    setBackgroundColor(android.graphics.Color.parseColor("#070B12"))
                    webViewClient = WebViewClient()
                    webChromeClient = object : WebChromeClient() {
                        override fun onPermissionRequest(request: PermissionRequest) {
                            // Only the MI MIX camera page may use the camera.
                            if (request.origin.toString().startsWith(CamLink.PAGE_URL)) request.grant(request.resources) else request.deny()
                        }
                    }
                    wvRef[0] = this
                    loadUrl(CamLink.PAGE_URL.trimEnd('/') + "/?c=" + code)
                }
            })
        }
    }
}
