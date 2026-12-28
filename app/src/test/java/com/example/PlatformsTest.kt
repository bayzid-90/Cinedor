package com.example

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import com.example.data.model.MediaItem
import com.example.data.remote.CinePulseJsonParser
import com.example.ui.screens.HomePlatforms
import com.example.ui.screens.OTT_PLATFORMS
import com.example.ui.screens.PlatformScreen
import com.example.ui.theme.CinePulseTheme
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w393dp-h852dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlatformsTest {
    @get:Rule
    val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private fun shot(name: String) {
        val dir = System.getenv("SCREENSHOT_DIR") ?: return
        Thread.sleep(1200)
        rule.waitForIdle()
        var bmp: Bitmap? = null
        rule.activityRule.scenario.onActivity { act ->
            val v = act.window.decorView
            val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
            v.draw(Canvas(b)); bmp = b
        }
        File(dir, name).outputStream().use { bmp!!.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** The server's real first Netflix page when it was saved, else made-up titles. */
    private fun titles(): List<MediaItem> {
        val saved = System.getenv("PLATFORM_JSON")?.let { File(it) }?.takeIf { it.exists() }
        val list = saved?.let { CinePulseJsonParser.parseMediaList(it.readText(), true, "moviebox") }
            ?: (1..30).map { MediaItem(id = "t$it", title = "Title $it", posterUrl = "") }
        val posters = System.getenv("POSTER_DIR")
        return if (posters == null) list else list.mapIndexed { i, m -> m.copy(posterUrl = "file://$posters/p${i % 6}.png") }
    }

    @Test
    fun homeRowOpensAPlatformAndAll() {
        val opened = mutableListOf<String>()
        rule.setContent { CinePulseTheme { Box(Modifier.fillMaxSize().background(Color(0xFF201D42)).padding(top = 40.dp)) { HomePlatforms { opened += it } } } }
        shot("platform_row.png")
        rule.onNodeWithTag("platform_Netflix").performClick()
        rule.onNodeWithText("See all", substring = true).performClick()
        rule.onNodeWithTag("home_platforms").performScrollToNode(hasTestTag("platform_Showmax"))
        rule.onNodeWithTag("platform_Showmax").performClick()
        assertEquals(listOf("Netflix", "", "Showmax"), opened)
    }

    /** The number on a circle is the real length of its list; a failed or cut off count changes nothing. */
    @Test
    fun countsAreReadToTheEndAndKept() {
        com.example.ui.screens.PlatformCounts.forget(); val c = rule.activity; val counts = com.example.ui.screens.PlatformCounts; var asked = 0
        fun list(n: Int, page: Int) = if (page > 3) emptyList() else (0 until n / 3).map { MediaItem(id = "$page-$it", title = "T", posterUrl = "") }
        val day = 24 * 3600_000L; val t = 1_800_000_000_000L
        fun go(at: Long) = kotlinx.coroutines.runBlocking { counts.refresh(c, at, 0, { asked++; if ("2336" in it) error("offline") else 1500 }) { k, p -> asked++; when (k) { "Netflix" -> list(930, p); "Disney" -> list(9, p); "Hulu" -> error("offline"); else -> list(900, p) } } }
        rule.setContent { CinePulseTheme { HomePlatforms { } } }
        fun shown(k: String, n: Int) { rule.waitForIdle(); rule.onNodeWithTag("home_platforms").performScrollToNode(hasTestTag("platform_$k")); rule.onNodeWithTag("platform_count_$k", true).assertTextEquals(n.toString()) }
        shown("Netflix", 917)
        go(t); shown("Netflix", 930); shown("JioHotstar", 6971); shown("SonyLiv", 1500); shown("Disney", 335); shown("Hulu", 240)
        asked = 0; go(t + day); assertTrue("Only what is missing is asked again: $asked", asked in 1..8)
        counts.forget(); go(t + day); shown("Netflix", 930); asked = 0; go(t + 4 * day); assertTrue("$asked", asked > 30)
        counts.forget()
    }

    @Test
    fun allListThenOnePlatformAndOlderPages() {
        val asked = mutableListOf<Pair<String, Int>>()
        var key by mutableStateOf("")
        var backs = 0
        val first = titles()
        assertTrue(first.size >= 12)
        rule.setContent {
            CinePulseTheme {
                PlatformScreen(key, { k, p -> asked += k to p; if (p == 1) first else first + MediaItem(id = "old", title = "Old One", posterUrl = "") },
                    onPick = { key = it }, onOpenMedia = {}, onBack = { backs++ })
            }
        }
        assertEquals(19, OTT_PLATFORMS.size)
        OTT_PLATFORMS.forEach {
            rule.onNodeWithTag("platform_grid").performScrollToNode(hasTestTag("platform_${it.key}"))
            rule.onNodeWithTag("platform_${it.key}").assertExists()
        }
        rule.onNodeWithTag("platform_grid").performScrollToNode(hasTestTag("platform_Netflix"))
        shot("platform_all.png")
        rule.onNodeWithTag("platform_Netflix").performClick()
        rule.waitForIdle()
        shot("platform_netflix.png")
        rule.onNodeWithTag("platform_titles").performScrollToNode(hasText("Old One"))
        rule.waitForIdle()
        // Page 2 brought one new title; page 3 brought none, so it stops there.
        rule.onNodeWithTag("platform_titles").performScrollToNode(hasText("Old One"))
        rule.waitForIdle()
        assertEquals(listOf("Netflix" to 1, "Netflix" to 2, "Netflix" to 3), asked)
        rule.onNodeWithTag("platform_back").performClick()
        assertEquals(1, backs)
    }

    @Test
    fun aFailedLoadCanBeTriedAgain() {
        var tries = 0
        rule.setContent {
            CinePulseTheme {
                PlatformScreen("Hoichoi", { _, _ -> if (tries++ == 0) error("offline") else listOf(MediaItem(id = "a", title = "Came Back", posterUrl = "")) },
                    onPick = {}, onOpenMedia = {}, onBack = {})
            }
        }
        rule.onNodeWithTag("platform_retry").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Came Back").assertExists()
    }

    @Test
    fun aTmdbTitleOpensOnlyTheSameTitle() {
        val json = """{"results":[{"id":7,"title":"Dark","original_title":"Dark","release_date":"2024-03-01","poster_path":"/a.jpg","vote_average":7.1},{"id":8,"title":"No Poster"}]}"""
        val wanted = com.example.data.remote.TmdbPlatforms.parse(json, "movie").single()
        assertEquals("tmdb_pf_movie_7", wanted.id)
        fun found(title: String, year: String) = MediaItem(id = title + year, title = title, posterUrl = "", year = year)
        val match = { list: List<MediaItem> -> com.example.data.remote.TmdbPlatforms.match(wanted, wanted.title, list)?.id }
        assertEquals(null, match(listOf(found("Dark Knight", "2024"), found("Dark", "1998"))))
        assertEquals("Dark [Hindi]2025", match(listOf(found("Dark Knight", "2024"), found("Dark [Hindi]", "2025"))))
    }
}
