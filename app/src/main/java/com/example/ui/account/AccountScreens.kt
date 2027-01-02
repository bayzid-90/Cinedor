package com.example.ui.account

import com.example.ui.components.SilkPages
import com.example.ui.components.SilkWay
import com.example.ui.components.silk
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import com.example.i18n.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import com.example.i18n.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.ui.components.glassBackground
import com.example.ui.components.glassBubble
import com.example.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Saved: Color get() = if (IsDarkTheme) Color(0xFF7FE0A0) else Color(0xFF15803D)
private val Danger: Color get() = if (IsDarkTheme) Color(0xFFFF7C82) else Color(0xFFC81E28)

private fun toast(c: Context, text: String) = Toast.makeText(c, text, Toast.LENGTH_LONG).show()

/** The user's picture in a circle: their own, the Google one, or the first letter of the name. */
@Composable
fun AccountAvatar(u: AccountUser, size: Dp, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    Box(
        modifier.size(size).clip(CircleShape).background(Brush.verticalGradient(listOf(AccentBright, CinetorRedDark))),
        contentAlignment = Alignment.Center
    ) {
        // Stays under the picture, so a slow or missing picture never leaves an empty circle.
        androidx.compose.material3.Text(
            u.name.trim().firstOrNull()?.uppercase() ?: "C", color = Color.White,
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold, fontSize = (size.value * 0.42f).sp)
        )
        val model: Any? = when (u.photo) {
            "custom" -> Account.photoFile(context, u).takeIf { it.exists() }
            "google" -> u.googlePhoto.ifBlank { null }
            else -> null
        }
        if (model != null) AsyncImage(model, contentDescription = "Profile photo", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().testTag("account_photo"))
    }
}

internal fun copyId(c: Context, id: String) {
    (c.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager)?.setPrimaryClip(ClipData.newPlainText("Cinedor ID", id))
    Toast.makeText(c, "ID copied", Toast.LENGTH_SHORT).show()
}

/** The member card: picture, name and the user's own number. */
@Composable
fun UserIdCard(u: AccountUser, onClick: (() -> Unit)?, onPhoto: (() -> Unit)? = null) {
    val context = LocalContext.current
    val shape = RoundedCornerShape(26.dp)
    val premium = com.example.ui.components.PremiumState.isActive
    Column(
        Modifier.silk(SilkWay.HERO).padding(horizontal = 16.dp).fillMaxWidth().clip(shape)
            .background(Brush.linearGradient(listOf(lerp(CinetorRed, Color.Black, 0.38f), lerp(CinetorRedDark, Color.Black, 0.80f))))
            .border(1.dp, Color.White.copy(alpha = 0.20f), shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(18.dp).testTag("user_id_card")
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(if (onPhoto != null) Modifier.clip(CircleShape).clickable(onClickLabel = "Change photo", onClick = onPhoto).testTag("change_photo") else Modifier) {
                AccountAvatar(u, 62.dp, Modifier.border(2.dp, Color.White.copy(alpha = 0.55f), CircleShape))
                if (onPhoto != null) Box(
                    Modifier.align(Alignment.BottomEnd).size(23.dp).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center
                ) { Icon(Icons.Rounded.PhotoCamera, null, tint = Color(0xFF1B1215), modifier = Modifier.size(14.dp)) }
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                androidx.compose.material3.Text(u.name, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold, fontSize = 23.sp))
                Text(u.email, color = Color.White.copy(alpha = 0.72f), fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (premium) Text(
                com.example.ui.components.PremiumState.plan.label, color = Color(0xFF2E1F06), fontWeight = FontWeight.SemiBold, fontSize = 12.sp,
                modifier = Modifier.clip(CircleShape).background(Color(0xFFF5C451)).padding(horizontal = 11.dp, vertical = 5.dp)
            )
        }
        Spacer(Modifier.height(18.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("User ID", color = Color.White.copy(alpha = 0.68f), fontSize = 12.sp)
                Text(u.id.ifBlank { "Coming soon" }, color = Color.White, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold, fontSize = 20.sp, letterSpacing = 1.sp))
            }
            if (u.id.isNotBlank()) Row(
                Modifier.clip(CircleShape).border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape).clickable { copyId(context, u.id) }.padding(horizontal = 13.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.ContentCopy, null, tint = Color.White, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(6.dp))
                Text("Copy", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun RowIcon(icon: ImageVector) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        Modifier.size(34.dp).clip(shape).background(Brush.linearGradient(listOf(CinetorRed.copy(alpha = 0.32f), CinetorRedSoft)))
            .border(1.dp, CinetorRed.copy(alpha = 0.28f), shape), contentAlignment = Alignment.Center
    ) { Icon(icon, null, tint = if (IsDarkTheme) lerp(CinetorRed, Color.White, 0.25f) else CinetorRed, modifier = Modifier.size(18.dp)) }
}

@Composable
private fun BigButton(
    text: String, onClick: () -> Unit, modifier: Modifier = Modifier, fill: Color? = null, ink: Color = Color.White,
    busy: Boolean = false, enabled: Boolean = true, icon: (@Composable () -> Unit)? = null
) {
    Row(
        modifier.fillMaxWidth().height(54.dp).clip(CircleShape)
            .then(if (fill != null) Modifier.background(fill) else Modifier.glassBubble(CircleShape))
            .clickable(enabled = enabled && !busy, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center
    ) {
        if (busy) CircularProgressIndicator(color = ink, strokeWidth = 2.dp, modifier = Modifier.size(22.dp)) else {
            if (icon != null) { icon(); Spacer(Modifier.width(11.dp)) }
            Text(text, color = ink, fontWeight = FontWeight.SemiBold, fontSize = 15.5.sp)
        }
    }
}

@Composable
private fun Back(onClick: () -> Unit, tint: Color = TextPrimary) {
    Box(
        Modifier.padding(start = 16.dp, top = 8.dp).size(42.dp).glassBubble(CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = tint, modifier = Modifier.size(21.dp)) }
}

// ---------------------------------------------------------------------------- signing in

/** Welcome, then email if they choose it. Google opens Google's own picker. */
@Composable
fun SignInScreen(posters: List<String>, onClose: () -> Unit, onGuest: () -> Unit = onClose, atStart: Boolean = false) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var withEmail by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    val google: () -> Unit = {
        scope.launch {
            busy = true; problem = null
            val r = GoogleSignIn.ask(context)
            problem = r.problem ?: r.token?.let { Account.signInWithGoogle(context, it) }
            busy = false
        }
    }
    BackHandler { if (withEmail && !busy) { withEmail = false; problem = null } else onClose() }
    if (withEmail) EmailScreen(busy, { busy = it }, problem, { problem = it }, google) {
        withEmail = false; problem = null
    }
    else Welcome(posters, busy, problem, google, { withEmail = true; problem = null }, onGuest, if (atStart) 22.dp else 96.dp)
}

@Composable
private fun Welcome(posters: List<String>, busy: Boolean, problem: String?, onGoogle: () -> Unit, onEmail: () -> Unit, onGuest: () -> Unit, bottom: Dp) {
    // Always dark: the page is a wall of posters.
    val base = lerp(CinetorRedDark, Color.Black, 0.86f)
    // Taps stay on this page: at the start of the app Home lies under it.
    Box(Modifier.fillMaxSize().background(base).pointerInput(Unit) { detectTapGestures { } }) {
        if (posters.isNotEmpty()) Row(
            Modifier.fillMaxWidth().fillMaxHeight(0.64f).graphicsLayer { rotationZ = -7f; scaleX = 1.24f; scaleY = 1.24f; translationY = -40f },
            horizontalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            val rows = 4
            repeat(4) { col ->
                Column(
                    Modifier.weight(1f).wrapContentHeight(Alignment.Top, unbounded = true).graphicsLayer { translationY = (if (col % 2 == 0) -46f else 18f) * density },
                    verticalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    repeat(rows) { r ->
                        AsyncImage(
                            posters[(col * rows + r) % posters.size], contentDescription = null, contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.06f))
                        )
                    }
                }
            }
        }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to base.copy(alpha = 0.40f), 0.18f to base.copy(alpha = 0.12f), 0.50f to base.copy(alpha = 0.88f), 0.62f to base)))
        Column(
            Modifier.align(Alignment.BottomCenter).silk().widthIn(max = 480.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp).padding(top = 60.dp).navigationBarsPadding().padding(bottom = bottom)
        ) {
            Image(painterResource(R.drawable.cinedor_logo), contentDescription = null, modifier = Modifier.height(46.dp))
            Spacer(Modifier.height(14.dp))
            Text("Your list,\non every phone.", color = Color.White, style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.SemiBold, fontSize = 35.sp, lineHeight = 39.sp))
            Spacer(Modifier.height(10.dp))
            Text("Sign in to keep My List and your watch progress safe, even if you change phones.", color = Color.White.copy(alpha = 0.78f), fontSize = 14.5.sp, lineHeight = 21.sp)
            if (problem != null) { Spacer(Modifier.height(12.dp)); Text(problem, color = Color(0xFFFF9DA2), fontSize = 13.5.sp, modifier = Modifier.testTag("sign_in_problem")) }
            Spacer(Modifier.height(20.dp))
            if (Account.config.googleReady) BigButton("Continue with Google", onGoogle, Modifier.testTag("google_button"), fill = Color.White, ink = Color(0xFF1B1215), busy = busy,
                icon = { Image(painterResource(R.drawable.ic_google_g), null, Modifier.size(20.dp)) })
            if (Account.config.emailReady) {
                Spacer(Modifier.height(11.dp))
                Row(
                    Modifier.fillMaxWidth().height(54.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.12f)).border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape)
                        .clickable(enabled = !busy, onClick = onEmail).testTag("email_button"),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center
                ) {
                    Icon(Icons.Rounded.MailOutline, null, tint = Color.White, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(11.dp))
                    Text("Continue with email", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 15.5.sp)
                }
            }
            Text(
                "Continue as Guest", color = Color.White.copy(alpha = 0.85f), fontWeight = FontWeight.SemiBold, fontSize = 14.5.sp, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp).clip(CircleShape).clickable(enabled = !busy, onClick = onGuest).padding(14.dp).testTag("guest")
            )
            Text("A guest's list stays on this phone only.", color = Color.White.copy(alpha = 0.60f), fontSize = 12.5.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun Field(value: String, onChange: (String) -> Unit, label: String, icon: ImageVector, tag: String, password: Boolean = false, type: KeyboardType = KeyboardType.Text, ime: ImeAction = ImeAction.Next, onDone: () -> Unit = {}) {
    var show by remember { mutableStateOf(false) }
    OutlinedTextField(
        value, onChange, label = { Text(label) }, singleLine = true, shape = RoundedCornerShape(19.dp),
        leadingIcon = { Icon(icon, null, tint = TextSecondary, modifier = Modifier.size(20.dp)) },
        trailingIcon = if (!password) null else ({
            IconButton({ show = !show }) { Icon(if (show) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, if (show) "Hide password" else "Show password", tint = TextSecondary, modifier = Modifier.size(20.dp)) }
        }),
        visualTransformation = if (password && !show) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = type, imeAction = ime, autoCorrectEnabled = false),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = CinetorRed, focusedLabelColor = CinetorRed, cursorColor = CinetorRed, unfocusedBorderColor = ObsidianBorder,
            unfocusedLabelColor = TextSecondary, focusedTextColor = TextPrimary, unfocusedTextColor = TextPrimary
        ),
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp).testTag(tag)
    )
}

@Composable
private fun EmailScreen(busy: Boolean, setBusy: (Boolean) -> Unit, problem: String?, setProblem: (String?) -> Unit, onGoogle: () -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var new by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    val canJoin = Account.config.signup
    fun looksRight() = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]{2,}$").matches(email.trim())
    val go: () -> Unit = {
        when {
            busy -> Unit
            !looksRight() -> setProblem("Check the email address")
            password.length < 6 -> setProblem(if (new) "Use at least 6 characters for the password" else "Enter your password")
            else -> scope.launch {
                setBusy(true); setProblem(null)
                setProblem(if (new) Account.signUp(context, name, email, password) else Account.signIn(context, email, password))
                setBusy(false)
            }
        }
    }
    Column(
        Modifier.fillMaxSize().glassBackground().statusBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(bottom = 110.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(Modifier.fillMaxWidth()) { Back(onBack) }
        Column(Modifier.widthIn(max = 480.dp).fillMaxWidth().padding(horizontal = 24.dp)) {
            Spacer(Modifier.height(20.dp))
            Image(painterResource(R.drawable.cinedor_logo), contentDescription = null, modifier = Modifier.height(44.dp))
            Spacer(Modifier.height(14.dp))
            Text(if (new) "Make your account" else "Welcome back", color = TextPrimary, style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.SemiBold, fontSize = 29.sp))
            Text(if (new) "It takes one minute." else "Sign in to pick up where you stopped.", color = TextSecondary, fontSize = 14.5.sp, modifier = Modifier.padding(top = 5.dp))
            if (canJoin) {
                Spacer(Modifier.height(18.dp))
                Row(Modifier.fillMaxWidth().glassBubble(CircleShape).padding(4.dp)) {
                    listOf(false to "Sign in", true to "New account").forEach { (v, label) ->
                        val on = new == v
                        Text(
                            label, color = if (on) Color.White else TextSecondary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, textAlign = TextAlign.Center,
                            modifier = Modifier.weight(1f).clip(CircleShape).background(if (on) CinetorRed else Color.Transparent)
                                .clickable(enabled = !busy) { new = v; setProblem(null) }.padding(vertical = 11.dp).testTag(if (v) "tab_new" else "tab_in")
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            if (new) Field(name, { name = it.take(24) }, "Your name", Icons.Rounded.Person, "field_name")
            Field(email, { email = it.take(120); setProblem(null) }, "Email", Icons.Rounded.MailOutline, "field_email", type = KeyboardType.Email)
            Field(password, { password = it.take(100); setProblem(null) }, "Password", Icons.Rounded.Lock, "field_password", password = true, type = KeyboardType.Password, ime = ImeAction.Done, onDone = go)
            if (!new) Text(
                "Forgot password?", color = if (IsDarkTheme) lerp(CinetorRed, Color.White, 0.35f) else CinetorRed, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp,
                modifier = Modifier.align(Alignment.End).padding(top = 6.dp).clip(CircleShape).clickable(enabled = !busy) {
                    if (!looksRight()) setProblem("Write your email above first") else scope.launch {
                        setBusy(true)
                        val p = Account.sendPasswordLink(email)
                        setProblem(p); setBusy(false)
                        if (p == null) toast(context, "If this email has an account, a link is on its way. Check Spam too.")
                    }
                }.padding(8.dp).testTag("forgot")
            )
            if (problem != null) Text(problem, color = Danger, fontSize = 13.5.sp, modifier = Modifier.padding(top = 10.dp).testTag("sign_in_problem"))
            Spacer(Modifier.height(14.dp))
            BigButton(if (new) "Make account" else "Sign in", go, Modifier.testTag("submit"), fill = CinetorRed, busy = busy)
            if (Account.config.googleReady) {
                Row(Modifier.padding(vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    HorizontalDivider(Modifier.weight(1f), color = ObsidianBorder); Text("or", color = TextMuted, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 12.dp)); HorizontalDivider(Modifier.weight(1f), color = ObsidianBorder)
                }
                BigButton("Continue with Google", onGoogle, ink = TextPrimary, enabled = !busy, icon = { Image(painterResource(R.drawable.ic_google_g), null, Modifier.size(20.dp)) })
            }
        }
    }
}

// ---------------------------------------------------------------------------- the account

@Composable
private fun Line(icon: ImageVector, title: String, sub: String, danger: Boolean = false, tag: String = "", end: (@Composable () -> Unit)? = null, onClick: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(horizontal = 14.dp, vertical = 7.dp).testTag(tag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RowIcon(icon)
        Spacer(Modifier.width(13.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = if (danger) Danger else TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.5.sp, lineHeight = 19.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(sub, color = TextSecondary, fontSize = 12.sp, lineHeight = 15.sp)
        }
        if (end != null) end() else if (onClick != null && !danger) Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = TextMuted)
    }
}

@Composable
private fun Card(content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.silk().padding(horizontal = 16.dp).fillMaxWidth().glassBubble(RoundedCornerShape(20.dp)).padding(vertical = 3.dp), content = content)

@Composable
private fun Split() = HorizontalDivider(color = ObsidianBorder.copy(alpha = 0.7f), modifier = Modifier.padding(start = 61.dp, end = 16.dp))

@Composable
private fun Label(text: String, end: String = "") = Row(Modifier.silk().fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(text, color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, modifier = Modifier.weight(1f)); Text(end, color = TextSecondary, fontSize = 13.sp)
}

@Composable
private fun SmallButton(text: String, tag: String, onClick: () -> Unit) = Text(
    text, color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, lineHeight = 17.sp, maxLines = 1, softWrap = false,
    modifier = Modifier.clip(CircleShape).border(1.dp, TextMuted.copy(alpha = 0.6f), CircleShape).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 7.dp).testTag(tag)
)

private fun seen(t: Long): String {
    val days = (System.currentTimeMillis() - t) / 86_400_000L
    return when { t <= 0 -> "Signed in"; days < 1 -> "Used today"; days == 1L -> "Used yesterday"; else -> "Used $days days ago" }
}

/** Me › Account, drawn inside the scrolling Me page. */
@Composable
fun AccountPage(onSignedOut: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val u = Account.user
    LaunchedEffect(u == null) { if (u == null) onSignedOut() }
    if (u == null) return
    var busy by remember { mutableStateOf(false) }
    var ask by rememberSaveable { mutableStateOf("") }
    var photoMenu by remember { mutableStateOf(false) }
    fun run(done: String? = null, job: suspend () -> String?) {
        if (busy) return
        scope.launch {
            busy = true
            val problem = job()
            busy = false
            (problem ?: done)?.let { toast(context, it) }
        }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri != null) run("Photo saved") {
            val pic = withContext(Dispatchers.IO) { loadPicture(context, uri) }
            if (pic == null) "This picture can't be opened" else Account.setPhoto(context, pic)
        }
    }

    Account.phonesFull?.let { full ->
        // Signed in, but the account has no room for this phone yet.
        Column(Modifier.fillMaxWidth().padding(bottom = 30.dp)) {
            Column(Modifier.padding(horizontal = 20.dp)) {
                Text("Choose a phone to sign out", color = TextPrimary, style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold, fontSize = 23.sp))
                Text("This account can be on ${Account.maxPhones()} ${if (Account.maxPhones() == 1) "phone" else "phones"} at a time.", color = TextSecondary, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp, bottom = 16.dp))
            }
            Card {
                full.forEachIndexed { i, ph ->
                    if (i > 0) Split()
                    Line(Icons.Rounded.PhoneAndroid, ph.name, seen(ph.seenAt), end = { SmallButton("Sign out", "replace_$i") { run { Account.replacePhone(context, ph.key) } } })
                }
            }
            Spacer(Modifier.height(16.dp))
            Box(Modifier.padding(horizontal = 16.dp)) { BigButton("Not now", { run { Account.signOut(context, false) } }, ink = TextPrimary, busy = busy) }
        }
        return
    }

    Column(Modifier.fillMaxWidth()) {
        UserIdCard(u, onClick = null, onPhoto = { photoMenu = true })
        Spacer(Modifier.height(10.dp))
        val good = Account.save == Account.Save.SAVED
        Row(
            Modifier.silk().padding(horizontal = 16.dp).fillMaxWidth().glassBubble(RoundedCornerShape(20.dp)).padding(start = 20.dp, end = 12.dp, top = 8.dp, bottom = 8.dp).testTag("save_state"),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (Account.save == Account.Save.SAVING) CircularProgressIndicator(Modifier.size(20.dp), color = TextSecondary, strokeWidth = 2.dp)
            else Icon(if (good) Icons.Rounded.CloudDone else Icons.Rounded.CloudOff, null, tint = if (good) Saved else TextSecondary, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(19.dp))
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text(if (good) "Everything is saved" else if (Account.save == Account.Save.SAVING) "Saving" else "Waiting to save", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.5.sp, lineHeight = 19.sp)
                Text(Account.savedText(), color = TextSecondary, fontSize = 12.sp, lineHeight = 15.sp)
            }
            if (Account.save != Account.Save.SAVING) SmallButton("Save now", "save_now") { run { Account.sync(context); null } }
        }
        Label("Your phones", "${u.phones.size} of ${maxOf(Account.maxPhones(), u.phones.size)}")
        val here = remember { Account.phoneKey(context) }
        Card {
            if (u.phones.isEmpty()) Line(Icons.Rounded.PhoneAndroid, "This phone", "Shows here after the first save")
            u.phones.sortedByDescending { it.key == here }.forEachIndexed { i, ph ->
                if (i > 0) Split()
                if (ph.key == here) Line(Icons.Rounded.PhoneAndroid, ph.name, "This phone", end = { Text("Active now", color = Saved, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp) })
                else Line(Icons.Rounded.PhoneAndroid, ph.name, seen(ph.seenAt), end = { SmallButton("Sign out", "phone_out_$i") { run("${ph.name} is signed out") { Account.signOutPhone(context, ph.key) } } })
            }
        }
        Label("Account")
        Card {
            Line(Icons.Rounded.Edit, "Name", u.name, tag = "edit_name") { ask = "name" }
            Split()
            if (u.provider == "email") {
                Line(Icons.Rounded.Lock, "Change password", "We send a link to your email") {
                    run("The link is on its way to ${u.email}. Check Spam too.") { Account.sendPasswordLink(u.email) }
                }
                Split()
            }
            Line(Icons.AutoMirrored.Rounded.Logout, "Sign out", "My List stays in your account", tag = "sign_out") { ask = "out" }
            Split()
            Line(Icons.Rounded.DeleteOutline, "Delete account", "Removes your account and what it saved", danger = true, tag = "delete_account") { ask = "delete" }
        }
        Text("18+ titles are never saved to the account. They stay on this phone.", color = TextMuted, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(start = 22.dp, end = 22.dp, top = 9.dp, bottom = 6.dp))
    }

    if (photoMenu) PhotoMenu(u, { photoMenu = false }, {
        photoMenu = false; pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }) { which -> photoMenu = false; run("Photo changed") { Account.usePhoto(context, which) } }

    when (ask) {
        "name" -> {
            var name by remember { mutableStateOf(u.name) }
            Ask("Your name", null, "Save", { ask = "" }, { ask = ""; run("Name saved") { Account.rename(context, name) } }) {
                Field(name, { name = it.take(24) }, "Name", Icons.Rounded.Person, "new_name", ime = ImeAction.Done)
            }
        }
        "out" -> {
            var clear by remember { mutableStateOf(false) }
            Ask("Sign out of this phone?", "Your list and progress stay in your account.", "Sign out", { ask = "" }, { ask = ""; run { Account.signOut(context, clear) } }) {
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { clear = !clear }.padding(vertical = 6.dp).testTag("clear_phone"), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(clear, { clear = it }, colors = CheckboxDefaults.colors(checkedColor = CinetorRed))
                    Text("Also remove My List and history from this phone", color = TextPrimary, fontSize = 14.sp)
                }
            }
        }
        "delete" -> {
            var password by remember { mutableStateOf("") }
            Ask(
                "Delete your account?",
                "Your user ID, saved list and progress will be gone for good. What is on this phone stays." +
                    (Plans.owned?.takeIf { it.active }?.let { " Your ${it.plan.label} plan ends too, and its code can't be used again." } ?: "") + if (u.provider == "google") " Google will ask you to confirm." else "",
                "Delete", { ask = "" }, {
                    if (u.provider == "email" && password.isBlank()) toast(context, "Enter your password") else {
                        ask = ""
                        run("Your account is deleted") {
                            if (u.provider == "google") {
                                val g = GoogleSignIn.ask(context)
                                if (g.token == null) g.problem ?: "Not deleted" else Account.delete(context, null, g.token)
                            } else Account.delete(context, password, null)
                        }
                    }
                }
            ) { if (u.provider == "email") Field(password, { password = it }, "Password", Icons.Rounded.Lock, "delete_password", password = true, type = KeyboardType.Password, ime = ImeAction.Done) }
        }
    }
}

@Composable
private fun Ask(title: String, body: String?, yes: String, onNo: () -> Unit, onYes: () -> Unit, extra: @Composable () -> Unit) = AlertDialog(
    onDismissRequest = onNo, title = { Text(title, color = TextPrimary) },
    text = { Column { if (body != null) Text(body, color = TextSecondary, fontSize = 14.sp); extra() } },
    confirmButton = { TextButton(onYes, Modifier.testTag("ask_yes")) { Text(yes, color = CinetorRed, fontWeight = FontWeight.Bold) } },
    dismissButton = { TextButton(onNo) { Text("Cancel", color = TextSecondary) } }, containerColor = SolidCard
)

@Composable
private fun PhotoMenu(u: AccountUser, onClose: () -> Unit, onPick: () -> Unit, onUse: (String) -> Unit) = AlertDialog(
    onDismissRequest = onClose, containerColor = SolidCard, confirmButton = { TextButton(onClose) { Text("Close", color = TextSecondary) } },
    title = { Text("Profile photo", color = TextPrimary) },
    text = {
        Column {
            @Composable fun Choice(icon: ImageVector, text: String, tag: String, go: () -> Unit) = Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick = go).padding(vertical = 13.dp, horizontal = 4.dp).testTag(tag), verticalAlignment = Alignment.CenterVertically
            ) { Icon(icon, null, tint = CinetorRed, modifier = Modifier.size(22.dp)); Spacer(Modifier.width(14.dp)); Text(text, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
            Choice(Icons.Rounded.PhotoLibrary, "Choose from gallery", "photo_pick", onPick)
            if (u.googlePhoto.isNotBlank() && u.photo != "google") Choice(Icons.Rounded.AccountCircle, "Use my Google photo", "photo_google") { onUse("google") }
            if (u.photo != "none") Choice(Icons.Rounded.DeleteOutline, "Remove photo", "photo_none") { onUse("none") }
        }
    }
)

/** Opens a gallery picture small enough for the memory, the right way up. */
private fun loadPicture(c: Context, uri: Uri): android.graphics.Bitmap? = runCatching {
    val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    c.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, size) }
    var step = 1
    while (minOf(size.outWidth, size.outHeight) / (step * 2) >= 512) step *= 2
    val pic = c.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = step }) } ?: return null
    val turn = c.contentResolver.openInputStream(uri)?.use {
        when (android.media.ExifInterface(it).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1)) { 3 -> 180f; 6 -> 90f; 8 -> 270f; else -> 0f }
    } ?: 0f
    if (turn == 0f) pic else android.graphics.Bitmap.createBitmap(pic, 0, 0, pic.width, pic.height, android.graphics.Matrix().apply { postRotate(turn) }, true)
}.getOrNull()
