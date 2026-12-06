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
        val intro = RemoteConsole.config?.voiceIntro ?: com.example.data.remote.VoiceIntro()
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
        val intro = RemoteConsole.config?.voiceIntro ?: com.example.data.remote.VoiceIntro()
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
