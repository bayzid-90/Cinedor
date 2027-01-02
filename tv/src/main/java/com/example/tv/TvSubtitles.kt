package com.example.tv

import com.example.data.remote.StreamHttp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import okhttp3.Request

/** Subtitles outside the video view: which ones really have text. */
object TvSubtitles {
    fun isBangla(language: String?, label: String?): Boolean {
        val l = language.orEmpty().lowercase(); val n = label.orEmpty().lowercase()
        return l == "bn" || l == "ben" || l.startsWith("bn-") || "bangla" in n || "bengali" in n || "বাংলা" in n
    }

    fun isEnglish(language: String?, label: String?): Boolean =
        language.orEmpty().lowercase().let { it == "en" || it == "eng" || it.startsWith("en-") } || "english" in label.orEmpty().lowercase()

    /** "Arabic" for "ar", "اَلْعَرَبِيَّةُ" and "Arabic" alike, so one language is one row; Bangla is written in Bangla. */
    fun nameOf(language: String, label: String): String {
        if (isBangla(language, label)) return "বাংলা"
        val code = language.trim().replace('_', '-') // "in_id" is Indonesian
        val english = if (code.length in 2..3 || code.getOrNull(2) == '-') java.util.Locale.forLanguageTag(code).getDisplayLanguage(java.util.Locale.ENGLISH) else code
        return english.takeIf { it.isNotBlank() && !it.equals(code, true) || code.length > 3 } ?: label.ifBlank { code.ifBlank { "Subtitle" } }
    }

    /** Some servers list a Bangla subtitle whose file is empty: only one with lines in it counts. */
    fun hasLines(text: String): Boolean = Regex("-->").findAll(text).take(5).count() == 5

    /** A subtitle's text; a playlist's pieces (HLS) are put together. Null when it can't be read. */
    suspend fun read(url: String, headers: Map<String, String>): String? = runInterruptible(Dispatchers.IO) {
        runCatching {
            val first = get(url, headers) ?: return@runCatching null
            if (!first.trimStart('\uFEFF', ' ', '\n').startsWith("#EXTM3U")) return@runCatching first
            val base = java.net.URI(url)
            first.lines().map { it.trim() }.filter { it.isNotBlank() && !it.startsWith("#") }.distinct().take(3000)
                .chunked(8).joinToString("\n\n") { eight ->
                    // Eight at a time: a film can have hundreds of pieces.
                    eight.map { java.util.concurrent.CompletableFuture.supplyAsync { runCatching { get(base.resolve(it).toString(), headers) }.getOrNull().orEmpty() } }.joinToString("\n\n") { it.get() }
                }
        }.getOrNull()
    }

    private fun get(url: String, headers: Map<String, String>): String? {
        val b = Request.Builder().url(url)
        headers.forEach { (k, v) -> b.header(k, v) }
        return StreamHttp.client.newCall(b.build()).execute().use { r -> if (r.isSuccessful) r.body?.string() else null }
    }

    /** Really Bangla, whatever it calls itself: some files named so are in another language or unreadable. */
    fun isInBangla(text: String): Boolean = text.count { it in '\u0980'..'\u09FF' } > 200

    /** A file much longer than the video belongs to something else. */
    fun fits(text: String, videoMs: Long): Boolean =
        videoMs <= 0 || (BanglaMaker.parse(text).lastOrNull()?.startMs ?: 0) <= videoMs + 5 * 60_000
}
