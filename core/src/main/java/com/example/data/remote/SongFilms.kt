package com.example.data.remote

import com.example.data.model.MediaCategoryType
import com.example.data.model.MediaItem
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException

/** The film a song is from, read out of the song's own title and made sure of at TMDB. */
object SongFilms {
    private val known = ConcurrentHashMap<String, MediaItem>()
    private val none = ConcurrentHashMap.newKeySet<String>()
    private val NOISE = Regex("""\b(video|videos|audio|song|songs|lyrics?|lyrical|official|music|studio|records?|full|hd|4k|8k|season \w+|bangla|hindi|new|vol|feat|ft|film|movie)\b""", RegexOption.IGNORE_CASE)

    private val FROM = Regex("""[(\[]\s*from\s+(?:the (?:movie|film)\s+)?(.+?)\s*[)\]]""", RegexOption.IGNORE_CASE)
    private val BENGALI = Regex("[\u0980-\u09ff]")

    /** Tests replace this. */
    @Volatile var ask: suspend (String) -> List<org.json.JSONObject> = { name -> Tmdb.get("/search/movie?include_adult=false&query=" + Tmdb.enc(name)).optJSONArray("results").objects() }

    internal fun flat(s: String) = java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFD).replace(Regex("[^\\p{L}\\p{N}\\p{Mc}]"), "")

    /** "Tere Hawaale | Laal Singh Chaddha | Aamir, Kareena | Pritam" → what may be a film's name, best first. */
    fun names(full: String, singer: String, lang: String = "hi"): List<String> {
        // "Shallow (from A Star Is Born)" says it plainly. English titles say it no other way: a part of one is as often the song itself.
        val from = FROM.find(full)?.groupValues?.get(1)?.replace(Regex("[®™\"“”']"), "")?.trim()?.takeIf { it.length in 2..50 }
        if (from != null || lang == "en") return listOfNotNull(from, from?.replace(Regex("""\s*:?\s*the movie$""", RegexOption.IGNORE_CASE), "")?.trim()).filter { it.length > 1 }.distinct()
        val parts = full.replace(Regex("""[(\[][^)\]]*[)\]]"""), " ").split('|', '｜', '॥', '।').map { it.trim() }.filter { it.isNotEmpty() }
        val first = parts.firstOrNull() ?: return emptyList()
        // "Heropanti: Raat Bhar" and "Kesariya - Brahmāstra" say it in the first part.
        val inFirst = listOfNotNull(first.substringBefore(':', "").trim(), first.substringAfterLast(" - ", "").trim())
        return (parts.drop(1).take(3) + inFirst)
            .filter { it.length in 3..40 && ',' !in it && '&' !in it && !it.contains(Regex("""\bx\b""", RegexOption.IGNORE_CASE)) && !NOISE.containsMatchIn(it) && flat(it) != flat(singer) }
            // "Konna | কন্যা": the song's name once more in its own letters.
            .filterNot { it == parts.getOrNull(1) && BENGALI.containsMatchIn(it) && !BENGALI.containsMatchIn(first) }
            .distinctBy { flat(it) }.take(3)
    }

    suspend fun of(full: String, singer: String, lang: String): MediaItem? {
        val key = "$lang|$full"
        known[key]?.let { return it }
        if (key in none) return null
        var sure = true
        for (n in names(full, singer, lang)) {
            val hits = try { ask(n) } catch (e: CancellationException) { throw e } catch (e: Exception) { sure = false; continue }
            val f = flat(n)
            val o = hits.firstOrNull { o ->
                val same = listOf(o.text("title"), o.text("original_title")).any { t -> flat(t) == f || (f.length >= 6 && flat(t.substringBefore(':').replace(Regex("""\s+(Part|Chapter)\b.*""", RegexOption.IGNORE_CASE), "")) == f) }
                same && o.text("original_language") == lang && o.text("poster_path").isNotBlank() && o.text("release_date").length >= 4 && (lang == "bn" || o.optInt("vote_count") >= 5)
            } ?: continue
            val poster = Tmdb.IMG + "w342" + o.text("poster_path")
            return MediaItem(
                id = "tmdb_movie_" + o.optInt("id"), title = o.text("title"), posterUrl = poster,
                backdropUrl = o.text("backdrop_path").takeIf { it.isNotBlank() }?.let { Tmdb.IMG + "w780" + it } ?: poster,
                mediaType = MediaCategoryType.MOVIE, source = TmdbPeople.SOURCE, year = o.text("release_date").take(4),
                description = o.text("original_title").takeIf { it != o.text("title") }.orEmpty()
            ).also { known[key] = it }
        }
        if (sure) none += key
        return null
    }

    fun forget() { known.clear(); none.clear() }
}
