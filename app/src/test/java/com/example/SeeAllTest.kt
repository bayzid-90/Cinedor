package com.example

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.semantics.SemanticsProperties
import com.example.data.model.*
import com.example.data.local.UserPreferences
import com.example.ui.components.BrowseCatalog
import com.example.ui.components.BrowsePage
import com.example.ui.components.BrowseTarget
import com.example.ui.screens.*
import com.example.ui.theme.CinePulseTheme
import com.example.ui.viewmodel.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*

/** "See all" of every row on Home opens that row's own list; only the search button opens the search page. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "w393dp-h9000dp-xxhdpi")
class SeeAllTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private var searched = 0
    private fun films(name: String, n: Int, genre: String = "") = (1..n).map { MediaItem(id = "$name$it", title = "$name film $it", year = "2025", posterUrl = "file:///none.png", country = "France", genres = listOf(genre).filter { g -> g.isNotEmpty() }) }
    private fun settle() { repeat(5) { rule.mainClock.advanceTimeBy(300); org.robolectric.shadows.ShadowLooper.idleMainLooper() } }
    @After fun close() { BrowseCatalog.open = null }

    private fun home() {
        val feed = HomeFeed(sections = listOf(
            HomeSection("moviebox:cinema", "Cinema", films("Cine", 25)), HomeSection("moviebox:bollywood", "Bollywood", films("Bolly", 22)),
            HomeSection("moviebox:action", "Action Movies", films("Act", 24, "Action"))))
        val state = HomeUiState(feedState = UiState.Success(feed), ranking = films("Rank", 12), updates24h = films("Hot", 20))
        rule.mainClock.autoAdvance = false
        rule.setContent { CinePulseTheme { Box(Modifier0) { HomeScreen(state, UserPreferences(), emptyList(), emptyList(), emptyList(), {}, {}, { searched++ }, {}, {}, {}, {}, {}, {}, {}) } } }
        settle()
    }
    private val Modifier0 = androidx.compose.ui.Modifier.fillMaxSize()

    /** The "See all" on the line of this title. */
    private fun seeAll(title: String): BrowseTarget {
        BrowseCatalog.open = null
        val heads = rule.onAllNodesWithText(title).fetchSemanticsNodes().filter { it.positionInRoot.x < 150f }.sortedByDescending { it.positionInRoot.y }  // the row, not a chip
        assertTrue("$title row is not on Home", heads.isNotEmpty()); val y = heads.first().boundsInRoot.center.y
        val all = rule.onAllNodesWithText("See all"); val nodes = all.fetchSemanticsNodes()
        val i = nodes.indices.minByOrNull { kotlin.math.abs(nodes[it].boundsInRoot.center.y - y) }!!
        assertTrue("$title has its own See all", kotlin.math.abs(nodes[i].boundsInRoot.center.y - y) < 40f)
        all[i].performTouchInput { click() }; settle()
        assertEquals("$title went to search", 0, searched)
        return BrowseCatalog.open ?: throw AssertionError("$title opened nothing")
    }

    @Test fun everyRowOpensItsOwnList() {
        home()
        seeAll("Top 10 Today").let { assertEquals(10, it.seed.size); assertTrue(it.ends) }
        seeAll("Trending now").let { assertEquals("Not only the 15 on Home", 20, it.seed.size); assertTrue(it.ends) }
        seeAll("Cinema").let { assertEquals("Cinema", it.label); assertEquals(25, it.seed.size); assertTrue(it.ends) }
        seeAll("Bollywood").let { assertEquals("Bollywood", it.label); assertEquals("bollywood", it.more); assertFalse(it.ends) }
        seeAll("Action").let { assertEquals("Action", it.label); assertEquals("genre", it.kind); assertEquals("Not only the 18 on Home", 24, it.seed.size) }
    }

    @Test fun chipsOpenTheirListAndSearchStaysSearch() {
        home()
        rule.onNodeWithTag("genre_chip_Action").performTouchInput { click() }; settle()
        assertEquals("Action", BrowseCatalog.open?.label); BrowseCatalog.open = null
        rule.onAllNodesWithText("All").onFirst().performTouchInput { click() }; settle()
        assertEquals("all", BrowseCatalog.open?.kind); assertEquals(0, searched)
        rule.onNodeWithTag("home_search_button").performTouchInput { click() }; settle(); assertEquals(1, searched)
    }

    @Test fun onlyPlainNamesGoOn() {
        assertEquals("bollywood", HomeLists.listFor("\uD83C\uDFAC Bollywood")); assertEquals("language:korean", HomeLists.listFor("Korean")); assertEquals("genre:Comedy", HomeLists.listFor("Comedy"))
        for (t in listOf("Cinema", "Top Movies", "Trending Now", "Hollywood Horror", "Hindi Dubbed")) assertEquals(t, "", HomeLists.listFor(t))
    }

    @Test fun theListShowsAllAndEnds() {
        var asked = 0
        val t = HomeLists.section(HomeSection("x", "Cinema", films("Cine", 25)))
        rule.mainClock.autoAdvance = false
        rule.setContent { CinePulseTheme { BrowsePage(t, { _, _ -> asked++; t.seed }, {}, {}) } }; settle()
        rule.onNodeWithText("Cinema").assertExists(); rule.onNodeWithText("Cine film 25").assertExists()
        rule.onNodeWithText("Load more").assertDoesNotExist(); rule.onNodeWithText("That's everything").assertExists(); assertEquals(1, asked)
    }
}
