package com.example

import androidx.activity.ComponentActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.example.ui.components.LocalSilk
import com.example.ui.components.Silk
import com.example.ui.components.SilkIn
import com.example.ui.components.SilkPages
import com.example.ui.components.SilkStage
import com.example.ui.components.SilkWhen
import com.example.ui.components.silk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The movement every page opens with. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w393dp-h873dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SilkTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private var stage: SilkStage? = null
    private var page by mutableStateOf("a")
    private var taps by mutableIntStateOf(0)

    private fun go(to: String) { page = to; androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications() }

    private fun show() = rule.setContent {
        SilkPages(page, if (page == "a") 0 else 1, Modifier.fillMaxSize()) {
            stage = LocalSilk.current
            key(page) { Column { Text("page $page", Modifier.silk()); Box(Modifier.silk().size(80.dp).testTag("do_$page").clickable { taps++ }) } }
        }
    }

    @Test fun partsComeOneAfterAnotherAndEndInPlace() {
        for (y in listOf(0f, 0.5f, 1f)) for (x in listOf(0f, 1f)) {
            val w = Silk.waitOf(x, y)
            assertEquals(0f, Silk.settle(0f, w)); assertEquals(1f, Silk.settle(Silk.END, w)); assertEquals(1f, Silk.seen(Silk.END, w))
        }
        assertTrue("The top comes first", Silk.waitOf(0f, 0f) < Silk.waitOf(0f, 0.6f))
        assertTrue("Not a long wait", Silk.END <= 620f)
    }

    @Test fun nothingMovesUntilThePageChangesAndItEnds() {
        rule.mainClock.autoAdvance = false
        show(); rule.mainClock.advanceTimeByFrame()
        assertFalse(stage!!.running)
        go("b"); rule.mainClock.advanceTimeBy(50)
        assertTrue(stage!!.running); assertFalse(stage!!.back)
        rule.mainClock.advanceTimeBy(900)
        assertFalse(stage!!.running)
        go("a"); rule.mainClock.advanceTimeBy(50)
        assertTrue("Back goes the other way", stage!!.back)
        rule.mainClock.advanceTimeBy(900); assertFalse(stage!!.running)
    }

    @Test fun aTapWorksWhileThePageStillSettles() {
        rule.mainClock.autoAdvance = false
        show(); rule.mainClock.advanceTimeByFrame()
        go("b"); rule.mainClock.advanceTimeBy(100)
        assertTrue(stage!!.running)
        rule.onNodeWithTag("do_b").performClick(); rule.mainClock.advanceTimeBy(60)
        assertEquals(1, taps)
        rule.onNodeWithText("page a").assertDoesNotExist()
    }

    @Test fun quickTapsLeaveTheLastPage() {
        show()
        rule.mainClock.autoAdvance = false
        repeat(6) { go(if (it % 2 == 0) "b" else "a"); rule.mainClock.advanceTimeBy(48) }
        go("b"); rule.mainClock.autoAdvance = true; rule.waitForIdle()
        rule.onNodeWithText("page b").assertExists(); assertFalse(stage!!.running)
    }

    @Test fun phonesWithoutAnimationsSeeThePageAtOnce() {
        android.animation.ValueAnimator::class.java.getMethod("setDurationScale", Float::class.javaPrimitiveType).invoke(null, 0f)
        try {
            show(); page = "b"; rule.waitForIdle()
            assertFalse(stage!!.running); rule.onNodeWithText("page b").assertExists()
        } finally { android.animation.ValueAnimator::class.java.getMethod("setDurationScale", Float::class.javaPrimitiveType).invoke(null, 1f) }
    }

    @Test fun titlesThatComeLaterSettleInToo() {
        var here by mutableStateOf(false)
        rule.mainClock.autoAdvance = false
        rule.setContent { SilkIn { stage = LocalSilk.current; SilkWhen(here); Text("name", Modifier.silk()); if (here) Text("film", Modifier.silk()) } }
        rule.mainClock.advanceTimeBy(1000); assertFalse(stage!!.running)
        here = true; androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); rule.mainClock.advanceTimeBy(50)
        assertTrue(stage!!.running); assertTrue("What is there already stays", stage!!.late)
        rule.mainClock.advanceTimeBy(900); assertFalse(stage!!.running)
    }
}
