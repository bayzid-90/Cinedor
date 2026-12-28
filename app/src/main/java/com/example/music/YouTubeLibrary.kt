package com.example.music

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray

/** What the person keeps on the YouTube page. It stays on this phone; nothing goes to a YouTube account. */
object YouTubeLibrary {
    private const val PREFS = "cinedor_youtube"
    var saved by mutableStateOf<List<Track>>(emptyList())
        private set
    var liked by mutableStateOf<List<Track>>(emptyList())
        private set
    var recent by mutableStateOf<List<Track>>(emptyList())
        private set
    var channels by mutableStateOf<List<Track>>(emptyList())
        private set
    private var loaded = false

    fun load(c: Context) {
        if (loaded) return
        loaded = true
        val p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        fun read(k: String): List<Track> = runCatching { JSONArray(p.getString(k, "[]")).let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it)?.let(Track::fromJson) } } }.getOrDefault(emptyList())
        saved = read("saved"); liked = read("liked"); recent = read("recent"); channels = read("channels")
    }

    private fun save(c: Context, k: String, l: List<Track>) =
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(k, JSONArray().apply { l.forEach { put(it.toJson()) } }.toString()).apply()
    private fun List<Track>.turn(t: Track) = if (any { it.id == t.id }) filterNot { it.id == t.id } else (listOf(t) + this).take(300)

    fun isSaved(t: Track) = saved.any { it.id == t.id }
    fun isLiked(t: Track) = liked.any { it.id == t.id }
    fun follows(channelId: String) = channels.any { it.channelId == channelId }
    fun toggleSaved(c: Context, t: Track) { load(c); saved = saved.turn(t); save(c, "saved", saved) }
    fun toggleLiked(c: Context, t: Track) { load(c); liked = liked.turn(t); save(c, "liked", liked) }
    fun toggleFollow(c: Context, channel: Track) { load(c); channels = channels.turn(channel); save(c, "channels", channels) }
    fun watched(c: Context, t: Track) { load(c); recent = (listOf(t) + recent.filterNot { it.id == t.id }).take(60); save(c, "recent", recent) }
    fun clearRecent(c: Context) { recent = emptyList(); save(c, "recent", recent) }
}

/** The channel of a video, as it is kept when somebody follows it. */
fun Track.channel() = Track("ch_$channelId", if (isChannel) title else artist, "", face, "ch:$channelId", 0, "Channel", channelId = channelId, face = face, followers = followers)

/** 31400000 → "31M". */
fun shortNumber(n: Long): String = when {
    n >= 1_000_000_000 -> cut(n / 1e9) + "B"; n >= 1_000_000 -> cut(n / 1e6) + "M"; n >= 1_000 -> cut(n / 1e3) + "K"; else -> "$n"
}
private fun cut(v: Double) = if (v >= 10) "${v.toInt()}" else "%.1f".format(java.util.Locale.US, kotlin.math.floor(v * 10) / 10).removeSuffix(".0")

/** "2026-12-05T10:00:00Z" → "3 weeks ago". */
fun agoOf(iso: String, now: Long = System.currentTimeMillis()): String {
    val at = runCatching { java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US).apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }.parse(iso.take(19))!!.time }.getOrNull() ?: return ""
    val h = ((now - at) / 3_600_000L).coerceAtLeast(0); val d = h / 24
    fun n(v: Long, unit: String) = "$v $unit${if (v == 1L) "" else "s"} ago"
    return when { h < 1 -> "Just now"; d < 1 -> n(h, "hour"); d < 7 -> n(d, "day"); d < 30 -> n(d / 7, "week"); d < 365 -> n(d / 30, "month"); else -> n(d / 365, "year") }
}
