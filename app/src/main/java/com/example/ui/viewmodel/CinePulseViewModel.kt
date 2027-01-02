package com.example.ui.viewmodel

import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.LocalLibraryRepository
import com.example.data.local.UpcomingReminder
import com.example.data.local.UserPreferences
import com.example.data.local.UserPreferencesRepository
import com.example.data.local.WatchHistoryItem
import com.example.data.local.WatchlistItem
import com.example.data.local.sanitizeLocalDocId
import com.example.data.model.ApiStatusInfo
import com.example.data.model.CaptionTrack
import com.example.data.model.CastMember
import com.example.data.model.CategoryChip
import com.example.data.model.ContentLanguage
import com.example.data.model.ContentSource
import com.example.data.model.FilterOptions
import com.example.data.model.HomeFeed
import com.example.data.model.MediaDetail
import com.example.data.model.MediaItem
import com.example.ui.screens.ForYou
import com.example.data.model.isMovieLike
import com.example.data.model.isSeriesLike
import com.example.data.model.kind
import com.example.data.model.MediaCategoryType
import com.example.data.model.ReelItem
import com.example.data.model.SportsMatch
import com.example.data.model.StreamOption
import com.example.data.remote.CinePulseApiClient
import com.example.data.remote.CinePulseApiException
import com.example.data.remote.MovieBoxDirectClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.async

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String, val isApiKeyMissing: Boolean = false) : UiState<Nothing>
}

data class HomeUiState(
    val selectedTab: String = "All",
    val feedState: UiState<HomeFeed> = UiState.Loading,
    val filteredItems: List<MediaItem> = emptyList(),
    val isCategoryLoading: Boolean = false,
    val categoryPage: Int = 1,
    val categoryLoadingMore: Boolean = false,
    val categoryEnd: Boolean = false,
    val updates24h: List<MediaItem> = emptyList(),
    val ranking: List<MediaItem> = emptyList(),
    /** Newest Server 2 (MovieLink) uploads; kept on its own so Home refreshes never remove it. */
    val newUploads: List<MediaItem> = emptyList(),
    /** Trending from both servers (MovieBox + the worker), mixed, for the poster carousel. */
    val trendingAll: List<MediaItem> = emptyList(),
    /** Anime trending on AniList (Anime tab row); opening one finds it on Cinedor's servers. */
    val aniTrending: List<MediaItem> = emptyList(),
    /** "Latest Bangla & Dubbed": Bangla films and series and Bangla-dubbed ones from every server, newest first. */
    val banglaLatest: List<MediaItem> = emptyList()
)

// Lists that didn't change keep the same object, so their folded copy is reused instead of
// being worked out again on every Home update.
private val foldMemo = java.util.Collections.synchronizedMap(java.util.IdentityHashMap<List<MediaItem>, List<MediaItem>>())

@Volatile private var foldTurn = 0L

private fun foldTitles(items: List<MediaItem>): List<MediaItem> {
    if (items.isEmpty()) return items
    // The settings changed, or a waiting title's time has come: worked out again.
    val turn = com.example.data.remote.Waiting.let { w -> if (w.rules.on) w.version * 1_000_000L + System.currentTimeMillis() / 60_000L % 1_000_000L else w.version * 1_000_000L }
    if (turn != foldTurn) { foldMemo.clear(); foldTurn = turn }
    foldMemo[items]?.let { return it }
    val out = com.example.data.remote.TitleVersions.collapse(items)
    synchronized(foldMemo) {
        if (foldMemo.size > 200) foldMemo.clear()
        foldMemo[items] = out
    }
    return out
}

/** The same lists with each title once (dubbed copies of one title folded into one poster). */
internal fun HomeUiState.folded(): HomeUiState {
    // Titles that have a video come first in every row; coming titles have none yet and stay as they are.
    fun first(l: List<MediaItem>) = com.example.data.remote.VideoFirst.arrange(foldTitles(l))
    val feed = (feedState as? UiState.Success)?.data
    return copy(
        feedState = if (feed == null) feedState else UiState.Success(
            feed.copy(
                banners = first(feed.banners),
                sections = feed.sections.map { it.copy(items = if (it.isUpcoming) foldTitles(it.items) else first(it.items)) },
                trendingItems = first(feed.trendingItems),
                upcomingItems = foldTitles(feed.upcomingItems)
            )
        ),
        filteredItems = foldTitles(filteredItems).let { if (selectedTab == "Upcoming") it else com.example.data.remote.VideoFirst.visible(it) },
        updates24h = first(updates24h),
        ranking = first(ranking),
        newUploads = com.example.data.remote.Waiting.firstOnes(first(newUploads)),
        trendingAll = first(trendingAll),
        aniTrending = foldTitles(aniTrending),
        banglaLatest = first(banglaLatest)
    )
}

data class ExploreUiState(
    val query: String = "",
    val suggestions: List<String> = emptyList(),
    /** Titles shown under the search bar while typing (posters), best matches of the chosen category first. */
    val liveResults: List<MediaItem> = emptyList(),
    /** Actors the search names, and the first one's newest films when the whole name was written. */
    val people: List<com.example.data.remote.Person> = emptyList(),
    val peopleFilms: List<MediaItem> = emptyList(),
    val hotSearches: List<String> = emptyList(),
    val categories: List<CategoryChip> = emptyList(),
    val filterOptions: FilterOptions = FilterOptions(),
    val selectedCategory: String = "movies",
    val selectedGenre: String = "All",
    val selectedYear: String = "All",
    val selectedPlatform: String? = null,
    val selectedCategoryChip: CategoryChip? = null,
    val activeCatalogTitle: String = "Discover Catalog",
    val itemsState: UiState<List<MediaItem>> = UiState.Loading,
    val page: Int = 1,
    val canLoadMore: Boolean = true,
    val isLoadingMore: Boolean = false
)

/** "Recently Added": every copy the servers have, newest first (the page folds the copies). */
data class RecentUiState(
    val items: List<MediaItem> = emptyList(),
    val loading: Boolean = false,
    val failed: Boolean = false,
    val ended: Boolean = false
)

data class ReelsUiState(
    val reelsState: UiState<List<ReelItem>> = UiState.Loading,
    val page: Int = 1,
    val isLoadingMore: Boolean = false
)

data class DetailUiState(
    val selectedItem: MediaItem? = null,
    val detailState: UiState<MediaDetail> = UiState.Loading,
    val isMovie: Boolean = true,
    val selectedSeason: Int = 1,
    val selectedEpisode: Int = 1,
    val streams: List<StreamOption> = emptyList(),
    val selectedStream: StreamOption? = null,
    val failedStreamUrls: Set<String> = emptySet(),
    val captions: List<CaptionTrack> = emptyList(),
    val selectedCaption: CaptionTrack? = null,
    val isStreamLoading: Boolean = false,
    val streamError: String? = null,
    val resumePositionMs: Long = 0L,
    /** Another episode was picked and isn't running yet: Next is locked and nothing is saved meanwhile. */
    val switching: EpisodeSwitch? = null
)

/** LINKS = its links are looked for, the old video stands still. STARTING = the new video is in the player. */
enum class EpisodeSwitch { LINKS, STARTING }

class CinePulseViewModel(
    private val apiClient: CinePulseApiClient,
    private val libraryRepository: LocalLibraryRepository,
    private val preferencesRepository: UserPreferencesRepository,
    private val feedCache: com.example.data.local.HomeFeedDiskCache? = null
) : ViewModel() {

    /** Which source/language/safe-mode the feed on screen belongs to. */
    private var shownFeedKey: String? = null

    /** Lists already fetched in this run, so going back to a tab or page shows it at once. */
    private val memo = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, List<MediaItem>>>()
    private fun prefsKey() = preferences.value.let { "${it.source.name}:${it.language.forServers}:${it.safeMode}" }
    private fun memoGet(key: String, maxAgeMs: Long): List<MediaItem>? =
        memo[key]?.takeIf { System.currentTimeMillis() - it.first < maxAgeMs }?.second
    private fun memoPut(key: String, list: List<MediaItem>) {
        if (list.isNotEmpty()) memo[key] = System.currentTimeMillis() to list
    }

    private val _isDualSiteActive = MutableStateFlow(apiClient.isApiKeyConfigured)
    val isDualSiteActive: StateFlow<Boolean> = _isDualSiteActive.asStateFlow()

    val preferences: StateFlow<UserPreferences> = preferencesRepository.preferencesFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, UserPreferences())

    val watchlistState: StateFlow<UiState<List<WatchlistItem>>> = libraryRepository.observeWatchlist()
        .map<List<WatchlistItem>, UiState<List<WatchlistItem>>> { UiState.Success(it) }
        .catch { error ->
            if (error is CancellationException) throw error
            Log.w(TAG, "Error observing watchlist", error)
            emit(UiState.Error(com.example.data.remote.NetworkErrors.friendly(error)))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    /** Every row as it is saved: one per dub. */
    private val savedHistory: StateFlow<UiState<List<WatchHistoryItem>>> = libraryRepository.observeHistory()
        .map<List<WatchHistoryItem>, UiState<List<WatchHistoryItem>>> { UiState.Success(it) }
        .catch { error ->
            if (error is CancellationException) throw error
            Log.w(TAG, "Error observing watch history", error)
            emit(UiState.Error(com.example.data.remote.NetworkErrors.friendly(error)))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    /** What the app shows: one entry per title, the dub that was watched last. */
    val historyState: StateFlow<UiState<List<WatchHistoryItem>>> = savedHistory
        .map { if (it is UiState.Success) UiState.Success(com.example.data.local.WatchedTitles.latest(it.data)) else it }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val remindersState: StateFlow<UiState<List<UpcomingReminder>>> = libraryRepository.observeReminders()
        .map<List<UpcomingReminder>, UiState<List<UpcomingReminder>>> { UiState.Success(it) }
        .catch { error ->
            if (error is CancellationException) throw error
            Log.w(TAG, "Error observing reminders", error)
            emit(UiState.Error(com.example.data.remote.NetworkErrors.friendly(error)))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    private val _homeState = MutableStateFlow(HomeUiState())
    // Every poster row shows one poster per title (its dubs are inside, under Dub).
    // Folding runs off the main thread so loading Home never stutters.
    /**
     * "For you" of an open title: only its own kind (see [ForYou]). What the app already holds is
     * shown at once; when that is too little, a page of that kind is fetched and added.
     */
    fun forYou(detail: MediaDetail): kotlinx.coroutines.flow.Flow<List<MediaItem>> = kotlinx.coroutines.flow.flow {
        val adult = ForYou.isAdult(detail.item)
        val held = if (adult) com.example.ui.screens.AdultSection.shown() else buildList {
            val h = _homeState.value
            (h.feedState as? UiState.Success)?.data?.let { f -> addAll(f.trendingItems); f.sections.forEach { addAll(it.items) } }
            addAll(h.trendingAll); addAll(h.ranking); addAll(h.newUploads); addAll(h.updates24h)
        }
        val first = ForYou.pick(detail, held)
        if (first.isNotEmpty()) emit(first)
        if (first.size >= ForYou.ENOUGH) return@flow
        val key = "foryou:" + (if (adult) "18" else ForYou.category(detail))
        val more = memoGet(key, 30 * 60_000L) ?: (if (adult) loadAdult(1) else {
            val p = preferences.value
            val kinds = listOf(ForYou.category(detail), if (ForYou.isSeries(detail)) "tv" else "movies").distinct()
            kinds.flatMap { k ->
                runCatching { apiClient.filterCatalog(ContentSource.MOVIELINKBD, k, "", "", 1, p.safeMode, p.language.forServers) }.getOrDefault(emptyList())
            }
        }).also { memoPut(key, it) }
        if (adult) com.example.data.local.AdultTitles.addAll(more)
        // What is on the page keeps its place; the new ones come after it.
        val on = first.map { com.example.data.remote.TitleVersions.key(it.title) }.toHashSet()
        emit((first + ForYou.pick(detail, more + held).filter { on.add(com.example.data.remote.TitleVersions.key(it.title)) }).take(ForYou.MOST))
    }.flowOn(kotlinx.coroutines.Dispatchers.Default)

    val homeState: StateFlow<HomeUiState> = kotlinx.coroutines.flow.combine(_homeState, com.example.data.remote.VideoFirst.version) { st, _ -> st.folded() }
        .flowOn(kotlinx.coroutines.Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, _homeState.value.folded())

    private val _exploreState = MutableStateFlow(ExploreUiState())
    val exploreState: StateFlow<ExploreUiState> = _exploreState.map { st ->
        val items = st.itemsState
        if (items is UiState.Success) st.copy(itemsState = UiState.Success(foldTitles(items.data))) else st
    }.stateIn(viewModelScope, SharingStarted.Eagerly, _exploreState.value)

    private val _reelsState = MutableStateFlow(ReelsUiState())
    val reelsState: StateFlow<ReelsUiState> = _reelsState.asStateFlow()

    private val _detailState = MutableStateFlow(DetailUiState())
    val detailState: StateFlow<DetailUiState> = _detailState.asStateFlow()

    private val _apiStatus = MutableStateFlow<ApiStatusInfo?>(null)
    val apiStatus: StateFlow<ApiStatusInfo?> = _apiStatus.asStateFlow()


    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    private var suggestJob: Job? = null
    private var detailJob: Job? = null
    private var streamJob: Job? = null
    private var lastSavedProgressMs: Long = -1L

    init {
        viewModelScope.launch {
            var initialized = false
            runCatching { preferencesRepository.resetSourceOnce() }
            preferencesRepository.preferencesFlow.collect { prefs ->
                apiClient.updateRuntimeApiKey(prefs.customApiKey)
                _isDualSiteActive.value = apiClient.isApiKeyConfigured
                if (!initialized) {
                    initialized = true
                    loadHome()
                    launch {
                        delay(250)
                        loadExploreMetadata()
                        loadFilteredCatalog(reset = true)
                    }
                }
            }
        }
    }

    fun consumeToast() {
        _toastMessage.value = null
    }

    fun updateCustomApiKey(key: String) {
        viewModelScope.launch {
            val cleaned = key.trim()
            preferencesRepository.setCustomApiKey(cleaned)
            apiClient.updateRuntimeApiKey(cleaned)
            val active = apiClient.isApiKeyConfigured
            _isDualSiteActive.value = active
            _toastMessage.value = if (active) {
                "Both servers are on"
            } else {
                "Using Server 1"
            }
            loadHome(forceRefresh = true)
            loadExploreMetadata()
            loadFilteredCatalog(reset = true)
            checkApiStatus()
        }
    }

    fun updateSource(source: ContentSource) {
        viewModelScope.launch {
            preferencesRepository.setSource(source)
            delay(60)
            loadHome()
            loadFilteredCatalog(reset = true)
        }
    }

    /** The app's own texts (see Lang); the lists stay as they are. */
    fun updateLanguage(language: ContentLanguage) {
        viewModelScope.launch {
            preferencesRepository.setLanguage(language)
        }
    }

    fun updateSafeMode(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setSafeMode(enabled)
            delay(60)
            loadHome()
            loadExploreMetadata()
            loadFilteredCatalog(reset = true)
        }
    }

    /** Asks now and then whether MovieBox gives videos; when that changes, pages already loaded are made again. */
    fun checkMovieBox() {
        viewModelScope.launch {
            val was = com.example.data.remote.VideoFirst.closed
            runCatching { apiClient.checkMovieBox() }
            if (was != com.example.data.remote.VideoFirst.closed) {
                memo.clear(); collectionCache.clear()
                _homeState.value.selectedTab.let { if (it in listOf("Movies", "Series", "Anime", "Dramas") && _homeState.value.categoryPage == 1) selectHomeTab(it) }
            }
        }
    }

    /** The titles of the open Home category tab, those with a video first. */
    private fun homeTabKey(m: MediaItem) = m.title.lowercase().trim() + m.year
    private val tabPage = com.example.data.remote.VideoFirst.Page(::homeTabKey)
    private fun waitsForVideo() = preferences.value.source != ContentSource.MOVIEBOX

    /** How many times Home's rows have come from the internet (the same rows again count too). */
    @Volatile private var feedLoads = 0

    fun loadHome(forceRefresh: Boolean = false) {
        if (forceRefresh) memo.clear()
        checkMovieBox()
        viewModelScope.launch {
            val prefs = preferences.value
            val feedKey = "${prefs.source.name}:${prefs.language.forServers}:${prefs.safeMode}"
            val showingSameFeed = shownFeedKey == feedKey && _homeState.value.feedState is UiState.Success
            if (!showingSameFeed) {
                // Show the copy saved on the phone instantly, then refresh it from the internet.
                val cached = feedCache?.read(feedKey)
                if (cached != null) {
                    shownFeedKey = feedKey
                    _homeState.update { it.copy(feedState = UiState.Success(cached)) }
                } else {
                    shownFeedKey = null
                    _homeState.update { it.copy(feedState = UiState.Loading) }
                }
            }
            try {
                val updatesJob = launch {
                    val updates = runCatching { apiClient.getUpdates24h(prefs.source, prefs.safeMode) }
                        .getOrDefault(emptyList())
                    _homeState.update { it.copy(updates24h = updates) }
                }
                // Trending from both servers for the carousel (one failing never blocks the other).
                launch {
                    val src = prefs.source
                    val a = async { runCatching { apiClient.getTrending(src, prefs.safeMode, prefs.language.forServers) }.getOrDefault(emptyList()) }
                    val b = async {
                        if (src == com.example.data.model.ContentSource.MOVIEBOX) emptyList()
                        else runCatching { apiClient.getTrending(com.example.data.model.ContentSource.MOVIEBOX, prefs.safeMode, prefs.language.forServers) }.getOrDefault(emptyList())
                    }
                    val x = a.await(); val y = b.await()
                    val mixed = buildList { for (i in 0 until maxOf(x.size, y.size)) { x.getOrNull(i)?.let(::add); y.getOrNull(i)?.let(::add) } }
                    if (mixed.isNotEmpty()) _homeState.update { it.copy(trendingAll = mixed) }
                }
                // Top-10 ranking list from the API (shown as its own row on Home)
                launch {
                    val ranking = runCatching { apiClient.getRanking(prefs.source, prefs.safeMode, prefs.language.forServers) }
                        .getOrDefault(emptyList())
                    if (ranking.isNotEmpty()) _homeState.update { it.copy(ranking = ranking) }
                }
                // "Latest Bangla & Dubbed" row: every server's Bangla list (never blocks the feed).
                launch {
                    memoGet("bangla:${prefsKey()}:1", 30 * 60_000L)?.let { saved ->
                        _homeState.update { it.copy(banglaLatest = saved) }
                    }
                    kotlinx.coroutines.delay(1_500L)
                    val bangla = banglaLatest(1)
                    if (bangla.isNotEmpty()) _homeState.update { it.copy(banglaLatest = bangla) }
                }
                val feed = apiClient.getHome(prefs.source, prefs.language, prefs.safeMode, forceRefresh)
                shownFeedKey = feedKey
                _homeState.update { it.copy(feedState = UiState.Success(feed)) }
                feedLoads++
                launch { feedCache?.write(feedKey, feed) }
                // Coming Soon: if the servers sent no upcoming list, fill it from TMDB (never blocks the feed).
                launch {
                    val cur = (_homeState.value.feedState as? UiState.Success)?.data
                    if (cur != null && cur.upcomingItems.isEmpty()) {
                        val up = runCatching { com.example.data.remote.TmdbUpcoming.fetch() }.getOrDefault(emptyList())
                        if (up.isNotEmpty()) {
                            val now = (_homeState.value.feedState as? UiState.Success)?.data
                            if (now != null) {
                                val withUp = now.copy(upcomingItems = up)
                                _homeState.update { it.copy(feedState = UiState.Success(withUp)) }
                                feedCache?.write(feedKey, withUp)
                            }
                        }
                    }
                }
                // "Recently Added" lives in its own list: the phone's copy of Server 2's titles shows at once,
                // the fresh list of every server takes its place, and a refresh never clears it.
                if (prefs.source != com.example.data.model.ContentSource.MOVIEBOX) launch {
                    if (_homeState.value.newUploads.isEmpty()) {
                        val saved = com.example.data.remote.Server2Client.cachedHome()
                        if (saved.isNotEmpty()) _homeState.update { it.copy(newUploads = saved.take(30)) }
                    }
                    // Every server's newest titles, newest first (the same list the "Recently Added" page goes on with).
                    startRecent(force = forceRefresh)
                    if (_recentState.value.items.isEmpty()) viewModelScope.launch { loadRecent() }.join()
                    val fresh = _recentState.value.items
                    if (fresh.isNotEmpty()) _homeState.update { it.copy(newUploads = fresh.take(45)) }
                }
                updatesJob.join()
            } catch (e: CancellationException) {
                throw e
            } catch (e: CinePulseApiException) {
                // Keep the saved copy on screen if we have one (e.g. offline).
                if (shownFeedKey != feedKey) {
                    _homeState.update {
                        it.copy(feedState = UiState.Error(com.example.data.remote.NetworkErrors.friendly(e), e.isAuthMissing))
                    }
                }
            } catch (e: Exception) {
                if (shownFeedKey != feedKey) {
                    _homeState.update {
                        it.copy(feedState = UiState.Error(com.example.data.remote.NetworkErrors.friendly(e)))
                    }
                }
            }
        }
    }

    /** The lists kept in memory are asked for again the next time. */
    fun forgetLists() = memo.clear()

    /** Pull to refresh on Home: the feed, and the open category tab with it (its posters stay meanwhile). */
    fun refreshHome() {
        loadHome(forceRefresh = true)
        val tab = _homeState.value.selectedTab
        if (tab == "All" || tab == "Live Sports") return
        if (tab == "Upcoming" || _homeState.value.filteredItems.isEmpty()) { selectHomeTab(tab); return }
        homeTabJob?.cancel()
        _homeState.update { it.copy(categoryLoadingMore = false) }
        homeTabJob = viewModelScope.launch {
            val items = fetchCategoryPage(tab, 1)
            if (items.isEmpty() || _homeState.value.selectedTab != tab) return@launch
            memoPut("tab:$tab:${prefsKey()}", items)
            val fresh = com.example.data.remote.VideoFirst.Page(::homeTabKey).apply { add(items, done = true, waitFor = waitsForVideo()) }
            val list = tabPage.renew(fresh)
            fillTab(tab) { it.copy(filteredItems = list, isCategoryLoading = false) }
        }
    }

    private var homeTabJob: Job? = null


    /** Keeps a list only when it still belongs to the open tab (a slow old tab can't fill a new one). */
    private fun fillTab(tab: String, change: (HomeUiState) -> HomeUiState) =
        _homeState.update { if (it.selectedTab == tab) change(it) else it }

    fun selectHomeTab(tab: String) {
        if (tab == "Anime" && _homeState.value.aniTrending.isEmpty()) viewModelScope.launch {
            val list = com.example.data.remote.AniList.trending().map { it.toMediaItem() }
                .filter { it.posterUrl.isNotBlank() }
            if (list.isNotEmpty()) _homeState.update { it.copy(aniTrending = list) }
        }
        homeTabJob?.cancel()
        _homeState.update { it.copy(selectedTab = tab, categoryLoadingMore = false) }
        if (tab == "All" || tab == "Live Sports") {
            _homeState.update { it.copy(filteredItems = emptyList(), isCategoryLoading = false) }
            return
        }
        val tabKey = "tab:$tab:${prefsKey()}"
        val saved = memoGet(tabKey, 60 * 60_000L)
        if (saved != null) {
            val first = if (tab == "Upcoming") saved else { tabPage.clear(); tabPage.add(saved, done = true, waitFor = waitsForVideo()) }
            _homeState.update { it.copy(filteredItems = first, isCategoryLoading = false, categoryPage = 1, categoryEnd = false) }
            if (memoGet(tabKey, 10 * 60_000L) != null) return
        }
        homeTabJob = viewModelScope.launch {
            val prefs = preferences.value
            if (saved == null) _homeState.update { it.copy(isCategoryLoading = true, filteredItems = emptyList()) }
            if (tab == "Upcoming") {
                // Coming soon: server list first, MovieBox list next, then this year's newest titles.
                val thisYear = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
                val upcoming = runCatching { apiClient.getUpcoming(prefs.source, prefs.safeMode, prefs.language.forServers) }
                    .getOrDefault(emptyList())
                    .ifEmpty {
                        runCatching { apiClient.getUpcoming(ContentSource.MOVIEBOX, prefs.safeMode, prefs.language.forServers) }
                            .getOrDefault(emptyList())
                    }
                    .ifEmpty {
                        runCatching {
                            apiClient.filterCatalog(prefs.source, "movies", "", thisYear.toString(), 1, prefs.safeMode)
                        }.getOrDefault(emptyList())
                    }
                val list = upcoming.distinctBy { it.id }
                memoPut(tabKey, list)
                if (saved == null || list.isNotEmpty()) fillTab(tab) { it.copy(filteredItems = list, isCategoryLoading = false) }
                return@launch
            }
            val items = fetchCategoryPage(tab, 1)
            memoPut(tabKey, items)
            // A quiet refresh never swaps the list once the viewer has scrolled into more pages.
            if (saved != null && (items.isEmpty() || _homeState.value.categoryPage > 1)) return@launch
            tabPage.clear()
            val first = tabPage.add(items, done = true, waitFor = waitsForVideo())
            fillTab(tab) { it.copy(filteredItems = first, isCategoryLoading = false, categoryPage = 1, categoryEnd = items.isEmpty()) }
        }
    }

    /** "All Servers" brings Server 3's titles in too (folded with the other servers' copies of the same title). */
    private fun s3OnAll(): Boolean =
        preferences.value.source == ContentSource.ALL && com.example.data.remote.Server3Client.enabled

    /** "All Servers" brings Server 4's titles in too. */
    private fun s4OnAll(): Boolean =
        preferences.value.source == ContentSource.ALL && com.example.data.remote.Server4Client.enabled

    /** "All Servers" brings Server 5's titles in too. */
    private fun s5OnAll(): Boolean =
        preferences.value.source == ContentSource.ALL && com.example.data.remote.Server5Client.enabled

    /** "All Servers" brings Server 6's titles in too. */
    private fun s6OnAll(): Boolean = preferences.value.source == ContentSource.ALL && com.example.data.remote.Server6Client.enabled

    /** "All Servers" brings Server 7's titles in too. */
    private fun s7OnAll(): Boolean = preferences.value.source == ContentSource.ALL && com.example.data.remote.Server7Client.enabled

    /** Servers 6 and 7's own list of a kind, on "All Servers". */
    private suspend fun moreOf(category: String, page: Int): List<MediaItem> = kotlinx.coroutines.coroutineScope {
        val lists = listOf<Pair<Boolean, suspend () -> List<MediaItem>>>(
            s6OnAll() to { com.example.data.remote.Server6Client.catalog(category, page) }, s7OnAll() to { com.example.data.remote.Server7Client.catalog(category, page) }
        ).map { (on, load) -> async { if (on) kotlinx.coroutines.withTimeoutOrNull(15_000L) { runCatching { load() }.getOrNull() }.orEmpty() else emptyList() } }
        mixLists(*lists.map { it.await() }.toTypedArray())
    }

    // ---------------------------------------------------------------- Recently Added

    private val _recentState = MutableStateFlow(RecentUiState())
    val recentState: StateFlow<RecentUiState> = _recentState.asStateFlow()
    private var recentFeed: com.example.data.remote.RecentFeed? = null
    private var recentAt = 0L
    private var recentFor = ""
    private val recentLock = kotlinx.coroutines.sync.Mutex()

    private fun newRecentFeed(): com.example.data.remote.RecentFeed {
        val prefs = preferences.value
        fun ok(l: List<MediaItem>) = l.filter { !com.example.data.remote.CinePulseJsonParser.isAdult(it) && "Adult" !in it.genres }
        val lines = ArrayList<com.example.data.remote.RecentFeed.Source>()
        fun line(on: Boolean, name: String, newestFirst: Boolean, load: suspend (Int) -> List<MediaItem>) {
            if (on) lines += com.example.data.remote.RecentFeed.Source(name, newestFirst) { p -> ok(load(p)) }
        }
        line(serverOn(ContentSource.MOVIELINKBD) && com.example.data.remote.Server2Client.enabled, "s2", true) { com.example.data.remote.Server2Client.list(it) }
        line(serverOn(ContentSource.BDHD) && com.example.data.remote.Server4Client.enabled, "s4", true) { com.example.data.remote.Server4Client.home(it) }
        line(serverOn(ContentSource.FILMSOO) && com.example.data.remote.Server6Client.enabled, "s6", true) { com.example.data.remote.Server6Client.home(it) }
        line(serverOn(ContentSource.FMXBD) && com.example.data.remote.Server7Client.enabled, "s7", false) { com.example.data.remote.Server7Client.home(it) }
        line(serverOn(ContentSource.RTALLY) && com.example.data.remote.Server5Client.enabled, "s5", false) { com.example.data.remote.Server5Client.home(it) }
        line(serverOn(ContentSource.MOVIENEST) && com.example.data.remote.Server3Client.enabled, "s3", false) { com.example.data.remote.Server3Client.home(it) }
        // API servers added in the Admin app that have a list of new titles.
        if (prefs.source == ContentSource.ALL) com.example.data.remote.ApiServers.all.filter { it.works && it.news.isNotBlank() }.forEach { s ->
            line(true, "api${s.n}", true) { p -> if (p == 1) com.example.data.remote.ApiServers.newest(s) else emptyList() }
        }
        for (c in listOf("movies", "tv")) line(serverOn(ContentSource.MOVIEBOX), "s1$c", false) {
            apiClient.filterCatalog(ContentSource.MOVIEBOX, c, "", "", it, prefs.safeMode, prefs.language.forServers)
        }
        return com.example.data.remote.RecentFeed(lines)
    }

    /** A new list when there is none yet, the server choice changed, or [force]. */
    private fun startRecent(force: Boolean) {
        // Which servers are on may only be known a moment after the app starts.
        val key = prefsKey() + "|" + listOf(com.example.data.remote.Server2Client.enabled, com.example.data.remote.Server3Client.enabled, com.example.data.remote.Server4Client.enabled, com.example.data.remote.Server5Client.enabled, com.example.data.remote.Server6Client.enabled, com.example.data.remote.Server7Client.enabled)
        val old = System.currentTimeMillis() - recentAt > 15 * 60_000L
        if (!force && recentFeed != null && recentFor == key && !old) return
        recentFeed = null
        recentAt = System.currentTimeMillis(); recentFor = key
        _recentState.value = RecentUiState(loading = true)
        recentFeed = newRecentFeed()
    }

    fun openRecent() {
        startRecent(force = false)
        if (_recentState.value.items.isEmpty()) viewModelScope.launch { loadRecent() }
    }

    fun refreshRecent() { startRecent(force = true); viewModelScope.launch { loadRecent() } }

    fun loadMoreRecent() { viewModelScope.launch { loadRecent() } }

    /** The next piece. Asked twice at once, the servers are read once and both get the answer. */
    private suspend fun loadRecent() {
        val feed = recentFeed ?: return
        val before = _recentState.value.items.size
        recentLock.withLock {
            if (recentFeed !== feed || _recentState.value.items.size != before) return
            _recentState.update { it.copy(loading = true, failed = false) }
            val got = feed.next()
            if (recentFeed !== feed) return
            val all = _recentState.value.items + got
            _recentState.value = RecentUiState(items = all, loading = false, failed = all.isEmpty(), ended = feed.ended || got.isEmpty())
        }
    }

    // ---------------------------------------------------------------- Actors

    /** The films of an actor (or, when TMDB doesn't know the name, what the server lists for them). */
    suspend fun actorPage(member: CastMember): com.example.data.remote.PersonPage {
        val person = com.example.data.remote.TmdbPeople.find(member)
        if (person != null) return com.example.data.remote.TmdbPeople.page(person.id)
        val d = apiClient.getStaffDetail(member, preferences.value.safeMode)
        return com.example.data.remote.PersonPage(
            com.example.data.remote.Person(0, d.member.name.ifBlank { member.name }, d.member.avatarUrl.ifBlank { member.avatarUrl }),
            d.works.sortedByDescending { it.releaseDate.takeIf { r -> r.length >= 10 } ?: it.year.take(4) }
        )
    }

    /** An actor's film on Cinedor's servers, or null when none of them has it. */
    suspend fun findFilm(film: MediaItem): MediaItem? {
        val prefs = preferences.value
        val name = film.title.substringBefore(':').trim().takeIf { it.length >= 4 }
        val asks = listOfNotNull(film.title, name, film.description.takeIf { it.isNotBlank() }).distinctBy { normTitle(it) }
        for (q in asks) {
            val found = runCatching { apiClient.search(q, 1, prefs.source, prefs.safeMode, prefs.language.forServers) }
                .onFailure { if (it is CancellationException) throw it }.getOrDefault(emptyList())
            com.example.data.remote.TmdbPeople.match(film, found)?.let { return it }
        }
        return null
    }

    private var peopleJob: Job? = null

    /** The actor a search names, with their newest films when the whole name was written. */
    private fun lookForPeople(q: String, wait: Long) {
        peopleJob?.cancel()
        if (q.length < 3) { _exploreState.update { it.copy(people = emptyList(), peopleFilms = emptyList()) }; return }
        peopleJob = viewModelScope.launch {
            delay(wait)
            val people = try { com.example.data.remote.TmdbPeople.search(q) } catch (e: CancellationException) { throw e } catch (e: Exception) { emptyList() }
            if (_exploreState.value.query.trim() != q) return@launch
            _exploreState.update { it.copy(people = people, peopleFilms = if (people.firstOrNull()?.id == it.people.firstOrNull()?.id) it.peopleFilms else emptyList()) }
            val first = people.firstOrNull()?.takeIf { it.exact } ?: return@launch
            val films = try { com.example.data.remote.TmdbPeople.page(first.id).films } catch (e: CancellationException) { throw e } catch (e: Exception) { emptyList() }
            if (_exploreState.value.query.trim() == q) _exploreState.update { it.copy(peopleFilms = films.take(9)) }
        }
    }

    /** Several servers' lists taken in turn (1st of each, 2nd of each…), each copy once. */
    private fun mixLists(vararg lists: List<MediaItem>): List<MediaItem> = buildList {
        val n = lists.maxOfOrNull { it.size } ?: 0
        for (i in 0 until n) lists.forEach { l -> l.getOrNull(i)?.let { add(it) } }
    }.distinctBy { "${it.source.lowercase()}:${it.id}" }

    /** One page of a Home category tab (Movies, Series, Anime, Dramas). */
    private suspend fun fetchCategoryPage(tab: String, page: Int): List<MediaItem> {
        val prefs = preferences.value
        val catParam = when (tab) {
            "Movies" -> "movies"
            "Series" -> "tv"
            "Anime" -> "anime"
            "Dramas" -> "drama"
            else -> "movies"
        }
        return if (tab == "Anime") {
            // The worker's anime list mixes in music videos and other clips, so use MovieBox's real
            // anime channel and keep only animated titles.
            // MovieLinkBD's anime is fetched at the same time and added after MovieBox's.
            kotlinx.coroutines.coroutineScope {
                val directJob = async {
                    runCatching { apiClient.filterCatalog(ContentSource.MOVIEBOX, "anime", "", "", page, prefs.safeMode) }
                        .getOrDefault(emptyList())
                }
                val mlbdJob = async {
                    if (prefs.source == ContentSource.MOVIEBOX) emptyList<MediaItem>()
                    else runCatching { apiClient.filterCatalog(ContentSource.MOVIELINKBD, "anime", "", "", page, prefs.safeMode) }
                        .getOrDefault(emptyList())
                }
                // Server 3's own anime list is anime already.
                val s3Job = async {
                    if (s3OnAll()) runCatching { com.example.data.remote.Server3Client.catalog("anime", page) }.getOrDefault(emptyList())
                    else emptyList()
                }
                val moreJob = async { moreOf("anime", page) }
                val direct = directJob.await()
                val mlbd = mlbdJob.await().filter { it.source.equals("movielinkbd", ignoreCase = true) && looksLikeAnime(it) } + s3Job.await() + moreJob.await().filter { it.kind == com.example.data.model.ContentKind.ANIME }
                val pool = direct.ifEmpty {
                    runCatching { apiClient.filterCatalog(prefs.source, "anime", "", "", page, prefs.safeMode) }
                        .getOrDefault(emptyList())
                }
                (pool.filter { looksLikeAnime(it) } + mlbd).distinctBy { "${it.source}:${it.id}" }
            }
        } else {
            kotlinx.coroutines.coroutineScope {
                val mainJob = async {
                    runCatching {
                        apiClient.filterCatalog(
                            source = prefs.source,
                            category = catParam,
                            genre = "",
                            year = "",
                            page = page,
                            safeMode = prefs.safeMode
                        )
                    }.getOrDefault(emptyList())
                }
                // "All" also pages through every Server 2 title of this kind.
                val s2Job = async {
                    if (prefs.source == ContentSource.ALL && com.example.data.remote.Server2Client.enabled) {
                        runCatching { apiClient.filterCatalog(ContentSource.MOVIELINKBD, catParam, "", "", page, prefs.safeMode) }
                            .getOrDefault(emptyList())
                            .filter { it.source.equals("movielinkbd", ignoreCase = true) }
                    } else emptyList()
                }
                // ... and Server 3's list of the same kind.
                val s3Job = async {
                    if (s3OnAll()) runCatching { com.example.data.remote.Server3Client.catalog(catParam, page) }.getOrDefault(emptyList())
                    else emptyList()
                }
                // ... and Server 4's (it has movies and web series only).
                val s4Job = async {
                    if (s4OnAll() && tab in listOf("Movies", "Series")) runCatching { com.example.data.remote.Server4Client.catalog(catParam, page) }.getOrDefault(emptyList())
                    else emptyList()
                }
                // ... and Server 5's (movies, web series, anime and Korean dramas).
                val s5Job = async {
                    if (s5OnAll()) runCatching { com.example.data.remote.Server5Client.catalog(catParam, page) }.getOrDefault(emptyList())
                    else emptyList()
                }
                // ... and Server 6's.
                val s6Job = async {
                    if (s6OnAll()) runCatching { com.example.data.remote.Server6Client.catalog(catParam, page) }.getOrDefault(emptyList())
                    else emptyList()
                }
                // ... and Server 7's.
                val s7Job = async {
                    if (s7OnAll()) runCatching { com.example.data.remote.Server7Client.catalog(catParam, page) }.getOrDefault(emptyList())
                    else emptyList()
                }
                // Each tab keeps only its own kind: no movies under Series, no series under Movies.
                val keep: (MediaItem) -> Boolean = when (tab) {
                    "Movies" -> { it -> it.kind == com.example.data.model.ContentKind.MOVIE && !it.isSeriesLike }
                    "Series" -> { it -> it.isSeriesLike && it.kind != com.example.data.model.ContentKind.ANIME }
                    "Dramas" -> { it -> it.isSeriesLike && it.kind != com.example.data.model.ContentKind.ANIME }
                    else -> { _ -> true }
                }
                val main = mainJob.await().filter(keep)
                val extra = s2Job.await().filter(keep)
                val third = s3Job.await().filter(keep)
                val fourth = s4Job.await().filter(keep)
                val fifth = s5Job.await().filter(keep)
                mixLists(main, extra, third, fourth, fifth, s6Job.await().filter(keep), s7Job.await().filter(keep))
            }
        }
    }

    /** Endless scrolling for the Home category tabs: loads the next page and adds new titles. */
    fun loadMoreCategory() {
        val st = _homeState.value
        if (st.categoryLoadingMore || st.categoryEnd || st.isCategoryLoading) return
        val tab = st.selectedTab
        if (tab !in listOf("Movies", "Series", "Anime", "Dramas")) return
        _homeState.update { it.copy(categoryLoadingMore = true) }
        homeTabJob = viewModelScope.launch {
            val next = st.categoryPage + 1
            val more = fetchCategoryPage(tab, next)
            val merged = if (_homeState.value.selectedTab == tab) tabPage.add(more, done = true, waitFor = waitsForVideo()) else emptyList()
            _homeState.update { cur ->
                if (cur.selectedTab != tab) cur.copy(categoryLoadingMore = false)
                else {
                    cur.copy(
                        filteredItems = merged,
                        categoryPage = next,
                        categoryLoadingMore = false,
                        categoryEnd = merged.size <= cur.filteredItems.size
                    )
                }
            }
        }
    }

    private fun isJunkTitle(title: String): Boolean {
        val t = title.lowercase()
        return listOf("song", "full video", "remix", "jukebox", "lyrics", "audio", "| ", "massage", "desi ", "hot ", "romance video", "mashup").any { it in t }
    }

    private fun looksLikeAnime(item: MediaItem): Boolean {
        val t = item.title.lowercase()
        if (isJunkTitle(item.title)) return false
        val gl = item.genres.joinToString(" ").lowercase()
        if ("music" in gl || "bollywood" in gl) return false
        val g = item.genres.joinToString(" ").lowercase()
        // Japanese films/series that aren't animated are NOT anime (shared rule in :core).
        return item.kind == com.example.data.model.ContentKind.ANIME || "anime" in t || ("anim" in g && item.country.contains("japan", true))
    }

    fun loadExploreMetadata() {
        viewModelScope.launch {
            val prefs = preferences.value
            val hot = runCatching { apiClient.getHotSearch(prefs.safeMode, prefs.language.forServers) }.getOrDefault(emptyList())
            val cats = runCatching { apiClient.getCategories(prefs.safeMode) }.getOrDefault(emptyList())
            val filterOpts = runCatching { apiClient.getFilterOptions(prefs.safeMode, prefs.language.forServers) }.getOrDefault(FilterOptions())
            _exploreState.update {
                it.copy(
                    hotSearches = hot,
                    categories = cats,
                    filterOptions = filterOpts
                )
            }
        }
    }

    /**
     * Category pages by language or country (MovieBox-style): asks the catalog for that country,
     * searches the language name, and keeps only matching titles.
     */
    suspend fun browse(kind: String, value: String, type: String, page: Int): List<MediaItem> {
        val key = "browse:$kind:$value:$type:$page:${prefsKey()}"
        memoGet(key, 15 * 60_000L)?.let { return it }
        return browseFresh(kind, value, type, page).also { memoPut(key, it) }
    }

    private suspend fun browseFresh(kind: String, value: String, type: String, page: Int): List<MediaItem> = kotlinx.coroutines.supervisorScope {
        val prefs = preferences.value
        val cats = when (type) { "Movies" -> listOf("movies"); "Series" -> listOf("tv"); else -> listOf("movies", "tv") }
        val info = com.example.ui.components.BrowseCatalog.find(kind, value)
        val filterJobs = cats.flatMap { c ->
            listOf(page * 2 - 1, page * 2).map { p ->
                async {
                    runCatching {
                        apiClient.filterCatalog(ContentSource.MOVIEBOX, c, "", "", p, prefs.safeMode, prefs.language.forServers, info?.country.orEmpty())
                    }.getOrDefault(emptyList())
                }
            }
        }
        val searchJobs = (info?.keywords ?: listOf(value)).map { k ->
            async { runCatching { apiClient.search(k, page, prefs.source, prefs.safeMode, prefs.language.forServers) }.getOrDefault(emptyList()) }
        }
        // MovieLinkBD has no country filter, so its catalog and its own search are asked separately
        // and the same language/country matching below keeps only the right titles.
        val mlbdJobs = if (prefs.source == ContentSource.MOVIEBOX) emptyList<kotlinx.coroutines.Deferred<List<MediaItem>>>() else {
            cats.map { c ->
                async {
                    runCatching { apiClient.filterCatalog(ContentSource.MOVIELINKBD, c, "", "", page, prefs.safeMode, prefs.language.forServers) }
                        .getOrDefault(emptyList())
                        .filter { it.source.equals("movielinkbd", ignoreCase = true) }
                }
            } + (info?.keywords ?: listOf(value)).map { k ->
                async { runCatching { apiClient.search(k, page, ContentSource.MOVIELINKBD, prefs.safeMode, prefs.language.forServers) }.getOrDefault(emptyList()) }
            }
        }
        // Bangla: every server's Bangla list (original and dubbed) comes first.
        val banglaJob = async {
            if (kind == "language" && value == "bangla" || kind == "country" && value == "bangladesh") {
                runCatching { banglaLatest(page) }.getOrDefault(emptyList()).filter { item ->
                    when (type) { "Movies" -> item.isMovieLike; "Series" -> item.isSeriesLike; else -> true }
                }
            } else emptyList()
        }
        // Other languages: Cinedor 3, 4 and 5's own lists of that language.
        val ownJobs = serverLists(if (kind == "country") countryLang(value) else value, page).map { (on, block) ->
            async { if (!on) emptyList() else kotlinx.coroutines.withTimeoutOrNull(15_000L) { runCatching { block() }.getOrNull() }.orEmpty() }
        }
        // Titles already loaded on Home are sorted in automatically too.
        val homeFeed = (_homeState.value.feedState as? UiState.Success)?.data
        val loaded = if (page == 1 && homeFeed != null)
            homeFeed.banners + homeFeed.trendingItems + homeFeed.sections.flatMap { it.items } + _homeState.value.updates24h + _homeState.value.ranking
        else emptyList()
        val pool = loaded + (filterJobs + searchJobs + mlbdJobs).flatMap { it.await() }
        val matched = pool.filter { item -> info?.matches(item) ?: true }
            .filter { item ->
                when (type) {
                    "Movies" -> item.isMovieLike
                    "Series" -> item.isSeriesLike
                    else -> true
                }
            }
        val own = ownJobs.flatMap { it.await() }
            .filter { item -> value !in setOf("tamil", "telugu") || info?.matches(item) ?: true }
            .filter { item ->
                when (type) { "Movies" -> item.isMovieLike; "Series" -> item.isSeriesLike; else -> true }
            }
        val bangla = banglaJob.await()
        bangla + (own + matched).distinctBy { it.title.lowercase().trim() }
            .sortedByDescending { it.year.take(4).toIntOrNull() ?: 0 }
    }

    /** The titles a row of Home holds now (after a refresh they can be other ones than when its page opened). */
    private fun rowNow(t: com.example.ui.components.BrowseTarget): List<MediaItem> {
        val home = _homeState.value
        val feed = (home.feedState as? UiState.Success)?.data ?: return t.seed
        val pool = (feed.trendingItems + feed.sections.flatMap { it.items }).distinctBy { it.id }
        val lists = com.example.ui.screens.HomeLists
        return when {
            t.kind == "all" -> com.example.data.remote.VideoFirst.arrange(pool)
            t.kind == "genre" -> lists.genres(com.example.data.remote.VideoFirst.arrange(pool) + home.updates24h).firstOrNull { it.first == t.value }?.second.orEmpty()
            t.value == lists.TRENDING -> home.updates24h
            t.value == lists.TOP10 -> emptyList()   // ranked on Home itself: stays as it was opened
            else -> feed.sections.firstOrNull { it.id == t.value }?.items.orEmpty()
        }.ifEmpty { t.seed }
    }

    /** Pull to refresh on a row's page: Home's rows are asked for again, and this waits for them. */
    suspend fun refreshRows(shelf: Boolean = false) {
        if (shelf) {
            refreshCollection()
            kotlinx.coroutines.withTimeoutOrNull(REFRESH_MS + 1_000L) { while (_collectionRefreshing.value) delay(150) }
            return
        }
        val before = feedLoads
        loadHome(forceRefresh = true)
        kotlinx.coroutines.withTimeoutOrNull(9_000L) { while (feedLoads == before) delay(150) }
    }

    /** "See all" of a row on Home: the row's own titles first, then the servers' list of the same name. */
    suspend fun browseRow(t: com.example.ui.components.BrowseTarget, type: String, page: Int): List<MediaItem> {
        fun List<MediaItem>.ofType() = filter { when (type) { "Movies" -> it.isMovieLike; "Series" -> it.isSeriesLike; else -> true } }
        val own = if (page == 1) rowNow(t).ofType() else emptyList()
        if (t.kind == "shelf") return shelfMore(t, page).ofType()
        if (t.more.isEmpty()) return own
        if (t.more.startsWith("language:")) return own + browse("language", t.more.substringAfter(':'), type, page)
        val key = "row:${t.kind}:${t.more}:$type:$page:${prefsKey()}"
        val more = memoGet(key, 15 * 60_000L) ?: rowMore(t, type, page).ofType().also { memoPut(key, it) }
        return own + more
    }

    /** A row of the K-Drama, C-Drama or Anime page: what that page has now; further on, the page itself gets more titles. */
    private suspend fun shelfMore(t: com.example.ui.components.BrowseTarget, page: Int): List<MediaItem> {
        fun now() = com.example.ui.screens.HomeLists.shelfItems(t.value, (_exploreState.value.itemsState as? UiState.Success)?.data.orEmpty()).ifEmpty { t.seed }
        val before = now()
        if (page == 1) return before
        // A row of one genre can stay the same after a load, so it is asked for once more.
        repeat(2) {
            loadMoreCollection()
            kotlinx.coroutines.withTimeoutOrNull(20_000L) { while (_collectionLoadingMore.value) delay(150) }
            now().let { if (it.size > before.size) return it }
        }
        return before
    }

    private suspend fun rowMore(t: com.example.ui.components.BrowseTarget, type: String, page: Int): List<MediaItem> = kotlinx.coroutines.supervisorScope {
        val prefs = preferences.value
        val kinds = when (type) { "Movies" -> listOf("movies"); "Series" -> listOf("tv"); else -> listOf("movies", "tv") }
        fun job(on: Boolean, block: suspend () -> List<MediaItem>) = async {
            if (!on) emptyList() else kotlinx.coroutines.withTimeoutOrNull(15_000L) { runCatching { block() }.getOrNull() }.orEmpty()
        }
        fun movieBox(cat: String, genre: String = "") = job(serverOn(ContentSource.MOVIEBOX)) { apiClient.filterCatalog(ContentSource.MOVIEBOX, cat, genre, "", page, prefs.safeMode, prefs.language.forServers) }
        fun two(cat: String) = job(serverOn(ContentSource.MOVIELINKBD) && com.example.data.remote.Server2Client.enabled) { com.example.data.remote.Server2Client.catalog(cat, page) }
        fun three(cat: String) = job(serverOn(ContentSource.MOVIENEST) && com.example.data.remote.Server3Client.enabled) { com.example.data.remote.Server3Client.catalog(cat, page) }
        fun four(cat: String) = job(serverOn(ContentSource.BDHD) && com.example.data.remote.Server4Client.enabled) { com.example.data.remote.Server4Client.catalog(cat, page) }
        fun five(cat: String) = job(serverOn(ContentSource.RTALLY) && com.example.data.remote.Server5Client.enabled) { com.example.data.remote.Server5Client.catalog(cat, page) }
        fun six(cat: String) = job(serverOn(ContentSource.FILMSOO) && com.example.data.remote.Server6Client.enabled) { com.example.data.remote.Server6Client.catalog(cat, page) }
        fun seven(cat: String) = job(serverOn(ContentSource.FMXBD) && com.example.data.remote.Server7Client.enabled) { com.example.data.remote.Server7Client.catalog(cat, page) }
        val genre = t.more.substringAfter("genre:", "")
        val jobs = when {
            // Only Cinedor 1 and 5 say the genre of the titles in their lists.
            genre.isNotEmpty() -> kinds.map { movieBox(it, genre) } + kinds.map { five(it) }
            t.more == "all" -> kinds.flatMap { listOf(two(it), three(it), four(it), five(it), six(it), seven(it), movieBox(it)) }
            t.more in setOf("movies", "tv") -> listOf(two(t.more), three(t.more), four(t.more), five(t.more), six(t.more), seven(t.more), movieBox(t.more))
            t.more == "anime" -> listOf(two("anime"), three("anime"), five("anime"), six("anime"), seven("anime"), movieBox("anime"))
            else -> listOf(three(t.more), four(t.more), five(t.more), six(t.more), seven(t.more))
        }
        val lists = jobs.map { it.await() }
        val mixed = mixLists(*lists.toTypedArray())
            .filter { !com.example.data.remote.CinePulseJsonParser.isAdult(it) && "Adult" !in it.genres }
            .filter { genre.isEmpty() || it.genres.any { g -> g.trim().equals(genre, true) } }
        com.example.data.remote.VideoFirst.arrange(mixed)
    }

    private fun countryLang(country: String) = when (country) {
        "india" -> "hindi"; "usa", "uk" -> "english"; "korea" -> "korean"; "china" -> "chinese"; "japan" -> "japanese"; "turkey" -> "turkish"; "thailand" -> "thai"; else -> ""
    }

    /** Cinedor 3 to 7's own list of a language (each server names its lists its own way). */
    private fun serverLists(lang: String, page: Int): List<Pair<Boolean, suspend () -> List<MediaItem>>> {
        val s3 = serverOn(ContentSource.MOVIENEST) && com.example.data.remote.Server3Client.enabled
        val s4 = serverOn(ContentSource.BDHD) && com.example.data.remote.Server4Client.enabled
        val s5 = serverOn(ContentSource.RTALLY) && com.example.data.remote.Server5Client.enabled
        fun s3(c: String) = s3 to suspend { com.example.data.remote.Server3Client.catalog(c, page) }
        fun s4(c: String) = s4 to suspend { com.example.data.remote.Server4Client.catalog(c, page) }
        fun s5(c: String) = s5 to suspend { com.example.data.remote.Server5Client.catalog(c, page) }
        val on6 = serverOn(ContentSource.FILMSOO) && com.example.data.remote.Server6Client.enabled
        fun s6(c: String) = on6 to suspend { com.example.data.remote.Server6Client.catalog(c, page) }
        val on7 = serverOn(ContentSource.FMXBD) && com.example.data.remote.Server7Client.enabled
        fun s7(c: String) = on7 to suspend { com.example.data.remote.Server7Client.catalog(c, page) }
        return when (lang) {
            "hindi" -> listOf(s3("bollywood"), s4("hindi"), s5("hindi"), s6("hindi"), s7("hindi"))
            "english" -> listOf(s4("english"), s5("english"), s6("english"), s7("english"))
            "korean" -> listOf(s3("korean"), s5("korean"), s6("korean"), s7("korean"))
            "tamil", "telugu" -> listOf(s3("south"), s4("south"), s5("south"), s6(lang), s7(lang))
            "chinese", "japanese", "turkish", "spanish", "thai" -> listOf(s6(lang), s7(lang))
            else -> emptyList()
        }
    }

    /** True when the chosen server (or "All Servers") includes this one. */
    private fun serverOn(s: ContentSource): Boolean = preferences.value.source.let { it == ContentSource.ALL || it == s }

    /**
     * "Latest Bangla & Dubbed": Bangla originals and Bangla-dubbed films and series from every
     * server — each server's own Bangla list, Cinedor 1's Bangladeshi titles and Cinedor 2's
     * Bangla / Bengali dubbed uploads — with no 18+ titles, one poster per title, newest first.
     */
    suspend fun banglaLatest(page: Int): List<MediaItem> {
        val key = "bangla:${prefsKey()}:$page"
        memoGet(key, 15 * 60_000L)?.let { return it }
        return banglaLatestFresh(page).also { memoPut(key, it) }
    }

    private suspend fun banglaLatestFresh(page: Int): List<MediaItem> = kotlinx.coroutines.supervisorScope {
        val prefs = preferences.value
        fun job(on: Boolean, block: suspend () -> List<MediaItem>) = async {
            if (!on) emptyList() else kotlinx.coroutines.withTimeoutOrNull(15_000L) { runCatching { block() }.getOrNull() }.orEmpty()
        }
        val s3 = job(serverOn(ContentSource.MOVIENEST) && com.example.data.remote.Server3Client.enabled) { com.example.data.remote.Server3Client.catalog("bangla", page) }
        val s4 = job(serverOn(ContentSource.BDHD) && com.example.data.remote.Server4Client.enabled) { com.example.data.remote.Server4Client.catalog("bangla", page) }
        val s5 = job(serverOn(ContentSource.RTALLY) && com.example.data.remote.Server5Client.enabled) { com.example.data.remote.Server5Client.catalog("bangla", page) }
        val s6 = job(serverOn(ContentSource.FILMSOO) && com.example.data.remote.Server6Client.enabled) { com.example.data.remote.Server6Client.catalog("bangla", page) }
        val s7 = job(serverOn(ContentSource.FMXBD) && com.example.data.remote.Server7Client.enabled) { com.example.data.remote.Server7Client.catalog("bangla", page) }
        val mb = listOf("movies", "tv").map { c ->
            job(serverOn(ContentSource.MOVIEBOX)) { apiClient.filterCatalog(ContentSource.MOVIEBOX, c, "", "", page, prefs.safeMode, prefs.language.forServers, "Bangladesh") }
        }
        // Cinedor 2 has no Bangla list: its search finds the dubbed uploads (one page only).
        val s2 = listOf("bangla dubbed", "bengali dubbed", "bangla").map { q ->
            job(page == 1 && serverOn(ContentSource.MOVIELINKBD) && com.example.data.remote.Server2Client.enabled) { com.example.data.remote.Server2Client.search(q) }
        }
        // A server's Bangla list: Bangla or original audio (a Hindi copy listed there is left out).
        fun ownList(l: List<MediaItem>) = l.filter { com.example.data.remote.TitleVersions.languageOf(it) in setOf("Bangla", "Original") }
        // Search hits: only titles that really are Bangla (original or dubbed).
        fun hits(l: List<MediaItem>) = l.filter { com.example.ui.components.BrowseCatalog.languageOf(it) == "bangla" }
        val mixed = mixLists(
            ownList(s4.await()), ownList(s5.await()), ownList(s3.await()), ownList(s6.await()), ownList(s7.await()),
            ownList(mb[0].await()), hits(s2.flatMap { it.await() }), ownList(mb[1].await())
        ).filter { !com.example.data.remote.CinePulseJsonParser.isAdult(it) && "Adult" !in it.genres }
        // Newest year first; the servers' own order (newest uploads) is kept inside a year.
        com.example.data.remote.TitleVersions.collapse(mixed)
            .sortedByDescending { it.year.take(4).toIntOrNull() ?: 0 }
    }

    /** Plain catalog search used by Cinedor Ai to turn suggested titles into real posters. */
    suspend fun searchTitles(query: String): List<MediaItem> {
        val prefs = preferences.value
        return runCatching { apiClient.search(query, 1, prefs.source, prefs.safeMode, prefs.language.forServers) }
            .getOrDefault(emptyList())
    }

    /** Builds the exact title from a cinedor://item link sent by the admin (notification or popup). */
    fun itemFromLink(link: String): MediaItem? {
        if (!link.startsWith("cinedor://item")) return null
        val uri = runCatching { android.net.Uri.parse(link) }.getOrNull() ?: return null
        val id = uri.getQueryParameter("id").orEmpty()
        val title = uri.getQueryParameter("t").orEmpty()
        if (id.isBlank() || title.isBlank()) return null
        return MediaItem(
            id = id,
            title = title,
            posterUrl = uri.getQueryParameter("p").orEmpty(),
            backdropUrl = uri.getQueryParameter("p").orEmpty(),
            mediaType = MediaCategoryType.fromRaw(uri.getQueryParameter("type")),
            source = uri.getQueryParameter("src").orEmpty().ifBlank { "moviebox" },
            detailPath = uri.getQueryParameter("path").orEmpty()
        )
    }

    /** Finds the title a notification points to, so tapping it opens that movie/series page directly. */
    suspend fun findForPush(query: String): MediaItem? {
        itemFromLink(query.trim())?.let { return it }
        val q = query.trim().let { l ->
            if (l.startsWith("cinedor://")) runCatching { android.net.Uri.parse(l).getQueryParameter("t") }.getOrNull().orEmpty() else l
        }
        if (q.isBlank()) return null
        val prefs = preferences.value
        val clean = q.replace(Regex("\\s*\\(\\d{4}\\)\\s*$"), "").trim()
        val results = runCatching { apiClient.search(clean, 1, prefs.source, prefs.safeMode, prefs.language.forServers) }
            .getOrDefault(emptyList())
        if (results.isEmpty()) return null
        fun norm(t: String) = t.lowercase().replace(Regex("[^a-z0-9]"), "")
        val target = norm(clean)
        return results.firstOrNull { norm(it.title) == target }
            ?: results.firstOrNull { norm(it.title).startsWith(target) || target.startsWith(norm(it.title)) }
            ?: results.first()
    }

    // Live search: answers already seen are kept, so typing / deleting letters shows them at once.
    private val liveCache = object : LinkedHashMap<String, List<MediaItem>>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<MediaItem>>?) = size > 60
    }

    private fun normTitle(t: String) = t.lowercase().replace(Regex("[^\\p{L}\\p{N}]"), "")

    /** Every title the app already has on the phone (Home rows, the catalog, collections). */
    private fun localTitles(): List<MediaItem> {
        val out = ArrayList<MediaItem>(600)
        (_homeState.value.feedState as? UiState.Success)?.data?.let { f ->
            out += f.banners; out += f.trendingItems; out += f.upcomingItems
            f.sections.forEach { out += it.items }
        }
        (_exploreState.value.itemsState as? UiState.Success)?.data?.let { out += it }
        collectionCache.values.forEach { out += it }
        return out
    }

    /** Best matches first: the chosen category, then titles that start with what was typed, then newer ones. */
    private fun rankLive(items: List<MediaItem>, q: String, category: String): List<MediaItem> {
        val nq = normTitle(q)
        if (nq.isEmpty()) return emptyList()
        fun inCategory(m: MediaItem) = when (category) {
            "movies" -> m.mediaType == MediaCategoryType.MOVIE
            "tv" -> m.mediaType == MediaCategoryType.SERIES || m.mediaType == MediaCategoryType.DRAMA
            "anime" -> m.mediaType == MediaCategoryType.ANIME
            "drama" -> m.mediaType == MediaCategoryType.DRAMA || m.mediaType == MediaCategoryType.SERIES
            else -> true
        }
        val matched = items
            .filter { normTitle(it.title).contains(nq) || it.title.lowercase().split(' ').any { w -> w.startsWith(q.lowercase()) } }
            .distinctBy { normTitle(it.title) + ":" + it.year }
        val sorted = matched.sortedWith(
            compareByDescending<MediaItem> { inCategory(it) }
                .thenByDescending { normTitle(it.title).startsWith(nq) }
                // Whole word before shared letters: "Pushpa: Jaago" before "Pushpaka Vimanam".
                .thenByDescending { m ->
                    val sep = Regex("[^\\p{L}\\p{N}]+")
                    val tw = m.title.lowercase().split(sep).toSet()
                    q.lowercase().split(sep).filter { it.isNotBlank() }.all { it in tw }
                }
                .thenByDescending { it.year.take(4).toIntOrNull() ?: 0 }
        )
        // Enough titles of the chosen category: show only those.
        val own = sorted.filter { inCategory(it) }
        return (if (own.size >= 4) own else sorted).take(15)
    }

    fun onSearchQueryChanged(newQuery: String) {
        _exploreState.update { it.copy(query = newQuery) }
        suggestJob?.cancel()
        val q = newQuery.trim()
        lookForPeople(q, 350)
        if (q.length < 2) {
            _exploreState.update { it.copy(suggestions = emptyList(), liveResults = emptyList()) }
            if (newQuery.isBlank()) {
                loadFilteredCatalog(reset = true)
            }
            return
        }
        val category = _exploreState.value.selectedCategory
        val key = q.lowercase()
        // At once (no waiting): titles already on the phone, or the answer saved for these letters.
        // Half a name works too: results saved for "aven" already answer "aveng" while the server is asked.
        val shorter = synchronized(liveCache) {
            liveCache.entries.filter { key.startsWith(it.key) }.maxByOrNull { it.key.length }?.value
        }.orEmpty()
        val instant = liveCache[key] ?: com.example.data.remote.TitleVersions.collapse(rankLive(shorter + localTitles(), q, category))
        _exploreState.update { it.copy(liveResults = instant) }
        suggestJob = viewModelScope.launch {
            delay(120)
            val prefs = preferences.value
            val found = async {
                runCatching { apiClient.search(q, 1, prefs.source, prefs.safeMode, prefs.language.forServers) }.getOrDefault(emptyList())
            }
            val words = async {
                runCatching { apiClient.suggest(q, prefs.source, prefs.safeMode, prefs.language.forServers) }.getOrDefault(emptyList())
            }
            val remote = found.await()
            var live = com.example.data.remote.TitleVersions.collapse(rankLive(remote + shorter + localTitles(), q, category)).ifEmpty { remote.take(15) }
            if (_exploreState.value.query.trim() == q && live.isNotEmpty()) _exploreState.update { it.copy(liveResults = live) }
            val sug = words.await()
            if (_exploreState.value.query.trim() == q) _exploreState.update { it.copy(suggestions = sug) }
            // Few matches for half a word: look up the server's best guesses ("aveng" → "Avengers") too.
            if (live.size < 6 && sug.isNotEmpty()) {
                val more = sug.take(2).map { s ->
                    async { runCatching { apiClient.search(s, 1, prefs.source, prefs.safeMode, prefs.language.forServers) }.getOrDefault(emptyList()) }
                }.flatMap { it.await() }
                live = com.example.data.remote.TitleVersions.collapse(
                    (live + rankLive(more, sug.first(), category) + more).distinctBy { normTitle(it.title) + ":" + it.year }
                ).take(15)
            }
            if (live.isNotEmpty()) liveCache[key] = live
            if (_exploreState.value.query.trim() == q) _exploreState.update { it.copy(liveResults = live) }
        }
    }

    fun executeSearch(explicitQuery: String? = null) {
        val q = (explicitQuery ?: _exploreState.value.query).trim()
        val samePeople = q == _exploreState.value.query.trim() && _exploreState.value.people.isNotEmpty()
        if (q.isBlank()) {
            loadFilteredCatalog(reset = true)
            return
        }
        _exploreState.update {
            it.copy(
                query = q,
                suggestions = emptyList(),
                liveResults = emptyList(),
                selectedPlatform = null,
                selectedCategoryChip = null,
                activeCatalogTitle = "Results for \"$q\"",
                itemsState = UiState.Loading,
                page = 1
            )
        }
        if (!samePeople) lookForPeople(q, 0)
        viewModelScope.launch {
            val prefs = preferences.value
            try {
                val results = apiClient.search(q, 1, prefs.source, prefs.safeMode, prefs.language.forServers)
                _exploreState.update {
                    it.copy(
                        itemsState = UiState.Success(results),
                        canLoadMore = results.size >= 10
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: CinePulseApiException) {
                _exploreState.update {
                    it.copy(itemsState = UiState.Error(com.example.data.remote.NetworkErrors.friendly(e), e.isAuthMissing))
                }
            } catch (e: Exception) {
                _exploreState.update {
                    it.copy(itemsState = UiState.Error(com.example.data.remote.NetworkErrors.friendly(e)))
                }
            }
        }
    }

    /** One page of a streaming platform's titles, for its own page. */
    suspend fun platformTitles(key: String, page: Int): List<MediaItem> {
        val prefs = preferences.value
        com.example.ui.screens.OTT_PLATFORMS.firstOrNull { it.key == key }?.tmdb
            ?.let { return com.example.data.remote.TmdbPlatforms.titles(it, page) }
        return apiClient.getPlatformCatalog(key, page, prefs.safeMode, prefs.language.forServers)
    }

    fun selectPlatform(platformKey: String?, platformLabel: String) {
        _exploreState.update {
            it.copy(
                query = "", people = emptyList(), peopleFilms = emptyList(),
                suggestions = emptyList(),
                selectedPlatform = platformKey,
                selectedCategoryChip = null,
                activeCatalogTitle = if (platformKey != null) "$platformLabel Catalog" else "Discover Catalog",
                page = 1
            )
        }
        if (platformKey == null) {
            loadFilteredCatalog(reset = true)
            return
        }
        viewModelScope.launch {
            val prefs = preferences.value
            _exploreState.update { it.copy(itemsState = UiState.Loading) }
            try {
                val items = apiClient.getPlatformCatalog(platformKey, 1, prefs.safeMode, prefs.language.forServers)
                _exploreState.update {
                    it.copy(itemsState = UiState.Success(items), canLoadMore = items.size >= 10)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: CinePulseApiException) {
                _exploreState.update {
                    it.copy(itemsState = UiState.Error(com.example.data.remote.NetworkErrors.friendly(e), e.isAuthMissing))
                }
            } catch (e: Exception) {
                _exploreState.update {
                    it.copy(itemsState = UiState.Error(com.example.data.remote.NetworkErrors.friendly(e)))
                }
            }
        }
    }

    private var exploreJob: Job? = null

    /** The kinds a catalog category or chip may show; null = mixed (search, platforms, "Trending"). */
    private fun wantedKinds(category: String): Set<com.example.data.model.ContentKind>? = when (category.lowercase()) {
        "movies", "movie" -> setOf(com.example.data.model.ContentKind.MOVIE)
        "tv", "series" -> setOf(com.example.data.model.ContentKind.SERIES, com.example.data.model.ContentKind.KDRAMA, com.example.data.model.ContentKind.CDRAMA)
        "drama" -> setOf(com.example.data.model.ContentKind.KDRAMA, com.example.data.model.ContentKind.CDRAMA, com.example.data.model.ContentKind.SERIES)
        "anime" -> setOf(com.example.data.model.ContentKind.ANIME)
        else -> com.example.data.model.CategoryRules.kindOfShelf(category)
    }

    private fun keepKinds(items: List<MediaItem>, want: Set<com.example.data.model.ContentKind>?): List<MediaItem> =
        if (want == null) items else items.filter { m ->
            m.kind in want && (com.example.data.model.ContentKind.MOVIE !in want || !m.isSeriesLike)
        }

    fun selectExploreCategoryChip(chip: CategoryChip) {
        val togglingOff = _exploreState.value.selectedCategoryChip?.id == chip.id
        if (togglingOff) {
            _exploreState.update {
                it.copy(selectedCategoryChip = null, activeCatalogTitle = "Discover Catalog")
            }
            loadFilteredCatalog(reset = true)
            return
        }
        exploreJob?.cancel()
        _exploreState.update {
            it.copy(
                query = "", people = emptyList(), peopleFilms = emptyList(),
                suggestions = emptyList(),
                selectedPlatform = null,
                selectedCategoryChip = chip,
                activeCatalogTitle = chip.name,
                itemsState = UiState.Loading,
                page = 1
            )
        }
        exploreJob = viewModelScope.launch {
            val prefs = preferences.value
            try {
                val raw = apiClient.getCatalog(chip.path, 1, prefs.source, prefs.safeMode)
                val items = keepKinds(raw, wantedKinds(chip.name))
                _exploreState.update {
                    if (it.selectedCategoryChip?.id != chip.id) it
                    else it.copy(itemsState = UiState.Success(items), canLoadMore = raw.size >= 10)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: CinePulseApiException) {
                _exploreState.update {
                    it.copy(itemsState = UiState.Error(com.example.data.remote.NetworkErrors.friendly(e), e.isAuthMissing))
                }
            } catch (e: Exception) {
                _exploreState.update {
                    it.copy(itemsState = UiState.Error(com.example.data.remote.NetworkErrors.friendly(e)))
                }
            }
        }
    }

    /**
     * K-Drama / C-Drama / Anime collections (Me tab tiles). Several sources are asked together and
     * only titles of that kind are kept, so no movies, songs or clips show up in a drama list.
     */
    private val collectionCache = HashMap<com.example.data.model.ContentKind, List<MediaItem>>()
    private var collectionKind: com.example.data.model.ContentKind? = null
    private var collectionPage = 0
    /** One entry per title: its dubbed copies ([Hindi], [Tamil]…) share the key and are folded together. */
    private fun collectionKey(m: MediaItem): String =
        com.example.data.remote.TitleVersions.key(m.title).ifBlank { m.title.lowercase().trim() } + "|" + m.year.take(4)
    private val collectionSeen = com.example.data.remote.VideoFirst.Page(::collectionKey)
    private val collectionLock = kotlinx.coroutines.sync.Mutex()
    private var collectionJob: Job? = null
    private val REFRESH_MS = 12_000L
    private val _collectionLoadingMore = MutableStateFlow(false)
    val collectionLoadingMore: StateFlow<Boolean> = _collectionLoadingMore.asStateFlow()

    private fun collectionTitle(kind: com.example.data.model.ContentKind) = when (kind) {
        com.example.data.model.ContentKind.KDRAMA -> "K-Drama"
        com.example.data.model.ContentKind.CDRAMA -> "C-Drama"
        com.example.data.model.ContentKind.ANIME -> "Anime"
        com.example.data.model.ContentKind.SERIES -> "TV Series"
        com.example.data.model.ContentKind.MOVIE -> "Movies"
    }

    private fun notMusic(m: MediaItem): Boolean {
        val gl = m.genres.joinToString(" ").lowercase()
        return !isJunkTitle(m.title) && "music" !in gl && "bollywood" !in gl && "song" !in gl
    }

    /**
     * The requests for one page of a collection. MovieBox's own filters are used (country "Korea",
     * "China"/"Taiwan"/"Hong Kong"; genre "Anime" for series and films), plus Server 2's pages.
     */
    private fun collectionRequests(kind: com.example.data.model.ContentKind, page: Int): List<Pair<Boolean, suspend () -> List<MediaItem>>> {
        val prefs = preferences.value
        val out = mutableListOf<Pair<Boolean, suspend () -> List<MediaItem>>>()
        fun mb(category: String, genre: String = "", country: String = "") {
            out += true to { apiClient.filterCatalog(ContentSource.MOVIEBOX, category, genre, "", page, prefs.safeMode, prefs.language.forServers, country) }
        }
        when (kind) {
            com.example.data.model.ContentKind.KDRAMA -> {
                mb("tv", country = "Korea")
                out += true to { com.example.data.remote.Server2Client.catalog("drama", page) }
                if (s3OnAll()) out += true to { com.example.data.remote.Server3Client.catalog("korean", page) }
                out += true to { moreOf("korean", page) }
                if (page == 1) {
                    out += false to { apiClient.search("Korean drama", 1, prefs.source, prefs.safeMode, prefs.language.forServers) }
                    out += false to { com.example.data.remote.Server2Client.search("Korean") }
                }
            }
            com.example.data.model.ContentKind.CDRAMA -> {
                mb("tv", country = "China")
                mb("tv", country = "Taiwan")
                mb("tv", country = "Hong Kong")
                out += true to { moreOf("chinese", page) }
                out += true to { com.example.data.remote.Server2Client.catalog("drama", page) }
                if (page == 1) {
                    out += false to { apiClient.search("Chinese drama", 1, prefs.source, prefs.safeMode, prefs.language.forServers) }
                    out += false to { com.example.data.remote.Server2Client.search("Chinese") }
                }
            }
            com.example.data.model.ContentKind.ANIME -> {
                mb("tv", genre = "Anime")
                mb("movies", genre = "Anime")
                mb("tv", genre = "Animation", country = "Japan")
                out += true to { com.example.data.remote.Server2Client.catalog("anime", page) }
                if (s3OnAll()) out += true to { com.example.data.remote.Server3Client.catalog("anime", page) }
                out += true to { moreOf("anime", page) }
            }
            com.example.data.model.ContentKind.SERIES -> out += true to { fetchCategoryPage("Series", page) }
            com.example.data.model.ContentKind.MOVIE -> out += true to { fetchCategoryPage("Movies", page) }
        }
        return out
    }

    /** Runs the given pages' requests together; every answer is shown the moment it arrives. */
    private suspend fun loadCollectionPages(
        kind: com.example.data.model.ContentKind, pages: IntRange,
        into: com.example.data.remote.VideoFirst.Page = collectionSeen
    ) {
        // A refresh is gathered on the side ([into]) and shown in one go.
        val live = into === collectionSeen
        val title = collectionTitle(kind)
        kotlinx.coroutines.coroutineScope {
            pages.flatMap { pg -> collectionRequests(kind, pg) }.map { (trusted, block) ->
                async {
                    val list = runCatching { block() }.getOrDefault(emptyList())
                    val keep = when (kind) {
                        // MovieBox's genre/country filters and Server 2's /anime/ pages are already the right kind.
                        com.example.data.model.ContentKind.ANIME -> list.filter {
                            notMusic(it) && (it.kind == kind || it.id.startsWith("/anime/") || (trusted && it.isSeriesLike) || looksLikeAnime(it) ||
                                it.genres.any { g -> g.contains("anim", true) })
                        }
                        else -> list.filter { it.kind == kind }
                    }
                    if (keep.isNotEmpty() && collectionKind == kind) {
                        collectionLock.withLock {
                            val snap = into.add(keep, waitFor = waitsForVideo())
                            if (live && snap.isNotEmpty()) _exploreState.update { if (it.activeCatalogTitle == title) it.copy(itemsState = UiState.Success(snap)) else it }
                        }
                    }
                }
            }.forEach { it.await() }
        }
        // Every server answered: what only MovieBox has is shown when there is little else.
        suspend fun show(done: Boolean) { if (collectionKind == kind) collectionLock.withLock {
            val snap = into.add(emptyList(), done = done, waitFor = waitsForVideo())
            if (live && snap.isNotEmpty()) _exploreState.update { if (it.activeCatalogTitle == title) it.copy(itemsState = UiState.Success(snap)) else it }
        } }
        if (waitsForVideo()) apiClient.findOnServer2(into.waiting(), max = 40) { show(done = false) }
        show(done = true)
    }

    fun openCollection(kind: com.example.data.model.ContentKind) {
        val title = collectionTitle(kind)
        collectionJob?.cancel()
        collectionKind = kind
        collectionPage = 3
        collectionSeen.clear()
        _collectionLoadingMore.value = false
        _collectionRefreshing.value = false
        // Titles seen last time show at once; fresh ones are added as each server answers.
        val cached = collectionCache[kind].orEmpty().let { if (it.isEmpty()) it else collectionSeen.add(it, waitFor = waitsForVideo()) }
        _exploreState.update {
            it.copy(
                query = "", people = emptyList(), peopleFilms = emptyList(), suggestions = emptyList(), selectedPlatform = null, selectedCategoryChip = null,
                activeCatalogTitle = title,
                itemsState = if (cached.isNotEmpty()) UiState.Success(cached) else UiState.Loading,
                page = 1, canLoadMore = true
            )
        }
        _collectionLoadingMore.value = true
        collectionJob = viewModelScope.launch {
            try {
                loadCollectionPages(kind, 1..3)
            } finally {
                if (collectionKind == kind) _collectionLoadingMore.value = false
            }
            val finalList = collectionLock.withLock { collectionSeen.all() }
            if (finalList.isNotEmpty()) collectionCache[kind] = finalList.take(400)
            _exploreState.update {
                if (it.activeCatalogTitle != title) it
                else if (finalList.isEmpty()) it.copy(itemsState = UiState.Success(emptyList()))
                else it
            }
        }
    }

    private val _collectionRefreshing = MutableStateFlow(false)
    val collectionRefreshing: StateFlow<Boolean> = _collectionRefreshing.asStateFlow()

    /**
     * Pull to refresh on the K-Drama / C-Drama / Anime pages. The posters on screen stay while every
     * server is asked again; then the new list comes on top. No answer (no internet) changes nothing.
     */
    fun refreshCollection() {
        val kind = collectionKind ?: return
        if (_collectionRefreshing.value) return
        // Nothing on screen yet: simply start over.
        if (collectionSeen.all().isEmpty()) { openCollection(kind); return }
        collectionJob?.cancel()
        _collectionRefreshing.value = true
        loadHome(forceRefresh = true) // the page's first rows come from the servers' Home
        val fresh = com.example.data.remote.VideoFirst.Page(::collectionKey)
        collectionJob = viewModelScope.launch {
            val asking = viewModelScope.launch { loadCollectionPages(kind, 1..3, fresh) }
            try {
                // A slow server never keeps the mark turning: what has come by then is used.
                kotlinx.coroutines.withTimeoutOrNull(REFRESH_MS) { asking.join() }
                collectionLock.withLock {
                    if (collectionKind == kind) {
                        val snap = collectionSeen.renew(fresh)
                        if (snap.isNotEmpty()) _exploreState.update { if (it.activeCatalogTitle == collectionTitle(kind)) it.copy(itemsState = UiState.Success(snap)) else it }
                        collectionCache[kind] = collectionSeen.all().take(400)
                    }
                }
            } finally {
                asking.cancel()
                if (collectionKind == kind) _collectionRefreshing.value = false
            }
        }
    }

    /** Endless scroll on the K-Drama / C-Drama / Anime pages: two more pages from every source. */
    fun loadMoreCollection() {
        val kind = collectionKind ?: return
        if (_collectionLoadingMore.value || _collectionRefreshing.value) return
        if (collectionPage >= 40) return
        _collectionLoadingMore.value = true
        val from = collectionPage + 1
        collectionPage += 2
        collectionJob = viewModelScope.launch {
            try {
                loadCollectionPages(kind, from..collectionPage)
            } finally {
                _collectionLoadingMore.value = false
            }
            val all = collectionLock.withLock { collectionSeen.all() }
            if (all.isNotEmpty()) collectionCache[kind] = all.take(400)
        }
    }

    fun updateFilter(category: String? = null, genre: String? = null, year: String? = null) {
        _exploreState.update {
            it.copy(
                query = "", people = emptyList(), peopleFilms = emptyList(),
                selectedPlatform = null,
                selectedCategoryChip = null,
                selectedCategory = category ?: it.selectedCategory,
                selectedGenre = genre ?: it.selectedGenre,
                selectedYear = year ?: it.selectedYear,
                activeCatalogTitle = "Discover Catalog"
            )
        }
        loadFilteredCatalog(reset = true)
    }

    fun loadFilteredCatalog(reset: Boolean) {
        val state = _exploreState.value
        val nextPage = if (reset) 1 else state.page + 1
        if (!reset && (state.isLoadingMore || !state.canLoadMore)) return

        if (reset) exploreJob?.cancel()
        exploreJob = viewModelScope.launch {
            val prefs = preferences.value
            if (reset) {
                _exploreState.update { it.copy(itemsState = UiState.Loading, page = 1) }
            } else {
                _exploreState.update { it.copy(isLoadingMore = true) }
            }

            try {
                val fetched = when {
                    state.query.isNotBlank() -> apiClient.search(state.query, nextPage, prefs.source, prefs.safeMode, prefs.language.forServers)
                    state.selectedPlatform != null -> apiClient.getPlatformCatalog(state.selectedPlatform, nextPage, prefs.safeMode, prefs.language.forServers)
                    state.selectedCategoryChip != null -> apiClient.getCatalog(state.selectedCategoryChip.path, nextPage, prefs.source, prefs.safeMode)
                    else -> apiClient.filterCatalog(
                        source = prefs.source,
                        category = state.selectedCategory,
                        genre = state.selectedGenre,
                        year = state.selectedYear,
                        page = nextPage,
                        safeMode = prefs.safeMode,
                        lang = prefs.language.forServers
                    )
                }
                val want = when {
                    state.query.isNotBlank() || state.selectedPlatform != null -> null
                    state.selectedCategoryChip != null -> wantedKinds(state.selectedCategoryChip.name)
                    else -> wantedKinds(state.selectedCategory)
                }
                val currentList = if (reset) emptyList() else (state.itemsState as? UiState.Success)?.data.orEmpty()
                val merged = (currentList + keepKinds(fetched, want)).distinctBy { "${it.source}:${it.id}:${it.title}" }
                _exploreState.update {
                    // The user moved to another category meanwhile: don't show this one's titles there.
                    if (it.selectedCategory != state.selectedCategory || it.selectedCategoryChip?.id != state.selectedCategoryChip?.id ||
                        it.query != state.query || it.selectedPlatform != state.selectedPlatform) return@update it.copy(isLoadingMore = false)
                    it.copy(
                        itemsState = UiState.Success(merged),
                        page = nextPage,
                        canLoadMore = fetched.size >= 8,
                        isLoadingMore = false
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: CinePulseApiException) {
                _exploreState.update {
                    it.copy(
                        itemsState = if (reset) UiState.Error(com.example.data.remote.NetworkErrors.friendly(e), e.isAuthMissing) else it.itemsState,
                        isLoadingMore = false
                    )
                }
            } catch (e: Exception) {
                _exploreState.update {
                    it.copy(
                        itemsState = if (reset) UiState.Error(com.example.data.remote.NetworkErrors.friendly(e)) else it.itemsState,
                        isLoadingMore = false
                    )
                }
            }
        }
    }

    fun ensureReelsLoaded() {
        val current = _reelsState.value.reelsState
        if (current is UiState.Success && current.data.isNotEmpty()) return
        loadReels(reset = true)
    }

    fun loadReels(reset: Boolean) {
        val state = _reelsState.value
        val nextPage = if (reset) 1 else state.page + 1
        if (!reset && state.isLoadingMore) return

        viewModelScope.launch {
            if (reset) {
                _reelsState.update { it.copy(reelsState = UiState.Loading, page = 1) }
            } else {
                _reelsState.update { it.copy(isLoadingMore = true) }
            }
            try {
                val items = apiClient.getReels(nextPage, preferences.value.safeMode, preferences.value.language.forServers)
                val existing = if (reset) emptyList() else (state.reelsState as? UiState.Success)?.data.orEmpty()
                _reelsState.update {
                    it.copy(
                        reelsState = UiState.Success((existing + items).distinctBy { r -> r.videoUrl }),
                        page = nextPage,
                        isLoadingMore = false
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: CinePulseApiException) {
                _reelsState.update {
                    it.copy(
                        reelsState = if (reset) UiState.Error(com.example.data.remote.NetworkErrors.friendly(e), e.isAuthMissing) else it.reelsState,
                        isLoadingMore = false
                    )
                }
            } catch (e: Exception) {
                _reelsState.update {
                    it.copy(
                        reelsState = if (reset) UiState.Error(com.example.data.remote.NetworkErrors.friendly(e)) else it.reelsState,
                        isLoadingMore = false
                    )
                }
            }
        }
    }

    /** Pull to refresh on Shorts: the clip on screen stays until the new ones are here. */
    suspend fun refreshReels() {
        val fresh = runCatching { apiClient.getReels(1, preferences.value.safeMode, preferences.value.language.forServers) }
            .onFailure { if (it is CancellationException) throw it }.getOrDefault(emptyList())
        if (fresh.isEmpty()) { if (_reelsState.value.reelsState !is UiState.Success) loadReels(reset = true); return }
        _reelsState.update { it.copy(reelsState = UiState.Success(fresh.distinctBy { r -> r.videoUrl }), page = 1, isLoadingMore = false) }
    }

    /** Plays a live TV channel; every link of the channel is a server, tried in turn if one fails. */
    /** Search inside the 18+ Zone (adult titles are not hidden here). */
    suspend fun searchAdult(query: String): List<MediaItem> {
        val prefs = preferences.value
        // Only 18+ titles here; normal movies, series and anime stay in the rest of the app.
        return kotlinx.coroutines.coroutineScope {
            val s4 = async { runCatching { com.example.data.remote.Server4Client.searchAdult(query.trim()) }.getOrDefault(emptyList()) }
            val s5 = async { runCatching { com.example.data.remote.Server5Client.searchAdult(query.trim()) }.getOrDefault(emptyList()) }
            val s3 = async { runCatching { com.example.data.remote.Server3Client.searchAdult(query.trim()) }.getOrDefault(emptyList()) }
            val s6 = async { runCatching { com.example.data.remote.Server6Client.searchAdult(query.trim()) }.getOrDefault(emptyList()) }
            val s7 = async { runCatching { com.example.data.remote.Server7Client.searchAdult(query.trim()) }.getOrDefault(emptyList()) }
            val main = runCatching { apiClient.search(query.trim(), 1, prefs.source, false, prefs.language.forServers) }.getOrDefault(emptyList())
                .filter { com.example.data.remote.CinePulseJsonParser.isAdult(it) }
            com.example.data.remote.AdultRules.filter(main + s4.await() + s5.await() + s3.await() + s6.await() + s7.await())
        }
    }

    /** One page of the PIN-locked 18+ section. */
    suspend fun loadAdult(page: Int): List<MediaItem> =
        runCatching { apiClient.adultCatalog(page, preferences.value.language.forServers) }.getOrDefault(emptyList())

    fun openTvChannel(channel: com.example.data.remote.TvChannel) {
        if (channel.sources.isEmpty()) return
        com.example.ui.components.PipState.inAppMini = false
        val item = MediaItem(
            id = channel.id,
            title = channel.name,
            posterUrl = channel.logo,
            backdropUrl = channel.logo,
            mediaType = com.example.data.model.MediaCategoryType.MOVIE,
            source = "tv",
            description = "Live TV • ${channel.group}"
        )
        val options = channel.playOptions()
        _detailState.value = DetailUiState(
            selectedItem = item,
            detailState = UiState.Success(MediaDetail(item = item, synopsis = item.description)),
            isMovie = true,
            streams = options,
            selectedStream = com.example.ui.components.PremiumAccess.preferred(options),
            isStreamLoading = false,
            resumePositionMs = 0L
        )
    }

    fun openSportsMatch(match: SportsMatch) {
        val status = match.statusText.lowercase()
        val ended = listOf("ended", "finished", "full time", "fulltime", "final", "ft").any { status.contains(it) } &&
            !match.isLive
        if (ended) {
            _toastMessage.value = "This match has ended — the live stream is no longer available."
            return
        }
        if (match.streamUrl.startsWith("http")) {
            openMediaDetail(
                item = MediaItem(
                    id = match.id,
                    title = "${match.homeTeam} vs ${match.awayTeam}",
                    backdropUrl = match.homeLogo.ifBlank { match.awayLogo },
                    posterUrl = match.homeLogo.ifBlank { match.awayLogo },
                    mediaType = com.example.data.model.MediaCategoryType.MOVIE,
                    source = "sports",
                    description = "${match.league} • ${match.statusText}"
                ),
                directStreamUrl = match.streamUrl
            )
        } else if (match.isLive) {
            _toastMessage.value = "No live stream link for this match yet. Try again in a moment."
        } else {
            toggleReminder(
                MediaItem(
                    id = "sport_${match.id}",
                    title = "${match.homeTeam} vs ${match.awayTeam}",
                    posterUrl = match.homeLogo.ifBlank { match.awayLogo },
                    releaseDate = match.league
                )
            )
        }
    }

    /** The server title that is the same anime as an AniList entry (English name, then Japanese name). */
    private suspend fun findOnServers(item: MediaItem): MediaItem? {
        val prefs = preferences.value
        val names = listOf(item.title, item.detailPath).filter { it.isNotBlank() }.distinct()
        for (name in names) {
            val found = runCatching { apiClient.search(name, 1, prefs.source, prefs.safeMode, prefs.language.forServers) }
                .getOrDefault(emptyList())
            if (item.source == com.example.data.remote.TmdbPlatforms.SOURCE) {
                com.example.data.remote.TmdbPlatforms.match(item, name, found)?.let { return it }
                continue
            }
            val want = com.example.data.remote.AniList.clean(name)
            val hit = found.filter { com.example.data.remote.AniList.clean(it.title) == want }
                .ifEmpty { found.filter { com.example.data.remote.AniList.clean(it.title).startsWith(want) && want.length >= 4 } }
                .sortedByDescending { it.kind == com.example.data.model.ContentKind.ANIME }
                .firstOrNull()
            if (hit != null) return hit
        }
        return null
    }

    fun openMediaDetail(
        item: MediaItem,
        initialSeason: Int = 1,
        initialEpisode: Int = 1,
        resumeMs: Long = 0L,
        directStreamUrl: String = "",
        /** The player to keep showing while this title's video loads (a dub switch from the Audio menu). */
        keepPlaying: DetailUiState? = null
    ) {
        if (keepPlaying == null) {
            dubSwitchFrom = null
            shownDubs = emptyList()
            com.example.ui.components.SoundPick.reset()
            com.example.ui.components.AutoQuality.reset()
            // A new title opens as a full page (a language change goes on where it is).
            com.example.ui.components.PipState.inAppMini = false
        }
        detailJob?.cancel()
        streamJob?.cancel()
        lastSavedProgressMs = -1L

        // AniList or platform-list title: find the same one on Cinedor's servers and open that.
        if (item.source == "anilist" || item.source == com.example.data.remote.TmdbPlatforms.SOURCE) {
            _detailState.value = DetailUiState(selectedItem = item, detailState = UiState.Loading, isMovie = false)
            detailJob = viewModelScope.launch {
                val match = findOnServers(item)
                if (match != null) openMediaDetail(match)
                else _detailState.update {
                    it.copy(detailState = UiState.Error("\"${item.title}\" isn't on Cinedor yet. Request it from Me › Feedback and we'll add it."))
                }
            }
            return
        }

        // Coming Soon title (not released yet): show its details and release date, nothing to play.
        if (item.source == "tmdb") {
            _detailState.value = DetailUiState(
                selectedItem = item,
                detailState = UiState.Success(com.example.data.model.MediaDetail(item = item, synopsis = item.description)),
                isMovie = true,
                isStreamLoading = false
            )
            detailJob = viewModelScope.launch {
                val full = com.example.data.remote.TmdbUpcoming.detail(item) ?: return@launch
                _detailState.update { it.copy(selectedItem = full.item, detailState = UiState.Success(full)) }
            }
            return
        }

        // Another dub than last time goes on at the same place.
        val historyMatch = (savedHistory.value as? UiState.Success)?.data?.let {
            com.example.data.local.WatchedTitles.resume(it, sanitizeLocalDocId(item.id, item.title), item.id, item.title, item.mediaType.wireValue, item.source)
        }
        // Another language of what is playing: a film stays a film, an episode stays that episode.
        val initialIsMovie = keepPlaying?.isMovie ?: (item.mediaType == com.example.data.model.MediaCategoryType.MOVIE)
        val startSeason = if (initialSeason > 1 || keepPlaying != null) initialSeason else (historyMatch?.season?.coerceAtLeast(1) ?: 1)
        val startEpisode = if (initialEpisode > 1 || keepPlaying != null) initialEpisode else (historyMatch?.episode?.coerceAtLeast(1) ?: 1)
        // Resume where the viewer stopped, unless they had basically finished it.
        val savedPos = historyMatch?.let { h ->
            if (h.durationMs > 0L && h.positionMs > h.durationMs - 60_000L) 0L else h.positionMs
        } ?: 0L
        val startPos = if (resumeMs > 0L) resumeMs else savedPos

        if (directStreamUrl.startsWith("http")) {
            val isHls = !(directStreamUrl.contains(".mp4", ignoreCase = true) &&
                !directStreamUrl.contains(".m3u8", ignoreCase = true))
            if (item.source == "sports") {
                // Live CDNs are picky about Referer/Origin: try several header sets automatically.
                val variants = listOf(
                    "Live • Server 1" to mapOf(
                        "User-Agent" to MovieBoxDirectClient.CHROME_USER_AGENT
                    ),
                    "Live • Server 2" to mapOf(
                        "User-Agent" to MovieBoxDirectClient.CHROME_USER_AGENT,
                        "Referer" to "https://h5-sport.aoneroom.com/",
                        "Origin" to "https://h5-sport.aoneroom.com"
                    ),
                    "Live • Server 3" to mapOf(
                        "User-Agent" to MovieBoxDirectClient.CHROME_USER_AGENT,
                        "Referer" to MovieBoxDirectClient.DEFAULT_REFERER
                    )
                )
                val options = variants.mapIndexed { i, (label, headers) ->
                    StreamOption(
                        id = "live_${item.id}_$i",
                        label = label,
                        quality = "Auto",
                        // Same link; the fragment only keeps the servers apart for automatic fallback.
                        url = if (i == 0) directStreamUrl else "$directStreamUrl#cinedor-s${i + 1}",
                        format = if (isHls) "HLS" else "MP4",
                        headers = headers
                    )
                }
                _detailState.value = DetailUiState(
                    selectedItem = item,
                    detailState = UiState.Success(MediaDetail(item = item, synopsis = item.description)),
                    isMovie = true,
                    streams = options,
                    selectedStream = com.example.ui.components.PremiumAccess.preferred(options),
                    isStreamLoading = false,
                    resumePositionMs = 0L
                )
                return
            }
            val directOption = StreamOption(
                id = "direct_${item.id}",
                label = "Live Stream • HD",
                quality = "HD",
                url = directStreamUrl,
                // Live links often have no ".m3u8" in the URL; treat everything that isn't an .mp4 as HLS.
                format = if (directStreamUrl.contains(".mp4", ignoreCase = true) &&
                    !directStreamUrl.contains(".m3u8", ignoreCase = true)
                ) "MP4" else "HLS",
                headers = mapOf(
                    "User-Agent" to MovieBoxDirectClient.CHROME_USER_AGENT,
                    "Referer" to MovieBoxDirectClient.DEFAULT_REFERER
                )
            )
            _detailState.value = DetailUiState(
                selectedItem = item,
                detailState = UiState.Success(MediaDetail(item = item, synopsis = item.description)),
                isMovie = true,
                streams = listOf(directOption),
                selectedStream = directOption,
                isStreamLoading = false,
                resumePositionMs = startPos
            )
            return
        }

        _detailState.value = DetailUiState(
            selectedItem = item,
            detailState = UiState.Loading,
            isMovie = initialIsMovie,
            selectedSeason = startSeason,
            selectedEpisode = startEpisode,
            isStreamLoading = true,
            resumePositionMs = startPos
        ).let { fresh ->
            // Dub switch: the video on screen keeps playing (same page, same full screen) until the
            // new language's video is ready; then the player changes over at the same moment.
            if (keepPlaying?.selectedStream == null) fresh else fresh.copy(
                detailState = keepPlaying.detailState,
                streams = keepPlaying.streams,
                selectedStream = keepPlaying.selectedStream,
                captions = keepPlaying.captions,
                selectedCaption = keepPlaying.selectedCaption
            )
        }

        val speculativeSe = if (initialIsMovie) 0 else startSeason
        val speculativeEp = if (initialIsMovie) 0 else startEpisode
        // Start fetching playable stream IMMEDIATELY in parallel with details for instant start
        // A language change does so on every server: which episode is wanted is already known.
        val named = com.example.data.remote.TitleVersions.parse(item.title).season
        // Another server's film: certain unless its name or address says it is a series.
        val surelyFilm = initialIsMovie && named.isEmpty() && (item.source != com.example.data.remote.Server2Client.SOURCE || item.id.startsWith("/movie/"))
        val speculativeStarted = item.id.isNotBlank() && (item.id.all(Char::isDigit) || surelyFilm || keepPlaying?.selectedStream != null)
        // Which episode it opens on is only known from its page: the links are looked for meanwhile, not played yet.
        if (!speculativeStarted && item.id.isNotBlank()) {
            val se = historyMatch?.season?.takeIf { it > 0 } ?: initialSeason.takeIf { it > 1 } ?: named.substringBefore('-').toIntOrNull() ?: 1
            lookAhead(item, false, se, startEpisode)
        }
        if (speculativeStarted) {
            loadStreamForEpisode(
                item = item,
                season = speculativeSe,
                episode = speculativeEp,
                isMovie = initialIsMovie
            )
        }

        detailJob = viewModelScope.launch {
            val lang = preferences.value.language.forServers
            try {
                val detail = apiClient.getDetails(item, preferences.value.safeMode, lang).inOrder()
                val resolvedIsMovie = detail.seasons.isEmpty() &&
                    detail.item.mediaType == com.example.data.model.MediaCategoryType.MOVIE
                val firstSeasonNum = detail.seasons.firstOrNull()?.seasonNumber ?: 1
                val firstEpNum = detail.seasons.firstOrNull()?.episodes?.firstOrNull()?.episode ?: 1
                val effectiveSeason = if (resolvedIsMovie) 0 else if (detail.seasons.any { it.seasonNumber == startSeason }) startSeason else firstSeasonNum
                val effectiveEpisode = if (resolvedIsMovie) 0 else if (startEpisode > 1) startEpisode else firstEpNum

                _detailState.update {
                    it.copy(
                        selectedItem = detail.item,
                        detailState = UiState.Success(detail),
                        isMovie = resolvedIsMovie,
                        selectedSeason = effectiveSeason.coerceAtLeast(1),
                        selectedEpisode = effectiveEpisode.coerceAtLeast(1)
                    )
                }

                val currentStreams = _detailState.value.streams
                val paramsMismatch = speculativeStarted && (
                    resolvedIsMovie != initialIsMovie ||
                        effectiveSeason != speculativeSe ||
                        effectiveEpisode != speculativeEp ||
                        (currentStreams.isEmpty() && !_detailState.value.isStreamLoading && item.detailPath.isBlank() && detail.item.detailPath.isNotBlank())
                    )

                if (paramsMismatch) {
                    loadStreamForEpisode(
                        item = detail.item,
                        season = effectiveSeason,
                        episode = effectiveEpisode,
                        isMovie = resolvedIsMovie,
                        fallbackStreams = detail.streams
                    )
                } else if (detail.streams.isNotEmpty() && currentStreams.isEmpty() && !_detailState.value.isStreamLoading) {
                    val own = com.example.data.remote.QualityPlan.mark(detail.item, resolvedIsMovie, effectiveSeason, effectiveEpisode, detail.streams)
                    _detailState.update {
                        it.copy(
                            streams = own,
                            selectedStream = com.example.ui.components.PremiumAccess.preferred(own),
                            captions = detail.captions,
                            selectedCaption = null,
                            isStreamLoading = false,
                            streamError = null
                        )
                    }
                } else if (!speculativeStarted || (currentStreams.isEmpty() && !_detailState.value.isStreamLoading)) {
                    loadStreamForEpisode(
                        item = detail.item,
                        season = effectiveSeason,
                        episode = effectiveEpisode,
                        isMovie = resolvedIsMovie,
                        fallbackStreams = detail.streams
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: CinePulseApiException) {
                _detailState.update {
                    it.copy(
                        detailState = UiState.Error(com.example.data.remote.NetworkErrors.friendly(e), e.isAuthMissing),
                        isStreamLoading = false
                    )
                }
            } catch (e: Exception) {
                _detailState.update {
                    it.copy(
                        detailState = UiState.Error(com.example.data.remote.NetworkErrors.friendly(e)),
                        isStreamLoading = false
                    )
                }
            }
        }
    }

    /** Seasons and episodes always in order (S1, S2…, E1, E2…), with no repeats. */
    private fun MediaDetail.inOrder() = copy(seasons = seasons
        .groupBy { it.seasonNumber }
        .map { (_, same) -> same.first().copy(episodes = same.flatMap { it.episodes }.distinctBy { it.episode }.sortedBy { it.episode }) }
        .sortedBy { if (it.seasonNumber <= 0) Int.MAX_VALUE else it.seasonNumber })

    /** Links being got before they are asked for: the title that is opening, and the first ones on Home. */
    private val ahead = java.util.concurrent.ConcurrentHashMap<LinkWarmer.Pick, Job>()
    private var homeAhead = 0

    private fun lookAhead(item: MediaItem, isMovie: Boolean, season: Int, episode: Int) {
        val key = LinkWarmer.Pick(item.source, item.id, season, episode)
        if (ahead[key]?.isActive == true) return
        val job = viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { apiClient.getStreams(item = item, isMovie = isMovie, season = season, episode = episode, lang = preferences.value.language.forServers, fast = true) }
        }
        ahead[key] = job
        job.invokeOnCompletion { ahead.remove(key, job) }
    }

    /** The slide that is looked at and the first Continue Watching card. A few each time the app is open, to spare the servers. */
    fun getReady(item: MediaItem, season: Int = 1, episode: Int = 1) {
        val isMovie = item.mediaType == com.example.data.model.MediaCategoryType.MOVIE
        if (homeAhead >= HOME_AHEAD || item.id.isBlank() || item.source in setOf("anilist", "tmdb", "sports", com.example.data.remote.TmdbPlatforms.SOURCE) ||
            com.example.data.remote.CinePulseJsonParser.isAdult(item)) return
        homeAhead++
        lookAhead(item, isMovie, if (isMovie) 0 else season.coerceAtLeast(1), if (isMovie) 0 else episode.coerceAtLeast(1))
    }

    private val warmer = LinkWarmer(viewModelScope, calm = { com.example.ui.components.PlayCalm.wait() }) { m, movie, se, ep ->
        apiClient.getStreams(item = m, isMovie = movie, season = se, episode = ep, lang = preferences.value.language.forServers, fast = true)
            // The very next episode: its lists of pieces too, so it starts at once.
            .first.let { l ->
                val now = _detailState.value
                // MovieBox names languages it has no video for: those leave the lists.
                val sound = com.example.ui.components.SoundPick
                val want = com.example.data.remote.TitleVersions.languageOf(m)
                if (com.example.data.remote.TitleVersions.serverOf(m) == 1 && l.isNotEmpty() && now.selectedItem?.let { it.id != m.id || it.source != m.source } == true && shownDubs.any { it.id == m.id && it.source == m.source } &&
                    sound.link(l, want, now.selectedStream, m) == null) sound.missing = sound.missing + sound.keyOf(m)
                if (!movie && m.id == now.selectedItem?.id && (se == now.selectedSeason && ep == now.selectedEpisode + 1 || se == now.selectedSeason + 1 && ep == 1))
                    com.example.ui.components.PremiumAccess.preferred(l)?.let { com.example.data.remote.PlaylistWarmer.warm(it) }
            }
    }
    /** The languages the open title page lists (their links are got ready too). */
    @Volatile private var shownDubs: List<MediaItem> = emptyList()
    fun dubsShown(list: List<MediaItem>) { shownDubs = list }

    fun selectEpisode(season: Int, episode: Int) {
        val now = _detailState.value
        val item = now.selectedItem ?: return
        // A second tap on the one that is already on its way.
        if (now.switching != null && now.selectedSeason == season && now.selectedEpisode == episode) return
        switchLimit?.cancel()
        livePositionMs = 0L
        lastSavedProgressMs = -1L
        _detailState.update {
            it.copy(
                isMovie = false,
                selectedSeason = season,
                selectedEpisode = episode,
                resumePositionMs = 0L,
                switching = EpisodeSwitch.LINKS
            )
        }
        loadStreamForEpisode(item, season, episode, isMovie = false)
    }

    private var switchLimit: Job? = null

    /** The new video is in the player. A player that never says it runs (a web page) opens the lock after a while. */
    private fun episodeLinksHere() {
        if (_detailState.value.switching == null) return
        _detailState.update { it.copy(switching = if (it.selectedStream == null) null else EpisodeSwitch.STARTING) }
        switchLimit?.cancel()
        switchLimit = viewModelScope.launch { delay(SWITCH_LIMIT_MS); episodeStarted() }
    }

    /** The picked episode runs, or can't: Next works again. */
    fun episodeStarted() {
        if (_detailState.value.switching != EpisodeSwitch.STARTING) return
        switchLimit?.cancel()
        _detailState.update { it.copy(switching = null) }
    }

    /** Links of one episode, for downloading several episodes at once (doesn't touch the player). */
    /**
     * Every copy of a title (each dub, both servers): the ones already seen, plus a search by its
     * plain name so copies from the other server are found too.
     */
    suspend fun versionsOf(item: MediaItem): List<MediaItem> {
        val tv = com.example.data.remote.TitleVersions
        // Search by the plain name ("Moana" for "Moana - Bangla Dubbed"), and by the name before a
        // subtitle too ("Baahubali 2" for "Baahubali 2: The Conclusion"), where copies are often named so.
        val prefs = preferences.value
        // A dub MovieBox keeps under another name: the original's name finds the other servers' copies.
        val otherNames = runCatching { apiClient.namesOf(item, prefs.language.forServers).drop(1) }.getOrDefault(emptyList())
        val names = (listOf(tv.searchName(item.title), tv.mainName(item.title)) + otherNames.map { tv.searchName(it) })
            .filter { it.length >= 2 }.distinct()
        kotlinx.coroutines.coroutineScope {
            names.map { n ->
                async { runCatching { apiClient.searchAllCopies(n, 1, ContentSource.ALL, prefs.safeMode, prefs.language.forServers) }.getOrDefault(emptyList()) }
            }.forEach { tv.remember(it.await()) }
        }
        // Dubs kept as their own titles ("Scene [Tamil]") only come up when searched with the language.
        tv.remember(runCatching { apiClient.languageCopies(item, prefs.safeMode, prefs.language.forServers) }.getOrDefault(emptyList()))
        val found = tv.of(item)
        // A copy of another server: MovieBox (Server 1) keeps its dubs inside its own title page, so
        // they are read from Server 1's copy too. Then every copy lists the same languages.
        if (tv.serverOf(item) == 1) return found
        val s1 = found.filter { tv.serverOf(it) == 1 && it.id.isNotBlank() && it.id.all(Char::isDigit) }
            .sortedBy { if (tv.languageOf(it.title) == "Original") 0 else 1 }.firstOrNull() ?: return found
        val d = kotlinx.coroutines.withTimeoutOrNull(8_000L) {
            runCatching { apiClient.getDetails(s1, prefs.safeMode, prefs.language.forServers) }.getOrNull()
        } ?: return found
        val dubs = tv.merge(d.item, d.dubs, emptyList())
        return found + dubs.filter { v -> found.none { it.source == v.source && it.id == v.id } }
    }

    suspend fun streamsForEpisode(item: MediaItem, season: Int, episode: Int): Pair<List<StreamOption>, List<CaptionTrack>> {
        val lang = preferences.value.language.forServers
        // Season 0 / episode 0 = a movie (the download sheet asks for a movie's files this way).
        val movie = season <= 0 && episode <= 0
        val first = runCatching { apiClient.getStreams(item = item, isMovie = movie, season = season, episode = episode, lang = lang) }.getOrNull()
        if (first != null && first.first.isNotEmpty()) return first
        return runCatching {
            apiClient.getStreams(item = item, isMovie = movie, season = season, episode = episode, lang = lang, forceRefresh = true)
        }.getOrDefault(emptyList<StreamOption>() to emptyList())
    }

    /** The files of the title's other copies, for the Download list (season 0 / episode 0 = a film). */
    suspend fun filesOfCopies(item: MediaItem, copies: List<MediaItem>, season: Int, episode: Int): List<StreamOption> =
        runCatching { apiClient.copyLinks(item, copies, season <= 0 && episode <= 0, season, episode, preferences.value.language.forServers) }.getOrDefault(emptyList())

    fun loadStreamForEpisode(
        item: MediaItem,
        season: Int,
        episode: Int,
        isMovie: Boolean = _detailState.value.isMovie,
        fallbackStreams: List<StreamOption> = emptyList(),
        forceRefresh: Boolean = false
    ) {
        streamJob?.cancel()
        // The one being got ready is the one picked: its links are waited for. Any other stops, so the net is free.
        val ready = warmer.take(item, season, episode) ?: ahead[LinkWarmer.Pick(item.source, item.id, season, episode)]?.takeIf { it.isActive }
        com.example.ui.components.PlayCalm.start()
        streamJob = viewModelScope.launch {
            val truth = com.example.data.remote.TrueSound
            if (dubSwitchFrom == null) truth.open(item)
            launch { truth.askFilm(item) }
            _detailState.update { it.copy(isStreamLoading = true, streamError = null) }
            try {
                ready?.join()
                val lang = preferences.value.language.forServers
                var (fetchedStreams, captions) = apiClient.getStreams(
                    item = item,
                    isMovie = isMovie,
                    season = season,
                    episode = episode,
                    lang = lang,
                    forceRefresh = forceRefresh,
                    // Start-up pass: playback begins as soon as this title's own server answers;
                    // the other server's qualities are added a moment later (see below).
                    fast = !forceRefresh
                )
                // Nothing came back: one quick fresh try before giving up.
                if (fetchedStreams.isEmpty()) {
                    val again = runCatching {
                        apiClient.getStreams(item = item, isMovie = isMovie, season = season, episode = episode, lang = lang, forceRefresh = true)
                    }.getOrNull()
                    if (again != null && again.first.isNotEmpty()) { fetchedStreams = again.first; captions = again.second }
                }
                // The title page's own links belong to its first episode: only reuse them for a movie
                // or episode 1, otherwise a click on another episode would replay the same one.
                val detailFallback = fallbackStreams.ifEmpty {
                    if (isMovie || episode <= 1) (_detailState.value.detailState as? UiState.Success)?.data?.streams.orEmpty() else emptyList()
                }
                val resolvedStreams = fetchedStreams.ifEmpty {
                    com.example.data.remote.QualityPlan.mark(item, isMovie, season, episode, detailFallback)
                }
                // A dub switch: the language picked from the Audio menu now takes over the player.
                val switching = dubSwitchFrom?.takeIf { _detailState.value.selectedItem?.id == item.id }
                if (switching != null) {
                    val want = dubWanted
                    val sound = com.example.ui.components.SoundPick
                    val old = switching.selectedStream
                    var pick = sound.link(resolvedStreams, want, old, item)
                    var all = resolvedStreams
                    if (pick == null) {
                        // The quick look brought other languages only: every server is asked before giving up.
                        val full = runCatching { apiClient.getStreams(item = item, isMovie = isMovie, season = season, episode = episode, lang = lang).first }
                            .onFailure { if (it is CancellationException) throw it }.getOrDefault(emptyList())
                        all = (full + resolvedStreams).distinctBy { it.url.ifBlank { "dl:" + it.downloadPage } }
                        pick = sound.link(all, want, old, item)
                    }
                    dubSwitchFrom = null
                    if (pick == null) {
                        sound.missing = sound.missing + sound.keyOf(item)
                        // That language has no video right now: the one playing simply goes on.
                        detailJob?.cancel()
                        _detailState.value = switching
                        _toastMessage.value = "This language isn't available right now"
                        return@launch
                    }
                    truth.open(item)
                    // "Hindi + Tamil": the first of them.
                    sound.language = truth.names(want).firstOrNull()?.let(truth::norm) ?: want
                    _detailState.update {
                        it.copy(
                            streams = all,
                            selectedStream = pick,
                            failedStreamUrls = emptySet(),
                            captions = captions,
                            selectedCaption = null,
                            isStreamLoading = false,
                            streamError = null,
                            // Carries on from where the other language had got to.
                            resumePositionMs = livePositionMs.takeIf { it > 0L } ?: it.resumePositionMs
                        )
                    }
                }
                // Next episode keeps the language and quality the viewer was watching (Hindi 1080p stays Hindi 1080p).
                // With an admin order for this title, a link the viewer didn't pick by hand isn't kept: the order decides.
                val prev = _detailState.value.let { st ->
                    st.selectedStream?.takeIf { p ->
                        st.selectedItem?.id == item.id && (resolvedStreams.none { it.playRank != null } ||
                            com.example.ui.components.PremiumAccess.preferred(st.streams)?.url != p.url)
                    }
                }
                val keepPick = prev?.let { p ->
                    val lang = com.example.ui.components.AudioLangs.canonical(p.audioLanguage)
                    val sameLang = com.example.data.remote.QualityPlan.toWatch(resolvedStreams).filter { com.example.ui.components.AudioLangs.canonical(it.audioLanguage) == lang }
                    // On Auto the internet's speed decides again; a quality picked by hand stays.
                    val auto = com.example.ui.components.AutoQuality
                    (if (auto.follows(p)) auto.start(sameLang.sortedBy { if (com.example.data.remote.QualityPlan.serverOf(it) == com.example.data.remote.QualityPlan.serverOf(p)) 0 else 1 }) else null)
                        ?: com.example.ui.components.QualityLadder.pick(sameLang, com.example.ui.components.QualityLadder.valueOf(p))
                }?.takeIf { !com.example.ui.components.PremiumAccess.isLocked(it) }
                if (switching == null) (keepPick ?: com.example.ui.components.PremiumAccess.preferred(resolvedStreams))?.let { com.example.data.remote.PlaylistWarmer.warm(it) }
                if (switching == null) _detailState.update {
                    it.copy(
                        streams = resolvedStreams,
                        selectedStream = keepPick ?: com.example.ui.components.PremiumAccess.preferred(resolvedStreams),
                        failedStreamUrls = emptySet(),
                        captions = captions,
                        selectedCaption = null,
                        isStreamLoading = false,
                        streamError = if (resolvedStreams.isEmpty()) {
                            if (isMovie) {
                                "This movie has no video on Cinedor right now. Please try again later."
                            } else {
                                "S${season} E${episode} has no video on Cinedor right now. Try another episode."
                            }
                        } else {
                            null
                        }
                    )
                }

                episodeLinksHere()

                // The next pick should start at once: the links of the episodes around this one and of its
                // other languages are got now, while it plays (they are kept in the stream cache).
                if (resolvedStreams.isNotEmpty()) {
                    val seasons = (_detailState.value.detailState as? UiState.Success)?.data?.seasons.orEmpty()
                    warmer.start(item, isMovie, season, episode, LinkWarmer.around(seasons.map { se -> se.seasonNumber to se.episodes.map { it.episode } }, season, episode)) { shownDubs }
                }
                // The other server's qualities join the list while the video is already playing.
                val others = if (resolvedStreams.isEmpty() || forceRefresh) null else launch {
                    com.example.ui.components.PlayCalm.wait()
                    val full = runCatching {
                        apiClient.getStreams(item = item, isMovie = isMovie, season = season, episode = episode, lang = lang)
                    }.getOrNull() ?: return@launch
                    if (full.first.isEmpty()) return@launch
                    _detailState.update { cur ->
                        val sameTarget = cur.selectedItem?.id == item.id && cur.isMovie == isMovie &&
                            (isMovie || (cur.selectedSeason == season && cur.selectedEpisode == episode))
                        if (!sameTarget) cur
                        else cur.copy(
                            streams = (full.first + cur.streams).distinctBy { it.url.ifBlank { "dl:" + it.downloadPage } },
                            captions = if (cur.captions.isEmpty()) full.second else cur.captions
                        )
                    }
                }

                // Then a few KB of each link are read: the languages written inside the videos.
                if (resolvedStreams.isNotEmpty()) launch {
                    others?.join()
                    com.example.ui.components.PlayCalm.wait()
                    val now = _detailState.value
                    if (now.selectedItem?.id == item.id) truth.look(com.example.data.remote.QualityPlan.toWatch(now.streams), now.selectedStream)
                }

                // Load subtitles asynchronously in background so video playback starts with ZERO delay!
                if (captions.isEmpty() && resolvedStreams.isNotEmpty() && item.id.isNotBlank()) {
                    val firstStreamId = resolvedStreams.firstOrNull { !it.id.startsWith("stream_") }?.id.orEmpty()
                    if (firstStreamId.isNotBlank()) {
                        launch {
                            val bgCaptions = runCatching {
                                apiClient.getCaptions(item.id, firstStreamId, item.detailPath)
                            }.getOrDefault(emptyList())
                            if (bgCaptions.isNotEmpty()) {
                                _detailState.update { cur ->
                                    if (cur.selectedItem?.id == item.id && cur.captions.isEmpty()) {
                                        cur.copy(captions = bgCaptions)
                                    } else {
                                        cur
                                    }
                                }
                            }
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _detailState.update {
                    it.copy(
                        isStreamLoading = false,
                        streamError = com.example.data.remote.NetworkErrors.friendly(e),
                        // Not the last episode's video under this one's name: the page says what is wrong, with Retry.
                        selectedStream = if (it.switching == EpisodeSwitch.LINKS) null else it.selectedStream,
                        switching = null
                    )
                }
            }
        }
    }

    fun selectStreamOption(option: StreamOption) {
        _detailState.update {
            it.copy(
                selectedStream = option,
                failedStreamUrls = it.failedStreamUrls - option.url
            )
        }
    }

    fun refreshCurrentStream() {
        val current = _detailState.value
        val item = current.selectedItem ?: return
        apiClient.rotateDirectHost()
        loadStreamForEpisode(
            item = item,
            season = current.selectedSeason,
            episode = current.selectedEpisode,
            isMovie = current.isMovie,
            forceRefresh = true
        )
    }

    /**
     * Host-aware stream failover:
     * - On HTTP 429 (CDN rate-limit), marks ALL streams on that exact throttled host as skipped
     *   and ONLY auto-switches to a stream on a DIFFERENT host (e.g., Worker proxy or MLBD mirror),
     *   preventing rapid 1080p -> 720p -> 480p -> 360p retry storms on the same 429 host.
     * - On other errors, prefers a different host first, then falls back to the next untried stream.
     */
    fun fallbackToNextStream(failedStream: StreamOption, httpCode: Int? = null): Boolean {
        val current = _detailState.value
        // The video that is on its way out: its links don't matter any more.
        if (current.switching == EpisodeSwitch.LINKS) return true
        val failedHost = runCatching { Uri.parse(failedStream.url).host?.lowercase().orEmpty() }.getOrDefault("")
        val updatedFailed = current.failedStreamUrls + failedStream.url
        val remaining = com.example.data.remote.QualityPlan.toWatch(current.streams).filter { it.url !in updatedFailed }
        // With an admin order, the next one in that order is tried.
        val planned = remaining.filter {
            it.playRank != null && com.example.data.remote.QualityPlan.watch(it) != com.example.data.remote.QualityPlan.Watch.NO &&
                !com.example.ui.components.PremiumAccess.isLocked(it)
        }.minByOrNull { it.playRank!! }

        // Always prefer a genuinely different CDN host first, then try remaining stream URLs
        val next = planned ?: remaining.firstOrNull { candidate ->
            val candidateHost = runCatching { Uri.parse(candidate.url).host?.lowercase().orEmpty() }.getOrDefault("")
            candidateHost.isNotBlank() && candidateHost != failedHost
        } ?: remaining.firstOrNull()

        return if (next != null) {
            _detailState.update {
                it.copy(
                    failedStreamUrls = updatedFailed,
                    selectedStream = next
                )
            }
            _toastMessage.value = "Switching server to ${next.label}…"
            true
        } else {
            _detailState.update { it.copy(failedStreamUrls = updatedFailed) }
            false
        }
    }

    fun selectCaptionTrack(track: CaptionTrack?) {
        _detailState.update { it.copy(selectedCaption = track) }
    }

    fun closeDetail() {
        com.example.ui.components.PipState.inAppMini = false
        detailJob?.cancel()
        streamJob?.cancel()
        _detailState.update { it.copy(selectedItem = null, switching = null) }
        com.example.data.remote.TrueSound.close()
    }

    /** Where the video on screen is now (for a dub switch to carry on from the same moment). */
    private var livePositionMs = 0L

    /** The player state before a dub switch, kept until the new language's video is ready. */
    private var dubSwitchFrom: DetailUiState? = null
    /** The language picked for it. */
    private var dubWanted = ""

    /** True once, right after a dub switch (so changing the language shows no full-screen ad). */
    private var dubSwitchAdSkip = false
    fun consumeDubSwitch(): Boolean = dubSwitchAdSkip.also { dubSwitchAdSkip = false }

    /**
     * Audio menu: another language of the title playing. Each dub is its own video, so it is loaded
     * like the title, but on the same screen: the player stays (full screen stays full screen), the
     * current video plays until the new one is ready, and the new one starts at the same moment.
     */
    fun switchDub(version: MediaItem) {
        val cur = _detailState.value
        val playing = cur.selectedItem ?: return
        if (cur.switching == EpisodeSwitch.LINKS) return
        if (playing.id == version.id && playing.source == version.source) return
        dubSwitchAdSkip = true
        dubWanted = com.example.data.remote.TitleVersions.languageOf(version)
        dubSwitchFrom = cur.takeIf { it.selectedStream != null }
        openMediaDetail(
            version,
            initialSeason = cur.selectedSeason,
            initialEpisode = cur.selectedEpisode,
            resumeMs = livePositionMs,
            keepPlaying = dubSwitchFrom
        )
        // Picked before anything played: its video begins in that language.
        if (dubSwitchFrom == null) com.example.ui.components.SoundPick.language = dubWanted
    }

    fun onPlaybackProgress(positionMs: Long, durationMs: Long) {
        val state = _detailState.value
        // Still the last episode's clock: it must not become the new one's place.
        if (state.switching != null) return
        if (positionMs > 0L) livePositionMs = positionMs
        val item = state.selectedItem ?: return
        if (durationMs <= 0L || positionMs < 3000L) return
        if (lastSavedProgressMs >= 0L && kotlin.math.abs(positionMs - lastSavedProgressMs) < 3_000L) return
        lastSavedProgressMs = positionMs
        viewModelScope.launch {
            libraryRepository.saveWatchProgress(
                item = item,
                season = state.selectedSeason,
                episode = state.selectedEpisode,
                positionMs = positionMs,
                durationMs = durationMs
            )
        }
    }

    fun toggleWatchlist(item: MediaItem) {
        val docId = sanitizeLocalDocId(item.id, item.title)
        val currentlyInList = (watchlistState.value as? UiState.Success)?.data
            ?.any { it.id == docId || it.contentId == item.id } == true
        viewModelScope.launch {
            val result = libraryRepository.toggleWatchlist(item, currentlyInList)
            result.onSuccess { added ->
                _toastMessage.value = if (added) "Added \"${item.title}\" to My List" else "Removed from My List"
            }.onFailure { err ->
                _toastMessage.value = com.example.data.remote.NetworkErrors.friendly(err, "Could not update watchlist")
            }
        }
    }

    fun removeHistoryItem(docId: String) {
        viewModelScope.launch {
            libraryRepository.removeHistoryItem(docId).onFailure { err ->
                _toastMessage.value = com.example.data.remote.NetworkErrors.friendly(err, "Could not remove history item")
            }
        }
    }

    fun clearAllHistory() {
        viewModelScope.launch {
            libraryRepository.clearAllHistory().onSuccess {
                _toastMessage.value = "Watch history cleared"
            }.onFailure { err ->
                _toastMessage.value = com.example.data.remote.NetworkErrors.friendly(err, "Could not clear history")
            }
        }
    }

    fun toggleReminder(item: MediaItem) {
        val docId = sanitizeLocalDocId(item.id, item.title)
        val booked = (remindersState.value as? UiState.Success)?.data
            ?.any { it.id == docId || it.contentId == item.id } == true
        viewModelScope.launch {
            libraryRepository.toggleReminder(item, booked).onSuccess { nowBooked ->
                _toastMessage.value = if (nowBooked) "Reminder set for ${item.title}" else "Reminder removed"
            }.onFailure { err ->
                _toastMessage.value = com.example.data.remote.NetworkErrors.friendly(err, "Could not update reminder")
            }
        }
    }

    fun checkApiStatus() {
        viewModelScope.launch {
            try {
                _apiStatus.value = apiClient.getStatus()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _apiStatus.value = ApiStatusInfo(
                    isOnline = false,
                    statusText = com.example.data.remote.NetworkErrors.friendly(e)
                )
            }
        }
    }

    private companion object {
        /** How many titles of Home get their links ready while the app is open. */
        const val HOME_AHEAD = 3
        /** How long Next stays locked at most once the new links are here. */
        private const val SWITCH_LIMIT_MS = 12_000L
        const val TAG = "CinePulseVM"
        const val STOP_TIMEOUT_MS = 5000L
    }
}

/** The links of a live channel, as the player takes them. */
internal fun com.example.data.remote.TvChannel.playOptions(): List<StreamOption> = sources.mapIndexed { i, src ->
    StreamOption(
        id = "tv_${id}_$i",
        label = "Live • ${src.quality} • Server ${i + 1}",
        quality = src.quality,
        url = src.url,
        format = when {
            src.url.contains(".mpd", ignoreCase = true) -> "DASH"
            src.url.contains(".mp4", ignoreCase = true) && !src.url.contains(".m3u8", ignoreCase = true) -> "MP4"
            else -> "HLS"
        },
        headers = buildMap {
            put("User-Agent", src.userAgent.ifBlank { MovieBoxDirectClient.CHROME_USER_AGENT })
            if (src.referer.isNotBlank()) put("Referer", src.referer)
        }
    )
}
