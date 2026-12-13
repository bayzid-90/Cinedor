package com.example.data.remote

import android.util.Log
import com.example.core.BuildConfig
import com.example.data.model.ApiStatusInfo
import com.example.data.model.CaptionTrack
import com.example.data.model.CategoryChip
import com.example.data.model.CommentItem
import com.example.data.model.ContentLanguage
import com.example.data.model.ContentSource
import com.example.data.model.FilterOptions
import com.example.data.model.HomeFeed
import com.example.data.model.CategoryRules
import com.example.data.model.isSeriesLike
import com.example.data.model.HomeSection
import com.example.data.model.MediaDetail
import com.example.data.model.MediaItem
import com.example.data.model.CastMember
import com.example.data.model.ReelItem
import com.example.data.model.SportsMatch
import com.example.data.model.StaffDetail
import com.example.data.model.StreamOption
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.ConnectionPool
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

class CinePulseApiException(
    message: String,
    val isAuthMissing: Boolean = false,
    val httpCode: Int = 0
) : IOException(message)

private data class TimedCacheEntry<T>(
    val value: T,
    val expiresAtMs: Long
)

/**
 * Cinedor Hybrid Turbo Engine:
 * - Parallel async fetching across CinePulse Unified Edge Worker + Direct MovieBox 4-Host Failover
 * - 3-minute in-memory TTL cache for instant tab switches and revisits
 * - Warm HTTP/2 connection pooling for minimal latency
 */
class CinePulseApiClient(
    private val defaultApiKey: String = BuildConfig.CINEPULSE_API_KEY,
    private val movieBoxDirect: MovieBoxDirectClient = MovieBoxDirectClient()
) {
    companion object {
        private const val TAG = "CinedorHybrid"
        /** Languages MovieBox often keeps as their own titles ("Name [Tamil]"). */
        private val COPY_LANGUAGES = listOf("Hindi", "Tamil", "Telugu", "Kannada", "Malayalam", "Bengali")
        /** Server 1 (Cinedor's own worker; needs no API key). */
        const val BASE_URL = "https://serverofficial.cinedor.workers.dev"
        /** The earlier Server 1 worker, only tried when the new one fails. */
        private const val LEGACY_URL = "https://inepulse-edge.siamvai9474737.workers.dev"
        private const val PLACEHOLDER_KEY = "YOUR_CINEPULSE_API_KEY"
        private const val CACHE_TTL_MS = 180_000L

        /**
         * Cinedor API addresses set in the Admin app ("server1Url", comma separated). They are
         * tried before the Cloudflare worker, which MovieBox often blocks.
         */
        @Volatile
        var adminBases: List<String> = emptyList()

        /** Key for the Cinedor API ("server1Key" in the Admin app); empty when it is open. */
        @Volatile
        var adminKey: String = ""
    }

    @Volatile
    private var runtimeApiKey: String = ""

    private val activeApiKey: String
        get() = runtimeApiKey.ifBlank { defaultApiKey }

    private val hasLegacyKey: Boolean
        get() {
            val k = activeApiKey
            return k.isNotBlank() &&
                k != PLACEHOLDER_KEY &&
                !k.contains("paste_full_key", ignoreCase = true) &&
                !k.contains("...")
        }

    /** Server 1 now needs no key, so it is always asked first. */
    val isApiKeyConfigured: Boolean
        get() = true

    fun updateRuntimeApiKey(newKey: String) {
        val cleaned = newKey.trim()
        if (cleaned != runtimeApiKey) {
            runtimeApiKey = cleaned
            homeCache.clear()
            detailCache.clear()
            streamCache.clear()
        }
    }

    fun rotateDirectHost() {
        movieBoxDirect.rotatePreferredHost()
    }

    private val homeCache = ConcurrentHashMap<String, TimedCacheEntry<HomeFeed>>()
    private val detailCache = ConcurrentHashMap<String, TimedCacheEntry<MediaDetail>>()
    private val streamCache = ConcurrentHashMap<String, TimedCacheEntry<Pair<List<StreamOption>, List<CaptionTrack>>>>()

    private val httpClient: OkHttpClient = OkHttpClient.Builder().dns(com.example.data.remote.SmartDns).addInterceptor(com.example.data.remote.MultiNet)
        .connectionPool(HttpPools.register(ConnectionPool(12, 5, TimeUnit.MINUTES)))
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(9, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            val request = chain.request().newBuilder()
                .header("x-api-key", activeApiKey)
                .header("Accept", "application/json")
                .build()
            chain.proceed(request)
        }
        .build()

    private fun <T> ConcurrentHashMap<String, TimedCacheEntry<T>>.getFresh(key: String): T? {
        val entry = this[key] ?: return null
        return if (System.currentTimeMillis() < entry.expiresAtMs) entry.value else {
            remove(key)
            null
        }
    }

    private fun extractServerErrorMessage(body: String): String {
        val obj = runCatching { JSONObject(body) }.getOrNull() ?: return ""
        return listOf("error", "message", "msg", "detail")
            .firstNotNullOfOrNull { key ->
                obj.optString(key).takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
            }
            .orEmpty()
    }

    private suspend fun getJson(path: String, queryParams: Map<String, String> = emptyMap()): Pair<String, Long> =
        withContext(Dispatchers.IO) {
            // Cinedor API (set in Admin) first, then the Cloudflare worker, then the old worker if it has a key.
            val bases = (adminBases + BASE_URL + if (hasLegacyKey) listOf(LEGACY_URL) else emptyList()).distinct()
            var last: Exception? = null
            for (base in bases) {
                try {
                    return@withContext getJsonFrom(base, path, queryParams)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    last = e
                }
            }
            throw last ?: CinePulseApiException(message = "Cinedor API unreachable", httpCode = 502)
        }

    private fun getJsonFrom(base: String, path: String, queryParams: Map<String, String>): Pair<String, Long> {
        val urlBuilder = (base + path).toHttpUrl().newBuilder()
        queryParams.forEach { (k, v) ->
            if (v.isNotBlank()) urlBuilder.addQueryParameter(k, v)
        }
        val request = Request.Builder().url(urlBuilder.build()).get()
            .apply { if (adminKey.isNotBlank() && base in adminBases) header("x-api-key", adminKey) }
            .build()
        val start = System.currentTimeMillis()
        httpClient.newCall(request).execute().use { response ->
            val latency = System.currentTimeMillis() - start
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val authError = response.code == 401 || response.code == 403
                val serverDetail = extractServerErrorMessage(body)
                throw CinePulseApiException(
                    message = when {
                        authError -> "Authentication failed (HTTP ${response.code})."
                        serverDetail.isNotBlank() -> "$serverDetail (HTTP ${response.code})"
                        else -> "Cinedor API returned HTTP ${response.code}"
                    },
                    isAuthMissing = authError,
                    httpCode = response.code
                )
            }
            return body to latency
        }
    }

    /** Home for Server 3: the site's newest uploads, then a shelf per list. */
    private suspend fun server3Home(): HomeFeed = supervisorScope {
        val shelves = listOf(
            Triple("s3_latest", "Latest uploads", ""),
            Triple("s3_movies", "Movies", "movies"),
            Triple("s3_series", "Web Series", "series"),
            Triple("s3_anime", "Anime", "anime"),
            Triple("s3_bollywood", "Bollywood", "bollywood"),
            Triple("s3_south", "South Indian", "south"),
            Triple("s3_korean", "Korean", "korean"),
            Triple("s3_bangla", "Bangla", "bangla")
        ).map { (id, title, cat) ->
            async { HomeSection(id, title, withTimeoutOrNull(15_000L) { runCatching { Server3Client.catalog(cat, 1) }.getOrNull() }.orEmpty()) }
        }.map { it.await() }.filter { it.items.size >= 3 }
        val latest = shelves.firstOrNull()?.items.orEmpty()
        HomeFeed(banners = latest.take(6), sections = shelves, trendingItems = latest.take(20))
    }

    suspend fun getHome(
        source: ContentSource,
        language: ContentLanguage,
        safeMode: Boolean,
        forceRefresh: Boolean = false
    ): HomeFeed = withContext(Dispatchers.Default) {
        supervisorScope {
        val cacheKey = "${source.apiValue}:${language.code}:$safeMode"
        if (!forceRefresh) {
            homeCache.getFresh(cacheKey)?.let { return@supervisorScope it }
        }

        // Server 3 selected: its own shelves only (newest, movies, series, anime, …).
        if (source == ContentSource.MOVIENEST) {
            val feed = server3Home()
            if (feed.sections.isNotEmpty()) homeCache[cacheKey] = TimedCacheEntry(feed, System.currentTimeMillis() + CACHE_TTL_MS)
            else throw CinePulseApiException(message = "Server 3 isn't answering right now. Please tap Retry.", httpCode = 502)
            return@supervisorScope feed
        }

        // Server 2 (the user's own worker) runs alongside; its titles become their own shelf.
        val server2Deferred = async {
            if (source != ContentSource.MOVIEBOX && Server2Client.enabled) {
                runCatching { Server2Client.home() }.getOrDefault(emptyList())
            } else emptyList()
        }
        val server2Only = if (source == ContentSource.MOVIELINKBD && Server2Client.enabled) {
            val more = (2..4).map { p -> async { runCatching { Server2Client.list(p) }.getOrDefault(emptyList()) } }
            val first = withTimeoutOrNull(15000L) { server2Deferred.await() }.orEmpty()
            (first + more.flatMap { withTimeoutOrNull(15000L) { it.await() }.orEmpty() }).distinctBy { it.id }
        } else emptyList()

        val baseFeed: HomeFeed = if (server2Only.isNotEmpty()) {
            HomeFeed(
                banners = server2Only.take(6),
                sections = listOf(
                    HomeSection("s2_latest", "Latest uploads", server2Only.take(24)),
                    HomeSection("s2_series", "Web Series", server2Only.filter { Server2Client.kindOf(it) == "tv" }.take(30)),
                    HomeSection("s2_movies", "Movies", server2Only.filter { Server2Client.kindOf(it) == "movies" }.take(30)),
                    HomeSection("s2_drama", "Dramas", server2Only.filter { Server2Client.kindOf(it) == "drama" }.take(30)),
                    HomeSection("s2_anime", "Anime", server2Only.filter { Server2Client.kindOf(it) == "anime" }.take(30))
                ).filter { it.items.size >= 3 },
                trendingItems = server2Only.take(20)
            )
        } else if (source == ContentSource.MOVIEBOX || !isApiKeyConfigured) {
            movieBoxDirect.getHome(language.code, safeMode)
        } else {
            // Query Worker + Direct MovieBox in parallel inside supervisorScope so HTTP 502 never cancels failover!
            val workerDeferred = async {
                runCatching {
                    val (homeBody, _) = getJson(
                        "/api/v1/home",
                        mapOf("source" to source.apiValue, "lang" to language.code)
                    )
                    CinePulseJsonParser.parseHomeFeed(homeBody, safeMode)
                }.onFailure { err ->
                    Log.w(TAG, "Worker getHome failed (${err.message}); using Direct MovieBox failover")
                }.getOrNull()
            }
            val directDeferred = async {
                runCatching {
                    movieBoxDirect.getHome(language.code, safeMode)
                }.onFailure { err ->
                    Log.w(TAG, "Direct MovieBox getHome failed: ${err.message}")
                }.getOrNull()
            }
            val sportsDeferred = async { runCatching { getSportsMatches() }.getOrDefault(emptyList()) }
            val upcomingDeferred = async { runCatching { getUpcoming(source, safeMode, language.code) }.getOrDefault(emptyList()) }
            val trendingDeferred = async { runCatching { getTrending(source, safeMode, language.code) }.getOrDefault(emptyList()) }

            // MovieBox answers fast; the worker (which brings MovieLinkBD) gets up to 6.5 s in total
            // so its titles are not dropped when it is a little slow.
            val homeStart = System.currentTimeMillis()
            val directFeed = withTimeoutOrNull(8000L) { directDeferred.await() }
            val workerFeed = withTimeoutOrNull((9000L - (System.currentTimeMillis() - homeStart)).coerceAtLeast(1500L)) { workerDeferred.await() }

            val primary = when {
                workerFeed != null && (workerFeed.sections.isNotEmpty() || workerFeed.banners.isNotEmpty()) -> workerFeed
                directFeed != null && (directFeed.sections.isNotEmpty() || directFeed.banners.isNotEmpty()) -> directFeed
                else -> null
            }

            if (primary != null) {
                // Keep MovieLinkBD cleanly separated from MovieBox when user explicitly selects MovieLinkBD
                val mergeDirect = source != ContentSource.MOVIELINKBD && primary === workerFeed
                val mergedBanners = if (mergeDirect) {
                    (primary.banners + directFeed?.banners.orEmpty())
                        .distinctBy { it.id }
                        .take(10)
                } else {
                    primary.banners.distinctBy { it.id }.take(10)
                }
                val mergedSections = if (mergeDirect) {
                    (primary.sections + directFeed?.sections.orEmpty())
                        .distinctBy { it.title.lowercase() }
                } else {
                    primary.sections
                }
                primary.copy(
                    banners = mergedBanners,
                    sections = mergedSections,
                    sportsMatches = primary.sportsMatches
                        .ifEmpty { if (source != ContentSource.MOVIELINKBD) directFeed?.sportsMatches.orEmpty() else emptyList() }
                        .ifEmpty { withTimeoutOrNull(1500L) { sportsDeferred.await() }.orEmpty() },
                    upcomingItems = primary.upcomingItems
                        .ifEmpty { if (source != ContentSource.MOVIELINKBD) directFeed?.upcomingItems.orEmpty() else emptyList() }
                        .ifEmpty { withTimeoutOrNull(4000L) { upcomingDeferred.await() }.orEmpty() },
                    trendingItems = primary.trendingItems
                        .ifEmpty { if (source != ContentSource.MOVIELINKBD) directFeed?.trendingItems.orEmpty() else emptyList() }
                        .ifEmpty { withTimeoutOrNull(1500L) { trendingDeferred.await() }.orEmpty() }
                )
            } else {
                // Final emergency fallback: build feed directly from trending list
                val fallbackTrending = trendingDeferred.await()
                if (fallbackTrending.isNotEmpty()) {
                    HomeFeed(
                        banners = fallbackTrending.take(6),
                        trendingItems = fallbackTrending,
                        sportsMatches = sportsDeferred.await(),
                        upcomingItems = upcomingDeferred.await()
                    )
                } else {
                    throw CinePulseApiException(
                        message = "Unable to reach Cinedor servers right now. Please tap Retry.",
                        httpCode = 502
                    )
                }
            }
        }

        val feed: HomeFeed = if (server2Only.isEmpty() && source == ContentSource.ALL && Server2Client.enabled) {
            // No waiting: use Server 2's answer if it is already here, else its saved list. The
            // fresh list is added a moment later by the ViewModel (mergeServer2).
            val extra = (if (server2Deferred.isCompleted) server2Deferred.await() else emptyList())
                .ifEmpty { Server2Client.cachedHome() }
            if (extra.isEmpty()) baseFeed
            else baseFeed.copy(sections = listOf(HomeSection("s2_latest", "Latest uploads", extra.take(24))) + baseFeed.sections)
        } else baseFeed

        // Every shelf keeps only its own kind (no movies under K-Drama, no dramas under Anime...).
        val cleanFeed = CategoryRules.clean(feed)
        if (cleanFeed.banners.isNotEmpty() || cleanFeed.sections.isNotEmpty() || cleanFeed.trendingItems.isNotEmpty()) {
            homeCache[cacheKey] = TimedCacheEntry(cleanFeed, System.currentTimeMillis() + CACHE_TTL_MS)
        }
        cleanFeed
        }
    }

    suspend fun getTrending(source: ContentSource, safeMode: Boolean, lang: String = "en"): List<MediaItem> {
        if (source == ContentSource.MOVIEBOX || !isApiKeyConfigured) {
            return movieBoxDirect.getTrending(1, lang, safeMode)
        }
        return runCatching {
            val (body, _) = getJson("/api/v1/trending", mapOf("source" to source.apiValue))
            CinePulseJsonParser.parseMediaList(body, safeMode, source.apiValue)
        }.getOrElse {
            movieBoxDirect.getTrending(1, lang, safeMode)
        }
    }

    suspend fun getRanking(source: ContentSource, safeMode: Boolean, lang: String = "en"): List<MediaItem> {
        if (source == ContentSource.MOVIEBOX || !isApiKeyConfigured) {
            return movieBoxDirect.getRanking(1, lang, safeMode)
        }
        return runCatching {
            val (body, _) = getJson("/api/v1/ranking", mapOf("list" to "top", "source" to source.apiValue))
            CinePulseJsonParser.parseMediaList(body, safeMode, source.apiValue)
        }.getOrElse {
            movieBoxDirect.getRanking(1, lang, safeMode)
        }
    }

    suspend fun getUpdates24h(source: ContentSource, safeMode: Boolean): List<MediaItem> {
        if (!isApiKeyConfigured) return emptyList()
        val (body, _) = getJson("/api/v1/updates-24h", mapOf("source" to source.apiValue))
        return CinePulseJsonParser.parseMediaList(body, safeMode, source.apiValue)
    }

    /** Coming Soon: the movie servers first, TMDB's list when they have nothing. */
    suspend fun getUpcoming(source: ContentSource, safeMode: Boolean, lang: String = "en"): List<MediaItem> =
        runCatching { getUpcomingFromServers(source, safeMode, lang) }.getOrDefault(emptyList())
            .ifEmpty { runCatching { TmdbUpcoming.fetch() }.getOrDefault(emptyList()) }

    private suspend fun getUpcomingFromServers(source: ContentSource, safeMode: Boolean, lang: String = "en"): List<MediaItem> {
        if (source == ContentSource.MOVIEBOX || !isApiKeyConfigured) {
            return movieBoxDirect.getUpcoming(1, lang, safeMode)
        }
        return runCatching {
            val (body, _) = getJson("/api/v1/upcoming", mapOf("source" to source.apiValue))
            CinePulseJsonParser.parseMediaList(body, safeMode, source.apiValue)
        }.getOrElse {
            movieBoxDirect.getUpcoming(1, lang, safeMode)
        }
    }

    suspend fun getSportsMatches(): List<SportsMatch> {
        if (isApiKeyConfigured) {
            val workerSports = runCatching {
                val (body, _) = getJson("/api/v1/sports/matches")
                CinePulseJsonParser.parseSportsMatches(body)
            }.getOrDefault(emptyList())
            if (workerSports.isNotEmpty()) return workerSports
        }
        return runCatching { movieBoxDirect.getSportsMatches() }.getOrDefault(emptyList())
    }

    suspend fun getReels(page: Int, safeMode: Boolean, lang: String = "en"): List<ReelItem> {
        if (isApiKeyConfigured) {
            val workerReels = runCatching {
                val (body, _) = getJson("/api/v1/reels", mapOf("type" to "all", "page" to page.toString()))
                CinePulseJsonParser.parseReels(body, safeMode, BASE_URL)
            }.getOrDefault(emptyList())
            if (workerReels.isNotEmpty()) return workerReels
        }
        return movieBoxDirect.getReels(page, lang, safeMode)
    }

    suspend fun getCategories(safeMode: Boolean): List<CategoryChip> {
        if (!isApiKeyConfigured) return emptyList()
        val (body, _) = getJson("/api/v1/categories")
        return CinePulseJsonParser.parseCategories(body, safeMode)
    }

    suspend fun getCatalog(category: String, page: Int, source: ContentSource, safeMode: Boolean): List<MediaItem> {
        val (body, _) = getJson(
            "/api/v1/catalog",
            mapOf("category" to category, "page" to page.toString(), "source" to source.apiValue)
        )
        return CinePulseJsonParser.parseMediaList(body, safeMode, source.apiValue)
    }

    suspend fun getPlatformCatalog(platform: String, page: Int, safeMode: Boolean, lang: String = "en"): List<MediaItem> {
        if (!isApiKeyConfigured) {
            return movieBoxDirect.getPlatformCatalog(platform, page, lang, safeMode)
        }
        return runCatching {
            val (body, _) = getJson(
                "/api/v1/platform",
                mapOf("platform" to platform, "page" to page.toString())
            )
            val parsed = CinePulseJsonParser.parseMediaList(body, safeMode)
            parsed.ifEmpty { movieBoxDirect.getPlatformCatalog(platform, page, lang, safeMode) }
        }.getOrElse {
            movieBoxDirect.getPlatformCatalog(platform, page, lang, safeMode)
        }
    }

    suspend fun filterCatalog(
        source: ContentSource,
        category: String,
        genre: String,
        year: String,
        page: Int,
        safeMode: Boolean,
        lang: String = "en",
        country: String = ""
    ): List<MediaItem> {
        if (source == ContentSource.MOVIENEST && Server3Client.enabled) {
            // Genre / year filters don't exist on this site: its lists are used as they are.
            return runCatching { Server3Client.catalog(category, page) }.getOrDefault(emptyList())
        }
        if (source == ContentSource.MOVIELINKBD && Server2Client.enabled && country.isBlank()) {
            val kind = when (category.lowercase()) { "tv", "series" -> "tv"; "anime" -> "anime"; "drama" -> "drama"; "movies", "movie" -> "movies"; else -> "" }
            val own = runCatching { Server2Client.catalog(kind, page) }.getOrDefault(emptyList())
            if (own.isNotEmpty()) return own
        }
        if (source == ContentSource.MOVIEBOX || !isApiKeyConfigured || country.isNotBlank()) {
            return movieBoxDirect.filter(category, genre, year, page, lang, safeMode, country)
        }
        return runCatching {
            val params = buildMap {
                put("source", source.apiValue)
                put("page", page.toString())
                if (category.isNotBlank()) put("cat", category)
                if (genre.isNotBlank() && !genre.equals("All", ignoreCase = true)) put("genre", genre.lowercase())
                if (year.isNotBlank() && !year.equals("All", ignoreCase = true)) put("year", year)
            }
            val (body, _) = getJson("/api/v1/filter", params)
            val list = CinePulseJsonParser.parseMediaList(body, safeMode, source.apiValue)
            list.ifEmpty { movieBoxDirect.filter(category, genre, year, page, lang, safeMode) }
        }.getOrElse {
            movieBoxDirect.filter(category, genre, year, page, lang, safeMode)
        }
    }

    suspend fun getFilterOptions(safeMode: Boolean, lang: String = "en"): FilterOptions {
        if (!isApiKeyConfigured) {
            return movieBoxDirect.getFilterOptions(lang, safeMode)
        }
        return runCatching {
            val (body, _) = getJson("/api/v1/filter-options")
            CinePulseJsonParser.parseFilterOptions(body, safeMode)
        }.getOrElse {
            movieBoxDirect.getFilterOptions(lang, safeMode)
        }
    }

    /** Search results with each title once (its dubs and the other server's copy folded in). */
    suspend fun search(query: String, page: Int, source: ContentSource, safeMode: Boolean, lang: String = "en"): List<MediaItem> =
        TitleVersions.collapse(searchAllCopies(query, page, source, safeMode, lang))

    /**
     * Dubs MovieBox keeps as separate titles ("Scene [Tamil]") that a search by the plain name misses.
     * Only looked for when the title's own page lists no dubs (MovieBox hides some pages, e.g. new films).
     */
    suspend fun languageCopies(item: MediaItem, safeMode: Boolean, lang: String = "en"): List<MediaItem> =
        supervisorScope {
            val name = TitleVersions.searchName(item.title)
            if (name.length < 2 || TitleVersions.languageOf(item.title) != "Original") return@supervisorScope emptyList()
            val dubs = runCatching { getDetails(item, safeMode, lang).dubs }.getOrDefault(emptyList())
            if (dubs.size > 1) return@supervisorScope emptyList()
            COPY_LANGUAGES.map { l ->
                async {
                    runCatching { withTimeoutOrNull(9000L) { movieBoxDirect.search("$name $l", 1, lang, safeMode) } }
                        .getOrNull().orEmpty()
                }
            }.flatMap { it.await() }.filter { TitleVersions.languageOf(it.title) != "Original" }
        }

    /** Every copy the servers return (each dub, each server), not folded. */
    suspend fun searchAllCopies(query: String, page: Int, source: ContentSource, safeMode: Boolean, lang: String = "en"): List<MediaItem> =
        supervisorScope {
            val cleanQuery = query.trim()
            // MovieLink (Server 2) is searched on every server setting, so its titles always show up.
            val s2Search = async {
                if (page == 1 && Server2Client.enabled) runCatching { Server2Client.search(cleanQuery) }.getOrDefault(emptyList()) else emptyList()
            }
            // Server 3 is searched on "All Servers" too (first page), so its titles show up as well.
            val s3Search = async {
                if (page == 1 && Server3Client.enabled && (source == ContentSource.ALL || source == ContentSource.MOVIENEST))
                    runCatching { withTimeoutOrNull(15_000L) { Server3Client.search(cleanQuery) } }.getOrNull().orEmpty()
                else emptyList()
            }
            if (source == ContentSource.MOVIENEST) {
                s2Search.cancel()
                return@supervisorScope rankByQuery(cleanQuery, s3Search.await())
            }
            if (source == ContentSource.MOVIELINKBD) {
                s3Search.cancel()
                val own = s2Search.await()
                if (own.isNotEmpty()) return@supervisorScope own
                val (body, _) = getJson(
                    "/api/v1/search",
                    mapOf("q" to cleanQuery, "page" to page.toString(), "source" to "movielinkbd")
                )
                return@supervisorScope CinePulseJsonParser.parseMediaList(body, safeMode, "movielinkbd")
            }
            if (source == ContentSource.MOVIEBOX || !isApiKeyConfigured) {
                val mb = runCatching { movieBoxDirect.search(cleanQuery, page, lang, safeMode) }.getOrDefault(emptyList())
                return@supervisorScope rankByQuery(cleanQuery, s2Search.await() + mb + s3Search.await())
            }

            // Dual-Site Parallel Search (ALL): query BOTH MovieBox Direct + CinePulse Unified Worker (MovieBox + MovieLinkBD)
            val directDeferred = async {
                runCatching { movieBoxDirect.search(cleanQuery, page, lang, safeMode) }.getOrNull()
            }
            val workerDeferred = async {
                runCatching {
                    val (body, _) = getJson(
                        "/api/v1/search",
                        mapOf("q" to cleanQuery, "page" to page.toString(), "source" to "all")
                    )
                    CinePulseJsonParser.parseMediaList(body, safeMode, "all")
                }.getOrNull()
            }

            val server2Deferred = s2Search
            val directList = withTimeoutOrNull(9000L) { directDeferred.await() }.orEmpty()
            val workerList = if (directList.isNotEmpty()) {
                withTimeoutOrNull(6000L) { workerDeferred.await() }.orEmpty()
            } else {
                workerDeferred.await().orEmpty()
            }

            if (directList.isEmpty() && workerList.isEmpty()) {
                // MovieBox gave nothing: still show MovieLink's titles, or retry MovieBox once.
                val own = server2Deferred.await() + s3Search.await()
                if (own.isNotEmpty()) return@supervisorScope rankByQuery(cleanQuery, own)
                return@supervisorScope movieBoxDirect.search(cleanQuery, page, lang, safeMode)
            }

            // Interleave MovieLinkBD + MovieBox results cleanly so BOTH sites are immediately visible!
            val server2List = withTimeoutOrNull(20000L) { server2Deferred.await() }.orEmpty()
            val mlbdItems = (server2List + workerList.filter { it.source.equals("movielinkbd", ignoreCase = true) })
                .distinctBy { it.title.lowercase().trim() }
            val workerMbItems = workerList.filterNot { it.source.equals("movielinkbd", ignoreCase = true) }
            val combinedMb = (directList + workerMbItems).distinctBy { it.id.ifBlank { it.title.lowercase() } }
            val s3Items = withTimeoutOrNull(8000L) { s3Search.await() }.orEmpty()

            buildList {
                val maxLen = maxOf(combinedMb.size, mlbdItems.size, s3Items.size)
                for (i in 0 until maxLen) {
                    if (i < combinedMb.size) add(combinedMb[i])
                    if (i < mlbdItems.size) add(mlbdItems[i])
                    if (i < s3Items.size) add(s3Items[i])
                }
            }.distinctBy { "${it.source.lowercase()}:${it.id.ifBlank { it.title.lowercase() }}" }
                .let { rankByQuery(cleanQuery, it) }
        }

    /**
     * Puts titles that really match the search first (exact name, then starts with the whole word,
     * then has every word, then only shares the letters); everything else keeps its order after them. Stable, so servers stay mixed.
     */
    private fun rankByQuery(query: String, items: List<MediaItem>): List<MediaItem> {
        fun norm(t: String) = t.lowercase().replace(Regex("[^a-z0-9\\u0980-\\u09ff ]"), " ").replace(Regex("\\s+"), " ").trim()
        val q = norm(query)
        if (q.isBlank()) return items
        val words = q.split(' ').filter { it.isNotBlank() }
        // Whole words first: "Pushpa: Jaago" fits "pushpa", "Pushpaka Vimanam" only shares the letters.
        fun score(it: MediaItem): Int {
            val t = norm(it.title.substringBefore(" ("))
            val full = norm(it.title)
            val fullWords = full.split(' ').toSet()
            return when {
                t == q -> 0
                t.startsWith("$q ") || full.startsWith("$q ") -> 1
                words.all { w -> w in fullWords } -> 2
                t.startsWith(q) || full.startsWith(q) -> 3
                words.all { w -> full.contains(w) } -> 4
                else -> 5
            }
        }
        return items.distinctBy { "${it.source.lowercase()}:${it.id.ifBlank { it.title.lowercase() }}" }
            .withIndex().sortedWith(compareBy({ score(it.value) }, { it.index })).map { it.value }
    }

    /**
     * Titles for the PIN-locked 18+ section. The rest of the app always hides these. Several
     * searches run together; results from the clearly-adult searches are all kept, the others
     * only when the title itself is marked as adult. Results are mixed so one search doesn't fill
     * the page.
     */
    suspend fun adultCatalog(page: Int, lang: String = "en"): List<MediaItem> = supervisorScope {
        val strong = listOf(
            "ullu", "kooku", "primeflix", "erotic", "hot web series", "18+", "uncut web series", "hotshots",
            "primeshots", "hunters", "rabbit movies", "besharams", "cineprime", "nuefliks", "voovi",
            "tadka prime", "triflicks", "atrangii", "bigshots", "neonx", "moodx", "jalva", "yessma",
            "altbalaji hot", "fliz movies", "kangan", "uncut", "erotica"
        )
        val broad = listOf("adult", "sensual", "seduction", "unrated", "bold web series", "romance 18", "affair", "desire")
        val lists = (strong + broad).map { q ->
            async {
                // Every result must itself be marked 18+: a search for "hunters" or "hot" also finds
                // normal movies, series and anime, and those never belong in the 18+ Zone.
                runCatching { movieBoxDirect.search(q, page, lang, false) }.getOrDefault(emptyList())
                    .filter { CinePulseJsonParser.isAdult(it) }
            }
        }.map { it.await() }
        val s2 = if (page == 1 && Server2Client.enabled) {
            listOf("18+", "uncut", "ullu", "hot").map { q -> async { runCatching { Server2Client.search(q) }.getOrDefault(emptyList()) } }
                .map { it.await().filter { item -> CinePulseJsonParser.isAdult(item) } }
        } else emptyList()
        val all = lists + s2
        val out = LinkedHashMap<String, MediaItem>()
        val longest = all.maxOfOrNull { it.size } ?: 0
        for (i in 0 until longest) all.forEach { l -> l.getOrNull(i)?.let { out.putIfAbsent(it.source + it.id, it) } }
        out.values.toList()
    }

    suspend fun suggest(query: String, source: ContentSource, safeMode: Boolean, lang: String = "en"): List<String> {
        if (source == ContentSource.MOVIEBOX || !isApiKeyConfigured) {
            return movieBoxDirect.suggest(query, lang, safeMode)
        }
        return runCatching {
            val (body, _) = getJson("/api/v1/suggest", mapOf("q" to query, "source" to source.apiValue))
            CinePulseJsonParser.parseSuggestions(body, safeMode)
        }.getOrElse {
            movieBoxDirect.suggest(query, lang, safeMode)
        }
    }

    suspend fun getHotSearch(safeMode: Boolean, lang: String = "en"): List<String> {
        if (!isApiKeyConfigured) {
            return movieBoxDirect.getHotSearch(lang, safeMode)
        }
        return runCatching {
            val (body, _) = getJson("/api/v1/hot-search")
            val list = CinePulseJsonParser.parseSuggestions(body, safeMode)
            list.ifEmpty { movieBoxDirect.getHotSearch(lang, safeMode) }
        }.getOrElse {
            movieBoxDirect.getHotSearch(lang, safeMode)
        }
    }

    /**
     * The search hit that is really the same title (same name, same year when both have one).
     * Taking the first hit blindly opened a different movie when the exact title wasn't first.
     */
    private fun sameTitle(item: MediaItem, hits: List<MediaItem>): MediaItem? {
        val name = Server2Client.matchName(item.title)
        if (name.length < 2) return null
        val season = Server2Client.seasonOf(item.title)
        val same = hits.filter {
            Server2Client.matchName(it.title) == name &&
                (season == null || Server2Client.seasonOf(it.title).let { s -> s == null || s == season })
        }
        return same.firstOrNull { item.year.isNotBlank() && it.year == item.year }
            ?: same.firstOrNull { item.year.isBlank() || it.year.isBlank() }
    }

    /**
     * Server 2 pages have no cast and only a "Download … in 1080p" text. The same title on
     * Server 1 gives the real cast (actors with photos), story and related titles.
     */
    private suspend fun withServer1Info(own: MediaDetail, lang: String, safeMode: Boolean): MediaDetail {
        if (own.cast.isNotEmpty() && own.related.isNotEmpty()) return own
        val match = withTimeoutOrNull(4_000L) {
            runCatching {
                sameTitle(
                    own.item,
                    movieBoxDirect.search(MovieBoxDirectClient.cleanSearchTitle(own.item.title), 1, lang, safeMode)
                        .filter { it.id.isNotBlank() && it.id.all(Char::isDigit) }
                )
            }.getOrNull()
        } ?: return own
        val mb = withTimeoutOrNull(5_000L) { runCatching { movieBoxDirect.getDetails(match, lang, safeMode) }.getOrNull() } ?: return own
        val junkStory = own.synopsis.isBlank() || own.synopsis.trimStart().startsWith("Download", ignoreCase = true)
        val story = if (junkStory) mb.synopsis.ifBlank { mb.item.description } else own.synopsis
        return own.copy(
            cast = own.cast.ifEmpty { mb.cast },
            related = own.related.ifEmpty { mb.related },
            synopsis = story.ifBlank { own.synopsis },
            audioLanguages = own.audioLanguages.ifEmpty { mb.audioLanguages },
            dubs = own.dubs.ifEmpty { mb.dubs },
            item = own.item.copy(
                rating = own.item.rating.ifBlank { mb.item.rating },
                genres = own.item.genres.ifEmpty { mb.item.genres },
                country = own.item.country.ifBlank { mb.item.country },
                description = if (junkStory) story.ifBlank { own.item.description } else own.item.description
            )
        )
    }

    suspend fun getDetails(item: MediaItem, safeMode: Boolean, lang: String = "en"): MediaDetail =
        withContext(Dispatchers.Default) {
        supervisorScope {
        val cacheKey = "${item.source}:${item.id}:${item.title}:$lang"
        detailCache.getFresh(cacheKey)?.let { return@supervisorScope it }

        val isMovieBoxSource = item.source.equals("moviebox", ignoreCase = true) || item.source.isBlank()
        val hasNumericId = item.id.isNotBlank() && item.id.all(Char::isDigit)

        // Server 3 titles: everything comes from its worker.
        if (Server3Client.isServer3(item)) {
            val own = runCatching { Server3Client.mediaDetail(item) }.getOrNull() ?: MediaDetail(item = item)
            if (own.seasons.isNotEmpty() || own.streams.isNotEmpty()) {
                detailCache[cacheKey] = TimedCacheEntry(own, System.currentTimeMillis() + CACHE_TTL_MS)
            }
            return@supervisorScope own
        }

        // Server 2 titles come from the user's own worker when it is set up.
        if (item.source.equals(Server2Client.SOURCE, ignoreCase = true) && Server2Client.enabled && item.id.startsWith("/")) {
            val own = runCatching { Server2Client.mediaDetail(item) }.getOrNull()
            if (own != null) {
                val full = withServer1Info(own, lang, safeMode)
                detailCache[cacheKey] = TimedCacheEntry(full, System.currentTimeMillis() + CACHE_TTL_MS)
                return@supervisorScope full
            }
        }

        if (isMovieBoxSource && hasNumericId) {
            val directDetail = runCatching { movieBoxDirect.getDetails(item, lang, safeMode) }.getOrNull()
            if (directDetail != null) {
                detailCache[cacheKey] = TimedCacheEntry(directDetail, System.currentTimeMillis() + CACHE_TTL_MS)
                return@supervisorScope directDetail
            }
        }

        if (!isApiKeyConfigured) {
            val fallback = if (hasNumericId) {
                movieBoxDirect.getDetails(item, lang, safeMode)
            } else {
                val found = sameTitle(item, movieBoxDirect.search(MovieBoxDirectClient.cleanSearchTitle(item.title), 1, lang, safeMode))
                if (found != null) movieBoxDirect.getDetails(found, lang, safeMode) else MediaDetail(item = item)
            }
            detailCache[cacheKey] = TimedCacheEntry(fallback, System.currentTimeMillis() + CACHE_TTL_MS)
            return@supervisorScope fallback
        }

        val cleanTitle = MovieBoxDirectClient.cleanSearchTitle(item.title)
        val params = buildMap {
            if (hasNumericId) {
                put("subjectId", item.id)
            } else if (cleanTitle.isNotBlank()) {
                put("title", cleanTitle)
            } else if (item.id.isNotBlank() && !item.id.contains(" ")) {
                put("subjectId", item.id)
            }
            if (item.detailPath.isNotBlank()) put("detailPath", item.detailPath)
            if (item.source.isNotBlank()) put("source", item.source)
        }
        val detailDeferred = async {
            runCatching {
                val (body, _) = getJson("/api/v1/details", params)
                CinePulseJsonParser.parseMediaDetail(body, item)
            }.getOrNull()
        }
        val relatedDeferred = async {
            if (item.id.isNotBlank()) runCatching { getRelated(item.id, safeMode) }.getOrDefault(emptyList())
            else emptyList()
        }
        val commentsDeferred = async {
            if (item.id.isNotBlank()) runCatching { getComments(item.id) }.getOrDefault(emptyList())
            else emptyList()
        }

        // Found by name: only keep the answer when it is really this title, never a different one.
        val workerDetail = detailDeferred.await()?.takeIf { d ->
            hasNumericId || Server2Client.matchName(d.item.title) == Server2Client.matchName(item.title) ||
                Server2Client.matchName(item.title).length < 2
        }
        if (workerDetail != null) {
            val decoratedStreams = if (workerDetail.streams.isNotEmpty() && isMovieBoxSource) {
                MovieBoxDirectClient.attachPlaybackHeaders(workerDetail.streams, workerDetail.item.id, workerDetail.item.detailPath)
            } else {
                workerDetail.streams
            }

            val full = workerDetail.copy(
                streams = decoratedStreams,
                related = relatedDeferred.await(),
                comments = commentsDeferred.await()
            )
            detailCache[cacheKey] = TimedCacheEntry(full, System.currentTimeMillis() + CACHE_TTL_MS)
            return@supervisorScope full
        }

        // Failover to Direct MovieBox if Worker returned HTTP 502 / error
        val directFallback = if (hasNumericId) {
            runCatching { movieBoxDirect.getDetails(item, lang, safeMode) }.getOrNull()
        } else {
            runCatching {
                val found = sameTitle(item, movieBoxDirect.search(MovieBoxDirectClient.cleanSearchTitle(item.title), 1, lang, safeMode))
                if (found != null) movieBoxDirect.getDetails(found, lang, safeMode) else null
            }.getOrNull()
        }

        val resolved = directFallback ?: MediaDetail(
            item = item,
            related = relatedDeferred.await(),
            comments = commentsDeferred.await()
        )
        detailCache[cacheKey] = TimedCacheEntry(resolved, System.currentTimeMillis() + CACHE_TTL_MS)
        resolved
        }
    }

    /**
     * Turbo Dual-Source Stream Resolver (MovieBox + MovieLinkBD):
     * - 3-minute in-memory stream cache for instant 0ms episode revisits
     * - Zero blocking pre-flight probe wall — hands verified streams straight to ExoPlayer for MovieBox-grade startup
     * - Full header preservation for BOTH MovieBox CDN and MovieLinkBD / Worker Proxy streams
     */
    suspend fun getStreams(
        item: MediaItem,
        isMovie: Boolean,
        season: Int,
        episode: Int,
        lang: String = "en",
        forceRefresh: Boolean = false,
        // fast = start-up pass: only this title's own server, nothing waits for the other server.
        // The full pass (fast = false) runs right after and adds the other server's qualities.
        fast: Boolean = false
    ): Pair<List<StreamOption>, List<CaptionTrack>> = withContext(Dispatchers.Default) {
        supervisorScope {
        val effectiveSe = if (isMovie) 0 else season.coerceAtLeast(1)
        val effectiveEp = if (isMovie) 0 else episode.coerceAtLeast(1)
        // Server 3 title: its own links only (the site's player pages).
        if (Server3Client.isServer3(item)) {
            val key = "${item.source}:${item.id}:$effectiveSe:$effectiveEp"
            if (!forceRefresh) streamCache.getFresh(key)?.let { return@supervisorScope it }
            val own = runCatching { Server3Client.streams(item, effectiveSe, effectiveEp) }.getOrDefault(emptyList())
            val result = own to emptyList<CaptionTrack>()
            if (own.isNotEmpty()) streamCache[key] = TimedCacheEntry(result, System.currentTimeMillis() + CACHE_TTL_MS)
            return@supervisorScope result
        }
        val isMovieLinkBdItem = item.source.equals("movielinkbd", ignoreCase = true)
        val isMovieBoxItem = !isMovieLinkBdItem
        val hasDirectId = item.id.isNotBlank() && item.id.all(Char::isDigit)

        val fullCacheKey = "${item.source}:${item.id}:${item.title}:$effectiveSe:$effectiveEp:$lang"
        val streamCacheKey = if (fast) "$fullCacheKey:fast" else fullCacheKey
        if (!forceRefresh) {
            streamCache.getFresh(fullCacheKey)?.let { return@supervisorScope it }
            if (fast) streamCache.getFresh(streamCacheKey)?.let { return@supervisorScope it }
        }

        // Every quality of BOTH servers is shown together: the same title is looked up on the
        // other server at the same time and its links are added, each marked "Server 1/2".
        fun tagServer(o: StreamOption, n: Int): StreamOption =
            if (o.label.contains("Server", ignoreCase = true)) o
            else o.copy(label = o.label.ifBlank { o.quality }.ifBlank { "Auto" } + " • Server $n")

        suspend fun movieBoxMatch(): Pair<List<StreamOption>, List<CaptionTrack>>? {
            val name = Server2Client.matchName(item.title)
            if (name.length < 2) return null
            val query = MovieBoxDirectClient.cleanSearchTitle(item.title)
            val hits = runCatching { movieBoxDirect.search(query, 1, lang, safeMode = true) }.getOrDefault(emptyList())
            val best = hits.firstOrNull { h ->
                h.id.all(Char::isDigit) && h.id != item.id && Server2Client.matchName(h.title) == name &&
                    (item.year.isBlank() || h.year.isBlank() || h.year == item.year) &&
                    // Same kind, or the same release year (servers sometimes disagree on movie/series).
                    (h.isSeriesLike == !isMovie || (item.year.isNotBlank() && h.year == item.year))
            } ?: return null
            return runCatching { movieBoxDirect.getStreams(best.id, best.detailPath, effectiveSe, effectiveEp, lang) }.getOrNull()
        }

        // Server 2's copy of a Server 1 title (started now, added below when it arrives).
        // Also started in the quick start-up pass: when Server 1 has nothing, playback starts from
        // Server 2 right away instead of after a second, full lookup.
        val server2MatchDeferred = async {
            if (!isMovieLinkBdItem && Server2Client.enabled) {
                withTimeoutOrNull(10_000L) {
                    Server2Client.streamsByTitle(item.title, item.year, !isMovie, effectiveSe, effectiveEp)
                }.orEmpty()
            } else emptyList()
        }

        fun decorateStream(option: StreamOption): StreamOption {
            val headers = LinkedHashMap<String, String>()
            val isWorkerUrl = option.url.startsWith(BASE_URL)
            val isHakunaUrl = option.url.contains("hakunaymatata.com", ignoreCase = true) ||
                option.url.contains("aoneroom.com", ignoreCase = true)

            if (isWorkerUrl && isApiKeyConfigured) {
                if (activeApiKey.isNotBlank()) headers["x-api-key"] = activeApiKey
                headers["User-Agent"] = MovieBoxDirectClient.CHROME_USER_AGENT
                headers.putAll(option.headers)
                return option.copy(headers = headers)
            }
            if (isHakunaUrl || (isMovieBoxItem && option.headers["Referer"].isNullOrBlank())) {
                headers["User-Agent"] = MovieBoxDirectClient.CHROME_USER_AGENT
                headers["Referer"] = MovieBoxDirectClient.DEFAULT_REFERER
                headers.putAll(MovieBoxDirectClient.CHROME_VIDEO_HEADERS)
                option.headers.forEach { (k, v) ->
                    val isBlockedRef = k.equals("Referer", ignoreCase = true) && (
                        v.contains("fmoviesunblocked", ignoreCase = true) ||
                            v.contains("aoneroom.com", ignoreCase = true) ||
                            v.contains("moviebox.ph", ignoreCase = true)
                        )
                    if (!k.equals("Origin", ignoreCase = true) && !isBlockedRef && v.isNotBlank()) {
                        headers[k] = v
                    }
                }
                return option.copy(headers = headers)
            }
            // MovieLinkBD or 3rd-party direct CDN stream: preserve its exact headers + clean Chrome UA
            headers["User-Agent"] = MovieBoxDirectClient.CHROME_USER_AGENT
            option.headers.forEach { (k, v) ->
                if (v.isNotBlank()) headers[k] = v
            }
            return option.copy(headers = headers)
        }

        val cleanTitle = MovieBoxDirectClient.cleanSearchTitle(item.title)

        // Server 2 title: its own links + Server 1's copy of the same title.
        if (isMovieLinkBdItem && Server2Client.enabled && item.id.startsWith("/")) {
            val mbDeferred = async { if (fast) null else withTimeoutOrNull(8_000L) { movieBoxMatch() } }
            // Full pass: the movie's own 480p / 720p / 1080p / 4K files join the player's links.
            val filesDeferred = async { if (fast) emptyList() else runCatching { Server2Client.qualities(item, effectiveSe, effectiveEp) }.getOrDefault(emptyList()) }
            // The 480p / 720p / 1080p / 4K files are added even when the player gave no link of its own.
            val own = runCatching { Server2Client.streams(item, effectiveSe, effectiveEp) }.getOrDefault(emptyList())
                .let { base -> if (fast) base else (base + (withTimeoutOrNull(12_000L) { filesDeferred.await() }.orEmpty())).distinctBy { it.url } }
            if (own.isNotEmpty() && fast) {
                val quick = own.map { tagServer(it, 2) }.distinctBy { it.url } to emptyList<CaptionTrack>()
                streamCache[streamCacheKey] = TimedCacheEntry(quick, System.currentTimeMillis() + CACHE_TTL_MS)
                return@supervisorScope quick
            }
            if (own.isNotEmpty()) {
                // Don't hold playback back long: the other server gets ~4 s more at most.
                val mb = withTimeoutOrNull(4_000L) { mbDeferred.await() }.also { if (it == null) mbDeferred.cancel() }
                val merged = HlsVariants.expand(
                    (own.map { tagServer(it, 2) } + mb?.first.orEmpty().map { decorateStream(tagServer(it, 1)) }).distinctBy { it.url }
                )
                val result = merged to mb?.second.orEmpty()
                streamCache[streamCacheKey] = TimedCacheEntry(result, System.currentTimeMillis() + CACHE_TTL_MS)
                return@supervisorScope result
            }
            mbDeferred.cancel()
        }

        // Launch Direct MovieBox and CinePulse Worker (MovieLinkBD + Proxy) concurrently!
        val directDeferred = async {
            if (isMovieBoxItem && hasDirectId) {
                val primary = runCatching {
                    movieBoxDirect.getStreams(item.id, item.detailPath, effectiveSe, effectiveEp, lang)
                }.getOrNull()
                if (primary != null && primary.first.isNotEmpty()) return@async primary

                if (effectiveSe == 0 || (effectiveSe == 1 && effectiveEp == 1)) {
                    val altSe = if (effectiveSe == 0) 1 else 0
                    val altEp = if (effectiveEp == 0) 1 else 0
                    runCatching {
                        movieBoxDirect.getStreams(item.id, item.detailPath, altSe, altEp, lang)
                    }.getOrNull()
                } else {
                    null
                }
            } else {
                null
            }
        }

        val workerDeferred = async {
            if (!isApiKeyConfigured) return@async null
            val mergedWorkerStreams = mutableListOf<StreamOption>()
            val mergedWorkerCaptions = mutableListOf<CaptionTrack>()

            val queries = buildList {
                if (isMovieLinkBdItem) {
                    // Site 2 (MovieLinkBD) primary stream query
                    if (cleanTitle.isNotBlank() || item.id.isNotBlank()) {
                        add(
                            buildMap {
                                if (cleanTitle.isNotBlank()) put("title", cleanTitle)
                                if (item.id.isNotBlank()) put("subjectId", item.id)
                                if (item.detailPath.isNotBlank()) put("detailPath", item.detailPath)
                                if (!isMovie) {
                                    put("se", effectiveSe.toString())
                                    put("ep", effectiveEp.toString())
                                }
                                put("source", "movielinkbd")
                            }
                        )
                        add(
                            buildMap {
                                if (cleanTitle.isNotBlank()) put("title", cleanTitle)
                                if (!isMovie) {
                                    put("se", effectiveSe.toString())
                                    put("ep", effectiveEp.toString())
                                }
                                put("source", "all")
                            }
                        )
                    }
                } else {
                    // MovieBox item: also fetch Worker proxy + MovieLinkBD mirrors in parallel
                    if (hasDirectId) {
                        add(
                            buildMap {
                                put("subjectId", item.id)
                                if (item.detailPath.isNotBlank()) put("detailPath", item.detailPath)
                                put("se", effectiveSe.toString())
                                put("ep", effectiveEp.toString())
                                put("source", "all")
                            }
                        )
                    } else if (cleanTitle.isNotBlank()) {
                        add(
                            buildMap {
                                put("title", cleanTitle)
                                if (!isMovie) {
                                    put("se", effectiveSe.toString())
                                    put("ep", effectiveEp.toString())
                                }
                                put("source", "all")
                            }
                        )
                    }
                }
            }

            for (params in queries) {
                val parsed = runCatching {
                    val (body, _) = getJson("/api/v1/stream", params)
                    CinePulseJsonParser.parseStreams(body, BASE_URL)
                }.getOrNull()
                if (parsed != null && parsed.first.isNotEmpty()) {
                    val labeled = parsed.first.map { opt ->
                        val tagged = if (isMovieLinkBdItem && !opt.label.contains("S2", ignoreCase = false)) {
                            opt.copy(label = "${opt.quality} • Server 2")
                        } else {
                            opt
                        }
                        decorateStream(tagged)
                    }
                    mergedWorkerStreams.addAll(labeled)
                    mergedWorkerCaptions.addAll(parsed.second)
                    break
                }
            }

            if (mergedWorkerStreams.isNotEmpty()) {
                mergedWorkerStreams to mergedWorkerCaptions
            } else {
                null
            }
        }

        val collectedStreams = mutableListOf<StreamOption>()
        val collectedCaptions = mutableListOf<CaptionTrack>()

        if (isMovieLinkBdItem) {
            // For MovieLinkBD titles: await Worker MLBD streams first!
            workerDeferred.await()?.let { (s, c) ->
                collectedStreams.addAll(s)
                collectedCaptions.addAll(c)
            }
            // Cross-match on MovieBox Direct ONLY if MLBD returned nothing so user still gets instant playback!
            if (collectedStreams.isEmpty() && cleanTitle.length >= 2) {
                val matched = runCatching {
                    movieBoxDirect.search(cleanTitle, 1, lang, safeMode = true)
                }.getOrDefault(emptyList())
                    .let { hits -> sameTitle(item, hits.filter { it.id.all(Char::isDigit) }) }
                if (matched != null) {
                    runCatching {
                        movieBoxDirect.getStreams(matched.id, matched.detailPath, effectiveSe, effectiveEp, lang)
                    }.getOrNull()?.let { fallbackPlay ->
                        collectedStreams.addAll(fallbackPlay.first.map(::decorateStream))
                        collectedCaptions.addAll(fallbackPlay.second)
                    }
                }
            }
        } else {
            // For MovieBox titles: Direct MovieBox responds in ~300ms — NEVER block it waiting 8s for Worker!
            val directRes = directDeferred.await()
            if (directRes != null) {
                collectedStreams.addAll(directRes.first.map { decorateStream(tagServer(it, 1)) })
                collectedCaptions.addAll(directRes.second)
            }
            val workerRes = if (collectedStreams.isNotEmpty()) {
                // Start-up pass: Server 1 already answered, so play right away; the full pass
                // that follows adds the worker's extra links.
                if (fast) { workerDeferred.cancel(); null }
                else withTimeoutOrNull(1300L) { workerDeferred.await() }
            } else {
                // Don't hang on a slow worker: Server 2 and the title search are waiting behind it.
                withTimeoutOrNull(7_000L) { workerDeferred.await() }
            }
            if (workerRes != null) {
                collectedStreams.addAll(workerRes.first)
                collectedCaptions.addAll(workerRes.second)
            }

            // Cross-match clean title on Direct MovieBox if still empty
            if (collectedStreams.isEmpty() && cleanTitle.length >= 2) {
                val matched = runCatching {
                    movieBoxDirect.search(cleanTitle, 1, lang, safeMode = true)
                }.getOrDefault(emptyList())
                    .let { hits -> sameTitle(item, hits.filter { it.id.all(Char::isDigit) && it.id != item.id }) }
                if (matched != null) {
                    runCatching {
                        movieBoxDirect.getStreams(matched.id, matched.detailPath, effectiveSe, effectiveEp, lang)
                    }.getOrNull()?.let { fallbackPlay ->
                        collectedStreams.addAll(fallbackPlay.first.map(::decorateStream))
                        collectedCaptions.addAll(fallbackPlay.second)
                    }
                }
            }
        }

        // Add Server 2's qualities of the same title (Server 1 titles).
        val s2Wait = if (collectedStreams.isEmpty()) 10_000L else 7_000L
        // Quick pass: only wait for Server 2 when Server 1 gave nothing (the full pass adds it later).
        val s2Extra = if (fast && collectedStreams.isNotEmpty()) emptyList()
            else withTimeoutOrNull(s2Wait) { server2MatchDeferred.await() }.orEmpty()
        if (!server2MatchDeferred.isCompleted) server2MatchDeferred.cancel()
        collectedStreams.addAll(s2Extra.map { decorateStream(tagServer(it, 2)) })

        // Smart MovieBox-grade mobile quality ranking: fast-starting 720p first, then 1080p, 480p, 360p!
        fun fastStartScore(option: StreamOption): Int {
            val res = Regex("(\\d{3,4})").find(option.quality)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 720
            val qualityScore = when {
                option.quality.contains("best", ignoreCase = true) -> 150 // huge file: never the first pick
                res in 700..760 -> 400 // 720p: crisp + instant <1s mobile startup
                res >= 1000 -> 350     // 1080p: ultra HD one tap away (or primary if no 720p)
                res in 460..560 -> 280 // 480p: fast fallback
                res in 300..400 -> 200 // 360p: low-data
                else -> 300
            }
            val sourceBonus = when {
                isMovieLinkBdItem && !option.url.contains("hakunaymatata", ignoreCase = true) -> 200
                !isMovieLinkBdItem && option.url.contains("hakunaymatata", ignoreCase = true) -> 120
                option.url.startsWith(BASE_URL) -> 100
                else -> 80
            }
            return qualityScore + sourceBonus
        }

        // "Auto" HLS links: each quality inside them becomes its own choice.
        val uniqueStreams = collectedStreams.distinctBy { it.url }
        val rankedStreams = (if (fast) uniqueStreams else HlsVariants.expand(uniqueStreams))
            .sortedByDescending { fastStartScore(it) }
        val dedupedCaptions = collectedCaptions.distinctBy { it.url }

        val result = rankedStreams to dedupedCaptions
        if (rankedStreams.isNotEmpty()) {
            streamCache[streamCacheKey] = TimedCacheEntry(result, System.currentTimeMillis() + CACHE_TTL_MS)
        }
        result
        }
    }

    suspend fun getCaptions(subjectId: String, streamId: String, detailPath: String = "movie"): List<CaptionTrack> {
        val direct = runCatching { movieBoxDirect.getCaptions(subjectId, streamId, detailPath) }
            .getOrDefault(emptyList())
        if (direct.isNotEmpty()) return direct
        if (!isApiKeyConfigured) return emptyList()
        val (body, _) = getJson(
            "/api/v1/captions",
            mapOf("subjectId" to subjectId, "streamId" to streamId)
        )
        return CinePulseJsonParser.parseCaptions(body)
    }

    suspend fun getRelated(subjectId: String, safeMode: Boolean): List<MediaItem> {
        if (subjectId.all(Char::isDigit)) {
            val direct = runCatching { movieBoxDirect.getRelated(subjectId, safeMode) }.getOrDefault(emptyList())
            if (direct.isNotEmpty()) return direct
        }
        if (!isApiKeyConfigured) return emptyList()
        val (body, _) = getJson("/api/v1/related", mapOf("subjectId" to subjectId))
        return CinePulseJsonParser.parseMediaList(body, safeMode)
    }

    suspend fun getComments(subjectId: String): List<CommentItem> {
        if (subjectId.all(Char::isDigit)) {
            val direct = runCatching { movieBoxDirect.getComments(subjectId) }.getOrDefault(emptyList())
            if (direct.isNotEmpty()) return direct
        }
        if (!isApiKeyConfigured) return emptyList()
        val (body, _) = getJson("/api/v1/comments", mapOf("subjectId" to subjectId))
        return CinePulseJsonParser.parseComments(body)
    }

    suspend fun getStaffDetail(member: CastMember, safeMode: Boolean): StaffDetail {
        val hasDirectStaffId = member.id.isNotBlank() && !member.id.startsWith("cast_")
        if (hasDirectStaffId && member.id.all(Char::isDigit)) {
            val directStaff = runCatching { movieBoxDirect.getStaffDetail(member, safeMode) }.getOrNull()
            if (directStaff != null && (directStaff.works.isNotEmpty() || directStaff.bio.isNotBlank())) {
                return directStaff
            }
        }
        if (isApiKeyConfigured && hasDirectStaffId) {
            val workerStaff = runCatching {
                val (body, _) = getJson("/api/v1/staff", mapOf("staffId" to member.id))
                CinePulseJsonParser.parseStaffDetail(body, member, safeMode)
            }.getOrNull()
            if (workerStaff != null && (workerStaff.works.isNotEmpty() || workerStaff.bio.isNotBlank())) {
                return workerStaff
            }
        }
        val works = runCatching {
            search(member.name, 1, ContentSource.ALL, safeMode)
        }.getOrDefault(emptyList())
        return StaffDetail(member = member, works = works)
    }

    suspend fun getStatus(): ApiStatusInfo {
        val workerStatus = if (isApiKeyConfigured) {
            runCatching {
                val (body, latency) = getJson("/api/v1/status")
                val status = CinePulseJsonParser.parseStatus(body, latency)
                status.copy(statusText = "CinePulse Edge • ${status.statusText}")
            }.getOrNull()
        } else {
            null
        }
        return workerStatus ?: movieBoxDirect.ping()
    }
}
