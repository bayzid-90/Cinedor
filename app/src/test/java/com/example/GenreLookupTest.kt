package com.example

import com.example.data.model.MediaCategoryType
import com.example.data.model.MediaItem
import com.example.data.remote.GenreLookup
import com.example.data.remote.SubtitleServer
import com.example.data.remote.TitleVersions
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Empty genres are filled, never with another title's. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class GenreLookupTest {
    private var asked = 0
    private fun film(title: String, year: String, genres: List<String> = emptyList(), series: Boolean = false, id: String = title, source: String = "") =
        MediaItem(id = id, title = title, posterUrl = "", source = source, mediaType = if (series) MediaCategoryType.SERIES else MediaCategoryType.MOVIE, year = year, genres = genres)
    private fun serve(r: String) { SubtitleServer.tmdb = { asked++; JSONObject("""{"results":[$r]}""") } }

    @Test fun filledFromTmdbOnce() = runBlocking {
        serve("""{"id":5,"title":"Night House","release_date":"2026-12-10","genre_ids":[27,53,9648]}""")
        val m = film("Night House (2026) [ORG Hindi]", "2026")
        assertTrue(GenreLookup.now(m).isEmpty())
        assertEquals(listOf("Horror", "Thriller", "Mystery"), GenreLookup.of(m)); GenreLookup.of(m); assertEquals(1, asked); assertEquals("Horror", GenreLookup.now(m).first())
    }
    @Test fun ownGenresStay() = runBlocking { serve(""); assertEquals(listOf("Comedy"), GenreLookup.of(film("Own One", "2026", listOf("Comedy")))); assertEquals(0, asked) }
    @Test fun anotherFilmsAreNotShown() = runBlocking { serve("""{"id":5,"title":"Night Out","release_date":"1999-12-10","genre_ids":[27]}"""); assertTrue(GenreLookup.of(film("Night Out (2026)", "2026")).isEmpty()) }
    @Test fun copyOnAnotherServerCounts() = runBlocking {
        serve(""); TitleVersions.remember(listOf(film("Copy Film", "2025", listOf("Fantasy"), id = "77"), film("Copy Two", "1990", listOf("War"), id = "78")))
        assertEquals(listOf("Fantasy"), GenreLookup.of(film("Copy Film (2025) [ORG Hindi]", "2025"))); assertEquals(0, asked)
        assertTrue(GenreLookup.of(film("Copy Two (2025)", "2025")).isEmpty())
    }
    @Test fun noInternetIsAskedAgain() = runBlocking {
        val m = film("Later Film", "2026"); SubtitleServer.tmdb = { error("offline") }; assertTrue(GenreLookup.of(m).isEmpty())
        serve("""{"id":5,"title":"Later Film","release_date":"2026-01-10","genre_ids":[28]}"""); assertEquals(listOf("Action"), GenreLookup.of(m))
    }
}
