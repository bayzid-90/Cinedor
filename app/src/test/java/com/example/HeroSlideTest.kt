package com.example
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.data.model.MediaItem
import com.example.ui.components.HeroBannerCarousel
import com.example.ui.theme.CinePulseTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The Home slider never stands still between two posters. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-420dpi")
class HeroSlideTest {
    @get:Rule val rule = createComposeRule()
    private fun m(i: Int) = MediaItem(id = "$i", title = "Film$i", source = "moviebox")
    private fun left(i: Int) = rule.onNodeWithText("Film$i").fetchSemanticsNode().positionInRoot.x
    private fun show(items: () -> List<MediaItem>, at: Pair<Int, Float> = 0 to 0f) {
        rule.mainClock.autoAdvance = false
        rule.setContent { CinePulseTheme { HeroBannerCarousel(items(), emptySet(), {}, {}, startAt = at) } }
        rule.mainClock.advanceTimeBy(50)
    }

    @Test fun openedHalfwayGoesToTheNearerPoster() {
        show({ (1..5).map(::m) }, 1 to 0.3f)
        rule.mainClock.advanceTimeBy(800); val stood = left(2)
        rule.mainClock.advanceTimeBy(1_000); assertEquals(stood, left(2), 1f)
        rule.mainClock.advanceTimeBy(5_000); assertEquals("the next poster stands at the same place", stood, left(3), 1f)
    }

    @Test fun aListThatChangesMidSlideDoesNotStopIt() {
        var n by mutableIntStateOf(5)
        show({ (1..n).map(::m) }); val home = left(1)
        rule.mainClock.advanceTimeBy(5_150); assertTrue("moving", left(1) < home - 20f)
        n = 7; rule.mainClock.advanceTimeBy(900); assertEquals(home, left(2), 1f)
        rule.mainClock.advanceTimeBy(5_900); assertEquals(home, left(3), 1f)
    }

    @Test fun aFingerStillMovesIt() {
        show({ (1..5).map(::m) }); val home = left(1)
        rule.onRoot().performTouchInput { swipeLeft(startX = width * .8f, endX = width * .2f, durationMillis = 120) }
        rule.mainClock.advanceTimeBy(1_500); assertEquals(home, left(2), 1f)
    }
}
