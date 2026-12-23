package com.example.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.example.data.model.MediaItem
import com.example.data.remote.PosterLinkConfig
import com.example.data.remote.TitleEdits
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Links the Admin panel puts on posters. A title with a link of its own always goes there. The
 * direct link opens from any poster, but only a few times a day and never twice in a row: the next
 * tap opens the film. Premium users don't get the direct link, like the other ads.
 */
object PosterLinks {
    private const val PREFS = "cinedor_poster_link"

    /** "t.me/x" → "https://t.me/x"; only web and app links are allowed, anything else is "". */
    fun clean(raw: String): String {
        val s = raw.trim()
        return when {
            s.isEmpty() || s.any { it.isWhitespace() } -> ""
            s.startsWith("cinedor://") || s.startsWith("https://") || s.startsWith("http://") -> s
            "://" !in s && Regex("^[A-Za-z0-9-]+(\\.[A-Za-z0-9-]+)+([/?#].*)?$").matches(s) -> "https://$s"
            else -> ""
        }
    }

    /** Whether the direct link may open now: [used] times today, the last one at [last]. */
    fun due(c: PosterLinkConfig, used: Int, last: Long, now: Long): Boolean =
        c.enabled && clean(c.link).isNotEmpty() && used < c.perDay &&
            // A clock set back must not lock it for ever.
            (now < last || now - last >= c.gapMinutes * 60_000L)

    /** Opens the poster's link. False: nothing to open, show the title as always. */
    fun open(context: Context, item: MediaItem, c: PosterLinkConfig? = RemoteConsole.config?.posterLink): Boolean {
        val own = clean(TitleEdits.link(item.title))
        if (own.isNotEmpty() && go(context, own)) return true

        if (c == null || PremiumState.isActive) return false
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val today = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date(now))
        val used = if (p.getString("day", "") == today) p.getInt("used", 0) else 0
        if (!due(c, used, p.getLong("last", 0L), now) || !go(context, clean(c.link))) return false
        p.edit().putString("day", today).putInt("used", used + 1).putLong("last", now).apply()
        return true
    }

    private fun go(context: Context, link: String): Boolean {
        if (link.startsWith("cinedor://")) {
            PushLink.pending = link
            return true
        }
        return runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.isSuccess
    }
}
