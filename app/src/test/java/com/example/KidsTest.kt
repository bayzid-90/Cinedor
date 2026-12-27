package com.example

import android.graphics.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.example.data.model.*
import com.example.data.remote.*
import com.example.i18n.Lang
import com.example.kids.*
import com.example.ui.components.*
import com.example.ui.theme.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*

/** Kids: the list, the house by day, evening and night, the TV with its remote, the lock and the clock. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "w393dp-h852dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class KidsTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private val art = System.getenv("KIDS_ART")
    private val c get() = rule.activity
    private val shows by lazy { KidsShows.read(java.io.File("src/main/assets/kids.json").readText()) }

    private fun set(snow: Boolean = true, lang: String? = "bn", content: @Composable () -> Unit) {
        AppSettings.reset(c); AppSettings.setSnow(c, snow); ThemeState.current = CinedorPalettes[0]; Lang.use(c, lang); AppGuide.load(c)
        AppGuide.Page.entries.forEach { AppGuide.done(c, it) }
        coil.Coil.setImageLoader(coil.ImageLoader.Builder(c).allowHardware(false).components {
            add(coil.intercept.Interceptor { chain ->
                val d = chain.request.data.toString()
                val f = java.io.File(art ?: "none", d.substringAfter("/t/p/").replace("/", "_"))
                chain.proceed(if (d.startsWith("http")) chain.request.newBuilder().data(f).build() else chain.request)
            })
        }.build())
        rule.mainClock.autoAdvance = false
        rule.setContent { CinePulseTheme { Box(Modifier.fillMaxSize()) { content() } } }
        settle(12)
    }
    @Before fun fresh() { TvHealth.enabled = false; KidsMode.forTest(c); KidsLock.removePin(c); KidsLock.load(c) }
    @After fun after() { TvHealth.enabled = true; Lang.use(c, null); PipState.videoPlaying = false; PipState.togglePlay = null; PipState.duration = null; PipState.position = null }
    private fun settle(n: Int = 6) = repeat(n) { rule.runOnUiThread { androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications() }; rule.mainClock.advanceTimeBy(300); Thread.sleep(if (art == null) 20 else 90); org.robolectric.shadows.ShadowLooper.idleMainLooper() }
    private fun shot(name: String) = System.getenv("SCREENSHOT_DIR")?.let { d -> rule.activityRule.scenario.onActivity { a -> val v = a.window.decorView; val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(b)); java.io.File(d, "kids_$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 90, it) } } }
    private fun has(t: String) = rule.onAllNodesWithText(t, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun tagged(t: String) = rule.onAllNodesWithTag(t, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun tap(t: String) { rule.onNodeWithTag(t, useUnmergedTree = true).performClick(); settle() }

    // ---- The list ----

    @Test fun listIsWhole() {
        assertTrue(shows.size > 440); assertEquals("No id twice", shows.size, shows.map { it.id }.distinct().size)
        shows.forEach { s ->
            assertTrue(s.name, s.copies.isNotEmpty() && s.poster.startsWith("/") && s.wide.startsWith("/") && s.face.path.startsWith("/") && s.age in KidsMode.AGES)
            assertTrue("${s.name} has episodes", s.film || s.episodes("bn").isNotEmpty())
            assertFalse(s.name, com.example.data.remote.CinePulseJsonParser.isAdult(MediaItem(id = s.id, title = s.name)))
        }
        listOf("Mr. Bean", "Main Krishna Hoon", "Coyote vs. Acme").forEach { n -> assertTrue(n, shows.none { it.name == n }) }
        val small = KidsShows.forAge(shows, 2); assertTrue(small.size > 100 && small.none { it.name in listOf("Coraline", "Spirited Away") }); assertEquals(shows.size, KidsShows.forAge(shows, 9).size)
    }

    @Test fun banglaIsTakenFirstAndEveryEpisodeOnce() {
        val tom = shows.first { it.name.startsWith("Tom and Jerry: The Golden") }
        val e = tom.episodes("bn"); assertEquals(e.size, e.map { it.season to it.number }.distinct().size); assertTrue(e.size > 90)
        val ben = shows.first { it.name == "Ben 10: Alien Force" }
        assertTrue(ben.episodes("bn").first().copy.title.contains("Bangla")); assertFalse(ben.episodes("hi").first().copy.title.contains("Bangla"))
        assertTrue("What Bangla doesn't have comes from the other upload", ben.episodes("bn").any { it.season == 1 && it.number == 6 })
        assertTrue(shows.first { it.name == "Moana" }.copiesFor("bn").first().title.contains("Bangla"))
    }

    @Test fun uploadIsFoundByItsExactName() {
        fun hit(t: String) = MediaItem(id = t, title = t)
        assertEquals("Moana 2 (2024)", KidsShows.pick(listOf(hit("Moana (2016)"), hit("Moana 2 (2024)")), "Moana 2 (2024)")?.title)
        assertEquals("Show (2026) S01 [Ep 01-20 Added]", KidsShows.pick(listOf(hit("Show (2026) S01 [Ep 01-20 Added]"), hit("Show (2026) S02 [Ep 1]")), "Show (2026) S01 [Ep 01-10 Added]")?.title)
        assertNull(KidsShows.pick(listOf(hit("Leo (2023) Tamil")), "Leo (2023)"))
    }

    @Test fun searchKnowsBanglaAndEnglish() {
        assertEquals("Doraemon", KidsShows.search(shows, "ডোরে").first().name); assertEquals("Doraemon", KidsShows.search(shows, " dorae").first().name)
        assertTrue(KidsShows.search(shows, "zzzz").isEmpty()); assertTrue(KidsShows.search(shows, "frozen").any { it.name == "Frozen" }); assertTrue(KidsShows.search(shows, "tom").none { "Bikini" in it.name }); assertTrue(KidsShows.search(shows, "jerry").isNotEmpty())
    }

    // ---- The clock ----

    @Test fun timeRunsOutAndIsGivenAgain() {
        KidsMode.chooseTime(c, 30); assertEquals(0f, KidsMode.spent, 0.001f)
        KidsMode.count(15 * 60_000L); assertEquals(0.5f, KidsMode.spent, 0.001f); assertFalse(KidsMode.over)
        KidsMode.count(15 * 60_000L); assertTrue(KidsMode.over)
        KidsMode.moreTime(c, 15); assertFalse(KidsMode.over); KidsMode.count(15 * 60_000L); assertTrue(KidsMode.over)
        KidsMode.chooseTime(c, 0); assertFalse(KidsMode.over); assertEquals(0f, KidsMode.spent, 0f)
    }

    // ---- The pages ----

    private fun house(spent: Float, night: Boolean, snow: Boolean = true) = set(snow) { KidsHouse(KidsShows.forAge(shows, 5), spent, night, true, onOpen = {}, onChannels = {}, onSearch = {}, onLock = {}, onMoreTime = {}) }

    @Test fun day() { house(0f, false); assertTrue(tagged("kids_roof") && tagged("kids_films") && has("মুভি হল")); shot("day")
        rule.onNodeWithTag("kids_house").performTouchInput { swipeUp(startY = 1500f, endY = 300f, durationMillis = 400) }; settle(); shot("down") }
    @Test fun dayWithoutSnow() { house(0f, false, false); assertFalse(tagged("winter_snow")); shot("nosnow") }
    @Test fun dusk() { house(0.93f, false); shot("eve") }
    @Test fun night() { house(1f, true); assertTrue(has("সবাই ঘুমাইতেসে") && has("কালকে আবার আসো") && tagged("kids_more_time")); assertFalse(tagged("kids_search")); shot("night") }

    private val items by lazy { KidsShows.forAge(shows, 5).map { KidsItem(it, null) } }
    private fun tv(start: Int = 1, links: KidsLinks) = set { KidsTv(items, start, "bn", links = links, onHome = { home++ }, onLock = {}, onBig = {}) }
    private var home = 0

    @Test fun tvAndRemote() {
        val asked = ArrayList<String>()
        tv { copy, s, e -> asked += "${copy.title}|$s|$e"; kotlinx.coroutines.awaitCancellation() }
        assertTrue(asked.single(), asked.single().contains("Bangla") && asked.single().endsWith("|1|1")); assertTrue(has("টম অ্যান্ড জেরি") && has("পর্ব 1")); shot("tv")
        tap("kids_next"); assertTrue(asked.last(), asked.last().endsWith("|1|2")); assertTrue(has("পর্ব 2"))
        assertEquals("Its place is kept", 1, KidsMode.place(c, items[1].id).first)
        tap("kids_before"); tap("kids_before"); assertTrue("Before the first comes the cartoon before it", has("ডোরেমন"))
        rule.onAllNodes(hasClickAction() and hasAnyAncestor(hasTestTag("kids_faces")), useUnmergedTree = true)[3].performClick(); settle(); assertTrue(has(items[3].label))
        tap("kids_home"); assertEquals(1, home)
    }

    @Test fun nothingPlaysThenItSaysSo() {
        tv { _, _, _ -> emptyList() }; settle(40); assertTrue(has("ইন্টারনেট নাই") || has("এইটা এখন চলতেসে না। আরেকটায় চাপ দাও।"))
    }

    @Test fun aBrokenLinkGivesWayToTheNextOne() {
        val cm = c.getSystemService(android.net.ConnectivityManager::class.java); val caps = org.robolectric.shadows.ShadowNetworkCapabilities.newInstance()
        listOf(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET, android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED).forEach { org.robolectric.Shadows.shadowOf(caps).addCapability(it) }
        org.robolectric.Shadows.shadowOf(cm).setNetworkCapabilities(cm.activeNetwork, caps); assertTrue(NetworkErrors.isOnline(c))
        val asked = ArrayList<String>()
        fun link(n: String) = StreamOption(id = n, label = n, quality = "720p", url = "http://127.0.0.1:9/$n.mp4")
        tv { copy, _, e -> asked += "${copy.title}|$e"; listOf(link("a"), link("b")) }
        var i = 0; while (asked.none { it.endsWith("|2") } && i++ < 120) settle(2)
        assertTrue("Both links tried, then the following episode: $asked", asked.any { it.endsWith("|2") })
    }

    @Test @Config(qualifiers = "w852dp-h393dp-land-xhdpi") fun sideways() { tv { _, _, _ -> kotlinx.coroutines.awaitCancellation() }; assertTrue(tagged("kids_faces_row")); shot("wide") }
    @Test @Config(qualifiers = "w360dp-h640dp-xhdpi") fun smallPhone() { tv { _, _, _ -> kotlinx.coroutines.awaitCancellation() }; shot("tv_small") }
    @Test @Config(qualifiers = "w800dp-h1280dp-hdpi") fun tablet() { house(0.2f, false); shot("tablet") }

    @Test fun parentsFirstThenTheHouse() {
        KidsLock.setPin(c, "1234"); KidsMode.enter(c)
        set { KidsApp(ready = true) }; settle(6); assertTrue(tagged("kids_parents") && has("দিনে কতক্ষণ")); shot("parents")
        rule.onNodeWithTag("kids_open", useUnmergedTree = true).performScrollTo(); tap("kids_open"); settle(8); assertTrue(tagged("kids_house")); assertTrue(KidsMode.on)
        tap("kids_lock"); assertTrue("The way out asks for the PIN", tagged("pin_page")); assertFalse(tagged("kids_parents"))
        "9999".forEach { d -> rule.onAllNodesWithText("$d", useUnmergedTree = true).onLast().performClick() }; settle(3); assertFalse(tagged("kids_parents")); assertTrue(KidsMode.on)
    }

    @Test fun nightStopsTheVideo() {
        KidsLock.setPin(c, "1234"); KidsMode.enter(c); KidsMode.begin(c); KidsMode.chooseTime(c, 30)
        set { KidsApp(ready = true) }; settle(6)
        rule.onAllNodes(hasClickAction() and hasAnyAncestor(hasTestTag("kids_house")), useUnmergedTree = true)[1].performClick(); settle(); assertTrue(tagged("kids_tv"))
        rule.runOnUiThread { KidsMode.count(30 * 60_000L) }; settle(10); assertFalse(tagged("kids_tv")); assertTrue(has("সবাই ঘুমাইতেসে"))
    }

    @Test fun search() { set { KidsSearch(shows, 0f, {}, {}) }; rule.onNodeWithTag("kids_search_text", useUnmergedTree = true).performTextInput("tom"); settle(8); assertTrue(has("টম অ্যান্ড জেরি")); shot("search") }

    private fun guide(p: AppGuide.Page, name: String, content: @Composable () -> Unit) {
        KidsMode.enter(c)
        set { content(); AppGuideHost(p, afterMs = 600, needsFocus = false) }
        rule.runOnUiThread { AppGuide.againForKids(c) }; settle(12)
        p.stops.forEachIndexed { i, s ->
            val t = rule.onAllNodesWithTag("guide_ticket", useUnmergedTree = true).fetchSemanticsNodes().firstOrNull()?.boundsInWindow
            assertNotNull("${s.spot} has its ticket", t); assertTrue("${s.title} is translated", has(Lang.tr(s.title)) && Lang.tr(s.title) != s.title)
            val v = c.window.decorView; assertTrue("${s.spot} $t", t!!.top >= 0 && t.bottom <= v.height); assertFalse("${s.spot} is under its ticket", t.overlaps(AppGuide.spots[s.spot]!!) && s.spot != "kids_faces")
            shot("guide_$name$i"); rule.onNodeWithTag("guide_next", useUnmergedTree = true).performClick(); settle(7)
        }
        assertFalse(AppGuide.toShow(p))
    }
    @Test fun guideOfTheHouse() = guide(AppGuide.Page.KIDS, "house") { KidsHouse(KidsShows.forAge(shows, 5), 0f, false, true, onOpen = {}, onChannels = {}, onSearch = {}, onLock = {}, onMoreTime = {}) }
    @Test fun guideOfTheTv() = guide(AppGuide.Page.KIDS_TV, "tv") { KidsTv(items, 0, "bn", links = { _, _, _ -> kotlinx.coroutines.awaitCancellation() }, onHome = {}, onLock = {}, onBig = {}) }
}
