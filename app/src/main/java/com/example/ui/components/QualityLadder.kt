package com.example.ui.components

import com.example.data.model.StreamOption

/**
 * Quality steps (play + download). Only the qualities a video really has are shown;
 * if a video's labels can't be read, the full list is shown with closest-quality fallback.
 */
object QualityLadder {
    data class Step(val value: Int, val label: String, val badge: String)

    val steps = listOf(
        Step(2160, "2160p", "4K"),
        Step(1440, "1440p", "2K"),
        Step(1080, "1080p", "FHD"),
        Step(720, "720p", "HD"),
        Step(480, "480p", "SD"),
        Step(360, "360p", "SD")
    )

    /** Number like 1080 from labels such as "1080p", "FHD", "4K", "HD 720". */
    fun valueOf(label: String): Int = com.example.data.remote.QualityPlan.valueOf(label)

    fun valueOf(option: StreamOption): Int = valueOf(option.quality.ifBlank { option.label })

    /** The step a stream belongs to (closest step). */
    fun stepFor(value: Int): Step? =
        if (value <= 0) null else steps.minByOrNull { kotlin.math.abs(it.value - value) }

    fun available(streams: List<StreamOption>): Set<Int> =
        streams.mapNotNull { stepFor(valueOf(it))?.value }.toSet()

    /** Steps to show: just the ones this video actually has. */
    fun shownSteps(available: Set<Int>): List<Step> =
        steps.filter { it.value in available }.ifEmpty { steps }

    /**
     * Best stream for [target]: exact step if present, otherwise the highest quality below it,
     * otherwise the lowest quality above it.
     */
    fun pick(streams: List<StreamOption>, target: Int, preferAudio: String? = null): StreamOption? {
        if (streams.isEmpty()) return null
        // Save-only entries (no player, only a download page) are never picked to play while a player exists.
        val playable = streams.filter { it.url.isNotBlank() }.ifEmpty { streams }
        val heard = playable.filter { it.url !in SilentStreams.urls }.ifEmpty { playable }
        val pool = preferAudio?.let { a -> heard.filter { it.audioLanguage == a }.ifEmpty { heard } } ?: heard
        val withValue = pool.map { it to valueOf(it) }
        // "Auto" was playing: another Auto, else the usual quality; never the smallest one.
        if (target <= 0) return withValue.firstOrNull { it.second <= 0 }?.first ?: pick(pool, 1080)
        val exact = withValue.firstOrNull { stepFor(it.second)?.value == target }
        if (exact != null) return exact.first
        val below = withValue.filter { it.second in 1 until target }.maxByOrNull { it.second }
        if (below != null) return below.first
        val above = withValue.filter { it.second > target }.minByOrNull { it.second }
        return (above ?: withValue.first()).first
    }

    /** Which server a link is from ("… • Server 2"), or null when it isn't marked. */
    fun serverOf(option: StreamOption): Int? =
        Regex("Server\\s*(\\d{1,2})", RegexOption.IGNORE_CASE).find(option.label)?.groupValues?.get(1)?.toIntOrNull()

    /** "HEVC" for x265 / HEVC files (smaller files of the same quality), else "". */
    fun variantOf(option: StreamOption): String =
        if (Regex("hevc|x265|10\\s?-?bit", RegexOption.IGNORE_CASE).containsMatchIn(option.quality + " " + option.label)) "HEVC" else ""

    /** One choice per quality, variant (HEVC) AND server, so 720p and 720p HEVC, Server 1 and 2 all show. */
    data class Choice(val step: Step?, val server: Int?, val stream: StreamOption, val variant: String = "", val audio: String = "") {
        val title: String get() = (step?.label ?: stream.quality.ifBlank { "Auto" }) + if (variant.isNotBlank() && step != null) " $variant" else ""
        val badge: String? get() = step?.badge
        // Viewers never see the word "Server": the sources show as Cinedor 1, Cinedor 2…
        val serverText: String get() = com.example.data.remote.TitleVersions.displayName(server)
    }

    /**
     * Every server's links, one per quality, variant, server AND language. With [preferAudio] (the
     * language playing now) its links come first; the other servers' links in other languages
     * follow (each shows its language), so no server's qualities are hidden.
     */
    fun choices(
        streams: List<StreamOption>,
        preferAudio: String? = null,
        /** The admin's order for this list (watching or saving); links without a place come after. */
        rank: (StreamOption) -> Int? = { it.playRank }
    ): List<Choice> {
        val pool = streams
        val byQuality = compareByDescending<Choice> { it.step?.value ?: 0 }.thenBy { it.variant }.thenBy { it.server ?: 0 }
        val all = pool
            .groupBy { listOf(stepFor(valueOf(it))?.value ?: 0, serverOf(it) ?: 0, variantOf(it), it.audioLanguage) }
            .map { (key, list) -> Choice(stepFor(key[0] as Int), serverOf(list.first()), list.first(), key[2] as String, list.first().audioLanguage) }
        if (all.any { rank(it.stream) != null }) return all.sortedWith(compareBy<Choice> { rank(it.stream) ?: Int.MAX_VALUE }.then(byQuality))
        if (preferAudio == null) return all.sortedWith(byQuality)
        val (same, other) = all.partition { it.audio == preferAudio }
        return same.sortedWith(byQuality) + other.sortedWith(byQuality)
    }

    /** Same idea for video tracks inside an HLS stream (labels like "720p"). */
    fun pickTrack(tracks: List<PlayerTrackOption>, target: Int): PlayerTrackOption? {
        if (tracks.isEmpty()) return null
        val withValue = tracks.map { it to valueOf(it.label) }
        withValue.firstOrNull { stepFor(it.second)?.value == target }?.let { return it.first }
        withValue.filter { it.second in 1 until target }.maxByOrNull { it.second }?.let { return it.first }
        return withValue.filter { it.second > target }.minByOrNull { it.second }?.first ?: tracks.first()
    }
}
