package com.example.tv.ui

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/*
 * The phone app's falling snow for the TV, in the colours of the theme. Every flake is a small picture that was
 * painted once; the snow is a layer of its own that takes no clicks, and only it is drawn again.
 */

private class Bit(val x: Float, val y: Float, val size: Float, val phase: Float, val speed: Float, val k: Float)

private fun flake(kind: Int, ink: Color, glow: Color): ImageBitmap {
    val bmp = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(bmp)
    c.translate(60f, 60f); c.scale(0.75f, 0.75f)
    val arm = android.graphics.Path()
    fun line(x1: Float, y1: Float, x2: Float, y2: Float) { arm.moveTo(x1, y1); arm.lineTo(x2, y2) }
    line(0f, 0f, 0f, -51f)
    when (kind) {
        0 -> { line(-15f, -49f, 0f, -34f); line(15f, -49f, 0f, -34f); line(-11f, -29f, 0f, -18f); line(11f, -29f, 0f, -18f) }
        1 -> { line(-14f, -42f, 0f, -29f); line(14f, -42f, 0f, -29f) }
        else -> { line(-12f, -38f, 12f, -38f); line(-8f, -24f, 0f, -16f); line(8f, -24f, 0f, -16f) }
    }
    val arms = android.graphics.Path()
    repeat(6) { arms.addPath(arm, Matrix().apply { setRotate(60f * it) }) }
    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; strokeWidth = 7.2f; color = ink.toArgb()
    }
    listOf(20f, 8f).forEach { r -> p.setShadowLayer(r, 0f, 0f, glow.toArgb()); c.drawPath(arms, p) }
    return bmp.asImageBitmap()
}

private fun dust(mid: Color, edge: Color): ImageBitmap {
    val bmp = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888)
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    p.shader = RadialGradient(
        24f, 24f, 24f, intArrayOf(android.graphics.Color.WHITE, mid.toArgb(), edge.copy(alpha = 0.34f).toArgb(), edge.copy(alpha = 0f).toArgb()),
        floatArrayOf(0f, 0.32f, 0.62f, 1f), Shader.TileMode.CLAMP
    )
    android.graphics.Canvas(bmp).drawCircle(24f, 24f, 24f, p)
    return bmp.asImageBitmap()
}

private fun wrap(v: Float, max: Float, pad: Float): Float {
    val span = max + 2 * pad
    return ((v + pad) % span + span) % span - pad
}

/** Goes on from page to page, so the snow doesn't jump when another page opens. */
private val time = mutableFloatStateOf(3f)

@Composable
fun TvSnow(modifier: Modifier = Modifier) {
    if (!TvLook.snow) return
    val theme = TvLook.theme
    val art = remember(theme) { List(3) { flake(it, lerp(theme.accent, Color.White, 0.72f), lerp(theme.accent, Color.White, 0.18f)) } }
    val speck = remember(theme) { dust(lerp(theme.accent, Color.White, 0.72f), theme.accent) }
    val context = LocalContext.current
    // Small TV boxes get less of it.
    val weak = remember { (context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)?.isLowRamDevice == true }
    val specks = remember(weak) {
        val r = Random(99)
        List(if (weak) 24 else 60) { Bit(r.nextFloat(), r.nextFloat(), 1.4f + r.nextFloat() * r.nextFloat() * 4f, r.nextFloat() * 6.28f, 12f + r.nextFloat() * 20f, r.nextFloat()) }
    }
    val flakes = remember(weak) {
        val r = Random(31)
        val n = if (weak) 7 else 16
        List(n) { i ->
            val d = listOf(24f, 36f, 29f, 19f)[i % 4]
            Bit((i * 0.618f) % 1f, (i + r.nextFloat()) / n, d, r.nextFloat() * 6.28f, 18f + d * 0.4f, r.nextFloat())
        }
    }
    LaunchedEffect(weak) {
        val step = if (weak) 48_000_000L else 32_000_000L
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            if (now - last >= step) {
                time.floatValue += ((now - last) / 1e9f).coerceAtMost(0.1f)
                last = now
            }
        }
    }
    Canvas(modifier.fillMaxSize().graphicsLayer { clip = true }.testTag("tv_snow")) {
        val t = time.floatValue
        val dp = density
        val wind = (23f * sin(t * 0.42f) + 11f * sin(t * 0.93f + 1f) + 4.5f * t) * dp
        for (b in specks) {
            val x = wrap(b.x * size.width + wind * (0.3f + b.k) * 0.8f + sin(t * 0.7f + b.phase) * 11 * dp, size.width, 18 * dp)
            val y = wrap(b.y * size.height + b.speed * 0.8f * dp * t, size.height, 18 * dp)
            stamp(speck, x, y, (1.2f + b.size * 0.8f) * dp * 2, 0.40f + 0.5f * sin(t * (1.4f + b.k * 2f) + b.phase).coerceAtLeast(0f))
        }
        flakes.forEachIndexed { i, b ->
            val x = wrap(b.x * size.width + wind * 0.6f + sin(t * 0.6f + b.phase) * 16 * dp, size.width, 36 * dp)
            val y = wrap(b.y * size.height + b.speed * dp * t, size.height, 36 * dp)
            withTransform({
                translate(x, y)
                rotate((b.phase + t * (b.k - 0.5f) * 0.8f) * 57.3f, Offset.Zero)
                // Turning in the air: it narrows and widens.
                scale(0.3f + 0.7f * abs(cos(t * 0.65f + b.phase)), 1f, Offset.Zero)
            }) { stamp(art[i % art.size], 0f, 0f, b.size * dp, 0.85f) }
        }
    }
}

private fun DrawScope.stamp(img: ImageBitmap, x: Float, y: Float, d: Float, alpha: Float) {
    val px = d.toInt().coerceAtLeast(1)
    drawImage(img, dstOffset = IntOffset((x - d / 2).toInt(), (y - d / 2).toInt()), dstSize = IntSize(px, px), alpha = alpha.coerceIn(0f, 1f))
}
