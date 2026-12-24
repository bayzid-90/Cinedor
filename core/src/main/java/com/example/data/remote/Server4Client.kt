package com.example.data.remote

import com.example.data.model.EpisodeInfo
import com.example.data.model.MediaCategoryType
import com.example.data.model.MediaDetail
import com.example.data.model.MediaItem
import com.example.data.model.SeasonInfo
import com.example.data.model.StreamOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * "Server 4": a WordPress movie site (Bangla, Hindi, dubbed films and web series). Its own public
 * JSON (/wp-json/wp/v2/posts) is read directly, no worker needed. Each post is one title; its page
 * lists a "1 Click" link per quality that leads straight to the MP4 file, so these play in the
 * app's own player and download like any other file. Pages of ad steps ("High Speed", "Extra")
 * and .zip episode packs are never used. Adult categories are never read.
 * Items use source = [SOURCE], id = "s4:<post id>", detailPath = the post's slug.
 */
object Server4Client {
    const val SOURCE = "bdhd"
    /** A link that is the site's download page (no file link given): saved through that page, not played. */
    const val FORMAT_PAGE = "PAGE"
    private const val ID_PREFIX = "s4:"
    /** The site moves between addresses: the first that answers is used. */
    val DEFAULT_URLS = listOf("https://bdhdmusic23.hair", "https://bdhdmusic23.casa", "https://bdhdmusic23.com")

    private val http = OkHttpClient.Builder().dns(SmartDns).addInterceptor(CinedorApi).addInterceptor(MultiNet)
        .connectionPool(HttpPools.register(okhttp3.ConnectionPool()))
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    /** Addresses to try (comma / space / new line separated); the defaults follow as backups. */
    @Volatile var baseUrl: String = DEFAULT_URLS.first()
        set(v) {
            val list = v.split(',', ' ', '\n', ';').map { it.trim().trimEnd('/') }.filter { it.startsWith("https://") }
            field = list.firstOrNull() ?: DEFAULT_URLS.first()
            addresses = (list + DEFAULT_URLS).distinct()
        }
    @Volatile private var addresses: List<String> = DEFAULT_URLS
    /** The address that answered last: tried first next time. */
    @Volatile private var working: String? = null

    /** Off unless the Admin panel turns it on ("serversOn" › "server4" in the app config). */
    @Volatile var allowed: Boolean = false
    val enabled: Boolean get() = allowed

    fun isServer4(item: MediaItem): Boolean = item.source.equals(SOURCE, ignoreCase = true)

    // 18+ Adult Content, 18+ Movie (never read), Bangla Serial (episode .zip packs, nothing to play).
    private const val SKIP_CATEGORIES = "7,8,2163"
    private val adultWords = Regex("(?i)\\b(18\\+|adult|short\\s*films?|uncut\\s+short|hot\\s+(web|short)|ullu|kooku|primeplay|xprime|hunters|rabbit\\s+movies|bindastimes|nueflicks|nuefliks|besharams|fugi|moodx|navarasa)\\b")

    private const val FIELDS = "id,slug,title,date_gmt,categories,content"

    private fun fetch(path: String): String? {
        if (!enabled) return null
        // The Cinedor API (when set) is always tried first; then the address that answered last.
        val order = ((if (CinedorApi.on) addresses.take(1) else emptyList()) + listOfNotNull(working) + addresses).distinct()
        for (base in order) {
            val req = Request.Builder().url(base + path)
                .header("Accept", "application/json")
                .header("User-Agent", MovieBoxDirectClient.CHROME_USER_AGENT)
                .build()
            val body = runCatching {
                http.newCall(req).execute().use { r -> if (r.isSuccessful) r.body?.string() else null }
            }.getOrNull()
            if (!body.isNullOrBlank() && body.trimStart().startsWith("[")) { working = base; return body }
        }
        return null
    }

    // ---------- Reading a post ----------

    private class Post(
        val id: Long,
        val slug: String,
        val rawTitle: String,
        val title: String,
        val year: String,
        val language: String,
        val isSeries: Boolean,
        val poster: String,
        val streams: List<StreamOption>,
        val adult: Boolean = false,
        val added: Long = 0L
    )

    private val posts = ConcurrentHashMap<Long, Post>()

    private fun unescape(s: String): String = s
        .replace(Regex("&#(\\d+);")) { m -> m.groupValues[1].toIntOrNull()?.let { String(Character.toChars(it)) } ?: m.value }
        .replace("&amp;", "&").replace("&quot;", "\"").replace("&#039;", "'").replace("&nbsp;", " ")
        .replace("&lt;", "<").replace("&gt;", ">")

    private val yearRx = Regex("^(.*?)[\\s(\\[]*\\b((?:19|20)\\d\\d)\\b[)\\]]?(.*)$")
    private val dubRx = Regex("(?i)\\b(hindi|bengali|bangla|tamil|telugu|english|kannada|malayalam|bhojpuri|punjabi)\\s+dubbed\\b")
    private val seriesRx = Regex("(?i)\\b(web\\s*series|season|s\\d{1,2}\\b|complete\\s+series)")
    private val uploadWords = Regex("(?i)\\b(full\\s+)?(movie|web\\s*series|natok|drama|\\d{3,4}p|web-?dl|webrip|hdrip|hdtc|hdcam|org|uncut|1\\s*click|download)\\b.*$")

    /** "Secret of Kalinga 2026 Hindi Dubbed Movie ORG 720p WEB-DL 1Click Download" → "Secret of Kalinga [Hindi]", 2026. */
    private fun readTitle(raw: String): Triple<String, String, String> {
        val t = unescape(raw).replace(Regex("\\s+"), " ").trim()
        val m = yearRx.find(t)
        var name = (m?.groupValues?.get(1) ?: t.replace(uploadWords, "")).trim(' ', '-', '–', ':', '|', '(', '[')
        if (name.isBlank()) name = t
        val year = m?.groupValues?.get(2).orEmpty()
        val lang = dubRx.find(t)?.groupValues?.get(1)?.lowercase()?.let {
            when (it) { "bengali", "bangla" -> "Bangla"; else -> it.replaceFirstChar { c -> c.uppercase() } }
        }.orEmpty()
        // The year stays out of the name: for dubs the site writes the upload year ("Pathaan 2026 Bengali
        // Dubbed"), which would keep the dub apart from its film. It is kept as the item's year instead.
        val shown = if (lang.isNotEmpty()) "$name [$lang]" else name
        return Triple(shown, year, lang)
    }

    private val headingRx = Regex("<h[1-6][^>]*>(.*?)</h[1-6]>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
    private val hrefRx = Regex("href=\"([^\"]+)\"")
    private val tagRx = Regex("<[^>]+>")
    private val qualityRx = Regex("(?i)\\b(2160p|4k|1080p|720p|480p|360p|hd|medium|low)\\b")
    private val sizeRx = Regex("(?i)\\(?\\s*(\\d+(?:\\.\\d+)?\\s*(?:gb|mb))\\s*\\)?")
    private val imgRx = Regex("<img[^>]+src=\"([^\"]+)\"", RegexOption.IGNORE_CASE)

    /** A link that goes straight to the file (the site's "1 Click" links). */
    private fun isFileLink(url: String, text: String): Boolean {
        val u = url.lowercase()
        if (!u.startsWith("https://")) return false
        if (u.contains(".zip")) return false
        return u.contains("instant.xdl.") || (text.contains("1 click", ignoreCase = true) && !u.contains("new.xdl."))
    }

    private fun readStreams(id: Long, html: String, language: String, isSeries: Boolean, pages: Boolean = false): List<StreamOption> {
        val out = ArrayList<StreamOption>()
        var quality = "HD"
        var size = ""
        headingRx.findAll(html).forEach { h ->
            val inner = h.groupValues[1]
            val text = unescape(inner.replace(tagRx, " ")).replace(Regex("\\s+"), " ").trim()
            val links = hrefRx.findAll(inner).map { unescape(it.groupValues[1]) }.toList()
            if (links.isEmpty()) {
                if (text.contains("download link", ignoreCase = true)) {
                    quality = qualityRx.find(text)?.value?.let { q -> if (q.equals("4k", true)) "2160p" else if (q.endsWith("p", true)) q.lowercase() else q.uppercase() } ?: "HD"
                    // "1.3GB" → "1.3 GB", as the other servers write it.
                    size = sizeRx.find(text.substringAfter(quality, text))?.groupValues?.get(1)?.uppercase()
                        ?.replace(" ", "")?.replace(Regex("(GB|MB)$"), " $1").orEmpty()
                }
                return@forEach
            }
            // 18+ posts give only the file host's download page: that page is kept as it is (opened in the app).
            val usable = links.filter { isFileLink(it, text) }.ifEmpty {
                if (pages) links.filter { it.startsWith("https://") && it.contains(".xdl.", ignoreCase = true) && !it.contains(".zip", true) }.take(1) else emptyList()
            }
            usable.forEach { url ->
                if (out.any { it.url == url }) return@forEach
                val what = if (isSeries) "$quality All episodes" else quality
                val page = !isFileLink(url, text)
                out += StreamOption(
                    id = "s4_${id}_${out.size}",
                    label = "$what • Server 4",
                    quality = quality,
                    url = url,
                    format = if (page) FORMAT_PAGE else "MP4",
                    downloadPage = if (page) url else "",
                    audioLanguage = language,
                    sizeText = size,
                    headers = mapOf("User-Agent" to MovieBoxDirectClient.CHROME_USER_AGENT)
                )
            }
        }
        return out
    }

    private enum class Mode { NORMAL, ADULT, ANY }

    private fun isAdultPost(o: JSONObject, raw: String): Boolean {
        val cats = o.optJSONArray("categories")
        return adultWords.containsMatchIn(raw) || (cats != null && (0 until cats.length()).any { cats.optInt(it) in setOf(7, 8) })
    }

    /** Normal lists never get an 18+ post; the 18+ Zone gets only those. */
    private fun readPost(o: JSONObject, mode: Mode = Mode.NORMAL): Post? {
        val id = o.optLong("id").takeIf { it > 0 } ?: return null
        val raw = o.optJSONObject("title")?.optString("rendered").orEmpty()
        if (raw.isBlank()) return null
        val adult = isAdultPost(o, raw)
        if (mode == Mode.NORMAL && adult) return null
        if (mode == Mode.ADULT && !adult) return null
        val cats = o.optJSONArray("categories")
        if (cats != null && (0 until cats.length()).any { cats.optInt(it) == 2163 }) return null
        if (raw.contains("zip", ignoreCase = true)) return null
        val html = o.optJSONObject("content")?.optString("rendered").orEmpty()
        val (title, year, lang) = readTitle(raw)
        val isSeries = !adult && seriesRx.containsMatchIn(unescape(raw))
        val poster = imgRx.findAll(html).map { it.groupValues[1] }
            .firstOrNull { !it.contains("s.w.org") && !it.endsWith(".png", true) && !it.endsWith(".gif", true) }
            ?: imgRx.find(html)?.groupValues?.get(1).orEmpty()
        val streams = readStreams(id, html, lang, isSeries, pages = adult)
        if (streams.isEmpty()) return null
        return Post(id, o.optString("slug"), raw, title, year, lang, isSeries, poster, streams, adult, AddedTime.parseUtc(o.optString("date_gmt"))).also { posts[id] = it }
    }

    private fun toItem(p: Post) = MediaItem(
        id = ID_PREFIX + p.id,
        title = p.title,
        posterUrl = p.poster,
        backdropUrl = p.poster,
        mediaType = if (p.isSeries) MediaCategoryType.SERIES else MediaCategoryType.MOVIE,
        source = SOURCE,
        year = p.year,
        // "…-uncut-web-dl…" in a normal film's address is the upload's cut, not adult: the app's
        // 18+ check reads this, so the word is left out for normal posts.
        detailPath = if (p.adult) p.slug else p.slug.replace(Regex("(?i)-?uncut"), ""),
        languageBadge = p.language,
        // Marks 18+ posts as adult, so they show only in the PIN-locked 18+ Zone.
        genres = if (p.adult) listOf("Adult") else emptyList(),
        addedAt = p.added
    )

    private fun list(path: String, mode: Mode = Mode.NORMAL): List<MediaItem> {
        val body = fetch(path) ?: return emptyList()
        val arr = runCatching { JSONArray(body) }.getOrNull() ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let { readPost(it, mode) }?.let(::toItem) }.distinctBy { it.id }
    }

    private fun adultPosts(page: Int, extra: String = "") =
        "/wp-json/wp/v2/posts?per_page=24&page=${page.coerceAtLeast(1)}&categories=7,8&_fields=$FIELDS$extra"

    /** One page of the site's 18+ posts, for the PIN-locked 18+ Zone only. */
    suspend fun adult(page: Int): List<MediaItem> = withContext(Dispatchers.IO) { list(adultPosts(page), Mode.ADULT) }

    /** Search among the site's 18+ posts (18+ Zone only). */
    suspend fun searchAdult(query: String): List<MediaItem> = withContext(Dispatchers.IO) {
        if (query.isBlank()) emptyList() else list(adultPosts(1, "&search=" + URLEncoder.encode(query.trim(), "UTF-8")), Mode.ADULT)
    }

    fun isAdult(item: MediaItem): Boolean = isServer4(item) && "Adult" in item.genres

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun posts(page: Int, extra: String = "") =
        "/wp-json/wp/v2/posts?per_page=24&page=${page.coerceAtLeast(1)}&categories_exclude=$SKIP_CATEGORIES&_fields=$FIELDS$extra"

    /** The site's category numbers for the app's tabs. */
    private fun categoriesFor(category: String): String? = when (category.lowercase()) {
        "bangla", "bengali" -> "15,11,2,119,1423,3711"
        "bollywood", "hindi" -> "4,28,884,1150"
        "south", "south-indian" -> "14,609,477"
        "hollywood", "english" -> "175"
        else -> null
    }

    suspend fun home(page: Int = 1): List<MediaItem> = withContext(Dispatchers.IO) { list(posts(page)) }

    suspend fun catalog(category: String, page: Int): List<MediaItem> = withContext(Dispatchers.IO) {
        when (category.lowercase()) {
            "tv", "series" -> list(posts(page, "&search=" + enc("web series")))
            "movies", "movie" -> list(posts(page)).filter { it.mediaType == MediaCategoryType.MOVIE }
            "anime", "drama", "kdrama", "korean" -> emptyList()
            else -> categoriesFor(category)?.let { list(posts(page, "&categories=$it")) } ?: list(posts(page))
        }
    }

    suspend fun search(query: String): List<MediaItem> = withContext(Dispatchers.IO) {
        if (query.isBlank()) emptyList() else list(posts(1, "&search=" + enc(query.trim())))
    }

    private fun postOf(item: MediaItem): Post? {
        val id = item.id.removePrefix(ID_PREFIX).toLongOrNull() ?: return null
        posts[id]?.let { return it }
        val body = fetch("/wp-json/wp/v2/posts?include=$id&_fields=$FIELDS") ?: return null
        val o = runCatching { JSONArray(body).optJSONObject(0) }.getOrNull() ?: return null
        return readPost(o, Mode.ANY)
    }

    suspend fun mediaDetail(item: MediaItem): MediaDetail? = withContext(Dispatchers.IO) {
        val p = postOf(item) ?: return@withContext null
        val fixed = item.copy(
            title = item.title.ifBlank { p.title },
            posterUrl = item.posterUrl.ifBlank { p.poster },
            backdropUrl = item.backdropUrl.ifBlank { p.poster },
            year = item.year.ifBlank { p.year },
            genres = if (p.adult) (item.genres + "Adult").distinct() else item.genres,
            mediaType = if (p.isSeries) MediaCategoryType.SERIES else MediaCategoryType.MOVIE
        )
        // A web series comes as one file with every episode in it: one entry to pick.
        val seasons = if (!p.isSeries) emptyList() else listOf(
            SeasonInfo(seasonNumber = 1, title = "Season 1", episodes = listOf(EpisodeInfo(season = 1, episode = 1, title = "All episodes")))
        )
        MediaDetail(
            item = fixed,
            seasonCount = seasons.size,
            seasons = seasons,
            audioLanguages = listOfNotNull(p.language.takeIf { it.isNotBlank() }),
            streams = if (p.isSeries) emptyList() else p.streams
        )
    }

    /** The title's files (a web series: the one file of every episode, for its single entry). */
    suspend fun streams(item: MediaItem, season: Int, episode: Int): List<StreamOption> = withContext(Dispatchers.IO) {
        val p = postOf(item) ?: return@withContext emptyList()
        if (p.isSeries && (season > 1 || episode > 1)) emptyList() else p.streams
    }
}
