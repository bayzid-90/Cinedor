package com.example

import android.net.Uri
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.okhttp.OkHttpDataSource
import com.example.data.remote.WholeFile
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A server that sends a film a few MB at a time: every byte comes, in order, from any place, also after a jump. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class WholeFileTest {
    @Test fun everyByteComes() {
        val data = ByteArray(1_000_003) { (it * 31 + it / 977).toByte() }
        val asks = java.util.concurrent.atomic.AtomicInteger(); var piece = 70_000; var failAt = -1
        val srv = com.sun.net.httpserver.HttpServer.create(java.net.InetSocketAddress("127.0.0.1", 0), 0)
        srv.createContext("/") { x ->
            asks.incrementAndGet()
            val r = x.requestHeaders.getFirst("Range")?.removePrefix("bytes=")?.split("-"); val from = r?.get(0)?.toInt() ?: 0
            val to = minOf(r?.getOrNull(1)?.toIntOrNull() ?: data.lastIndex, data.lastIndex, from + piece - 1)
            if (from == failAt) { x.sendResponseHeaders(503, -1); x.close() } else {
                x.responseHeaders.add("Content-Range", "bytes $from-$to/${data.size}"); x.sendResponseHeaders(206, (to - from + 1).toLong())
                x.responseBody.use { it.write(data, from, to - from + 1) }
            }
        }
        srv.start()
        try {
            val uri = Uri.parse("http://127.0.0.1:${srv.address.port}/a.mp4"); val f = WholeFile.Factory(OkHttpDataSource.Factory(okhttp3.OkHttpClient()))
            fun same(from: Int, to: Int, s: DataSpec) {
                val d = f.createDataSource(); val n = d.open(s); val o = java.io.ByteArrayOutputStream(); val b = ByteArray(8192)
                while (true) { val k = d.read(b, 0, b.size); if (k < 0) break; o.write(b, 0, k) }
                d.close(); assertEquals((to - from).toLong(), n); assertArrayEquals(data.copyOfRange(from, to), o.toByteArray())
            }
            same(0, data.size, DataSpec(uri)); assertEquals(15, asks.get())
            same(500_001, data.size, DataSpec(uri, 500_001, -1))
            asks.set(0); same(100, 5100, DataSpec(uri, 100, 5000)); assertEquals("a certain part: one question", 1, asks.get())
            piece = 5_000_000; asks.set(0); same(0, data.size, DataSpec(uri)); assertEquals("a whole file: one question", 1, asks.get())
            // A lost piece is an error (the player asks again), not the end of the film.
            piece = 70_000; failAt = 140_000; assertTrue(runCatching { same(0, data.size, DataSpec(uri)) }.exceptionOrNull() is java.io.IOException)
        } finally { srv.stop(0) }
    }
}
