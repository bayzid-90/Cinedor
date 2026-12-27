package com.example.kids

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.transform.Transformation
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

internal fun tmdb(path: String, width: Int) = "https://image.tmdb.org/t/p/w$width$path"

/** Cuts the face out of a picture, as a square. */
internal class FaceCrop(private val f: KidsFace) : Transformation {
    override val cacheKey = "kids-face-${f.x}-${f.y}-${f.r}"

    override suspend fun transform(input: Bitmap, size: coil.size.Size): Bitmap {
        val w = input.width; val h = input.height
        val r = minOf(f.r * h, w / 2f, h / 2f)
        val x = (f.x * w).coerceIn(r, w - r); val y = (f.y * h).coerceIn(r, h - r)
        val side = (2 * r).toInt().coerceIn(1, minOf(w, h))
        return Bitmap.createBitmap(input, (x - r).toInt().coerceIn(0, w - side), (y - r).toInt().coerceIn(0, h - side), side, side)
    }
}

@Composable
internal fun Face(show: KidsShow, modifier: Modifier = Modifier) = FaceImage(show.face, show.label, modifier)

@Composable
private fun FaceImage(face: KidsFace, name: String?, modifier: Modifier) {
    val context = LocalContext.current
    AsyncImage(
        model = remember(face) { ImageRequest.Builder(context).data(tmdb(face.path, 780)).size(coil.size.Size.ORIGINAL).transformations(FaceCrop(face)).build() },
        contentDescription = name, contentScale = ContentScale.Crop, modifier = modifier
    )
}

/** The face on the Me page's way into Kids: Doraemon, as in the list. */
@Composable
fun DoorFace(modifier: Modifier) = Box(modifier.clip(CircleShape).background(Color(0xFF3FB0EE))) {
    FaceImage(KidsFace(DOOR, 0.5f, 0.37f, 0.36f), null, Modifier.fillMaxSize())
}
private const val DOOR = "/st5UQXiVj4pJWZz29m3GW1KV6uI.jpg"

/** The colours of the house. [t]: 0 = day, 1 = evening, 2 = night. */
internal class HousePaint(t: Float) {
    private val a = t.coerceIn(0f, 1f)
    private val b = (t - 1f).coerceIn(0f, 1f)
    private fun mix(day: Long, eve: Long, night: Long) = lerp(lerp(Color(day), Color(eve), a), Color(night), b)
    val dark = b
    val sky = listOf(mix(0xFF3FB0EE, 0xFF38337F, 0xFF080D28), mix(0xFF8AD6F7, 0xFFD9637A, 0xFF141D4A), mix(0xFFD8F3FB, 0xFFFFB36B, 0xFF1D2A63))
    val wall = mix(0xFFE4483F, 0xFFB8333C, 0xFF3A2348)
    val brick = mix(0xFFCB352F, 0xFF9D2731, 0xFF30193D)
    val hall = mix(0xFFB92B2B, 0xFF8A1F2B, 0xFF271434)
    val sign = mix(0xFFA51F22, 0xFF8A1F2B, 0xFF3A2348)
    val trim = mix(0xFFFFF3DC, 0xFFFFE9C9, 0xFF8F8BB0)
    val edge = mix(0xFFE6C79A, 0xFFC79A74, 0xFF5C5880)
    val stripe = mix(0xFFFFC84A, 0xFFF0A93C, 0xFF6F6A98)
    val bulb = mix(0xFFFFB400, 0xFFFFC94A, 0xFF8A7F6A)
    val leaf = mix(0xFF2FA56B, 0xFF2A8F60, 0xFF1F6B4D)
    val snow = mix(0xFFFFFFFF, 0xFFFFF1EC, 0xFFC9D2F2)
    val snowShade = mix(0xFFCFE6F5, 0xFFE9C3C9, 0xFF8F9BC8)
    /** The light behind the windows in the evening. */
    val glow = a * (1f - b)
}

/** Snow lying along a flat top edge: soft heaps of different size. */
internal fun DrawScope.snowLedge(left: Float, right: Float, top: Float, depth: Float, paint: HousePaint) {
    val w = right - left
    val n = (w / (depth * 2.6f)).toInt().coerceAtLeast(2)
    val step = w / n
    fun heap(down: Float) = Path().apply {
        moveTo(left, top + depth * 0.35f)
        cubicTo(left, top - depth * 0.55f, left + depth, top - depth * 0.7f, left + depth * 1.6f, top - depth * 0.6f)
        lineTo(right - depth * 1.6f, top - depth * 0.6f)
        cubicTo(right - depth, top - depth * 0.7f, right, top - depth * 0.55f, right, top + depth * 0.35f)
        for (k in 0 until n) {
            val x = right - k * step
            val d = depth * (0.55f + 0.55f * ((k * 7 + 3) % 5) / 4f) + down
            cubicTo(x, top + d, x - step, top + d, x - step, top + depth * 0.3f + down * 0.4f)
        }
        close()
    }
    drawPath(heap(depth * 0.28f), paint.snowShade)
    drawPath(heap(0f), paint.snow)
}

/** Snow on a round top (an arched window): thick in the middle, thin at the sides. */
internal fun DrawScope.snowArch(center: Offset, radius: Float, depth: Float, paint: HousePaint) {
    val n = 60
    fun cap(d: Float) = Path().apply {
        fun at(i: Int, r: Float) = (200.0 + 140.0 * i / n).let { a -> Offset(center.x + r * cos(a * PI / 180).toFloat(), center.y + r * sin(a * PI / 180).toFloat()) }
        // Even on top, and thin only near its two ends.
        fun full(i: Int) = sin(PI * i / n).pow(0.45).toFloat()
        for (i in 0..n) at(i, radius + d * 0.5f * full(i)).let { if (i == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) }
        // Four round drops hang into the window.
        for (i in n downTo 0) at(i, radius - d * full(i) * (0.55f + 0.4f * abs(sin(PI * 4 * i / n + 0.35)).toFloat())).let { lineTo(it.x, it.y) }
        close()
    }
    drawPath(cap(depth * 1.22f), paint.snowShade)
    drawPath(cap(depth), paint.snow)
}

internal fun DrawScope.cloud(x: Float, y: Float, s: Float, color: Color) {
    // One shape, so a cloud the light shines through has no seams.
    var p = Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(x + 8 * s, y + 20 * s, x + 74 * s, y + 36 * s, CornerRadius(8 * s))) }
    listOf(Triple(20, 22, 14), Triple(40, 15, 18), Triple(62, 22, 14)).forEach { (cx, cy, r) ->
        val ball = Path().apply { addOval(androidx.compose.ui.geometry.Rect(Offset(x + cx * s, y + cy * s), r * s)) }
        p = Path.combine(androidx.compose.ui.graphics.PathOperation.Union, p, ball)
    }
    drawPath(p, color)
}
