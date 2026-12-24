package com.example

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import com.example.ui.components.WinterSnowOverlay
import com.example.ui.components.snowHeader
import com.example.ui.components.WinterSnow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w393dp-h852dp-xxhdpi")
class SnowPagesTest {
    @get:Rule
    val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    /** The newest top bar on screen counts; when its page closes, the one underneath counts again. */
    @Test
    fun topBarOfThePageOnScreenCounts() {
        WinterSnow.headers.clear()
        var second by mutableStateOf(false)
        rule.mainClock.autoAdvance = false
        rule.setContent {
            Box(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxWidth().height(100.dp).snowHeader())
                if (second) Box(Modifier.fillMaxWidth().height(60.dp).snowHeader())
                WinterSnowOverlay()
            }
        }
        fun heightDp() = rule.runOnIdle { (WinterSnow.header!!.size.height / rule.activity.resources.displayMetrics.density).toInt() }
        rule.mainClock.advanceTimeBy(100)
        assertEquals(100, heightDp())
        second = true
        rule.mainClock.advanceTimeBy(100)
        assertEquals(60, heightDp())
        second = false
        rule.mainClock.advanceTimeBy(100)
        assertEquals(100, heightDp())
        rule.onNodeWithTag("winter_snow").assertExists()
    }

    /** The Ai page has the snow too, and the Settings switch takes it away. */
    @Test
    fun aiPage() {
        val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        com.example.ui.components.AppSettings.setSnow(app, true)
        rule.mainClock.autoAdvance = false
        rule.setContent { com.example.ui.theme.CinePulseTheme { com.example.ui.components.CinedorAiScreen({}, { emptyList() }, {}) } }
        rule.mainClock.advanceTimeBy(200)
        rule.onNodeWithTag("winter_snow").assertExists()
        rule.runOnIdle { com.example.ui.components.AppSettings.setSnow(app, false) }
        rule.mainClock.advanceTimeBy(200)
        rule.onNodeWithTag("winter_snow").assertDoesNotExist()
        com.example.ui.components.AppSettings.setSnow(app, true)
    }

    /** A picture of the K-Drama page and a platform page with snow and ice. */
    @Test
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun pictures() {
        val dir = System.getenv("SCREENSHOT_DIR") ?: return
        val posters = System.getenv("POSTER_DIR") ?: return
        val names = listOf("Kalki", "Money Heist", "Squid Game", "Kantara", "Salaar", "King the Land")
        val items = (0 until 18).map { i ->
            com.example.data.model.MediaItem(id = "$i", title = names[i % 6], year = "2026", rating = "8.0",
                posterUrl = "file://$posters/p${i % 6}.png", backdropUrl = "file://$posters/p${i % 6}.png", source = "moviebox")
        }
        WinterSnow.headers.clear(); WinterSnow.clearCard()
        rule.mainClock.autoAdvance = false
        var page by mutableStateOf(0)
        rule.setContent {
            com.example.ui.theme.CinePulseTheme {
                Box(Modifier.fillMaxSize()) {
                    CompositionLocalProvider(com.example.ui.components.LocalPosterIce provides true) {
                        if (page == 0) com.example.ui.screens.CollectionHomeScreen(
                            com.example.data.model.ContentKind.KDRAMA, com.example.ui.viewmodel.UiState.Success(items),
                            emptyList(), emptySet(), {}, {}, {}, {}, {}, {})
                        else com.example.ui.screens.PlatformScreen("Netflix", { _, _ -> items }, {}, {}, {})
                    }
                    WinterSnowOverlay(plain = page == 1)
                }
            }
        }
        fun shot(name: String) {
            repeat(40) { rule.mainClock.advanceTimeBy(100); Thread.sleep(60); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle() }
            var bmp: android.graphics.Bitmap? = null
            rule.activityRule.scenario.onActivity { act ->
                val v = act.window.decorView
                val b = android.graphics.Bitmap.createBitmap(v.width, v.height, android.graphics.Bitmap.Config.ARGB_8888)
                v.draw(android.graphics.Canvas(b)); bmp = b
            }
            java.io.File(dir, name).outputStream().use { bmp!!.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        }
        shot("snow_kdrama.png")
        page = 1
        shot("snow_platform.png")
        page = 0
        shot("snow_kdrama.png")
    }
}
