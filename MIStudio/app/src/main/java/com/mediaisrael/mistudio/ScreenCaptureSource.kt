package com.mediaisrael.mistudio

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Handler
import android.os.HandlerThread
import android.util.DisplayMetrics
import android.view.WindowManager
import java.util.concurrent.atomic.AtomicBoolean

/** Captures the device display into frames that MI MIX can use as a normal video source. */
class ScreenCaptureSource(
    context: Context,
    resultCode: Int,
    resultData: Intent,
    private val onFrame: (Bitmap) -> Unit,
    private val onStatus: (String) -> Unit
) {
    private val app = context.applicationContext
    private val stopped = AtomicBoolean(false)
    private val thread = HandlerThread("mi-mix-screen-capture").apply { start() }
    private val handler = Handler(thread.looper)
    private var projection: MediaProjection? = null
    private var reader: ImageReader? = null
    private var display: VirtualDisplay? = null
    @Volatile private var lastFrameAt = 0L

    init {
        try {
            val manager = app.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            projection = manager.getMediaProjection(resultCode, resultData)
            val wm = app.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(metrics)
            val scale = minOf(1f, 1280f / metrics.widthPixels.toFloat(), 720f / metrics.heightPixels.toFloat())
            val width = (metrics.widthPixels * scale).toInt().coerceAtLeast(2) / 2 * 2
            val height = (metrics.heightPixels * scale).toInt().coerceAtLeast(2) / 2 * 2
            reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
            reader?.setOnImageAvailableListener({ source ->
                if (stopped.get()) return@setOnImageAvailableListener
                val image = try { source.acquireLatestImage() } catch (_: Exception) { null } ?: return@setOnImageAvailableListener
                val now = android.os.SystemClock.elapsedRealtime()
                if (now - lastFrameAt < 100L) { image.close(); return@setOnImageAvailableListener }
                lastFrameAt = now
                try {
                    val plane = image.planes[0]
                    val buffer = plane.buffer
                    val pixelStride = plane.pixelStride
                    val rowStride = plane.rowStride
                    val rowPadding = rowStride - pixelStride * image.width
                    val padded = Bitmap.createBitmap(image.width + rowPadding / pixelStride, image.height, Bitmap.Config.ARGB_8888)
                    padded.copyPixelsFromBuffer(buffer)
                    val frame = if (padded.width != image.width) Bitmap.createBitmap(padded, 0, 0, image.width, image.height) else padded
                    if (frame !== padded) padded.recycle()
                    onFrame(frame)
                    image.close()
                } catch (e: Exception) {
                    image.close()
                }
            }, handler)
            projection?.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() { stop() }
            }, handler)
            display = projection?.createVirtualDisplay("MI MIX Screen", width, height, metrics.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, reader?.surface, null, handler)
            onStatus("Screen capture active")
        } catch (e: Exception) {
            onStatus("Screen capture failed: ${e.message ?: "permission or device error"}")
            stop()
        }
    }

    fun stop() {
        if (!stopped.compareAndSet(false, true)) return
        try { display?.release() } catch (_: Exception) {}
        try { reader?.close() } catch (_: Exception) {}
        try { projection?.stop() } catch (_: Exception) {}
        display = null; reader = null; projection = null
        try { thread.quitSafely() } catch (_: Exception) {}
    }
}
