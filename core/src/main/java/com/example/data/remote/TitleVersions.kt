package com.example.data.remote

import com.example.data.model.MediaItem
import java.util.concurrent.ConcurrentHashMap

/**
 * One title, many copies: "Scene [Hindi]" on Server 1, "Scene (2026) [Full HD Hindi ORG]" on
 * Server 2 and the original "Scene" are the same movie. Lists show it once; the title page lists
 * every copy (each dub, each server) so one can be picked there.
 */
object TitleVersions {
    private val known = ConcurrentHashMap<String, MutableList<MediaItem>>()

    private val seasonTail = Regex("\\b(s\\d{1,2}(\\s*[-–]\\s*s?\\d{1,2})?|season\\s*\\d+(\\s*[-–]\\s*\\d+)?|complete( series)?|all episodes)\\b")

    /** Name without [tags], (year) or season marks: "scene", "one piece". */
    fun key(title: String): String =
        title.lowercase()
            .replace(Regex("\\[[^\\]]*\\]"), " ")
            .replace(Regex("\\(\\s*\\d{4}\\s*\\)"), " ")
            .replace(seasonTail, " ")
            .replace(Regex("[^\\p{L}\\p{N}]+"), "")

    /** "Hindi", "Hindi + Tamil", "Dual Audio" … or "Original" when the name has no language tag. */
    fun languageOf(title: String): String {
        val t = Regex("\\[([^\\]]*)\\]").findAll(title).joinToString(" ") { it.groupValues[1] }.lowercase()
        val names = listOf(
            "hindi" to "Hindi", "bangla" to "Bangla", "bengali" to "Bangla", "tamil" to "Tamil", "telugu" to "Telugu",
            "malayalam" to "Malayalam", "kannada" to "Kannada", "urdu" to "Urdu", "english" to "English"
        )
        val found = names.filter { (k, _) -> Regex("\\b$k\\b").containsMatchIn(t) }.map { it.second }.distinct()
        return when {
            found.isNotEmpty() -> found.joinToString(" + ")
            "dual" in t -> "Dual Audio"
            "multi" in t -> "Multi Audio"
            else -> "Original"
        }
    }

    fun serverOf(item: MediaItem): Int = if (item.source.equals("movielinkbd", true)) 2 else 1

    private fun yearsMatch(a: MediaItem, b: MediaItem): Boolean {
        val ya = a.year.take(4).toIntOrNull() ?: return true
        val yb = b.year.take(4).toIntOrNull() ?: return true
        return kotlin.math.abs(ya - yb) <= 1
    }

    private fun idOf(m: MediaItem) = "${m.source.lowercase()}:${m.id.ifBlank { m.title.lowercase() }}"

    /** Keeps these titles so a title page can list every copy later. */
    fun remember(items: List<MediaItem>) {
        items.forEach { m ->
            val k = key(m.title)
            if (k.length < 2) return@forEach
            val list = known.getOrPut(k) { java.util.concurrent.CopyOnWriteArrayList() }
            if (list.none { idOf(it) == idOf(m) }) list.add(m)
        }
    }

    /** Every copy of this title seen so far (itself included), originals first. */
    fun of(item: MediaItem): List<MediaItem> {
        val k = key(item.title)
        val all = (known[k].orEmpty() + item).filter { yearsMatch(it, item) }.distinctBy { idOf(it) }
        return sort(all)
    }

    fun sort(list: List<MediaItem>): List<MediaItem> = list.sortedWith(
        compareBy<MediaItem>({ if (languageOf(it.title) == "Original") 0 else 1 }, { languageOf(it.title) }, { serverOf(it) })
    )

    /**
     * One entry per title, in the order the first copy came. The entry shown is the original
     * (no language tag) when there is one, else the first copy found.
     */
    fun collapse(items: List<MediaItem>): List<MediaItem> {
        remember(items)
        val groups = ArrayList<MutableList<MediaItem>>()
        items.forEach { m ->
            val k = key(m.title)
            val g = if (k.length < 2) null else groups.firstOrNull { gr -> key(gr[0].title) == k && gr.all { yearsMatch(it, m) } }
            if (g != null) g.add(m) else groups.add(mutableListOf(m))
        }
        return groups.map { g ->
            g.firstOrNull { languageOf(it.title) == "Original" && it.posterUrl.isNotBlank() }
                ?: g.firstOrNull { it.posterUrl.isNotBlank() } ?: g.first()
        }
    }
}
