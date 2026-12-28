package com.example.data.remote

import com.example.data.model.MediaCategoryType
import com.example.data.model.MediaItem
import com.example.data.model.StreamOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * "Cinedor Ultra": the titles that have a 2K or 4K video. The servers' lists don't say which ones do, so
 * the Admin app looks into the titles and the phones only read its list.
 *
 *  - The settings carry the newest ones, for the row on Home: "ultra": { "on": true, "at": 1790000000000, "top": [ … ] }
 *  - The whole list is a document of its own (config/ultra), read only when the page is opened.
 */
object Ultra {
    const val DOC = "ultra"
    /** How many the settings carry, and how many the whole list may hold. */
    const val TOP = 30
    const val MAX = 1500
    private const val URL_DOC = "https://firestore.googleapis.com/v1/projects/cinedor-60aac/databases/(default)/documents/config/ultra" +
        "?key=AIzaSyCddEpMsakf5vHeLlHuJLMPUCC50uTYOpY"

    /** [quality] = 2160 or 1440; [at] = its place in the list; [mine] = put in by hand. */
    class Entry(item: MediaItem, val quality: Int, val at: Long, val mine: Boolean = false) {
        val item: MediaItem = item.copy(qualityBadge = label(quality))
        val key: String get() = Waiting.key(item)
    }

    fun label(quality: Int): String = if (quality >= 2160) "4K" else "2K"

    /** The best picture among [links] that plays in the app or can be saved in it: 2160, 1440 or 0. */
    fun best(links: List<StreamOption>): Int = links
        .filter { QualityPlan.watch(it) == QualityPlan.Watch.PLAYER || QualityPlan.save(it) == QualityPlan.Save.IN_APP }
        .maxOfOrNull { QualityPlan.valueOf(QualityPlan.qualityName(it)) }?.takeIf { it >= 1440 } ?: 0

    /** The same film: the same name, and no more than a year apart when both years are known. */
    fun same(a: MediaItem, b: MediaItem): Boolean {
        if (Waiting.key(a) != Waiting.key(b)) return false
        val x = a.year.take(4).toIntOrNull(); val y = b.year.take(4).toIntOrNull()
        return x == null || y == null || kotlin.math.abs(x - y) <= 1 || Waiting.key(a).contains("|s")
    }

    // ---------- As text ----------

    fun write(e: Entry): JSONObject = JSONObject().apply {
        val m = e.item
        fun p(k: String, v: String) { if (v.isNotBlank()) put(k, v) }
        put("t", m.title); put("s", m.source); put("i", m.id); put("q", e.quality); put("o", e.at / 1000)
        p("p", m.posterUrl); if (m.detailPath != m.id) p("d", m.detailPath); p("y", m.year.take(4)); p("r", m.rating); p("c", m.country); p("l", m.languageBadge)
        if (m.mediaType != MediaCategoryType.MOVIE) put("k", m.mediaType.wireValue)
        if (m.genres.isNotEmpty()) put("g", m.genres.take(4).joinToString("|"))
        if (m.addedAt > 0) put("a", m.addedAt / 1000)
        if (e.mine) put("m", 1)
    }

    fun read(o: JSONObject): Entry? {
        val id = o.optString("i"); val title = o.optString("t"); val q = o.optInt("q")
        if (id.isBlank() || title.isBlank() || q < 1440) return null
        return Entry(
            MediaItem(
                id = id, title = title, posterUrl = o.optString("p"), source = o.optString("s").ifBlank { "moviebox" }, detailPath = o.optString("d").ifBlank { if (id.startsWith("/")) id else "" },
                year = o.optString("y"), rating = o.optString("r"), country = o.optString("c"), languageBadge = o.optString("l"),
                mediaType = MediaCategoryType.entries.firstOrNull { it.wireValue == o.optString("k") } ?: MediaCategoryType.MOVIE,
                genres = o.optString("g").split('|').filter { it.isNotBlank() }, addedAt = o.optLong("a") * 1000
            ), q, o.optLong("o") * 1000, o.optInt("m") == 1
        )
    }

    fun readList(a: JSONArray?): List<Entry> = if (a == null) emptyList() else (0 until a.length()).mapNotNull { i -> a.optJSONObject(i)?.let(::read) }

    // ---------- On the phone ----------

    @Volatile private var on = true
    @Volatile private var at = 0L
    @Volatile private var top: List<Entry> = emptyList()
    @Volatile private var whole: List<Entry>? = null
    @Volatile var now: () -> Long = System::currentTimeMillis

    /** Tests replace this. The document's own text, null when it can't be read. */
    @Volatile var askDoc: () -> String? = {
        runCatching {
            val c = (URL(URL_DOC).openConnection() as HttpURLConnection).apply { connectTimeout = 6000; readTimeout = 15000; setRequestProperty("User-Agent", "Cinedor-App") }
            try {
                if (c.responseCode != 200) null
                else JSONObject(c.inputStream.bufferedReader().use { it.readText() }).optJSONObject("fields")?.optJSONObject("json")?.optString("stringValue")
            } finally { c.disconnect() }
        }.getOrNull()
    }

    /** Reads "ultra" from the Admin settings. */
    fun update(o: JSONObject?) {
        on = o?.optBoolean("on", true) ?: false
        at = o?.optLong("at") ?: 0L
        top = readList(o?.optJSONArray("top"))
    }

    /** What may show: no 18+, nothing that still waits, no titles of a server that is switched off. */
    private fun shown(list: List<Entry>): List<MediaItem> = list.filter { TitleVersions.serverAllowed(it.item) && !Waiting.isAdult(it.item) && Waiting.visible(it.item) }
        .mapNotNull { TitleEdits.applyLate(it.item) }.distinctBy { it.source + it.id }.also { TitleVersions.remember(it) }

    /** The row on Home. */
    fun row(): List<MediaItem> = if (!on) emptyList() else shown(top)

    private val file get() = ConsoleSource.cacheDir?.let { File(it, "ultra_list.json") }
    private const val PAUSE = 2 * 3_600_000L

    /**
     * The whole list. The document is read again only when the Admin app changed it, and by itself not more
     * than once in two hours: 10,000 phones share Firebase's free limit. [force] = pulled down to refresh.
     */
    suspend fun all(force: Boolean = false): List<MediaItem> = withContext(Dispatchers.IO) {
        if (!on) return@withContext emptyList()
        val saved = runCatching { file?.takeIf { it.exists() }?.let { JSONObject(it.readText()) } }.getOrNull()
        val stale = saved == null || saved.optLong("at") < at && (force || now() - saved.optLong("read") !in 0..PAUSE)
        val fresh = if (stale) askDoc()?.let { t -> runCatching { JSONObject(t).optJSONArray("list") }.getOrNull() } else null
        if (fresh != null) runCatching { file?.writeText(JSONObject().put("at", at).put("read", now()).put("list", fresh).toString()) }
        val list = if (fresh != null) readList(fresh) else whole ?: readList(saved?.optJSONArray("list"))
        whole = list
        // The settings may already know newer ones than the document this phone keeps.
        val newer = top.filter { t -> list.none { same(it.item, t.item) } }
        shown((newer + list).sortedByDescending { it.at })
    }

    /** For tests. */
    fun forget() { whole = null; top = emptyList(); at = 0L; on = true }
}
