package com.example.ui.screens

import com.example.ui.components.SilkWhen
import com.example.ui.components.SilkWay
import com.example.ui.components.silk
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import com.example.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import com.example.ui.components.HeroBannerCarousel
import com.example.ui.components.PosterCard
import com.example.ui.components.SectionHeaderRow
import com.example.ui.components.ShimmerPosterRow
import dev.chrisbanes.haze.hazeSource
import com.example.data.model.MediaCategoryType
import com.example.data.model.MediaItem
import com.example.ui.components.tvFocus
import com.example.ui.components.glassAccent
import com.example.ui.components.glassBackground
import com.example.ui.components.glassBubble
import com.example.ui.components.liquidGlass
import com.example.ui.theme.CinetorRed
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.launch

/** Where the 18+ section gets its titles from (set in MainActivity). */
object AdultSection {
    /** What the 18+ Zone holds now (for "For you" under an 18+ video). */
    fun shown(): List<MediaItem> = adultPool.toList()
    @Volatile var loader: (suspend (page: Int) -> List<MediaItem>)? = null
    @Volatile var searcher: (suspend (query: String) -> List<MediaItem>)? = null
}

private val adultTabs = listOf("For You", "Hottest", "Latest", "Rating", "Movies", "Series")

/** Titles kept while the app is open, so leaving and coming back doesn't load them again. */
private val adultPool = mutableStateListOf<MediaItem>()
private var adultPage = 0
private var adultEnd = false
private var adultLoadedAt = 0L

/** After this long, opening the page reads the servers' lists again (new titles are added all day). */
private const val ADULT_FRESH_MS = 30 * 60_000L

private fun MediaItem.ratingValue(): Double = rating.substringBefore("/").trim().toDoubleOrNull() ?: 0.0
private fun MediaItem.yearValue(): Int = year.take(4).toIntOrNull() ?: 0

/**
 * The PIN-locked 18+ section, laid out like Home: sticky glass header, poster carousel, shelves
 * (Hottest, Latest, Top Rated, Movies, Series, genres) and an endless grid. The tabs at the top
 * switch to a plain sorted grid. It is the only place adult titles show up.
 */
@Composable
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
fun AdultScreen(onBack: () -> Unit, onLock: () -> Unit, onOpenMedia: (MediaItem) -> Unit, modifier: Modifier = Modifier) {
    var tab by rememberSaveable { mutableStateOf(adultTabs.first()) }
    // The row whose "See all" was tapped: its whole list, and Back returns to the rows.
    var row by rememberSaveable { mutableStateOf<String?>(null) }
    fun seeAll(name: String) {
        tab = when (name) { "New Added" -> "Latest"; "Top Rated" -> "Rating"; else -> name }
        row = name
    }
    val leave = { if (row != null) { row = null; tab = adultTabs.first() } else onBack() }
    androidx.activity.compose.BackHandler(enabled = row != null) { leave() }
    val rowsAt = androidx.compose.foundation.lazy.rememberLazyListState()
    val listAt = androidx.compose.runtime.key(tab) { androidx.compose.foundation.lazy.rememberLazyListState() }
    var query by rememberSaveable { mutableStateOf("") }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var results by remember { mutableStateOf<List<MediaItem>?>(null) }
    LaunchedEffect(query) {
        val q = query.trim()
        if (q.length < 2) { results = null; return@LaunchedEffect }
        kotlinx.coroutines.delay(450)
        results = null
        val found = runCatching { AdultSection.searcher?.invoke(q).orEmpty() }.getOrDefault(emptyList())
        com.example.data.local.AdultTitles.addAll(found)
        results = found
    }
    var loading by remember { mutableStateOf(false) }
    var reload by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()

    fun loadMore() {
        if (loading || adultEnd) return
        val loader = AdultSection.loader ?: return
        loading = true
        scope.launch {
            val next = adultPage + 1
            val got = runCatching { loader(next) }.getOrDefault(emptyList())
            val known = adultPool.map { it.source + it.id }.toHashSet()
            val fresh = got.filter { known.add(it.source + it.id) }
            com.example.data.local.AdultTitles.addAll(fresh)
            adultPool.addAll(fresh)
            adultPage = next
            if (fresh.isEmpty()) adultEnd = true
            if (next == 1 && fresh.isNotEmpty()) adultLoadedAt = System.currentTimeMillis()
            loading = false
        }
    }

    // Reads the lists again from the first page. The titles on screen stay until the new ones are here
    // (and stay for good when the servers don't answer).
    var refreshing by remember { mutableStateOf(false) }
    fun refresh() {
        if (loading) { refreshing = false; return }
        val loader = AdultSection.loader ?: run { refreshing = false; return }
        loading = true
        scope.launch {
            val got = runCatching { loader(1) }.getOrDefault(emptyList()).distinctBy { it.source + it.id }
            if (got.isNotEmpty()) {
                com.example.data.local.AdultTitles.addAll(got)
                androidx.compose.runtime.snapshots.Snapshot.withMutableSnapshot { adultPool.clear(); adultPool.addAll(got) }
                adultPage = 1
                adultEnd = false
                adultLoadedAt = System.currentTimeMillis()
            }
            loading = false
            refreshing = false
        }
    }

    LaunchedEffect(reload) {
        if (adultPool.isEmpty()) loadMore()
        else if (System.currentTimeMillis() - adultLoadedAt > ADULT_FRESH_MS) refresh()
    }

    // One poster per title here too (dubbed copies are inside it, under Dub).
    val pool = adultPool.toList()
    val all = remember(pool) { com.example.data.remote.TitleVersions.collapse(pool) }
    // What the servers added last, then the rest by year.
    val newest = remember(pool) {
        com.example.data.remote.TitleVersions.collapse(com.example.data.remote.AdultRules.newest(pool).take(60))
    }
    val latest = remember(all, newest) {
        val keys = newest.map { it.source + it.id }.toHashSet()
        (newest + all.filter { it.source + it.id !in keys }.sortedByDescending { it.yearValue() })
            .let { com.example.data.remote.TitleVersions.collapse(it) }
    }
    val shown = remember(tab, all, latest) {
        when (tab) {
            "Hottest" -> all
            "Latest" -> latest
            "Rating" -> all.filter { it.ratingValue() > 0 }.sortedByDescending { it.ratingValue() }
            "Movies" -> all.filter { it.mediaType == MediaCategoryType.MOVIE }
            "Series" -> all.filter { it.mediaType != MediaCategoryType.MOVIE }
            adultTabs.first() -> all
            else -> all.filter { tab in it.genres.take(2) }
        }
    }
    val homeMode = tab == "For You"
    val searching = query.trim().length >= 2
    val hero = remember(all.size >= 12, adultLoadedAt) {
        all.filter { it.backdropUrl.isNotBlank() || it.posterUrl.isNotBlank() }
            .sortedWith(compareByDescending<MediaItem> { com.example.data.remote.VideoFirst.likely(it) }.thenByDescending { it.ratingValue() }).take(10)
    }

    val haze = remember { dev.chrisbanes.haze.HazeState() }
    SilkWhen(all.isNotEmpty())
    val crimson = listOf(com.example.ui.theme.AccentBright, com.example.ui.theme.CinetorRedDark) // app theme colour
    Box(modifier.fillMaxSize().glassBackground()) {
        val pullState = androidx.compose.material3.pulltorefresh.rememberPullToRefreshState()
        androidx.compose.material3.pulltorefresh.PullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh = { refreshing = true; refresh() },
            state = pullState,
            indicator = {
                androidx.compose.material3.pulltorefresh.PullToRefreshDefaults.Indicator(
                    state = pullState, isRefreshing = refreshing, color = CinetorRed,
                    modifier = Modifier.align(Alignment.TopCenter)
                        .padding(top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + (if (searchOpen) 160.dp else 114.dp))
                )
            },
            modifier = Modifier.fillMaxSize().hazeSource(haze)
        ) {
        LazyColumn(
            Modifier.fillMaxSize(), state = if (homeMode && !searching) rowsAt else listAt,
            contentPadding = PaddingValues(
                top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + (if (searchOpen) 168.dp else 122.dp),
                bottom = 120.dp
            )
        ) {
            when {
                searching && results == null -> item(key = "sload") {
                    Box(Modifier.fillMaxWidth().padding(60.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = CinetorRed) }
                }
                searching -> {
                    val found = results.orEmpty().distinctBy { it.source + it.id }
                    if (found.isEmpty()) item(key = "snone") {
                        Box(Modifier.fillMaxWidth().padding(60.dp), contentAlignment = Alignment.Center) { Text("কিছু পাওয়া যায়নি", color = TextSecondary) }
                    } else adultRows(found, onOpenMedia)
                }
                all.isEmpty() && loading -> item(key = "loading") {
                    Box(
                        Modifier.fillMaxWidth().height(300.dp).padding(horizontal = 48.dp)
                            .clip(RoundedCornerShape(28.dp)).background(Color.White.copy(alpha = 0.08f))
                    )
                    Spacer(Modifier.height(20.dp)); ShimmerPosterRow()
                    Spacer(Modifier.height(20.dp)); ShimmerPosterRow()
                }
                all.isEmpty() -> item(key = "empty") {
                    Column(Modifier.fillMaxWidth().padding(vertical = 80.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("কিছু পাওয়া যায়নি", color = TextSecondary)
                        Spacer(Modifier.height(14.dp))
                        Text(
                            "আবার চেষ্টা করুন", color = Color.White, fontWeight = FontWeight.Bold,
                            modifier = Modifier.clip(CircleShape).background(Brush.linearGradient(crimson))
                                .clickable { adultEnd = false; adultPage = 0; reload++ }.padding(horizontal = 24.dp, vertical = 10.dp)
                        )
                    }
                }
                homeMode -> {
                    if (hero.isNotEmpty()) item(key = "hero") {
                        HeroBannerCarousel(
                            banners = hero,
                            watchlistIds = emptySet(),
                            onPlayClick = onOpenMedia,
                            onToggleWatchlist = {}
                        )
                        Spacer(Modifier.height(14.dp))
                    }
                    adultShelf("New Added", newest.take(24), onOpenMedia, ::seeAll)
                    adultShelf("Hottest", all.take(16), onOpenMedia, ::seeAll)
                    adultShelf("Top Rated", all.filter { it.ratingValue() > 0 }.sortedByDescending { it.ratingValue() }.take(16), onOpenMedia, ::seeAll)
                    adultShelf("Movies", all.filter { it.mediaType == MediaCategoryType.MOVIE }.take(16), onOpenMedia, ::seeAll)
                    adultShelf("Series", all.filter { it.mediaType != MediaCategoryType.MOVIE }.take(16), onOpenMedia, ::seeAll)
                    all.flatMap { m -> m.genres.take(2).map { it to m } }
                        .groupBy({ it.first }, { it.second })
                        .filter { it.value.size >= 4 }
                        .entries.sortedByDescending { it.value.size }.take(4)
                        .forEach { (g, list) -> adultShelf(g, list.distinctBy { it.id }.take(16), onOpenMedia, ::seeAll) }
                    item(key = "all_header") { SectionHeaderRow(title = "All 18+"); Spacer(Modifier.height(10.dp)) }
                    adultRows(all.distinctBy { it.source + it.id }, onOpenMedia)
                    item(key = "more_" + all.size) {
                        LaunchedEffect(all.size, loading) { if (!loading) loadMore() }
                        Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                            if (loading) CircularProgressIndicator(color = CinetorRed, strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
                        }
                    }
                }
                else -> {
                    item(key = "tab_title") { SectionHeaderRow(title = row ?: tab); Spacer(Modifier.height(10.dp)) }
                    if (shown.isEmpty()) item(key = "tab_none") {
                        Box(Modifier.fillMaxWidth().padding(50.dp), contentAlignment = Alignment.Center) { Text("কিছু পাওয়া যায়নি", color = TextSecondary) }
                    } else adultRows(shown.distinctBy { it.source + it.id }, onOpenMedia)
                    item(key = "tmore_" + all.size) {
                        LaunchedEffect(all.size, loading) { if (!loading) loadMore() }
                        Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                            if (loading) CircularProgressIndicator(color = CinetorRed, strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
                        }
                    }
                }
            }
        }

        }

        // Sticky glass header like Home: back, 18+ badge + title, search, Lock; then the tabs.
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .liquidGlass(RoundedCornerShape(bottomStart = 26.dp, bottomEnd = 26.dp), state = haze)
                .statusBarsPadding()
                .padding(top = 6.dp, bottom = 10.dp)
        ) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = leave) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = TextPrimary)
                }
                Box(
                    Modifier.size(38.dp)
                        .shadow(8.dp, CircleShape, spotColor = com.example.ui.theme.CinetorRed)
                        .clip(CircleShape)
                        .background(Brush.linearGradient(listOf(com.example.ui.theme.AccentBright, com.example.ui.theme.CinetorRedDark)))
                        .border(2.dp, Color.White.copy(alpha = 0.85f), CircleShape),
                    contentAlignment = Alignment.Center
                ) { Text("18+", color = Color.White, fontWeight = FontWeight.Black, fontSize = 13.sp) }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("18+ Zone", color = TextPrimary, fontWeight = FontWeight.Black, fontSize = 19.sp, maxLines = 1)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Lock, contentDescription = null, tint = Color(0xFFFF8FA3), modifier = Modifier.size(11.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (all.isEmpty()) "PIN দিয়ে সুরক্ষিত" else "PIN দিয়ে সুরক্ষিত • ${all.size} titles", color = TextSecondary, fontSize = 11.5.sp, maxLines = 1)
                    }
                }
                Box(
                    Modifier.size(40.dp)
                        .shadow(6.dp, CircleShape, ambientColor = Color.Black.copy(alpha = 0.10f), spotColor = Color.Black.copy(alpha = 0.18f))
                        .glassBubble(CircleShape)
                        .clickable { searchOpen = !searchOpen; if (!searchOpen) query = "" },
                    contentAlignment = Alignment.Center
                ) { Icon(if (searchOpen) Icons.Rounded.Close else Icons.Rounded.Search, contentDescription = "Search", tint = TextPrimary, modifier = Modifier.size(21.dp)) }
                Spacer(Modifier.width(10.dp))
                Row(
                    Modifier.clip(CircleShape)
                        .background(Brush.linearGradient(crimson))
                        .clickable(onClick = onLock)
                        .padding(horizontal = 13.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Lock, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Lock", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.width(8.dp))
            }
            if (searchOpen) {
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp))
                        .background(Color.White.copy(alpha = 0.10f)).border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(18.dp)).padding(start = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Search, contentDescription = null, tint = TextMuted, modifier = Modifier.size(20.dp))
                    androidx.compose.material3.TextField(
                        value = query,
                        onValueChange = { query = it.take(60) },
                        placeholder = { Text("18+ এ খুঁজুন…", color = TextMuted) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        colors = androidx.compose.material3.TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                            focusedTextColor = TextPrimary, unfocusedTextColor = TextPrimary, cursorColor = CinetorRed
                        )
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(adultTabs, key = { it }) { t ->
                    val sel = t == tab && !searching
                    Box(
                        Modifier.height(34.dp)
                            .clip(CircleShape)
                            .then(
                                if (sel) Modifier.background(Brush.linearGradient(crimson))
                                else Modifier.background(Color.White.copy(alpha = 0.10f)).border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                            )
                            .clickable { tab = t; row = null; query = "" }
                            .padding(horizontal = 16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(t, color = if (sel) Color.White else TextPrimary, fontSize = 13.5.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium)
                    }
                }
            }
        }
    }
}

/** A poster; titles that can only be saved, not streamed, say so. */
@Composable
private fun AdultPoster(item: MediaItem, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val saveOnly = remember(item.source, item.id) { com.example.data.remote.AdultRules.downloadOnly(item) }
    Box(modifier) {
        PosterCard(item = item, onClick = onClick)
        if (saveOnly) Text(
            "Download only", color = Color.White, fontSize = 9.5.sp, fontWeight = FontWeight.Bold, maxLines = 1,
            modifier = Modifier.silk(SilkWay.SIDE).padding(start = 6.dp, top = 126.dp).clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.72f)).padding(horizontal = 7.dp, vertical = 2.dp)
        )
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.adultShelf(title: String, list: List<MediaItem>, onOpenMedia: (MediaItem) -> Unit, onAll: (String) -> Unit) {
    if (list.size < 3) return
    item(key = "shelf_$title") {
        SectionHeaderRow(title = title, actionLabel = "All", onActionClick = { onAll(title) })
        Spacer(Modifier.height(10.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(list, key = { "s_${title}_${it.source}_${it.id}" }) { item -> AdultPoster(item, { onOpenMedia(item) }) }
        }
        Spacer(Modifier.height(18.dp))
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.adultRows(list: List<MediaItem>, onOpenMedia: (MediaItem) -> Unit) {
    items(list.chunked(3), key = { row -> "row_" + row.first().source + row.first().id }) { rowItems ->
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            rowItems.forEach { m -> AdultPoster(m, { onOpenMedia(m) }, Modifier.weight(1f)) }
            repeat(3 - rowItems.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun AdultTile(item: MediaItem, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Box(
        Modifier.fillMaxWidth().aspectRatio(2f / 3f).tvFocus(shape).clip(shape).clickable(onClick = onClick)
            .background(Color(0x33000000))
            .border(1.dp, Color.White.copy(alpha = 0.18f), shape)
    ) {
        AsyncImage(
            model = item.posterUrl.ifBlank { item.backdropUrl },
            contentDescription = item.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        // Dark fade at the bottom so the title reads on any picture.
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(78.dp)
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.88f))))
        )
        Column(Modifier.align(Alignment.BottomStart).padding(8.dp)) {
            androidx.compose.material3.Text(
                adultCardTitle(item.title), color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.Bold,
                maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 14.sp
            )
            if (item.year.isNotBlank()) Text(item.year.take(4), color = Color.White.copy(alpha = 0.7f), fontSize = 10.sp)
        }
        Text(
            "18+",
            color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Black,
            modifier = Modifier.align(Alignment.TopStart).padding(6.dp).clip(RoundedCornerShape(6.dp))
                .background(Color(0xE6B00020)).padding(horizontal = 5.dp, vertical = 2.dp)
        )
        if (item.ratingValue() > 0) {
            Row(
                Modifier.align(Alignment.TopEnd).padding(6.dp).clip(RoundedCornerShape(6.dp))
                    .background(Color.Black.copy(alpha = 0.55f)).padding(horizontal = 5.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Star, contentDescription = null, tint = Color(0xFFFFC94D), modifier = Modifier.size(10.dp))
                Spacer(Modifier.width(2.dp))
                Text(String.format("%.1f", item.ratingValue()), color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}


/** "18+⛔ - Exploits of a Young Don Juan (1986)" → "Exploits of a Young Don Juan": the poster says 18+ already. */
internal fun adultCardTitle(raw: String): String {
    val noTag = raw
        .replace(Regex("[\\[(]\\s*18\\s*\\+\\s*[\\])]"), " ")
        .replace(Regex("^[^\\p{L}\\p{N}]*18\\s*\\+[^\\p{L}\\p{N}]*"), "")
        .replace(Regex("[\\p{So}\\p{Cn}\\uFE0F]"), " ")
        .replace(Regex("\\s+"), " ").trim(' ', '-', '–', '|', ':')
    return com.example.data.remote.TitleVersions.displayTitle(noTag.ifBlank { raw }).ifBlank { noTag.ifBlank { raw } }
}
