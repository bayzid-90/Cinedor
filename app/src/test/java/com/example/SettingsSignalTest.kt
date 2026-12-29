package com.example

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.ui.components.CinedorMessagingService
import com.example.ui.components.CinedorPush
import com.example.ui.components.NotificationInbox
import com.google.firebase.messaging.RemoteMessage
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** "The Admin settings changed" comes silently: nothing is shown and nothing lands in the inbox. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SettingsSignalTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private fun shown() = shadowOf(app.getSystemService(android.app.NotificationManager::class.java)).allNotifications.size
    private fun get(vararg data: Pair<String, String>) {
        com.example.ui.components.RemoteConsole.onScreen = false
        val b = RemoteMessage.Builder("x")
        data.forEach { (k, v) -> b.addData(k, v) }
        Robolectric.buildService(CinedorMessagingService::class.java).create().get().onMessageReceived(b.build())
        shadowOf(android.os.Looper.getMainLooper()).idle()
    }

    @Test fun theSignalShowsNothing() {
        NotificationInbox.clear(app)
        get("type" to "config", "at" to "1")
        assertEquals(0, shown())
        assertTrue(CinedorPush.isSilent(mapOf("type" to "config")))
    }

    @Test fun anOrdinaryMessageIsStillShown() {
        assertFalse(CinedorPush.isSilent(mapOf("title" to "Kalki", "body" to "New", "link" to "Kalki")))
        get("title" to "Kalki", "body" to "New on Cinedor")
        assertEquals(1, shown())
    }
}
