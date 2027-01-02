package com.example.tv

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.CinePulseDatabase
import com.example.data.local.HomeFeedDiskCache
import com.example.data.local.LocalLibraryRepository
import com.example.data.local.UserPreferences
import com.example.data.local.UserPreferencesRepository
import com.example.data.local.WatchHistoryItem
import com.example.data.local.WatchlistItem
import com.example.data.model.CaptionTrack
import com.example.data.model.ContentLanguage
import com.example.data.model.ContentSource
import com.example.data.model.HomeFeed
import com.example.data.model.MediaCategoryType
import com.example.data.model.MediaDetail
import com.example.data.model.MediaItem
import com.example.data.model.StreamOption
import com.example.data.model.isMovieLike
import com.example.data.model.isSeriesLike
import com.example.data.model.kind
import com.example.data.remote.CinePulseApiClient
import com.example.data.remote.ConsoleConfig
import com.example.data.remote.ConsoleSource
import com.example.data.remote.Server2Client
import com.example.data.remote.TitleVersions
import com.example.data.remote.TvChannel
import com.example.data.remote.TvChannels
import com.example.data.remote.TvHealth
import com.example.data.remote.TvOrder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface Load<out T> {
    data object Loading : Load<Nothing>
    data class Ready<T>(val data: T) : Load<T>
    data class Failed(val message: String) : Load<Nothing>
}

/** What the player is asked to play: a title's stream or a live TV channel. */
data class PlayRequest(
    val title: String,
    val streams: List<StreamOption>,
    val captions: List<CaptionTrack> = emptyList(),
    val item: MediaItem? = null,
    val season: Int = 0,
    val episode: Int = 0,
    val startPositionMs: Long = 0L,
    val isLive: Boolean = false,
    /** Live TV: the channel's number in the list (1, 2, 3 …), shown on screen and used by the remote. */
    val channelNumber: Int = 0,
    /** Asking for the same thing again starts it again. */
    val asked: Long = System.nanoTime()
)

/** What the other servers add while a title already plays. [done] = nobody is being asked any more. */
data class MoreLinks(
    val streams: List<StreamOption> = emptyList(),
    val captions: List<CaptionTrack> = emptyList(),
    val done: Boolean = true
)

data class DetailUi(
    val item: MediaItem,
    val detail: Load<MediaDetail> = Load.Loading,
    val isMovie: Boolean = true,
    val season: Int = 1,
    val streamLoading: Boolean = false,
    val streamError: String? = null,
    /** Every copy of this title (each dub, both servers); more than one shows the Audio row. */
    val versions: List<MediaItem> = emptyList()
)

/**
 * State for the TV app. All network, cache and library work goes through the shared :core
 * module — the same classes the phone app uses.
 */
class TvViewModel(app: Application) : AndroidViewModel(app) {

    private val api = CinePulseApiClient()

    // Server 3 plays in a web page, which the TV player doesn't have (see ConsoleSource.parse).
    init { com.example.data.remote.Server3Client.allowed = false }
    private val db = CinePulseDatabase.getInstance(app)
    private val library = LocalLibraryRepository(db.libraryDao())
    private val prefsRepo = UserPreferencesRepository(app)
    private val feedCache = HomeFeedDiskCache(app.filesDir)

    val preferences: StateFlow<UserPreferences> =
        prefsRepo.preferencesFlow.stateIn(viewModelScope, SharingStarted.Eagerly, UserPreferences())

    val history: StateFlow<List<WatchHistoryItem>> =
        library.observeHistory().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val watchlist: StateFlow<List<WatchlistItem>> =
        library.observeWatchlist().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Admin panel settings (maintenance, forced update, announcement, Server 2, TV playlist). */
    private val _console = MutableStateFlow<ConsoleConfig?>(null)
    val console: StateFlow<ConsoleConfig?> = _console.asStateFlow()

    private val _home = MutableStateFlow<Load<HomeFeed>>(Load.Loading)
    val home: StateFlow<Load<HomeFeed>> = _home.asStateFlow()

    private val _detail = MutableStateFlow<DetailUi?>(null)
    val detail: StateFlow<DetailUi?> = _detail.asStateFlow()

    private val _player = MutableStateFlow<PlayRequest?>(null)
    val player: StateFlow<PlayRequest?> = _player.asStateFlow()

    private val _search = MutableStateFlow<Load<List<MediaItem>>?>(null)
    val search: StateFlow<Load<List<MediaItem>>?> = _search.asStateFlow()

    private val _catalog = MutableStateFlow<Map<String, Load<List<MediaItem>>>>(emptyMap())
    val catalog: StateFlow<Map<String, Load<List<MediaItem>>>> = _catalog.asStateFlow()

    private val _channels = MutableStateFlow<Load<List<TvChannel>>>(Load.Loading)
    val channels: StateFlow<Load<List<TvChannel>>> = _channels.asStateFlow()
    private val _channelCheck = MutableStateFlow("")
    /** "Checking channels 40 of 210" while they are being tested, else empty. */
    val channelCheck: StateFlow<String> = _channelCheck.asStateFlow()
    private var channelJob: Job? = null
    private var groupJob: Job? = null
    @Volatile private var allChannels: List<TvChannel> = emptyList()
    private var channelsAt = 0L

    private val _more = MutableStateFlow(MoreLinks())
    val more: StateFlow<MoreLinks> = _more.asStateFlow()

    private var playJob: Job? = null
    private var moreJob: Job? = null
    private var homeJob: Job? = null
    private var detailJob: Job? = null
    private var searchJob: Job? = null

    init {
        Server2Client.cacheDir = app.filesDir
        com.example.data.remote.TitleEdits.init(app.filesDir)
        com.example.data.remote.Waiting.init(app.filesDir)
        com.example.data.remote.ConsoleSource.cacheDir = app.filesDir
        com.example.data.remote.VideoFirst.init(app.filesDir)
        viewModelScope.launch {
            refreshConsole()
            loadHome()
        }
    }

    private var consoleAt = 0L
    private var consoleJob: Job? = null
    private var serversSeen = ""

    /** Which servers are on, and with which links: when the admin changes one, the lists are made again. */
    private fun serversNow(): String = listOf(
        Server2Client.baseUrl, com.example.data.remote.Server6Client.enabled, com.example.data.remote.Server7Client.enabled,
        com.example.data.remote.ApiServers.all.filter { it.works }.map { "${it.n} ${it.link} ${it.news}" }
    ).toString()

    val updater = TvUpdater(getApplication())
    private var updateAt = 0L
    /** "Later" holds until the app is started again. */
    val updateHidden = MutableStateFlow(false)
    /** What Settings says after "Check for updates". */
    val updateNote = MutableStateFlow("")

    fun lookForUpdate() = viewModelScope.launch {
        updateNote.value = "Checking…"
        val ok = updater.check()
        updateNote.value = if (!ok) "Couldn't check. Try again in a moment." else if (updater.update.value == null) "You have the newest version" else ""
        if (updater.update.value != null) updateHidden.value = false
    }

    fun downloadUpdate() = viewModelScope.launch { updater.download() }

    suspend fun refreshConsole() {
        consoleAt = System.currentTimeMillis()
        val fetched = runCatching { ConsoleSource.fetch() }.getOrNull() ?: return
        _console.value = ConsoleSource.parse(fetched.json, ConsoleSource.Platform.TV) ?: return
        val now = serversNow()
        val changed = serversSeen.isNotEmpty() && now != serversSeen
        serversSeen = now
        // Channels added, changed or hidden in the Admin panel reach the Live TV list as soon as the settings are here.
        if (allChannels.isNotEmpty()) {
            val base = TvChannels.load(getApplication<Application>())
            setAll(TvChannels.applyOverrides(base) + TvChannels.applyOverrides(worldChannels))
            showChannels()
        }
        if (changed) {
            loadHome(force = true)
            _catalog.value.keys.forEach { loadCatalog(it, force = true) }
        }
    }

    /** While the app is on screen the Admin settings are read again every few minutes, like on the phone. */
    fun onScreen(on: Boolean) {
        consoleJob?.cancel()
        if (!on) return
        consoleJob = viewModelScope.launch {
            while (true) {
                if (System.currentTimeMillis() - consoleAt >= 2 * 60_000L) refreshConsole()
                runCatching { api.checkMovieBox() }
                if (System.currentTimeMillis() - updateAt >= 6 * 3_600_000L && updater.check()) updateAt = System.currentTimeMillis()
                kotlinx.coroutines.delay(5 * 60_000L)
            }
        }
    }

    private fun feedKey(p: UserPreferences) = "tv:${p.source.apiValue}:${p.language.code}:${p.safeMode}"

    /** One poster per title in every row; the other copies are picked on the detail page. */
    private fun folded(f: HomeFeed) = f.copy(
        banners = TitleVersions.collapse(f.banners),
        sections = f.sections.map { it.copy(items = TitleVersions.collapse(it.items)) },
        trendingItems = TitleVersions.collapse(f.trendingItems),
        upcomingItems = TitleVersions.collapse(f.upcomingItems)
    )

    fun loadHome(force: Boolean = false) {
        homeJob?.cancel()
        homeJob = viewModelScope.launch {
            var p = prefsRepo.preferencesFlow.first()
            // A server that can't play on a TV was chosen before: all of them instead.
            if (p.source in setOf(ContentSource.BDHD, ContentSource.MOVIENEST, ContentSource.RTALLY)) {
                prefsRepo.setSource(ContentSource.ALL)
                p = p.copy(source = ContentSource.ALL)
            }
            val key = feedKey(p)
            if (!force) {
                runCatching { feedCache.read(key) }.getOrNull()?.takeIf { it.sections.isNotEmpty() }?.let {
                    _home.value = Load.Ready(folded(it))
                }
            }
            if (_home.value !is Load.Ready) _home.value = Load.Loading
            try {
                val feed = withApiNews(api.getHome(p.source, p.language, p.safeMode, force), p)
                _home.value = Load.Ready(folded(feed))
                runCatching { feedCache.write(key, feed) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (_home.value !is Load.Ready) {
                    _home.value = Load.Failed(e.message ?: "Couldn't load. Check the internet and try again.")
                }
            }
        }
    }

    /** New titles of the API servers the admin added (only those with a list of new titles). */
    private suspend fun withApiNews(feed: HomeFeed, p: UserPreferences): HomeFeed {
        if (p.source != ContentSource.ALL) return feed
        val news = kotlinx.coroutines.withTimeoutOrNull(6_000L) { runCatching { com.example.data.remote.ApiServers.newest() }.getOrNull() }.orEmpty()
            .filterNot { com.example.data.remote.CinePulseJsonParser.isAdult(it) }
        return if (news.isEmpty()) feed
        else feed.copy(sections = listOf(com.example.data.model.HomeSection("api_new", "Just added", news.take(40))) + feed.sections)
    }

    private val catalogPage = HashMap<String, Int>()
    private val catalogJobs = HashMap<String, Job>()

    /** Movies / Series / Anime pages: [kind] is "movies", "tv", "anime" or "drama". */
    fun loadCatalog(kind: String, force: Boolean = false) {
        if (!force && _catalog.value[kind] is Load.Ready) return
        catalogJobs[kind]?.cancel()
        _catalog.update { it + (kind to Load.Loading) }
        catalogJobs[kind] = viewModelScope.launch {
            val p = prefsRepo.preferencesFlow.first()
            val list = (1..2).map { page -> async { catalogOf(p, kind, page) } }.flatMap { it.await() }
            catalogPage[kind] = 2
            _catalog.update {
                it + (kind to if (list.isEmpty()) Load.Failed("Nothing here yet. Check the internet and try again.") else Load.Ready(TitleVersions.collapse(list.distinctBy(::idOf))))
            }
        }
    }

    /** The end of the grid is near: the next page of every server is added under it. */
    fun moreCatalog(kind: String) {
        val now = (_catalog.value[kind] as? Load.Ready)?.data ?: return
        if (catalogJobs[kind]?.isActive == true) return
        val page = (catalogPage[kind] ?: 2) + 1
        if (page > 40) return
        catalogJobs[kind] = viewModelScope.launch {
            val p = prefsRepo.preferencesFlow.first()
            val fresh = catalogOf(p, kind, page)
            catalogPage[kind] = if (fresh.isEmpty()) 41 else page
            // What is on screen keeps its place; only titles that aren't there yet come after it.
            val have = now.mapTo(HashSet()) { TitleVersions.key(it.title) + "|" + it.year.take(4) }
            val add = TitleVersions.collapse(fresh.distinctBy(::idOf)).filter { have.add(TitleVersions.key(it.title) + "|" + it.year.take(4)) }
            if (add.isNotEmpty()) _catalog.update { it + (kind to Load.Ready(now + add)) }
        }
    }

    private fun idOf(m: MediaItem) = m.source.lowercase() + ":" + m.id

    /** One page of a kind from the chosen server, or from all of them taken in turn. */
    private suspend fun catalogOf(p: UserPreferences, kind: String, page: Int): List<MediaItem> = coroutineScope {
        val lists: List<suspend () -> List<MediaItem>> =
            if (p.source != ContentSource.ALL) listOf({ api.filterCatalog(p.source, kind, "", "", page, p.safeMode, p.language.code) })
            else listOf(
                // MovieBox itself: the mixed list of "All" has music and other clips between the films.
                { api.filterCatalog(ContentSource.MOVIEBOX, kind, "", "", page, p.safeMode, p.language.code) },
                { if (Server2Client.enabled) api.filterCatalog(ContentSource.MOVIELINKBD, kind, "", "", page, p.safeMode, p.language.code).filter { it.source.equals(Server2Client.SOURCE, true) } else emptyList() },
                { if (com.example.data.remote.Server6Client.enabled) com.example.data.remote.Server6Client.catalog(kind, page) else emptyList() },
                { if (com.example.data.remote.Server7Client.enabled) com.example.data.remote.Server7Client.catalog(kind, page) else emptyList() }
            )
        val got = lists.map { load -> async { kotlinx.coroutines.withTimeoutOrNull(12_000L) { runCatching { load() }.getOrNull() }.orEmpty() } }.map { it.await() }
        buildList {
            for (i in 0 until (got.maxOfOrNull { it.size } ?: 0)) got.forEach { l -> l.getOrNull(i)?.let(::add) }
        }.filter { m ->
            !com.example.data.remote.Waiting.isAdult(m) && when (kind) {
                "movies" -> m.kind == com.example.data.model.ContentKind.MOVIE
                "tv" -> m.isSeriesLike && m.kind != com.example.data.model.ContentKind.ANIME
                "anime" -> m.kind == com.example.data.model.ContentKind.ANIME
                else -> true
            }
        }
    }

    fun search(query: String) {
        searchJob?.cancel()
        val q = query.trim()
        if (q.length < 2) {
            _search.value = null
            return
        }
        searchJob = viewModelScope.launch {
            _search.value = Load.Loading
            val p = prefsRepo.preferencesFlow.first()
            _search.value = try {
                Load.Ready(api.search(q, 1, p.source, p.safeMode, p.language.code))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Load.Failed(e.message ?: "Search failed.")
            }
        }
    }

    private var versionsJob: Job? = null

    /** Opens a title. [versions] keeps the language list when switching between copies of one title. */
    fun openDetail(item: MediaItem, versions: List<MediaItem> = emptyList()) {
        detailJob?.cancel()
        _detail.value = DetailUi(item = item, isMovie = item.mediaType == MediaCategoryType.MOVIE, versions = versions)
        if (versions.isEmpty()) {
            versionsJob?.cancel()
            versionsJob = viewModelScope.launch {
                val p = prefsRepo.preferencesFlow.first()
                // Same lookup as the phone: search by the plain name and by the name before a subtitle.
                val names = listOf(TitleVersions.searchName(item.title), TitleVersions.mainName(item.title)).filter { it.length >= 2 }.distinct()
                names.map { n -> async { runCatching { api.searchAllCopies(n, 1, ContentSource.ALL, p.safeMode, p.language.code) }.getOrDefault(emptyList()) } }
                    .forEach { TitleVersions.remember(it.await()) }
                TitleVersions.remember(runCatching { api.languageCopies(item, p.safeMode, p.language.code) }.getOrDefault(emptyList()))
                val found = TitleVersions.of(item)
                _detail.update { if (it != null && it.item.id == item.id) it.copy(versions = found) else it }
                detailJob?.join()
                fillSeasons(item.id, found, p)
            }
        }
        detailJob = viewModelScope.launch {
            val p = prefsRepo.preferencesFlow.first()
            try {
                val d = api.getDetails(item, p.safeMode, p.language.code)
                val isMovie = d.seasons.isEmpty() && d.item.mediaType == MediaCategoryType.MOVIE
                _detail.update {
                    it?.copy(
                        item = d.item,
                        detail = Load.Ready(d),
                        isMovie = isMovie,
                        season = d.seasons.firstOrNull()?.seasonNumber ?: 1
                    )
                }
                // The links are looked up while the page is being read, so Play starts at once.
                kotlinx.coroutines.delay(600)
                val saved = history.value.firstOrNull { it.contentId == item.id }
                val se = if (isMovie) 0 else saved?.season ?: d.seasons.firstOrNull()?.seasonNumber ?: 1
                val ep = if (isMovie) 0 else saved?.episode ?: d.seasons.firstOrNull()?.episodes?.firstOrNull()?.episode ?: 1
                launch { runCatching { api.getStreams(d.item, isMovie, se, ep, p.language.code, fast = true) } }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _detail.update { it?.copy(detail = Load.Failed(e.message ?: "Couldn't load details.")) }
            }
        }
    }

    /** MovieBox doesn't list the episodes of a new series yet: the ones another server has are shown. */
    private suspend fun fillSeasons(id: String, copies: List<MediaItem>, p: UserPreferences) {
        fun open(): MediaDetail? = _detail.value?.takeIf { it.item.id == id && !it.isMovie }?.let { (it.detail as? Load.Ready)?.data }
        if (open()?.seasons?.isEmpty() != true) return
        for (c in copies.filter { it.id != id && it.isSeriesLike }.take(4)) {
            val seasons = runCatching { api.getDetails(c, p.safeMode, p.language.code).seasons }.getOrDefault(emptyList())
            if (seasons.none { it.episodes.isNotEmpty() }) continue
            val now = open() ?: return
            _detail.update { it?.copy(detail = Load.Ready(now.copy(seasons = seasons)), season = seasons.first().seasonNumber) }
            return
        }
    }

    fun closeDetail() {
        detailJob?.cancel()
        versionsJob?.cancel()
        playJob?.cancel()
        _detail.value = null
    }

    fun selectSeason(season: Int) = _detail.update { it?.copy(season = season) }

    /**
     * Every server and every API server is asked at the same moment and the first right video plays
     * (see QuickRace). The others' links join the player's list while it plays.
     */
    fun play(item: MediaItem, isMovie: Boolean, season: Int, episode: Int, startPositionMs: Long = 0L, again: Boolean = false) {
        playJob?.cancel()
        moreJob?.cancel()
        playJob = viewModelScope.launch {
            _detail.update { it?.copy(streamLoading = true, streamError = null) }
            val lang = prefsRepo.preferencesFlow.first().language.code
            var trouble: Throwable? = null
            suspend fun ask(fast: Boolean, fresh: Boolean = false): Pair<List<StreamOption>, List<CaptionTrack>> = try {
                val (l, c) = api.getStreams(item, isMovie, season, episode, lang, forceRefresh = fresh, fast = fast)
                TvOrder.of(item, l) to c
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                trouble = e
                emptyList<StreamOption>() to emptyList()
            }
            var (streams, captions) = ask(fast = true, fresh = again)
            var everyone = false
            if (streams.isEmpty()) {
                // Nobody was quick: everyone is heard out once more, with new links.
                val all = ask(fast = false, fresh = true)
                streams = all.first; captions = all.second; everyone = true
            }
            // The page's own links belong to its first episode.
            if (streams.isEmpty() && (isMovie || episode <= 1)) streams = TvOrder.of(item, (_detail.value?.detail as? Load.Ready)?.data?.streams.orEmpty())
            if (streams.isEmpty()) {
                _detail.update {
                    it?.copy(streamLoading = false, streamError = when {
                        trouble is java.io.IOException -> "Couldn't reach the servers. Check the internet and try again."
                        isMovie -> "No video for this title on Cinedor right now. Please try again later."
                        else -> "No video for S$season E$episode on Cinedor right now. Try another episode, or come back later."
                    })
                }
                return@launch
            }
            _detail.update { it?.copy(streamLoading = false) }
            val name = TitleVersions.displayTitle(item.title)
            _more.value = MoreLinks(done = everyone)
            _player.value = PlayRequest(if (isMovie) name else "$name · S$season E$episode", streams, captions, item, season, episode, startPositionMs)
            if (!everyone) moreJob = viewModelScope.launch {
                // The video gets the internet to itself while it starts.
                kotlinx.coroutines.delay(1_500)
                val all = ask(fast = false)
                _more.value = MoreLinks(all.first, all.second, done = true)
            }
        }
    }

    /** The episode after [season] / [episode] from the open title's seasons, or null at the last one. */
    private fun nextEpisode(season: Int, episode: Int): Pair<Int, Int>? {
        val seasons = ((_detail.value?.detail as? Load.Ready)?.data?.seasons).orEmpty().sortedBy { it.seasonNumber }
        val cur = seasons.firstOrNull { it.seasonNumber == season } ?: return null
        val eps = cur.episodes.map { it.episode }.sorted()
        eps.firstOrNull { it > episode }?.let { return season to it }
        val nextSeason = seasons.firstOrNull { it.seasonNumber > season && it.episodes.isNotEmpty() } ?: return null
        return nextSeason.seasonNumber to nextSeason.episodes.minOf { it.episode }
    }

    /** "S1 E4": the episode after the one that plays, or "" at the last one (and for a film). */
    fun nextLabel(req: PlayRequest): String =
        if (req.item == null || req.season <= 0) "" else nextEpisode(req.season, req.episode)?.let { (s, e) -> "S$s E$e" }.orEmpty()

    /** A video sent from the Cinedor phone app on the same Wi-Fi: plays right away. */
    fun playCast(c: LanReceiver.Cast) {
        _playerMenu.value = false
        playJob?.cancel(); moreJob?.cancel()
        _more.value = MoreLinks()
        _player.value = PlayRequest(c.title, c.streams, c.captions, null, startPositionMs = c.positionMs)
    }

    /** Plays the next episode of the series that is playing. */
    fun playNext() {
        val req = _player.value ?: return
        val item = req.item ?: return
        val (s, e) = nextEpisode(req.season, req.episode) ?: return
        _detail.update { it?.copy(season = s) }
        play(item, false, s, e)
    }

    // ---- The player's options panel (quality, next episode): opened with Up or Menu on the remote.
    private val _playerMenu = MutableStateFlow(false)
    val playerMenu: StateFlow<Boolean> = _playerMenu.asStateFlow()
    fun setPlayerMenu(open: Boolean) { _playerMenu.value = open }

    /** Continue Watching: opens the title and resumes from the saved position. */
    fun resume(h: WatchHistoryItem) {
        val item = h.toMediaItem()
        openDetail(item)
        val isMovie = h.mediaType == MediaCategoryType.MOVIE.wireValue
        play(item, isMovie, if (isMovie) 0 else h.season, if (isMovie) 0 else h.episode, h.positionMs)
    }

    /** Play on Home's big picture: goes on where it was left, or starts the film or the first episode. */
    fun playNow(item: MediaItem) {
        history.value.firstOrNull { it.contentId == item.id && it.progressFraction in 0.02f..0.95f }?.let { resume(it); return }
        openDetail(item)
        if (item.mediaType == MediaCategoryType.MOVIE) return play(item, true, 0, 0)
        viewModelScope.launch {
            // Which episode is the first is known once the page is ready.
            val page = _detail.first { it == null || it.item.id != item.id || it.detail !is Load.Loading } ?: return@launch
            if (page.item.id != item.id || page.streamLoading || _player.value != null) return@launch
            val season = (page.detail as? Load.Ready)?.data?.seasons?.firstOrNull { it.seasonNumber == page.season }
            if (page.isMovie) play(page.item, true, 0, 0) else play(page.item, false, page.season, season?.episodes?.firstOrNull()?.episode ?: 1)
        }
    }

    /** Channel up / down goes through the list the channel was picked from (Sports stays in Sports). */
    private var zapKeys: List<String> = emptyList()

    fun playChannel(channel: TvChannel, from: List<TvChannel>) {
        zapKeys = from.map { it.id }
        playChannel(channel)
    }

    fun playChannel(channel: TvChannel) {
        val streams = channel.sources.mapIndexed { i, s ->
            StreamOption(
                id = "${channel.id}_$i",
                label = s.quality.ifBlank { "Source ${i + 1}" },
                quality = s.quality,
                url = s.url,
                format = if (s.url.contains(".m3u8", true)) "HLS" else "",
                headers = buildMap {
                    if (s.userAgent.isNotBlank()) put("User-Agent", s.userAgent)
                    if (s.referer.isNotBlank()) put("Referer", s.referer)
                }
            )
        }
        if (streams.isEmpty()) return
        val number = numberOf(channel)
        currentChannelId = channel.id
        playJob?.cancel(); moreJob?.cancel()
        _more.value = MoreLinks()
        _player.value = PlayRequest(channel.name, streams, isLive = true, channelNumber = number)
        if (number > 0) showBanner("$number  ·  ${channel.name}")
    }

    // ---- Remote control while a live channel plays: CH+/CH-, up/down, or type the channel number.
    private val _channelInput = MutableStateFlow("")
    val channelInput: StateFlow<String> = _channelInput.asStateFlow()
    private val _channelBanner = MutableStateFlow<String?>(null)
    val channelBanner: StateFlow<String?> = _channelBanner.asStateFlow()
    private var currentChannelId = ""
    private var zapJob: Job? = null
    private var bannerJob: Job? = null
    /** Set by the player screen: true while its on-screen controls are showing. */
    @Volatile var playerControlsVisible = false

    private fun showBanner(text: String) {
        _channelBanner.value = text
        bannerJob?.cancel()
        bannerJob = viewModelScope.launch { kotlinx.coroutines.delay(3_000); _channelBanner.value = null }
    }

    private fun zap(delta: Int) {
        val every = (_channels.value as? Load.Ready)?.data.orEmpty()
        if (every.isEmpty()) return
        val byId = every.associateBy { it.id }
        // Channels that didn't answer are skipped.
        val list = zapKeys.mapNotNull { byId[it] }.ifEmpty { every }.let { l -> l.filter { it.id == currentChannelId || !TvHealth.isDown(it) }.ifEmpty { l } }
        val cur = list.indexOfFirst { it.id == currentChannelId }.takeIf { it >= 0 } ?: if (delta > 0) -1 else 0
        playChannel(list[((cur + delta) % list.size + list.size) % list.size])
    }

    private fun typeDigit(d: Int) {
        _channelInput.value = (_channelInput.value + d).takeLast(4)
        zapJob?.cancel()
        zapJob = viewModelScope.launch { kotlinx.coroutines.delay(1_800); confirmChannelInput() }
    }

    private fun confirmChannelInput() {
        zapJob?.cancel()
        val n = _channelInput.value.toIntOrNull()
        _channelInput.value = ""
        val list = allChannels
        when {
            n == null -> Unit
            n in 1..list.size -> playChannel(list[n - 1])
            else -> showBanner("No channel $n")
        }
    }

    /** Remote / keyboard keys while a live channel is playing. Returns true when the key was used. */
    fun onPlayerKey(keyCode: Int): Boolean {
        val req = _player.value ?: return false
        if (!req.isLive) {
            if (_playerMenu.value) return false
            return when (keyCode) {
                android.view.KeyEvent.KEYCODE_MENU, android.view.KeyEvent.KEYCODE_SETTINGS -> { _playerMenu.value = true; true }
                android.view.KeyEvent.KEYCODE_DPAD_UP -> if (!playerControlsVisible) { _playerMenu.value = true; true } else false
                else -> false
            }
        }
        return when (keyCode) {
            android.view.KeyEvent.KEYCODE_CHANNEL_UP, android.view.KeyEvent.KEYCODE_PAGE_UP -> { zap(+1); true }
            android.view.KeyEvent.KEYCODE_CHANNEL_DOWN, android.view.KeyEvent.KEYCODE_PAGE_DOWN -> { zap(-1); true }
            android.view.KeyEvent.KEYCODE_DPAD_UP -> if (!playerControlsVisible) { zap(+1); true } else false
            android.view.KeyEvent.KEYCODE_DPAD_DOWN -> if (!playerControlsVisible) { zap(-1); true } else false
            in android.view.KeyEvent.KEYCODE_0..android.view.KeyEvent.KEYCODE_9 -> { typeDigit(keyCode - android.view.KeyEvent.KEYCODE_0); true }
            in android.view.KeyEvent.KEYCODE_NUMPAD_0..android.view.KeyEvent.KEYCODE_NUMPAD_9 -> { typeDigit(keyCode - android.view.KeyEvent.KEYCODE_NUMPAD_0); true }
            android.view.KeyEvent.KEYCODE_DPAD_CENTER, android.view.KeyEvent.KEYCODE_ENTER, android.view.KeyEvent.KEYCODE_NUMPAD_ENTER ->
                if (_channelInput.value.isNotEmpty()) { confirmChannelInput(); true } else false
            else -> false
        }
    }

    fun closePlayer() {
        playJob?.cancel(); moreJob?.cancel()
        _detail.update { it?.copy(streamLoading = false) }
        _player.value = null
        _playerMenu.value = false
        _channelInput.value = ""
        _channelBanner.value = null
        playerControlsVisible = false
    }

    fun saveProgress(req: PlayRequest, positionMs: Long, durationMs: Long) {
        val item = req.item ?: return
        if (req.isLive || durationMs <= 0L) return
        viewModelScope.launch {
            library.saveWatchProgress(item, req.season.coerceAtLeast(1), req.episode.coerceAtLeast(1), positionMs, durationMs)
        }
    }

    fun toggleWatchlist(item: MediaItem) {
        val inList = watchlist.value.any { it.contentId == item.id || it.title == item.title }
        viewModelScope.launch { library.toggleWatchlist(item, inList) }
    }

    /** The world's free channels, with their logos. */
    @Volatile private var worldChannels: List<TvChannel> = emptyList()

    /** A channel's number is its place in the full list: it stays the same while channels are tested and sorted. */
    private fun setAll(list: List<TvChannel>) {
        allChannels = list.distinctBy { it.id }
        channelNumbers = HashMap<String, Int>().apply { allChannels.forEachIndexed { i, c -> put(c.id, i + 1) } }
    }
    @Volatile private var channelNumbers: Map<String, Int> = emptyMap()
    fun numberOf(channel: TvChannel): Int = channelNumbers[channel.id] ?: 0

    @Volatile private var shownAt = 0L

    /** Every channel the phone app has. The always live ones first, then those on air now, the untested, and the offline ones last. */
    private suspend fun showChannels(now: Boolean = true) {
        val t = System.currentTimeMillis()
        if (!now && t - shownAt < 2_500) return
        shownAt = t
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            val ctx = getApplication<Application>()
            TvHistory.load(ctx)
            val known = TvHealth.applyKnown(ctx, allChannels)
            TvHistory.note(known)
            TvHistory.save(ctx, now)
            val sorted = sortedByAir(known)
            if (sorted.isNotEmpty()) _channels.value = Load.Ready(sorted)
        }
    }

    private var restJob: Job? = null

    /**
     * While the Live TV page is open and nothing plays, the channels that were never tested are tested
     * too, a few at a time, so the ones on air come up by themselves.
     */
    fun onLivePage(open: Boolean) {
        restJob?.cancel()
        if (!open || !TvHealth.enabled) return
        val ctx = getApplication<Application>()
        restJob = viewModelScope.launch(kotlinx.coroutines.Dispatchers.Default) {
            while (true) {
                kotlinx.coroutines.delay(1_500)
                if (channelJob?.isActive == true || groupJob?.isActive == true || _player.value != null) continue
                val rest = allChannels.filter { !TvHealth.isUp(it) && !TvHealth.isDown(it) }
                // Nothing answered so far: the internet is off, so a test would say nothing about the channels.
                if (rest.isEmpty() || allChannels.none { TvHealth.isUp(it) }) { kotlinx.coroutines.delay(20_000); continue }
                TvHealth.checkMore(ctx, rest.take(48), every = 48) { _, _ -> showChannels() }
            }
        }
    }

    /** The group being looked at is tested first. */
    private var watchedGroup = ""
    fun checkGroup(group: String) {
        groupJob?.cancel()
        watchedGroup = group
        if (group !in TvChannels.groups || group == "All") return
        val ctx = getApplication<Application>()
        groupJob = viewModelScope.launch(kotlinx.coroutines.Dispatchers.Default) {
            kotlinx.coroutines.delay(500)
            TvHealth.checkMore(ctx, allChannels.filter { group in it.tags }, every = 6) { done, total -> showChannels(done == total) }
        }
    }

    fun loadChannels(force: Boolean = false) {
        if (channelJob?.isActive == true) return
        if (!force && _channels.value is Load.Ready && System.currentTimeMillis() - channelsAt < 60 * 60_000L) {
            viewModelScope.launch { showChannels() }
            return
        }
        if (_channels.value !is Load.Ready) _channels.value = Load.Loading
        channelJob = viewModelScope.launch {
            val ctx = getApplication<Application>()
            try {
                val loaded = TvChannels.load(ctx, force)
                val base = runCatching { TvChannels.withLogos(ctx, loaded) }.getOrDefault(loaded)
                // (Read anew: the Admin settings may have come while the logos were being fetched.)
                setAll(TvChannels.load(ctx) + TvChannels.applyOverrides(worldChannels))
                showChannels()
                // The rest of the world's free channels, the same ones as on the phone, join by themselves.
                launch {
                    val world = runCatching { com.example.data.remote.WorldTv.load(ctx, loaded) }.getOrDefault(emptyList())
                    if (world.isNotEmpty()) {
                        worldChannels = runCatching { TvChannels.withLogos(ctx, world, usual = false) }.getOrDefault(world)
                        setAll(TvChannels.load(ctx) + TvChannels.applyOverrides(worldChannels))
                        showChannels()
                        if (watchedGroup.isNotEmpty()) checkGroup(watchedGroup)
                    }
                }
                // Tested from this TV and its own internet. Answers from last time count until the new test is done.
                TvHealth.testAgain()
                TvHealth.check(ctx, base, every = 10) { done, total, _ ->
                    showChannels(done == total)
                    _channelCheck.value = if (done < total) "Checking channels  $done of $total" else ""
                }
                channelsAt = System.currentTimeMillis()
                showChannels()
                if (allChannels.isEmpty()) _channels.value = Load.Failed("Couldn't load channels. Check the internet and try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (_channels.value !is Load.Ready) _channels.value = Load.Failed(e.message ?: "Couldn't load channels.")
            } finally {
                _channelCheck.value = ""
            }
        }
    }

    fun setSource(s: ContentSource) = viewModelScope.launch {
        prefsRepo.setSource(s); _catalog.value = emptyMap(); loadHome(force = true)
    }

    fun setLanguage(l: ContentLanguage) = viewModelScope.launch {
        prefsRepo.setLanguage(l); _catalog.value = emptyMap(); loadHome(force = true)
    }

    fun setSafeMode(on: Boolean) = viewModelScope.launch {
        prefsRepo.setSafeMode(on); _catalog.value = emptyMap(); loadHome(force = true)
    }
}

/** Always live, live now, not tested yet, offline (the one seen last first). Each is read once: the tests go on meanwhile. */
fun sortedByAir(list: List<TvChannel>): List<TvChannel> =
    list.map { Triple(it, TvHistory.info(it).state, TvHistory.lastUp(it.id)) }
        .sortedWith(compareBy({ it.second }, { if (it.second == OnAir.OFFLINE) -it.third else 0L })).map { it.first }

fun WatchHistoryItem.toMediaItem() = MediaItem(
    id = contentId,
    title = title,
    posterUrl = posterUrl,
    mediaType = MediaCategoryType.fromRaw(mediaType),
    source = source
)

fun WatchlistItem.toMediaItem() = MediaItem(
    id = contentId,
    title = title,
    posterUrl = posterUrl,
    mediaType = MediaCategoryType.fromRaw(mediaType),
    source = source,
    year = year,
    rating = rating,
    languageBadge = languageBadge
)
