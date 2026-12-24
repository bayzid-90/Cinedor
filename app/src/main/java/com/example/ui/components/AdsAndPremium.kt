package com.example.ui.components

import android.content.Context
import com.example.data.remote.AdItem
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.ui.theme.CinetorRed
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

/** Premium = no ads. Status comes from a code redeemed in the app (made in the admin app). */
object PremiumState {
    var until by mutableLongStateOf(0L)
    val isActive: Boolean get() = until > System.currentTimeMillis()
    fun load(context: Context) {
        until = CinedorCloud.cachedPremiumUntil(context)
        PremiumAccess.trialUntil = CinedorCloud.trialUntil(context)
    }
}

/**
 * Quality lock (switched on in the Admin panel › Premium plans). Free users watch up to 720p;
 * Premium or free days from inviting a friend unlock 1080p / 2K / 4K. Switch off = all open.
 */
object PremiumAccess {
    var trialUntil by mutableLongStateOf(0L)
    private val cfg get() = RemoteConsole.config?.premiumSystem
    val systemOn: Boolean get() = cfg?.enabled == true
    val trialActive: Boolean get() = trialUntil > System.currentTimeMillis()
    val unlocked: Boolean get() = !systemOn || PremiumState.isActive || trialActive
    val freeMax: Int get() = cfg?.freeMaxQuality ?: 720
    val maxQuality: Int get() = if (unlocked) Int.MAX_VALUE else freeMax

    /** True when this resolution (p) is above what the user may watch. Unknown (0) is never locked. */
    fun isLocked(valueP: Int): Boolean = valueP > maxQuality
    fun isLocked(option: com.example.data.model.StreamOption): Boolean = isLocked(QualityLadder.valueOf(option))

    /** First stream to play: the best one the user may watch (free users: up to 720p). */
    fun preferred(all: List<com.example.data.model.StreamOption>): com.example.data.model.StreamOption? {
        // The admin's order for this title (Admin app › Quality) comes first.
        val plan = com.example.data.remote.QualityPlan
        all.filter { it.playRank != null && !it.playOff && plan.watch(it) != com.example.data.remote.QualityPlan.Watch.NO && !isLocked(it) }
            .minByOrNull { it.playRank!! }?.let { return it }
        // The film's own sound always plays first; dubs are picked from the Audio menu.
        val list = AudioLangs.originalFirst(plan.toWatch(all)) { downloadLangOf(it) }
        if (list.isEmpty() || unlocked) return list.firstOrNull()
        val allowed = list.filter { val v = QualityLadder.valueOf(it); v in 1..maxQuality }
        if (allowed.isNotEmpty()) {
            return allowed.maxByOrNull { QualityLadder.valueOf(it) }
        }
        // Nothing at or below the limit exists: play the lowest one so the video still works.
        return list.filter { QualityLadder.valueOf(it) > 0 }.minByOrNull { QualityLadder.valueOf(it) } ?: list.first()
    }

    /** Opens the Premium page (used when a locked quality is tapped). */
    fun ask(context: Context) {
        Toast.makeText(context, "Full HD / 4K is for Premium — or invite a friend for free days", Toast.LENGTH_SHORT).show()
        PremiumCta.open = true
    }
}

/** Opens an ad / popup link: cinedor://item links open a title, others open the browser. */
fun openCinedorLink(context: Context, link: String) {
    if (link.isBlank()) return
    if (link.startsWith("cinedor://")) {
        PushLink.pending = link
        return
    }
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

/** Banner ad on Home (rotates every 8 s when there are several). Hidden for Premium users. */
@Composable
fun AdBanner(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val ads = RemoteConsole.config?.ads?.banners.orEmpty()
    if (ads.isEmpty() || PremiumState.isActive) return
    var index by remember(ads) { mutableIntStateOf((ads.indices).random()) }
    LaunchedEffect(ads) {
        while (ads.size > 1) { delay(8000); index = (index + 1) % ads.size }
    }
    val ad = ads[index.coerceIn(0, ads.size - 1)]
    Box(
        modifier
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .fillMaxWidth()
            .aspectRatio(3.2f)
            .glassBubble(RoundedCornerShape(18.dp))
            .clickable { openCinedorLink(context, ad.link) }
    ) {
        AsyncImage(model = ad.image, contentDescription = ad.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        Text(
            "Ad",
            color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(8.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(Color.Black.copy(alpha = 0.55f))
                .padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

/** Full-screen ad shown before a video, at most once every few minutes. Hidden for Premium users. */
object FullscreenAds {
    private var lastShownAt = 0L
    var showing by mutableStateOf<AdItem?>(null)

    /** Call when a title is opened. */
    fun maybeShow() {
        val cfg = RemoteConsole.config?.ads ?: return
        val list = cfg.fullscreens
        if (list.isEmpty() || PremiumState.isActive) return
        val now = System.currentTimeMillis()
        if (now - lastShownAt < cfg.fullscreenEveryMinutes.coerceAtLeast(1) * 60_000L) return
        lastShownAt = now
        showing = list.random()
    }
}

@Composable
fun FullscreenAdHost() {
    val context = LocalContext.current
    val ad = FullscreenAds.showing ?: return
    val skipAfter = RemoteConsole.config?.ads?.skipAfterSeconds ?: 5
    var left by remember(ad) { mutableIntStateOf(skipAfter.coerceIn(0, 30)) }
    LaunchedEffect(ad) { while (left > 0) { delay(1000); left-- } }
    Dialog(
        onDismissRequest = { if (left <= 0) FullscreenAds.showing = null },
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)
    ) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            AsyncImage(
                model = ad.image,
                contentDescription = ad.title,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().clickable { openCinedorLink(context, ad.link); FullscreenAds.showing = null }
            )
            Row(
                Modifier.statusBarsPadding().padding(14.dp).align(Alignment.TopEnd),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Ad",
                    color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(Color.White.copy(alpha = 0.2f)).padding(horizontal = 8.dp, vertical = 3.dp)
                )
                Spacer(Modifier.width(8.dp))
                Box(
                    Modifier
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.6f))
                        .border(1.dp, Color.White.copy(alpha = 0.4f), CircleShape)
                        .clickable(enabled = left <= 0) { FullscreenAds.showing = null }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (left > 0) Text("Skip in $left", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    else Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Skip", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.width(4.dp))
                        Icon(Icons.Rounded.Close, contentDescription = "Close ad", tint = Color.White, modifier = Modifier.size(16.dp))
                    }
                }
            }
            if (PremiumCta.visible) {
                Text(
                    "Remove ads with Premium",
                    color = Color(0xFFF5C451), fontSize = 13.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(28.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.6f))
                        .border(1.dp, Color(0xFFF5C451).copy(alpha = 0.6f), CircleShape)
                        .clickable { FullscreenAds.showing = null; PremiumCta.open = true }
                        .padding(horizontal = 16.dp, vertical = 9.dp)
                )
            }
        }
    }
}

/** Lets an ad open the Premium page in Me. */
object PremiumCta {
    val visible: Boolean get() = true
    var open by mutableStateOf(false)
}

/** Me › Premium: status, plans, payment, invite a friend and code redeem. */
@Composable
fun PremiumPage() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var code by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { CinedorCloud.refreshPremium(context, force = true) }
    val gold = Color(0xFFF5C451)
    val goldBrush = Brush.horizontalGradient(listOf(Color(0xFFFFE39A), gold, Color(0xFFC8901A)))
    val cardBg = Color(0xFF17151D)
    val line = Color.White.copy(alpha = 0.10f)
    val premium = RemoteConsole.config?.premium
    val active = PremiumState.isActive
    val sys = RemoteConsole.config?.premiumSystem ?: com.example.data.remote.PremiumSystem()
    LaunchedEffect(sys.enabled) { if (sys.enabled) CinedorCloud.syncReferral(context, sys.referralDays, force = true) }
    val dateFmt = remember { DateFormat.getDateInstance(DateFormat.MEDIUM) }
    val trial = sys.enabled && PremiumAccess.trialActive

    @Composable
    fun Title(text: String, sub: String? = null) {
        Column(Modifier.padding(horizontal = 20.dp)) {
            Text(text, color = TextPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
            if (sub != null) Text(sub, color = TextSecondary, fontSize = 12.5.sp)
        }
        Spacer(Modifier.height(10.dp))
    }

    Column(Modifier.fillMaxWidth().padding(bottom = 120.dp)) {
        // ---------------------------------------------------------------- hero
        Box(
            Modifier
                .padding(horizontal = 16.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(Brush.linearGradient(listOf(Color(0xFF3A2605), Color(0xFF181006), Color(0xFF0E0A06))))
                .border(1.dp, Brush.linearGradient(listOf(gold.copy(alpha = 0.8f), gold.copy(alpha = 0.1f), gold.copy(alpha = 0.5f))), RoundedCornerShape(28.dp))
        ) {
            Box(
                Modifier.size(220.dp).align(Alignment.TopEnd)
                    .background(Brush.radialGradient(listOf(gold.copy(alpha = 0.28f), Color.Transparent)))
            )
            Column(Modifier.padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(58.dp).clip(CircleShape).background(Brush.linearGradient(listOf(Color(0xFFFFE39A), gold, Color(0xFFC8901A)))),
                        contentAlignment = Alignment.Center
                    ) { Icon(Icons.Rounded.WorkspacePremium, contentDescription = null, tint = Color(0xFF3A2500), modifier = Modifier.size(34.dp)) }
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text("CINEDOR PREMIUM", color = gold, fontWeight = FontWeight.Black, fontSize = 19.sp, letterSpacing = 1.2.sp)
                        Text(
                            if (sys.enabled) "Full HD · 2K · 4K · No ads" else "No ads · support Cinedor",
                            color = Color.White.copy(alpha = 0.75f), fontSize = 13.sp
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                val statusText = when {
                    active -> "✓ Premium active until " + dateFmt.format(Date(PremiumState.until))
                    trial -> "🎁 Free unlock until " + dateFmt.format(Date(PremiumAccess.trialUntil))
                    sys.enabled -> "You are on the Free plan · up to ${sys.freeMaxQuality}p"
                    else -> "Free plan"
                }
                Text(
                    statusText,
                    color = if (active || trial) Color(0xFF6EE7B7) else Color.White.copy(alpha = 0.85f),
                    fontWeight = FontWeight.Bold, fontSize = 13.sp,
                    modifier = Modifier.clip(RoundedCornerShape(50))
                        .background(if (active || trial) Color(0xFF10B981).copy(alpha = 0.16f) else Color.White.copy(alpha = 0.10f))
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                )
                val perks = premium?.perks?.ifEmpty { null }
                    ?: (if (sys.enabled) listOf("1080p, 2K & 4K quality", "No ads anywhere", "Faster downloads", "Support new features")
                        else listOf("No ads anywhere", "Faster downloads", "Support new features"))
                Spacer(Modifier.height(12.dp))
                perks.forEach { perk ->
                    Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = gold, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(9.dp))
                        Text(perk, color = Color.White, fontSize = 14.sp)
                    }
                }
            }
        }

        if (sys.enabled) {
            // ------------------------------------------------------------ free vs premium
            Spacer(Modifier.height(18.dp))
            Column(
                Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(22.dp))
                    .background(cardBg).border(1.dp, line, RoundedCornerShape(22.dp)).padding(vertical = 6.dp)
            ) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.weight(1f))
                    Text("FREE", color = TextMuted, fontWeight = FontWeight.Black, fontSize = 11.sp, modifier = Modifier.width(76.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    Text("PREMIUM", color = gold, fontWeight = FontWeight.Black, fontSize = 11.sp, modifier = Modifier.width(84.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
                listOf(
                    Triple("Video quality", "${sys.freeMaxQuality}p", "Up to 4K"),
                    Triple("Ads", "Some", "None"),
                    Triple("Downloads", "Normal", "Faster"),
                    Triple("Support new features", "—", "✓")
                ).forEach { (what, free, prem) ->
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 9.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(what, color = Color.White, fontSize = 13.5.sp, modifier = Modifier.weight(1f))
                        Text(free, color = TextSecondary, fontSize = 13.sp, modifier = Modifier.width(76.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        Text(prem, color = gold, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.width(84.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    }
                }
            }

            if (!active) {
                // -------------------------------------------------------- plans
                Spacer(Modifier.height(22.dp))
                Title("Choose your plan", "Pay once, no auto-renew")
                var plan by remember { mutableIntStateOf(1) }
                fun num(t: String) = t.filter { it.isDigit() }.toIntOrNull() ?: 0
                val p1 = num(sys.price1m).coerceAtLeast(1)
                data class Plan(val name: String, val price: String, val days: Int, val tag: String?, val perDay: String, val save: Int)
                val plans = listOf(
                    Plan("1 month", sys.price1m, 30, null, "৳%.1f/day".format(num(sys.price1m) / 30.0), 0),
                    Plan("3 months", sys.price3m, 90, "POPULAR", "৳%.1f/day".format(num(sys.price3m) / 90.0), (100 - num(sys.price3m) * 100 / (p1 * 3)).coerceAtLeast(0)),
                    Plan("1 year", sys.price12m, 365, "BEST VALUE", "৳%.1f/day".format(num(sys.price12m) / 365.0), (100 - num(sys.price12m) * 100 / (p1 * 12)).coerceAtLeast(0))
                )
                Row(
                    Modifier.padding(horizontal = 16.dp).fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Max),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    plans.forEachIndexed { i, pl ->
                        val sel = plan == i
                        Box(Modifier.weight(1f).fillMaxHeight()) {
                            Column(
                                Modifier
                                    .fillMaxSize()
                                    .padding(top = 9.dp)
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(if (sel) Brush.linearGradient(listOf(Color(0xFF45300A), Color(0xFF1E1408))) else Brush.linearGradient(listOf(cardBg, cardBg)))
                                    .border(if (sel) 2.dp else 1.dp, if (sel) gold else line, RoundedCornerShape(20.dp))
                                    .clickable { plan = i }
                                    .padding(horizontal = 6.dp, vertical = 16.dp),
                                verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(pl.name, color = if (sel) Color.White else TextSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                                Spacer(Modifier.height(4.dp))
                                Text("৳${pl.price}", color = if (sel) gold else Color.White, fontWeight = FontWeight.Black, fontSize = 25.sp)
                                Text(pl.perDay, color = TextMuted, fontSize = 11.sp)
                                if (pl.save > 0) {
                                    Spacer(Modifier.height(6.dp))
                                    Text("Save ${pl.save}%", color = Color(0xFF6EE7B7), fontWeight = FontWeight.Bold, fontSize = 11.sp,
                                        modifier = Modifier.clip(RoundedCornerShape(50)).background(Color(0xFF10B981).copy(alpha = 0.16f)).padding(horizontal = 8.dp, vertical = 2.dp))
                                }
                            }
                            if (pl.tag != null) {
                                Text(pl.tag, color = Color(0xFF3A2500), fontSize = 9.sp, fontWeight = FontWeight.Black,
                                    modifier = Modifier.align(Alignment.TopCenter).clip(RoundedCornerShape(50)).background(goldBrush).padding(horizontal = 9.dp, vertical = 2.dp))
                            }
                        }
                    }
                }

                // -------------------------------------------------------- payment
                Spacer(Modifier.height(22.dp))
                Title("Pay in 3 steps", "bKash or Nagad · Send Money")
                val chosen = plans[plan]
                Column(
                    Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp))
                        .background(cardBg).border(1.dp, line, RoundedCornerShape(24.dp)).padding(16.dp)
                ) {
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(goldBrush).padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("You pay", color = Color(0xFF5A3C00), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            Text("৳${chosen.price}", color = Color(0xFF3A2500), fontWeight = FontWeight.Black, fontSize = 26.sp)
                        }
                        Text("${chosen.name} · ${chosen.days} days", color = Color(0xFF3A2500), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                    Spacer(Modifier.height(14.dp))
                    @Composable
                    fun Step(n: Int, text: String) {
                        Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("$n", color = Color(0xFF3A2500), fontWeight = FontWeight.Black, fontSize = 12.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                modifier = Modifier.size(22.dp).clip(CircleShape).background(gold).padding(top = 2.dp))
                            Spacer(Modifier.width(10.dp))
                            Text(text, color = Color.White.copy(alpha = 0.9f), fontSize = 13.5.sp)
                        }
                    }
                    Step(1, "Send ৳${chosen.price} by Send Money to bKash or Nagad")
                    val clip = androidx.compose.ui.platform.LocalClipboardManager.current
                    Spacer(Modifier.height(6.dp))
                    listOf(Triple("bKash", sys.bkash, Color(0xFFE2136E)), Triple("Nagad", sys.nagad, Color(0xFFF26522))).forEach { (name, num, tint) ->
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(14.dp))
                                .background(tint.copy(alpha = 0.12f)).border(1.dp, tint.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                                .padding(start = 10.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(name, color = Color.White, fontWeight = FontWeight.Black, fontSize = 12.sp,
                                modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(tint).padding(horizontal = 10.dp, vertical = 5.dp))
                            Spacer(Modifier.width(12.dp))
                            Text(num, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp, letterSpacing = 0.8.sp, modifier = Modifier.weight(1f))
                            Text("Copy", color = Color(0xFF3A2500), fontWeight = FontWeight.Black, fontSize = 12.sp,
                                modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(goldBrush).clickable {
                                    clip.setText(androidx.compose.ui.text.AnnotatedString(num))
                                    Toast.makeText(context, "$name number copied", Toast.LENGTH_SHORT).show()
                                }.padding(horizontal = 12.dp, vertical = 7.dp))
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text("or scan with bKash / any bank app", color = TextSecondary, fontSize = 12.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
                    Spacer(Modifier.height(8.dp))
                    Box(
                        Modifier.align(Alignment.CenterHorizontally).fillMaxWidth(0.82f).clip(RoundedCornerShape(20.dp))
                            .background(Color.White).border(3.dp, Color(0xFFF4A6CC), RoundedCornerShape(20.dp)).padding(8.dp)
                    ) {
                        androidx.compose.foundation.Image(
                            painter = androidx.compose.ui.res.painterResource(com.example.R.drawable.bkash_qr),
                            contentDescription = "bKash QR",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                        )
                    }
                    if (sys.payInfo.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(sys.payInfo, color = TextSecondary, fontSize = 12.5.sp)
                    }
                    Spacer(Modifier.height(12.dp))
                    Step(2, "Send the payment screenshot or transaction ID to us")
                    if (sys.contactUrl.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Box(
                            Modifier.fillMaxWidth().height(50.dp).clip(RoundedCornerShape(15.dp)).background(goldBrush)
                                .clickable { openCinedorLink(context, sys.contactUrl) },
                            contentAlignment = Alignment.Center
                        ) { Text("Send proof · get my code", color = Color(0xFF3A2500), fontWeight = FontWeight.Black, fontSize = 15.sp) }
                    }
                    Spacer(Modifier.height(10.dp))
                    Step(3, "You get a code. Enter it below. Every quality unlocks!")
                }
            }

            // ------------------------------------------------------------ invite
            Spacer(Modifier.height(22.dp))
            val myCode = remember { CinedorCloud.myReferralCode(context) }
            Column(
                Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFF0F3224), Color(0xFF09150F))))
                    .border(1.dp, Color(0xFF34D399).copy(alpha = 0.55f), RoundedCornerShape(24.dp)).padding(18.dp)
            ) {
                Text("🎁 Invite a friend — ${sys.referralDays} days free", color = Color(0xFF6EE7B7), fontWeight = FontWeight.Black, fontSize = 17.sp)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Share your code. When your friend enters it, you BOTH get ${sys.referralDays} days of 1080p / 2K / 4K. Every new friend adds ${sys.referralDays} more days.",
                    color = Color.White.copy(alpha = 0.82f), fontSize = 13.sp
                )
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(myCode, color = Color.White, fontWeight = FontWeight.Black, fontSize = 21.sp, letterSpacing = 1.sp,
                        modifier = Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.08f))
                            .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 12.dp))
                    Spacer(Modifier.width(10.dp))
                    Box(
                        Modifier.height(50.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xFF10B981))
                            .clickable {
                                val msg = "🎬 Cinedor — free movies & series!\nUse my invite code $myCode in Me › Go Premium › \"Have a code?\" and get ${sys.referralDays} days of Full HD / 4K free.\n${sys.shareUrl}"
                                runCatching {
                                    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"; putExtra(Intent.EXTRA_TEXT, msg)
                                    }, "Invite a friend").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                }
                            }.padding(horizontal = 20.dp),
                        contentAlignment = Alignment.Center
                    ) { Text("Share", color = Color.White, fontWeight = FontWeight.Black) }
                }
            }
        } else if (!active && premium != null && premium.buttonUrl.isNotBlank()) {
            Spacer(Modifier.height(14.dp))
            Box(
                Modifier.padding(horizontal = 16.dp).fillMaxWidth().height(52.dp).clip(RoundedCornerShape(16.dp)).background(goldBrush)
                    .clickable { openCinedorLink(context, premium.buttonUrl) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    (premium.buttonText.ifBlank { "Get Premium" }) + if (premium.price.isNotBlank()) " · ${premium.price}" else "",
                    color = Color(0xFF3A2500), fontWeight = FontWeight.Black
                )
            }
        }

        // ---------------------------------------------------------------- code
        Spacer(Modifier.height(22.dp))
        Title(if (sys.enabled) "Have a Premium code or a friend's code?" else "Have a code?", "Enter the code you received from Cinedor or a friend.")
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = code,
                onValueChange = { code = it.uppercase().take(24) },
                placeholder = { Text(if (sys.enabled) "CINE-… or REF-…" else "CINE-XXXX-XXXX") },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = gold, unfocusedBorderColor = ObsidianBorder, cursorColor = gold),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(10.dp))
            Box(
                Modifier
                    .height(56.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(CinetorRed)
                    .clickable(enabled = !busy) {
                        busy = true
                        scope.launch {
                            val (ok, msg) = if (code.trim().uppercase().startsWith("REF-"))
                                CinedorCloud.useReferral(context, code, sys.referralDays)
                            else CinedorCloud.redeem(context, code)
                            busy = false
                            if (ok) code = ""
                            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                        }
                    }
                    .padding(horizontal = 18.dp),
                contentAlignment = Alignment.Center
            ) {
                if (busy) CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                else Text("Activate", color = Color.White, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.height(8.dp))
        Text("Premium is linked to this phone.", color = TextMuted, fontSize = 11.5.sp, modifier = Modifier.padding(horizontal = 20.dp))
    }
}
