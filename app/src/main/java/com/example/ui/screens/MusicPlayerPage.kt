package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import coil.compose.AsyncImage
import com.example.i18n.Text
import com.example.music.MusicLibrary
import com.example.music.MusicPlayer
import com.example.music.Track
import com.example.music.isYouTube
import com.example.ui.components.MusicLook
import com.example.ui.components.CapsuleRow
import com.example.ui.components.PetalSeek
import com.example.ui.components.capsule
import com.example.ui.components.capsulePicture
import com.example.ui.theme.OutfitFontFamily

/** What the rest of the app needs to know: Music has its own menu, and nothing may lie over its player. */
object MusicPage {
    var open by mutableStateOf(false)
    /** The big page of a free song. */
    var free by mutableStateOf(false)
    /** Set by the activity: Android's floating window with the free song that is on. */
    var floating: (() -> Unit)? = null
    /** Set by the app: looks for a song's film on the servers and opens it. */
    var openFilm: ((com.example.data.model.MediaItem) -> Unit)? = null
    val playing: Boolean get() = free || com.example.music.MusicStage.big
}

internal fun clock(ms: Long): String { val s = (ms / 1000).coerceAtLeast(0); return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60) }

/** A song that goes on while the person looks around: the same capsule a film has. */
@Composable
internal fun MusicCapsule(
    track: Track, playing: Boolean, busy: Boolean, positionMs: Long, durationMs: Long, note: String?,
    onToggle: () -> Unit, onOpen: () -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier, tag: String = "music_mini"
) = Box(modifier.padding(horizontal = 20.dp).capsule(true, tag, onClose)) {
    SongPicture(track.cover, Modifier.align(Alignment.CenterStart).capsulePicture())
    val line = note ?: listOf(track.artist, com.example.ui.components.MiniPlayer.left(positionMs, durationMs)).filter { it.isNotBlank() }.joinToString(" · ")
    CapsuleRow(track.title, line, if (durationMs > 0) positionMs.toFloat() / durationMs else 0f, playing, busy, onToggle, onOpen, onClose, Modifier.matchParentSize())
}

/** YouTube wants no player smaller than 200 x 200. */
internal val YT_LEAST = 202.dp

/**
 * YouTube's video of the small song: over the capsule, until it is pulled somewhere else by the strip under it
 * (the video itself is YouTube's). [low]: the room the capsule and the menu take at the bottom, [high] at the top.
 */
@Composable
internal fun BoxWithConstraintsScope.MusicFloatingVideo(high: Dp, low: Dp, atTop: Boolean, video: @Composable () -> Unit) {
    val density = androidx.compose.ui.platform.LocalDensity.current
    val w = YT_LEAST + 8.dp; val h = YT_LEAST + 4.dp + 24.dp
    val left = with(density) { 6.dp.toPx() }; val right = with(density) { (maxWidth - w - 6.dp).toPx() }.coerceAtLeast(left)
    val top = with(density) { high.toPx() }; val end = with(density) { (maxHeight - low - h).toPx() }.coerceAtLeast(top)
    var spot by remember(atTop) { mutableStateOf<androidx.compose.ui.geometry.Offset?>(null) }
    fun inside(o: androidx.compose.ui.geometry.Offset) = androidx.compose.ui.geometry.Offset(o.x.coerceIn(left, right), o.y.coerceIn(top, end))
    val at = inside(spot ?: androidx.compose.ui.geometry.Offset(right - with(density) { 14.dp.toPx() }, if (atTop) top else end))
    val now by rememberUpdatedState(at); val fit by rememberUpdatedState(::inside)
    val shape = RoundedCornerShape(24.dp)
    Column(
        Modifier.offset { androidx.compose.ui.unit.IntOffset(at.x.toInt(), at.y.toInt()) }.size(w, h).shadow(16.dp, shape).clip(shape).background(MusicLook.card)
            .pointerInput(atTop) { detectDragGestures { c, d -> c.consume(); spot = fit((spot ?: now) + d) } }.testTag("music_float"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(Modifier.padding(start = 4.dp, end = 4.dp, top = 4.dp).size(YT_LEAST)) { video() }
        Box(Modifier.fillMaxWidth().height(24.dp), Alignment.Center) { Box(Modifier.size(44.dp, 5.dp).clip(CircleShape).background(MusicLook.sub.copy(alpha = 0.55f))) }
    }
}

/** Sound first; the video is one tap away. */
@Composable
private fun AudioVideo(video: Boolean, onVideo: (Boolean) -> Unit) = Row(Modifier.height(46.dp).clip(CircleShape).background(MusicLook.card.copy(alpha = 0.72f)).padding(4.dp)) {
    for ((label, v) in listOf("Audio" to false, "Video" to true)) Box(
        Modifier.fillMaxHeight().clip(CircleShape).then(if (v == video) Modifier.background(MusicLook.ball) else Modifier).clickable { onVideo(v) }.padding(horizontal = 12.dp).testTag("music_$label"), Alignment.Center
    ) { Text(label, color = if (v == video) MusicLook.onAccent else MusicLook.ink, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1) }
}

/** A round glass button on a picture or on the theme colour. */
@Composable
internal fun MusicGlassButton(icon: ImageVector, label: String, tint: Color = Color.White, onClick: () -> Unit) {
    Box(
        Modifier.size(46.dp).clip(CircleShape).background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.32f), Color.White.copy(alpha = 0.12f))))
            .background(Color.Black.copy(alpha = 0.10f)).then(Modifier.clickable(onClick = onClick)),
        contentAlignment = Alignment.Center
    ) { Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(24.dp)) }
}

/**
 * The page of the playing song. [media] is the picture of a free song or YouTube's own player; it
 * must stay one and the same while the page changes, so nothing starts again. [wide]: the video is big;
 * else the petals stand round it. [onVideo] (YouTube songs only) changes between the two.
 * [shuffle] and [repeat] (0 off, 1 this song, 2 all) are null where they make no sense.
 */
@Composable
internal fun MusicPlayerPage(
    track: Track, wide: Boolean, playing: Boolean, busy: Boolean, positionMs: Long, durationMs: Long,
    onSeek: (Long) -> Unit, onToggle: () -> Unit, onPrevious: () -> Unit, onNext: () -> Unit, onClose: () -> Unit,
    upNext: List<Track> = emptyList(), onPick: (Track) -> Unit = {}, note: String? = null, onSmall: (() -> Unit)? = null,
    shuffle: Boolean? = null, onShuffle: () -> Unit = {}, repeat: Int? = null, onRepeat: () -> Unit = {},
    onVideo: ((Boolean) -> Unit)? = null, media: @Composable () -> Unit
) {
    val context = LocalContext.current
    val slot = remember { movableContentOf { media() } }
    var timer by remember { mutableStateOf(false) }
    @Composable fun buttons() = BoxWithConstraints(Modifier.fillMaxWidth()) { val room = maxWidth; Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        // With the Audio / Video switch there is less room.
        val round = if (onVideo != null && room < 385.dp) 40.dp else 46.dp
        SoftButton(Icons.Rounded.KeyboardArrowDown, "Close", size = round, onClick = onClose)
        if (onVideo != null) { Spacer(Modifier.width(6.dp)); AudioVideo(wide, onVideo) }
        Spacer(Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(if (onVideo != null) 6.dp else 10.dp)) {
            SoftButton(androidx.compose.material.icons.Icons.Outlined.Timer, "Sleep timer", com.example.music.SleepTimer.picked != com.example.music.SleepTimer.OFF, round) { timer = true }
            if (onSmall != null && (onVideo == null || room >= 345.dp)) SoftButton(Icons.Rounded.PictureInPictureAlt, "Small window", size = round, onClick = onSmall)
            if (track.id.isNotBlank()) {
                val fav = MusicLibrary.isFavorite(track)
                SoftButton(if (fav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, "Favourite", fav, round) { MusicLibrary.toggleFavorite(context, track) }
            }
        }
    } }
    @Composable fun names(modifier: Modifier, small: Boolean = false) = Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        val n = track.title.length
        androidx.compose.material3.Text(
            track.title, color = MusicLook.ink, fontFamily = OutfitFontFamily, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center,
            fontSize = when { small -> 21.sp; n <= 16 -> 33.sp; n <= 30 -> 25.sp; else -> 21.sp }, lineHeight = when { small -> 27.sp; n <= 16 -> 40.sp; n <= 30 -> 31.sp; else -> 27.sp },
            maxLines = if (small) 1 else 2, overflow = TextOverflow.Ellipsis
        )
        if (note != null) Text(note, color = MusicLook.accent, fontSize = 14.sp, textAlign = TextAlign.Center, maxLines = 2, modifier = Modifier.padding(top = 3.dp))
        else androidx.compose.material3.Text(track.artist, color = MusicLook.sub, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
    }
    /** The ring of petals with the buttons left and right of it. */
    @Composable fun ring(size: Dp, modifier: Modifier) = Box(modifier.widthIn(max = 460.dp).fillMaxWidth().height(size)) {
        PetalSeek(if (durationMs > 0) positionMs.toFloat() / durationMs else 0f, playing, busy, size, { if (durationMs > 0) onSeek((it * durationMs).toLong()) }, onToggle, Modifier.align(Alignment.Center))
        if (shuffle != null) Box(Modifier.align(Alignment.TopStart)) { MusicBarButton(Icons.Rounded.Shuffle, "Shuffle", 24.dp, shuffle, onShuffle) }
        if (repeat != null) Box(Modifier.align(Alignment.TopEnd)) { MusicBarButton(if (repeat == 1) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat, "Repeat", 24.dp, repeat != 0, onRepeat) }
        SoftButton(Icons.Rounded.SkipPrevious, "Previous", size = 54.dp, iconSize = 32.dp, modifier = Modifier.align(Alignment.CenterStart), onClick = onPrevious)
        SoftButton(Icons.Rounded.SkipNext, "Next", size = 54.dp, iconSize = 32.dp, modifier = Modifier.align(Alignment.CenterEnd), onClick = onNext)
        androidx.compose.material3.Text(clock(positionMs), color = MusicLook.sub, fontSize = 15.sp, modifier = Modifier.align(Alignment.BottomStart).padding(start = 8.dp, bottom = 6.dp))
        androidx.compose.material3.Text(if (durationMs > 0) clock(durationMs) else "", color = MusicLook.sub, fontSize = 15.sp, modifier = Modifier.align(Alignment.BottomEnd).padding(end = 8.dp, bottom = 6.dp))
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(MusicLook.page).pointerInput(Unit) { detectTapGestures { } }.testTag("music_player")) {
        if (maxWidth > maxHeight) {
            val petals = (maxHeight * 0.42f).coerceIn(130.dp, 230.dp)
            Row(Modifier.fillMaxSize().safeDrawingPadding(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1.15f).padding(12.dp), Alignment.Center) {
                    Box((if (wide) Modifier.fillMaxWidth().aspectRatio(16f / 9f) else Modifier.widthIn(min = YT_LEAST).fillMaxHeight(0.86f).aspectRatio(1f)).clip(RoundedCornerShape(28.dp)).background(Color.Black)) { slot() }
                }
                Column(Modifier.weight(1f).fillMaxHeight().padding(start = 6.dp, end = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    buttons(); Spacer(Modifier.weight(1f)); names(Modifier.fillMaxWidth(), true); Spacer(Modifier.weight(1f)); ring(petals, Modifier); Spacer(Modifier.weight(1f))
                }
            }
        } else {
            val low = maxHeight < 680.dp
            val mediaWidth: Dp = if (wide) minOf(maxWidth - 24.dp, 620.dp) else minOf(maxWidth - 24.dp, maxOf(YT_LEAST, maxHeight * (if (low) 0.26f else 0.30f)))
            val mediaHeight = if (wide) (mediaWidth * 9f / 16f).coerceAtLeast(YT_LEAST) else mediaWidth
            val petals = if (low) minOf(maxHeight * 0.27f, 170.dp) else 210.dp
            val bars = WindowInsets.systemBars.asPaddingValues()
            // Room for at least two songs under the ring, else one line says what comes.
            val rest = maxHeight - bars.calculateTopPadding() - bars.calculateBottomPadding() - mediaHeight - petals - 206.dp
            @Composable fun ColumnScope.songs() {
                Row(Modifier.widthIn(max = 620.dp).fillMaxWidth().padding(start = 22.dp, end = 22.dp, top = 10.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Up next", color = MusicLook.ink, fontFamily = OutfitFontFamily, fontSize = 19.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                    Text("${upNext.size} songs", color = MusicLook.accent, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                }
                androidx.compose.foundation.lazy.LazyColumn(Modifier.widthIn(max = 620.dp).weight(1f).testTag("music_next"), contentPadding = PaddingValues(bottom = 16.dp + bars.calculateBottomPadding())) {
                    items(upNext.size, key = { "${upNext[it].id}_$it" }) { i -> NextRow(upNext[i]) { onPick(upNext[i]) } }
                }
            }
            @Composable fun one() {
                upNext.firstOrNull()?.let { n ->
                    Row(Modifier.fillMaxWidth().clickable { onPick(n) }.padding(horizontal = 26.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Up next", color = MusicLook.sub, fontSize = 14.sp); Spacer(Modifier.width(10.dp))
                        androidx.compose.material3.Text(n.title, color = MusicLook.ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            // Sound first: the petals round the picture, if the phone is high enough for it.
            val high = maxHeight
            val flower = minOf(maxWidth - 14.dp, 378.dp, maxHeight - bars.calculateTopPadding() - bars.calculateBottomPadding() - 264.dp)
            if (!wide && flower >= 304.dp) Column(Modifier.fillMaxSize().statusBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
                buttons()
                Spacer(Modifier.height(6.dp))
                Box(Modifier.widthIn(max = 460.dp).fillMaxWidth(), Alignment.Center) {
                    PetalSeek(if (durationMs > 0) positionMs.toFloat() / durationMs else 0f, playing, busy, flower, { if (durationMs > 0) onSeek((it * durationMs).toLong()) }, onToggle, middle = YT_LEAST) {
                        Box(Modifier.fillMaxSize().clip(RoundedCornerShape(28.dp)).background(Color.Black)) { slot() }
                    }
                    androidx.compose.material3.Text(clock(positionMs), color = MusicLook.sub, fontSize = 15.sp, modifier = Modifier.align(Alignment.BottomStart).padding(start = 20.dp))
                    androidx.compose.material3.Text(if (durationMs > 0) clock(durationMs) else "", color = MusicLook.sub, fontSize = 15.sp, modifier = Modifier.align(Alignment.BottomEnd).padding(end = 20.dp))
                }
                val left = high - bars.calculateTopPadding() - bars.calculateBottomPadding() - flower - 232.dp
                val list = upNext.isNotEmpty() && left >= 130.dp
                if (list) Spacer(Modifier.height(6.dp)) else Spacer(Modifier.weight(1f))
                names(Modifier.fillMaxWidth().padding(horizontal = 26.dp), track.title.length > 16)
                if (list) Spacer(Modifier.height(12.dp)) else Spacer(Modifier.weight(1f))
                Row(Modifier.widthIn(max = 440.dp).fillMaxWidth().padding(horizontal = 24.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    if (shuffle != null) MusicBarButton(Icons.Rounded.Shuffle, "Shuffle", 24.dp, shuffle, onShuffle) else Spacer(Modifier.width(46.dp))
                    SoftButton(Icons.Rounded.SkipPrevious, "Previous", size = 54.dp, iconSize = 32.dp, onClick = onPrevious)
                    com.example.ui.components.MusicBall(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (playing) "Pause" else "Play", 74.dp, Modifier.testTag("music_play"), busy, 38.dp, onToggle)
                    SoftButton(Icons.Rounded.SkipNext, "Next", size = 54.dp, iconSize = 32.dp, onClick = onNext)
                    if (repeat != null) MusicBarButton(if (repeat == 1) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat, "Repeat", 24.dp, repeat != 0, onRepeat) else Spacer(Modifier.width(46.dp))
                }
                if (list) songs() else { Spacer(Modifier.weight(1f)); one(); Spacer(Modifier.navigationBarsPadding().height(10.dp)) }
            } else Column(Modifier.fillMaxSize().statusBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
                buttons()
                Spacer(Modifier.height(if (low) 8.dp else 16.dp))
                Box(Modifier.size(mediaWidth, mediaHeight).shadow(18.dp, RoundedCornerShape(28.dp)).clip(RoundedCornerShape(28.dp)).background(Color.Black)) { slot() }
                if (upNext.isNotEmpty() && rest >= 150.dp) {
                    Spacer(Modifier.height(16.dp)); names(Modifier.fillMaxWidth().padding(horizontal = 26.dp)); Spacer(Modifier.height(14.dp))
                    ring(petals, Modifier.padding(horizontal = 18.dp))
                    songs()
                } else {
                    Spacer(Modifier.weight(1f)); names(Modifier.fillMaxWidth().padding(horizontal = 26.dp), low); Spacer(Modifier.weight(1f))
                    ring(petals, Modifier.padding(horizontal = 18.dp))
                    Spacer(Modifier.weight(1f))
                    one()
                    Spacer(Modifier.navigationBarsPadding().height(10.dp))
                }
            }
        }
        if (timer) TimerSheet { timer = false }
    }
}

@Composable
private fun NextRow(t: Track, onClick: () -> Unit) {
    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(MusicLook.card).clickable(onClick = onClick).padding(7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SongPicture(t.cover, Modifier.size(if (t.isYouTube) 84.dp else 50.dp, 50.dp).clip(RoundedCornerShape(17.dp)))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            androidx.compose.material3.Text(t.title, color = MusicLook.ink, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            androidx.compose.material3.Text(t.artist, color = MusicLook.sub, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (t.durationSec > 0) androidx.compose.material3.Text(clock(t.durationSec * 1000L), color = MusicLook.sub, fontSize = 13.sp, modifier = Modifier.padding(end = 10.dp))
    }
}

/** When the music stops by itself. */
@Composable
private fun TimerSheet(onClose: () -> Unit) {
    val timer = com.example.music.SleepTimer
    // Its own window, so nothing of it is drawn into the page with YouTube's player.
    androidx.compose.ui.window.Dialog(onDismissRequest = onClose) {
        Column(Modifier.widthIn(max = 340.dp).fillMaxWidth().clip(RoundedCornerShape(32.dp)).background(MusicLook.card).padding(vertical = 18.dp).testTag("music_timer"), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Sleep timer", color = MusicLook.ink, fontFamily = OutfitFontFamily, fontSize = 22.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(bottom = 8.dp))
            for ((v, label) in listOf(timer.OFF to "Off", 15 to "15 min", 30 to "30 min", 60 to "1 hour", timer.SONG to "End of this song")) {
                val on = timer.picked == v
                Row(Modifier.fillMaxWidth().clickable { timer.set(v); onClose() }.padding(horizontal = 26.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(label, color = if (on) MusicLook.accent else MusicLook.ink, fontSize = 17.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, modifier = Modifier.weight(1f))
                    if (on) Icon(Icons.Rounded.Check, null, tint = MusicLook.accent, modifier = Modifier.size(24.dp))
                }
            }
        }
    }
}

/** A round button that lies softly on the page. */
@Composable
internal fun SoftButton(icon: ImageVector, label: String, on: Boolean = false, size: Dp = 46.dp, iconSize: Dp = 24.dp, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(modifier.size(size).clip(CircleShape).background(MusicLook.card.copy(alpha = 0.72f)).clickable(onClick = onClick), Alignment.Center) {
        Icon(icon, contentDescription = label, tint = if (on) MusicLook.accent else MusicLook.ink, modifier = Modifier.size(iconSize))
    }
}

/** What Android's floating window shows of a free song: low and wide. */
@Composable
internal fun MusicPipCard(t: Track) {
    Row(Modifier.fillMaxSize().background(MusicLook.page).testTag("music_pip"), verticalAlignment = Alignment.CenterVertically) {
        SongPicture(t.cover, Modifier.fillMaxHeight().aspectRatio(1f, matchHeightConstraintsFirst = true))
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            androidx.compose.material3.Text(t.title, color = MusicLook.ink, fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            androidx.compose.material3.Text(t.artist, color = MusicLook.sub, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun MusicBarButton(icon: ImageVector, label: String, size: Dp, on: Boolean = false, onClick: () -> Unit) {
    Box(Modifier.size(46.dp).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = label, tint = if (on) MusicLook.accent else MusicLook.ink, modifier = Modifier.size(size))
    }
}

/** A free song: it goes on with the screen off. */
@Composable
internal fun FreeSongPage(t: Track, onClose: () -> Unit) {
    val next = remember(MusicPlayer.queue, MusicPlayer.index, MusicPlayer.shuffle) { MusicPlayer.upNext().mapNotNull { MusicPlayer.queue.getOrNull(it) } }
    MusicPlayerPage(
        track = t, wide = false, playing = MusicPlayer.isPlaying, busy = MusicPlayer.isBuffering, positionMs = MusicPlayer.positionMs, durationMs = MusicPlayer.durationMs,
        onSeek = { MusicPlayer.seekTo(it) }, onToggle = { MusicPlayer.toggle() }, onPrevious = { MusicPlayer.previous() }, onNext = { MusicPlayer.next() }, onClose = onClose,
        upNext = next, onPick = { p -> MusicPlayer.jump(MusicPlayer.queue.indexOfFirst { it.id == p.id }) }, note = MusicPlayer.error,
        onSmall = if (com.example.ui.components.AppSettings.pipEnabled && android.os.Build.VERSION.SDK_INT >= 26) ({ MusicPage.floating?.invoke() }) else null,
        shuffle = MusicPlayer.shuffle, onShuffle = { MusicPlayer.toggleShuffle() },
        repeat = when (MusicPlayer.repeatMode) { Player.REPEAT_MODE_ONE -> 1; Player.REPEAT_MODE_OFF -> 0; else -> 2 }, onRepeat = { MusicPlayer.cycleRepeat() }
    ) { SongPicture(MusicPlayer.current?.cover ?: t.cover, Modifier.fillMaxSize()) }
}

@Composable
internal fun SongPicture(url: String, modifier: Modifier) {
    Box(modifier.background(MusicLook.ribbon), contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.MusicNote, null, tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(26.dp))
        if (url.isNotBlank()) AsyncImage(url, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}
