package com.example.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import com.example.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.MediaItem
import com.example.data.remote.TvChannel
import com.example.data.remote.TvChannels
import com.example.data.remote.TvHealth
import com.example.ui.theme.CinetorRed
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

private val LiveRed = Color(0xFFFF2D3F)

/** A red dot that softly pulses, the "on air" sign. */
@Composable
fun LivePulseDot(size: androidx.compose.ui.unit.Dp = 7.dp, color: Color = LiveRed) {
    val t = rememberInfiniteTransition(label = "live")
    val a by t.animateFloat(1f, 0.25f, infiniteRepeatable(tween(750), RepeatMode.Reverse), label = "a")
    Box(Modifier.size(size).alpha(a).clip(CircleShape).background(color))
}

/** Small text under a channel: offline warning, else its quality, else its group. */
private fun subOf(ch: TvChannel): String =
    if (TvHealth.isDown(ch)) "অফলাইন হতে পারে"
    else listOfNotNull(ch.sources.firstOrNull()?.quality?.takeIf { it.isNotBlank() && it != "Live" }, ch.group.takeIf { it.isNotBlank() })
        .joinToString(" • ")

/** One channel in the numbered Live TV list: number, logo, name, quality, heart and play. */
@Composable
fun LiveChannelRow(
    ch: TvChannel,
    number: Int,
    playing: Boolean = false,
    favorite: Boolean? = null,
    /** Its name in the first-time guide. */
    heartSpot: String = "",
    onToggleFavorite: () -> Unit = {},
    onClick: () -> Unit
) {
    val down = TvHealth.isDown(ch)
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier
            .silk()
            .fillMaxWidth()
            .then(if (playing) Modifier.glassAccent(shape) else Modifier.glassBubble(shape))
            .tvFocus(shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp)
            .testTag("live_row_${ch.id.take(20)}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            number.toString(),
            color = if (playing) Color.White else TextMuted,
            fontSize = 14.sp,
            fontWeight = FontWeight.ExtraBold,
            modifier = Modifier.width(30.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
        Box(
            Modifier.size(width = 64.dp, height = 44.dp).clip(RoundedCornerShape(11.dp)).alpha(if (down) 0.5f else 1f),
            contentAlignment = Alignment.Center
        ) {
            ChannelLogo(ch.logoCandidates, ch.name, Modifier.fillMaxWidth().height(44.dp), padding = 6.dp)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            androidx.compose.material3.Text(
                ch.name,
                color = if (playing) Color.White else TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                if (playing) {
                    Icon(Icons.Rounded.GraphicEq, null, tint = Color.White, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("এখন চলছে", color = Color.White.copy(alpha = 0.9f), fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                } else {
                    if (!down) { LivePulseDot(6.dp); Spacer(Modifier.width(5.dp)) }
                    Text(
                        subOf(ch).ifBlank { "Live" },
                        color = if (down) CinetorRed.copy(alpha = 0.8f) else TextMuted,
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        if (favorite != null) {
            Box(
                (if (heartSpot.isEmpty()) Modifier else Modifier.guideSpot(heartSpot)).size(34.dp).clip(CircleShape).clickable(onClick = onToggleFavorite),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    if (favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    contentDescription = if (favorite) "Remove from favourites" else "Add to favourites",
                    tint = if (favorite) Color(0xFFFF3B5C) else TextMuted,
                    modifier = Modifier.size(19.dp)
                )
            }
        }
        if (!playing) {
            Box(
                Modifier.size(32.dp).clip(CircleShape).background(CinetorRed.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = CinetorRed, modifier = Modifier.size(20.dp))
            }
        }
    }
}

/** The channel chosen in the Admin panel, shown big on top of Live TV. */
@Composable
fun FeaturedLiveCard(ch: TvChannel, featured: TvChannels.Featured, onClick: () -> Unit) {
    val shape = RoundedCornerShape(24.dp)
    Box(
        Modifier
            .silk(SilkWay.HERO)
            .fillMaxWidth()
            .clip(shape)
            .background(Brush.linearGradient(listOf(Color(0xFFE50914), Color(0xFF8E0A1C), Color(0xFF2A0710))))
            // Soft light in the corner, like a stage light.
            .background(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.16f), Color.Transparent), center = androidx.compose.ui.geometry.Offset.Zero, radius = 520f))
            .border(1.dp, Color.White.copy(alpha = 0.14f), shape)
            .tvFocus(shape)
            .clickable(onClick = onClick)
            .testTag("live_featured")
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(width = 104.dp, height = 74.dp).clip(RoundedCornerShape(16.dp)),
                contentAlignment = Alignment.Center
            ) {
                ChannelLogo(ch.logoCandidates, ch.name, Modifier.fillMaxWidth().height(74.dp), padding = 10.dp)
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Row(
                    Modifier.clip(CircleShape).background(Color.White).padding(horizontal = 8.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LivePulseDot(6.dp, Color(0xFFE50914))
                    Spacer(Modifier.width(5.dp))
                    Text("LIVE NOW", color = Color(0xFFE50914), fontSize = 10.sp, fontWeight = FontWeight.Black, letterSpacing = 0.6.sp)
                }
                Spacer(Modifier.height(7.dp))
                androidx.compose.material3.Text(
                    featured.title.ifBlank { ch.name },
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 22.sp
                )
                val sub = listOf(featured.note, if (featured.title.isNotBlank()) ch.name else "").filter { it.isNotBlank() }.joinToString(" • ")
                if (sub.isNotBlank()) {
                    Text(sub, color = Color.White.copy(alpha = 0.78f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                }
            }
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier.size(44.dp).clip(CircleShape).background(Color.White),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = "Watch", tint = Color(0xFFE50914), modifier = Modifier.size(28.dp))
            }
        }
    }
}

/** The admin's featured channel within this list, if it is there and switched on. */
fun featuredIn(list: List<TvChannel>): Pair<TvChannel, TvChannels.Featured>? {
    val f = TvChannels.featured ?: return null
    // By its original name, or by the new name when the Admin panel renamed it.
    val renamed = TvChannels.keyOf(f.name)
    val ch = list.firstOrNull { TvChannels.keyOf(it.name) == f.key }
        ?: list.firstOrNull { renamed.isNotBlank() && TvChannels.keyOf(it.name) == renamed } ?: return null
    return ch to f
}

/** Every Live TV channel, for the list under the player (loads it when the TV tab wasn't opened yet). */
@Composable
fun rememberLiveChannels(): List<TvChannel> {
    val context = LocalContext.current
    var list by remember { mutableStateOf(TvRemote.list) }
    LaunchedEffect(Unit) {
        if (list.isEmpty()) {
            val loaded = runCatching { TvChannels.load(context) }.getOrDefault(emptyList())
            val edited = TvChannels.applyOverrides(loaded)
            val have = edited.map { it.id }.toSet()
            list = (TvChannels.adminChannels.filter { it.id !in have } + edited).distinctBy { it.id }
            if (TvRemote.list.isEmpty()) TvRemote.setChannels(loaded)
        }
    }
    return list
}

/**
 * Under a live channel's player: the channel's name and the numbered list of every channel
 * (no poster, no Dub / Download / My list / Share). Tap one to switch to it.
 */
fun LazyListScope.liveTvDetailItems(current: MediaItem, channels: List<TvChannel>, onOpen: (TvChannel) -> Unit) {
    val playing = channels.firstOrNull { it.id == current.id }
    item(key = "live_now") {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.material3.Text(
                    current.title,
                    color = TextPrimary,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Spacer(Modifier.width(10.dp))
                Row(
                    Modifier.clip(CircleShape).background(LiveRed).padding(horizontal = 9.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LivePulseDot(6.dp, Color.White)
                    Spacer(Modifier.width(5.dp))
                    Text("LIVE", color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.Black)
                }
            }
            val sub = playing?.let { subOf(it) }.orEmpty().ifBlank { current.description.removePrefix("Live TV • ") }
            if (sub.isNotBlank()) Text(sub, color = TextSecondary, fontSize = 12.5.sp, modifier = Modifier.padding(top = 3.dp))
        }
    }
    item(key = "live_list_title") {
        Row(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("চ্যানেল তালিকা", color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
            Spacer(Modifier.width(8.dp))
            if (channels.isNotEmpty()) Text("${channels.size}টি", color = TextMuted, fontSize = 12.5.sp)
        }
    }
    if (channels.isEmpty()) {
        item(key = "live_list_loading") {
            Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                androidx.compose.material3.CircularProgressIndicator(color = CinetorRed, strokeWidth = 2.5.dp, modifier = Modifier.size(26.dp))
            }
        }
        return
    }
    itemsIndexed(channels, key = { _, ch -> "live_" + ch.id }) { i, ch ->
        Box(Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
            LiveChannelRow(ch, number = i + 1, playing = ch.id == current.id) { if (ch.id != current.id) onOpen(ch) }
        }
    }
}
