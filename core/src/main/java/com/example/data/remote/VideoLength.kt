package com.example.data.remote

import com.example.data.model.StreamOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Request
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

/**
 * An API server names the title it was asked for, but the video behind it can be another one: a
 * 3-minute song for "Jawan", the first "Moana" for "Moana 2". Its length tells: each video's own
 * length (a few KB of the file are read) is held against the film's or episode's real one (TMDB).
 */
object VideoLength {
    /** DOUBT = a little off (another cut, or another film): used only when no other server has the title. */
    enum class Verdict { GOOD, DOUBT, WRONG }

    /** [real] = the lengths known for this name, in minutes (two films can share it); empty = not known. */
    fun judge(minutes: Int?, real: List<Int>, series: Boolean): Verdict {
        if (minutes == null) return Verdict.DOUBT
        if (real.isEmpty()) return when {
            series -> if (minutes < 4) Verdict.DOUBT else Verdict.GOOD
            minutes < 10 -> Verdict.WRONG
            minutes < 40 -> Verdict.DOUBT
            else -> Verdict.GOOD
        }
        return real.minOf { r ->
            val part = minutes.toDouble() / r; val off = abs(minutes - r)
            when {
                off <= (if (series) 5 else 3) -> Verdict.GOOD
                part in (if (series) 0.8..1.6 else 0.9..1.05) -> Verdict.GOOD
                // The same series is cut into longer or shorter episodes elsewhere ("Money Heist": 90 or 47 minutes).
                part in (if (series) 0.4..2.4 else 0.85..1.3) -> Verdict.DOUBT
                else -> Verdict.WRONG
            }
        }
    }

    /** What each language's videos are: an API gives one film per language, in several sizes. */
    suspend fun sort(ask: ApiServers.Ask, streams: List<StreamOption>, real: List<Int>): Map<Verdict, List<StreamOption>> = coroutineScope {
        streams.groupBy { it.audioLanguage.trim().lowercase() }.values.map { same ->
            async { judge(of(same), real, ask.series) to same }
        }.awaitAll().groupBy({ it.first }, { it.second }).mapValues { (_, l) -> val urls = l.flatten().map { it.url }.toSet(); streams.filter { it.url in urls } }
    }

    /** The length of the first of these that can be read. */
    suspend fun of(streams: List<StreamOption>): Int? {
        for (o in streams.take(2)) {
            read[o.url]?.let { return it }
            withTimeoutOrNull(3_000L) { runInterruptible(Dispatchers.IO) { runCatching { minutes(o) }.getOrNull() } }?.let {
                if (read.size > 300) read.clear()
                read[o.url] = it
                return it
            }
        }
        return null
    }

    private val read = ConcurrentHashMap<String, Int>()

    // ---------- The real length ----------

    private val known = ConcurrentHashMap<ApiServers.Ask, List<Int>>()

    /** Replaced in tests. */
    @Volatile var real: suspend (ApiServers.Ask) -> List<Int> = ::fromTmdb

    private suspend fun fromTmdb(a: ApiServers.Ask): List<Int> {
        known[a]?.let { return it }
        val want = Server2Client.matchName(a.title)
        if (want.length < 2) return emptyList()
        val found = withTimeoutOrNull(4_000L) {
            try {
                if (a.series) episode(a, want) else film(a, want)
            } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { null }
        } ?: return emptyList()
        if (known.size > 300) known.clear()
        known[a] = found
        return found
    }

    private suspend fun film(a: ApiServers.Ask, want: String): List<Int> = coroutineScope {
        val year = a.year.toIntOrNull()
        // In TMDB's search the year must be exact, and servers are often a year off.
        val hits = Tmdb.get("/search/movie?query=" + Tmdb.enc(want)).optJSONArray("results").objects().filter { o ->
            val y = o.text("release_date").take(4).toIntOrNull()
            year == null || y != null && abs(y - year) <= 1
        }
        val names = { o: org.json.JSONObject -> listOf(o.text("title"), o.text("original_title")).map(Server2Client::matchName) }
        val same = hits.filter { want in names(it) }.ifEmpty {
            // "Pushpa 2 The Rule" is "Pushpa 2: The Rule - Part 2" there.
            if (year == null || ' ' !in want) emptyList() else hits.filter { o -> names(o).any { it.startsWith("$want ") } }.take(1)
        }
        same.take(4).map { o -> async { Tmdb.get("/movie/${o.optInt("id")}").optInt("runtime") } }.awaitAll().filter { it > 0 }
    }

    private suspend fun episode(a: ApiServers.Ask, want: String): List<Int> = coroutineScope {
        val hits = Tmdb.get("/search/tv?query=" + Tmdb.enc(want)).optJSONArray("results").objects()
            .filter { want == Server2Client.matchName(it.text("name")) || want == Server2Client.matchName(it.text("original_name")) }
        hits.take(3).map { o ->
            async {
                runCatching { Tmdb.get("/tv/${o.optInt("id")}/season/${a.season}") }.getOrNull()?.optJSONArray("episodes").objects()
                    .firstOrNull { it.optInt("episode_number") == a.episode }?.optInt("runtime") ?: 0
            }
        }.awaitAll().filter { it > 0 }
    }

    // ---------- The video's own length ----------

    /** Minutes, or null when the video doesn't open or doesn't say. Replaced in tests. */
    @Volatile var minutes: (StreamOption) -> Int? = { o -> (if (o.format.equals("HLS", true)) hls(o) else file(o))?.let { (it / 60).toInt() } }

    private fun read(o: StreamOption, url: String, from: Long, count: Int, ranged: Boolean): ByteArray? {
        val b = Request.Builder().url(url).header("User-Agent", StreamHttp.userAgent(o))
        StreamHttp.requestHeaders(o).forEach { (k, v) -> b.header(k, v) }
        if (ranged) b.header("Range", "bytes=$from-${from + count - 1}")
        return StreamHttp.client.newCall(b.build()).execute().use { r ->
            // A server that ignores the range sends the start again: no use further on.
            if (!r.isSuccessful || from > 0 && r.code != 206) return null
            val s = r.body?.source() ?: return null
            s.request(count.toLong())
            s.buffer.readByteArray(minOf(count.toLong(), s.buffer.size))
        }
    }

    private fun file(o: StreamOption): Double? {
        val head = read(o, o.url, 0, 4096, true) ?: return null
        if (head.size > 4 && ByteBuffer.wrap(head).int == 0x1A45DFA3) return mkv(read(o, o.url, 0, 65_536, true) ?: return null)
        return mp4 { at, n -> if (at + n <= head.size) head.copyOfRange(at.toInt(), (at + n).toInt()) else read(o, o.url, at, n, true) }
    }

    /** Goes from box to box until "moov", which begins with the film's length. Seconds. */
    fun mp4(part: (at: Long, count: Int) -> ByteArray?): Double? {
        var at = 0L
        repeat(12) {
            val x = part(at, 64)?.takeIf { it.size >= 16 } ?: return null
            val b = ByteBuffer.wrap(x)
            var size = b.getInt(0).toLong() and 0xffffffffL
            val type = String(x, 4, 4, Charsets.ISO_8859_1)
            if (size == 1L) size = b.getLong(8)
            if (type == "moov") {
                if (x.size < 48 || String(x, 12, 4, Charsets.ISO_8859_1) != "mvhd") return null
                val long = x[16].toInt() == 1
                val scale = b.getInt(if (long) 36 else 28)
                val length = if (long) b.getLong(40) else b.getInt(32).toLong() and 0xffffffffL
                return if (scale > 0 && length > 0) length.toDouble() / scale else null
            }
            if (size < 8) return null
            at += size
        }
        return null
    }

    /** The length stands in the "Info" part near the start. Seconds. */
    fun mkv(x: ByteArray): Double? {
        fun find(from: Int, vararg id: Int): Int = (from..x.size - id.size).firstOrNull { i -> id.indices.all { x[i + it] == id[it].toByte() } } ?: -1
        val info = find(0, 0x15, 0x49, 0xA9, 0x66)
        if (info < 0) return null
        val s = find(info, 0x2A, 0xD7, 0xB1)
        val n = if (s < 0 || s + 4 > x.size) 0 else x[s + 3].toInt() and 0x7f
        val scale = if (n !in 1..8 || s + 4 + n > x.size) 1_000_000L else (0 until n).fold(0L) { v, i -> v shl 8 or (x[s + 4 + i].toLong() and 0xff) }
        val b = ByteBuffer.wrap(x)
        val f = find(info, 0x44, 0x89, 0x84).takeIf { it >= 0 && it + 7 <= x.size }
        val d = find(info, 0x44, 0x89, 0x88).takeIf { it >= 0 && it + 11 <= x.size }
        val length = if (f != null && (d == null || f < d)) b.getFloat(f + 3).toDouble() else if (d != null) b.getDouble(d + 3) else return null
        return (length * scale / 1e9).takeIf { it > 0 && it < 1e6 }
    }

    /** All its pieces together, once the list is whole (a live one has no length). */
    private fun hls(o: StreamOption): Double? {
        var url = o.url
        repeat(3) {
            val t = String(read(o, url, 0, 2 * 1024 * 1024, false) ?: return null)
            if (!t.trimStart().startsWith("#EXTM3U")) return null
            if ("#EXT-X-STREAM-INF" !in t) return if ("#EXT-X-ENDLIST" !in t) null
                else Regex("#EXTINF:([0-9.]+)").findAll(t).sumOf { it.groupValues[1].toDoubleOrNull() ?: 0.0 }.takeIf { it > 0 }
            val next = t.lines().dropWhile { !it.startsWith("#EXT-X-STREAM-INF") }.firstOrNull { it.isNotBlank() && !it.startsWith("#") } ?: return null
            url = java.net.URI(url).resolve(next.trim()).toString()
        }
        return null
    }
}
