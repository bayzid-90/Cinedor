package com.example

import android.app.Application
import kotlinx.coroutines.launch

/** Starts Firebase (push notifications) before any screen or background message needs it. */
class CinedorApp : Application() {
    override fun onCreate() {
        super.onCreate()
        com.example.i18n.Lang.load(this)
        // Remember crashes so the details reach the admin's Feedback list on the next start.
        com.example.ui.components.CrashReporter.install(this)
        com.example.data.remote.Server2Client.cacheDir = filesDir
        com.example.data.remote.TitleEdits.init(filesDir)
        com.example.data.remote.Waiting.init(filesDir)
        com.example.data.remote.PlaylistWarmer.originalAudio = com.example.ui.components.AudioLangs::originalIndex
        com.example.data.remote.VideoFirst.init(filesDir)
        com.example.data.remote.ConsoleSource.cacheDir = filesDir
        com.example.data.local.AdultTitles.dir = filesDir
        com.example.ui.account.MyControls.load(this)
        // Server on/off switches from the last saved Admin settings, before anything is loaded.
        com.example.ui.components.RemoteConsole.applySaved()
        // Screen-state objects must be created on the main thread before any background work
        // touches them (otherwise: "Reading a state that was created after the snapshot was taken").
        com.example.ui.components.NotificationInbox.load(this)
        com.example.ui.components.QuickAccessNotification.load(this)
        com.example.ui.components.AutoQuality.load(this)
        com.example.ui.components.CinedorPush.start(this)
        com.example.ui.account.Account.load(this)
        com.example.ui.components.PremiumState.load(this)
        com.example.data.remote.MultiNet.start(this)
        // Country / phone stats for the admin, and "your problem is fixed" notices.
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO).launch {
            runCatching { com.example.ui.components.CrashReporter.sendPending(this@CinedorApp) }
            com.example.ui.components.CinedorCloud.reportDevice(this@CinedorApp)
            runCatching { com.example.ui.components.CinedorCloud.checkFixed(this@CinedorApp) }
            runCatching { com.example.ui.components.CinedorCloud.refreshInboxBadge(this@CinedorApp) }
            runCatching { com.example.ui.components.CinedorCloud.refreshPremium(this@CinedorApp) }
            runCatching {
                kotlinx.coroutines.delay(6000) // let the admin settings load first
                val config = com.example.ui.components.RemoteConsole.config
                runCatching { com.example.ui.account.Account.syncIfDue(this@CinedorApp) }
                if (config?.plans?.enabled == true) com.example.ui.components.CinedorCloud.syncReferral(this@CinedorApp, config.premiumSystem.referralDays)
            }
        }
    }
}
