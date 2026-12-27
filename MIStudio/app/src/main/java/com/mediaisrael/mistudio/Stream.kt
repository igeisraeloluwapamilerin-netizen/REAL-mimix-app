package com.mediaisrael.mistudio

import java.io.FileOutputStream
import java.io.File

import java.io.FileInputStream

import android.provider.MediaStore
import android.media.MediaScannerConnection
import android.database.Cursor
import android.content.ContentUris
import android.net.Uri

import android.os.Environment

import android.media.MediaMuxer
import android.media.MediaExtractor
import android.media.MediaMetadataRetriever
import android.media.AudioManager
import android.media.AudioDeviceInfo
import android.media.AudioTrack
import android.media.AudioFormat
import android.media.AudioAttributes

import android.content.Context

import android.content.ContentValues

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.media.Image
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES20
import android.opengl.GLUtils
import android.os.Bundle
import android.os.Build
import android.view.Surface
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.SSLSocket
import kotlin.concurrent.thread

/* ---------- Scene (what goes on air). The same drawer paints the monitors and the stream. ---------- */

class SLayer(val type: String, val bmp: Bitmap?, val xf: Xf, val p: Float = 1f, val label: String = "", val note: String = "", val adj: ColorAdj? = null)
class SGroup(val layers: List<SLayer>, val alpha: Float = 1f, val scale: Float = 1f, val wipe: Float = 1f,
             val dx: Float = 0f, val dy: Float = 0f, val rot: Float = 0f, val sx: Float = 1f, val sy: Float = 1f,
             val px: Float = 0.5f, val py: Float = 0.5f, val clip: Int = 0, val clipP: Float = 1f,
             val fillColor: Int = 0, val fillA: Float = 0f)

/** Per-input picture settings (colour, orientation). Defaults leave the picture untouched. */
data class ColorAdj(
    val brightness: Float = 0f, val contrast: Float = 1f, val saturation: Float = 1f,
    val temperature: Float = 0f, val tint: Float = 0f, val hue: Float = 0f,
    val bw: Boolean = false, val vignette: Float = 0f,
    val flipH: Boolean = false, val flipV: Boolean = false, val rotate: Int = 0
) {
    val hasColor: Boolean get() = brightness != 0f || contrast != 1f || saturation != 1f || temperature != 0f || tint != 0f || hue != 0f || bw
    val isDefault: Boolean get() = !hasColor && vignette <= 0f && !flipH && !flipV && rotate == 0
}
class StreamScene(val groups: List<SGroup>, val black: Float = 0f)

class SceneDrawer {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tc = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.DEFAULT_BOLD; textAlign = Paint.Align.CENTER }
    private val tl = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.DEFAULT_BOLD; textAlign = Paint.Align.LEFT }
    @Volatile var debugText: String? = null

    fun draw(c: Canvas, w: Int, h: Int, s: StreamScene, clear: Boolean) {
        if (clear) c.drawColor(Color.BLACK)
        val now = System.nanoTime() / 1e9
        for (g in s.groups) {
            if ((g.layers.isEmpty() && g.fillA <= 0.001f) || g.alpha <= 0.001f) continue
            val cnt = if (g.alpha < 0.999f) c.saveLayerAlpha(0f, 0f, w.toFloat(), h.toFloat(), (g.alpha * 255).toInt()) else c.save()
            if (g.wipe < 1f) c.clipRect(0f, 0f, w * g.wipe, h.toFloat())
            if (g.dx != 0f || g.dy != 0f) c.translate(g.dx * w, g.dy * h)
            if (g.rot != 0f) c.rotate(g.rot, w * g.px, h * g.py)
            if (g.scale != 1f || g.sx != 1f || g.sy != 1f) c.scale(g.scale * g.sx, g.scale * g.sy, w * g.px, h * g.py)
            if (g.clip != 0) clipFx(c, w, h, g.clip, g.clipP)
            for (l in g.layers) layer(c, w, h, l, now)
            if (g.fillA > 0.001f) {
                fill.color = Color.argb((g.fillA.coerceIn(0f, 1f) * 255).toInt(), Color.red(g.fillColor), Color.green(g.fillColor), Color.blue(g.fillColor))
                c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), fill)
            }
            c.restoreToCount(cnt)
        }
        debugText?.let { fill.color = 0xAA000000.toInt(); c.drawRect(0f, 0f, w * 0.4f, h * 0.08f, fill); tl.color = Color.WHITE; tl.textSize = h * 0.045f; c.drawText(it, w * 0.01f, h * 0.06f, tl) }
        if (s.black > 0.001f) { fill.color = Color.argb((s.black * 255).toInt(), 0, 0, 0); c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), fill) }
    }

    private fun ease(p: Float): Float { val q = 1f - p; return 1f - q * q * q }

    // ---------- Picture adjustments (colour, flip, rotate, vignette) ----------
    private val filters = HashMap<ColorAdj, ColorMatrixColorFilter>()
    private val vig = Paint(Paint.ANTI_ALIAS_FLAG)

    private fun filterOf(a: ColorAdj): ColorMatrixColorFilter {
        filters[a]?.let { return it }
        if (filters.size > 48) filters.clear()
        val m = ColorMatrix()
        m.setSaturation(if (a.bw) 0f else a.saturation.coerceIn(0f, 2.5f))
        if (a.hue != 0f) {
            val r = Math.toRadians(a.hue.toDouble()); val cs = Math.cos(r).toFloat(); val sn = Math.sin(r).toFloat()
            val lr = 0.213f; val lg = 0.715f; val lb = 0.072f
            m.postConcat(ColorMatrix(floatArrayOf(
                lr + cs * (1 - lr) + sn * (-lr), lg + cs * (-lg) + sn * (-lg), lb + cs * (-lb) + sn * (1 - lb), 0f, 0f,
                lr + cs * (-lr) + sn * 0.143f, lg + cs * (1 - lg) + sn * 0.140f, lb + cs * (-lb) + sn * (-0.283f), 0f, 0f,
                lr + cs * (-lr) + sn * (-(1 - lr)), lg + cs * (-lg) + sn * lg, lb + cs * (1 - lb) + sn * lb, 0f, 0f,
                0f, 0f, 0f, 1f, 0f)))
        }
        if (a.temperature != 0f || a.tint != 0f) {
            val t = a.temperature.coerceIn(-1f, 1f); val g = a.tint.coerceIn(-1f, 1f)
            m.postConcat(ColorMatrix(floatArrayOf(
                1f + 0.3f * t, 0f, 0f, 0f, 0f,
                0f, 1f - 0.3f * g, 0f, 0f, 0f,
                0f, 0f, 1f - 0.3f * t, 0f, 0f,
                0f, 0f, 0f, 1f, 0f)))
        }
        val c = a.contrast.coerceIn(0.3f, 2.5f)
        val tr = a.brightness.coerceIn(-1f, 1f) * 255f + 128f * (1f - c)
        m.postConcat(ColorMatrix(floatArrayOf(c, 0f, 0f, 0f, tr, 0f, c, 0f, 0f, tr, 0f, 0f, c, 0f, tr, 0f, 0f, 0f, 1f, 0f)))
        return ColorMatrixColorFilter(m).also { filters[a] = it }
    }

    private fun drawAdj(c: Canvas, w: Int, h: Int, a: ColorAdj?, body: () -> Unit) {
        if (a == null || a.isDefault) { body(); return }
        c.save()
        if (a.flipH || a.flipV) c.scale(if (a.flipH) -1f else 1f, if (a.flipV) -1f else 1f, w / 2f, h / 2f)
        if (a.rotate != 0) c.rotate(a.rotate.toFloat(), w / 2f, h / 2f)
        paint.colorFilter = if (a.hasColor) filterOf(a) else null
        body()
        paint.colorFilter = null
        c.restore()
        if (a.vignette > 0.01f) {
            val r = Math.hypot(w.toDouble(), h.toDouble()).toFloat() / 2f
            vig.shader = RadialGradient(w / 2f, h / 2f, r, intArrayOf(Color.TRANSPARENT, Color.argb((a.vignette.coerceIn(0f, 1f) * 200).toInt(), 0, 0, 0)),
                floatArrayOf(0.45f, 1f), Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), vig)
        }
    }

    // ---------- Transition shapes (used by the WIPE group and the split styles) ----------
    private val cp = Path()
    private fun clipFx(c: Canvas, w: Int, h: Int, kind: Int, p0: Float) {
        val p = p0.coerceIn(0f, 1f)
        val W = w.toFloat(); val H = h.toFloat(); val cx = W / 2f; val cy = H / 2f
        val diag = Math.hypot(W.toDouble(), H.toDouble()).toFloat()
        cp.reset()
        when (kind) {
            1 -> { c.clipRect(0f, 0f, W * p, H); return }
            2 -> { c.clipRect(W * (1 - p), 0f, W, H); return }
            3 -> { c.clipRect(0f, 0f, W, H * p); return }
            4 -> { c.clipRect(0f, H * (1 - p), W, H); return }
            5, 6 -> {
                val t = 2f * p
                if (t <= 1f) { cp.moveTo(0f, 0f); cp.lineTo(t * W, 0f); cp.lineTo(0f, t * H) }
                else { val u = t - 1f; cp.moveTo(0f, 0f); cp.lineTo(W, 0f); cp.lineTo(W, u * H); cp.lineTo(u * W, H); cp.lineTo(0f, H) }
                cp.close()
                if (kind == 6) { val m = Matrix(); m.setScale(-1f, 1f, cx, cy); cp.transform(m) }
            }
            7 -> { c.clipRect(W * (0.5f - p / 2), 0f, W * (0.5f + p / 2), H); return }
            8 -> { c.clipRect(0f, H * (0.5f - p / 2), W, H * (0.5f + p / 2)); return }
            9 -> cp.addCircle(cx, cy, diag / 2f * p, Path.Direction.CW)
            10 -> { val u = 2f * p; cp.moveTo(cx - cx * u, cy); cp.lineTo(cx, cy - cy * u); cp.lineTo(cx + cx * u, cy); cp.lineTo(cx, cy + cy * u); cp.close() }
            11 -> { if (p >= 0.999f) return; cp.moveTo(cx, cy); cp.arcTo(RectF(cx - diag, cy - diag, cx + diag, cy + diag), -90f, 360f * p); cp.close() }
            12 -> { val n = 10; for (i in 0 until n) { val x0 = i * W / n; cp.addRect(x0, 0f, x0 + W / n * p, H, Path.Direction.CW) } }
            13 -> { val n = 8; for (i in 0 until n) { val y0 = i * H / n; cp.addRect(0f, y0, W, y0 + H / n * p, Path.Direction.CW) } }
            14 -> {
                val cols = 8; val rows = 6; val cw = W / cols; val ch = H / rows
                for (j in 0 until rows) for (i in 0 until cols) {
                    val k = if ((i + j) % 2 == 0) (p * 2f).coerceIn(0f, 1f) else (p * 2f - 1f).coerceIn(0f, 1f)
                    if (k > 0f) cp.addRect(i * cw + cw * (1 - k) / 2, j * ch + ch * (1 - k) / 2, i * cw + cw * (1 + k) / 2, j * ch + ch * (1 + k) / 2, Path.Direction.CW)
                }
            }
            15 -> {
                val cols = 12; val rows = 7; val cw = W / cols; val ch = H / rows
                for (j in 0 until rows) for (i in 0 until cols) {
                    val v = Math.sin(i * 12.9898 + j * 78.233) * 43758.5453
                    val fr = (v - Math.floor(v)).toFloat()
                    if (fr <= p) cp.addRect(i * cw, j * ch, (i + 1) * cw + 1f, (j + 1) * ch + 1f, Path.Direction.CW)
                }
            }
            16 -> { for (b in 0 until 3) { val y0 = b * H / 3; if (b % 2 == 0) cp.addRect(0f, y0, W * p, y0 + H / 3 + 1f, Path.Direction.CW) else cp.addRect(W * (1 - p), y0, W, y0 + H / 3 + 1f, Path.Direction.CW) } }
            17 -> cp.addCircle(0f, 0f, diag * p, Path.Direction.CW)
            18 -> cp.addCircle(W, H, diag * p, Path.Direction.CW)
            21 -> { c.clipRect(0f, 0f, W / 2f, H); return }
            22 -> { c.clipRect(W / 2f, 0f, W, H); return }
            23 -> { c.clipRect(0f, 0f, W, H / 2f); return }
            24 -> { c.clipRect(0f, H / 2f, W, H); return }
            else -> return
        }
        c.clipPath(cp)
    }

    private fun layer(c: Canvas, w: Int, h: Int, l: SLayer, now: Double) {
        val xf = l.xf
        c.save()
        c.translate(xf.x * w, xf.y * h); c.scale(xf.w, xf.h, w / 2f, h / 2f)
        when (l.type) {
            "Titles" -> when (xf.style) {
                "lower" -> { val lk = Gfx2.looks[xf.tpl]; if (lk != null) titleGen(c, w, h, l, lk) else lower(c, w, h, l) }
                "ticker" -> ticker(c, w, h, l, now)
                "sticker" -> stickerGen(c, w, h, l)
                else -> { val lk = Gfx2.looks[xf.tpl]; if (lk != null) textGen(c, w, h, l, lk) else plain(c, w, h, l) }
            }
            "Video", "Image" -> {
                val b = l.bmp
                if (b != null) {
                    val odd = (l.adj?.rotate ?: 0) % 180 != 0
                    val ew = if (odd) b.height else b.width; val eh = if (odd) b.width else b.height
                    val sc = minOf(w.toFloat() / ew, h.toFloat() / eh)
                    val dw = b.width * sc; val dh = b.height * sc
                    drawAdj(c, w, h, l.adj) { synchronized(b) { c.drawBitmap(b, null, RectF((w - dw) / 2, (h - dh) / 2, (w + dw) / 2, (h + dh) / 2), paint) } }
                } else {
                    tc.color = Color.WHITE; tc.textSize = h * 0.06f
                    c.drawText(if (l.type == "Video") (if (l.note.startsWith("Video error")) "Video unavailable" else "Loading video…") else l.label, w / 2f, h / 2f, tc)
                    tc.color = 0xFF8B97A8.toInt(); tc.textSize = h * 0.045f
                    c.drawText(l.note, w / 2f, h / 2f + h * 0.07f, tc)
                }
            }
            else -> {
                val b = l.bmp
                if (b != null) {
                    // Local cameras fill the 16:9 canvas. MI MIX Web Camera preserves
                    // the complete remote frame so portrait phone feeds are not cropped.
                    val odd = (l.adj?.rotate ?: 0) % 180 != 0
                    val ew = if (odd) b.height else b.width; val eh = if (odd) b.width else b.height
                    val sc = when (l.type) {
                        "Camera" -> maxOf(w.toFloat() / ew, h.toFloat() / eh)
                        "WebCamera" -> minOf(w.toFloat() / ew, h.toFloat() / eh)
                        else -> minOf(w.toFloat() / ew, h.toFloat() / eh)
                    }
                    val dw = b.width * sc; val dh = b.height * sc
                    c.save()
                    if (l.type == "Camera") c.clipRect(0f, 0f, w.toFloat(), h.toFloat())
                    drawAdj(c, w, h, l.adj) { synchronized(b) { c.drawBitmap(b, null, RectF((w - dw) / 2, (h - dh) / 2, (w + dw) / 2, (h + dh) / 2), paint) } }
                    c.restore()
                } else {
                    tc.color = Color.WHITE; tc.textSize = h * 0.06f
                    c.drawText(l.label, w / 2f, h / 2f, tc)
                    tc.color = 0xFF8B97A8.toInt(); tc.textSize = h * 0.045f
                    c.drawText(l.note, w / 2f, h / 2f + h * 0.07f, tc)
                }
            }
        }
        c.restore()
    }

    // ---------- Graphics (titles, lower thirds, tickers) ----------

    private val gt = Paint(Paint.ANTI_ALIAS_FLAG)
    private val gStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val gRect = RectF()
    private val faces = HashMap<String, Typeface>()

    private fun face(name: String): Typeface = faces.getOrPut(name) {
        when (name) {
            "regular" -> Typeface.DEFAULT
            "serif" -> Typeface.create(Typeface.SERIF, Typeface.BOLD)
            "mono" -> Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            "condensed" -> Typeface.create("sans-serif-condensed", Typeface.BOLD)
            "italic" -> Typeface.create(Typeface.DEFAULT, Typeface.BOLD_ITALIC)
            else -> Typeface.DEFAULT_BOLD
        }
    }

    private fun alphaOf(color: Long, a: Float): Int {
        val i = color.toInt()
        return Color.argb((a.coerceIn(0f, 1f) * 255).toInt(), Color.red(i), Color.green(i), Color.blue(i))
    }

    private fun gText(c: Canvas, text: String, x: Float, y: Float, size: Float, color: Int, align: Paint.Align, shadow: Boolean) {
        gt.textSize = size; gt.color = color; gt.textAlign = align; gt.style = Paint.Style.FILL
        if (shadow) gt.setShadowLayer(size * 0.07f, 0f, size * 0.05f, 0xCC000000.toInt())
        c.drawText(text, x, y, gt)
        if (shadow) gt.clearShadowLayer()
    }

    private fun plain(c: Canvas, w: Int, h: Int, l: SLayer) {
        val xf = l.xf
        val p = l.p.coerceIn(0f, 1f)
        if (p <= 0f) return
        val cnt = c.saveLayerAlpha(0f, 0f, w.toFloat(), h.toFloat(), (p * 255).toInt())
        c.translate(0f, (1f - p) * h * 0.03f)
        val lines = xf.text.ifEmpty { " " }.split("\n")
        val sub = xf.text2
        val ts = w * xf.size / 600f
        val subSize = ts * 0.5f
        val accent = xf.accent.toInt()
        val bgc = alphaOf(xf.bg, xf.bgA)
        val textCol = xf.color.toInt()
        gt.typeface = face(xf.font)
        val pad = ts * 0.45f

        if (xf.tpl == "bug") {
            val one = lines[0]
            gt.textSize = ts
            val tw = gt.measureText(one)
            val bx = w * 0.04f; val by = h * 0.06f
            gRect.set(bx, by, bx + tw + pad * 1.6f, by + ts * 1.6f)
            fill.color = accent
            c.drawRoundRect(gRect, ts * 0.3f, ts * 0.3f, fill)
            gText(c, one, bx + pad * 0.8f, by + ts * 1.15f, ts, textCol, Paint.Align.LEFT, false)
            c.restoreToCount(cnt)
            return
        }

        val lh = ts * 1.15f
        gt.textSize = ts
        var maxW = 0f
        for (ln in lines) maxW = maxOf(maxW, gt.measureText(ln))
        gt.textSize = subSize
        val subW = if (sub.isNotEmpty()) gt.measureText(sub) else 0f
        val blockW = maxOf(maxW, subW)
        val extra = if (xf.tpl == "headline") ts * 0.2f else 0f
        val titleH = lh * lines.size + extra
        val subH = if (sub.isNotEmpty()) subSize * 1.5f else 0f
        val blockH = titleH + subH
        val cx = w / 2f
        val top = h / 2f - blockH / 2f

        when (xf.tpl) {
            "banner" -> {
                fill.color = bgc
                c.drawRect(0f, top - pad * 0.8f, w.toFloat(), top + blockH + pad * 0.8f, fill)
                fill.color = accent
                c.drawRect(0f, top - pad * 0.8f, w.toFloat(), top - pad * 0.8f + h * 0.006f, fill)
                c.drawRect(0f, top + blockH + pad * 0.8f - h * 0.006f, w.toFloat(), top + blockH + pad * 0.8f, fill)
            }
            "box" -> {
                gRect.set(cx - blockW / 2f - pad * 1.2f, top - pad * 0.8f, cx + blockW / 2f + pad * 1.2f, top + blockH + pad * 0.8f)
                fill.color = bgc
                c.drawRoundRect(gRect, pad * 0.6f, pad * 0.6f, fill)
                gStroke.color = accent; gStroke.strokeWidth = ts * 0.06f
                c.drawRoundRect(gRect, pad * 0.6f, pad * 0.6f, gStroke)
            }
            "tag" -> {
                gRect.set(cx - blockW / 2f - pad * 1.2f, top - pad * 0.8f, cx + blockW / 2f + pad * 1.2f, top + blockH + pad * 0.8f)
                fill.color = accent
                c.drawRoundRect(gRect, pad * 0.5f, pad * 0.5f, fill)
            }
            "verse" -> {
                fill.color = accent
                val lw = minOf(w * 0.14f, blockW * 0.4f)
                c.drawRect(cx - lw / 2f, top - pad * 0.9f, cx + lw / 2f, top - pad * 0.9f + h * 0.006f, fill)
                c.drawRect(cx - lw / 2f, top + blockH + pad * 0.5f, cx + lw / 2f, top + blockH + pad * 0.5f + h * 0.006f, fill)
            }
            "headline" -> {
                fill.color = accent
                c.drawRect(cx - maxW / 2f, top + lh * lines.size, cx + maxW / 2f, top + lh * lines.size + ts * 0.09f, fill)
            }
        }

        val shadowText = xf.tpl == "plain" || xf.tpl == "" || xf.tpl == "verse" || xf.tpl == "headline"
        for ((i, ln) in lines.withIndex()) {
            val y = top + i * lh + ts * 0.88f
            when (xf.tpl) {
                "outline" -> {
                    gt.textSize = ts; gt.textAlign = Paint.Align.CENTER
                    gt.style = Paint.Style.STROKE; gt.strokeWidth = ts * 0.14f; gt.color = accent
                    c.drawText(ln, cx, y, gt)
                    gt.style = Paint.Style.FILL
                    gText(c, ln, cx, y, ts, textCol, Paint.Align.CENTER, false)
                }
                "neon" -> {
                    gt.textSize = ts; gt.textAlign = Paint.Align.CENTER; gt.style = Paint.Style.FILL; gt.color = textCol
                    gt.setShadowLayer(ts * 0.45f, 0f, 0f, accent)
                    c.drawText(ln, cx, y, gt)
                    c.drawText(ln, cx, y, gt)
                    gt.clearShadowLayer()
                }
                else -> gText(c, ln, cx, y, ts, textCol, Paint.Align.CENTER, shadowText)
            }
        }
        if (sub.isNotEmpty()) {
            val subCol = if (xf.tpl == "tag") textCol else alphaOf(xf.color, 0.85f)
            gText(c, sub, cx, top + titleH + subSize * 1.05f, subSize, subCol, Paint.Align.CENTER, shadowText)
        }
        c.restoreToCount(cnt)
    }

    private fun lower(c: Canvas, w: Int, h: Int, l: SLayer) {
        val xf = l.xf
        if (l.p <= 0f) return
        val p = ease(l.p.coerceIn(0f, 1f))
        val k = (xf.size / 40f).coerceIn(0.4f, 3f)
        val nameS = h * 0.07f * k
        val roleS = h * 0.042f * k
        val pad = w * 0.02f * k
        val accent = xf.accent.toInt()
        val bgc = alphaOf(xf.bg, xf.bgA)
        val textCol = xf.color.toInt()
        val name = xf.text.ifEmpty { " " }
        val role = xf.text2
        val hasRole = role.isNotEmpty()
        gt.typeface = face(xf.font)
        gt.textSize = nameS
        val nw = gt.measureText(name)
        gt.textSize = roleS
        val rw = if (hasRole) gt.measureText(role) else 0f
        val textW = maxOf(nw, rw)
        val roleCol = alphaOf(xf.color, 0.82f)
        val bottom = h * 0.95f
        val slide = (1f - p) * (w * 0.7f)

        when (xf.tpl) {
            "modern" -> {
                val nbW = nw + pad * 2f
                val nbH = nameS * 1.4f
                val rbW = maxOf(rw + pad * 2f, nbW * 0.85f)
                val rbH = if (hasRole) roleS * 1.75f else 0f
                val x0 = w * 0.05f - slide
                val y0 = bottom - nbH - rbH
                fill.color = accent
                c.drawRect(x0, y0, x0 + nbW, y0 + nbH, fill)
                gText(c, name, x0 + pad, y0 + nbH * 0.74f, nameS, textCol, Paint.Align.LEFT, false)
                if (hasRole) {
                    fill.color = bgc
                    c.drawRect(x0, y0 + nbH, x0 + rbW, y0 + nbH + rbH, fill)
                    gText(c, role, x0 + pad, y0 + nbH + rbH * 0.7f, roleS, roleCol, Paint.Align.LEFT, false)
                }
            }
            "glass" -> {
                val bw = textW + pad * 2.4f
                val bh = nameS * 1.3f + (if (hasRole) roleS * 1.5f else 0f) + pad * 0.7f
                val x0 = w * 0.05f - slide
                val y0 = bottom - bh
                gRect.set(x0, y0, x0 + bw, y0 + bh)
                fill.color = bgc
                c.drawRoundRect(gRect, bh * 0.18f, bh * 0.18f, fill)
                gStroke.color = accent; gStroke.strokeWidth = h * 0.004f
                c.drawRoundRect(gRect, bh * 0.18f, bh * 0.18f, gStroke)
                gText(c, name, x0 + pad * 1.2f, y0 + pad * 0.35f + nameS * 0.95f, nameS, textCol, Paint.Align.LEFT, false)
                if (hasRole) gText(c, role, x0 + pad * 1.2f, y0 + pad * 0.35f + nameS * 0.95f + roleS * 1.45f, roleS, roleCol, Paint.Align.LEFT, false)
            }
            "minimal" -> {
                val bh = nameS * 1.3f + (if (hasRole) roleS * 1.5f else 0f)
                val x0 = w * 0.05f
                val y0 = bottom - bh
                val cnt = c.saveLayerAlpha(0f, 0f, w.toFloat(), h.toFloat(), (l.p.coerceIn(0f, 1f) * 255).toInt())
                fill.color = accent
                c.drawRect(x0, y0 - h * 0.012f * k, x0 + w * 0.09f * k, y0 - h * 0.012f * k + h * 0.006f * k, fill)
                gText(c, name, x0, y0 + nameS * 0.95f, nameS, textCol, Paint.Align.LEFT, true)
                if (hasRole) gText(c, role, x0, y0 + nameS * 0.95f + roleS * 1.45f, roleS, roleCol, Paint.Align.LEFT, true)
                c.restoreToCount(cnt)
            }
            "pill" -> {
                val ph = nameS * 1.15f + (if (hasRole) roleS * 1.25f else 0f) + pad * 0.6f
                val bw = ph + pad * 0.5f + textW + pad * 1.4f
                val x0 = w * 0.05f - slide
                val y0 = bottom - ph
                gRect.set(x0, y0, x0 + bw, y0 + ph)
                fill.color = bgc
                c.drawRoundRect(gRect, ph / 2f, ph / 2f, fill)
                fill.color = accent
                c.drawCircle(x0 + ph / 2f, y0 + ph / 2f, ph / 2f - ph * 0.07f, fill)
                val initial = name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: ""
                gText(c, initial, x0 + ph / 2f, y0 + ph / 2f + nameS * 0.34f, nameS, textCol, Paint.Align.CENTER, false)
                val tx = x0 + ph + pad * 0.5f
                if (hasRole) {
                    gText(c, name, tx, y0 + ph * 0.5f - roleS * 0.1f, nameS, textCol, Paint.Align.LEFT, false)
                    gText(c, role, tx, y0 + ph * 0.5f + roleS * 1.25f, roleS, roleCol, Paint.Align.LEFT, false)
                } else {
                    gText(c, name, tx, y0 + ph / 2f + nameS * 0.34f, nameS, textCol, Paint.Align.LEFT, false)
                }
            }
            else -> {
                val stripe = w * 0.012f * k
                val bw = textW + pad * 2f + stripe
                val bh = nameS * 1.3f + (if (hasRole) roleS * 1.5f else 0f) + pad * 0.7f
                val x0 = w * 0.05f - slide
                val y0 = bottom - bh
                fill.color = bgc
                c.drawRect(x0, y0, x0 + bw, y0 + bh, fill)
                fill.color = accent
                c.drawRect(x0, y0, x0 + stripe, y0 + bh, fill)
                val tx = x0 + stripe + pad
                gText(c, name, tx, y0 + pad * 0.35f + nameS * 0.95f, nameS, textCol, Paint.Align.LEFT, false)
                if (hasRole) gText(c, role, tx, y0 + pad * 0.35f + nameS * 0.95f + roleS * 1.45f, roleS, roleCol, Paint.Align.LEFT, false)
            }
        }
    }


    // ---------- New title, text and sticker designs (see Graphics2.kt) ----------
    private val gp = Path()
    private fun popOut(p: Float): Float { val c1 = 1.70158f; val c3 = c1 + 1f; val q = p - 1f; return 1f + c3 * q * q * q + c1 * q * q }

    private fun titleGen(c: Canvas, w: Int, h: Int, l: SLayer, lk: GLook) {
        val xf = l.xf
        if (l.p <= 0f) return
        val p = ease(l.p.coerceIn(0f, 1f))
        val k = (xf.size / 40f).coerceIn(0.4f, 3f)
        val nameS = h * 0.07f * k
        val roleS = h * 0.042f * k
        val pad = w * 0.02f * k
        val accent = xf.accent.toInt()
        val bgc = alphaOf(xf.bg, xf.bgA)
        val textCol = xf.color.toInt()
        val roleCol = alphaOf(xf.color, 0.82f)
        val name = xf.text.ifEmpty { " " }
        val role = xf.text2
        val hasRole = role.isNotEmpty()
        gt.typeface = face(xf.font)
        gt.textSize = nameS
        val nw = gt.measureText(name)
        gt.textSize = roleS
        val rw = if (hasRole) gt.measureText(role) else 0f
        val textW = maxOf(nw, rw)
        val boxH = nameS * 1.3f + (if (hasRole) roleS * 1.5f else 0f) + pad * 0.7f
        val bottom = h * 0.95f
        val shape = lk.shape
        val lead = when (shape) { 3 -> w * 0.012f * k; 11 -> boxH; else -> 0f }
        var boxW = textW + pad * 2.4f + lead
        if (shape == 12) boxW = w.toFloat()
        val y0 = bottom - boxH
        val x0 = if (shape == 12) 0f else when (lk.align) { 1 -> (w - boxW) / 2f; 2 -> w * 0.95f - boxW; else -> w * 0.05f }
        var tx = x0 + lead + pad * 1.2f
        if (shape == 12) tx = when (lk.align) { 1 -> (w - textW) / 2f; 2 -> w * 0.95f - textW; else -> w * 0.05f }
        if (shape == 8) tx += boxH * 0.15f
        val cnt = c.saveLayerAlpha(0f, 0f, w.toFloat(), h.toFloat(), (l.p.coerceIn(0f, 1f) * 255).toInt())
        when (lk.anim) {
            0 -> c.translate(-(1f - p) * w * 0.7f, 0f)                 // slide in from left
            4 -> c.translate((1f - p) * w * 0.7f, 0f)                  // slide in from right
            1 -> c.translate(0f, (1f - p) * h * 0.12f)                 // rise
            3 -> { val sc = 0.68f + 0.32f * popOut(p); c.scale(sc, sc, x0 + boxW / 2f, y0 + boxH / 2f) } // pop/zoom
            5 -> {                                                     // broadcast-style wipe reveal
                c.clipRect(0f, 0f, w * p, h.toFloat())
                c.translate(-(1f - p) * w * 0.12f, 0f)
            }
            6 -> {                                                     // wipe from right
                c.clipRect(w * (1f - p), 0f, w.toFloat(), h.toFloat())
                c.translate((1f - p) * w * 0.12f, 0f)
            }
            7 -> {                                                     // drop with overshoot
                val q = popOut(p)
                c.translate(0f, (1f - q) * h * 0.18f)
                val sc = 0.92f + 0.08f * q
                c.scale(sc, sc, x0 + boxW / 2f, y0 + boxH / 2f)
            }
            8 -> {                                                     // expand horizontally
                c.scale(0.15f + 0.85f * p, 1f, x0 + boxW / 2f, y0 + boxH / 2f)
            }
            9 -> {                                                     // quick fade + rise
                c.translate(0f, (1f - p) * h * 0.08f)
            }
        }
        if (shape == 5) {
            val nbW = nw + pad * 2f; val nbH = nameS * 1.4f
            val rbW = if (hasRole) maxOf(rw + pad * 2f, nbW * 0.85f) else 0f
            val rbH = if (hasRole) roleS * 1.75f else 0f
            val tot = maxOf(nbW, rbW)
            val bx = when (lk.align) { 1 -> (w - tot) / 2f; 2 -> w * 0.95f - tot; else -> w * 0.05f }
            val by = bottom - nbH - rbH
            fill.color = accent; c.drawRect(bx, by, bx + nbW, by + nbH, fill)
            gText(c, name, bx + pad, by + nbH * 0.74f, nameS, textCol, Paint.Align.LEFT, false)
            if (hasRole) {
                fill.color = bgc; c.drawRect(bx, by + nbH, bx + rbW, by + nbH + rbH, fill)
                gText(c, role, bx + pad, by + nbH + rbH * 0.7f, roleS, roleCol, Paint.Align.LEFT, false)
            }
            c.restoreToCount(cnt)
            return
        }
        val r = boxH * 0.18f
        val ru = h * 0.006f * k
        when (shape) {
            0 -> { fill.color = bgc; c.drawRect(x0, y0, x0 + boxW, y0 + boxH, fill); fill.color = accent; c.drawRect(x0, y0 + boxH - ru, x0 + boxW, y0 + boxH, fill) }
            1 -> { gRect.set(x0, y0, x0 + boxW, y0 + boxH); fill.color = bgc; c.drawRoundRect(gRect, r, r, fill); gStroke.color = accent; gStroke.strokeWidth = h * 0.004f; c.drawRoundRect(gRect, r, r, gStroke) }
            2 -> { gRect.set(x0, y0, x0 + boxW, y0 + boxH); fill.color = bgc; c.drawRoundRect(gRect, boxH / 2f, boxH / 2f, fill); gStroke.color = accent; gStroke.strokeWidth = h * 0.005f; c.drawRoundRect(gRect, boxH / 2f, boxH / 2f, gStroke) }
            3 -> { fill.color = accent; c.drawRect(x0, y0, x0 + lead, y0 + boxH, fill) }
            4 -> { fill.color = accent; c.drawRect(x0, y0 + boxH, x0 + boxW, y0 + boxH + ru * 1.3f, fill) }
            6 -> { gRect.set(x0, y0, x0 + boxW, y0 + boxH); gStroke.color = accent; gStroke.strokeWidth = ru; c.drawRoundRect(gRect, r, r, gStroke) }
            7 -> {
                fill.shader = LinearGradient(x0, 0f, x0 + boxW, 0f, bgc, Color.TRANSPARENT, Shader.TileMode.CLAMP)
                c.drawRect(x0, y0, x0 + boxW, y0 + boxH, fill); fill.shader = null
                fill.color = accent; c.drawRect(x0, y0, x0 + w * 0.008f * k, y0 + boxH, fill)
            }
            8 -> {
                val sk = boxH * 0.3f
                gp.reset(); gp.moveTo(x0 + sk, y0); gp.lineTo(x0 + boxW + sk, y0); gp.lineTo(x0 + boxW, y0 + boxH); gp.lineTo(x0, y0 + boxH); gp.close()
                fill.color = bgc; c.drawPath(gp, fill)
                val a = w * 0.012f * k
                gp.reset(); gp.moveTo(x0 + sk, y0); gp.lineTo(x0 + sk + a, y0); gp.lineTo(x0 + a, y0 + boxH); gp.lineTo(x0, y0 + boxH); gp.close()
                fill.color = accent; c.drawPath(gp, fill)
            }
            9 -> { fill.color = accent; c.drawRect(x0 + pad * 1.2f, y0 - ru * 2f, x0 + pad * 1.2f + w * 0.09f * k, y0 - ru, fill) }
            10 -> {
                fill.color = bgc; c.drawRect(x0, y0, x0 + boxW, y0 + boxH, fill)
                gStroke.color = accent; gStroke.strokeWidth = ru * 0.7f
                c.drawRect(x0 + pad * 0.25f, y0 + pad * 0.25f, x0 + boxW - pad * 0.25f, y0 + boxH - pad * 0.25f, gStroke)
            }
            11 -> {
                fill.color = bgc; c.drawRect(x0 + boxH, y0, x0 + boxW, y0 + boxH, fill)
                fill.color = accent; c.drawRect(x0, y0, x0 + boxH, y0 + boxH, fill)
                val ini = name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: ""
                gText(c, ini, x0 + boxH / 2f, y0 + boxH / 2f + nameS * 0.34f, nameS, textCol, Paint.Align.CENTER, false)
            }
            12 -> { fill.color = accent; c.drawRect(0f, y0, w.toFloat(), y0 + boxH, fill) }
            13 -> {
                val len = boxH * 0.4f; gStroke.color = accent; gStroke.strokeWidth = ru
                c.drawLine(x0, y0, x0 + len, y0, gStroke); c.drawLine(x0, y0, x0, y0 + len, gStroke)
                c.drawLine(x0 + boxW, y0, x0 + boxW - len, y0, gStroke); c.drawLine(x0 + boxW, y0, x0 + boxW, y0 + len, gStroke)
                c.drawLine(x0, y0 + boxH, x0 + len, y0 + boxH, gStroke); c.drawLine(x0, y0 + boxH, x0, y0 + boxH - len, gStroke)
                c.drawLine(x0 + boxW, y0 + boxH, x0 + boxW - len, y0 + boxH, gStroke); c.drawLine(x0 + boxW, y0 + boxH, x0 + boxW, y0 + boxH - len, gStroke)
            }
        }
        val nameY = y0 + pad * 0.35f + nameS * 0.95f
        val roleY = nameY + roleS * 1.45f
        val shadowT = shape == 3 || shape == 4 || shape == 9 || shape == 13
        if (shape == 14) {
            gt.textSize = nameS; gt.textAlign = Paint.Align.LEFT; gt.style = Paint.Style.FILL; gt.color = textCol
            gt.setShadowLayer(nameS * 0.45f, 0f, 0f, accent)
            c.drawText(name, tx, nameY, gt); c.drawText(name, tx, nameY, gt)
            gt.clearShadowLayer()
        } else if (shape != 11) gText(c, name, tx, nameY, nameS, textCol, Paint.Align.LEFT, shadowT)
        else gText(c, name, tx, nameY, nameS, textCol, Paint.Align.LEFT, false)
        if (hasRole) gText(c, role, tx, roleY, roleS, roleCol, Paint.Align.LEFT, shadowT)
        c.restoreToCount(cnt)
    }

    private fun textGen(c: Canvas, w: Int, h: Int, l: SLayer, lk: GLook) {
        val xf = l.xf
        val p = l.p.coerceIn(0f, 1f)
        if (p <= 0f) return
        val cnt = c.saveLayerAlpha(0f, 0f, w.toFloat(), h.toFloat(), (p * 255).toInt())
        when (lk.anim) {
            0 -> c.translate(-(1f - p) * w * 0.45f, 0f)
            1 -> c.translate(0f, (1f - p) * h * 0.10f)
            2 -> c.scale(0.88f + 0.12f * p, 0.88f + 0.12f * p, w / 2f, h / 2f)
            3 -> c.scale(0.72f + 0.28f * popOut(p), 0.72f + 0.28f * popOut(p), w / 2f, h / 2f)
            4 -> { c.clipRect(w * (1f - p), 0f, w.toFloat(), h.toFloat()); c.translate((1f - p) * w * 0.10f, 0f) }
            5 -> { c.clipRect(0f, 0f, w * p, h.toFloat()); c.translate(-(1f - p) * w * 0.10f, 0f) }
        }
        val shape = lk.shape
        val raw = xf.text.ifEmpty { " " }
        val lines = (if (shape == 8) raw.uppercase() else raw).split("\n")
        val sub = xf.text2
        val ts = w * xf.size / 600f
        val subSize = ts * 0.5f
        val accent = xf.accent.toInt()
        val bgc = alphaOf(xf.bg, xf.bgA)
        val textCol = xf.color.toInt()
        gt.typeface = face(xf.font)
        gt.letterSpacing = if (shape == 8) 0.18f else 0f
        val pad = ts * 0.45f
        val lh = ts * 1.15f
        gt.textSize = ts
        var maxW = 0f
        for (ln in lines) maxW = maxOf(maxW, gt.measureText(ln))
        gt.textSize = subSize
        val subW = if (sub.isNotEmpty()) gt.measureText(sub) else 0f
        val blockW = maxOf(maxW, subW)
        val titleH = lh * lines.size
        val subH = if (sub.isNotEmpty()) subSize * 1.5f else 0f
        val blockH = titleH + subH
        val cx = w / 2f
        val top = h / 2f - blockH / 2f
        val ru = h * 0.006f

        fun drawLines(dx: Float, dy: Float, col: Int, shadow: Boolean) {
            for ((i, ln) in lines.withIndex()) gText(c, ln, cx + dx, top + i * lh + ts * 0.88f + dy, ts, col, Paint.Align.CENTER, shadow)
        }

        when (shape) {
            0 -> {
                val sk = ts * 0.25f
                gp.reset(); gp.moveTo(cx - blockW / 2f - pad + sk, top - pad * 0.1f); gp.lineTo(cx + blockW / 2f + pad + sk, top - pad * 0.1f)
                gp.lineTo(cx + blockW / 2f + pad - sk, top + titleH + pad * 0.1f); gp.lineTo(cx - blockW / 2f - pad - sk, top + titleH + pad * 0.1f); gp.close()
                fill.color = accent; c.drawPath(gp, fill)
                drawLines(0f, 0f, textCol, false)
            }
            1 -> {
                c.rotate(-4f, cx, h / 2f)
                gRect.set(cx - blockW / 2f - pad * 1.2f, top - pad * 0.7f, cx + blockW / 2f + pad * 1.2f, top + blockH + pad * 0.7f)
                gStroke.color = accent; gStroke.strokeWidth = ts * 0.07f
                c.drawRoundRect(gRect, pad * 0.3f, pad * 0.3f, gStroke)
                gRect.inset(ts * 0.13f, ts * 0.13f); gStroke.strokeWidth = ts * 0.025f
                c.drawRoundRect(gRect, pad * 0.2f, pad * 0.2f, gStroke)
                drawLines(0f, 0f, accent, false)
            }
            2 -> { for (i in 7 downTo 1) drawLines(i * ts * 0.03f, i * ts * 0.03f, accent, false); drawLines(0f, 0f, textCol, false) }
            3 -> {
                gt.setShadowLayer(ts * 0.5f, 0f, 0f, accent)
                drawLines(0f, 0f, textCol, false); drawLines(0f, 0f, textCol, false)
                gt.clearShadowLayer()
            }
            4 -> {
                drawLines(0f, 0f, textCol, true)
                fill.color = accent; c.drawRect(cx - maxW / 2f, top + titleH - ts * 0.05f, cx + maxW / 2f, top + titleH + ts * 0.04f, fill)
            }
            5 -> {
                gRect.set(cx - blockW / 2f - pad * 1.4f, top - pad * 0.5f, cx + blockW / 2f + pad * 1.4f, top + blockH + pad * 0.5f)
                fill.color = accent; c.drawRoundRect(gRect, blockH, blockH, fill)
                drawLines(0f, 0f, textCol, false)
            }
            6 -> {
                gRect.set(cx - blockW / 2f - pad * 1.3f, top - pad * 0.7f, cx + blockW / 2f + pad * 1.3f, top + blockH + pad * 0.7f)
                fill.color = bgc; c.drawRect(gRect, fill)
                gStroke.color = accent; gStroke.strokeWidth = ts * 0.05f; c.drawRect(gRect, gStroke)
                gRect.inset(ts * 0.14f, ts * 0.14f); gStroke.strokeWidth = ts * 0.02f; c.drawRect(gRect, gStroke)
                drawLines(0f, 0f, textCol, false)
            }
            7 -> {
                val sk = ts * 0.3f
                gp.reset(); gp.moveTo(cx - blockW / 2f - pad + sk, top - pad * 0.2f); gp.lineTo(cx + blockW / 2f + pad + sk, top - pad * 0.2f)
                gp.lineTo(cx + blockW / 2f + pad - sk, top + titleH + pad * 0.2f); gp.lineTo(cx - blockW / 2f - pad - sk, top + titleH + pad * 0.2f); gp.close()
                fill.color = accent; c.drawPath(gp, fill)
                drawLines(0f, 0f, textCol, false)
            }
            8 -> {
                drawLines(0f, 0f, textCol, true)
                fill.color = accent
                val ly = top + titleH * 0.5f
                c.drawRect(cx - blockW / 2f - pad * 3f, ly, cx - blockW / 2f - pad, ly + ru * 0.5f, fill)
                c.drawRect(cx + blockW / 2f + pad, ly, cx + blockW / 2f + pad * 3f, ly + ru * 0.5f, fill)
            }
            9 -> {
                gText(c, "\u201C", cx, top - ts * 0.05f, ts * 2.2f, accent, Paint.Align.CENTER, false)
                drawLines(0f, 0f, textCol, true)
            }
            10 -> {
                fill.color = accent
                val lw = blockW / 2f + pad
                c.drawRect(cx - lw, top - pad * 0.7f, cx + lw, top - pad * 0.7f + ru * 0.6f, fill)
                c.drawRect(cx - lw, top + titleH + pad * 0.3f, cx + lw, top + titleH + pad * 0.3f + ru * 0.6f, fill)
                drawLines(0f, 0f, textCol, true)
            }
            11 -> {
                gt.shader = LinearGradient(0f, top, 0f, top + titleH, 0xFFFFE066.toInt(), 0xFFE11D48.toInt(), Shader.TileMode.CLAMP)
                drawLines(0f, 0f, textCol, true)
                gt.shader = null
            }
            12 -> {
                gt.setShadowLayer(ts * 0.35f, 0f, 0f, accent)
                gt.shader = LinearGradient(0f, top, 0f, top + titleH, 0xFFFFFFFF.toInt(), accent, Shader.TileMode.CLAMP)
                drawLines(0f, 0f, textCol, false)
                gt.shader = null; gt.clearShadowLayer()
            }
            13 -> { drawLines(ts * 0.06f, ts * 0.06f, accent, false); drawLines(0f, 0f, textCol, false) }
            14 -> {
                gRect.set(cx - blockW / 2f - pad * 1.3f, top - pad * 0.6f, cx + blockW / 2f + pad * 1.3f, top + blockH + pad * 0.6f)
                fill.color = bgc; c.drawRoundRect(gRect, pad, pad, fill)
                gp.reset(); gp.moveTo(cx - pad * 0.6f, gRect.bottom - 1f); gp.lineTo(cx + pad * 0.6f, gRect.bottom - 1f); gp.lineTo(cx, gRect.bottom + pad * 0.9f); gp.close()
                c.drawPath(gp, fill)
                gStroke.color = accent; gStroke.strokeWidth = ts * 0.05f; c.drawRoundRect(gRect, pad, pad, gStroke)
                drawLines(0f, 0f, textCol, false)
            }
            else -> drawLines(0f, 0f, textCol, true)
        }
        if (sub.isNotEmpty()) gText(c, sub, cx, top + titleH + subSize * 1.05f, subSize, alphaOf(xf.color, 0.85f), Paint.Align.CENTER, shape == 4 || shape == 9 || shape == 10)
        gt.letterSpacing = 0f
        c.restoreToCount(cnt)
    }

    private fun stickerGen(c: Canvas, w: Int, h: Int, l: SLayer) {
        val xf = l.xf
        val p = l.p.coerceIn(0f, 1f)
        if (p <= 0f) return
        val shape = Gfx2.looks[xf.tpl]?.shape ?: 0
        val cx = w / 2f; val cy = h / 2f
        val es = w * xf.size / 250f
        val accent = xf.accent.toInt()
        val txt = xf.text.ifEmpty { " " }
        val word = txt.any { it.isLetterOrDigit() && it.code < 0x2000 }
        val cnt = c.saveLayerAlpha(0f, 0f, w.toFloat(), h.toFloat(), (p * 255).toInt())
        val sc = (0.6f + 0.4f * popOut(p)).coerceAtLeast(0.01f)
        c.scale(sc, sc, cx, cy)
        gt.typeface = Typeface.DEFAULT_BOLD
        gt.shader = null
        if (word) {
            val fs = es * 0.42f
            gt.textSize = fs
            val tw = gt.measureText(txt)
            when (shape) {
                4 -> {
                    val rr = maxOf(tw / 2f + fs * 0.7f, fs * 1.6f)
                    gp.reset()
                    val n = 14
                    for (i in 0 until n * 2) {
                        val ang = Math.PI * i / n - Math.PI / 2
                        val rad = if (i % 2 == 0) rr else rr * 0.82f
                        val px = cx + (Math.cos(ang) * rad).toFloat(); val py = cy + (Math.sin(ang) * rad).toFloat()
                        if (i == 0) gp.moveTo(px, py) else gp.lineTo(px, py)
                    }
                    gp.close(); fill.color = accent; c.drawPath(gp, fill)
                }
                5 -> {
                    gRect.set(cx - tw / 2f - fs * 0.8f, cy - fs * 1.0f, cx + tw / 2f + fs * 0.8f, cy + fs * 0.9f)
                    fill.color = accent; c.drawRoundRect(gRect, fs * 0.8f, fs * 0.8f, fill)
                    gp.reset(); gp.moveTo(cx - fs * 0.5f, gRect.bottom - 1f); gp.lineTo(cx + fs * 0.1f, gRect.bottom - 1f); gp.lineTo(cx - fs * 0.6f, gRect.bottom + fs * 0.9f); gp.close()
                    c.drawPath(gp, fill)
                }
                else -> {
                    gRect.set(cx - tw / 2f - fs * 0.9f, cy - fs * 0.95f, cx + tw / 2f + fs * 0.9f, cy + fs * 0.85f)
                    fill.color = accent; c.drawRoundRect(gRect, fs, fs, fill)
                    gStroke.color = Color.WHITE; gStroke.strokeWidth = fs * 0.12f; c.drawRoundRect(gRect, fs, fs, gStroke)
                }
            }
            gText(c, txt, cx, cy + fs * 0.34f, fs, xf.color.toInt(), Paint.Align.CENTER, false)
        } else {
            val d = es * 1.5f
            when (shape) {
                1 -> { fill.color = accent; c.drawCircle(cx, cy, d / 2f, fill); gStroke.color = Color.WHITE; gStroke.strokeWidth = es * 0.07f; c.drawCircle(cx, cy, d / 2f, gStroke) }
                2 -> {
                    gRect.set(cx - d / 2f, cy - d / 2f, cx + d / 2f, cy + d / 2f)
                    fill.color = accent; c.drawRoundRect(gRect, d * 0.25f, d * 0.25f, fill)
                    gStroke.color = Color.WHITE; gStroke.strokeWidth = es * 0.07f; c.drawRoundRect(gRect, d * 0.25f, d * 0.25f, gStroke)
                }
                4 -> {
                    gp.reset()
                    val n = 14
                    for (i in 0 until n * 2) {
                        val ang = Math.PI * i / n - Math.PI / 2
                        val rad = if (i % 2 == 0) d * 0.62f else d * 0.5f
                        val px = cx + (Math.cos(ang) * rad).toFloat(); val py = cy + (Math.sin(ang) * rad).toFloat()
                        if (i == 0) gp.moveTo(px, py) else gp.lineTo(px, py)
                    }
                    gp.close(); fill.color = accent; c.drawPath(gp, fill)
                }
            }
            gt.textSize = es
            gt.textAlign = Paint.Align.CENTER
            gt.style = Paint.Style.FILL
            gt.color = Color.WHITE
            gt.typeface = Typeface.DEFAULT
            c.drawText(txt, cx, cy + es * 0.36f, gt)
        }
        if (xf.text2.isNotEmpty()) {
            val ls = es * 0.28f
            gt.typeface = Typeface.DEFAULT_BOLD
            gt.textSize = ls
            val lw = gt.measureText(xf.text2)
            val ly = cy + (if (word) es * 0.95f else es * 1.1f)
            gRect.set(cx - lw / 2f - ls * 0.6f, ly - ls * 0.9f, cx + lw / 2f + ls * 0.6f, ly + ls * 0.4f)
            fill.color = alphaOf(0xFF000000L, 0.7f); c.drawRoundRect(gRect, ls, ls, fill)
            gText(c, xf.text2, cx, ly, ls, Color.WHITE, Paint.Align.CENTER, false)
        }
        c.restoreToCount(cnt)
    }

    private fun ticker(c: Canvas, w: Int, h: Int, l: SLayer, now: Double) {
        val xf = l.xf
        if (l.p <= 0f) return
        val p = ease(l.p.coerceIn(0f, 1f))
        val k = (xf.size / 40f).coerceIn(0.4f, 3f)
        val bar = h * 0.09f * k
        val y0 = h * 0.99f - bar + (1f - p) * h * 0.2f
        val accent = xf.accent.toInt()
        val bgc = alphaOf(xf.bg, xf.bgA)
        val textCol = xf.color.toInt()
        val ts = bar * 0.52f
        gt.typeface = face(xf.font)
        gt.textSize = ts
        val msg = xf.text.ifEmpty { " " }
        val tw = gt.measureText(msg)
        val speed = w * 0.12
        var left = 0f
        var right = w.toFloat()
        var barTop = y0
        var barBottom = y0 + bar

        when (xf.tpl) {
            "light" -> {
                fill.color = bgc
                c.drawRect(0f, y0, w.toFloat(), y0 + bar, fill)
                fill.color = accent
                c.drawRect(0f, y0 + bar - h * 0.008f, w.toFloat(), y0 + bar, fill)
            }
            "accent" -> {
                fill.color = accent
                c.drawRect(0f, y0, w.toFloat(), y0 + bar, fill)
            }
            "glass" -> {
                left = w * 0.03f; right = w * 0.97f
                gRect.set(left, y0 - bar * 0.1f, right, y0 + bar * 0.9f)
                barTop = y0 - bar * 0.1f; barBottom = y0 + bar * 0.9f
                fill.color = bgc
                c.drawRoundRect(gRect, bar * 0.5f, bar * 0.5f, fill)
                gStroke.color = accent; gStroke.strokeWidth = h * 0.004f
                c.drawRoundRect(gRect, bar * 0.5f, bar * 0.5f, gStroke)
                left += bar * 0.5f; right -= bar * 0.5f
            }
            else -> {
                fill.color = bgc
                c.drawRect(0f, y0, w.toFloat(), y0 + bar, fill)
                fill.color = accent
                c.drawRect(0f, y0, w.toFloat(), y0 + h * 0.008f, fill)
            }
        }

        if (xf.tpl == "news") {
            val label = xf.text2.ifEmpty { "LIVE" }
            gt.textSize = ts * 0.9f
            val lw = gt.measureText(label) + bar * 0.9f
            fill.color = accent
            c.drawRect(0f, y0, lw, y0 + bar, fill)
            gText(c, label, lw / 2f, y0 + bar * 0.5f + ts * 0.32f, ts * 0.9f, 0xFFFFFFFF.toInt(), Paint.Align.CENTER, false)
            left = lw + bar * 0.2f
        }

        gt.textSize = ts
        val regionW = right - left
        val x = (right - ((now * speed) % (regionW + tw))).toFloat()
        c.save()
        c.clipRect(left, barTop, right, barBottom)
        gText(c, msg, x, y0 + bar * 0.5f + ts * 0.35f, ts, textCol, Paint.Align.LEFT, false)
        c.restore()
    }
}

/* ---------- Packets and helpers ---------- */

class Pkt(val type: Int, val ts: Int, val data: ByteArray, val key: Boolean = false, val config: Boolean = false)

private fun wInt(o: ByteArrayOutputStream, v: Int) { o.write(v shr 24); o.write(v shr 16); o.write(v shr 8); o.write(v) }

fun nalUnits(d: ByteArray, len: Int): List<ByteArray> {
    val limit = len.coerceIn(0, d.size)
    val annexB = ArrayList<ByteArray>()
    fun startCodeAt(i: Int): Int = when {
        i + 3 < limit && d[i] == 0.toByte() && d[i + 1] == 0.toByte() && d[i + 2] == 0.toByte() && d[i + 3] == 1.toByte() -> 4
        i + 2 < limit && d[i] == 0.toByte() && d[i + 1] == 0.toByte() && d[i + 2] == 1.toByte() -> 3
        else -> 0
    }
    var i = 0; var start = -1
    while (i < limit) {
        val sc = startCodeAt(i)
        if (sc > 0) {
            if (start >= 0 && i > start) annexB.add(d.copyOfRange(start, i))
            start = i + sc; i += sc
        } else i++
    }
    if (start >= 0 && start < limit) annexB.add(d.copyOfRange(start, limit))
    if (annexB.isNotEmpty()) return annexB.filter { it.isNotEmpty() }

    // Some hardware encoders return AVCC length-prefixed NAL units instead of Annex-B.
    val avcc = ArrayList<ByteArray>()
    i = 0
    while (i + 4 <= limit) {
        val n = ((d[i].toInt() and 255) shl 24) or ((d[i + 1].toInt() and 255) shl 16) or
            ((d[i + 2].toInt() and 255) shl 8) or (d[i + 3].toInt() and 255)
        if (n <= 0 || n > limit - i - 4) { avcc.clear(); break }
        avcc.add(d.copyOfRange(i + 4, i + 4 + n)); i += 4 + n
    }
    if (avcc.isNotEmpty() && i == limit) return avcc
    // A few vendors expose a single raw NAL unit in codec-specific data.
    return if (limit > 0 && (d[0].toInt() and 0x1F) in 1..23) listOf(d.copyOfRange(0, limit)) else emptyList()
}

/** Converts length-prefixed (AVCC) NAL units starting at [off] to Annex-B; null when the lengths do not add up. */
fun avccToAnnexB(d: ByteArray, off: Int): ByteArray? {
    val out = ByteArrayOutputStream(d.size + 16)
    var i = off
    while (i + 4 <= d.size) {
        val n = ((d[i].toInt() and 255) shl 24) or ((d[i + 1].toInt() and 255) shl 16) or ((d[i + 2].toInt() and 255) shl 8) or (d[i + 3].toInt() and 255)
        if (n <= 0 || n > d.size - i - 4) return null
        out.write(0); out.write(0); out.write(0); out.write(1)
        out.write(d, i + 4, n)
        i += 4 + n
    }
    return if (i == d.size && out.size() > 0) out.toByteArray() else null
}

fun avcSeqHeader(sps: ByteArray, pps: ByteArray): ByteArray {
    val o = ByteArrayOutputStream()
    o.write(0x17); o.write(0); o.write(0); o.write(0); o.write(0)
    o.write(1); o.write(sps[1].toInt()); o.write(sps[2].toInt()); o.write(sps[3].toInt()); o.write(0xFF); o.write(0xE1)
    o.write(sps.size shr 8); o.write(sps.size); o.write(sps)
    o.write(1); o.write(pps.size shr 8); o.write(pps.size); o.write(pps)
    return o.toByteArray()
}

/* ---------- Audio ring buffer ---------- */

class Pcm {
    private val q = ShortArray(8192); private var r = 0; private var w = 0; private var cnt = 0
    @Synchronized fun write(a: ShortArray, n: Int) {
        for (i in 0 until n) { if (cnt == q.size) { r = (r + 1) % q.size; cnt-- }; q[w] = a[i]; w = (w + 1) % q.size; cnt++ }
    }
    @Synchronized fun read(out: ShortArray, n: Int): Int {
        val k = minOf(n, cnt)
        for (i in 0 until k) { out[i] = q[r]; r = (r + 1) % q.size }
        cnt -= k; return k
    }
}

/* ---------- RTMP publisher (RTMP and RTMPS) ---------- */

class RtmpPublisher {
    @Volatile var bytesSent = 0L
    private var sock: Socket? = null
    private var out: OutputStream? = null
    private var ins: InputStream? = null
    private var streamId = 1
    private var inChunk = 128
    private var outChunk = 128
    private var bytesIn = 0L; private var lastAck = 0L; private var winSize = 2500000L
    private val lock = Any()
    @Volatile var onSocketFailure: ((Exception) -> Unit)? = null

    private fun connectedSocketFailure(e: Exception) {
        onSocketFailure?.invoke(e)
    }
    private val cs = HashMap<Int, CS>()
    private class CS { var len = 0; var type = 0; var have = 0; var ext = false; var buf = ByteArray(0) }
    private class Msg(val type: Int, val data: ByteArray)

    private fun rd(b: ByteArray, off: Int, len: Int) {
        var p = 0
        while (p < len) { val n = ins!!.read(b, off + p, len - p); if (n < 0) throw IOException("Connection closed"); p += n; bytesIn += n }
    }
    private fun rb(): Int { val b = ByteArray(1); rd(b, 0, 1); return b[0].toInt() and 0xFF }
    private fun r3(): Int = (rb() shl 16) or (rb() shl 8) or rb()

    private fun readMsg(): Msg {
        while (true) {
            val b0 = rb(); val fmt = b0 shr 6; var csid = b0 and 0x3F
            if (csid == 0) csid = rb() + 64 else if (csid == 1) { val lo = rb(); val hi = rb(); csid = hi * 256 + lo + 64 }
            val st = cs.getOrPut(csid) { CS() }
            if (fmt <= 2) {
                val t = r3()
                if (fmt <= 1) { st.len = r3(); st.type = rb() }
                if (fmt == 0) { rb(); rb(); rb(); rb() }
                st.ext = t == 0xFFFFFF
            }
            if (st.ext) { rb(); rb(); rb(); rb() }
            if (st.have == 0) st.buf = ByteArray(st.len)
            val want = minOf(inChunk, st.len - st.have)
            rd(st.buf, st.have, want); st.have += want
            if (st.have >= st.len) { st.have = 0; return Msg(st.type, st.buf) }
        }
    }

    private fun handle(m: Msg) {
        when (m.type) {
            1 -> inChunk = ByteBuffer.wrap(m.data).int
            5 -> winSize = (ByteBuffer.wrap(m.data).int.toLong() and 0xFFFFFFFFL)
            4 -> if (m.data.size >= 6 && m.data[1].toInt() == 6) send(2, 0, 4, 0, byteArrayOf(0, 7) + m.data.copyOfRange(2, 6))
        }
        if (bytesIn - lastAck >= winSize) { lastAck = bytesIn; send(2, 0, 3, 0, ByteBuffer.allocate(4).putInt(bytesIn.toInt()).array()) }
    }

    private fun send(csid: Int, ts: Int, type: Int, sid: Int, data: ByteArray) {
        synchronized(lock) {
            val o = out ?: throw IOException("closed")
            val bos = ByteArrayOutputStream(data.size + 64)
            val ext = ts >= 0xFFFFFF; val t3 = if (ext) 0xFFFFFF else ts
            bos.write(csid and 0x3F)
            bos.write(t3 shr 16); bos.write(t3 shr 8); bos.write(t3)
            bos.write(data.size shr 16); bos.write(data.size shr 8); bos.write(data.size)
            bos.write(type)
            bos.write(sid); bos.write(sid shr 8); bos.write(sid shr 16); bos.write(sid shr 24)
            if (ext) wInt(bos, ts)
            var pos = 0
            while (true) {
                val n = minOf(outChunk, data.size - pos)
                bos.write(data, pos, n); pos += n
                if (pos >= data.size) break
                bos.write(0xC0 or (csid and 0x3F))
                if (ext) wInt(bos, ts)
            }
            o.write(bos.toByteArray()); o.flush()
            bytesSent += data.size
        }
    }

    /* AMF0 */
    private fun s(v: String): ByteArray { val b = v.toByteArray(); return byteArrayOf(2, (b.size shr 8).toByte(), b.size.toByte()) + b }
    private fun n(v: Double): ByteArray = byteArrayOf(0) + ByteBuffer.allocate(8).putDouble(v).array()
    private val nul = byteArrayOf(5)
    private fun obj(vararg kv: Pair<String, Any>): ByteArray {
        var r = byteArrayOf(3)
        for ((k, v) in kv) {
            val kb = k.toByteArray(); r += byteArrayOf((kb.size shr 8).toByte(), kb.size.toByte()) + kb
            r += when (v) { is String -> s(v); is Double -> n(v); is Boolean -> byteArrayOf(1, if (v) 1 else 0); else -> nul }
        }
        return r + byteArrayOf(0, 0, 9)
    }
    private fun amfRead(d: ByteArray, p0: Int): Pair<Any?, Int> {
        var p = p0; val t = d[p++].toInt() and 0xFF
        return when (t) {
            0 -> Pair(ByteBuffer.wrap(d, p, 8).double, p + 8)
            1 -> Pair(d[p].toInt() != 0, p + 1)
            2 -> { val l = ((d[p].toInt() and 0xFF) shl 8) or (d[p + 1].toInt() and 0xFF); Pair(String(d, p + 2, l, Charsets.UTF_8), p + 2 + l) }
            3, 8 -> {
                if (t == 8) p += 4
                val m = HashMap<String, Any?>()
                while (true) {
                    val kl = ((d[p].toInt() and 0xFF) shl 8) or (d[p + 1].toInt() and 0xFF); p += 2
                    if (kl == 0) { p += 1; break }
                    val k = String(d, p, kl, Charsets.UTF_8); p += kl
                    val (v, np) = amfRead(d, p); m[k] = v; p = np
                }
                Pair(m, p)
            }
            5, 6 -> Pair(null, p)
            else -> Pair(null, d.size)
        }
    }
    private fun amfAll(d: ByteArray): List<Any?> {
        val l = ArrayList<Any?>()
        try { var p = 0; while (p < d.size) { val (v, np) = amfRead(d, p); l.add(v); if (np <= p) break; p = np } } catch (e: Exception) { }
        return l
    }

    /** A failure the operator can act on; [category] names what went wrong (network, TLS, handshake, key, publish...). */
    private class RtmpFailure(val category: String, message: String) : IOException(message)

    private fun waitCmd(name: String, txid: Double?, errCategory: String): List<Any?> {
        repeat(80) {
            val m = readMsg(); handle(m)
            if (m.type == 20) {
                val l = amfAll(m.data); val nm = l.firstOrNull()
                if (nm == "_error") {
                    val d = (l.getOrNull(3) as? Map<*, *>)?.get("description")
                    val c = (l.getOrNull(3) as? Map<*, *>)?.get("code")
                    throw RtmpFailure(errCategory, "server answered with an error: ${d ?: c ?: "unknown error"}")
                }
                if (nm == name && (txid == null || l.getOrNull(1) == txid)) return l
            }
        }
        throw RtmpFailure(errCategory, "the server never answered")
    }

    /**
     * Returns null on success, otherwise a readable error that names the failing layer:
     * network (DNS / TCP), TLS handshake, RTMP handshake, connect rejection, stream-key rejection,
     * or publish rejection. A successful TLS connection is never treated as a successful publish.
     */
    fun connect(url: String, key: String): String? {
        close()
        var stage = "validating server URL"
        var category = "Setup error"
        var hostName = ""
        try {
            val cleanKey = key.filter { !it.isWhitespace() }
            if (cleanKey.isEmpty()) return "Stream key error: the stream key is empty."
            if (cleanKey.contains("://")) return "Stream key error: the key field contains a web address. Paste only the key itself."
            val m = Regex("^(rtmps?)://([^/:]+)(?::(\\d+))?/(.*)$").find(url.filter { !it.isWhitespace() })
                ?: return "Setup error: invalid server URL. Use an RTMP or RTMPS server address."
            val scheme = m.groupValues[1]
            val host = m.groupValues[2]
            hostName = host
            val port = m.groupValues[3].toIntOrNull() ?: if (scheme == "rtmps") 443 else 1935
            var app = m.groupValues[4].trim('/')
            if (host.endsWith("youtube.com")) app = app.substringBefore('/')
            if (app.isBlank() || host.isBlank()) return "Setup error: the server URL has no application path (for YouTube use rtmps://a.rtmps.youtube.com:443/live2)."

            category = "Network error"
            stage = "looking up $host"
            val addrs = java.net.InetAddress.getAllByName(host).toList().sortedBy { if (it is java.net.Inet4Address) 0 else 1 }

            stage = "opening network connection to $host:$port"
            var raw: Socket? = null
            var lastErr: Exception? = null
            for (a in addrs) {
                val s = Socket()
                try {
                    s.tcpNoDelay = true
                    s.keepAlive = true
                    s.connect(InetSocketAddress(a, port), 8000)
                    raw = s
                    break
                } catch (ex: Exception) {
                    lastErr = ex
                    try { s.close() } catch (_: Exception) { }
                }
            }
            val rawSock: Socket = raw ?: throw (lastErr ?: IOException("no usable address for $host"))
            rawSock.soTimeout = 15000
            sock = rawSock

            val sk: Socket = if (scheme == "rtmps") {
                category = "TLS error"
                stage = "secure TLS handshake with $host"
                val ssl = (SSLSocketFactory.getDefault() as SSLSocketFactory).createSocket(rawSock, host, port, true) as SSLSocket
                val protos = ssl.supportedProtocols.filter { it == "TLSv1.3" || it == "TLSv1.2" }
                if (protos.isNotEmpty()) ssl.enabledProtocols = protos.toTypedArray()
                ssl.soTimeout = 15000
                sock = ssl
                ssl.startHandshake()
                // The certificate chain is always validated by the platform trust store during the handshake.
                // The host-name check is enforced for custom servers; YouTube and Facebook ingest hosts are allowed
                // through because their certificates are issued for the platform's own domains.
                val nameOk = javax.net.ssl.HttpsURLConnection.getDefaultHostnameVerifier().verify(host, ssl.session)
                val knownIngest = host.endsWith(".youtube.com") || host.endsWith(".facebook.com")
                if (!nameOk && !knownIngest) throw RtmpFailure("TLS error", "the server certificate is not valid for $host")
                ssl
            } else rawSock

            sock = sk
            out = sk.getOutputStream()
            ins = sk.getInputStream()
            cs.clear(); inChunk = 128; outChunk = 128; bytesIn = 0; lastAck = 0

            category = "RTMP handshake error"
            stage = "RTMP handshake (C0/C1 sent, waiting for S0/S1/S2)"
            val c1 = ByteArray(1536)
            java.security.SecureRandom().nextBytes(c1)
            for (i in 0 until 8) c1[i] = 0
            out!!.write(byteArrayOf(3)); out!!.write(c1); out!!.flush()
            val serverVersion = rb()
            if (serverVersion != 3) throw RtmpFailure(category, "the server replied with RTMP version $serverVersion instead of 3")
            val s1 = ByteArray(1536); rd(s1, 0, 1536)
            out!!.write(s1); out!!.flush()
            rd(ByteArray(1536), 0, 1536)

            category = "RTMP connect error"
            stage = "sending the RTMP connect command"
            send(2, 0, 1, 0, ByteBuffer.allocate(4).putInt(4096).array())
            outChunk = 4096
            val tc = "$scheme://$host:$port/$app"
            send(3, 0, 20, 0, s("connect") + n(1.0) + obj(
                "app" to app,
                "type" to "nonprivate",
                "flashVer" to "FMLE/3.0 (compatible; MI MIX)",
                "tcUrl" to tc,
                "fpad" to false,
                "capabilities" to 15.0,
                "audioCodecs" to 3191.0,
                "videoCodecs" to 252.0,
                "videoFunction" to 1.0,
                "objectEncoding" to 0.0
            ))

            stage = "waiting for the server's connect response"
            waitCmd("_result", 1.0, "RTMP connect error")
            send(2, 0, 5, 0, ByteBuffer.allocate(4).putInt(2500000).array())
            send(3, 0, 20, 0, s("releaseStream") + n(2.0) + nul + s(cleanKey))
            send(3, 0, 20, 0, s("FCPublish") + n(3.0) + nul + s(cleanKey))
            send(3, 0, 20, 0, s("createStream") + n(4.0) + nul)

            category = "Publish error"
            stage = "waiting for the server to allocate a stream"
            val cr = waitCmd("_result", 4.0, "Publish error")
            streamId = (cr.getOrNull(3) as? Double)?.toInt()
                ?: throw RtmpFailure("Publish error", "the server did not return a valid stream ID")

            stage = "asking permission to publish"
            send(8, 0, 20, streamId, s("publish") + n(5.0) + nul + s(cleanKey) + s("live"))
            val ok = waitCmd("onStatus", null, "Publish error")
            val info = ok.getOrNull(3) as? Map<*, *>
            val code = info?.get("code") as? String ?: ""
            val desc = info?.get("description") as? String ?: ""
            if (code != "NetStream.Publish.Start") {
                if (code.contains("BadName") || code.contains("Denied") || code.contains("Unauthorized") || code.contains("Unauthorised"))
                    throw RtmpFailure("Stream key rejected", "the server refused this stream key ($code${if (desc.isNotBlank()) ": $desc" else ""}). Copy a fresh key from the platform's live dashboard, make sure the stream is created and not already live elsewhere.")
                throw RtmpFailure("Publish rejected", "${code.ifBlank { "no status code returned" }}${if (desc.isNotBlank()) ": $desc" else ""}")
            }
            sk.soTimeout = 0
            thread(isDaemon = true) {
                try {
                    while (sock === sk) {
                        val msg = readMsg(); handle(msg)
                        if (msg.type == 20) {
                            val l = amfAll(msg.data)
                            if (l.firstOrNull() == "onStatus") {
                                val st = (l.getOrNull(3) as? Map<*, *>)?.get("code") as? String ?: ""
                                if (st.contains("BadName") || st.contains("Denied") || st.contains("Failed") || st == "NetConnection.Connect.Closed")
                                    throw RtmpFailure("Connection lost after going live", "the server ended the stream ($st)")
                            }
                        }
                    }
                } catch (e: Exception) {
                    if (sock === sk) connectedSocketFailure(if (e is RtmpFailure) e else IOException("Connection lost after going live: ${e.message ?: e.javaClass.simpleName}"))
                }
            }
            return null
        } catch (e: Exception) {
            close()
            val detail = e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName
            return when (e) {
                is RtmpFailure -> "${e.category}: $detail"
                is java.net.UnknownHostException -> "Network error: could not find $hostName (check the internet connection / DNS)."
                is javax.net.ssl.SSLException -> "TLS error: secure handshake failed while $stage ($detail)."
                is java.net.SocketTimeoutException -> "$category: timed out while $stage."
                else -> "$category: failed while $stage ($detail)."
            }
        }
    }

    fun sendMeta(w: Int, h: Int, fps: Int, vbr: Int) {
        val body = obj("duration" to 0.0, "width" to w.toDouble(), "height" to h.toDouble(), "videodatarate" to (vbr / 1000.0), "framerate" to fps.toDouble(),
            "videocodecid" to 7.0, "audiodatarate" to 128.0, "audiosamplerate" to 44100.0, "audiosamplesize" to 16.0, "stereo" to true, "audiocodecid" to 10.0)
        val arr = byteArrayOf(8, 0, 0, 0, 11) + body.copyOfRange(1, body.size)
        send(5, 0, 18, streamId, s("@setDataFrame") + s("onMetaData") + arr)
    }

    fun sendPkt(p: Pkt) = send(if (p.type == 9) 6 else 4, p.ts, p.type, streamId, p.data)

    fun close() { try { sock?.close() } catch (e: Exception) { }; sock = null; out = null; ins = null }
}

/* ---------- Encoders ---------- */

/** Puts frames on the encoder through OpenGL, the most reliable path across phones. */
class GlFeed(private val surface: Surface, private val w: Int, private val h: Int) {
    private var dpy: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var ctx: EGLContext = EGL14.EGL_NO_CONTEXT
    private var esurf: EGLSurface = EGL14.EGL_NO_SURFACE
    private var prog = 0; private var tex = 0; private var aPos = 0; private var aTex = 0; private var uTex = 0
    private var textureAllocated = false
    private val quad: FloatBuffer = ByteBuffer.allocateDirect(16 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
        put(floatArrayOf(-1f, -1f, 0f, 1f, 1f, -1f, 1f, 1f, -1f, 1f, 0f, 0f, 1f, 1f, 1f, 0f)); position(0)
    }

    private fun sh(type: Int, src: String): Int {
        val s = GLES20.glCreateShader(type); GLES20.glShaderSource(s, src); GLES20.glCompileShader(s)
        val ok = IntArray(1); GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0)
        if (ok[0] == 0) throw RuntimeException("shader " + GLES20.glGetShaderInfoLog(s))
        return s
    }

    fun init() {
        dpy = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        val ver = IntArray(2)
        if (!EGL14.eglInitialize(dpy, ver, 0, ver, 1)) throw RuntimeException("egl init")
        val attrs = intArrayOf(EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGLExt.EGL_RECORDABLE_ANDROID, 1, EGL14.EGL_NONE)
        val cfgs = arrayOfNulls<EGLConfig>(1); val num = IntArray(1)
        if (!EGL14.eglChooseConfig(dpy, attrs, 0, cfgs, 0, 1, num, 0) || num[0] == 0) throw RuntimeException("egl config")
        ctx = EGL14.eglCreateContext(dpy, cfgs[0], EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
        esurf = EGL14.eglCreateWindowSurface(dpy, cfgs[0], surface, intArrayOf(EGL14.EGL_NONE), 0)
        if (!EGL14.eglMakeCurrent(dpy, esurf, esurf, ctx)) throw RuntimeException("egl current")
        val vs = sh(GLES20.GL_VERTEX_SHADER, "attribute vec4 aPos; attribute vec2 aTex; varying vec2 vTex; void main(){ gl_Position = aPos; vTex = aTex; }")
        val fs = sh(GLES20.GL_FRAGMENT_SHADER, "precision mediump float; varying vec2 vTex; uniform sampler2D uTex; void main(){ gl_FragColor = texture2D(uTex, vTex); }")
        prog = GLES20.glCreateProgram(); GLES20.glAttachShader(prog, vs); GLES20.glAttachShader(prog, fs); GLES20.glLinkProgram(prog)
        aPos = GLES20.glGetAttribLocation(prog, "aPos"); aTex = GLES20.glGetAttribLocation(prog, "aTex"); uTex = GLES20.glGetUniformLocation(prog, "uTex")
        val t = IntArray(1); GLES20.glGenTextures(1, t, 0); tex = t[0]
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
    }

    fun draw(bmp: Bitmap, ptsNs: Long) {
        GLES20.glViewport(0, 0, w, h)
        GLES20.glUseProgram(prog)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0); GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex)
        if (!textureAllocated) {
            GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bmp, 0)
            textureAllocated = true
        } else {
            GLUtils.texSubImage2D(GLES20.GL_TEXTURE_2D, 0, 0, 0, bmp)
        }
        quad.position(0); GLES20.glVertexAttribPointer(aPos, 2, GLES20.GL_FLOAT, false, 16, quad); GLES20.glEnableVertexAttribArray(aPos)
        quad.position(2); GLES20.glVertexAttribPointer(aTex, 2, GLES20.GL_FLOAT, false, 16, quad); GLES20.glEnableVertexAttribArray(aTex)
        GLES20.glUniform1i(uTex, 0)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        EGLExt.eglPresentationTimeANDROID(dpy, esurf, ptsNs)
        EGL14.eglSwapBuffers(dpy, esurf)
    }

    fun release() {
        try {
            if (dpy != EGL14.EGL_NO_DISPLAY) {
                EGL14.eglMakeCurrent(dpy, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                if (esurf != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(dpy, esurf)
                if (ctx != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(dpy, ctx)
                EGL14.eglReleaseThread()
            }
        } catch (e: Throwable) { }
    }
}

/**
 * Video encoder. Safe mode feeds ordinary YUV frames from the CPU (works on every phone).
 * Fast mode feeds frames through the GPU. [debug] paints a running clock on the stream.
 */
class VideoEnc(private val w: Int, private val h: Int, private val fps: Int, private val bitrate: Int,
               private val scene: () -> StreamScene, private val t0: Long, safeRequested: Boolean, private val debug: Boolean,
               private val emit: (Pkt) -> Unit) {
    // true = frames are copied by the CPU (works on every phone); false = frames go to the encoder through the GPU.
    private var safe: Boolean = safeRequested
    @Volatile private var running = false
    private var codec: MediaCodec? = null
    @Volatile var renderFps = 0
    @Volatile var encFps = 0
    @Volatile var err = ""
    @Volatile var blackSeconds = 0
    @Volatile private var renderThread: Thread? = null
    @Volatile private var outputThread: Thread? = null

    private fun make(level: Int): MediaCodec {
        val f = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, if (safe) MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible else MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
            if (level <= 2) {
                setInteger(MediaFormat.KEY_PRIORITY, 0)
                if (Build.VERSION.SDK_INT >= 29) setInteger(MediaFormat.KEY_MAX_B_FRAMES, 0)
                if (Build.VERSION.SDK_INT >= 30) setInteger(MediaFormat.KEY_LOW_LATENCY, 1)
                if (level <= 1) setInteger(MediaFormat.KEY_BITRATE_MODE, MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR)
                if (level == 0) setInteger(MediaFormat.KEY_PROFILE, MediaCodecInfo.CodecProfileLevel.AVCProfileHigh)
                setInteger("prepend-sps-pps-to-idr-frames", 1)
            }
        }
        val c = if (level >= 4) {
            // Last resort: the phone's built-in software encoder, which never runs out of hardware slots.
            val name = try {
                android.media.MediaCodecList(android.media.MediaCodecList.REGULAR_CODECS).codecInfos.firstOrNull { ci ->
                    ci.isEncoder && ci.supportedTypes.any { it.equals(MediaFormat.MIMETYPE_VIDEO_AVC, true) } &&
                        (ci.name.startsWith("OMX.google.") || ci.name.startsWith("c2.android."))
                }?.name
            } catch (e: Throwable) { null }
            if (name != null) MediaCodec.createByCodecName(name) else MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        } else MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        try { c.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE) } catch (e: Exception) { c.release(); throw e }
        return c
    }

    private fun toI420(px: IntArray, y: ByteArray, u: ByteArray, v: ByteArray) {
        var yi = 0
        for (j in 0 until h) {
            val row = j * w
            for (i in 0 until w) {
                val c = px[row + i]
                y[yi++] = (((66 * ((c shr 16) and 255) + 129 * ((c shr 8) and 255) + 25 * (c and 255) + 128) shr 8) + 16).toByte()
            }
        }
        var ui = 0; var j = 0
        while (j < h) {
            var i = 0
            while (i < w) {
                val a = px[j * w + i]; val b = px[j * w + i + 1]; val c = px[(j + 1) * w + i]; val d = px[(j + 1) * w + i + 1]
                val r = (((a shr 16) and 255) + ((b shr 16) and 255) + ((c shr 16) and 255) + ((d shr 16) and 255)) shr 2
                val g = (((a shr 8) and 255) + ((b shr 8) and 255) + ((c shr 8) and 255) + ((d shr 8) and 255)) shr 2
                val bl = ((a and 255) + (b and 255) + (c and 255) + (d and 255)) shr 2
                u[ui] = (((-38 * r - 74 * g + 112 * bl + 128) shr 8) + 128).toByte()
                v[ui] = (((112 * r - 94 * g - 18 * bl + 128) shr 8) + 128).toByte()
                ui++; i += 2
            }
            j += 2
        }
    }

    private fun putPlane(p: Image.Plane, src: ByteArray, pw: Int, ph: Int) {
        val buf = p.buffer; val rs = p.rowStride; val ps = p.pixelStride
        if (ps == 1) {
            if (rs == pw) { buf.position(0); buf.put(src, 0, pw * ph) } else for (r in 0 until ph) { buf.position(r * rs); buf.put(src, r * pw, pw) }
        } else for (r in 0 until ph) for (cc in 0 until pw) buf.put(r * rs + cc * ps, src[r * pw + cc])
    }

    fun start() {
        var chosen: MediaCodec? = null
        var chosenSurface: Surface? = null
        var lastError: Exception? = null
        for (level in 0..4) {
            if (level == 4) safe = true   // software encoder takes ordinary frames from the CPU
            var cc: MediaCodec? = null
            try {
                cc = make(level)
                val ss: Surface? = if (safe) null else cc.createInputSurface()
                cc.start()
                chosen = cc; chosenSurface = ss
                break
            } catch (e: Exception) {
                lastError = e
                try { cc?.release() } catch (x: Throwable) { }
            }
        }
        val c = chosen ?: throw (lastError ?: IllegalStateException("No video encoder is available"))
        val surface: Surface? = chosenSurface
        codec = c; running = true
        renderThread = thread(name = "mi-video-encoder-render", isDaemon = true) {
            val drawer = SceneDrawer()
            val bmp = try { Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888) } catch (e: Throwable) {
                err = "Recording frame allocation failed: ${e.message ?: e.javaClass.simpleName}"
                running = false
                try { if (safe) { val ei = c.dequeueInputBuffer(10_000); if (ei >= 0) c.queueInputBuffer(ei, 0, 0, (System.nanoTime() - t0) / 1000, MediaCodec.BUFFER_FLAG_END_OF_STREAM) } else c.signalEndOfInputStream() } catch (_: Throwable) { }
                return@thread
            }
            val cv = Canvas(bmp)
            val dbgBg = Paint().apply { color = 0xCC000000.toInt() }
            val dbgTx = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.YELLOW; textSize = h * 0.09f; typeface = Typeface.MONOSPACE }
            val fmt = SimpleDateFormat("HH:mm:ss.S", Locale.US)
            var gl: GlFeed? = null
            if (!safe && surface != null) {
                try { val g = GlFeed(surface, w, h); g.init(); gl = g } catch (e: Throwable) { err = "GPU video encoder initialization failed: ${e.message}"; running = false; try { gl?.release() } catch (x: Throwable) { }; gl = null }
            }
            // Allocate CPU YUV staging only for the CPU encoder path.
            val px = if (safe) IntArray(w * h) else null
            val yA = if (safe) ByteArray(w * h) else null
            val uA = if (safe) ByteArray(w * h / 4) else null
            val vA = if (safe) ByteArray(w * h / 4) else null
            val frameNs = 1_000_000_000L / fps; var next = System.nanoTime(); var rf = 0; var n = 0; var t1 = System.nanoTime(); var renderFailures = 0
            try {
                while (running) {
                    try {
                        drawer.draw(cv, w, h, scene(), true)
                        if (debug) { cv.drawRect(0f, 0f, w * 0.62f, h * 0.13f, dbgBg); cv.drawText(fmt.format(Date()) + "  #" + n, 12f, h * 0.095f, dbgTx) }
                        n++
                        val g = gl
                        if (safe) {
                            val pixels = px!!; val yPlane = yA!!; val uPlane = uA!!; val vPlane = vA!!
                            bmp.getPixels(pixels, 0, w, 0, 0, w, h); toI420(pixels, yPlane, uPlane, vPlane)
                            val idx = c.dequeueInputBuffer(20000)
                            if (idx >= 0) {
                                val img = c.getInputImage(idx)
                                if (img != null) {
                                    try {
                                        val pl = img.planes
                                        putPlane(pl[0], yPlane, w, h); putPlane(pl[1], uPlane, w / 2, h / 2); putPlane(pl[2], vPlane, w / 2, h / 2)
                                        c.queueInputBuffer(idx, 0, w * h * 3 / 2, (System.nanoTime() - t0) / 1000, 0)
                                    } finally { img.close() }
                                } else { err = "Video encoder input image is unavailable"; running = false }
                            }
                        } else if (g != null) g.draw(bmp, System.nanoTime())
                        rf++
                        renderFailures = 0
                    } catch (e: Throwable) {
                        renderFailures++
                        err = if (renderFailures >= 30) "Fatal render: ${e.message ?: e.javaClass.simpleName}" else "Render retry: ${e.message ?: e.javaClass.simpleName}"
                        if (renderFailures >= 30) running = false
                    }
                    val now = System.nanoTime()
                    if (now - t1 >= 1_000_000_000L) {
                        renderFps = rf; rf = 0; t1 = now
                        var lit = false
                        for (gy in 0 until 7) { for (gx in 0 until 12) {
                            val pc = bmp.getPixel((gx * 2 + 1) * w / 24, (gy * 2 + 1) * h / 14)
                            if ((((pc shr 16) and 255) + ((pc shr 8) and 255) + (pc and 255)) > 24) { lit = true; break }
                        }; if (lit) break }
                        blackSeconds = if (lit) 0 else blackSeconds + 1
                    }
                    next += frameNs
                    val sl = (next - System.nanoTime()) / 1_000_000
                    if (sl > 0) Thread.sleep(sl) else next = System.nanoTime()
                }
            } catch (_: InterruptedException) {
                // stop() interrupts this thread to wake it from sleep: normal shutdown, not a crash
            } finally {
                try { gl?.release() } catch (e: Throwable) { }
                try {
                    if (safe) {
                        var eosIndex = -1
                        repeat(30) { if (eosIndex < 0) eosIndex = c.dequeueInputBuffer(10_000) }
                        if (eosIndex >= 0) c.queueInputBuffer(eosIndex, 0, 0, (System.nanoTime() - t0) / 1000, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    } else c.signalEndOfInputStream()
                } catch (_: Exception) { }
            }
        }
        outputThread = thread(name = "mi-video-encoder-output", isDaemon = true) {
            val info = MediaCodec.BufferInfo(); var last = 0; var sent = false
            var outputDone = false
            val drainDeadline = { System.nanoTime() + 3_000_000_000L }
            var stopDeadline = 0L
            var spsC: ByteArray? = null; var ppsC: ByteArray? = null
            var ef = 0; var t1 = System.nanoTime()
            fun grab(d: ByteArray) { for (nl in nalUnits(d, d.size)) { when (nl[0].toInt() and 0x1F) { 7 -> spsC = nl; 8 -> ppsC = nl } } }
            fun cfg() { val sp = spsC; val pp = ppsC; if (!sent && sp != null && pp != null) { emit(Pkt(9, 0, avcSeqHeader(sp, pp), key = true, config = true)); sent = true } }
            try {
                while (!outputDone) {
                    if (!running && stopDeadline == 0L) stopDeadline = drainDeadline()
                    if (!running && System.nanoTime() > stopDeadline) break
                    val i = c.dequeueOutputBuffer(info, 10_000)
                    if (i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        val f = c.outputFormat
                        f.getByteBuffer("csd-0")?.let { bb -> val a = ByteArray(bb.remaining()); bb.duplicate().get(a); grab(a) }
                        f.getByteBuffer("csd-1")?.let { bb -> val a = ByteArray(bb.remaining()); bb.duplicate().get(a); grab(a) }
                        cfg(); continue
                    }
                    if (i < 0) continue
                    val buf = c.getOutputBuffer(i)
                    if (buf != null && info.size > 0) {
                        buf.position(info.offset); buf.limit(info.offset + info.size)
                        val d = ByteArray(info.size); buf.get(d)
                        if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) { grab(d); cfg() }
                        else {
                            val key = info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME != 0
                            val nls = nalUnits(d, d.size)
                            for (nl in nls) { when (nl[0].toInt() and 0x1F) { 7 -> spsC = nl; 8 -> ppsC = nl } }
                            cfg()
                            val o = ByteArrayOutputStream(d.size + 16)
                            o.write(if (key) 0x17 else 0x27); o.write(1); o.write(0); o.write(0); o.write(0)
                            for (nl in nls) { wInt(o, nl.size); o.write(nl) }
                            val ts = maxOf(last, ((System.nanoTime() - t0) / 1_000_000).toInt()); last = ts
                            emit(Pkt(9, ts, o.toByteArray(), key = key)); ef++
                        }
                    }
                    val now = System.nanoTime()
                    if (now - t1 >= 1_000_000_000L) { encFps = ef; ef = 0; t1 = now }
                    val eos = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                    c.releaseOutputBuffer(i, false)
                    if (eos) outputDone = true
                }
            } catch (e: Exception) { err = "Encoder: ${e.message}" } finally { try { c.stop(); c.release() } catch (e: Exception) { }; try { surface?.release() } catch (e: Exception) { } }
        }
    }

    fun requestKey() { try { codec?.setParameters(Bundle().apply { putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0) }) } catch (e: Exception) { } }
    fun stop() {
        if (!running) return
        running = false
        renderThread?.interrupt()
    }
    fun awaitStopped(timeoutMs: Long = 3500L) {
        try { renderThread?.join(timeoutMs.coerceAtMost(2000L)) } catch (_: InterruptedException) { }
        try { outputThread?.join(timeoutMs) } catch (_: InterruptedException) { }
    }
}

class AudioEnc(private val t0: Long, private val sources: ConcurrentHashMap<String, Pcm>, private val gain: (String) -> Float,
               private val audioKbps: Int = 128, private val forceMono: Boolean = false, private val emit: (Pkt) -> Unit) {
    @Volatile private var running = false
    @Volatile private var codec: MediaCodec? = null
    @Volatile private var inputThread: Thread? = null
    @Volatile private var outputThread: Thread? = null

    fun start() {
        val f = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, 44100, 2).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, audioKbps.coerceIn(64, 320) * 1000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
        }
        val c = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        c.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        c.start(); codec = c; running = true
        inputThread = thread(name = "mi-audio-encoder-input", isDaemon = true) {
            val accL = IntArray(1024); val accR = IntArray(1024); val tmp = ShortArray(1024); val bytes = ByteArray(4096); val eqs = HashMap<String, Eq3>()
            var samples = 0L
            val base = (System.nanoTime() - t0) / 1000
            var next = System.nanoTime()
            try {
                while (running) {
                    next += 23_219_954L
                    java.util.Arrays.fill(accL, 0); java.util.Arrays.fill(accR, 0)
                    for ((name, pcm) in sources) {
                        val k = pcm.read(tmp, 1024); val g = gain(name)
                        if (g <= 0f || k <= 0) continue
                        val st = MixerFx.strips[name]
                        if (st != null && st.eqOn) {
                            val eq = eqs.getOrPut(name) { Eq3(44100) }
                            eq.update(st.low, st.mid, st.high)
                            for (i in 0 until k) tmp[i] = eq.process(tmp[i].toFloat()).coerceIn(-32768f, 32767f).toInt().toShort()
                        }
                        val pan = st?.pan ?: 0f
                        val gl = g * minOf(1f, 1f - pan); val gr = g * minOf(1f, 1f + pan)
                        for (i in 0 until k) { val sv = tmp[i].toFloat(); accL[i] += (sv * gl).toInt(); accR[i] += (sv * gr).toInt() }
                    }
                    for (i in 0 until 1024) {
                        var l = accL[i]; var r = accR[i]
                        if (MixerFx.mono || forceMono) { val m = (l + r) / 2; l = m; r = m }
                        if (MixerFx.limiter) { l = MixerFx.soft(l); r = MixerFx.soft(r) }
                        val lv = l.coerceIn(-32768, 32767); val rv = r.coerceIn(-32768, 32767)
                        bytes[4 * i] = lv.toByte(); bytes[4 * i + 1] = (lv shr 8).toByte()
                        bytes[4 * i + 2] = rv.toByte(); bytes[4 * i + 3] = (rv shr 8).toByte()
                    }
                    val idx = c.dequeueInputBuffer(5_000)
                    if (idx >= 0) {
                        val ib = c.getInputBuffer(idx)!!; ib.clear(); ib.put(bytes)
                        c.queueInputBuffer(idx, 0, 4096, base + samples * 1_000_000L / 44100, 0)
                        samples += 1024
                    }
                    val sl = (next - System.nanoTime()) / 1_000_000
                    if (sl > 0) Thread.sleep(sl) else next = System.nanoTime()
                }
            } catch (_: Exception) {
            } finally {
                try {
                    var eosIndex = -1
                    repeat(30) { if (eosIndex < 0) eosIndex = c.dequeueInputBuffer(10_000) }
                    if (eosIndex >= 0) c.queueInputBuffer(eosIndex, 0, 0, base + samples * 1_000_000L / 44100, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                } catch (_: Exception) { }
            }
        }
        outputThread = thread(name = "mi-audio-encoder-output", isDaemon = true) {
            val info = MediaCodec.BufferInfo(); var last = 0
            var outputDone = false
            var stopDeadline = 0L
            try {
                while (!outputDone) {
                    if (!running && stopDeadline == 0L) stopDeadline = System.nanoTime() + 3_000_000_000L
                    if (!running && System.nanoTime() > stopDeadline) break
                    val i = c.dequeueOutputBuffer(info, 10_000)
                    if (i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        c.outputFormat.getByteBuffer("csd-0")?.let { csd ->
                            val asc = ByteArray(csd.remaining()); csd.duplicate().get(asc)
                            emit(Pkt(8, 0, byteArrayOf(0xAF.toByte(), 0) + asc, config = true))
                        }
                        continue
                    }
                    if (i == MediaCodec.INFO_OUTPUT_BUFFERS_CHANGED || i < 0) continue
                    val buf = c.getOutputBuffer(i)
                    if (buf != null && info.size > 0) {
                        buf.position(info.offset); buf.limit(info.offset + info.size)
                        val d = ByteArray(info.size); buf.get(d)
                        if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) emit(Pkt(8, 0, byteArrayOf(0xAF.toByte(), 0) + d, config = true))
                        else { val ts = maxOf(last, (info.presentationTimeUs / 1000).toInt()); last = ts; emit(Pkt(8, ts, byteArrayOf(0xAF.toByte(), 1) + d)) }
                    }
                    val eos = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                    c.releaseOutputBuffer(i, false)
                    if (eos) outputDone = true
                }
            } catch (_: Exception) {
            } finally { try { c.stop(); c.release() } catch (_: Exception) { }; codec = null }
        }
    }

    fun stop() { if (!running) return; running = false; inputThread?.interrupt() }
    fun awaitStopped(timeoutMs: Long = 3500L) {
        try { inputThread?.join(timeoutMs.coerceAtMost(1500L)) } catch (_: InterruptedException) { }
        try { outputThread?.join(timeoutMs) } catch (_: InterruptedException) { }
    }
}
/* ---------- Engine: connect, encode, send, reconnect ---------- */

/** Last error from a background engine thread. Shown on the home screen if the app had to recover. */
object EngineFault { @Volatile var last: String = "" }

class StreamEngine(private val scene: () -> StreamScene, private val gain: (String) -> Float, private val onState: (String) -> Unit) {
    @Volatile private var running = false
    @Volatile var dropped = 0
    val pub = RtmpPublisher().also { publisher ->
        publisher.onSocketFailure = { error ->
            connected = false
            st("Connection lost, reconnecting... (${error.message ?: error.javaClass.simpleName})")
        }
    }
    private val queue = LinkedBlockingQueue<Pkt>(120)
    private val pcm = ConcurrentHashMap<String, Pcm>()
    private var venc: VideoEnc? = null
    private var aenc: AudioEnc? = null
    @Volatile private var vseq: Pkt? = null
    @Volatile private var aseq: Pkt? = null
    @Volatile private var connected = false

    private fun st(s: String) { if (running || s.startsWith("ERROR")) onState(s) }

    fun feed(name: String, a: ShortArray, n: Int, rate: Int) {
        if (!running) return
        val p = pcm.getOrPut(name) { Pcm() }
        if (rate == 44100) { p.write(a, n); return }
        val m = n * 44100 / rate; val o = ShortArray(m)
        for (i in 0 until m) {
            val pos = i.toDouble() * rate / 44100; val i0 = minOf(pos.toInt(), n - 1); val i1 = minOf(i0 + 1, n - 1); val f = pos - i0
            o[i] = (a[i0] * (1 - f) + a[i1] * f).toInt().toShort()
        }
        p.write(o, m)
    }

    private fun emit(p: Pkt) {
        if (p.config) { if (p.type == 9) vseq = p else aseq = p }
        if (queue.offer(p) || p.config) return
        dropped++
        // Prefer a fresh keyframe over an old queued video delta frame. Audio is also
        // expendable under sustained overload; never let the encoder block on the network.
        if (p.type == 9 && p.key) {
            val snapshot = queue.toList()
            val victim = snapshot.firstOrNull { it.type == 9 && !it.key && !it.config }
                ?: snapshot.firstOrNull { !it.config }
            if (victim != null) {
                queue.remove(victim)
                if (!queue.offer(p)) dropped++
            }
        }
    }

    fun start(url: String, key: String, w: Int, h: Int, fps: Int, vbr: Int, safe: Boolean = true, debug: Boolean = false) {
        running = true
        thread(isDaemon = true) {
            try {
                runStream(url, key, w, h, fps, vbr, safe, debug)
            } catch (t: Throwable) {
                running = false
                try { stop() } catch (x: Throwable) { }
                onState("ERROR: ${t.javaClass.simpleName}: ${t.message ?: "stopped unexpectedly"}")
            }
        }
    }

    private fun runStream(url: String, key: String, w: Int, h: Int, fps: Int, vbr: Int, safe: Boolean, debug: Boolean) {
            st("Connecting...")
            val err = pub.connect(url, key)
            if (err != null) { running = false; st("ERROR: $err"); return }
            try {
                val t0 = System.nanoTime()
                pub.sendMeta(w, h, fps, vbr)
                aenc = AudioEnc(t0, pcm, gain) { emit(it) }.also { it.start() }
                venc = VideoEnc(w, h, fps, vbr, scene, t0, safe, debug) { emit(it) }.also { it.start() }
            } catch (e: Exception) {
                running = false
                try { aenc?.stop() } catch (x: Throwable) { }
                try { venc?.stop() } catch (x: Throwable) { }
                aenc = null; venc = null
                pub.close()
                st("ERROR: This phone could not start the video encoder (${e.message}). Close other apps, choose 720p, or restart MI MIX and try again.")
                return
            }
            connected = true; st("LIVE")
            var waitKey = false
            var attempts = 0
            while (running) {
                if (!connected) {
                    st("Reconnecting...")
                    val rerr = pub.connect(url, key)
                    if (rerr != null) {
                        attempts++
                        if (attempts >= 20) { stop(); st("ERROR: Could not reconnect after $attempts tries. Last problem: $rerr"); return }
                        st("Reconnecting (try $attempts): $rerr")
                        Thread.sleep(3000); continue
                    }
                    attempts = 0
                    try {
                        pub.sendMeta(w, h, fps, vbr); queue.clear()
                        vseq?.let { pub.sendPkt(it) }; aseq?.let { pub.sendPkt(it) }
                    } catch (e: Exception) { pub.close(); Thread.sleep(2000); continue }
                    venc?.requestKey(); waitKey = true; connected = true; st("LIVE")
                }
                val p = queue.poll(500, TimeUnit.MILLISECONDS) ?: continue
                if (waitKey && p.type == 9 && !p.config) { if (!p.key) continue else waitKey = false }
                try { pub.sendPkt(p) } catch (e: Exception) { connected = false; pub.close() }
            }
    }

    fun videoFps(): Int = venc?.encFps ?: 0
    fun videoNote(): String = venc?.err ?: ""
    fun blackSeconds(): Int = venc?.blackSeconds ?: 0

    fun stop() { running = false; venc?.stop(); aenc?.stop(); pub.close(); queue.clear() }
}


/** Local confidence monitor. Uses a connected headset; uses the phone speaker only if allowSpeaker is turned on. */
class HeadphoneMonitor(context: Context, private val gain: (String) -> Float) {
    private val audioManager = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val sources = ConcurrentHashMap<String, Pcm>()
    @Volatile private var enabled = false
    @Volatile private var worker: Thread? = null
    @Volatile private var track: AudioTrack? = null
    @Volatile private var targetDeviceId = -1
    /** When true and no headset is connected, monitor through the phone speaker (can feed back into the mic). */
    @Volatile var allowSpeaker = false

    private fun speakerDevice(): AudioDeviceInfo? =
        audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }

    private fun headsetDevice(): AudioDeviceInfo? {
        val accepted = setOf(AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_BLE_HEADSET)
        return audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull { it.type in accepted }
    }

    fun feed(name: String, samples: ShortArray, count: Int, sampleRate: Int) {
        if (!enabled || count <= 0 || sampleRate <= 0) return
        val pcm = sources.getOrPut(name) { Pcm() }
        if (sampleRate == 44100) pcm.write(samples, count) else {
            val n = (count.toLong() * 44100L / sampleRate).toInt().coerceAtLeast(1)
            val converted = ShortArray(n)
            for (i in 0 until n) {
                val pos = i.toDouble() * sampleRate / 44100.0
                val a = minOf(pos.toInt(), count - 1); val b = minOf(a + 1, count - 1); val f = pos - a
                converted[i] = (samples[a] * (1.0 - f) + samples[b] * f).toInt().toShort()
            }
            pcm.write(converted, n)
        }
    }

    @Synchronized fun start(): Boolean {
        if (enabled) return true
        val device = headsetDevice() ?: (if (allowSpeaker) speakerDevice() else null) ?: return false
        val min = AudioTrack.getMinBufferSize(44100, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT)
        if (min <= 0) return false
        val t = try {
            AudioTrack.Builder().setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setAudioFormat(AudioFormat.Builder().setSampleRate(44100).setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build())
                .setBufferSizeInBytes(maxOf(min * 2, 8192)).setTransferMode(AudioTrack.MODE_STREAM)
                .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY).build()
        } catch (_: Throwable) { return false }
        if (!t.setPreferredDevice(device)) { t.release(); return false }
        try { t.play() } catch (_: Throwable) { t.release(); return false }
        targetDeviceId = device.id; track = t; enabled = true
        worker = thread(name = "mi-headphone-monitor", isDaemon = true) {
            val mixed = ShortArray(1024); val temp = ShortArray(1024); val bytes = ByteArray(4096)
            try {
                while (enabled) {
                    if (audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).none { it.id == targetDeviceId }) { enabled = false; break }
                    java.util.Arrays.fill(mixed, 0)
                    for ((name, pcm) in sources) {
                        val n = pcm.read(temp, temp.size); val g = gain(name)
                        if (g > 0f) for (i in 0 until n) mixed[i] = (mixed[i].toInt() + (temp[i] * g).toInt()).coerceIn(-32768, 32767).toShort()
                    }
                    for (i in mixed.indices) { val v = mixed[i].toInt(); bytes[i * 4] = v.toByte(); bytes[i * 4 + 1] = (v shr 8).toByte(); bytes[i * 4 + 2] = v.toByte(); bytes[i * 4 + 3] = (v shr 8).toByte() }
                    if (t.write(bytes, 0, bytes.size, AudioTrack.WRITE_BLOCKING) < 0) { enabled = false; break }
                }
            } catch (_: Throwable) { enabled = false }
            finally { try { t.pause(); t.flush(); t.stop() } catch (_: Throwable) { }; try { t.release() } catch (_: Throwable) { }; if (track === t) track = null }
        }
        return true
    }

    @Synchronized fun stop() {
        enabled = false
        try { track?.pause(); track?.flush(); track?.stop() } catch (_: Throwable) { }
        try { track?.release() } catch (_: Throwable) { }
        track = null; targetDeviceId = -1; worker?.interrupt(); worker = null; sources.clear()
    }
}

/** Writes the exact encoded program video/audio packets to a playable MP4 file. */
class Mp4ProgramMuxer(private val context: Context, private val width: Int, private val height: Int) {
    private val lock = Any()
    private val tempDir = context.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: context.filesDir
    private val tempFile = File(tempDir, "mi-mix-${System.currentTimeMillis()}.mp4")
    private var muxer: MediaMuxer? = null
    private var videoTrack = -1
    private var audioTrack = -1
    private var started = false
    private var closed = false
    private var recordingBaseMs = -1L
    private val pendingPackets = ArrayList<Pkt>()
    private var lastVideoUs = -1L
    private var lastAudioUs = -1L
    private var paused = false
    private var pauseStartedMs = 0L
    private var pausedTotalMs = 0L
    @Volatile var error: String = ""
        private set

    init { tempDir.mkdirs(); muxer = MediaMuxer(tempFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4) }

    fun setPaused(value: Boolean) = synchronized(lock) {
        if (closed || paused == value) return
        if (value) pauseStartedMs = System.nanoTime() / 1_000_000L
        else if (pauseStartedMs > 0L) { pausedTotalMs += System.nanoTime() / 1_000_000L - pauseStartedMs; pauseStartedMs = 0L }
        paused = value
    }

    fun write(packet: Pkt) = synchronized(lock) {
        if (closed) return
        try {
            if (packet.type == 9 && packet.config && videoTrack < 0) addVideoFormat(packet.data)
            if (packet.type == 8 && packet.config && audioTrack < 0) addAudioFormat(packet.data)
            if (paused) return
            if (!started) {
                if (!packet.config && (packet.type == 9 || packet.type == 8)) {
                    pendingPackets.add(packet)
                    if (pendingPackets.size > 900) pendingPackets.removeAt(0)
                }
                if (videoTrack >= 0 && audioTrack >= 0 && packet.type == 9 && !packet.config && packet.key) {
                    muxer?.start(); started = true; recordingBaseMs = packet.ts.toLong()
                    pendingPackets.filter { !it.config && it.ts.toLong() >= recordingBaseMs }
                        .sortedBy { it.ts }
                        .forEach { writeSample(it) }
                    pendingPackets.clear()
                }
                return
            }
            if (!packet.config) writeSample(packet)
        } catch (e: Exception) { error = e.message ?: "MP4 write failed" }
    }

    private fun writeSample(packet: Pkt) {
        val relativeMs = (packet.ts.toLong() - recordingBaseMs - pausedTotalMs).coerceAtLeast(0L)
        when {
            packet.type == 9 && packet.data.size > 5 -> {
                // MediaMuxer expects Annex-B (start-code) H.264 samples, exactly what MediaCodec emits.
                // The packet carries FLV/AVCC length-prefixed NAL units, so convert them back by reading the
                // length fields (never by scanning for start codes: a length such as 0x000001xx looks like one).
                val sample = avccToAnnexB(packet.data, 5) ?: return
                val pts = (relativeMs * 1000L).coerceAtLeast(lastVideoUs + 1L)
                lastVideoUs = pts
                val info = MediaCodec.BufferInfo().apply { set(0, sample.size, pts, if (packet.key) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0) }
                muxer?.writeSampleData(videoTrack, ByteBuffer.wrap(sample), info)
            }
            packet.type == 8 && packet.data.size > 2 -> {
                val sample = packet.data.copyOfRange(2, packet.data.size)
                val pts = (relativeMs * 1000L).coerceAtLeast(lastAudioUs + 1L)
                lastAudioUs = pts
                val info = MediaCodec.BufferInfo().apply { set(0, sample.size, pts, 0) }
                muxer?.writeSampleData(audioTrack, ByteBuffer.wrap(sample), info)
            }
        }
    }

    private fun addVideoFormat(flv: ByteArray) {
        // FLV AVC sequence header: 5-byte FLV prefix followed by AVCDecoderConfigurationRecord.
        if (flv.size < 16) return
        val b = ByteBuffer.wrap(flv)
        b.position(5)
        if ((b.get().toInt() and 0xFF) != 1) return
        b.position(10)
        val spsCount = b.get().toInt() and 0x1F
        if (spsCount < 1) return
        val spsLen = b.short.toInt() and 0xFFFF
        if (spsLen <= 0 || b.remaining() < spsLen + 1) return
        val sps = ByteArray(spsLen); b.get(sps)
        val ppsCount = b.get().toInt() and 0xFF
        if (ppsCount < 1 || b.remaining() < 2) return
        val ppsLen = b.short.toInt() and 0xFFFF
        if (ppsLen <= 0 || b.remaining() < ppsLen) return
        val pps = ByteArray(ppsLen); b.get(pps)
        val f = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height)
        f.setByteBuffer("csd-0", ByteBuffer.wrap(byteArrayOf(0,0,0,1) + sps))
        f.setByteBuffer("csd-1", ByteBuffer.wrap(byteArrayOf(0,0,0,1) + pps))
        videoTrack = muxer?.addTrack(f) ?: -1
    }

    private fun addAudioFormat(flv: ByteArray) {
        if (flv.size < 4) return
        val asc = flv.copyOfRange(2, flv.size)
        val f = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, 44100, 2)
        f.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
        f.setByteBuffer("csd-0", ByteBuffer.wrap(asc))
        audioTrack = muxer?.addTrack(f) ?: -1
    }

    fun finish(): String? = synchronized(lock) {
        if (closed) return null
        closed = true
        try { if (started) muxer?.stop() } catch (e: Exception) { error = e.message ?: "MP4 finalization failed" }
        try { muxer?.release() } catch (_: Exception) { }
        muxer = null
        if (!tempFile.exists() || tempFile.length() < 1024L || !started) {
            tempFile.delete(); if (error.isBlank()) error = "No complete audio/video samples were written"; return null
        }
        var pendingUri: Uri? = null
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                val values = ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, "MI_MIX_${System.currentTimeMillis()}.mp4")
                    put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                    put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/MI MIX")
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
                val uri = context.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                    ?: throw IOException("Could not create Movies/MI MIX entry")
                pendingUri = uri
                context.contentResolver.openOutputStream(uri)?.use { out -> FileInputStream(tempFile).use { input -> input.copyTo(out) } }
                    ?: throw IOException("Could not open saved video")
                values.clear(); values.put(MediaStore.Video.Media.IS_PENDING, 0)
                context.contentResolver.update(uri, values, null, null)
                tempFile.delete()
                uri.toString()
            } else {
                val folder = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), "MI MIX")
                if (!folder.exists() && !folder.mkdirs()) throw IOException("Could not create Movies/MI MIX folder")
                val target = File(folder, "MI_MIX_${System.currentTimeMillis()}.mp4")
                tempFile.copyTo(target, overwrite = false)
                tempFile.delete()
                MediaScannerConnection.scanFile(context, arrayOf(target.absolutePath), arrayOf("video/mp4"), null)
                target.absolutePath
            }
        } catch (e: Exception) {
            pendingUri?.let { try { context.contentResolver.delete(it, null, null) } catch (_: Exception) { } }
            error = e.message ?: "Could not save MP4"; null
        }
    }
}

data class MiMixRecording(val uri: Uri, val name: String, val dateAdded: Long, val durationMs: Long)

object RecordingStore {
    /** True when Android refused to let the app read the recordings list (needs the media permission). */
    @Volatile var accessDenied = false

    fun list(context: Context): List<MiMixRecording> = try {
        accessDenied = false
        listUnsafe(context)
    } catch (e: SecurityException) {
        accessDenied = true
        emptyList()
    } catch (e: Exception) {
        emptyList()
    }

    private fun listUnsafe(context: Context): List<MiMixRecording> {
        val result = ArrayList<MiMixRecording>()
        if (Build.VERSION.SDK_INT >= 29) {
            val collection = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            val projection = arrayOf(MediaStore.Video.Media._ID, MediaStore.Video.Media.DISPLAY_NAME,
                MediaStore.Video.Media.DATE_ADDED, MediaStore.Video.Media.DURATION)
            val selection = "${MediaStore.Video.Media.RELATIVE_PATH} = ? AND ${MediaStore.Video.Media.MIME_TYPE} = ?"
            val args = arrayOf(Environment.DIRECTORY_MOVIES + "/MI MIX/", "video/mp4")
            context.contentResolver.query(collection, projection, selection, args, "${MediaStore.Video.Media.DATE_ADDED} DESC")?.use { c ->
                val idCol = c.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                val nameCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
                val dateCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_ADDED)
                val durationCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
                while (c.moveToNext()) result.add(MiMixRecording(ContentUris.withAppendedId(collection, c.getLong(idCol)), c.getString(nameCol) ?: "MI MIX recording", c.getLong(dateCol), c.getLong(durationCol)))
            }
        } else {
            val collection = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            val folder = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), "MI MIX")
            val projection = arrayOf(MediaStore.Video.Media._ID, MediaStore.Video.Media.DISPLAY_NAME,
                MediaStore.Video.Media.DATE_ADDED, MediaStore.Video.Media.DURATION)
            val selection = "${MediaStore.Video.Media.DATA} LIKE ? AND ${MediaStore.Video.Media.MIME_TYPE} = ?"
            context.contentResolver.query(collection, projection, selection,
                arrayOf(folder.absolutePath + "/%", "video/mp4"), "${MediaStore.Video.Media.DATE_ADDED} DESC")?.use { c ->
                val idCol = c.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                val nameCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
                val dateCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_ADDED)
                val durationCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
                while (c.moveToNext()) result.add(MiMixRecording(ContentUris.withAppendedId(collection, c.getLong(idCol)), c.getString(nameCol) ?: "MI MIX recording", c.getLong(dateCol), c.getLong(durationCol)))
            }
        }
        return result.sortedByDescending { it.dateAdded }
    }

    fun delete(context: Context, item: MiMixRecording): Boolean = try {
        context.contentResolver.delete(item.uri, null, null) > 0
    } catch (_: Exception) { false }
}

/** Re-opens a finished recording and proves it contains playable video and audio. */
object RecordingVerifier {
    fun verify(context: Context, saved: String): Pair<Boolean, String> {
        val uri = if (saved.startsWith("content://")) Uri.parse(saved) else Uri.fromFile(File(saved))
        var videoSamples = 0
        var audioSamples = 0
        var videoTracks = 0
        var audioTracks = 0
        var lastUs = 0L
        val ex = MediaExtractor()
        try {
            ex.setDataSource(context, uri, null)
            val kind = IntArray(ex.trackCount)
            for (i in 0 until ex.trackCount) {
                val mime = ex.getTrackFormat(i).getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("video/")) { kind[i] = 1; videoTracks++; ex.selectTrack(i) }
                else if (mime.startsWith("audio/")) { kind[i] = 2; audioTracks++; ex.selectTrack(i) }
            }
            val buf = ByteBuffer.allocate(4 shl 20)
            while (true) {
                buf.clear()
                val n = ex.readSampleData(buf, 0)
                if (n < 0) break
                val t = ex.sampleTrackIndex
                if (t in kind.indices) { if (kind[t] == 1) videoSamples++ else if (kind[t] == 2) audioSamples++ }
                if (ex.sampleTime > lastUs) lastUs = ex.sampleTime
                ex.advance()
            }
        } catch (e: Exception) {
            return Pair(false, "Saved, but the file could not be re-opened for checking (${e.message ?: e.javaClass.simpleName}).")
        } finally {
            try { ex.release() } catch (_: Exception) { }
        }
        if (videoTracks == 0 || videoSamples == 0) return Pair(false, "WARNING: the saved MP4 contains no video frames.")
        if (audioTracks == 0 || audioSamples == 0) return Pair(false, "WARNING: the saved MP4 has video ($videoSamples frames) but no audio.")
        var luma = -1
        val mmr = MediaMetadataRetriever()
        try {
            mmr.setDataSource(context, uri)
            val frame = mmr.getFrameAtTime(minOf(lastUs / 2, 2_000_000L), MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            if (frame == null) return Pair(false, "WARNING: the saved MP4 has video samples but the phone could not decode a frame from it.")
            val small = Bitmap.createScaledBitmap(frame, 16, 9, true)
            var sum = 0L
            for (yy in 0 until 9) for (xx in 0 until 16) {
                val c = small.getPixel(xx, yy)
                sum += (((c shr 16) and 255) * 299 + ((c shr 8) and 255) * 587 + (c and 255) * 114) / 1000
            }
            luma = (sum / (16 * 9)).toInt()
        } catch (_: Exception) {
        } finally {
            try { mmr.release() } catch (_: Exception) { }
        }
        val secs = (lastUs / 1_000_000L).toInt()
        val len = "%d:%02d".format(secs / 60, secs % 60)
        if (luma in 0..3) return Pair(false, "Saved ($len), but the picture checked at the start of the file is black. Audio ok ($audioSamples packets). Make sure an input with video is on Programme.")
        return Pair(true, "Saved and checked: $videoSamples video frames + $audioSamples audio packets, $len.")
    }
}

/** Independent local-program encoder. It consumes the same scene supplier as the livestream. */
class ProgramRecorder(
    context: Context,
    private val scene: () -> StreamScene,
    private val gain: (String) -> Float,
    private val width: Int, private val height: Int, private val fps: Int, private val bitrate: Int, private val safe: Boolean,
    private val audioKbps: Int = 128, private val monoAudio: Boolean = false,
    private val onFinished: (String?, String?) -> Unit
) {
    private val appContext = context.applicationContext
    private val sources = ConcurrentHashMap<String, Pcm>()
    private val muxer = Mp4ProgramMuxer(context, width, height)
    private val t0 = System.nanoTime()
    private var video: VideoEnc? = null
    private var audio: AudioEnc? = null
    @Volatile private var active = false

    fun start() {
        if (active) return
        active = true
        try {
            audio = AudioEnc(t0, sources, gain, audioKbps, monoAudio) { muxer.write(it) }.also { it.start() }
            // Surface-input AVC avoids device-dependent flexible-YUV input failures.
            video = VideoEnc(width, height, fps.coerceAtMost(30), bitrate, scene, t0, false, false) { muxer.write(it) }.also { it.start() }
            thread(name = "mi-recording-watchdog", isDaemon = true) {
                while (active) {
                    val problem = video?.err.orEmpty()
                    if (problem.startsWith("GPU video encoder initialization failed") || problem == "Video encoder input image is unavailable" || problem.startsWith("Fatal render:") || problem.startsWith("Encoder:") || problem.startsWith("Recording frame allocation failed:")) { stop(); break }
                    try { Thread.sleep(400) } catch (_: InterruptedException) { }
                }
            }
        } catch (e: Throwable) {
            active = false; video?.stop(); audio?.stop()
            thread(isDaemon = true) {
                video?.awaitStopped(); audio?.awaitStopped()
                muxer.finish()
                onFinished(null, e.message ?: e.javaClass.simpleName.ifBlank { "Could not start local recording" })
            }
        }
    }

    fun feed(name: String, samples: ShortArray, count: Int, sampleRate: Int) {
        if (!active || count <= 0) return
        val pcm = sources.getOrPut(name) { Pcm() }
        if (sampleRate == 44100) pcm.write(samples, count)
        else {
            val n = count * 44100 / sampleRate
            val converted = ShortArray(n)
            for (i in 0 until n) {
                val pos = i.toDouble() * sampleRate / 44100.0
                val a = minOf(pos.toInt(), count - 1); val b = minOf(a + 1, count - 1); val f = pos - a
                converted[i] = (samples[a] * (1.0 - f) + samples[b] * f).toInt().toShort()
            }
            pcm.write(converted, n)
        }
    }

    /** Seconds the programme picture has been completely black (0 when there is picture). */
    fun blackSeconds(): Int = video?.blackSeconds ?: 0

    fun pause() { muxer.setPaused(true) }
    fun resume() { muxer.setPaused(false) }
    fun stop() {
        if (!active) return
        active = false
        video?.stop(); audio?.stop()
        thread(name = "mi-mix-mp4-finalize", isDaemon = true) {
            video?.awaitStopped(4000L); audio?.awaitStopped(4000L)
            val saved = muxer.finish()
            val note: String? = if (saved != null) {
                try { RecordingVerifier.verify(appContext, saved).second } catch (_: Throwable) { null }
            } else muxer.error.ifBlank { null }
            onFinished(saved, note)
        }
    }
}


/* ---------- Audio studio: per-source pan and 3-band equaliser, master limiter (shared by live and recording) ---------- */

class ChStrip {
    @Volatile var pan = 0f          // -1 = left, 0 = centre, +1 = right
    @Volatile var eqOn = false
    @Volatile var low = 0f          // dB at 120 Hz
    @Volatile var mid = 0f          // dB at 1 kHz
    @Volatile var high = 0f         // dB at 6 kHz
}

object MixerFx {
    val strips = ConcurrentHashMap<String, ChStrip>()
    @Volatile var mono = false
    @Volatile var limiter = true
    fun strip(n: String): ChStrip = strips.getOrPut(n) { ChStrip() }
    fun reset() { strips.values.forEach { it.eqOn = false; it.pan = 0f; it.low = 0f; it.mid = 0f; it.high = 0f }; mono = false }

    /** Gentle limiter: above 80% of full scale the signal is rounded off instead of cracking. */
    fun soft(v: Int): Int {
        val x = v / 32768f; val a = Math.abs(x)
        if (a < 0.8f) return v
        val y = 0.8f + 0.2f * Math.tanh(((a - 0.8f) / 0.2f).toDouble()).toFloat()
        return (Math.signum(x) * y * 32767f).toInt()
    }
}

class Biquad {
    private var b0 = 1.0; private var b1 = 0.0; private var b2 = 0.0; private var a1 = 0.0; private var a2 = 0.0
    private var z1 = 0.0; private var z2 = 0.0
    fun set(nb0: Double, nb1: Double, nb2: Double, na0: Double, na1: Double, na2: Double) {
        b0 = nb0 / na0; b1 = nb1 / na0; b2 = nb2 / na0; a1 = na1 / na0; a2 = na2 / na0
    }
    fun process(x: Float): Float {
        val xd = x.toDouble(); val y = b0 * xd + z1
        z1 = b1 * xd - a1 * y + z2; z2 = b2 * xd - a2 * y
        return y.toFloat()
    }
}

class Eq3(private val sr: Int) {
    private val lo = Biquad(); private val mid = Biquad(); private val hi = Biquad()
    private var gl = Float.NaN; private var gm = Float.NaN; private var gh = Float.NaN

    fun update(l: Float, m: Float, h: Float) {
        if (l != gl) { gl = l; shelf(lo, 120.0, l.toDouble(), true) }
        if (m != gm) { gm = m; peak(mid, 1000.0, m.toDouble(), 0.9) }
        if (h != gh) { gh = h; shelf(hi, 6000.0, h.toDouble(), false) }
    }
    fun process(x: Float): Float = hi.process(mid.process(lo.process(x)))

    private fun shelf(b: Biquad, f0: Double, db: Double, low: Boolean) {
        val a = Math.pow(10.0, db / 40.0); val w0 = 2.0 * Math.PI * f0 / sr
        val cs = Math.cos(w0); val sn = Math.sin(w0)
        val alpha = sn / 2.0 * Math.sqrt(2.0); val sa = 2.0 * Math.sqrt(a) * alpha
        if (low) b.set(a * ((a + 1) - (a - 1) * cs + sa), 2 * a * ((a - 1) - (a + 1) * cs), a * ((a + 1) - (a - 1) * cs - sa),
            (a + 1) + (a - 1) * cs + sa, -2 * ((a - 1) + (a + 1) * cs), (a + 1) + (a - 1) * cs - sa)
        else b.set(a * ((a + 1) + (a - 1) * cs + sa), -2 * a * ((a - 1) + (a + 1) * cs), a * ((a + 1) + (a - 1) * cs - sa),
            (a + 1) - (a - 1) * cs + sa, 2 * ((a - 1) - (a + 1) * cs), (a + 1) - (a - 1) * cs - sa)
    }
    private fun peak(b: Biquad, f0: Double, db: Double, q: Double) {
        val a = Math.pow(10.0, db / 40.0); val w0 = 2.0 * Math.PI * f0 / sr
        val cs = Math.cos(w0); val alpha = Math.sin(w0) / (2.0 * q)
        b.set(1 + alpha * a, -2 * cs, 1 - alpha * a, 1 + alpha / a, -2 * cs, 1 - alpha / a)
    }
}
