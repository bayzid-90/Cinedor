package com.example.ui.account

import com.example.data.local.WatchHistoryItem
import com.example.data.local.WatchlistItem
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/** What an account keeps: My List, watch progress and the settings that follow the user. */
data class AccountData(
    val list: Map<String, WatchlistItem> = emptyMap(),
    val history: Map<String, WatchHistoryItem> = emptyMap(),
    val settings: String = "",
    /** One short mark per title ever watched: the number on the Fan Card, which clearing the history doesn't lower. */
    val seen: Set<String> = emptySet()
) {
    /** The newest titles only, so one account always fits in one Firebase document. */
    fun capped() = copy(
        list = list.values.sortedByDescending { it.updatedAtMillis }.take(MAX_LIST).associateBy { it.id },
        history = history.values.sortedByDescending { it.updatedAtMillis }.take(MAX_HISTORY).associateBy { it.id },
        seen = if (seen.size <= MAX_SEEN) seen else seen.sorted().take(MAX_SEEN).toSet()
    )

    /** Compact text for Firebase: short JSON, zipped. */
    fun pack(): String {
        val o = JSONObject().put("v", 1).put("s", settings)
        o.put("l", JSONArray().apply {
            list.values.sortedBy { it.id }.forEach {
                put(JSONArray(listOf(it.id, it.contentId, it.title, it.posterUrl, it.mediaType, it.source, it.year, it.rating, it.languageBadge, it.updatedAtMillis)))
            }
        })
        o.put("h", JSONArray().apply {
            history.values.sortedBy { it.id }.forEach {
                put(JSONArray(listOf(it.id, it.contentId, it.title, it.posterUrl, it.mediaType, it.source, it.season, it.episode, it.positionMs, it.durationMs, it.updatedAtMillis)))
            }
        })
        o.put("w", seen.sorted().joinToString(" "))
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { it.write(o.toString().toByteArray()) }
        return android.util.Base64.encodeToString(out.toByteArray(), android.util.Base64.NO_WRAP)
    }

    companion object {
        const val MAX_LIST = 1000
        const val MAX_HISTORY = 200
        const val MAX_SEEN = 5000

        fun mark(id: String): String = Integer.toString(id.hashCode(), 36)

        /** Unzipped size nobody reaches honestly; stops a damaged document from filling the memory. */
        private const val MAX_BYTES = 4_000_000

        /** null = the text is damaged (then it must not be treated as "everything was deleted"). */
        fun unpack(text: String): AccountData? = runCatching {
            val raw = GZIPInputStream(ByteArrayInputStream(android.util.Base64.decode(text, android.util.Base64.NO_WRAP))).use { z ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(8192)
                while (true) {
                    val n = z.read(buf); if (n < 0) break
                    out.write(buf, 0, n)
                    check(out.size() <= MAX_BYTES)
                }
                out.toString("UTF-8")
            }
            val o = JSONObject(raw)
            fun rows(key: String): List<JSONArray> = o.getJSONArray(key).let { a -> (0 until a.length()).map { a.getJSONArray(it) } }
            AccountData(
                list = rows("l").map {
                    WatchlistItem(it.getString(0), it.getString(1), it.getString(2), it.getString(3), it.getString(4), it.getString(5),
                        it.getString(6), it.getString(7), it.getString(8), it.getLong(9))
                }.associateBy { it.id },
                history = rows("h").map {
                    WatchHistoryItem(it.getString(0), it.getString(1), it.getString(2), it.getString(3), it.getString(4), it.getString(5),
                        it.getInt(6), it.getInt(7), it.getLong(8), it.getLong(9), it.getLong(10))
                }.associateBy { it.id },
                settings = o.optString("s"),
                seen = o.optString("w").split(' ').filter { it.isNotBlank() }.toSet()
            )
        }.getOrNull()

        /**
         * Joins this phone's titles with the account's. [base] = the ids both had after the last save.
         * In both: the newer one wins. Only on one side: it is new, unless both had it before and it
         * hasn't been touched since; then the other side deleted it, and it goes.
         */
        fun <T> merge(phone: Map<String, T>, account: Map<String, T>, base: Set<String>, lastSync: Long, at: (T) -> Long): Map<String, T> {
            val out = LinkedHashMap<String, T>()
            for (id in phone.keys + account.keys) {
                val p = phone[id]
                val a = account[id]
                val keep = when {
                    p != null && a != null -> if (at(a) > at(p)) a else p
                    else -> (p ?: a)!!.takeUnless { id in base && at(it) <= lastSync }
                }
                if (keep != null) out[id] = keep
            }
            return out
        }
    }
}
