package com.example.data.remote

import com.example.data.model.StreamOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request

/**
 * An "Auto" HLS link (master playlist) holds several qualities inside it (1080p, 720p, 480p…).
 * Those are listed as their own choices next to the Auto link, so every quality a server has
 * shows up in the quality list.
 */
object HlsVariants {

    private fun isMasterCandidate(o: StreamOption): Boolean {
        val hls = o.url.contains(".m3u8", true) || o.format.equals("HLS", true)
        val q = o.quality.lowercase()
        val noQuality = q.isBlank() || q == "auto" || Regex("\\d{3,4}").find(q) == null
        return hls && noQuality
    }

    suspend fun expand(streams: List<StreamOption>): List<StreamOption> = coroutineScope {
        val masters = streams.filter(::isMasterCandidate).take(3)
        if (masters.isEmpty()) return@coroutineScope streams
        val extra = masters.map { m ->
            async { withTimeoutOrNull(4_000L) { variants(m) }.orEmpty() }
        }.awaitAll().flatten()
        (streams + extra).distinctBy { it.url }
    }

    private suspend fun variants(master: StreamOption): List<StreamOption> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url(master.url)
                .header("User-Agent", StreamHttp.userAgent(master))
                .apply { StreamHttp.requestHeaders(master).forEach { (k, v) -> header(k, v) } }
                .build()
            val body = StreamHttp.client.newCall(req).execute().use { r ->
                if (!r.isSuccessful) return@runCatching emptyList<StreamOption>()
                r.body?.string().orEmpty()
            }
            if (!body.contains("#EXT-X-STREAM-INF")) return@runCatching emptyList<StreamOption>()
            val base = master.url.toHttpUrlOrNull() ?: return@runCatching emptyList<StreamOption>()
            val server = Regex("Server\\s*\\d{1,2}", RegexOption.IGNORE_CASE).find(master.label)?.value
            val lines = body.lines()
            data class V(val height: Int, val bandwidth: Long, val url: String)
            val found = mutableListOf<V>()
            lines.forEachIndexed { i, line ->
                if (!line.startsWith("#EXT-X-STREAM-INF")) return@forEachIndexed
                val height = Regex("RESOLUTION=\\d+x(\\d+)").find(line)?.groupValues?.get(1)?.toIntOrNull() ?: return@forEachIndexed
                val bw = Regex("BANDWIDTH=(\\d+)").find(line)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
                val uri = lines.drop(i + 1).firstOrNull { it.isNotBlank() && !it.startsWith("#") }?.trim() ?: return@forEachIndexed
                val abs = base.resolve(uri)?.toString() ?: return@forEachIndexed
                found += V(height, bw, abs)
            }
            // One link per height (the best one), highest first.
            found.groupBy { it.height }.map { (_, l) -> l.maxByOrNull { it.bandwidth }!! }
                .sortedByDescending { it.height }
                .map { v ->
                    master.copy(
                        id = master.id + "_h" + v.height,
                        label = "${v.height}p" + (server?.let { " • $it" } ?: ""),
                        quality = "${v.height}p",
                        url = v.url,
                        format = "HLS"
                    )
                }
        }.getOrDefault(emptyList())
    }
}
