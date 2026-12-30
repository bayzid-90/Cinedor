package com.example.data.remote

import com.example.data.model.MediaItem
import com.example.data.model.StreamOption

/**
 * The links a TV can play, the one to start with first. The TV has a plain player and one screen, so
 * unlike the phone it takes them from the top: the admin's order (Quality page) when the title has one,
 * otherwise the language that was opened, then a link that adapts by itself, then the best size.
 */
object TvOrder {

    /** Shorter than this is no film and no episode: a site's own notice stands in the video's place. */
    const val SHORTEST_MS = 45_000L

    fun plays(o: StreamOption): Boolean = QualityPlan.watch(o) == QualityPlan.Watch.PLAYER && !ServiceClip.isOne(o.url)

    fun of(item: MediaItem, list: List<StreamOption>): List<StreamOption> {
        val files = QualityPlan.toWatch(list).filter(::plays).distinctBy { it.url }
        if (files.any { it.playRank != null }) return files.sortedBy { it.playRank ?: Int.MAX_VALUE }
        val dub = TitleVersions.languageOf(item).lowercase().takeIf { it != "original" }
        val own = if (dub == null) ownLanguage(files) else null
        return files.withIndex().sortedWith(compareBy({ language(it.value, dub, own) }, { size(it.value) }, { it.index })).map { it.value }
    }

    /**
     * What the film is spoken in when nobody says "Original": English when a server has it, else the
     * language most of the links name (a Hindi film is "Hindi" everywhere, next to a dub or two).
     */
    private fun ownLanguage(files: List<StreamOption>): String? {
        val named = files.map { it.audioLanguage.trim().lowercase() }.filter { it.isNotBlank() }
        if (named.any { "orig" in it || "english" in it }) return null
        return named.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
    }

    /** 0 = the language that was opened, 1 = the server doesn't say, 2 = another one. */
    private fun language(o: StreamOption, dub: String?, own: String?): Int {
        val l = o.audioLanguage.trim().lowercase()
        if (dub != null) return if (dub in l) 0 else if (l.isBlank()) 1 else 2
        return when {
            "orig" in l || "english" in l || own != null && own in l -> 0
            l.isBlank() -> 1
            else -> 2
        }
    }

    /** Auto first (it starts at once and climbs), then 1080p, 720p, bigger, smaller; HEVC after plain files. */
    private fun size(o: StreamOption): Int {
        val v = QualityPlan.valueOf(o.quality)
        val place = when {
            v == 0 && o.format.equals("HLS", true) -> 0
            v in 900..1200 -> 1
            v in 600..899 -> 2
            v > 1200 -> 3
            v == 0 -> 4
            else -> 5
        }
        return place * 2 + if ("HEVC" in QualityPlan.qualityName(o)) 9 else 0
    }
}
