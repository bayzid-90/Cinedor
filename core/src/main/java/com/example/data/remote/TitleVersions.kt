package com.example.data.remote

import com.example.data.model.MediaCategoryType
import com.example.data.model.MediaItem
import java.util.concurrent.ConcurrentHashMap

/**
 * One title, many copies. The servers list every dub and every upload as its own title:
 *   "Moana" · "Moana [Hindi]" · "Moana - Bangla Dubbed" · "Moana (2016) Full HD Hindi ORG"
 *   "Baahubali 2: The Conclusion" · "Baahubali 2 Bangla" · "Squid Game S1-S3 [Latin Spanish]"
 * They are the same movie or series. Every list in the app shows it once (one poster); the title
 * page lists each copy (each language, season and server) under Dub, so none is ever lost.
 *
 * This works on the names alone, the same way for every movie, series, anime and drama on both
 * servers, including ones added later. Nothing here names a particular title.
 *
 * Rules that keep different titles apart:
 *  - the name must match after removing language, quality and season marks ("Moana 2" ≠ "Moana");
 *  - years must be within one of each other, except that a dubbed copy may be uploaded years after
 *    the original (never before it);
 *  - a movie never joins a series, and short clips (songs, trailers) never join either.
 */
object TitleVersions {

    /** What a title's name says about itself. */
    data class Parsed(
        /** The name without year, language, quality or season marks: "Moana 2". */
        val name: String,
        /** [name] reduced for comparing: "moana2". */
        val key: String,
        /** The part before a subtitle ("Baahubali 2" for "Baahubali 2: The Conclusion"), reduced. */
        val mainKey: String,
        /** "Hindi", "Hindi + Tamil", "Dual Audio" … or "Original" when the name names no language. */
        val language: String,
        /** "1", "2", "1-3" when the name names its seasons, else "". */
        val season: String,
        /** The name itself says the year ("Kranti (2023) …"): that is the film's year, not an upload date. */
        val namedYear: Boolean = false
    )

    // ---------------------------------------------------------------- name reading

    private val bracketTag = Regex("\\[[^\\]]*\\]")
    private val bracketInner = Regex("\\[([^\\]]*)\\]")
    private val parenInner = Regex("\\(([^)]*)\\)")
    // "(2025)", and "(2025" left open before a tag ("A Minecraft Movie (2025 [ORG Hindi]").
    private val yearSplit = Regex("^(.*?)\\(\\s*(?:19|20)\\d\\d\\s*(?:\\)|(?=\\s*\\[|\\s*$))(.*)$")
    private val seasonRange = Regex("(?i)\\b(?:s|season\\s*)0*(\\d{1,2})(?:\\s*[-–~]\\s*(?:s|season\\s*)?0*(\\d{1,2}))?\\b")
    private val seasonWords = Regex("(?i)\\b(complete(d)?( series)?|all episodes|full season|ep\\s*\\d+(\\s*[-–]\\s*\\d+)?( added| completed)?)\\b")
    private val spaces = Regex("\\s+")
    // "with Bangla Subtitle", "English Subs": subtitles, not the language of the sound.
    private val subtitleNote = Regex("(?i)\\b(with\\s+)?[\\p{L}]+\\s+(subtitles?|subs?)\\b|\\b[\\p{L}]+\\s+(not\\s+available|coming\\s+soon)\\b")
    private val partName = Regex("(?i)^(.+?)\\s*:\\s*(.+?)\\s*[-–]\\s*part\\s*(\\d{1,2})$")
    private val wordSplit = Regex("[\\s,/|+\\-]+")
    private val subtitleSplit = Regex("\\s*[:–—]\\s*|\\s+-\\s+")
    private val marks = Regex("\\p{M}+")
    private val notWord = Regex("[^\\p{L}\\p{N}]+")
    // Doubled letters are spelt both ways ("Baahubali"/"Bahubali"); "i" is left alone so II ≠ III.
    private val repeats = Regex("([^i])\\1+")

    /** Languages a copy can be in, as written in names, and how they are shown. */
    private val LANGS = linkedMapOf(
        "hindi" to "Hindi", "bangla" to "Bangla", "bengali" to "Bangla", "bangali" to "Bangla", "tamil" to "Tamil", "telugu" to "Telugu",
        "malayalam" to "Malayalam", "kannada" to "Kannada", "urdu" to "Urdu", "english" to "English",
        "marathi" to "Marathi", "punjabi" to "Punjabi", "gujarati" to "Gujarati", "bhojpuri" to "Bhojpuri",
        "odia" to "Odia", "nepali" to "Nepali",
        "french" to "French", "spanish" to "Spanish", "russian" to "Russian", "arabic" to "Arabic",
        "portuguese" to "Portuguese", "german" to "German", "italian" to "Italian", "turkish" to "Turkish",
        "indonesian" to "Indonesian", "malay" to "Malay", "thai" to "Thai", "vietnamese" to "Vietnamese",
        "filipino" to "Filipino", "tagalog" to "Filipino", "korean" to "Korean", "japanese" to "Japanese",
        "chinese" to "Chinese", "mandarin" to "Chinese", "cantonese" to "Cantonese", "persian" to "Persian"
    )

    /**
     * Languages that copies here are named after on their own ("Baahubali 2 Bangla"). English is not
     * one: "Johnny English" and "The English" are titles.
     */
    private val COMMON_DUBS = setOf(
        "hindi", "bangla", "bengali", "tamil", "telugu", "malayalam", "kannada", "urdu", "bhojpuri"
    )

    /** Words that describe an upload, never a title. */
    private val NOISE = setOf(
        "dubbed", "dub", "org", "orginal", "full", "hd", "fhd", "hq", "uhd", "4k", "8k",
        "2160p", "1080p", "720p", "480p", "360p", "webrip", "web-dl", "webdl", "hdrip", "bluray",
        "brrip", "bdrip", "dvdrip", "hdcam", "camrip", "hdts", "dual", "multi", "audio", "audios",
        "uncut", "esub", "esubs", "subbed", "hevc", "x264", "x265", "10bit", "added", "completed"
    )

    private val SEPARATORS = setOf("-", "–", "—", "|", ":", "/", "+", "&")

    private val parseCache = ConcurrentHashMap<String, Parsed>()

    fun parse(title: String): Parsed {
        parseCache[title]?.let { return it }
        if (parseCache.size > 20_000) parseCache.clear()
        return read(title).also { parseCache[title] = it }
    }

    private fun clean(t: String) = t.lowercase().trim('.', ',', '(', ')', '[', ']', '{', '}', '"', '\'')

    private fun read(title: String): Parsed {
        val raw = title.trim().replace(subtitleNote, " ").replace(spaces, " ").trim().ifBlank { title.trim() }
        val found = ArrayList<String>()
        var dualMulti = ""
        fun scanTags(text: String, any: Boolean) {
            text.split(wordSplit).map(::clean).forEach { w ->
                LANGS[w]?.let { if (any) found.add(it) }
                if (w == "dual") dualMulti = "Dual Audio"
                if (w == "multi" && dualMulti.isEmpty()) dualMulti = "Multi Audio"
            }
            if (any && Regex("(?i)\\blatin").containsMatchIn(text)) found.add("Latin")
            if (any && Regex("(?i)\\bbrazil").containsMatchIn(text)) found.add("Brazilian")
            if (any && Regex("(?i)\\b(es-?419|esla|latino)\\b").containsMatchIn(text)) found.add("Latin Spanish")
            if (any && Regex("(?i)\\bpt-?br\\b").containsMatchIn(text)) found.add("Brazilian Portuguese")
        }

        // [tags] anywhere: language and upload notes.
        bracketInner.findAll(raw).forEach { scanTags(it.groupValues[1], any = true) }
        var name = raw.replace(bracketTag, " ")

        // "Name (2024) whatever": everything after the year describes the upload.
        var rest = ""
        var namedYear = false
        yearSplit.find(name)?.let { m -> name = m.groupValues[1]; rest = m.groupValues[2]; namedYear = true }
        scanTags(rest, any = true)
        // (Hindi), (Dual Audio) … inside the name are upload notes too.
        name = parenInner.replace(name) { m ->
            val words = m.groupValues[1].split(wordSplit).map(::clean).filter { it.isNotBlank() }
            if (words.isNotEmpty() && words.all { it in NOISE || it in LANGS }) { scanTags(m.groupValues[1], true); " " } else m.value
        }

        // Seasons: "S02", "S1-S4", "Season 3".
        var season = ""
        (seasonRange.find(name) ?: seasonRange.find(rest))?.let { m ->
            val a = m.groupValues[1].toInt()
            val b = m.groupValues[2].toIntOrNull()
            season = if (b != null && b != a) "$a-$b" else "$a"
        }
        name = name.replace(seasonRange, " ").replace(seasonWords, " ")

        // Trailing upload words: "Moana - Bangla Dubbed", "Moana 2 Full HD Hindi ORG", "Baahubali 2 Bangla".
        val words = name.trim().split(spaces).toMutableList()
        val tail = ArrayList<String>()
        val tailRaw = ArrayList<String>()
        while (words.size > 1) {
            val w = clean(words.last())
            if (w.isEmpty() || w in SEPARATORS || w in NOISE || w in LANGS) { tail.add(0, w); tailRaw.add(0, words.last()); words.removeAt(words.size - 1) } else break
        }
        // A rare language at the end only counts as a dub mark next to another upload word
        // ("Thai Dubbed"), so a name that really ends in a language word keeps it.
        val tailHasNoise = tail.any { it in NOISE }
        val keepBack = ArrayList<String>()
        for (i in tail.indices) {
            val w = tail[i]
            if (w in LANGS && w !in COMMON_DUBS && !tailHasNoise) {
                keepBack.addAll(tailRaw.subList(i, tailRaw.size)); break
            }
            LANGS[w]?.let { found.add(it) }
            if (w == "dual") dualMulti = "Dual Audio"
            if (w == "multi" && dualMulti.isEmpty()) dualMulti = "Multi Audio"
        }
        words.addAll(keepBack)
        while (words.isNotEmpty() && clean(words.last()) in SEPARATORS) words.removeAt(words.size - 1)
        var shown = words.joinToString(" ").replace(spaces, " ").trim().trim('-', '–', ':', '|', ',', '.').trim()
        if (shown.length < 1) shown = raw.replace(bracketTag, " ").replace(spaces, " ").trim().ifBlank { raw }

        // Regional names: "Latin" + "Spanish" → "Latin Spanish".
        var langs = found.distinct()
        if ("Latin" in langs) langs = langs.filter { it != "Latin" }.map { if (it == "Spanish") "Latin Spanish" else it }.ifEmpty { listOf("Latin Spanish") }
        if ("Brazilian" in langs) langs = langs.filter { it != "Brazilian" }.map { if (it == "Portuguese") "Brazilian Portuguese" else it }.ifEmpty { listOf("Brazilian Portuguese") }
        langs = langs.distinct()
        if ("Latin Spanish" in langs) langs = langs.filter { it != "Spanish" }
        if ("Brazilian Portuguese" in langs) langs = langs.filter { it != "Portuguese" }
        val language = when {
            langs.isNotEmpty() -> langs.joinToString(" + ")
            dualMulti.isNotEmpty() -> dualMulti
            else -> "Original"
        }

        // "Pushpa: The Rule - Part 2" and "Pushpa 2: The Rule" name the same film.
        val same = partName.find(shown)?.let { m -> "${m.groupValues[1]} ${m.groupValues[3]}: ${m.groupValues[2]}" } ?: shown
        val key = norm(same)
        val main = same.split(subtitleSplit).firstOrNull()?.let(::norm).orEmpty()
        return Parsed(shown, key, if (main.length >= 2) main else key, language, season, namedYear)
    }

    private fun norm(s: String): String {
        val plain = java.text.Normalizer.normalize(s.lowercase().replace("&", " and "), java.text.Normalizer.Form.NFD)
            .replace(marks, "")
        val joined = plain.replace(notWord, "")
        val short = joined.replace(repeats, "$1")
        // "RRR" must not shrink to "r": a name that short could match nothing.
        return if (short.length < 3 && joined.length > short.length) joined else short
    }

    /** Name without year, language, quality or season marks, reduced for comparing. */
    fun key(title: String): String = parse(title).key

    /** "Hindi", "Hindi + Tamil", "Dual Audio" … or "Original" when the name has no language mark. */
    fun languageOf(title: String): String = parse(title).language

    /**
     * The language of a copy. Servers 3 and 5 don't write it in the name ("Jailer" in Hindi), so
     * there the audio the site lists for it counts, when it is one language.
     */
    fun languageOf(item: MediaItem): String {
        val fromName = languageOf(item.title)
        if (fromName != "Original" || serverOf(item) !in setOf(3, 5)) return fromName
        val audio = Server2Client.languageOf(item.languageBadge)
        return if (audio.isBlank() || '+' in audio || audio == "Dual Audio" || audio == "Dubbed") fromName else audio
    }

    /** The name to search for to find a title's other copies ("Moana" for "Moana - Bangla Dubbed"). */
    fun searchName(title: String): String = parse(title).name

    /**
     * A short name to show ("Sultan Salahuddin Ayyubi [Bangla] · Season 1") in place of an upload
     * name ("Sultan Salahuddin Ayyubi (2026) S01 [Ep 01-92 ORG Bengali Dubbed Added]").
     */
    fun displayTitle(title: String): String {
        val p = parse(title)
        if (p.name.isBlank()) return title
        val lang = if (p.language == "Original") "" else " [${p.language}]"
        val season = when {
            p.season.isBlank() -> ""
            '-' in p.season -> " · Seasons ${p.season}"
            else -> " · Season ${p.season}"
        }
        return p.name + lang + season
    }

    /** The part of a name before its subtitle, for finding copies named only that ("Baahubali 2"). */
    fun mainName(title: String): String {
        val n = parse(title).name
        return n.split(subtitleSplit).firstOrNull()?.trim()?.takeIf { it.length >= 2 } ?: n
    }

    /** "Hindi dub" → "Hindi", "Original Audio" → "Original". */
    fun cleanDubName(name: String): String {
        val n = name.replace(Regex("(?i)\\b(dub(bed)?|audio|version)\\b"), "").trim().ifBlank { name.trim() }
        return when (n.lowercase().replace(Regex("[^a-z]"), "")) {
            "original" -> "Original"
            "esla", "es419", "latino", "latinspanish" -> "Latin Spanish"
            "ptbr", "brazilian", "brazilianportuguese" -> "Brazilian Portuguese"
            "tagalog", "tl" -> "Filipino"
            else -> n.replaceFirstChar { it.uppercase() }
        }
    }

    // ---------------------------------------------------------------- matching

    private enum class Shape { MOVIE, SERIES, CLIP }

    private fun shapeOf(m: MediaItem): Shape = when (m.mediaType) {
        MediaCategoryType.MOVIE -> Shape.MOVIE
        MediaCategoryType.SHORT -> Shape.CLIP
        else -> Shape.SERIES
    }

    private fun yearOf(m: MediaItem): Int? = m.year.take(4).toIntOrNull()

    private fun yearsMatch(a: MediaItem, b: MediaItem): Boolean {
        val ya = yearOf(a) ?: return true
        val yb = yearOf(b) ?: return true
        return kotlin.math.abs(ya - yb) <= 1
    }

    private fun isOriginal(m: MediaItem) = languageOf(m.title) == "Original"

    /**
     * Seasons of one series carry their own years on Server 2 ("S01 (2017)", "S04 (2026)"), and a whole
     * series on Server 1 has its first year. So for series, different seasons, a range of seasons
     * or a later season explain a gap in years.
     */
    private fun seasonsExplainGap(a: MediaItem, b: MediaItem): Boolean {
        // Only seasons explain it, and only as many years as there are seasons between them: a later
        // season is newer, by at most about three years a season. Two whole series (no season, S01,
        // or S1-S5) with the same name and far-apart years are different shows.
        val sa = parse(a.title).season
        val sb = parse(b.title).season
        val ya = yearOf(a) ?: return true
        val yb = yearOf(b) ?: return true
        fun first(s: String) = s.substringBefore('-').toIntOrNull() ?: 1
        fun last(s: String) = s.substringAfter('-').toIntOrNull() ?: first(s)
        val fa = first(sa); val fb = first(sb)
        if (fa != fb && (fa >= 2 || fb >= 2)) {
            // The later season must be the newer one.
            val (lateY, earlyY) = if (fa > fb) ya to yb else yb to ya
            val gap = lateY - earlyY
            return gap >= -1 && gap <= kotlin.math.abs(fa - fb) * 3 + 2
        }
        // A many-season copy from the other server ("The Sopranos (2007) S01-S06") carries the year of
        // its last season: newer than the series by at most two years a season, never older.
        if (serverOf(a) != serverOf(b)) {
            if (sa.contains('-') && sb.isEmpty()) return ya - yb in 0..(last(sa) - first(sa) + 1) * 2
            if (sb.contains('-') && sa.isEmpty()) return yb - ya in 0..(last(sb) - first(sb) + 1) * 2
        }
        return false
    }

    private fun sameTime(a: MediaItem, b: MediaItem, shape: Shape): Boolean =
        yearsMatch(a, b) || (shape == Shape.SERIES && seasonsExplainGap(a, b))

    /**
     * The name viewers see for a server: "Cinedor 1", "Cinedor 2"… The servers that give files to save
     * (1, 2 and 4) come first, so the download list reads Cinedor 1, 2, 3 with no gap.
     */
    fun displayName(server: Int?): String = when (server) {
        null -> ""
        4 -> "Cinedor 3"
        3 -> "Cinedor 4"
        else -> "Cinedor $server"
    }

    fun serverOf(item: MediaItem): Int = when {
        item.source.equals("movielinkbd", true) -> 2
        item.source.equals("movienest", true) -> 3
        item.source.equals("bdhd", true) -> 4
        item.source.equals("rtally", true) -> 5
        item.source.equals(Server6Client.SOURCE, true) -> 6
        item.source.equals(Server7Client.SOURCE, true) -> 7
        else -> ApiServers.numberOf(item) ?: 1
    }

    private fun idOf(m: MediaItem) = "${m.source.lowercase()}:${m.id.ifBlank { m.title.lowercase() }}"

    private class Group(val key: String, val shape: Shape) {
        val members = ArrayList<MediaItem>()
        var mergedInto: Group? = null
        val hasOriginal get() = members.any { isOriginal(it) }
        fun years() = members.mapNotNull { yearOf(it) }
    }

    /**
     * The grouping engine used for every list. Returns the groups in the order their first copy came.
     *
     * Pass 1: same name, same kind, years within one → one group.
     * Pass 2: a group made only of dubbed copies joins the one original title it belongs to, even when
     *         its year is the upload year: same name (or the name before the original's subtitle,
     *         "Baahubali 2" → "Baahubali 2: The Conclusion"), same kind, original not newer than the
     *         copy, and only when exactly one original fits.
     */
    private fun group(items: List<MediaItem>): List<List<MediaItem>> {
        val groups = ArrayList<Group>()
        val byKey = HashMap<String, MutableList<Group>>()
        items.forEach { m ->
            val k = key(m.title)
            val shape = shapeOf(m)
            // A movie must fit every copy in its group (remakes stay apart); a series only needs to
            // fit one of them, since its seasons each carry their own year.
            val fitting = if (k.length < 2) emptyList() else byKey[k].orEmpty().filter { gr ->
                gr.shape == shape && (if (shape == Shape.SERIES) {
                    // Copies with no year say nothing about which series this is; judge by the dated ones.
                    val dated = gr.members.filter { yearOf(it) != null }
                    (dated.ifEmpty { gr.members }).any { sameTime(it, m, shape) }
                } else gr.members.all { sameTime(it, m, shape) })
            }
            val g = fitting.firstOrNull()
            // A season that fits two groups of one series links them (seasons can come in any order).
            // A copy with no year fits anything, so it never links two groups (The Flash 1990 and 2014).
            if (g != null && shape == Shape.SERIES && yearOf(m) != null) fitting.drop(1).forEach { other ->
                g.members.addAll(other.members)
                groups.remove(other)
                byKey[k]?.remove(other)
            }
            if (g != null) g.members.add(m) else {
                val ng = Group(k, shape).also { it.members.add(m) }
                groups.add(ng)
                if (k.length >= 2) byKey.getOrPut(k) { ArrayList() }.add(ng)
            }
        }
        // Pass 2.
        val originals = groups.filter { it.hasOriginal && it.key.length >= 2 }
        val byMain = HashMap<String, MutableList<Group>>()
        originals.forEach { g ->
            val mk = parse(g.members.first { isOriginal(it) }.title).mainKey
            if (mk != g.key) byMain.getOrPut(mk) { ArrayList() }.add(g)
        }
        groups.filter { !it.hasOriginal && it.key.length >= 2 }.forEach { dub ->
            val dubYear = dub.years().minOrNull()
            // A year written in the name ("Kranti (2023) Hindi Dubbed") is the film's own year, so it must
            // match; only a year that came from the upload may be later than the original.
            val yearIsFilms = dub.members.any { parse(it.title).namedYear }
            // The servers send some dubbed films ("Godzilla Minus Zero [Hindi]") as Drama or Series: a
            // copy with no season mark may join a film too (its year still has to match).
            fun shapesFit(o: Group, d: Group) = o.shape == d.shape ||
                (o.shape == Shape.MOVIE && d.shape == Shape.SERIES && d.members.all { parse(it.title).season.isEmpty() })
            fun fits(o: Group, sameName: Boolean = false): Boolean {
                if (o === dub || !shapesFit(o, dub)) return false
                if (dubYear == null) return true
                val oy = o.years().minOrNull() ?: return true
                // Only a film's year must match: a series dub's year is when that season was dubbed.
                if (yearIsFilms && o.shape == Shape.MOVIE && o.members.filter { isOriginal(it) }.none { m -> yearOf(m)?.let { kotlin.math.abs(it - dubYear) <= 1 } ?: true } &&
                    !(o.shape == Shape.SERIES && dub.members.any { m -> o.members.any { seasonsExplainGap(it, m) } })) return false
                // A dubbed film comes out within a year of its original; a much older original of the
                // same name is another film (Fight Club 1999 vs the Hindi Fight Club 2023). Series dubs
                // can arrive years later, so only series may have the gap. A copy under a shorter name
                // ("Baahubali 2 Bangla") is a fan upload whose year is the upload year, so it is exempt.
                if (sameName && o.shape == Shape.MOVIE && o.members.filter { isOriginal(it) }.none { m -> yearOf(m)?.let { kotlin.math.abs(it - dubYear) <= 1 } ?: true }) return false
                return oy <= dubYear + 1
            }
            val same = byKey[dub.key].orEmpty().filter { it.hasOriginal && fits(it, sameName = true) }
                .let { all -> all.filter { it.shape == dub.shape }.ifEmpty { all } }
            val target = when {
                same.size == 1 -> same[0]
                // Several originals of this name (remakes): the newest one not after the copy, if only one is.
                same.size > 1 -> if (dubYear == null) null else {
                    val newest = same.maxOf { it.years().minOrNull() ?: 0 }
                    same.filter { (it.years().minOrNull() ?: 0) == newest }.singleOrNull()
                }
                // Same-name films of other years (Captain America 1990): only a copy whose own name
                // carries its film's year may still go to the one subtitled film of that year.
                byKey[dub.key].orEmpty().any { it.hasOriginal && shapesFit(it, dub) } ->
                    if (!yearIsFilms) null else byMain[dub.key].orEmpty().filter { fits(it, sameName = true) }.singleOrNull()
                else -> byMain[dub.key].orEmpty().filter(::fits).singleOrNull()
                    // "Salaar: Part 1 – Ceasefire [Hindi]" and the film listed only as "Salaar", same year.
                    ?: parse(dub.members.first().title).mainKey.takeIf { it != dub.key && it.length >= 2 }?.let { mk ->
                        byKey[mk].orEmpty().filter { it.hasOriginal && fits(it, sameName = true) }.singleOrNull()
                    }
            }
            if (target != null) {
                target.members.addAll(dub.members)
                dub.mergedInto = target
            }
        }
        // Pass 2b: one server writes the whole name ("Maatrubhumi: May War Rest in Peace"), another only
        // its first part ("Maatrubhumi"). Films only (a show's subtitle is often a spin-off: "Squid Game:
        // The Challenge"), both dated the same year (within one), and only when exactly one film fits.
        groups.filter { it.mergedInto == null && it.key.length >= 2 && it.shape == Shape.MOVIE }.forEach { long ->
            val mk = long.members.map { parse(it.title).mainKey }.firstOrNull { it != long.key && it.length >= 3 } ?: return@forEach
            val ly = long.years().takeIf { it.isNotEmpty() } ?: return@forEach
            val short = byKey[mk].orEmpty().filter { s ->
                s !== long && s.mergedInto == null && s.shape == long.shape &&
                    s.years().let { sy -> sy.isNotEmpty() && sy.any { a -> ly.any { b -> kotlin.math.abs(a - b) <= 1 } } }
            }.singleOrNull() ?: return@forEach
            short.members.addAll(long.members)
            long.mergedInto = short
        }
        // Pass 3: copies with the very same story are the same title under another name. MovieBox keeps
        // some dubs so ("OM Chapter 1: Udhiram … [Hindi]" is the Hindi of "O.M: Operation Mole"), and
        // they would otherwise be a second poster. Kind and year must still fit.
        val byStory = HashMap<String, Group>()
        groups.filter { it.mergedInto == null }.forEach { g ->
            val stories = g.members.mapNotNull { storyKey(it) }.distinct()
            if (stories.isEmpty()) return@forEach
            var target = stories.firstNotNullOfOrNull { byStory[it] }
            while (target?.mergedInto != null) target = target.mergedInto
            val home = if (target != null && target !== g && storyFits(target, g)) {
                target.members.addAll(g.members); g.mergedInto = target; target
            } else g
            stories.forEach { byStory.putIfAbsent(it, home) }
        }
        return groups.filter { it.mergedInto == null }.map { it.members }
    }

    /** The same grouping, for lists that keep their own order (the watch history). */
    fun groups(items: List<MediaItem>): List<List<MediaItem>> = group(items)

    private val storyNoise = Regex("[^\\p{L}\\p{N}]+")

    /** A title's story, reduced for comparing; null when it is too short to tell titles apart. */
    private fun storyKey(m: MediaItem): String? {
        val k = m.description.lowercase().replace(storyNoise, "")
        return if (k.length >= 60) k.take(200) else null
    }

    private fun storyFits(a: Group, b: Group): Boolean {
        fun clipless(g: Group) = g.shape != Shape.CLIP
        if (!clipless(a) || !clipless(b)) return false
        val movieAndShow = (a.shape == Shape.MOVIE) != (b.shape == Shape.MOVIE)
        if (movieAndShow) {
            val show = if (a.shape == Shape.MOVIE) b else a
            if (show.members.any { parse(it.title).season.isNotEmpty() }) return false
        }
        val ya = a.years().minOrNull() ?: return true
        val yb = b.years().minOrNull() ?: return true
        return a.shape == Shape.SERIES && b.shape == Shape.SERIES || kotlin.math.abs(ya - yb) <= 1
    }

    /** The copy that stands for a group on a poster: the original language with a poster, newest season first. */
    private fun face(g: List<MediaItem>): MediaItem = pick(g).let { f ->
        // The poster tells when the newest copy came, whichever copy stands for the title.
        val newest = g.maxByOrNull { it.addedAt } ?: f
        val out = if (newest.addedAt > f.addedAt) f.copy(addedAt = newest.addedAt, addedNote = newest.addedNote) else f
        if (out.addedAt == 0L && out.releaseDate.isBlank()) g.firstOrNull { it.releaseDate.isNotBlank() }?.let { out.copy(releaseDate = it.releaseDate) } ?: out else out
    }

    private fun pick(g: List<MediaItem>): MediaItem =
        // Server 3 and Server 5 stand for a title only when no other server has its original
        // (their videos are web pages, which start slower than files).
        g.firstOrNull { isOriginal(it) && it.posterUrl.isNotBlank() && serverOf(it) !in setOf(3, 5) }
            ?: g.firstOrNull { isOriginal(it) && it.posterUrl.isNotBlank() }
            ?: g.firstOrNull { it.posterUrl.isNotBlank() } ?: g.first()

    /** False for a title of a server the Admin panel has switched off. */
    fun serverAllowed(m: MediaItem): Boolean = when (serverOf(m)) {
        3 -> Server3Client.allowed
        4 -> Server4Client.allowed
        5 -> Server5Client.allowed
        6 -> Server6Client.allowed
        7 -> Server7Client.allowed
        else -> true
    }

    /** One entry per title, in the order the first copy came. Switched-off servers are left out. */
    fun collapse(all: List<MediaItem>): List<MediaItem> {
        // New titles wait for the Admin panel (see [Waiting]); its new names and posters count on every server.
        val items = all.filter { serverAllowed(it) && Waiting.visible(it) }.mapNotNull { TitleEdits.applyLate(it) }
        if (items.size < 2) { remember(items); return items }
        remember(items)
        return group(items).map(::face)
    }

    /** How many posters this list shows and how many copies are folded into them (for checks). */
    fun groupsOf(items: List<MediaItem>): List<List<MediaItem>> = group(items)

    // ---------------------------------------------------------------- copies seen so far

    private val known = ConcurrentHashMap<String, MutableList<MediaItem>>()
    private val knownByMain = ConcurrentHashMap<String, MutableList<MediaItem>>()
    private val knownByStory = ConcurrentHashMap<String, MutableList<MediaItem>>()

    private fun keep(map: ConcurrentHashMap<String, MutableList<MediaItem>>, k: String, m: MediaItem) {
        if (map.size > 30_000) map.clear()
        val list = map.getOrPut(k) { java.util.concurrent.CopyOnWriteArrayList() }
        if (list.none { idOf(it) == idOf(m) }) list.add(m)
    }

    /** Keeps these titles so a title page can list every copy later. */
    fun remember(items: List<MediaItem>) {
        items.forEach { m ->
            val p = parse(m.title)
            if (p.key.length < 2) return@forEach
            keep(known, p.key, m)
            storyKey(m)?.let { keep(knownByStory, it, m) }
            if (p.language == "Original" && p.mainKey != p.key) keep(knownByMain, p.mainKey, m)
        }
    }

    /** True when another server that plays in the app has listed this title (Server 4's files can only be saved). */
    fun playsElsewhere(m: MediaItem): Boolean {
        val shape = shapeOf(m)
        val own = serverOf(m)
        return known[parse(m.title).key].orEmpty().any { o ->
            serverOf(o).let { it != 1 && it != 4 && it != own } && serverAllowed(o) && shapeOf(o) == shape && (shape == Shape.SERIES || yearsMatch(o, m))
        }
    }

    /** Every copy of this title seen so far (itself included), by the same rules as the lists. */
    fun of(item: MediaItem): List<MediaItem> {
        val p = parse(item.title)
        val pool = LinkedHashMap<String, MediaItem>()
        pool[idOf(item)] = item
        known[p.key].orEmpty().forEach { pool.putIfAbsent(idOf(it), it) }
        if (p.mainKey != p.key) {
            // Copies named only by the main name ("Baahubali 2 Bangla"), and the other originals
            // sharing that main name, so a copy only joins when this is the one title it fits.
            known[p.mainKey].orEmpty().forEach { pool.putIfAbsent(idOf(it), it) }
            knownByMain[p.mainKey].orEmpty().forEach { pool.putIfAbsent(idOf(it), it) }
        }
        // The same title under another name (same story), with the copies of that name.
        val stories = pool.values.mapNotNull { storyKey(it) }.distinct()
        stories.forEach { st ->
            knownByStory[st].orEmpty().forEach { s ->
                pool.putIfAbsent(idOf(s), s)
                known[parse(s.title).key].orEmpty().forEach { pool.putIfAbsent(idOf(it), it) }
            }
        }
        val mine = group(pool.values.toList()).firstOrNull { g -> g.any { idOf(it) == idOf(item) } } ?: listOf(item)
        return sort(mine.filter { it === item || serverAllowed(it) && Waiting.visible(it) })
    }

    // ---------------------------------------------------------------- the Dub list

    private fun baseTitle(title: String) = title.replace(Regex("\\s*\\[[^\\]]*\\]"), "").trim().ifBlank { title }

    /**
     * Every copy of a title in one list: the dubs MovieBox keeps for it (each its own video) and
     * the copies found on both servers. One entry per language (and season, when the copies are
     * split by season); the open one wins its slot, then Server 1, then Server 2.
     */
    fun merge(current: MediaItem, dubs: List<com.example.data.model.DubInfo>, found: List<MediaItem>, season: Int = 0): List<MediaItem> {
        val base = baseTitle(current.title)
        val fromDubs = dubs.map { d ->
            current.copy(
                id = d.subjectId,
                detailPath = d.detailPath,
                source = "moviebox",
                title = if (d.original) base else "$base [${d.language}]"
            )
        }
        val all = (listOf(current) + (found + fromDubs).sortedBy { serverOf(it) }).distinctBy { it.source.lowercase() + ":" + it.id }
        // One entry per language (not one per server and season): the copy playing now for its own
        // language; for the others the copy that holds the season being watched, a copy of the whole
        // show (no season mark, or the widest range) before a single season, Server 1 first.
        fun range(m: MediaItem): IntRange? {
            val s = parse(m.title).season
            if (s.isEmpty()) return null
            val a = s.substringBefore('-').toIntOrNull() ?: return null
            return a..(s.substringAfter('-').toIntOrNull() ?: a)
        }
        val curLang = languageOf(current)
        val picked = all.groupBy { languageOf(it) }.map { (lang, copies) ->
            if (lang == curLang) current
            else copies.sortedWith(
                compareBy<MediaItem>(
                    { m -> val r = range(m); if (season <= 0 || r == null || season in r) 0 else 1 },
                    { m -> val r = range(m); if (r == null || r.last > r.first) 0 else 1 },
                    // Two shows can share a name ("Kingdom" 2019 and 2025): the copy nearest in year.
                    { m -> val a = yearOf(m); val b = yearOf(current); if (a == null || b == null) 0 else kotlin.math.abs(a - b) },
                    { serverOf(it) }
                )
            ).first()
        }
        return sort(picked)
    }

    /** The language ("Hindi"): each language is listed once. */
    @Suppress("UNUSED_PARAMETER")
    fun versionLabel(item: MediaItem, all: List<MediaItem>): String = languageOf(item)

    /** Original first, then the languages most people here pick, then the rest A to Z. */
    private val LANG_ORDER = listOf(
        "Original", "Hindi", "Bangla", "Tamil", "Telugu", "Malayalam", "Kannada", "Urdu", "English",
        "Dual Audio", "Multi Audio"
    )

    fun sort(list: List<MediaItem>): List<MediaItem> = list.sortedWith(
        compareBy<MediaItem>(
            { LANG_ORDER.indexOf(languageOf(it)).let { i -> if (i < 0) LANG_ORDER.size else i } },
            { languageOf(it) },
            { parse(it.title).season.substringBefore('-').toIntOrNull() ?: 0 },
            { serverOf(it) }
        )
    )
}
