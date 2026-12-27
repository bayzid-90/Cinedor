package com.example.music

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.ui.screens.MusicPlayerPage

/**
 * YouTube songs in YouTube's own embedded player, with our buttons beside it (never over it).
 * [queue] is played from [start]; with an empty queue the [playlistId] plays by itself. The song
 * plays while this page is open: YouTube does not allow it with the screen off.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun YouTubePlayerScreen(queue: List<Track>, start: Int, playlistId: String?, playlistTitle: String = "", onClose: () -> Unit) {
    val context = LocalContext.current
    var index by remember { mutableIntStateOf(start.coerceIn(0, (queue.size - 1).coerceAtLeast(0))) }
    var webView by remember { mutableStateOf<WebView?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    var state by remember { mutableIntStateOf(-1) }
    var at by remember { mutableLongStateOf(0L) }
    var length by remember { mutableLongStateOf(0L) }
    var failed by remember { mutableIntStateOf(0) }
    val main = remember { Handler(Looper.getMainLooper()) }
    val current = queue.getOrNull(index)

    BackHandler(onBack = onClose)
    LaunchedEffect(Unit) { MusicPlayer.pauseForVideo() }
    LaunchedEffect(current?.id) { current?.let { MusicLibrary.played(context, it) } }

    fun js(code: String) { webView?.evaluateJavascript(code, null) }
    fun playAt(i: Int) {
        if (queue.isEmpty()) return
        index = i.mod(queue.size)
        note = null; at = 0; length = 0; state = 3
        js("loadVid('${queue[index].youTubeId}')")
    }

    val bridge = remember {
        object {
            @JavascriptInterface
            fun state(s: Int) {
                main.post {
                    state = s
                    if (s == 1) { failed = 0; note = null }
                    // 0 = ended: next song in our list (playlists move on by themselves).
                    if (s == 0 && queue.isNotEmpty()) playAt(index + 1)
                }
            }

            @JavascriptInterface
            fun time(now: Double, all: Double) { main.post { at = (now * 1000).toLong(); length = (all * 1000).toLong() } }

            @JavascriptInterface
            fun error(code: Int) {
                main.post {
                    failed++
                    // Not every song may be played outside YouTube: go on, but never round and round.
                    if (queue.size > 1 && failed < minOf(6, queue.size)) { note = "This song only plays on YouTube. Trying the next one…"; main.postDelayed({ if (webView != null) playAt(index + 1) }, 1200) }
                    else { note = "This song does not play here right now."; state = 2 }
                }
            }
        }
    }

    val html = remember { youTubePage(current?.youTubeId.orEmpty(), playlistId.takeIf { queue.isEmpty() }) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val o = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_STOP) js("pauseVid()") }
        owner.lifecycle.addObserver(o)
        onDispose {
            owner.lifecycle.removeObserver(o)
            main.removeCallbacksAndMessages(null)
            webView?.apply { stopLoading(); loadUrl("about:blank"); destroy() }
            webView = null
        }
    }

    MusicPlayerPage(
        track = current ?: Track("", playlistTitle.ifBlank { "YouTube" }, "YouTube", "", ""), wide = true,
        playing = state == 1 || state == 3, busy = state == 3 && at == 0L, positionMs = at, durationMs = length,
        onSeek = { at = it; js("seekVid(${it / 1000})") }, onToggle = { js(if (state == 1 || state == 3) "pauseVid()" else "playVid()") },
        onPrevious = { if (queue.isEmpty()) js("prevVid()") else playAt(index - 1) }, onNext = { if (queue.isEmpty()) js("nextVid()") else playAt(index + 1) },
        onClose = onClose, next = queue.getOrNull(index + 1), note = note
    ) {
        AndroidView(
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.mediaPlaybackRequiresUserGesture = false
                    setBackgroundColor(android.graphics.Color.BLACK)
                    webChromeClient = WebChromeClient()
                    webViewClient = WebViewClient()
                    addJavascriptInterface(bridge, "Cinedor")
                    // An https origin, so YouTube allows the embedded player.
                    loadDataWithBaseURL("https://cinedor.vercel.app/", html, "text/html", "utf-8", null)
                    webView = this
                }
            },
            modifier = Modifier.fillMaxSize()
        )
    }
}

internal fun youTubePage(first: String, playlist: String?): String {
    val id = first.takeIf { it.matches(Regex("[A-Za-z0-9_-]{6,20}")) }
    val list = playlist?.takeIf { it.matches(Regex("[A-Za-z0-9_-]{6,60}")) }
    return """
    <!DOCTYPE html><html><head><meta name="viewport" content="width=device-width,initial-scale=1">
    <style>html,body{margin:0;padding:0;height:100%;background:#000;overflow:hidden}#p{width:100%;height:100%}</style></head>
    <body><div id="p"></div>
    <script src="https://www.youtube.com/iframe_api"></script>
    <script>
    var player, want = null;
    function ok(){ return player && player.loadVideoById; }
    function onYouTubeIframeAPIReady(){
      player = new YT.Player('p', {
        width:'100%', height:'100%', ${if (id != null) "videoId:'$id'," else ""}
        playerVars:{autoplay:1, playsinline:1, rel:0, fs:0${if (list != null) ", listType:'playlist', list:'$list'" else ""}},
        events:{
          onReady:function(e){ if(want){ e.target.loadVideoById(want); want = null; } else e.target.playVideo(); },
          onStateChange:function(e){ Cinedor.state(e.data); },
          onError:function(e){ Cinedor.error(e.data); }
        }
      });
    }
    setInterval(function(){ if(ok() && player.getDuration) Cinedor.time(player.getCurrentTime() || 0, player.getDuration() || 0); }, 500);
    function loadVid(id){ if(ok()) player.loadVideoById(id); else want = id; }
    function playVid(){ if(ok()) player.playVideo(); }
    function pauseVid(){ if(ok()) player.pauseVideo(); }
    function seekVid(s){ if(ok()) player.seekTo(s, true); }
    function nextVid(){ if(ok()) player.nextVideo(); }
    function prevVid(){ if(ok()) player.previousVideo(); }
    </script></body></html>
    """.trimIndent()
}
