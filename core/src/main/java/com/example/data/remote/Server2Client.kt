package com.example.data.remote

import com.example.data.model.EpisodeInfo
import com.example.data.model.MediaCategoryType
import com.example.data.model.MediaDetail
import com.example.data.model.MediaItem
import com.example.data.model.SeasonInfo
import com.example.data.model.StreamOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.sync.withLock

/**
 * "Server 2": the user's own Cloudflare worker (worker/server2-worker.js in the Console repo)
 * that lists titles, searches and returns playable links. Its address comes from the Console's
 * config ("server2Url"), so it can be changed without a new app build. Items it returns use
 * source = "movielinkbd" so the rest of the app treats them as Server 2 titles.
 */
object Server2Client {
    const val SOURCE = "movielinkbd"
    private const val UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    private val http = OkHttpClient.Builder().dns(com.example.data.remote.SmartDns).addInterceptor(CinedorApi).addInterceptor(com.example.data.remote.MultiNet)
        .connectionPool(HttpPools.register(okhttp3.ConnectionPool()))
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    /** Built-in Server 2 address, used until (or unless) the Console config gives another one. */
    const val DEFAULT_URL = "https://cinedor-server2.khanbhai19u.workers.dev"

    /** From the Console config (RemoteConsole); falls back to [DEFAULT_URL] so Server 2 always works. */
    @Volatile var baseUrl: String = DEFAULT_URL
        set(v) {
            // Several addresses can be given (comma / space / new line): the first is used, the
            // others are backups tried automatically when it fails.
            val list = v.split(',', ' ', '\n', ';').map { it.trim().trimEnd('/') }.filter { it.startsWith("https://") }
            backups = (list.drop(1) + DEFAULT_URL).distinct()
            field = list.firstOrNull() ?: DEFAULT_URL
        }

    /** Backup worker addresses (from the Console link list, plus the built-in one). */
    @Volatile private var backups: List<String> = listOf(DEFAULT_URL)

    val enabled: Boolean get() = baseUrl.startsWith("https://")

    data class Detail(
        val title: String,
        val poster: String,
        val synopsis: String,
        val referer: String,
        val streams: List<StreamOption>,
        val episodes: List<EpisodeInfo>,
        val episodePaths: Map<Pair<Int, Int>, String>,
        val episodeStreams: Map<Pair<Int, Int>, List<StreamOption>> = emptyMap()
    )

    /** Last good answer per address, so a slow or failed request still shows titles. */
    private val lastGood = java.util.concurrent.ConcurrentHashMap<String, JSONObject>()

    /** Where the last good Home list is kept on the phone (set by CinedorApp). */
    @Volatile var cacheDir: java.io.File? = null

    private fun diskFile() = cacheDir?.let { java.io.File(it, "server2_home.json") }

    /** Titles from the last good Home answer, read instantly (memory, then the phone's copy). */
    fun cachedHome(): List<MediaItem> {
        lastGood["/home"]?.let { return items(it) }
        val j = runCatching { diskFile()?.takeIf { it.exists() }?.readText()?.let { JSONObject(it) } }.getOrNull() ?: return emptyList()
        lastGood["/home"] = j
        return items(j)
    }

    /** When this server last answered. */
    @Volatile var answeredAt = 0L
        private set

    private fun fetch(base: String, path: String): JSONObject? {
        val req = Request.Builder().url(base.trimEnd('/') + path).header("Accept", "application/json").build()
        return runCatching {
            http.newCall(req).execute().use { r ->
                val body = r.body?.string().orEmpty()
                if (!r.isSuccessful) null else JSONObject(body).also { answeredAt = System.currentTimeMillis() }
            }
        }.getOrNull()
    }

    /**
     * Asks Server 2; on failure tries once more, then the built-in address (in case the Console
     * has a wrong link), then the last good answer for the same request.
     */
    private fun get(path: String): JSONObject? {
        if (!enabled) return null
        // Main address twice (a quick second try), then every backup address in turn.
        // Through the Cinedor API there is no second try: if it is slow, go straight to the server.
        val bases = (if (CinedorApi.on) listOf(baseUrl) else listOf(baseUrl, baseUrl)) + backups.filter { it != baseUrl }
        for (b in bases) {
            val j = fetch(b, path)
            if (j != null && !j.has("error") && (j.optJSONArray("items")?.length() ?: 1) > 0) {
                lastGood[path] = j
                if (path == "/home") runCatching { diskFile()?.writeText(j.toString()) }
                return j
            }
        }
        return lastGood[path] ?: fetch(DEFAULT_URL, path)
    }

    private fun items(j: JSONObject?): List<MediaItem> {
        val arr = j?.optJSONArray("items") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val path = o.optString("path")
            val title = o.optString("title")
            if (path.isBlank() || title.isBlank()) return@mapNotNull null
            // "/drama/" holds Korean films too ("Mantis (2025) [ORG Hindi]"): there only a season or
            // episode mark in the title makes it a series; the detail page settles the rest.
            val series = !path.startsWith("/movie/") &&
                (path.startsWith("/series/") || path.startsWith("/anime/") ||
                    Regex("(?i)season|episode|\\bS\\d+|\\bep\\s?\\d|web.?series").containsMatchIn(title))
            TitleEdits.apply(MediaItem(
                id = path,
                title = title,
                posterUrl = o.optString("poster"),
                backdropUrl = o.optString("poster"),
                mediaType = if (series) MediaCategoryType.SERIES else MediaCategoryType.MOVIE,
                source = SOURCE,
                detailPath = path,
                year = Regex("(19|20)\\d{2}").find(title)?.value.orEmpty(),
                addedAt = o.optLong("added", 0L) * 1000L,
                addedNote = o.optString("note")
            ))
        }.distinctBy { it.id }.distinctBy { it.title.lowercase().trim() }
    }

    suspend fun home(): List<MediaItem> = withContext(Dispatchers.IO) { items(get("/home")) }

    /** One page of the full catalog (page 1 = newest). */
    suspend fun list(page: Int): List<MediaItem> = withContext(Dispatchers.IO) { items(get("/list?page=${page.coerceAtLeast(1)}")) }

    /** Which kind a title is, from its address on the site (/movie/, /series/, /anime/, /drama/). */
    fun kindOf(item: MediaItem): String = when {
        item.id.startsWith("/series/") -> "tv"
        item.id.startsWith("/anime/") -> "anime"
        item.id.startsWith("/drama/") -> "drama"
        item.mediaType == MediaCategoryType.SERIES -> "tv"
        else -> "movies"
    }

    /**
     * A page of titles of one kind for the endless category tabs. Several site pages are read
     * together because each site page mixes movies, series, anime and dramas.
     */
    suspend fun catalog(kind: String, page: Int): List<MediaItem> = kotlinx.coroutines.coroutineScope {
        val per = 3
        val first = (page.coerceAtLeast(1) - 1) * per + 1
        (first until first + per)
            .map { p -> async { runCatching { list(p) }.getOrDefault(emptyList()) } }
            .flatMap { it.await() }
            .filter { kind.isBlank() || kindOf(it) == kind || (kind == "tv" && kindOf(it) == "drama") }
            .distinctBy { it.id }
    }

    suspend fun search(query: String): List<MediaItem> = withContext(Dispatchers.IO) {
        val q = query.trim()
        searchCache[q]?.let { (t, l) -> if (System.currentTimeMillis() - t < 600_000) return@withContext l }
        if (q.isEmpty()) emptyList() else items(get("/search?q=" + URLEncoder.encode(q, "UTF-8"))).also {
            if (searchCache.size > 200) searchCache.clear()
            if (it.isNotEmpty()) searchCache[q] = System.currentTimeMillis() to it
        }
    }

    /** Kept for 10 minutes: every episode of a series asks for the same name. */
    private val searchCache = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, List<MediaItem>>>()

    private val detailCache = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, Detail>>()

    /** Title page, kept for 25 minutes so switching episodes doesn't download it again. */
    suspend fun detail(path: String): Detail? {
        fun kept() = detailCache[path]?.let { (t, d) -> d.takeIf { System.currentTimeMillis() - t < 1_500_000 } }
        kept()?.let { return it }
        // The title page and the video ask for the same page at the same time: it is read once.
        val turn = asking.getOrPut(path) { kotlinx.coroutines.sync.Mutex() }
        return try { turn.withLock { kept() ?: detailFresh(path) } } finally { asking.remove(path, turn) }
    }
    private val asking = java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.sync.Mutex>()

    private suspend fun detailFresh(path: String): Detail? = withContext(Dispatchers.IO) {
        if (path.isBlank()) return@withContext null
        val j = get("/detail?path=" + URLEncoder.encode(path, "UTF-8")) ?: return@withContext null
        if (j.has("error")) return@withContext null
        val referer = j.optString("referer").trimEnd('/')
        val headers = buildMap {
            put("User-Agent", UA)
            if (referer.isNotBlank()) put("Referer", "$referer/")
        }
        fun parseStreams(arr: JSONArray?, prefix: String): List<StreamOption> {
            if (arr == null) return emptyList()
            return (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val url = o.optString("url")
                if (!url.startsWith("http")) return@mapNotNull null
                val hls = o.optString("type").equals("hls", true) || url.contains(".m3u8") || url.contains("/m/")
                val quality = o.optString("quality").ifBlank { if (hls) "Auto" else "HD" }
                StreamOption(
                    id = "${prefix}_$i",
                    label = "$quality • Server 2",
                    quality = quality,
                    url = url,
                    format = if (hls) "HLS" else "MP4",
                    // The site names the language in the title ("… Hindi + English"): show it as an audio choice.
                    audioLanguage = languageOf(o.optString("title") + " " + j.optString("title") + " " + j.optString("synopsis").take(160)),
                    headers = headers
                )
            }
        }
        val streams = parseStreams(j.optJSONArray("streams"), "s2")
        val eArr = j.optJSONArray("episodes") ?: JSONArray()
        val paths = LinkedHashMap<Pair<Int, Int>, String>()
        val epStreams = LinkedHashMap<Pair<Int, Int>, List<StreamOption>>()
        val episodes = (0 until eArr.length()).mapNotNull { i ->
            val o = eArr.optJSONObject(i) ?: return@mapNotNull null
            val se = o.optInt("season", 1).coerceAtLeast(1)
            val ep = o.optInt("episode", 0)
            if (ep <= 0) return@mapNotNull null
            o.optString("path").takeIf { it.isNotBlank() }?.let { paths[se to ep] = it }
            // The worker gives each episode's own video addresses, so no extra lookup is needed.
            parseStreams(o.optJSONArray("streams"), "s2e${se}_$ep").takeIf { it.isNotEmpty() }?.let { epStreams[se to ep] = it }
            EpisodeInfo(season = se, episode = ep, title = o.optString("title").ifBlank { "Episode $ep" })
        }.distinctBy { it.season to it.episode }
        Detail(j.optString("title"), j.optString("poster"), j.optString("synopsis"), referer, streams, episodes, paths, epStreams)
            // Kept here, so a long series' page that came just too late is there for the next try.
            .also { detailCache[path] = System.currentTimeMillis() to it }
    }

    /**
     * The site gives every title a fresh address now and then (/movie/mKs_…), so an address saved
     * earlier (My List, history, a notification) can stop working. Then the title is looked up
     * again by its name and the new address is used.
     */
    private suspend fun detailFor(item: MediaItem): Detail? {
        detail(item.detailPath.ifBlank { item.id })?.let { if (it.title.isNotBlank() || it.streams.isNotEmpty()) return it }
        val name = item.title.substringBefore(" (").substringBefore(" [").trim()
        if (name.length < 2) return null
        val hits = runCatching { search(name) }.getOrDefault(emptyList())
        val norm = { t: String -> t.lowercase().replace(Regex("[^a-z0-9]+"), " ").trim() }
        val best = hits.firstOrNull { norm(it.title) == norm(item.title) }
            ?: hits.firstOrNull {
                // Same name AND same season and year: never another season or a different film.
                matchName(it.title) == matchName(item.title) && kindOf(it) == kindOf(item) &&
                    seasonOf(it.title) == seasonOf(item.title) &&
                    (yearOf(it.title) == null || yearOf(item.title) == null || yearOf(it.title) == yearOf(item.title))
            }
            ?: return null
        return detail(best.id)
    }

    /** Detail page for the app's title screen. */
    suspend fun mediaDetail(item: MediaItem): MediaDetail? {
        val d = detailFor(item) ?: return null
        // A movie whose player lists a single "episode" is still a movie (no "1 Season" / "01").
        val looksLikeMovie = d.episodes.size <= 1 &&
            !Regex("(?i)\\bseason\\b|\\bS\\d{1,2}\\b|\\bep(isode)?\\s?\\d|web.?series").containsMatchIn(item.title + " " + d.title) &&
            !item.id.startsWith("/series/")
        val seasons = if (looksLikeMovie) emptyList() else d.episodes.groupBy { it.season }.toSortedMap().map { (se, eps) ->
            SeasonInfo(seasonNumber = se, title = "Season $se", episodes = eps.sortedBy { it.episode })
        }
        val fixed = item.copy(
            title = item.title.ifBlank { d.title },
            posterUrl = item.posterUrl.ifBlank { d.poster },
            backdropUrl = item.backdropUrl.ifBlank { d.poster },
            description = item.description.ifBlank { d.synopsis },
            mediaType = when {
                seasons.isNotEmpty() -> MediaCategoryType.SERIES
                looksLikeMovie -> MediaCategoryType.MOVIE
                else -> item.mediaType
            }
        )
        return MediaDetail(
            item = fixed,
            synopsis = d.synopsis,
            seasonCount = seasons.size,
            seasons = seasons,
            streams = d.streams.ifEmpty { if (looksLikeMovie) d.episodeStreams.values.firstOrNull().orEmpty() else emptyList() }
        )
    }

    fun seasonOf(t: String): Int? =
        Regex("(?i)\\bS(\\d{1,2})(?:E\\d+)?\\b|season\\s*(\\d+)").find(t)?.let { m -> m.groupValues[1].ifBlank { m.groupValues[2] }.toIntOrNull() }

    private fun yearOf(t: String): String? = Regex("\\b(19|20)\\d{2}\\b").find(t)?.value

    /** Audio language from a title: "Hindi + English", "Bangla", "Dubbed"… ("" = original audio). */
    fun languageOf(text: String): String {
        val t = text.lowercase()
        val names = listOf(
            "hindi" to "Hindi", "bangla" to "Bangla", "bengali" to "Bangla", "tamil" to "Tamil",
            "telugu" to "Telugu", "malayalam" to "Malayalam", "kannada" to "Kannada", "urdu" to "Urdu",
            "english" to "English"
        )
        val found = names.filter { (k, _) -> Regex("\\b$k\\b").containsMatchIn(t) }.map { it.second }.distinct()
        return when {
            found.size >= 2 -> found.take(3).joinToString(" + ")
            found.size == 1 && found[0] != "English" -> found[0]
            "dual audio" in t || "multi audio" in t -> "Dual Audio"
            Regex("\\bdub(bed)?\\b").containsMatchIn(t) -> "Dubbed"
            else -> ""
        }
    }

    /** A title's name without year, season or bracket parts, for matching across servers. */
    fun matchName(title: String): String = title.lowercase()
        .replace(Regex("\\[[^\\]]*\\]|\\([^)]*\\)"), " ")
        .replace(Regex("\\b(seasons? ?|s)\\d{1,2} ?[-–] ?(s|season ?)?\\d{1,2}\\b"), " ")
        .replace(Regex("\\b(s\\d{1,2}(e\\d{1,3})?|season \\d+|ep(isode)? ?\\d+.*|complete|completed|hindi|bangla|dubbed|dual audio|web.?series|19\\d{2}|20\\d{2})\\b"), " ")
        .replace(Regex("[^a-z0-9\\u0980-\\u09ff]+"), " ")
        .trim()

    /**
     * The same title on this server (found by name), for showing every quality of both servers
     * together. Only an exact name match of the same kind (movie / series) counts.
     */
    suspend fun streamsByTitle(title: String, year: String, isSeries: Boolean, season: Int, episode: Int): List<StreamOption> =
        copyByTitle(title, year, isSeries, season, episode).streams

    /**
     * [sure] = this is certainly the same film, or the same season and episode, so it may start playing
     * in place of another server's file. Without it the links are only offered in the list.
     */
    data class Copy(val streams: List<StreamOption>, val sure: Boolean)

    /** The post that is this title: a film for a film, and for an episode a series that holds its season. */
    fun samePost(hits: List<MediaItem>, title: String, year: String, isSeries: Boolean, season: Int): MediaItem? =
        samePosts(hits, title, year, isSeries, season).firstOrNull()

    /** The best first; a season cut in two ("Season 5 Vol Part 1", "Part 2") gives both. */
    private fun samePosts(hits: List<MediaItem>, title: String, year: String, isSeries: Boolean, season: Int): List<MediaItem> {
        val half = Regex("\\b(vol(ume)?|part)\\b( \\d+)?")
        fun lastSeason(t: String) = TitleVersions.parse(t).season.substringAfterLast('-').toIntOrNull() ?: 0
        fun nameOf(t: String) = matchName(t).let { if (isSeries && lastSeason(t) > 0) it.replace(half, " ").replace(Regex(" +"), " ").trim() else it }
        val name = nameOf(title)
        val compact = name.replace(" ", "")
        fun seriesPost(h: MediaItem) = kindOf(h) != "movies" || h.mediaType == MediaCategoryType.SERIES || TitleVersions.parse(h.title).season.isNotEmpty()
        fun kindOk(h: MediaItem) = if (isSeries) seriesPost(h) && holdsSeason(h.title, season) else !seriesPost(h) || (year.isNotBlank() && h.year == year)
        // A series is dated by its first season in one place and by its newest in another.
        fun yearOk(h: MediaItem) = year.isBlank() || h.year.isBlank() || h.year == year ||
            (isSeries && ((lastSeason(title) > 1 && h.year < year) || (lastSeason(h.title) > 1 && h.year > year)))
        val fits = hits.filter { yearOk(it) && kindOk(it) }
            // A post that names the season goes before one that doesn't.
            .sortedByDescending { isSeries && lastSeason(it.title) > 0 }
        // 1) exact name, 2) same letters ignoring spaces ("spider man" / "spiderman"), 3) films only: same year and
        // one name starts with the other. (A series' longer name is another title: "S.W.A.T.: Under Siege".)
        return fits.filter { nameOf(it.title) == name }
            .ifEmpty { fits.filter { nameOf(it.title).replace(" ", "") == compact } }
            .ifEmpty { fits.filter { h ->
                val hn = matchName(h.title).replace(" ", "")
                !isSeries && year.isNotBlank() && h.year == year && compact.length >= 4 && hn.length >= 4 && (hn.startsWith(compact) || compact.startsWith(hn))
            } }
    }

    /** False only when the name says other seasons ("S05", "S01-S03"). */
    fun holdsSeason(title: String, season: Int): Boolean {
        val s = TitleVersions.parse(title).season
        val a = s.substringBefore('-').toIntOrNull() ?: return true
        return season <= 0 || season in a..(s.substringAfter('-').toIntOrNull() ?: a)
    }

    /** True / false = this title has a post here or not; null when the server didn't answer. */
    suspend fun has(item: MediaItem, isSeries: Boolean): Boolean? {
        val asked = System.currentTimeMillis()
        val hits = search(item.title.substringBefore(" (").substringBefore(" [").trim())
        val same = samePosts(hits, item.title, item.year, isSeries, if (isSeries) 1 else 0)
        // Films on the lists: their page is known before they are opened.
        if (!isSeries) same.firstOrNull()?.let { remember(memoOf(item.title, item.year, false, 0), it) }
        if (same.isNotEmpty()) return true
        return if (hits.isNotEmpty() || answeredAt >= asked) false else null
    }

    // ---- Which post a title turned out to be, kept on the phone for three days ----

    private fun memoOf(title: String, year: String, isSeries: Boolean, season: Int) = "${matchName(title)}|$year|${if (isSeries) "s$season" else "m"}"
    private const val FOUND_MS = 3 * 24 * 60 * 60_000L
    private val foundPosts = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, MediaItem>>()
    @Volatile private var foundRead: java.io.File? = null
    private fun foundFile() = cacheDir?.let { java.io.File(it, "server2_found.json") }

    @Synchronized private fun readFound() {
        val f = foundFile() ?: return
        if (foundRead == f) return
        foundRead = f
        runCatching {
            if (!f.exists()) return
            val j = JSONObject(f.readText())
            j.keys().forEach { k ->
                val o = j.optJSONObject(k) ?: return@forEach
                val path = o.optString("path")
                if (path.isNotBlank()) foundPosts.putIfAbsent(k, o.optLong("at") to MediaItem(
                    id = path, title = o.optString("title"), source = SOURCE, detailPath = path, year = o.optString("year"),
                    mediaType = if (o.optBoolean("series")) MediaCategoryType.SERIES else MediaCategoryType.MOVIE
                ))
            }
        }
    }

    private fun remembered(key: String): MediaItem? {
        readFound()
        return foundPosts[key]?.takeIf { System.currentTimeMillis() - it.first in 0 until FOUND_MS }?.second
    }

    @Synchronized private fun remember(key: String, post: MediaItem) {
        readFound()
        foundPosts[key] = System.currentTimeMillis() to post
        if (foundPosts.size > 600) foundPosts.entries.sortedBy { it.value.first }.take(200).forEach { foundPosts.remove(it.key) }
        val f = foundFile() ?: return
        runCatching {
            val j = JSONObject()
            foundPosts.forEach { (k, v) ->
                j.put(k, JSONObject().put("at", v.first).put("path", v.second.detailPath.ifBlank { v.second.id }).put("title", v.second.title)
                    .put("year", v.second.year).put("series", v.second.mediaType == MediaCategoryType.SERIES))
            }
            f.writeText(j.toString())
        }
    }

    /** [quick] = the player's links are enough to start with; the download files (2 seconds more) come later. */
    suspend fun copyByTitle(title: String, year: String, isSeries: Boolean, season: Int, episode: Int, quick: Boolean = false): Copy {
        val none = Copy(emptyList(), false)
        if (!enabled) return none
        val name = matchName(title)
        if (name.length < 2) return none
        val q1 = title.substringBefore(" (").substringBefore(" [").trim()
        // Found before: straight to its page, without the search (1 to 3 seconds less).
        val memo = memoOf(title, year, isSeries, season)
        val known = remembered(memo)?.takeIf { k -> detail(k.detailPath)?.let { it.streams.isNotEmpty() || it.episodes.isNotEmpty() } == true && (!isSeries || holdsEpisode(k, season, episode)) }
        var hits = if (known != null) emptyList() else runCatching { search(q1) }.getOrDefault(emptyList())
        // Nothing found with the raw title: try the cleaned name (no year / language words).
        if (known == null && hits.isEmpty() && name != q1.lowercase()) hits = runCatching { search(name) }.getOrDefault(emptyList())
        val best = known ?: samePosts(hits, title, year, isSeries, season).take(4).firstOrNull { !isSeries || holdsEpisode(it, season, episode) } ?: return none
        if (known == null) remember(memo, best)
        // The movie's own 480p / 720p / 1080p / 4K files come together with the player's links.
        return kotlinx.coroutines.coroutineScope {
            val own = async { runCatching { streams(best, season, episode) }.getOrDefault(emptyList()) }
            if (quick && own.await().isNotEmpty()) return@coroutineScope Copy(own.await(), isSameVideo(best, title, year, isSeries, season, episode))
            val files = async { runCatching { qualities(best, season, episode) }.getOrDefault(emptyList()) }
            val links = (own.await() + files.await()).distinctBy { it.url }
            Copy(links, links.isNotEmpty() && isSameVideo(best, title, year, isSeries, season, episode))
        }
    }

    /** The episode must be in the post's own list. A post that starts counting at another season only counts when it can't be mistaken. */
    private suspend fun holdsEpisode(post: MediaItem, season: Int, episode: Int): Boolean {
        val d = detail(post.detailPath.ifBlank { post.id }) ?: return false
        val listed = d.episodes.map { it.season to it.episode }
        if (listed.isEmpty() || (season to episode) in listed) return listed.isNotEmpty()
        val named = TitleVersions.parse(post.title).season == season.toString()
        return (named || season == 1) && listed.map { it.first }.distinct().size == 1 && listed.any { it.second == episode }
    }

    private suspend fun isSameVideo(found: MediaItem, title: String, year: String, isSeries: Boolean, season: Int, episode: Int): Boolean {
        // "Borbaad (2025) Full HD": the picture words aren't part of the name.
        val picture = Regex("(?i)\\b(full ?hd|uhd|hd|4k)\\b")
        if (matchName(found.title.replace(picture, " ")) != matchName(title.replace(picture, " "))) return false
        if (!isSeries) return kindOf(found) == "movies" && year.isNotBlank() && found.year == year
        // A season is a post of its own here: the post's season and its list of episodes must both agree.
        val named = seasonOf(found.title)
        if (named != null && named != season) return false
        val d = detail(found.detailPath.ifBlank { found.id }) ?: return false
        return (season to episode).let { it in d.episodeStreams || it in d.episodePaths }
    }

    /**
     * The language a title is heard in when that is certain: the one its copy is named after, or Bangla
     * for a film made in Bangladesh. "" = not known (an Indian film may be Hindi, Tamil, Telugu…).
     */
    fun knownLanguage(item: MediaItem): String {
        val named = TitleVersions.languageOf(item)
        return when {
            named != "Original" -> named
            item.country.equals("Bangladesh", ignoreCase = true) -> "Bangla"
            else -> ""
        }
    }

    /**
     * Links good enough to start with when a title's own server only has a small picture: 720p or
     * more, named as [language]. A copy with any link in another language doesn't count. They come
     * back without the name: it is this title's own sound, not a dub to be passed over.
     */
    fun startable(copy: Copy, language: String): List<StreamOption> {
        if (!copy.sure || language.isBlank()) return emptyList()
        if (copy.streams.any { it.audioLanguage.isNotBlank() && !it.audioLanguage.trim().equals(language, ignoreCase = true) }) return emptyList()
        return copy.streams.filter { o ->
            o.audioLanguage.isNotBlank() && QualityPlan.watch(o) == QualityPlan.Watch.PLAYER && !o.quality.contains("best", ignoreCase = true) &&
                (QualityPlan.valueOf(o.quality) >= 700 || o.quality.equals("Auto", ignoreCase = true))
        }.map { it.copy(audioLanguage = "") }
    }

    /**
     * The site's own download files (480p, 720p, 1080p, 4K, Best Quality), each as a direct MP4
     * address: a movie's buttons, or the buttons of ONE episode. The worker opens every quality
     * button for us (/qualities).
     */
    suspend fun qualities(item: MediaItem, season: Int = 0, episode: Int = 0): List<StreamOption> = withContext(Dispatchers.IO) {
        if (!enabled) return@withContext emptyList()
        val isMovie = kindOf(item) == "movies"
        // A series / anime / drama: the site lists 480p / 720p / 1080p buttons for EACH episode.
        if (!isMovie && episode <= 0) return@withContext emptyList()
        val path = item.detailPath.ifBlank { item.id }
        if (!path.startsWith("/")) return@withContext emptyList()
        val query = "/qualities?path=" + URLEncoder.encode(path, "UTF-8") +
            if (isMovie) "" else "&ep=$episode&season=${season.coerceAtLeast(0)}"
        val j = get(query) ?: return@withContext emptyList()
        val arr = j.optJSONArray("streams") ?: return@withContext emptyList()
        val language = languageOf(item.title)
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val url = o.optString("url")
            if (!url.startsWith("http")) return@mapNotNull null
            val quality = o.optString("quality").ifBlank { "HD" }
            StreamOption(
                id = "s2q_$i",
                label = "$quality • Server 2",
                quality = quality,
                url = url,
                format = "MP4",
                audioLanguage = language,
                sizeText = o.optString("size")
            )
        }
    }

    /** Playable links for a movie, or for one episode of a series. */
    suspend fun streams(item: MediaItem, season: Int, episode: Int): List<StreamOption> {
        val main = detailFor(item) ?: return emptyList()
        if (episode > 0) {
            main.episodeStreams[season.coerceAtLeast(1) to episode]?.let { return it }
            // Seasons on this server can start at any number (e.g. season 13, episode 1221).
            main.episodeStreams.entries.firstOrNull { it.key.second == episode }?.let { return it.value }
            main.episodes.getOrNull(episode - 1)?.let { e -> main.episodeStreams[e.season to e.episode]?.let { return it } }
        }
        if (episode <= 0 || main.episodePaths.isEmpty()) return main.streams
        val epPath = main.episodePaths[season.coerceAtLeast(1) to episode] ?: return main.streams
        return detail(epPath)?.streams?.ifEmpty { main.streams } ?: main.streams
    }
}
