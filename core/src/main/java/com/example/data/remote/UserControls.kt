package com.example.data.remote

import org.json.JSONObject

/**
 * What the admin set for ONE user (Firebase `userControls/<uid>`, field "j"), shared by the phone app and the Admin app.
 *
 *     {"on": {"ads": {"v": false, "u": 0}}, "num": {"quality": {"v": 720, "u": 1767400000000}},
 *      "msg": {"id": "m1", "title": "…", "text": "…"}, "sp": {"badges": ["vip"], …}}
 *
 * "u" is when it ends by itself (0 = never). A key that is missing means "like everybody".
 */
object UserControls {
    class Switch(val id: String, val label: String, val note: String = "", /** Can only be taken away, not given. */ val offOnly: Boolean = false)
    class Group(val name: String, val title: String, val switches: List<Switch>)

    val groups = listOf(
        Group("Ads", "ADS", listOf(
            Switch("ads", "Ads", "Banner and full screen"), Switch("sponsored", "Sponsored"),
            Switch("posterLink", "Poster links"), Switch("voiceIntro", "Voice intro"))),
        Group("Ads", "POPUPS", listOf(
            Switch("popups", "All popups", offOnly = true), Switch("premiumPopup", "Premium popup"), Switch("sharePopup", "Share popup"),
            Switch("communityPopup", "Community popup"), Switch("newsPopup", "News and film popup"), Switch("notifications", "Notifications", offOnly = true))),
        Group("Video", "PLAYER", listOf(
            Switch("cast", "Cast", offOnly = true), Switch("mini", "Mini player", offOnly = true), Switch("onlineSubs", "Online subtitles", offOnly = true))),
        Group("Video", "SERVERS", listOf(
            Switch("server4", "Cinedor 3"), Switch("server3", "Cinedor 4"), Switch("server5", "Cinedor 5"), Switch("server6", "Cinedor 6"), Switch("server7", "Cinedor 7"))),
        Group("Download", "DOWNLOAD", listOf(Switch("download", "Download", "New downloads", offOnly = true))),
        Group("Pages", "PAGES", listOf(
            Switch("s:tv", "Live TV"), Switch("s:shorts", "Shorts"), Switch("s:music", "Music"), Switch("s:ai", "Cinedor Ai"),
            Switch("kids", "Kids", offOnly = true), Switch("s:adult", "18+ Zone"), Switch("s:explore", "Search"), Switch("s:myList", "My List"),
            Switch("s:premium", "Fan Card"), Switch("s:feedback", "Feedback"))),
        Group("Home", "HOME ROWS", listOf(
            Switch("s:continueWatching", "Continue Watching"), Switch("s:picks", "Cinedor Picks"), Switch("s:newUploads", "New uploads"),
            Switch("s:banglaLatest", "Latest Bangla"), Switch("s:sports", "Live sports"), Switch("s:snow", "Winter snow")))
    )
    val all: List<Switch> get() = groups.flatMap { it.switches }

    private fun live(o: JSONObject?, now: Long): JSONObject? = o?.takeIf { it.optLong("u") == 0L || it.optLong("u") > now }

    /** true / false = set for this user; null = like everybody. */
    fun on(mine: JSONObject?, id: String, now: Long = System.currentTimeMillis()): Boolean? =
        live(mine?.optJSONObject("on")?.optJSONObject(id), now)?.let { if (it.has("v")) it.optBoolean("v") else null }

    /** "quality" (highest p to watch) or "downloads" (files at the same time); null = by the plan. */
    fun num(mine: JSONObject?, id: String, now: Long = System.currentTimeMillis()): Int? =
        live(mine?.optJSONObject("num")?.optJSONObject(id), now)?.optInt("v")?.takeIf { it > 0 }

    /** Changes one switch; [value] null = back to "like everybody". */
    fun set(mine: JSONObject, id: String, value: Boolean?, until: Long = 0L) = put(mine, "on", id, value, until)
    fun setNum(mine: JSONObject, id: String, value: Int?, until: Long = 0L) = put(mine, "num", id, value, until)
    private fun put(mine: JSONObject, part: String, id: String, value: Any?, until: Long) {
        val o = mine.optJSONObject(part) ?: JSONObject().also { mine.put(part, it) }
        if (value == null) o.remove(id) else o.put(id, JSONObject().put("v", value).put("u", until))
        if (o.length() == 0) mine.remove(part)
    }

    /** The Admin panel's settings as this user gets them. [config] itself is not changed. */
    fun patch(config: JSONObject, mine: JSONObject?, now: Long = System.currentTimeMillis(), messageSeen: String = ""): JSONObject {
        if (mine == null || mine.length() == 0) return config
        val out = JSONObject(config.toString())
        fun part(k: String) = out.optJSONObject(k) ?: JSONObject().also { out.put(k, it) }
        fun switch(id: String, vararg keys: String) { val v = on(mine, id, now) ?: return; keys.forEach { part(it).put("enabled", v) } }
        switch("ads", "ads"); switch("sponsored", "sponsored"); switch("posterLink", "posterLink"); switch("voiceIntro", "voiceIntro")
        if (on(mine, "popups", now) == false) listOf("premium", "sharePrompt", "community", "spotlight", "announcement").forEach { part(it).put("enabled", false) }
        switch("premiumPopup", "premium"); switch("sharePopup", "sharePrompt"); switch("communityPopup", "community"); switch("newsPopup", "spotlight", "announcement")
        for (id in listOf("server3", "server4", "server5", "server6", "server7")) on(mine, id, now)?.let { part("serversOn").put(id, it) }
        if (on(mine, "onlineSubs", now) == false) out.put("openSubtitlesKey", "")
        mine.optJSONObject("on")?.keys()?.asSequence()?.filter { it.startsWith("s:") }?.forEach { id -> on(mine, id, now)?.let { part("sections").put(id.drop(2), it) } }
        // A message only for this user comes as the normal notice, one time.
        mine.optJSONObject("msg")?.let { m ->
            val id = "me-" + m.optString("id")
            if (m.optString("title").isNotBlank() && id != messageSeen) out.put("announcement", JSONObject().put("enabled", true).put("id", id)
                .put("title", m.optString("title")).put("message", m.optString("text")).put("buttonText", "OK").put("buttonUrl", ""))
        }
        return out
    }
}
