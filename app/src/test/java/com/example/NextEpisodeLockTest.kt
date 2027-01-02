package com.example

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.CinePulseDatabase
import com.example.data.model.*
import com.example.data.remote.CinePulseApiClient
import com.example.data.local.LocalLibraryRepository
import com.example.data.local.UserPreferencesRepository
import com.example.ui.components.*
import com.example.ui.theme.CinePulseTheme
import com.example.ui.viewmodel.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*

/** Next Episode tapped two or three times goes one episode on, and the last one's clock never becomes the new one's place. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "w873dp-h393dp-land-xhdpi")
class NextEpisodeLockTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val app = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val dao = CinePulseDatabase.getInstance(app).libraryDao()
    private val item = MediaItem(id = "nx-lock", title = "Zqxv Lock Check", mediaType = MediaCategoryType.SERIES, source = "moviebox")
    private val old = StreamOption(id = "e4", label = "HD", quality = "HD", url = "https://localhost/e4.mp4")
    private val fresh = old.copy(id = "e5", url = "https://localhost/e5.mp4")

    private fun model(): Pair<CinePulseViewModel, MutableStateFlow<DetailUiState>> {
        val vm = CinePulseViewModel(CinePulseApiClient(), LocalLibraryRepository(dao), UserPreferencesRepository(app))
        val f = CinePulseViewModel::class.java.getDeclaredField("_detailState").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST") val st = f.get(vm) as MutableStateFlow<DetailUiState>
        st.value = DetailUiState(selectedItem = item, isMovie = false, selectedSeason = 1, selectedEpisode = 4, streams = listOf(old), selectedStream = old)
        return vm to st
    }
    private fun linksHere(vm: CinePulseViewModel) = CinePulseViewModel::class.java.getDeclaredMethod("episodeLinksHere").apply { isAccessible = true }.invoke(vm)
    private fun saved() = runBlocking { Thread.sleep(300); org.robolectric.shadows.ShadowLooper.idleMainLooper(); Thread.sleep(200); CinePulseDatabase.getInstance(app).openHelper.readableDatabase.query("SELECT episode, positionMs FROM watch_history WHERE title = 'Zqxv Lock Check'").use { c -> if (c.moveToFirst()) c.getInt(0) to c.getLong(1) else null } }

    @Test fun lockedUntilItRuns() {
        val (vm, st) = model()
        vm.selectEpisode(1, 5)
        assertEquals(5, st.value.selectedEpisode); assertEquals(EpisodeSwitch.LINKS, st.value.switching)
        // The old player still reports 49:47: nothing is saved for episode 5.
        vm.onPlaybackProgress(2_987_000L, 3_027_000L); assertNull(saved())
        // The old video's links failing changes nothing.
        assertTrue(vm.fallbackToNextStream(old)); assertEquals(old, st.value.selectedStream)
        vm.episodeStarted(); assertEquals("not before its links are here", EpisodeSwitch.LINKS, st.value.switching)
        st.value = st.value.copy(streams = listOf(fresh), selectedStream = fresh); linksHere(vm)
        assertEquals(EpisodeSwitch.STARTING, st.value.switching)
        // The old player goes and says its place for the last time.
        vm.onPlaybackProgress(2_990_000L, 3_027_000L); assertNull(saved())
        vm.episodeStarted(); assertNull(st.value.switching)
        vm.onPlaybackProgress(5_000L, 3_027_000L); assertEquals(5 to 5_000L, saved())
        vm.closeDetail()
    }
    @Test fun neverLockedForGood() {
        val (vm, st) = model()
        vm.selectEpisode(1, 5); st.value = st.value.copy(selectedStream = null); linksHere(vm); assertNull("no video", st.value.switching)
        vm.selectEpisode(1, 6); st.value = st.value.copy(selectedStream = fresh); linksHere(vm); assertNotNull(st.value.switching)
        org.robolectric.shadows.ShadowLooper.idleMainLooper(13, java.util.concurrent.TimeUnit.SECONDS); assertNull("a player that says nothing", st.value.switching)
        vm.closeDetail()
    }

    /** Taps as they come from the screen: the button names what is loading and takes no second tap. */
    @Test fun threeTapsAreOne() {
        var ep by mutableIntStateOf(4); var busy by mutableStateOf<String?>(null); var taps = 0
        rule.mainClock.autoAdvance = false
        rule.setContent { CinePulseTheme { Box(Modifier.fillMaxSize().background(Color.Black)) {
            CinedorPlayerControlsOverlay(
                title = "Tantara • S1 E$ep", isPlaying = busy == null, isBuffering = busy != null, currentPositionMs = { 2_987_000L }, bufferedPositionMs = { 3_000_000L }, durationMs = 3_027_000L,
                isFullscreen = true, playbackSpeed = 1f, resizeOption = VideoResizeOption.FIT, streams = listOf(old), selectedStream = old, captions = emptyList(), selectedCaption = null,
                onBack = {}, onTogglePlayPause = {}, onSeekTo = {}, onSeekBy = {}, onCycleSpeed = {}, onCycleResize = {}, onToggleFullscreen = {}, onSelectStream = {}, onSelectCaption = {},
                nextEpisodeLabel = "S1 E${ep + 1}", onNextEpisode = { taps++; ep++; busy = "S1 E$ep" }, inCredits = true, nextBusy = busy
            )
        } } }
        rule.mainClock.advanceTimeBy(600)
        val at = rule.onNodeWithText("Next Episode · S1 E5").fetchSemanticsNode().boundsInRoot.center
        repeat(3) { rule.onRoot().performTouchInput { click(at) }; rule.mainClock.advanceTimeBy(400) }
        assertEquals(1, taps); rule.onNodeWithText("Loading S1 E5…").assertExists()
        rule.onAllNodesWithTag("player_next_episode_button").let { l -> repeat(l.fetchSemanticsNodes().size) { i -> l[i].performClick() } }
        assertEquals(1, taps); rule.mainClock.advanceTimeBy(500); shot("next_busy_controls.png")
    }

    /** The whole player: the wheel in the middle with the episode's name, then the word that it runs. */
    @Test fun thePlayerNamesWhatLoads() {
        rule.mainClock.autoAdvance = false
        rule.setContent { CinePulseTheme { CinePulseVideoPlayer(
            title = "Tantara • S1 E5", stream = old, streams = listOf(old), caption = null, captions = emptyList(), initialPositionMs = 0, isFullscreen = true, onBack = {}, onToggleFullscreen = {},
            onSelectStream = {}, onSelectCaption = {}, onProgressUpdate = { _, _ -> }, nextEpisodeLabel = "S1 E6", onNextEpisode = {}, episodeComing = "S1 E5", oldVideoStops = true, modifier = Modifier.fillMaxSize()
        ) } }
        rule.mainClock.advanceTimeBy(600)
        rule.onNodeWithText("Loading S1 E5…").assertExists(); rule.onNodeWithText("Cinedor Loading…").assertDoesNotExist(); shot("next_busy_player.png")
    }
    private fun shot(name: String) { System.getenv("SCREENSHOT_DIR")?.let { d ->
        val v = rule.activity.window.decorView; val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(android.graphics.Canvas(b))
        java.io.File(d, name).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    } }
}
