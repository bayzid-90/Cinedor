package com.example.ui.card

import com.example.ui.components.SilkWay
import com.example.ui.components.silk
import android.content.Context
import android.content.Intent
import com.example.i18n.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.Canvas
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
import androidx.compose.material.icons.outlined.CardGiftcard
import androidx.compose.material.icons.outlined.ConfirmationNumber
import androidx.compose.material3.*
import com.example.i18n.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogWindowProvider
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.example.data.remote.PlansConfig
import com.example.data.remote.PremiumSystem
import com.example.ui.account.Account
import com.example.ui.account.Plans
import com.example.ui.account.SignInScreen
import com.example.ui.components.CinedorCloud
import com.example.ui.components.Plan
import com.example.ui.components.PremiumAccess
import com.example.ui.components.PremiumState
import com.example.ui.components.RemoteConsole
import com.example.ui.components.glassAccent
import com.example.ui.components.glassBubble
import com.example.ui.components.openCinedorLink
import com.example.ui.components.posterThumbUrl
import com.example.ui.theme.*
import kotlinx.coroutines.launch

internal fun priceOf(plan: Plan, p: PlansConfig): Int = when (plan) {
    Plan.FREE -> 0
    Plan.BASIC -> p.basic
    Plan.PRO -> p.pro
    Plan.PRO_MAX -> p.proMax
    Plan.LIFETIME -> p.lifetime
}

/** Near black with a breath of the theme colour. */
internal fun nightOf(accentDark: Color): Color = lerp(accentDark, Color(0xFF050509), 0.84f)

internal fun signInReady() = Account.config.googleReady || Account.config.emailReady

private fun toast(c: Context, text: String) = Toast.makeText(c, text, Toast.LENGTH_LONG).show()

/** The Premium page: a film inside a glass ball, one plan at a time. Always dark, since it lies on a film. */
@Composable
fun PremiumScreen(posters: List<String>, onBack: () -> Unit, bottom: Dp = 24.dp) {
    val context = LocalContext.current
    val sys = RemoteConsole.config?.premiumSystem ?: PremiumSystem()
    val cfg = RemoteConsole.config?.plans ?: PlansConfig()
    var signIn by rememberSaveable { mutableStateOf(false) }
    if (signIn) {
        if (Account.user != null || !signInReady()) signIn = false
        else { SignInScreen(posters, onClose = { signIn = false }); return }
    }
    BackHandler(onBack = onBack)
    WhiteClock()
    LaunchedEffect(Unit) { if (Account.user == null) CinedorCloud.refreshPremium(context, force = true) }
    LaunchedEffect(cfg.enabled) { if (cfg.enabled) CinedorCloud.syncReferral(context, sys.referralDays, force = true) }

    val mine = cardPlan()
    var pick by rememberSaveable { mutableStateOf(if (mine == Plan.FREE) Plan.PRO else mine) }
    var pay by rememberSaveable { mutableStateOf(false) }
    var code by rememberSaveable { mutableStateOf(false) }
    val shown = if (cfg.enabled) pick else mine
    val selling = cfg.enabled && mine != Plan.LIFETIME
    val films = remember(posters) { posters.filter { it.isNotBlank() }.distinct().take(4) }
    val film = if (films.isEmpty()) null else films[(shown.ordinal + films.size - 1) % films.size]
    val p = ThemeState.current
    val dark = nightOf(p.accentDark)

    Box(Modifier.fillMaxSize().background(dark).testTag("premium_page")) {
        // The film's own colours fill the page softly.
        Crossfade(film, label = "film") { f ->
            Box(Modifier.fillMaxWidth().height(520.dp)) {
                // Only a few dots of it are loaded, so it is just colour on phones that can't blur (before Android 12) too.
                if (f != null) AsyncImage(
                    remember(f) { ImageRequest.Builder(context).data(posterThumbUrl(f, 185)).size(12, 18).precision(Precision.EXACT).memoryCacheKey("glow:$f").build() }, null,
                    contentScale = ContentScale.Crop, alpha = 0.6f, filterQuality = FilterQuality.High, modifier = Modifier.fillMaxSize().blur(46.dp)
                )
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to dark.copy(alpha = 0.75f), 0.35f to dark.copy(alpha = 0.45f), 0.95f to dark)))
            }
        }
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(380.dp).background(Brush.verticalGradient(listOf(Color.Transparent, p.accent.copy(alpha = 0.20f)))))
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).systemBarsPadding().padding(bottom = bottom),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(Modifier.align(Alignment.Start).padding(start = 12.dp, top = 8.dp).size(46.dp).clip(CircleShape).clickable(onClick = onBack), contentAlignment = Alignment.Center) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = Color.White)
            }
            Crossfade(film to shown, Modifier.silk(SilkWay.HERO), label = "orb") { (f, plan) ->
                // With the buy button below, the ball is smaller: the last button stays clear of the menu.
                val d = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides if (selling) Density(d.density * 0.8f, d.fontScale) else d) { Orb(f, glowOf(plan, p.accent)) }
            }
            Text(shown.label, color = Color.White, style = TextStyle(fontFamily = OutfitFontFamily, fontWeight = FontWeight.Medium, fontSize = 44.sp, lineHeight = 52.sp), modifier = Modifier.testTag("plan_name"))
            val own = Plans.owned?.takeIf { it.active }
            Text(
                when {
                    !cfg.enabled && mine == Plan.FREE -> "Every quality is open right now"
                    shown == mine && mine == Plan.LIFETIME -> "Yours for good"
                    shown == mine && mine != Plan.FREE -> "Yours until ${day(own?.until ?: PremiumState.until)}"
                    shown == Plan.LIFETIME -> "৳${cfg.lifetime}, paid once"
                    else -> "৳${priceOf(shown, cfg)} a month"
                }, color = Color.White.copy(alpha = 0.86f), fontSize = 16.sp, modifier = Modifier.testTag("plan_price")
            )
            if (shown != Plan.FREE) Row(Modifier.silk().padding(horizontal = 18.dp).padding(top = if (selling) 16.dp else 22.dp).fillMaxWidth(), verticalAlignment = Alignment.Top) {
                Fact(if (shown.quality == 1440) "2K" else "4K", "where available"); Rule()
                Fact("${shown.downloads}", "downloads at once"); Rule()
                Fact("${shown.phones}", if (shown.phones == 1) "phone" else "phones")
            }
            if (shown != Plan.FREE) Text("No ads, and a Fan Card in its own colour", color = Color.White.copy(alpha = 0.70f), fontSize = 13.5.sp, modifier = Modifier.padding(top = 14.dp))

            // The plan is bought, but it counts on other phones.
            if (own != null && !Plans.isHere(context)) ElsewhereRow(own.plan)
            if (cfg.enabled && PremiumAccess.trialActive && mine == Plan.FREE)
                Text("Free days until ${day(PremiumAccess.trialUntil)}", color = Color(0xFFFFE2A0), fontSize = 13.5.sp, modifier = Modifier.padding(top = 10.dp))

            Spacer(Modifier.height(if (selling) 16.dp else 24.dp))
            if (cfg.enabled) {
                Row(
                    Modifier.silk().padding(horizontal = 18.dp).fillMaxWidth().height(50.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.28f))
                        .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape).padding(4.dp)
                ) {
                    Plan.paid.forEach { plan ->
                        val on = plan == pick
                        Box(
                            Modifier.weight(if (plan == Plan.BASIC || plan == Plan.PRO) 0.9f else 1.1f).fillMaxHeight().clip(CircleShape)
                                .then(if (on) Modifier.background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.34f), Color.White.copy(alpha = 0.16f)))).border(1.dp, Color.White.copy(alpha = 0.45f), CircleShape) else Modifier)
                                .clickable { pick = plan }.testTag("plan_${plan.wire}"), contentAlignment = Alignment.Center
                        ) { Text(plan.label, color = Color.White.copy(alpha = if (on) 1f else 0.78f), fontSize = 14.5.sp, fontWeight = FontWeight.Medium, maxLines = 1) }
                    }
                }
                if (selling) Box(
                    Modifier.silk().padding(start = 18.dp, end = 18.dp, top = 14.dp).fillMaxWidth().height(56.dp).glassAccent(CircleShape)
                        .clickable { if (Account.user == null && signInReady()) signIn = true else pay = true }.testTag("get_plan"),
                    contentAlignment = Alignment.Center
                ) { Text(if (pick == mine) "Add more days" else "Get ${pick.label}", color = OnAccent, style = TextStyle(fontFamily = OutfitFontFamily, fontWeight = FontWeight.Medium, fontSize = 18.sp)) }
            }
            val haveCode = { if (Account.user == null && signInReady()) signIn = true else code = true }
            Column(Modifier.silk().padding(horizontal = 18.dp).padding(top = 14.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Wide("Have a code?", Icons.Outlined.ConfirmationNumber, "have_code", haveCode)
                if (cfg.enabled) Wide("Invite a friend, both get ${sys.referralDays} days", Icons.Outlined.CardGiftcard, "invite") { invite(context, sys) }
            }
        }
    }
    if (pay) PaySheet(pick, cfg, sys, onCode = { pay = false; code = true }) { pay = false }
    if (code) CodeSheet(sys) { code = false }
}

/** These pages are dark in light themes too, so the clock and battery stay white; also inside a dialog. */
@Composable
internal fun WhiteClock() {
    val view = LocalView.current
    fun dark(on: Boolean) {
        val window = (view.parent as? DialogWindowProvider)?.window ?: (view.context as? android.app.Activity)?.window ?: return
        androidx.core.view.WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = on
    }
    SideEffect { if (!ThemeState.current.isDark) dark(false) }
    DisposableEffect(Unit) { onDispose { dark(!ThemeState.current.isDark) } }
}

/** A film in a ball of glass with a ring of the plan's metal around it. */
@Composable
private fun Orb(film: String?, metal: Color) {
    Box(Modifier.size(300.dp, 262.dp), contentAlignment = Alignment.TopCenter) {
        val ring = Brush.verticalGradient(listOf(lerp(metal, Color.White, 0.25f), metal, lerp(metal, Color.Black, 0.30f)), startY = 480f)
        // The far half of the ring lies behind the ball.
        @Composable fun Half(front: Boolean) = Canvas(Modifier.fillMaxSize()) {
            val h = size.height * 0.24f; val top = size.height * 0.66f; val pen = Stroke(6.dp.toPx(), cap = StrokeCap.Round)
            if (front) drawArc(ring, -8f, 196f, false, Offset(5.dp.toPx(), top), Size(size.width - 10.dp.toPx(), h), style = pen)
            else drawArc(metal.copy(alpha = 0.28f), 180f, 180f, false, Offset(5.dp.toPx(), top), Size(size.width - 10.dp.toPx(), h), style = Stroke(4.dp.toPx()))
        }
        Half(false)
        Box(
            Modifier.padding(top = 4.dp).size(240.dp).clip(CircleShape)
                .background(Brush.linearGradient(listOf(lerp(metal, Color.Black, 0.35f), lerp(metal, Color.Black, 0.85f))))
                .drawWithContent {
                    drawContent()
                    val r = size.minDimension / 2
                    // Darker towards the edge and the bottom, light falling on the top: a ball, not a disc.
                    drawCircle(Brush.radialGradient(0.62f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.62f), center = center.copy(y = center.y - r * 0.10f), radius = r * 1.08f))
                    drawOval(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.62f), Color.White.copy(alpha = 0f)), startY = r * 0.10f, endY = r * 0.74f), Offset(r * 0.36f, r * 0.10f), Size(r * 1.28f, r * 0.64f))
                    drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.34f), Color.Transparent), Offset(r * 1.45f, r * 1.62f), r * 0.34f), r * 0.34f, Offset(r * 1.45f, r * 1.62f))
                    drawCircle(Color.White.copy(alpha = 0.55f), r - 0.7.dp.toPx(), style = Stroke(1.4.dp.toPx()))
                }
        ) { if (film != null) AsyncImage(posterThumbUrl(film, 500), null, contentScale = ContentScale.Crop, alignment = BiasAlignment(0f, -0.45f), modifier = Modifier.fillMaxSize()) }
        Half(true)
    }
}

@Composable
private fun RowScope.Fact(big: String, small: String) = Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
    Text(big, color = Color.White, style = TextStyle(fontFamily = OutfitFontFamily, fontWeight = FontWeight.Medium, fontSize = 25.sp))
    // On a narrow phone or with big letters it goes on in a second line, never cut.
    Text(small, color = Color.White.copy(alpha = 0.72f), fontSize = 12.5.sp, lineHeight = 16.sp, maxLines = 2, textAlign = TextAlign.Center, style = androidx.compose.material3.LocalTextStyle.current.copy(lineBreak = androidx.compose.ui.text.style.LineBreak.Heading), modifier = Modifier.padding(horizontal = 4.dp))
}

@Composable
private fun Rule() = Box(Modifier.size(1.dp, 44.dp).background(Color.White.copy(alpha = 0.16f)))

/** Glass that can be tapped, like the row of plans above it. */
@Composable
private fun Modifier.tapGlass(shape: androidx.compose.ui.graphics.Shape, tag: String, onClick: () -> Unit) = clip(shape)
    .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.17f), Color.White.copy(alpha = 0.07f))))
    .border(1.dp, Color.White.copy(alpha = 0.24f), shape).clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick).testTag(tag)

@Composable
private fun Badge(icon: androidx.compose.ui.graphics.vector.ImageVector) = Box(Modifier.size(36.dp).glassAccent(CircleShape), contentAlignment = Alignment.Center) {
    Icon(icon, null, tint = OnAccent, modifier = Modifier.size(19.dp))
}

@Composable
private fun Wide(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector, tag: String, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 50.dp).tapGlass(CircleShape, tag, onClick).padding(start = 7.dp, end = 14.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically
) {
    Badge(icon)
    Text(text, color = Color.White, fontSize = 14.5.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f).padding(horizontal = 12.dp))
    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(22.dp))
}

@Composable
private fun ElsewhereRow(plan: Plan) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    Row(
        Modifier.padding(horizontal = 18.dp).padding(top = 16.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color.White.copy(alpha = 0.12f)).padding(start = 16.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(if (plan.phones == 1) "${plan.label} is on your other phone" else "${plan.label} is on ${plan.phones} other phones", color = Color.White, fontSize = 14.sp, modifier = Modifier.weight(1f))
        Box(Modifier.height(40.dp).glassAccent(CircleShape).clickable(enabled = !busy) {
            scope.launch { busy = true; val problem = Plans.useHere(context); busy = false; if (problem != null) toast(context, problem) }
        }.padding(horizontal = 16.dp).testTag("use_here"), contentAlignment = Alignment.Center) { Text("Use it here", color = OnAccent, fontSize = 14.sp, fontWeight = FontWeight.Medium) }
    }
}

private fun invite(c: Context, sys: PremiumSystem) {
    val text = "Watch movies and series on Cinedor.\nMy invite code: ${CinedorCloud.myReferralCode(c)}\nEnter it in Me, Go Premium, Have a code. We both get ${sys.referralDays} days of 4K free.\n${sys.shareUrl}"
    runCatching { c.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Invite a friend").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

// ---------------------------------------------------------------------------- paying

private fun copy(c: Context, what: String, text: String) {
    (c.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager)?.setPrimaryClip(android.content.ClipData.newPlainText(what, text))
    Toast.makeText(c, "$what copied", Toast.LENGTH_SHORT).show()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Sheet(onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) = ModalBottomSheet(
    onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = SolidCard, shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)
) { Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 28.dp).navigationBarsPadding(), content = content) }

@Composable
private fun Big(text: String) = Text(text, color = TextPrimary, style = TextStyle(fontFamily = OutfitFontFamily, fontWeight = FontWeight.Medium, fontSize = 25.sp, lineHeight = 31.sp))

@Composable
private fun CopyRow(name: String, value: String) = Row(
    Modifier.padding(top = 9.dp).fillMaxWidth().glassBubble(RoundedCornerShape(20.dp)).padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically
) {
    val c = LocalContext.current
    Column(Modifier.weight(1f)) { Text(name, color = TextSecondary, fontSize = 12.5.sp); Text(value, color = TextPrimary, fontSize = 17.5.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.6.sp) }
    Text("Copy", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.clip(CircleShape).border(1.dp, TextMuted.copy(alpha = 0.6f), CircleShape).clickable { copy(c, name, value) }.padding(horizontal = 16.dp, vertical = 9.dp))
}

@Composable
private fun PaySheet(plan: Plan, cfg: PlansConfig, sys: PremiumSystem, onCode: () -> Unit, onClose: () -> Unit) = Sheet(onClose) {
    val context = LocalContext.current
    var months by rememberSaveable { mutableIntStateOf(1) }
    var bkashQr by rememberSaveable { mutableStateOf(false) }
    val once = plan == Plan.LIFETIME
    val total = priceOf(plan, cfg) * (if (once) 1 else months)
    Big(if (once) "Lifetime for ৳$total" else "${plan.label}, ৳$total")
    Text(if (once) "Paid once. It works for as long as Cinedor does." else "Paid once for the time you choose. It never renews by itself.", color = TextSecondary, fontSize = 14.sp, modifier = Modifier.padding(top = 3.dp))
    if (!once) Row(Modifier.padding(top = 14.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        listOf(1, 3, 12).forEach { m ->
            Box(
                Modifier.weight(1f).height(46.dp).then(if (months == m) Modifier.glassAccent(CircleShape) else Modifier.glassBubble(CircleShape)).clickable { months = m }.testTag("months_$m"),
                contentAlignment = Alignment.Center
            ) { Text(if (m == 1) "1 month" else "$m months", color = if (months == m) OnAccent else TextPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Medium) }
        }
    }
    Text("1. Send ৳$total with Send Money", color = TextPrimary, fontSize = 15.5.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 20.dp))
    CopyRow("bKash", sys.bkash)
    CopyRow("Nagad", sys.nagad)
    Text(if (bkashQr) "Hide the bKash QR" else "Show the bKash QR", color = TextSecondary, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp).clip(CircleShape).clickable { bkashQr = !bkashQr }.padding(horizontal = 6.dp, vertical = 6.dp))
    if (bkashQr) Image(painterResource(com.example.R.drawable.bkash_qr), "bKash QR", contentScale = ContentScale.Fit, modifier = Modifier.align(Alignment.CenterHorizontally).fillMaxWidth(0.72f).clip(RoundedCornerShape(18.dp)).background(Color.White).padding(6.dp))
    if (sys.payInfo.isNotBlank()) Text(sys.payInfo, color = TextSecondary, fontSize = 13.5.sp, modifier = Modifier.padding(top = 4.dp))
    val id = Account.user?.id.orEmpty()
    Text(if (id.isNotBlank()) "2. Send us the payment screenshot and your card number" else "2. Send us the payment screenshot", color = TextPrimary, fontSize = 15.5.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 16.dp))
    if (id.isNotBlank()) CopyRow("Card number", id)
    if (sys.contactUrl.isNotBlank()) Box(
        Modifier.padding(top = 12.dp).fillMaxWidth().height(52.dp).glassAccent(CircleShape).clickable { openCinedorLink(context, sys.contactUrl) }, contentAlignment = Alignment.Center
    ) { Text("Send it now", color = OnAccent, fontSize = 16.sp, fontWeight = FontWeight.Medium) }
    Text("3. We send you a code. Enter it here.", color = TextPrimary, fontSize = 15.5.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 18.dp))
    Box(Modifier.padding(top = 10.dp).fillMaxWidth().height(52.dp).glassBubble(CircleShape).clickable(onClick = onCode).testTag("pay_to_code"), contentAlignment = Alignment.Center) {
        Text("I have my code", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun CodeSheet(sys: PremiumSystem, onClose: () -> Unit) = Sheet(onClose) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var typed by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    var sure by remember { mutableStateOf<String?>(null) }
    fun go(yes: Boolean) {
        if (busy) return
        scope.launch {
            busy = true; problem = null; sure = null
            val a: Plans.Answer = when {
                typed.trim().startsWith("REF-", ignoreCase = true) -> CinedorCloud.useReferral(context, typed, sys.referralDays).let { (ok, t) -> if (ok) Plans.Done(t) else Plans.Problem(t) }
                Account.user != null -> Plans.redeem(context, typed, yes)
                else -> CinedorCloud.redeem(context, typed).let { (ok, t) -> if (ok) Plans.Done(t) else Plans.Problem(t) }
            }
            busy = false
            when (a) {
                is Plans.Done -> { toast(context, a.text); onClose() }
                is Plans.Problem -> problem = a.text
                is Plans.Sure -> sure = a.text
            }
        }
    }
    Big("Enter your code")
    OutlinedTextField(
        typed, { typed = it.uppercase().take(24); problem = null; sure = null }, singleLine = true, placeholder = { Text("CINE-XXXX-XXXX", color = TextMuted) },
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false, imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { go(false) }),
        shape = RoundedCornerShape(18.dp), modifier = Modifier.padding(top = 14.dp).fillMaxWidth().testTag("code_field"),
        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = CinetorRed, unfocusedBorderColor = TextMuted.copy(alpha = 0.5f), focusedTextColor = TextPrimary, unfocusedTextColor = TextPrimary, cursorColor = CinetorRed)
    )
    (problem ?: sure)?.let { Text(it, color = if (problem != null) (if (IsDarkTheme) Color(0xFFFF8A90) else Color(0xFFC81E28)) else TextPrimary, fontSize = 14.sp, modifier = Modifier.padding(top = 10.dp).testTag("code_answer")) }
    Box(Modifier.padding(top = 14.dp).fillMaxWidth().height(54.dp).glassAccent(CircleShape).clickable(enabled = !busy) { go(sure != null) }.testTag("code_go"), contentAlignment = Alignment.Center) {
        if (busy) CircularProgressIndicator(color = OnAccent, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
        else Text(if (sure != null) "Yes, change my plan" else "Turn it on", color = OnAccent, fontSize = 16.sp, fontWeight = FontWeight.Medium)
    }
}
