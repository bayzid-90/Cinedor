package com.example

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.CinePulseDatabase
import com.example.data.local.WatchHistoryItem
import com.example.ui.viewmodel.CinePulseViewModel
import com.example.widget.CinedorWidgets
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** A widget's play button with the app closed: the title opens at the episode and minute where it stopped. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WidgetResumeTest {
    @Test fun goesOnWhereItStopped() {
        val app: Context = ApplicationProvider.getApplicationContext()
        val seen = WatchHistoryItem(id = "w1", contentId = "w1", title = "Zqxv Widget Resume Check", posterUrl = "", mediaType = com.example.data.model.MediaCategoryType.SERIES.wireValue,
            season = 1, episode = 3, positionMs = 1_234_000L, durationMs = 5_000_000L)
        runBlocking { CinePulseDatabase.getInstance(app).libraryDao().upsertHistory(seen) }
        val link = CinedorWidgets.link(seen.toMediaItem(), resume = true)
        val a = Robolectric.buildActivity(MainActivity::class.java, Intent(Intent.ACTION_VIEW, Uri.parse(link))).setup().get()
        val vm = ViewModelProvider(a)[CinePulseViewModel::class.java]
        val end = System.currentTimeMillis() + 20_000
        while (vm.detailState.value.selectedItem == null && System.currentTimeMillis() < end) { shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(50)); Thread.sleep(20) }
        val d = vm.detailState.value
        assertEquals("${d.selectedItem?.title}", "w1", d.selectedItem?.id); assertEquals(3, d.selectedEpisode); assertEquals(1_234_000L, d.resumePositionMs)
    }
}
