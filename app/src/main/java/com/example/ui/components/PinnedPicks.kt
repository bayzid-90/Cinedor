package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.Icon
import com.example.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.model.MediaItem
import com.example.data.remote.PinnedTitle
import com.example.ui.theme.CinedorMagenta
import com.example.ui.theme.TextPrimary

/** The pinned title as something the app can open (exact page, or found by its name). */
fun PinnedTitle.openItem(): MediaItem =
    toMediaItem() ?: MediaItem(id = title, title = title, posterUrl = poster, backdropUrl = backdrop.ifBlank { poster }, description = caption)

/** "Cinedor Picks": the titles the admin pinned, as big wide cards with their caption. */
@Composable
fun PinnedPicksRow(pins: List<PinnedTitle>, onOpen: (MediaItem) -> Unit) {
    if (pins.isEmpty()) return
    Column {
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.PushPin, contentDescription = null, tint = CinedorMagenta, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(6.dp))
            Text("Cinedor Picks", color = TextPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
        }
        Spacer(Modifier.height(10.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            itemsIndexed(pins, key = { i, p -> "pin_${i}_${p.title}" }) { _, p ->
                val ice = rememberPosterIce("pin:${p.title}")
                val open = iceClick(ice) { onOpen(p.openItem()) }
                Box(
                    Modifier
                        .width(300.dp)
                        .height(172.dp)
                        .iceCover(ice, 22.dp)
                        .shadow(14.dp, RoundedCornerShape(22.dp), ambientColor = CinedorMagenta, spotColor = CinedorMagenta)
                        .clip(RoundedCornerShape(22.dp))
                        .background(Color(0xFF15101C))
                        .iceTouch(ice)
                        .clickable { open() }
                ) {
                    AsyncImage(
                        model = p.backdrop.ifBlank { p.poster },
                        contentDescription = p.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        Modifier.fillMaxSize().background(
                            Brush.verticalGradient(0f to Color(0x22000000), 0.5f to Color(0x55000000), 1f to Color(0xEE07040C))
                        )
                    )
                    Row(
                        Modifier
                            .align(Alignment.TopStart)
                            .padding(10.dp)
                            .clip(RoundedCornerShape(50))
                            .background(Brush.linearGradient(listOf(com.example.ui.theme.AccentBright, com.example.ui.theme.CinetorRedDark)))
                            .padding(horizontal = 9.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.PushPin, contentDescription = null, tint = Color.White, modifier = Modifier.size(12.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("PINNED", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Black)
                    }
                    Row(
                        Modifier.align(Alignment.BottomStart).padding(12.dp),
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Column(Modifier.weight(1f)) {
                            androidx.compose.material3.Text(
                                p.title, color = Color.White, fontWeight = FontWeight.Black, fontSize = 16.sp,
                                maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                            if (p.caption.isNotBlank()) {
                                Text(
                                    p.caption, color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp,
                                    maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 15.sp
                                )
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        Box(
                            Modifier.size(38.dp).clip(RoundedCornerShape(50)).background(Color.White),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = "Watch", tint = Color(0xFF15101C), modifier = Modifier.size(24.dp))
                        }
                    }
                }
            }
        }
    }
}
