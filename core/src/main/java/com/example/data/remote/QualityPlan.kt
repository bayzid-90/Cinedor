package com.example.data.remote

import com.example.data.model.MediaItem
import com.example.data.model.StreamOption
import org.json.JSONObject

/**
 * The order the admin gave a title's links on the Admin app's Quality page ("quality" in the
 * config): which one plays first, which one is listed first for download, and which are off.
 *
 * Links change every few minutes, so none is saved. A row is remembered as "server|quality|language"
 * ("1|1080|hindi") and matched with whatever links the servers give at that moment:
 *
 *     "quality": { "kalki 2898 ad": { "title": "Kalki 2898 AD", "year": "2024", "series": false,
 *         "all":  { "play": ["1|1080|original", …], "playOff": […], "save": […], "saveOff": […] },
 *         "s1e2": { … } } }
 *
 * "all" is the movie or the whole series; "s1e2" is one episode and wins over "all" there.
 */
object QualityPlan {

    /** How a link can be watched / saved in the app. */
    enum class Watch { PLAYER, WEB_PAGE, NO }
    enum class Save { IN_APP, SITE_PAGE, NO }

    data class Rule(val play: List<String>, val playOff: Set<String>, val save: List<String>, val saveOff: Set<String>)
    private class Title(val year: Int?, val series: Boolean, val rules: Map<String, Rule>)

    @Volatile private var titles: Map<String, Title> = emptyMap()

    /** Reads "quality" from the Admin config; a missing object clears every plan. */
    fun update(o: JSONObject?) {
        titles = if (o == null) emptyMap() else buildMap {
            o.keys().forEach { k ->
                val t = o.optJSONObject(k) ?: return@forEach
                val rules = buildMap {
                    t.keys().forEach { part ->
                        val r = t.optJSONObject(part) ?: return@forEach
                        put(part, ruleOf(r))
                    }
                }
                if (rules.isNotEmpty()) put(k, Title(t.optString("year").take(4).toIntOrNull(), t.optBoolean("series"), rules))
            }
        }
    }

    fun ruleOf(r: JSONObject): Rule {
        fun list(n: String): List<String> = r.optJSONArray(n)?.let { a -> (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() } }.orEmpty()
        return Rule(list("play"), list("playOff").toSet(), list("save"), list("saveOff").toSet())
    }

    /** The name a title's plan is kept under: the same for every server's copy and every dub. */
    fun titleKey(title: String): String =
        TitleEdits.key(TitleVersions.searchName(title).ifBlank { title }).ifBlank { TitleEdits.key(title) }
            // "1917", "2012": the whole name is a year.
            .ifBlank { title.lowercase().trim() }

    fun part(isMovie: Boolean, season: Int, episode: Int): String =
        if (isMovie || season <= 0 || episode <= 0) "all" else "s${season}e$episode"

    private fun ruleFor(item: MediaItem, isMovie: Boolean, season: Int, episode: Int): Rule? {
        val map = titles
        if (map.isEmpty()) return null
        // A title the admin renamed is still known by its first name.
        val t = map[titleKey(TitleEdits.originalKey(item.title) ?: item.title)] ?: map[titleKey(item.title)] ?: return null
        // Another film with the same name (a remake) is not touched.
        val year = item.year.take(4).toIntOrNull()
        if (isMovie && !t.series && t.year != null && year != null && kotlin.math.abs(t.year - year) > 1) return null
        return t.rules[part(isMovie, season, episode)] ?: t.rules["all"]
    }

    // ---- What a link is ----

    private val steps = listOf(2160, 1440, 1080, 720, 480, 360)

    /** Number like 1080 from labels such as "1080p", "FHD", "4K", "HD 720"; 0 when there is none. */
    fun valueOf(label: String): Int {
        val l = label.lowercase()
        Regex("(\\d{3,4})\\s*p?").findAll(l).mapNotNull { it.groupValues[1].toIntOrNull() }
            .firstOrNull { it in 144..4320 }?.let { return it }
        return when {
            "8k" in l -> 4320
            "4k" in l || "uhd" in l -> 2160
            "2k" in l || "qhd" in l -> 1440
            "fhd" in l || "full hd" in l -> 1080
            "hd" in l -> 720
            "sd" in l -> 480
            else -> 0
        }
    }

    fun serverOf(o: StreamOption): Int =
        Regex("Server\\s*(\\d{1,2})", RegexOption.IGNORE_CASE).find(o.label)?.groupValues?.get(1)?.toIntOrNull() ?: 1

    /** "1080p", "720p HEVC", "480p · whole season", "Best quality". */
    fun qualityName(o: StreamOption): String {
        val raw = o.quality.ifBlank { o.label.substringBefore("•") }.trim()
        val v = valueOf(raw)
        val name = if (v <= 0) raw.ifBlank { "Auto" } else steps.minByOrNull { kotlin.math.abs(it - v) }!!.toString() + "p"
        val hevc = v > 0 && Regex("hevc|x265|10\\s?-?bit", RegexOption.IGNORE_CASE).containsMatchIn(o.quality + " " + o.label)
        val pack = Regex("episode|season", RegexOption.IGNORE_CASE).containsMatchIn(o.label.substringBefore("•"))
        return name + (if (hevc) " HEVC" else "") + if (pack) " · many episodes" else ""
    }

    /** "Original" when the server doesn't say. */
    fun languageOf(o: StreamOption): String =
        o.audioLanguage.trim().let { if (it.isBlank() || "orig" in it.lowercase()) "Original" else it }

    fun key(o: StreamOption): String = "${serverOf(o)}|${qualityName(o)}|${languageOf(o)}".lowercase()

    private fun sameButLanguage(k: String) = k.substringBeforeLast('|')

    fun watch(o: StreamOption): Watch = when {
        o.url.isBlank() || o.format.equals(Server4Client.FORMAT_PAGE, true) -> Watch.NO
        // Server 4's files can't be streamed (their host doesn't allow reading from the middle).
        serverOf(o) == 4 -> Watch.NO
        o.format.equals(Server3Client.FORMAT_WEB, true) || o.format.equals("EMBED", true) -> Watch.WEB_PAGE
        else -> Watch.PLAYER
    }

    fun save(o: StreamOption): Save = when {
        isFile(o) -> Save.IN_APP
        o.downloadPage.isNotBlank() -> Save.SITE_PAGE
        else -> Save.NO
    }

    /** HLS / DASH playlists are lists of small pieces and web pages aren't files: neither can be saved directly. */
    fun isFile(o: StreamOption): Boolean {
        val u = o.url.substringBefore('?').lowercase()
        val f = o.format.lowercase()
        return u.startsWith("http") && f != "web" && f != "page" && !u.endsWith(".m3u8") && !u.endsWith(".mpd") &&
            "hls" !in f && "m3u8" !in f && "dash" !in f
    }

    // ---- Using a plan ----

    /** Place of [key] in the admin's list (smaller = earlier), or null when the admin never saw it. */
    private fun placeOf(key: String, list: List<String>): Pair<Int, String>? {
        val exact = list.indexOf(key)
        if (exact >= 0) return exact * 2 to key
        // The server wrote the language another way this time: same server and quality still counts.
        val near = list.indexOfFirst { sameButLanguage(it) == sameButLanguage(key) }
        return if (near >= 0) near * 2 + 1 to list[near] else null
    }

    /** Marks each link with the admin's order and switches ([StreamOption.playRank] …) and puts them in the watching order. */
    fun mark(item: MediaItem, isMovie: Boolean, season: Int, episode: Int, list: List<StreamOption>): List<StreamOption> {
        val rule = ruleFor(item, isMovie, season, episode)
            ?: return if (list.none { it.isPlanned }) list else list.map { it.copy(playRank = null, playOff = false, saveRank = null, saveOff = false) }
        // Someone who opened the Bangla copy hears Bangla first, whatever the order says.
        val dub = TitleVersions.languageOf(item).takeIf { it != "Original" }
        val home = TitleVersions.serverOf(item)
        val marked = list.map { o ->
            val k = key(o)
            val play = placeOf(k, rule.play)
            val save = placeOf(k, rule.save)
            val away = dub != null && serverOf(o) != home && !o.audioLanguage.contains(dub, ignoreCase = true)
            o.copy(
                playRank = play?.first?.plus(if (away) 100_000 else 0),
                playOff = play != null && play.second in rule.playOff,
                saveRank = save?.first,
                saveOff = save != null && save.second in rule.saveOff
            )
        }
        // Only switched-off links are left today: better one of those than no video at all.
        val anyOn = marked.any { !it.playOff && watch(it) != Watch.NO }
        val usable = if (anyOn) marked else marked.map { it.copy(playOff = false) }
        return usable.sortedBy { it.playRank ?: Int.MAX_VALUE }
    }

    /**
     * True when the link the admin put first isn't in [marked] yet: the quick start-up look only asks
     * the title's own server, so the others have to be asked before playing.
     */
    fun firstIsMissing(item: MediaItem, isMovie: Boolean, season: Int, episode: Int, marked: List<StreamOption>): Boolean {
        if (TitleVersions.languageOf(item) != "Original") return false
        val rule = ruleFor(item, isMovie, season, episode) ?: return false
        val i = rule.play.indexOfFirst { it !in rule.playOff && isOn(it.substringBefore('|').toIntOrNull() ?: 1) }
        return i >= 0 && marked.none { !it.playOff && watch(it) != Watch.NO && it.playRank != null && it.playRank / 2 <= i }
    }

    private fun isOn(server: Int): Boolean = when (server) {
        2 -> Server2Client.enabled
        3 -> Server3Client.enabled
        4 -> Server4Client.enabled
        5 -> Server5Client.enabled
        6 -> Server6Client.enabled
        7 -> Server7Client.enabled
        in ApiServers.FIRST..ApiServers.LAST -> ApiServers.isOn(server)
        else -> true
    }

    /** The links to offer for watching / for saving, without the ones switched off. */
    fun toWatch(list: List<StreamOption>, keepUrl: String? = null): List<StreamOption> =
        if (list.none { it.playOff }) list else list.filter { !it.playOff || it.url == keepUrl }

    fun toSave(list: List<StreamOption>): List<StreamOption> =
        if (list.none { it.isPlanned }) list else list.filterNot { it.saveOff }.sortedBy { it.saveRank ?: Int.MAX_VALUE }
}
