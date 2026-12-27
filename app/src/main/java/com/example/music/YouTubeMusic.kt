package com.example.music

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/** A YouTube music video, played with YouTube's own player inside the app. */
data class YtVideo(val id: String, val title: String, val channel: String, val thumb: String)

/**
 * YouTube songs through the official YouTube Data API (key set in the Admin panel) and the
 * official YouTube player. Charts cost little quota; searches are kept in memory so the same
 * search is not asked twice.
 */
object YouTubeMusic {
    private val client = OkHttpClient.Builder().dns(com.example.data.remote.SmartDns).addInterceptor(com.example.data.remote.MultiNet)
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()
    private val cache = HashMap<String, List<YtVideo>>()

    val key: String get() = com.example.ui.components.RemoteConsole.config?.youtubeKey.orEmpty()
    val enabled: Boolean get() = key.isNotBlank()
    val playlists get() = com.example.ui.components.RemoteConsole.config?.musicPlaylists.orEmpty()

    private fun get(url: String): JSONObject? = runCatching {
        client.newCall(Request.Builder().url(url).header("User-Agent", "Cinedor-App").build()).execute().use { r ->
            if (r.isSuccessful) r.body?.string()?.let(::JSONObject) else null
        }
    }.getOrNull()

    private fun thumbOf(sn: JSONObject?): String {
        val t = sn?.optJSONObject("thumbnails") ?: return ""
        return listOf("high", "medium", "default").firstNotNullOfOrNull { t.optJSONObject(it)?.optString("url")?.takeIf { u -> u.isNotBlank() } }.orEmpty()
    }

    private fun cleanTitle(t: String): String = t
        .replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'")

    /** A refresh: the charts and playlists are asked for again (searches cost far more, so they stay). */
    fun forgetLists() = synchronized(cache) { cache.keys.removeAll { it.startsWith("chart_") || it.startsWith("pl_") }; Unit }

    private suspend fun cached(k: String, block: () -> List<YtVideo>): List<YtVideo> = withContext(Dispatchers.IO) {
        synchronized(cache) { cache[k] }?.let { return@withContext it }
        val v = block()
        if (v.isNotEmpty()) synchronized(cache) { cache[k] = v }
        v
    }

    /** Most popular music videos in a country right now (BD, IN, US…). */
    suspend fun charts(region: String): List<YtVideo> = cached("chart_$region") {
        if (!enabled) return@cached emptyList()
        val j = get("https://www.googleapis.com/youtube/v3/videos?part=snippet&chart=mostPopular&videoCategoryId=10&maxResults=50&regionCode=$region&key=$key")
        val items = j?.optJSONArray("items") ?: return@cached emptyList()
        (0 until items.length()).mapNotNull { i ->
            val o = items.optJSONObject(i) ?: return@mapNotNull null
            val sn = o.optJSONObject("snippet")
            YtVideo(o.optString("id"), cleanTitle(sn?.optString("title").orEmpty()), sn?.optString("channelTitle").orEmpty(), thumbOf(sn))
        }.filter { it.id.isNotBlank() }
    }

    suspend fun search(q: String): List<YtVideo> = cached("q_" + q.lowercase().trim()) {
        if (!enabled || q.isBlank()) return@cached emptyList()
        val j = get(
            "https://www.googleapis.com/youtube/v3/search?part=snippet&type=video&videoCategoryId=10&videoEmbeddable=true&maxResults=25&q=" +
                URLEncoder.encode(q.trim(), "UTF-8") + "&key=$key"
        )
        val items = j?.optJSONArray("items") ?: return@cached emptyList()
        (0 until items.length()).mapNotNull { i ->
            val o = items.optJSONObject(i) ?: return@mapNotNull null
            val id = o.optJSONObject("id")?.optString("videoId").orEmpty()
            val sn = o.optJSONObject("snippet")
            if (id.isBlank()) null else YtVideo(id, cleanTitle(sn?.optString("title").orEmpty()), sn?.optString("channelTitle").orEmpty(), thumbOf(sn))
        }
    }

    /** Songs of a playlist (needs the key; without it the player plays the playlist by itself). */
    suspend fun playlist(id: String): List<YtVideo> = cached("pl_$id") {
        if (!enabled) return@cached emptyList()
        val j = get("https://www.googleapis.com/youtube/v3/playlistItems?part=snippet&maxResults=50&playlistId=$id&key=$key")
        val items = j?.optJSONArray("items") ?: return@cached emptyList()
        (0 until items.length()).mapNotNull { i ->
            val sn = items.optJSONObject(i)?.optJSONObject("snippet") ?: return@mapNotNull null
            val vid = sn.optJSONObject("resourceId")?.optString("videoId").orEmpty()
            val title = cleanTitle(sn.optString("title"))
            if (vid.isBlank() || title == "Private video" || title == "Deleted video") null
            else YtVideo(vid, title, sn.optString("videoOwnerChannelTitle"), thumbOf(sn))
        }
    }
}
