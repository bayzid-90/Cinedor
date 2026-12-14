package com.example.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.local.WatchHistoryItem
import com.example.data.local.WatchlistItem
import com.example.data.model.HomeFeed
import com.example.data.model.MediaItem
import com.example.tv.Load
import com.example.tv.toMediaItem

/** Big picture + title of the poster that has focus, shown above the shelves. */
@Composable
fun HeroHeader(item: MediaItem?, modifier: Modifier = Modifier) {
    val dims = LocalTvDims.current
    Box(modifier.fillMaxWidth().height(dims.hero)) {
        if (item != null) {
            AsyncImage(
                model = item.backdropUrl.ifBlank { item.posterUrl },
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        Box(Modifier.fillMaxSize().background(LeftScrim))
        Box(Modifier.fillMaxSize().background(BottomScrim))
        if (item != null) {
            Column(
                Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = dims.edge, end = dims.edge, bottom = 16.dp)
                    .fillMaxWidth(if (dims.compact) 1f else 0.55f)
            ) {
                Text(
                    com.example.data.remote.TitleVersions.displayTitle(item.title),
                    color = TvColors.Text,
                    fontSize = dims.heroTitle,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                val meta = listOf(
                    item.year,
                    item.rating.takeIf { it.isNotBlank() }?.let { "★ $it" }.orEmpty(),
                    item.mediaType.label,
                    item.genres.take(3).joinToString(", ")
                ).filter { it.isNotBlank() }.joinToString("  •  ")
                if (meta.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(meta, color = TvColors.TextDim, fontSize = 14.sp)
                }
                if (item.description.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        item.description,
                        color = TvColors.TextDim,
                        fontSize = 14.sp,
                        maxLines = if (dims.compact) 2 else 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
fun HomeScreen(
    home: Load<HomeFeed>,
    history: List<WatchHistoryItem>,
    onOpen: (MediaItem) -> Unit,
    onResume: (WatchHistoryItem) -> Unit,
    onRetry: () -> Unit
) {
    when (home) {
        is Load.Loading -> CenterLoading()
        is Load.Failed -> CenterMessage(home.message, "Try again", onRetry)
        is Load.Ready -> {
            val feed = home.data
            var focusedItem by remember(feed) {
                mutableStateOf(feed.banners.firstOrNull() ?: feed.sections.firstOrNull()?.items?.firstOrNull())
            }
            val firstFocus = remember { FocusRequester() }
            LaunchedEffect(Unit) { focusFirstUnlessRestoring(firstFocus) }
            val continueItems = remember(history) { history.take(20) }
            Column(Modifier.fillMaxSize()) {
                HeroHeader(focusedItem)
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 48.dp)
                ) {
                    if (continueItems.isNotEmpty()) {
                        item(key = "continue") {
                            val byId = continueItems.associateBy { it.contentId }
                            MediaRow(
                                title = "Continue watching",
                                items = continueItems.map { it.toMediaItem() },
                                onClick = { m -> byId[m.id]?.let(onResume) },
                                onFocus = { focusedItem = it },
                                firstFocusRequester = firstFocus,
                                progressOf = { m -> byId[m.id]?.progressFraction }
                            )
                        }
                    }
                    if (feed.banners.isNotEmpty()) {
                        item(key = "featured") {
                            MediaRow(
                                title = "Featured",
                                items = feed.banners,
                                onClick = onOpen,
                                onFocus = { focusedItem = it },
                                firstFocusRequester = if (continueItems.isEmpty()) firstFocus else null
                            )
                        }
                    }
                    if (feed.trendingItems.isNotEmpty()) {
                        item(key = "trending") {
                            MediaRow("Trending now", feed.trendingItems, onOpen, { focusedItem = it },
                                firstFocusRequester = if (continueItems.isEmpty() && feed.banners.isEmpty()) firstFocus else null)
                        }
                    }
                    val noEarlierRow = continueItems.isEmpty() && feed.banners.isEmpty() && feed.trendingItems.isEmpty()
                    items(feed.sections.size, key = { "s_" + feed.sections[it].id + "_" + it }) { i ->
                        val s = feed.sections[i]
                        MediaRow(
                            title = s.title,
                            items = s.items,
                            onClick = onOpen,
                            onFocus = { focusedItem = it },
                            firstFocusRequester = if (i == 0 && noEarlierRow) firstFocus else null
                        )
                    }
                }
            }
        }
    }
}

/** A grid page: Movies, Series, Anime, Search results or My List. */
@Composable
fun PosterGrid(
    items: List<MediaItem>,
    onOpen: (MediaItem) -> Unit,
    showHero: Boolean = true,
    focusFirst: Boolean = true
) {
    var focusedItem by remember(items) { mutableStateOf(items.firstOrNull()) }
    val dims = LocalTvDims.current
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (focusFirst && items.isNotEmpty()) focusFirstUnlessRestoring(firstFocus) }
    Column(Modifier.fillMaxSize()) {
        if (showHero) HeroHeader(focusedItem)
        LazyVerticalGrid(
            columns = GridCells.Adaptive(dims.gridPoster),
            contentPadding = PaddingValues(start = dims.edge, end = dims.edge, top = 12.dp, bottom = 48.dp),
            horizontalArrangement = Arrangement.spacedBy(if (dims.compact) 12.dp else 18.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            itemsIndexed(items, key = { i, it -> "${it.source}:${it.id}:$i" }) { i, item ->
                PosterCard(
                    item = item,
                    onClick = { onOpen(item) },
                    width = Dp.Unspecified,
                    modifier = Modifier.fillMaxWidth(),
                    focusRequester = if (i == 0) firstFocus else null,
                    memoryKey = "grid|${item.source}:${item.id}",
                    onFocus = { focusedItem = item }
                )
            }
        }
    }
}

@Composable
fun CatalogScreen(state: Load<List<MediaItem>>?, onOpen: (MediaItem) -> Unit, onRetry: () -> Unit) {
    when (state) {
        null, is Load.Loading -> CenterLoading()
        is Load.Failed -> CenterMessage(state.message, "Try again", onRetry)
        is Load.Ready -> PosterGrid(state.data, onOpen)
    }
}

@Composable
fun MyListScreen(list: List<WatchlistItem>, onOpen: (MediaItem) -> Unit) {
    if (list.isEmpty()) {
        CenterMessage("Your list is empty. Open a title and choose “My List” to save it here.")
    } else {
        PosterGrid(list.map { it.toMediaItem() }, onOpen)
    }
}
