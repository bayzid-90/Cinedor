package com.example.data.remote

import com.example.data.model.MediaCategoryType
import com.example.data.model.MediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

/** What AniList knows about one anime (score, episodes, airing...). */
data class AniInfo(
    val id: Int,
    val title: String,
    val romaji: String,
    val score: Int?,
    val episodes: Int?,
    val status: String,
    val format: String,
    val year: String,
    val nextEpisode: Int?,
    val nextInSeconds: Long?,
    val studio: String,
    val cover: String,
    val banner: String,
    val genres: List<String>,
    val description: String
) {
    /** "Airing", "Finished"... in plain words. */
    val statusLabel: String
        get() = when (status) {
            "RELEASING" -> "Airing"
            "FINISHED" -> "Finished"
            "NOT_YET_RELEASED" -> "Coming soon"
            "CANCELLED" -> "Cancelled"
            "HIATUS" -> "On break"
            else -> ""
        }

    fun toMediaItem(): MediaItem = MediaItem(
        id = "anilist:$id",
        title = title,
        posterUrl = cover,
        backdropUrl = banner.ifBlank { cover },
        mediaType = MediaCategoryType.ANIME,
        source = "anilist",
        year = year,
        rating = score?.let { String.format(java.util.Locale.US, "%.1f", it / 10f) }.orEmpty(),
        genres = genres,
        country = "Japan",
        // The Japanese (romaji) name, used to find the title on the servers when the English one isn't there.
        detailPath = romaji,
        description = description
    )
}

/**
 * AniList (free public GraphQL API, no key): trending anime for the Anime tab and score / episodes /
 * airing info on anime pages. Playing still happens from Cinedor's own servers.
 */
object AniList {
    private const val URL_API = "https://graphql.anilist.co"
    private const val FIELDS = """
        id title { romaji english } coverImage { extraLarge large } bannerImage averageScore episodes
        status format seasonYear genres description(asHtml: false) countryOfOrigin
        nextAiringEpisode { episode timeUntilAiring } studios(isMain: true) { nodes { name } }
    """

    private val infoCache = ConcurrentHashMap<String, Pair<Long, AniInfo?>>()
    @Volatile private var trendingCache: Triple<Int, Long, List<AniInfo>>? = null
    private const val TTL = 3L * 3600_000

    /** Anime trending on AniList right now (one page of 30). */
    suspend fun trending(page: Int = 1): List<AniInfo> {
        trendingCache?.let { (p, at, list) -> if (p == page && System.currentTimeMillis() - at < TTL && list.isNotEmpty()) return list }
        val q = "query(\$p:Int){Page(page:\$p,perPage:30){media(type:ANIME,sort:TRENDING_DESC,isAdult:false){$FIELDS}}}"
        val list = runCatching {
            val data = post(q, JSONObject().put("p", page))
            val arr = data.optJSONObject("Page")?.optJSONArray("media") ?: JSONArray()
            (0 until arr.length()).mapNotNull { parse(arr.optJSONObject(it)) }
        }.getOrDefault(emptyList())
        if (list.isNotEmpty()) trendingCache = Triple(page, System.currentTimeMillis(), list)
        return list
    }

    /** AniList's best match for a title, or null (cached, also when nothing is found). */
    suspend fun find(title: String): AniInfo? {
        val key = clean(title)
        if (key.length < 2) return null
        infoCache[key]?.let { (at, v) -> if (System.currentTimeMillis() - at < TTL) return v }
        val q = "query(\$s:String){Media(search:\$s,type:ANIME,isAdult:false){$FIELDS}}"
        val found = runCatching { parse(post(q, JSONObject().put("s", key)).optJSONObject("Media")) }.getOrNull()
            ?.takeIf { same(it, key) }
        infoCache[key] = System.currentTimeMillis() to found
        return found
    }

    /** "Solo Leveling S2 [Hindi Dub] 1080p" → "solo leveling". */
    fun clean(title: String): String = title.lowercase()
        .replace(Regex("\\[[^\\]]*\\]|\\([^)]*\\)"), " ")
        .replace(Regex("\\b(season|s)\\s*\\d+\\b|\\b(hindi|tamil|telugu|bangla|english|dubbed|dub|sub|dual audio|\\d{3,4}p)\\b"), " ")
        .replace(Regex("[^\\p{L}\\p{N} ]"), " ")
        .replace(Regex("\\s+"), " ").trim()

    /** True when AniList's answer really is the asked title (not a loose search hit). */
    fun same(info: AniInfo, asked: String): Boolean {
        val a = clean(asked)
        return listOf(info.title, info.romaji).map { clean(it) }.filter { it.isNotBlank() }.any { t ->
            t == a || (a.length >= 4 && (t.startsWith(a) || a.startsWith(t)))
        }
    }

    private val drawnMemo = java.util.concurrent.ConcurrentHashMap<String, Boolean>()

    /**
     * Which of these titles are animation (AniList knows one of exactly that name). One-word short
     * names are left out: too many films share them. With no answer, none are reported.
     */
    suspend fun animated(titles: List<String>): Set<String> {
        val names = titles.associateWith { clean(it) }.filterValues { it.length >= 8 && ' ' in it }
        val ask = names.values.distinct().filterNot { drawnMemo.containsKey(it) }
        ask.chunked(20).forEach { part ->
            runCatching {
                val q = "{" + part.withIndex().joinToString(" ") { (i, n) ->
                    "a$i:Page(perPage:3){media(search:" + JSONObject.quote(n) + ",type:ANIME){title{romaji english} synonyms}}"
                } + "}"
                val data = post(q, JSONObject())
                part.forEachIndexed { i, n ->
                    val media = data.optJSONObject("a$i")?.optJSONArray("media") ?: return@forEachIndexed
                    drawnMemo[n] = (0 until media.length()).any { k ->
                        val m = media.getJSONObject(k)
                        val t = m.optJSONObject("title"); val syn = m.optJSONArray("synonyms")
                        (listOf(t?.optString("romaji"), t?.optString("english")) + (0 until (syn?.length() ?: 0)).map { syn!!.optString(it) })
                            .filterNotNull().map { clean(it) }.any { x -> x == n || (n.length >= 14 && x.startsWith(n)) || (x.length >= 14 && n.startsWith(x)) }
                    }
                }
            }
        }
        return names.filterValues { drawnMemo[it] == true }.keys
    }

    private fun parse(m: JSONObject?): AniInfo? {
        m ?: return null
        val t = m.optJSONObject("title") ?: return null
        val english = t.optString("english").takeIf { it.isNotBlank() && it != "null" }
        val romaji = t.optString("romaji").takeIf { it.isNotBlank() && it != "null" } ?: return null
        val cover = m.optJSONObject("coverImage")?.let { c ->
            c.optString("extraLarge").takeIf { it.startsWith("http") } ?: c.optString("large")
        }.orEmpty()
        val next = m.optJSONObject("nextAiringEpisode")
        val genres = m.optJSONArray("genres")?.let { g -> (0 until g.length()).map { g.optString(it) } }.orEmpty()
        return AniInfo(
            id = m.optInt("id"),
            title = english ?: romaji,
            romaji = romaji,
            score = m.optInt("averageScore", 0).takeIf { it > 0 },
            episodes = m.optInt("episodes", 0).takeIf { it > 0 },
            status = m.optString("status"),
            format = m.optString("format").takeIf { it != "null" }.orEmpty(),
            year = m.optInt("seasonYear", 0).takeIf { it > 0 }?.toString().orEmpty(),
            nextEpisode = next?.optInt("episode", 0)?.takeIf { it > 0 },
            nextInSeconds = next?.optLong("timeUntilAiring", 0L)?.takeIf { it > 0 },
            studio = m.optJSONObject("studios")?.optJSONArray("nodes")?.optJSONObject(0)?.optString("name").orEmpty(),
            cover = cover,
            banner = m.optString("bannerImage").takeIf { it.startsWith("http") }.orEmpty(),
            genres = genres,
            description = m.optString("description").takeIf { it != "null" }.orEmpty()
                .replace(Regex("<[^>]+>"), "").replace(Regex("\\(Source:[^)]*\\)"), "").trim()
        )
    }

    private suspend fun post(query: String, vars: JSONObject): JSONObject = withContext(Dispatchers.IO) {
        val c = URL(URL_API).openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"
            c.connectTimeout = 6000; c.readTimeout = 8000
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.setRequestProperty("Accept", "application/json")
            c.outputStream.use { it.write(JSONObject().put("query", query).put("variables", vars).toString().toByteArray()) }
            val text = c.inputStream.bufferedReader().readText()
            JSONObject(text).optJSONObject("data") ?: JSONObject()
        } finally {
            c.disconnect()
        }
    }
}
