package com.example.data.remote

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import java.io.IOException
import java.net.InetAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Wi-Fi + mobile data together. Some streams (live TV, CDNs) only work on one of the two networks:
 * a Wi-Fi ISP may block a server that mobile data reaches, or the other way round. This keeps BOTH
 * networks alive and, when a request fails on the phone's normal network, tries the same request
 * over the other one. Hosts that needed the other network are remembered for a few minutes, so the
 * next requests go straight there.
 */
object MultiNet : Interceptor {
    @Volatile private var cm: ConnectivityManager? = null
    @Volatile private var wifi: Network? = null
    @Volatile private var cellular: Network? = null
    @Volatile private var started = false

    /** Host → time until which the other network is tried first. */
    private val preferOther = ConcurrentHashMap<String, Long>()
    private val fallbackClients = ConcurrentHashMap<Network, OkHttpClient>()

    fun start(context: Context) {
        if (started) return
        started = true
        val manager = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        cm = manager
        runCatching {
            // Asking for each transport keeps it up, even while the other one is the default.
            fun watch(transport: Int, set: (Network?) -> Unit) {
                val req = NetworkRequest.Builder()
                    .addTransportType(transport)
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .build()
                manager.requestNetwork(req, object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) { set(network) }
                    override fun onLost(network: Network) { set(null); fallbackClients.remove(network) }
                })
            }
            watch(NetworkCapabilities.TRANSPORT_WIFI) { wifi = it }
            watch(NetworkCapabilities.TRANSPORT_CELLULAR) { cellular = it }
        }
    }

    private fun activeIsWifi(): Boolean? {
        val m = cm ?: return null
        val caps = m.getNetworkCapabilities(m.activeNetwork ?: return null) ?: return null
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> true
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> false
            else -> null
        }
    }

    /** True while the phone is on mobile data (false also when that can't be told). */
    fun onMobile(): Boolean = pretend ?: runCatching { activeIsWifi() == false }.getOrDefault(false)
    /** For tests. */
    @Volatile var pretend: Boolean? = null

    /** The network that is NOT the default one (mobile data when on Wi-Fi, and the reverse). */
    private fun otherNetwork(): Network? = when (activeIsWifi()) {
        true -> cellular
        false -> wifi
        null -> null
    }

    private fun clientFor(base: Interceptor.Chain, network: Network): OkHttpClient =
        fallbackClients.getOrPut(network) {
            OkHttpClient.Builder()
                .socketFactory(network.socketFactory)
                .dns(object : okhttp3.Dns {
                    override fun lookup(hostname: String): List<InetAddress> =
                        runCatching { network.getAllByName(hostname).toList() }.getOrElse { SmartDns.lookup(hostname) }
                })
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .followRedirects(true)
                .followSslRedirects(true)
                .build()
        }

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val other = otherNetwork() ?: return chain.proceed(request)
        val host = request.url.host
        val now = System.currentTimeMillis()
        val goOtherFirst = (preferOther[host] ?: 0L) > now
        if (goOtherFirst) {
            try {
                return clientFor(chain, other).newCall(request).execute()
            } catch (_: IOException) {
                preferOther.remove(host) // the other network failed too: go back to the normal one
            }
            return chain.proceed(request)
        }
        return try {
            // A blocked network should fail fast, so the other one gets its turn.
            chain.withConnectTimeout(6, TimeUnit.SECONDS).proceed(request)
        } catch (e: IOException) {
            if (chain.call().isCanceled()) throw e
            val r = try {
                clientFor(chain, other).newCall(request).execute()
            } catch (_: IOException) {
                throw e
            }
            preferOther[host] = now + 10 * 60_000L
            r
        }
    }
}
