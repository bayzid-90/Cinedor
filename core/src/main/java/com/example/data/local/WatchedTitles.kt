package com.example.data.local

import com.example.data.remote.TitleVersions

/**
 * The servers give every dub of a film its own id, and the history keeps one row per id. Here the rows of
 * one title are put together, by the same rule that shows it as one poster. Only what is shown changes:
 * the rows on the phone stay as they are.
 */
object WatchedTitles {
    private val yearInName = Regex("\\(\\s*((?:19|20)\\d\\d)\\s*\\)")
    /** Channels are not films: "BTV" and "BTV HD" stay two. */
    private val notFilms = setOf("tv", "sports")

    /** Every title with all its rows, the newest row first; the title watched last comes first. */
    fun groups(rows: List<WatchHistoryItem>): List<List<WatchHistoryItem>> {
        val (films, channels) = rows.partition { it.source !in notFilms }
        val byId = films.associateBy { it.id }
        val together = TitleVersions.groups(films.map { r ->
            // The row's own id is the mark to find it again; a year in the name keeps remakes apart.
            r.toMediaItem().copy(id = r.id, year = yearInName.find(r.title)?.groupValues?.get(1).orEmpty())
        }).map { g -> g.mapNotNull { byId[it.id] }.distinctBy { it.id }.sortedByDescending { it.updatedAtMillis } }
        return (together + channels.map { listOf(it) }).filter { it.isNotEmpty() }.sortedByDescending { it.first().updatedAtMillis }
    }

    /** One row per title: the copy that was watched last, with its place. */
    fun latest(rows: List<WatchHistoryItem>): List<WatchHistoryItem> = groups(rows).map { it.first() }

    /** Where to go on in the copy [id] / [title]: the title's last place, whichever dub that was. */
    fun resume(rows: List<WatchHistoryItem>, id: String, contentId: String, title: String, mediaType: String, source: String): WatchHistoryItem? {
        val own = rows.firstOrNull { it.id == id || it.contentId == contentId }
        val asRow = own ?: WatchHistoryItem(id = id, contentId = contentId, title = title, mediaType = mediaType, source = source, updatedAtMillis = 0L)
        val season = TitleVersions.parse(asRow.title).season
        val copies = groups(if (own == null) rows + asRow else rows).firstOrNull { g -> g.any { it.id == asRow.id } }.orEmpty()
        // "Show S01" and "Show S02" are one title, but the episode of one says nothing about the other.
        return copies.firstOrNull { it.updatedAtMillis > 0L && (it.id == asRow.id || TitleVersions.parse(it.title).season == season) }
    }
}
