package com.example.data.remote

import com.example.data.model.MediaItem
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull

/**
 * "Recently Added": every server's newest titles as one list, newest first, loaded piece by piece.
 *
 * A server that says when it added a title is read page by page, and a title is only shown once no
 * dated server can still bring a newer one, so their titles never slip in above what is already shown.
 * A server that doesn't say (its list has no order either) is placed by the day its titles came out.
 */
class RecentFeed(private val sources: List<Source>, private val now: () -> Long = System::currentTimeMillis) {
    /** [newestFirst] = the server's own list is in the order of adding, so a title without a date sits like its neighbour. */
    class Source(val name: String, val newestFirst: Boolean, val load: suspend (Int) -> List<MediaItem>)

    private class Entry(val item: MediaItem, val at: Long)
    private class Line(val source: Source) {
        var page = 0
        var ended = false
        /** The oldest moment read so far; only for servers that give the time. */
        var oldest = Long.MAX_VALUE
        var dated = source.newestFirst
        val waiting = ArrayList<Entry>()
        val seen = HashSet<String>()
    }

    private val lines = sources.map(::Line)

    val ended: Boolean get() = lines.all { it.ended && it.waiting.isEmpty() }

    /** The next piece, newest first. Empty only when nothing is left (or nothing could be loaded). */
    suspend fun next(want: Int = 12): List<MediaItem> {
        val out = ArrayList<Entry>()
        var round = 0
        while (out.size < want && round < 6) {
            val top = lines.filter { it.dated && !it.ended }.maxOfOrNull { it.oldest }
            val due = lines.filter { l -> !l.ended && if (l.dated) l.page == 0 || l.oldest == top else round == 0 || top == null }
            if (due.isEmpty() && lines.all { it.waiting.isEmpty() }) break
            coroutineScope { due.map { l -> async { read(l) } }.forEach { it.await() } }
            // Everything newer than this has surely arrived from every server.
            val edge = lines.filter { it.dated && !it.ended }.maxOfOrNull { it.oldest } ?: Long.MIN_VALUE
            lines.forEach { l ->
                out += l.waiting.filter { it.at >= edge }
                l.waiting.removeAll { it.at >= edge }
            }
            round++
        }
        return out.sortedByDescending { it.at }.map { it.item }
    }

    private suspend fun read(l: Line) {
        l.page++
        val got = withTimeoutOrNull(9_000L) { runCatching { l.source.load(l.page) }.getOrNull() }.orEmpty()
            .filter { l.seen.add(it.id) }
        if (got.isEmpty()) { l.ended = true; return }
        val time = now()
        if (l.page == 1) l.dated = l.source.newestFirst && got.any { it.addedAt > 0 }
        val dated = coroutineScope {
            got.map { m -> async { if (m.addedAt > 0) m else m.copy(releaseDate = withTimeoutOrNull(6_000L) { ReleaseDates.of(m) }.orEmpty()) } }.map { it.await() }
        }
        // Not out yet (a trailer page): its day can't tell when it was added.
        fun moment(m: MediaItem) = AddedTime.of(m).takeIf { it in 1..time + 60_000L }
        var near = dated.firstNotNullOfOrNull { m -> if (l.dated) m.addedAt.takeIf { it > 0 } else moment(m) }
        dated.forEach { m ->
            val own = if (l.dated) m.addedAt.takeIf { it > 0 } else moment(m)
            if (own != null) near = own
            // Without any day: like the title before it in a newest-first list, else it is left out.
            (own ?: near.takeIf { l.source.newestFirst })?.let { l.waiting += Entry(m, it) }
        }
        // The page's last title, not its oldest: old titles are pinned to the top of a list at times.
        if (l.dated) l.oldest = minOf(l.oldest, dated.lastOrNull { it.addedAt > 0 }?.addedAt ?: l.oldest)
    }
}
