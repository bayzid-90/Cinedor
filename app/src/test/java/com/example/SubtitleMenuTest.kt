package com.example

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import com.example.data.model.StreamOption
import com.example.ui.components.CinedorPlayerControlsOverlay
import com.example.ui.components.PlayerWindow
import com.example.ui.components.VideoResizeOption
import com.example.ui.theme.CinePulseTheme
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The subtitles menu in the small player shows three whole lines; size and position are behind "Style". */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h852dp-port-xhdpi")
class SubtitleMenuTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val stream = StreamOption(id = "s", label = "HD", quality = "HD", url = "https://localhost/v.mp4")
    private val caps = listOf("English", "Bangla", "Hindi", "Arabic").map { com.example.data.model.CaptionTrack(it, it.take(2).lowercase(), it, "https://localhost/$it.srt") }
    private val picked = ArrayList<String?>()

    private fun open(high: Int, full: Boolean = false) {
        com.example.ui.components.AppSettings.reset(rule.activity)
        rule.setContent { CinePulseTheme { Box(Modifier.then(if (full) Modifier.fillMaxSize() else Modifier.padding(horizontal = 10.dp).fillMaxWidth().height(high.dp)).background(Color.Black).testTag("player")) {
            CinedorPlayerControlsOverlay(
                title = "Harry Potter", isPlaying = false, isBuffering = false, currentPositionMs = { 32_000L }, bufferedPositionMs = { 90_000L }, durationMs = 3_690_000L,
                isFullscreen = full, playbackSpeed = 1f, resizeOption = VideoResizeOption.FIT, streams = listOf(stream), selectedStream = stream, captions = caps, selectedCaption = caps[0],
                onBack = {}, onTogglePlayPause = {}, onSeekTo = {}, onSeekBy = {}, onCycleSpeed = {}, onCycleResize = {}, onToggleFullscreen = {}, onSelectStream = {}, onSelectCaption = { picked += it?.label }
            )
        } } }
        rule.onNodeWithTag("player_caption_button").performClick(); rule.waitForIdle()
    }
    private fun wholeLines(): List<String> {
        val box = rule.onNodeWithTag("player").getBoundsInRoot()
        return (listOf("Off") + caps.map { it.label } + "AI Translate").filter { t ->
            rule.onAllNodesWithText(t).fetchSemanticsNodes().isNotEmpty() && rule.onNodeWithText(t).getBoundsInRoot().let { (it.bottom - it.top).value >= 43f && it.bottom <= box.bottom }
        }
    }

    @Test fun threeLinesAtOnce() { open(210); assertEquals(listOf("Off", "English", "Bangla"), wholeLines()); rule.onNodeWithText("Size").assertDoesNotExist() }
    @Test @Config(sdk = [35], qualifiers = "w320dp-h640dp-port-xhdpi") fun twoLinesOnANarrowPhone() { open(166); assertEquals(listOf("Off", "English"), wholeLines()) }

    @Test fun everyLineCanBeReachedAndPicked() {
        open(210)
        rule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("+ Add file")); rule.onNodeWithText("+ Add file").assertIsDisplayed(); rule.onNodeWithText("AI Translate").assertIsDisplayed()
        rule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Hindi")); rule.onNodeWithText("Hindi").performClick(); rule.waitForIdle()
        assertEquals(listOf<String?>("Hindi"), picked); rule.onNodeWithText("Subtitles").assertDoesNotExist()
    }

    @Test fun styleShowsSizeAndPosition() {
        open(210); rule.onNodeWithTag("caption_style_button", useUnmergedTree = true).performClick(); rule.waitForIdle()
        for (t in listOf("Size", "XL", "Background", "Position", "Top")) rule.onNodeWithText(t).assertIsDisplayed()
        rule.onNodeWithText("English").assertDoesNotExist()
        rule.onNodeWithText("XL").performClick(); rule.waitForIdle(); assertEquals(3, com.example.ui.components.AppSettings.subtitleSize)
        rule.onNodeWithTag("caption_style_button", useUnmergedTree = true).performClick(); rule.waitForIdle(); rule.onNodeWithText("English").assertExists()
        com.example.ui.components.AppSettings.reset(rule.activity)
    }

    @Test @Config(sdk = [35], qualifiers = "w915dp-h412dp-land-xhdpi") fun fullScreenStaysAsItWas() {
        open(0, true); rule.onNodeWithTag("caption_style_button", useUnmergedTree = true).assertDoesNotExist(); rule.onNodeWithText("English").assertExists()
    }
}
