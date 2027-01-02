package com.example.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.ui.layout.layout
import kotlinx.coroutines.launch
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
import androidx.compose.ui.graphics.Color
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
/** The name and facts of the title the remote is on, over the picture behind the page. */
@Composable
private fun HeroText(item: MediaItem?, page: String?, modifier: Modifier = Modifier) {
    val dims = LocalTvDims.current
    Column(modifier.padding(horizontal = dims.edge)) {
        if (page != null) Text(page, color = TvColors.Bright, fontFamily = Outfit, fontSize = 15.sp, lineHeight = 20.sp)
        if (item != null) {
            Spacer(Modifier.weight(1f))
            val name = com.example.data.remote.TitleVersions.displayTitle(item.title)
            val size = if (name.length > 26) dims.heroTitle * 0.8f else dims.heroTitle
            Text(
                name,
                color = TvColors.Text,
                fontFamily = Outfit,
                fontSize = size,
                lineHeight = size * 1.12f,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(if (dims.compact) 1f else 0.62f)
            )
            Spacer(Modifier.height(12.dp))
            MetaChips(item.rating, listOf(item.year.take(4), item.mediaType.label) + rememberGenres(item))
        }
    }
}

@Composable
fun HomeScreen(
    home: Load<HomeFeed>,
    history: List<WatchHistoryItem>,
    onOpen: (MediaItem) -> Unit,
    onResume: (WatchHistoryItem) -> Unit,
    onRetry: () -> Unit,
    onPlay: (MediaItem) -> Unit = onOpen,
    onToggleList: (MediaItem) -> Unit = {},
    inMyList: (MediaItem) -> Boolean = { false }
) {
    when (home) {
        is Load.Loading -> { TvBackdrop(null, 0.dp); CenterLoading() }
        is Load.Failed -> { TvBackdrop(null, 0.dp); CenterMessage(home.message, "Try again", onRetry) }
        is Load.Ready -> {
            val feed = home.data
            val dims = LocalTvDims.current
            var focusedItem by remember(feed) {
                mutableStateOf(feed.banners.firstOrNull() ?: feed.sections.firstOrNull()?.items?.firstOrNull())
            }
            val firstFocus = remember { FocusRequester() }
            LaunchedEffect(Unit) { focusFirstUnlessRestoring(firstFocus) }
            val continueItems = remember(history) { history.filter { it.progressFraction < 0.97f }.take(20) }
            val list = androidx.compose.foundation.lazy.rememberLazyListState()
            val scope = androidx.compose.runtime.rememberCoroutineScope()
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val hero = maxHeight * 0.625f
                TvBackdrop(focusedItem, maxHeight * 0.87f, dim = {
                    // The picture steps back when the rows come up over it.
                    if (list.firstVisibleItemIndex > 0) 0.72f else (list.firstVisibleItemScrollOffset / 700f).coerceAtMost(0.72f)
                })
                LazyColumn(state = list, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 48.dp)) {
                    item(key = "hero") {
                        val item = focusedItem
                        Column(Modifier.fillMaxWidth().height(hero)) {
                            if (item != null) {
                                HeroText(item, null, Modifier.weight(1f))
                                if (!dims.compact) {
                                    Spacer(Modifier.height(11.dp))
                                    Text(
                                        item.description, color = TvColors.TextDim, fontSize = 13.5.sp, lineHeight = 20.sp,
                                        minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = dims.edge).fillMaxWidth(0.48f)
                                    )
                                }
                                val up = { scope.launch { list.animateScrollToItem(0) }; Unit }
                                Row(Modifier.padding(start = dims.edge, top = 16.dp, bottom = 22.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    TvButton("Play", onClick = { onPlay(item) }, icon = TvIcons.Play, focusRequester = firstFocus, onFocus = up)
                                    TvButton("Details", onClick = { onOpen(item) }, icon = TvIcons.Info, primary = false, onFocus = up)
                                    val saved = inMyList(item)
                                    TvButton("", onClick = { onToggleList(item) }, icon = if (saved) TvIcons.Check else TvIcons.Plus, primary = false,
                                        label = if (saved) "Remove from My List" else "Add to My List", onFocus = up)
                                }
                            }
                        }
                    }
                    if (continueItems.isNotEmpty()) item(key = "continue") { ContinueRow(continueItems, onResume) { focusedItem = it } }
                    if (feed.banners.isNotEmpty()) item(key = "featured") { MediaRow("Featured", feed.banners, onOpen, { focusedItem = it }) }
                    if (feed.trendingItems.isNotEmpty()) item(key = "trending") { MediaRow("Trending now", feed.trendingItems, onOpen, { focusedItem = it }) }
                    items(feed.sections.size, key = { "s_" + feed.sections[it].id + "_" + it }) { i ->
                        val s = feed.sections[i]
                        MediaRow(s.title, s.items, onOpen, { focusedItem = it })
                    }
                }
            }
        }
    }
}

/** Half-watched titles: a wide picture each, with how far it was watched. */
@Composable
private fun ContinueRow(items: List<WatchHistoryItem>, onResume: (WatchHistoryItem) -> Unit, firstFocus: FocusRequester? = null, onFocus: (MediaItem) -> Unit = {}) {
    val dims = LocalTvDims.current
    Column(Modifier.padding(bottom = 8.dp)) {
        Text("Continue watching", color = TvColors.Text, fontFamily = Outfit, fontSize = if (dims.compact) 16.sp else 19.sp, modifier = Modifier.padding(start = dims.edge))
        LazyRow(contentPadding = PaddingValues(horizontal = dims.edge, vertical = 13.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            itemsIndexed(items, key = { _, h -> h.id }) { i, h ->
                val left = ((h.durationMs - h.positionMs) / 60_000L).coerceAtLeast(1L)
                val time = if (left >= 60) "${left / 60} h ${left % 60} min left" else "$left min left"
                val movie = h.mediaType == com.example.data.model.MediaCategoryType.MOVIE.wireValue
                WideCard(
                    picture = h.posterUrl, title = com.example.data.remote.TitleVersions.displayTitle(h.title),
                    line = if (movie) time else "S${h.season} E${h.episode}  ·  $time",
                    width = dims.channel + 20.dp, onClick = { onResume(h) }, progress = h.progressFraction,
                    focusRequester = if (i == 0) firstFocus else null,
                    memoryKey = "continue|" + h.id, onFocus = { onFocus(h.toMediaItem()) }
                )
            }
        }
    }
}

/** A grid page: Movies, Series, Anime or Search results. [page] = its name over the picture (null = no picture). */
@Composable
fun PosterGrid(
    items: List<MediaItem>,
    onOpen: (MediaItem) -> Unit,
    page: String? = null,
    focusFirst: Boolean = true,
    onEnd: (() -> Unit)? = null
) {
    // More titles added under the grid don't move the big picture back to the first one.
    var focusedItem by remember(items.firstOrNull()) { mutableStateOf(items.firstOrNull()) }
    val grid = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
    if (onEnd != null) {
        val near by remember(items.size) { androidx.compose.runtime.derivedStateOf { (grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= items.size - 12 } }
        LaunchedEffect(near, items.size) { if (near && items.isNotEmpty()) onEnd() }
    }
    val dims = LocalTvDims.current
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (focusFirst && items.isNotEmpty()) focusFirstUnlessRestoring(firstFocus) }
    Box(Modifier.fillMaxSize()) {
        if (page != null) TvBackdrop(focusedItem, dims.hero * 1.7f)
        Column(Modifier.fillMaxSize()) {
            if (page != null) HeroText(focusedItem, page, Modifier.height(dims.hero).padding(top = if (dims.compact) 16.dp else 30.dp, bottom = 8.dp))
            LazyVerticalGrid(
                state = grid,
                columns = GridCells.Adaptive(dims.gridPoster),
                contentPadding = PaddingValues(start = dims.edge, end = dims.edge, top = 14.dp, bottom = 48.dp),
                horizontalArrangement = Arrangement.spacedBy(if (dims.compact) 12.dp else 16.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                itemsIndexed(items, key = { i, it -> "${it.source}:${it.id}:$i" }) { i, item ->
                    PosterCard(
                        item = item,
                        onClick = { onOpen(item) },
                        modifier = Modifier.fillMaxWidth(),
                        focusRequester = if (i == 0) firstFocus else null,
                        memoryKey = "grid|${item.source}:${item.id}",
                        onFocus = { focusedItem = item }
                    )
                }
            }
        }
    }
}

@Composable
fun CatalogScreen(state: Load<List<MediaItem>>?, page: String, onOpen: (MediaItem) -> Unit, onRetry: () -> Unit, onEnd: () -> Unit = {}) {
    if (state !is Load.Ready) TvBackdrop(null, 0.dp)
    when (state) {
        null, is Load.Loading -> CenterLoading()
        is Load.Failed -> CenterMessage(state.message, "Try again", onRetry)
        is Load.Ready -> PosterGrid(state.data, onOpen, page, onEnd = onEnd)
    }
}

/** What is half watched, and what was saved. */
@Composable
fun MyListScreen(list: List<WatchlistItem>, history: List<WatchHistoryItem>, onOpen: (MediaItem) -> Unit, onResume: (WatchHistoryItem) -> Unit) {
    val dims = LocalTvDims.current
    TvBackdrop(null, 0.dp)
    val going = remember(history) { history.filter { it.progressFraction < 0.97f }.take(20) }
    val saved = remember(list) { list.map { it.toMediaItem() } }
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (going.isNotEmpty() || saved.isNotEmpty()) focusFirstUnlessRestoring(firstFocus) }
    val whole: androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope.() -> androidx.compose.foundation.lazy.grid.GridItemSpan =
        { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(dims.gridPoster),
        contentPadding = PaddingValues(start = dims.edge, end = dims.edge, top = if (dims.compact) 20.dp else 28.dp, bottom = 48.dp),
        horizontalArrangement = Arrangement.spacedBy(if (dims.compact) 12.dp else 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item(key = "title", span = whole) { PageTitle("My List") }
        // (The row brings its own side margins, so it reaches over the grid's.)
        if (going.isNotEmpty()) item(key = "going", span = whole) {
            Box(Modifier.layout { m, c ->
                val e = dims.edge.roundToPx()
                val p = m.measure(c.copy(minWidth = c.maxWidth + 2 * e, maxWidth = c.maxWidth + 2 * e))
                layout(c.maxWidth, p.height) { p.place(-e, 0) }
            }) { ContinueRow(going, onResume, firstFocus) }
        }
        item(key = "saved", span = whole) { Text("Saved", color = TvColors.Text, fontFamily = Outfit, fontSize = if (dims.compact) 16.sp else 19.sp) }
        if (saved.isEmpty()) item(key = "none", span = whole) {
            Text("Nothing saved yet. Open a title and choose “My List” to keep it here.", color = TvColors.TextDim, fontSize = 14.sp, lineHeight = 21.sp)
        }
        itemsIndexed(saved, key = { i, it -> "${it.source}:${it.id}:$i" }) { i, item ->
            PosterCard(
                item = item, onClick = { onOpen(item) }, modifier = Modifier.fillMaxWidth(),
                focusRequester = if (i == 0 && going.isEmpty()) firstFocus else null,
                memoryKey = "saved|${item.source}:${item.id}"
            )
        }
    }
}

@Composable
internal fun PageTitle(text: String, modifier: Modifier = Modifier) {
    val dims = LocalTvDims.current
    Text(text, color = TvColors.Text, fontFamily = Outfit, fontSize = dims.pageTitle, lineHeight = dims.pageTitle * 1.2f, fontWeight = FontWeight.SemiBold, modifier = modifier)
}
