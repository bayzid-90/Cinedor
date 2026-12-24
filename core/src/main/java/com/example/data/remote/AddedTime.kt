package com.example.data.remote

import com.example.data.model.MediaItem
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/** "When was it added": reading the servers' times and writing them for people. */
object AddedTime {
    private const val HOUR = 3_600_000L
    private const val DAY = 24 * HOUR

    /** "2026-12-24T07:27:28" or "2026-12-20T17:07:22Z" (both UTC) to epoch ms, 0 when unreadable. */
    fun parseUtc(text: String): Long {
        val t = text.trim().take(19)
        if (t.length < 19) return 0L
        return runCatching {
            SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.parse(t)!!.time
        }.getOrDefault(0L)
    }

    /** A plain date ("2026-10-15") as the start of that day on this phone, 0 when it isn't one. */
    fun parseDay(date: String): Long {
        val d = Regex("^\\d{4}-\\d{2}-\\d{2}").find(date.trim())?.value ?: return 0L
        return runCatching { SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(d)!!.time }.getOrDefault(0L)
    }

    /** "2026-10-15" as "15 Oct 2026"; empty when it isn't a full date. */
    fun day(date: String): String =
        parseDay(date).takeIf { it > 0 }?.let { SimpleDateFormat("d MMM yyyy", Locale.US).format(it) }.orEmpty()

    fun ago(at: Long, now: Long = System.currentTimeMillis()): String {
        val d = (now - at).coerceAtLeast(0)
        fun n(v: Long, unit: String) = "$v $unit${if (v == 1L) "" else "s"} ago"
        return when {
            d < 60_000L -> "Just now"
            d < HOUR -> "${d / 60_000L}m ago"
            d < DAY -> "${d / HOUR}h ago"
            d < 30 * DAY -> n(d / DAY, "day")
            d < 365 * DAY -> n(d / (30 * DAY), "month")
            else -> n(d / (365 * DAY), "year")
        }
    }

    /** The moment a title counts from: when it was added, else the day it came out. */
    fun of(item: MediaItem): Long = item.addedAt.takeIf { it > 0 } ?: parseDay(item.releaseDate)

    /** The heading a moment belongs under. */
    fun section(at: Long, now: Long = System.currentTimeMillis()): String {
        val today = Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        return when {
            at >= today -> "Today"
            at >= today - DAY -> "Yesterday"
            at >= today - 6 * DAY -> "This week"
            at >= today - 29 * DAY -> "This month"
            else -> "Earlier"
        }
    }

    private val seasonRx = Regex("(?i)\\bS(?:eason\\s*)?0*(\\d{1,2})\\b")
    private val episodesRx = Regex("(?i)\\bEp(?:isode)?s?\\.?\\s*0*(\\d{1,4})(?:\\s*[-–]\\s*0*(\\d{1,4}))?")

    /** "S1 · Ep 1–14" from the server's note, or from a title that says it itself. */
    fun episodes(item: MediaItem): String {
        for (text in listOf(item.addedNote, item.title)) {
            val e = episodesRx.find(text) ?: continue
            val to = e.groupValues[2]
            val eps = "Ep " + e.groupValues[1] + if (to.isNotEmpty() && to != e.groupValues[1]) "–$to" else ""
            return listOfNotNull(seasonRx.find(text)?.let { "S" + it.groupValues[1] }, eps).joinToString(" · ")
        }
        return ""
    }
}
