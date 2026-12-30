package com.example.tv

import android.content.Context
import android.net.Uri
import com.example.data.model.CaptionTrack
import com.example.data.remote.StreamHttp
import com.example.ui.components.SubtitleTranslator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import okhttp3.Request
import java.io.File

/** Subtitles outside the video view: which ones really have text, and Bangla made from another language. */
object TvSubtitles {
    private val bangla = SubtitleTranslator.languages.first { it.code == "bn" }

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
            first.lines().map { it.trim() }.filter { it.isNotBlank() && !it.startsWith("#") }.take(600)
                .joinToString("\n\n") { get(base.resolve(it).toString(), headers).orEmpty() }
        }.getOrNull()
    }

    private fun get(url: String, headers: Map<String, String>): String? {
        val b = Request.Builder().url(url)
        headers.forEach { (k, v) -> b.header(k, v) }
        return StreamHttp.client.newCall(b.build()).execute().use { r -> if (r.isSuccessful) r.body?.string() else null }
    }

    /** [text] (SRT or VTT in [language]) in Bangla, made on the TV itself. The same text is translated only once. */
    suspend fun toBangla(context: Context, text: String, language: String, onProgress: (Float) -> Unit): CaptionTrack {
        val dir = File(context.cacheDir, "ai_source").apply { mkdirs() }
        val file = File(dir, "${text.hashCode()}_${text.length}.txt")
        runInterruptible(Dispatchers.IO) { if (file.length() == 0L) file.writeText(text) }
        return SubtitleTranslator.translate(context, CaptionTrack(file.name, language, "", Uri.fromFile(file).toString()), bangla, onProgress)
    }
}
