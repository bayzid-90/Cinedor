package com.example.ui.viewmodel

import com.example.data.model.MediaItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * While a video plays, gets the links (never the videos) of what is likely picked next: the next
 * episode, the ones around it, and the other languages of this one. One at a time, so the video
 * that is playing keeps the net. [fetch] keeps the links in the stream cache.
 */
class LinkWarmer(private val scope: CoroutineScope, private val calm: suspend () -> Unit = {}, private val fetch: suspend (MediaItem, Boolean, Int, Int) -> Unit) {
    data class Pick(val source: String, val id: String, val season: Int, val episode: Int)

    private class Run { @Volatile var stop = false; @Volatile var pick: Pick? = null; @Volatile var one: Job? = null; var all: Job? = null }

    @Volatile private var run: Run? = null

    fun start(item: MediaItem, isMovie: Boolean, season: Int, episode: Int, nearby: List<Pair<Int, Int>>, dubs: () -> List<MediaItem>) {
        run?.let { it.stop = true; it.all?.cancel() }
        val r = Run()
        run = r
        r.all = scope.launch(Dispatchers.IO) {
            suspend fun get(m: MediaItem, se: Int, ep: Int) {
                if (r.stop) return
                r.pick = Pick(m.source, m.id, se, ep)
                val one = launch { runCatching { fetch(m, isMovie, se, ep) } }
                r.one = one
                one.join()
            }
            delay(START_MS)
            calm()
            if (!isMovie) for ((i, p) in nearby.withIndex()) { get(item, p.first, p.second); if (i == 0) delay(GAP_MS) }
            // The other languages are found a few seconds after the page opens.
            var waited = 0
            while (!r.stop && waited < 20 && dubs().none { it.id != item.id || it.source != item.source }) { delay(500); waited++ }
            dubs().filter { it.id != item.id || it.source != item.source }.distinctBy { it.source to it.id }.take(MAX_DUBS).forEach { get(it, season, episode) }
        }
    }

    /** Something was picked: gives the job already getting exactly that (wait for it), and stops the rest. */
    fun take(item: MediaItem, season: Int, episode: Int): Job? {
        val r = run ?: return null
        r.stop = true
        val mine = r.one?.takeIf { it.isActive && r.pick == Pick(item.source, item.id, season, episode) }
        if (mine == null) r.all?.cancel()
        return mine
    }

    companion object {
        const val START_MS = 1_500L
        const val GAP_MS = 1_500L
        const val MAX_DUBS = 5

        /** The next episode first (episode 1 of the next season after the last one), then the ones around it. */
        fun around(seasons: List<Pair<Int, List<Int>>>, season: Int, episode: Int): List<Pair<Int, Int>> {
            val all = seasons.flatMap { (s, eps) -> eps.sorted().map { s to it } }
            val i = all.indexOf(season to episode)
            if (i < 0) return listOf(season to episode + 1)
            return listOf(1, 2, -1, 3, -2, 4).mapNotNull { all.getOrNull(i + it) }
        }
    }
}
