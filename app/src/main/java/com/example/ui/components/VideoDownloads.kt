package com.example.ui.components

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import com.example.i18n.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Stream
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import com.example.i18n.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.StreamOption
import com.example.ui.theme.CinetorRed
import com.example.ui.theme.CinetorRedSoft
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceVariant
import com.example.ui.theme.OnAccent
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

/** HLS / DASH playlists are segment manifests, not single files, so they can't be saved directly. */
internal fun StreamOption.isDownloadable(): Boolean = com.example.data.remote.QualityPlan.isFile(this)

private fun safeFileName(raw: String): String =
    raw.replace(Regex("[\\\\/:*?\"<>|\\n\\r\\t]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()
        .take(110)
        .ifBlank { "Cinedor video" }

private fun guessExtension(option: StreamOption): String {
    val path = option.url.substringBefore('?').lowercase()
    return when {
        path.endsWith(".mkv") -> "mkv"
        path.endsWith(".webm") -> "webm"
        path.endsWith(".mov") -> "mov"
        option.format.lowercase().contains("mkv") -> "mkv"
        option.format.equals("webm", true) -> "webm"
        option.format.equals("mov", true) -> "mov"
        else -> "mp4"
    }
}

/**
 * Queues [option] with the system DownloadManager (progress in the notification shade,
 * survives app close). The file lives inside the app and is listed in Me / My List > Downloads.
 */
internal fun enqueueVideoDownload(
    context: Context,
    title: String,
    option: StreamOption,
    posterUrl: String = ""
): Boolean = enqueueVideoDownloadFile(context, title, option, posterUrl) != null

/** Same as [enqueueVideoDownload] but gives back the file path (null when it couldn't start). */
internal fun enqueueVideoDownloadFile(
    context: Context,
    title: String,
    option: StreamOption,
    posterUrl: String = "",
    spares: List<StreamOption> = emptyList()
): String? = enqueueVideoDownloadRecord(context, title, option, posterUrl, spares)?.filePath

/** Same as [enqueueVideoDownload] but gives back the saved record (to follow its progress and play it). */
internal fun enqueueVideoDownloadRecord(
    context: Context,
    title: String,
    link: StreamOption,
    posterUrl: String = "",
    /** Other links to the same quality, used when [link] doesn't work. */
    spares: List<StreamOption> = emptyList()
): DownloadRecord? {
    if (!com.example.ui.account.MyControls.on("download")) {
        android.os.Handler(android.os.Looper.getMainLooper()).post { com.example.i18n.Toast.makeText(context, "Downloads are off for you", com.example.i18n.Toast.LENGTH_LONG).show() }
        return null
    }
    val option = link.copy(url = com.example.data.remote.FilePart.whole(link.url))
    return runCatching {
        val quality = option.quality.ifBlank { option.label }.ifBlank { "HD" }
        val fileName = "${safeFileName("$title [$quality]")}_${System.currentTimeMillis() % 100000}.${guessExtension(option)}"
        val dir = DownloadStore.downloadDir(context) ?: return null
        val file = java.io.File(dir, fileName)
        fun headersOf(o: StreamOption) = o.headers.filter { (k, v) -> k.isNotBlank() && v.isNotBlank() }
        // Cinedor's own downloader: 4 parallel parts, pause / resume, single notification.
        val id = CinedorDownloader.create(context, option.url, headersOf(option), file.absolutePath, spares.map { it.url to headersOf(it) })
        val record = DownloadRecord(
            id = id,
            title = title,
            quality = quality,
            posterUrl = posterUrl,
            filePath = java.io.File(dir, fileName).absolutePath,
            createdAt = System.currentTimeMillis()
        )
        DownloadStore.add(context, record)
        record
    }.getOrNull()
}

/**
 * Bottom sheet listing every available quality. Tapping a downloadable one starts the download.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadQualitySheet(
    title: String,
    streams: List<StreamOption>,
    onDismiss: () -> Unit,
    posterUrl: String = ""
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val notifPermission = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            runCatching { notifPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS) }
        }
    }
    val sheetShape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
        shape = sheetShape,
        dragHandle = null
    ) {
        DownloadSheetBody(title, streams, posterUrl, sheetShape)
    }
}

/** The sheet's content (separate so it can also be drawn on its own). */
@Composable
internal fun DownloadSheetBody(
    title: String,
    streams: List<StreamOption>,
    posterUrl: String,
    sheetShape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)
) {
    val context = LocalContext.current
    val started = remember { mutableStateListOf<String>() }
    // Solid glass sheet: near-opaque frosted fill, glossy top sheen and a bright rim.
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .glassFill(sheetShape, 0.36f)
            .glassRim(sheetShape)
            .navigationBarsPadding()
            .padding(horizontal = 16.dp)
            .padding(bottom = 16.dp)
    ) {
        Box(
            Modifier
                .align(Alignment.CenterHorizontally)
                .padding(top = 10.dp, bottom = 14.dp)
                .size(44.dp, 5.dp)
                .clip(CircleShape)
                .background(TextMuted.copy(alpha = 0.55f))
        )
        // Header: poster, small caption, the title and where the file goes.
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(width = 56.dp, height = 80.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(ObsidianSurfaceVariant)
                    .glassRim(RoundedCornerShape(14.dp))
            ) {
                if (posterUrl.isNotBlank()) {
                    coil.compose.AsyncImage(
                        model = posterUrl,
                        contentDescription = null,
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        modifier = Modifier.fillMaxWidth().height(80.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "OFFLINE DOWNLOAD",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Black, fontSize = 10.5.sp, letterSpacing = 1.4.sp),
                    color = CinetorRed
                )
                Spacer(modifier = Modifier.height(3.dp))
                androidx.compose.material3.Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold, fontSize = 19.sp, lineHeight = 23.sp),
                    color = TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.DownloadDone, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(13.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Saved in the app · Me › Downloads",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp),
                        color = TextSecondary,
                        maxLines = 1
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(16.dp))

        if (streams.isEmpty()) {
            Text(
                text = "No video sources yet. Wait for the stream to load, then try again.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                modifier = Modifier
                    .fillMaxWidth()
                    .glassBubble(RoundedCornerShape(20.dp))
                    .padding(16.dp)
            )
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                // Only the qualities this video really has are listed.
                val dlStreams = com.example.data.remote.QualityPlan.toSave(streams.filter { it.isDownloadable() })
                // One row per quality AND server (Server 1 and Server 2 files are both listed).
                val rows: List<Pair<Int?, StreamOption>> = if (dlStreams.isNotEmpty()) {
                    QualityLadder.choices(dlStreams) { it.saveRank }.map { it.step?.value to it.stream }
                } else {
                    streams.map { null to it }
                }
                items(rows, key = { "${it.first ?: 0}_${it.second.url}" }) { (stepValue, opt) ->
                    val step = stepValue?.let { v -> QualityLadder.steps.firstOrNull { it.value == v } }
                    val actualLabel = QualityLadder.stepFor(QualityLadder.valueOf(opt))?.label
                        ?: opt.quality.ifBlank { opt.label }
                    val exact = step == null || QualityLadder.stepFor(QualityLadder.valueOf(opt))?.value == step.value
                    val downloadable = opt.isDownloadable()
                    val isStarted = opt.url in started
                    val qualityName = (step?.label?.let { l -> QualityLadder.variantOf(opt).let { v -> if (v.isNotBlank()) "$l $v" else l } })
                        ?: opt.quality.ifBlank { opt.label }.ifBlank { "Auto" }
                    val size = prettySize(opt.sizeText)
                    val server = QualityLadder.serverOf(opt)?.let { com.example.data.remote.TitleVersions.displayName(it) }
                        ?: opt.label.split("•").map { it.trim() }.lastOrNull { it.isNotBlank() && it != opt.quality }.orEmpty()
                    val sub = if (!exact) "Not available · downloads $actualLabel" else buildList {
                        if (server.isNotBlank()) add(server)
                        if (opt.audioLanguage.isNotBlank()) add(AudioLangs.canonical(opt.audioLanguage))
                        if (opt.format.isNotBlank()) add(opt.format.uppercase())
                        if (!downloadable) add(if (opt.downloadPage.isNotBlank()) "save via the site's page" else "streaming only")
                    }.joinToString(" • ")
                    val rowShape = RoundedCornerShape(22.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .glassBubble(rowShape)
                            .then(if (isStarted) Modifier.border(1.5.dp, CinetorRed.copy(alpha = 0.7f), rowShape) else Modifier)
                            .clickable(enabled = (downloadable && !isStarted) || opt.downloadPage.isNotBlank()) {
                                // Server 3: the site's download page opens inside the app; its file is saved here.
                                if (!downloadable && opt.downloadPage.isNotBlank()) {
                                    SiteDownloads.open = SiteFile(title, qualityName, opt.downloadPage, posterUrl)
                                    return@clickable
                                }
                                if (PremiumAccess.isLocked(opt)) { PremiumAccess.ask(context); return@clickable }
                                if (enqueueVideoDownload(context, title, opt, posterUrl)) {
                                    started.add(opt.url)
                                    DownloadNotifier.ensureRunning(context)
                                    Toast.makeText(
                                        context,
                                        "Downloading ${opt.quality.ifBlank { opt.label }} • open Me › Downloads",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                } else {
                                    Toast.makeText(context, "Couldn't start download", Toast.LENGTH_SHORT).show()
                                }
                            }
                            .padding(start = 16.dp, end = 10.dp, top = 12.dp, bottom = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = qualityName,
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold, fontSize = 18.sp),
                                    color = if (downloadable && exact) TextPrimary else TextMuted
                                )
                                if (size.isNotBlank()) {
                                    Text(
                                        text = "  •  $size",
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, fontSize = 16.sp),
                                        color = if (downloadable && exact) TextPrimary.copy(alpha = 0.85f) else TextMuted
                                    )
                                }
                                if (step != null) {
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        step.badge,
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Black, fontSize = 9.sp),
                                        color = OnAccent,
                                        modifier = Modifier
                                            .then(if (exact) Modifier.glassAccent(RoundedCornerShape(6.dp)) else Modifier.clip(RoundedCornerShape(6.dp)).background(ObsidianBorder))
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            if (sub.isNotBlank()) {
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = sub,
                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                                    color = TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        if (downloadable) {
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .then(if (isStarted) Modifier.glassBubble(CircleShape) else Modifier.glassAccent(CircleShape)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (isStarted) Icons.Rounded.DownloadDone else Icons.Rounded.Download,
                                    contentDescription = "Download ${opt.quality}",
                                    tint = if (isStarted) CinetorRed else OnAccent,
                                    modifier = Modifier.size(23.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** "802 MB" / "1.3 GB" from a byte count; text that is already readable is kept. */
internal fun prettySize(raw: String): String {
    val t = raw.trim()
    val bytes = t.toLongOrNull() ?: return t
    if (bytes <= 0) return ""
    val mb = bytes / 1_048_576.0
    return if (mb >= 1024) String.format(java.util.Locale.US, "%.1f GB", mb / 1024) else "${mb.toInt()} MB"
}
