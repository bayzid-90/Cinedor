package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.ThemeState
import kotlin.math.min
import kotlin.math.sin

/** Colours of the Music pages: the theme colour washed over the page. */
object MusicLook {
    private val p get() = ThemeState.current
    val top: Color get() = if (p.isDark) lerp(p.background, p.accent, 0.13f) else lerp(Color.White, p.accent, 0.12f)
    val bottom: Color get() = if (p.isDark) lerp(p.background, p.accent, 0.05f) else lerp(Color.White, p.accent, 0.19f)
    val card: Color get() = if (p.isDark) lerp(p.surface, Color.White, 0.06f) else Color.White
    val chip: Color get() = if (p.isDark) lerp(card, p.accent, 0.22f) else lerp(Color.White, p.accent, 0.13f)
    val ink: Color get() = p.textPrimary
    val sub: Color get() = p.textSecondary
    val accent: Color get() = p.accent
    val onAccent: Color get() = if (p.accent.luminance() > 0.55f) Color(0xFF15151A) else Color.White
    val page: Brush get() = Brush.verticalGradient(listOf(top, bottom))
    val ball: Brush get() = Brush.verticalGradient(0f to lerp(p.accent, Color.White, 0.30f), 0.5f to p.accent, 1f to p.accentDark)
    val ribbon: Brush get() = Brush.horizontalGradient(listOf(lerp(p.accent, Color.White, 0.22f), p.accentDark))
}

/** The bottom edge of a picture as a wave; [lower] moves it down (for the ribbon behind). */
class WaveEdge(private val lower: Dp = 0.dp, private val room: Dp = 36.dp) : Shape {
    override fun createOutline(size: Size, layoutDirection: androidx.compose.ui.unit.LayoutDirection, density: androidx.compose.ui.unit.Density): Outline {
        val d = density.density; val w = size.width; val h = size.height - room.value * d + lower.value * d
        fun x(v: Float) = v / 393f * w
        return Outline.Generic(Path().apply {
            moveTo(0f, 0f); lineTo(w, 0f); lineTo(w, h - 54 * d)
            cubicTo(x(330f), h - 134 * d, x(250f), h + 46 * d, x(130f), h - 4 * d)
            cubicTo(x(80f), h - 26 * d, x(40f), h - 50 * d, 0f, h - 18 * d); close()
        })
    }
}

/** A bar with a wave cut around a ball at [x]. */
private fun waveBar(path: Path, size: Size, x: Float, half: Float, deep: Float, corner: Float) {
    val left = min(corner, (x - half).coerceAtLeast(0f)); val right = min(corner, (size.width - x - half).coerceAtLeast(0f))
    path.reset(); path.moveTo(left, 0f); path.lineTo(x - half, 0f)
    path.cubicTo(x - half * .6f, 0f, x - half * .66f, deep, x, deep)
    path.cubicTo(x + half * .66f, deep, x + half * .6f, 0f, x + half, 0f)
    path.lineTo(size.width - right, 0f); path.arcTo(Rect(size.width - 2 * right, 0f, size.width, 2 * right), -90f, 90f, false)
    path.lineTo(size.width, size.height - corner); path.arcTo(Rect(size.width - 2 * corner, size.height - 2 * corner, size.width, size.height), 0f, 90f, false)
    path.lineTo(corner, size.height); path.arcTo(Rect(0f, size.height - 2 * corner, 2 * corner, size.height), 90f, 90f, false)
    path.lineTo(0f, left); path.arcTo(Rect(0f, 0f, 2 * left, 2 * left), 180f, 90f, false); path.close()
}

private fun Modifier.waveCard(half: Dp, deep: Dp, corner: Dp, x: (Float) -> Float): Modifier = composed {
    val path = remember { Path() }
    drawBehind {
        waveBar(path, size, x(size.width), half.toPx(), deep.toPx(), corner.toPx())
        translate(top = 3.dp.toPx()) { for (k in 1..5) drawPath(path, Color.Black.copy(alpha = 0.03f), style = Stroke(k * 3.dp.toPx())) }
        drawPath(path, MusicLook.card)
    }
}
/** The shiny round button in the theme colour. */
@Composable
fun MusicBall(icon: ImageVector, label: String, size: Dp, modifier: Modifier = Modifier, busy: Boolean = false, iconSize: Dp = size * 0.46f, onClick: () -> Unit) {
    Box(
        modifier.size(size).shadow(12.dp, CircleShape, ambientColor = MusicLook.accent, spotColor = MusicLook.accent).clip(CircleShape).background(MusicLook.ball)
            .drawBehind { drawArc(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.7f), Color.Transparent), endY = this.size.height * .45f), 180f, 180f, false, Offset(1f, 1f), Size(this.size.width - 2f, this.size.height - 2f), style = Stroke(1.5.dp.toPx())) }
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (busy) androidx.compose.material3.CircularProgressIndicator(color = MusicLook.onAccent, strokeWidth = 3.dp, modifier = Modifier.size(iconSize))
        else Icon(icon, contentDescription = label, tint = MusicLook.onAccent, modifier = Modifier.size(iconSize))
    }
}

data class MusicTabItem(val icon: ImageVector, val label: String, val tag: String)

/** The menu of the Music page: the same wave and ball as the app's own menu. */
@Composable
fun MusicWaveMenu(items: List<MusicTabItem>, selected: Int, modifier: Modifier = Modifier, onSelect: (Int) -> Unit) {
    val at by animateFloatAsState(selected.toFloat(), tween(340), label = "music_menu")
    BoxWithConstraints(modifier.padding(horizontal = 16.dp).widthIn(max = 460.dp).fillMaxWidth().height(94.dp)) {
        val slot = (maxWidth - 24.dp) / items.size
        val centre: Dp = 12.dp + slot * (at + 0.5f)
        Row(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(68.dp).waveCard(48.dp, 36.dp, 26.dp) { w -> w * (centre / maxWidth) }.padding(horizontal = 12.dp)
        ) {
            items.forEachIndexed { i, t ->
                val on = i == selected
                Column(
                    Modifier.weight(1f).fillMaxHeight().clickable(remember { MutableInteractionSource() }, null) { onSelect(i) }.testTag(t.tag),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Spacer(Modifier.height(10.dp))
                    Box(Modifier.size(26.dp)) { if (!on) Icon(t.icon, null, tint = MusicLook.sub, modifier = Modifier.fillMaxSize()) }
                    Spacer(Modifier.height(4.dp))
                    com.example.i18n.Text(t.label, color = if (on) MusicLook.accent else MusicLook.sub, fontSize = androidx.compose.ui.unit.TextUnit(13f, androidx.compose.ui.unit.TextUnitType.Sp), fontWeight = if (on) androidx.compose.ui.text.font.FontWeight.Bold else androidx.compose.ui.text.font.FontWeight.Medium, maxLines = 1, softWrap = false)
                }
            }
        }
        MusicBall(items[selected].icon, items[selected].label, 50.dp, Modifier.offset(x = centre - 25.dp), iconSize = 25.dp) { onSelect(selected) }
    }
}

/** Play in a ball, the other buttons left and right of it in the wave bar. */
@Composable
fun MusicWaveControls(playIcon: ImageVector, playLabel: String, busy: Boolean, onPlay: () -> Unit, modifier: Modifier = Modifier, small: Boolean = false, left: @Composable RowScope.() -> Unit, right: @Composable RowScope.() -> Unit) {
    Box(modifier.widthIn(max = 460.dp).fillMaxWidth().height(if (small) 104.dp else 136.dp)) {
        Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(if (small) 70.dp else 88.dp).waveCard(if (small) 64.dp else 78.dp, if (small) 50.dp else 64.dp, if (small) 34.dp else 42.dp) { it / 2 }, verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f), Arrangement.SpaceEvenly, Alignment.CenterVertically, content = left)
            Spacer(Modifier.width(112.dp))
            Row(Modifier.weight(1f), Arrangement.SpaceEvenly, Alignment.CenterVertically, content = right)
        }
        MusicBall(playIcon, playLabel, if (small) 72.dp else 90.dp, Modifier.align(Alignment.TopCenter).testTag("music_play"), busy, if (small) 36.dp else 44.dp, onPlay)
    }
}

/** How far the song is, as a wave that can be pulled. */
@Composable
fun WaveSeekBar(progress: Float, onSeek: (Float) -> Unit, modifier: Modifier = Modifier) {
    var pull by remember { mutableStateOf<Float?>(null) }
    val seek by rememberUpdatedState(onSeek)
    val path = remember { Path() }
    var made by remember { mutableStateOf(Size.Zero) }
    val shown = (pull ?: progress).coerceIn(0f, 1f)
    Spacer(
        modifier.fillMaxWidth().height(56.dp).testTag("music_seek")
            .semantics { progressBarRangeInfo = ProgressBarRangeInfo(shown, 0f..1f); setProgress { seek(it.coerceIn(0f, 1f)); true } }
            .pointerInput(Unit) {
                val pad = 14.dp.toPx()
                fun at(x: Float) = ((x - pad) / (size.width - 2 * pad)).coerceIn(0f, 1f)
                awaitEachGesture {
                    val d = awaitFirstDown(); d.consume(); pull = at(d.position.x)
                    val ok = horizontalDrag(d.id) { it.consume(); pull = at(it.position.x) }
                    if (ok) pull?.let(seek)
                    pull = null
                }
            }
            .drawBehind {
                val pad = 14.dp.toPx(); val mid = size.height / 2; val amp = 12.dp.toPx(); val len = 16.dp.toPx()
                fun y(x: Float) = mid + amp * sin((x - pad) / len)
                if (made != size) {
                    path.reset(); path.moveTo(pad, y(pad)); var x = pad
                    while (x < size.width - pad) { x = min(x + 3f, size.width - pad); path.lineTo(x, y(x)) }
                    made = size
                }
                val line = Stroke(7.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                val at = pad + (size.width - 2 * pad) * shown
                drawPath(path, MusicLook.accent.copy(alpha = 0.24f), style = line)
                clipRect(right = at) { drawPath(path, MusicLook.accent, style = line) }
                drawCircle(MusicLook.accent, 16.dp.toPx(), Offset(at, y(at))); drawCircle(Color.White, 10.dp.toPx(), Offset(at, y(at)))
            }
    )
}
