package com.example.kids

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.model.StreamOption
import com.example.data.remote.NetworkErrors
import com.example.data.remote.TvChannel
import com.example.i18n.Text
import com.example.ui.components.ChannelLogo
import com.example.ui.components.CinePulseVideoPlayer
import com.example.ui.components.PipState
import com.example.ui.components.WinterSnow
import com.example.ui.components.WinterSnowOverlay
import com.example.ui.components.guideSpot
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.viewmodel.playOptions
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/** One button of the remote: a cartoon or a live channel. */
internal class KidsItem(val show: KidsShow?, val channel: TvChannel?) {
    val id: String get() = show?.id ?: channel!!.id
    val label: String get() = show?.label ?: channel!!.name
}

/** Where the links of an item come from; the tests give their own. */
internal typealias KidsLinks = suspend (KidsCopy, Int, Int) -> List<StreamOption>

/** What is on the TV: which cartoon, which episode, from where. Changed in one step. */
private data class OnTv(val at: Int, val episode: Int, val fromMs: Long, val turn: Int)

private const val WATCHED = 0.96f

@Composable
internal fun KidsTv(
    items: List<KidsItem>, start: Int, sound: String, links: KidsLinks = KidsShows::links,
    onHome: () -> Unit, onLock: () -> Unit, onBig: (Boolean) -> Unit, onTurned: (String) -> Unit = {}
) {
    val context = LocalContext.current
    fun begin(at: Int, turn: Int): OnTv {
        val s = items[at].show ?: return OnTv(at, 0, 0L, turn)
        val (ep, ms) = KidsMode.place(context, s.id)
        val last = s.episodes(sound).lastIndex
        return if (ep > last.coerceAtLeast(0)) OnTv(at, 0, 0L, turn) else OnTv(at, ep, ms, turn)
    }
    var now by remember { mutableStateOf(begin(start.coerceIn(items.indices), 0)) }
    val item = items[now.at]
    val episodes = remember(item.id, sound) { item.show?.episodes(sound).orEmpty() }

    LaunchedEffect(item.id) { onTurned(item.id) }

    var link by remember(now) { mutableStateOf<StreamOption?>(null) }
    var others by remember(now) { mutableStateOf<List<StreamOption>>(emptyList()) }
    var failed by remember(now) { mutableStateOf(false) }
    var started by remember(now) { mutableStateOf(false) }
    var offline by remember(now) { mutableStateOf(false) }
    val life = androidx.lifecycle.compose.LocalLifecycleOwner.current
    // How many in a row didn't play: after three the remote waits for the child.
    var misses by remember { mutableIntStateOf(0) }
    val broken = remember(now) { arrayOfNulls<CompletableDeferred<Unit>>(1) }

    fun turnTo(at: Int) { now = begin((at + items.size) % items.size, now.turn + 1) }
    fun step(by: Int) {
        val to = now.episode + by
        if (to in episodes.indices) { now = OnTv(now.at, to, 0L, now.turn + 1); item.show?.let { KidsMode.keepPlace(context, it.id, to, 0L) } }
        else turnTo(now.at + by)
    }

    // The links are tried one after the other, then those of the next upload, until one plays.
    LaunchedEffect(now, sound) {
        val from: List<suspend () -> List<StreamOption>> = item.channel?.let { c -> listOf(suspend { c.playOptions() }) }
            ?: item.show!!.let { s ->
                val e = episodes.getOrNull(now.episode)
                if (e == null) s.copiesFor(sound).map { c -> suspend { links(c, 0, 0) } }
                else (listOf(e) + s.copiesFor(sound).filter { it !== e.copy }.mapNotNull { c ->
                    c.runs.firstOrNull { (season, _, a, b) -> season == e.season && e.number in a..b }?.let { KidsEpisode(e.season, it[1], e.number, c) }
                }).map { x -> suspend { links(x.copy, x.ask, x.number) } }
            }
        for (get in from) {
            val got = withTimeoutOrNull(45_000) {
                try { get() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { emptyList() }
            }.orEmpty()
            others = got
            for (o in got.take(6)) {
                val stop = CompletableDeferred<Unit>()
                broken[0] = stop
                link = o
                // A link that says nothing for half a minute is left too; waiting for the net or for the child to come back doesn't count.
                var waited = 0
                while (!stop.isCompleted && !started && waited < 30) {
                    delay(1_000)
                    val here = life.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
                    offline = here && !NetworkErrors.isOnline(context)
                    if (here && !offline) waited++
                }
                if (started) stop.await()
            }
        }
        link = null
        failed = true
    }
    LaunchedEffect(failed) {
        if (!failed || misses >= 2 || items.size < 2 || !NetworkErrors.isOnline(context)) return@LaunchedEffect
        delay(2_500); misses++; step(1)
    }
    val playing = PipState.videoPlaying
    LaunchedEffect(now, playing) { if (playing && link != null) { started = true; misses = 0 } }

    var part by remember(now) { mutableFloatStateOf(0f) }
    LaunchedEffect(now) {
        while (true) {
            val d = PipState.duration?.invoke() ?: 0L
            if (d > 0L && item.channel == null) part = ((PipState.position?.invoke() ?: 0L).toFloat() / d).coerceIn(0f, 1f)
            delay(500)
        }
    }
    val seek: (Float) -> Unit = { to ->
        val d = PipState.duration?.invoke() ?: 0L
        if (d > 0L && item.channel == null) { PipState.seekBy?.invoke((to * d).toLong() - (PipState.position?.invoke() ?: 0L)); part = to }
    }
    val toggle: () -> Unit = { if (failed) now = now.copy(turn = now.turn + 1) else PipState.togglePlay?.invoke() }

    var forced by rememberSaveable { mutableStateOf(false) }
    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black).testTag("kids_tv")) {
        val big = maxWidth > maxHeight
        LaunchedEffect(forced) { onBig(forced) }
        BackHandler { if (forced) forced = false else onHome() }
        val u = remember(maxWidth) { U((maxWidth.value / 393f).coerceAtMost(1.5f)) }
        val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val side = (maxWidth - u(393)) / 2
        val snow = WinterSnow.on
        var controls by remember { mutableStateOf(true) }
        LaunchedEffect(controls, big, now, playing) { if (big && controls && playing) { delay(4_500); controls = false } }
        val glass = remember { arrayOfNulls<LayoutCoordinates>(1) }

        if (!big) Set(u, top, snow)
        // One player for both ways of holding the phone, so nothing starts again when it is turned.
        Box(
            (if (big) Modifier.fillMaxSize() else Modifier.offset(side + u(32), top + u(104)).size(u(329), u(200)).clip(RoundedCornerShape(u(36))))
                .background(Color.Black).onGloballyPositioned { glass[0] = it }.guideSpot("kids_screen").testTag("kids_screen")
        ) {
            val l = link
            if (l != null) key(now) {
                val was = now; val show = item.show
                CinePulseVideoPlayer(
                    title = "${item.id} ${was.episode} ${was.turn}", stream = l, streams = others, caption = null, captions = emptyList(),
                    initialPositionMs = was.fromMs, isFullscreen = true, onBack = {}, onToggleFullscreen = {},
                    onSelectStream = { link = it }, onSelectCaption = {},
                    onProgressUpdate = { pos, dur ->
                        if (show != null && dur > 0L) {
                            if (pos.toFloat() / dur < WATCHED) KidsMode.keepPlace(context, show.id, was.episode, pos)
                            else KidsMode.keepPlace(context, show.id, if (was.episode < episodes.lastIndex) was.episode + 1 else 0, 0L)
                        }
                    },
                    onStreamExhausted = { _, _ -> broken[0]?.complete(Unit); true },
                    onRefreshStream = { broken[0]?.complete(Unit) },
                    onNextEpisode = if (item.channel == null) ({ step(1) }) else null,
                    bare = true, soundFirst = listOf(sound, "hi", "en").distinct(), modifier = Modifier.fillMaxSize()
                )
            }
            if (!started || failed) Waiting(item, failed || offline, !big || !controls, u)
            Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null, onClickLabel = "Big picture") { if (big) controls = !controls else forced = true })
        }
        if (big) AnimatedVisibility(controls || failed, enter = fadeIn(), exit = fadeOut()) {
            BigControls(items, now.at, item, episodes.getOrNull(now.episode), part, playing, !started && !failed, seek, { step(-1) }, toggle, { step(1) }, { turnTo(it) }, { forced = false; onHome() }, onLock)
        } else {
            if (snow) WinterSnowOverlay(plain = true, white = true, free = { glass[0] })
            Row(Modifier.offset(side + u(46), top + u(312)).width(u(301)).height(u(38)), verticalAlignment = Alignment.CenterVertically) {
                Name(item, episodes.getOrNull(now.episode), u, Modifier.weight(1f).padding(end = u(12)))
                if (item.channel == null) SeekBar(part, u(92), u(8), seek)
                else Text("LIVE", color = Color.White, style = TextStyle(fontFamily = OutfitFontFamily, fontWeight = FontWeight.SemiBold, fontSize = u.text(13)))
            }
            Remote(items, now.at, playing, u, Modifier.offset(side + u(14), top + u(400)).width(u(365)).height(maxHeight - top - u(400)), { turnTo(it) }, { step(-1) }, toggle, { step(1) })
            RoundGlass(Icons.Rounded.Home, "Back to the house", u, onHome, Modifier.padding(start = 14.dp, top = top + 12.dp).testTag("kids_home"))
            RoundGlass(Icons.Rounded.Lock, "For parents", u, onLock, Modifier.align(Alignment.TopEnd).padding(end = 14.dp, top = top + 12.dp))
        }
    }
}

/** The room, and the set without its screen. */
@Composable
private fun Set(u: U, top: Dp, snow: Boolean) = Canvas(Modifier.fillMaxSize()) {
    val k = u.k * density; val y = top.toPx(); val x = (size.width - 393 * k) / 2f
    fun at(a: Int, b: Int) = Offset(x + a * k, y + b * k)
    drawRect(Brush.radialGradient(0f to Color(0xFF2C8F8A), 1f to Color(0xFF0F4A55), center = Offset(size.width / 2, y + 200 * k), radius = size.height * 0.62f))
    listOf(150 to 36, 246 to 32).forEach { (a, b) -> drawLine(Color(0xFFFFE9C9), at(196, 92), at(a, b), 5 * k, StrokeCap.Round); drawCircle(Color(0xFFFFC84A), 7 * k, at(a, b)) }
    drawLine(Color(0xFF6B1016), at(96, 352), at(82, 384), 12 * k, StrokeCap.Round)
    drawLine(Color(0xFF6B1016), at(297, 352), at(311, 384), 12 * k, StrokeCap.Round)
    val box = Size(365 * k, 272 * k); val r = CornerRadius(48 * k)
    for (i in 1..6) drawRoundRect(Color.Black.copy(alpha = 0.05f), at(14, 86) + Offset(-i * 1.5f * k, (8 + i * 2) * k), Size(box.width + i * 3 * k, box.height), r)
    drawRoundRect(Color(0xFFFF9C9E), at(14, 86), box, r)
    drawRoundRect(Brush.verticalGradient(listOf(Color(0xFFFF5A5F), Color(0xFFC2121C)), startY = y + 88 * k, endY = y + 358 * k), at(14, 88), Size(box.width, 270 * k), r)
    drawRoundRect(Color(0xFF4A0A10), at(25, 97), Size(343 * k, 214 * k), CornerRadius(43 * k))
    if (snow) {
        val white = HousePaint(0f)
        snowLedge(x + 50 * k, x + 343 * k, y + 87 * k, 8 * k, white)
    }
}

/** The cartoon's own picture until it plays. */
@Composable
private fun Waiting(item: KidsItem, failed: Boolean, turning: Boolean, u: U) = Box(Modifier.fillMaxSize().background(Color(0xFF10162C)), contentAlignment = Alignment.Center) {
    val s = item.show
    if (s != null) AsyncImage(tmdb(s.wide, 780), null, contentScale = ContentScale.Crop, alignment = BiasAlignment(0f, -0.3f), modifier = Modifier.fillMaxSize())
    else item.channel?.let { ChannelLogo(it.logoCandidates, it.name, Modifier.fillMaxSize(), u(34)) }
    if (!failed && turning) Box(Modifier.size(58.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.45f)), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = Color.White, strokeWidth = 4.dp, modifier = Modifier.size(34.dp))
    } else if (failed) {
        val online = NetworkErrors.isOnline(LocalContext.current)
        Text(
            if (online) "This one isn't playing now. Pick another one." else "No internet", color = Color.White, textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 24.dp).clip(RoundedCornerShape(18.dp)).background(Color.Black.copy(alpha = 0.72f)).padding(horizontal = 18.dp, vertical = 11.dp),
            style = TextStyle(fontFamily = OutfitFontFamily, fontWeight = FontWeight.Medium, fontSize = u.text(16), lineHeight = u.text(24))
        )
    }
}

@Composable
private fun Name(item: KidsItem, e: KidsEpisode?, u: U, modifier: Modifier) = Column(modifier, verticalArrangement = Arrangement.Center) {
    androidx.compose.material3.Text(
        item.label, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
        style = TextStyle(fontFamily = OutfitFontFamily, fontWeight = FontWeight.SemiBold, fontSize = u.text(17), lineHeight = u.text(22))
    )
    if (e != null) Text("Episode ${e.number}", color = Color.White.copy(alpha = 0.85f), maxLines = 1, style = TextStyle(fontFamily = OutfitFontFamily, fontSize = u.text(12), lineHeight = u.text(16)))
}

/** Thin to look at, thick to touch. */
@Composable
private fun SeekBar(part: Float, width: Dp?, thick: Dp, seek: (Float) -> Unit) {
    var drag by remember { mutableStateOf<Float?>(null) }
    Canvas(
        (if (width != null) Modifier.width(width) else Modifier.fillMaxWidth()).height(38.dp)
            .pointerInput(Unit) { detectTapGestures { seek((it.x / size.width).coerceIn(0f, 1f)) } }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(onDragEnd = { drag?.let(seek); drag = null }, onDragCancel = { drag = null }) { c, _ -> c.consume(); drag = (c.position.x / size.width).coerceIn(0f, 1f) }
            }.testTag("kids_seek")
    ) {
        val h = thick.toPx(); val y = (size.height - h) / 2; val p = drag ?: part
        drawRoundRect(Color.Black.copy(alpha = 0.28f), Offset(0f, y), Size(size.width, h), CornerRadius(h / 2))
        if (p > 0f) drawRoundRect(Color.White, Offset(0f, y), Size((size.width * p).coerceAtLeast(h), h), CornerRadius(h / 2))
        if (drag != null) drawCircle(Color.White, h, Offset(size.width * p, size.height / 2))
    }
}

@Composable
private fun RemoteFace(item: KidsItem, chosen: Boolean, size: Dp, ring: Dp, onClick: () -> Unit, modifier: Modifier = Modifier) = Box(
    modifier.size(size).drawBehind {
        val r = this.size.width / 2
        for (i in 1..4) drawCircle(Color.Black.copy(alpha = 0.06f), r + ring.toPx() - i.dp.toPx(), center + Offset(0f, (5 + i).dp.toPx()))
        if (chosen) { drawCircle(Color(0xFFE01822), r + ring.toPx() * 2.1f); drawCircle(Color.White, r + ring.toPx() * 1.2f) } else drawCircle(Color(0xFFFFF6E3), r + ring.toPx())
    }.clip(CircleShape).background(Color(0xFFDDE8F2)).clickable(onClickLabel = item.label, onClick = onClick)
) {
    if (item.show != null) Face(item.show, Modifier.fillMaxSize()) else item.channel?.let { ChannelLogo(it.logoCandidates, it.name, Modifier.fillMaxSize(), size / 6) }
}

@Composable
private fun Remote(items: List<KidsItem>, at: Int, playing: Boolean, u: U, modifier: Modifier, onPick: (Int) -> Unit, onBefore: () -> Unit, onToggle: () -> Unit, onNext: () -> Unit) {
    val shape = RoundedCornerShape(topStart = u(52), topEnd = u(52))
    val below = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val grid = rememberLazyGridState(initialFirstVisibleItemIndex = (at / 3 * 3))
    Box(modifier.clip(shape).background(Color(0xFFFFEFC2)).padding(top = u(3)).clip(shape).background(Brush.verticalGradient(listOf(Color(0xFFFFD45C), Color(0xFFF5A51D))))) {
        LazyVerticalGrid(
            GridCells.Fixed(3), state = grid, modifier = Modifier.fillMaxSize().guideSpot("kids_faces").testTag("kids_faces"),
            contentPadding = PaddingValues(start = u(18), end = u(18), top = u(29), bottom = below + u(100)), verticalArrangement = Arrangement.spacedBy(u(22))
        ) {
            itemsIndexed(items, key = { _, i -> i.id }) { i, it ->
                Box(contentAlignment = Alignment.Center) { RemoteFace(it, i == at, u(92), u(4), { onPick(i) }) }
            }
        }
        Row(
            Modifier.align(Alignment.BottomCenter).padding(start = u(22), end = u(22), bottom = below + u(14)).fillMaxWidth().height(u(64))
                .drawBehind { for (i in 1..5) drawRoundRect(Color(0xFF7A4A00).copy(alpha = 0.07f), Offset(-i.dp.toPx(), i * 1.5.dp.toPx()), Size(size.width + 2 * i.dp.toPx(), size.height), CornerRadius(size.height / 2)) }
                .clip(CircleShape).background(Color(0xFFE0626A)).padding(top = u(2)).clip(CircleShape).background(Color(0xFFC2121C)).padding(horizontal = u(10)).guideSpot("kids_buttons"),
            horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically
        ) { Keys(playing, u(62), u(38), onBefore, onToggle, onNext) }
    }
}

@Composable
private fun Keys(playing: Boolean, touch: Dp, icon: Dp, onBefore: () -> Unit, onToggle: () -> Unit, onNext: () -> Unit, loading: Boolean = false) {
    @Composable fun one(i: ImageVector, name: String, tag: String, f: () -> Unit) = Box(Modifier.size(touch).clip(CircleShape).clickable(onClick = f).testTag(tag), contentAlignment = Alignment.Center) {
        Icon(i, com.example.i18n.tr(name), tint = Color.White, modifier = Modifier.size(icon))
    }
    one(Icons.Rounded.SkipPrevious, "Previous", "kids_before", onBefore)
    if (loading) Box(Modifier.size(touch), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Color.White, strokeWidth = 4.dp, modifier = Modifier.size(icon * 0.85f)) }
    else one(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (playing) "Pause" else "Play", "kids_toggle", onToggle)
    one(Icons.Rounded.SkipNext, "Next", "kids_next", onNext)
}

/** The phone held sideways: the picture fills it, and a tap brings the row of faces. */
@Composable
private fun BigControls(
    items: List<KidsItem>, at: Int, item: KidsItem, e: KidsEpisode?, part: Float, playing: Boolean, loading: Boolean, seek: (Float) -> Unit,
    onBefore: () -> Unit, onToggle: () -> Unit, onNext: () -> Unit, onPick: (Int) -> Unit, onHome: () -> Unit, onLock: () -> Unit
) = Box(Modifier.fillMaxSize()) {
    Box(Modifier.matchParentSize().drawBehind { drawRect(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.35f), 0.25f to Color.Transparent, 0.5f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.66f))) })
    val u = U(1f)
    RoundGlass(Icons.Rounded.Home, "Back to the house", u, onHome, Modifier.align(Alignment.TopStart).padding(start = 22.dp, top = 16.dp))
    Name(item, e, u, Modifier.align(Alignment.TopStart).padding(start = 82.dp, top = 16.dp, end = 90.dp).height(46.dp))
    RoundGlass(Icons.Rounded.Lock, "For parents", u, onLock, Modifier.align(Alignment.TopEnd).padding(end = 22.dp, top = 16.dp))
    Row(
        Modifier.align(BiasAlignment(0f, -0.12f)).width(300.dp).height(72.dp).clip(CircleShape).background(Color(0xFFC2121C).copy(alpha = 0.92f)).padding(horizontal = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically
    ) { Keys(playing, 66.dp, 42.dp, onBefore, onToggle, onNext, loading) }
    Column(Modifier.align(Alignment.BottomCenter).padding(horizontal = 34.dp).padding(bottom = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (item.channel == null) SeekBar(part, null, 8.dp, seek)
        val row = rememberLazyListState(initialFirstVisibleItemIndex = at)
        LazyRow(
            Modifier.fillMaxWidth().height(88.dp).clip(CircleShape).background(Color(0x99101828)).testTag("kids_faces_row"), state = row,
            contentPadding = PaddingValues(horizontal = 18.dp), horizontalArrangement = Arrangement.spacedBy(17.dp), verticalAlignment = Alignment.CenterVertically
        ) { itemsIndexed(items, key = { _, i -> i.id }) { i, it -> RemoteFace(it, i == at, 62.dp, 3.dp, { onPick(i) }) } }
    }
}
