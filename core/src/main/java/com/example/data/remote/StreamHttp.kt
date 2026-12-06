package com.example.data.remote

import com.example.data.model.StreamOption
import okhttp3.CipherSuite
import okhttp3.ConnectionPool
import okhttp3.ConnectionSpec
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.TlsVersion
import java.util.concurrent.TimeUnit

/**
 * Network setup for playing a [StreamOption]: the same Chrome-like headers, TLS and CDN DNS the
 * phone player uses, packaged so the Android TV player can reuse it.
 */
object StreamHttp {

    private val chromeTls12Spec: ConnectionSpec by lazy {
        ConnectionSpec.Builder(ConnectionSpec.MODERN_TLS)
            .tlsVersions(TlsVersion.TLS_1_2)
            .cipherSuites(
                CipherSuite.TLS_ECDHE_ECDSA_WITH_AES_128_GCM_SHA256,
                CipherSuite.TLS_ECDHE_RSA_WITH_AES_128_GCM_SHA256,
                CipherSuite.TLS_ECDHE_ECDSA_WITH_AES_256_GCM_SHA384,
                CipherSuite.TLS_ECDHE_RSA_WITH_AES_256_GCM_SHA384,
                CipherSuite.TLS_ECDHE_ECDSA_WITH_CHACHA20_POLY1305_SHA256,
                CipherSuite.TLS_ECDHE_RSA_WITH_CHACHA20_POLY1305_SHA256
            )
            .build()
    }

    /** Chrome <video> behaviour on the media CDNs: Range from byte 0, identity encoding, no Origin. */
    private val chromeVideoInterceptor = Interceptor { chain ->
        val original = chain.request()
        val host = original.url.host.lowercase()
        val builder = original.newBuilder()
        if (isMediaCdnHost(host)) {
            if (original.header("Range") == null) builder.header("Range", "bytes=0-")
            builder.header("Accept-Encoding", "identity;q=1, *;q=0")
            builder.removeHeader("Origin")
        }
        chain.proceed(builder.build())
    }

    /** OkHttp client for video: Chrome TLS 1.2 + HTTP/1.1 + the CDN DNS fallback. */
    val client: OkHttpClient by lazy {
        OkHttpClient.Builder().dns(com.example.data.remote.SmartDns).addInterceptor(com.example.data.remote.MultiNet)
            .connectionPool(HttpPools.register(ConnectionPool(8, 5, TimeUnit.MINUTES)))
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .protocols(listOf(Protocol.HTTP_1_1))
            .connectionSpecs(listOf(chromeTls12Spec, ConnectionSpec.MODERN_TLS, ConnectionSpec.CLEARTEXT))
            .dns(MovieBoxDirectClient.TENGINE_CDN_DNS)
            .addNetworkInterceptor(chromeVideoInterceptor)
            .build()
    }

    fun isMediaCdnHost(hostOrUrl: String): Boolean =
        hostOrUrl.contains("hakunaymatata.com", ignoreCase = true) ||
            hostOrUrl.contains("aoneroom.com", ignoreCase = true)

    fun userAgent(stream: StreamOption): String =
        stream.headers["User-Agent"]?.takeIf { it.isNotBlank() } ?: MovieBoxDirectClient.CHROME_USER_AGENT

    /** Request headers (without User-Agent) to send with every request of this stream. */
    fun requestHeaders(stream: StreamOption): Map<String, String> {
        val isCdn = isMediaCdnHost(stream.url)
        val blocked = listOf("fmoviesunblocked", "aoneroom.com", "moviebox.ph")
        val explicitReferer = stream.headers["Referer"]?.takeIf { ref ->
            ref.isNotBlank() && !(isCdn && blocked.any { ref.contains(it, ignoreCase = true) })
        }
        val referer = if (isCdn) explicitReferer ?: MovieBoxDirectClient.DEFAULT_REFERER else explicitReferer
        return LinkedHashMap<String, String>().apply {
            if (isCdn) putAll(MovieBoxDirectClient.CHROME_VIDEO_HEADERS)
            if (!referer.isNullOrBlank()) put("Referer", referer)
            stream.headers.forEach { (k, v) ->
                val skip = k.equals("User-Agent", true) || k.equals("Referer", true) ||
                    (isCdn && k.equals("Origin", true)) || v.isBlank()
                if (!skip) put(k, v)
            }
        }
    }
}
