package com.example.ui.components

import android.os.Build
import androidx.compose.ui.draw.clipToBounds
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.SubtitleView
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import android.annotation.SuppressLint
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.LayoutInflater
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.automirrored.rounded.ArrowBackIos
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import com.example.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.R
import com.example.data.model.CaptionTrack
import com.example.data.model.StreamOption
import com.example.data.remote.MovieBoxDirectClient
import com.example.ui.theme.CinedorGradientColors
import com.example.ui.theme.CrimsonPrimary
import com.example.ui.theme.MediaBackground as ObsidianBackground
import com.example.ui.theme.MediaTextPrimary as TextPrimary
import com.example.ui.theme.MediaTextSecondary as TextSecondary
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import okhttp3.CipherSuite
import okhttp3.ConnectionPool
import okhttp3.ConnectionSpec
import okhttp3.Dns
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.TlsVersion
import org.json.JSONObject
import java.util.concurrent.TimeUnit

private const val PLAYER_TAG = "CinePulsePlayer"

/**
 * Chrome-like TLS 1.2 cipher suite specification that avoids Android Conscrypt's default
 * TLS 1.3 + OkHttp JA3/HTTP2 fingerprint rejected with HTTP 426 on EdgeNext (enacdn.net) POPs.
 */
internal val chromeTls12Spec: ConnectionSpec by lazy {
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

@Volatile
internal var lastCdnErrorDiagnostic: String = ""

/**
 * Matches real Chrome <video> GET behavior on media CDNs:
 * - Always sends Range: bytes=0- when missing (ExoPlayer omits Range at position=0)
 * - Uses Chrome's Accept-Encoding: identity;q=1, *;q=0 instead of bare identity
 * - Strips unsolicited Origin header on video CDNs
 * - Captures exact CDN Server/Upgrade/Via headers on 4xx/5xx responses for clear diagnostics
 */
private val chromeVideoNetworkInterceptor = Interceptor { chain ->
    val original = chain.request()
    val host = original.url.host.lowercase()
    val isMediaCdn = host.contains("hakunaymatata.com") || host.contains("aoneroom.com")
    val builder = original.newBuilder()
    if (isMediaCdn) {
        if (original.header("Range") == null) {
            builder.header("Range", "bytes=0-")
        }
        builder.header("Accept-Encoding", "identity;q=1, *;q=0")
        builder.removeHeader("Origin")
    }
    val response = chain.proceed(builder.build())
    if (response.code >= 400) {
        val srv = response.header("Server").orEmpty().ifBlank { "unknown" }
        val upg = response.header("Upgrade").orEmpty()
        val via = response.header("Via").orEmpty()
        val snippet = runCatching {
            response.peekBody(256).string().replace(Regex("<[^>]+>"), " ").replace(Regex("\\s+"), " ").trim().take(90)
        }.getOrDefault("")
        val diag = buildString {
            append("HTTP ${response.code} ($host • Server: $srv")
            if (upg.isNotBlank()) append(" • Upgrade: $upg")
            if (via.isNotBlank()) append(" • Via: $via")
            append(")")
            if (snippet.isNotBlank()) append(" — $snippet")
        }
        lastCdnErrorDiagnostic = diag
        Log.w(PLAYER_TAG, "CDN error diagnostic: $diag")
    }
    response
}

private fun buildMediaOkHttpClient(
    dns: Dns,
    protocols: List<Protocol>,
    useChromeTls12: Boolean
): OkHttpClient {
    return OkHttpClient.Builder().dns(com.example.data.remote.SmartDns).addInterceptor(com.example.data.remote.MultiNet)
        .connectionPool(com.example.data.remote.HttpPools.register(ConnectionPool(8, 5, TimeUnit.MINUTES)))
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .retryOnConnectionFailure(true)
        .protocols(protocols)
        .apply {
            if (useChromeTls12) {
                connectionSpecs(listOf(chromeTls12Spec, ConnectionSpec.MODERN_TLS, ConnectionSpec.CLEARTEXT))
            }
        }
        .dns(dns)
        .addNetworkInterceptor(chromeVideoNetworkInterceptor)
        .build()
}

// Primary streaming OkHttp client: Chrome TLS 1.2 + HTTP/1.1 + Chrome <video> Range interceptor
internal val sharedMediaOkHttpClient: OkHttpClient by lazy {
    buildMediaOkHttpClient(
        dns = MovieBoxDirectClient.TENGINE_CDN_DNS,
        protocols = listOf(Protocol.HTTP_1_1),
        useChromeTls12 = true
    )
}

// Global EdgeNext POP failover OkHttp client (SG / US / BD / JP POPs with Chrome TLS 1.2 + HTTP/1.1)
internal val edgePopMediaOkHttpClient: OkHttpClient by lazy {
    buildMediaOkHttpClient(
        dns = MovieBoxDirectClient.EDGE_POP_FALLBACK_DNS,
        protocols = listOf(Protocol.HTTP_1_1),
        useChromeTls12 = true
    )
}

// HTTP/2 fallback OkHttp client for servers that prefer H2
internal val h2MediaOkHttpClient: OkHttpClient by lazy {
    buildMediaOkHttpClient(
        dns = MovieBoxDirectClient.TENGINE_CDN_DNS,
        protocols = listOf(Protocol.HTTP_2, Protocol.HTTP_1_1),
        useChromeTls12 = true
    )
}

private enum class TransportEngine {
    OKHTTP_CHROME_H1,
    NATIVE_HTTP_URL_CONN,
    OKHTTP_EDGE_POP_H1,
    OKHTTP_H2,
    CHROMIUM_WEBVIEW
}

private data class PlaybackProfile(
    val name: String,
    val url: String,
    val referer: String?,
    val userAgent: String,
    val engine: TransportEngine
)

private fun isBlockedCdnReferer(ref: String?): Boolean {
    if (ref.isNullOrBlank()) return false
    return ref.contains("fmoviesunblocked", ignoreCase = true) ||
        ref.contains("aoneroom.com", ignoreCase = true) ||
        ref.contains("moviebox.ph", ignoreCase = true)
}

private fun buildPlaybackProfiles(stream: StreamOption): List<PlaybackProfile> {
    val ua = stream.headers["User-Agent"] ?: MovieBoxDirectClient.CHROME_USER_AGENT
    val isHakunaCdn = stream.url.contains(".hakunaymatata.com", ignoreCase = true) ||
        stream.url.contains(".aoneroom.com", ignoreCase = true)
    val explicitReferer = stream.headers["Referer"]?.let { ref ->
        if (isHakunaCdn && isBlockedCdnReferer(ref)) null else ref
    }
    // Only inject MovieBox's movie-box.co Referer on MovieBox/Hakuna CDNs — NEVER corrupt MovieLinkBD streams!
    val primaryRef = if (isHakunaCdn) {
        explicitReferer ?: MovieBoxDirectClient.DEFAULT_REFERER
    } else {
        explicitReferer
    }
    val secondaryRef = if (isHakunaCdn) {
        MovieBoxDirectClient.WHITELISTED_STREAM_REFERERS
            .firstOrNull { !it.equals(primaryRef, ignoreCase = true) }
            ?: "https://movie-box.co/"
    } else {
        explicitReferer
    }
    val isProgressiveMp4 = !stream.url.contains(".m3u8", ignoreCase = true) &&
        !stream.url.contains(".mpd", ignoreCase = true)

    return buildList {
        // 1. Chrome TLS 1.2 + HTTP/1.1 + Range: bytes=0- via OkHttp (fastest & avoids Conscrypt TLS 1.3 426)
        add(
            PlaybackProfile(
                name = "Chrome-H1",
                url = stream.url,
                referer = primaryRef,
                userAgent = ua,
                engine = TransportEngine.OKHTTP_CHROME_H1
            )
        )
        // 2. Android native HttpsURLConnection (DefaultHttpDataSource — separate TLS stack)
        add(
            PlaybackProfile(
                name = "Native-HTTP",
                url = stream.url,
                referer = secondaryRef,
                userAgent = ua,
                engine = TransportEngine.NATIVE_HTTP_URL_CONN
            )
        )
        // 3. Global EdgeNext POP failover (SG/US/BD/JP POPs) for hakunaymatata.com streams
        if (isHakunaCdn) {
            add(
                PlaybackProfile(
                    name = "Global-CDN",
                    url = stream.url,
                    referer = primaryRef,
                    userAgent = ua,
                    engine = TransportEngine.OKHTTP_EDGE_POP_H1
                )
            )
        }
        // 4. HTTP/2 fallback
        add(
            PlaybackProfile(
                name = "Direct-H2",
                url = stream.url,
                referer = if (isHakunaCdn) "https://123movienow.cc/" else primaryRef,
                userAgent = ua,
                engine = TransportEngine.OKHTTP_H2
            )
        )
        // 5. Real Chromium Blink HTML5 <video> fallback (genuine Chrome TLS/JA3/HTTP2 + Referer)
        if (isProgressiveMp4) {
            add(
                PlaybackProfile(
                    name = "Chromium-Player",
                    url = stream.url,
                    referer = primaryRef,
                    userAgent = ua,
                    engine = TransportEngine.CHROMIUM_WEBVIEW
                )
            )
        }
    }
}

/**
 * Prevents ExoPlayer from stalling on HTTP 426/428/429/401/403/404/410 CDN rejections,
 * handing control immediately to our multi-transport failover.
 */
@OptIn(UnstableApi::class)
class CinedorLoadErrorHandlingPolicy : DefaultLoadErrorHandlingPolicy(2) {
    override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
        val httpCode = findHttpStatusCode(loadErrorInfo.exception)
        if (httpCode in setOf(426, 428, 429, 403, 401, 404, 410)) {
            return C.TIME_UNSET
        }
        return super.getRetryDelayMsFor(loadErrorInfo)
    }
}

@OptIn(UnstableApi::class)
internal fun findHttpStatusCode(throwable: Throwable?): Int? {
    var cause: Throwable? = throwable
    while (cause != null) {
        if (cause is HttpDataSource.InvalidResponseCodeException) {
            return cause.responseCode
        }
        cause = cause.cause
    }
    return null
}

@OptIn(UnstableApi::class)
private fun findFailedRequestUrl(throwable: Throwable?): String? {
    var cause: Throwable? = throwable
    while (cause != null) {
        if (cause is HttpDataSource.HttpDataSourceException) {
            return cause.dataSpec.uri.toString()
        }
        cause = cause.cause
    }
    return null
}

private fun describePlaybackError(error: PlaybackException): Triple<String, String, Int?> {
    val httpCode = findHttpStatusCode(error)
    return when (httpCode) {
        // Viewers only see plain words; the technical details stay in the log.
        429, 428, 426, 403, 401 -> Triple(
            "এই লিংকটা এখন চলছে না",
            "Refresh চাপুন বা নিচ থেকে অন্য সার্ভার / কোয়ালিটি বেছে নিন।",
            httpCode
        )
        else -> {
            val offline = com.example.data.remote.NetworkErrors.friendly(error.cause ?: error, "") ==
                com.example.data.remote.NetworkErrors.NO_INTERNET
            val title = if (offline) "ইন্টারনেট সংযোগ নেই" else "ভিডিওটা চালানো যাচ্ছে না"
            val subtitle = if (offline) "নেট চালু করে Refresh চাপুন।"
            else "Refresh চাপুন বা নিচ থেকে অন্য সার্ভার / কোয়ালিটি বেছে নিন।"
            Triple(title, subtitle, httpCode)
        }
    }
}

/** How long the wheel may turn before something lighter is tried. */
private const val WAIT_MS = 12_000L
private const val AUTO_WAIT_MS = 4_000L

/** Counts the bytes a video has brought. */
@OptIn(UnstableApi::class)
internal class ByteCount : androidx.media3.datasource.TransferListener {
    @Volatile var total = 0L
        private set
    override fun onTransferInitializing(source: DataSource, dataSpec: androidx.media3.datasource.DataSpec, isNetwork: Boolean) = Unit
    override fun onTransferStart(source: DataSource, dataSpec: androidx.media3.datasource.DataSpec, isNetwork: Boolean) = Unit
    @Synchronized override fun onBytesTransferred(source: DataSource, dataSpec: androidx.media3.datasource.DataSpec, isNetwork: Boolean, bytesTransferred: Int) { total += bytesTransferred }
    override fun onTransferEnd(source: DataSource, dataSpec: androidx.media3.datasource.DataSpec, isNetwork: Boolean) = Unit
}

/** A Server 4 file link (download only: see [CinePulseVideoPlayer]). */
internal fun isServer4File(s: StreamOption): Boolean =
    QualityLadder.serverOf(s) == 4 && !s.format.equals(com.example.data.remote.Server4Client.FORMAT_PAGE, true)

@OptIn(UnstableApi::class)
@Composable
fun CinePulseVideoPlayer(
    title: String,
    stream: StreamOption,
    streams: List<StreamOption>,
    caption: CaptionTrack?,
    captions: List<CaptionTrack>,
    initialPositionMs: Long,
    isFullscreen: Boolean,
    onBack: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onSelectStream: (StreamOption) -> Unit,
    onSelectCaption: (CaptionTrack?) -> Unit,
    onProgressUpdate: (positionMs: Long, durationMs: Long) -> Unit,
    onStreamExhausted: (StreamOption, Int?) -> Boolean = { _, _ -> false },
    onRefreshStream: () -> Unit = {},
    /** "S1 E3" when the title has a next episode; it starts by itself when this one ends. */
    nextEpisodeLabel: String? = null,
    onNextEpisode: (() -> Unit)? = null,
    /** "S1 E5" from the tap until that episode runs: Next is locked and the wheel names it. */
    episodeComing: String? = null,
    /** Its links aren't here yet: the last episode stands still. */
    oldVideoStops: Boolean = false,
    onEpisodeStarted: () -> Unit = {},
    /** Other dubs of this title kept as their own videos ("Hindi", "Tamil"), for the Audio menu. */
    dubLanguages: List<String> = emptyList(),
    currentDub: String = "Original",
    onPickDub: (String) -> Unit = {},
    /** Only the picture: no buttons, cards or countdown (Kids draws its own round it). */
    bare: Boolean = false,
    /** Languages ("bn", "hi") to start a file with several sounds in, best first; empty = the film's own sound. */
    soundFirst: List<String> = emptyList(),
    modifier: Modifier = Modifier
) {
    // Server 4's 18+ posts give only the site's download page: nothing to play, only to save.
    if (stream.format.equals(com.example.data.remote.Server4Client.FORMAT_PAGE, ignoreCase = true)) {
        DownloadOnlyPlayer(title, stream, isFullscreen, onBack, onToggleFullscreen, modifier)
        return
    }
    // Server 4's files can't be streamed (the video's index sits at the end of the file and the host
    // doesn't allow reading from the middle): they are only for downloading. Another link in the same
    // language plays instead; with none, the player offers the download.
    if (isServer4File(stream)) {
        val same = streams.firstOrNull { !isServer4File(it) && it.audioLanguage.equals(stream.audioLanguage, true) &&
            !it.format.equals(com.example.data.remote.Server4Client.FORMAT_PAGE, true) }
        if (same != null) {
            LaunchedEffect(stream.url) { onSelectStream(same) }
        } else {
            DownloadOnlyPlayer(
                title, stream, isFullscreen, onBack, onToggleFullscreen, modifier,
                others = streams.filter { !isServer4File(it) && !it.format.equals(com.example.data.remote.Server4Client.FORMAT_PAGE, true) },
                onSelectStream = onSelectStream
            )
        }
        return
    }
    @Suppress("NAME_SHADOWING")
    val streams = streams.filterNot { isServer4File(it) }
    // Server 3 links are the site's player page: they play in a web view (first seconds silent).
    if (stream.format.equals(com.example.data.remote.Server3Client.FORMAT_WEB, ignoreCase = true)) {
        WebPagePlayer(
            title = title,
            stream = stream,
            streams = streams,
            initialPositionMs = initialPositionMs,
            isFullscreen = isFullscreen,
            onBack = onBack,
            onToggleFullscreen = onToggleFullscreen,
            onSelectStream = onSelectStream,
            onProgressUpdate = onProgressUpdate,
            nextEpisodeLabel = nextEpisodeLabel,
            onNextEpisode = onNextEpisode,
            episodeComing = episodeComing,
            oldVideoStops = oldVideoStops,
            onEpisodeStarted = onEpisodeStarted,
            modifier = modifier,
            onStreamExhausted = onStreamExhausted,
            dubLanguages = dubLanguages,
            currentDub = currentDub,
            onPickDub = onPickDub
        )
        return
    }
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestOnNextEpisode by rememberUpdatedState(onNextEpisode)
    val latestOnStreamExhausted by rememberUpdatedState(onStreamExhausted)
    val latestOnRefreshStream by rememberUpdatedState(onRefreshStream)
    val latestOnProgressUpdate by rememberUpdatedState(onProgressUpdate)

    val profiles = remember(stream.url, stream.headers) {
        val all = buildPlaybackProfiles(stream)
        // The web player brings the browser's own buttons along.
        if (bare) all.filter { it.engine != TransportEngine.CHROMIUM_WEBVIEW }.ifEmpty { all } else all
    }

    var profileIndex by remember(stream.url) { mutableIntStateOf(0) }
    var captionBypassed by remember(stream.url, caption?.url) { mutableStateOf(false) }
    var retryNonce by remember(stream.url) { mutableIntStateOf(0) }
    // [0] = when the app went to the background, [1] = how long it was away, [2] = quiet reloads used, [3] = when it came back.
    val awayInfo = remember(stream.url) { longArrayOf(0L, 0L, 0L, 0L) }
    // An error while the app was minimized (the phone cuts the app's internet then) is not shown:
    // the video quietly reloads from the same spot when the app is opened again.
    var reloadOnReturn by remember(stream.url) { mutableStateOf(false) }
    var videoEnded by remember(stream.url) { mutableStateOf(false) }
    // True once the picture is actually moving (set by the player, not the "loading" state).
    var videoReallyPlaying by remember(title) { mutableStateOf(false) }
    val playerScope = rememberCoroutineScope()
    var isBuffering by remember(stream.url, profileIndex, captionBypassed, retryNonce) { mutableStateOf(true) }
    var isPlaying by remember(stream.url, profileIndex, retryNonce) { mutableStateOf(true) }
    var currentPositionMs by remember(stream.url) { mutableLongStateOf(initialPositionMs.coerceAtLeast(0L)) }
    var bufferedPositionMs by remember(stream.url) { mutableLongStateOf(0L) }
    var durationMs by remember(stream.url) { mutableLongStateOf(0L) }
    var playbackError by remember(stream.url, profileIndex, captionBypassed, retryNonce) {
        mutableStateOf<Triple<String, String, Int?>?>(null)
    }
    var playbackSpeed by remember { mutableFloatStateOf(1.0f) }
    var resizeOption by remember { mutableStateOf(VideoResizeOption.FIT) }
    var pinchScale by remember { mutableFloatStateOf(1f) }
    var pinchAcc by remember { mutableFloatStateOf(1f) }
    // Entering or leaving fullscreen always starts with the whole picture visible (no zoom/crop left over).
    LaunchedEffect(isFullscreen) {
        resizeOption = VideoResizeOption.FIT
        pinchScale = 1f
    }
    var audioTrackOptions by remember { mutableStateOf<List<PlayerTrackOption>>(emptyList()) }
    var textTrackOptions by remember { mutableStateOf<List<PlayerTrackOption>>(emptyList()) }
    var videoTrackOptions by remember { mutableStateOf<List<PlayerTrackOption>>(emptyList()) }
    // Another link starts on Auto again.
    var videoAuto by remember(stream.url) { mutableStateOf(true) }
    /** Changes by itself while Auto follows the internet. */
    var playingHeight by remember(stream.url) { mutableIntStateOf(0) }
    // title carries the episode ("… • S1 E3"): a new episode never inherits the last one's position.
    var preservedPositionMs by remember(initialPositionMs, title) { mutableLongStateOf(initialPositionMs) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var playerViewRef by remember { mutableStateOf<PlayerView?>(null) }
    // Subtitles live in their own view over the screen, not inside the video frame:
    // when the video is zoomed or cropped the frame runs past the screen edge and took the text with it.
    var subtitleViewRef by remember { mutableStateOf<SubtitleView?>(null) }

    val speeds = remember { listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f) }
    val activeProfile = profiles[profileIndex.coerceIn(0, profiles.lastIndex)]
    val isWebViewMode = activeProfile.engine == TransportEngine.CHROMIUM_WEBVIEW
    val effectiveCaption = if (captionBypassed) null else caption

    /** Counts what arrives, to tell a slow internet from a link that gives nothing. */
    val arrived = remember { ByteCount() }
    val exoPlayer = remember(stream.url, effectiveCaption?.url, profileIndex, retryNonce, isWebViewMode) {
        if (isWebViewMode) {
            null
        } else {
            val isHakunaUrl = activeProfile.url.contains(".hakunaymatata.com", ignoreCase = true) ||
                activeProfile.url.contains(".aoneroom.com", ignoreCase = true)
            val requestHeaders = LinkedHashMap<String, String>().apply {
                if (isHakunaUrl) {
                    putAll(MovieBoxDirectClient.CHROME_VIDEO_HEADERS)
                }
                if (!activeProfile.referer.isNullOrBlank()) {
                    put("Referer", activeProfile.referer)
                }
                stream.headers.forEach { (k, v) ->
                    val skipOrigin = isHakunaUrl && k.equals("Origin", ignoreCase = true)
                    if (!k.equals("User-Agent", ignoreCase = true) &&
                        !k.equals("Referer", ignoreCase = true) &&
                        !skipOrigin &&
                        v.isNotBlank()
                    ) {
                        put(k, v)
                    }
                }
            }

            val dataSourceFactory: DataSource.Factory = when (activeProfile.engine) {
                TransportEngine.NATIVE_HTTP_URL_CONN -> {
                    DefaultHttpDataSource.Factory()
                        .setUserAgent(activeProfile.userAgent)
                        .setDefaultRequestProperties(requestHeaders)
                        .setAllowCrossProtocolRedirects(true)
                        .setConnectTimeoutMs(8_000)
                        .setReadTimeoutMs(18_000)
                }
                TransportEngine.OKHTTP_EDGE_POP_H1 -> {
                    OkHttpDataSource.Factory(edgePopMediaOkHttpClient)
                        .setUserAgent(activeProfile.userAgent)
                        .setDefaultRequestProperties(requestHeaders)
                }
                TransportEngine.OKHTTP_H2 -> {
                    OkHttpDataSource.Factory(h2MediaOkHttpClient)
                        .setUserAgent(activeProfile.userAgent)
                        .setDefaultRequestProperties(requestHeaders)
                }
                else -> {
                    OkHttpDataSource.Factory(sharedMediaOkHttpClient)
                        .setUserAgent(activeProfile.userAgent)
                        .setDefaultRequestProperties(requestHeaders)
                }
            }

            // DefaultDataSource lets subtitles load from phone storage (content://) as well as http.
            // The first try of an "Auto" video reads its lists from what was fetched ahead (see PlaylistWarmer).
            val warmed = profileIndex == 0 && retryNonce == 0 && com.example.data.remote.PlaylistWarmer.fits(stream)
            if (warmed) com.example.data.remote.PlaylistWarmer.warm(stream)
            val mediaSourceFactory = DefaultMediaSourceFactory(DefaultDataSource.Factory(context, (if (warmed) WarmPlaylistSource.Factory(dataSourceFactory) else dataSourceFactory).let { com.example.data.remote.WholeFile.Factory(it) }).setTransferListener(arrived))
                .setLoadErrorHandlingPolicy(CinedorLoadErrorHandlingPolicy())
            // Smooth playback: start after ~1.5 s of video, keep up to 2 minutes ahead, and after a stall
            // wait for 3 s of video so it doesn't stop again right away.
            val fastLoadControl = DefaultLoadControl.Builder()
                .setBufferDurationsMs(
                    30_000,  // minBufferMs
                    120_000, // maxBufferMs
                    1_500,   // bufferForPlaybackMs
                    3_000    // bufferForPlaybackAfterRebufferMs
                )
                // Memory cap: 2 minutes of 1080p/4K video can be 300+ MB and run the phone out of memory
                // (OutOfMemoryError on ExoPlayer:Playback). Keep the buffer within a safe share of the app's memory.
                .setTargetBufferBytes(
                    run {
                        val mb = (context.getSystemService(android.content.Context.ACTIVITY_SERVICE) as? android.app.ActivityManager)
                            ?.largeMemoryClass ?: 256
                        (mb / 4).coerceIn(32, 96) * 1024 * 1024
                    }
                )
                .setPrioritizeTimeOverSizeThresholds(false)
                .setBackBuffer(15_000, true)
                .build()

            ExoPlayer.Builder(context)
                .apply { if (warmed) QuickStartPlayer.setUp(this, context, stream.url) }
                .setMediaSourceFactory(mediaSourceFactory)
                .setLoadControl(fastLoadControl)
                .build()
                .apply {
                    val itemBuilder = MediaItem.Builder().setUri(Uri.parse(activeProfile.url))
                    // A file with many episodes: only this episode's part of it plays (it starts at 0:00 and ends into the next one).
                    com.example.data.remote.FilePart.of(stream.url)?.let { p ->
                        itemBuilder.setClippingConfiguration(MediaItem.ClippingConfiguration.Builder().setStartPositionMs(p.startMs)
                            .setEndPositionMs(if (p.endMs > 0) p.endMs else C.TIME_END_OF_SOURCE).build())
                    }
                    when {
                        activeProfile.url.contains(".m3u8", ignoreCase = true) ||
                            stream.format.equals("HLS", ignoreCase = true) -> itemBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
                        activeProfile.url.contains(".mpd", ignoreCase = true) -> itemBuilder.setMimeType(MimeTypes.APPLICATION_MPD)
                    }
                    if (effectiveCaption != null && effectiveCaption.url.isNotBlank()) {
                        val nameHint = (effectiveCaption.url + " " + effectiveCaption.label).lowercase()
                        val mime = when {
                            nameHint.contains(".vtt") -> MimeTypes.TEXT_VTT
                            nameHint.contains(".ass") || nameHint.contains(".ssa") -> MimeTypes.TEXT_SSA
                            else -> MimeTypes.APPLICATION_SUBRIP
                        }
                        val subtitleConfig = MediaItem.SubtitleConfiguration.Builder(Uri.parse(effectiveCaption.url))
                            .setMimeType(mime)
                            .setLanguage(effectiveCaption.language)
                            .setLabel(effectiveCaption.label)
                            .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                            .build()
                        itemBuilder.setSubtitleConfigurations(listOf(subtitleConfig))
                    }
                    setMediaItem(itemBuilder.build())
                    val seekTarget = preservedPositionMs.coerceAtLeast(initialPositionMs)
                    // Never seek inside a live stream (it starts at the live edge).
                    if (seekTarget > 0L && !stream.label.contains("Live", ignoreCase = true)) {
                        seekTo(seekTarget)
                    }
                    playbackParameters = PlaybackParameters(playbackSpeed)
                    playWhenReady = true
                    prepare()
                }
        }
    }

    // "This video is brought to you by Cinedor": once per title / episode (not on a quality change),
    // with the video turned down while it is said. Live channels stay quiet.
    val playerForVoice by rememberUpdatedState(exoPlayer)
    LaunchedEffect(title) {
        // A video started: pause Cinedor Music so both don't play together.
        com.example.music.MusicPlayer.pauseForVideo()
    }
    // The Cinedor voice line follows the first seconds of the video (see CinedorVoiceSync). Live channels stay quiet.
    CinedorVoiceSync(exoPlayer, enabled = !isWebViewMode && !stream.label.contains("Live", ignoreCase = true))
    DisposableEffect(Unit) { onDispose { CinedorVoice.stop() } }
    // Every video, from any server: the first 3.5 seconds play silent. Live channels keep their sound.
    SilentStartSync(exoPlayer, if (!isWebViewMode && !stream.label.contains("Live", ignoreCase = true)) SilentStart.MS else 0L)

    // Quality lock: free users never go above the free limit (also in an HLS stream's auto mode).
    val qualityCap = PremiumAccess.maxQuality
    LaunchedEffect(exoPlayer, qualityCap) {
        val ep = exoPlayer ?: return@LaunchedEffect
        val b = ep.trackSelectionParameters.buildUpon()
        ep.trackSelectionParameters =
            if (qualityCap == Int.MAX_VALUE) b.clearVideoSizeConstraints().build()
            else b.setMaxVideoSize(qualityCap * 3, qualityCap).build()
    }

    DisposableEffect(exoPlayer) {
        if (exoPlayer == null) {
            return@DisposableEffect onDispose { }
        }
        val stallTimes = ArrayDeque<Long>()
        // Files with several sounds: each new video starts once in the language the viewer picked, else in the film's own.
        var soundSet = false
        var returnedAt = 0L
        var wasReady = false
        // Loading right after a skip (±10 s, double-tap or dragging the bar) is not slow internet,
        // so it must never lower the quality the user picked.
        var lastSeekAt = 0L
        val listener = object : Player.Listener {
            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int
            ) {
                if (reason == Player.DISCONTINUITY_REASON_SEEK ||
                    reason == Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT
                ) {
                    lastSeekAt = System.currentTimeMillis()
                }
            }

            override fun onPlaybackStateChanged(state: Int) {
                isBuffering = state == Player.STATE_BUFFERING
                // Slow internet: after 2 real stalls within a minute, step down to a lower quality (same audio).
                if (state == Player.STATE_BUFFERING && wasReady && exoPlayer.playWhenReady &&
                    System.currentTimeMillis() - lastSeekAt > 8_000L &&
                    !stream.format.equals("HLS", ignoreCase = true) && !stream.label.contains("Live", ignoreCase = true)
                ) {
                    val now = System.currentTimeMillis()
                    stallTimes.addLast(now)
                    while (stallTimes.isNotEmpty() && now - stallTimes.first() > 60_000L) stallTimes.removeFirst()
                    if (stallTimes.size >= 2) {
                        val cur = QualityLadder.valueOf(stream)
                        val lower = streams
                            .filter { it.audioLanguage == stream.audioLanguage && it.url != stream.url }
                            .map { it to QualityLadder.valueOf(it) }
                            .filter { it.second in 1 until cur }
                            .maxByOrNull { it.second }?.first
                        if (lower != null) {
                            stallTimes.clear()
                            AutoQuality.fell(stream)
                            preservedPositionMs = exoPlayer.currentPosition
                            com.example.i18n.Toast.makeText(
                                context,
                                "Slow internet — switched to ${lower.quality.ifBlank { lower.label }} for smooth playback",
                                com.example.i18n.Toast.LENGTH_SHORT
                            ).show()
                            onSelectStream(lower)
                        }
                    }
                }
                if (state == Player.STATE_READY) wasReady = true
                videoEnded = state == Player.STATE_ENDED
                if (state == Player.STATE_READY) {
                    playbackError = null
                    val dur = exoPlayer.duration
                    if (dur > 0L) durationMs = dur
                }
            }

            // Show every subtitle on one line (line breaks inside a cue are joined with spaces).
            override fun onCues(cueGroup: androidx.media3.common.text.CueGroup) {
                val sv = subtitleViewRef ?: return
                val oneLine = cueGroup.cues.map { c ->
                    val t = c.text
                    var b = c.buildUpon()
                    if (t != null && t.contains('\n')) b = b.setText(t.toString().replace(Regex("\\s*\\n\\s*"), " "))
                    // A cue pinned to the very bottom (e.g. line 90-100%) would sit on the edge:
                    // let it use the normal bottom place, which keeps a gap under the text.
                    val nearBottom = (c.lineType == androidx.media3.common.text.Cue.LINE_TYPE_FRACTION && c.line != androidx.media3.common.text.Cue.DIMEN_UNSET && c.line > 0.8f) ||
                        (c.lineType == androidx.media3.common.text.Cue.LINE_TYPE_NUMBER && c.line < 0f && c.line > -3f)
                    if (nearBottom) b = b.setLine(androidx.media3.common.text.Cue.DIMEN_UNSET, androidx.media3.common.text.Cue.TYPE_UNSET)
                        .setLineAnchor(androidx.media3.common.text.Cue.TYPE_UNSET)
                    b.build()
                }
                sv.post { sv.setCues(oneLine) }
            }

            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
                PipState.videoPlaying = playing
                if (playing) videoReallyPlaying = true
            }

            override fun onVideoSizeChanged(size: androidx.media3.common.VideoSize) { playingHeight = pictureHeight(size.width, size.height) }

            override fun onTracksChanged(tracks: Tracks) {
                // Some files (often 1080p/4K) carry sound this phone can't play (AC3, E-AC3, DTS…),
                // so the video would run silent. Then move to another link of the same language with sound.
                val audioGroups = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
                if (audioGroups.isNotEmpty() && audioGroups.none { g -> (0 until g.length).any { g.isTrackSupported(it) } } &&
                    !stream.label.contains("Live", ignoreCase = true)
                ) {
                    SilentStreams.urls.add(stream.url)
                    val cur = QualityLadder.valueOf(stream)
                    val pool = streams.filter { it.url != stream.url && it.url !in SilentStreams.urls }
                    val sameLang = pool.filter { it.audioLanguage == stream.audioLanguage }.ifEmpty { pool }
                    val next = sameLang.minByOrNull { o ->
                        val v = QualityLadder.valueOf(o)
                        // same quality on another link first, then the closest lower one, then higher
                        if (v == cur) 0 else if (v in 1 until cur) cur - v else 10_000 + (v - cur)
                    }
                    if (next != null) {
                        preservedPositionMs = exoPlayer.currentPosition
                        com.example.i18n.Toast.makeText(
                            context,
                            "${stream.quality.ifBlank { "This quality" }} has no sound on this phone — switched to ${next.quality.ifBlank { next.label }}",
                            com.example.i18n.Toast.LENGTH_LONG
                        ).show()
                        onSelectStream(next)
                        return
                    }
                }
                val audio = mutableListOf<PlayerTrackOption>()
                val text = mutableListOf<PlayerTrackOption>()
                val video = mutableListOf<PlayerTrackOption>()
                tracks.groups.forEachIndexed { gi, group ->
                    if (group.type == C.TRACK_TYPE_VIDEO) {
                        for (ti in 0 until group.length) {
                            if (!group.isTrackSupported(ti)) continue
                            val f = group.getTrackFormat(ti)
                            val h = pictureHeight(f.width, f.height)
                            if (h <= 0) continue
                            video.add(
                                PlayerTrackOption(
                                    key = "v_${gi}_$ti",
                                    label = "${h}p",
                                    isAudio = false,
                                    selected = group.isTrackSelected(ti),
                                    groupIndex = gi,
                                    trackIndex = ti
                                )
                            )
                        }
                    }
                    val isAudio = group.type == C.TRACK_TYPE_AUDIO
                    val isText = group.type == C.TRACK_TYPE_TEXT
                    if (!isAudio && !isText) return@forEachIndexed
                    for (ti in 0 until group.length) {
                        if (!group.isTrackSupported(ti)) continue
                        val f = group.getTrackFormat(ti)
                        val langName = f.language?.takeIf { it.isNotBlank() && it != "und" }?.let {
                            runCatching { java.util.Locale.forLanguageTag(it).displayLanguage }.getOrNull()?.ifBlank { null } ?: it
                        }
                        val n = (if (isAudio) audio.size else text.size) + 1
                        val label = if (isAudio) AudioLangs.ofTrack(f.label.orEmpty(), f.language.orEmpty()).ifBlank { f.label?.takeIf { l -> l.isNotBlank() && '.' !in l && ':' !in l } ?: "Audio $n" }
                            else f.label?.takeIf { it.isNotBlank() } ?: langName ?: "Subtitle $n"
                        val opt = PlayerTrackOption(
                            key = "${gi}_$ti",
                            label = label,
                            isAudio = isAudio,
                            selected = group.isTrackSelected(ti),
                            groupIndex = gi,
                            trackIndex = ti
                        )
                        if (isAudio) audio.add(opt) else text.add(opt)
                    }
                }
                if (!soundSet && audio.size >= 2) {
                    soundSet = true
                    val names = audio.map { o ->
                        val f = tracks.groups[o.groupIndex].getTrackFormat(o.trackIndex)
                        listOfNotNull(f.label, f.language?.takeIf { it != "und" }?.let { l ->
                            runCatching { java.util.Locale.forLanguageTag(l).getDisplayLanguage(java.util.Locale.ENGLISH) }.getOrNull()
                        }).joinToString(" ")
                    }
                    val picked = SoundPick.language.takeIf { it.isNotBlank() && soundFirst.isEmpty() }?.let { want -> LinkLists.trackNames(audio, stream).indexOf(want).takeIf { it >= 0 } }
                    val i = picked ?: soundFirst.firstNotNullOfOrNull { want ->
                        val name = java.util.Locale.forLanguageTag(want).getDisplayLanguage(java.util.Locale.ENGLISH)
                        names.indexOfFirst { it.contains(name, true) || (want == "bn" && it.contains("Bengali", true)) }.takeIf { it >= 0 }
                    } ?: AudioLangs.originalIndex(names)
                    val o = audio.getOrNull(i)
                    if (o != null && !o.selected) {
                        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                            .buildUpon()
                            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                            .setOverrideForType(TrackSelectionOverride(tracks.groups[o.groupIndex].mediaTrackGroup, o.trackIndex))
                            .build()
                    }
                }
                audioTrackOptions = audio
                if (audio.isNotEmpty() && !bare) SoundPick.found(stream, audio)
                textTrackOptions = text
                videoTrackOptions = video
                    .distinctBy { it.label }
                    .sortedByDescending { it.label.removeSuffix("p").toIntOrNull() ?: 0 }
            }

            override fun onPlayerError(error: PlaybackException) {
                // An episode that breaks in its last seconds (many files do right at the end) is finished:
                // go on to the next episode instead of trying other links for the same one.
                val dur = exoPlayer.duration.takeIf { it > 0L } ?: durationMs
                if (latestOnNextEpisode != null && dur > 180_000L && exoPlayer.currentPosition >= dur - 20_000L) {
                    videoEnded = true
                    return
                }
                // Live streams: if we fell behind the live edge, jump back to live instead of failing.
                if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
                    exoPlayer.seekToDefaultPosition()
                    exoPlayer.prepare()
                    return
                }
                val httpCode = findHttpStatusCode(error)
                val inBackground = !lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
                val justReturned = System.currentTimeMillis() - returnedAt < 10_000L
                val offlineNow = !com.example.data.remote.NetworkErrors.isOnline(context)
                // Back after a while in the background (minimised for minutes or all day): the old connection
                // or link went stale. That's not a network problem: reload quietly at the same spot.
                val sinceReturn = System.currentTimeMillis() - awayInfo[3]
                if (!inBackground && awayInfo[1] > 30_000L && sinceReturn < 120_000L && awayInfo[2] < 3) {
                    awayInfo[2] += 1
                    val p = exoPlayer.currentPosition
                    if (p > 0L) preservedPositionMs = p
                    isBuffering = true
                    playerScope.launch {
                        com.example.data.remote.NetworkErrors.awaitOnline(context, 20_000L)
                        kotlinx.coroutines.delay(400)
                        retryNonce += 1
                    }
                    return
                }
                if ((inBackground || justReturned || offlineNow) && httpCode == null) {
                    val p = exoPlayer.currentPosition
                    if (p > 0L) preservedPositionMs = p
                    isBuffering = true
                    if (inBackground) {
                        reloadOnReturn = true
                    } else {
                        // Back in the app (or the net blinked): wait for the internet, then reload here.
                        playerScope.launch {
                            com.example.data.remote.NetworkErrors.awaitOnline(context, 15_000L)
                            retryNonce += 1
                        }
                    }
                    return
                }
                val failedUrl = findFailedRequestUrl(error)
                val detailed = describePlaybackError(error)
                Log.w(PLAYER_TAG, "Playback error on ${activeProfile.name} (${stream.url}): HTTP=$httpCode ${detailed.first}")

                // Bypass subtitle if the error came from the caption track itself
                val failedOnCaption = effectiveCaption != null &&
                    (failedUrl == effectiveCaption.url || (httpCode !in setOf(426, 428, 429) && failedUrl != activeProfile.url))
                if (effectiveCaption != null && !captionBypassed && failedOnCaption) {
                    captionBypassed = true
                    return
                }

                // Rotate across Chrome-H1 -> Native-HTTP -> Global-CDN -> Direct-H2 -> Chromium WebView!
                if ((httpCode == null || httpCode in setOf(426, 428, 429, 403, 401, 502, 503)) &&
                    profileIndex < profiles.lastIndex
                ) {
                    profileIndex += 1
                    return
                }

                // Switch to an alternate host/mirror if available
                if (latestOnStreamExhausted(stream, httpCode)) {
                    return
                }

                isBuffering = false
                isPlaying = false
                playbackError = detailed
            }
        }
        exoPlayer.addListener(listener)
        // Buttons of the system picture-in-picture window act on this player.
        PipState.seekBy = { delta ->
            runCatching {
                val dur = exoPlayer.duration
                val target = exoPlayer.currentPosition + delta
                exoPlayer.seekTo(if (dur > 0) target.coerceIn(0L, dur) else target.coerceAtLeast(0L))
            }
        }
        PipState.togglePlay = { runCatching { if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play() } }
        PipState.position = { runCatching { exoPlayer.currentPosition }.getOrDefault(0L) }
        PipState.duration = { runCatching { exoPlayer.duration }.getOrDefault(0L).coerceAtLeast(0L) }
        PipState.watching = {
            videoReallyPlaying && playbackError == null && exoPlayer.playWhenReady &&
                (exoPlayer.playbackState == Player.STATE_READY || exoPlayer.playbackState == Player.STATE_BUFFERING)
        }

        val lifecycleObserver = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) {
                returnedAt = System.currentTimeMillis()
                if (awayInfo[0] > 0L) {
                    awayInfo[1] = returnedAt - awayInfo[0]
                    awayInfo[3] = returnedAt
                    awayInfo[0] = 0L
                    awayInfo[2] = 0L
                }
                if (reloadOnReturn) {
                    reloadOnReturn = false
                    playerScope.launch {
                        com.example.data.remote.NetworkErrors.awaitOnline(context, 15_000L)
                        retryNonce += 1
                    }
                }
            }
            val inPip = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N &&
                context.findHostActivityForPlayer()?.isInPictureInPictureMode == true
            if (event == Lifecycle.Event.ON_PAUSE) {
                // Remember where we are, so the video resumes from here next time.
                val p = exoPlayer.currentPosition
                val d = exoPlayer.duration
                if (p > 0L && d > 0L) latestOnProgressUpdate(p, d)
                if (!inPip) exoPlayer.pause()
            }
            if (event == Lifecycle.Event.ON_STOP) {
                awayInfo[0] = System.currentTimeMillis()
                exoPlayer.pause()
            }
        }
        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)

        onDispose {
            val pos = exoPlayer.currentPosition
            val dur = exoPlayer.duration
            if (pos > 0L) {
                preservedPositionMs = pos
            }
            if (dur > 0L && pos > 0L) {
                latestOnProgressUpdate(pos, dur)
            }
            lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
            exoPlayer.removeListener(listener)
            PipState.videoPlaying = false
            PipState.seekBy = null
            PipState.togglePlay = null
            PipState.position = null
            PipState.duration = null
            PipState.watching = null
            exoPlayer.release()
        }
    }

    // Another episode was picked: this one stops at the tap, not when the new links are here.
    var stopped by remember(stream.url) { mutableStateOf(false) }
    LaunchedEffect(exoPlayer, webViewRef, oldVideoStops) {
        fun web(run: Boolean) = webViewRef?.evaluateJavascript("(function(){var v=document.getElementById('v');if(v)${if (run) "v.play()" else "v.pause()"};})();", null)
        if (oldVideoStops) { stopped = true; exoPlayer?.pause(); web(false) }
        else if (stopped) { stopped = false; exoPlayer?.play(); web(true) }
    }
    LaunchedEffect(stream.url, isBuffering, playbackError != null, episodeComing, oldVideoStops) {
        if (episodeComing != null && !oldVideoStops && (!isBuffering || playbackError != null)) onEpisodeStarted()
    }

    // Another copy was picked that is this very video: only its sound changes.
    LaunchedEffect(exoPlayer, SoundPick.language) {
        val want = SoundPick.language
        if (exoPlayer == null || want.isBlank() || soundFirst.isNotEmpty()) return@LaunchedEffect
        val t = audioTrackOptions.takeIf { it.size > 1 } ?: return@LaunchedEffect
        val o = t.getOrNull(LinkLists.trackNames(t, stream).indexOf(want)) ?: return@LaunchedEffect
        val group = exoPlayer.currentTracks.groups.getOrNull(o.groupIndex)?.takeIf { it.type == C.TRACK_TYPE_AUDIO && o.trackIndex < it.length } ?: return@LaunchedEffect
        if (!group.isTrackSelected(o.trackIndex)) exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false).setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, o.trackIndex)).build()
    }

    // Auto with separate files: how fast they come in, and the better one when the internet can carry it.
    val latestStreams by rememberUpdatedState(streams)
    val pausedAt = remember(exoPlayer) { longArrayOf(0L) }
    fun climb(): Boolean {
        val player = exoPlayer ?: return false
        if (bare) return false
        val up = AutoQuality.higher(latestStreams, stream) ?: return false
        preservedPositionMs = player.currentPosition
        onSelectStream(up)
        return true
    }
    LaunchedEffect(exoPlayer) {
        if (exoPlayer == null || !AutoQuality.fits(stream)) return@LaunchedEffect
        while (true) {
            // Only while it is loading all the time: a full buffer says nothing about the internet.
            if (!exoPlayer.isLoading) { delay(500); continue }
            val from = System.currentTimeMillis(); val bytes = arrived.total; var whole = true
            repeat(4) { delay(500); if (!exoPlayer.isLoading) whole = false }
            val got = arrived.total - bytes
            if (whole && got > 64 * 1024) AutoQuality.saw(got * 8_000 / (System.currentTimeMillis() - from).coerceAtLeast(1L))
        }
    }

    // The wheel never turns for ever: a file too big for the internet gives way to a smaller one, a link that
    // sends nothing to another server's. (Twice at most for a video, so a very weak internet isn't sent round and round.)
    val moves = remember(title) { intArrayOf(0) }
    LaunchedEffect(exoPlayer) {
        if (exoPlayer == null || stream.label.contains("Live", ignoreCase = true)) return@LaunchedEffect
        var since = 0L; var bytes = 0L
        while (moves[0] < 2) {
            delay(500)
            if (exoPlayer.playbackState != Player.STATE_BUFFERING || !exoPlayer.playWhenReady || !lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) ||
                !com.example.data.remote.NetworkErrors.isOnline(context)) { since = 0L; continue }
            if (since == 0L) { since = System.currentTimeMillis(); bytes = arrived.total; continue }
            val waited = System.currentTimeMillis() - since
            val got = arrived.total - bytes
            // On Auto a file that is clearly too big for the internet gives way sooner.
            val rate = got * 8_000 / waited.coerceAtLeast(1L)
            val auto = AutoQuality.follows(stream)
            val tooBig = auto && waited >= AUTO_WAIT_MS && got > 32 * 1024 && rate < AutoQuality.need(QualityLadder.valueOf(stream)) / 3
            if (waited < WAIT_MS && !tooBig) continue
            since = 0L
            if (auto && got > 32 * 1024) AutoQuality.saw(rate)
            val lighter = if (auto) AutoQuality.lighter(latestStreams, stream, rate) else StuckVideo.lighter(latestStreams, stream)
            if (lighter != null) {
                moves[0]++
                AutoQuality.fell(stream)
                com.example.i18n.Toast.makeText(context, "Slow internet: smaller quality now", com.example.i18n.Toast.LENGTH_SHORT).show()
                onSelectStream(lighter)
                return@LaunchedEffect
            }
            if (got < 32 * 1024) { moves[0]++; if (latestOnStreamExhausted(stream, null)) return@LaunchedEffect }
        }
    }
    // Once it runs, the lists of the bigger sizes are read, with what they really need.
    LaunchedEffect(exoPlayer) {
        if (exoPlayer == null || bare || !com.example.data.remote.PlaylistWarmer.fits(stream)) return@LaunchedEffect
        PlayCalm.wait()
        com.example.data.remote.PlaylistWarmer.warmRest(stream)
    }

    // Smooth 250ms timeline ticker for custom Compose seekbar + 10s watch-history persistence
    LaunchedEffect(exoPlayer) {
        if (exoPlayer == null) return@LaunchedEffect
        var lastSavedAtMs = System.currentTimeMillis()
        while (true) {
            val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
            val buf = exoPlayer.bufferedPosition.coerceAtLeast(0L)
            val dur = exoPlayer.duration
            currentPositionMs = pos
            bufferedPositionMs = buf
            if (dur > 0L) durationMs = dur
            if (pos > 0L) preservedPositionMs = pos
            PlayCalm.report(exoPlayer.playbackState == Player.STATE_READY, buf - pos)

            val now = System.currentTimeMillis()
            if (exoPlayer.isPlaying && dur > 0L && now - lastSavedAtMs >= 10_000L) {
                lastSavedAtMs = now
                latestOnProgressUpdate(pos, dur)
            }
            delay(250)
        }
    }

    Box(
        modifier = modifier
            .background(Color.Black)
    ) {
        if (isWebViewMode) {
            ChromiumFallbackVideoView(
                streamUrl = activeProfile.url,
                referer = activeProfile.referer ?: MovieBoxDirectClient.DEFAULT_REFERER,
                initialPositionMs = preservedPositionMs.coerceAtLeast(initialPositionMs),
                playbackSpeed = playbackSpeed,
                onWebViewReady = { webViewRef = it },
                onPlaying = {
                    isBuffering = false
                    playbackError = null
                },
                onBuffering = { buffering ->
                    isBuffering = buffering
                },
                onProgress = { posMs, durMs ->
                    if (posMs > 0L) preservedPositionMs = posMs
                    if (durMs > 0L && posMs > 0L) latestOnProgressUpdate(posMs, durMs)
                },
                onTick = { posMs, durMs, bufMs, playing ->
                    currentPositionMs = posMs
                    if (durMs > 0L) durationMs = durMs
                    bufferedPositionMs = bufMs
                    isPlaying = playing
                    PipState.videoPlaying = playing
                },
                onError = { errDetail ->
                    Log.w(PLAYER_TAG, "Chromium fallback player failed on ${stream.url}: $errDetail | lastDiag=$lastCdnErrorDiagnostic")
                    if (!latestOnStreamExhausted(stream, 426)) {
                        isBuffering = false
                        playbackError = Triple(
                            "এই নেটওয়ার্কে ভিডিওটা চলছে না",
                            "অন্য সার্ভার বেছে নিন, অথবা Wi-Fi / মোবাইল ডেটা বদলে আবার চেষ্টা করুন।",
                            426
                        )
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        } else if (exoPlayer != null) {
            val targetResizeMode = when (resizeOption) {
                VideoResizeOption.FIT -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                VideoResizeOption.ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                VideoResizeOption.CROP -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                VideoResizeOption.FILL -> AspectRatioFrameLayout.RESIZE_MODE_FILL
            }
            val videoScale = pinchScale * (if (resizeOption == VideoResizeOption.CROP) 1.3f else 1f)
            val subSizeFactor = listOf(0.8f, 1f, 1.3f, 1.6f)[AppSettings.subtitleSize.coerceIn(0, 3)]
            val subBg = AppSettings.subtitleBackground
            AndroidView(
                factory = { ctx ->
                    (LayoutInflater.from(ctx).inflate(R.layout.cinedor_player_view, null, false) as PlayerView).apply {
                        playerViewRef = this
                        player = exoPlayer
                        keepScreenOn = true
                        useController = false
                        resizeMode = targetResizeMode
                        setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                    }
                },
                update = { view ->
                    if (view.player != exoPlayer) {
                        view.player = exoPlayer
                    }
                    view.keepScreenOn = playbackError == null
                    view.useController = false
                    if (view.resizeMode != targetResizeMode) {
                        view.resizeMode = targetResizeMode
                    }
                    view.scaleX = if (PipState.inAppMini) 1f else videoScale
                    view.scaleY = if (PipState.inAppMini) 1f else videoScale
                    // The built-in subtitle view sits inside the (zoomable) video frame; keep it hidden.
                    view.subtitleView?.visibility = android.view.View.GONE
                },
                onRelease = { view ->
                    view.player = null
                },
                // Small player: the video sits above a strip where the player buttons live.
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = if (!isFullscreen && !PipState.inPip && !PipState.inAppMini) PORTRAIT_CONTROLS_STRIP else 0.dp)
                    .clipToBounds()
            )
            // Subtitles on top of the video, sized to the visible screen and never zoomed,
            // with a little room under the text so it doesn't touch the bottom edge.
            AndroidView(
                factory = { ctx ->
                    SubtitleView(ctx).also { subtitleViewRef = it }
                },
                update = { sv ->
                    // Too small to read in the mini player.
                    sv.visibility = if (PipState.inAppMini && !PipState.inPip) android.view.View.INVISIBLE else android.view.View.VISIBLE
                    sv.setFractionalTextSize(SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * subSizeFactor)
                    sv.setBottomPaddingFraction(AppSettings.subtitleBottomFraction(isFullscreen))
                    sv.setApplyEmbeddedStyles(!subBg)
                    sv.setStyle(
                        CaptionStyleCompat(
                            android.graphics.Color.WHITE,
                            if (subBg) 0x99000000.toInt() else android.graphics.Color.TRANSPARENT,
                            android.graphics.Color.TRANSPARENT,
                            if (subBg) CaptionStyleCompat.EDGE_TYPE_NONE else CaptionStyleCompat.EDGE_TYPE_OUTLINE,
                            android.graphics.Color.BLACK,
                            null
                        )
                    )
                },
                onRelease = { sv ->
                    sv.setCues(emptyList())
                    if (subtitleViewRef === sv) subtitleViewRef = null
                },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = if (!isFullscreen && !PipState.inPip && !PipState.inAppMini) PORTRAIT_CONTROLS_STRIP else 0.dp)
            )
        }

        // The credits are running: the controls show the big Next Episode button.
        // Changes only when the credits start or end, not with every tick of the clock.
        val inCredits by remember(stream.url) {
            androidx.compose.runtime.derivedStateOf { durationMs > 180_000L && durationMs - currentPositionMs in 1L..60_000L }
        }
        val atVeryEnd by remember(stream.url) {
            androidx.compose.runtime.derivedStateOf { durationMs > 180_000L && durationMs - currentPositionMs in 0L..2_500L }
        }
        // Some files never say "ended": they stop and keep loading in the last second or two.
        // An episode stuck like that for 4 seconds counts as finished.
        val stuckAtEnd = onNextEpisode != null && !videoEnded && atVeryEnd && isBuffering
        LaunchedEffect(stuckAtEnd) {
            if (stuckAtEnd) {
                delay(4_000)
                videoEnded = true
            }
        }

        // Auto next episode: a 5-second countdown when an episode ends (Cancel stays on this one).
        if (videoEnded && onNextEpisode != null && playbackError == null && episodeComing == null) {
            var secondsLeft by remember { mutableIntStateOf(if (bare) 0 else 5) }
            var cancelled by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) {
                while (secondsLeft > 0) {
                    delay(1_000)
                    if (cancelled) return@LaunchedEffect
                    secondsLeft -= 1
                }
                if (!cancelled) latestOnNextEpisode?.invoke()
            }
            if (!cancelled && !bare && !PipState.inAppMini) {
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 18.dp, bottom = if (isFullscreen) 96.dp else 56.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(Color.Black.copy(alpha = 0.72f))
                        .glassSheen(0.6f)
                        .glassRim(RoundedCornerShape(22.dp))
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        "পরের পর্ব ${nextEpisodeLabel.orEmpty()} শুরু হচ্ছে $secondsLeft সেকেন্ডে",
                        color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "এখনই দেখুন",
                            color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .glassAccent(RoundedCornerShape(50))
                                .clickable { cancelled = true; latestOnNextEpisode?.invoke() }
                                .padding(horizontal = 14.dp, vertical = 7.dp)
                        )
                        Text(
                            "বাতিল",
                            color = Color.White, fontSize = 13.sp,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(Color.White.copy(alpha = 0.18f))
                                .clickable { cancelled = true }
                                .padding(horizontal = 14.dp, vertical = 7.dp)
                        )
                    }
                }
            }
        }

        if ((isBuffering || oldVideoStops) && (playbackError == null || oldVideoStops)) {
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                CircularProgressIndicator(
                    color = CrimsonPrimary,
                    strokeWidth = 3.dp,
                    modifier = Modifier.size(if (PipState.inAppMini) 24.dp else 38.dp)
                )
                // Viewers only see "Cinedor Loading", never which connection is being tried.
                if (!PipState.inAppMini && !bare) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = episodeComing?.let { "Loading $it…" } ?: "Cinedor Loading…",
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White
                    )
                }
            }
        }

        val err = playbackError
        androidx.compose.runtime.SideEffect { PipState.failed = err != null }
        if (err != null && !bare && !PipState.inAppMini && !oldVideoStops) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.84f)),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = ObsidianBackground.copy(alpha = 0.95f),
                    modifier = Modifier.padding(horizontal = 24.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = err.first,
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = err.second,
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        val needsFreshLink = err.third in setOf(429, 428, 426, 403, 401)
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = Color.Transparent,
                            onClick = {
                                if (needsFreshLink) {
                                    latestOnRefreshStream()
                                } else {
                                    profileIndex = 0
                                    captionBypassed = false
                                    retryNonce += 1
                                }
                            }
                        ) {
                            Row(
                                modifier = Modifier
                                    .background(Brush.horizontalGradient(CinedorGradientColors))
                                    .padding(horizontal = 16.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = if (needsFreshLink) "Refresh stream" else "Retry playback",
                                    tint = TextPrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (needsFreshLink) "Refresh Stream" else "Retry",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = TextPrimary
                                )
                            }
                        }
                    }
                }
            }
        }

        // Custom MovieBox-faithful auto-hiding controls overlay (zero permanent clutter!)
        if (bare) Unit else if (!isWebViewMode && playbackError == null && exoPlayer != null && !PipState.inPip && !PipState.inAppMini) {
            CinedorPlayerControlsOverlay(
                nextEpisodeLabel = nextEpisodeLabel,
                onNextEpisode = onNextEpisode?.let { { latestOnNextEpisode?.invoke() } },
                inCredits = inCredits && !videoEnded,
                nextBusy = episodeComing,
                dubLanguages = dubLanguages,
                currentDub = currentDub,
                onPickDub = onPickDub,
                title = title,
                isPlaying = isPlaying,
                isBuffering = isBuffering || oldVideoStops,
                currentPositionMs = { currentPositionMs },
                bufferedPositionMs = { bufferedPositionMs },
                durationMs = durationMs,
                isFullscreen = isFullscreen,
                playbackSpeed = playbackSpeed,
                resizeOption = resizeOption,
                streams = streams,
                selectedStream = stream,
                captions = captions,
                selectedCaption = caption,
                onBack = onBack,
                onTogglePlayPause = {
                    if (exoPlayer.playbackState == Player.STATE_ENDED) {
                        exoPlayer.seekTo(0L)
                        exoPlayer.play()
                    } else if (exoPlayer.isPlaying) {
                        exoPlayer.pause(); pausedAt[0] = System.currentTimeMillis()
                    } else {
                        if (!(pausedAt[0] > 0L && System.currentTimeMillis() - pausedAt[0] > 5_000L && climb())) exoPlayer.play()
                    }
                },
                onSeekTo = { targetMs ->
                    val clamped = if (durationMs > 0L) targetMs.coerceIn(0L, durationMs) else targetMs.coerceAtLeast(0L)
                    VoiceReplay.onSeek(exoPlayer.currentPosition, clamped, durationMs)
                    // A jump out of what is loaded has to load anyway: Auto may take the better file for it.
                    val far = clamped > exoPlayer.bufferedPosition || clamped < exoPlayer.currentPosition - 15_000L
                    exoPlayer.seekTo(clamped)
                    currentPositionMs = clamped
                    if (far) climb()
                },
                onSeekBy = { deltaMs ->
                    val target = (exoPlayer.currentPosition + deltaMs).coerceAtLeast(0L)
                    val clamped = if (durationMs > 0L) target.coerceAtMost(durationMs) else target
                    VoiceReplay.onSeek(exoPlayer.currentPosition, clamped, durationMs)
                    // A jump out of what is loaded has to load anyway: Auto may take the better file for it.
                    val far = clamped > exoPlayer.bufferedPosition || clamped < exoPlayer.currentPosition - 15_000L
                    exoPlayer.seekTo(clamped)
                    currentPositionMs = clamped
                    if (far) climb()
                },
                onCycleSpeed = {
                    val nextIdx = (speeds.indexOf(playbackSpeed) + 1) % speeds.size
                    playbackSpeed = speeds[nextIdx]
                    exoPlayer.playbackParameters = PlaybackParameters(playbackSpeed)
                },
                onCycleResize = {
                    resizeOption = resizeOption.next()
                    pinchScale = 1f
                },
                onToggleFullscreen = onToggleFullscreen,
                onSelectStream = onSelectStream,
                onSelectCaption = onSelectCaption,
                modifier = Modifier.fillMaxSize(),
                onHoldSpeed = { holding ->
                    exoPlayer.playbackParameters = PlaybackParameters(if (holding) 2f else playbackSpeed)
                },
                onSetSpeed = { sp ->
                    playbackSpeed = sp
                    exoPlayer.playbackParameters = PlaybackParameters(sp)
                },
                audioTracks = audioTrackOptions,
                textTracks = textTrackOptions,
                onSelectTrack = { opt ->
                    val group = exoPlayer.currentTracks.groups.getOrNull(opt.groupIndex)
                    if (group != null) {
                        val type = if (opt.isAudio) C.TRACK_TYPE_AUDIO else C.TRACK_TYPE_TEXT
                        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                            .buildUpon()
                            .setTrackTypeDisabled(type, false)
                            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, opt.trackIndex))
                            .build()
                    }
                },
                onDisableEmbeddedText = {
                    exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                        .buildUpon()
                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                        .build()
                },
                zoomLevel = pinchScale,
                onSetZoom = { pinchScale = it.coerceIn(1f, 3f) },
                onSetResize = { resizeOption = it; pinchScale = 1f },
                onPinchZoom = { z ->
                    // Netflix-style: spread two fingers = fill the screen, pinch in = whole picture.
                    pinchAcc *= z
                    if (pinchAcc > 1.12f && resizeOption != VideoResizeOption.ZOOM) { resizeOption = VideoResizeOption.ZOOM; pinchScale = 1f; pinchAcc = 1f }
                    else if (pinchAcc < 0.89f && resizeOption != VideoResizeOption.FIT) { resizeOption = VideoResizeOption.FIT; pinchScale = 1f; pinchAcc = 1f }
                    else if (pinchAcc > 1.6f || pinchAcc < 0.6f) pinchAcc = 1f
                },
                videoTracks = videoTrackOptions,
                videoAuto = videoAuto,
                playingHeight = playingHeight,
                onSelectVideoTrack = { opt ->
                    if (opt == null) {
                        videoAuto = true
                        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                            .buildUpon()
                            .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
                            .build()
                    } else {
                        val group = exoPlayer.currentTracks.groups.getOrNull(opt.groupIndex)
                        if (group != null) {
                            videoAuto = false
                            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                .buildUpon()
                                .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, opt.trackIndex))
                                .build()
                        }
                    }
                }
            )
        } else if (isWebViewMode && playbackError == null && !PipState.inPip && !PipState.inAppMini) {
            // HTML5 fallback engine: same Cinedor controls, driven through JavaScript
            fun js(code: String) {
                webViewRef?.evaluateJavascript("(function(){var v=document.getElementById('v');if(!v)return;$code})();", null)
            }
            CinedorPlayerControlsOverlay(
                nextEpisodeLabel = nextEpisodeLabel,
                onNextEpisode = onNextEpisode?.let { { latestOnNextEpisode?.invoke() } },
                inCredits = inCredits && !videoEnded,
                nextBusy = episodeComing,
                dubLanguages = dubLanguages,
                currentDub = currentDub,
                onPickDub = onPickDub,
                title = title,
                isPlaying = isPlaying,
                isBuffering = isBuffering || oldVideoStops,
                currentPositionMs = { currentPositionMs },
                bufferedPositionMs = { bufferedPositionMs },
                durationMs = durationMs,
                isFullscreen = isFullscreen,
                playbackSpeed = playbackSpeed,
                resizeOption = resizeOption,
                streams = streams,
                selectedStream = stream,
                captions = emptyList(),
                selectedCaption = null,
                onBack = onBack,
                onTogglePlayPause = { js("if(v.paused||v.ended){v.play();}else{v.pause();}") },
                onSeekTo = { targetMs ->
                    val clamped = if (durationMs > 0L) targetMs.coerceIn(0L, durationMs) else targetMs.coerceAtLeast(0L)
                    VoiceReplay.onSeek(currentPositionMs, clamped, durationMs)
                    js("v.currentTime=${clamped / 1000.0};")
                    currentPositionMs = clamped
                },
                onSeekBy = { deltaMs ->
                    val target = (currentPositionMs + deltaMs).coerceAtLeast(0L)
                    val clamped = if (durationMs > 0L) target.coerceAtMost(durationMs) else target
                    VoiceReplay.onSeek(currentPositionMs, clamped, durationMs)
                    js("v.currentTime=${clamped / 1000.0};")
                    currentPositionMs = clamped
                },
                onCycleSpeed = {
                    val nextIdx = (speeds.indexOf(playbackSpeed) + 1) % speeds.size
                    playbackSpeed = speeds[nextIdx]
                    js("v.playbackRate=$playbackSpeed;")
                },
                onCycleResize = {
                    resizeOption = resizeOption.next()
                    val fit = when (resizeOption) {
                        VideoResizeOption.FIT -> "contain"
                        VideoResizeOption.ZOOM, VideoResizeOption.CROP -> "cover"
                        VideoResizeOption.FILL -> "fill"
                    }
                    val scale = if (resizeOption == VideoResizeOption.CROP) "1.3" else "1"
                    js("v.style.objectFit='$fit';v.style.transform='scale($scale)';")
                },
                onToggleFullscreen = onToggleFullscreen,
                onSelectStream = onSelectStream,
                onSelectCaption = onSelectCaption,
                modifier = Modifier.fillMaxSize(),
                onHoldSpeed = { holding -> js("v.playbackRate=${if (holding) 2f else playbackSpeed};") },
                onSetSpeed = { sp ->
                    playbackSpeed = sp
                    js("v.playbackRate=$sp;")
                }
            )
        } else if (playbackError != null) {
            // Ensure user can always exit cleanly when an error overlay is shown
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp)
                    .size(44.dp)
            ) {
                Icon(
                    imageVector = androidx.compose.material.icons.Icons.AutoMirrored.Rounded.ArrowBackIos,
                    contentDescription = if (isFullscreen) "Exit fullscreen" else "Back",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        // "Resumed from 12:34 · Start over" pill for a few seconds when continuing a video.
        var showResume by remember(initialPositionMs) { mutableStateOf(initialPositionMs > 10_000L && !stream.label.contains("Live", true)) }
        LaunchedEffect(initialPositionMs) {
            if (showResume) { delay(6000); showResume = false }
        }
        if (showResume && playbackError == null) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 14.dp, bottom = if (isFullscreen) 86.dp else 64.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.Black.copy(alpha = 0.72f))
                    .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Resumed from ${formatPlayerTime(initialPositionMs)}",
                    color = Color.White,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    "Start over",
                    color = Color.White,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Black),
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(com.example.ui.theme.CinetorRed)
                        .clickable {
                            showResume = false
                            preservedPositionMs = 0L
                            VoiceReplay.tick++
                            exoPlayer?.seekTo(0L)
                            webViewRef?.evaluateJavascript("(function(){var v=document.querySelector('video');if(v)v.currentTime=0;})();", null)
                        }
                        .padding(horizontal = 12.dp, vertical = 5.dp)
                )
            }
        }
    }
}

/**
 * Genuine Chromium Blink HTML5 <video> fallback player.
 * Used automatically when CDN WAFs (such as EdgeNext HTTP 426) reject non-browser TLS/JA3 stacks:
 * loading with baseUrl="https://moviebox01.com/" lets Android System WebView (real Chrome) send
 * authentic Chrome BoringSSL TLS/JA3, HTTP/2 frames, Referer, Sec-Fetch-Dest: video, and Range headers.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun ChromiumFallbackVideoView(
    streamUrl: String,
    referer: String,
    initialPositionMs: Long,
    playbackSpeed: Float,
    onWebViewReady: (WebView?) -> Unit,
    onPlaying: () -> Unit,
    onBuffering: (Boolean) -> Unit,
    onProgress: (Long, Long) -> Unit,
    onError: (String) -> Unit,
    modifier: Modifier = Modifier,
    onTick: (Long, Long, Long, Boolean) -> Unit = { _, _, _, _ -> }
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestOnTick by rememberUpdatedState(onTick)
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val latestOnPlaying by rememberUpdatedState(onPlaying)
    val latestOnBuffering by rememberUpdatedState(onBuffering)
    val latestOnProgress by rememberUpdatedState(onProgress)
    val latestOnError by rememberUpdatedState(onError)

    var holderWebView by remember { mutableStateOf<WebView?>(null) }

    val safeBaseUrl = remember(referer) {
        val trimmed = referer.trim()
        if (trimmed.startsWith("https://")) trimmed else MovieBoxDirectClient.DEFAULT_REFERER
    }

    val htmlContent = remember(streamUrl, initialPositionMs, playbackSpeed) {
        val quotedUrl = JSONObject.quote(streamUrl)
        val startSeconds = (initialPositionMs / 1000.0).coerceAtLeast(0.0)
        """
        <!doctype html>
        <html>
        <head>
          <meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no"/>
          <meta name="referrer" content="unsafe-url"/>
          <style>
            html,body{margin:0;padding:0;width:100%;height:100%;background:#000;overflow:hidden;display:flex;align-items:center;justify-content:center;}
            video{width:100%;height:100%;object-fit:contain;background:#000;}
          </style>
        </head>
        <body>
          <video id="v" autoplay playsinline preload="auto" controlsList="nodownload nofullscreen" disablepictureinpicture referrerpolicy="unsafe-url"></video>
          <script>
            (function(){
              var v = document.getElementById('v');
              var started = false;
              var lastSent = 0;
              v.src = $quotedUrl;
              v.playbackRate = $playbackSpeed;
              v.addEventListener('loadedmetadata', function(){
                if ($startSeconds > 1 && v.duration > $startSeconds) {
                  try { v.currentTime = $startSeconds; } catch(e){}
                }
                v.play().catch(function(){});
              });
              v.addEventListener('playing', function(){
                started = true;
                if (window.CinedorBridge) CinedorBridge.onPlaying();
              });
              v.addEventListener('canplay', function(){
                if (window.CinedorBridge) CinedorBridge.onBuffering(false);
              });
              v.addEventListener('waiting', function(){
                if (window.CinedorBridge) CinedorBridge.onBuffering(true);
              });
              v.addEventListener('timeupdate', function(){
                var now = Date.now();
                if (now - lastSent > 8000 && v.duration > 0) {
                  lastSent = now;
                  if (window.CinedorBridge) CinedorBridge.onProgress(Math.floor(v.currentTime*1000), Math.floor(v.duration*1000));
                }
              });
              setInterval(function(){
                if (!window.CinedorBridge) return;
                var buf = 0;
                try { if (v.buffered.length > 0) buf = v.buffered.end(v.buffered.length - 1); } catch(e){}
                var dur = isFinite(v.duration) ? v.duration : 0;
                CinedorBridge.onTick(Math.floor(v.currentTime*1000), Math.floor(dur*1000), Math.floor(buf*1000), !v.paused && !v.ended);
              }, 500);
              v.addEventListener('error', function(){
                var code = v.error ? v.error.code : 0;
                if (window.CinedorBridge) CinedorBridge.onError('media_err_' + code);
              });
              v.play().catch(function(){});
              setTimeout(function(){
                if (!started && v.readyState < 2 && window.CinedorBridge) {
                  CinedorBridge.onBuffering(false);
                }
              }, 12000);
            })();
          </script>
        </body>
        </html>
        """.trimIndent()
    }

    DisposableEffect(lifecycleOwner, holderWebView) {
        val observer = LifecycleEventObserver { _, event ->
            val wv = holderWebView ?: return@LifecycleEventObserver
            when (event) {
                Lifecycle.Event.ON_PAUSE -> {
                    wv.evaluateJavascript("var v=document.getElementById('v');if(v){v.pause();}", null)
                    wv.onPause()
                }
                Lifecycle.Event.ON_RESUME -> wv.onResume()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    AndroidView(
        factory = { ctx ->
            WebView(ctx).apply {
                setBackgroundColor(android.graphics.Color.BLACK)
                keepScreenOn = true
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = false
                    mediaPlaybackRequiresUserGesture = false
                    mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                    allowFileAccess = false
                    allowContentAccess = false
                    userAgentString = MovieBoxDirectClient.CHROME_USER_AGENT
                }
                webChromeClient = WebChromeClient()
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = true
                }
                addJavascriptInterface(
                    object {
                        @JavascriptInterface
                        fun onPlaying() {
                            mainHandler.post { latestOnPlaying() }
                        }

                        @JavascriptInterface
                        fun onBuffering(buffering: Boolean) {
                            mainHandler.post { latestOnBuffering(buffering) }
                        }

                        @JavascriptInterface
                        fun onProgress(posMs: Long, durMs: Long) {
                            mainHandler.post { latestOnProgress(posMs, durMs) }
                        }

                        @JavascriptInterface
                        fun onTick(posMs: Long, durMs: Long, bufMs: Long, playing: Boolean) {
                            mainHandler.post { latestOnTick(posMs, durMs, bufMs, playing) }
                        }

                        @JavascriptInterface
                        fun onError(detail: String) {
                            mainHandler.post { latestOnError(detail) }
                        }
                    },
                    "CinedorBridge"
                )
                tag = streamUrl
                loadDataWithBaseURL(safeBaseUrl, htmlContent, "text/html", "utf-8", null)
                holderWebView = this
                onWebViewReady(this)
            }
        },
        update = { wv ->
            if (wv.tag != streamUrl) {
                wv.tag = streamUrl
                wv.loadDataWithBaseURL(safeBaseUrl, htmlContent, "text/html", "utf-8", null)
            }
        },
        onRelease = { wv ->
            onWebViewReady(null)
            holderWebView = null
            wv.stopLoading()
            wv.removeJavascriptInterface("CinedorBridge")
            wv.loadUrl("about:blank")
            wv.destroy()
        },
        modifier = modifier
    )
}


/** Height of the black strip under the video in the small (portrait) player. */
val PORTRAIT_CONTROLS_STRIP = 0.dp


/** Counts "back to the start" jumps, so the voice line is said again (not on a small skip). */
object VoiceReplay {
    /** True once the viewer moved the video (seek bar, skip, tap on the bar) since it started. */
    @Volatile var seeked = false
    var tick by androidx.compose.runtime.mutableIntStateOf(0)
    fun onSeek(fromMs: Long, toMs: Long, durationMs: Long = 0L) {
        // The voice follows the video position on its own (CinedorVoiceSync): nothing to do here.
    }
}

/** Links whose sound this phone couldn't play, so they aren't picked again this session. */
internal object SilentStreams {
    val urls: MutableSet<String> = java.util.Collections.synchronizedSet(mutableSetOf())
}
