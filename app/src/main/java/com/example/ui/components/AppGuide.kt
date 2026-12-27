package com.example.ui.components

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.i18n.Lang
import com.example.i18n.Text
import com.example.ui.theme.OnAccent
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.ThemeState
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The guide for somebody new: the first time a page is open, a cinema ticket stands beside a
 * button and its light falls on it. Each page shows its own few tickets, once.
 */
object AppGuide {
    class Stop(val spot: String, val title: String, val text: String)

    /** [start]: the page is ready when this is on it. */
    enum class Page(val start: String, val stops: List<Stop>, val kids: Boolean = false) {
        HOME("home_search", listOf(
            Stop("home_search", "Search films", "Type the name of a film, a series or an actor."),
            Stop("home_tabs", "Pick what you like", "Movies, series, anime: each has its own page. Swipe sideways for more."),
            Stop("nav_tv", "Live TV", "Channels for sports, news and drama."),
            Stop("nav_me", "Your page", "Your list, downloads and settings are here.")
        )),
        TITLE("title_list", listOf(
            Stop("title_download", "Download", "Pick the language and quality and keep it on your phone. Watch it without internet."),
            Stop("title_dub", "Dub", "See the other languages of this title and pick yours."),
            Stop("title_list", "My list", "Keep it here to find it again later.")
        )),
        TV("tv_heart", listOf(
            Stop("tv_search", "Find a channel", "Type the name of a channel."),
            Stop("tv_heart", "Favourite channels", "Tap the heart and the channel stays on top.")
        )),
        ME("me_settings", listOf(
            Stop("me_kids", "Kids Mode", "Only cartoons here. A child can't come out without your PIN."),
            Stop("me_list", "My List", "Everything you kept is here."),
            Stop("me_downloads", "Downloads", "All the films and episodes you downloaded are here."),
            Stop("me_settings", "Settings", "Change the theme, language and player here.")
        )),
        KIDS("kids_lock", listOf(
            Stop("kids_window", "Tap a window", "A cartoon lives in every window. Tap one and it plays. More floors are further down."),
            Stop("kids_roof", "TV on the roof", "Cartoon channels, live all day."),
            Stop("kids_hall", "Cinema hall", "Cartoon films. Swipe sideways for more."),
            Stop("kids_sky", "The sun is the clock", "It goes down as the time runs out. At night everybody sleeps and the videos stop."),
            Stop("kids_search", "Find a cartoon", "Type the name of a cartoon or a film."),
            Stop("kids_lock", "For parents", "With your PIN: set the time and the age, or leave Kids.")
        ), kids = true),
        KIDS_TV("kids_faces", listOf(
            Stop("kids_screen", "Big picture", "Tap the TV or turn the phone sideways."),
            Stop("kids_faces", "The remote", "Tap a face and that cartoon plays. Slide up for more."),
            Stop("kids_buttons", "Before, pause, next", "Next plays the following episode.")
        ), kids = true),
        /** Full screen: everything the fingers can do, on one picture. */
        PLAYER("player", emptyList())
    }

    private const val PREFS = "cinedor_guide"
    /** Where the buttons are now, in the window. */
    internal val spots = mutableStateMapOf<String, Rect>()
    internal val movers = HashMap<String, BringIntoViewRequester>()
    /** The full-screen picture is open: the player takes its own buttons away. */
    var overPlayer by mutableStateOf(false)
        internal set
    private var seen by mutableStateOf<Set<String>?>(null)
    /** Nothing is measured before the pages that are still to come are known, or after the last one. */
    val finished: Boolean get() = seen?.let { s -> Page.entries.all { it.name in s || it.kids != com.example.kids.KidsMode.on } } == true

    fun load(context: Context) {
        if (seen == null) seen = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getStringSet("seen", emptySet()).orEmpty().toSet()
    }

    fun toShow(page: Page): Boolean = seen?.contains(page.name) == false

    fun done(context: Context, page: Page) = save(context, seen.orEmpty() + page.name)

    /** Settings › App guide: every page shows its tickets once more. */
    fun again(context: Context) = save(context, emptySet())

    /** The parents' page of Kids: only the pages of Kids. */
    fun againForKids(context: Context) = save(context, seen.orEmpty() - Page.entries.filter { it.kids }.map { it.name }.toSet())

    private fun save(context: Context, s: Set<String>) {
        seen = s
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putStringSet("seen", s).apply()
    }
}

/** A thing the guide can point at. */
@Composable
fun Modifier.guideSpot(name: String): Modifier {
    if (AppGuide.finished) return this
    val mover = remember { BringIntoViewRequester() }
    DisposableEffect(name) {
        AppGuide.movers[name] = mover
        onDispose { if (AppGuide.movers[name] === mover) AppGuide.movers.remove(name) }
    }
    return this.bringIntoViewRequester(mover).then(SpotElement(name))
}

private data class SpotElement(val name: String) : ModifierNodeElement<SpotNode>() {
    override fun create() = SpotNode(name)
    override fun update(node: SpotNode) { if (node.name != name) { node.forget(); node.name = name } }
}

private class SpotNode(var name: String) : Modifier.Node(), GlobalPositionAwareModifierNode {
    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        val r = coordinates.boundsInWindow()
        if (r.width > 1f && r.height > 1f) { if (AppGuide.spots[name] != r) AppGuide.spots[name] = r } else forget()
    }
    override fun onDetach() = forget()
    fun forget() { AppGuide.spots.remove(name) }
}

/**
 * Over every page. [page] = the page that is open and free to be explained, null = none.
 * [afterMs]: how long it is left alone first, so the admin's popups come before the guide.
 */
@Composable
fun AppGuideHost(page: AppGuide.Page?, afterMs: Long = 900L, needsFocus: Boolean = true) {
    val context = LocalContext.current
    val view = LocalView.current
    LaunchedEffect(Unit) { AppGuide.load(context) }
    val wanted = page?.takeIf { AppGuide.toShow(it) }
    var stops by remember(wanted) { mutableStateOf<List<AppGuide.Stop>?>(null) }
    LaunchedEffect(wanted, needsFocus) {
        val p = wanted ?: return@LaunchedEffect
        snapshotFlow { p.start in AppGuide.spots }.first { it }
        delay(afterMs)
        // A popup, a menu or the phone's own question is open: after it. Being covered isn't a state, so it is asked.
        while (needsFocus && !view.hasWindowFocus()) delay(400)
        if (p.start !in AppGuide.spots) snapshotFlow { p.start in AppGuide.spots }.first { it }
        stops = p.stops.filter { it.spot in AppGuide.spots }
    }
    val list = stops
    if (wanted == null || list == null) return

    // The video waits while it is explained, also one that was still loading.
    val playing = PipState.videoPlaying
    var waits by remember(wanted) { mutableStateOf(false) }
    LaunchedEffect(playing) { if (playing) { waits = true; PipState.togglePlay?.invoke() } }
    DisposableEffect(wanted) { onDispose { if (waits && !PipState.videoPlaying && !PipState.inAppMini) PipState.togglePlay?.invoke() } }

    val end = { AppGuide.done(context, wanted) }
    BackHandler { end() }
    // Places on the screen are left and right in every language.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        if (wanted == AppGuide.Page.PLAYER) PlayerGuide(end) else if (list.isNotEmpty()) Tickets(list, end)
    }
}

// ---------------------------------------------------------------------------
// Tickets
// ---------------------------------------------------------------------------

private val Dim = Color(0xFF060508)
private val StubWidth = 72.dp

@Composable
private fun Tickets(stops: List<AppGuide.Stop>, onEnd: () -> Unit) {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    var at by remember { mutableIntStateOf(0) }
    val stop = stops[at.coerceIn(stops.indices)]
    var origin by remember { mutableStateOf(Offset.Zero) }
    var ticket by remember { mutableStateOf(IntSize.Zero) }
    val show = remember { Animatable(0f) }
    val tear = remember { Animatable(0f) }
    val light = remember { Animatable(Rect.Zero, Rect.VectorConverter) }
    var lit by remember { mutableStateOf(false) }

    LaunchedEffect(at) {
        // Something further down a page is brought into view first, clear of the bottom bar.
        val room = with(density) { 190.dp.toPx() }
        withTimeoutOrNull(900) {
            AppGuide.spots[stop.spot]?.let { r -> AppGuide.movers[stop.spot]?.bringIntoView(Rect(0f, -room / 3, r.width, r.height + room / 2)) }
        }
        lit = true
        show.animateTo(1f, tween(320, easing = FastOutSlowInEasing))
    }
    val target = AppGuide.spots[stop.spot]?.translate(-origin.x, -origin.y)
    LaunchedEffect(target, lit) {
        if (target == null || !lit) return@LaunchedEffect
        if (light.value == Rect.Zero) light.snapTo(target) else light.animateTo(target, tween(420, easing = FastOutSlowInEasing))
    }
    val next: () -> Unit = {
        if (!tear.isRunning) scope.launch {
            tear.animateTo(1f, tween(300))
            if (at >= stops.lastIndex) { onEnd(); return@launch }
            show.snapTo(0f); tear.snapTo(0f)
            at++
        }
    }

    BoxWithConstraints(
        Modifier.fillMaxSize().onGloballyPositioned { origin = it.positionInWindow() }
            // Nothing under the guide is touched; a tap on the lit button goes on.
            .pointerInput(stops) { detectTapGestures { if (light.value.inflate(12f).contains(it)) next() } }
            .testTag("app_guide")
    ) {
        val full = Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
        val gap = with(density) { 58.dp.toPx() }
        val edge = with(density) { 16.dp.toPx() }
        val hole = with(density) { spotShape(light.value, this) }
        // The ticket stands under the button, or over it when there is more room there.
        val below = light.value.center.y < full.height * 0.5f
        val x = ((full.width - ticket.width) / 2f).coerceAtLeast(0f)
        val y = (if (below) hole.bottom + gap else hole.top - gap - ticket.height).coerceIn(edge, (full.height - ticket.height - edge).coerceAtLeast(edge))

        Canvas(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
            drawRect(Dim.copy(alpha = 0.76f * if (at == 0) show.value.coerceAtLeast(0f) else 1f))
            if (light.value == Rect.Zero) return@Canvas
            val r = CornerRadius(minOf(hole.height / 2f, 26.dp.toPx()))
            // The edge of the light is soft: a few wider, fainter cuts and glows.
            for (k in 3 downTo 1) {
                val g = k * 1.6.dp.toPx()
                drawRoundRect(Color.Black.copy(alpha = 0.3f), hole.topLeft - Offset(g, g), Size(hole.width + 2 * g, hole.height + 2 * g), CornerRadius(r.x + g), blendMode = BlendMode.DstOut)
            }
            drawRoundRect(Color.Black, hole.topLeft, hole.size, r, blendMode = BlendMode.Clear)
            for (k in 1..7) drawRoundRect(Color.White.copy(alpha = 0.075f), hole.topLeft, hole.size, r, style = Stroke(k * 2.3.dp.toPx()))
            if (ticket.height > 0) beam(hole, x, y, ticket, below, show.value * (1f - tear.value))
        }
        if (light.value != Rect.Zero) Ticket(
            at + 1, stops.size, stop, tear.value, onSkip = onEnd, onNext = next,
            modifier = Modifier
                .offset { IntOffset(x.roundToInt(), (y + (1f - show.value) * (if (below) 26 else -26) * density.density).roundToInt()) }
                .graphicsLayer { alpha = if (ticket.height == 0) 0f else show.value }
                .onSizeChanged { ticket = it }
        )
    }
}

/** A little air around the button; small ones become a circle. */
private fun spotShape(r: Rect, d: Density): Rect = with(d) {
    val a = r.inflate(5.dp.toPx())
    val small = 40.dp.toPx()
    if (a.width < small && a.height < small) Rect(a.center, small / 2) else a
}

/** The light of a projector: narrow at the ticket, as wide as the button at the button. */
private fun DrawScope.beam(hole: Rect, x: Float, y: Float, ticket: IntSize, below: Boolean, alpha: Float) {
    val from = if (below) y else y + ticket.height
    val to = if (below) hole.bottom else hole.top
    if (alpha <= 0f || abs(from - to) < 6.dp.toPx()) return
    val stub = StubWidth.toPx()
    val c = hole.center.x.coerceIn(x + stub + 34.dp.toPx(), x + ticket.width - 34.dp.toPx())
    val half = minOf(hole.width * 0.38f, 74.dp.toPx()).coerceAtLeast(9.dp.toPx())
    // Drawn wide to narrow, so its sides fade out.
    for (k in 0..3) {
        val s = 1f + (1 - k) * 0.12f
        val p = Path().apply {
            moveTo(c - 13.dp.toPx() * s, from); lineTo(c + 13.dp.toPx() * s, from)
            lineTo(hole.center.x + half * s, to); lineTo(hole.center.x - half * s, to); close()
        }
        drawPath(p, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.19f * alpha), Color.White.copy(alpha = 0.045f * alpha)), startY = from, endY = to))
    }
}

@Composable
private fun Ticket(n: Int, of: Int, stop: AppGuide.Stop, tear: Float, onSkip: () -> Unit, onNext: () -> Unit, modifier: Modifier) {
    val p = ThemeState.current
    // Dark glass in the theme's own tone, also in the light themes: it always stands on the dimmed page.
    val top = lerp(p.accent, Color(0xFF120E13), 0.78f)
    val bottom = lerp(p.accent, Color(0xFF0C090D), 0.92f)
    val last = n == of
    Row(modifier.padding(horizontal = 24.dp).widthIn(max = 380.dp).height(IntrinsicSize.Min).testTag("guide_ticket")) {
        Column(
            Modifier.width(StubWidth).fillMaxHeight()
                // "Next" tears it off.
                .graphicsLayer {
                    transformOrigin = TransformOrigin(1f, 1f)
                    rotationZ = -16f * tear; translationX = -size.width * 0.35f * tear; translationY = size.height * 0.3f * tear; alpha = 1f - tear * tear
                }
                .ticketPart(Brush.verticalGradient(listOf(p.accent, p.accentDark)), stub = true),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
        ) {
            androidx.compose.material3.Text(digits("$n"), color = OnAccent, style = TextStyle(fontFamily = OutfitFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 38.sp, lineHeight = 44.sp))
            androidx.compose.material3.Text(digits(com.example.i18n.tr("of $of")), color = OnAccent.copy(alpha = 0.88f), fontSize = 12.sp, maxLines = 1, textAlign = TextAlign.Center)
        }
        Column(
            Modifier.weight(1f).heightIn(min = 128.dp).ticketPart(Brush.linearGradient(listOf(top, bottom)), stub = false)
                .padding(start = 19.dp, end = 16.dp, top = 15.dp, bottom = 13.dp),
            verticalArrangement = Arrangement.Center
        ) {
            Text(stop.title, color = Color.White, style = TextStyle(fontFamily = OutfitFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 18.5.sp, lineHeight = 24.sp), maxLines = 2)
            Spacer(Modifier.height(4.dp))
            Text(stop.text, color = Color.White.copy(alpha = 0.82f), fontSize = 13.5.sp, lineHeight = 19.5.sp)
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!last) Text("Skip it", color = Color.White.copy(alpha = 0.78f), fontSize = 13.5.sp, modifier = Modifier.clip(CircleShape).clickable(onClick = onSkip).padding(vertical = 9.dp, horizontal = 8.dp).offset(x = (-8).dp).testTag("guide_skip"))
                Spacer(Modifier.weight(1f))
                WhitePill(if (last) "Got it" else "Next one", 20.dp, onNext)
            }
        }
    }
}

@Composable
private fun WhitePill(text: String, side: Dp, onClick: () -> Unit) = Text(
    text, color = Color(0xFF17131A), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
    modifier = Modifier.clip(CircleShape).background(Color.White).clickable(onClick = onClick).padding(horizontal = side, vertical = 9.dp).testTag("guide_next")
)

/** Bangla numbers with the Bangla texts. */
private fun digits(s: String): String = if (Lang.code == "bn") s.map { if (it in '0'..'9') '০' + (it - '0') else it }.joinToString("") else s

/** One of the two parts of a ticket: round outside, with half a hole above and below where it is torn. */
private fun Modifier.ticketPart(fill: Brush, stub: Boolean): Modifier = drawWithContent {
    val r = 20.dp.toPx(); val q = 9.dp.toPx(); val w = size.width; val h = size.height
    // Drawn as the left part; the right one is its mirror.
    fun x(v: Float) = if (stub) v else w - v
    fun arc(p: Path, cx: Float, cy: Float, rad: Float, from: Float, sweep: Float) =
        p.arcTo(Rect(Offset(x(cx), cy), rad), if (stub) from else 180f - from, if (stub) sweep else -sweep, false)
    val out = Path().apply {
        moveTo(x(w), h - q)
        arc(this, w, h, q, 270f, -90f)
        lineTo(x(r), h)
        arc(this, r, h - r, r, 90f, 90f)
        lineTo(x(0f), r)
        arc(this, r, r, r, 180f, 90f)
        lineTo(x(w - q), 0f)
        arc(this, w, 0f, q, 180f, -90f)
    }
    drawPath(out, fill)
    drawPath(out, Color.White.copy(alpha = 0.28f), style = Stroke(1.dp.toPx()))
    if (!stub) drawLine(
        Color.White.copy(alpha = 0.55f), Offset(0f, q + 6.dp.toPx()), Offset(0f, h - q - 4.dp.toPx()), 1.8.dp.toPx(), StrokeCap.Round,
        PathEffect.dashPathEffect(floatArrayOf(0.1f, 6.dp.toPx()))
    )
    drawContent()
}

// ---------------------------------------------------------------------------
// Full screen video
// ---------------------------------------------------------------------------

@Composable
private fun PlayerGuide(onEnd: () -> Unit) {
    val show = remember { Animatable(0f) }
    DisposableEffect(Unit) { AppGuide.overPlayer = true; onDispose { AppGuide.overPlayer = false } }
    LaunchedEffect(Unit) { show.animateTo(1f, tween(260)) }
    BoxWithConstraints(
        Modifier.fillMaxSize().graphicsLayer { alpha = show.value }.background(Color(0xFF050508).copy(alpha = 0.74f))
            .pointerInput(Unit) { detectTapGestures { } }.testTag("player_guide"),
        contentAlignment = Alignment.Center
    ) {
        // The phone is still turning.
        if (maxWidth < maxHeight) return@BoxWithConstraints
        val low = maxHeight < 340.dp
        val sides = maxWidth * 0.36f
        Canvas(Modifier.fillMaxSize()) {
            // The two sides that answer to the double tap.
            val r = size.height * 0.95f; val reach = sides.toPx()
            drawCircle(Color.White.copy(alpha = 0.055f), r, Offset(reach - r, size.height / 2))
            drawCircle(Color.White.copy(alpha = 0.055f), r, Offset(size.width - reach + r, size.height / 2))
        }
        Text(
            "Use your fingers", color = Color.White, modifier = Modifier.align(Alignment.TopCenter).padding(top = if (low) 18.dp else 34.dp),
            style = TextStyle(fontFamily = OutfitFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 22.sp)
        )
        val skip = AppSettings.doubleTapSkipSec
        Row(Modifier.fillMaxSize().padding(horizontal = 26.dp), verticalAlignment = Alignment.CenterVertically) {
            SideBar(Icons.Outlined.LightMode, "Brightness", 0.64f, low, Modifier.weight(1f))
            Finger("Back $skip seconds", "Tap twice", Modifier.weight(1.15f)) { taps(-1) }
            if (AppSettings.holdFor2x) Finger("Faster", "Press and hold", Modifier.weight(1f), "2x") { drawCircle(Color.White, 31.dp.toPx()) }
            Finger("Forward $skip seconds", "Tap twice", Modifier.weight(1.15f)) { taps(1) }
            SideBar(Icons.AutoMirrored.Outlined.VolumeUp, "Sound", 0.41f, low, Modifier.weight(1f))
        }
        Box(Modifier.align(Alignment.BottomCenter).padding(bottom = if (low) 16.dp else 32.dp)) { WhitePill("Got it", 36.dp, onEnd) }
    }
}

@Composable
private fun Words(title: String, text: String) {
    androidx.compose.material3.Text(digits(com.example.i18n.tr(title)), color = Color.White, textAlign = TextAlign.Center, maxLines = 2, style = TextStyle(fontFamily = OutfitFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 22.sp))
    Text(text, color = Color.White.copy(alpha = 0.78f), textAlign = TextAlign.Center, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 2.dp))
}

@Composable
private fun SideBar(icon: ImageVector, title: String, part: Float, low: Boolean, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(30.dp))
        Canvas(Modifier.padding(vertical = 8.dp).size(24.dp, if (low) 118.dp else 164.dp)) {
            val x = size.width / 2; val a = 9.dp.toPx(); val line = Stroke(2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            fun tip(y: Float, d: Float) = drawPath(Path().apply { moveTo(x - a, y + a * d); lineTo(x, y); lineTo(x + a, y + a * d) }, Color.White, style = line)
            tip(2.dp.toPx(), 1f); tip(size.height - 2.dp.toPx(), -1f)
            val top = 22.dp.toPx(); val bottom = size.height - top; val w = 6.dp.toPx()
            drawLine(Color.White.copy(alpha = 0.3f), Offset(x, top), Offset(x, bottom), w, StrokeCap.Round)
            drawLine(Color.White, Offset(x, bottom - (bottom - top) * part), Offset(x, bottom), w, StrokeCap.Round)
        }
        Words(title, "Slide up or down")
    }
}

@Composable
private fun Finger(title: String, text: String, modifier: Modifier, inside: String = "", draw: DrawScope.() -> Unit) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(150.dp, 78.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) { draw() }
            if (inside.isNotEmpty()) androidx.compose.material3.Text(inside, color = Color(0xFF17131A), style = TextStyle(fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold, fontSize = 21.sp))
        }
        Spacer(Modifier.height(10.dp))
        Words(title, text)
    }
}

/** Two taps as rings, and arrows to the side the video jumps to. */
private fun DrawScope.taps(side: Int) {
    drawCircle(Color.White, 7.dp.toPx())
    listOf(15f to 0.95f, 26f to 0.5f, 38f to 0.22f).forEach { (r, a) -> drawCircle(Color.White.copy(alpha = a), r.dp.toPx(), style = Stroke(1.6.dp.toPx())) }
    val h = 8.dp.toPx(); val line = Stroke(2.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
    for (k in 0..1) {
        val x = center.x + side * (49 + k * 11).dp.toPx()
        drawPath(Path().apply { moveTo(x, center.y - h); lineTo(x + side * h, center.y); lineTo(x, center.y + h) }, Color.White, style = line)
    }
}
