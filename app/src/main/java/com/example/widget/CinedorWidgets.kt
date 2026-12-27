package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb
import com.example.MainActivity
import com.example.R
import com.example.data.local.CinePulseDatabase
import com.example.data.local.WatchHistoryItem
import com.example.data.model.MediaCategoryType
import com.example.data.model.MediaItem
import com.example.data.model.isSeriesLike
import com.example.data.remote.CinePulseApiClient
import com.example.data.remote.CinePulseJsonParser
import com.example.data.remote.SmartDns
import com.example.data.remote.TitleEdits
import com.example.data.model.ContentSource
import com.example.ui.components.AppSettings
import com.example.ui.screens.continueFilm
import com.example.ui.theme.CinedorPalettes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/** The five home screen widgets. [w]×[h] = the size (dp) drawn for until the launcher says how big it is. */
enum class WidgetStyle(val provider: Class<out CinedorWidget>, val layout: Int, val w: Int, val h: Int) {
    WAVE(WaveWidget::class.java, R.layout.widget_wave, 340, 320),
    STAGE(StageWidget::class.java, R.layout.widget_one, 340, 380),
    COVER(CoverWidget::class.java, R.layout.widget_one, 340, 180),
    WALL(WallWidget::class.java, R.layout.widget_wall, 340, 230),
    DIAL(DialWidget::class.java, R.layout.widget_one, 160, 160)
}

class WaveWidget : CinedorWidget(WidgetStyle.WAVE)
class StageWidget : CinedorWidget(WidgetStyle.STAGE)
class CoverWidget : CinedorWidget(WidgetStyle.COVER)
class WallWidget : CinedorWidget(WidgetStyle.WALL)
class DialWidget : CinedorWidget(WidgetStyle.DIAL)

abstract class CinedorWidget(private val style: WidgetStyle) : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = work { CinedorWidgets.draw(context, style, ids, download = true) }
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) =
        work { CinedorWidgets.draw(context, style, intArrayOf(id), download = false) }

    /** Android gives a widget about ten seconds. */
    private fun work(block: suspend () -> Unit) {
        val pending = runCatching { goAsync() }.getOrNull()
        CinedorWidgets.scope.launch {
            try { withTimeoutOrNull(9_000L) { block() } } catch (_: Exception) { } finally { runCatching { pending?.finish() } }
        }
    }
}

object CinedorWidgets {
    internal val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private const val PREFS = "cinedor_widgets"
    private const val TOP_AGE = 6 * 3_600_000L
    private val drawing = Mutex()
    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Leaving the app: the widgets on the home screen show what was just watched, in the theme just picked. */
    fun refresh(context: Context) {
        val app = context.applicationContext
        val m = AppWidgetManager.getInstance(app) ?: return
        scope.launch {
            WidgetStyle.entries.forEach { s ->
                val ids = runCatching { m.getAppWidgetIds(ComponentName(app, s.provider)) }.getOrNull() ?: return@forEach
                if (ids.isNotEmpty()) runCatching { draw(app, s, ids, download = true) }
            }
        }
    }

    // ------------------------------------------------------------------ what they show

    /** Home's Top 10, kept for the widgets. */
    fun saveTop(context: Context, items: List<MediaItem>) {
        if (items.size < 3) return
        val a = JSONArray()
        items.take(10).forEach { a.put(JSONObject().put("id", it.id).put("t", it.title).put("p", it.posterUrl).put("src", it.source).put("type", it.mediaType.name).put("path", it.detailPath)) }
        prefs(context).edit().putString("top", a.toString()).putLong("topAt", System.currentTimeMillis()).apply()
    }

    private fun savedTop(context: Context): List<MediaItem> = runCatching {
        val a = JSONArray(prefs(context).getString("top", "[]"))
        List(a.length()) { a.getJSONObject(it) }.map { o ->
            MediaItem(id = o.optString("id"), title = o.optString("t"), posterUrl = o.optString("p"), source = o.optString("src"), detailPath = o.optString("path"),
                mediaType = runCatching { MediaCategoryType.valueOf(o.optString("type")) }.getOrDefault(MediaCategoryType.MOVIE))
        }
    }.getOrDefault(emptyList())

    /** Never an 18+ title or one the Admin hid, whatever was saved. */
    internal fun allowed(items: List<MediaItem>): List<MediaItem> =
        items.filter { it.posterUrl.isNotBlank() && "Adult" !in it.genres && !CinePulseJsonParser.isAdult(it) && com.example.data.remote.Waiting.visible(it) }.mapNotNull { TitleEdits.apply(it) }

    private suspend fun top(context: Context, download: Boolean): List<MediaItem> {
        val old = System.currentTimeMillis() - prefs(context).getLong("topAt", 0L) > TOP_AGE
        if (download && old) withTimeoutOrNull(5_000L) {
            runCatching { CinePulseApiClient().getRanking(ContentSource.ALL, safeMode = true) }.getOrNull()
                ?.filter { it.posterUrl.isNotBlank() }?.distinctBy { it.title.lowercase().trim() }?.let { saveTop(context, it) }
        }
        return allowed(savedTop(context))
    }

    private suspend fun watching(context: Context): WatchHistoryItem? = runCatching {
        continueFilm(com.example.data.local.WatchedTitles.latest(CinePulseDatabase.getInstance(context).libraryDao().allHistory()).filter { it.source != "tv" && it.source != "sports" && allowed(listOf(it.toMediaItem())).isNotEmpty() })
    }.getOrNull()

    internal fun minutesLeft(h: WatchHistoryItem): Int = if (h.durationMs <= 0L) -1 else ((h.durationMs - h.positionMs + 59_999L) / 60_000L).toInt().coerceAtLeast(1)

    internal fun leftLine(h: WatchHistoryItem): String = listOfNotNull(
        "S${h.season} E${h.episode}".takeIf { h.toMediaItem().isSeriesLike },
        minutesLeft(h).takeIf { it > 0 }?.let { "$it min left" }
    ).joinToString(" · ")

    /** Opens the title; [resume] = the app waits for its watch history first, so it goes on where it stopped. */
    internal fun link(item: MediaItem, resume: Boolean): String = Uri.Builder().scheme("cinedor").authority("item")
        .appendQueryParameter("id", item.id).appendQueryParameter("t", item.title).appendQueryParameter("p", item.posterUrl)
        .appendQueryParameter("src", item.source).appendQueryParameter("type", item.mediaType.wireValue).appendQueryParameter("path", item.detailPath)
        .apply { if (resume) appendQueryParameter("resume", "1") }.build().toString()

    // ------------------------------------------------------------------ drawing

    internal suspend fun draw(context: Context, style: WidgetStyle, ids: IntArray, download: Boolean) = drawing.withLock {
        val m = AppWidgetManager.getInstance(context) ?: return@withLock
        // From what is on the phone first; then once more if new posters came in.
        var shown = views(context, style, ids, m, download = false)
        if (download) {
            val before = shown
            shown = views(context, style, ids, m, download = true, unless = before)
        }
    }

    /** Draws the widgets and gives back what they show; nothing is drawn when that is [unless]. */
    private suspend fun views(context: Context, style: WidgetStyle, ids: IntArray, m: AppWidgetManager, download: Boolean, unless: String? = null): String {
        val seen = if (style == WidgetStyle.WALL) null else watching(context)
        val top = if (style == WidgetStyle.WALL || seen == null) top(context, download) else emptyList()
        // The wall takes turns: places 1–5, then 6–10.
        val second = style == WidgetStyle.WALL && top.size >= 10 && System.currentTimeMillis() / (3 * 3_600_000L) % 2 == 1L
        val five = (if (second) top.drop(5) else top).take(5)
        val film = seen?.toMediaItem()?.let { TitleEdits.apply(it) } ?: top.firstOrNull()
        val wanted = if (style == WidgetStyle.WALL) five else listOfNotNull(film)
        val pictures = coroutineScope { wanted.map { async { picture(context, it.posterUrl, download) } }.awaitAll() }
        val state = wanted.mapIndexed { i, it -> it.id + (pictures[i] != null) }.toString() + seen?.positionMs
        if (state == unless) return state

        val palette = CinedorPalettes[AppSettings.savedTheme(context)]
        val art = WidgetArt(context, palette.accent.toArgb())
        val f = WidgetFilm(film?.title ?: "Cinedor", if (seen != null) leftLine(seen) else if (film != null) "No. 1 today" else "Movies and series",
            seen?.progressFraction ?: 0f, seen?.let { minutesLeft(it) } ?: -1, pictures.firstOrNull())
        val play = film?.let { link(it, resume = seen != null) } ?: "cinedor://open?page=home"
        for (id in ids) {
            val o = m.getAppWidgetOptions(id)
            // Upright, a widget is as wide as the smallest width and as high as the biggest height it was given.
            val w = (o?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH) ?: 0).takeIf { it > 0 } ?: style.w
            val h = (o?.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT) ?: 0).takeIf { it > 0 } ?: style.h
            val v = RemoteViews(context.packageName, style.layout)
            v.setImageViewBitmap(R.id.w_art, art(art, style, w.toFloat(), h.toFloat(), f, pictures, if (palette.isDark) palette.surface.toArgb() else 0xFF1C1819.toInt()))
            v.setContentDescription(R.id.w_play, if (film == null) "Open Cinedor" else if (seen != null) "Continue ${f.title}, ${f.left}" else "Play ${f.title}")
            when (style) {
                WidgetStyle.WALL -> WALL_CELLS.forEachIndexed { cell, view ->
                    val t = five.getOrNull(PLACES[cell])
                    v.setOnClickPendingIntent(view, open(context, t?.let { link(it, false) } ?: "cinedor://open?page=top10"))
                    v.setContentDescription(view, t?.title ?: "Top 10 today")
                }
                WidgetStyle.WAVE -> {
                    v.setOnClickPendingIntent(R.id.w_play, open(context, play)); v.setOnClickPendingIntent(R.id.w_ball, open(context, play))
                    listOf(R.id.w_search to "search", R.id.w_tv to "tv", R.id.w_list to "mylist", R.id.w_down to "downloads")
                        .forEach { (view, page) -> v.setOnClickPendingIntent(view, open(context, "cinedor://open?page=$page")) }
                }
                else -> v.setOnClickPendingIntent(R.id.w_play, open(context, play))
            }
            m.updateAppWidget(id, v)
        }
        return state
    }

    /** Places on the wall from left to right: No. 1 in the middle, 2 and 3 beside it. */
    internal val PLACES = intArrayOf(3, 1, 0, 2, 4)
    private val WALL_CELLS = intArrayOf(R.id.w_play1, R.id.w_play2, R.id.w_play, R.id.w_play4, R.id.w_play5)

    internal fun art(a: WidgetArt, style: WidgetStyle, w: Float, h: Float, f: WidgetFilm, pictures: List<Bitmap?>, bottom: Int): Bitmap = a.picture(w, h) { x, y ->
        when (style) {
            WidgetStyle.WAVE -> wave(x, y, f, bottom)
            WidgetStyle.STAGE -> stage(x, y, f)
            WidgetStyle.COVER -> cover(x, y, f)
            WidgetStyle.WALL -> wall(x, y, PLACES.map { pictures.getOrNull(it) }, "Top 10 today")
            WidgetStyle.DIAL -> dial(x, y, f)
        }
    }

    private fun open(context: Context, link: String): PendingIntent = PendingIntent.getActivity(
        context, 0,
        // The link is also the address of the intent, so every button keeps its own.
        Intent(context, MainActivity::class.java).setAction(Intent.ACTION_VIEW).setData(Uri.parse(link)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    // ------------------------------------------------------------------ posters

    private val http by lazy { okhttp3.OkHttpClient.Builder().dns(SmartDns).connectTimeout(4, TimeUnit.SECONDS).callTimeout(7, TimeUnit.SECONDS).build() }

    /** A poster from the widgets' own small store (works with no internet), or from the net when [download]. */
    private fun picture(context: Context, url: String, download: Boolean): Bitmap? = runCatching {
        if (!url.startsWith("http")) return null
        val dir = File(context.cacheDir, "widget_posters").apply { mkdirs() }
        val file = File(dir, Integer.toHexString(url.hashCode()) + "_" + url.length + ".jpg")
        BitmapFactory.decodeFile(file.path)?.let { file.setLastModified(System.currentTimeMillis()); return it }
        if (!download) return null
        val bytes = http.newCall(okhttp3.Request.Builder().url(url).header("User-Agent", "Mozilla/5.0 (Linux; Android 14)").build()).execute().use { r ->
            if (r.isSuccessful) r.body?.bytes() else null
        } ?: return null
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, size)
        var step = 1; while (size.outWidth / (step * 2) >= 400) step *= 2
        val b = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = step }) ?: return null
        file.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 88, it) }
        dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(30)?.forEach { it.delete() }
        b
    }.getOrNull()
}
