package com.example.ui.components

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import com.example.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.data.model.MediaItem
import com.example.data.model.StreamOption
import com.example.data.model.isSeriesLike
import com.example.ui.theme.CinetorRed
import kotlinx.coroutines.delay

/**
 * Long-press preview of a poster: the screen behind blurs, the title pops up in a card that plays
 * the film itself (sound off, from a scene in the middle, at a small quality), with a menu under it.
 * A normal tap on a poster still opens the title page.
 */
object PosterPeek {
    /** The title being previewed, or null when the preview is closed. */
    var item by mutableStateOf<MediaItem?>(null)

    /** Finds a title's video links; set by the app (series: season 1, episode 1). */
    var streamsOf: (suspend (MediaItem) -> List<StreamOption>)? = null

    fun open(m: MediaItem) { item = m }
    fun close() { item = null }

    private fun qualityOf(s: StreamOption): Int =
        Regex("(\\d{3,4})").find(s.quality.ifBlank { s.label })?.groupValues?.get(1)?.toIntOrNull() ?: 0

    /** The link to preview: a direct video (no web page, no download-only file), original sound, near 480p. */
    internal fun pick(all: List<StreamOption>): StreamOption? {
        val playable = all.filter {
            it.url.startsWith("http") &&
                !it.format.equals(com.example.data.remote.Server3Client.FORMAT_WEB, true) &&
                !it.format.equals(com.example.data.remote.Server4Client.FORMAT_PAGE, true) &&
                QualityLadder.serverOf(it) != 4 && com.example.data.remote.FilePart.of(it.url) == null
        }
        if (playable.isEmpty()) return null
        val original = AudioLangs.originalFirst(playable) { downloadLangOf(it) }
        return original.minByOrNull { q -> qualityOf(q).let { if (it == 0) 600 else kotlin.math.abs(it - 480) } }
    }
}

@OptIn(UnstableApi::class)
@Composable
fun PosterPeekOverlay(
    inList: (MediaItem) -> Boolean,
    onPlay: (MediaItem, Long) -> Unit,
    onToggleList: (MediaItem) -> Unit,
    onDownload: (MediaItem) -> Unit
) {
    val shown = PosterPeek.item
    // Keep the last title while the card animates away.
    var last by remember { mutableStateOf<MediaItem?>(null) }
    if (shown != null) last = shown
    AnimatedVisibility(
        visible = shown != null,
        enter = fadeIn(tween(180)),
        exit = fadeOut(tween(160))
    ) {
        val item = last ?: return@AnimatedVisibility
        BackHandler { PosterPeek.close() }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.62f))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { PosterPeek.close() }
                .testTag("poster_peek"),
            contentAlignment = Alignment.Center
        ) {
            AnimatedVisibility(
                visible = shown != null,
                enter = scaleIn(spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow), initialScale = 0.82f) + fadeIn(),
                exit = scaleOut(targetScale = 0.9f) + fadeOut()
            ) {
                PeekCard(item, inList(item), onPlay, onToggleList, onDownload)
            }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun PeekCard(
    item: MediaItem,
    saved: Boolean,
    onPlay: (MediaItem, Long) -> Unit,
    onToggleList: (MediaItem) -> Unit,
    onDownload: (MediaItem) -> Unit
) {
    val context = LocalContext.current
    var stream by remember(item) { mutableStateOf<StreamOption?>(null) }
    var failed by remember(item) { mutableStateOf(false) }
    var ready by remember(item) { mutableStateOf(false) }
    var muted by remember(item) { mutableStateOf(true) }
    var progress by remember(item) { mutableFloatStateOf(0f) }

    LaunchedEffect(item) {
        val found = runCatching { PosterPeek.streamsOf?.invoke(item).orEmpty() }.getOrDefault(emptyList())
        stream = PosterPeek.pick(found)
        if (stream == null) failed = true
    }

    val player = remember(item) {
        ExoPlayer.Builder(context).build().apply { volume = 0f; repeatMode = Player.REPEAT_MODE_OFF }
    }
    DisposableEffect(player) { onDispose { player.release() } }

    LaunchedEffect(stream) {
        val s = stream ?: return@LaunchedEffect
        val ua = s.headers.entries.firstOrNull { it.key.equals("User-Agent", true) }?.value
        val factory = OkHttpDataSource.Factory(sharedMediaOkHttpClient)
            .setDefaultRequestProperties(s.headers.filterKeys { !it.equals("User-Agent", true) && s.headers[it]?.isNotBlank() == true })
            .apply { if (!ua.isNullOrBlank()) setUserAgent(ua) }
        val b = androidx.media3.common.MediaItem.Builder().setUri(Uri.parse(s.url))
        if (s.url.contains(".m3u8", true) || s.format.equals("HLS", true)) b.setMimeType(MimeTypes.APPLICATION_M3U8)
        player.setMediaSource(DefaultMediaSourceFactory(com.example.data.remote.WholeFile.Factory(factory)).createMediaSource(b.build()))
        player.addListener(object : Player.Listener {
            private var jumped = false
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_READY) {
                    // Start from a scene in the middle, not the opening logos.
                    val d = player.duration
                    if (!jumped && d > 0) {
                        jumped = true
                        player.seekTo((d * 0.3).toLong())
                        return
                    }
                    ready = true
                }
            }
            override fun onPlayerError(error: androidx.media3.common.PlaybackException) { failed = true }
        })
        player.prepare()
        player.playWhenReady = true
        while (true) {
            delay(400)
            val d = player.duration
            if (d > 0) progress = (player.currentPosition.toFloat() / d).coerceIn(0f, 1f)
        }
    }
    LaunchedEffect(muted) { player.volume = if (muted) 0f else 1f }

    val shape = RoundedCornerShape(22.dp)
    Column(
        modifier = Modifier
            .widthIn(max = 460.dp)
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            // Taps on the card must not close the preview.
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .shadow(24.dp, shape)
                .clip(shape)
                .background(Color(0xFF141419))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .background(Color.Black)
            ) {
                FastPosterImage(
                    url = item.backdropUrl.ifBlank { item.posterUrl },
                    contentDescription = item.title,
                    thumbWidth = 720,
                    modifier = Modifier.fillMaxSize()
                )
                if (stream != null && !failed) {
                    AndroidView(
                        factory = { ctx ->
                            PlayerView(ctx).apply {
                                useController = false
                                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                                setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
                                this.player = player
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }
                if (!ready && !failed) {
                    CircularProgressIndicator(
                        color = Color.White,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.align(Alignment.Center).size(30.dp)
                    )
                }
                if (ready) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(10.dp)
                            .size(34.dp)
                            .clip(RoundedCornerShape(50))
                            .background(Color.Black.copy(alpha = 0.55f))
                            .clickable { muted = !muted }
                            .testTag("poster_peek_sound"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            if (muted) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp,
                            contentDescription = if (muted) "Sound on" else "Sound off",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth(progress)
                        .height(3.dp)
                        .background(CinetorRed)
                )
            }
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                val (cleanTitle, _) = remember(item.title) { splitTitleTag(item.title) }
                androidx.compose.material3.Text(
                    cleanTitle,
                    color = Color.White,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                val meta = listOfNotNull(
                    com.example.data.remote.TitleEdits.rating(item.title).ifBlank { item.rating }.takeIf { it.isNotBlank() && it != "0" && it != "0.0" }?.let { "★ $it" },
                    item.year.take(4).takeIf { it.isNotBlank() },
                    if (item.isSeriesLike) "Series" else null,
                    item.genres.take(2).joinToString(" • ").takeIf { it.isNotBlank() }
                ).joinToString("  •  ")
                if (meta.isNotBlank()) {
                    Text(meta, color = Color(0xFFB8B8C0), fontSize = 12.5.sp, modifier = Modifier.padding(top = 4.dp), maxLines = 1)
                }
                if (item.description.isNotBlank()) {
                    androidx.compose.material3.Text(
                        item.description,
                        color = Color(0xFF9A9AA4),
                        fontSize = 12.5.sp,
                        lineHeight = 17.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xF0222229))
        ) {
            PeekMenuRow(Icons.Rounded.PlayArrow, "Play", "poster_peek_play", tint = CinetorRed) {
                val at = if (ready) player.currentPosition else 0L
                PosterPeek.close()
                onPlay(item, at)
            }
            PeekDivider()
            PeekMenuRow(if (saved) Icons.Rounded.Check else Icons.Rounded.Add, if (saved) "In My List" else "My List", "poster_peek_list") {
                onToggleList(item)
            }
            PeekDivider()
            PeekMenuRow(Icons.Rounded.Download, "Download", "poster_peek_download") {
                PosterPeek.close()
                onDownload(item)
            }
            PeekDivider()
            PeekMenuRow(Icons.Rounded.Share, "Share", "poster_peek_share") {
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, "Watch \"${item.title}\" free on Cinedor — movies, series & live sports in HD.\n\nDownload the app: https://cinedor.vercel.app")
                }
                context.startActivity(Intent.createChooser(send, "Share via"))
            }
        }
    }
}

@Composable
private fun PeekDivider() = HorizontalDivider(color = Color.White.copy(alpha = 0.07f), thickness = 1.dp)

@Composable
private fun PeekMenuRow(icon: ImageVector, label: String, tag: String, tint: Color = Color.White, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 14.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
        Text(label, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium)
    }
}
