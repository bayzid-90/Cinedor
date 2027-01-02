package com.example.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.local.WatchHistoryItem
import com.example.data.model.EpisodeInfo
import com.example.data.model.MediaDetail
import com.example.data.model.MediaItem
import com.example.data.remote.TitleVersions
import com.example.tv.DetailUi
import com.example.tv.Load

@Composable
fun DetailScreen(
    ui: DetailUi,
    inMyList: Boolean,
    saved: WatchHistoryItem?,
    onPlay: (season: Int, episode: Int, startMs: Long) -> Unit,
    onToggleList: () -> Unit,
    onSeason: (Int) -> Unit,
    onPickVersion: (MediaItem) -> Unit = {},
    onOpenRelated: (MediaItem) -> Unit,
    onBack: () -> Unit = {}
) {
    val item = ui.item
    val dims = LocalTvDims.current
    val detail = (ui.detail as? Load.Ready)?.data
    val playFocus = remember { FocusRequester() }
    LaunchedEffect(item.id) { playFocus.focusSoon() }

    Box(Modifier.fillMaxSize().background(TvColors.Background)) {
        val list = androidx.compose.foundation.lazy.rememberLazyListState()
        TvBackdrop(item, 0.dp, under = 0.dp, full = true, dim = { if (list.firstVisibleItemIndex > 0) 0.7f else (list.firstVisibleItemScrollOffset / 700f).coerceAtMost(0.7f) })

        LazyColumn(
            state = list,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = if (dims.compact) 16.dp else 28.dp, bottom = 48.dp)
        ) {
            item(key = "info") {
                Column(Modifier.padding(horizontal = dims.edge).fillMaxWidth(dims.infoFraction)) {
                    TvButton("", onClick = onBack, icon = TvIcons.Back, primary = false, label = "Back")
                    Spacer(Modifier.height(if (dims.compact) 14.dp else if (ui.isMovie) 52.dp else 20.dp))
                    Text(
                        TitleVersions.displayTitle(item.title),
                        color = TvColors.Text,
                        fontFamily = Outfit,
                        fontSize = dims.detailTitle,
                        lineHeight = dims.detailTitle * 1.1f,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(8.dp))
                    Spacer(Modifier.height(4.dp))
                    MetaChips(item.rating, listOf(
                        item.year.take(4),
                        detail?.durationText.orEmpty(),
                        if (!ui.isMovie && detail != null && detail.seasons.isNotEmpty()) "${detail.seasons.size} season" + (if (detail.seasons.size > 1) "s" else "") else ""
                    ) + rememberGenres(item, ui.versions.size))
                    Spacer(Modifier.height(12.dp))
                    val synopsis = detail?.synopsis?.ifBlank { item.description } ?: item.description
                    if (synopsis.isNotBlank()) {
                        Text(synopsis, color = TvColors.TextDim, fontSize = 14.sp, lineHeight = 21.sp, maxLines = if (ui.isMovie) 3 else 2, overflow = TextOverflow.Ellipsis)
                    }
                    if (detail != null && detail.audioLanguages.isNotEmpty() && detail.dubs.isEmpty() && ui.versions.size < 2) {
                        Spacer(Modifier.height(8.dp))
                        Text("Audio: " + detail.audioLanguages.joinToString(", "), color = TvColors.TextDim, fontSize = 13.sp)
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(
                        // (Room for the white line and the red light around the buttons.)
                        Modifier.offset(x = (-24).dp).horizontalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val resumeMs = if (saved != null && saved.progressFraction in 0.02f..0.95f) saved.positionMs else 0L
                        val playLabel = when {
                            resumeMs > 0L && ui.isMovie -> "Resume"
                            resumeMs > 0L -> "Resume S${saved?.season} E${saved?.episode}"
                            ui.isMovie -> "Play"
                            else -> "Play S${ui.season} E1"
                        }
                        TvButton(
                            text = if (ui.streamLoading) "Starting…" else if (ui.streamError != null) "Try again" else playLabel,
                            icon = TvIcons.Play,
                            focusRequester = playFocus,
                            onClick = {
                                if (ui.streamLoading) Unit else when {
                                    resumeMs > 0L && saved != null ->
                                        onPlay(if (ui.isMovie) 0 else saved.season, if (ui.isMovie) 0 else saved.episode, resumeMs)
                                    ui.isMovie -> onPlay(0, 0, 0L)
                                    else -> {
                                        val first = detail?.seasons?.firstOrNull { it.seasonNumber == ui.season }?.episodes?.firstOrNull()?.episode ?: 1
                                        onPlay(ui.season, first, 0L)
                                    }
                                }
                            }
                        )
                        TvButton(
                            text = if (inMyList) "In My List" else "My List",
                            icon = if (inMyList) TvIcons.Check else TvIcons.Plus,
                            primary = false,
                            onClick = onToggleList
                        )
                        if (ui.streamLoading || ui.detail is Load.Loading) {
                            CircularProgressIndicator(color = TvColors.Accent, modifier = Modifier.padding(start = 8.dp).width(28.dp).height(28.dp))
                        }
                    }
                    if (ui.streamLoading) {
                        Spacer(Modifier.height(12.dp))
                        Text("Looking on every server at once…", color = TvColors.TextDim, fontSize = 14.sp)
                    }
                    // Said right under Play, where the eyes are.
                    (ui.streamError ?: (ui.detail as? Load.Failed)?.message)?.let {
                        Spacer(Modifier.height(12.dp))
                        Row(
                            Modifier.glass(RoundedCornerShape(20.dp)).padding(horizontal = 18.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            androidx.compose.material3.Icon(TvIcons.Info, contentDescription = null, tint = Color.White, modifier = Modifier.width(24.dp).height(24.dp))
                            Text(it, color = TvColors.Text, fontSize = 14.sp, lineHeight = 21.sp)
                        }
                    }
                    // Every dub: the ones MovieBox lists for this title plus the copies found by search.
                    val versions = remember(item, detail?.dubs, ui.versions, ui.season) {
                        TitleVersions.merge(item, detail?.dubs.orEmpty(), ui.versions, if (ui.isMovie) 0 else ui.season)
                    }
                    if (versions.size > 1) {
                        Spacer(Modifier.height(if (ui.isMovie) 22.dp else 8.dp))
                        Row(
                            Modifier.glass(RoundedCornerShape(50)).padding(start = 18.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            androidx.compose.material3.Icon(TvIcons.Sound, contentDescription = null, tint = Color.White, modifier = Modifier.width(19.dp).height(19.dp))
                            Text("Audio", color = TvColors.Text, fontSize = 13.5.sp, modifier = Modifier.padding(start = 9.dp, end = 4.dp))
                            LazyRow(contentPadding = PaddingValues(start = 9.dp, end = 10.dp, top = 8.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                                items(versions, key = { it.source + ":" + it.id }) { v ->
                                    TvButton(
                                        text = TitleVersions.versionLabel(v, versions),
                                        small = true,
                                        primary = v.id == item.id && v.source == item.source,
                                        onClick = { onPickVersion(v) }
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(if (ui.isMovie) 28.dp else 10.dp))
                }
            }

            if (detail != null && !ui.isMovie && detail.seasons.isNotEmpty()) {
                item(key = "seasons") { SeasonPicker(detail, ui.season, onSeason, dims.edge) }
                item(key = "episodes") {
                    val eps = detail.seasons.firstOrNull { it.seasonNumber == ui.season }?.episodes.orEmpty()
                    EpisodeRow(eps, item, dims.edge, if (dims.compact) 160.dp else 184.dp, { ep -> saved?.takeIf { it.season == (ep.season.takeIf { s -> s > 0 } ?: ui.season) && it.episode == ep.episode }?.progressFraction }) { ep -> onPlay(ep.season.takeIf { it > 0 } ?: ui.season, ep.episode, 0L) }
                }
            }

            if (detail != null && detail.related.isNotEmpty()) {
                item(key = "related") { MediaRow("More like this", detail.related, onOpenRelated) }
            }
        }
    }
}

@Composable
private fun SeasonPicker(detail: MediaDetail, selected: Int, onSeason: (Int) -> Unit, edge: androidx.compose.ui.unit.Dp) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = edge, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items(detail.seasons, key = { it.seasonNumber }) { s ->
            TvButton(
                text = s.title.ifBlank { "Season ${s.seasonNumber}" },
                small = true,
                primary = s.seasonNumber == selected,
                onClick = { onSeason(s.seasonNumber) }
            )
        }
    }
}

@Composable
private fun EpisodeRow(
    episodes: List<EpisodeInfo>, show: MediaItem, edge: androidx.compose.ui.unit.Dp, cardWidth: androidx.compose.ui.unit.Dp,
    progressOf: (EpisodeInfo) -> Float?, onEpisode: (EpisodeInfo) -> Unit
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = edge, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        items(episodes, key = { "${it.season}_${it.episode}" }) { ep ->
            WideCard(
                picture = ep.thumbnailUrl.ifBlank { show.backdropUrl.ifBlank { show.posterUrl } },
                title = "${ep.episode}. " + ep.title.ifBlank { "Episode ${ep.episode}" },
                line = ep.durationText, width = cardWidth, onClick = { onEpisode(ep) }, progress = progressOf(ep)
            )
        }
    }
}
