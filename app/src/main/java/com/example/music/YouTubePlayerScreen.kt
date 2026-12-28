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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.ui.screens.MusicFloating
import com.example.ui.screens.MusicPlayerPage
import kotlin.math.roundToInt

/** The YouTube songs that are on: [queue] from [start], or with an empty queue the [playlistId] by itself. */
data class YtOpen(val queue: List<Track>, val start: Int, val playlistId: String?, val title: String, val turn: Int = 0)

/**
 * One YouTube player for the whole app: the big page, and after Back a capsule with the video above it over whatever page is open. YouTube
 * wants its video to be seen while it plays, so it is never hidden; it ends when a film starts.
 */
object MusicStage {
    var open by mutableStateOf<YtOpen?>(null)
        private set
    var big by mutableStateOf(false)
        private set
    /** A video over the whole phone, lying on its side. */
    var full by mutableStateOf(false)
    /** Where the person pulled the small song to. */
    var spot by mutableStateOf<androidx.compose.ui.geometry.Offset?>(null)
    private var turns = 0
    var shuffle by mutableStateOf(false)
        private set
    var repeatOne by mutableStateOf(false)
        private set
    /** The list as it was before it was mixed. */
    private var plain: List<Track> = emptyList()
    internal var hush: (() -> Unit)? = null

    fun pause() { hush?.invoke() }
    fun toggleRepeat() { repeatOne = !repeatOne }
    /** Mixes the songs that come after [now], or puts all back in their order. */
    fun toggleShuffle(now: Track?) {
        val o = open ?: return; if (o.queue.isEmpty()) return
        shuffle = !shuffle
        if (shuffle) plain = o.queue
        open = o.copy(queue = if (shuffle) listOfNotNull(now) + o.queue.filter { it.id != now?.id }.shuffled() else plain)
    }

    fun play(queue: List<Track>, start: Int, playlistId: String? = null, title: String = "") { shuffle = false; repeatOne = false; open = YtOpen(queue, start, playlistId, title, ++turns); big = true }
    fun shrink() { big = false; full = false }
    fun grow() { if (open != null) big = true }
    fun close() { open = null; big = false; full = false }
}

/** Shows [MusicStage]; [bottom] is the room for the page's own menu. [atTop]: the page has its writing field at the bottom. */
@Composable
fun MusicStageHost(bottom: Dp, atTop: Boolean = false) {
    DisposableEffect(Unit) { onDispose { MusicStage.close() } }
    val open = MusicStage.open ?: return
    // Another song goes into the same player; only a playlist, which plays by itself, needs its own.
    key(if (open.queue.isEmpty()) open.playlistId else "songs") { YouTubePlayerScreen(open, MusicStage.big, bottom, atTop) }
}

/** YouTube's own embedded player with our buttons beside it (never over it). It stops with the screen off: YouTube does not allow more. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun YouTubePlayerScreen(open: YtOpen, big: Boolean, bottom: Dp, atTop: Boolean) {
    val queue = open.queue
    val context = LocalContext.current
    var index by remember { mutableIntStateOf(open.start.coerceIn(0, (queue.size - 1).coerceAtLeast(0))) }
    var webView by remember { mutableStateOf<WebView?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    var state by remember { mutableIntStateOf(-1) }
    var at by remember { mutableLongStateOf(0L) }
    var length by remember { mutableLongStateOf(0L) }
    var loaded by remember { mutableFloatStateOf(0f) }
    var failed by remember { mutableIntStateOf(0) }
    val main = remember { Handler(Looper.getMainLooper()) }
    var turn by remember { mutableIntStateOf(open.turn) }
    val current = queue.getOrNull(if (turn == open.turn) index else open.start)

    if (big) BackHandler { if (MusicStage.full) MusicStage.full = false else MusicStage.shrink() }
    LaunchedEffect(open.turn) { MusicPlayer.stop() }
    LaunchedEffect(current?.id) { current?.let { if (it.isVideo) YouTubeLibrary.watched(context, it) else MusicLibrary.played(context, it) } }

    fun js(code: String) { webView?.evaluateJavascript(code, null) }
    // The page's own script calls back into this, so it always asks for the songs that are on now.
    fun songs() = MusicStage.open?.queue.orEmpty()
    fun current0() = songs().getOrNull(index)
    fun playAt(i: Int) {
        val q = songs(); if (q.isEmpty()) return
        index = i.mod(q.size)
        note = null; at = 0; length = 0; loaded = 0f; state = 3
        js("loadVid('${q[index].youTubeId}')")
    }
    // A song picked while the small one plays: the same song goes on, another one takes its place.
    var heard by remember { mutableStateOf(current?.id) }
    LaunchedEffect(open.turn) {
        if (turn == open.turn) return@LaunchedEffect
        turn = open.turn; main.removeCallbacksAndMessages(null); failed = 0
        if (queue.getOrNull(open.start)?.id == heard) { index = open.start; js("playVid()") } else playAt(open.start)
    }
    SideEffect { if (turn == open.turn) heard = current?.id }

    val bridge = remember {
        object {
            @JavascriptInterface
            fun state(s: Int) {
                main.post {
                    state = s
                    if (s == 1) { failed = 0; note = null }
                    // 0 = ended: next song in our list (playlists move on by themselves).
                    if (s == 0 && !SleepTimer.songEnded() && songs().isNotEmpty()) playAt(if (MusicStage.repeatOne) index else index + 1)
                }
            }

            @JavascriptInterface
            fun time(now: Double, all: Double, part: Double) { main.post { loaded = part.toFloat(); at = (now * 1000).toLong(); length = (all * 1000).toLong() } }

            @JavascriptInterface
            fun error(code: Int) {
                main.post {
                    failed++
                    if (current0()?.isVideo == true) { note = CLOSED; state = 2; return@post }
                    // Not every song may be played outside YouTube: go on, but never round and round.
                    if (songs().size > 1 && failed < minOf(6, songs().size)) { note = "This song only plays on YouTube. Trying the next one…"; main.postDelayed({ if (webView != null) playAt(index + 1) }, 1200) }
                    else { note = "This song does not play here right now."; state = 2 }
                }
            }
        }
    }

    val html = remember { youTubePage(current?.youTubeId.orEmpty(), open.playlistId.takeIf { queue.isEmpty() }) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val quiet = { js("pauseVid()") }; MusicStage.hush = quiet
        val o = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_STOP) js("pauseVid()") }
        owner.lifecycle.addObserver(o)
        onDispose {
            owner.lifecycle.removeObserver(o)
            if (MusicStage.hush === quiet) MusicStage.hush = null
            main.removeCallbacksAndMessages(null)
            webView?.apply { stopLoading(); loadUrl("about:blank"); destroy() }
            webView = null
        }
    }

    val track = current ?: Track("", open.title.ifBlank { "YouTube" }, "YouTube", "", "")
    val playing = state == 1 || state == 3
    val busy = state == 3 && at == 0L
    val toggle = { js(if (playing) "pauseVid()" else "playVid()") }
    val next = { if (queue.isEmpty()) js("nextVid()") else playAt(index + 1) }

    // The page and the card only say where the video belongs: it is one and the same all the time, so nothing starts again.
    var stage by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var place by remember { mutableStateOf(Rect.Zero) }
    val spot = Modifier.fillMaxSize().onGloballyPositioned { c -> stage?.takeIf { it.isAttached }?.let { place = it.localBoundingBoxOf(c, false) } }
    Box(Modifier.fillMaxSize().onPlaced { stage = it }) {
        val rest = remember(queue, index) { if (queue.size < 2) emptyList() else (1 until queue.size).map { queue[(index + it) % queue.size] } }
        val pick = { t: Track -> queue.indexOfFirst { it.id == t.id }.takeIf { it >= 0 }?.let(::playAt); Unit }
        val side = androidx.compose.ui.platform.LocalConfiguration.current.let { it.screenWidthDp > it.screenHeightDp && it.screenHeightDp < 560 }
        if (big && track.isVideo && (MusicStage.full || side)) { com.example.ui.screens.WholeScreen(); Box(Modifier.fillMaxSize().background(Color.Black)) { Box(spot) } }
        else if (big && track.isVideo) com.example.ui.screens.VideoPage(track, note, rest, pick) { Box(spot) }
        else if (big) MusicPlayerPage(
            track = track, wide = true, bufferedMs = (loaded * length).toLong(), playing = playing, busy = busy, positionMs = at, durationMs = length,
            onSeek = { at = it; js("seekVid(${it / 1000})") }, onToggle = toggle,
            onPrevious = { if (queue.isEmpty()) js("prevVid()") else playAt(index - 1) }, onNext = next,
            onClose = { MusicStage.shrink() }, note = note, onSmall = { MusicStage.shrink() },
            upNext = rest, onPick = pick,
            shuffle = MusicStage.shuffle.takeIf { queue.size > 2 }, onShuffle = {
                val now = current; MusicStage.toggleShuffle(now)
                index = songs().indexOfFirst { it.id == now?.id }.coerceAtLeast(0)
            },
            repeat = if (queue.isEmpty()) null else if (MusicStage.repeatOne) 1 else 0, onRepeat = { MusicStage.toggleRepeat() }
        ) { Box(spot) }
        else MusicFloating(track, playing, busy, at, length, note, toggle, { MusicStage.grow() }, { MusicStage.close() }, bottom, atTop) { Box(spot) }
        if (place.width > 1f && place.height > 1f) Box(
            Modifier.layout { m, _ ->
                val p = m.measure(Constraints.fixed(place.width.roundToInt(), place.height.roundToInt()))
                layout(p.width, p.height) { p.place(place.left.roundToInt(), place.top.roundToInt()) }
            }.clip(RoundedCornerShape(if (big && track.isVideo && (MusicStage.full || side)) 0.dp else if (big) 28.dp else 20.dp)).background(Color.Black).testTag("music_video")
        ) {
            AndroidView(
                factory = { ctx ->
                    WebView(ctx).apply {
                        // Without its own size the page inside is laid out with no height: the song is heard, the video is not seen.
                        layoutParams = android.view.ViewGroup.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT)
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
}

/** Said under a video that its owner lets play on YouTube only; the page then shows a button to YouTube. */
internal const val CLOSED = "This video only plays on YouTube."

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
    setInterval(function(){ if(ok() && player.getDuration) Cinedor.time(player.getCurrentTime() || 0, player.getDuration() || 0, (player.getVideoLoadedFraction && player.getVideoLoadedFraction()) || 0); }, 500);
    function loadVid(id){ if(ok()) player.loadVideoById(id); else want = id; }
    function playVid(){ if(ok()) player.playVideo(); }
    function pauseVid(){ if(ok()) player.pauseVideo(); }
    function seekVid(s){ if(ok()) player.seekTo(s, true); }
    function nextVid(){ if(ok()) player.nextVideo(); }
    function prevVid(){ if(ok()) player.previousVideo(); }
    </script></body></html>
    """.trimIndent()
}
