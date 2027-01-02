package com.example

import com.example.data.model.MediaCategoryType
import com.example.data.model.MediaItem
import com.example.data.remote.SubtitleServer
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A subtitle only comes to the film or episode it was made for. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SubtitleServerTest {
    private val asked = mutableListOf<String>()
    private fun film(title: String, year: String = "", series: Boolean = false, genres: List<String> = emptyList()) =
        MediaItem(id = title, title = title, posterUrl = "", mediaType = if (series) MediaCategoryType.SERIES else MediaCategoryType.MOVIE, year = year, genres = genres)
    private fun serve(results: String, imdb: String = "tt123") {
        SubtitleServer.tmdb = { u -> asked += u; JSONObject(if ("external_ids" in u) """{"imdb_id":"$imdb"}""" else """{"results":[$results]}""") }
        SubtitleServer.page = { u -> asked += u; """{"subtitles":[{"id":"1","lang":"eng","url":"https://a/1"},{"id":"2","lang":"ben","url":"https://a/2"},{"id":"3","lang":"hin","url":"https://a/3"},{"id":"4","lang":"ben","url":"http://a/4"}]}""" }
    }

    @Test fun filmGetsItsOwnBanglaFirst() = runBlocking {
        serve("""{"id":5,"title":"Jumanji: Open World","release_date":"2026-12-10"},{"id":6,"title":"Jumanji","release_date":"1995-12-15"}""")
        val l = SubtitleServer.find(film("Jumanji: Open World (2026) HDTC [ Best Print ]", "2026"), 0, 0)
        assertEquals(listOf("bn", "en"), l.map { it.language }); assertTrue(l.all(SubtitleServer::isOurs))
        assertTrue(asked.last(), asked.last().endsWith("/movie/tt123.json"))
    }

    @Test fun episodeAsksForThatEpisode() = runBlocking {
        serve("""{"id":9,"name":"Test Show","first_air_date":"2021-09-17"}""", "tt77")
        SubtitleServer.find(film("Test Show (2024) S02 [Ep 01-07]", "2024", true), 2, 5)
        assertTrue(asked.last(), asked.last().endsWith("/series/tt77:2:5.json"))
    }

    @Test fun unsureMeansNone() = runBlocking {
        // Another year, another name, or two films of one name and year: nothing is asked for.
        serve("""{"id":1,"title":"Leo","release_date":"2012-01-01"}"""); assertTrue(SubtitleServer.find(film("Leo (2023)", "2023"), 0, 0).isEmpty())
        serve("""{"id":1,"title":"The Mayan Secret","release_date":"2026-01-01"}"""); assertTrue(SubtitleServer.find(film("Mayan (2026)", "2026"), 0, 0).isEmpty())
        serve("""{"id":1,"title":"Two","release_date":"2026-01-01"},{"id":2,"title":"Two","release_date":"2026-05-01"}"""); assertTrue(SubtitleServer.find(film("Two", "2026"), 0, 0).isEmpty())
        serve("""{"id":1,"name":"Later","first_air_date":"2026-01-01"}"""); assertTrue(SubtitleServer.find(film("Later", "2010", true), 1, 1).isEmpty())
        assertTrue(asked.none { "strem" in it })
    }

    @Test fun adultIsNeverLookedUp() = runBlocking {
        serve(""); assertTrue(SubtitleServer.find(film("Anything", "2024", genres = listOf("Adult")), 0, 0).isEmpty()); assertTrue(asked.isEmpty())
    }

    @Test fun brokenAnswerIsNone() = runBlocking {
        serve("""{"id":5,"title":"Broken","release_date":"2026-12-10"}"""); SubtitleServer.page = { "<html>" }
        assertTrue(SubtitleServer.find(film("Broken", "2026"), 0, 0).isEmpty())
    }
}
