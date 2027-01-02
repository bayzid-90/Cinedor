package com.example.data.remote

import com.example.data.model.MediaItem
import com.example.data.model.isSeriesLike
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

/**
 * MovieBox (Cinedor 1) lists thousands of titles, but at times gives only its notice clip instead of
 * their videos. While that lasts, lists show the titles that do have a video first. A title of its that
 * no server has a video for goes to the very end for a day, but its poster always stays. The moment MovieBox gives real videos
 * again, everything is back as it was: the app finds that out by itself.
 */
object VideoFirst {
    private const val DAY = 24 * 60 * 60_000L
    private const val CHECK_EVERY = 30 * 60_000L

    /** True while MovieBox gives no videos. Kept on the phone, so the next start knows it at once. */
    @Volatile var closed: Boolean = true
        private set
    private val _version = MutableStateFlow(0)
    /** Goes up when lists have to be arranged again. */
    val version: StateFlow<Int> = _version

    private val empty = java.util.concurrent.ConcurrentHashMap<String, Long>()
    /** MovieBox titles that turned out to have a video on another server. */
    private val found = java.util.concurrent.ConcurrentHashMap<String, Long>()
    /** Looked for on Server 2 and not there: not asked again for a day. */
    private val notOnTwo = java.util.concurrent.ConcurrentHashMap<String, Long>()
    /** Titles that got only the notice since the last real video. */
    private val notices = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    /** Titles that got a real video while [closed]: two of them open the lists again, so one odd title never does. */
    private val reals = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    @Volatile private var checkedAt = 0L
    @Volatile private var file: File? = null
    /** Replaced in tests. */
    @Volatile var now: () -> Long = System::currentTimeMillis

    /** Called once at app start with the app's files folder. */
    fun init(dir: File) {
        val f = File(dir, "video_first.json")
        file = f
        runCatching {
            if (!f.exists()) return
            val o = JSONObject(f.readText())
            closed = o.optBoolean("closed", true)
            fun read(name: String, into: MutableMap<String, Long>) = o.optJSONObject(name)?.let { m -> m.keys().forEach { k -> m.optLong(k).takeIf { now() - it in 0 until DAY }?.let { into[k] = it } } }
            read("empty", empty); read("found", found); read("not2", notOnTwo)
        }
    }

    @Synchronized private fun save() {
        val f = file ?: return
        runCatching {
            fun out(m: Map<String, Long>) = JSONObject().apply { m.entries.filter { now() - it.value in 0 until DAY }.sortedByDescending { it.value }.take(1500).forEach { put(it.key, it.value) } }
            val t = File(f.path + ".tmp")
            t.writeText(JSONObject().put("closed", closed).put("empty", out(empty)).put("found", out(found)).put("not2", out(notOnTwo)).toString())
            t.renameTo(f)
        }
    }

    private fun keyOf(m: MediaItem) = "${TitleVersions.serverOf(m)}|" + TitleVersions.key(m.title).ifBlank { m.title.lowercase().trim() } + "|" + m.year.take(4) + "|" + if (m.isSeriesLike) "s" else "m"

    // ---- What the servers said ----

    /** MovieBox gave a real video for [id] (true) or only its notice (false). */
    fun movieBoxSaid(id: String, video: Boolean) {
        if (video) {
            notices.clear()
            if (!closed) return
            reals.add(id)
            if (reals.size < 2) return
            closed = false
            // What had no video while MovieBox was closed may have one now.
            empty.clear()
        } else {
            notices.add(id)
            if (closed || notices.size < 3) return
            closed = true; reals.clear()
        }
        save(); _version.value++
    }

    private val watched = setOf(1, 6, 7)

    /** What a look on every server gave for a title of Server 1, 6 or 7. [sure] = the servers really answered. */
    fun looked(item: MediaItem, video: Boolean, sure: Boolean) {
        if (TitleVersions.serverOf(item) !in watched) return
        val k = keyOf(item)
        if (video) {
            val wasHidden = empty.remove(k) != null
            val old = found.put(k, now())
            if (wasHidden) _version.value++
            if (wasHidden || old == null || now() - old > DAY / 4) save()
        } else if (sure && !isFound(k)) {
            empty[k] = now(); save()
            // The posters on screen stay put; the title is gone the next time a list is made.
        }
    }

    /**
     * Server 2 doesn't say which country a drama is from, so its titles can't join a K-Drama or C-Drama
     * list by themselves: the names MovieBox lists there are looked for on Server 2. [has] = true / false,
     * or null when Server 2 didn't answer. [onFound] runs each time one turns up.
     */
    suspend fun findOnTwo(items: List<MediaItem>, max: Int, has: suspend (MediaItem) -> Boolean?, onFound: suspend () -> Unit) {
        if (!closed) return
        val ask = items.filter { !hasVideo(it) && notOnTwo[keyOf(it)]?.let { t -> now() - t in 0 until DAY } != true }.distinctBy(::keyOf).take(max)
        if (ask.isEmpty()) return
        val gate = kotlinx.coroutines.sync.Semaphore(6)
        kotlinx.coroutines.coroutineScope {
            ask.forEach { m ->
                launch(Dispatchers.IO) {
                    gate.acquire()
                    val yes = try { kotlinx.coroutines.withTimeoutOrNull(8_000L) { runCatching { has(m) }.getOrNull() } } finally { gate.release() }
                    if (yes == true) { found[keyOf(m)] = now(); empty.remove(keyOf(m)); onFound() } else if (yes == false) notOnTwo[keyOf(m)] = now()
                }
            }
        }
        withContext(Dispatchers.IO) { save() }
    }

    private fun isFound(k: String) = found[k]?.let { now() - it in 0 until DAY } == true

    // ---- Lists ----

    /** Every server was asked and none had it, less than a day ago. */
    private fun known(m: MediaItem): Boolean = empty.isNotEmpty() && TitleVersions.serverOf(m) in watched &&
        empty[keyOf(m)]?.let { now() - it in 0 until DAY } == true && !TitleVersions.playsElsewhere(m)

    /** Out of the lists. Never a poster of MovieBox: those all stay, with or without a video. */
    fun hidden(m: MediaItem): Boolean = TitleVersions.serverOf(m) != 1 && known(m)

    fun hasVideo(m: MediaItem): Boolean = TitleVersions.serverOf(m) != 1 || !known(m) && (!closed || isFound(keyOf(m)) || TitleVersions.playsElsewhere(m))

    /** Without the titles that have no video anywhere. */
    fun visible(all: List<MediaItem>): List<MediaItem> = Waiting.visible(all).let { list -> if (empty.isEmpty() || list.none(::hidden)) list else list.filterNot(::hidden) }

    /** Titles with a video first, those known to have none last; otherwise the order stays. */
    fun arrange(list: List<MediaItem>): List<MediaItem> {
        val shown = visible(list)
        if (!closed && empty.isEmpty() || shown.size < 2) return shown
        val (yes, no) = shown.partition(::hasVideo)
        val (none, unsure) = no.partition(::known)
        return if (no.isEmpty()) shown else yes + unsure + none
    }

    /** An 18+ title that very likely plays: Server 4's can only be saved, and Servers 1 and 6 list many they have no video for. */
    fun likely(m: MediaItem): Boolean = !known(m) && (TitleVersions.serverOf(m) !in setOf(1, 4, 6) || isFound(keyOf(m)))

    /** A page of the 18+ Zone: those that very likely play, those to save, the unsure ones, and last those known to have no video. */
    fun adultOrder(list: List<MediaItem>): List<MediaItem> = visible(list).sortedBy {
        when { likely(it) -> 0; known(it) -> 3; TitleVersions.serverOf(it) == 4 -> 1; else -> 2 }
    }

    /**
     * A page that grows as the viewer scrolls: nothing is ever put in above what is already shown.
     * Titles only MovieBox has wait until the others have run out.
     */
    class Page(private val keyOf: (MediaItem) -> String) {
        private val shown = LinkedHashMap<String, MediaItem>()
        private val waiting = LinkedHashMap<String, MediaItem>()

        /** [done] = this load has ended: if it brought too little to see, the waiting ones are shown. */
        @Synchronized fun add(items: List<MediaItem>, done: Boolean = false, waitFor: Boolean = true): List<MediaItem> {
            TitleVersions.remember(items)
            items.forEach { m -> val k = keyOf(m); if (k !in shown) { if (k !in waiting || hasVideo(m)) waiting[k] = m } }
            waiting.entries.filter { !waitFor || hasVideo(it.value) }.forEach { shown[it.key] = it.value; waiting.remove(it.key) }
            if (done) {
                val fresh = shown.size - sizeAtLast
                if (fresh < ENOUGH) { shown.putAll(waiting); waiting.clear() }
                sizeAtLast = shown.size
            }
            return visible(shown.values.toList())
        }
        /** The viewer refreshed the page: what [fresh] brought comes on top, what was here before stays below it. */
        fun renew(fresh: Page): List<MediaItem> {
            val (new, wait) = synchronized(fresh) { LinkedHashMap(fresh.shown) to LinkedHashMap(fresh.waiting) }
            return synchronized(this) {
                if (new.isNotEmpty()) {
                    shown.forEach { (k, v) -> if (k !in new) new[k] = v }
                    waiting.forEach { (k, v) -> if (k !in wait) wait[k] = v }
                    shown.clear(); shown.putAll(new)
                    waiting.clear(); wait.forEach { (k, v) -> if (k !in shown) waiting[k] = v }
                    sizeAtLast = shown.size
                }
                visible(shown.values.toList())
            }
        }
        private var sizeAtLast = 0
        @Synchronized fun waiting(): List<MediaItem> = waiting.values.toList()
        @Synchronized fun all(): List<MediaItem> = shown.values + waiting.values
        @Synchronized fun clear() { shown.clear(); waiting.clear(); sizeAtLast = 0 }
        private companion object { const val ENOUGH = 9 }
    }

    // ---- Is MovieBox open again? ----

    /** Every half hour at most: asks MovieBox for the videos of a few titles it lists right now. */
    suspend fun check(titles: suspend () -> List<MediaItem>, videoOf: suspend (MediaItem) -> Boolean) = withContext(Dispatchers.IO) {
        val t = now()
        if (t - checkedAt in 0 until CHECK_EVERY) return@withContext
        checkedAt = t
        val some = runCatching { titles() }.getOrDefault(emptyList()).filter { it.id.isNotBlank() && it.id.all(Char::isDigit) }.distinctBy { it.id }.take(4)
        // No list means no internet: ask again next time.
        if (some.isEmpty()) checkedAt = 0L
        var real = 0
        for (m in some) if (runCatching { videoOf(m) }.getOrDefault(false) && ++real == 2) break
    }

    /** For tests. */
    fun reset(closed: Boolean = true) { file = null; empty.clear(); found.clear(); notOnTwo.clear(); notices.clear(); reals.clear(); checkedAt = 0L; now = System::currentTimeMillis; this.closed = closed; _version.value++ }
}
