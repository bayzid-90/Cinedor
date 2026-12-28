package com.example
import com.example.data.model.StreamOption
import com.example.data.remote.PlaylistWarmer
import com.example.data.remote.QuickRace
import com.example.data.remote.QuickRace.Answer
import com.example.data.remote.QuickRace.Runner
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class QuickRaceTest {
    private fun o(server: Int, q: String, lang: String = "", format: String = "MP4", pack: String = "") =
        StreamOption(id = "$server$q", label = "$pack$q • Server $server", quality = q, url = "https://x/$server/$q", format = format, audioLanguage = lang)
    private fun r(server: Int, ms: Long, vararg s: StreamOption, own: Boolean = false, sure: Boolean = true, pages: Boolean = false) =
        Runner(server, pages) { delay(ms); Answer(server, s.toList(), own = own, sure = sure) }
    private fun race(language: String, vararg r: Runner): Pair<List<Int>, Long> = runBlocking {
        val side = CoroutineScope(Dispatchers.IO + SupervisorJob()); val a = System.currentTimeMillis()
        QuickRace.run(side, r.toList(), language).map { it.server } to System.currentTimeMillis() - a
    }

    @Test fun theFirstRightOnePlaysAndNobodyWaitsForTheSlowOne() {
        val (who, ms) = race("", r(1, 10), r(2, 8_000, o(2, "Auto", format = "HLS")), r(6, 200, o(6, "1080p", "Hindi + English")))
        assertEquals(listOf(6), who); assertTrue("$ms", ms < 2_000)
    }
    @Test fun aNewServerJustJoins() = assertEquals(listOf(9), race("", r(2, 3_000, o(2, "720p")), r(9, 50, o(9, "720p"))).first)
    @Test fun aBrokenServerIsNoTrouble() = assertEquals(listOf(2), race("", Runner(6) { error("down") }, r(2, 100, o(2, "720p"))).first)
    @Test fun anotherLanguageWaitsForTheRightOne() {
        assertEquals(listOf(2), race("", r(6, 20, o(6, "1080p", "Hindi")), r(2, 700, o(2, "Auto", "Hindi + English", "HLS"))).first)
        assertEquals(listOf(6), race("Hindi", r(6, 20, o(6, "1080p", "Hindi")), r(2, 3_000, o(2, "Auto", "Hindi", "HLS"))).first)
        // Nobody has the right one: the second choice plays, and it isn't waited for long.
        val (who, ms) = race("", r(6, 20, o(6, "1080p", "Hindi")), r(2, 9_000, o(2, "720p")))
        assertEquals(listOf(6), who); assertTrue("$ms", ms in 4_500..6_500)
    }
    @Test fun aFileOfManyEpisodesOrAnUnsureOneIsASecondChoice() {
        assertEquals(1, QuickRace.grade(Answer(6, listOf(o(6, "720p", pack = "Episodes 1-8 "))), ""))
        assertEquals(1, QuickRace.grade(Answer(2, listOf(o(2, "720p")), sure = false), ""))
    }
    @Test fun webPlayersComeLast() {
        assertEquals(listOf(2), race("", r(5, 10, o(5, "HD", format = "WEB"), pages = true), r(2, 600, o(2, "720p"))).first)
        val (who, ms) = race("", r(2, 10), r(5, 100, o(5, "HD", format = "WEB"), pages = true))
        assertEquals(listOf(5), who); assertTrue(ms < 2_000)
    }
    @Test fun aSmallPictureDoesntWaitForABiggerOne() {
        val (who, ms) = race("", r(1, 20, o(1, "480p"), own = true), r(2, 3_000, o(2, "1080p"))); assertEquals(listOf(1), who); assertTrue("$ms", ms < 1_000)
        // An API server of the Admin app is a server like the others.
        val (api, t) = race("Hindi", r(2, 3_000, o(2, "1080p", "Hindi")), r(12, 20, o(12, "480p", "Hindi"))); assertEquals(listOf(12), api); assertTrue("$t", t < 1_000)
    }

    @Test fun autoStartsBeforeTheFixedSizes() {
        val auto = o(2, "Auto", format = "HLS"); val hd = o(2, "HD"); val six = o(6, "720p"); val hevc = o(6, "1080p HEVC")
        assertEquals(listOf(auto, six), QuickRace.lightFirst(listOf(auto, hd, six, hevc)))
        assertEquals(listOf(hevc), QuickRace.lightFirst(listOf(hevc)))
        val planned = listOf(auto, hd.copy(playRank = 0)); assertEquals(planned, QuickRace.lightFirst(planned))
    }
    @Test fun theSmallestSizeIsListedFirst() {
        val m = "#EXTM3U\n#EXT-X-MEDIA:TYPE=SUBTITLES,URI=\"s\"\n#EXT-X-STREAM-INF:AVERAGE-BANDWIDTH=9,BANDWIDTH=2900000\nbig\n#EXT-X-STREAM-INF:BANDWIDTH=800000\nsmall\n"
        assertEquals("#EXTM3U\n#EXT-X-MEDIA:TYPE=SUBTITLES,URI=\"s\"\n#EXT-X-STREAM-INF:BANDWIDTH=800000\nsmall\n#EXT-X-STREAM-INF:AVERAGE-BANDWIDTH=9,BANDWIDTH=2900000\nbig\n", PlaylistWarmer.smallFirst(m))
    }
    @Test fun amongSecondChoicesTheRightLanguagePlays() {
        assertEquals(listOf(2), race("", r(6, 20, o(6, "1080p", "Hindi")), r(2, 400, o(2, "Auto", "Hindi + English", "HLS"), sure = false)).first)
        // Not certainly the same name and year: a moment for a better one, not five seconds.
        val (_, ms) = race("", r(2, 10, o(2, "Auto", "", "HLS"), sure = false), r(7, 9_000)); assertTrue("$ms", ms < 2_500)
    }
    @Test fun theFilmsOwnSoundIsMarkedFirst() {
        val m = "#EXTM3U\n#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID=\"a\",NAME=\"Hindi\",LANGUAGE=\"hi\",DEFAULT=YES,URI=\"h\"\n#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID=\"a\",NAME=\"English\",LANGUAGE=\"en\",DEFAULT=NO,URI=\"e\"\n"
        val l = PlaylistWarmer.originalSound(m, com.example.ui.components.AudioLangs::originalIndex).lines()
        assertTrue(l[1], "DEFAULT=NO" in l[1]); assertTrue(l[2], "DEFAULT=YES" in l[2])
        assertEquals(m, PlaylistWarmer.originalSound(m) { -1 })
    }
    @Test fun aFileOfManyEpisodesHearsEveryoneOutFirst() =
        assertEquals(listOf(2), race("", r(6, 20, o(6, "720p", pack = "Full season ")), r(2, 5_600, o(2, "720p"))).first)
}
