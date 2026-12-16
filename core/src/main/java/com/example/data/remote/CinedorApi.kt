package com.example.data.remote

import okhttp3.Interceptor
import okhttp3.Response

/**
 * The Cinedor API (the Cloudflare worker with the control panel at /admin).
 *
 * When the Admin panel gives its address and key ("apiUrl", "apiKey" in the app config), the app
 * asks Cinedor 2, Cinedor 3, Cinedor 4 and Cinedor 5 through it (its /raw/... routes give each
 * server's own answer, unchanged). The servers' own addresses stay as backups, so the app keeps
 * working if the API can't be reached. MovieBox and AniList are always asked by the app itself.
 *
 * Also an OkHttp interceptor: requests to the API's address get the key header.
 */
object CinedorApi : Interceptor {
    @Volatile var url: String = ""
        private set
    @Volatile var key: String = ""
        private set
    @Volatile private var host: String = ""

    val on: Boolean get() = url.startsWith("https://") && key.isNotBlank()

    /** From the app config. An empty address turns the API off (the servers are asked directly). */
    fun configure(apiUrl: String, apiKey: String) {
        val u = apiUrl.trim().trimEnd('/')
        url = if (u.startsWith("https://")) u else ""
        key = apiKey.trim()
        host = runCatching { java.net.URI(url).host.orEmpty() }.getOrDefault("")
    }

    /**
     * Address list for a server: the API's route for it first, then the server's own addresses
     * (the config's, else empty = the client's built-in ones follow anyway).
     */
    fun route(server: String, own: String): String =
        if (on) listOf("$url/raw/$server", own.trim()).filter { it.isNotBlank() }.joinToString(",") else own.trim()

    override fun intercept(chain: Interceptor.Chain): Response {
        val req = chain.request()
        val h = host
        if (h.isEmpty() || key.isEmpty() || !req.url.host.equals(h, ignoreCase = true)) return chain.proceed(req)
        return chain.proceed(req.newBuilder().header("X-Api-Key", key).build())
    }
}
