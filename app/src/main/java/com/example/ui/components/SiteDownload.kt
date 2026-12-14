package com.example.ui.components

import android.annotation.SuppressLint
import android.os.Message
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.URLUtil
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBackIos
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.StreamOption
import com.example.ui.theme.CrimsonPrimary
import com.example.ui.theme.MediaBackground as ObsidianBackground

/** One Server 3 file to save: its download page on the site, and what to call it in Downloads. */
data class SiteFile(val title: String, val quality: String, val pageUrl: String, val posterUrl: String = "")

/**
 * Server 3's files are only handed out through the site's own download pages (and its file host's
 * steps). Those pages open here, inside the app, under the app's bar, and the file the site gives
 * at the end is saved by Cinedor's own downloader (listed in Me > Downloads), not by a browser.
 */
@SuppressLint("SetJavaScriptEnabled")
/**
 * File sites whose own next step (a new tab the viewer tapped) is followed in the same page:
 * Server 3 / 4 hosts and the file sites Server 5 links to. Other pop-ups (ads, social pages) are not opened.
 */
private val fileHostWords = listOf(
    "movienest", "xcloud", "xdl.",
    "vcloud", "hubcloud", "gdflix", "gdxfiles", "filepress", "filebee", "vegadrive", "multicloudlinks",
    "bysewihe", "vidhideplus", "hglink"
)

@Composable
fun SiteDownloadDialog(file: SiteFile, onClose: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val close by rememberUpdatedState(onClose)
    var web by remember { mutableStateOf<WebView?>(null) }
    var progress by remember { mutableIntStateOf(0) }
    var started by remember { mutableStateOf(false) }

    fun goBack() {
        val w = web
        if (w != null && w.canGoBack()) w.goBack() else close()
    }

    Dialog(
        onDismissRequest = { goBack() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        BackHandler { goBack() }
        Column(Modifier.fillMaxSize().background(ObsidianBackground)) {
            Row(
                Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { goBack() }) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBackIos, "Back", tint = Color.White, modifier = Modifier.size(20.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text("Cinedor Download", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Text(
                        listOf(file.title, file.quality).filter { it.isNotBlank() }.joinToString(" · "),
                        color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = { close() }) { Icon(Icons.Rounded.Close, "Close", tint = Color.White) }
            }
            Box(Modifier.fillMaxWidth().height(2.dp)) {
                if (progress in 1..99) LinearProgressIndicator(
                    progress = { progress / 100f }, color = CrimsonPrimary, trackColor = Color.Transparent,
                    modifier = Modifier.fillMaxWidth().height(2.dp)
                )
            }
            AndroidView(
                factory = { ctx ->
                    WebView(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                        setBackgroundColor(android.graphics.Color.BLACK)
                        settings.apply {
                            javaScriptEnabled = true
                            domStorageEnabled = true
                            allowFileAccess = false
                            allowContentAccess = false
                            // New windows (pop-ups) come to onCreateWindow below.
                            setSupportMultipleWindows(true)
                            javaScriptCanOpenWindowsAutomatically = false
                        }
                        CookieManager.getInstance().setAcceptCookie(true)
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                        webViewClient = object : WebViewClient() {
                            // Links to other apps (Telegram, Play Store…) are not opened from here.
                            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                val scheme = request?.url?.scheme?.lowercase().orEmpty()
                                return scheme != "http" && scheme != "https"
                            }
                        }
                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView?, newProgress: Int) { progress = newProgress }
                            // A new window: only the file's own steps (the site and its file host) are followed,
                            // in this same page; other pop-ups (social pages, ads) are not opened.
                            override fun onCreateWindow(view: WebView?, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message?): Boolean {
                                val main = view ?: return false
                                val probe = WebView(main.context)
                                probe.webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(v: WebView?, r: WebResourceRequest?): Boolean {
                                        val u = r?.url ?: return true
                                        val host = u.host.orEmpty().lowercase()
                                        if (isUserGesture && fileHostWords.any { it in host }) main.loadUrl(u.toString())
                                        probe.destroy()
                                        return true
                                    }
                                }
                                val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                                transport.webView = probe
                                resultMsg.sendToTarget()
                                return true
                            }
                        }
                        // The file itself: saved by Cinedor's downloader, with this page's cookies.
                        setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
                            if (started) return@setDownloadListener
                            val name = runCatching { URLUtil.guessFileName(url, contentDisposition, mimeType) }.getOrDefault("")
                            val ext = name.substringAfterLast('.', "").lowercase()
                            val headers = buildMap {
                                if (!userAgent.isNullOrBlank()) put("User-Agent", userAgent)
                                CookieManager.getInstance().getCookie(url)?.takeIf { it.isNotBlank() }?.let { put("Cookie", it) }
                                this@apply.url?.takeIf { it.startsWith("http") }?.let { put("Referer", it) }
                            }
                            val option = StreamOption(
                                // Server 4's 18+ pages (".xdl.") are not Server 3: their files have no voice line.
                                id = if (file.pageUrl.contains(".xdl.", true)) "s4_dl" else "s3_dl", label = file.quality, quality = file.quality, url = url,
                                format = if (ext in setOf("mkv", "webm", "mov", "mp4")) ext.uppercase() else "MP4",
                                headers = headers
                            )
                            val path = enqueueVideoDownloadFile(context, file.title, option, file.posterUrl)
                            if (path != null) {
                                started = true
                                DownloadNotifier.ensureRunning(context)
                                Toast.makeText(context, "ডাউনলোড শুরু হয়েছে — Me > Downloads এ দেখুন", Toast.LENGTH_LONG).show()
                                close()
                            } else {
                                Toast.makeText(context, "ডাউনলোড শুরু করা গেল না", Toast.LENGTH_SHORT).show()
                            }
                        }
                        loadUrl(file.pageUrl)
                        web = this
                    }
                },
                onRelease = { w ->
                    if (web === w) web = null
                    w.stopLoading()
                    w.destroy()
                },
                modifier = Modifier.fillMaxWidth().weight(1f)
            )
        }
    }
}

/** The Server 3 file being fetched through the site's pages (one at a time), shown by [SiteDownloadHost]. */
object SiteDownloads {
    var open by mutableStateOf<SiteFile?>(null)
}

/** Placed once at the app's root, so the page stays open even when the sheet that opened it closes. */
@Composable
fun SiteDownloadHost() {
    SiteDownloads.open?.let { f -> SiteDownloadDialog(f) { SiteDownloads.open = null } }
}
