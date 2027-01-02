package com.example.tv.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.model.MediaItem
import com.example.tv.R

/*
 * The phone app's glass look for the TV. Everything here is plain gradients: no live blur, because many TVs and
 * boxes are too weak for it (and a video can't be blurred), so the look is the same and smooth everywhere.
 */

private val weights = listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold)
val Outfit = FontFamily(weights.map { Font(R.font.outfit, it) })
val Jakarta = FontFamily(weights.map { Font(R.font.plus_jakarta_sans, it) })

private fun white(a: Float) = Color.White.copy(alpha = a)
private val GlassFill = Brush.verticalGradient(0f to white(0.18f), 0.55f to white(0.07f), 1f to white(0.10f))
private val GlassRim = Brush.linearGradient(0f to white(0.55f), 0.42f to white(0.09f), 0.6f to white(0.06f), 1f to white(0.28f))
private val DarkGlassFill = Brush.verticalGradient(listOf(Color(0xE0302528), Color(0xE6151012)))
private val RedRim = Brush.verticalGradient(listOf(white(0.75f), white(0.10f)))

fun Modifier.glass(shape: Shape): Modifier = clip(shape).background(GlassFill).border(1.dp, GlassRim, shape)

/** Over a playing video: darker, so the text on it stays easy to read. */
fun Modifier.darkGlass(shape: Shape): Modifier = clip(shape).background(DarkGlassFill).border(1.dp, GlassRim, shape)

/** The main button's glass, in the theme's colour. */
fun Modifier.redGlass(shape: Shape): Modifier = clip(shape).background(TvLook.theme.fill).border(1.dp, RedRim, shape)

/** Soft light around a main button or the menu's ball. */
fun Modifier.redGlow(strength: Float = 0.45f): Modifier = drawBehind {
    val r = size.height * 1.05f
    val c = TvColors.Accent
    // A long button gets a long light.
    val stretch = (size.width / size.height).coerceAtLeast(1f)
    drawContext.canvas.save()
    drawContext.canvas.translate(size.width / 2f, size.height * 0.62f)
    drawContext.canvas.scale(stretch * 0.86f, 1f)
    drawCircle(Brush.radialGradient(listOf(c.copy(alpha = strength), c.copy(alpha = strength * 0.25f), Color.Transparent), Offset.Zero, r), r, Offset.Zero)
    drawContext.canvas.restore()
}

/** The remote is here: a white line with a small gap around the thing. */
fun Modifier.focusRing(on: Boolean, shape: RoundedCornerShape, gap: Dp = 3.dp): Modifier = if (!on) this else drawWithContent {
    drawContent()
    val line = 2.5.dp.toPx()
    val out = gap.toPx() + line / 2
    val r = shape.topStart.toPx(size, this) + out
    drawRoundRect(
        Color.White, Offset(-out, -out), Size(size.width + 2 * out, size.height + 2 * out),
        CornerRadius(r, r), Stroke(line)
    )
}

/** The theme's soft colour lights. */
fun Modifier.tvLights(): Modifier = drawBehind {
    drawImage(TvLook.theme.lights, dstSize = IntSize(size.width.toInt(), size.height.toInt()), filterQuality = FilterQuality.Medium)
}

/**
 * What is behind a page: the picture of [item] on the right (none = only the lights), melting into the dark, and the
 * lights over it. It also goes under the menu, which is why it reaches [under] past the left edge of the page.
 */
@Composable
fun TvBackdrop(item: MediaItem?, height: Dp, modifier: Modifier = Modifier, under: Dp = LocalTvDims.current.railWidth, full: Boolean = false, dim: () -> Float = { 0f }) {
    val want = item?.let { it.backdropUrl.ifBlank { it.posterUrl } }.orEmpty()
    // Running along a row with the remote doesn't load every picture on the way.
    var shown by remember { mutableStateOf(want) }
    LaunchedEffect(want) { if (shown.isNotBlank() && shown != want) kotlinx.coroutines.delay(260); shown = want }
    Box(
        modifier.fillMaxSize().layout { m, c ->
            val x = under.roundToPx()
            val p = m.measure(c.copy(minWidth = c.maxWidth + x, maxWidth = c.maxWidth + x))
            layout(c.maxWidth, c.maxHeight) { p.place(-x, 0) }
        }
    ) {
        if (item != null) Box(Modifier.align(Alignment.TopEnd).fillMaxWidth(if (full) 1f else 0.86f).then(if (full) Modifier.fillMaxHeight() else Modifier.height(height))) {
            Crossfade(shown, animationSpec = tween(350), label = "backdrop") { url ->
                AsyncImage(url, contentDescription = null, contentScale = ContentScale.Crop, alignment = BiasAlignment(0f, -0.6f), modifier = Modifier.fillMaxSize())
            }
            val bg = TvColors.Background
            Box(Modifier.fillMaxSize().background(
                if (full) Brush.horizontalGradient(0.04f to bg, 0.40f to bg.copy(alpha = 0.72f), 0.80f to Color.Transparent)
                else Brush.horizontalGradient(0f to bg, 0.30f to bg.copy(alpha = 0.72f), 0.66f to Color.Transparent)
            ))
            Box(Modifier.fillMaxSize().background(
                if (full) Brush.verticalGradient(0.42f to Color.Transparent, 0.99f to bg) else Brush.verticalGradient(0.45f to Color.Transparent, 1f to bg)
            ))
        }
        Box(Modifier.fillMaxSize().drawBehind { val d = dim(); if (d > 0f) drawRect(TvColors.Background.copy(alpha = d)) }.tvLights())
    }
}

@Composable
fun GlassChip(text: String, star: Boolean = false, modifier: Modifier = Modifier) {
    Row(
        modifier.glass(RoundedCornerShape(50)).padding(horizontal = 11.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        if (star) StarIcon(12.dp)
        Text(text, color = TvColors.Text, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 1)
    }
}

@Composable
fun StarIcon(size: Dp) = Icon(StarShape, null, tint = Color(0xFFFFC83D), modifier = Modifier.size(size))

private val StarShape = androidx.compose.ui.graphics.vector.ImageVector.Builder("star_full", 24.dp, 24.dp, 24f, 24f).apply {
    addPath(
        androidx.compose.ui.graphics.vector.addPathNodes("M12 2.5l2.9 6 6.6.9-4.8 4.6 1.2 6.5L12 17.4l-5.9 3.1 1.2-6.5L2.5 9.4l6.6-.9z"),
        fill = androidx.compose.ui.graphics.SolidColor(Color.White)
    )
}.build()

/** The title's two main genres; looked up when its server sends none. [copies]: more of them may be known by now. */
@Composable
fun rememberGenres(item: com.example.data.model.MediaItem, copies: Int = 0): List<String> {
    val lookup = com.example.data.remote.GenreLookup
    return androidx.compose.runtime.produceState(lookup.now(item), item.id, item.genres, copies) {
        value = lookup.now(item)
        if (value.isEmpty()) {
            kotlinx.coroutines.delay(300) // Only for a title the remote rests on.
            value = lookup.of(item)
        }
    }.value.take(2)
}

/** Rating, year, length and genres, each in its own small glass. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MetaChips(rating: String, words: List<String>, modifier: Modifier = Modifier) {
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        if (rating.isNotBlank()) GlassChip(rating, star = true)
        words.filter { it.isNotBlank() }.forEach { GlassChip(it) }
    }
}
