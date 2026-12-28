package com.example

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.example.data.local.UserPreferences
import com.example.data.model.*
import com.example.data.remote.*
import com.example.ui.screens.*
import com.example.ui.theme.CinePulseTheme
import com.example.ui.viewmodel.*
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*
import java.io.File

/** Cinedor Ultra on the phone: the row on Home, the whole page, and how seldom the list is read. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "w393dp-h852dp-xxhdpi")
class UltraTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val art = System.getenv("POSTER_DIR").orEmpty()
    private var t = 1_800_000_000_000L
    private var asked = 0
    private fun film(i: Int, name: String, src: String = "movielinkbd", series: Boolean = false, genre: String = "Action") = MediaItem("/m/$name", name, "file://$art/p${i % 6}.png", source = src, year = "2026", detailPath = "/m/$name",
        rating = "7.$i", mediaType = if (series) MediaCategoryType.SERIES else MediaCategoryType.MOVIE, genres = listOf(genre))
    private val names = listOf("Avengers: Doomsday", "Dune: Part Three", "Spider-Man: Brand New Day", "Ray Gunn", "Proxies", "Recep Ivedik 8")
    private val list = names.mapIndexed { i, n -> Ultra.Entry(film(i, n, series = i == 4), if (i == 3) 1440 else 2160, t - i * 1000) }
    private fun json(l: List<Ultra.Entry>) = JSONArray(l.map(Ultra::write))
    private fun settle() { repeat(8) { Thread.sleep(60); rule.mainClock.advanceTimeBy(300); org.robolectric.shadows.ShadowLooper.idleMainLooper() } }

    @Before fun up() { Ultra.forget(); Ultra.now = { t }; ConsoleSource.cacheDir = File(rule.activity.cacheDir, "u").apply { deleteRecursively(); mkdirs() }; Ultra.askDoc = { asked++; JSONObject().put("list", json(list)).toString() } }
    @After fun down() { Ultra.forget(); Ultra.now = System::currentTimeMillis; ConsoleSource.cacheDir = null; Waiting.update(null); Server4Client.allowed = false }

    @Test fun whatShowsAndHowSeldomItIsRead() = runBlocking {
        val more = listOf(Ultra.Entry(film(0, "Adult one", genre = "Adult"), 2160, t), Ultra.Entry(film(0, "Off", "bdhd"), 2160, t), Ultra.Entry(film(0, "Newest"), 2160, t + 5))
        Server4Client.allowed = false
        val o = JSONObject().put("on", true).put("at", t).put("top", json(more + list.take(2))); Ultra.update(o)
        assertEquals(listOf("Newest") + names.take(2), Ultra.row().map { it.title }); assertEquals("4K", Ultra.row()[0].qualityBadge); assertEquals("/m/Newest", Ultra.row()[0].detailPath)
        assertEquals(0, asked); assertEquals("The settings may know a newer one", listOf("Newest") + names, Ultra.all().map { it.title }); repeat(5) { Ultra.all(force = true) }; assertEquals(1, asked)
        t += 60_000; Ultra.update(o.put("at", t)); Ultra.all(); assertEquals("Not again within two hours", 1, asked); t += 3 * 3_600_000L; Ultra.all(); assertEquals(2, asked)
        t += 60_000; Ultra.update(o.put("at", t)); Ultra.all(force = true); assertEquals("Pulled down", 3, asked)
        // No connection: what this phone kept.
        Ultra.askDoc = { null }; t += 9 * 3_600_000L; Ultra.update(o.put("at", t)); assertEquals(7, Ultra.all().size)
        // One that still waits for the admin stays hidden, and switched off means nothing at all.
        Waiting.update(JSONObject("""{"on":true,"since":1,"auto":false,"held":{"${Waiting.copyKey(film(0, "Newest"))}":${System.currentTimeMillis() / 1000}}}""")); assertFalse(Ultra.row().any { it.title == "Newest" }); Waiting.update(null)
        Ultra.update(JSONObject().put("on", false).put("top", json(list))); assertTrue(Ultra.row().isEmpty()); assertTrue(Ultra.all().isEmpty())
        Ultra.update(null); assertTrue(Ultra.row().isEmpty())
    }

    @Config(qualifiers = "w393dp-h3600dp-xxhdpi")
    @Test fun onHome() {
        Ultra.update(JSONObject().put("at", t).put("top", json(list))); var opened = 0; var tapped = ""
        val feed = HomeFeed(sections = listOf(HomeSection("s1", "Popular Movies", (0..5).map { film(it, "Popular $it") })))
        rule.mainClock.autoAdvance = false
        rule.setContent { CinePulseTheme { Box(Modifier.fillMaxSize()) { HomeScreen(HomeUiState(feedState = UiState.Success(feed), newUploads = names.reversed().mapIndexed { i, n -> film(5 - i, "$n") }), UserPreferences(), emptyList(), emptyList(), emptyList(), {}, {}, {}, { tapped = it.title }, {}, {}, {}, {}, {}, {}, onOpenUltra = { opened++ }) } } }
        settle()
        shot("ultra_home")
        val y = { s: String -> rule.onAllNodesWithText(s).fetchSemanticsNodes().first().positionInRoot.y }; assertTrue("Right under Recently Added", y("Recently Added") < y("Cinedor Ultra"))
        assertTrue(rule.onAllNodesWithTag("sharp_4K", true).fetchSemanticsNodes().isNotEmpty())
        val all = rule.onAllNodesWithText("See all"); val i = all.fetchSemanticsNodes().indices.minBy { kotlin.math.abs(all.fetchSemanticsNodes()[it].positionInRoot.y - y("Cinedor Ultra")) }; all[i].performTouchInput { click() }; settle(); assertEquals(1, opened)
    }

    @Test fun thePage() {
        Ultra.update(JSONObject().put("at", t).put("top", json(list.take(2)))); var tapped = ""
        rule.mainClock.autoAdvance = false
        rule.setContent { CinePulseTheme { UltraScreen({}, { tapped = it.title }, {}) } }; settle(); shot("ultra_page")
        names.forEach { rule.onNodeWithText(it).assertExists() }
        rule.onNodeWithTag("chip_2K").performClick(); settle(); rule.onNodeWithText("Ray Gunn").assertExists(); rule.onNodeWithText("Proxies").assertDoesNotExist()
        rule.onNodeWithTag("chip_Series").performClick(); settle(); rule.onNodeWithText("Proxies").assertExists(); rule.onNodeWithText("Ray Gunn").assertDoesNotExist()
        rule.onNodeWithText("Proxies").performClick(); settle(); assertEquals("Proxies", tapped)
    }

    private fun shot(n: String) {
        val v = rule.activity.window.decorView; val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(android.graphics.Canvas(b)); Thread.sleep(300); settle(); v.draw(android.graphics.Canvas(b))
        System.getenv("SCREENSHOT_DIR")?.let { d -> File(d, "$n.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    }
}
