package com.example

import com.example.data.model.HomeFeed
import com.example.data.model.HomeSection
import com.example.data.model.MediaCategoryType
import com.example.data.model.MediaItem
import com.example.ui.screens.HomeShelves
import com.example.ui.screens.homeShelf
import com.example.ui.screens.HomeShelves.Page
import org.junit.Assert.assertEquals
import org.junit.Test
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertIsDisplayed
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Every row of the servers' Home lands on the one page it belongs to. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w2600dp-h852dp-mdpi")
class HomeShelvesTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    /** A ranked row keeps its numbers on its new page: 1 to 10 and no further. */
    @Test fun numbersGoToTen() {
        val more = (1..14).map { MediaItem(id = "a$it", title = "Show $it", mediaType = MediaCategoryType.ANIME) }
        rule.setContent {
            com.example.ui.theme.CinePulseTheme {
                androidx.compose.foundation.lazy.LazyColumn { homeShelf(row("Top Anime Series", more), numbered = true, onOpen = {}) }
            }
        }
        rule.onNodeWithText("Top Anime Series").assertIsDisplayed()
        assertEquals(true, rule.onAllNodesWithText("10").fetchSemanticsNodes().isNotEmpty())
        assertEquals(0, rule.onAllNodesWithText("11").fetchSemanticsNodes().size)
    }
    private fun items(n: Int, country: String, type: MediaCategoryType = MediaCategoryType.SERIES) =
        (1..n).map { MediaItem(id = "$country$type$it", title = "$country $it", country = country, mediaType = type) }
    private fun row(title: String, items: List<MediaItem>) =
        HomeSection(title, title, items, isRanked = "top" in title.lowercase() || "trending" in title.lowercase())

    private val kd = items(10, "Korea"); private val cd = items(10, "China"); private val us = items(10, "USA")
    private val anime = items(10, "Japan", MediaCategoryType.ANIME); private val films = items(10, "India", MediaCategoryType.MOVIE)
    private val feed = HomeFeed(sections = listOf(
        row("Trending Now", kd + us), row("Top Series", us + cd), row("Top Anime Series", anime), row("Original K-Drama", kd),
        row("C-Drama", cd), row("Top Movies", films), row("Horror Movies", films), row("Popular Series", us), row("Must watch", kd), row("Coming Soon", us)))
    private fun names(p: Page) = HomeShelves.rows(feed, p).map { it.title }

    @Test fun everyRowHasItsPage() {
        assertEquals(listOf("Trending Now", "Horror Movies", "Popular Series"), names(Page.HOME))
        assertEquals(listOf("Top Movies"), names(Page.MOVIES))
        assertEquals(listOf("Top Series"), names(Page.SERIES))
        assertEquals(listOf("Original K-Drama", "Must watch"), names(Page.KDRAMA))
        assertEquals(listOf("C-Drama"), names(Page.CDRAMA))
        assertEquals(listOf("Top Anime Series"), names(Page.ANIME))
    }

    @Test fun mixedRowsLeaveOutTitlesWithTheirOwnPage() {
        assertEquals(us, HomeShelves.rows(feed, Page.HOME).first().items)
        assertEquals(us, HomeShelves.rows(feed, Page.SERIES).first().items)
        assertEquals(emptyList<HomeSection>(), HomeShelves.rows(null, Page.HOME))
    }
}
