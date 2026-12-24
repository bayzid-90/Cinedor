package com.example

import com.example.data.model.MediaCategoryType
import com.example.data.model.MediaItem
import com.example.data.remote.AddedTime
import com.example.data.remote.RecentFeed
import com.example.data.remote.TmdbPeople
import com.example.ui.screens.filmYears
import com.example.ui.screens.recentSections
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar

/** "Recently Added" and the actor pages: times, order and which film is which. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RecentAddedTest {
    private val hour = 3_600_000L
    private val now = Calendar.getInstance().apply { set(2026, 11, 24, 15, 0, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
    private fun film(id: String, at: Long = 0, date: String = "", title: String = id, src: String = "s", year: String = "2026", series: Boolean = false, note: String = "", lang: String = "") =
        MediaItem(id = id, title = title, source = src, year = year, addedAt = at, releaseDate = date, addedNote = note, languageBadge = lang,
            mediaType = if (series) MediaCategoryType.SERIES else MediaCategoryType.MOVIE)

    @Test fun timesInWords() {
        assertEquals("Just now", AddedTime.ago(now - 20_000, now))
        assertEquals("Just now", AddedTime.ago(now + 90_000, now))
        assertEquals("5m ago", AddedTime.ago(now - 5 * 60_000, now))
        assertEquals("2h ago", AddedTime.ago(now - 2 * hour, now))
        assertEquals("1 day ago", AddedTime.ago(now - 30 * hour, now))
        assertEquals("3 months ago", AddedTime.ago(now - 95 * 24 * hour, now))
        assertEquals("2 years ago", AddedTime.ago(now - 800 * 24 * hour, now))
        assertEquals("15 Oct 2026", AddedTime.day("2026-10-15"))
        assertEquals("", AddedTime.day("2026"))
        assertEquals(AddedTime.parseUtc("2026-12-24T07:27:28"), AddedTime.parseUtc("2026-12-24T07:27:28.123Z"))
        assertEquals(0L, AddedTime.parseUtc(""))
    }

    @Test fun episodePill() {
        assertEquals("S1 · Ep 1–14", AddedTime.episodes(film("a", note = "S01 | Ep 1-14 Completed")))
        assertEquals("S3 · Ep 1–5", AddedTime.episodes(film("a", title = "Beast Games (2026) S03 [Ep 01-05 ORG Hindi]")))
        assertEquals("Ep 7", AddedTime.episodes(film("a", note = "Ep 07 Added")))
        assertEquals("", AddedTime.episodes(film("a", title = "Epic Tales S")))
    }

    /** Two servers' pages come out as one list, newest first, across pieces, with nothing lost or twice. */
    @Test fun mergedListStaysInOrder() = runBlocking {
        fun pages(src: String, step: Long, first: Long) = (0 until 4).map { p -> (0 until 10).map { i -> film("$src$p-$i", now - (first + (p * 10 + i) * step), src = src) } }
        val a = pages("a", hour, 0)
        val b = pages("b", 7 * hour, 30 * 60_000)
        val feed = RecentFeed(listOf(
            RecentFeed.Source("a", true) { a.getOrElse(it - 1) { emptyList() } },
            RecentFeed.Source("b", true) { b.getOrElse(it - 1) { emptyList() } },
            RecentFeed.Source("c", false) { if (it == 1) listOf(film("old", date = "2026-12-20"), film("later", date = "2027-01-20"), film("older", date = "2025-01-02")) else emptyList() },
            RecentFeed.Source("broken", true) { error("down") }
        ), { now })
        val got = ArrayList<MediaItem>()
        var rounds = 0
        while (!feed.ended && rounds++ < 40) got += feed.next()
        assertTrue(feed.ended)
        assertEquals(82, got.size)
        assertEquals(got.size, got.map { it.id }.toSet().size)
        assertTrue(got.none { it.id == "later" })
        val times = got.map(AddedTime::of)
        assertEquals(times.sortedDescending(), times)
    }

    /** An old title pinned to the top doesn't come first and doesn't let later pages slip in above. */
    @Test fun pinnedTitle() = runBlocking {
        val p1 = listOf(film("pin", now - 900 * hour)) + (1..9).map { film("n$it", now - it * hour) }
        val p2 = (10..18).map { film("n$it", now - it * hour) }
        val feed = RecentFeed(listOf(RecentFeed.Source("a", true) { listOf(p1, p2).getOrElse(it - 1) { emptyList() } }), { now })
        val got = ArrayList<MediaItem>(); while (!feed.ended) got += feed.next(5)
        assertEquals((1..18).map { "n$it" } + "pin", got.map { it.id })
    }

    @Test fun sectionsAndChips() {
        val all = listOf(
            film("t", now - hour), film("y", now - 20 * hour), film("w", now - 90 * hour, series = true),
            film("m", date = "2026-12-01", lang = "Bangla"), film("e", date = "2025-12-01", lang = "Hindi"))
        assertEquals(listOf("Today", "Yesterday", "This week", "This month", "Earlier"), recentSections(all, "All", now).map { it.first })
        assertEquals(listOf("w"), recentSections(all, "Series", now).flatMap { it.second }.map { it.id })
        assertEquals(4, recentSections(all, "Movies", now).sumOf { it.second.size })
        assertEquals(listOf("m"), recentSections(all, "Bangla", now).flatMap { it.second }.map { it.id })
        assertEquals(listOf("e"), recentSections(all, "Hindi", now).flatMap { it.second }.map { it.id })
    }

    @Test fun actorsFilmsByYear() {
        val f = listOf(film("a", date = "2025-03-01", year = "2025"), film("b", date = "2026-05-01"), film("c", date = "2026-08-01", series = true))
        assertEquals(listOf("2026" to listOf("c", "b"), "2025" to listOf("a")), filmYears(f, "All", true).map { it.first to it.second.map { m -> m.id } })
        assertEquals(listOf("2025", "2026"), filmYears(f, "All", false).map { it.first })
        assertEquals(listOf("c"), filmYears(f, "Series", true).flatMap { it.second }.map { it.id })
    }

    /** The right film opens, never one that only looks like it. */
    @Test fun sameFilmOnTheServers() {
        val want = film("x", title = "Toofan", year = "2024")
        assertEquals("ok", TmdbPeople.match(want, listOf(film("no", title = "Toofan", year = "2021"), film("ok", title = "Toofan (2024) Bangla Full HD", year = "2024")))?.id)
        assertNull(TmdbPeople.match(want, listOf(film("no", title = "Toofan Returns", year = "2024"), film("s", title = "Toofan", year = "2024", series = true))))
        assertEquals("ok", TmdbPeople.match(film("x", title = "Dard", year = "2024"), listOf(film("ok", title = "Dard / Dorod (2024)", year = "2024")))?.id)
        assertEquals("ok", TmdbPeople.match(film("x", title = "Antaratma", year = "2025"), listOf(film("ok", title = "Antoratma (2025)", year = "2025")))?.id)
        assertEquals("ok", TmdbPeople.match(film("x", title = "Dorod", year = "2024"), listOf(film("ok", title = "Dard / Dorod (2024) Full HD", year = "2024")))?.id)
        assertEquals("ok", TmdbPeople.match(film("x", title = "Leader: Amie Bangladesh", year = "2023"), listOf(film("ok", title = "Leader: Amie Bangladesh (2023) হারবাল", year = "2023")))?.id)
        assertNull(TmdbPeople.match(film("x", title = "King", year = "2024"), listOf(film("no", title = "Kong", year = "2024"))))
    }
}
