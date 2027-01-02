package com.example.ui.screens

import com.example.ui.components.silk
import com.example.ui.components.guideSpot
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.example.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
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
import com.example.ui.theme.IsDarkTheme
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

// The part of a title's page under the player. Every colour comes from the app's own theme.

/** Tall poster lettering for a title's name. */
private val PosterFont = FontFamily(Font(com.example.R.font.anton))

/** The name at the left, the poster exactly in the middle, the rating at the right. */
@Composable
internal fun TitleHeader(title: String, facts: List<String>, poster: String, rating: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            TitleName(title.uppercase())
            // A length such as "2h 55m" stays in one piece.
            val shown = facts.filter { it.isNotBlank() }.map { it.replace(' ', '\u00a0') }
            if (shown.isNotEmpty()) Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(color = TextPrimary, fontWeight = FontWeight.Bold)) { append(shown.first()) }
                    shown.drop(1).forEach { append(" · "); append(it) }
                },
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.5.sp, lineHeight = 17.sp), color = TextSecondary,
                modifier = Modifier.padding(top = 5.dp)
            )
        }
        if (poster.isNotBlank()) {
            val shape = RoundedCornerShape(15.dp)
            AsyncImage(
                model = poster, contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.padding(horizontal = 14.dp).size(width = 92.dp, height = 132.dp)
                    .shadow(18.dp, shape, ambientColor = CinetorRed, spotColor = CinetorRed)
                    .clip(shape).border(1.dp, Color.White.copy(alpha = 0.35f), shape).testTag("detail_poster")
            )
        }
        val r = rating.substringBefore("/").trim().toDoubleOrNull()?.takeIf { it > 0 }
        // As wide as the name's side even without a rating, so the poster never leaves the middle.
        if (r != null || poster.isNotBlank()) Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            if (r != null) {
                Text(
                    String.format(java.util.Locale.US, "%.1f", r), fontFamily = PosterFont, fontSize = 34.sp,
                    color = if (IsDarkTheme) Color(0xFFFFC94D) else Color(0xFFC98500)
                )
                Text("Rating", style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp), color = TextSecondary, maxLines = 1)
            }
        }
    }
}

/** The name as large as its side allows: no word is broken, and a long name gets smaller letters. */
@Composable
private fun TitleName(name: String) = BoxWithConstraints {
    val measurer = rememberTextMeasurer()
    val width = constraints.maxWidth
    val size = remember(name, width) {
        (34 downTo 13).firstOrNull { s ->
            val style = TextStyle(fontFamily = PosterFont, fontSize = s.sp)
            name.split(' ').all { measurer.measure(it, style, softWrap = false).size.width <= width } &&
                measurer.measure(name, style, constraints = Constraints(maxWidth = width)).lineCount <= (if (s >= 22) 3 else 4)
        } ?: 13
    }
    androidx.compose.material3.Text(
        name, color = TextPrimary, maxLines = 4, overflow = TextOverflow.Ellipsis,
        fontFamily = PosterFont, fontSize = size.sp, lineHeight = (size * 1.2f).sp, modifier = Modifier.testTag("detail_title")
    )
}

/** Thin line icons, all four drawn with the same line. */
private fun lineIcon(name: String, vararg paths: String): ImageVector = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
    paths.forEach {
        addPath(
            PathParser().parsePathString(it).toNodes(), stroke = SolidColor(Color.White), strokeLineWidth = 1.5f,
            strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round
        )
    }
}.build()

private val LineDownload = lineIcon("Download", "M12 3.5V15.5", "M6.8 10.6L12 15.8L17.2 10.6", "M4.5 20.2H19.5")
private val LineDub = lineIcon("Dub", "M4 10.2V13.8", "M8 6.6V17.4", "M12 3.6V20.4", "M16 7.6V16.4", "M20 10.2V13.8")
private val LineAdd = lineIcon("Add", "M12 4V20", "M4 12H20")
private val LineCheck = lineIcon("Check", "M4.5 12.6L9.8 17.9L19.8 6.6")
private val LineShare = lineIcon("Share", "M20.6 3.4L3.4 9.9L10.6 13.4L14.1 20.6Z", "M20.6 3.4L10.6 13.4")

/** Download, Dub, My list and Share: four equal rings in the theme's colour with their names below. */
@Composable
internal fun TitleActions(
    dubCount: Int, showDownload: Boolean, inList: Boolean,
    onDownload: () -> Unit, onDub: () -> Unit, onList: () -> Unit, onShare: () -> Unit, modifier: Modifier = Modifier
) {
    Row(modifier.fillMaxWidth()) {
        if (showDownload) RingAction(LineDownload, "Download", "detail_download_button", onClick = onDownload, spot = "title_download")
        RingAction(LineDub, if (dubCount > 1) "Dub $dubCount" else "Dub", "detail_dub_button", onClick = onDub, spot = "title_dub")
        RingAction(if (inList) LineCheck else LineAdd, if (inList) "In my list" else "My list", "detail_watchlist_button", inList, onList, spot = "title_list")
        RingAction(LineShare, "Share", "detail_share_button", onClick = onShare)
    }
}

/** [filled]: the ring is full of the theme's colour (the title is in the list). */
@Composable
private fun RowScope.RingAction(icon: ImageVector, label: String, tag: String, filled: Boolean = false, onClick: () -> Unit, spot: String = "") {
    Column(
        Modifier.weight(1f).clip(RoundedCornerShape(18.dp)).clickable(role = Role.Button, onClick = onClick).padding(vertical = 4.dp).testTag(tag)
            // Only as wide as the ring and its name.
            .wrapContentWidth().then(if (spot.isEmpty()) Modifier else Modifier.guideSpot(spot)).widthIn(min = 72.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        val inside = when {
            filled -> CinetorRed
            IsDarkTheme -> Color.Black.copy(alpha = 0.22f)
            else -> Color.White.copy(alpha = 0.55f)
        }
        Box(Modifier.size(50.dp).clip(CircleShape).background(inside).border(1.4.dp, AccentBright, CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = if (filled) Color.White else TextPrimary, modifier = Modifier.size(23.dp))
        }
        Spacer(Modifier.height(8.dp))
        Text(label, color = TextPrimary.copy(alpha = 0.88f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp))
    }
}

/** "Details" with an arrow, like Cast: the genres and the whole story show only after a tap. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DetailsBlock(genres: List<String>, story: String, open: Boolean, onToggle: () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        FoldTitle("Details", open, "details_button", onToggle)
        androidx.compose.animation.AnimatedVisibility(open) {
            val box = RoundedCornerShape(18.dp)
            Column(
                Modifier.fillMaxWidth().padding(top = 6.dp).glassFill(box).glassRim(box).padding(14.dp).testTag("details_box"),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (genres.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    genres.forEach { g ->
                        Text(
                            g, color = TextPrimary, maxLines = 1, style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
                            modifier = Modifier.glassBubble(CircleShape).padding(horizontal = 14.dp, vertical = 6.dp)
                        )
                    }
                }
                if (story.isNotBlank()) Text(
                    story, color = TextPrimary.copy(alpha = 0.88f), style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 21.sp)
                )
            }
        }
    }
}

/** A heading that opens and closes what is under it. */
@Composable
private fun FoldTitle(text: String, open: Boolean, tag: String, onToggle: () -> Unit) = Row(
    Modifier.clip(CircleShape).clickable(role = Role.Button, onClick = onToggle).padding(end = 8.dp, top = 6.dp, bottom = 6.dp).testTag(tag),
    verticalAlignment = Alignment.CenterVertically
) {
    BlockTitle(text)
    Spacer(Modifier.width(4.dp))
    Arrow(open, TextPrimary)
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
    Column(Modifier.silk().fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            FoldTitle("Cast", open, "cast_button", onToggle)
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
            androidx.compose.material3.Text(
                m.name.split(' ').filter { it.isNotBlank() }.let { w -> listOfNotNull(w.firstOrNull(), w.drop(1).lastOrNull()) }.joinToString("") { it.take(1).uppercase() },
                color = TextPrimary, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, fontSize = 19.sp)
            )
            if (m.avatarUrl.isNotBlank()) AsyncImage(m.avatarUrl, m.name, Modifier.fillMaxSize().padding(2.dp).clip(CircleShape), contentScale = ContentScale.Crop)
        }
        Spacer(Modifier.height(7.dp))
        androidx.compose.material3.Text(m.name, color = TextPrimary, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.5.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold))
        if (m.role.isNotBlank()) Text(m.role, color = TextSecondary, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp))
    }
}
