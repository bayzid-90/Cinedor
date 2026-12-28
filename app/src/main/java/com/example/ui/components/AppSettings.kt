package com.example.ui.components

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.ui.theme.CinedorPalettes
import com.example.ui.theme.DEFAULT_THEME_INDEX
import com.example.ui.theme.ThemeState

/**
 * Small on-device settings store for UI / player / download preferences.
 * Values are Compose state, so screens update instantly when they change.
 */
object AppSettings {
    private const val PREFS = "cinedor_ui_settings"
    private var loaded = false

    var doubleTapSkipSec by mutableIntStateOf(10)
        private set
    var holdFor2x by mutableStateOf(true)
        private set
    var wifiOnlyDownloads by mutableStateOf(false)
        private set
    var profileName by mutableStateOf("Main")
        private set
    var avatarStyle by mutableIntStateOf(4)
        private set
    var themeIndex by mutableIntStateOf(DEFAULT_THEME_INDEX)
        private set
    var pipEnabled by mutableStateOf(true)
        private set
    /** 0 = small, 1 = normal, 2 = large, 3 = extra large */
    var subtitleSize by mutableIntStateOf(1)
        private set
    var subtitleBackground by mutableStateOf(true)
        private set
    /** Where subtitles sit: 0 = bottom, 1 = a little up, 2 = middle, 3 = top. */
    var subtitlePosition by mutableIntStateOf(0)
        private set
    val subtitlePositionLabels = listOf("Bottom", "Raised", "Middle", "Top")
    /** The gap under the subtitle text, as a share of the screen height. */
    fun subtitleBottomFraction(fullscreen: Boolean): Float = when (subtitlePosition) {
        1 -> 0.20f
        2 -> 0.45f
        3 -> 0.80f
        else -> if (fullscreen) 0.09f else 0.06f
    }
    /** The falling snow of Home (the Admin panel can also turn it off for everyone). */
    var snowOn by mutableStateOf(true)
        private set
    /** In-app DNS bypass (see SmartDns). */
    var dnsMode by mutableStateOf(com.example.data.remote.SmartDns.Mode.AUTO)
        private set

    /** The picked theme, for the home screen widgets: they are drawn without the app being open. */
    fun savedTheme(context: Context): Int =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt("theme", DEFAULT_THEME_INDEX).coerceIn(0, CinedorPalettes.lastIndex)

    fun load(context: Context) {
        if (loaded) return
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        doubleTapSkipSec = p.getInt("skip", 10)
        holdFor2x = p.getBoolean("hold2x", true)
        wifiOnlyDownloads = p.getBoolean("wifiOnly", false)
        profileName = p.getString("name", "Main") ?: "Main"
        avatarStyle = p.getInt("avatar", 4)
        themeIndex = p.getInt("theme", DEFAULT_THEME_INDEX).coerceIn(0, CinedorPalettes.lastIndex)
        pipEnabled = p.getBoolean("pip", true)
        snowOn = p.getBoolean("snow", true)
        subtitleSize = p.getInt("subSize", 1).coerceIn(0, 3)
        subtitleBackground = p.getBoolean("subBg", true)
        subtitlePosition = p.getInt("subPos", 0).coerceIn(0, 3)
        dnsMode = runCatching { com.example.data.remote.SmartDns.Mode.valueOf(p.getString("dns", "AUTO") ?: "AUTO") }
            .getOrDefault(com.example.data.remote.SmartDns.Mode.AUTO)
        com.example.data.remote.SmartDns.mode = dnsMode
        ThemeState.current = CinedorPalettes[themeIndex]
        loaded = true
    }

    private fun save(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt("skip", doubleTapSkipSec)
            .putBoolean("hold2x", holdFor2x)
            .putBoolean("wifiOnly", wifiOnlyDownloads)
            .putString("name", profileName)
            .putInt("avatar", avatarStyle)
            .putInt("theme", themeIndex)
            .putBoolean("pip", pipEnabled)
            .putBoolean("snow", snowOn)
            .putInt("subSize", subtitleSize)
            .putBoolean("subBg", subtitleBackground)
            .putInt("subPos", subtitlePosition)
            .putString("dns", dnsMode.name)
            .apply()
    }

    fun setDns(context: Context, m: com.example.data.remote.SmartDns.Mode) {
        dnsMode = m
        com.example.data.remote.SmartDns.mode = m
        com.example.data.remote.HttpPools.evictAll()
        save(context)
    }

    /** The settings that follow an account to another phone (not the phone-only ones: DNS, Wi-Fi, PiP). */
    fun forAccount(): org.json.JSONObject = org.json.JSONObject()
        .put("avatar", avatarStyle).put("theme", themeIndex).put("skip", doubleTapSkipSec).put("hold2x", holdFor2x)
        .put("snow", snowOn).put("subSize", subtitleSize).put("subBg", subtitleBackground).put("subPos", subtitlePosition)

    /** Call on the main thread. */
    fun applyFromAccount(context: Context, o: org.json.JSONObject) {
        avatarStyle = o.optInt("avatar", avatarStyle)
        themeIndex = o.optInt("theme", themeIndex).coerceIn(0, CinedorPalettes.lastIndex)
        doubleTapSkipSec = o.optInt("skip", doubleTapSkipSec).coerceIn(5, 60)
        holdFor2x = o.optBoolean("hold2x", holdFor2x)
        snowOn = o.optBoolean("snow", snowOn)
        subtitleSize = o.optInt("subSize", subtitleSize).coerceIn(0, 3)
        subtitleBackground = o.optBoolean("subBg", subtitleBackground)
        subtitlePosition = o.optInt("subPos", subtitlePosition).coerceIn(0, 3)
        ThemeState.current = CinedorPalettes[themeIndex]
        save(context)
    }

    fun setSkip(context: Context, sec: Int) { doubleTapSkipSec = sec; save(context) }
    fun setHold2x(context: Context, on: Boolean) { holdFor2x = on; save(context) }
    fun setWifiOnly(context: Context, on: Boolean) { wifiOnlyDownloads = on; save(context) }
    fun setProfile(context: Context, name: String, avatar: Int) {
        profileName = name.trim().ifBlank { "Main" }.take(24)
        avatarStyle = avatar
        save(context)
    }

    fun setTheme(context: Context, index: Int) {
        themeIndex = index.coerceIn(0, CinedorPalettes.lastIndex)
        ThemeState.current = CinedorPalettes[themeIndex]
        save(context)
    }
    fun setSnow(context: Context, on: Boolean) { snowOn = on; save(context) }
    fun setPip(context: Context, on: Boolean) { pipEnabled = on; save(context) }
    fun setSubtitleSize(context: Context, size: Int) { subtitleSize = size.coerceIn(0, 3); save(context) }
    fun setSubtitleBackground(context: Context, on: Boolean) { subtitleBackground = on; save(context) }
    fun setSubtitlePosition(context: Context, pos: Int) { subtitlePosition = pos.coerceIn(0, 3); save(context) }

    fun reset(context: Context) {
        doubleTapSkipSec = 10
        holdFor2x = true
        wifiOnlyDownloads = false
        pipEnabled = true
        snowOn = true
        subtitleSize = 1
        subtitleBackground = true
        subtitlePosition = 0
        themeIndex = DEFAULT_THEME_INDEX
        ThemeState.current = CinedorPalettes[themeIndex]
        save(context)
    }
}

/** Shared state for picture-in-picture. */
object PipState {
    /** True while a video is actively playing (enter PiP when the user leaves the app). */
    var videoPlaying by mutableStateOf(false)
    /** True while the activity is shown in picture-in-picture. */
    var inPip by mutableStateOf(false)
    /** The floating window shows a free song, not a video. */
    var music by mutableStateOf(false)
    /** Set by the activity: the buttons of the floating window are made anew. */
    var refresh: (() -> Unit)? = null
    /** True while the player is a small floating window inside the app. */
    var inAppMini by mutableStateOf(false)
    /** Set by the player so the PiP button can request PiP. */
    var requestPip: (() -> Unit)? = null
    /** Set by the player: jump forward / back by milliseconds (used by the PiP window buttons). */
    var seekBy: ((Long) -> Unit)? = null
    /** Set by the player: play / pause (used by the PiP window button). */
    var togglePlay: (() -> Unit)? = null
    /** Where the video playing now is (ms), for sending it to the TV at the same spot. */
    var position: (() -> Long)? = null
    /** How long it is (ms); 0 while unknown. */
    var duration: (() -> Long)? = null
    /** True while the person is really watching: it has started, and isn't paused, over or broken. */
    var watching: (() -> Boolean)? = null
    /** The video in the mini player can't be played. */
    var failed by mutableStateOf(false)
    /** False for 18+ videos: they have no mini player. */
    var miniAllowed by mutableStateOf(true)
}
