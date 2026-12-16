package com.example.ui.components

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.mediarouter.media.MediaRouteSelector
import androidx.mediarouter.media.MediaRouter
import com.google.android.gms.cast.CastMediaControlIntent
import com.google.android.gms.cast.MediaInfo
import com.google.android.gms.cast.MediaLoadRequestData
import com.google.android.gms.cast.MediaMetadata
import com.google.android.gms.cast.framework.CastContext
import com.google.android.gms.cast.framework.CastOptions
import com.google.android.gms.cast.framework.CastSession
import com.google.android.gms.cast.framework.OptionsProvider
import com.google.android.gms.cast.framework.SessionManagerListener
import com.google.android.gms.cast.framework.SessionProvider

/** Google Cast: Chromecast, Android TV and Google TV (most smart TVs with "Chromecast built-in"). */
object GoogleCast {
    /** Google's own receiver on the TV: plays a video link (MP4 / HLS), no app needed on the TV. */
    val APP_ID: String = CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID

    fun context(c: Context): CastContext? = runCatching { CastContext.getSharedInstance(c.applicationContext) }.getOrNull()

    val selector: MediaRouteSelector by lazy {
        MediaRouteSelector.Builder().addControlCategory(CastMediaControlIntent.categoryForCast(APP_ID)).build()
    }

    /** The TV a video is being cast to right now, or null. */
    fun activeName(c: Context): String? = runCatching {
        context(c)?.sessionManager?.currentCastSession?.takeIf { it.isConnected }?.castDevice?.friendlyName
    }.getOrNull()

    /** Stops the video on the TV and lets the TV go. */
    fun stop(c: Context) {
        runCatching { context(c)?.sessionManager?.endCurrentSession(true) }
        runCatching { MediaRouter.getInstance(c).unselect(MediaRouter.UNSELECT_REASON_STOPPED) }
    }

    /** Sends the video to the TV; [done] gets true once the TV accepted it. Runs on the main thread. */
    fun cast(context: Context, route: MediaRouter.RouteInfo, url: String, title: String, done: (Boolean) -> Unit) {
        val cc = context(context) ?: return done(false)
        val sm = cc.sessionManager
        var finished = false
        fun finish(ok: Boolean) { if (!finished) { finished = true; done(ok) } }
        fun load(session: CastSession) {
            val client = session.remoteMediaClient ?: return finish(false)
            val mime = if (url.contains(".m3u8", true)) "application/x-mpegURL" else "video/mp4"
            val meta = MediaMetadata(MediaMetadata.MEDIA_TYPE_MOVIE).apply { putString(MediaMetadata.KEY_TITLE, title) }
            val info = MediaInfo.Builder(url)
                .setStreamType(MediaInfo.STREAM_TYPE_BUFFERED)
                .setContentType(mime)
                .setMetadata(meta)
                .build()
            client.load(MediaLoadRequestData.Builder().setMediaInfo(info).setAutoplay(true).build())
                .setResultCallback { finish(it.status.isSuccess) }
        }
        val router = MediaRouter.getInstance(context)
        val current = sm.currentCastSession
        if (current != null && current.isConnected && router.selectedRoute.id == route.id) { load(current); return }
        val listener = object : SessionManagerListener<CastSession> {
            override fun onSessionStarted(s: CastSession, id: String) { sm.removeSessionManagerListener(this, CastSession::class.java); load(s) }
            override fun onSessionResumed(s: CastSession, wasSuspended: Boolean) { sm.removeSessionManagerListener(this, CastSession::class.java); load(s) }
            override fun onSessionStartFailed(s: CastSession, error: Int) { sm.removeSessionManagerListener(this, CastSession::class.java); finish(false) }
            override fun onSessionResumeFailed(s: CastSession, error: Int) { sm.removeSessionManagerListener(this, CastSession::class.java); finish(false) }
            override fun onSessionStarting(s: CastSession) {}
            override fun onSessionEnding(s: CastSession) {}
            override fun onSessionEnded(s: CastSession, error: Int) {}
            override fun onSessionResuming(s: CastSession, id: String) {}
            override fun onSessionSuspended(s: CastSession, reason: Int) {}
        }
        sm.addSessionManagerListener(listener, CastSession::class.java)
        router.selectRoute(route)
        // The TV didn't answer in time.
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
            if (!finished) { sm.removeSessionManagerListener(listener, CastSession::class.java); finish(false) }
        }, 20_000)
    }
}

/** Google Cast TVs found on this Wi-Fi, updated live while the sheet is open. */
@Composable
fun rememberGoogleCastTvs(): List<MediaRouter.RouteInfo> {
    val context = LocalContext.current
    val list = remember { mutableStateListOf<MediaRouter.RouteInfo>() }
    DisposableEffect(Unit) {
        if (GoogleCast.context(context) == null) return@DisposableEffect onDispose { }
        val router = MediaRouter.getInstance(context)
        fun refresh() {
            val now = router.routes.filter { !it.isDefaultOrBluetooth && it.isEnabled && it.matchesSelector(GoogleCast.selector) }
            list.clear(); list.addAll(now)
        }
        val cb = object : MediaRouter.Callback() {
            override fun onRouteAdded(r: MediaRouter, route: MediaRouter.RouteInfo) = refresh()
            override fun onRouteRemoved(r: MediaRouter, route: MediaRouter.RouteInfo) = refresh()
            override fun onRouteChanged(r: MediaRouter, route: MediaRouter.RouteInfo) = refresh()
        }
        router.addCallback(GoogleCast.selector, cb, MediaRouter.CALLBACK_FLAG_PERFORM_ACTIVE_SCAN)
        refresh()
        onDispose { router.removeCallback(cb) }
    }
    return list
}

/** Tells the Cast library which receiver to use (named in AndroidManifest.xml). */
class CinedorCastOptionsProvider : OptionsProvider {
    override fun getCastOptions(context: Context): CastOptions =
        CastOptions.Builder().setReceiverApplicationId(GoogleCast.APP_ID).build()

    override fun getAdditionalSessionProviders(context: Context): List<SessionProvider>? = null
}
