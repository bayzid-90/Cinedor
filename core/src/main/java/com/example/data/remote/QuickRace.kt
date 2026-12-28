package com.example.data.remote

import com.example.data.model.CaptionTrack
import com.example.data.model.StreamOption
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Start-up: every server that is switched on is asked for the title at the same moment, and the first
 * one with a video that is right (this title, this episode, this language) plays at once, whatever its
 * size and whichever server the admin likes best: nobody waits for a better one. A slow or dead
 * server never holds the others up. What is late joins the quality list afterwards (the full pass).
 */
object QuickRace {
    /** [own] = the opened title's own server. [sure] = certainly the same film or episode. */
    class Answer(
        val server: Int,
        val streams: List<StreamOption>,
        val captions: List<CaptionTrack> = emptyList(),
        val own: Boolean = false,
        val sure: Boolean = true
    )

    /** One server to ask. [pages] = it only has web players, which nobody waits for while files may come. */
    class Runner(val server: Int, val pages: Boolean = false, val ask: suspend () -> Answer?)

    /** The most a viewer waits altogether. */
    const val MAX_MS = 10_000L
    /** How long a second choice (another language) waits for a better one. */
    const val SECOND_MS = 5_000L
    /** How long the right language waits when only the name or year isn't quite the same. */
    const val NEAR_MS = 1_000L
    /** How long the title's own web player waits for a file. */
    const val OWN_MS = 3_500L

    /** 3 = play it now, 2 = right but a small picture or its own web player, 1 = second choice, 0 = nothing to play. */
    fun grade(a: Answer, language: String): Int {
        val files = a.streams.filter { QualityPlan.watch(it) == QualityPlan.Watch.PLAYER }
        if (files.isEmpty()) return if (a.own && a.streams.any { QualityPlan.watch(it) == QualityPlan.Watch.WEB_PAGE }) 2 else 0
        val right = files.filter { (a.own || a.sure && speaks(it, language)) && !manyEpisodes(it) }
        if (right.isEmpty()) return 1
        return if (right.any { big(it) }) 3 else 2
    }

    /** 720p or more, or an "Auto" link that holds every size. */
    private fun big(o: StreamOption) = QualityPlan.valueOf(o.quality).let { it == 0 || it >= 700 }

    /** The right language and a file of its own; just not certainly the same name and year. */
    private fun near(a: Answer, language: String) =
        a.streams.any { QualityPlan.watch(it) == QualityPlan.Watch.PLAYER && speaks(it, language) && !manyEpisodes(it) }

    private fun manyEpisodes(o: StreamOption) = QualityPlan.qualityName(o).endsWith("many episodes")

    /** [language] = what the opened copy is heard in; "" = the film's own sound. */
    private fun speaks(o: StreamOption, language: String): Boolean {
        val l = o.audioLanguage.lowercase()
        if (language.isNotBlank()) return language.lowercase() in l
        return l.isBlank() || "orig" in l || "english" in l || "dual" in l || "multi" in l || "+" in l
    }

    /** What had arrived when one was good enough, the best first. */
    suspend fun run(
        scope: CoroutineScope,
        runners: List<Runner>,
        language: String,
        now: () -> Long = System::currentTimeMillis
    ): List<Answer> {
        val inbox = Channel<Pair<Runner, Answer?>>(Channel.UNLIMITED)
        val jobs = runners.map { r ->
            scope.launch { inbox.trySend(r to runCatching { r.ask() }.getOrNull()) }
        }
        val waiting = runners.toMutableSet()
        val got = mutableListOf<Answer>()
        val start = now()
        var until = start + MAX_MS
        while (waiting.isNotEmpty()) {
            val left = until - now()
            if (left <= 0) break
            val (r, a) = withTimeoutOrNull(left) { inbox.receive() } ?: break
            waiting -= r
            if (a != null && a.streams.isNotEmpty()) {
                got += a
                val g = grade(a, language)
                if (g >= 2 && hasFile(a)) {
                    // Others that answered in the same moment are taken along.
                    while (true) inbox.tryReceive().getOrNull()?.second?.takeIf { it.streams.isNotEmpty() }?.let { got += it } ?: break
                    break
                }
                if (g == 2) until = minOf(until, now() + OWN_MS)
                // A file of many episodes may show another episode: everyone else is heard out first.
                if (g == 1 && a.streams.any { !manyEpisodes(it) }) until = minOf(until, now() + if (near(a, language)) NEAR_MS else SECOND_MS)
            }
            // Only web players are still out: a file that is here doesn't wait for them.
            if (waiting.all { it.pages } && got.any { grade(it, language) > 0 }) break
        }
        jobs.forEach { it.cancel() }
        val best = got.sortedByDescending { grade(it, language) * 8 + (if (near(it, language)) 4 else 0) + if (it.own) 1 else 0 }
        // Only second choices: the nearest one alone (another could be picked for its bigger number).
        if (best.isEmpty() || grade(best.first(), language) < 2) return best.take(1)
        // Next to a right one, a second choice isn't offered yet, nor a web player next to a file:
        // they could be picked for their bigger number. The full list brings them.
        val right = best.filter { grade(it, language) >= 2 }
        return right.filter(::hasFile).ifEmpty { right }
    }

    private fun hasFile(a: Answer) = a.streams.any { QualityPlan.watch(it) == QualityPlan.Watch.PLAYER }

    /**
     * The links playback may begin with. Next to an "Auto" link (it starts small and climbs by itself)
     * the fixed sizes of the same server wait for the full list; so do HEVC files next to plain ones.
     */
    fun lightFirst(list: List<StreamOption>): List<StreamOption> {
        if (list.any { it.playRank != null }) return list
        val autos = list.filter { it.format.equals("HLS", true) && QualityPlan.valueOf(it.quality) == 0 && !it.playOff }.map { QualityPlan.serverOf(it) }.toSet()
        fun hevc(o: StreamOption) = "HEVC" in QualityPlan.qualityName(o)
        val light = list.filter { QualityPlan.serverOf(it) !in autos || QualityPlan.valueOf(it.quality) == 0 }
        return if (light.any { !hevc(it) && QualityPlan.watch(it) == QualityPlan.Watch.PLAYER && QualityPlan.valueOf(it.quality) >= 700 }) light.filterNot(::hevc) else light
    }
}
