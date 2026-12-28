package com.example.ui.account

import android.content.Context
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.data.local.WatchHistoryItem
import com.example.data.model.MediaItem
import com.example.ui.account.Account.num
import com.example.ui.account.Account.text
import com.example.ui.components.CinedorCloud
import com.example.ui.components.Plan
import com.example.ui.components.PremiumState
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * The plan of a Cinedor account (Firebase `premium/<account>`). It is bought with a code, follows the account to
 * a new phone, leaves the phone on signing out, and counts on as many phones as the plan allows.
 */
object Plans {
    private const val DAY = 86_400_000L

    data class Owned(val plan: Plan, val start: String, val days: Long) {
        val until: Long get() = millis(start).let { if (it > 0) it + days * DAY else 0L }
        val active: Boolean get() = until > System.currentTimeMillis()
        val daysLeft: Int get() = ((until - System.currentTimeMillis() + DAY - 1) / DAY).toInt().coerceAtLeast(0)
    }

    /** The signed-in account's plan, also when it has ended or counts on other phones only. */
    var owned by mutableStateOf<Owned?>(null)
        private set

    sealed interface Answer { val text: String }
    data class Done(override val text: String) : Answer
    data class Problem(override val text: String) : Answer
    /** Going on would throw away days of another plan: ask first, then call again with sure = true. */
    data class Sure(override val text: String) : Answer

    // ------------------------------------------------------------------ on this phone

    /** The phones a plan counts on: the ones it was put on last, as many as it allows. */
    fun holders(phones: List<AccountPhone>, plan: Plan): List<AccountPhone> =
        phones.filter { it.planAt > 0 }.sortedByDescending { it.planAt }.take(plan.phones)

    fun isHere(c: Context): Boolean {
        val o = owned?.takeIf { it.active } ?: return false
        val key = Account.phoneKey(c)
        return holders(Account.user?.phones.orEmpty(), o.plan).any { it.key == key }
    }

    /** Works out what counts on this phone from what it remembers; no network. */
    fun show(c: Context) {
        val p = prefs(c)
        owned = if (Account.user == null || !p.contains("plan")) null
        else Owned(Plan.of(p.getString("plan", null)), p.getString("plan_start", "").orEmpty(), p.getLong("plan_days", 0L))
        val mine = owned?.takeIf { isHere(c) }
        PremiumState.bought = mine?.plan ?: CinedorCloud.phonePlan(c)
        PremiumState.until = mine?.until ?: CinedorCloud.cachedPremiumUntil(c)
    }

    private fun prefs(c: Context) = c.getSharedPreferences(Account.PREFS, Context.MODE_PRIVATE)

    private fun keep(c: Context, o: Owned?) {
        val e = prefs(c).edit()
        if (o == null) e.remove("plan").remove("plan_start").remove("plan_days")
        else e.putString("plan", o.plan.wire).putString("plan_start", o.start).putLong("plan_days", o.days)
        e.apply()
    }

    /** Reads the account's plan; the remembered one when the server doesn't answer. Called while saving. */
    internal fun fetch(c: Context, me: AccountUser, token: String): Owned? {
        val r = Account.get("premium/${me.uid}", token)
        if (r.code != 404) {
            if (!r.ok) { Log.w("CinedorPlans", "Plan ${r.code}: ${r.error}"); return owned }
            val f = r.json.optJSONObject("fields")
            val o = Owned(Plan.of(f.text("plan")), f?.optJSONObject("start")?.optString("timestampValue").orEmpty(), f.num("days"))
            keep(c, o)
            return o
        }
        keep(c, null)
        return null
    }

    // ------------------------------------------------------------------ codes

    /** Puts a code from the admin on the signed-in account. */
    suspend fun redeem(c: Context, typed: String, sure: Boolean = false): Answer {
        val code = typed.trim().uppercase(Locale.US).replace(Regex("[^A-Z0-9-]"), "")
        if (code.length < 6) return Problem("Enter the full code")
        return Account.withAccount(c, Problem("Check the internet and try again")) { me, tok -> redeemNow(c, me, tok, code, sure) }
    }

    private fun redeemNow(c: Context, me: AccountUser, tok: String, code: String, sure: Boolean): Answer {
        if (me.number.isBlank()) return Problem("Your account isn't ready yet. Try again in a moment.")
        val g = Account.get("codes/$code", tok)
        if (g.code == 404) return Problem("This code doesn't exist")
        if (!g.ok) return Problem("Couldn't check the code. Try again later.")
        val f = g.json.optJSONObject("fields")
        val days = f.num("days")
        if (days <= 0) return Problem("This code isn't valid")
        val plan = Plan.of(f.text("plan"))
        val now = fetch(c, me, tok)?.takeIf { it.active }
        if (f?.optJSONObject("used")?.optBoolean("booleanValue") == true) {
            if (f.text("usedBy") == me.uid) { show(c); return Problem("This code is already on your account") }
            if (f.text("usedDevice") != Account.phoneKey(c)) return Problem("This code is already used")
            if (now != null) return Problem("Your account already has ${now.plan.label}")
            return if (bring(c, me, tok, code, f)) Done("${plan.label} is on your account now") else Problem("This code is already used")
        }
        if (now?.plan == Plan.LIFETIME) return Problem("You already have Lifetime. Keep this code for a friend.")
        // The same plan again: the new days follow the ones still left.
        val after = now?.takeIf { it.plan == plan }?.let { end(it) }
        if (now != null && after == null && !sure)
            return Sure("${now.plan.label} has ${now.daysLeft} ${if (now.daysLeft == 1) "day" else "days"} left. ${plan.label} starts today and takes its place.")
        val r = Account.commit(
            tok,
            Account.put("codes/$code", JSONObject().put("used", JSONObject().put("booleanValue", true)).put("usedBy", Account.s(me.uid)).put("usedDevice", Account.s(Account.phoneKey(c))),
                listOf("used", "usedBy", "usedDevice"), JSONObject().put("exists", true)).put("updateTransforms", serverTime("usedAt")),
            planWrite(c, me, code, plan, days, after),
            phoneWrite(c, me)
        )
        if (!r.ok) { Log.w("CinedorPlans", "Code ${r.code}: ${r.error}"); return Problem("Couldn't turn on the code. Try again.") }
        finish(c, me, tok)
        return Done(if (plan == Plan.LIFETIME) "Lifetime is on" else if (after != null) "$days more days of ${plan.label}" else "${plan.label} is on for $days days")
    }

    /** A code this phone used before there were accounts moves into the first account that signs in here. */
    internal fun bringOldCode(c: Context, me: AccountUser, tok: String) {
        val code = CinedorCloud.phoneCode(c) ?: return
        runCatching {
            val g = Account.get("codes/$code", tok)
            val f = g.json.optJSONObject("fields")
            if (g.ok && f.text("usedDevice") == Account.phoneKey(c)) bring(c, me, tok, code, f)
        }.onFailure { Log.w("CinedorPlans", "Old code: ${it.message}") }
    }

    /** The same phone's used code, with its first day unchanged. */
    private fun bring(c: Context, me: AccountUser, tok: String, code: String, f: JSONObject?): Boolean {
        val first = f?.optJSONObject("usedAt")?.optString("timestampValue").orEmpty()
        if (first.isBlank()) return false
        val r = Account.commit(
            tok,
            Account.put("codes/$code", JSONObject().put("usedBy", Account.s(me.uid)), listOf("usedBy"), JSONObject().put("exists", true)),
            planWrite(c, me, code, Plan.of(f.text("plan")), f.num("days"), first),
            phoneWrite(c, me)
        )
        if (!r.ok) { Log.w("CinedorPlans", "Move ${r.code}: ${r.error}"); return false }
        CinedorCloud.phoneCodeMoved(c)
        finish(c, me, tok)
        return true
    }

    private fun planWrite(c: Context, me: AccountUser, code: String, plan: Plan, days: Long, start: String?): JSONObject {
        val fields = JSONObject().put("code", Account.s(code)).put("plan", Account.s(plan.wire)).put("days", Account.n(days))
            .put("device", Account.s(Account.phoneKey(c))).put("account", JSONObject().put("booleanValue", true))
        if (start != null) fields.put("start", JSONObject().put("timestampValue", start))
        return Account.put("premium/${me.uid}", fields).apply { if (start == null) put("updateTransforms", serverTime("start")) }
    }

    private fun phoneWrite(c: Context, me: AccountUser): JSONObject {
        val key = Account.phoneKey(c)
        val now = System.currentTimeMillis()
        return Account.put(
            "users/${me.uid}", JSONObject().put("devices", Account.map(JSONObject().put(key, Account.map(Account.phoneFields(now, now))))),
            listOf("devices.`$key`"), JSONObject().put("exists", true)
        )
    }

    private fun finish(c: Context, me: AccountUser, tok: String) {
        fetch(c, me, tok)
        here(c, me)
    }

    private fun here(c: Context, me: AccountUser) {
        val key = Account.phoneKey(c)
        val now = System.currentTimeMillis()
        Account.remember(c, me.copy(phones = listOf(AccountPhone(key, Account.phoneName(), now, now)) + me.phones.filter { it.key != key }))
        show(c)
    }

    /** The plan is on as many phones as it allows: this one takes the place of the one that has it longest. */
    suspend fun useHere(c: Context): String? = Account.withAccount(c, "Check the internet and try again") { me, tok ->
        if (Account.commit(tok, phoneWrite(c, me)).ok) { here(c, me); null } else "The server is busy. Try again later."
    }

    // ------------------------------------------------------------------ the Fan Card

    internal fun done(c: Context): Set<String> = prefs(c).getStringSet("done", null).orEmpty()

    /** The player tells where the video is. Only a title watched to its end is marked; opening it or a short look is not enough. */
    fun played(c: Context, item: MediaItem, positionMs: Long, durationMs: Long) {
        if (!AccountData.finished(positionMs, durationMs) || !AccountData.counts(item)) return
        val had = done(c); val mark = AccountData.mark(item.title)
        if (mark !in had) prefs(c).edit().putStringSet("done", had + mark).apply()
    }

    /** Titles this account watched to their end. */
    fun watched(c: Context, history: List<WatchHistoryItem>): Int = (done(c) + AccountData.finished(history)).size

    // ------------------------------------------------------------------ time

    private fun iso() = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }

    private fun millis(t: String): Long = runCatching { iso().parse(t.take(19))?.time }.getOrNull() ?: 0L

    /** The very moment a plan ends, with Firebase's parts of a second: its rules compare it exactly. */
    private fun end(o: Owned): String = iso().format(java.util.Date(o.until)) + o.start.drop(19).ifBlank { "Z" }

    private fun serverTime(field: String) = JSONArray().put(JSONObject().put("fieldPath", field).put("setToServerValue", "REQUEST_TIME"))
}
