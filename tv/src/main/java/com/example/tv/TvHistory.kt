package com.example.tv

import android.content.Context
import com.example.data.remote.TvChannel
import com.example.data.remote.TvHealth
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/** How a channel stands right now; the list is shown in this order. */
enum class OnAir { ALWAYS, NOW, UNKNOWN, OFFLINE }

/** What a channel's card shows: its standing and one short line about when it is on air. */
data class AirInfo(val state: OnAir, val note: String)

/**
 * Remembers, on this TV only, when each channel answered its test and when it didn't. From that the
 * list knows which channels are always on air, and a card can say when a channel was last seen or
 * usually is on air. It is what this TV has seen, not the station's own timetable.
 */
object TvHistory {
    /** [up] and [seen]: for every hour of the day, how often the channel was on air and how often it was tested. */
    class Row(var lastUp: Long = 0, var lastCheck: Long = 0, var firstCheck: Long = 0, val up: IntArray = IntArray(24), val seen: IntArray = IntArray(24))

    private val rows = ConcurrentHashMap<String, Row>()
    @Volatile private var loaded = false
    @Volatile private var changed = false
    private var savedAt = 0L

    private const val DAY = 24L * 3_600_000L
    private fun file(context: Context) = File(context.filesDir, "tv_history.txt")

    @Synchronized fun load(context: Context) {
        if (loaded) return
        loaded = true
        runCatching {
            file(context).takeIf { it.exists() }?.forEachLine { line ->
                val p = line.split('\t')
                if (p.size != 5) return@forEachLine
                runCatching {
                    val row = Row(p[1].toLong(), p[2].toLong(), p[3].toLong())
                    // Only the hours that were tested: "20:5/6" = at 8 PM on air 5 times of 6.
                    p[4].split(',').filter { it.isNotEmpty() }.forEach { h ->
                        val (hour, up, seen) = h.split(':', '/').map { it.toInt() }
                        row.up[hour] = up; row.seen[hour] = seen
                    }
                    rows[p[0]] = row
                }
            }
        }
    }

    @Synchronized fun save(context: Context, now: Boolean = true) {
        val t = System.currentTimeMillis()
        if (!changed || (!now && t - savedAt < 30_000L)) return
        savedAt = t; changed = false
        runCatching {
            val tmp = File(context.filesDir, "tv_history.txt.tmp")
            tmp.bufferedWriter().use { w ->
                rows.forEach { (id, r) ->
                    // A channel not met for two months is gone from the lists.
                    if (t - r.lastCheck < 60 * DAY) w.append("$id\t${r.lastUp}\t${r.lastCheck}\t${r.firstCheck}\t")
                        .append((0..23).filter { r.seen[it] > 0 }.joinToString(",") { "$it:${r.up[it]}/${r.seen[it]}" }).append('\n')
                }
            }
            tmp.renameTo(file(context))
        }
    }

    /** Writes down every test done since the last time. */
    @Synchronized fun note(channels: List<TvChannel>) {
        val tests = channels.mapNotNull { ch ->
            val up = TvHealth.isUp(ch)
            if (!up && !TvHealth.isDown(ch)) null else Triple(ch.id, up, TvHealth.checkedAt(ch))
        }
        // When nothing at all answers, it is this TV's internet that is off, not the channels.
        val online = tests.maxOfOrNull { if (it.second) it.third else 0L } ?: 0L
        tests.forEach { (id, up, at) -> if (up || kotlin.math.abs(online - at) < 10 * 60_000L) add(id, up, at) }
    }

    fun add(id: String, up: Boolean, at: Long) {
        val r = rows.getOrPut(id) { Row(firstCheck = at) }
        if (at <= r.lastCheck) return
        changed = true
        val hour = at / 3_600_000L
        val again = hour == r.lastCheck / 3_600_000L
        r.lastCheck = at
        if (up) r.lastUp = at
        // Once an hour counts; testing ten times in one evening is still one evening.
        if (again) return
        val h = Calendar.getInstance().apply { timeInMillis = at }.get(Calendar.HOUR_OF_DAY)
        r.seen[h]++
        if (up) r.up[h]++
        // Older days slowly count less, so a channel that changed its hours is understood again.
        if (r.seen[h] >= 20) { r.seen[h] /= 2; r.up[h] /= 2 }
    }

    /** On air at (nearly) every test, over at least two days. */
    fun always(id: String): Boolean {
        val r = rows[id] ?: return false
        val seen = r.seen.sum()
        return seen >= 3 && r.lastCheck - r.firstCheck >= 20 * 3_600_000L && r.up.sum() >= seen * 0.9
    }

    /** The hours (from, to) it usually is on air, or null while that isn't known or it has no such hours. */
    fun usual(id: String): Pair<Int, Int>? {
        val r = rows[id] ?: return null
        if (r.lastCheck - r.firstCheck < 2 * DAY || always(id)) return null
        fun on(h: Int) = r.seen[h] >= 2 && r.up[h] >= r.seen[h] * 0.7
        // It must also have been off air at other hours, otherwise the hours say only when this TV was on.
        if ((0..23).none { r.seen[it] >= 2 && r.up[it] <= r.seen[it] * 0.4 }) return null
        var best: Pair<Int, Int>? = null; var length = 0
        for (start in 0..23) {
            if (!on(start) || on((start + 23) % 24)) continue
            var n = 0
            while (n < 24 && on((start + n) % 24)) n++
            if (n > length) { length = n; best = start to (start + n) % 24 }
        }
        return best
    }

    private fun clock(h: Int) = "${if (h % 12 == 0) 12 else h % 12} ${if (h < 12) "AM" else "PM"}"

    fun lastSeen(at: Long, now: Long = System.currentTimeMillis()): String {
        fun day(t: Long) = Calendar.getInstance().run { timeInMillis = t; set(Calendar.HOUR_OF_DAY, 12); set(Calendar.MINUTE, 0); timeInMillis / 60_000L }
        val time = SimpleDateFormat("h:mm a", Locale.US).format(at)
        // (Rounded: a day is an hour shorter or longer when the clocks change.)
        return when (Math.round((day(now) - day(at)) / 1440.0)) {
            0L -> "today $time"
            1L -> "yesterday $time"
            else -> SimpleDateFormat("d MMM", Locale.US).format(at) + ", $time"
        }
    }

    fun info(ch: TvChannel): AirInfo {
        val state = when {
            TvHealth.isUp(ch) -> if (always(ch.id)) OnAir.ALWAYS else OnAir.NOW
            TvHealth.isDown(ch) -> OnAir.OFFLINE
            else -> OnAir.UNKNOWN
        }
        val hours = usual(ch.id)?.let { (a, b) -> "Usually live ${clock(a)} – ${clock(b)}" }
        val last = rows[ch.id]?.lastUp ?: 0L
        return AirInfo(state, when (state) {
            OnAir.ALWAYS -> "Always live"
            OnAir.NOW -> hours ?: "Live now"
            else -> hours ?: if (last > 0) "Last live ${lastSeen(last)}" else if (state == OnAir.UNKNOWN) "Not checked yet" else "Offline now"
        })
    }

    /** Of the channels that are off air, the one seen last comes first. */
    fun lastUp(id: String): Long = rows[id]?.lastUp ?: 0L

    /** For tests. */
    @Synchronized fun clear() { rows.clear(); loaded = false; changed = false; savedAt = 0 }
}
