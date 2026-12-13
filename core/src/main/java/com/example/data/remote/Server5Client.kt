package com.example.data.remote

import com.example.data.model.EpisodeInfo
import com.example.data.model.MediaCategoryType
import com.example.data.model.MediaDetail
import com.example.data.model.MediaItem
import com.example.data.model.SeasonInfo
import com.example.data.model.StreamOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * "Server 5": the Rtally site (rtally.site / .lol / .link, one site on three addresses).
 *
 * What is read, all of it the site's own public data:
 *  - Lists: the site's pages (/types/movie, /types/web-series, /categories/…, /languages/…, ?page=N).
 *    Each page carries its posts as JSON inside the page (Next.js data), with page / limit / total.
 *  - Search: the site's own JSON search, /api/search?q=…
 *  - Title: /post/<slug>, whose page carries the whole post (story, genres, links of every episode).
 *
 * Links: the site's own player for each link is used, built exactly as the site's code builds it
 * (the "X", "SR" and "XR / MR" players of its watch section). They are web player pages, played in
 * the app's web player like Server 3 ([Server3Client.FORMAT_WEB]). Each quality's file page
 * (vcloud, hubcloud, …) is kept as the download page, opened inside the app as it is: nothing on
 * those pages is skipped. Posts named "18+" go only to the PIN-locked 18+ Zone.
 *
 * Items use source = [SOURCE], id = "s5:<slug>", detailPath = the slug.
 */
object Server5Client {
    const val SOURCE = "rtally"
    private const val ID_PREFIX = "s5:"
    val DEFAULT_URLS = listOf("https://rtally.site", "https://rtally.lol", "https://rtally.link")
    private const val IMAGE_HOST = "https://img.rtally.xyz"

    private val http = OkHttpClient.Builder().dns(SmartDns).addInterceptor(MultiNet)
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
    @Volatile private var working: String? = null

    @Volatile var allowed: Boolean = true
    val enabled: Boolean get() = allowed

    fun isServer5(item: MediaItem): Boolean = item.source.equals(SOURCE, ignoreCase = true)
    fun slugOf(item: MediaItem): String = item.detailPath.ifBlank { item.id }.removePrefix(ID_PREFIX).trim('/')

    // ---------- Fetching (with a short cache, so lists and pages open fast) ----------

    private class Cached(val at: Long, val body: String)
    private val pageCache = ConcurrentHashMap<String, Cached>()
    private const val LIST_TTL = 10 * 60_000L

    private fun fetch(path: String, ttl: Long = LIST_TTL, accept: (String) -> Boolean): String? {
        pageCache[path]?.let { if (System.currentTimeMillis() - it.at < ttl) return it.body }
        val order = (listOfNotNull(working) + addresses).distinct()
        for (base in order) {
            val req = Request.Builder().url(base + path)
                .header("User-Agent", MovieBoxDirectClient.CHROME_USER_AGENT)
                .build()
            val body = runCatching {
                http.newCall(req).execute().use { r -> if (r.isSuccessful) r.body?.string() else null }
            }.getOrNull()
            if (!body.isNullOrBlank() && accept(body)) {
                working = base
                if (pageCache.size > 200) pageCache.clear()
                pageCache[path] = Cached(System.currentTimeMillis(), body)
                return body
            }
        }
        // No address answered: an older copy is better than nothing.
        return pageCache[path]?.body
    }

    private const val PUSH = "self.__next_f.push([1,\""

    /**
     * The page's own data (the Next.js stream written into the page), as one text. Read with a plain
     * scan (a regex over these long strings runs out of stack).
     */
    private fun pageData(html: String): String = buildString {
        var i = html.indexOf(PUSH)
        while (i >= 0) {
            val start = i + PUSH.length
            var j = start
            while (j < html.length) {
                val c = html[j]
                if (c == '\\') { j += 2; continue }
                if (c == '"') break
                j++
            }
            if (j >= html.length) break
            runCatching { JSONArray("[\"" + html.substring(start, j) + "\"]").getString(0) }.getOrNull()?.let { append(it) }
            i = html.indexOf(PUSH, j)
        }
    }

    private fun page(path: String): String? =
        fetch(path) { it.contains("self.__next_f") }?.let(::pageData)?.takeIf { it.isNotBlank() }

    /** Every `"<key>":<JSON>` value in the page's data, in order. */
    private fun valuesAfter(data: String, key: String): List<Any> {
        val out = ArrayList<Any>()
        val marker = "\"$key\":"
        var i = data.indexOf(marker)
        while (i >= 0) {
            val start = i + marker.length
            if (start < data.length && (data[start] == '[' || data[start] == '{')) {
                runCatching { JSONTokener(data.substring(start)).nextValue() }.getOrNull()?.let { out += it }
            }
            i = data.indexOf(marker, start)
        }
        return out
    }

    // ---------- Reading a post ----------

    private fun JSONObject.str(key: String): String = optString(key).takeIf { it.isNotBlank() && it != "null" }.orEmpty().trim()

    private fun titles(o: JSONObject, key: String): List<String> {
        val a = o.optJSONArray(key) ?: return emptyList()
        return (0 until a.length()).mapNotNull { a.optJSONObject(it)?.str("title")?.takeIf { t -> t.isNotBlank() } }
    }

    private fun slugs(o: JSONObject, key: String): List<String> {
        val a = o.optJSONArray(key) ?: return emptyList()
        return (0 until a.length()).mapNotNull { a.optJSONObject(it)?.optJSONObject("slug")?.str("current")?.takeIf { s -> s.isNotBlank() } }
    }

    /** "image-<id>-1280x1920-webp" → the site's image address (the same one its pages use). */
    fun imageOf(ref: String, width: Int = 500): String {
        val m = Regex("^image-([a-f0-9]+)-(\\d+x\\d+)-([a-z0-9]+)$").find(ref.trim()) ?: return ""
        val (id, size, ext) = m.destructured
        return "$IMAGE_HOST/$id-$size.$ext?w=$width&q=70&auto=format"
    }

    private fun imageField(o: JSONObject, key: String, width: Int): String {
        val v = o.opt(key) ?: return ""
        return when (v) {
            is JSONObject -> imageOf(v.optJSONObject("asset")?.str("_ref").orEmpty(), width)
            is String -> if (v.startsWith("http")) v else imageOf(v, width)
            else -> ""
        }
    }

    private val seasonRx = Regex("(?i)[\\s:–-]*\\(?\\s*season\\s*(\\d{1,2})(?:\\s*[-–&]\\s*(\\d{1,2}))?\\s*\\)?.*$")
    private val dubSlugRx = Regex("-(bangla|bengali|hindi|tamil|telugu|english)(-dubbed)?(-version)?$")

    private fun langName(raw: String): String = when (raw.lowercase()) {
        "bengali", "bangla" -> "Bangla"
        else -> raw.replaceFirstChar { it.uppercase() }
    }

    /** What the post's language says: the dub language (its own copy, "[Bangla]") and the badge. */
    private fun languageOf(slug: String, languages: List<String>): Pair<String, String> {
        val text = languages.joinToString(" ")
        val badge = Server2Client.languageOf(text).ifBlank { languages.firstOrNull().orEmpty() }
        val fromSlug = dubSlugRx.find(slug)?.groupValues?.get(1)?.let(::langName)
        val dubbed = languages.firstOrNull { Regex("(?i)dubb|unofficial|\\bhq\\b").containsMatchIn(it) }
            ?.let { Server2Client.languageOf(it).takeIf { l -> l.isNotBlank() && !l.contains('+') && l != "Dubbed" } }
        return (fromSlug ?: dubbed).orEmpty() to badge
    }

    private class Post(
        val slug: String,
        val name: String,
        val showName: String,
        val season: Int,
        val year: String,
        val dub: String,
        val badge: String,
        val isSeries: Boolean,
        val poster: String,
        val backdrop: String,
        val rating: String,
        val adult: Boolean,
        val raw: JSONObject
    )

    private val posts = ConcurrentHashMap<String, Post>()

    private fun readPost(o: JSONObject): Post? {
        // The slug is {"current": "..."} on most pages and a plain text on the home page.
        val slug = o.optJSONObject("slug")?.str("current") ?: o.str("slug")
        val rawTitle = o.str("title")
        if (slug.isBlank() || rawTitle.isBlank()) return null
        val types = slugs(o, "type")
        val isSeries = "web-series" in types || titles(o, "type").any { it.equals("Web Series", true) } || Regex("(?i)\\bseason\\s*\\d").containsMatchIn(rawTitle)
        val adult = rawTitle.startsWith("18+") || "adult-18" in slugs(o, "categories") || "erotic" in slugs(o, "genres")
        val cleaned = rawTitle.removePrefix("18+").trim()
        val season = seasonRx.find(cleaned)?.groupValues?.get(1)?.toIntOrNull() ?: if (isSeries) 1 else 0
        val showName = if (isSeries) cleaned.replace(seasonRx, "").trim().ifBlank { cleaned } else cleaned
        val (dub, badge) = languageOf(slug, titles(o, "language"))
        val name = if (dub.isNotBlank()) "$showName [$dub]" else showName
        val poster = imageField(o, "mainImage", 500)
        return Post(
            slug = slug,
            name = name,
            showName = showName,
            season = season,
            year = titles(o, "year").firstOrNull().orEmpty(),
            dub = dub,
            badge = badge,
            isSeries = isSeries,
            poster = poster,
            backdrop = imageField(o, "otherImg", 1280).ifBlank { imageField(o, "mainImage", 1280) },
            rating = o.str("rating").takeIf { it != "0" }.orEmpty(),
            adult = adult,
            raw = o
        )
    }

    private fun toItem(p: Post) = MediaItem(
        id = ID_PREFIX + p.slug,
        title = p.name,
        posterUrl = p.poster,
        backdropUrl = p.backdrop,
        mediaType = if (p.isSeries) MediaCategoryType.SERIES else MediaCategoryType.MOVIE,
        source = SOURCE,
        year = p.year,
        rating = p.rating,
        languageBadge = p.badge,
        detailPath = p.slug,
        description = p.raw.str("description"),
        genres = if (p.adult) listOf("Adult") else titles(p.raw, "genres")
    )

    private enum class Mode { NORMAL, ADULT }

    /** The posts a list page carries (every list on the page, in order). */
    private fun listPage(path: String, mode: Mode = Mode.NORMAL, firstOnly: Boolean = true): List<MediaItem> {
        val data = page(path) ?: return emptyList()
        val lists = valuesAfter(data, "posts").filterIsInstance<JSONArray>()
        val chosen = if (firstOnly) lists.take(1) else lists
        // Only the site's own titles that have links: the home page also shows lists of two partner
        // sites (their posts are shaped differently and open on those sites), and titles still to come.
        return chosen.flatMap { arr ->
            (0 until arr.length()).mapNotNull { i ->
                arr.optJSONObject(i)?.takeIf { it.optBoolean("hasAvailableLink", false) }?.let(::readPost)
            }
        }.filter { if (mode == Mode.ADULT) it.adult else !it.adult }
            // A show's seasons are separate posts on the site: one poster per show (its seasons open together).
            .map(::toItem).distinctBy { "${it.title.lowercase()}|${it.mediaType}" }
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
    private fun paged(path: String, page: Int) = if (page <= 1) path else "$path?page=$page"

    /** The site's list for each of the app's tabs. */
    fun pathFor(category: String): String? = when (category.lowercase()) {
        "movies", "movie" -> "/types/movie"
        "tv", "series", "web-series" -> "/types/web-series"
        "anime" -> "/genres/animation"
        "drama", "kdrama", "korean" -> "/categories/korean"
        "bangla", "bengali" -> "/categories/bengali"
        "bollywood", "hindi" -> "/categories/bollywood"
        "hollywood", "english" -> "/categories/hollywood"
        "south", "south-indian", "tamil" -> "/categories/tamil"
        "telugu" -> "/categories/telugu"
        "malayalam" -> "/categories/malayalam"
        "trending" -> "/categories/trending"
        "chinese" -> "/categories/chinese"
        "japanese" -> "/categories/japanese"
        else -> null
    }

    /** Newest posts: the site's home lists (Trending first), then its movie list for later pages. */
    suspend fun home(page: Int = 1): List<MediaItem> = withContext(Dispatchers.IO) {
        if (page <= 1) listPage("/", firstOnly = false) else listPage(paged("/types/movie", page - 1))
    }

    suspend fun catalog(category: String, page: Int): List<MediaItem> = withContext(Dispatchers.IO) {
        val path = pathFor(category) ?: "/types/movie"
        val list = listPage(paged(path, page))
        when (category.lowercase()) {
            "movies", "movie" -> list.filter { it.mediaType == MediaCategoryType.MOVIE }
            "tv", "series", "web-series" -> list.filter { it.mediaType == MediaCategoryType.SERIES }
            else -> list
        }
    }

    /** One page of the site's 18+ posts, for the PIN-locked 18+ Zone only. */
    suspend fun adult(page: Int): List<MediaItem> = withContext(Dispatchers.IO) {
        listPage(paged("/categories/adult-18", page), Mode.ADULT)
    }

    fun isAdult(item: MediaItem): Boolean = isServer5(item) && "Adult" in item.genres

    private class Hit(val title: String, val slug: String, val poster: String, val year: String, val series: Boolean)

    private fun searchHits(query: String): List<Hit> {
        val body = fetch("/api/search?q=" + enc(query.trim()), ttl = 5 * 60_000L) { it.trimStart().startsWith("{") } ?: return emptyList()
        val arr = runCatching { JSONObject(body).optJSONArray("results") }.getOrNull() ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val slug = o.str("slug").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            Hit(o.str("title"), slug, imageOf(o.str("poster")), o.str("year"), o.str("type").contains("series", true))
        }
    }

    private fun hitToItem(h: Hit): MediaItem? {
        val raw = h.title
        if (raw.isBlank() || raw.startsWith("18+")) return null
        val season = seasonRx.find(raw)?.groupValues?.get(1)?.toIntOrNull()
        val isSeries = h.series || season != null
        val showName = if (isSeries) raw.replace(seasonRx, "").trim().ifBlank { raw } else raw
        val dub = dubSlugRx.find(h.slug)?.groupValues?.get(1)?.let(::langName).orEmpty()
        return MediaItem(
            id = ID_PREFIX + h.slug,
            title = if (dub.isNotBlank()) "$showName [$dub]" else showName,
            posterUrl = h.poster,
            backdropUrl = h.poster,
            mediaType = if (isSeries) MediaCategoryType.SERIES else MediaCategoryType.MOVIE,
            source = SOURCE,
            year = h.year,
            detailPath = h.slug
        )
    }

    /** The site's own search, by movie or series name. Each show is listed once (not once per season). */
    suspend fun search(query: String): List<MediaItem> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        searchHits(query).mapNotNull(::hitToItem)
            .sortedBy { seasonRx.find(it.detailPath.replace('-', ' '))?.groupValues?.get(1)?.toIntOrNull() ?: 0 }
            .distinctBy { "${it.title.lowercase()}|${it.mediaType}" }
    }

    /** Search among the site's 18+ posts (18+ Zone only). */
    suspend fun searchAdult(query: String): List<MediaItem> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        searchHits(query).filter { it.title.startsWith("18+") }.map { h ->
            MediaItem(
                id = ID_PREFIX + h.slug, title = h.title.removePrefix("18+").trim(), posterUrl = h.poster,
                backdropUrl = h.poster, source = SOURCE, year = h.year, detailPath = h.slug, genres = listOf("Adult")
            )
        }
    }

    // ---------- A title ----------

    /** The whole post of /post/<slug> (story, genres, every link). */
    private fun postOf(slug: String): Post? {
        posts[slug]?.let { if (it.raw.has("description") || it.raw.has("small")) return it }
        val data = page("/post/$slug") ?: return null
        val o = valuesAfter(data, "post").filterIsInstance<JSONObject>()
            .firstOrNull { it.optJSONObject("slug")?.optString("current") == slug } ?: return null
        return readPost(o)?.also { posts[slug] = it }
    }

    /** Links of one field: "a`b`c" are copies of one file, "a,b,c" one per episode. */
    private fun perEpisode(field: String): List<List<String>> {
        if (field.isBlank()) return emptyList()
        val groups = field.split('`').map { g -> g.split(',').map { it.trim() } }
        val n = groups.maxOf { it.size }
        return (0 until n).map { i -> groups.mapNotNull { it.getOrNull(i)?.takeIf { s -> s.startsWith("http") } } }
    }

    private fun ids(field: String): List<String> = field.split(',').map { it.trim() }

    // The site's own player address for each kind of link (as in its watch section).
    private fun xcloudPlayer(url: String): String {
        val u = runCatching { java.net.URI(url) }.getOrNull() ?: return ""
        if (!Regex("(?i)^(?:[a-z0-9-]+\\.)*xcloud(?:\\d+)?\\.[a-z0-9.-]+$").matches(u.host.orEmpty())) return ""
        val id = u.path.orEmpty().split('/').firstOrNull { it.isNotBlank() } ?: return ""
        return "https://xcloud1.space/stream_$id"
    }

    private fun multicloudPlayer(url: String): String {
        val m = Regex("https://new\\d*\\.multicloudlinks\\.com/(?:player\\.php/\\?v=([A-Za-z0-9_-]+)|view/([A-Za-z0-9_-]+))").find(url) ?: return ""
        val id = m.groupValues[1].ifBlank { m.groupValues[2] }
        return if (id.isBlank()) "" else "https://new2.multicloudlinks.com/player.php/?v=$id"
    }

    private fun ghostnet(v: String): String {
        val e = v.trim()
        if (e.isBlank()) return ""
        return if (e.startsWith("http")) e else "https://play.ghostnet.click/e/" + e.removePrefix("e/")
    }

    /** name, field with one id, field with one id per episode, player address of an id, its download page. */
    private class Player(val name: String, val single: String, val multi: String, val watch: (String) -> String, val download: (String) -> String = { "" })

    private val players = listOf(
        Player("X", "xUrl", "xMultiUrl", ::ghostnet),
        Player("SR 5", "turboUrl", "turboMultiUrl", { "https://turbonewvid.com/t/$it" }),
        Player("SR 6", "abyssUrl", "abyssMultiUrl", { "https://abyss.rtally.xyz/?v=$it" }),
        Player("SR 1", "filemoonUrl", "multiLinksDl", { "https://bysewihe.com/e/$it" }, { "https://bysewihe.com/download/$it" }),
        Player("SR 2", "vidhideUrl", "multiLinksSl", { "https://vidhideplus.com/v/$it" }, { "https://vidhideplus.com/d/$it" }),
        Player("SR 3", "streamwishUrl", "streamwishMultiUrl", { "https://hglink.to/e/$it" }, { "https://hglink.to/d/$it" }),
        Player("SR 7", "lulustreamUrl", "lulustreamMultiUrl", { "https://lulustream.com/e/$it" }),
        Player("SR 9", "vidaraUrl", "vidaraMultiUrl", { "https://vidara.to/e/$it" }),
        Player("SR 10", "vidmolyUrl", "vidmolyMultiUrl", { "https://vidmoly.org/embed-$it.html" }),
        Player("SR 12", "streamoriginUrl", "streamoriginMultiUrl", { "https://embedorigin.cc/e/$it" })
    )

    private val qualities = listOf("small" to "480p", "medium" to "720p", "large" to "1080p", "extraLarge" to "2160p")

    /** Episodes the post has links for (0 for a movie, or a show given only as whole-season files). */
    private fun episodeCount(o: JSONObject): Int {
        val single = qualities.maxOf { (k, _) -> perEpisode(o.str(k + "_single")).size }
        if (single > 0) return single
        val multi = players.map { ids(o.str(it.multi)).count { s -> s.isNotBlank() } }.filter { it > 0 }
        return multi.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key ?: 0
    }

    /**
     * The links of a movie (episode = 0) or of one episode: the quality players first (XR / MR, a
     * player page per quality), then the site's other players. Each quality's file page is the
     * download page: on its quality's player, or on a save-only entry when no player has it.
     */
    private fun linksOf(p: Post, episode: Int): List<StreamOption> {
        val o = p.raw
        val out = ArrayList<StreamOption>()
        val audio = p.dub.ifBlank { p.badge }
        val tag = if (p.isSeries && episode == 0) "Full season " else ""
        fun add(quality: String, url: String, page: String) {
            if (url.isNotBlank() && out.any { it.url == url }) return
            out += StreamOption(
                id = "s5_${p.slug}_${episode}_${out.size}",
                label = "$tag$quality • Server 5",
                quality = quality,
                url = url,
                format = Server3Client.FORMAT_WEB,
                audioLanguage = audio,
                downloadPage = page,
                headers = mapOf("User-Agent" to MovieBoxDirectClient.CHROME_USER_AGENT)
            )
        }
        qualities.forEach { (key, quality) ->
            val field = if (episode > 0) o.str(key + "_single") else o.str(key)
            val copies = perEpisode(field).getOrNull((episode - 1).coerceAtLeast(0)).orEmpty()
            if (copies.isEmpty()) return@forEach
            val player = copies.firstNotNullOfOrNull { c -> xcloudPlayer(c).ifBlank { multicloudPlayer(c) }.takeIf { it.isNotBlank() } }.orEmpty()
            add(quality, player, copies.first())
        }
        players.forEach { pl ->
            val id = if (episode > 0) ids(o.str(pl.multi)).getOrNull(episode - 1).orEmpty() else o.str(pl.single)
            if (id.isBlank()) return@forEach
            add("HD", pl.watch(id), pl.download(id))
        }
        // Players first: a save-only entry (no player) goes last, so it is never picked to play.
        return out.sortedBy { if (it.url.isBlank()) 1 else 0 }
    }

    /** Every season post of a show (same name and language), season number → slug. */
    private fun seasonsOf(p: Post): Map<Int, String> {
        val found = sortedMapOf(p.season.coerceAtLeast(1) to p.slug)
        val base = p.slug.replace(Regex("-season-\\d+.*$"), "")
        searchHits(p.showName).forEach { h ->
            val se = Regex("-season-(\\d+)").find(h.slug)?.groupValues?.get(1)?.toIntOrNull() ?: return@forEach
            val sameShow = h.slug.replace(Regex("-season-\\d+.*$"), "") == base &&
                h.slug.substringAfter("-season-$se", "") == p.slug.substringAfter("-season-${p.season}", "")
            if (sameShow) found.putIfAbsent(se, h.slug)
        }
        return found
    }

    private val seasonMap = ConcurrentHashMap<String, Map<Int, String>>()

    suspend fun mediaDetail(item: MediaItem): MediaDetail? = withContext(Dispatchers.IO) {
        val p = postOf(slugOf(item)) ?: return@withContext null
        val fixed = item.copy(
            title = item.title.ifBlank { p.name },
            posterUrl = item.posterUrl.ifBlank { p.poster },
            backdropUrl = p.backdrop.ifBlank { item.backdropUrl },
            year = item.year.ifBlank { p.year },
            rating = item.rating.ifBlank { p.rating },
            description = p.raw.str("description").ifBlank { item.description },
            genres = if (p.adult) (item.genres + "Adult").distinct() else titles(p.raw, "genres").ifEmpty { item.genres },
            country = p.raw.str("country").ifBlank { item.country },
            languageBadge = item.languageBadge.ifBlank { p.badge },
            mediaType = if (p.isSeries) MediaCategoryType.SERIES else MediaCategoryType.MOVIE
        )
        val duration = p.raw.str("duration").toIntOrNull()?.takeIf { it > 0 }?.let { m -> if (m >= 60) "${m / 60}h ${m % 60}m" else "${m}m" }.orEmpty()
        val audio = listOfNotNull((p.dub.ifBlank { p.badge }).takeIf { it.isNotBlank() })
        if (!p.isSeries) {
            return@withContext MediaDetail(
                item = fixed, synopsis = fixed.description, durationText = duration,
                audioLanguages = audio, streams = linksOf(p, 0)
            )
        }
        // A show: each season is its own post on the site; all of them are listed together.
        val bySeason = if (p.adult) mapOf(p.season.coerceAtLeast(1) to p.slug) else seasonsOf(p)
        seasonMap[p.slug] = bySeason
        val seasons = coroutineScope {
            bySeason.map { (se, slug) ->
                async {
                    val sp = if (slug == p.slug) p else postOf(slug)
                    val n = sp?.let { episodeCount(it.raw) } ?: 0
                    val eps = if (n > 0) (1..n).map { EpisodeInfo(season = se, episode = it, title = "Episode $it") }
                    else listOf(EpisodeInfo(season = se, episode = 1, title = "Full season"))
                    SeasonInfo(seasonNumber = se, title = "Season $se", episodes = eps)
                }
            }.awaitAll()
        }
        MediaDetail(
            item = fixed, synopsis = fixed.description, durationText = duration,
            seasonCount = seasons.size, seasons = seasons, audioLanguages = audio
        )
    }

    /** Links of the movie, or of one episode (a season given only as whole files: those files). */
    suspend fun streams(item: MediaItem, season: Int, episode: Int): List<StreamOption> = withContext(Dispatchers.IO) {
        val first = postOf(slugOf(item)) ?: return@withContext emptyList()
        if (!first.isSeries) return@withContext linksOf(first, 0)
        val se = season.coerceAtLeast(1)
        val slug = (seasonMap[first.slug] ?: seasonsOf(first).also { seasonMap[first.slug] = it })[se]
            ?: return@withContext emptyList()
        val p = if (slug == first.slug) first else postOf(slug) ?: return@withContext emptyList()
        if (episodeCount(p.raw) == 0) linksOf(p, 0) else linksOf(p, episode.coerceAtLeast(1))
    }
}
