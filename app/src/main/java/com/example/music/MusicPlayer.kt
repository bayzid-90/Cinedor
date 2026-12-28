package com.example.music

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionToken

/**
 * One music player for the whole app. It keeps playing in the background (MusicService shows the
 * notification with play/pause/next), pauses for calls and other apps, and remembers the queue.
 */
object MusicPlayer {
    private var player: ExoPlayer? = null
    private var controller: MediaController? = null
    private var appContext: Context? = null

    var queue by mutableStateOf<List<Track>>(emptyList())
        private set
    var index by mutableIntStateOf(-1)
        private set
    var isPlaying by mutableStateOf(false)
        private set
    var isBuffering by mutableStateOf(false)
        private set
    /** How far the song is loaded. */
    var bufferedMs by mutableLongStateOf(0L)
        private set
    var positionMs by mutableLongStateOf(0L)
    var durationMs by mutableLongStateOf(0L)
        private set
    var shuffle by mutableStateOf(false)
        private set
    var repeatMode by mutableIntStateOf(Player.REPEAT_MODE_OFF)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    val current: Track? get() = queue.getOrNull(index)

    fun get(context: Context): ExoPlayer {
        player?.let { return it }
        val c = context.applicationContext
        appContext = c
        val p = ExoPlayer.Builder(c)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
                /* handleAudioFocus = */ true
            )
            .setHandleAudioBecomingNoisy(true) // headphones out -> pause
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        p.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) { isPlaying = playing; if (playing) MusicStage.close() }
            override fun onPlaybackStateChanged(state: Int) {
                isBuffering = state == Player.STATE_BUFFERING
                if (p.duration > 0) durationMs = p.duration
                if (state == Player.STATE_READY) error = null
            }
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                index = p.currentMediaItemIndex
                durationMs = 0L
                current?.let { t -> appContext?.let { MusicLibrary.played(it, t) } }
            }
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (!playWhenReady && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) SleepTimer.songEnded()
            }
            override fun onPlayerError(e: androidx.media3.common.PlaybackException) {
                error = "This song does not play here right now."
                // Skip to the next song instead of stopping.
                if (p.hasNextMediaItem()) { p.seekToNextMediaItem(); p.prepare(); p.play() }
            }
            override fun onShuffleModeEnabledChanged(enabled: Boolean) { shuffle = enabled }
            override fun onRepeatModeChanged(mode: Int) { repeatMode = mode }
        })
        player = p
        return p
    }

    /** Connects to MusicService so the song keeps playing in the background with a notification. */
    private fun ensureService(context: Context) {
        if (controller != null) return
        val c = context.applicationContext
        val token = SessionToken(c, ComponentName(c, MusicService::class.java))
        val future = MediaController.Builder(c, token).buildAsync()
        future.addListener({ controller = runCatching { future.get() }.getOrNull() }, androidx.core.content.ContextCompat.getMainExecutor(c))
    }

    private fun Track.toItem(): MediaItem = MediaItem.Builder()
        .setMediaId(id)
        .setUri(Uri.parse(streamUrl))
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artist)
                .setArtworkUri(cover.takeIf { it.startsWith("http") }?.let(Uri::parse))
                .build()
        )
        .build()

    /** Plays [list] starting at [start]. */
    fun play(context: Context, list: List<Track>, start: Int) {
        if (list.isEmpty()) return
        val p = get(context)
        ensureService(context)
        queue = list
        index = start.coerceIn(0, list.lastIndex)
        p.pauseAtEndOfMediaItems = SleepTimer.picked == SleepTimer.SONG
        p.setMediaItems(list.map { it.toItem() }, index, 0L)
        p.prepare()
        p.play()
        MusicLibrary.played(context, list[index])
    }

    fun toggle() { player?.let { if (it.isPlaying) it.pause() else { if (it.playbackState == Player.STATE_IDLE) it.prepare(); it.play() } } }
    fun next() { player?.let { if (it.hasNextMediaItem()) it.seekToNextMediaItem() } }
    fun previous() { player?.let { if (it.currentPosition > 4_000 || !it.hasPreviousMediaItem()) it.seekTo(0) else it.seekToPreviousMediaItem() } }
    /** Another song of the list that is on. */
    fun jump(i: Int) { player?.let { if (i in 0 until it.mediaItemCount) { it.seekTo(i, 0L); it.play() } } }
    /** What comes after this song, in the order it will really play. */
    fun upNext(): List<Int> {
        val p = player ?: return emptyList(); val line = p.currentTimeline
        if (line.isEmpty) return emptyList()
        val out = mutableListOf<Int>(); var i = p.currentMediaItemIndex
        while (out.size < 60) { i = line.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, p.shuffleModeEnabled); if (i == C.INDEX_UNSET) break; out += i }
        return out
    }
    internal fun stopAfterThis(on: Boolean) { player?.pauseAtEndOfMediaItems = on }
    fun seekTo(ms: Long) { player?.seekTo(ms); positionMs = ms }
    fun toggleShuffle() { player?.let { it.shuffleModeEnabled = !it.shuffleModeEnabled } }
    fun cycleRepeat() {
        player?.let {
            it.repeatMode = when (it.repeatMode) {
                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                else -> Player.REPEAT_MODE_OFF
            }
        }
    }

    /** Called often by the screen to move the progress bar. */
    fun tick() { player?.let { positionMs = it.currentPosition.coerceAtLeast(0L); bufferedMs = it.bufferedPosition.coerceAtLeast(0L); if (it.duration > 0) durationMs = it.duration } }

    /** A movie started: stop the music so both don't play at once. */
    fun pauseForVideo() { MusicStage.close(); pauseFree() }
    /** A YouTube song begins. */
    fun pauseFree() { player?.takeIf { it.playWhenReady }?.pause() }

    fun stop() {
        player?.stop()
        player?.clearMediaItems()
        queue = emptyList()
        index = -1
    }
}

/** Background playback + media notification for MusicPlayer. */
class MusicService : MediaSessionService() {
    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val intent = packageManager.getLaunchIntentForPackage(packageName)
        val pi = intent?.let {
            android.app.PendingIntent.getActivity(
                this, 7, it,
                android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT
            )
        }
        session = MediaSession.Builder(this, MusicPlayer.get(this)).apply { if (pi != null) setSessionActivity(pi) }.build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: android.content.Intent?) {
        // App swiped away while nothing is playing: close the service.
        val p = session?.player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        session?.run { release() }
        session = null
        super.onDestroy()
    }
}
