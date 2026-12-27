package com.example.kids

import android.content.Context
import com.example.data.model.MediaItem
import com.example.data.model.StreamOption
import com.example.data.remote.QualityPlan
import com.example.data.remote.Server2Client
import com.example.data.remote.Server6Client
import com.example.i18n.Lang
import com.example.ui.components.QualityLadder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** One upload of a cartoon on a server; [sounds] = first letters of its languages ("bhe"). */
class KidsCopy(val server: Int, val title: String, val query: String, val id: String, val sounds: String, val runs: List<IntArray>)

/** An episode: [ask] is the season's number on the server, which often calls every season "1". */
class KidsEpisode(val season: Int, val ask: Int, val number: Int, val copy: KidsCopy)

/** A picture of TMDB and the part of it that shows the face: middle and half height, as parts of the picture. */
data class KidsFace(val path: String, val x: Float, val y: Float, val r: Float)

class KidsShow(
    val id: String, val name: String, val bangla: String, val year: String, val age: Int,
    val poster: String, val face: KidsFace, val wide: String, val copies: List<KidsCopy>
) {
    val film: Boolean get() = id.startsWith("movie")
    val label: String get() = if (Lang.code == "bn" && bangla.isNotBlank()) bangla else name

    /** The copies with the wanted sound first. */
    fun copiesFor(sound: String): List<KidsCopy> = copies.sortedBy { c ->
        val s = c.sounds
        // Bangla isn't there: Hindi is understood best, then English.
        val order = when (sound) { "bn" -> "bhe"; "hi" -> "hbe"; else -> "ehb" }
        // An upload that doesn't say its language is Hindi or English: behind the wanted one, before a wrong one.
        order.indexOfFirst { it in s }.let { if (it >= 0) it * 2 else if (sound == "bn") 5 else 1 }
    }

    /** Every episode once, in order; two uploads of the same season give the one with the wanted sound. */
    fun episodes(sound: String): List<KidsEpisode> = if (film) emptyList() else
        copiesFor(sound).flatMap { c -> c.runs.flatMap { (season, ask, from, to) -> (from..to).map { KidsEpisode(season, ask, it, c) } } }
            .distinctBy { it.season to it.number }.sortedWith(compareBy({ it.season }, { it.number }))
}

/** The cartoons of Kids: a fixed list in the app (assets/kids.json). Every one was opened and looked at before. */
object KidsShows {
    @Volatile private var all: List<KidsShow>? = null

    suspend fun load(context: Context): List<KidsShow> = all ?: withContext(Dispatchers.IO) {
        read(context.assets.open("kids.json").bufferedReader().use { it.readText() }).also { all = it }
    }

    fun read(text: String): List<KidsShow> {
        val a = JSONArray(text)
        return (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            val f = o.getJSONArray("f")
            val c = o.getJSONArray("c")
            KidsShow(
                o.getString("id"), o.getString("n"), o.optString("bn"), o.optString("y"), o.getInt("a"), o.getString("p"),
                KidsFace(f.getString(0), f.getDouble(1).toFloat(), f.getDouble(2).toFloat(), f.getDouble(3).toFloat()),
                o.getJSONArray("w").getString(0),
                (0 until c.length()).map { copy(c.getJSONObject(it)) }
            )
        }
    }

    private fun copy(o: JSONObject): KidsCopy {
        val e = o.optJSONArray("e") ?: JSONArray()
        return KidsCopy(
            o.getString("s").toInt(), o.getString("t"), o.getString("q"), o.optString("i"), o.optString("l"),
            (0 until e.length()).map { n -> e.getJSONArray(n).let { r -> IntArray(4) { k -> r.getInt(k) } } }
        )
    }

    fun forAge(list: List<KidsShow>, age: Int): List<KidsShow> = list.filter { it.age <= age }

    fun search(list: List<KidsShow>, text: String): List<KidsShow> {
        val q = plain(text)
        if (q.isEmpty()) return emptyList()
        // From the beginning of any word: "jerry" finds Tom and Jerry, "tom" doesn't find "Bottom".
        fun hit(name: String): Boolean { val w = name.split(' ', '-', ':').map(::plain).filter { it.isNotEmpty() }; return w.indices.any { i -> w.drop(i).joinToString("").startsWith(q) } }
        return list.filter { hit(it.name) || hit(it.bangla) }
            .sortedBy { if (plain(it.name).startsWith(q) || plain(it.bangla).startsWith(q)) 0 else 1 }
    }

    private fun plain(s: String): String = s.lowercase().filter { it.isLetterOrDigit() || it.category in marks }
    /** The vowel signs of Bangla and Hindi belong to the letters. */
    private val marks = setOf(CharCategory.COMBINING_SPACING_MARK, CharCategory.NON_SPACING_MARK)

    /** Letters and digits outside brackets: "[Ep 01-10 Added]" grows, the name stays. */
    private fun bare(t: String) = t.replace(Regex("\\[[^]]*]"), " ").lowercase().filter { it.isLetterOrDigit() }

    /** The server gives its uploads a new address every time, so the upload is found by its exact name. */
    internal fun pick(hits: List<MediaItem>, title: String): MediaItem? =
        hits.firstOrNull { it.title.trim() == title.trim() } ?: hits.filter { bare(it.title) == bare(title) }.distinctBy { it.title }.singleOrNull()

    /** The video files of one upload, the best picture a phone needs first. Never a web page. */
    suspend fun links(copy: KidsCopy, season: Int, episode: Int): List<StreamOption> {
        val found: List<StreamOption> = if (copy.server == 6) {
            if (!Server6Client.allowed) return emptyList()
            val item = MediaItem(id = copy.id, title = copy.title, source = Server6Client.SOURCE)
            if (episode > 0) Server6Client.streams(item, season, episode) else Server6Client.mediaDetail(item)?.streams.orEmpty().ifEmpty { Server6Client.streams(item, 0, 0) }
        } else {
            val item = pick(Server2Client.search(copy.query), copy.title) ?: return emptyList()
            if (episode > 0) Server2Client.streams(item, season, episode) else Server2Client.mediaDetail(item)?.streams.orEmpty().ifEmpty { Server2Client.streams(item, 0, 0) }
        }
        return found.filter { QualityPlan.watch(it) == QualityPlan.Watch.PLAYER }.distinctBy { it.url }.sortedByDescending { o ->
            // More than 1080p only makes the start slower on a small screen.
            val q = QualityLadder.valueOf(o)
            if (q > 1080) 1 else if (q == 0) 720 else q
        }
    }
}
