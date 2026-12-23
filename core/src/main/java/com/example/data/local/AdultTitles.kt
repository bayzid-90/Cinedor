package com.example.data.local

import com.example.data.model.MediaItem
import java.util.concurrent.ConcurrentHashMap

/** Titles shown in the 18+ Zone during this app session (kept out of history). */
object AdultTitles {
    private val keys = ConcurrentHashMap.newKeySet<String>()
    fun addAll(items: List<MediaItem>) { items.forEach { keys.add(it.id) } }
    /** Remembers which My List entries are 18+ titles: those never leave the phone (account sync skips them). */
    @Volatile var dir: java.io.File? = null
    private val file get() = dir?.let { java.io.File(it, "local_only.txt") }

    @Synchronized
    fun keepOnPhone(listId: String) {
        val f = file ?: return
        runCatching { if (listId !in onPhoneOnly()) f.appendText(listId + "\n") }
    }

    fun onPhoneOnly(): Set<String> =
        runCatching { file?.takeIf { it.exists() }?.readLines()?.toSet() }.getOrNull().orEmpty()

    fun contains(item: MediaItem): Boolean = item.id.isNotBlank() && item.id in keys
}
