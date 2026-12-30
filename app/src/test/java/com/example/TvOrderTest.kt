package com.example

import com.example.data.model.MediaItem
import com.example.data.model.StreamOption
import com.example.data.remote.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TvOrderTest {
    private fun o(q: String, server: Int, lang: String = "", format: String = "MP4", url: String = "https://x.com/$q$server$lang$format") =
        StreamOption(id = url, label = "$q • Server $server", quality = q, url = url, format = format, audioLanguage = lang)
    private val film = MediaItem(id = "1", title = "Inception", posterUrl = "")

    @Test fun ownSoundThenAutoThenBiggest() {
        val got = TvOrder.of(film, listOf(o("720p", 8, "French"), o("4K", 2, "English"), o("720p", 8, "English"), o("1080p", 8, "English"), o("Auto", 2, "Hindi + English", "HLS"), o("1080p", 8, "Tamil")))
        assertEquals(listOf("Auto2", "1080p8", "720p8", "4K2"), got.take(4).map { it.quality + QualityPlan.serverOf(it) })
        assertTrue(got.takeLast(2).all { it.audioLanguage in listOf("French", "Tamil") })
    }

    @Test fun hindiFilmDoesNotStartInSpanish() {
        val got = TvOrder.of(film.copy(title = "3 Idiots"), listOf(o("1080p", 8, "Esla"), o("720p", 8, "Hindi"), o("480p", 8, "Hindi")))
        assertEquals("Hindi", got.first().audioLanguage)
    }

    @Test fun openedDubFirst() {
        val got = TvOrder.of(film.copy(title = "Inception [Hindi]"), listOf(o("1080p", 8, "English"), o("480p", 6, "Hindi")))
        assertEquals("Hindi", got.first().audioLanguage)
    }

    @Test fun noticeAndWhatTvCannotPlayAreLeftOut() {
        val got = TvOrder.of(film, listOf(o("1080p", 1, url = "https://macdn.aoneroom.com/other/2025/12/25/a.mp4"), o("1080p", 3, format = Server3Client.FORMAT_WEB), o("720p", 4), o("360p", 8)))
        assertEquals(listOf("360p"), got.map { it.quality })
    }

    @Test fun adminOrderWins() {
        val got = TvOrder.of(film, listOf(o("Auto", 2, "English", "HLS").copy(playRank = 4), o("480p", 8, "Tamil").copy(playRank = 0), o("720p", 8).copy(playRank = 1, playOff = true)))
        assertEquals(listOf("480p", "Auto"), got.map { it.quality })
    }

    @Test fun movieBoxOffersAreNoFilms() {
        assertTrue(CinePulseJsonParser.isSiteAd(MediaItem(id = "0", title = "MEGA SALE", posterUrl = "", detailPath = "type=/member/MemberActivity")))
        assertFalse(CinePulseJsonParser.isSiteAd(film))
    }

    @Test fun tvFollowsTheAdminServersButNotWebPages() {
        val json = """{"serversOn":{"server3":true,"server4":true,"server5":true,"server6":true,"server7":false},
            "apiServers":[{"n":8,"name":"A","link":"https://a.example.com/find","key":"k","on":true}]}"""
        try {
            ConsoleSource.parse(json, ConsoleSource.Platform.TV)
            assertFalse(Server3Client.allowed || Server4Client.allowed || Server5Client.allowed || Server7Client.allowed)
            assertTrue(Server6Client.allowed && ApiServers.isOn(8))
            ConsoleSource.parse(json, ConsoleSource.Platform.PHONE)
            assertTrue(Server3Client.allowed && Server4Client.allowed && Server5Client.allowed)
        } finally { ConsoleSource.parse("{}") }
    }
}
