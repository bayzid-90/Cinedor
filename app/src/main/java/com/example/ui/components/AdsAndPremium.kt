package com.example.ui.components

import android.content.Context
import com.example.data.remote.AdItem
import android.content.Intent
import android.net.Uri
import com.example.i18n.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import com.example.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import kotlinx.coroutines.delay

/**
 * The plan that counts on this phone right now (no ads, quality, downloads at once). It comes from the
 * account's plan, see [com.example.ui.account.Plans]; a code used before there were accounts still counts.
 */
object PremiumState {
    var until by mutableLongStateOf(0L)
    /** What was bought; [plan] is what still counts. */
    var bought by mutableStateOf(Plan.PRO)
    val isActive: Boolean get() = until > System.currentTimeMillis()
    val plan: Plan get() = if (isActive) bought else Plan.FREE
    fun load(context: Context) {
        com.example.ui.account.Plans.show(context)
        PremiumAccess.trialUntil = CinedorCloud.trialUntil(context)
    }
}

/**
 * Quality lock (switched on in the Admin panel › Fan Card plans). Without a plan up to 1080p; Basic opens
 * 2K, the others and free days from inviting a friend open 4K. Switch off = all open.
 */
object PremiumAccess {
    var trialUntil by mutableLongStateOf(0L)
    private val cfg get() = RemoteConsole.config?.plans
    val systemOn: Boolean get() = cfg?.enabled == true
    val trialActive: Boolean get() = trialUntil > System.currentTimeMillis()
    val freeMax: Int get() = cfg?.freeQuality ?: 1080
    val maxQuality: Int get() = com.example.ui.account.MyControls.maxQuality ?: if (!systemOn || trialActive) Int.MAX_VALUE else maxOf(PremiumState.plan.quality, freeMax)
    val unlocked: Boolean get() = maxQuality == Int.MAX_VALUE

    /** True when this resolution (p) is above what the user may watch. Unknown (0) is never locked. */
    fun isLocked(valueP: Int): Boolean = valueP > maxQuality
    fun isLocked(option: com.example.data.model.StreamOption): Boolean = isLocked(QualityLadder.valueOf(option))

    /** First stream to play: the best one the user may watch. */
    fun preferred(all: List<com.example.data.model.StreamOption>): com.example.data.model.StreamOption? {
        // The admin's order for this title (Admin app › Quality) comes first.
        val plan = com.example.data.remote.QualityPlan
        all.filter { it.playRank != null && !it.playOff && plan.watch(it) != com.example.data.remote.QualityPlan.Watch.NO && !isLocked(it) }
            .minByOrNull { it.playRank!! }?.let { return it }
        // The film's own sound always plays first; dubs are picked from the Audio menu.
        val list = AudioLangs.originalFirst(plan.toWatch(all)) { downloadLangOf(it) }
        if (list.isEmpty()) return null
        // Auto: the quality this internet can carry, so it starts quickly.
        if (!AutoQuality.byHand) AutoQuality.start(list)?.let { return it }
        if (com.example.data.remote.MultiNet.onMobile()) return quickest(list)
        if (unlocked) return list.first()
        val allowed = list.filter { val v = QualityLadder.valueOf(it); v in 1..maxQuality }
        if (allowed.isNotEmpty()) {
            return allowed.maxByOrNull { QualityLadder.valueOf(it) }
        }
        // Nothing at or below the limit exists: play the lowest one so the video still works.
        return list.filter { QualityLadder.valueOf(it) > 0 }.minByOrNull { QualityLadder.valueOf(it) } ?: list.first()
    }

    /**
     * What starts soonest: a link that adapts by itself, else on mobile data a file of 720p or less and
     * elsewhere the best one the user may watch.
     */
    fun quickest(list: List<com.example.data.model.StreamOption>, mobile: Boolean = com.example.data.remote.MultiNet.onMobile()): com.example.data.model.StreamOption? {
        val plan = com.example.data.remote.QualityPlan
        val files = list.filter { plan.watch(it) == com.example.data.remote.QualityPlan.Watch.PLAYER }.ifEmpty { list }
        files.firstOrNull { QualityLadder.valueOf(it) <= 0 && it.format.equals("HLS", true) }?.let { return it }
        val top = if (mobile) minOf(720, maxQuality) else maxQuality
        return files.filter { QualityLadder.valueOf(it) in 1..top }.maxByOrNull { QualityLadder.valueOf(it) }
            ?: files.filter { QualityLadder.valueOf(it) > 0 }.minByOrNull { QualityLadder.valueOf(it) } ?: files.firstOrNull()
    }

    /** Opens the Premium page (used when a locked quality is tapped). */
    fun ask(context: Context) {
        Toast.makeText(context, if (PremiumState.isActive) "4K comes with Pro" else "2K and 4K come with a plan", Toast.LENGTH_SHORT).show()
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
