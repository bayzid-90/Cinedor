package com.example.ui.screens

import com.example.ui.components.snowHeader

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.TheaterComedy
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.example.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.WatchHistoryItem
import com.example.data.model.ContentKind
import com.example.data.model.MediaItem
import com.example.data.model.kind
import com.example.ui.components.ContinueWatchingCard
import com.example.ui.components.HeroBannerCarousel
import com.example.ui.components.PosterCard
import com.example.ui.components.SectionHeaderRow
import com.example.ui.components.ShimmerPosterRow
import com.example.ui.components.glassAccent
import com.example.ui.components.glassBackground
import com.example.ui.components.glassBubble
import com.example.ui.components.liquidGlass
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.ui.draw.shadow
import dev.chrisbanes.haze.hazeSource
import com.example.ui.theme.CinetorRed
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodel.UiState

/**
 * K-Drama / C-Drama / Anime page: laid out exactly like Home — poster carousel on top,
 * Continue Watching, then shelves (Trending, Top Rated, New, by genre) and a full grid.
 */
@Composable
fun CollectionHomeScreen(
    kind: ContentKind,
    itemsState: UiState<List<MediaItem>>,
    history: List<WatchHistoryItem>,
    watchlistIds: Set<String>,
    onOpenMedia: (MediaItem) -> Unit,
    onToggleWatchlist: (MediaItem) -> Unit,
    onResumeHistory: (WatchHistoryItem) -> Unit,
    onRemoveHistory: (String) -> Unit,
    onSearch: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    loadingMore: Boolean = false,
    onLoadMore: () -> Unit = {},
    /** The servers' Home rows of this kind ("Top Anime Series", "Original K-Drama"…). */
    homeRows: List<com.example.data.model.HomeSection> = emptyList(),
    refreshing: Boolean = false,
    onRefresh: () -> Unit = onRetry
) {
    val (title, subtitle, colors, icon) = when (kind) {
        ContentKind.KDRAMA -> Quad("K-Drama", "Korean dramas", listOf(Color(0xFFFF4F8B), Color(0xFFB0124F)), Icons.Rounded.Favorite)
        ContentKind.CDRAMA -> Quad("C-Drama", "Chinese & Taiwanese dramas", listOf(Color(0xFFFF7A3D), Color(0xFFC2260E)), Icons.Rounded.TheaterComedy)
        else -> Quad("Anime", "Sub & Dub anime", listOf(Color(0xFF8B5CF6), Color(0xFF4C1D95)), Icons.Rounded.AutoAwesome)
    }
    val all = (itemsState as? UiState.Success)?.data.orEmpty()
    // Keep the same slider while more titles keep arriving (it refreshes once when 12+ are in).
    val hero = remember(kind, all.size >= 12) {
        all.filter { it.backdropUrl.isNotBlank() || it.posterUrl.isNotBlank() }
            .sortedByDescending { it.rating.toDoubleOrNull() ?: 0.0 }.take(10)
    }
    val mine = remember(history, kind) { history.filter { it.toMediaItem().kind == kind } }

    val haze = remember { dev.chrisbanes.haze.HazeState() }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val refresh = { if (!refreshing) onRefresh() }
    com.example.ui.components.OnTabTappedAgain(listState, refresh)
    Box(modifier.fillMaxSize().glassBackground()) {
        com.example.ui.components.PullRefresh(
            refreshing, refresh, Modifier.fillMaxSize().hazeSource(haze),
            top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 100.dp
        ) {
        LazyColumn(
            Modifier.fillMaxSize(), state = listState,
            contentPadding = PaddingValues(
                top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 104.dp,
                bottom = 120.dp
            )
        ) {
            // Rows that arrive later go in under this line, so the page stays at its top while it fills.
            item(key = "top") { Spacer(Modifier.height(1.dp)) }
            when {
                itemsState is UiState.Loading -> item(key = "loading") {
                    Box(
                        Modifier.fillMaxWidth().height(300.dp).padding(horizontal = 48.dp)
                            .clip(RoundedCornerShape(28.dp)).background(Color.White.copy(alpha = 0.08f))
                    )
                    Spacer(Modifier.height(20.dp)); ShimmerPosterRow()
                    Spacer(Modifier.height(20.dp)); ShimmerPosterRow()
                }
                itemsState is UiState.Error || all.isEmpty() -> item(key = "empty") {
                    Column(Modifier.fillMaxWidth().padding(vertical = 80.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            if (itemsState is UiState.Error) "লোড হয়নি — আবার চেষ্টা করুন" else "কিছু পাওয়া যায়নি",
                            color = TextSecondary
                        )
                        Spacer(Modifier.height(14.dp))
                        Text(
                            "Retry", color = Color.White, fontWeight = FontWeight.Bold,
                            modifier = Modifier.clip(CircleShape).background(Brush.linearGradient(colors)).clickable(onClick = onRetry)
                                .padding(horizontal = 26.dp, vertical = 10.dp)
                        )
                    }
                }
                else -> {
                    if (hero.isNotEmpty()) item(key = "hero") {
                        HeroBannerCarousel(
                            banners = hero,
                            watchlistIds = watchlistIds,
                            onPlayClick = onOpenMedia,
                            onToggleWatchlist = onToggleWatchlist
                        )
                        Spacer(Modifier.height(14.dp))
                    }
                    if (mine.isNotEmpty()) item(key = "continue") {
                        SectionHeaderRow(title = "Continue Watching")
                        Spacer(Modifier.height(10.dp))
                        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(mine.distinctBy { it.id }.take(10), key = { it.id }) { entry ->
                                ContinueWatchingCard(
                                    history = entry,
                                    onClick = { onResumeHistory(entry) },
                                    onRemove = { onRemoveHistory(entry.id) }
                                )
                            }
                        }
                        Spacer(Modifier.height(18.dp))
                    }
                    homeRows.forEach { homeShelf(it, numbered = it.isRanked, onOpen = onOpenMedia) }
                    shelf("Trending", all.take(16), onOpenMedia)
                    shelf("Top Rated", all.filter { (it.rating.toDoubleOrNull() ?: 0.0) > 0 }
                        .sortedByDescending { it.rating.toDoubleOrNull() ?: 0.0 }.take(16), onOpenMedia)
                    shelf("New Releases", all.filter { it.year.toIntOrNull() != null }
                        .sortedByDescending { it.year.toIntOrNull() ?: 0 }.take(16), onOpenMedia)
                    val byGenre = all.flatMap { m -> m.genres.take(2).map { it to m } }
                        .groupBy({ it.first }, { it.second })
                        .filter { it.value.size >= 4 }
                        .entries.sortedByDescending { it.value.size }.take(5)
                    byGenre.forEach { (g, list) -> shelf(g, list.distinctBy { it.id }.take(16), onOpenMedia) }

                    item(key = "all_header") {
                        SectionHeaderRow(title = "All $title")
                        Spacer(Modifier.height(10.dp))
                    }
                    items(all.chunked(3), key = { row -> "row_" + row.first().id }) { rowItems ->
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            rowItems.forEach { m -> PosterCard(item = m, onClick = { onOpenMedia(m) }, modifier = Modifier.weight(1f)) }
                            repeat(3 - rowItems.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                    // Endless scroll: reaching the bottom loads more titles.
                    item(key = "more_" + all.size) {
                        androidx.compose.runtime.LaunchedEffect(all.size, loadingMore) { if (!loadingMore) onLoadMore() }
                        Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                            if (loadingMore) CircularProgressIndicator(color = CinetorRed, strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
                        }
                    }
                }
            }
        }
        }

        // Same sticky header as Home: logo + CINEDOR, refresh / bell / search, then the page pill.
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .liquidGlass(RoundedCornerShape(bottomStart = 26.dp, bottomEnd = 26.dp), state = haze)
                .snowHeader()
                .statusBarsPadding()
                .padding(top = 6.dp, bottom = 8.dp)
        ) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.foundation.Image(
                    painter = androidx.compose.ui.res.painterResource(com.example.R.drawable.cinedor_logo),
                    contentDescription = "Cinedor",
                    modifier = Modifier.size(30.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = androidx.compose.ui.text.buildAnnotatedString {
                        withStyle(androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.Light)) { append("CINE") }
                        withStyle(androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.Black)) { append("DOR") }
                    },
                    style = MaterialTheme.typography.titleLarge.copy(fontSize = 19.sp, letterSpacing = 4.sp),
                    color = TextPrimary,
                    maxLines = 1
                )
                Spacer(Modifier.weight(1f))
                com.example.ui.components.NotificationBellButton(40)
                Spacer(Modifier.width(10.dp))
                Box(
                    Modifier.size(40.dp)
                        .shadow(6.dp, CircleShape, ambientColor = Color.Black.copy(alpha = 0.10f), spotColor = Color.Black.copy(alpha = 0.18f))
                        .glassBubble(CircleShape)
                        .clickable(onClick = onSearch),
                    contentAlignment = Alignment.Center
                ) { Icon(Icons.Rounded.Search, contentDescription = "Search", tint = TextPrimary, modifier = Modifier.size(21.dp)) }
            }
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier.padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    Modifier.height(34.dp).shadow(4.dp, CircleShape, spotColor = CinetorRed).glassAccent(CircleShape).padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, fontSize = 13.5.sp), color = com.example.ui.theme.OnAccent, maxLines = 1)
                }
                Text(
                    if (all.isEmpty()) subtitle else "$subtitle • ${all.size} titles",
                    color = TextSecondary, fontSize = 12.sp, maxLines = 1
                )
            }
        }
    }
}

private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

private fun androidx.compose.foundation.lazy.LazyListScope.shelf(
    title: String,
    list: List<MediaItem>,
    onOpenMedia: (MediaItem) -> Unit
) {
    if (list.size < 3) return
    item(key = "shelf_$title") {
        SectionHeaderRow(title = title)
        Spacer(Modifier.height(10.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(list, key = { "s_${title}_${it.source}_${it.id}" }) { item ->
                PosterCard(item = item, onClick = { onOpenMedia(item) })
            }
        }
        Spacer(Modifier.height(18.dp))
    }
}
