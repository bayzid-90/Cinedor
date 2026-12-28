package com.example

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.UserPreferences
import com.example.data.model.ContentLanguage
import com.example.data.remote.SmartDns
import com.example.ui.components.*
import com.example.ui.screens.SettingsScreen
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
class SettingsPagesTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val ctx get() = ApplicationProvider.getApplicationContext<android.content.Context>()
    private var left = 0; private var cleared = 0; private val langs = mutableListOf<ContentLanguage>()
    private fun show(wide: List<String> = emptyList(), tall: List<String> = emptyList()) = rule.setContent {
        CinePulseTheme { SettingsScreen(UserPreferences(), { left++ }, { langs += it }, {}, { cleared++ }, wide = wide, tall = tall) }
    }
    private fun open(row: String) {
        val end = rule.onAllNodesWithTag("open_$row")
        (if (end.fetchSemanticsNodes().isEmpty()) rule.onNodeWithText(row) else end[0]).performScrollTo().performClick(); rule.waitForIdle()
    }
    private fun back() { rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }; rule.waitForIdle() }
    @Before @After fun clean() { AppSettings.load(ctx); AppSettings.reset(ctx); AppSettings.setDns(ctx, SmartDns.Mode.AUTO); NetSpeed.lastDown = 0 }

    @Test fun everyRowOpensAndBackReturns() {
        show()
        mapOf("Theme" to "Theme 6 of 12", "Video player" to "Double tap jumps 10 seconds", "Subtitles" to "Dark background", "Internet and DNS" to "Run speed test",
            "Downloads" to "Download on Wi-Fi only", "Language" to "Hindi · हिन्दी", "Privacy and 18+ PIN" to "Clear image cache").forEach { (row, inside) ->
            open(row); rule.onNodeWithText(inside).assertExists()
            back(); rule.onNodeWithText("Reset settings").assertExists()
        }
        assertEquals("Back inside a page must not leave Settings", 0, left)
        back(); assertEquals(1, left)
    }

    @Test fun onlyTheRightEndOpens() {
        show(); rule.onNodeWithTag("palette").assertHasNoClickAction().performClick(); rule.waitForIdle(); rule.onNodeWithText("Reset settings").assertExists()
        rule.onNodeWithTag("film_card").performClick(); rule.onNodeWithText("Settings").performClick(); rule.onNodeWithText("Rose theme", substring = true, useUnmergedTree = true).let { if (it.isThere()) it.performClick() }
        for (row in listOf("Theme", "Video player", "Subtitles", "Internet and DNS", "Downloads", "Language", "Privacy and 18+ PIN", "App guide")) {
            val name = rule.onNodeWithText(row).performScrollTo(); name.assertHasNoClickAction()
            // The name, and the empty part next to the value.
            name.performClick(); name.performTouchInput { click(centerRight) }; rule.waitForIdle(); rule.onNodeWithText("Reset settings").assertExists()
            val end = rule.onNodeWithTag("open_$row").assertHasClickAction().getUnclippedBoundsInRoot(); assertTrue("$row $end", end.right - end.left >= 48.dp && end.bottom - end.top >= 48.dp)
        }
        rule.onNodeWithTag("open_Theme").performScrollTo().performClick(); rule.onNodeWithText("Theme 6 of 12").assertExists()
    }
    private fun SemanticsNodeInteraction.isThere() = runCatching { fetchSemanticsNode() }.isSuccess

    @Test fun themeChangesWholeAppAndResetPutsItBack() {
        show(); open("Theme")
        CinedorPalettes.forEachIndexed { i, p -> rule.onNodeWithTag("theme_$i").performClick(); rule.waitForIdle(); assertEquals(p, ThemeState.current); rule.onNodeWithTag("theme_name").assertTextEquals(p.name) }
        rule.onNodeWithTag("theme_3").performClick()
        rule.onNodeWithText("Winter snow").performScrollTo().performClick(); assertFalse(AppSettings.snowOn)
        rule.onNodeWithContentDescription("Back").performClick()
        rule.onNodeWithText("Sunset theme").assertExists()
        open("Reset settings"); assertEquals(3, AppSettings.themeIndex)
        rule.onNodeWithText("Reset").performClick(); rule.waitForIdle()
        assertEquals(DEFAULT_THEME_INDEX, AppSettings.themeIndex); assertTrue(AppSettings.snowOn)
    }

    @Test fun playerOptions() {
        show(); open("Video player")
        rule.onNodeWithContentDescription("Longer skip").performClick(); assertEquals(15, AppSettings.doubleTapSkipSec)
        rule.onNodeWithTag("skip_3").performClick(); assertEquals(30, AppSettings.doubleTapSkipSec)
        rule.onNodeWithContentDescription("Longer skip").assertIsNotEnabled()
        rule.onNodeWithTag("slider_skip").performTouchInput { swipe(androidx.compose.ui.geometry.Offset(width - 60f, 40f), androidx.compose.ui.geometry.Offset(10f, 40f), 300) }
        rule.waitForIdle(); assertEquals(5, AppSettings.doubleTapSkipSec)
        rule.onNodeWithContentDescription("Shorter skip").assertIsNotEnabled()
        rule.onNodeWithText("Hold for 2× speed").performScrollTo().performClick(); assertFalse(AppSettings.holdFor2x)
        rule.onNodeWithText("Mini player and PiP").performScrollTo().performClick(); assertFalse(AppSettings.pipEnabled)
        rule.onNodeWithText("Quick access notification").performScrollTo().assertIsDisplayed()
        back(); rule.onNodeWithText("Skip 5s").assertExists()
    }

    @Test fun subtitlePreviewFollows() {
        show(); open("Subtitles")
        fun box() = rule.onNodeWithTag("sub_preview").getBoundsInRoot()
        val a = box()
        rule.onNodeWithTag("size_3").performScrollTo().performClick(); rule.waitForIdle(); assertEquals(3, AppSettings.subtitleSize)
        val b = box(); assertTrue("$a $b", b.right - b.left > a.right - a.left)
        val card = rule.onNodeWithTag("film_card").getBoundsInRoot(); assertTrue("XL must fit: $b in $card", b.left >= card.left && b.right <= card.right)
        rule.onNodeWithTag("pos_3").performScrollTo().performClick(); rule.waitForIdle(); assertEquals(3, AppSettings.subtitlePosition)
        val c = box(); val card2 = rule.onNodeWithTag("film_card").getBoundsInRoot()
        assertTrue(c.top - card2.top < b.top - card.top); assertTrue("Top must stay on the picture", c.top >= card2.top)
        rule.onNodeWithText("Dark background").performScrollTo().performClick(); assertFalse(AppSettings.subtitleBackground)
    }

    @Test fun netDownloadsLanguagePrivacy() {
        show()
        open("Internet and DNS"); open("Google 8.8.8.8"); assertEquals(SmartDns.Mode.GOOGLE, AppSettings.dnsMode); back()
        rule.runOnIdle { NetSpeed.lastDown = 5_325_000 }; rule.onNodeWithText("42.6 Mbps").assertExists()
        open("Downloads"); open("Download on Wi-Fi only"); assertTrue(AppSettings.wifiOnlyDownloads); back()
        open("Language"); open("Bengali · বাংলা"); assertEquals(listOf(ContentLanguage.BN), langs); back()
        open("Privacy and 18+ PIN"); rule.onNodeWithText("Change 18+ PIN").assertDoesNotExist()
        open("Clear watch history"); assertEquals(0, cleared); rule.onNodeWithText("Clear").performClick(); assertEquals(1, cleared)
        open("Clear image cache"); rule.onNodeWithText("Cancel").performClick()
    }

    @Test @Config(qualifiers = "w320dp-h568dp-xhdpi") fun smallPhone() {
        show(); open("Theme"); rule.onNodeWithTag("theme_11").performScrollTo().performClick(); assertEquals(11, AppSettings.themeIndex)
        rule.onNodeWithText("Winter snow").performScrollTo().assertIsDisplayed(); back()
        open("Subtitles"); rule.onNodeWithTag("size_3").performScrollTo().performClick(); rule.waitForIdle()
        val b = rule.onNodeWithTag("sub_preview").getBoundsInRoot(); val c = rule.onNodeWithTag("film_card").getBoundsInRoot()
        assertTrue("$b $c", b.left >= c.left && b.right <= c.right)
    }

    @Test fun clockStaysReadable() {
        fun dark() = rule.runOnIdle { val w = rule.activity.window; androidx.core.view.WindowCompat.getInsetsController(w, w.decorView).isAppearanceLightStatusBars }
        show(); rule.waitForIdle(); assertTrue(dark())
        open("Theme"); assertFalse(dark())
        rule.onNodeWithTag("theme_11").performClick(); rule.waitForIdle(); assertFalse(dark())
        back(); assertTrue(dark())
        open("Theme"); rule.onNodeWithTag("theme_0").performClick(); back(); assertFalse(dark())
    }

    private val d = System.getenv("SETTINGS_ART").orEmpty()
    private fun photo(name: String, theme: Int, row: String?, down: Boolean = false) {
        val out = System.getenv("SCREENSHOT_DIR"); Assume.assumeTrue(d.isNotBlank() && out != null)
        AppSettings.setTheme(ctx, theme); NetSpeed.lastDown = 5_325_000
        show(listOf("file://$d/back.jpg"), listOf("file://$d/tall.jpg")); row?.let { open(it) }
        repeat(12) { Thread.sleep(60); org.robolectric.shadows.ShadowLooper.idleMainLooper(); rule.waitForIdle() }
        if (down) { rule.onRoot().performTouchInput { swipeUp() }; rule.waitForIdle() }
        rule.activityRule.scenario.onActivity { a -> val v = a.window.decorView; val b = android.graphics.Bitmap.createBitmap(v.width, v.height, android.graphics.Bitmap.Config.ARGB_8888); v.draw(android.graphics.Canvas(b)); File(out!!, name).outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 90, it) } }
    }
    @Test fun p1() = photo("s1.png", 3, null)
    @Test fun p2() = photo("s2.png", 3, "Theme")
    @Test fun p3() = photo("s3.png", 3, "Video player")
    @Test fun p4() = photo("s4.png", 3, "Subtitles")
    @Test fun p5() = photo("s5.png", 3, "Internet and DNS")
    @Test fun p6() = photo("s6.png", 3, "Language")
    @Test fun p7() = photo("s7.png", 5, null)
    @Test fun p8() = photo("s8.png", 5, "Theme")
    @Test fun p9() = photo("s9.png", 0, null)
}
