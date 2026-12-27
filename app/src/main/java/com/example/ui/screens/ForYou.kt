package com.example.ui.screens

import com.example.data.local.AdultTitles
import com.example.data.model.ContentKind
import com.example.data.model.MediaCategoryType
import com.example.data.model.MediaDetail
import com.example.data.model.MediaItem
import com.example.data.model.isSeriesLike
import com.example.data.model.kind
import com.example.data.remote.AdultRules
import com.example.data.remote.CinePulseJsonParser
import com.example.data.remote.TitleVersions

/**
 * "For you" under a video holds only what the video itself is: films under a film, series under
 * a series, and 18+ titles under an 18+ title (never anywhere else).
 */
object ForYou {
    const val MOST = 18
    /** Fewer than this and more titles of the kind are fetched. */
    const val ENOUGH = 12

    fun isAdult(m: MediaItem): Boolean = AdultTitles.contains(m) || "Adult" in m.genres || CinePulseJsonParser.isAdult(m)

    /** What the open page is: a film some servers list as "season 1, episode 1" stays a film. */
    fun isSeries(d: MediaDetail): Boolean =
        d.item.isSeriesLike || (d.seasons.any { it.episodes.isNotEmpty() } && !isSingleFilm(d))

    /** Its own related titles first, then those closest to it: same kind, same country or language, shared genres. */
    fun pick(d: MediaDetail, more: List<MediaItem>): List<MediaItem> {
        val me = d.item; val adult = isAdult(me); val series = isSeries(d)
        val myKey = TitleVersions.key(me.title)
        val myGenres = genres(me); val myKind = kindOf(me, series)
        fun fits(m: MediaItem) = m.title.isNotBlank() && m.posterUrl.isNotBlank() && m.mediaType != MediaCategoryType.SHORT && m.source != "tv" &&
            isAdult(m) == adult && (if (adult) AdultRules.allowed(m) else m.isSeriesLike == series)
        val own = d.related.map { it.source + it.id }.toHashSet()
        return TitleVersions.collapse((d.related + more).filter(::fits).distinctBy { it.source + it.id })
            .filter { TitleVersions.key(it.title) != myKey && fits(it) }
            .sortedByDescending { m ->
                var s = 0
                if (m.isSeriesLike == series) s += 12
                if (kindOf(m, m.isSeriesLike) == myKind) s += 8
                if (m.source + m.id in own) s += 6
                if (me.country.isNotBlank() && m.country.equals(me.country, true)) s += 3
                if (me.languageBadge.isNotBlank() && m.languageBadge.equals(me.languageBadge, true)) s += 1
                s + 2 * genres(m).count { it in myGenres }.coerceAtMost(3)
            }
            .take(MOST)
    }

    private fun genres(m: MediaItem) = m.genres.map { it.trim().lowercase() }.filter { it.isNotBlank() && it != "adult" }.toSet()
    private fun kindOf(m: MediaItem, series: Boolean): ContentKind =
        m.kind.let { if (series && it == ContentKind.MOVIE) ContentKind.SERIES else it }

    /** The list of the servers that holds this kind of title. */
    fun category(d: MediaDetail): String = when {
        !isSeries(d) -> "movies"
        d.item.kind == ContentKind.ANIME -> "anime"
        d.item.kind == ContentKind.KDRAMA || d.item.kind == ContentKind.CDRAMA -> "drama"
        else -> "tv"
    }
}
