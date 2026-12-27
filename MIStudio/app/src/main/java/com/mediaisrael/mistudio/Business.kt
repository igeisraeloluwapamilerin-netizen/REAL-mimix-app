package com.mediaisrael.mistudio

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

/**
 * Fill these two PUBLIC values from Supabase > Project Settings > API.
 * NEVER put the service_role key or any Paystack key in the app.
 * While they are empty the business system is OFF and MI MIX behaves exactly as before.
 */
object BizSettings {
    const val SUPABASE_URL = "https://ggnxuhqfckfmdzykachw.supabase.co"
    const val SUPABASE_ANON_KEY = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6Imdnbnh1aHFmY2tmbWR6eWthY2h3Iiwicm9sZSI6ImFub24iLCJpYXQiOjE3OTQ3ODU4NDQsImV4cCI6MjExMDM2MTg0NH0.XYKqt08-6_aUTt6WAiUw5FHMeFz9ysHwnlSwB2Z2k4E"
    // Your website address WITHOUT a trailing slash, e.g. "https://mimix.netlify.app". Used for the password-reset page.
    const val SITE_URL = ""
    // The personal edition never turns the business system on: no login, no limits, nothing locked.
    val configured: Boolean get() = BuildConfig.BUSINESS && SUPABASE_URL.startsWith("https://") && SUPABASE_ANON_KEY.length > 20
}

private val BBg = Color(0xFF070B12)
private val BSurf2 = Color(0xFF182234)
private val BBlue = Color(0xFF3B82F6)
private val BGreen = Color(0xFF10B981)
private val BRed = Color(0xFFE11D48)
private val BMuted = Color(0xFF8B97A8)
private val BAmber = Color(0xFFFBBF24)

/** Remote config, login, entitlement, limits and payments. The server is always the final authority. */
object Biz {
    private var prefs: SharedPreferences? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var access = ""
    private var refreshTok = ""
    private var entAt = 0L
    private var lastRefreshAll = 0L
    private var started = false

    var config by mutableStateOf<JSONObject?>(null)
        private set
    var entitlement by mutableStateOf<JSONObject?>(null)
        private set
    var email by mutableStateOf("")
        private set
    var pendingRef by mutableStateOf("")
        private set
    var configStale by mutableStateOf(false)
        private set
    var working by mutableStateOf(false)
        private set
    var isAdmin by mutableStateOf(false)
        private set
    var message by mutableStateOf("")
    var currency by mutableStateOf("")

    /** True when this copy was installed from Google Play. Play rules then apply: no outside payments, no outside updates. */
    var fromPlay by mutableStateOf(false)
    @Suppress("DEPRECATION")
    private fun detectInstaller(ctx: Context) {
        fromPlay = try {
            val installer = if (android.os.Build.VERSION.SDK_INT >= 30) ctx.packageManager.getInstallSourceInfo(ctx.packageName).installingPackageName
                            else ctx.packageManager.getInstallerPackageName(ctx.packageName)
            installer == "com.android.vending"
        } catch (e: Exception) { false }
    }

    fun init(ctx: Context) {
        detectInstaller(ctx)
        if (started) return
        started = true
        val p = ctx.applicationContext.getSharedPreferences("mimix_biz", Context.MODE_PRIVATE)
        prefs = p
        p.getString("cfg", null)?.let { try { config = JSONObject(it) } catch (e: Exception) { } }
        p.getString("ent", null)?.let { try { entitlement = JSONObject(it) } catch (e: Exception) { } }
        entAt = p.getLong("entAt", 0L)
        access = p.getString("access", "") ?: ""
        refreshTok = p.getString("refresh", "") ?: ""
        email = p.getString("email", "") ?: ""
        pendingRef = p.getString("pendingRef", "") ?: ""
        if (currency.isEmpty()) {
            val country = ctx.resources.configuration.locales[0].country
            currency = if (country.equals("NG", ignoreCase = true)) "NGN" else "USD"
        }
        if (!BizSettings.configured) return
        scope.launch {
            refreshAll(true)
            // Tiny version check (returns only {"version","unchanged"} when nothing changed).
            while (true) { delay(300_000); refreshConfig() }
        }
    }

    fun onResume(ctx: Context) {
        init(ctx)
        if (!BizSettings.configured) return
        scope.launch {
            if (pendingRef.isNotEmpty()) verifyPendingNow()
            refreshAll(false)
        }
    }

    // ---------- networking ----------
    private suspend fun http(method: String, path: String, body: JSONObject? = null, bearer: String? = null, prefer: String? = null): Pair<Int, String> =
        withContext(Dispatchers.IO) {
            val c = URL(BizSettings.SUPABASE_URL.trimEnd('/') + path).openConnection() as HttpURLConnection
            try {
                c.requestMethod = method
                c.connectTimeout = 12000
                c.readTimeout = 25000
                c.setRequestProperty("apikey", BizSettings.SUPABASE_ANON_KEY)
                c.setRequestProperty("Authorization", "Bearer " + (if (bearer.isNullOrEmpty()) BizSettings.SUPABASE_ANON_KEY else bearer))
                c.setRequestProperty("Content-Type", "application/json")
                if (prefer != null) c.setRequestProperty("Prefer", prefer)
                if (body != null) { c.doOutput = true; c.outputStream.use { it.write(body.toString().toByteArray()) } }
                val code = c.responseCode
                val stream = if (code in 200..299) c.inputStream else c.errorStream
                Pair(code, stream?.bufferedReader()?.use { it.readText() } ?: "")
            } catch (e: Exception) {
                Pair(-1, e.message ?: "network error")
            } finally {
                c.disconnect()
            }
        }

    private suspend fun authed(method: String, path: String, body: JSONObject? = null, prefer: String? = null): Pair<Int, String> {
        var r = http(method, path, body, access, prefer)
        if (r.first == 401 && refreshTok.isNotEmpty() && refreshSession()) r = http(method, path, body, access, prefer)
        return r
    }

    private fun parse(t: String): JSONObject = try { JSONObject(t) } catch (e: Exception) { JSONObject() }

    private fun errText(t: String, fallback: String): String {
        val j = parse(t)
        val raw = listOf("msg", "error_description", "message", "error").map { j.optString(it) }.firstOrNull { it.isNotEmpty() } ?: fallback
        val l = raw.lowercase()
        return when {
            "invalid login" in l -> "Wrong email or password. If you are new here, tap CREATE ACCOUNT first."
            "already registered" in l || "already been registered" in l -> "This email already has an account. Tap SIGN IN instead."
            "not confirmed" in l -> "Please confirm your email first. Open the email we sent you, then sign in."
            "rate limit" in l || "too many" in l -> "Too many attempts. Please wait a minute and try again."
            "password" in l && ("least" in l || "weak" in l || "short" in l) -> "Choose a stronger password (6 or more characters)."
            "valid email" in l || "invalid email" in l || "unable to validate email" in l -> "That email address does not look right."
            else -> raw
        }
    }

    // ---------- config & entitlement ----------
    suspend fun refreshAll(force: Boolean) {
        val now = System.currentTimeMillis()
        if (!force && now - lastRefreshAll < 60_000) return
        lastRefreshAll = now
        refreshConfig()
        if (access.isNotEmpty()) { refreshEntitlement(); refreshAdmin() }
    }

    suspend fun refreshAdmin() {
        if (access.isEmpty()) { isAdmin = false; return }
        val (c, t) = authed("POST", "/rest/v1/rpc/is_admin", JSONObject())
        if (c == 200) isAdmin = t.trim() == "true"
    }

    suspend fun refreshConfig() {
        if (!BizSettings.configured) return
        val known = config?.optLong("version", -1L) ?: -1L
        val body = JSONObject()
        if (known >= 0) body.put("p_known_version", known)
        val (c, t) = http("POST", "/rest/v1/rpc/get_public_config", body)
        if (c == 200) {
            configStale = false
            val j = parse(t)
            if (j.has("version") && !j.optBoolean("unchanged", false)) {
                config = j
                prefs?.edit()?.putString("cfg", t)?.apply()
            }
        } else configStale = true
    }

    suspend fun refreshEntitlement() {
        if (access.isEmpty()) return
        val (c, t) = authed("POST", "/rest/v1/rpc/my_entitlement", JSONObject())
        if (c == 200) {
            entitlement = parse(t)
            entAt = System.currentTimeMillis()
            prefs?.edit()?.putString("ent", t)?.putLong("entAt", entAt)?.apply()
        }
    }

    private fun expiryMs(): Long = try {
        java.time.OffsetDateTime.parse(entitlement?.optString("expires_at") ?: "").toInstant().toEpochMilli()
    } catch (e: Exception) { 0L }

    /** Pro only if the server said so, it has not expired, and the server confirmed within the last 3 days. */
    val isPro: Boolean
        get() {
            if (!BizSettings.configured) return true   // business system not set up yet: nothing is locked
            val e = entitlement ?: return false
            if (!e.optBoolean("is_pro") || e.optBoolean("suspended")) return false
            val now = System.currentTimeMillis()
            if (now < entAt - 3_600_000L) return false          // phone clock was turned back: wait for the server to confirm
            if (now - entAt > 3L * 24 * 3600 * 1000) return false
            return expiryMs() > now
        }

    /** Whole days of Pro left (rounded up), or null when the user is not Pro. */
    fun proDaysLeft(): Int? {
        if (!isPro) return null
        return (((expiryMs() - System.currentTimeMillis()) + 86_399_999L) / 86_400_000L).toInt()
    }

    fun expiryLabel(): String =
        java.text.SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(java.util.Date(expiryMs()))

    // ---------- remote flags & limits ----------
    private fun flag(key: String): JSONObject? = config?.optJSONObject("flags")?.optJSONObject(key)
    fun flagEnabled(key: String, def: Boolean = true): Boolean = flag(key)?.optBoolean("enabled", def) ?: def
    fun flagProOnly(key: String): Boolean = flag(key)?.optBoolean("pro_only", false) ?: false
    fun flagInt(key: String, field: String): Int? {
        val v = flag(key)?.optJSONObject("value") ?: return null
        return if (v.has(field) && !v.isNull(field)) v.optInt(field) else null
    }
    fun flagStr(key: String, field: String, def: String): String =
        flag(key)?.optJSONObject("value")?.optString(field, def)?.ifEmpty { def } ?: def

    private fun limitKey(kind: String) = if (kind == "stream") "free_streaming_enabled" else "recording_enabled"
    private fun today(): String = java.text.SimpleDateFormat("yyyyMMdd", Locale.US).format(java.util.Date())
    private fun usedToday(kind: String): Int = prefs?.getInt("use_${kind}_${today()}", 0) ?: 0
    fun addUsage(kind: String, secs: Int) {
        if (isPro) return
        prefs?.edit()?.putInt("use_${kind}_${today()}", usedToday(kind) + secs)?.apply()
    }

    fun limitMinutes(kind: String): Int? = if (isPro) null else flagInt(limitKey(kind), "max_minutes")

    /** Seconds left for a free user (null = unlimited). Daily mode counts all of today's use; session mode counts this run. */
    fun remainingSecs(kind: String, sessionSecs: Int): Int? {
        val m = limitMinutes(kind) ?: return null
        val used = if (flagStr(limitKey(kind), "period", "session") == "session") sessionSecs else usedToday(kind)
        return m * 60 - used
    }

    /** Why a free user may not start this now, or null if allowed. */
    fun blockReason(kind: String): String? {
        if (!BizSettings.configured) return null
        if (flagEnabled("maintenance_mode_enabled", false)) return "MI MIX is under maintenance. Please try again later."
        if (entitlement?.optBoolean("suspended") == true) return "This account is suspended."
        if (isPro) return null
        val what = if (kind == "stream") "live streaming" else "recording"
        if (!flagEnabled(limitKey(kind))) return "$what is available on MI MIX PRO."
        val left = remainingSecs(kind, 0)
        if (left != null && left <= 0) return "Free $what limit reached (${limitMinutes(kind)} minutes). Upgrade to MI MIX PRO to continue."
        return null
    }

    fun limitReachedMessage(kind: String): String {
        val mins = limitMinutes(kind) ?: 10
        val daily = flagStr(limitKey(kind), "period", "session") != "session"
        val what = if (kind == "stream") "live session" else "recording"
        return if (daily) "Today's free $mins minutes of ${if (kind == "stream") "live streaming" else "recording"} are used up. They come back tomorrow, or go PRO for no time limit."
        else "Your free $mins minute $what has ended. You can start a new one right away for another $mins minutes. With MI MIX PRO there is no time limit."
    }

    /** True when this feature is switched to Pro-only and this user is not Pro. */
    fun locked(key: String): Boolean = BizSettings.configured && !isPro && flagProOnly(key)
    fun freeTransitionStyles(): Int = if (isPro || !BizSettings.configured) 20 else (flagInt("free_transition_styles", "per_group") ?: 20).coerceIn(0, 20)

    fun maxGraphics(): Int? = if (isPro || !BizSettings.configured) null else flagInt("free_graphics_limit", "max_graphics")
    /** Free plan is limited to normal HD: 720p and up to 30 fps. Pro can choose anything. */
    fun aboveHdLocked(): Boolean = locked("advanced_streaming_enabled")
    fun capResolution(res: String): String =
        if (aboveHdLocked() && res in listOf("1080p", "1440p", "4K")) "720p" else res

    fun announcement(): String? = config?.optJSONArray("announcements")?.optJSONObject(0)?.optString("title")?.takeIf { it.isNotEmpty() }

    private fun currentCode(ctx: Context): Int =
        try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionCode } catch (e: Exception) { Int.MAX_VALUE }

    /** Blocks the app: this install is older than the minimum version you set. */
    fun mustUpdate(ctx: Context): Boolean {
        val min = config?.optJSONObject("app_version")?.optInt("min_supported_code", 0) ?: 0
        return min > currentCode(ctx) || updateOverdue(ctx)
    }

    // 7-day rule: counted from the day this phone first sees the newer version.
    // Decided once per app start, so it never blocks in the middle of a live show.
    private var overdue: Boolean? = null
    private fun updateOverdue(ctx: Context): Boolean {
        overdue?.let { return it }
        if (!updateAvailable(ctx) || updateUrl().isEmpty()) return false
        val rec = config?.optJSONObject("app_version")?.optInt("recommended_code", 0) ?: 0
        val prefs = ctx.getSharedPreferences("mimix_update", Context.MODE_PRIVATE)
        val key = "seen_$rec"
        var seen = prefs.getLong(key, 0L)
        if (seen == 0L) { seen = System.currentTimeMillis(); prefs.edit().putLong(key, seen).apply() }
        return (System.currentTimeMillis() - seen > 7L * 24 * 60 * 60 * 1000).also { overdue = it }
    }

    /** Friendly notice: a newer recommended version exists (the app keeps working). */
    fun updateAvailable(ctx: Context): Boolean {
        if (fromPlay) return false   // Google Play delivers updates
        val rec = config?.optJSONObject("app_version")?.optInt("recommended_code", 0) ?: 0
        return rec > currentCode(ctx)
    }
    fun updateNotes(): String = config?.optJSONObject("app_version")?.optString("notes")?.takeIf { it != "null" } ?: ""
    fun updateUrl(): String =
        if (fromPlay) "https://play.google.com/store/apps/details?id=com.mediaisrael.mistudio"
        else config?.optJSONObject("app_version")?.optString("download_url")?.takeIf { it != "null" } ?: ""

    // ---------- pricing ----------
    fun plan(): JSONObject? {
        val a = config?.optJSONArray("plans") ?: return null
        for (i in 0 until a.length()) { val p = a.optJSONObject(i); if (p?.optString("code") == "pro") return p }
        return a.optJSONObject(0)
    }
    fun priceMinor(cur: String): Long? = plan()?.optJSONObject("prices")?.optJSONObject(cur)?.optLong("amount_minor")
    fun regularMinor(cur: String): Long? = plan()?.optJSONObject("prices")?.optJSONObject(cur)?.optLong("regular_minor")
    fun activeCurrency(): String {
        if (priceMinor(currency) != null) return currency
        return listOf("NGN", "USD").firstOrNull { priceMinor(it) != null } ?: currency
    }
    fun fmt(cur: String, minor: Long): String =
        if (cur == "NGN") {
            if (minor % 100L == 0L) "\u20A6" + String.format(Locale.US, "%,d", minor / 100) else "\u20A6" + String.format(Locale.US, "%,.2f", minor / 100.0)
        } else "\$" + String.format(Locale.US, "%.2f", minor / 100.0)
    fun priceLabel(): String {
        val cur = activeCurrency()
        val p = priceMinor(cur) ?: return "Price unavailable"
        val days = plan()?.optInt("duration_days", 30) ?: 30
        return "${plan()?.optString("name") ?: "MI MIX PRO"} \u2014 ${fmt(cur, p)} / $days DAYS"
    }

    // ---------- account ----------
    private fun saveSession(j: JSONObject) {
        access = j.optString("access_token")
        refreshTok = j.optString("refresh_token")
        email = j.optJSONObject("user")?.optString("email")?.takeIf { it.isNotEmpty() } ?: email
        prefs?.edit()?.putString("access", access)?.putString("refresh", refreshTok)?.putString("email", email)?.apply()
    }

    private suspend fun refreshSession(): Boolean {
        val (c, t) = http("POST", "/auth/v1/token?grant_type=refresh_token", JSONObject().put("refresh_token", refreshTok))
        if (c == 200) { saveSession(parse(t)); return true }
        if (c in 400..499) signOut()
        return false
    }

    fun signOut() {
        access = ""; refreshTok = ""; email = ""; entitlement = null; entAt = 0L; isAdmin = false
        prefs?.edit()?.remove("access")?.remove("refresh")?.remove("email")?.remove("ent")?.remove("entAt")?.apply()
    }

    /** Permanently deletes the signed-in account on the server, then signs out on this phone. */
    fun deleteAccount() {
        scope.launch {
            working = true
            val (c, t) = authed("POST", "/functions/v1/delete-account", JSONObject())
            working = false
            if (c in 200..299) { signOut(); message = "Your account was deleted." }
            else message = errText(t, "Could not delete the account. Please try again.")
        }
    }

    fun signIn(em: String, pw: String) = auth("/auth/v1/token?grant_type=password", em, pw, "")
    fun signUp(name: String, em: String, pw: String, pw2: String = pw) {
        if (pw != pw2) { message = "The two passwords do not match."; return }
        auth("/auth/v1/signup", em, pw, name)
    }

    private fun auth(path: String, em: String, pw: String, name: String) {
        val email = em.trim()
        if (!Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$").matches(email)) { message = "Enter a valid email address, for example name@gmail.com."; return }
        if (pw.length < 6) { message = "Your password must be 6 or more characters."; return }
        scope.launch {
            working = true; message = ""
            val body = JSONObject().put("email", email).put("password", pw)
            if (name.isNotBlank()) body.put("data", JSONObject().put("full_name", name.trim()))
            val (c, t) = http("POST", path, body)
            if (c in 200..299) {
                val j = parse(t)
                if (j.has("access_token")) { saveSession(j); message = ""; refreshEntitlement(); refreshAdmin() }
                else message = "Account created. Check your email to confirm it, then sign in."
            } else if (c == -1) message = "No internet connection. Please connect and try again."
            else message = errText(t, "Could not continue. Please try again.")
            working = false
        }
    }

    fun forgotPassword(em: String) {
        val email = em.trim()
        if (!Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$").matches(email)) { message = "Type your email in the box above first, then tap Forgot password."; return }
        scope.launch {
            working = true; message = ""
            val redirect = if (BizSettings.SITE_URL.startsWith("https://"))
                "?redirect_to=" + java.net.URLEncoder.encode(BizSettings.SITE_URL.trimEnd('/') + "/reset-password.html", "UTF-8") else ""
            val (c, t) = http("POST", "/auth/v1/recover" + redirect, JSONObject().put("email", email))
            message = when {
                c in 200..299 -> "If that email has an account, we sent a reset link. Check your inbox and spam folder."
                c == -1 -> "No internet connection. Please connect and try again."
                else -> errText(t, "Could not send the email. Please try again.")
            }
            working = false
        }
    }

    // ---------- owner tools (the database itself only accepts these from admins) ----------
    fun parseObj(t: String): JSONObject = parse(t)
    fun errBrief(t: String): String = errText(t, "Request failed")
    fun refreshNow() { scope.launch { refreshConfig() } }

    fun ownerOk(c: Int, t: String): Boolean {
        if (c !in 200..299) return false
        val tt = t.trim()
        return if (tt.startsWith("[")) try { JSONArray(tt).length() > 0 } catch (e: Exception) { false } else true
    }

    fun owner(method: String, path: String, body: JSONObject? = null, prefer: String? = "return=representation", done: (Int, String) -> Unit) {
        scope.launch { val r = authed(method, path, body, prefer); done(r.first, r.second) }
    }

    /** Updates several feature_flags rows one after another, then refreshes the config. */
    fun ownerFlags(updates: List<Pair<String, JSONObject>>, done: (Boolean, String) -> Unit) {
        scope.launch {
            for ((key, body) in updates) {
                val (c, t) = authed("PATCH", "/rest/v1/feature_flags?key=eq.$key", body, "return=representation")
                if (!ownerOk(c, t)) { done(false, if (c in 200..299) "Not allowed, or this setting does not exist yet (run the newest SQL file in Supabase)." else errText(t, "Could not save.")); return@launch }
            }
            refreshConfig()
            done(true, "")
        }
    }

    fun proUntil(sub: JSONObject?): String? {
        if (sub == null || sub.optString("status") != "active") return null
        return try {
            val ms = java.time.OffsetDateTime.parse(sub.optString("expires_at")).toInstant().toEpochMilli()
            if (ms > System.currentTimeMillis()) java.text.SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(java.util.Date(ms)) else null
        } catch (e: Exception) { null }
    }

    // ---------- payment ----------
    fun subscribe(ctx: Context) {
        val cur = activeCurrency()
        val amt = priceMinor(cur)
        if (amt == null) { message = "Subscriptions are not available right now."; return }
        val code = plan()?.optString("code") ?: "pro"
        scope.launch {
            working = true; message = ""
            val body = JSONObject().put("plan_code", code).put("currency", cur).put("accepted_amount_minor", amt)
            val (c, t) = authed("POST", "/functions/v1/create-checkout", body)
            val j = parse(t)
            when {
                c == 200 && j.has("authorization_url") -> {
                    pendingRef = j.optString("reference")
                    prefs?.edit()?.putString("pendingRef", pendingRef)?.apply()
                    message = "Complete the payment in your browser, then return to MI MIX."
                    ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(j.optString("authorization_url"))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
                c == 409 -> {
                    refreshConfig()
                    message = "The price is now ${fmt(cur, j.optLong("current_amount_minor"))}. Check it, then tap SUBSCRIBE again to accept."
                }
                c == -1 -> message = "No internet connection."
                else -> message = errText(t, "Payment could not start.")
            }
            working = false
        }
    }

    suspend fun verifyPendingNow() {
        val ref = pendingRef
        if (ref.isEmpty() || access.isEmpty()) return
        val (c, t) = authed("POST", "/functions/v1/verify-payment", JSONObject().put("reference", ref))
        if (c != 200) return
        val j = parse(t)
        if (j.optBoolean("ok")) {
            pendingRef = ""
            prefs?.edit()?.remove("pendingRef")?.apply()
            refreshEntitlement()
            message = "Payment confirmed. MI MIX PRO is active!"
        } else when (j.optString("reason")) {
            "failed", "abandoned", "amount_or_currency_mismatch", "unknown_reference" -> {
                pendingRef = ""
                prefs?.edit()?.remove("pendingRef")?.apply()
                message = "That payment was not completed. You have not been charged for Pro."
            }
        }
    }

    fun checkPayment() { scope.launch { working = true; verifyPendingNow(); working = false } }
}

private fun mmss(s: Int): String { val v = s.coerceAtLeast(0); return "%d:%02d".format(v / 60, v % 60) }

/** Notices in the studio: announcements and "new version" only. Nothing shows when there is nothing to say. */
@Composable
fun BizBar(streamLeft: Int?, recLeft: Int?) {
    if (!BizSettings.configured) return
    val ctx = LocalContext.current
    val note = Biz.announcement()
    val update = Biz.updateAvailable(ctx)
    val sMax = (Biz.limitMinutes("stream") ?: 0) * 60
    val showStream = streamLeft != null && sMax > 0
    val showRec = recLeft != null && (Biz.limitMinutes("record") ?: 0) > 0 && recLeft < (Biz.limitMinutes("record") ?: 0) * 60
    val daysLeft = Biz.proDaysLeft()
    val showRenew = daysLeft != null && daysLeft <= 5
    if (note == null && !update && !showStream && !showRec && !showRenew) return
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        note?.let { Text(it, color = BBlue, fontSize = 11.sp, maxLines = 2) }
        if (showRenew) Text("MI MIX PRO ends in $daysLeft day" + (if (daysLeft == 1) "" else "s") + " (" + Biz.expiryLabel() + ")." +
            (if (Biz.fromPlay) "" else " Renew in your account screen to keep it."), color = BAmber, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        if (showStream) {
            val s = streamLeft!!
            if (s >= sMax) Text("FREE PLAN: each live session can last ${sMax / 60} minutes. Go PRO for no time limit.", color = BMuted, fontSize = 11.sp)
            else {
                val hot = s <= 60
                Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(if (hot) Color(0xFFB91C1C) else Color(0x33FBBF24)).padding(horizontal = 10.dp, vertical = 6.dp)) {
                    Text((if (hot) "LIVE ENDS IN " else "FREE LIVE SESSION  ") + String.format(Locale.US, "%d:%02d", maxOf(s, 0) / 60, maxOf(s, 0) % 60) + (if (hot) "  \u2022  go PRO to keep streaming" else "  left  \u2022  PRO = no time limit"),
                        color = if (hot) Color.White else BAmber, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        if (showRec) {
            val r = recLeft!!
            Text("FREE RECORDING  " + String.format(Locale.US, "%d:%02d", maxOf(r, 0) / 60, maxOf(r, 0) % 60) + " left", color = BAmber, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
        if (update) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("New MI MIX version available" + (Biz.updateNotes().takeIf { it.isNotEmpty() }?.let { ": $it" } ?: ""),
                    color = BAmber, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Chip("UPDATE", true) {
                    val u = Biz.updateUrl()
                    if (u.isNotEmpty()) try { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Exception) { }
                }
            }
        }
    }
}

@Composable
fun UpgradeSheet(msg: String, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    var em by remember { mutableStateOf("") }
    var pw by remember { mutableStateOf("") }
    Sheet(onDismiss, "MI MIX PRO") {
        if (msg.isNotEmpty()) Text(msg, color = BAmber, fontSize = 13.sp)
        val benefits = Biz.plan()?.optJSONArray("benefits")
        if (benefits != null && benefits.length() > 0) {
            for (i in 0 until benefits.length()) Text("\u2713  " + benefits.optString(i), color = Color.White, fontSize = 13.sp)
        } else {
            val m = Biz.limitMinutes("stream") ?: 10
            Text("WHAT YOU GET WITH PRO", color = BMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            listOf(
                "Live streaming with no $m minute limit",
                "Record for as long as you want",
                "Stream in 1080p and higher",
                "All titles, lower thirds and tickers",
                "All transition styles"
            ).forEach { Text("\u2713  $it", color = Color.White, fontSize = 13.sp) }
        }
        if (!Biz.fromPlay) Text(Biz.priceLabel(), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        val cur = Biz.activeCurrency()
        val reg = Biz.regularMinor(cur); val now = Biz.priceMinor(cur)
        if (!Biz.fromPlay && reg != null && now != null && now < reg) Text("Offer price. Regular price ${Biz.fmt(cur, reg)}.", color = BGreen, fontSize = 12.sp)
        // The currency buttons only appear when both prices exist. With only one price set, only that one is used.
        if (!Biz.fromPlay && Biz.priceMinor("NGN") != null && Biz.priceMinor("USD") != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("NAIRA \u20A6", cur == "NGN") { Biz.currency = "NGN" }
            Chip("US DOLLAR \$", cur == "USD") { Biz.currency = "USD" }
        }
        if (Biz.isPro) Text("Pro active until ${Biz.expiryLabel()}", color = BGreen, fontSize = 12.sp)
        if (Biz.email.isEmpty()) {
            OutlinedTextField(em, { em = it }, label = { Text("Email") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(pw, { pw = it }, label = { Text("Password (6+ characters)") }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
            BBtn("SIGN IN", BBlue, Modifier.fillMaxWidth()) { Biz.signIn(em, pw) }
            BBtn("CREATE ACCOUNT", BSurf2, Modifier.fillMaxWidth()) { Biz.signUp("", em, pw) }
        } else {
            Text("Signed in as ${Biz.email}", color = BMuted, fontSize = 12.sp)
            if (!Biz.fromPlay) BBtn(if (Biz.working) "PLEASE WAIT..." else if (Biz.isPro) "EXTEND PRO" else "SUBSCRIBE  \u2022  " + (Biz.priceMinor(cur)?.let { Biz.fmt(cur, it) } ?: ""),
                BRed, Modifier.fillMaxWidth()) { if (!Biz.working) Biz.subscribe(ctx) }
            if (!Biz.fromPlay && Biz.pendingRef.isNotEmpty()) BBtn("I HAVE PAID - CHECK PAYMENT", BSurf2, Modifier.fillMaxWidth()) { Biz.checkPayment() }
            BBtn("SIGN OUT", BSurf2, Modifier.fillMaxWidth()) { Biz.signOut() }
            var confirmDelete by remember { mutableStateOf(false) }
            if (confirmDelete) {
                Text("This permanently deletes your MI MIX account and its Pro status. It cannot be undone.", color = BAmber, fontSize = 12.sp)
                BBtn(if (Biz.working) "PLEASE WAIT..." else "YES, DELETE MY ACCOUNT", BRed, Modifier.fillMaxWidth()) { if (!Biz.working) Biz.deleteAccount() }
                BBtn("CANCEL", BSurf2, Modifier.fillMaxWidth()) { confirmDelete = false }
            } else {
                BBtn("DELETE MY ACCOUNT", BSurf2, Modifier.fillMaxWidth()) { confirmDelete = true }
            }
        }
        if (Biz.message.isNotEmpty()) Text(Biz.message, color = Color.White, fontSize = 12.sp)
    }
}

/** Blocks the studio during maintenance or when this version is below the minimum supported one. */
@Composable
fun MaintenanceGate() {
    if (!BizSettings.configured) return
    if (Biz.isAdmin) return
    val ctx = LocalContext.current
    val maint = Biz.flagEnabled("maintenance_mode_enabled", false)
    val old = Biz.mustUpdate(ctx)
    if (!maint && !old) return
    Dialog(onDismissRequest = {}, properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false, usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(BBg), contentAlignment = Alignment.Center) {
            Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(if (old) "Update required" else "Maintenance", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text(
                    if (old) "Please install the latest version of MI MIX to continue." + (Biz.updateUrl().takeIf { it.isNotEmpty() }?.let { "\n$it" } ?: "")
                    else (Biz.announcement() ?: "MI MIX is being updated. Please try again shortly."),
                    color = BMuted, fontSize = 14.sp)
                if (old && Biz.updateUrl().isNotEmpty()) BBtn("DOWNLOAD UPDATE", BBlue, Modifier.fillMaxWidth()) {
                    try { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(Biz.updateUrl())).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Exception) { }
                }
            }
        }
    }
}

/** Full-screen account screen shown on first launch. Remembers the login afterwards. */
@Composable
fun LoginGate() {
    if (!BizSettings.configured) return
    if (Biz.email.isNotEmpty()) return
    if (!Biz.flagEnabled("require_login_enabled", true)) return
    var signup by remember { mutableStateOf(true) }
    var name by remember { mutableStateOf("") }
    var em by remember { mutableStateOf("") }
    var pw by remember { mutableStateOf("") }
    var pw2 by remember { mutableStateOf("") }
    var show by remember { mutableStateOf(false) }
    val vt: VisualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation()
    val eye: @Composable () -> Unit = {
        Text(if (show) "HIDE" else "SHOW", color = BBlue, fontSize = 12.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.clickable { show = !show }.padding(12.dp))
    }
    Dialog(onDismissRequest = {}, properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false, usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(BBg), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, top = 72.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(if (signup) "Create account" else "Sign in", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                if (signup) OutlinedTextField(name, { name = it }, label = { Text("Full name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(em, { em = it }, label = { Text("Email") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(pw, { pw = it }, label = { Text("Password (6+ characters)") }, singleLine = true,
                    visualTransformation = vt, trailingIcon = eye,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), modifier = Modifier.fillMaxWidth())
                if (signup) {
                    OutlinedTextField(pw2, { pw2 = it }, label = { Text("Confirm password") }, singleLine = true,
                        visualTransformation = vt, trailingIcon = eye,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), modifier = Modifier.fillMaxWidth())
                    if (pw2.isNotEmpty()) {
                        if (pw == pw2) Text("\u2713 Passwords match", color = BGreen, fontSize = 12.sp)
                        else Text("Passwords do not match yet", color = BRed, fontSize = 12.sp)
                    }
                }
                BBtn(if (Biz.working) "PLEASE WAIT..." else if (signup) "CREATE ACCOUNT" else "SIGN IN", BBlue, Modifier.fillMaxWidth()) {
                    if (!Biz.working) {
                        if (signup) {
                            if (name.isBlank()) Biz.message = "Please enter your full name." else Biz.signUp(name, em, pw, pw2)
                        } else Biz.signIn(em, pw)
                    }
                }
                if (!signup) Text("Forgot password?", color = BMuted, fontSize = 13.sp,
                    modifier = Modifier.fillMaxWidth().clickable { if (!Biz.working) Biz.forgotPassword(em) }.padding(vertical = 6.dp))
                Text(if (signup) "Already have an account?  SIGN IN" else "New here?  CREATE ACCOUNT", color = BBlue, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.fillMaxWidth().clickable { signup = !signup; Biz.message = "" }.padding(vertical = 10.dp))
                if (Biz.message.isNotEmpty()) Text(Biz.message, color = if (Biz.message.startsWith("If that email")) BGreen else BAmber, fontSize = 13.sp)
            }
        }
    }
}

// ======================= OWNER PANEL =======================

private fun minorText(m: Long?): String =
    if (m == null || m <= 0L) "" else if (m % 100L == 0L) (m / 100L).toString() else String.format(Locale.US, "%.2f", m / 100.0)

private fun toMinor(t: String): Long? = t.trim().toDoubleOrNull()?.let { Math.round(it * 100.0) }?.takeIf { it > 0L }

@Composable
private fun OwnerField(label: String, value: String, number: Boolean = false, onChange: (String) -> Unit) {
    OutlinedTextField(value, onChange, label = { Text(label) }, singleLine = !label.startsWith("Notes") && !label.startsWith("Message"),
        keyboardOptions = KeyboardOptions(keyboardType = if (number) KeyboardType.Decimal else KeyboardType.Text), modifier = Modifier.fillMaxWidth())
}

@Composable
private fun OwnerStat(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = BMuted, fontSize = 13.sp)
        Text(value, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun OwnerSheet(onDismiss: () -> Unit) {
    var tab by remember { mutableStateOf("OVERVIEW") }
    Sheet(onDismiss, "OWNER") {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("OVERVIEW", "PRICES", "LIMITS", "VERSION", "NEWS", "USERS").forEach { t -> Chip(t, tab == t) { tab = t } }
        }
        when (tab) {
            "OVERVIEW" -> OwnerOverview()
            "PRICES" -> OwnerPrices()
            "LIMITS" -> OwnerLimits()
            "VERSION" -> OwnerVersion()
            "NEWS" -> OwnerNews()
            else -> OwnerUsers()
        }
    }
}

@Composable
private fun OwnerOverview() {
    var stats by remember { mutableStateOf<JSONObject?>(null) }
    var err by remember { mutableStateOf("") }
    fun load() {
        Biz.owner("POST", "/rest/v1/rpc/admin_dashboard_stats", JSONObject(), null) { c, t ->
            if (c == 200) { stats = Biz.parseObj(t); err = "" } else err = "Could not load. Is this account the owner? (" + Biz.errBrief(t) + ")"
        }
    }
    LaunchedEffect(Unit) { load() }
    val s = stats
    if (s != null) {
        OwnerStat("Registered users", s.optInt("total_users").toString())
        OwnerStat("Free users", s.optInt("free_users").toString())
        OwnerStat("Active Pro", s.optInt("active_pro").toString())
        OwnerStat("Expired / revoked", s.optInt("expired").toString())
        val rev = s.optJSONObject("revenue_minor_by_currency")
        OwnerStat("Revenue (Naira)", Biz.fmt("NGN", rev?.optLong("NGN") ?: 0L))
        OwnerStat("Revenue (US dollars)", Biz.fmt("USD", rev?.optLong("USD") ?: 0L))
        val ps = s.optJSONObject("payments_by_status")
        OwnerStat("Payments", "ok ${ps?.optInt("success") ?: 0} \u2022 pending ${ps?.optInt("pending") ?: 0} \u2022 failed ${ps?.optInt("failed") ?: 0}")
    }
    if (err.isNotEmpty()) Text(err, color = BAmber, fontSize = 12.sp)
    BBtn("REFRESH", BSurf2, Modifier.fillMaxWidth()) { load() }
}

@Composable
private fun OwnerPrices() {
    val plan = Biz.plan()
    var ngn by remember { mutableStateOf(minorText(plan?.optJSONObject("prices")?.optJSONObject("NGN")?.optLong("regular_minor"))) }
    var usd by remember { mutableStateOf(minorText(plan?.optJSONObject("prices")?.optJSONObject("USD")?.optLong("regular_minor"))) }
    var days by remember { mutableStateOf((plan?.optInt("duration_days", 30) ?: 30).toString()) }
    var msg by remember { mutableStateOf("") }
    OwnerField("Nigeria price in Naira (example 2999)", ngn, true) { ngn = it }
    OwnerField("International price in US dollars (example 2)", usd, true) { usd = it }
    OwnerField("Days of Pro per payment", days, true) { days = it.filter { ch -> ch.isDigit() } }
    BBtn("SAVE AND PUBLISH", BRed, Modifier.fillMaxWidth()) {
        val n = toMinor(ngn); val u = toMinor(usd); val d = days.toIntOrNull()
        if (d == null || d <= 0 || (n == null && u == null)) msg = "Enter a number of days and at least one price."
        else {
            val body = JSONObject().put("duration_days", d).put("price_ngn_kobo", n ?: JSONObject.NULL).put("price_usd_cents", u ?: JSONObject.NULL)
            Biz.owner("PATCH", "/rest/v1/subscription_plans?code=eq.pro", body) { c, t ->
                if (Biz.ownerOk(c, t)) { Biz.refreshNow(); msg = "Published. Phones pick up the new price automatically." }
                else msg = "Not saved. " + (if (c in 200..299) "Only the owner can change prices." else Biz.errBrief(t))
            }
        }
    }
    if (msg.isNotEmpty()) Text(msg, color = BAmber, fontSize = 12.sp)
}

@Composable
private fun OwnerLimits() {
    var streamMin by remember { mutableStateOf(Biz.flagInt("free_streaming_enabled", "max_minutes")?.toString() ?: "") }
    var recMin by remember { mutableStateOf(Biz.flagInt("recording_enabled", "max_minutes")?.toString() ?: "") }
    var graphics by remember { mutableStateOf(Biz.flagInt("free_graphics_limit", "max_graphics")?.toString() ?: "") }
    var period by remember { mutableStateOf(Biz.flagStr("free_streaming_enabled", "period", "session")) }
    var maint by remember { mutableStateOf(Biz.flagEnabled("maintenance_mode_enabled", false)) }
    var needLogin by remember { mutableStateOf(Biz.flagEnabled("require_login_enabled", true)) }
    var perGroup by remember { mutableStateOf(Biz.flagInt("free_transition_styles", "per_group")?.toString() ?: "") }
    var colorPro by remember { mutableStateOf(Biz.flagProOnly("advanced_color_enabled")) }
    var recPro by remember { mutableStateOf(Biz.flagProOnly("recording_advanced_enabled")) }
    var audioPro by remember { mutableStateOf(Biz.flagProOnly("audio_studio_enabled")) }
    var usbPro by remember { mutableStateOf(Biz.flagProOnly("usb_audio_enabled")) }
    var msg by remember { mutableStateOf("") }
    OwnerField("Free live streaming minutes", streamMin, true) { streamMin = it.filter { ch -> ch.isDigit() } }
    OwnerField("Free recording minutes", recMin, true) { recMin = it.filter { ch -> ch.isDigit() } }
    OwnerField("Free titles / graphics allowed", graphics, true) { graphics = it.filter { ch -> ch.isDigit() } }
    OwnerField("Free transition styles per group (of 20)", perGroup, true) { perGroup = it.filter { ch -> ch.isDigit() } }
    Text("Which tools need Pro:", color = BMuted, fontSize = 12.sp)
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Chip(if (colorPro) "COLOUR TOOLS: PRO" else "COLOUR TOOLS: FREE", colorPro) { colorPro = !colorPro }
        Chip(if (recPro) "REC SETTINGS: PRO" else "REC SETTINGS: FREE", recPro) { recPro = !recPro }
    }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Chip(if (audioPro) "AUDIO STUDIO: PRO" else "AUDIO STUDIO: FREE", audioPro) { audioPro = !audioPro }
        Chip(if (usbPro) "USB AUDIO: PRO" else "USB AUDIO: FREE", usbPro) { usbPro = !usbPro }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Chip("RESETS DAILY", period == "daily") { period = "daily" }
        Chip("PER SESSION", period == "session") { period = "session" }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Chip(if (maint) "MAINTENANCE ON" else "MAINTENANCE OFF", maint) { maint = !maint }
        Chip(if (needLogin) "LOGIN REQUIRED" else "LOGIN OPTIONAL", needLogin) { needLogin = !needLogin }
    }
    BBtn("SAVE AND PUBLISH", BRed, Modifier.fillMaxWidth()) {
        fun num(t: String): Any = t.toIntOrNull() ?: JSONObject.NULL
        val ups = listOf(
            "free_streaming_enabled" to JSONObject().put("value", JSONObject().put("max_minutes", num(streamMin)).put("period", period)),
            "recording_enabled" to JSONObject().put("value", JSONObject().put("max_minutes", num(recMin)).put("period", period)),
            "free_graphics_limit" to JSONObject().put("value", JSONObject().put("max_graphics", num(graphics))),
            "maintenance_mode_enabled" to JSONObject().put("enabled", maint),
            "require_login_enabled" to JSONObject().put("enabled", needLogin),
            "free_transition_styles" to JSONObject().put("value", JSONObject().put("per_group", num(perGroup))),
            "advanced_color_enabled" to JSONObject().put("pro_only", colorPro),
            "recording_advanced_enabled" to JSONObject().put("pro_only", recPro),
            "audio_studio_enabled" to JSONObject().put("pro_only", audioPro),
            "usb_audio_enabled" to JSONObject().put("pro_only", usbPro)
        )
        Biz.ownerFlags(ups) { ok, why -> msg = if (ok) "Published to all phones." else "Not saved. $why" }
    }
    if (msg.isNotEmpty()) Text(msg, color = BAmber, fontSize = 12.sp)
}

@Composable
private fun OwnerVersion() {
    var code by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var url by remember { mutableStateOf(Biz.updateUrl()) }
    var min by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("") }
    OwnerField("Version number (must be higher than the last one, example 5)", code, true) { code = it.filter { ch -> ch.isDigit() } }
    OwnerField("Version name (example 1.3)", name) { name = it }
    OwnerField("Notes: what is new", notes) { notes = it }
    OwnerField("Download link", url) { url = it }
    OwnerField("Minimum version allowed (optional)", min, true) { min = it.filter { ch -> ch.isDigit() } }
    BBtn("PUBLISH VERSION", BRed, Modifier.fillMaxWidth()) {
        val vc = code.toIntOrNull()
        if (vc == null || name.isBlank()) msg = "Enter the version number and name."
        else {
            val body = JSONObject().put("version_code", vc).put("version_name", name.trim()).put("notes", notes.trim())
                .put("download_url", url.trim().ifEmpty { JSONObject.NULL }).put("is_recommended", true)
                .put("min_supported_code", min.toIntOrNull() ?: JSONObject.NULL)
            Biz.owner("POST", "/rest/v1/app_versions", body) { c, t ->
                msg = if (Biz.ownerOk(c, t)) { Biz.refreshNow(); "Published. Older phones will show the update notice." } else "Not saved. " + Biz.errBrief(t)
            }
        }
    }
    if (msg.isNotEmpty()) Text(msg, color = BAmber, fontSize = 12.sp)
}

@Composable
private fun OwnerNews() {
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("") }
    OwnerField("Title (short)", title) { title = it }
    OwnerField("Message (optional)", body) { body = it }
    BBtn("PUBLISH MESSAGE", BRed, Modifier.fillMaxWidth()) {
        if (title.isBlank()) msg = "Enter a title."
        else Biz.owner("POST", "/rest/v1/feature_announcements", JSONObject().put("kind", "info").put("title", title.trim()).put("body", body.trim())) { c, t ->
            msg = if (Biz.ownerOk(c, t)) { Biz.refreshNow(); title = ""; body = ""; "Published." } else "Not saved. " + Biz.errBrief(t)
        }
    }
    BBtn("REMOVE ALL MESSAGES", BSurf2, Modifier.fillMaxWidth()) {
        Biz.owner("PATCH", "/rest/v1/feature_announcements?is_active=eq.true", JSONObject().put("is_active", false)) { c, t ->
            msg = if (c in 200..299) { Biz.refreshNow(); "Messages removed." } else "Could not remove. " + Biz.errBrief(t)
        }
    }
    if (msg.isNotEmpty()) Text(msg, color = BAmber, fontSize = 12.sp)
}

@Composable
private fun OwnerUsers() {
    var query by remember { mutableStateOf("") }
    var users by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var subs by remember { mutableStateOf<Map<String, JSONObject>>(emptyMap()) }
    var msg by remember { mutableStateOf("") }
    fun search() {
        val q = URLEncoder.encode(query.trim(), "UTF-8")
        val filter = if (q.isEmpty()) "" else "&email=ilike.*$q*"
        Biz.owner("GET", "/rest/v1/profiles?select=*&order=created_at.desc&limit=20$filter", null, null) { c, t ->
            if (c == 200) {
                val arr = try { JSONArray(t) } catch (e: Exception) { JSONArray() }
                val list = (0 until arr.length()).map { arr.getJSONObject(it) }
                users = list; msg = if (list.isEmpty()) "No users found." else ""
                val ids = list.joinToString(",") { it.optString("user_id") }
                if (ids.isNotEmpty()) Biz.owner("GET", "/rest/v1/user_subscriptions?select=user_id,expires_at,status&user_id=in.($ids)", null, null) { c2, t2 ->
                    if (c2 == 200) {
                        val a2 = try { JSONArray(t2) } catch (e: Exception) { JSONArray() }
                        subs = (0 until a2.length()).associate { a2.getJSONObject(it).optString("user_id") to a2.getJSONObject(it) }
                    }
                }
            } else msg = "Could not load users. " + Biz.errBrief(t)
        }
    }
    LaunchedEffect(Unit) { search() }
    OwnerField("Search by email", query) { query = it }
    BBtn("SEARCH", BBlue, Modifier.fillMaxWidth()) { search() }
    users.forEach { u ->
        val id = u.optString("user_id")
        val until = Biz.proUntil(subs[id])
        val nm = u.optString("full_name").takeIf { it.isNotEmpty() && it != "null" }
        Column(Modifier.fillMaxWidth().background(BSurf2, androidx.compose.foundation.shape.RoundedCornerShape(10.dp)).padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text((nm ?: "No name") + "  \u2022  " + u.optString("email"), color = Color.White, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(if (until != null) "PRO until $until" else "FREE", color = if (until != null) BGreen else BMuted, fontSize = 12.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BBtn("+30 DAYS PRO", BGreen, Modifier.weight(1f)) {
                    Biz.owner("POST", "/rest/v1/rpc/admin_grant_pro", JSONObject().put("p_user", id).put("p_plan_code", "pro").put("p_days", 30), null) { c, t ->
                        msg = if (c in 200..299) "Pro added." else "Failed. " + Biz.errBrief(t); search()
                    }
                }
                BBtn("REVOKE", BRed, Modifier.weight(1f)) {
                    Biz.owner("POST", "/rest/v1/rpc/admin_revoke_pro", JSONObject().put("p_user", id), null) { c, t ->
                        msg = if (c in 200..299) "Pro removed." else "Failed. " + Biz.errBrief(t); search()
                    }
                }
            }
        }
    }
    if (msg.isNotEmpty()) Text(msg, color = BAmber, fontSize = 12.sp)
}
