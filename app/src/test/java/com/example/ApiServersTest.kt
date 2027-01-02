package com.example
import com.example.data.model.*
import com.example.data.remote.*
import com.example.data.remote.ApiServers.Ask
import com.example.data.remote.ApiServers.Reply
import com.example.data.remote.ApiServers.Server
import com.example.data.remote.ApiServers.Verdict
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ApiServersTest {
    private val send = ApiServers.send; private val opens = ApiServers.opens
    private val real = VideoLength.real; private val minutes = VideoLength.minutes
    @Before fun lengths() { VideoLength.real = { listOf(50) }; VideoLength.minutes = { 50 } }
    private val s = Server(8, "Mine", "https://api.example.com/v", "secret", true)
    private val film = Ask("Money Heist", "2017", false, 1, 1); private val ep = film.copy(series = true, season = 2, episode = 3)
    private fun body(title: String = "Money Heist", year: String = "2017") =
        """{"title":"$title","year":"$year","streams":[{"url":"https://v.example.com/a.m3u8"},{"url":"https://v.example.com/b","quality":"1080","type":"mp4","language":"Hindi"},{"url":"https://v.example.com/p.html"},{"url":"http://v.example.com/c.mp4"}],"subtitles":[{"url":"https://v.example.com/bn.vtt","language":"Bangla"}]}"""
    private fun config(on: Boolean = true) = JSONArray("""[{"n":8,"name":"Mine","link":"https://api.example.com/v","key":"secret","on":$on},{"n":3,"link":"https://x.example.com","on":true}]""")
    @After fun back() { VideoLength.real = real; VideoLength.minutes = minutes; ApiServers.send = send; ApiServers.opens = opens; ApiServers.now = System::currentTimeMillis; ApiServers.configure(null) }

    @Test fun theLinkIsBuilt() {
        assertEquals("https://api.example.com/v?title=Money%20Heist&year=2017&type=movie", ApiServers.urlFor(s, film))
        assertEquals("https://api.example.com/v?title=Money%20Heist&year=2017&type=series&season=2&episode=3", ApiServers.urlFor(s, ep))
        assertEquals("https://a.b/f?q=Money%20Heist&s=2&e=3&k=secret", ApiServers.urlFor(s.copy(link = "https://a.b/f?q={title}&s={season}&e={episode}&k={key}"), ep))
        assertFalse(ApiServers.linkOk("http://a.b")); assertFalse(ApiServers.linkOk("https://")); assertTrue(ApiServers.linkOk("https://a.b/f?q={title}"))
    }
    @Test fun theAnswerIsRead() {
        val f = ApiServers.read(s, film, body())!!
        assertEquals(listOf("Auto • Server 8" to "HLS", "1080p • Server 8" to "MP4"), f.streams.map { it.label to it.format })
        assertTrue(f.named); assertEquals("Bangla", f.captions.single().language)
        assertEquals(8, QualityPlan.serverOf(f.streams[0]))
        assertEquals(12, QualityPlan.serverOf(f.streams[0].copy(label = "Auto • Server 12"))); assertEquals("Cinedor 8", TitleVersions.displayName(8))
        // Another film with that name, or another name, never plays.
        assertTrue(ApiServers.read(s, film, body(year = "1999"))!!.other); assertTrue(ApiServers.read(s, film, body("Heat"))!!.other)
        assertEquals(1, ApiServers.read(s, film, """{"data":{"links":[{"link":"https://v.example.com/z.mkv","label":"720p"}]}}""")!!.streams.size)
        assertEquals(1, ApiServers.read(s, film, """["https://v.example.com/z.mp4"]""")!!.streams.size)
        assertNull(ApiServers.read(s, film, "<html>login</html>"))
    }
    @Test fun askedOnceAndLeftAloneWhenItFails() = runBlocking {
        var asked = 0; var code = 200; var time = 1_000L; ApiServers.now = { time }
        ApiServers.send = { _, _ -> asked++; Reply(code, body()) }
        ApiServers.configure(config()); assertEquals(1, ApiServers.all.size); assertTrue(ApiServers.isOn(8))
        repeat(3) { assertEquals(2, ApiServers.ask(s, film)!!.streams.size) }; assertEquals(1, asked)
        code = 500; repeat(6) { assertNull(ApiServers.ask(s, ep)) }; assertEquals(4, asked)
        time += 4 * 60_000L; code = 200; assertNotNull(ApiServers.ask(s, ep)); assertEquals(5, asked)
        ApiServers.configure(config(on = false)); assertFalse(ApiServers.isOn(8)); assertTrue(ApiServers.links(MediaItem(id = "1", title = "Money Heist"), true, 0, 0).streams.isEmpty())
    }
    @Test fun theTestButtonSaysWhatIsWrong() = runBlocking {
        suspend fun v(code: Int, b: String, opens: Boolean = true): Verdict { ApiServers.send = { _, _ -> Reply(code, b) }; ApiServers.opens = { opens }; return ApiServers.test(s, film).verdict }
        assertEquals(Verdict.GOOD, v(200, body())); assertEquals(Verdict.WRONG_KEY, v(401, "")); assertEquals(Verdict.BAD_ANSWER, v(200, "<html>"))
        assertEquals(Verdict.NO_VIDEO, v(200, """{"streams":[]}""")); assertEquals(Verdict.DEAD_VIDEO, v(200, body(), false)); assertEquals(Verdict.OTHER_TITLE, v(200, body("Heat")))
        assertEquals(Verdict.NO_ANSWER, v(500, "")); assertEquals(Verdict.WRONG_LINK, v(404, "<html>")); assertEquals(Verdict.WRONG_LINK, ApiServers.test(s.copy(link = "x"), film).verdict)
        ApiServers.send = { _, _ -> error("offline") }; assertEquals(Verdict.NO_ANSWER, ApiServers.test(s, film).verdict)
        var t = 0L; ApiServers.now = { t }; ApiServers.send = { _, _ -> t += 4_000; Reply(200, body()) }; assertEquals(Verdict.SLOW, ApiServers.test(s, film).verdict)
    }
    /** An 18+ title is asked for like any other, but the answer has to name it, and TMDB's length of another film doesn't count. */
    @Test fun eighteenPlusIsAskedForToo() = runBlocking {
        val s2 = Server2Client.baseUrl
        try {
            ConsoleSource.parse(org.json.JSONObject().put("apiServers", config()).put("server2Url", "https://127.0.0.1:1").put("serversOn", org.json.JSONObject("""{"server3":false,"server4":false,"server5":false,"server6":false,"server7":false}""")))
            VideoLength.real = { listOf(170) }
            fun item(id: String) = MediaItem(id = id, title = "Money Heist", year = "2017", mediaType = MediaCategoryType.MOVIE, source = "bdhd", genres = listOf("Adult"))
            ApiServers.send = { _, _ -> Reply(200, body()) }
            for (fast in listOf(true, false)) assertEquals(8, QualityPlan.serverOf(CinePulseApiClient().getStreams(item("a$fast"), true, 0, 0, fast = fast).first.first()))
            // No name in the answer, another name, or a clip of some minutes: nothing plays.
            val ask = ApiServers.askFor(item("b"), true, 0, 0); assertTrue(ask.adult)
            ApiServers.configure(null); ApiServers.configure(config())
            ApiServers.send = { _, _ -> Reply(200, """{"streams":[{"url":"https://v.example.com/a.mp4"}]}""") }; assertTrue(ApiServers.ask(s, ask)!!.streams.isEmpty())
            ApiServers.configure(null); ApiServers.configure(config())
            VideoLength.minutes = { 5 }; ApiServers.send = { _, _ -> Reply(200, body().replace("example.com/", "example.com/n")) }
            ApiServers.ask(s, ask)!!.let { assertTrue(it.streams.isEmpty() && it.doubt.isEmpty()) }
        } finally { ConsoleSource.parse(org.json.JSONObject()); Server2Client.baseUrl = s2 }
    }
    /** The whole way: Admin settings → every server asked together → the API's video plays first. */
    @Test fun itPlaysThroughTheApp() = runBlocking {
        val s2 = Server2Client.baseUrl
        try {
            ConsoleSource.parse(org.json.JSONObject().put("apiServers", config()).put("server2Url", "https://127.0.0.1:1").put("serversOn", org.json.JSONObject("""{"server3":false,"server4":false,"server5":false,"server6":false,"server7":false}""")))
            ApiServers.send = { _, k -> assertEquals("secret", k); Reply(200, body()) }
            val item = MediaItem(id = "k1", title = "Money Heist", year = "2017", mediaType = MediaCategoryType.MOVIE, source = "moviebox")
            val a = System.currentTimeMillis()
            val (l, c) = CinePulseApiClient().getStreams(item, true, 0, 0, fast = true)
            assertEquals("Auto • Server 8", l.first().label); assertEquals(1, c.size); assertTrue(System.currentTimeMillis() - a < 4_000)
        } finally { ConsoleSource.parse(org.json.JSONObject()); Server2Client.baseUrl = s2 }
    }
}
