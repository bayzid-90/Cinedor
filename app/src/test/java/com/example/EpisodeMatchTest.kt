package com.example

import com.example.data.model.MediaCategoryType
import com.example.data.model.MediaItem
import com.example.data.remote.Server2Client
import com.example.data.remote.ServiceClip
import org.junit.Assert.*
import org.junit.Test

/** An episode never plays a film, nor another season. */
class EpisodeMatchTest {
    private fun post(id: String, title: String, year: String) = MediaItem(id = id, title = title, year = year, posterUrl = "", source = "movielinkbd",
        mediaType = if (id.startsWith("/movie/")) MediaCategoryType.MOVIE else MediaCategoryType.SERIES)
    private fun find(title: String, year: String, series: Boolean, season: Int, vararg p: MediaItem) = Server2Client.samePost(p.toList(), title, year, series, season)?.id

    @Test fun swat() {
        val film = post("/movie/1", "S.W.A.T.: Under Siege (2017)", "2017"); val exiles = post("/series/2", "S.W.A.T. Exiles (2026) S01 Completed", "2026")
        assertNull(find("S.W.A.T. [Hindi] S1–S8", "2017", true, 1, film, exiles, post("/movie/3", "S.W.A.T. (2017)", "2017")))
        assertEquals("/series/4", find("S.W.A.T. [Hindi] S1–S8", "2017", true, 1, film, post("/series/4", "S.W.A.T. (2017) S01", "2017")))
        assertEquals("/movie/1", find("S.W.A.T.: Under Siege", "2017", false, 0, film))
    }
    @Test fun rightSeason() {
        val s5 = post("/series/5", "Money Heist - S05", ""); val s1 = post("/series/1", "Money Heist (2017) S01", "2017"); val all = post("/series/9", "Money Heist (2017) S01-S03", "2017")
        assertNull(find("Money Heist", "2017", true, 1, s5)); assertEquals("/series/1", find("Money Heist", "2017", true, 1, s5, s1)); assertEquals("/series/9", find("Money Heist", "2017", true, 2, s5, s1, all))
    }
    @Test fun yearOfAnotherSeasonAndHalfSeasons() {
        assertEquals("/series/1", find("The Rookie S8", "2026", true, 2, post("/series/1", "The Rookie (2018) Season 1-8 Completed", "2018")))
        assertNull("a remake", find("One Piece", "1999", true, 1, post("/series/1", "One Piece (2023) S01", "2023")))
        assertEquals("/series/5", find("Money Heist S1-S5", "2017", true, 5, post("/series/5", "Money Heist - Season 5 Vol Part 2", "")))
    }
    @Test fun filmsStillMatchLongerNames() = assertEquals("/movie/7", find("Baahubali 2", "2017", false, 0, post("/movie/7", "Baahubali 2: The Conclusion (2017)", "2017")))

    @Test fun noticeIsSeen() {
        assertTrue(ServiceClip.isIn("""{"streams":[{"url":"https://macdn.aoneroom.com/other/2026/10/10/80.mp4","duration":23}]}"""))
        assertFalse(ServiceClip.isIn("""{"streams":[{"url":"https://bcdn.hakunaymatata.com/resource/a.mp4","duration":3000}]}"""))
    }
}
