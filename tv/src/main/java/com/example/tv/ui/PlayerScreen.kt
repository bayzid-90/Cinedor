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
    channelBanner: String? = null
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
                if (error == null) view.requestFocus()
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
            (if (req.channelNumber > 0) "${req.channelNumber}  ·  " else "") + req.title + if (req.streams.size > 1) "  ·  ${stream.label.ifBlank { stream.quality }}" else "",
            color = Color.White.copy(alpha = 0.8f),
            fontSize = 14.sp,
            modifier = Modifier.align(Alignment.TopStart).padding(24.dp)
        )
        // Touch and mouse: a Back button with the controls (a remote or keyboard has its own Back / Esc).
        if (!usingKeys() && controlsShown && error == null) {
            TvButton(
                "Back",
                onClick = onClose,
                icon = androidx.compose.material.icons.Icons.AutoMirrored.Rounded.ArrowBack,
                primary = false,
                modifier = Modifier.align(Alignment.TopEnd).padding(16.dp)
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
