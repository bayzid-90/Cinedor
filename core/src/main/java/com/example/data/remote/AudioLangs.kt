package com.example.data.remote

/**
 * One clean name per audio language, so "Hindi", "Hindi Dub", "Hindi (Dubbed)" and "hin" all show
 * as a single "Hindi", and a fixed order: Original, Hindi, Tamil, Telugu, Bangla, Malayalam, Kannada,
 * English, then the rest A–Z.
 */
object AudioLangs {
    private val names = listOf(
        "Hindi" to listOf("hindi", "hin"),
        "Tamil" to listOf("tamil", "tam"),
        "Telugu" to listOf("telugu", "tel"),
        "Bangla" to listOf("bangla", "bengali", "ben", "বাংলা"),
        "Malayalam" to listOf("malayalam", "mal"),
        "Kannada" to listOf("kannada", "kan"),
        "English" to listOf("english", "eng"),
        "Urdu" to listOf("urdu", "urd"),
        "Marathi" to listOf("marathi"),
        "Punjabi" to listOf("punjabi"),
        "Gujarati" to listOf("gujarati"),
        "Korean" to listOf("korean", "kor"),
        "Japanese" to listOf("japanese", "jpn"),
        "Chinese" to listOf("chinese", "mandarin", "cantonese", "chi", "zho"),
        "Latin Spanish" to listOf("latin spanish", "latin america", "latino", "esla", "es-419", "es-la"),
        "Spanish" to listOf("spanish", "español", "espanol", "spa"),
        "French" to listOf("french", "français", "fra", "fre"),
        "Arabic" to listOf("arabic", "ara"),
        "Indonesian" to listOf("indonesian", "bahasa", "ind"),
        "Thai" to listOf("thai", "tha"),
        "Filipino" to listOf("filipino", "tagalog", "fil"),
        "Turkish" to listOf("turkish", "tur"),
        "Russian" to listOf("russian", "rus"),
        "Portuguese" to listOf("portuguese", "por"),
        "German" to listOf("german", "deutsch", "ger", "deu"),
        "Italian" to listOf("italian", "ita"),
        "Vietnamese" to listOf("vietnamese", "vie"),
        "Persian" to listOf("persian", "farsi")
    )
    private val order = listOf("Original", "Hindi", "Tamil", "Telugu", "Bangla", "Malayalam", "Kannada", "English", "Urdu")

    /** "Hindi Dub (HQ)" → "Hindi"; blank / "Original audio" → "Original". */
    fun canonical(raw: String): String {
        val l = raw.lowercase().trim()
        if (l.isBlank() || "orig" in l) return "Original"
        val words = l.split(Regex("[^\\p{L}]+")).filter { it.isNotBlank() }
        for ((name, keys) in names) {
            if (keys.any { k -> if (k.length <= 3) k in words else k in l }) return name
        }
        // Unknown language: keep it, without "dub", "audio", brackets…
        val clean = raw.replace(Regex("(?i)\\b(dub(bed)?|audio|version|lang(uage)?)\\b|[\\[\\]()+]"), " ")
            .replace(Regex("\\s+"), " ").trim()
        return clean.ifBlank { raw.trim() }.replaceFirstChar { it.uppercase() }
    }

    /** "hi", "hin", "pt-BR" → "Hindi", "Portuguese"; "" for "und" and codes nobody knows. */
    fun ofCode(code: String): String {
        val c = code.trim().lowercase().replace('_', '-')
        if (c.length < 2 || c.startsWith("und") || c == "mul" || c == "zxx" || c == "mis") return ""
        canonical(c).takeIf { it != "Original" && isLanguage(it) }?.let { return it }
        val name = runCatching { java.util.Locale.forLanguageTag(c).getDisplayLanguage(java.util.Locale.ENGLISH) }.getOrDefault("")
        return if (name.isBlank() || name.equals(c.substringBefore('-'), true)) "" else canonical(name)
    }

    /** The language a sound's own name says ("Hindi | site.com"), else its code; "" when neither does. */
    fun ofTrack(name: String, code: String): String =
        name.takeIf { it.isNotBlank() }?.let { canonical(it) }?.takeIf { it != "Original" && isLanguage(it) } ?: ofCode(code)

    /** False for "Track 1" and the like. */
    fun isLanguage(name: String): Boolean = name == "Original" || names.any { it.first == name }

    /** Languages films are usually dubbed into here. */
    private val dubLangs = setOf("Hindi", "Tamil", "Telugu", "Bangla", "Malayalam", "Kannada", "Urdu")

    /**
     * Which of these audio names is the film's own (original) sound, or -1 when it can't be told.
     * An entry marked "Original" wins; otherwise, when dubs (Hindi, Tamil…) sit next to another
     * language (English, Korean…), that other language is the original. Blank names are unknown.
     */
    fun originalIndex(raw: List<String>): Int {
        val c = raw.map { r -> if (r.isBlank()) "" else canonical(r) }
        c.indexOfFirst { it == "Original" }.let { if (it >= 0) return it }
        val known = c.filter { it.isNotBlank() }
        if (known.distinct().size < 2 || known.none { it in dubLangs }) return -1
        return c.indexOfFirst { it.isNotBlank() && it !in dubLangs && it.any(Char::isLetter) }
    }

    /** The links with the original sound when a list mixes the original and dubs; else the whole list. */
    fun <T> originalFirst(items: List<T>, nameOf: (T) -> String): List<T> {
        if (items.size < 2) return items
        val names = items.map(nameOf).map { AudioLangs.canonical(it) }
        if ("Original" in names && names.any { it != "Original" }) return items.filterIndexed { i, _ -> names[i] == "Original" }
        val i = originalIndex(items.map(nameOf).map { it.ifBlank { "Original" } })
        if (i < 0) return items
        val orig = names[i]
        return items.filterIndexed { k, _ -> names[k] == orig }
    }

    /** Sort key: the fixed order first, then A–Z. */
    fun rank(name: String): Int = order.indexOf(name).let { if (it >= 0) it else order.size }

    fun <T> sorted(items: List<T>, nameOf: (T) -> String): List<T> =
        items.sortedWith(compareBy<T>({ rank(nameOf(it)) }, { nameOf(it) }))
}
