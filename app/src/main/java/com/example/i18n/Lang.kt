package com.example.i18n

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.material3.LocalTextStyle
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

/**
 * The language of the app's own texts. The code writes them in English (a few in Bangla);
 * assets/lang.txt and lang_bn.txt hold the same texts in the other languages. A text without a
 * translation stays as it is written. Names of films, people and channels are never looked up.
 */
object Lang {
    /** The languages by their column in lang.txt, with their own name (so anybody finds theirs again). */
    private val columns = listOf("en", "hi", "bn", "ar", "fr", "id", "ur")
    private val ownNames = mapOf("hi" to "हिन्दी", "bn" to "বাংলা", "ar" to "العربية", "fr" to "Français", "id" to "Bahasa Indonesia", "ur" to "اردو")
    val count: Int get() = columns.size
    fun ownName(code: String): String? = ownNames[code]

    private const val PREFS = "cinedor_lang"
    private const val KEY = "code"

    private class Pattern(val find: Regex, val to: String)

    private class Table(val code: String, val exact: Map<String, String>, val patterns: List<Pattern>) {
        val seen = java.util.concurrent.ConcurrentHashMap<String, String>()
        /** Arabic letters join: spacing between them breaks the words. */
        val joined = code == "ar" || code == "ur"
    }

    /** Null = never chosen: everything stays as it is written in the code. */
    private var table by mutableStateOf<Table?>(null)
    val code: String? get() = table?.code
    internal val joined: Boolean get() = table?.joined == true

    /** On start, before the first screen: the language chosen last time. */
    fun load(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)?.let { use(context, it) }
    }

    /** Chosen in Settings: every open page changes at once, and it stays after a restart. */
    fun choose(context: Context, code: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, code).apply()
        use(context, code)
    }

    /** A language picked in an older version, when only the servers were told about it. */
    fun takeOver(context: Context, code: String) {
        if (code != "en" && !context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).contains(KEY)) choose(context, code)
    }

    fun use(context: Context, code: String?) {
        table = if (code == null || code !in columns) null else runCatching { read(context, code) }.getOrNull()
    }

    private fun rows(context: Context, file: String): List<List<String>> = context.assets.open(file).bufferedReader().useLines { all ->
        all.filter { it.isNotBlank() && !it.startsWith("#") }.map { it.replace("\\n", "\n").split('|') }.filter { it.size == columns.size }.toList()
    }

    private fun read(context: Context, code: String): Table {
        val pairs = ArrayList<Pair<String, String>>()
        val col = columns.indexOf(code)
        if (col > 0) rows(context, "lang.txt").forEach { pairs += it[0] to it[col] }
        // The Bangla texts of the code: Bangla|English|Hindi|Arabic|…
        val col2 = when (code) { "bn" -> 0; "en" -> 1; "hi" -> 2; else -> col }
        if (col2 > 0) rows(context, "lang_bn.txt").forEach { pairs += it[0] to it[col2] }
        val (open, fixed) = pairs.partition { "{n}" in it.first || "{s}" in it.first }
        val patterns = open.map { (from, to) ->
            val find = Regex.escape(from).replace("{n}", "\\E([\\d.,]+)\\Q").replace("{s}", "\\E(.{1,60}?)\\Q")
            Pattern(Regex("^$find$"), to)
        }
        return Table(code, fixed.toMap(), patterns)
    }

    fun tr(s: String): String {
        val t = table ?: return s
        if (s.isBlank()) return s
        t.exact[s]?.let { return it }
        if (s.length > 120) return s
        t.seen[s]?.let { return it }
        var out = s
        for (p in t.patterns) {
            val m = p.find.find(s) ?: continue
            var i = 1
            out = Regex("\\{[ns]\\}").replace(p.to) { _ -> m.groupValues[i++].let { a -> t.exact[a] ?: a } }
            break
        }
        if (t.seen.size > 3000) t.seen.clear()
        t.seen[s] = out
        return out
    }
}

/** The app's own text in the chosen language. */
fun tr(s: String): String = Lang.tr(s)

/** Material's Text, in the chosen language. For names of films, people and channels use Material's own. */
@Composable
fun Text(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontStyle: FontStyle? = null,
    fontWeight: FontWeight? = null,
    fontFamily: FontFamily? = null,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    textDecoration: TextDecoration? = null,
    textAlign: TextAlign? = null,
    lineHeight: TextUnit = TextUnit.Unspecified,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    minLines: Int = 1,
    onTextLayout: ((TextLayoutResult) -> Unit)? = null,
    style: TextStyle = LocalTextStyle.current
) = androidx.compose.material3.Text(
    tr(text), modifier, color, fontSize, fontStyle, fontWeight, fontFamily, if (Lang.joined) 0.sp else letterSpacing,
    textDecoration, if (Lang.joined) leftForStart(textAlign ?: style.textAlign) else textAlign, lineHeight, overflow, softWrap, maxLines, minLines, onTextLayout,
    // Arabic and Urdu read from the right inside a line; the page itself stays as it is.
    if (Lang.joined) style.copy(textDirection = TextDirection.ContentOrLtr) else style
)

private fun leftForStart(a: TextAlign) = if (a == TextAlign.Unspecified || a == TextAlign.Start) TextAlign.Left else a

@Composable
fun Text(
    text: AnnotatedString,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontStyle: FontStyle? = null,
    fontWeight: FontWeight? = null,
    fontFamily: FontFamily? = null,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    textDecoration: TextDecoration? = null,
    textAlign: TextAlign? = null,
    lineHeight: TextUnit = TextUnit.Unspecified,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    minLines: Int = 1,
    inlineContent: Map<String, androidx.compose.foundation.text.InlineTextContent> = mapOf(),
    onTextLayout: (TextLayoutResult) -> Unit = {},
    style: TextStyle = LocalTextStyle.current
) = androidx.compose.material3.Text(
    text, modifier, color, fontSize, fontStyle, fontWeight, fontFamily, letterSpacing,
    textDecoration, textAlign, lineHeight, overflow, softWrap, maxLines, minLines, inlineContent, onTextLayout, style
)

/** Android's Toast, in the chosen language. */
object Toast {
    const val LENGTH_SHORT = android.widget.Toast.LENGTH_SHORT
    const val LENGTH_LONG = android.widget.Toast.LENGTH_LONG
    fun makeText(context: Context, text: CharSequence, duration: Int): android.widget.Toast =
        android.widget.Toast.makeText(context, if (text is String) tr(text) else text, duration)
}
