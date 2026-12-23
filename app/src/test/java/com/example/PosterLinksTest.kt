package com.example

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.MediaItem
import com.example.data.remote.ConsoleSource
import com.example.data.remote.PosterLinkConfig
import com.example.data.remote.TitleEdits
import com.example.ui.components.PosterLinks
import com.example.ui.components.PushLink
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PosterLinksTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private fun film(t: String) = MediaItem(id = t, title = t, posterUrl = "")
    private fun next() = shadowOf(app).nextStartedActivity?.dataString

    @After fun reset() { TitleEdits.update(null); PushLink.pending = null }

    @Test fun onlyWebAndAppLinks() {
        assertEquals("https://t.me/cinedor", PosterLinks.clean(" t.me/cinedor "))
        assertEquals("cinedor://open?page=tv", PosterLinks.clean("cinedor://open?page=tv"))
        listOf("", "hello", "javascript:alert(1)", "intent://x#Intent;end", "file:///sdcard/a", "two words.com").forEach { assertEquals(it, "", PosterLinks.clean(it)) }
    }

    @Test fun aTitlesOwnLinkIsOnlyForThatTitle() {
        val c = ConsoleSource.parse("""{"titleEdits":{"kalki":{"link":"t.me/cinedor"},"salaar":{"link":"cinedor://open?page=tv"}}}""")!!.posterLink
        assertTrue(PosterLinks.open(app, film("Kalki (2024) [Hindi]"), c))
        assertEquals("https://t.me/cinedor", next())
        assertTrue(PosterLinks.open(app, film("Kalki"), c))
        assertEquals("https://t.me/cinedor", next())
        assertTrue(PosterLinks.open(app, film("Salaar"), c))
        assertEquals("cinedor://open?page=tv", PushLink.pending)
        assertFalse(PosterLinks.open(app, film("Kantara"), c))
        assertNull(next())
    }

    @Test fun theDirectLinkOpensOnceThenTheFilm() {
        val c = ConsoleSource.parse("""{"posterLink":{"enabled":true,"link":"https://example.com/ad","perDay":2,"gapMinutes":10}}""")!!.posterLink
        assertTrue(PosterLinks.open(app, film("Kantara"), c))
        assertEquals("https://example.com/ad", next())
        assertFalse(PosterLinks.open(app, film("Kantara"), c))
        assertNull(next())
    }

    @Test fun theDirectLinkKeepsToItsLimits() {
        val c = PosterLinkConfig(true, "https://example.com", perDay = 2, gapMinutes = 10)
        val t = 1_000_000_000L
        assertTrue(PosterLinks.due(c, 0, 0, t))
        assertFalse(PosterLinks.due(c, 1, t - 9 * 60_000, t))
        assertTrue(PosterLinks.due(c, 1, t - 10 * 60_000, t))
        assertFalse(PosterLinks.due(c, 2, 0, t))
        assertFalse(PosterLinks.due(c.copy(enabled = false), 0, 0, t))
        assertFalse(PosterLinks.due(c.copy(link = ""), 0, 0, t))
        assertFalse(ConsoleSource.parse("{}")!!.posterLink.enabled)
    }
}
