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

    // Patterns are built once: these run for every poster on every list, so building them
    // again each time made scrolling and loading lag.
    private val bracketTag = Regex("\\[[^\\]]*\\]")
    private val bracketInner = Regex("\\[([^\\]]*)\\]")
    private val yearParen = Regex("\\(\\s*\\d{4}\\s*\\)")
    private val nonWord = Regex("[^\\p{L}\\p{N}]+")
    private val latinWord = Regex("\\blatin\\b")
    private val brazilWord = Regex("\\bbrazilian\\b")
    private val keyCache = ConcurrentHashMap<String, String>()
    private val langCache = ConcurrentHashMap<String, String>()

    private fun <T> capped(map: ConcurrentHashMap<String, T>, k: String, make: () -> T): T {
        map[k]?.let { return it }
        if (map.size > 4000) map.clear()
        return make().also { map[k] = it }
    }

    /** Name without [tags], (year) or season marks: "scene", "one piece". */
    fun key(title: String): String = capped(keyCache, title) {
        title.lowercase()
            .replace(bracketTag, " ")
            .replace(yearParen, " ")
            .replace(seasonTail, " ")
            .replace(nonWord, "")
    }

    /** "Hindi", "Hindi + Tamil", "Dual Audio" … or "Original" when the name has no language tag. */
    fun languageOf(title: String): String = capped(langCache, title) { findLanguage(title) }

    private val langWords: List<Pair<Regex, String>> by lazy {
        listOf(
            "hindi" to "Hindi", "bangla" to "Bangla", "bengali" to "Bangla", "tamil" to "Tamil", "telugu" to "Telugu",
            "malayalam" to "Malayalam", "kannada" to "Kannada", "urdu" to "Urdu", "english" to "English",
            "marathi" to "Marathi", "punjabi" to "Punjabi", "gujarati" to "Gujarati",
            "french" to "French", "spanish" to "Spanish", "russian" to "Russian", "arabic" to "Arabic",
            "portuguese" to "Portuguese", "german" to "German", "italian" to "Italian", "turkish" to "Turkish",
            "indonesian" to "Indonesian", "malay" to "Malay", "thai" to "Thai", "vietnamese" to "Vietnamese",
            "filipino" to "Filipino", "tagalog" to "Filipino", "korean" to "Korean", "japanese" to "Japanese",
            "chinese" to "Chinese", "mandarin" to "Chinese", "cantonese" to "Cantonese"
        ).map { (k, v) -> Regex("\\b$k\\b") to v }
    }

    private fun findLanguage(title: String): String {
        if ('[' !in title) return "Original"
        val t = bracketInner.findAll(title).joinToString(" ") { it.groupValues[1] }.lowercase()
        var found = langWords.filter { (r, _) -> r.containsMatchIn(t) }.map { it.second }.distinct()
        // Regional dubs stay their own language, not plain Spanish / Portuguese.
        if (latinWord.containsMatchIn(t)) found = found.map { if (it == "Spanish") "Latin Spanish" else it }
        if (brazilWord.containsMatchIn(t)) found = found.map { if (it == "Portuguese") "Brazilian Portuguese" else it }
        return when {
            found.isNotEmpty() -> found.joinToString(" + ")
            "dual" in t -> "Dual Audio"
            "multi" in t -> "Multi Audio"
            else -> "Original"
        }
    }

    /** "Hindi dub" → "Hindi", "Original Audio" → "Original". */
    fun cleanDubName(name: String): String {
        val n = name.replace(Regex("(?i)\\b(dub(bed)?|audio|version)\\b"), "").trim().ifBlank { name.trim() }
        return when (n.lowercase().replace(Regex("[^a-z]"), "")) {
            "original" -> "Original"
            "esla", "es419", "latino", "latinspanish" -> "Latin Spanish"
            "ptbr", "brazilian", "brazilianportuguese" -> "Brazilian Portuguese"
            "tagalog", "tl" -> "Filipino"
            else -> n.replaceFirstChar { it.uppercase() }
        }
    }

    private fun baseTitle(title: String) = title.replace(Regex("\\s*\\[[^\\]]*\\]"), "").trim().ifBlank { title }

    /**
     * Every copy of a title in one list: the dubs MovieBox keeps for it (each its own video) and
     * the copies found on both servers. One entry per language; the open one wins its slot.
     */
    fun merge(current: MediaItem, dubs: List<com.example.data.model.DubInfo>, found: List<MediaItem>): List<MediaItem> {
        val base = baseTitle(current.title)
        val fromDubs = dubs.map { d ->
            current.copy(
                id = d.subjectId,
                detailPath = d.detailPath,
                source = "moviebox",
                title = if (d.original) base else "$base [${d.language}]"
            )
        }
        // One line per language: the open copy first, then Server 1, then Server 2. When a language is on
        // both servers only one is listed; the player still gets the other server's qualities for it.
        val all = listOf(current) + (found + fromDubs).sortedBy { serverOf(it) }
        return sort(
            all.distinctBy { it.source.lowercase() + ":" + it.id }
                .distinctBy { languageOf(it.title) }
        )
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

    /** Original first, then the languages most people here pick, then the rest A to Z. */
    private val LANG_ORDER = listOf(
        "Original", "Hindi", "Bangla", "Tamil", "Telugu", "Malayalam", "Kannada", "Urdu", "English",
        "Dual Audio", "Multi Audio"
    )

    fun sort(list: List<MediaItem>): List<MediaItem> = list.sortedWith(
        compareBy<MediaItem>(
            { LANG_ORDER.indexOf(languageOf(it.title)).let { i -> if (i < 0) LANG_ORDER.size else i } },
            { languageOf(it.title) },
            { serverOf(it) }
        )
    )

    /**
     * One entry per title, in the order the first copy came. The entry shown is the original
     * (no language tag) when there is one, else the first copy found.
     */
    fun collapse(items: List<MediaItem>): List<MediaItem> {
        remember(items)
        val groups = ArrayList<MutableList<MediaItem>>()
        val byKey = HashMap<String, MutableList<MutableList<MediaItem>>>()
        items.forEach { m ->
            val k = key(m.title)
            val g = if (k.length < 2) null else byKey[k]?.firstOrNull { gr -> gr.all { yearsMatch(it, m) } }
            if (g != null) g.add(m) else {
                val ng = mutableListOf(m)
                groups.add(ng)
                if (k.length >= 2) byKey.getOrPut(k) { ArrayList() }.add(ng)
            }
        }
        return groups.map { g ->
            g.firstOrNull { languageOf(it.title) == "Original" && it.posterUrl.isNotBlank() }
                ?: g.firstOrNull { it.posterUrl.isNotBlank() } ?: g.first()
        }
    }
}
