package com.example.data.remote

import com.example.data.model.MediaItem

/** What may show in the PIN-locked 18+ Zone, and which of it is newest. Same idea as the website's rules. */
object AdultRules {
    // Never: drawn or animated titles.
    private val drawn = Regex("(?i)animation|\\banime|\\bova\\b|\\bona\\b|hentai|ecchi|cartoon|3d\\s*cg|manga|doujin|bible black|\\binbo\\b|\\boverflow\\b")
    private val drawnHost = Regex("(?i)myanimelist|wikia|nocookie|hentai|doujin|animeoshi|pmgstatic|anilist|kitsu|anidb")
    // Server 3 lists drawn titles under Japanese names with nothing else to tell them by.
    private val japanese = Regex("(?i)\\b(wa|ga|wo)\\b|tsu|zuma\\b|\\bonee|\\b\\w+-?(chan|sama|sensei)\\b")
    // Never: force, or anyone who may be under 18.
    private val never = Regex("(?i)\\brap(e|ed|ist)\\b|\\bforced\\b|drugged|\\bteens?\\b|teenage|school|\\bminors?\\b|\\bkids?\\b|\\bchild(ren)?\\b|\\bloli|\\bshota|incest|young (girl|sister)|little girl|classmate|student|shishunki")
    // Drawn titles with plain English names that AniList files under other spellings.
    private val drawnNames = Regex("(?i)adam.s sweet agony|share house.s secret rule|taisho era contract marriage")

    /** An 18+ title, by its list or by its name. */
    fun isOne(m: MediaItem): Boolean = "Adult" in m.genres || CinePulseJsonParser.isAdult(m)

    fun allowed(m: MediaItem): Boolean {
        val text = m.title + " " + m.detailPath.replace('-', ' ')
        if (m.mediaType == com.example.data.model.MediaCategoryType.ANIME) return false
        if (drawnNames.containsMatchIn(m.title) || drawn.containsMatchIn(text + " " + m.genres.joinToString(" ")) || never.containsMatchIn(text)) return false
        if (drawnHost.containsMatchIn(m.posterUrl.substringAfter("//").substringBefore('/'))) return false
        return !(m.source == Server3Client.SOURCE && japanese.containsMatchIn(m.title))
    }

    /** The titles that may show. Server 3's are also checked by name on AniList (it lists drawn ones unmarked). */
    suspend fun filter(list: List<MediaItem>): List<MediaItem> {
        val ok = list.filter(::allowed)
        val ask = ok.filter { it.source == Server3Client.SOURCE }.map { it.title }
        if (ask.isEmpty()) return ok
        val onAniList = kotlinx.coroutines.withTimeoutOrNull(5_000L) { AniList.animated(ask) }.orEmpty()
        return ok.filterNot { it.source == Server3Client.SOURCE && it.title in onAniList }
    }

    /** Servers whose 18+ list is the site's own, newest post first (the others only answer searches). */
    private val newestFirst = listOf(Server6Client.SOURCE, Server7Client.SOURCE, Server4Client.SOURCE, Server5Client.SOURCE, Server3Client.SOURCE)

    /**
     * The latest additions: one from each site's own list in turn, in the order the sites added them.
     * With those servers switched off, the other titles by release date.
     */
    fun newest(pool: List<MediaItem>): List<MediaItem> {
        val lists = newestFirst.map { s -> pool.filter { it.source == s } }
        if (lists.all { it.isEmpty() }) return pool.filter { released(it).isNotBlank() }.sortedByDescending(::released)
        return (0 until (lists.maxOfOrNull { it.size } ?: 0)).flatMap { i -> lists.mapNotNull { it.getOrNull(i) } }
    }

    /** "2026-03-01", or only the year where the day isn't known. */
    private fun released(m: MediaItem): String =
        listOf(m.releaseDate, m.year).map { it.trim() }.firstOrNull { it.length >= 4 && it.take(4).all(Char::isDigit) }.orEmpty()

    /** The "bdhd" server gives its 18+ files only to save, never to stream. */
    fun downloadOnly(m: MediaItem): Boolean =
        m.source == Server4Client.SOURCE && TitleVersions.of(m).all { it.source == Server4Client.SOURCE }
}
