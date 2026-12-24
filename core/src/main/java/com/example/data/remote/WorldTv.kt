package com.example.data.remote

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Free channels from the rest of the world (iptv-org), added after the app's own list: sports,
 * films, kids, music, news and more. They load on their own, so the usual list is never slower,
 * and the playlists are downloaded at most once a day.
 */
object WorldTv {
    private const val BASE = "https://iptv-org.github.io/iptv/"

    /** Our own languages first, then by kind, then everything in English. */
    private val LISTS = listOf(
        "languages/ben", "languages/hin", "languages/urd", "languages/tam", "languages/tel",
        "languages/mal", "languages/kan", "languages/mar", "languages/pan",
        "categories/sports", "categories/movies", "categories/kids", "categories/animation",
        "categories/documentary", "categories/music", "categories/news", "categories/religious",
        "languages/eng"
    )
    private const val MAX_AGE_MS = 24L * 60 * 60 * 1000

    private val http = OkHttpClient.Builder().dns(SmartDns).addInterceptor(MultiNet)
        .connectionPool(HttpPools.register(okhttp3.ConnectionPool()))
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private val lock = Mutex()

    /** The world channels of this app session (empty until [load] has finished once). */
    @Volatile var cached: List<TvChannel> = emptyList()
        private set

    /** Turned off in tests, which have no real internet. */
    @Volatile var enabled = true

    private fun playlist(context: Context, path: String): String {
        val saved = File(context.filesDir, "tv_world_" + path.substringAfter('/') + ".m3u")
        val fresh = saved.exists() && System.currentTimeMillis() - saved.lastModified() < MAX_AGE_MS
        if (!fresh) runCatching {
            http.newCall(Request.Builder().url("$BASE$path.m3u").build()).execute().use { r ->
                val text = if (r.isSuccessful) r.body?.string().orEmpty() else ""
                if ("#EXTINF" in text) {
                    val tmp = File(saved.parentFile, saved.name + ".tmp")
                    tmp.writeText(text)
                    tmp.renameTo(saved)
                }
            }
        }
        return runCatching { saved.readText() }.getOrDefault("")
    }

    /** Every world channel that isn't in [base] yet. */
    suspend fun load(context: Context, base: List<TvChannel>): List<TvChannel> = withContext(Dispatchers.IO) {
        if (!enabled) return@withContext emptyList()
        lock.withLock {
            if (cached.isEmpty()) {
                val texts = coroutineScope { LISTS.map { async { playlist(context, it) } }.awaitAll() }
                cached = pick(texts, base)
            }
            cached
        }
    }

    /** Joins the playlists and leaves out what the app already has or what can't be played openly. */
    fun pick(texts: List<String>, base: List<TvChannel>): List<TvChannel> {
        val ids = base.map { it.id }.toHashSet()
        val tvg = base.map { it.tvgId.lowercase() }.filter { it.isNotBlank() }.toHashSet()
        val names = base.map { TvChannels.keyOf(it.name) }.filter { it.isNotBlank() }.toHashSet()
        val urls = base.flatMap { ch -> ch.sources.map { it.url } }.toHashSet()
        val seen = HashSet<String>()
        return texts.flatMap { TvChannels.parse(open(it), ::kindOf) }.filter { ch ->
            ch.id !in ids && ch.tvgId.lowercase() !in tvg && TvChannels.keyOf(ch.name) !in names &&
                ch.sources.none { it.url in urls } && seen.add(ch.id)
        }
    }

    private val adult = Regex("\\b(xxx|porn\\w*|erotic\\w*|playboy|hustler|sexy|18\\+)", RegexOption.IGNORE_CASE)

    /** Only links anyone may open as they are: no country lock, no special headers, nothing 18+. */
    private fun open(text: String): String {
        val out = StringBuilder()
        var info: String? = null
        text.lineSequence().map { it.trim() }.forEach { line ->
            when {
                line.startsWith("#EXTINF") -> info = line.takeUnless {
                    "Geo-blocked" in it || "http-user-agent=" in it || "http-referrer=" in it ||
                        adult.containsMatchIn(it.replace(Regex("(?<=[a-z])(?=[A-Z])"), " "))
                }
                line.startsWith("#EXTVLCOPT") -> info = null
                line.startsWith("http") -> { info?.let { out.append(it).append('\n').append(line).append('\n') }; info = null }
            }
        }
        return out.toString()
    }

    /** The app's group for a playlist group such as "Animation;Kids"; null = decide by the name. */
    fun kindOf(group: String): String? {
        val g = group.split(';').map { it.trim() }.toSet()
        return when {
            "Sports" in g -> "Sports"
            "Kids" in g || "Animation" in g -> "Kids"
            "Religious" in g -> "Devotional"
            "News" in g || "Business" in g || "Weather" in g || "Legislative" in g -> "News"
            "Music" in g -> "Music"
            "Movies" in g -> "Movies"
            "Documentary" in g || "Science" in g || "Education" in g || "Travel" in g -> "Documentary"
            g.any { it in setOf("Entertainment", "Series", "Comedy", "Classic", "Family", "Lifestyle", "Cooking", "Culture") } -> "Entertainment"
            else -> null
        }
    }
}
