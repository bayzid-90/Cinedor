package com.example

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.data.model.CastMember
import com.example.data.model.MediaCategoryType
import com.example.data.model.MediaItem
import com.example.data.remote.Person
import com.example.data.remote.PersonPage
import com.example.ui.components.LocalPosterIce
import com.example.ui.screens.ActorScreen
import com.example.ui.screens.ExploreScreen
import com.example.ui.screens.FilmLookup
import com.example.ui.screens.FilmLookupSheet
import com.example.ui.screens.RecentAddedScreen
import com.example.ui.theme.CinePulseTheme
import com.example.ui.viewmodel.ExploreUiState
import com.example.ui.viewmodel.RecentUiState
import com.example.ui.viewmodel.UiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The "Recently Added" page, an actor in the search, the actor's page and the "not here yet" note. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w393dp-h852dp-xxhdpi")
class RecentPagesTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private val now = System.currentTimeMillis()
    private fun film(id: String, title: String = id, at: Long = 0, date: String = "", series: Boolean = false, note: String = "") =
        MediaItem(id = id, title = title, source = "s", year = "2026", addedAt = at, addedNote = note, releaseDate = date,
            mediaType = if (series) MediaCategoryType.SERIES else MediaCategoryType.MOVIE)
    private fun show(content: @androidx.compose.runtime.Composable () -> Unit) = rule.setContent {
        CinePulseTheme { Box(Modifier.fillMaxSize()) { CompositionLocalProvider(LocalPosterIce provides false) { content() } } }
    }

    @Test fun recentPage() {
        var opened: MediaItem? = null; var back = 0; var search = 0
        val items = listOf(film("a", "Film A", now - 60_000 * 5), film("b", "Show B", now - 60_000 * 9, series = true, note = "S01 | Ep 1-14 Completed"), film("c", "Film C", date = "2020-10-15"))
        show { RecentAddedScreen(RecentUiState(items, ended = true), {}, {}, { search++ }, { opened = it }, { back++ }) }
        rule.onNodeWithText("5m ago").assertIsDisplayed()
        rule.onNodeWithText("S1 · Ep 1–14").assertIsDisplayed()
        rule.onNodeWithText("15 Oct 2020").assertIsDisplayed()
        rule.onNodeWithTag("chip_Series").performClick()
        rule.onNodeWithText("Film A").assertDoesNotExist()
        rule.onNodeWithText("Show B").performClick()
        assertEquals("b", opened?.id)
        rule.onNodeWithTag("recent_screen_back").performClick(); assertEquals(1, back)
        rule.onNodeWithTag("chip_Hindi").performClick()
        rule.onNodeWithText("Nothing here yet").assertIsDisplayed()
    }

    @Test fun recentPageTriesAgain() {
        var tries = 0; var more = 0
        show { RecentAddedScreen(RecentUiState(failed = true), { more++ }, { tries++ }, {}, {}, {}) }
        rule.onNodeWithTag("recent_retry").performClick()
        assertEquals(1, tries); assertEquals(0, more)
    }

    @Test fun actorInSearch() {
        var actor: Person? = null; var pick: MediaItem? = null
        val p = Person(7, "Shakib Khan", "", exact = true)
        show {
            ExploreScreen(ExploreUiState(query = "shakib khan", people = listOf(p), peopleFilms = listOf(film("f", "Taandob")), itemsState = UiState.Success(emptyList())),
                {}, {}, { _, _ -> }, {}, { _, _, _ -> }, {}, {}, {}, onOpenActor = { actor = it }, onOpenFilm = { pick = it })
        }
        rule.onNodeWithTag("actor_7").performClick(); assertEquals(p, actor)
        rule.onNodeWithText("Taandob").performClick(); assertEquals("f", pick?.id)
    }

    @Test fun actorPage() {
        var fail by mutableStateOf(true); var pick: MediaItem? = null
        val films = listOf(film("n", "New One", date = "2026-05-28"), film("s", "A Show", date = "2026-02-01", series = true), film("o", "Old One", date = "2024-06-17").copy(year = "2024"))
        show {
            ActorScreen(CastMember("tmdb_p_7", "Shakib Khan"), { if (fail) error("offline") else PersonPage(Person(7, "Shakib Khan", "", "Narayanganj", "1983-03-27"), films) }, { pick = it }, {})
        }
        fail = false
        rule.onNodeWithTag("actor_retry").performClick()
        rule.onNodeWithText("Born 27 Mar 1983").assertIsDisplayed()
        rule.onNodeWithText("28 May 2026").assertIsDisplayed()
        val y = { t: String -> rule.onNodeWithText(t).fetchSemanticsNode().positionInRoot.y }
        assertTrue(y("New One") < y("Old One"))
        rule.onNodeWithTag("actor_order").performClick()
        assertTrue(y("New One") > y("Old One"))
        rule.onNodeWithTag("chip_Movies").performClick()
        rule.onNodeWithText("A Show").assertDoesNotExist()
        rule.onNodeWithText("Old One").performClick(); assertEquals("o", pick?.id)
        rule.onAllNodesWithText("Shakib Khan").onFirst().assertIsDisplayed()
    }

    @Test fun notHereYet() {
        var closed = 0
        var st by mutableStateOf<FilmLookup>(FilmLookup.Searching(film("f", "Taandob", date = "2025-06-07")))
        rule.mainClock.autoAdvance = false
        show { FilmLookupSheet(st) { closed++ } }
        rule.mainClock.advanceTimeBy(100)
        rule.onNodeWithText("Not available yet").assertDoesNotExist()
        st = FilmLookup.Missing(st.film)
        rule.mainClock.advanceTimeBy(200)
        rule.onNodeWithText("Not available yet").assertIsDisplayed()
        rule.onNodeWithText("7 Jun 2025").assertIsDisplayed()
        rule.onNodeWithTag("film_sheet_close").performClick(); assertEquals(1, closed)
    }
}
