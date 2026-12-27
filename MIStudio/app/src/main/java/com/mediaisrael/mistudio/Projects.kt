package com.mediaisrael.mistudio

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** A lifecycle that stays STARTED so cameras keep running while the app is minimized. */
class KeepAliveOwner : LifecycleOwner {
    private val reg = LifecycleRegistry(this)
    init { reg.currentState = Lifecycle.State.STARTED }
    override val lifecycle: Lifecycle get() = reg
    fun destroy() { reg.currentState = Lifecycle.State.DESTROYED }
}

/** Saved work lives in the app's private storage, so it is still there after the app is closed. */
object ProjectStore {
    class Info(val id: String, val name: String, val savedAt: Long, val count: Int)

    private fun dir(ctx: Context): File = File(ctx.filesDir, "projects").apply { mkdirs() }
    private fun mediaDir(ctx: Context): File = File(ctx.filesDir, "media").apply { mkdirs() }
    private fun fileOf(ctx: Context, id: String): File = File(dir(ctx), id.replace(Regex("[^A-Za-z0-9_-]"), "_") + ".json")

    fun save(ctx: Context, id: String, j: JSONObject) { try { fileOf(ctx, id).writeText(j.toString()) } catch (e: Exception) { } }
    fun load(ctx: Context, id: String): JSONObject? = try { fileOf(ctx, id).takeIf { it.exists() }?.readText()?.let { JSONObject(it) } } catch (e: Exception) { null }
    fun delete(ctx: Context, id: String) { try { fileOf(ctx, id).delete() } catch (e: Exception) { } }

    fun list(ctx: Context): List<Info> =
        (dir(ctx).listFiles() ?: emptyArray()).mapNotNull { f ->
            try {
                val j = JSONObject(f.readText())
                Info(f.name.removeSuffix(".json"), j.optString("name").ifBlank { "Auto-saved session" }, j.optLong("savedAt", f.lastModified()), j.optJSONArray("inputs")?.length() ?: 0)
            } catch (e: Exception) { null }
        }.sortedByDescending { it.savedAt }

    fun latest(ctx: Context): Info? = list(ctx).firstOrNull { it.count > 0 }
    fun fmt(ms: Long): String = SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault()).format(Date(ms))

    fun saveBitmap(ctx: Context, bmp: Bitmap): String? = try {
        val f = File(mediaDir(ctx), "p" + System.currentTimeMillis() + ".png")
        f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        f.absolutePath
    } catch (e: Exception) { null }

    fun copyMedia(ctx: Context, uri: Uri, ext: String): String? = try {
        val f = File(mediaDir(ctx), "m" + System.currentTimeMillis() + "." + ext)
        val input = ctx.contentResolver.openInputStream(uri) ?: throw IllegalStateException("Selected media could not be opened")
        input.use { i -> f.outputStream().use { o -> i.copyTo(o) } }
        if (!f.exists() || f.length() == 0L) throw IllegalStateException("Selected media is empty")
        f.absolutePath
    } catch (e: Exception) { null }

    /** Keeps only the newest few automatic sessions. Named saves are never removed. */
    fun pruneAutos(ctx: Context) { list(ctx).filter { it.id.startsWith("auto-") }.drop(6).forEach { delete(ctx, it.id) } }
}

@Composable
fun ProjectsContent(ctx: Context, currentId: String, onOpen: (String) -> Unit) {
    var tick by remember { mutableStateOf(0) }
    val list = remember(tick) { ProjectStore.list(ctx) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (list.isEmpty()) Text("Nothing saved yet.", color = Color(0xFF8B97A8), fontSize = 12.sp)
        list.forEach { p ->
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Color(0xFF182234)).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(p.name + if (p.id == currentId) "  (open now)" else "", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Text("${p.count} inputs  •  ${ProjectStore.fmt(p.savedAt)}", color = Color(0xFF8B97A8), fontSize = 10.sp)
                }
                SmallChip("Open", true) { onOpen(p.id) }
                Spacer(Modifier.width(6.dp))
                SmallChip("Delete", false) { ProjectStore.delete(ctx, p.id); tick++ }
            }
        }
    }
}

@Composable
fun RecordingsContent(ctx: Context, onMessage: (String) -> Unit = {}) {
    var refresh by remember { mutableStateOf(0) }
    val recordings = remember(refresh) { RecordingStore.list(ctx) }
    val permLauncher = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { refresh++ }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (RecordingStore.accessDenied) {
            Text("Android needs your permission to show your recordings.", color = Color(0xFF8B97A8), fontSize = 13.sp)
            SmallChip("ALLOW ACCESS", true) {
                if (android.os.Build.VERSION.SDK_INT >= 33) refresh++ else permLauncher.launch(android.Manifest.permission.READ_EXTERNAL_STORAGE)
            }
        } else if (recordings.isEmpty()) {
            Text("No recordings yet", color = Color(0xFF8B97A8), fontSize = 13.sp)
        } else {
            recordings.forEach { item ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Color(0xFF182234)).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(item.name, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        val date = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault()).format(Date(item.dateAdded * 1000L))
                        val duration = if (item.durationMs > 0) " • " + "%02d:%02d".format(item.durationMs / 60000L, (item.durationMs / 1000L) % 60L) else ""
                        Text(date + duration, color = Color(0xFF8B97A8), fontSize = 10.sp)
                    }
                    SmallChip("PLAY", true) {
                        try { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW).setDataAndType(item.uri, "video/mp4").addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)) }
                        catch (e: Exception) { onMessage("No video player is available.") }
                    }
                    Spacer(Modifier.width(6.dp))
                    SmallChip("DELETE", false) {
                        if (RecordingStore.delete(ctx, item)) refresh++ else onMessage("Could not delete this recording.")
                    }
                }
            }
        }
    }
}
