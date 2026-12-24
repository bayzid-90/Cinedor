package com.example

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.example.data.model.*
import com.example.ui.components.*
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
class AiPageTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private val d = System.getenv("POSTER_DIR").orEmpty()
    private fun film(i: Int, t: String, y: String, series: Boolean = false) = MediaItem(id = "$i", title = t, year = y, posterUrl = "file://$d/p$i.png", source = "moviebox",
        mediaType = if (series) MediaCategoryType.SERIES else MediaCategoryType.MOVIE)
    private fun talk() {
        chatHistory.add(AiMessage(true, "প্রভাস আছে, ভবিষ্যতের কাশী শহর দেখায়, এটা কোন মুভি?"))
        chatHistory.add(AiMessage(false, "এটা Kalki 2898 AD। প্রভাসের সাথে আছেন অমিতাভ বচ্চন আর দীপিকা।", listOf(film(0, "Kalki 2898 AD", "2024"), film(4, "Salaar", "2023"), film(1, "Money Heist", "2017", true))))
    }
    @Before @After fun clean() { chatHistory.clear(); CinedorAi.isOpen = false; ThemeState.current = CinedorPalettes[0] }

    @Test fun pageWorks() {
        AppSettings.setSnow(androidx.test.core.app.ApplicationProvider.getApplicationContext(), false)
        val opened = mutableListOf<String>(); var back = 0
        rule.setContent { CinePulseTheme { CinedorAiScreen({ back++ }, { emptyList() }, { opened += it.title }) } }
        rule.waitForIdle()
        rule.onNodeWithTag("ai_logo").assertIsDisplayed()
        rule.onNodeWithContentDescription("New chat").assertDoesNotExist()
        // The one round button: a mic, then send once something is written.
        rule.onNodeWithContentDescription("Speak").assertIsDisplayed()
        rule.onNodeWithTag("ai_input").performTextInput("kalki")
        rule.onNodeWithContentDescription("Send").assertIsDisplayed(); rule.onNodeWithContentDescription("Speak").assertDoesNotExist()
        rule.onNodeWithTag("ai_input").performTextClearance(); rule.onNodeWithContentDescription("Speak").assertIsDisplayed()
        val low = rule.onNodeWithTag("ai_input").getBoundsInRoot()
        rule.onNodeWithTag("ai_input").performTextInput("অনেক লম্বা গল্প ".repeat(12)); rule.waitForIdle()
        val tall = rule.onNodeWithTag("ai_input").getBoundsInRoot()
        assertTrue("$low $tall", tall.bottom - tall.top > low.bottom - low.top); assertEquals(low.bottom.value, tall.bottom.value, 1f)
        rule.onNodeWithTag("ai_input").performTextClearance()

        rule.runOnIdle { talk() }; rule.waitForIdle()
        rule.onNodeWithTag("ai_logo").assertDoesNotExist()
        rule.onNodeWithTag("ai_best").performClick(); rule.onNodeWithText("Salaar").performClick()
        assertEquals(listOf("Kalki 2898 AD", "Salaar"), opened)
        rule.onNodeWithText("2017 · Series").assertExists()
        rule.onNodeWithContentDescription("New chat").performClick(); rule.waitForIdle()
        rule.onNodeWithTag("ai_logo").assertIsDisplayed(); assertTrue(chatHistory.isEmpty())
        rule.onNodeWithContentDescription("Back").performClick(); assertEquals(1, back)
    }

    private fun photo(name: String, theme: Int, chat: Boolean) {
        val out = System.getenv("SCREENSHOT_DIR"); Assume.assumeTrue(d.isNotBlank() && out != null)
        AppSettings.setSnow(androidx.test.core.app.ApplicationProvider.getApplicationContext(), true)
        ThemeState.current = CinedorPalettes[theme]; rule.mainClock.autoAdvance = false; if (chat) talk()
        rule.setContent { CinePulseTheme { CinedorAiScreen({}, { emptyList() }, {}) } }
        repeat(18) { rule.mainClock.advanceTimeBy(200); Thread.sleep(50); org.robolectric.shadows.ShadowLooper.idleMainLooper() }
        rule.activityRule.scenario.onActivity { a -> val v = a.window.decorView; val b = android.graphics.Bitmap.createBitmap(v.width, v.height, android.graphics.Bitmap.Config.ARGB_8888); v.draw(android.graphics.Canvas(b)); File(out!!, name).outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 90, it) } }
    }
    @Test fun photoEmpty() = photo("r1.png", 0, false)
    @Test fun photoChat() = photo("r2.png", 0, true)
    @Test fun photoBlue() = photo("r3.png", 1, true)
}
