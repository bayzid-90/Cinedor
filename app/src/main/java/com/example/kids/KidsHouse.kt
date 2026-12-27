package com.example.kids

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.i18n.Text
import com.example.ui.components.WinterSnow
import com.example.ui.components.WinterSnowOverlay
import com.example.ui.components.guideSpot
import com.example.ui.theme.OutfitFontFamily

/** The house is drawn on a sheet 393 wide; one unit of it on this phone. */
internal class U(val k: Float) {
    operator fun invoke(v: Int): Dp = (v * k).dp
    operator fun invoke(v: Float): Dp = (v * k).dp
    /** Letters painted on things grow with the things, not with the phone's text size. */
    @Composable fun text(v: Int): TextUnit = with(LocalDensity.current) { (v * k).dp.toSp() }
}

private sealed class Floor {
    class Two(val wide: KidsShow, val small: KidsShow, val mirror: Boolean) : Floor()
    class Three(val shows: List<KidsShow>) : Floor()
}

private fun floors(shows: List<KidsShow>): List<Floor> {
    val out = ArrayList<Floor>()
    val rest = shows.toMutableList()
    while (rest.isNotEmpty()) {
        if (out.size % 2 == 0 && rest.size >= 2) {
            // A wide window needs a wide picture.
            val wide = rest.firstOrNull { it.wide != it.poster } ?: rest.first()
            rest.remove(wide)
            out += Floor.Two(wide, rest.removeAt(0), out.size % 4 == 2)
        } else { out += Floor.Three(rest.take(3)); repeat(minOf(3, rest.size)) { rest.removeAt(0) } }
    }
    return out
}

/** How far the evening has come: nothing in the first half of the time, dusk at its end. */
internal fun evening(spent: Float): Float = ((spent - 0.5f) / 0.45f).coerceIn(0f, 1f)

@Composable
internal fun KidsHouse(
    shows: List<KidsShow>, spent: Float, night: Boolean, hasChannels: Boolean, list: LazyListState = rememberLazyListState(),
    onOpen: (KidsShow) -> Unit, onChannels: () -> Unit, onSearch: () -> Unit, onLock: () -> Unit, onMoreTime: () -> Unit
) {
    val dusk by animateFloatAsState(if (night) 1f else evening(spent), tween(1500), label = "dusk")
    val sleep by animateFloatAsState(if (night) 1f else 0f, tween(1800), label = "sleep")
    val paint = remember(dusk, sleep) { HousePaint(dusk + sleep) }
    val series = remember(shows) { floors(shows.filter { !it.film }) }
    val films = remember(shows) { shows.filter { it.film } }
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    BoxWithConstraints(
        Modifier.fillMaxSize().drawBehind { drawRect(Brush.verticalGradient(0f to paint.sky[0], 0.3f to paint.sky[1], 0.5f to paint.sky[2])) }.testTag("kids_house")
    ) {
        val u = remember(maxWidth) { U((maxWidth.value / 393f).coerceAtMost(1.5f)) }
        val snow = WinterSnow.on
        LazyColumn(Modifier.fillMaxSize(), state = list, userScrollEnabled = !night, contentPadding = PaddingValues(top = top)) {
            item(key = "roof") { Roof(u, paint, spent, sleep, snow, shows, hasChannels && !night, onChannels) }
            val before = series.take(2)
            before.forEachIndexed { i, f -> item(key = "f$i") { FloorRow(f, u, paint, sleep, snow, i == 0, !night, onOpen) } }
            if (films.isNotEmpty()) item(key = "hall") { Hall(films.take(24), u, paint, sleep, snow, !night, onOpen) }
            series.drop(2).forEachIndexed { i, f -> item(key = "g$i") { FloorRow(f, u, paint, sleep, snow, false, !night, onOpen) } }
            val more = films.drop(24).chunked(3)
            if (more.isNotEmpty()) item(key = "more") {
                Column(Modifier.fillMaxWidth().background(paint.hall), horizontalAlignment = Alignment.CenterHorizontally) {
                    Sign("More films", u, paint, snow); Spacer(Modifier.height(u(12)))
                }
            }
            more.forEachIndexed { i, row ->
                item(key = "m$i") {
                    Box(Modifier.fillMaxWidth().background(paint.hall), contentAlignment = Alignment.Center) {
                        Row(Modifier.width(u(393)).padding(start = u(22), end = u(22), top = u(12), bottom = u(14)), horizontalArrangement = Arrangement.spacedBy(u(14))) {
                            row.forEach { Poster(it, u, paint, sleep, !night, onOpen) }
                        }
                    }
                }
            }
            item(key = "ground") { Box(Modifier.fillMaxWidth().background(paint.hall).padding(top = u(10)).background(paint.brick).height(u(30) + bottom)) }
        }
        if (snow) WinterSnowOverlay(plain = true, white = true)
        Row(
            Modifier.align(Alignment.TopEnd).padding(top = top + u(12), end = u(14)), horizontalArrangement = Arrangement.spacedBy(u(10))
        ) {
            if (!night) RoundGlass(Icons.Rounded.Search, "Search", u, onSearch, Modifier.guideSpot("kids_search").testTag("kids_search"))
            RoundGlass(Icons.Rounded.Lock, "For parents", u, onLock, Modifier.guideSpot("kids_lock").testTag("kids_lock"))
        }
        if (sleep > 0.02f) Night(sleep, u, bottom, onMoreTime)
    }
}

@Composable
internal fun RoundGlass(icon: ImageVector, label: String, u: U, onClick: () -> Unit, modifier: Modifier = Modifier) = Box(
    modifier.size(46.dp).clip(CircleShape)
        .background(Brush.verticalGradient(listOf(Color(0x8F2A3550), Color(0xA80E1830))))
        .drawWithContent { drawContent(); drawCircle(Color.White.copy(alpha = 0.38f), style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx())) }
        .clickable(onClick = onClick),
    contentAlignment = Alignment.Center
) { Icon(icon, contentDescription = com.example.i18n.tr(label), tint = Color.White, modifier = Modifier.size(22.dp)) }

// ---------------------------------------------------------------------------
// Roof
// ---------------------------------------------------------------------------

@Composable
private fun Roof(u: U, paint: HousePaint, spent: Float, sleep: Float, snow: Boolean, shows: List<KidsShow>, channels: Boolean, onChannels: () -> Unit) {
    val wind by rememberInfiniteTransition(label = "wind").animateFloat(0f, 1f, infiniteRepeatable(tween(14_000, easing = LinearEasing), RepeatMode.Reverse), label = "cloud")
    Box(Modifier.fillMaxWidth().height(u(202)), contentAlignment = Alignment.TopCenter) {
        Canvas(Modifier.width(u(393)).height(u(202))) {
            val k = u.k * density
            val stars = listOf(40 to 92, 96 to 60, 150 to 98, 212 to 34, 262 to 84, 330 to 102, 188 to 66, 368 to 70, 20 to 126)
            if (sleep > 0f) stars.forEachIndexed { i, (x, y) -> drawCircle(Color.White.copy(alpha = sleep * (0.55f + i % 3 * 0.17f)), (0.9f + i % 3 * 0.35f) * k, Offset(x * k, y * k)) }
            // The sun is the clock: it wanders over the sky and stands low when the time is nearly over.
            if (sleep < 1f) drawCircle(androidx.compose.ui.graphics.lerp(Color(0xFFFFD84A), Color(0xFFFFE08A), evening(spent)).copy(alpha = 1f - sleep), 24 * k, sunAt(spent) * k)
            if (sleep > 0f) moon(Offset(236 * k, 58 * k), 24 * k, Color(0xFFF6ECC4).copy(alpha = sleep))
            val c = Color.White.copy(alpha = (0.92f - 0.45f * evening(spent)) * (1f - sleep))
            val d = wind * 16
            cloud((112 + d) * k, 56 * k, 0.9f * k, c); cloud((-18 + d / 2) * k, 96 * k, 0.8f * k, c); cloud((326 - d) * k, 86 * k, 0.75f * k, c)
            drawLine(paint.edge, Offset(296 * k, 118 * k), Offset(283 * k, 94 * k), 3 * k, StrokeCap.Round)
            drawLine(paint.edge, Offset(296 * k, 118 * k), Offset(311 * k, 92 * k), 3 * k, StrokeCap.Round)
            drawRoundRect(paint.edge, Offset(258 * k, 116 * k), Size(78 * k, 54 * k), CornerRadius(13 * k))
            drawCircle(Color(0xFFE01822), 4 * k, Offset(327 * k, 131 * k)); drawCircle(paint.stripe, 4 * k, Offset(327 * k, 144 * k))
        }
        // The roof goes on to both sides on a tablet.
        Canvas(Modifier.fillMaxSize()) {
            val k = u.k * density
            drawRect(paint.wall, Offset(0f, 182 * k), Size(size.width, 20 * k))
            drawRect(paint.trim, Offset(0f, 166 * k), Size(size.width, 22 * k))
            var x = ((size.width - 393 * k) / 2f - 4 * k) % (56 * k) - 56 * k
            var i = 0
            while (x < size.width) {
                drawArc(if (i % 2 == 0) paint.stripe else paint.trim, 0f, 180f, true, Offset(x, 174 * k), Size(28 * k, 28 * k))
                x += 28 * k; i++
            }
            if (snow) {
                snowLedge(-6 * k, size.width + 6 * k, 166 * k, 9 * k, paint)
                val side = (size.width - 393 * k) / 2f
                snowLedge(side + 260 * k, side + 334 * k, 117 * k, 6 * k, paint)
            }
        }
        Box(Modifier.width(u(393)).height(u(202))) {
            androidx.compose.material3.Text(
                "Kids", color = Color.White, modifier = Modifier.padding(start = u(17), top = u(16)),
                style = TextStyle(fontFamily = OutfitFontFamily, fontWeight = FontWeight.Medium, fontSize = u.text(25), shadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.22f), Offset(0f, 3f), 10f))
            )
            val sun = sunAt(spent)
            Box(Modifier.offset(u(sun.x - 24), u(sun.y - 24)).size(u(48)).guideSpot("kids_sky"))
            val tv = shows.firstOrNull { it.name == "Shaun the Sheep Movie" } ?: shows.firstOrNull()
            Box(
                Modifier.offset(u(263), u(121)).size(u(56), u(44)).clip(RoundedCornerShape(u(9))).background(Color(0xFF10162C))
            ) { if (tv != null && sleep < 1f) AsyncImage(tmdb(tv.wide, 300), null, contentScale = ContentScale.Crop, alpha = 1f - sleep, modifier = Modifier.fillMaxSize()) }
            if (channels) Box(
                Modifier.offset(u(258), u(92)).size(u(78), u(76)).clip(RoundedCornerShape(u(13))).clickable(onClickLabel = "Kids channels", onClick = onChannels)
                    .guideSpot("kids_roof").testTag("kids_roof")
            )
        }
    }
}

private fun sunAt(spent: Float) = Offset(208f - 150f * spent, 50f + 76f * spent * spent)

private fun DrawScope.moon(c: Offset, r: Float, color: Color) {
    val full = Path().apply { addOval(Rect(c, r)) }
    val bite = Path().apply { addOval(Rect(Offset(c.x + r * 0.45f, c.y - r * 0.28f), r * 0.86f)) }
    drawPath(Path.combine(androidx.compose.ui.graphics.PathOperation.Difference, full, bite), color)
}

// ---------------------------------------------------------------------------
// Floors
// ---------------------------------------------------------------------------

@Composable
private fun FloorRow(f: Floor, u: U, paint: HousePaint, sleep: Float, snow: Boolean, first: Boolean, open: Boolean, onOpen: (KidsShow) -> Unit) {
    Box(Modifier.fillMaxWidth().background(paint.wall), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.width(u(393)).height(u(if (f is Floor.Two) 176 else 172)).drawBehind {
            val k = u.k * density
            val spots = if (f is Floor.Two) listOf(8 to 22, 372 to 12, 10 to 146, 120 to 166, 254 to 166, 366 to 160) else listOf(8 to 120, 372 to 112, 186 to 160, 14 to 164)
            spots.forEach { (x, y) -> drawRoundRect(paint.brick, Offset(x * k, y * k), Size(20 * k, 8 * k), CornerRadius(2.5f * k)) }
        }) {
            when (f) {
                is Floor.Two -> {
                    val (a, b) = if (f.mirror) 173 to 24 else 24 to 252
                    Window(f.wide, u(196), u(128), false, true, u, paint, sleep, snow, open, Modifier.offset(u(a), u(22)).then(if (first) Modifier.guideSpot("kids_window") else Modifier), onOpen)
                    Window(f.small, u(116), u(136), true, false, u, paint, sleep, snow, open, Modifier.offset(u(b), u(14)), onOpen)
                }
                is Floor.Three -> f.shows.forEachIndexed { i, s ->
                    Window(s, u(if (i == 1) 102 else 104), u(122), true, i == 1, u, paint, sleep, snow, open, Modifier.offset(u(listOf(24, 146, 266)[i]), u(26)), onOpen)
                }
            }
        }
    }
}

private fun archShape(foot: Dp, u: U) = GenericShape { size, _ ->
    val r = size.width / 2f; val f = foot.value * size.width / 104f / u.k
    moveTo(0f, r); arcTo(Rect(0f, 0f, size.width, size.width), 180f, 180f, false)
    lineTo(size.width, size.height - f); quadraticTo(size.width, size.height, size.width - f, size.height)
    lineTo(f, size.height); quadraticTo(0f, size.height, 0f, size.height - f); close()
}

/** A window with a cartoon in it. [sleep]: 1 = the curtains are closed. */
@Composable
internal fun Window(
    show: KidsShow, w: Dp, h: Dp, arch: Boolean, flowers: Boolean, u: U, paint: HousePaint, sleep: Float, snow: Boolean,
    open: Boolean, modifier: Modifier, onOpen: (KidsShow) -> Unit
) {
    val shape = remember(arch, u) { if (arch) archShape(u(12), u) else RoundedCornerShape(u(16)) }
    Box(
        modifier.size(w, h).drawWithContent {
            val k = u.k * density
            fun frame(grow: Float, down: Float, color: Color) {
                val o = shape.createOutline(Size(size.width + 2 * grow, size.height + 2 * grow), layoutDirection, this)
                translate(-grow, -grow + down) { drawOutline(o, color) }
            }
            // In the evening the light is on inside.
            if (paint.glow > 0f) for (i in 1..4) frame((6 + i * 2) * k, 0f, Color(0xFFFFD678).copy(alpha = 0.13f * paint.glow))
            frame(6 * k, 9 * k, paint.edge)
            frame(6 * k, 0f, paint.trim)
            drawContent()
            if (flowers) flowerBox(u, k, paint)
            if (snow) {
                if (arch) snowArch(Offset(size.width / 2, size.width / 2), size.width / 2 + 5 * k, 9 * k, paint)
                else snowLedge(-3 * k, size.width + 3 * k, -5 * k, 8 * k, paint)
                if (flowers) snowLedge(6 * k, size.width - 6 * k, size.height + 5 * k, 3.4f * k, paint)
            }
        }
    ) {
        Box(Modifier.fillMaxSize().clip(shape).background(Color(0xFF26345F)).clickable(enabled = open, onClickLabel = show.name) { onOpen(show) }) {
            if (sleep < 1f) {
                if (arch) Face(show, Modifier.fillMaxSize())
                else AsyncImage(tmdb(show.wide, 780), show.label, contentScale = ContentScale.Crop, alignment = BiasAlignment(0.1f, -0.2f), modifier = Modifier.fillMaxSize())
                Box(Modifier.fillMaxSize().drawBehind {
                    drawRect(Brush.linearGradient(0f to Color.White.copy(alpha = 0.26f), 0.26f to Color.White.copy(alpha = 0.07f), 0.27f to Color.Transparent, end = Offset(size.width, size.height * 0.75f)))
                })
            }
            if (sleep > 0f) Canvas(Modifier.fillMaxSize()) { curtains(sleep, 11 * u.k * density) }
        }
    }
}

/** Two curtains, drawn together from the sides. */
private fun DrawScope.curtains(closed: Float, fold: Float) {
    val half = size.width / 2f * closed
    var x = 0f; var i = 0
    while (x < half) {
        val w = minOf(fold, half - x)
        val c = if (i % 2 == 0) Color(0xFF26345F) else Color(0xFF1F2B52)
        drawRect(c, Offset(x, 0f), Size(w + 0.6f, size.height))
        drawRect(c, Offset(size.width - x - w, 0f), Size(w + 0.6f, size.height))
        x += w; i++
    }
}

private fun DrawScope.flowerBox(u: U, k: Float, paint: HousePaint) {
    val n = (size.width / (17 * k)).toInt().coerceAtLeast(5)
    val gap = (size.width - 24 * k) / (n - 1)
    val petals = listOf(Color(0xFFFFD23F), Color.White, Color(0xFFFF7AA8))
    for (i in 0 until n) {
        val x = 12 * k + i * gap; val y = size.height + (1 + i % 2 * 3) * k
        drawCircle(paint.leaf, 8 * k, Offset(x, y))
        drawCircle(petals[i % 3].copy(alpha = 1f - 0.6f * paint.dark), 3.2f * k, Offset(x, y - 3 * k))
    }
    drawRoundRect(paint.edge, Offset(4 * k, size.height + 5 * k), Size(size.width - 8 * k, 13 * k), CornerRadius(4 * k))
}

// ---------------------------------------------------------------------------
// Cinema
// ---------------------------------------------------------------------------

@Composable
private fun Sign(text: String, u: U, paint: HousePaint, snow: Boolean) = Box(
    Modifier.padding(top = u(6)).width(u(369)).height(u(53)).drawBehind {
        val k = u.k * density
        drawRoundRect(paint.edge, Offset(0f, 7 * k), Size(size.width, 46 * k), CornerRadius(16 * k))
        drawRoundRect(paint.trim, Offset.Zero, Size(size.width, 46 * k), CornerRadius(16 * k))
        listOf(16, 40, 64, 88, 112, 257, 281, 305, 329, 353).forEach { drawCircle(paint.bulb, 3.4f * k, Offset(it * k, 23 * k)) }
        if (snow) snowLedge(3 * k, size.width - 3 * k, 1 * k, 7 * k, paint)
    }
) {
    Text(text, color = paint.sign, textAlign = TextAlign.Center, maxLines = 1, modifier = Modifier.align(Alignment.TopCenter).padding(top = u(8)).width(u(150)),
        style = TextStyle(fontFamily = OutfitFontFamily, fontWeight = FontWeight.SemiBold, fontSize = u.text(19), lineHeight = u.text(28)))
}

@Composable
private fun Hall(films: List<KidsShow>, u: U, paint: HousePaint, sleep: Float, snow: Boolean, open: Boolean, onOpen: (KidsShow) -> Unit) {
    Column(Modifier.fillMaxWidth().background(paint.wall).drawBehind { drawRect(paint.hall, Offset(0f, 12 * u.k * density)) }, horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.guideSpot("kids_hall"), horizontalAlignment = Alignment.CenterHorizontally) {
            Sign("Cinema hall", u, paint, snow)
            LazyRow(Modifier.fillMaxWidth().testTag("kids_films"), userScrollEnabled = open, contentPadding = PaddingValues(start = u(22), end = u(22), top = u(17), bottom = u(24)), horizontalArrangement = Arrangement.spacedBy(u(14))) {
                items(films, key = { it.id }) { Poster(it, u, paint, sleep, open, onOpen) }
            }
        }
    }
}

@Composable
internal fun Poster(show: KidsShow, u: U, paint: HousePaint, sleep: Float, open: Boolean, onOpen: (KidsShow) -> Unit) {
    Box(
        Modifier.size(u(107), u(160)).drawBehind {
            val k = u.k * density
            for (i in 1..4) drawRoundRect(Color.Black.copy(alpha = 0.07f), Offset(-(3 + i) * k, (4 + i) * k), Size(size.width + 2 * (3 + i) * k, size.height + 4 * k), CornerRadius(20 * k))
            drawRoundRect(paint.trim, Offset(-5 * k, -5 * k), Size(size.width + 10 * k, size.height + 10 * k), CornerRadius(19 * k))
        }.clip(RoundedCornerShape(u(14))).background(Brush.verticalGradient(listOf(Color(0xFF1D284E), Color(0xFF151D3C)))).clickable(enabled = open, onClickLabel = show.name) { onOpen(show) }
    ) { if (sleep < 1f) AsyncImage(tmdb(show.poster, 342), show.label, contentScale = ContentScale.Crop, alpha = 1f - sleep, modifier = Modifier.fillMaxSize()) }
}

// ---------------------------------------------------------------------------
// Night
// ---------------------------------------------------------------------------

@Composable
private fun BoxScope.Night(shown: Float, u: U, bottom: Dp, onMoreTime: () -> Unit) {
    Box(Modifier.matchParentSize().drawBehind { drawRect(Brush.verticalGradient(0.52f to Color.Transparent, 0.76f to Color(0xFF080C22).copy(alpha = 0.96f * shown))) })
    Column(Modifier.align(Alignment.BottomCenter).padding(bottom = bottom + 40.dp).testTag("kids_night"), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Everybody is asleep", color = Color.White.copy(alpha = shown), textAlign = TextAlign.Center, style = TextStyle(fontFamily = OutfitFontFamily, fontWeight = FontWeight.SemiBold, fontSize = u.text(28), lineHeight = u.text(40)))
        Text("Come back tomorrow", color = Color(0xFFCFD6F3).copy(alpha = shown), modifier = Modifier.padding(top = 5.dp, bottom = 24.dp), style = TextStyle(fontSize = u.text(16), lineHeight = u.text(24)))
        Row(
            Modifier.height(50.dp).clip(CircleShape).background(Brush.verticalGradient(listOf(Color(0x8F2A3550), Color(0xA80E1830))))
                .drawWithContent { drawContent(); drawRoundRect(Color.White.copy(alpha = 0.34f), cornerRadius = CornerRadius(size.height / 2), style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx())) }
                .clickable(onClick = onMoreTime).padding(horizontal = 24.dp).testTag("kids_more_time"),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.Lock, null, tint = Color.White, modifier = Modifier.size(19.dp)); Spacer(Modifier.width(10.dp))
            Text("Give more time", color = Color.White, style = TextStyle(fontFamily = OutfitFontFamily, fontWeight = FontWeight.Medium, fontSize = u.text(16)))
        }
    }
}
