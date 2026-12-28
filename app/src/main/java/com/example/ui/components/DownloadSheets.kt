package com.example.ui.components

import android.content.Context
import com.example.i18n.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.defaultMinSize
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
import com.example.i18n.Text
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
import androidx.compose.ui.graphics.lerp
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

/** The picked subtitles plus English (when the title has one), so offline viewing always has English. */
internal fun withEnglish(all: List<CaptionTrack>, chosen: List<CaptionTrack>): List<CaptionTrack> {
    fun isEn(c: CaptionTrack): Boolean {
        val n = (c.label + " " + c.language).lowercase()
        return "english" in n || c.language.lowercase().let { it == "en" || it.startsWith("en-") || it.startsWith("en_") }
    }
    if (chosen.any(::isEn)) return chosen
    val en = all.firstOrNull(::isEn) ?: return chosen
    return chosen + en
}

/** Downloads that keep going after the sheet closes (episode batches, subtitles). */
/** "Full season" / "Episode 41-48": what a file with many episodes holds. */
internal fun seasonFileName(o: StreamOption): String = Regex("^(Full season|Episode [\\d-]+)").find(o.label)?.value ?: "Full season"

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
        // One file with the whole season: named after the season, not the episode it was opened from.
        val name = if (com.example.data.remote.FilePart.of(option.url) == null) title
            else title.replace(Regex("(?i)[\\s•·-]*(S\\d+)\\s*E\\d+.*$"), " $1") + " · " + seasonFileName(option)
        val path = enqueueVideoDownloadFile(app, name, option, posterUrl) ?: return false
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
        want: LinkLists.Like,
        /** Its name, for saying which episodes don't have it. */
        language: String,
        subtitleNames: Set<String>,
        known: Map<Pair<Int, Int>, Pair<List<StreamOption>, List<CaptionTrack>>>,
        fetch: suspend (season: Int, episode: Int) -> Pair<List<StreamOption>, List<CaptionTrack>>,
        more: suspend (season: Int, episode: Int) -> List<StreamOption> = { _, _ -> emptyList() }
    ) {
        val app = context.applicationContext
        scope.launch {
            var ok = 0
            var failed = 0
            val notInLanguage = ArrayList<String>()
            val seasonFiles = HashSet<String>()
            for ((s, e, name) in episodes) {
                val got = known[s to e]?.takeIf { it.first.isNotEmpty() }
                    ?: runCatching { fetch(s, e) }.getOrNull()
                    ?: (emptyList<StreamOption>() to emptyList())
                fun ready(l: List<StreamOption>) = com.example.data.remote.QualityPlan.toSave(l).filter { it.isDownloadable() && !PremiumAccess.isLocked(it) }
                var files = ready(got.first)
                // The title's other copies are only asked when the picked server's file isn't here.
                if (!LinkLists.hasSame(files, want)) files = LinkLists.merge(files, ready(runCatching { more(s, e) }.getOrDefault(emptyList())))
                val pick = LinkLists.pick(files, want)
                if (pick == null) {
                    // Never another language in its place.
                    if (files.isEmpty()) failed++ else notInLanguage.add("E$e")
                    continue
                }
                // The whole season is one file: saved once, however many of its episodes were ticked.
                val season = com.example.data.remote.FilePart.of(pick.url) != null
                if (season && !seasonFiles.add(com.example.data.remote.FilePart.whole(pick.url))) { ok++; continue }
                val epTitle = if (season) "$showTitle S$s · ${seasonFileName(pick)}" else buildString {
                    append(showTitle)
                    append(" S").append(s).append("E").append(e)
                    if (name.isNotBlank()) append(" · ").append(name)
                }
                val subs = withEnglish(got.second, got.second.filter { it.label.ifBlank { it.language } in subtitleNames })
                val path = enqueueVideoDownloadFile(app, epTitle, pick, posterUrl)
                if (path == null) { failed++; continue }
                ok++
                if (ok == 1) withContext(Dispatchers.Main) { DownloadNotifier.ensureRunning(app) }
                if (subs.isNotEmpty()) SubtitleSidecars.save(path, subs)
            }
            toast(
                app,
                when {
                    notInLanguage.isNotEmpty() && language.isNotBlank() ->
                        (if (ok > 0) "$ok downloading · " else "") + "No $language for ${notInLanguage.take(4).joinToString(", ")}${if (notInLanguage.size > 4) "…" else ""}"
                    failed + notInLanguage.size == 0 -> "$ok episode${if (ok == 1) "" else "s"} downloading · Me › Downloads"
                    ok == 0 -> "Couldn't find files for these episodes"
                    else -> "$ok downloading, ${failed + notInLanguage.size} not available"
                }
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Small glass pieces
// ---------------------------------------------------------------------------

// Solid sheet in the app's own theme colours: the chosen things take the theme's accent.
private val Pal get() = com.example.ui.theme.ThemeState.current
private val DlBg: Color get() = Pal.surface.copy(alpha = 0.90f)
private val DlCard: Color get() = Color.White.copy(alpha = 0.06f)
private val DlLine: Color get() = Pal.border
private val DlEdge: Color get() = lerp(Pal.border, Pal.textMuted, 0.45f)
private val DlBadge: Color get() = Pal.surfaceVariant
private val DlMuted: Color get() = Pal.textSecondary
private val DlPale: Color get() = AccentBright

@Composable
private fun SheetChip(text: String, selected: Boolean, modifier: Modifier = Modifier, sub: String = "", onClick: () -> Unit) {
    Row(
        modifier = modifier
            .height(44.dp)
            .clip(CircleShape)
            .then(if (selected) Modifier.glassAccent(CircleShape) else Modifier.background(Color.Transparent))
            .border(1.2.dp, if (selected) AccentBright else DlEdge, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 17.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, fontSize = 15.sp),
            color = if (selected) Color.White else TextPrimary,
            maxLines = 1
        )
        if (sub.isNotBlank()) {
            Spacer(Modifier.width(6.dp))
            Text(
                sub,
                style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp),
                color = if (selected) Color.White.copy(alpha = 0.8f) else DlMuted,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun GlassCheck(checked: Boolean) {
    val shape = RoundedCornerShape(6.dp)
    Box(
        Modifier
            .size(20.dp)
            .clip(shape)
            .then(if (checked) Modifier.glassAccent(shape) else Modifier)
            .border(1.4.dp, if (checked) AccentBright else DlEdge, shape),
        contentAlignment = Alignment.Center
    ) {
        if (checked) Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
    }
}

@Composable
private fun SheetLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold, fontSize = 17.sp),
        color = TextPrimary,
        modifier = modifier
    )
}

@Composable
private fun SheetHeader(title: String, subtitle: String, onClose: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 4.dp)) {
        Text(
            title,
            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.ExtraBold, fontSize = 27.sp),
            color = TextPrimary
        )
        Spacer(Modifier.height(8.dp))
        Text(
            subtitle,
            style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp),
            color = DlPale,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** Subtitles: a dark box that opens into a tick list. */
@Composable
private fun SubtitlePicker(names: List<String>, chosen: Set<String>, onToggle: (String) -> Unit) {
    if (names.isEmpty()) return
    var open by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(18.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(DlBg)
            .border(1.dp, DlLine, shape)
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable { open = !open }
                .padding(horizontal = 17.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("Subtitles", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold, fontSize = 16.sp), color = TextPrimary)
                Spacer(Modifier.height(3.dp))
                Text(
                    "${names.size} language${if (names.size == 1) "" else "s"} · " +
                        if (chosen.isEmpty()) "none selected" else chosen.joinToString(", "),
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.5.sp),
                    color = DlPale,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                if (open) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                contentDescription = null,
                tint = DlPale,
                modifier = Modifier.size(26.dp)
            )
        }
        AnimatedVisibility(open) {
            Column(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp)) {
                names.forEach { n ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onToggle(n) }
                            .padding(horizontal = 6.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        GlassCheck(n in chosen)
                        Spacer(Modifier.width(14.dp))
                        Text(n, style = MaterialTheme.typography.bodyLarge.copy(fontSize = 14.sp), color = TextPrimary)
                    }
                }
            }
        }
    }
}

@Composable
private fun LocationRow() {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 2.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Rounded.Folder, contentDescription = null, tint = DlMuted, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(8.dp))
        Text(
            "Saved in Me › Downloads",
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.5.sp),
            color = DlMuted
        )
    }
}

@Composable
private fun BigDownloadButton(text: String, enabled: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = CircleShape
    Row(
        modifier = modifier
            .height(56.dp)
            .clip(shape)
            .then(if (enabled) Modifier.shadow(16.dp, shape, ambientColor = AccentBright, spotColor = AccentBright).glassAccent(shape) else Modifier.background(DlBadge))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 18.dp)
            .testTag("download_start_button"),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, fontSize = 17.sp),
            color = if (enabled) Color.White else DlMuted,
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

private fun Modifier.sheetGlass(shape: Shape): Modifier = this.clip(shape).background(DlBg).glassRim(shape)

// ---------------------------------------------------------------------------
// The list of files: the same for a film, one episode and many episodes
// ---------------------------------------------------------------------------

/** The files of [streams] by language and server, and the one that is picked. */
internal class FileList(val files: List<StreamOption>, startLanguage: String) {
    val languages = LinkLists.languages(files)
    /** null = all languages. */
    var language by mutableStateOf(startLanguage.takeIf { it in languages })
    /** Sizes the links don't carry, asked from the server. */
    val sizes = androidx.compose.runtime.mutableStateMapOf<String, Long>()
    private var pickedLink by mutableStateOf<String?>(null)

    fun bytesOf(o: StreamOption): Long = LinkLists.bytes(o.sizeText).takeIf { it > 0 } ?: sizes[o.url] ?: 0L
    fun sizeText(o: StreamOption): String = prettySize(o.sizeText).ifBlank { sizes[o.url]?.let { prettySize(it.toString()) }.orEmpty() }

    private val split by androidx.compose.runtime.derivedStateOf { LinkLists.inLanguage(files, language) }
    private val everything by androidx.compose.runtime.derivedStateOf {
        LinkLists.servers(split.first + split.second, ::bytesOf) { sizes[it.url] ?: it.sizeText.trim().toLongOrNull() ?: 0L }
    }
    val servers: List<LinkLists.Server> by androidx.compose.runtime.derivedStateOf {
        val unnamed = split.second.toSet()
        everything.map { sv -> LinkLists.Server(sv.name, sv.number, sv.rows.filter { it.stream !in unnamed }) }.filter { it.rows.isNotEmpty() }
    }
    /** The files that don't say their language, while one is picked: with the name of their server. */
    val unnamed: List<Pair<String, QualityLadder.Choice>> by androidx.compose.runtime.derivedStateOf {
        val l = split.second.toSet()
        everything.flatMap { sv -> sv.rows.filter { it.stream in l }.map { sv.name to it } }
    }
    val rows: List<QualityLadder.Choice> get() = servers.flatMap { it.rows } + unnamed.map { it.second }
    /** What was tapped while it is in the list, else the first real file. */
    val picked: StreamOption? get() {
        val all = rows.map { it.stream }
        return all.firstOrNull { LinkLists.linkOf(it) == pickedLink } ?: all.firstOrNull { !LinkLists.isPage(it) } ?: all.firstOrNull()
    }
    fun pick(o: StreamOption) { pickedLink = LinkLists.linkOf(o) }
    fun keep(old: FileList?) {
        if (old == null) return
        sizes.putAll(old.sizes); pickedLink = old.pickedLink
        if (old.touched) { touched = true; language = old.language?.takeIf { it in languages } }
    }
    private var touched = false
    fun show(l: String?) { language = l; touched = true }
}

/** Kept while more servers answer: what was picked stays picked. */
@Composable
internal fun rememberFileList(files: List<StreamOption>, title: String): FileList {
    val last = remember { arrayOf<FileList?>(null) }
    val list = remember(files) {
        // The Hindi copy opens on Hindi, everything else on all languages.
        val own = com.example.data.remote.TitleVersions.languageOf(title).takeIf { it != "Original" }?.let { AudioLangs.canonical(it) }.orEmpty()
        FileList(files, own).also { it.keep(last[0]); last[0] = it }
    }
    // Only the first byte of a file is fetched for its size.
    androidx.compose.runtime.LaunchedEffect(list) {
        list.files.filter { it.isDownloadable() && prettySize(it.sizeText).isBlank() && it.url !in list.sizes }.forEach { o ->
            launch { FileSizes.of(o)?.let { list.sizes[o.url] = it } }
        }
    }
    return list
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LanguageChips(list: FileList) {
    Column {
        SheetLabel("Language", Modifier.padding(bottom = 10.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SheetChip("All", list.language == null) { list.show(null) }
            list.languages.forEach { l -> SheetChip(l, l == list.language) { list.show(l) } }
        }
    }
}

@Composable
private fun LabelRow(text: String, end: String, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        SheetLabel(text, Modifier.weight(1f))
        Text(end, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp), color = DlMuted)
    }
}

@Composable
private fun LoadingFiles(modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(DlCard).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        androidx.compose.material3.CircularProgressIndicator(Modifier.size(16.dp), color = AccentBright, strokeWidth = 2.dp)
        Spacer(Modifier.width(10.dp))
        Text("Finding files on all servers…", style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.5.sp), color = DlMuted)
    }
}

private fun filesText(n: Int) = "$n file${if (n == 1) "" else "s"}"

/** "Cinedor 1 · 6 files" and its files, then the next server's. */
private fun androidx.compose.foundation.lazy.LazyListScope.fileRows(list: FileList, side: androidx.compose.ui.unit.Dp) {
    val pad = Modifier.padding(horizontal = side)
    item(key = "files_head") { LabelRow("Quality", filesText(list.rows.size), pad.padding(top = 4.dp)) }
    list.servers.forEach { sv ->
        item(key = "server_${sv.number}") { LabelRow(sv.name, filesText(sv.rows.size), pad.testTag("dl_server")) }
        items(sv.rows, key = { "f_" + LinkLists.linkOf(it.stream) }) { ch -> Box(pad) { FileRow(list, ch, "") } }
    }
    if (list.unnamed.isNotEmpty()) {
        item(key = "server_none") { LabelRow("Language not given", filesText(list.unnamed.size), pad) }
        items(list.unnamed, key = { "f_" + LinkLists.linkOf(it.second.stream) }) { (name, ch) -> Box(pad) { FileRow(list, ch, name) } }
    }
}

@Composable
private fun FileRow(list: FileList, ch: QualityLadder.Choice, server: String) {
    val o = ch.stream
    val sel = list.picked?.let { LinkLists.linkOf(it) } == LinkLists.linkOf(o)
    val shape = RoundedCornerShape(20.dp)
    val badge = RoundedCornerShape(10.dp)
    val kind = if (LinkLists.isPage(o)) "" else o.format.ifBlank { "mp4" }.uppercase()
    val name = server.ifBlank { o.audioLanguage }.ifBlank { kind }.ifBlank { "Video" }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(DlCard)
            .border(if (sel) 1.6.dp else 1.dp, if (sel) AccentBright else DlLine, shape)
            .clickable { list.pick(o) }
            .padding(horizontal = 15.dp, vertical = 11.dp)
            .testTag("dl_file"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.defaultMinSize(minWidth = 74.dp).clip(badge)
                .then(if (sel) Modifier.glassAccent(badge) else Modifier.background(DlBadge))
                .padding(horizontal = 10.dp, vertical = 7.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(ch.title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, fontSize = 15.sp), color = if (sel) Color.White else TextPrimary, maxLines = 1)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold, fontSize = 16.sp), color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val more = listOf(
                if (com.example.data.remote.FilePart.of(o.url) != null) seasonFileName(o) else "",
                kind.takeIf { it != name }.orEmpty(),
                if (LinkLists.isPage(o)) "Saved from its own page" else "",
                if (PremiumAccess.isLocked(o)) "Premium" else ""
            ).filter { it.isNotBlank() }.joinToString(" · ")
            if (more.isNotBlank()) Text(more, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp), color = DlMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        val size = list.sizeText(o)
        if (size.isNotBlank()) Text(size, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium, fontSize = 15.sp), color = TextPrimary)
    }
}

/** The files of an episode or film from every server: what is known at once, the rest as it comes. */
@Composable
internal fun rememberEpisodeFiles(
    season: Int, episode: Int,
    known: Pair<List<StreamOption>, List<CaptionTrack>>?,
    fetch: suspend (season: Int, episode: Int) -> Pair<List<StreamOption>, List<CaptionTrack>>,
    more: suspend (season: Int, episode: Int) -> List<StreamOption>
): Triple<List<StreamOption>, List<CaptionTrack>, Boolean> {
    var got by remember(season, episode) { mutableStateOf(known ?: (emptyList<StreamOption>() to emptyList())) }
    var waiting by remember(season, episode) { mutableStateOf(2) }
    androidx.compose.runtime.LaunchedEffect(season, episode) {
        launch {
            val fresh = runCatching { fetch(season, episode) }.getOrNull()
            if (fresh != null) got = LinkLists.merge(got.first, fresh.first) to (got.second + fresh.second).distinctBy { it.url }
            waiting--
        }
        launch {
            val copies = runCatching { more(season, episode) }.getOrNull().orEmpty()
            if (copies.isNotEmpty()) got = LinkLists.merge(got.first, copies) to got.second
            waiting--
        }
    }
    return Triple(got.first, got.second, waiting > 0)
}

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
    more: suspend (season: Int, episode: Int) -> List<StreamOption> = { _, _ -> emptyList() },
    onDismiss: () -> Unit
) {
    AskNotificationPermission()
    val (links, captions, loading) = rememberEpisodeFiles(season, episode, known, fetch, more)
    val name = if (episode <= 0) title else buildString {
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
        MovieDownloadBody(name, links, captions, posterUrl, onDismiss, loading = loading, dubOf = title)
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
    loading: Boolean = false,
    /** The copy that is open ("Moana [Hindi]"): its language is shown first. */
    dubOf: String = title
) {
    val context = LocalContext.current
    val list = rememberFileList(remember(streams) { LinkLists.toSave(streams) }, dubOf)
    val subNames = remember(captions) { captions.map { it.label.ifBlank { it.language } }.filter { it.isNotBlank() }.distinct() }
    var subs by remember { mutableStateOf(setOf<String>()) }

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
                .background(AccentBright.copy(alpha = 0.7f))
        )
        LazyColumn(
            Modifier
                .weight(1f, fill = false)
                .fillMaxWidth(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 20.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item { SheetHeader("Download", title, onDismiss) }
            if (loading) item { LoadingFiles() }
            if (list.files.isEmpty() && loading) {
                // Wait: the spinner above is enough.
            } else if (list.files.isEmpty()) {
                item {
                    Text(
                        if (streams.isEmpty()) "No video files yet. Wait for the video to load, then try again."
                        else "This video can only be streamed, it has no file to save.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = DlMuted,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(DlCard)
                            .padding(18.dp)
                    )
                }
            } else {
                if (list.languages.isNotEmpty() && (list.languages.size > 1 || list.languages.first() != "Original")) item { LanguageChips(list) }
                if (subNames.isNotEmpty()) item {
                    SubtitlePicker(subNames, subs) { n -> subs = if (n in subs) subs - n else subs + n }
                }
                fileRows(list, 0.dp)
                item { LocationRow() }
            }
        }
        val p = list.picked
        BigDownloadButton(
            text = if (p == null) "Download" else buildString {
                append("Download · ")
                append(QualityLadder.stepFor(QualityLadder.valueOf(p))?.label ?: p.quality.ifBlank { "Video" })
                list.sizeText(p).takeIf { it.isNotBlank() }?.let { append(" · ").append(it) }
            },
            enabled = p != null,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 12.dp)
        ) {
            val opt = p ?: return@BigDownloadButton
            if (PremiumAccess.isLocked(opt)) { PremiumAccess.ask(context); return@BigDownloadButton }
            // Its server gives the file only through its own page, which opens inside the app.
            if (LinkLists.isPage(opt)) { SiteDownloads.open = SiteFile(title, opt.quality.ifBlank { "Video" }, opt.downloadPage, posterUrl); return@BigDownloadButton }
            val chosen = withEnglish(captions, captions.filter { it.label.ifBlank { it.language } in subs })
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
    more: suspend (season: Int, episode: Int) -> List<StreamOption> = { _, _ -> emptyList() },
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
        EpisodeDownloadBody(title, posterUrl, seasons, currentSeason, currentEpisode, streams, captions, fetch, more, onDismiss)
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
    more: suspend (season: Int, episode: Int) -> List<StreamOption> = { _, _ -> emptyList() },
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val list = remember(seasons) { seasons.filter { it.episodes.isNotEmpty() }.sortedBy { it.seasonNumber } }
    var shownSeason by remember { mutableStateOf(list.firstOrNull { it.seasonNumber == currentSeason }?.seasonNumber ?: list.firstOrNull()?.seasonNumber ?: 1) }
    var chosen by remember { mutableStateOf(setOf(currentSeason to currentEpisode)) }
    // The files of the episode that is open; the other episodes get the ones like it.
    val (links, subsFound, loading) = rememberEpisodeFiles(currentSeason, currentEpisode, streams to captions, fetch, more)
    val files = rememberFileList(remember(links) { LinkLists.toSave(links).filter { it.isDownloadable() } }, title)
    var episodesOpen by remember { mutableStateOf(false) }
    val subNames = remember(subsFound) { subsFound.map { it.label.ifBlank { it.language } }.filter { it.isNotBlank() }.distinct() }
    var subs by remember { mutableStateOf(setOf<String>()) }
    val total = list.sumOf { it.episodes.size }
    val season = list.firstOrNull { it.seasonNumber == shownSeason }
    val seasonKeys = season?.episodes?.map { it.season to it.episode }.orEmpty()
    val allInSeason = seasonKeys.isNotEmpty() && chosen.containsAll(seasonKeys)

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
                .background(AccentBright.copy(alpha = 0.7f))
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
                    SheetHeader("Download Episodes", "$title · ${chosen.size}/$total selected", onDismiss)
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
            // The shown season's episodes as a tick list, behind one line.
            if (season != null) item {
                val shape = RoundedCornerShape(16.dp)
                Column(
                    Modifier
                        .padding(horizontal = 18.dp)
                        .fillMaxWidth()
                        .clip(shape)
                        .background(DlCard)
                        .border(1.dp, DlLine, shape)
                        .padding(6.dp)
                ) {
                    Row(
                        Modifier.fillMaxWidth().clip(shape).clickable { episodesOpen = !episodesOpen }.padding(horizontal = 11.dp, vertical = 5.dp).testTag("dl_episodes"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Episodes", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold, fontSize = 16.sp), color = TextPrimary)
                            Text("${seasonKeys.count { it in chosen }} of ${seasonKeys.size} selected", style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp), color = DlPale)
                        }
                        Icon(if (episodesOpen) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown, contentDescription = null, tint = DlPale, modifier = Modifier.size(26.dp))
                    }
                    if (episodesOpen) season.episodes.sortedBy { it.episode }.forEach { ep ->
                        val key = ep.season to ep.episode
                        val on = key in chosen
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(vertical = 2.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .then(if (on) Modifier.background(DlBadge) else Modifier)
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
                                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 14.sp, fontWeight = FontWeight.Medium),
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (ep.season == currentSeason && ep.episode == currentEpisode) Text(
                                "Now",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = DlPale
                            )
                        }
                    }
                }
            }
            if (files.languages.isNotEmpty() && (files.languages.size > 1 || files.languages.first() != "Original")) item { Box(Modifier.padding(horizontal = 18.dp)) { LanguageChips(files) } }
            if (subNames.isNotEmpty()) item {
                Box(Modifier.padding(horizontal = 18.dp)) {
                    SubtitlePicker(subNames, subs) { n -> subs = if (n in subs) subs - n else subs + n }
                }
            }
            if (loading) item { LoadingFiles(Modifier.padding(horizontal = 18.dp)) }
            if (files.files.isNotEmpty()) fileRows(files, 18.dp)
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
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold, fontSize = 15.sp),
                color = DlMuted,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(onClick = onDismiss)
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            )
            Spacer(Modifier.width(10.dp))
            BigDownloadButton(
                text = if (chosen.isEmpty()) "Pick episodes" else "Download ${chosen.size} episode${if (chosen.size == 1) "" else "s"}",
                enabled = chosen.isNotEmpty() && (files.picked != null || !loading),
                modifier = Modifier.weight(1f)
            ) {
                val file = files.picked
                if (file != null && PremiumAccess.isLocked(file)) { PremiumAccess.ask(context); return@BigDownloadButton }
                val names = list.flatMap { it.episodes }.associate { (it.season to it.episode) to it.title }
                val order = chosen.sortedWith(compareBy({ it.first }, { it.second }))
                    .map { Triple(it.first, it.second, names[it].orEmpty().takeUnless { t -> t.equals("Episode ${it.second}", true) }.orEmpty()) }
                DownloadJobs.startEpisodes(
                    context = context,
                    showTitle = title,
                    posterUrl = posterUrl,
                    episodes = order,
                    want = if (file != null) LinkLists.like(file, files.bytesOf(file)) else LinkLists.Like(0, 1080, "", emptySet(), 0, false),
                    language = files.language ?: file?.let { LinkLists.languagesOf(it).joinToString(" + ") }.orEmpty(),
                    subtitleNames = subs,
                    known = mapOf((currentSeason to currentEpisode) to (links to subsFound)),
                    fetch = fetch,
                    more = more
                )
                Toast.makeText(context, "Getting ${order.size} episode${if (order.size == 1) "" else "s"} ready…", Toast.LENGTH_SHORT).show()
                onDismiss()
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Dub & version sheet: built like the Download sheet. Pick a copy, then the big button opens it.
// ---------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DubVersionSheet(
    title: String,
    /** The same list as the player's Audio menu (SoundPick.list). */
    sounds: List<LinkLists.Sound>,
    copyOf: (String) -> com.example.data.model.MediaItem?,
    current: com.example.data.model.MediaItem,
    playing: StreamOption?,
    onPick: (LinkLists.Sound) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color.Transparent,
        shape = SheetShape,
        dragHandle = null
    ) {
        DubVersionBody(title, sounds, copyOf, current, playing, onPick, onDismiss)
    }
}

@Composable
internal fun DubVersionBody(
    title: String,
    /** The same list as the player's Audio menu (SoundPick.list). */
    sounds: List<LinkLists.Sound>,
    copyOf: (String) -> com.example.data.model.MediaItem?,
    current: com.example.data.model.MediaItem,
    playing: StreamOption?,
    onPick: (LinkLists.Sound) -> Unit,
    onDismiss: () -> Unit
) {
    val tv = com.example.data.remote.TitleVersions
    val copies = remember(sounds) { sounds.associate { a -> a.name to a.dub?.takeIf { a.track == null }?.let(copyOf) } }
    fun serverOf(a: LinkLists.Sound): Int = when {
        a.on || a.track != null -> playing?.let { com.example.data.remote.QualityPlan.serverOf(it) } ?: tv.serverOf(current)
        a.stream != null -> com.example.data.remote.QualityPlan.serverOf(a.stream)
        else -> copies[a.name]?.let { tv.serverOf(it) } ?: tv.serverOf(current)
    }
    val serverNames = remember(sounds, playing) { LinkLists.names(sounds.map { serverOf(it) }) }
    // What is ticked by hand stays ticked while more languages come in.
    var ticked by remember(current) { mutableStateOf("") }
    val on = sounds.firstOrNull { it.on }
    val picked = sounds.firstOrNull { it.name == ticked } ?: on ?: sounds.firstOrNull()
    run {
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
                    .background(AccentBright.copy(alpha = 0.7f))
            )
            LazyColumn(
                Modifier
                    .weight(1f, fill = false)
                    .fillMaxWidth(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 20.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item { SheetHeader("Dub", title, onDismiss) }
                item {
                    SheetLabel(
                        if (sounds.size > 1) "Language · ${sounds.size}" else "Language",
                        Modifier.padding(top = 4.dp)
                    )
                }
                items(sounds, key = { "dub_${it.name}" }) { v ->
                    val sel = v.name == picked?.name
                    val shape = RoundedCornerShape(20.dp)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(shape)
                            .background(DlCard)
                            .border(if (sel) 1.6.dp else 1.dp, if (sel) AccentBright else DlLine, shape)
                            .clickable { ticked = v.name }
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                            .testTag("dub_row_${v.name}"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        coil.compose.AsyncImage(
                            model = copies[v.name]?.posterUrl?.ifBlank { null } ?: current.posterUrl,
                            contentDescription = null,
                            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                            modifier = Modifier
                                .size(width = 40.dp, height = 58.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(DlBadge)
                        )
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                v.name,
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold, fontSize = 19.sp),
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                listOf(serverNames[serverOf(v)].orEmpty(), copies[v.name]?.year?.ifBlank { null } ?: current.year, if (v.on) "Playing now" else "")
                                    .filter { it.isNotBlank() }.joinToString(" · "),
                                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.5.sp),
                                color = DlMuted
                            )
                        }
                        GlassCheck(sel)
                    }
                }
                if (sounds.size <= 1) item {
                    Text(
                        "Only this copy for now. Other dubs show here when a server has them.",
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                        color = DlMuted,
                        modifier = Modifier.padding(horizontal = 2.dp)
                    )
                }
            }
            val isCurrent = picked == null || picked.on
            val shape = CircleShape
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 12.dp)
                    .height(56.dp)
                    .clip(shape)
                    .then(
                        if (!isCurrent) Modifier.shadow(16.dp, shape, ambientColor = AccentBright, spotColor = AccentBright).glassAccent(shape)
                        else Modifier.background(DlBadge)
                    )
                    .clickable { if (isCurrent) onDismiss() else onPick(picked!!) }
                    .padding(horizontal = 18.dp)
                    .testTag("dub_open_button"),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    if (isCurrent) if (on == null) "Close" else "Playing · ${on.name}"
                    else "Watch · ${picked!!.name} · ${serverNames[serverOf(picked)].orEmpty()}",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, fontSize = 17.sp),
                    color = if (isCurrent) DlMuted else Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
