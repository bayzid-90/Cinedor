package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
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
import com.example.ui.components.MusicLook
import com.example.ui.components.MusicWaveControls
import com.example.ui.components.WaveEdge
import com.example.ui.components.WaveSeekBar
import com.example.ui.theme.OutfitFontFamily

/** What the rest of the app needs to know: Music has its own menu, and nothing may lie over its player. */
object MusicPage {
    var open by mutableStateOf(false)
    var playing by mutableStateOf(false)
}

internal fun clock(ms: Long): String { val s = (ms / 1000).coerceAtLeast(0); return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60) }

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
 * must stay one and the same while the page changes, so nothing starts again.
 */
@Composable
internal fun MusicPlayerPage(
    track: Track, wide: Boolean, playing: Boolean, busy: Boolean, positionMs: Long, durationMs: Long,
    onSeek: (Long) -> Unit, onToggle: () -> Unit, onPrevious: () -> Unit, onNext: () -> Unit, onClose: () -> Unit,
    next: Track? = null, note: String? = null, controls: Boolean = true,
    left: (@Composable RowScope.() -> Unit)? = null, right: (@Composable RowScope.() -> Unit)? = null,
    media: @Composable () -> Unit
) {
    val context = LocalContext.current
    val slot = remember { movableContentOf { media() } }
    @Composable fun buttons() = Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 10.dp), Arrangement.SpaceBetween) {
        MusicGlassButton(Icons.Rounded.KeyboardArrowDown, "Close", onClick = onClose)
        if (track.id.isNotBlank()) {
            val fav = MusicLibrary.isFavorite(track)
            MusicGlassButton(if (fav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, "Favourite") { MusicLibrary.toggleFavorite(context, track) }
        }
    }
    @Composable fun names(modifier: Modifier, small: Boolean = false) = Column(modifier) {
        val n = track.title.length
        androidx.compose.material3.Text(
            track.title, color = MusicLook.ink, fontFamily = OutfitFontFamily, fontWeight = FontWeight.SemiBold,
            fontSize = when { small -> 22.sp; n <= 14 -> 40.sp; n <= 28 -> 29.sp; else -> 22.sp }, lineHeight = when { small -> 28.sp; n <= 14 -> 46.sp; n <= 28 -> 35.sp; else -> 28.sp },
            maxLines = if (small) 1 else 2, overflow = TextOverflow.Ellipsis
        )
        androidx.compose.material3.Text(track.artist, color = MusicLook.sub, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
        note?.let { Text(it, color = MusicLook.accent, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp)) }
    }
    @Composable fun progress(modifier: Modifier) = Column(modifier) {
        WaveSeekBar(if (durationMs > 0) positionMs.toFloat() / durationMs else 0f, { if (durationMs > 0) onSeek((it * durationMs).toLong()) })
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp), Arrangement.SpaceBetween) {
            androidx.compose.material3.Text(clock(positionMs), color = MusicLook.sub, fontSize = 14.sp)
            androidx.compose.material3.Text(if (durationMs > 0) clock(durationMs) else "", color = MusicLook.sub, fontSize = 14.sp)
        }
    }
    @Composable fun bar(modifier: Modifier, small: Boolean = false) = MusicWaveControls(
        if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (playing) "Pause" else "Play", busy, onToggle, modifier, small,
        left = { left?.invoke(this); MusicBarButton(Icons.Rounded.SkipPrevious, "Previous", 36.dp, onClick = onPrevious) },
        right = { MusicBarButton(Icons.Rounded.SkipNext, "Next", 36.dp, onClick = onNext); right?.invoke(this) }
    )
    BoxWithConstraints(Modifier.fillMaxSize().background(MusicLook.page).pointerInput(Unit) { detectTapGestures { } }.testTag("music_player")) {
        val side = maxWidth > maxHeight
        if (side) {
            Row(Modifier.fillMaxSize().safeDrawingPadding(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1.15f).fillMaxHeight().background(MusicLook.ribbon)) {
                    Box(Modifier.align(Alignment.Center).padding(12.dp).let { if (wide) it.fillMaxWidth().aspectRatio(16f / 9f) else it.fillMaxHeight(0.8f).aspectRatio(1f) }.clip(RoundedCornerShape(24.dp)).background(Color.Black)) { slot() }
                    if (!wide) buttons()
                }
                Column(Modifier.weight(1f).fillMaxHeight().padding(horizontal = 14.dp)) {
                    if (wide) Box(Modifier.clip(RoundedCornerShape(bottomStart = 24.dp, bottomEnd = 24.dp)).background(MusicLook.ribbon).padding(bottom = 10.dp)) { buttons() }
                    Spacer(Modifier.weight(1f)); names(Modifier); Spacer(Modifier.height(6.dp)); progress(Modifier); Spacer(Modifier.weight(1f))
                    if (controls) bar(Modifier.padding(bottom = 6.dp))
                }
            }
        } else {
            val low = maxHeight < 680.dp
            val mediaWidth: Dp = if (wide) minOf(maxWidth - 24.dp, 620.dp) else minOf(maxWidth - 24.dp, maxHeight * (if (low) 0.26f else 0.33f))
            val mediaHeight = if (wide) mediaWidth * 9f / 16f else mediaWidth
            val status = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
            // The wave starts under the picture, so it never lies over YouTube's player.
            Box(Modifier.fillMaxWidth().height(status + (if (low) 64.dp else 72.dp) + mediaHeight + (if (low) 40.dp else 84.dp)).clip(WaveEdge()).background(MusicLook.ribbon))
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
                buttons()
                Spacer(Modifier.height(if (low) 8.dp else 16.dp))
                Box(Modifier.size(mediaWidth, mediaHeight).shadow(18.dp, RoundedCornerShape(28.dp)).clip(RoundedCornerShape(28.dp)).background(Color.Black)) { slot() }
                Spacer(Modifier.height(if (low) 36.dp else 92.dp))
                names(Modifier.fillMaxWidth().padding(horizontal = 26.dp), low)
                Spacer(Modifier.weight(1f))
                if (controls) progress(Modifier.padding(horizontal = 14.dp).widthIn(max = 620.dp))
                Spacer(Modifier.weight(1f))
                if (next != null && !low) Row(Modifier.fillMaxWidth().padding(horizontal = 26.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Up next", color = MusicLook.sub, fontSize = 14.sp); Spacer(Modifier.width(10.dp))
                    androidx.compose.material3.Text(next.title, color = MusicLook.ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.height(if (low) 2.dp else 10.dp))
                if (controls) bar(Modifier.padding(horizontal = 14.dp).padding(bottom = if (low) 8.dp else 16.dp), low)
            }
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
    MusicPlayerPage(
        track = t, wide = false, playing = MusicPlayer.isPlaying, busy = MusicPlayer.isBuffering, positionMs = MusicPlayer.positionMs, durationMs = MusicPlayer.durationMs,
        onSeek = { MusicPlayer.seekTo(it) }, onToggle = { MusicPlayer.toggle() }, onPrevious = { MusicPlayer.previous() }, onNext = { MusicPlayer.next() }, onClose = onClose,
        next = if (MusicPlayer.shuffle) null else MusicPlayer.queue.getOrNull(MusicPlayer.index + 1), note = MusicPlayer.error,
        left = { MusicBarButton(Icons.Rounded.Shuffle, "Shuffle", 23.dp, MusicPlayer.shuffle) { MusicPlayer.toggleShuffle() } },
        right = { MusicBarButton(if (MusicPlayer.repeatMode == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat, "Repeat", 23.dp, MusicPlayer.repeatMode != Player.REPEAT_MODE_OFF) { MusicPlayer.cycleRepeat() } }
    ) { SongPicture(MusicPlayer.current?.cover ?: t.cover, Modifier.fillMaxSize()) }
}

@Composable
internal fun SongPicture(url: String, modifier: Modifier) {
    Box(modifier.background(MusicLook.ribbon), contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.MusicNote, null, tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(26.dp))
        if (url.isNotBlank()) AsyncImage(url, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}
