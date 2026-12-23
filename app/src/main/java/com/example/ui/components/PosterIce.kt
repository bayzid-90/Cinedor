package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** True on Home while the winter look is on: posters there wear clear ice that breaks when tapped. */
val LocalPosterIce = compositionLocalOf { false }

/** The ice of one poster. */
class PosterIce internal constructor(val id: String) {
    internal var box: LayoutCoordinates? = null
    internal var touchArea: LayoutCoordinates? = null
    internal var tap = Offset.Unspecified
    internal var opening = false
}

internal class IceBurst(val box: Rect, val tap: Offset, val seed: Int)

object IceState {
    /** Posters whose ice is already broken. They freeze again when Home is opened anew. */
    internal val broken = mutableStateMapOf<String, Boolean>()
    internal val bursts = mutableStateListOf<IceBurst>()

    /** The crack shows this long before the title opens; the pieces keep falling over the new page. */
    const val OPEN_AFTER_MS = 130L

    fun freezeAll() { broken.clear() }

    private data class Spec(val w: Int, val h: Int, val rise: Int, val variant: Int)
    // One slot per size. Slots are made and filled on the main thread only; the painting is done behind it,
    // one at a time, so two pictures finishing together can never get in each other's way.
    private val pictures = LinkedHashMap<Spec, androidx.compose.runtime.MutableState<ImageBitmap?>>()
    private val scope = CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.Default.limitedParallelism(1))
    private val main = android.os.Handler(android.os.Looper.getMainLooper())

    /** Ice pictures still being painted (for tests). */
    internal val pending: Int get() = pictures.values.count { it.value == null }

    /** The ice picture for a poster of this size. Drawn once in the background, then shared by all posters. */
    internal fun picture(w: Int, h: Int, radius: Float, rise: Int, variant: Int, dp: Float): ImageBitmap? {
        if (w <= 0 || h <= 0) return null
        val spec = Spec(w, h, rise, variant)
        pictures[spec]?.let { return it.value }
        // Turning or folding the phone brings new sizes: let the oldest go.
        while (pictures.size >= 15) pictures.remove(pictures.keys.first())
        val slot = androidx.compose.runtime.mutableStateOf<ImageBitmap?>(null)
        pictures[spec] = slot
        scope.launch {
            val img = runCatching { drawIce(w, h, radius, rise, variant, dp) }.getOrNull() ?: return@launch
            main.post { slot.value = img }
        }
        return slot.value
    }
}

@Composable
fun rememberPosterIce(id: String): PosterIce? = if (LocalPosterIce.current) remember(id) { PosterIce(id) } else null

/** Remembers where the finger came down, so the cracks start there. Never takes the touch. */
fun Modifier.iceTouch(ice: PosterIce?): Modifier = if (ice == null) this else this
    .onGloballyPositioned { ice.touchArea = it }
    .pointerInput(ice) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            ice.tap = ice.touchArea?.takeIf { it.isAttached }?.localToRoot(down.position) ?: Offset.Unspecified
        }
    }

/** Clear ice over a poster: frost at the edges, a little snow on top, and the picture free in the middle. */
fun Modifier.iceCover(ice: PosterIce?, radius: Dp, rise: Dp = 0.dp): Modifier = if (ice == null) this else this
    .onGloballyPositioned { ice.box = it }
    .drawWithContent {
        drawContent()
        if (IceState.broken[ice.id] != true) {
            val up = rise.roundToPx()
            val w = size.width.toInt()
            val h = size.height.toInt()
            IceState.picture(w, h, radius.toPx(), up, abs(ice.id.hashCode()) % 3, density)?.let {
                drawImage(it, dstOffset = IntOffset(0, -up), dstSize = IntSize(w, h + up))
            }
        }
    }

/** Breaks the ice, then does [onClick]. Without ice it is just [onClick]. */
@Composable
fun iceClick(ice: PosterIce?, onClick: () -> Unit): () -> Unit {
    val view = LocalView.current
    if (ice == null) return onClick
    return click@{
        if (ice.opening) return@click
        val box = ice.box?.takeIf { it.isAttached }?.boundsInRoot()
        if (IceState.broken[ice.id] == true || box == null || box.isEmpty) { onClick(); return@click }
        ice.opening = true
        IceState.broken[ice.id] = true
        val t = ice.tap.takeIf { it != Offset.Unspecified } ?: box.center
        if (IceState.bursts.size < 3) IceState.bursts.add(
            IceBurst(box, Offset(t.x.coerceIn(box.left, box.right), t.y.coerceIn(box.top, box.bottom)), ice.id.hashCode())
        )
        view.postDelayed({ ice.opening = false; onClick() }, IceState.OPEN_AFTER_MS)
    }
}

private class Shard(val path: Path, val c: Offset, val spin: Float, val v: Float, val light: Float)

private fun shardsOf(b: IceBurst, dp: Float): List<Shard> {
    val r = Random(b.seed)
    val nx = (b.box.width / dp / 48f).toInt().coerceIn(4, 7)
    val ny = (b.box.height / dp / 48f).toInt().coerceIn(4, 9)
    val pts = List((nx + 1) * (ny + 1)) { n ->
        val i = n % (nx + 1)
        val j = n / (nx + 1)
        fun shake(edge: Boolean) = if (edge) 0f else (r.nextFloat() - 0.5f) * 0.75f
        Offset(b.box.left + b.box.width * (i + shake(i == 0 || i == nx)) / nx, b.box.top + b.box.height * (j + shake(j == 0 || j == ny)) / ny)
    }
    fun at(i: Int, j: Int) = pts[j * (nx + 1) + i]
    val out = ArrayList<Shard>(nx * ny * 2)
    for (j in 0 until ny) for (i in 0 until nx) {
        val a = at(i, j); val c = at(i + 1, j); val d = at(i, j + 1); val e = at(i + 1, j + 1)
        val two = if (r.nextBoolean()) listOf(listOf(a, c, e), listOf(a, e, d)) else listOf(listOf(a, c, d), listOf(c, e, d))
        for (q in two) {
            val p = Path().apply { moveTo(q[0].x, q[0].y); lineTo(q[1].x, q[1].y); lineTo(q[2].x, q[2].y); close() }
            out += Shard(p, Offset((q[0].x + q[1].x + q[2].x) / 3, (q[0].y + q[1].y + q[2].y) / 3), (r.nextFloat() - 0.5f) * 7f, r.nextFloat(), r.nextFloat())
        }
    }
    return out
}

/** The falling pieces, above every page. Only there while something breaks; takes no touches. */
@Composable
fun IceShardsOverlay() {
    for (b in IceState.bursts.toList()) key(b) { Burst(b) }
}

@Composable
private fun Burst(b: IceBurst) {
    val dp = LocalDensity.current.density
    val shards = remember(b) { shardsOf(b, dp) }
    val time = remember(b) { mutableFloatStateOf(0f) }
    val own = remember { arrayOf(Offset.Zero) }
    LaunchedEffect(b) {
        try {
            val start = withFrameNanos { it }
            while (time.floatValue < 0.95f) withFrameNanos { time.floatValue = (it - start) / 1e9f }
        } finally {
            IceState.bursts.remove(b)
        }
    }
    val puffs = remember(b) { val r = Random(b.seed + 1); List(22) { Triple(r.nextFloat() * 6.28f, r.nextFloat(), 1.4f + r.nextFloat() * 2.8f) } }
    Canvas(Modifier.fillMaxSize().onGloballyPositioned { own[0] = it.positionInRoot() }.testTag("ice_burst")) {
        val t = time.floatValue
        withTransform({ translate(-own[0].x, -own[0].y) }) {
            for (s in shards) {
                val dx = s.c.x - b.tap.x
                val dy = s.c.y - b.tap.y
                val far = hypot(dx, dy).coerceAtLeast(1f)
                // The crack runs outwards from the finger, then the pieces fly off and fall.
                val u = t - far / dp / 2600f
                if (u <= 0f) continue
                val go = (u - 0.07f).coerceAtLeast(0f)
                val alpha = 1f - go * 1.6f
                if (alpha <= 0f) continue
                val mx = dx / far * (130 + 90 * s.v) * go * dp
                val my = (dy / far * (90 + 60 * s.v) * go - 70 * go + 760 * go * go) * dp
                withTransform({
                    translate(mx, my)
                    rotate(s.spin * go * 180f / PI.toFloat(), s.c)
                    scale(1f, abs(cos(go * s.spin * 1.2f)).coerceAtLeast(0.05f), s.c)
                }) {
                    drawPath(s.path, ICE.copy(alpha = alpha * (if (go > 0f) 0.24f + 0.40f * s.light else 0.14f)))
                    drawPath(s.path, Color.White.copy(alpha = alpha * 0.95f), style = Stroke(1.1f * dp))
                }
            }
            for ((a, k, r) in puffs) {
                val v = 60 + k * 190
                drawCircle(
                    Color.White.copy(alpha = (0.9f - t).coerceIn(0f, 1f)), (r * (1f - t)).coerceAtLeast(0f) * dp,
                    Offset(b.tap.x + cos(a) * v * t * dp, b.tap.y + (sin(a) * v * t - 60 * t + 420 * t * t) * dp)
                )
            }
        }
    }
}

private val ICE = Color(0xFFD6EEFF)

/** Paints the ice. The middle stays clear so the poster is easy to recognise. */
private fun drawIce(w: Int, h: Int, radius: Float, rise: Int, variant: Int, dp: Float): ImageBitmap {
    // The big poster is drawn at half size: soft frost looks the same and takes a quarter of the memory.
    val k = if (w > 700) 0.5f else 1f
    val bmp = Bitmap.createBitmap((w * k).toInt().coerceAtLeast(1), ((h + rise) * k).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(bmp)
    c.scale(k, k)
    val r = Random(variant * 71 + 5)
    val big = w / dp > 200
    val fw = w.toFloat()
    val fh = h.toFloat()
    fun white(a: Float) = android.graphics.Color.argb((a * 255).toInt(), 255, 255, 255)
    fun ice(a: Float) = android.graphics.Color.argb((a * 255).toInt(), 226, 243, 255)
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    val body = RectF(0f, rise.toFloat(), fw, rise + fh)
    val shape = android.graphics.Path().apply { addRoundRect(body, radius, radius, android.graphics.Path.Direction.CW) }

    c.save()
    c.clipPath(shape)
    // Two streaks of light across the glass.
    for ((x, sw, a) in listOf(Triple(0.18f, 0.10f, 0.13f), Triple(0.36f, 0.04f, 0.10f))) {
        val s = android.graphics.Path().apply {
            val x0 = fw * (x + 0.36f)
            moveTo(x0, body.top); lineTo(x0 + fw * sw, body.top); lineTo(x0 + fw * sw - fh * 0.42f, body.bottom); lineTo(x0 - fh * 0.42f, body.bottom); close()
        }
        p.shader = LinearGradient(0f, body.top, 0f, body.bottom, intArrayOf(white(a), white(a * 0.35f), white(a)), null, Shader.TileMode.CLAMP)
        c.drawPath(s, p)
    }
    p.shader = null
    // Frost: thick at the edges, gone a few millimetres in.
    p.style = Paint.Style.STROKE
    val edge = (if (big) 13f else 7f) * dp
    p.strokeWidth = edge
    p.color = ice(0.62f)
    p.maskFilter = BlurMaskFilter(edge * 0.62f, BlurMaskFilter.Blur.NORMAL)
    c.drawPath(shape, p)
    p.maskFilter = null
    p.style = Paint.Style.FILL
    val m = min(fw, fh)
    for ((x, y, s) in listOf(Triple(0f, body.top, 0.30f), Triple(fw, body.top, 0.26f), Triple(fw, body.bottom, 0.30f), Triple(0f, body.bottom, 0.24f))) {
        val rad = m * s
        p.shader = RadialGradient(x, y, rad, ice(if (x == 0f && y == body.top) 0.20f else 0.55f), ice(0f), Shader.TileMode.CLAMP)
        c.drawCircle(x, y, rad, p)
    }
    p.shader = null
    // Fine frost needles growing out of the corners.
    p.style = Paint.Style.STROKE
    p.strokeCap = Paint.Cap.ROUND
    fun needle(x: Float, y: Float, ang: Float, len: Float, level: Int) {
        val ex = x + cos(ang) * len
        val ey = y + sin(ang) * len
        p.color = white(if (level == 0) 0.62f else 0.48f)
        p.strokeWidth = (if (level == 0) 0.9f else 0.6f) * dp
        c.drawLine(x, y, ex, ey, p)
        if (level < 2) {
            val n = if (level == 0) 6 else 3
            for (i in 1..n) for (s in intArrayOf(-1, 1)) {
                val f = i / (n + 1f)
                needle(x + cos(ang) * len * f, y + sin(ang) * len * f, ang + s * (0.8f + r.nextFloat() * 0.3f), len * 0.34f * (1f - f * 0.6f), level + 1)
            }
        }
    }
    val reach = m * (if (big) 0.17f else 0.22f)
    for ((x, y, a) in listOf(Triple(0f, body.top, 45f), Triple(fw, body.top, 135f), Triple(fw, body.bottom, 225f), Triple(0f, body.bottom, 315f)))
        // Not over the rating in the top-left corner.
        if (x != 0f || y != body.top) for (d in floatArrayOf(-31f, 0f, 31f)) needle(x, y, (a + d + r.nextFloat() * 8f) * PI.toFloat() / 180f, reach * (0.75f + r.nextFloat() * 0.45f), 0)
    p.color = white(0.72f)
    p.strokeWidth = 2.2f * dp
    c.drawPath(shape, p)
    p.style = Paint.Style.FILL
    c.restore()

    // Snow lying on the top edge, with a few small icicles.
    val depth = (if (big) 7f else 5f) * dp
    val inset = 2f * dp
    fun wave(x: Float, q: Float) = 0.62f + 0.24f * sin(x / dp * 0.045f + q) + 0.14f * sin(x / dp * 0.11f + q * 2.3f)
    fun edgeY(x: Float): Float {
        val d = min(x, fw - x).coerceAtLeast(0f)
        return if (d >= radius) body.top else body.top + radius - kotlin.math.sqrt((radius * radius - (radius - d) * (radius - d)).coerceAtLeast(0f))
    }
    val q = variant * 2.1f + 0.7f
    fun fade(x: Float) = sin((min(x - inset, fw - inset - x) / (radius * 1.5f)).coerceIn(0f, 1f) * PI.toFloat() / 2)
    val snow = android.graphics.Path()
    p.color = android.graphics.Color.WHITE
    val step = 2f * dp
    var x = inset
    snow.moveTo(x, edgeY(x))
    while (x < fw - inset) { snow.lineTo(x, edgeY(x) - rise * 0.92f * wave(x, q) * fade(x)); x += step }
    x = fw - inset
    while (x > inset) { snow.lineTo(x, edgeY(x) + depth * wave(x, q + 1.9f) * (0.35f + 0.65f * fade(x))); x -= step }
    snow.close()
    var ix = fw * 0.34f
    while (ix < fw * (if (big) 0.72f else 0.86f)) {
        val len = (4f + r.nextFloat() * (if (big) 17f else 6f)) * dp
        val iw = (1.3f + len / dp * 0.09f) * dp
        val iy = body.top + depth * 0.45f
        p.shader = LinearGradient(ix - iw, 0f, ix + iw, 0f, intArrayOf(ice(0.75f), white(0.97f), ice(0.6f)), null, Shader.TileMode.CLAMP)
        c.drawPath(android.graphics.Path().apply { moveTo(ix - iw, iy); quadTo(ix - iw * 0.4f, iy + len * 0.6f, ix, iy + len); quadTo(ix + iw * 0.4f, iy + len * 0.6f, ix + iw, iy); close() }, p)
        ix += iw * 2 + (4f + r.nextFloat() * (if (big) 26f else 12f)) * dp
    }
    p.shader = LinearGradient(0f, body.top - rise, 0f, body.top + depth, intArrayOf(android.graphics.Color.WHITE, white(1f), android.graphics.Color.rgb(196, 218, 238)), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
    p.setShadowLayer(3f * dp, 0f, 1.5f * dp, android.graphics.Color.argb(120, 10, 36, 60))
    c.drawPath(snow, p)
    return bmp.asImageBitmap()
}
