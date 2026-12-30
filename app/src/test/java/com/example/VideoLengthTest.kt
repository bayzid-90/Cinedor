package com.example

import com.example.data.model.*
import com.example.data.remote.*
import com.example.data.remote.VideoLength.Verdict.*
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.nio.ByteBuffer

/** An API server's video of another film (its length tells) never plays. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class VideoLengthTest {
    private val send = ApiServers.send; private val real = VideoLength.real; private val minutes = VideoLength.minutes
    @After fun back() { ApiServers.send = send; VideoLength.real = real; VideoLength.minutes = minutes; ApiServers.configure(null) }

    @Test fun filmsAreJudged() {
        fun v(m: Int?, vararg r: Int) = VideoLength.judge(m, r.toList(), false)
        assertEquals(WRONG, v(3, 169)); assertEquals(WRONG, v(21, 177)); assertEquals(WRONG, v(61, 169)); assertEquals(WRONG, v(103, 200))
        assertEquals(GOOD, v(148, 148)); assertEquals(GOOD, v(192, 201)); assertEquals(GOOD, v(125, 131))
        assertEquals(DOUBT, v(107, 100)); assertEquals(DOUBT, v(178, 162)); assertEquals(DOUBT, v(null, 100))
        // Two films of one name and year: either is right.
        assertEquals(GOOD, v(106, 164, 102))
        // Nobody knows the real length.
        assertEquals(WRONG, v(3)); assertEquals(DOUBT, v(21)); assertEquals(GOOD, v(90))
    }

    @Test fun episodesAreJudged() {
        fun v(m: Int?, vararg r: Int) = VideoLength.judge(m, r.toList(), true)
        assertEquals(WRONG, v(97, 23)); assertEquals(WRONG, v(2, 52)); assertEquals(GOOD, v(24, 23)); assertEquals(GOOD, v(43, 48)); assertEquals(DOUBT, v(46, 23)); assertEquals(DOUBT, v(47, 90)); assertEquals(GOOD, v(12))
    }

    @Test fun lengthsAreRead() {
        val file = ByteBuffer.allocate(300).putInt(24).put("ftypisom".toByteArray()).put(ByteArray(12)).putInt(100).put("free".toByteArray()).put(ByteArray(92))
            .putInt(150).put("moov".toByteArray()).putInt(108).put("mvhd".toByteArray()).putInt(0).putInt(0).putInt(0).putInt(1000).putInt(600_000).array()
        assertEquals(600.0, VideoLength.mp4 { at, n -> file.copyOfRange(at.toInt(), minOf(file.size, at.toInt() + n)) }!!, 0.01)
        assertNull(VideoLength.mp4 { _, _ -> "<html>not a video here</html>".toByteArray() })
        val mkv = ByteBuffer.allocate(60).putInt(0x1A45DFA3).putInt(0x1549A966).put(0x9f.toByte()).put(byteArrayOf(0x2A, 0xD7.toByte(), 0xB1.toByte(), 0x83.toByte(), 0x0F, 0x42, 0x40))
            .put(byteArrayOf(0x44, 0x89.toByte(), 0x84.toByte())).putFloat(7_200_000f).array()
        assertEquals(7200.0, VideoLength.mkv(mkv)!!, 0.5); assertNull(VideoLength.mkv(ByteArray(80)))
    }

    /** Four films opened one after another, each time another server was quicker: the API is still asked. */
    @Test fun losingTheRaceIsNoFailure() = runBlocking {
        val s = ApiServers.Server(8, "Mine", "https://api.example.com/v", "", true)
        ApiServers.configure(JSONArray("""[{"n":8,"name":"Mine","link":"https://api.example.com/v","on":true}]"""))
        ApiServers.send = { _, _ -> try { Thread.sleep(5_000); error("late") } catch (e: InterruptedException) { throw java.io.InterruptedIOException() } }
        repeat(4) { i -> val j = launch(Dispatchers.IO) { ApiServers.ask(s, ApiServers.Ask("Film $i", "2020", false, 1, 1)) }; delay(150); j.cancelAndJoin() }
        VideoLength.real = { listOf(100) }; VideoLength.minutes = { 100 }
        ApiServers.send = { _, _ -> ApiServers.Reply(200, """{"title":"Last","year":"2020","streams":[{"url":"https://v.example.com/last.mp4"}]}""") }
        assertEquals(1, ApiServers.ask(s, ApiServers.Ask("Last", "2020", false, 1, 1))!!.streams.size)
    }

    /** The whole way: the wrong Hindi video goes, the right English one stays; all wrong = no video, no subtitles. */
    @Test fun wrongVideosNeverPlay() = runBlocking {
        val s2 = Server2Client.baseUrl
        try {
            ConsoleSource.parse(JSONObject().put("server2Url", "https://127.0.0.1:1").put("serversOn", JSONObject("""{"server3":false,"server4":false,"server5":false,"server6":false,"server7":false}"""))
                .put("apiServers", JSONArray("""[{"n":8,"name":"Mine","link":"https://api.example.com/v","on":true}]""")))
            ApiServers.send = { _, _ -> ApiServers.Reply(200, """{"title":"Zzqx Nowhere Film","year":"2022","streams":[{"url":"https://v.example.com/hi.mp4","quality":"1080p","type":"mp4","language":"Hindi"},{"url":"https://v.example.com/en.mp4","quality":"720p","type":"mp4","language":"English"}],"subtitles":[{"url":"https://v.example.com/bn.vtt","language":"Bangla"}]}""") }
            VideoLength.real = { listOf(177) }
            val item = MediaItem(id = "k1", title = "Zzqx Nowhere Film", year = "2022", mediaType = MediaCategoryType.MOVIE, source = "moviebox")
            suspend fun both() = listOf(true, false).map { CinePulseApiClient().getStreams(item, true, 0, 0, fast = it, forceRefresh = true) }
            VideoLength.minutes = { if ("en.mp4" in it.url) 176 else 21 }
            both().forEach { (l, c) -> assertEquals(listOf("https://v.example.com/en.mp4"), l.map { it.url }); assertEquals(1, c.size) }
            ApiServers.configure(null); ApiServers.configure(JSONArray("""[{"n":8,"name":"Mine","link":"https://api.example.com/v","on":true}]"""))
            VideoLength.minutes = { 21 }
            ApiServers.send.let { s -> ApiServers.send = { u, k -> s(u, k).let { r -> ApiServers.Reply(200, r.body.replace("en.mp4", "en2.mp4").replace("hi.mp4", "hi2.mp4")) } } }
            both().forEach { (l, c) -> assertTrue(l.isEmpty()); assertTrue(c.isEmpty()) }
        } finally { ConsoleSource.parse(JSONObject()); Server2Client.baseUrl = s2 }
    }
}
