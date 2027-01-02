package com.example

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.*
import com.example.data.model.*
import com.example.ui.screens.HomeScreen
import com.example.ui.theme.*
import com.example.ui.viewmodel.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*

/** Continue Watching shows a film once, however many of its dubs were watched, and nothing saved is lost. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "w393dp-h852dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OneCardPerTitleTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val art = System.getenv("POSTER_DIR")
    private fun row(id: String, title: String, at: Long, pos: Long = 600_000, type: MediaCategoryType = MediaCategoryType.MOVIE, s: Int = 1, e: Int = 1, src: String = "moviebox", pic: Int = 0) =
        WatchHistoryItem(id, id, title, art?.let { "file://$it/p$pic.png" } ?: "", type.wireValue, src, s, e, pos, 7_200_000, at)
    private fun shown(vararg r: WatchHistoryItem) = WatchedTitles.latest(r.toList()).map { it.id }
    private val tv = MediaCategoryType.SERIES

    private val mirzapur = listOf(row("m1", "Mirzapur: The Movie", 100, 300_000), row("m2", "Mirzapur: The Movie [Hindi]", 300, 900_000),
        row("m3", "Mirzapur: The Movie [Tamil]", 200), row("m4", "Mirzapur: The Movie (2026) Hindi Dubbed", 50, src = "movielinkbd"))

    @Test fun dubsAreOneCardTheLastWatched() {
        assertEquals(listOf("m2"), shown(*mirzapur.toTypedArray()))
        assertEquals("Newest title first", listOf("z", "m2", "a"), shown(*mirzapur.toTypedArray(), row("a", "Moana", 10), row("z", "Ray Gunn", 900)))
        assertEquals("A dub under the short name", listOf("b2"), shown(row("b1", "Baahubali 2: The Conclusion", 5), row("b2", "Baahubali 2 Bangla", 9)))
    }

    @Test fun differentTitlesStayApart() {
        assertEquals(listOf("4", "3", "2", "1"), shown(row("1", "Moana", 1), row("2", "Moana 2 [Hindi]", 2), row("3", "Mirzapur: The Movie", 3), row("4", "Mirzapur", 4, type = tv)))
        assertEquals("Remakes with their year in the name", listOf("d2", "d1"), shown(row("d1", "Don (1978)", 1), row("d2", "Don (2006) Hindi", 2)))
        assertEquals("Channels", listOf("c2", "c1"), shown(row("c1", "BTV", 1, src = "tv"), row("c2", "BTV HD", 2, src = "tv")))
        assertEquals(emptyList<String>(), shown())
    }

    private fun resume(rows: List<WatchHistoryItem>, id: String, title: String, type: MediaCategoryType = MediaCategoryType.MOVIE) = WatchedTitles.resume(rows, id, id, title, type.wireValue, "moviebox")

    @Test fun anotherDubGoesOnAtTheSamePlace() {
        assertEquals(900_000L, resume(mirzapur, "m1", "Mirzapur: The Movie")?.positionMs)
        assertEquals("A dub never opened before", 900_000L, resume(mirzapur, "m9", "Mirzapur: The Movie [Telugu]")?.positionMs)
        assertNull(resume(mirzapur, "x", "Moana")); assertNull(resume(emptyList(), "x", "Moana"))
        val show = listOf(row("s1", "Dark S01 [Hindi]", 10, type = tv, s = 1, e = 6), row("s2", "Dark S02 [Hindi]", 20, type = tv, s = 2, e = 3))
        assertEquals("Each season copy keeps its own episode", 6, resume(show, "s1", "Dark S01 [Hindi]", tv)?.episode)
        assertEquals(3, resume(show, "s9", "Dark S02 [English]", tv)?.episode)
    }

    @Test fun removingTakesEveryDubAndOnlyThem() = runBlocking {
        val dao = CinePulseDatabase.getInstance(ApplicationProvider.getApplicationContext()).libraryDao(); dao.clearHistory()
        (mirzapur + row("a", "Moana", 10)).forEach { dao.upsertHistory(it) }
        val repo = LocalLibraryRepository(dao)
        assertEquals("Nothing saved is touched by showing it", 5, repo.observeHistory().first().size)
        repo.removeHistoryItem("m2"); assertEquals(listOf("a"), dao.allHistory().map { it.id }); dao.clearHistory()
    }

    /** The cards of what is being watched stand on the Me page, not on Home. */
    @Test fun homeHasNoContinueRow() {
        com.example.ui.components.AppSettings.setSnow(rule.activity, false); ThemeState.current = CinedorPalettes[1]
        val rows = listOf(row("m1", "Spider-Man: Brand New Day", 100, 2_000_000, pic = 2), row("m2", "Spider-Man: Brand New Day [Hindi]", 300, 3_600_000, pic = 2), row("r", "Ray Gunn", 90, 1_200_000, pic = 3))
        val films = (0..5).map { MediaItem(id = "f$it", title = listOf("Avengers: Doomsday", "Dune: Part Three", "Spider-Man: Brand New Day", "Ray Gunn", "Proxies", "Recep Ivedik 8")[it], year = "2026", rating = "7.$it", posterUrl = art?.let { d -> "file://$d/p$it.png" } ?: "") }
        val state = HomeUiState(feedState = UiState.Success(HomeFeed(banners = films.take(2), sections = listOf(HomeSection("moviebox:a", "Popular Movie", films)))), ranking = films)
        rule.mainClock.autoAdvance = false
        rule.setContent { CinePulseTheme { Box(Modifier.fillMaxSize()) { HomeScreen(state, UserPreferences(), emptyList(), WatchedTitles.latest(rows), emptyList(), {}, {}, {}, {}, {}, {}, {}, {}, {}, {}) } } }
        repeat(6) { rule.mainClock.advanceTimeBy(300); Thread.sleep(150); org.robolectric.shadows.ShadowLooper.idleMainLooper() }
        rule.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText("Top 10 Today")); repeat(4) { rule.mainClock.advanceTimeBy(300); Thread.sleep(150) }
        rule.onNodeWithText("Continue Watching").assertDoesNotExist(); rule.onNodeWithText("Spider-Man: Brand New Day [Hindi]").assertDoesNotExist()
        System.getenv("SCREENSHOT_DIR")?.let { d -> rule.activityRule.scenario.onActivity { a -> val v = a.window.decorView; val b = android.graphics.Bitmap.createBitmap(v.width, v.height, android.graphics.Bitmap.Config.ARGB_8888); v.draw(android.graphics.Canvas(b)); java.io.File(d, "one_card.png").outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 90, it) } } }
    }
}
