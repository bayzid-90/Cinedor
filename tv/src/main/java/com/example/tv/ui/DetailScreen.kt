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
        AsyncImage(
            model = item.backdropUrl.ifBlank { item.posterUrl },
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).align(Alignment.TopEnd)
        )
        Box(Modifier.fillMaxSize().background(LeftScrim))
        Box(Modifier.fillMaxSize().background(BottomScrim))

        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = if (dims.compact) 16.dp else 48.dp, bottom = 48.dp)
        ) {
            item(key = "info") {
                Column(Modifier.padding(horizontal = dims.edge).fillMaxWidth(dims.infoFraction)) {
                    // Touch and mouse have no Back key on screen, so they get a button.
                    if (!usingKeys()) {
                        TvButton("Back", onClick = onBack, icon = Icons.AutoMirrored.Rounded.ArrowBack, primary = false)
                        Spacer(Modifier.height(14.dp))
                    }
                    Text(
                        TitleVersions.displayTitle(item.title),
                        color = TvColors.Text,
                        fontSize = dims.detailTitle,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(8.dp))
                    val meta = listOf(
                        item.year,
                        item.rating.takeIf { it.isNotBlank() }?.let { "★ $it" }.orEmpty(),
                        detail?.durationText.orEmpty(),
                        if (!ui.isMovie && detail != null) "${detail.seasons.size} season(s)" else "",
                        item.genres.take(3).joinToString(", ")
                    ).filter { it.isNotBlank() }.joinToString("  •  ")
                    if (meta.isNotBlank()) Text(meta, color = TvColors.TextDim, fontSize = 15.sp)
                    Spacer(Modifier.height(12.dp))
                    val synopsis = detail?.synopsis?.ifBlank { item.description } ?: item.description
                    if (synopsis.isNotBlank()) {
                        Text(synopsis, color = TvColors.Text.copy(alpha = 0.85f), fontSize = 15.sp, maxLines = 5, overflow = TextOverflow.Ellipsis)
                    }
                    if (detail != null && detail.audioLanguages.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text("Audio: " + detail.audioLanguages.joinToString(", "), color = TvColors.TextDim, fontSize = 13.sp)
                    }
                    Spacer(Modifier.height(22.dp))
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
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
                            text = playLabel,
                            icon = Icons.Rounded.PlayArrow,
                            focusRequester = playFocus,
                            onClick = {
                                when {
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
                            icon = if (inMyList) Icons.Rounded.Check else Icons.Rounded.Add,
                            primary = false,
                            onClick = onToggleList
                        )
                        if (ui.streamLoading || ui.detail is Load.Loading) {
                            CircularProgressIndicator(color = TvColors.Accent, modifier = Modifier.padding(start = 8.dp).width(28.dp).height(28.dp))
                        }
                    }
                    // Every dub: the ones MovieBox lists for this title plus the copies found by search.
                    val versions = remember(item, detail?.dubs, ui.versions, ui.season) {
                        TitleVersions.merge(item, detail?.dubs.orEmpty(), ui.versions, if (ui.isMovie) 0 else ui.season)
                    }
                    if (versions.size > 1) {
                        Spacer(Modifier.height(18.dp))
                        Text("Audio", color = TvColors.TextDim, fontSize = 14.sp)
                        Spacer(Modifier.height(8.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(versions, key = { it.source + ":" + it.id }) { v ->
                                TvButton(
                                    text = TitleVersions.versionLabel(v, versions),
                                    primary = v.id == item.id && v.source == item.source,
                                    onClick = { onPickVersion(v) }
                                )
                            }
                        }
                    }
                    ui.streamError?.let {
                        Spacer(Modifier.height(10.dp))
                        Text(it, color = Color(0xFFFF8A80), fontSize = 14.sp)
                    }
                    (ui.detail as? Load.Failed)?.let {
                        Spacer(Modifier.height(10.dp))
                        Text(it.message, color = Color(0xFFFF8A80), fontSize = 14.sp)
                    }
                    Spacer(Modifier.height(28.dp))
                }
            }

            if (detail != null && !ui.isMovie && detail.seasons.isNotEmpty()) {
                item(key = "seasons") { SeasonPicker(detail, ui.season, onSeason, dims.edge) }
                item(key = "episodes") {
                    val eps = detail.seasons.firstOrNull { it.seasonNumber == ui.season }?.episodes.orEmpty()
                    EpisodeRow(eps, item, dims.edge, if (dims.compact) 170.dp else 220.dp) { ep -> onPlay(ep.season.takeIf { it > 0 } ?: ui.season, ep.episode, 0L) }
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
                primary = s.seasonNumber == selected,
                onClick = { onSeason(s.seasonNumber) }
            )
        }
    }
}

@Composable
private fun EpisodeRow(episodes: List<EpisodeInfo>, show: MediaItem, edge: androidx.compose.ui.unit.Dp, cardWidth: androidx.compose.ui.unit.Dp, onEpisode: (EpisodeInfo) -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = edge, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        items(episodes, key = { "${it.season}_${it.episode}" }) { ep ->
            Column(Modifier.width(cardWidth)) {
                TvFocusBox(onClick = { onEpisode(ep) }) {
                    Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(TvColors.Card)) {
                        AsyncImage(
                            model = ep.thumbnailUrl.ifBlank { show.backdropUrl.ifBlank { show.posterUrl } },
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        Text(
                            "E${ep.episode}",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(8.dp)
                                .background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(4.dp))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    ep.title.ifBlank { "Episode ${ep.episode}" },
                    color = TvColors.Text,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (ep.durationText.isNotBlank()) Text(ep.durationText, color = TvColors.TextDim, fontSize = 11.sp)
            }
        }
    }
}
