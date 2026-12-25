package com.example

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.MutableState
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import com.example.data.remote.ConsoleSource
import com.example.ui.account.*
import com.example.ui.components.RemoteConsole
import com.example.ui.theme.CinePulseTheme
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*
import java.io.File

/** The sign-in page at the start: asks once, "Continue as Guest" ends it, never in the way of a link. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w393dp-h852dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LoginGateTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val ctx get() = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val on = """{"login":{"enabled":true,"googleClientId":"1-a.apps.googleusercontent.com"}}"""
    private fun set(owner: Any, name: String, value: Any?) {
        val f = owner::class.java.getDeclaredField(name + "\$delegate"); f.isAccessible = true
        @Suppress("UNCHECKED_CAST") (f.get(owner) as MutableState<Any?>).value = value
    }
    private fun admin(json: String) = set(RemoteConsole, "config", ConsoleSource.parse(json))
    private fun appStarts(link: Boolean = false) { LoginGate.start(link); runBlocking { LoginGate.decide(ctx) } }

    @Before @After fun clean() {
        ctx.getSharedPreferences("cinedor_login_gate", 0).edit().clear().commit(); set(Account, "user", null); admin("{}"); LoginGate.start(false)
    }
    private fun show() {
        val art = System.getenv("POSTER_DIR")?.let { d -> File(d).listFiles()!!.filter { it.name.matches(Regex("p[0-5]\\.(png|jpg)")) }.distinctBy { it.nameWithoutExtension }.map { "file://${it.path}" } }.orEmpty()
        rule.setContent { CinePulseTheme { Box(Modifier.fillMaxSize()) { LoginGateHost(art) } } }; rule.waitForIdle()
    }

    @Test fun guestIsAskedOnlyOnce() {
        admin(on); appStarts(); assertTrue(LoginGate.open); show()
        rule.onNodeWithTag("google_button").assertExists(); rule.onNodeWithTag("email_button").assertExists()
        System.getenv("SCREENSHOT_DIR")?.let { d ->
            repeat(8) { Thread.sleep(250); rule.waitForIdle() }
            rule.activityRule.scenario.onActivity { a -> val v = a.window.decorView; val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(b)); File(d, "login_gate.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        }
        rule.onNodeWithTag("guest").performClick(); rule.waitForIdle()
        assertFalse(LoginGate.open); rule.onNodeWithTag("google_button").assertDoesNotExist()
        appStarts(); assertFalse(LoginGate.open)
    }

    @Test fun signingInClosesIt() {
        admin(on); appStarts(); show()
        set(Account, "user", AccountUser("u1", "me@example.com", "Rafi", "email")); rule.waitForIdle()
        assertFalse(LoginGate.open); appStarts(); assertFalse(LoginGate.open)
    }

    @Test fun backOnlyClosesItForNow() {
        admin(on); appStarts(); show()
        rule.onNodeWithTag("email_button").performClick(); rule.waitForIdle()
        fun back() { rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }; rule.waitForIdle() }
        back(); rule.onNodeWithTag("guest").assertExists()
        back(); assertFalse(LoginGate.open); appStarts(); assertTrue(LoginGate.open)
    }

    @Test fun notWhenSwitchedOffOrOpenedByALink() {
        appStarts(); assertFalse(LoginGate.open)
        admin(on); appStarts(link = true); assertFalse(LoginGate.open)
        appStarts(); show(); admin("{}"); rule.waitForIdle(); assertFalse(LoginGate.open)
    }

    @Test fun withoutGoogleTheEmailButtonIsThere() {
        admin("""{"login":{"enabled":true}}"""); appStarts(); show()
        rule.onNodeWithTag("google_button").assertDoesNotExist(); rule.onNodeWithTag("email_button").assertExists(); rule.onNodeWithTag("guest").assertExists()
    }
}
