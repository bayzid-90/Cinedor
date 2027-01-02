package com.example.data.remote

import com.example.data.model.CaptionTrack
import com.example.data.model.MediaItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

/**
 * Subtitles other people made, for a title that is playing. The title's own IMDb number (by way of TMDB) is asked for,
 * with season and episode, so a subtitle can only come to the film or episode it belongs to. New titles need nothing
 * done for them. When it isn't certain which film it is, there are no subtitles rather than another film's.
 */
object SubtitleServer {
    private const val HOST = "https://opensubtitles-v3.strem.io/subtitles"
    private const val EACH = 3

    private val ids = ConcurrentHashMap<String, String>()

    /** What is asked of the internet; tests put their own here. */
    var tmdb: suspend (String) -> JSONObject = { Tmdb.get(it) }
    var page: suspend (String) -> String = { read(it) }

    /** Bangla first, then English. Empty when there are none or it can't be reached. */
    suspend fun find(item: MediaItem, season: Int, episode: Int): List<CaptionTrack> {
        if (Waiting.isAdult(item)) return emptyList()
        val series = season > 0
        return try {
            val id = imdbOf(item, series) ?: return emptyList()
            val path = if (series) "series/$id:$season:$episode" else "movie/$id"
            pick(page("$HOST/$path.json"))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun pick(json: String): List<CaptionTrack> {
        val all = JSONObject(json).optJSONArray("subtitles").objects().mapNotNull { o ->
            val url = o.text("url")
            val lang = when (o.text("lang").lowercase()) { "ben", "bn" -> "bn"; "eng", "en" -> "en"; else -> return@mapNotNull null }
            if (!url.startsWith("https://")) null
            else CaptionTrack(PREFIX + o.text("id").ifBlank { url.hashCode().toString() }, lang, if (lang == "bn") "Bangla" else "English", url)
        }.distinctBy { it.url }
        return all.filter { it.language == "bn" }.take(EACH) + all.filter { it.language == "en" }.take(EACH)
    }

    private const val PREFIX = "online_"
    fun isOurs(c: CaptionTrack): Boolean = c.id.startsWith(PREFIX)

    // ---- Which film is it?

    private fun norm(s: String) = s.lowercase().filter { it.isLetterOrDigit() }

    /** "Delivery from Hell / Paket Santet (2026) Full HD" has two names. */
    fun names(title: String): List<String> = title.split(" / ").map {
        RatingLookup.cleanName(it).replace(Regex("(?i)\\b(full\\s*hd|hdcam|cam|hdts|web-?rip|blu-?ray|\\d{3,4}p|uncut|extended)\\b.*$"), "").trim()
    }.filter { it.length >= 2 }.distinct()

    suspend fun imdbOf(item: MediaItem, series: Boolean): String? {
        val year = item.year.take(4).toIntOrNull() ?: Regex("\\b(19|20)\\d{2}\\b").find(item.title)?.value?.toInt()
        val names = names(item.title)
        val key = "${names.joinToString("/") { norm(it) }}|$year|$series"
        ids[key]?.let { return it.ifEmpty { null } }
        val kind = if (series) "tv" else "movie"
        var found: Int? = null
        for (n in names) {
            found = which(tmdb("/search/$kind?query=" + Tmdb.enc(n)).optJSONArray("results").objects(), n, year, series)
            if (found != null) break
        }
        val imdb = found?.let { tmdb("/$kind/$it/external_ids").text("imdb_id") }?.takeIf { Regex("tt\\d+").matches(it) }
        ids[key] = imdb.orEmpty()
        return imdb
    }

    /** The one result that surely is this title, or null. */
    fun which(found: List<JSONObject>, name: String, year: Int?, series: Boolean): Int? =
        match(found, name, year, series)?.optInt("id")?.takeIf { it > 0 }

    fun match(found: List<JSONObject>, name: String, year: Int?, series: Boolean): JSONObject? {
        val want = norm(name)
        if (want.isEmpty()) return null
        fun began(o: JSONObject) = o.text(if (series) "first_air_date" else "release_date").take(4).toIntOrNull()
        val same = found.filter { o -> listOf("title", "name", "original_title", "original_name").any { norm(o.text(it)) == want } }
        val fits = when {
            year == null -> same
            // A series' year here may be that of its newest season, never one before it began.
            series -> same.filter { o -> began(o)?.let { it <= year + 1 } ?: false }
            else -> same.filter { o -> began(o)?.let { kotlin.math.abs(it - year) <= 1 } ?: false }
        }
        return fits.singleOrNull() ?: fits.filter { year != null && began(it) == year }.singleOrNull()
    }

    private suspend fun read(u: String): String = withContext(Dispatchers.IO) {
        val c = URL(u).openConnection() as HttpURLConnection
        c.connectTimeout = 8000; c.readTimeout = 12000
        c.setRequestProperty("User-Agent", "Cinedor TV")
        try { c.inputStream.bufferedReader().readText() } finally { c.disconnect() }
    }
}
