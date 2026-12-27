package com.example.tv.ui

import android.net.Uri
import android.view.View
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import com.example.data.model.StreamOption
import com.example.data.remote.StreamHttp
import com.example.tv.PlayRequest
import com.example.data.remote.TitleVersions
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import kotlinx.coroutines.delay

/**
 * Full-screen player for the remote: OK shows the controls / pauses, left-right seeks,
 * Back closes. If a stream fails, the next quality/server in the list is tried automatically.
 */
@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(
    req: PlayRequest,
    onProgress: (positionMs: Long, durationMs: Long) -> Unit,
    onClose: () -> Unit,
    onControlsVisible: (Boolean) -> Unit = {},
    channelInput: String = "",
    channelBanner: String? = null,
    menuOpen: Boolean = false,
    onMenu: (Boolean) -> Unit = {},
    onNext: (() -> Unit)? = null
) {
    val context = LocalContext.current
    var streamIndex by remember(req) { mutableIntStateOf(0) }
    var error by remember(req) { mutableStateOf<String?>(null) }
    var resumeAt by remember(req) { mutableStateOf(req.startPositionMs) }
    val stream: StreamOption = req.streams[streamIndex.coerceIn(0, req.streams.lastIndex)]

    val player = remember(req, streamIndex) {
        val headers = StreamHttp.requestHeaders(stream)
        val http = OkHttpDataSource.Factory(StreamHttp.client)
            .setUserAgent(StreamHttp.userAgent(stream))
            .setDefaultRequestProperties(headers)
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(30_000, 120_000, 1_500, 3_000)
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(DefaultDataSource.Factory(context, http)))
            .setLoadControl(loadControl)
            .build()
            .apply {
                val builder = MediaItem.Builder().setUri(Uri.parse(stream.url))
                // A file with many episodes: only this episode's part of it plays.
                com.example.data.remote.FilePart.of(stream.url)?.let { p ->
                    builder.setClippingConfiguration(MediaItem.ClippingConfiguration.Builder().setStartPositionMs(p.startMs)
                        .setEndPositionMs(if (p.endMs > 0) p.endMs else androidx.media3.common.C.TIME_END_OF_SOURCE).build())
                }
                when {
                    stream.url.contains(".m3u8", true) || stream.format.equals("HLS", true) ->
                        builder.setMimeType(MimeTypes.APPLICATION_M3U8)
                    stream.url.contains(".mpd", true) -> builder.setMimeType(MimeTypes.APPLICATION_MPD)
                }
                val subs = req.captions.filter { it.url.isNotBlank() }.map { cap ->
                    val hint = (cap.url + " " + cap.label).lowercase()
                    val mime = when {
                        hint.contains(".vtt") -> MimeTypes.TEXT_VTT
                        hint.contains(".ass") || hint.contains(".ssa") -> MimeTypes.TEXT_SSA
                        else -> MimeTypes.APPLICATION_SUBRIP
                    }
                    MediaItem.SubtitleConfiguration.Builder(Uri.parse(cap.url))
                        .setMimeType(mime)
                        .setLanguage(cap.language)
                        .setLabel(cap.label.ifBlank { cap.language })
                        .build()
                }
                if (subs.isNotEmpty()) builder.setSubtitleConfigurations(subs)
                setMediaItem(builder.build())
                if (!req.isLive && resumeAt > 0L) seekTo(resumeAt)
                playWhenReady = true
                prepare()
            }
    }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            // A series: the next episode starts by itself when this one ends.
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED && !req.isLive && req.nextLabel.isNotBlank()) onNext?.invoke()
            }

            override fun onPlayerError(e: PlaybackException) {
                if (!req.isLive) resumeAt = player.currentPosition.coerceAtLeast(resumeAt)
                if (streamIndex < req.streams.lastIndex) {
                    streamIndex += 1
                } else {
                    error = "This video can't be played right now (${e.errorCodeName}). Try another title or server."
                }
            }
        }
        player.addListener(listener)
        onDispose {
            if (!req.isLive && player.duration > 0) onProgress(player.currentPosition, player.duration)
            player.removeListener(listener)
            player.release()
        }
    }

    // Every video's first 3.5 seconds play silent (sites put a voice line there). Live channels keep their sound.
    LaunchedEffect(player) {
        if (req.isLive) return@LaunchedEffect
        while (true) {
            val v = if (player.currentPosition < 3_500L && !player.isCurrentMediaItemLive) 0f else 1f
            if (player.volume != v) player.volume = v
            delay(50)
        }
    }

    // Save the position every 15 s so Continue Watching is right even if the TV is switched off.
    LaunchedEffect(player) {
        while (true) {
            delay(15_000)
            if (!req.isLive && player.duration > 0 && player.duration != C.TIME_UNSET) {
                onProgress(player.currentPosition, player.duration)
            }
        }
    }

    BackHandler(onBack = onClose)
    BackHandler(enabled = menuOpen) { onMenu(false) }
    var controlsShown by remember { mutableStateOf(true) }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = true
                    controllerShowTimeoutMs = 4_000
                    setShowSubtitleButton(true)
                    keepScreenOn = true
                    // Mouse: moving the pointer over the video shows the controls.
                    setOnGenericMotionListener { v, ev ->
                        if (ev.actionMasked == android.view.MotionEvent.ACTION_HOVER_MOVE) (v as PlayerView).showController()
                        false
                    }
                    isFocusable = true
                    isFocusableInTouchMode = true
                    descendantFocusability = android.view.ViewGroup.FOCUS_AFTER_DESCENDANTS
                    setControllerVisibilityListener(PlayerView.ControllerVisibilityListener { v ->
                        controlsShown = v == View.VISIBLE
                        onControlsVisible(v == View.VISIBLE)
                    })
                }
            },
            update = { view ->
                view.player = player
                if (error == null && !menuOpen) view.requestFocus()
            },
            modifier = Modifier.fillMaxSize()
        )
        // Live TV: the channel number being typed (big, top right) and the channel banner after a change.
        if (channelInput.isNotEmpty()) {
            Text(
                channelInput,
                color = Color.White,
                fontSize = 64.sp,
                modifier = Modifier.align(Alignment.TopEnd).padding(40.dp)
                    .background(Color.Black.copy(alpha = 0.65f), androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                    .padding(horizontal = 24.dp, vertical = 8.dp)
            )
        }
        channelBanner?.let { b ->
            Text(
                b,
                color = Color.White,
                fontSize = 22.sp,
                modifier = Modifier.align(Alignment.BottomStart).padding(40.dp)
                    .background(Color.Black.copy(alpha = 0.65f), androidx.compose.foundation.shape.RoundedCornerShape(10.dp))
                    .padding(horizontal = 18.dp, vertical = 8.dp)
            )
        }
        Text(
            (if (req.channelNumber > 0) "${req.channelNumber}  ·  " else "") + req.title + if (!req.isLive) "  ·  ${streamName(stream)}" else "",
            color = Color.White.copy(alpha = 0.8f),
            fontSize = 14.sp,
            modifier = Modifier.align(Alignment.TopStart).padding(24.dp)
        )
        // Touch and mouse: Back and Options buttons with the controls (a remote has Back, and Up / Menu for options).
        if (!usingKeys() && controlsShown && error == null && !menuOpen) {
            Row(Modifier.align(Alignment.TopEnd).padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (!req.isLive) TvButton("Quality", onClick = { onMenu(true) }, icon = Icons.Rounded.Tune, primary = false)
                TvButton(
                    "Back",
                    onClick = onClose,
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    primary = false
                )
            }
        }
        // A short hint while the controls show: where the quality list is.
        if (usingKeys() && controlsShown && !req.isLive && error == null && !menuOpen) {
            Text(
                "Press Up for quality" + if (req.nextLabel.isNotBlank()) " and next episode" else "",
                color = Color.White.copy(alpha = 0.7f),
                fontSize = 13.sp,
                modifier = Modifier.align(Alignment.TopEnd).padding(24.dp)
            )
        }
        if (menuOpen && !req.isLive && error == null) {
            PlayerOptions(
                req = req,
                current = streamIndex,
                onPick = { i ->
                    if (i != streamIndex) {
                        resumeAt = player.currentPosition.coerceAtLeast(0L)
                        streamIndex = i
                    }
                    onMenu(false)
                },
                onNext = onNext?.takeIf { req.nextLabel.isNotBlank() }?.let { n -> { onMenu(false); n() } },
                modifier = Modifier.align(Alignment.CenterEnd)
            )
        }
        error?.let { msg ->
            val backFocus = remember { FocusRequester() }
            LaunchedEffect(msg) { backFocus.focusSoon() }
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.8f)), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(msg, color = Color.White, fontSize = 16.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.padding(32.dp))
                    TvButton("Back", onClick = onClose, focusRequester = backFocus)
                }
            }
        }
    }
}

/** "1080p · Cinedor 2 · Hindi": what a link is, without the word "Server". */
private fun streamName(s: StreamOption): String {
    val server = Regex("Server\\s*(\\d{1,2})", RegexOption.IGNORE_CASE).find(s.label)?.groupValues?.get(1)?.toIntOrNull()
    val quality = s.quality.ifBlank { Regex("\\d{3,4}p|4k", RegexOption.IGNORE_CASE).find(s.label)?.value.orEmpty() }.ifBlank { "Auto" }
    return listOfNotNull(
        quality,
        server?.let { TitleVersions.displayName(it) },
        s.audioLanguage.takeIf { it.isNotBlank() }
    ).joinToString("  ·  ")
}

/** 2160 for 4K, 1080 for "1080p" …, 0 when unknown: used to list the best first. */
private fun heightOf(s: StreamOption): Int {
    val t = s.quality + " " + s.label
    if (Regex("4k|2160", RegexOption.IGNORE_CASE).containsMatchIn(t)) return 2160
    return Regex("(\\d{3,4})p", RegexOption.IGNORE_CASE).find(t)?.groupValues?.get(1)?.toIntOrNull() ?: 0
}

/** The panel on the right: every quality (best first) and, for a series, the next episode. */
@Composable
internal fun PlayerOptions(
    req: PlayRequest,
    current: Int,
    onPick: (Int) -> Unit,
    onNext: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val order = remember(req) { req.streams.indices.sortedByDescending { heightOf(req.streams[it]) } }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { first.focusSoon() }
    Column(
        modifier
            .fillMaxHeight()
            .width(360.dp)
            .background(TvColors.Surface.copy(alpha = 0.96f))
            .padding(horizontal = 20.dp, vertical = 24.dp)
    ) {
        if (onNext != null) {
            Text("Up next", color = TvColors.TextDim, fontSize = 13.sp)
            Spacer(Modifier.height(8.dp))
            TvButton("Next episode  ·  ${req.nextLabel}", onClick = onNext, icon = Icons.Rounded.SkipNext, focusRequester = first)
            Spacer(Modifier.height(20.dp))
        }
        Text("Quality", color = TvColors.TextDim, fontSize = 13.sp)
        Spacer(Modifier.height(8.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            itemsIndexed(order) { pos, i ->
                val selected = i == current
                TvFocusBox(
                    onClick = { onPick(i) },
                    modifier = Modifier.fillMaxWidth(),
                    focusedScale = 1.03f,
                    focusRequester = if (onNext == null && pos == 0) first else null
                ) { focused ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .background(if (focused) Color.White else if (selected) TvColors.Card else Color.Transparent)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            streamName(req.streams[i]),
                            color = if (focused) Color.Black else TvColors.Text,
                            fontSize = 15.sp,
                            modifier = Modifier.weight(1f)
                        )
                        if (selected) Icon(
                            Icons.Rounded.Check,
                            contentDescription = "Playing",
                            tint = if (focused) Color.Black else TvColors.Accent,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}
