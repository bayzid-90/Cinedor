package com.example.ui.components

import android.app.UiModeManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.remote.TvChannel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Makes the phone app usable with a TV remote (the same APK runs on Android TVs and boxes):
 * live channels get numbers, CH+/CH- and the number keys change channel, media keys and
 * left/right work in the player.
 */
object TvRemote {
    /** All channels in a fixed order; a channel's number is its place here (starting at 1). */
    @Volatile var list: List<TvChannel> = emptyList()
    private var numbers: Map<String, Int> = emptyMap()
    /** Set by the app: id of the live channel being played, or null. */
    @Volatile var liveChannelId: String? = null
    @Volatile var openChannel: ((TvChannel) -> Unit)? = null
    /** Flips on the first time a remote's arrow key is seen (phones never send those). */
    @Volatile var remoteSeen = false

    var input by mutableStateOf("")
    var banner by mutableStateOf<String?>(null)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var zapJob: Job? = null
    private var bannerJob: Job? = null

    fun setChannels(channels: List<TvChannel>) {
        val unique = channels.distinctBy { it.id }
        list = unique
        numbers = unique.mapIndexed { i, c -> c.id to (i + 1) }.toMap()
    }

    fun numberOf(ch: TvChannel): Int = numbers[ch.id] ?: 0

    fun isTv(context: Context): Boolean {
        if (remoteSeen) return true
        val pm = context.packageManager
        val ui = (context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager)?.currentModeType
        return pm.hasSystemFeature(PackageManager.FEATURE_LEANBACK) ||
            ui == Configuration.UI_MODE_TYPE_TELEVISION ||
            !pm.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN)
    }

    private fun showBanner(text: String) {
        banner = text
        bannerJob?.cancel()
        bannerJob = scope.launch { delay(3_000); banner = null }
    }

    private fun play(ch: TvChannel) {
        openChannel?.invoke(ch)
        val n = numberOf(ch)
        showBanner((if (n > 0) "$n  ·  " else "") + ch.name)
    }

    private fun zap(delta: Int) {
        val l = list
        if (l.isEmpty()) return
        val cur = l.indexOfFirst { it.id == liveChannelId }.takeIf { it >= 0 } ?: if (delta > 0) -1 else 0
        play(l[((cur + delta) % l.size + l.size) % l.size])
    }

    private fun typeDigit(d: Int) {
        input = (input + d).takeLast(4)
        zapJob?.cancel()
        zapJob = scope.launch { delay(1_800); confirm() }
    }

    private fun confirm() {
        zapJob?.cancel()
        val n = input.toIntOrNull()
        input = ""
        val l = list
        when {
            n == null -> Unit
            n in 1..l.size -> play(l[n - 1])
            else -> showBanner("No channel $n")
        }
    }

    private val used = HashSet<Int>()

    /** Returns true when the key was used here. */
    fun handle(context: Context, e: KeyEvent): Boolean {
        val code = e.keyCode
        if (e.action == KeyEvent.ACTION_UP) return used.remove(code)
        if (e.action != KeyEvent.ACTION_DOWN) return false
        if (code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT ||
            code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN || code == KeyEvent.KEYCODE_DPAD_CENTER ||
            code == KeyEvent.KEYCODE_CHANNEL_UP || code == KeyEvent.KEYCODE_CHANNEL_DOWN
        ) remoteSeen = true
        val handled = onKey(context, code, e.repeatCount)
        if (handled) used.add(code)
        return handled
    }

    private fun onKey(context: Context, code: Int, repeat: Int): Boolean {
        // Live channel playing: zapping.
        if (liveChannelId != null) {
            when (code) {
                KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_PAGE_UP -> { if (repeat == 0) zap(+1); return true }
                KeyEvent.KEYCODE_CHANNEL_DOWN, KeyEvent.KEYCODE_PAGE_DOWN -> { if (repeat == 0) zap(-1); return true }
                in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> { if (repeat == 0) typeDigit(code - KeyEvent.KEYCODE_0); return true }
                in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9 -> { if (repeat == 0) typeDigit(code - KeyEvent.KEYCODE_NUMPAD_0); return true }
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER ->
                    if (input.isNotEmpty()) { confirm(); return true }
            }
        }
        // A video is playing: media keys work everywhere, arrows seek on a TV.
        val toggle = PipState.togglePlay
        val seek = PipState.seekBy
        if (toggle != null && seek != null) {
            when (code) {
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE,
                KeyEvent.KEYCODE_HEADSETHOOK -> { if (repeat == 0) toggle(); return true }
                KeyEvent.KEYCODE_MEDIA_FAST_FORWARD, KeyEvent.KEYCODE_MEDIA_STEP_FORWARD -> { seek(10_000L); return true }
                KeyEvent.KEYCODE_MEDIA_REWIND, KeyEvent.KEYCODE_MEDIA_STEP_BACKWARD -> { seek(-10_000L); return true }
            }
            if (isTv(context) && liveChannelId == null) {
                when (code) {
                    KeyEvent.KEYCODE_DPAD_RIGHT -> { seek(10_000L); return true }
                    KeyEvent.KEYCODE_DPAD_LEFT -> { seek(-10_000L); return true }
                    KeyEvent.KEYCODE_DPAD_CENTER -> { if (repeat == 0) toggle(); return true }
                }
            }
        }
        return false
    }
}

/** The number being typed (big, top right) and the channel banner after a change. */
@Composable
fun TvRemoteOverlay() {
    Box(Modifier.fillMaxSize()) {
        if (TvRemote.input.isNotEmpty()) {
            Text(
                TvRemote.input, color = Color.White, fontSize = 56.sp,
                modifier = Modifier.align(Alignment.TopEnd).padding(32.dp)
                    .background(Color.Black.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 22.dp, vertical = 6.dp)
            )
        }
        TvRemote.banner?.let { b ->
            Text(
                b, color = Color.White, fontSize = 20.sp,
                modifier = Modifier.align(Alignment.BottomStart).padding(32.dp)
                    .background(Color.Black.copy(alpha = 0.65f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            )
        }
    }
}
