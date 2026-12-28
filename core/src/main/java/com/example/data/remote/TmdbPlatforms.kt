package com.example.data.remote

import com.example.data.model.MediaCategoryType
import com.example.data.model.MediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/**
 * Titles of the streaming services the movie server has no list for, from TMDB. These are only names
 * and posters: opening one looks for the same title on Cinedor's servers ([SOURCE]).
 */
object TmdbPlatforms {
    const val SOURCE = "tmdb_platform"
    private const val IMG = "https://image.tmdb.org/t/p/"

    /** [query] picks the service (TMDB's watch provider in India, or the maker for Bangladeshi ones). */
    suspend fun titles(query: String, page: Int): List<MediaItem> = withContext(Dispatchers.IO) {
        coroutineScope {
            val answers = listOf("movie", "tv").map { type ->
                async {
                    runCatching {
                        parse(read("/3/discover/$type?api_key=${TmdbUpcoming.KEY}&language=en-US&sort_by=popularity.desc&include_adult=false&page=$page&$query"), type)
                    }
                }
            }.map { it.await() }
            // Both failed: say so, rather than showing an empty service.
            if (answers.all { it.isFailure }) throw answers.first().exceptionOrNull()!!
            val (movies, series) = answers.map { it.getOrDefault(emptyList()) }
            // Films and series take turns.
            (0 until maxOf(movies.size, series.size)).flatMap { listOfNotNull(movies.getOrNull(it), series.getOrNull(it)) }
        }
    }

    /** How many films and series the service has; it fails when one of the two is not known. */
    suspend fun total(query: String): Int = withContext(Dispatchers.IO) {
        listOf("movie", "tv").sumOf { JSONObject(read("/3/discover/$it?api_key=${TmdbUpcoming.KEY}&include_adult=false&page=1&$query")).getInt("total_results") }
    }

    private fun read(path: String): String =
        runCatching { readHost("https://api.themoviedb.org$path") }.getOrElse { readHost("https://api.tmdb.org$path") }

    private fun readHost(u: String): String {
        val c = URL(u).openConnection() as HttpURLConnection
        c.connectTimeout = 6000; c.readTimeout = 8000
        return try { c.inputStream.bufferedReader().readText() } finally { c.disconnect() }
    }

    fun parse(json: String, type: String): List<MediaItem> {
        val arr = JSONObject(json).optJSONArray("results") ?: return emptyList()
        val movie = type == "movie"
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val poster = o.optString("poster_path").takeIf { it.isNotBlank() && it != "null" } ?: return@mapNotNull null
            val title = o.optString(if (movie) "title" else "name").ifBlank { return@mapNotNull null }
            MediaItem(
                id = "tmdb_pf_${type}_${o.optInt("id")}",
                title = title,
                posterUrl = IMG + "w500" + poster,
                mediaType = if (movie) MediaCategoryType.MOVIE else MediaCategoryType.SERIES,
                source = SOURCE,
                year = o.optString(if (movie) "release_date" else "first_air_date").take(4),
                rating = o.optDouble("vote_average", 0.0).takeIf { it > 0 }?.let { String.format(Locale.US, "%.1f", it) }.orEmpty(),
                // The title in its own language: a second name to search the servers with.
                detailPath = o.optString(if (movie) "original_title" else "original_name"),
                description = o.optString("overview")
            )
        }
    }

    /**
     * The same title among what our servers found: the exact name only (a near name is another film),
     * films close in year, and a film before a series of that name (or the other way round).
     */
    fun match(wanted: MediaItem, name: String, found: List<MediaItem>): MediaItem? {
        val want = AniList.clean(name)
        if (want.isBlank()) return null
        val year = wanted.year.toIntOrNull()
        return found.filter { AniList.clean(it.title) == want }
            .filter {
                val y = it.year.toIntOrNull()
                wanted.mediaType != MediaCategoryType.MOVIE || year == null || y == null || kotlin.math.abs(y - year) <= 1
            }
            .sortedByDescending { it.mediaType == wanted.mediaType }
            .firstOrNull()
    }
}
