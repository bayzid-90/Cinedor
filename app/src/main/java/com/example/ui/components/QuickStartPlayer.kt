package com.example.ui.components

import android.content.Context
import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.ByteArrayDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.trackselection.AdaptiveTrackSelection
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.exoplayer.upstream.DefaultBandwidthMeter
import com.example.data.remote.PlaylistWarmer

/** An "Auto" video begins with its smallest size, so the picture comes quickly, and climbs as soon as the net allows. */
@androidx.annotation.OptIn(UnstableApi::class)
object QuickStartPlayer {
    fun setUp(builder: ExoPlayer.Builder, context: Context) {
        builder.setBandwidthMeter(DefaultBandwidthMeter.Builder(context).setInitialBitrateEstimate(1_000_000L).build())
        // Climbs once 5 s are ready (the default waits for 10), counting on 60% of the speed seen.
        builder.setTrackSelector(DefaultTrackSelector(context, AdaptiveTrackSelection.Factory(5_000, 25_000, 25_000, 0.6f)))
    }
}

/** Gives the player the playlists [PlaylistWarmer] fetched; everything else goes to [upstream]. */
@androidx.annotation.OptIn(UnstableApi::class)
class WarmPlaylistSource(private val upstream: DataSource) : DataSource {
    class Factory(private val upstream: DataSource.Factory) : DataSource.Factory {
        override fun createDataSource(): DataSource = WarmPlaylistSource(upstream.createDataSource())
    }

    private var active: DataSource = upstream
    private var from: Uri? = null

    override fun open(dataSpec: DataSpec): Long {
        val page = if (dataSpec.position == 0L && dataSpec.length < 0) PlaylistWarmer.take(dataSpec.uri.toString()) else null
        if (page == null) { active = upstream; from = null; return upstream.open(dataSpec) }
        from = Uri.parse(page.url)
        active = ByteArrayDataSource(page.body)
        return active.open(dataSpec)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int = active.read(buffer, offset, length)
    override fun getUri(): Uri? = from ?: active.uri
    override fun getResponseHeaders(): Map<String, List<String>> = active.responseHeaders
    override fun addTransferListener(transferListener: TransferListener) = upstream.addTransferListener(transferListener)
    override fun close() = active.close()
}
