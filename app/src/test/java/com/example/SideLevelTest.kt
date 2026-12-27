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

/** A swipe on one side moves its level, and the bar shows on the other side, whole and off the buttons. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w915dp-h412dp-land-xhdpi")
class SideLevelTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val stream = StreamOption(id = "s", label = "HD", quality = "HD", url = "https://localhost/v.mp4")

    private fun show(full: Boolean, camera: androidx.core.graphics.Insets? = null, small: Int = 290) {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            CinePulseTheme {
                Box(Modifier.then(if (full) Modifier.fillMaxSize() else Modifier.fillMaxWidth().height(small.dp)).background(Brush.linearGradient(listOf(Color(0xFF16324F), Color(0xFF4A2B18)))).testTag("player")) {
                    CinedorPlayerControlsOverlay(
                        title = "Harry Potter", isPlaying = false, isBuffering = false, currentPositionMs = { 32_000L }, bufferedPositionMs = { 90_000L }, durationMs = 3_690_000L,
                        isFullscreen = full, playbackSpeed = 1f, resizeOption = VideoResizeOption.FIT, streams = listOf(stream), selectedStream = stream, captions = emptyList(), selectedCaption = null,
                        onBack = {}, onTogglePlayPause = {}, onSeekTo = {}, onSeekBy = {}, onCycleSpeed = {}, onCycleResize = {}, onToggleFullscreen = {}, onSelectStream = {}, onSelectCaption = {}
                    )
                }
            }
        }
        if (camera != null) rule.runOnUiThread {
            val v = rule.activity.window.decorView
            androidx.core.view.ViewCompat.dispatchApplyWindowInsets(v, androidx.core.view.WindowInsetsCompat.Builder().setInsets(androidx.core.view.WindowInsetsCompat.Type.displayCutout(), camera).build())
        }
        rule.mainClock.advanceTimeBy(600)
    }

    private fun swipe(right: Boolean) {
        rule.onNodeWithTag("player").performTouchInput {
            val x = width * if (right) 0.93f else 0.07f
            down(Offset(x, height * 0.62f)); repeat(12) { moveBy(Offset(0f, -20f)) }
        }
        rule.runOnUiThread { androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications() }
        rule.mainClock.advanceTimeBy(300)
    }

    private fun check(right: Boolean, name: String, room: Float = 0f) {
        swipe(right)
        val all = rule.onNodeWithTag("player").fetchSemanticsNode().boundsInRoot
        val bar = rule.onNodeWithTag("side_level", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue("$name: bar on the other side $bar", if (right) bar.right < all.width * 0.2f else bar.left > all.width * 0.8f)
        assertTrue("$name: whole $bar in $all", bar.height > 60 && bar.top > all.top && bar.bottom < all.bottom && bar.left >= room && bar.right <= all.right - room)
        // No button under it.
        rule.onAllNodes(hasClickAction(), useUnmergedTree = true).fetchSemanticsNodes().map { it.boundsInRoot }
            .filter { it.width < all.width * 0.5f }.forEach { assertFalse("$name: over a button $it / $bar", it.overlaps(bar)) }
        System.getenv("SCREENSHOT_DIR")?.let { d ->
rule.activityRule.scenario.onActivity { a ->
                val v = a.window.decorView; val b = android.graphics.Bitmap.createBitmap(v.width, v.height, android.graphics.Bitmap.Config.ARGB_8888)
                v.draw(android.graphics.Canvas(b)); java.io.File(d, "side_$name.png").outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
            }
        }
        rule.onNodeWithTag("player").performTouchInput { up() }
    }

    @Test fun volume() { show(true); check(true, "volume") }
    @Test fun brightness() { show(true); check(false, "brightness") }
    // The camera on the left, and on the right with the phone turned the other way: 48 dp either time.
    @Test fun cameraLeft() { show(true, androidx.core.graphics.Insets.of(96, 0, 0, 0)); check(true, "camera_left", 96f) }
    @Test fun cameraRight() { show(true, androidx.core.graphics.Insets.of(0, 0, 96, 0)); check(false, "camera_right", 96f) }
    @Test @Config(sdk = [35], qualifiers = "w640dp-h360dp-land-xhdpi") fun smallPhone() { show(true); check(true, "small") }
    @Test @Config(sdk = [35], qualifiers = "w640dp-h360dp-land-xhdpi") fun smallPhoneBrightness() { show(true); check(false, "small_brightness") }
    @Test @Config(sdk = [35], qualifiers = "w412dp-h915dp-port-xhdpi") fun portraitVolume() { show(false); check(true, "portrait_volume") }
    @Test @Config(sdk = [35], qualifiers = "w412dp-h915dp-port-xhdpi") fun portraitBrightness() { show(false); check(false, "portrait_brightness") }

    /** The real small player: the bar ends well above the seek bar (its line is 55 dp from the bottom). */
    private fun smallPlayer(right: Boolean, high: Int, gap: Int) {
        show(false, small = high); check(right, "small_${high}_$right")
        swipe(right)
        val bar = rule.onNodeWithTag("side_level", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue("bar ends at ${bar.bottom / 2} dp", bar.bottom / 2 <= high - 55 - gap)
    }
    @Test @Config(sdk = [35], qualifiers = "w369dp-h915dp-port-xhdpi") fun smallPlayerVolume() = smallPlayer(true, 210, 25)
    @Test @Config(sdk = [35], qualifiers = "w369dp-h915dp-port-xhdpi") fun smallPlayerBrightness() = smallPlayer(false, 210, 25)
    @Test @Config(sdk = [35], qualifiers = "w320dp-h640dp-port-xhdpi") fun narrowPhoneVolume() = smallPlayer(true, 166, 10)
    @Test @Config(sdk = [35], qualifiers = "w320dp-h640dp-port-xhdpi") fun narrowPhoneBrightness() = smallPlayer(false, 166, 10)

    @Test fun wholeScreen() {
        val w = rule.activity.window
        rule.runOnUiThread { with(PlayerWindow) { w.useWholeScreen(true) } }
        assertEquals(android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS, w.attributes.layoutInDisplayCutoutMode)
        rule.runOnUiThread { with(PlayerWindow) { w.useWholeScreen(false) } }
        assertEquals(android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT, w.attributes.layoutInDisplayCutoutMode)
    }
}
