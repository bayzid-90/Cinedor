package com.example.ui.screens

import android.content.Context
import androidx.compose.runtime.mutableStateMapOf
import com.example.data.model.MediaItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/**
 * How many titles each platform's own list has, for the number on its circle. A list has no total, so it is
 * read to its end now and then, one platform after another; until then the last number stays.
 */
object PlatformCounts {
    private const val STALE = 3 * 24 * 3600_000L
    private const val PAGES = 25
    /** Counted on 28 December 2026, for a phone that has not counted yet. */
    private val first = mapOf(
        "Netflix" to 917, "PrimeVideo" to 876, "JioHotstar" to 6971, "SonyLiv" to 1436, "Disney" to 335, "Zee5" to 300, "Hoichoi" to 15,
        "Chorki" to 71, "Bongo" to 32, "MXPlayer" to 672, "Crunchyroll" to 1122, "Lionsgate" to 426, "SunNXT" to 2559, "aha" to 362,
        "AppleTV" to 818, "Viu" to 224, "Hulu" to 240, "Vivamax" to 97, "Showmax" to 10
    )
    private val known = mutableStateMapOf<String, Int>()

    fun of(key: String): Int = known[key] ?: first[key] ?: 0

    /** [total]: TMDB's own total of a service it lists; [load]: a page of the movie server's list. */
    suspend fun refresh(
        context: Context, now: Long = System.currentTimeMillis(), pause: Long = 1_500,
        total: suspend (String) -> Int = { com.example.data.remote.TmdbPlatforms.total(it) }, load: suspend (String, Int) -> List<MediaItem>
    ) {
        val kept = context.getSharedPreferences("platform_counts", Context.MODE_PRIVATE)
        for (p in OTT_PLATFORMS) kept.getInt(p.key, 0).takeIf { it > 0 }?.let { known[p.key] = it }
        for (p in OTT_PLATFORMS) {
            if (now - kept.getLong(p.key + "_at", 0) in 0 until STALE) continue
            delay(pause)
            val n = try { if (p.tmdb != null) total(p.tmdb) else count(p.key, load) } catch (e: CancellationException) { throw e } catch (e: Exception) { continue }
            // A list that is suddenly half as long was cut off on the way: the old number is nearer the truth.
            if (n <= 0 || n < of(p.key) / 2) continue
            known[p.key] = n
            kept.edit().putInt(p.key, n).putLong(p.key + "_at", now).apply()
        }
    }

    private suspend fun count(key: String, load: suspend (String, Int) -> List<MediaItem>): Int {
        val seen = HashSet<String>()
        for (page in 1..PAGES) { val before = seen.size; load(key, page).forEach { seen += "${it.source}:${it.id}" }; if (seen.size == before) break }
        return seen.size
    }

    internal fun forget() = known.clear()
}
