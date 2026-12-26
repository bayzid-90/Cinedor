package com.example

import com.example.data.model.*
import com.example.data.remote.*
import com.example.ui.viewmodel.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** While MovieBox gives no videos: titles with one come first, empty ones stay away for a day, and it all goes back by itself. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class VideoFirstTest {
    private var n = 0
    private fun mb(t: String, year: String = "2020") = MediaItem(id = "${9000 + n++}", title = t, year = year, source = "moviebox", mediaType = MediaCategoryType.SERIES)
    private fun s2(t: String, year: String = "2020") = MediaItem(id = "/drama/${n++}", title = t, year = year, source = "movielinkbd", mediaType = MediaCategoryType.SERIES)
    private fun names(l: List<MediaItem>) = l.map { it.title }
    @Before @After fun clean() = VideoFirst.reset()

    @Test fun titlesWithAVideoComeFirst() {
        val a = mb("Zorvaq One"); val b = s2("Zorvaq Two"); val c = mb("Zorvaq Three"); val d = s2("Zorvaq Four")
        assertEquals(listOf("Zorvaq Two", "Zorvaq Four", "Zorvaq One", "Zorvaq Three"), names(VideoFirst.arrange(listOf(a, b, c, d))))
        // MovieBox's own copy of a title Server 2 has too plays from there.
        TitleVersions.remember(listOf(s2("Zorvaq Three")))
        assertEquals("Zorvaq One", VideoFirst.arrange(listOf(a, b, c, d)).last().title)
    }

    @Test fun goesBackByItselfWhenMovieBoxGivesVideos() = runBlocking {
        val l = listOf(mb("Qelbar One"), s2("Qelbar Two"), mb("Qelbar Three"))
        VideoFirst.looked(l[0], video = false, sure = true)
        assertEquals(listOf("Qelbar Two", "Qelbar Three"), names(VideoFirst.arrange(l)))
        val v = VideoFirst.version.value
        VideoFirst.check({ listOf(mb("x"), mb("y"), mb("z")) }) { VideoFirst.movieBoxSaid(it.id, true); true }
        assertFalse(VideoFirst.closed); assertTrue(VideoFirst.version.value > v)
        assertEquals(names(l), names(VideoFirst.arrange(l)))
        // One bad title changes nothing, several do.
        VideoFirst.movieBoxSaid("1", false); VideoFirst.movieBoxSaid("1", false); VideoFirst.movieBoxSaid("2", false); assertFalse(VideoFirst.closed)
        VideoFirst.movieBoxSaid("3", false); assertTrue(VideoFirst.closed)
        VideoFirst.movieBoxSaid("4", true); assertTrue(VideoFirst.closed); VideoFirst.movieBoxSaid("5", true); assertFalse(VideoFirst.closed)
    }

    @Test fun anEmptyTitleIsAwayForOneDay() {
        val a = mb("Mivlok One"); val b = mb("Mivlok Two"); var t = 1_000_000_000L; VideoFirst.now = { t }
        VideoFirst.looked(a, video = false, sure = false); assertEquals(2, VideoFirst.visible(listOf(a, b)).size)
        VideoFirst.looked(a, video = false, sure = true); assertEquals(listOf("Mivlok Two"), names(VideoFirst.visible(listOf(a, b))))
        t += 25 * 60 * 60_000L; assertEquals(2, VideoFirst.visible(listOf(a, b)).size)
        VideoFirst.looked(b, video = true, sure = true); VideoFirst.looked(b, video = false, sure = true); assertFalse(VideoFirst.hidden(b))
    }

    @Test fun anEmptyTitleOfServerSixToo() {
        val a = MediaItem(id = "s6:a", title = "Wexlom One", year = "2020", source = Server6Client.SOURCE, mediaType = MediaCategoryType.SERIES)
        Server6Client.allowed = true; TitleVersions.remember(listOf(a))
        VideoFirst.looked(a, video = false, sure = true); assertTrue(VideoFirst.hidden(a)); assertFalse(VideoFirst.hidden(mb("Wexlom One"))); Server6Client.allowed = false
    }

    @Test fun dramasMovieBoxNamesAreFoundOnServerTwo() = runBlocking {
        val a = mb("Yundrel One"); val b = mb("Yundrel Two"); val c = mb("Yundrel Three"); var asked = 0; var told = 0
        suspend fun look() = VideoFirst.findOnTwo(listOf(a, b, c), 10, { asked++; when (it.id) { a.id -> true; b.id -> false; else -> null } }) { told++ }
        look(); assertEquals(1, told); assertTrue(VideoFirst.hasVideo(a)); assertFalse(VideoFirst.hasVideo(b))
        // Only the one that got no answer is asked again.
        val before = asked; look(); assertEquals(before + 1, asked)
    }

    @Test fun remembersOnThePhone() {
        val d = java.nio.file.Files.createTempDirectory("vf").toFile(); val a = mb("Tundrik One")
        VideoFirst.init(d); VideoFirst.looked(a, video = false, sure = true); VideoFirst.reset(closed = false); VideoFirst.init(d)
        assertTrue(VideoFirst.closed); assertTrue(VideoFirst.hidden(a)); assertTrue(File(d, "video_first.json").exists())
    }

    @Test fun aGrowingPageNeverPutsAnythingAbove() {
        val p = VideoFirst.Page { it.title }
        val mbs = (1..5).map { mb("Hapzul M$it") }; val good = (1..10).map { s2("Hapzul G$it") }
        assertEquals(0, p.add(mbs).size)
        assertEquals(names(good), names(p.add(good, done = true)))
        // Next page brings nothing that plays: the waiting ones come now, below.
        assertEquals(names(good + mbs), names(p.add(emptyList(), done = true)))
        val more = (11..20).map { s2("Hapzul G$it") }
        assertEquals(names(good + mbs + more), names(p.add(more, done = true)))
        // MovieBox open: everything comes in the servers' order.
        VideoFirst.reset(closed = false); val q = VideoFirst.Page { it.title }
        assertEquals(names(mbs + good), names(q.add(mbs + good)))
    }

    @Test fun homeRowsButNotComingSoon() {
        val a = mb("Brelko One"); val b = s2("Brelko Two"); val f = HomeFeed(sections = listOf(HomeSection("x", "X", listOf(a, b))), upcomingItems = listOf(a, b))
        val st = HomeUiState(feedState = UiState.Success(f), ranking = listOf(a, b)).folded(); val g = (st.feedState as UiState.Success).data
        assertEquals("Brelko Two", g.sections[0].items[0].title); assertEquals("Brelko Two", st.ranking[0].title); assertEquals("Brelko One", g.upcomingItems[0].title)
    }
}
