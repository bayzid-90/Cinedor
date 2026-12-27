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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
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
    /** A series: the episode after this one ("S1 E4"), or "" at the last one. */
    val nextLabel: String = ""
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

    // Server 3 plays in a web page, which the TV player doesn't have: keep it out of the TV app.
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

    private var homeJob: Job? = null
    private var detailJob: Job? = null
    private var searchJob: Job? = null

    init {
        Server2Client.cacheDir = app.filesDir
        com.example.data.remote.TitleEdits.init(app.filesDir)
        com.example.data.remote.Waiting.init(app.filesDir)
        com.example.data.remote.ConsoleSource.cacheDir = app.filesDir
        viewModelScope.launch {
            refreshConsole()
            loadHome()
        }
    }

    suspend fun refreshConsole() {
        val fetched = runCatching { ConsoleSource.fetch() }.getOrNull() ?: return
        _console.value = ConsoleSource.parse(fetched.json, ConsoleSource.Platform.TV)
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
            val p = prefsRepo.preferencesFlow.first()
            val key = feedKey(p)
            if (!force) {
                runCatching { feedCache.read(key) }.getOrNull()?.takeIf { it.sections.isNotEmpty() }?.let {
                    _home.value = Load.Ready(folded(it))
                }
            }
            if (_home.value !is Load.Ready) _home.value = Load.Loading
            try {
                val feed = api.getHome(p.source, p.language, p.safeMode, force)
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

    /** Movies / Series / Anime pages: [kind] is "movies", "tv", "anime" or "drama". */
    fun loadCatalog(kind: String, force: Boolean = false) {
        if (!force && _catalog.value[kind] is Load.Ready) return
        _catalog.update { it + (kind to Load.Loading) }
        viewModelScope.launch {
            val p = prefsRepo.preferencesFlow.first()
            val result = runCatching {
                (1..2).flatMap { page ->
                    runCatching { api.filterCatalog(p.source, kind, "", "", page, p.safeMode, p.language.code) }
                        .getOrDefault(emptyList())
                }.distinctBy { it.source + it.id + it.title }
                    .filter { m ->
                        when (kind) {
                            "movies" -> m.kind == com.example.data.model.ContentKind.MOVIE
                            "tv" -> m.isSeriesLike && m.kind != com.example.data.model.ContentKind.ANIME
                            "anime" -> m.kind == com.example.data.model.ContentKind.ANIME
                            else -> true
                        }
                    }
            }
            _catalog.update {
                it + (kind to result.fold(
                    onSuccess = { list -> if (list.isEmpty()) Load.Failed("Nothing here yet.") else Load.Ready(TitleVersions.collapse(list)) },
                    onFailure = { e -> Load.Failed(e.message ?: "Couldn't load.") }
                ))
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
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _detail.update { it?.copy(detail = Load.Failed(e.message ?: "Couldn't load details.")) }
            }
        }
    }

    fun closeDetail() {
        detailJob?.cancel()
        _detail.value = null
    }

    fun selectSeason(season: Int) = _detail.update { it?.copy(season = season) }

    /** Finds streams for the title (or episode) and opens the player. */
    fun play(item: MediaItem, isMovie: Boolean, season: Int, episode: Int, startPositionMs: Long = 0L) {
        viewModelScope.launch {
            _detail.update { it?.copy(streamLoading = true, streamError = null) }
            val p = prefsRepo.preferencesFlow.first()
            try {
                val (streams, captions) = api.getStreams(item, isMovie, season, episode, p.language.code)
                val fallback = (_detail.value?.detail as? Load.Ready)?.data?.streams.orEmpty()
                val list = streams.ifEmpty { fallback }
                if (list.isEmpty()) {
                    _detail.update {
                        it?.copy(
                            streamLoading = false,
                            streamError = if (isMovie) "No playable stream yet for this title."
                            else "No stream found for S$season E$episode. Try another episode."
                        )
                    }
                    return@launch
                }
                // The TV player plays files and HLS only: web-page players (Cinedor 4 / 5) are left out, and so
                // are Server 4's files (they can't be streamed, only downloaded on the phone).
                val playable = list.filter { s ->
                    s.url.isNotBlank() && !s.format.equals(com.example.data.remote.Server3Client.FORMAT_WEB, true) &&
                        !s.format.equals("EMBED", true) && !s.format.equals(com.example.data.remote.Server4Client.FORMAT_PAGE, true) &&
                        !Regex("Server\\s*4\\b", RegexOption.IGNORE_CASE).containsMatchIn(s.label)
                }
                if (playable.isEmpty()) {
                    _detail.update { it?.copy(streamLoading = false, streamError = "This version can't be streamed. Pick another language, or download it in the Cinedor phone app.") }
                    return@launch
                }
                _detail.update { it?.copy(streamLoading = false) }
                val name = TitleVersions.displayTitle(item.title)
                val title = if (isMovie) name else "$name · S$season E$episode"
                val next = if (isMovie) null else nextEpisode(season, episode)
                _player.value = PlayRequest(title, playable, captions, item, season, episode, startPositionMs,
                    nextLabel = next?.let { (s, e) -> "S$s E$e" }.orEmpty())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _detail.update { it?.copy(streamLoading = false, streamError = e.message ?: "Couldn't start playback.") }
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

    /** A video sent from the Cinedor phone app on the same Wi-Fi: plays right away. */
    fun playCast(c: LanReceiver.Cast) {
        _playerMenu.value = false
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
        val list = (_channels.value as? Load.Ready)?.data.orEmpty()
        val idx = list.indexOf(channel).let { if (it >= 0) it else list.indexOfFirst { c -> c.id == channel.id } }
        currentChannelIdx = idx
        _player.value = PlayRequest(channel.name, streams, isLive = true, channelNumber = if (idx >= 0) idx + 1 else 0)
        if (idx >= 0) showBanner("${idx + 1}  ·  ${channel.name}")
    }

    // ---- Remote control while a live channel plays: CH+/CH-, up/down, or type the channel number.
    private val _channelInput = MutableStateFlow("")
    val channelInput: StateFlow<String> = _channelInput.asStateFlow()
    private val _channelBanner = MutableStateFlow<String?>(null)
    val channelBanner: StateFlow<String?> = _channelBanner.asStateFlow()
    private var currentChannelIdx = -1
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
        val list = (_channels.value as? Load.Ready)?.data.orEmpty()
        if (list.isEmpty()) return
        val cur = currentChannelIdx.takeIf { it in list.indices } ?: if (delta > 0) -1 else 0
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
        val list = (_channels.value as? Load.Ready)?.data.orEmpty()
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

    fun loadChannels(force: Boolean = false) {
        if (!force && _channels.value is Load.Ready) return
        _channels.value = Load.Loading
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            _channels.value = try {
                val list = TvChannels.load(ctx, force)
                Load.Ready(runCatching { TvChannels.withLogos(ctx, list) }.getOrDefault(list))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Load.Failed(e.message ?: "Couldn't load channels.")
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
