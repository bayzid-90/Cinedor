package com.example.ui.screens

import com.example.ui.components.SilkWay
import com.example.ui.components.silk
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Subscriptions
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.i18n.Text
import com.example.i18n.tr
import com.example.music.*
import com.example.ui.components.MusicBall
import com.example.ui.components.MusicLook
import com.example.ui.components.MusicTabItem
import com.example.ui.components.MusicWaveMenu
import com.example.ui.components.WaveEdge
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.ThemeState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val menu = listOf(
    MusicTabItem(Icons.Rounded.Home, "Home", "yt_home"), MusicTabItem(Icons.Rounded.MusicNote, "Music", "yt_music"),
    MusicTabItem(Icons.Outlined.Subscriptions, "Channels", "yt_channels"), MusicTabItem(Icons.Outlined.BookmarkBorder, "Saved", "yt_saved")
)

/** The sorts of the Home page, by the name the worker knows them. */
private val cats = listOf(
    "all" to "All", "music" to "Music", "natok" to "Natok", "sports" to "Sports", "gaming" to "Gaming", "news" to "News",
    "comedy" to "Comedy", "cartoon" to "Cartoon", "trailers" to "Trailers", "science" to "Science"
)

/** Frosted glass on the YouTube pages; works on the page's own colour, so nothing behind it has to be blurred. */
internal fun Modifier.frost(shape: Shape): Modifier {
    val dark = ThemeState.current.isDark
    val fill = if (dark) listOf(Color.White.copy(alpha = 0.20f), Color.White.copy(alpha = 0.07f), Color.White.copy(alpha = 0.12f)) else listOf(Color.White.copy(alpha = 0.96f), Color.White.copy(alpha = 0.66f), Color.White.copy(alpha = 0.84f))
    return clip(shape).background(Brush.linearGradient(fill)).border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = if (dark) 0.34f else 1f), Color.White.copy(alpha = if (dark) 0.10f else 0.5f))), shape)
}

@Composable
private fun RoundGlass(icon: ImageVector, label: String, modifier: Modifier = Modifier, size: Dp = 46.dp, onPicture: Boolean = false, onClick: () -> Unit) {
    Box(modifier.size(size).then(if (onPicture) Modifier.clip(CircleShape).background(Color.Black.copy(alpha = 0.28f)) else Modifier).frostIf(!onPicture).then(if (onPicture) Modifier.border(1.dp, Color.White.copy(alpha = 0.36f), CircleShape) else Modifier).clickable(onClick = onClick), Alignment.Center) {
        Icon(icon, label, tint = if (onPicture) Color.White else MusicLook.ink, modifier = Modifier.size(24.dp))
    }
}
private fun Modifier.frostIf(on: Boolean) = if (on) frost(CircleShape) else this

/** The colours of a picture glowing behind the page: a tiny copy drawn large is soft by itself, on every Android. */
@Composable
internal fun Glow(url: String, height: Dp, strength: Float = 0.62f) {
    if (url.isBlank()) return
    val context = LocalContext.current
    AsyncImage(
        remember(url) { coil.request.ImageRequest.Builder(context).data(url).size(16, 9).allowHardware(false).memoryCacheKey("glow_$url").build() }, null,
        Modifier.fillMaxWidth().height(height).graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }.drawWithContent {
            drawContent()
            drawRect(Brush.verticalGradient(0f to Color.Black.copy(alpha = strength), 0.45f to Color.Black.copy(alpha = strength * 0.8f), 1f to Color.Transparent), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
        }, contentScale = ContentScale.Crop, filterQuality = androidx.compose.ui.graphics.FilterQuality.High
    )
}

/** YouTube in the app's own look: videos of every sort, Music, channels and what was kept. */
@Composable
fun YouTubeScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    remember { MusicSource.load(context); YouTubeLibrary.load(context) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var cat by rememberSaveable { mutableStateOf("all") }
    var searching by rememberSaveable { mutableStateOf(false) }
    var channel by remember { mutableStateOf<Track?>(null) }
    var playlist by remember { mutableStateOf<Track?>(null) }
    val lists = remember { mutableStateMapOf<String, List<Track>>() }
    // Back from a channel: the search and the page stand where they were.
    val places = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    LaunchedEffect(searching) { if (!searching) places.removeState("search") }
    // Music has its own page and menu; Back comes here again.
    DisposableEffect(tab == 1) { MusicPage.open = true; onDispose { MusicPage.open = false } }
    // A channel tapped on the page of the running video.
    LaunchedEffect(YouTubePage.channel) { YouTubePage.channel?.let { channel = it; playlist = null; if (tab == 1) tab = 0; YouTubePage.channel = null } }

    suspend fun fetch(c: String, again: Boolean) { val got = MusicSource.videos(c, again); if (got.isNotEmpty() || c !in lists) lists[c] = got }
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(tick) {
        withContext(Dispatchers.Main) {
            fetch("all", false)
            cats.drop(1).filter { lists[it.first].isNullOrEmpty() }.chunked(3).forEach { three -> three.map { launch { fetch(it.first, false) } }.forEach { it.join() } }
        }
    }
    val again = com.example.ui.components.rememberRefresher(cat) { MusicSource.forget(); withContext(Dispatchers.Main) { fetch(cat, true) } }

    fun play(l: List<Track>, t: Track) = MusicStage.play(l, l.indexOfFirst { it.id == t.id }.coerceAtLeast(0))
    fun open(l: List<Track>, t: Track) = when { t.isChannel -> channel = t; t.isPlaylist -> playlist = t; else -> play(l.filter { it.isYouTube }, t) }

    BackHandler(enabled = tab != 1) { when { channel != null -> channel = null; playlist != null -> playlist = null; searching -> searching = false; tab != 0 -> tab = 0; cat != "all" -> cat = "all"; else -> onBack() } }
    if (tab == 1) { MusicScreen { tab = 0 }; return }

    val bottom = (if (MusicStage.open != null) 430.dp else 122.dp) + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    Box(Modifier.fillMaxSize().background(MusicLook.page).testTag("youtube")) {
        when {
            channel != null -> ChannelVideos(channel!!, bottom, { channel = null }, ::play)
            playlist != null -> PlaylistVideos(playlist!!, bottom, { playlist = null }, ::play)
            searching -> places.SaveableStateProvider("search") { VideoSearch(lists["all"].orEmpty(), bottom, { searching = false }, ::open) }
            tab == 0 -> places.SaveableStateProvider("home") { com.example.ui.components.PullRefresh(again, Modifier.fillMaxSize(), top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()) {
                Home(cat, lists, bottom, { cat = it }, onBack, { searching = true }, { lists.remove(cat); MusicSource.forget(); tick++ }, ::play)
            } }
            tab == 2 -> Channels(lists.values.flatten(), bottom, { searching = true }, { tab = 0 }) { channel = it }
            else -> Saved(bottom, { searching = true }, { tab = 0 }, ::play)
        }
        if (!searching || channel != null || playlist != null) Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(bottom = 10.dp), Alignment.Center) {
            MusicWaveMenu(menu, tab) {
                if (it == tab && channel == null && playlist == null && it == 0) { if (cat == "all") scope.launch { again.start() } else cat = "all" }
                channel = null; playlist = null; searching = false; tab = it
            }
        }
    }
}

/** What the page of the running video asks the YouTube page to open. */
internal object YouTubePage { var channel by mutableStateOf<Track?>(null) }

@Composable
private fun Home(cat: String, lists: Map<String, List<Track>>, bottom: Dp, onCat: (String) -> Unit, onBack: () -> Unit, onSearch: () -> Unit, onAgain: () -> Unit, onPlay: (List<Track>, Track) -> Unit) {
    val list = lists[cat]
    val conf = LocalConfiguration.current
    val high = (conf.screenHeightDp * 0.47f).dp.coerceIn(minOf(330.dp, (conf.screenHeightDp * 0.8f).dp), 460.dp) + WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val state = rememberLazyListState()
    LazyColumn(Modifier.fillMaxSize().testTag("yt_list"), state, contentPadding = PaddingValues(bottom = bottom)) {
        item("hero") { Hero(list?.firstOrNull(), if (cat == "all") "Trending" else cats.first { it.first == cat }.second, high, onBack, onSearch) { t -> onPlay(list.orEmpty(), t) } }
        item("cats") {
            val row = rememberLazyListState(cats.indexOfFirst { it.first == cat }.let { (it - 2).coerceAtLeast(0) })
            LazyRow(Modifier.padding(top = 4.dp, bottom = 6.dp).testTag("yt_cats"), row, contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(cats, key = { it.first }) { (code, label) -> CatOrb((if (code == "all") lists[code]?.getOrNull(1) else lists[code]?.firstOrNull())?.cover.orEmpty(), label, code == cat, Modifier.testTag("cat_$code")) { onCat(code) } }
            }
        }
        when {
            list == null -> item("wait") { Waiting() }
            list.isEmpty() -> item("none") { Note("Videos are not loading", "Check your internet and try again.", "Try again", onAgain) }
            cat != "all" -> {
                val rest = list.drop(1)
                if (rest.isNotEmpty()) item("head") { Heading("Popular now") }
                pairs(rest) { onPlay(list, it) }
            }
            else -> {
                item("pop_t") { Heading("Popular now") }
                item("pop") { VideoRow(list.drop(1).take(12)) { onPlay(list, it) } }
                for ((code, label) in cats.drop(1)) lists[code].orEmpty().takeIf { it.isNotEmpty() }?.let { l ->
                    item("t_$code") { Heading(label, "See all") { onCat(code) } }
                    item("r_$code") { VideoRow(l.take(12)) { onPlay(l, it) } }
                }
                if (list.size > 13) { item("more_t") { Heading("More videos") }; pairs(list.drop(13)) { onPlay(list, it) } }
            }
        }
    }
    var shown by rememberSaveable { mutableStateOf(cat) }
    LaunchedEffect(cat) { if (shown != cat) { shown = cat; state.scrollToItem(0) } }
}

/** The first video: its picture cut by the wave, the ball on the wave plays it. */
@Composable
private fun Hero(t: Track?, sort: String, high: Dp, onBack: () -> Unit, onSearch: () -> Unit, onPlay: (Track) -> Unit) {
    Box(Modifier.fillMaxWidth().height(high + 10.dp).testTag("yt_hero")) {
        Box(Modifier.fillMaxWidth().height(high).clip(WaveEdge(8.dp)).background(MusicLook.ribbon))
        Box(Modifier.fillMaxWidth().height(high).clip(WaveEdge()).background(MusicLook.ribbon).then(if (t != null) Modifier.clickable { onPlay(t) } else Modifier)) {
            if (t != null) AsyncImage(t.cover, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.55f), 0.3f to Color.Transparent, 0.45f to Color.Transparent, 0.95f to Color.Black.copy(alpha = 0.85f))))
            if (t != null) Column(Modifier.align(Alignment.BottomStart).padding(start = 20.dp, end = 96.dp, bottom = 100.dp)) {
                Box(Modifier.clip(CircleShape).background(Color.Black.copy(alpha = 0.3f)).border(1.dp, Color.White.copy(alpha = 0.36f), CircleShape).padding(horizontal = 13.dp, vertical = 5.dp)) { Text(sort, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium) }
                val n = t.title.length + if (high < 380.dp) 22 else 0
                androidx.compose.material3.Text(
                    t.title, color = Color.White, fontFamily = OutfitFontFamily, fontWeight = FontWeight.SemiBold, maxLines = if (high < 380.dp) 2 else 3, overflow = TextOverflow.Ellipsis,
                    fontSize = when { n <= 28 -> 29.sp; n <= 50 -> 23.sp; else -> 19.sp }, lineHeight = when { n <= 28 -> 34.sp; n <= 50 -> 28.sp; else -> 24.sp }, modifier = Modifier.padding(top = 9.dp)
                )
                androidx.compose.material3.Text(under(t), color = Color.White.copy(alpha = 0.9f), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 5.dp))
            }
        }
        Box(Modifier.statusBarsPadding().fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 10.dp), Alignment.Center) {
            androidx.compose.material3.Text("YouTube", color = Color.White, fontFamily = OutfitFontFamily, fontWeight = FontWeight.Medium, fontSize = 22.sp)
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { RoundGlass(Icons.AutoMirrored.Rounded.ArrowBack, "Back", onPicture = true, onClick = onBack); RoundGlass(Icons.Rounded.Search, "Search", onPicture = true, onClick = onSearch) }
        }
        if (t != null) Ball(76.dp, Modifier.align(Alignment.BottomEnd).padding(end = 26.dp, bottom = 34.dp)) { onPlay(t) }
    }
}

/** The shiny ball with a ring round it. */
@Composable
private fun Ball(size: Dp, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(modifier.size(size + 12.dp).border(1.5.dp, MusicLook.accent.copy(alpha = 0.6f), CircleShape).padding(1.5.dp).background(MusicLook.bottom, CircleShape), Alignment.Center) {
        MusicBall(Icons.Rounded.PlayArrow, "Play", size, onClick = onClick)
    }
}

@Composable
private fun CatOrb(picture: String, label: String, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.silk(SilkWay.SIDE).width(68.dp).clip(RoundedCornerShape(24.dp)).clickable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(66.dp).clip(CircleShape).background(if (on) MusicLook.ball else Brush.linearGradient(listOf(Color.White.copy(alpha = 0.5f), Color.White.copy(alpha = 0.12f), Color.White.copy(alpha = 0.34f)))).padding(4.dp)) {
            Box(Modifier.fillMaxSize().clip(CircleShape).background(MusicLook.ribbon)) {
                if (picture.isNotBlank()) AsyncImage(picture, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                // The light on the glass.
                Box(Modifier.fillMaxSize().drawWithContent {
                    drawRect(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.5f), Color.Transparent), Offset(size.width * .4f, 0f), size.width * .62f))
                    drawRect(Brush.radialGradient(0.62f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.42f), center = Offset(size.width / 2, size.height / 2), radius = size.width / 2))
                })
            }
        }
        Text(label, color = if (on) MusicLook.accent else MusicLook.sub, fontSize = 13.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 7.dp, bottom = 3.dp))
    }
}

/** "Sony Pictures · 31M views". */
internal fun under(t: Track) = listOf(t.artist, if (t.plays > 0) tr(shortNumber(t.plays) + " views") else "").filter { it.isNotBlank() }.joinToString(" · ")

@Composable
private fun Heading(text: String, action: String? = null, onAction: () -> Unit = {}) {
    Row(Modifier.silk().fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 12.dp, bottom = 6.dp).heightIn(min = 34.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, color = MusicLook.ink, fontFamily = OutfitFontFamily, fontSize = 20.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
        if (action != null) Text(action, color = MusicLook.accent, fontSize = 15.sp, fontWeight = FontWeight.Medium, modifier = Modifier.clip(CircleShape).clickable(onClick = onAction).padding(horizontal = 10.dp, vertical = 7.dp))
    }
}

@Composable
private fun Picture(t: Track, modifier: Modifier, shape: Shape = RoundedCornerShape(24.dp)) {
    Box(modifier.shadow(8.dp, shape).clip(shape).background(MusicLook.ribbon).border(1.dp, Color.White.copy(alpha = 0.16f), shape)) {
        AsyncImage(t.cover, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        if (t.isPlaylist) Row(Modifier.align(Alignment.BottomEnd).padding(8.dp).clip(RoundedCornerShape(9.dp)).background(Color.Black.copy(alpha = 0.66f)).padding(horizontal = 7.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.AutoMirrored.Rounded.PlaylistPlay, null, tint = Color.White, modifier = Modifier.size(16.dp)); androidx.compose.material3.Text(" ${t.durationSec}", color = Color.White, fontSize = 12.5.sp)
        } else if (t.durationSec > 0) androidx.compose.material3.Text(clock(t.durationSec * 1000L), color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp).clip(RoundedCornerShape(9.dp)).background(Color.Black.copy(alpha = 0.66f)).padding(horizontal = 7.dp, vertical = 3.dp))
    }
}

@Composable
private fun VideoRow(l: List<Track>, onPlay: (Track) -> Unit) = LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(13.dp)) {
    items(l, key = { it.id }) { t -> VideoTile(t, Modifier.width(236.dp)) { onPlay(t) } }
}

@Composable
private fun VideoTile(t: Track, modifier: Modifier, ratio: Float = 16f / 9f, onClick: () -> Unit) {
    Column(modifier.silk(SilkWay.SIDE).clip(RoundedCornerShape(24.dp)).clickable(onClick = onClick)) {
        Picture(t, Modifier.fillMaxWidth().aspectRatio(ratio))
        androidx.compose.material3.Text(t.title, color = MusicLook.ink, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 7.dp, end = 7.dp, top = 8.dp))
        androidx.compose.material3.Text(under(t), color = MusicLook.sub, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 7.dp, end = 7.dp, top = 2.dp, bottom = 8.dp))
    }
}

private fun LazyListScope.pairs(l: List<Track>, tag: String = "p", onPlay: (Track) -> Unit) {
    items(l.chunked(2), key = { "${tag}_" + it.first().id }) { two ->
        Row(Modifier.padding(horizontal = 14.dp, vertical = 5.dp), Arrangement.spacedBy(12.dp)) { two.forEach { t -> VideoTile(t, Modifier.weight(1f)) { onPlay(t) } }; if (two.size == 1) Spacer(Modifier.weight(1f)) }
    }
}

/** A video lying in a bar of glass. [next]: the one that comes now has a ball. */
@Composable
private fun GlassRow(t: Track, next: Boolean = false, onClick: () -> Unit) {
    Row(Modifier.silk().padding(horizontal = 14.dp, vertical = 4.5.dp).fillMaxWidth().frost(RoundedCornerShape(26.dp)).clickable(onClick = onClick).padding(7.dp), verticalAlignment = Alignment.CenterVertically) {
        Picture(t, Modifier.size(128.dp, 72.dp), RoundedCornerShape(20.dp))
        Column(Modifier.weight(1f).padding(horizontal = 11.dp)) {
            androidx.compose.material3.Text(t.title, color = MusicLook.ink, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            androidx.compose.material3.Text(under(t), color = MusicLook.sub, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
        }
        if (next) MusicBall(Icons.Rounded.PlayArrow, "Play the next video", 42.dp, Modifier.padding(end = 0.dp), iconSize = 22.dp, onClick = onClick)
    }
}

@Composable
private fun Waiting() = Box(Modifier.fillMaxWidth().height(200.dp), Alignment.Center) { CircularProgressIndicator(color = MusicLook.accent) }

@Composable
private fun Note(title: String, body: String, button: String? = null, onButton: () -> Unit = {}) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 36.dp, vertical = 26.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, color = MusicLook.ink, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        Text(body, color = MusicLook.sub, fontSize = 14.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
        if (button != null) Box(Modifier.padding(top = 16.dp).height(46.dp).clip(CircleShape).background(MusicLook.ball).clickable(onClick = onButton).padding(horizontal = 26.dp), Alignment.Center) { Text(button, color = MusicLook.onAccent, fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
    }
}

@Composable
private fun Face(t: Track, size: Dp) = Box(Modifier.size(size).clip(CircleShape).background(MusicLook.ribbon), Alignment.Center) {
    androidx.compose.material3.Text((if (t.isChannel) t.title else t.artist).trim().take(1).uppercase(), color = Color.White, fontSize = (size.value * 0.42f).sp, fontWeight = FontWeight.SemiBold)
    if (t.face.isNotBlank()) AsyncImage(t.face, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
}

@Composable
private fun FollowPill(c: Track) {
    val context = LocalContext.current; val on = YouTubeLibrary.follows(c.channelId)
    Row(
        Modifier.height(46.dp).then(if (on) Modifier.frost(CircleShape) else Modifier.clip(CircleShape).background(MusicLook.ball)).clickable { YouTubeLibrary.toggleFollow(context, c.channel()) }.padding(start = 13.dp, end = 17.dp).testTag("yt_follow"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val ink = if (on) MusicLook.ink else MusicLook.onAccent
        Icon(if (on) Icons.Rounded.Check else Icons.Rounded.Add, null, tint = ink, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(5.dp))
        Text(if (on) "Following" else "Follow", color = ink, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

/** A page's name between Back and Search. */
@Composable
private fun Head(title: String, onBack: () -> Unit, onSearch: (() -> Unit)?) = Box(Modifier.statusBarsPadding().fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 8.dp), Alignment.Center) {
    Text(title, color = MusicLook.ink, fontFamily = OutfitFontFamily, fontWeight = FontWeight.Medium, fontSize = 22.sp, maxLines = 1)
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { RoundGlass(Icons.AutoMirrored.Rounded.ArrowBack, "Back", onClick = onBack); if (onSearch != null) RoundGlass(Icons.Rounded.Search, "Search", onClick = onSearch) }
}

@Composable
private fun Channels(known: List<Track>, bottom: Dp, onSearch: () -> Unit, onBack: () -> Unit, onOpen: (Track) -> Unit) {
    val mine = YouTubeLibrary.channels
    val more = remember(known, mine) { known.filter { it.channelId.isNotBlank() && it.face.isNotBlank() && !YouTubeLibrary.follows(it.channelId) }.distinctBy { it.channelId }.sortedByDescending { it.followers }.take(30).map { it.channel() } }
    LazyColumn(Modifier.fillMaxSize().testTag("yt_channel_list"), contentPadding = PaddingValues(bottom = bottom)) {
        item("head") { Head("Channels", onBack, onSearch) }
        if (mine.isEmpty()) item("none") { Note("You follow no channel yet", "Tap Follow under a video to keep its channel here.") }
        else { item("mine") { Heading("Following") }; items(mine, key = { "m_" + it.id }) { ChannelRow(it) { onOpen(it) } } }
        if (more.isNotEmpty()) { item("more") { Heading("Popular channels") }; items(more, key = { "c_" + it.id }) { ChannelRow(it) { onOpen(it) } } }
    }
}

@Composable
private fun ChannelRow(c: Track, onOpen: () -> Unit) {
    Row(Modifier.silk().padding(horizontal = 14.dp, vertical = 4.5.dp).fillMaxWidth().frost(CircleShape).clickable(onClick = onOpen).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Face(c, 48.dp)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            androidx.compose.material3.Text(if (c.isChannel) c.title else c.artist, color = MusicLook.ink, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (c.followers > 0) androidx.compose.material3.Text(tr(shortNumber(c.followers) + " followers"), color = MusicLook.sub, fontSize = 13.sp, maxLines = 1)
        }
        if (c.channelId.isNotBlank()) FollowPill(c)
    }
}

@Composable
private fun Saved(bottom: Dp, onSearch: () -> Unit, onBack: () -> Unit, onPlay: (List<Track>, Track) -> Unit) {
    val context = LocalContext.current; val lib = YouTubeLibrary
    LazyColumn(Modifier.fillMaxSize().testTag("yt_saved_list"), contentPadding = PaddingValues(bottom = bottom)) {
        item("head") { Head("Saved", onBack, onSearch) }
        if (lib.saved.isEmpty() && lib.liked.isEmpty() && lib.recent.isEmpty()) item("none") { Note("Nothing here yet", "Videos you save, like or watch stay here, on this phone.") }
        if (lib.saved.isNotEmpty()) { item("s") { Heading("Watch later") }; items(lib.saved, key = { "s_" + it.id }) { t -> GlassRow(t) { onPlay(lib.saved, t) } } }
        if (lib.liked.isNotEmpty()) { item("l") { Heading("Liked videos") }; item("lr") { VideoRow(lib.liked) { onPlay(lib.liked, it) } } }
        if (lib.recent.isNotEmpty()) { item("r") { Heading("Recent", "Clear") { lib.clearRecent(context) } }; pairs(lib.recent, "r") { onPlay(lib.recent, it) } }
    }
}

@Composable
private fun ChannelVideos(of: Track, bottom: Dp, onBack: () -> Unit, onPlay: (List<Track>, Track) -> Unit) {
    var got by remember(of.channelId) { mutableStateOf<Pair<Track?, List<Track>>?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(of.channelId, tick) { withContext(Dispatchers.Main) { got = null; got = MusicSource.channel(of.channelId) } }
    val c = got?.first ?: of; val l = got?.second
    LazyColumn(Modifier.fillMaxSize().testTag("yt_channel"), contentPadding = PaddingValues(bottom = bottom)) {
        item("head") {
            Box(Modifier.fillMaxWidth()) {
                Glow(l?.firstOrNull()?.cover?.ifBlank { null } ?: c.face, 300.dp)
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Head("Channel", onBack, null)
                    Box(Modifier.size(116.dp).clip(CircleShape).background(MusicLook.ball).padding(4.dp), Alignment.Center) { Face(c, 108.dp) }
                    androidx.compose.material3.Text(if (c.isChannel) c.title else c.artist, color = MusicLook.ink, fontFamily = OutfitFontFamily, fontSize = 27.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 24.dp).padding(top = 12.dp))
                    if (c.followers > 0) androidx.compose.material3.Text(tr(shortNumber(c.followers) + " followers"), color = MusicLook.sub, fontSize = 14.sp, modifier = Modifier.padding(top = 3.dp))
                    Spacer(Modifier.height(12.dp)); FollowPill(c); Spacer(Modifier.height(10.dp))
                }
            }
        }
        when {
            l == null -> item("wait") { Waiting() }
            l.isEmpty() -> item("none") { Note("Videos are not loading", "Check your internet and try again.", "Try again") { MusicSource.forget(); tick++ } }
            else -> { item("t") { Heading("New videos") }; pairs(l) { onPlay(l, it) } }
        }
    }
}

@Composable
private fun PlaylistVideos(of: Track, bottom: Dp, onBack: () -> Unit, onPlay: (List<Track>, Track) -> Unit) {
    var l by remember(of.id) { mutableStateOf<List<Track>?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(of.id, tick) { withContext(Dispatchers.Main) { l = null; l = MusicSource.listVideos(of.streamUrl.removePrefix("pl:")) } }
    LazyColumn(Modifier.fillMaxSize().testTag("yt_playlist"), contentPadding = PaddingValues(bottom = bottom)) {
        item("head") { Head("Playlist", onBack, null) }
        item("name") { androidx.compose.material3.Text(of.title, color = MusicLook.ink, fontFamily = OutfitFontFamily, fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 10.dp)) }
        val all = l
        when {
            all == null -> item("wait") { Waiting() }
            all.isEmpty() -> item("none") { Note("Videos are not loading", "Check your internet and try again.", "Try again") { MusicSource.forget(); tick++ } }
            else -> itemsIndexed(all, key = { _, t -> t.id }) { i, t -> GlassRow(t, i == 0) { onPlay(all, t) } }
        }
    }
}

@Composable
private fun VideoSearch(popular: List<Track>, bottom: Dp, onBack: () -> Unit, onOpen: (List<Track>, Track) -> Unit) {
    var words by rememberSaveable { mutableStateOf("") }
    var type by rememberSaveable { mutableStateOf("video") }
    var go by rememberSaveable { mutableIntStateOf(0) }
    var found by remember { mutableStateOf<List<Track>?>(emptyList()) }
    val focus = remember { FocusRequester() }; val keys = LocalFocusManager.current
    LaunchedEffect(Unit) { if (words.isBlank()) runCatching { focus.requestFocus() } }
    // A new search costs one of the day's searches: it starts with the search key, or when the writing has clearly stopped.
    LaunchedEffect(words, type, go) {
        val q = words.trim()
        if (q.length < 2) { found = emptyList(); return@LaunchedEffect }
        delay(if (go > 0) 50 else 1600)
        withContext(Dispatchers.Main) { found = null; found = MusicSource.find(q, type) }
    }
    val blank = words.trim().length < 2; val l = if (blank) popular else found
    Box(Modifier.fillMaxSize()) {
        Glow(l?.firstOrNull()?.cover.orEmpty(), 420.dp, 0.45f)
        Column(Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                RoundGlass(Icons.AutoMirrored.Rounded.ArrowBack, "Back", onClick = onBack)
                Row(Modifier.padding(start = 10.dp).weight(1f).height(50.dp).frost(CircleShape).padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Search, null, tint = MusicLook.ink, modifier = Modifier.size(21.dp)); Spacer(Modifier.width(9.dp))
                    BasicTextField(
                        words, { words = it.take(80); go = 0 }, Modifier.weight(1f).focusRequester(focus).testTag("yt_search"), singleLine = true,
                        textStyle = TextStyle(color = MusicLook.ink, fontSize = 16.sp), cursorBrush = SolidColor(MusicLook.accent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { keys.clearFocus(); go++ }),
                        decorationBox = { inner -> if (words.isEmpty()) Text("Search YouTube", color = MusicLook.sub, fontSize = 16.sp, maxLines = 1); inner() }
                    )
                    if (words.isNotEmpty()) Box(Modifier.size(42.dp).clip(CircleShape).clickable { words = "" }, Alignment.Center) { Icon(Icons.Rounded.Close, "Clear", tint = MusicLook.ink, modifier = Modifier.size(20.dp)) }
                }
            }
            if (!blank) Row(Modifier.padding(start = 16.dp, bottom = 10.dp), Arrangement.spacedBy(8.dp)) {
                for ((code, label) in listOf("video" to "Videos", "channel" to "Channels", "playlist" to "Playlists")) Box(
                    Modifier.height(40.dp).then(if (code == type) Modifier.clip(CircleShape).background(MusicLook.ball) else Modifier.frost(CircleShape)).clickable { type = code; go++ }.padding(horizontal = 17.dp).testTag("find_$code"), Alignment.Center
                ) { Text(label, color = if (code == type) MusicLook.onAccent else MusicLook.ink, fontSize = 15.sp, fontWeight = FontWeight.Medium) }
            }
            when {
                l == null -> Waiting()
                l.isEmpty() && !blank -> Note("Nothing found", "Try other words, or try again a little later.", "Try again") { MusicSource.forget(); go++ }
                l.isNotEmpty() && l[0].isChannel -> LazyColumn(Modifier.testTag("yt_found"), contentPadding = PaddingValues(bottom = bottom)) { items(l, key = { it.id }) { c -> ChannelRow(c) { keys.clearFocus(); onOpen(l, c) } } }
                else -> LazyVerticalStaggeredGrid(
                    StaggeredGridCells.Fixed(2), Modifier.fillMaxSize().testTag("yt_found"), contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = bottom),
                    verticalItemSpacing = 10.dp, horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    itemsIndexed(l, key = { _, t -> t.id }, span = { i, _ -> if (i == 0) StaggeredGridItemSpan.FullLine else StaggeredGridItemSpan.SingleLane }) { i, t ->
                        val open = { keys.clearFocus(); onOpen(l, t) }
                        if (i == 0) Wide(t, open) else VideoTile(t, Modifier.fillMaxWidth(), if (i % 4 < 2) 1.5f else 1.2f, open)
                    }
                }
            }
        }
    }
}

/** The first of what was found, large. */
@Composable
private fun Wide(t: Track, onClick: () -> Unit) {
    val shape = RoundedCornerShape(30.dp)
    Box(Modifier.fillMaxWidth().aspectRatio(1.85f).shadow(12.dp, shape).clip(shape).background(MusicLook.ribbon).border(1.dp, Color.White.copy(alpha = 0.2f), shape).clickable(onClick = onClick)) {
        AsyncImage(t.cover, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.4f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.86f))))
        Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 18.dp, end = 16.dp, bottom = 15.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 10.dp)) {
                androidx.compose.material3.Text(t.title, color = Color.White, fontSize = 17.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                androidx.compose.material3.Text(under(t), color = Color.White.copy(alpha = 0.86f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
            }
            MusicBall(Icons.Rounded.PlayArrow, "Play", 52.dp, onClick = onClick)
        }
    }
}

/**
 * The page of the running video. [player] is YouTube's own player: it stands at the top and nothing lies on it.
 * [note]: what is wrong with the video, if something is.
 */
@Composable
internal fun VideoPage(t: Track, note: String?, upNext: List<Track>, onPick: (Track) -> Unit, player: @Composable () -> Unit) {
    val context = LocalContext.current; val lib = YouTubeLibrary
    remember { lib.load(context) }
    fun send(i: android.content.Intent) { runCatching { context.startActivity(i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) } }
    val link = "https://youtu.be/${t.youTubeId}"
    BoxWithConstraints(Modifier.fillMaxSize().background(MusicLook.page).pointerInput(Unit) { detectTapGestures { } }.testTag("video_page")) {
        val w = minOf(maxWidth - 24.dp, 680.dp, (maxHeight * 0.5f) * 16f / 9f)
        Glow(t.cover, 440.dp)
        Column(Modifier.fillMaxSize().statusBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 12.dp), Arrangement.spacedBy(10.dp)) {
                RoundGlass(Icons.Rounded.KeyboardArrowDown, "Close") { MusicStage.shrink() }
                Spacer(Modifier.weight(1f))
                RoundGlass(Icons.Rounded.PictureInPictureAlt, "Small window") { MusicStage.shrink() }
                RoundGlass(Icons.Rounded.Fullscreen, "Full screen") { MusicStage.full = true }
            }
            Box(Modifier.size(w, (w * 9f / 16f).coerceAtLeast(YT_LEAST)).shadow(20.dp, RoundedCornerShape(28.dp)).clip(RoundedCornerShape(28.dp)).background(Color.Black)) { player() }
            LazyColumn(Modifier.weight(1f).widthIn(max = 700.dp).testTag("video_next"), contentPadding = PaddingValues(bottom = 16.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding())) {
                item("name") {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp).padding(top = 15.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        val n = t.title.length
                        androidx.compose.material3.Text(t.title, color = MusicLook.ink, fontFamily = OutfitFontFamily, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis, fontSize = if (n <= 30) 24.sp else if (n <= 60) 20.sp else 17.5.sp, lineHeight = if (n <= 30) 30.sp else if (n <= 60) 26.sp else 23.sp)
                        val facts = listOf(if (t.plays > 0) tr(shortNumber(t.plays) + " views") else "", tr(agoOf(t.date))).filter { it.isNotBlank() }.joinToString(" · ")
                        if (note != null) {
                            Text(note, color = MusicLook.accent, fontSize = 15.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
                            Box(Modifier.padding(top = 10.dp).height(44.dp).clip(CircleShape).background(MusicLook.ball).clickable { send(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(link))) }.padding(horizontal = 22.dp).testTag("yt_open"), Alignment.Center) { Text("Open in YouTube", color = MusicLook.onAccent, fontSize = 15.sp, fontWeight = FontWeight.Medium) }
                        } else if (facts.isNotBlank()) androidx.compose.material3.Text(facts, color = MusicLook.sub, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
                    }
                }
                item("channel") {
                    Spacer(Modifier.height(10.dp))
                    ChannelRow(t) { if (t.channelId.isNotBlank()) { YouTubePage.channel = t.channel(); MusicStage.shrink() } }
                }
                item("do") {
                    Row(Modifier.fillMaxWidth().padding(top = 12.dp), Arrangement.spacedBy(44.dp, Alignment.CenterHorizontally)) {
                        Act(if (lib.isLiked(t)) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, "Like", lib.isLiked(t)) { lib.toggleLiked(context, t) }
                        Act(if (lib.isSaved(t)) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder, "Save", lib.isSaved(t)) { lib.toggleSaved(context, t) }
                        Act(Icons.Rounded.Share, "Share", false) { send(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, t.title + "\n" + link), null)) }
                    }
                }
                if (upNext.isNotEmpty()) {
                    item("next_t") { Heading("Up next") }
                    itemsIndexed(upNext, key = { i, v -> "${v.id}_$i" }) { i, v -> GlassRow(v, i == 0) { onPick(v) } }
                }
            }
        }
    }
}

@Composable
private fun Act(icon: ImageVector, label: String, on: Boolean, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(56.dp).then(if (on) Modifier.clip(CircleShape).background(MusicLook.ball) else Modifier.frost(CircleShape)).clickable(onClick = onClick).testTag("act_$label"), Alignment.Center) { Icon(icon, label, tint = if (on) MusicLook.onAccent else MusicLook.ink, modifier = Modifier.size(25.dp)) }
        Text(label, color = MusicLook.sub, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
    }
}

/** While it is shown the phone lies on its side (if the button was pressed) and the system's bars are away. */
@Composable
internal fun WholeScreen() {
    val activity = LocalContext.current as? android.app.Activity ?: return
    val turned = MusicStage.full
    DisposableEffect(turned) {
        if (turned) activity.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        val w = activity.window; val bars = androidx.core.view.WindowCompat.getInsetsController(w, w.decorView)
        bars.systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
        onDispose {
            if (turned) activity.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            bars.show(androidx.core.view.WindowInsetsCompat.Type.systemBars())
        }
    }
}
