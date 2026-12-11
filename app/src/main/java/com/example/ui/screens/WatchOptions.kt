package com.example.ui.screens

import com.example.ui.components.glassBubble
import androidx.compose.ui.draw.shadow
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import com.example.ui.theme.SolidSurfaceVariant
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

/** A plain round button (Download, My List, Share) shown in the same rows as the options. */
internal data class WatchAction(
    val icon: ImageVector,
    val label: String,
    val active: Boolean,
    val tag: String,
    val onClick: () -> Unit
)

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
 * "Watch options" under the video: round buttons like Download / My List / Share — Language,
 * Subtitle, Quality and Season. Tap one and its choices slide in smoothly under the row.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WatchOptionsCard(
    languages: List<WatchChoice>,
    subtitles: List<WatchChoice>,
    qualities: List<WatchChoice>,
    languageTitle: String = "Language",
    modifier: Modifier = Modifier,
    seasons: List<WatchChoice> = emptyList(),
    initiallyOpen: String? = null,
    actions: List<WatchAction> = emptyList(),
    episodes: List<WatchChoice> = emptyList(),
    episodesTitle: String = "Episodes"
) {
    if (actions.isEmpty() && languages.isEmpty() && subtitles.isEmpty() && qualities.isEmpty() && seasons.isEmpty()) return
    val langs = languages.ifEmpty { listOf(WatchChoice("orig", "Original", true) {}) }
    var open by remember { mutableStateOf(initiallyOpen) }
    // Keep the last opened list while it slides away.
    var shownKey by remember { mutableStateOf(initiallyOpen) }
    if (open != null) shownKey = open
    // No box around it: the same row, size and spacing as Download / My List / Share above,
    // always 4 slots so every button sits right under the one above it.
    Column(modifier = modifier.fillMaxWidth()) {
        fun toggle(k: String) { open = if (open == k) null else k }
        // One set of round buttons: Download, My List, Share, then Language, Subtitle, Quality, Season.
        // The option buttons only open their list when tapped.
        val buttons = actions + listOf(
            WatchAction(Icons.Rounded.Translate, languageTitle.ifBlank { "Language" }, open == "a", "wo_language") { toggle("a") },
            WatchAction(Icons.Rounded.ClosedCaption, "Subtitle", open == "s", "wo_subtitle") { if (subtitles.isNotEmpty()) toggle("s") },
            WatchAction(Icons.Rounded.HighQuality, "Quality", open == "q", "wo_quality") { if (qualities.isNotEmpty()) toggle("q") }
        ) + (if (seasons.size > 1) listOf(WatchAction(Icons.Rounded.VideoLibrary, "Season", open == "se", "wo_season") { toggle("se") }) else emptyList()) +
            (if (episodes.isNotEmpty()) listOf(WatchAction(Icons.Rounded.PlaylistPlay, "Episode", open == "ep", "wo_episode") { toggle("ep") }) else emptyList())
        // Download: one wide glowing button. Everything else: a glass keypad (cells split by hairlines).
        val primary = buttons.firstOrNull { it.tag == "detail_download_button" }
        val rest = buttons.filter { it !== primary }
        if (primary != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .shadow(16.dp, RoundedCornerShape(18.dp), ambientColor = AccentBright, spotColor = AccentBright)
                    .glassAccent(RoundedCornerShape(18.dp))
                    .clickable(onClick = primary.onClick)
                    .testTag(primary.tag),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(primary.icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(10.dp))
                Text(
                    primary.label,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold, fontSize = 16.sp),
                    color = Color.White
                )
            }
            Spacer(Modifier.height(10.dp))
        }
        Column(
            Modifier
                .fillMaxWidth()
                .glassBubble(RoundedCornerShape(22.dp))
        ) {
            rest.chunked(4).forEachIndexed { i, row ->
                if (i > 0) Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp).height(1.dp).background(Color.White.copy(alpha = 0.12f)))
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                    row.forEachIndexed { j, b ->
                        if (j > 0) Box(Modifier.width(1.dp).fillMaxHeight().padding(vertical = 12.dp).background(Color.White.copy(alpha = 0.12f)))
                        KeypadCell(b, Modifier.weight(1f))
                    }
                    repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        androidx.compose.animation.AnimatedVisibility(
            visible = open != null,
            enter = androidx.compose.animation.expandVertically(androidx.compose.animation.core.tween(260)) +
                androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(260)) +
                androidx.compose.animation.slideInVertically(androidx.compose.animation.core.tween(260)) { -it / 4 },
            exit = androidx.compose.animation.shrinkVertically(androidx.compose.animation.core.tween(200)) +
                androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(160))
        ) {
            val list = when (shownKey) { "a" -> langs; "s" -> subtitles; "q" -> qualities; "se" -> seasons; "ep" -> episodes; else -> emptyList() }
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp)
                    .glassFill(RoundedCornerShape(18.dp), 0.08f)
                    .padding(10.dp)
            ) {
                Text(
                    when (shownKey) { "a" -> languageTitle.ifBlank { "Language" }; "s" -> "Subtitle"; "q" -> "Quality"; "ep" -> episodesTitle; else -> "Season" },
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = TextMuted,
                    modifier = Modifier.padding(start = 2.dp, bottom = 8.dp)
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (shownKey == "ep") list.forEach { c ->
                        // Episodes: round number buttons.
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .then(if (c.selected) Modifier.glassAccent(CircleShape) else Modifier.glassFill(CircleShape, 0.28f).glassRim(CircleShape))
                                .clickable { c.onPick(); open = null }
                                .testTag("wo_chip_ep_${c.key}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                c.label,
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = if (c.selected) FontWeight.Black else FontWeight.SemiBold, fontSize = 13.sp),
                                color = if (c.selected) Color.White else TextPrimary
                            )
                        }
                    } else list.forEach { c ->
                        SmallChip(c.copy(onPick = { c.onPick(); open = null }), Modifier.testTag("wo_chip_${shownKey}_${c.key}"))
                    }
                }
            }
        }
    }
}

/** One cell of the glass keypad: icon in a small glass dot, name underneath; lit when switched on. */
@Composable
private fun KeypadCell(b: WatchAction, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clickable(onClick = b.onClick)
            .then(if (b.active) Modifier.background(Brush.verticalGradient(listOf(AccentBright.copy(alpha = 0.22f), Color.Transparent))) else Modifier)
            .padding(vertical = 12.dp)
            .testTag(b.tag),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier
                .size(38.dp)
                .then(if (b.active) Modifier.glassAccent(CircleShape) else Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.08f))),
            contentAlignment = Alignment.Center
        ) {
            Icon(b.icon, contentDescription = b.label, tint = if (b.active) Color.White else TextPrimary, modifier = Modifier.size(21.dp))
        }
        Spacer(Modifier.height(6.dp))
        Text(
            b.label,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold, fontSize = 11.5.sp),
            color = if (b.active) AccentBright else TextPrimary,
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
        )
    }
}

/** Episode numbers of the chosen season, in order (the season is picked in Watch options). */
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
    val many = current.episodes.size > 30
    val eps = if (many && !showAll) current.episodes.take(30) else current.episodes
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp)
            .animateContentSize()
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CardTitle("Episodes")
            Spacer(Modifier.width(8.dp))
            Text(
                "${current.title.ifBlank { "Season ${current.seasonNumber}" }} · ${current.episodes.size} episodes",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                color = TextMuted,
                maxLines = 1
            )
        }
        Spacer(Modifier.height(12.dp))
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            eps.forEach { ep ->
                val sel = ep.season == selectedSeason && ep.episode == selectedEpisode
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .then(if (sel) Modifier.glassAccent(CircleShape) else Modifier.glassFill(CircleShape, 0.28f).glassRim(CircleShape))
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
                        .height(44.dp)
                        .glassFill(CircleShape, 0.28f).glassRim(CircleShape)
                        .clickable { showAll = !showAll }
                        .padding(horizontal = 14.dp),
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

/** A button that shows only its name; tapping it pops up its choices under it. */
@Composable
private fun OptionButton(
    icon: ImageVector,
    title: String,
    choices: List<WatchChoice>,
    tag: String,
    modifier: Modifier,
    startOpen: Boolean = false
) {
    var open by remember { mutableStateOf(startOpen) }
    val enabled = choices.isNotEmpty()
    Box(modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 46.dp)
                .then(if (open) Modifier.glassAccent(ChipShape) else Modifier.glassFill(ChipShape, 0.14f).glassRim(ChipShape, 0.7f))
                .clickable(enabled = enabled) { open = !open }
                .padding(horizontal = 12.dp)
                .testTag("wo_$tag"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(icon, contentDescription = null, tint = if (open) Color.White else AccentBright, modifier = Modifier.size(17.dp))
            Spacer(Modifier.width(7.dp))
            Text(
                title,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.ExtraBold, fontSize = 14.sp),
                color = if (open) Color.White else if (enabled) TextPrimary else TextMuted,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.width(5.dp))
            Icon(
                if (open) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                contentDescription = null,
                tint = if (open) Color.White else TextMuted,
                modifier = Modifier.size(18.dp)
            )
        }
        androidx.compose.material3.DropdownMenu(
            expanded = open && enabled,
            onDismissRequest = { open = false },
            shape = RoundedCornerShape(18.dp),
            containerColor = SolidSurfaceVariant,
            modifier = Modifier.widthIn(min = 170.dp).heightIn(max = 340.dp)
        ) {
            choices.forEach { c ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                        .clip(ChipShape)
                        .then(if (c.selected) Modifier.glassAccent(ChipShape) else Modifier)
                        .clickable { open = false; if (!c.selected) c.onPick() }
                        .padding(horizontal = 14.dp, vertical = 11.dp)
                        .testTag("${tag}_chip_${c.key}"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (c.locked) {
                        Icon(Icons.Rounded.Lock, contentDescription = null, tint = if (c.selected) Color.White else TextMuted, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(
                        c.label,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = if (c.selected) FontWeight.ExtraBold else FontWeight.SemiBold, fontSize = 14.sp),
                        color = if (c.selected) Color.White else TextPrimary,
                        maxLines = 1,
                        modifier = Modifier.weight(1f)
                    )
                    if (c.selected) Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

/** Small button: icon, a tiny name on top and the current choice, with ▾ / ▴. */
@Composable
private fun SmallButton(
    icon: ImageVector,
    title: String?,
    value: String,
    open: Boolean,
    modifier: Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Row(
        modifier = modifier
            .heightIn(min = 44.dp)
            .then(if (open) Modifier.glassAccent(ChipShape) else Modifier.glassFill(ChipShape, 0.12f).glassRim(ChipShape, 0.6f))
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 9.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = if (open) Color.White else AccentBright, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Column(Modifier.weight(1f, fill = false)) {
            if (title != null) Text(
                title, style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp, fontWeight = FontWeight.Medium),
                color = if (open) Color.White.copy(alpha = 0.85f) else TextMuted, maxLines = 1
            )
            Text(
                value, style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.5.sp, fontWeight = FontWeight.Bold),
                color = if (open) Color.White else if (enabled) TextPrimary else TextMuted,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(2.dp))
        Text(if (open) "▴" else "▾", fontSize = 11.sp, color = if (open) Color.White else TextMuted)
    }
}

/** Small choice chip used inside an opened button. */
@Composable
private fun SmallChip(c: WatchChoice, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .height(38.dp)
            .then(if (c.selected) Modifier.glassAccent(CircleShape) else Modifier.glassFill(CircleShape, 0.28f).glassRim(CircleShape))
            .clickable(enabled = !c.selected) { c.onPick() }
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (c.locked) {
            Icon(Icons.Rounded.Lock, contentDescription = null, tint = if (c.selected) Color.White else TextMuted, modifier = Modifier.size(12.dp))
            Spacer(Modifier.width(4.dp))
        }
        Text(
            c.label,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = if (c.selected) FontWeight.ExtraBold else FontWeight.SemiBold, fontSize = 12.5.sp),
            color = if (c.selected) Color.White else TextPrimary,
            maxLines = 1
        )
    }
}

@Composable
private fun CardTitle(text: String, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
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
    val max = 4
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
