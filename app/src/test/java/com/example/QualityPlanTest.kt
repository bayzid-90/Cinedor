package com.example

import com.example.data.model.MediaCategoryType
import com.example.data.model.MediaItem
import com.example.data.model.StreamOption
import com.example.data.remote.ConsoleSource
import com.example.data.remote.QualityPlan
import com.example.ui.components.PremiumAccess
import com.example.ui.components.QualityLadder
import com.example.ui.components.isDownloadable
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What the admin sets on the Quality page is what the app plays and offers to download. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w393dp-h1600dp-xxhdpi")
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
class QualityPlanTest {
    private fun s(server: Int, q: String, lang: String = "", format: String = "MP4", page: String = "") =
        StreamOption("$server$q$lang", "$q • Server $server", q, "https://x.test/$server/$q/$lang", format, lang, downloadPage = page)

    private val links = listOf(
        s(1, "720p"), s(1, "1080p"), s(1, "480p"), s(2, "1080p", "Hindi"), s(4, "720p HEVC", "Hindi"),
        s(3, "720p", "Hindi", "WEB"), s(1, "Auto", format = "HLS")
    )
    private fun film(title: String = "Kalki 2898 AD", year: String = "2024", source: String = "moviebox") =
        MediaItem(id = "1", title = title, year = year, mediaType = MediaCategoryType.MOVIE, source = source)

    private fun config(quality: String, more: String = "") =
        ConsoleSource.parse("""{"serversOn":{"server3":true,"server4":true,"server5":true}$more,"quality":{$quality}}""")!!

    private fun keys(l: List<StreamOption>) = l.map { QualityPlan.key(it) }
    private fun mark(item: MediaItem = film(), list: List<StreamOption> = links, movie: Boolean = true, s: Int = 0, e: Int = 0) =
        QualityPlan.mark(item, movie, s, e, list)

    @org.junit.Before fun onWifi() { com.example.data.remote.MultiNet.pretend = false }
    @After fun clear() {
        com.example.data.remote.MultiNet.pretend = null
        ConsoleSource.parse("{}")
        ConsoleSource.cacheDir = null
        // The Premium lock of one test doesn't reach the next.
        com.example.ui.components.RemoteConsole.javaClass.declaredMethods.first { it.name == "setConfig" }
            .apply { isAccessible = true }.invoke(com.example.ui.components.RemoteConsole, null)
    }

    @Test fun nothingChangesWithoutAPlan() {
        ConsoleSource.parse("{}")
        assertEquals(links, mark())
        assertEquals(links.first().url, PremiumAccess.preferred(mark())!!.url)
        assertFalse(QualityPlan.firstIsMissing(film(), true, 0, 0, links))
    }

    @Test fun theAdminsFirstOnePlaysFirst() {
        config(""""kalki 2898 ad":{"year":"2024","all":{"play":["2|1080p|hindi","1|480p|original"]}}""")
        val m = mark()
        assertEquals("2|1080p|hindi", QualityPlan.key(PremiumAccess.preferred(m)!!))
        assertEquals(listOf("2|1080p|hindi", "1|480p|original"), keys(m).take(2))
        // The player's quality list has the same order; nothing got lost.
        assertEquals(listOf("2|1080p|hindi", "1|480p|original"), keys(QualityLadder.choices(m, "").map { it.stream }).take(2))
        assertEquals(links.size, m.size)
    }

    @Test fun offMeansOffForThatListOnly() {
        config(""""kalki 2898 ad":{"all":{"play":["1|720p|original","1|1080p|original"],"playOff":["1|720p|original"],
            "save":["1|1080p|original","1|720p|original"],"saveOff":["1|1080p|original"]}}""")
        val m = mark()
        assertEquals("1|1080p|original", QualityPlan.key(PremiumAccess.preferred(m)!!))
        assertFalse("1|720p|original" in keys(QualityPlan.toWatch(m)))
        val files = keys(QualityPlan.toSave(m).filter { it.isDownloadable() })
        assertEquals("1|720p|original", files.first())
        assertFalse("1|1080p|original" in files)
    }

    @Test fun everythingOffStillPlays() {
        config(""""kalki 2898 ad":{"all":{"play":["1|720p|original"],"playOff":["1|720p|original"]}}""")
        assertEquals(1, QualityPlan.toWatch(mark(list = listOf(s(1, "720p")))).size)
    }

    @Test fun oneEpisodeWinsOverTheWholeSeries() {
        config(""""dark":{"series":true,"all":{"play":["1|1080p|original"]},"s1e2":{"play":["1|480p|original"]}}""")
        val dark = film("Dark", "2017").copy(mediaType = MediaCategoryType.SERIES)
        assertEquals("1|1080p|original", QualityPlan.key(mark(dark, movie = false, s = 1, e = 1).first()))
        assertEquals("1|480p|original", QualityPlan.key(mark(dark, movie = false, s = 1, e = 2).first()))
    }

    @Test fun namesOfOtherCopiesAndRenamedTitlesMatch() {
        config(""""kalki 2898 ad":{"year":"2024","all":{"play":["2|1080p|hindi"]}}""",
            ""","titleEdits":{"kalki 2898 ad":{"title":"Kalki Returns"}}""")
        for (t in listOf("Kalki 2898 AD [Hindi]", "Kalki 2898 AD (2024) Dual Audio WEB-DL 1080p", "Kalki Returns"))
            assertEquals(t, "2|1080p|hindi", QualityPlan.key(mark(film(t, source = "movielinkbd")).first()))
        // A remake with the same name isn't touched.
        assertTrue(mark(film(year = "1996")).none { it.isPlanned })
    }

    @Test fun anotherSpellingOfTheLanguageStillMatches() {
        config(""""kalki 2898 ad":{"all":{"play":["2|1080p|hindi","1|720p|original"],"playOff":["1|720p|original"]}}""")
        val m = mark(list = listOf(s(1, "720p", "Telugu"), s(2, "1080p", "Hindi Dub")))
        assertEquals("2|1080p|hindi dub", QualityPlan.key(m.first()))
        assertTrue(m.last().playOff)
    }

    @Test fun aDubKeepsItsLanguage() {
        config(""""kalki 2898 ad":{"all":{"play":["2|1080p|hindi","1|480p|original"]}}""")
        assertEquals("1|480p|original", QualityPlan.key(mark(film("Kalki 2898 AD [Bangla]")).first()))
    }

    @Test fun waitsOnlyWhenTheFirstOneIsOnAnotherServer() {
        config(""""kalki 2898 ad":{"all":{"play":["2|1080p|hindi","1|480p|original"]}}""")
        assertTrue(QualityPlan.firstIsMissing(film(), true, 0, 0, mark(list = links.filter { QualityPlan.serverOf(it) == 1 })))
        assertFalse(QualityPlan.firstIsMissing(film(), true, 0, 0, mark()))
        // A server that is off is never waited for.
        ConsoleSource.parse("""{"quality":{"kalki 2898 ad":{"all":{"play":["5|1080p|hindi"]}}}}""")
        assertFalse(QualityPlan.firstIsMissing(film(), true, 0, 0, mark(list = links.take(2))))
    }

    @Test fun premiumLimitStays() {
        val dir = java.io.File.createTempFile("cfg", "").apply { delete(); mkdirs() }
        java.io.File(dir, "console_config.json").writeText("""{"plans":{"enabled":true,"freeQuality":720},
            "quality":{"kalki 2898 ad":{"all":{"play":["1|1080p|original","1|480p|original"]}}}}""")
        ConsoleSource.cacheDir = dir
        com.example.ui.components.RemoteConsole.applySaved()
        assertTrue(PremiumAccess.isLocked(links[1]))
        assertEquals("1|480p|original", QualityPlan.key(PremiumAccess.preferred(mark())!!))
    }

    @get:org.junit.Rule val compose = androidx.compose.ui.test.junit4.createComposeRule()

    /** The download sheet itself: the admin's first file on top and picked, the one switched off gone. */
    @Test fun downloadSheetFollowsTheAdmin() {
        config(""""kalki 2898 ad":{"all":{"save":["1|480p|original","4|720p hevc|hindi","1|1080p|original"],"saveOff":["1|1080p|original"]}}""")
        compose.setContent {
            com.example.ui.components.MovieDownloadBody("Kalki 2898 AD", mark(), emptyList(), "", onDismiss = {})
        }
        fun top(t: String) = compose.onAllNodes(androidx.compose.ui.test.hasText(t)).fetchSemanticsNodes().minOf { it.positionInRoot.y }
        compose.waitForIdle()
        assertTrue(top("480p") < top("720p HEVC"))
        // The 1080p still there is Cinedor 2's own.
        assertEquals(1, compose.onAllNodes(androidx.compose.ui.test.hasText("1080p")).fetchSemanticsNodes().size)
    }

    @Test fun whatEachLinkCanDo() {
        fun what(o: StreamOption) = QualityPlan.watch(o) to QualityPlan.save(o)
        assertEquals(QualityPlan.Watch.PLAYER to QualityPlan.Save.IN_APP, what(links[0]))
        assertEquals(QualityPlan.Watch.NO to QualityPlan.Save.IN_APP, what(links[4]))
        assertEquals(QualityPlan.Watch.WEB_PAGE to QualityPlan.Save.NO, what(links[5]))
        assertEquals(QualityPlan.Watch.PLAYER to QualityPlan.Save.NO, what(links[6]))
        assertEquals(QualityPlan.Watch.NO to QualityPlan.Save.SITE_PAGE, what(s(4, "720p", format = "PAGE", page = "https://x.test/p")))
        assertNull(links[0].playRank)
    }
}
