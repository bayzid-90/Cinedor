package com.example

import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.example.music.*
import com.example.ui.components.*
import com.example.ui.screens.*
import com.example.ui.theme.*
import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w393dp-h852dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MusicPageTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private val realAsk = MusicSource.ask
    private val realFilm = com.example.data.remote.SongFilms.ask
    private val asked = mutableListOf<String>()
    private val art = System.getenv("MUSIC_ART")

    private fun songs(vararg s: Triple<String, String, String>) = JSONObject().put("songs", JSONArray().apply {
        s.forEachIndexed { i, (t, c, p) -> put(JSONObject().put("id", "video_${t.hashCode().toUInt()}").put("title", t).put("channel", c).put("thumb", art?.let { "file://$it/$p.jpg" } ?: "").put("sec", 200 + i)) }
    }).toString()

    @Before fun set() {
        // Answers another test kept on the disk.
        MusicSource::class.java.getDeclaredField("dir").apply { isAccessible = true }.let { d -> (d.get(MusicSource) as? File)?.listFiles()?.forEach { it.delete() } }
        MusicSource.forget(); com.example.data.remote.SongFilms.forget()
        com.example.data.remote.SongFilms.ask = { n -> if (n != "Brahmāstra") emptyList() else listOf(JSONObject().put("id", 7).put("title", "Brahmāstra Part One: Shiva").put("original_language", "hi").put("poster_path", "/p.jpg").put("release_date", "2022-09-09").put("vote_count", 900)) }
        MusicSource.ask = { p ->
            synchronized(asked) { asked += p }
            when {
                p == "/songs?lang=bn" -> songs(Triple("Dushtu Kokil | Toofan | Shakib Khan (Official Video)", "Chorki", "toofan_b"), Triple("ও প্রিয়তমা | Priyotoma", "Tiger Media", "priyo_b"), Triple("চাঁদ মামা", "SVF", "borbaad_b"), Triple("Golden", "Sony Music", "kpop_b"))
                p == "/songs?lang=hi" -> songs(Triple("Saiyaara", "Faheem Abdullah", "guitar_b"), Triple("Kesariya - Brahmāstra | Ranbir Kapoor | Pritam", "Arijit Singh", "brahma_b"), Triple("Tum Hi Ho", "Arijit Singh", "aashiqui_b"), Triple("Chaleya", "Arijit Singh, Shilpa Rao", "jawan_b"), Triple("Bekhayali", "Sachet Tandon", "kabir_b"), Triple("Deewani Mastani", "Shreya Ghoshal", "bajirao_b"), *Array(8) { Triple("Song ${it + 7}", "Singer", "titanic_b") })
                p.startsWith("/new") -> songs(Triple("New one", "Label", "pathaan_b"), Triple("New two", "Label", "jawan_b"))
                p.startsWith("/artist") -> songs(Triple("Kesariya", "Arijit Singh", "brahma_b"), Triple("Chaleya", "Arijit Singh", "jawan_b"))
                p.startsWith("/search") -> songs(Triple("Found it", "Somebody", "titanic_b"))
                else -> null
            }
        }
    }
    @After fun back() { MusicSource.ask = realAsk; com.example.data.remote.SongFilms.ask = realFilm; SleepTimer.set(0); MusicStage.spot = null; MusicPage.openFilm = null; MusicApi.ask = null; MusicPlayer.stop(); ThemeState.current = CinedorPalettes[DEFAULT_THEME_INDEX] }

    private fun shot(n: String) {
        val dir = System.getenv("SCREENSHOT_DIR") ?: return
        Thread.sleep(500); rule.waitForIdle()
rule.activityRule.scenario.onActivity { a -> val v = a.window.decorView; val b = android.graphics.Bitmap.createBitmap(v.width, v.height, android.graphics.Bitmap.Config.ARGB_8888); v.draw(android.graphics.Canvas(b)); File(dir, "music_$n.png").outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 90, it) } }
    }
    private fun wait(t: String) = try { rule.waitUntil(8000) { Thread.sleep(20); rule.onAllNodesWithText(t).fetchSemanticsNodes().isNotEmpty() } } catch (e: Throwable) {
        throw AssertionError("No $t on the page: " + rule.onAllNodes(hasText("", substring = true)).fetchSemanticsNodes().map { n -> n.config.firstOrNull { it.key.name == "Text" }?.value.toString() } + " asked " + asked)
    }

    @Test fun namesAreShort() {
        assertEquals("Kesariya - Brahmāstra", MusicSource.songName("Kesariya - Brahmāstra | Ranbir Kapoor | Pritam"))
        assertEquals("Jhoome Jo Pathaan", MusicSource.songName("Jhoome Jo Pathaan Song | Shah Rukh Khan").removeSuffix(" Song"))
        assertEquals("Tum Hi Ho", MusicSource.songName("Full Video: Tum Hi Ho | Aashiqui 2")); assertEquals("Tum Hi Ho", MusicSource.songName("\"Tum Hi Ho\"".trim('"') + " Official Video"))
        assertEquals("Shape of You", MusicSource.songName("Shape of You (Official Music Video) [4K]")); assertEquals("Official", MusicSource.songName("Official"))
        assertEquals("Love Me (feat. X)", MusicSource.songName("Love Me (feat. X) (Lyrics)")); assertEquals("দুষ্টু কোকিল", MusicSource.songName("দুষ্টু কোকিল । তুফান"))
        assertEquals("Dil Tujhpe Fida", MusicSource.songName("New Song 2026 | New Hindi Song | Dil Tujhpe Fida | Salman Khan")); assertEquals("ए पहुना", MusicSource.songName("#Video | ए पहुना | New")); assertEquals("New Song", MusicSource.songName("New Song"))
        assertEquals("Guzaara", MusicSource.songName("Guzaara 8K Video Song | T")); assertEquals("Kesariya", MusicSource.songName("Kesariya - 8K/4K Music Video | X"))
        assertEquals("New Rules" to "Dua Lipa", MusicSource.names("Dua Lipa - New Rules (Official Music Video)", "DuaLipaVEVO")); assertEquals("Kesariya - Love" to "T-Series", MusicSource.names("Kesariya - Love", "T-Series"))
        assertEquals("EdSheeran", MusicSource.singer("EdSheeranVEVO")); assertEquals("Arijit Singh", MusicSource.singer("Arijit Singh - Topic"))
        assertTrue(MusicSource.parse("""{"songs":[{"id":"');alert(1)","title":"x"}]}""").isEmpty()); assertTrue(MusicSource.parse("<html>").isEmpty())
        val page = youTubePage("abc'x", "PL\"x"); assertFalse(page.contains("videoId")); assertFalse(page.contains("listType")); assertTrue(youTubePage("dQw4w9WgXcQ", null).contains("videoId:'dQw4w9WgXcQ'"))
        // A YouTube song is kept with the favourites like any other.
        val t = MusicSource.parse(songs(Triple("A", "B", "c"))).first(); assertEquals(t.copy(full = ""), Track.fromJson(t.toJson())); assertTrue(t.isYouTube)
    }

    @Test fun pagesAndMenu() {
        var closed = 0; ThemeState.current = CinedorPalettes.first { !it.isDark && it.accent.red > 0.7f }
        rule.setContent { CinePulseTheme { Box(Modifier.fillMaxSize()) { MusicScreen { closed++ }; MusicStageHost(112.dp) } } }
        wait("Dushtu Kokil"); assertTrue(MusicPage.open); assertFalse(MusicPage.playing); shot("1_bangla")
        rule.onNodeWithText("Hindi").performClick(); wait("Tum Hi Ho"); shot("2_hindi")
        to(hasText("Song 11")); shot("2_hindi_end"); rule.onNodeWithTag("music_list").performScrollToIndex(0)
        MusicLibrary.toggleFavorite(rule.activity, MusicSource.parse(MusicSource.ask("/songs?lang=hi")).first { it.title.startsWith("Kesariya") }); assertEquals("Kesariya - Brahmāstra", MusicLibrary.favorites.first().title)
        rule.onNodeWithTag("music_new").performClick(); wait("New two"); shot("3_new")
        rule.onNodeWithTag("music_artists").performClick(); wait("Habib Wahid"); shot("4_artists")
        rule.onNodeWithText("Habib Wahid").performClick(); wait("Chaleya"); shot("5_artist"); assertTrue(asked.any { it == "/artist?name=Habib+Wahid" })
        rule.onNodeWithContentDescription("Back").performClick(); wait("Bangla")
        rule.onNodeWithTag("music_favourites").performClick(); wait("Kesariya - Brahmāstra"); shot("6_favourites")
        rule.onNodeWithContentDescription("Search").performClick(); rule.onNodeWithTag("music_search").performTextInput("found")
        wait("Found it"); shot("7_search"); assertEquals(1, asked.count { it.startsWith("/search?q=found") })
        rule.onNodeWithContentDescription("Back").performClick(); rule.onNodeWithTag("music_songs").performClick(); rule.waitForIdle()
        // A petal turns to the top and its song is the one the ball plays.
        rule.onNodeWithTag("petal_1").performClick(); rule.waitForIdle(); shot("2_hindi_petal"); assertFalse(MusicPage.playing)
        assertTrue(box("petal_1").center.y < box("petal_4").center.y); rule.onNode(hasContentDescription("Play") and hasAnyAncestor(hasTestTag("music_flower")), true).performClick(); rule.waitForIdle()
        assertTrue(MusicPage.playing); rule.onNodeWithTag("music_player").assertExists(); assertEquals("Kesariya - Brahmāstra", MusicLibrary.recent.first().title)
        rule.onNodeWithContentDescription("Next").performClick(); rule.waitForIdle(); assertEquals("Tum Hi Ho", MusicLibrary.recent.first().title)
        rule.onNodeWithContentDescription("Previous").performClick(); rule.waitForIdle(); assertEquals("Kesariya - Brahmāstra", MusicLibrary.recent.first().title)
        rule.onNodeWithContentDescription("Close").performClick(); rule.waitForIdle(); assertFalse(MusicPage.playing)
        // Back: the same video goes on in the card, nothing starts again; another song takes its place in it.
        val web = web(); val video = box("music_video"); val card = box("music_mini"); val menu = box("music_songs")
        assertTrue("$video", video.height >= 200 * 3 && video.width >= 200 * 3 && video.width <= 210 * 3); assertTrue("$video $card", video.bottom <= card.top); assertTrue("$card $menu", card.bottom <= menu.top + 60)
        // Pulled by the bar both go together wherever the finger goes, and stay there; never off the screen; the song goes on.
        fun pull(x: Float, y: Float) { rule.onNodeWithTag("music_mini").performTouchInput { down(center); repeat(12) { moveBy(androidx.compose.ui.geometry.Offset(x / 12, y / 12)) }; up() }; rule.waitForIdle() }
        fun whole(why: String) { val a = box("music_float"); assertTrue("$why $a", a.left >= 0 && a.top >= 0 && a.right <= 393 * 3 && a.bottom <= 852 * 3); val v = box("music_video"); val b = box("music_mini"); assertTrue("$why $v $b", v.bottom <= b.top && a.contains(v.center) && v.width >= 600 && v.height >= 600); assertSame(web, web()); assertNotNull(MusicStage.open) }
        pull(-400f, -900f); val moved = box("music_video"); assertTrue("$video $moved", moved.left < video.left - 300 && moved.top < video.top - 800); whole("up left"); shot("8_bar_moved")
        pull(250f, 300f); assertTrue(box("music_video").let { it.left > moved.left + 180 && it.top > moved.top + 220 }); whole("back a little")
        for ((x, y) in listOf(-5000f to 0f, 0f to -5000f, 5000f to 0f, 0f to 5000f)) { pull(x, y); whole("$x $y") }
        rule.runOnUiThread { MusicStage.spot = null }; rule.waitForIdle(); assertEquals(video, box("music_video"))
        assertTrue("No button over the video", rule.onAllNodesWithContentDescription("Pause").fetchSemanticsNodes().all { it.boundsInRoot.top >= video.bottom })
        shot("8_mini"); rule.onNodeWithTag("music_songs").assertExists()
        rule.runOnUiThread { val q = MusicStage.open!!.queue; MusicStage.play(q, 0) }; rule.waitForIdle(); assertTrue(MusicPage.playing); assertSame(web, web()); assertEquals("Saiyaara", MusicLibrary.recent.first().title)
        // Sound first: the video is small in the petals; Video makes it big in the same player, Audio small again.
        val small = box("music_video"); assertTrue("$small", small.width in 600f..620f && small.height in 600f..620f); box("music_photo").let { assertTrue("$it $small", it.bottom < small.top && it.center.x in 560f..620f) }; assertTrue(small.bottom <= 852 * 3); shot("8_audio")
        rule.onNodeWithTag("music_Video").performClick(); rule.waitForIdle(); val large = box("music_video"); assertTrue("$large", large.width > 1050 && large.height < 640); assertSame(web, web()); shot("8_video")
        rule.onNodeWithTag("music_Audio").performClick(); rule.waitForIdle(); assertEquals(small, box("music_video")); assertSame(web, web())
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; rule.waitForIdle(); assertFalse(MusicPage.playing); assertNotNull(MusicStage.open); assertSame(web, web()); assertEquals(0, closed)
        rule.onNode(hasText("Saiyaara") and hasAnyAncestor(hasTestTag("music_mini")), true).performTouchInput { click() }; rule.waitForIdle(); assertTrue("A tap makes it big", MusicPage.playing)
        rule.runOnUiThread { MusicStage.shrink() }; rule.waitForIdle()
        // A film starts: the song ends. ✕ does the same.
        rule.runOnUiThread { MusicPlayer.pauseForVideo() }; rule.waitForIdle(); assertNull(MusicStage.open); rule.onNodeWithTag("music_video").assertDoesNotExist()
        rule.runOnUiThread { MusicStage.play(listOf(Track("yt_a", "A", "B", "", "yt:abcdefgh")), 0); MusicStage.shrink() }; rule.waitForIdle()
        rule.onNodeWithTag("mini_close").performClick(); rule.waitForIdle(); assertNull(MusicStage.open); assertFalse(MusicStage.video)
        rule.onNodeWithContentDescription("Back").performClick(); assertEquals(1, closed)
    }
    private fun to(m: SemanticsMatcher) = rule.onNodeWithTag("music_list").performScrollToNode(m)

    @Test fun topMoodFilmsAndAgain() {
        ThemeState.current = CinedorPalettes.first { !it.isDark && it.accent.red > 0.7f }; var film: com.example.data.model.MediaItem? = null
        rule.setContent { CinePulseTheme { Box(Modifier.fillMaxSize()) { MusicScreen { }; MusicStageHost(112.dp) } } }
        MusicPage.openFilm = { film = it }; rule.runOnUiThread { MusicLibrary.clearRecent(rule.activity) }
        wait("Dushtu Kokil"); rule.onNodeWithText("Hindi").performClick(); wait("Tum Hi Ho")
        to(hasTestTag("mood_SAD")); rule.onNodeWithText("Play again").assertDoesNotExist(); rule.onNodeWithTag("mood_SAD").performClick(); wait("Found it"); assertTrue("$asked", asked.contains("/search?q=hindi+sad+song")); shot("10_mood")
        rule.onNodeWithContentDescription("Back").performClick(); rule.waitForIdle(); rule.onNodeWithText("Mood").assertExists()
        to(hasText("Top 10")); rule.onNodeWithText("See all").performClick(); wait("Bekhayali"); rule.onNodeWithTag("music_shelf").performScrollToNode(hasText("Song 10")); rule.onNodeWithText("Song 11").assertDoesNotExist()
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; rule.waitForIdle()
        to(hasText("Songs from films")); to(hasTestTag("music_films")); wait("Brahmāstra Part One: Shiva"); shot("11_films")
        rule.onNodeWithContentDescription("Open the film").performClick(); assertEquals("tmdb_person", film?.source); assertEquals("2022", film?.year)
        rule.onNodeWithText("Brahmāstra Part One: Shiva").performTouchInput { click() }; rule.waitForIdle(); assertTrue(MusicPage.playing); assertEquals("Kesariya - Brahmāstra", MusicLibrary.recent.first().title)
        rule.runOnUiThread { MusicStage.close() }; rule.waitForIdle(); to(hasText("Play again")); rule.onNodeWithText("Clear").assertExists()
    }

    @Test fun shuffleRepeatAndTimer() {
        rule.setContent { CinePulseTheme { Box(Modifier.fillMaxSize()) { MusicStageHost(112.dp) } } }
        val q = List(12) { Track("yt_$it", "Song $it", "S", "", "yt:abcdefgh$it") }
        rule.runOnUiThread { MusicStage.play(q, 3) }; rule.waitForIdle(); val web = web()
        fun next() = rule.onNodeWithTag("music_next").onChildren().fetchSemanticsNodes().first().config.firstOrNull { it.key.name == "Text" }?.value.toString()
        assertTrue(next(), next().contains("Song 4")); rule.onNodeWithText("Up next").assertExists()
        rule.onNodeWithContentDescription("Shuffle").performClick(); rule.waitForIdle(); assertEquals("Song 3", MusicLibrary.recent.first().title); assertEquals(q.toSet(), MusicStage.open!!.queue.toSet()); assertEquals("yt_3", MusicStage.open!!.queue.first().id)
        rule.onNodeWithContentDescription("Next").performClick(); rule.waitForIdle(); val now = MusicStage.open!!.queue[1]; assertEquals(now, MusicLibrary.recent.first())
        rule.onNodeWithContentDescription("Shuffle").performClick(); rule.waitForIdle(); assertEquals(q, MusicStage.open!!.queue); val after = q[(q.indexOf(now) + 1) % 12].title; assertTrue(next().contains(after))
        // A song of the list is picked; it goes into the same player.
        rule.onNodeWithText(after).performTouchInput { click(androidx.compose.ui.geometry.Offset(width * .15f, height / 2f)) }; rule.waitForIdle(); assertEquals(after, MusicLibrary.recent.first().title); assertSame(web, web())
        rule.onNodeWithContentDescription("Repeat").performClick(); assertTrue(MusicStage.repeatOne)
        rule.onNodeWithContentDescription("Sleep timer").performClick(); rule.waitForIdle(); rule.onNodeWithTag("music_timer").assertExists(); rule.onNodeWithText("15 min").performClick(); rule.waitForIdle()
        assertEquals(15, SleepTimer.picked); rule.onNodeWithTag("music_timer").assertDoesNotExist()
        var hushed = 0; val real = MusicStage.hush; MusicStage.hush = { hushed++ }
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMinutes(14)); assertEquals(0, hushed)
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMinutes(2)); assertEquals(1, hushed); assertEquals(0, SleepTimer.picked); MusicStage.hush = real
        SleepTimer.set(SleepTimer.SONG); assertTrue(SleepTimer.songEnded()); assertFalse(SleepTimer.songEnded())
        rule.onNodeWithContentDescription("Small window").performClick(); rule.waitForIdle(); assertFalse(MusicStage.big); assertNotNull(MusicStage.open)
    }

    /** Ai's page has its writing field at the bottom: the small song starts at the top. */
    @Test fun smallSongAtTheTop() {
        rule.setContent { CinePulseTheme { Box(Modifier.fillMaxSize()) { MusicStageHost(112.dp, atTop = true) } } }
        rule.runOnUiThread { MusicStage.play(List(3) { Track("yt_$it", "Song $it", "S", "", "yt:abcdefgh$it") }, 0); MusicStage.shrink() }; rule.waitForIdle()
        val bar = box("music_mini"); val v = box("music_video"); assertTrue("$bar $v", v.bottom <= bar.top && v.top < 100 * 3 && bar.bottom < 852 * 3 / 2)
        rule.onNodeWithTag("music_mini").performTouchInput { swipeLeft() }; rule.waitForIdle(); assertNotNull(MusicStage.open); assertTrue(box("music_mini").left < bar.left - 200); rule.onNodeWithTag("mini_close").performClick(); rule.waitForIdle(); assertNull(MusicStage.open)
    }

    @Test fun filmNamesInTitles() = kotlinx.coroutines.runBlocking {
        val s = com.example.data.remote.SongFilms
        assertEquals(listOf("Laal Singh Chaddha", "Pritam"), s.names("Tere Hawaale (Duet) | Laal Singh Chaddha | Aamir, Kareena | Pritam", "T-Series"))
        assertTrue(s.names("Heropanti: Raat Bhar 8K Video Song | Tiger Shroff", "T-Series").contains("Heropanti")); assertTrue(s.names("Dua Lipa - New Rules (Official Music Video)", "Dua Lipa").none { it == "Dua Lipa" })
        assertEquals(listOf("A Star Is Born"), s.names("Lady Gaga - Shallow (from A Star Is Born) (Official)", "LadyGaga", "en")); assertEquals(listOf("F1 The Movie", "F1"), s.names("ROSÉ - Messy (From F1® The Movie) [Official]", "R", "en")); assertTrue(s.names("Theeraadhey | Gladiators | X", "R", "en").isEmpty())
        assertFalse(s.names("Konna | কন্যা | Tanzil Misbah", "D").contains("কন্যা"))
        assertEquals("Brahmāstra Part One: Shiva", s.of("Kesariya - Brahmāstra | Ranbir Kapoor", "Sony", "hi")?.title); assertNull(s.of("Kesariya - Brahmāstra | Ranbir Kapoor", "Sony", "bn"))
    }

    private fun flower(name: String, theme: String, code: String?) {
        ThemeState.current = CinedorPalettes.first { it.name == theme }; com.example.i18n.Lang.use(rule.activity, code)
        try {
            rule.setContent { CinePulseTheme { MusicScreen { } } }
            wait("Dushtu Kokil"); shot(name); assertTrue(box("music_flower").width > 0); val r = rule.onRoot().fetchSemanticsNode().boundsInRoot
            assertTrue("The name is seen at once", rule.onAllNodesWithText("Dushtu Kokil").fetchSemanticsNodes().first().boundsInRoot.bottom < r.bottom - 230)
            to(hasTestTag("mood_SAD")); shot(name + "_low")
        } finally { com.example.i18n.Lang.use(rule.activity, null) }
    }
    @Test @Config(qualifiers = "w360dp-h592dp-xhdpi") fun flowerSmallPhone() = flower("13_small", "Cinema", "bn")
    @Test @Config(qualifiers = "w800dp-h1280dp-hdpi") fun flowerTablet() = flower("13_tablet", "Snow", "ar")

    @Test fun pipCard() {
        rule.setContent { CinePulseTheme { Box(Modifier.size(220.dp, 110.dp)) { MusicPipCard(Track("a", "Rain Song", "Nodi", art?.let { "file://$it/guitar_b.jpg" } ?: "", "http://a")) } } }
        rule.waitForIdle(); rule.onNodeWithText("Rain Song").assertExists(); shot("12_pip")
    }
    private fun box(tag: String) = rule.onNodeWithTag(tag, true).fetchSemanticsNode().boundsInRoot
    private fun web(): android.view.View {
        fun find(v: android.view.View): android.view.View? = if (v is android.webkit.WebView) v else (v as? android.view.ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it)) } }
        val w = find(rule.activity.window.decorView)!!
        // As big as its place: a page without a height plays with no picture.
        assertEquals(android.view.ViewGroup.LayoutParams.MATCH_PARENT, w.layoutParams.height); assertTrue("${w.measuredHeight}", w.measuredHeight >= 600)
        return w
    }

    private fun player(name: String, theme: CinedorPalette, wide: Boolean = true, title: String = "Saiyaara", switch: Boolean = true) {
        ThemeState.current = theme; var on by mutableStateOf(true); var at by mutableStateOf(92_000L); var made = 0; var go = 0
        val t = Track("yt_a", title, "Faheem Abdullah", art?.let { "file://$it/guitar_b.jpg" } ?: "", "yt:a")
        val next = listOf(Triple("Kesariya", "brahma_b", 268), Triple("Tum Hi Ho", "aashiqui_b", 262), Triple("Bekhayali", "kabir_b", 371)).map { (n, p, d) -> t.copy(id = n, title = n, artist = "Arijit Singh", cover = art?.let { "file://$it/$p.jpg" } ?: "", durationSec = d) }
        rule.setContent { CinePulseTheme {
            MusicPlayerPage(t, wide, on, false, at, 370_000L, { at = it }, { on = !on }, { go-- }, { go++ }, {}, upNext = next, onSmall = {}, shuffle = true, repeat = 0, onVideo = if (switch) ({ }) else null, bufferedMs = 190_000L) { remember { made++ }; SongPicture(t.cover, Modifier.fillMaxSize().testTag("v")) }
        } }
        rule.waitForIdle(); shot(name)
        // The small video starts under the buttons and is pulled anywhere, never off the page.
        if (rule.onAllNodesWithTag("music_pulled").fetchSemanticsNodes().isNotEmpty()) {
            val all = rule.onRoot().fetchSemanticsNode().boundsInRoot
            fun pull(x: Float, y: Float) { rule.onNodeWithTag("music_grip").performTouchInput { down(center); repeat(12) { moveBy(androidx.compose.ui.geometry.Offset(x / 12, y / 12)) }; up() }; rule.waitForIdle(); box("music_pulled").let { assertTrue("$it", it.left >= 0 && it.top >= 0 && it.right <= all.right && it.bottom <= all.bottom) } }
            val a = box("music_pulled"); assertTrue("$a", a.top >= box("music_play").bottom - 1)
            pull(-90f, -1150f); assertTrue(box("music_pulled").top < a.top - 900); shot(name + "_moved")
            for ((x, y) in listOf(-5000f to 0f, 0f to -5000f, 0f to 5000f, 5000f to 0f)) pull(x, y); assertEquals(a, box("music_pulled"))
        }
        // Small phones have only the line.
        if (rule.onAllNodesWithTag("music_seek").fetchSemanticsNodes().isNotEmpty()) {
        // Pulled along the ring from the start to three quarters.
        rule.onNodeWithTag("music_seek").performTouchInput {
            val c = center; val r = width * .46f; fun p(f: Double) = androidx.compose.ui.geometry.Offset(c.x + r * kotlin.math.sin(f * 2 * Math.PI).toFloat(), c.y - r * kotlin.math.cos(f * 2 * Math.PI).toFloat())
            down(p(.05)); for (k in 1..14) moveTo(p(.05 + k * .05)); up()
        }
        assertTrue("$at", at in 270_000L..285_000L)
        // Pulled on over the top it stays at the end.
        rule.onNodeWithTag("music_seek").performTouchInput {
            val c = center; val r = width * .43f; fun p(f: Double) = androidx.compose.ui.geometry.Offset(c.x + r * kotlin.math.sin(f * 2 * Math.PI).toFloat(), c.y - r * kotlin.math.cos(f * 2 * Math.PI).toFloat())
            down(p(.8)); for (k in 1..5) moveTo(p(.8 + k * .05)); up()
        }
        assertEquals(370_000L, at)
        }
        // The line under the name: a tap and a pull go to that place of the song; the time under it follows the finger.
        rule.onNodeWithTag("music_line").performTouchInput { click(androidx.compose.ui.geometry.Offset(width / 2f, height / 2f)) }; rule.waitForIdle(); assertTrue("$at", at in 183_000L..187_000L)
        rule.onNodeWithTag("music_line").performTouchInput { down(center); repeat(5) { moveBy(androidx.compose.ui.geometry.Offset(width * .05f, 0f)) } }; rule.waitForIdle(); assertTrue("Not before the finger is up", at < 187_000L); shot(name + "_pull")
        rule.onNodeWithTag("music_line").performTouchInput { up() }; rule.waitForIdle(); assertTrue("$at", at in 272_000L..290_000L)
        rule.onNodeWithTag("music_line").performTouchInput { down(center); moveBy(androidx.compose.ui.geometry.Offset(-width * 2f, 0f)); up() }; rule.waitForIdle(); assertEquals(0L, at)
        rule.onNodeWithTag("music_play").performClick(); assertFalse(on); rule.onNodeWithContentDescription("Next").performClick(); assertEquals(1, go); assertEquals(1, made)
        // Nothing falls off the page; the name never lies on the ring. YouTube's picture is never under 200.
        assertTrue(box("music_line").bottom <= box("music_play").top); assertTrue(minOf(box("v").width, box("v").height) >= 200 * rule.activity.resources.displayMetrics.density); box("music_play").let { b -> val all = rule.onRoot().fetchSemanticsNode().boundsInRoot; assertTrue("$b", b.bottom <= all.bottom) }
        val root = rule.onRoot().fetchSemanticsNode().boundsInRoot
        rule.onAllNodesWithTag("music_seek").fetchSemanticsNodes().firstOrNull()?.boundsInRoot?.let { seek ->
            assertTrue(seek.bottom <= root.bottom && seek.top >= 0); rule.onNodeWithText("Faheem Abdullah").fetchSemanticsNode().boundsInRoot.let { assertTrue(it.bottom <= seek.top || it.top >= seek.bottom - 1) }
        }
        assertTrue(rule.onNodeWithText("Faheem Abdullah").fetchSemanticsNode().boundsInRoot.bottom <= box("music_line").top + 1)
    }
    /** The capsule with the video above it on a page of the app; on a small phone too it keeps YouTube's 200. */
    private fun card(name: String, theme: CinedorPalette) {
        ThemeState.current = theme; val t = Track("yt_a", "চাঁদ মামা", "SVF", art?.let { "file://$it/borbaad_b.jpg" } ?: "", "yt:a")
        rule.setContent { CinePulseTheme { BoxWithConstraints(Modifier.fillMaxSize()) { MusicScreen { }
            MusicFloating(t, true, false, 40_000L, 228_000L, null, {}, {}, {}, 112.dp) { SongPicture(t.cover, Modifier.fillMaxSize().clip(androidx.compose.foundation.shape.RoundedCornerShape(20.dp)).testTag("v")) } } } }
        wait("Dushtu Kokil"); shot(name); assertTrue(box("v").height >= 200 * rule.activity.resources.displayMetrics.density); assertTrue(box("music_float").top >= 0 && box("music_float").left >= 0 && box("v").bottom <= box("music_mini").top)
    }
    @Test fun cardRed() = card("9_mini", CinedorPalettes.first { !it.isDark && it.accent.red > 0.7f })
    @Test fun cardDark() = card("9_mini_dark", CinedorPalettes.first { it.name == "Cinema" })
    @Test @Config(qualifiers = "w360dp-h592dp-xhdpi") fun cardSmallPhone() = card("9_mini_small", CinedorPalettes.first { it.name == "Gold" })

    @Test fun playerRed() = player("8_player", CinedorPalettes.first { !it.isDark && it.accent.red > 0.7f })
    @Test fun audioRed() = player("8_audio_red", CinedorPalettes.first { !it.isDark && it.accent.red > 0.7f }, wide = false)
    @Test @Config(qualifiers = "w360dp-h720dp-xhdpi") fun audioMiddlePhone() = player("8_audio_360", CinedorPalettes.first { it.name == "Cinema" }, wide = false, title = "A rather long name of a song here")
    /** 360 x 800 without its bars: the picture still has room over the video. */
    @Test @Config(qualifiers = "w360dp-h736dp-xxhdpi") fun audioCommonPhone() { player("8_audio_736", CinedorPalettes.filter { it.isDark }.maxBy { it.accent.blue - it.accent.red - it.accent.green * .6f }, wide = false); rule.onNodeWithTag("music_photo").assertExists(); assertTrue(box("v").bottom <= rule.onRoot().fetchSemanticsNode().boundsInRoot.bottom) }
    @Test @Config(qualifiers = "w320dp-h568dp-xhdpi") fun audioSmallPhone() = player("8_audio_320", CinedorPalettes.first { it.name == "Gold" }, wide = false)
    @Test @Config(qualifiers = "w852dp-h393dp-land-xhdpi") fun audioSideways() = player("8_audio_side", CinedorPalettes.first { it.name == "Snow" }, wide = false)
    @Test fun playerDark() = player("8_player_dark", CinedorPalettes.first { it.name == "Cinema" }, title = "Kesariya from Brahmastra, the whole song")
    @Test fun playerFree() = player("8_player_free", CinedorPalettes.first { it.name == "Snow" }, wide = false, switch = false)
    @Test @Config(qualifiers = "w360dp-h592dp-xhdpi") fun playerSmallPhone() = player("8_player_small", CinedorPalettes.first { it.name == "Snow" }, title = "A rather long name of a song here")
    @Test @Config(qualifiers = "w852dp-h393dp-land-xhdpi") fun playerSideways() = player("8_player_side", CinedorPalettes.first { it.name == "Gold" })

    /** Without the YouTube key (as long as it is not set) the page is full of free songs. */
    @Test fun freeSongsWithoutYouTube() {
        // Robolectric has no media service to bind to.
        org.robolectric.Shadows.shadowOf(rule.activity.application).setComponentNameAndServiceForBindService(android.content.ComponentName(rule.activity, MusicService::class.java), null)
        MusicSource.ask = { null }; val urls = java.util.Collections.synchronizedList(mutableListOf<String>())
        MusicApi.ask = { u ->
            urls += u
            if (!u.contains("/tracks")) """{"data":[]}""" else JSONObject().put("data", JSONArray().apply {
                listOf("Rain Song" to "Nodi", "Night Bus" to "Kiran", "Tea Stall" to "Nodi", "Home" to "Rafi", "Last Train" to "Mitu").forEachIndexed { i, (t, a) ->
                    put(JSONObject().put("id", "x$i").put("title", t).put("duration", 200).put("user", JSONObject().put("name", a)).put("artwork", JSONObject().put("480x480", art?.let { "file://$it/${listOf("guitar", "brahma", "jawan", "kabir", "titanic")[i]}_b.jpg" } ?: "")))
                }
            }).toString()
        }
        ThemeState.current = CinedorPalettes.first { !it.isDark && it.accent.red > 0.7f }
        rule.setContent { CinePulseTheme { MusicScreen { } } }
        wait("Night Bus"); shot("9_free"); assertTrue(urls.any { it.contains("query=bangla+song") }); rule.onNodeWithText("Free songs").assertDoesNotExist()
        rule.onNodeWithTag("music_new").performClick(); wait("Hip-Hop/Rap"); rule.onNodeWithText("Hip-Hop/Rap").performClick(); wait("Night Bus"); assertTrue(urls.any { it.contains("genre=Hip-Hop") })
        rule.onNodeWithTag("music_artists").performClick(); wait("Kiran"); assertEquals("One card for each artist", 1, rule.onAllNodesWithText("Nodi").fetchSemanticsNodes().size)
        rule.onNodeWithTag("music_songs").performClick(); wait("Night Bus"); rule.onNodeWithText("Night Bus").performClick(); rule.waitForIdle()
        assertEquals("Night Bus", MusicPlayer.current?.title); rule.onNodeWithTag("music_player").assertExists(); rule.onNodeWithContentDescription("Shuffle").assertExists(); shot("9_free_player")
        rule.onNode(hasContentDescription("Close") and hasAnyAncestor(hasTestTag("music_player"))).performClick(); rule.waitForIdle(); rule.onNodeWithTag("music_small").assertExists(); shot("9_free_small")
    }
}
