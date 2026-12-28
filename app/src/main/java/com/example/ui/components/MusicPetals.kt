package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.ui.screens.SongPicture
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** A petal: round at the top, narrow at the bottom. */
private object PetalShape : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val r = size.width / 2; val top = CornerRadius(r, r); val low = CornerRadius(r * 0.55f, (size.height - r).coerceAtLeast(0f))
        return Outline.Rounded(RoundRect(0f, 0f, size.width, size.height, top, top, low, low))
    }
}

/** A blossom with eight soft points. */
object BlossomShape : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline = Outline.Generic(Path().apply {
        for (i in 0 until 160) {
            val a = i * 2 * PI / 160; val far = 0.5 * (0.87 + 0.13 * cos(8 * a))
            val x = (0.5 + far * cos(a)).toFloat() * size.width; val y = (0.5 + far * sin(a)).toFloat() * size.height
            if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    })
}

/** Six pictures as a flower with [middle] in its heart. The picked petal turns to the top. */
@Composable
fun PetalFlower(pictures: List<String>, names: List<String>, picked: Int, size: Dp, onPick: (Int) -> Unit, modifier: Modifier = Modifier, middle: @Composable () -> Unit) {
    val n = 6
    // Always the short way round.
    var goal by remember { mutableFloatStateOf(-picked * 60f) }
    LaunchedEffect(picked) { val to = -picked * 60f; goal += (((to - goal) % 360f) + 540f) % 360f - 180f }
    val turn by animateFloatAsState(goal, spring(dampingRatio = 0.82f, stiffness = 170f), label = "flower")
    val u = size / 372
    val wide = u * 130; val high = u * 146
    Box(modifier.size(size).testTag("music_flower"), contentAlignment = Alignment.Center) {
        Box(Modifier.fillMaxSize().clip(BlossomShape).background(MusicLook.card.copy(alpha = 0.5f)))
        repeat(n) { i ->
            val pic = pictures.getOrNull(i).orEmpty()
            val on = i == picked
            Box(
                Modifier.zIndex(if (on) 1f else 0f).offset(y = -(u * 34 + high / 2)).size(wide, high)
                    .graphicsLayer {
                        // Round the heart of the flower, which lies under the petal.
                        transformOrigin = TransformOrigin(0.5f, (high + u * 34) / high)
                        rotationZ = i * 60f + turn
                        shadowElevation = 8.dp.toPx(); shape = PetalShape; clip = true
                    }
                    .background(MusicLook.ribbon)
                    .clickable { onPick(i) }.semantics { contentDescription = names.getOrNull(i).orEmpty() }.testTag("petal_$i")
            ) {
                // The picture itself always stands upright.
                Box(
                    Modifier.align(Alignment.TopCenter).requiredSize(wide * 1.36f).offset(y = u * 2).graphicsLayer { rotationZ = -(i * 60f + turn) }
                ) { SongPicture(pic, Modifier.fillMaxSize()) }
                Box(Modifier.fillMaxSize().border(u * 4, MusicLook.card, PetalShape))
            }
        }
        Box(Modifier.zIndex(2f).border(u * 6, MusicLook.card, CircleShape).padding(u * 5)) { middle() }
    }
}

/**
 * How far the song is: petals round the play ball that turn red one after another. They can be pulled round.
 * With [middle] a square of that size stands in them instead of the ball ([content]); its touches are its own. */
@Composable
fun PetalSeek(progress: Float, playing: Boolean, busy: Boolean, size: Dp, onSeek: (Float) -> Unit, onToggle: () -> Unit, modifier: Modifier = Modifier, middle: Dp? = null, content: @Composable () -> Unit = {}) {
    var pull by remember { mutableStateOf<Float?>(null) }
    val seek by rememberUpdatedState(onSeek)
    val shown = (pull ?: progress).coerceIn(0f, 1f)
    val accent = MusicLook.accent
    Box(
        modifier.size(size)
            .testTag("music_seek")
            .semantics { progressBarRangeInfo = ProgressBarRangeInfo(shown, 0f..1f); setProgress { seek(it.coerceIn(0f, 1f)); true } }
            .pointerInput(middle) {
                val c = Offset(this.size.width / 2f, this.size.height / 2f)
                fun at(p: Offset): Float { val a = atan2((p.x - c.x).toDouble(), (c.y - p.y).toDouble()) / (2 * PI); return (if (a < 0) a + 1 else a).toFloat() }
                awaitEachGesture {
                    val d = awaitFirstDown(requireUnconsumed = false)
                    // The ball in the middle is the play button.
                    if (middle?.let { m -> maxOf(kotlin.math.abs(d.position.x - c.x), kotlin.math.abs(d.position.y - c.y)) < m.toPx() / 2 } ?: (hypot(d.position.x - c.x, d.position.y - c.y) < this.size.width * 0.29f)) return@awaitEachGesture
                    d.consume(); var v = at(d.position); pull = v
                    while (true) {
                        val e = awaitPointerEvent().changes.firstOrNull { it.id == d.id } ?: break
                        if (!e.pressed) { seek(v); break }
                        if (e.isConsumed && e.positionChange() != Offset.Zero) break
                        e.consume()
                        // Never over the top from the end to the beginning.
                        val to = at(e.position); v = if (v > 0.75f && to < 0.25f) 1f else if (v < 0.25f && to > 0.75f) 0f else to
                        pull = v
                    }
                    pull = null
                }
            }
            .drawBehind {
                val w = this.size.width; val n = if (middle == null) 24 else 36; val pw = w * (if (middle == null) 0.071f else 0.043f)
                // They end where the round corners of the square begin.
                val ph = if (middle == null) w * 0.165f else (w / 2 - middle.toPx() * 0.68f).coerceIn(w * 0.03f, w * 0.1f); val gone = shown * n
                repeat(n) { i ->
                    val full = (gone - i).coerceIn(0f, 1f)
                    rotate((i + 0.5f) * 360f / n) {
                        val tl = Offset(w / 2 - pw / 2, w * 0.005f)
                        drawOval(accent.copy(alpha = 0.25f), tl, Size(pw, ph))
                        if (full > 0f) drawOval(accent.copy(alpha = full), tl, Size(pw, ph))
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        if (middle != null) Box(Modifier.size(middle)) { content() }
        else MusicBall(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (playing) "Pause" else "Play", size * 0.52f, Modifier.testTag("music_play"), busy, size * 0.25f, onToggle)
    }
}

/** A picture cut as a blossom, with its place in the list. */
@Composable
fun BlossomPicture(url: String, size: Dp, rank: Int? = null) {
    Box(Modifier.size(size)) {
        SongPicture(url, Modifier.fillMaxSize().clip(BlossomShape))
        if (rank != null) Box(Modifier.size(size * 0.33f).clip(BlossomShape).background(MusicLook.ball), Alignment.Center) {
            androidx.compose.material3.Text(rank.toString(), color = MusicLook.onAccent, fontFamily = com.example.ui.theme.OutfitFontFamily, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, fontSize = androidx.compose.ui.unit.TextUnit(20f, androidx.compose.ui.unit.TextUnitType.Sp))
        }
    }
}
