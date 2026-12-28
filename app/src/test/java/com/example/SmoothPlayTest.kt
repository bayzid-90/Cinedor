package com.example

import com.example.data.model.*
import com.example.data.remote.*
import com.example.ui.components.*
import kotlinx.coroutines.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The language picked is the one heard, on every server; and the right size for the internet comes next. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SmoothPlayTest {
    private fun f(q: String, server: Int, lang: String, format: String = "MP4") = StreamOption(id = "$server$q$lang$format", label = "$q • Server $server", quality = q, url = "https://s$server.example/$q-$lang.${if (format == "HLS") "m3u8" else "mp4"}", format = format, audioLanguage = lang)
    private fun copy(id: String, title: String, source: String) = MediaItem(id = id, title = title, source = source, mediaType = MediaCategoryType.MOVIE)
    @After fun down() { SoundPick.reset(); MultiNet.pretend = null; PlayCalm.start() }
    @org.junit.Before fun up() { MultiNet.pretend = false }

    @Test fun thePickedLanguageNeverGivesAnotherOne() {
        val auto = f("Auto", 2, "Hindi + English", "HLS"); val small = f("480p", 2, "Hindi"); val big = f("1080p", 2, "Hindi"); val tamil = f("1080p", 6, "Tamil"); val api = f("720p", 8, "Bangla")
        val all = listOf(small, auto, big, tamil, api)
        assertEquals("Tamil plays, not the same video again", tamil.url, SoundPick.link(all, "Tamil", auto)!!.url)
        assertEquals("A server added in the Admin app works the same", api.url, SoundPick.link(all, "Bangla", auto)!!.url)
        assertNull("Nobody has it", SoundPick.link(all, "Telugu", auto)); assertNull(SoundPick.link(emptyList(), "Hindi", auto))
        assertEquals("It is inside this video already", auto.url, SoundPick.link(all, "Hindi", auto)!!.url); assertEquals(auto.url, SoundPick.link(all, "Original", auto)!!.url)
        val dub = f("Auto", 6, "Tamil", "HLS"); assertEquals("Auto stays Auto", dub.url, SoundPick.link(all + dub, "Tamil", auto)!!.url)
        assertEquals("1080p stays 1080p", big.url, SoundPick.link(listOf(small, big), "Hindi", tamil)!!.url)
        assertEquals("Never down to 480p from Auto", big.url, SoundPick.link(listOf(small, big), "Hindi", dub)!!.url); assertEquals(big.url, QualityLadder.pick(listOf(small, big), 0)!!.url)
        // A copy's own server doesn't always name the language: it is the copy's.
        val plain = f("720p", 6, ""); assertEquals(plain.url, SoundPick.link(listOf(plain), "Hindi", auto, copy("1", "Dune [Hindi]", Server6Client.SOURCE))!!.url)
        assertNull(SoundPick.link(listOf(f("720p", 2, "")), "Hindi", auto, copy("1", "Dune [Hindi]", Server6Client.SOURCE)))
        val dual = f("Auto", 3, "Dual Audio", "HLS"); assertEquals("May have it", dual.url, SoundPick.link(listOf(dual), "Hindi", auto)!!.url); assertNull("Heard already", SoundPick.link(listOf(dual), "Hindi", dual))
    }

    @Test fun onlyLanguagesWithAVideoAreListed() {
        val now = copy("1", "Dune", "moviebox"); val s1 = copy("2", "Dune [Tamil]", "moviebox"); val s2 = copy("/dune", "Dune [Hindi]", Server2Client.SOURCE); val api = copy("9", "Dune [Bangla]", "api8")
        val all = listOf(now, s1, s2, api)
        assertEquals(listOf(now, s2, api), SoundPick.real(all, now, true)); assertEquals(all, SoundPick.real(all, now, false))
        assertEquals(listOf(now, s1, api), SoundPick.real(all, now, false, setOf(SoundPick.keyOf(s2))))
        // The menu: what is inside the video changes at once, a link that is here plays, the opened copy's own dead name is gone.
        val auto = f("Auto", 2, "Hindi + Telugu", "HLS"); val tamil = f("720p", 6, "Tamil")
        val t = listOf(PlayerTrackOption("a", "Hindi", true, true, 0, 0), PlayerTrackOption("b", "Telugu", true, false, 0, 1))
        val menu = LinkLists.sounds(t, listOf(auto, tamil), auto, listOf("Original", "Bangla"), "Original")
        assertEquals(listOf("Hindi", "Tamil", "Telugu", "Bangla"), menu.map { it.name }); assertEquals("Hindi", menu.single { it.on }.name)
        assertEquals(tamil.url, menu[1].stream!!.url); assertNotNull(menu[2].track); assertEquals("Bangla", menu[3].dub)
        // Changed to the Tamil file: Tamil is ticked, though the opened copy is another.
        assertEquals("Tamil", LinkLists.sounds(emptyList(), listOf(auto, tamil), tamil, listOf("Original", "Bangla"), "Original").single { it.on }.name)
    }

    @Test fun aHeavyFileGivesWay() {
        val a = f("Auto", 2, "Hindi", "HLS"); val l = listOf(f("1080p", 2, "Hindi"), f("720p", 6, "Hindi"), f("480p", 2, "Tamil"))
        assertEquals("720p", StuckVideo.lighter(l, l[0])!!.quality); assertEquals(a.url, StuckVideo.lighter(l + a, l[0])!!.url); assertNull("Never another language", StuckVideo.lighter(l, l[1])); assertNull(StuckVideo.lighter(l, a))
        // Mobile data: what adapts first, else 720p at most.
        assertEquals("720p", PremiumAccess.quickest(l, true)!!.quality); assertEquals("1080p", PremiumAccess.quickest(l, false)!!.quality); assertEquals(a.url, PremiumAccess.quickest(l + a, true)!!.url)
        assertEquals("Only a big one: it still plays", "1080p", PremiumAccess.quickest(l.take(1), true)!!.quality)
    }

    @Test fun theSizeFollowsWhatItReallyNeeds() {
        val index = "#EXTM3U\n" + (1..20).joinToString("\n") { "#EXTINF:12.0,\n#EXT-X-BYTERANGE:${if (it > 15) 8_250_000 else 3_000_000}@0\nv.mp4" } + "\n#EXT-X-ENDLIST"
        val (rate, sec) = PlaylistWarmer.measure(index)!!; assertEquals(5_500_000, rate); assertEquals(12.0, sec, .01); assertNull(PlaylistWarmer.measure("#EXTM3U\n#EXTINF:6,\na.ts"))
        val z = PlaylistWarmer.Sizes(mapOf(2_900_000 to 5_500_000, 1_500_000 to 2_000_000, 800_000 to 500_000), 12.0); val d = listOf(2_900_000, 1_500_000, 800_000)
        assertEquals("After a skip the smallest comes first, on fast internet too", 2, SteadyRule.pick(0, d, z, 50_000_000, 0))
        assertEquals("Then up", 0, SteadyRule.pick(0, d, z, 50_000_000, 10_000)); assertEquals("5 Mbps can't bring 1080p in time", 1, SteadyRule.pick(0, d, z, 5_000_000, 12_000))
        assertEquals(2, SteadyRule.pick(1, d, z, 2_000_000, 8_000)); assertTrue(SteadyRule.need(2_900_000, null) > 2_900_000 * 1.3)
    }

    /** The player's own chooser, asked the way the player asks it. */
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    @Test fun thePlayerStartsSmallClimbsAndStartsSmallAgainAfterASkip() {
        fun fmt(h: Int, b: Int) = androidx.media3.common.Format.Builder().setWidth(h * 16 / 9).setHeight(h).setPeakBitrate(b).setSampleMimeType("video/avc").build()
        val group = androidx.media3.common.TrackGroup(fmt(480, 800_000), fmt(720, 1_500_000), fmt(1080, 2_900_000))
        var speed = 20_000_000L
        val meter = object : androidx.media3.exoplayer.upstream.BandwidthMeter {
            override fun getBitrateEstimate() = speed
            override fun getTransferListener() = null
            override fun addEventListener(h: android.os.Handler, l: androidx.media3.exoplayer.upstream.BandwidthMeter.EventListener) = Unit
            override fun removeEventListener(l: androidx.media3.exoplayer.upstream.BandwidthMeter.EventListener) = Unit
        }
        val z = PlaylistWarmer.Sizes(mapOf(2_900_000 to 4_300_000, 1_500_000 to 1_800_000, 800_000 to 500_000), 12.0)
        val t = SteadySelection(group, intArrayOf(0, 1, 2), 0, meter, emptyList(), { z }, {})
        val none = Array(3) { androidx.media3.exoplayer.source.chunk.MediaChunkIterator.EMPTY }
        fun at(ahead: Int): Int { t.updateSelectedTrack(0, ahead * 1_000_000L, 9_000_000_000L, mutableListOf(), none); return t.selectedFormat.height }
        t.enable(); assertEquals(480, t.selectedFormat.height)
        assertEquals(480, at(0)); assertEquals(1080, at(11)); assertEquals("A skip", 480, at(0)); assertEquals(1080, at(11))
        speed = 5_000_000; assertEquals("Enough in hand: it stays", 1080, at(30)); assertEquals("1080p would stop here", 720, at(20)); speed = 1_000_000; assertEquals(480, at(20))
    }

    @Test fun lookingAheadWaitsForTheVideo() = runBlocking {
        PlayCalm.start(); val j = async { PlayCalm.wait(20) }; delay(150); assertTrue(j.isActive); PlayCalm.report(true, 7_000); withTimeout(2_000) { j.await() }
        MultiNet.pretend = true; val m = async { PlayCalm.wait(20) }; delay(150); assertTrue("Mobile data: more in hand first", m.isActive); PlayCalm.report(true, 16_000); withTimeout(2_000) { m.await() }
        MultiNet.pretend = false; PlayCalm.start(); withTimeout(9_000) { PlayCalm.wait(2_000) }
    }
}
