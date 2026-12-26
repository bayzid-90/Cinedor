package com.example.data.remote

import java.net.URI

/**
 * MovieBox answers with a 22-second "please update" clip of its own where a video (or a trailer)
 * should be. It is the same file for every title, kept with its site pictures instead of with the
 * films, and it must never be played, listed or saved as if it were the title.
 */
object ServiceClip {
    /** No film or episode is this short, and none is this small. */
    private const val SHORTEST_SECONDS = 45
    private const val SMALLEST_BYTES = 3_000_000L

    private val link = Regex("https?:[^\"\\s]+")

    /** True when a server's answer holds the notice. */
    fun isIn(answer: String): Boolean = link.findAll(answer).any { isOne(it.value.replace("\\/", "/")) }

    /** [seconds] and [bytes] are what the server says about the file; 0 when it says nothing. */
    fun isOne(url: String, seconds: Int = 0, bytes: Long = 0L): Boolean {
        val u = runCatching { URI(url.trim().substringBefore('?')) }.getOrNull() ?: return false
        val host = u.host?.lowercase() ?: return false
        val siteHost = host == "aoneroom.com" || host.endsWith(".aoneroom.com")
        if (siteHost && u.path.orEmpty().startsWith("/other/")) return true
        // The same kind of clip under another address: far too short to be what was asked for.
        val movieBox = siteHost || host == "hakunaymatata.com" || host.endsWith(".hakunaymatata.com")
        return movieBox && seconds in 1..SHORTEST_SECONDS && (siteHost || bytes in 1..SMALLEST_BYTES)
    }
}
