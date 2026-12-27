package com.example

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
    private val asked = mutableListOf<String>()
    private val art = System.getenv("MUSIC_ART")

    private fun songs(vararg s: Triple<String, String, String>) = JSONObject().put("songs", JSONArray().apply {
        s.forEachIndexed { i, (t, c, p) -> put(JSONObject().put("id", "video_${t.hashCode().toUInt()}").put("title", t).put("channel", c).put("thumb", art?.let { "file://$it/$p.jpg" } ?: "").put("sec", 200 + i)) }
    }).toString()

    @Before fun set() {
        MusicSource.forget()
        MusicSource.ask = { p ->
            synchronized(asked) { asked += p }
            when {
                p == "/songs?lang=bn" -> songs(Triple("Dushtu Kokil | Toofan | Shakib Khan (Official Video)", "Chorki", "toofan_b"), Triple("ও প্রিয়তমা | Priyotoma", "Tiger Media", "priyo_b"), Triple("চাঁদ মামা", "SVF", "borbaad_b"), Triple("Golden", "Sony Music", "kpop_b"))
                p == "/songs?lang=hi" -> songs(Triple("Saiyaara", "Faheem Abdullah", "guitar_b"), Triple("Kesariya - Brahmāstra | Ranbir Kapoor | Pritam", "Arijit Singh", "brahma_b"), Triple("Tum Hi Ho", "Arijit Singh", "aashiqui_b"), Triple("Chaleya", "Arijit Singh, Shilpa Rao", "jawan_b"), Triple("Bekhayali", "Sachet Tandon", "kabir_b"))
                p.startsWith("/new") -> songs(Triple("New one", "Label", "pathaan_b"), Triple("New two", "Label", "jawan_b"))
                p.startsWith("/artist") -> songs(Triple("Kesariya", "Arijit Singh", "brahma_b"), Triple("Chaleya", "Arijit Singh", "jawan_b"))
                p.startsWith("/search") -> songs(Triple("Found it", "Somebody", "titanic_b"))
                else -> null
            }
        }
    }
    @After fun back() { MusicSource.ask = realAsk; MusicApi.ask = null; MusicPlayer.stop(); ThemeState.current = CinedorPalettes[DEFAULT_THEME_INDEX] }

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
        rule.setContent { CinePulseTheme { MusicScreen { closed++ } } }
        wait("Dushtu Kokil"); assertTrue(MusicPage.open); assertFalse(MusicPage.playing); shot("1_bangla")
        rule.onNodeWithText("Hindi").performClick(); wait("Kesariya - Brahmāstra"); shot("2_hindi")
        rule.onAllNodesWithContentDescription("Favourite")[0].performClick(); assertEquals("Kesariya - Brahmāstra", MusicLibrary.favorites.first().title)
        rule.onNodeWithTag("music_new").performClick(); wait("New two"); shot("3_new")
        rule.onNodeWithTag("music_artists").performClick(); wait("Habib Wahid"); shot("4_artists")
        rule.onNodeWithText("Habib Wahid").performClick(); wait("Chaleya"); shot("5_artist"); assertTrue(asked.any { it == "/artist?name=Habib+Wahid" })
        rule.onNodeWithContentDescription("Back").performClick(); wait("Bangla")
        rule.onNodeWithTag("music_favourites").performClick(); wait("Kesariya - Brahmāstra"); shot("6_favourites")
        rule.onNodeWithContentDescription("Search").performClick(); rule.onNodeWithTag("music_search").performTextInput("found")
        wait("Found it"); shot("7_search"); assertEquals(1, asked.count { it.startsWith("/search?q=found") })
        rule.onNodeWithContentDescription("Back").performClick(); rule.onNodeWithTag("music_songs").performClick(); rule.waitForIdle()
        rule.onNodeWithText("Kesariya - Brahmāstra").performClick(); rule.waitForIdle()
        assertTrue(MusicPage.playing); rule.onNodeWithTag("music_player").assertExists(); assertEquals("Kesariya - Brahmāstra", MusicLibrary.recent.first().title)
        rule.onNodeWithContentDescription("Next").performClick(); rule.waitForIdle(); assertEquals("Tum Hi Ho", MusicLibrary.recent.first().title)
        rule.onNodeWithContentDescription("Previous").performClick(); rule.waitForIdle(); assertEquals("Kesariya - Brahmāstra", MusicLibrary.recent.first().title)
        rule.onNodeWithContentDescription("Close").performClick(); rule.waitForIdle(); assertFalse(MusicPage.playing)
        rule.onNodeWithContentDescription("Back").performClick(); assertEquals(1, closed)
    }

    private fun player(name: String, theme: CinedorPalette, wide: Boolean = true, title: String = "Saiyaara") {
        ThemeState.current = theme; var on by mutableStateOf(true); var at by mutableStateOf(92_000L); var made = 0; var go = 0
        val t = Track("yt_a", title, "Faheem Abdullah", art?.let { "file://$it/guitar_b.jpg" } ?: "", "yt:a")
        rule.setContent { CinePulseTheme {
            MusicPlayerPage(t, wide, on, false, at, 370_000L, { at = it }, { on = !on }, { go-- }, { go++ }, {}, next = t.copy(id = "b", title = "Kesariya")) { remember { made++ }; SongPicture(t.cover, Modifier.fillMaxSize()) }
        } }
        rule.waitForIdle(); shot(name)
        rule.onNodeWithTag("music_seek").performTouchInput { swipe(androidx.compose.ui.geometry.Offset(width * .3f, height / 2f), androidx.compose.ui.geometry.Offset(width * .75f, height / 2f), 300) }
        assertTrue("$at", at in 270_000L..295_000L)
        rule.onNodeWithTag("music_play").performClick(); assertFalse(on); rule.onNodeWithContentDescription("Next").performClick(); assertEquals(1, go); assertEquals(1, made)
        // Nothing lies over the picture (YouTube's rule) and nothing falls off the page.
        val bar = rule.onNodeWithTag("music_play").fetchSemanticsNode().boundsInRoot; val seek = rule.onNodeWithTag("music_seek").fetchSemanticsNode().boundsInRoot
        val root = rule.onRoot().fetchSemanticsNode().boundsInRoot; assertTrue(bar.bottom <= root.bottom); assertTrue(seek.bottom <= bar.top)
        assertTrue(rule.onNodeWithText("Faheem Abdullah").fetchSemanticsNode().boundsInRoot.bottom <= seek.top)
    }
    @Test fun playerRed() = player("8_player", CinedorPalettes.first { !it.isDark && it.accent.red > 0.7f })
    @Test fun playerDark() = player("8_player_dark", CinedorPalettes.first { it.name == "Cinema" }, title = "Kesariya from Brahmastra, the whole song")
    @Test fun playerFree() = player("8_player_free", CinedorPalettes.first { it.name == "Snow" }, wide = false)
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
