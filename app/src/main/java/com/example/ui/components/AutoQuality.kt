package com.example.ui.components

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.data.model.StreamOption
import com.example.data.remote.FilePart
import com.example.data.remote.MultiNet
import com.example.data.remote.QualityPlan

/**
 * "Auto" for videos whose qualities are separate files. A link that holds every size changes by itself in the
 * player; here the app picks the file by the internet's speed: at the start, when it gets stuck, and upwards
 * only where the video has to load anyway (a jump, a long pause, the next episode).
 */
internal object AutoQuality {
    /** The viewer picked a quality by hand for the title that is open; next episodes keep it. */
    var byHand by mutableStateOf(false)

    /** What each quality needs, with room to spare. */
    private val needs = listOf(2160 to 20_000_000L, 1440 to 11_000_000L, 1080 to 6_000_000L, 720 to 3_000_000L, 480 to 1_300_000L)
    fun need(step: Int): Long = needs.firstOrNull { step >= it.first }?.second ?: 0L

    // ---- The internet's speed ----

    private class Speed(val bps: Long, val at: Long)
    private val seen = arrayOfNulls<Speed>(2)
    private var prefs: SharedPreferences? = null
    private var savedAt = 0L
    private const val KEEP_MS = 3 * 24 * 60 * 60_000L

    fun load(context: Context) {
        val p = context.getSharedPreferences("auto_quality", Context.MODE_PRIVATE).also { prefs = it }
        for (i in 0..1) seen[i] = p.getLong("bps$i", 0L).takeIf { it > 0 }?.let { Speed(it, p.getLong("at$i", 0L)) }
    }

    /** What just arrived; a mean, so one quick moment doesn't count for much. */
    @Synchronized fun saw(bps: Long, mobile: Boolean = MultiNet.onMobile()) {
        if (bps <= 0) return
        val i = if (mobile) 1 else 0; val now = System.currentTimeMillis()
        val old = seen[i]?.takeIf { now - it.at < 10 * 60_000L }
        seen[i] = Speed(if (old == null) bps else (old.bps * 6 + bps * 4) / 10, now)
        if (now - savedAt > 15_000L) { savedAt = now; prefs?.edit()?.putLong("bps$i", seen[i]!!.bps)?.putLong("at$i", now)?.apply() }
    }

    /** Bits a second, or null when nothing was measured on this kind of internet lately. */
    fun speed(mobile: Boolean = MultiNet.onMobile()): Long? =
        seen[if (mobile) 1 else 0]?.takeIf { System.currentTimeMillis() - it.at in 0 until KEEP_MS }?.bps

    // ---- For the title that is open ----

    private val climbed = HashSet<String>()
    private var fellFrom = 0
    private var fellAt = 0L

    /** A new title: Auto again. */
    fun reset() { byHand = false; climbed.clear(); fellFrom = 0; fellAt = 0L }
    internal fun forget() { reset(); seen.fill(null) }
    fun fell(from: StreamOption) { fellFrom = stepOf(from); fellAt = System.currentTimeMillis() }

    private fun stepOf(o: StreamOption) = QualityLadder.stepFor(QualityLadder.valueOf(o))?.value ?: 0
    private fun isHls(o: StreamOption) = stepOf(o) == 0 && o.format.equals("HLS", true)

    /** A video from the internet with one fixed quality: not live, not a saved file, not another site's player. */
    fun fits(o: StreamOption): Boolean = stepOf(o) > 0 && o.url.startsWith("http") && !o.label.contains("Live", true) &&
        QualityPlan.watch(o) == QualityPlan.Watch.PLAYER
    fun follows(o: StreamOption): Boolean = !byHand && fits(o)

    private fun top(mobile: Boolean) = if (mobile) 720 else 1080
    private fun usable(o: StreamOption) = o.url !in SilentStreams.urls && !o.playOff && !PremiumAccess.isLocked(o)

    /** The biggest quality the speed can carry; an unknown speed counts as good enough. */
    private fun fitting(l: List<StreamOption>, bps: Long?, mobile: Boolean): Int? =
        l.map(::stepOf).filter { it in 1..top(mobile) && (bps == null || need(it) <= bps) }.maxOrNull()

    /**
     * The link that starts quickly in the language of the first one ([anyLanguage]: they are all right), from
     * the same server when it can. null = Auto has nothing to choose here.
     */
    fun start(list: List<StreamOption>, anyLanguage: Boolean = false, mobile: Boolean = MultiNet.onMobile()): StreamOption? {
        if (!mobile && list.firstOrNull()?.let { LinkLists.isWebPage(it) } == true) return null
        val can = list.filter { (fits(it) || isHls(it) && it.url.startsWith("http") && !it.label.contains("Live", true)) && usable(it) }
        val first = can.firstOrNull() ?: return null
        val pool = can.filter { (anyLanguage || downloadLangOf(it) == downloadLangOf(first)) && (FilePart.of(it.url) == null) == (FilePart.of(first.url) == null) }
        val home = pool.filter { QualityPlan.serverOf(it) == QualityPlan.serverOf(first) }
        (if (mobile) pool else home).firstOrNull(::isHls)?.let { return it }
        val bps = speed(mobile)
        val step = fitting(home, bps, mobile)
        val from = if (step != null) home else pool
        val want = step ?: fitting(pool, bps, mobile) ?: pool.map(::stepOf).filter { it > 0 }.minOrNull() ?: return null
        return first.takeIf { stepOf(it) == want } ?: LinkLists.linkFor(from, want, first)
    }

    /** Stuck: the best smaller one the speed can carry, else what [StuckVideo] would take. */
    fun lighter(streams: List<StreamOption>, playing: StreamOption, bps: Long): StreamOption? {
        val now = stepOf(playing)
        val pool = LinkLists.sameSound(streams, playing).filter { fits(it) && usable(it) && it.url != playing.url && stepOf(it) < now }
        val step = fitting(pool, bps, false) ?: pool.map(::stepOf).minOrNull()
        return StuckVideo.lighter(streams, playing)?.takeIf(::isHls) ?: step?.let { LinkLists.linkFor(pool, it, playing) }
    }

    /** The better file the internet can carry now, from the same server; each is tried once for a title. */
    fun higher(streams: List<StreamOption>, playing: StreamOption): StreamOption? {
        if (!follows(playing)) return null
        val mobile = MultiNet.onMobile(); val now = stepOf(playing)
        val bps = (speed(mobile) ?: return null) * 8 / 10
        val calm = System.currentTimeMillis() - fellAt > 5 * 60_000L
        val pool = LinkLists.sameSound(streams, playing).filter {
            fits(it) && usable(it) && it.url !in climbed && QualityPlan.serverOf(it) == QualityPlan.serverOf(playing) && stepOf(it) > now && (calm || stepOf(it) < fellFrom)
        }
        val step = fitting(pool, bps, mobile) ?: return null
        return LinkLists.linkFor(pool, step, playing)?.also { climbed.add(it.url) }
    }
}
