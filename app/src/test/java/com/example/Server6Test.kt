package com.example

import com.example.data.remote.*
import org.junit.Assert.*
import org.junit.Test

/** Cinedor 6: names, episodes and which part of a season file an episode is. */
class Server6Test {
    private fun t(raw: String, path: String = "movies/x") = Server6Client.readTitle(path, raw)!!

    @Test fun names() {
        assertEquals("Inception [Hindi]", t("Inception (2010) Hindi Dubbed WEB-DL – 1080P – 720p").title)
        assertEquals("Baby Driver", t("Baby Driver (2017) Dual Audio [Hindi – English] BluRay").title)
        assertEquals("Siccin 4 [Bangla]", t("Siccin 4 / Sijjin 4 (2017) Bangla Dubbed ORG FILMSOO WEB-DL").title)
        val hp = t("Harry Potter (2026) S01EP01-02 Hindi Dubbed JioHostar WEB-DL", "tvshows/harry-potter")
        assertEquals("Harry Potter S01 [Hindi]", hp.title); assertEquals(1..2, hp.episodes)
        assertEquals("Beast Games World Champions S03 [Hindi]", t("Beast Games World Champions (2026) Hindi Dubbed Seaosn 3 Complete AMZN", "tvshows/b").title)
        assertEquals(1..140, t("Bachelor Point (2025) S05-[Epi 01-140] BongoBD WEB.DL 1080p", "tvshows/b").episodes)
        assertTrue(t("[18+] My Stepson Is Evil (2019) English BluRay").adult)
        assertNull(t("Panchayat (2022) Hindi Season 2 Complete WEB-DL", "tvshows/p").episodes)
    }

    @Test fun episodesOfAFile() {
        assertEquals(135..140, Server6Client.episodesIn("Bachelor Point (2025) S05E135-140 Bangla 720p.mkv"))
        assertEquals(10..10, Server6Client.episodesIn("Dark S01E10 Dual Audio 720p.mkv"))
        assertEquals(1..1, Server6Client.episodesIn("Sacred Jewel (2026) S01E01-720 Hindi 720p.mkv"))
        assertNull(Server6Client.episodesIn("The Madness (2024) S01 Hindi Netflix 720p.mkv"))
    }

    @Test fun wrongFileIsDropped() {
        fun f(n: String) = Server6Client.VideoFile("480p", "https://x/" + java.net.URLEncoder.encode(n, "UTF-8").replace("+", "%20"))
        val post = t("Avatar (2009) Dual Audio [Hindi ORG EXTENDED] BluRay")
        val ok = Server6Client.ofTitle(post, listOf(f("MLHBD-Avatar (2009) Dual Audio 720p.mkv"), f("Bound to Happen (2026) S01 Dual Audio 480p.mkv")))
        assertEquals(1, ok.size)
        assertEquals(1, Server6Client.ofTitle(t("The Devil’s Hour (2026) S03 Hindi", "tvshows/d"), listOf(f("The Devil's Hour (2026) S03 Hindi.mkv"))).size)
    }

    @Test fun partOfFile() {
        val bytes = javaClass.classLoader!!.getResourceAsStream("season.mkv")!!.readBytes()
        val head = MkvHead { from, size -> bytes.drop(from.toInt()).take(size).toByteArray() }
        assertTrue(head.load()); assertEquals(9000.0, head.lengthMs.toDouble(), 250.0); assertEquals(listOf(0L, 2000L, 5000L), head.chapters.map { it.startMs })
        assertEquals(FilePart.Part(2000, 5000), FilePart.find(2, 3, head.lengthMs, head.chapters, listOf(9, 9, 9)))
        // No chapters: running times stretched to the file, a little early and late.
        assertEquals(FilePart.Part(560_000, 1_840_000), FilePart.find(2, 3, 3_600_000, emptyList(), listOf(10, 20, 30), margin = 40_000))
        assertEquals(0L, FilePart.find(1, 3, 3_600_000, emptyList(), emptyList())!!.startMs); assertNull(FilePart.find(4, 3, 1, emptyList(), emptyList()))
        // End credits that stop near there: the episode starts right after them.
        assertEquals(FilePart.Part(707_000, 1_700_000), FilePart.find(2, 3, 3_600_000, emptyList(), listOf(10, 20, 30), listOf(100_000, 710_000, 1_700_000)))
        // A season still coming out: two of three episodes are in the file.
        assertEquals(0L, FilePart.find(2, 3, 2_400_000, emptyList(), listOf(20, 20, 20))!!.endMs); assertNull(FilePart.find(3, 3, 2_400_000, emptyList(), listOf(20, 20, 20)))
        // 10 minutes of film, 1 minute of credits, film again.
        val t = (0L..1200).map { it * 1000 }; var at = 0L; val p = t.map { at += if (it in 600_000 until 660_000) 20_000 else 200_000; at }
        assertEquals(1, MkvHead.quietEnds(t, p).size); assertEquals(660_000.0, MkvHead.quietEnds(t, p).single().toDouble(), 6_000.0)
        val u = FilePart.put("https://x/a.mkv", 2000, 5000); assertEquals("https://x/a.mkv#t=2,5", u); assertEquals(FilePart.Part(2000, 5000), FilePart.of(u)); assertEquals("https://x/a.mkv", FilePart.whole(u))
        assertNull(FilePart.of("https://x/live.m3u8#cinedor-s2"))
    }
}
