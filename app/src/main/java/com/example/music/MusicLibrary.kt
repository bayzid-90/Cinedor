package com.example.music

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray

/** Favourite and recently played songs, kept on the phone. */
object MusicLibrary {
    private const val PREFS = "cinedor_music"
    var favorites by mutableStateOf<List<Track>>(emptyList())
        private set
    var recent by mutableStateOf<List<Track>>(emptyList())
        private set
    private var loaded = false

    fun load(c: Context) {
        if (loaded) return
        loaded = true
        val p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        favorites = read(p.getString("fav", "[]"))
        recent = read(p.getString("recent", "[]"))
    }

    private fun read(s: String?): List<Track> = runCatching {
        val arr = JSONArray(s ?: "[]")
        (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.let(Track::fromJson) }
    }.getOrDefault(emptyList())

    private fun save(c: Context) {
        val fav = JSONArray().apply { favorites.forEach { put(it.toJson()) } }
        val rec = JSONArray().apply { recent.forEach { put(it.toJson()) } }
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("fav", fav.toString()).putString("recent", rec.toString()).apply()
    }

    fun isFavorite(t: Track) = favorites.any { it.id == t.id }

    fun toggleFavorite(c: Context, t: Track) {
        favorites = if (isFavorite(t)) favorites.filterNot { it.id == t.id } else listOf(t) + favorites
        save(c)
    }

    fun played(c: Context, t: Track) {
        recent = (listOf(t) + recent.filterNot { it.id == t.id }).take(50)
        save(c)
    }

    fun clearRecent(c: Context) {
        recent = emptyList()
        save(c)
    }
}
