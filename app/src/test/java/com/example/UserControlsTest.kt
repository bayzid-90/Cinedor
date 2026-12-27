package com.example

import android.content.Context
import android.provider.Settings
import androidx.compose.runtime.MutableState
import androidx.test.core.app.ApplicationProvider
import com.example.data.remote.ConsoleSource
import com.example.ui.account.Account
import com.example.ui.account.MyControls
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
class UserControlsTest {
    private val c get() = ApplicationProvider.getApplicationContext<Context>()
    private val host = System.getenv("FIRESTORE_EMULATOR_HOST")
    private val docs = Account.ROOT.replace("cinedor-60aac", "cinedor-controls") // its own database: tests run side by side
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
            else send(method, url.substringAfter("/v1/").replace("cinedor-60aac", "cinedor-controls"), body?.let { JSONObject(it.replace("cinedor-60aac", "cinedor-controls")) }, bearer!!)
        }
    }
    private fun signIn(uid: String) = runBlocking { who = uid; assertNull(Account.signIn(c, "$uid@x.com", "secret1")) }
    private fun newPhone(id: String, uid: String) { Account.resetForTest(c); net(); phone(id); signIn(uid) }
    private fun use(code: String, sure: Boolean = false) = runBlocking { Plans.redeem(c, code, sure) }

    private fun controls(uid: String, j: String) = admin("userControls/$uid", JSONObject().put("j", str(j)))
    private fun num(v: Long) = JSONObject().put("integerValue", "$v")
    private fun write(path: String, f: JSONObject, bearer: String, mask: Boolean = true): Account.Res {
        val u = JSONObject().put("update", JSONObject().put("name", "$docs/$path").put("fields", f)); if (mask) u.put("updateMask", JSONObject().put("fieldPaths", JSONArray(f.keys().asSequence().toList())))
        return send("POST", "$docs:commit", JSONObject().put("writes", JSONArray().put(u)), bearer)
    }
    private fun merge(path: String, f: JSONObject) { val r = write(path, f, "owner"); assertTrue(r.body, r.ok) }
    private val panel = """{"login":{"enabled":true,"email":true,"phones":2},"plans":{"enabled":true},"ads":{"enabled":true},"sections":{"shorts":true,"ai":false},"announcement":{"enabled":false}}"""

    @Test fun onlyThisUserAndUntilItEnds() {
        set(RemoteConsole, "rawJson", panel)
        val now = System.currentTimeMillis()
        controls("amy", """{"on":{"ads":{"v":false,"u":0},"s:shorts":{"v":false,"u":${now + 60_000}},"s:ai":{"v":true,"u":${now - 1}},"download":{"v":false,"u":0},"cast":{"v":false,"u":0}},"num":{"quality":{"v":720,"u":0},"downloads":{"v":3,"u":0}},"msg":{"id":"7","title":"Hello","text":"Only you"}}""")
        signIn("bob"); assertNull(MyControls.mine); assertTrue(MyControls.on("download"))
        Account.resetForTest(c); net(); signIn("amy")
        assertEquals(720, com.example.ui.components.PremiumAccess.maxQuality); assertEquals(3, MyControls.downloads)
        assertFalse(MyControls.on("download")); assertFalse(MyControls.on("cast")); assertTrue(MyControls.on("mini"))
        val cfg = RemoteConsole.config!!
        assertFalse(cfg.ads.enabled); assertEquals("Hello", cfg.announcement!!.title); assertTrue(cfg.announcement!!.enabled); assertEquals("me-7", cfg.announcement!!.id)
        assertEquals(false, cfg.sections["shorts"]); assertEquals("ended: like everybody", false, cfg.sections["ai"])
        // closed once = gone, also after a restart; and it all works without internet
        RemoteConsole.markShown(c, "announcement", cfg.announcement!!); MyControls.load(c); RemoteConsole.again()
        assertFalse(RemoteConsole.config!!.announcement!!.enabled); assertEquals(720, MyControls.maxQuality)
        // Firebase does not answer: nothing changes. Signed out: everything as before.
        MyControls.take(c, "amy", 403, ""); assertEquals(720, MyControls.maxQuality)
        runBlocking { Account.signOut(c, false) }; assertNull(MyControls.mine); assertTrue(RemoteConsole.config!!.ads.enabled)
    }

    @Test fun nobodyCanGiveThemselvesControls() {
        signIn("amy"); controls("amy", "{}")
        val f = JSONObject().put("j", str("{}")); val me = jwt("amy", "password")
        assertFalse(write("userControls/amy", f, me).code == 200)
        assertTrue(send("GET", "$docs/userControls/amy", null, jwt("amy", "password")).ok); assertFalse(send("GET", "$docs/userControls/amy", null, jwt("bob", "password")).ok)
        for (p in listOf("adminLog/x", "adminNotes/amy")) { assertFalse(send("GET", "$docs/$p", null, jwt("amy", "password")).ok); assertFalse(write(p, f, me).code == 200) }
    }

    @Test fun blockForSomeDaysAndPlanFromTheAdmin() {
        signIn("amy")
        merge("users/amy", JSONObject().put("blocked", JSONObject().put("booleanValue", true)).put("blockedUntil", num(System.currentTimeMillis() - 1000)))
        assertEquals(200, write("users/amy", JSONObject().put("name", str("X")), jwt("amy", "password")).code)
        assertTrue("The block is over", runBlocking { Account.sync(c) }); assertNotNull(Account.user)
        merge("users/amy", JSONObject().put("blockedUntil", num(System.currentTimeMillis() + 86_400_000L)))
        assertEquals(403, write("users/amy", JSONObject().put("name", str("X")), jwt("amy", "password")).code)
        runBlocking { Account.sync(c) }; assertNull("Blocked now", Account.user)
        merge("users/amy", JSONObject().put("blocked", JSONObject().put("booleanValue", false)))
        // As the Admin app writes a plan that no code was used for
        val start = java.time.Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS).toString()
        admin("premium/amy", JSONObject().put("code", str("ADMIN")).put("plan", str("pro")).put("days", num(7)).put("device", str("")).put("account", JSONObject().put("booleanValue", true)).put("start", JSONObject().put("timestampValue", start)))
        signIn("amy"); assertEquals(Plan.PRO, PremiumState.plan); assertEquals(7, Plans.owned!!.daysLeft)
        code("CINE-AAAA-0001", "pro", 30); val r = use("CINE-AAAA-0001"); assertTrue(r.text, r is Plans.Done); assertEquals(37, Plans.owned!!.daysLeft)
        merge("premium/amy", JSONObject().put("days", num(0)).put("start", JSONObject().put("timestampValue", start))); runBlocking { Account.sync(c) }; assertEquals("Stopped by the admin", Plan.FREE, PremiumState.plan)
    }
}
