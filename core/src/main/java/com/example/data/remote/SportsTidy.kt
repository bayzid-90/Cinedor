package com.example.data.remote

import com.example.data.model.SportsMatch

/**
 * Keeps the sports row honest: only games that are on now or start soon.
 * Finished games, old leftovers and cards with no usable time are dropped.
 */
object SportsTidy {
    private const val HOUR = 3_600_000L
    private val ENDED = Regex("end|finish|over|\\bft\\b|full ?time|result|cancel|postpon|abandon", RegexOption.IGNORE_CASE)

    fun looksEnded(status: String): Boolean = status.isNotBlank() && ENDED.containsMatchIn(status)

    /** Epoch millis from seconds, millis or an ISO date; null when unknown. */
    fun millis(raw: String): Long? {
        val t = raw.trim()
        if (t.isEmpty()) return null
        t.toLongOrNull()?.let { n ->
            if (n <= 1_000_000_000L) return null
            return if (n < 10_000_000_000L) n * 1000L else n
        }
        return runCatching { java.time.OffsetDateTime.parse(t).toInstant().toEpochMilli() }.getOrNull()
            ?: runCatching { java.time.Instant.parse(t).toEpochMilli() }.getOrNull()
    }

    private fun hasScore(score: String): Boolean =
        Regex("\\d").containsMatchIn(score) && !Regex("^\\s*0\\s*[-:]\\s*0\\s*$").matches(score)

    fun tidy(list: List<SportsMatch>, now: Long = System.currentTimeMillis()): List<SportsMatch> =
        list.asSequence()
            .filter { it.homeTeam.isNotBlank() && it.awayTeam.isNotBlank() }
            .filterNot { looksEnded(it.statusText) }
            .filter { m ->
                val start = millis(m.startTime)
                val end = millis(m.endTime)
                when {
                    end != null && end < now -> false
                    m.isLive -> start == null || start > now - 6 * HOUR
                    start == null -> false
                    // Not live but already has a score: the game is over.
                    hasScore(m.scoreText) -> false
                    // Not live and kick-off well past: stale.
                    start < now - 3 * HOUR -> false
                    start > now + 7 * 24 * HOUR -> false
                    else -> true
                }
            }
            .map { m -> if (m.isLive) m else m.copy(scoreText = "VS") }
            .distinctBy { it.id }
            .sortedWith(compareByDescending<SportsMatch> { it.isLive }.thenBy { millis(it.startTime) ?: Long.MAX_VALUE })
            .toList()
}
