package com.example

import com.example.data.model.MediaItem
import com.example.data.remote.CinePulseJsonParser
import com.example.data.remote.QualityPlan
import com.example.data.remote.ServiceClip
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** MovieBox's "please update" clip is never taken for a film, an episode, a trailer or a short. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ServiceClipTest {
    private val clip = "https://macdn.aoneroom.com/other/2026/10/10/80da52722ee7de7a4303290af6783424.mp4"
    private fun file(name: String) = "https://bcdnw.hakunaymatata.com/resource/$name.mp4?sign=x&t=1"

    @Test fun playAnswerWithOnlyTheClipGivesNothing() {
        val (streams, _) = CinePulseJsonParser.parseStreams(
            """{"code":0,"data":{"streams":[{"format":"MP4","id":"1","url":"$clip","resolutions":"","size":"824720","duration":23}],"dash":[],"hls":[]}}"""
        )
        assertTrue(streams.isEmpty())
    }

    @Test fun everyRealQualityStaysBestFirstAndCanBeSaved() {
        val (streams, captions) = CinePulseJsonParser.parseStreams(
            """{"code":0,"data":{"downloads":[
              {"format":"MP4","id":"a","url":"${file("s360")}","resolution":360,"size":"175207369","duration":3647},
              {"format":"MP4","id":"b","url":"${file("s480")}","resolution":480,"size":"242180972","duration":3647},
              {"format":"MP4","id":"c","url":"${file("s720")}","resolution":720,"size":"481421053","duration":3647},
              {"format":"MP4","id":"n","url":"$clip","resolution":1080,"size":"824720","duration":23},
              {"format":"MP4","id":"d","url":"","resolution":1080,"size":"936084537","duration":3647,"vipLocked":true}],
              "captions":[{"id":"9","lan":"bn","lanName":"বাংলা","url":"https://cacdn.hakunaymatata.com/msubt/1.srt"}]}}"""
        )
        assertEquals(listOf("720p", "480p", "360p"), streams.map { it.quality })
        assertEquals(listOf("481421053", "242180972", "175207369"), streams.map { it.sizeText })
        assertTrue(streams.all { QualityPlan.save(it) == QualityPlan.Save.IN_APP && QualityPlan.watch(it) == QualityPlan.Watch.PLAYER })
        assertEquals(1, captions.size)
    }

    @Test fun aTrailerIsNeverTheFilmAndShortsDropTheClip() {
        fun page(url: String) = """{"data":{"subject":{"subjectId":"5","title":"Film","trailer":{"videoAddress":{"url":"$url","duration":23}}}}}"""
        val item = MediaItem(id = "5", title = "Film")
        assertTrue(CinePulseJsonParser.parseMediaDetail(page(clip), item).streams.isEmpty())
        assertTrue("its trailer would play in place of the film", CinePulseJsonParser.parseMediaDetail(page("https://macdn.aoneroom.com/media/vone/2025/1/t.mp4"), item).streams.isEmpty())
        fun row(id: Int, url: String) = """{"subjectId":"$id","title":"Film $id","trailer":{"videoAddress":{"url":"$url","duration":23}}}"""
        val reels = CinePulseJsonParser.parseDirectReels("""{"data":{"subjectList":[${row(1, clip)},${row(2, file("trailer"))}]}}""", true)
        assertEquals(listOf("2"), reels.map { it.subjectId })
    }

    @Test fun onlyMovieBoxClipsAreMeant() {
        assertTrue(ServiceClip.isOne(clip))
        assertTrue("another address", ServiceClip.isOne("https://macdn.aoneroom.com/notice/x.mp4", 23, 824720))
        assertFalse(ServiceClip.isOne("https://macdn.aoneroom.com/media/film.mp4", 3600, 500_000_000))
        assertFalse("a short drama part", ServiceClip.isOne(file("part"), 60, 4_000_000))
        assertFalse("no length given", ServiceClip.isOne(file("x")))
        assertFalse("another server", ServiceClip.isOne("https://cdn.example.com/other/film.mp4", 23, 800_000))
        assertFalse(ServiceClip.isOne("https://notaoneroom.com/other/film.mp4"))
        assertFalse(ServiceClip.isOne(""))
    }

    private fun s2(q: String, lang: String = "", format: String = "MP4") =
        com.example.data.model.StreamOption(id = q, label = "$q • Server 2", quality = q, url = "https://localhost/$q$lang$format", format = format, audioLanguage = lang)
    private fun start(sure: Boolean, dub: String, vararg l: com.example.data.model.StreamOption) =
        com.example.data.remote.Server2Client.startable(com.example.data.remote.Server2Client.Copy(l.toList(), sure), dub).map { it.quality }

    @Test fun anotherServerStartsOnlyWithTheSameVideoAndLanguage() {
        com.example.data.remote.MultiNet.pretend = false
        val bangla = arrayOf(s2("1080p", "Bangla"), s2("720p", "Bangla"), s2("480p", "Bangla"), s2("720p"), s2("Best Quality", "Bangla"))
        assertEquals(listOf("1080p", "720p"), start(true, "Bangla", *bangla))
        // Next to Server 1's own 480p it is the one that starts, as the film's own sound.
        val c1 = com.example.data.model.StreamOption(id = "c1", label = "480p", quality = "480p", url = "https://localhost/c1.mp4", format = "MP4")
        val mixed = com.example.data.remote.Server2Client.startable(com.example.data.remote.Server2Client.Copy(bangla.toList(), true), "Bangla") + c1
        assertEquals("1080p", com.example.ui.components.PremiumAccess.preferred(mixed)?.quality)
        assertEquals("not surely the same video", emptyList<String>(), start(false, "Bangla", *bangla))
        assertEquals("language not known", emptyList<String>(), start(true, "", *bangla))
        assertEquals("one link has other sound", emptyList<String>(), start(true, "Bangla", s2("1080p", "Bangla"), s2("720p", "Hindi + Bangla")))
        val film = com.example.data.model.MediaItem(id = "1", title = "Borbaad", country = "Bangladesh")
        assertEquals("Bangla", com.example.data.remote.Server2Client.knownLanguage(film))
        assertEquals("", com.example.data.remote.Server2Client.knownLanguage(film.copy(title = "RRR", country = "India")))
        assertEquals("Tamil", com.example.data.remote.Server2Client.knownLanguage(film.copy(title = "Leo [Tamil]", country = "India")))
        assertEquals("a dub hears its own language", listOf("1080p"), start(true, "Tamil", s2("1080p", "Tamil")))
        assertEquals(emptyList<String>(), start(true, "Tamil", s2("1080p", "Hindi")))
        assertEquals(emptyList<String>(), start(true, "Tamil", s2("1080p")))
    }
}
