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

/** What the player does when the wheel doesn't stop turning. */
internal object StuckVideo {
    /** A lighter link in the same language: one that adapts by itself, else the next smaller quality; null = this is the lightest. */
    fun lighter(streams: List<com.example.data.model.StreamOption>, playing: com.example.data.model.StreamOption): com.example.data.model.StreamOption? {
        val now = QualityLadder.valueOf(playing)
        if (now <= 0) return null
        val pool = LinkLists.sameSound(streams, playing).filter { it.url != playing.url && it.url.isNotBlank() && !LinkLists.isWebPage(it) && it.url !in SilentStreams.urls }
        return pool.firstOrNull { QualityLadder.valueOf(it) <= 0 && it.format.equals("HLS", true) }
            ?: pool.filter { QualityLadder.valueOf(it) in 1 until now }.maxByOrNull { QualityLadder.valueOf(it) }
    }
}

/** An "Auto" video begins with its smallest size, so the picture comes quickly, and climbs as soon as the net allows. */
@androidx.annotation.OptIn(UnstableApi::class)
object QuickStartPlayer {
    private class Speed(val bps: Long, val at: Long)
    private val seen = arrayOfNulls<Speed>(2)

    /** The speed seen a moment ago on this kind of internet, so the next video doesn't have to find it out again. */
    private fun startSpeed(mobile: Boolean): Long =
        seen[if (mobile) 1 else 0]?.takeIf { System.currentTimeMillis() - it.at < 10 * 60_000L }?.let { (it.bps * 7 / 10).coerceIn(500_000L, 10_000_000L) } ?: 1_000_000L

    fun setUp(builder: ExoPlayer.Builder, context: Context, url: String) {
        val mobile = com.example.data.remote.MultiNet.onMobile()
        val meter = DefaultBandwidthMeter.Builder(context).setInitialBitrateEstimate(startSpeed(mobile)).build()
        builder.setBandwidthMeter(meter)
        builder.setTrackSelector(DefaultTrackSelector(context, SteadySelection.Factory({ PlaylistWarmer.sizesOf(url) }) { seen[if (mobile) 1 else 0] = Speed(it, System.currentTimeMillis()); AutoQuality.saw(it, mobile) }))
    }
}

/** The rule for which size comes next. */
internal object SteadyRule {
    /** When a size's real need isn't known yet, this much more than its list says is counted. */
    const val UNKNOWN = 1.4

    fun need(declared: Int, sizes: PlaylistWarmer.Sizes?): Double = sizes?.bitrates?.get(declared)?.let { maxOf(it, declared / 2).toDouble() } ?: (declared * UNKNOWN)

    /**
     * From [wanted] on (0 = the biggest), the first size whose next piece arrives before the video in hand runs
     * out. After a skip nothing is in hand, so the smallest one comes first and the picture is back at once.
     */
    fun pick(wanted: Int, declared: List<Int>, sizes: PlaylistWarmer.Sizes?, speed: Long, aheadMs: Long): Int {
        val piece = sizes?.pieceSeconds ?: 10.0
        for (i in wanted until declared.lastIndex) {
            val seconds = need(declared[i], sizes) * piece / speed.coerceAtLeast(1L)
            if (seconds * 1000 <= aheadMs * 0.8) return i
        }
        return declared.lastIndex
    }
}

/** Climbs by what the sizes really need, and never asks for a piece that would arrive too late. */
@androidx.annotation.OptIn(UnstableApi::class)
internal class SteadySelection(
    group: androidx.media3.common.TrackGroup, tracks: IntArray, type: Int, meter: androidx.media3.exoplayer.upstream.BandwidthMeter,
    points: List<AdaptationCheckpoint>, private val sizes: () -> PlaylistWarmer.Sizes?, private val onSpeed: (Long) -> Unit
) : AdaptiveTrackSelection(group, tracks, type, meter, 5_000L, 25_000L, 25_000L, DEFAULT_MAX_WIDTH_TO_DISCARD, DEFAULT_MAX_HEIGHT_TO_DISCARD, 0.7f,
    DEFAULT_BUFFERED_FRACTION_TO_LIVE_EDGE_FOR_QUALITY_INCREASE, points, androidx.media3.common.util.Clock.DEFAULT) {
    private val declared = (0 until tracks.size).map { getFormat(it).bitrate }
    /** Until the first piece is asked for: the smallest. */
    private var index = tracks.size - 1

    class Factory(private val sizes: () -> PlaylistWarmer.Sizes?, private val onSpeed: (Long) -> Unit) : AdaptiveTrackSelection.Factory() {
        override fun createAdaptiveTrackSelection(
            group: androidx.media3.common.TrackGroup, tracks: IntArray, type: Int, bandwidthMeter: androidx.media3.exoplayer.upstream.BandwidthMeter,
            adaptationCheckpoints: com.google.common.collect.ImmutableList<AdaptationCheckpoint>
        ): AdaptiveTrackSelection = SteadySelection(group, tracks, type, bandwidthMeter, adaptationCheckpoints, sizes, onSpeed)
    }

    override fun canSelectFormat(format: androidx.media3.common.Format, trackBitrate: Int, effectiveBitrate: Long): Boolean =
        SteadyRule.need(trackBitrate, sizes()) <= effectiveBitrate

    override fun updateSelectedTrack(
        playbackPositionUs: Long, bufferedDurationUs: Long, availableDurationUs: Long,
        queue: MutableList<out androidx.media3.exoplayer.source.chunk.MediaChunk>, mediaChunkIterators: Array<out androidx.media3.exoplayer.source.chunk.MediaChunkIterator>
    ) {
        super.updateSelectedTrack(playbackPositionUs, bufferedDurationUs, availableDurationUs, queue, mediaChunkIterators)
        val speed = latestBitrateEstimate
        if (queue.isNotEmpty()) onSpeed(speed)
        index = if (declared.any { it <= 0 }) super.getSelectedIndex() else SteadyRule.pick(super.getSelectedIndex(), declared, sizes(), speed, bufferedDurationUs / 1000)
    }

    override fun getSelectedIndex(): Int = index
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
