package com.example
import com.example.data.model.*
import com.example.ui.viewmodel.LinkWarmer
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.util.Collections

class LinkWarmerTest {
    private fun m(id: String) = MediaItem(id = id, title = id, source = "x", mediaType = MediaCategoryType.SERIES)

    @Test fun theNextEpisodeComesFirstThenTheOnesAround() {
        val s = listOf(1 to listOf(1, 2, 3, 4), 2 to listOf(1, 2))
        assertEquals(listOf(1 to 2, 1 to 3, 1 to 4, 2 to 1), LinkWarmer.around(s, 1, 1))
        assertEquals(listOf(2 to 1, 2 to 2, 1 to 3, 1 to 2), LinkWarmer.around(s, 1, 4))
        assertEquals(listOf(1 to 8), LinkWarmer.around(emptyList(), 1, 7))
    }

    @Test fun episodesThenLanguagesOneAtATime() = runBlocking {
        val got = Collections.synchronizedList(mutableListOf<String>()); var now = 0; var most = 0
        val w = LinkWarmer(this) { x, _, s, e -> now++; most = maxOf(most, now); delay(20); now--; got += "${x.id}:$s:$e" }
        w.start(m("a"), false, 1, 1, listOf(1 to 2, 1 to 3)) { listOf(m("a"), m("hindi"), m("tamil")) }
        withTimeout(15_000) { while (got.size < 4) delay(50) }
        assertEquals(listOf("a:1:2", "a:1:3", "hindi:1:1", "tamil:1:1"), got.toList()); assertEquals(1, most)
    }

    @Test fun aPickWaitsForItsOwnLinksOnlyAndStopsTheRest() = runBlocking {
        val got = Collections.synchronizedList(mutableListOf<String>())
        val w = LinkWarmer(this) { x, _, _, e -> delay(400); got += "${x.id}:$e" }
        w.start(m("a"), false, 1, 1, listOf(1 to 2, 1 to 3)) { emptyList() }
        delay(LinkWarmer.START_MS + 200)
        val j = w.take(m("a"), 1, 2); assertNotNull(j); j!!.join(); delay(2_500)
        assertEquals(listOf("a:2"), got.toList())
        w.start(m("a"), false, 1, 1, listOf(1 to 2)) { emptyList() }; delay(LinkWarmer.START_MS + 200)
        assertNull(w.take(m("a"), 1, 5)); delay(600); assertEquals(1, got.size)
    }
}
