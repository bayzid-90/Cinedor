package com.example

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.MutableState
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.example.data.local.UserPreferences
import com.example.data.remote.*
import com.example.ui.components.RemoteConsole
import com.example.ui.screens.MeHubScreen
import com.example.ui.theme.*
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w393dp-h873dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CommunityTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private fun admin(json: String?) { val f = RemoteConsole::class.java.getDeclaredField("config\$delegate"); f.isAccessible = true; @Suppress("UNCHECKED_CAST") (f.get(RemoteConsole) as MutableState<Any?>).value = json?.let(ConsoleSource::parse) }
    @After fun back() { admin(null); ThemeState.current = CinedorPalettes[DEFAULT_THEME_INDEX]; com.example.i18n.Lang.use(rule.activity, null) }
    private fun show() = rule.setContent { CinePulseTheme { Box(Modifier.fillMaxSize()) { MeHubScreen(UserPreferences(), emptyList(), emptyList(), {}, {}, {}, {}, {}, {}, onOpenTab = {}, wideArt = emptyList()) } } }
    private fun shot(n: String) { val dir = System.getenv("SCREENSHOT_DIR") ?: return; Thread.sleep(300); rule.waitForIdle(); rule.activityRule.scenario.onActivity { a -> val w = a.window.decorView; val b = android.graphics.Bitmap.createBitmap(w.width, w.height, android.graphics.Bitmap.Config.ARGB_8888); w.draw(android.graphics.Canvas(b)); java.io.File(dir, "comm_$n.png").outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 90, it) } } }
    private fun pink() { ThemeState.current = CinedorPalettes.filter { it.isDark }.maxBy { minOf(it.accent.red, it.accent.blue * 1.4f) - it.accent.green } }

    @Test fun rowPageAndLinks() {
        pink(); admin("{}"); show()
        val row = rule.onNodeWithText(Community.NAME).performScrollTo(); shot("me")
        val ai = rule.onNodeWithText("Cinedor Ai").fetchSemanticsNode().positionInRoot.y; val help = rule.onNodeWithText("Feedback & help").fetchSemanticsNode().positionInRoot.y
        assertTrue(row.fetchSemanticsNode().positionInRoot.y in ai..help)
        row.performClick(); rule.waitForIdle(); rule.onNodeWithTag("community_page").assertExists(); shot("page")
        for ((id, url) in mapOf("telegram" to "https://t.me/cinedorbd", "website" to "https://cinedor.vercel.app")) {
            rule.onNodeWithTag("community_$id").performScrollTo().performClick(); assertEquals(url, org.robolectric.Shadows.shadowOf(rule.activity.application).nextStartedActivity.dataString)
        }
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; rule.waitForIdle(); rule.onNodeWithTag("me_home").assertExists()
        rule.onNodeWithText("About").performScrollTo().performClick(); rule.waitForIdle(); rule.onNodeWithText("Check for updates").assertExists(); rule.onNodeWithText("Telegram Channel").assertDoesNotExist()
    }
    @Test fun adminsLinksAndHiding() {
        admin("""{"communityPage":{"links":[{"id":"a","logo":"whatsapp","name":"WhatsApp Group","text":"Talk","url":"chat.whatsapp.com/x","button":"Join now"},{"id":"b","logo":"youtube","name":"YouTube","url":"https://youtube.com/@x"},{"id":"c","logo":"messenger","name":"Messenger","url":"https://m.me/x"},{"id":"d","logo":"instagram","name":"Instagram","url":"https://instagram.com/x"},{"id":"e","logo":"tiktok","name":"TikTok","url":"https://tiktok.com/@x"},{"id":"f","name":"Off","url":"https://x.com","on":false}]}}""")
        show(); rule.onNodeWithText(Community.NAME).performScrollTo().performClick(); rule.waitForIdle(); shot("logos"); rule.onNodeWithText("Off").assertDoesNotExist(); rule.onNodeWithText("Join now").assertExists()
        // Switched off while the page is open.
        rule.runOnUiThread { admin("""{"communityPage":{"enabled":false}}""") }; rule.waitForIdle(); rule.onNodeWithTag("me_home").assertExists(); rule.onNodeWithText(Community.NAME).assertDoesNotExist()
    }
    @Test @Config(qualifiers = "w320dp-h640dp-xhdpi") fun smallPhone() { ThemeState.current = CinedorPalettes.first { it.name == "Snow" }; admin("{}"); show(); rule.onNodeWithText(Community.NAME).performScrollTo(); shot("small_me")
        val l = mutableListOf<androidx.compose.ui.text.TextLayoutResult>(); rule.onNodeWithText(Community.NAME, useUnmergedTree = true).fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action!!(l); assertFalse("cut", l[0].isLineEllipsized(0))
        rule.onNodeWithText(Community.NAME).performClick(); rule.waitForIdle(); shot("small") }

    @Test fun about() {
        pink(); admin("{}"); show(); rule.onNodeWithText("About").performScrollTo().performClick(); rule.waitForIdle(); rule.onNodeWithTag("about_page").assertExists(); shot("about")
        listOf("App details", "App size", "Android 7.0 and newer", "Kids Mode", "Cinedor Ai").forEach { rule.onNodeWithText(it).performScrollTo().assertExists() }; shot("about2")
        rule.onNodeWithTag("about_share").performScrollTo(); shot("about3"); rule.onNodeWithTag("about_share").performClick()
        val sent = org.robolectric.Shadows.shadowOf(rule.activity.application).nextStartedActivity.getParcelableExtra(android.content.Intent.EXTRA_INTENT, android.content.Intent::class.java)!!
        assertTrue(sent.getStringExtra(android.content.Intent.EXTRA_TEXT)!!.endsWith("https://cinedor.vercel.app"))
        // A section the admin switched off isn't promised.
        rule.runOnUiThread { admin("""{"sections":{"ai":false}}""") }; rule.waitForIdle(); rule.onNodeWithText("Cinedor Ai").assertDoesNotExist()
        rule.onNodeWithTag("about_version").performScrollTo(); repeat(7) { rule.onNodeWithTag("about_version").performClick() }; rule.waitForIdle(); rule.onNodeWithTag("about_page").assertDoesNotExist()
    }
    @Test @Config(qualifiers = "w320dp-h640dp-xhdpi") fun aboutSmallInBangla() { ThemeState.current = CinedorPalettes.first { it.name == "Snow" }; com.example.i18n.Lang.use(rule.activity, "bn"); admin("{}"); show()
        rule.onNodeWithText("অ্যাপ সম্পর্কে").performScrollTo().performClick(); rule.waitForIdle(); shot("about_small"); rule.onNodeWithTag("about_share").performScrollTo(); shot("about_small2") }

    @Test fun settings() {
        assertEquals(5, Community.shown(null).size); assertEquals(listOf("https://t.me/x", "https://a.co/b", "", "", "", ""), listOf("t.me/x", "https://a.co/b", "", "javascript:alert(1)", "intent://x", "two words.com").map(Community::web))
        assertEquals("https://t.me/new", Community.all(JSONObject("""{"social":{"telegram":"https://t.me/new"}}"""))[0].url)
        val r = JSONObject(); Community.write(r, true, Community.all(r).drop(1).map { if (it.id == "telegramGroup") it.copy(url = "t.me/other") else it })
        assertEquals("https://t.me/other", r.getJSONObject("social").getString("telegramGroup")); assertEquals(4, Community.all(r).size); assertEquals(Community.shown(r), Community.all(r).map { it.copy(url = Community.web(it.url)) })
        Community.write(r, true, emptyList()); assertTrue(Community.shown(r).isEmpty() && Community.all(r).isEmpty()); assertEquals(4, ConsoleSource.parse("{}")!!.communityLinks.count { it.id != "website" })
        assertEquals(listOf("telegram", "facebook", "messenger", "whatsapp", "youtube", "instagram", "tiktok", "web", "web"), listOf("t.me/a", "https://www.facebook.com/a", "m.me/a", "chat.whatsapp.com/a", "youtu.be/a", "instagram.com/a", "vm.tiktok.com/a", "cinedor.vercel.app", "nott.me/a").map(Community::logoOf))
    }
}
