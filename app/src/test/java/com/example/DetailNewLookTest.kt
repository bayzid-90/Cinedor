package com.example

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.*
import com.example.ui.screens.DetailPlayerScreen
import com.example.ui.theme.CinePulseTheme
import com.example.ui.theme.CinedorPalettes
import com.example.ui.theme.ThemeState
import com.example.ui.viewmodel.DetailUiState
import com.example.ui.viewmodel.UiState
import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A title's page under the player: folded cast, seasons that unfold, episode numbers, theme colours. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w393dp-h1100dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DetailNewLookTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private val played = ArrayList<Pair<Int, Int>>()
    private fun p(i: Int) = System.getenv("POSTER_DIR")?.let { "$it/$i.img" } ?: ""

    private fun open(series: Boolean, theme: Int = 0, name: String = "One Piece [Hindi]", rating: String = "8.3", inList: Boolean = false) {
        com.example.ui.components.AppSettings.setSnow(ApplicationProvider.getApplicationContext(), false)
        ThemeState.current = CinedorPalettes[theme]
        val item = if (series) MediaItem(id = "1", title = name, year = "2023", rating = rating, genres = listOf("Action", "Adventure", "Comedy"),
            posterUrl = p(8), backdropUrl = p(8), mediaType = MediaCategoryType.SERIES)
        else MediaItem(id = "2", title = "Kalki 2898 AD [Hindi]", year = "2024", rating = "7.6", genres = listOf("Action", "Sci-Fi"),
            posterUrl = System.getenv("POSTER_DIR")?.let { "$it/p0.png" } ?: "", backdropUrl = System.getenv("POSTER_DIR")?.let { "$it/p0.png" } ?: "")
        val names = listOf("Lucifer", "The Boys", "The Night Agent", "Money Heist", "Bridgerton", "Sex/Life", "Never Have I Ever", "Blood & Water")
        val detail = MediaDetail(item = item, durationText = if (series) "" else "2h 55m",
            synopsis = "In a seafaring world, a young pirate captain sets out with his crew to attain the title of Pirate King, and to discover the mythical treasure known as One Piece.",
            cast = listOf("Inaki Godoy" to "Luffy", "Emily Rudd" to "Nami", "Mackenyu" to "Zoro", "Morgan Davies" to "Koby", "Taz Skylar" to "Sanji", "Jacob Romero" to "Usopp")
                .mapIndexed { i, (n, r) -> CastMember("c$i", n, r) },
            seasons = if (series) (1..3).map { s -> SeasonInfo(s, "Season $s", (1..(8 + s)).map { EpisodeInfo(s, it, "Episode $it") }) }
                else listOf(SeasonInfo(1, "Season 1", listOf(EpisodeInfo(1, 1, "Movie")))),
            related = listOf(0, 1, 2, 3, 4, 6).map { i -> MediaItem(id = "r$i", title = names[i], mediaType = if (series) MediaCategoryType.SERIES else MediaCategoryType.MOVIE, posterUrl = p(i), year = "202${i % 5}", rating = "7.${i + 1}") })
        rule.setContent { CinePulseTheme { DetailPlayerScreen(
            state = DetailUiState(selectedItem = item, detailState = UiState.Success(detail), isStreamLoading = false, streamError = "Preview", selectedSeason = 1, selectedEpisode = 1),
            isInWatchlist = inList, onBack = {}, onToggleWatchlist = {}, onSelectEpisode = { s, e -> played += s to e }, onSelectStream = {},
            onSelectCaption = {}, onRetryStream = {}, onRetryDetail = {}, onOpenRelated = {}, onProgressUpdate = { _, _ -> }, onStreamExhausted = { _, _ -> false }) } }
        rule.waitForIdle()
    }

    private fun shot(name: String) {
        val d = System.getenv("SCREENSHOT_DIR") ?: return
        Thread.sleep(1200); rule.waitForIdle()
        rule.activityRule.scenario.onActivity { a -> val v = a.window.decorView; val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(b)); File(d, name).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 90, it) } }
    }

    @Test fun series() {
        open(true); shot("dn_series.png")
        rule.onNodeWithText("Emily Rudd").assertDoesNotExist()
        rule.onNodeWithTag("cast_button").performClick(); rule.onNodeWithText("Emily Rudd").assertExists(); shot("dn_cast.png")
        rule.onNodeWithTag("cast_button").performClick(); rule.waitForIdle(); rule.onNodeWithText("Emily Rudd").assertDoesNotExist()
        rule.onNodeWithTag("season_button").performClick(); rule.onNodeWithTag("season_pill_3").assertExists(); shot("dn_season.png")
        rule.onNodeWithTag("season_pill_3").performClick(); rule.waitForIdle()
        assertTrue("picking a season must not change the video", played.isEmpty())
        rule.onNodeWithTag("season_pill_2").assertDoesNotExist()
        rule.onNodeWithTag("episode_3_2").performClick(); assertEquals(listOf(3 to 2), played)
        rule.onNodeWithText("Show all 11 episodes").performClick(); rule.onNodeWithTag("episode_3_11").assertExists()
    }

    @Test fun movie() {
        open(false); shot("dn_movie.png")
        rule.onNodeWithText("Episodes").assertDoesNotExist(); rule.onNodeWithTag("season_button").assertDoesNotExist()
        rule.onNodeWithTag("episode_1_1").assertDoesNotExist(); rule.onNodeWithTag("cast_button").assertExists()
    }

    private fun mid(tag: String) = rule.onNodeWithTag(tag, useUnmergedTree = true).getBoundsInRoot().let { (it.left + it.right).value / 2 }

    private fun posterInTheMiddle() = assertEquals(393f / 2, mid("detail_poster"), 1f)

    @Test fun fourEqualButtonsAndPosterInTheMiddle() {
        open(true); posterInTheMiddle()
        val b = listOf("detail_download_button", "detail_dub_button", "detail_watchlist_button", "detail_share_button").map { rule.onNodeWithTag(it).getBoundsInRoot() }
        b.forEach { assertEquals((b[0].right - b[0].left).value, (it.right - it.left).value, 1f); assertEquals((b[0].bottom - b[0].top).value, (it.bottom - it.top).value, 1f) }
    }

    @Test fun longNameWithoutRating() { open(true, name = "The Extraordinary Misunderstanding of Operation Molecatcher", rating = "", inList = true); posterInTheMiddle(); shot("dn_long.png") }

    @Test fun detailsOpenOnlyAfterATap() {
        open(true)
        val story = hasText("mythical treasure", substring = true)
        rule.onNode(story).assertDoesNotExist(); rule.onNodeWithText("Adventure").assertDoesNotExist()
        rule.onNodeWithTag("details_button").performClick(); rule.waitForIdle()
        rule.onNode(story).assertExists(); rule.onNodeWithText("Adventure").assertExists(); shot("dn_details.png")
        rule.onNodeWithTag("details_button").performClick(); rule.waitForIdle()
        rule.onNode(story).assertDoesNotExist()
    }

    @Test fun otherTheme() { open(true, 1); shot("dn_blue.png") }
    @Test fun lightTheme() { open(true, CinedorPalettes.indexOfFirst { !it.isDark }); shot("dn_light.png") }
}
