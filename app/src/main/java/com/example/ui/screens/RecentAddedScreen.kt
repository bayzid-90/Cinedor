package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.example.i18n.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.MediaItem
import com.example.data.model.isSeriesLike
import com.example.data.remote.AddedTime
import com.example.data.remote.TitleVersions
import com.example.ui.components.BrowseCatalog
import com.example.ui.components.PosterCard
import com.example.ui.components.SectionHeaderRow
import com.example.ui.components.glassAccent
import com.example.ui.components.glassBackground
import com.example.ui.components.glassBubble
import com.example.ui.theme.CinetorRed
import com.example.ui.theme.OnAccent
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodel.RecentUiState

/** The frame of a page that lies over another one: a back button, a name, and nothing tapped through it. */
@Composable
internal fun OverPage(title: String, tag: String, onBack: () -> Unit, onSearch: (() -> Unit)? = null, content: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .glassBackground()
            .pointerInput(Unit) { detectTapGestures {} }
            .statusBarsPadding()
            .testTag(tag)
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).glassBubble(CircleShape).clickable(onClick = onBack).testTag("${tag}_back"), contentAlignment = Alignment.Center) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = TextPrimary, modifier = Modifier.size(21.dp))
            }
            Spacer(Modifier.width(12.dp))
            Text(title, color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (onSearch != null) Box(Modifier.size(40.dp).glassBubble(CircleShape).clickable(onClick = onSearch), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Search, contentDescription = "Search", tint = TextPrimary, modifier = Modifier.size(21.dp))
            }
        }
        content()
    }
}

@Composable
internal fun PageChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.height(34.dp).then(if (selected) Modifier.glassAccent(CircleShape) else Modifier.glassBubble(CircleShape))
            .clickable(onClick = onClick).padding(horizontal = 15.dp).testTag("chip_$label"),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = if (selected) OnAccent else TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

private val KINDS = listOf("All", "Movies", "Series", "Bangla", "Hindi")

/** Every server's titles, newest first, under Today / Yesterday / This week … */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecentAddedScreen(
    state: RecentUiState,
    onLoadMore: () -> Unit,
    onRefresh: () -> Unit,
    onSearch: () -> Unit,
    onOpenMedia: (MediaItem) -> Unit,
    onBack: () -> Unit
) {
    var kind by rememberSaveable { mutableStateOf("All") }
    val sections = remember(state.items, kind) { recentSections(state.items, kind) }
    val count = sections.sumOf { it.second.size }
    val grid = rememberLazyGridState()
    val nearEnd by remember { derivedStateOf { grid.layoutInfo.let { i -> (i.visibleItemsInfo.lastOrNull()?.index ?: 0) >= i.totalItemsCount - 7 } } }
    // A chip with little to show looks further back, but not for ever.
    var extra by remember(kind) { mutableIntStateOf(0) }
    LaunchedEffect(nearEnd, state.loading, state.items.size, kind) {
        if (nearEnd && !state.loading && !state.failed && !state.ended && state.items.isNotEmpty() && (count >= 9 || extra < 6)) { extra++; onLoadMore() }
    }
    LaunchedEffect(kind) { grid.scrollToItem(0) }
    var pulled by remember { mutableStateOf(false) }
    LaunchedEffect(state.loading) { if (!state.loading) pulled = false }

    OverPage("Recently Added", "recent_screen", onBack, onSearch) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) { KINDS.forEach { k -> PageChip(k, k == kind) { kind = k } } }
        PullToRefreshBox(isRefreshing = pulled, onRefresh = { pulled = true; onRefresh() }, modifier = Modifier.fillMaxSize()) {
            LazyVerticalGrid(
                state = grid,
                columns = GridCells.Adaptive(106.dp),
                modifier = Modifier.fillMaxSize().testTag("recent_titles"),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 120.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                sections.forEach { (name, titles) -> posterSection(name, titles, onOpenMedia) }
                item(key = "end", span = { GridItemSpan(maxLineSpan) }) {
                    Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                        when {
                            state.loading -> CircularProgressIndicator(color = CinetorRed, strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
                            state.failed -> Text(
                                "Couldn't load. Tap to try again", color = TextPrimary, fontSize = 13.sp,
                                modifier = Modifier.clip(CircleShape).clickable(onClick = onRefresh).padding(12.dp).testTag("recent_retry")
                            )
                            count == 0 -> Text("Nothing here yet", color = TextSecondary, fontSize = 13.sp)
                        }
                    }
                }
            }
        }
    }
}

/** A heading over its posters, each with its time. */
internal fun androidx.compose.foundation.lazy.grid.LazyGridScope.posterSection(name: String, titles: List<MediaItem>, onOpen: (MediaItem) -> Unit) {
    item(key = "head_$name", span = { GridItemSpan(maxLineSpan) }) {
        SectionHeaderRow(title = name, modifier = Modifier.padding(top = 8.dp))
    }
    items(titles, key = { "${it.source}:${it.id}" }) { m ->
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) { PosterCard(item = m, onClick = { onOpen(m) }, timed = true) }
    }
}

/** The chip's titles, each film once, newest first, cut into Today / Yesterday / This week / … */
internal fun recentSections(all: List<MediaItem>, kind: String, now: Long = System.currentTimeMillis()): List<Pair<String, List<MediaItem>>> {
    val picked = all.filter { m ->
        when (kind) {
            "Movies" -> !m.isSeriesLike
            "Series" -> m.isSeriesLike
            "Bangla", "Hindi" -> BrowseCatalog.languageOf(m) == kind.lowercase()
            else -> true
        }
    }
    val once = TitleVersions.collapse(picked).distinctBy { "${it.source}:${it.id}" }
    // A title without any day keeps its place in the list: it goes with the one before it.
    var near = once.firstNotNullOfOrNull { m -> AddedTime.of(m).takeIf { it > 0 } } ?: 0L
    return once.map { m -> AddedTime.of(m).takeIf { it in 1..now }?.also { near = it } ?: near }
        .let { times -> once.zip(times) }.sortedByDescending { it.second }
        .groupBy({ AddedTime.section(it.second, now) }, { it.first }).toList()
}

/** Cinedor Ultra: every title with a 2K or 4K video, the newest first. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UltraScreen(onSearch: () -> Unit, onOpenMedia: (MediaItem) -> Unit, onBack: () -> Unit) {
    val settings = com.example.ui.components.RemoteConsole.rawJson
    var kind by rememberSaveable { mutableStateOf("All") }
    var all by remember { mutableStateOf<List<MediaItem>?>(null) }
    var again by remember { mutableIntStateOf(0) }
    var pulled by remember { mutableStateOf(false) }
    val grid = rememberLazyGridState()
    LaunchedEffect(settings, again) { all = com.example.data.remote.Ultra.all(force = again > 0); pulled = false }
    LaunchedEffect(kind) { grid.scrollToItem(0) }
    fun of(k: String) = all.orEmpty().filter { m -> when (k) { "4K", "2K" -> m.qualityBadge == k; "Movies" -> !m.isSeriesLike; "Series" -> m.isSeriesLike; else -> true } }
    // Only the chips that lead somewhere.
    val kinds = remember(all) { listOf("All", "4K", "2K", "Movies", "Series").filter { it == "All" || of(it).isNotEmpty() } }
    LaunchedEffect(kinds) { if (all != null && kind !in kinds) kind = "All" }
    val shown = remember(all, kind) { of(kind) }

    OverPage("Cinedor Ultra", "ultra_screen", onBack, onSearch) {
        if (kinds.size > 1) Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) { kinds.forEach { k -> PageChip(k, k == kind) { kind = k } } }
        PullToRefreshBox(isRefreshing = pulled, onRefresh = { pulled = true; again++ }, modifier = Modifier.fillMaxSize()) {
            LazyVerticalGrid(
                state = grid,
                columns = GridCells.Adaptive(106.dp),
                modifier = Modifier.fillMaxSize().testTag("ultra_titles"),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 120.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(shown, key = { "${it.source}:${it.id}" }) { m ->
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) { PosterCard(item = m, onClick = { onOpenMedia(m) }, sharp = m.qualityBadge) }
                }
                if (shown.isEmpty()) item(key = "end", span = { GridItemSpan(maxLineSpan) }) {
                    Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                        if (all == null) CircularProgressIndicator(color = CinetorRed, strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
                        else Text("Nothing here yet", color = TextSecondary, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}
