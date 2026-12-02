package com.example.ui.components

import com.example.data.model.CaptionTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Finds a subtitle on OpenSubtitles.com for a video that has none (key set in the Admin panel).
 * A Bangla subtitle is used as it is; otherwise an English one is fetched so AI Translate can
 * turn it into Bangla (or any language).
 */
object OnlineSubtitles {
    private const val API = "https://api.opensubtitles.com/api/v1"

    val key: String get() = RemoteConsole.config?.openSubtitlesKey.orEmpty()
    val enabled: Boolean get() = key.isNotBlank()

    sealed class Result {
        data class Found(val track: CaptionTrack, val isBangla: Boolean) : Result()
        data class Failed(val message: String) : Result()
    }

    private fun call(path: String, method: String = "GET", body: String? = null): Pair<Int, String> {
        val c = (URL(API + path).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 10000
            readTimeout = 20000
            instanceFollowRedirects = true
            setRequestProperty("Api-Key", key)
            setRequestProperty("User-Agent", "Cinedor v1.0")
            setRequestProperty("Accept", "application/json")
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
            }
        }
        return try {
            if (body != null) c.outputStream.use { it.write(body.toByteArray()) }
            val code = c.responseCode
            code to ((if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty())
        } finally {
            c.disconnect()
        }
    }

    /** "Godzilla Minus Zero [Hindi][CAM] • S1 E3" → name, year, season, episode. */
    private data class Query(val name: String, val year: String, val season: Int?, val episode: Int?)

    private fun parse(title: String): Query {
        val se = Regex("(?i)\\bS(\\d{1,2})\\s*E(\\d{1,3})\\b").find(title)
        val season = se?.groupValues?.get(1)?.toIntOrNull() ?: Regex("(?i)\\bS(\\d{1,2})\\b").find(title)?.groupValues?.get(1)?.toIntOrNull()
        val year = Regex("\\b(19|20)\\d{2}\\b").find(title)?.value.orEmpty()
        val name = title
            .substringBefore(" • ")
            .replace(Regex("\\[[^\\]]*\\]|\\([^)]*\\)"), " ")
            .replace(Regex("(?i)\\bS\\d{1,2}(\\s*E\\d{1,3})?\\b.*$"), " ")
            .replace(Regex("\\b(19|20)\\d{2}\\b"), " ")
            .replace(Regex("(?i)\\b(hindi|bangla|bengali|tamil|telugu|dubbed|dual audio|cam|hdrip|web-?dl|hdtc|hdts|1080p|720p|480p)\\b"), " ")
            .replace(Regex("\\s+"), " ").trim()
        return Query(name, year, season, se?.groupValues?.get(2)?.toIntOrNull())
    }

    suspend fun find(title: String): Result = withContext(Dispatchers.IO) {
        if (!enabled) return@withContext Result.Failed("Online subtitles are not set up yet.")
        runCatching {
            val q = parse(title)
            if (q.name.length < 2) return@runCatching Result.Failed("Couldn't read the movie name.")
            // OpenSubtitles wants the parameters in alphabetical order and in lower case.
            val params = buildList {
                if (q.episode != null) add("episode_number=${q.episode}")
                add("languages=bn,en")
                add("query=" + URLEncoder.encode(q.name.lowercase(), "UTF-8").replace("+", "%20"))
                if (q.season != null) add("season_number=${q.season}")
                if (q.year.isNotBlank() && q.season == null) add("year=${q.year}")
            }.joinToString("&")
            val (code, body) = call("/subtitles?$params")
            if (code == 401 || code == 403) return@runCatching Result.Failed("The subtitle key in the Admin panel is not valid.")
            if (code !in 200..299) return@runCatching Result.Failed("Subtitle search is busy. Try again later.")
            val data = JSONObject(body).optJSONArray("data")
                ?: return@runCatching Result.Failed("No subtitle found for this video.")
            data class Hit(val fileId: Long, val lang: String, val downloads: Int)
            val hits = (0 until data.length()).mapNotNull { i ->
                val a = data.optJSONObject(i)?.optJSONObject("attributes") ?: return@mapNotNull null
                val file = a.optJSONArray("files")?.optJSONObject(0) ?: return@mapNotNull null
                Hit(file.optLong("file_id"), a.optString("language"), a.optInt("download_count"))
            }.filter { it.fileId > 0 }
            val best = hits.filter { it.lang == "bn" }.maxByOrNull { it.downloads }
                ?: hits.filter { it.lang == "en" }.maxByOrNull { it.downloads }
                ?: return@runCatching Result.Failed("No subtitle found for this video.")
            val (dCode, dBody) = call("/download", "POST", JSONObject().put("file_id", best.fileId).put("sub_format", "srt").toString())
            if (dCode == 406 || dCode == 429) return@runCatching Result.Failed("Today's free subtitle downloads are used up. Try again tomorrow.")
            if (dCode !in 200..299) return@runCatching Result.Failed("Couldn't download the subtitle. Try again later.")
            val link = JSONObject(dBody).optString("link")
            if (!link.startsWith("http")) return@runCatching Result.Failed("Couldn't download the subtitle.")
            val bangla = best.lang == "bn"
            Result.Found(
                CaptionTrack(
                    id = "os_${best.fileId}",
                    language = best.lang,
                    label = if (bangla) "Bangla (online)" else "English (online)",
                    url = link
                ),
                bangla
            )
        }.getOrElse { Result.Failed("Subtitle search failed. Check the internet and try again.") }
    }
}
