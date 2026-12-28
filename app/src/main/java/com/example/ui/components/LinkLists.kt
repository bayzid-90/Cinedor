package com.example.ui.components

import com.example.data.model.StreamOption
import com.example.data.remote.FilePart
import com.example.data.remote.QualityPlan
import com.example.data.remote.TrueSound

/**
 * Which links the Download sheet and the player's menus list, and in what order. The rules are the same
 * for films and series and for every server, also one added later in the Admin app.
 *
 * The Download sheet shows a quality once, whichever server has it. In the player's Source menu viewers see the
 * servers as "Cinedor 1, 2, 3 …" with no gap; the real server numbers are only for the Admin app.
 */
internal object LinkLists {

    /** One server's links in the player's Source menu. */
    class Server(val name: String, val number: Int, val rows: List<QualityLadder.Choice>)

    // ---- Languages ----

    private val several = Regex("(?i)\\b(dual|multi)\\b")

    /** The languages a link says it has; none when it doesn't say ("", "Dual Audio"). */
    fun languagesOf(o: StreamOption): Set<String> =
        o.audioLanguage.split('+', ',', '/', '&', '|').map { it.replace(several, " ").trim() }
            .filter { p -> p.any(Char::isLetter) && !p.equals("audio", true) }.map { AudioLangs.canonical(it) }.toSet()

    fun languages(files: List<StreamOption>): List<String> = AudioLangs.sorted(files.flatMap { languagesOf(it) }.distinct()) { it }

    /** The files in [language] (null = all), and those that don't name a language: never hidden, listed apart. */
    fun inLanguage(files: List<StreamOption>, language: String?): Pair<List<StreamOption>, List<StreamOption>> =
        if (language == null) files to emptyList()
        else files.filter { language in languagesOf(it) } to files.filter { languagesOf(it).isEmpty() }

    // ---- What can be saved ----

    fun isPage(o: StreamOption): Boolean = !o.isDownloadable() && o.downloadPage.isNotBlank()

    /** Every file, and the files a server only gives through its own page. */
    fun toSave(streams: List<StreamOption>): List<StreamOption> =
        QualityPlan.toSave(streams).filter { it.isDownloadable() || isPage(it) }.distinctBy { linkOf(it) }

    fun linkOf(o: StreamOption): String = if (isPage(o)) "page:" + o.downloadPage else o.url

    private val sizeText = Regex("([\\d.]+)\\s*(tb|gb|mb|kb)", RegexOption.IGNORE_CASE)

    /** "2.4 GB" → bytes; 0 when it isn't known. */
    fun bytes(size: String): Long {
        val t = size.trim().replace(",", "")
        t.toLongOrNull()?.let { return it.coerceAtLeast(0) }
        val m = sizeText.find(t) ?: return 0
        val n = m.groupValues[1].toDoubleOrNull() ?: return 0
        return (n * when (m.groupValues[2].lowercase()) { "tb" -> 1L shl 40; "gb" -> 1L shl 30; "mb" -> 1L shl 20; else -> 1L shl 10 }).toLong()
    }

    private fun step(o: StreamOption): Int = QualityLadder.stepFor(QualityLadder.valueOf(o))?.value ?: if ("best" in o.quality.lowercase()) 1500 else 0

    private val fileName = Regex("\\.(mp4|mkv|avi|webm|mov|m4v|ts)$", RegexOption.IGNORE_CASE)

    /** The same file given twice (its address is signed anew each time it is asked for). */
    private fun same(a: StreamOption, b: StreamOption): Boolean {
        if (linkOf(a) == linkOf(b)) return true
        if (QualityPlan.serverOf(a) != QualityPlan.serverOf(b) || step(a) != step(b) || isPage(a) != isPage(b)) return false
        val p = a.url.substringBefore('?')
        if (!isPage(a) && fileName.containsMatchIn(p) && p == b.url.substringBefore('?') && FilePart.of(a.url) == FilePart.of(b.url)) return true
        return QualityLadder.variantOf(a) == QualityLadder.variantOf(b) && languagesOf(a) == languagesOf(b) &&
            a.sizeText.isNotBlank() && prettySize(a.sizeText).equals(prettySize(b.sizeText), true)
    }

    /** Links that came in at different times as one list: a file already there isn't added again. */
    fun merge(vararg lists: List<StreamOption>): List<StreamOption> {
        val out = ArrayList<StreamOption>()
        lists.forEach { l -> val before = out.toList(); l.forEach { o -> if (before.none { same(it, o) }) out.add(o) } }
        return out.distinctBy { it.url.ifBlank { "page:" + it.downloadPage } }
    }

    // ---- The lists ----

    private fun choice(o: StreamOption) =
        QualityLadder.Choice(QualityLadder.stepFor(QualityLadder.valueOf(o)), QualityPlan.serverOf(o), o, QualityLadder.variantOf(o), o.audioLanguage)

    /** One quality in one language: the file that is shown, and every server's files that stand behind it. */
    class Row(val choice: QualityLadder.Choice, val all: List<StreamOption>) { val stream: StreamOption get() = choice.stream }

    /**
     * Every server's files as one list: a quality comes once in a language, the best sharpness first.
     * [language]: the one that was picked; null = all of them. A file without a known quality ("Best") is
     * only there when that language has nothing else.
     */
    fun once(files: List<StreamOption>, language: String? = null, size: (StreamOption) -> Long = { bytes(it.sizeText) }): List<Row> {
        val best = compareBy<StreamOption> { it.saveRank ?: Int.MAX_VALUE }.thenBy { if (FilePart.of(it.url) == null) 0 else 1 }.thenBy { if (isPage(it)) 1 else 0 }
            .thenBy { if (QualityLadder.variantOf(it).isEmpty()) 0 else 1 }.thenByDescending(size)
        class Group(val step: Int, val spoken: Set<String>, val all: List<StreamOption>)
        val groups = files.groupBy { known(it) to (if (language == null) languagesOf(it) else emptySet()) }.map { (k, l) -> Group(k.first, k.second, l.sortedWith(best)) }
        fun covers(a: Group, b: Group) = a !== b && a.spoken.containsAll(b.spoken) && (b.spoken.isNotEmpty() || a.spoken.isEmpty())
        return groups.filter { g ->
            // "Hindi" next to "Hindi + English" in the same quality would be the same film twice.
            if (g.step == 0) groups.none { it.step > 0 && covers(it, g) } && groups.none { it.step == 0 && covers(it, g) } else groups.none { it.step == g.step && covers(it, g) }
        }.sortedWith(compareBy<Group> { g -> g.all.minOf { it.saveRank ?: Int.MAX_VALUE } }.thenByDescending { it.step }.thenByDescending { size(it.all[0]) })
            .map { Row(choice(it.all[0]), it.all) }
    }

    private fun known(o: StreamOption): Int = QualityLadder.stepFor(QualityLadder.valueOf(o))?.value ?: 0

    /** Other links to the same quality and language, tried one after another when [chosen] doesn't work. */
    fun spares(files: List<StreamOption>, chosen: StreamOption, size: (StreamOption) -> Long = { bytes(it.sizeText) }): List<StreamOption> {
        if (FilePart.of(chosen.url) != null) return emptyList()
        val said = languagesOf(chosen)
        return files.filter {
            it.url != chosen.url && it.isDownloadable() && FilePart.of(it.url) == null && step(it) == step(chosen) &&
                (if (said.isEmpty()) languagesOf(it).isEmpty() else languagesOf(it).containsAll(said))
        }.distinctBy { it.url }.sortedWith(
            // The same file under another address goes first: what is already saved can be kept.
            compareBy<StreamOption> { val a = size(it); if (a > 0 && a == size(chosen)) 0 else 1 }.thenBy { it.saveRank ?: Int.MAX_VALUE }
                .thenBy { if (QualityLadder.variantOf(it) == QualityLadder.variantOf(chosen)) 0 else 1 }.thenByDescending(size)
        ).take(5)
    }

    /** Names without a gap for things that each belong to one server (the dub copies). */
    fun names(numbers: List<Int>): Map<Int, String> = numbers.distinct().sorted().withIndex().associate { (i, n) -> n to "Cinedor ${i + 1}" }

    // ---- Many episodes at once ----

    /** The file picked for one episode; the others get the one most like it. */
    class Like(val server: Int, val step: Int, val variant: String, val languages: Set<String>, val size: Long, val pack: Boolean)

    fun like(o: StreamOption, size: Long = bytes(o.sizeText)) =
        Like(QualityPlan.serverOf(o), step(o), QualityLadder.variantOf(o), languagesOf(o), size, FilePart.of(o.url) != null)

    /** True when this server has the same file for the episode, so the others needn't be looked at. */
    fun hasSame(files: List<StreamOption>, want: Like): Boolean =
        files.any { QualityPlan.serverOf(it) == want.server && step(it) == want.step && spoken(it, want) }

    private fun spoken(o: StreamOption, want: Like) = want.languages.isEmpty() || languagesOf(o).any { it in want.languages }

    /** The same server and quality, else the same quality elsewhere, else the closest one; null when the episode isn't there in that language. */
    fun pick(files: List<StreamOption>, want: Like): StreamOption? {
        val pool = files.filter { spoken(it, want) }.ifEmpty { files.filter { languagesOf(it).isEmpty() } }
        if (pool.isEmpty()) return null
        fun best(l: List<StreamOption>) = l.minWithOrNull(
            // An episode's own file before one that holds the whole season, unless that is what was picked.
            compareBy<StreamOption> { if ((FilePart.of(it.url) != null) == want.pack) 0 else 1 }
                .thenBy { if (QualityPlan.serverOf(it) == want.server) 0 else 1 }
                .thenBy { if (QualityLadder.variantOf(it) == want.variant) 0 else 1 }
                .thenBy { val b = bytes(it.sizeText); if (want.size <= 0 || b <= 0) Long.MAX_VALUE else kotlin.math.abs(b - want.size) }
        )
        best(pool.filter { step(it) == want.step })?.let { return it }
        val near = QualityLadder.pick(pool, want.step.takeIf { it > 0 } ?: 1080) ?: return null
        return best(pool.filter { step(it) == step(near) }) ?: near
    }

    // ---- The player's Quality menu ----

    fun isWebPage(o: StreamOption): Boolean = QualityPlan.watch(o) == QualityPlan.Watch.WEB_PAGE

    /** The links that sound like the one playing. */
    fun sameSound(streams: List<StreamOption>, playing: StreamOption): List<StreamOption> {
        val can = streams.filter { it.url.isNotBlank() }.ifEmpty { streams }
        val all = TrueSound.of(playing)
        // What is heard now, when the video has several sounds.
        val now = (heard(SoundPick.tracksIn(playing), playing, emptyList(), "") ?: SoundPick.language).takeIf { it in all }?.let { listOf(it) } ?: all
        // A link whose language nobody knows is listed too.
        return can.filter { it.url == playing.url || now.isEmpty() || TrueSound.of(it).let { l -> l.isEmpty() || l.any { n -> n in now } } }
    }

    /** The link to play for a quality ([step] 0 = one that adapts by itself), or null. */
    fun linkFor(pool: List<StreamOption>, step: Int, playing: StreamOption): StreamOption? =
        pool.filter { (QualityLadder.stepFor(QualityLadder.valueOf(it))?.value ?: 0) == step && (step > 0 || !isWebPage(it)) }.minWithOrNull(
            compareBy<StreamOption> { if (it.url in SilentStreams.urls) 1 else 0 }.thenBy { if (isWebPage(it)) 1 else 0 }
                .thenBy { it.playRank ?: Int.MAX_VALUE }
                .thenBy { if (QualityPlan.serverOf(it) == QualityPlan.serverOf(playing)) 0 else 1 }
                .thenBy { if (QualityLadder.variantOf(it).isEmpty()) 0 else 1 }
        )

    /** The servers that can play this, the one with the most files first ([all] = the title's links in every language). */
    fun sources(pool: List<StreamOption>, all: List<StreamOption>): List<Server> {
        val files = toSave(all).groupingBy { QualityPlan.serverOf(it) }.eachCount()
        return pool.groupBy { QualityPlan.serverOf(it) }.toList()
            .sortedWith(compareByDescending<Pair<Int, List<StreamOption>>> { files[it.first] ?: 0 }.thenBy { it.first })
            .mapIndexed { i, (n, l) -> Server("Cinedor ${i + 1}", n, l.sortedByDescending(::step).map(::choice)) }
    }

    /** What to play when a server is picked: the quality being watched, else the closest one it has. */
    fun fromServer(server: Server, step: Int, auto: Boolean, playing: StreamOption): StreamOption? {
        val l = server.rows.map { it.stream }
        if (auto) linkFor(l, 0, playing)?.let { return it }
        val open = l.filterNot { PremiumAccess.isLocked(it) }.ifEmpty { l }
        val near = QualityLadder.pick(open, step.takeIf { it > 0 } ?: 1080) ?: return null
        return linkFor(open, QualityLadder.stepFor(QualityLadder.valueOf(near))?.value ?: 0, playing) ?: near
    }

    // ---- The player's Audio menu ----

    /** One language: a sound inside the video ([track]), another link ([stream]), or a copy that is a video of its own ([dub]). */
    class Sound(val name: String, val track: PlayerTrackOption?, val stream: StreamOption?, val dub: String?, val on: Boolean)

    /** The language that is heard, for the player's Audio button; null when nothing says it for sure. */
    fun heard(tracks: List<PlayerTrackOption>, playing: StreamOption?, dubs: List<String>, currentDub: String): String? {
        val names = trackNames(tracks, playing)
        val on = tracks.indexOfFirst { it.selected }.takeIf { it >= 0 }?.let { names[it] }?.takeIf { AudioLangs.isLanguage(it) }
        if (on != null && tracks.size > 1) return on
        val said = playing?.let { TrueSound.of(it) }.orEmpty()
        return (said.singleOrNull()?.takeIf { it != "Original" || dubs.size < 2 }
            ?: currentDub.takeIf { dubs.size > 1 && said.size < 2 }?.let { TrueSound.norm(AudioLangs.canonical(it)) } ?: on)?.takeIf { AudioLangs.isLanguage(it) }
    }

    /** One name per sound of the video; one nobody knows keeps the player's own ("Audio 2"). */
    fun trackNames(tracks: List<PlayerTrackOption>, playing: StreamOption?): List<String> {
        val own = tracks.map { t -> AudioLangs.canonical(t.label).takeIf { t.label.isNotBlank() && AudioLangs.isLanguage(it) }?.let(TrueSound::norm).orEmpty() }
        return (if (playing == null) own else TrueSound.tracks(playing, own)).mapIndexed { i, n -> n.ifBlank { tracks[i].label } }
    }

    /**
     * Every language that has a video, once, one of them ticked: the player's Audio menu and the Dub sheet both
     * show this. The sound inside the video is used first: it changes at once.
     */
    fun sounds(tracks: List<PlayerTrackOption>, streams: List<StreamOption>, playing: StreamOption?, dubs: List<String>, currentDub: String): List<Sound> {
        val names = trackNames(tracks, playing)
        // Two sounds inside: with one name for both there is nothing to pick.
        val inside = if (tracks.size > 1) tracks.withIndex().groupBy({ names[it.index] }, { it.value }).mapValues { (_, l) -> l.firstOrNull { it.selected } ?: l.first() }.takeIf { it.size > 1 }.orEmpty() else emptyMap()
        // The copies by the languages they are in; one that only says "Dual Audio" is no language.
        val copies = LinkedHashMap<String, String>()
        if (dubs.size > 1) dubs.forEach { d -> TrueSound.names(d).forEach { n -> copies.putIfAbsent(TrueSound.norm(n), d) } }
        val said = playing?.let { TrueSound.of(it) }.orEmpty()
        val heard = tracks.indexOfFirst { it.selected }.takeIf { it >= 0 && inside.isNotEmpty() }?.let { names[it] }
            ?: heard(tracks, playing, dubs, currentDub)
            ?: said.firstOrNull { it == SoundPick.language } ?: said.firstOrNull()
            ?: if (playing == null) "" else if (QualityPlan.serverOf(playing) == 1) TrueSound.norm("Original") else UNKNOWN
        val others = streams.filter { it.url != playing?.url && it.url !in SilentStreams.urls }
        return AudioLangs.sorted((copies.keys + streams.flatMap { TrueSound.of(it) } + inside.keys + heard).filter { it.isNotBlank() }.distinct()) { it }.map { n ->
            // The film's own language isn't known: a link that names its sounds is listed under those, not once more as "Original".
            val from = if (n == "Original") others.filter { o -> TrueSound.of(o).let { it.isEmpty() || n in it } } else others
            Sound(
                n, inside[n], if (n == heard) playing else SoundPick.links(from, n).takeIf { it.isNotEmpty() }?.let { SoundPick.link(it, n, playing) },
                copies[n], n == heard
            )
            // The opened copy's own name, when the video doesn't have that sound: picking it would do nothing.
        }.filter { it.on || it.track != null || it.stream != null || (it.dub != null && it.dub != currentDub) }
    }

    /** The one playing, when nobody says its language. */
    const val UNKNOWN = "This audio"
}

/** 1080 for a 1920×800 film too: a wide picture is named after its width, as everywhere. 0 = not known. */
internal fun pictureHeight(width: Int, height: Int): Int {
    if (width <= 0 || height <= 0) return maxOf(height, 0)
    return maxOf(minOf(width, height), maxOf(width, height) * 9 / 16)
}
