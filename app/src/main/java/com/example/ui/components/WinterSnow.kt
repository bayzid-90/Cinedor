package com.example.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.remote.AppSections
import com.example.ui.theme.CinedorPalette
import com.example.ui.theme.ThemeState
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** Winter look of Home. Shown when the Admin panel and the person's own Settings both have it on. */
object WinterSnow {
    /** Turned on for everyone from the Admin panel (App sections → Winter snow). */
    val allowed: Boolean get() = RemoteConsole.on(AppSections.SNOW)

    /** Only the app's own switches decide; the phone's battery saver doesn't matter. */
    val on: Boolean get() = allowed && AppSettings.snowOn

    // Where things are on the page. Only looked up while drawing, so nothing is recomposed.
    // Each page's top bar is remembered; the newest one still on screen counts.
    internal val headers = LinkedHashSet<LayoutCoordinates>()
    internal val header: LayoutCoordinates? get() = headers.lastOrNull { it.isAttached }
    internal var card: LayoutCoordinates? = null
    internal var button: LayoutCoordinates? = null

    fun clearCard() { card = null; button = null }
}

/** Snow falls below this bar. */
fun Modifier.snowHeader(): Modifier = onGloballyPositioned { c ->
    WinterSnow.headers.removeAll { it === c || !it.isAttached }
    WinterSnow.headers.add(c)
}

/** The big poster: the theme's light runs round it. */
fun Modifier.snowCard(current: Boolean): Modifier =
    if (current) onGloballyPositioned { WinterSnow.card = it } else this

/** No snow over this button. */
fun Modifier.snowFree(current: Boolean): Modifier =
    if (current) onGloballyPositioned { WinterSnow.button = it } else this

private class Bit(val x: Float, val y: Float, val size: Float, val phase: Float, val speed: Float, val k: Float)

private class SnowArt(val onDark: List<ImageBitmap>, val onLight: List<ImageBitmap>, val dustDark: ImageBitmap, val dustLight: ImageBitmap, val glint: ImageBitmap)

/** One snowflake drawn once and reused: six equal arms with a soft glow. */
private fun flake(kind: Int, ink: Color, glow: Color): ImageBitmap {
    val s = 160
    val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(bmp)
    c.translate(s / 2f, s / 2f)
    val path = android.graphics.Path()
    fun line(x1: Float, y1: Float, x2: Float, y2: Float) { path.moveTo(x1, y1); path.lineTo(x2, y2) }
    line(0f, 0f, 0f, -51f)
    when (kind) {
        0 -> { line(-15f, -49f, 0f, -34f); line(15f, -49f, 0f, -34f); line(-11f, -29f, 0f, -18f); line(11f, -29f, 0f, -18f) }
        1 -> { line(-14f, -42f, 0f, -29f); line(14f, -42f, 0f, -29f) }
        else -> { line(-12f, -38f, 12f, -38f); line(-8f, -24f, 0f, -16f); line(8f, -24f, 0f, -16f) }
    }
    val arms = android.graphics.Path()
    repeat(6) { arms.addPath(path, android.graphics.Matrix().apply { setRotate(60f * it) }) }
    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = 7.2f
        color = ink.toArgb()
    }
    listOf(20f, 8f).forEach { r ->
        p.setShadowLayer(r, 0f, 0f, glow.toArgb())
        c.drawPath(arms, p)
    }
    return bmp.asImageBitmap()
}

private fun dust(core: Color, mid: Color, edge: Color): ImageBitmap {
    val bmp = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888)
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    p.shader = RadialGradient(
        24f, 24f, 24f,
        intArrayOf(core.toArgb(), mid.toArgb(), edge.copy(alpha = 0.34f).toArgb(), edge.copy(alpha = 0f).toArgb()),
        floatArrayOf(0f, 0.32f, 0.62f, 1f), Shader.TileMode.CLAMP
    )
    android.graphics.Canvas(bmp).drawCircle(24f, 24f, 24f, p)
    return bmp.asImageBitmap()
}

/** A small four-point sparkle. */
private fun glint(): ImageBitmap {
    val bmp = Bitmap.createBitmap(72, 72, Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(bmp)
    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE }
    val star = android.graphics.Path().apply {
        moveTo(36f, 1f); quadTo(37.5f, 34.5f, 71f, 36f); quadTo(37.5f, 37.5f, 36f, 71f)
        quadTo(34.5f, 37.5f, 1f, 36f); quadTo(34.5f, 34.5f, 36f, 1f); close()
    }
    c.drawPath(star, p)
    return bmp.asImageBitmap()
}

private fun artFor(p: CinedorPalette, white: Boolean = false): SnowArt {
    if (white) {
        val snow = List(3) { flake(it, Color.White, Color(0xFF9CCBEA)) }
        val dust = dust(Color.White, Color.White, Color.White)
        return SnowArt(snow, snow, dust, dust, glint())
    }
    val pale = lerp(p.accent, Color.White, 0.72f)
    val dark = List(3) { flake(it, pale, lerp(p.accent, Color.White, 0.18f)) }
    val dustDark = dust(Color.White, pale, p.accent)
    // White snow can't be seen on a light page: there it is cut from the theme colour.
    return if (p.isDark) SnowArt(dark, dark, dustDark, dustDark, glint())
    else SnowArt(
        dark, List(3) { flake(it, lerp(p.accent, Color.White, 0.18f), Color.White) },
        dustDark, lerp(p.accent, Color.White, 0.40f).let { dust(it, it, lerp(p.accent, Color.White, 0.60f)) }, glint()
    )
}

private fun wrap(v: Float, max: Float, pad: Float): Float {
    val span = max + 2 * pad
    return ((v + pad) % span + span) % span - pad
}

/**
 * The falling snow, in the colours of the app theme that is on. It is its own layer over the page
 * (under the bottom bar, outside the glass blur), takes no touches, and only redraws itself.
 * [plain] is for a page lying over another one: nothing of the page underneath is looked at.
 * [free] is a part of the page that stays without snow. [white]: plain white snow, whatever the theme (Kids).
 */
@Composable
fun WinterSnowOverlay(modifier: Modifier = Modifier, plain: Boolean = false, white: Boolean = false, free: () -> LayoutCoordinates? = { null }) {
    val context = LocalContext.current
    if (!WinterSnow.on) return

    val palette = ThemeState.current
    val art = remember(palette, white) { artFor(palette, white) }
    val weak = remember {
        (context.getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager)?.isLowRamDevice == true
    }
    val dustBits = remember(weak) {
        val r = Random(99)
        List(if (weak) 26 else 54) { Bit(r.nextFloat(), r.nextFloat(), 1.6f + r.nextFloat() * r.nextFloat() * 5f, r.nextFloat() * 6.28f, 12f + r.nextFloat() * 21f, r.nextFloat()) }
    }
    val flakes = remember(weak) {
        val r = Random(31)
        val n = if (weak) 6 else 11
        List(n) { i ->
            val d = listOf(28f, 46f, 35f, 22f)[i % 4]
            Bit((i * 0.618f) % 1f, (i + r.nextFloat()) / n, d, r.nextFloat() * 6.28f, 19f + d * 0.4f, r.nextFloat())
        }
    }
    val time = remember { mutableFloatStateOf(3f) }
    LaunchedEffect(Unit) {
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            // 30 steps a second: smooth enough for snow, and half the drawing for the phone.
            if (now - last >= 32_000_000L) {
                time.floatValue += ((now - last) / 1e9f).coerceAtMost(0.1f)
                last = now
            }
        }
    }
    val own = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val shapes = remember { Array(3) { Path() } }
    val dp = LocalDensity.current.density

    Canvas(
        modifier
            .fillMaxSize()
            .onGloballyPositioned { own[0] = it }
            .graphicsLayer { clip = true }
            .testTag("winter_snow")
    ) {
        val t = time.floatValue
        val me = own[0]
        fun rectOf(c: LayoutCoordinates?): Rect? =
            if (me != null && me.isAttached && c != null && c.isAttached) runCatching { me.localBoundingBoxOf(c, clipBounds = false) }.getOrNull() else null
        // A page without a top bar of its own gets snow from its top edge.
        val head = (if (plain) null else rectOf(WinterSnow.header)) ?: Rect(0f, 0f, size.width, 0f)
        val card = (if (plain) null else rectOf(WinterSnow.card))?.takeIf { it.bottom > head.bottom && it.top < size.height }
        val button = rectOf(WinterSnow.button)?.takeIf { card != null }
        val (headPath, cardPath, buttonPath) = shapes
        headPath.reset()
        headPath.addRoundRect(RoundRect(head.left, -100f, head.right, head.bottom, CornerRadius(26 * dp)))
        cardPath.reset()
        val cardR = CornerRadius(28 * dp)
        if (card != null) cardPath.addRoundRect(RoundRect(card, cardR))
        buttonPath.reset()
        if (button != null) buttonPath.addRoundRect(RoundRect(button, CornerRadius(button.height / 2)))

        val quiet = rectOf(free())?.inflate(8 * dp) ?: Rect.Zero
        clipRect(quiet.left, quiet.top, quiet.right, quiet.bottom, ClipOp.Difference) { clipPath(headPath, ClipOp.Difference) {
            if (card != null) runningLight(card, cardR, palette, t, dp)
            clipPath(buttonPath, ClipOp.Difference) {
                val area = Rect(head.left, head.bottom - 26 * dp, size.width, size.height)
                if (palette.isDark || card == null) {
                    val light = !palette.isDark
                    snow(t, area, dustBits, flakes, if (light) art.onLight else art.onDark, if (light) art.dustLight else art.dustDark, art.glint.takeIf { !light }, dp) { _, _ -> true }
                } else {
                    // Light theme: pale snow over the big poster, theme-coloured snow on the page.
                    clipPath(cardPath) {
                        snow(t, area, dustBits, flakes, art.onDark, art.dustDark, art.glint, dp) { c, r -> card.inflate(r).contains(c) }
                    }
                    clipPath(cardPath, ClipOp.Difference) {
                        snow(t, area, dustBits, flakes, art.onLight, art.dustLight, null, dp) { c, r -> !card.deflate(r + 8 * dp).contains(c) }
                    }
                }
            }
        } }
    }
}

/** The theme's light going round the big poster. */
private fun DrawScope.runningLight(card: Rect, radius: CornerRadius, p: CinedorPalette, t: Float, dp: Float) {
    val a = t * 0.5f
    val c = card.center
    val hw = card.width / 2 * cos(a)
    val hh = card.height / 2 * sin(a)
    fun brush(alpha: Float) = Brush.linearGradient(
        0f to p.accentDark.copy(alpha = alpha),
        0.42f to lerp(p.accent, Color.White, 0.70f).copy(alpha = alpha),
        0.58f to p.accent.copy(alpha = alpha),
        1f to p.accentDark.copy(alpha = alpha),
        start = Offset(c.x - hw, c.y - hh), end = Offset(c.x + hw, c.y + hh)
    )
    // Wider and fainter lines under the bright one make the glow.
    for ((w, al) in GLOW) drawRoundRect(brush(al), card.topLeft, card.size, radius, style = Stroke(w * dp))
}

private val GLOW = listOf(13f to 0.07f, 9f to 0.12f, 5.5f to 0.22f, 2f to 1f)

private inline fun DrawScope.snow(
    t: Float, area: Rect, dustBits: List<Bit>, flakes: List<Bit>,
    art: List<ImageBitmap>, dustArt: ImageBitmap, glint: ImageBitmap?, dp: Float,
    shown: (Offset, Float) -> Boolean
) {
    val wind = (23f * sin(t * 0.42f) + 11f * sin(t * 0.93f + 1f) + 4.5f * t) * dp
    for (b in dustBits) {
        val r = (1.2f + b.size * 0.8f) * dp
        val x = area.left + wrap(b.x * area.width + wind * (0.3f + b.k) * 0.8f + sin(t * 0.7f + b.phase) * 11 * dp, area.width, 18 * dp)
        val y = area.top + wrap(b.y * area.height + b.speed * 0.8f * dp * t, area.height, 18 * dp)
        if (!shown(Offset(x, y), r)) continue
        val tw = sin(t * (1.4f + b.k * 2f) + b.phase).coerceAtLeast(0f)
        stamp(dustArt, x, y, r * 2, 0.45f + 0.55f * tw)
        if (glint != null && tw > 0.94f && b.size > 2.8f) stamp(glint, x, y, 18 * dp * (tw - 0.94f) / 0.06f, 0.9f)
    }
    for ((i, b) in flakes.withIndex()) {
        val d = b.size * dp
        val x = area.left + wrap(b.x * area.width + wind * 0.6f + sin(t * 0.6f + b.phase) * 16 * dp, area.width, 36 * dp)
        val y = area.top + wrap(b.y * area.height + b.speed * dp * t, area.height, 36 * dp)
        if (!shown(Offset(x, y), d / 2)) continue
        withTransform({
            translate(x, y)
            rotate((b.phase + t * (b.k - 0.5f) * 0.8f) * 180f / PI.toFloat(), Offset.Zero)
            // Turning in the air: it narrows and widens.
            scale(0.3f + 0.7f * abs(cos(t * 0.65f + b.phase)), 1f, Offset.Zero)
        }) { stamp(art[i % art.size], 0f, 0f, d, 0.96f) }
    }
}

private fun DrawScope.stamp(img: ImageBitmap, x: Float, y: Float, d: Float, alpha: Float) {
    if (d < 1f) return
    val px = d.toInt().coerceAtLeast(1)
    drawImage(
        img,
        dstOffset = androidx.compose.ui.unit.IntOffset((x - d / 2).toInt(), (y - d / 2).toInt()),
        dstSize = androidx.compose.ui.unit.IntSize(px, px),
        alpha = alpha.coerceIn(0f, 1f)
    )
}
