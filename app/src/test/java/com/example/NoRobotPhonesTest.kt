package com.example

import androidx.test.core.app.ApplicationProvider
import com.example.ui.components.CinedorCloud
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The tests run the whole app: that must never show up as a phone in the admin's numbers. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class NoRobotPhonesTest {
    @Test fun aTestIsNotAPhone() = runBlocking {
        val c = ApplicationProvider.getApplicationContext<android.content.Context>()
        CinedorCloud.reportDevice(c)
        assertNull(CinedorCloud.authToken(c)); assertEquals("", CinedorCloud.uid(c))
        assertEquals(0L, c.getSharedPreferences("cinedor_cloud", 0).getLong("reported_at", 0L))
        assertFalse(CinedorCloud.sendFeedback(c, "Test", "A test must not send this", ""))
    }
}
