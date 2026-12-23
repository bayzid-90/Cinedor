package com.example.ui.components

import kotlinx.coroutines.launch
import android.annotation.SuppressLint
import android.app.Activity
import android.app.DownloadManager
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.net.Uri
import android.os.Environment
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.example.data.model.StreamOption
import com.example.ui.theme.ChipBg
import com.example.ui.theme.CinetorRed
import com.example.ui.theme.CinetorRedSoft
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianSurfaceVariant
import com.example.ui.theme.OnAccent
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

// ---------------------------------------------------------------------------
// Storage of the app's own download records (SharedPreferences + DownloadManager status)
// ---------------------------------------------------------------------------

data class DownloadRecord(
    val id: Long,
    val title: String,
    val quality: String,
    val posterUrl: String,
    val filePath: String,
    val createdAt: Long,
    /** How long the start stays silent when played (Server 2 / 3 files: the site's voice line); -1 = not known (older downloads). */
    val silentMs: Long = -1L
)

enum class DownloadState { QUEUED, RUNNING, PAUSED, DONE, FAILED }

data class DownloadEntry(
    val record: DownloadRecord,
    val state: DownloadState,
    val downloadedBytes: Long,
    val totalBytes: Long
) {
    val progress: Float
        get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes).coerceIn(0f, 1f) else 0f
}

object DownloadStore {
    private const val PREFS = "cinedor_downloads"
    private const val KEY = "records"

    fun downloadDir(context: Context): File? {
        val base = context.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: return null
        val dir = File(base, "Cinedor")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    private fun readAll(context: Context): MutableList<DownloadRecord> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
            ?: return mutableListOf()
        return runCatching {
            val arr = JSONArray(raw)
            MutableList(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                DownloadRecord(
                    id = o.getLong("id"),
                    title = o.optString("title"),
                    quality = o.optString("quality"),
                    posterUrl = o.optString("posterUrl"),
                    filePath = o.optString("filePath"),
                    createdAt = o.optLong("createdAt"),
                    silentMs = o.optLong("silentMs", -1L)
                )
            }
        }.getOrDefault(mutableListOf())
    }

    private fun writeAll(context: Context, list: List<DownloadRecord>) {
        val arr = JSONArray()
        list.forEach { r ->
            arr.put(
                JSONObject()
                    .put("id", r.id)
                    .put("title", r.title)
                    .put("quality", r.quality)
                    .put("posterUrl", r.posterUrl)
                    .put("filePath", r.filePath)
                    .put("createdAt", r.createdAt)
                    .put("silentMs", r.silentMs)
            )
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, arr.toString()).apply()
    }

    fun add(context: Context, record: DownloadRecord) {
        val list = readAll(context)
        list.removeAll { it.id == record.id }
        list.add(0, record)
        writeAll(context, list)
    }

    fun remove(context: Context, record: DownloadRecord) {
        if (CinedorDownloader.isOwn(record.id)) {
            CinedorDownloader.delete(context, record.id)
        } else runCatching {
            val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            dm.remove(record.id)
        }
        runCatching { File(record.filePath).takeIf { it.exists() }?.delete() }
        SubtitleSidecars.deleteFor(record.filePath)
        DownloadProgress.remove(context, record.id)
        writeAll(context, readAll(context).filterNot { it.id == record.id })
    }

    @SuppressLint("Range")
    fun entries(context: Context): List<DownloadEntry> {
        val records = readAll(context)
        if (records.isEmpty()) return emptyList()
        val statusById = HashMap<Long, Triple<Int, Long, Long>>()
        runCatching {
            val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val dmIds = records.map { it.id }.filter { it > 0 }
            if (dmIds.isEmpty()) return@runCatching
            val query = DownloadManager.Query().setFilterById(*dmIds.toLongArray())
            dm.query(query)?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getLong(c.getColumnIndex(DownloadManager.COLUMN_ID))
                    val status = c.getInt(c.getColumnIndex(DownloadManager.COLUMN_STATUS))
                    val done = c.getLong(c.getColumnIndex(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
                    val total = c.getLong(c.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
                    statusById[id] = Triple(status, done, total)
                }
            }
        }
        return records.map { r ->
            if (CinedorDownloader.isOwn(r.id)) {
                val (st, done, total) = CinedorDownloader.status(context, r.id)
                return@map DownloadEntry(r, st, if (st == DownloadState.DONE && total > 0) total else done, total)
            }
            val file = File(r.filePath)
            val s = statusById[r.id]
            val state = when (s?.first) {
                DownloadManager.STATUS_PENDING -> DownloadState.QUEUED
                DownloadManager.STATUS_RUNNING -> DownloadState.RUNNING
                DownloadManager.STATUS_PAUSED -> DownloadState.PAUSED
                DownloadManager.STATUS_SUCCESSFUL -> DownloadState.DONE
                DownloadManager.STATUS_FAILED -> DownloadState.FAILED
                else -> if (file.exists() && file.length() > 0L) DownloadState.DONE else DownloadState.FAILED
            }
            val total = s?.third?.takeIf { it > 0L } ?: file.length()
            val done = if (state == DownloadState.DONE) total else (s?.second ?: 0L)
            DownloadEntry(r, state, done, total)
        }
    }
}

// ---------------------------------------------------------------------------
// Downloads list (shown as a tab in Me / My List)
// ---------------------------------------------------------------------------

@Composable
fun InAppDownloadsList(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var refreshTick by remember { mutableIntStateOf(0) }
    var entries by remember { mutableStateOf(DownloadStore.entries(context)) }
    var playing by remember { mutableStateOf<DownloadRecord?>(null) }
    var pendingDelete by remember { mutableStateOf<DownloadRecord?>(null) }

    // Refresh every second while something is still downloading
    LaunchedEffect(refreshTick) {
        while (true) {
            entries = DownloadStore.entries(context)
            DownloadSpeedTracker.update(entries)
            val active = entries.any { it.state == DownloadState.RUNNING || it.state == DownloadState.QUEUED || it.state == DownloadState.PAUSED }
            delay(if (active) 1000L else 4000L)
        }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        if (entries.isEmpty()) {
            EmptyLibraryCard(
                icon = Icons.Rounded.Download,
                title = "No Downloads Yet",
                subtitle = "Open any movie or episode, tap Download and pick a quality. It will appear here to watch offline."
            )
        } else {
            val (done, going) = entries.partition { it.state == DownloadState.DONE }
            going.forEach { entry ->
                DownloadRow(
                    entry = entry,
                    onPlay = { OfflinePlayback.record = entry.record },
                    onDelete = { pendingDelete = entry.record }
                )
            }
            FinishedDownloads(done, onDelete = { pendingDelete = it })
        }
    }

    pendingDelete?.let { rec ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete download?") },
            text = { Text("\"${rec.title}\" (${rec.quality}) will be removed from this device.") },
            confirmButton = {
                TextButton(onClick = {
                    DownloadStore.remove(context, rec)
                    pendingDelete = null
                    refreshTick++
                }) { Text("Delete", color = CinetorRed) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("Cancel", color = TextSecondary) }
            },
            containerColor = ObsidianCard
        )
    }

    playing?.let { rec ->
        OfflinePlayback.record = rec
    }
}

/** Finished downloads: films one by one, a show's episodes together in order. */
@Composable
internal fun FinishedDownloads(entries: List<DownloadEntry>, onDelete: (DownloadRecord) -> Unit) {
    groupDownloads(entries).forEach { item ->
        when (item) {
            is DownloadItem.Single -> DownloadRow(
                entry = item.entry,
                onPlay = { OfflinePlayback.record = item.entry.record },
                onDelete = { onDelete(item.entry.record) }
            )
            is DownloadItem.Series -> DownloadSeriesCard(
                series = item,
                onPlay = { OfflinePlayback.record = it },
                onDelete = onDelete
            )
        }
    }
}

@Composable
private fun DownloadRow(
    entry: DownloadEntry,
    onPlay: () -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    val rec = entry.record
    val done = entry.state == DownloadState.DONE
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 5.dp)
            .glassBubble(RoundedCornerShape(16.dp))
            .clickable(enabled = done, onClick = onPlay)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(58.dp)
                .height(82.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(ObsidianSurfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            if (rec.posterUrl.isNotBlank()) {
                AsyncImage(
                    model = rec.posterUrl,
                    contentDescription = rec.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(Icons.Rounded.Movie, contentDescription = null, tint = TextMuted)
            }
            if (done) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(CinetorRed),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = "Play", tint = OnAccent, modifier = Modifier.size(18.dp))
                }
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = rec.title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, fontSize = 14.sp),
                color = TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(CinetorRedSoft)
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = rec.quality,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 10.sp),
                        color = CinetorRed
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                val sizeText = when {
                    entry.totalBytes > 0L && !done ->
                        "${Formatter.formatShortFileSize(context, entry.downloadedBytes)} / ${Formatter.formatShortFileSize(context, entry.totalBytes)}"
                    entry.totalBytes > 0L -> Formatter.formatShortFileSize(context, entry.totalBytes)
                    else -> ""
                }
                val stateText = when (entry.state) {
                    DownloadState.QUEUED -> "Waiting…"
                    DownloadState.RUNNING -> "Downloading"
                    DownloadState.PAUSED -> "Paused"
                    DownloadState.DONE -> "Downloaded"
                    DownloadState.FAILED -> "Failed"
                }
                Text(
                    text = listOf(stateText, sizeText).filter { it.isNotBlank() }.joinToString(" • "),
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                    color = if (entry.state == DownloadState.FAILED) CinetorRed else TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (done) WatchProgressLine(DownloadProgress.of(context, rec.id), Modifier.padding(top = 7.dp))
            if (entry.state == DownloadState.RUNNING) {
                val bps = DownloadSpeedTracker.speeds[rec.id] ?: 0L
                Spacer(modifier = Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // Speed chip (MB/s or KB/s) and time left chip.
                    Row(
                        modifier = Modifier
                            .glassAccent(CircleShape)
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null, tint = OnAccent, modifier = Modifier.size(13.dp))
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = if (bps > 0L) "${Formatter.formatShortFileSize(context, bps)}/s" else "Starting…",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.ExtraBold, fontSize = 12.sp),
                            color = OnAccent,
                            maxLines = 1
                        )
                    }
                    val left = entry.totalBytes - entry.downloadedBytes
                    val eta = if (bps > 0L && left > 0L) formatEta(left / bps) else ""
                    if (eta.isNotBlank()) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "$eta left",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold, fontSize = 12.sp),
                            color = TextSecondary,
                            modifier = Modifier
                                .glassFill(CircleShape, 0.1f)
                                .padding(horizontal = 8.dp, vertical = 3.dp),
                            maxLines = 1
                        )
                    }
                }
            }
            if (!done && entry.state != DownloadState.FAILED) {
                Spacer(modifier = Modifier.height(8.dp))
                if (entry.totalBytes > 0L) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(7.dp)
                                .clip(CircleShape)
                                .background(CinetorRedSoft)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(entry.progress.coerceIn(0f, 1f))
                                    .fillMaxSize()
                                    .clip(CircleShape)
                                    .background(Brush.horizontalGradient(listOf(CinetorRed.copy(alpha = 0.7f), CinetorRed)))
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            "${(entry.progress * 100).toInt()}%",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.ExtraBold, fontSize = 12.sp),
                            color = TextPrimary
                        )
                    }
                } else {
                    LinearProgressIndicator(
                        color = CinetorRed,
                        trackColor = CinetorRedSoft,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(CircleShape)
                    )
                }
            }
        }
        if (CinedorDownloader.isOwn(rec.id) && !done) {
            val running = entry.state == DownloadState.RUNNING || entry.state == DownloadState.QUEUED
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .then(if (running) Modifier.glassBubble(CircleShape) else Modifier.glassAccent(CircleShape))
                    .clickable {
                        if (running) CinedorDownloader.pause(context, rec.id)
                        else CinedorDownloader.resume(context, rec.id)
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = when {
                        running -> Icons.Rounded.Pause
                        entry.state == DownloadState.FAILED -> Icons.Rounded.Refresh
                        else -> Icons.Rounded.PlayArrow
                    },
                    contentDescription = when {
                        running -> "Pause"
                        entry.state == DownloadState.FAILED -> "Retry"
                        else -> "Resume"
                    },
                    tint = if (running) CinetorRed else OnAccent,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        if (entry.state == DownloadState.DONE) {
            SaveToGalleryButton(entry.record)
        }
        IconButton(onClick = onDelete) {
            Icon(
                imageVector = if (entry.state == DownloadState.FAILED) Icons.Rounded.ErrorOutline else Icons.Rounded.DeleteOutline,
                contentDescription = "Delete download",
                tint = if (entry.state == DownloadState.FAILED) CinetorRed else TextMuted
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Offline player (full-screen dialog, same controls as the streaming player)
// ---------------------------------------------------------------------------

private fun Context.findHostActivity(): Activity? {
    var ctx: Context? = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

@OptIn(UnstableApi::class)
@Composable
fun OfflinePlayerScreen(record: DownloadRecord, onOpenShow: (String) -> Unit = {}, onClose: () -> Unit) {
    val context = LocalContext.current
    // Offline playback opens straight into landscape full screen.
    var isFullscreen by remember { mutableStateOf(true) }
    var pinchScale by remember { mutableFloatStateOf(1f) }
    var isPlaying by remember { mutableStateOf(false) }
    var isBuffering by remember(record.id) { mutableStateOf(true) }
    var playError by remember(record.id) { mutableStateOf<String?>(null) }
    var positionMs by remember(record.id) { mutableLongStateOf(0L) }
    var bufferedMs by remember(record.id) { mutableLongStateOf(0L) }
    var durationMs by remember(record.id) { mutableLongStateOf(0L) }
    var speed by remember { mutableFloatStateOf(1f) }
    var resize by remember { mutableStateOf(VideoResizeOption.FIT) }
    var pinchAcc by remember { mutableFloatStateOf(1f) }
    // Subtitles in their own view over the screen, so Zoom/Crop never push them off the bottom.
    var subView by remember { mutableStateOf<androidx.media3.ui.SubtitleView?>(null) }
    // Leaving full screen: back to the whole picture (a zoom made for landscape would crop the
    // video badly on the tall portrait screen).
    androidx.compose.runtime.LaunchedEffect(isFullscreen) {
        if (!isFullscreen) { resize = VideoResizeOption.FIT; pinchScale = 1f; pinchAcc = 1f }
    }
    // The next downloaded episode of the same show, if there is one.
    // Looked up again while watching: an episode that finishes downloading meanwhile counts at once.
    val episode = remember(record.id) { EpisodeTags.of(record.title) }
    var entries by remember(record.id) { mutableStateOf(DownloadStore.entries(context)) }
    if (episode != null) LaunchedEffect(record.id) {
        while (true) {
            delay(3_000L)
            entries = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { DownloadStore.entries(context) }
        }
    }
    val next = remember(record.id, entries) { nextDownloaded(entries, record) }
    val playNext = { next?.second?.let { OfflinePlayback.record = it }; Unit }
    val latestPlayNext by androidx.compose.runtime.rememberUpdatedState(playNext)
    // Next was tapped but that episode isn't on the phone: say so instead of hiding the button.
    var nextMissing by remember(record.id) { mutableStateOf(false) }
    val speeds = remember { listOf(1f, 1.25f, 1.5f, 2f, 0.75f) }

    // Subtitles saved next to the file ("<name>.<language>.vtt|srt"), English first, shown in the CC menu.
    val subFiles = remember(record.filePath) {
        SubtitleSidecars.find(record.filePath).sortedBy { f ->
            val l = SubtitleSidecars.languageOf(record.filePath, f).lowercase()
            if (l.startsWith("en")) 0 else 1
        }
    }
    val offlineCaptions = remember(subFiles) {
        subFiles.map { f ->
            val label = SubtitleSidecars.languageOf(record.filePath, f)
            com.example.data.model.CaptionTrack(id = f.absolutePath, language = label, label = label, url = Uri.fromFile(f).toString())
        }
    }
    var offlineCaption by remember(offlineCaptions) { mutableStateOf(offlineCaptions.firstOrNull()) }
    val player = remember(record.filePath) {
        ExoPlayer.Builder(context).build().apply {
            val subs = subFiles.mapIndexed { i, f ->
                MediaItem.SubtitleConfiguration.Builder(Uri.fromFile(f))
                    .setMimeType(if (f.name.endsWith(".srt", true)) androidx.media3.common.MimeTypes.APPLICATION_SUBRIP else androidx.media3.common.MimeTypes.TEXT_VTT)
                    .setLabel(SubtitleSidecars.languageOf(record.filePath, f))
                    .setSelectionFlags(if (i == 0) androidx.media3.common.C.SELECTION_FLAG_DEFAULT else 0)
                    .build()
            }
            setMediaItem(
                MediaItem.Builder()
                    .setUri(Uri.fromFile(File(record.filePath)))
                    .setSubtitleConfigurations(subs)
                    .build(),
                // Carry on from where it was left.
                DownloadProgress.resumeAt(context, record.id)
            )
            playbackParameters = PlaybackParameters(speed)
            prepare()
            playWhenReady = true
        }
    }
    // Server 2 / 3 files start with the site's own voice line: silent there, as when watching online.
    val silentMs = remember(record) { offlineSilentMs(context, record) }
    SilentStartSync(player, silentMs)
    // Downloaded videos too: the voice line follows the first seconds of the video (works offline).
    CinedorVoiceSync(player, enabled = true)
    DisposableEffect(Unit) { onDispose { CinedorVoice.stop() } }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPositionDiscontinuity(old: Player.PositionInfo, new: Player.PositionInfo, reason: Int) {
            }

            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
                PipState.videoPlaying = playing
                if (!playing) DownloadProgress.save(context, record.id, player.currentPosition, player.duration)
            }

            override fun onCues(cueGroup: androidx.media3.common.text.CueGroup) {
                val sv = subView ?: return
                sv.post { sv.setCues(cueGroup.cues) }
            }

            override fun onPlaybackStateChanged(state: Int) {
                isBuffering = state == Player.STATE_BUFFERING
                if (player.duration > 0L) durationMs = player.duration
                if (state == Player.STATE_ENDED) {
                    DownloadProgress.save(context, record.id, player.duration, player.duration, ended = true)
                    latestPlayNext()
                }
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                isBuffering = false
                playError = if (!File(record.filePath).exists()) "This file is no longer on the phone. Download it again."
                else "This file can't be played (it didn't download fully or isn't a video). Delete it and download again."
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            PipState.videoPlaying = false
            DownloadProgress.save(context, record.id, player.currentPosition, player.duration)
            subView?.setCues(emptyList())
            player.release()
        }
    }

    LaunchedEffect(player) {
        var savedAt = 0L
        while (true) {
            // Keep the spot every few seconds, so it survives the app being closed.
            if (player.isPlaying && kotlin.math.abs(player.currentPosition - savedAt) >= 5_000L) {
                savedAt = player.currentPosition
                DownloadProgress.save(context, record.id, savedAt, player.duration)
            }
            positionMs = player.currentPosition
            bufferedMs = player.bufferedPosition
            if (player.duration > 0L) durationMs = player.duration
            delay(400L)
        }
    }

    DisposableEffect(isFullscreen) {
        val activity = context.findHostActivity()
        activity?.requestedOrientation = if (isFullscreen) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
        activity?.window?.let { w ->
            val controller = WindowCompat.getInsetsController(w, w.decorView)
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (isFullscreen) controller.hide(WindowInsetsCompat.Type.systemBars())
            else controller.show(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            activity?.window?.let { w ->
                WindowCompat.getInsetsController(w, w.decorView).show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    val fakeStream = remember(record) {
        StreamOption(id = record.id.toString(), label = record.quality, quality = record.quality, url = record.filePath, format = "Offline")
    }

    BackHandler {
        if (nextMissing) nextMissing = false else if (isFullscreen) isFullscreen = false else onClose()
    }
    run {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .clipToBounds()
        ) {
            AndroidView(
                factory = { ctx ->
                    (android.view.LayoutInflater.from(ctx)
                        .inflate(com.example.R.layout.cinedor_player_view, null, false) as PlayerView).apply {
                        useController = false
                        keepScreenOn = true
                        this.player = player
                        layoutParams = android.view.ViewGroup.LayoutParams(
                            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                            android.view.ViewGroup.LayoutParams.MATCH_PARENT
                        )
                    }
                },
                update = { view ->
                    if (view.player !== player) view.player = player
                    view.resizeMode = when (resize) {
                        VideoResizeOption.FIT -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                        VideoResizeOption.ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                        VideoResizeOption.FILL -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                        VideoResizeOption.CROP -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                    }
                    val sc = pinchScale * (if (resize == VideoResizeOption.CROP) 1.3f else 1f)
                    view.scaleX = sc
                    view.scaleY = sc
                    view.subtitleView?.visibility = android.view.View.GONE
                },
                onRelease = { view -> view.player = null },
                // Portrait: the video sits in the middle at its own 16:9 shape instead of being
                // blown up to fill the tall screen.
                modifier = if (isFullscreen) Modifier.fillMaxSize()
                else Modifier.fillMaxWidth().aspectRatio(16f / 9f).align(Alignment.Center)
            )
            val subSizeFactor = listOf(0.8f, 1f, 1.3f, 1.6f)[AppSettings.subtitleSize.coerceIn(0, 3)]
            val subBg = AppSettings.subtitleBackground
            AndroidView(
                factory = { ctx -> androidx.media3.ui.SubtitleView(ctx).also { subView = it } },
                update = { sv ->
                    sv.setFractionalTextSize(androidx.media3.ui.SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * subSizeFactor)
                    sv.setBottomPaddingFraction(AppSettings.subtitleBottomFraction(isFullscreen))
                    sv.setApplyEmbeddedStyles(!subBg)
                    sv.setStyle(
                        androidx.media3.ui.CaptionStyleCompat(
                            android.graphics.Color.WHITE,
                            if (subBg) 0x99000000.toInt() else android.graphics.Color.TRANSPARENT,
                            android.graphics.Color.TRANSPARENT,
                            if (subBg) androidx.media3.ui.CaptionStyleCompat.EDGE_TYPE_NONE else androidx.media3.ui.CaptionStyleCompat.EDGE_TYPE_OUTLINE,
                            android.graphics.Color.BLACK,
                            null
                        )
                    )
                },
                onRelease = { sv -> if (subView === sv) subView = null },
                modifier = if (isFullscreen) Modifier.fillMaxSize()
                else Modifier.fillMaxWidth().aspectRatio(16f / 9f).align(Alignment.Center)
            )
            playError?.let { msg ->
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(msg, color = Color.White, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
            CinedorPlayerControlsOverlay(
                title = "${record.title} • ${record.quality}",
                isPlaying = isPlaying,
                isBuffering = isBuffering,
                currentPositionMs = { positionMs },
                bufferedPositionMs = { bufferedMs },
                durationMs = durationMs,
                isFullscreen = isFullscreen,
                playbackSpeed = speed,
                resizeOption = resize,
                streams = listOf(fakeStream),
                selectedStream = fakeStream,
                captions = offlineCaptions,
                selectedCaption = offlineCaption,
                nextEpisodeLabel = next?.first?.shortLabel,
                onNextEpisode = when {
                    next != null -> playNext
                    episode != null -> ({ player.pause(); nextMissing = true })
                    else -> null
                },
                onBack = { if (isFullscreen) isFullscreen = false else onClose() },
                onTogglePlayPause = {
                    if (player.playbackState == Player.STATE_ENDED) {
                        player.seekTo(0L)
                        player.play()
                    } else if (player.isPlaying) {
                        player.pause()
                    } else {
                        player.play()
                    }
                },
                onSeekTo = { target ->
                    val clamped = if (durationMs > 0L) target.coerceIn(0L, durationMs) else target.coerceAtLeast(0L)
                    player.seekTo(clamped)
                    positionMs = clamped
                },
                onSeekBy = { delta ->
                    val target = (player.currentPosition + delta).coerceAtLeast(0L)
                    val clamped = if (durationMs > 0L) target.coerceAtMost(durationMs) else target
                    player.seekTo(clamped)
                    positionMs = clamped
                },
                onCycleSpeed = {
                    speed = speeds[(speeds.indexOf(speed) + 1) % speeds.size]
                    player.playbackParameters = PlaybackParameters(speed)
                },
                onCycleResize = {
                    resize = resize.next()
                    pinchScale = 1f
                },
                onToggleFullscreen = { isFullscreen = !isFullscreen },
                zoomLevel = pinchScale,
                onSetZoom = { pinchScale = it.coerceIn(1f, 3f) },
                onSetResize = { resize = it; pinchScale = 1f },
                onSelectStream = {},
                onSelectCaption = { c ->
                    offlineCaption = c
                    val text = androidx.media3.common.C.TRACK_TYPE_TEXT
                    val b = player.trackSelectionParameters.buildUpon().clearOverridesOfType(text)
                    if (c == null) {
                        b.setTrackTypeDisabled(text, true)
                    } else {
                        b.setTrackTypeDisabled(text, false)
                        player.currentTracks.groups.firstOrNull { g ->
                            g.type == text && (0 until g.length).any { g.getTrackFormat(it).label == c.label }
                        }?.let { g ->
                            val idx = (0 until g.length).first { g.getTrackFormat(it).label == c.label }
                            b.setOverrideForType(androidx.media3.common.TrackSelectionOverride(g.mediaTrackGroup, idx))
                        }
                    }
                    player.trackSelectionParameters = b.build()
                },
                modifier = if (isFullscreen) Modifier.fillMaxSize() else Modifier.fillMaxSize().systemBarsPadding(),
                // Like Netflix: pinch out = fill the screen, pinch in = whole picture.
                onPinchZoom = { z ->
                    if (isFullscreen) {
                        pinchAcc *= z
                        if (pinchAcc > 1.12f && resize != VideoResizeOption.ZOOM) { resize = VideoResizeOption.ZOOM; pinchScale = 1f; pinchAcc = 1f }
                        else if (pinchAcc < 0.89f && resize != VideoResizeOption.FIT) { resize = VideoResizeOption.FIT; pinchScale = 1f; pinchAcc = 1f }
                        else if (pinchAcc > 1.6f || pinchAcc < 0.6f) pinchAcc = 1f
                    }
                },
                onHoldSpeed = { holding ->
                    player.playbackParameters = PlaybackParameters(if (holding) 2f else speed)
                },
                onSetSpeed = { sp ->
                    speed = sp
                    player.playbackParameters = PlaybackParameters(sp)
                }
            )
            val inCredits by remember(record.id) {
                androidx.compose.runtime.derivedStateOf { durationMs > 180_000L && durationMs - positionMs in 1L..60_000L }
            }
            // In the credits: one tap starts the next downloaded episode, like when watching online.
            if (next != null && playError == null && inCredits && !PipState.inPip) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 16.dp, bottom = 110.dp)
                        .glassAccent(CircleShape)
                        .clickable { playNext() }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.SkipNext, contentDescription = null, tint = OnAccent, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Next · ${next.first.shortLabel}", color = OnAccent, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }
            }
            if (nextMissing && episode != null && !PipState.inPip) NextNotSavedCard(
                episode = episode,
                coming = comingNext(entries, episode),
                ready = next != null,
                online = remember(nextMissing) { com.example.data.remote.NetworkErrors.isOnline(context) },
                onPlay = playNext,
                onOpenShow = { onOpenShow(episode.show) },
                onClose = { nextMissing = false; player.play() }
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Full Downloads page: storage usage bar + Active / Completed / Failed filters
// ---------------------------------------------------------------------------

private fun folderSize(dir: File?): Long =
    dir?.listFiles()?.sumOf { if (it.isFile) it.length() else folderSize(it) } ?: 0L

@Composable
fun DownloadsPage(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var refreshTick by remember { mutableIntStateOf(0) }
    var entries by remember { mutableStateOf(DownloadStore.entries(context)) }
    var filter by remember { mutableIntStateOf(0) } // 0 active, 1 completed, 2 failed
    var playing by remember { mutableStateOf<DownloadRecord?>(null) }
    var pendingDelete by remember { mutableStateOf<DownloadRecord?>(null) }
    var usedBytes by remember { mutableLongStateOf(0L) }
    var freeBytes by remember { mutableLongStateOf(0L) }
    var totalBytes by remember { mutableLongStateOf(1L) }

    LaunchedEffect(refreshTick) {
        while (true) {
            entries = DownloadStore.entries(context)
            DownloadSpeedTracker.update(entries)
            val dir = DownloadStore.downloadDir(context)
            usedBytes = folderSize(dir)
            runCatching {
                val stat = android.os.StatFs((dir ?: context.filesDir).absolutePath)
                freeBytes = stat.availableBytes
                totalBytes = stat.totalBytes.coerceAtLeast(1L)
            }
            val active = entries.any { it.state != DownloadState.DONE && it.state != DownloadState.FAILED }
            delay(if (active) 1000L else 4000L)
        }
    }

    // Open on Completed when nothing is running
    LaunchedEffect(Unit) {
        val e = DownloadStore.entries(context)
        if (e.none { it.state != DownloadState.DONE && it.state != DownloadState.FAILED } &&
            e.any { it.state == DownloadState.DONE }
        ) filter = 1
    }

    val activeList = entries.filter { it.state != DownloadState.DONE && it.state != DownloadState.FAILED }
    val doneList = entries.filter { it.state == DownloadState.DONE }
    val failedList = entries.filter { it.state == DownloadState.FAILED }
    val shown = when (filter) {
        0 -> activeList
        1 -> doneList
        else -> failedList
    }

    Column(modifier = modifier.fillMaxWidth()) {
        // Storage card: how much Cinedor uses and how much space is left, in one glass card.
        Column(
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .fillMaxWidth()
                .glassFill(RoundedCornerShape(22.dp), 0.3f)
                .glassRim(RoundedCornerShape(22.dp))
                .padding(14.dp)
        ) {
            val usedOther = (totalBytes - freeBytes - usedBytes).coerceAtLeast(0L)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(40.dp).glassAccent(RoundedCornerShape(13.dp)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Download, contentDescription = null, tint = OnAccent, modifier = Modifier.size(22.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Storage", style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp), color = TextSecondary)
                    Text(
                        "Cinedor uses ${Formatter.formatShortFileSize(context, usedBytes)}",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold, fontSize = 16.sp),
                        color = TextPrimary
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(Formatter.formatShortFileSize(context, freeBytes), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold, fontSize = 16.sp), color = TextPrimary)
                    Text("free of ${Formatter.formatShortFileSize(context, totalBytes)}", style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp), color = TextSecondary)
                }
            }
            Spacer(Modifier.height(12.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .clip(CircleShape)
                    .background(ObsidianSurfaceVariant)
            ) {
                Row(modifier = Modifier.fillMaxSize()) {
                    val appFrac = (usedBytes.toFloat() / totalBytes).coerceIn(0f, 1f)
                    val otherFrac = (usedOther.toFloat() / totalBytes).coerceIn(0f, 1f - appFrac)
                    if (appFrac > 0f) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(appFrac.coerceAtLeast(0.015f))
                                .fillMaxSize()
                                .background(Brush.horizontalGradient(listOf(CinetorRed.copy(alpha = 0.75f), CinetorRed)))
                        )
                    }
                    if (otherFrac > 0f) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(otherFrac / (1f - appFrac).coerceAtLeast(0.01f))
                                .fillMaxSize()
                                .background(Color(0xFF6E6F78).copy(alpha = 0.8f))
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(CinetorRed))
                Spacer(Modifier.width(5.dp))
                Text("Cinedor", style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp), color = TextSecondary)
                Spacer(Modifier.width(12.dp))
                Box(Modifier.size(8.dp).clip(CircleShape).background(Color(0xFF6E6F78)))
                Spacer(Modifier.width(5.dp))
                Text("Other apps", style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp), color = TextSecondary)
                Spacer(Modifier.width(12.dp))
                Box(Modifier.size(8.dp).clip(CircleShape).background(ObsidianSurfaceVariant))
                Spacer(Modifier.width(5.dp))
                Text("Free", style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp), color = TextSecondary)
            }
        }
        Spacer(modifier = Modifier.height(12.dp))

        // Filter tabs: full width, each tab takes an equal share, with a count bubble.
        Row(
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .fillMaxWidth()
                .glassFill(CircleShape, 0.2f)
                .glassRim(CircleShape, 0.7f)
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            listOf("Active" to activeList.size, "Completed" to doneList.size, "Failed" to failedList.size)
                .forEachIndexed { idx, (label, count) ->
                    val sel = filter == idx
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp)
                            .then(if (sel) Modifier.glassAccent(CircleShape) else Modifier.clip(CircleShape))
                            .clickable { filter = idx },
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 13.sp
                            ),
                            color = if (sel) OnAccent else TextPrimary.copy(alpha = 0.85f),
                            maxLines = 1
                        )
                        Spacer(Modifier.width(5.dp))
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (sel) Color.White.copy(alpha = 0.25f) else ObsidianSurfaceVariant)
                                .padding(horizontal = 7.dp, vertical = 1.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "$count",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 11.sp),
                                color = if (sel) OnAccent else TextSecondary
                            )
                        }
                    }
                }
        }
        Spacer(modifier = Modifier.height(10.dp))

        if (shown.isEmpty()) {
            Text(
                text = when (filter) {
                    0 -> "Nothing downloading. Tap Download on any title."
                    1 -> "No completed downloads yet."
                    else -> "No failed downloads."
                },
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
                color = TextSecondary,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 18.dp)
            )
        } else if (filter == 1) {
            FinishedDownloads(doneList, onDelete = { pendingDelete = it })
        } else {
            shown.forEach { entry ->
                DownloadRow(
                    entry = entry,
                    onPlay = { OfflinePlayback.record = entry.record },
                    onDelete = { pendingDelete = entry.record }
                )
            }
        }
    }

    pendingDelete?.let { rec ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete download?") },
            text = { Text("\"${rec.title}\" (${rec.quality}) will be removed from this device.") },
            confirmButton = {
                TextButton(onClick = {
                    DownloadStore.remove(context, rec)
                    pendingDelete = null
                    refreshTick++
                }) { Text("Delete", color = CinetorRed) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("Cancel", color = TextSecondary) }
            },
            containerColor = ObsidianCard
        )
    }

    playing?.let { rec ->
        OfflinePlayback.record = rec
    }
}

/** Total size of finished downloads, for the Settings page. */
fun downloadedBytes(context: Context): Long = folderSize(DownloadStore.downloadDir(context))


/** The downloaded video being played offline; MainActivity shows the full-screen player while set. */
object OfflinePlayback {
    var record by mutableStateOf<DownloadRecord?>(null)
}


/** Measures live download speed (bytes per second) between list refreshes. */
object DownloadSpeedTracker {
    private val last = HashMap<Long, Pair<Long, Long>>() // id -> (bytes, timeMs)
    val speeds = androidx.compose.runtime.mutableStateMapOf<Long, Long>()

    private var lastRun = 0L

    fun update(entries: List<DownloadEntry>) {
        val now = System.currentTimeMillis()
        // Several screens call this; only measure about once a second.
        if (now - lastRun < 700L) return
        lastRun = now
        val running = entries.filter { it.state == DownloadState.RUNNING }
        running.forEach { e ->
            val id = e.record.id
            val prev = last[id]
            if (prev != null) {
                val dt = now - prev.second
                val db = e.downloadedBytes - prev.first
                if (dt >= 300L && db >= 0L) {
                    val instant = db * 1000L / dt
                    val old = speeds[id]
                    // Smooth it so the number doesn't jump around.
                    speeds[id] = if (old == null || old == 0L) instant else (old * 6 + instant * 4) / 10
                }
            }
            last[id] = e.downloadedBytes to now
        }
        val runningIds = running.map { it.record.id }.toSet()
        last.keys.filter { it !in runningIds }.forEach { last.remove(it) }
        speeds.keys.filter { it !in runningIds }.forEach { speeds.remove(it) }
    }
}

internal fun formatEta(seconds: Long): String = when {
    seconds < 60 -> "${seconds}s"
    seconds < 3600 -> "${seconds / 60} min"
    else -> "${seconds / 3600}h ${(seconds % 3600) / 60}m"
}


/** Start-silence of a saved file; older downloads (saved before this was kept) are told apart by their link. */
internal fun offlineSilentMs(context: Context, record: DownloadRecord): Long {
    if (record.silentMs >= 0L) return record.silentMs
    val (url, referer) = CinedorDownloader.sourceOf(context, record.id) ?: return 0L
    return downloadSilentMs(url, referer)
}

/** Server 2 and Server 3 files begin with the site's voice line; others don't. */
internal fun downloadSilentMs(url: String, referer: String, id: String = ""): Long {
    val probe = com.example.data.model.StreamOption(id = id, label = "", quality = "", url = url)
    val r = referer.lowercase()
    return when {
        SilentStart.isServer2(probe) || r.contains("movielinkbd") -> SilentStart.SERVER2_MS
        id == "s3_dl" || r.contains("movienest") || r.contains("xcloud") || r.contains("multicloud") -> SERVER3_SILENT_MS
        else -> 0L
    }
}
