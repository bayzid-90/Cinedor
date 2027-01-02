package com.example.data.remote

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Checks which TV links are working right now, from the user's own phone and network, so only
 * active channels are shown. Results are remembered for a few hours (working links longer than
 * broken ones) so opening the TV tab again is instant.
 */
object TvHealth {
    private const val ALIVE_TTL_MS = 6L * 60 * 60 * 1000
    private const val DEAD_TTL_MS = 2L * 60 * 60 * 1000
    private const val UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    private val http = OkHttpClient.Builder().dns(com.example.data.remote.SmartDns).addInterceptor(com.example.data.remote.MultiNet)
        .connectionPool(HttpPools.register(okhttp3.ConnectionPool()))
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(7, TimeUnit.SECONDS)
        .callTimeout(10, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    /** url -> (alive, checked at). */
    private val results = ConcurrentHashMap<String, Pair<Boolean, Long>>()
    @Volatile private var loaded = false

    /** The checked list from this app session, so the TV tab opens instantly the next time. */
    @Volatile var lastChecked: List<TvChannel>? = null

    /** Turned off in screenshot tests, which have no real internet. */
    @Volatile var enabled = true

    private fun file(context: Context) = File(context.filesDir, "tv_health.txt")

    private fun loadSaved(context: Context) {
        if (loaded) return
        loaded = true
        runCatching {
            file(context).takeIf { it.exists() }?.readLines()?.forEach { line ->
                val p = line.split('\t')
                if (p.size == 3) p[2].toLongOrNull()?.let { results[p[0]] = (p[1] == "1") to it }
            }
        }
    }

    private fun save(context: Context) {
        runCatching {
            val now = System.currentTimeMillis()
            val tmp = File(context.filesDir, "tv_health.txt.tmp")
            tmp.bufferedWriter().use { w ->
                results.forEach { (url, r) ->
                    if (now - r.second < ALIVE_TTL_MS) w.append(url).append('\t').append(if (r.first) "1" else "0").append('\t').append(r.second.toString()).append('\n')
                }
            }
            tmp.renameTo(file(context))
        }
    }

    /** Remembered answer for a link, or null when it hasn't been checked lately. */
    private fun known(url: String): Boolean? {
        val r = results[url] ?: return null
        val age = System.currentTimeMillis() - r.second
        return if (age < (if (r.first) ALIVE_TTL_MS else DEAD_TTL_MS)) r.first else null
    }

    /** Answers from before this moment are tested once more; until then they still set the order. */
    @Volatile private var testSince = 0L

    /** The viewer asked for a refresh: every link is tested again (at most once a minute). */
    fun testAgain() { val now = System.currentTimeMillis(); if (now - testSince > 60_000L) testSince = now }

    private fun tested(url: String): Boolean? = known(url)?.takeIf { (results[url]?.second ?: 0L) >= testSince }

    /** Opens the link and looks at the first bytes: a playlist, a DASH file or video data means it works. */
    private fun probe(src: TvSource): Boolean = runCatching {
        val req = Request.Builder().url(src.url)
            .header("User-Agent", src.userAgent.ifBlank { UA })
            .apply { if (src.referer.isNotBlank()) header("Referer", src.referer) }
            .build()
        http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) return@use false
            val type = r.header("Content-Type").orEmpty().lowercase()
            val buf = ByteArray(2048)
            val n = r.body?.byteStream()?.let { input ->
                var total = 0
                while (total < buf.size) {
                    val read = input.read(buf, total, buf.size - total)
                    if (read <= 0) break
                    total += read
                }
                total
            } ?: 0
            if (n <= 0) return@use false
            val head = String(buf, 0, n, Charsets.ISO_8859_1)
            head.contains("#EXTM3U") || head.contains("<MPD") ||
                buf[0] == 0x47.toByte() || // MPEG-TS video
                type.contains("video") || type.contains("mp2t")
        }
    }.getOrDefault(false)

    private fun alive(src: TvSource): Boolean {
        tested(src.url)?.let { return it }
        val ok = probe(src)
        results[src.url] = ok to System.currentTimeMillis()
        return ok
    }

    /** True when at least one link of the channel worked at its last check. */
    fun isUp(ch: TvChannel): Boolean = ch.sources.any { known(it.url) == true }

    /** When the channel was last tested (0 = never): for one on air, when its working link answered. */
    fun checkedAt(ch: TvChannel): Long =
        ch.sources.mapNotNull { results[it.url] }.let { r -> r.filter { it.first }.ifEmpty { r } }.maxOfOrNull { it.second } ?: 0L

    /** True when every link of the channel failed its last check (the channel is still shown). */
    fun isDown(ch: TvChannel): Boolean = ch.sources.isNotEmpty() && ch.sources.all { known(it.url) == false }

    /**
     * Working links first, then unchecked ones, then the ones that failed last time. The status
     * of each link is read ONCE before sorting: the background check keeps changing it, and a
     * value that changes during a sort crashes it ("Comparison method violates its general contract").
     */
    private fun ordered(ch: TvChannel): TvChannel {
        val rankOf = ch.sources.map { it to when (known(it.url)) { true -> 0; null -> 1; false -> 2 } }
        return ch.copy(sources = rankOf.sortedBy { it.second }.map { it.first })
    }

    /** Channels never disappear: ones known to work come first, ones that failed last go to the end. */
    private fun rank(channels: List<TvChannel>): List<TvChannel> =
        channels.map { ordered(it) }
            .map { it to isDown(it) }          // snapshot, then sort
            .sortedBy { if (it.second) 1 else 0 }
            .map { it.first }

    /**
     * Every channel stays in the list (a failed check is often only a slow network); links that
     * work are tried first. Used to show the list straight away.
     */
    fun applyKnown(context: Context, channels: List<TvChannel>): List<TvChannel> {
        loadSaved(context)
        return rank(channels)
    }

    /**
     * Checks every channel (a few at a time). For each channel the links are tried in order until
     * one works and that link goes first. No channel is ever removed: ones with no working link
     * right now move to the end. [onProgress] gets the count checked so far and the list as it stands.
     */
    suspend fun check(
        context: Context,
        channels: List<TvChannel>,
        every: Int = 40,
        onProgress: suspend (done: Int, total: Int, current: List<TvChannel>) -> Unit
    ): List<TvChannel> = withContext(Dispatchers.IO) {
        loadSaved(context)
        val total = channels.size
        val done = AtomicInteger(0)
        val gate = Semaphore(12)
        fun current() = rank(channels)
        coroutineScope {
            channels.map { ch ->
                async {
                    gate.withPermit {
                        ch.sources.firstOrNull { alive(it) }
                        val d = done.incrementAndGet()
                        if (d % every == 0 || d == total) onProgress(d, total, current())
                    }
                }
            }.awaitAll()
        }
        save(context)
        current().also { lastChecked = it }
    }

    /**
     * Checks extra channels (the ones of the group being looked at) without touching the saved main
     * list. Already checked links answer from memory. [onProgress] is told when the order may change.
     */
    suspend fun checkMore(context: Context, channels: List<TvChannel>, every: Int = 40, onProgress: suspend (done: Int, total: Int) -> Unit) =
        withContext(Dispatchers.IO) {
            loadSaved(context)
            val todo = channels.filter { ch -> ch.sources.none { tested(it.url) == true } && !(ch.sources.isNotEmpty() && ch.sources.all { tested(it.url) == false }) }
            if (todo.isEmpty()) return@withContext
            val done = AtomicInteger(0)
            val gate = Semaphore(12)
            try {
                coroutineScope {
                    todo.map { ch ->
                        async {
                            gate.withPermit {
                                ch.sources.firstOrNull { alive(it) }
                                val d = done.incrementAndGet()
                                if (d % every == 0 || d == todo.size) onProgress(d, todo.size)
                            }
                        }
                    }.awaitAll()
                }
            } finally {
                save(context)
            }
        }
}
