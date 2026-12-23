package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.PowerManager
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.UserPreferences
import com.example.data.model.HomeFeed
import com.example.data.model.MediaItem
import com.example.data.remote.ConsoleSource
import com.example.ui.components.*
import com.example.ui.screens.HomeScreen
import com.example.ui.theme.CinePulseTheme
import com.example.ui.theme.CinedorPalettes
import com.example.ui.theme.ThemeState
import com.example.ui.viewmodel.HomeUiState
import com.example.ui.viewmodel.UiState
import java.io.File
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w393dp-h852dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WinterSnowTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private val ctx get() = ApplicationProvider.getApplicationContext<Context>()
    private var opened: MediaItem? = null
    private var pageRuns = 0
    private var opens = 0

    private fun admin(json: String?) {
        val m = RemoteConsole::class.java.declaredMethods.first { it.name.startsWith("setConfig") }.apply { isAccessible = true }
        rule.runOnUiThread { m.invoke(RemoteConsole, json?.let { ConsoleSource.parse(it) }) }
    }
    @After fun back() { admin(null); rule.runOnUiThread { AppSettings.setSnow(ctx, true); ThemeState.current = CinedorPalettes[5] } }

    private fun home() {
        val dir = System.getenv("POSTER_DIR")!!
        val names = listOf("Ember Rising", "Deep Blue", "Jungle Run", "Violet Night")
        val items = names.indices.map { i -> MediaItem(id = "$i", title = names[i] + " [Hindi]", year = "2026", rating = "8.$i", genres = listOf("Action"), posterUrl = "file://$dir/p$i.png", source = "moviebox") }
        val state = HomeUiState(feedState = UiState.Success(HomeFeed(banners = items, trendingItems = items)), trendingAll = items, ranking = items)
        rule.mainClock.autoAdvance = false
        rule.setContent {
            CinePulseTheme {
                Box(Modifier.fillMaxSize()) {
                    SideEffect { pageRuns++ }
                    androidx.compose.runtime.CompositionLocalProvider(LocalPosterIce provides WinterSnow.on) { HomeScreen(state, UserPreferences(), emptyList(), emptyList(), emptyList(), {}, {}, {}, { opened = it; opens++ }, {}, {}, {}, {}, {}, {}) }
                    WinterSnowOverlay()
                    CinedorPremium3DNavBar(currentDestination = CinedorNavDestination.HOME, shortsThumbUrl = null, onSelectDestination = {}, modifier = Modifier.align(Alignment.BottomCenter))
                    IceShardsOverlay()
                }
            }
        }
        repeat(8) { Thread.sleep(250); org.robolectric.shadows.ShadowLooper.idleMainLooper(); rule.mainClock.advanceTimeBy(100) }
    }
    private fun snap(name: String? = null): Bitmap {
        var b: Bitmap? = null
        rule.activityRule.scenario.onActivity { a -> val v = a.window.decorView; b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(b!!)) }
        if (name != null) File(System.getenv("SCREENSHOT_DIR")!!, name).outputStream().use { b!!.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return b!!
    }
    private fun pass(ms: Long) { rule.mainClock.advanceTimeBy(ms); org.robolectric.shadows.ShadowLooper.idleMainLooper(ms, java.util.concurrent.TimeUnit.MILLISECONDS) }
    private fun bursts() = rule.onAllNodes(androidx.compose.ui.test.hasTestTag("ice_burst")).fetchSemanticsNodes().size

    @Test fun iceBreaksOnceAndOpensTheTitleOnce() {
        rule.runOnUiThread { ThemeState.current = CinedorPalettes[1] }
        home(); settle(); settle(); assertEquals("every ice picture is ready", 0, IceState.pending); snap("ice_0_frozen.png")
        val card = rule.onAllNodes(androidx.compose.ui.test.hasTestTag("poster_card_1"))[0]
        card.performClick(); card.performClick()
        rule.mainClock.advanceTimeBy(60)
        assertEquals("not open yet", 0, opens); assertEquals("breaking", 1, bursts())
        rule.mainClock.advanceTimeBy(130); snap("ice_1_card.png")
        pass(200); assertEquals("two quick taps open one title", 1, opens); assertEquals("1", opened!!.id)
        pass(1200); assertEquals("pieces are gone", 0, bursts()); snap("ice_2_after.png")
        card.performClick(); assertEquals("no ice: opens at once", 2, opens)
        pass(700) // not while the slides are changing
        rule.onNodeWithTag("hero_play_button").performClick(); rule.mainClock.advanceTimeBy(210); snap("ice_3_hero.png")
        pass(200); assertEquals(3, opens)
        admin("""{"sections":{"snow":false}}"""); settle(); snap("ice_4_off.png")
        rule.onAllNodes(androidx.compose.ui.test.hasTestTag("poster_card_2"))[0].performClick(); assertEquals("admin off: plain tap", 4, opens); assertEquals(0, bursts())
    }

    /** Taps the big button at many moments of its 5.5 second round, with and without ice: both must open just as often. */
    private fun tapRound(ice: Boolean): List<Boolean> {
        rule.runOnUiThread { AppSettings.setSnow(ctx, ice) }
        home(); settle()
        return (0 until 24).map {
            rule.runOnUiThread { IceState.freezeAll() }
            val before = opens
            rule.onNodeWithTag("hero_play_button").performClick()
            pass(200); pass(530)
            opens == before + 1
        }
    }
    @Test fun bigButtonWithIce() { val r = tapRound(true); println("TAPS ice " + r); assertTrue("$r", r.count { !it } <= 3) }
    @Test fun bigButtonWithoutIce() { val r = tapRound(false); println("TAPS plain " + r); assertTrue("$r", r.count { !it } <= 3) }

    private fun count() = rule.onAllNodes(androidx.compose.ui.test.hasTestTag("winter_snow")).fetchSemanticsNodes().size
    private fun settle() { rule.mainClock.advanceTimeBy(1200); org.robolectric.shadows.ShadowLooper.idleMainLooper(); rule.mainClock.advanceTimeBy(100) }

    @Test fun everyTheme() {
        home()
        CinedorPalettes.forEachIndexed { i, p -> rule.runOnUiThread { ThemeState.current = p }; settle(); snap("snow_%02d_%s.png".format(i, p.name)) }
    }

    @Test fun switches() {
        home(); assertEquals("on by default", 1, count())
        admin("""{"sections":{"snow":false}}"""); settle(); assertEquals("admin off", 0, count()); assertFalse(WinterSnow.allowed); snap("snow_off.png")
        admin("""{"sections":{"snow":true}}"""); settle(); assertEquals("admin on", 1, count())
        rule.runOnUiThread { AppSettings.setSnow(ctx, false) }; settle(); assertEquals("own switch off", 0, count())
        rule.runOnUiThread { AppSettings.setSnow(ctx, true) }; settle(); assertEquals(1, count())
        rule.runOnUiThread {
            shadowOf(ctx.getSystemService(Context.POWER_SERVICE) as PowerManager).setIsPowerSaveMode(true)
            ctx.sendBroadcast(android.content.Intent(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED))
        }
        settle(); assertEquals("battery saver changes nothing", 1, count()); assertTrue(WinterSnow.on)
        rule.runOnUiThread {
            shadowOf(ctx.getSystemService(Context.POWER_SERVICE) as PowerManager).setIsPowerSaveMode(false)
            ctx.sendBroadcast(android.content.Intent(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED))
        }
        settle(); assertEquals(1, count())
    }

    @Test fun movesWithoutRebuildingThePageAndLetsTouchesThrough() {
        home()
        val a = snap(); val runs = pageRuns
        rule.mainClock.advanceTimeBy(700)
        val b = snap()
        // The snow moves on the page beside the poster …
        var moved = 0
        for (y in 300 until b.height - 260 step 2) for (x in 0 until b.width step 2) if (a.getPixel(x, y) != b.getPixel(x, y)) moved++
        assertTrue("snow moves ($moved)", moved > 200)
        assertEquals("page not rebuilt", runs, pageRuns)
        rule.onNodeWithTag("hero_play_button").performClick()
        pass(200)
        assertNotNull("tap goes through the snow", opened)
    }
}
