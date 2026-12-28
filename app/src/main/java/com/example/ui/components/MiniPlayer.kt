package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import com.example.i18n.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.AdultTitles
import com.example.data.model.MediaItem
import com.example.data.remote.CinePulseJsonParser
import com.example.ui.theme.AccentBright
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.ThemeState
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The video that keeps playing in a small bar over the bottom menu while the person looks around. */
object MiniPlayer {
    /** 18+ videos never stay on screen after their page is left. */
    fun allowed(item: MediaItem): Boolean =
        !(AdultTitles.contains(item) || "Adult" in item.genres || CinePulseJsonParser.isAdult(item))

    /** Back on the video page: true = the video goes on in the bar, false = the page closes. */
    fun leave(): Boolean {
        val stay = PipState.miniAllowed && PipState.togglePlay != null && PipState.watching?.invoke() == true
        PipState.inAppMini = stay
        return stay
    }

    /** "1h 08m left"; empty while the length isn't known. */
    fun left(positionMs: Long, durationMs: Long): String {
        if (durationMs <= 0L) return ""
        val min = ((durationMs - positionMs).coerceAtLeast(0L) / 60_000L).toInt()
        return when {
            min >= 60 -> "%dh %02dm left".format(java.util.Locale.US, min / 60, min % 60)
            min >= 1 -> "${min}m left"
            else -> "Almost done"
        }
    }
}

/** The capsule over the bottom menu ([on]), or the whole screen. Pushed off to either side it is closed. */
@Composable
internal fun Modifier.capsule(on: Boolean, tag: String, onClose: () -> Unit): Modifier {
    val scope = rememberCoroutineScope()
    val slide = remember { Animatable(0f) }
    val rise = remember { Animatable(1f) }
    var width by remember { mutableIntStateOf(1) }
    LaunchedEffect(on) {
        slide.snapTo(0f)
        if (on) rise.animateTo(0f, tween(220)) else rise.snapTo(1f)
    }
    val riseBy = with(LocalDensity.current) { 90.dp.toPx() }
    return if (!on) this.fillMaxSize() else this
        .widthIn(max = 430.dp).fillMaxWidth().height(64.dp)
        .onSizeChanged { width = it.width.coerceAtLeast(1) }
        .graphicsLayer {
            translationX = slide.value
            translationY = rise.value * riseBy
            alpha = (1f - abs(slide.value) / width * 0.8f).coerceIn(0f, 1f)
        }
        .capsuleLook()
        .draggable(
            rememberDraggableState { d -> scope.launch { slide.snapTo(slide.value + d) } }, Orientation.Horizontal,
            onDragStopped = { speed ->
                if (abs(slide.value) > width * 0.35f || (abs(speed) > 1800f && speed * slide.value > 0f)) {
                    slide.animateTo(if (slide.value > 0) width * 1.2f else -width * 1.2f, tween(160))
                    onClose()
                } else slide.animateTo(0f, tween(180))
            }
        )
        .testTag(tag)
}

/** The capsule's own colours and edge. */
internal fun Modifier.capsuleLook(): Modifier {
    val shape = RoundedCornerShape(30.dp); val p = ThemeState.current
    return shadow(16.dp, shape).clip(shape)
        .background(Brush.horizontalGradient(listOf(lerp(p.surface, p.accent, 0.42f), lerp(p.surface, p.accent, 0.20f))))
        .border(0.8.dp, Color.White.copy(alpha = 0.16f), shape)
}

/** The place of the picture at the left end of the capsule. */
internal fun Modifier.capsulePicture() = padding(6.dp).fillMaxHeight().aspectRatio(16f / 9f, matchHeightConstraintsFirst = true).clip(RoundedCornerShape(24.dp))

/**
 * Holds the video page. [mini] off: it fills the screen. On: only its video shows, at the left end of a
 * capsule of the bottom menu's size. [content] stays the same one in both, so the video never restarts.
 */
@Composable
fun PlayerHost(
    mini: Boolean, title: String, episode: String, live: Boolean, overInput: Boolean,
    onExpand: () -> Unit, onClose: () -> Unit, content: @Composable () -> Unit
) {
    // Over the bottom menu; a wide screen has its menu at the side.
    val bottom = if (LocalConfiguration.current.screenWidthDp >= 600 && !overInput) 14.dp else 96.dp
    Box(
        if (mini) Modifier.fillMaxSize().then(if (overInput) Modifier.imePadding() else Modifier).navigationBarsPadding().padding(start = 20.dp, end = 20.dp, bottom = bottom)
        else Modifier.fillMaxSize(),
        contentAlignment = Alignment.BottomCenter
    ) {
        Box(Modifier.capsule(mini, "mini_player", onClose)) {
            Box(
                if (mini) Modifier.align(Alignment.CenterStart).capsulePicture()
                else Modifier.fillMaxSize()
            ) { content() }
            if (mini) Bar(title, episode, live, onExpand, onClose, Modifier.matchParentSize())
        }
    }
}

@Composable
private fun Bar(title: String, episode: String, live: Boolean, onExpand: () -> Unit, onClose: () -> Unit, modifier: Modifier) {
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        while (true) {
            position = PipState.position?.invoke() ?: position
            duration = PipState.duration?.invoke()?.coerceAtLeast(0L) ?: duration
            delay(1_000)
        }
    }
    val line = listOf(episode, if (PipState.failed) "Can't play, tap to open" else if (live) "Live" else MiniPlayer.left(position, duration)).filter { it.isNotBlank() }.joinToString(" · ")
    CapsuleRow(title, line, if (!live && duration > 0L) position.toFloat() / duration else 0f, PipState.videoPlaying, false, { PipState.togglePlay?.invoke() }, onExpand, onClose, modifier)
}

/** What the capsule says and its two buttons; [done] of the video or song runs round the play button. */
@Composable
internal fun CapsuleRow(title: String, line: String, done: Float, playing: Boolean, busy: Boolean, onToggle: () -> Unit, onExpand: () -> Unit, onClose: () -> Unit, modifier: Modifier, picture: Boolean = true) {
    Row(modifier.clickable(onClickLabel = "Open the video", onClick = onExpand), verticalAlignment = Alignment.CenterVertically) {
        // The video lies here, under this row.
        if (picture) Spacer(Modifier.padding(6.dp).fillMaxHeight().aspectRatio(16f / 9f, matchHeightConstraintsFirst = true))
        Column(Modifier.weight(1f).padding(start = if (picture) 6.dp else 18.dp, end = 4.dp)) {
            androidx.compose.material3.Text(title, color = TextPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (line.isNotBlank()) Text(line, color = TextPrimary.copy(alpha = 0.68f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 1.dp))
        }
        Box(
            Modifier.size(44.dp).clip(CircleShape).clickable(role = Role.Button) { onToggle() }
                .semantics { contentDescription = if (playing) "Pause" else "Play" }.testTag("mini_toggle"),
            contentAlignment = Alignment.Center
        ) {
            val ink = TextPrimary
            val bright = AccentBright
            if (busy) androidx.compose.material3.CircularProgressIndicator(Modifier.size(39.dp), color = bright, strokeWidth = 2.2.dp)
            Canvas(Modifier.size(39.dp)) {
                val line = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round)
                drawArc(ink.copy(alpha = 0.18f), 0f, 360f, false, style = line)
                // The part already watched runs round the button.
                if (!busy && done > 0f) drawArc(bright, -90f, 360f * done.coerceIn(0f, 1f), false, style = line)
                val c = center
                if (playing) listOf(-4.dp.toPx(), 4.dp.toPx()).forEach { x ->
                    drawLine(ink, Offset(c.x + x, c.y - 6.5.dp.toPx()), Offset(c.x + x, c.y + 6.5.dp.toPx()), 2.6.dp.toPx(), StrokeCap.Round)
                } else {
                    val t = androidx.compose.ui.graphics.Path().apply {
                        moveTo(c.x - 4.dp.toPx(), c.y - 7.dp.toPx()); lineTo(c.x + 7.dp.toPx(), c.y); lineTo(c.x - 4.dp.toPx(), c.y + 7.dp.toPx()); close()
                    }
                    drawPath(t, ink)
                }
            }
        }
        Box(
            Modifier.size(42.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onClose)
                .semantics { contentDescription = "Close player" }.testTag("mini_close"),
            contentAlignment = Alignment.Center
        ) {
            val ink = TextPrimary.copy(alpha = 0.75f)
            Canvas(Modifier.size(13.dp)) {
                drawLine(ink, Offset.Zero, Offset(size.width, size.height), 2.2.dp.toPx(), StrokeCap.Round)
                drawLine(ink, Offset(size.width, 0f), Offset(0f, size.height), 2.2.dp.toPx(), StrokeCap.Round)
            }
        }
        Spacer(Modifier.width(5.dp))
    }
}
