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
