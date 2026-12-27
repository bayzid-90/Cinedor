package com.example.kids

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Calendar

/**
 * Kids: while it is on, the app is only the cartoon house. It stays on after the app is closed and
 * opened again, until somebody leaves it with the parents' PIN.
 */
object KidsMode {
    private const val PREFS = "cinedor_kids"
    /** Minutes a day; 0 = no limit. */
    val TIMES = listOf(0, 30, 60, 120, 180)
    /** The youngest age of each group, as the cartoons are marked. */
    val AGES = listOf(2, 5, 9)
    /** The sound asked for first. */
    val SOUNDS = listOf("bn", "hi", "en")

    var on by mutableStateOf(false)
        private set
    /** False until the parents have seen their page once. */
    var ready by mutableStateOf(false)
        private set
    var minutes by mutableIntStateOf(60)
        private set
    var age by mutableIntStateOf(5)
        private set
    var sound by mutableStateOf("bn")
        private set
    /** Watched today, and what was added today ("more time"). */
    var usedMs by mutableLongStateOf(0L)
        private set
    var extraMs by mutableLongStateOf(0L)
        private set
    private var day = 0
    private var loaded = false

    val limitMs: Long get() = if (minutes == 0) 0L else minutes * 60_000L + extraMs
    /** 0 = just begun, 1 = the time is over; always 0 without a limit. */
    val spent: Float get() = if (limitMs <= 0L) 0f else (usedMs.toFloat() / limitMs).coerceIn(0f, 1f)
    val over: Boolean get() = limitMs > 0L && usedMs >= limitMs

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun today(): Int = Calendar.getInstance().let { it.get(Calendar.YEAR) * 1000 + it.get(Calendar.DAY_OF_YEAR) }

    fun load(c: Context) {
        if (loaded) return
        loaded = true
        val p = prefs(c)
        on = p.getBoolean("on", false)
        ready = p.getBoolean("ready", false)
        minutes = p.getInt("minutes", 60)
        age = p.getInt("age", 5)
        sound = p.getString("sound", "bn") ?: "bn"
        day = p.getInt("day", 0)
        usedMs = p.getLong("used", 0L)
        extraMs = p.getLong("extra", 0L)
        newDay()
    }

    private fun newDay() {
        val d = today()
        if (d != day) { day = d; usedMs = 0L; extraMs = 0L }
    }

    fun save(c: Context) {
        prefs(c).edit().putBoolean("on", on).putBoolean("ready", ready).putInt("minutes", minutes).putInt("age", age)
            .putString("sound", sound).putInt("day", day).putLong("used", usedMs).putLong("extra", extraMs).apply()
    }

    fun enter(c: Context) { load(c); on = true; save(c) }
    fun leave(c: Context) { on = false; save(c) }
    fun begin(c: Context) { ready = true; save(c) }
    fun chooseTime(c: Context, m: Int) { minutes = m; extraMs = 0L; save(c) }
    fun chooseAge(c: Context, a: Int) { age = a; save(c) }
    fun chooseSound(c: Context, s: String) { sound = s; save(c) }

    /** Kids was open for [ms] more. */
    fun count(ms: Long) { newDay(); if (limitMs > 0L) usedMs = (usedMs + ms).coerceAtMost(limitMs) else usedMs += ms }

    /** The parents give [m] minutes more, from now on. */
    fun moreTime(c: Context, m: Int) {
        newDay()
        if (minutes > 0) extraMs = usedMs + m * 60_000L - minutes * 60_000L
        save(c)
    }

    // ---- Where each cartoon was left ----

    fun place(c: Context, id: String): Pair<Int, Long> =
        prefs(c).getString("at_$id", null)?.split(':')?.let { (it[0].toIntOrNull() ?: 0) to (it.getOrNull(1)?.toLongOrNull() ?: 0L) } ?: (0 to 0L)

    fun keepPlace(c: Context, id: String, episode: Int, positionMs: Long) {
        prefs(c).edit().putString("at_$id", "$episode:$positionMs").apply()
    }

    internal fun forTest(c: Context) { loaded = false; prefs(c).edit().clear().commit(); load(c) }
}
