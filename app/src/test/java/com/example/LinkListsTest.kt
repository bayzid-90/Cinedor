package com.example

import com.example.data.model.StreamOption
import com.example.data.remote.FilePart
import com.example.ui.components.*
import org.junit.Assert.*
import org.junit.Test

/** Which links the Download list and the player's menus show, their order and the servers' names. */
class LinkListsTest {
    private var n = 0
    private fun f(q: String, s: Int, lang: String = "Hindi", size: String = "", url: String = "https://x.test/${n++}.mkv", page: String = "", save: Int? = null, format: String = "MKV") =
        StreamOption(id = "$n", label = "$q • Server $s", quality = q, url = if (page.isEmpty()) url else "", format = format, audioLanguage = lang, sizeText = size, downloadPage = page, saveRank = save)
    private fun names(l: List<LinkLists.Server>) = l.map { "${it.name}=${it.number}x${it.rows.size}" }
    private fun sizes(s: LinkLists.Server) = s.rows.map { it.stream.sizeText }

    @Test fun everyFileIsListed() {
        // Three 1080p of one server and language: three rows (it was one).
        val l = LinkLists.toSave((1..15).map { f("1080p", 2, size = "$it.5 GB") })
        assertEquals(15, LinkLists.servers(l).single().rows.size)
    }

    @Test fun mostFilesFirstWithNoGapInTheNames() {
        val l = listOf(f("720p", 1), f("1080p", 6), f("720p", 6), f("480p", 6), f("1080p", 7), f("720p", 7), f("1080p", 9))
        assertEquals(listOf("Cinedor 1=6x3", "Cinedor 2=7x2", "Cinedor 3=1x1", "Cinedor 4=9x1"), names(LinkLists.servers(l)))
        // Server 6 switched off: the others move up. 9 is one added in the Admin app.
        assertEquals(listOf("Cinedor 1=7x2", "Cinedor 2=1x1", "Cinedor 3=9x1"), names(LinkLists.servers(l.filterNot { "Server 6" in it.label })))
        assertEquals(mapOf(1 to "Cinedor 1", 6 to "Cinedor 2", 9 to "Cinedor 3"), LinkLists.names(listOf(9, 1, 6, 1)))
    }

    @Test fun biggestFirstAndUnknownSizesAfterTheirQuality() {
        val l = listOf(f("480p", 2, size = "430 MB"), f("1080p", 2, size = ""), f("1080p", 2, size = "1.6 GB"), f("2160p", 2, size = "14.2 GB"), f("1080p", 2, size = "4402341478"), f("720p", 2, size = ""))
        val r = LinkLists.servers(l).single().rows
        assertEquals(listOf("2160p", "1080p", "1080p", "1080p", "720p", "480p"), r.map { it.title })
        assertEquals("4402341478", r[1].stream.sizeText); assertEquals("", r[3].stream.sizeText)
        assertEquals(1536L shl 20, LinkLists.bytes("1.5 GB")); assertEquals(0L, LinkLists.bytes("HD"))
    }

    @Test fun theAdminsOrderWins() {
        val l = listOf(f("1080p", 2, size = "2 GB"), f("720p", 2, size = "1 GB"), f("480p", 7, size = "400 MB", save = 0), f("360p", 2, size = "200 MB", save = 2))
        val s = LinkLists.servers(l)
        assertEquals(listOf(7, 2), s.map { it.number }); assertEquals("200 MB", sizes(s[1]).first())
    }

    @Test fun languages() {
        val l = listOf(f("1080p", 2, "Hindi + English"), f("1080p", 2, "Bengali"), f("720p", 2, ""), f("480p", 2, "Dual Audio"), f("360p", 2, "Hindi"))
        assertEquals(listOf("Hindi", "Bangla", "English"), LinkLists.languages(l))
        val (hindi, unknown) = LinkLists.inLanguage(l, "Hindi")
        assertEquals(listOf("1080p", "360p"), hindi.map { it.quality }); assertEquals("Not hidden, listed apart", listOf("720p", "480p"), unknown.map { it.quality })
        assertEquals(listOf("1080p"), LinkLists.inLanguage(l, "English").first.map { it.quality })
        assertEquals(5, LinkLists.inLanguage(l, null).first.size)
    }

    @Test fun oneFileAskedTwiceIsOneRow() {
        val a = f("1080p", 2, url = "https://x.test/a.mkv?sign=1"); val again = f("1080p", 2, url = "https://x.test/a.mkv?sign=2")
        val other = f("1080p", 2, url = "https://x.test/b.mkv?sign=1"); val byId = f("1080p", 2, url = "https://x.test/get?id=1"); val byId2 = f("1080p", 2, url = "https://x.test/get?id=2")
        assertEquals(listOf(a, other, byId, byId2), LinkLists.merge(listOf(a, byId), listOf(again, other, byId2)).sortedBy { listOf(a, other, byId, byId2).indexOf(it) })
        // The same words for the size in one answer are still two files.
        assertEquals(2, LinkLists.merge(listOf(f("720p", 2, size = "1.2 GB"), f("720p", 2, size = "1.2 GB"))).size)
        // Two addresses with the very same length are one file.
        val x = f("720p", 2); val y = f("720p", 2)
        assertEquals(1, LinkLists.servers(listOf(x, y), { 5_000L }, { 5_000L }).single().rows.size)
    }

    @Test fun pagesAreListedToo() {
        val l = LinkLists.toSave(listOf(f("1080p", 3, page = "https://p.test/1"), f("Auto", 1, url = "https://x.test/a.m3u8", format = "HLS"), f("720p", 1)))
        assertEquals("A stream can't be saved", listOf("1080p", "720p"), l.map { it.quality }); assertTrue(LinkLists.isPage(l[0]))
    }

    @Test fun otherEpisodesGetTheSameKindOfFile() {
        val want = LinkLists.like(f("1080p", 6, "Hindi", "620 MB"))
        val same = f("1080p", 6, "Hindi", "600 MB")
        assertEquals(same, LinkLists.pick(listOf(f("1080p", 6, "Hindi", "2.1 GB"), same, f("1080p", 2, "Hindi", "620 MB"), f("1080p", 6, "English", "620 MB")), want))
        val elsewhere = f("1080p", 2, "Hindi")
        assertEquals("Same quality on another server", elsewhere, LinkLists.pick(listOf(f("720p", 6, "Hindi"), elsewhere), want))
        val lower = f("720p", 7, "Hindi")
        assertEquals(lower, LinkLists.pick(listOf(f("1080p", 6, "English"), lower), want))
        assertNull("Never another language", LinkLists.pick(listOf(f("1080p", 6, "English"), f("720p", 2, "Bangla")), want))
        val pack = f("1080p", 6, "Hindi", url = FilePart.put("https://x.test/s.mkv", 1000, 2000)); val own = f("1080p", 2, "Hindi")
        assertEquals("Its own file before a whole season", own, LinkLists.pick(listOf(pack, own), want))
        assertEquals(pack, LinkLists.pick(listOf(pack, own), LinkLists.like(pack)))
        assertTrue(LinkLists.hasSame(listOf(same), want)); assertFalse(LinkLists.hasSame(listOf(elsewhere), want))
    }

    @Test fun watching() {
        val now = f("720p", 6); val hd = f("1080p", 2); val hd6 = f("1080p", 6); val hevc = f("1080p HEVC", 6); val bangla = f("2160p", 2, "Bangla"); val auto = f("Auto", 7, url = "https://x.test/m.m3u8", format = "HLS")
        val all = listOf(now, hd, hevc, hd6, bangla, auto); val pool = LinkLists.sameSound(all, now)
        assertFalse("Only what sounds the same", bangla in pool)
        assertEquals("The server that plays now, plain before HEVC", hd6, LinkLists.linkFor(pool, 1080, now)); assertEquals(auto, LinkLists.linkFor(pool, 0, now))
        assertNull(LinkLists.linkFor(pool, 2160, now))
        val s = LinkLists.sources(pool, all); assertEquals(listOf("Cinedor 1=6x3", "Cinedor 2=2x1", "Cinedor 3=7x1"), names(s))
        assertEquals("The closest it has", hd, LinkLists.fromServer(s[1], 720, false, now)); assertEquals(auto, LinkLists.fromServer(s[2], 720, false, now))
    }

    @Test fun everySoundOnce() {
        fun t(l: String, on: Boolean) = PlayerTrackOption(l, l, true, on, 0, 0)
        val playing = f("1080p", 1, "Hindi")
        val s = LinkLists.sounds(listOf(t("Hindi", true), t("English", false), t("Spanish", false)), listOf(playing), playing, listOf("Original", "Hindi", "English", "Tamil"), "Hindi")
        assertEquals(listOf("Original", "Hindi", "Tamil", "English", "Spanish"), s.map { it.name }); assertEquals(listOf("Hindi"), s.filter { it.on }.map { it.name })
        assertNotNull("The one inside is used first", s.first { it.name == "English" }.track); assertEquals("Tamil", s.first { it.name == "Tamil" }.dub)
        val two = LinkLists.sounds(emptyList(), listOf(playing, f("720p", 2, "Bangla")), playing, emptyList(), "")
        assertEquals(listOf("Hindi", "Bangla"), two.map { it.name }); assertEquals("Hindi", two.single { it.on }.name)
        assertEquals(1, LinkLists.sounds(emptyList(), listOf(playing), playing, emptyList(), "").size)
    }

    @Test fun theLanguageThatIsHeard() {
        fun t(l: String, on: Boolean) = PlayerTrackOption(l, l, true, on, 0, 0)
        val none = emptyList<String>(); val dubs = listOf("Original", "Hindi", "Bangla")
        assertEquals("Bangla", LinkLists.heard(emptyList(), f("1080p", 1, "Bangla"), none, "")); assertEquals("Hindi", LinkLists.heard(listOf(t("Hindi", true), t("English", false)), f("1080p", 1, "Hindi + English"), dubs, "Original"))
        assertNull("Not told yet", LinkLists.heard(emptyList(), f("1080p", 1, "Hindi + English"), dubs, "Original")); assertNull(LinkLists.heard(emptyList(), f("1080p", 1, ""), none, "Original"))
        assertNull(LinkLists.heard(listOf(t("Track 1", true), t("Track 2", false)), f("1080p", 1, "Dual Audio"), none, "")); assertEquals("Bangla", LinkLists.heard(emptyList(), f("1080p", 1, ""), dubs, "Bangla"))
        assertEquals("Portuguese", LinkLists.heard(emptyList(), f("1080p", 1, "Brazilian Portuguese"), none, "")); assertNull(LinkLists.heard(emptyList(), null, none, ""))
    }

    @Test fun wideFilmsKeepTheirName() { assertEquals(1080, pictureHeight(1920, 800)); assertEquals(1080, pictureHeight(1440, 1080)); assertEquals(720, pictureHeight(720, 1280)); assertEquals(0, pictureHeight(0, 0)) }
}
