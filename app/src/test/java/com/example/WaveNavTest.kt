package com.example

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.example.ui.components.CinedorNavDestination
import com.example.ui.components.CinedorPremium3DNavBar
import com.example.ui.components.inBar
import com.example.ui.theme.CinePulseTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The bottom bar: the ball goes to the tab that is tapped, one ball at a time. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h740dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WaveNavTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private var open by mutableStateOf<CinedorNavDestination?>(CinedorNavDestination.HOME)
    private var behind = 0
    private var taps = 0

    private fun show() = rule.setContent {
        CinePulseTheme { Box(Modifier.fillMaxSize().clickable { behind++ }) {
            CinedorPremium3DNavBar(open, null, { open = it; taps++ }, Modifier.align(Alignment.BottomCenter))
        } }
    }
    private fun ballX() = rule.onNodeWithTag("nav_ball").getUnclippedBoundsInRoot().let { (it.left + it.right).value / 2 }
    private fun tabX(d: CinedorNavDestination) = rule.onNodeWithTag(d.tag).getUnclippedBoundsInRoot().let { (it.left + it.right).value / 2 }

    @Test fun ballGoesToEveryTappedTab() {
        show()
        (CinedorNavDestination.entries.filter { it.inBar() } + CinedorNavDestination.HOME).forEach { d ->
            rule.onNodeWithTag(d.tag).performClick(); rule.waitForIdle()
            assertEquals(d, open)
            rule.onNodeWithTag(d.tag).assertIsSelected()
            assertEquals("ball over ${d.label}", tabX(d), ballX(), 1f)
        }
    }

    @Test fun ballIsOnTheWayInTheMiddleOfTheMove() {
        show(); rule.waitForIdle(); rule.mainClock.autoAdvance = false
        rule.runOnUiThread { open = CinedorNavDestination.ME }
        val xs = (1..45).map { rule.mainClock.advanceTimeByFrame(); org.robolectric.shadows.ShadowLooper.idleMainLooper(); ballX() }
        assertTrue("$xs", xs.distinct().size > 12 && xs.zipWithNext().all { (l, r) -> r >= l - 0.1f })
        assertEquals(tabX(CinedorNavDestination.ME), xs.last(), 1f)
    }

    @Test fun noBallOnSearch() {
        show(); open = null; rule.waitForIdle()
        rule.onNodeWithTag("nav_ball").assertDoesNotExist()
        open = CinedorNavDestination.ANIME; rule.waitForIdle()
        assertEquals(tabX(CinedorNavDestination.ANIME), ballX(), 1f)
    }

    @Test fun topOfTheBallDoesNotTouchThePosterUnderIt() {
        show()
        rule.onNodeWithTag("nav_ball").performTouchInput { down(Offset(width / 2f, height * 0.2f)); up() }
        rule.waitForIdle()
        assertEquals(0, behind); assertEquals(1, taps)
    }

    @Test fun namesDoNotTouchEachOther() {
        show()
        val b = CinedorNavDestination.entries.filter { it.inBar() }.map { rule.onNodeWithText(it.label, useUnmergedTree = true).getUnclippedBoundsInRoot() }
        b.zipWithNext { l, r -> assertTrue("${l.right} ${r.left}", l.right <= r.left) }
        assertTrue(b.first().left.value > 18 && b.last().right.value < 342)
    }
}
