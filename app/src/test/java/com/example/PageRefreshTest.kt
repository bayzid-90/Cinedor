package com.example

import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.example.data.model.*
import com.example.data.remote.*
import com.example.ui.components.*
import com.example.ui.screens.*
import com.example.ui.theme.CinePulseTheme
import com.example.ui.viewmodel.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*

/** Pulling down refreshes every page that shows something from the internet, and nothing on it disappears meanwhile. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "w393dp-h852dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PageRefreshTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private fun film(id: String, title: String) = MediaItem(id = id, title = title, posterUrl = "", year = "2025")
    private fun show(page: @Composable () -> Unit) { rule.mainClock.autoAdvance = false; rule.setContent { CinePulseTheme { page() } }; settle() }
    private fun settle() = repeat(25) { Thread.sleep(8); org.robolectric.shadows.ShadowLooper.idleMainLooper(); rule.mainClock.advanceTimeBy(40) }
    private fun pull(m: SemanticsMatcher = SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)) {
        rule.onAllNodes(m).onLast().performTouchInput { swipe(center.copy(y = height * 0.3f), center.copy(y = height * 0.9f), 400) }; settle()
    }
    private fun mark() = rule.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo, ProgressBarRangeInfo.Indeterminate)).fetchSemanticsNodes().isNotEmpty()

    @Test fun platform() {
        var asked = 0
        show { PlatformScreen("Netflix", { _, p -> if (p > 1) emptyList() else if (asked++ == 0) listOf(film("a", "First One")) else listOf(film("b", "Brand New")) }, {}, {}, {}) }
        rule.onNodeWithText("First One").assertExists(); pull(hasTestTag("platform_titles"))
        assertEquals(2, asked); rule.onNodeWithText("Brand New").assertExists(); rule.onNodeWithText("First One").assertExists()
    }

    @Test fun actor() {
        var asked = 0
        show { ActorScreen(CastMember("tmdb_p_7", "Shakib Khan"), { if (++asked == 2) error("offline") else PersonPage(Person(7, "Shakib Khan", "", "", ""), listOf(film("a", "Film $asked"))) }, {}, {}) }
        pull(hasTestTag("actor_films")); assertEquals(2, asked); rule.onNodeWithText("Film 1").assertExists()
        pull(hasTestTag("actor_films")); assertEquals(3, asked); rule.onNodeWithText("Film 3").assertExists()
    }

    @Test fun shorts() {
        var asked = 0
        show { ReelsScreen(ReelsUiState(reelsState = UiState.Success(emptyList())), {}, {}, {}, {}, {}, onRefresh = { asked++ }) }
        pull(); assertEquals(1, asked); assertFalse("The mark goes when it is done", mark())
    }

    /** The page a video plays on has no refresh. */
    @Test fun titlePageHasNone() {
        val item = film("a", "One Piece")
        show { DetailPlayerScreen(
            state = DetailUiState(selectedItem = item, detailState = UiState.Success(MediaDetail(item = item, synopsis = "A story.")), isMovie = true, isStreamLoading = false, streamError = "x"),
            isInWatchlist = false, onBack = {}, onToggleWatchlist = {}, onSelectEpisode = { _, _ -> }, onSelectStream = {}, onSelectCaption = {}, onRetryStream = {}, onRetryDetail = {},
            onOpenRelated = {}, onProgressUpdate = { _, _ -> }, onStreamExhausted = { _, _ -> false }) }
        rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).onLast().performTouchInput { down(center.copy(y = height * 0.3f)); moveBy(center.copy(x = 0f, y = height * 0.5f)) }
        settle(); assertFalse(mark()); rule.onNodeWithTag("detail_title", useUnmergedTree = true).assertExists()
    }

    /** Shorts with clips on: the first one is pulled down. */
    @Test fun shortsWhileAClipIsOn() {
        var asked = 0
        val clips = (1..3).map { ReelItem(id = "$it", title = "Clip $it", videoUrl = "", posterUrl = "") }
        show { ReelsScreen(ReelsUiState(reelsState = UiState.Success(clips)), {}, {}, {}, {}, {}, onRefresh = { asked++ }) }
        rule.onAllNodes(isRoot()).onFirst().performTouchInput { swipe(center.copy(y = height * 0.35f), center.copy(y = height * 0.85f), 500) }; settle()
        assertEquals(1, asked); rule.onAllNodesWithText("Clip 1").onFirst().assertExists()
    }

    @Test fun slowServerNeverKeepsTheMark() {
        show { val r = rememberRefresher { kotlinx.coroutines.awaitCancellation() }; PullRefresh(r) { ActorScreenFiller() } }
        pull(); assertTrue(mark())
        repeat(3) { org.robolectric.shadows.ShadowLooper.idleMainLooper(5, java.util.concurrent.TimeUnit.SECONDS); rule.mainClock.advanceTimeBy(5000) }
        settle(); assertFalse(mark())
    }

    @Composable private fun ActorScreenFiller() = androidx.compose.foundation.lazy.LazyColumn { items(40) { androidx.compose.material3.Text("Row $it") } }

    @Test fun browse() {
        var asked = 0; var forgot = 0
        show { BrowsePage(BrowseCatalog.find("language", "bangla")!!, { _, p -> if (p == 1) { asked++; listOf(film("$asked", "Natok $asked")) } else emptyList() }, {}, {}, { forgot++ }) }
        settle(); rule.onNodeWithText("Natok 1").assertExists()
        pull(); assertEquals(2, asked); assertEquals(1, forgot); rule.onNodeWithText("Natok 2").assertExists(); rule.onNodeWithText("Natok 1").assertExists()
    }
}
