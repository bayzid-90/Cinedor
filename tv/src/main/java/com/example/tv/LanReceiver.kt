package com.example.tv

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Handler
import android.os.Looper
import com.example.data.model.CaptionTrack
import com.example.data.model.StreamOption
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread

/**
 * "Play on TV" from the Cinedor phone app, on the same Wi-Fi, without Chromecast or DLNA.
 * While Cinedor TV is open it listens on [PORT] and announces itself on the Wi-Fi as
 * [SERVICE_TYPE]; the phone finds it and sends the video (`POST /play`), which then plays here.
 */
object LanReceiver {
    const val SERVICE_TYPE = "_cinedor._tcp."
    const val PORT = 47321
    private const val MAX_BODY = 256_000

    /** A video sent from the phone. */
    data class Cast(val title: String, val streams: List<StreamOption>, val captions: List<CaptionTrack>, val positionMs: Long)

    @Volatile private var server: ServerSocket? = null
    @Volatile private var deviceName: String = "Cinedor TV"
    private var nsd: NsdManager? = null
    private var registration: NsdManager.RegistrationListener? = null
    private val main = Handler(Looper.getMainLooper())

    /** Called on the main thread with each video the phone sends. */
    @Volatile var onCast: ((Cast) -> Unit)? = null

    fun start(context: Context, name: String) {
        if (server != null) return
        deviceName = name
        val ss = runCatching { ServerSocket(PORT) }.recoverCatching { ServerSocket(0) }.getOrNull() ?: return
        server = ss
        thread(isDaemon = true, name = "cinedor-lan") {
            while (!ss.isClosed) {
                val s = runCatching { ss.accept() }.getOrNull() ?: break
                thread(isDaemon = true, name = "cinedor-lan-req") {
                    runCatching { s.use { handle(it) } }
                }
            }
        }
        register(context.applicationContext, name, ss.localPort)
    }

    fun stop() {
        runCatching { registration?.let { nsd?.unregisterService(it) } }
        registration = null
        runCatching { server?.close() }
        server = null
    }

    private fun register(context: Context, name: String, port: Int) {
        val manager = context.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return
        val info = NsdServiceInfo().apply {
            serviceName = name
            serviceType = SERVICE_TYPE
            setPort(port)
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) {}
            override fun onRegistrationFailed(info: NsdServiceInfo, code: Int) {}
            override fun onServiceUnregistered(info: NsdServiceInfo) {}
            override fun onUnregistrationFailed(info: NsdServiceInfo, code: Int) {}
        }
        if (runCatching { manager.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener) }.isSuccess) {
            nsd = manager
            registration = listener
        }
    }

    internal fun handle(sock: Socket) {
        sock.soTimeout = 8000
        val input = BufferedInputStream(sock.getInputStream())
        val head = readHead(input) ?: return
        val lines = head.split("\r\n")
        val parts = lines.first().split(" ")
        val method = parts.getOrElse(0) { "" }
        val path = parts.getOrElse(1) { "" }.substringBefore('?')
        val length = lines.firstOrNull { it.startsWith("content-length:", ignoreCase = true) }
            ?.substringAfter(':')?.trim()?.toIntOrNull() ?: 0
        val (code, reply) = when {
            length > MAX_BODY -> 413 to JSONObject().put("ok", false)
            method == "GET" && path == "/ping" -> 200 to JSONObject().put("app", "cinedor-tv").put("name", deviceName)
            method == "POST" && path == "/play" -> {
                val cast = parse(String(readBody(input, length), Charsets.UTF_8))
                if (cast == null) 400 to JSONObject().put("ok", false)
                else {
                    val handler = onCast
                    if (handler == null) 503 to JSONObject().put("ok", false)
                    else { main.post { handler(cast) }; 200 to JSONObject().put("ok", true) }
                }
            }
            else -> 404 to JSONObject().put("ok", false)
        }
        val body = reply.toString().toByteArray()
        val status = when (code) { 200 -> "OK"; 400 -> "Bad Request"; 404 -> "Not Found"; 413 -> "Too Large"; else -> "Unavailable" }
        val out = sock.getOutputStream()
        out.write(
            ("HTTP/1.1 $code $status\r\nContent-Type: application/json\r\nContent-Length: ${body.size}\r\n" +
                "Connection: close\r\n\r\n").toByteArray()
        )
        out.write(body)
        out.flush()
    }

    private fun readHead(input: InputStream): String? {
        val buf = ByteArrayOutputStream()
        var last4 = 0
        while (buf.size() < 16_384) {
            val b = input.read()
            if (b < 0) return null
            buf.write(b)
            last4 = (last4 shl 8) or b
            if (last4 == 0x0D0A0D0A) return buf.toString(Charsets.UTF_8.name()).trimEnd()
        }
        return null
    }

    private fun readBody(input: InputStream, length: Int): ByteArray {
        val out = ByteArray(length)
        var read = 0
        while (read < length) {
            val n = input.read(out, read, length - read)
            if (n < 0) break
            read += n
        }
        return out.copyOf(read)
    }

    private fun isWeb(url: String) = url.startsWith("https://", true) || url.startsWith("http://", true)

    /** The phone's message: `{title, positionMs, streams:[{label, quality, url, format, audioLanguage, headers{}}], captions:[…]}`. */
    internal fun parse(body: String): Cast? = runCatching {
        val o = JSONObject(body)
        val sa = o.optJSONArray("streams") ?: return null
        val streams = (0 until sa.length()).mapNotNull { i ->
            val s = sa.optJSONObject(i) ?: return@mapNotNull null
            val url = s.optString("url")
            if (!isWeb(url)) return@mapNotNull null
            val h = s.optJSONObject("headers")
            val headers = h?.keys()?.asSequence()?.associateWith { h.optString(it) }.orEmpty()
            StreamOption(
                id = "cast_$i",
                label = s.optString("label"),
                quality = s.optString("quality"),
                url = url,
                format = s.optString("format"),
                audioLanguage = s.optString("audioLanguage"),
                headers = headers
            )
        }
        if (streams.isEmpty()) return null
        val ca = o.optJSONArray("captions")
        val captions = if (ca == null) emptyList() else (0 until ca.length()).mapNotNull { i ->
            val c = ca.optJSONObject(i) ?: return@mapNotNull null
            val url = c.optString("url")
            if (!isWeb(url)) null else CaptionTrack("cast_c$i", c.optString("language"), c.optString("label"), url)
        }
        Cast(o.optString("title").ifBlank { "Cinedor" }, streams, captions, o.optLong("positionMs").coerceAtLeast(0L))
    }.getOrNull()
}
