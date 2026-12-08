package com.example.ui.screens

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.SeasonInfo
import com.example.ui.components.glassAccent
import com.example.ui.components.glassFill
import com.example.ui.components.glassRim
import com.example.ui.theme.AccentBright
import com.example.ui.theme.CinedorMagenta
import com.example.ui.theme.CinetorRedSoft
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary

/** One choice in the Watch options card (a language, a subtitle or a quality). */
internal data class WatchChoice(
    val key: String,
    val label: String,
    val selected: Boolean,
    val locked: Boolean = false,
    val onPick: () -> Unit
)

private val CardShape = RoundedCornerShape(24.dp)
private val ChipShape = RoundedCornerShape(14.dp)

private fun Modifier.watchCard(): Modifier = this.glassFill(CardShape, 0.32f).glassRim(CardShape)

/**
 * "Watch options" under the video: Language and Subtitle side by side, Quality below
 * (highest first). Everything is visible at once — one tap to change.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WatchOptionsCard(
    languages: List<WatchChoice>,
    subtitles: List<WatchChoice>,
    qualities: List<WatchChoice>,
    languageTitle: String = "Language",
    modifier: Modifier = Modifier
) {
    if (languages.isEmpty() && subtitles.isEmpty() && qualities.isEmpty()) return
    Column(
        modifier = modifier
            .fillMaxWidth()
            .watchCard()
            .padding(14.dp)
            .animateContentSize()
    ) {
        CardTitle("Watch options")
        Spacer(Modifier.height(12.dp))
        if (languages.isNotEmpty() || subtitles.isNotEmpty()) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    SectionPill(Icons.Rounded.Translate, languageTitle)
                    Spacer(Modifier.height(8.dp))
                    ChoiceColumn(languages.ifEmpty { listOf(WatchChoice("orig", "Original", true) {}) }, "lang")
                }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    SectionPill(Icons.Rounded.ClosedCaption, "Subtitle")
                    Spacer(Modifier.height(8.dp))
                    if (subtitles.isEmpty()) EmptyNote("No subtitles")
                    else ChoiceColumn(subtitles, "sub")
                }
            }
        }
        if (qualities.isNotEmpty()) {
            Spacer(Modifier.height(16.dp))
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                SectionPill(Icons.Rounded.HighQuality, "Quality")
                Spacer(Modifier.height(10.dp))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    qualities.forEach { q ->
                        Chip(q, Modifier.widthIn(min = 84.dp).testTag("quality_chip_${q.label}"))
                    }
                }
            }
        }
    }
}

/**
 * Season and Episode, like the Watch options card: seasons listed on the left, the episode
 * numbers of the chosen season on the right (all of them, in order).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SeasonEpisodeCard(
    seasons: List<SeasonInfo>,
    selectedSeason: Int,
    selectedEpisode: Int,
    onSelectEpisode: (season: Int, episode: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val current = seasons.firstOrNull { it.seasonNumber == selectedSeason } ?: seasons.firstOrNull() ?: return
    if (current.episodes.isEmpty()) return
    var showAll by remember(current.seasonNumber) { mutableStateOf(false) }
    val many = current.episodes.size > 24
    val eps = if (many && !showAll) current.episodes.take(24) else current.episodes
    Row(
        modifier = modifier
            .fillMaxWidth()
            .watchCard()
            .padding(14.dp)
            .animateContentSize(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (seasons.size > 1) {
            Column(Modifier.weight(0.48f), horizontalAlignment = Alignment.CenterHorizontally) {
                SectionPill(Icons.Rounded.VideoLibrary, "Season")
                Spacer(Modifier.height(8.dp))
                ChoiceColumn(
                    seasons.map { se ->
                        WatchChoice(
                            key = "se_${se.seasonNumber}",
                            label = se.title.ifBlank { "Season ${se.seasonNumber}" },
                            selected = se.seasonNumber == current.seasonNumber
                        ) {
                            onSelectEpisode(se.seasonNumber, se.episodes.firstOrNull()?.episode ?: 1)
                        }
                    },
                    "season"
                )
            }
        }
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            SectionPill(Icons.Rounded.PlaylistPlay, "Episode")
            Spacer(Modifier.height(4.dp))
            Text(
                "${current.title.ifBlank { "Season ${current.seasonNumber}" }} · ${current.episodes.size} episodes",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                color = TextMuted,
                maxLines = 1
            )
            Spacer(Modifier.height(8.dp))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                eps.forEach { ep ->
                    val sel = ep.season == selectedSeason && ep.episode == selectedEpisode
                    Box(
                        modifier = Modifier
                            .size(width = 46.dp, height = 40.dp)
                            .then(if (sel) Modifier.glassAccent(ChipShape) else Modifier.glassFill(ChipShape, 0.12f).glassRim(ChipShape, 0.6f))
                            .clickable { onSelectEpisode(ep.season, ep.episode) }
                            .testTag("episode_chip_${ep.season}_${ep.episode}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            ep.episode.toString().padStart(2, '0'),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = if (sel) FontWeight.Black else FontWeight.SemiBold, fontSize = 13.sp),
                            color = if (sel) Color.White else TextPrimary
                        )
                    }
                }
                if (many) {
                    Box(
                        modifier = Modifier
                            .height(40.dp)
                            .glassFill(ChipShape, 0.12f).glassRim(ChipShape, 0.6f)
                            .clickable { showAll = !showAll }
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            if (showAll) "Less" else "All ${current.episodes.size}",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold, fontSize = 12.sp),
                            color = AccentBright
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CardTitle(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(5.dp, 18.dp).clip(RoundedCornerShape(3.dp))
                .background(Brush.verticalGradient(listOf(AccentBright, CinedorMagenta)))
        )
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold, fontSize = 17.sp), color = TextPrimary)
    }
}

/** Section heading as a soft pill: icon + name. */
@Composable
private fun SectionPill(icon: ImageVector, text: String) {
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(CinetorRedSoft)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = AccentBright, modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(5.dp))
        Text(text, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.ExtraBold, fontSize = 14.sp), color = TextPrimary,
            maxLines = 1, softWrap = false)
    }
}

/** Choices one under another; long lists show 5 and a "More" chip. */
@Composable
private fun ChoiceColumn(items: List<WatchChoice>, tag: String) {
    var all by remember(items.size) { mutableStateOf(false) }
    val max = 5
    // Keep the selected one visible even when the list is cut.
    val shown = if (items.size <= max + 1 || all) items else {
        val head = items.take(max)
        val sel = items.firstOrNull { it.selected }
        if (sel != null && sel !in head) head.dropLast(1) + sel else head
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        shown.forEach { Chip(it, Modifier.fillMaxWidth().testTag("${tag}_chip_${it.key}")) }
        if (items.size > max + 1) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 34.dp)
                    .clip(ChipShape)
                    .clickable { all = !all },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    if (all) "Show less" else "More (${items.size - shown.size})",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = AccentBright
                )
            }
        }
    }
}

@Composable
private fun Chip(c: WatchChoice, modifier: Modifier) {
    Row(
        modifier = modifier
            .heightIn(min = 38.dp)
            .then(if (c.selected) Modifier.glassAccent(ChipShape) else Modifier.glassFill(ChipShape, 0.12f).glassRim(ChipShape, 0.6f))
            .clickable(enabled = !c.selected) { c.onPick() }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        if (c.locked) {
            Icon(Icons.Rounded.Lock, contentDescription = null, tint = if (c.selected) Color.White else TextMuted, modifier = Modifier.size(13.dp))
            Spacer(Modifier.width(4.dp))
        }
        Text(
            c.label,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = if (c.selected) FontWeight.ExtraBold else FontWeight.SemiBold, fontSize = 13.5.sp),
            color = if (c.selected) Color.White else TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun EmptyNote(text: String) {
    Box(
        Modifier.fillMaxWidth().heightIn(min = 38.dp).glassFill(ChipShape, 0.06f),
        contentAlignment = Alignment.Center
    ) {
        Text(text, style = MaterialTheme.typography.labelMedium, color = TextMuted)
    }
}
