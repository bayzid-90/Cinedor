package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.data.model.CategoryRules
import com.example.data.model.ContentKind
import com.example.data.model.HomeFeed
import com.example.data.model.HomeSection
import com.example.data.model.MediaItem
import com.example.ui.components.BrowseTarget
import com.example.data.model.kind
import com.example.ui.components.PosterCard
import com.example.ui.components.SectionHeaderRow

/**
 * Which page a row of the servers' Home belongs to. K-Drama, C-Drama and Anime rows go to those pages,
 * ranked film and series rows to the Movies and TV Series tabs; everything else stays on Home.
 */
internal object HomeShelves {
    enum class Page { HOME, MOVIES, SERIES, KDRAMA, CDRAMA, ANIME }

    /** The kinds that have a page of their own in the bottom bar. */
    val ownPage = setOf(ContentKind.KDRAMA, ContentKind.CDRAMA, ContentKind.ANIME)

    private fun usable(s: HomeSection) = s.id != "s2_latest" && s.items.isNotEmpty() &&
        !s.title.contains("coming soon", true) && !s.title.contains("upcoming", true)

    fun pageOf(s: HomeSection): Page {
        val asked = CategoryRules.kindOfShelf(s.title)
        // The name says it; a row without such a name counts when nearly all of it is of one kind.
        val kind = asked?.singleOrNull()
            ?: if (asked == null && !s.isRanked) ownPage.firstOrNull { k -> s.items.count { it.kind == k } >= s.items.size * 0.9 } else null
        return when {
            kind == ContentKind.KDRAMA -> Page.KDRAMA
            kind == ContentKind.CDRAMA -> Page.CDRAMA
            kind == ContentKind.ANIME -> Page.ANIME
            s.isRanked && kind == ContentKind.MOVIE -> Page.MOVIES
            s.isRanked && asked != null -> Page.SERIES
            else -> Page.HOME
        }
    }

    fun rows(feed: HomeFeed?, page: Page): List<HomeSection> =
        feed?.sections.orEmpty().distinctBy { it.id }.filter { usable(it) && pageOf(it) == page }.mapNotNull { s ->
            // A ranked row off the drama and anime pages holds none of their titles.
            if (page == Page.SERIES || page == Page.HOME && s.isRanked) s.copy(items = s.items.filter { it.kind !in ownPage }).takeIf { it.items.size >= 3 } else s
        }

    fun pageOf(kind: ContentKind): Page = when (kind) {
        ContentKind.KDRAMA -> Page.KDRAMA
        ContentKind.CDRAMA -> Page.CDRAMA
        else -> Page.ANIME
    }
}

/** What "See all" of each row on Home opens: that row's own list, never the search page. */
internal object HomeLists {
    const val TOP10 = "top10"
    const val TRENDING = "trending"

    private fun row(kind: String, id: String, name: String, seed: List<MediaItem>, more: String = "") =
        BrowseTarget(kind, id, clean(name), "", listOf(com.example.ui.theme.CinetorRed, com.example.ui.theme.CinetorRedDark), seed = seed, more = more)

    /** The name as the row shows it, without its emoji. */
    private fun clean(t: String) = t.replace(Regex("[\\p{So}\\p{Sk}\\uD800-\\uDFFF\\u200D\\uFE0F]"), "").trim().ifBlank { t }

    fun top10(items: List<MediaItem>) = row("row", TOP10, "Top 10 Today", items)
    fun trending(items: List<MediaItem>) = row("row", TRENDING, "Trending now", items)
    fun section(s: HomeSection) = row("row", s.id, s.title, s.items, listFor(s.title))
    fun genre(name: String, items: List<MediaItem>) = row("genre", name, name, items, "genre:$name")
    /** A row the app put together itself on Home's own tabs: all of it, not only the ten that are shown. */
    fun ranked(name: String, items: List<MediaItem>) = row("row", "ranked", name, items)

    /** A row of the K-Drama, C-Drama or Anime [page]: its titles now, and on as that page itself goes on. */
    fun shelf(page: String, name: String, items: List<MediaItem>) = row("shelf", name, name, items, "shelf").copy(country = page)

    /** The rows of such a page in their order, each with all of its titles. */
    fun shelves(all: List<MediaItem>): List<Pair<String, List<MediaItem>>> =
        listOf("Trending", "Top Rated", "New Releases").map { it to shelfItems(it, all) } +
            all.flatMap { m -> m.genres.take(2).map { it to m } }
                .groupBy({ it.first }, { it.second })
                .filter { it.value.size >= 4 }
                .entries.sortedByDescending { it.value.size }.take(5)
                .map { (g, list) -> g to list.distinctBy { it.id } }

    /** What the row called [name] holds when the page has the titles [all]. */
    fun shelfItems(name: String, all: List<MediaItem>): List<MediaItem> = when (name) {
        "Trending" -> all
        "Top Rated" -> all.filter { (it.rating.toDoubleOrNull() ?: 0.0) > 0 }.sortedByDescending { it.rating.toDoubleOrNull() ?: 0.0 }
        "New Releases" -> all.filter { it.year.toIntOrNull() != null }.sortedByDescending { it.year.toIntOrNull() ?: 0 }
        else -> all.filter { name in it.genres.take(2) }.distinctBy { it.id }
    }

    fun all(items: List<MediaItem>) = row("all", "all", "All", items, "all")

    /**
     * The servers' list with the same meaning as a row's name. Only plain names have one: "Bollywood" goes on
     * with more Bollywood, but "Top Movies", "Cinema" or "Hollywood Horror" are just what the row holds.
     */
    fun listFor(title: String): String = when (val name = clean(title).lowercase().replace(Regex("\\s+"), " ")) {
        "bollywood", "bollywood movies" -> "bollywood"
        "hollywood", "hollywood movies" -> "hollywood"
        "south indian", "south indian movies" -> "south"
        "movies", "latest movies" -> "movies"
        "web series", "series", "tv series", "latest series" -> "tv"
        "anime" -> "anime"
        "bangla", "bengali" -> "language:bangla"
        "hindi" -> "language:hindi"
        "english" -> "language:english"
        "korean" -> "language:korean"
        "chinese" -> "language:chinese"
        "action", "comedy", "horror", "romance", "thriller", "crime", "adventure", "fantasy" -> "genre:" + name.replaceFirstChar { it.uppercase() }
        else -> ""
    }

    /** The genre rows of Home, the fullest first, each with all of its titles. */
    fun genres(pool: List<MediaItem>): List<Pair<String, List<MediaItem>>> = pool
        .distinctBy { it.id }
        .flatMap { m -> m.genres.map { g -> g.trim().replaceFirstChar { c -> c.uppercase() } to m } }
        .filter { (g, _) -> g.isNotBlank() && g.length < 22 }
        .groupBy({ it.first }, { it.second })
        .filter { it.value.size >= 4 }
        .toList()
        .sortedByDescending { it.second.size }
}

/** A row of posters under its name; [numbered] = 1 to 10 beside the first ten. */
internal fun LazyListScope.homeShelf(row: HomeSection, numbered: Boolean, onOpen: (MediaItem) -> Unit, onAll: (() -> Unit)? = null) {
    item(key = "row_${row.id}") {
        SectionHeaderRow(title = row.title, actionLabel = if (onAll != null) "All" else null, onActionClick = onAll)
        Spacer(Modifier.height(10.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(row.items.distinctBy { it.id }, key = { i, m -> "${row.id}_${m.id}_$i" }) { i, m ->
                PosterCard(item = m, rankNumber = if (numbered && i < 10) i + 1 else null, onClick = { onOpen(m) })
            }
        }
        Spacer(Modifier.height(18.dp))
    }
}
