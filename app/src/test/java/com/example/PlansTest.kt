package com.example

import android.content.Context
import android.provider.Settings
import androidx.compose.runtime.MutableState
import androidx.test.core.app.ApplicationProvider
import com.example.data.remote.ConsoleSource
import com.example.ui.account.Account
import com.example.ui.account.Plans
import com.example.ui.components.*
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The plan of an account, against a real Firestore emulator with the real rules.
 * Needs FIRESTORE_EMULATOR_HOST (e.g. 127.0.0.1:8080, started with the admin repo's firestore.rules).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PlansTest {
    private val c get() = ApplicationProvider.getApplicationContext<Context>()
    private val host = System.getenv("FIRESTORE_EMULATOR_HOST")
    private val docs = Account.ROOT
    private var who = ""

    private fun set(owner: Any, name: String, value: Any?) {
        val f = owner::class.java.getDeclaredField(name + "\$delegate"); f.isAccessible = true
        @Suppress("UNCHECKED_CAST") (f.get(owner) as MutableState<Any?>).value = value
    }
    private fun b64(s: String) = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(s.toByteArray())
    private fun jwt(uid: String, provider: String): String {
        val now = System.currentTimeMillis() / 1000
        return b64("""{"alg":"none","typ":"JWT"}""") + "." + b64(JSONObject().put("sub", uid).put("user_id", uid).put("email", "$uid@x.com").put("iat", now).put("exp", now + 3600)
            .put("aud", docs.split('/')[1]).put("iss", "https://securetoken.google.com/" + docs.split('/')[1]).put("firebase", JSONObject().put("sign_in_provider", provider)).toString()) + "."
    }
    private fun send(method: String, path: String, body: JSONObject?, bearer: String): Account.Res {
        val h = URL("http://$host/v1/$path").openConnection() as HttpURLConnection
        h.requestMethod = if (method == "PATCH") "POST" else method
        if (method == "PATCH") h.setRequestProperty("X-HTTP-Method-Override", "PATCH")
        h.setRequestProperty("Authorization", "Bearer $bearer")
        if (body != null) { h.doOutput = true; h.setRequestProperty("Content-Type", "application/json"); h.outputStream.use { it.write(body.toString().toByteArray()) } }
        val code = h.responseCode
        return Account.Res(code, (if (code < 300) h.inputStream else h.errorStream)?.bufferedReader()?.readText().orEmpty())
    }
    private fun admin(path: String, fields: JSONObject) {
        val r = send("POST", "$docs:commit", JSONObject().put("writes", JSONArray().put(JSONObject().put("update", JSONObject().put("name", "$docs/$path").put("fields", fields)))), "owner"); assertTrue(r.body, r.ok)
    }
    private fun str(s: String) = JSONObject().put("stringValue", s)
    private fun code(id: String, plan: String?, days: Int) = admin("codes/$id", JSONObject().put("days", JSONObject().put("integerValue", "$days")).put("used", JSONObject().put("booleanValue", false)).apply { if (plan != null) put("plan", str(plan)) })
    private fun phone(id: String) = Settings.Secure.putString(c.contentResolver, Settings.Secure.ANDROID_ID, id)

    @Before fun begin() {
        Assume.assumeTrue(host != null)
        val h = URL("http://$host/emulator/v1/$docs").openConnection() as HttpURLConnection; h.requestMethod = "DELETE"; h.setRequestProperty("Authorization", "Bearer owner"); assertEquals(200, h.responseCode)
        set(RemoteConsole, "config", ConsoleSource.parse("""{"login":{"enabled":true,"email":true,"phones":2},"plans":{"enabled":true}}"""))
        c.getSharedPreferences("cinedor_cloud", 0).edit().clear().commit()
        phone("phone-one"); Account.resetForTest(c); net()
    }
    private fun net() {
        Account.transport = { url, method, body, bearer ->
            if ("identitytoolkit" in url) Account.Res(200, JSONObject().put("idToken", jwt(who, "password")).put("localId", who).put("email", "$who@x.com").put("refreshToken", "r").put("expiresIn", "3600").toString())
            else send(method, url.substringAfter("/v1/"), body?.let { JSONObject(it) }, bearer!!)
        }
    }
    private fun signIn(uid: String) = runBlocking { who = uid; assertNull(Account.signIn(c, "$uid@x.com", "secret1")) }
    private fun newPhone(id: String, uid: String) { Account.resetForTest(c); net(); phone(id); signIn(uid) }
    private fun use(code: String, sure: Boolean = false) = runBlocking { Plans.redeem(c, code, sure) }

    @Test fun planFollowsTheAccount() {
        signIn("amy"); assertEquals(Plan.FREE, PremiumState.plan); assertEquals(6, Account.user!!.number.length)
        code("CINE-AAAA-0001", "promax", 30)
        assertTrue(use("cine-aaaa-0001") is Plans.Done)
        assertEquals(Plan.PRO_MAX, PremiumState.plan); assertEquals(30, Plans.owned!!.daysLeft)
        assertTrue(use("CINE-AAAA-0001") is Plans.Problem)
        // a new phone gets it by signing in; signing out takes it away
        newPhone("phone-two", "amy"); assertEquals(Plan.PRO_MAX, PremiumState.plan)
        runBlocking { Account.signOut(c, false) }; assertNull(Account.user); assertEquals(Plan.FREE, PremiumState.plan)
        // somebody else can't take the code, not even on the phone it was used on
        newPhone("phone-one", "bob"); assertTrue(use("CINE-AAAA-0001") is Plans.Problem); assertEquals(Plan.FREE, PremiumState.plan)
    }

    @Test fun samePlanAddsUpAndAnotherAsks() {
        signIn("amy"); code("CINE-AAAA-0001", "pro", 30); code("CINE-AAAA-0002", null, 30); code("CINE-AAAA-0003", "basic", 30); code("CINE-AAAA-0004", "lifetime", 36500); code("CINE-AAAA-0005", "pro", 7)
        assertTrue(use("CINE-AAAA-0001") is Plans.Done)
        val end = Plans.owned!!.until
        val second = use("CINE-AAAA-0002"); assertTrue(second.text, second is Plans.Done)   // an old code without a plan = Pro
        assertEquals(end + 30 * 86_400_000L, Plans.owned!!.until); assertEquals(60, Plans.owned!!.daysLeft); assertTrue(PremiumState.isActive)
        assertTrue(use("CINE-AAAA-0003") is Plans.Sure); assertEquals(Plan.PRO, PremiumState.plan)
        assertTrue(use("CINE-AAAA-0003", true) is Plans.Done); assertEquals(Plan.BASIC, PremiumState.plan); assertEquals(30, Plans.owned!!.daysLeft)
        assertTrue(use("CINE-AAAA-0004", true) is Plans.Done); assertEquals(Plan.LIFETIME, PremiumState.plan)
        assertTrue(use("CINE-AAAA-0005", true) is Plans.Problem)
        assertTrue(use("CINE-NONE-0000") is Plans.Problem)
    }

    @Test fun onlyAsManyPhonesAsThePlanAllows() {
        signIn("amy"); code("CINE-AAAA-0001", "basic", 30); use("CINE-AAAA-0001"); assertEquals(Plan.BASIC, PremiumState.plan)
        newPhone("phone-two", "amy"); assertNotNull(Plans.owned); assertFalse(Plans.isHere(c)); assertEquals(Plan.FREE, PremiumState.plan)
        runBlocking { assertNull(Plans.useHere(c)) }; assertEquals(Plan.BASIC, PremiumState.plan)
        // kept by the next save, and gone from the first phone
        runBlocking { assertTrue(Account.sync(c)) }; assertEquals(Plan.BASIC, PremiumState.plan)
        Account.resetForTest(c); net(); phone("phone-one"); signIn("amy"); assertEquals(Plan.FREE, PremiumState.plan)
    }

    @Test fun oldPhoneCodeMovesIntoTheAccount() {
        // used without an account ten days ago, as the old app wrote it
        val key = Account.phoneKey(c); val at = java.time.Instant.now().minusSeconds(864_000).truncatedTo(java.time.temporal.ChronoUnit.MILLIS).toString(); val t = JSONObject().put("timestampValue", at)
        val days = JSONObject().put("integerValue", "30")
        admin("codes/CINE-OLDD-0001", JSONObject().put("days", days).put("used", JSONObject().put("booleanValue", true)).put("usedBy", str("anon")).put("usedDevice", str(key)).put("usedAt", t))
        admin("premium/anon", JSONObject().put("code", str("CINE-OLDD-0001")).put("days", days).put("device", str(key)).put("start", t))
        val until = System.currentTimeMillis() + 20 * 86_400_000L
        c.getSharedPreferences("cinedor_cloud", 0).edit().putLong("premium_until", until).putString("premium_code", "CINE-OLDD-0001").commit()
        Plans.show(c); assertEquals(Plan.PRO, PremiumState.plan)
        signIn("amy"); assertEquals(Plan.PRO, Plans.owned!!.plan); assertEquals(20, Plans.owned!!.daysLeft); assertTrue(Plans.isHere(c))
        runBlocking { Account.signOut(c, false) }; assertEquals("It went with the account", Plan.FREE, PremiumState.plan)
        signIn("bob"); assertEquals(Plan.FREE, PremiumState.plan); assertTrue(use("CINE-OLDD-0001") is Plans.Problem)
    }

    /** What a changed app could try, straight at the rules. */
    @Test fun rulesRefuseCheating() {
        code("CINE-AAAA-0001", "basic", 30); code("CINE-AAAA-0002", null, 30); code("CINE-AAAA-0003", "pro", 30)
        val key = "k".repeat(32)
        fun write(uid: String, provider: String, id: String, plan: String?, account: Boolean?, days: Int = 30, start: String? = null): Boolean {
            val at = JSONObject().put("fieldPath", "usedAt").put("setToServerValue", "REQUEST_TIME")
            val p = JSONObject().put("code", str(id)).put("days", JSONObject().put("integerValue", "$days")).put("device", str(key))
            if (plan != null) p.put("plan", str(plan)); if (account != null) p.put("account", JSONObject().put("booleanValue", account))
            if (start != null) p.put("start", JSONObject().put("timestampValue", start))
            val a = Account.put("codes/$id", JSONObject().put("used", JSONObject().put("booleanValue", true)).put("usedBy", str(uid)).put("usedDevice", str(key)), listOf("used", "usedBy", "usedDevice")).put("updateTransforms", JSONArray().put(at))
            val b = Account.put("premium/$uid", p); if (start == null) b.put("updateTransforms", JSONArray().put(JSONObject().put("fieldPath", "start").put("setToServerValue", "REQUEST_TIME")))
            return send("POST", "$docs:commit", JSONObject().put("writes", JSONArray().put(a).put(b)), jwt(uid, provider)).ok
        }
        assertFalse("better plan than the code", write("eve", "password", "CINE-AAAA-0001", "lifetime", true))
        assertFalse("no plan on a Basic code would be Pro", write("eve", "password", "CINE-AAAA-0001", null, true))
        assertFalse("more days", write("eve", "password", "CINE-AAAA-0001", "basic", true, days = 300))
        assertFalse("starts later without a plan", write("eve", "password", "CINE-AAAA-0001", "basic", true, start = "2030-01-01T00:00:00Z"))
        assertFalse("an account hiding that it is one", write("eve", "password", "CINE-AAAA-0001", "basic", null))
        assertFalse("a phone pretending to be an account", write("anon", "anonymous", "CINE-AAAA-0001", "basic", true))
        assertTrue("the old app still works", write("anon", "anonymous", "CINE-AAAA-0002", null, null))
        assertTrue(write("eve", "password", "CINE-AAAA-0003", "pro", true))
        assertFalse("starts later than the old plan ends", write("eve", "password", "CINE-AAAA-0001", "basic", true, start = "2030-01-01T00:00:00Z"))
        assertFalse(send("GET", "$docs/premium/eve", null, jwt("bob", "password")).ok)
    }
}
