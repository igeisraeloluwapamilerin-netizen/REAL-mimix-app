package com.mediaisrael.mistudio

import android.graphics.Bitmap
import android.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Public settings for the MI MIX Web Camera link. Only public values here. */
object CamLink {
    const val SUPABASE_URL = "https://ggnxuhqfckfmdzykachw.supabase.co"
    const val ANON_KEY = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6Imdnbnh1aHFmY2tmbWR6eWthY2h3Iiwicm9sZSI6ImFub24iLCJpYXQiOjE3OTQ3ODU4NDQsImV4cCI6MjExMDM2MTg0NH0.XYKqt08-6_aUTt6WAiUw5FHMeFz9ysHwnlSwB2Z2k4E"
    /** The MI MIX Web Camera page hosted as index.html on Cloudflare Workers. */
    const val PAGE_URL = "https://cam.mimixlive.stream"

    /** Reads ice.json from the camera page so relay (TURN) servers can be changed without rebuilding the app. */
    fun fetchIceServers(): JSONArray? {
        return try {
            val c = URL(PAGE_URL.trimEnd('/') + "/ice.json").openConnection() as HttpURLConnection
            try {
                c.connectTimeout = 4000; c.readTimeout = 4000
                if (c.responseCode != 200) null
                else JSONObject(c.inputStream.bufferedReader().use { it.readText() }).optJSONArray("iceServers")
            } finally { c.disconnect() }
        } catch (e: Exception) { null }
    }

    fun qrBitmap(text: String, size: Int = 600): Bitmap {
        val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size)
        val px = IntArray(size * size) { i -> if (m.get(i % size, i / size)) Color.BLACK else Color.WHITE }
        return Bitmap.createBitmap(px, size, size, Bitmap.Config.ARGB_8888)
    }
}

/** Tiny message box in Supabase used only to pair the iPhone page with the studio. */
class CamSignal(private val code: String) {
    /** Plain-words problem from the last server call, or "" when the last call worked. */
    @Volatile var lastError: String = ""

    private fun call(method: String, path: String, body: String? = null): Pair<Int, String> {
        val c = URL(CamLink.SUPABASE_URL.trimEnd('/') + path).openConnection() as HttpURLConnection
        return try {
            c.requestMethod = method
            c.connectTimeout = 8000; c.readTimeout = 10000
            c.setRequestProperty("apikey", CamLink.ANON_KEY)
            c.setRequestProperty("Authorization", "Bearer " + CamLink.ANON_KEY)
            c.setRequestProperty("Content-Type", "application/json")
            if (body != null) { c.doOutput = true; c.outputStream.use { it.write(body.toByteArray()) } }
            val rc = c.responseCode
            val s = if (rc in 200..299) c.inputStream else c.errorStream
            val text = s?.bufferedReader()?.use { it.readText() } ?: ""
            lastError = when {
                rc in 200..299 -> ""
                rc == 404 || text.contains("PGRST205") || text.contains("does not exist") -> "Camera server not set up: run 005_cam_signals.sql in Supabase"
                rc == 401 || rc == 403 -> "Camera server rejected the key ($rc)"
                else -> "Camera server error $rc"
            }
            Pair(rc, text)
        } catch (e: Exception) {
            lastError = "No internet to the camera server"
            Pair(-1, e.message ?: "")
        } finally { c.disconnect() }
    }

    fun send(role: String, kind: String, payload: JSONObject) {
        call("POST", "/rest/v1/cam_signals", JSONObject().put("code", code).put("role", role).put("kind", kind).put("payload", payload).toString())
    }

    /** New messages from [role] after [afterId], oldest first. Each item: id, kind, payload. */
    fun fetch(role: String, afterId: Long): List<Triple<Long, String, JSONObject>> {
        val (c, t) = call("GET", "/rest/v1/cam_signals?code=eq.$code&role=eq.$role&id=gt.$afterId&order=id.asc&select=id,kind,payload")
        if (c != 200) return emptyList()
        val out = ArrayList<Triple<Long, String, JSONObject>>()
        try {
            val a = JSONArray(t)
            for (i in 0 until a.length()) { val o = a.getJSONObject(i); out.add(Triple(o.getLong("id"), o.getString("kind"), o.getJSONObject("payload"))) }
        } catch (e: Exception) { }
        return out
    }

    fun cleanup() { call("POST", "/rest/v1/rpc/cam_cleanup", "{}") }
}
