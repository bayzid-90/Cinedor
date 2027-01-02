package com.example.ui.components

import android.annotation.SuppressLint
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBackIos
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import com.example.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.example.data.model.StreamOption
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.webkit.JavaScriptReplyProxy
import com.example.ui.theme.CinedorGradientColors
import com.example.ui.theme.CrimsonPrimary
import com.example.ui.theme.MediaBackground as ObsidianBackground
import com.example.ui.theme.MediaTextPrimary as TextPrimary
import com.example.ui.theme.MediaTextSecondary as TextSecondary
import kotlinx.coroutines.delay

/** How long a Server 3 video stays silent at its start (the site's voice line there). */
const val SERVER3_SILENT_MS = SilentStart.MS

/** Name of the message channel between the page's frames and the app. */
private const val PORT = "CinedorS3Port"

/**
 * Runs at the start of the player page AND of every frame inside it (the video sits in the video
 * host's frame).
 *  - Silent start: each <video> is muted while inside its first [SERVER3_SILENT_MS] (also after a
 *    jump back to the start), then its sound comes back. A video the viewer muted stays muted.
 *  - The video (or, in the outer page, the frame holding it) fills the screen and everything else
 *    of the site is hidden: the app's own player controls sit on top.
 *  - Through [PORT] the frame with the video tells the app its state (time, length, playing,
 *    loading) and takes the app's commands (play / pause, seek, speed, fit).
 */
private fun pageScript(silentMs: Long): String = """
(function(){
  if (window.__cdS3) return; window.__cdS3 = true;
  var MS = $silentMs, top = (window === window.top), cur = null, port = null;
  function imp(el, k, v){ try { el.style.setProperty(k, v, 'important'); } catch (e) {} }
  // Shows only this element, over the whole screen.
  function only(el){
    if (!el || !document.body) return;
    imp(el,'position','fixed'); imp(el,'left','0'); imp(el,'top','0'); imp(el,'width','100vw'); imp(el,'height','100vh');
    imp(el,'max-width','none'); imp(el,'max-height','none'); imp(el,'margin','0'); imp(el,'border','0');
    imp(el,'z-index','2147483647'); imp(el,'background','#000'); imp(el,'visibility','visible'); imp(el,'opacity','1');
    for (var n = el; n && n.parentElement; n = n.parentElement) {
      var p = n.parentElement, c = p.children;
      for (var i = 0; i < c.length; i++) if (c[i] !== n && !/^(SCRIPT|STYLE|LINK)$/.test(c[i].tagName)) { imp(c[i],'visibility','hidden'); imp(c[i],'pointer-events','none'); }
      imp(p,'visibility','visible'); imp(p,'transform','none'); imp(p,'filter','none'); imp(p,'background','#000');
    }
  }
  function watch(v){
    if (!v || v.__cdQ) return; v.__cdQ = true;
    var ours = false;
    function check(){
      try {
        if (v.currentTime * 1000 < MS) { if (!v.muted) { v.muted = true; ours = true; } }
        else if (ours) { ours = false; v.muted = false; }
      } catch (e) {}
    }
    ['play','playing','seeking','seeked','loadedmetadata','loadeddata','timeupdate'].forEach(function(e){ v.addEventListener(e, check, true); });
    ['loadeddata','canplay'].forEach(function(e){ v.addEventListener(e, function(){ if (!v.__cdGo) { v.__cdGo = true; var r = v.play(); if (r && r.catch) r.catch(function(){}); } }, true); });
    check();
  }
  function videos(){ return document.getElementsByTagName('video'); }
  function pick(){
    var l = videos(), best = null;
    for (var i = 0; i < l.length; i++) { watch(l[i]); if (!best || (l[i].duration || 0) > (best.duration || 0)) best = l[i]; }
    return best;
  }
  var play = HTMLMediaElement.prototype.play;
  HTMLMediaElement.prototype.play = function(){ if (this.tagName === 'VIDEO') watch(this); return play.apply(this, arguments); };
  document.addEventListener('play', function(e){ if (e.target && e.target.tagName === 'VIDEO') watch(e.target); }, true);
  document.addEventListener('visibilitychange', function(){
    if (document.hidden) { var l = videos(); for (var i = 0; i < l.length; i++) try { l[i].pause(); } catch (e) {} }
  });
  function onCmd(m){
    var v = cur; if (!v) return;
    try {
      var c = JSON.parse(m.data);
      if (c.op === 'toggle') { if (v.paused || v.ended) v.play(); else v.pause(); }
      else if (c.op === 'play') v.play();
      else if (c.op === 'pause') v.pause();
      else if (c.op === 'seek') v.currentTime = Math.max(0, c.ms / 1000);
      else if (c.op === 'rate') v.playbackRate = c.v;
      else if (c.op === 'fit') { imp(v,'object-fit',c.fit); imp(v,'transform','scale(' + c.scale + ')'); }
    } catch (e) {}
  }
  // The app's channel (it may appear a moment after this script starts).
  function link(){ if (!port && window.$PORT) { port = window.$PORT; port.onmessage = onCmd; } return port; }
  var tried = false, born = Date.now();
  var told = false;
  function tick(){
    link();
    var v = pick();
    if (v) {
      cur = v; try { v.controls = false; } catch (e) {}
      only(v); if (!v.style.objectFit) imp(v,'object-fit','contain');
      if (port) {
        var buf = 0; try { if (v.buffered.length) buf = v.buffered.end(v.buffered.length - 1); } catch (e) {}
        var d = isFinite(v.duration) ? v.duration : 0;
        port.postMessage(JSON.stringify({ t: Math.floor(v.currentTime * 1000), d: Math.floor(d * 1000), b: Math.floor(buf * 1000),
          p: !v.paused && !v.ended, w: !v.paused && v.readyState < 3, end: v.ended, e: v.error ? v.error.code : 0 }));
      }
      return;
    }
    if (top) {
      // The outer page: the frame holding the video fills the screen.
      var f = document.getElementsByTagName('iframe'), big = null, area = 0;
      for (var i = 0; i < f.length; i++) { var r = f[i].getBoundingClientRect(), a = r.width * r.height; if (a >= area) { area = a; big = f[i]; } }
      if (big) only(big);
    } else if (!told && port && Date.now() - born > 4000 && document.body &&
               /file (was )?not found|video not found|has been (removed|deleted)|no longer available/i.test(document.body.innerText || '')) {
      // The video host says the file is gone: the app tries another quality at once.
      told = true; port.postMessage(JSON.stringify({ nf: 1 }));
    } else if (!tried && Date.now() - born > 2500) {
      // A player that waits for a tap before it makes its video: tap its play button once.
      tried = true;
      var b = document.querySelector('.vjs-big-play-button,.plyr__control--overlaid,.jw-icon-display,.art-control-play,.play-button,.btn-play,#play,[aria-label="Play"],button[title="Play"]');
      if (b) try { b.click(); } catch (e) {}
    }
  }
  try { new MutationObserver(function(){ pick(); }).observe(document, { childList: true, subtree: true }); } catch (e) {}
  setInterval(tick, 400);
})();
""".trimIndent()

/**
 * Player for Server 3 links. The site gives no video file, only its player page: that page plays
 * in a web view under the app's own player (the same controls, loading circle, error box, next
 * episode and resume as every other video). The site's own buttons are hidden. Links of
 * whole-season files can't be played: for those the site's download pages are offered.
 *
 * On a phone whose web view can't pass messages to the app (very old), the site's own player is
 * shown with the app's back / quality / full-screen bar on top.
 */
@SuppressLint("SetJavaScriptEnabled", "RequiresFeature")
@Composable
fun WebPagePlayer(
    title: String,
    stream: StreamOption,
    streams: List<StreamOption>,
    initialPositionMs: Long,
    isFullscreen: Boolean,
    onBack: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onSelectStream: (StreamOption) -> Unit,
    onProgressUpdate: (positionMs: Long, durationMs: Long) -> Unit,
    nextEpisodeLabel: String?,
    onNextEpisode: (() -> Unit)?,
    modifier: Modifier = Modifier,
    /** "S1 E5" from the tap until that episode runs: Next is locked and the wheel names it. */
    episodeComing: String? = null,
    /** Its links aren't here yet: the last episode stands still. */
    oldVideoStops: Boolean = false,
    onEpisodeStarted: () -> Unit = {},
    onStreamExhausted: (StreamOption, Int?) -> Boolean = { _, _ -> false },
    dubLanguages: List<String> = emptyList(),
    currentDub: String = "Original",
    onPickDub: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestProgress by rememberUpdatedState(onProgressUpdate)
    val latestFullscreen by rememberUpdatedState(isFullscreen)
    val latestToggle by rememberUpdatedState(onToggleFullscreen)
    val latestNext by rememberUpdatedState(onNextEpisode)
    val latestExhausted by rememberUpdatedState(onStreamExhausted)
    val playable = remember(streams) { streams.filter { it.url.startsWith("http") } }
    val canTalk = remember { runCatching { WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER) }.getOrDefault(false) }

    var webView by remember { mutableStateOf<WebView?>(null) }
    // The frame that has the video (commands go there).
    var port by remember(stream.url) { mutableStateOf<JavaScriptReplyProxy?>(null) }
    var reload by remember(stream.url) { mutableIntStateOf(0) }
    var isPlaying by remember(stream.url) { mutableStateOf(false) }
    var isBuffering by remember(stream.url, reload) { mutableStateOf(true) }
    var positionMs by remember(stream.url) { mutableLongStateOf(initialPositionMs.coerceAtLeast(0L)) }
    var durationMs by remember(stream.url) { mutableLongStateOf(0L) }
    var bufferedMs by remember(stream.url) { mutableLongStateOf(0L) }
    var videoEnded by remember(stream.url) { mutableStateOf(false) }
    var gotVideo by remember(stream.url, reload) { mutableStateOf(false) }
    var resumed by remember(stream.url) { mutableStateOf(initialPositionMs <= 5_000L) }
    var error by remember(stream.url, reload) { mutableStateOf<String?>(null) }
    // The site's own player, shown when the app's controls can't drive it.
    var sitePlayer by remember(stream.url) { mutableStateOf(!canTalk) }
    var speed by remember { mutableFloatStateOf(1f) }
    var resize by remember { mutableStateOf(VideoResizeOption.FIT) }
    var lastSaved by remember(stream.url) { mutableLongStateOf(0L) }

    fun send(op: String, vararg kv: Pair<String, Any>) {
        val o = org.json.JSONObject().put("op", op)
        kv.forEach { (k, v) -> o.put(k, v) }
        runCatching { port?.postMessage(o.toString()) }
    }
    fun seekTo(ms: Long) {
        val c = if (durationMs > 0L) ms.coerceIn(0L, durationMs) else ms.coerceAtLeast(0L)
        send("seek", "ms" to c)
        positionMs = c
        videoEnded = false
    }
    fun failed() {
        // Another quality of the same title first; the error box only when none is left.
        if (error == null && !latestExhausted(stream, 404)) error = "এই ভিডিওটা এখন চলছে না"
    }

    // The mini player's bar and its button act on this page's video.
    DisposableEffect(stream.url, reload) {
        PipState.togglePlay = { if (videoEnded) { seekTo(0L); send("play") } else send("toggle") }
        PipState.position = { positionMs }
        PipState.duration = { durationMs }
        PipState.watching = { gotVideo && isPlaying && !videoEnded && error == null }
        onDispose {
            PipState.videoPlaying = false
            PipState.togglePlay = null
            PipState.position = null
            PipState.duration = null
            PipState.watching = null
        }
    }
    androidx.compose.runtime.SideEffect { PipState.failed = error != null }
    // A new video: pause Cinedor Music so both don't play together.
    LaunchedEffect(title) { com.example.music.MusicPlayer.pauseForVideo() }
    // Some players make their video only after a tap on their own Play button, which the app's
    // controls would cover. No video after 6 s: the app's controls step aside so that button can be
    // tapped (pop-ups and other sites stay blocked); they come back as soon as the video starts.
    var needTap by remember(stream.url, reload) { mutableStateOf(false) }
    LaunchedEffect(stream.url, reload, sitePlayer) {
        if (sitePlayer || !stream.url.startsWith("http")) return@LaunchedEffect
        delay(6_000)
        if (!gotVideo) needTap = true
    }
    // No video after 45 s (even with a tap): the link is dead (the site says "File not found") or the site is down.
    LaunchedEffect(stream.url, reload, sitePlayer) {
        if (sitePlayer || !stream.url.startsWith("http")) return@LaunchedEffect
        delay(45_000)
        if (!gotVideo) failed()
    }
    // The picked speed stays when the video's frame changes.
    LaunchedEffect(port) { if (port != null && speed != 1f) send("rate", "v" to speed.toDouble()) }

    DisposableEffect(lifecycleOwner, webView) {
        val obs = LifecycleEventObserver { _, e ->
            val wv = webView ?: return@LifecycleEventObserver
            when (e) {
                Lifecycle.Event.ON_PAUSE -> wv.onPause()
                Lifecycle.Event.ON_RESUME -> wv.onResume()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    Box(modifier.background(Color.Black)) {
        if (stream.url.startsWith("http")) {
            key(stream.url, reload) {
                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            setBackgroundColor(android.graphics.Color.BLACK)
                            keepScreenOn = true
                            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                            settings.apply {
                                javaScriptEnabled = true
                                domStorageEnabled = true
                                mediaPlaybackRequiresUserGesture = false
                                // Pop-ups (ads) open nothing.
                                setSupportMultipleWindows(false)
                                javaScriptCanOpenWindowsAutomatically = false
                                allowFileAccess = false
                                allowContentAccess = false
                            }
                            if (canTalk) {
                                runCatching {
                                    WebViewCompat.addWebMessageListener(this, PORT, setOf("*")) { _, message, _, _, reply ->
                                        val j = runCatching { org.json.JSONObject(message.data ?: "") }.getOrNull() ?: return@addWebMessageListener
                                        // A frame saying the file is gone (and no film found elsewhere).
                                        if (j.has("nf")) { if (!gotVideo) failed(); return@addWebMessageListener }
                                        val d = j.optLong("d")
                                        // The frame with the longest video is the film (not an ad clip).
                                        if (port !== reply && (port == null || d >= durationMs)) port = reply
                                        if (port !== reply) return@addWebMessageListener
                                        gotVideo = true
                                        if (j.optInt("e") > 0) { failed(); return@addWebMessageListener }
                                        positionMs = j.optLong("t")
                                        if (d > 0L) durationMs = d
                                        bufferedMs = j.optLong("b")
                                        isPlaying = j.optBoolean("p")
                                        isBuffering = j.optBoolean("w") || d <= 0L
                                        videoEnded = j.optBoolean("end")
                                        PipState.videoPlaying = isPlaying
                                        if (!resumed && d > 0L) {
                                            resumed = true
                                            if (d > initialPositionMs + 5_000L) seekTo(initialPositionMs)
                                        }
                                        val now = System.currentTimeMillis()
                                        if (isPlaying && d > 0L && positionMs > 0L && now - lastSaved >= 10_000L) {
                                            lastSaved = now
                                            latestProgress(positionMs, d)
                                        }
                                    }
                                }.onFailure { sitePlayer = true }
                            }
                            // Silent start, full-screen video, the app's controls: in place before the page loads, in every frame.
                            if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
                                runCatching { WebViewCompat.addDocumentStartJavaScript(this, pageScript(SERVER3_SILENT_MS), setOf("*")) }
                                    .onFailure { sitePlayer = true }
                            } else sitePlayer = true
                            webViewClient = object : WebViewClient() {
                                // The page stays the player: a tap on an ad never takes the viewer to another site.
                                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                    if (request == null || !request.isForMainFrame) return false
                                    return request.url.host.orEmpty() != Uri.parse(stream.url).host.orEmpty()
                                }
                            }
                            webChromeClient = object : WebChromeClient() {
                                // The site's own full-screen button: the app goes full screen instead.
                                override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                                    if (!latestFullscreen) latestToggle()
                                    callback?.onCustomViewHidden()
                                }
                            }
                            loadUrl(stream.url)
                            webView = this
                        }
                    },
                    onRelease = { wv ->
                        if (webView === wv) webView = null
                        port = null
                        wv.stopLoading()
                        wv.loadUrl("about:blank")
                        wv.destroy()
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
        } else {
            SeasonFilesPanel(stream, streams) { f ->
                SiteDownloads.open = SiteFile(title.substringBefore(" • "), f.label.substringBefore(" • "), f.downloadPage)
            }
        }

        val small = PipState.inPip || PipState.inAppMini
        val playing = stream.url.startsWith("http")
        val ours = playing && !sitePlayer && (gotVideo || !needTap)

        // Another episode was picked: this one stops at the tap, not when the new links are here.
        LaunchedEffect(oldVideoStops) { if (oldVideoStops) send("pause") }
        LaunchedEffect(stream.url, isBuffering, error != null, episodeComing, oldVideoStops) {
            if (episodeComing != null && !oldVideoStops && (gotVideo && !isBuffering || error != null)) onEpisodeStarted()
        }

        // The credits are running: the controls show the big Next Episode button.
        val inCredits by remember(stream.url) {
            androidx.compose.runtime.derivedStateOf { durationMs > 180_000L && durationMs - positionMs in 1L..60_000L }
        }

        // Auto next episode: a 5-second countdown when an episode ends (Cancel stays on this one).
        if (ours && videoEnded && onNextEpisode != null && error == null && episodeComing == null) {
            var left by remember { mutableIntStateOf(5) }
            var cancelled by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) {
                while (left > 0) { delay(1_000); if (cancelled) return@LaunchedEffect; left -= 1 }
                if (!cancelled) latestNext?.invoke()
            }
            if (!cancelled && !PipState.inAppMini) {
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 18.dp, bottom = if (isFullscreen) 96.dp else 56.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(Color.Black.copy(alpha = 0.72f))
                        .glassSheen(0.6f)
                        .glassRim(RoundedCornerShape(22.dp))
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("পরের পর্ব ${nextEpisodeLabel.orEmpty()} শুরু হচ্ছে $left সেকেন্ডে", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "এখনই দেখুন", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.glassAccent(RoundedCornerShape(50)).clickable { cancelled = true; latestNext?.invoke() }
                                .padding(horizontal = 14.dp, vertical = 7.dp)
                        )
                        Text(
                            "বাতিল", color = Color.White, fontSize = 13.sp,
                            modifier = Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.18f)).clickable { cancelled = true }
                                .padding(horizontal = 14.dp, vertical = 7.dp)
                        )
                    }
                }
            }
        }

        if (ours && isBuffering && error == null || oldVideoStops) {
            Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(color = CrimsonPrimary, strokeWidth = 3.dp, modifier = Modifier.size(if (PipState.inAppMini) 24.dp else 38.dp))
                if (!PipState.inAppMini) Text(episodeComing?.let { "Loading $it…" } ?: "Cinedor Loading…", modifier = Modifier.padding(top = 8.dp), style = MaterialTheme.typography.labelLarge, color = Color.White)
            }
        }

        val err = error
        if (playing && err != null && !PipState.inAppMini && !oldVideoStops) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.84f)), contentAlignment = Alignment.Center) {
                Surface(shape = RoundedCornerShape(14.dp), color = ObsidianBackground.copy(alpha = 0.95f), modifier = Modifier.padding(horizontal = 24.dp)) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(err, style = MaterialTheme.typography.titleSmall, color = TextPrimary, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "অন্য কোয়ালিটি বা অন্য সার্ভার বেছে নিন, অথবা আবার চেষ্টা করুন।",
                            style = MaterialTheme.typography.labelSmall, color = TextSecondary, textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            GradientButton(Icons.Rounded.Refresh, "Retry") { reload += 1 }
                            if (stream.downloadPage.isNotBlank()) GradientButton(Icons.Rounded.Download, "Download") {
                                SiteDownloads.open = SiteFile(title.substringBefore(" • "), stream.quality, stream.downloadPage)
                            }
                        }
                    }
                }
            }
        }

        if (!small && ours && error == null) {
            CinedorPlayerControlsOverlay(
                nextEpisodeLabel = nextEpisodeLabel,
                onNextEpisode = onNextEpisode?.let { { latestNext?.invoke() } },
                inCredits = inCredits && !videoEnded,
                nextBusy = episodeComing,
                dubLanguages = dubLanguages,
                currentDub = currentDub,
                onPickDub = onPickDub,
                title = title,
                isPlaying = isPlaying,
                isBuffering = isBuffering || oldVideoStops,
                currentPositionMs = { positionMs },
                bufferedPositionMs = { bufferedMs },
                durationMs = durationMs,
                isFullscreen = isFullscreen,
                playbackSpeed = speed,
                resizeOption = resize,
                streams = playable,
                selectedStream = stream,
                captions = emptyList(),
                selectedCaption = null,
                onBack = onBack,
                onTogglePlayPause = {
                    if (videoEnded) { seekTo(0L); send("play") } else send("toggle")
                    isPlaying = !isPlaying
                },
                onSeekTo = { seekTo(it) },
                onSeekBy = { seekTo(positionMs + it) },
                onCycleSpeed = {
                    val list = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
                    speed = list[(list.indexOf(speed) + 1) % list.size]
                    send("rate", "v" to speed.toDouble())
                },
                onCycleResize = {
                    resize = resize.next()
                    val fit = when (resize) {
                        VideoResizeOption.FIT -> "contain"
                        VideoResizeOption.ZOOM, VideoResizeOption.CROP -> "cover"
                        VideoResizeOption.FILL -> "fill"
                    }
                    send("fit", "fit" to fit, "scale" to if (resize == VideoResizeOption.CROP) 1.3 else 1.0)
                },
                onToggleFullscreen = onToggleFullscreen,
                onSelectStream = onSelectStream,
                onSelectCaption = {},
                modifier = Modifier.fillMaxSize(),
                onHoldSpeed = { holding -> send("rate", "v" to (if (holding) 2.0 else speed.toDouble())) },
                onSetSpeed = { sp -> speed = sp; send("rate", "v" to sp.toDouble()) }
            )
        } else if (!small) {
            // The site's own player, the files list or the error box: the app's back / quality / full-screen bar on top.
            TopBar(title, stream, playable, isFullscreen, nextEpisodeLabel, onNextEpisode.takeIf { episodeComing == null }, onBack, onSelectStream, onToggleFullscreen,
                Modifier.align(Alignment.TopCenter))
            if (playing && needTap && !gotVideo && error == null) {
                Text(
                    "ভিডিও শুরু করতে মাঝখানের Play চাপুন",
                    color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 28.dp)
                        .clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.7f))
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
        }

        // "Resumed from 12:34 · Start over" for a few seconds when continuing a video.
        var showResume by remember(stream.url) { mutableStateOf(initialPositionMs > 10_000L) }
        LaunchedEffect(stream.url) { if (showResume) { delay(6000); showResume = false } }
        if (ours && showResume && error == null && !small) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 14.dp, bottom = if (isFullscreen) 86.dp else 64.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.Black.copy(alpha = 0.72f))
                    .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Resumed from ${formatPlayerTime(initialPositionMs)}", color = Color.White,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold))
                Spacer(Modifier.width(10.dp))
                Text(
                    "Start over", color = Color.White,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Black),
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(com.example.ui.theme.CinetorRed)
                        .clickable { showResume = false; seekTo(0L) }
                        .padding(horizontal = 12.dp, vertical = 5.dp)
                )
            }
        }
    }
}

/** The app's red gradient button (as in the player's error box). */
@Composable
private fun GradientButton(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, onClick: () -> Unit) {
    Surface(shape = RoundedCornerShape(10.dp), color = Color.Transparent, onClick = onClick) {
        Row(
            Modifier.background(Brush.horizontalGradient(CinedorGradientColors)).padding(horizontal = 16.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = TextPrimary, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(text, style = MaterialTheme.typography.labelLarge, color = TextPrimary)
        }
    }
}

/**
 * Files of a whole season (or of many episodes): the site plays single videos only, so these
 * are download only. Shown in the player's own box style, one row per file.
 */
@Composable
private fun SeasonFilesPanel(stream: StreamOption, streams: List<StreamOption>, onSave: (StreamOption) -> Unit) {
    val files = remember(streams, stream) {
        (listOf(stream) + streams).filter { it.url.isBlank() && it.downloadPage.isNotBlank() }.distinctBy { it.downloadPage }
    }
    Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
        Surface(
            shape = RoundedCornerShape(14.dp), color = ObsidianBackground.copy(alpha = 0.95f),
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 56.dp).widthIn(max = 420.dp)
        ) {
            Column(
                Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("এই সিজনের পর্বগুলো একসাথে ফাইলে আছে", style = MaterialTheme.typography.titleSmall, color = TextPrimary, textAlign = TextAlign.Center)
                Spacer(Modifier.height(4.dp))
                Text("এগুলো চালানো যায় না, শুধু ডাউনলোড করা যায়।", style = MaterialTheme.typography.labelSmall, color = TextSecondary, textAlign = TextAlign.Center)
                Spacer(Modifier.height(6.dp))
                files.forEach { f ->
                    Spacer(Modifier.height(8.dp))
                    Surface(shape = RoundedCornerShape(10.dp), color = Color.Transparent, onClick = { onSave(f) }, modifier = Modifier.fillMaxWidth()) {
                        Row(
                            Modifier.background(Brush.horizontalGradient(CinedorGradientColors)).padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Download, contentDescription = null, tint = TextPrimary, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                f.label.substringBefore(" • ").ifBlank { "Download" }, style = MaterialTheme.typography.labelLarge, color = TextPrimary,
                                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
                            )
                            if (f.sizeText.isNotBlank()) Text(f.sizeText, style = MaterialTheme.typography.labelMedium, color = TextPrimary.copy(alpha = 0.85f))
                        }
                    }
                }
            }
        }
    }
}

/** Back, title, quality, next episode and full screen, over the site's own player, the files list or the error box. */
@Composable
private fun TopBar(
    title: String, stream: StreamOption, playable: List<StreamOption>, isFullscreen: Boolean,
    nextEpisodeLabel: String?, onNextEpisode: (() -> Unit)?, onBack: () -> Unit,
    onSelectStream: (StreamOption) -> Unit, onToggleFullscreen: () -> Unit, modifier: Modifier
) {
    Row(
        modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.75f), Color.Transparent)))
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBackIos, "Back", tint = Color.White, modifier = Modifier.size(20.dp))
        }
        androidx.compose.material3.Text(title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (playable.size > 1 || (playable.isNotEmpty() && playable.none { it.url == stream.url })) {
            var open by remember { mutableStateOf(false) }
            Box {
                Text(
                    stream.quality.ifBlank { "Auto" }, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.16f)).clickable { open = true }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                )
                DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                    playable.forEach { s ->
                        DropdownMenuItem(
                            text = { Text(listOf(s.quality, s.audioLanguage, s.sizeText).filter { it.isNotBlank() }.joinToString(" · ")) },
                            onClick = { open = false; if (s.url != stream.url) onSelectStream(s) }
                        )
                    }
                }
            }
        }
        if (nextEpisodeLabel != null && onNextEpisode != null) {
            IconButton(onClick = onNextEpisode) { Icon(Icons.Rounded.SkipNext, "Next episode $nextEpisodeLabel", tint = Color.White) }
        }
        IconButton(onClick = onToggleFullscreen) {
            Icon(if (isFullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen, if (isFullscreen) "Exit full screen" else "Full screen", tint = Color.White)
        }
    }
}

/**
 * A video that is only given as the site's download page (Server 4's 18+ posts): nothing to play, so
 * the player says so and offers the download, which opens that page inside the app.
 */
@Composable
fun DownloadOnlyPlayer(
    title: String,
    stream: StreamOption,
    isFullscreen: Boolean,
    onBack: () -> Unit,
    onToggleFullscreen: () -> Unit,
    modifier: Modifier = Modifier,
    /** Links of other languages that do play (picked from the quality menu). */
    others: List<StreamOption> = emptyList(),
    onSelectStream: (StreamOption) -> Unit = {}
) {
    // A file (Server 4) is saved by Cinedor's own downloader; a site page opens inside the app.
    val isFile = !stream.format.equals(com.example.data.remote.Server4Client.FORMAT_PAGE, true)
    val context = androidx.compose.ui.platform.LocalContext.current
    Box(modifier.fillMaxSize().background(Color.Black)) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = ObsidianBackground.copy(alpha = 0.95f),
            modifier = Modifier.align(Alignment.Center).padding(horizontal = 24.dp)
        ) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(if (isFile) "নামিয়ে দেখুন" else "এই ভিডিওটি শুধু ডাউনলোড করা যায়", style = MaterialTheme.typography.titleSmall, color = TextPrimary, textAlign = TextAlign.Center)
                Spacer(Modifier.height(4.dp))
                Text(
                    if (isFile) "এই সার্ভারের ফাইল পুরো নামার পরেই চলে। নিচে চাপলে অ্যাপেই নামবে, শেষ হলে নিজে থেকেই চালু হবে।" +
                        (if (others.isNotEmpty()) " অন্য ভাষায় এখনই দেখতে উপরের কোয়ালিটি মেনু থেকে বেছে নিন।" else "")
                    else "Download চাপলে সাইটের পেজ অ্যাপের ভেতরে খুলবে; সেখান থেকে ফাইল Me › Downloads এ সেভ হবে।",
                    style = MaterialTheme.typography.labelSmall, color = TextSecondary, textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(10.dp))
                if (isFile) {
                    WatchAfterDownload(title.substringBefore(" • "), stream)
                } else {
                    GradientButton(Icons.Rounded.Download, "Download") {
                        SiteDownloads.open = SiteFile(title.substringBefore(" • "), stream.quality, stream.downloadPage.ifBlank { stream.url })
                    }
                }
            }
        }
        TopBar(
            title = title, stream = stream, playable = others, isFullscreen = isFullscreen,
            nextEpisodeLabel = null, onNextEpisode = null, onBack = onBack,
            onSelectStream = onSelectStream, onToggleFullscreen = onToggleFullscreen, modifier = Modifier.align(Alignment.TopCenter)
        )
    }
}


/** Downloads started from the player ("download and watch"), by link: followed even after leaving the screen. */
private object WatchDownloads {
    val byUrl = java.util.concurrent.ConcurrentHashMap<String, DownloadRecord>()
}

/**
 * Server 4 files only play once fully saved. This downloads the file inside the app (it also stays
 * in Me › Downloads), shows how far it is, and starts playing it as soon as it is complete.
 */
@Composable
private fun WatchAfterDownload(title: String, stream: StreamOption) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var record by remember(stream.url) { mutableStateOf(WatchDownloads.byUrl[stream.url]) }
    var progress by remember(stream.url) { mutableStateOf(Triple(DownloadState.QUEUED, 0L, 0L)) }
    val rec = record
    if (rec == null) {
        val size = prettySize(stream.sizeText).takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()
        GradientButton(Icons.Rounded.Download, "Download করে দেখুন (${stream.quality.ifBlank { "HD" }}$size)") {
            val r = enqueueVideoDownloadRecord(context, title, stream)
            if (r == null) {
                com.example.i18n.Toast.makeText(context, "Download couldn't start. Try again.", com.example.i18n.Toast.LENGTH_SHORT).show()
            } else {
                WatchDownloads.byUrl[stream.url] = r
                record = r
            }
        }
        return
    }
    androidx.compose.runtime.LaunchedEffect(rec.id) {
        while (true) {
            val st = CinedorDownloader.status(context, rec.id)
            progress = st
            if (st.first == DownloadState.DONE) {
                OfflinePlayback.record = rec
                break
            }
            kotlinx.coroutines.delay(1000)
        }
    }
    val (state, done, total) = progress
    val fraction = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else 0f
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        androidx.compose.material3.LinearProgressIndicator(
            progress = { fraction },
            color = com.example.ui.theme.CinetorRed,
            trackColor = Color.White.copy(alpha = 0.15f),
            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp))
        )
        Spacer(Modifier.height(8.dp))
        val mb = { b: Long -> if (b >= 1L shl 30) String.format(java.util.Locale.US, "%.2f GB", b / 1073741824.0) else "${b shr 20} MB" }
        Text(
            when (state) {
                DownloadState.DONE -> "নামা শেষ, চালু হচ্ছে…"
                DownloadState.FAILED -> "নামানো যায়নি। Me › Downloads থেকে আবার চেষ্টা করুন।"
                DownloadState.PAUSED -> "থেমে আছে · Me › Downloads থেকে চালু করুন"
                else -> if (total > 0) "নামছে ${(fraction * 100).toInt()}% · ${mb(done)} / ${mb(total)}" else "নামা শুরু হচ্ছে…"
            },
            style = MaterialTheme.typography.labelSmall, color = TextSecondary, textAlign = TextAlign.Center
        )
    }
}
