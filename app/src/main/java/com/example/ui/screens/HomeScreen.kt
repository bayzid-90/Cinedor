package com.example.ui.screens

import com.example.ui.components.guideSpot
import com.example.ui.components.glassBubble
import com.example.ui.components.glassAccent
import dev.chrisbanes.haze.hazeSource
import com.example.ui.components.liquidGlass
import com.example.ui.components.glassBackground
import com.example.ui.components.snowHeader
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.CachePolicy
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.ui.platform.LocalContext
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import com.example.ui.theme.IsDarkTheme
import com.example.ui.theme.ShimmerBase
import com.example.ui.theme.ChipBorder
import com.example.ui.theme.ChipBg
import com.example.ui.theme.CinetorBlush
import com.example.ui.theme.CinetorRed
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.OnAccent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import com.example.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.UpcomingReminder
import com.example.data.local.UserPreferences
import com.example.data.local.WatchHistoryItem
import com.example.data.local.WatchlistItem
import com.example.data.local.sanitizeLocalDocId
import com.example.data.model.ContentSource
import com.example.data.model.HomeFeed
import com.example.data.model.MediaCategoryType
import com.example.data.model.MediaItem
import com.example.data.model.SportsMatch
import com.example.ui.components.ApiErrorOrKeyCard
import com.example.ui.components.CategoryBannerChip
import com.example.ui.components.ContinueWatchingCard
import com.example.ui.components.openItem
import com.example.ui.components.HeroBannerCarousel
import com.example.ui.components.PosterCard
import com.example.ui.components.SectionHeaderRow
import com.example.ui.components.ShimmerPosterRow
import com.example.ui.components.SportsMatchCard
import com.example.ui.components.UpcomingReleaseCard
import com.example.ui.theme.CinedorGradientColors
import com.example.ui.theme.CinedorMagenta
import com.example.ui.theme.CinedorPink
import com.example.ui.theme.CinedorViolet
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceVariant
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodel.HomeUiState
import com.example.ui.viewmodel.UiState
import com.example.data.model.isMovieLike
import com.example.data.model.isSeriesLike
import com.example.data.model.kind
import kotlinx.coroutines.delay

// Exact MovieBox top horizontal text category tabs
private val MovieBoxTopTabs = listOf(
    "All" to "Trending",
    "Movies" to "Movies",
    "Series" to "TV Series",
    "Anime" to "Anime",
    "Dramas" to "Dramas",
    "Live Sports" to "Sports",
    "Upcoming" to "Upcoming"
)

private val MovieSubTabs = listOf("Cinema", "TOP Movies", "New Bengali", "Bollywood")
private val SeriesSubTabs = listOf("Top Series", "Indian Drama")

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    homeState: HomeUiState,
    preferences: UserPreferences,
    watchlist: List<WatchlistItem>,
    history: List<WatchHistoryItem>,
    reminders: List<UpcomingReminder>,
    onSelectTab: (String) -> Unit,
    onCycleSource: (ContentSource) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenMedia: (MediaItem) -> Unit,
    onResumeHistory: (WatchHistoryItem) -> Unit,
    onToggleWatchlist: (MediaItem) -> Unit,
    onRemoveHistory: (String) -> Unit = {},
    onToggleReminder: (MediaItem) -> Unit,
    onSportsClick: (SportsMatch) -> Unit,
    onRetry: () -> Unit,
    onLoadMoreCategory: () -> Unit = {},
    onPlayChannel: (com.example.data.remote.TvChannel) -> Unit = {},
    onOpenLiveTv: () -> Unit = {},
    modifier: Modifier = Modifier,
    onOpenPlatform: (String) -> Unit = {},
    onOpenRecent: () -> Unit = {},
    onOpenUltra: () -> Unit = {},
    /** A title that is likely opened next (season, episode): its links are got ready. */
    onGetReady: (MediaItem, Int, Int) -> Unit = { _, _, _ -> }
) {
    val watchlistIds = watchlist.map { it.contentId }.toSet() + watchlist.map { it.id }.toSet()
    val reminderIds = reminders.map { it.contentId }.toSet() + reminders.map { it.id }.toSet()

    val listState = rememberLazyListState()
    val tabRowState = rememberLazyListState()
    // The bottom bar's Home button: back to the top of "For You" (page and tab row).
    LaunchedEffect(HomeReset.tick) {
        if (HomeReset.tick > 0) {
            runCatching { listState.scrollToItem(0) }
            runCatching { tabRowState.scrollToItem(0) }
        }
    }
    val isScrolled by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 80 }
    }

    var selectedMovieSubTab by remember { mutableStateOf("Cinema") }
    var selectedSeriesSubTab by remember { mutableStateOf("Top Series") }

    // MovieBox animated rotating search ticker titles
    val tickerTitles = remember(homeState.feedState) {
        val feed = (homeState.feedState as? UiState.Success)?.data
        val titles = (feed?.trendingItems.orEmpty() + feed?.banners.orEmpty())
            .map { it.title }
            .distinct()
            .take(10)
        titles.ifEmpty { listOf("Solo Leveling", "Squid Game", "Demon Slayer", "Avengers: Infinity War") }
    }
    var tickerIndex by remember { mutableIntStateOf(0) }
    LaunchedEffect(tickerTitles) {
        while (true) {
            delay(3400)
            tickerIndex = (tickerIndex + 1) % tickerTitles.size
        }
    }

    val isFullHomeWithHero = homeState.selectedTab == "All" &&
        (homeState.feedState as? UiState.Success)?.data?.banners?.isNotEmpty() == true

    val successFeed = (homeState.feedState as? UiState.Success)?.data
    val allPool = remember(successFeed) {
        if (successFeed == null) {
            emptyList()
        } else {
            com.example.data.remote.VideoFirst.arrange((successFeed.trendingItems + successFeed.sections.flatMap { it.items }).distinctBy { it.id })
        }
    }
    // How many posters the bottom grid shows; "More" adds the next ones.
    var trendLimit by remember(successFeed) { mutableIntStateOf(18) }
    // Warm the image disk cache with the first posters so rows appear instantly while scrolling.
    val prefetchContext = LocalContext.current
    LaunchedEffect(successFeed) {
        val feed = successFeed ?: return@LaunchedEffect
        // Banners first (big images), then every row's first posters.
        val bannerUrls = (feed.trendingItems.take(8) + feed.banners.take(8))
            .mapNotNull { it.posterUrl.ifBlank { it.backdropUrl }.ifBlank { null } }
            .map { it to 720 }
        val posterUrls = (feed.trendingItems.take(25) + feed.sections.flatMap { it.items.take(14) })
            .mapNotNull { it.posterUrl.ifBlank { it.backdropUrl }.ifBlank { null } }
            .map { it to 360 }
        val loader = prefetchContext.imageLoader
        (bannerUrls + posterUrls).distinct().take(160).forEach { (raw, w) ->
            val thumb = com.example.ui.components.posterThumbUrl(raw, w)
            val key = com.example.ui.components.posterCacheKey(thumb, w)
            loader.enqueue(
                ImageRequest.Builder(prefetchContext)
                    .data(thumb)
                    .diskCacheKey(key)
                    .memoryCacheKey(key)
                    .build()
            )
        }
    }

    // Rows of the servers' Home, each on the page it belongs to.
    val homeRows = remember(successFeed) { HomeShelves.rows(successFeed, HomeShelves.Page.HOME) }
    val movieRows = remember(successFeed) { HomeShelves.rows(successFeed, HomeShelves.Page.MOVIES) }
    val seriesRows = remember(successFeed) { HomeShelves.rows(successFeed, HomeShelves.Page.SERIES) }
    // A server's own "Top Movies" / "Top Series" ranking is what the button of that name shows.
    fun ranking(rows: List<com.example.data.model.HomeSection>, name: String) = rows.firstOrNull { it.title.trim().equals(name, true) }?.items.orEmpty()
    val trendingMovies = remember(allPool, selectedMovieSubTab, homeState.banglaLatest) {
        // Films only: never fill this row with series when there are no films.
        val moviesOnly = allPool.filter { it.isMovieLike }
        when (selectedMovieSubTab) {
            // Bangla films from every server (original and Bangla dubbed); never other films.
            "New Bengali" -> homeState.banglaLatest.filter { it.isMovieLike }.ifEmpty {
                moviesOnly.filter { com.example.ui.components.BrowseCatalog.languageOf(it) == "bangla" }
            }
            "Bollywood" -> moviesOnly.filter {
                it.title.contains("hindi", true) ||
                    it.languageBadge.contains("hindi", true) ||
                    it.country.contains("india", true)
            }.ifEmpty { moviesOnly.drop(6) }
            "TOP Movies" -> ranking(movieRows, "Top Movies") + moviesOnly.sortedByDescending { it.rating.toDoubleOrNull() ?: 0.0 }
            else -> moviesOnly
        }.distinctBy { it.title.lowercase().trim() }
    }
    val trendingSeries = remember(allPool, selectedSeriesSubTab) {
        // Series / web series only; K-Drama, C-Drama and Anime have their own pages.
        val seriesOnly = allPool.filter { it.isSeriesLike && it.kind !in HomeShelves.ownPage }
        when (selectedSeriesSubTab) {
            "Indian Drama" -> seriesOnly.filter { it.country.contains("india", true) || it.languageBadge.contains("hindi", true) }
            else -> ranking(seriesRows, "Top Series") + seriesOnly
        }.distinctBy { it.title.lowercase().trim() }
    }

    // Colour of the poster in the top slider (the background takes it).
    var heroTint by remember { mutableStateOf<Color?>(null) }
    val snowOn = com.example.ui.components.WinterSnow.on
    // Opening Home anew freezes the broken posters again.
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { com.example.ui.components.IceState.freezeAll() } }
    // The sticky header blurs the posters scrolling under it (Liquid Glass).
    val homeHaze = remember { dev.chrisbanes.haze.HazeState() }
    Box(
        modifier = modifier
            .fillMaxSize()
            // With the winter snow on, the page keeps the theme's own colour so the two match.
            .glassBackground(if (snowOn && IsDarkTheme) CinetorRed else null)
    ) {
        var pullRefreshing by remember { mutableStateOf(false) }
        LaunchedEffect(homeState.selectedTab, if (homeState.selectedTab in listOf("Movies", "Series", "Anime", "Dramas")) homeState.filteredItems else homeState.feedState) { pullRefreshing = false }
        LaunchedEffect(pullRefreshing) {
            if (pullRefreshing) {
                delay(8000)
                pullRefreshing = false
            }
        }
        com.example.ui.components.OnTabTappedAgain(listState) { if (!pullRefreshing) { pullRefreshing = true; onRetry() } }
        val pullState = rememberPullToRefreshState()
        val headerOffset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 108.dp
        PullToRefreshBox(
            isRefreshing = pullRefreshing,
            onRefresh = {
                pullRefreshing = true
                onRetry()
            },
            state = pullState,
            indicator = {
                // Show the spinner just below the sticky header so it is visible.
                PullToRefreshDefaults.Indicator(
                    state = pullState,
                    isRefreshing = pullRefreshing,
                    color = CinetorRed,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = headerOffset)
                )
            },
            modifier = Modifier.fillMaxSize().hazeSource(homeHaze)
        ) {
        // The top of the screen takes the colour of the poster in the slider, fading away as you scroll.
        val bgTint by androidx.compose.animation.animateColorAsState(
            heroTint?.takeIf { !snowOn } ?: Color.Transparent,
            animationSpec = androidx.compose.animation.core.tween(900),
            label = "home_bg_tint"
        )
        val tintFade by remember {
            derivedStateOf {
                if (listState.firstVisibleItemIndex > 0) 0f
                else (1f - listState.firstVisibleItemScrollOffset / 1100f).coerceIn(0f, 1f)
            }
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(760.dp)
                .graphicsLayer { alpha = tintFade }
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to bgTint.copy(alpha = bgTint.alpha * 0.85f),
                            0.40f to bgTint.copy(alpha = bgTint.alpha * 0.45f),
                            0.75f to bgTint.copy(alpha = bgTint.alpha * 0.12f),
                            1.0f to Color.Transparent
                        )
                    )
                )
        )
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 104.dp,
                bottom = 110.dp
            )
        ) {
            when (val feedState = homeState.feedState) {
                is UiState.Loading -> {
                    item(key = "loading_hero") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(300.dp)
                                .padding(horizontal = 48.dp)
                                .clip(RoundedCornerShape(28.dp))
                                .background(
                                    Brush.verticalGradient(listOf(ShimmerBase, ShimmerBase.copy(alpha = 0.6f)))
                                )
                        )
                        Spacer(modifier = Modifier.height(20.dp))
                        ShimmerPosterRow()
                        Spacer(modifier = Modifier.height(20.dp))
                        ShimmerPosterRow()
                    }
                }

                is UiState.Error -> {
                    item(key = "home_error") {
                        Spacer(modifier = Modifier.height(12.dp))
                        ApiErrorOrKeyCard(
                            message = feedState.message,
                            isApiKeyMissing = feedState.isApiKeyMissing,
                            onRetry = onRetry
                        )
                    }
                    if (history.isNotEmpty()) {
                        item(key = "continue_watching_fallback") {
                            ContinueWatchingSection(history = history, onResumeHistory = onResumeHistory, onRemoveHistory = onRemoveHistory)
                        }
                    }
                }

                is UiState.Success -> {
                    val feed: HomeFeed = feedState.data

                    when (homeState.selectedTab) {
                        "Live Sports" -> {
                            item(key = "sports_only_header") {
                                SectionHeaderRow(title = "Live")
                                Spacer(modifier = Modifier.height(10.dp))
                            }
                            // Tidy again here so an old saved feed can't bring back finished games.
                            val shownMatches = com.example.data.remote.SportsTidy.tidy(feed.sportsMatches)
                            if (shownMatches.isEmpty()) {
                                item(key = "sports_empty") {
                                    Text(
                                        text = "No live matches scheduled right now. Check back soon.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = TextSecondary,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                                    )
                                }
                            } else {
                                items(shownMatches, key = { it.id }) { match ->
                                    SportsMatchCard(
                                        match = match,
                                        onClick = { onSportsClick(match) },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }

                        "Upcoming" -> {
                            item(key = "upcoming_only_header") {
                                SectionHeaderRow(title = "Coming Soon")
                                Spacer(modifier = Modifier.height(10.dp))
                            }
                            item(key = "upcoming_grid_rows") {
                                val upcomingList = feed.upcomingItems.ifEmpty { homeState.filteredItems }
                                if (upcomingList.isEmpty()) {
                                    Box(
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 60.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (homeState.isCategoryLoading) {
                                            CircularProgressIndicator(color = CinetorRed, strokeWidth = 2.5.dp, modifier = Modifier.size(30.dp))
                                        } else {
                                            Text("Nothing announced yet — check back soon", color = TextMuted, style = MaterialTheme.typography.bodyMedium)
                                        }
                                    }
                                }
                                val chunked = upcomingList.chunked(3)
                                Column(
                                    modifier = Modifier.padding(horizontal = 12.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    chunked.forEach { rowItems ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            rowItems.forEach { item ->
                                                val docId = sanitizeLocalDocId(item.id, item.title)
                                                UpcomingReleaseCard(
                                                    item = item,
                                                    isReminded = reminderIds.contains(item.id) || reminderIds.contains(docId),
                                                    onToggleReminder = { onToggleReminder(item) },
                                                    onClick = { onOpenMedia(item) },
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }
                                            repeat(3 - rowItems.size) {
                                                Spacer(modifier = Modifier.weight(1f))
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        "Movies", "Series", "Anime", "Dramas" -> {
                            if (homeState.selectedTab == "Anime" && homeState.aniTrending.isNotEmpty()) {
                                item(key = "anilist_trending") {
                                    SectionHeaderRow(title = "\uD83D\uDD25 Trending Anime (AniList)", actionLabel = "All",
                                        onActionClick = { com.example.ui.components.BrowseCatalog.open = HomeLists.ranked("Trending Anime", homeState.aniTrending) })
                                    Spacer(modifier = Modifier.height(10.dp))
                                    LazyRow(
                                        contentPadding = PaddingValues(horizontal = 12.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        itemsIndexed(homeState.aniTrending.take(20), key = { _, it -> "al_${it.id}" }) { index, item ->
                                            PosterCard(item = item, onClick = { onOpenMedia(item) }, rankNumber = if (index < 10) index + 1 else null)
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(18.dp))
                                }
                            }
                            // The ranked rows of this kind, 1 to 10, above the full list.
                            if (homeState.selectedTab == "Movies") {
                                rankedWithButtons("Trending Movies", MovieSubTabs, selectedMovieSubTab, { selectedMovieSubTab = it }, trendingMovies, onOpenMedia)
                                movieRows.filterNot { it.title.trim().equals("Top Movies", true) || it.title.trim().equals("Trending Movies", true) }
                                    .forEach { row -> homeShelf(row, numbered = true, onOpen = onOpenMedia, onAll = { com.example.ui.components.BrowseCatalog.open = HomeLists.section(row) }) }
                            }
                            if (homeState.selectedTab == "Series") {
                                rankedWithButtons("Trending TV Series", SeriesSubTabs, selectedSeriesSubTab, { selectedSeriesSubTab = it }, trendingSeries, onOpenMedia)
                                seriesRows.filterNot { it.title.trim().equals("Top Series", true) || it.title.trim().equals("Trending Series", true) }
                                    .forEach { row -> homeShelf(row, numbered = true, onOpen = onOpenMedia, onAll = { com.example.ui.components.BrowseCatalog.open = HomeLists.section(row) }) }
                            }
                            item(key = "filtered_header") {
                                SectionHeaderRow(title = "Top ${homeState.selectedTab}")
                                Spacer(modifier = Modifier.height(10.dp))
                            }
                            if (homeState.isCategoryLoading) {
                                item(key = "cat_shimmer") {
                                    ShimmerPosterRow()
                                    Spacer(modifier = Modifier.height(12.dp))
                                    ShimmerPosterRow()
                                }
                            } else {
                                // While a tab has nothing yet, only show Home titles of the same kind.
                                val list = homeState.filteredItems.ifEmpty {
                                    val pool = feed.sections.flatMap { it.items }.distinctBy { it.id }
                                    when (homeState.selectedTab) {
                                        "Movies" -> pool.filter { it.isMovieLike }
                                        "Series" -> pool.filter { it.isSeriesLike }
                                        "Anime" -> pool.filter { it.kind == com.example.data.model.ContentKind.ANIME }
                                        "Dramas" -> pool.filter { it.isSeriesLike && it.kind != com.example.data.model.ContentKind.ANIME }
                                        else -> pool
                                    }.take(24)
                                }
                                items(list.chunked(3)) { rowItems ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 5.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        rowItems.forEach { media ->
                                            PosterCard(
                                                item = media,
                                                onClick = { onOpenMedia(media) },
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                        repeat(3 - rowItems.size) {
                                            Spacer(modifier = Modifier.weight(1f))
                                        }
                                    }
                                }
                                // Endless scroll: reaching the bottom loads the next page
                                if (homeState.filteredItems.isNotEmpty()) {
                                    item(key = "cat_more_" + homeState.categoryPage) {
                                        LaunchedEffect(homeState.categoryPage, homeState.selectedTab) { onLoadMoreCategory() }
                                        Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                                            if (homeState.categoryEnd) {
                                                Text("You've seen everything here", color = TextMuted, style = MaterialTheme.typography.labelMedium)
                                            } else {
                                                CircularProgressIndicator(color = CinetorRed, strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        else -> {
                            // 100% MovieBox Home Screen Flow!
                            // 1. Hero Banner + Overlapping Floating Mini-Poster Cards
                            val adminSlides = com.example.ui.components.RemoteConsole.config.let { c ->
                                c?.pinned.orEmpty() + c?.carousel.orEmpty()
                            }
                            if (feed.banners.isNotEmpty() || adminSlides.isNotEmpty() || feed.trendingItems.isNotEmpty() || homeState.trendingAll.isNotEmpty() || homeState.newUploads.isNotEmpty()) {
                                item(key = "hero_banner") {
                                    // Everything that is trending goes into the slider (trending first, then banners)
                                    val heroItems = remember(feed, homeState.updates24h, homeState.trendingAll, homeState.newUploads, adminSlides) {
                                        // Admin app: pinned titles first, then everything trending on both servers,
                                        // mixed one by one so Server 1 and Server 2 both show up.
                                        // Every title is put in its server's line, then the two lines are
                                        // taken turn by turn (1, 2, 1, 2 ...) so both servers get the same share.
                                        fun keyOf(m: com.example.data.model.MediaItem) = m.title.lowercase().replace(Regex("\\s*\\[[^\\]]*\\]"), "").trim()
                                        val pool = (feed.banners + feed.trendingItems + homeState.trendingAll + homeState.updates24h + homeState.newUploads +
                                            feed.sections.flatMap { it.items.take(6) })
                                            .filter { it.posterUrl.isNotBlank() || it.backdropUrl.isNotBlank() }
                                            .distinctBy { keyOf(it) }
                                        val (two, one) = pool.partition { it.source.equals("movielinkbd", true) }
                                        val mixed = buildList {
                                            for (i in 0 until maxOf(one.size, two.size)) { one.getOrNull(i)?.let(::add); two.getOrNull(i)?.let(::add) }
                                        }
                                        (adminSlides.map { it.openItem() } + com.example.data.remote.VideoFirst.arrange(mixed))
                                            .filter { it.posterUrl.isNotBlank() || it.backdropUrl.isNotBlank() }
                                            .distinctBy { keyOf(it) }
                                            .take(16)
                                            .ifEmpty { feed.banners }
                                            .ifEmpty { adminSlides.map { it.openItem() } }
                                    }
                                    HeroBannerCarousel(
                                        banners = heroItems,
                                        watchlistIds = watchlistIds,
                                        onPlayClick = onOpenMedia,
                                        onToggleWatchlist = onToggleWatchlist,
                                        onTint = { heroTint = it },
                                        onLookedAt = { onGetReady(it, 1, 1) },
                                        // Sponsored posters from the Admin panel (none for Premium users).
                                        sponsored = if (com.example.ui.components.PremiumState.isActive) emptyList()
                                            else com.example.ui.components.RemoteConsole.config?.sponsored.orEmpty()
                                    )
                                    Spacer(modifier = Modifier.height(14.dp))
                                }
                            } else {
                                item(key = "top_spacer") {
                                    Spacer(modifier = Modifier.height(8.dp))
                                }
                            }

                            // Continue Watching sits right under the poster slider, above Top 10.
                            if (history.isNotEmpty() && com.example.ui.components.RemoteConsole.on(com.example.data.remote.AppSections.CONTINUE)) {
                                item(key = "continue_watching") {
                                    LaunchedEffect(history.first().id) {
                                        val h = history.first(); kotlinx.coroutines.delay(1_500L)
                                        onGetReady(h.toMediaItem(), h.season, h.episode)
                                    }
                                    ContinueWatchingSection(history = history, onResumeHistory = onResumeHistory, onRemoveHistory = onRemoveHistory)
                                    Spacer(modifier = Modifier.height(18.dp))
                                }
                            }

                            // Top 10: the servers' ranking, or what's trending on both servers when it's empty.
                            // While MovieBox gives no videos, the ranked titles that play come first, then trending ones that do.
                            val top10 = (if (com.example.data.remote.VideoFirst.closed && homeState.ranking.isNotEmpty()) com.example.data.remote.VideoFirst.arrange(homeState.ranking + homeState.trendingAll)
                                else homeState.ranking.ifEmpty { homeState.trendingAll.ifEmpty { feed.trendingItems } })
                                .filter { it.posterUrl.isNotBlank() }
                                .distinctBy { it.title.lowercase().trim() }
                                .take(10)
                            if (top10.size >= 3) {
                                item(key = "ranking_top10") {
                                    val widgetContext = androidx.compose.ui.platform.LocalContext.current
                                    androidx.compose.runtime.LaunchedEffect(top10.map { it.id }) { com.example.widget.CinedorWidgets.saveTop(widgetContext, top10) }
                                    SectionHeaderRow(
                                        title = "\uD83C\uDFC6 Top 10 Today",
                                        actionLabel = "All",
                                        onActionClick = { com.example.ui.components.BrowseCatalog.open = HomeLists.top10(top10) }
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    LazyRow(
                                        contentPadding = PaddingValues(horizontal = 12.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        itemsIndexed(top10, key = { _, it -> "rk_${it.source}_${it.id}" }) { index, item ->
                                            PosterCard(item = item, onClick = { onOpenMedia(item) }, rankNumber = index + 1)
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(18.dp))
                                }
                            }

                            // Cinedor Picks: titles pinned in the Admin app, with their caption.
                            val pins = com.example.ui.components.RemoteConsole.config?.pinned.orEmpty()
                            if (pins.isNotEmpty() && com.example.ui.components.RemoteConsole.on(com.example.data.remote.AppSections.PICKS)) {
                                item(key = "pinned_picks") {
                                    com.example.ui.components.PinnedPicksRow(pins = pins, onOpen = onOpenMedia)
                                    Spacer(modifier = Modifier.height(18.dp))
                                }
                            }

                            // Live Now: popular live channels (round logos), tap to watch.
                            item(key = "home_live_now") {
                                HomeLiveNow(onPlay = onPlayChannel, onViewAll = onOpenLiveTv)
                            }

                            // Netflix, Prime, Hoichoi… one row, like the channels above.
                            item(key = "home_platforms") {
                                HomePlatforms(onOpen = onOpenPlatform)
                            }

                            // Coming Soon: right under Live Now, near the top of Home.
                            if (feed.upcomingItems.isNotEmpty()) {
                                item(key = "coming_soon_shelf") {
                                    SectionHeaderRow(
                                        title = "Coming Soon",
                                        actionLabel = "All",
                                        onActionClick = { onSelectTab("Upcoming") }
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    LazyRow(
                                        contentPadding = PaddingValues(horizontal = 12.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        items(feed.upcomingItems.take(12).distinctBy { "up_${it.id}" }, key = { "up_${it.id}" }) { item ->
                                            val docId = sanitizeLocalDocId(item.id, item.title)
                                            UpcomingReleaseCard(
                                                item = item,
                                                isReminded = reminderIds.contains(item.id) || reminderIds.contains(docId),
                                                onToggleReminder = { onToggleReminder(item) },
                                                onClick = { onOpenMedia(item) }
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(20.dp))
                                }
                            }

                            // The newest titles of every server, newest first, right at the top.
                            val newUploads = homeState.newUploads.ifEmpty {
                                feed.sections.firstOrNull { it.id == "s2_latest" }?.items.orEmpty()
                            }
                            if (newUploads.isNotEmpty() && com.example.ui.components.RemoteConsole.on(com.example.data.remote.AppSections.NEW_UPLOADS)) newUploads.let { latestItems ->
                                item(key = "s2_latest_top") {
                                    SectionHeaderRow(title = "Recently Added", actionLabel = "All", onActionClick = onOpenRecent)
                                    Spacer(modifier = Modifier.height(10.dp))
                                    LazyRow(
                                        contentPadding = PaddingValues(horizontal = 12.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        items(latestItems.distinctBy { it.source + it.id }, key = { "s2top_" + it.source + it.id }) { item ->
                                            PosterCard(item = item, onClick = { onOpenMedia(item) }, timed = true)
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(18.dp))
                                }
                            }

                            // Cinedor Ultra: the titles with a 2K or 4K video, right under Recently Added.
                            val ultra = com.example.ui.components.RemoteConsole.rawJson.let { com.example.data.remote.Ultra.row() }
                            if (ultra.isNotEmpty()) item(key = "cinedor_ultra") {
                                SectionHeaderRow(title = "Cinedor Ultra", actionLabel = "All", onActionClick = onOpenUltra)
                                Spacer(modifier = Modifier.height(10.dp))
                                LazyRow(
                                    modifier = Modifier.testTag("ultra_row"),
                                    contentPadding = PaddingValues(horizontal = 12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    items(ultra, key = { "ultra_" + it.source + it.id }) { item ->
                                        PosterCard(item = item, onClick = { onOpenMedia(item) }, sharp = item.qualityBadge)
                                    }
                                }
                                Spacer(modifier = Modifier.height(18.dp))
                            }

                            // Every title sorted into its language automatically (বাংলা, Hindi, English…)
                            val byLanguage = (allPool + homeState.updates24h + homeState.ranking)
                                .distinctBy { it.title.lowercase().trim() }
                                .groupBy { com.example.ui.components.BrowseCatalog.languageOf(it) }
                            com.example.ui.components.BrowseCatalog.languages.forEach { lang ->
                                // Bangla: every server's Bangla and Bangla-dubbed list first, then the ones on Home.
                                val list = if (lang.value == "bangla")
                                    (homeState.banglaLatest + byLanguage[lang.value].orEmpty()).distinctBy { it.title.lowercase().trim() }
                                else com.example.data.remote.VideoFirst.arrange(byLanguage[lang.value].orEmpty())
                                // The Admin panel can hide the "Latest Bangla & Dubbed" row.
                                val shown = lang.value != "bangla" || com.example.ui.components.RemoteConsole.on(com.example.data.remote.AppSections.BANGLA)
                                if (shown && list.size >= 4) {
                                    item(key = "lang_row_" + lang.value) {
                                        SectionHeaderRow(
                                            title = lang.label,
                                            actionLabel = "All",
                                            onActionClick = { com.example.ui.components.BrowseCatalog.open = lang }
                                        )
                                        Spacer(modifier = Modifier.height(10.dp))
                                        LazyRow(
                                            contentPadding = PaddingValues(horizontal = 12.dp),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            items(list.take(if (lang.value == "bangla") 30 else 20).distinctBy { "lr_${lang.value}_${it.source}_${it.id}" }, key = { "lr_${lang.value}_${it.source}_${it.id}" }) { item ->
                                                PosterCard(item = item, onClick = { onOpenMedia(item) })
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(18.dp))
                                    }
                                }
                            }

                            // Ad banner (from the admin app; hidden for Premium)
                            item(key = "home_ad_banner") {
                                com.example.ui.components.AdBanner()
                            }

                            // 6. "Categories" Photo-Backed Banner Chips Strip (exact MovieBox look!)
                            item(key = "moviebox_categories_strip") {
                                SectionHeaderRow(title = "Categories")
                                Spacer(modifier = Modifier.height(10.dp))
                                val previews = allPool.mapNotNull { it.posterUrl.ifBlank { null } }
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    item {
                                        CategoryBannerChip(
                                            label = "All",
                                            previewImageUrl = previews.getOrNull(0),
                                            accentColors = listOf(Color(0xFF281938), Color(0xFF181224)),
                                            onClick = { com.example.ui.components.BrowseCatalog.open = HomeLists.all(allPool) }
                                        )
                                    }
                                    item {
                                        CategoryBannerChip(
                                            label = "All Movies",
                                            previewImageUrl = previews.getOrNull(1),
                                            accentColors = listOf(Color(0xFF3A1D4E), Color(0xFF6B3E52)),
                                            onClick = { onSelectTab("Movies") }
                                        )
                                    }
                                    item {
                                        CategoryBannerChip(
                                            label = "All Dramas",
                                            previewImageUrl = previews.getOrNull(2),
                                            accentColors = listOf(Color(0xFF4A1838), Color(0xFF843554)),
                                            onClick = { onSelectTab("Dramas") }
                                        )
                                    }
                                    item {
                                        CategoryBannerChip(
                                            label = "Top Anime",
                                            previewImageUrl = previews.getOrNull(3),
                                            accentColors = listOf(Color(0xFF2B1C54), Color(0xFF6236A8)),
                                            onClick = { onSelectTab("Anime") }
                                        )
                                    }
                                    item {
                                        CategoryBannerChip(
                                            label = "TV Series",
                                            previewImageUrl = previews.getOrNull(4),
                                            accentColors = listOf(Color(0xFF1D2446), Color(0xFF4A2A6A)),
                                            onClick = { onSelectTab("Series") }
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(18.dp))
                            }

                            // 7. "🔥 Fresh in Last 24h" / Hot Picks
                            if (homeState.updates24h.isNotEmpty()) {
                                item(key = "updates_24h") {
                                    SectionHeaderRow(
                                        title = "\uD83D\uDD25 Trending now",
                                        actionLabel = "All",
                                        onActionClick = { com.example.ui.components.BrowseCatalog.open = HomeLists.trending(homeState.updates24h) }
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    LazyRow(
                                        contentPadding = PaddingValues(horizontal = 12.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        items(
                                            homeState.updates24h.distinctBy { "${it.source}_${it.id}" }.take(15),
                                            key = { "u24_${it.source}_${it.id}" }
                                        ) { item ->
                                            PosterCard(item = item, onClick = { onOpenMedia(item) })
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(18.dp))
                                }
                            }

                            // 8. The servers' own rows (Popular, Bollywood, Comedy…). Only Top 10 Today has numbers here,
                            // and a title of the "Trending now" row above isn't shown in the servers' one again.
                            val above = homeState.updates24h.distinctBy { "${it.source}_${it.id}" }.take(15).map { it.title.lowercase().trim() }.toSet()
                            homeRows.forEach { row ->
                                val shown = if (row.isRanked) row.copy(items = row.items.filter { it.title.lowercase().trim() !in above }) else row
                                if (shown.items.size >= 3) homeShelf(shown, numbered = false, onOpen = onOpenMedia, onAll = { com.example.ui.components.BrowseCatalog.open = HomeLists.section(row) })
                            }

                            // Browse every video by category (genre rows built from all loaded titles)
                            val genreRows = HomeLists.genres(allPool + homeState.updates24h).take(12)
                            if (genreRows.isNotEmpty()) {
                                item(key = "category_header") {
                                    SectionHeaderRow(title = "Browse by category")
                                    Spacer(modifier = Modifier.height(10.dp))
                                    LazyRow(
                                        contentPadding = PaddingValues(horizontal = 16.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        items(genreRows) { (g, list) ->
                                            Box(
                                                modifier = Modifier
                                                    .height(34.dp)
                                                    .clip(CircleShape)
                                                    .background(ChipBg)
                                                    .border(1.dp, ChipBorder, CircleShape)
                                                    .clickable { com.example.ui.components.BrowseCatalog.open = HomeLists.genre(g, list) }
                                                    .testTag("genre_chip_$g")
                                                    .padding(horizontal = 14.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    g,
                                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                                    color = TextPrimary
                                                )
                                            }
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(18.dp))
                                }
                                genreRows.forEach { (genre, list) ->
                                    item(key = "genre_row_$genre") {
                                        SectionHeaderRow(
                                            title = genre,
                                            actionLabel = "All",
                                            onActionClick = { com.example.ui.components.BrowseCatalog.open = HomeLists.genre(genre, list) }
                                        )
                                        Spacer(modifier = Modifier.height(10.dp))
                                        LazyRow(
                                            contentPadding = PaddingValues(horizontal = 12.dp),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            items(list.take(18).distinctBy { "g_${genre}_${it.id}" }, key = { "g_${genre}_${it.id}" }) { m ->
                                                PosterCard(item = m, onClick = { onOpenMedia(m) })
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(18.dp))
                                    }
                                }
                            }

                            // 10. Bottom "Most Trending" 3-Column Grid (exact MovieBox bottom scroll!)
                            if (allPool.size >= 6) {
                                item(key = "most_trending_header") {
                                    SectionHeaderRow(title = "Most Trending")
                                    Spacer(modifier = Modifier.height(10.dp))
                                }
                                items(allPool.take(trendLimit).chunked(3)) { rowItems ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 4.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        rowItems.forEach { media ->
                                            PosterCard(
                                                item = media,
                                                onClick = { onOpenMedia(media) },
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                        repeat(3 - rowItems.size) {
                                            Spacer(modifier = Modifier.weight(1f))
                                        }
                                    }
                                }
                                if (allPool.size > trendLimit) {
                                    item(key = "most_trending_more") {
                                        Box(
                                            Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 14.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .height(46.dp)
                                                    .glassAccent(RoundedCornerShape(23.dp))
                                                    .clickable { trendLimit += 18 }
                                                    .padding(horizontal = 34.dp)
                                                    .testTag("home_more_button"),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    "More",
                                                    color = Color.White,
                                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                                                )
                                                Spacer(Modifier.width(6.dp))
                                                Icon(
                                                    Icons.Rounded.KeyboardArrowDown,
                                                    contentDescription = null,
                                                    tint = Color.White,
                                                    modifier = Modifier.size(22.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        }

        // STICKY TOP HEADER (logo + wordmark + round search button, then red pill category tabs)
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .snowHeader()
                .liquidGlass(
                    RoundedCornerShape(bottomStart = 26.dp, bottomEnd = 26.dp),
                    state = homeHaze
                )
                .statusBarsPadding()
                .padding(top = 6.dp, bottom = 8.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Logo + wordmark.
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .testTag("home_logo"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.cinedor_logo),
                        contentDescription = "Cinedor",
                        modifier = Modifier.size(30.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = buildAnnotatedString {
                            withStyle(SpanStyle(fontWeight = FontWeight.Light)) { append("CINE") }
                            withStyle(SpanStyle(fontWeight = FontWeight.Black)) { append("DOR") }
                        },
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontSize = 19.sp,
                            letterSpacing = 4.sp
                        ),
                        color = TextPrimary,
                        maxLines = 1
                    )
                }

                Spacer(modifier = Modifier.weight(1f))

                com.example.ui.components.NotificationBellButton(40)
                Spacer(modifier = Modifier.width(10.dp))

                // Round white search button
                Box(
                    modifier = Modifier
                        .guideSpot("home_search")
                        .size(40.dp)
                        .shadow(6.dp, CircleShape, ambientColor = Color.Black.copy(alpha = 0.10f), spotColor = Color.Black.copy(alpha = 0.18f))
                        .glassBubble(CircleShape)
                        .clickable(onClick = onOpenSearch)
                        .testTag("home_search_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = "Search ${tickerTitles[tickerIndex % tickerTitles.size]}",
                        tint = TextPrimary,
                        modifier = Modifier.size(21.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Pill category tabs: selected = solid red, others = light outlined pills
            LazyRow(
                modifier = Modifier.guideSpot("home_tabs"),
                state = tabRowState,
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                items(MovieBoxTopTabs) { (tabKey, displayLabel) ->
                    val selected = homeState.selectedTab == tabKey
                    Box(
                        modifier = Modifier
                            .height(34.dp)
                            .then(
                                if (selected) {
                                    Modifier.shadow(4.dp, CircleShape, spotColor = CinetorRed)
                                } else {
                                    Modifier
                                }
                            )
                            .then(if (selected) Modifier.glassAccent(CircleShape) else Modifier.glassBubble(CircleShape))
                            .clickable { onSelectTab(tabKey) }
                            .padding(horizontal = 16.dp)
                            .testTag("home_tab_${tabKey.lowercase().replace(" ", "_")}")
                            .semantics { this.selected = selected },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (tabKey == "All") "For You" else displayLabel,
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 13.5.sp
                            ),
                            color = if (selected) OnAccent else TextPrimary.copy(alpha = 0.85f),
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MovieBoxSubFilterRow(
    tabs: List<String>,
    selected: String,
    onSelect: (String) -> Unit
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        items(tabs) { tab ->
            val isSelected = selected == tab
            Box(
                modifier = Modifier
                    .height(32.dp)
                    .clip(CircleShape)
                    .background(if (isSelected) CinetorRed else ChipBg)
                    .border(1.dp, if (isSelected) CinetorRed else ChipBorder, CircleShape)
                    .clickable { onSelect(tab) }
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = tab,
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 13.sp
                    ),
                    color = if (isSelected) OnAccent else TextPrimary.copy(alpha = 0.85f)
                )
            }
        }
    }
}

@Composable
private fun ContinueWatchingSection(
    history: List<WatchHistoryItem>,
    onResumeHistory: (WatchHistoryItem) -> Unit,
    onRemoveHistory: (String) -> Unit = {}
) {
    Column {
        SectionHeaderRow(title = "Continue Watching")
        Spacer(modifier = Modifier.height(10.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(history.distinctBy { it.id }.take(10), key = { it.id }) { entry ->
                ContinueWatchingCard(
                    history = entry,
                    onClick = { onResumeHistory(entry) },
                    onRemove = { onRemoveHistory(entry.id) }
                )
            }
        }
    }
}


/** "Live Now" row on Home: Bangladesh and sports channels first, round logos with a colour ring. */
@Composable
private fun HomeLiveNow(onPlay: (com.example.data.remote.TvChannel) -> Unit, onViewAll: () -> Unit) {
    val context = LocalContext.current
    var channels by remember { mutableStateOf(com.example.data.remote.TvHealth.lastChecked.orEmpty()) }
    LaunchedEffect(Unit) {
        if (channels.isEmpty()) {
            val list = com.example.data.remote.TvChannels.load(context)
            channels = com.example.data.remote.TvHealth.applyKnown(context, list)
            channels = com.example.data.remote.TvHealth.applyKnown(context, com.example.data.remote.TvChannels.withLogos(context, list))
        }
    }
    val picks = remember(channels) {
        channels.sortedWith(
            compareByDescending<com.example.data.remote.TvChannel> { "Bangladesh" in it.tags && it.group == "Sports" }
                .thenByDescending { it.group == "Sports" }
                .thenByDescending { "Bangladesh" in it.tags }
        ).take(14)
    }
    if (picks.isEmpty()) return
    Column(modifier = Modifier.padding(bottom = 18.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(9.dp).clip(CircleShape).background(Color(0xFFE53935)))
            Spacer(Modifier.width(8.dp))
            Text("Live Now", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold, fontSize = 18.sp), color = TextPrimary, modifier = Modifier.weight(1f))
            Text("View All ›", color = CinetorRed, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.clip(CircleShape).clickable(onClick = onViewAll).padding(horizontal = 8.dp, vertical = 4.dp))
        }
        Spacer(Modifier.height(10.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            items(picks, key = { "live_" + it.id }) { ch ->
                Column(
                    modifier = Modifier.width(78.dp).clip(RoundedCornerShape(12.dp)).clickable { onPlay(ch) },
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(74.dp)
                            .clip(CircleShape)
                            .background(Brush.linearGradient(listOf(Color(0xFF4FACFE), Color(0xFFB06AB3), Color(0xFFE5578A))))
                            .padding(3.dp)
                    ) {
                        com.example.ui.components.ChannelLogo(ch.logoCandidates, ch.name, Modifier.fillMaxSize().clip(CircleShape))
                    }
                    Spacer(Modifier.height(6.dp))
                    androidx.compose.material3.Text(ch.name, color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** Bumped when the bottom bar's Home button is tapped: Home goes back to the top of "For You". */
object HomeReset {
    var tick by androidx.compose.runtime.mutableIntStateOf(0)
}

/** A numbered row (1 to 10) with buttons over it that choose what it shows. The buttons stay when one has nothing. */
private fun androidx.compose.foundation.lazy.LazyListScope.rankedWithButtons(
    title: String, buttons: List<String>, selected: String, onSelect: (String) -> Unit, list: List<MediaItem>, onOpen: (MediaItem) -> Unit
) {
    if (list.isEmpty() && selected == buttons.first()) return
    item(key = "ranked_$title") {
        SectionHeaderRow(title = title, actionLabel = if (list.isEmpty()) null else "All", onActionClick = {
            com.example.ui.components.BrowseCatalog.open = HomeLists.ranked(if (selected == buttons.first()) title else selected, list)
        })
        Spacer(modifier = Modifier.height(8.dp))
        MovieBoxSubFilterRow(tabs = buttons, selected = selected, onSelect = onSelect)
        Spacer(modifier = Modifier.height(10.dp))
        if (list.isEmpty()) Text("Nothing here yet", color = TextMuted, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 16.dp, vertical = 20.dp))
        else LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(list.take(10), key = { i, m -> "rb_${title}_${selected}_${m.id}_$i" }) { i, m ->
                PosterCard(item = m, rankNumber = i + 1, onClick = { onOpen(m) })
            }
        }
        Spacer(modifier = Modifier.height(18.dp))
    }
}
