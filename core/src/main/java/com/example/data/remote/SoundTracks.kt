package com.example.data.remote

/**
 * The languages written inside a video, one per sound and in the file's order ("" = the file doesn't say).
 * Only a few KB are read ([read] gives bytes from a place), also when the file's index is at its end.
 */
class SoundTracks(private val read: (from: Long, size: Int) -> ByteArray?) {
    private var buf = ByteArray(0)
    private var from = 0L

    /** Null when the file can't be read. */
    fun load(): List<String>? {
        buf = read(0, FIRST) ?: return null
        if (buf.size < 12) return null
        return if (number(0, 4) == 0x1A45DFA3L) mkv() else if (word(4) in setOf("ftyp", "moov", "mdat", "free", "wide", "skip")) mp4() else null
    }

    // ---- What is read ----

    /** True when these bytes are here (asks for them when they aren't). */
    private fun have(at: Long, size: Int, more: Int = WINDOW): Boolean {
        if (at >= from && at + size <= from + buf.size) return true
        val start = maxOf(0L, at - BEFORE)
        buf = read(start, maxOf(more, size) + (at - start).toInt()) ?: return false
        from = start
        return at + size <= from + buf.size
    }

    private fun number(at: Long, len: Int): Long { var v = 0L; for (i in 0 until len) v = (v shl 8) or (buf[(at - from).toInt() + i].toLong() and 0xff); return v }
    private fun text(at: Long, len: Int) = String(buf, (at - from).toInt(), len, Charsets.UTF_8).trim('\u0000', ' ')
    private fun word(at: Long) = String(buf, (at - from).toInt(), 4, Charsets.ISO_8859_1)

    // ---- MP4 ----

    private class Box(val type: String, val at: Long, val end: Long)

    private fun box(at: Long, limit: Long): Box? {
        if (at + 8 > limit || !have(at, 8)) return null
        val size = number(at, 4)
        val type = word(at + 4)
        return when {
            size == 1L -> if (have(at, 16)) Box(type, at + 16, at + number(at + 8, 8)) else null
            size == 0L -> Box(type, at + 8, limit)
            size < 8 -> null
            else -> Box(type, at + 8, at + size)
        }?.takeIf { it.end > at }
    }

    private fun mp4(): List<String>? {
        var at = 0L
        repeat(12) {
            val b = box(at, Long.MAX_VALUE) ?: return null
            if (b.type == "moov") return tracks(b)
            at = b.end
        }
        return null
    }

    private fun tracks(moov: Box): List<String> {
        val out = ArrayList<String>()
        var at = moov.at
        repeat(60) {
            val b = box(at, moov.end) ?: return out
            if (b.type == "trak") sound(b)?.let { out += it }
            at = b.end
        }
        return out
    }

    /** The language of one track; null when it isn't a sound. */
    private fun sound(trak: Box): String? {
        var code = ""; var name = ""; var heard = false
        var at = trak.at
        var end = trak.end
        var steps = 0
        while (steps++ < 16) {
            val b = box(at, end) ?: break
            when (b.type) {
                "mdia" -> { at = b.at; end = b.end; continue }
                "mdhd" -> if (have(b.at, 36)) {
                    val l = number(b.at + if (number(b.at, 1) == 1L) 32 else 20, 2).toInt()
                    code = listOf(10, 5, 0).map { ((l shr it) and 31) + 0x60 }.takeIf { c -> c.all { it in 0x61..0x7a } }?.joinToString("") { it.toChar().toString() }.orEmpty()
                }
                "hdlr" -> {
                    if (!have(b.at, 12)) return null
                    heard = word(b.at + 8) == "soun"
                    if (!heard) return null
                }
                "minf" -> break
            }
            at = b.end
        }
        if (!heard) return null
        // The track's own title comes last in it.
        val tail = maxOf(trak.at, trak.end - TAIL)
        if (have(tail, (trak.end - tail).toInt())) {
            val s = String(buf, (tail - from).toInt(), (trak.end - tail).toInt(), Charsets.ISO_8859_1)
            val u = s.lastIndexOf("udta")
            val n = if (u >= 0) s.indexOf("name", u) else -1
            if (n >= 4) {
                val size = number(tail + n - 4, 4).toInt() - 8
                if (size in 1..400 && n + 4 + size <= s.length) name = text(tail + n + 4, size)
            }
        }
        return AudioLangs.ofTrack(name, code)
    }

    // ---- MKV ----

    private class El(val id: Long, val at: Long, val size: Long) { val end get() = at + size }

    private fun element(at: Long): El? {
        fun width(i: Long): Int = (number(i, 1).toInt()).let { if (it == 0) 0 else Integer.numberOfLeadingZeros(it) - 23 }
        if (!have(at, 12)) return null
        val w = width(at); if (w !in 1..4) return null
        val sw = width(at + w); if (sw == 0) return null
        val all = (1L shl (7 * sw)) - 1
        val raw = number(at + w, sw) and all
        return El(number(at, w), at + w + sw, if (raw == all) Long.MAX_VALUE / 4 else raw)
    }

    private fun mkv(): List<String>? {
        val top = element(0) ?: return null
        val seg = element(top.end)?.takeIf { it.id == 0x18538067L } ?: return null
        var at = seg.at
        repeat(40) {
            val e = element(at) ?: return null
            when (e.id) {
                0x1654AE6BL -> return entries(e)
                // The pictures begin: the tracks were before them.
                0x1F43B675L -> return null
                0x114D9B74L -> tracksAt(e)?.let { p -> element(seg.at + p)?.takeIf { it.id == 0x1654AE6BL }?.let { return entries(it) } }
            }
            at = e.end
        }
        return null
    }

    /** Where the file's own list of contents says the tracks are. */
    private fun tracksAt(head: El): Long? {
        if (head.size > 4096 || !have(head.at, head.size.toInt())) return null
        var at = head.at
        while (at < head.end) {
            val s = element(at) ?: return null
            if (s.id == 0x4DBBL) {
                var id = 0L; var pos = -1L; var i = s.at
                while (i < s.end) { val x = element(i) ?: break; if (x.size > 8 || x.end > s.end) break; if (x.id == 0x53ABL) id = number(x.at, x.size.toInt()); if (x.id == 0x53ACL) pos = number(x.at, x.size.toInt()); i = x.end }
                if (id == 0x1654AE6BL && pos >= 0) return pos
            }
            at = s.end
        }
        return null
    }

    private fun entries(all: El): List<String>? {
        if (all.size > BIGGEST || !have(all.at, all.size.toInt(), all.size.toInt() + 16)) return null
        val out = ArrayList<String>()
        var at = all.at
        while (at < all.end) {
            val t = element(at) ?: break
            if (t.id == 0xAEL) {
                var type = 0L; var lang = ""; var tag = ""; var name = ""; var i = t.at
                while (i < t.end) {
                    val x = element(i) ?: break
                    if (x.end > t.end) break
                    val len = x.size.toInt()
                    if (len > 0) when (x.id) {
                        0x83L -> type = number(x.at, minOf(len, 8))
                        0x22B59CL -> lang = text(x.at, len)
                        0x22B59DL -> tag = text(x.at, len)
                        0x536EL -> name = text(x.at, len)
                    }
                    i = x.end
                }
                if (type == 2L) out += AudioLangs.ofTrack(name, tag.ifBlank { lang })
            }
            at = t.end
        }
        return out
    }

    companion object {
        private const val FIRST = 16 * 1024
        private const val WINDOW = 4 * 1024
        private const val BEFORE = 1024L
        private const val TAIL = 1000L
        private const val BIGGEST = 512 * 1024

        /** The sounds an HLS list names; empty when it names none. */
        fun ofPlaylist(text: String): List<String> =
            Regex("#EXT-X-MEDIA:[^\\r\\n]*").findAll(text).map { it.value }.filter { "TYPE=AUDIO" in it }.map { l ->
                fun of(k: String) = Regex("[:,]$k=\"([^\"]*)\"").find(l)?.groupValues?.get(1).orEmpty()
                of("GROUP-ID") to AudioLangs.ofTrack(of("NAME"), of("LANGUAGE"))
            }.toList().let { l -> l.filter { it.first == l.first().first } }.map { it.second }
    }
}
