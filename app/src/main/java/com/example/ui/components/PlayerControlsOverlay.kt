package com.example.ui.components

import kotlinx.coroutines.launch
import androidx.compose.ui.draw.alpha
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.BrightnessMedium
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import android.provider.OpenableColumns
import android.os.Build
import android.media.AudioManager
import android.content.Intent
import android.content.ContextWrapper
import android.content.Context
import android.app.Activity
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.Forward30
import androidx.compose.material.icons.rounded.Forward5
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Replay30
import androidx.compose.material.icons.rounded.Replay5
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.border
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBackIos
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import com.example.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.CaptionTrack
import com.example.data.model.StreamOption
import com.example.ui.theme.CinetorRedDark
import com.example.ui.theme.AccentBright
import com.example.ui.theme.CinedorMagenta
import com.example.ui.theme.CinedorPink
import com.example.ui.theme.MediaCard as ObsidianCard
import com.example.ui.theme.MediaTextPrimary as TextPrimary
import com.example.ui.theme.MediaTextSecondary as TextSecondary
import kotlinx.coroutines.delay

enum class VideoResizeOption(val label: String) {
    FIT("Fit"),
    ZOOM("Zoom"),
    CROP("Crop"),
    FILL("Full screen");

    /** One tap on Resize: Fit -> Full screen (exactly the phone's screen) -> Zoom -> Crop -> Fit. */
    fun next(): VideoResizeOption = when (this) {
        FIT -> FILL
        FILL -> ZOOM
        ZOOM -> CROP
        CROP -> FIT
    }
}

internal fun formatPlayerTime(ms: Long): String {
    val totalSeconds = (ms.coerceAtLeast(0L) / 1000L)
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        String.format("%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format("%02d:%02d", minutes, seconds)
    }
}

@Composable
internal fun CinedorPlayerControlsOverlay(
    title: String,
    isPlaying: Boolean,
    isBuffering: Boolean,
    // Read only where they are shown: the clock ticks 4 times a second and must not redraw the
    // whole player (buttons, menus) each time.
    currentPositionMs: () -> Long,
    bufferedPositionMs: () -> Long,
    durationMs: Long,
    isFullscreen: Boolean,
    playbackSpeed: Float,
    resizeOption: VideoResizeOption,
    streams: List<StreamOption>,
    selectedStream: StreamOption,
    captions: List<CaptionTrack>,
    selectedCaption: CaptionTrack?,
    onBack: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSeekBy: (Long) -> Unit,
    onCycleSpeed: () -> Unit,
    onCycleResize: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onSelectStream: (StreamOption) -> Unit,
    onSelectCaption: (CaptionTrack?) -> Unit,
    modifier: Modifier = Modifier,
    onHoldSpeed: (Boolean) -> Unit = {},
    onSetSpeed: ((Float) -> Unit)? = null,
    audioTracks: List<PlayerTrackOption> = emptyList(),
    textTracks: List<PlayerTrackOption> = emptyList(),
    onSelectTrack: (PlayerTrackOption) -> Unit = {},
    onDisableEmbeddedText: () -> Unit = {},
    onPinchZoom: (Float) -> Unit = {},
    videoTracks: List<PlayerTrackOption> = emptyList(),
    videoAuto: Boolean = true,
    onSelectVideoTrack: (PlayerTrackOption?) -> Unit = {},
    /** The height of the picture on the screen now (720), 0 while it isn't known. */
    playingHeight: Int = 0,
    zoomLevel: Float = 1f,
    onSetZoom: ((Float) -> Unit)? = null,
    onSetResize: ((VideoResizeOption) -> Unit)? = null,
    /** Series only: "S1 E3" and what to do for the Next Episode button. */
    nextEpisodeLabel: String? = null,
    onNextEpisode: (() -> Unit)? = null,
    /** Other dubs of this title kept as their own videos; picking one opens that copy. */
    dubLanguages: List<String> = emptyList(),
    currentDub: String = "Original",
    onPickDub: (String) -> Unit = {},
    /** The credits are running: the big Next Episode button shows, also while the other controls are hidden. */
    inCredits: Boolean = false,
    /** "S1 E5" while that episode is on its way: the Next buttons turn a wheel and take no tap. */
    nextBusy: String? = null
) {
    val ctx = LocalContext.current
    // More is known about the links' languages a few seconds after the video starts.
    val soundNews by com.example.data.remote.TrueSound.version.collectAsState()
    var containerHeightPx by remember { mutableIntStateOf(1) }
    var gestureHud by remember { mutableStateOf<Pair<ImageVector, Int>?>(null) }
    var gestureHudTick by remember { mutableIntStateOf(0) }
    var brightness by remember { mutableFloatStateOf(PlayerBrightness.current(ctx)) }
    // The brightness set by swiping only lives while a video is open; leaving gives the phone's own back.
    DisposableEffect(Unit) {
        PlayerBrightness.enter()
        onDispose { PlayerBrightness.leave(ctx.findHostActivityForPlayer()) }
    }
    val audioManager = remember { ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager }
    var volumeAcc by remember { mutableFloatStateOf(-1f) } // 0..1 while swiping, -1 = read the phone's volume
    // One entry per language (no "Hindi" twice), in the order Original, Hindi, Tamil, Telugu, …
    val subtitleFilePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val name = runCatching {
                ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) c.getString(0) else null
                }
            }.getOrNull() ?: "subtitle.srt"
            onSelectCaption(
                CaptionTrack(
                    id = "local_${uri.hashCode()}",
                    language = "local",
                    label = name,
                    url = uri.toString()
                )
            )
        }
    }
    LaunchedEffect(gestureHudTick) {
        if (gestureHudTick > 0) {
            delay(800L)
            gestureHud = null
        }
    }
    var openPanel by remember { mutableStateOf<PlayerPanel?>(null) }
    // Full screen: where each bottom-bar button sits, so its list opens right above it.
    val panelAnchors = remember { androidx.compose.runtime.mutableStateMapOf<PlayerPanel, androidx.compose.ui.geometry.Rect>() }
    var overlayOrigin by remember { mutableStateOf(Offset.Zero) }
    val translateScope = rememberCoroutineScope()
    var translateProgress by remember { mutableStateOf<Float?>(null) }
    var translateLabel by remember { mutableStateOf("") }
    var controlsVisible by remember { mutableStateOf(true) }
    var isHolding2x by remember { mutableStateOf(false) }
    var interactionTick by remember { mutableIntStateOf(0) }
    // One touch does one thing: a 2x hold locks brightness, volume and zoom until every finger is
    // up, and a brightness / volume swipe or a pinch never turns into 2x halfway.
    var touchIs2x by remember { mutableStateOf(false) }
    var touchIsSwipe by remember { mutableStateOf(false) }
    // A touch that began on an open menu (Audio, Quality, Subtitles, Speed) belongs to that menu
    // until the finger is up: the player behind it does nothing.
    var touchOnMenu by remember { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(enabled = openPanel != null) { openPanel = null; interactionTick++ }
    val canHoldNow by androidx.compose.runtime.rememberUpdatedState(isPlaying || isBuffering)
    // The player is rebuilt when the quality, episode, server or subtitle changes. Gesture
    // handlers live longer than that, so they must always call the newest callbacks.
    val holdSpeedNow by androidx.compose.runtime.rememberUpdatedState(onHoldSpeed)
    val seekByNow by androidx.compose.runtime.rememberUpdatedState(onSeekBy)
    val togglePlayNow by androidx.compose.runtime.rememberUpdatedState(onTogglePlayPause)
    val pinchNow by androidx.compose.runtime.rememberUpdatedState(onPinchZoom)
    var skipNextTap by remember { mutableStateOf(false) }
    val skipSec = AppSettings.doubleTapSkipSec
    val skipMs = skipSec * 1000L
    val rewindIcon = when (skipSec) {
        5 -> Icons.Rounded.Replay5
        30 -> Icons.Rounded.Replay30
        10 -> Icons.Rounded.Replay10
        else -> Icons.Rounded.Replay
    }
    val forwardIcon = when (skipSec) {
        5 -> Icons.Rounded.Forward5
        30 -> Icons.Rounded.Forward30
        10 -> Icons.Rounded.Forward10
        else -> Icons.Rounded.FastForward
    }
    var isLocked by remember(isFullscreen) { mutableStateOf(false) }
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubPositionMs by remember { mutableLongStateOf(0L) }
    var qualityMenuOpen by remember { mutableStateOf(false) }
    var captionMenuOpen by remember { mutableStateOf(false) }
    var seekFeedbackText by remember { mutableStateOf<String?>(null) }
    var seekFeedbackRight by remember { mutableStateOf(true) }
    var seekFeedbackTick by remember { mutableIntStateOf(0) }
    var containerWidthPx by remember { mutableIntStateOf(1) }
    // Tapping fast on one side keeps adding: +10s, +20s, +30s… each tap counts at once and the
    // controls stay hidden, like a run of taps should feel.
    var streakDir by remember { mutableIntStateOf(0) }
    var streakSec by remember { mutableIntStateOf(0) }
    var streakAt by remember { mutableLongStateOf(0L) }
    var tapTakenByStreak by remember { mutableStateOf(false) }
    fun sideOf(x: Float): Int {
        val f = x / containerWidthPx.toFloat()
        return if (f < 0.36f) -1 else if (f > 0.64f) 1 else 0
    }
    fun streakLive() = streakDir != 0 && System.currentTimeMillis() - streakAt < 900L
    fun streakSeek(dir: Int) {
        val sec = AppSettings.doubleTapSkipSec
        seekByNow(dir * sec * 1000L)
        streakSec = if (streakLive() && dir == streakDir) streakSec + sec else sec
        streakDir = dir
        streakAt = System.currentTimeMillis()
        seekFeedbackRight = dir > 0
        seekFeedbackText = (if (dir > 0) "+" else "-") + streakSec + "s"
        seekFeedbackTick++
    }
    var resizeToastText by remember { mutableStateOf<String?>(null) }
    var resizeToastTick by remember { mutableIntStateOf(0) }

    // Auto-hide controls cleanly after 3.5s while playing (exact MovieBox clean playback look)
    LaunchedEffect(controlsVisible, isPlaying, isScrubbing, qualityMenuOpen, captionMenuOpen, interactionTick, isLocked, openPanel) {
        if (controlsVisible && isPlaying && !isScrubbing && !qualityMenuOpen && !captionMenuOpen && openPanel == null) {
            delay(if (isLocked) 2200L else 3500L)
            controlsVisible = false
        }
    }

    LaunchedEffect(seekFeedbackTick) {
        if (seekFeedbackTick > 0) {
            delay(900L)
            seekFeedbackText = null
        }
    }

    // A pinch changed how the picture fits: say so for a moment.
    var lastResize by remember { mutableStateOf(resizeOption) }
    LaunchedEffect(resizeOption) {
        if (resizeOption != lastResize) {
            lastResize = resizeOption
            resizeToastText = "Display: ${resizeOption.label}"
            resizeToastTick++
        }
    }

    LaunchedEffect(resizeToastTick) {
        if (resizeToastTick > 0) {
            delay(1100L)
            resizeToastText = null
        }
    }

    val positionNow by androidx.compose.runtime.rememberUpdatedState(currentPositionMs)
    val effectivePos = remember { { if (isScrubbing) scrubPositionMs else positionNow() } }
    val safeDuration = durationMs.coerceAtLeast(0L)

    Box(
        modifier = modifier
            // The first full screen explains what the fingers can do.
            .then(if (isFullscreen) Modifier.guideSpot("player") else Modifier)
            .fillMaxSize()
            .onGloballyPositioned { overlayOrigin = it.positionInRoot() }
            .onSizeChanged {
                containerWidthPx = it.width.coerceAtLeast(1)
                containerHeightPx = it.height.coerceAtLeast(1)
            }
            .pointerInput(isLocked) {
                if (isLocked) return@pointerInput
                // Two fingers: spread apart = video fills the whole screen, pinch together = whole picture.
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var lastSpan = 0f
                    var twoFingers = false
                    do {
                        val event = awaitPointerEvent()
                        val down = event.changes.filter { it.pressed }
                        if (down.size >= 2) {
                            val a = down[0].position
                            val b = down[1].position
                            val span = (a - b).getDistance()
                            if (!touchIs2x && !touchOnMenu && twoFingers && lastSpan > 0f && span > 0f) pinchNow(span / lastSpan)
                            lastSpan = span
                            twoFingers = true
                            event.changes.forEach { it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
            .pointerInput(isLocked) {
                if (isLocked) return@pointerInput
                // One finger up / down: brightness (left) or volume (right).
                detectTransformGestures { centroid, pan, zoom, _ ->
                    if (!touchIs2x && !touchOnMenu && zoom == 1f && kotlin.math.abs(pan.y) > kotlin.math.abs(pan.x) * 1.4f) {
                        touchIsSwipe = true
                        val delta = -pan.y / containerHeightPx.toFloat()
                        // Left side = brightness, right side = volume.
                        if (centroid.x < containerWidthPx / 2f) {
                            brightness = (brightness + delta).coerceIn(0.02f, 1f)
                            PlayerBrightness.apply(ctx.findHostActivityForPlayer(), brightness)
                            gestureHud = Icons.Rounded.BrightnessMedium to (brightness * 100).toInt()
                        } else if (audioManager != null) {
                            // Smooth like brightness: the bar follows the finger continuously, and the phone's
                            // volume (only ~15 steps) is set whenever the finger crosses the next step.
                            val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                            val cur = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                            // Re-sync if the volume keys changed it since the last swipe.
                            if (volumeAcc < 0f || kotlin.math.abs(volumeAcc * max - cur) > 1.01f) volumeAcc = cur / max.toFloat()
                            volumeAcc = (volumeAcc + delta * 1.2f).coerceIn(0f, 1f)
                            val target = kotlin.math.round(volumeAcc * max).toInt().coerceIn(0, max)
                            if (target != cur) audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
                            gestureHud = (if (target == 0) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp) to
                                (volumeAcc * 100).toInt()
                        }
                        gestureHudTick++
                    }
                }
            }
            .pointerInput(isLocked) {
                if (isLocked) return@pointerInput
                // Hold for 2x. Its own detector: a slightly shaky finger, or the swipe detector
                // seeing tiny movement, no longer cancels the hold.
                val slop = 18.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    touchIs2x = false
                    touchIsSwipe = false
                    touchOnMenu = openPanel != null
                    var holding = false
                    var cancelled = false
                    val stillDown = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                        while (true) {
                            val ev = awaitPointerEvent()
                            val c = ev.changes.firstOrNull { it.id == down.id }
                            if (c == null || !c.pressed || ev.changes.count { it.pressed } > 1) { cancelled = true; break }
                            if ((c.position - down.position).getDistance() > slop) { cancelled = true; break }
                        }
                    }
                    if (stillDown == null && !cancelled && !touchIsSwipe && !touchOnMenu && canHoldNow && AppSettings.holdFor2x) {
                        holding = true
                        touchIs2x = true
                        skipNextTap = true
                        isHolding2x = true
                        holdSpeedNow(true)
                    }
                    if (holding) {
                        try {
                            do {
                                val ev = awaitPointerEvent()
                            } while (ev.changes.any { it.id == down.id && it.pressed })
                        } finally {
                            isHolding2x = false
                            holdSpeedNow(false)
                        }
                    }
                }
            }
            .pointerInput(isLocked) {
                detectTapGestures(
                    onPress = { offset ->
                        // In a run of seek taps, each new tap on that side seeks right away.
                        if (!isLocked && streakLive() && sideOf(offset.x) == streakDir) {
                            streakSeek(streakDir)
                            tapTakenByStreak = true
                        }
                    },
                    onTap = {
                        if (tapTakenByStreak) { tapTakenByStreak = false; return@detectTapGestures }
                        if (skipNextTap) { skipNextTap = false; return@detectTapGestures }
                        controlsVisible = !controlsVisible
                        interactionTick++
                    },
                    onDoubleTap = { offset ->
                        skipNextTap = false
                        if (tapTakenByStreak) { tapTakenByStreak = false; return@detectTapGestures }
                        if (isLocked) {
                            controlsVisible = true
                            interactionTick++
                            return@detectTapGestures
                        }
                        val fraction = offset.x / containerWidthPx.toFloat()
                        when {
                            fraction < 0.36f -> streakSeek(-1)
                            fraction > 0.64f -> streakSeek(1)
                            else -> {
                                togglePlayNow()
                                controlsVisible = true
                                interactionTick++
                            }
                        }
                    }
                )
            }
    ) {
        // Double-tap -10s / +10s: soft curved ripple on the tapped side (YouTube-style)
        AnimatedVisibility(
            visible = seekFeedbackText != null,
            enter = fadeIn(tween(110)),
            exit = fadeOut(tween(280)),
            modifier = Modifier
                .align(if (seekFeedbackRight) Alignment.CenterEnd else Alignment.CenterStart)
                .fillMaxHeight()
                .fillMaxWidth(0.34f)
        ) {
            val rippleShape = if (seekFeedbackRight)
                RoundedCornerShape(topStartPercent = 50, bottomStartPercent = 50)
            else
                RoundedCornerShape(topEndPercent = 50, bottomEndPercent = 50)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(rippleShape)
                    .background(Color.White.copy(alpha = 0.13f)),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.35f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (seekFeedbackRight) forwardIcon else rewindIcon,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = seekFeedbackText.orEmpty(),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = Color.White
                    )
                }
            }
        }

        // Aspect-ratio / Scrubbing preview pill
        AnimatedVisibility(
            visible = resizeToastText != null && !isScrubbing,
            enter = fadeIn(tween(100)),
            exit = fadeOut(tween(180)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = if (isFullscreen) 58.dp else 44.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color.Black.copy(alpha = 0.68f)
            ) {
                Text(
                    text = if (isScrubbing) {
                        "${formatPlayerTime(scrubPositionMs)} / ${formatPlayerTime(safeDuration)}"
                    } else {
                        resizeToastText.orEmpty()
                    },
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontFeatureSettings = "tnum"
                    ),
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                )
            }
        }

        // AI translation progress pill
        val tp = translateProgress
        if (tp != null) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = if (isFullscreen) 70.dp else 46.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.7f))
                    .padding(horizontal = 14.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                androidx.compose.material3.CircularProgressIndicator(
                    progress = { tp.coerceIn(0.02f, 1f) },
                    color = CinedorMagenta,
                    trackColor = Color.White.copy(alpha = 0.2f),
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    "AI translating to $translateLabel… ${(tp * 100).toInt()}%",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = Color.White
                )
            }
        }

        // Brightness / volume: a slim vertical bar on the other side from the finger, so the hand never covers it
        // (left half = brightness, bar on the right; right half = volume, bar on the left).
        val hudOnLeft = gestureHud != null && gestureHud?.first != Icons.Rounded.BrightnessMedium
        // Clear of the camera whichever way the phone is turned: the same room on both sides.
        val cameraRoom = with(androidx.compose.ui.platform.LocalDensity.current) {
            val d = androidx.compose.ui.unit.LayoutDirection.Ltr
            androidx.compose.foundation.layout.WindowInsets.displayCutout.let { maxOf(it.getLeft(this, d), it.getRight(this, d)) }.toDp()
        }
        // In the small player the bar has to fit between the top buttons (they end at 52 dp) and the seek bar
        // (55 dp from the bottom, plus its knob): it sits a little above the middle and gets shorter if it must.
        val playerHeight = with(androidx.compose.ui.platform.LocalDensity.current) { containerHeightPx.toDp() }
        val levelHeight = if (isFullscreen) 110.dp else (playerHeight - 142.dp).coerceIn(20.dp, 52.dp)
        val levelTop = maxOf(53.dp, playerHeight / 2 - 15.dp - (levelHeight + 22.dp) / 2)
        AnimatedVisibility(
            visible = gestureHud != null,
            enter = fadeIn(tween(100)),
            exit = fadeOut(tween(250)),
            modifier = Modifier
                .align(if (isFullscreen) (if (hudOnLeft) Alignment.CenterStart else Alignment.CenterEnd) else if (hudOnLeft) Alignment.TopStart else Alignment.TopEnd)
                .padding(top = if (isFullscreen) 0.dp else levelTop)
                .padding(horizontal = if (isFullscreen) maxOf(28.dp, cameraRoom + 12.dp) else 14.dp)
                .testTag("side_level")
        ) {
            val hud = gestureHud
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (hud != null) {
                    // A short, slim bar in the middle of the side (not the full height).
                    Icon(hud.first, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.height(if (isFullscreen) 8.dp else 6.dp))
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .height(levelHeight)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.25f)),
                        contentAlignment = Alignment.BottomCenter
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .fillMaxHeight((hud.second / 100f).coerceIn(0f, 1f))
                                .clip(CircleShape)
                                .background(Color.White)
                        )
                    }
                }
            }
        }

        // Hold-for-2x badge
        AnimatedVisibility(
            visible = isHolding2x,
            enter = fadeIn(tween(120)),
            exit = fadeOut(tween(180)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = if (isFullscreen) 24.dp else 12.dp)
        ) {
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.6f))
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "2x",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = Color.White
                )
                Spacer(modifier = Modifier.width(4.dp))
                Icon(Icons.Rounded.FastForward, contentDescription = null, tint = CinedorMagenta, modifier = Modifier.size(18.dp))
            }
        }

        // Locked Screen Minimal Unlock Button (Fullscreen only)
        AnimatedVisibility(
            visible = controlsVisible && isLocked,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(200)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = if (isFullscreen) 28.dp else 16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(24.dp))
                    .background(Color.Black.copy(alpha = 0.65f))
                    .clickable {
                        isLocked = false
                        controlsVisible = true
                        interactionTick++
                    }
                    .padding(horizontal = 18.dp, vertical = 12.dp)
                    .testTag("player_unlock_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = "Unlock screen",
                    tint = Color.White,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text("Unlock", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            }
        }

        // Main Sleek MovieBox-style Controls Overlay
        AnimatedVisibility(
            visible = controlsVisible && !isLocked && !AppGuide.overPlayer,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(220)),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                // Top Gradient Scrim + Top Bar (Back chevron + Title in fullscreen + Clean icon+label actions)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent)
                            )
                        )
                        .padding(
                            start = if (isFullscreen) 14.dp else 4.dp,
                            end = if (isFullscreen) 18.dp else 10.dp,
                            top = if (isFullscreen) 10.dp else 4.dp,
                            bottom = 14.dp
                        ),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = {
                            interactionTick++
                            onBack()
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("detail_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBackIos,
                            contentDescription = if (isFullscreen) "Exit fullscreen" else "Back",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    if (title.isNotBlank()) {
                        androidx.compose.material3.Text(
                            text = title,
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 15.sp
                            ),
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 12.dp)
                        )
                    } else {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                    if (isFullscreen) {
                        // Speed sits up here in full screen, so the bar below has room for Next and Exit.
                        TopOverlayActionItem(
                            icon = Icons.Rounded.Speed,
                            label = if (playbackSpeed == 1.0f) "Speed" else "Speed ${playbackSpeed}x",
                            active = playbackSpeed != 1.0f,
                            onClick = {
                                interactionTick++
                                if (onSetSpeed != null) openPanel = PlayerPanel.SPEED else onCycleSpeed()
                            },
                            showLabel = true,
                            testTag = "player_speed_button"
                        )
                        if (com.example.ui.account.MyControls.on("cast")) TopOverlayActionItem(
                            icon = Icons.Rounded.Cast,
                            label = "Cast",
                            active = false,
                            onClick = { interactionTick++; CastState.open = true },
                            showLabel = true,
                            testTag = "player_cast_button"
                        )
                    }
                    // Fullscreen: PiP sits at the top right corner.
                    if (isFullscreen && AppSettings.pipEnabled && PipState.miniAllowed && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        TopOverlayActionItem(
                            icon = Icons.Rounded.PictureInPictureAlt,
                            label = "PiP",
                            active = false,
                            onClick = {
                                interactionTick++
                                PipState.requestPip?.invoke()
                            },
                            showLabel = true,
                            testTag = "player_pip_button"
                        )
                    }
                    // Small player: round buttons at the top right, over the video.
                    if (!isFullscreen) {
                    Row(
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (com.example.ui.account.MyControls.on("cast")) TopOverlayActionItem(
                            icon = Icons.Rounded.Cast,
                            label = "Cast",
                            active = false,
                            onClick = { interactionTick++; CastState.open = true },
                            round = true,
                            testTag = "player_cast_button_small"
                        )
                        TopOverlayActionItem(
                            icon = Icons.Rounded.Speed,
                            label = if (playbackSpeed == 1.0f) "Speed" else "Speed ${playbackSpeed}x",
                            active = playbackSpeed != 1.0f,
                            onClick = {
                                interactionTick++
                                if (onSetSpeed != null) openPanel = PlayerPanel.SPEED else onCycleSpeed()
                            },
                            round = true,
                                testTag = "player_speed_button"
                        )

                        if (AppSettings.pipEnabled && PipState.miniAllowed && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            TopOverlayActionItem(
                                icon = Icons.Rounded.PictureInPictureAlt,
                                label = "PiP",
                                active = false,
                                onClick = {
                                    interactionTick++
                                    PipState.requestPip?.invoke()
                                },
                                round = true,
                                testTag = "player_pip_button"
                            )
                        }

                        // Lock screen toggle in Fullscreen mode
                        if (isFullscreen) {
                            TopOverlayActionItem(
                                icon = Icons.Rounded.LockOpen,
                                label = "Lock",
                                active = false,
                                onClick = {
                                    isLocked = true
                                    controlsVisible = true
                                    interactionTick++
                                },
                                round = true,
                                testTag = "player_lock_button"
                            )
                        }
                    }
                    }
                }

                // Fullscreen Center Transport (-10s • Play/Pause • +10s); Portrait stays clean like MovieBox!
                if (!isBuffering) {
                    val sideSize = if (isFullscreen) 52.dp else 34.dp
                    val sideIcon = if (isFullscreen) 28.dp else 20.dp
                    Row(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalArrangement = Arrangement.spacedBy(
                            // Fullscreen: -10 / +10 sit well apart from play (about a quarter of the width each side).
                            if (isFullscreen) (androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp * 0.25f - 59f).coerceAtLeast(44f).dp else 30.dp
                        ),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = {
                                interactionTick++
                                onSeekBy(-skipMs)
                            },
                            modifier = Modifier
                                .size(sideSize)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.38f))
                                .border(1.dp, Color.White.copy(alpha = 0.18f), CircleShape)
                                .testTag("player_rewind_10")
                        ) {
                            Icon(
                                imageVector = rewindIcon,
                                contentDescription = "Rewind $skipSec seconds",
                                tint = Color.White,
                                modifier = Modifier.size(sideIcon)
                            )
                        }

                        IconButton(
                            onClick = {
                                interactionTick++
                                onTogglePlayPause()
                            },
                            modifier = Modifier
                                .size(if (isFullscreen) 66.dp else 46.dp)
                                .shadow(10.dp, CircleShape, spotColor = CinedorMagenta)
                                .clip(CircleShape)
                                .background(
                                    Brush.verticalGradient(listOf(AccentBright, CinetorRedDark))
                                )
                                .testTag("player_center_play_pause")
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (isPlaying) "Pause" else "Play",
                                tint = Color.White,
                                modifier = Modifier.size(if (isFullscreen) 38.dp else 28.dp)
                            )
                        }

                        IconButton(
                            onClick = {
                                interactionTick++
                                onSeekBy(skipMs)
                            },
                            modifier = Modifier
                                .size(sideSize)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.38f))
                                .border(1.dp, Color.White.copy(alpha = 0.18f), CircleShape)
                                .testTag("player_forward_10")
                        ) {
                            Icon(
                                imageVector = forwardIcon,
                                contentDescription = "Forward $skipSec seconds",
                                tint = Color.White,
                                modifier = Modifier.size(sideIcon)
                            )
                        }
                    }
                }

                // Bottom control deck: full-width red seek bar on top, then
                // [00:04 / 1:04:49] ........ [-1:04:45] [Aspect] [Fullscreen]
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.5f), Color.Black.copy(alpha = 0.9f))
                            )
                        )
                        .padding(
                            start = if (isFullscreen) 18.dp else 8.dp,
                            end = if (isFullscreen) 18.dp else 8.dp,
                            top = 26.dp,
                            bottom = if (isFullscreen) 10.dp else 2.dp
                        )
                ) {
                    val seekBarContent: @Composable (Modifier) -> Unit = { seekMod ->
                    SleekVideoSeekBar(
                        positionMs = effectivePos,
                        bufferedMs = bufferedPositionMs,
                        durationMs = safeDuration,
                        isScrubbing = isScrubbing,
                        onScrubStart = { targetMs ->
                            isScrubbing = true
                            scrubPositionMs = targetMs
                            interactionTick++
                        },
                        onScrubMove = { targetMs ->
                            scrubPositionMs = targetMs
                        },
                        onScrubEnd = { targetMs ->
                            isScrubbing = false
                            onSeekTo(targetMs)
                            interactionTick++
                        },
                        modifier = seekMod
                    )
                    }

                    if (isFullscreen) {
                        // Fullscreen: seek bar with the remaining time at its right end.
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Spacer(modifier = Modifier.width(4.dp))
                            PlayerClock(
                                text = { formatPlayerTime(effectivePos()) },
                                style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
                                color = Color.White,
                                maxLines = 1,
                                modifier = Modifier.testTag("player_play_pause")
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            seekBarContent(Modifier.weight(1f).height(30.dp))
                            Spacer(modifier = Modifier.width(10.dp))
                            if (safeDuration > 0L) {
                                PlayerClock(
                                    text = { "-" + formatPlayerTime((safeDuration - effectivePos()).coerceAtLeast(0L)) },
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"),
                                    color = Color.White.copy(alpha = 0.85f),
                                    maxLines = 1,
                                    modifier = Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.12f)).padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                    } else {
                    seekBarContent(Modifier.fillMaxWidth().height(26.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Spacer(modifier = Modifier.width(4.dp))
                        PlayerClock(
                            text = { formatPlayerTime(effectivePos()) },
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                fontFeatureSettings = "tnum"
                            ),
                            color = Color.White,
                            maxLines = 1,
                            modifier = Modifier.testTag("player_play_pause")
                        )
                        Text(
                            text = "  /  " + formatPlayerTime(safeDuration),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                fontFeatureSettings = "tnum"
                            ),
                            color = Color.White.copy(alpha = 0.62f),
                            maxLines = 1
                        )

                        Spacer(modifier = Modifier.weight(1f))

                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (onNextEpisode != null) {
                            TopOverlayActionItem(
                                icon = Icons.Rounded.SkipNext,
                                label = "Next episode",
                                active = false,
                                busy = nextBusy != null,
                                onClick = { interactionTick++; onNextEpisode() },
                                round = true,
                                small = true,
                                testTag = "player_next_episode_button"
                            )
                        }
                        if (streams.isNotEmpty() || audioTracks.isNotEmpty() || dubLanguages.size > 1) {
                            TopOverlayActionItem(
                                icon = Icons.Rounded.Translate,
                                label = "Audio",
                                active = false,
                                onClick = {
                                    interactionTick++
                                    openPanel = PlayerPanel.AUDIO
                                },
                                round = true,
                                small = true,
                                testTag = "player_audio_button"
                            )
                        }

                        run {
                            TopOverlayActionItem(
                                icon = Icons.Rounded.ClosedCaption,
                                label = "Subtitles",
                                active = selectedCaption != null,
                                onClick = {
                                    interactionTick++
                                    openPanel = PlayerPanel.CAPTIONS
                                },
                                round = true,
                                small = true,
                                testTag = "player_caption_button"
                            )
                        }

                        if (streams.isNotEmpty() || videoTracks.size > 1) {
                            TopOverlayActionItem(
                                icon = Icons.Rounded.HighQuality,
                                label = "Quality · " + when {
                                    videoTracks.size > 1 && videoAuto -> "Auto"
                                    videoTracks.size > 1 -> videoTracks.firstOrNull { it.selected }?.label ?: "Auto"
                                    AutoQuality.follows(selectedStream) -> "Auto"
                                    else -> selectedStream.quality.ifBlank { "HD" }
                                },
                                active = false,
                                onClick = {
                                    interactionTick++
                                    openPanel = PlayerPanel.QUALITY
                                },
                                round = true,
                                small = true,
                                testTag = "player_quality_button"
                            )
                        }

                        }
                        // Full screen has "Resize" and "Exit" in the labelled bar below: only portrait keeps these two here.
                        if (!isFullscreen) IconButton(
                            onClick = {
                                interactionTick++
                                resizeToastText = "Display: ${resizeOption.next().label}"
                                resizeToastTick++
                                onCycleResize()
                            },
                            modifier = Modifier
                                .size(40.dp)
                                .testTag("player_resize_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AspectRatio,
                                contentDescription = "Change aspect ratio",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        if (!isFullscreen) IconButton(
                            onClick = {
                                interactionTick++
                                onToggleFullscreen()
                            },
                            modifier = Modifier
                                .size(40.dp)
                                .testTag("player_fullscreen_button")
                        ) {
                            Icon(
                                imageVector = if (isFullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                                contentDescription = if (isFullscreen) "Exit fullscreen" else "Enter fullscreen",
                                tint = Color.White,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                    }
                    // Full screen: player buttons in one bar under the seek bar, with labels.
                    if (isFullscreen) {
                    // A narrow phone, or one more button for the next episode: a little closer together, so no name is cut.
                    val tight = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp < if (onNextEpisode != null) 830 else 700
                    androidx.compose.runtime.CompositionLocalProvider(LocalTightBar provides tight) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = if (isFullscreen) 6.dp else 2.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Lock screen toggle in Fullscreen mode
                        if (isFullscreen) {
                            TopOverlayActionItem(
                                icon = Icons.Rounded.LockOpen,
                                label = "Lock",
                                active = false,
                                onClick = {
                                    isLocked = true
                                    controlsVisible = true
                                    interactionTick++
                                },
                                showLabel = isFullscreen,
                                testTag = "player_lock_button"
                            )
                        }
                        // Every player has Resize (web-page videos change it through onCycleResize).
                        run {
                            TopOverlayActionItem(
                                icon = Icons.Rounded.AspectRatio,
                                label = "Resize · " + resizeOption.label,
                                active = resizeOption != VideoResizeOption.FIT || zoomLevel > 1.01f,
                                onClick = {
                                    // One tap changes the picture right away (no list to pick from).
                                    interactionTick++
                                    val next = resizeOption.next()
                                    if (onSetResize != null) onSetResize(next) else onCycleResize()
                                    resizeToastText = "Display: ${next.label}"
                                    resizeToastTick++
                                },
                                showLabel = isFullscreen,
                                testTag = "player_zoom_button"
                            )
                        }

                        if (streams.isNotEmpty() || videoTracks.size > 1) {
                            TopOverlayActionItem(
                                icon = Icons.Rounded.HighQuality,
                                label = "Quality",
                                active = false,
                                onClick = {
                                    interactionTick++
                                    openPanel = if (openPanel == PlayerPanel.QUALITY) null else PlayerPanel.QUALITY
                                },
                                showLabel = isFullscreen,
                                testTag = "player_quality_button",
                                expanded = openPanel == PlayerPanel.QUALITY,
                                onBounds = { panelAnchors[PlayerPanel.QUALITY] = it }
                            )
                        }

                        if (streams.isNotEmpty() || audioTracks.isNotEmpty() || dubLanguages.size > 1) {
                            TopOverlayActionItem(
                                icon = Icons.Rounded.Translate,
                                // The language that is heard; "Audio" while it isn't known.
                                label = LinkLists.heard(audioTracks, selectedStream, dubLanguages, currentDub).also { soundNews } ?: "Audio",
                                name = "Audio",
                                short = true,
                                active = false,
                                onClick = {
                                    interactionTick++
                                    openPanel = if (openPanel == PlayerPanel.AUDIO) null else PlayerPanel.AUDIO
                                },
                                showLabel = isFullscreen,
                                testTag = "player_audio_button",
                                expanded = openPanel == PlayerPanel.AUDIO,
                                onBounds = { panelAnchors[PlayerPanel.AUDIO] = it }
                            )
                        }

                        run {
                            TopOverlayActionItem(
                                icon = Icons.Rounded.ClosedCaption,
                                label = "Subtitles",
                                active = selectedCaption != null,
                                onClick = {
                                    interactionTick++
                                    openPanel = if (openPanel == PlayerPanel.CAPTIONS) null else PlayerPanel.CAPTIONS
                                },
                                showLabel = isFullscreen,
                                testTag = "player_caption_button",
                                expanded = openPanel == PlayerPanel.CAPTIONS,
                                onBounds = { panelAnchors[PlayerPanel.CAPTIONS] = it }
                            )
                        }

                        if (onNextEpisode != null) {
                            TopOverlayActionItem(
                                icon = Icons.Rounded.SkipNext,
                                label = if (nextBusy != null) "Loading…" else "Next" + (nextEpisodeLabel?.let { " · $it" } ?: " episode"),
                                active = false,
                                busy = nextBusy != null,
                                onClick = { interactionTick++; onNextEpisode() },
                                showLabel = isFullscreen,
                                testTag = "player_next_episode_button"
                            )
                        }
                        TopOverlayActionItem(
                            icon = Icons.Rounded.FullscreenExit,
                            label = "Exit",
                            active = false,
                            onClick = {
                                interactionTick++
                                onToggleFullscreen()
                            },
                            showLabel = isFullscreen,
                            testTag = "player_fullscreen_button"
                        )
                    }
                    }
                    }
                }
            }
        }

        var sourcesOpen by remember(openPanel) { mutableStateOf(false) }
        // The options of one panel (used by the bottom sheet and by the full-screen menus).
        val panelItems: androidx.compose.foundation.lazy.LazyListScope.(PlayerPanel?) -> Unit = { panel ->
                        when (panel) {
                                PlayerPanel.QUALITY -> {
                                    // Each quality once: the video's own levels first, then the other links of the same language.
                                    val levels = if (videoTracks.size > 1) videoTracks else emptyList()
                                    fun stepOf(label: String) = QualityLadder.stepFor(QualityLadder.valueOf(label))?.value ?: 0
                                    val pool = LinkLists.sameSound(streams, selectedStream)
                                    val sources = LinkLists.sources(pool, streams)
                                    val steps = levels.map { stepOf(it.label) } + pool.map { QualityLadder.stepFor(QualityLadder.valueOf(it))?.value ?: 0 }
                                    val autoLink = LinkLists.linkFor(pool, 0, selectedStream)
                                    // Separate files have Auto too, in every language: the app picks the file (see AutoQuality).
                                    val filesAuto = levels.isEmpty() && AutoQuality.fits(selectedStream)
                                    val onAuto = if (levels.isNotEmpty()) videoAuto else QualityLadder.valueOf(selectedStream) <= 0 || AutoQuality.follows(selectedStream)
                                    val current = when {
                                        onAuto -> 0
                                        levels.isNotEmpty() -> levels.firstOrNull { it.selected }?.let { stepOf(it.label) } ?: 0
                                        else -> stepOf(selectedStream.quality.ifBlank { selectedStream.label })
                                    }
                                    val seen = QualityLadder.stepFor(playingHeight)
                                    if (sourcesOpen && sources.size > 1) {
                                        item(key = "src_back") { MenuLine("Source", "", back = true, tag = "player_source_back") { sourcesOpen = false; interactionTick++ } }
                                        items(sources, key = { "src_" + it.number }) { sv ->
                                            val best = sv.rows.firstOrNull { it.step != null }
                                            val here = sv.number == com.example.data.remote.QualityPlan.serverOf(selectedStream)
                                            MenuLine(sv.name, when {
                                                best != null -> qualityName(best.step!!)
                                                sv.rows.all { LinkLists.isWebPage(it.stream) } -> "Web player"
                                                else -> "Auto"
                                            }, selected = here, tag = "player_source_" + sv.number) {
                                                openPanel = null; interactionTick++
                                                if (!here) LinkLists.fromServer(sv, current.takeIf { it > 0 } ?: seen?.value ?: 0, onAuto, selectedStream)?.let { o ->
                                                    if (PremiumAccess.isLocked(o)) PremiumAccess.ask(ctx) else { if (QualityLadder.valueOf(o) <= 0) onSelectVideoTrack(null); onSelectStream(o) }
                                                }
                                            }
                                        }
                                    } else {
                                        if (levels.isNotEmpty() || autoLink != null || onAuto || filesAuto) item(key = "q_auto") {
                                            PanelOptionCard(
                                                title = if (onAuto && seen != null) "Auto · ${qualityName(seen)}" else "Auto",
                                                badge = null, subtitle = "", selected = onAuto, compact = !isFullscreen,
                                                onClick = {
                                                    openPanel = null; interactionTick++
                                                    onSelectVideoTrack(null)
                                                    AutoQuality.byHand = false
                                                    if (levels.isEmpty() && !onAuto) (autoLink ?: AutoQuality.start(listOf(selectedStream) + pool.filter { it.url != selectedStream.url }, anyLanguage = true))
                                                        ?.takeIf { it.url != selectedStream.url }?.let(onSelectStream)
                                                }
                                            )
                                        }
                                        items(QualityLadder.steps.filter { it.value in steps }, key = { "q_" + it.value }) { step ->
                                            val level = levels.filter { stepOf(it.label) == step.value }.maxByOrNull { QualityLadder.valueOf(it.label) }
                                            val link = if (level == null) LinkLists.linkFor(pool, step.value, selectedStream) else null
                                            val locked = PremiumAccess.isLocked(step.value)
                                            PanelOptionCard(
                                                title = qualityName(step), badge = null, subtitle = if (locked) "Premium" else "",
                                                selected = current == step.value, compact = !isFullscreen,
                                                onClick = {
                                                    openPanel = null
                                                    if (locked) { PremiumAccess.ask(ctx); return@PanelOptionCard }
                                                    interactionTick++
                                                    if (current == step.value) return@PanelOptionCard
                                                    if (level != null) { onSelectVideoTrack(level); return@PanelOptionCard }
                                                    if (link != null) AutoQuality.byHand = true
                                                    // Auto was playing this very quality: nothing to load.
                                                    if (link != null && !(filesAuto && stepOf(selectedStream.quality.ifBlank { selectedStream.label }) == step.value)) onSelectStream(link)
                                                }
                                            )
                                        }
                                        if (sources.size > 1) item(key = "src") {
                                            Box(Modifier.padding(vertical = 4.dp).fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.12f)))
                                            MenuLine("Source", sources.firstOrNull { it.number == com.example.data.remote.QualityPlan.serverOf(selectedStream) }?.name.orEmpty(), forward = true, tag = "player_source_button") {
                                                sourcesOpen = true; interactionTick++
                                            }
                                        }
                                    }
                                }
                                PlayerPanel.ZOOM -> {
                                    // Like Netflix: just Fit and Fill (pinch with two fingers to switch).
                                    val fits = listOf(
                                        VideoResizeOption.FIT to "Whole picture",
                                        VideoResizeOption.FILL to "Exactly the size of your screen",
                                        VideoResizeOption.ZOOM to "Fill the screen · or pinch out",
                                        VideoResizeOption.CROP to "Zoom in more, cut the black bars"
                                    )
                                    items(fits, key = { "fit_" + it.first.name }) { (opt, desc) ->
                                        PanelOptionCard(
                                            title = opt.label,
                                            badge = null,
                                            subtitle = desc,
                                            selected = resizeOption == opt && zoomLevel <= 1.01f,
                                            compact = !isFullscreen,
                                            onClick = {
                                                interactionTick++
                                                onSetResize?.invoke(opt)
                                                resizeToastText = "Display: ${opt.label}"
                                                resizeToastTick++
                                            }
                                        )
                                    }
                                }
                                PlayerPanel.SPEED -> items(listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)) { sp ->
                                    PanelOptionCard(
                                        title = if (sp == 1.0f) "Normal" else "${sp}x",
                                        badge = null,
                                        subtitle = if (sp == 1.0f) "1.0x" else "",
                                        selected = sp == playbackSpeed,
                                        compact = !isFullscreen,
                                        onClick = {
                                            openPanel = null
                                            interactionTick++
                                            onSetSpeed?.invoke(sp)
                                        }
                                    )
                                }
                                PlayerPanel.CAPTIONS -> {
                                    item(key = "cc_off") {
                                        PanelOptionCard(
                                            title = "Off",
                                            badge = null,
                                            subtitle = "",
                                            selected = selectedCaption == null && textTracks.none { it.selected },
                                            compact = !isFullscreen,
                                            onClick = {
                                                openPanel = null
                                                interactionTick++
                                                onSelectCaption(null)
                                                onDisableEmbeddedText()
                                            }
                                        )
                                    }
                                    items(captions, key = { "cc_" + it.url }) { track ->
                                        PanelOptionCard(
                                            title = track.label.ifBlank { track.language },
                                            badge = null,
                                            subtitle = track.language.uppercase().take(6),
                                            selected = selectedCaption?.url == track.url,
                                            compact = !isFullscreen,
                                            onClick = {
                                                openPanel = null
                                                interactionTick++
                                                onSelectCaption(track)
                                            }
                                        )
                                    }
                                    val selectedLocal = selectedCaption?.takeIf { sc -> captions.none { it.url == sc.url } }
                                    if (selectedLocal != null) {
                                        item(key = "cc_local_sel") {
                                            PanelOptionCard(
                                                title = selectedLocal.label.substringBeforeLast('.').take(14),
                                                badge = "FILE",
                                                subtitle = "From phone",
                                                selected = true,
                                                compact = !isFullscreen,
                                                onClick = { openPanel = null; interactionTick++ }
                                            )
                                        }
                                    }
                                    val embedded = textTracks.filter { t -> selectedCaption == null || t.label != selectedCaption.label }
                                    items(embedded, key = { "et_" + it.key }) { t ->
                                        PanelOptionCard(
                                            title = t.label,
                                            badge = "IN",
                                            subtitle = "Built-in",
                                            selected = t.selected && selectedCaption == null,
                                            compact = !isFullscreen,
                                            onClick = {
                                                openPanel = null
                                                interactionTick++
                                                if (selectedCaption != null) onSelectCaption(null)
                                                onSelectTrack(t)
                                            }
                                        )
                                    }
                                    item(key = "cc_ai") {
                                        PanelOptionCard(
                                            title = "AI Translate",
                                            badge = "AI",
                                            subtitle = "Any language",
                                            selected = false,
                                            compact = !isFullscreen,
                                            onClick = {
                                                interactionTick++
                                                val hasSource = selectedCaption != null || captions.isNotEmpty()
                                                if (hasSource) {
                                                    openPanel = PlayerPanel.TRANSLATE
                                                } else if (OnlineSubtitles.enabled) {
                                                    // No subtitle in the video: find one online, then translate it.
                                                    openPanel = null
                                                    com.example.i18n.Toast.makeText(ctx, "সাবটাইটেল খোঁজা হচ্ছে…", com.example.i18n.Toast.LENGTH_SHORT).show()
                                                    translateScope.launch {
                                                        when (val r = OnlineSubtitles.find(title)) {
                                                            is OnlineSubtitles.Result.Found -> {
                                                                onSelectCaption(r.track)
                                                                if (r.isBangla) {
                                                                    com.example.i18n.Toast.makeText(ctx, "বাংলা সাবটাইটেল পাওয়া গেছে", com.example.i18n.Toast.LENGTH_SHORT).show()
                                                                } else {
                                                                    com.example.i18n.Toast.makeText(ctx, "ইংরেজি সাবটাইটেল পাওয়া গেছে। ভাষা বেছে নিন, AI অনুবাদ করে দেবে।", com.example.i18n.Toast.LENGTH_LONG).show()
                                                                    openPanel = PlayerPanel.TRANSLATE
                                                                }
                                                            }
                                                            is OnlineSubtitles.Result.Failed ->
                                                                com.example.i18n.Toast.makeText(ctx, r.message, com.example.i18n.Toast.LENGTH_LONG).show()
                                                        }
                                                    }
                                                } else {
                                                    openPanel = null
                                                    com.example.i18n.Toast.makeText(
                                                        ctx,
                                                        "এই ভিডিওতে আলাদা সাবটাইটেল নেই। ভিডিওর ছবিতে লাগানো লেখা অনুবাদ করা যায় না। CC থেকে অন্য সাবটাইটেল বেছে নিন।",
                                                        com.example.i18n.Toast.LENGTH_LONG
                                                    ).show()
                                                }
                                            }
                                        )
                                    }
                                    item(key = "cc_pick") {
                                        PanelOptionCard(
                                            title = "+ Add file",
                                            badge = null,
                                            subtitle = ".srt .vtt .ass",
                                            selected = false,
                                            compact = !isFullscreen,
                                            onClick = {
                                                openPanel = null
                                                interactionTick++
                                                runCatching { subtitleFilePicker.launch(arrayOf("*/*")) }
                                            }
                                        )
                                    }
                                }
                                PlayerPanel.TRANSLATE -> {
                                    items(SubtitleTranslator.languages, key = { "tl_" + it.code }) { lang ->
                                        PanelOptionCard(
                                            title = lang.name,
                                            badge = null,
                                            subtitle = "AI",
                                            selected = false,
                                            compact = !isFullscreen,
                                            onClick = {
                                                openPanel = null
                                                interactionTick++
                                                val source = selectedCaption
                                                    ?: captions.firstOrNull {
                                                        it.language.startsWith("en", true) || it.label.contains("english", true)
                                                    }
                                                    ?: captions.firstOrNull()
                                                if (source != null && translateProgress == null) {
                                                    translateLabel = lang.name
                                                    translateProgress = 0f
                                                    translateScope.launch {
                                                        try {
                                                            val track = SubtitleTranslator.translate(ctx, source, lang) { p ->
                                                                translateProgress = p
                                                            }
                                                            onSelectCaption(track)
                                                            com.example.i18n.Toast.makeText(ctx, "${lang.name} subtitles ready", com.example.i18n.Toast.LENGTH_SHORT).show()
                                                        } catch (e: Exception) {
                                                            com.example.i18n.Toast.makeText(
                                                                ctx,
                                                                "Translation failed: ${e.message ?: "check internet for the first download"}",
                                                                com.example.i18n.Toast.LENGTH_LONG
                                                            ).show()
                                                        } finally {
                                                            translateProgress = null
                                                        }
                                                    }
                                                }
                                            }
                                        )
                                    }
                                }
                                PlayerPanel.AUDIO -> {
                                    val sounds = LinkLists.sounds(audioTracks, streams, selectedStream, dubLanguages, currentDub).also { soundNews }
                                    items(sounds, key = { "au_" + it.name }) { a ->
                                        PanelOptionCard(
                                            title = a.name,
                                            badge = null,
                                            subtitle = if (sounds.size <= 1) "Only this audio for this video" else if (a.on) "Playing now" else if (a.name == "Original" || a.name == com.example.data.remote.TrueSound.film) "Original audio" else if (a.track != null) "Built-in audio" else "Dubbed",
                                            selected = a.on,
                                            compact = !isFullscreen,
                                            onClick = {
                                                openPanel = null
                                                interactionTick++
                                                // Inside the video first (at once), then a link that is here already, then a copy that has to be asked for.
                                                if (!a.on) when {
                                                    a.track != null -> { SoundPick.language = a.name; onSelectTrack(a.track) }
                                                    a.stream != null -> { SoundPick.language = a.name; onSelectStream(a.stream) }
                                                    a.dub != null -> onPickDub(a.dub)
                                                }
                                            }
                                        )
                                    }
                                }
                                null -> {}
                            }
        }
        val captionStyleRow: @Composable () -> Unit = {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Size", style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.8f))
                        listOf("S", "M", "L", "XL").forEachIndexed { idx, lbl ->
                            val sel = AppSettings.subtitleSize == idx
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(if (sel) CinedorMagenta else Color.White.copy(alpha = 0.14f))
                                    .clickable { AppSettings.setSubtitleSize(ctx, idx); interactionTick++ },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(lbl, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = Color.White)
                            }
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (AppSettings.subtitleBackground) CinedorMagenta else Color.White.copy(alpha = 0.14f))
                                .clickable { AppSettings.setSubtitleBackground(ctx, !AppSettings.subtitleBackground); interactionTick++ }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text("Background", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = Color.White)
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 20.dp, bottom = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Position", style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.8f))
                        AppSettings.subtitlePositionLabels.forEachIndexed { idx, lbl ->
                            val sel = AppSettings.subtitlePosition == idx
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (sel) CinedorMagenta else Color.White.copy(alpha = 0.14f))
                                    .clickable { AppSettings.setSubtitlePosition(ctx, idx); interactionTick++ }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text(lbl, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = Color.White)
                            }
                        }
                    }
        }

        // The same subtitle size / background choice, small enough for the full-screen menu.
        val menuCaptionStyle: @Composable () -> Unit = {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                listOf("S", "M", "L", "XL").forEachIndexed { idx, lbl ->
                    val sel = AppSettings.subtitleSize == idx
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(if (sel) Color.White.copy(alpha = 0.9f) else Color.White.copy(alpha = 0.12f))
                            .clickable { AppSettings.setSubtitleSize(ctx, idx); interactionTick++ },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(lbl, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = if (sel) Color.Black else Color.White)
                    }
                }
                Spacer(Modifier.weight(1f))
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (AppSettings.subtitleBackground) Color.White.copy(alpha = 0.9f) else Color.White.copy(alpha = 0.12f))
                        .clickable { AppSettings.setSubtitleBackground(ctx, !AppSettings.subtitleBackground); interactionTick++ },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Rounded.ClosedCaption,
                        contentDescription = "Subtitle background",
                        tint = if (AppSettings.subtitleBackground) Color.Black else Color.White,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AppSettings.subtitlePositionLabels.forEachIndexed { idx, lbl ->
                    val sel = AppSettings.subtitlePosition == idx
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (sel) Color.White.copy(alpha = 0.9f) else Color.White.copy(alpha = 0.12f))
                            .clickable { AppSettings.setSubtitlePosition(ctx, idx); interactionTick++ }
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                    ) {
                        Text(lbl, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = if (sel) Color.Black else Color.White)
                    }
                }
            }
        }

        // Next Episode near the end (credits), like Netflix: one tap starts the next one. It has to be in here:
        // this layer takes every touch, so a button under it is seen but can't be tapped.
        if (inCredits && onNextEpisode != null && !isLocked) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 16.dp, bottom = if (isFullscreen) 110.dp else 64.dp)
                    .glassAccent(RoundedCornerShape(50))
                    .clickable(enabled = nextBusy == null) { onNextEpisode() }
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (nextBusy != null) androidx.compose.material3.CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.padding(1.dp).size(18.dp))
                else Icon(Icons.Rounded.SkipNext, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    if (nextBusy != null) "Loading $nextBusy…" else "Next Episode" + (nextEpisodeLabel?.let { " · $it" } ?: ""),
                    color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold
                )
            }
        }

        // Options panel (quality / speed / subtitles)
        val menuAnchor = openPanel?.let { panelAnchors[it] }
        if (isFullscreen && openPanel != null && menuAnchor != null) {
            AnchoredPanelMenu(
                anchor = menuAnchor.translate(-overlayOrigin),
                panel = openPanel!!,
                onDismiss = { openPanel = null; interactionTick++ },
                items = panelItems,
                footer = if (openPanel == PlayerPanel.CAPTIONS) menuCaptionStyle else null
            )
        }
        AnimatedVisibility(
            visible = openPanel != null && !(isFullscreen && menuAnchor != null),
            enter = fadeIn(tween(160)),
            exit = fadeOut(tween(160)),
            modifier = Modifier.fillMaxSize()
        ) {
            val panel = openPanel
            // Subtitles inside the small player: the list gets the whole height, size and position wait behind "Style".
            val slim = panel == PlayerPanel.CAPTIONS && !isFullscreen
            var styleOpen by remember(panel) { mutableStateOf(false) }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.55f))
                    .pointerInput(Unit) { detectTapGestures { openPanel = null; interactionTick++ } },
                contentAlignment = Alignment.BottomCenter
            ) {
                // A list that rises from the bottom: title and close on top, one option per line.
                val sheetShape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
                Column(
                    modifier = Modifier
                        .then(if (isFullscreen) Modifier.widthIn(max = 560.dp) else Modifier)
                        .fillMaxWidth()
                        .then(if (slim) Modifier.fillMaxHeight() else Modifier)
                        .heightIn(max = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * (if (isFullscreen) 0.86f else 0.6f)).dp)
                        .clip(sheetShape)
                        .background(Color(0xF2141418))
                        .border(1.dp, Color.White.copy(alpha = 0.10f), sheetShape)
                        .pointerInput(Unit) { detectTapGestures { } }
                        .testTag("player_option_sheet"),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (!slim) Box(
                        Modifier
                            .padding(top = 8.dp)
                            .size(width = 38.dp, height = 4.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.35f))
                    )
                    Row(
                        Modifier.fillMaxWidth().padding(start = 20.dp, end = 6.dp, top = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                    Text(
                        text = when (panel) {
                            PlayerPanel.QUALITY -> "Video quality"
                            PlayerPanel.SPEED -> "Playback speed"
                            PlayerPanel.ZOOM -> "Zoom & fit"
                            PlayerPanel.CAPTIONS -> "Subtitles"
                            PlayerPanel.AUDIO -> "Audio language"
                            PlayerPanel.TRANSLATE -> "AI translate subtitles to…"
                            null -> ""
                        },
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, fontSize = 17.sp),
                        color = Color.White,
                        modifier = Modifier.weight(1f)
                    )
                    if (slim) Row(
                        Modifier
                            .clip(CircleShape)
                            .background(if (styleOpen) CinedorMagenta else Color.White.copy(alpha = 0.12f))
                            .clickable { styleOpen = !styleOpen; interactionTick++ }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                            .testTag("caption_style_button"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.FormatSize, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Style", color = Color.White, fontSize = 12.5.sp, maxLines = 1)
                    }
                    IconButton(onClick = { openPanel = null; interactionTick++ }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = Color.White.copy(alpha = 0.85f))
                    }
                    }
                    if (!slim || !styleOpen) androidx.compose.runtime.CompositionLocalProvider(LocalSlimRows provides slim) {
                        LazyColumn(
                            modifier = Modifier.weight(1f, fill = false).fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(if (slim) 0.dp else 2.dp),
                            contentPadding = PaddingValues(start = 10.dp, end = 10.dp, bottom = 8.dp)
                        ) {
                            panelItems(panel)
                        }
                    }
                    if (panel == PlayerPanel.CAPTIONS && (!slim || styleOpen)) captionStyleRow()
                }
            }
        }
    }
}

/** The bar of the full screen on a phone too narrow for it. */
private val LocalTightBar = androidx.compose.runtime.staticCompositionLocalOf { false }

@Composable
private fun TopOverlayActionItem(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    testTag: String,
    showLabel: Boolean = false,
    round: Boolean = false,
    small: Boolean = false,
    expanded: Boolean? = null,
    onBounds: ((androidx.compose.ui.geometry.Rect) -> Unit)? = null,
    /** What it is called when [label] is its value. */
    name: String = label,
    /** A long label ends in "…". */
    short: Boolean = false,
    /** At work: a wheel instead of the icon, and no taps. */
    busy: Boolean = false
) {
    val tight = LocalTightBar.current
    if (round) {
        Box(
            modifier = Modifier
                .size(if (small) 28.dp else 30.dp)
                .clip(CircleShape)
                .background(if (active) CinedorMagenta else Color.Black.copy(alpha = 0.42f))
                .border(1.dp, Color.White.copy(alpha = if (active) 0f else 0.18f), CircleShape)
                .clickable(enabled = !busy, onClick = onClick)
                .testTag(testTag),
            contentAlignment = Alignment.Center
        ) {
            if (busy) androidx.compose.material3.CircularProgressIndicator(color = Color.White, strokeWidth = 1.5.dp, modifier = Modifier.size(14.dp))
            else Icon(imageVector = icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(if (small) 15.dp else 16.dp))
        }
        return
    }
    val tint = if (active) CinedorMagenta else Color.White
    val open = expanded == true
    Row(
        modifier = Modifier
            .then(if (onBounds != null) Modifier.onGloballyPositioned { onBounds(it.boundsInRoot()) } else Modifier)
            .clip(RoundedCornerShape(12.dp))
            .background(if (open) Color.White.copy(alpha = 0.14f) else Color.Transparent)
            .clickable(enabled = !busy, onClick = onClick)
            .padding(horizontal = if (showLabel && !tight) 10.dp else if (showLabel) 3.dp else 6.dp, vertical = 8.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (busy) androidx.compose.material3.CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.padding(2.dp).size(if (showLabel && !tight) 18.dp else 15.dp))
        else Icon(imageVector = icon, contentDescription = name, tint = tint, modifier = Modifier.size(if (showLabel && !tight) 22.dp else if (showLabel) 18.dp else 20.dp))
        if (showLabel) {
            Spacer(Modifier.width(if (tight) 4.dp else 7.dp))
            val size = if (tight) 11.5.sp else 13.sp
            val most = with(androidx.compose.ui.platform.LocalDensity.current) { (size * 5.2f).toDp() }
            Text(label, color = tint, fontSize = size, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = if (short) Modifier.widthIn(max = most) else Modifier)
            if (expanded != null) {
                Spacer(Modifier.width(if (tight) 0.dp else 3.dp))
                Icon(
                    imageVector = if (open) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                    contentDescription = null,
                    tint = tint.copy(alpha = 0.8f),
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

/** "4K", "2K", "1080p" … */
internal fun qualityName(step: QualityLadder.Step): String = if (step.value >= 1440) step.badge else step.label

/** One line of the Quality menu that leads to the servers, back from them, or names one. */
@Composable
private fun MenuLine(title: String, end: String, selected: Boolean = false, back: Boolean = false, forward: Boolean = false, tag: String = "", onClick: () -> Unit) {
    val small = LocalMenuRows.current
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .background(if (selected) (if (small) Color.White.copy(alpha = 0.13f) else AccentBright.copy(alpha = 0.16f)) else Color.Transparent)
            .clickable(onClick = onClick).heightIn(min = 44.dp).padding(horizontal = 12.dp, vertical = 6.dp).testTag(tag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (back) { Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Back", tint = Color.White, modifier = Modifier.size(20.dp).rotate(90f)); Spacer(Modifier.width(4.dp)) }
        Text(title, Modifier.weight(1f), color = if (selected && !small) AccentBright else Color.White, fontSize = 15.5.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        if (end.isNotEmpty()) Text(end, color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp, maxLines = 1)
        if (forward) Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = null, tint = Color.White.copy(alpha = 0.6f), modifier = Modifier.size(18.dp).rotate(-90f))
        if (selected) { Spacer(Modifier.width(6.dp)); Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = if (small) Color.White else AccentBright, modifier = Modifier.size(20.dp)) }
    }
}

/** Set while options are drawn as a small full-screen menu: one plain line each. */
private val LocalMenuRows = androidx.compose.runtime.staticCompositionLocalOf { false }

/** Set for the subtitles in the small player: one low line each, so three fit at once. */
private val LocalSlimRows = androidx.compose.runtime.staticCompositionLocalOf { false }

/**
 * Full screen: the options of one button as a small frosted list right above that button,
 * with a thin scroll bar on the right. Tapping anywhere else closes it.
 */
@Composable
private fun AnchoredPanelMenu(
    anchor: androidx.compose.ui.geometry.Rect,
    panel: PlayerPanel,
    onDismiss: () -> Unit,
    items: androidx.compose.foundation.lazy.LazyListScope.(PlayerPanel?) -> Unit,
    footer: (@Composable () -> Unit)?
) {
    val density = androidx.compose.ui.platform.LocalDensity.current
    androidx.compose.foundation.layout.BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) { detectTapGestures { onDismiss() } }
    ) {
        val menuW = 236.dp
        val gap = 10.dp
        val maxW = maxWidth
        val anchorCx = with(density) { anchor.center.x.toDp() }
        val anchorTop = with(density) { anchor.top.toDp() }
        val x = (anchorCx - menuW / 2).coerceIn(8.dp, (maxW - menuW - 8.dp).coerceAtLeast(8.dp))
        val bottomSpace = (maxHeight - anchorTop + gap).coerceAtLeast(0.dp)
        // Stay under the top bar (title, Speed, Cast, PiP).
        val maxH = (anchorTop - gap - 76.dp).coerceIn(120.dp, 300.dp)
        val shape = RoundedCornerShape(18.dp)
        val listState = androidx.compose.foundation.lazy.rememberLazyListState()
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .padding(start = x, bottom = bottomSpace)
                .width(menuW)
                .heightIn(max = maxH)
                .shadow(18.dp, shape, ambientColor = Color.Black, spotColor = Color.Black)
                .clip(shape)
                .background(
                    androidx.compose.ui.graphics.Brush.verticalGradient(
                        listOf(Color(0xF73A393F), Color(0xF7262529))
                    )
                )
                .border(1.dp, Color.White.copy(alpha = 0.16f), shape)
                .pointerInput(Unit) { detectTapGestures { } }
                .testTag("player_option_menu_" + panel.name.lowercase())
        ) {
            Box(Modifier.weight(1f, fill = false)) {
                androidx.compose.runtime.CompositionLocalProvider(LocalMenuRows provides true) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(start = 8.dp, end = 14.dp, top = 8.dp, bottom = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) { items(panel) }
                }
                // Thin scroll bar, only when the list is longer than the box.
                val info = listState.layoutInfo
                val total = info.totalItemsCount
                val shown = info.visibleItemsInfo.size
                if (total > 0 && (listState.canScrollForward || listState.canScrollBackward)) {
                    val frac = (shown - 1).coerceAtLeast(1).toFloat() / total
                    val pos = listState.firstVisibleItemIndex.toFloat() / (total - shown).coerceAtLeast(1)
                    androidx.compose.foundation.layout.BoxWithConstraints(
                        Modifier
                            .align(Alignment.CenterEnd)
                            .padding(end = 5.dp, top = 14.dp, bottom = 14.dp)
                            .width(3.dp)
                            .matchParentSize()
                    ) {
                        val barH = maxHeight * frac.coerceIn(0.15f, 1f)
                        Box(
                            Modifier
                                .align(Alignment.TopEnd)
                                .offset(y = (maxHeight - barH) * pos.coerceIn(0f, 1f))
                                .width(3.dp)
                                .height(barH)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.45f))
                        )
                    }
                }
            }
            if (footer != null) {
                Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.10f)))
                footer()
            }
        }
    }
}

/** A running time label: only this text is redrawn when the clock ticks. */
@Composable
private fun PlayerClock(
    text: () -> String,
    style: androidx.compose.ui.text.TextStyle,
    color: Color,
    maxLines: Int,
    modifier: Modifier = Modifier
) {
    Text(text = text(), style = style, color = color, maxLines = maxLines, modifier = modifier)
}

@Composable
private fun SleekVideoSeekBar(
    positionMs: () -> Long,
    bufferedMs: () -> Long,
    durationMs: Long,
    isScrubbing: Boolean,
    onScrubStart: (Long) -> Unit,
    onScrubMove: (Long) -> Unit,
    onScrubEnd: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    var widthPx by remember { mutableFloatStateOf(1f) }
    var dragFraction by remember { mutableFloatStateOf(0f) }

    fun progressFraction() = if (durationMs > 0L) {
        (positionMs().toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f
    fun bufferedFraction() = if (durationMs > 0L) {
        (bufferedMs().toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Box(
        modifier = modifier
            .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(durationMs) {
                detectTapGestures { offset ->
                    if (durationMs > 0L) {
                        val frac = (offset.x / widthPx).coerceIn(0f, 1f)
                        onScrubEnd((frac * durationMs).toLong())
                    }
                }
            }
            .pointerInput(durationMs) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        if (durationMs > 0L) {
                            dragFraction = (offset.x / widthPx).coerceIn(0f, 1f)
                            onScrubStart((dragFraction * durationMs).toLong())
                        }
                    },
                    onHorizontalDrag = { change, _ ->
                        if (durationMs > 0L) {
                            change.consume()
                            dragFraction = (change.position.x / widthPx).coerceIn(0f, 1f)
                            onScrubMove((dragFraction * durationMs).toLong())
                        }
                    },
                    onDragEnd = {
                        if (durationMs > 0L) {
                            onScrubEnd((dragFraction * durationMs).toLong())
                        }
                    },
                    onDragCancel = {
                        if (durationMs > 0L) {
                            onScrubEnd((dragFraction * durationMs).toLong())
                        }
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        if (isScrubbing && durationMs > 0L) {
            val density = androidx.compose.ui.platform.LocalDensity.current
            val bubbleW = with(density) { 64.dp.toPx() }
            val x = (widthPx * progressFraction() - bubbleW / 2f).coerceIn(0f, (widthPx - bubbleW).coerceAtLeast(0f))
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset { androidx.compose.ui.unit.IntOffset(x.toInt(), -with(density) { 34.dp.roundToPx() }) }
                    .width(64.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.Black.copy(alpha = 0.78f))
                    .border(1.dp, CinedorMagenta.copy(alpha = 0.8f), RoundedCornerShape(10.dp))
                    .padding(vertical = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = formatPlayerTime(positionMs()),
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontFeatureSettings = "tnum"
                    ),
                    color = Color.White,
                    maxLines = 1
                )
            }
        }
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight()
        ) {
            val centerY = size.height / 2f
            val trackHeight = if (isScrubbing) 5.dp.toPx() else 3.5.dp.toPx()
            val thumbRadius = if (isScrubbing) 8.dp.toPx() else 6.dp.toPx()
            val trackTop = centerY - trackHeight / 2f
            val corner = CornerRadius(trackHeight / 2f, trackHeight / 2f)

            // Unplayed track
            drawRoundRect(
                color = Color.White.copy(alpha = 0.24f),
                topLeft = Offset(0f, trackTop),
                size = Size(size.width, trackHeight),
                cornerRadius = corner
            )

            // Buffered track
            val bufWidth = (size.width * bufferedFraction()).coerceIn(0f, size.width)
            if (bufWidth > 0f) {
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.48f),
                    topLeft = Offset(0f, trackTop),
                    size = Size(bufWidth, trackHeight),
                    cornerRadius = corner
                )
            }

            // Played track (crisp white with subtle Cinedor accent glow while scrubbing)
            val playedWidth = (size.width * progressFraction()).coerceIn(0f, size.width)
            if (playedWidth > 0f) {
                drawRoundRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(CinetorRedDark, CinedorMagenta, CinedorPink)
                    ),
                    topLeft = Offset(0f, trackTop),
                    size = Size(playedWidth, trackHeight),
                    cornerRadius = corner
                )
            }

            // Crisp white circular thumb
            val thumbX = playedWidth.coerceIn(thumbRadius, (size.width - thumbRadius).coerceAtLeast(thumbRadius))
            if (isScrubbing) {
                drawCircle(
                    color = CinedorMagenta.copy(alpha = 0.35f),
                    radius = thumbRadius * 1.65f,
                    center = Offset(thumbX, centerY)
                )
            }
            drawCircle(
                color = Color.White,
                radius = thumbRadius,
                center = Offset(thumbX, centerY)
            )
            drawCircle(
                color = CinedorMagenta,
                radius = thumbRadius * 0.55f,
                center = Offset(thumbX, centerY)
            )
        }
    }
}

internal enum class PlayerPanel { QUALITY, SPEED, CAPTIONS, AUDIO, TRANSLATE, ZOOM }

/** A built-in audio or subtitle track found inside the video stream. */
data class PlayerTrackOption(
    val key: String,
    val label: String,
    val isAudio: Boolean,
    val selected: Boolean,
    val groupIndex: Int,
    val trackIndex: Int
)

internal fun Context.findHostActivityForPlayer(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

internal fun qualityBadge(label: String): String? {
    val n = Regex("(\\d{3,4})").find(label)?.value?.toIntOrNull() ?: return null
    return when {
        n >= 2000 -> "4K"
        n >= 1080 -> "FHD"
        n >= 720 -> "HD"
        else -> "SD"
    }
}

@Composable
private fun PanelOptionCard(
    title: String,
    badge: String?,
    subtitle: String,
    selected: Boolean,
    compact: Boolean,
    onClick: () -> Unit,
    dimmed: Boolean = false
) {
    if (LocalMenuRows.current) {
        val quiet = setOf("Available", "Original audio", "Dubbed", "Built-in", "Built-in audio", "Only this audio for this video", "AI", "1.0x")
        val hint = subtitle.split(" · ")
            .filter { part -> part.isNotBlank() && part !in quiet && !part.startsWith("Cinedor ") && !(part.length <= 6 && part == part.uppercase() && !part.contains(' ')) }
            .joinToString(" · ")
        val rowShape = RoundedCornerShape(11.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .alpha(if (dimmed && !selected) 0.5f else 1f)
                .clip(rowShape)
                .background(if (selected) Color.White.copy(alpha = 0.13f) else Color.Transparent)
                .clickable(onClick = onClick)
                .heightIn(min = 46.dp)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = if (badge != null && badge.length > 1 && badge != "IN" && !title.contains(badge)) "$title ($badge)" else title,
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium, fontSize = 15.5.sp),
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (hint.isNotEmpty()) Text(
                    text = hint,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
                    color = Color.White.copy(alpha = 0.55f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (selected) Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = Color.White, modifier = Modifier.size(20.dp))
        }
        return
    }
    if (LocalSlimRows.current) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(if (selected) AccentBright.copy(alpha = 0.18f) else Color.Transparent)
                .clickable(onClick = onClick)
                .height(44.dp)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium, fontSize = 15.5.sp),
                color = if (selected) AccentBright else Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            // A bare language code ("EN") says nothing next to the language's name.
            if (subtitle.isNotBlank() && !(subtitle.length <= 6 && subtitle == subtitle.uppercase())) Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                color = Color.White.copy(alpha = 0.6f),
                maxLines = 1
            )
            if (selected) {
                Spacer(Modifier.width(8.dp))
                Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = AccentBright, modifier = Modifier.size(20.dp))
            }
        }
        return
    }
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (dimmed && !selected) 0.55f else 1f)
            .clip(shape)
            .background(if (selected) AccentBright.copy(alpha = 0.16f) else Color.Transparent)
            .clickable(onClick = onClick)
            .heightIn(min = 52.dp)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold, fontSize = 15.5.sp),
                    color = if (selected) AccentBright else Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (badge != null) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(5.dp))
                            .border(1.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(5.dp))
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                    ) {
                        Text(
                            text = badge,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 9.5.sp),
                            color = Color.White.copy(alpha = 0.85f)
                        )
                    }
                }
            }
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                    color = Color.White.copy(alpha = 0.6f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (selected) {
            Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = AccentBright, modifier = Modifier.size(22.dp))
        }
    }
}


/** The full-screen player's window. */
object PlayerWindow {
    /**
     * Lets the player reach every edge of the phone, beside the camera too. Without it Android leaves the
     * camera's strip out on one side only, and the picture sits off the middle.
     */
    fun android.view.Window.useWholeScreen(on: Boolean) {
        if (android.os.Build.VERSION.SDK_INT < 28) return
        attributes = attributes.apply {
            layoutInDisplayCutoutMode = when {
                !on -> android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT
                android.os.Build.VERSION.SDK_INT >= 30 -> android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                else -> android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
    }
}

/**
 * The screen brightness changed by swiping in the player. It is kept while a player is on screen
 * (also across the portrait / full screen switch) and handed back to the phone's own setting
 * a moment after the last player closes, so the whole app never stays at the video's brightness.
 */
object PlayerBrightness {
    private var users = 0
    private var override = -1f
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())

    /** The brightness (0..1) a swipe starts from: the one set in the player, else the phone's own. */
    fun current(context: Context): Float {
        if (override >= 0f) return override
        val system = runCatching {
            android.provider.Settings.System.getInt(context.contentResolver, android.provider.Settings.System.SCREEN_BRIGHTNESS) / 255f
        }.getOrNull()
        return (system ?: 0.5f).coerceIn(0.02f, 1f)
    }

    fun apply(activity: android.app.Activity?, value: Float) {
        override = value
        activity?.window?.let { w ->
            val lp = w.attributes
            lp.screenBrightness = value
            w.attributes = lp
        }
    }

    fun enter() {
        users++
        handler.removeCallbacksAndMessages(null)
        // A new player (e.g. portrait -> full screen) keeps the brightness chosen so far.
    }

    fun leave(activity: android.app.Activity?) {
        users = (users - 1).coerceAtLeast(0)
        if (users == 0) {
            handler.postDelayed({
                if (users == 0) {
                    override = -1f
                    activity?.window?.let { w ->
                        val lp = w.attributes
                        lp.screenBrightness = android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                        w.attributes = lp
                    }
                }
            }, 400L)
        }
    }
}
