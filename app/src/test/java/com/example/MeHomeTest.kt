package com.example

import android.content.ClipboardManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.MutableState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.*
import com.example.data.remote.ConsoleSource
import com.example.ui.account.Account
import com.example.ui.account.AccountUser
import com.example.ui.components.*
import com.example.ui.screens.MeHubScreen
import com.example.ui.screens.continueFilm
import com.example.ui.screens.continueFilms
import com.example.ui.screens.mePictures
import com.example.ui.theme.*
import java.io.File
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w393dp-h852dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MeHomeTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val ctx get() = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val tabs = mutableListOf<String>(); private val resumed = mutableListOf<String>()
    private fun seen(id: String, title: String, at: Long, done: Float = 0.5f, pic: String = "") =
        WatchHistoryItem(id, id, title, pic, positionMs = (done * 1000).toLong(), durationMs = 1000, updatedAtMillis = at)
    private val films = listOf(seen("a", "Dune", 10), seen("b", "Avatar", 30), seen("c", "Finished film", 40, 0.99f))

    /** Both have a private setter: only the app itself changes them. */
    private fun set(owner: Any, name: String, value: Any?) {
        val f = owner::class.java.getDeclaredField(name + "\$delegate"); f.isAccessible = true
        @Suppress("UNCHECKED_CAST") (f.get(owner) as MutableState<Any?>).value = value
    }
    private fun user(u: AccountUser?) = set(Account, "user", u)
    private val rafi = AccountUser("u1", "me@example.com", "Rafi", "email", number = "104286")
    private fun admin(json: String) = set(RemoteConsole, "config", ConsoleSource.parse(json))

    @Before @After fun clean() {
        AppSettings.load(ctx); AppSettings.reset(ctx); admin("""{"plans":{"enabled":true}}"""); user(null); PremiumState.until = 0
        ctx.getSharedPreferences("cinedor_admin", 0).edit().clear().commit()
    }
    private fun show(history: List<WatchHistoryItem> = films, wide: List<String> = emptyList(), bar: Boolean = false) = rule.setContent {
        CinePulseTheme {
            Box(Modifier.fillMaxSize()) {
                MeHubScreen(UserPreferences(), emptyList(), history, {}, { resumed += it.title }, {}, {}, {}, {}, onOpenTab = { tabs += it }, wideArt = wide)
                if (bar) CinedorPremium3DNavBar(CinedorNavDestination.ME, null, {}, Modifier.align(Alignment.BottomCenter))
            }
        }
    }
    private fun tap(text: String) { rule.onNodeWithText(text).performScrollTo().performClick(); rule.waitForIdle() }
    private fun back() { rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }; rule.waitForIdle() }
    private fun home() = rule.onNodeWithTag("me_home")

    @Test fun everyDoorOpensAndComesBack() {
        show()
        mapOf("Watch history" to "Clear all", "Downloads" to null, "Feedback & help" to null, "About" to "Check for updates").forEach { (row, inside) ->
            tap(row); home().assertDoesNotExist(); inside?.let { rule.onNodeWithText(it).assertExists() }
            back(); home().assertExists()
        }
        // Settings opens from the gear on top only.
        rule.onNodeWithText("Settings").assertDoesNotExist()
        tap("Go Premium"); home().assertDoesNotExist(); back()
        tap("Explore"); tap("Shorts"); tap("My List"); assertEquals(listOf("explore", "shorts", "mylist"), tabs)
        rule.onNodeWithContentDescription("Open settings").performScrollTo().performClick(); rule.onNodeWithText("Reset settings").assertExists(); back()
        rule.onNodeWithContentDescription("Edit").performScrollTo().performClick(); rule.waitForIdle(); rule.onNodeWithText("Edit profile").assertExists()
    }

    @Test fun refreshOnMeAndItsPages() {
        show(); rule.waitForIdle()
        val scrolls = SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange)
        fun y() = rule.onAllNodes(scrolls).onLast().fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange].value()
        fun pull() { rule.onAllNodes(scrolls).onLast().performTouchInput { swipe(center.copy(y = height * 0.3f), center.copy(y = height * 0.9f), 400) }; rule.waitForIdle() }
        // The icon tapped again: up first.
        rule.onNodeWithText("About").performScrollTo(); assertTrue(y() > 40f)
        com.example.ui.components.TabTaps.again(); rule.waitForIdle(); assertEquals(0f, y(), 0f)
        pull(); home().assertExists()
        // A page inside Me stays open after a pull.
        for (row in listOf("Watch history", "Feedback & help")) { tap(row); home().assertDoesNotExist(); pull(); home().assertDoesNotExist(); back(); home().assertExists() }
        rule.onNodeWithContentDescription("Open settings").performScrollTo().performClick(); rule.waitForIdle(); pull(); rule.onNodeWithText("Reset settings").assertExists()
    }

    @Test fun continueTakesTheNewestUnfinishedFilm() {
        show(); rule.onAllNodesWithTag("me_continue_card").onFirst().performScrollTo().performClick(); rule.waitForIdle(); assertEquals(listOf("Avatar"), resumed)
        rule.onAllNodesWithTag("me_continue_card").assertCountEquals(2)
        assertNull(continueFilm(emptyList())); assertNull(continueFilm(listOf(films[2])))
    }

    /** Three cards beside each other, the rest by swiping or in Watch history; the cross removes, nothing else. */
    @Test fun threeSmallCards() {
        val gone = mutableListOf<String>()
        val six = (1..6).map { seen("h$it", "Film $it", it.toLong()) }
        rule.setContent { CinePulseTheme { MeHubScreen(UserPreferences(), emptyList(), six, {}, { resumed += it.title }, { gone += it }, {}, {}, {}, onOpenTab = {}) } }
        rule.onNodeWithTag("me_continue").performScrollTo(); rule.waitForIdle()
        val page = rule.onNodeWithTag("me_home").getUnclippedBoundsInRoot(); val cards = rule.onAllNodesWithTag("me_continue_card")
        (0..2).forEach { val b = cards[it].getUnclippedBoundsInRoot(); assertTrue("card $it is whole", b.left >= page.left && b.right <= page.right) }
        rule.onAllNodesWithTag("me_continue_remove").onFirst().performClick(); rule.waitForIdle(); assertEquals(listOf("h6"), gone); assertTrue(resumed.isEmpty())
        rule.onNodeWithTag("me_continue_all").performClick(); rule.waitForIdle(); home().assertDoesNotExist(); rule.onNodeWithText("Film 1").assertExists()
        assertEquals(10, continueFilms((1..15).map { seen("n$it", "N $it", it.toLong()) }).size)
    }

    @Test fun adminCanHideTheCards() { admin("""{"sections":{"continueWatching":false}}"""); show(); rule.onNodeWithTag("me_continue").assertDoesNotExist() }

    @Test fun adultNeverOnThePage() {
        val x = seen("x", "Hot xxx porn video", 99, pic = "https://x/adult.jpg")
        assertEquals("Avatar", continueFilm(films + x)!!.title)
        assertFalse(mePictures(films + x, emptyList(), listOf("w")).contains("https://x/adult.jpg"))
        assertEquals(listOf("w"), mePictures(listOf(x), emptyList(), listOf("w")))
    }

    @Test fun nobodyWatchedAnything() {
        show(emptyList()); rule.onNodeWithTag("me_continue").assertDoesNotExist(); rule.onNodeWithTag("me_sign_in").assertDoesNotExist()
        rule.onNodeWithText("0 watched, 0 in My List").assertExists()
    }

    @Test fun adminSwitchesHideThings() {
        admin("""{"sections":{"premium":false,"downloads":false,"adult":false,"ai":false,"feedback":false,"explore":false,"shorts":false,"music":false,"myList":false}}""")
        show()
        listOf("Go Premium", "Downloads", "18+ Zone", "Cinedor Ai", "Feedback & help", "Explore", "Shorts", "YouTube", "My List").forEach { rule.onNodeWithText(it).assertDoesNotExist() }
        listOf("Library", "Watch history", "About").forEach { rule.onNodeWithText(it).assertExists() }
        rule.onNodeWithContentDescription("Open settings").assertExists()
        rule.onNodeWithText("Cinedor Console").assertDoesNotExist()
        tap("Library"); home().assertDoesNotExist()
    }

    @Test fun consoleRowOnlyForTheAdmin() {
        ctx.getSharedPreferences("cinedor_admin", 0).edit().putBoolean("unlocked", true).commit()
        show(); rule.onNodeWithText("Cinedor Console").assertExists()
    }

    @Test fun adultAsksForPinAndAiSwitchWorks() {
        show(); tap("18+ Zone"); rule.onNodeWithText("Set 18+ PIN").assertExists(); home().assertExists()
        val was = AiBubbleState.hidden
        rule.onNodeWithTag("ai_bubble_switch").performScrollTo().performClick(); rule.waitForIdle()
        assertEquals(!was, AiBubbleState.hidden); home().assertExists()
        rule.onNodeWithTag("ai_bubble_switch").performClick()
    }

    @Test fun signInAndMember() {
        admin("""{"login":{"enabled":true,"email":true}}""")
        show(); rule.onNodeWithTag("me_sign_in").assertExists(); rule.onNodeWithText("Guest User").assertExists()
        rule.runOnIdle { user(rafi) }; rule.waitForIdle()
        rule.onNodeWithTag("me_sign_in").assertDoesNotExist(); rule.onNodeWithText("Rafi").assertExists()
        rule.onNodeWithText("CD 104 286").performClick()
        assertEquals("CD 104 286", (ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as ClipboardManager).primaryClip!!.getItemAt(0).text.toString())
        rule.onNodeWithContentDescription("Edit").performClick(); rule.waitForIdle(); rule.onAllNodesWithText("Account").onFirst().assertExists(); home().assertDoesNotExist()
    }

    @Test fun premiumSwitchedOff() { admin("""{"plans":{"enabled":false}}"""); show(); rule.onNodeWithTag("me_premium_banner").assertDoesNotExist() }

    @Test fun premiumActive() { PremiumState.until = Long.MAX_VALUE; show(); rule.onNodeWithText("Upgrade").assertDoesNotExist(); rule.onNodeWithText("View").assertExists() }

    @Test fun comesBackToTheSamePlaceAndClockFollows() {
        fun dark() = rule.runOnIdle { val w = rule.activity.window; androidx.core.view.WindowCompat.getInsetsController(w, w.decorView).isAppearanceLightStatusBars }
        AppSettings.setTheme(ctx, 11); show(); rule.waitForIdle(); assertFalse("White clock on the film", dark())
        rule.onNodeWithText("About").performScrollTo(); rule.waitForIdle(); rule.onRoot().performTouchInput { swipeUp() }; rule.waitForIdle()
        assertTrue("Dark clock on light glass", dark())
        val y = rule.onNodeWithText("About").getUnclippedBoundsInRoot().top
        tap("About"); assertTrue(dark()); back()
        assertEquals(y.value, rule.onNodeWithText("About").getUnclippedBoundsInRoot().top.value, 2f)
    }

    private fun photo(name: String, theme: Int, member: Boolean, down: Boolean = false, pic: String = "q3a", watched: Boolean = true) {
        val out = System.getenv("SCREENSHOT_DIR"); val d = System.getenv("ME_ART").orEmpty(); Assume.assumeTrue(d.isNotBlank() && out != null)
        AppSettings.setTheme(ctx, theme); admin("""{"login":{"enabled":true,"email":true}}"""); if (member) user(rafi)
        show(if (watched) listOf(seen("b", "Avatar", 30, pic = "file://$d/$pic.jpg")) else emptyList(), listOf("file://$d/f2.jpg"), bar = true)
        fun wait() = repeat(12) { Thread.sleep(60); org.robolectric.shadows.ShadowLooper.idleMainLooper(); rule.waitForIdle() }
        wait(); if (down) { repeat(3) { rule.onNodeWithTag("me_home").performTouchInput { swipeUp() } }; wait() }
        rule.activityRule.scenario.onActivity { a -> val v = a.window.decorView; val b = android.graphics.Bitmap.createBitmap(v.width, v.height, android.graphics.Bitmap.Config.ARGB_8888); v.draw(android.graphics.Canvas(b)); File(out!!, name).outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 90, it) } }
    }
    @Test fun p1() = photo("m1.png", 11, true)
    @Test fun p2() = photo("m2.png", 11, true, down = true)
    @Test fun p3() = photo("m3.png", 3, false)
    @Test fun p4() = photo("m4.png", 3, false, down = true)
    @Test fun p5() = photo("m5.png", 5, false, pic = "q2a")
    @Test fun p6() = photo("m6.png", 0, false, watched = false)
}
