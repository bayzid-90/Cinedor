package com.example

import android.graphics.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.*
import com.example.data.local.*
import com.example.data.model.*
import com.example.i18n.Lang
import com.example.ui.components.*
import com.example.ui.components.AppGuide.Page
import com.example.ui.screens.*
import com.example.ui.theme.*
import com.example.ui.viewmodel.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*

/** The first-time guide on the real pages: every ticket finds its button, once, and never again. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "w393dp-h852dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AppGuideTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private val art = System.getenv("POSTER_DIR")
    private fun pic(i: Int) = if (art == null) "" else "$art/p$i.png"
    private val names = listOf("Avengers: Doomsday", "Dune: Part Three", "Spider-Man: Brand New Day", "Ray Gunn", "Proxies", "Recep Ivedik 8")
    private fun film(i: Int) = MediaItem(id = "f$i", title = names[i % 6], posterUrl = pic(i % 6), backdropUrl = pic(i % 6), year = "2026", rating = "7.$i", genres = listOf("Action"))
    private var page by mutableStateOf<Page?>(null)

    private fun show(p: Page, theme: Int = 0, lang: String? = "bn", content: @Composable () -> Unit) {
        AppSettings.reset(rule.activity); AppSettings.setSnow(rule.activity, false); ThemeState.current = CinedorPalettes[theme]
        Lang.use(rule.activity, lang); AppGuide.load(rule.activity); AppGuide.again(rule.activity); page = p
        rule.mainClock.autoAdvance = false
        rule.setContent { CinePulseTheme { Box(Modifier.fillMaxSize()) { content(); AppGuideHost(page, afterMs = 600, needsFocus = false) } } }
        settle(8)
    }
    @After fun after() { Lang.use(rule.activity, null); PipState.videoPlaying = false; PipState.togglePlay = null }
    private fun settle(n: Int = 5) = repeat(n) { rule.runOnUiThread { androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications() }; rule.mainClock.advanceTimeBy(300); Thread.sleep(70); org.robolectric.shadows.ShadowLooper.idleMainLooper() }
    private fun shot(name: String) = System.getenv("SCREENSHOT_DIR")?.let { d -> rule.activityRule.scenario.onActivity { a -> val v = a.window.decorView; val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(b)); java.io.File(d, "guide_$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 90, it) } } }
    private fun has(t: String) = rule.onAllNodesWithText(t, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun ticket() = rule.onAllNodesWithTag("guide_ticket", useUnmergedTree = true).fetchSemanticsNodes().firstOrNull()?.boundsInWindow
    private fun next() { rule.onNodeWithTag("guide_next", useUnmergedTree = true).performClick(); settle() }
    /** The ticket is whole on the screen and doesn't cover what it is about. */
    private fun fits(spot: String) {
        val t = ticket()!!; val s = AppGuide.spots[spot]!!; val root = rule.activity.window.decorView
        assertTrue("$spot: $t", t.left >= 0 && t.top >= 0 && t.right <= root.width && t.bottom <= root.height)
        assertFalse("$spot at $s is under the ticket $t", t.overlaps(s))
        assertTrue("$spot is on the screen: $s", s.top >= 0 && s.bottom <= root.height)
    }

    private fun home(theme: Int, lang: String?) = show(Page.HOME, theme, lang) {
        val feed = HomeFeed(banners = (0..4).map(::film), trendingItems = (0..5).map(::film), sections = listOf(HomeSection("s1", "Popular Movies", (0..5).map(::film))))
        HomeScreen(homeState = HomeUiState(feedState = UiState.Success(feed), ranking = (0..5).map(::film)), preferences = UserPreferences(), watchlist = emptyList(), history = emptyList(), reminders = emptyList(),
            onSelectTab = {}, onCycleSource = {}, onOpenSearch = {}, onOpenMedia = {}, onResumeHistory = {}, onToggleWatchlist = {}, onToggleReminder = {}, onSportsClick = {}, onRetry = {})
        Box(Modifier.fillMaxSize()) { CinedorPremium3DNavBar(currentDestination = CinedorNavDestination.HOME, shortsThumbUrl = null, onSelectDestination = {}, modifier = Modifier.align(Alignment.BottomCenter)) }
    }

    @Test fun homeShowsFourAndNeverAgain() {
        home(0, "bn")
        assertTrue(has("১") && has("৪টার মধ্যে") && has("সার্চ")); fits("home_search"); shot("home1")
        next(); assertTrue(has("যেটা দেখতে চাও")); fits("home_tabs"); shot("home2")
        next(); assertTrue(has("লাইভ টিভি")); fits("nav_tv"); shot("home3")
        next(); assertTrue(has("তোমার পেইজ")); fits("nav_me"); assertFalse(has("বাদ দাও")); shot("home4")
        next(); assertNull(ticket()); assertFalse(AppGuide.toShow(Page.HOME)); assertTrue("Other pages still have theirs", AppGuide.toShow(Page.TITLE))
        page = null; settle(); page = Page.HOME; settle(8); assertNull(ticket())
        AppGuide.again(rule.activity); settle(8); assertNotNull("Asked for in Settings", ticket())
    }

    @Test fun skipEndsThePage() { home(5, null); assertTrue(has("of 4")); shot("home_light"); rule.onNodeWithTag("guide_skip", useUnmergedTree = true).performClick(); settle(); assertNull(ticket()); assertFalse(AppGuide.toShow(Page.HOME)) }

    @Test fun rightToLeftWordsKeepTheirPlaces() { home(2, "ar"); fits("home_search"); shot("home_ar") }

    @Test @Config(qualifiers = "w320dp-h533dp-hdpi") fun smallPhone() { home(0, "bn"); listOf("home_search", "home_tabs", "nav_tv", "nav_me").forEach { fits(it); if (it == "nav_tv") shot("small"); next() }; assertNull(ticket()) }

    private fun title() {
        val item = film(2).copy(rating = "7.9")
        val detail = MediaDetail(item = item, durationText = "126 min", synopsis = "x", cast = emptyList(), related = listOf(1, 3, 5, 0).map(::film))
        show(Page.TITLE, 1) {
            DetailPlayerScreen(state = DetailUiState(selectedItem = item, detailState = UiState.Success(detail), isStreamLoading = false, streamError = "Preview", selectedSeason = 1, selectedEpisode = 1),
                isInWatchlist = false, onBack = {}, onToggleWatchlist = {}, onSelectEpisode = { _, _ -> }, onSelectStream = {}, onSelectCaption = {}, onRetryStream = {}, onRetryDetail = {}, onOpenRelated = {}, onProgressUpdate = { _, _ -> }, onStreamExhausted = { _, _ -> false })
        }
    }
    @Test fun titlePage() { title(); listOf("title_download", "title_dub", "title_list").forEach { fits(it); shot(it); next() }; assertNull(ticket()) }

    @Test fun theVideoWaitsForTheGuide() {
        val calls = ArrayList<String>()
        PipState.togglePlay = { PipState.videoPlaying = !PipState.videoPlaying; calls += if (PipState.videoPlaying) "play" else "pause" }
        title(); PipState.videoPlaying = true; settle(); assertEquals(listOf("pause"), calls)
        rule.onNodeWithTag("guide_skip", useUnmergedTree = true).performClick(); settle(); assertEquals(listOf("pause", "play"), calls)
    }

    @Test fun mePageScrollsToItsButtons() {
        val no = {}
        show(Page.ME) {
            MeHome(history = emptyList(), listCount = 3, downloads = 2, pics = if (art == null) emptyList() else listOf(pic(0)), console = false, scroll = rememberScrollState(),
                doors = MeDoors(no, no, no, no, {}, {}, no, no, no, no, no, no, no, no, no, no))
        }
        listOf("me_kids", "me_list", "me_downloads", "me_settings").forEach { fits(it); shot(it); next() }; assertNull(ticket())
    }

    @Test fun liveTv() {
        com.example.data.remote.TvHealth.enabled = false
        show(Page.TV) { TvScreen(onPlay = {}) }
        var i = 0; while (ticket() == null && i++ < 25) settle(2)
        listOf("tv_search", "tv_heart").forEach { fits(it); shot(it); next() }; assertNull(ticket())
    }

    private fun full(lang: String?) {
        val st = StreamOption(id = "s", label = "HD", quality = "HD", url = "https://localhost/v.mp4")
        val p = art?.let { BitmapFactory.decodeFile(pic(2)) }?.let { Bitmap.createBitmap(it, 0, 130, it.width, it.width * 9 / 20).asImageBitmap() }
        show(Page.PLAYER, 1, lang) { Box(Modifier.fillMaxSize().background(Color.Black)) {
            if (p != null) Image(p, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            CinedorPlayerControlsOverlay(title = "Spider-Man", isPlaying = false, isBuffering = false, currentPositionMs = { 1000L }, bufferedPositionMs = { 1000L }, durationMs = 3_655_000L, isFullscreen = true, playbackSpeed = 1f, resizeOption = VideoResizeOption.FIT,
                streams = listOf(st), selectedStream = st, captions = emptyList(), selectedCaption = null, onBack = {}, onTogglePlayPause = {}, onSeekTo = {}, onSeekBy = {}, onCycleSpeed = {}, onCycleResize = {}, onToggleFullscreen = {}, onSelectStream = {}, onSelectCaption = {})
        } }
    }
    @Test @Config(qualifiers = "w915dp-h412dp-land-xhdpi") fun fullScreen() {
        full("bn"); shot("player"); listOf("আলো", "সাউন্ড", "চেপে ধরে রাখো", "হাত দিয়েই সব হয়").forEach { assertTrue(it, has(it)) }
        next(); assertFalse(has("হাত দিয়েই সব হয়")); assertFalse(AppGuide.toShow(Page.PLAYER))
    }
    @Test @Config(qualifiers = "w568dp-h320dp-land-hdpi") fun fullScreenOnASmallPhone() { full(null); shot("player_small"); assertTrue(has("Got it") && has("Forward 10 seconds")) }
}
