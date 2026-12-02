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
import com.example.data.remote.TvChannel
import com.example.data.remote.TvChannels
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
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
    val isLive: Boolean = false
)

data class DetailUi(
    val item: MediaItem,
    val detail: Load<MediaDetail> = Load.Loading,
    val isMovie: Boolean = true,
    val season: Int = 1,
    val streamLoading: Boolean = false,
    val streamError: String? = null
)

/**
 * State for the TV app. All network, cache and library work goes through the shared :core
 * module — the same classes the phone app uses.
 */
class TvViewModel(app: Application) : AndroidViewModel(app) {

    private val api = CinePulseApiClient()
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

    fun loadHome(force: Boolean = false) {
        homeJob?.cancel()
        homeJob = viewModelScope.launch {
            val p = prefsRepo.preferencesFlow.first()
            val key = feedKey(p)
            if (!force) {
                runCatching { feedCache.read(key) }.getOrNull()?.takeIf { it.sections.isNotEmpty() }?.let {
                    _home.value = Load.Ready(it)
                }
            }
            if (_home.value !is Load.Ready) _home.value = Load.Loading
            try {
                val feed = api.getHome(p.source, p.language, p.safeMode, force)
                _home.value = Load.Ready(feed)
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
                    onSuccess = { list -> if (list.isEmpty()) Load.Failed("Nothing here yet.") else Load.Ready(list) },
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

    fun openDetail(item: MediaItem) {
        detailJob?.cancel()
        _detail.value = DetailUi(item = item, isMovie = item.mediaType == MediaCategoryType.MOVIE)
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
                _detail.update { it?.copy(streamLoading = false) }
                val title = if (isMovie) item.title else "${item.title} · S$season E$episode"
                _player.value = PlayRequest(title, list, captions, item, season, episode, startPositionMs)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _detail.update { it?.copy(streamLoading = false, streamError = e.message ?: "Couldn't start playback.") }
            }
        }
    }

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
        _player.value = PlayRequest(channel.name, streams, isLive = true)
    }

    fun closePlayer() {
        _player.value = null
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
