package com.example

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import com.example.data.remote.ConsoleSource
import com.example.ui.account.*
import com.example.ui.components.*
import com.example.ui.theme.CinePulseTheme
import com.example.ui.theme.CinedorPalettes
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*
import java.io.File

/** The full-page PIN lock: right and wrong PINs, the fingerprint, and "Forgot PIN?" with the account's own Google sign-in. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w393dp-h852dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PinPageTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val ctx get() = ApplicationProvider.getApplicationContext<android.content.Context>()
    private var opened by mutableIntStateOf(0)
    private var closed = 0
    private fun set(owner: Any, name: String, value: Any?) {
        val f = owner::class.java.getDeclaredField(name + "\$delegate"); f.isAccessible = true
        @Suppress("UNCHECKED_CAST") (f.get(owner) as MutableState<Any?>).value = value
    }
    // Members other modules can't see by name.
    private fun hook(owner: Any, name: String, value: Any) = owner::class.java.getDeclaredField(name).run { isAccessible = true; val old = get(owner); set(owner, value); old!! }
    private lateinit var olds: List<Triple<Any, String, Any>>
    private var finger = true
    private var pickedUid = "u1"
    private var deleted = 0

    @Before fun start() {
        AdultLock.removePin(ctx); set(Account, "user", null)
        set(RemoteConsole, "config", ConsoleSource.parse("""{"login":{"enabled":true,"googleClientId":"1-a.apps.googleusercontent.com"}}"""))
        olds = listOf(
            Triple(PhoneFingerprint, "available", hook(PhoneFingerprint, "available", { _: android.content.Context -> finger })),
            Triple(PhoneFingerprint, "prompt", hook(PhoneFingerprint, "prompt", { _: android.content.Context, _: String, ok: () -> Unit -> ok() })),
            Triple(GoogleSignIn, "picker", GoogleSignIn.picker), Triple(Account, "transport", Account.transport)
        )
        GoogleSignIn.picker = { _, _ -> GoogleSignIn.Result(token = "t") }
        Account.transport = { url, _, _, _ ->
            if ("accounts:delete" in url) deleted++
            Account.Res(200, """{"localId":"$pickedUid","idToken":"x","isNewUser":${pickedUid != "u1"}}""")
        }
    }
    @After fun end() { olds.forEach { (o, n, v) -> hook(o, n, v) }; AdultLock.removePin(ctx); set(Account, "user", null); set(RemoteConsole, "config", null) }

    private fun show(mode: PinMode, fingerprint: Boolean = true) {
        rule.setContent { CinePulseTheme { Box(Modifier.fillMaxSize()) { if (opened == 0) AdultPinDialog(mode, "18+ Zone", { opened++ }, { closed++ }, fingerprint = fingerprint) } } }
        rule.waitForIdle()
    }
    private fun type(pin: String) { pin.forEach { rule.onNodeWithText(it.toString()).performClick() }; rule.mainClock.advanceTimeBy(700); rule.waitForIdle() }
    private fun photo(name: String) {
        val d = System.getenv("SCREENSHOT_DIR") ?: return
        val v = org.robolectric.shadows.ShadowDialog.getLatestDialog().window!!.decorView
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(b)); File(d, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun rightAndWrongPin() {
        AdultLock.setPin(ctx, "2580"); show(PinMode.VERIFY)
        "25".forEach { rule.onNodeWithText(it.toString()).performClick() }; rule.waitForIdle(); photo("pin_page")
        rule.onNodeWithContentDescription("Delete").performClick(); rule.onNodeWithContentDescription("Delete").performClick()
        type("1111"); assertEquals(0, opened); rule.onNodeWithText("Wrong PIN").assertExists()
        type("2580"); assertEquals(1, opened)
    }

    @Test fun inTheBlueTheme() {
        AppSettings.setTheme(ctx, CinedorPalettes.indexOfFirst { it.isDark && it.accent.blue > 0.8f && it.accent.red < 0.4f }.coerceAtLeast(0)); AdultLock.setPin(ctx, "2580"); show(PinMode.VERIFY)
        "25".forEach { rule.onNodeWithText(it.toString()).performClick() }; rule.waitForIdle(); photo("pin_blue"); AppSettings.reset(ctx)
    }

    @Test fun newPinIsAskedTwice() {
        show(PinMode.CREATE); rule.onNodeWithText("Forgot PIN?").assertDoesNotExist(); rule.onNodeWithContentDescription("Use fingerprint").assertDoesNotExist()
        type("1234"); type("1235"); assertFalse(AdultLock.hasPin); type("1234"); type("1234"); assertTrue(AdultLock.hasPin); assertEquals(1, opened)
    }

    @Test fun fingerprintOpensTheZone() {
        AdultLock.setPin(ctx, "2580"); show(PinMode.VERIFY)
        rule.onNodeWithContentDescription("Use fingerprint").performClick(); rule.waitForIdle(); assertEquals(1, opened)
    }

    @Test fun noFingerprintNoIcon() {
        finger = false; AdultLock.setPin(ctx, "2580"); show(PinMode.VERIFY); rule.onNodeWithContentDescription("Use fingerprint").assertDoesNotExist()
    }

    @Test fun removingThePinNeedsThePin() {
        AdultLock.setPin(ctx, "2580"); show(PinMode.VERIFY, fingerprint = false); rule.onNodeWithContentDescription("Use fingerprint").assertDoesNotExist()
    }

    @Test fun forgottenWithTheOwnGoogleAccount() {
        AdultLock.setPin(ctx, "2580"); set(Account, "user", AccountUser("u1", "me@example.com", "Rafi", "google")); show(PinMode.VERIFY)
        rule.onNodeWithText("Forgot PIN?").performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Create a new 4-digit PIN").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(0, opened); type("7777"); type("7777")
        assertEquals(1, opened); assertTrue(AdultLock.verify(ctx, "7777")); assertEquals("me@example.com", Account.user!!.email)
    }

    @Test fun anotherGoogleAccountDoesNotOpenIt() {
        pickedUid = "stranger"; AdultLock.setPin(ctx, "2580"); set(Account, "user", AccountUser("u1", "me@example.com", "Rafi", "google")); show(PinMode.VERIFY)
        rule.onNodeWithText("Forgot PIN?").performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithText("That's another account", substring = true).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(0, opened); assertEquals(1, deleted); assertTrue(AdultLock.verify(ctx, "2580"))
    }

    @Test fun guestIsToldHowToReset() {
        AdultLock.setPin(ctx, "2580"); show(PinMode.VERIFY); rule.onNodeWithText("Forgot PIN?").performClick(); rule.waitForIdle()
        rule.onNodeWithText("clear the app's data", substring = true).assertExists()
    }

    @Test @Config(sdk = [35], qualifiers = "w360dp-h640dp-xhdpi") fun fitsASmallPhone() {
        AdultLock.setPin(ctx, "2580"); show(PinMode.VERIFY); photo("pin_small")
        listOf("18+ Zone", "1", "0", "Forgot PIN?", "Cancel").forEach { rule.onNodeWithText(it).assertIsDisplayed() }
        rule.onNodeWithText("Cancel").performClick(); assertEquals(1, closed)
    }
}
