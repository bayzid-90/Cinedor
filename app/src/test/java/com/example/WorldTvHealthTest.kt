package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.remote.TvChannel
import com.example.data.remote.TvHealth
import com.example.data.remote.TvSource
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicInteger

/** The extra channels are tested without touching the main list, and only once. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WorldTvHealthTest {
    private val hits = AtomicInteger()
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/on") { x -> hits.incrementAndGet(); val b = "#EXTM3U\n#EXT-X-VERSION:3\n".toByteArray(); x.sendResponseHeaders(200, b.size.toLong()); x.responseBody.use { it.write(b) } }
        createContext("/off") { x -> hits.incrementAndGet(); x.sendResponseHeaders(404, -1); x.close() }
    }
    @Before fun up() { TvHealth.lastChecked = null; server.start() }
    @After fun down() = server.stop(0)

    private fun ch(n: String) = TvChannel(n, n, "Sports", "", listOf(TvSource("http://127.0.0.1:${server.address.port}/$n", "Live", "")))

    @Test fun deadOnesSinkAndAreNotAskedAgain() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val list = listOf(ch("off"), ch("on"))
        var told = 0
        TvHealth.checkMore(ctx, list) { d, t -> if (d == t) told++ }
        assertEquals(1, told)
        assertTrue(TvHealth.isDown(list[0])); assertFalse(TvHealth.isDown(list[1]))
        assertEquals(listOf("on", "off"), TvHealth.applyKnown(ctx, list).map { it.name })
        assertNull(TvHealth.lastChecked)
        val before = hits.get()
        TvHealth.checkMore(ctx, list) { _, _ -> told++ }
        assertEquals(before, hits.get()); assertEquals(1, told)
    }
}
