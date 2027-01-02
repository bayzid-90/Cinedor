package com.example.data.remote

import com.example.data.model.CaptionTrack
import com.example.data.model.EpisodeInfo
import com.example.data.model.MediaCategoryType
import com.example.data.model.MediaDetail
import com.example.data.model.MediaItem
import com.example.data.model.SeasonInfo
import com.example.data.model.isSeriesLike
import com.example.data.model.StreamOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runInterruptible
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Servers added in the Admin app with only a link and a key ("API servers"): no new app build is
 * needed for them. Each is asked with one request for one film or episode and answers with its links
 * ([FORMAT]). They are asked together with all the other servers (see [QuickRace]) and are shown to
 * viewers as "Cinedor 8", "Cinedor 9"…
 */
object ApiServers {
    /** [n] = its number, given once by the Admin app, so a title's quality order keeps pointing at it. */
    data class Server(val n: Int, val name: String, val link: String, val key: String, val on: Boolean, val news: String = "") {
        val works: Boolean get() = on && linkOk(link)
    }

    data class Ask(val title: String, val year: String, val series: Boolean, val season: Int, val episode: Int, /** A song or trailer, not a film. */ val clip: Boolean = false, val adult: Boolean = false)

    class Reply(val code: Int, val body: String)

    /**
     * [named] = the answer says which title it is and it is this one; [other] = it is another title.
     * [doubt] = videos of a slightly other length than the film's (see [VideoLength]).
     */
    class Found(
        val streams: List<StreamOption>, val captions: List<CaptionTrack>, val named: Boolean, val other: Boolean = false,
        val doubt: List<StreamOption> = emptyList()
    )

    const val FIRST = 8
    const val LAST = 19

    /** What an API has to understand and answer (copied from the Admin app for whoever makes the API). */
    val FORMAT = """
        REQUEST (GET, https)
        <link>?title=Money Heist&year=2017&type=series&season=1&episode=2
        A movie: type=movie, no season and episode.
        The key comes in the header  X-Api-Key

        ANSWER (JSON)
        {
          "title": "Money Heist",
          "year": "2017",
          "streams": [
            { "url": "https://example.com/video.m3u8", "quality": "Auto", "type": "hls", "language": "English" },
            { "url": "https://example.com/video.mp4", "quality": "720p", "type": "mp4", "language": "Hindi" }
          ],
          "subtitles": [ { "url": "https://example.com/bn.vtt", "language": "Bangla" } ]
        }
        No video: "streams": []
        Answer within 2 seconds. Slower than 8 seconds counts as no answer.

        NEW LIST LINK (only if the API has one; GET, the same key)
        {
          "items": [
            { "title": "Money Heist", "year": "2017", "type": "series", "language": "Hindi",
              "poster": "https://example.com/poster.jpg", "added": "2026-12-24T07:27:28Z",
              "story": "A gang robs the mint.", "seasons": [ { "season": 1, "episodes": 8 } ] }
          ]
        }
        The newest first, 60 at most. "added" is in UTC. A movie has no "seasons".

        OTHER NAMES IN THE LINK
        https://example.com/find?q={title}&y={year}&t={type}&s={season}&e={episode}&k={key}
    """.trimIndent()

    @Volatile var all: List<Server> = emptyList()
        private set

    fun isOn(n: Int): Boolean = all.any { it.n == n && it.works }

    fun configure(list: JSONArray?) {
        val next = (0 until (list?.length() ?: 0)).mapNotNull { i ->
            val o = list?.optJSONObject(i) ?: return@mapNotNull null
            val n = o.optInt("n")
            if (n !in FIRST..LAST) null else Server(n, o.optString("name").trim(), o.optString("link").trim(), o.optString("key").trim(), o.optBoolean("on"), o.optString("news").trim())
        }.distinctBy { it.n }
        if (next == all) return
        all = next
        kept.clear(); resting.clear(); misses.clear(); shows.clear()
    }

    fun linkOk(link: String): Boolean =
        link.startsWith("https://") && ' ' !in link && runCatching { java.net.URI(link.replace(Regex("[{}]"), "")).host.orEmpty() }.getOrDefault("").contains('.')

    // ---------- Asking ----------

    private val client by lazy {
        OkHttpClient.Builder().dns(SmartDns).addInterceptor(MultiNet)
            .connectTimeout(5, TimeUnit.SECONDS).readTimeout(8, TimeUnit.SECONDS).callTimeout(8, TimeUnit.SECONDS)
            // The key goes to the API's own address only, never on to where it redirects.
            .addNetworkInterceptor(Interceptor { c ->
                val r = c.request()
                c.proceed(if (r.tag(String::class.java).let { it == null || it.equals(r.url.host, true) }) r else r.newBuilder().removeHeader("X-Api-Key").build())
            })
            .build()
    }

    /** Replaced in tests. */
    @Volatile var send: (url: String, key: String) -> Reply = { url, key ->
        val host = java.net.URI(url).host
        val req = Request.Builder().url(url).tag(String::class.java, host).header("Accept", "application/json")
            .apply { if (key.isNotBlank()) header("X-Api-Key", key) }.build()
        client.newCall(req).execute().use { r ->
            val source = r.body?.source()
            source?.request(2L * 1024 * 1024)
            Reply(r.code, source?.buffer?.let { it.readUtf8(minOf(it.size, 2L * 1024 * 1024)) }.orEmpty())
        }
    }
    @Volatile var now: () -> Long = System::currentTimeMillis

    fun urlFor(s: Server, a: Ask): String {
        fun e(v: String) = URLEncoder.encode(v, "UTF-8").replace("+", "%20")
        val type = if (a.series) "series" else "movie"
        val se = if (a.series) a.season.toString() else ""
        val ep = if (a.series) a.episode.toString() else ""
        if ('{' in s.link) return s.link.replace("{title}", e(a.title)).replace("{year}", e(a.year)).replace("{type}", type)
            .replace("{season}", se).replace("{episode}", ep).replace("{key}", e(s.key))
        val q = buildList {
            add("title=" + e(a.title))
            if (a.year.isNotBlank()) add("year=" + e(a.year))
            add("type=$type")
            if (a.series) { add("season=$se"); add("episode=$ep") }
        }.joinToString("&")
        return s.link + (if ('?' in s.link) (if (s.link.last() in "?&") "" else "&") else "?") + q
    }

    /** Null when the answer isn't JSON. Common other names of the fields are understood too. */
    fun read(s: Server, a: Ask, body: String): Found? {
        val t = body.trim()
        val root: JSONObject = runCatching { if (t.startsWith("[")) JSONObject().put("streams", JSONArray(t)) else JSONObject(t) }.getOrNull() ?: return null
        val lists = listOf("streams", "links", "sources", "videos", "results", "data")
        fun list(o: JSONObject): JSONArray? = lists.firstNotNullOfOrNull { o.optJSONArray(it) }
        val holder = if (list(root) != null) root else listOf("data", "result").firstNotNullOfOrNull { root.optJSONObject(it) } ?: root
        fun JSONObject.word(vararg names: String) = names.firstNotNullOfOrNull { n -> if (isNull(n)) null else optString(n).trim().takeIf { it.isNotBlank() } }.orEmpty()

        val title = holder.word("title", "name").ifBlank { root.word("title", "name") }
        val year = Regex("(19|20)\\d{2}").find(holder.word("year").ifBlank { root.word("year") })?.value?.toIntOrNull()
        val asked = a.year.take(4).toIntOrNull()
        val sameName = Server2Client.matchName(title).replace(" ", "") == Server2Client.matchName(a.title).replace(" ", "")
        // A series is dated by its first season in one place and by its newest in another.
        val sameYear = a.series || year == null || asked == null || kotlin.math.abs(year - asked) <= 1
        if (title.isNotBlank() && !(sameName && sameYear)) return Found(emptyList(), emptyList(), named = false, other = true)

        val arr = list(holder) ?: JSONArray()
        val streams = (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: arr.optString(i).takeIf { it.startsWith("https://") }?.let { JSONObject().put("url", it) } ?: return@mapNotNull null
            val url = o.word("url", "link", "file", "src")
            if (!url.startsWith("https://")) return@mapNotNull null
            val path = url.substringBefore('?').lowercase()
            val kind = o.word("type", "format").lowercase()
            val format = when {
                path.endsWith(".m3u8") || "hls" in kind || "m3u8" in kind || "mpegurl" in kind -> "HLS"
                path.endsWith(".mpd") || "dash" in kind -> "DASH"
                path.endsWith(".mkv") || "mkv" in kind || "matroska" in kind -> "MKV"
                // A web page isn't a video.
                kind in setOf("web", "embed", "iframe", "page", "html") || path.endsWith(".html") -> return@mapNotNull null
                else -> "MP4"
            }
            val quality = o.word("quality", "label", "resolution", "height").let { if (it.length in 3..4 && it.all(Char::isDigit)) it + "p" else it }.take(20)
                .ifBlank { if (format == "HLS") "Auto" else "HD" }
            StreamOption(
                id = "s${s.n}_$i", label = "$quality • Server ${s.n}", quality = quality, url = url, format = format,
                audioLanguage = o.word("language", "lang", "audio").take(40), sizeText = o.word("size").take(16)
            )
        }.distinctBy { it.url }.take(40)
        val subs = listOf("subtitles", "captions", "subs").firstNotNullOfOrNull { holder.optJSONArray(it) } ?: JSONArray()
        val captions = (0 until subs.length()).mapNotNull { i ->
            val o = subs.optJSONObject(i) ?: return@mapNotNull null
            val url = o.word("url", "link", "file", "src")
            val lang = o.word("language", "lang", "label").take(30).ifBlank { "Subtitle ${i + 1}" }
            if (url.startsWith("https://")) CaptionTrack("s${s.n}_c$i", lang, lang, url) else null
        }
        return Found(streams, captions, named = title.isNotBlank())
    }

    // ---------- New titles ----------

    private val shows = ConcurrentHashMap<String, List<SeasonInfo>>()

    /** 8 for a title from the new list of API server 8; null for every other title. */
    fun numberOf(item: MediaItem): Int? = if (!item.source.startsWith("api")) null else item.source.drop(3).toIntOrNull()?.takeIf { it in FIRST..LAST }

    /** The server's own list of new titles, when it has one ("news" = its link). */
    suspend fun newest(s: Server): List<MediaItem> {
        if (!s.on || !linkOk(s.news)) return emptyList()
        val r = runInterruptible(Dispatchers.IO) { runCatching { send(s.news, s.key) }.getOrNull() } ?: return emptyList()
        return if (r.code in 200..299) readNews(s, r.body) else emptyList()
    }

    suspend fun newest(): List<MediaItem> = coroutineScope { all.map { s -> async { newest(s) } }.awaitAll().flatten() }

    fun readNews(s: Server, body: String): List<MediaItem> {
        val t = body.trim()
        val arr = runCatching { if (t.startsWith("[")) JSONArray(t) else JSONObject(t).let { o -> listOf("items", "results", "data").firstNotNullOfOrNull { o.optJSONArray(it) } } }.getOrNull() ?: return emptyList()
        return (0 until minOf(arr.length(), 60)).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            fun word(vararg n: String) = n.firstNotNullOfOrNull { k -> if (o.isNull(k)) null else o.optString(k).trim().takeIf { it.isNotBlank() } }.orEmpty()
            val name = word("title", "name").take(160)
            val poster = word("poster", "image")
            if (name.isBlank() || !poster.startsWith("https://")) return@mapNotNull null
            val series = word("type").lowercase().let { "series" in it || "tv" in it || "show" in it }
            val lang = word("language", "lang").take(30)
            val title = if (lang.isBlank() || lang.equals("Original", true) || name.contains(lang, true)) name else "$name [$lang]"
            val id = "s${s.n}:" + title.lowercase()
            val seasons = o.optJSONArray("seasons")
            if (series) shows[id] = (0 until (seasons?.length() ?: 0)).mapNotNull { j ->
                val e = seasons!!.optJSONObject(j) ?: return@mapNotNull null
                val n = e.optInt("season", 1).coerceIn(1, 100)
                SeasonInfo(n, "Season $n", (1..e.optInt("episodes", 1).coerceIn(1, 2000)).map { EpisodeInfo(n, it, "Episode $it") })
            }.ifEmpty { listOf(SeasonInfo(1, "Season 1", listOf(EpisodeInfo(1, 1, "Episode 1")))) }
            MediaItem(
                id = id, title = title, posterUrl = poster, backdropUrl = word("backdrop").takeIf { it.startsWith("https://") } ?: poster,
                mediaType = if (series) MediaCategoryType.SERIES else MediaCategoryType.MOVIE, source = "api${s.n}",
                year = word("year").take(4), languageBadge = lang, description = word("story", "overview").take(1000), detailPath = id,
                addedAt = AddedTime.parseUtc(word("added")).takeIf { it <= now() + 60_000L } ?: 0L
            )
        }.distinctBy { it.id }
    }

    /** The title page of a title that came from a new list. */
    suspend fun detail(item: MediaItem): MediaDetail {
        if (item.isSeriesLike && !shows.containsKey(item.id)) numberOf(item)?.let { n -> all.firstOrNull { it.n == n } }?.let { newest(it) }
        return MediaDetail(item = item, synopsis = item.description, seasons = if (item.isSeriesLike) shows[item.id] ?: listOf(SeasonInfo(1, "Season 1", listOf(EpisodeInfo(1, 1, "Episode 1")))) else emptyList())
    }

    // ---------- For the app ----------

    private const val KEEP_MS = 25 * 60_000L
    private const val KEEP_NONE_MS = 5 * 60_000L
    private const val REST_MS = 3 * 60_000L
    private val kept = ConcurrentHashMap<String, Pair<Long, Found>>()
    private val misses = ConcurrentHashMap<Int, Int>()
    private val resting = ConcurrentHashMap<Int, Long>()

    fun askFor(item: MediaItem, isMovie: Boolean, season: Int, episode: Int) =
        Ask(TitleVersions.searchName(item.title).ifBlank { item.title.trim() }, item.year.take(4), !isMovie, season.coerceAtLeast(1), episode.coerceAtLeast(1), item.mediaType == MediaCategoryType.SHORT, AdultRules.isOne(item))

    /** One server's links, kept for 25 minutes. A server that failed three times in a row is left alone for 3 minutes. */
    suspend fun ask(s: Server, a: Ask): Found? {
        val id = "${s.n}|$a"
        kept[id]?.let { (t, f) -> if (now() - t < (if (f.streams.isEmpty() || f.doubt.isNotEmpty()) KEEP_NONE_MS else KEEP_MS)) return f }
        if (now() < (resting[s.n] ?: 0L)) return null
        val found = try {
            val r = runInterruptible(Dispatchers.IO) { send(urlFor(s, a), s.key) }
            // "Not found" is an answer too.
            if (r.code == 404) Found(emptyList(), emptyList(), false) else if (r.code in 200..299) read(s, a, r.body) else null
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { null }
        if (found == null) {
            // Another server won the race and this question was dropped: that isn't the server's fault.
            currentCoroutineContext().ensureActive()
            if (misses.merge(s.n, 1, Int::plus)!! >= 3) { resting[s.n] = now() + REST_MS; misses.remove(s.n) }
            return null
        }
        misses.remove(s.n)
        val right = rightOnes(a, found)
        if (kept.size > 300) kept.clear()
        kept[id] = now() to right
        return right
    }

    /** Without the videos whose length says that they are another film or episode. */
    private suspend fun rightOnes(a: Ask, f: Found): Found {
        if (a.clip || f.streams.isEmpty()) return f
        // An 18+ title: the answer has to say that it is this one. TMDB would give the length of another film with that name.
        if (a.adult && !f.named) return Found(emptyList(), emptyList(), named = false)
        val sorted = VideoLength.sort(a, f.streams, if (a.adult) emptyList() else VideoLength.real(a))
        val good = sorted[VideoLength.Verdict.GOOD].orEmpty(); val doubt = sorted[VideoLength.Verdict.DOUBT].orEmpty()
        return Found(good, if (good.isEmpty() && doubt.isEmpty()) emptyList() else f.captions, f.named, doubt = doubt)
    }

    /** Every API server that is on, together: for the full list of qualities. */
    suspend fun links(item: MediaItem, isMovie: Boolean, season: Int, episode: Int): Found = coroutineScope {
        val a = askFor(item, isMovie, season, episode)
        val got = all.filter { it.works }.map { s -> async { ask(s, a) } }.awaitAll().filterNotNull()
        Found(got.flatMap { it.streams }, got.flatMap { it.captions }, named = true, doubt = got.flatMap { it.doubt })
    }

    // ---------- The Admin app's Test button ----------

    enum class Verdict { GOOD, SLOW, NO_VIDEO, OTHER_TITLE, DEAD_VIDEO, WRONG_KEY, WRONG_LINK, BAD_ANSWER, NO_ANSWER }

    /** [ms] = how long the links took; [videoMs] = until the first link's video began to arrive. */
    class Report(val verdict: Verdict, val ms: Long, val videoMs: Long = -1, val links: Int = 0, val qualities: List<String> = emptyList(), val code: Int = 0)

    /** Replaced in tests. True when the video's first bytes come. */
    @Volatile var opens: (StreamOption) -> Boolean = { o ->
        val req = Request.Builder().url(o.url).header("User-Agent", StreamHttp.userAgent(o)).header("Range", "bytes=0-1023").build()
        StreamHttp.client.newCall(req).execute().use { r ->
            val head = ByteArray(64)
            val n = if (r.isSuccessful) r.body?.byteStream()?.read(head) ?: -1 else -1
            // An error page or a login page isn't a video.
            n > 0 && String(head, 0, n).trimStart().let { !it.startsWith("<") && !it.startsWith("{") }
        }
    }

    suspend fun test(s: Server, a: Ask): Report = runInterruptible(Dispatchers.IO) {
        if (!linkOk(s.link)) return@runInterruptible Report(Verdict.WRONG_LINK, 0)
        val start = now()
        val r = runCatching { send(urlFor(s, a), s.key) }.getOrNull()
        val ms = now() - start
        if (r == null) return@runInterruptible Report(Verdict.NO_ANSWER, ms)
        if (r.code == 401 || r.code == 403) return@runInterruptible Report(Verdict.WRONG_KEY, ms, code = r.code)
        val f = if (r.code == 404 || r.code in 200..299) read(s, a, r.body) else return@runInterruptible Report(Verdict.NO_ANSWER, ms, code = r.code)
        if (f == null) return@runInterruptible Report(if (r.code == 404) Verdict.WRONG_LINK else Verdict.BAD_ANSWER, ms, code = r.code)
        if (f.other) return@runInterruptible Report(Verdict.OTHER_TITLE, ms)
        val first = f.streams.firstOrNull() ?: return@runInterruptible Report(Verdict.NO_VIDEO, ms)
        val from = now()
        val ok = runCatching { opens(first) }.getOrDefault(false)
        val names = f.streams.map { it.quality }.distinct()
        if (!ok) Report(Verdict.DEAD_VIDEO, ms, links = f.streams.size, qualities = names)
        else Report(if (ms > 3_000) Verdict.SLOW else Verdict.GOOD, ms, now() - from, f.streams.size, names)
    }
}
