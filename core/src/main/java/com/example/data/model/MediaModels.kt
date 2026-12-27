package com.example.data.model

enum class ContentSource(val apiValue: String, val label: String) {
    // Labels are what viewers see: the content providers' names are not shown in the app.
    ALL("all", "All Servers"),
    // Shown as Cinedor 1…7: the servers that give files to save (1, 2, 4) are numbered first.
    MOVIEBOX("moviebox", "Cinedor 1"),
    MOVIELINKBD("movielinkbd", "Cinedor 2"),
    BDHD("bdhd", "Cinedor 3"),
    MOVIENEST("movienest", "Cinedor 4"),
    RTALLY("rtally", "Cinedor 5"),
    FILMSOO("filmsoo", "Cinedor 6"),
    FMXBD("fmxbd", "Cinedor 7");

    companion object {
        fun fromApi(value: String?): ContentSource =
            entries.firstOrNull { it.apiValue.equals(value, ignoreCase = true) } ?: ALL
    }
}

enum class ContentLanguage(val code: String, val label: String) {
    EN("en", "English"),
    HI("hi", "Hindi"),
    BN("bn", "Bengali"),
    AR("ar", "Arabic"),
    FR("fr", "French"),
    ID("id", "Indonesian"),
    UR("ur", "Urdu");

    /**
     * What the servers are asked in, whatever language the app speaks: in another one they also translate the
     * genres and countries, and then K-dramas, anime and 18+ titles can't be told apart any more.
     */
    val forServers: String get() = EN.code

    companion object {
        fun fromCode(code: String?): ContentLanguage =
            entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: EN
    }
}

enum class MediaCategoryType(val wireValue: String, val label: String) {
    MOVIE("MOVIE", "Movie"),
    SERIES("SERIES", "Series"),
    ANIME("ANIME", "Anime"),
    DRAMA("DRAMA", "Drama"),
    SHORT("SHORT", "Short");

    companion object {
        fun fromRaw(raw: String?): MediaCategoryType {
            val lower = raw?.lowercase().orEmpty()
            return when {
                "anime" in lower -> ANIME
                "drama" in lower || "kdrama" in lower || "cdrama" in lower -> DRAMA
                "short" in lower || "reel" in lower -> SHORT
                "tv" in lower || "series" in lower || "season" in lower || "show" in lower -> SERIES
                else -> MOVIE
            }
        }
    }
}

data class MediaItem(
    val id: String,
    val title: String,
    val posterUrl: String = "",
    val backdropUrl: String = "",
    val mediaType: MediaCategoryType = MediaCategoryType.MOVIE,
    val source: String = "moviebox",
    val year: String = "",
    val rating: String = "",
    val languageBadge: String = "",
    val qualityBadge: String = "",
    val genres: List<String> = emptyList(),
    val country: String = "",
    val releaseDate: String = "",
    val bookedCount: String = "",
    val rank: Int? = null,
    val detailPath: String = "",
    val description: String = "",
    /** When the server put it up (epoch ms), 0 = the server doesn't say. */
    val addedAt: Long = 0L,
    /** What was put up last of a series ("S01 | Ep 1-14 Completed"), as the server writes it. */
    val addedNote: String = ""
)

private val SERIES_TITLE = Regex("(?i)\\bseason\\b|\\bS\\d{1,2}(E\\d{1,3})?\\b|web.?series")

/** True for TV series, web series, anime and drama shows (also when only the title says "Season 2"). */
val MediaItem.isSeriesLike: Boolean
    get() = when (mediaType) {
        MediaCategoryType.SERIES, MediaCategoryType.ANIME, MediaCategoryType.DRAMA -> true
        MediaCategoryType.SHORT -> false
        MediaCategoryType.MOVIE -> SERIES_TITLE.containsMatchIn(title)
    }

/** True for films only (never series, web series or short clips). */
val MediaItem.isMovieLike: Boolean
    get() = mediaType == MediaCategoryType.MOVIE && !isSeriesLike

/** Where a title belongs in the app. One rule, used by every screen (phone and TV). */
enum class ContentKind { MOVIE, SERIES, ANIME, KDRAMA, CDRAMA }

private fun MediaItem.textAll(): String =
    (title + " " + languageBadge + " " + country + " " + genres.joinToString(" ")).lowercase()

/**
 * - ANIME: Japanese-style animation (anime genre/type, or animation from Japan)
 * - KDRAMA / CDRAMA: Korean / Chinese (incl. Taiwan, Hong Kong) series
 * - SERIES: every other series / web series
 * - MOVIE: films (a Korean or Chinese *film* is a movie, not a drama)
 */
val MediaItem.kind: ContentKind
    get() {
        val g = genres.joinToString(" ").lowercase()
        val t = textAll()
        val c = country.lowercase()
        val animeTag = mediaType == MediaCategoryType.ANIME || "anime" in g || id.startsWith("/anime/") || Regex("\\banime\\b").containsMatchIn(title.lowercase())
        val animation = "animation" in g || "animated" in g
        if (animeTag || (animation && ("japan" in c || "japanese" in t))) return ContentKind.ANIME
        if (!isSeriesLike) return ContentKind.MOVIE
        val korean = "korea" in c || Regex("\\bkorean\\b|k-?drama").containsMatchIn(t)
        val chinese = "china" in c || "taiwan" in c || "hong kong" in c ||
            Regex("\\bchinese\\b|mandarin|cantonese|c-?drama").containsMatchIn(t)
        return when {
            korean -> ContentKind.KDRAMA
            chinese -> ContentKind.CDRAMA
            else -> ContentKind.SERIES
        }
    }

/** Keeps every Home shelf to its own kind: no movies in "K-Drama", no dramas in "Anime"... */
object CategoryRules {
    /** The kind a shelf title asks for, or null for mixed shelves ("Trending", "For you"). */
    fun kindOfShelf(title: String): Set<ContentKind>? {
        val t = title.lowercase()
        return when {
            Regex("k-?drama|korean (drama|series)").containsMatchIn(t) -> setOf(ContentKind.KDRAMA)
            Regex("c-?drama|chinese (drama|series)").containsMatchIn(t) -> setOf(ContentKind.CDRAMA)
            // Only "Anime" shelves: "Animation"/"Cartoon" shelves also hold Pixar and Indian cartoons.
            Regex("\\banime\\b").containsMatchIn(t) -> setOf(ContentKind.ANIME)
            Regex("animation|cartoon").containsMatchIn(t) -> null
            Regex("series|tv show|\\bshows?\\b|\\bdrama").containsMatchIn(t) ->
                setOf(ContentKind.SERIES, ContentKind.KDRAMA, ContentKind.CDRAMA)
            Regex("movie|film|cinema|bollywood|hollywood|tollywood|dhallywood").containsMatchIn(t) -> setOf(ContentKind.MOVIE)
            else -> null
        }
    }

    fun clean(feed: HomeFeed): HomeFeed = feed.copy(
        sections = feed.sections.mapNotNull { s ->
            val want = kindOfShelf(s.title) ?: return@mapNotNull s
            val kept = s.items.filter { it.kind in want }
            when {
                kept.size >= 3 -> s.copy(items = kept)
                // Too few left: the site's data is thin, so only drop clear mismatches.
                else -> {
                    val loose = s.items.filter { item ->
                        when {
                            ContentKind.MOVIE in want -> !item.isSeriesLike && item.kind != ContentKind.ANIME
                            ContentKind.ANIME in want -> item.kind == ContentKind.ANIME || "anim" in item.genres.joinToString(" ").lowercase()
                            else -> item.isSeriesLike && item.kind != ContentKind.ANIME
                        }
                    }
                    if (loose.size >= 3) s.copy(items = loose) else null
                }
            }
        }
    )
}

data class HomeSection(
    val id: String,
    val title: String,
    val items: List<MediaItem>,
    val categoryPath: String = "",
    val isRanked: Boolean = false,
    val isUpcoming: Boolean = false
)

data class SportsMatch(
    val id: String,
    val league: String,
    val homeTeam: String,
    val awayTeam: String,
    val homeLogo: String = "",
    val awayLogo: String = "",
    val scoreText: String = "",
    val statusText: String = "",
    val startTime: String = "",
    val isLive: Boolean = false,
    val streamUrl: String = "",
    val endTime: String = ""
)

data class HomeFeed(
    val banners: List<MediaItem> = emptyList(),
    val sections: List<HomeSection> = emptyList(),
    val sportsMatches: List<SportsMatch> = emptyList(),
    val upcomingItems: List<MediaItem> = emptyList(),
    val trendingItems: List<MediaItem> = emptyList()
)

data class SeasonInfo(
    val seasonNumber: Int,
    val title: String,
    val episodes: List<EpisodeInfo>
)

data class EpisodeInfo(
    val season: Int,
    val episode: Int,
    val title: String,
    val thumbnailUrl: String = "",
    val durationText: String = ""
)

data class StreamOption(
    val id: String,
    val label: String,
    val quality: String,
    val url: String,
    val format: String = "",
    val audioLanguage: String = "",
    val sizeText: String = "",
    val headers: Map<String, String> = emptyMap(),
    /** A web page that saves this video (Server 3: the site's own download page), when there is no file link. */
    val downloadPage: String = "",
    /** The admin's order and switches for this link (see QualityPlan); null = the admin didn't place it. */
    val playRank: Int? = null,
    val playOff: Boolean = false,
    val saveRank: Int? = null,
    val saveOff: Boolean = false
) {
    val isPlanned: Boolean get() = playRank != null || saveRank != null || playOff || saveOff
}

data class CaptionTrack(
    val id: String,
    val language: String,
    val label: String,
    val url: String
)

data class CommentItem(
    val id: String,
    val author: String,
    val avatarUrl: String = "",
    val text: String,
    val timeText: String = "",
    val likes: Int = 0
)

data class CastMember(
    val id: String,
    val name: String,
    val role: String = "",
    val avatarUrl: String = ""
)

data class StaffDetail(
    val member: CastMember,
    val bio: String = "",
    val works: List<MediaItem> = emptyList()
)

/** One dubbed copy of a title on MovieBox: its own id and page, and its audio language. */
data class DubInfo(
    val subjectId: String,
    val detailPath: String,
    val language: String,
    val original: Boolean
)

data class MediaDetail(
    val item: MediaItem,
    val synopsis: String = "",
    val durationText: String = "",
    val seasonCount: Int = 0,
    val seasons: List<SeasonInfo> = emptyList(),
    val cast: List<CastMember> = emptyList(),
    val audioLanguages: List<String> = emptyList(),
    /** Every dubbed copy MovieBox keeps of this title (each one is its own video). */
    val dubs: List<DubInfo> = emptyList(),
    val streams: List<StreamOption> = emptyList(),
    val captions: List<CaptionTrack> = emptyList(),
    val related: List<MediaItem> = emptyList(),
    val comments: List<CommentItem> = emptyList()
)

data class ReelItem(
    val id: String,
    val title: String,
    val description: String = "",
    val videoUrl: String,
    val posterUrl: String = "",
    val subjectId: String = "",
    val source: String = "moviebox",
    val category: String = "Reel",
    val durationText: String = "",
    val likesText: String = ""
)

data class CategoryChip(
    val id: String,
    val name: String,
    val path: String,
    val group: String = "Collections",
    val imageUrl: String = ""
)

data class FilterOptions(
    val genres: List<String> = listOf("Action", "Drama", "Anime", "Sci-Fi", "Thriller", "Comedy", "Romance", "Horror", "Fantasy"),
    val years: List<String> = listOf("2026", "2025", "2024", "2023", "2022", "2021", "2020"),
    val categories: List<Pair<String, String>> = listOf(
        "movies" to "Movies",
        "tv" to "TV Series",
        "anime" to "Anime",
        "drama" to "Dramas"
    ),
    val platforms: List<Pair<String, String>> = listOf(
        "Netflix" to "Netflix",
        "Hoichoi" to "Hoichoi",
        "PrimeVideo" to "Prime Video",
        "Zee5" to "ZEE5",
        "Disney" to "Disney+",
        "AppleTV" to "Apple TV+",
        "Viu" to "Viu",
        "Hulu" to "Hulu",
        "Showmax" to "Showmax"
    )
)

data class ApiStatusInfo(
    val isOnline: Boolean,
    val statusText: String,
    val version: String = "",
    val latencyMs: Long = 0L
)
