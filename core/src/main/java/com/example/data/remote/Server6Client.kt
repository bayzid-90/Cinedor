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
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * "Server 6": the FilmSoo site. What is read is the site's own public pages:
 *  - Lists: /movies/, /trending/ and /genre/<name>/ (with page/N/), search: /?s=…
 *  - Title: /movies/<slug>/ or /tvshows/<slug>/, with its own player page(s); a player page names the
 *    480p / 720p / 1080p files it plays. The same files are for watching and for saving.
 *
 * A series post is one season. Some give a file per episode, some a file per few episodes, most one
 * file for the whole season: then an episode is its part of that file ([FilePart]).
 * 18+ posts go only to the PIN-locked 18+ Zone.
 *
 * Items use source = [SOURCE], id = "s6:<movies|tvshows>/<slug>", detailPath = "<movies|tvshows>/<slug>".
 */
object Server6Client {
    const val SOURCE = "filmsoo"
    private const val ID_PREFIX = "s6:"
    const val DEFAULT_URL = "https://filmsoo.vip"

    private val http = OkHttpClient.Builder().dns(SmartDns).addInterceptor(MultiNet)
        .connectionPool(HttpPools.register(okhttp3.ConnectionPool()))
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    /** Addresses to try (comma / space / new line separated). Empty = the built-in one. */
    @Volatile var baseUrl: String = DEFAULT_URL
        set(v) {
            addresses = v.split(',', ' ', '\n', ';').map { it.trim().trimEnd('/') }.filter { it.startsWith("https://") }.ifEmpty { listOf(DEFAULT_URL) }
            field = addresses.first()
        }
    @Volatile private var addresses: List<String> = listOf(DEFAULT_URL)

    /** Off unless the Admin panel turns it on ("serversOn" › "server6" in the app config). */
    @Volatile var allowed: Boolean = false
    val enabled: Boolean get() = allowed

    fun isServer6(item: MediaItem): Boolean = item.source.equals(SOURCE, ignoreCase = true)
    private fun pathOf(item: MediaItem): String = item.detailPath.ifBlank { item.id }.removePrefix(ID_PREFIX).trim('/')
    fun isAdult(item: MediaItem): Boolean = isServer6(item) && "Adult" in item.genres

    // ---------- Fetching ----------

    private class Cached(val at: Long, val body: String)
    private val pageCache = ConcurrentHashMap<String, Cached>()

    private fun fetch(path: String, ttl: Long = 10 * 60_000L): String? {
        if (!enabled) return null
        val old = pageCache[path]
        if (old != null && System.currentTimeMillis() - old.at < ttl) return old.body
        for (base in addresses) {
            val req = Request.Builder().url(base + path).header("User-Agent", MovieBoxDirectClient.CHROME_USER_AGENT).build()
            val body = runCatching { http.newCall(req).execute().use { r -> if (r.isSuccessful) r.body?.string() else null } }.getOrNull()
            if (!body.isNullOrBlank()) {
                if (pageCache.size > 80) pageCache.clear()
                pageCache[path] = Cached(System.currentTimeMillis(), body)
                return body
            }
        }
        return old?.body
    }

    /** A few KB of a file, from [from]. */
    private fun bytes(url: String, from: Long, size: Int): ByteArray? = runCatching {
        val req = Request.Builder().url(FilePart.whole(url)).header("User-Agent", MovieBoxDirectClient.CHROME_USER_AGENT)
            .header("Range", "bytes=$from-${from + size - 1}").build()
        http.newCall(req).execute().use { r ->
            // 206 only: a host that sends the whole file can't be played from the middle either.
            if (r.code != 206) null else r.body?.source()?.let { s -> s.request(size.toLong()); s.buffer.readByteArray(minOf(size.toLong(), s.buffer.size)) }
        }
    }.getOrNull()

    // ---------- Reading a post ----------

    private val entity = Regex("&(#x?[0-9a-fA-F]+|amp|quot|apos|lt|gt|nbsp);")
    fun text(html: String): String = entity.replace(html.replace(Regex("<[^>]+>"), " ")) { m ->
        when (val e = m.groupValues[1]) {
            "amp" -> "&"; "quot" -> "\""; "apos" -> "'"; "lt" -> "<"; "gt" -> ">"; "nbsp" -> " "
            else -> (if (e[1] == 'x' || e[1] == 'X') e.drop(2).toIntOrNull(16) else e.drop(1).toIntOrNull())?.let { runCatching { String(Character.toChars(it)) }.getOrNull() } ?: " "
        }
    }.replace(Regex("\\s+"), " ").trim()

    private val seasonRx = Regex("(?i)\\b(?:se[a-z]{2,4}n[\\s-]*|s)0*(\\d{1,2})(?=\\D|$)")
    private val epsRx = Regex("(?i)(?:\\bs\\d{1,2}[\\s._-]*\\[?\\s*|\\b|\\[)(?:episodes?|epi|ep|e)[\\s._-]*0*(\\d{1,3})(?:\\s*(?:-|–|to|~)\\s*(?:e|ep)?0*(\\d{1,3}))?")
    private val nameEnd = Regex("(?i)\\s*[\\[(]?(\\b(19|20)\\d{2}\\)|\\bs\\d{1,2}(?=\\b|e)|\\bse[a-z]{2,4}n\\s*\\d|\\b\\d{3,4}p\\b|\\bweb[ .-]?(dl|rip)|\\bblu-?ray|\\bhd(rip|ts|tc|cam)|\\bcam-?rip|\\bdual audio|\\bmulti audio|\\b(hindi|bangla|bengali|tamil|telugu|english|korean) dubbed|\\bcomplete\\b)")
    private val adultMark = Regex("(?i)\\[?\\b18\\s?\\+\\]?|\\b(ullu|hitprime|funtyy|kooku|primeplay|atrangii|voovi|hotx|neonx|moodx|navarasa|addatimes originals)\\b")

    class Post(
        val path: String, val name: String, val season: Int, val year: String, val dub: String, val badge: String,
        val isSeries: Boolean, val poster: String, val adult: Boolean, val addedAt: Long, val episodes: IntRange?
    ) {
        /** Seasons are written the way the other servers write them, so that they fold into one poster. */
        val title: String get() = name + (if (isSeries) " S%02d".format(java.util.Locale.US, season) else "") + if (dub.isNotBlank()) " [$dub]" else ""
    }

    fun readTitle(path: String, raw: String, poster: String = "", yearHint: String = "", addedAt: Long = 0L): Post? {
        val adult = adultMark.containsMatchIn(raw)
        val t = raw.replace(Regex("(?i)\\[?\\b18\\s?\\+\\]?"), " ").replace(Regex("\\s+"), " ").trim()
        val year = Regex("\\((19\\d{2}|20\\d{2})\\)").find(t)?.groupValues?.get(1) ?: yearHint
        // "Siccin 4 / Sijjin 4": two spellings of one name, the first is used.
        val name = (nameEnd.find(t)?.takeIf { it.range.first > 0 }?.let { t.substring(0, it.range.first) } ?: t)
            .substringBefore(" / ").substringBefore(" aka ").substringBefore(" AKA ").trim(' ', '-', '–', ':', '|', '(', '[')
        if (name.isBlank()) return null
        val rest = t.drop(name.length)
        val isSeries = path.startsWith("tvshows/") || seasonRx.containsMatchIn(rest) || Regex("(?i)\\bs\\d{1,2}e").containsMatchIn(rest)
        val season = if (!isSeries) 0 else (Regex("(?i)\\bs0*(\\d{1,2})(?=\\b|e)").find(rest) ?: seasonRx.find(rest))?.groupValues?.get(1)?.toIntOrNull() ?: 1
        val badge = Server2Client.languageOf(rest)
        val dubbed = Regex("(?i)dubb|unofficial").containsMatchIn(rest)
        val dub = badge.takeIf { dubbed && it.isNotBlank() && '+' !in it && it != "Dual Audio" && it != "Dubbed" }.orEmpty()
        return Post(path, name, season, year, dub, badge, isSeries, bigger(poster), adult, addedAt, if (isSeries) episodesIn(rest) else null)
    }

    /** "S01E01-10" / "[Epi 01-140]" / "S01E05" → 1..10, 1..140, 5..5; null when a name doesn't say. */
    fun episodesIn(name: String): IntRange? = epsRx.find(name)?.let { m ->
        val a = m.groupValues[1].toInt(); val b = m.groupValues[2].toIntOrNull()
        // "S01E01-720 Hindi 720p": that is the picture size, not episode 720.
        if (b != null && (b < a || b in setOf(360, 480, 720))) a..a else a..(b ?: a)
    }

    private fun bigger(poster: String): String = poster
        .replace("/t/p/original/", "/t/p/w500/")
        .replace(Regex("-150x150(?=\\.\\w+$)"), "")

    /** What a page of the site says about where its titles come from (used to sort them into the app's categories). */
    private val countryOf = ConcurrentHashMap<String, String>()

    private fun toItem(p: Post) = MediaItem(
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
        genres = if (p.adult) listOf("Adult") else emptyList(),
        addedAt = p.addedAt
    )

    private val linkRx = Regex("href=\"https?://[^/\"]+/((?:movies|tvshows)/[^/\"?#]+)/?\"")
    private val agoRx = Regex("(\\d+)\\s*(second|minute|min|hour|day|week|month|year)s?\\s+ago")

    /** "47 minutes ago" → the time it was put up. */
    fun added(card: String, now: Long = System.currentTimeMillis()): Long {
        val m = agoRx.find(card) ?: return 0L
        val unit = when (m.groupValues[2]) { "second" -> 1_000L; "minute", "min" -> 60_000L; "hour" -> 3_600_000L; "day" -> 86_400_000L; "week" -> 604_800_000L; "month" -> 2_592_000_000L; else -> 31_536_000_000L }
        return now - m.groupValues[1].toLong() * unit
    }

    fun cards(html: String, now: Long = System.currentTimeMillis()): List<Post> =
        html.split("<article").drop(1).mapNotNull { part ->
            val c = part.substringBefore("</article>")
            val path = linkRx.find(c)?.groupValues?.get(1) ?: return@mapNotNull null
            val img = Regex("<img[^>]*>").find(c)?.value.orEmpty()
            val title = Regex("(?s)<(?:h3|div class=\"title\")[^>]*>(.*?)</(?:h3|div)>").findAll(c).map { text(it.groupValues[1]) }.firstOrNull { it.isNotBlank() }
                ?: text(Regex("alt=\"([^\"]*)\"").find(img)?.groupValues?.get(1).orEmpty())
            val poster = Regex("(?:data-src|src)=\"(https?://[^\"]+)\"").find(img)?.groupValues?.get(1).orEmpty()
            val year = Regex("<span class=\"year\">(\\d{4})").find(c)?.groupValues?.get(1).orEmpty()
            readTitle(path, title, text(poster), year, added(c, now))
        }.distinctBy { it.path }

    // ---------- Lists ----------

    private fun paged(path: String, page: Int) = if (page <= 1) path else "${path}page/$page/"

    private fun list(path: String, page: Int, country: String = "", adult: Boolean = false): List<Post> {
        val html = fetch(paged(path, page)) ?: return emptyList()
        // Every page also shows the same few "featured" titles, whatever the category: only its own list says when a post was put up.
        return cards(html).filter { p -> p.addedAt > 0 }.filter { if (adult) true else !it.adult && CinePulseJsonParser.isSafeText(it.name) }
            .onEach { if (country.isNotBlank()) countryOf[it.path] = country }
    }

    private suspend fun lists(page: Int, vararg paths: String, country: String = ""): List<Post> = coroutineScope {
        paths.map { p -> async { list(p, page, country) } }.awaitAll().let { all ->
            (0 until (all.maxOfOrNull { it.size } ?: 0)).flatMap { i -> all.mapNotNull { it.getOrNull(i) } }.distinctBy { it.path }
        }
    }

    /** Newest posts first (films and series together). */
    suspend fun home(page: Int = 1): List<MediaItem> = withContext(Dispatchers.IO) {
        lists(page, "/movies/", "/genre/tv-shows/").sortedByDescending { it.addedAt }.map(::toItem)
    }

    /** The site's list for each of the app's categories. */
    suspend fun catalog(category: String, page: Int): List<MediaItem> = withContext(Dispatchers.IO) {
        fun own(l: List<Post>) = l.filter { it.dub.isBlank() && '+' !in it.badge && it.badge != "Dual Audio" }
        when (category.lowercase()) {
            "tv", "series", "web-series" -> lists(page, "/genre/tv-shows/").filter { it.isSeries }
            // Its "Animation" list also holds Hollywood cartoons (and some films by mistake): only the Japanese ones are anime.
            "anime" -> lists(1, "/genre/japanese/", country = "Japan").let { lists(page * 2 - 1, "/genre/animation/") + lists(page * 2, "/genre/animation/") }.distinctBy { it.path }.filter { Regex("(?i)japan|anime").containsMatchIn(it.badge + " " + countryOf[it.path].orEmpty()) }
            "drama", "kdrama", "korean" -> lists(page, "/genre/korean/", country = "South Korea")
            "bangla", "bengali" -> lists(page, "/genre/bangla/")
            "bollywood" -> own(lists(page, "/genre/hindi/"))
            "hindi" -> lists(page, "/genre/hindi/")
            "hollywood", "english" -> lists(page, "/genre/english-hollywood/")
            // (Its own "south-indian" list holds Bengali films.)
            "south", "south-indian" -> lists(page, "/genre/tamil/", "/genre/telugu/", "/genre/malayalam/", country = "India")
            "tamil" -> lists(page, "/genre/tamil/", country = "India")
            "telugu" -> lists(page, "/genre/telugu/", "/genre/telgu/", country = "India")
            "malayalam" -> lists(page, "/genre/malayalam/", country = "India")
            "chinese", "cdrama" -> lists(page, "/genre/chinese/", country = "China")
            "japanese" -> lists(page, "/genre/japanese/", country = "Japan")
            "turkish" -> lists(page, "/genre/turkish/", country = "Turkey")
            "spanish" -> lists(page, "/genre/spanish/", country = "Spain")
            "thai" -> lists(page, "/genre/thailend/", country = "Thailand")
            "trending" -> lists(page, "/trending/")
            else -> lists(page, "/movies/").filter { !it.isSeries }
        }.map { toItem(it).let { m -> if (category.equals("anime", true)) m.copy(genres = listOf("Anime")) else m } }
    }

    /** One page of the site's 18+ posts, for the PIN-locked 18+ Zone only. */
    suspend fun adult(page: Int): List<MediaItem> = withContext(Dispatchers.IO) {
        list("/genre/18-adult/", page, adult = true).map { toItem(it).copy(genres = listOf("Adult")) }
    }

    private fun found(query: String): List<Post> =
        if (query.isBlank()) emptyList() else cards(fetch("/?s=" + URLEncoder.encode(query.trim(), "UTF-8"), 5 * 60_000L).orEmpty())
            // The page also carries the site's featured titles, whatever was searched.
            .filter { p -> words(query).let { q -> q.isEmpty() || words(p.name).let { n -> q.any { it in n } } } }

    suspend fun search(query: String): List<MediaItem> = withContext(Dispatchers.IO) {
        found(query).filter { !it.adult && CinePulseJsonParser.isSafeText(it.name) }.map(::toItem)
    }

    /** Search among the site's 18+ posts (18+ Zone only). */
    suspend fun searchAdult(query: String): List<MediaItem> = withContext(Dispatchers.IO) { found(query).filter { it.adult }.map(::toItem) }

    // ---------- A title ----------

    /** A player page: the episodes its files hold (null = the page doesn't say). */
    class Player(val query: String, val episodes: IntRange?)

    class Page(val post: Post, val story: String, val genres: List<String>, val players: List<Player>)

    fun readPage(path: String, html: String): Page? {
        val raw = Regex("(?s)<h1[^>]*>(.*?)</h1>").find(html)?.groupValues?.get(1)?.let(::text) ?: return null
        if (raw.isBlank() || raw.equals("Page not found", true)) return null
        val body = html.substringAfter("<div id=\"single\"", html)
        val genres = Regex("(?s)<div class=\"sgeneros\">(.*?)</div>").find(body)?.groupValues?.get(1)
            ?.let { g -> Regex("(?s)<a[^>]*>(.*?)</a>").findAll(g).map { text(it.groupValues[1]) }.toList() }.orEmpty()
        val poster = Regex("(?s)<div class=\"poster\">.*?(?:data-src|src)=\"(https?://[^\"]+)\"").find(body)?.groupValues?.get(1).orEmpty()
        val post = readTitle(path, raw, text(poster)) ?: return null
        val story = Regex("(?s)<p[^>]*>(.*?)</p>").findAll(body.substringAfter("class=\"wp-content\"", "").substringBefore("<div class=\"dt_"))
            .map { text(it.groupValues[1]) }.filter { it.length > 60 && "http" !in it && !Regex("(?i)telegram|download|join us|প্রতিদিন|নতুন মুভি").containsMatchIn(it) }
            .maxByOrNull { it.length }.orEmpty()
        // A button per episode (or per few episodes) …
        val base = Regex("data-base=\"[^\"]*\\?(dldokan_play=\\d+)").find(body)?.groupValues?.get(1)
        val tabs = if (base == null) emptyList() else Regex("(?s)<button[^>]*data-ep=\"(\\d+)\"[^>]*>(.*?)</button>").findAll(body).mapNotNull { m ->
            val label = Regex("(\\d{1,3})(?:\\s*[-–]\\s*(\\d{1,3}))?").find(text(m.groupValues[2]))
            val n = m.groupValues[1].toInt() % 10_000
            val from = label?.groupValues?.get(1)?.toInt() ?: n
            Player("$base&ep=${m.groupValues[1]}", from..maxOf(from, label?.groupValues?.get(2)?.toIntOrNull() ?: from))
        }.toList()
        // … or one player for the film / the season.
        val players = tabs.ifEmpty {
            Regex("\\?(dldokan_play=[^\"'\\s<>]+)").findAll(body).map { text(it.groupValues[1]) }.take(1).map { Player(it, null) }.toList()
        }
        return Page(post, story, genres, players)
    }

    /** True when the title's own page was read (so "no files" means it has none). */
    fun wasRead(item: MediaItem): Boolean = page(pathOf(item)) != null
    private fun page(path: String): Page? = fetch("/$path/")?.let { readPage(path, it) }

    class VideoFile(val quality: String, val url: String, title: String = "") {
        val name: String = if (title.isNotBlank()) title else runCatching { URLDecoder.decode(url.substringAfterLast('/').substringBefore('?').replace("+", "%2B"), "UTF-8") }.getOrDefault(url)
    }

    fun readFiles(html: String): List<VideoFile> {
        val json = html.substringAfter("window.__HLS_SOURCES=", "").trimStart()
        val a = runCatching { JSONArray(json) }.getOrNull() ?: return emptyList()
        return (0 until a.length()).mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            VideoFile(o.optString("q").ifBlank { "HD" }, o.optString("url")).takeIf { it.url.startsWith("https://") }
        }.distinctBy { it.url }
    }

    fun words(s: String): Set<String> =
        s.lowercase().replace(Regex("['’`]"), "").split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotBlank() && it !in setOf("the", "a", "an", "of", "and") }.toSet()

    /** The site sometimes links another title's file by mistake: a file named after something else is dropped. */
    fun ofTitle(post: Post, files: List<VideoFile>): List<VideoFile> {
        val want = words(post.name)
        if (want.isEmpty()) return files
        return files.filter { f ->
            val has = words(f.name)
            // "OT-8" / "OT 8", "Hangama.Com": the letters in a row count too.
            want.count { it in has } * 2 >= want.size && !otherYear(post, f) ||
                f.name.lowercase().filter(Char::isLetterOrDigit).contains(post.name.lowercase().filter(Char::isLetterOrDigit)) && !otherYear(post, f)
        }
    }

    /** "Avatar" (2009) linked to "… (2026) S01 …": the year and the kind are both another title's. */
    private fun otherYear(post: Post, f: VideoFile): Boolean {
        val y = Regex("\\((19\\d{2}|20\\d{2})\\)").find(f.name)?.groupValues?.get(1)?.toInt() ?: return false
        val mine = post.year.toIntOrNull() ?: return false
        return !post.isSeries && kotlin.math.abs(y - mine) > 1
    }

    private fun qualityOf(f: VideoFile): String =
        f.quality + if (Regex("(?i)hevc|x265|10\\s?-?bit").containsMatchIn(f.name)) " HEVC" else ""

    private fun option(post: Post, f: VideoFile, url: String, n: Int, pack: String): StreamOption = StreamOption(
        id = "s6_${post.path}_$n",
        label = (if (pack.isBlank()) "" else "$pack ") + qualityOf(f) + " • Server 6",
        quality = qualityOf(f),
        url = url,
        format = f.name.substringAfterLast('.', "mp4").take(4).uppercase(),
        audioLanguage = post.dub.ifBlank { post.badge },
        headers = mapOf("User-Agent" to MovieBoxDirectClient.CHROME_USER_AGENT)
    )

    private class Head(val lengthMs: Long, val chapters: List<Chapter>, val quietEnds: List<Long>)
    private val heads = ConcurrentHashMap<String, Head>()

    private fun headOf(url: String, sisters: List<String>): Head? = heads[url] ?: run {
        val m = MkvHead { from, size -> bytes(url, from, size) }
        if (runCatching { m.load() }.getOrDefault(false)) {
            // The same cut in another quality has its episodes at the same places.
            val same = sisters.firstNotNullOfOrNull { heads[it] }?.takeIf { kotlin.math.abs(it.lengthMs - m.lengthMs) < 3_000 }
            if (same == null) runCatching { m.loadQuiet() }
            Head(m.lengthMs, m.chapters, same?.quietEnds ?: m.quietEnds).also { heads[url] = it }
        } else null
    }

    /** The files of a film (episode 0) or of one episode of this season. */
    private suspend fun linksOf(page: Page, episode: Int): List<StreamOption> = coroutineScope {
        val post = page.post
        val player = if (episode <= 0) page.players.firstOrNull()
            else page.players.firstOrNull { it.episodes == null || episode in it.episodes }
        player ?: return@coroutineScope emptyList()
        val times = async { if (episode > 0 && player.episodes?.let { it.first == it.last } != true) withTimeoutOrNull(4_000L) { EpisodeTimes.of(post.name, post.season, post.year) }.orEmpty() else emptyList() }
        val files = ofTitle(post, readFiles(fetch("/?" + player.query, 30 * 60_000L).orEmpty()))
        if (files.isEmpty()) return@coroutineScope emptyList()
        if (episode <= 0) return@coroutineScope files.mapIndexed { i, f -> option(post, f, f.url, i, "") }
        cut(files, player.episodes, post.episodes, player.episodes?.let { it.first == it.last } == true, times.await(), episode)
            .map { option(post, it.file, it.url, files.indexOf(it.file), it.pack) }
    }

    /** The part of a file that is one episode; [pack] says what the whole file holds ("" = just this episode). */
    class Cut(val file: VideoFile, val url: String, val pack: String)

    /**
     * One episode out of [files] (the same episodes in several qualities). [told]: the episodes their button or
     * row says they hold, [inTitle]: those the post's title says, [minutes]: the season's running times.
     */
    suspend fun cut(files: List<VideoFile>, told: IntRange?, inTitle: IntRange?, single: Boolean, minutes: List<Int>, episode: Int): List<Cut> = coroutineScope {
        // Which episodes the file holds: its own name knows best ("S05E135-140"), then the button, then the post's title.
        val named = episodesIn(files.first().name)
        val held = named?.takeIf { it.last > it.first || single || inTitle == it } ?: told ?: inTitle ?: 1..(minutes.size.coerceAtLeast(1))
        if (episode !in held) return@coroutineScope emptyList()
        val count = held.last - held.first + 1
        if (count == 1 && (minutes.size <= 1 || named != null || told != null)) return@coroutineScope files.map { Cut(it, it.url, "") }
        // Smallest first: its index is the quickest to read, and mostly serves the others too.
        val all = files.sortedBy { QualityPlan.valueOf(it.quality) }.map { it.url }
        val first = headOf(all.first(), all)
        val rest = all.drop(1).map { u -> async { u to headOf(u, all) } }.awaitAll().toMap() + (all.first() to first)
        val mine = minutes.drop(held.first - 1).take(count)
        val spare = rest.values.firstOrNull { it != null }
        val pack = if (named == null || held.first == 1 && held.last >= minutes.size) "Full season" else "Episode ${held.first}-${held.last}"
        files.mapNotNull { f ->
            val h = rest[f.url] ?: spare
            (FilePart.find(episode - held.first + 1, count, h?.lengthMs ?: 0L, h?.chapters.orEmpty(), mine, h?.quietEnds.orEmpty())
                // Nothing known about the file: its first episode is still at its start.
                ?: FilePart.Part(0, 0).takeIf { h == null && episode == held.first })
                ?.let { Cut(f, FilePart.put(f.url, it.startMs, it.endMs), pack) }
        }
    }

    /** Every season post of a show (same name and language): season → path. */
    private fun seasonsOf(p: Post): Map<Int, String> {
        val out = sortedMapOf(p.season to p.path)
        val key = TitleVersions.key(p.name)
        found(p.name).filter { it.isSeries && it.dub == p.dub && it.adult == p.adult && TitleVersions.key(it.name) == key }
            .forEach { out.putIfAbsent(it.season, it.path) }
        return out
    }

    private val seasonMap = ConcurrentHashMap<String, Map<Int, String>>()

    private suspend fun episodesOf(page: Page): Int {
        val told = listOfNotNull(page.players.mapNotNull { it.episodes?.last }.maxOrNull(), page.post.episodes?.last).maxOrNull()
        return told ?: withTimeoutOrNull(5_000L) { EpisodeTimes.of(page.post.name, page.post.season, page.post.year).size }?.takeIf { it > 0 } ?: 1
    }

    suspend fun mediaDetail(item: MediaItem): MediaDetail? = withContext(Dispatchers.IO) {
        val page = page(pathOf(item)) ?: return@withContext null
        val p = page.post
        val adult = p.adult || "Adult" in item.genres || page.genres.any { Regex("(?i)18|adult|erotic|ullu").containsMatchIn(it) }
        val fixed = item.copy(
            title = item.title.ifBlank { p.title },
            posterUrl = item.posterUrl.ifBlank { p.poster },
            backdropUrl = item.backdropUrl.ifBlank { p.poster },
            year = item.year.ifBlank { p.year },
            description = page.story.ifBlank { item.description },
            genres = if (adult) listOf("Adult") else page.genres.filter { it.lowercase() in genreNames }.ifEmpty { item.genres },
            languageBadge = item.languageBadge.ifBlank { p.badge },
            mediaType = if (p.isSeries) MediaCategoryType.SERIES else MediaCategoryType.MOVIE
        )
        val audio = listOfNotNull(p.dub.ifBlank { p.badge }.takeIf { it.isNotBlank() })
        if (!p.isSeries) return@withContext MediaDetail(item = fixed, synopsis = fixed.description, audioLanguages = audio, streams = linksOf(page, 0))
        val bySeason = if (adult) mapOf(p.season to p.path) else seasonsOf(p)
        seasonMap[p.path] = bySeason
        val seasons = coroutineScope {
            bySeason.map { (se, path) ->
                async {
                    val sp = if (path == p.path) page else page(path)
                    if (sp == null || sp.players.isEmpty()) null
                    else SeasonInfo(seasonNumber = se, title = "Season $se", episodes = (1..episodesOf(sp)).map { EpisodeInfo(season = se, episode = it, title = "Episode $it") })
                }
            }.awaitAll().filterNotNull()
        }
        MediaDetail(item = fixed, synopsis = fixed.description, seasonCount = seasons.size, seasons = seasons, audioLanguages = audio)
    }

    /** Only real genres: the site's list also holds languages, platforms and "Dual Audio". */
    private val genreNames = setOf("action", "adventure", "animation", "biography", "comedy", "crime", "documentary", "drama", "family", "fantasy",
        "history", "horror", "music", "mystery", "reality", "romance", "sci-fi", "science fiction", "sports", "thriller", "war", "western")

    /** Links of the movie, or of one episode. */
    suspend fun streams(item: MediaItem, season: Int, episode: Int): List<StreamOption> = withContext(Dispatchers.IO) {
        val first = page(pathOf(item)) ?: return@withContext emptyList()
        if (!first.post.isSeries) return@withContext linksOf(first, 0)
        val se = season.coerceAtLeast(1)
        val page = if (se == first.post.season) first else {
            val path = (seasonMap[first.post.path] ?: seasonsOf(first.post).also { seasonMap[first.post.path] = it })[se] ?: return@withContext emptyList()
            page(path) ?: return@withContext emptyList()
        }
        linksOf(page, episode.coerceAtLeast(1))
    }
}
