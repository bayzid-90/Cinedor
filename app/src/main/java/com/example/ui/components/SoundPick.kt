package com.example.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.data.model.MediaItem
import com.example.data.model.StreamOption
import com.example.data.remote.QualityPlan
import com.example.data.remote.TitleVersions
import com.example.data.remote.TrueSound

/**
 * The language the viewer picked, and which links really are in it. The rules are the same for every
 * server, also one added later in the Admin app.
 */
internal object SoundPick {
    /** "Hindi" once the viewer picked it for the title that is open; "" = the film's own sound. Next episodes keep it. */
    var language by mutableStateOf("")

    /** Copies that turned out to have no video in their language, for the title that is open. */
    var missing by mutableStateOf<Set<String>>(emptySet())

    /** The sounds inside the video that plays, and which video that is: the Dub sheet lists them too. */
    var tracks by mutableStateOf<List<PlayerTrackOption>>(emptyList())
        private set
    private var tracksOf by mutableStateOf("")
    fun found(o: StreamOption, l: List<PlayerTrackOption>) { tracksOf = o.url; tracks = l; TrueSound.learn(o, l.map { t -> AudioLangs.canonical(t.label).takeIf { t.label.isNotBlank() && it != "Original" && AudioLangs.isLanguage(it) }.orEmpty() }) }
    fun tracksIn(o: StreamOption?): List<PlayerTrackOption> = if (o != null && o.url == tracksOf) tracks else emptyList()

    /** The one list of languages, for the player and the Dub sheet. */
    fun list(streams: List<StreamOption>, playing: StreamOption?, dubs: List<String>, currentDub: String): List<LinkLists.Sound> =
        LinkLists.sounds(tracksIn(playing), QualityPlan.toWatch(streams, playing?.url), playing, dubs, currentDub)

    fun reset() { language = ""; missing = emptySet(); tracks = emptyList(); tracksOf = "" }
    fun keyOf(m: MediaItem) = m.source.lowercase() + ":" + m.id

    private val several = Regex("(?i)\\b(dual|multi)\\b")

    /** True when the link names [want] as one of its sounds. */
    fun speaks(o: StreamOption, want: String): Boolean {
        val all = TrueSound.of(o)
        if (want in all) return true
        // "Hindi + English": the English one is the film's own.
        return want == "Original" && all.size > 1 && AudioLangs.originalIndex(all.toList()) >= 0
    }

    /** The links that are heard in [want]. [copy] = the language copy picked: its own server's links are in its language. */
    fun links(streams: List<StreamOption>, want: String, copy: MediaItem? = null): List<StreamOption> {
        val home = copy?.let { TitleVersions.serverOf(it) }
        // A copy can be in two languages ("Hindi + Tamil").
        val wants = TrueSound.names(want).map(TrueSound::norm).ifEmpty { listOf(want) }
        return streams.filter { o ->
            o.url.isNotBlank() && (wants.any { speaks(o, it) } || home != null && QualityPlan.serverOf(o) == home && !TrueSound.sure(o) &&
                !several.containsMatchIn(o.audioLanguage) && LinkLists.languagesOf(o).let { it.isEmpty() || it == setOf("Original") })
        }
    }

    /**
     * The link to change over to when [want] is picked, in the quality being watched, or null when no server has
     * it. A "Dual Audio" link, which doesn't say its languages, is tried only when it isn't the one playing.
     */
    fun link(streams: List<StreamOption>, want: String, playing: StreamOption?, copy: MediaItem? = null): StreamOption? {
        val all = QualityPlan.toWatch(streams)
        val pool = links(all, want, copy).ifEmpty {
            all.filter { it.url.isNotBlank() && it.url != playing?.url && TrueSound.of(it).isEmpty() && several.containsMatchIn(it.audioLanguage) }
        }
        if (pool.isEmpty()) return null
        val open = pool.filterNot { PremiumAccess.isLocked(it) }.ifEmpty { pool }
        // Already in the video on screen: nothing to load.
        open.firstOrNull { it.url == playing?.url }?.let { return it }
        val step = playing?.let { QualityLadder.stepFor(QualityLadder.valueOf(it))?.value } ?: 0
        if (playing != null && (step == 0 || !AutoQuality.follows(playing))) LinkLists.linkFor(open, step, playing)?.let { return it }
        // On Auto the new language starts in what the internet can carry too.
        if (playing != null && !AutoQuality.byHand) AutoQuality.start(open, anyLanguage = true)?.let { return it }
        if (playing != null) LinkLists.linkFor(open, step, playing)?.let { return it }
        val files = open.filterNot { LinkLists.isWebPage(it) }.ifEmpty { open }
        return if (step == 0) PremiumAccess.quickest(files) else QualityLadder.pick(files, step)
    }

    /** The copies worth listing: not the ones without a video. MovieBox lists dubs also while it gives no videos. */
    fun real(versions: List<MediaItem>, current: MediaItem, movieBoxClosed: Boolean, gone: Set<String> = missing): List<MediaItem> =
        versions.filter { v ->
            v.id == current.id && v.source == current.source ||
                keyOf(v) !in gone && !(movieBoxClosed && TitleVersions.serverOf(v) == 1)
        }
}
