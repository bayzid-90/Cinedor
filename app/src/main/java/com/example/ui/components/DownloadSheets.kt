package com.example.ui.components

import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.CaptionTrack
import com.example.data.model.SeasonInfo
import com.example.data.model.StreamOption
import com.example.ui.theme.AccentBright
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

// ---------------------------------------------------------------------------
// Shared helpers
// ---------------------------------------------------------------------------

/** Name of a link's audio as shown in the sheets ("Original" when the link doesn't say). */
internal fun downloadLangOf(o: StreamOption): String {
    val a = o.audioLanguage.trim()
    val l = a.lowercase()
    return if (a.isBlank() || "orig" in l) "Original" else AudioLangs.canonical(a)
}

/**
 * Some links don't say how big the file is. Ask the server for the first byte only: its answer
 * carries the full size ("Content-Range: bytes 0-0/<size>"), so nothing is downloaded.
 */
internal object FileSizes {
    private val known = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val client by lazy {
        okhttp3.OkHttpClient.Builder()
            .dns(com.example.data.remote.SmartDns)
            .addInterceptor(com.example.data.remote.MultiNet)
            .connectTimeout(6, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(8, java.util.concurrent.TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    fun cached(url: String): Long? = known[url]

    suspend fun of(o: StreamOption): Long? = withContext(Dispatchers.IO) {
        known[o.url]?.let { return@withContext it }
        val u = o.url.lowercase()
        if (!u.startsWith("http") || ".m3u8" in u || ".mpd" in u) return@withContext null
        runCatching {
            val b = okhttp3.Request.Builder().url(o.url).get()
                .header("Range", "bytes=0-0")
                .header("Accept-Encoding", "identity")
            o.headers.forEach { (k, v) -> if (!k.equals("Range", true)) b.header(k, v) }
            if (o.headers.keys.none { it.equals("User-Agent", true) }) {
                b.header("User-Agent", com.example.data.remote.MovieBoxDirectClient.CHROME_USER_AGENT)
            }
            client.newCall(b.build()).execute().use { r ->
                val type = r.header("Content-Type").orEmpty().lowercase()
                if (!r.isSuccessful || "text" in type || "json" in type || "xml" in type) return@use null
                r.header("Content-Range")?.substringAfterLast('/')?.trim()?.toLongOrNull()
                    ?: if (r.code == 200) r.header("Content-Length")?.toLongOrNull() else null
            }
        }.getOrNull()?.takeIf { it > 0 }?.also { known[o.url] = it }
    }
}

/** Subtitle files saved next to a video: "<video name>.<language>.vtt|srt". */
internal object SubtitleSidecars {
    private val client by lazy {
        okhttp3.OkHttpClient.Builder()
            .dns(com.example.data.remote.SmartDns)
            .addInterceptor(com.example.data.remote.MultiNet)
            .build()
    }

    private fun base(videoPath: String): String = videoPath.substringBeforeLast('.')

    fun find(videoPath: String): List<File> {
        val video = File(videoPath)
        val prefix = video.nameWithoutExtension + "."
        return video.parentFile?.listFiles { f ->
            f.name.startsWith(prefix) && (f.name.endsWith(".vtt", true) || f.name.endsWith(".srt", true))
        }?.sortedBy { it.name }.orEmpty()
    }

    /** "English" from "Movie.English.vtt". */
    fun languageOf(videoPath: String, sub: File): String =
        sub.name.removePrefix(File(videoPath).nameWithoutExtension + ".").substringBeforeLast('.')

    fun deleteFor(videoPath: String) {
        find(videoPath).forEach { runCatching { it.delete() } }
    }

    /** Downloads each chosen subtitle next to the video (runs off the main thread). */
    suspend fun save(videoPath: String, captions: List<CaptionTrack>) = withContext(Dispatchers.IO) {
        captions.distinctBy { it.label.ifBlank { it.language }.lowercase() }.forEach { c ->
            runCatching {
                val name = c.label.ifBlank { c.language }.ifBlank { "Subtitle" }
                    .replace(Regex("[^\\p{L}\\p{N} _-]"), "").trim().take(30).ifBlank { "Subtitle" }
                val ext = if (c.url.substringBefore('?').lowercase().endsWith(".srt")) "srt" else "vtt"
                val req = okhttp3.Request.Builder().url(c.url).build()
                client.newCall(req).execute().use { res ->
                    if (!res.isSuccessful) return@use
                    val bytes = res.body?.bytes() ?: return@use
                    if (bytes.isEmpty()) return@use
                    // Some servers send SRT text under a .vtt-less address: look at the first bytes.
                    val head = String(bytes.copyOfRange(0, minOf(bytes.size, 16)))
                    val realExt = if (head.trimStart('﻿').startsWith("WEBVTT")) "vtt" else ext
                    File("${base(videoPath)}.$name.$realExt").writeBytes(bytes)
                }
            }
        }
    }
}

/** Downloads that keep going after the sheet closes (episode batches, subtitles). */
internal object DownloadJobs {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private suspend fun toast(context: Context, text: String) = withContext(Dispatchers.Main) {
        Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
    }

    fun startOne(
        context: Context,
        title: String,
        option: StreamOption,
        posterUrl: String,
        subtitles: List<CaptionTrack>
    ): Boolean {
        val app = context.applicationContext
        val path = enqueueVideoDownloadFile(app, title, option, posterUrl) ?: return false
        DownloadNotifier.ensureRunning(app)
        if (subtitles.isNotEmpty()) scope.launch { SubtitleSidecars.save(path, subtitles) }
        return true
    }

    /**
     * Fetches each episode's links one after another and starts its download in the chosen
     * language and quality (closest quality when that one is missing).
     */
    fun startEpisodes(
        context: Context,
        showTitle: String,
        posterUrl: String,
        episodes: List<Triple<Int, Int, String>>,
        language: String,
        qualityValue: Int,
        subtitleNames: Set<String>,
        known: Map<Pair<Int, Int>, Pair<List<StreamOption>, List<CaptionTrack>>>,
        fetch: suspend (season: Int, episode: Int) -> Pair<List<StreamOption>, List<CaptionTrack>>
    ) {
        val app = context.applicationContext
        scope.launch {
            var ok = 0
            var failed = 0
            for ((s, e, name) in episodes) {
                val got = known[s to e]?.takeIf { it.first.isNotEmpty() }
                    ?: runCatching { fetch(s, e) }.getOrNull()
                    ?: (emptyList<StreamOption>() to emptyList())
                val files = got.first.filter { it.isDownloadable() && !PremiumAccess.isLocked(it) }
                val inLang = files.filter { downloadLangOf(it) == language }.ifEmpty { files }
                val pick = QualityLadder.pick(inLang, qualityValue)
                if (pick == null) { failed++; continue }
                val epTitle = buildString {
                    append(showTitle)
                    append(" S").append(s).append("E").append(e)
                    if (name.isNotBlank()) append(" · ").append(name)
                }
                val subs = got.second.filter { it.label.ifBlank { it.language } in subtitleNames }
                val path = enqueueVideoDownloadFile(app, epTitle, pick, posterUrl)
                if (path == null) { failed++; continue }
                ok++
                if (ok == 1) withContext(Dispatchers.Main) { DownloadNotifier.ensureRunning(app) }
                if (subs.isNotEmpty()) SubtitleSidecars.save(path, subs)
            }
            toast(
                app,
                when {
                    failed == 0 -> "$ok episode${if (ok == 1) "" else "s"} downloading · Me › Downloads"
                    ok == 0 -> "Couldn't find files for these episodes"
                    else -> "$ok downloading, $failed not available"
                }
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Small glass pieces
// ---------------------------------------------------------------------------

@Composable
private fun SheetChip(text: String, selected: Boolean, modifier: Modifier = Modifier, sub: String = "", onClick: () -> Unit) {
    Row(
        modifier = modifier
            .height(34.dp)
            .then(if (selected) Modifier.glassAccent(CircleShape) else Modifier.glassBubble(CircleShape))
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (selected) {
            Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(13.dp))
            Spacer(Modifier.width(5.dp))
        }
        Text(
            text,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold, fontSize = 12.5.sp),
            color = if (selected) Color.White else TextPrimary,
            maxLines = 1
        )
        if (sub.isNotBlank()) {
            Spacer(Modifier.width(6.dp))
            Text(
                sub,
                style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp),
                color = if (selected) Color.White.copy(alpha = 0.82f) else TextSecondary,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun GlassCheck(checked: Boolean) {
    val shape = RoundedCornerShape(8.dp)
    Box(
        Modifier
            .size(20.dp)
            .then(if (checked) Modifier.glassAccent(shape) else Modifier.glassBubble(shape)),
        contentAlignment = Alignment.Center
    ) {
        if (checked) Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
    }
}

@Composable
private fun SheetLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, fontSize = 13.5.sp),
        color = TextPrimary,
        modifier = modifier
    )
}

@Composable
private fun SheetHeader(title: String, subtitle: String, onClose: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold, fontSize = 19.sp),
                color = TextPrimary
            )
            Spacer(Modifier.height(3.dp))
            Text(
                subtitle,
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.5.sp, fontWeight = FontWeight.Medium),
                color = TextSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(10.dp))
        Box(
            Modifier
                .size(34.dp)
                .glassBubble(CircleShape)
                .clickable(onClick = onClose),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Rounded.Close, contentDescription = "Close", tint = TextPrimary, modifier = Modifier.size(18.dp))
        }
    }
}

/** Subtitles: a glass box that opens into a tick list. */
@Composable
private fun SubtitlePicker(names: List<String>, chosen: Set<String>, onToggle: (String) -> Unit) {
    if (names.isEmpty()) return
    var open by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(16.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .glassBubble(shape)
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .clickable { open = !open }
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("Subtitles", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, fontSize = 13.5.sp), color = TextPrimary)
                Spacer(Modifier.height(2.dp))
                Text(
                    "${names.size} language${if (names.size == 1) "" else "s"} · " +
                        if (chosen.isEmpty()) "none selected" else chosen.joinToString(", "),
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
                    color = AccentBright,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                if (open) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                contentDescription = null,
                tint = TextSecondary,
                modifier = Modifier.size(21.dp)
            )
        }
        AnimatedVisibility(open) {
            Column(Modifier.padding(start = 10.dp, end = 10.dp, bottom = 10.dp)) {
                names.forEach { n ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onToggle(n) }
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        GlassCheck(n in chosen)
                        Spacer(Modifier.width(14.dp))
                        Text(n, style = MaterialTheme.typography.bodyLarge.copy(fontSize = 13.sp), color = TextPrimary)
                    }
                }
            }
        }
    }
}

@Composable
private fun LocationRow() {
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .glassBubble(shape)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Rounded.Folder, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(17.dp))
        Spacer(Modifier.width(10.dp))
        Text(
            "Internal storage (app)",
            style = MaterialTheme.typography.bodyLarge.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
            color = TextPrimary,
            modifier = Modifier.weight(1f)
        )
        Text("Me › Downloads", style = MaterialTheme.typography.labelLarge.copy(fontSize = 11.5.sp), color = AccentBright)
    }
}

@Composable
private fun BigDownloadButton(text: String, enabled: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = CircleShape
    Row(
        modifier = modifier
            .height(46.dp)
            .then(if (enabled) Modifier.shadow(18.dp, shape, ambientColor = AccentBright, spotColor = AccentBright).glassAccent(shape) else Modifier.glassBubble(shape))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 18.dp)
            .testTag("download_start_button"),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Rounded.Download, contentDescription = null, tint = if (enabled) Color.White else TextMuted, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(
            text,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold, fontSize = 14.sp),
            color = if (enabled) Color.White else TextMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun AskNotificationPermission() {
    val context = LocalContext.current
    val launcher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            runCatching { launcher.launch(android.Manifest.permission.POST_NOTIFICATIONS) }
        }
    }
}

private val SheetShape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)

private fun Modifier.sheetGlass(shape: Shape): Modifier = this.glassFill(shape, 0.40f).glassRim(shape)

// ---------------------------------------------------------------------------
// Movie: Download sheet
// ---------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MovieDownloadSheet(
    title: String,
    streams: List<StreamOption>,
    captions: List<CaptionTrack>,
    posterUrl: String,
    onDismiss: () -> Unit
) {
    AskNotificationPermission()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color.Transparent,
        shape = SheetShape,
        dragHandle = null
    ) {
        MovieDownloadBody(title, streams, captions, posterUrl, onDismiss)
    }
}

/**
 * Download ONE episode (the download button on an episode card). Its links are fetched fresh so
 * both servers' files (Server 2's 480p / 720p / 1080p too) are listed; links already loaded for
 * the playing episode show right away meanwhile.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SingleEpisodeDownloadSheet(
    title: String,
    posterUrl: String,
    season: Int,
    episode: Int,
    episodeName: String,
    known: Pair<List<StreamOption>, List<CaptionTrack>>?,
    fetch: suspend (season: Int, episode: Int) -> Pair<List<StreamOption>, List<CaptionTrack>>,
    onDismiss: () -> Unit
) {
    AskNotificationPermission()
    var got by remember(season, episode) { mutableStateOf(known ?: (emptyList<StreamOption>() to emptyList())) }
    var loading by remember(season, episode) { mutableStateOf(true) }
    androidx.compose.runtime.LaunchedEffect(season, episode) {
        val fresh = runCatching { fetch(season, episode) }.getOrNull()
        if (fresh != null) got = (got.first + fresh.first).distinctBy { it.url } to (got.second + fresh.second).distinctBy { it.url }
        loading = false
    }
    val name = buildString {
        append(title)
        append(" · ")
        append(if (season > 0) "S$season E$episode" else "E$episode")
        if (episodeName.isNotBlank() && !episodeName.equals("Episode $episode", true)) append(" ").append(episodeName)
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color.Transparent,
        shape = SheetShape,
        dragHandle = null
    ) {
        MovieDownloadBody(name, got.first, got.second, posterUrl, onDismiss, loading = loading)
    }
}

/** "Cinedor Download Server 1 · 4 files" heading of one server's list. */
@Composable
private fun ServerHeader(text: String, count: Int, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(width = 4.dp, height = 18.dp).clip(RoundedCornerShape(2.dp)).glassAccent(RoundedCornerShape(2.dp)))
        Spacer(Modifier.width(9.dp))
        Text(
            text,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold, fontSize = 15.5.sp),
            color = TextPrimary,
            modifier = Modifier.weight(1f)
        )
        Text(
            if (count == 1) "1 file" else "$count files",
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
            color = TextSecondary,
            modifier = Modifier.glassFill(CircleShape, 0.2f).padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MovieDownloadBody(
    title: String,
    streams: List<StreamOption>,
    captions: List<CaptionTrack>,
    posterUrl: String,
    onDismiss: () -> Unit,
    loading: Boolean = false
) {
    val context = LocalContext.current
    val files = remember(streams) { streams.filter { it.isDownloadable() } }
    // Two sections: Server 1 (MovieBox, one copy per language) and Server 2 (MovieLinkBD: 480p,
    // 720p, 1080p, 4K, Best Quality). The language chips only choose among Server 1's copies;
    // Server 2's files are always all listed, so none of its qualities get hidden.
    val s1Files = remember(files) { files.filter { QualityLadder.serverOf(it) != 2 } }
    val s2Files = remember(files) { files.filter { QualityLadder.serverOf(it) == 2 } }
    val languages = remember(s1Files) { AudioLangs.sorted(s1Files.map { downloadLangOf(it) }.distinct()) { it } }
    var lang by remember(languages) { mutableStateOf(languages.firstOrNull().orEmpty()) }
    val rows1 = remember(s1Files, lang) { QualityLadder.choices(s1Files.filter { downloadLangOf(it) == lang }.ifEmpty { s1Files }).distinctBy { it.title } }
    val rows2 = remember(s2Files) { QualityLadder.choices(s2Files).distinctBy { it.title } }
    val rows = remember(rows1, rows2) { rows1 + rows2 }
    var picked by remember(rows1, rows2) { mutableStateOf(rows.firstOrNull()?.stream) }
    val subNames = remember(captions) { captions.map { it.label.ifBlank { it.language } }.filter { it.isNotBlank() }.distinct() }
    var subs by remember { mutableStateOf(setOf<String>()) }
    // Sizes the links don't carry are asked from the server (only the first byte is fetched).
    val probed = remember { androidx.compose.runtime.mutableStateMapOf<String, String>() }
    androidx.compose.runtime.LaunchedEffect(rows) {
        rows.map { it.stream }.filter { prettySize(it.sizeText).isBlank() && it.url !in probed }.forEach { o ->
            launch { FileSizes.of(o)?.let { probed[o.url] = prettySize(it.toString()) } }
        }
    }
    fun sizeOf(o: StreamOption): String = prettySize(o.sizeText).ifBlank { probed[o.url].orEmpty() }

    @Composable
    fun DownloadRow(ch: QualityLadder.Choice) {
        val sel = picked?.url == ch.stream.url
        val shape = RoundedCornerShape(16.dp)
        val size = sizeOf(ch.stream)
        Row(
            Modifier
                .fillMaxWidth()
                .glassBubble(shape)
                .then(if (sel) Modifier.border(1.6.dp, AccentBright.copy(alpha = 0.9f), shape) else Modifier)
                .clickable { picked = ch.stream }
                .padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                ch.title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold, fontSize = 13.sp),
                color = if (sel) Color.White else TextPrimary,
                modifier = Modifier
                    .then(if (sel) Modifier.glassAccent(RoundedCornerShape(12.dp)) else Modifier.glassFill(RoundedCornerShape(12.dp), 0.2f))
                    .padding(horizontal = 9.dp, vertical = 5.dp)
            )
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    if (ch.step == null && "best" in ch.title.lowercase()) "Cinedor Best Quality" else "Cinedor ${ch.title}",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, fontSize = 14.sp),
                    color = TextPrimary
                )
                Text(
                    listOf(
                        ch.stream.format.ifBlank { "mp4" }.uppercase(),
                        if (QualityLadder.serverOf(ch.stream) == 2) ch.stream.audioLanguage else "",
                        if (PremiumAccess.isLocked(ch.stream)) "Premium" else ""
                    ).filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
                    color = TextSecondary
                )
            }
            if (size.isNotBlank()) Text(
                size,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold, fontSize = 13.sp),
                color = TextPrimary
            )
            if (sel) {
                Spacer(Modifier.width(10.dp))
                Box(Modifier.size(20.dp).glassAccent(CircleShape), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(13.dp))
                }
            }
        }
    }

    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(max = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.9f).dp)
            .sheetGlass(SheetShape)
            .navigationBarsPadding()
    ) {
        Box(
            Modifier
                .align(Alignment.CenterHorizontally)
                .padding(top = 10.dp, bottom = 12.dp)
                .size(44.dp, 5.dp)
                .clip(CircleShape)
                .glassBubble(CircleShape)
        )
        LazyColumn(
            Modifier
                .weight(1f, fill = false)
                .fillMaxWidth(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 18.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(11.dp)
        ) {
            item { SheetHeader("Download", title, onDismiss) }
            if (loading) item {
                Row(
                    Modifier.fillMaxWidth().glassFill(RoundedCornerShape(14.dp), 0.18f).padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    androidx.compose.material3.CircularProgressIndicator(Modifier.size(16.dp), color = AccentBright, strokeWidth = 2.dp)
                    Spacer(Modifier.width(10.dp))
                    Text("Finding files on both servers…", style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp), color = TextSecondary)
                }
            }
            if (files.isEmpty() && loading) {
                // Wait: the spinner above is enough.
            } else if (files.isEmpty()) {
                item {
                    Text(
                        if (streams.isEmpty()) "No video files yet. Wait for the video to load, then try again."
                        else "This video can only be streamed, it has no file to save.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .glassBubble(RoundedCornerShape(16.dp))
                            .padding(18.dp)
                    )
                }
            } else {
                if (subNames.isNotEmpty()) item {
                    SubtitlePicker(subNames, subs) { n -> subs = if (n in subs) subs - n else subs + n }
                }
                if (rows1.isNotEmpty()) {
                    item { ServerHeader("Cinedor Download Server 1", rows1.size) }
                    if (rows1.isNotEmpty() && (languages.size > 1 || languages.firstOrNull() != "Original")) item {
                        Column {
                            SheetLabel("Language", Modifier.padding(bottom = 10.dp))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                languages.forEach { l -> SheetChip(l, l == lang) { lang = l } }
                            }
                        }
                    }
                    items(rows1, key = { "s1_${it.step?.value}_${it.variant}_${it.stream.url}" }) { ch -> DownloadRow(ch) }
                }
                if (rows2.isNotEmpty()) {
                    item { ServerHeader("Cinedor Download Server 2", rows2.size, Modifier.padding(top = 6.dp)) }
                    items(rows2, key = { "s2_${it.step?.value}_${it.variant}_${it.stream.url}" }) { ch -> DownloadRow(ch) }
                }
                item { LocationRow() }
            }
        }
        val p = picked
        BigDownloadButton(
            text = if (p == null) "Download" else buildString {
                append("Download Cinedor ")
                append(QualityLadder.stepFor(QualityLadder.valueOf(p))?.label ?: p.quality.ifBlank { "Video" })
                sizeOf(p).takeIf { it.isNotBlank() }?.let { append(" · ").append(it) }
            },
            enabled = p != null,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 12.dp)
        ) {
            val opt = p ?: return@BigDownloadButton
            if (PremiumAccess.isLocked(opt)) { PremiumAccess.ask(context); return@BigDownloadButton }
            val chosen = captions.filter { it.label.ifBlank { it.language } in subs }
            if (DownloadJobs.startOne(context, title, opt, posterUrl, chosen)) {
                Toast.makeText(context, "Downloading · open Me › Downloads", Toast.LENGTH_SHORT).show()
                onDismiss()
            } else {
                Toast.makeText(context, "Couldn't start download", Toast.LENGTH_SHORT).show()
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Series: Download Episodes sheet
// ---------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EpisodeDownloadSheet(
    title: String,
    posterUrl: String,
    seasons: List<SeasonInfo>,
    currentSeason: Int,
    currentEpisode: Int,
    streams: List<StreamOption>,
    captions: List<CaptionTrack>,
    fetch: suspend (season: Int, episode: Int) -> Pair<List<StreamOption>, List<CaptionTrack>>,
    onDismiss: () -> Unit
) {
    AskNotificationPermission()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color.Transparent,
        shape = SheetShape,
        dragHandle = null
    ) {
        EpisodeDownloadBody(title, posterUrl, seasons, currentSeason, currentEpisode, streams, captions, fetch, onDismiss)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EpisodeDownloadBody(
    title: String,
    posterUrl: String,
    seasons: List<SeasonInfo>,
    currentSeason: Int,
    currentEpisode: Int,
    streams: List<StreamOption>,
    captions: List<CaptionTrack>,
    fetch: suspend (season: Int, episode: Int) -> Pair<List<StreamOption>, List<CaptionTrack>>,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val list = remember(seasons) { seasons.filter { it.episodes.isNotEmpty() }.sortedBy { it.seasonNumber } }
    var shownSeason by remember { mutableStateOf(list.firstOrNull { it.seasonNumber == currentSeason }?.seasonNumber ?: list.firstOrNull()?.seasonNumber ?: 1) }
    var chosen by remember { mutableStateOf(setOf(currentSeason to currentEpisode)) }
    val files = remember(streams) { streams.filter { it.isDownloadable() } }
    val languages = remember(files) { AudioLangs.sorted(files.map { downloadLangOf(it) }.distinct().ifEmpty { listOf("Original") }) { it } }
    var lang by remember(languages) { mutableStateOf(languages.first()) }
    val qualitySteps = remember(files, lang) {
        val pool = files.filter { downloadLangOf(it) == lang }.ifEmpty { files }
        QualityLadder.steps.filter { s -> pool.any { QualityLadder.stepFor(QualityLadder.valueOf(it))?.value == s.value } }
            .ifEmpty { QualityLadder.steps.filter { it.value in setOf(1080, 720, 480) } }
    }
    var quality by remember(qualitySteps) { mutableStateOf(qualitySteps.first().value) }
    val subNames = remember(captions) { captions.map { it.label.ifBlank { it.language } }.filter { it.isNotBlank() }.distinct() }
    var subs by remember { mutableStateOf(setOf<String>()) }
    val total = list.sumOf { it.episodes.size }
    val season = list.firstOrNull { it.seasonNumber == shownSeason }
    val seasonKeys = season?.episodes?.map { it.season to it.episode }.orEmpty()
    val allInSeason = seasonKeys.isNotEmpty() && chosen.containsAll(seasonKeys)
    val qualityLabel = QualityLadder.steps.firstOrNull { it.value == quality }?.label.orEmpty()

    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(max = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.92f).dp)
            .sheetGlass(SheetShape)
            .navigationBarsPadding()
    ) {
        Box(
            Modifier
                .align(Alignment.CenterHorizontally)
                .padding(top = 10.dp, bottom = 12.dp)
                .size(44.dp, 5.dp)
                .clip(CircleShape)
                .glassBubble(CircleShape)
        )
        LazyColumn(
            Modifier
                .weight(1f, fill = false)
                .fillMaxWidth(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(11.dp)
        ) {
            item {
                Box(Modifier.padding(horizontal = 18.dp)) {
                    SheetHeader("Download Episodes", "$title · ${chosen.size}/$total selected · $qualityLabel", onDismiss)
                }
            }
            // Seasons, each with how many of its episodes are ticked.
            if (list.size > 1) item {
                LazyRow(
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 18.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(list, key = { it.seasonNumber }) { se ->
                        val n = se.episodes.count { (it.season to it.episode) in chosen }
                        SheetChip(
                            se.title.ifBlank { "Season ${se.seasonNumber}" },
                            se.seasonNumber == shownSeason,
                            sub = "($n/${se.episodes.size})"
                        ) { shownSeason = se.seasonNumber }
                    }
                }
            }
            item {
                Row(
                    Modifier.padding(horizontal = 18.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SheetChip("All S$shownSeason (${seasonKeys.size})", allInSeason) {
                        chosen = if (allInSeason) chosen - seasonKeys.toSet() else chosen + seasonKeys
                    }
                    if (list.size > 1) SheetChip("Every season", chosen.size == total && total > 0) {
                        chosen = list.flatMap { s -> s.episodes.map { it.season to it.episode } }.toSet()
                    }
                    SheetChip("Clear", false) { chosen = emptySet() }
                }
            }
            if (languages.size > 1 || languages.first() != "Original") item {
                Column(Modifier.padding(horizontal = 18.dp)) {
                    SheetLabel("Language", Modifier.padding(bottom = 10.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        languages.forEach { l -> SheetChip(l, l == lang) { lang = l } }
                    }
                }
            }
            if (subNames.isNotEmpty()) item {
                Box(Modifier.padding(horizontal = 18.dp)) {
                    SubtitlePicker(subNames, subs) { n -> subs = if (n in subs) subs - n else subs + n }
                }
            }
            item {
                Column(Modifier.padding(horizontal = 18.dp)) {
                    SheetLabel("Quality", Modifier.padding(bottom = 10.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        qualitySteps.forEach { s -> SheetChip(s.label, s.value == quality) { quality = s.value } }
                    }
                }
            }
            // The shown season's episodes as a tick list.
            if (season != null) item {
                val shape = RoundedCornerShape(16.dp)
                Column(
                    Modifier
                        .padding(horizontal = 18.dp)
                        .fillMaxWidth()
                        .glassFill(shape, 0.18f)
                        .glassRim(shape, 0.7f)
                        .padding(6.dp)
                ) {
                    season.episodes.sortedBy { it.episode }.forEach { ep ->
                        val key = ep.season to ep.episode
                        val on = key in chosen
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(vertical = 2.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .then(if (on) Modifier.glassBubble(RoundedCornerShape(16.dp)) else Modifier)
                                .clickable { chosen = if (on) chosen - key else chosen + key }
                                .heightIn(min = 38.dp)
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                                .testTag("dl_ep_${ep.season}_${ep.episode}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            GlassCheck(on)
                            Spacer(Modifier.width(14.dp))
                            Text(
                                buildString {
                                    append("E").append(ep.episode)
                                    if (ep.title.isNotBlank() && !ep.title.equals("Episode ${ep.episode}", true)) append(" · ").append(ep.title)
                                },
                                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (ep.season == currentSeason && ep.episode == currentEpisode) Text(
                                "Now",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = AccentBright
                            )
                        }
                    }
                }
            }
            item { Box(Modifier.padding(horizontal = 18.dp)) { LocationRow() } }
        }
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Cancel",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
                color = TextSecondary,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(onClick = onDismiss)
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            )
            Spacer(Modifier.width(10.dp))
            BigDownloadButton(
                text = if (chosen.isEmpty()) "Pick episodes" else "Download ${chosen.size} episode${if (chosen.size == 1) "" else "s"}",
                enabled = chosen.isNotEmpty(),
                modifier = Modifier.weight(1f)
            ) {
                val names = list.flatMap { it.episodes }.associate { (it.season to it.episode) to it.title }
                val order = chosen.sortedWith(compareBy({ it.first }, { it.second }))
                    .map { Triple(it.first, it.second, names[it].orEmpty().takeUnless { t -> t.equals("Episode ${it.second}", true) }.orEmpty()) }
                DownloadJobs.startEpisodes(
                    context = context,
                    showTitle = title,
                    posterUrl = posterUrl,
                    episodes = order,
                    language = lang,
                    qualityValue = quality,
                    subtitleNames = subs,
                    known = mapOf((currentSeason to currentEpisode) to (streams to captions)),
                    fetch = fetch
                )
                Toast.makeText(context, "Getting ${order.size} episode${if (order.size == 1) "" else "s"} ready…", Toast.LENGTH_SHORT).show()
                onDismiss()
            }
        }
    }
}
