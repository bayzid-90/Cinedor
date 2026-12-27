package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.example.i18n.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.CinetorRed
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ThemeState
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.launch

enum class CinedorNavDestination(val label: String, val tag: String) {
    HOME("Home", "nav_home"),
    K_DRAMA("K-Drama", "nav_kdrama"),
    TV("TV", "nav_tv"),
    C_DRAMA("C-Drama", "nav_cdrama"),
    ANIME("Anime", "nav_anime"),
    EXPLORE("Explore", "nav_explore"),
    REELS("Shorts", "nav_reels"),
    MY_LIST("My List", "nav_library"),
    ME("Me", "nav_me")
}

/** Tabs the admin turned off are left out of the bar. */
fun CinedorNavDestination.inBar(): Boolean =
    this != CinedorNavDestination.EXPLORE && this != CinedorNavDestination.REELS && this != CinedorNavDestination.MY_LIST

fun CinedorNavDestination.enabled(): Boolean = when (this) {
    CinedorNavDestination.EXPLORE -> RemoteConsole.on(com.example.data.remote.AppSections.EXPLORE)
    CinedorNavDestination.TV -> RemoteConsole.on(com.example.data.remote.AppSections.TV)
    CinedorNavDestination.REELS -> RemoteConsole.on(com.example.data.remote.AppSections.SHORTS)
    CinedorNavDestination.MY_LIST -> RemoteConsole.on(com.example.data.remote.AppSections.MY_LIST)
    else -> true
}

/** Thin line icons (Lucide, ISC licence). [filled] adds a faint fill of the same colour. */
private fun navIcon(name: String, filled: Boolean, vararg paths: String): ImageVector =
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
        paths.forEach {
            addPath(
                addPathNodes(it), fill = if (filled) SolidColor(Color.White) else null, fillAlpha = 0.28f,
                stroke = SolidColor(Color.White), strokeLineWidth = 1.7f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round
            )
        }
    }.build()

private val navPaths: Map<CinedorNavDestination, Array<String>> = mapOf(
    CinedorNavDestination.HOME to arrayOf(
        "M15 21v-8a1 1 0 0 0-1-1h-4a1 1 0 0 0-1 1v8",
        "M3 10a2 2 0 0 1 .709-1.528l7-6a2 2 0 0 1 2.582 0l7 6A2 2 0 0 1 21 10v9a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z"
    ),
    CinedorNavDestination.K_DRAMA to arrayOf(
        "M2 9.5a5.5 5.5 0 0 1 9.591-3.676.56.56 0 0 0 .818 0A5.49 5.49 0 0 1 22 9.5c0 2.29-1.5 4-3 5.5l-5.492 5.313a2 2 0 0 1-3 .019L5 15c-1.5-1.5-3-3.2-3-5.5"
    ),
    CinedorNavDestination.TV to arrayOf(
        "m17 2-5 5-5-5",
        "M4 7h16a2 2 0 0 1 2 2v11a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V9a2 2 0 0 1 2-2z"
    ),
    CinedorNavDestination.C_DRAMA to arrayOf(
        "M10 11h.01", "M14 6h.01", "M18 6h.01", "M6.5 13.1h.01",
        "M22 5c0 9-4 12-6 12s-6-3-6-12q0-3 6-3c6 0 6 1 6 3",
        "M17.4 9.9c-.8.8-2 .8-2.8 0",
        "M10.1 7.1C9 7.2 7.7 7.7 6 8.6c-3.5 2-4.7 3.9-3.7 5.6 4.5 7.8 9.5 8.4 11.2 7.4.9-.5 1.9-2.1 1.9-4.7",
        "M9.1 16.5c.3-1.1 1.4-1.7 2.4-1.4"
    ),
    CinedorNavDestination.ANIME to arrayOf(
        "M11.017 2.814a1 1 0 0 1 1.966 0l1.051 5.558a2 2 0 0 0 1.594 1.594l5.558 1.051a1 1 0 0 1 0 1.966l-5.558 1.051a2 2 0 0 0-1.594 1.594l-1.051 5.558a1 1 0 0 1-1.966 0l-1.051-5.558a2 2 0 0 0-1.594-1.594l-5.558-1.051a1 1 0 0 1 0-1.966l5.558-1.051a2 2 0 0 0 1.594-1.594z",
        "M20 2v4", "M22 4h-4", "M2 20a2 2 0 1 0 4 0a2 2 0 1 0-4 0"
    ),
    CinedorNavDestination.ME to arrayOf("M7 8a5 5 0 1 0 10 0a5 5 0 1 0-10 0", "M20 21a8 8 0 0 0-16 0")
)
private val navLines = navPaths.mapValues { navIcon(it.key.tag, false, *it.value) }
private val navFills = navPaths.mapValues { navIcon(it.key.tag + "_on", true, *it.value) }

private val BarHeight = 60.dp
private val BallSize = 44.dp
private const val MOVE_MS = 340

/** The bar with a wave cut at [x]; [cut] 0 = straight top, 1 = full wave. */
private fun wavePath(path: Path, size: Size, x: Float, cut: Float, dp: Float) {
    val corner = 22f * dp
    val half = 40f * dp
    val deep = 32f * dp * cut
    // Next to an edge the wave needs the room of the corner.
    val left = if (cut > 0f) min(corner, (x - half).coerceAtLeast(0f)) else corner
    val right = if (cut > 0f) min(corner, (size.width - x - half).coerceAtLeast(0f)) else corner
    path.reset()
    path.moveTo(left, 0f)
    if (cut > 0f) {
        path.lineTo(x - half, 0f)
        path.cubicTo(x - 26f * dp, 0f, x - 26f * dp, deep, x, deep)
        path.cubicTo(x + 26f * dp, deep, x + 26f * dp, 0f, x + half, 0f)
    }
    path.lineTo(size.width - right, 0f)
    path.arcTo(Rect(size.width - 2 * right, 0f, size.width, 2 * right), -90f, 90f, false)
    path.lineTo(size.width, size.height - corner)
    path.arcTo(Rect(size.width - 2 * corner, size.height - 2 * corner, size.width, size.height), 0f, 90f, false)
    path.lineTo(corner, size.height)
    path.arcTo(Rect(0f, size.height - 2 * corner, 2 * corner, size.height), 90f, 90f, false)
    path.lineTo(0f, left)
    path.arcTo(Rect(0f, 0f, 2 * left, 2 * left), 180f, 90f, false)
    path.close()
}

/**
 * Floating bottom bar with a wave cut in its top. A ball in the theme colour floats in the wave over
 * the open tab; on a tap the ball and the wave slide to the new tab. When the open page belongs to
 * no tab the ball goes away and the bar is straight.
 *
 * The move only redraws (nothing is measured or composed again), so it stays smooth on slow phones.
 * [shortsThumbUrl] is kept for API compatibility.
 */
@Composable
fun CinedorPremium3DNavBar(
    /** The lit tab; null when the open page belongs to none (Search). */
    currentDestination: CinedorNavDestination?,
    shortsThumbUrl: String?,
    onSelectDestination: (CinedorNavDestination) -> Unit,
    modifier: Modifier = Modifier
) {
    val tabs = CinedorNavDestination.entries.filter { it.enabled() && it.inBar() }
    val lit = tabs.indexOf(currentDestination)

    val at = remember { Animatable(lit.coerceAtLeast(0).toFloat()) }
    val up = remember { Animatable(if (lit >= 0) 1f else 0f) }
    var from by remember { mutableFloatStateOf(lit.toFloat()) }
    var to by remember { mutableIntStateOf(lit.coerceAtLeast(0)) }
    LaunchedEffect(lit) {
        if (lit < 0) up.animateTo(0f, tween(220))
        else {
            // Coming back from a page without a tab: rise in place, no slide across the bar.
            if (up.value < 0.05f) at.snapTo(lit.toFloat())
            from = at.value
            to = lit
            launch { up.animateTo(1f, tween(260)) }
            at.animateTo(lit.toFloat(), tween(MOVE_MS, easing = FastOutSlowInEasing))
        }
    }

    val palette = ThemeState.current
    val barColor = if (palette.isDark) lerp(palette.surface, Color.White, 0.04f).copy(alpha = 0.97f) else Color.White.copy(alpha = 0.97f)
    val edge = if (palette.isDark) Color.White.copy(alpha = 0.13f) else Color.Black.copy(alpha = 0.08f)
    val accent = CinetorRed
    val onAccent = if (accent.luminance() > 0.55f) Color(0xFF15151A) else Color.White

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = 18.dp, end = 18.dp, bottom = 8.dp),
        contentAlignment = Alignment.BottomCenter
    ) {
        BoxWithConstraints(Modifier.widthIn(max = 430.dp).fillMaxWidth().height(BarHeight)) {
            // The first and last ball stay 46 dp from the edge, so the wave always fits beside the corner.
            val n = tabs.size.coerceAtLeast(2)
            val slot = (maxWidth - 92.dp) / (n - 1)
            val side = 46.dp - slot / 2
            val path = remember { Path() }

            Spacer(
                Modifier.fillMaxWidth().height(BarHeight).drawBehind {
                    wavePath(path, size, (46.dp + slot * at.value).toPx(), up.value, density)
                    // Soft shadow made of a few wide, faint lines: no blur, so nothing slow.
                    translate(top = 3.dp.toPx()) {
                        for (k in 1..5) drawPath(path, Color.Black.copy(alpha = 0.045f), style = Stroke(k * 3.dp.toPx()))
                    }
                    drawPath(path, barColor)
                    drawPath(path, edge, style = Stroke(1.dp.toPx()))
                }
            )

            Row(Modifier.fillMaxWidth().height(BarHeight).padding(horizontal = side.coerceAtLeast(0.dp))) {
                tabs.forEachIndexed { i, dest ->
                    val selected = i == lit
                    val color by animateColorAsState(if (selected) TextPrimary else TextSecondary, label = "nav_label")
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = ripple(bounded = false, radius = 28.dp, color = accent),
                                onClick = { onSelectDestination(dest) }
                            )
                            .guideSpot(dest.tag)
                            .testTag(dest.tag)
                            .semantics { this.selected = selected },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = navLines.getValue(dest),
                            contentDescription = dest.label,
                            tint = color,
                            // The ball carries this icon while it is here.
                            modifier = Modifier.size(23.dp).graphicsLayer {
                                alpha = 1f - up.value * (1f - (abs(at.value - i) * 1.6f).coerceAtMost(1f))
                            }
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = dest.label,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 10.5.sp
                            ),
                            color = color,
                            maxLines = 1,
                            softWrap = false,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Visible,
                            modifier = Modifier.wrapLabel()
                        )
                    }
                }
            }

            // The ball: slides over the tabs, dips a little on the way and carries the nearest icon.
            val near by remember(tabs.size) { derivedStateOf { at.value.roundToInt().coerceIn(0, tabs.lastIndex) } }
            val shown by remember { derivedStateOf { up.value > 0.02f } }
            if (shown) Box(
                Modifier
                    .size(BallSize)
                    .graphicsLayer {
                        val way = abs(to - from)
                        val gone = if (way < 0.01f) 1f else (abs(at.value - from) / way).coerceIn(0f, 1f)
                        translationX = (46.dp + slot * at.value - BallSize / 2).toPx()
                        translationY = -(BallSize / 2).toPx() + 9.dp.toPx() * sin(gone * PI).toFloat() + 22.dp.toPx() * (1f - up.value)
                        scaleX = up.value; scaleY = up.value
                        shadowElevation = 8.dp.toPx() * up.value
                        spotShadowColor = accent; ambientShadowColor = accent
                        shape = CircleShape
                    }
                    .clip(CircleShape)
                    .background(accent)
                    // A tap on the part above the bar is still a tap on this tab, not on the poster under it.
                    .clickable(remember { MutableInteractionSource() }, indication = null) { tabs.getOrNull(near)?.let(onSelectDestination) }
                    .clearAndSetSemantics { testTag = "nav_ball" },
                contentAlignment = Alignment.Center
            ) {
                Icon(navFills.getValue(tabs[near]), contentDescription = null, tint = onAccent, modifier = Modifier.size(23.dp))
            }
        }
    }
}

/** A label may be a little wider than its slot on narrow phones: it stays centred and whole. */
private fun Modifier.wrapLabel(): Modifier = wrapContentWidth(unbounded = true)
