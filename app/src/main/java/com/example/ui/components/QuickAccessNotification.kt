package com.example.ui.components

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.widget.RemoteViews
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R

/**
 * A quiet notification (no sound, in the "Silent" section) with two shortcuts:
 * "🏆 Top 10 Movies" opens Home's Top 10, "🔍 Search more" opens search.
 * Shown when the app starts; it can be swiped away and turned off in Me › Settings.
 */
object QuickAccessNotification {
    private const val CHANNEL = "cinedor_quick"
    private const val ID = 7001
    private const val PREFS = "cinedor_quick_notif"

    var enabled by mutableStateOf(true)
        private set

    fun load(context: Context) {
        enabled = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("on", true)
    }

    fun setEnabled(context: Context, on: Boolean) {
        enabled = on
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("on", on).apply()
        if (on) show(context) else cancel(context)
    }

    private fun open(context: Context, code: Int, link: String): PendingIntent =
        PendingIntent.getActivity(
            context, code,
            Intent(context, MainActivity::class.java)
                .setAction("cinedor.quick.$code")
                .putExtra("cinedor_link", link)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

    fun show(context: Context) {
        load(context)
        if (!enabled) return
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        runCatching {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(
                    NotificationChannel(CHANNEL, "Quick access", NotificationManager.IMPORTANCE_MIN).apply {
                        description = "Shortcuts to Top 10 and Search"
                        setShowBadge(false)
                        setSound(null, null)
                        enableVibration(false)
                    }
                )
            }
            val top10 = open(context, 1, "cinedor://open?page=top10")
            val search = open(context, 2, "cinedor://open?page=search")
            val views = RemoteViews(context.packageName, R.layout.notif_quick).apply {
                setOnClickPendingIntent(R.id.q_top10, top10)
                setOnClickPendingIntent(R.id.q_search, search)
            }
            val n = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_launcher_logo_mono)
                .setStyle(NotificationCompat.DecoratedCustomViewStyle())
                .setCustomContentView(views)
                .setCustomBigContentView(views)
                .setContentTitle("Cinedor")
                .setContentIntent(top10)
                .setPriority(NotificationCompat.PRIORITY_MIN)
                .setSilent(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
                .build()
            nm.notify(ID, n)
        }
    }

    fun cancel(context: Context) {
        runCatching { (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(ID) }
    }
}
