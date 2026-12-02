package com.example.data.local

import android.content.Context
import com.example.data.remote.TvChannel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Favourite Live TV channels, kept on the device. Saved by channel name (not the playlist id),
 * so a favourite survives playlist updates. Used by the phone app and the TV app.
 */
object TvFavorites {
    private const val PREFS = "cinedor_tv_favorites"
    private const val KEY = "names"

    private val _keys = MutableStateFlow<Set<String>>(emptySet())
    val keys: StateFlow<Set<String>> = _keys.asStateFlow()
    @Volatile private var loaded = false

    fun keyOf(ch: TvChannel): String = ch.name.lowercase().replace(Regex("[^a-z0-9\\u0980-\\u09ff]"), "")

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        _keys.value = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getStringSet(KEY, emptySet()).orEmpty().toSet()
    }

    fun isFavorite(ch: TvChannel): Boolean = keyOf(ch) in _keys.value

    fun toggle(context: Context, ch: TvChannel) {
        load(context)
        val k = keyOf(ch)
        val next = if (k in _keys.value) _keys.value - k else _keys.value + k
        _keys.value = next
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putStringSet(KEY, HashSet(next)).apply()
    }
}
