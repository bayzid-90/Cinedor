package com.example.ui.account

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalContext
import com.example.data.remote.LoginConfig
import com.example.ui.components.RemoteConsole
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The sign-in page at the start of the app. It asks until the viewer signs in or picks "Continue as Guest";
 * a guest is not asked again (Me › Sign in stays). Off whenever sign-in is off in the Admin panel.
 */
object LoginGate {
    private const val PREFS = "cinedor_login_gate"

    var open by mutableStateOf(false)
        private set
    private var decided = false
    private var byLink = false

    /** A fresh start of the app; [byLink] = opened from a notification or a widget, which must go straight to its title. */
    fun start(byLink: Boolean) { decided = false; open = false; this.byLink = byLink }

    fun isGuest(c: Context): Boolean = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("guest", false)

    internal fun due(config: LoginConfig, signedIn: Boolean, guest: Boolean): Boolean =
        (config.googleReady || config.emailReady) && !signedIn && !guest

    /** After the splash. A new install may still be fetching the Admin settings, so it waits for them a little. */
    suspend fun decide(c: Context) {
        if (decided) return
        if (!byLink && !isGuest(c) && Account.user == null) {
            withTimeoutOrNull(3_000L) { snapshotFlow { RemoteConsole.config }.first { it != null } }
            open = due(Account.config, Account.user != null, isGuest(c))
        }
        decided = true
    }

    fun guest(c: Context) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("guest", true).apply()
        open = false
    }

    fun close() { open = false }
}

/** Drawn over the whole app, menu included. */
@Composable
fun LoginGateHost(posters: List<String>) {
    if (!LoginGate.open) return
    val context = LocalContext.current
    val show = LoginGate.due(Account.config, Account.user != null, guest = false)
    // Signed in, or switched off by the admin meanwhile.
    LaunchedEffect(show) { if (!show) LoginGate.close() }
    if (show) SignInScreen(posters, onClose = { LoginGate.close() }, onGuest = { LoginGate.guest(context) }, atStart = true)
}
