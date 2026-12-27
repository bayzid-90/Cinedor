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
import com.example.data.model.MediaCategoryType
import com.example.data.model.CastMember
import com.example.data.model.ReelItem
import com.example.data.model.SportsMatch
import com.example.data.model.StaffDetail
import com.example.data.model.StreamOption
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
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
        /** Video links are kept longer: an episode later, the next one and the other languages are still ready. */
        private const val LINKS_TTL_MS = 25 * 60_000L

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

    /** Home for Server 4: the site's newest uploads, then a shelf per list. */
    private suspend fun server4Home(): HomeFeed = supervisorScope {
        val shelves = listOf(
            Triple("s4_latest", "Latest uploads", ""),
            Triple("s4_bangla", "Bangla", "bangla"),
            Triple("s4_hindi", "Hindi", "hindi"),
            Triple("s4_series", "Web Series", "series"),
            Triple("s4_south", "South Indian", "south"),
            Triple("s4_english", "English", "english")
        ).map { (id, title, cat) ->
            async { HomeSection(id, title, withTimeoutOrNull(15_000L) { runCatching { Server4Client.catalog(cat, 1) }.getOrNull() }.orEmpty()) }
        }.map { it.await() }.filter { it.items.size >= 3 }
        val latest = shelves.firstOrNull()?.items.orEmpty()
        HomeFeed(banners = latest.take(6), sections = shelves, trendingItems = latest.take(20))
    }

    /** Home for Server 5: the site's home lists (Trending first), then a shelf per list. */
    private suspend fun server5Home(): HomeFeed = supervisorScope {
        val latest = async { HomeSection("s5_latest", "Trending", withTimeoutOrNull(15_000L) { runCatching { Server5Client.home(1) }.getOrNull() }.orEmpty()) }
        val shelves = listOf(
            Triple("s5_movies", "Movies", "movies"),
            Triple("s5_series", "Web Series", "series"),
            Triple("s5_bangla", "Bangla", "bangla"),
            Triple("s5_hindi", "Bollywood", "hindi"),
            Triple("s5_english", "Hollywood", "english"),
            Triple("s5_south", "South Indian", "south"),
            Triple("s5_korean", "Korean", "korean"),
            Triple("s5_anime", "Anime", "anime")
        ).map { (id, title, cat) ->
            async { HomeSection(id, title, withTimeoutOrNull(15_000L) { runCatching { Server5Client.catalog(cat, 1) }.getOrNull() }.orEmpty()) }
        }
        val all = (listOf(latest.await()) + shelves.map { it.await() }).filter { it.items.size >= 3 }
        val top = all.firstOrNull()?.items.orEmpty()
        HomeFeed(banners = top.take(6), sections = all, trendingItems = top.take(20))
    }

    /** Home for Server 6: the site's home lists (Trending first), then a shelf per list. */
    private suspend fun server6Home(): HomeFeed = supervisorScope {
        val latest = async { HomeSection("s6_latest", "Newly Added", withTimeoutOrNull(15_000L) { runCatching { Server6Client.home(1) }.getOrNull() }.orEmpty()) }
        val shelves = listOf(
            Triple("s6_movies", "Movies", "movies"),
            Triple("s6_series", "Web Series", "series"),
            Triple("s6_bangla", "Bangla", "bangla"),
            Triple("s6_hindi", "Bollywood", "bollywood"),
            Triple("s6_english", "Hollywood", "english"),
            Triple("s6_south", "South Indian", "south"),
            Triple("s6_korean", "Korean", "korean"),
            Triple("s6_anime", "Anime", "anime")
        ).map { (id, title, cat) ->
            async { HomeSection(id, title, withTimeoutOrNull(15_000L) { runCatching { Server6Client.catalog(cat, 1) }.getOrNull() }.orEmpty()) }
        }
        val all = (listOf(latest.await()) + shelves.map { it.await() }).filter { it.items.size >= 3 }
        val top = all.firstOrNull()?.items.orEmpty()
        HomeFeed(banners = top.take(6), sections = all, trendingItems = top.take(20))
    }

    /** Home for Server 7: the site's home lists (Trending first), then a shelf per list. */
    private suspend fun server7Home(): HomeFeed = supervisorScope {
        val latest = async { HomeSection("s7_latest", "Newly Added", withTimeoutOrNull(15_000L) { runCatching { Server7Client.home(1) }.getOrNull() }.orEmpty()) }
        val shelves = listOf(
            Triple("s7_movies", "Movies", "movies"),
            Triple("s7_series", "Web Series", "series"),
            Triple("s7_bangla", "Bangla", "bangla"),
            Triple("s7_hindi", "Bollywood", "bollywood"),
            Triple("s7_english", "Hollywood", "english"),
            Triple("s7_south", "South Indian", "south"),
            Triple("s7_korean", "Korean", "korean"),
            Triple("s7_chinese", "Chinese", "chinese"),
            Triple("s7_anime", "Anime", "anime")
        ).map { (id, title, cat) ->
            async { HomeSection(id, title, withTimeoutOrNull(15_000L) { runCatching { Server7Client.catalog(cat, 1) }.getOrNull() }.orEmpty()) }
        }
        val all = (listOf(latest.await()) + shelves.map { it.await() }).filter { it.items.size >= 3 }
        val top = all.firstOrNull()?.items.orEmpty()
        HomeFeed(banners = top.take(6), sections = all, trendingItems = top.take(20))
    }

    suspend fun getHome(
        source: ContentSource,
        language: ContentLanguage,
        safeMode: Boolean,
        forceRefresh: Boolean = false
    ): HomeFeed = withContext(Dispatchers.Default) {
        supervisorScope {
        val cacheKey = "${source.apiValue}:${language.forServers}:$safeMode"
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

        if (source == ContentSource.BDHD) {
            val feed = server4Home()
            if (feed.sections.isNotEmpty()) homeCache[cacheKey] = TimedCacheEntry(feed, System.currentTimeMillis() + CACHE_TTL_MS)
            else throw CinePulseApiException(message = "Server 4 isn't answering right now. Please tap Retry.", httpCode = 502)
            return@supervisorScope feed
        }

        if (source == ContentSource.RTALLY) {
            val feed = server5Home()
            if (feed.sections.isNotEmpty()) homeCache[cacheKey] = TimedCacheEntry(feed, System.currentTimeMillis() + CACHE_TTL_MS)
            else throw CinePulseApiException(message = "Server 5 isn't answering right now. Please tap Retry.", httpCode = 502)
            return@supervisorScope feed
        }

        if (source == ContentSource.FILMSOO) {
            val feed = server6Home()
            if (feed.sections.isNotEmpty()) homeCache[cacheKey] = TimedCacheEntry(feed, System.currentTimeMillis() + CACHE_TTL_MS)
            else throw CinePulseApiException(message = "Server 6 isn't answering right now. Please tap Retry.", httpCode = 502)
            return@supervisorScope feed
        }
        if (source == ContentSource.FMXBD) {
            val feed = server7Home()
            if (feed.sections.isNotEmpty()) homeCache[cacheKey] = TimedCacheEntry(feed, System.currentTimeMillis() + CACHE_TTL_MS)
            else throw CinePulseApiException(message = "Server 7 isn't answering right now. Please tap Retry.", httpCode = 502)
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
            movieBoxDirect.getHome(language.forServers, safeMode)
        } else {
            // Query Worker + Direct MovieBox in parallel inside supervisorScope so HTTP 502 never cancels failover!
            val workerDeferred = async {
                runCatching {
                    val (homeBody, _) = getJson(
                        "/api/v1/home",
                        mapOf("source" to source.apiValue, "lang" to language.forServers)
                    )
                    CinePulseJsonParser.parseHomeFeed(homeBody, safeMode)
                }.onFailure { err ->
                    Log.w(TAG, "Worker getHome failed (${err.message}); using Direct MovieBox failover")
                }.getOrNull()
            }
            val directDeferred = async {
                runCatching {
                    movieBoxDirect.getHome(language.forServers, safeMode)
                }.onFailure { err ->
                    Log.w(TAG, "Direct MovieBox getHome failed: ${err.message}")
                }.getOrNull()
            }
            val sportsDeferred = async { runCatching { getSportsMatches() }.getOrDefault(emptyList()) }
            val upcomingDeferred = async { runCatching { getUpcoming(source, safeMode, language.forServers) }.getOrDefault(emptyList()) }
            val trendingDeferred = async { runCatching { getTrending(source, safeMode, language.forServers) }.getOrDefault(emptyList()) }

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
                    // The match list (real leagues, logos, times) comes first; the rest only fills in.
                    sportsMatches = SportsTidy.tidy(
                        withTimeoutOrNull(2500L) { sportsDeferred.await() }.orEmpty()
                    ).ifEmpty { SportsTidy.tidy(primary.sportsMatches) }
                        .ifEmpty { if (source != ContentSource.MOVIELINKBD) SportsTidy.tidy(directFeed?.sportsMatches.orEmpty()) else emptyList() },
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
                        sportsMatches = SportsTidy.tidy(sportsDeferred.await()),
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
                SportsTidy.tidy(CinePulseJsonParser.parseSportsMatches(body))
            }.getOrDefault(emptyList())
            if (workerSports.isNotEmpty()) return workerSports
        }
        return SportsTidy.tidy(runCatching { movieBoxDirect.getSportsMatches() }.getOrDefault(emptyList()))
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
        if (source == ContentSource.BDHD && Server4Client.enabled) {
            return runCatching { Server4Client.catalog(category, page) }.getOrDefault(emptyList())
        }
        if (source == ContentSource.RTALLY && Server5Client.enabled) {
            return runCatching { Server5Client.catalog(category, page) }.getOrDefault(emptyList())
        }
        if (source == ContentSource.FILMSOO && Server6Client.enabled) {
            return runCatching { Server6Client.catalog(category, page) }.getOrDefault(emptyList())
        }
        if (source == ContentSource.FMXBD && Server7Client.enabled) {
            return runCatching { Server7Client.catalog(category, page) }.getOrDefault(emptyList())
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
            // Server 4 is searched on "All Servers" too (first page).
            val s4Search = async {
                if (page == 1 && Server4Client.enabled && (source == ContentSource.ALL || source == ContentSource.BDHD))
                    runCatching { withTimeoutOrNull(12_000L) { Server4Client.search(cleanQuery) } }.getOrNull().orEmpty()
                else emptyList()
            }
            // Server 5 is searched on "All Servers" too (first page).
            val s5Search = async {
                if (page == 1 && Server5Client.enabled && (source == ContentSource.ALL || source == ContentSource.RTALLY))
                    runCatching { withTimeoutOrNull(12_000L) { Server5Client.search(cleanQuery) } }.getOrNull().orEmpty()
                else emptyList()
            }
            // Server 6 is searched on "All Servers" too (first page).
            val s6Search = async {
                if (page == 1 && Server6Client.enabled && (source == ContentSource.ALL || source == ContentSource.FILMSOO))
                    runCatching { withTimeoutOrNull(12_000L) { Server6Client.search(cleanQuery) } }.getOrNull().orEmpty()
                else emptyList()
            }
            // Server 7 is searched on "All Servers" too (first page).
            val s7Search = async {
                if (page == 1 && Server7Client.enabled && (source == ContentSource.ALL || source == ContentSource.FMXBD))
                    runCatching { withTimeoutOrNull(12_000L) { Server7Client.search(cleanQuery) } }.getOrNull().orEmpty()
                else emptyList()
            }
            if (source == ContentSource.FILMSOO) return@supervisorScope rankByQuery(cleanQuery, s6Search.await())
            if (source == ContentSource.FMXBD) return@supervisorScope rankByQuery(cleanQuery, s7Search.await())
            if (source == ContentSource.RTALLY) {
                s2Search.cancel(); s3Search.cancel(); s4Search.cancel()
                return@supervisorScope rankByQuery(cleanQuery, s5Search.await())
            }
            if (source == ContentSource.BDHD) {
                s2Search.cancel(); s3Search.cancel(); s5Search.cancel()
                return@supervisorScope rankByQuery(cleanQuery, s4Search.await())
            }
            if (source == ContentSource.MOVIENEST) {
                s2Search.cancel(); s4Search.cancel(); s5Search.cancel()
                return@supervisorScope rankByQuery(cleanQuery, s3Search.await())
            }
            if (source == ContentSource.MOVIELINKBD) {
                s3Search.cancel(); s4Search.cancel(); s5Search.cancel()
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
                return@supervisorScope rankByQuery(cleanQuery, s2Search.await() + mb + s3Search.await() + s4Search.await() + s5Search.await() + s6Search.await() + s7Search.await())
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
                val own = server2Deferred.await() + s3Search.await() + s4Search.await() + s5Search.await() + s6Search.await() + s7Search.await()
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
            val s4Items = withTimeoutOrNull(6000L) { s4Search.await() }.orEmpty()
            val s5Items = withTimeoutOrNull(6000L) { s5Search.await() }.orEmpty()
            val s6Items = withTimeoutOrNull(6000L) { s6Search.await() }.orEmpty()
            val s7Items = withTimeoutOrNull(6000L) { s7Search.await() }.orEmpty()

            buildList {
                val maxLen = maxOf(combinedMb.size, mlbdItems.size, s3Items.size, s4Items.size, s5Items.size, s6Items.size, s7Items.size)
                for (i in 0 until maxLen) {
                    if (i < combinedMb.size) add(combinedMb[i])
                    if (i < mlbdItems.size) add(mlbdItems[i])
                    if (i < s3Items.size) add(s3Items[i])
                    if (i < s4Items.size) add(s4Items[i])
                    if (i < s5Items.size) add(s5Items[i])
                    if (i < s6Items.size) add(s6Items[i])
                    if (i < s7Items.size) add(s7Items[i])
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
        // Server 2's search has no pages: each page of the 18+ Zone asks it other words instead.
        val s2Words = when (page) {
            1 -> listOf("18+", "uncut", "ullu", "hot")
            2 -> listOf("kooku", "primeflix", "erotic", "18+ web series")
            3 -> listOf("unrated", "sensual", "bold", "adult")
            else -> emptyList()
        }
        val s2 = if (s2Words.isNotEmpty() && Server2Client.enabled) {
            s2Words.map { q -> async { runCatching { Server2Client.search(q) }.getOrDefault(emptyList()) } }
                .map { it.await().filter { item -> CinePulseJsonParser.isAdult(item) } }
        } else emptyList()
        // Server 4's 18+ posts (its adult categories are read only here).
        val s4 = if (Server4Client.enabled) listOf(runCatching { Server4Client.adult(page) }.getOrDefault(emptyList())) else emptyList()
        val s5 = if (Server5Client.enabled) listOf(runCatching { Server5Client.adult(page) }.getOrDefault(emptyList())) else emptyList()
        val s6 = if (Server6Client.enabled) listOf(runCatching { Server6Client.adult(page) }.getOrDefault(emptyList())) else emptyList()
        val s7 = if (Server7Client.enabled) listOf(runCatching { Server7Client.adult(page) }.getOrDefault(emptyList())) else emptyList()
        // Server 3's 18+ list (kept out of the rest of the app).
        val s3 = if (Server3Client.enabled) listOf(runCatching { Server3Client.adult(page) }.getOrDefault(emptyList())) else emptyList()
        val all = lists + s2 + s4 + s5 + s3 + s6 + s7
        val out = LinkedHashMap<String, MediaItem>()
        val longest = all.maxOfOrNull { it.size } ?: 0
        for (i in 0 until longest) all.forEach { l -> l.getOrNull(i)?.let { out.putIfAbsent(it.source + it.id, it) } }
        AdultRules.filter(out.values.toList())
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

        // A title from an API server's new list: that list says all there is, Server 1 adds the cast.
        if (ApiServers.numberOf(item) != null) return@supervisorScope withServer1Info(ApiServers.detail(item), lang, safeMode)

        // Server 3 titles: everything comes from its worker.
        if (Server3Client.isServer3(item)) {
            val own = runCatching { Server3Client.mediaDetail(item) }.getOrNull() ?: MediaDetail(item = item)
            if (own.seasons.isNotEmpty() || own.streams.isNotEmpty()) {
                detailCache[cacheKey] = TimedCacheEntry(own, System.currentTimeMillis() + CACHE_TTL_MS)
            }
            return@supervisorScope own
        }

        // Server 4 titles: the site's own post (story and cast come from Server 1's copy when it has one).
        if (Server4Client.isServer4(item)) {
            val own = runCatching { Server4Client.mediaDetail(item) }.getOrNull() ?: MediaDetail(item = item)
            // 18+ posts keep their own page (no other server has them).
            val full = if ((own.streams.isEmpty() && own.seasons.isEmpty()) || Server4Client.isAdult(own.item)) own else withServer1Info(own, lang, safeMode)
            if (own.streams.isNotEmpty() || own.seasons.isNotEmpty()) {
                detailCache[cacheKey] = TimedCacheEntry(full, System.currentTimeMillis() + CACHE_TTL_MS)
            }
            return@supervisorScope full
        }

        // Server 5 titles: the site's own post (story, genres, every season and episode).
        if (Server5Client.isServer5(item)) {
            val own = runCatching { Server5Client.mediaDetail(item) }.getOrNull() ?: MediaDetail(item = item)
            val full = if ((own.streams.isEmpty() && own.seasons.isEmpty()) || Server5Client.isAdult(own.item)) own else withServer1Info(own, lang, safeMode)
            if (own.streams.isNotEmpty() || own.seasons.isNotEmpty()) {
                detailCache[cacheKey] = TimedCacheEntry(full, System.currentTimeMillis() + CACHE_TTL_MS)
            }
            return@supervisorScope full
        }

        // Server 6 titles: the site's own post (story, genres, every season and episode).
        if (Server6Client.isServer6(item)) {
            val own = runCatching { Server6Client.mediaDetail(item) }.getOrNull() ?: MediaDetail(item = item)
            val full = if ((own.streams.isEmpty() && own.seasons.isEmpty()) || Server6Client.isAdult(own.item)) own else withServer1Info(own, lang, safeMode)
            if (own.streams.isNotEmpty() || own.seasons.isNotEmpty()) {
                detailCache[cacheKey] = TimedCacheEntry(full, System.currentTimeMillis() + CACHE_TTL_MS)
            }
            return@supervisorScope full
        }
        // Server 7 titles: the site's own post (story, genres, every season and episode).
        if (Server7Client.isServer7(item)) {
            val own = runCatching { Server7Client.mediaDetail(item) }.getOrNull() ?: MediaDetail(item = item)
            // Its files are looked up when playing, so a film's page has none here.
            val known = own.synopsis.isNotBlank() || own.audioLanguages.isNotEmpty() || own.seasons.isNotEmpty()
            val full = if (!known || Server7Client.isAdult(own.item)) own else withServer1Info(own, lang, safeMode)
            if (known) {
                detailCache[cacheKey] = TimedCacheEntry(full, System.currentTimeMillis() + CACHE_TTL_MS)
            }
            return@supervisorScope full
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
    /**
     * The names a title goes by. MovieBox keeps some dubs under another name ("OM Chapter 1: Udhiram …
     * [Hindi]" is the Hindi of "O.M: Operation Mole"); the other servers list it under the original's
     * name, so that name is looked up too. Its title page names the original (the Original dub).
     */
    suspend fun namesOf(item: MediaItem, lang: String): List<String> {
        val names = mutableListOf(item.title)
        val movieBox = item.id.isNotBlank() && item.id.all(Char::isDigit) &&
            !Server3Client.isServer3(item) && !Server4Client.isServer4(item) && !Server5Client.isServer5(item) && !Server6Client.isServer6(item) && !Server7Client.isServer7(item) && !item.source.equals(Server2Client.SOURCE, ignoreCase = true)
        if (!movieBox) return names
        val original = withTimeoutOrNull(5_000L) {
            runCatching { getDetails(item, true, lang).dubs.firstOrNull { it.original } }.getOrNull()
        } ?: return names
        if (original.subjectId == item.id) return names
        val name = withTimeoutOrNull(5_000L) {
            runCatching {
                getDetails(MediaItem(id = original.subjectId, title = "", detailPath = original.detailPath), true, lang).item.title
            }.getOrNull()
        }
        if (!name.isNullOrBlank() && TitleVersions.key(name) != TitleVersions.key(item.title)) names.add(name)
        return names
    }

    /** True when a copy holds this season (a movie, a copy with no season mark, or a range that covers it). */
    private fun holdsSeason(copy: MediaItem, season: Int): Boolean {
        if (season <= 0) return true
        val s = TitleVersions.parse(copy.title).season
        if (s.isEmpty()) return true
        val a = s.substringBefore('-').toIntOrNull() ?: return true
        val b = s.substringAfter('-').toIntOrNull() ?: a
        return season in a..b
    }

    /**
     * The copy on [server] among [hits] that the lists fold together with [item] (same name, year and
     * kind; the same rules everywhere), holding this season. Same language first.
     */
    private fun copyOn(server: Int, item: MediaItem, hits: List<MediaItem>, season: Int): MediaItem? {
        val pool = listOf(item) + hits.filter { TitleVersions.serverOf(it) == server && !(it.source == item.source && it.id == item.id) }
        val group = TitleVersions.groupsOf(pool).firstOrNull { g -> g.any { it === item } } ?: return null
        val fits = group.filter { it !== item && TitleVersions.serverOf(it) == server && holdsSeason(it, season) }
        val lang = TitleVersions.languageOf(item.title)
        return fits.firstOrNull { TitleVersions.languageOf(it.title) == lang } ?: TitleVersions.sort(fits).firstOrNull()
    }

    /** Server 3's links of the same title (for a title of another server), each marked "Server 3". */
    private suspend fun server3Copy(item: MediaItem, names: List<String>, season: Int, episode: Int, isMovie: Boolean): List<StreamOption> {
        if (!Server3Client.enabled || Server3Client.isServer3(item)) return emptyList()
        return copyStreams(3, item, names, season, isMovie, { Server3Client.search(it) }) { Server3Client.streams(it, season, episode) }
    }

    /** Server 4's files of the same title (for a title of another server), each marked "Server 4". */
    private suspend fun server4Copy(item: MediaItem, names: List<String>, season: Int, episode: Int, isMovie: Boolean): List<StreamOption> {
        if (!Server4Client.enabled || Server4Client.isServer4(item)) return emptyList()
        return copyStreams(4, item, names, season, isMovie, { Server4Client.search(it) }) { Server4Client.streams(it, season, episode) }
    }

    /** Server 5's player pages of the same title (for a title of another server), each marked "Server 5". */
    private suspend fun server5Copy(item: MediaItem, names: List<String>, season: Int, episode: Int, isMovie: Boolean): List<StreamOption> {
        if (!Server5Client.enabled || Server5Client.isServer5(item)) return emptyList()
        return copyStreams(5, item, names, season, isMovie, { Server5Client.search(it) }) { Server5Client.streams(it, season, episode) }
    }

    /** Server 6's files of the same title (for a title of another server), each marked "Server 6". */
    private suspend fun server6Copy(item: MediaItem, names: List<String>, season: Int, episode: Int, isMovie: Boolean): List<StreamOption> {
        if (!Server6Client.enabled || Server6Client.isServer6(item)) return emptyList()
        return copyStreams(6, item, names, season, isMovie, { Server6Client.search(it) }) { Server6Client.streams(it, season, episode) }
    }
    /** Server 7's files of the same title (for a title of another server), each marked "Server 7". */
    private suspend fun server7Copy(item: MediaItem, names: List<String>, season: Int, episode: Int, isMovie: Boolean): List<StreamOption> {
        if (!Server7Client.enabled || Server7Client.isServer7(item)) return emptyList()
        return copyStreams(7, item, names, season, isMovie, { Server7Client.search(it) }) { Server7Client.streams(it, season, episode) }
    }

    private suspend fun copyStreams(
        server: Int,
        item: MediaItem,
        names: List<String>,
        season: Int,
        isMovie: Boolean,
        search: suspend (String) -> List<MediaItem>,
        streams: suspend (MediaItem) -> List<StreamOption>
    ): List<StreamOption> {
        for (n in names) {
            val q = TitleVersions.searchName(n)
            if (q.length < 2) continue
            val hits = runCatching { search(q) }.getOrDefault(emptyList())
            // Played as a movie: compared as one (MovieBox lists some films as Drama).
            val asPlayed = item.copy(title = n, mediaType = if (isMovie) MediaCategoryType.MOVIE else item.mediaType)
            val copy = copyOn(server, asPlayed, hits, season) ?: continue
            return runCatching { streams(copy) }.getOrDefault(emptyList())
        }
        return emptyList()
    }

    private fun movieBoxTitle(item: MediaItem) = TitleVersions.serverOf(item) == 1 && item.id.isNotBlank() && item.id.all(Char::isDigit)

    /** While MovieBox gives no videos: which of its titles does Server 2 have? (see [VideoFirst.findOnTwo]) */
    suspend fun findOnServer2(items: List<MediaItem>, max: Int, onFound: suspend () -> Unit) {
        if (Server2Client.enabled) VideoFirst.findOnTwo(items, max, { Server2Client.has(it, it.isSeriesLike) }, onFound)
    }

    /** Finds out by itself whether MovieBox gives videos (see [VideoFirst]). */
    suspend fun checkMovieBox() = VideoFirst.check(
        { movieBoxDirect.getTrending(1) },
        { m -> val n = if (m.isSeriesLike) 1 else 0; movieBoxDirect.getStreams(m.id, m.detailPath, n, n).first.isNotEmpty() }
    )

    /** A title's links from every server, in the admin's order when the Admin panel has one for it. */
    suspend fun getStreams(
        item: MediaItem,
        isMovie: Boolean,
        season: Int,
        episode: Int,
        lang: String = "en",
        forceRefresh: Boolean = false,
        fast: Boolean = false
    ): Pair<List<StreamOption>, List<CaptionTrack>> {
        fun mark(l: List<StreamOption>) = QualityPlan.mark(item, isMovie, season, episode, Waiting.links(item, l))
        // The start-up look asks the API servers itself (see quickStart).
        val (found, captions) = if (fast) serverStreams(item, isMovie, season, episode, lang, forceRefresh, true)
            else withApiServers(item, isMovie, season, episode) { serverStreams(item, isMovie, season, episode, lang, forceRefresh, false) }
        val list = mark(found)
        val own6 = Server6Client.isServer6(item); val own7 = Server7Client.isServer7(item)
        if (movieBoxTitle(item) || own6 || own7) {
            val plays = list.any { QualityPlan.watch(it) != QualityPlan.Watch.NO }
            // Only the first episode (or the film) tells about the whole title, and only when both main servers answered.
            val sure = !fast && list.isEmpty() && (isMovie || season <= 1 && episode <= 1) &&
                (if (own6) withContext(Dispatchers.IO) { Server6Client.wasRead(item) } else if (own7) withContext(Dispatchers.IO) { Server7Client.wasRead(item) } else movieBoxDirect.onlyNotice(item.id)) &&
                (!Server2Client.enabled || System.currentTimeMillis() - Server2Client.answeredAt < 60_000L)
            if (plays || list.isEmpty()) VideoFirst.looked(item, plays, sure)
        }
        if (fast && QualityPlan.firstIsMissing(item, isMovie, season, episode, list)) {
            // The admin's first choice is on another server: wait for it (a few seconds at most).
            val full = withTimeoutOrNull(9_000L) { withApiServers(item, isMovie, season, episode) { serverStreams(item, isMovie, season, episode, lang) } }
            if (full != null && full.first.isNotEmpty()) return mark(full.first) to full.second.ifEmpty { captions }
        }
        return (if (fast) QuickRace.lightFirst(list) else list) to captions
    }

    /** A server that may hold a title of another server. A new server only needs its own line in [sideServers]. */
    private class SideServer(
        val number: Int,
        val on: () -> Boolean,
        val pages: Boolean = false,
        val copy: suspend (MediaItem, List<String>, Int, Int, Boolean) -> List<StreamOption>
    )

    // Server 4 isn't here: its files can only be saved, never played.
    private val sideServers = listOf(
        SideServer(3, { Server3Client.enabled }, pages = true, copy = ::server3Copy),
        SideServer(5, { Server5Client.enabled }, pages = true, copy = ::server5Copy),
        SideServer(6, { Server6Client.enabled }, copy = ::server6Copy),
        SideServer(7, { Server7Client.enabled }, copy = ::server7Copy)
    )

    /** MovieBox's own links; a film is sometimes kept there as season 1, episode 1 and the other way round. */
    private suspend fun movieBoxLinks(id: String, path: String, season: Int, episode: Int, lang: String): Pair<List<StreamOption>, List<CaptionTrack>>? {
        val first = runCatching { movieBoxDirect.getStreams(id, path, season, episode, lang) }.getOrNull()
        if (first != null && first.first.isNotEmpty() || movieBoxDirect.onlyNotice(id) || season > 1 || episode > 1) return first
        val other = if (season == 0) 1 else 0
        return runCatching { movieBoxDirect.getStreams(id, path, other, other, lang) }.getOrNull() ?: first
    }

    /**
     * The links of a title's other copies (each dub, and each server's own posts), for the full Download
     * list: [getStreams] takes one copy from each server. Asked together; a slow one is left out.
     */
    suspend fun copyLinks(
        item: MediaItem, copies: List<MediaItem>, isMovie: Boolean, season: Int, episode: Int, lang: String = "en"
    ): List<StreamOption> = coroutineScope {
        if ("Adult" in item.genres || CinePulseJsonParser.isAdult(item)) return@coroutineScope emptyList()
        val se = if (isMovie) 0 else season.coerceAtLeast(1); val ep = if (isMovie) 0 else episode.coerceAtLeast(1)
        val found = copies.filter { c -> !(c.source == item.source && c.id == item.id) && TitleVersions.serverAllowed(c) && Waiting.visible(c) && (isMovie || holdsSeason(c, se)) }
            .distinctBy { "${it.source.lowercase()}:${it.id}" }.take(14)
            .map { c -> async(Dispatchers.IO) { withTimeoutOrNull(14_000L) { runCatching { linksOfCopy(c, isMovie, se, ep, lang) }.getOrNull() }.orEmpty() } }
            .awaitAll().flatten()
        QualityPlan.mark(item, isMovie, season, episode, found)
    }

    private suspend fun linksOfCopy(c: MediaItem, isMovie: Boolean, season: Int, episode: Int, lang: String): List<StreamOption> {
        val server = TitleVersions.serverOf(c)
        val links = when (server) {
            1 -> if (VideoFirst.closed || c.id.isBlank() || !c.id.all(Char::isDigit)) emptyList() else movieBoxLinks(c.id, c.detailPath, season, episode, lang)?.first.orEmpty()
            2 -> if (!Server2Client.enabled || (Server2Client.kindOf(c) == "movies") != isMovie) emptyList()
                else Server2Client.streams(c, season, episode) + Server2Client.qualities(c, season, episode)
            3 -> if (Server3Client.enabled) Server3Client.streams(c, season, episode) else emptyList()
            4 -> if (Server4Client.enabled) Server4Client.streams(c, season, episode) else emptyList()
            5 -> if (Server5Client.enabled) Server5Client.streams(c, season, episode) else emptyList()
            6 -> if (Server6Client.enabled) Server6Client.streams(c, season, episode) else emptyList()
            7 -> if (Server7Client.enabled) Server7Client.streams(c, season, episode) else emptyList()
            else -> emptyList()
        }
        // The copy's own name says its language when the link doesn't.
        val spoken = TitleVersions.languageOf(c)
        return links.map { o -> dressed(if (o.audioLanguage.isBlank() && spoken != "Original") o.copy(audioLanguage = spoken) else o, server) }
    }

    /** The link marked with its server, with the headers that server's files want. */
    private fun dressed(o: StreamOption, server: Int): StreamOption {
        val tagged = if (o.label.contains("Server", ignoreCase = true)) o else o.copy(label = o.label.ifBlank { o.quality }.ifBlank { "Auto" } + " • Server $server")
        val h = LinkedHashMap<String, String>()
        if (server == 1) {
            h["User-Agent"] = MovieBoxDirectClient.CHROME_USER_AGENT
            h["Referer"] = MovieBoxDirectClient.DEFAULT_REFERER
            h.putAll(MovieBoxDirectClient.CHROME_VIDEO_HEADERS)
            tagged.headers.forEach { (k, v) -> if (!k.equals("Origin", ignoreCase = true) && v.isNotBlank()) h.putIfAbsent(k, v) }
        } else {
            h.putAll(tagged.headers)
            h.putIfAbsent("User-Agent", MovieBoxDirectClient.CHROME_USER_AGENT)
        }
        return tagged.copy(headers = h)
    }

    /** Start-up: all servers that are on are asked at once; see [QuickRace]. */
    private suspend fun quickStart(
        scope: kotlinx.coroutines.CoroutineScope,
        item: MediaItem,
        isMovie: Boolean,
        season: Int,
        episode: Int,
        lang: String
    ): Pair<List<StreamOption>, List<CaptionTrack>> {
        val home = when {
            Server4Client.isServer4(item) -> 4
            item.source.equals(Server2Client.SOURCE, ignoreCase = true) -> 2
            else -> TitleVersions.serverOf(item)
        }
        val language = Server2Client.knownLanguage(item)
        val names = listOf(item.title)
        val runners = mutableListOf<QuickRace.Runner>()
        val hasOwnId = item.id.isNotBlank() && item.id.all(Char::isDigit)
        runners += QuickRace.Runner(1) {
            val r = if (home == 1 && hasOwnId) movieBoxLinks(item.id, item.detailPath, season, episode, lang) else {
                val q = TitleVersions.searchName(item.title)
                // While MovieBox gives only its notice, its copy of another server's title isn't looked for.
                val hits = if (q.length < 2 || VideoFirst.closed) emptyList() else movieBoxDirect.search(q, 1, lang, safeMode = true).filter { it.id.isNotBlank() && it.id.all(Char::isDigit) }
                copyOn(1, if (isMovie) item.copy(mediaType = MediaCategoryType.MOVIE) else item, hits, season)
                    ?.let { movieBoxDirect.getStreams(it.id, it.detailPath, season, episode, lang) }
            }
            r?.let { (s, c) -> QuickRace.Answer(1, s.map { dressed(it, 1) }, c, own = home == 1) }
        }
        if (Server2Client.enabled) runners += QuickRace.Runner(2) {
            if (home == 2 && item.id.startsWith("/")) QuickRace.Answer(2, Server2Client.streams(item, season, episode).map { dressed(it, 2) }, own = true)
            else Server2Client.copyByTitle(item.title, item.year, !isMovie, season, episode, quick = true)
                .let { c -> QuickRace.Answer(2, c.streams.map { dressed(it, 2) }, sure = c.sure) }
        }
        val own: (suspend () -> List<StreamOption>)? = when (home) {
            3 -> ({ Server3Client.streams(item, season, episode) })
            4 -> ({ Server4Client.streams(item, season, episode) })
            5 -> ({ Server5Client.streams(item, season, episode) })
            6 -> ({ Server6Client.streams(item, season, episode) })
            7 -> ({ Server7Client.streams(item, season, episode) })
            else -> null
        }
        if (own != null) runners += QuickRace.Runner(home, pages = home == 3 || home == 5) { QuickRace.Answer(home, own(), own = true) }
        sideServers.filter { it.number != home && it.on() }.forEach { s ->
            runners += QuickRace.Runner(s.number, s.pages) { QuickRace.Answer(s.number, s.copy(item, names, season, episode, isMovie)) }
        }
        // Added in the Admin app with a link and a key.
        val ask = ApiServers.askFor(item, isMovie, season, episode)
        ApiServers.all.filter { it.works }.forEach { s ->
            runners += QuickRace.Runner(s.n) { ApiServers.ask(s, ask)?.let { QuickRace.Answer(s.n, it.streams, it.captions, sure = it.named) } }
        }
        val got = QuickRace.run(scope, runners, language) { l ->
            !QualityPlan.firstIsMissing(item, isMovie, season, episode, QualityPlan.mark(item, isMovie, season, episode, l))
        }
        // The title's own small picture plays, unless Server 2 has the very same video, in the same known language, bigger.
        val small = got.firstOrNull { it.own && it.server == 1 && QuickRace.grade(it, language) == 2 }
        val ordered = if (small == null) got.flatMap { it.streams } else {
            val bigger = got.firstOrNull { it.server == 2 }?.let { Server2Client.startable(Server2Client.Copy(it.streams, it.sure), language) }.orEmpty()
            small.streams + bigger
        }
        return ordered.distinctBy { it.url.ifBlank { "dl:" + it.downloadPage } } to got.flatMap { it.captions }.distinctBy { it.url }
    }

    /** The servers' links with those of the Admin app's API servers after them, asked at the same time. */
    private suspend fun withApiServers(
        item: MediaItem, isMovie: Boolean, season: Int, episode: Int,
        servers: suspend () -> Pair<List<StreamOption>, List<CaptionTrack>>
    ): Pair<List<StreamOption>, List<CaptionTrack>> = coroutineScope {
        if (ApiServers.all.none { it.works } || "Adult" in item.genres || CinePulseJsonParser.isAdult(item)) return@coroutineScope servers()
        val extra = async(Dispatchers.IO) {
            withTimeoutOrNull(9_000L) { ApiServers.links(item, isMovie, season, episode).let { (l, c) -> HlsVariants.expand(l) to c } }
        }
        val own = servers()
        val (links, subs) = extra.await() ?: return@coroutineScope own
        (own.first + links).distinctBy { it.url.ifBlank { "dl:" + it.downloadPage } } to (own.second + subs).distinctBy { it.url }
    }

    private suspend fun serverStreams(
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
        // Side lookups run on their own: the answer goes back the moment it is ready, and a slow
        // server call that was let go (its network read can't be stopped at once) never holds it up.
        val side = kotlinx.coroutines.CoroutineScope(Dispatchers.IO + kotlinx.coroutines.SupervisorJob())
        // Another episode was picked: what is still being looked up for this one stops as well.
        coroutineContext[kotlinx.coroutines.Job]?.invokeOnCompletion { if (it is kotlinx.coroutines.CancellationException) side.coroutineContext[kotlinx.coroutines.Job]?.cancel() }
        val effectiveSe = if (isMovie) 0 else season.coerceAtLeast(1)
        val effectiveEp = if (isMovie) 0 else episode.coerceAtLeast(1)
        // Server 3 title: its own links (the site's player pages), and in the full pass the same
        // title's files on Server 1 and Server 2, so every server's qualities are listed together.
        val isS3 = Server3Client.isServer3(item)
        // An 18+ post of Server 4: its own links only (no other server has it).
        if (Server4Client.isServer4(item) && ("Adult" in item.genres || CinePulseJsonParser.isAdult(item))) {
            return@supervisorScope runCatching { Server4Client.streams(item, effectiveSe, effectiveEp) }.getOrDefault(emptyList()) to emptyList()
        }
        // An 18+ title of Server 3: its own links only (other servers' same-name titles are other films).
        if (isS3 && ("Adult" in item.genres || CinePulseJsonParser.isAdult(item))) {
            return@supervisorScope runCatching { Server3Client.streams(item, effectiveSe, effectiveEp) }.getOrDefault(emptyList()) to emptyList()
        }
        val isS5 = Server5Client.isServer5(item)
        if (isS5 && ("Adult" in item.genres || CinePulseJsonParser.isAdult(item))) {
            return@supervisorScope runCatching { Server5Client.streams(item, effectiveSe, effectiveEp) }.getOrDefault(emptyList()) to emptyList()
        }
        val isS6 = Server6Client.isServer6(item)
        if (isS6 && ("Adult" in item.genres || CinePulseJsonParser.isAdult(item))) {
            return@supervisorScope runCatching { Server6Client.streams(item, effectiveSe, effectiveEp) }.getOrDefault(emptyList()) to emptyList()
        }
        val isS7 = Server7Client.isServer7(item)
        if (isS7 && ("Adult" in item.genres || CinePulseJsonParser.isAdult(item))) {
            return@supervisorScope runCatching { Server7Client.streams(item, effectiveSe, effectiveEp) }.getOrDefault(emptyList()) to emptyList()
        }
        if (fast) {
            val quickKey = "quick:${item.source}:${item.id}:${item.title}:$effectiveSe:$effectiveEp:$lang"
            if (!forceRefresh) streamCache.getFresh(quickKey)?.let { return@supervisorScope it }
            val quick = quickStart(side, item, isMovie, effectiveSe, effectiveEp, lang)
            if (quick.first.isNotEmpty()) streamCache[quickKey] = TimedCacheEntry(quick, System.currentTimeMillis() + LINKS_TTL_MS)
            // Nothing anywhere: the full pass (which the app runs next) looks again, more widely.
            if (quick.first.isNotEmpty() || !isApiKeyConfigured) return@supervisorScope quick
        }
        if (isS3 || isS5 || isS6 || isS7 || Server4Client.isServer4(item)) {
            val key = "${item.source}:${item.id}:$effectiveSe:$effectiveEp" + if (fast) ":fast" else ""
            if (!forceRefresh) streamCache.getFresh(key)?.let { return@supervisorScope it }
            // Server 3 and Server 5 links are web pages, which start slowly: even the start-up pass
            // looks a few seconds for the same title's real file on another server and plays that first.
            val pagesOnly = fast && (isS3 || isS5)
            val skipOthers = fast && !pagesOnly
            val s1 = side.async {
                if (skipOthers) null else withTimeoutOrNull(12_000L) {
                    val q = TitleVersions.searchName(item.title)
                    val hits = if (q.length < 2) emptyList() else runCatching { movieBoxDirect.search(q, 1, lang, safeMode = true) }
                        .getOrDefault(emptyList()).filter { it.id.isNotBlank() && it.id.all(Char::isDigit) }
                    val asPlayed = if (isMovie) item.copy(mediaType = MediaCategoryType.MOVIE) else item
                    val copy = copyOn(1, asPlayed, hits, effectiveSe) ?: return@withTimeoutOrNull null
                    runCatching { movieBoxDirect.getStreams(copy.id, copy.detailPath, effectiveSe, effectiveEp, lang) }.getOrNull()
                }
            }
            val s2 = side.async {
                if (skipOthers || !Server2Client.enabled) emptyList() else withTimeoutOrNull(12_000L) {
                    runCatching { Server2Client.streamsByTitle(item.title, item.year, !isMovie, effectiveSe, effectiveEp) }.getOrNull()
                }.orEmpty()
            }
            // The other site's copy (Server 3 for a Server 4 title, and the other way round).
            val webSite = side.async {
                val none = Triple(emptyList<StreamOption>(), emptyList<StreamOption>(), emptyList<StreamOption>())
                if (skipOthers) none else withTimeoutOrNull(12_000L) {
                    val names = listOf(item.title)
                    coroutineScope {
                        val a = side.async { if (isS3) emptyList<StreamOption>() else server3Copy(item, names, effectiveSe, effectiveEp, isMovie) }
                        val b = side.async { if (Server4Client.isServer4(item)) emptyList<StreamOption>() else server4Copy(item, names, effectiveSe, effectiveEp, isMovie) }
                        val c = side.async { if (isS5) emptyList<StreamOption>() else server5Copy(item, names, effectiveSe, effectiveEp, isMovie) }
                        val d = side.async { if (isS6) emptyList<StreamOption>() else server6Copy(item, names, effectiveSe, effectiveEp, isMovie) }
                        val e = side.async { if (isS7) emptyList<StreamOption>() else server7Copy(item, names, effectiveSe, effectiveEp, isMovie) }
                        // Server 4's, 6's and 7's files are real files: they go with the files, the web pages after.
                        Triple(a.await(), d.await() + e.await() + b.await(), c.await())
                    }
                } ?: none
            }
            val own = runCatching {
                when {
                    isS3 -> Server3Client.streams(item, effectiveSe, effectiveEp)
                    isS5 -> Server5Client.streams(item, effectiveSe, effectiveEp)
                    isS6 -> Server6Client.streams(item, effectiveSe, effectiveEp)
                    isS7 -> Server7Client.streams(item, effectiveSe, effectiveEp)
                    else -> Server4Client.streams(item, effectiveSe, effectiveEp)
                }
            }.getOrDefault(emptyList())
            if (pagesOnly) {
                // Wait at most ~4 s (counted from now) for another server's file; whatever is late is dropped.
                val until = System.currentTimeMillis() + 4_000L
                suspend fun <T> late(d: kotlinx.coroutines.Deferred<T>): T? =
                    withTimeoutOrNull((until - System.currentTimeMillis()).coerceAtLeast(1L)) { d.await() }.also { if (it == null) d.cancel() }
                val mbQuick = late(s1)
                val s2Quick = late(s2).orEmpty()
                val sites = late(webSite)
                val files = mbQuick?.first.orEmpty().map { o ->
                    val tagged = if (o.label.contains("Server", ignoreCase = true)) o else o.copy(label = o.label.ifBlank { o.quality }.ifBlank { "Auto" } + " • Server 1")
                    val h = LinkedHashMap<String, String>()
                    h["User-Agent"] = MovieBoxDirectClient.CHROME_USER_AGENT
                    h["Referer"] = MovieBoxDirectClient.DEFAULT_REFERER
                    h.putAll(MovieBoxDirectClient.CHROME_VIDEO_HEADERS)
                    tagged.headers.forEach { (k, v) -> if (!k.equals("Origin", ignoreCase = true) && v.isNotBlank()) h.putIfAbsent(k, v) }
                    tagged.copy(headers = h)
                } + s2Quick.map { o ->
                    val tagged = if (o.label.contains("Server", ignoreCase = true)) o else o.copy(label = o.label.ifBlank { o.quality }.ifBlank { "Auto" } + " • Server 2")
                    tagged.copy(headers = LinkedHashMap(tagged.headers).apply { putIfAbsent("User-Agent", MovieBoxDirectClient.CHROME_USER_AGENT) })
                } + sites?.second.orEmpty()
                // A dubbed copy (e.g. Bangla) keeps its own language first; other servers' files may be another language.
                val dubCopy = TitleVersions.languageOf(item) != "Original"
                val quick = ((if (dubCopy) own + files else files + own) + sites?.first.orEmpty() + sites?.third.orEmpty()).distinctBy { it.url.ifBlank { "dl:" + it.downloadPage } }
                val result = quick to mbQuick?.second.orEmpty()
                if (quick.isNotEmpty()) streamCache[key] = TimedCacheEntry(result, System.currentTimeMillis() + LINKS_TTL_MS)
                return@supervisorScope result
            }
            val mb = s1.await()
            val other = mb?.first.orEmpty().map { o ->
                val tagged = if (o.label.contains("Server", ignoreCase = true)) o else o.copy(label = o.label.ifBlank { o.quality }.ifBlank { "Auto" } + " • Server 1")
                val h = LinkedHashMap<String, String>()
                h["User-Agent"] = MovieBoxDirectClient.CHROME_USER_AGENT
                h["Referer"] = MovieBoxDirectClient.DEFAULT_REFERER
                h.putAll(MovieBoxDirectClient.CHROME_VIDEO_HEADERS)
                tagged.headers.forEach { (k, v) -> if (!k.equals("Origin", ignoreCase = true) && v.isNotBlank()) h.putIfAbsent(k, v) }
                tagged.copy(headers = h)
            } + s2.await().map { o ->
                val tagged = if (o.label.contains("Server", ignoreCase = true)) o else o.copy(label = o.label.ifBlank { o.quality }.ifBlank { "Auto" } + " • Server 2")
                tagged.copy(headers = LinkedHashMap(tagged.headers).apply { putIfAbsent("User-Agent", MovieBoxDirectClient.CHROME_USER_AGENT) })
            }
            // The opened copy's own links stay first; Server 3's web pages go last (they play in a web view).
            val (s3Pages, s4Files, s5Pages) = webSite.await()
            val all = (own + HlsVariants.expand((other + s4Files).distinctBy { it.url.ifBlank { "dl:" + it.downloadPage } }) + s3Pages + s5Pages).distinctBy { it.url.ifBlank { "dl:" + it.downloadPage } }
            val result = all to mb?.second.orEmpty()
            if (all.isNotEmpty()) streamCache[key] = TimedCacheEntry(result, System.currentTimeMillis() + LINKS_TTL_MS)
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
                    (h.isSeriesLike == !isMovie || (isMovie && item.year.isNotBlank() && h.year == item.year))
            } ?: return null
            return runCatching { movieBoxDirect.getStreams(best.id, best.detailPath, effectiveSe, effectiveEp, lang) }.getOrNull()
        }

        // Server 2's copy of a Server 1 title (started now, added below when it arrives).
        // Also started in the quick start-up pass: when Server 1 has nothing, playback starts from
        // Server 2 right away instead of after a second, full lookup.
        val server2MatchDeferred = side.async {
            if (!isMovieLinkBdItem && Server2Client.enabled) {
                withTimeoutOrNull(10_000L) {
                    Server2Client.copyByTitle(item.title, item.year, !isMovie, effectiveSe, effectiveEp, quick = fast)
                }
            } else null
        }

        // The names this title goes by, and Server 3's copy (full pass only).
        val namesDeferred = side.async { if (fast) listOf(item.title) else namesOf(item, lang) }
        // Server 3's and Server 5's copies: both web player pages, listed after the files.
        val server3MatchDeferred = side.async {
            if (fast) emptyList() else coroutineScope {
                val s3 = side.async { if (!Server3Client.enabled) emptyList() else withTimeoutOrNull(14_000L) { server3Copy(item, namesDeferred.await(), effectiveSe, effectiveEp, isMovie) }.orEmpty() }
                val s5 = side.async { if (!Server5Client.enabled) emptyList() else withTimeoutOrNull(14_000L) { server5Copy(item, namesDeferred.await(), effectiveSe, effectiveEp, isMovie) }.orEmpty() }
                s3.await() + s5.await()
            }
        }
        // Server 2's copy under the original's name, when this copy has another name.
        suspend fun server2ByOtherName(): List<StreamOption> {
            if (fast || isMovieLinkBdItem || !Server2Client.enabled) return emptyList()
            val others = withTimeoutOrNull(6_000L) { namesDeferred.await() }.orEmpty().drop(1)
            for (n in others) {
                val found = withTimeoutOrNull(10_000L) {
                    runCatching { Server2Client.streamsByTitle(n, item.year, !isMovie, effectiveSe, effectiveEp) }.getOrNull()
                }.orEmpty()
                if (found.isNotEmpty()) return found
            }
            return emptyList()
        }
        val server4MatchDeferred = side.async {
            if (fast || !Server4Client.enabled) emptyList()
            else withTimeoutOrNull(14_000L) { server4Copy(item, namesDeferred.await(), effectiveSe, effectiveEp, isMovie) }.orEmpty()
        }
        // Server 6's copy: real files, listed after Server 1's and 2's (most are a whole season in one file).
        val server6MatchDeferred = side.async {
            if (fast || !Server6Client.enabled) emptyList()
            else withTimeoutOrNull(14_000L) { server6Copy(item, namesDeferred.await(), effectiveSe, effectiveEp, isMovie) }.orEmpty()
        }
        suspend fun server6Extra(): List<StreamOption> =
            if (fast) { server6MatchDeferred.cancel(); emptyList() }
            else (withTimeoutOrNull(14_000L) { server6MatchDeferred.await() } ?: emptyList<StreamOption>().also { server6MatchDeferred.cancel() })
        // Server 7's copy: real files, listed after Server 1's and 2's (most are a whole season in one file).
        val server7MatchDeferred = side.async {
            if (fast || !Server7Client.enabled) emptyList()
            else withTimeoutOrNull(14_000L) { server7Copy(item, namesDeferred.await(), effectiveSe, effectiveEp, isMovie) }.orEmpty()
        }
        suspend fun server7Extra(): List<StreamOption> =
            if (fast) { server7MatchDeferred.cancel(); emptyList() }
            else (withTimeoutOrNull(14_000L) { server7MatchDeferred.await() } ?: emptyList<StreamOption>().also { server7MatchDeferred.cancel() })
        suspend fun server4Extra(): List<StreamOption> =
            if (fast) { server4MatchDeferred.cancel(); emptyList() }
            else (withTimeoutOrNull(14_000L) { server4MatchDeferred.await() } ?: emptyList<StreamOption>().also { server4MatchDeferred.cancel() })
        suspend fun server3Extra(): List<StreamOption> =
            if (fast) { server3MatchDeferred.cancel(); emptyList() }
            else (withTimeoutOrNull(14_000L) { server3MatchDeferred.await() } ?: emptyList<StreamOption>().also { server3MatchDeferred.cancel() })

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
            val mbDeferred = side.async { if (fast) null else withTimeoutOrNull(8_000L) { movieBoxMatch() } }
            // Full pass: the movie's own 480p / 720p / 1080p / 4K files join the player's links.
            val filesDeferred = side.async { if (fast) emptyList() else runCatching { Server2Client.qualities(item, effectiveSe, effectiveEp) }.getOrDefault(emptyList()) }
            // The 480p / 720p / 1080p / 4K files are added even when the player gave no link of its own.
            val own = runCatching { Server2Client.streams(item, effectiveSe, effectiveEp) }.getOrDefault(emptyList())
                .let { base -> if (fast) base else (base + (withTimeoutOrNull(12_000L) { filesDeferred.await() }.orEmpty())).distinctBy { it.url.ifBlank { "dl:" + it.downloadPage } } }
            if (own.isNotEmpty() && fast) {
                val quick = own.map { tagServer(it, 2) }.distinctBy { it.url } to emptyList<CaptionTrack>()
                streamCache[streamCacheKey] = TimedCacheEntry(quick, System.currentTimeMillis() + LINKS_TTL_MS)
                return@supervisorScope quick
            }
            if (own.isNotEmpty()) {
                // Don't hold playback back long: the other server gets ~4 s more at most.
                val mb = withTimeoutOrNull(4_000L) { mbDeferred.await() }.also { if (it == null) mbDeferred.cancel() }
                val merged = HlsVariants.expand(
                    (own.map { tagServer(it, 2) } + mb?.first.orEmpty().map { decorateStream(tagServer(it, 1)) } + server4Extra()).distinctBy { it.url.ifBlank { "dl:" + it.downloadPage } }
                ) + server6Extra() + server7Extra() + server3Extra()
                val result = merged to mb?.second.orEmpty()
                streamCache[streamCacheKey] = TimedCacheEntry(result, System.currentTimeMillis() + LINKS_TTL_MS)
                return@supervisorScope result
            }
            mbDeferred.cancel()
        }

        // Launch Direct MovieBox and CinePulse Worker (MovieLinkBD + Proxy) concurrently!
        val directDeferred = side.async {
            if (isMovieBoxItem && hasDirectId) {
                val primary = runCatching {
                    movieBoxDirect.getStreams(item.id, item.detailPath, effectiveSe, effectiveEp, lang)
                }.getOrNull()
                if (primary != null && primary.first.isNotEmpty()) return@async primary
                if (movieBoxDirect.onlyNotice(item.id)) return@async primary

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

        val workerDeferred = side.async {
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

            // Cross-match clean title on Direct MovieBox if still empty (its notice means another copy won't play either)
            if (collectedStreams.isEmpty() && cleanTitle.length >= 2 && !movieBoxDirect.onlyNotice(item.id)) {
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
        // Start-up pass and nothing on Server 1: the other servers are asked at once too, for when Server 2 has nothing.
        val nothing = fast && collectedStreams.isEmpty()
        val names1 = listOf(item.title)
        val quickFiles = side.async { if (!nothing || !Server4Client.enabled) emptyList() else runCatching { server4Copy(item, names1, effectiveSe, effectiveEp, isMovie) }.getOrDefault(emptyList()) }
        val quickSix = side.async { if (!nothing || !Server6Client.enabled) emptyList() else runCatching { server6Copy(item, names1, effectiveSe, effectiveEp, isMovie) }.getOrDefault(emptyList()) }
        val quickSeven = side.async { if (!nothing || !Server7Client.enabled) emptyList() else runCatching { server7Copy(item, names1, effectiveSe, effectiveEp, isMovie) }.getOrDefault(emptyList()) }
        val quickPages = listOf(
            side.async { if (!nothing || !Server3Client.enabled) emptyList() else runCatching { server3Copy(item, names1, effectiveSe, effectiveEp, isMovie) }.getOrDefault(emptyList()) },
            side.async { if (!nothing || !Server5Client.enabled) emptyList() else runCatching { server5Copy(item, names1, effectiveSe, effectiveEp, isMovie) }.getOrDefault(emptyList()) }
        )
        val s2Wait = if (collectedStreams.isEmpty()) 10_000L else 7_000L
        // Quick pass: only wait for Server 2 when Server 1 gave nothing (the full pass adds it later).
        val ownBest = collectedStreams.maxOfOrNull { QualityPlan.valueOf(it.quality) } ?: 0
        val startLanguage = Server2Client.knownLanguage(item)
        val s2Extra = when {
            !fast || collectedStreams.isEmpty() -> withTimeoutOrNull(s2Wait) { server2MatchDeferred.await() }?.streams.orEmpty()
            // Server 1 only has 480p or less: a moment more for Server 2's 720p / 1080p of the very same video.
            // Only when its language is known, so nobody waits for nothing.
            ownBest in 1..699 && startLanguage.isNotEmpty() -> withTimeoutOrNull(3_500L) { server2MatchDeferred.await() }
                ?.let { Server2Client.startable(it, startLanguage) }.orEmpty()
            else -> emptyList()
        }
        if (!server2MatchDeferred.isCompleted) server2MatchDeferred.cancel()
        collectedStreams.addAll(s2Extra.ifEmpty { server2ByOtherName() }.map { decorateStream(tagServer(it, 2)) })
        // Server 4's files of the same title (direct MP4s: ranked with the others).
        collectedStreams.addAll(server4Extra())
        // Servers 6 and 7 first: their files play, Server 4's can only be saved.
        if (nothing && collectedStreams.isEmpty()) collectedStreams.addAll(withTimeoutOrNull(7_000L) { quickSix.await() }.orEmpty())
        if (nothing && collectedStreams.isEmpty()) collectedStreams.addAll(withTimeoutOrNull(7_000L) { quickSeven.await() }.orEmpty())
        if (nothing && collectedStreams.isEmpty()) collectedStreams.addAll(withTimeoutOrNull(6_000L) { quickFiles.await() }.orEmpty())
        val quickOther = if (nothing && collectedStreams.isEmpty()) withTimeoutOrNull(6_000L) { quickPages.flatMap { it.await() } }.orEmpty() else emptyList()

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
        val uniqueStreams = collectedStreams.distinctBy { it.url.ifBlank { "dl:" + it.downloadPage } }
        // Server 3's links are web pages: listed after every playable file, never picked first.
        val rankedStreams = ((if (fast) uniqueStreams else HlsVariants.expand(uniqueStreams))
            .sortedByDescending { fastStartScore(it) } + server6Extra() + server7Extra() + quickOther + server3Extra()).distinctBy { it.url.ifBlank { "dl:" + it.downloadPage } }
        val dedupedCaptions = collectedCaptions.distinctBy { it.url }

        val result = rankedStreams to dedupedCaptions
        if (rankedStreams.isNotEmpty()) {
            streamCache[streamCacheKey] = TimedCacheEntry(result, System.currentTimeMillis() + LINKS_TTL_MS)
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
