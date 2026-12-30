package com.example.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.C
import androidx.media3.common.Player
import kotlinx.coroutines.delay

/** Where the video is, and a jump that waits until the remote's button is let go (each jump loads anew). */
class SeekState(private val player: Player) {
    var position by mutableLongStateOf(0L)
        private set
    var duration by mutableLongStateOf(0L)
        private set
    var target by mutableStateOf<Long?>(null)
        private set

    fun read() {
        position = player.currentPosition.coerceAtLeast(0L)
        duration = player.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: 0L
    }

    fun by(ms: Long) { read(); to((target ?: position) + ms) }
    fun to(ms: Long) { target = ms.coerceIn(0L, (duration - 1_000L).coerceAtLeast(0L)) }

    suspend fun settle() {
        val t = target ?: return
        delay(420)
        player.seekTo(t)
        position = t
        target = null
    }
}

@Composable
fun rememberSeek(player: Player, watching: Boolean): SeekState {
    val seek = remember(player) { SeekState(player) }
    LaunchedEffect(seek, watching) { while (watching) { seek.read(); delay(400) } }
    LaunchedEffect(seek, seek.target) { seek.settle() }
    return seek
}

private fun clock(ms: Long): String {
    val s = ms / 1000
    return if (s >= 3600) "%d:%02d:%02d".format(java.util.Locale.ENGLISH, s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(java.util.Locale.ENGLISH, s / 60, s % 60)
}

/** The glass bar at the bottom: time line, back / play / forward, and what can be chosen. */
@Composable
fun PlayerControls(
    seek: SeekState,
    playing: Boolean,
    live: Boolean,
    onPlayPause: () -> Unit,
    playFocus: FocusRequester,
    lineFocus: FocusRequester,
    onAudio: (() -> Unit)?,
    onQuality: () -> Unit,
    onSubtitles: () -> Unit,
    speed: Float,
    onSpeed: () -> Unit,
    onNext: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val narrow = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp < 860
    Column(modifier.fillMaxWidth().darkGlass(RoundedCornerShape(28.dp)).padding(horizontal = 22.dp, vertical = 12.dp)) {
        if (!live) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(clock(seek.target ?: seek.position), color = Color.White, fontSize = 12.5.sp)
                TimeLine(seek, lineFocus, Modifier.weight(1f))
                Text(clock(seek.duration), color = Color.White, fontSize = 12.5.sp)
            }
            Spacer(Modifier.height(6.dp))
        }
        val middle: @Composable () -> Unit = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                if (!live) TvButton("", onClick = { seek.by(-10_000L) }, icon = TvIcons.Rewind, primary = false, label = "Back 10 seconds")
                TvButton("", onClick = onPlayPause, icon = if (playing) TvIcons.Pause else TvIcons.Play, focusRequester = playFocus, label = if (playing) "Pause" else "Play")
                if (!live) TvButton("", onClick = { seek.by(10_000L) }, icon = TvIcons.Forward, primary = false, label = "Forward 10 seconds")
                if (onNext != null) TvButton("", onClick = onNext, icon = TvIcons.Next, primary = false, label = "Next episode")
            }
        }
        val left: @Composable () -> Unit = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                if (live) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.size(8.dp).background(Color(0xFFFF3B45), CircleShape))
                    Text("Live", color = Color.White, fontSize = 14.sp)
                } else TvButton(if (speed == speed.toInt().toFloat()) "${speed.toInt()}×" else "$speed×", onClick = onSpeed, primary = false, small = true)
                if (onAudio != null) TvButton("Audio", onClick = onAudio, icon = TvIcons.Sound, primary = false, small = true)
            }
        }
        val right: @Composable () -> Unit = {
            if (!live) Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                TvButton("Quality", onClick = onQuality, icon = TvIcons.Quality, primary = false, small = true)
                TvButton("Subtitles", onClick = onSubtitles, icon = TvIcons.Captions, primary = false, small = true)
            }
        }
        if (narrow) Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            middle(); Row(Modifier.fillMaxWidth().horizontalScroll(androidx.compose.foundation.rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(14.dp)) { left(); right() }
        } else Box(Modifier.fillMaxWidth().height(54.dp)) {
            Box(Modifier.align(Alignment.CenterStart)) { left() }
            Box(Modifier.align(Alignment.Center)) { middle() }
            Box(Modifier.align(Alignment.CenterEnd)) { right() }
        }
    }
}

/** Left and right jump 10 seconds, and further while the button is held. A finger or mouse goes straight to a place. */
@Composable
private fun TimeLine(seek: SeekState, focus: FocusRequester, modifier: Modifier) {
    var focused by remember { mutableStateOf(false) }
    fun at(x: Float, w: Int) = seek.to((seek.duration * (x / w.coerceAtLeast(1)).coerceIn(0f, 1f)).toLong())
    Box(
        modifier.height(26.dp).focusRequester(focus).onFocusChanged { focused = it.isFocused }
            .onKeyEvent { e ->
                val way = when (e.key) { Key.DirectionLeft -> -1; Key.DirectionRight -> 1; else -> return@onKeyEvent false }
                if (e.type == KeyEventType.KeyDown) {
                    val held = (e.nativeKeyEvent as android.view.KeyEvent).repeatCount
                    seek.by(way * (if (held > 24) 60_000L else if (held > 10) 30_000L else 10_000L))
                }
                true
            }
            .focusable()
            .semantics { contentDescription = "Time line" }
            .pointerInput(seek) { detectTapGestures { at(it.x, size.width) } }
            .pointerInput(seek) { detectHorizontalDragGestures { c, _ -> at(c.position.x, size.width) } }
            .drawBehind {
                val h = (if (focused) 7.dp else 5.dp).toPx(); val y = (size.height - h) / 2; val r = CornerRadius(h, h)
                val x = if (seek.duration > 0) size.width * ((seek.target ?: seek.position).toFloat() / seek.duration).coerceIn(0f, 1f) else 0f
                drawRoundRect(Color.White.copy(alpha = 0.26f), Offset(0f, y), Size(size.width, h), r)
                drawRoundRect(Brush.horizontalGradient(listOf(TvColors.Bright, TvColors.Accent)), Offset(0f, y), Size(x, h), r)
                val k = (if (focused) 10.dp else 8.dp).toPx(); val c = Offset(x, size.height / 2)
                if (focused) drawCircle(Color.White, k + 3.dp.toPx(), c, style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
                drawCircle(Brush.radialGradient(listOf(Color.White, androidx.compose.ui.graphics.lerp(TvLook.theme.accent, Color.White, 0.85f), TvLook.theme.soft), Offset(x - k * 0.3f, c.y - k * 0.4f), k * 1.5f), k, c)
            }
    )
}
