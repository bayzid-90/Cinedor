package com.example.music

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage

private val YtRed = Color(0xFFFF0033)

/**
 * YouTube songs played with YouTube's own embedded player (as YouTube allows). [queue] is the
 * list to play from [start]; with an empty queue and a [playlistId] the player plays that
 * playlist by itself. YouTube songs play while this screen is open (YouTube's rule).
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun YouTubePlayerScreen(queue: List<YtVideo>, start: Int, playlistId: String?, playlistTitle: String = "", onClose: () -> Unit) {
    var index by remember { mutableIntStateOf(start.coerceIn(0, (queue.size - 1).coerceAtLeast(0))) }
    var webView by remember { mutableStateOf<WebView?>(null) }
    var errorText by remember { mutableStateOf<String?>(null) }
    val main = remember { Handler(Looper.getMainLooper()) }
    val current = queue.getOrNull(index)

    BackHandler(onBack = onClose)
    LaunchedEffect(Unit) { MusicPlayer.pauseForVideo() }

    fun playAt(i: Int) {
        if (queue.isEmpty()) return
        index = i.mod(queue.size)
        errorText = null
        webView?.evaluateJavascript("loadVid('${queue[index].id}')", null)
    }

    val bridge = remember {
        object {
            @JavascriptInterface
            fun state(s: Int) {
                // 0 = ended: next song in our list (playlists move on by themselves).
                if (s == 0 && queue.isNotEmpty()) main.post { playAt(index + 1) }
            }

            @JavascriptInterface
            fun error(code: Int) {
                main.post {
                    errorText = "এই গানটা YouTube অ্যাপের বাইরে চালানো যায় না, পরেরটা চলছে…"
                    if (queue.size > 1) main.postDelayed({ playAt(index + 1) }, 1500)
                }
            }
        }
    }

    val html = remember {
        val first = current?.id.orEmpty()
        val listVars = if (queue.isEmpty() && !playlistId.isNullOrBlank()) "listType:'playlist',list:'$playlistId'," else ""
        """
        <!DOCTYPE html><html><head><meta name="viewport" content="width=device-width,initial-scale=1">
        <style>html,body{margin:0;padding:0;height:100%;background:#000;overflow:hidden}#p{width:100%;height:100%}</style></head>
        <body><div id="p"></div>
        <script src="https://www.youtube.com/iframe_api"></script>
        <script>
        var player;
        function onYouTubeIframeAPIReady(){
          player = new YT.Player('p', {
            width:'100%', height:'100%', ${if (first.isNotBlank()) "videoId:'$first'," else ""}
            playerVars:{autoplay:1, playsinline:1, rel:0, modestbranding:1, $listVars},
            events:{
              onReady:function(e){ e.target.playVideo(); },
              onStateChange:function(e){ Cinedor.state(e.data); },
              onError:function(e){ Cinedor.error(e.data); }
            }
          });
        }
        function loadVid(id){ if(player && player.loadVideoById){ player.loadVideoById(id); } }
        </script></body></html>
        """.trimIndent()
    }

    DisposableEffect(Unit) {
        onDispose {
            webView?.apply { stopLoading(); loadUrl("about:blank"); destroy() }
            webView = null
        }
    }

    Box(Modifier.fillMaxSize().background(Color(0xFF050505))) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Close", tint = Color.White, modifier = Modifier.size(30.dp)) }
                Text(
                    playlistTitle.ifBlank { "YouTube Music" },
                    color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp,
                    modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Text(
                    "YouTube", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Black,
                    modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(YtRed).padding(horizontal = 7.dp, vertical = 3.dp)
                )
                Spacer(Modifier.width(10.dp))
            }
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
                modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f)
            )
            if (current != null) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(current.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(current.channel, color = Color(0xFFAAAAAA), fontSize = 13.sp, maxLines = 1)
                    }
                    IconButton(onClick = { playAt(index - 1) }) { Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous", tint = Color.White, modifier = Modifier.size(32.dp)) }
                    IconButton(onClick = { playAt(index + 1) }) { Icon(Icons.Rounded.SkipNext, contentDescription = "Next", tint = Color.White, modifier = Modifier.size(32.dp)) }
                }
            }
            errorText?.let { Text(it, color = Color(0xFFFFB4B4), fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp)) }
            if (queue.isEmpty()) {
                Text(
                    "Playlist চলছে। পরের গানে যেতে ভিডিওর ভেতরের বাটন ব্যবহার করুন।",
                    color = Color(0xFFAAAAAA), fontSize = 12.sp, modifier = Modifier.padding(16.dp)
                )
            } else {
                Text("Up next", color = Color(0xFFAAAAAA), fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
                    itemsIndexed(queue, key = { i, v -> "yq_${i}_${v.id}" }) { i, v ->
                        Row(
                            Modifier.fillMaxWidth().clickable { playAt(i) }
                                .background(if (i == index) YtRed.copy(alpha = 0.14f) else Color.Transparent)
                                .padding(horizontal = 16.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            AsyncImage(
                                model = v.thumb, contentDescription = null, contentScale = ContentScale.Crop,
                                modifier = Modifier.width(96.dp).height(54.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF1A1A1A))
                            )
                            Column(Modifier.weight(1f)) {
                                Text(v.title, color = if (i == index) YtRed else Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(v.channel, color = Color(0xFFAAAAAA), fontSize = 11.5.sp, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }
}
