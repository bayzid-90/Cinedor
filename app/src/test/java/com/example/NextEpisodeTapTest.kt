package com.example

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import com.example.data.model.StreamOption
import com.example.ui.components.CinedorPlayerControlsOverlay
import com.example.ui.components.VideoResizeOption
import com.example.ui.theme.CinePulseTheme
import org.junit.*
import org.junit.Assert.assertEquals
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The big Next Episode button of the credits, tapped with a finger (touches go to whatever lies on top). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w873dp-h393dp-land-xhdpi")
class NextEpisodeTapTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private var opened = 0
    private var under = 0
    private var credits by mutableStateOf(true)
    private val stream = StreamOption(id = "s", label = "HD", quality = "HD", url = "https://localhost/v.mp4")

    private fun show(full: Boolean) {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            CinePulseTheme {
                Box(Modifier.fillMaxSize().background(Color.Black)) {
                    // Where the button used to be: under the controls.
                    Text("Under", Modifier.align(Alignment.CenterEnd).clickable { under++ }.padding(30.dp))
                    CinedorPlayerControlsOverlay(
                        title = "Wolf King • S1 E1", isPlaying = true, isBuffering = false, currentPositionMs = { 1_889_000L }, bufferedPositionMs = { 1_900_000L }, durationMs = 1_927_000L,
                        isFullscreen = full, playbackSpeed = 1f, resizeOption = VideoResizeOption.ZOOM, streams = listOf(stream), selectedStream = stream, captions = emptyList(), selectedCaption = null,
                        onBack = {}, onTogglePlayPause = {}, onSeekTo = {}, onSeekBy = {}, onCycleSpeed = {}, onCycleResize = {}, onToggleFullscreen = {},
                        onSelectStream = {}, onSelectCaption = {}, nextEpisodeLabel = "S1 E2", onNextEpisode = { opened++ }, inCredits = credits
                    )
                }
            }
        }
        rule.mainClock.advanceTimeBy(600)
    }
    private val big get() = rule.onNodeWithText("Next Episode · S1 E2")
    private fun touch(n: SemanticsNodeInteraction) { n.performTouchInput { click() }; rule.mainClock.advanceTimeBy(700) }

    @Test fun oneTapOpensTheNextEpisode() {
        show(true)
        System.getenv("SCREENSHOT_DIR")?.let { d ->
            val v = rule.activity.window.decorView
            val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(android.graphics.Canvas(b))
            java.io.File(d, "next_episode.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        touch(big); assertEquals(1, opened)
    }

    @Test fun aButtonUnderTheControlsGetsNoTouch() { show(true); touch(rule.onNodeWithText("Under")); assertEquals(0, under) }

    @Test fun alsoWhileTheControlsAreHidden() {
        show(true)
        rule.onRoot().performTouchInput { click(Offset(width * 0.5f, height * 0.25f)) }; rule.mainClock.advanceTimeBy(1_000)
        rule.onNodeWithText("Next · S1 E2").assertDoesNotExist()
        touch(big); assertEquals(1, opened)
    }

    @Test @Config(sdk = [35], qualifiers = "w393dp-h221dp-xhdpi") fun inTheSmallPlayerToo() { show(false); touch(big); assertEquals(1, opened) }

    @Test fun onlyInTheCredits() { credits = false; show(true); big.assertDoesNotExist() }
}
