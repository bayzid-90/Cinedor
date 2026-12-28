package com.example.ui.components

import android.content.Context
import android.net.ConnectivityManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.coroutineContext

/**
 * Cinedor's own video downloader.
 * - Splits big files into 8 parts downloaded at the same time; a connection that finishes early
 *   takes over half of the biggest part left, so one slow connection can't hold up the end
 * - Pause / Resume at any time, and continues after the app restarts
 * - Retries broken connections automatically
 */
object CinedorDownloader {
    private const val PREFS = "cinedor_downloader"
    private const val PARTS = 8
    /** A part with more than this left is split in two when another connection becomes free. */
    private const val MIN_STEAL_BYTES = 3L * 1024 * 1024
    /** With more than this saved, a different file isn't started from the beginning by itself. */
    private const val KEEP_BYTES = 40L * 1024 * 1024
    private const val MIN_SPLIT_BYTES = 8L * 1024 * 1024
    private const val UA = "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36"

    // Safety net: any error left in a download job is logged, never a crash.
    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO +
            kotlinx.coroutines.CoroutineExceptionHandler { _, e -> android.util.Log.w("CinedorDownloader", "download error", e) }
    )
    private val jobs = ConcurrentHashMap<Long, Job>()
    private val lock = Any()

    private class Part(val start: Long, @Volatile var end: Long, @Volatile var pos: Long)

    private class Task(
        val id: Long,
        @Volatile var url: String,
        @Volatile var headers: Map<String, String>,
        val filePath: String,
        var total: Long,
        var state: DownloadState,
        var parts: MutableList<Part>,
        var single: Boolean,
        /** Links to the same quality on other servers, not tried yet. */
        @Volatile var spares: List<Pair<String, Map<String, String>>> = emptyList()
    )

    private val tasks = ConcurrentHashMap<Long, Task>()
    private var loaded = false

    // ---------------------------------------------------------------- persistence

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun load(context: Context) {
        synchronized(lock) {
            if (loaded) return
            val raw = prefs(context).getString("tasks", null)
            if (raw != null) runCatching {
                val arr = JSONArray(raw)
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val h = o.optJSONObject("headers") ?: JSONObject()
                    val headers = h.keys().asSequence().associateWith { h.optString(it) }
                    val pa = o.optJSONArray("parts") ?: JSONArray()
                    val parts: MutableList<Part> = java.util.concurrent.CopyOnWriteArrayList(List(pa.length()) { j ->
                        val p = pa.getJSONObject(j)
                        Part(p.getLong("s"), p.getLong("e"), p.getLong("p"))
                    })
                    val t = Task(
                        id = o.getLong("id"),
                        url = o.getString("url"),
                        headers = headers,
                        filePath = o.getString("file"),
                        total = o.optLong("total", -1L),
                        state = runCatching { DownloadState.valueOf(o.optString("state")) }.getOrDefault(DownloadState.PAUSED),
                        parts = parts,
                        single = o.optBoolean("single", false),
                        spares = (o.optJSONArray("spares") ?: JSONArray()).let { a ->
                            (0 until a.length()).mapNotNull { k -> a.optJSONObject(k) }.map { x -> x.optString("url") to (x.optJSONObject("headers") ?: JSONObject()).let { y -> y.keys().asSequence().associateWith { y.optString(it) } } }
                        }
                    )
                    tasks[t.id] = t
                }
            }
            loaded = true
        }
    }

    private fun save(context: Context) {
        synchronized(lock) {
            val arr = JSONArray()
            tasks.values.forEach { t ->
                val h = JSONObject()
                t.headers.forEach { (k, v) -> h.put(k, v) }
                val pa = JSONArray()
                t.parts.forEach { p -> pa.put(JSONObject().put("s", p.start).put("e", p.end).put("p", p.pos)) }
                arr.put(
                    JSONObject()
                        .put("id", t.id)
                        .put("url", t.url)
                        .put("headers", h)
                        .put("file", t.filePath)
                        .put("total", t.total)
                        .put("state", t.state.name)
                        .put("parts", pa)
                        .put("single", t.single)
                        .put("spares", JSONArray().apply { t.spares.forEach { (u, hs) -> put(JSONObject().put("url", u).put("headers", JSONObject(hs))) } })
                )
            }
            prefs(context).edit().putString("tasks", arr.toString()).apply()
        }
    }

    // ---------------------------------------------------------------- public API

    fun isOwn(id: Long): Boolean = id < 0

    /** Creates a new download and starts it. Returns the id used in DownloadStore. */
    fun create(context: Context, url: String, headers: Map<String, String>, filePath: String, spares: List<Pair<String, Map<String, String>>> = emptyList()): Long {
        load(context)
        val id = -System.currentTimeMillis()
        tasks[id] = Task(id, url, headers, filePath, -1L, DownloadState.QUEUED, mutableListOf(), false, spares)
        save(context)
        start(context, id)
        return id
    }

    /** The link a download came from and the page that gave it (Referer), or null when unknown. */
    fun sourceOf(context: Context, id: Long): Pair<String, String>? {
        load(context)
        val t = tasks[id] ?: return null
        return t.url to (t.headers["Referer"] ?: t.headers["referer"]).orEmpty()
    }

    /** (state, downloaded bytes, total bytes) */
    fun status(context: Context, id: Long): Triple<DownloadState, Long, Long> {
        load(context)
        val t = tasks[id] ?: return Triple(DownloadState.FAILED, 0L, 0L)
        val done = if (t.single || t.parts.isEmpty()) File(t.filePath).let { if (it.exists()) it.length() else 0L }
        else t.parts.sumOf { (minOf(it.pos, it.end + 1) - it.start).coerceAtLeast(0L) }
        val state = if (t.state == DownloadState.RUNNING && jobs[id]?.isActive != true) DownloadState.PAUSED else t.state
        return Triple(state, done, t.total)
    }

    fun pause(context: Context, id: Long) {
        load(context)
        val t = tasks[id] ?: return
        jobs.remove(id)?.cancel()
        if (t.state != DownloadState.DONE) t.state = DownloadState.PAUSED
        save(context)
        startNext(context)
    }

    fun resume(context: Context, id: Long) {
        load(context)
        val t = tasks[id] ?: return
        if (t.state == DownloadState.DONE) return
        t.state = DownloadState.QUEUED
        save(context)
        start(context, id)
        DownloadNotifier.ensureRunning(context)
    }

    fun delete(context: Context, id: Long) {
        load(context)
        jobs.remove(id)?.cancel()
        tasks.remove(id)?.let { runCatching { File(it.filePath).delete() } }
        save(context)
        startNext(context)
    }

    /** Restarts downloads that were running when the app was closed. */
    fun resumeInterrupted(context: Context) {
        load(context)
        tasks.values.filter { it.state == DownloadState.RUNNING || it.state == DownloadState.QUEUED }
            .forEach { if (jobs[it.id]?.isActive != true) it.state = DownloadState.QUEUED }
        save(context)
        startNext(context)
    }

    /** How many files may download at the same time: one, more with a plan. */
    internal val atOnce: Int get() = com.example.ui.account.MyControls.downloads ?: PremiumState.plan.downloads

    /** Starts the oldest waiting downloads until as many run as the user's plan allows. */
    private fun startNext(context: Context) {
        val next = synchronized(this) {
            val room = atOnce - jobs.values.count { it.isActive }
            if (room <= 0) return
            tasks.values.filter { it.state == DownloadState.QUEUED && jobs[it.id]?.isActive != true }
                .sortedByDescending { it.id }.take(room) // ids are -time: biggest = oldest
        }
        next.forEach { start(context, it.id) }
    }

    fun hasActive(context: Context): Boolean {
        load(context)
        return tasks.values.any { it.state == DownloadState.RUNNING || it.state == DownloadState.QUEUED }
    }

    // ---------------------------------------------------------------- engine

    /**
     * Opens the link, following redirects by hand: Android won't follow an https → http move on
     * its own, and a worker link often hands the file over that way.
     */
    private fun open(t: Task, range: String?): HttpURLConnection {
        var target = t.url
        repeat(6) {
            val c = URL(target).openConnection() as HttpURLConnection
            c.connectTimeout = 15_000
            c.readTimeout = 30_000
            c.instanceFollowRedirects = false
            t.headers.forEach { (k, v) -> if (k.isNotBlank() && v.isNotBlank()) c.setRequestProperty(k, v) }
            if (t.headers.keys.none { it.equals("User-Agent", true) }) c.setRequestProperty("User-Agent", UA)
            // Raw bytes only: a zipped answer would break the byte ranges.
            c.setRequestProperty("Accept-Encoding", "identity")
            if (range != null) c.setRequestProperty("Range", range)
            val code = c.responseCode
            val loc = c.getHeaderField("Location")
            if (code in 300..399 && !loc.isNullOrBlank()) {
                target = URL(URL(target), loc).toString()
                c.disconnect()
            } else {
                return c
            }
        }
        throw IllegalStateException("Too many redirects")
    }

    /** True when the response is a web page / error text instead of a video file. */
    private fun isTextReply(c: HttpURLConnection): Boolean {
        val type = c.contentType?.lowercase().orEmpty()
        return "text/" in type || "json" in type || "xml" in type
    }

    /** Looks at the first bytes: MP4/MOV, MKV/WebM, MPEG-TS, AVI or FLV. */
    private fun looksLikeVideo(path: String): Boolean = runCatching {
        val head = ByteArray(16)
        val n = java.io.FileInputStream(path).use { it.read(head) }
        if (n < 12) return false
        val s4 = String(head, 4, 4, Charsets.ISO_8859_1)
        when {
            s4 == "ftyp" || s4 == "moov" || s4 == "mdat" || s4 == "free" || s4 == "wide" -> true
            head[0] == 0x1A.toByte() && head[1] == 0x45.toByte() && head[2] == 0xDF.toByte() && head[3] == 0xA3.toByte() -> true
            head[0] == 0x47.toByte() -> true
            String(head, 0, 4, Charsets.ISO_8859_1) == "RIFF" || String(head, 0, 3, Charsets.ISO_8859_1) == "FLV" -> true
            else -> false
        }
    }.getOrDefault(false)

    private fun online(context: Context): Boolean = runCatching {
        (context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager).activeNetwork != null
    }.getOrDefault(true)

    /**
     * The link doesn't work: goes over to the next server's link of the same quality. What is saved already is
     * kept when the new link is the very same file; when much of a different one is saved, the download stops
     * instead and Retry goes on with the old link. False = nothing to change to.
     */
    private fun changeLink(t: Task): Boolean {
        val old = t.url to t.headers
        val got = if (t.single) File(t.filePath).length() else t.parts.sumOf { (minOf(it.pos, it.end + 1) - it.start).coerceAtLeast(0L) }
        while (t.spares.isNotEmpty()) {
            val (u, h) = t.spares.first()
            t.url = u; t.headers = h
            t.spares = t.spares.drop(1)
            val total = runCatching { sizeOf(t) }.getOrNull() ?: continue
            if (t.total > 0 && total.first == t.total && total.second) return true
            if (got > KEEP_BYTES) continue
            runCatching { File(t.filePath).delete() }
            t.total = -1L; t.single = false; t.parts = java.util.concurrent.CopyOnWriteArrayList()
            return true
        }
        t.url = old.first; t.headers = old.second
        return false
    }

    /** The length of the file and whether it can be asked for in parts. */
    private fun sizeOf(t: Task): Pair<Long, Boolean> {
        val c = open(t, "bytes=0-0")
        try {
            val code = c.responseCode
            if (code in 200..299 && isTextReply(c)) throw IllegalStateException("Not a video file")
            return when (code) {
                206 -> (c.getHeaderField("Content-Range")?.substringAfterLast('/')?.trim()?.toLongOrNull() ?: -1L) to true
                in 200..299 -> c.contentLengthLong to false
                else -> throw IllegalStateException("HTTP $code")
            }
        } finally {
            c.disconnect()
        }
    }

    private fun isMetered(context: Context): Boolean = runCatching {
        (context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager).isActiveNetworkMetered
    }.getOrDefault(false)

    private fun start(context: Context, id: Long) {
        val app = context.applicationContext
        val t = tasks[id] ?: return
        synchronized(this) {
        if (jobs[id]?.isActive == true) return
        // The rest wait as QUEUED and start in turn.
        if (jobs.count { (k, j) -> k != id && j.isActive } >= atOnce) return
        jobs[id] = scope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
            if (AppSettings.wifiOnlyDownloads && isMetered(app)) {
                t.state = DownloadState.PAUSED
                save(app)
                return@launch
            }
            t.state = DownloadState.RUNNING
            save(app)
            var end = DownloadState.FAILED
            var saver: Job? = null
            try {
                prepare(t)
                save(app)
                saver = launch {
                    while (isActive) {
                        delay(1500L)
                        save(app)
                    }
                }
                if (t.single) runSingle(t) else {
                    // A failing part (expired link "410", no internet...) only marks the download as
                    // failed; it must never escape and crash the app.
                    // Each connection downloads its part, then takes over half of the biggest part
                    // still left, so no slow connection holds up the end of the download.
                    val first = t.parts.filter { it.pos <= it.end }
                    val workers = maxOf(first.size, PARTS)
                    val queue = java.util.concurrent.ConcurrentLinkedQueue(first)
                    List(workers) {
                        async {
                            var p: Part? = queue.poll() ?: steal(t)
                            while (p != null && isActive) {
                                try {
                                    runPart(t, p)
                                } catch (e: kotlinx.coroutines.CancellationException) {
                                    throw e
                                } catch (_: Throwable) {
                                    break
                                }
                                p = queue.poll() ?: steal(t)
                            }
                        }
                    }.awaitAll()
                }
                val complete = if (t.single) true else t.parts.all { it.pos > it.end }
                // A finished file that isn't a video (an error page saved instead) can't play: mark it failed.
                end = if (complete && looksLikeVideo(t.filePath)) DownloadState.DONE else DownloadState.FAILED
            } catch (e: kotlinx.coroutines.CancellationException) {
                if (t.state != DownloadState.DONE) t.state = DownloadState.PAUSED
                save(app)
                throw e
            } catch (e: Throwable) {
                end = DownloadState.FAILED
            } finally {
                saver?.cancel()
            }
            // A dead link: the same quality from another server, while there is internet to ask it.
            if (end == DownloadState.FAILED && t.spares.isNotEmpty() && online(app) && changeLink(t)) end = DownloadState.QUEUED
            // Paused or deleted meanwhile.
            if (!isActive || tasks[id] !== t) return@launch
            t.state = end
            save(app)
            jobs.remove(id)
            if (end == DownloadState.QUEUED) start(app, id)
            startNext(app)
        }
        jobs[id]?.start()
        }
    }

    /** Finds the file size and whether the server allows parallel parts. */
    private fun prepare(t: Task) {
        if (t.total > 0 && (t.single || t.parts.isNotEmpty())) return
        val (total, ranges) = sizeOf(t)
        t.total = total
        val file = File(t.filePath).apply { parentFile?.mkdirs() }
        if (ranges && total >= MIN_SPLIT_BYTES) {
            RandomAccessFile(file, "rw").use { it.setLength(total) }
            val size = total / PARTS
            t.parts = java.util.concurrent.CopyOnWriteArrayList(List(PARTS) { i ->
                val s = i * size
                val e = if (i == PARTS - 1) total - 1 else (s + size - 1)
                Part(s, e, s)
            })
            t.single = false
        } else {
            t.single = true
            t.parts = java.util.concurrent.CopyOnWriteArrayList()
        }
    }

    /** Splits the part with the most left in two and returns the second half (or null). */
    private fun steal(t: Task): Part? = synchronized(t) {
        val victim = t.parts.maxByOrNull { it.end - it.pos } ?: return null
        val left = victim.end - victim.pos + 1
        if (left < MIN_STEAL_BYTES) return null
        val oldEnd = victim.end
        val mid = victim.pos + left / 2
        victim.end = mid - 1
        Part(mid, oldEnd, mid).also { t.parts.add(it) }
    }

    private suspend fun runPart(t: Task, p: Part) {
        var attempts = 0
        while (p.pos <= p.end && coroutineContext.isActive) {
            try {
                val c = open(t, "bytes=${p.pos}-${p.end}")
                try {
                    if (c.responseCode != 206 || isTextReply(c)) throw IllegalStateException("No range support (${c.responseCode})")
                    RandomAccessFile(t.filePath, "rw").use { raf ->
                        raf.seek(p.pos)
                        c.inputStream.use { input ->
                            val buf = ByteArray(128 * 1024)
                            while (coroutineContext.isActive && p.pos <= p.end) {
                                val n = input.read(buf)
                                if (n < 0) break
                                val take = minOf(n.toLong(), p.end - p.pos + 1).toInt()
                                raf.write(buf, 0, take)
                                p.pos += take
                            }
                        }
                    }
                } finally {
                    c.disconnect()
                }
                attempts = 0
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                attempts++
                if (attempts > 6) throw e
                delay(1500L * attempts)
            }
        }
    }

    /** Servers without range support: one stream (resumes by appending when possible). */
    private suspend fun runSingle(t: Task) {
        var attempts = 0
        while (coroutineContext.isActive) {
            val file = File(t.filePath)
            val have = if (file.exists()) file.length() else 0L
            if (t.total > 0 && have >= t.total) return
            try {
                val c = open(t, if (have > 0) "bytes=$have-" else null)
                try {
                    val code = c.responseCode
                    val append = have > 0 && code == 206
                    if (code !in 200..299 || isTextReply(c)) throw IllegalStateException("HTTP $code")
                    if (t.total <= 0) t.total = if (append) have + c.contentLengthLong else c.contentLengthLong
                    java.io.FileOutputStream(file, append).use { out ->
                        c.inputStream.use { input ->
                            val buf = ByteArray(128 * 1024)
                            while (coroutineContext.isActive) {
                                val n = input.read(buf)
                                if (n < 0) break
                                out.write(buf, 0, n)
                            }
                        }
                    }
                } finally {
                    c.disconnect()
                }
                if (!coroutineContext.isActive) return
                if (t.total <= 0 || File(t.filePath).length() >= t.total) return
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                attempts++
                if (attempts > 6) throw e
                delay(1500L * attempts)
            }
        }
    }
}
