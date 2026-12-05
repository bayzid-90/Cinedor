package com.example.data.remote

import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * In-app DNS bypass (DNS-over-HTTPS). Some Wi-Fi / ISP networks block or redirect the names of
 * streaming and live-TV servers; asking a public resolver over HTTPS gets the real address.
 * Every app OkHttp client uses this. Modes: Auto (fastest public resolver, then the phone's own),
 * a fixed provider, or System (the phone's normal DNS).
 */
object SmartDns : Dns {
    enum class Mode(val label: String) {
        AUTO("Auto (Smart Bypass)"), CLOUDFLARE("Cloudflare 1.1.1.1"), GOOGLE("Google 8.8.8.8"),
        QUAD9("Quad9 9.9.9.9"), ADGUARD("AdGuard DNS"), SYSTEM("System Default")
    }

    private class Provider(val url: String, val host: String, val ips: List<String>)

    private val providers = mapOf(
        Mode.CLOUDFLARE to Provider("https://cloudflare-dns.com/dns-query", "cloudflare-dns.com", listOf("1.1.1.1", "1.0.0.1")),
        Mode.GOOGLE to Provider("https://dns.google/resolve", "dns.google", listOf("8.8.8.8", "8.8.4.4")),
        Mode.QUAD9 to Provider("https://dns.quad9.net:5053/dns-query", "dns.quad9.net", listOf("9.9.9.9", "149.112.112.112")),
        Mode.ADGUARD to Provider("https://dns.adguard-dns.com/resolve", "dns.adguard-dns.com", listOf("94.140.14.14", "94.140.15.15"))
    )

    @Volatile var mode: Mode = Mode.AUTO
        set(value) { field = value; cache.clear() }

    private class Entry(val ips: List<InetAddress>, val until: Long)
    private val cache = ConcurrentHashMap<String, Entry>()
    /** A resolver that did not answer is skipped for a minute (so a blocked one costs no time). */
    private val deadUntil = ConcurrentHashMap<Mode, Long>()

    /** The resolvers' own names are never looked up: their fixed addresses are used. */
    private val bootstrap = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            val p = providers.values.firstOrNull { it.host == hostname }
            return p?.ips?.map { InetAddress.getByName(it) } ?: Dns.SYSTEM.lookup(hostname)
        }
    }

    private val client by lazy {
        OkHttpClient.Builder()
            .dns(bootstrap)
            .connectTimeout(3, TimeUnit.SECONDS)
            .readTimeout(3, TimeUnit.SECONDS)
            .callTimeout(3, TimeUnit.SECONDS)
            .build()
    }

    private val pool = java.util.concurrent.Executors.newCachedThreadPool { r -> Thread(r, "smart-dns").apply { isDaemon = true } }

    private fun isIp(host: String) = host.matches(Regex("^[0-9.]+$")) || host.contains(':')

    private fun ask(m: Mode, host: String): List<InetAddress>? {
        val p = providers[m] ?: return null
        if ((deadUntil[m] ?: 0L) > System.currentTimeMillis()) return null
        return try {
            val req = Request.Builder().url("${p.url}?name=$host&type=A")
                .header("Accept", "application/dns-json").build()
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return null
                val ans = JSONObject(res.body?.string().orEmpty()).optJSONArray("Answer") ?: return emptyList()
                var ttl = 300
                val ips = (0 until ans.length()).mapNotNull { i ->
                    val o = ans.optJSONObject(i) ?: return@mapNotNull null
                    if (o.optInt("type") != 1) return@mapNotNull null
                    ttl = minOf(ttl, o.optInt("TTL", 300))
                    runCatching { InetAddress.getByName(o.optString("data")) }.getOrNull()
                }.filter { !it.isAnyLocalAddress && !it.isLoopbackAddress }
                if (ips.isNotEmpty()) cache[host] = Entry(ips, System.currentTimeMillis() + ttl.coerceIn(60, 900) * 1000L)
                ips
            }
        } catch (e: Exception) {
            deadUntil[m] = System.currentTimeMillis() + 60_000
            null
        }
    }

    override fun lookup(hostname: String): List<InetAddress> {
        val m = mode
        if (m == Mode.SYSTEM || isIp(hostname) || hostname == "localhost") return Dns.SYSTEM.lookup(hostname)
        cache[hostname]?.let { if (it.until > System.currentTimeMillis()) return it.ips }
        if (m == Mode.AUTO) {
            // Ask three public resolvers at once and take the first real answer (max ~3 s).
            val tasks = listOf(Mode.CLOUDFLARE, Mode.GOOGLE, Mode.QUAD9).map { p ->
                java.util.concurrent.Callable { ask(p, hostname)?.takeIf { it.isNotEmpty() } ?: throw UnknownHostException(hostname) }
            }
            val ips = runCatching { pool.invokeAny(tasks, 3, TimeUnit.SECONDS) }.getOrNull()
            if (!ips.isNullOrEmpty()) return ips
        } else {
            val ips = ask(m, hostname)
            if (!ips.isNullOrEmpty()) return ips
        }
        // Nothing from the public resolvers: the phone's own DNS.
        return try {
            Dns.SYSTEM.lookup(hostname)
        } catch (e: UnknownHostException) {
            throw e
        }
    }
}
