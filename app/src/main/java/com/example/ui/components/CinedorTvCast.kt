package com.example.ui.components

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import com.example.data.model.CaptionTrack
import com.example.data.model.StreamOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL

/** A Cinedor TV app found on the same Wi-Fi. */
data class CinedorTv(val name: String, val host: String, val port: Int)

/**
 * "Play on TV" straight to the Cinedor TV app (no Chromecast or DLNA needed). The TV app, while
 * open, announces itself on the Wi-Fi and listens on [PORT]. The phone finds it two ways at once:
 * the Wi-Fi's own service discovery, and a quick look over the Wi-Fi's addresses (for routers that
 * block discovery). Then it sends the video, which plays on the TV.
 */
object CinedorTvCast {
    private const val SERVICE_TYPE = "_cinedor._tcp."
    private const val PORT = 47321

    suspend fun discover(context: Context): List<CinedorTv> = coroutineScope {
        val viaNsd = async { withTimeoutOrNull(4500) { nsd(context) } ?: emptyList() }
        val viaScan = async { scan(context) }
        (viaNsd.await() + viaScan.await()).distinctBy { it.host }
    }

    /** Service discovery: every Cinedor TV that announces itself within the time. */
    private suspend fun nsd(context: Context): List<CinedorTv> {
        val manager = context.applicationContext.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return emptyList()
        val found = java.util.concurrent.CopyOnWriteArrayList<CinedorTv>()
        val pending = java.util.concurrent.LinkedBlockingQueue<NsdServiceInfo>()
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(type: String) {}
            override fun onDiscoveryStopped(type: String) {}
            override fun onStartDiscoveryFailed(type: String, code: Int) {}
            override fun onStopDiscoveryFailed(type: String, code: Int) {}
            override fun onServiceFound(info: NsdServiceInfo) { pending.offer(info) }
            override fun onServiceLost(info: NsdServiceInfo) {}
        }
        if (runCatching { manager.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener) }.isFailure) return emptyList()
        try {
            // Older Android resolves one service at a time.
            val end = System.currentTimeMillis() + 4000
            while (System.currentTimeMillis() < end) {
                val info = withContext(Dispatchers.IO) { pending.poll(300, java.util.concurrent.TimeUnit.MILLISECONDS) } ?: continue
                resolve(manager, info)?.let { found += it }
            }
        } finally {
            runCatching { manager.stopServiceDiscovery(listener) }
        }
        return found
    }

    @Suppress("DEPRECATION")
    private suspend fun resolve(manager: NsdManager, info: NsdServiceInfo): CinedorTv? =
        withTimeoutOrNull(2500) {
            kotlinx.coroutines.suspendCancellableCoroutine { cont ->
                val ok = runCatching {
                    manager.resolveService(info, object : NsdManager.ResolveListener {
                        override fun onResolveFailed(i: NsdServiceInfo, code: Int) { if (cont.isActive) cont.resumeWith(Result.success(null)) }
                        override fun onServiceResolved(i: NsdServiceInfo) {
                            val host = i.host?.hostAddress
                            val tv = if (host == null) null else CinedorTv(i.serviceName ?: "Cinedor TV", host, i.port)
                            if (cont.isActive) cont.resumeWith(Result.success(tv))
                        }
                    })
                }.isSuccess
                if (!ok && cont.isActive) cont.resumeWith(Result.success(null))
            }
        }

    /** The phone's own address on the Wi-Fi (e.g. 192.168.0.23), or null when not on Wi-Fi. */
    private fun wifiAddress(context: Context): Inet4Address? = runCatching {
        val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val net = cm.allNetworks.firstOrNull { cm.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true }
            ?: return null
        cm.getLinkProperties(net)?.linkAddresses?.map { it.address }?.filterIsInstance<Inet4Address>()?.firstOrNull { it.isSiteLocalAddress }
    }.getOrNull()

    /** Looks at every address of the Wi-Fi (x.x.x.1 – x.x.x.254) for a Cinedor TV answering on [PORT]. */
    private suspend fun scan(context: Context): List<CinedorTv> = withContext(Dispatchers.IO) {
        val me = wifiAddress(context) ?: return@withContext emptyList()
        val b = me.address
        val prefix = "${b[0].toInt() and 255}.${b[1].toInt() and 255}.${b[2].toInt() and 255}."
        val mine = b[3].toInt() and 255
        val gate = Semaphore(48)
        (1..254).filter { it != mine }.map { n ->
            async {
                gate.withPermit {
                    val host = prefix + n
                    val open = runCatching { Socket().use { it.connect(InetSocketAddress(host, PORT), 350); true } }.getOrDefault(false)
                    if (open) ping(host, PORT) else null
                }
            }
        }.awaitAll().filterNotNull()
    }

    private fun ping(host: String, port: Int): CinedorTv? = runCatching {
        val c = URL("http://$host:$port/ping").openConnection() as HttpURLConnection
        c.connectTimeout = 1500; c.readTimeout = 1500
        try {
            val o = JSONObject(c.inputStream.bufferedReader().readText())
            if (o.optString("app") != "cinedor-tv") null else CinedorTv(o.optString("name").ifBlank { "Cinedor TV" }, host, port)
        } finally { c.disconnect() }
    }.getOrNull()

    /**
     * Sends [stream] (and the other links in the same language, used if it fails) to the TV.
     * Web-page players and Server 4 files are left out: the TV can't play those.
     */
    suspend fun send(
        tv: CinedorTv,
        title: String,
        stream: StreamOption,
        streams: List<StreamOption>,
        captions: List<CaptionTrack>,
        positionMs: Long
    ): Boolean = withContext(Dispatchers.IO) {
        fun playable(s: StreamOption) = s.url.startsWith("http", true) && !isServer4File(s) &&
            !s.format.equals(com.example.data.remote.Server3Client.FORMAT_WEB, true) &&
            !s.format.equals(com.example.data.remote.Server4Client.FORMAT_PAGE, true) && !s.format.equals("EMBED", true)
        val list = (listOf(stream) + streams.filter { it.audioLanguage.equals(stream.audioLanguage, true) })
            .filter(::playable).distinctBy { it.url }
        if (list.isEmpty()) return@withContext false
        val body = JSONObject()
            .put("title", title)
            .put("positionMs", positionMs)
            .put("streams", JSONArray().apply {
                list.forEach { s ->
                    put(JSONObject().put("label", s.label).put("quality", s.quality).put("url", s.url).put("format", s.format)
                        .put("audioLanguage", s.audioLanguage).put("headers", JSONObject(s.headers)))
                }
            })
            .put("captions", JSONArray().apply {
                captions.filter { it.url.startsWith("http", true) }.forEach { c ->
                    put(JSONObject().put("label", c.label).put("language", c.language).put("url", c.url))
                }
            })
            .toString().toByteArray()
        repeat(2) { attempt ->
            val ok = runCatching {
                val c = URL("http://${tv.host}:${tv.port}/play").openConnection() as HttpURLConnection
                try {
                    c.requestMethod = "POST"; c.doOutput = true
                    c.connectTimeout = 3000; c.readTimeout = 5000
                    c.setRequestProperty("Content-Type", "application/json")
                    c.setFixedLengthStreamingMode(body.size)
                    c.outputStream.use { it.write(body) }
                    c.responseCode == 200
                } finally { c.disconnect() }
            }.getOrDefault(false)
            if (ok) return@withContext true
            if (attempt == 0) delay(600)
        }
        false
    }

    /** True when there is something the TV can play in [streams]. */
    fun canSend(stream: StreamOption?): Boolean =
        stream != null && stream.url.startsWith("http", true) && !isServer4File(stream) &&
            !stream.format.equals(com.example.data.remote.Server3Client.FORMAT_WEB, true) &&
            !stream.format.equals(com.example.data.remote.Server4Client.FORMAT_PAGE, true)
}
