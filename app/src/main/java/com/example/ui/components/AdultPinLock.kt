package com.example.ui.components

import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.window.DialogWindowProvider
import com.example.ui.account.Account
import com.example.ui.account.GoogleSignIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.example.i18n.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.theme.CinetorRed
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * PIN lock for 18+ content (parental control).
 * The PIN is stored only as a salted SHA-256 hash on the device.
 */
open class PinStore(private val prefsName: String) {
    private val PIN_LENGTH = 4
    val MAX_ATTEMPTS = 5
    val LOCKOUT_MS = 30_000L

    /** True once the PIN was entered in this app session; resets when the app restarts. */
    var sessionUnlocked by mutableStateOf(false)

    var hasPin by mutableStateOf(false)
        private set
    private var loaded = false

    val pinLength: Int get() = PIN_LENGTH

    fun load(context: Context) {
        if (loaded) return
        hasPin = prefs(context).getString("hash", null) != null
        loaded = true
    }

    private fun prefs(context: Context) = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)

    private fun hash(pin: String, salt: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest("$salt:$pin".toByteArray())
            .joinToString("") { "%02x".format(it) }

    fun setPin(context: Context, pin: String) {
        val saltBytes = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val salt = saltBytes.joinToString("") { "%02x".format(it) }
        prefs(context).edit()
            .putString("salt", salt)
            .putString("hash", hash(pin, salt))
            .putInt("fails", 0)
            .putLong("lockUntil", 0L)
            .apply()
        hasPin = true
    }

    fun removePin(context: Context) {
        prefs(context).edit().clear().apply()
        hasPin = false
        sessionUnlocked = false
    }

    fun lockedUntil(context: Context): Long = prefs(context).getLong("lockUntil", 0L)

    /** Returns true if the PIN is correct. Counts failures and locks out for 30s after 5 wrong tries. */
    open fun verify(context: Context, pin: String): Boolean {
        val p = prefs(context)
        if (System.currentTimeMillis() < p.getLong("lockUntil", 0L)) return false
        val salt = p.getString("salt", null) ?: return false
        val ok = hash(pin, salt) == p.getString("hash", null)
        if (ok) {
            p.edit().putInt("fails", 0).putLong("lockUntil", 0L).apply()
        } else {
            val fails = p.getInt("fails", 0) + 1
            val e = p.edit().putInt("fails", fails)
            if (fails >= MAX_ATTEMPTS) e.putInt("fails", 0).putLong("lockUntil", System.currentTimeMillis() + LOCKOUT_MS)
            e.apply()
        }
        return ok
    }
}

/** PIN that unlocks 18+ content. */
object AdultLock : PinStore("cinedor_adult_lock")

/** The parents' PIN of Kids: it opens the parents' page, and nobody leaves Kids without it. */
object KidsLock : PinStore("cinedor_kids_lock")

/** PIN that protects the admin Console. */
object AdminLock : PinStore("cinedor_admin_lock")

enum class PinMode { CREATE, VERIFY }

/**
 * Full PIN keypad dialog.
 * CREATE: asks for a new PIN twice. VERIFY: checks the saved PIN.
 */
@Composable
fun AdultPinDialog(
    mode: PinMode,
    title: String,
    onSuccess: () -> Unit,
    onDismiss: () -> Unit,
    store: PinStore = AdultLock,
    createHint: String = "Create a 4-digit PIN to lock 18+ content",
    /** Opening the 18+ Zone: the phone's fingerprint does too. Changing or removing the PIN always needs the PIN itself. */
    fingerprint: Boolean = false
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // "Forgot PIN?" was confirmed with the account's own Google sign-in: a new PIN is made.
    var renewing by remember { mutableStateOf(false) }
    @Suppress("NAME_SHADOWING") val mode = if (renewing) PinMode.CREATE else mode
    var asking by remember { mutableStateOf(false) }
    var entered by remember { mutableStateOf("") }
    var firstPin by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var lockedUntil by remember { mutableLongStateOf(store.lockedUntil(context)) }
    var nowTick by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val shake = remember { Animatable(0f) }
    var errorTick by remember { mutableIntStateOf(0) }

    LaunchedEffect(lockedUntil) {
        while (System.currentTimeMillis() < lockedUntil) {
            nowTick = System.currentTimeMillis()
            delay(500L)
        }
        nowTick = System.currentTimeMillis()
    }
    LaunchedEffect(errorTick) {
        if (errorTick > 0) {
            for (x in listOf(18f, -16f, 12f, -8f, 4f, 0f)) shake.animateTo(x, tween(45))
        }
    }

    val isLockedOut = nowTick < lockedUntil
    val subtitle = when {
        asking -> "Checking your Google account…"
        isLockedOut -> "Too many wrong tries. Try again in ${((lockedUntil - nowTick) / 1000) + 1}s"
        message != null -> message!!
        mode == PinMode.CREATE && firstPin == null -> if (renewing) "Create a new ${store.pinLength}-digit PIN" else createHint
        mode == PinMode.CREATE -> "Enter the same PIN again to confirm"
        else -> "Enter your PIN"
    }

    fun onComplete(pin: String) {
        if (mode == PinMode.CREATE) {
            if (firstPin == null) {
                firstPin = pin
                entered = ""
                message = null
            } else if (firstPin == pin) {
                store.setPin(context, pin)
                store.sessionUnlocked = true
                onSuccess()
            } else {
                firstPin = null
                entered = ""
                message = "PINs didn't match. Start again."
                errorTick++
            }
        } else {
            if (store.verify(context, pin)) {
                store.sessionUnlocked = true
                onSuccess()
            } else {
                entered = ""
                lockedUntil = store.lockedUntil(context)
                message = "Wrong PIN"
                errorTick++
            }
        }
    }

    fun press(d: String) {
        if (isLockedOut || asking || entered.length >= store.pinLength) return
        entered += d
        message = null
        if (entered.length == store.pinLength) {
            val pin = entered
            scope.launch {
                delay(120L)
                onComplete(pin)
            }
        }
    }

    fun forgot() {
        val me = Account.user
        if ((store !== AdultLock && store !== KidsLock) || me?.provider != "google" || !Account.config.googleReady) {
            message = "To reset it, clear the app's data in phone Settings"
            return
        }
        asking = true
        scope.launch {
            val g = GoogleSignIn.ask(context)
            val problem = g.problem ?: g.token?.let { Account.confirmGoogle(it) }
            asking = false
            when {
                problem != null -> message = problem
                g.token == null -> Unit // The picker was closed.
                fingerprint -> { entered = ""; message = null; lockedUntil = 0L; nowTick = System.currentTimeMillis(); renewing = true }
                else -> onSuccess()
            }
        }
    }

    val canTouch = remember { fingerprint && PhoneFingerprint.ready(context) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        SilkWindow {
        // What was on screen stays behind real blur where the phone can do that, else the app's own lights: no text shows through.
        val window = (androidx.compose.ui.platform.LocalView.current.parent as? DialogWindowProvider)?.window
        var blurred by remember { mutableStateOf(false) }
        LaunchedEffect(window) {
            if (window == null) return@LaunchedEffect
            window.setLayout(android.view.WindowManager.LayoutParams.MATCH_PARENT, android.view.WindowManager.LayoutParams.MATCH_PARENT)
            if (android.os.Build.VERSION.SDK_INT >= 31 && window.windowManager.isCrossWindowBlurEnabled) {
                window.addFlags(android.view.WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                window.attributes = window.attributes.apply { blurBehindRadius = 90 }
                blurred = true
            }
        }
        val back = com.example.ui.theme.ThemeState.current.background
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .then(if (blurred) Modifier.background(Brush.verticalGradient(listOf(back.copy(alpha = 0.72f), back.copy(alpha = 0.86f)))) else Modifier.glassBackground())
                .testTag("pin_page"),
            contentAlignment = Alignment.Center
        ) {
            // Round keys as big as the phone has room for.
            val key = ((maxHeight - 380.dp) / 4).coerceIn(54.dp, 78.dp)
            val gap = if (key < 70.dp) 12.dp else 18.dp
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .systemBarsPadding()
                    .padding(vertical = 20.dp)
                    .width(key * 3 + 76.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(Modifier.silk(SilkWay.HERO).size(64.dp).glassAccent(RoundedCornerShape(22.dp)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Lock, contentDescription = null, tint = Color.White, modifier = Modifier.size(30.dp))
                }
                Spacer(Modifier.height(16.dp))
                Text(title, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Medium, fontSize = 27.sp), color = TextPrimary, modifier = Modifier.silk())
                Spacer(Modifier.height(5.dp))
                // Room for two lines, so the keys never jump when a message comes.
                Box(Modifier.silk().heightIn(min = 40.dp), contentAlignment = Alignment.TopCenter) {
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp),
                        color = if (message != null || isLockedOut) CinetorRed else TextSecondary,
                        textAlign = TextAlign.Center
                    )
                }
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.silk().offset { IntOffset(shake.value.toInt(), 0) },
                    horizontalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    repeat(store.pinLength) { i ->
                        val filled = i < entered.length
                        Box(
                            Modifier
                                .size(15.dp)
                                .clip(CircleShape)
                                .background(if (filled) CinetorRed else Color.Transparent)
                                .border(1.6.dp, if (filled) CinetorRed else TextSecondary, CircleShape)
                        )
                    }
                }
                Spacer(Modifier.height(28.dp))
                listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "touch", "0", "<").chunked(3).forEachIndexed { n, row ->
                    if (n > 0) Spacer(Modifier.height(gap))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        row.forEach { k ->
                            val digit = k.length == 1 && k[0].isDigit()
                            val shown = k != "touch" || canTouch && mode == PinMode.VERIFY
                            Box(
                                modifier = Modifier
                                    .silk()
                                    .size(key)
                                    .then(if (digit) Modifier.glassBubble(CircleShape) else Modifier.clip(CircleShape))
                                    .clickable(enabled = shown && !asking && (k == "touch" || !isLockedOut)) {
                                        when (k) {
                                            "<" -> entered = entered.dropLast(1)
                                            "touch" -> PhoneFingerprint.ask(context, title) { store.sessionUnlocked = true; onSuccess() }
                                            else -> press(k)
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                when {
                                    digit -> Text(
                                        k,
                                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Normal, fontSize = 30.sp),
                                        color = if (isLockedOut) TextMuted else TextPrimary
                                    )
                                    k == "<" -> Icon(Icons.AutoMirrored.Rounded.Backspace, contentDescription = "Delete", tint = TextPrimary, modifier = Modifier.size(26.dp))
                                    shown -> Icon(Icons.Rounded.Fingerprint, contentDescription = "Use fingerprint", tint = TextPrimary, modifier = Modifier.size(32.dp))
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(24.dp))
                Row(Modifier.silk().fillMaxWidth(), horizontalArrangement = if (mode == PinMode.VERIFY) Arrangement.SpaceBetween else Arrangement.Center) {
                    if (mode == PinMode.VERIFY) TextButton(onClick = ::forgot, enabled = !asking) { Text("Forgot PIN?", color = TextSecondary, fontSize = 15.sp) }
                    TextButton(onClick = onDismiss) { Text("Cancel", color = TextSecondary, fontSize = 15.sp) }
                }
            }
        }
    }
    }
}

/** The phone's own fingerprint check. */
internal object PhoneFingerprint {
    /** Replaced in tests. */
    internal var available: (Context) -> Boolean = ::check
    internal var prompt: (Context, String, () -> Unit) -> Unit = ::show

    /** True when the phone has a fingerprint reader with a finger saved on it. */
    fun ready(context: Context): Boolean = runCatching { available(context) }.getOrDefault(false)
    fun ask(context: Context, title: String, onOk: () -> Unit) { runCatching { prompt(context, title, onOk) } }

    private fun check(context: Context): Boolean {
        if (android.os.Build.VERSION.SDK_INT < 29 || !context.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_FINGERPRINT)) return false
        val m = context.getSystemService(android.hardware.biometrics.BiometricManager::class.java) ?: return false
        val ok = if (android.os.Build.VERSION.SDK_INT >= 30) m.canAuthenticate(android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_STRONG)
            else @Suppress("DEPRECATION") m.canAuthenticate()
        return ok == android.hardware.biometrics.BiometricManager.BIOMETRIC_SUCCESS
    }

    private fun show(context: Context, title: String, onOk: () -> Unit) {
        if (android.os.Build.VERSION.SDK_INT < 29) return
        val main = context.mainExecutor
        val b = android.hardware.biometrics.BiometricPrompt.Builder(context).setTitle(title).setNegativeButton("Use PIN", main) { _, _ -> }
        if (android.os.Build.VERSION.SDK_INT >= 30) b.setAllowedAuthenticators(android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_STRONG)
        b.build().authenticate(android.os.CancellationSignal(), main, object : android.hardware.biometrics.BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: android.hardware.biometrics.BiometricPrompt.AuthenticationResult?) = onOk()
        })
    }
}

/**
 * Returns a safe-mode setter that asks for the PIN before 18+ content is shown.
 * Turning Family-Safe Mode back on (locking) never needs a PIN.
 */
@Composable
fun rememberGuardedSafeModeToggle(onUpdateSafeMode: (Boolean) -> Unit): (Boolean) -> Unit {
    var pending by remember { mutableStateOf<PinMode?>(null) }
    pending?.let { mode ->
        AdultPinDialog(
            mode = mode,
            title = if (mode == PinMode.CREATE) "Set 18+ PIN" else "18+ Zone",
            fingerprint = true,
            onSuccess = {
                pending = null
                onUpdateSafeMode(false)
            },
            onDismiss = { pending = null }
        )
    }
    return { safeModeOn ->
        if (safeModeOn) {
            AdultLock.sessionUnlocked = false
            onUpdateSafeMode(true)
        } else if (AdultLock.sessionUnlocked && AdultLock.hasPin) {
            onUpdateSafeMode(false)
        } else {
            pending = if (AdultLock.hasPin) PinMode.VERIFY else PinMode.CREATE
        }
    }
}
