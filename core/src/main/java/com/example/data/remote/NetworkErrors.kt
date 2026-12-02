package com.example.data.remote

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import kotlinx.coroutines.delay
import okhttp3.ConnectionPool
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.Collections
import java.util.WeakHashMap
import javax.net.ssl.SSLException

/**
 * Turns errors into short, friendly messages for viewers. Technical text such as
 * "Unable to resolve host themoviebox.xyz" or "HTTP 502" is never shown in the app.
 */
object NetworkErrors {
    const val NO_INTERNET = "ইন্টারনেট সংযোগ পাওয়া যাচ্ছে না। নেট চালু আছে কিনা দেখে আবার চেষ্টা করুন।"
    const val SLOW = "সার্ভার সাড়া দিতে দেরি করছে। একটু পরে আবার চেষ্টা করুন।"
    const val SERVER = "এই মুহূর্তে লোড করা যাচ্ছে না। একটু পরে আবার চেষ্টা করুন।"

    /** Friendly text for [t]. [fallback] is used for errors that aren't about the network. */
    fun friendly(t: Throwable?, fallback: String = SERVER): String {
        var e: Throwable? = t
        var depth = 0
        while (e != null && depth < 6) {
            when (e) {
                is UnknownHostException, is ConnectException -> return NO_INTERNET
                is SocketTimeoutException -> return SLOW
                is SSLException -> return SERVER
                is CinePulseApiException -> return SERVER
                is IOException -> return SERVER
            }
            e = e.cause
            depth++
        }
        return fallback
    }

    /** True when the phone has a working internet connection right now. */
    fun isOnline(context: Context): Boolean = runCatching {
        if (android.os.Build.VERSION.SDK_INT < 23) return true
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }.getOrDefault(true)

    /** Waits (up to [maxMs]) until the phone is online again, e.g. right after the app is reopened. */
    suspend fun awaitOnline(context: Context, maxMs: Long = 8_000L) {
        var waited = 0L
        while (!isOnline(context) && waited < maxMs) {
            delay(400)
            waited += 400
        }
    }
}

/**
 * Connections kept open for speed go stale while the app is in the background (the phone
 * switches network or sleeps), and the first requests after reopening then fail. All clients
 * register their pool here and the app drops the stale connections when it comes back.
 */
object HttpPools {
    private val pools: MutableSet<ConnectionPool> = Collections.newSetFromMap(WeakHashMap())

    fun register(pool: ConnectionPool): ConnectionPool = pool.also { synchronized(pools) { pools += it } }

    fun evictAll() {
        val list = synchronized(pools) { pools.toList() }
        list.forEach { runCatching { it.evictAll() } }
    }
}
