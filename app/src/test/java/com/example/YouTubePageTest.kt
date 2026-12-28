package com.example

import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import com.example.music.*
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
class YouTubePageTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private val realAsk = MusicSource.ask
    private val asked = java.util.Collections.synchronizedList(mutableListOf<String>())
    private val art = System.getenv("YT_ART")
    private fun pic(p: String) = art?.let { "file://$it/$p.jpg" } ?: "https://a.invalid/$p.jpg"
    private fun cid(n: String) = "UC" + n.filter { it.isLetterOrDigit() }.padEnd(22, 'x').take(22)
    private fun v(t: String, c: String, p: String, sec: Int, views: Long) = JSONObject().put("kind", "video").put("id", "vid" + t.hashCode().toUInt()).put("title", t).put("channel", c).put("thumb", pic(p)).put("sec", sec)
        .put("cid", cid(c)).put("face", pic(p)).put("subs", views / 3).put("views", views).put("at", "2026-12-01T10:00:00Z")
    private fun out(vararg o: JSONObject) = JSONObject().put("songs", JSONArray(o.toList())).toString()
    private val lists = mapOf(
        "all" to arrayOf(v("Spider-Man: Brand New Day", "Sony Pictures", "spider", 154, 31_400_000), v("Bachelor Point | Season 5 | Episode 97", "Boom Films", "natok", 1458, 4_200_000), v("Final Over Drama | Full Highlights", "Cricket World", "cricket", 725, 9_800_000), v("A Minecraft Movie | Funny Scenes", "Warner Bros.", "game", 626, 15_000_000)),
        "music" to arrayOf(v("Saiyaara", "YRF", "guitar_b", 230, 88_000_000)), "natok" to arrayOf(v("Bachelor Point | Episode 98", "Boom Films", "natok", 1400, 900_000), v("Another natok", "Boom Films", "poran_b", 1400, 500), v("Third natok", "Boom Films", "borbaad_b", 1400, 500)),
        "sports" to arrayOf(v("Best Catches", "Cricket World", "cricket", 600, 1_000_000)), "gaming" to arrayOf(v("Minecraft House", "Gaming Zone", "game", 600, 1_000_000)), "cartoon" to arrayOf(v("Motu Patlu | Samosa Special", "Kids TV", "cartoon", 675, 35_000_000)), "science" to arrayOf(v("Cosmos", "Nat Geo", "space", 2530, 6_100_000))
    )
    private val found = arrayOf(v("Motu Patlu | Samosa Special", "Kids TV", "cartoon", 675, 35_000_000), v("Hera Pheri | Best Comedy Scenes", "Comedy Club", "comedy", 993, 27_000_000), v("Stitch | Funny Dance", "Cartoon Club", "hawa_b", 408, 11_000_000), v("Kitchen Fails", "MasterChef", "cook", 580, 12_000_000), v("Minecraft | Funny Moments", "Gaming Zone", "game", 626, 15_000_000), v("Best Goals", "Anime Zone", "football", 560, 3_300_000), v("Planet Earth", "BBC Earth", "nature", 2900, 3_300_000))

    @Before fun set() {
        MusicSource::class.java.getDeclaredField("dir").apply { isAccessible = true }.let { d -> (d.get(MusicSource) as? File)?.listFiles()?.forEach { it.delete() } }
        MusicSource.forget()
        for (n in listOf("saved", "liked", "recent", "channels")) YouTubeLibrary::class.java.getDeclaredField("$n\$delegate").apply { isAccessible = true }.let { @Suppress("UNCHECKED_CAST") (it.get(YouTubeLibrary) as androidx.compose.runtime.MutableState<List<Track>>).value = emptyList() }
        MusicSource.ask = { p ->
            asked += p
            when {
                p.startsWith("/videos?cat=") -> lists[p.substringAfter('=')]?.let { out(*it) }
                p.startsWith("/find?type=channel") -> out(JSONObject().put("kind", "channel").put("id", cid("Kids TV")).put("title", "Kids TV").put("thumb", pic("cartoon")).put("subs", 12_000_000))
                p.startsWith("/find?type=playlist") -> out(JSONObject().put("kind", "playlist").put("id", "PL1234567890").put("title", "All of Motu").put("channel", "Kids TV").put("thumb", pic("cartoon")).put("count", 40))
                p.startsWith("/find") -> out(*found)
                p.startsWith("/channel") -> out(JSONObject().put("kind", "channel").put("id", p.substringAfter('=')).put("title", "The Channel").put("thumb", pic("spider")).put("subs", 45_600_000), *found)
                p.startsWith("/list") -> out(*found)
                else -> null
            }
        }
        ThemeState.current = CinedorPalettes.filter { it.isDark }.maxBy { minOf(it.accent.red, it.accent.blue * 1.4f) - it.accent.green }
    }
    @After fun back() { MusicSource.ask = realAsk; rule.runOnUiThread { MusicStage.close(); MusicPlayer.stop() }; MusicStage.spot = null; ThemeState.current = CinedorPalettes[DEFAULT_THEME_INDEX]; com.example.i18n.Lang.use(rule.activity, null) }

    private fun shot(n: String) {
        val dir = System.getenv("SCREENSHOT_DIR") ?: return
        Thread.sleep(600); rule.waitForIdle()
        rule.activityRule.scenario.onActivity { a -> val w = a.window.decorView; val b = android.graphics.Bitmap.createBitmap(w.width, w.height, android.graphics.Bitmap.Config.ARGB_8888); w.draw(android.graphics.Canvas(b)); File(dir, "yt_$n.png").outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 90, it) } }
    }
    private fun wait(t: String) = rule.waitUntil(8000) { Thread.sleep(20); rule.onAllNodesWithText(t).fetchSemanticsNodes().isNotEmpty() }
    private fun box(tag: String) = rule.onNodeWithTag(tag, true).fetchSemanticsNode().boundsInRoot
    private fun back1() { rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; rule.waitForIdle() }
    private var closed = 0
    private fun page() { rule.setContent { CinePulseTheme { Box(Modifier.fillMaxSize()) { YouTubeScreen { closed++ }; MusicStageHost(112.dp) } } }; wait("Spider-Man: Brand New Day") }
    private fun web(): android.view.View {
        fun find(v: android.view.View): android.view.View? = if (v is android.webkit.WebView) v else (v as? android.view.ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it)) } }
        return find(rule.activity.window.decorView)!! }
    private fun webs(): Int {
        fun n(v: android.view.View): Int = (if (v is android.webkit.WebView) 1 else 0) + ((v as? android.view.ViewGroup)?.let { g -> (0 until g.childCount).sumOf { n(g.getChildAt(it)) } } ?: 0)
        return n(rule.activity.window.decorView) }

    @Test fun homeSortsAndMusic() {
        page(); wait("Natok"); shot("1_home"); assertTrue(MusicPage.open)
        rule.onAllNodesWithText("Sony Pictures · 31M views").onFirst().assertExists()
        rule.onNodeWithTag("yt_list").performScrollToNode(hasText("Another natok", substring = true)); rule.onAllNodesWithText("See all").onFirst().assertExists(); shot("1_home_low")
        rule.onNodeWithTag("yt_list").performScrollToIndex(0)
        rule.onNodeWithTag("cat_natok").performClick(); wait("Third natok"); shot("2_natok")
        back1(); assertEquals(0, closed); wait("Spider-Man: Brand New Day")
        // A sort the worker has nothing for says so and can be asked again.
        rule.onNodeWithTag("yt_cats").performScrollToNode(hasTestTag("cat_news")); rule.onNodeWithTag("cat_news").performClick(); wait("Videos are not loading"); back1()
        rule.onNodeWithTag("yt_music").performClick(); rule.waitForIdle(); rule.onNodeWithTag("music_new").assertExists(); rule.onNodeWithTag("yt_home").assertDoesNotExist(); assertTrue(MusicPage.open)
        rule.onNodeWithContentDescription("Back").performClick(); rule.waitForIdle(); rule.onNodeWithTag("yt_home").assertExists(); assertTrue(MusicPage.open)
        back1(); assertEquals(1, closed)
    }

    @Test fun videoPageSmallAndWhole() {
        page(); rule.onNode(hasContentDescription("Play") and hasAnyAncestor(hasTestTag("yt_hero"))).performClick(); rule.waitForIdle()
        val video = box("music_video"); val web = web(); assertEquals(1, webs()); shot("3_video")
        assertTrue("$video", video.width > 1050 && video.height >= 600); rule.onNodeWithText("Up next").assertExists(); rule.onNodeWithText("Audio").assertDoesNotExist()
        assertTrue("Nothing lies on the player", video.bottom <= box("video_next").top + 1); assertTrue(rule.onNodeWithContentDescription("Full screen").fetchSemanticsNode().boundsInRoot.bottom <= video.top)
        rule.onNodeWithTag("act_Like").performClick(); rule.onNodeWithTag("act_Save").performClick(); rule.onNodeWithTag("yt_follow").performClick(); rule.waitForIdle(); rule.onNodeWithText("Following").assertExists(); shot("3_video_kept")
        assertEquals("Spider-Man: Brand New Day", YouTubeLibrary.saved.single().title); assertEquals("Sony Pictures", YouTubeLibrary.channels.single().title); assertTrue(MusicLibrary.recent.none { it.isVideo })
        // The next one goes into the same player.
        rule.onNodeWithTag("video_next").performScrollToNode(hasText("Final Over Drama | Full Highlights")); rule.onNode(hasText("Final Over Drama | Full Highlights") and hasAnyAncestor(hasTestTag("video_next"))).performClick(); rule.waitForIdle()
        assertSame(web, web()); assertEquals("Final Over Drama | Full Highlights", YouTubeLibrary.recent.first().title)
        // The whole phone, and back again with the same video.
        rule.runOnUiThread { MusicStage.full = true }; rule.waitForIdle(); val all = rule.onRoot().fetchSemanticsNode().boundsInRoot; assertEquals(all, box("music_video")); assertSame(web, web())
        assertEquals(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE, rule.activity.requestedOrientation)
        back1(); assertEquals(video, box("music_video")); assertSame(web, web()); assertEquals(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, rule.activity.requestedOrientation)
        // Small, over the page; X ends it.
        back1(); assertFalse(MusicStage.big); assertSame(web, web()); assertEquals(0, closed); shot("4_small"); assertTrue(box("music_video").let { it.width >= 600 && it.height >= 600 })
        rule.onNodeWithTag("mini_close").performClick(); rule.waitForIdle(); assertNull(MusicStage.open); rule.onNodeWithTag("music_video").assertDoesNotExist()
        rule.onNodeWithTag("yt_saved").performClick(); wait("Watch later"); rule.onNodeWithText("Liked videos").assertExists(); shot("5_saved")
        rule.onNodeWithTag("yt_channels").performClick(); wait("Popular channels"); rule.onNodeWithText("Sony Pictures").assertExists(); shot("6_channels")
        rule.onNodeWithText("Sony Pictures").performClick(); wait("The Channel"); wait("New videos"); shot("7_channel"); rule.onNodeWithText("45M followers").assertExists()
        back1(); wait("Popular channels"); back1(); rule.onNodeWithTag("yt_hero").assertExists(); assertEquals(0, closed)
    }

    @Test fun searchVideosChannelsPlaylists() {
        page(); rule.onNodeWithContentDescription("Search").performClick(); rule.waitForIdle()
        rule.onNodeWithTag("yt_search").performTextInput("Funny Videos"); rule.onNodeWithTag("yt_search").performImeAction(); wait("Kitchen Fails"); shot("8_search")
        assertEquals(1, asked.count { it.startsWith("/find") }); assertTrue("$asked", asked.contains("/find?type=video&q=funny+videos"))
        rule.runOnUiThread { MusicStage.play(MusicSource.parse(out(*lists["all"]!!)), 0); MusicStage.shrink() }; rule.waitForIdle(); shot("8_search_small"); rule.runOnUiThread { MusicStage.close() }
        rule.onNodeWithTag("find_channel").performClick(); wait("Kids TV"); rule.onNodeWithText("12M followers").assertExists(); shot("8_channels"); rule.onNodeWithText("Kids TV").performClick(); wait("The Channel"); back1()
        rule.onNodeWithTag("find_playlist").performClick(); wait("All of Motu"); rule.onNodeWithText("All of Motu").performClick(); wait("Playlist"); wait("Kitchen Fails"); rule.onNodeWithText("Kitchen Fails").performClick(); rule.waitForIdle()
        assertTrue(MusicStage.big); assertEquals(7, MusicStage.open!!.queue.size); assertEquals(3, MusicStage.open!!.start)
        // From the video to its channel: the video goes on small.
        rule.onNodeWithText("MasterChef").performClick(); wait("The Channel"); assertFalse(MusicStage.big); assertNotNull(MusicStage.open)
    }

    /** A video that may not play here says so; it does not jump to another one. */
    @Test fun closedVideo() {
        val t = MusicSource.parse(out(*lists["all"]!!)); var got: Track? = null
        rule.setContent { CinePulseTheme { VideoPage(t[0], "This video only plays on YouTube.", t.drop(1), { got = it }) { Box(Modifier.fillMaxSize()) } } }
        rule.waitForIdle(); rule.onNodeWithTag("yt_open").performClick(); val i = org.robolectric.Shadows.shadowOf(rule.activity.application).nextStartedActivity
        assertEquals("https://youtu.be/" + t[0].youTubeId, i.dataString); rule.onNodeWithContentDescription("Play the next video").performClick(); assertEquals(t[1], got); shot("9_closed")
    }

    /** Until the new worker is put up the page is filled with the songs of the old one. */
    @Test fun oldWorker() {
        MusicSource.ask = { p -> if (p.startsWith("/songs") || p.startsWith("/search")) out(*Array(6) { JSONObject().put("id", "oldsong$it").put("title", "Old $it | Singer | Film").put("channel", "Label") }) else null }
        rule.setContent { CinePulseTheme { YouTubeScreen { } } }; rule.waitUntil(8000) { Thread.sleep(20); rule.onAllNodesWithText("| Singer | Film", substring = true).fetchSemanticsNodes().size > 2 }
        kotlinx.coroutines.runBlocking { assertTrue(MusicSource.find("any", "video").all { it.isVideo && it.title.endsWith("Film") }); assertTrue(MusicSource.find("any", "channel").isEmpty()) }
    }

    @Test fun numbersTimesAndKeeping() {
        assertEquals(listOf("999", "1.2K", "45K", "4M", "31M", "1.5B"), listOf(999L, 1_290, 45_900, 4_000_000, 31_400_000, 1_560_000_000).map(::shortNumber))
        val now = 1_797_811_200_000L; fun ago(h: Long) = agoOf(java.time.Instant.ofEpochMilli(now - h * 3_600_000).toString(), now)
        assertEquals(listOf("Just now", "1 hour ago", "2 days ago", "3 weeks ago", "2 months ago", "1 year ago"), listOf(0L, 1, 50, 24 * 23, 24 * 70, 24 * 400).map(::ago)); assertEquals("", agoOf(""))
        val t = MusicSource.parse(out(*found)).first(); assertEquals(t.copy(full = ""), Track.fromJson(t.toJson())); assertTrue(t.isVideo && t.isYouTube && !t.isChannel)
        assertTrue(MusicSource.parse("""{"songs":[{"kind":"video","id":"');x("},{"kind":"channel","id":"../x"}]}""").isEmpty())
        com.example.i18n.Lang.use(rule.activity, "bn"); assertEquals("3 সপ্তাহ আগে", com.example.i18n.tr("3 weeks ago")); assertEquals("31M ভিউ", com.example.i18n.tr("31M views"))
    }

    private fun look(n: String, theme: String) { ThemeState.current = CinedorPalettes.first { it.name == theme }; page(); shot("t_$n"); rule.onNode(hasContentDescription("Play") and hasAnyAncestor(hasTestTag("yt_hero"))).performClick(); rule.waitForIdle(); shot("t_${n}_v")
        val d = rule.activity.resources.displayMetrics.density; val v = box("music_video"); val all = rule.onRoot().fetchSemanticsNode().boundsInRoot; assertTrue("$v", minOf(v.width, v.height) >= 200 * d && v.bottom < all.bottom - 100 * d || v == all) }
    @Test @Config(qualifiers = "w360dp-h592dp-xhdpi") fun smallPhone() = look("small", "Cinema")
    @Test fun lightTheme() = look("light", "Snow")
    @Test @Config(qualifiers = "w800dp-h1280dp-hdpi") fun tablet() = look("tablet", "Gold")
    @Test @Config(qualifiers = "w852dp-h393dp-land-xhdpi") fun sideways() = look("side", "Cinema")
}
