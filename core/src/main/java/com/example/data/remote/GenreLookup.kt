package com.example.data.remote

import com.example.data.model.MediaItem
import com.example.data.model.isSeriesLike
import kotlinx.coroutines.CancellationException
import java.util.concurrent.ConcurrentHashMap

/**
 * Genres for titles whose server sends none: first another server's copy of the same title, then TMDB. Only when it is
 * surely the same film or series (the rules of [SubtitleServer.match]); otherwise none are shown.
 */
object GenreLookup {
    private val known = ConcurrentHashMap<String, List<String>>()
    private fun yearOf(m: MediaItem) = m.year.take(4).toIntOrNull() ?: Regex("\\b(19|20)\\d{2}\\b").find(m.title)?.value?.toInt()
    private fun key(m: MediaItem) = "${m.title}|${yearOf(m)}|${m.isSeriesLike}"

    /** What is known without asking anybody. */
    fun now(item: MediaItem): List<String> = item.genres.ifEmpty { copies(item) }.ifEmpty { known[key(item)].orEmpty() }

    private fun copies(item: MediaItem): List<String> {
        val year = yearOf(item)
        return TitleVersions.of(item).firstOrNull { c ->
            c.genres.isNotEmpty() && c.isSeriesLike == item.isSeriesLike && !Waiting.isAdult(c) &&
                (item.isSeriesLike || year != null && yearOf(c)?.let { kotlin.math.abs(it - year) <= 1 } == true)
        }?.genres.orEmpty()
    }

    suspend fun of(item: MediaItem): List<String> {
        now(item).ifEmpty { null }?.let { return it }
        val k = key(item)
        if (known.containsKey(k) || Waiting.isAdult(item)) return emptyList()
        return try {
            val kind = if (item.isSeriesLike) "tv" else "movie"
            val hit = SubtitleServer.names(item.title).firstNotNullOfOrNull { n ->
                SubtitleServer.match(SubtitleServer.tmdb("/search/$kind?query=" + Tmdb.enc(n)).optJSONArray("results").objects(), n, yearOf(item), item.isSeriesLike)
            }
            val ids = hit?.optJSONArray("genre_ids")
            (0 until (ids?.length() ?: 0)).mapNotNull { NAMES[ids!!.optInt(it)] }.also { known[k] = it }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList() // Not remembered: asked again the next time the title is looked at.
        }
    }

    /** TMDB's own list, for films and series. */
    private val NAMES = mapOf(
        28 to "Action", 12 to "Adventure", 16 to "Animation", 35 to "Comedy", 80 to "Crime", 99 to "Documentary", 18 to "Drama", 10751 to "Family",
        14 to "Fantasy", 36 to "History", 27 to "Horror", 10402 to "Music", 9648 to "Mystery", 10749 to "Romance", 878 to "Sci-Fi", 10770 to "TV Movie",
        53 to "Thriller", 10752 to "War", 37 to "Western", 10759 to "Action & Adventure", 10762 to "Kids", 10763 to "News", 10764 to "Reality",
        10765 to "Sci-Fi & Fantasy", 10766 to "Soap", 10767 to "Talk", 10768 to "War & Politics"
    )
}
