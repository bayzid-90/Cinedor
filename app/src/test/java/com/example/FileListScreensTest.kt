package com.example

import android.graphics.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import com.example.data.model.*
import com.example.ui.components.*
import com.example.ui.theme.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*

/** The Download sheets and the player's Quality and Audio menus as they are on the screen. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "w393dp-h852dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FileListScreensTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private fun pic() = System.getenv("POSTER_DIR")?.let { BitmapFactory.decodeFile("$it/p2.png") }
    private var n = 0
    private fun f(q: String, s: Int, lang: String, size: String, fmt: String = "MKV") = StreamOption(id = "${n++}", label = "$q • Server $s", quality = q, url = "https://localhost/$n.${fmt.lowercase()}", format = fmt, audioLanguage = lang, sizeText = size)
    private val fifteen = listOf(f("1080p", 1, "Hindi", "1.6 GB", "MP4"), f("720p", 1, "Hindi", "860 MB", "MP4"),
        f("2160p", 2, "Hindi", "14.2 GB"), f("1080p", 2, "English", "4.1 GB"), f("1080p", 2, "Hindi", "2.4 GB"), f("720p", 2, "Hindi", "1.2 GB"), f("480p", 2, "Hindi", "520 MB"), f("360p", 2, "Hindi", "310 MB"),
        f("1080p", 6, "Hindi", "2.8 GB"), f("1080p", 6, "Bangla", "1.9 GB"), f("720p", 6, "Hindi", "1.1 GB"), f("480p", 6, "Hindi", "480 MB"),
        f("1080p", 7, "Bangla", "2.2 GB"), f("720p", 7, "Bangla", "950 MB"), f("480p", 7, "Bangla", "430 MB"))

    private fun show(content: @androidx.compose.runtime.Composable () -> Unit) {
        AppSettings.reset(rule.activity); AppSettings.setSnow(rule.activity, false); ThemeState.current = CinedorPalettes[1]; rule.mainClock.autoAdvance = false
        val p = pic()?.asImageBitmap()
        rule.setContent { CinePulseTheme { Box(Modifier.fillMaxSize().background(Color(0xFF0B1020))) {
            if (p != null) Image(p, null, Modifier.fillMaxWidth().height(230.dp), contentScale = ContentScale.Crop)
            Box(Modifier.align(Alignment.BottomCenter)) { content() }
        } } }
        settle()
    }
    private fun settle() = repeat(4) { rule.mainClock.advanceTimeBy(300); Thread.sleep(60); org.robolectric.shadows.ShadowLooper.idleMainLooper() }
    private fun shot(name: String) = System.getenv("SCREENSHOT_DIR")?.let { d -> rule.activityRule.scenario.onActivity { a -> val v = a.window.decorView; val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(b)); java.io.File(d, "fl_$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 90, it) } } }
    private fun texts() = rule.onAllNodes(hasText("", substring = true), useUnmergedTree = true).fetchSemanticsNodes().flatMap { it.config.getOrElseNullable(androidx.compose.ui.semantics.SemanticsProperties.Text) { null }.orEmpty().map { t -> t.text } }
    private fun scrollTo(t: String) { scrollUntil(hasText(t)) }
    /** With the clock held still, so by the finger. */
    private fun scrollUntil(m: SemanticsMatcher) { var i = 0; while (rule.onAllNodes(m).fetchSemanticsNodes().isEmpty() && i++ < 12) { rule.onAllNodes(hasScrollToNodeAction()).onLast().performTouchInput { swipeUp(startY = height * 0.8f, endY = height * 0.35f, durationMillis = 300) }; settle() }; assertTrue("not reached", rule.onAllNodes(m).fetchSemanticsNodes().isNotEmpty()) }

    private fun badges() = texts().filter { it.matches(Regex("\\d+p")) }

    @Test fun film() {
        show { MovieDownloadBody("Spider-Man: Brand New Day", fifteen, emptyList(), "", {}) }; shot("movie")
        // 15 files of 4 servers: each quality once in a language, the biggest file of it, no server names.
        rule.onNodeWithText("9 files").assertExists(); rule.onNodeWithText("Download · 2160p · 14.2 GB").assertExists(); rule.onNodeWithText("2.8 GB").assertExists(); rule.onNodeWithText("1.6 GB").assertDoesNotExist()
        scrollTo("430 MB"); assertFalse(texts().any { it.startsWith("Cinedor ") }); shot("movie_end")
    }

    @Test fun doubledSizesAreOneRow() {
        val l = listOf("2160p" to "18.2 GB", "2160p" to "18.2 GB", "1080p" to "2.4 GB", "1080p" to "2.4 GB", "720p" to "1.5 GB", "720p" to "1.5 GB", "480p" to "428 MB", "480p" to "428 MB").mapIndexed { i, (q, z) -> f(q, 1 + i % 2, "Hindi", z, "MP4") } + f("Best", 7, "Hindi", "")
        show { MovieDownloadBody("AOT: Aakasamlo Oka Tara", l, emptyList(), "", {}) }; shot("once")
        rule.onNodeWithText("4 files").assertExists(); assertEquals(listOf("2160p", "1080p", "720p", "480p"), badges())
    }

    @Test fun oneLanguage() {
        show { MovieDownloadBody("Spider-Man: Brand New Day", fifteen, emptyList(), "", {}) }
        rule.onAllNodesWithText("Bangla").onFirst().performClick(); settle(); shot("bangla")
        rule.onNodeWithText("3 files").assertExists(); assertEquals(listOf("1080p", "720p", "480p"), badges())
        assertEquals("Only the chip", 1, texts().count { it == "Hindi" }); rule.onNodeWithText("Download · 1080p · 2.2 GB").assertExists()
        rule.onNodeWithText("430 MB").performClick(); settle(); rule.onNodeWithText("Download · 480p · 430 MB").assertExists()
    }

    @Test fun theHindiCopyOpensOnHindi() { show { MovieDownloadBody("Spider-Man [Hindi]", fifteen, emptyList(), "", {}) }; rule.onNodeWithText("5 files").assertExists(); rule.onNodeWithText("9 files").assertDoesNotExist() }

    @Test fun whatIsPickedStaysWhileMoreCome() {
        val st = androidx.compose.runtime.mutableStateOf(fifteen.take(2))
        show { MovieDownloadBody("Spider-Man", st.value, emptyList(), "", {}, loading = st.value.size < 15) }
        rule.onNodeWithText("Finding files on all servers…").assertExists(); rule.onNodeWithText("860 MB").performClick(); settle()
        // 720p stays picked; the better 720p file stands for it now.
        rule.runOnUiThread { st.value = fifteen }; settle(); rule.onNodeWithText("Download · 720p · 1.2 GB").assertExists(); rule.onNodeWithText("9 files").assertExists()
    }

    @Test @Config(qualifiers = "w320dp-h640dp-xhdpi") fun smallPhone() { show { MovieDownloadBody("Spider-Man: Brand New Day", fifteen + f("1080p", 2, "", "900 MB"), emptyList(), "", {}) }; scrollTo("Language not given"); shot("small") }

    @Test fun series() {
        val eps = (1..10).map { EpisodeInfo(season = 1, episode = it, title = "Episode $it") }
        show { EpisodeDownloadBody("Ray Gunn", "", listOf(SeasonInfo(1, "Season 1", eps)), 1, 1, fifteen.take(3), emptyList(), { _, _ -> fifteen to emptyList() }, onDismiss = {}) }
        rule.onNodeWithText("All S1 (10)").performClick(); settle(); shot("series")
        rule.onNodeWithText("10 of 10 selected").assertExists(); rule.onNodeWithText("9 files").assertExists(); rule.onNodeWithTag("dl_ep_1_3").assertDoesNotExist()
        rule.onNodeWithTag("dl_episodes").performClick(); settle(); rule.onNodeWithTag("dl_ep_1_3").performClick(); settle(); rule.onNodeWithText("9 of 10 selected").assertExists(); rule.onNodeWithText("Download 9 episodes").assertExists()
    }

    private val chosen = ArrayList<String>()
    private fun player(tracks: Boolean, open: String) {
        AppSettings.reset(rule.activity); AppSettings.setSnow(rule.activity, false); ThemeState.current = CinedorPalettes[1]; rule.mainClock.autoAdvance = false
        val p = pic()?.let { Bitmap.createBitmap(it, 0, 130, it.width, it.width * 9 / 20).asImageBitmap() }
        val main = StreamOption(id = "a", label = "Auto • Server 2", quality = "Auto", url = "https://localhost/a.m3u8", format = "HLS", audioLanguage = "Hindi")
        val streams = listOf(main) + fifteen
        fun t(l: String, audio: Boolean, on: Boolean) = PlayerTrackOption(l, l, audio, on, 0, 0)
        rule.setContent { CinePulseTheme { Box(Modifier.fillMaxSize().background(Color.Black)) {
            if (p != null) Image(p, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            CinedorPlayerControlsOverlay(title = "Spider-Man: Brand New Day", isPlaying = true, isBuffering = false, currentPositionMs = { 1_335_000L }, bufferedPositionMs = { 1_600_000L }, durationMs = 3_655_000L, isFullscreen = true, playbackSpeed = 1f, resizeOption = VideoResizeOption.FIT,
                streams = streams, selectedStream = if (tracks) main else fifteen[4], captions = emptyList(), selectedCaption = null, videoTracks = if (tracks) listOf(t("1080p", false, true), t("720p", false, false), t("480p", false, false)) else emptyList(), playingHeight = 720,
                audioTracks = listOf("French", "Latin Spanish", "Hindi", "English").map { t(it, true, it == "Hindi") }, dubLanguages = listOf("Original", "Hindi", "English", "French"), currentDub = "Hindi",
                onSelectVideoTrack = { chosen += "level " + it?.label }, onSelectTrack = { chosen += "sound " + it.label }, onPickDub = { chosen += "dub $it" },
                onBack = {}, onTogglePlayPause = {}, onSeekTo = {}, onSeekBy = {}, onCycleSpeed = {}, onCycleResize = {}, onToggleFullscreen = {}, onSelectStream = { chosen += it.label }, onSelectCaption = {})
        } } }
        settle(); rule.onNodeWithTag(open).performClick(); settle()
    }

    @Test @Config(qualifiers = "w915dp-h412dp-land-xhdpi") fun qualityOnceAndSource() {
        player(true, "player_quality_button"); shot("q1")
        listOf("Auto · 720p", "4K", "1080p", "720p", "480p").forEach { assertEquals(it, 1, rule.onAllNodesWithText(it).fetchSemanticsNodes().size) }
        scrollUntil(hasTestTag("player_source_button")); rule.onNodeWithTag("player_source_button").performClick(); settle(); shot("q2")
        assertEquals(listOf("Cinedor 1", "Cinedor 2", "Cinedor 3"), texts().filter { it.startsWith("Cinedor ") })
        rule.onNodeWithText("Cinedor 2").performClick(); settle(); assertEquals(listOf("720p • Server 6"), chosen)
    }
    @Test @Config(qualifiers = "w915dp-h412dp-land-xhdpi") fun aLevelInsideTheVideoIsUsedFirst() { player(true, "player_quality_button"); rule.onNodeWithText("1080p").performClick(); settle(); assertEquals(listOf("level 1080p"), chosen) }
    @Test @Config(qualifiers = "w915dp-h412dp-land-xhdpi") fun aFileChangesToAnotherFile() { player(false, "player_quality_button"); rule.onNodeWithText("Auto · 720p").assertExists(); rule.onNodeWithText("720p").performClick(); settle(); assertEquals(listOf("720p • Server 2"), chosen) }
    @Test @Config(qualifiers = "w915dp-h412dp-land-xhdpi") fun soundOnce() {
        player(true, "player_audio_button"); shot("a1")
        assertEquals("Once in the menu, once on the button", 2, texts().count { it == "Hindi" }); rule.onNode(hasText("Hindi") and hasTestTag("player_audio_button")).assertExists(); assertEquals(1, rule.onAllNodesWithContentDescription("Selected", useUnmergedTree = true).fetchSemanticsNodes().size)
        rule.onNodeWithText("English").performClick(); settle(); assertEquals(listOf("sound English"), chosen)
    }
    private val saying = androidx.compose.runtime.mutableStateOf("Bangla")
    private var says: String get() = saying.value; set(v) { saying.value = v }
    private fun bar(next: Boolean, shotName: String) {
        AppSettings.reset(rule.activity); AppSettings.setSnow(rule.activity, false); ThemeState.current = CinedorPalettes[1]; rule.mainClock.autoAdvance = false
        val p = pic()?.let { Bitmap.createBitmap(it, 0, 130, it.width, it.width * 9 / 20).asImageBitmap() }
        rule.setContent { CinePulseTheme { Box(Modifier.fillMaxSize().background(Color.Black)) {
            if (p != null) Image(p, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            val s = StreamOption(id = "a", label = "Auto", quality = "Auto", url = "https://localhost/a.m3u8", format = "HLS", audioLanguage = says)
            CinedorPlayerControlsOverlay(title = "Spider-Man: Brand New Day [$says]", isPlaying = false, isBuffering = false, currentPositionMs = { 1_335_000L }, bufferedPositionMs = { 1_600_000L }, durationMs = 3_655_000L, isFullscreen = true, playbackSpeed = 1f, resizeOption = VideoResizeOption.FIT,
                streams = listOf(s), selectedStream = s, captions = emptyList(), selectedCaption = null, nextEpisodeLabel = if (next) "S1 E10" else null, onNextEpisode = if (next) ({}) else null,
                onBack = {}, onTogglePlayPause = {}, onSeekTo = {}, onSeekBy = {}, onCycleSpeed = {}, onCycleResize = {}, onToggleFullscreen = {}, onSelectStream = {}, onSelectCaption = {})
        } } }
        settle()
        listOf("Bangla", "Brazilian Portuguese", "Dual Audio").forEach { l ->
            rule.runOnUiThread { says = l; androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications() }; settle(); shot(shotName + "_" + l.take(4))
            val name = when (l) { "Bangla" -> "Bangla"; "Dual Audio" -> "Audio"; else -> "Portuguese" }
            rule.onNode(hasText(name) and hasTestTag("player_audio_button")).assertExists()
            // Everything in the bar is whole and nothing lies on its neighbour.
            val d = rule.activity.resources.displayMetrics.density
            val b = listOf("lock", "zoom", "quality", "audio", "caption", "next_episode", "fullscreen").mapNotNull { rule.onAllNodesWithTag("player_${it}_button").fetchSemanticsNodes().firstOrNull()?.let { n -> it to n } }
            assertEquals(if (next) 7 else 6, b.size)
            b.zipWithNext { (_, x), (k, y) -> assertTrue("$k", x.boundsInRoot.right <= y.boundsInRoot.left + 1) }
            assertTrue(b.last().second.boundsInRoot.right <= rule.activity.window.decorView.width)
            listOf("Lock", "Resize · Fit", "Quality", "Subtitles", "Exit").forEach { t -> val r = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
                rule.onNodeWithText(t, useUnmergedTree = true).fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action!!.invoke(r)
                assertTrue("$t is cut", r.single().getLineRight(0) - r.single().getLineLeft(0) <= r.single().size.width + d) }
        }
    }
    @Test @Config(qualifiers = "w892dp-h401dp-land-xhdpi") fun theAudioButtonSaysTheLanguage() = bar(false, "lang")
    @Test @Config(qualifiers = "w892dp-h401dp-land-xhdpi") fun alsoWithTheNextEpisode() = bar(true, "lang_next")
    @Test @Config(qualifiers = "w640dp-h360dp-land-xhdpi") fun alsoOnASmallPhone() = bar(true, "lang_small")
    @Test @Config(qualifiers = "w640dp-h360dp-land-xhdpi") fun alsoOnASmallPhoneFilm() = bar(false, "lang_smallf")
    @Test fun smallPlayerMenu() {
        player(true, "player_quality_button"); shot("q_small"); rule.onNodeWithText("Auto · 720p").assertExists()
    }
}
