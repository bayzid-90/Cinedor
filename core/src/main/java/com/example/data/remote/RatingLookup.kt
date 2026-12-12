package com.example.data.remote

import com.example.data.model.MediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/**
 * Some titles come without a rating (all Server 2 titles, a few others). Look the same title up
 * on Server 1 by name (and year when known) and borrow its rating. Answers are kept, so every
 * title is asked at most once; "none" is remembered too.
 */
object RatingLookup {
    private val known = ConcurrentHashMap<String, String>()
    private val gate = Semaphore(3)
    private val client by lazy { MovieBoxDirectClient() }

    /** "Tantara (2026) S01 [Ep 01-08 ORG Hindi]" -> "tantara" */
    fun cleanName(title: String): String =
        title
            .replace(Regex("\\[[^\\]]*]"), " ")
            .replace(Regex("\\([^)]*\\)"), " ")
            .replace(Regex("\\s[-|–:]\\s.*$"), " ")
            .replace(Regex("(?i)\\b(S\\d{1,2}(E\\d{1,3})?|Season\\s*\\d+|Complete|Completed|Hindi|Bangla|Dubbed|ORG|HDTC|HDRip|WEB-?DL)\\b.*$"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

    private fun norm(s: String) = s.lowercase().replace(Regex("[^a-z0-9]"), "")

    private fun key(item: MediaItem): String {
        val year = item.year.ifBlank { Regex("(19|20)\\d{2}").find(item.title)?.value.orEmpty() }
        return norm(cleanName(item.title)) + "|" + year
    }

    fun cached(item: MediaItem): String? = known[key(item)]?.takeIf { it.isNotBlank() }

    suspend fun ratingFor(item: MediaItem): String {
        if (item.rating.isNotBlank()) return item.rating
        val k = key(item)
        known[k]?.let { return it }
        val name = cleanName(item.title)
        if (name.length < 2) return ""
        val year = k.substringAfter('|')
        val found = gate.withPermit {
            known[k]?.let { return@withPermit it }
            withContext(Dispatchers.IO) {
                runCatching {
                    val hits = client.search(name, 1, "en", safeMode = false)
                    val want = norm(name)
                    val same = hits.filter { norm(cleanName(it.title)) == want }
                    // A season's year often differs from the show's year, so series match by name only.
                    val series = Regex("(?i)\\bS\\d{1,2}\\b|season").containsMatchIn(item.title) ||
                        item.mediaType == com.example.data.model.MediaCategoryType.SERIES
                    val rated = same.filter { it.rating.isNotBlank() }
                    val seasonHit = Regex("(?i)\\bS\\d{1,2}\\b|season")
                    val pick = (if (series) rated.firstOrNull { seasonHit.containsMatchIn(it.title) || it.mediaType == com.example.data.model.MediaCategoryType.SERIES } else null)
                        ?: rated.firstOrNull { year.isBlank() || it.year.isBlank() || it.year == year }
                        ?: rated.firstOrNull { series }
                        ?: rated.firstOrNull { y -> year.isNotBlank() && y.year.toIntOrNull()?.let { kotlin.math.abs(it - year.toInt()) <= 1 } == true }
                    pick?.rating.orEmpty()
                }.getOrNull()
            }
        }
        // Network errors are not remembered, so the next screen can try again.
        if (found != null) known[k] = found
        return found.orEmpty()
    }
}
