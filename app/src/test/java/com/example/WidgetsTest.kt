package com.example

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import androidx.compose.ui.graphics.toArgb
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.CinePulseDatabase
import com.example.data.local.WatchHistoryItem
import com.example.data.model.MediaCategoryType
import com.example.data.model.MediaItem
import com.example.ui.theme.CinedorPalettes
import com.example.widget.CinedorWidgets
import com.example.widget.WidgetArt
import com.example.widget.WidgetFilm
import com.example.widget.WidgetStyle
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class WidgetsTest {
    private val app: Context = ApplicationProvider.getApplicationContext()
    private val posters: List<Bitmap?> = System.getenv("POSTER_DIR")?.let { d -> (0..4).map { i -> listOf("png", "jpg").firstNotNullOfOrNull { BitmapFactory.decodeFile("$d/p$i.$it") } } } ?: List(5) { null }
    private fun save(b: Bitmap, name: String) { System.getenv("SCREENSHOT_DIR")?.let { File(it).mkdirs(); File(it, "$name.png").outputStream().use { o -> b.compress(Bitmap.CompressFormat.PNG, 100, o) } } }
    private fun history(id: String, title: String, at: Long, series: Boolean = false) = WatchHistoryItem(id = id, contentId = id, title = title, posterUrl = "https://localhost/$id.jpg",
        mediaType = (if (series) MediaCategoryType.SERIES else MediaCategoryType.MOVIE).wireValue, season = 1, episode = 3, positionMs = 40 * 60_000L, durationMs = 98 * 60_000L, updatedAtMillis = at)
    private fun item(i: Int) = MediaItem(id = "t$i", title = "Film $i", posterUrl = "https://localhost/$i.jpg")
    private fun link(v: View): String? { v.performClick(); return shadowOf(app as android.app.Application).nextStartedActivity?.dataString }

    @Test fun drawings() {
        val film = WidgetFilm("Dune: Part Three", "58 min left", .62f, 58, posters[1])
        WidgetStyle.entries.forEach { s ->
            fun shot(name: String, f: WidgetFilm, p: List<Bitmap?>, w: Int = s.w, h: Int = s.h, theme: Int = 0) {
                val b = CinedorWidgets.art(WidgetArt(app, CinedorPalettes[theme].accent.toArgb()), s, w.toFloat(), h.toFloat(), f, p, CinedorPalettes[theme].surface.toArgb())
                assertTrue(b.byteCount < 5_000_000); save(b, "widget_${s.name.lowercase()}$name")
            }
            shot("", film, posters)
            shot("_empty", WidgetFilm("Cinedor", "Movies and series", 0f, -1, null), emptyList())
            shot("_long", film.copy(title = "The Lord of the Rings: The Fellowship of the Ring", left = "S1 E3 · 132 min left", minutesLeft = 132, poster = posters[2]), posters, theme = 3)
            shot("_small", film, posters, w = if (s == WidgetStyle.DIAL) 110 else 260, h = if (s == WidgetStyle.DIAL) 110 else (s.h * .72f).toInt())
            shot("_big", film, posters, w = if (s == WidgetStyle.DIAL) 220 else 400, h = (s.h * 1.25f).toInt())
        }
    }

    @Test fun wallTapAreasLieOnTheirPosters() {
        val (pw, ph) = WidgetArt.wallSize(340f, 230f)
        val q = WidgetArt.wallQuads(340f, pw, ph, 100f)
        val edge = listOf(0f, 13f, 38f, 62f, 87f, 100f).map { it * 3.4f }
        q.forEachIndexed { i, p ->
            val mid = (p[0] + p[2]) / 2
            assertTrue("poster $i at $mid", mid > edge[i] && mid < edge[i + 1])
            assertTrue("poster $i inside: ${p.toList()}", p[0] >= 4f && p[2] <= 336f && p[1] > 6f && p[7] < 200f)
        }
    }

    @Test fun showsTheLastUnfinishedTitleNeverAnAdultOne() = runBlocking {
        val dao = CinePulseDatabase.getInstance(app).libraryDao()
        dao.clearHistory()
        dao.upsertHistory(history("a", "Old Film", 1))
        dao.upsertHistory(history("b", "Alchemy of Souls", 5, series = true))
        dao.upsertHistory(history("c", "Ullu 18+ Erotic", 9))
        val v = put(WidgetStyle.WAVE)
        val play = link(v.findViewById(R.id.w_ball))!!
        assertTrue(play, play.startsWith("cinedor://item") && "id=b" in play && play.endsWith("resume=1"))
        assertEquals("Continue Alchemy of Souls, S1 E3 · 58 min left", v.findViewById<View>(R.id.w_play).contentDescription)
        assertEquals("cinedor://open?page=search", link(v.findViewById(R.id.w_search)))
        assertEquals("cinedor://open?page=tv", link(v.findViewById(R.id.w_tv)))
        assertEquals("cinedor://open?page=mylist", link(v.findViewById(R.id.w_list)))
        assertEquals("cinedor://open?page=downloads", link(v.findViewById(R.id.w_down)))
        dao.clearHistory()
    }

    @Test fun wallOpensTheRightTitles() {
        CinedorWidgets.saveTop(app, (1..5).map(::item) + MediaItem(id = "x", title = "Uncut 18+", posterUrl = "https://localhost/x.jpg"))
        val v = put(WidgetStyle.WALL)
        listOf(R.id.w_play1 to "t4", R.id.w_play2 to "t2", R.id.w_play to "t1", R.id.w_play4 to "t3", R.id.w_play5 to "t5")
            .forEach { (cell, id) -> assertTrue("id=$id&" in link(v.findViewById(cell))!!) }
        assertFalse(CinedorWidgets.allowed(listOf(MediaItem(id = "x", title = "Uncut 18+", posterUrl = "p"))).isNotEmpty())
    }

    private fun put(style: WidgetStyle): View {
        val m = AppWidgetManager.getInstance(app)
        val id = shadowOf(m).createWidget(style.provider, style.layout)
        runBlocking { CinedorWidgets.draw(app, style, intArrayOf(id), download = false) }
        val v = shadowOf(m).getViewFor(id)
        assertTrue(v.findViewById<ImageView>(R.id.w_art).drawable != null)
        return v
    }

    @Test fun everyWidgetIsInTheManifest() {
        val found = app.packageManager.queryBroadcastReceivers(android.content.Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE), 0).map { it.activityInfo.name }
        WidgetStyle.entries.forEach { assertTrue(ComponentName(app, it.provider).className in found) }
    }
}
