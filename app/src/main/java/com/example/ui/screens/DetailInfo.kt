package com.example.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.model.CastMember
import com.example.data.model.EpisodeInfo
import com.example.data.model.SeasonInfo
import com.example.ui.components.glassAccent
import com.example.ui.components.glassBubble
import com.example.ui.components.glassFill
import com.example.ui.components.glassRim
import com.example.ui.theme.AccentBright
import com.example.ui.theme.CinetorRed
import com.example.ui.theme.CinetorRedDark
import com.example.ui.theme.IsDarkTheme
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

// The part of a title's page under the player. Every colour comes from the app's own theme.

/** Tall poster lettering for a title's name. */
private val PosterFont = FontFamily(Font(com.example.R.font.anton))

/** The name in big poster letters, the poster itself and the rating. */
@Composable
internal fun TitleHeader(title: String, facts: List<String>, poster: String, rating: String) {
    val size = when { title.length <= 22 -> 36; title.length <= 40 -> 29; else -> 23 }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                title.uppercase(), color = TextPrimary, maxLines = 3, overflow = TextOverflow.Ellipsis,
                fontFamily = PosterFont, fontSize = size.sp, lineHeight = (size * 1.2f).sp,
                modifier = Modifier.testTag("detail_title")
            )
            val shown = facts.filter { it.isNotBlank() }
            if (shown.isNotEmpty()) Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(color = TextPrimary, fontWeight = FontWeight.Bold)) { append(shown.first()) }
                    shown.drop(1).forEach { append(" · "); append(it) }
                },
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.5.sp), color = TextSecondary,
                modifier = Modifier.padding(top = 6.dp)
            )
        }
        if (poster.isNotBlank()) {
            Spacer(Modifier.width(12.dp))
            val shape = RoundedCornerShape(14.dp)
            AsyncImage(
                model = poster, contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.padding(vertical = 6.dp).size(width = 80.dp, height = 114.dp).rotate(4f)
                    .shadow(16.dp, shape, ambientColor = CinetorRed, spotColor = CinetorRed)
                    .clip(shape).border(1.dp, Color.White.copy(alpha = 0.35f), shape)
            )
        }
        val r = rating.substringBefore("/").trim().toDoubleOrNull()?.takeIf { it > 0 }
        if (r != null) {
            Spacer(Modifier.width(14.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    String.format(java.util.Locale.US, "%.1f", r), fontFamily = PosterFont, fontSize = 31.sp,
                    color = if (IsDarkTheme) Color(0xFFFFC94D) else Color(0xFFC98500)
                )
                Text("Rating", style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp), color = TextSecondary, maxLines = 1)
            }
        }
    }
}

/** One joined bar: Download in the theme's colour, then Dub, My list and Share. */
@Composable
internal fun TitleActions(
    dub: String, dubCount: Int, showDownload: Boolean, inList: Boolean,
    onDownload: () -> Unit, onDub: () -> Unit, onList: () -> Unit, onShare: () -> Unit
) {
    val shape = RoundedCornerShape(16.dp)
    Row(Modifier.fillMaxWidth().height(56.dp).glassFill(shape).glassRim(shape), verticalAlignment = Alignment.CenterVertically) {
        if (showDownload) Row(
            Modifier.weight(1.75f).fillMaxHeight()
                .background(Brush.linearGradient(listOf(AccentBright, CinetorRed, CinetorRedDark)))
                .clickable(onClick = onDownload).testTag("detail_download_button"),
            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.Download, null, tint = Color.White, modifier = Modifier.size(21.dp))
            Spacer(Modifier.width(7.dp))
            Text("Download", color = Color.White, maxLines = 1, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, fontSize = 14.5.sp))
        }
        ActionCell(Icons.Rounded.Translate, dub, if (dubCount > 1) "$dubCount" else "", "detail_dub_button", false, onDub)
        CellLine()
        ActionCell(if (inList) Icons.Rounded.Check else Icons.Rounded.Add, if (inList) "In my list" else "My list", "", "detail_watchlist_button", inList, onList)
        CellLine()
        ActionCell(Icons.Rounded.Share, "Share", "", "detail_share_button", false, onShare)
    }
}

@Composable
private fun CellLine() = Box(Modifier.width(1.dp).fillMaxHeight().background(TextPrimary.copy(alpha = 0.12f)))

@Composable
private fun RowScope.ActionCell(icon: ImageVector, label: String, badge: String, tag: String, active: Boolean, onClick: () -> Unit) {
    val ink = if (active) AccentBright else TextPrimary
    Column(
        Modifier.weight(1f).fillMaxHeight().clickable(onClick = onClick).testTag(tag),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = ink, modifier = Modifier.size(19.dp))
            if (badge.isNotBlank()) Text(
                badge, color = AccentBright, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 11.sp),
                modifier = Modifier.padding(start = 4.dp)
            )
        }
        Spacer(Modifier.height(3.dp))
        Text(label, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold))
    }
}

/** Genres as glass pills in one line that slides sideways. */
@Composable
internal fun GenreLine(genres: List<String>) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        genres.forEach { g ->
            Text(
                g, color = TextPrimary, maxLines = 1, style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
                modifier = Modifier.glassBubble(CircleShape).padding(horizontal = 14.dp, vertical = 7.dp)
            )
        }
    }
}

/** The story, cut short with "More" at its end. */
@Composable
internal fun StoryText(story: String, open: Boolean, onToggle: () -> Unit) {
    val long = story.length > 150
    val text = buildAnnotatedString {
        append(if (!long || open) story else story.take(140).substringBeforeLast(' ').trimEnd(',', '.', ' ') + "…")
        if (long) withStyle(SpanStyle(color = AccentBright, fontWeight = FontWeight.Bold)) { append(if (open) "  Less" else " More") }
    }
    Text(
        text, color = TextPrimary.copy(alpha = 0.82f), style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 21.sp),
        modifier = Modifier.fillMaxWidth().testTag("detail_more_button")
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, enabled = long, onClick = onToggle)
    )
}

@Composable
private fun Arrow(open: Boolean, tint: Color) {
    val turn by androidx.compose.animation.core.animateFloatAsState(if (open) 180f else 0f, label = "arrow")
    Icon(Icons.Rounded.ExpandMore, null, tint = tint, modifier = Modifier.size(20.dp).rotate(turn))
}

@Composable
private fun BlockTitle(text: String) =
    Text(text, color = TextPrimary, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, fontSize = 17.sp))

internal fun seasonName(s: SeasonInfo) = s.title.ifBlank { "Season ${s.seasonNumber}" }

/**
 * "Episodes" with the season at its right. Tapping the season unfolds every season; picking one
 * shows its numbers without touching the video, which changes only when a number is tapped.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EpisodesHead(seasons: List<SeasonInfo>, shown: SeasonInfo, open: Boolean, onOpen: () -> Unit, onPick: (SeasonInfo) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BlockTitle("Episodes")
            Spacer(Modifier.width(8.dp))
            Text("${shown.episodes.size}", color = TextMuted, style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp))
            Spacer(Modifier.weight(1f))
            Row(
                Modifier.clip(CircleShape).then(if (seasons.size > 1) Modifier.clickable(onClick = onOpen) else Modifier)
                    .padding(horizontal = 8.dp, vertical = 5.dp).testTag("season_button"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(seasonName(shown), color = if (open) AccentBright else TextSecondary, style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold))
                if (seasons.size > 1) Arrow(open, if (open) AccentBright else TextSecondary)
            }
        }
        androidx.compose.animation.AnimatedVisibility(open && seasons.size > 1) {
            val box = RoundedCornerShape(18.dp)
            FlowRow(
                Modifier.fillMaxWidth().padding(top = 8.dp, end = 8.dp).glassFill(box).glassRim(box).padding(10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), maxItemsInEachRow = 3
            ) {
                seasons.forEach { s ->
                    val sel = s.seasonNumber == shown.seasonNumber
                    val shape = RoundedCornerShape(13.dp)
                    Column(
                        Modifier.weight(1f).then(if (sel) Modifier.glassAccent(shape) else Modifier.glassBubble(shape))
                            .clickable { onPick(s) }.padding(vertical = 8.dp, horizontal = 4.dp).testTag("season_pill_${s.seasonNumber}"),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(seasonName(s), color = if (sel) Color.White else TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold))
                        Text("${s.episodes.size} episodes", color = if (sel) Color.White.copy(alpha = 0.85f) else TextSecondary, maxLines = 1,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp))
                    }
                }
                repeat((3 - seasons.size % 3) % 3) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** An episode's number. Tap plays it, a long press opens its download. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun EpisodeNumber(ep: EpisodeInfo, playing: Boolean, onPlay: () -> Unit, onDownload: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(13.dp)
    Box(
        modifier.height(44.dp).widthIn(min = 47.dp).then(if (playing) Modifier.glassAccent(shape) else Modifier.glassBubble(shape))
            .combinedClickable(onClick = onPlay, onLongClick = onDownload)
            .semantics { contentDescription = "Episode ${ep.episode}" }.testTag("episode_${ep.season}_${ep.episode}"),
        contentAlignment = Alignment.Center
    ) {
        Text("${ep.episode}", color = if (playing) Color.White else TextPrimary, textAlign = TextAlign.Center, maxLines = 1,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, fontSize = 15.sp))
    }
}

/** The numbers in one line, opened at the episode that is playing. */
@Composable
internal fun EpisodeLine(eps: List<EpisodeInfo>, playing: EpisodeInfo?, onPlay: (EpisodeInfo) -> Unit, onDownload: (EpisodeInfo) -> Unit) {
    val list = rememberLazyListState()
    LaunchedEffect(eps.firstOrNull()?.season, playing?.episode) {
        val i = eps.indexOf(playing)
        if (i > 2) list.scrollToItem(i - 2) else list.scrollToItem(0)
    }
    LazyRow(state = list, contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(eps) { ep -> EpisodeNumber(ep, ep == playing, { onPlay(ep) }, { onDownload(ep) }) }
    }
}

/** "Cast" with an arrow: the people show only after a tap. */
@Composable
internal fun CastBlock(cast: List<CastMember>, open: Boolean, onToggle: () -> Unit, all: Boolean, onAll: () -> Unit, onPerson: (CastMember) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.clip(CircleShape).clickable(onClick = onToggle).padding(end = 8.dp, top = 6.dp, bottom = 6.dp).testTag("cast_button"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BlockTitle("Cast")
                Spacer(Modifier.width(4.dp))
                Arrow(open, TextPrimary)
            }
            Spacer(Modifier.weight(1f))
            if (open && cast.size > 4) Text(
                if (all) "Show less" else "See all", color = TextSecondary, style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp),
                modifier = Modifier.clip(CircleShape).clickable(onClick = onAll).padding(horizontal = 8.dp, vertical = 5.dp).testTag("cast_all")
            )
        }
        androidx.compose.animation.AnimatedVisibility(open) {
            if (all) Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                cast.chunked(4).forEach { row ->
                    Row(Modifier.fillMaxWidth()) {
                        row.forEach { m -> Box(Modifier.weight(1f), contentAlignment = Alignment.TopCenter) { Person(m, onPerson) } }
                        repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            } else LazyRow(Modifier.padding(top = 8.dp), contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(cast) { m -> Person(m, onPerson) }
            }
        }
    }
}

@Composable
private fun Person(m: CastMember, onPerson: (CastMember) -> Unit) {
    Column(
        Modifier.width(80.dp).clip(RoundedCornerShape(14.dp)).clickable { onPerson(m) }.padding(vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(Modifier.size(64.dp).glassBubble(CircleShape), contentAlignment = Alignment.Center) {
            // The initials stay underneath, so a missing photo never leaves an empty circle.
            Text(
                m.name.split(' ').filter { it.isNotBlank() }.let { w -> listOfNotNull(w.firstOrNull(), w.drop(1).lastOrNull()) }.joinToString("") { it.take(1).uppercase() },
                color = TextPrimary, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, fontSize = 19.sp)
            )
            if (m.avatarUrl.isNotBlank()) AsyncImage(m.avatarUrl, m.name, Modifier.fillMaxSize().padding(2.dp).clip(CircleShape), contentScale = ContentScale.Crop)
        }
        Spacer(Modifier.height(7.dp))
        Text(m.name, color = TextPrimary, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.5.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold))
        if (m.role.isNotBlank()) Text(m.role, color = TextSecondary, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp))
    }
}
