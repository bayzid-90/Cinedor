package com.example.ui.components

import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.shadow
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.ui.theme.CinetorRed
import androidx.compose.foundation.border
import com.example.ui.theme.CinetorRedSoft
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.OnAccent
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class AppUpdateInfo(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String,
    val notes: String
)

/**
 * Checks this app's GitHub Releases for a newer build (tag "build-N", N = versionCode).
 */
object AppUpdater {
    private const val LATEST_URL =
        "https://api.github.com/repos/bayzid-90/Cinedor/releases/latest"

    /** Set when the user taps "Later", so we don't ask again until the next app start. */
    var dismissedThisSession by mutableStateOf(false)

    val currentVersionCode: Int get() = BuildConfig.VERSION_CODE
    val currentVersionName: String get() = BuildConfig.VERSION_NAME

    suspend fun fetchLatest(): AppUpdateInfo? = withContext(Dispatchers.IO) {
        fetchFromApi() ?: fetchFromReleasePage()
    }

    /**
     * Backup check when GitHub's API says no (it allows only 60 checks an hour per network, and
     * mobile networks share one address): the public "latest release" page redirects to its tag.
     */
    private fun fetchFromReleasePage(): AppUpdateInfo? = runCatching {
        val conn = (URL("https://github.com/bayzid-90/Cinedor/releases/latest").openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = false
            connectTimeout = 8000
            readTimeout = 8000
            setRequestProperty("User-Agent", "Cinedor-App")
        }
        try {
            val loc = conn.getHeaderField("Location").orEmpty()
            val tag = loc.substringAfter("/releases/tag/", "").substringBefore('?')
            val code = Regex("(\\d+)").findAll(tag).lastOrNull()?.value?.toIntOrNull() ?: return@runCatching null
            AppUpdateInfo(
                versionCode = code,
                versionName = "Cinedor 1.0.$code",
                apkUrl = "https://github.com/bayzid-90/Cinedor/releases/download/$tag/Cinedor.apk",
                notes = ""
            )
        } finally {
            conn.disconnect()
        }
    }.getOrNull()

    private fun fetchFromApi(): AppUpdateInfo? =
        runCatching {
            val conn = (URL(LATEST_URL).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8000
                readTimeout = 8000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "Cinedor-App")
            }
            try {
                if (conn.responseCode !in 200..299) return@runCatching null
                val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
                val tag = json.optString("tag_name")
                val code = Regex("(\\d+)").findAll(tag).lastOrNull()?.value?.toIntOrNull() ?: return@runCatching null
                val assets = json.optJSONArray("assets") ?: return@runCatching null
                var apk: String? = null
                for (i in 0 until assets.length()) {
                    val a = assets.getJSONObject(i)
                    if (a.optString("name").endsWith(".apk", ignoreCase = true)) {
                        apk = a.optString("browser_download_url")
                        break
                    }
                }
                if (apk.isNullOrBlank()) return@runCatching null
                AppUpdateInfo(
                    versionCode = code,
                    versionName = json.optString("name").ifBlank { "Build $code" },
                    apkUrl = apk,
                    notes = json.optString("body")
                )
            } finally {
                conn.disconnect()
            }
        }.getOrNull()

    fun startDownload(context: Context, info: AppUpdateInfo): Long? = runCatching {
        val name = "Cinedor-${info.versionCode}.apk"
        val req = DownloadManager.Request(Uri.parse(info.apkUrl))
            .setTitle("Cinedor update ${info.versionName}")
            .setDescription("Tap to install")
            .setMimeType("application/vnd.android.package-archive")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            // The phone's Downloads folder: Android's own Files/Downloads app installs it from there.
            req.setDestinationInExternalPublicDir(android.os.Environment.DIRECTORY_DOWNLOADS, name)
        } else {
            val dir = File(context.getExternalFilesDir(null), "updates").apply { mkdirs() }
            dir.listFiles()?.forEach { it.delete() }
            req.setDestinationUri(Uri.fromFile(File(dir, name)))
        }
        val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        // Old update files (an earlier version, or the same one tapped twice) are removed first,
        // so the Downloads screen shows only ONE Cinedor file to tap.
        runCatching {
            val old = ArrayList<Long>()
            dm.query(DownloadManager.Query())?.use { c ->
                val idCol = c.getColumnIndexOrThrow(DownloadManager.COLUMN_ID)
                val titleCol = c.getColumnIndexOrThrow(DownloadManager.COLUMN_TITLE)
                while (c.moveToNext()) {
                    if (c.getString(titleCol).orEmpty().startsWith("Cinedor update")) old.add(c.getLong(idCol))
                }
            }
            if (old.isNotEmpty()) dm.remove(*old.toLongArray())
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS), name)
                    .takeIf { it.exists() }?.delete()
            }
        }
        dm.enqueue(req)
    }.getOrNull()

    /** Returns progress 0..1, 1.0 when done, or -1 when failed. */
    fun progress(context: Context, id: Long): Float {
        val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        dm.query(DownloadManager.Query().setFilterById(id))?.use { c ->
            if (!c.moveToFirst()) return -1f
            val status = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
            if (status == DownloadManager.STATUS_SUCCESSFUL) return 1f
            if (status == DownloadManager.STATUS_FAILED) return -1f
            val done = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
            val total = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
            return if (total > 0) (done.toFloat() / total).coerceIn(0f, 0.99f) else 0f
        }
        return -1f
    }

    /**
     * The app no longer asks for permission to install apps (antivirus and Play Protect flag apps
     * that do). Instead Android's own Downloads app opens, where tapping the update installs it;
     * the "download complete" notification works the same way. Falls back to the browser.
     */
    fun install(context: Context, id: Long): Boolean {
        // Straight to Android's "Install" screen (no "Open with" list, no Downloads folder).
        if (id >= 0) {
            val direct = runCatching {
                val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
                val uri = dm.getUriForDownloadedFile(id) ?: return@runCatching false
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
                    // One time only: Android asks the user to allow Cinedor to install its own updates.
                    android.widget.Toast.makeText(
                        context, "Turn on \"Allow\" for Cinedor, then come back and tap Install", android.widget.Toast.LENGTH_LONG
                    ).show()
                    context.startActivity(
                        Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + context.packageName))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                    return@runCatching true
                }
                val view = Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                // Pick the phone's own package installer, so other apps (file managers, Termux…) aren't offered.
                context.packageManager.queryIntentActivities(view, 0)
                    .firstOrNull { it.activityInfo.packageName.contains("packageinstaller", ignoreCase = true) }
                    ?.let { view.setPackage(it.activityInfo.packageName) }
                context.startActivity(view)
                true
            }.getOrDefault(false)
            if (direct) return true
        }
        val opened = runCatching {
            context.startActivity(
                Intent(DownloadManager.ACTION_VIEW_DOWNLOADS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            true
        }.getOrDefault(false)
        if (opened) return true
        return runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/${RemoteConsole.REPO}/releases/latest"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            true
        }.getOrDefault(false)
    }
}

/** Bytes downloaded / total for an update download. */
internal fun updateBytes(context: Context, id: Long): Pair<Long, Long> {
    val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
    dm.query(DownloadManager.Query().setFilterById(id))?.use { c ->
        if (c.moveToFirst()) {
            return c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)) to
                c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
        }
    }
    return 0L to 0L
}

/**
 * Modern "Update available" screen: version change, notes, live progress ring with size and
 * speed, then opens the installer. Updates required by the Console (minVersionCode) can't be skipped.
 */
@Composable
fun AppUpdatePrompt(manualCheck: Boolean = false, onFinished: () -> Unit = {}) {
    val context = LocalContext.current
    var info by remember { mutableStateOf<AppUpdateInfo?>(null) }
    var downloadId by remember { mutableLongStateOf(-1L) }
    var progress by remember { mutableFloatStateOf(0f) }
    var failed by remember { mutableStateOf(false) }
    var bytes by remember { mutableStateOf(0L to 0L) }
    var speed by remember { mutableLongStateOf(0L) }

    LaunchedEffect(Unit) {
        var latest = AppUpdater.fetchLatest()
        // Forced update from the Admin panel, but GitHub couldn't be reached: still show the
        // update window (with the always-current download link), so nobody is left on an old build.
        val minCode = RemoteConsole.config?.minVersionCode ?: 0
        if (latest == null && minCode > AppUpdater.currentVersionCode) {
            latest = AppUpdateInfo(
                versionCode = minCode,
                versionName = "Cinedor 1.0.$minCode",
                apkUrl = "https://github.com/bayzid-90/Cinedor/releases/latest/download/Cinedor.apk",
                notes = ""
            )
        }
        if (latest != null && latest.versionCode > AppUpdater.currentVersionCode) {
            // Not over the splash or the sign-in page.
            if (!manualCheck) androidx.compose.runtime.snapshotFlow { AppGate.ready }.first { it }
            info = latest
        } else {
            if (manualCheck) {
                Toast.makeText(
                    context,
                    if (latest == null) "Couldn't check for updates" else "You have the latest version (${AppUpdater.currentVersionName})",
                    Toast.LENGTH_SHORT
                ).show()
            }
            onFinished()
        }
    }

    LaunchedEffect(downloadId) {
        if (downloadId < 0) return@LaunchedEffect
        var lastBytes = 0L
        var lastTime = System.currentTimeMillis()
        while (true) {
            val p = AppUpdater.progress(context, downloadId)
            if (p < 0f) {
                failed = true
                break
            }
            progress = p
            val b = updateBytes(context, downloadId)
            bytes = b
            val now = System.currentTimeMillis()
            if (now - lastTime >= 400L) {
                speed = ((b.first - lastBytes).coerceAtLeast(0L) * 1000L) / (now - lastTime)
                lastBytes = b.first
                lastTime = now
            }
            if (p >= 1f) {
                AppUpdater.install(context, downloadId)
                break
            }
            delay(500L)
        }
    }

    val update = info ?: return
    val forced = (RemoteConsole.config?.minVersionCode ?: 0) > AppUpdater.currentVersionCode
    if (!manualCheck && !forced && AppUpdater.dismissedThisSession) return

    fun later() {
        AppUpdater.dismissedThisSession = true
        info = null
        onFinished()
    }

    androidx.compose.ui.window.Dialog(
        onDismissRequest = { if (!forced && downloadId < 0) later() },
        properties = androidx.compose.ui.window.DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = !forced,
            dismissOnClickOutside = !forced
        )
    ) {
        DialogBackdropBlur()
        Column(
            modifier = Modifier
                .padding(22.dp)
                .fillMaxWidth()
                .glassFill(RoundedCornerShape(30.dp), 0.36f)
                .glassRim(RoundedCornerShape(30.dp))
        ) {
            // Gradient header: Cinedor logo with a breathing glow; while downloading, a progress
            // ring wraps around the logo.
            val pulse = androidx.compose.animation.core.rememberInfiniteTransition(label = "updPulse")
            val glow by pulse.animateFloat(
                initialValue = 0.85f,
                targetValue = 1.12f,
                animationSpec = androidx.compose.animation.core.infiniteRepeatable(
                    androidx.compose.animation.core.tween(1300),
                    androidx.compose.animation.core.RepeatMode.Reverse
                ),
                label = "glow"
            )
            val downloading = downloadId >= 0 && !failed
            androidx.compose.foundation.layout.Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(196.dp)
                    .background(
                        androidx.compose.ui.graphics.Brush.linearGradient(
                            listOf(com.example.ui.theme.AccentBright, com.example.ui.theme.CinetorRedDark)
                        )
                    ),
                contentAlignment = androidx.compose.ui.Alignment.Center
            ) {
                // Soft decorative circles
                androidx.compose.foundation.Canvas(modifier = Modifier.matchParentSize()) {
                    drawCircle(
                        androidx.compose.ui.graphics.Color.White.copy(alpha = 0.07f),
                        radius = size.width * 0.42f,
                        center = androidx.compose.ui.geometry.Offset(size.width * 0.05f, size.height * 0.05f)
                    )
                    drawCircle(
                        androidx.compose.ui.graphics.Color.White.copy(alpha = 0.06f),
                        radius = size.width * 0.32f,
                        center = androidx.compose.ui.geometry.Offset(size.width * 0.98f, size.height)
                    )
                }
                Column(horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
                    androidx.compose.foundation.layout.Box(
                        modifier = Modifier.size(122.dp),
                        contentAlignment = androidx.compose.ui.Alignment.Center
                    ) {
                        // breathing glow
                        androidx.compose.foundation.layout.Box(
                            modifier = Modifier
                                .size(104.dp)
                                .graphicsLayer { scaleX = glow; scaleY = glow; alpha = 1.25f - glow * 0.6f }
                                .clip(CircleShape)
                                .background(androidx.compose.ui.graphics.Color.White.copy(alpha = 0.35f))
                        )
                        if (downloading) {
                            androidx.compose.material3.CircularProgressIndicator(
                                progress = { progress.coerceIn(0.01f, 1f) },
                                color = androidx.compose.ui.graphics.Color.White,
                                trackColor = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.25f),
                                strokeWidth = 5.dp,
                                strokeCap = androidx.compose.ui.graphics.StrokeCap.Round,
                                modifier = Modifier.size(116.dp)
                            )
                        }
                        androidx.compose.foundation.layout.Box(
                            modifier = Modifier
                                .size(92.dp)
                                .shadow(12.dp, CircleShape)
                                .clip(CircleShape)
                                .background(androidx.compose.ui.graphics.Color.White),
                            contentAlignment = androidx.compose.ui.Alignment.Center
                        ) {
                            androidx.compose.foundation.Image(
                                painter = androidx.compose.ui.res.painterResource(id = com.example.R.drawable.cinedor_logo),
                                contentDescription = "Cinedor",
                                modifier = Modifier.size(68.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        if (downloading) "${(progress * 100).toInt()}%" else "CINEDOR",
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.Black,
                            letterSpacing = androidx.compose.ui.unit.TextUnit(
                                if (downloading) 1f else 4f, androidx.compose.ui.unit.TextUnitType.Sp
                            )
                        ),
                        color = androidx.compose.ui.graphics.Color.White
                    )
                }
            }
            Column(modifier = Modifier.padding(22.dp)) {
                Text(
                    if (forced) "Update required" else "New update available",
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Black),
                    color = TextPrimary
                )
                Spacer(modifier = Modifier.height(8.dp))
                androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    VersionChip(AppUpdater.currentVersionName, highlighted = false)
                    Text("  →  ", color = TextSecondary, fontWeight = FontWeight.Bold)
                    VersionChip(update.versionName.substringAfterLast(' '), highlighted = true)
                }
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    "What's new",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Black),
                    color = TextPrimary
                )
                Spacer(modifier = Modifier.height(6.dp))
                val noteLines = remember(update.notes) {
                    update.notes.lines()
                        .map { it.trim().removePrefix("-").removePrefix("*").removePrefix("•").trim() }
                        .filter { it.isNotBlank() && !it.startsWith("#") && !it.startsWith("Cinedor update") }
                        .take(8)
                        .ifEmpty { listOf("Bug fixes and improvements.") }
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 170.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    noteLines.forEach { line ->
                        androidx.compose.foundation.layout.Row(modifier = Modifier.padding(vertical = 3.dp)) {
                            androidx.compose.foundation.layout.Box(
                                modifier = Modifier
                                    .padding(top = 6.dp)
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(CinetorRed)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(line, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    "Your downloads, My List and settings are kept.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
                if (downloadId >= 0) {
                    Spacer(modifier = Modifier.height(14.dp))
                    if (failed) {
                        Text("Download failed. Check your internet and try again.", color = CinetorRed, fontWeight = FontWeight.SemiBold)
                    } else {
                        LinearProgressIndicator(
                            progress = { progress },
                            color = CinetorRed,
                            trackColor = CinetorRedSoft,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(CircleShape)
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        val sizeLine = buildString {
                            if (bytes.second > 0) {
                                append(android.text.format.Formatter.formatShortFileSize(context, bytes.first))
                                append(" / ")
                                append(android.text.format.Formatter.formatShortFileSize(context, bytes.second))
                            }
                            if (speed > 0) append("  ·  ${android.text.format.Formatter.formatShortFileSize(context, speed)}/s")
                        }
                        Text(
                            if (progress >= 1f) "Opening installer…" else sizeLine.ifBlank { "Starting…" },
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary
                        )
                    }
                }
                Spacer(modifier = Modifier.height(18.dp))
                androidx.compose.foundation.layout.Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .clip(CircleShape)
                        .background(
                            androidx.compose.ui.graphics.Brush.horizontalGradient(
                                listOf(com.example.ui.theme.AccentBright, com.example.ui.theme.CinetorRedDark)
                            )
                        )
                        .clickable(enabled = downloadId < 0 || failed || progress >= 1f) {
                            when {
                                downloadId < 0 || failed -> {
                                    failed = false
                                    progress = 0f
                                    downloadId = AppUpdater.startDownload(context, update) ?: -1L
                                    if (downloadId < 0) failed = true
                                }
                                progress >= 1f -> AppUpdater.install(context, downloadId)
                            }
                        },
                    contentAlignment = androidx.compose.ui.Alignment.Center
                ) {
                    Text(
                        when {
                            downloadId < 0 -> "Update now"
                            failed -> "Retry"
                            progress >= 1f -> "Install"
                            else -> "Downloading…"
                        },
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Black),
                        color = OnAccent
                    )
                }
                // If the download inside the app doesn't work, get the new version from the website.
                Spacer(modifier = Modifier.height(10.dp))
                androidx.compose.foundation.layout.Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .clip(CircleShape)
                        .border(1.dp, CinetorRed.copy(alpha = 0.7f), CircleShape)
                        .clickable {
                            val page = RemoteConsole.config?.updateUrl.orEmpty().ifBlank { "https://cinedor.netlify.app/#/app" }
                            runCatching {
                                context.startActivity(
                                    android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(page))
                                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }
                        },
                    contentAlignment = androidx.compose.ui.Alignment.Center
                ) {
                    Text(
                        "Update in browser",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = androidx.compose.ui.graphics.Color.White
                    )
                }
                if (!forced && downloadId < 0) {
                    Spacer(modifier = Modifier.height(6.dp))
                    TextButton(onClick = { later() }, modifier = Modifier.fillMaxWidth()) {
                        Text("Later", color = TextSecondary, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun VersionChip(text: String, highlighted: Boolean) {
    androidx.compose.foundation.layout.Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(if (highlighted) CinetorRed else CinetorRedSoft)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            color = if (highlighted) OnAccent else CinetorRed
        )
    }
}
