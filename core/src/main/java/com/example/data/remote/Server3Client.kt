package com.example.data.remote

import com.example.data.model.EpisodeInfo
import com.example.data.model.MediaCategoryType
import com.example.data.model.MediaDetail
import com.example.data.model.MediaItem
import com.example.data.model.SeasonInfo
import com.example.data.model.StreamOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * "Server 3": the user's own Cloudflare worker that reads MovieNestBD (movies, series, anime).
 * It gives each quality as the site's own player page (played in a web view, see [FORMAT_WEB])
 * and the site's own download page. Items it returns use source = [SOURCE], id = "s3:<slug>".
 */
object Server3Client {
    const val SOURCE = "movienest"
    /** Links that are the site's player page (not a video file): they play in a web view. */
    const val FORMAT_WEB = "WEB"
    const val DEFAULT_URL = "https://serverofficial3.cinedor.workers.dev"
    private const val ID_PREFIX = "s3:"

    private val http = OkHttpClient.Builder().dns(SmartDns).addInterceptor(CinedorApi).addInterceptor(MultiNet)
        .connectionPool(HttpPools.register(okhttp3.ConnectionPool()))
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    /** Several addresses can be given (comma / space / new line): the first is used, the others are backups. */
    @Volatile var baseUrl: String = DEFAULT_URL
        set(v) {
            val list = v.split(',', ' ', '\n', ';').map { it.trim().trimEnd('/') }.filter { it.startsWith("https://") }
            backups = (list.drop(1) + DEFAULT_URL).distinct()
            field = list.firstOrNull() ?: DEFAULT_URL
        }
    @Volatile private var backups: List<String> = listOf(DEFAULT_URL)

    /** False where web-page links can't be played (the TV app): Server 3 then stays out of everything. */
    @Volatile var allowed: Boolean = true

    val enabled: Boolean get() = allowed && baseUrl.startsWith("http")

    fun isServer3(item: MediaItem): Boolean = item.source.equals(SOURCE, ignoreCase = true)

    /** The site's address of a title ("loki-s1"). */
    fun slugOf(item: MediaItem): String = item.detailPath.ifBlank { item.id }.removePrefix(ID_PREFIX).trim('/')

    private val lastGood = java.util.concurrent.ConcurrentHashMap<String, JSONObject>()

    private fun fetch(base: String, path: String): JSONObject? {
        val req = Request.Builder().url(base.trimEnd('/') + path).header("Accept", "application/json").build()
        return runCatching {
            http.newCall(req).execute().use { r ->
                val body = r.body?.string().orEmpty()
                if (body.isBlank()) null else JSONObject(body).takeIf { r.isSuccessful || it.optBoolean("ok") }
            }
        }.getOrNull()
    }

    /** Main address twice (the site is sometimes busy for a moment), then the backups, then the last good answer. */
    private fun get(path: String): JSONObject? {
        if (!enabled) return null
        // Through the Cinedor API there is no second try: if it is slow, go straight to the server.
        for (b in (if (CinedorApi.on) listOf(baseUrl) else listOf(baseUrl, baseUrl)) + backups.filter { it != baseUrl }) {
            val j = fetch(b, path)
            if (j != null && j.optBoolean("ok", true) && !j.has("error")) {
                lastGood[path] = j
                return j
            }
        }
        return lastGood[path]
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    /** One poster per show: its seasons come along (the worker groups them). */
    private fun items(j: JSONObject?): List<MediaItem> {
        val arr = j?.optJSONArray("items") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val path = o.optString("path").trim('/')
            val title = o.optString("title")
            if (path.isBlank() || title.isBlank()) return@mapNotNull null
            val series = o.optString("type") == "series" || (o.optJSONArray("seasons")?.length() ?: 0) > 0
            MediaItem(
                id = ID_PREFIX + path,
                title = title,
                posterUrl = o.optString("poster"),
                backdropUrl = o.optString("poster"),
                mediaType = if (series) MediaCategoryType.SERIES else MediaCategoryType.MOVIE,
                source = SOURCE,
                detailPath = path,
                year = o.optString("year")
            )
        }.distinctBy { it.id }
    }

    suspend fun home(page: Int = 1): List<MediaItem> = noAdult(withContext(Dispatchers.IO) { items(get("/home?page=${page.coerceAtLeast(1)}")) })

    /** One page of a list of the site: "/movies", "/series", "/anime", "/category/bollywood"… */
    suspend fun list(path: String, page: Int = 1): List<MediaItem> = noAdult(rawList(path, page))

    private suspend fun rawList(path: String, page: Int): List<MediaItem> = withContext(Dispatchers.IO) {
        items(get("/list?path=" + enc(path) + "&page=" + page.coerceAtLeast(1)))
    }

    // ---------- 18+ ----------
    // The site lists its 18+ titles among the normal ones (Home, Movies, search), and their names
    // rarely say so. Its 18+ list is read (every page, kept 6 hours): those titles appear only in
    // the PIN-locked 18+ Zone, never anywhere else.
    private const val ADULT_PATH = "/adult"
    @Volatile private var adultSet: Pair<Long, Set<String>>? = null
    private val adultLock = kotlinx.coroutines.sync.Mutex()

    private suspend fun adultSlugs(): Set<String> {
        val fresh = { adultSet?.takeIf { System.currentTimeMillis() - it.first < 6 * 3600_000L }?.second }
        fresh()?.let { return it }
        return adultLock.withLock {
            fresh()?.let { return@withLock it }
            val found = withContext(Dispatchers.IO) {
                items(get("/all?path=" + enc(ADULT_PATH) + "&pages=20")).ifEmpty {
                    kotlinx.coroutines.coroutineScope {
                        (1..15).map { n -> async { items(get("/list?path=" + enc(ADULT_PATH) + "&page=$n")) } }.flatMap { it.await() }
                    }
                }
            }.map { slugOf(it) }.toSet()
            if (found.isNotEmpty()) adultSet = System.currentTimeMillis() to found
            found.ifEmpty { adultSet?.second.orEmpty() }
        }
    }

    @Volatile private var warming = false
    private fun warmAdult() {
        if (warming) return
        warming = true
        kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
            try { adultSlugs() } catch (_: Throwable) {} finally { warming = false }
        }
    }

    // Some of the site's posters are Google image-search thumbnails that often show another film.
    // For those, the same title's own poster on Server 2 (or MovieBox) is used instead.
    private val betterPoster = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val posterSearch by lazy { MovieBoxDirectClient() }
    private fun isGuessPoster(url: String) = url.contains("encrypted-tbn", true) || url.contains("gstatic.com/images", true)

    private suspend fun findPoster(m: MediaItem): String {
        val name = Server2Client.matchName(m.title)
        if (name.length < 2) return ""
        fun fits(h: MediaItem) = Server2Client.matchName(h.title) == name && h.posterUrl.isNotBlank() && !isGuessPoster(h.posterUrl) &&
            (m.year.isBlank() || h.year.isBlank() || h.year == m.year)
        if (Server2Client.enabled) runCatching { Server2Client.search(m.title) }.getOrNull()?.firstOrNull(::fits)?.let { return it.posterUrl }
        return runCatching { posterSearch.search(m.title, 1, "en", safeMode = true) }.getOrNull()?.firstOrNull(::fits)?.posterUrl.orEmpty()
    }

    private suspend fun fixPosters(list: List<MediaItem>): List<MediaItem> {
        val need = list.filter { isGuessPoster(it.posterUrl) && !betterPoster.containsKey(slugOf(it)) }.distinctBy { slugOf(it) }
        if (need.isNotEmpty()) kotlinx.coroutines.withTimeoutOrNull(3_000L) {
            kotlinx.coroutines.coroutineScope {
                need.map { m -> async(Dispatchers.IO) { betterPoster[slugOf(m)] = findPoster(m) } }.forEach { it.await() }
            }
        }
        return list.map { m -> betterPoster[slugOf(m)]?.takeIf { it.isNotBlank() }?.let { m.copy(posterUrl = it) } ?: m }
    }

    /** Leaves out the site's 18+ titles (and any whose name says 18+). */
    private suspend fun noAdult(list: List<MediaItem>): List<MediaItem> {
        if (list.isEmpty()) return list
        // Never wait for the 18+ list here: use what is cached and fill it in the background.
        val adult = adultSet?.second ?: run { warmAdult(); emptySet() }
        if (adultSet != null && System.currentTimeMillis() - adultSet!!.first > 6 * 3600_000L) warmAdult()
        return fixPosters(list.filter { slugOf(it) !in adult && !CinePulseJsonParser.isAdult(it) })
    }

    private fun asAdult(list: List<MediaItem>) = list.map { it.copy(genres = (it.genres + "Adult").distinct()) }

    /** One page of the site's 18+ list (only for the 18+ Zone). */
    suspend fun adult(page: Int): List<MediaItem> = asAdult(rawList(ADULT_PATH, page))

    /** Search inside the site's 18+ titles (only for the 18+ Zone). */
    suspend fun searchAdult(query: String): List<MediaItem> {
        val hits = rawSearch(query)
        if (hits.isEmpty()) return hits
        val adult = adultSlugs()
        return asAdult(hits.filter { slugOf(it) in adult || CinePulseJsonParser.isAdult(it) })
    }

    /** The app's category tabs, as lists of the site. */
    fun pathFor(category: String): String = when (category.lowercase()) {
        "movies", "movie" -> "/movies"
        "tv", "series" -> "/series"
        "anime" -> "/anime"
        "drama", "kdrama", "korean" -> "/category/korean"
        "bollywood", "hindi" -> "/category/bollywood"
        "hollywood" -> "/category/hollywood"
        "south", "south-indian" -> "/category/south-indian"
        "bangla", "bengali" -> "/language/bengali"
        else -> "/"
    }

    suspend fun catalog(category: String, page: Int): List<MediaItem> {
        val path = pathFor(category)
        val list = if (path == "/") home(page) else list(path, page)
        // The site's list says what the titles are; the app's shelves (Anime, K-Drama…) read it from these.
        return when (path) {
            "/anime" -> list.map { it.copy(genres = (it.genres + "Anime").distinct()) }
            "/category/korean" -> list.map { it.copy(country = it.country.ifBlank { "Korea" }) }
            else -> list
        }
    }

    suspend fun search(query: String): List<MediaItem> = noAdult(rawSearch(query))

    private suspend fun rawSearch(query: String): List<MediaItem> = withContext(Dispatchers.IO) {
        if (query.isBlank()) emptyList() else items(get("/search?q=" + enc(query.trim()) + "&pages=3"))
    }

    // ---------- Title page ----------

    /** Every season of a show (or the movie) with every episode's links, kept 10 minutes. */
    private data class Show(
        val title: String,
        val poster: String,
        val synopsis: String,
        val year: String,
        val isSeries: Boolean,
        val audio: String,
        /** Movie (or a whole season's files, when a show has no single episodes) per season (0 = movie). */
        val streams: Map<Int, List<StreamOption>>,
        val episodes: Map<Pair<Int, Int>, List<StreamOption>>,
        val episodeTitles: Map<Pair<Int, Int>, String>
    )

    private val showCache = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, Show>>()

    private fun parseStreams(arr: JSONArray?, prefix: String, audioFallback: String): List<StreamOption> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val url = o.optString("url").takeIf { it.startsWith("http") && it != "null" }.orEmpty()
            // Watching only: the site's file pages are not offered (downloads come from Servers 1, 2 and 4).
            if (url.isBlank()) return@mapNotNull null
            val quality = o.optString("quality").ifBlank { "Auto" }
            val pack = o.optBoolean("pack")
            StreamOption(
                id = "${prefix}_$i",
                // A file of many episodes says which ("Episode 01 To 21"); a whole-season file says so.
                label = (if (pack) "$quality " + o.optString("name").takeIf { it.isNotBlank() && it != "null" && it != "Zip" }.orElse("Full season") else quality) + " • Server 3",
                quality = quality,
                url = url,
                format = FORMAT_WEB,
                audioLanguage = Server2Client.languageOf(o.optString("language")).ifBlank { audioFallback },
                sizeText = o.optString("size").takeIf { it != "null" }.orEmpty()
            )
        }
    }

    private suspend fun show(slug: String): Show? = withContext(Dispatchers.IO) {
        showCache[slug]?.let { (t, s) -> if (System.currentTimeMillis() - t < 600_000) return@withContext s }
        // A series: every season at once (/show). A movie: /detail.
        val d = get("/detail?path=" + enc(slug)) ?: return@withContext null
        val item = d.optJSONObject("item") ?: JSONObject()
        val title = d.optString("show").ifBlank { d.optString("title") }.ifBlank { item.optString("title") }
        val audio = d.optString("audio_label").let { label ->
            val names = d.optJSONArray("audio")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty()
            Server2Client.languageOf(label + " " + names.joinToString(" ")).ifBlank { label }
        }
        val seasonsArr = d.optJSONArray("all_seasons")
        val isSeries = item.optString("type") == "series" || (d.optJSONArray("episodes")?.length() ?: 0) > 0 ||
            (seasonsArr?.length() ?: 0) > 0
        val streams = LinkedHashMap<Int, List<StreamOption>>()
        val eps = LinkedHashMap<Pair<Int, Int>, List<StreamOption>>()
        val names = LinkedHashMap<Pair<Int, Int>, String>()
        fun addSeason(se: Int, j: JSONObject) {
            parseStreams(j.optJSONArray("streams"), "s3_${se}", audio).takeIf { it.isNotEmpty() }?.let { streams[se] = it }
            val arr = j.optJSONArray("episodes") ?: return
            for (i in 0 until arr.length()) {
                val e = arr.optJSONObject(i) ?: continue
                val n = e.optInt("episode", 0)
                if (n <= 0) continue
                val list = parseStreams(e.optJSONArray("streams"), "s3e${se}_$n", audio)
                if (list.isEmpty()) continue
                eps[se to n] = list
                names[se to n] = e.optString("title").ifBlank { "Episode $n" }
            }
        }
        if (!isSeries) {
            addSeason(0, d)
        } else {
            val all = get("/show?path=" + enc(slug))
            val arr = all?.optJSONArray("seasons")
            if (arr != null && arr.length() > 0) {
                for (i in 0 until arr.length()) {
                    val s = arr.optJSONObject(i) ?: continue
                    addSeason(s.optInt("season", 1).coerceAtLeast(1), s)
                }
            } else {
                val se = d.optJSONArray("seasons")?.optJSONObject(0)?.optInt("season", 1) ?: 1
                addSeason(se.coerceAtLeast(1), d)
            }
        }
        Show(
            title = title,
            poster = d.optString("poster").ifBlank { item.optString("poster") },
            synopsis = d.optString("synopsis").takeIf { it != "N/A" }.orEmpty(),
            year = item.optString("year"),
            isSeries = isSeries,
            audio = audio,
            streams = streams,
            episodes = eps,
            episodeTitles = names
        ).also { showCache[slug] = System.currentTimeMillis() to it }
    }

    /** The app's title screen: seasons with episodes, or the movie's qualities. */
    suspend fun mediaDetail(item: MediaItem): MediaDetail? {
        val s = show(slugOf(item)) ?: return null
        // A show whose seasons have only whole-season files: each season is shown as one "episode" to pick.
        val seasonNumbers = (s.episodes.keys.map { it.first } + s.streams.keys.filter { it > 0 }).distinct().sorted()
        val seasons = if (!s.isSeries) emptyList() else seasonNumbers.map { se ->
            val list = s.episodes.keys.filter { it.first == se }.sortedBy { it.second }
                .map { k -> EpisodeInfo(season = se, episode = k.second, title = s.episodeTitles[k] ?: "Episode ${k.second}") }
                .ifEmpty { listOf(EpisodeInfo(season = se, episode = 1, title = "Full season")) }
            SeasonInfo(seasonNumber = se, title = "Season $se", episodes = list)
        }
        val fixed = item.copy(
            title = item.title.ifBlank { s.title },
            posterUrl = item.posterUrl.ifBlank { s.poster },
            backdropUrl = item.backdropUrl.ifBlank { s.poster },
            description = item.description.ifBlank { s.synopsis },
            year = item.year.ifBlank { s.year },
            // The copy's audio (its name doesn't say it): the language list shows it as that language.
            // Its files' own language first ("Aaram [Malayalam]" on the page, Hindi files).
            languageBadge = item.languageBadge.ifBlank {
                s.streams.values.flatten().map { it.audioLanguage }.filter { it.isNotBlank() }.distinct().singleOrNull() ?: s.audio
            },
            mediaType = if (s.isSeries) MediaCategoryType.SERIES else MediaCategoryType.MOVIE
        )
        return MediaDetail(
            item = fixed,
            synopsis = s.synopsis,
            seasonCount = seasons.size,
            seasons = seasons,
            audioLanguages = listOfNotNull(s.audio.takeIf { it.isNotBlank() }),
            streams = if (s.isSeries) emptyList() else s.streams[0].orEmpty()
        )
    }

    /** Links of the movie, or of one episode (with the season's full-season files after it). */
    suspend fun streams(item: MediaItem, season: Int, episode: Int): List<StreamOption> {
        val s = show(slugOf(item)) ?: return emptyList()
        if (!s.isSeries) return s.streams[0].orEmpty()
        val se = season.coerceAtLeast(1)
        val ep = episode.coerceAtLeast(1)
        // The episode's own links. A season that has only whole-season files (no single episodes)
        // gives those: they can't be played (the site plays only single videos), only downloaded.
        return s.episodes[se to ep] ?: if (s.episodes.keys.none { it.first == se }) s.streams[se].orEmpty() else emptyList()
    }
}

private fun String?.orElse(other: String): String = if (this.isNullOrBlank()) other else this
