package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.sin

/** The song's line: what was heard is a wave that runs while it plays, what is loaded is lighter. A tap or a pull goes anywhere in the song. */
@Composable
fun MusicLine(positionMs: Long, durationMs: Long, bufferedMs: Long, playing: Boolean, clock: (Long) -> String, onSeek: (Long) -> Unit, modifier: Modifier = Modifier) {
    var pull by remember { mutableStateOf<Float?>(null) }
    val length by rememberUpdatedState(durationMs); val seek by rememberUpdatedState(onSeek)
    val done = (pull ?: if (durationMs > 0) positionMs.toFloat() / durationMs else 0f).coerceIn(0f, 1f)
    val loaded = if (durationMs > 0) (bufferedMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    val accent = MusicLook.accent; val rail = MusicLook.ink
    val run by rememberInfiniteTransition(label = "wave").animateFloat(0f, 1f, infiniteRepeatable(tween(1400, easing = LinearEasing)), label = "run")
    val high by animateFloatAsState(if (playing && pull == null) 1f else 0f, tween(350), label = "high")
    val ball by animateDpAsState(if (pull != null) 11.dp else 8.dp, label = "ball")
    Column(modifier) {
        Canvas(
            Modifier.fillMaxWidth().height(28.dp).testTag("music_line")
                .semantics { progressBarRangeInfo = ProgressBarRangeInfo(done, 0f..1f); setProgress { if (length > 0) seek((it.coerceIn(0f, 1f) * length).toLong()); true } }
                .pointerInput(Unit) {
                    val edge = 11.dp.toPx()
                    fun at(x: Float) = ((x - edge) / (size.width - 2 * edge)).coerceIn(0f, 1f)
                    awaitEachGesture {
                        val d = awaitFirstDown(); if (length <= 0) return@awaitEachGesture
                        d.consume(); pull = at(d.position.x)
                        while (true) {
                            val e = awaitPointerEvent().changes.firstOrNull { it.id == d.id } ?: break
                            if (!e.pressed) { pull?.let { seek((it * length).toLong()) }; break }
                            e.consume(); pull = at(e.position.x)
                        }
                        pull = null
                    }
                }
        ) {
            val y = size.height / 2; val from = 11.dp.toPx(); val to = size.width - from; val x = from + (to - from) * done
            val thick = 5.dp.toPx()
            drawLine(rail.copy(alpha = 0.14f), Offset(from, y), Offset(to, y), thick, StrokeCap.Round)
            if (loaded > done) drawLine(rail.copy(alpha = 0.22f), Offset(x, y), Offset(from + (to - from) * loaded, y), thick, StrokeCap.Round)
            val step = 26.dp.toPx(); val way = if (high > 0f) run else 0f; val rise = 4.5.dp.toPx() * high
            val p = Path().apply {
                moveTo(from, y); var at = from
                while (at < x) {
                    // It starts and ends on the line itself.
                    val calm = minOf(1f, (at - from) / step, (x - at) / step)
                    lineTo(at, y + rise * calm * sin((at / step - way) * 2 * PI).toFloat()); at += 2.dp.toPx()
                }
                lineTo(x, y)
            }
            drawPath(p, accent, style = Stroke(thick, cap = StrokeCap.Round))
            drawCircle(accent.copy(alpha = 0.25f), ball.toPx() * 1.4f, Offset(x, y))
            drawCircle(accent, ball.toPx(), Offset(x, y)); drawCircle(Color.White, ball.toPx() * 0.42f, Offset(x, y))
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp)) {
            Text(clock(if (pull != null) (done * durationMs).toLong() else positionMs), color = if (pull != null) accent else MusicLook.sub, fontSize = 13.sp, lineHeight = 16.sp)
            Spacer(Modifier.weight(1f))
            Text(if (durationMs > 0) clock(durationMs) else "", color = MusicLook.sub, fontSize = 13.sp, lineHeight = 16.sp)
        }
    }
}
