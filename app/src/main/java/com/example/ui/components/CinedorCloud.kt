package com.example.ui.components

import android.content.Context
import android.os.Build
import android.telephony.TelephonyManager
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class FeedbackItem(
    val id: String,
    val category: String,
    val message: String,
    val status: String,
    val reply: String,
    val createdAt: String,
    val fixedAt: String
) {
    val isFixed: Boolean get() = status == "fixed"
}

/**
 * Small cloud features on Firebase (free Spark plan), without extra SDKs:
 * - anonymous sign-in per phone (Firebase Auth REST)
 * - device stats for the admin (country + phone model, no personal data)
 * - feedback: users send problems, the admin marks them fixed and the user is told
 */
object CinedorCloud {
    private const val TAG = "CinedorCloud"
    private const val PROJECT = "cinedor-60aac"
    internal const val API_KEY = "AIzaSyCddEpMsakf5vHeLlHuJLMPUCC50uTYOpY"
    private const val PREFS = "cinedor_cloud"
    private const val DOCS = "https://firestore.googleapis.com/v1/projects/$PROJECT/databases/(default)/documents"

    private var idToken: String? = null
    private var expiresAt = 0L

    /** Our own tests run the app on a made-up phone: it never signs in, counts as a phone or sends anything. */
    private val isTest = Build.FINGERPRINT.equals("robolectric", true) || Build.MANUFACTURER.equals("robolectric", true)

    private data class Res(val code: Int, val body: String)

    private fun http(url: String, method: String = "GET", body: String? = null, bearer: String? = null, form: Boolean = false): Res {
        if (isTest) return Res(0, "")
        val c = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = if (method == "PATCH") "POST" else method
            if (method == "PATCH") setRequestProperty("X-HTTP-Method-Override", "PATCH")
            connectTimeout = 12000
            readTimeout = 15000
            if (bearer != null) setRequestProperty("Authorization", "Bearer $bearer")
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", if (form) "application/x-www-form-urlencoded" else "application/json")
            }
        }
        try {
            if (body != null) c.outputStream.use { it.write(body.toByteArray()) }
            val code = c.responseCode
            val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            return Res(code, text)
        } finally {
            c.disconnect()
        }
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun uid(context: Context): String = prefs(context).getString("uid", "").orEmpty()

    /** Fresh sign-in token for Cinedor's own worker (Cinedor Ai). Call off the main thread. */
    fun authToken(context: Context): String? = runCatching { token(context) }.getOrNull()

    /** Signs this phone in anonymously (once) and keeps a fresh ID token. */
    private fun token(context: Context): String? {
        if (idToken != null && System.currentTimeMillis() < expiresAt) return idToken
        val p = prefs(context)
        val refresh = p.getString("refresh", "").orEmpty()
        val r = if (refresh.isNotBlank()) {
            http(
                "https://securetoken.googleapis.com/v1/token?key=$API_KEY", "POST",
                "grant_type=refresh_token&refresh_token=" + URLEncoder.encode(refresh, "UTF-8"), form = true
            )
        } else {
            http("https://identitytoolkit.googleapis.com/v1/accounts:signUp?key=$API_KEY", "POST", "{\"returnSecureToken\":true}")
        }
        if (r.code !in 200..299) {
            Log.w(TAG, "Sign-in failed ${r.code}: ${r.body.take(200)}")
            if (refresh.isNotBlank() && r.code == 400) p.edit().remove("refresh").apply()
            return null
        }
        val j = JSONObject(r.body)
        val tok = j.optString("idToken").ifBlank { j.optString("id_token") }
        val newRefresh = j.optString("refreshToken").ifBlank { j.optString("refresh_token") }
        val uid = j.optString("localId").ifBlank { j.optString("user_id") }
        val exp = (j.optString("expiresIn").ifBlank { j.optString("expires_in") }).toLongOrNull() ?: 3600L
        p.edit().putString("refresh", newRefresh).putString("uid", uid).apply()
        idToken = tok
        expiresAt = System.currentTimeMillis() + (exp - 120) * 1000L
        return tok
    }

    private fun nowIso(): String = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        .apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date())

    private fun str(v: String) = JSONObject().put("stringValue", v)

    private fun countryCode(context: Context): String {
        val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
        val net = runCatching { tm?.networkCountryIso }.getOrNull().orEmpty()
        val sim = runCatching { tm?.simCountryIso }.getOrNull().orEmpty()
        return (net.ifBlank { sim }.ifBlank { Locale.getDefault().country }).uppercase(Locale.US)
    }

    /** Called on app start: saves country + phone model (at most every 6 hours). */
    suspend fun reportDevice(context: Context) = withContext(Dispatchers.IO) {
        runCatching {
            val p = prefs(context)
            val last = p.getLong("reported_at", 0L)
            // Every 6 hours, and right away after an update (so the admin sees the new version at once).
            val sameVersion = p.getString("reported_version", "") == com.example.BuildConfig.VERSION_NAME
            // The account on this phone, so the admin sees which phones a user has.
            val account = com.example.ui.account.Account.user?.uid.orEmpty()
            if (sameVersion && account == p.getString("reported_account", "") && System.currentTimeMillis() - last < 6 * 3600_000L) return@runCatching
            val tok = token(context) ?: return@runCatching
            val uid = uid(context)
            val cc = countryCode(context)
            val fields = JSONObject()
                .put("country", str(cc))
                .put("countryName", str(Locale("", cc).getDisplayCountry(Locale.ENGLISH).ifBlank { cc }))
                .put("brand", str(Build.MANUFACTURER.replaceFirstChar { it.uppercase() }))
                .put("model", str(Build.MODEL))
                .put("android", str(Build.VERSION.RELEASE ?: ""))
                .put("appVersion", str(com.example.BuildConfig.VERSION_NAME))
                .put("account", str(account))
                .put("lastSeen", JSONObject().put("timestampValue", nowIso()))
            val mask = listOf("country", "countryName", "brand", "model", "android", "appVersion", "account", "lastSeen")
                .joinToString("&") { "updateMask.fieldPaths=$it" }
            val r = http("$DOCS/devices/$uid?$mask", "PATCH", JSONObject().put("fields", fields).toString(), tok)
            if (r.code in 200..299) p.edit().putLong("reported_at", System.currentTimeMillis())
                .putString("reported_version", com.example.BuildConfig.VERSION_NAME).putString("reported_account", account).apply()
            else Log.w(TAG, "Device report failed ${r.code}: ${r.body.take(200)}")
            // Personal topic so the admin can tell this phone when its feedback is fixed.
            runCatching { com.google.firebase.messaging.FirebaseMessaging.getInstance().subscribeToTopic("u_$uid") }
            Unit
        }
    }

    suspend fun sendFeedback(context: Context, category: String, message: String, contact: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val tok = token(context) ?: return@runCatching false
            val fields = JSONObject()
                .put("uid", str(uid(context)))
                .put("category", str(category))
                .put("message", str(message.take(2000)))
                .put("contact", str(contact.take(200)))
                .put("status", str("open"))
                .put("reply", str(""))
                .put("device", str("${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE}"))
                .put("country", str(countryCode(context)))
                .put("appVersion", str(com.example.BuildConfig.VERSION_NAME))
                .put("createdAt", JSONObject().put("timestampValue", nowIso()))
            val r = http("$DOCS/feedback", "POST", JSONObject().put("fields", fields).toString(), tok)
            if (r.code !in 200..299) Log.w(TAG, "Feedback failed ${r.code}: ${r.body.take(200)}")
            r.code in 200..299
        }.getOrDefault(false)
    }

    private fun field(o: JSONObject?, name: String): String {
        val f = o?.optJSONObject(name) ?: return ""
        return f.optString("stringValue").ifBlank { f.optString("timestampValue") }
    }

    /** This phone's own feedback, newest first. */
    suspend fun myFeedback(context: Context): List<FeedbackItem> = withContext(Dispatchers.IO) {
        runCatching {
            val tok = token(context) ?: return@runCatching emptyList()
            val query = JSONObject().put(
                "structuredQuery", JSONObject()
                    .put("from", JSONArray().put(JSONObject().put("collectionId", "feedback")))
                    .put(
                        "where", JSONObject().put(
                            "fieldFilter", JSONObject()
                                .put("field", JSONObject().put("fieldPath", "uid"))
                                .put("op", "EQUAL")
                                .put("value", str(uid(context)))
                        )
                    )
                    .put("limit", 50)
            )
            val r = http("$DOCS:runQuery", "POST", query.toString(), tok)
            if (r.code !in 200..299) return@runCatching emptyList()
            val arr = JSONArray(r.body)
            (0 until arr.length()).mapNotNull { i ->
                val doc = arr.optJSONObject(i)?.optJSONObject("document") ?: return@mapNotNull null
                val f = doc.optJSONObject("fields")
                FeedbackItem(
                    id = doc.optString("name").substringAfterLast('/'),
                    category = field(f, "category"),
                    message = field(f, "message"),
                    status = field(f, "status"),
                    reply = field(f, "reply"),
                    createdAt = field(f, "createdAt"),
                    fixedAt = field(f, "fixedAt")
                )
            }.sortedByDescending { it.createdAt }
        }.getOrDefault(emptyList())
    }

    /** Notifications the admin sent (stored in Firestore), newest first, for the in-app inbox. */
    suspend fun announcements(context: Context, maxAgeMs: Long = 3 * 3600_000L): List<InboxItem> = withContext(Dispatchers.IO) {
        // Firebase's free plan allows 50,000 reads a day: every list fetch costs one read per
        // notification, so the list is kept on the phone and fetched again only when it is old.
        val p = prefs(context)
        val cachedAt = p.getLong("inbox_cache_at", 0L)
        if (System.currentTimeMillis() - cachedAt < maxAgeMs) {
            readInboxCache(p.getString("inbox_cache", null))?.let { return@withContext it }
        }
        val fresh = fetchAnnouncements(context)
        if (fresh != null) {
            val arr = JSONArray()
            fresh.forEach { arr.put(JSONObject().put("t", it.title).put("b", it.body).put("i", it.image).put("l", it.link).put("a", it.at)) }
            p.edit().putString("inbox_cache", arr.toString()).putLong("inbox_cache_at", System.currentTimeMillis()).apply()
            fresh
        } else readInboxCache(p.getString("inbox_cache", null)).orEmpty()
    }

    private fun readInboxCache(s: String?): List<InboxItem>? = s?.let {
        runCatching {
            val arr = JSONArray(it)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                InboxItem(o.optString("t"), o.optString("b"), o.optString("i"), o.optString("l"), o.optLong("a"))
            }
        }.getOrNull()
    }

    /** null = couldn't fetch (offline, or the daily Firebase limit was reached). */
    private fun fetchAnnouncements(context: Context): List<InboxItem>? =
        runCatching {
            val iso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
            // Our worker first: it reads the list from Firebase once for everybody.
            val w = com.example.data.remote.ConsoleSource.worker("/notices")
            val list = w.body?.let { runCatching { JSONArray(it) }.getOrNull() }
            if (list != null) return@runCatching (0 until list.length()).mapNotNull { i ->
                val o = list.optJSONObject(i) ?: return@mapNotNull null
                val at = runCatching { iso.parse(o.optString("at").take(19))?.time }.getOrNull() ?: 0L
                InboxItem(o.optString("title"), o.optString("body"), o.optString("image"), o.optString("link"), at)
            }
            if (w.exists) return@runCatching null
            // Public list (rules allow reading notifications without login); token only as a fallback.
            val tok: String? = null
            val query = JSONObject().put(
                "structuredQuery", JSONObject()
                    .put("from", JSONArray().put(JSONObject().put("collectionId", "notifications")))
                    .put("orderBy", JSONArray().put(JSONObject().put("field", JSONObject().put("fieldPath", "at")).put("direction", "DESCENDING")))
                    .put("limit", 20)
            )
            var r = http("$DOCS:runQuery?key=$API_KEY", "POST", query.toString(), tok)
            if (r.code in 400..499 && r.code != 429) {
                val t = token(context) ?: return@runCatching null
                r = http("$DOCS:runQuery", "POST", query.toString(), t)
            }
            if (r.code !in 200..299) return@runCatching null
            val arr = JSONArray(r.body)
            (0 until arr.length()).mapNotNull { i ->
                val f = arr.optJSONObject(i)?.optJSONObject("document")?.optJSONObject("fields") ?: return@mapNotNull null
                val at = runCatching { iso.parse(field(f, "at").take(19))?.time }.getOrNull() ?: 0L
                InboxItem(field(f, "title"), field(f, "body"), field(f, "image"), field(f, "link"), at)
            }
        }.getOrNull()

    /** On app start: counts admin notifications the user hasn't seen yet (for the 🔔 badge). */
    suspend fun refreshInboxBadge(context: Context) {
        val list = announcements(context)
        if (list.isEmpty()) return
        val p = prefs(context)
        val seenAt = p.getLong("inbox_seen_at", 0L)
        val fresh = list.count { it.at > seenAt }
        NotificationInbox.setRemoteUnread(context, fresh)
    }

    // ------------------------------------------------------------ Premium (codes from the admin)

    // With an account the plan lives there, see [com.example.ui.account.Plans]. What follows is for phones
    // that used a code without one: it goes on counting here until it is brought to an account.

    /** Premium end time in ms (0 = free). Cached so the app knows offline too. */
    fun cachedPremiumUntil(context: Context): Long = prefs(context).getLong("premium_until", 0L)

    fun phonePlan(context: Context): Plan = Plan.of(prefs(context).getString("premium_plan", null))

    /** The code this phone used without an account, as long as it counts. */
    fun phoneCode(context: Context): String? =
        prefs(context).getString("premium_code", null)?.takeIf { it.isNotBlank() && cachedPremiumUntil(context) > System.currentTimeMillis() }

    /** The code is in an account now: it stops counting for whoever else uses this phone. */
    fun phoneCodeMoved(context: Context) =
        prefs(context).edit().putBoolean("premium_moved", true).putLong("premium_until", 0L).remove("premium_code").apply()

    suspend fun refreshPremium(context: Context, force: Boolean = false): Long = withContext(Dispatchers.IO) {
        // Checked at most every 12 hours (every 2 hours while Premium is active), to save Firebase reads.
        val p0 = prefs(context)
        if (p0.getBoolean("premium_moved", false)) return@withContext 0L
        val active = cachedPremiumUntil(context) > System.currentTimeMillis()
        val gap = if (active) 2 * 3600_000L else 12 * 3600_000L
        if (!force && System.currentTimeMillis() - p0.getLong("premium_checked_at", 0L) < gap) {
            return@withContext cachedPremiumUntil(context)
        }
        p0.edit().putLong("premium_checked_at", System.currentTimeMillis()).apply()
        runCatching {
            val tok = token(context) ?: return@runCatching cachedPremiumUntil(context)
            val r = http("$DOCS/premium/${uid(context)}", bearer = tok)
            val until = if (r.code in 200..299) {
                val f = JSONObject(r.body).optJSONObject("fields")
                val start = f?.optJSONObject("start")?.optString("timestampValue").orEmpty()
                val days = f?.optJSONObject("days")?.optString("integerValue")?.toLongOrNull() ?: 0L
                // Premium belongs to the phone that used the code (older entries have no device).
                val dev = f?.optJSONObject("device")?.optString("stringValue").orEmpty()
                if (dev.isNotBlank() && dev != deviceKey(context)) return@runCatching 0L.also {
                    prefs(context).edit().putLong("premium_until", 0L).apply()
                    com.example.ui.account.Plans.show(context)
                }
                val iso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
                val startMs = runCatching { iso.parse(start.take(19))?.time }.getOrNull() ?: 0L
                if (startMs > 0) startMs + days * 86_400_000L else 0L
            } else if (r.code == 404) 0L else cachedPremiumUntil(context)
            prefs(context).edit().putLong("premium_until", until).apply()
            if (r.code in 200..299) JSONObject(r.body).optJSONObject("fields")?.let { f ->
                prefs(context).edit().putString("premium_plan", f.optJSONObject("plan")?.optString("stringValue"))
                    .putString("premium_code", f.optJSONObject("code")?.optString("stringValue")).apply()
            }
            // What the admin set for whoever uses this code (with an account it comes with the account).
            if ((until > System.currentTimeMillis() || com.example.ui.account.MyControls.mine != null) && com.example.ui.account.Account.user == null)
                http("$DOCS/userControls/${uid(context)}", bearer = tok).let { com.example.ui.account.MyControls.take(context, uid(context), it.code, it.body) }
            com.example.ui.account.Plans.show(context)
            until
        }.getOrDefault(cachedPremiumUntil(context))
    }

    /**
     * This phone's key for Premium codes: a hash of Android's per-app device id, so it stays the
     * same after reinstalling but differs on every other phone. The raw id never leaves the phone.
     */
    @android.annotation.SuppressLint("HardwareIds")
    fun deviceKey(context: Context): String {
        val raw = runCatching {
            android.provider.Settings.Secure.getString(context.contentResolver, android.provider.Settings.Secure.ANDROID_ID)
        }.getOrNull().orEmpty().ifBlank { uid(context) }
        return java.security.MessageDigest.getInstance("SHA-256")
            .digest("cinedor-premium:$raw".toByteArray())
            .joinToString("") { "%02x".format(it) }
            .take(32)
    }

    /**
     * Redeems a code made in the admin app. A code works on ONE phone only: the first phone that
     * uses it owns it. The same phone can restore it after a reinstall (same end date); any other
     * phone is refused. Returns a message for the user.
     */
    suspend fun redeem(context: Context, rawCode: String): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        runCatching {
            val code = rawCode.trim().uppercase(Locale.US).replace(Regex("[^A-Z0-9-]"), "")
            if (code.length < 6) return@runCatching false to "Enter the full code"
            val tok = token(context) ?: return@runCatching false to "Check the internet and try again"
            val uid = uid(context)
            val device = deviceKey(context)
            val g = http("$DOCS/codes/$code", bearer = tok)
            if (g.code == 404) return@runCatching false to "This code doesn't exist"
            if (g.code !in 200..299) return@runCatching false to "Couldn't check the code (${g.code})"
            val f = JSONObject(g.body).optJSONObject("fields")
            val days = f?.optJSONObject("days")?.optString("integerValue")?.toLongOrNull() ?: 0L
            if (days <= 0) return@runCatching false to "This code isn't valid"
            val used = f?.optJSONObject("used")?.optBoolean("booleanValue") == true
            val plan = Plan.of(f?.optJSONObject("plan")?.optString("stringValue"))
            val usedDevice = f?.optJSONObject("usedDevice")?.optString("stringValue").orEmpty()
            val usedAt = f?.optJSONObject("usedAt")?.optString("timestampValue").orEmpty()
            val root = "projects/$PROJECT/databases/(default)/documents"
            val codeName = "$root/codes/$code"
            val writes = JSONArray()
            if (used) {
                if (usedDevice.isBlank() || usedDevice != device || usedAt.isBlank()) {
                    return@runCatching false to "This code is already used on another phone. Each code works on one phone only."
                }
                // Same phone (e.g. after reinstalling): give it back with the original start date.
                writes.put(
                    JSONObject()
                        .put("update", JSONObject().put("name", codeName).put("fields", JSONObject().put("usedBy", str(uid))))
                        .put("updateMask", JSONObject().put("fieldPaths", JSONArray().put("usedBy")))
                        .put("currentDocument", JSONObject().put("exists", true))
                )
                writes.put(
                    JSONObject().put("update", JSONObject().put("name", "$root/premium/$uid").put("fields",
                        JSONObject()
                            .put("code", str(code))
                            .put("days", JSONObject().put("integerValue", days.toString()))
                            .put("device", str(device)).put("plan", str(plan.wire))
                            .put("start", JSONObject().put("timestampValue", usedAt))))
                )
            } else {
                writes.put(
                    JSONObject()
                        .put("update", JSONObject().put("name", codeName).put("fields",
                            JSONObject()
                                .put("used", JSONObject().put("booleanValue", true))
                                .put("usedBy", str(uid))
                                .put("usedDevice", str(device))))
                        .put("updateMask", JSONObject().put("fieldPaths", JSONArray().put("used").put("usedBy").put("usedDevice")))
                        .put("currentDocument", JSONObject().put("exists", true))
                        .put("updateTransforms", JSONArray().put(JSONObject().put("fieldPath", "usedAt").put("setToServerValue", "REQUEST_TIME")))
                )
                writes.put(
                    JSONObject()
                        .put("update", JSONObject().put("name", "$root/premium/$uid").put("fields",
                            JSONObject()
                                .put("code", str(code))
                                .put("days", JSONObject().put("integerValue", days.toString()))
                                .put("device", str(device)).put("plan", str(plan.wire))))
                        .put("updateTransforms", JSONArray().put(JSONObject().put("fieldPath", "start").put("setToServerValue", "REQUEST_TIME")))
                )
            }
            val r = http("https://firestore.googleapis.com/v1/$root:commit", "POST", JSONObject().put("writes", writes).toString(), tok)
            if (r.code !in 200..299) {
                Log.w(TAG, "Redeem failed ${r.code}: ${r.body.take(300)}")
                return@runCatching false to
                    if (used) "Couldn't restore Premium on this phone. Try again." else "Couldn't activate the code. Try again."
            }
            prefs(context).edit().remove("premium_moved").apply()
            val until = refreshPremium(context, force = true)
            when {
                used && until <= System.currentTimeMillis() -> false to "This code has already expired."
                used -> true to "${plan.label} is back on this phone"
                else -> true to (if (plan == Plan.LIFETIME) "Lifetime is on" else "${plan.label} is on for $days days")
            }
        }.getOrDefault(false to "Something went wrong. Try again.")
    }

    // ------------------------------------------------------------ Invite a friend → free days

    /** This phone's invite code, e.g. REF-1A2B3C4D (stays the same after a reinstall). */
    fun myReferralCode(context: Context): String = "REF-" + deviceKey(context).take(8).uppercase(Locale.US)

    /** End of the free days earned by inviting friends / using a friend's code (0 = none). */
    fun trialUntil(context: Context): Long = prefs(context).getLong("trial_until", 0L)

    private fun addTrialDays(context: Context, days: Long) {
        val p = prefs(context)
        val base = maxOf(System.currentTimeMillis(), p.getLong("trial_until", 0L))
        val until = base + days * 86_400_000L
        p.edit().putLong("trial_until", until).apply()
        PremiumAccess.trialUntil = until
    }

    /**
     * Credits the free days for friends who used this phone's invite code. Checked when the Premium
     * page opens and at most every 3 hours otherwise (cheap: one document read).
     */
    suspend fun syncReferral(context: Context, days: Int, force: Boolean = false): Unit = withContext(Dispatchers.IO) {
        val p = prefs(context)
        if (!force && System.currentTimeMillis() - p.getLong("ref_checked_at", 0L) < 3 * 3600_000L) return@withContext
        p.edit().putLong("ref_checked_at", System.currentTimeMillis()).apply()
        runCatching {
            val tok = token(context) ?: return@runCatching
            val code = myReferralCode(context)
            val root = "projects/$PROJECT/databases/(default)/documents"
            var g = http("$DOCS/referrals/$code", bearer = tok)
            if (g.code == 404) {
                // First time: create this phone's invite document.
                val w = JSONArray().put(
                    JSONObject().put("update", JSONObject().put("name", "$root/referrals/$code").put("fields",
                        JSONObject().put("owner", str(uid(context))).put("ownerDevice", str(deviceKey(context)))
                            .put("count", JSONObject().put("integerValue", "0"))))
                        .put("currentDocument", JSONObject().put("exists", false))
                )
                http("https://firestore.googleapis.com/v1/$root:commit", "POST", JSONObject().put("writes", w).toString(), tok)
                return@runCatching
            }
            if (g.code !in 200..299) return@runCatching
            val count = JSONObject(g.body).optJSONObject("fields")?.optJSONObject("count")
                ?.optString("integerValue")?.toLongOrNull() ?: 0L
            val credited = p.getLong("ref_credited", 0L)
            if (count > credited) {
                addTrialDays(context, (count - credited) * days)
                p.edit().putLong("ref_credited", count).apply()
                NotificationInbox.add(
                    context, "🎉 Your friend joined!",
                    "${count - credited} friend(s) used your code — ${(count - credited) * days} days of Full HD / 4K unlocked.", null, null
                )
            }
        }
    }

    /** A friend's invite code: both phones get free days. Works once per phone. */
    suspend fun useReferral(context: Context, rawCode: String, days: Int): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        runCatching {
            val code = rawCode.trim().uppercase(Locale.US).replace(Regex("[^A-Z0-9-]"), "")
            if (!Regex("^REF-[A-F0-9]{8}$").matches(code)) return@runCatching false to "This isn't a friend's invite code"
            if (code == myReferralCode(context)) return@runCatching false to "You can't use your own code"
            val p = prefs(context)
            if (p.getBoolean("ref_used", false)) return@runCatching false to "You already used an invite code on this phone"
            val tok = token(context) ?: return@runCatching false to "Check the internet and try again"
            val device = deviceKey(context)
            val g = http("$DOCS/referrals/$code", bearer = tok)
            if (g.code == 404) return@runCatching false to "This code doesn't exist"
            if (g.code !in 200..299) return@runCatching false to "Couldn't check the code (${g.code})"
            val root = "projects/$PROJECT/databases/(default)/documents"
            val writes = JSONArray()
            writes.put(
                JSONObject().put("update", JSONObject().put("name", "$root/refUses/$device").put("fields",
                    JSONObject().put("code", str(code)).put("uid", str(uid(context)))))
                    .put("currentDocument", JSONObject().put("exists", false))
                    .put("updateTransforms", JSONArray().put(JSONObject().put("fieldPath", "at").put("setToServerValue", "REQUEST_TIME")))
            )
            writes.put(
                JSONObject().put("update", JSONObject().put("name", "$root/referrals/$code").put("fields",
                    JSONObject().put("lastDevice", str(device))))
                    .put("updateMask", JSONObject().put("fieldPaths", JSONArray().put("lastDevice")))
                    .put("currentDocument", JSONObject().put("exists", true))
                    .put("updateTransforms", JSONArray().put(
                        JSONObject().put("fieldPath", "count").put("increment", JSONObject().put("integerValue", "1"))))
            )
            val r = http("https://firestore.googleapis.com/v1/$root:commit", "POST", JSONObject().put("writes", writes).toString(), tok)
            if (r.code == 409 || (r.code == 400 && r.body.contains("ALREADY_EXISTS"))) {
                p.edit().putBoolean("ref_used", true).apply()
                return@runCatching false to "You already used an invite code on this phone"
            }
            if (r.code !in 200..299) {
                Log.w(TAG, "Referral failed ${r.code}: ${r.body.take(300)}")
                return@runCatching false to "Couldn't use the code. Try again."
            }
            p.edit().putBoolean("ref_used", true).apply()
            addTrialDays(context, days.toLong())
            true to "Unlocked Full HD / 4K for $days days 🎉"
        }.getOrDefault(false to "Something went wrong. Try again.")
    }

    /** On app start: tells the user (notification) about feedback the admin marked as fixed. */
    suspend fun checkFixed(context: Context) {
        // Fixed feedback also arrives as a push; this backup check runs at most every 12 hours.
        val p0 = prefs(context)
        if (System.currentTimeMillis() - p0.getLong("fixed_checked_at", 0L) < 12 * 3600_000L) return
        p0.edit().putLong("fixed_checked_at", System.currentTimeMillis()).apply()
        val items = myFeedback(context).filter { it.isFixed }
        if (items.isEmpty()) return
        val p = prefs(context)
        val seen = p.getStringSet("seen_fixed", emptySet()).orEmpty()
        val fresh = items.filter { it.id !in seen }
        fresh.firstOrNull()?.let { f ->
            NotificationInbox.add(context, "✅ Your problem is fixed", f.reply.ifBlank { f.message.take(80) }, null, null)
            CinedorPush.show(
                context,
                "✅ Your problem is fixed",
                f.reply.ifBlank { "\"${f.message.take(60)}\" — thanks for telling us!" },
                null, null
            )
        }
        if (fresh.isNotEmpty()) p.edit().putStringSet("seen_fixed", seen + fresh.map { it.id }).apply()
    }
}
