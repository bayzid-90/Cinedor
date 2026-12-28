package com.example.music

import android.content.Context
import com.example.data.remote.MultiNet
import com.example.data.remote.SmartDns
import java.io.File
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

/** A song that plays in YouTube's own player. Everything else plays in [MusicPlayer]. */
val Track.isYouTube: Boolean get() = streamUrl.startsWith("yt:")
/** Any video of YouTube, not a song: it has a page of its own. */
val Track.isVideo: Boolean get() = genre == "Video"
val Track.isChannel: Boolean get() = genre == "Channel"
val Track.isPlaylist: Boolean get() = genre == "Playlist"
val Track.youTubeId: String get() = streamUrl.removePrefix("yt:")

enum class SongLang(val code: String, val label: String, val region: String) { BANGLA("bn", "Bangla", "BD"), HINDI("hi", "Hindi", "IN"), ENGLISH("en", "English", "US") }

/** The words that find film songs; Hindi lists are full of them already. */
internal val SongLang.filmWords: String get() = when (this) { SongLang.BANGLA -> "bangla movie song official"; SongLang.HINDI -> "hindi movie song official"; SongLang.ENGLISH -> "movie soundtrack song official video" }

/** [colour] null: the theme's own. */
enum class SongMood(val label: String, val word: String, val colour: Long?) {
    ROMANTIC("Romantic", "romantic", null), SAD("Sad", "sad", 0xFF46609E), PARTY("Party", "party dance", 0xFFE8702A), RAIN("Rain", "rain", 0xFF2B8A88)
}

/** A singer with a picture from TMDB. */
data class Artist(val name: String, val photo: String)

/**
 * YouTube songs for the Music page. YouTube allows few questions a day for all phones together, so
 * phones ask our own music worker, which keeps the answers for everybody and holds the key. The
 * phone keeps them for some hours too. Without the worker the key of the Admin panel is used.
 */
object MusicSource {
    const val WORKER = "https://cinedormusic.khanbhai19u.workers.dev"
    private const val KEEP_MS = 6 * 3600_000L
    private val client = OkHttpClient.Builder().dns(SmartDns).addInterceptor(MultiNet)
        .connectTimeout(6, TimeUnit.SECONDS).readTimeout(12, TimeUnit.SECONDS).build()
    private val memory = HashMap<String, List<Track>>()
    private var dir: File? = null
    @Volatile private var quietUntil = 0L

    /** Tests replace this. */
    @Volatile var ask: (String) -> String? = { path ->
        runCatching {
            client.newCall(Request.Builder().url(WORKER + path).header("User-Agent", "Cinedor-App").build()).execute().use { r ->
                if (r.isSuccessful) r.body?.string() else null
            }
        }.getOrNull()
    }

    fun load(c: Context) { if (dir == null) dir = File(c.cacheDir, "music").apply { mkdirs() } }

    /** A pull on the page: the lists are asked for again. */
    fun forget() { synchronized(memory) { memory.clear() }; quietUntil = 0L; YouTubeMusic.forgetLists() }

    suspend fun songs(l: SongLang, again: Boolean = false) = list("/songs?lang=${l.code}", again) { YouTubeMusic.charts(l.region) }
    suspend fun fresh(l: SongLang, again: Boolean = false) = list("/new?lang=${l.code}", again) { emptyList() }
    private suspend fun byArtist(name: String) = list("/artist?name=" + enc(name), false) { YouTubeMusic.search("$name songs") }

    /** A singer's songs. When few carry the whole name ("Tahsan Khan"), those with the first name come too. */
    suspend fun artist(name: String): List<Track> {
        val own = byArtist(name)
        if (own.isEmpty() || own.size >= 10) return own
        val first = name.substringBefore(' ')
        return (own + search(first + " song").filter { it.title.contains(first, true) || it.artist.contains(first, true) || it.full.contains(first, true) }).distinctBy { it.id }
    }
    suspend fun search(q: String) = list("/search?q=" + enc(q.trim().lowercase()), false) { YouTubeMusic.search(q) }
    /** The same few questions for everybody, so the worker has the answers ready. */
    suspend fun mood(m: SongMood, l: SongLang) = search("${l.label} ${m.word} song").let { all -> all.filterNot { COPY.containsMatchIn(it.full) }.ifEmpty { all } }
    private val COPY = Regex("""slowed|reverb|lo-?fi|jukebox|mash-?up|karaoke|nonstop|non-stop|status|ringtone|8d audio|\bdj\b""", RegexOption.IGNORE_CASE)
    suspend fun playlist(id: String) = list("/playlist?id=" + enc(id), false) { YouTubeMusic.playlist(id) }

    /** The YouTube page. As long as the worker is an old one, its songs stand there. */
    suspend fun videos(cat: String, again: Boolean = false): List<Track> = list("/videos?cat=$cat", again) { emptyList() }.ifEmpty {
        when (cat) { "all" -> asVideos(songs(SongLang.BANGLA) + songs(SongLang.HINDI)).shuffled(kotlin.random.Random(7)); "music" -> asVideos(songs(SongLang.HINDI)); else -> emptyList() }
    }
    /** [type]: video, channel or playlist. */
    suspend fun find(q: String, type: String): List<Track> = list("/find?type=$type&q=" + enc(q.trim().lowercase()), false) { emptyList() }.ifEmpty { if (type == "video") asVideos(search(q)) else emptyList() }
    /** The channel itself, if it was found, and its newest videos. */
    suspend fun channel(id: String): Pair<Track?, List<Track>> = list("/channel?id=" + enc(id), false) { emptyList() }.let { l -> l.firstOrNull { it.isChannel } to l.filter { it.isVideo } }
    suspend fun listVideos(id: String): List<Track> = list("/list?id=" + enc(id), false) { emptyList() }.ifEmpty { asVideos(playlist(id)) }
    private fun asVideos(l: List<Track>) = l.map { it.copy(title = it.full.ifBlank { it.title }, genre = "Video") }.distinctBy { it.id }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private suspend fun list(path: String, again: Boolean, byKey: suspend () -> List<YtVideo>): List<Track> = withContext(Dispatchers.IO) {
        if (!again) synchronized(memory) { memory[path] }?.let { return@withContext it }
        val file = dir?.let { File(it, path.hashCode().toUInt().toString(16) + ".json") }
        val old = file?.takeIf { it.exists() }
        if (!again && old != null && System.currentTimeMillis() - old.lastModified() < KEEP_MS) parse(runCatching { old.readText() }.getOrNull()).let { if (it.isNotEmpty()) return@withContext keep(path, it) }
        if (System.currentTimeMillis() >= quietUntil) {
            val text = ask(path)
            // No worker there (or no net): don't wait for it again on every tap.
            if (text == null && PAGE.none { path.startsWith(it) }) quietUntil = System.currentTimeMillis() + 60_000L
            val got = parse(text)
            if (got.isNotEmpty()) { runCatching { file?.writeText(text!!) }; return@withContext keep(path, got) }
        }
        val direct = runCatching { byKey() }.getOrDefault(emptyList()).map { it.toTrack() }
        if (direct.isNotEmpty()) return@withContext keep(path, direct)
        parse(runCatching { old?.readText() }.getOrNull())
    }

    /** What a phone asks only once in a while, or what an old worker does not know. */
    private val PAGE = listOf("/search", "/videos", "/find", "/channel", "/list")

    private fun keep(path: String, l: List<Track>) = l.also { synchronized(memory) { memory[path] = it } }

    internal fun parse(text: String?): List<Track> = runCatching {
        val a = JSONObject(text ?: return emptyList()).optJSONArray("songs") ?: JSONArray()
        (0 until a.length()).mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            val id = o.optString("id"); val title = o.optString("title").trim(); val by = o.optString("channel"); val thumb = o.optString("thumb")
            when (o.optString("kind")) {
                "channel" -> return@mapNotNull if (!id.matches(LONG)) null else Track("ch_$id", title, "", thumb, "ch:$id", 0, "Channel", channelId = id, face = thumb, followers = o.optLong("subs"))
                "playlist" -> return@mapNotNull if (!id.matches(LONG)) null else Track("pl_$id", title, by, thumb, "pl:$id", o.optInt("count"), "Playlist")
                "video" -> return@mapNotNull if (!id.matches(ID)) null
                else Track("yt_$id", title, by, thumb, "yt:$id", o.optInt("sec"), "Video", o.optLong("views"), title, o.optString("cid"), o.optString("face"), o.optLong("subs"), o.optString("at"))
            }
            if (!id.matches(ID)) null
            else names(o.optString("title"), o.optString("channel")).let { (name, by) -> Track("yt_$id", name, by, o.optString("thumb"), "yt:$id", o.optInt("sec"), "YouTube", full = o.optString("title")) }
        }.distinctBy { it.id }
    }.getOrDefault(emptyList())

    private val LONG = Regex("[A-Za-z0-9_-]{10,60}")
    private val ID = Regex("[A-Za-z0-9_-]{6,20}")
    private fun YtVideo.toTrack() = Track("yt_$id", songName(title), singer(channel), thumb, "yt:$id", 0, "YouTube", full = title)

    private val EXTRA = Regex("""[(\[][^)\]]*\b(official|video|audio|lyrics?|lyrical|hd|4k|full song|visuali[sz]er|remaster(ed)?|song)\b[^)\]]*[)\]]""", RegexOption.IGNORE_CASE)
    private val LEAD = Regex("""^\s*(full (video )?song|full video|lyrical( video)?|lyrics|official video|video( song)?|audio|new song)\s*[:\-–|]\s*""", RegexOption.IGNORE_CASE)
    private val TAIL = Regex("""\s*[-–,]?\s*\b(official (music |lyric |lyrical )?video|official audio|full video song|full video|full song|lyrical video|lyric video|music video|video song|lyrical|official)\s*$""", RegexOption.IGNORE_CASE)

    private val SHARP = Regex("""\s*[-–]?\s*\b(full hd|uhd|8k|4k|hd)([/ ]*(8k|4k|hd|uhd))*(\s*(music )?(video song|video|song))?\s*$""", RegexOption.IGNORE_CASE)

    /** "Dua Lipa - New Rules" by "DuaLipaVEVO" → "New Rules", "Dua Lipa". */
    internal fun names(title: String, channel: String): Pair<String, String> {
        val t = songName(title); val by = singer(channel)
        fun flat(s: String) = s.lowercase().filter { it.isLetterOrDigit() }
        val who = t.substringBefore(" - ", ""); val what = t.substringAfter(" - ", "").trim()
        return if (what.isNotBlank() && who.isNotBlank() && flat(who).let { it.contains(flat(by)) && flat(by).length > 1 }) what to who.trim() else t to by
    }

    /** Parts of a title that say nothing: "#Video", "New Song 2026", "New Hindi Song". */
    private val NOTHING = Regex("""#?\s*(new |full |official |latest )*(hindi |bangla |bengali |english |viral |romantic |music |lyrical )*(videos?|songs?|audio|lyrics?)( song)?( ?20\d\d)?""", RegexOption.IGNORE_CASE)

    /** "Kesariya - Brahmāstra | Ranbir Kapoor | Pritam (Official Video)" → "Kesariya - Brahmāstra". */
    fun songName(t: String): String {
        val whole = t.trim()
        val first = whole.replace(EXTRA, " ").replace(LEAD, "").split('|', '｜', '॥', '।').map { it.trim() }.filter { it.length > 1 }.let { l -> l.firstOrNull { !it.matches(NOTHING) } ?: l.firstOrNull() } ?: return whole
        return first.replace(SHARP, "").replace(TAIL, "").replace(SHARP, "").replace(Regex("""\s+"""), " ").trim(' ', '-', '–', ':', ',').ifBlank { whole }
    }

    fun singer(c: String): String = c.removeSuffix(" - Topic").replace(Regex("""(?<=\w)VEVO$""", RegexOption.IGNORE_CASE), "").trim()

    private fun p(path: String) = "https://image.tmdb.org/t/p/h632/$path.jpg"
    val artists = mapOf(
        SongLang.BANGLA to listOf(
            Artist("Habib Wahid", p("z6fejttgSIt0jX5ni5GJU2f4jSq")), Artist("Imran Mahmudul", p("jjDOutQgPAqxAHCrFQyvotYhC7c")), Artist("Tahsan Khan", p("fyH2x2kmQ31WnBBAay4aEmmxrNX")),
            Artist("Pritom Hasan", p("kZzFPM2Hj5pIpgAsc8xBy0R5JTj")), Artist("Ayub Bachchu", p("nyAJaONTxWVur0z542yb0YWvp6s")), Artist("Anupam Roy", p("tUqboj4jlpicwlqQNdIswQlRtPn"))
        ),
        SongLang.HINDI to listOf(
            Artist("Arijit Singh", p("2PebQIwbUQDOctnwQ0jSqTLQ5l9")), Artist("Shreya Ghoshal", p("rTmgSXriOmd6TyQVFXvf3DctYXQ")), Artist("Atif Aslam", p("cGZaaaq3AGchW0OF1i1bOtIabl3")),
            Artist("Jubin Nautiyal", p("fNXW2xHoukD8s2lqgNpJavrp4Fu")), Artist("Neha Kakkar", p("l0uwWpLPlwjNbZeKJw4yEziqYeR")), Artist("Sonu Nigam", p("lWoKKVb4caU4YeaP00DewHOE5Jp")),
            Artist("A.R. Rahman", p("3po8IwdtONY72BuXr7ZhZZ0ugxQ")), Artist("Badshah", p("kPYZ56EGciSLe9nMVn5UaAZqGHD")), Artist("Darshan Raval", p("ciHJ7i1fUPohRhcEAYfdno2Bc4H"))
        ),
        SongLang.ENGLISH to listOf(
            Artist("Taylor Swift", p("vr4QrJ23Cm8T7Y5sBN3UnnWrZ0q")), Artist("Ed Sheeran", p("mDxoabaCvvIBGrtqsmLftCRFQoY")), Artist("Billie Eilish", p("4K69OtW6PVQ8gDozNB9Ja4j5iQS")),
            Artist("Justin Bieber", p("gTpCFcIGkAI57CIXAlUeBKoh1w")), Artist("Dua Lipa", p("aCZmliGT5oDGiF8aKvxFbct5JQm")), Artist("The Weeknd", p("7s7Rhd5dalfg9lKX2NMIT5O2sBA")),
            Artist("Ariana Grande", p("d4HtCXm58GuqVJVGgDKFn0dEj8M")), Artist("Bruno Mars", p("h2ZqEqnD6Ve9psbB4YQoybEcWGh")), Artist("Charlie Puth", p("7QiEiDvh9Wqml9EYomgKn38huda"))
        )
    )
}
