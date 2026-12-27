package com.mediaisrael.mistudio

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.YuvImage
import android.net.Uri
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.ImageReader
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaRecorder
import android.media.MediaMetadataRetriever
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AudioEffect
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import android.util.Base64
import java.net.URL
import java.util.concurrent.atomic.AtomicReference
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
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
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.IOException
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.nio.ByteBuffer
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import kotlin.concurrent.thread

private val HBg = Color(0xFF070B12)
private val HMuted = Color(0xFF8B97A8)

fun rotateBmp(b: Bitmap, rot: Int): Bitmap =
    if (rot == 0) b else Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(rot.toFloat()) }, false)

/** Fast YUV_420_888 -> NV21 using bulk copies (falls back to per-pixel only for unusual layouts). */
fun buildNv21(w: Int, h: Int, yB: ByteBuffer, yRow: Int, uB: ByteBuffer, uRow: Int, uPix: Int, vB: ByteBuffer, vRow: Int, vPix: Int): ByteArray {
    val out = ByteArray(w * h * 3 / 2)
    if (yRow == w) { yB.position(0); yB.get(out, 0, w * h) } else for (r in 0 until h) { yB.position(r * yRow); yB.get(out, r * w, w) }
    var pos = w * h
    if (vPix == 2 && vRow == w) { vB.position(0); vB.get(out, pos, minOf(vB.remaining(), w * h / 2)) }
    else for (r in 0 until h / 2) for (c in 0 until w / 2) { out[pos++] = vB.get(r * vRow + c * vPix); out[pos++] = uB.get(r * uRow + c * uPix) }
    return out
}

fun nv21ToBitmap(nv: ByteArray, w: Int, h: Int, quality: Int): Bitmap? {
    val os = ByteArrayOutputStream(w * h / 4)
    YuvImage(nv, ImageFormat.NV21, w, h, null).compressToJpeg(Rect(0, 0, w, h), quality, os)
    val b = os.toByteArray()
    return BitmapFactory.decodeByteArray(b, 0, b.size)
}


/**
 * Locally decoded video source for imported video files.
 *
 * Frames are decoded into ordinary YUV byte buffers (no ImageReader and no decoder output Surface). That is
 * the one configuration every Android 10+ decoder is required to support, whereas decoding into a YUV
 * ImageReader surface is rejected or produces no frames on a number of phones. Every decoder that claims the
 * stream is tried in turn (hardware first, then software); a decoder that opens but never produces a frame
 * is abandoned automatically. Rotation metadata, crop rectangles and row strides are honoured, playback is
 * paced from the presentation timestamps, late frames are dropped, and the clip loops.
 */
class VideoFrameSource(
    private val context: Context,
    private val uri: Uri,
    private val onFrame: (Bitmap) -> Unit,
    private val onStatus: (String) -> Unit
) {
    @Volatile private var running = false
    @Volatile private var generation = 0
    private var worker: Thread? = null
    private var reusableBitmap: Bitmap? = null
    private var pixels = IntArray(0)
    private var yArr = ByteArray(0)
    private var uArr = ByteArray(0)
    private var vArr = ByteArray(0)
    private var rawArr = ByteArray(0)
    private var xY = IntArray(0)
    private var xU = IntArray(0)
    private var xV = IntArray(0)
    @Volatile private var lastError = ""
    @Volatile var positionMs: Long = 0L
        private set
    @Volatile var durationMs: Long = 0L
        private set
    @Volatile private var requestedSeekUs: Long = -1L
    /** True average time per frame, worked out from the file itself (frame count and duration). 0 = unknown. */
    @Volatile private var avgFrameUs: Long = 0L

    fun seekBy(deltaMs: Long) {
        val target = (positionMs + deltaMs).coerceIn(0L, durationMs.coerceAtLeast(0L))
        requestedSeekUs = target * 1000L
    }

    private fun readPlane(b: ByteBuffer, cur: ByteArray): ByteArray {
        val d = b.duplicate()
        val n = d.remaining()
        val dst = if (cur.size >= n) cur else ByteArray(n)
        d.get(dst, 0, n)
        return dst
    }

    /** Splits the colour-conversion rows across a few CPU cores so large phone videos keep up. */
    private fun parallelRows(rows: Int, work: (Int, Int) -> Unit) {
        val n = if (rows < 96) 1 else YUV_THREADS
        if (n <= 1) { work(0, rows); return }
        val per = (rows + n - 1) / n
        val futures = ArrayList<java.util.concurrent.Future<*>>()
        for (i in 1 until n) {
            val r0 = i * per
            val r1 = minOf(rows, r0 + per)
            if (r0 < r1) futures.add(YUV_POOL.submit { work(r0, r1) })
        }
        work(0, minOf(rows, per))
        for (f in futures) f.get()
    }

    companion object {
        private val YUV_THREADS = (Runtime.getRuntime().availableProcessors() - 2).coerceIn(1, 4)
        private val YUV_POOL: java.util.concurrent.ExecutorService = java.util.concurrent.Executors.newFixedThreadPool(YUV_THREADS) { r ->
            Thread(r, "mi-yuv").apply { isDaemon = true }
        }
    }

    /** Converts a YUV 4:2:0 frame (any plane layout) to the shared ARGB bitmap, scaled to fit 1280x720 and rotated. */
    private fun convert(
        y: ByteArray, yOff: Int, yRow: Int, yPix: Int,
        u: ByteArray, uOff: Int, uRow: Int, uPix: Int,
        v: ByteArray, vOff: Int, vRow: Int, vPix: Int,
        cropL: Int, cropT: Int, cropW: Int, cropH: Int, rotation: Int
    ): Bitmap? {
        if (cropW < 2 || cropH < 2) return null
        val rot = ((rotation % 360) + 360) % 360
        val rotated = rot == 90 || rot == 270
        val dispW = if (rotated) cropH else cropW
        val dispH = if (rotated) cropW else cropH
        val scale = minOf(1f, VideoLoad.maxW / dispW, VideoLoad.maxH / dispH)
        val outW = ((cropW * scale).toInt() and 1.inv()).coerceAtLeast(2)
        val outH = ((cropH * scale).toInt() and 1.inv()).coerceAtLeast(2)
        val finalW = if (rotated) outH else outW
        val finalH = if (rotated) outW else outH
        if (pixels.size != finalW * finalH) pixels = IntArray(finalW * finalH)
        if (xY.size < outW) { xY = IntArray(outW); xU = IntArray(outW); xV = IntArray(outW) }
        for (dx in 0 until outW) {
            val sx = cropL + (dx.toLong() * cropW / outW).toInt()
            xY[dx] = yOff + sx * yPix
            xU[dx] = uOff + (sx shr 1) * uPix
            xV[dx] = vOff + (sx shr 1) * vPix
        }
        val hd = cropH >= 720 || cropW >= 1280
        val kr = if (hd) 459 else 409
        val kgu = if (hd) 55 else 100
        val kgv = if (hd) 136 else 208
        val kb = if (hd) 541 else 516
        val px = pixels
        val rowWork = { r0: Int, r1: Int ->
        for (dy in r0 until r1) {
            val sy = cropT + dy * cropH / outH
            val yBase = sy * yRow
            val uBase = (sy shr 1) * uRow
            val vBase = (sy shr 1) * vRow
            val base: Int
            val step: Int
            when (rot) {
                90 -> { base = outH - 1 - dy; step = finalW }
                180 -> { base = (outH - 1 - dy) * finalW + outW - 1; step = -1 }
                270 -> { base = (outW - 1) * finalW + dy; step = -finalW }
                else -> { base = dy * finalW; step = 1 }
            }
            var idx = base
            for (dx in 0 until outW) {
                val c = ((y[yBase + xY[dx]].toInt() and 255) - 16).coerceAtLeast(0)
                val uu = (u[uBase + xU[dx]].toInt() and 255) - 128
                val vv = (v[vBase + xV[dx]].toInt() and 255) - 128
                val c298 = 298 * c + 128
                val r = ((c298 + kr * vv) shr 8).coerceIn(0, 255)
                val g = ((c298 - kgu * uu - kgv * vv) shr 8).coerceIn(0, 255)
                val b = ((c298 + kb * uu) shr 8).coerceIn(0, 255)
                px[idx] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                idx += step
            }
        }
        }
        parallelRows(outH, rowWork)
        val target: Bitmap = reusableBitmap?.takeIf { !it.isRecycled && it.width == finalW && it.height == finalH }
            ?: Bitmap.createBitmap(finalW, finalH, Bitmap.Config.ARGB_8888).also { reusableBitmap = it }
        synchronized(target) { target.setPixels(px, 0, finalW, 0, 0, finalW, finalH) }
        return target
    }

    private fun frameFromImage(img: android.media.Image, rotation: Int): Bitmap? {
        val planes = img.planes
        if (planes.size < 3) return null
        val cr = img.cropRect
        val hasCrop = cr != null && cr.width() >= 2 && cr.height() >= 2
        val cw = if (hasCrop) cr.width() else img.width
        val ch = if (hasCrop) cr.height() else img.height
        val cl = if (hasCrop) cr.left else 0
        val ct = if (hasCrop) cr.top else 0
        yArr = readPlane(planes[0].buffer, yArr)
        uArr = readPlane(planes[1].buffer, uArr)
        vArr = readPlane(planes[2].buffer, vArr)
        return convert(
            yArr, 0, planes[0].rowStride, planes[0].pixelStride,
            uArr, 0, planes[1].rowStride, planes[1].pixelStride,
            vArr, 0, planes[2].rowStride, planes[2].pixelStride,
            cl, ct, cw, ch, rotation
        )
    }

    /** Fallback for decoders that do not expose an Image: planar (19) and semi-planar (21) buffers. */
    private fun frameFromBuffer(buf: ByteBuffer, info: MediaCodec.BufferInfo, fmt: MediaFormat, rotation: Int): Bitmap? {
        val color = if (fmt.containsKey(MediaFormat.KEY_COLOR_FORMAT)) fmt.getInteger(MediaFormat.KEY_COLOR_FORMAT) else 21
        if (color != 19 && color != 21 && color != 0x7F420888) { lastError = "unsupported decoder colour format $color"; return null }
        val w = fmt.getInteger(MediaFormat.KEY_WIDTH)
        val h = fmt.getInteger(MediaFormat.KEY_HEIGHT)
        val stride = if (fmt.containsKey("stride")) fmt.getInteger("stride") else w
        val slice = if (fmt.containsKey("slice-height")) fmt.getInteger("slice-height").coerceAtLeast(h) else h
        val left = if (fmt.containsKey("crop-left")) fmt.getInteger("crop-left") else 0
        val top = if (fmt.containsKey("crop-top")) fmt.getInteger("crop-top") else 0
        val right = if (fmt.containsKey("crop-right")) fmt.getInteger("crop-right") else w - 1
        val bottom = if (fmt.containsKey("crop-bottom")) fmt.getInteger("crop-bottom") else h - 1
        val cw = right - left + 1
        val ch = bottom - top + 1
        val d = buf.duplicate()
        d.position(info.offset)
        d.limit(info.offset + info.size)
        if (rawArr.size < info.size) rawArr = ByteArray(info.size)
        d.get(rawArr, 0, info.size)
        val ySize = stride * slice
        return if (color == 19) {
            val cRow = stride / 2
            convert(rawArr, 0, stride, 1, rawArr, ySize, cRow, 1, rawArr, ySize + cRow * (slice / 2), cRow, 1, left, top, cw, ch, rotation)
        } else {
            convert(rawArr, 0, stride, 1, rawArr, ySize, stride, 2, rawArr, ySize + 1, stride, 2, left, top, cw, ch, rotation)
        }
    }

    private fun extract(c: MediaCodec, index: Int, info: MediaCodec.BufferInfo, fmt: MediaFormat?, rotation: Int): Bitmap? {
        val img = try { c.getOutputImage(index) } catch (_: Exception) { null }
        if (img != null) {
            try { return frameFromImage(img, rotation) } finally { try { img.close() } catch (_: Exception) { } }
        }
        val buf = c.getOutputBuffer(index) ?: return null
        return frameFromBuffer(buf, info, fmt ?: c.outputFormat, rotation)
    }

    /** Hardware decoders first, then software ones; null means "let Android choose". */
    private fun decoderNames(format: MediaFormat, mime: String): List<String?> {
        val supported = ArrayList<String>()
        val others = ArrayList<String>()
        try {
            for (ci in android.media.MediaCodecList(android.media.MediaCodecList.REGULAR_CODECS).codecInfos) {
                if (ci.isEncoder || ci.supportedTypes.none { it.equals(mime, ignoreCase = true) }) continue
                val ok = try { ci.getCapabilitiesForType(mime).isFormatSupported(format) } catch (_: Exception) { false }
                if (ok) supported.add(ci.name) else others.add(ci.name)
            }
        } catch (_: Exception) { }
        fun soft(n: String) = n.startsWith("OMX.google.") || n.startsWith("c2.android.")
        val ordered = (supported.sortedBy { if (soft(it)) 1 else 0 } + others.sortedBy { if (soft(it)) 1 else 0 }).distinct()
        return ordered + listOf<String?>(null)
    }

    /** Returns true when playback ended because it was stopped, false when this decoder failed (see [lastError]). */
    private fun decodeWith(name: String?, ex: MediaExtractor, format: MediaFormat, mime: String, rotation: Int, token: Int): Boolean {
        try { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_DISPLAY) } catch (_: Throwable) { }
        var codec: MediaCodec? = null
        try {
            val c = if (name != null) MediaCodec.createByCodecName(name) else MediaCodec.createDecoderByType(mime)
            codec = c
            c.configure(format, null, null, 0)
            c.start()
            ex.seekTo(0L, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            val info = MediaCodec.BufferInfo()
            var inputEnded = false
            var basePts = -1L
            var baseClock = 0L
            var lastFrameNs = 0L
            var lastPts = -1L
            var statT0 = 0L
            var statPts0 = 0L
            var statShown = 0
            // Speed guard: if the clip ever runs faster than real time, switch to steady frame-rate pacing.
            var guardT0 = 0L
            var guardPts0 = 0L
            var fastStrikes = 0
            var steady = false
            var nomNext = -1L
            var extractMs = 0.0
            // Used only when a file has missing or repeating timestamps: then it plays at its own frame rate.
            var fpsRaw = 30
            try { fpsRaw = format.getInteger(MediaFormat.KEY_FRAME_RATE) } catch (_: Exception) {
                try { fpsRaw = format.getFloat(MediaFormat.KEY_FRAME_RATE).toInt() } catch (_: Exception) { }
            }
            val frameUs = if (avgFrameUs > 0L) avgFrameUs else 1_000_000L / fpsRaw.coerceIn(10, 120)
            var idxCount = 0L
            var decoded = 0
            var shown = 0
            var failedConversions = 0
            var outFormat: MediaFormat? = null
            val openedNs = System.nanoTime()
            while (running && token == generation) {
                val seekUs = requestedSeekUs
                if (seekUs >= 0L) {
                    requestedSeekUs = -1L
                    ex.seekTo(seekUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                    c.flush(); inputEnded = false; basePts = -1L; lastPts = -1L; statT0 = 0L; guardT0 = 0L; nomNext = -1L
                    positionMs = seekUs / 1000L
                }
                if (!inputEnded) {
                    val inIdx = c.dequeueInputBuffer(5_000)
                    if (inIdx >= 0) {
                        val input = c.getInputBuffer(inIdx)
                        if (input == null) { lastError = "decoder input buffer unavailable"; return false }
                        input.clear()
                        val size = ex.readSampleData(input, 0)
                        if (size < 0) {
                            c.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputEnded = true
                        } else {
                            c.queueInputBuffer(inIdx, 0, size, ex.sampleTime.coerceAtLeast(0L), 0)
                            ex.advance()
                        }
                    }
                }
                val outIdx = c.dequeueOutputBuffer(info, 8_000)
                if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) { outFormat = c.outputFormat; continue }
                if (outIdx < 0) {
                    if (decoded == 0 && System.nanoTime() - openedNs > 5_000_000_000L) {
                        lastError = "decoder ${name ?: mime} produced no frames"
                        return false
                    }
                    continue
                }
                val eos = (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                if (info.size > 0 && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                    decoded++
                    var pts = info.presentationTimeUs
                    if (steady) { if (nomNext < 0L) nomNext = pts; pts = nomNext; nomNext += frameUs }
                    // Repeating or backwards timestamps would make the clip rush; step by one frame instead.
                    if (lastPts >= 0L && pts <= lastPts) pts = lastPts + frameUs
                    lastPts = pts
                    run {
                        val gn = System.nanoTime()
                        if (guardT0 == 0L) { guardT0 = gn; guardPts0 = pts }
                        else if (gn - guardT0 >= 1_500_000_000L) {
                            val adv = pts - guardPts0
                            val ratio = adv.toDouble() / ((gn - guardT0) / 1000.0)
                            fastStrikes = if (!steady && adv > 0L && ratio > 1.35) fastStrikes + 1 else 0
                            if (fastStrikes >= 2) { steady = true; nomNext = -1L; basePts = -1L; fastStrikes = 0 }
                            guardT0 = gn; guardPts0 = pts
                        }
                    }
                    if (basePts < 0L) { basePts = pts; baseClock = System.nanoTime(); idxCount = 0L }
                    positionMs = pts / 1000L
                    // A frame is shown at the LATER of: its timestamp time, or its place in the frame count.
                    // So the clip can never run faster than the file's real duration, whatever the timestamps say.
                    val ptsTarget = baseClock + (pts - basePts).coerceAtLeast(0L) * 1000L
                    val idxTarget = if (avgFrameUs > 0L) baseClock + idxCount * avgFrameUs * 1000L else 0L
                    val targetNs = maxOf(ptsTarget, idxTarget)
                    idxCount++
                    var waitNs = targetNs - System.nanoTime()
                    while (running && token == generation && requestedSeekUs < 0L && waitNs > 500_000L) {
                        java.util.concurrent.locks.LockSupport.parkNanos((waitNs - 300_000L).coerceIn(200_000L, 6_000_000L))
                        waitNs = targetNs - System.nanoTime()
                    }
                    val lateNs = -waitNs
                    if (lateNs > 1_000_000_000L) { basePts = pts; baseClock = System.nanoTime(); idxCount = 1L }
                    val now = System.nanoTime()
                    if (running && token == generation && lateNs < 150_000_000L && now - lastFrameNs >= 22_000_000L) {
                        val ext0 = System.nanoTime()
                        val bmp = try { extract(c, outIdx, info, outFormat, rotation) } catch (_: Exception) { null }
                        extractMs = if (extractMs == 0.0) (System.nanoTime() - ext0) / 1e6 else extractMs * 0.9 + (System.nanoTime() - ext0) / 1e7
                        // A slow phone: shrink the working picture so frames keep up instead of skipping ahead.
                        if (extractMs > 55.0 && VideoLoad.maxW > 640f) {
                            VideoLoad.maxW = if (VideoLoad.maxW > 900f) 854f else 640f
                            VideoLoad.maxH = if (VideoLoad.maxH > 500f) 480f else 360f
                            extractMs = 0.0
                        }
                        if (bmp != null) {
                            lastFrameNs = now
                            onFrame(bmp)
                            if (shown == 0) onStatus("Playing")
                            shown++
                            if (statT0 == 0L) { statT0 = now; statPts0 = pts; statShown = shown }
                            else if (now - statT0 >= 2_000_000_000L) {
                                val adv = pts - statPts0
                                if (adv > 0L) {
                                    val speed = adv.toDouble() / ((now - statT0) / 1000.0)
                                    val shownFps = (shown - statShown) * 1_000_000_000.0 / (now - statT0)
                                    onStatus(String.format(java.util.Locale.US, "Playing %.1fx  %d fps  (file %.0f fps)%s", speed, shownFps.toInt(), if (avgFrameUs > 0L) 1_000_000.0 / avgFrameUs else 0.0, if (steady) " (steady)" else ""))
                                }
                                statT0 = now; statPts0 = pts; statShown = shown
                            }
                        } else {
                            failedConversions++
                            if (shown == 0 && failedConversions >= 15) {
                                if (lastError.isBlank()) lastError = "decoder ${name ?: mime} returned frames this app cannot read"
                                return false
                            }
                        }
                    }
                }
                c.releaseOutputBuffer(outIdx, false)
                if (eos) {
                    // Loop the clip.
                    ex.seekTo(0L, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                    c.flush()
                    inputEnded = false
                    basePts = -1L; lastPts = -1L; statT0 = 0L; guardT0 = 0L; nomNext = -1L
                }
            }
            return true
        } catch (e: Exception) {
            if (!running || token != generation) return true
            lastError = "${e.javaClass.simpleName}: ${e.message ?: "decoder failure"}"
            return false
        } finally {
            try { codec?.stop() } catch (_: Exception) { }
            try { codec?.release() } catch (_: Exception) { }
        }
    }

    fun start() {
        if (running) return
        running = true
        val token = ++generation
        worker = thread(name = "mi-video-decoder", isDaemon = true) {
            var ex: MediaExtractor? = null
            try {
                val e = MediaExtractor()
                ex = e
                e.setDataSource(context, uri, null)
                var track = -1
                var format: MediaFormat? = null
                for (i in 0 until e.trackCount) {
                    val f = e.getTrackFormat(i)
                    if ((f.getString(MediaFormat.KEY_MIME) ?: "").startsWith("video/")) { track = i; format = f; break }
                }
                if (track < 0 || format == null) { onStatus("Video error: no video track in this file"); return@thread }
                e.selectTrack(track)
                // Count the frames and use the file's duration: this gives the true speed even when the
                // timestamps inside the file are unusual (variable frame rate, editor apps, downloaded clips).
                try {
                    var cnt = 0L; var firstUs = -1L; var lastUs = 0L
                    while (true) {
                        val t = e.sampleTime
                        if (t < 0L) break
                        if (firstUs < 0L) firstUs = t
                        if (t > lastUs) lastUs = t
                        cnt++
                        if (!e.advance()) break
                    }
                    val durUs = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else 0L
                    val spanUs = if (cnt > 1L) lastUs - firstUs else 0L
                    val basis = if (durUs > 0L) durUs else if (cnt > 1L) spanUs + spanUs / (cnt - 1L) else 0L
                    avgFrameUs = if (cnt > 1L && basis > 0L) (basis / cnt).coerceIn(4_000L, 100_000L) else 0L
                } catch (_: Exception) { avgFrameUs = 0L }
                val mime = format.getString(MediaFormat.KEY_MIME) ?: ""
                val rotation = if (format.containsKey(MediaFormat.KEY_ROTATION)) format.getInteger(MediaFormat.KEY_ROTATION) else 0
                durationMs = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) / 1000L else 0L
                format.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
                var played = false
                for (name in decoderNames(format, mime)) {
                    if (!(running && token == generation)) { played = true; break }
                    lastError = ""
                    if (decodeWith(name, e, format, mime, rotation, token)) { played = true; break }
                }
                if (!played && running && token == generation) {
                    val w = if (format.containsKey(MediaFormat.KEY_WIDTH)) format.getInteger(MediaFormat.KEY_WIDTH) else 0
                    val h = if (format.containsKey(MediaFormat.KEY_HEIGHT)) format.getInteger(MediaFormat.KEY_HEIGHT) else 0
                    onStatus("Video error: this phone cannot play $mime ${w}x$h (${lastError.ifBlank { "no usable decoder" }})")
                }
            } catch (t: Exception) {
                if (running && token == generation) onStatus("Video error: ${t.message ?: "file cannot be opened"}")
            } finally {
                try { ex?.release() } catch (_: Exception) { }
                if (token == generation) onStatus("Stopped")
            }
        }
    }

    fun stop() {
        running = false
        generation++
        worker = null
    }
}

/** Decodes a file's audio track to PCM and feeds the live mixer; output is silent when not live. */
class VideoAudioFeed(
    private val context: Context,
    private val uri: Uri,
    private val onPcm: (ShortArray, Int, Int) -> Unit,
    private val onStatus: (String) -> Unit = {}
) {
    @Volatile private var running = false
    @Volatile private var generation = 0
    @Volatile private var codec: MediaCodec? = null
    @Volatile private var extractor: MediaExtractor? = null
    private var worker: Thread? = null
    @Volatile var positionMs: Long = 0L
        private set
    @Volatile var durationMs: Long = 0L
        private set
    @Volatile private var requestedSeekUs: Long = -1L

    fun seekBy(deltaMs: Long) {
        val target = (positionMs + deltaMs).coerceIn(0L, durationMs.coerceAtLeast(0L))
        requestedSeekUs = target * 1000L
    }

    fun start() {
        if (running) return
        running = true
        val token = ++generation
        worker = thread(name = "mi-video-audio", isDaemon = true) {
            var c: MediaCodec? = null
            var ex: MediaExtractor? = null
            try {
                ex = MediaExtractor()
                ex.setDataSource(context, uri, null)
                extractor = ex
                var track = -1
                var format: MediaFormat? = null
                for (i in 0 until ex.trackCount) {
                    val f = ex.getTrackFormat(i)
                    val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
                    if (mime.startsWith("audio/")) { track = i; format = f; break }
                }
                if (track < 0 || format == null) { onStatus("No audio track"); return@thread }
                ex.selectTrack(track)
                durationMs = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) / 1000L else 0L
                val mime = format.getString(MediaFormat.KEY_MIME)!!
                c = MediaCodec.createDecoderByType(mime)
                codec = c
                c.configure(format, null, null, 0)
                c.start()
                val info = MediaCodec.BufferInfo()
                var inputEnded = false
                var basePts = -1L
                var baseClock = 0L
                while (running && token == generation) {
                    val seekUs = requestedSeekUs
                    if (seekUs >= 0L) {
                        requestedSeekUs = -1L
                        ex.seekTo(seekUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                        c.flush(); inputEnded = false; basePts = -1L; baseClock = 0L
                        positionMs = seekUs / 1000L
                    }
                    if (!inputEnded) {
                        val ii = c.dequeueInputBuffer(5_000)
                        if (ii >= 0) {
                            val b = c.getInputBuffer(ii)!!
                            b.clear()
                            val n = ex.readSampleData(b, 0)
                            if (n < 0) {
                                c.queueInputBuffer(ii, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputEnded = true
                            } else {
                                c.queueInputBuffer(ii, 0, n, ex.sampleTime.coerceAtLeast(0), 0)
                                ex.advance()
                            }
                        }
                    }
                    val oi = c.dequeueOutputBuffer(info, 5_000)
                    if (oi >= 0) {
                        val eos = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                        if (info.size > 0) {
                            if (basePts < 0) { basePts = info.presentationTimeUs; baseClock = System.nanoTime() }
                            positionMs = info.presentationTimeUs / 1000L
                            val target = baseClock + (info.presentationTimeUs - basePts).coerceAtLeast(0) * 1000L
                            // Keep audio exactly at real time (a small lead keeps the mixer fed). The old 20 ms cap let it run fast.
                            var wait = target - System.nanoTime() - 80_000_000L
                            while (running && token == generation && requestedSeekUs < 0L && wait > 1_000_000L) {
                                Thread.sleep((wait / 1_000_000L).coerceIn(1L, 20L))
                                wait = target - System.nanoTime() - 80_000_000L
                            }
                            val out = c.getOutputBuffer(oi)
                            if (out != null) {
                                val of = c.outputFormat
                                val rate = if (of.containsKey(MediaFormat.KEY_SAMPLE_RATE)) of.getInteger(MediaFormat.KEY_SAMPLE_RATE) else 44100
                                val channels = if (of.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) of.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 2) else 2
                                val bytes = out.duplicate().apply { position(info.offset); limit(info.offset + info.size) }.slice().order(java.nio.ByteOrder.LITTLE_ENDIAN)
                                val count = bytes.remaining() / 2
                                val raw = ShortArray(count)
                                for (i in 0 until count) raw[i] = bytes.short
                                val mono = if (channels == 1) raw else ShortArray(raw.size / channels) { i ->
                                    ((raw[i * channels].toInt() + raw[i * channels + 1].toInt()) / 2).toShort()
                                }
                                if (mono.isNotEmpty()) onPcm(mono, mono.size, rate)
                            }
                        }
                        c.releaseOutputBuffer(oi, false)
                        if (eos) {
                            ex.seekTo(0, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                            c.flush()
                            inputEnded = false
                            basePts = -1L
                        }
                    }
                }
            } catch (e: Exception) {
                if (running && token == generation) onStatus("Audio decode: ${e.message ?: "unsupported audio"}")
            } finally {
                try { c?.stop() } catch (_: Exception) { }
                try { c?.release() } catch (_: Exception) { }
                try { ex?.release() } catch (_: Exception) { }
                codec = null; extractor = null
            }
        }
    }

    fun stop() {
        running = false
        generation++
        worker?.interrupt()
    }
}

/* =========== VIDEO: hardware H.264 from the camera phone to the studio phone =========== */

/** Camera phone: sends H.264 to every connected studio. Slow clients never build up lag: stale frames are dropped. */
class H264Server(private val port: Int = 8080) {
    private class Conn(val s: Socket) { val q = LinkedBlockingQueue<ByteArray>(8); @Volatile var needKey = true }
    private val conns = CopyOnWriteArrayList<Conn>()
    @Volatile private var cfg: ByteArray? = null
    @Volatile private var running = false
    private var server: ServerSocket? = null
    @Volatile var onNeedKey: (() -> Unit)? = null
    /** Number of Studio phones currently connected to this camera. */
    val clientCount: Int get() = conns.size

    fun start() {
        running = true
        thread(isDaemon = true) {
            try {
                val ss = ServerSocket().apply { reuseAddress = true; bind(InetSocketAddress(port)) }
                server = ss
                while (running) {
                    val s = ss.accept(); s.tcpNoDelay = true; s.sendBufferSize = 64 * 1024
                    val c = Conn(s); cfg?.let { c.q.offer(it) }
                    conns.add(c); onNeedKey?.invoke()
                    thread(isDaemon = true) {
                        try {
                            val out = BufferedOutputStream(s.getOutputStream(), 65536)
                            while (running) { val m = c.q.take(); out.write(m); if (c.q.isEmpty()) out.flush() }
                        } catch (e: Exception) { }
                        conns.remove(c); try { s.close() } catch (e: Exception) { }
                    }
                }
            } catch (e: Exception) { }
        }
    }

    fun config(w: Int, h: Int, d: ByteArray) {
        val b = ByteBuffer.allocate(9 + d.size); b.put(1); b.putShort(w.toShort()); b.putShort(h.toShort()); b.putInt(d.size); b.put(d)
        val m = b.array(); cfg = m
        for (c in conns) { c.needKey = true; c.q.offer(m) }
    }

    fun frame(key: Boolean, rot: Int, d: ByteArray) {
        val b = ByteBuffer.allocate(6 + d.size); b.put(2); b.put(((if (key) 1 else 0) or (((rot / 90) and 3) shl 1)).toByte()); b.putInt(d.size); b.put(d)
        val m = b.array()
        for (c in conns) {
            if (c.needKey && !key) continue
            if (key) c.needKey = false
            if (!c.q.offer(m)) { c.q.clear(); c.needKey = true; onNeedKey?.invoke() }
        }
    }

    fun stop() { running = false; try { server?.close() } catch (e: Exception) { }; for (c in conns) try { c.s.close() } catch (e: Exception) { } }
}

/** Camera phone: hardware encoder fed directly by the camera (no CPU conversion). */
class CamEncoder(private val w: Int, private val h: Int, private val bitrate: Int, private val server: H264Server, private val onStats: (String) -> Unit) {
    @Volatile var rot = 0
    @Volatile private var running = false
    private var codec: MediaCodec? = null
    lateinit var surface: Surface

    private fun make(level: Int): MediaCodec {
        val f = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
            setInteger(MediaFormat.KEY_FRAME_RATE, 30)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            if (level == 0) {
                setInteger(MediaFormat.KEY_BITRATE_MODE, MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR)
                setInteger(MediaFormat.KEY_PRIORITY, 0)
                setInteger(MediaFormat.KEY_PROFILE, MediaCodecInfo.CodecProfileLevel.AVCProfileBaseline)
                setInteger("prepend-sps-pps-to-idr-frames", 1)
            }
        }
        val c = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        try { c.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE) } catch (e: Exception) { c.release(); throw e }
        return c
    }

    fun start() {
        val c = try { make(0) } catch (e: Exception) { make(1) }
        surface = c.createInputSurface(); c.start(); codec = c; running = true
        server.onNeedKey = { requestKey() }
        thread(isDaemon = true) {
            val info = MediaCodec.BufferInfo(); var fc = 0; var bytes = 0; var t0 = System.nanoTime()
            try {
                while (running) {
                    val i = c.dequeueOutputBuffer(info, 10000)
                    if (i < 0) continue
                    val buf = c.getOutputBuffer(i)
                    if (buf != null && info.size > 0) {
                        buf.position(info.offset); buf.limit(info.offset + info.size)
                        val d = ByteArray(info.size); buf.get(d)
                        if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) server.config(w, h, d)
                        else {
                            server.frame(info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME != 0, rot, d)
                            fc++; bytes += d.size
                            val now = System.nanoTime()
                            if (now - t0 >= 1_000_000_000L) { onStats("${w}x$h  •  $fc fps  •  ${"%.1f".format(bytes * 8 / 1e6)} Mbps"); fc = 0; bytes = 0; t0 = now }
                        }
                    }
                    c.releaseOutputBuffer(i, false)
                }
            } catch (e: Exception) { } finally { try { c.stop(); c.release() } catch (e: Exception) { }; try { surface.release() } catch (e: Exception) { } }
        }
    }

    fun requestKey() { try { codec?.setParameters(Bundle().apply { putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0) }) } catch (e: Exception) { } }
    fun stop() { running = false }
}

/** Studio phone: hardware H.264 decoder -> newest frame only. */
class H264Client(private val host: String, private val port: Int, private val onFrame: (Bitmap) -> Unit, private val onStatus: (String) -> Unit) {
    @Volatile private var running = true
    @Volatile private var rot = 0
    private var dec: MediaCodec? = null
    private var reader: ImageReader? = null
    private var ht: HandlerThread? = null
    private var skipKey = true
    private var pts = 0L
    private var cnt = 0
    private var imageCount = 0
    private var t0 = System.nanoTime()

    private fun teardown() {
        val d = dec; dec = null
        try { d?.stop(); d?.release() } catch (e: Exception) { }
        try { reader?.close() } catch (e: Exception) { }
        reader = null
    }

    private fun setup(w: Int, h: Int, cfg: ByteArray) {
        teardown()
        val th = ht ?: HandlerThread("mi-img").also { it.start(); ht = it }
        val ir = ImageReader.newInstance(w, h, ImageFormat.YUV_420_888, 3)
        ir.setOnImageAvailableListener(ImageReader.OnImageAvailableListener { r ->
            val img = try { r.acquireLatestImage() } catch (e: Exception) { null }
            if (img != null) {
                try {
                    if (++imageCount % 2 != 0) return@OnImageAvailableListener
                    val p = img.planes
                    val nv = buildNv21(img.width, img.height, p[0].buffer, p[0].rowStride, p[1].buffer, p[1].rowStride, p[1].pixelStride, p[2].buffer, p[2].rowStride, p[2].pixelStride)
                    val bmp = nv21ToBitmap(nv, img.width, img.height, 72)
                    if (bmp != null) {
                        onFrame(rotateBmp(bmp, rot)); cnt++
                        val now = System.nanoTime()
                        if (now - t0 >= 1_000_000_000L) { onStatus("$cnt fps"); cnt = 0; t0 = now }
                    }
                } catch (e: Exception) { } finally { img.close() }
            }
        }, Handler(th.looper))
        val f = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h)
        if (Build.VERSION.SDK_INT >= 30) f.setInteger(MediaFormat.KEY_LOW_LATENCY, 1)
        f.setInteger("vendor.qti-ext-dec-low-latency.enable", 1)
        val d = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        d.configure(f, ir.surface, null, 0)
        d.start()
        val i = d.dequeueInputBuffer(20000)
        if (i >= 0) { d.getInputBuffer(i)!!.apply { clear(); put(cfg) }; d.queueInputBuffer(i, 0, cfg.size, 0, MediaCodec.BUFFER_FLAG_CODEC_CONFIG) }
        dec = d; reader = ir; skipKey = true
        thread(isDaemon = true) {
            val info = MediaCodec.BufferInfo()
            try { while (dec === d) { val o = d.dequeueOutputBuffer(info, 10000); if (o >= 0) d.releaseOutputBuffer(o, true) } } catch (e: Exception) { }
        }
    }

    private fun feed(d: ByteArray, key: Boolean) {
        val c = dec ?: return
        if (skipKey && !key) return
        val i = c.dequeueInputBuffer(20000)
        if (i < 0) { skipKey = true; return }
        if (key) skipKey = false
        c.getInputBuffer(i)!!.apply { clear(); put(d) }
        c.queueInputBuffer(i, 0, d.size, pts, 0); pts += 33333
    }

    fun start() {
        thread(isDaemon = true) {
            while (running) {
                var linked = false
                try {
                    onStatus("Connecting...")
                    Socket().use { s ->
                        s.tcpNoDelay = true; s.receiveBufferSize = 128 * 1024
                        s.connect(InetSocketAddress(host, port), 4000); s.soTimeout = 8000
                        val din = DataInputStream(BufferedInputStream(s.getInputStream(), 65536))
                        linked = true
                        onStatus("Connected, no video yet")
                        while (running) {
                            when (din.readUnsignedByte()) {
                                1 -> { val w = din.readUnsignedShort(); val h = din.readUnsignedShort(); val d = ByteArray(din.readInt()); din.readFully(d); setup(w, h, d); onStatus("Receiving video...") }
                                2 -> { val fl = din.readUnsignedByte(); val d = ByteArray(din.readInt()); din.readFully(d); rot = ((fl shr 1) and 3) * 90; feed(d, fl and 1 != 0) }
                                else -> throw IOException("bad data")
                            }
                        }
                    }
                } catch (e: Exception) { if (running) onStatus(if (!linked) "Can't reach camera" else "Connection lost") }
                teardown()
                if (running) Thread.sleep(1500)
            }
            ht?.quitSafely()
        }
    }

    fun stop() { running = false }
}

/* =========== AUDIO =========== */

fun pcmLevel(b: ByteArray, n: Int): Float {
    var sum = 0.0; var i = 0
    while (i + 1 < n) { val v = ((b[i + 1].toInt() shl 8) or (b[i].toInt() and 0xFF)).toShort().toInt(); sum += v.toDouble() * v; i += 2 }
    return minOf(1f, (Math.sqrt(sum / maxOf(1, n / 2)) / 32768.0 * 4).toFloat())
}

/** Camera phone: always listening to the chosen input (phone mic or iRig/USB), sends it to the studio. */
class AudioServer(private val device: AudioDeviceInfo?, private val onLevel: (Float) -> Unit, private val port: Int = 8081) {
    @Volatile private var running = false
    private var server: ServerSocket? = null
    private val clients = CopyOnWriteArrayList<Socket>()

    @SuppressLint("MissingPermission")
    fun start() {
        running = true
        thread(isDaemon = true) {
            try {
                val ss = ServerSocket().apply { reuseAddress = true; bind(InetSocketAddress(port)) }
                server = ss
                while (running) { val c = ss.accept(); c.tcpNoDelay = true; clients.add(c) }
            } catch (e: Exception) { }
        }
        thread(isDaemon = true) {
            val effs = ArrayList<AudioEffect>()
            try {
                val min = AudioRecord.getMinBufferSize(16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
                val rec = AudioRecord(MediaRecorder.AudioSource.MIC, 16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, 4096))
                if (device != null) rec.setPreferredDevice(device)
                try {
                    if (NoiseSuppressor.isAvailable()) NoiseSuppressor.create(rec.audioSessionId)?.let { it.setEnabled(true); effs.add(it) }
                    if (AutomaticGainControl.isAvailable()) AutomaticGainControl.create(rec.audioSessionId)?.let { it.setEnabled(true); effs.add(it) }
                } catch (e: Exception) { }
                rec.startRecording()
                val buf = ByteArray(640)
                try {
                    while (running) {
                        val n = rec.read(buf, 0, buf.size)
                        if (n > 0) {
                            onLevel(pcmLevel(buf, n))
                            for (c in clients) { try { c.getOutputStream().write(buf, 0, n) } catch (e: Exception) { clients.remove(c); try { c.close() } catch (x: Exception) { } } }
                        }
                    }
                } finally { rec.stop(); rec.release() }
            } catch (e: Exception) { } finally { effs.forEach { try { it.release() } catch (e: Exception) { } } }
        }
    }

    fun stop() { running = false; try { server?.close() } catch (e: Exception) { }; for (c in clients) try { c.close() } catch (e: Exception) { } }
}

abstract class AudioSrc {
    @Volatile var volume = 0.8f
    @Volatile var tap: ((ShortArray, Int, Int) -> Unit)? = null
    @Volatile var nr = 1
    @Volatile protected var running = true
    open fun stop() { running = false }
}

fun shortLevel(a: ShortArray, n: Int): Float {
    var sum = 0.0
    for (i in 0 until n) sum += a[i].toDouble() * a[i]
    return minOf(1f, (Math.sqrt(sum / maxOf(1, n)) / 32768.0 * 4).toFloat())
}

/** Rumble filter + adaptive noise gate. Cuts hiss, fans and room noise between words; keeps the main voice. */
class VoiceFilter(private val sr: Int) {
    private val a = 1f / (1f + 2f * Math.PI.toFloat() * 100f / sr)
    private var hpPrev = 0f; private var xPrev = 0f
    private var env = 0f; private var floor = 200f; private var g = 1f; private var hold = 0; private var calib = (1.5f * sr).toInt()
    private val atk = 1f / (0.005f * sr); private val rel = 1f / (0.08f * sr)
    private val gOpen = 1f / (0.003f * sr); private val gClose = 1f / (0.12f * sr)
    private val holdN = (0.18f * sr).toInt()
    private val rise = 1f / (30f * sr); private val riseFast = 1f / (0.3f * sr)

    fun process(buf: ShortArray, n: Int, level: Int) {
        if (level == 0) return
        val ratio = if (level == 2) 3.5f else 2.2f
        val closed = if (level == 2) 0.04f else 0.3f
        for (i in 0 until n) {
            val x = buf[i].toFloat()
            val hp = a * (hpPrev + x - xPrev); xPrev = x; hpPrev = hp
            val ab = Math.abs(hp)
            env += (ab - env) * (if (ab > env) atk else rel)
            if (calib > 0) calib--
            floor = if (env < floor) maxOf(env, 30f) else minOf(2500f, floor + (env - floor) * (if (calib > 0) riseFast else rise))
            val open = env > floor * ratio
            if (open) hold = holdN else if (hold > 0) hold--
            val target = if (open || hold > 0) 1f else closed
            g += (target - g) * (if (target > g) gOpen else gClose)
            var v = hp * g
            if (v > 32000f) v = 32000f else if (v < -32000f) v = -32000f
            buf[i] = v.toInt().toShort()
        }
    }
}

/** Studio phone: plays the camera phone's audio. [volume] is the mixer fader. */
class AudioClient(private val host: String, private val port: Int, private val onLevel: (Float) -> Unit) : AudioSrc() {
    fun start() {
        thread(isDaemon = true) {
            val vf = VoiceFilter(16000)
            while (running) {
                try {
                    val s = Socket(); s.tcpNoDelay = true; s.connect(InetSocketAddress(host, port), 3000)
                    s.use { sock ->
                        val din = DataInputStream(BufferedInputStream(sock.getInputStream(), 8192))
                        val min = AudioTrack.getMinBufferSize(16000, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
                        val t = AudioTrack.Builder()
                            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                            .setAudioFormat(AudioFormat.Builder().setSampleRate(16000).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                            .setBufferSizeInBytes(maxOf(min, 2048)).setTransferMode(AudioTrack.MODE_STREAM)
                            .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY).build()
                        t.play()
                        val buf = ByteArray(640); val sa = ShortArray(320)
                        try {
                            while (running) {
                                val av = din.available()
                                if (av > 6400) din.skipBytes((av - 1920) and 1.inv())
                                din.readFully(buf)
                                for (k in sa.indices) sa[k] = ((buf[2 * k + 1].toInt() shl 8) or (buf[2 * k].toInt() and 0xFF)).toShort()
                                vf.process(sa, sa.size, nr)
                                tap?.invoke(sa, sa.size, 16000)
                                t.setVolume(volume); t.write(sa, 0, sa.size); onLevel(shortLevel(sa, sa.size) * volume)
                            }
                        } finally { t.stop(); t.release(); onLevel(0f) }
                    }
                } catch (e: Exception) { }
                if (running) Thread.sleep(1500)
            }
        }
    }
}

/** IP Webcam (Android app) audio: WAV stream over HTTP. */
class WavClient(private val url: String, private val onLevel: (Float) -> Unit) : AudioSrc() {
    fun start() {
        thread(isDaemon = true) {
            while (running) {
                try {
                    val u = URL(url); val port = if (u.port > 0) u.port else 80
                    Socket().use { s ->
                        s.tcpNoDelay = true; s.connect(InetSocketAddress(u.host, port), 3000); s.soTimeout = 8000
                        val auth = u.userInfo?.let { "Authorization: Basic " + Base64.encodeToString(it.toByteArray(), Base64.NO_WRAP) + "\r\n" } ?: ""
                        s.getOutputStream().write("GET ${u.file} HTTP/1.1\r\nHost: ${u.host}\r\n${auth}Connection: keep-alive\r\n\r\n".toByteArray())
                        val ins = BufferedInputStream(s.getInputStream(), 16384); val din = DataInputStream(ins)
                        var m = 0
                        while (m < 4) { val b = ins.read(); if (b < 0) throw IOException("eof"); m = if (b == "\r\n\r\n"[m].code) m + 1 else if (b == 13) 1 else 0 }
                        val hd = ByteArray(44); din.readFully(hd)
                        if (String(hd, 0, 4) != "RIFF") throw IOException("not wav")
                        val bb = ByteBuffer.wrap(hd).order(java.nio.ByteOrder.LITTLE_ENDIAN)
                        val ch = bb.getShort(22).toInt().coerceIn(1, 2); val sr = bb.getInt(24)
                        val min = AudioTrack.getMinBufferSize(sr, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
                        val t = AudioTrack.Builder()
                            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                            .setAudioFormat(AudioFormat.Builder().setSampleRate(sr).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                            .setBufferSizeInBytes(maxOf(min, 4096)).setTransferMode(AudioTrack.MODE_STREAM).setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY).build()
                        t.play()
                        val vf = VoiceFilter(sr)
                        val frame = 640 * ch; val buf = ByteArray(frame); val sa = ShortArray(320)
                        try {
                            while (running) {
                                val av = din.available()
                                if (av > sr * 2 * ch / 4) din.skipBytes((av - sr * ch / 4) and (2 * ch - 1).inv())
                                din.readFully(buf)
                                for (k in sa.indices) sa[k] = ((buf[ch * 2 * k + 1].toInt() shl 8) or (buf[ch * 2 * k].toInt() and 0xFF)).toShort()
                                vf.process(sa, sa.size, nr)
                                tap?.invoke(sa, sa.size, sr)
                                t.setVolume(volume); t.write(sa, 0, sa.size); onLevel(shortLevel(sa, sa.size) * volume)
                            }
                        } finally { t.stop(); t.release(); onLevel(0f) }
                    }
                } catch (e: Exception) { }
                if (running) Thread.sleep(2000)
            }
        }
    }
}

/** Studio phone: reads the chosen main input (phone mic, iRig, USB audio) for the meter and the stream. */
class MicMeter(private val onLevel: (Float) -> Unit) {
    @Volatile private var gen = 0
    @Volatile var tap: ((ShortArray, Int, Int) -> Unit)? = null
    @Volatile var nr = 1
    /** 0 = mono/auto, 1 = channel 1 (left), 2 = channel 2 (right), 3 = both channels mixed. For USB sound cards and mixers. */
    @Volatile var channelMode = 0
    /** Extra input level for weak line-level sources such as an iRig or a mixer (1 = no change). */
    @Volatile var inputGain = 1f
    /** Last time audio data arrived from the input, and last time it carried a real signal (not digital silence). */
    @Volatile var lastDataNs = 0L
    @Volatile var lastSignalNs = 0L

    @SuppressLint("MissingPermission")
    fun start(device: AudioDeviceInfo?) {
        val my = ++gen
        lastDataNs = System.nanoTime(); lastSignalNs = lastDataNs
        thread(isDaemon = true) {
            val effs = ArrayList<AudioEffect>()
            try {
                var rate = 44100
                var stereo = false
                var chosen: AudioRecord? = null
                val tries = if (channelMode != 0) listOf(44100 to true, 48000 to true, 44100 to false, 48000 to false) else listOf(44100 to false, 48000 to false)
                // An external input (iRig, mixer, USB sound card) is taken raw: no noise reduction or automatic gain from the phone.
                val srcs = if (device != null && android.os.Build.VERSION.SDK_INT >= 24) intArrayOf(MediaRecorder.AudioSource.UNPROCESSED, MediaRecorder.AudioSource.MIC) else intArrayOf(MediaRecorder.AudioSource.MIC)
                search@ for (src in srcs) {
                    for ((r, st) in tries) {
                        val mask = if (st) AudioFormat.CHANNEL_IN_STEREO else AudioFormat.CHANNEL_IN_MONO
                        val min = AudioRecord.getMinBufferSize(r, mask, AudioFormat.ENCODING_PCM_16BIT)
                        if (min <= 0) continue
                        val ar = try { AudioRecord(src, r, mask, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, 8192)) } catch (e: Exception) { null }
                        if (ar != null && ar.state == AudioRecord.STATE_INITIALIZED) { chosen = ar; rate = r; stereo = st; break@search } else ar?.release()
                    }
                }
                val rec = chosen ?: return@thread
                if (device != null) rec.setPreferredDevice(device)
                if (device == null) try {
                    if (NoiseSuppressor.isAvailable()) NoiseSuppressor.create(rec.audioSessionId)?.let { it.setEnabled(true); effs.add(it) }
                    if (AutomaticGainControl.isAvailable()) AutomaticGainControl.create(rec.audioSessionId)?.let { it.setEnabled(true); effs.add(it) }
                } catch (e: Exception) { }
                rec.startRecording()
                val vf = VoiceFilter(rate)
                val buf = ShortArray(2048)
                val raw = ShortArray(4096)
                try {
                    while (gen == my) {
                        var n: Int
                        if (stereo) {
                            val got = rec.read(raw, 0, raw.size)
                            n = if (got > 0) got / 2 else got
                            if (n > 0) {
                                val mode = channelMode
                                for (i in 0 until n) {
                                    val l = raw[2 * i].toInt(); val rr = raw[2 * i + 1].toInt()
                                    buf[i] = (when (mode) { 1 -> l; 2 -> rr; else -> (l + rr) / 2 }).toShort()
                                }
                            }
                        } else n = rec.read(buf, 0, buf.size)
                        if (n > 0) {
                            val now = System.nanoTime(); lastDataNs = now
                            var pk = 0
                            for (i in 0 until n) { val a = if (buf[i] < 0) -buf[i].toInt() else buf[i].toInt(); if (a > pk) pk = a }
                            if (pk >= 2) lastSignalNs = now
                            val g = inputGain
                            if (g != 1f) for (i in 0 until n) buf[i] = (buf[i] * g).toInt().coerceIn(-32768, 32767).toShort()
                            vf.process(buf, n, nr); tap?.invoke(buf, n, rate); onLevel(shortLevel(buf, n))
                        } else Thread.sleep(20)
                    }
                } finally { rec.stop(); rec.release() }
            } catch (e: Exception) { } finally { effs.forEach { try { it.release() } catch (e: Exception) { } } }
        }
    }

    fun stop() { gen++ }
}

fun usbInputs(ctx: Context): List<AudioDeviceInfo> =
    (ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager).getDevices(AudioManager.GET_DEVICES_INPUTS)
        .filter { it.type == AudioDeviceInfo.TYPE_USB_DEVICE || it.type == AudioDeviceInfo.TYPE_USB_HEADSET || it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET }

/** IPv4 addresses on Wi-Fi / hotspot interfaces first, then other non-cellular ones. Mobile-data addresses are left out because the other phone can never reach them. */
fun wifiFirstIps(): List<String> = try {
    val all = NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }
    fun ipsOf(n: NetworkInterface) = n.inetAddresses.toList().filter { it is Inet4Address && !it.isLoopbackAddress }.mapNotNull { it.hostAddress }
    fun isWifi(n: NetworkInterface): Boolean { val nm = n.name.lowercase(); return nm.startsWith("wlan") || nm.startsWith("swlan") || nm.startsWith("ap") || nm.startsWith("softap") || nm.startsWith("p2p") || nm.startsWith("eth") }
    fun isCellular(n: NetworkInterface): Boolean { val nm = n.name.lowercase(); return nm.startsWith("rmnet") || nm.startsWith("ccmni") || nm.startsWith("dummy") || nm.startsWith("tun") || nm.startsWith("v4-") || nm.startsWith("clat") || nm.startsWith("ppp") || nm.startsWith("ipsec") }
    val wifi = all.filter { isWifi(it) }
    val other = all.filter { !isWifi(it) && !isCellular(it) }
    (wifi.flatMap { ipsOf(it) } + other.flatMap { ipsOf(it) }).distinct()
} catch (e: Exception) { emptyList() }

fun localIps(): String = wifiFirstIps().joinToString("   or   ").ifBlank { "not connected to Wi-Fi" }

/* =========== SCREENS =========== */

@Composable
fun SmallChip(text: String, on: Boolean, onClick: () -> Unit) {
    Box(Modifier.clip(RoundedCornerShape(16.dp)).background(if (on) Color(0xFF3B82F6) else Color(0xFF182234)).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 5.dp)) {
        Text(text, color = Color.White, fontSize = 11.sp)
    }
}

/* =========== IP cameras (IP Webcam app and any MJPEG camera), network scan, studio phone camera =========== */

class MjpegClient(private val url: String, private val onFrame: (Bitmap) -> Unit, private val onStatus: (String) -> Unit) {
    @Volatile private var running = true
    private val latest = AtomicReference<ByteArray?>(null)

    fun start() {
        thread(isDaemon = true) {
            var cnt = 0; var t0 = System.nanoTime()
            while (running) {
                val f = latest.getAndSet(null)
                if (f == null) { Thread.sleep(3); continue }
                try {
                    val b = BitmapFactory.decodeByteArray(f, 0, f.size)
                    if (b != null) {
                        onFrame(b); cnt++
                        val now = System.nanoTime()
                        if (now - t0 >= 1_000_000_000L) { onStatus("$cnt fps"); cnt = 0; t0 = now }
                    }
                } catch (e: Exception) { }
            }
        }
        thread(isDaemon = true) {
            while (running) {
                try {
                    onStatus("Connecting...")
                    val u = URL(url); val port = if (u.port > 0) u.port else 80
                    Socket().use { s ->
                        s.tcpNoDelay = true; s.receiveBufferSize = 128 * 1024
                        s.connect(InetSocketAddress(u.host, port), 4000); s.soTimeout = 8000
                        val auth = u.userInfo?.let { "Authorization: Basic " + Base64.encodeToString(it.toByteArray(), Base64.NO_WRAP) + "\r\n" } ?: ""
                        val path = if (u.file.isNullOrEmpty()) "/" else u.file
                        s.getOutputStream().write("GET $path HTTP/1.1\r\nHost: ${u.host}\r\n${auth}Connection: keep-alive\r\n\r\n".toByteArray())
                        val ins = s.getInputStream(); onStatus("")
                        val buf = ByteArray(16384); val frame = ByteArrayOutputStream(262144)
                        var inFrame = false; var prev = 0; var seg = 0
                        while (running) {
                            val n = ins.read(buf); if (n < 0) break
                            seg = 0
                            for (i in 0 until n) {
                                val b = buf[i].toInt() and 0xFF
                                if (!inFrame) {
                                    if (prev == 0xFF && b == 0xD8) { inFrame = true; frame.reset(); frame.write(0xFF); frame.write(0xD8); seg = i + 1 }
                                } else if (prev == 0xFF && b == 0xD9) {
                                    frame.write(buf, seg, i - seg + 1); inFrame = false
                                    latest.set(frame.toByteArray())
                                }
                                prev = b
                            }
                            if (inFrame && seg < n) frame.write(buf, seg, n - seg)
                        }
                    }
                } catch (e: Exception) { }
                if (running) { onStatus("Reconnecting..."); Thread.sleep(1500) }
            }
        }
    }

    fun stop() { running = false }
}

class Found(val ip: String, val kind: String)

/** Looks for MI cameras and IP Webcam phones on the same Wi-Fi (port 8080). */
fun scanCameras(onFound: (Found) -> Unit, onDone: () -> Unit) {
    val own = wifiFirstIps().filter { it.startsWith("192.168.") || it.startsWith("10.") || it.startsWith("172.") }
    if (own.isEmpty()) { onDone(); return }
    val prefixes = own.map { it.substringBeforeLast(".") }.distinct()
    val pool = Executors.newFixedThreadPool(48)
    val left = java.util.concurrent.atomic.AtomicInteger(254 * prefixes.size)
    for (prefix in prefixes) {
        for (i in 1..254) {
            val ip = "$prefix.$i"
            pool.execute {
                try {
                    if (ip !in own) Socket().use { s ->
                        s.connect(InetSocketAddress(ip, 8080), 500); s.soTimeout = 1800
                        s.getOutputStream().write("GET /video HTTP/1.0\r\n\r\n".toByteArray())
                        val b = ByteArray(8); val n = s.getInputStream().read(b)
                        if (n > 0) { if (String(b, 0, minOf(n, 5)) == "HTTP/") onFound(Found(ip, "IP Camera")) else if (b[0].toInt() == 1) onFound(Found(ip, "MI Camera")) }
                    }
                } catch (e: Exception) { }
                if (left.decrementAndGet() == 0) { pool.shutdown(); onDone() }
            }
        }
    }
}


/** Uses Android Camera2's external-camera enumeration for UVC/USB capture devices when
 * the phone vendor exposes them through CameraX. This is hardware/OS dependent. */
fun startExternalCamera(
    owner: androidx.lifecycle.LifecycleOwner,
    ctx: Context,
    onFrame: (Bitmap) -> Unit,
    onError: (String) -> Unit
): () -> Unit {
    val exec = Executors.newSingleThreadExecutor()
    val future = ProcessCameraProvider.getInstance(ctx)
    var provider: ProcessCameraProvider? = null
    val selector = CameraSelector.Builder()
        .requireLensFacing(CameraSelector.LENS_FACING_EXTERNAL)
        .build()
    future.addListener({
        try {
            val p = future.get()
            provider = p
            if (!p.hasCamera(selector)) {
                onError("No USB/UVC camera exposed by this Android device")
                return@addListener
            }
            val an = ImageAnalysis.Builder().setTargetResolution(Size(640, 360))
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
            var frameNo = 0
            an.setAnalyzer(exec) { img ->
                try {
                    if (++frameNo % 2 == 0) {
                        val pl = img.planes
                        val nv = buildNv21(img.width, img.height, pl[0].buffer, pl[0].rowStride,
                            pl[1].buffer, pl[1].rowStride, pl[1].pixelStride,
                            pl[2].buffer, pl[2].rowStride, pl[2].pixelStride)
                        nv21ToBitmap(nv, img.width, img.height, 72)?.let {
                            onFrame(rotateBmp(it, img.imageInfo.rotationDegrees))
                        }
                    }
                } finally { img.close() }
            }
            p.bindToLifecycle(owner, selector, an)
            onError("USB camera connected")
        } catch (e: Exception) {
            onError("USB camera unavailable: ${e.message ?: "connection failed"}")
        }
    }, ContextCompat.getMainExecutor(ctx))
    return { try { provider?.unbindAll() } catch (_: Exception) { }; exec.shutdown() }
}

/** The studio phone's own camera as an input (front or back). Returns a function that stops it. */
fun startLocalCamera(owner: androidx.lifecycle.LifecycleOwner, ctx: Context, front: Boolean = false, onFrame: (Bitmap) -> Unit, onStatus: (String) -> Unit = { }): () -> Unit {
    val exec = Executors.newSingleThreadExecutor()
    val future = ProcessCameraProvider.getInstance(ctx)
    var prov: ProcessCameraProvider? = null
    future.addListener({
        val p = future.get(); prov = p
        // CameraX hands us ready-made RGBA frames, which is much lighter than the old YUV -> JPEG -> Bitmap route.
        val an = ImageAnalysis.Builder().setTargetResolution(Size(1280, 720))
            .setTargetRotation(Surface.ROTATION_90)
            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
        var lastMs = 0L
        an.setAnalyzer(exec) { img ->
            try {
                val now = System.currentTimeMillis()
                // About 25 frames per second: smooth, but still gentle on entry-level phones.
                if (now - lastMs >= 38) {
                    lastMs = now
                    val bmp = try { img.toBitmap() } catch (e: Throwable) { null }
                    if (bmp != null) onFrame(rotateBmp(bmp, img.imageInfo.rotationDegrees))
                }
            } finally { img.close() }
        }
        fun bind(sel: CameraSelector): Boolean = try { p.bindToLifecycle(owner, sel, an); true } catch (e: Exception) { false }
        val wanted = if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
        val other = if (front) CameraSelector.DEFAULT_BACK_CAMERA else CameraSelector.DEFAULT_FRONT_CAMERA
        if (bind(wanted)) onStatus(if (front) "Front camera" else "Back camera")
        else if (bind(other)) onStatus(if (front) "No front camera, using back" else "No back camera, using front")
        else onStatus("Camera unavailable")
    }, ContextCompat.getMainExecutor(ctx))
    return { try { prov?.unbindAll() } catch (e: Exception) { }; exec.shutdown() }
}


/** Largest size video files are decoded to. Lowered while streaming and recording together so playback stays smooth. */
object VideoLoad {
    @Volatile var maxW = 1280f
    @Volatile var maxH = 720f
}
