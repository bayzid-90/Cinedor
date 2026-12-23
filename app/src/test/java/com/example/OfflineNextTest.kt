package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import com.example.ui.components.*
import com.example.ui.theme.CinePulseTheme
import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The real offline player: Next is always there for an episode, whatever is saved. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w852dp-h393dp-land-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OfflineNextTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private val ctx get() = ApplicationProvider.getApplicationContext<Context>()
    private var opened = ""

    private fun save(id: Long, title: String): DownloadRecord {
        val f = File(ctx.cacheDir, "v$id.mp4").apply { writeBytes(ByteArray(2000)) }
        return DownloadRecord(id, title, "720p", "", f.path, id).also { DownloadStore.add(ctx, it) }
    }

    private fun play(r: DownloadRecord) {
        rule.mainClock.autoAdvance = false
        OfflinePlayback.record = r
        rule.setContent { CinePulseTheme { OfflinePlayback.record?.let { OfflinePlayerScreen(it, onOpenShow = { s -> opened = s }) {} } } }
        rule.mainClock.advanceTimeBy(600)
    }

    private fun next() = rule.onAllNodesWithTag("player_next_episode_button", useUnmergedTree = true)
    private fun tapNext() { next().onFirst().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick); rule.mainClock.advanceTimeBy(600) }

    @Test fun savedNextPlays() {
        val a = save(1, "Queen of Tears S1E1"); val b = save(2, "Queen of Tears S1E2")
        play(a); tapNext()
        assertEquals(b.id, OfflinePlayback.record!!.id)
    }

    private fun internet(on: Boolean) {
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        val caps = org.robolectric.shadows.ShadowNetworkCapabilities.newInstance()
        val sh = org.robolectric.Shadows.shadowOf(caps)
        if (on) { sh.addCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET); sh.addCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED) }
        org.robolectric.Shadows.shadowOf(cm).setNetworkCapabilities(cm.activeNetwork, caps)
    }

    @Test fun withoutInternetNoPageButton() {
        internet(false)
        play(save(1, "Queen of Tears S1E1")); tapNext()
        rule.onNodeWithText("নেট চালু করে সিরিজের পেজ থেকে ডাউনলোড করুন।").assertExists()
        rule.onAllNodesWithText("পেজ খুলুন").assertCountEquals(0)
        rule.onNodeWithText("বন্ধ করুন").performClick()
        rule.mainClock.advanceTimeBy(600)
        rule.onAllNodesWithText("পরের পর্ব ডাউনলোড করা নেই").assertCountEquals(0)
    }

    @Test fun missingNextSaysSoAndOpensTheShow() {
        internet(true)
        play(save(1, "Queen of Tears S1E1")); tapNext()
        rule.onNodeWithText("পরের পর্ব ডাউনলোড করা নেই").assertExists()
        System.getenv("SCREENSHOT_DIR")?.let { d ->
            rule.activityRule.scenario.onActivity { act ->
                val v = act.window.decorView
                val bm = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(bm))
                File(d, "offline_next.png").outputStream().use { bm.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
        }
        rule.onNodeWithText("পেজ খুলুন").performClick()
        assertEquals("Queen of Tears", opened)
    }

    @Test fun finishedWhileWatchingCountsAtOnce() {
        play(save(1, "Queen of Tears S1E1"))
        val b = save(2, "Queen of Tears S1E2")
        repeat(12) { rule.mainClock.advanceTimeBy(500); Thread.sleep(20) }
        tapNext()
        assertEquals(b.id, OfflinePlayback.record!!.id)
    }

    @Test fun filmHasNoNext() { play(save(1, "Dune Part Two")); next().assertCountEquals(0) }

    @Test fun comingEpisode() {
        fun e(id: Long, t: String, s: DownloadState) = DownloadEntry(DownloadRecord(id, t, "", "", "", id), s, 45, 100)
        val now = EpisodeTags.of("Show S1E1")!!
        assertEquals(2L, comingNext(listOf(e(3, "Show S1E3", DownloadState.RUNNING), e(2, "Show S1E2", DownloadState.PAUSED)), now)!!.record.id)
        assertNull(comingNext(listOf(e(2, "Show S1E2", DownloadState.FAILED)), now))
    }
}
