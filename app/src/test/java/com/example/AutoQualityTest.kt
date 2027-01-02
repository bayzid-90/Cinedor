package com.example

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.example.data.model.StreamOption
import com.example.data.remote.MultiNet
import com.example.ui.components.*
import com.example.ui.theme.CinePulseTheme
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** "Auto" is there in every language, also when the qualities are separate files. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w915dp-h412dp-land-xhdpi")
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
class AutoQualityTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private fun f(q: String, lang: String, server: Int = 2, format: String = "MP4") = StreamOption("$server$q$lang", "$q • Server $server", q,
        "https://s$server.example/$q-$lang.${if (format == "HLS") "m3u8" else "mp4"}", format, lang)
    private val korean = listOf(f("1080p", "Korean"), f("720p", "Korean"))
    private val english = listOf(f("1080p", "English"), f("720p", "English"), f("480p", "English"))
    private val all = korean + english + f("Auto", "Hindi", format = "HLS") + f("1080p", "Hindi")

    @Before fun up() { MultiNet.pretend = false; SoundPick.reset(); AutoQuality.forget() }
    @After fun down() { MultiNet.pretend = null; SoundPick.reset(); AutoQuality.forget() }
    private fun speed(mbit: Double) { AutoQuality.forget(); AutoQuality.saw((mbit * 1_000_000).toLong()) }

    @Test fun startsInWhatTheInternetCarries() {
        assertEquals("not known yet", "1080p", AutoQuality.start(english)!!.quality)
        speed(20.0); assertEquals("1080p", AutoQuality.start(english)!!.quality)
        speed(4.0); assertEquals("720p", AutoQuality.start(english)!!.quality); assertEquals("720p", PremiumAccess.preferred(english)!!.quality)
        speed(1.5); assertEquals("480p", AutoQuality.start(english)!!.quality)
        speed(0.3); assertEquals("the smallest there is", "720p", AutoQuality.start(korean)!!.quality)
        assertEquals("only one quality", "1080p", AutoQuality.start(korean.take(1))!!.quality)
        speed(90.0); assertEquals("4K only by hand", "1080p", AutoQuality.start(listOf(f("2160p", "English")) + english)!!.quality)
        speed(1.5); assertEquals("never another language", "Korean", AutoQuality.start(all)!!.audioLanguage)
        assertNull("live TV as before", AutoQuality.start(listOf(f("720p", "").copy(label = "Live 720p"))))
        MultiNet.pretend = true; speed(90.0); assertEquals("mobile data", "720p", AutoQuality.start(english)!!.quality)
    }

    @Test fun downWhenStuckAndUpOnlyOnce() {
        speed(20.0)
        assertEquals("480p", AutoQuality.lighter(all, english[0], 1_400_000)!!.quality); assertEquals("720p", AutoQuality.lighter(all, english[0], 4_000_000)!!.quality)
        assertNull("the smallest one", AutoQuality.lighter(all, english[2], 100_000)); assertEquals("Korean", AutoQuality.lighter(all, korean[0], 100_000)!!.audioLanguage)
        assertEquals("1080p", AutoQuality.higher(all, english[1])!!.quality); assertNull("tried already", AutoQuality.higher(all, english[1]))
        speed(20.0); AutoQuality.fell(english[0]); assertNull("it was too big a moment ago", AutoQuality.higher(all, english[1])); assertEquals("720p", AutoQuality.higher(all, english[2])!!.quality)
        speed(20.0); AutoQuality.byHand = true; assertNull("picked by hand", AutoQuality.higher(all, english[1]))
    }

    @Test fun anotherLanguageFollowsTheSpeed() {
        speed(4.0); assertEquals(english[1], SoundPick.link(all, "English", korean[0]))
        AutoQuality.byHand = true; assertEquals("1080p stays 1080p", english[0], SoundPick.link(all, "English", korean[0]))
    }

    private fun settle() { rule.mainClock.advanceTimeBy(900); org.robolectric.shadows.ShadowLooper.idleMainLooper(); rule.mainClock.advanceTimeBy(300) }
    private fun shot(n: String) { val d = System.getenv("SCREENSHOT_DIR") ?: return
        val v = rule.activity.window.decorView; val b = android.graphics.Bitmap.createBitmap(v.width, v.height, android.graphics.Bitmap.Config.ARGB_8888)
        v.draw(android.graphics.Canvas(b)); java.io.File(d).mkdirs(); java.io.File(d, "auto_$n.png").outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) } }
    private var playing by mutableStateOf(korean[0]); private val chosen = ArrayList<StreamOption>()
    private fun menu() { rule.onNodeWithTag("player_quality_button").performClick(); settle() }

    @Test fun autoInEveryLanguagesMenu() {
        com.example.ui.theme.ThemeState.current = com.example.ui.theme.CinedorPalettes[7]; rule.mainClock.autoAdvance = false; speed(4.0)
        rule.setContent { CinePulseTheme { Box(Modifier.fillMaxSize().background(Color(0xFF23262B))) {
            CinedorPlayerControlsOverlay(title = "All of Us Are Dead • S1 E1", isPlaying = false, isBuffering = false, currentPositionMs = { 29_000L }, bufferedPositionMs = { 90_000L }, durationMs = 3_981_000L,
                isFullscreen = true, playbackSpeed = 1f, resizeOption = VideoResizeOption.FIT, streams = all, selectedStream = playing, captions = emptyList(), selectedCaption = null,
                playingHeight = QualityLadder.valueOf(playing), dubLanguages = listOf("Korean", "English", "Hindi"), currentDub = playing.audioLanguage, nextEpisodeLabel = "S1 E2", onNextEpisode = {},
                onBack = {}, onTogglePlayPause = {}, onSeekTo = {}, onSeekBy = {}, onCycleSpeed = {}, onCycleResize = {}, onToggleFullscreen = {}, onSelectStream = { chosen += it; playing = it }, onSelectCaption = {})
        } } }
        settle(); menu(); shot("korean")
        rule.onNodeWithText("Auto · 1080p").assertExists(); rule.onNodeWithText("1080p").assertExists(); rule.onNodeWithText("720p").assertExists()
        // The quality Auto plays already, now by hand: nothing loads again.
        rule.onNodeWithText("1080p").performClick(); settle(); assertTrue(AutoQuality.byHand); assertTrue(chosen.isEmpty())
        // Back to Auto: the internet carries 720p.
        menu(); rule.onNodeWithText("Auto").performClick(); settle(); assertFalse(AutoQuality.byHand); assertEquals(listOf(korean[1]), chosen)
        rule.runOnUiThread { playing = english[1] }; settle(); menu(); shot("english")
        listOf("Auto · 720p", "1080p", "720p", "480p").forEach { rule.onNodeWithText(it).assertExists() }
        rule.onNodeWithText("480p").performClick(); settle(); assertTrue(AutoQuality.byHand); assertEquals(english[2], chosen.last())
    }
}
