package com.example.ui.account

import android.content.Context
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.data.remote.UserControls
import com.example.ui.components.RemoteConsole
import org.json.JSONObject

/**
 * What the admin set only for this user ([UserControls]). It is read together with the plan (every few hours, never while the
 * app opens) and kept on the phone, so the app starts with it and works without internet.
 */
object MyControls {
    private const val PREFS = "cinedor_controls"
    var mine by mutableStateOf<JSONObject?>(null)
        private set
    private var owner = ""
    /** The last message for this user that was closed. */
    var seen = ""
        private set

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(c: Context) {
        val p = prefs(c)
        owner = p.getString("uid", "").orEmpty(); seen = p.getString("seen", "").orEmpty()
        mine = p.getString("j", null)?.let { runCatching { JSONObject(it) }.getOrNull() }
    }

    fun on(id: String): Boolean = UserControls.on(mine, id) ?: true
    val maxQuality: Int? get() = UserControls.num(mine, "quality")
    val downloads: Int? get() = UserControls.num(mine, "downloads")

    fun markSeen(c: Context, id: String) { seen = id; prefs(c).edit().putString("seen", id).apply() }

    /** [code] and [body] are Firebase's answer about [uid]. No answer changes nothing. */
    fun take(c: Context, uid: String, code: Int, body: String) {
        val now = when {
            code == 404 -> null
            code in 200..299 -> runCatching { JSONObject(JSONObject(body).optJSONObject("fields")?.optJSONObject("j")?.optString("stringValue").orEmpty()) }.getOrNull()
            else -> { Log.i("CinedorControls", "No answer: $code"); if (uid != owner) clear(c); return }
        }
        val text = now?.takeIf { it.length() > 0 }?.toString()
        prefs(c).edit().putString("uid", uid).putString("j", text).apply()
        val changed = text != mine?.toString()
        owner = uid; mine = text?.let { JSONObject(it) }
        if (changed) RemoteConsole.again()
    }

    /** Signed out: what was set for that user leaves this phone. */
    fun clear(c: Context) {
        if (mine == null && owner.isBlank()) return
        prefs(c).edit().remove("uid").remove("j").apply()
        owner = ""; mine = null
        RemoteConsole.again()
    }
}
