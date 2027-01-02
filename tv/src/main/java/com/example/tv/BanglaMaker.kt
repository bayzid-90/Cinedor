package com.example.tv

import android.content.Context
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** One line of a subtitle and when it is on the screen. */
class SubLine(val startMs: Long, val endMs: Long, val text: String)

/**
 * Bangla from a subtitle in another language, made on the TV itself (Google ML Kit). It starts at the place being
 * watched, so the first lines are there in moments; a sentence that runs over several lines is translated whole.
 */
class BanglaMaker(val lines: List<SubLine>, private val cache: File?) {
    private val groups = group(lines)
    private val done = arrayOfNulls<String>(lines.size)
    private val made = BooleanArray(groups.size)
    @Volatile var ready = false; private set

    /** What to show at [ms]: null before it is translated or when nobody speaks. */
    fun at(ms: Long): String? {
        var lo = 0; var hi = lines.size - 1; var i = -1
        while (lo <= hi) { val m = (lo + hi) / 2; if (lines[m].startMs <= ms) { i = m; lo = m + 1 } else hi = m - 1 }
        return if (i >= 0 && ms < lines[i].endMs) done[i] else null
    }

    /** Translates everything, from [now] on first. Throws when the translator doesn't work at all. */
    suspend fun run(now: () -> Long, progress: (Float) -> Unit, say: suspend (String) -> String) {
        val kept = cache?.takeIf { it.length() > 0 }?.let { f -> withContext(Dispatchers.IO) { runCatching { f.readText().split(MARK) }.getOrNull() } }
        if (kept != null && kept.size == lines.size) {
            kept.forEachIndexed { i, s -> done[i] = s }; ready = true; progress(1f); return
        }
        var failed = 0; var count = 0
        while (count < groups.size) {
            val at = now()
            val g = groups.indices.firstOrNull { !made[it] && lines[groups[it].last].endMs >= at } ?: made.indexOfFirst { !it }
            if (g < 0) break
            val r = groups[g]
            val whole = r.joinToString(" ") { lines[it].text }
            val bangla = try { say(whole) } catch (e: CancellationException) { throw e } catch (e: Exception) {
                try { say(whole) } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
            }
            if (bangla.isNullOrBlank()) {
                failed++
                if (failed >= 5 && failed > count / 2) throw IllegalStateException("The translator doesn't answer")
            } else split(bangla, r.map { lines[it].text.length }).forEachIndexed { k, s -> done[r.first + k] = s }
            made[g] = true; count++; ready = true
            if (count % 5 == 0) progress(count / groups.size.toFloat())
        }
        // Only a whole translation is kept: one with holes would stay broken for good.
        if (failed == 0 && cache != null) withContext(Dispatchers.IO) { runCatching { cache.parentFile?.mkdirs(); cache.writeText(done.joinToString(MARK) { it.orEmpty() }) } }
        progress(1f)
    }

    companion object {
        private const val MARK = "\u0001"
        private val TIME = Regex("(?:(\\d{1,3}):)?(\\d{1,2}):(\\d{2})[.,](\\d{1,3})")

        /** SRT and WebVTT alike, in the order they are shown. */
        fun parse(text: String): List<SubLine> = text.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n').split(Regex("\n\\s*\n")).mapNotNull { block ->
            val l = block.trim().lines()
            val t = l.indexOfFirst { "-->" in it }
            if (t < 0) return@mapNotNull null
            val times = TIME.findAll(l[t]).take(2).map { m ->
                val (h, m1, s, f) = m.destructured
                ((h.toLongOrNull() ?: 0) * 3600 + m1.toLong() * 60 + s.toLong()) * 1000 + f.padEnd(3, '0').toLong()
            }.toList()
            val body = clean(l.drop(t + 1).joinToString(" "))
            if (times.size < 2 || body.isBlank() || times[1] <= times[0]) null else SubLine(times[0], times[1], body)
        }.sortedBy { it.startMs }.distinctBy { it.startMs to it.text }

        fun clean(s: String): String = s.replace(Regex("<[^>]+>|\\{\\\\[^}]*\\}"), "").replace("&amp;", "&").replace("&nbsp;", " ").replace("&#39;", "'").replace("&quot;", "\"")
            .replace(Regex("\\s+"), " ").trim()

        /** Lines that are one sentence belong together: until it ends, a pause comes, or it gets long. */
        fun group(l: List<SubLine>): List<IntRange> {
            val out = mutableListOf<IntRange>(); var from = 0; var long = 0
            for (i in l.indices) {
                long += l[i].text.length
                val ends = l[i].text.trimEnd('"', '\'', ')', ']', '”', '’', '♪', ' ').lastOrNull()?.let { it in ".?!…।:" } ?: true
                val next = l.getOrNull(i + 1)
                if (next == null || ends || next.startMs - l[i].endMs > 1_200 || next.text.startsWith("-") || i - from >= 2 || long > 160) { out += from..i; from = i + 1; long = 0 }
            }
            return out
        }

        /** The sentence goes back onto its lines, each about as long as it was. */
        fun split(s: String, sizes: List<Int>): List<String> {
            if (sizes.size == 1) return listOf(s.trim())
            val words = s.trim().split(Regex("\\s+")); val all = words.sumOf { it.length + 1 }.toFloat(); val want = sizes.sum().coerceAtLeast(1)
            val out = mutableListOf<String>(); var w = 0; var used = 0; var goal = 0f
            sizes.forEachIndexed { i, n ->
                goal += all * n / want
                val b = StringBuilder()
                while (w < words.size && (i == sizes.lastIndex || used + (words[w].length + 1) / 2f <= goal)) { b.append(words[w]).append(' '); used += words[w].length + 1; w++ }
                out += b.toString().trim()
            }
            return out
        }

        /** "en", "eng", "en-US" and "English" → the translator's own "en"; null when it can't read that language. */
        fun languageOf(language: String, label: String = ""): String? {
            val raw = language.trim().lowercase().replace('_', '-').substringBefore('-').ifBlank { label.trim().lowercase() }
            val two = if (raw.length == 2) raw else Locale.getISOLanguages().firstOrNull { c ->
                val x = Locale.forLanguageTag(c)
                x.getDisplayLanguage(Locale.ENGLISH).equals(raw, true) || raw.length == 3 && runCatching { x.isO3Language }.getOrNull() == raw
            } ?: OLD[raw]
            return two?.let { TranslateLanguage.fromLanguageTag(it) }
        }
        private val OLD = mapOf("fre" to "fr", "ger" to "de", "chi" to "zh", "may" to "ms", "per" to "fa", "dut" to "nl", "gre" to "el", "rum" to "ro", "cze" to "cs")

        fun cacheFile(context: Context, text: String): File = File(File(context.cacheDir, "bangla_subs"), "${text.hashCode()}_${text.length}")
    }
}

/** The TV's own translator into Bangla. Fetches what it needs (about 30 MB a language, once). Close it after use. */
class BanglaTranslator(language: String) {
    private val it = Translation.getClient(TranslatorOptions.Builder().setSourceLanguage(language).setTargetLanguage(TranslateLanguage.BENGALI).build())
    suspend fun prepare() { it.downloadModelIfNeeded(DownloadConditions.Builder().build()).wait() }
    suspend fun say(s: String): String = it.translate(s).wait()
    fun close() = it.close()

    private suspend fun <T> com.google.android.gms.tasks.Task<T>.wait(): T = suspendCancellableCoroutine { c ->
        addOnSuccessListener { c.resume(it) }; addOnFailureListener { c.resumeWithException(it) }; addOnCanceledListener { c.cancel() }
    }
}
