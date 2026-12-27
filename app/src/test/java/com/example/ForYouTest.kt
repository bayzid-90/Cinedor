package com.example

import com.example.data.local.AdultTitles
import com.example.data.model.*
import com.example.ui.screens.ForYou
import org.junit.Assert.*
import org.junit.Test

/** "For you": films under a film, series under a series, 18+ under 18+ and nowhere else. */
class ForYouTest {
    private fun m(id: String, title: String, type: MediaCategoryType = MediaCategoryType.MOVIE, country: String = "", vararg g: String) =
        MediaItem(id = id, title = title, posterUrl = "https://x/$id.jpg", mediaType = type, country = country, genres = g.toList())
    private val films = (1..6).map { m("f$it", listOf("King", "Vrushakarma", "Lucifer", "Pathaan", "Kantara", "Devara")[it - 1], g = arrayOf("Action")) }
    private val shows = listOf(m("s1", "Money Heist", MediaCategoryType.SERIES), m("s2", "Goblin", MediaCategoryType.DRAMA, "Korea"), m("s3", "Bleach", MediaCategoryType.ANIME, "Japan"), m("s4", "Panchayat S04"))
    private val hot = listOf(m("a1", "Evening Lounge", g = arrayOf("Adult")), m("a2", "Night Office Web Series", MediaCategoryType.SERIES, g = arrayOf("Adult")))
    private val all = films + shows + hot

    private fun pick(item: MediaItem, seasons: List<SeasonInfo> = emptyList(), related: List<MediaItem> = emptyList()) =
        ForYou.pick(MediaDetail(item = item, seasons = seasons, related = related), all).map { it.id }.toSet()
    private fun season(n: Int) = listOf(SeasonInfo(1, "Season 1", (1..n).map { EpisodeInfo(1, it, "$it") }))

    @Test fun filmShowsOnlyFilms() {
        val want = films.map { it.id }.toSet()
        assertEquals(want, pick(m("x", "AOT - Aakasamlo Oka Tara")))
        assertEquals("One-episode film", want, pick(m("x", "Kalki"), season(1)))
        assertEquals("Mixed related titles are sorted out too", want, pick(m("x", "Kalki"), related = shows + hot))
    }
    @Test fun seriesShowsOnlySeries() {
        val want = shows.map { it.id }.toSet()
        assertEquals(want, pick(m("x", "Gift", MediaCategoryType.SERIES), season(7)))
        assertEquals("A server that calls a series a film", want, pick(m("x", "The Melody of Love"), season(40), related = films))
    }
    @Test fun adultShowsOnlyAdult() {
        assertEquals(setOf("a1", "a2"), pick(m("x", "Some Name", g = arrayOf("Adult")), related = films + shows))
        AdultTitles.addAll(listOf(m("zone", "Plain Name"))); assertEquals("Opened from the 18+ Zone", setOf("a1", "a2"), pick(m("zone", "Plain Name")))
    }
    @Test fun closestComesFirstAndNeverItself() {
        val d = MediaDetail(item = m("x", "Naruto Shippuden", MediaCategoryType.ANIME, "Japan"))
        assertEquals("s3", ForYou.pick(d, all).first().id)
        assertTrue(ForYou.pick(MediaDetail(item = films[0].copy(id = "other")), all).none { it.id == "f1" })
    }
}
