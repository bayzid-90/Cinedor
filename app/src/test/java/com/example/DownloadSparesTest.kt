package com.example

import com.example.ui.components.*
import org.junit.Assert.*
import org.junit.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CopyOnWriteArrayList

/** A dead link is changed for the same quality on another server, by itself. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DownloadSparesTest {
    private val asked = CopyOnWriteArrayList<String>()
    private val server = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
    private val video = ByteArray(300_000).also { it[3] = 32; "ftypisom".toByteArray().copyInto(it, 4) }
    private val app get() = RuntimeEnvironment.getApplication()

    @Before fun serve() {
        Thread { while (!server.isClosed) runCatching {
            val s = server.accept()
            Thread { runCatching { s.use {
                val r = it.getInputStream().bufferedReader(); val path = r.readLine().split(" ")[1]; var key = ""
                while (true) { val l = r.readLine(); if (l.isNullOrEmpty()) break; if (l.startsWith("X-Key", true)) key = l.substringAfter(":").trim() }
                asked += "$path $key"; val o = it.getOutputStream()
                when (path) {
                    "/good" -> { o.write("HTTP/1.1 200 OK\r\nContent-Type: video/mp4\r\nContent-Length: ${video.size}\r\nConnection: close\r\n\r\n".toByteArray()); o.write(video) }
                    "/page" -> o.write("HTTP/1.1 200 OK\r\nContent-Type: text/html\r\nContent-Length: 2\r\nConnection: close\r\n\r\nhi".toByteArray())
                    else -> o.write("HTTP/1.1 410 Gone\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                }
                o.flush()
            } } }.start()
        } }.apply { isDaemon = true }.start()
    }
    @After fun close() = server.close()

    private fun run(first: String, vararg more: String): Triple<DownloadState, Long, Long> {
        val base = "http://127.0.0.1:${server.localPort}"; val file = File(app.filesDir, "v${System.nanoTime()}.mp4")
        val id = CinedorDownloader.create(app, base + first, mapOf("X-Key" to "a"), file.path, more.map { base + it to mapOf("X-Key" to "b") })
        val end = System.currentTimeMillis() + 15_000
        while (System.currentTimeMillis() < end && CinedorDownloader.status(app, id).first.let { it != DownloadState.DONE && it != DownloadState.FAILED }) Thread.sleep(50)
        return CinedorDownloader.status(app, id).also { if (it.first == DownloadState.DONE) assertArrayEquals(video, file.readBytes()) }
    }

    @Test fun deadLinkGoesOnWithTheNext() {
        assertEquals(DownloadState.DONE, run("/dead", "/page", "/good").first)
        assertEquals("With the headers of its own link", "/good b", asked.last()); assertEquals("/dead a", asked.first())
    }
    @Test fun nothingWorksIsFailed() { assertEquals(DownloadState.FAILED, run("/dead", "/page", "/dead2").first); assertTrue(asked.size in 3..8) }
    @Test fun aGoodLinkIsKept() { assertEquals(DownloadState.DONE, run("/good", "/dead").first); assertTrue(asked.all { it == "/good a" }) }
}
