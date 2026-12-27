package com.example

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.*
import com.example.data.remote.*
import com.example.ui.components.TabTaps
import com.example.ui.screens.*
import com.example.ui.viewmodel.UiState
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*

/** Refresh on K-Drama, C-Drama, Anime and TV: by pulling down and by tapping the open tab's icon again. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "w393dp-h852dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TabRefreshTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val ctx get() = ApplicationProvider.getApplicationContext<Context>()
    private fun film(n: Int) = MediaItem(id = "/k/$n", title = "Drama number $n", posterUrl = "", year = "2025", country = "Korea")
    private var asked = 0
    private var busy by mutableStateOf(false)
    private var state by mutableStateOf<UiState<List<MediaItem>>>(UiState.Success((1..60).map(::film)))

    private fun page() { rule.setContent {
        com.example.ui.theme.CinePulseTheme {
            CollectionHomeScreen(ContentKind.KDRAMA, state, emptyList(), emptySet(), {}, {}, {}, {}, {}, {}, refreshing = busy, onRefresh = { asked++; busy = true })
        }
    } }
    private fun pull() = rule.onAllNodes(hasScrollAction() and SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange))
        .onFirst().performTouchInput { swipe(center.copy(y = height * 0.35f), center.copy(y = height * 0.9f), 400) }
    private fun settle() { rule.mainClock.advanceTimeBy(800) }

    @Test fun pullingDownRefreshesAndKeepsThePosters() {
        rule.mainClock.autoAdvance = false; page(); settle()
        pull(); settle()
        assertEquals(1, asked); rule.onNodeWithText("Trending").assertExists()
        pull(); settle(); TabTaps.again(); settle()
        assertEquals("One refresh at a time", 1, asked)
        rule.runOnIdle { busy = false }; settle(); pull(); settle(); assertEquals(2, asked)
    }

    @Test fun pullingWorksWhenNothingLoaded() {
        rule.mainClock.autoAdvance = false; state = UiState.Error("x"); page(); settle(); pull(); settle(); assertEquals(1, asked)
    }

    @Test fun tappingTheIconGoesUpFirstThenRefreshes() {
        rule.mainClock.autoAdvance = false; page(); settle()
        val list = rule.onAllNodes(hasScrollAction() and SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange)).onFirst()
        list.performTouchInput { swipeUp() }; settle(); list.performTouchInput { swipeUp() }; settle()
        fun y() = list.fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange].value()
        assertTrue(y() > 0f)
        TabTaps.again(); settle(); assertEquals(0f, y(), 0f); assertEquals("Only up", 0, asked)
        TabTaps.again(); settle(); assertEquals(1, asked)
    }

    @Test fun thePageStaysAtTheTopWhileItFills() {
        rule.mainClock.autoAdvance = false; state = UiState.Loading; page(); settle()
        rule.runOnIdle { state = UiState.Success((1..4).map { film(it).copy(year = "") }) }; settle(); settle()
        rule.runOnIdle { state = UiState.Success((1..4).map { film(it).copy(year = "") } + (5..40).map { film(it).copy(posterUrl = "https://x/$it.jpg", rating = "7.1") }) }; settle(); settle()
        repeat(20) { Thread.sleep(20); org.robolectric.shadows.ShadowLooper.idleMainLooper(); rule.mainClock.advanceTimeByFrame() }
        val at = rule.onAllNodes(SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange)).onFirst()
            .fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange].value()
        assertEquals(0f, at, 0f)
        rule.onAllNodesWithText("Watch now").onFirst().assertExists()
        TabTaps.again(); settle(); assertEquals(1, asked)
    }

    @Test fun aTapBeforeThePageOpensDoesNothing() {
        rule.mainClock.autoAdvance = false; TabTaps.again(); page(); settle(); assertEquals(0, asked)
    }

    @Test fun newTitlesComeOnTopAndNothingIsLost() {
        VideoFirst.reset(closed = false)
        val key = { m: MediaItem -> m.title }
        val old = VideoFirst.Page(key); old.add((1..20).map(::film), done = true)
        val fresh = VideoFirst.Page(key); fresh.add(listOf(film(99), film(3), film(1)), done = true)
        val now = old.renew(fresh).map { it.id }
        assertEquals(listOf("/k/99", "/k/3", "/k/1", "/k/2"), now.take(4)); assertEquals(21, now.size); assertEquals(21, now.toSet().size)
        assertEquals("No internet changes nothing", now, old.renew(VideoFirst.Page(key)).map { it.id })
    }

    @Test fun refreshTestsTheLinksAgainOtherwiseNot() {
        var hits = 0
        val web = com.sun.net.httpserver.HttpServer.create(java.net.InetSocketAddress("127.0.0.1", 0), 0)
        web.createContext("/") { x -> hits++; val b = "#EXTM3U\n".toByteArray(); x.sendResponseHeaders(200, b.size.toLong()); x.responseBody.use { it.write(b) } }
        web.start()
        try {
            val ch = TvChannels.parse("#EXTM3U\n#EXTINF:-1 group-title=\"News\",Test One\nhttp://127.0.0.1:${web.address.port}/a.m3u8\n")
            assertEquals(1, ch.size)
            fun check() = runBlocking { TvHealth.check(ctx, ch) { _, _, _ -> } }
            check(); check(); assertEquals("Remembered", 1, hits)
            TvHealth.testAgain(); assertFalse(TvHealth.isDown(ch[0])); check(); assertEquals(2, hits)
            TvHealth.testAgain(); check(); assertEquals("At most once a minute", 2, hits)
        } finally { web.stop(0); TvHealth.lastChecked = null }
    }

    @Test fun tvPageRefreshesAndKeepsItsChannels() {
        TvHealth.enabled = false; WorldTv.enabled = false; TvHealth.lastChecked = null
        rule.mainClock.autoAdvance = false
        rule.setContent { com.example.ui.theme.CinePulseTheme { TvScreen(onPlay = {}) } }
        fun wait(what: String, ok: () -> Boolean) { val end = System.currentTimeMillis() + 60_000
            while (!ok()) { assertTrue(what, System.currentTimeMillis() < end); Thread.sleep(50); org.robolectric.shadows.ShadowLooper.idleMainLooper(); rule.mainClock.advanceTimeByFrame() } }
        fun listed() = rule.onAllNodesWithText("সব চ্যানেল").fetchSemanticsNodes().isNotEmpty()
        wait("channels", ::listed)
        assertNull(TvHealth.lastChecked)
        TabTaps.again()
        wait("new list") { assertTrue("Channels stay on screen", listed()); TvHealth.lastChecked != null }
        assertTrue(TvHealth.lastChecked!!.isNotEmpty()); assertTrue(listed())
        TvHealth.lastChecked = null
    }
}
