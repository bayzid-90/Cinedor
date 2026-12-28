package com.example.ui.components

import com.example.data.remote.MultiNet
import kotlinx.coroutines.delay

/**
 * What is looked up ahead (other servers, next episodes, other languages) shares the internet with the
 * video. It waits until the video runs with some seconds in hand, longer on mobile data.
 */
internal object PlayCalm {
    @Volatile private var aheadMs = 0L
    @Volatile private var playing = false

    /** Another video begins. */
    fun start() { aheadMs = 0L; playing = false }
    fun report(ready: Boolean, ahead: Long) { playing = ready; aheadMs = ahead }

    suspend fun wait(step: Long = 250L) {
        val mobile = MultiNet.onMobile()
        val enough = if (mobile) 15_000L else 6_000L
        var left = if (mobile) 14_000L else 6_000L
        while (left > 0 && !(playing && aheadMs >= enough)) { delay(step); left -= step }
    }
}
