package com.example.ui.components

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

    /** Sort key: the fixed order first, then A–Z. */
    fun rank(name: String): Int = order.indexOf(name).let { if (it >= 0) it else order.size }

    fun <T> sorted(items: List<T>, nameOf: (T) -> String): List<T> =
        items.sortedWith(compareBy<T>({ rank(nameOf(it)) }, { nameOf(it) }))
}
