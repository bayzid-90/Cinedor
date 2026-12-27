package com.example

import com.example.data.model.*
import com.example.data.remote.*
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** New titles wait for the Admin panel, and nothing can ever get stuck. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class WaitingTest {
    private val start = 1_790_000_000_000L
    private val min = 60_000L; private val hour = 60 * min
    private var t = start
    private fun film(title: String, at: Long = 0, src: String = "bdhd", type: MediaCategoryType = MediaCategoryType.MOVIE, note: String = "", adult: Boolean = false) =
        MediaItem(id = "$src$title", title = title, posterUrl = "https://a.b/p.jpg", source = src, mediaType = type, addedAt = at, addedNote = note, genres = if (adult) listOf("Adult") else emptyList())
    private fun set(more: String = "", auto: Boolean = true, on: Boolean = true) =
        Waiting.update(JSONObject("""{"on":$on,"since":$start,"auto":$auto,"minutes":5,"day":true${if (more.isBlank()) "" else ",$more"}}"""))
    private fun sec(ms: Long) = ms / 1000

    @Before fun up() { t = start; Waiting.now = { t }; Server4Client.allowed = true; Server6Client.allowed = true; TitleEdits.update(null) }
    @After fun down() { Waiting.update(null); Waiting.now = System::currentTimeMillis; TitleEdits.update(null); ApiServers.configure(null) }

    @Test fun withoutSettingsEverythingShows() {
        val f = film("Dune", start + min)
        Waiting.update(null); assertTrue(Waiting.visible(f))
        set(on = false); assertTrue(Waiting.visible(f))
        Waiting.update(JSONObject("""{"on":"x","servers":7,"ok":[],"no":"?"}""")); assertTrue(Waiting.visible(f))
    }

    @Test fun autoLetsATitleInAfterFiveMinutes() {
        set(); val f = film("Dune", start + min); t = start + 2 * min
        assertFalse(Waiting.visible(f)); assertTrue("Old titles stay", Waiting.visible(film("Moana", start - hour)))
        assertTrue("No time known", Waiting.visible(film("Moana 2", 0, "moviebox")))
        t = start + 6 * min; assertTrue(Waiting.visible(f))
    }

    @Test fun byHandWaitsForTheAdminButNeverLongerThanADay() {
        set(auto = false); val f = film("Dune (2026)", start + min); t = start + 5 * hour
        assertFalse(Waiting.visible(f)); assertEquals(1, TitleVersions.collapse(listOf(f, film("Moana", 5))).size)
        set("\"ok\":{\"${Waiting.key(f)}\":${sec(t)}}", auto = false)
        assertTrue(Waiting.visible(f)); assertTrue("Another server's copy from before", Waiting.visible(film("Dune", start + hour, "filmsoo")))
        val dub = film("Dune [Hindi]", t + hour); t += 2 * hour
        assertFalse("A new Dub waits on its own", Waiting.visible(dub)); assertTrue(Waiting.visible(f))
        set(auto = false); t = start + 25 * hour; assertTrue("Forgotten", Waiting.visible(f))
    }

    @Test fun oneServerByHandAndTheAdultZone() {
        set("\"servers\":{\"4\":\"hand\"}"); t = start + hour
        assertFalse(Waiting.visible(film("Dune", start + min))); assertTrue(Waiting.visible(film("Dune", start + min, "filmsoo")))
        assertFalse("18+ waits for a hand", Waiting.visible(film("X", start + min, "filmsoo", adult = true)))
        set("\"servers\":{\"18\":\"auto\"}"); assertTrue(Waiting.visible(film("X", start + min, "filmsoo", adult = true)))
    }

    @Test fun newEpisodesGoStraightIn() {
        set(auto = false); t = start + hour
        val tv = MediaCategoryType.SERIES
        assertTrue(Waiting.visible(film("Dark (2017) S02 [Ep 01-08 Completed]", start + min, "movielinkbd", tv)))
        assertTrue(Waiting.visible(film("Dark S02", start + min, "filmsoo", tv)))
        assertFalse("A first episode is a new series", Waiting.visible(film("Dark S03 [Ep 01 Added]", start + min, "movielinkbd", tv)))
        assertFalse("This site dates a series once", Waiting.visible(film("Dark S02", start + min, "bdhd", tv)))
    }

    @Test fun leftOutHeldAndSetTimes() {
        val f = film("Dune", start - hour); val hindi = film("Dune [Hindi]", start - hour, "filmsoo")
        set("\"no\":{\"${Waiting.copyKey(hindi)}\":${sec(start)}}")
        assertTrue(Waiting.visible(f)); assertFalse(Waiting.visible(hindi)); assertTrue("The series of that name", Waiting.visible(film("Dune", 5, type = MediaCategoryType.SERIES)))
        val links = listOf(StreamOption("a", "720p • Server 6", "720p", "https://a.b/1.mp4", audioLanguage = "Hindi"), StreamOption("b", "720p • Server 2", "720p", "https://a.b/2.mp4"))
        assertEquals(listOf("b"), Waiting.links(f, links).map { it.id }); assertEquals("Better one than none", 1, Waiting.links(f, links.take(1)).size)
        set("\"no\":{\"${Waiting.key(f)}\":${sec(start)}}"); assertFalse(Waiting.visible(f)); assertFalse(Waiting.visible(hindi))
        set("\"at\":{\"${Waiting.key(f)}\":${sec(start + hour)}}"); assertFalse(Waiting.visible(f)); t = start + hour; assertTrue(Waiting.visible(f))
        t = start; val one = film("Mantis", 0, "moviebox")
        set("\"held\":{\"${Waiting.copyKey(one)}\":${sec(start)}}"); assertFalse(Waiting.visible(one)); t = start + 25 * hour; assertTrue(Waiting.visible(one))
        t = start + hour; set("\"held\":{\"${Waiting.copyKey(one)}\":${sec(start)}},\"ok\":{\"${Waiting.key(one)}\":${sec(start + min)}}"); assertTrue(Waiting.visible(one))
    }

    @Test fun aRenamedTitleKeepsItsPlaceAndEveryServerGetsTheEdit() {
        TitleEdits.update(JSONObject("""{"dune":{"title":"Dune Three","year":"2026","type":"Series","language":"Hindi","rating":"8.4"}}"""))
        val shown = TitleVersions.collapse(listOf(film("Dune", 5))).single()
        assertEquals("Dune Three", shown.title); assertEquals("2026", shown.year); assertEquals("8.4", shown.rating)
        assertEquals("A film stays a film", MediaCategoryType.MOVIE, shown.mediaType)
        assertEquals("dune|m", Waiting.key(shown))
        TitleEdits.update(JSONObject("""{"dune":{"hidden":true}}""")); assertTrue(TitleVersions.collapse(listOf(film("Dune", 5))).isEmpty())
    }

    @Test fun anApiServersNewListComesByItself() = runBlocking {
        ApiServers.configure(org.json.JSONArray("""[{"n":8,"name":"Mine","link":"https://one.example/find","news":"https://one.example/new","on":true}]"""))
        val old = ApiServers.send
        ApiServers.send = { url, _ -> ApiServers.Reply(200, if (url.endsWith("/new")) """{"items":[{"title":"Money Heist","year":"2017","type":"series","language":"Hindi","poster":"https://one.example/p.jpg","added":"2026-12-24T07:27:28Z","seasons":[{"season":1,"episodes":3}]},{"title":"No poster"}]}""" else "{}") }
        try {
            val m = ApiServers.newest().single()
            assertEquals(8, TitleVersions.serverOf(m)); assertEquals("Hindi", TitleVersions.languageOf(m)); assertTrue(m.isSeriesLike); assertTrue(m.addedAt > 0)
            assertEquals(3, ApiServers.detail(m).seasons.single().episodes.size)
            assertEquals("Money Heist", ApiServers.askFor(m, false, 1, 2).title)
        } finally { ApiServers.send = old }
    }
}
