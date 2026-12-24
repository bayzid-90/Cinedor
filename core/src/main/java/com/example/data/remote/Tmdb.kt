package com.example.data.remote

import com.example.data.model.CastMember
import com.example.data.model.MediaCategoryType
import com.example.data.model.MediaItem
import com.example.data.model.isSeriesLike
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/** Small TMDB reader (same public read key as Coming Soon). Throws when there is no answer. */
internal object Tmdb {
    const val IMG = "https://image.tmdb.org/t/p/"
    private val gate = Semaphore(8)

    fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

    /** The main host, then its alias (some networks block one of them). */
    suspend fun get(path: String): JSONObject = gate.withPermit {
        withContext(Dispatchers.IO) {
            val url = "https://api.themoviedb.org/3$path" + (if ('?' in path) "&" else "?") + "api_key=${TmdbUpcoming.KEY}"
            runCatching { read(url) }.getOrElse { read(url.replace("api.themoviedb.org", "api.tmdb.org")) }
        }
    }

    private fun read(u: String): JSONObject {
        val c = URL(u).openConnection() as HttpURLConnection
        c.connectTimeout = 6000; c.readTimeout = 8000
        return JSONObject(try { c.inputStream.bufferedReader().readText() } finally { c.disconnect() })
    }
}

internal fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }
internal fun JSONObject.text(k: String): String = optString(k).takeIf { it != "null" }.orEmpty().trim()

/** The day a title came out (for a series: its newest episode), asked once per title. */
object ReleaseDates {
    private val known = ConcurrentHashMap<String, String>()

    private fun norm(s: String) = s.lowercase().replace(Regex("[^\\p{L}\\p{N}]"), "")
    private fun yearOf(m: MediaItem) = m.year.take(4).ifBlank { Regex("\\b(19|20)\\d{2}\\b").find(m.title)?.value.orEmpty() }
    private fun key(m: MediaItem) = "${norm(RatingLookup.cleanName(m.title))}|${yearOf(m)}|${m.isSeriesLike}"

    fun cached(m: MediaItem): String? = AddedTime.parseDay(m.releaseDate).takeIf { it > 0 }?.let { m.releaseDate } ?: known[key(m)]

    /** "2026-10-15", or empty when TMDB doesn't surely know this title. */
    suspend fun of(m: MediaItem): String {
        cached(m)?.let { return it }
        val name = RatingLookup.cleanName(m.title)
        if (name.length < 2) return ""
        val year = yearOf(m)
        val found = try {
            if (m.isSeriesLike) {
                val hit = Tmdb.get("/search/tv?query=" + Tmdb.enc(name)).optJSONArray("results").objects()
                    .filter { norm(it.text("name")) == norm(name) || norm(it.text("original_name")) == norm(name) }
                val dates = hit.take(3).map { Tmdb.get("/tv/${it.optInt("id")}").text("last_air_date") }
                // Several shows share a name: the one on air in the year the server gives.
                dates.firstOrNull { year.isNotBlank() && it.startsWith(year) } ?: dates.singleOrNull()?.takeIf { year.isBlank() }.orEmpty()
            } else {
                Tmdb.get("/search/movie?query=" + Tmdb.enc(name) + (if (year.isNotBlank()) "&year=$year" else "")).optJSONArray("results").objects()
                    .filter { norm(it.text("title")) == norm(name) || norm(it.text("original_title")) == norm(name) }
                    .map { it.text("release_date") }.firstOrNull { year.isBlank() || it.startsWith(year) }.orEmpty()
            }
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { return "" }
        known[key(m)] = found
        return found
    }
}

/** An actor or actress. */
data class Person(val id: Int, val name: String, val photo: String, val place: String = "", val born: String = "", val exact: Boolean = false)

data class PersonPage(val person: Person, val films: List<MediaItem>)

/** Actors by name, and everything they were in. */
object TmdbPeople {
    const val SOURCE = "tmdb_person"
    private val pages = ConcurrentHashMap<Int, PersonPage>()
    private val searches = ConcurrentHashMap<String, List<Person>>()

    private fun words(s: String) = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replace(Regex("(?<=[A-Za-z])\\p{Mn}+"), "")
        .lowercase().split(Regex("[^\\p{L}\\p{M}\\p{N}]+")).filter { it.isNotBlank() }

    private fun toPerson(o: JSONObject, exact: Boolean) =
        Person(o.optInt("id"), o.text("name"), o.text("profile_path").ifBlank { null }?.let { Tmdb.IMG + "h632" + it }.orEmpty(), exact = exact)

    /**
     * Actors a search means. Most searches are film names, so a single word counts only when a
     * known actor's name begins with it, and people without a photo never show.
     * [Person.exact] = the whole name was written, so the search is surely about this person.
     */
    suspend fun search(query: String): List<Person> {
        val q = words(query)
        val key = q.joinToString(" ")
        if (key.length < 3) return emptyList()
        searches[key]?.let { return it }
        val hits = Tmdb.get("/search/person?include_adult=false&query=" + Tmdb.enc(key)).optJSONArray("results").objects()
            .filter { it.text("known_for_department") == "Acting" && it.text("profile_path").isNotBlank() && !it.optBoolean("adult") }
            .sortedByDescending { it.optDouble("popularity", 0.0) }
        val latin = key.all { it.code < 0x250 }
        val good = hits.mapNotNull { o ->
            val name = words(o.text("name"))
            val pop = o.optDouble("popularity", 0.0)
            val same = name == q
            val fits = when {
                same -> pop >= 0.1
                // TMDB matched another spelling of the name (Bangla letters, "Joya" for "Jaya").
                q.size >= 2 -> pop >= 0.2 && (!latin || q.count { w -> name.any { it.startsWith(w) } } >= q.size - 1)
                else -> pop >= (if (key.length < 4) 5.0 else 0.4) && (name.firstOrNull()?.startsWith(key) == true || !latin)
            }
            if (fits) toPerson(o, exact = same || q.size >= 2) to pop else null
        }
        val top = good.firstOrNull()?.second ?: 0.0
        return good.filter { it.second >= top * 0.15 }.take(3).map { it.first }.also { searches[key] = it }
    }

    /** The actor of a title's cast list, by TMDB number or by the exact name. */
    suspend fun find(member: CastMember): Person? {
        member.id.removePrefix("tmdb_p_").takeIf { it != member.id }?.toIntOrNull()
            ?.let { return Person(it, member.name, member.avatarUrl) }
        val want = words(member.name)
        return search(member.name).firstOrNull { words(it.name) == want }
    }

    private val selfRx = Regex("(?i)\\b(self|himself|herself|themselves|host|narrator|archive footage)\\b")

    /** Everything already released, newest first, with posters; no talk shows, news or award nights. */
    suspend fun page(id: Int, today: String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(System.currentTimeMillis())): PersonPage {
        pages[id]?.let { return it }
        val o = Tmdb.get("/person/$id?append_to_response=combined_credits")
        val films = o.optJSONObject("combined_credits")?.optJSONArray("cast").objects().mapNotNull { c ->
            val tv = c.text("media_type") == "tv"
            val date = c.text(if (tv) "first_air_date" else "release_date")
            val title = c.text(if (tv) "name" else "title")
            val poster = c.text("poster_path")
            val genres = c.optJSONArray("genre_ids")?.let { a -> (0 until a.length()).map { a.optInt(it) } }.orEmpty()
            if (title.isBlank() || poster.isBlank() || date.length < 10 || date > today || c.optBoolean("adult")) return@mapNotNull null
            if (selfRx.containsMatchIn(c.text("character")) || genres.any { it == 10767 || it == 10763 || it == 10764 }) return@mapNotNull null
            MediaItem(
                id = "tmdb_${if (tv) "tv" else "m"}_${c.optInt("id")}", title = title,
                posterUrl = Tmdb.IMG + "w342" + poster, backdropUrl = Tmdb.IMG + "w342" + poster,
                mediaType = if (tv) MediaCategoryType.SERIES else MediaCategoryType.MOVIE, source = SOURCE,
                year = date.take(4), releaseDate = date,
                rating = c.optDouble("vote_average", 0.0).takeIf { it > 0 }?.let { String.format(Locale.US, "%.1f", it) }.orEmpty(),
                // The title in its own language: a server may use that one.
                description = c.text(if (tv) "original_name" else "original_title")
            )
        }.distinctBy { it.id }.sortedByDescending { it.releaseDate }
        val p = toPerson(o, true).copy(place = o.text("place_of_birth"), born = o.text("birthday"))
        return PersonPage(p, films).also { pages[id] = it }
    }

    private fun flat(s: String) = words(s.replace(Regex("\\[[^\\]]*]|\\([^)]*\\)"), " ")).joinToString("")

    private fun distance(a: String, b: String): Int {
        var prev = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val cur = IntArray(b.length + 1); cur[0] = i
            for (j in 1..b.length) cur[j] = minOf(cur[j - 1] + 1, prev[j] + 1, prev[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            prev = cur
        }
        return prev[b.length]
    }

    /**
     * The same film among a server's search answers. The year must fit (servers write a dub's own
     * year at times, so one year off is fine), and a long name may differ by a letter ("Antaratma").
     */
    fun match(film: MediaItem, found: List<MediaItem>): MediaItem? {
        val want = listOf(film.title, film.description, film.title.substringBefore(':')).map(::flat).filter { it.length >= 2 }.distinct()
        val year = film.year.toIntOrNull()
        fun names(m: MediaItem): List<String> {
            // The name ends where the year, a tag or the season begins: "Leader (2023) …", "Toofan Full HD".
            val name = m.title.substringBefore('[').let { t -> t.substringBefore('(').ifBlank { t } }
                .replace(Regex("(?i)\\b(S\\d{1,2}|Season\\s*\\d+|full hd)\\b.*$"), " ")
            return (listOf(name, RatingLookup.cleanName(m.title)) + name.split('/')).map(::flat).filter { it.isNotBlank() }
        }
        fun off(m: MediaItem): Int? {
            val y = m.year.take(4).toIntOrNull() ?: Regex("\\b(19|20)\\d{2}\\b").find(m.title)?.value?.toIntOrNull()
            return if (y == null || year == null) null else kotlin.math.abs(y - year)
        }
        val pool = found.filter { it.isSeriesLike == film.isSeriesLike }
        // A series goes on for years after the first one, so only its name counts.
        fun yearOk(m: MediaItem, max: Int) = film.isSeriesLike || off(m)?.let { it <= max } != false
        val same = pool.filter { m -> names(m).any { it in want.take(2) } && yearOk(m, 1) }
        return same.minByOrNull { off(it) ?: 5 }
            ?: pool.firstOrNull { m -> names(m).any { it in want } && off(m) == 0 }
            ?: pool.firstOrNull { m -> off(m) == 0 && names(m).any { n -> want.take(2).any { it.length >= 7 && n.length >= 7 && distance(it, n) == 1 } } }
    }
}
