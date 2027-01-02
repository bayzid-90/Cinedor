package com.example.tv.ui

import android.net.Uri
import android.view.View
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsManifest
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import com.example.data.model.CaptionTrack
import com.example.data.model.StreamOption
import com.example.data.remote.StreamHttp
import com.example.data.remote.TvOrder
import com.example.data.remote.SubtitleServer
import com.example.tv.BanglaMaker
import com.example.tv.BanglaTranslator
import com.example.tv.MoreLinks
import com.example.tv.PlayRequest
import com.example.tv.TvSubtitles
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import com.example.data.remote.TitleVersions
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import kotlinx.coroutines.delay

/**
 * Full-screen player for the remote: OK shows the controls / pauses, left-right seeks,
 * Back closes. If a stream fails, the next quality/server in the list is tried automatically.
 */
@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(
    req: PlayRequest,
    onProgress: (positionMs: Long, durationMs: Long) -> Unit,
    onClose: () -> Unit,
    onControlsVisible: (Boolean) -> Unit = {},
    channelInput: String = "",
    channelBanner: String? = null,
    menuOpen: Boolean = false,
    onMenu: (Boolean) -> Unit = {},
    onNext: (() -> Unit)? = null,
    more: MoreLinks = MoreLinks(),
    nextLabel: String = "",
    onRetry: ((positionMs: Long) -> Unit)? = null,
    findSubtitles: suspend (PlayRequest) -> List<CaptionTrack> = { emptyList() }
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // The other servers' links come in while the first one plays; that one keeps playing.
    val streams = remember(req, more.streams) { (req.streams + more.streams).distinctBy { it.url } }
    // The subtitle server's files for this very film or episode. Null = still being asked.
    var online by remember(req) { mutableStateOf<List<CaptionTrack>?>(if (req.isLive || req.item == null) emptyList() else null) }
    LaunchedEffect(req) {
        if (online != null) return@LaunchedEffect
        delay(2_000) // The video gets the internet to itself while it starts.
        online = findSubtitles(req)
    }
    val captions = remember(req, more.captions, online) { (req.captions + more.captions + online.orEmpty()).filter { it.url.isNotBlank() }.distinctBy { if (TvSubtitles.isBangla(it.language, it.label)) it.url else TvSubtitles.nameOf(it.language, it.label) } }
    var currentUrl by remember(req) { mutableStateOf(req.streams.first().url) }
    var error by remember(req) { mutableStateOf<String?>(null) }
    var resumeAt by remember(req) { mutableStateOf(req.startPositionMs) }
    val stream: StreamOption = streams.firstOrNull { it.url == currentUrl } ?: req.streams.first()
    val failed = remember(req) { mutableStateListOf<String>() }
    // The link that played has failed and no other is here yet: the servers still being asked may bring one.
    var waiting by remember(req) { mutableStateOf(false) }

    // Subtitles: a file beside the video ([sub]), or one inside it in [textLang]; both null = off.
    // Like the sound, the choice goes on to the next episode.
    var sub by remember(req) { mutableStateOf<CaptionTrack?>(null) }
    var textLang by remember { mutableStateOf<String?>(null) }
    var wantBangla by remember { mutableStateOf(false) }
    var aiProgress by remember(req) { mutableStateOf<Float?>(null) }
    var aiJob by remember(req) { mutableStateOf<Job?>(null) }
    // Bangla being made: from a file ([maker]), or line by line from the subtitle inside the video ([aiInside]).
    var maker by remember(req) { mutableStateOf<BanglaMaker?>(null) }
    var aiInside by remember(req, currentUrl) { mutableStateOf<TextTrack?>(null) }
    var aiLine by remember(req) { mutableStateOf<String?>(null) }
    var aiError by remember(req) { mutableStateOf<String?>(null) }
    val textTracks = remember(req, currentUrl) { mutableStateListOf<TextTrack>() }
    val soundTracks = remember(req, currentUrl) { mutableStateListOf<SoundTrack>() }
    var soundLang by remember { mutableStateOf<String?>(null) }
    var speed by remember { mutableStateOf(1f) }

    fun mediaItem(): MediaItem {
        val builder = MediaItem.Builder().setUri(Uri.parse(stream.url))
        // A file with many episodes: only this episode's part of it plays.
        com.example.data.remote.FilePart.of(stream.url)?.let { p ->
            builder.setClippingConfiguration(MediaItem.ClippingConfiguration.Builder().setStartPositionMs(p.startMs)
                .setEndPositionMs(if (p.endMs > 0) p.endMs else androidx.media3.common.C.TIME_END_OF_SOURCE).build())
        }
        when {
            stream.url.contains(".m3u8", true) || stream.format.equals("HLS", true) ->
                builder.setMimeType(MimeTypes.APPLICATION_M3U8)
            stream.url.contains(".mpd", true) -> builder.setMimeType(MimeTypes.APPLICATION_MPD)
        }
        sub?.let { cap ->
            val hint = (cap.url + " " + cap.label).lowercase()
            val mime = when {
                hint.contains(".vtt") -> MimeTypes.TEXT_VTT
                hint.contains(".ass") || hint.contains(".ssa") -> MimeTypes.TEXT_SSA
                else -> MimeTypes.APPLICATION_SUBRIP
            }
            builder.setSubtitleConfigurations(listOf(
                MediaItem.SubtitleConfiguration.Builder(Uri.parse(cap.url)).setMimeType(mime)
                    .setLanguage(cap.language).setLabel(cap.label.ifBlank { cap.language }).setId(SIDE_SUB)
                    .setSelectionFlags(C.SELECTION_FLAG_DEFAULT).build()
            ))
        }
        return builder.build()
    }

    val player = remember(req, currentUrl) {
        val headers = StreamHttp.requestHeaders(stream)
        val http = OkHttpDataSource.Factory(StreamHttp.client)
            .setUserAgent(StreamHttp.userAgent(stream))
            .setDefaultRequestProperties(headers)
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(30_000, 120_000, 1_500, 3_000)
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(DefaultDataSource.Factory(context, com.example.data.remote.WholeFile.Factory(http))).apply { if (!req.isLive) setLoadErrorHandlingPolicy(quickRefusal) })
            .setLoadControl(loadControl)
            .build()
            .apply {
                setMediaItem(mediaItem())
                if (!req.isLive) trackSelectionParameters = subtitleRule(trackSelectionParameters, sub != null, textLang)
                soundLang?.let { trackSelectionParameters = trackSelectionParameters.buildUpon().setPreferredAudioLanguage(it).build() }
                if (!req.isLive) setPlaybackSpeed(speed)
                if (!req.isLive && resumeAt > 0L) seekTo(resumeAt)
                playWhenReady = true
                prepare()
            }
    }

    /** This link is no good: the next one takes over from the same place, by itself. */
    val next by rememberUpdatedState { message: String ->
        if (!req.isLive) resumeAt = player.currentPosition.coerceAtLeast(resumeAt)
        if (currentUrl !in failed) failed += currentUrl
        val other = streams.firstOrNull { it.url !in failed }
        when {
            other != null -> currentUrl = other.url
            !more.done -> waiting = true
            else -> error = message
        }
    }
    LaunchedEffect(waiting, more) {
        if (!waiting) return@LaunchedEffect
        val other = streams.firstOrNull { it.url !in failed }
        if (other != null) { waiting = false; currentUrl = other.url }
        else if (more.done) { waiting = false; error = NO_VIDEO }
    }
    val goNext by rememberUpdatedState(onNext?.takeIf { nextLabel.isNotBlank() })

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                // Instead of a video some servers send a short clip of their own ("update our app"): never shown.
                if ((state == Player.STATE_READY || state == Player.STATE_ENDED) && !req.isLive && req.item != null && player.duration in 1 until TvOrder.SHORTEST_MS) {
                    resumeAt = req.startPositionMs
                    player.clearMediaItems()
                    next(NO_VIDEO)
                    return
                }
                // A series: the next episode starts by itself when this one ends.
                if (state == Player.STATE_ENDED && !req.isLive) goNext?.invoke()
            }

            override fun onTracksChanged(tracks: Tracks) {
                soundTracks.clear()
                tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }.forEach { g ->
                    // (One group = one sound; the sizes in it are the player's own choice.)
                    val f = g.getTrackFormat(0)
                    val lang = f.language.orEmpty().takeIf { it != "und" }.orEmpty()
                    val name = f.label?.takeIf { it.isNotBlank() } ?: if (lang.isBlank()) "Audio ${soundTracks.size + 1}" else TvSubtitles.nameOf(lang, "")
                    if (g.isSupported) soundTracks += SoundTrack(g.mediaTrackGroup, lang, name, g.isSelected)
                }
                textTracks.clear()
                tracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }.forEach { g ->
                    for (i in 0 until g.length) {
                        val f = g.getTrackFormat(i)
                        // (A side file's id may come back as "1:side".) Captions nobody declared have no name to show.
                        if (f.id.orEmpty().endsWith(SIDE_SUB)) {
                            // The chosen file is shown, also when the video has a subtitle of its own that is on by default.
                            if (sub != null && !g.isTrackSelected(i)) player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                                .setOverrideForType(TrackSelectionOverride(g.mediaTrackGroup, i)).build()
                            continue
                        }
                        if (f.language == null && f.label == null) continue
                        textTracks += TextTrack(g.mediaTrackGroup, i, f.language.orEmpty(), f.label.orEmpty())
                    }
                }
            }

            override fun onPlayerError(e: PlaybackException) =
                next("This video can't be played right now (${e.errorCodeName}). Try another title or server.")
        }
        player.addListener(listener)
        onDispose {
            if (!req.isLive && player.duration >= TvOrder.SHORTEST_MS) onProgress(player.currentPosition, player.duration)
            player.removeListener(listener)
            player.release()
        }
    }

    // A server that answers but sends nothing for a long while gives way to the next one (twice at most:
    // with a slow line every link is slow).
    var slow by remember(req) { mutableIntStateOf(0) }
    LaunchedEffect(player) {
        if (req.isLive || slow >= 2) return@LaunchedEffect
        delay(14_000)
        if (player.playbackState == Player.STATE_BUFFERING && player.totalBufferedDuration <= 0L && streams.any { it.url !in failed && it.url != currentUrl }) {
            slow += 1
            next(NO_VIDEO)
        }
    }

    // ---- Subtitles
    fun stopAi() { aiJob?.cancel(); aiJob = null; maker = null; aiInside = null; aiLine = null; aiProgress = null }
    fun showSubtitle(file: CaptionTrack?, inside: TextTrack?) {
        sub = file
        textLang = inside?.language?.takeIf { it.isNotBlank() }
        val at = player.currentPosition
        var rule = subtitleRule(player.trackSelectionParameters, file != null, textLang)
        if (inside != null) rule = rule.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            .setOverrideForType(TrackSelectionOverride(inside.group, inside.index)).build()
        player.trackSelectionParameters = rule
        if (file != null) {
            player.setMediaItem(mediaItem(), at)
            player.prepare()
        }
    }

    val headers = remember(stream) { StreamHttp.requestHeaders(stream) + ("User-Agent" to StreamHttp.userAgent(stream)) }
    fun fileOf(tr: TextTrack): String? = (player.currentManifest as? HlsManifest)?.multivariantPlaylist?.subtitles
        ?.firstOrNull { it.name == tr.label || it.format.language == tr.language }?.url?.toString()

    // A Bangla subtitle is offered once its file is seen to have lines in it (some servers list an empty one).
    val goodBangla = remember(req) { mutableStateListOf<String>() }
    val badBangla = remember(req) { mutableSetOf<String>() }
    LaunchedEffect(textTracks.toList(), captions) {
        if (req.isLive) return@LaunchedEffect
        val long = player.duration
        captions.filter { TvSubtitles.isBangla(it.language, it.label) && it.url !in goodBangla && it.url !in badBangla }.forEach { c ->
            val h = if (c.url.substringAfter("//").substringBefore('/') == stream.url.substringAfter("//").substringBefore('/')) headers else emptyMap()
            val text = TvSubtitles.read(c.url, h) ?: return@forEach
            val good = TvSubtitles.hasLines(text) && (!SubtitleServer.isOurs(c) || TvSubtitles.isInBangla(text) && TvSubtitles.fits(text, long))
            if (good) goodBangla += c.url else badBangla += c.url
        }
        textTracks.toList().filter { TvSubtitles.isBangla(it.language, it.label) }.forEach { tr ->
            val key = currentUrl + tr.label
            if (key in goodBangla) return@forEach
            val url = fileOf(tr)
            // Inside a plain file it can't be looked at: it is trusted.
            if (url == null || TvSubtitles.read(url, headers)?.let(TvSubtitles::hasLines) == true) goodBangla += key
        }
    }
    val inside = textTracks.filter { !TvSubtitles.isBangla(it.language, it.label) || currentUrl + it.label in goodBangla }
    val beside = captions.filter { !TvSubtitles.isBangla(it.language, it.label) || it.url in goodBangla }
    val hasBangla = inside.any { TvSubtitles.isBangla(it.language, it.label) } || beside.any { TvSubtitles.isBangla(it.language, it.label) }

    /** What Bangla can be made from, best first: the files that belong to this very video, then the subtitle server's. English before the rest. */
    class AiSource(val url: String, val language: String, val headers: Map<String, String>, val ours: Boolean)
    fun aiFiles(): List<AiSource> {
        fun code(l: String, n: String) = if (TvSubtitles.isEnglish(l, n)) "en" else BanglaMaker.languageOf(l, n)
        val a = inside.mapNotNull { tr -> val u = fileOf(tr); val c = code(tr.language, tr.label); if (u == null || c == null || c == "bn") null else AiSource(u, c, headers, false) }
        val b = captions.mapNotNull { c -> val l = code(c.language, c.label); if (l == null || l == "bn") null else AiSource(c.url, l, emptyMap(), SubtitleServer.isOurs(c)) }
        return (a + b).sortedBy { (if (it.ours) 1 else 0) + (if (it.language == "en") 0 else 2) }
    }
    /** A subtitle inside the file itself: it can't be read ahead, its lines are translated as they come. */
    fun aiTrack(): TextTrack? = inside.filter { fileOf(it) == null }.let { l -> l.firstOrNull { TvSubtitles.isEnglish(it.language, it.label) } ?: l.firstOrNull { BanglaMaker.languageOf(it.language, it.label).let { c -> c != null && c != "bn" } } }
    val aiOn = maker != null || aiInside != null

    suspend fun fromFile(s: AiSource): Boolean {
        val long = player.duration
        val text = TvSubtitles.read(s.url, s.headers)?.takeIf { TvSubtitles.hasLines(it) && (!s.ours || TvSubtitles.fits(it, long)) } ?: return false
        val m = BanglaMaker(BanglaMaker.parse(text), BanglaMaker.cacheFile(context, text))
        val t = BanglaTranslator(s.language)
        try {
            t.prepare()
            showSubtitle(null, null)
            maker = m
            m.run({ player.currentPosition }, { aiProgress = it }, t::say)
        } finally { t.close() }
        return true
    }
    fun makeBangla() {
        if (aiProgress != null || aiOn) return
        wantBangla = true; aiError = null; aiProgress = 0f
        aiJob = scope.launch {
            try {
                val files = aiFiles(); val track = aiTrack()
                val own = files.filter { !it.ours }; val ours = files.filter { it.ours }
                var made = false
                for (s in own) { made = fromFile(s); if (made) break }
                if (!made && track != null) {
                    val code = if (TvSubtitles.isEnglish(track.language, track.label)) "en" else BanglaMaker.languageOf(track.language, track.label)!!
                    BanglaTranslator(code).let { t -> try { t.prepare() } finally { t.close() } }
                    showSubtitle(null, track); aiInside = track; made = true
                }
                if (!made) for (s in ours) { made = fromFile(s); if (made) break }
                if (!made) throw IllegalStateException("empty")
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                wantBangla = false; maker = null; aiInside = null
                aiError = "Couldn't make Bangla subtitles. Check the internet and try again."
            }
            aiProgress = null
        }
    }
    LaunchedEffect(maker) {
        val m = maker ?: return@LaunchedEffect
        while (true) { aiLine = m.at(player.currentPosition); delay(100) }
    }
    DisposableEffect(player, aiInside) {
        val track = aiInside ?: return@DisposableEffect onDispose {}
        val t = BanglaTranslator(if (TvSubtitles.isEnglish(track.language, track.label)) "en" else BanglaMaker.languageOf(track.language, track.label) ?: "en")
        var job: Job? = null
        val l = object : Player.Listener {
            override fun onCues(group: androidx.media3.common.text.CueGroup) {
                job?.cancel()
                val said = BanglaMaker.clean(group.cues.joinToString(" ") { it.text?.toString().orEmpty() })
                if (said.isBlank()) aiLine = null
                else job = scope.launch { aiLine = try { t.say(said) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { said } }
            }
        }
        player.addListener(l)
        onDispose { player.removeListener(l); job?.cancel(); aiLine = null; t.close() }
    }
    /** A Bangla subtitle somebody made. */
    fun pickBangla(file: CaptionTrack?, track: TextTrack?) { stopAi(); wantBangla = true; showSubtitle(file, track) }
    // Bangla was on in the last episode (or before the video changed its server): this one gets it too, once its subtitles are known.
    LaunchedEffect(req, player, inside.size, beside.size, more.done, online) {
        if (!wantBangla || sub != null || aiOn || aiProgress != null || req.isLive || !more.done || online == null) return@LaunchedEffect
        delay(1_500)
        val file = beside.firstOrNull { TvSubtitles.isBangla(it.language, it.label) }; val track = inside.firstOrNull { TvSubtitles.isBangla(it.language, it.label) }
        if (track != null) pickBangla(null, track) else if (file != null) pickBangla(file, null) else if (aiFiles().isNotEmpty() || aiTrack() != null) makeBangla()
    }

    // Every video's first 3.5 seconds play silent (sites put a voice line there). Live channels keep their sound.
    LaunchedEffect(player) {
        if (req.isLive) return@LaunchedEffect
        while (true) {
            val v = if (player.currentPosition < 3_500L && !player.isCurrentMediaItemLive) 0f else 1f
            if (player.volume != v) player.volume = v
            delay(50)
        }
    }

    // Save the position every 15 s so Continue Watching is right even if the TV is switched off.
    LaunchedEffect(player) {
        while (true) {
            delay(15_000)
            if (!req.isLive && player.duration > 0 && player.duration != C.TIME_UNSET) {
                onProgress(player.currentPosition, player.duration)
            }
        }
    }

    BackHandler(onBack = onClose)
    BackHandler(enabled = menuOpen) { onMenu(false) }
    var controlsShown by remember { mutableStateOf(true) }
    var touchedAt by remember { mutableStateOf(0L) }
    var playing by remember(player) { mutableStateOf(true) }
    var menuPage by remember { mutableIntStateOf(PAGE_QUALITY) }
    val seek = rememberSeek(player, controlsShown && !req.isLive)
    val screenFocus = remember { FocusRequester() }
    val playFocus = remember { FocusRequester() }
    val lineFocus = remember { FocusRequester() }
    // Which control gets the remote when the bar comes up.
    var toLine by remember { mutableStateOf(false) }
    var usedKey by remember { mutableStateOf<Key?>(null) }
    val keys = usingKeys()

    fun showControls(line: Boolean = false) { toLine = line; controlsShown = true; touchedAt = System.nanoTime() }
    fun playPause() { if (player.playWhenReady) player.pause() else player.play(); showControls() }
    DisposableEffect(player) {
        val l = object : Player.Listener { override fun onPlayWhenReadyChanged(on: Boolean, reason: Int) { playing = on } }
        player.addListener(l)
        onDispose { player.removeListener(l) }
    }
    LaunchedEffect(controlsShown) { onControlsVisible(controlsShown) }
    LaunchedEffect(controlsShown, touchedAt, playing, menuOpen) {
        if (menuOpen) controlsShown = false
        else if (controlsShown && playing) { delay(4_500); controlsShown = false }
    }
    LaunchedEffect(controlsShown, menuOpen, error == null, keys, player) {
        if (menuOpen || error != null) return@LaunchedEffect
        if (controlsShown && keys) (if (toLine) lineFocus else playFocus).focusSoon() else screenFocus.focusSoon()
    }

    /** The remote's keys while the bar is hidden, and its play / pause / jump keys always. */
    fun onKey(e: androidx.compose.ui.input.key.KeyEvent): Boolean {
        if (e.type == KeyEventType.KeyUp) return (usedKey == e.key).also { if (it) usedKey = null }
        if (error != null || e.type != KeyEventType.KeyDown) return false
        val used = when (e.key) {
            Key.MediaPlayPause, Key.HeadsetHook -> { playPause(); true }
            Key.MediaPlay -> { player.play(); true }
            Key.MediaPause, Key.MediaStop -> { player.pause(); showControls(); true }
            Key.MediaFastForward -> { if (!req.isLive) { seek.by(30_000L); showControls(true) }; true }
            Key.MediaRewind -> { if (!req.isLive) { seek.by(-30_000L); showControls(true) }; true }
            Key.MediaNext -> { goNext?.invoke(); goNext != null }
            else -> if (menuOpen || controlsShown) { touchedAt = System.nanoTime(); false } else when (e.key) {
                Key.DirectionCenter, Key.Enter, Key.NumPadEnter, Key.Spacebar -> { showControls(); true }
                Key.DirectionLeft, Key.DirectionRight -> {
                    if (!req.isLive) seek.by(if (e.key == Key.DirectionLeft) -10_000L else 10_000L)
                    showControls(!req.isLive); true
                }
                Key.DirectionDown -> { showControls(); true }
                else -> false
            }
        }
        if (used) usedKey = e.key
        return used
    }

    Box(Modifier.fillMaxSize().background(Color.Black).onPreviewKeyEvent(::onKey)) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                    keepScreenOn = true
                    isFocusable = false
                    descendantFocusability = android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS
                }
            },
            update = { view ->
                view.player = player
                // The Bangla line stands in for the one it is made from.
                view.subtitleView?.visibility = if (aiOn) android.view.View.INVISIBLE else android.view.View.VISIBLE
            },
            modifier = Modifier.fillMaxSize()
        )
        aiLine?.takeIf { aiOn && it.isNotBlank() && error == null }?.let { BanglaLine(it, Modifier.align(Alignment.BottomCenter)) }
        // Touch: a tap shows or hides the bar. Mouse: moving the pointer shows it.
        Box(
            Modifier.fillMaxSize().focusRequester(screenFocus).focusable()
                .pointerInput(menuOpen) { detectTapGestures { if (menuOpen) onMenu(false) else if (controlsShown) controlsShown = false else showControls() } }
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val ev = awaitPointerEvent()
                            if (ev.type == PointerEventType.Move && ev.changes.any { it.type == PointerType.Mouse }) showControls()
                        }
                    }
                }
        )
        // Live TV: the channel number being typed (big, top right) and the channel banner after a change.
        if (channelInput.isNotEmpty()) {
            Text(
                channelInput,
                color = Color.White,
                fontFamily = Outfit,
                fontSize = 64.sp,
                lineHeight = 70.sp,
                modifier = Modifier.align(Alignment.TopEnd).padding(40.dp)
                    .darkGlass(RoundedCornerShape(24.dp))
                    .padding(horizontal = 24.dp, vertical = 8.dp)
            )
        }
        channelBanner?.let { b ->
            Text(
                b,
                color = Color.White,
                fontSize = 22.sp,
                modifier = Modifier.align(Alignment.BottomStart).padding(40.dp)
                    .darkGlass(RoundedCornerShape(50))
                    .padding(horizontal = 18.dp, vertical = 8.dp)
            )
        }
        if ((controlsShown || menuOpen) && error == null) {
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.62f), 0.26f to Color.Transparent, 0.6f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.55f))))
            Row(Modifier.align(Alignment.TopStart).padding(horizontal = 36.dp, vertical = 26.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                TvButton("", onClick = onClose, icon = TvIcons.Back, primary = false, label = "Back")
                Column(Modifier.fillMaxWidth(if (menuOpen) 0.55f else 1f)) {
                    Text((if (req.channelNumber > 0) "${req.channelNumber}  ·  " else "") + req.title, color = Color.White, fontFamily = Outfit, fontSize = 19.sp, lineHeight = 24.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    if (!req.isLive) Text(streamName(stream), color = TvColors.TextDim, fontSize = 12.sp, lineHeight = 16.sp)
                }
            }
        }
        if (controlsShown && error == null && !menuOpen) {
            fun open(page: Int) { menuPage = page; onMenu(true) }
            PlayerControls(
                seek = seek, playing = playing, live = req.isLive, onPlayPause = ::playPause, playFocus = playFocus, lineFocus = lineFocus,
                onAudio = if (soundTracks.size > 1 && !req.isLive) ({ open(PAGE_AUDIO) }) else null,
                onQuality = { open(PAGE_QUALITY) }, onSubtitles = { open(PAGE_SUBTITLES) },
                speed = speed, onSpeed = { speed = SPEEDS[(SPEEDS.indexOf(speed) + 1) % SPEEDS.size]; player.setPlaybackSpeed(speed) },
                onNext = goNext, modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = 36.dp, vertical = 28.dp)
            )
        }
        if (menuOpen && !req.isLive && error == null) {
            PlayerOptions(
                streams = streams,
                current = stream,
                loading = !more.done,
                onPick = { s ->
                    if (s.url != currentUrl) {
                        resumeAt = player.currentPosition.coerceAtLeast(0L)
                        failed.remove(s.url)
                        currentUrl = s.url
                    }
                    onMenu(false)
                },
                subtitles = buildList {
                    val on = if (aiOn) "ai" else if (sub != null) "f" + sub!!.url else textLang?.let { "t$it" } ?: "off"
                    add(SubtitleRow("Off", on == "off") { wantBangla = false; stopAi(); showSubtitle(null, null); onMenu(false) })
                    val rows = beside.map { c -> val bn = TvSubtitles.isBangla(c.language, c.label); bn to SubtitleRow(TvSubtitles.nameOf(c.language, c.label), on == "f" + c.url) { if (bn) pickBangla(c, null) else { wantBangla = false; stopAi(); showSubtitle(c, null) }; onMenu(false) } } +
                        inside.map { tr -> val bn = TvSubtitles.isBangla(tr.language, tr.label); bn to SubtitleRow(TvSubtitles.nameOf(tr.language, tr.label), sub == null && on == "t" + tr.language) { if (bn) pickBangla(null, tr) else { wantBangla = false; stopAi(); showSubtitle(null, tr) }; onMenu(false) } }
                    // More than one Bangla: another may fit this copy of the film better.
                    rows.filter { it.first }.map { it.second }.take(3).forEachIndexed { i, r -> add(if (i == 0) r else SubtitleRow("${r.name} ${"০১২৩"[i + 1]}", r.on, r.pick)) }
                    if (aiOn || aiFiles().isNotEmpty() || aiTrack() != null) add(SubtitleRow(
                        aiProgress?.let { "বাংলা (AI)  ·  ${(it * 100).toInt()}%" } ?: "বাংলা (AI)", aiOn
                    ) { if (!aiOn && aiProgress == null) { stopAi(); makeBangla() }; if (aiOn) onMenu(false) })
                    addAll(rows.filterNot { it.first }.map { it.second }.distinctBy { it.name.lowercase() })
                },
                note = aiError ?: if (aiProgress != null && !aiOn) "Getting Bangla ready. The first time takes longer; the video goes on meanwhile."
                    else if (online == null && captions.isEmpty() && inside.isEmpty()) "Looking for subtitles…" else null,
                onNext = onNext?.takeIf { nextLabel.isNotBlank() }?.let { n -> { onMenu(false); n() } },
                nextLabel = nextLabel,
                sounds = soundTracks.toList(),
                onSound = { s ->
                    soundLang = s.language.ifBlank { null }
                    player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().setPreferredAudioLanguage(soundLang)
                        .setOverrideForType(TrackSelectionOverride(s.group, (0 until s.group.length).toList())).build()
                    onMenu(false)
                },
                page = menuPage, onPage = { menuPage = it },
                modifier = Modifier.align(Alignment.CenterEnd)
            )
        }
        // Bangla being made, with the panel closed.
        if (aiProgress != null && !menuOpen && error == null) {
            Text(
                "বাংলা (AI)  ·  ${((aiProgress ?: 0f) * 100).toInt()}%",
                color = Color.White, fontSize = 14.sp,
                modifier = Modifier.align(Alignment.TopCenter).padding(24.dp)
                    .darkGlass(RoundedCornerShape(50))
                    .padding(horizontal = 16.dp, vertical = 6.dp)
            )
        }
        if (waiting) {
            Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                androidx.compose.material3.CircularProgressIndicator(color = TvColors.Accent)
                Spacer(Modifier.height(14.dp))
                Text("Looking on the other servers…", color = Color.White, fontSize = 15.sp)
            }
        }
        error?.let { msg ->
            val backFocus = remember { FocusRequester() }
            LaunchedEffect(msg) { backFocus.focusSoon() }
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.8f)), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(msg, color = Color.White, fontSize = 16.sp, lineHeight = 24.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.padding(32.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        if (onRetry != null && req.item != null) TvButton("Try again", onClick = { onRetry(resumeAt) })
                        TvButton("Back", onClick = onClose, focusRequester = backFocus, primary = onRetry == null || req.item == null)
                    }
                }
            }
        }
    }
}

/** "1080p · Cinedor 2 · Hindi": what a link is, without the word "Server". */
private fun streamName(s: StreamOption): String {
    val server = com.example.data.remote.QualityPlan.serverOf(s)
    val quality = s.quality.ifBlank { Regex("\\d{3,4}p|4k", RegexOption.IGNORE_CASE).find(s.label)?.value.orEmpty() }.ifBlank { "Auto" }
    return listOfNotNull(
        quality,
        TitleVersions.displayName(server),
        s.audioLanguage.takeIf { it.isNotBlank() }
    ).joinToString("  ·  ")
}

/** 2160 for 4K, 1080 for "1080p" …, 0 when unknown: used to list the best first. */
private fun heightOf(s: StreamOption): Int {
    val t = s.quality + " " + s.label
    if (Regex("4k|2160", RegexOption.IGNORE_CASE).containsMatchIn(t)) return 2160
    return Regex("(\\d{3,4})p", RegexOption.IGNORE_CASE).find(t)?.groupValues?.get(1)?.toIntOrNull() ?: 0
}

private const val SIDE_SUB = "side"

/** A server that says no (busy, gone) is asked once more, not four times: the next link is ready. */
@UnstableApi
private val quickRefusal = object : androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy() {
    override fun getRetryDelayMsFor(info: androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy.LoadErrorInfo): Long =
        if (info.exception is androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException && info.errorCount >= 2) C.TIME_UNSET
        else super.getRetryDelayMsFor(info)
}
private const val NO_VIDEO = "No video for this title on Cinedor right now. Please try again later."

@Composable
internal fun BanglaLine(text: String, modifier: Modifier = Modifier) = Text(
    text, color = Color.White, fontSize = 25.sp, lineHeight = 34.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
    style = androidx.compose.ui.text.TextStyle(shadow = androidx.compose.ui.graphics.Shadow(Color.Black, androidx.compose.ui.geometry.Offset(0f, 2f), 8f)),
    modifier = modifier.padding(bottom = 40.dp).fillMaxWidth(0.8f)
)

/** A subtitle inside the video. */
private class TextTrack(val group: TrackGroup, val index: Int, val language: String, val label: String)

private class SoundTrack(val group: TrackGroup, val language: String, val name: String, val on: Boolean)

private const val PAGE_AUDIO = 0
private const val PAGE_QUALITY = 1
private const val PAGE_SUBTITLES = 2
private val SPEEDS = listOf(1f, 1.25f, 1.5f, 2f, 0.75f)

private class SubtitleRow(val name: String, val on: Boolean, val pick: () -> Unit)

/** Text on or off: [beside] = a file next to the video is chosen, [language] = one inside it. */
private fun subtitleRule(now: TrackSelectionParameters, beside: Boolean, language: String?): TrackSelectionParameters =
    now.buildUpon().clearOverridesOfType(C.TRACK_TYPE_TEXT)
        .setPreferredTextLanguage(if (beside) null else language)
        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !beside && language == null)
        .build()

/** The panel on the right: the next episode, every quality (best first) and every subtitle. */
@Composable
private fun PlayerOptions(
    streams: List<StreamOption>,
    current: StreamOption,
    loading: Boolean,
    onPick: (StreamOption) -> Unit,
    subtitles: List<SubtitleRow>,
    note: String?,
    onNext: (() -> Unit)?,
    nextLabel: String,
    sounds: List<SoundTrack>,
    onSound: (SoundTrack) -> Unit,
    page: Int,
    onPage: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    // Links that read the same (a server's second copy) are one row: the one that plays, else the first.
    val rows = remember(streams, current) {
        streams.groupBy(::streamName).values.map { l -> l.firstOrNull { it.url == current.url } ?: l.first() }.sortedByDescending(::heightOf)
    }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { first.focusSoon() }
    Column(
        modifier
            .padding(24.dp)
            .fillMaxHeight()
            .width(if (sounds.size > 1) 350.dp else 310.dp)
            .darkGlass(RoundedCornerShape(28.dp))
            // A tap between the rows stays here (it doesn't close the panel).
            .pointerInput(Unit) { detectTapGestures { } }
            .padding(start = 18.dp, end = 18.dp, top = 18.dp)
    ) {
        if (onNext != null) {
            TvButton("Next episode  ·  $nextLabel", onClick = onNext, icon = TvIcons.Next, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(14.dp))
        }
        Row(Modifier.fillMaxWidth().glass(RoundedCornerShape(50)).padding(6.dp)) {
            listOfNotNull(
                Triple(PAGE_AUDIO, "Audio", TvIcons.Sound).takeIf { sounds.size > 1 },
                Triple(PAGE_QUALITY, "Quality", TvIcons.Quality), Triple(PAGE_SUBTITLES, "Subtitles", TvIcons.Captions)
            ).forEach { (n, name, icon) ->
                val shape = RoundedCornerShape(50)
                TvFocusBox(onClick = { onPage(n) }, shape = shape, focusedScale = 1f, focusRequester = if (n == page) first else null, modifier = Modifier.weight(1f)) {
                    Row(
                        Modifier.fillMaxWidth().height(34.dp).then(if (n == page) Modifier.redGlass(shape) else Modifier),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
                    ) {
                        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
                        Text(name, color = Color.White, fontSize = 13.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, maxLines = 1)
                    }
                }
            }
        }
        LazyColumn(contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            if (page == PAGE_AUDIO) {
                items(sounds) { s -> OptionRow(s.name, s.on) { onSound(s) } }
            } else if (page == PAGE_QUALITY) {
                items(rows, key = { it.url }) { s -> OptionRow(streamName(s), s.url == current.url) { onPick(s) } }
                if (loading) item { Text("More from the other servers…", color = TvColors.TextDim, fontSize = 13.sp, modifier = Modifier.padding(14.dp)) }
            } else {
                items(subtitles) { s -> OptionRow(s.name, s.on, s.pick) }
                val text = note ?: if (subtitles.size > 1) null else if (loading) "Looking for subtitles…" else "This video has no subtitles."
                if (text != null) item { Text(text, color = TvColors.TextDim, fontSize = 13.sp, lineHeight = 19.sp, modifier = Modifier.padding(14.dp)) }
            }
        }
    }
}

@Composable
private fun OptionRow(text: String, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    TvFocusBox(onClick = onClick, modifier = Modifier.fillMaxWidth(), shape = shape, focusedScale = 1f) {
        Row(
            Modifier.fillMaxWidth().then(if (selected) Modifier.glass(shape) else Modifier).height(38.dp).padding(horizontal = 15.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text, color = TvColors.Text, fontSize = 14.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (selected) Icon(TvIcons.Check, contentDescription = "On", tint = TvColors.Bright, modifier = Modifier.size(18.dp))
        }
    }
}
