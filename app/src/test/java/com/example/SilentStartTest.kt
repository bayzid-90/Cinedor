package com.example

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.media3.common.Player
import com.example.ui.components.SilentStart
import com.example.ui.components.SilentStartSync
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Every video's first 3.5 seconds are silent; live channels keep their sound. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SilentStartTest {
    @get:Rule val rule = createComposeRule()
    private var at = 0L
    private var live = false
    private var volume = 1f
    private val player = java.lang.reflect.Proxy.newProxyInstance(javaClass.classLoader, arrayOf(Player::class.java)) { _, m, a ->
        when (m.name) {
            "getCurrentPosition" -> at
            "isCurrentMediaItemLive" -> live
            "getVolume" -> volume
            "setVolume" -> { volume = a[0] as Float; null }
            "hashCode" -> 1
            "equals" -> true
            else -> null
        }
    } as Player

    private fun volumeAt(ms: Long): Float { at = ms; rule.mainClock.advanceTimeBy(200); return volume }

    @Test fun firstSecondsAreSilent() {
        rule.mainClock.autoAdvance = false
        rule.setContent { SilentStartSync(player, SilentStart.MS) }
        assertEquals(0f, volumeAt(0)); assertEquals(0f, volumeAt(3_400))
        assertEquals(1f, volumeAt(3_500)); assertEquals(1f, volumeAt(60_000))
        assertEquals("back to the start", 0f, volumeAt(1_000)); assertEquals(1f, volumeAt(5_000))
        live = true
        assertEquals("live keeps its sound", 1f, volumeAt(0))
    }
}
