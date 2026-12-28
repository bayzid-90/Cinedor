package com.example.data.remote

import com.example.data.model.StreamOption
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit

/**
 * An "Auto" video begins with a list of its sizes and then an index of all its pieces (about half a MB for
 * a film). The player reads the index of the first size listed, then the one of the size it really
 * plays. Here the smallest size is put first, so only one index is read, and both are fetched ahead.
 */
object PlaylistWarmer {
    class Page(val body: ByteArray, val url: String, val at: Long = System.currentTimeMillis())

    private const val KEEP_MS = 10 * 60_000L
    private const val MOST = 14
    private const val MAX_BYTES = 4L * 1024 * 1024
    private val pages = ConcurrentHashMap<String, Future<Page?>>()
    private val order = java.util.concurrent.ConcurrentLinkedQueue<String>()
    private val pool = Executors.newFixedThreadPool(3) { r -> Thread(r, "playlists").apply { isDaemon = true } }

    /** What a size really needs, read from its index: the list itself often says far less. */
    class Sizes(val bitrates: Map<Int, Int>, val pieceSeconds: Double)
    private val real = ConcurrentHashMap<String, Sizes>()

    /** The real numbers of an "Auto" video by the bitrate its list gives; what isn't read yet is missing. */
    fun sizesOf(url: String): Sizes? = real[url]

    /** The bitrate (bits a second) nine of ten pieces stay under, and the usual length of a piece; null = the index has no sizes. */
    fun measure(index: String): Pair<Int, Double>? {
        val lengths = ArrayList<Double>(); val rates = ArrayList<Double>()
        var seconds = 0.0
        index.lineSequence().forEach { l ->
            if (l.startsWith("#EXTINF:")) { seconds = l.substring(8).substringBefore(',').trim().toDoubleOrNull() ?: 0.0; if (seconds > 0) lengths += seconds }
            else if (l.startsWith("#EXT-X-BYTERANGE:") && seconds > 1) l.substring(17).substringBefore('@').trim().toLongOrNull()?.let { rates += it * 8 / seconds }
        }
        if (lengths.isEmpty() || rates.size < 3) return null
        rates.sort(); lengths.sort()
        return rates[(rates.size * 9 / 10).coerceAtMost(rates.lastIndex)].toInt() to lengths[lengths.size / 2]
    }

    private fun learn(master: String, bandwidth: Int, page: Page) {
        val (rate, seconds) = measure(String(page.body)) ?: return
        synchronized(real) {
            if (real.size > 40) real.clear()
            val old = real[master]
            real[master] = Sizes(old?.bitrates.orEmpty() + (bandwidth to rate), old?.pieceSeconds ?: seconds)
        }
    }

    /** The indexes of the bigger sizes, once the video runs: climbing then costs nothing, and their real needs are known. */
    fun warmRest(o: StreamOption) {
        if (!fits(o)) return
        val f = pages[o.url] ?: return
        val master = runCatching { if (f.isDone) f.get() else null }.getOrNull() ?: return
        sizes(String(master.body)).drop(1).take(3).forEach { (bw, uri) ->
            master.url.toHttpUrlOrNull()?.resolve(uri)?.toString()?.let { start(it, o) { p -> learn(o.url, bw, p); p } }
        }
    }

    /** Bandwidth and address of each size, in the list's order. */
    private fun sizes(master: String): List<Pair<Int, String>> {
        val lines = master.lines()
        return lines.indices.filter { lines[it].startsWith("#EXT-X-STREAM-INF") }.mapNotNull { i ->
            val uri = lines.drop(i + 1).firstOrNull { it.isNotBlank() && !it.startsWith("#") }?.trim() ?: return@mapNotNull null
            (Regex("[:,]BANDWIDTH=(\\d+)").find(lines[i])?.groupValues?.get(1)?.toIntOrNull() ?: 0) to uri
        }
    }

    /** Which of these sounds is the film's own (set by the app; -1 = can't be told). */
    @Volatile var originalAudio: (List<String>) -> Int = { -1 }

    fun fits(o: StreamOption): Boolean =
        (o.format.equals("HLS", true) || o.url.contains(".m3u8", true)) && !o.label.contains("Live", true) && o.url.startsWith("http")

    /** Starts fetching the list of sizes and the index of the smallest one. Calling it twice costs nothing. */
    fun warm(o: StreamOption) {
        if (!fits(o)) return
        start(o.url, o) { page ->
            val text = String(page.body)
            if (!text.contains("#EXT-X-STREAM-INF")) return@start page
            val sorted = originalSound(smallFirst(text), originalAudio)
            firstUrl(sorted, page.url)?.let { u -> val bw = sizes(sorted).firstOrNull()?.first ?: 0; start(u, o) { p -> learn(o.url, bw, p); p } }
            soundUrl(sorted, page.url)?.let { start(it, o) { p -> p } }
            Page(sorted.toByteArray(), page.url)
        }
    }

    /** What was fetched for [url]; waits for it when it is on its way. Null = the player asks for it itself. */
    fun take(url: String): Page? {
        val f = pages[url] ?: return null
        val p = try { f.get(9, TimeUnit.SECONDS) } catch (e: InterruptedException) {
            // The player was closed while waiting: let it stop.
            Thread.currentThread().interrupt()
            return null
        } catch (e: Exception) { null }
        if (p == null || System.currentTimeMillis() - p.at > KEEP_MS) { pages.remove(url, f); return null }
        return p
    }

    private fun start(url: String, o: StreamOption, then: (Page) -> Page) {
        pages[url]?.let { f -> if (!f.isDone || runCatching { f.get() }.getOrNull()?.let { System.currentTimeMillis() - it.at < KEEP_MS } == true) return }
        val job = java.util.concurrent.FutureTask { runCatching { fetch(url, o)?.let(then) }.getOrNull() }
        pages[url] = job
        order.remove(url); order.add(url)
        while (order.size > MOST) order.poll()?.let { pages.remove(it) }
        pool.execute(job)
    }

    private fun fetch(url: String, o: StreamOption): Page? {
        val req = Request.Builder().url(url).header("User-Agent", StreamHttp.userAgent(o))
            .apply { StreamHttp.requestHeaders(o).forEach { (k, v) -> header(k, v) } }.build()
        return StreamHttp.client.newCall(req).execute().use { r ->
            if (!r.isSuccessful) return null
            val source = r.body?.source() ?: return null
            source.request(MAX_BYTES + 1)
            if (source.buffer.size > MAX_BYTES) return null
            val body = source.readByteArray()
            val text = String(body)
            // A list that still grows (a live channel) is never kept.
            if (!text.startsWith("#EXTM3U") || !(text.contains("#EXT-X-STREAM-INF") || text.contains("#EXT-X-ENDLIST"))) null
            else Page(body, r.request.url.toString())
        }
    }

    /** The same list with its sizes from small to big. */
    fun smallFirst(master: String): String {
        val lines = master.lines()
        val sizes = mutableListOf<Pair<Long, List<String>>>()
        val rest = mutableListOf<String>()
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            if (!line.startsWith("#EXT-X-STREAM-INF")) { rest += line; i++; continue }
            val entry = mutableListOf(line)
            i++
            while (i < lines.size) { entry += lines[i]; i++; if (entry.last().isNotBlank() && !entry.last().startsWith("#")) break }
            sizes += (Regex("[:,]BANDWIDTH=(\\d+)").find(line)?.groupValues?.get(1)?.toLongOrNull() ?: Long.MAX_VALUE) to entry
        }
        return (rest.dropLastWhile { it.isBlank() } + sizes.sortedBy { it.first }.flatMap { it.second }).joinToString("\n") + "\n"
    }

    private fun isSound(line: String) = line.startsWith("#EXT-X-MEDIA") && "TYPE=AUDIO" in line
    private fun value(line: String, name: String) = Regex("[:,]$name=\"([^\"]*)\"").find(line)?.groupValues?.get(1).orEmpty()

    /** Marks the film's own sound as the one to begin with, so another one isn't loaded first and dropped. */
    fun originalSound(master: String, pick: (List<String>) -> Int): String {
        val lines = master.lines()
        val sounds = lines.filter(::isSound)
        if (sounds.size < 2 || sounds.map { value(it, "GROUP-ID") }.distinct().size > 1) return master
        val names = sounds.map { l ->
            value(l, "NAME") + " " + value(l, "LANGUAGE").takeIf { it.isNotBlank() && it != "und" }
                ?.let { java.util.Locale.forLanguageTag(it).getDisplayLanguage(java.util.Locale.ENGLISH) }.orEmpty()
        }
        val own = sounds.getOrNull(pick(names)) ?: return master
        return lines.joinToString("\n") { l ->
            if (!isSound(l)) l else l.replace(Regex(",DEFAULT=(YES|NO)"), "") + if (l == own) ",DEFAULT=YES" else ",DEFAULT=NO"
        }
    }

    private fun soundUrl(master: String, base: String): String? {
        val sounds = master.lines().filter(::isSound)
        val uri = value(sounds.firstOrNull { "DEFAULT=YES" in it } ?: sounds.firstOrNull() ?: return null, "URI")
        return if (uri.isBlank()) null else base.toHttpUrlOrNull()?.resolve(uri)?.toString()
    }

    private fun firstUrl(master: String, base: String): String? {
        val lines = master.lines()
        val at = lines.indexOfFirst { it.startsWith("#EXT-X-STREAM-INF") }
        val uri = lines.drop(at + 1).firstOrNull { it.isNotBlank() && !it.startsWith("#") }?.trim() ?: return null
        return base.toHttpUrlOrNull()?.resolve(uri)?.toString()
    }
}
