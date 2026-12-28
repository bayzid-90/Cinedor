package com.example.music

import org.json.JSONObject

/** One song. [streamUrl] plays the full track. */
data class Track(
    val id: String,
    val title: String,
    val artist: String,
    val cover: String,
    val streamUrl: String,
    val durationSec: Int = 0,
    val genre: String = "",
    val plays: Long = 0,
    /** The whole title as YouTube has it, with the singers. Not kept in the favourites. */
    val full: String = "",
    /** Of a YouTube video: its channel, the channel's picture and followers, and the day it came out. */
    val channelId: String = "",
    val face: String = "",
    val followers: Long = 0,
    val date: String = ""
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("title", title).put("artist", artist).put("cover", cover)
        .put("url", streamUrl).put("dur", durationSec).put("genre", genre).put("plays", plays)
        .apply { if (channelId.isNotEmpty()) put("cid", channelId).put("face", face).put("subs", followers).put("at", date) }

    companion object {
        fun fromJson(o: JSONObject): Track? {
            val url = o.optString("url")
            if (url.isBlank()) return null
            return Track(
                id = o.optString("id").ifBlank { url },
                title = o.optString("title"),
                artist = o.optString("artist"),
                cover = o.optString("cover"),
                streamUrl = url,
                durationSec = o.optInt("dur"),
                genre = o.optString("genre"),
                plays = o.optLong("plays"), channelId = o.optString("cid"), face = o.optString("face"), followers = o.optLong("subs"), date = o.optString("at")
            )
        }
    }
}

/** The songs the admin adds in the Admin panel ("musicTracks"). */
object MusicApi {
    fun adminTracks(): List<Track> =
        com.example.ui.components.RemoteConsole.config?.musicTracks.orEmpty().map { t ->
            Track(
                id = "ad_" + (t.url.hashCode().toString()),
                title = t.title,
                artist = t.artist.ifBlank { "Cinedor" },
                cover = t.cover,
                streamUrl = t.url,
                genre = "Cinedor"
            )
        }
}
