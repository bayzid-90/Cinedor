package com.example

import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.example.data.model.StreamOption
import com.example.ui.components.CinedorPlayerControlsOverlay
import com.example.ui.components.VideoResizeOption
import com.example.ui.theme.CinePulseTheme
import org.junit.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The name shown on the picture is the one on the Resize button (online and downloaded videos share these buttons). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w915dp-h412dp-land-xhdpi")
class ResizeLabelTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private var mode by mutableStateOf(VideoResizeOption.FIT)
    private val stream = StreamOption(id = "s", label = "HD", quality = "HD", url = "https://localhost/v.mp4")

    private fun same(name: String) {
        rule.mainClock.advanceTimeBy(400)
        rule.onNodeWithText("Resize · $name").assertExists(); rule.onNodeWithText("Display: $name").assertExists()
    }

    @Test fun bothSayTheSame() {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            CinePulseTheme {
                CinedorPlayerControlsOverlay(
                    title = "Film", isPlaying = false, isBuffering = false, currentPositionMs = { 1000L }, bufferedPositionMs = { 2000L }, durationMs = 60_000L,
                    isFullscreen = true, playbackSpeed = 1f, resizeOption = mode, streams = listOf(stream), selectedStream = stream, captions = emptyList(), selectedCaption = null,
                    onBack = {}, onTogglePlayPause = {}, onSeekTo = {}, onSeekBy = {}, onCycleSpeed = {}, onCycleResize = { mode = mode.next() }, onToggleFullscreen = {},
                    onSelectStream = {}, onSelectCaption = {}, onSetResize = { mode = it }
                )
            }
        }
        rule.mainClock.advanceTimeBy(600)
        repeat(4) { rule.onNodeWithTag("player_zoom_button").performClick(); same(mode.label) }
        // A pinch changes it from outside.
        rule.runOnUiThread { mode = VideoResizeOption.ZOOM; androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications() }; same("Zoom")
    }
}
