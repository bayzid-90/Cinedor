package com.example

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.example.data.model.*
import com.example.data.remote.*
import com.example.data.remote.AudioLangs
import com.example.ui.components.*
import com.example.ui.theme.CinePulseTheme
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The languages are read from the video itself, and the player and the Dub sheet show one and the same list. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "w393dp-h852dp-xxhdpi")
class TrueSoundTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private fun bytes(n: String) = javaClass.getResourceAsStream("/sounds/$n")!!.readBytes()
    private fun link(q: String, server: Int, lang: String, file: String = "$q-$lang.mp4", format: String = "MP4") = StreamOption(id = "$server$q$lang$file", label = "$q • Server $server", quality = q, url = "https://s$server.example/$file?sign=${System.nanoTime()}", format = format, audioLanguage = lang)
    private fun film(title: String, source: String = Server2Client.SOURCE, year: String = "2022", series: Boolean = false) = MediaItem(id = "/$title", title = title, source = source, year = year, mediaType = if (series) MediaCategoryType.SERIES else MediaCategoryType.MOVIE)
    private val files = HashMap<String, ByteArray>()
    private var asked = 0; private var got = 0L
    private val oldRead = TrueSound.read; private val oldAsk = TrueSound.ask

    @Before fun up() {
        TrueSound.forget(); SoundPick.reset()
        TrueSound.read = { o, from, size -> asked++; files[o.url.substringAfter("example/").substringBefore('?')]?.let { f -> if (from >= f.size) null else f.copyOfRange(from.toInt(), minOf(f.size.toLong(), from + size).toInt()).also { got += it.size } } }
        TrueSound.ask = { n, _ -> listOf(JSONObject().put("title", n).put("original_language", when (n) { "Borbaad", "Toofan" -> "bn"; "Zombies", "All of Us Are Dead" -> "ko"; "King" -> "hi"; else -> "en" }).put("release_date", "2022-01-01")) }
    }
    @After fun down() { TrueSound.forget(); SoundPick.reset(); TrueSound.read = oldRead; TrueSound.ask = oldAsk }

    private fun big(f: ByteArray, movie: Int): (Long, Int) -> ByteArray? {
        // The same file with [movie] bytes of pictures in front of its index.
        val mdat = f.indexOfWord("mdat") - 4; val size = java.nio.ByteBuffer.wrap(f, mdat, 4).int
        val head = f.copyOf(mdat + 8).also { java.nio.ByteBuffer.wrap(it, mdat, 4).putInt(size + movie) }; val rest = f.copyOfRange(mdat + 8, f.size)
        return { from, n -> ByteArray(n) { i -> val p = from + i; if (p < head.size) head[p.toInt()] else if (p < head.size + movie) 0 else rest.getOrElse((p - head.size - movie).toInt()) { 0 } } }
    }
    private fun ByteArray.indexOfWord(w: String) = String(this, Charsets.ISO_8859_1).indexOf(w)

    @Test fun theFileTellsItsLanguages() {
        fun of(n: String): List<String>? { val f = bytes(n); return SoundTracks { from, size -> if (from >= f.size) null else f.copyOfRange(from.toInt(), minOf(f.size.toLong(), from + size).toInt()) }.load() }
        assertEquals(listOf("Hindi", "English", "Korean"), of("end.mp4")); assertEquals(listOf(""), of("plain.mp4")); assertEquals(listOf("Hindi", "Tamil", ""), of("three.mkv"))
        // The index behind 700 MB of pictures: only a few KB are read.
        var read = 0L; var times = 0; val far = big(bytes("end.mp4"), 700_000_000)
        assertEquals(listOf("Hindi", "English", "Korean"), SoundTracks { a, n -> read += n; times++; far(a, n) }.load()); assertTrue("$read in $times", read < 60_000 && times < 8)
        assertNull(SoundTracks { _, _ -> "<html>not a video at all</html>".toByteArray() }.load()); assertNull(SoundTracks { _, _ -> null }.load())
        val hls = "#EXTM3U\n#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID=\"a\",LANGUAGE=\"hi\",NAME=\"Hindi\"\n#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID=\"a\",NAME=\"Audio 2\",LANGUAGE=\"und\"\n#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID=\"b\",LANGUAGE=\"hi\",NAME=\"Hindi\"\n#EXT-X-MEDIA:TYPE=SUBTITLES,LANGUAGE=\"en\"\n#EXT-X-STREAM-INF:BANDWIDTH=1\na.m3u8"
        assertEquals(listOf("Hindi", ""), SoundTracks.ofPlaylist(hls)); assertTrue(SoundTracks.ofPlaylist("#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1\na.m3u8").isEmpty())
        // A cut or broken file never hangs or crashes.
        for (n in listOf("end.mp4", "three.mkv")) for (cut in 13..bytes(n).size step 97) { val f = bytes(n).copyOf(cut); SoundTracks { from, size -> if (from >= f.size) null else f.copyOfRange(from.toInt(), minOf(f.size.toLong(), from + size).toInt()) }.load() }
    }

    @Test fun whoIsBelieved() = runBlocking {
        val silent = link("720p", 2, "", "a.mp4"); val multi = link("1080p", 2, "", "m.mp4"); val said = link("480p", 6, "Hindi", "x.mp4"); val nobody = link("360p", 2, "", "n.mp4")
        files["m.mp4"] = bytes("end.mp4"); files["a.mp4"] = bytes("plain.mp4")
        val z = film("Zombies"); TrueSound.open(z); assertTrue("Nothing is guessed", TrueSound.of(silent).isEmpty()); assertEquals(listOf("Hindi"), TrueSound.of(said))
        TrueSound.look(listOf(silent, multi, said, nobody)); assertEquals(listOf("Hindi", "English", "Korean"), TrueSound.of(multi)); assertTrue(TrueSound.of(silent).isEmpty())
        TrueSound.askFilm(z); assertEquals("The film's own", listOf("Korean"), TrueSound.of(silent)); assertEquals("Korean", TrueSound.norm("Original"))
        val before = asked; TrueSound.look(listOf(silent, multi.copy(url = multi.url + "9"), said, nobody)); assertEquals("Not read twice, though signed anew", before, asked)
        assertTrue("A Dual Audio link that says no more stays unnamed", TrueSound.of(link("Auto", 2, "Dual Audio", "d.m3u8")).isEmpty())
        // One sound inside has no name and the server names one more.
        files["t.mkv"] = bytes("three.mkv"); val t = link("720p", 2, "Hindi + Tamil + Telugu", "t.mkv"); TrueSound.look(listOf(t)); assertEquals(listOf("Hindi", "Tamil", "Telugu"), TrueSound.of(t))
        // The tool wrote "English" in a Hindi film.
        val k = film("King"); TrueSound.open(k); TrueSound.askFilm(k); val wrong = link("720p", 2, "", "w.mp4"); TrueSound.learn(wrong, listOf("English")); assertEquals(listOf("Hindi"), TrueSound.of(wrong))
        // The admin's word comes before everything, for this title only.
        TrueSound.update(JSONObject("""{"king":{"title":"King","year":"2022","set":{"2|720p|original":"Tamil"}}}""")); TrueSound.open(k); assertEquals(listOf("Tamil"), TrueSound.of(wrong))
        TrueSound.open(film("King", year = "1997")); assertNotEquals(listOf("Tamil"), TrueSound.of(wrong)); TrueSound.open(z); assertEquals(listOf("English"), TrueSound.of(wrong))
        TrueSound.close(); assertTrue(TrueSound.of(silent).isEmpty())
    }

    @Test fun theFilmsOwnLanguage() {
        fun o(n: String, l: String, y: String) = JSONObject().put("name", n).put("original_language", l).put("first_air_date", "$y-05-01")
        val l = listOf(o("Toofan", "hi", "1989"), o("Toofan", "bn", "2024"), o("Toofan 2", "ta", "2024"))
        assertEquals("Bangla", TrueSound.filmIn(l, "Toofan", "2024", false)); assertEquals("Two films, no year", "", TrueSound.filmIn(l, "Toofan", "", false)); assertEquals("", TrueSound.filmIn(l, "Toofan", "2010", false))
        val big = listOf(o("Oppenheimer", "en", "2023").put("vote_count", 9000), o("Oppenheimer", "de", "2023").put("vote_count", 3)); assertEquals("English", TrueSound.filmIn(big, "Oppenheimer", "2023", false))
        assertEquals("Spanish", TrueSound.filmIn(listOf(o("Money Heist", "es", "2017")), "Money Heist", "2021", true))
        assertEquals("Latin Spanish", AudioLangs.canonical("Esla dub")); assertEquals("Portuguese", AudioLangs.ofCode("pt-BR")); assertEquals("", AudioLangs.ofCode("und")); assertEquals("Bangla", AudioLangs.ofCode("ben")); assertEquals("Hindi", AudioLangs.ofTrack("Encoder : a.com", "hin"))
    }

    @Test fun oneListEverywhere() = runBlocking {
        // All of Us Are Dead: Hindi plays from Server 2, a file has three languages, MovieBox has the original copy.
        val z = film("Zombies", "moviebox", series = true); val hindi = link("Auto", 2, "Hindi", "h.m3u8", "HLS"); val multi = link("1080p", 2, "", "m.mp4"); val dual = link("720p", 2, "Dual Audio", "d.m3u8", "HLS"); files["m.mp4"] = bytes("end.mp4")
        val all = listOf(hindi, multi, dual); TrueSound.open(z)
        TrueSound.look(all, hindi); TrueSound.askFilm(z)
        val l = SoundPick.list(all, hindi, listOf("Original"), "Original"); assertEquals(listOf("Hindi", "English", "Korean"), l.map { it.name }); assertEquals("Hindi", l.single { it.on }.name); assertEquals(multi.url, l[2].stream!!.url)
        // English was picked inside the three-language file: both lists tick it.
        val t = listOf("Hindi | site.one", "English", "Audio 3").mapIndexed { i, n -> PlayerTrackOption("$i", n, true, i == 1, 0, i) }
        SoundPick.found(multi, t); val m = SoundPick.list(all, multi, listOf("Original"), "Original"); assertEquals(listOf("Hindi", "English", "Korean"), m.map { it.name }); assertEquals("English", m.single { it.on }.name); assertEquals("2", m[2].track!!.key)
        assertEquals("English", LinkLists.heard(t, multi, listOf("Original"), "Original")); assertEquals("Another video's sounds aren't used", listOf("Hindi", "English", "Korean"), SoundPick.list(all, hindi, listOf("Original"), "Original").map { it.name })
        // The quality menu keeps the language that is heard, and lists the link nobody knows.
        assertEquals(listOf(multi, dual), LinkLists.sameSound(all, multi))
        // The Bangla film with a silent and a Bangla link is one language, not two.
        SoundPick.reset(); val b = film("Borbaad"); TrueSound.open(b); TrueSound.askFilm(b); val x = link("Auto", 2, "Bangla", "b.m3u8", "HLS"); val y = link("720p", 2, "", "c.mp4")
        assertEquals(listOf("Bangla"), SoundPick.list(listOf(x, y), x, listOf("Original"), "Original").map { it.name })
        // Hindi files next to a Hindi + English one, with MovieBox's Bangla copy.
        val d = film("Leo"); TrueSound.open(d); TrueSound.askFilm(d); val p = link("Auto", 2, "Hindi + English", "l.m3u8", "HLS"); val q = link("720p", 2, "Hindi", "q.mp4")
        assertEquals("English isn't offered until the video shows it has it", listOf("Hindi", "Bangla"), SoundPick.list(listOf(p, q), p, listOf("Original", "Bangla"), "Original").map { it.name })
        SoundPick.found(p, listOf(PlayerTrackOption("0", "Hindi", true, false, 0, 0), PlayerTrackOption("1", "English", true, true, 1, 0)))
        assertEquals(listOf("Hindi", "Bangla", "English"), SoundPick.list(listOf(p, q), p, listOf("Original", "Bangla"), "Original").map { it.name })
        // Two films are called Leo, so its own language isn't known: no "Original" that is just the same Hindi + English file.
        TrueSound.ask = { _, _ -> emptyList() }; TrueSound.open(film("Leo 2", "moviebox")); val hs = link("Auto", 2, "Hindi", "hs.m3u8", "HLS"); files["he.mp4"] = bytes("end.mp4"); val he = link("1080p", 2, "Hindi + English", "he.mp4"); TrueSound.look(listOf(he))
        val unread = link("480p", 2, "Hindi + English", "none.m3u8", "HLS"); assertEquals(listOf("Hindi", "Bangla", "English", "Korean"), SoundPick.list(listOf(hs, he, unread), hs, listOf("Original", "Bangla"), "Original").map { it.name })
        // Nothing plays yet, or nobody knows the one that does.
        TrueSound.open(film("Nobody knows")); val n = link("720p", 2, "", "n.mp4"); assertEquals(listOf("Hindi", LinkLists.UNKNOWN), SoundPick.list(listOf(n, q), n, emptyList(), "").map { it.name }); assertTrue(SoundPick.list(emptyList(), null, emptyList(), "").isEmpty())
    }

    @Test fun theSheet() {
        val art = System.getenv("POSTER_DIR").orEmpty(); val z = film("Dune: Part Three", "moviebox", series = true).copy(posterUrl = "file://$art/p1.png")
        val hindi = link("Auto", 2, "Hindi", "h.m3u8", "HLS"); val multi = link("1080p", 2, "Hindi + English + Korean", "m.mp4"); val api = link("720p", 8, "Bangla"); TrueSound.open(z); runBlocking { TrueSound.askFilm(z) }
        val l = SoundPick.list(listOf(hindi, multi, api), hindi, listOf("Original", "Tamil"), "Original"); var picked: LinkLists.Sound? = null
        val shown = androidx.compose.runtime.mutableStateOf(SoundPick.list(listOf(hindi, multi), hindi, listOf("Original"), "Original"))
        rule.setContent { CinePulseTheme { androidx.compose.foundation.layout.Box(contentAlignment = androidx.compose.ui.Alignment.BottomCenter) { DubVersionBody(z.title, shown.value, { z.copy(id = "9") }, z, hindi, { picked = it }, {}) } } }
        rule.waitForIdle(); rule.onNodeWithText("Language · 3").assertExists(); shot("dub_new"); shown.value = l; rule.waitForIdle(); rule.onNodeWithText("Language · 5").assertExists(); rule.onNodeWithText("Playing · Hindi").assertExists(); rule.onNodeWithText("Cinedor 2 · 2022 · Playing now").assertExists()
        rule.onNodeWithTag("dub_row_Korean").performClick(); rule.waitForIdle(); rule.onNodeWithTag("dub_open_button").performClick(); assertEquals(multi.url, picked!!.stream!!.url)
    }

    @Test fun thePageAndThePlayerAgree() {
        val art = System.getenv("POSTER_DIR").orEmpty(); val z = film("Dune: Part Three", year = "2022").copy(posterUrl = "file://$art/p1.png", backdropUrl = "file://$art/p1.png", rating = "8.1")
        val hindi = link("Auto", 2, "Hindi", "h.m3u8", "HLS"); val multi = link("1080p", 2, "", "m.mp4"); val dual = link("720p", 2, "Dual Audio", "d.m3u8", "HLS"); files["m.mp4"] = bytes("end.mp4"); TrueSound.open(z)
        val state = com.example.ui.viewmodel.DetailUiState(selectedItem = z, detailState = com.example.ui.viewmodel.UiState.Success(MediaDetail(item = z)), streams = listOf(hindi, multi, dual), selectedStream = hindi, isStreamLoading = false)
        var picked: StreamOption? = null
        rule.mainClock.autoAdvance = false
        rule.setContent { CinePulseTheme { com.example.ui.screens.DetailPlayerScreen(state = state, isInWatchlist = false, onBack = {}, onToggleWatchlist = {}, onSelectEpisode = { _, _ -> }, onSelectStream = { picked = it },
            onSelectCaption = {}, onRetryStream = {}, onRetryDetail = {}, onOpenRelated = {}, onProgressUpdate = { _, _ -> }, onStreamExhausted = { _, _ -> false }) } }
        fun go(ms: Long = 1500) { rule.mainClock.advanceTimeBy(ms); Thread.sleep(150); rule.mainClock.advanceTimeBy(200) }
        go(); rule.onNodeWithTag("dub_row_Korean").assertDoesNotExist(); rule.onNodeWithText("Dub").assertExists()
        // The videos were looked into while it played: both lists grow by themselves.
        runBlocking { TrueSound.askFilm(z); TrueSound.look(state.streams, hindi) }; go(); rule.onNodeWithText("Dub 3").assertExists()
        rule.onAllNodesWithTag("player_audio_button").onFirst().performClick(); go()
        for (n in listOf("Hindi", "English", "Korean")) assertTrue(n, rule.onAllNodesWithText(n).fetchSemanticsNodes().isNotEmpty()); rule.onNodeWithText("Dual").assertDoesNotExist(); shot("dub_player")
        rule.onAllNodesWithText("Korean").onFirst().performClick(); go(); assertEquals(multi.url, picked!!.url); picked = null
        rule.onNodeWithTag("detail_dub_button").performClick(); go(2500); rule.onNodeWithText("Language · 3").assertExists(); rule.onNodeWithText("Cinedor 1 · 2022 · Playing now").assertExists()
        rule.onNodeWithTag("dub_row_English").performClick(); go(); rule.onNodeWithTag("dub_open_button").performClick(); go(); assertEquals(multi.url, picked!!.url); assertEquals("English", SoundPick.language)
    }

    private fun shot(n: String) {
        Thread.sleep(400); if (rule.mainClock.autoAdvance) rule.waitForIdle(); val v = rule.activity.window.decorView; val b = android.graphics.Bitmap.createBitmap(v.width, v.height, android.graphics.Bitmap.Config.ARGB_8888); v.draw(android.graphics.Canvas(b)); Thread.sleep(200); v.draw(android.graphics.Canvas(b))
        System.getenv("SCREENSHOT_DIR")?.let { d -> java.io.File(d, "$n.png").outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) } }
    }
}
