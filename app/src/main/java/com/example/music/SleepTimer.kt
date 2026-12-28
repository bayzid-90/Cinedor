package com.example.music

import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Stops the music by itself: after some minutes, or when the song is over. */
object SleepTimer {
    const val OFF = 0
    const val SONG = -1
    /** Minutes that were picked, [SONG] or [OFF]. */
    var picked by mutableIntStateOf(OFF)
        private set
    private val main = Handler(Looper.getMainLooper())
    private val stop = Runnable { set(OFF); MusicPlayer.pauseFree(); MusicStage.pause() }

    fun set(v: Int) {
        main.removeCallbacks(stop); picked = v
        MusicPlayer.stopAfterThis(v == SONG)
        if (v > 0) main.postDelayed(stop, v * 60_000L)
    }

    /** The song is over: true when the music ends here. */
    fun songEnded(): Boolean = (picked == SONG).also { if (it) set(OFF) }
}
