package com.example.data.remote

import com.example.data.model.MediaCategoryType
import com.example.data.model.MediaItem
import com.example.data.model.isSeriesLike
import org.json.JSONObject
import java.io.File

/**
 * Changes made to a title in the Cinedor Admin app ("titleEdits" in the config): a new poster,
 * wide picture, name or story, or hidden from the app. Keyed the same way the Admin app keys a
 * title (name without year/brackets), so one edit covers Server 1 and Server 2.
 *
 * The last edits are kept on disk so they apply from the first screen, before the config arrives.
 */
object TitleEdits {
    data class Edit(
        val title: String,
        val poster: String,
        val backdrop: String,
        val overview: String,
        val hidden: Boolean,
        val caption: String = "",
        val link: String = "",
        val rating: String = "",
        val year: String = "",
        val type: String = "",
        val language: String = ""
    )

    @Volatile private var edits: Map<String, Edit> = emptyMap()
    @Volatile private var file: File? = null

    /** Called once at app start with the app's files folder. */
    fun init(dir: File) {
        val f = File(dir, "title_edits.json")
        file = f
        runCatching { if (f.exists()) edits = parse(JSONObject(f.readText())) }
    }

    fun key(title: String): String = title.lowercase()
        .replace(Regex("\\[[^\\]]*\\]|\\([^)]*\\)"), " ")
        .replace(Regex("\\b(19|20)\\d{2}\\b"), " ")
        .replace(Regex("[^a-z0-9\\u0980-\\u09ff]+"), " ")
        .trim()

    /** Reads "titleEdits" from the Admin config; a missing object clears every edit. */
    fun update(o: JSONObject?) {
        val next = if (o == null) emptyMap() else parse(o)
        edits = next
        runCatching { file?.writeText((o ?: JSONObject()).toString()) }
    }

    private fun parse(o: JSONObject): Map<String, Edit> = buildMap {
        o.keys().forEach { k ->
            val e = o.optJSONObject(k) ?: return@forEach
            fun link(n: String) = e.optString(n).trim().takeIf { it.startsWith("http") }.orEmpty()
            put(
                k.removePrefix("t:"),
                Edit(
                    title = e.optString("title").trim(),
                    poster = link("poster"),
                    backdrop = link("backdrop"),
                    overview = e.optString("overview").trim(),
                    hidden = e.optBoolean("hidden", false),
                    caption = e.optString("caption").trim(),
                    link = e.optString("link").trim(),
                    rating = cleanRating(e.optString("rating")),
                    year = e.optString("year").trim().takeIf { it.matches(Regex("(19|20)\\d{2}")) }.orEmpty(),
                    type = e.optString("type").trim(),
                    language = e.optString("language").trim()
                )
            )
        }
    }

    /** "8.5" for a number from 0.1 to 10 ("8,5" and Bangla digits too); anything else is "". */
    fun cleanRating(raw: String): String {
        val t = raw.trim().replace(',', '.').map { c -> if (c in '\u09E6'..'\u09EF') '0' + (c - '\u09E6') else c }.joinToString("")
        if (!t.matches(Regex("\\d{1,2}(\\.\\d{1,2})?"))) return ""
        val n = t.toDouble()
        return if (n > 0.0 && n <= 10.0) String.format(java.util.Locale.US, "%.1f", n).takeIf { it != "0.0" }.orEmpty() else ""
    }

    /** The rating the admin gave a title (wins over the server's and IMDb's), or "". */
    fun rating(title: String): String = find(title)?.rating.orEmpty()

    private fun find(title: String): Edit? {
        val map = edits
        if (map.isEmpty()) return null
        val k = key(title)
        // The title may already show the admin's new name, so match that too.
        return map[k] ?: map.values.firstOrNull { it.title.isNotBlank() && key(it.title) == k }
    }

    /** The key of the title that now shows the admin's new name [title], or null when it wasn't renamed. */
    fun originalKey(title: String): String? {
        val k = key(title)
        return edits.entries.firstOrNull { it.value.title.isNotBlank() && key(it.value.title) == k }?.key
    }

    /** The admin's caption line for a title (shown under its name), or "". */
    fun caption(title: String): String = find(title)?.caption.orEmpty()

    /** Where the title's poster goes instead of its page (a web or cinedor:// link), or "". */
    fun link(title: String): String = find(title)?.link.orEmpty()

    /** The story the admin wrote for a title (wins over the server's text), or "". */
    fun overview(title: String): String = find(title)?.overview.orEmpty()

    /** The title with the Admin's changes, or null when the Admin hid it from the app. */
    fun apply(item: MediaItem): MediaItem? {
        val map = edits
        if (map.isEmpty()) return item
        val e = map[key(item.title)] ?: return item
        if (e.hidden) return null
        return item.copy(
            title = e.title.ifBlank { item.title },
            posterUrl = e.poster.ifBlank { item.posterUrl },
            backdropUrl = e.backdrop.ifBlank { e.poster.ifBlank { item.backdropUrl } },
            description = e.overview.ifBlank { item.description },
            rating = e.rating.ifBlank { item.rating },
            year = e.year.ifBlank { item.year },
            languageBadge = e.language.ifBlank { item.languageBadge },
            // A film stays a film and a series a series: that decides how it plays.
            mediaType = if (!item.isSeriesLike) item.mediaType else when (e.type) {
                "Anime" -> MediaCategoryType.ANIME; "Drama" -> MediaCategoryType.DRAMA; "Series" -> MediaCategoryType.SERIES; else -> item.mediaType
            }
        )
    }

    /** For lists of the servers that don't put the changes in themselves (3 and up). */
    fun applyLate(item: MediaItem): MediaItem? = if (edits.isEmpty() || TitleVersions.serverOf(item) < 3) item else apply(item)
}
