package com.example

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import com.example.ui.components.*
import com.example.ui.theme.CinePulseTheme
import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*

/** The 🔔 page: tabs, one notification at a time, and nothing is gone with a single tap. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "w393dp-h852dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class InboxPageTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val ctx get() = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val now = System.currentTimeMillis(); private val day = 86_400_000L
    private fun film(t: String, days: Int, body: String = "New on Cinedor — tap to watch now!") = InboxItem(t, body, "https://x.test/$days.jpg", "cinedor://item?id=$days&t=$t", now - days * day)
    private val list = listOf(
        film("Extended Cut - Spider-Man: Brand New Day (2026) Extended Cut Version", 1), film("Spider-Man: Brand New Day (2026)", 2),
        InboxItem("Cinedor আপডেট এসেছে 🚀", "নতুন ফিচার সহ নতুন ভার্সন এসেছে। আপডেট করতে অ্যাপ খুলুন।", "", "", now - 2 * day - 1), film("Venom: The Last Dance (2024)", 3, "Now streaming in Hindi & English"),
        film("The Batman (2022)", 4), film("Deadpool & Wolverine (2024)", 5)
    )
    /** The admin's list as the app keeps it: fresh, so nothing is fetched. */
    private fun cloud(l: List<InboxItem>) = ctx.getSharedPreferences("cinedor_cloud", 0).edit().putLong("inbox_cache_at", System.currentTimeMillis())
        .putString("inbox_cache", JSONArray().apply { l.forEach { put(JSONObject().put("t", it.title).put("b", it.body).put("i", it.image).put("l", it.link).put("a", it.at)) } }.toString()).commit()

    @Before @After fun clean() { for (p in listOf("cinedor_inbox", "cinedor_cloud")) ctx.getSharedPreferences(p, 0).edit().clear().commit(); PushLink.pending = null }

    private fun settle() = repeat(8) { Thread.sleep(40); org.robolectric.shadows.ShadowLooper.idleMainLooper(); rule.waitForIdle() }
    private fun shot(name: String) {
        val out = System.getenv("SCREENSHOT_DIR") ?: return
        rule.activityRule.scenario.onActivity { a ->
            val g = Class.forName("android.view.WindowManagerGlobal"); val o = g.getMethod("getInstance").invoke(null)
            @Suppress("UNCHECKED_CAST") val roots = g.getDeclaredField("mViews").apply { isAccessible = true }.get(o) as List<android.view.View>
            val v0 = a.window.decorView; val b = Bitmap.createBitmap(v0.width, v0.height, Bitmap.Config.ARGB_8888); val c = android.graphics.Canvas(b)
            roots.filter { it.width > 0 }.forEach { v -> val p = v.layoutParams as? android.view.WindowManager.LayoutParams; c.save(); if (p != null && v.height < v0.height) c.translate(p.x.toFloat(), p.y.toFloat()); v.draw(c); c.restore() }
            File(out, name).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }
    private fun open(l: List<InboxItem> = list, theme: Int = 7) {
        System.getenv("POSTER_DIR")?.let { d -> coil.Coil.setImageLoader(coil.ImageLoader.Builder(ctx).components { add(object : coil.intercept.Interceptor {
            override suspend fun intercept(chain: coil.intercept.Interceptor.Chain): coil.request.ImageResult {
                val n = chain.request.data.toString().filter(Char::isDigit).toIntOrNull() ?: 0
                return chain.proceed(chain.request.newBuilder().data(File("$d/p${n % 5}.png")).build()) } }) }.build()) }
        cloud(l); AppSettings.setTheme(ctx, theme); rule.setContent { CinePulseTheme { NotificationInboxDialog {} } }; settle()
    }
    private fun titles() = rule.onAllNodesWithTag("notice").fetchSemanticsNodes().size
    private fun dots() = rule.onAllNodesWithTag("notice_new", useUnmergedTree = true).fetchSemanticsNodes().size

    @Test fun tabsShowTheirOwn() {
        open(); assertEquals(6, titles()); rule.onNodeWithText("6 updates from Cinedor").assertExists(); shot("inbox_all.png")
        rule.onNodeWithTag("inbox_tab_App Updates").performClick(); settle(); assertEquals(1, titles()); rule.onNodeWithText("Update").assertExists(); shot("inbox_updates.png")
        rule.onNodeWithTag("inbox_tab_Movies").performClick(); settle(); assertEquals(5, titles())
    }
    @Test fun nothingGoesWithOneTap() {
        open(); rule.onNodeWithTag("inbox_trash").performClick(); settle(); assertEquals(6, titles()); shot("inbox_clear.png")
        rule.onNodeWithText("Clear all").performClick(); settle(); assertEquals(0, titles()); rule.onNodeWithText("No notifications yet").assertExists()
    }
    @Test fun oneIsDeletedOrRead() {
        open(); assertEquals(6, dots())
        rule.onAllNodesWithTag("notice_more")[1].performClick(); settle(); shot("inbox_more.png"); rule.onNodeWithText("Mark as read").performClick(); settle(); assertEquals(5, dots()); assertEquals(6, titles())
        rule.onAllNodesWithTag("notice_more")[1].performClick(); settle(); rule.onNodeWithText("Mark as read").assertDoesNotExist(); rule.onNodeWithText("Delete").performClick(); settle()
        assertEquals(5, titles()); rule.onNodeWithText("Spider-Man: Brand New Day (2026)").assertDoesNotExist()
        // Still gone when the list comes again; there when the admin sends it anew.
        assertEquals(5, NotificationInbox.shown(ctx, list).size); assertEquals(6, NotificationInbox.shown(ctx, list + list[1].copy(at = now)).size)
        rule.onNodeWithTag("inbox_read_all").performClick(); settle(); assertEquals(0, dots()); assertEquals(5, titles())
    }
    @Test fun aTapOpensTheTitle() { open(); rule.onAllNodesWithTag("notice_go", useUnmergedTree = true)[1].performClick(); settle(); assertEquals(list[1].link, PushLink.pending) }
    /** What was seen before this version has no dot. */
    @Test fun oldOnesHaveNoDot() { ctx.getSharedPreferences("cinedor_cloud", 0).edit().putLong("inbox_seen_at", now - 36 * 3600_000L).commit(); open(); assertEquals(1, dots()) }
}
