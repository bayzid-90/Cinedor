package com.example.ui.components

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import java.util.Locale

/**
 * Says a short line in English when a video starts, e.g. "This video is brought to you by Cinedor."
 * The Admin panel can turn it off, change the words, or give an MP3 link (a recorded or AI voice,
 * which sounds the most real). Without an MP3 the phone's most natural English voice is used.
 */
object CinedorVoice {
    private var tts: TextToSpeech? = null
    private var ready = false
    private var pending: (() -> Unit)? = null
    private var player: MediaPlayer? = null
    private val main = Handler(Looper.getMainLooper())

    /**
     * Speaks the intro once. [onStart] / [onDone] run on the main thread, so the video can be
     * turned down while Cinedor is talking and back up afterwards.
     */
    fun announce(context: Context, onStart: () -> Unit = {}, onDone: () -> Unit = {}, shouldPlay: () -> Boolean = { true }) {
        if (!shouldPlay()) return
        val intro = RemoteConsole.config?.voiceIntro ?: com.example.data.remote.VoiceIntro(enabled = false)
        if (!intro.enabled) return
        if (intro.audioUrl.isNotBlank()) {
            val saved = savedAudio(context, intro.audioUrl)
            if (saved.exists() && saved.length() > 0) playAudio(saved.absolutePath, intro.text, context, onStart, onDone, shouldPlay)
            else {
                playAudio(intro.audioUrl, intro.text, context, onStart, onDone, shouldPlay)
                saveAudioCopy(context.applicationContext, intro.audioUrl, saved)
            }
        } else {
            speak(context.applicationContext, intro.text, onStart, onDone, shouldPlay)
        }
    }

    /**
     * Gets the voice ready at app start (saves the Admin's MP3 on the phone, or starts the phone's
     * voice engine), so the line plays the moment a video starts instead of after a delay.
     */
    fun warmUp(context: Context) {
        val app = context.applicationContext
        val intro = RemoteConsole.config?.voiceIntro ?: com.example.data.remote.VoiceIntro(enabled = false)
        if (!intro.enabled) return
        if (intro.audioUrl.isNotBlank()) {
            val saved = savedAudio(app, intro.audioUrl)
            if (!(saved.exists() && saved.length() > 0)) saveAudioCopy(app, intro.audioUrl, saved)
        }
        // The phone voice is the fallback either way: start its engine now (it takes a second or two).
        main.post {
            if (tts == null) {
                tts = TextToSpeech(app) { status ->
                    if (status == TextToSpeech.SUCCESS) {
                        tts?.let { pickBestVoice(it, allowOnline = online(app)) }
                        ready = true
                        pending?.invoke()
                    }
                    pending = null
                }
            }
        }
    }

    /** Where the Admin's voice MP3 is kept on the phone, so downloaded videos say it offline too. */
    private fun savedAudio(context: Context, url: String) =
        java.io.File(context.filesDir, "voice_intro_" + Integer.toHexString(url.hashCode()) + ".mp3")

    private fun saveAudioCopy(context: Context, url: String, target: java.io.File) {
        Thread {
            runCatching {
                val tmp = java.io.File(target.parentFile, target.name + ".part")
                java.net.URL(url).openStream().use { input -> tmp.outputStream().use { input.copyTo(it) } }
                if (tmp.length() > 0) tmp.renameTo(target)
            }
        }.start()
    }

    private fun online(context: Context): Boolean = runCatching {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    }.getOrDefault(false)

    fun stop() {
        runCatching { tts?.stop() }
        runCatching { player?.release() }
        player = null
        speaking = false
        held = false
    }

    /** How long the voice line is (learned from the MP3; a guess until then). */
    @Volatile var lengthMs = 5_000L
        private set
    @Volatile private var speaking = false

    /** True while the line is loading or being said. */
    fun busy(): Boolean = player != null || speaking

    /** The phone voice is speaking (it can't be paused or moved, so it's left to finish). */
    fun isPhoneVoice(): Boolean = speaking && player == null

    /** Holds the recorded voice while the video is loading, so it doesn't run ahead or get cut. */
    @Volatile private var held = false
    fun hold() { runCatching { player?.takeIf { it.isPlaying }?.let { it.pause(); held = true } } }

    /** Carries on after a hold, at the second the video is at now. */
    fun resumeAt(positionMs: Long) {
        val mp = player ?: return
        if (!held) return
        held = false
        runCatching {
            if (!mp.isPlaying) {
                val d = mp.duration
                if (d > 0 && positionMs < d - 200) { mp.seekTo(positionMs.toInt()); mp.start() }
            }
        }
    }

    /**
     * Says the line in step with the video: it starts at the same second the video is at
     * ([positionNow], read the moment the voice is ready), so the voice always matches the
     * first seconds of the video. The phone voice can't start midway, so it only plays at the very start.
     */
    fun playSynced(context: Context, positionNow: () -> Long, onStart: () -> Unit, onDone: () -> Unit) {
        val intro = RemoteConsole.config?.voiceIntro ?: com.example.data.remote.VoiceIntro(enabled = false)
        if (!intro.enabled) return
        stop()
        val app = context.applicationContext
        if (intro.audioUrl.isBlank()) {
            lengthMs = (intro.text.length * 75L).coerceIn(2_500L, 9_000L)
            if (positionNow() > 800L) return
            speaking = true
            speak(app, intro.text, onStart, { speaking = false; onDone() })
            return
        }
        val saved = savedAudio(app, intro.audioUrl)
        val src = if (saved.exists() && saved.length() > 0) saved.absolutePath else {
            saveAudioCopy(app, intro.audioUrl, saved)
            intro.audioUrl
        }
        val mp = MediaPlayer()
        player = mp
        runCatching {
            mp.setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
            )
            mp.setDataSource(src)
            mp.setOnPreparedListener {
                if (player !== it) { it.release(); return@setOnPreparedListener }
                val len = it.duration.toLong()
                if (len > 0) lengthMs = len
                val off = positionNow()
                if (len > 0 && off >= len - 200) { it.release(); player = null; return@setOnPreparedListener }
                if (off > 150) it.seekTo(off.toInt())
                onStart(); it.start()
            }
            mp.setOnCompletionListener { it.release(); if (player === it) player = null; onDone() }
            mp.setOnErrorListener { m, _, _ ->
                m.release(); if (player === m) player = null
                if (positionNow() <= 800L) { speaking = true; speak(app, intro.text, onStart, { speaking = false; onDone() }) } else onDone()
                true
            }
            mp.prepareAsync()
        }.onFailure {
            mp.release(); player = null
            if (positionNow() <= 800L) { speaking = true; speak(app, intro.text, onStart, { speaking = false; onDone() }) }
        }
    }

    private fun playAudio(url: String, fallbackText: String, context: Context, onStart: () -> Unit, onDone: () -> Unit, shouldPlay: () -> Boolean = { true }) {
        stop()
        val mp = MediaPlayer()
        player = mp
        runCatching {
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            mp.setDataSource(url)
            mp.setOnPreparedListener {
                // Prepared a moment later: if the user already moved the video, stay quiet.
                if (!shouldPlay()) { it.release(); if (player === it) player = null; return@setOnPreparedListener }
                onStart(); it.start()
            }
            mp.setOnCompletionListener { it.release(); if (player === it) player = null; onDone() }
            mp.setOnErrorListener { p, _, _ ->
                p.release()
                if (player === p) player = null
                // The MP3 didn't load: say it with the phone's voice instead.
                speak(context.applicationContext, fallbackText, onStart, onDone, shouldPlay)
                true
            }
            mp.prepareAsync()
        }.onFailure {
            mp.release()
            player = null
            speak(context.applicationContext, fallbackText, onStart, onDone, shouldPlay)
        }
    }

    private fun speak(context: Context, text: String, onStart: () -> Unit, onDone: () -> Unit, shouldPlay: () -> Boolean = { true }) {
        val say = say@{
            if (!shouldPlay()) return@say Unit
            tts?.let { t ->
                t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) { main.post(onStart) }
                    override fun onDone(utteranceId: String?) { main.post(onDone) }
                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        // The online voice failed (e.g. no internet): say it again with a phone voice.
                        if (utteranceId == "cinedor_intro") main.post {
                            pickBestVoice(t, allowOnline = false)
                            t.speak(spoken(text), TextToSpeech.QUEUE_FLUSH, null, "cinedor_intro_offline")
                        } else main.post(onDone)
                    }
                })
                pickBestVoice(t, allowOnline = online(context))
                t.speak(spoken(text), TextToSpeech.QUEUE_FLUSH, null, "cinedor_intro")
            }
            Unit
        }
        if (tts != null && ready) { say(); return }
        pending = say
        if (tts == null) {
            tts = TextToSpeech(context) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    tts?.let { pickBestVoice(it, allowOnline = online(context)) }
                    ready = true
                    pending?.invoke()
                }
                pending = null
            }
        }
    }

    /**
     * How the line is read: web addresses are said clearly ("Cinedor dot vercel dot app")
     * with short pauses, instead of being run together.
     */
    private fun spoken(text: String): String =
        text.replace(Regex("(?i)\\b([a-z0-9-]+)\\.(vercel)\\.(app)\\b")) { m ->
            "${m.groupValues[1]} dot ${m.groupValues[2]} dot ${m.groupValues[3]}"
        }.replace(Regex("(?i)\\b([a-z0-9-]+)\\.(com|net|org|app|xyz|in|bd|io)\\b")) { m ->
            "${m.groupValues[1]} dot ${m.groupValues[2]}"
        }.replace(Regex("(?i)\\bfrom\\b"), "from,")

    /** The most natural English voice on the phone (high-quality / online voices sound real). */
    private fun pickBestVoice(t: TextToSpeech, allowOnline: Boolean = true) {
        runCatching {
            t.language = Locale.US
            val voices = t.voices.orEmpty().filter { v ->
                v.locale.language == "en" && !v.features.orEmpty().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) &&
                    (allowOnline || !v.isNetworkConnectionRequired)
            }
            val best = voices.maxByOrNull { v ->
                var score = v.quality
                if (v.locale.country == "US") score += 30
                if (v.locale.country == "GB") score += 20
                if (v.isNetworkConnectionRequired) score += 50 // online voices are the most natural
                if (v.latency <= Voice.LATENCY_NORMAL) score += 10
                score
            }
            if (best != null) t.voice = best
            t.setSpeechRate(0.78f) // slow and clear
            t.setPitch(1.0f)
        }
    }
}


/**
 * Keeps the Cinedor voice line in step with the first seconds of a video:
 *  - the video plays inside the first seconds (the length of the line) -> the line plays at that same second;
 *  - the viewer drags or skips back into those seconds -> it plays again from there;
 *  - the video is anywhere later (dragged, skipped or resumed from 30 minutes) -> no voice;
 *  - paused, or moved out of the first seconds -> the voice stops at once.
 */
@androidx.compose.runtime.Composable
fun CinedorVoiceSync(player: androidx.media3.common.Player?, enabled: Boolean) {
    val context = androidx.compose.ui.platform.LocalContext.current
    androidx.compose.runtime.LaunchedEffect(player, enabled) {
        if (player == null || !enabled) return@LaunchedEffect
        var active = false   // we started the line and it hasn't ended
        var finished = false // the line was said for this pass; only a jump back into the start replays it
        var lastPos = player.currentPosition
        var lastAt = android.os.SystemClock.elapsedRealtime()
        fun quiet() { CinedorVoice.stop(); active = false; player.volume = SilentStart.volumeFor(player, 1f) }
        try {
            while (true) {
                kotlinx.coroutines.delay(200)
                val pos = player.currentPosition
                val now = android.os.SystemClock.elapsedRealtime()
                val playing = player.isPlaying
                val loading = player.playWhenReady && player.playbackState == androidx.media3.common.Player.STATE_BUFFERING
                val userStopped = !player.playWhenReady || player.playbackState == androidx.media3.common.Player.STATE_ENDED
                val expected = lastPos + if (playing) ((now - lastAt) * player.playbackParameters.speed).toLong() else 0L
                val jumped = kotlin.math.abs(pos - expected) > 2_000L
                lastPos = pos; lastAt = now
                val len = CinedorVoice.lengthMs
                if (jumped) { finished = false; if (active) quiet() }
                if (active) {
                    when {
                        userStopped -> quiet()                       // the viewer paused: stop the voice
                        !CinedorVoice.busy() -> { active = false; finished = true; player.volume = SilentStart.volumeFor(player, 1f) }
                        loading -> CinedorVoice.hold()               // video is loading: wait, don't cut
                        // the phone voice can't be moved, so let it finish its sentence
                        !CinedorVoice.isPhoneVoice() && pos >= len + 1_000 -> { quiet(); finished = true }
                        playing -> CinedorVoice.resumeAt(pos)
                    }
                } else if (playing && !finished && pos < len - 300) {
                    active = true
                    CinedorVoice.playSynced(
                        context, positionNow = { player.currentPosition },
                        onStart = { player.volume = SilentStart.volumeFor(player, 0.15f) },
                        onDone = { player.volume = SilentStart.volumeFor(player, 1f) }
                    )
                }
            }
        } finally {
            CinedorVoice.stop()
            runCatching { player.volume = 1f }
        }
    }
}

/**
 * Server 2 (MovieLinkBD) videos say "This video downloaded from movielinkbd.com" in their first seconds.
 * The voice is part of the video's own sound, so it can't be cut out: those first seconds play silent instead.
 */
object SilentStart {
    const val SERVER2_MS = 3_500L
    @Volatile var untilMs: Long = 0L
    fun volumeFor(player: androidx.media3.common.Player, wanted: Float): Float =
        if (untilMs > 0L && player.currentPosition < untilMs) 0f else wanted

    fun isServer2(stream: com.example.data.model.StreamOption): Boolean {
        if (stream.label.contains("Live", ignoreCase = true)) return false
        val u = stream.url.lowercase()
        return stream.label.contains("Server 2", ignoreCase = true) || stream.id.startsWith("s2") ||
            u.contains("movielinkbd") || u.contains("newcdn.autos") || u.contains("cinedor-server2")
    }
}

/** Keeps the video silent while it is inside its first [silentMs] (also after a jump back or the next episode). */
@androidx.compose.runtime.Composable
fun SilentStartSync(player: androidx.media3.common.Player?, silentMs: Long) {
    androidx.compose.runtime.LaunchedEffect(player, silentMs) {
        if (player == null || silentMs <= 0L) { SilentStart.untilMs = 0L; return@LaunchedEffect }
        SilentStart.untilMs = silentMs
        var muted = false
        fun check() {
            if (player.currentPosition < silentMs) {
                if (player.volume != 0f) player.volume = 0f
                muted = true
            } else if (muted) {
                muted = false
                player.volume = if (CinedorVoice.busy()) 0.15f else 1f
            }
        }
        val listener = object : androidx.media3.common.Player.Listener {
            override fun onPositionDiscontinuity(
                oldPosition: androidx.media3.common.Player.PositionInfo,
                newPosition: androidx.media3.common.Player.PositionInfo,
                reason: Int
            ) = check()
            override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) = check()
        }
        player.addListener(listener)
        try {
            while (true) { check(); kotlinx.coroutines.delay(50) }
        } finally {
            player.removeListener(listener)
            SilentStart.untilMs = 0L
            if (muted) runCatching { player.volume = 1f }
        }
    }
}
