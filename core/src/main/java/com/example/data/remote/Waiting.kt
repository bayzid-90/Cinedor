package com.example.data.remote

import com.example.data.model.MediaCategoryType
import com.example.data.model.MediaItem
import com.example.data.model.StreamOption
import com.example.data.model.isSeriesLike
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * New titles wait before they show in the app ("waiting" in the Admin config).
 *
 *     "waiting": { "on": true, "since": 1790000000000, "auto": true, "minutes": 5, "day": true,
 *         "servers": { "1": "auto", "18": "hand" },
 *         "ok":   { "dune part three|m": 1790000500 },          approved: every copy put up before then
 *         "at":   { "ray gunn|m": 1790003600 },                 shows from then on
 *         "no":   { "proxies|s1": 1790000700, "dune part three|m|6|hindi": … },   left out (all of it / one copy)
 *         "held": { "mantis|m|1|original": 1790000900 },        kept back by the Admin app
 *         "first": [ "dune part three|m" ] }                    first in "Recently Added"
 *
 * Each phone works out by itself, from the time the server put a title up, whether it may show. So the
 * app never depends on the Admin app being open, and whatever isn't known (no settings, no time) shows.
 */
object Waiting {
    const val ADULT = "18"
    private const val DAY = 24 * 3_600_000L
    /** With "send after 24 h" off a forgotten title still shows after this long: nothing is lost for good. */
    const val LONGEST = 30 * DAY

    class Rules(
        val on: Boolean = false, val since: Long = 0L, val auto: Boolean = true, val minutes: Int = 5, val day: Boolean = true,
        val servers: Map<String, Boolean> = emptyMap(),
        val ok: Map<String, Long> = emptyMap(), val at: Map<String, Long> = emptyMap(),
        val no: Map<String, Long> = emptyMap(), val held: Map<String, Long> = emptyMap(), val first: List<String> = emptyList()
    ) {
        /** True when this server's new titles go in by themselves. 18+ waits for a hand unless switched. */
        fun autoFor(server: Int, adult: Boolean): Boolean =
            if (adult) auto && servers[ADULT] == true else auto && servers[server.toString()] != false
        /** The longest a title can be kept back when nobody looks at it. */
        val limit: Long get() = if (day) DAY else LONGEST
    }

    enum class Why { OLD, FREE, APPROVED, AUTO, TIME, FORGOTTEN, WAITS, HELD, SET_TIME, LEFT_OUT }
    /** [shows] = in the app now; [at] = when it goes in by itself (0 = already in, or never). */
    class State(val shows: Boolean, val why: Why, val at: Long = 0L)

    @Volatile var rules: Rules = Rules(); private set
    /** Grows with every change of the settings, for lists that remember their answer. */
    @Volatile var version = 0; private set
    @Volatile private var file: File? = null
    @Volatile var now: () -> Long = System::currentTimeMillis

    fun init(dir: File) {
        val f = File(dir, "waiting.json"); file = f
        runCatching { if (f.exists()) rules = parse(JSONObject(f.readText())) }
    }

    /** Reads "waiting" from the Admin config; without it nothing waits. */
    fun update(o: JSONObject?) {
        rules = if (o == null) Rules() else runCatching { parse(o) }.getOrDefault(Rules())
        version++
        keys.clear()
        runCatching { file?.let { f -> if (o == null) f.delete() else f.writeText(o.toString()) } }
    }

    fun parse(o: JSONObject): Rules {
        /** Times are kept in seconds, to keep the settings small. */
        fun times(n: String): Map<String, Long> = o.optJSONObject(n)?.let { m -> buildMap { m.keys().forEach { k -> put(k, m.optLong(k) * 1000L) } } }.orEmpty()
        return Rules(
            on = o.optBoolean("on", false), since = o.optLong("since"), auto = o.optBoolean("auto", true),
            minutes = o.optInt("minutes", 5).coerceIn(0, 24 * 60), day = o.optBoolean("day", true),
            servers = o.optJSONObject("servers")?.let { m -> buildMap { m.keys().forEach { k -> put(k, m.optString(k) == "auto") } } }.orEmpty(),
            ok = times("ok"), at = times("at"), no = times("no"), held = times("held"),
            first = o.optJSONArray("first")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty()
        )
    }

    // ---------- Names ----------

    private val keys = ConcurrentHashMap<String, String>()

    /** "dune part three|m" for a film, "dark|s2" for a season, "dark|s" for a whole show. */
    fun key(item: MediaItem): String {
        val series = item.isSeriesLike
        return keys.getOrPut((if (series) "s:" else "m:") + item.title) {
            if (keys.size > 20_000) keys.clear()
            val name = QualityPlan.titleKey(TitleEdits.originalKey(item.title) ?: item.title)
            name + if (series) "|s" + TitleVersions.parse(item.title).season else "|m"
        }
    }

    fun language(item: MediaItem): String = TitleVersions.languageOf(item).lowercase()

    /** One copy: "dune part three|m|6|hindi". */
    fun copyKey(item: MediaItem): String = key(item) + "|" + TitleVersions.serverOf(item) + "|" + language(item)

    fun isAdult(item: MediaItem): Boolean = "Adult" in item.genres || CinePulseJsonParser.isAdult(item)

    // ---------- When a title came ----------

    /**
     * These sites date a series again with every new episode. Its new episodes go straight into the app,
     * so there only a first episode's time counts; a whole new series is found by the Admin app instead.
     */
    private val datedAgain = setOf(2, 6)
    private val lastEpisode = Regex("(\\d+)(?!.*\\d)")

    /** The moment the server put it up, 0 when it doesn't say (or can't be trusted). */
    fun cameAt(item: MediaItem): Long {
        if (item.addedAt <= 0L) return 0L
        if (item.isSeriesLike && TitleVersions.serverOf(item) in datedAgain) {
            val eps = AddedTime.episodes(item).substringAfter("Ep", "")
            if (lastEpisode.find(eps)?.value?.toIntOrNull() != 1) return 0L
        }
        return item.addedAt
    }

    // ---------- The rule ----------

    fun visible(item: MediaItem): Boolean {
        val r = rules
        // Almost every title is an old one: nothing to work out.
        if (!r.on || (r.no.isEmpty() && r.held.isEmpty() && r.at.isEmpty() && (item.addedAt in 0 until r.since))) return true
        return runCatching { state(item, r).shows }.getOrDefault(true)
    }

    /** Where a title stands. [seen] = when the Admin app first saw it, for servers that don't give the time. */
    fun state(item: MediaItem, r: Rules = rules, seen: Long = 0L): State {
        if (!r.on) return State(true, Why.OLD)
        val t = now()
        val k = key(item)
        val copy = copyKey(item)
        if (k in r.no || copy in r.no) return State(false, Why.LEFT_OUT)
        (r.at[copy] ?: r.at[k])?.let { return if (t >= it) State(true, Why.TIME) else State(false, Why.SET_TIME, it) }
        val said = cameAt(item)
        val came = if (said > 0) said else seen
        val ok = r.ok[copy] ?: r.ok[k]
        // An approved copy stays in; a copy that came after the approval (a new Dub) waits on its own.
        val keptAt = r.held[copy] ?: 0L
        if (ok != null && (copy in r.ok || if (came > 0) came <= ok else keptAt <= ok)) return State(true, Why.APPROVED)
        r.held[copy]?.let { h -> if (t < h + r.limit) return State(false, Why.HELD, h + r.limit) }
        if (came == 0L || came < r.since) return State(true, Why.OLD)
        if (r.autoFor(TitleVersions.serverOf(item), isAdult(item))) {
            val at = came + r.minutes * 60_000L
            // Phones can't keep back what they have no time for.
            return if (said == 0L) State(true, Why.FREE) else if (t >= at) State(true, Why.AUTO, at) else State(false, Why.WAITS, at)
        }
        val at = came + r.limit
        if (t >= at) return State(true, Why.FORGOTTEN, at)
        return if (said == 0L) State(true, Why.FREE) else State(false, Why.WAITS, at)
    }

    fun visible(list: List<MediaItem>): List<MediaItem> = if (!rules.on || list.all(::visible)) list else list.filter(::visible)

    /** Without the links of a server or Dub that was left out; if nothing else plays they stay. */
    fun links(item: MediaItem, list: List<StreamOption>): List<StreamOption> {
        val r = rules
        if (!r.on || r.no.isEmpty() || list.isEmpty()) return list
        val k = key(item) + "|"
        val out = r.no.keys.filter { it.startsWith(k) }.map { it.removePrefix(k) }
        if (out.isEmpty()) return list
        val left = list.filterNot { "${QualityPlan.serverOf(it)}|${QualityPlan.languageOf(it)}".lowercase() in out }
        return left.ifEmpty { list }
    }

    /** The titles the admin wants first in "Recently Added". */
    fun firstOnes(list: List<MediaItem>): List<MediaItem> {
        val f = rules.first
        if (!rules.on || f.isEmpty() || list.size < 2) return list
        val (a, b) = list.partition { key(it) in f }
        return if (a.isEmpty()) list else a.sortedBy { f.indexOf(key(it)) } + b
    }
}
