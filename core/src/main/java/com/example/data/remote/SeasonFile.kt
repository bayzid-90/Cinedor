package com.example.data.remote

import java.net.URI

/**
 * One episode inside a file that holds many ("Season 1 Complete.mkv"). Which part of the file it is
 * is written after the link the way browsers do it, "….mkv#t=2710,5405" (seconds): the part after # is
 * never sent to the server, each episode has a link of its own, and the player plays only that part.
 */
object FilePart {
    private val mark = Regex("#t=(\\d+)(?:,(\\d+))?$")

    /** [endMs] 0 = to the end of the file. */
    data class Part(val startMs: Long, val endMs: Long)

    fun of(url: String): Part? = mark.find(url)?.let { m ->
        Part(m.groupValues[1].toLong() * 1000, (m.groupValues[2].toLongOrNull() ?: 0L) * 1000)
    }

    fun put(url: String, startMs: Long, endMs: Long): String =
        url.substringBefore('#') + "#t=${startMs / 1000}" + if (endMs > 0) ",${(endMs + 999) / 1000}" else ""

    /** The whole file, for saving it. */
    fun whole(url: String): String = url.replace(mark, "")

    /**
     * Start and end of episode number [n] (1 = the first in the file) out of [count].
     * The file's own chapter marks when there is one per episode; else the episodes' running times
     * stretched to the file's length (equal parts when they aren't known), moved to where the end
     * credits nearby stop ([quietEnds]); with no credits there, [margin] early and [margin] late.
     * Null when nothing is known about the file, or it doesn't reach that episode.
     */
    fun find(n: Int, count: Int, lengthMs: Long, chapters: List<Chapter>, minutes: List<Int>, quietEnds: List<Long> = emptyList(), margin: Long = 60_000L): Part? {
        if (n < 1 || count < 1 || n > count) return null
        if (count == 1) return Part(0, 0)
        episodeStarts(chapters, count)?.let { return Part(it[n - 1], it.getOrNull(n) ?: 0L) }
        val times = minutes.takeIf { it.size == count && it.all { m -> m > 0 } }
        val total = if (lengthMs > 0) lengthMs else (times?.sum() ?: return null) * 60_000L
        val held = if (times != null) heldBy(total, times) else count
        if (n > held) return null
        val weights = (times ?: List(count) { 1 }).take(held)
        val all = weights.sum().toDouble()
        fun guess(k: Int) = (weights.take(k).sum() / all * total).toLong()
        fun exact(k: Int): Long? {
            val near = minOf(300_000L, (minOf(weights[k - 1], weights[k]) / all * total * 0.4).toLong())
            return quietEnds.minByOrNull { kotlin.math.abs(it - guess(k)) }?.takeIf { kotlin.math.abs(it - guess(k)) <= near }
        }
        val start = if (n == 1) 0L else exact(n - 1)?.let { it - 3_000 } ?: (guess(n - 1) - margin)
        val end = if (n == held) 0L else exact(n) ?: (guess(n) + margin)
        return Part(start.coerceAtLeast(0), end)
    }

    /** How many of these episodes a file this long holds: all of them, or fewer when the season is still coming out. */
    private fun heldBy(total: Long, minutes: List<Int>): Int {
        fun off(k: Int) = kotlin.math.abs(total / (minutes.take(k).sum() * 60_000.0) - 1)
        return if (off(minutes.size) < 0.1) minutes.size else (1..minutes.size).minByOrNull(::off)!!
    }

    /** The chapters that begin an episode: one each, or the ones named so ("Episode 3", "S01E03"). */
    private fun episodeStarts(chapters: List<Chapter>, count: Int): List<Long>? {
        val inOrder = chapters.sortedBy { it.startMs }
        if (inOrder.size == count) return inOrder.map { it.startMs }
        val named = Regex("(?i)\\b(episode|ep|e)[ ._-]?0*(\\d{1,3})\\b|s\\d{1,2}e0*(\\d{1,3})")
        val byName = inOrder.mapNotNull { c -> named.find(c.name)?.let { m -> m.groupValues.drop(2).last { it.isNotEmpty() } to c.startMs } }.distinctBy { it.first }
        return byName.map { it.second }.takeIf { it.size == count }
    }
}

data class Chapter(val startMs: Long, val name: String)

/** Length, chapters and end credits of an .mkv, from a few KB of the file ([read] gives bytes from a place). */
class MkvHead(private val read: (from: Long, size: Int) -> ByteArray?) {
    var lengthMs = 0L; private set
    var chapters: List<Chapter> = emptyList(); private set

    /**
     * Where stretches of nearly empty picture (end credits, white on black) stop, found from how many
     * bytes each few seconds of the file take. Only after [load].
     */
    var quietEnds: List<Long> = emptyList(); private set
    private var cuesAt = -1L

    private var scale = 1_000_000L

    private class El(val id: Long, val at: Int, val size: Long)

    private fun number(b: ByteArray, at: Int, len: Int): Long { var v = 0L; for (i in at until at + len) v = (v shl 8) or (b[i].toLong() and 0xff); return v }

    /** The element at [at]; null past the end. Size -1 = not known. */
    private fun element(b: ByteArray, at: Int): El? {
        fun width(i: Int): Int { val f = b[i].toInt() and 0xff; if (f == 0) return 0; return Integer.numberOfLeadingZeros(f) - 23 }
        if (at >= b.size) return null
        val w = width(at); if (w !in 1..4 || at + w >= b.size) return null
        val sAt = at + w; val sw = width(sAt); if (sw == 0 || sAt + sw > b.size) return null
        val raw = number(b, sAt, sw) and ((1L shl (7 * sw)) - 1)
        return El(number(b, at, w), sAt + sw, if (raw == (1L shl (7 * sw)) - 1) -1 else raw)
    }

    private inline fun children(b: ByteArray, from: Int, to: Int, each: (El) -> Unit) {
        var i = from
        while (i < to) {
            val e = element(b, i) ?: return
            each(e)
            if (e.size < 0 || e.at + e.size > to) return
            i = (e.at + e.size).toInt()
        }
    }

    private fun El.whole(b: ByteArray) = size >= 0 && at + size <= b.size
    private fun num(b: ByteArray, e: El) = if (e.whole(b) && e.size <= 8) number(b, e.at, e.size.toInt()) else 0L

    fun load(): Boolean {
        val b = read(0, 64 * 1024) ?: return false
        val top = element(b, 0)?.takeIf { it.id == 0x1A45DFA3L } ?: return false
        val seg = element(b, (top.at + top.size).toInt())?.takeIf { it.id == 0x18538067L } ?: return false
        var info: Long = -1; var chap: Long = -1
        var gotChapters = false
        children(b, seg.at, b.size) { e ->
            when (e.id) {
                0x114D9B74L -> if (e.whole(b)) children(b, e.at, (e.at + e.size).toInt()) { s ->
                    var id = 0L; var pos = -1L
                    if (s.id == 0x4DBBL && s.whole(b)) children(b, s.at, (s.at + s.size).toInt()) { x -> if (x.id == 0x53ABL) id = num(b, x) else if (x.id == 0x53ACL) pos = num(b, x) }
                    if (pos >= 0 && id == 0x1549A966L) info = seg.at + pos
                    if (pos >= 0 && id == 0x1043A770L) chap = seg.at + pos
                    if (pos >= 0 && id == 0x1C53BB6BL) cuesAt = seg.at + pos
                }
                0x1549A966L -> if (e.whole(b)) readInfo(b, e)
                0x1043A770L -> if (e.whole(b)) { readChapters(b, e); gotChapters = true }
            }
        }
        if (lengthMs == 0L && info > 0) far(info, 0x1549A966L) { x, e -> readInfo(x, e) }
        if (!gotChapters && chap > 0) far(chap, 0x1043A770L) { x, e -> readChapters(x, e) }
        return lengthMs > 0
    }

    private fun far(at: Long, id: Long, use: (ByteArray, El) -> Unit) {
        val b = read(at, 48 * 1024) ?: return
        element(b, 0)?.takeIf { it.id == id && it.whole(b) }?.let { use(b, it) }
    }

    /** Reads the file's index (some 100 KB) for [quietEnds]. */
    fun loadQuiet() {
        if (cuesAt <= 0) return
        val size = read(cuesAt, 32)?.let { element(it, 0) }?.takeIf { it.id == 0x1C53BB6BL && it.size in 1..3_000_000 } ?: return
        val b = read(cuesAt, size.at + size.size.toInt()) ?: return
        val times = ArrayList<Long>(); val places = ArrayList<Long>()
        children(b, size.at, b.size) { p ->
            var t = -1L; var at = -1L
            children(b, p.at, (p.at + p.size).toInt()) { x ->
                if (x.id == 0xB3L) t = num(b, x) * scale / 1_000_000
                if (x.id == 0xB7L && at < 0) children(b, x.at, (x.at + x.size).toInt()) { y -> if (y.id == 0xF1L) at = num(b, y) }
            }
            if (t >= 0 && at >= 0 && (times.isEmpty() || t > times.last())) { times += t; places += at }
        }
        quietEnds = quietEnds(times, places)
    }

    private fun readInfo(b: ByteArray, info: El) {
        var length = 0.0
        children(b, info.at, (info.at + info.size).toInt()) { e ->
            if (e.id == 0x2AD7B1L) scale = num(b, e)
            if (e.id == 0x4489L) length = if (e.size == 4L) Float.fromBits(num(b, e).toInt()).toDouble() else Double.fromBits(num(b, e))
        }
        lengthMs = (length * scale / 1_000_000).toLong()
    }

    private fun readChapters(b: ByteArray, all: El) {
        val out = ArrayList<Chapter>()
        children(b, all.at, (all.at + all.size).toInt()) { ed ->
            if (ed.id == 0x45B9L && out.isEmpty()) children(b, ed.at, (ed.at + ed.size).toInt()) { a ->
                if (a.id == 0xB6L) {
                    var start = 0L; var name = ""
                    children(b, a.at, (a.at + a.size).toInt()) { x ->
                        if (x.id == 0x91L) start = num(b, x) / 1_000_000
                        if (x.id == 0x80L) children(b, x.at, (x.at + x.size).toInt()) { d -> if (d.id == 0x85L && name.isEmpty()) name = String(b, d.at, d.size.toInt()) }
                    }
                    out += Chapter(start, name)
                }
            }
        }
        chapters = out
    }

    companion object {
        private const val STEP = 5_000L

        /** [times] and [places]: a moment of the video and where in the file it is. */
        fun quietEnds(times: List<Long>, places: List<Long>): List<Long> {
            if (times.size < 50) return emptyList()
            var i = 0
            fun place(t: Long): Double {
                while (i < times.size - 2 && times[i + 1] <= t) i++
                val f = ((t - times[i]).toDouble() / (times[i + 1] - times[i])).coerceIn(0.0, 1.0)
                return places[i] + (places[i + 1] - places[i]) * f
            }
            val marks = (0..(times.last() / STEP).toInt()).map { place(it * STEP) }
            val rate = marks.zipWithNext { a, b -> b - a }
            if (rate.size < 40) return emptyList()
            val sorted = rate.sorted()
            val low = sorted[sorted.size / 50]
            val limit = low + (sorted[sorted.size / 2] - low) * 0.33
            val out = ArrayList<Long>()
            var from = -1; var last = -1
            for (k in 0..rate.size) {
                if (k < rate.size && rate[k] < limit) { if (from < 0) from = k; last = k }
                else if (from >= 0 && (k - last > 2 || k == rate.size)) {
                    // Credits run for a while; a dark moment in the story is shorter.
                    if ((last - from + 1) * STEP >= 40_000) out += (last + 1) * STEP
                    from = -1
                }
            }
            return out
        }
    }
}

/** How long each episode of a season is, from TMDB (asked once per season). */
object EpisodeTimes {
    private val known = java.util.concurrent.ConcurrentHashMap<String, List<Int>>()
    private fun norm(s: String) = s.lowercase().replace(Regex("[^\\p{L}\\p{N}]"), "")

    /** Minutes of episode 1, 2, 3 … that are already out; empty when TMDB doesn't surely know the show. */
    suspend fun of(show: String, season: Int, year: String): List<Int> {
        val key = "${norm(show)}|$season|$year"
        known[key]?.let { return it }
        return try {
            val hits = Tmdb.get("/search/tv?query=" + Tmdb.enc(show)).optJSONArray("results").objects()
                .filter { norm(it.text("name")) == norm(show) || norm(it.text("original_name")) == norm(show) }
            var best = emptyList<Int>()
            for (h in hits.take(3)) {
                val s = runCatching { Tmdb.get("/tv/${h.optInt("id")}/season/$season") }.getOrNull() ?: continue
                val today = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
                val eps = s.optJSONArray("episodes").objects().filter { it.text("air_date").let { d -> d.isNotBlank() && d <= today } }.sortedBy { it.optInt("episode_number") }
                if (eps.isEmpty()) continue
                val mins = eps.map { it.optInt("runtime", 0) }
                // Several shows share a name: the one whose season came out that year, else the first (seasons are dated differently on some sites).
                if (year.isBlank() || s.text("air_date").startsWith(year)) { best = mins; break }
                if (best.isEmpty()) best = mins
            }
            known[key] = best
            best
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { emptyList() }
    }
}
