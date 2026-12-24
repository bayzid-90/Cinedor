package com.example

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import coil.compose.AsyncImage
import com.example.data.model.*
import com.example.ui.components.*
import com.example.ui.theme.*
import com.example.ui.viewmodel.*
import java.io.File
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w393dp-h852dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MiniPlayerTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private val film = MediaItem(id = "k", title = "Kalki 2898 AD", source = "moviebox")

    @Before @After fun reset() = with(PipState) {
        inAppMini = false; videoPlaying = false; failed = false; miniAllowed = true
        togglePlay = null; position = null; duration = null; watching = null
    }

    private fun playing() = with(PipState) {
        videoPlaying = true; watching = { videoPlaying }; togglePlay = { videoPlaying = !videoPlaying }
        position = { 100 * 60_000L }; duration = { 168 * 60_000L }
    }

    @Test fun backKeepsOnlyAWatchedVideo() {
        assertFalse(MiniPlayer.leave()) // nothing playing
        playing(); assertTrue(MiniPlayer.leave()); assertTrue(PipState.inAppMini)
        PipState.videoPlaying = false; assertFalse(MiniPlayer.leave()); assertFalse(PipState.inAppMini)
        PipState.videoPlaying = true; PipState.miniAllowed = false; assertFalse(MiniPlayer.leave()); assertFalse(PipState.inAppMini)
        assertTrue(MiniPlayer.allowed(film))
        assertFalse(MiniPlayer.allowed(film.copy(genres = listOf("Adult"))))
        assertEquals("1h 08m left", MiniPlayer.left(100 * 60_000L, 168 * 60_000L))
        assertEquals("7m left", MiniPlayer.left(60_000L, 8 * 60_000L)); assertEquals("", MiniPlayer.left(5, 0))
    }

    @Test fun smallAndBigAgainWithoutRestart() {
        playing(); var made = 0; var closed = 0; var under = 0
        var mini by mutableStateOf(false)
        rule.setContent { CinePulseTheme {
            Box(Modifier.fillMaxSize().testTagged("page") { under++ })
            PlayerHost(mini, "Kalki 2898 AD", "S2 E5", false, false, { mini = false }, { closed++ }) {
                remember { made++ }; Box(Modifier.fillMaxSize().testTagged("video") {})
            }
        } }
        val full = rule.onNodeWithTag("video").getBoundsInRoot(); assertEquals(393f, full.width.value, 1f)
        mini = true; rule.waitForIdle()
        val v = rule.onNodeWithTag("video").getBoundsInRoot(); println("VIDEO $v"); assertEquals(52f, v.height.value, 1f); assertEquals(92.4f, v.width.value, 1f)
        val bar = rule.onNodeWithTag("mini_player").getBoundsInRoot(); println("BAR $bar"); assertEquals(64f, bar.height.value, 1f)
        rule.onNodeWithText("S2 E5 · 1h 08m left").assertExists()
        // The page behind still takes taps.
        rule.onNodeWithTag("page").performTouchInput { click(androidx.compose.ui.geometry.Offset(width / 2f, height / 3f)) }; assertEquals(1, under)
        rule.onNodeWithTag("mini_toggle").performClick(); assertFalse(PipState.videoPlaying)
        rule.onNodeWithContentDescription("Play").performClick(); assertTrue(PipState.videoPlaying); assertTrue(mini)
        rule.onNodeWithText("Kalki 2898 AD").performClick(); rule.waitForIdle(); assertFalse(mini)
        mini = true; rule.waitForIdle()
        rule.onNodeWithTag("mini_player").performTouchInput { swipe(center, center.copy(x = center.x + 60f), 400) }; rule.waitForIdle(); assertEquals(0, closed)
        rule.onNodeWithTag("mini_player").performTouchInput { swipeRight(startX = width * 0.2f, endX = width * 0.95f) }; rule.waitForIdle(); assertEquals(1, closed)
        mini = false; rule.waitForIdle(); mini = true; rule.waitForIdle()
        rule.onNodeWithTag("mini_close").performClick(); assertEquals(2, closed)
        assertEquals("video made again", 1, made)
    }

    /** The app's real player inside the real page: the same player goes small and big. */
    @Test fun realPlayerIsNotMadeAgain() {
        AppSettings.setSnow(androidx.test.core.app.ApplicationProvider.getApplicationContext(), false)
        val s = StreamOption("1", "720p", "720p", "https://a.invalid/1.mp4")
        var mini by mutableStateOf(false)
        rule.setContent { CinePulseTheme { PlayerHost(mini, film.title, "", false, false, {}, {}) {
            com.example.ui.screens.DetailPlayerScreen(miniMode = mini,
                state = DetailUiState(selectedItem = film, detailState = UiState.Success(MediaDetail(item = film)), streams = listOf(s), selectedStream = s),
                isInWatchlist = false, onBack = {}, onToggleWatchlist = {}, onSelectEpisode = { _, _ -> }, onSelectStream = {},
                onSelectCaption = {}, onRetryStream = {}, onRetryDetail = {}, onOpenRelated = {},
                onProgressUpdate = { _, _ -> }, onStreamExhausted = { _, _ -> true })
        } } }
        rule.mainClock.autoAdvance = false; rule.mainClock.advanceTimeBy(300)
        val first = PipState.togglePlay; assertNotNull(first)
        PipState.inAppMini = true; mini = true; rule.mainClock.advanceTimeBy(600); assertSame(first, PipState.togglePlay)
        rule.onNodeWithTag("mini_player").assertExists()
        PipState.inAppMini = false; mini = false; rule.mainClock.advanceTimeBy(600); assertSame(first, PipState.togglePlay)
    }

    private fun photo(name: String, theme: Int, ai: Boolean = false) {
        val d = System.getenv("POSTER_DIR"); val out = System.getenv("SCREENSHOT_DIR"); Assume.assumeTrue(d != null && out != null)
        AppSettings.setSnow(androidx.test.core.app.ApplicationProvider.getApplicationContext(), true)
        ThemeState.current = CinedorPalettes[theme]; rule.mainClock.autoAdvance = false; playing()
        val names = listOf("Kalki 2898 AD", "Money Heist", "Squid Game", "Kantara", "Salaar", "King the Land")
        val items = (0 until 18).map { i -> MediaItem(id = "$i", title = names[i % 6], year = "2026", rating = "8.0", posterUrl = "file://$d/p${i % 6}.png", backdropUrl = "file://$d/p${i % 6}.png", source = "moviebox") }
        val n = if (theme == 1) 2 else 0
        rule.setContent { CinePulseTheme { Box(Modifier.fillMaxSize()) {
            if (ai) CinedorAiScreen(onBack = {}, onSearch = { emptyList() }, onOpenMedia = {})
            else {
                CompositionLocalProvider(LocalPosterIce provides true) { com.example.ui.screens.CollectionHomeScreen(ContentKind.KDRAMA, UiState.Success(items), emptyList(), emptySet(), {}, {}, {}, {}, {}, {}) }
                WinterSnowOverlay()
                CinedorPremium3DNavBar(currentDestination = CinedorNavDestination.K_DRAMA, shortsThumbUrl = "", onSelectDestination = {}, modifier = Modifier.align(Alignment.BottomCenter))
            }
            PlayerHost(true, names[n], if (n == 2) "S2 E5" else "", false, ai, {}, {}) { AsyncImage("file://$d/p$n.png", null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        } } }
        repeat(25) { rule.mainClock.advanceTimeBy(200); Thread.sleep(70); org.robolectric.shadows.ShadowLooper.idleMainLooper() }
        rule.activityRule.scenario.onActivity { a -> val v = a.window.decorView; val b = android.graphics.Bitmap.createBitmap(v.width, v.height, android.graphics.Bitmap.Config.ARGB_8888); v.draw(android.graphics.Canvas(b)); File(out!!, name).outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 90, it) } }
    }
    @Test fun photoRed() = photo("real_red.png", 0)
    @Test fun photoBlue() = photo("real_blue.png", 1)
    @Test fun photoAi() = photo("real_ai.png", 0, ai = true)
}

private fun Modifier.testTagged(tag: String, onTap: () -> Unit): Modifier = testTag(tag).clickable(onClick = onTap)
