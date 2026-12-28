package com.example

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.*
import com.example.data.model.MediaCategoryType
import com.example.data.model.MediaItem
import com.example.data.remote.AdultRules
import com.example.ui.screens.AdultScreen
import com.example.ui.screens.AdultSection
import com.example.ui.theme.CinePulseTheme
import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The 18+ Zone puts new additions first and reads the lists again when they are old. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w393dp-h852dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AdultNewTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val names = listOf("Crimson Harbor", "Velvet Lantern", "Paper Orchid", "Silent Monsoon", "Golden Ferry", "Broken Compass", "Midday Raga", "Amber Station", "Winter Mango", "Glass Peacock")
    private fun list(src: String, tag: String, year: String) = names.mapIndexed { i, n ->
        val p = System.getenv("POSTER_DIR")?.let { "$it/p${i % 6}.png" } ?: "x"
        MediaItem(id = "$src$tag$i", title = "$n $tag", posterUrl = p, backdropUrl = p, source = src, year = year, rating = "7.1", genres = listOf("Adult"))
    }

    @Test fun rules() {
        fun ok(t: String, src: String = "movienest", poster: String = "https://image.tmdb.org/a.jpg") = AdultRules.allowed(MediaItem(id = t, title = t, source = src, posterUrl = poster))
        assertTrue(ok("Alindog Ni Aiko")); assertTrue(ok("Palang Tod", "moviebox")); assertTrue(ok("Kooku Original", "moviebox"))
        assertFalse(ok("Akane wa Tsumare Somerareru")); assertFalse(ok("Some Hentai", "moviebox")); assertFalse(ok("Any", poster = "https://cdn.myanimelist.net/a.jpg"))
        assertFalse(ok("School Girl", "moviebox"))
    }

    @Test fun newestInTurn() {
        val n = AdultRules.newest(list("moviebox", "Old", "2020") + list("bdhd", "Nova", "2026") + list("movienest", "Zeta", "2022"))
        assertEquals(listOf("bdhd", "movienest", "bdhd"), n.take(3).map { it.source }); assertEquals(20, n.size)
    }

    /** Cinedor 3, 4 and 5 off in Admin: the newest of the others show, never an empty row. */
    @Test fun newestWithThoseServersOff() {
        fun m(id: String, year: String, date: String = "") = MediaItem(id = id, title = id, source = "moviebox", year = year, releaseDate = date)
        val n = AdultRules.newest(listOf(m("old", "2019"), m("noYear", ""), m("march", "2026", "2026-03-01"), m("year", "2025"), m("may", "2026", "2026-05-09")))
        assertEquals(listOf("may", "march", "year", "old"), n.map { it.id })
    }

    // The page has endless small animations, so the clock is moved by hand.
    private fun until(what: String, ok: () -> Boolean) {
        repeat(80) { rule.mainClock.advanceTimeBy(100); org.robolectric.shadows.ShadowLooper.idleMainLooper(); if (ok()) return; Thread.sleep(20) }
        fail("never: $what; shown: " + rule.onAllNodes(hasText("", substring = true)).fetchSemanticsNodes().map { n -> n.config.getOrElseNullable(androidx.compose.ui.semantics.SemanticsProperties.Text) { null }?.joinToString() })
    }
    private fun wait(text: String) = until(text) { rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
    private fun step() = rule.mainClock.advanceTimeBy(300)

    @Test fun screen() {
        rule.mainClock.autoAdvance = false
        com.example.data.remote.Server4Client.allowed = true
        var calls = 0; var round = "Nova"
        AdultSection.loader = { p -> calls++; if (p > 1) emptyList() else list("moviebox", "Old", "2020") + list("bdhd", round, "2026") + list("movienest", "Zeta", "2022") }
        var open by mutableStateOf(true)
        rule.setContent { CinePulseTheme { if (open) AdultScreen(onBack = {}, onLock = {}, onOpenMedia = {}) } }
        wait("New Added"); wait("Crimson Harbor Nova"); wait("Download only")
        System.getenv("SCREENSHOT_DIR")?.let { d ->
            Thread.sleep(1500); step()
            rule.activityRule.scenario.onActivity { a -> val v = a.window.decorView; val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(b)); File(d, "adult_new.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 90, it) } }
        }
        // Coming back soon: nothing is read again. After 31 minutes: the new list replaces the old one.
        val before = calls; round = "Fresh"
        open = false; step(); open = true; step()
        assertEquals(before, calls)
        val f = Class.forName("com.example.ui.screens.AdultScreenKt").getDeclaredField("adultLoadedAt").apply { isAccessible = true }
        f.setLong(null, System.currentTimeMillis() - 31 * 60_000L)
        open = false; step(); open = true
        wait("Crimson Harbor Fresh")
        // Pulling down reads it again; an unanswered refresh keeps the titles.
        AdultSection.loader = { calls++; emptyList() }
        val c = calls
        rule.onRoot().performTouchInput { swipeDown(startY = height * 0.35f, endY = height * 0.95f, durationMillis = 600) }
        until("refresh") { calls > c }
        step(); wait("Crimson Harbor Fresh")
        rule.onAllNodesWithText("Latest").onFirst().performClick(); wait("Crimson Harbor Fresh")
    }

    /** Every row's "See all" opens its own list inside the zone (never the app's shared list page); Back returns to the rows. */
    @Test @Config(qualifiers = "w393dp-h4000dp-mdpi") fun seeAll() {
        rule.mainClock.autoAdvance = false; var left = 0
        Class.forName("com.example.ui.screens.AdultScreenKt").getDeclaredField("adultPool").apply { isAccessible = true }.let { (it.get(null) as MutableList<*>).clear() }
        fun films(g: String, movie: Boolean) = (1..20).map { MediaItem(id = "$g$it", title = "Title $g $it", posterUrl = "x", source = "moviebox", year = "20" + (10 + it % 9), rating = "6.${it % 9}", genres = listOf(g), mediaType = if (movie) MediaCategoryType.MOVIE else MediaCategoryType.SERIES) }
        AdultSection.loader = { p -> if (p > 1) emptyList() else films("Romance", true) + films("Thriller", false) }
        Class.forName("com.example.ui.screens.AdultScreenKt").getDeclaredField("adultPage").apply { isAccessible = true }.setInt(null, 0)
        Class.forName("com.example.ui.screens.AdultScreenKt").getDeclaredField("adultEnd").apply { isAccessible = true }.setBoolean(null, false)
        rule.setContent { CinePulseTheme { AdultScreen(onBack = { left++ }, onLock = {}, onOpenMedia = {}) } }
        wait("New Added"); step()
        val names = listOf("New Added", "Hottest", "Top Rated", "Movies", "Series", "Romance", "Thriller")
        for ((i, name) in names.withIndex()) {
            until("rows") { rule.onAllNodesWithText("See all").fetchSemanticsNodes().size == names.size }
            rule.onAllNodesWithText("See all")[i].performTouchInput { click() }; step()
            until("list of $name") { rule.onAllNodesWithText("See all").fetchSemanticsNodes().isEmpty() }
            assertTrue(name, rule.onAllNodesWithText(name).fetchSemanticsNodes().isNotEmpty()); assertNull(com.example.ui.components.BrowseCatalog.open)
            val other = when (name) { "Movies", "Romance" -> "Title Thriller"; "Series", "Thriller" -> "Title Romance"; else -> null }
            if (other != null) { rule.onAllNodesWithText(other, substring = true).assertCountEquals(0); wait(if (other == "Title Thriller") "Title Romance 20" else "Title Thriller 20") }
            if (i % 2 == 0) rule.onNodeWithContentDescription("Back").performClick() else rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            step(); assertEquals("Back stays in the zone", 0, left)
        }
        until("rows") { rule.onAllNodesWithText("See all").fetchSemanticsNodes().size == names.size }
        rule.onNodeWithContentDescription("Back").performClick(); step(); assertEquals(1, left)
    }
}
