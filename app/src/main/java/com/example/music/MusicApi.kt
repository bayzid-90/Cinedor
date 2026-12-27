package com.example.music

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/** One song. [streamUrl] plays the full track. */
data class Track(
    val id: String,
    val title: String,
    val artist: String,
    val cover: String,
    val streamUrl: String,
    val durationSec: Int = 0,
    val genre: String = "",
    val plays: Long = 0,
    /** The whole title as YouTube has it, with the singers. Not kept in the favourites. */
    val full: String = ""
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("title", title).put("artist", artist).put("cover", cover)
        .put("url", streamUrl).put("dur", durationSec).put("genre", genre).put("plays", plays)

    companion object {
        fun fromJson(o: JSONObject): Track? {
            val url = o.optString("url")
            if (url.isBlank()) return null
            return Track(
                id = o.optString("id").ifBlank { url },
                title = o.optString("title"),
                artist = o.optString("artist"),
                cover = o.optString("cover"),
                streamUrl = url,
                durationSec = o.optInt("dur"),
                genre = o.optString("genre"),
                plays = o.optLong("plays")
            )
        }
    }
}

/**
 * Free, legal full-length music from Audius (open music network, no key needed), plus the songs
 * the admin adds in the Admin panel ("musicTracks").
 */
object MusicApi {
    private const val APP = "Cinedor"
    private val client = OkHttpClient.Builder().dns(com.example.data.remote.SmartDns).addInterceptor(com.example.data.remote.MultiNet)
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    /** Genres shown as chips (names as Audius uses them). */
    val genres = listOf(
        "All", "Electronic", "Hip-Hop/Rap", "Pop", "Lo-Fi", "R&B/Soul", "Rock",
        "Alternative", "Ambient", "Acoustic", "Latin", "World", "Jazz", "Classical", "Dance & EDM"
    )

    @Volatile private var host: String? = null

    /** Replaced in tests. */
    @Volatile internal var ask: ((String) -> String?)? = null

    private fun get(url: String): String? = ask?.let { return it(url) } ?: runCatching {
        client.newCall(Request.Builder().url(url).header("User-Agent", "Cinedor-App").build()).execute().use { r ->
            if (r.isSuccessful) r.body?.string() else null
        }
    }.getOrNull()

    /** A working Audius server (the list changes, so it is asked for once per app start). */
    private fun base(): String {
        host?.let { return it }
        val list = get("https://api.audius.co")?.let { body ->
            runCatching { JSONObject(body).optJSONArray("data") }.getOrNull()
        }
        val picked = list?.let { arr -> (0 until arr.length()).map { arr.optString(it) }.filter { it.startsWith("https://") }.shuffled().firstOrNull() }
            ?: "https://api.audius.co"
        host = picked
        return picked
    }

    private fun tracks(path: String): List<Track> {
        val b = base()
        val sep = if (path.contains("?")) "&" else "?"
        val body = get("$b/v1$path${sep}app_name=$APP")
            ?: run { host = null; get("https://api.audius.co/v1$path${sep}app_name=$APP") }
            ?: return emptyList()
        val arr = runCatching { JSONObject(body).optJSONArray("data") }.getOrNull() ?: JSONArray()
        val streamBase = host ?: "https://api.audius.co"
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val id = o.optString("id")
            if (id.isBlank() || o.optBoolean("is_streamable", true).not()) return@mapNotNull null
            val art = o.optJSONObject("artwork")
            Track(
                id = "au_$id",
                title = o.optString("title"),
                artist = o.optJSONObject("user")?.optString("name").orEmpty(),
                cover = art?.optString("480x480")?.ifBlank { null } ?: art?.optString("150x150").orEmpty(),
                streamUrl = "$streamBase/v1/tracks/$id/stream?app_name=$APP",
                durationSec = o.optInt("duration"),
                genre = o.optString("genre"),
                plays = o.optLong("play_count")
            )
        }
    }

    suspend fun trending(genre: String = "All"): List<Track> = withContext(Dispatchers.IO) {
        val g = if (genre == "All") "" else "&genre=" + URLEncoder.encode(genre, "UTF-8")
        tracks("/tracks/trending?time=week$g")
    }

    suspend fun search(query: String): List<Track> = withContext(Dispatchers.IO) {
        if (query.isBlank()) emptyList() else tracks("/tracks/search?query=" + URLEncoder.encode(query.trim(), "UTF-8"))
    }

    /** Songs added in the Admin panel. */
    fun adminTracks(): List<Track> =
        com.example.ui.components.RemoteConsole.config?.musicTracks.orEmpty().map { t ->
            Track(
                id = "ad_" + (t.url.hashCode().toString()),
                title = t.title,
                artist = t.artist.ifBlank { "Cinedor" },
                cover = t.cover,
                streamUrl = t.url,
                genre = "Cinedor"
            )
        }
}
