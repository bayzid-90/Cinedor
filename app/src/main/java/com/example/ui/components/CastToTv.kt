package com.example.ui.components

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.net.wifi.WifiManager
import android.provider.Settings
import com.example.i18n.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import com.example.i18n.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.StreamOption
import com.example.ui.theme.CinetorRed
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceVariant
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.net.URL

/** The player's Cast button flips this; the detail screen shows the sheet. */
object CastState {
    var open by mutableStateOf(false)
}

data class DlnaDevice(val name: String, val controlUrl: String, val serviceType: String)

/** Minimal DLNA/UPnP sender: finds MediaRenderers on the Wi-Fi and tells them to play a URL. */
object DlnaCast {
    private const val AVT = "urn:schemas-upnp-org:service:AVTransport:1"

    suspend fun discover(context: Context): List<DlnaDevice> = withContext(Dispatchers.IO) {
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val lock = wifi?.createMulticastLock("cinedor-ssdp")?.apply { setReferenceCounted(false); runCatching { acquire() } }
        val locations = linkedSetOf<String>()
        try {
            DatagramSocket().use { sock ->
                // With mobile data on too, the search must go out on the Wi-Fi (where the TV is), not mobile data.
                runCatching {
                    val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
                    cm.allNetworks.firstOrNull {
                        cm.getNetworkCapabilities(it)?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) == true
                    }?.bindSocket(sock)
                }
                sock.soTimeout = 1200
                val targets = listOf(
                    "urn:schemas-upnp-org:device:MediaRenderer:1", "urn:schemas-upnp-org:service:AVTransport:1",
                    "urn:schemas-upnp-org:device:MediaRenderer:2", "ssdp:all"
                )
                val group = InetAddress.getByName("239.255.255.250")
                repeat(3) {
                    for (st in targets) {
                        val msg = "M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: \"ssdp:discover\"\r\nMX: 2\r\nST: $st\r\n\r\n"
                        val b = msg.toByteArray()
                        runCatching { sock.send(DatagramPacket(b, b.size, group, 1900)) }
                    }
                }
                val end = System.currentTimeMillis() + 5000
                val buf = ByteArray(4096)
                while (System.currentTimeMillis() < end) {
                    try {
                        val p = DatagramPacket(buf, buf.size)
                        sock.receive(p)
                        val text = String(p.data, 0, p.length)
                        Regex("(?im)^location:\\s*(\\S+)").find(text)?.groupValues?.get(1)?.let { locations += it }
                    } catch (_: SocketTimeoutException) { }
                }
            }
        } catch (_: Exception) {
        } finally {
            runCatching { lock?.release() }
        }
        val out = linkedMapOf<String, DlnaDevice>()
        for (loc in locations) {
            val d = runCatching { describe(loc) }.getOrNull() ?: continue
            out.putIfAbsent(d.controlUrl, d)
        }
        out.values.toList()
    }

    private fun describe(location: String): DlnaDevice? {
        val xml = httpGet(location) ?: return null
        val name = Regex("<friendlyName>(.*?)</friendlyName>", RegexOption.DOT_MATCHES_ALL).find(xml)?.groupValues?.get(1)?.trim()
            ?: "TV"
        // Find the AVTransport service block.
        val svc = Regex("<service>(.*?)</service>", RegexOption.DOT_MATCHES_ALL).findAll(xml)
            .map { it.groupValues[1] }
            .firstOrNull { it.contains("AVTransport", true) } ?: return null
        val ctl = Regex("<controlURL>(.*?)</controlURL>", RegexOption.DOT_MATCHES_ALL).find(svc)?.groupValues?.get(1)?.trim() ?: return null
        val type = Regex("<serviceType>(.*?)</serviceType>").find(svc)?.groupValues?.get(1)?.trim() ?: AVT
        val full = runCatching { URL(URL(location), ctl).toString() }.getOrNull() ?: return null
        return DlnaDevice(name, full, type)
    }

    private fun httpGet(u: String): String? {
        val c = URL(u).openConnection() as HttpURLConnection
        c.connectTimeout = 2500; c.readTimeout = 2500
        return try { c.inputStream.bufferedReader().readText() } catch (_: Exception) { null } finally { c.disconnect() }
    }

    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    private fun soap(d: DlnaDevice, action: String, args: String): Boolean {
        val body = "<?xml version=\"1.0\" encoding=\"utf-8\"?><s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" " +
            "s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\"><s:Body><u:$action xmlns:u=\"${d.serviceType}\">$args</u:$action></s:Body></s:Envelope>"
        val c = URL(d.controlUrl).openConnection() as HttpURLConnection
        return try {
            c.requestMethod = "POST"; c.doOutput = true
            c.connectTimeout = 4000; c.readTimeout = 6000
            c.setRequestProperty("Content-Type", "text/xml; charset=\"utf-8\"")
            c.setRequestProperty("SOAPAction", "\"${d.serviceType}#$action\"")
            c.outputStream.use { it.write(body.toByteArray()) }
            c.responseCode in 200..299
        } catch (_: Exception) { false } finally { c.disconnect() }
    }

    /** The DLNA TV last sent a video, so it can be stopped. */
    var last: DlnaDevice? = null

    suspend fun stop(): Boolean = withContext(Dispatchers.IO) {
        val d = last ?: return@withContext false
        last = null
        soap(d, "Stop", "<InstanceID>0</InstanceID>")
    }

    suspend fun cast(d: DlnaDevice, url: String, title: String): Boolean = withContext(Dispatchers.IO) {
        val mime = if (url.contains(".m3u8", true)) "application/vnd.apple.mpegurl" else "video/mp4"
        val didl = "<DIDL-Lite xmlns=\"urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/\" xmlns:dc=\"http://purl.org/dc/elements/1.1/\" " +
            "xmlns:upnp=\"urn:schemas-upnp-org:metadata-1-0/upnp/\"><item id=\"0\" parentID=\"0\" restricted=\"1\">" +
            "<dc:title>${esc(title)}</dc:title><upnp:class>object.item.videoItem</upnp:class>" +
            "<res protocolInfo=\"http-get:*:$mime:*\">${esc(url)}</res></item></DIDL-Lite>"
        soap(d, "Stop", "<InstanceID>0</InstanceID>")
        last = d
        val set = soap(d, "SetAVTransportURI",
            "<InstanceID>0</InstanceID><CurrentURI>${esc(url)}</CurrentURI><CurrentURIMetaData>${esc(didl)}</CurrentURIMetaData>")
        set && soap(d, "Play", "<InstanceID>0</InstanceID><Speed>1</Speed>")
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CastSheet(
    title: String,
    stream: StreamOption?,
    onDismiss: () -> Unit,
    onCasted: () -> Unit = {},
    streams: List<StreamOption> = emptyList(),
    captions: List<com.example.data.model.CaptionTrack> = emptyList()
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val devices = remember { mutableStateListOf<DlnaDevice>() }
    var scanning by remember { mutableStateOf(false) }
    var scanTick by remember { mutableIntStateOf(0) }
    var sendingTo by remember { mutableStateOf<String?>(null) }
    val castTvs = rememberGoogleCastTvs()

    val cinedorTvs = remember { mutableStateListOf<CinedorTv>() }
    LaunchedEffect(scanTick) {
        scanning = true
        devices.clear()
        cinedorTvs.clear()
        // The Cinedor TV app and DLNA TVs are looked for at the same time.
        kotlinx.coroutines.coroutineScope {
            launch { cinedorTvs.addAll(CinedorTvCast.discover(context)) }
            launch { devices.addAll(DlnaCast.discover(context)) }
        }
        scanning = false
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState, containerColor = ObsidianSurface) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 18.dp).padding(bottom = 18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Cast, null, tint = CinetorRed, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("Cast & Screencast to TV", color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    androidx.compose.material3.Text(title, color = TextMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Box(
                    Modifier.size(38.dp).clip(RoundedCornerShape(19.dp)).background(ObsidianSurfaceVariant)
                        .clickable(enabled = !scanning) { scanTick++ },
                    contentAlignment = Alignment.Center
                ) { Icon(Icons.Rounded.Refresh, "Refresh", tint = TextPrimary, modifier = Modifier.size(20.dp)) }
            }
            // Something is playing on a TV: one tap stops it there.
            var castingOn by remember { mutableStateOf(GoogleCast.activeName(context) ?: DlnaCast.last?.name) }
            castingOn?.let { tvName ->
                Spacer(Modifier.height(14.dp))
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(CinetorRed.copy(alpha = 0.12f))
                        .padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Cast, null, tint = CinetorRed, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Playing on TV", color = TextMuted, fontSize = 11.sp)
                        Text(tvName, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Box(
                        Modifier.clip(RoundedCornerShape(20.dp)).background(CinetorRed)
                            .clickable {
                                GoogleCast.stop(context)
                                scope.launch { DlnaCast.stop() }
                                castingOn = null
                                Toast.makeText(context, "Stopped casting", Toast.LENGTH_SHORT).show()
                            }
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    ) { Text("Stop", color = androidx.compose.ui.graphics.Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
                }
            }
            Spacer(Modifier.height(16.dp))
            Text("Nearby Smart TVs & Receivers", color = TextSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            // Cinedor TV app on the same Wi-Fi: the video plays in the TV app itself.
            cinedorTvs.forEach { tv ->
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 4.dp).glassBubble(RoundedCornerShape(12.dp))
                        .clickable(enabled = sendingTo == null) {
                            val s = stream
                            if (s == null || !CinedorTvCast.canSend(s) && streams.none { CinedorTvCast.canSend(it) }) {
                                Toast.makeText(context, "This video can't be sent to the TV. Pick another quality.", Toast.LENGTH_LONG).show(); return@clickable
                            }
                            val pick = if (CinedorTvCast.canSend(s)) s else streams.first { CinedorTvCast.canSend(it) }
                            sendingTo = "cd:" + tv.host
                            scope.launch {
                                val pos = PipState.position?.invoke() ?: 0L
                                val ok = CinedorTvCast.send(tv, title, pick, streams, captions, pos)
                                sendingTo = null
                                if (ok) {
                                    Toast.makeText(context, "Playing on ${tv.name}", Toast.LENGTH_SHORT).show()
                                    onCasted(); onDismiss()
                                } else Toast.makeText(context, "Couldn't reach ${tv.name}. Keep Cinedor TV open on the TV and try again.", Toast.LENGTH_LONG).show()
                            }
                        }
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Tv, null, tint = CinetorRed, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        androidx.compose.material3.Text(tv.name, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("Cinedor TV app", color = TextMuted, fontSize = 11.sp)
                    }
                    if (sendingTo == "cd:" + tv.host) CircularProgressIndicator(color = CinetorRed, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                }
            }
            // Google Cast TVs (Android TV, Google TV, Chromecast) show up here by themselves.
            castTvs.forEach { r ->
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 4.dp).glassBubble(RoundedCornerShape(12.dp))
                        .clickable(enabled = sendingTo == null) {
                            val url = stream?.url
                            if (url.isNullOrBlank()) {
                                Toast.makeText(context, "No video to cast yet", Toast.LENGTH_SHORT).show(); return@clickable
                            }
                            sendingTo = "gc:" + r.id
                            GoogleCast.cast(context, r, url, title) { ok ->
                                sendingTo = null
                                if (ok) {
                                    Toast.makeText(context, "Playing on ${r.name}", Toast.LENGTH_SHORT).show()
                                    onCasted(); onDismiss()
                                } else Toast.makeText(context, "${r.name} couldn't play this stream. Try another quality or the external app.", Toast.LENGTH_LONG).show()
                            }
                        }
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Cast, null, tint = CinetorRed, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        androidx.compose.material3.Text(r.name, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("Chromecast", color = TextMuted, fontSize = 11.sp)
                    }
                    if (sendingTo == "gc:" + r.id) CircularProgressIndicator(color = CinetorRed, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                }
            }
            when {
                scanning && castTvs.isEmpty() && cinedorTvs.isEmpty() -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(color = CinetorRed, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(10.dp))
                    Text("Searching on this Wi-Fi…", color = TextMuted, fontSize = 13.sp)
                }
                scanning -> {}
                devices.isEmpty() && castTvs.isEmpty() && cinedorTvs.isEmpty() -> Text(
                    "No TV found yet. Open the Cinedor TV app on your TV (phone and TV on the same Wi-Fi), then tap refresh. Other TVs: Chromecast or DLNA / Media sharing must be on.",
                    color = TextMuted, fontSize = 13.sp
                )
                else -> devices.forEach { d ->
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 4.dp).glassBubble(RoundedCornerShape(12.dp))
                            .clickable(enabled = sendingTo == null) {
                                val url = stream?.url
                                if (url.isNullOrBlank()) {
                                    Toast.makeText(context, "No video to cast yet", Toast.LENGTH_SHORT).show(); return@clickable
                                }
                                sendingTo = d.controlUrl
                                scope.launch {
                                    val ok = DlnaCast.cast(d, url, title)
                                    sendingTo = null
                                    if (ok) {
                                        Toast.makeText(context, "Playing on ${d.name}", Toast.LENGTH_SHORT).show()
                                        onCasted(); onDismiss()
                                    } else Toast.makeText(context, "${d.name} couldn't play this stream. Try another quality or the external app.", Toast.LENGTH_LONG).show()
                                }
                            }
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Tv, null, tint = CinetorRed, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(12.dp))
                        androidx.compose.material3.Text(d.name, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (sendingTo == d.controlUrl) CircularProgressIndicator(color = CinetorRed, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
            Text("Screencast & External Players", color = TextSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            CastActionRow(Icons.Rounded.Cast, "Screen Mirroring / Wireless Display", "Opens your phone's Cast / Smart View settings") {
                openCastSettings(context)
            }
            Spacer(Modifier.height(8.dp))
            CastActionRow(Icons.Rounded.OpenInNew, "Cast via External App (VLC / Web Video Caster)", "Sends the stream link to an installed player") {
                val url = stream?.url
                if (url.isNullOrBlank()) Toast.makeText(context, "No video to cast yet", Toast.LENGTH_SHORT).show()
                else openExternal(context, url, title, stream)
            }
        }
    }
}

@Composable
private fun CastActionRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, sub: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().glassBubble(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(icon, null, tint = CinetorRed, modifier = Modifier.size(22.dp))
        Column(Modifier.weight(1f)) {
            androidx.compose.material3.Text(title, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(sub, color = TextMuted, fontSize = 12.sp)
        }
    }
}

private fun openCastSettings(context: Context) {
    val intents = listOf(
        Intent(Settings.ACTION_CAST_SETTINGS),
        Intent("android.settings.WIFI_DISPLAY_SETTINGS"),
        Intent(Settings.ACTION_WIRELESS_SETTINGS)
    )
    for (i in intents) {
        try { context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return } catch (_: Exception) { }
    }
    Toast.makeText(context, "Open Smart View / Cast from your phone's quick settings", Toast.LENGTH_LONG).show()
}

private fun openExternal(context: Context, url: String, title: String, stream: StreamOption?) {
    val i = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(Uri.parse(url), "video/*")
        putExtra("title", title)
        stream?.let { s ->
            val h = com.example.data.remote.StreamHttp.requestHeaders(s)
            if (h.isNotEmpty()) putExtra("headers", h.flatMap { listOf(it.key, it.value) }.toTypedArray())
        }
    }
    try {
        context.startActivity(Intent.createChooser(i, "Cast via…").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, "No external player installed (VLC / Web Video Caster)", Toast.LENGTH_LONG).show()
    }
}
