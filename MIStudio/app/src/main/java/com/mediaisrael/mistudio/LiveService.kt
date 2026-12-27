package com.mediaisrael.mistudio

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat

/** Keeps MI MIX alive while the app is minimized, so streaming and cameras keep working. */
class LiveService : Service() {
    private var wake: PowerManager.WakeLock? = null
    private var wifi: WifiManager.WifiLock? = null

    companion object {
        fun start(ctx: Context, mode: String) { startLiveService(ctx, mode) }
        fun stop(ctx: Context) { stopLiveService(ctx) }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun granted(p: String) = ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val mode = intent?.getStringExtra("mode") ?: "studio"
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel("mi_live", "MI MIX running", NotificationManager.IMPORTANCE_LOW))
        val launch = packageManager.getLaunchIntentForPackage(packageName) ?: Intent(this, MainActivity::class.java)
        val open = PendingIntent.getActivity(this, 0, launch, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = Notification.Builder(this, "mi_live")
            .setContentTitle("MI MIX is running")
            .setContentText(when (mode) { "camera" -> "Camera phone is active. Tap to return."; "recording" -> "Local recording is active. Tap to return."; else -> "Studio is active. Tap to return." })
            .setSmallIcon(android.R.drawable.ic_media_play).setContentIntent(open).setOngoing(true).build()
        var type = 0
        if (granted(Manifest.permission.RECORD_AUDIO)) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        if (mode == "camera" && granted(Manifest.permission.CAMERA)) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
        // Android 15 stops "data sync" services after 6 hours, so it is only the fallback when no other type applies.
        if (type == 0) type = ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        try { ServiceCompat.startForeground(this, 11, n, type) }
        catch (e: Exception) { try { startForeground(11, n) } catch (e2: Exception) { stopSelf(); return START_NOT_STICKY } }
        try {
            if (wake == null) {
                val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
                wake = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "mistudio:live").apply { setReferenceCounted(false); acquire(6 * 60 * 60 * 1000L) }
            }
            if (wifi == null) {
                val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
                val m = if (Build.VERSION.SDK_INT >= 29) WifiManager.WIFI_MODE_FULL_LOW_LATENCY else @Suppress("DEPRECATION") WifiManager.WIFI_MODE_FULL_HIGH_PERF
                wifi = wm.createWifiLock(m, "mistudio:wifi").apply { setReferenceCounted(false); acquire() }
            }
        } catch (e: Exception) { }
        return START_NOT_STICKY
    }

    /** Android 15+: called when the system time limit of a data sync service is reached. Stop cleanly instead of crashing. */
    override fun onTimeout(startId: Int, fgsType: Int) { stopSelf() }

    override fun onDestroy() {
        try { wake?.let { if (it.isHeld) it.release() } } catch (e: Exception) { }
        try { wifi?.let { if (it.isHeld) it.release() } } catch (e: Exception) { }
        super.onDestroy()
    }
}

fun startLiveService(ctx: Context, mode: String) {
    try { ContextCompat.startForegroundService(ctx, Intent(ctx, LiveService::class.java).putExtra("mode", mode)) } catch (e: Exception) { }
}

fun stopLiveService(ctx: Context) {
    try { ctx.stopService(Intent(ctx, LiveService::class.java)) } catch (e: Exception) { }
}
