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
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * "Coming Soon" titles from TMDB (movies releasing in the next months: worldwide, Hindi, Bangla, South Indian),
 * used when the movie servers have no upcoming list. The key is TMDB's public read key already used by the website.
 */
object TmdbUpcoming {
    internal const val KEY = "17509a46d9802f1f5b73bf7b9d8bad7c"
    private const val IMG = "https://image.tmdb.org/t/p/"

    private val langName = mapOf(
        "en" to "English", "hi" to "Hindi", "bn" to "Bangla", "ta" to "Tamil", "te" to "Telugu",
        "ml" to "Malayalam", "kn" to "Kannada", "ko" to "Korean", "ja" to "Japanese"
    )

    @Volatile private var cache: Pair<Long, List<MediaItem>>? = null

    suspend fun fetch(): List<MediaItem> {
        cache?.let { (at, list) -> if (System.currentTimeMillis() - at < 6L * 3600_000 && list.isNotEmpty()) return list }
        val out = withContext(Dispatchers.IO) {
            val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            val from = fmt.format(Calendar.getInstance().time)
            val to = fmt.format(Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, 200) }.time)
            fun url(lang: String?, page: Int) =
                "https://api.themoviedb.org/3/discover/movie?api_key=$KEY&language=en-US&sort_by=popularity.desc" +
                    "&include_adult=false&primary_release_date.gte=$from&primary_release_date.lte=$to&page=$page" +
                    (if (lang != null) "&with_original_language=$lang" else "")
            val queries = listOf(url(null, 1), url(null, 2), url("hi", 1), url("bn", 1), url("te", 1), url("ta", 1), url("ml", 1))
            coroutineScope {
                queries.map { q -> async { runCatching { read(q) }.getOrDefault(emptyList()) } }
                    .flatMap { it.await() }
            }
        }
        // Soonest first (detailPath holds the raw yyyy-MM-dd date).
        val list = out.distinctBy { it.id }.sortedBy { it.detailPath }
        if (list.isNotEmpty()) cache = System.currentTimeMillis() to list
        return list
    }

    /** Tries the main TMDB host, then its alias (some networks block one of them). */
    private fun read(u: String): List<MediaItem> =
        runCatching { readOne(u) }.getOrElse { readOne(u.replace("api.themoviedb.org", "api.tmdb.org")) }

    private fun readOne(u: String): List<MediaItem> {
        val c = URL(u).openConnection() as HttpURLConnection
        c.connectTimeout = 6000; c.readTimeout = 8000
        val text = try { c.inputStream.bufferedReader().readText() } finally { c.disconnect() }
        val arr = JSONObject(text).optJSONArray("results") ?: return emptyList()
        val outFmt = SimpleDateFormat("d MMM", Locale.US)
        val inFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val poster = o.optString("poster_path").takeIf { it.isNotBlank() && it != "null" } ?: return@mapNotNull null
            val title = o.optString("title").ifBlank { return@mapNotNull null }
            val date = o.optString("release_date")
            val pretty = runCatching { outFmt.format(inFmt.parse(date)!!) }.getOrDefault(date)
            val back = o.optString("backdrop_path").takeIf { it.isNotBlank() && it != "null" }
            MediaItem(
                id = "tmdb_up_" + o.optInt("id"),
                title = title,
                posterUrl = IMG + "w500" + poster,
                backdropUrl = back?.let { IMG + "w780" + it } ?: (IMG + "w500" + poster),
                mediaType = MediaCategoryType.MOVIE,
                source = "tmdb",
                year = date.take(4),
                rating = o.optDouble("vote_average", 0.0).takeIf { it > 0 }?.let { String.format(Locale.US, "%.1f", it) }.orEmpty(),
                languageBadge = langName[o.optString("original_language")].orEmpty(),
                releaseDate = pretty,
                detailPath = date, // raw date, used for sorting
                description = o.optString("overview")
            )
        }
    }

    /** Release moment (start of that day, local time) of a Coming Soon title, or null when unknown. */
    fun releaseMillis(item: MediaItem): Long? {
        val raw = item.detailPath.takeIf { Regex("\\d{4}-\\d{2}-\\d{2}").matches(it) } ?: return null
        return runCatching { SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(raw)?.time }.getOrNull()
    }

    /** Full details of a Coming Soon title (story, runtime, genres, cast with photos). */
    suspend fun detail(item: MediaItem): com.example.data.model.MediaDetail? = withContext(Dispatchers.IO) {
        val id = item.id.removePrefix("tmdb_up_").toIntOrNull() ?: return@withContext null
        runCatching {
            val c = URL("https://api.themoviedb.org/3/movie/$id?api_key=$KEY&language=en-US&append_to_response=credits").openConnection() as HttpURLConnection
            c.connectTimeout = 6000; c.readTimeout = 8000
            val text = try { c.inputStream.bufferedReader().readText() } finally { c.disconnect() }
            val o = JSONObject(text)
            val genres = o.optJSONArray("genres")?.let { a -> (0 until a.length()).map { a.getJSONObject(it).optString("name") } }.orEmpty()
            val mins = o.optInt("runtime", 0)
            val cast = o.optJSONObject("credits")?.optJSONArray("cast")?.let { a ->
                (0 until minOf(a.length(), 14)).mapNotNull { i ->
                    val m = a.optJSONObject(i) ?: return@mapNotNull null
                    val prof = m.optString("profile_path").takeIf { it.isNotBlank() && it != "null" }
                    com.example.data.model.CastMember(
                        id = "tmdb_p_" + m.optInt("id"),
                        name = m.optString("name"),
                        role = m.optString("character"),
                        avatarUrl = prof?.let { IMG + "w185" + it }.orEmpty()
                    )
                }
            }.orEmpty()
            com.example.data.model.MediaDetail(
                item = item.copy(
                    genres = genres.filter { it.isNotBlank() },
                    description = o.optString("overview").ifBlank { item.description }
                ),
                synopsis = o.optString("overview").ifBlank { item.description },
                durationText = if (mins > 0) "${mins / 60}h ${mins % 60}m" else "",
                cast = cast
            )
        }.getOrNull()
    }
}
