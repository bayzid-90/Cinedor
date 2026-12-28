package com.example.data.remote

import com.example.data.model.MediaItem
import com.example.data.model.StreamOption
import com.example.data.model.isSeriesLike
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.Request
import org.json.JSONObject
import java.util.Collections
import java.util.concurrent.TimeUnit

/**
 * Which languages a link really has. The rules are the same for every server, also one added later in the
 * Admin app. In this order:
 *  1. what the admin set by hand ("sounds" in the settings),
 *  2. what is written inside the video,
 *  3. what the server says,
 *  4. the film's own language (TMDB).
 * When none of them knows, the link has no language here: nothing is guessed.
 *
 *     "sounds": { "king": { "title": "King", "year": "2026", "set": { "2|1080p|original": "Hindi" } } }
 */
object TrueSound {
    private class Fix(val year: Int?, val series: Boolean, val set: Map<String, List<String>>)

    private val changes = MutableStateFlow(0)
    /** Changes when more is known. */
    val version: StateFlow<Int> get() = changes

    private val inside = Collections.synchronizedMap(object : LinkedHashMap<String, List<String>>(64, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<String>>) = size > 1500
    })
    private val films = Collections.synchronizedMap(HashMap<String, String>())
    @Volatile private var fixes: Map<String, Fix> = emptyMap()

    // ---- The title that is open ----

    private class Open(val key: String, val film: String, val server: Int, val language: String, val set: Map<String, List<String>>)
    @Volatile private var open: Open? = null

    /** The film's own language ("Korean"), or "" while it isn't known. */
    val film: String get() = open?.film.orEmpty()

    fun update(o: JSONObject?) {
        fixes = if (o == null) emptyMap() else buildMap {
            o.keys().forEach { k ->
                val t = o.optJSONObject(k) ?: return@forEach
                val set = t.optJSONObject("set") ?: return@forEach
                put(k, Fix(t.optString("year").take(4).toIntOrNull(), t.optBoolean("series"), set.keys().asSequence().associateWith { names(set.optString(it)) }.filterValues { it.isNotEmpty() }))
            }
        }
    }

    private fun fixFor(item: MediaItem): Map<String, List<String>> {
        val all = fixes
        if (all.isEmpty()) return emptyMap()
        val f = all[QualityPlan.titleKey(TitleEdits.originalKey(item.title) ?: item.title)] ?: all[QualityPlan.titleKey(item.title)] ?: return emptyMap()
        val year = item.year.take(4).toIntOrNull()
        // Another film with the same name isn't touched.
        if (!f.series && f.year != null && year != null && kotlin.math.abs(f.year - year) > 1) return emptyMap()
        return f.set
    }

    /** The title whose links are asked about from now on. */
    fun open(item: MediaItem) {
        val key = filmKey(item)
        val own = TitleVersions.languageOf(item)
        open = Open(key, films[key].orEmpty(), TitleVersions.serverOf(item), own, fixFor(item))
        changes.value++
    }

    fun close() { open = null }

    // ---- Names ----

    private val several = Regex("(?i)\\b(dual|multi)\\b")

    /** "Hindi + English" → both; "Dual Audio" → none. */
    fun names(text: String): List<String> =
        text.split('+', ',', '/', '&', '|').map { it.replace(several, " ").trim() }
            .filter { p -> p.any(Char::isLetter) && !p.equals("audio", true) }.map { AudioLangs.canonical(it) }.distinct()

    /** "Original" is the film's own language when that is known. */
    fun norm(name: String): String = if (name == "Original") film.ifBlank { name } else name

    /** Indian films and those around them: nobody dubs them into English, but many tools write "English" by themselves. */
    private val near = setOf("Hindi", "Tamil", "Telugu", "Bangla", "Malayalam", "Kannada", "Urdu", "Marathi", "Punjabi", "Gujarati")

    private fun live(o: StreamOption) = o.label.contains("live", true)

    private fun said(o: StreamOption): List<String> {
        val l = names(o.audioLanguage)
        if (l.isNotEmpty()) return l.map(::norm).distinct()
        if (several.containsMatchIn(o.audioLanguage) || live(o)) return emptyList()
        val now = open ?: return emptyList()
        // The opened copy's own server: its links are in the copy's language. MovieBox says which of its copies is the original.
        if (now.server != QualityPlan.serverOf(o)) return emptyList()
        return if (now.language != "Original") names(now.language) else if (now.server == 1) listOf(norm("Original")) else emptyList()
    }

    /** The languages of [o], the first sound first; empty = nobody knows. */
    fun of(o: StreamOption): List<String> {
        open?.set?.get(QualityPlan.key(o))?.let { return it }
        val said = said(o)
        val tracks = inside[keyOf(o)].orEmpty()
        val named = tracks.filter { it.isNotBlank() }.distinct()
        if (named.isNotEmpty()) {
            if (named == listOf("English") && film in near && "English" !in said) return listOf(film)
            val left = said - named.toSet() - "Original"
            return if (tracks.count { it.isBlank() } == 1 && left.size == 1) tracks.map { it.ifBlank { left[0] } }.distinct() else named
        }
        if (said.isNotEmpty()) return said
        return listOf(film).filter { it.isNotBlank() && !live(o) && !several.containsMatchIn(o.audioLanguage) }
    }

    /** True when it isn't only the server's word. */
    fun sure(o: StreamOption): Boolean = open?.set?.containsKey(QualityPlan.key(o)) == true || inside[keyOf(o)].orEmpty().any { it.isNotBlank() }

    /** Names for the sounds the player found in [o], one each ("" = not known). */
    fun tracks(o: StreamOption, found: List<String>): List<String> {
        // Set by hand: in the admin's order, unless the video names the very same ones itself.
        open?.set?.get(QualityPlan.key(o))?.takeIf { it.size == found.size && it.toSet() != found.toSet() }?.let { return it }
        val known = inside[keyOf(o)].orEmpty().takeIf { it.size == found.size }
        val all = found.mapIndexed { i, n -> n.ifBlank { known?.get(i).orEmpty() } }
        val left = said(o) - all.toSet() - "Original"
        return if (all.count { it.isBlank() } == 1 && left.size == 1) all.map { it.ifBlank { left[0] } } else all
    }

    // ---- Looking inside ----

    private val videoFile = Regex("\\.(mp4|mkv|mov|m4v|webm)$", RegexOption.IGNORE_CASE)

    /** An address is signed anew each time; the file stays the same. */
    private fun keyOf(o: StreamOption): String {
        val u = FilePart.whole(o.url)
        val p = u.substringBefore('?')
        return if (videoFile.containsMatchIn(p)) p else u
    }

    /** What the player heard in the video itself. */
    fun learn(o: StreamOption, found: List<String>) {
        if (found.none { it.isNotBlank() } || o.url.isBlank()) return
        val k = keyOf(o)
        val old = inside[k].orEmpty()
        val next = if (old.size == found.size) found.mapIndexed { i, n -> n.ifBlank { old[i] } } else if (old.count { it.isNotBlank() } > found.size) old else found
        if (next != old) { inside[k] = next; changes.value++ }
    }

    private val client by lazy { StreamHttp.client.newBuilder().callTimeout(12, TimeUnit.SECONDS).build() }

    /** Tests replace this. Up to [size] bytes from a place in the video, or null. */
    @Volatile var read: (o: StreamOption, from: Long, size: Int) -> ByteArray? = { o, from, size ->
        val r = Request.Builder().url(FilePart.whole(o.url))
        StreamHttp.requestHeaders(o).forEach { (k, v) -> r.header(k, v) }
        r.header("User-Agent", StreamHttp.userAgent(o))
        val list = isList(o)
        if (!list) r.header("Range", "bytes=$from-${from + size - 1}")
        client.newCall(r.build()).execute().use { a ->
            val s = a.body?.source()
            if (!a.isSuccessful || s == null || (from > 0 && a.code != 206)) null
            else { s.request(size.toLong()); s.buffer.readByteArray(minOf(s.buffer.size, size.toLong())) }
        }
    }

    private fun isList(o: StreamOption) = o.format.contains("hls", true) || o.format.contains("m3u8", true) || o.url.substringBefore('?').endsWith(".m3u8", true)

    /** The languages written inside [o]; null when it couldn't be read. */
    fun peek(o: StreamOption): List<String>? = runCatching {
        if (isList(o)) read(o, 0, 256 * 1024)?.let { SoundTracks.ofPlaylist(String(it, Charsets.UTF_8)) } else SoundTracks { from, size -> read(o, from, size) }.load()
    }.getOrNull()

    private fun canPeek(o: StreamOption) = o.url.startsWith("http") && !live(o) && QualityPlan.watch(o) == QualityPlan.Watch.PLAYER && !o.format.contains("dash", true)

    /** Looks inside the links that aren't known yet, [first] first: a few KB each, three at a time. */
    suspend fun look(links: List<StreamOption>, first: StreamOption? = null, most: Int = MOST) = coroutineScope {
        val gate = Semaphore(3)
        (listOfNotNull(first) + links).filter(::canPeek).distinctBy(::keyOf).filter { inside[keyOf(it)] == null }.take(most).map { o ->
            async(Dispatchers.IO) {
                gate.withPermit {
                    val got = runInterruptible { peek(o) }
                    val k = keyOf(o)
                    // The player may have told it meanwhile.
                    if (inside[k] == null) { inside[k] = got.orEmpty(); if (!got.isNullOrEmpty()) changes.value++ }
                }
            }
        }.awaitAll()
        Unit
    }

    // ---- The film's own language ----

    /** Tests replace this: TMDB's answers for a name. */
    @Volatile var ask: suspend (name: String, series: Boolean) -> List<JSONObject> = { name, series ->
        Tmdb.get("/search/${if (series) "tv" else "movie"}?query=" + Tmdb.enc(name)).optJSONArray("results").objects()
    }

    private fun flat(s: String) = java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFD).replace(Regex("[^\\p{L}\\p{N}\\p{Mc}]"), "")
    private fun nameOf(item: MediaItem) = TitleVersions.searchName(item.title).ifBlank { item.title }.replace(Regex("(?i)\\s+(s\\d{1,2}(\\s*[-–]\\s*s?\\d{1,2})?|season\\s*\\d+.*)$"), "").trim()
    private fun filmKey(item: MediaItem) = flat(nameOf(item)) + "|" + item.year.take(4) + "|" + item.isSeriesLike

    /** Asks for it once per title; the open title's names change when it comes. */
    suspend fun askFilm(item: MediaItem): String {
        val key = filmKey(item)
        val known = films[key] ?: try {
            filmIn(ask(nameOf(item), item.isSeriesLike), nameOf(item), item.year, item.isSeriesLike).also { films[key] = it }
        } catch (e: CancellationException) { throw e } catch (e: Exception) { return "" }
        open?.takeIf { it.key == key && it.film != known }?.let { open = Open(it.key, known, it.server, it.language, it.set); changes.value++ }
        return known
    }

    /** "" when several films with that name are in different languages and the year doesn't tell which. */
    fun filmIn(hits: List<JSONObject>, name: String, year: String, series: Boolean): String {
        val y = year.take(4).toIntOrNull()
        fun yearOf(o: JSONObject) = (o.text("release_date").ifBlank { o.text("first_air_date") }).take(4).toIntOrNull()
        val same = hits.filter { o -> listOf("title", "name", "original_title", "original_name").any { flat(o.text(it)) == flat(name) } }
        val fit = same.filter { o -> y == null || yearOf(o)?.let { kotlin.math.abs(it - y) <= 1 } == true }
        fun one(l: List<JSONObject>) = l.map { it.text("original_language").let { c -> if (c == "cn") "Chinese" else AudioLangs.ofCode(c) } }.filter { it.isNotBlank() }.distinct().singleOrNull()
        // Small films share a big one's name: the one nearly everybody means counts.
        fun known(l: List<JSONObject>): List<JSONObject> {
            val by = l.sortedByDescending { it.optInt("vote_count") }
            return if (by.size > 1 && by[0].optInt("vote_count") >= maxOf(200, by[1].optInt("vote_count") * 20)) by.take(1) else l
        }
        // A series is dated by its newest season on some servers.
        return one(known(fit)) ?: (if (fit.isEmpty() && series) one(known(same)) else null).orEmpty()
    }

    fun forget() { inside.clear(); films.clear(); open = null; fixes = emptyMap(); changes.value++ }

    const val MOST = 14
}
