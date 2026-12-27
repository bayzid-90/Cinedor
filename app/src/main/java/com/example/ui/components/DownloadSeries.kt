package com.example.ui.components

import android.content.Context
import android.text.format.Formatter
import com.example.i18n.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import com.example.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.ui.theme.CinetorRed
import com.example.ui.theme.CinetorRedSoft
import com.example.ui.theme.ObsidianSurfaceVariant
import com.example.ui.theme.OnAccent
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.launch

// ---------------------------------------------------------------------------
// Which show and episode a download is (read from its title, so older downloads group too)
// ---------------------------------------------------------------------------

/** [season] is 0 when the title names only an episode number. */
data class EpisodeTag(val show: String, val season: Int, val episode: Int, val name: String) {
    val key: String get() = show.lowercase().replace(Regex("\\s+"), " ")
    val shortLabel: String get() = if (season > 0) "S$season E$episode" else "E$episode"
}

object EpisodeTags {
    // "Show S1E2 · Name", "Show · S1 E2 Name", "Show • S01 E02"
    private val seasonEpisode = Regex("""^(.+?)[\s·•|\-–:]*\bS(\d{1,2})\s*E[Pp]?\s?(\d{1,4})\b[\s·•|\-–:]*(.*)$""")
    // "Show · E2 Name"
    private val episodeOnly = Regex("""^(.+?)\s*[·•]\s*E[Pp]?\s?(\d{1,4})\b[\s·•|\-–:]*(.*)$""")
    // "Show Episode 2"
    private val episodeWord = Regex("""^(.+?)[\s·•|\-–:]+(?:Episode|Ep)\.?\s*(\d{1,4})$""", RegexOption.IGNORE_CASE)
    // Season range some servers put in the show's own name: "Panchayat [Hindi] S1-S5"
    private val seasonTail = Regex("""[\s(\-–·•]+S\d{1,2}(\s*[-–]\s*S?\d{1,2})?\)?$""", RegexOption.IGNORE_CASE)

    fun of(title: String): EpisodeTag? {
        val t = title.trim()
        seasonEpisode.find(t)?.let { m ->
            val (show, s, e, name) = m.destructured
            return tag(show, s.toInt(), e.toInt(), name)
        }
        (episodeOnly.find(t) ?: episodeWord.find(t))?.let { m ->
            return tag(m.groupValues[1], 0, m.groupValues[2].toInt(), m.groupValues.getOrElse(3) { "" })
        }
        return null
    }

    private fun tag(show: String, season: Int, episode: Int, name: String): EpisodeTag {
        val clean = show.trim().replace(seasonTail, "").trim().ifBlank { show.trim() }
        val n = name.trim()
        val plain = n.equals("Episode $episode", true) || n.equals("E$episode", true)
        return EpisodeTag(clean, season, episode, if (plain) "" else n)
    }
}

/** One card on the Downloads page: a single video, or every downloaded episode of one show in order. */
sealed interface DownloadItem {
    data class Single(val entry: DownloadEntry) : DownloadItem
    data class Series(val key: String, val show: String, val episodes: List<Pair<EpisodeTag, DownloadEntry>>) : DownloadItem
}

/** Newest first, as before; a show sits where its newest episode is. */
internal fun groupDownloads(entries: List<DownloadEntry>): List<DownloadItem> {
    val tagged = entries.map { EpisodeTags.of(it.record.title) to it }
    val byShow = tagged.filter { it.first != null }.groupBy { it.first!!.key }
    val used = HashSet<String>()
    return tagged.mapNotNull { (tag, entry) ->
        if (tag == null) return@mapNotNull DownloadItem.Single(entry)
        if (!used.add(tag.key)) return@mapNotNull null
        DownloadItem.Series(
            key = tag.key,
            show = tag.show,
            episodes = byShow.getValue(tag.key).map { it.first!! to it.second }
                .sortedWith(compareBy({ it.first.season }, { it.first.episode }, { it.second.record.createdAt }))
        )
    }
}

/** The next downloaded episode of the same show (same quality when that episode is saved more than once). */
internal fun nextDownloaded(context: Context, record: DownloadRecord): Pair<EpisodeTag, DownloadRecord>? =
    nextDownloaded(DownloadStore.entries(context), record)

internal fun nextDownloaded(entries: List<DownloadEntry>, record: DownloadRecord): Pair<EpisodeTag, DownloadRecord>? {
    val now = EpisodeTags.of(record.title) ?: return null
    val order = compareBy<EpisodeTag>({ it.season }, { it.episode })
    val later = entries.filter { it.state == DownloadState.DONE }
        .mapNotNull { e -> EpisodeTags.of(e.record.title)?.let { it to e.record } }
        .filter { it.first.key == now.key && order.compare(it.first, now) > 0 }
    val first = later.minWithOrNull { a, b -> order.compare(a.first, b.first) }?.first ?: return null
    val copies = later.filter { it.first.season == first.season && it.first.episode == first.episode }
    return copies.firstOrNull { it.second.quality == record.quality } ?: copies.first()
}

/** The episode right after [now] when it is on its way (downloading, waiting or paused). */
internal fun comingNext(entries: List<DownloadEntry>, now: EpisodeTag): DownloadEntry? = entries
    .filter { it.state != DownloadState.DONE && it.state != DownloadState.FAILED }
    .firstOrNull { e -> EpisodeTags.of(e.record.title)?.let { it.key == now.key && it.season == now.season && it.episode == now.episode + 1 } == true }

/** Over the offline player when the next episode isn't saved: what is going on, and the way to get it. */
@Composable
internal fun NextNotSavedCard(
    episode: EpisodeTag,
    coming: DownloadEntry?,
    ready: Boolean,
    online: Boolean,
    onPlay: () -> Unit,
    onOpenShow: () -> Unit,
    onClose: () -> Unit
) {
    val nothing = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)).clickable(nothing, null, onClick = onClose),
        contentAlignment = Alignment.Center
    ) {
        val shape = RoundedCornerShape(26.dp)
        Column(
            Modifier
                .padding(20.dp)
                .width(340.dp)
                .clip(shape)
                // Black glass in every theme: the player around it is always dark.
                .darkGlass(shape, 0xFF26262B, 0xFF0D0D10)
                .clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null) {}
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(episode.show + " · " + episode.shortLabel, color = Color.White.copy(alpha = 0.6f), fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(8.dp))
            Text(
                when {
                    ready -> "পরের পর্ব তৈরি"
                    coming != null -> "পরের পর্ব এখনো ডাউনলোড হচ্ছে" + if (coming.totalBytes > 0L) " (${(coming.progress * 100).toInt()}%)" else ""
                    else -> "পরের পর্ব ডাউনলোড করা নেই"
                },
                color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
            Spacer(Modifier.height(6.dp))
            Text(
                when {
                    ready -> "এখনই চালানো যাবে।"
                    coming != null -> "শেষ হলে এখান থেকেই চালানো যাবে।"
                    online -> "সিরিজের পেজ থেকে ডাউনলোড করুন বা অনলাইনে দেখুন।"
                    else -> "নেট চালু করে সিরিজের পেজ থেকে ডাউনলোড করুন।"
                },
                color = Color.White.copy(alpha = 0.72f), fontSize = 13.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
            Spacer(Modifier.height(16.dp))
            Row {
                CardButton("বন্ধ করুন", Modifier.clip(CircleShape).darkGlass(CircleShape, 0xFF3A3A40, 0xFF1D1D21), Color.White, onClose)
                if (ready || (online && coming == null)) {
                    Spacer(Modifier.width(10.dp))
                    CardButton(if (ready) "চালান" else "পেজ খুলুন", Modifier.glassAccent(CircleShape), OnAccent, if (ready) onPlay else onOpenShow)
                }
            }
        }
    }
}

private fun Modifier.darkGlass(shape: androidx.compose.ui.graphics.Shape, top: Long, bottom: Long): Modifier = this
    .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(top), Color(bottom))), shape)
    .border(1.dp, androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.34f), Color.White.copy(alpha = 0.07f))), shape)

@Composable
private fun CardButton(text: String, look: Modifier, color: Color, onClick: () -> Unit) {
    Box(look.clickable(onClick = onClick).padding(horizontal = 22.dp, vertical = 11.dp), contentAlignment = Alignment.Center) {
        Text(text, color = color, fontSize = 14.sp, fontWeight = FontWeight.Bold)
    }
}

// ---------------------------------------------------------------------------
// How far each downloaded video was watched
// ---------------------------------------------------------------------------

data class WatchedState(val positionMs: Long, val durationMs: Long, val watched: Boolean) {
    val percent: Int
        get() = if (watched) 100
        else if (durationMs > 0L) (positionMs * 100 / durationMs).toInt().coerceIn(0, 99) else 0
}

object DownloadProgress {
    private const val PREFS = "cinedor_download_progress"
    /** The last 5% is credits: from there the video counts as fully watched. */
    private const val WATCHED_AT = 0.95

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun of(context: Context, id: Long): WatchedState? {
        val p = prefs(context).getString(id.toString(), null)?.split('|') ?: return null
        return WatchedState(
            p.getOrNull(0)?.toLongOrNull() ?: return null,
            p.getOrNull(1)?.toLongOrNull() ?: return null,
            p.getOrNull(2) == "1"
        )
    }

    fun save(context: Context, id: Long, positionMs: Long, durationMs: Long, ended: Boolean = false) {
        if (durationMs <= 0L || (positionMs < 3_000L && !ended)) return
        val finished = ended || positionMs >= durationMs * WATCHED_AT
        // Once watched it stays "Watched", also when it is played again.
        val watched = finished || of(context, id)?.watched == true
        val pos = if (finished) 0L else positionMs
        prefs(context).edit().putString(id.toString(), "$pos|$durationMs|${if (watched) 1 else 0}").apply()
    }

    /** Where to start playing: the saved spot, or the beginning after a full watch. */
    fun resumeAt(context: Context, id: Long): Long = of(context, id)?.positionMs ?: 0L

    fun remove(context: Context, id: Long) = prefs(context).edit().remove(id.toString()).apply()
}

// ---------------------------------------------------------------------------
// Pieces of the Downloads page
// ---------------------------------------------------------------------------

/** Shows left open stay open after coming back from the player. */
private val openShows = mutableStateMapOf<String, Boolean>()

private val WatchedGreen = Color(0xFF3EDC81)

/** "45% watched" with a thin bar, or a green "Watched (100%)". Nothing before the first play. */
@Composable
internal fun WatchProgressLine(state: WatchedState?, modifier: Modifier = Modifier) {
    if (state == null || state.percent <= 0) return
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f).height(4.dp).clip(CircleShape).background(ObsidianSurfaceVariant)) {
            Box(
                Modifier.fillMaxWidth(state.percent / 100f).fillMaxHeight().clip(CircleShape)
                    .background(if (state.watched) WatchedGreen else CinetorRed)
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            if (state.watched) "Watched (100%)" else "${state.percent}% watched",
            color = if (state.watched) WatchedGreen else TextSecondary,
            fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1
        )
    }
}

/** Every downloaded episode of one show: tap to open, episodes in order inside. */
@Composable
internal fun DownloadSeriesCard(
    series: DownloadItem.Series,
    onPlay: (DownloadRecord) -> Unit,
    onDelete: (DownloadRecord) -> Unit
) {
    val context = LocalContext.current
    val open = openShows[series.key] == true
    val watch = series.episodes.associate { (_, e) -> e.record.id to DownloadProgress.of(context, e.record.id) }
    val episodeCount = series.episodes.distinctBy { it.first.season to it.first.episode }.size
    val watchedCount = series.episodes.filter { watch[it.second.record.id]?.watched == true }
        .distinctBy { it.first.season to it.first.episode }.size
    val size = series.episodes.sumOf { it.second.totalBytes }
    val seasons = series.episodes.map { it.first.season }.distinct()
    val shape = RoundedCornerShape(18.dp)
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp).glassBubble(shape)
    ) {
        Row(
            Modifier.fillMaxWidth().clickable { openShows[series.key] = !open }.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.width(58.dp).height(82.dp).clip(RoundedCornerShape(10.dp)).background(ObsidianSurfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                val poster = series.episodes.firstOrNull { it.second.record.posterUrl.isNotBlank() }?.second?.record?.posterUrl
                if (poster != null) AsyncImage(
                    model = poster, contentDescription = series.show,
                    contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()
                ) else Icon(Icons.Rounded.Movie, contentDescription = null, tint = TextMuted)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    series.show, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                    maxLines = 2, overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "$episodeCount episode${if (episodeCount == 1) "" else "s"} • ${Formatter.formatShortFileSize(context, size)}",
                    color = TextSecondary, fontSize = 12.sp, maxLines = 1
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    if (watchedCount == episodeCount) "All watched" else "$watchedCount of $episodeCount watched",
                    color = if (watchedCount == episodeCount) WatchedGreen else TextMuted,
                    fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1
                )
            }
            Icon(
                if (open) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                contentDescription = if (open) "Hide episodes" else "Show episodes",
                tint = TextSecondary, modifier = Modifier.size(28.dp)
            )
        }
        AnimatedVisibility(open) {
            Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                var lastSeason = -1
                series.episodes.forEach { (tag, entry) ->
                    if (seasons.size > 1 && tag.season != lastSeason) {
                        lastSeason = tag.season
                        Text(
                            if (tag.season > 0) "Season ${tag.season}" else "Episodes",
                            color = TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(start = 14.dp, top = 8.dp, bottom = 2.dp)
                        )
                    }
                    EpisodeRow(tag, entry, watch[entry.record.id], { onPlay(entry.record) }, { onDelete(entry.record) })
                }
            }
        }
    }
}

@Composable
private fun EpisodeRow(
    tag: EpisodeTag,
    entry: DownloadEntry,
    watched: WatchedState?,
    onPlay: () -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onPlay).padding(start = 12.dp, end = 4.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val seen = watched?.watched == true
        Box(
            Modifier.size(38.dp).clip(CircleShape).background(if (seen) WatchedGreen.copy(alpha = 0.18f) else CinetorRed),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                if (seen) Icons.Rounded.Check else Icons.Rounded.PlayArrow,
                contentDescription = "Play episode ${tag.episode}",
                tint = if (seen) WatchedGreen else OnAccent, modifier = Modifier.size(21.dp)
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("Episode ${tag.episode}", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            if (tag.name.isNotBlank()) androidx.compose.material3.Text(
                tag.name, color = TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(3.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    entry.record.quality, color = CinetorRed, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                    modifier = Modifier.clip(CircleShape).background(CinetorRedSoft).padding(horizontal = 7.dp, vertical = 1.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(Formatter.formatShortFileSize(context, entry.totalBytes), color = TextMuted, fontSize = 11.sp, maxLines = 1)
            }
            WatchProgressLine(watched, Modifier.padding(top = 6.dp))
        }
        Spacer(Modifier.width(4.dp))
        SaveToGalleryButton(entry.record)
        IconButton(onClick = onDelete, modifier = Modifier.size(40.dp)) {
            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete download", tint = TextMuted, modifier = Modifier.size(21.dp))
        }
    }
}

/** Saves a copy to the Gallery (Movies/Cinedor) to watch, share or move it anywhere. */
@Composable
internal fun SaveToGalleryButton(record: DownloadRecord) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    IconButton(enabled = !saving, modifier = Modifier.size(40.dp), onClick = {
        saving = true
        Toast.makeText(context, "Saving to Gallery…", Toast.LENGTH_SHORT).show()
        scope.launch {
            val r = GallerySaver.save(context, record)
            saving = false
            Toast.makeText(
                context,
                if (r.isSuccess) "Saved to Gallery · Movies/Cinedor" else "Couldn't save: " + (r.exceptionOrNull()?.message ?: "error"),
                Toast.LENGTH_LONG
            ).show()
        }
    }) {
        if (saving) CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(18.dp), color = CinetorRed)
        else Icon(Icons.Rounded.SaveAlt, contentDescription = "Save to Gallery", tint = TextMuted, modifier = Modifier.size(21.dp))
    }
}
