package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.remote.ConsoleSource
import com.example.ui.components.CinedorCloud
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Admin settings and notifications through our worker. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class SettingsWorkerTest {
    private val c = ApplicationProvider.getApplicationContext<Context>()
    private val real = ConsoleSource.askWorker
    private val asked = mutableListOf<String>()
    private fun worker(code: Int, text: String) { ConsoleSource.askWorker = { asked += it; code to text } }
    @Before fun start() { ConsoleSource.cacheDir = c.cacheDir; File(c.cacheDir, "console_config.json").delete() }
    @After fun back() { ConsoleSource.askWorker = real; ConsoleSource.cacheDir = null }

    @Test fun settingsComeFromTheWorkerAndAreKept() = runBlocking {
        worker(200, """{"login":{"enabled":true},"sections":{"snow":false}}""")
        val f = ConsoleSource.fetch()!!
        assertEquals(listOf("/config"), asked); assertTrue(ConsoleSource.parse(f.json)!!.login.enabled); assertNull(f.ref)
        worker(503, "")
        assertTrue("Firebase over its limit: the last settings stay", ConsoleSource.parse(ConsoleSource.fetch()!!.json)!!.login.enabled)
    }
    @Test fun notificationsComeFromTheWorker() = runBlocking {
        worker(200, """[{"title":"New film","body":"Tap","image":"","link":"cinedor://x","at":"2026-12-22T18:16:54.367Z"}]""")
        val l = CinedorCloud.announcements(c, 0L)
        assertEquals("New film", l.single().title); assertEquals(1_798_000_000_000.0, l.single().at.toDouble(), 2.0e9); assertEquals(listOf("/notices"), asked)
        worker(503, ""); assertEquals("kept", 1, CinedorCloud.announcements(c, 0L).size)
    }
    @Test fun knowsWhenTheWorkerIsMissing() {
        worker(404, ""); assertFalse(ConsoleSource.worker("/config").exists)
        worker(0, ""); assertFalse(ConsoleSource.worker("/config").exists)
        worker(503, ""); ConsoleSource.worker("/config").let { assertTrue(it.exists); assertNull(it.body) }
    }
}
