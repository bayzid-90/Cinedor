package com.example.data.remote

import org.json.JSONArray
import org.json.JSONObject

/**
 * The page "Cinedor Official Community": groups, channels and the website. The Admin panel adds, changes,
 * moves and removes the links ("communityPage" in the settings); until it has done so the app shows its own.
 */
object Community {
    const val NAME = "Cinedor Official Community"
    const val MOST = 30

    data class Link(val id: String, val logo: String, val name: String, val text: String, val url: String, val button: String = "Join", val on: Boolean = true)

    /** The logos a link can have, and what they are called. */
    val LOGOS = linkedMapOf(
        "telegram" to "Telegram", "facebook" to "Facebook", "whatsapp" to "WhatsApp", "youtube" to "YouTube",
        "messenger" to "Messenger", "instagram" to "Instagram", "tiktok" to "TikTok", "web" to "Website"
    )

    private val OWN = listOf(
        Link("telegram", "telegram", "Telegram Channel", "Updates and new uploads", "https://t.me/cinedorbd"),
        Link("telegramGroup", "telegram", "Telegram Group", "Chat, requests and help", "https://t.me/+ZugC8jtFLA40NDQ1"),
        Link("facebookPage", "facebook", "Facebook Page", "Follow Cinedor", "https://www.facebook.com/share/14xMMKwGXhN/", "Follow"),
        Link("facebookGroup", "facebook", "Facebook Group", "Talk with other viewers", "https://www.facebook.com/share/g/1HLZR9KBGH/"),
        Link("website", "web", "Website", "cinedor.vercel.app", "https://cinedor.vercel.app", "Open")
    )
    /** The four links that phones with an older app read from "social". */
    private val OLD = setOf("telegram", "telegramGroup", "facebookPage", "facebookGroup")

    /** "t.me/x" → "https://t.me/x". Only web links; "" for anything else. */
    fun web(raw: String): String {
        val s = raw.trim()
        return when {
            s.isEmpty() || s.any { it.isWhitespace() } -> ""
            Regex("(?i)^https?://[^/?#]+\\.[^/?#]+.*").matches(s) -> s
            "://" !in s && Regex("^[A-Za-z0-9-]+(\\.[A-Za-z0-9-]+)+([/?#].*)?$").matches(s) -> "https://$s"
            else -> ""
        }
    }

    /** The logo that belongs to a link, for a link that is being written. */
    fun logoOf(url: String): String {
        val host = web(url).substringAfter("://").substringBefore('/').lowercase().removePrefix("www.")
        fun at(vararg h: String) = h.any { host == it || host.endsWith(".$it") }
        return when {
            at("t.me", "telegram.me", "telegram.org") -> "telegram"
            at("m.me", "messenger.com") -> "messenger"
            at("facebook.com", "fb.com", "fb.me", "fb.watch") -> "facebook"
            at("whatsapp.com", "wa.me") -> "whatsapp"
            at("youtube.com", "youtu.be") -> "youtube"
            at("instagram.com") -> "instagram"
            at("tiktok.com") -> "tiktok"
            else -> "web"
        }
    }

    fun enabled(root: JSONObject?): Boolean = root?.optJSONObject("communityPage")?.optBoolean("enabled", true) ?: true

    /** Every link, the ones that are off too. */
    fun all(root: JSONObject?): List<Link> {
        val list = root?.optJSONObject("communityPage")?.optJSONArray("links")
        if (list == null) {
            val old = root?.optJSONObject("social")
            return OWN.map { l -> if (l.id in OLD) l.copy(url = web(old?.optString(l.id).orEmpty()).ifEmpty { l.url }) else l }
        }
        return (0 until minOf(list.length(), MOST)).mapNotNull { i ->
            val o = list.optJSONObject(i) ?: return@mapNotNull null
            Link(
                o.optString("id").ifBlank { "l$i" }, o.optString("logo").takeIf { it in LOGOS } ?: logoOf(o.optString("url")), o.optString("name").trim(),
                o.optString("text").trim(), o.optString("url").trim(), o.optString("button").trim().ifEmpty { "Join" }, o.optBoolean("on", true)
            )
        }.distinctBy { it.id }
    }

    /** What the viewers get. Empty = the page is not in the app. */
    fun shown(root: JSONObject?): List<Link> =
        if (!enabled(root)) emptyList() else all(root).filter { it.on && it.name.isNotEmpty() }.map { it.copy(url = web(it.url)) }.filter { it.url.isNotEmpty() }

    /** Puts the page into the settings, and its first four links where an older app looks for them. */
    fun write(root: JSONObject, enabled: Boolean, links: List<Link>) {
        val a = JSONArray()
        links.take(MOST).forEach { a.put(JSONObject().put("id", it.id).put("logo", it.logo).put("name", it.name).put("text", it.text).put("url", it.url).put("button", it.button).put("on", it.on)) }
        root.put("communityPage", JSONObject().put("enabled", enabled).put("links", a))
        val old = root.optJSONObject("social") ?: JSONObject().also { root.put("social", it) }
        links.filter { it.id in OLD && web(it.url).isNotEmpty() }.forEach { old.put(it.id, web(it.url)) }
    }
}
