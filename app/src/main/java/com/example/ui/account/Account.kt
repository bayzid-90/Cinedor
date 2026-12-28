package com.example.ui.account

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.util.Base64
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.data.local.AdultTitles
import com.example.data.local.CinePulseDatabase
import com.example.data.remote.CinePulseJsonParser
import com.example.data.remote.LoginConfig
import com.example.ui.components.AppSettings
import com.example.ui.components.CinedorCloud
import com.example.ui.components.RemoteConsole
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** One phone signed in to the account. [key] is the app's own hash of the phone, never its real id. */
data class AccountPhone(
    val key: String, val name: String, val seenAt: Long,
    /** When the account's plan was put on this phone (0 = never), see [Plans]. */
    val planAt: Long = 0L
)

data class AccountUser(
    val uid: String,
    val email: String,
    val name: String,
    /** "google" or "email". */
    val provider: String,
    /** The short number the user can read out, e.g. "482913"; empty until the first save. */
    val number: String = "",
    val googlePhoto: String = "",
    /** "google", "custom" or "none". */
    val photo: String = "none",
    val photoAt: Long = 0L,
    val phones: List<AccountPhone> = emptyList()
) {
    val id: String get() = if (number.length == 6) "CD ${number.take(3)} ${number.drop(3)}" else ""
}

/**
 * Optional Cinedor account: email or Google sign-in on Firebase (REST, like [CinedorCloud]).
 *
 * It has its own session. The phone's anonymous sign-in, which invites and feedback use, is never
 * touched, so signing in or out can't change those. The plan (Fan Card) belongs to the account: [Plans].
 */
object Account {
    private const val TAG = "CinedorAccount"
    internal const val PREFS = "cinedor_account"
    private const val PROJECT = "cinedor-60aac"
    internal const val ROOT = "projects/$PROJECT/databases/(default)/documents"
    private const val STORE = "https://firestore.googleapis.com/v1/"
    private const val AUTH = "https://identitytoolkit.googleapis.com/v1/accounts:"
    private const val PROFILE = "users"
    private const val DATA = "userData"
    private const val PHOTOS = "userPhotos"
    private const val NUMBERS = "userIds"

    /** Saving on its own happens at most this often: Firebase's free plan counts every read and write. */
    private const val EVERY_MS = 3 * 3600_000L

    enum class Save { IDLE, SAVING, SAVED, OFFLINE, BUSY }

    var user by mutableStateOf<AccountUser?>(null)
        private set
    var save by mutableStateOf(Save.IDLE)
        private set
    var savedAt by mutableLongStateOf(0L)
        private set
    /** Set when the account is already on as many phones as allowed: one must be signed out first. */
    var phonesFull by mutableStateOf<List<AccountPhone>?>(null)
        private set
    /** Why the account was signed out without the user asking (shown once on the Me page). */
    var notice by mutableStateOf<String?>(null)

    val config: LoginConfig get() = RemoteConsole.config?.login ?: LoginConfig()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()
    private var idToken: String? = null
    private var idTokenUntil = 0L

    // ------------------------------------------------------------------ network

    internal data class Res(val code: Int, val body: String) {
        val ok get() = code in 200..299
        val json: JSONObject get() = runCatching { JSONObject(body) }.getOrDefault(JSONObject())
        val error: String get() = json.optJSONObject("error")?.optString("message").orEmpty()
    }

    /** Replaced in tests. */
    internal var transport: (url: String, method: String, body: String?, bearer: String?) -> Res = ::send

    private fun send(url: String, method: String, body: String?, bearer: String?): Res {
        val c = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 12000
            readTimeout = 15000
            if (bearer != null) setRequestProperty("Authorization", "Bearer $bearer")
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", if (body.startsWith("{")) "application/json" else "application/x-www-form-urlencoded")
            }
        }
        try {
            if (body != null) c.outputStream.use { it.write(body.toByteArray()) }
            val code = c.responseCode
            return Res(code, (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty())
        } finally {
            c.disconnect()
        }
    }

    private fun auth(what: String, body: JSONObject) = transport("$AUTH$what?key=${CinedorCloud.API_KEY}", "POST", body.toString(), null)
    internal fun get(path: String, token: String) = transport("$STORE$ROOT/$path", "GET", null, token)
    internal fun commit(token: String, vararg writes: JSONObject) =
        transport("$STORE$ROOT:commit", "POST", JSONObject().put("writes", JSONArray(writes.toList())).toString(), token)

    internal fun s(v: String) = JSONObject().put("stringValue", v)
    internal fun n(v: Long) = JSONObject().put("integerValue", v.toString())
    internal fun map(fields: JSONObject) = JSONObject().put("mapValue", JSONObject().put("fields", fields))
    internal fun JSONObject?.text(k: String) = this?.optJSONObject(k)?.optString("stringValue").orEmpty()
    internal fun JSONObject?.num(k: String) = this?.optJSONObject(k)?.optString("integerValue")?.toLongOrNull() ?: 0L

    /** One write. [mask] = only these fields change; [guard] = the write only happens if this still holds. */
    internal fun put(path: String, fields: JSONObject, mask: List<String>? = null, guard: JSONObject? = null) =
        JSONObject().put("update", JSONObject().put("name", "$ROOT/$path").put("fields", fields)).apply {
            if (mask != null) put("updateMask", JSONObject().put("fieldPaths", JSONArray(mask)))
            if (guard != null) put("currentDocument", guard)
        }

    private fun exists(yes: Boolean) = JSONObject().put("exists", yes)

    // ------------------------------------------------------------------ what this phone remembers

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(context: Context) {
        val p = prefs(context)
        if (p.getString("refresh", "").isNullOrBlank()) return
        savedAt = p.getLong("saved_at", 0L)
        user = runCatching {
            val o = JSONObject(p.getString("user", "").orEmpty())
            AccountUser(
                uid = o.getString("uid"), email = o.optString("email"), name = o.optString("name"),
                provider = o.optString("provider", "email"), number = o.optString("number"),
                googlePhoto = o.optString("googlePhoto"), photo = o.optString("photo", "none"), photoAt = o.optLong("photoAt"),
                phones = o.optJSONArray("phones").let { a ->
                    (0 until (a?.length() ?: 0)).map { i -> a!!.getJSONObject(i).let { AccountPhone(it.getString("k"), it.optString("n"), it.optLong("t"), it.optLong("a")) } }
                }
            )
        }.getOrNull()
        if (savedAt > 0) save = Save.SAVED
    }

    internal fun remember(c: Context, u: AccountUser) {
        user = u
        val phones = JSONArray().apply { u.phones.forEach { put(JSONObject().put("k", it.key).put("n", it.name).put("t", it.seenAt).put("a", it.planAt)) } }
        prefs(c).edit().putString(
            "user", JSONObject().put("uid", u.uid).put("email", u.email).put("name", u.name).put("provider", u.provider)
                .put("number", u.number).put("googlePhoto", u.googlePhoto).put("photo", u.photo).put("photoAt", u.photoAt)
                .put("phones", phones).toString()
        ).apply()
    }

    private fun forget(c: Context) {
        prefs(c).edit().clear().apply()
        c.filesDir.listFiles { f -> f.name.startsWith("account_photo_") }?.forEach { it.delete() }
        idToken = null; idTokenUntil = 0L
        user = null; phonesFull = null; savedAt = 0L; save = Save.IDLE
        MyControls.clear(c)
        Plans.show(c)
    }

    fun phoneKey(c: Context): String = CinedorCloud.deviceKey(c)

    internal fun phoneName(): String {
        val brand = Build.MANUFACTURER.orEmpty().replaceFirstChar { it.uppercase() }
        val model = Build.MODEL.orEmpty()
        return (if (model.startsWith(brand, ignoreCase = true)) model else "$brand $model").trim().ifBlank { "Android phone" }.take(40)
    }

    // ------------------------------------------------------------------ signing in

    /** null = it worked; otherwise what to tell the user. */
    private fun explain(r: Res): String = when (r.error.substringBefore(' ').substringBefore(':')) {
        "EMAIL_EXISTS" -> "This email already has an account. Use Sign in."
        "INVALID_LOGIN_CREDENTIALS", "INVALID_PASSWORD", "EMAIL_NOT_FOUND" -> "Wrong email or password"
        "INVALID_EMAIL", "MISSING_EMAIL" -> "Check the email address"
        "WEAK_PASSWORD" -> "Use at least 6 characters for the password"
        "USER_DISABLED" -> "This account is blocked"
        "TOO_MANY_ATTEMPTS_TRY_LATER" -> "Too many tries. Wait a few minutes and try again."
        "OPERATION_NOT_ALLOWED", "PASSWORD_LOGIN_DISABLED", "ADMIN_ONLY_OPERATION" -> "This way of signing in isn't on yet"
        else -> {
            Log.w(TAG, "Sign-in failed ${r.code}: ${r.error}")
            if (r.code == 429 || r.error.startsWith("QUOTA")) "The server is busy. Try again later." else "Couldn't sign in. Try again."
        }
    }

    private suspend fun online(block: suspend () -> String?): String? = withContext(Dispatchers.IO) {
        runCatching { block() }.getOrElse {
            Log.w(TAG, "No connection: ${it.message}")
            "Check the internet and try again"
        }
    }

    suspend fun signUp(context: Context, name: String, email: String, password: String): String? = online {
        if (!config.emailReady || !config.signup) return@online "New accounts are closed right now"
        val r = auth("signUp", JSONObject().put("email", email.trim()).put("password", password).put("returnSecureToken", true))
        if (!r.ok) explain(r) else { start(context, r.json, "email", cleanName(name, email)); null }
    }

    suspend fun signIn(context: Context, email: String, password: String): String? = online {
        if (!config.emailReady) return@online "Email sign-in is off right now"
        val r = auth("signInWithPassword", JSONObject().put("email", email.trim()).put("password", password).put("returnSecureToken", true))
        if (!r.ok) explain(r) else { start(context, r.json, "email", cleanName("", email)); null }
    }

    suspend fun signInWithGoogle(context: Context, googleToken: String): String? = online {
        if (!config.googleReady) return@online "Google sign-in is off right now"
        val r = google(googleToken)
        val j = r.json
        when {
            !r.ok -> explain(r)
            j.optBoolean("needConfirmation") -> "This email already has an account. Sign in with the password."
            j.optBoolean("isNewUser") && !config.signup -> {
                auth("delete", JSONObject().put("idToken", j.optString("idToken")))
                "New accounts are closed right now"
            }
            else -> { start(context, j, "google", cleanName(j.optString("displayName"), j.optString("email"))); null }
        }
    }

    /** Null when this Google sign-in is the signed-in account's own (nothing about the session changes), else what to say. */
    suspend fun confirmGoogle(googleToken: String): String? = online {
        val me = user ?: return@online "Please sign in first"
        val r = google(googleToken)
        val j = r.json
        when {
            !r.ok -> explain(r)
            j.optString("localId") == me.uid -> null
            else -> {
                // Another Google account was picked: don't leave a new empty account behind.
                if (j.optBoolean("isNewUser")) auth("delete", JSONObject().put("idToken", j.optString("idToken")))
                "That's another account. Pick ${me.email}"
            }
        }
    }

    private fun google(token: String) = auth(
        "signInWithIdp", JSONObject().put("postBody", "id_token=" + URLEncoder.encode(token, "UTF-8") + "&providerId=google.com")
            .put("requestUri", "http://localhost").put("returnSecureToken", true)
    )

    private fun cleanName(name: String, email: String) =
        name.trim().ifBlank { email.trim().substringBefore('@') }.ifBlank { "Me" }.take(24)

    private suspend fun start(c: Context, j: JSONObject, provider: String, name: String) {
        lock.withLock {
            forget(c)
            keepToken(c, j)
            // Google gives a small photo; the same address with a bigger size looks sharp on the card.
            val photo = j.optString("photoUrl").takeIf { it.startsWith("https://") }.orEmpty().replace(Regex("=s\\d+-c$"), "=s256-c")
            remember(c, AccountUser(j.optString("localId"), j.optString("email"), name, provider, googlePhoto = photo, photo = if (photo.isBlank()) "none" else "google"))
        }
        notice = null
        sync(c)
    }

    private fun keepToken(c: Context, j: JSONObject) {
        idToken = j.optString("idToken").ifBlank { j.optString("id_token") }
        val secs = j.optString("expiresIn").ifBlank { j.optString("expires_in") }.toLongOrNull() ?: 3600L
        idTokenUntil = System.currentTimeMillis() + (secs - 120) * 1000L
        prefs(c).edit().putString("refresh", j.optString("refreshToken").ifBlank { j.optString("refresh_token") }).apply()
    }

    suspend fun sendPasswordLink(email: String): String? = online {
        val r = auth("sendOobCode", JSONObject().put("requestType", "PASSWORD_RESET").put("email", email.trim()))
        // Don't tell strangers whether an address has an account.
        if (r.ok || r.error.startsWith("EMAIL_NOT_FOUND")) null else explain(r)
    }

    /** The session ended on the server (account deleted, disabled or password changed). */
    private class Ended(val why: String) : Exception()

    private fun token(c: Context): String {
        idToken?.let { if (System.currentTimeMillis() < idTokenUntil) return it }
        val refresh = prefs(c).getString("refresh", "").orEmpty()
        val r = transport(
            "https://securetoken.googleapis.com/v1/token?key=${CinedorCloud.API_KEY}", "POST",
            "grant_type=refresh_token&refresh_token=" + URLEncoder.encode(refresh, "UTF-8"), null
        )
        if (r.ok) { keepToken(c, r.json); return idToken!! }
        when (r.error.substringBefore(' ')) {
            "USER_DISABLED" -> throw Ended("This account is blocked")
            "USER_NOT_FOUND", "TOKEN_EXPIRED", "INVALID_REFRESH_TOKEN" -> throw Ended("Please sign in again")
        }
        error("token ${r.code}")
    }

    // ------------------------------------------------------------------ saving

    fun saveInBackground(context: Context) {
        val c = context.applicationContext
        scope.launch { runCatching { syncIfDue(c) } }
    }

    suspend fun syncIfDue(c: Context) {
        if (user == null || !config.enabled || phonesFull != null) return
        if (System.currentTimeMillis() - prefs(c).getLong("tried_at", 0L) < EVERY_MS) return
        sync(c)
    }

    /** Joins this phone and the account: newest wins, nothing is lost. True when everything is saved. */
    suspend fun sync(c: Context): Boolean = withContext(Dispatchers.IO) {
        lock.withLock {
            if (user == null) return@withLock false
            save = Save.SAVING
            prefs(c).edit().putLong("tried_at", System.currentTimeMillis()).apply()
            save = try {
                var result: Save? = null
                // Another phone saving at the same moment makes the write fail: read again and retry.
                repeat(4) { if (result == null) result = syncOnce(c) }
                result ?: Save.BUSY
            } catch (e: Ended) {
                forget(c); notice = e.why; Save.IDLE
            } catch (e: kotlinx.coroutines.CancellationException) {
                save = Save.IDLE; throw e
            } catch (e: Exception) {
                Log.w(TAG, "Not saved: ${e.message}"); Save.OFFLINE
            }
            save == Save.SAVED
        }
    }

    /** null = someone else wrote in between, try again. */
    private suspend fun syncOnce(c: Context): Save? {
        val me = user ?: return Save.IDLE
        val tok = token(c)
        val p = prefs(c)
        val joined = p.getBoolean("joined", false)
        val key = phoneKey(c)
        val now = System.currentTimeMillis()

        val g = get("$PROFILE/${me.uid}", tok)
        if (g.code == 404) {
            if (joined) throw Ended("This account was deleted")
            return if (create(c, me, tok, now)) null else Save.BUSY
        }
        if (!g.ok) { Log.w(TAG, "Profile ${g.code}: ${g.error}"); return Save.BUSY }
        val f = g.json.optJSONObject("fields")
        if (f?.optJSONObject("blocked")?.optBoolean("booleanValue") == true) {
            // For good, or for some days ("blockedUntil").
            val until = f.num("blockedUntil")
            if (until == 0L || until > now) {
                val why = f.text("blockedWhy").let { if (it.isBlank()) "" else ": $it" }
                throw Ended(if (until == 0L) "This account is blocked$why" else "This account is blocked until ${SimpleDateFormat("d MMM", Locale.ENGLISH).format(Date(until))}$why")
            }
        }

        val phones = phonesOf(f)
        val plan = Plans.fetch(c, me, tok)
        get("userControls/${me.uid}", tok).let { MyControls.take(c, me.uid, it.code, it.body) }
        if (phones.none { it.key == key }) {
            if (joined) throw Ended("This phone was signed out from another phone")
            if (phones.size >= maxPhones(plan)) { phonesFull = phones; return Save.IDLE }
        }
        phonesFull = null
        // A plan with a free place counts on this phone too, without asking.
        val hadPlanAt = phones.firstOrNull { it.key == key }?.planAt ?: 0L
        val planAt = if (hadPlanAt == 0L && plan != null && plan.active && Plans.holders(phones, plan.plan).size < plan.plan.phones) now else hadPlanAt
        val nowUser = me.copy(
            name = f.text("name").ifBlank { me.name }, number = f.text("number"),
            googlePhoto = me.googlePhoto.ifBlank { f.text("googlePhoto") }, photo = f.text("photo").ifBlank { "none" }, photoAt = f.num("photoAt"),
            phones = (phones.filter { it.key != key } + AccountPhone(key, phoneName(), now, planAt)).sortedByDescending { it.seenAt }
        )
        fetchPhoto(c, nowUser, tok)

        // The account's titles are only downloaded when another phone has changed them.
        val dataAt = f.num("dataAt")
        val cache = File(c.filesDir, "account_data_${me.uid}.txt")
        val known = p.getLong("data_at", -1L)
        val packed = if (known == dataAt && cache.exists()) cache.readText() else if (dataAt == 0L) "" else {
            val d = get("$DATA/${me.uid}", tok)
            if (!d.ok) { Log.w(TAG, "Data ${d.code}: ${d.error}"); return Save.BUSY }
            d.json.optJSONObject("fields").text("z")
        }
        val account = if (packed.isBlank()) AccountData() else AccountData.unpack(packed) ?: run {
            Log.w(TAG, "The saved data can't be read: left as it is"); return Save.BUSY
        }

        val dao = CinePulseDatabase.getInstance(c).libraryDao()
        val private18 = AdultTitles.onPhoneOnly()
        // 18+ titles stay on this phone: they are never sent.
        val list = dao.allWatchlist().filter { it.id !in private18 && !CinePulseJsonParser.isAdult(it.toMediaItem()) }.associateBy { it.id }
        val history = dao.allHistory().filter { it.id !in private18 && !CinePulseJsonParser.isAdult(it.toMediaItem()) }.associateBy { it.id }
        val lastSync = p.getLong("synced_at", 0L)
        val base = p.getStringSet("base", emptySet()).orEmpty()
        val settingsBase = p.getString("settings_base", null)
        val mine = AppSettings.forAccount().toString()
        val settings = when {
            account.settings.isBlank() -> mine
            settingsBase == null -> account.settings          // first time on this phone: the account's look
            mine != settingsBase -> mine                      // changed here since the last save
            else -> account.settings
        }
        val done = Plans.done(c) + account.done + AccountData.finished(history.values)
        val merged = AccountData(
            AccountData.merge(list, account.list, base.filter { it.startsWith("l:") }.map { it.drop(2) }.toSet(), lastSync) { it.updatedAtMillis },
            AccountData.merge(history, account.history, base.filter { it.startsWith("h:") }.map { it.drop(2) }.toSet(), lastSync) { it.updatedAtMillis },
            settings, done
        )
        val out = merged.capped()

        // Account first, phone second: if the write fails nothing on the phone has changed.
        val changed = out != account
        val device = JSONObject().put("devices", map(JSONObject().put(key, map(phoneFields(now, planAt)))))
        val stale = now - (phones.firstOrNull { it.key == key }?.seenAt ?: 0L) > 24 * 3600_000L || planAt != hadPlanAt
        if (changed || stale) {
            val fields = device.put("seenAt", n(now))
            val mask = mutableListOf("devices.`$key`", "seenAt")
            if (nowUser.googlePhoto != f.text("googlePhoto")) { fields.put("googlePhoto", s(nowUser.googlePhoto)); mask += "googlePhoto" }
            if (changed) { fields.put("dataAt", n(now)); mask += "dataAt" }
            val guard = JSONObject().put("updateTime", g.json.optString("updateTime"))
            val writes = mutableListOf(put("$PROFILE/${me.uid}", fields, mask, guard))
            val z = if (changed) out.pack() else packed
            if (changed) writes += put("$DATA/${me.uid}", JSONObject().put("z", s(z)).put("at", n(now)))
            val r = commit(tok, *writes.toTypedArray())
            if (!r.ok) {
                Log.w(TAG, "Save ${r.code}: ${r.error}")
                return if (conflict(r)) null else Save.BUSY
            }
            cache.writeText(z)
            p.edit().putLong("data_at", if (changed) now else dataAt).apply()
        } else {
            cache.writeText(packed)
            p.edit().putLong("data_at", dataAt).apply()
        }

        merged.list.values.forEach { if (list[it.id] != it) dao.upsertWatchlist(it) }
        (list.keys - merged.list.keys).forEach { dao.deleteWatchlistById(it) }
        merged.history.values.forEach { if (history[it.id] != it) dao.upsertHistory(it) }
        (history.keys - merged.history.keys).forEach { dao.deleteHistoryById(it) }
        if (settings != mine) withContext(Dispatchers.Main) { AppSettings.applyFromAccount(c, JSONObject(settings)) }

        p.edit().putBoolean("joined", true).putLong("synced_at", now).putLong("saved_at", now)
            .putStringSet("base", out.list.keys.map { "l:$it" }.toSet() + out.history.keys.map { "h:$it" })
            .putString("settings_base", AppSettings.forAccount().toString()).remove("seen").putStringSet("done", Plans.done(c) + out.done).apply()
        savedAt = now
        remember(c, nowUser)
        Plans.show(c)
        if (plan?.active != true) Plans.bringOldCode(c, nowUser, tok)
        return Save.SAVED
    }

    internal fun phoneFields(now: Long, planAt: Long) = JSONObject().put("n", s(phoneName())).put("t", n(now)).apply { if (planAt > 0) put("a", n(planAt)) }

    /** The admin's limit, or the plan's when that allows more. */
    internal fun maxPhones(plan: Plans.Owned? = Plans.owned): Int = maxOf(config.phones, if (plan?.active == true) plan.plan.phones else 0)

    /** For [Plans]: one job with this account's token, never at the same time as saving. [offline] when it couldn't run. */
    internal suspend fun <T> withAccount(c: Context, offline: T, job: (AccountUser, String) -> T): T = withContext(Dispatchers.IO) {
        lock.withLock {
            val me = user ?: return@withLock offline
            try { job(me, token(c)) } catch (e: Ended) {
                forget(c); notice = e.why; offline
            } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) {
                Log.w(TAG, "Plan: ${e.message}"); offline
            }
        }
    }

    private fun conflict(r: Res) = r.code == 409 || r.json.optJSONObject("error")?.optString("status") in listOf("FAILED_PRECONDITION", "ALREADY_EXISTS", "ABORTED")

    private fun phonesOf(f: JSONObject?): List<AccountPhone> {
        val d = f?.optJSONObject("devices")?.optJSONObject("mapValue")?.optJSONObject("fields") ?: return emptyList()
        return d.keys().asSequence().map { k ->
            val v = d.getJSONObject(k).optJSONObject("mapValue")?.optJSONObject("fields")
            AccountPhone(k, v.text("n").ifBlank { "Phone" }, v.num("t"), v.num("a"))
        }.sortedByDescending { it.seenAt }.toList()
    }

    /** First time: the profile and its own user number, both or neither. */
    private fun create(c: Context, me: AccountUser, tok: String, now: Long): Boolean {
        val number = (100_000 + java.security.SecureRandom().nextInt(900_000)).toString()
        val phone = JSONObject().put(phoneKey(c), map(JSONObject().put("n", s(phoneName())).put("t", n(now))))
        val r = commit(
            tok,
            put("$PROFILE/${me.uid}", JSONObject().put("name", s(me.name)).put("email", s(me.email)).put("provider", s(me.provider))
                .put("number", s(number)).put("googlePhoto", s(me.googlePhoto)).put("photo", s(me.photo)).put("photoAt", n(0))
                .put("devices", map(phone)).put("createdAt", n(now)).put("seenAt", n(now)).put("dataAt", n(0)), guard = exists(false)),
            put("$NUMBERS/$number", JSONObject().put("uid", s(me.uid)), guard = exists(false))
        )
        if (!r.ok) Log.w(TAG, "New profile ${r.code}: ${r.error}")
        // A taken number: the next round tries another one.
        return r.ok || conflict(r)
    }

    // ------------------------------------------------------------------ profile, photo, phones

    /** Runs one change of the profile; null = done. */
    private suspend fun change(c: Context, block: (AccountUser, String) -> Pair<Res, AccountUser>): String? = online {
        lock.withLock {
            val me = user ?: return@withLock "Please sign in again"
            if (me.number.isBlank()) return@withLock "Your account isn't ready yet. Tap Save now first."
            try {
                val (r, after) = block(me, token(c))
                if (r.ok) { remember(c, after); null } else {
                    Log.w(TAG, "Change ${r.code}: ${r.error}"); "The server is busy. Try again later."
                }
            } catch (e: Ended) {
                forget(c); notice = e.why; e.why
            }
        }
    }

    suspend fun rename(c: Context, name: String): String? = change(c) { me, tok ->
        val clean = cleanName(name, me.email)
        commit(tok, put("$PROFILE/${me.uid}", JSONObject().put("name", s(clean)), listOf("name"), exists(true))) to me.copy(name = clean)
    }

    fun photoFile(c: Context, u: AccountUser): File = File(c.filesDir, "account_photo_${u.photoAt}.jpg")

    /** The user's own picture: cut to a square and made small, so it loads at once everywhere. */
    suspend fun setPhoto(c: Context, picture: Bitmap): String? = change(c) { me, tok ->
        val side = minOf(picture.width, picture.height)
        val square = Bitmap.createBitmap(picture, (picture.width - side) / 2, (picture.height - side) / 2, side, side)
        val small = Bitmap.createScaledBitmap(square, PHOTO_PX, PHOTO_PX, true)
        val jpg = ByteArrayOutputStream().also { small.compress(Bitmap.CompressFormat.JPEG, 84, it) }.toByteArray()
        val at = System.currentTimeMillis()
        val after = me.copy(photo = "custom", photoAt = at)
        val r = commit(
            tok,
            put("$PHOTOS/${me.uid}", JSONObject().put("jpg", s(Base64.encodeToString(jpg, Base64.NO_WRAP))).put("at", n(at))),
            put("$PROFILE/${me.uid}", JSONObject().put("photo", s("custom")).put("photoAt", n(at)), listOf("photo", "photoAt"), exists(true))
        )
        if (r.ok) { photoFile(c, me).delete(); photoFile(c, after).writeBytes(jpg) }
        r to after
    }

    /** "google" = back to the Google picture, "none" = just the first letter. */
    suspend fun usePhoto(c: Context, which: String): String? = change(c) { me, tok ->
        val r = commit(
            tok,
            put("$PROFILE/${me.uid}", JSONObject().put("photo", s(which)).put("photoAt", n(0)), listOf("photo", "photoAt"), exists(true)),
            JSONObject().put("delete", "$ROOT/$PHOTOS/${me.uid}")
        )
        if (r.ok) photoFile(c, me).delete()
        r to me.copy(photo = which, photoAt = 0L)
    }

    private fun fetchPhoto(c: Context, u: AccountUser, tok: String) {
        if (u.photo != "custom" || u.photoAt == 0L || photoFile(c, u).exists()) return
        runCatching {
            val r = get("$PHOTOS/${u.uid}", tok)
            if (r.ok) photoFile(c, u).writeBytes(Base64.decode(r.json.optJSONObject("fields").text("jpg"), Base64.NO_WRAP))
        }
    }

    suspend fun signOutPhone(c: Context, key: String): String? = change(c) { me, tok ->
        commit(tok, put("$PROFILE/${me.uid}", JSONObject(), listOf("devices.`$key`"), exists(true))) to me.copy(phones = me.phones.filter { it.key != key })
    }

    /** The account is full: [key] gives its place to this phone. */
    suspend fun replacePhone(c: Context, key: String): String? {
        val problem = online {
            lock.withLock {
                val me = user ?: return@withLock "Please sign in again"
                val r = commit(token(c), put("$PROFILE/${me.uid}", JSONObject(), listOf("devices.`$key`"), exists(true)))
                if (r.ok) { phonesFull = null; null } else "The server is busy. Try again later."
            }
        }
        if (problem == null) sync(c)
        return problem
    }

    // ------------------------------------------------------------------ leaving

    /**
     * Signs this phone out. [clearPhone] also removes My List and history from this phone; that only
     * happens after they are safely in the account.
     */
    suspend fun signOut(c: Context, clearPhone: Boolean): String? = withContext(Dispatchers.IO) {
        val joined = prefs(c).getBoolean("joined", false)
        val saved = joined && config.enabled && sync(c)
        if (user == null) return@withContext null
        if (clearPhone && !saved) return@withContext "Your list couldn't be saved yet, so nothing was removed. Try again later."
        if (joined) signOutPhone(c, phoneKey(c))
        lock.withLock {
            val uid = user?.uid
            if (clearPhone) CinePulseDatabase.getInstance(c).libraryDao().apply { clearWatchlist(); clearHistory() }
            File(c.filesDir, "account_data_$uid.txt").delete()
            forget(c)
        }
        null
    }

    /**
     * Deletes the account and all it holds. The user proves it's them first ([password] or a fresh
     * Google sign-in). My List on this phone stays.
     */
    suspend fun delete(c: Context, password: String?, googleToken: String?): String? = online {
        lock.withLock {
            val me = user ?: return@withLock "Please sign in again"
            val r = if (googleToken != null) google(googleToken) else auth(
                "signInWithPassword", JSONObject().put("email", me.email).put("password", password.orEmpty()).put("returnSecureToken", true)
            )
            if (!r.ok) return@withLock explain(r)
            if (r.json.optString("localId") != me.uid) return@withLock "That is a different account"
            val tok = r.json.optString("idToken")
            val g = get("$PROFILE/${me.uid}", tok)
            if (!g.ok && g.code != 404) return@withLock "The server is busy. Try again later."
            val number = g.json.optJSONObject("fields").text("number")
            val gone = mutableListOf("$DATA/${me.uid}", "$PHOTOS/${me.uid}")
            if (number.isNotBlank()) { gone += "$NUMBERS/$number"; gone += "$PROFILE/${me.uid}" }
            val d = commit(tok, *gone.map { JSONObject().put("delete", "$ROOT/$it") }.toTypedArray())
            if (!d.ok) { Log.w(TAG, "Delete ${d.code}: ${d.error}"); return@withLock "The server is busy. Try again later." }
            val a = auth("delete", JSONObject().put("idToken", tok))
            if (!a.ok) return@withLock "Your data was removed, but the sign-in wasn't. Try once more."
            File(c.filesDir, "account_data_${me.uid}.txt").delete()
            forget(c)
            null
        }
    }

    fun savedText(): String = when {
        save == Save.SAVING -> "Saving…"
        save == Save.OFFLINE -> "No connection. It saves by itself later."
        save == Save.BUSY -> "The server is busy. It saves by itself later."
        savedAt == 0L -> "Not saved yet"
        System.currentTimeMillis() - savedAt < 60_000L -> "Last saved just now"
        else -> "Last saved " + SimpleDateFormat("d MMM, h:mm a", Locale.US).apply { timeZone = TimeZone.getDefault() }.format(Date(savedAt))
    }

    private const val PHOTO_PX = 256

    /** Tests: as if the app was closed and opened again. */
    internal fun restartForTest(c: Context) { idToken = null; user = null; phonesFull = null; savedAt = 0L; save = Save.IDLE; load(c); Plans.show(c) }

    /** Tests start from a clean slate. */
    internal fun resetForTest(c: Context) { forget(c); Plans.show(c); notice = null; transport = ::send }
}
