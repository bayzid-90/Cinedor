package com.example

import com.example.data.model.ContentKind
import com.example.data.model.MediaItem
import com.example.data.model.kind
import com.example.data.remote.FilePart
import com.example.data.remote.QualityPlan
import com.example.data.remote.Server7Client
import com.example.data.remote.TitleVersions
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Cinedor 7 against a small copy of the site (its pages' shape, made-up titles): lists, 18+, and from a row to its file. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class Server7Test {
    private val asked = java.util.Collections.synchronizedList(ArrayList<String>())
    private val site = "https://fmxbd.top"
    private lateinit var kept: List<Any?>

    private fun card(path: String, title: String, cls: String = "item") =
        """<article id="post-1" class="$cls"><div class="poster"><img src="data:image/gif;base64,x" data-src="https://image.tmdb.org/t/p/w185/a.jpg" alt="$title"><a href="$site/$path/"><div class="see"></div></a></div><div class="data"><h3><a href="$site/$path/">$title</a></h3> <span>Dec. 26, 2025</span></div></article>"""
    private fun list(vararg cards: String) = """<div class="slider">${card("movies/slide", "Slider Film (2020)", "item featured")}</div><div id="archive-content">${cards.joinToString("")}</div>"""
    private fun row(id: Int, q: String, lang: String, size: String, more: String = "") =
        """<tr id="link-$id"><td><img src="x.png"> <a href="$site/links/$id/">Download</a>$more</td><td><strong class="quality">$q</strong></td><td class="lan">$lang</td><td class="siz">$size</td></tr>"""
    private fun title(h1: String, vararg rows: String, genres: String = "Drama") =
        """<div id="single"><div class="poster"><img src="https://image.tmdb.org/t/p/w185/b.jpg"></div><h1>$h1</h1><span itemprop="dateCreated">Dec. 26, 2025</span><div class="sgeneros"><a href="/genre/x/">$genres</a></div>
        <div itemprop="description" class="wp-content"><p>${"A long enough story about two friends who leave their village. ".repeat(2)}</p></div><table>${rows.joinToString("")}</table></div>"""
    private fun filePage(id: String, name: String, type: String) =
        """<h1 class="movie-title">$name</h1><div class="info-item"><i></i> Size: 1.4 GB</div><div class="info-item">Type: $type</div><button data-drive-id="$id">Direct</button>"""

    private val pages = mapOf(
        "/" to """<nav><a href="$site/genre/korean-drama/">K-Drama</a><a href="$site/genre/anime/">Anime</a><a href="$site/country/south-korea/">South Korea</a><a href="$site/genre/18-plus/">18+</a><a href="$site/genre/south-indian/">South</a></nav>""",
        "/movies/" to list(card("movies/river", "River Song (2025) Dual Audio [Hindi-English] 1080p"), card("movies/hidden", "Quiet Night (2024)"), card("movies/night", "[18+] Night Line (2024) Hindi")),
        "/tvshows/" to list(card("tvshows/seoul", "Seoul Days (2025) S01 Korean Hindi Dubbed"), card("tvshows/beijing", "Jade Road (2025) S01 Chinese Drama Hindi Dubbed")),
        "/genre/korean-drama/" to list(card("tvshows/seoul", "Seoul Days (2025) S01 Hindi Dubbed")),
        "/country/south-korea/" to list(card("tvshows/seoul", "Seoul Days (2025) S01 Hindi Dubbed")),
        "/genre/anime/" to list(card("tvshows/ninja", "Ninja Sky (2024) S01 Japanese")),
        "/genre/south-indian/" to list(card("movies/south", "Village King (2025) Tamil")),
        "/genre/18-plus/" to list(card("movies/night", "[18+] Night Line (2024) Hindi"), card("movies/hidden", "Quiet Night (2024)")),
        "/movies/river/" to title("River Song (2025) Dual Audio [Hindi-English]", row(1, "1080p", "Hindi", "2.1 GB"), row(2, "720p", "Hindi", "1 GB"), row(3, "480p", "Hindi", "400 MB"), row(4, "360p", "Hindi", "1 GB")),
        "/tvshows/seoul/" to title("Seoul Days (2025) S01 Hindi Dubbed", row(11, "720p", "Hindi", "300 MB", " S01 E01"), row(12, "720p", "Hindi", "300 MB", " S01 E02")),
        "/tvshows/beijing/" to title("Jade Road (2025) S01 Chinese Drama Hindi Dubbed [Epi 01-04]", row(21, "720p", "Hindi", "2 GB", " Season 1")),
        "/tvshows/ninja/" to title("Ninja Sky (2024) S01 Japanese")
    )

    private val fake = Interceptor { chain ->
        val r = chain.request(); val u = r.url; asked += u.toString()
        fun say(code: Int, body: String = "", type: String = "text/html", vararg h: String) = Response.Builder().request(r).protocol(Protocol.HTTP_1_1).code(code).message("x")
            .body(body.toResponseBody(type.toMediaType())).apply { h.toList().chunked(2).forEach { header(it[0], it[1]) } }.build()
        val link = u.pathSegments.getOrNull(1).orEmpty()
        when {
            u.host == "fmxbd.top" && u.encodedPath.startsWith("/links/") -> when (link) {
                "2" -> say(302, "", "text/html", "Location", "https://flinkbd.com/direct-download.php?url=https%3A%2F%2F127.0.0.1%3A1%2FRiver.Song.2025.720p.mkv&title=River")
                "4" -> say(302, "", "text/html", "Location", "https://elsewhere.example/ad")
                else -> say(302, "", "text/html", "Location", "https://flinkbd.com/file?id=f$link")
            }
            u.host == "fmxbd.top" -> (if (u.queryParameter("s") != null) list(*pages.keys.filter { it.count { c -> c == '/' } == 3 && !it.startsWith("/genre") && !it.startsWith("/country") }.map { p ->
                card(p.trim('/'), Regex("<h1>(.*?)</h1>").find(pages.getValue(p))!!.groupValues[1]) }.toTypedArray()) else pages[u.encodedPath])?.let { say(200, it) } ?: say(404)
            u.encodedPath == "/file" -> u.queryParameter("id")!!.drop(1).let { n ->
                say(200, if (n == "3") filePage("d3", "River.Song.2025.480p.zip", "application/zip") else if (n == "1") filePage("d1", "River Song 2025 1080p.mkv", "video/x-matroska")
                    else if (n == "21") filePage("d21", "Jade Road S01 720p.mp4", "video/mp4") else filePage("d$n", "Seoul.Days.S01E0${n.last()}.720p.mkv", "video/x-matroska")) }
            u.encodedPath == "/api_r2.php" -> { val b = okio.Buffer().also { r.body!!.writeTo(it) }.readUtf8(); say(200, """{"url":"https:\/\/127.0.0.1:1\/${b.removePrefix("drive_id=")}-file"}""", "application/json") }
            u.host == "127.0.0.1" -> say(206, "x", "video/x-matroska", "Content-Range", "bytes 0-0/1500000000")
            else -> say(404)
        }
    }

    private fun field(n: String) = Server7Client::class.java.getDeclaredField(n).apply { isAccessible = true }

    @Before fun set() {
        kept = listOf(field("http").get(null), field("stepping").get(null))
        val c = OkHttpClient.Builder().addInterceptor(fake).build()
        field("http").set(null, c); field("stepping").set(null, c)
        Server7Client.allowed = true
    }

    @After fun clean() {
        field("http").set(null, kept[0]); field("stepping").set(null, kept[1]); Server7Client.allowed = false
        listOf("pageCache", "files", "countryOf").forEach { (field(it).get(null) as MutableMap<*, *>).clear() }
        listOf("animeOnes", "adultOnes").forEach { (field(it).get(null) as MutableSet<*>).clear() }
    }

    private fun names(c: String): List<String> = runBlocking { Server7Client.catalog(c, 1) }.map { it.title }

    @Test fun everyTabGetsItsOwn() = runBlocking {
        assertEquals("no slider, no 18+", listOf("River Song [Hindi + English]"), names("movies").map { it.replace("Dual Audio", "Hindi + English") }.map { if ('[' in it) it else "$it [Hindi + English]" })
        assertEquals(2, names("tv").size)
        val k = Server7Client.catalog("korean", 1).single(); assertEquals(ContentKind.KDRAMA, k.kind); assertEquals("2025", k.year)
        assertEquals("https://image.tmdb.org/t/p/w185/a.jpg", k.posterUrl); assertEquals(7, TitleVersions.serverOf(k)); assertEquals("Cinedor 7", TitleVersions.displayName(7))
        // The menu has no Chinese list: the titles that say so are found.
        assertEquals(ContentKind.CDRAMA, Server7Client.catalog("chinese", 1).single().kind)
        assertEquals(ContentKind.ANIME, Server7Client.catalog("anime", 1).single().kind)
        assertEquals("South Korea isn't South Indian", 1, names("south").size)
    }

    @Test fun adultOnlyInItsZone() = runBlocking {
        assertEquals(2, Server7Client.adult(1).size); assertTrue(Server7Client.adult(1).all { Server7Client.isAdult(it) })
        assertTrue(Server7Client.home(1).none { "Night" in it.title }); assertTrue(Server7Client.search("night").isEmpty())
    }

    @Test fun offMeansSilent() = runBlocking {
        Server7Client.allowed = false; asked.clear()
        assertTrue(Server7Client.home(1).isEmpty() && Server7Client.catalog("movies", 1).isEmpty() && Server7Client.adult(1).isEmpty() && Server7Client.search("river").isEmpty())
        assertTrue(asked.isEmpty())
    }

    @Test fun filmLinks() = runBlocking {
        val item = Server7Client.catalog("movies", 1).first()
        val d = Server7Client.mediaDetail(item)!!
        assertTrue(d.synopsis.startsWith("A long enough")); assertTrue("files wait until they're needed", asked.none { "/links/" in it })
        val s = Server7Client.streams(item, 0, 0)
        assertEquals("the zip and the ad link are left out", listOf("1080p", "720p"), s.map { it.quality })
        assertEquals("https://127.0.0.1:1/d1-file", s[0].url); assertEquals("MKV", s[0].format); assertEquals("Hindi", s[0].audioLanguage)
        assertTrue(s.all { QualityPlan.serverOf(it) == 7 && QualityPlan.valueOf(it.quality) > 0 })
        assertTrue(asked.none { "elsewhere.example" in it })
    }

    @Test fun onlyThisTitlesFiles() {
        fun f(n: String) = com.example.data.remote.Server6Client.VideoFile("720p", "https://x/" + n.hashCode(), n)
        fun left(raw: String, path: String, se: Int, vararg n: String) =
            Server7Client.rightFiles(com.example.data.remote.Server6Client.readTitle(path, raw)!!, n.map(::f), se).map { it.name }
        assertEquals(listOf("River.Song.2025.720p.mkv", "d81kx92.mkv"), left("River Song (2025)", "movies/river", 0, "River.Song.2025.720p.mkv", "Other.Hero.2025.720p.mkv", "d81kx92.mkv"))
        assertTrue(left("River Song (2025)", "movies/river", 0, "Other.Hero.2025.720p.mkv").isEmpty())
        assertEquals(listOf("Seoul Days S01 720p.mkv"), left("Seoul Days (2025) S01", "tvshows/s", 1, "Seoul Days S01 720p.mkv", "Seoul Days S02 720p.mkv"))
    }

    @Test fun episodeFiles() = runBlocking {
        val item = Server7Client.catalog("korean", 1).single()
        assertEquals(listOf(1, 2), Server7Client.mediaDetail(item)!!.seasons.single().episodes.map { it.episode })
        assertEquals("https://127.0.0.1:1/d12-file", Server7Client.streams(item, 1, 2).single().url)
        assertTrue(Server7Client.streams(item, 1, 9).isEmpty())
    }

    @Test fun seasonFileIsCut() = runBlocking {
        val item: MediaItem = Server7Client.catalog("chinese", 1).single()
        assertEquals(4, Server7Client.mediaDetail(item)!!.seasons.single().episodes.size)
        // The pretend file can't be read and nobody knows its running times: only its beginning is sure.
        val first = Server7Client.streams(item, 1, 1).single()
        assertTrue(first.label, Regex("^(Full season|Episode [\\d-]+)").containsMatchIn(first.label)); assertEquals("https://127.0.0.1:1/d21-file", FilePart.whole(first.url))
        Server7Client.streams(item, 1, 3).forEach { assertNotNull(FilePart.of(it.url)) }
    }
}
