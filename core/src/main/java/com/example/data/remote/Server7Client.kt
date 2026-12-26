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
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * "Server 7": the FMXBD site.
 *  - Lists: /movies/, /tvshows/ and the lists its own menu links to (found by name, see [Kind]); search: /?s=…
 *  - Title: /movies/<slug>/ or /tvshows/<slug>/ with a table of files (quality, language, size). A row leads to
 *    the file's page, whose own "direct" button names the video file. That file is watched and saved.
 *
 * Files are only looked up when a title is opened to play or save, never for lists. A file that holds a whole
 * season plays by episode, the same way as Server 6's ([Server6Client.cut]).
 * 18+ posts go only to the PIN-locked 18+ Zone.
 *
 * Items use source = [SOURCE], id = "s7:<movies|tvshows>/<slug>", detailPath = "<movies|tvshows>/<slug>".
 */
object Server7Client {
    const val SOURCE = "fmxbd"
    private const val ID_PREFIX = "s7:"
    const val DEFAULT_URL = "https://fmxbd.top"
    /** Where the site's rows lead to. */
    private const val FILE_SITE = "flinkbd."

    private var http = OkHttpClient.Builder().dns(SmartDns).addInterceptor(MultiNet)
        .connectionPool(HttpPools.register(okhttp3.ConnectionPool()))
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()
    /** For the links that answer with where to go next. */
    private var stepping = http.newBuilder().followRedirects(false).followSslRedirects(false).build()

    /** Addresses to try (comma / space / new line separated). Empty = the built-in one. */
    @Volatile var baseUrl: String = DEFAULT_URL
        set(v) {
            addresses = v.split(',', ' ', '\n', ';').map { it.trim().trimEnd('/') }.filter { it.startsWith("https://") }.ifEmpty { listOf(DEFAULT_URL) }
            field = addresses.first()
        }
    @Volatile private var addresses: List<String> = listOf(DEFAULT_URL)

    /** Set from the app config: on unless the Admin panel turned it off ("serversOn" › "server7"). */
    @Volatile var allowed: Boolean = false
    val enabled: Boolean get() = allowed

    fun isServer7(item: MediaItem): Boolean = item.source.equals(SOURCE, ignoreCase = true)
    fun isAdult(item: MediaItem): Boolean = isServer7(item) && "Adult" in item.genres
    private fun pathOf(item: MediaItem): String = item.detailPath.ifBlank { item.id }.removePrefix(ID_PREFIX).trim('/')

    // ---------- Fetching ----------

    private class Cached(val at: Long, val body: String)
    private val pageCache = ConcurrentHashMap<String, Cached>()
    @Volatile private var quietUntil = 0L

    private fun request(url: String) = Request.Builder().url(url).header("User-Agent", MovieBoxDirectClient.CHROME_USER_AGENT)

    private fun fetch(path: String, ttl: Long = 10 * 60_000L): String? {
        if (!enabled) return null
        val old = pageCache[path]
        if (old != null && System.currentTimeMillis() - old.at < ttl) return old.body
        // The site didn't answer a moment ago: the other servers' lists shouldn't wait for it again and again.
        if (System.currentTimeMillis() < quietUntil) return old?.body
        var answered = false
        for (base in addresses) {
            val body = runCatching { http.newCall(request(base + path).build()).execute().use { r -> answered = true; if (r.isSuccessful) r.body?.string() else null } }.getOrNull()
            if (!body.isNullOrBlank()) {
                if (pageCache.size > 80) pageCache.clear()
                pageCache[path] = Cached(System.currentTimeMillis(), body)
                return body
            }
        }
        if (!answered) quietUntil = System.currentTimeMillis() + 45_000L
        return old?.body
    }

    // ---------- Cards ----------

    /** A post in a list; [raw] is its title as the site wrote it ("… Korean Drama Hindi Dubbed"). */
    class Card(val post: Server6Client.Post, val raw: String)

    private val linkRx = Regex("(?i)href\\s*=\\s*[\"'](?:https?://[^/\"']+)?/((?:movies|tvshows)/[^/\"'?#]+)/?[\"']")

    fun cards(html: String): List<Card> {
        // The page's own list; the slider above it and the side bar show the same few titles everywhere.
        val own = html.substringAfter("id=\"archive-content\"", html)
        return Regex("(?is)<article\\b([^>]*)>(.*?)</article>").findAll(own).mapNotNull { m ->
            if (Regex("(?i)featured|w_item").containsMatchIn(m.groupValues[1])) return@mapNotNull null
            val c = m.groupValues[2]
            val path = linkRx.find(c)?.groupValues?.get(1)?.let { it.substringBefore('/').lowercase() + "/" + it.substringAfter('/') } ?: return@mapNotNull null
            if (Regex("(?i)/(page|feed|wp-)").containsMatchIn("/" + path.substringAfter('/'))) return@mapNotNull null
            val img = Regex("(?i)<img\\b[^>]*>").find(c)?.value.orEmpty()
            val raw = Regex("(?is)<(?:h[23]|div\\s+class=\"title\")[^>]*>(.*?)</(?:h[23]|div)>").findAll(c).map { Server6Client.text(it.groupValues[1]) }.firstOrNull { it.isNotBlank() }
                ?: Server6Client.text(Regex("(?i)\\balt\\s*=\\s*[\"']([^\"']+)").find(img)?.groupValues?.get(1).orEmpty()).ifBlank { path.substringAfter('/').replace('-', ' ') }
            val year = (Regex("(?i)class=\"year\"[^>]*>\\s*(\\d{4})").find(c) ?: Regex("(?is)<div\\s+class=\"data\".*?<span>[^<]*?((?:19|20)\\d{2})\\s*</span>").find(c))?.groupValues?.get(1).orEmpty()
            Server6Client.readTitle(path, raw, picture(img), year)?.let { Card(it, raw) }
        }.distinctBy { it.post.path }.toList()
    }

    private fun picture(img: String): String =
        (Regex("(?i)\\bdata-(?:lazy-)?src\\s*=\\s*[\"'](https?://[^\"']+)").find(img) ?: Regex("(?i)\\bsrc\\s*=\\s*[\"'](https?://[^\"']+)").find(img))
            ?.groupValues?.get(1)?.let { Server6Client.text(it) }.orEmpty()

    // ---------- Categories ----------

    /** One of the app's categories: how the site may call its list, what its titles say, and where such titles are from. */
    private enum class Kind(menu: String, title: String, val country: String = "", val word: String = "") {
        ANIME("anime", "anime", "Japan", "anime"),
        KOREAN("korea|k-?drama", "korean?\\b|k-?drama", "South Korea", "korean"),
        CHINESE("chinese|china|c-?drama|mandarin", "chinese|china|c-?drama|mandarin", "China", "chinese"),
        BANGLA("bangla|bengali|kolkata|bangladesh", "bangla|bengali", "", "bangla"),
        BOLLYWOOD("bollywood|hindi-(movie|film)|hindi$", "\\bhindi\\b", "", "hindi"),
        HINDI("hindi|bollywood|dual-?audio", "hindi|dual audio", "", "hindi"),
        ENGLISH("hollywood|english", "\\benglish\\b", "", "english"),
        SOUTH("south(?!.?(korea|africa))|tamil|telugu|malayalam|kannada", "tamil|telugu|malayalam|kannada", "India", "south"),
        TAMIL("tamil", "\\btamil", "India", "tamil"), TELUGU("telugu", "\\btelugu", "India", "telugu"), MALAYALAM("malayalam", "malayalam", "India", "malayalam"),
        JAPANESE("japan", "japanese", "Japan", "japanese"), TURKISH("turk", "turkish", "Turkey", "turkish"),
        SPANISH("spanish|spain", "spanish", "Spain", "spanish"), THAI("\\bthai", "\\bthai", "Thailand", "thai"),
        TRENDING("trending|popular|top-", "(?!)"),
        ADULT("\\b18\\b|18\\+|18-?plus|adult|erotic|ullu|uncut", "18\\s?\\+", "", "18+");
        val menu = Regex("(?i)$menu"); val title = Regex("(?i)$title")
    }

    /** The lists the site's menu links to: path → what it is called there. */
    fun menu(html: String): Map<String, String> =
        Regex("(?is)<a\\b[^>]*href\\s*=\\s*[\"'](?:https?://[^/\"']+)?/((?:genre|genres|category|language|country|network|tag)/[^\"'?#]+?)/?[\"'][^>]*>(.*?)</a>").findAll(html)
            .associate { "/" + it.groupValues[1] + "/" to Server6Client.text(it.groupValues[2]) }

    private fun menuPaths(k: Kind): List<String> = menu(fetch("/", 6 * 3600_000L).orEmpty())
        .filter { (path, name) -> k.menu.containsMatchIn(path.trim('/').substringAfterLast('/')) || k.menu.containsMatchIn(name) }
        // "Bangla Dubbed" isn't a list of Bangla films, nor "Hindi Dubbed" one of Bollywood's.
        .filter { (path, name) -> k != Kind.BOLLYWOOD || !Regex("(?i)dub").containsMatchIn("$path $name") }
        .keys.take(4)

    private val countryOf = ConcurrentHashMap<String, String>()
    private val animeOnes: MutableSet<String> = ConcurrentHashMap.newKeySet()
    /** Posts on the site's 18+ list: kept out of every other list even when their title doesn't say 18+. */
    private val adultOnes: MutableSet<String> = ConcurrentHashMap.newKeySet()

    private fun paged(path: String, page: Int) = when {
        page <= 1 -> path
        path.startsWith("/?") -> "/page/$page/" + path.drop(1)
        else -> "${path}page/$page/"
    }

    private fun raw(path: String, page: Int): List<Card> = cards(fetch(paged(path, page)).orEmpty())

    private fun turns(all: List<List<Card>>): List<Card> =
        (0 until (all.maxOfOrNull { it.size } ?: 0)).flatMap { i -> all.mapNotNull { it.getOrNull(i) } }.distinctBy { it.post.path }

    private suspend fun together(paths: List<String>, page: Int): List<Card> = coroutineScope {
        turns(paths.map { p -> async { raw(p, page) } }.awaitAll())
    }

    private suspend fun learnAdult() { if (adultOnes.isEmpty()) menuPaths(Kind.ADULT).let { l -> together(l, 1) + together(l, 2) }.forEach { adultOnes += it.post.path } }

    private fun clean(l: List<Card>): List<Card> =
        l.filter { !it.post.adult && it.post.path !in adultOnes && CinePulseJsonParser.isSafeText(it.raw) }

    /** The site's own list of a kind; without one, its search and newest posts whose titles say so. */
    private suspend fun of(k: Kind, page: Int): List<Card> {
        val lists = menuPaths(k)
        val found = if (lists.isNotEmpty()) together(lists, page)
            else together(listOfNotNull(k.word.takeIf { it.isNotBlank() }?.let { "/?s=" + URLEncoder.encode(it, "UTF-8") }, "/movies/", "/tvshows/"), page)
                .filter { k.title.containsMatchIn(it.raw) }
        found.forEach { c ->
            if (k.country.isNotBlank()) countryOf[c.post.path] = k.country
            if (k == Kind.ANIME) animeOnes += c.post.path
        }
        return found
    }

    private fun toItem(p: Server6Client.Post, adult: Boolean = false) = MediaItem(
        id = ID_PREFIX + p.path,
        title = p.title,
        posterUrl = p.poster,
        backdropUrl = p.poster,
        mediaType = if (p.isSeries) MediaCategoryType.SERIES else MediaCategoryType.MOVIE,
        source = SOURCE,
        year = p.year,
        languageBadge = p.badge,
        country = countryOf[p.path].orEmpty(),
        detailPath = p.path,
        genres = if (adult || p.adult) listOf("Adult") else if (p.path in animeOnes) listOf("Anime") else emptyList()
    )

    /** Newest posts, films and series in turn. */
    suspend fun home(page: Int = 1): List<MediaItem> = withContext(Dispatchers.IO) {
        learnAdult(); clean(together(listOf("/movies/", "/tvshows/"), page)).map { toItem(it.post) }
    }

    /** The site's titles for each of the app's categories. */
    suspend fun catalog(category: String, page: Int): List<MediaItem> = withContext(Dispatchers.IO) {
        if (!enabled) return@withContext emptyList()
        learnAdult()
        val list = when (category.lowercase()) {
            "tv", "series", "web-series" -> together(listOf("/tvshows/"), page).filter { it.post.isSeries }
            "anime" -> of(Kind.ANIME, page)
            "drama", "kdrama", "korean" -> of(Kind.KOREAN, page)
            "cdrama", "chinese" -> of(Kind.CHINESE, page)
            "bangla", "bengali" -> of(Kind.BANGLA, page)
            "bollywood" -> of(Kind.BOLLYWOOD, page).filter { it.post.dub.isBlank() && '+' !in it.post.badge && it.post.badge != "Dual Audio" }
            "hindi" -> of(Kind.HINDI, page)
            "hollywood", "english" -> of(Kind.ENGLISH, page)
            "south", "south-indian" -> of(Kind.SOUTH, page)
            "tamil" -> of(Kind.TAMIL, page)
            "telugu" -> of(Kind.TELUGU, page)
            "malayalam" -> of(Kind.MALAYALAM, page)
            "japanese" -> of(Kind.JAPANESE, page)
            "turkish" -> of(Kind.TURKISH, page)
            "spanish" -> of(Kind.SPANISH, page)
            "thai" -> of(Kind.THAI, page)
            "trending" -> of(Kind.TRENDING, page)
            else -> together(listOf("/movies/"), page).filter { !it.post.isSeries }
        }
        clean(list).map { toItem(it.post) }
    }

    /** One page of the site's 18+ posts, for the PIN-locked 18+ Zone only. */
    suspend fun adult(page: Int): List<MediaItem> = withContext(Dispatchers.IO) {
        if (enabled) of(Kind.ADULT, page).onEach { adultOnes += it.post.path }.map { toItem(it.post, adult = true) } else emptyList()
    }

    private fun found(query: String): List<Card> {
        val q = Server6Client.words(query)
        return if (query.isBlank()) emptyList() else cards(fetch("/?s=" + URLEncoder.encode(query.trim(), "UTF-8"), 5 * 60_000L).orEmpty())
            .filter { c -> q.isEmpty() || Server6Client.words(c.post.name).let { n -> q.any { it in n } } }
    }

    suspend fun search(query: String): List<MediaItem> = withContext(Dispatchers.IO) { clean(found(query)).map { toItem(it.post) } }

    /** Search among the site's 18+ posts (18+ Zone only). */
    suspend fun searchAdult(query: String): List<MediaItem> = withContext(Dispatchers.IO) {
        found(query).filter { it.post.adult || it.post.path in adultOnes }.map { toItem(it.post, adult = true) }
    }

    // ---------- A title ----------

    /** One row of a post's table of files. */
    class Row(val link: String, val quality: String, val language: String, val size: String, val season: Int?, val episodes: IntRange?)

    class Page(val post: Server6Client.Post, val story: String, val genres: List<String>, val rows: List<Row>)

    private val rowLink = Regex("(?i)href\\s*=\\s*[\"'](https?://[^\"'\\s<>]+(?:/links/[A-Za-z0-9_-]+/?|flinkbd\\.[a-z]+/[^\"'\\s<>]+))[\"']")
    private val qualityRx = Regex("(?i)\\b(2160p|4k|1440p|2k|1080p|720p|480p|360p)\\b")

    private fun qualityIn(s: String): String = qualityRx.find(s)?.value?.lowercase()?.let { if (it == "4k") "2160p" else if (it == "2k") "1440p" else it }.orEmpty()
        .let { if (it.isNotBlank() && Regex("(?i)hevc|x265|10\\s?-?bit").containsMatchIn(s)) "$it HEVC" else it }

    fun readPage(path: String, html: String): Page? {
        val raw = Regex("(?is)<h1[^>]*>(.*?)</h1>").find(html)?.groupValues?.get(1)?.let { Server6Client.text(it) } ?: return null
        if (raw.isBlank() || Regex("(?i)page not found|nothing found|error 404").containsMatchIn(raw)) return null
        val body = html.substringAfter("id=\"single\"", html)
        val poster = Regex("(?is)<div\\s+class=\"poster\"[^>]*>.*?(<img\\b[^>]*>)").find(body)?.groupValues?.get(1)?.let(::picture).orEmpty()
        val year = Regex("(?i)itemprop=[\"']dateCreated[\"'][^>]*>[^<]*?(\\d{4})").find(body)?.groupValues?.get(1).orEmpty()
        val post = Server6Client.readTitle(path, raw, poster, year) ?: return null
        val genres = Regex("(?is)<div\\s+class=\"sgeneros\"[^>]*>(.*?)</div>").find(body)?.groupValues?.get(1)
            ?.let { g -> Regex("(?is)<a[^>]*>(.*?)</a>").findAll(g).map { Server6Client.text(it.groupValues[1]) }.toList() }.orEmpty()
        val about = (Regex("(?is)itemprop=[\"']description[\"'][^>]*>(.*?)</div>").find(body) ?: Regex("(?is)class=[\"'][^\"']*wp-content[^\"']*[\"'][^>]*>(.*?)</div>").find(body))
            ?.groupValues?.get(1).orEmpty().replace(Regex("(?is)<(style|script)\\b.*?</\\1>"), " ")
        val story = (Regex("(?is)<p[^>]*>(.*?)</p>").findAll(about).map { it.groupValues[1] }.toList().ifEmpty { listOf(about) })
            .map { Server6Client.text(it) }.filter { it.length > 60 && "http" !in it && !Regex("(?i)telegram|download|join us").containsMatchIn(it) }
            .maxByOrNull { it.length }.orEmpty().take(900)
        val rows = Regex("(?is)<tr\\b[^>]*>(.*?)</tr>").findAll(body).mapNotNull { tr ->
            val cell = tr.groupValues[1]
            val link = rowLink.find(cell)?.groupValues?.get(1)?.let { Server6Client.text(it) } ?: return@mapNotNull null
            fun cls(n: String) = Regex("(?is)class=[\"']$n[\"'][^>]*>(.*?)<").find(cell)?.groupValues?.get(1)?.let { Server6Client.text(it) }.orEmpty()
            val words = Server6Client.text(cell)
            Row(link, qualityIn(words), Server2Client.languageOf(cls("lan").ifBlank { words }).ifBlank { cls("lan").trim('|', '(', ')', ' ') },
                Regex("(?i)\\b\\d+(?:\\.\\d+)?\\s*(?:GB|MB)\\b").find(cls("siz").ifBlank { words })?.value.orEmpty(),
                Regex("(?i)\\b(?:s|season\\s*)0*(\\d{1,2})(?=\\b|e)").find(words)?.groupValues?.get(1)?.toIntOrNull(), Server6Client.episodesIn(words))
        }.toList().ifEmpty {
            rowLink.findAll(body).map { Row(Server6Client.text(it.groupValues[1]), "", "", "", null, null) }.toList()
        }.distinctBy { it.link }
        return Page(post, story, genres, rows)
    }

    /** True when the title's own page was read (so "no files" means it has none). */
    fun wasRead(item: MediaItem): Boolean = page(pathOf(item)) != null
    private fun page(path: String): Page? = fetch("/$path/")?.let { readPage(path, it) }

    // ---------- From a row to its file ----------

    /** A video file: its address, what its page calls it, its size and type. */
    class Found(val url: String, val name: String, val size: String, val type: String)
    private class Kept(val at: Long, val found: Found)
    private val files = ConcurrentHashMap<String, Kept>()

    private val videoName = Regex("(?i)\\.(mkv|mp4|webm|m4v)$")
    private val notVideo = Regex("(?i)\\.(zip|rar|7z|tar|gz|html?|php|apk|exe|m3u8)$")

    /** False for archives, pages and playlists: only a real video file is offered. */
    fun isVideo(url: String, type: String = ""): Boolean {
        val u = url.toHttpUrlOrNull() ?: return false
        return u.scheme == "https" && !notVideo.containsMatchIn(u.encodedPath) && !Regex("(?i)text/|zip|x-rar|mpegurl|json|image/").containsMatchIn(type)
    }

    /** What a file's page says: the id its own button asks for, the file's name, size and type. */
    class FilePage(val driveId: String, val name: String, val size: String, val type: String)

    fun readFilePage(html: String): FilePage? {
        val id = (Regex("(?i)data-drive-id\\s*=\\s*[\"']([^\"']+)").find(html) ?: Regex("(?i)driveId\\s*=\\s*[\"']([^\"']+)").find(html))?.groupValues?.get(1) ?: return null
        fun info(n: String) = Regex("(?is)class=\"info-item[^\"]*\"[^>]*>\\s*(?:<[^>]+>\\s*)*$n:\\s*(?:<[^>]+>\\s*)*([^<]+)<").find(html)?.groupValues?.get(1)?.trim().orEmpty()
        return FilePage(id, Regex("(?is)<h1[^>]*class=[\"'][^\"']*movie-title[^\"']*[\"'][^>]*>(.*?)</h1>").find(html)?.groupValues?.get(1)?.let { Server6Client.text(it) }.orEmpty(), info("Size"), info("Type"))
    }

    private fun find(link: String): Found? {
        files[link]?.takeIf { System.currentTimeMillis() - it.at < 25 * 60_000L }?.let { return it.found }
        return runCatching { look(link) }.getOrNull()?.also { files[link] = Kept(System.currentTimeMillis(), it) }
    }

    private fun look(link: String): Found? {
        var at = link.toHttpUrlOrNull() ?: return null
        val mine = addresses.mapNotNull { it.toHttpUrlOrNull()?.host }
        // The site's own short links say where the file's page is.
        for (hop in 0 until 4) {
            if (FILE_SITE in at.host || videoName.containsMatchIn(at.encodedPath) || at.host.endsWith(".r2.dev")) break
            if (at.host !in mine && "fmxbd." !in at.host) return null
            at = stepping.newCall(request(at.toString()).build()).execute().use { r ->
                // On a second network the step may already have been taken.
                r.header("Location")?.let { at.resolve(it) } ?: r.request.url.takeIf { it != at }
            } ?: return null
        }
        if (FILE_SITE !in at.host) return checked(at.toString(), "", "", "")
        if ("direct-download" in at.encodedPath) return at.queryParameter("url")?.let { checked(it, at.queryParameter("title").orEmpty(), "", "") }
        val page = http.newCall(request(at.toString()).build()).execute().use { r -> if (r.isSuccessful) r.body?.string() else null }?.let(::readFilePage) ?: return null
        if (page.type.isNotBlank() && !Regex("(?i)video/|octet-stream|matroska|mp4|mkv|webm").containsMatchIn(page.type)) return null
        val ask = request("${at.scheme}://${at.host}/api_r2.php").post(FormBody.Builder().add("drive_id", page.driveId).build()).build()
        val url = http.newCall(ask).execute().use { r -> if (r.isSuccessful) r.body?.string() else null }
            ?.let { runCatching { JSONObject(it).optString("url") }.getOrNull() }?.trim().orEmpty()
        return checked(url, page.name, page.size, page.type)
    }

    /** The file itself is asked for its first byte: it must be a video that can be played from the middle. */
    private fun checked(url: String, name: String, size: String, type: String): Found? {
        if (!isVideo(url, type)) return null
        val answer = runCatching {
            http.newCall(request(url).header("Range", "bytes=0-0").build()).execute().use { r ->
                Triple(r.code, r.header("Content-Type").orEmpty(), r.header("Content-Range").orEmpty().substringAfterLast('/', "").toLongOrNull() ?: 0L)
            }
        }.getOrNull() ?: return Found(url, name, size, type) // Too slow to say: let the player try.
        if (answer.first !in 200..299 || !isVideo(url, answer.second)) return null
        return Found(url, name, if (answer.third > 0) answer.third.toString() else size, answer.second.ifBlank { type })
    }

    // ---------- Links ----------

    private fun formatOf(f: Found): String {
        val ext = (videoName.find(f.url.substringBefore('?')) ?: videoName.find(f.name))?.groupValues?.get(1)?.uppercase()
        return ext ?: if ("mp4" in f.type) "MP4" else if ("webm" in f.type) "WEBM" else "MKV"
    }

    /** Only this title's (and season's) files: one named after something else is left out. A name that is just a code says nothing. */
    fun rightFiles(post: Server6Client.Post, files: List<Server6Client.VideoFile>, season: Int): List<Server6Client.VideoFile> {
        val named = Server6Client.ofTitle(post, files)
        return files.filter { f ->
            val says = Server6Client.words(f.name.replace(videoName, "")).any { w -> w.length >= 3 && w.all { it in 'a'..'z' } && w !in plain }
            val se = Regex("(?i)\\bs(?:eason)?[ ._-]*0*(\\d{1,2})(?=\\D|$)").find(f.name)?.groupValues?.get(1)?.toIntOrNull()
            (f in named || !says || post.name.none { it in 'a'..'z' || it in 'A'..'Z' }) && (season <= 0 || se == null || se == season)
        }
    }
    private val plain = setOf("file", "video", "movie", "web", "webrip", "bluray", "hdrip", "hindi", "bangla", "english", "dual", "audio", "hevc", "aac", "season", "episode", "complete")

    private fun seasonOf(p: Page, r: Row) = r.season ?: p.post.season

    private suspend fun linksOf(page: Page, season: Int, episode: Int): List<StreamOption> = coroutineScope {
        val post = page.post
        val rows = page.rows.filter { episode <= 0 || seasonOf(page, it) == season && (it.episodes == null || episode in it.episodes) }
        // An episode's own file before a season's.
            .let { l -> l.filter { it.episodes != null && it.episodes.first == it.episodes.last }.ifEmpty { l } }.take(12)
        if (rows.isEmpty()) return@coroutineScope emptyList()
        val times = async { if (episode > 0) withTimeoutOrNull(4_000L) { EpisodeTimes.of(post.name, season, post.year) }.orEmpty() else emptyList() }
        val got = rows.map { r -> async { find(r.link)?.let { r to it } } }.awaitAll().filterNotNull().distinctBy { it.second.url }
        val videos = got.map { (r, f) -> Server6Client.VideoFile(qualityIn(f.name).ifBlank { r.quality }.ifBlank { qualityIn(Server6Client.VideoFile("", f.url).name) }.ifBlank { "HD" }, f.url, f.name) }
        val right = rightFiles(post, videos, if (episode > 0) season else 0)
        if (right.isEmpty()) return@coroutineScope emptyList()
        val byUrl = got.associateBy { it.second.url }
        fun option(v: Server6Client.VideoFile, url: String, pack: String): StreamOption {
            val (row, f) = byUrl.getValue(v.url)
            return StreamOption(
                id = "s7_${post.path}_${videos.indexOf(v)}",
                label = (if (pack.isBlank()) "" else "$pack ") + v.quality + " • Server 7",
                quality = v.quality,
                url = url,
                format = formatOf(f),
                sizeText = f.size.ifBlank { row.size },
                audioLanguage = post.dub.ifBlank { row.language }.ifBlank { post.badge },
                headers = mapOf("User-Agent" to MovieBoxDirectClient.CHROME_USER_AGENT)
            )
        }
        if (episode <= 0) return@coroutineScope right.map { option(it, it.url, "") }
        // Files that hold the same episodes are cut together.
        right.groupBy { byUrl.getValue(it.url).first.episodes ?: Server6Client.episodesIn(it.name) }.flatMap { (told, group) ->
            Server6Client.cut(group, told, post.episodes, told != null && told.first == told.last, times.await(), episode).map { option(it.file, it.url, it.pack) }
        }.sortedByDescending { QualityPlan.valueOf(it.quality) }
    }

    /** Every season of a show, from this post's rows and the show's other posts: season → path. */
    private fun seasonsOf(p: Page): Map<Int, String> {
        val out = sortedMapOf<Int, String>()
        p.rows.map { seasonOf(p, it) }.distinct().forEach { out[it] = p.post.path }
        val key = TitleVersions.key(p.post.name)
        found(p.post.name).map { it.post }.filter { it.isSeries && it.dub == p.post.dub && it.adult == p.post.adult && TitleVersions.key(it.name) == key }
            .forEach { out.putIfAbsent(it.season, it.path) }
        return out
    }

    private suspend fun episodesOf(page: Page, season: Int): Int {
        val told = (page.rows.filter { seasonOf(page, it) == season }.mapNotNull { it.episodes?.last } + listOfNotNull(page.post.episodes?.last)).maxOrNull()
        return told ?: withTimeoutOrNull(5_000L) { EpisodeTimes.of(page.post.name, season, page.post.year).size }?.takeIf { it > 0 } ?: 1
    }

    private val realGenre = Regex("(?i)^(action|adventure|animation|anime|biography|comedy|crime|documentary|drama|family|fantasy|history|horror|music|mystery|reality|romance|sci-?fi|science fiction|sports?|thriller|war|western)$")

    /** The title's page. Its files aren't looked up here (each takes a few steps): [streams] does that. */
    suspend fun mediaDetail(item: MediaItem): MediaDetail? = withContext(Dispatchers.IO) {
        val page = page(pathOf(item)) ?: return@withContext null
        val p = page.post
        val adult = p.adult || "Adult" in item.genres || p.path in adultOnes || page.genres.any { Regex("(?i)18|adult|erotic|ullu").containsMatchIn(it) }
        if (adult) adultOnes += p.path
        val fixed = item.copy(
            title = item.title.ifBlank { p.title },
            posterUrl = item.posterUrl.ifBlank { p.poster },
            backdropUrl = item.backdropUrl.ifBlank { p.poster },
            year = item.year.ifBlank { p.year },
            description = page.story.ifBlank { item.description },
            genres = if (adult) listOf("Adult") else page.genres.filter(realGenre::matches).ifEmpty { item.genres },
            languageBadge = item.languageBadge.ifBlank { p.badge },
            mediaType = if (p.isSeries) MediaCategoryType.SERIES else MediaCategoryType.MOVIE
        )
        val audio = listOfNotNull(p.dub.ifBlank { p.badge }.takeIf { it.isNotBlank() })
        if (!p.isSeries) return@withContext MediaDetail(item = fixed, synopsis = fixed.description, audioLanguages = audio)
        val seasons = coroutineScope {
            seasonsOf(page).map { (se, path) ->
                async {
                    val sp = if (path == p.path) page else page(path)
                    if (sp == null || sp.rows.isEmpty()) null
                    else SeasonInfo(seasonNumber = se, title = "Season $se", episodes = (1..episodesOf(sp, se)).map { EpisodeInfo(season = se, episode = it, title = "Episode $it") })
                }
            }.awaitAll().filterNotNull()
        }
        MediaDetail(item = fixed, synopsis = fixed.description, seasonCount = seasons.size, seasons = seasons, audioLanguages = audio)
    }

    /** Links of the movie, or of one episode. */
    suspend fun streams(item: MediaItem, season: Int, episode: Int): List<StreamOption> = withContext(Dispatchers.IO) {
        val first = page(pathOf(item)) ?: return@withContext emptyList()
        if (!first.post.isSeries) return@withContext linksOf(first, 0, 0)
        val se = season.coerceAtLeast(1)
        val page = if (first.rows.any { seasonOf(first, it) == se }) first
            else seasonsOf(first)[se]?.let(::page) ?: return@withContext emptyList()
        linksOf(page, se, episode.coerceAtLeast(1))
    }
}
