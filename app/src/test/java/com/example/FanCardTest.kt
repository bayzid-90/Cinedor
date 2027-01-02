package com.example

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.MutableState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.UserPreferences
import com.example.data.local.WatchHistoryItem
import com.example.data.remote.ConsoleSource
import com.example.ui.account.*
import com.example.ui.card.*
import com.example.ui.components.*
import com.example.ui.screens.MeHubScreen
import com.example.ui.theme.*
import com.google.zxing.*
import com.google.zxing.common.HybridBinarizer
import java.io.File
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w393dp-h852dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FanCardTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val ctx get() = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val out = System.getenv("SCREENSHOT_DIR"); private val art = System.getenv("POSTER_DIR")
    private val me = AccountUser("u1", "me@example.com", "Baizid", "email", number = "635253")
    private fun set(owner: Any, name: String, value: Any?) {
        val f = owner::class.java.getDeclaredField(name + "\$delegate"); f.isAccessible = true
        @Suppress("UNCHECKED_CAST") (f.get(owner) as MutableState<Any?>).value = value
    }
    private fun config(json: String) = set(RemoteConsole, "config", ConsoleSource.parse(json))
    private val on = """{"login":{"enabled":true,"email":true},"plans":{"enabled":true}}"""
    private fun seen(id: String, at: Long, pic: Int = 0, title: String = "Film $id") = WatchHistoryItem(id, id, title, art?.let { "file://$it/p$pic.png" } ?: "", positionMs = 5, durationMs = 1000, updatedAtMillis = at)
    private fun plan(p: Plan) { PremiumState.bought = p; PremiumState.until = if (p == Plan.FREE) 0 else java.time.Instant.parse("2027-01-25T10:00:00Z").toEpochMilli()
        ctx.getSharedPreferences("cinedor_cloud", 0).edit().putLong("premium_until", PremiumState.until).putString("premium_plan", p.wire).commit() }

    @Before @After fun clean() { ctx.getSharedPreferences(Account.PREFS, 0).edit().clear().commit(); AppSettings.load(ctx); AppSettings.reset(ctx); set(RemoteConsole, "config", null); set(Account, "user", null); plan(Plan.FREE) }

    private fun qr(b: Bitmap): String {
        val px = IntArray(b.width * b.height); b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
        return MultiFormatReader().decode(BinaryBitmap(HybridBinarizer(RGBLuminanceSource(b.width, b.height, px))), mapOf(DecodeHintType.TRY_HARDER to true)).text
    }

    @Test fun everyCardCanBeScanned() {
        val poster = art?.let { BitmapFactory.decodeFile("$it/p1.png") }
        for (p in Plan.entries) for (wide in listOf(false, true)) {
            val b = FanCardArt(ctx, 0xFF6366F1.toInt()).draw(FanCard("Baizid", "CD 635 253", p, 128, if (p == Plan.FREE) "Always free" else if (p == Plan.LIFETIME) "Never ends" else "25 Jan 2027", null, poster), wide, if (wide) 1440 else 954)
            assertEquals("$p $wide", "https://cinedor.vercel.app/?card=635253", qr(b)); assertEquals(0, b.getPixel(0, 0))
            out?.let { d -> File(d, "card_${p.wire}_${if (wide) "wide" else "tall"}.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        }
    }

    @Test fun longNameFits() { FanCardArt(ctx, -0x10000).draw(FanCard("Mohammad Abdur Rahman Ch", "CD 000 001", Plan.PRO_MAX, 4999, "25 Sep 2027"), true, 1080) }

    @Test fun adultIsNeverCountedOrShown() {
        val x = seen("x", 99, title = "Hot xxx porn video").copy(posterUrl = "https://x/adult.jpg"); val a = seen("a", 5).copy(posterUrl = "https://x/a.jpg")
        assertEquals("a", cardFilm(listOf(a, x))!!.id); assertEquals(1, Plans.watched(ctx, listOf(a, x).map { it.copy(positionMs = 950) }))
    }

    /** Only what was watched to its end is counted: once per title, for good. */
    @Test fun onlyFinishedTitlesAreCounted() {
        fun film(id: String, title: String, source: String = "moviebox") = com.example.data.model.MediaItem(id = id, title = title, source = source)
        val h = 3_600_000L; fun n() = Plans.watched(ctx, emptyList())
        assertEquals(0, Plans.watched(ctx, listOf(seen("a", 1), seen("b", 2).copy(positionMs = 890))))
        Plans.played(ctx, film("1", "Hope [Hindi]"), 3_000, 2 * h); Plans.played(ctx, film("1", "Hope [Hindi]"), h, 2 * h); Plans.played(ctx, film("1", "Hope [Hindi]"), 5_000, 0); assertEquals(0, n())
        Plans.played(ctx, film("1", "Hope [Hindi]"), 2 * h - 60_000, 2 * h); assertEquals(1, n())
        // Another dub, again from the start, and the row of the history: still the one film.
        Plans.played(ctx, film("2", "Hope [Tamil]"), 2 * h, 2 * h); Plans.played(ctx, film("1", "Hope [Hindi]"), 9_000, 2 * h); assertEquals(1, Plans.watched(ctx, listOf(seen("3", 3, title = "Hope").copy(positionMs = 1000))))
        // Two seasons of a show are one; channels and 18+ are none.
        Plans.played(ctx, film("4", "Dark S01"), h, h); Plans.played(ctx, film("5", "Dark S02 [Hindi]"), h, h); assertEquals(2, n())
        Plans.played(ctx, film("6", "BTV", "tv"), h, h); Plans.played(ctx, film("7", "Hot xxx porn video"), h, h); assertEquals(2, n())
        // It goes with the account; the old list of opened titles is not read.
        val back = AccountData.unpack(AccountData(done = Plans.done(ctx)).pack())!!; assertEquals(Plans.done(ctx), back.done)
        ctx.getSharedPreferences(Account.PREFS, 0).edit().putStringSet("seen", (1..75).map { "$it" }.toSet()).commit(); assertEquals(2, n())
    }

    @Test fun savedAndShared() {
        val card = FanCard("Baizid", "CD 635 253", Plan.PRO, 128, "25 Jan 2027")
        val i = kotlinx.coroutines.runBlocking { FanCardFiles.share(ctx, card, false, -0x10000) }
        assertEquals(android.content.Intent.ACTION_CHOOSER, i.action)
        @Suppress("DEPRECATION") val send = i.getParcelableExtra<android.content.Intent>(android.content.Intent.EXTRA_INTENT)!!
        assertEquals("image/png", send.type); @Suppress("DEPRECATION") assertEquals("content", send.getParcelableExtra<android.net.Uri>(android.content.Intent.EXTRA_STREAM)!!.scheme)
        assertTrue(qr(BitmapFactory.decodeFile(File(ctx.cacheDir, "cards/Cinedor Fan Card.png").path)).endsWith("635253"))
    }

    private fun settle() = repeat(20) { Thread.sleep(50); org.robolectric.shadows.ShadowLooper.idleMainLooper(); rule.waitForIdle() }
    private fun shot(name: String) { if (out == null) return
        rule.activityRule.scenario.onActivity { a ->
            val roots = Class.forName("android.view.WindowManagerGlobal").let { g -> val o = g.getMethod("getInstance").invoke(null); val f = g.getDeclaredField("mViews"); f.isAccessible = true; @Suppress("UNCHECKED_CAST") (f.get(o) as List<android.view.View>) }
            val v0 = a.window.decorView; val b = Bitmap.createBitmap(v0.width, v0.height, Bitmap.Config.ARGB_8888); val c = android.graphics.Canvas(b)
            roots.filter { it.width > 0 }.forEach { v -> val p = v.layoutParams as? android.view.WindowManager.LayoutParams; c.save(); if (v !== v0 && p != null && v.height < v0.height && p.gravity and android.view.Gravity.BOTTOM != 0) c.translate(0f, (v0.height - v.height).toFloat()); v.draw(c); c.restore() }
            File(out, name).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 90, it) }
        } }
    private fun me(theme: Int) { AppSettings.setTheme(ctx, theme)
        rule.setContent { CinePulseTheme { Box(Modifier.fillMaxSize()) {
            MeHubScreen(UserPreferences(), emptyList(), (0..127).map { seen("f$it", it.toLong(), if (it == 127) 1 else 0) }, {}, {}, {}, {}, {}, {}, onOpenTab = {}, wideArt = (0..5).mapNotNull { n -> art?.let { "file://$it/p$n.png" } })
            CinedorPremium3DNavBar(CinedorNavDestination.ME, null, {}, Modifier.align(Alignment.BottomCenter))
        } } }; settle() }

    @Test fun memberSeesTheCardAndOpensIt() {
        config(on); set(Account, "user", me); plan(Plan.PRO); me(11)
        rule.onNodeWithTag("me_fan_card").assertExists(); rule.onNodeWithTag("me_premium_banner").assertDoesNotExist(); shot("fc_me_pro.png")
        rule.onNodeWithTag("me_fan_card").performScrollTo().performClick(); settle(); rule.onNodeWithTag("fan_card_viewer").assertExists(); shot("fc_open_tall.png")
        rule.onNodeWithText("Wide").performClick(); settle(); shot("fc_open_wide.png")
        rule.onNodeWithTag("card_save").performScrollTo().performClick(); settle()
        rule.onNodeWithTag("card_plans").performScrollTo().performClick(); settle(); rule.onNodeWithTag("premium_page").assertExists(); rule.onNodeWithText("Yours until 25 Jan 2027").assertExists()
    }
    /** Card, buttons and plan pill are one group, on a long and on a short phone, both ways round. */
    private fun together(name: String, theme: Int) {
        config(on); set(Account, "user", me.copy(name = "AYNUL HAQUE")); plan(Plan.LIFETIME); me(theme)
        rule.onNodeWithTag("me_fan_card").performScrollTo().performClick(); settle()
        for (way in listOf("Tall", "Wide")) {
            rule.onNodeWithText(way).performClick(); settle(); shot("fc_group_${name}_$way.png")
            fun at(tag: String) = rule.onNodeWithTag(tag).getUnclippedBoundsInRoot()
            val card = at("card_picture"); val save = at("card_save"); val share = at("card_share"); val plan = at("card_plans"); val page = at("fan_card_viewer")
            assertTrue("$way gap ${save.top - card.bottom}", (save.top - card.bottom).value in 12f..36f)
            assertTrue(share.left - save.right >= 10.dp); assertTrue(plan.top - save.bottom >= 10.dp); assertTrue("$way below the edge", plan.bottom <= page.bottom)
            rule.onNodeWithTag("card_plans").assertHasClickAction()
        }
    }
    @Test fun buttonsStayByTheCard() = together("long", 7)
    @Test @Config(qualifiers = "w360dp-h700dp-xxhdpi") fun buttonsStayByTheCardOnAShortPhone() = together("short", 7)
    @Test fun freeMember() { config(on); set(Account, "user", me); me(5); rule.onNodeWithTag("me_fan_card").assertExists(); rule.onNodeWithTag("me_premium_banner").assertExists(); shot("fc_me_free.png") }
    @Test fun guest() {
        config(on); me(11); rule.onNodeWithTag("me_fan_card").assertDoesNotExist(); rule.onNodeWithTag("me_free_card").assertExists(); shot("fc_me_guest.png")
        rule.onNodeWithTag("me_premium_banner").performScrollTo().performClick(); settle()
        rule.onNodeWithTag("get_plan").performScrollTo().performClick(); settle(); rule.onNodeWithTag("premium_page").assertDoesNotExist(); rule.onNodeWithTag("email_button", useUnmergedTree = true).assertExists()
    }

    private fun page(theme: Int) { AppSettings.setTheme(ctx, theme); rule.setContent { CinePulseTheme { Box(Modifier.fillMaxSize()) {
        PremiumScreen(listOf(2, 0, 1, 3).map { n -> art?.let { "file://$it/p$n.png" } ?: "https://x/$n.jpg" }, {}, 104.dp); CinedorPremium3DNavBar(CinedorNavDestination.ME, null, {}, Modifier.align(Alignment.BottomCenter)) } } }; settle() }
    @Test fun premiumPage() {
        config(on); set(Account, "user", me); page(11)
        rule.onNodeWithTag("plan_name").assertTextEquals("Pro"); rule.onNodeWithTag("plan_price").assertTextEquals("৳50 a month")
        listOf("basic" to "৳25 a month", "pro" to "৳50 a month", "promax" to "৳80 a month", "lifetime" to "৳499, paid once").forEach { (w, price) ->
            rule.onNodeWithTag("plan_$w").performScrollTo().performClick(); settle(); rule.onNodeWithTag("plan_price").assertTextEquals(price); shot("fc_page_$w.png") }
        rule.onNodeWithTag("plan_pro").performClick(); rule.onNodeWithTag("get_plan").performScrollTo().performClick(); settle()
        rule.onNodeWithText("CD 635 253").assertExists(); rule.onNodeWithTag("months_3").performClick(); settle(); rule.onNodeWithText("Pro, ৳150").assertExists(); shot("fc_pay.png")
        rule.onNodeWithTag("pay_to_code").performScrollTo().performClick(); settle(); rule.onNodeWithTag("code_field").assertExists(); shot("fc_code.png")
    }
    /** Both are buttons, whole and clear of the menu, also with the buy button above them. */
    @Test fun codeAndInviteAreButtons() {
        config(on); set(Account, "user", me); page(7)
        val menu = 852f - 104f
        for (t in listOf("have_code", "invite")) rule.onNodeWithTag(t).assertHasClickAction().fetchSemanticsNode().boundsInRoot.let { b -> assertTrue("$t $b", b.bottom / 3 <= menu && b.height / 3 >= 48) }
        shot("fc_buttons.png"); rule.onNodeWithTag("have_code").performClick(); settle(); rule.onNodeWithTag("code_field").assertExists()
    }
    /** A narrow phone with big letters: every word under the numbers is whole, on every plan. */
    @Test @Config(qualifiers = "w360dp-h780dp-xxhdpi", fontScale = 1.15f) fun factsAreNeverCut() {
        config(on); set(Account, "user", me); page(11)
        listOf("basic", "pro", "promax", "lifetime").forEach { w ->
            rule.onNodeWithTag("plan_$w").performScrollTo().performClick(); settle(); shot("fc_facts_$w.png")
            listOf("where available", "downloads at once", if (w == "basic") "phone" else "phones").forEach { t ->
                val l = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
                rule.onNodeWithText(t).fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action!!.invoke(l)
                val r = l.single(); val end = r.getLineEnd(r.lineCount - 1, true)
                assertEquals("$w: $t", t.length, end); assertFalse("$w: $t ${r.size} ${r.multiParagraph.width}x${r.multiParagraph.height}", r.multiParagraph.didExceedMaxLines || (0 until r.lineCount).any { r.getLineRight(it) - r.getLineLeft(it) > r.size.width + 1 })
            }
        }
    }
    @Test fun nothingForSaleWhileOff() { config("""{"login":{"enabled":true,"email":true},"plans":{"enabled":false}}"""); page(3); rule.onNodeWithTag("get_plan").assertDoesNotExist(); rule.onNodeWithTag("have_code").assertExists(); shot("fc_page_off.png") }
    private val Int.dp get() = androidx.compose.ui.unit.Dp(toFloat())
}
