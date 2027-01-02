package com.example.ui.screens

import com.example.ui.components.SilkWay
import com.example.ui.components.silk
import androidx.compose.material.icons.rounded.Close
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.wrapContentWidth
import com.example.ui.components.guideSpot
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SmartDisplay
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.ConfirmationNumber
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Feedback
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Switch
import com.example.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Size
import coil.transform.Transformation
import com.example.data.local.WatchHistoryItem
import com.example.data.remote.AppSections
import com.example.data.remote.CinePulseJsonParser
import com.example.ui.account.Account
import com.example.ui.account.AccountAvatar
import com.example.ui.account.copyId
import com.example.ui.components.AdultLock
import com.example.ui.components.AdultPinDialog
import com.example.ui.components.KidsLock
import com.example.ui.components.PinMode
import com.example.ui.components.AiBubbleState
import com.example.ui.components.AppSettings
import com.example.ui.components.PremiumState
import com.example.ui.components.RemoteConsole
import com.example.ui.components.cinedorSwitchColors
import com.example.ui.components.glassAccent
import com.example.ui.components.glassBubble
import com.example.ui.components.glassRim
import com.example.ui.components.posterThumbUrl
import com.example.ui.theme.OnAccent
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ThemeState

/** Everything the front page of Me can open. */
internal class MeDoors(
    val edit: () -> Unit, val account: () -> Unit, val signIn: () -> Unit, val premium: () -> Unit,
    val resume: (WatchHistoryItem) -> Unit, val tab: (String) -> Unit, val music: () -> Unit,
    val library: () -> Unit, val history: () -> Unit, val downloads: () -> Unit, val adult: () -> Unit,
    val ai: () -> Unit, val settings: () -> Unit, val feedback: () -> Unit, val about: () -> Unit, val console: () -> Unit, val kids: () -> Unit = {}, val community: () -> Unit = {},
    /** Takes a film out of the watch history. */
    val forget: (WatchHistoryItem) -> Unit = {}
)

/** Watched to the end counts as finished: "Continue" then offers the film before it. */
private const val FINISHED = 0.95f

/** The film to go on with: the newest unfinished one. 18+ is never saved, and checked again here. */
internal fun continueFilm(history: List<WatchHistoryItem>): WatchHistoryItem? = continueFilms(history).firstOrNull()

/** The same for the row of cards: newest first, ten at most (the rest are in Watch history). */
internal fun continueFilms(history: List<WatchHistoryItem>): List<WatchHistoryItem> =
    history.filter { it.progressFraction < FINISHED && !CinePulseJsonParser.isAdult(it.toMediaItem()) }.sortedByDescending { it.updatedAtMillis }.distinctBy { it.id }.take(10)

/** Pictures for the top of the page: the last films this person watched, then what Home shows. */
internal fun mePictures(history: List<WatchHistoryItem>, posters: List<String>, wide: List<String>): List<String> {
    val seen = history.filter { !CinePulseJsonParser.isAdult(it.toMediaItem()) }.sortedByDescending { it.updatedAtMillis }
    val first = continueFilm(history)
    return (listOfNotNull(first) + seen).map { it.posterUrl }.filter { it.isNotBlank() }.distinct().take(3) + (posters + wide).take(4)
}

private fun count(n: Int, one: String, many: String) = if (n == 1) "1 $one" else "$n $many"

/** The front of the Me page: the last film on top, one sheet of glass with everything on it below. */
@Composable
internal fun MeHome(
    history: List<WatchHistoryItem>,
    listCount: Int,
    downloads: Int,
    pics: List<String>,
    console: Boolean,
    scroll: ScrollState,
    doors: MeDoors,
    modifier: Modifier = Modifier
) {
    val p = ThemeState.current
    val density = LocalDensity.current
    val statusBar = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val sheetTop = statusBar + 262.dp
    // One film for the whole visit, so the picture doesn't jump while this page is open.
    val films = remember(pics.isEmpty()) { pics }
    var at by remember(films) { mutableIntStateOf(0) }
    val film = films.getOrNull(at)

    // The clock sits on the film at first, and on the light glass after scrolling.
    val onFilm by remember(sheetTop, density) { derivedStateOf { scroll.value < with(density) { (sheetTop - statusBar).toPx() } } }
    val view = LocalView.current
    fun darkClock(on: Boolean) {
        val window = (view.context as? android.app.Activity)?.window ?: return
        androidx.core.view.WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = on
    }
    SideEffect { if (!p.isDark) darkClock(!onFilm) }
    DisposableEffect(Unit) { onDispose { darkClock(!ThemeState.current.isDark) } }

    Box(modifier.fillMaxSize().background(p.background).testTag("me_home")) {
        BlurredFilm(film)
        val context = LocalContext.current
        val again = com.example.ui.components.rememberRefresher { com.example.ui.components.refreshMine(context) }
        com.example.ui.components.OnTabTappedAgain(scroll, again::start)
        com.example.ui.components.PullRefresh(again, Modifier.fillMaxSize(), top = statusBar) {
        Box(Modifier.fillMaxSize().verticalScroll(scroll)) {
            FilmOnTop(film, Modifier.fillMaxWidth().height(sheetTop + 90.dp)) { if (at < films.lastIndex) at++ }
            Head(history.size, listCount, doors, Modifier.fillMaxWidth().height(sheetTop).padding(top = statusBar))
            Sheet(Modifier.padding(top = sheetTop)) {
                // The admin's one switch for plans: off = nothing about Premium here, except for who already has it.
                val premium = RemoteConsole.on(AppSections.PREMIUM) && (RemoteConsole.config?.plans?.enabled == true || PremiumState.isActive)
                val member = Account.user.takeIf { Account.config.enabled }
                if (member != null) {
                    com.example.ui.card.FanCardOnMe(member, history, doors.premium.takeIf { premium }, Modifier.silk(SilkWay.HERO).padding(bottom = 12.dp))
                    if (premium && com.example.ui.card.cardPlan() == com.example.ui.components.Plan.FREE) GoPremium(doors.premium)
                } else if (premium) PremiumCard(PremiumState.isActive, doors.premium)
                if (member == null && com.example.ui.card.signInReady()) FreeCard(doors.signIn)
                SignInRow(doors)
                if (RemoteConsole.on(AppSections.CONTINUE)) ContinueCards(continueFilms(history), doors)
                Circles(doors)
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    // My List has its circle above; without it the list still needs a door.
                    if (!RemoteConsole.on(AppSections.MY_LIST)) Frame(Icons.Rounded.Bookmarks, "Library", "$listCount in My List", onClick = doors.library)
                    Frame(Icons.Rounded.History, "Watch history", "${history.size} watched", onClick = doors.history)
                    if (RemoteConsole.on(AppSections.DOWNLOADS))
                        Frame(Icons.Rounded.Download, "Downloads", count(downloads, "title", "titles"), onClick = doors.downloads, modifier = Modifier.guideSpot("me_downloads"))
                    if (RemoteConsole.on(AppSections.ADULT)) {
                        val open = AdultLock.sessionUnlocked && AdultLock.hasPin
                        Frame(
                            if (open) Icons.Rounded.LockOpen else Icons.Rounded.Lock, "18+ Zone",
                            if (open) "Unlocked" else if (AdultLock.hasPin) "Locked with PIN" else "Set a PIN to open", onClick = doors.adult
                        )
                    }
                    if (RemoteConsole.on(AppSections.AI)) {
                        // Tap the row to chat; the switch shows or hides the floating Cinedor Ai bubble.
                        val context = LocalContext.current
                        val bubble = !AiBubbleState.hidden
                        Frame(Icons.Rounded.AutoAwesome, "Cinedor Ai", if (bubble) "Bubble on" else "Bubble off", onClick = doors.ai) {
                            Switch(
                                checked = bubble, onCheckedChange = { AiBubbleState.set(context, !it) },
                                colors = cinedorSwitchColors(), modifier = Modifier.testTag("ai_bubble_switch")
                            )
                        }
                    }
                    if (communityLinks().isNotEmpty())
                        Frame(Icons.Rounded.Groups, com.example.data.remote.Community.NAME, "Groups, channels and website", onClick = doors.community)
                    if (RemoteConsole.on(AppSections.FEEDBACK))
                        Frame(Icons.Rounded.Feedback, "Feedback & help", "Report a problem or ask for a title", onClick = doors.feedback)
                    Frame(Icons.Rounded.Info, "About", "Version and updates", onClick = doors.about)
                    if (console) Frame(Icons.Rounded.AdminPanelSettings, "Cinedor Console", "Popups, maintenance, updates", onClick = doors.console)
                }
            }
        }
        }
        // Rows that scroll up fade out under the clock.
        if (!onFilm) Box(
            Modifier.fillMaxWidth().height(statusBar + 14.dp)
                .background(Brush.verticalGradient(0f to p.background.copy(alpha = 0.92f), 0.6f to p.background.copy(alpha = 0.75f), 1f to Color.Transparent))
        )
    }
}

// ---------------------------------------------------------------------------
// Film
// ---------------------------------------------------------------------------

/**
 * The film's colours behind the glass. It is blurred once, on a tiny copy, so scrolling costs
 * nothing and phones older than Android 12 get the same glass.
 */
@Composable
private fun BoxScope.BlurredFilm(film: String?) {
    val p = ThemeState.current
    Box(
        Modifier.matchParentSize().background(Brush.verticalGradient(listOf(lerp(p.accent, p.background, 0.35f), lerp(p.accentDark, p.background, 0.5f))))
    )
    if (film != null) AsyncImage(
        model = ImageRequest.Builder(LocalContext.current).data(posterThumbUrl(film, 342)).size(64).transformations(SoftBlur).build(),
        contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize(),
        colorFilter = remember(p.isDark) { ColorFilter.colorMatrix(if (p.isDark) vivid(1.5f, 1.05f) else vivid(1.25f, 1.45f)) }
    )
    Box(Modifier.matchParentSize().background(if (p.isDark) Color.Black.copy(alpha = 0.34f) else Color.White.copy(alpha = 0.40f)))
}

/** Stronger and brighter colours, so dark posters don't make the glass grey. */
private fun vivid(saturation: Float, light: Float) = ColorMatrix().apply {
    setToSaturation(saturation)
    for (row in 0..2) for (col in 0..2) this[row, col] *= light
}

@Composable
private fun FilmOnTop(film: String?, modifier: Modifier, onError: () -> Unit) {
    val p = ThemeState.current
    Box(
        modifier
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                drawRect(Brush.verticalGradient(0f to Color.Black, 0.72f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
            }
            .background(Brush.linearGradient(listOf(lerp(p.accent, Color.Black, 0.15f), p.accentDark, lerp(p.accentDark, Color.Black, 0.6f))))
    ) {
        if (film != null) AsyncImage(
            model = posterThumbUrl(film, 780), contentDescription = null, contentScale = ContentScale.Crop,
            // The faces are in the upper part of a poster, the title at the bottom.
            alignment = BiasAlignment(0f, -0.7f), onError = { onError() }, modifier = Modifier.fillMaxSize()
        )
        // Keeps the clock and the name readable on a bright poster.
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.45f), 0.24f to Color.Black.copy(alpha = 0.06f),
                    0.42f to Color.Black.copy(alpha = 0.10f), 0.76f to Color.Black.copy(alpha = 0.55f), 1f to Color.Black.copy(alpha = 0.45f)
                )
            )
        )
    }
}

/** A strong blur made on a very small copy of the picture. */
private object SoftBlur : Transformation {
    override val cacheKey = "me-soft-blur-1"

    override suspend fun transform(input: Bitmap, size: Size): Bitmap {
        val w = 40
        val h = (w * input.height / input.width.coerceAtLeast(1)).coerceIn(20, 80)
        val small = Bitmap.createScaledBitmap(input, w, h, true)
        val px = IntArray(w * h)
        small.getPixels(px, 0, w, 0, 0, w, h)
        repeat(3) { pass(px, w, h, 1, w, 5); pass(px, h, w, w, 1, 5) }
        val soft = Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
        return Bitmap.createScaledBitmap(soft, w * 6, h * 6, true)
    }

    /** One running average along [n] pixels, for each of [lines] lines. */
    private fun pass(px: IntArray, n: Int, lines: Int, step: Int, lineStep: Int, r: Int) {
        val out = IntArray(n)
        for (l in 0 until lines) {
            val start = l * lineStep
            for (i in 0 until n) {
                var a = 0; var b = 0; var c = 0
                for (k in -r..r) {
                    val v = px[start + (i + k).coerceIn(0, n - 1) * step]
                    a += v shr 16 and 255; b += v shr 8 and 255; c += v and 255
                }
                val t = 2 * r + 1
                out[i] = (255 shl 24) or (a / t shl 16) or (b / t shl 8) or (c / t)
            }
            for (i in 0 until n) px[start + i * step] = out[i]
        }
    }
}

// ---------------------------------------------------------------------------
// Name
// ---------------------------------------------------------------------------

@Composable
private fun Head(watched: Int, listCount: Int, doors: MeDoors, modifier: Modifier) {
    val context = LocalContext.current
    val user = Account.user.takeIf { Account.config.enabled }
    val me = if (user != null) doors.account else doors.edit
    val shade = Shadow(Color.Black.copy(alpha = 0.45f), Offset(0f, 2f), 14f)
    Box(modifier.padding(horizontal = 16.dp)) {
        Box(Modifier.padding(top = 12.dp).clip(CircleShape).clickable(onClickLabel = "Edit profile", onClick = me).testTag("me_avatar")) {
            if (user != null) AccountAvatar(user, 46.dp, Modifier.border(1.5.dp, Color.White.copy(alpha = 0.7f), CircleShape))
            else ProfileAvatar(style = AppSettings.avatarStyle, name = AppSettings.profileName, size = 46.dp)
        }
        if (com.example.ui.account.MyControls.on("kids")) KidsPill(doors.kids, Modifier.padding(start = 56.dp, top = 12.dp))
        Row(
            Modifier.align(Alignment.TopEnd).padding(top = 12.dp).height(46.dp).clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.30f)).glassPill().padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PillIcon(Icons.Outlined.Edit, "Edit", me)
            PillIcon(Icons.Outlined.Settings, "Open settings", doors.settings, Modifier.guideSpot("me_settings"))
        }
        Column(Modifier.align(Alignment.BottomStart).padding(start = 10.dp, end = 10.dp, bottom = 16.dp)) {
            Text(
                user?.name ?: AppSettings.profileName.let { if (it == "Main" && Account.config.enabled) "Guest User" else it }, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontFamily = OutfitFontFamily, fontWeight = FontWeight.Medium, fontSize = 46.sp, lineHeight = 52.sp, shadow = shade)
            )
            Row(
                if (user != null && user.id.isNotBlank()) Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClickLabel = "Copy ID") { copyId(context, user.id) } else Modifier,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    user?.id?.ifBlank { user.email } ?: "$watched watched, $listCount in My List",
                    color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 15.sp, style = LocalTextStyle.current.copy(shadow = shade)
                )
                if (user != null && user.id.isNotBlank()) Icon(
                    Icons.Rounded.ContentCopy, null, tint = Color.White, modifier = Modifier.padding(start = 8.dp).size(15.dp)
                )
            }
        }
    }
}

/** The way into Kids. The first time the parents make their PIN here. */
@Composable
private fun KidsPill(open: () -> Unit, modifier: Modifier) {
    val context = LocalContext.current
    var makePin by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { KidsLock.load(context) }
    Row(
        modifier.height(46.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.30f)).glassPill()
            .clickable { if (KidsLock.hasPin) open() else makePin = true }.padding(start = 4.dp, end = 17.dp).guideSpot("me_kids").testTag("me_kids"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        com.example.kids.DoorFace(Modifier.size(38.dp).border(1.5.dp, Color.White.copy(alpha = 0.85f), CircleShape))
        Spacer(Modifier.width(9.dp))
        androidx.compose.material3.Text("Kids", color = Color.White, style = TextStyle(fontFamily = OutfitFontFamily, fontWeight = FontWeight.Medium, fontSize = 17.sp))
    }
    if (makePin) AdultPinDialog(
        mode = PinMode.CREATE, title = "For parents", onSuccess = { makePin = false; open() }, onDismiss = { makePin = false },
        store = KidsLock, createHint = "Create a PIN for parents. A child can't leave Kids without it."
    )
}

/** Clear glass that always sits on a film, so it is the same in every theme. */
private fun Modifier.glassPill() = this
    .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.34f), Color.White.copy(alpha = 0.12f))))
    .border(1.dp, Brush.linearGradient(listOf(Color.White.copy(alpha = 0.75f), Color.White.copy(alpha = 0.18f), Color.White.copy(alpha = 0.4f))), CircleShape)

@Composable
private fun PillIcon(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(modifier.size(44.dp).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(21.dp))
    }
}

// ---------------------------------------------------------------------------
// Sheet
// ---------------------------------------------------------------------------

@Composable
private fun Sheet(modifier: Modifier, content: @Composable () -> Unit) {
    val p = ThemeState.current
    val shape = RoundedCornerShape(34.dp)
    val fill = if (p.isDark) lerp(p.surface, Color.White, 0.05f).let { listOf(it.copy(alpha = 0.40f), it.copy(alpha = 0.56f)) }
    else listOf(Color.White.copy(alpha = 0.50f), Color.White.copy(alpha = 0.36f))
    Column(
        modifier.padding(start = 8.dp, end = 8.dp, bottom = 118.dp).fillMaxWidth().clip(shape)
            .background(Brush.verticalGradient(fill)).glassRim(shape).padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 14.dp)
    ) { content() }
}

private val Ink = Color(0xFF3A2506)

/** The same gold, one line high: the Fan Card stands right above it. */
@Composable
private fun GoPremium(onClick: () -> Unit) = Row(
    Modifier.silk().padding(bottom = 12.dp).fillMaxWidth().height(54.dp).clip(CircleShape)
        .background(Brush.linearGradient(0f to Color(0xFFFFF6DC), 0.38f to Color(0xFFFBDDA0), 0.72f to Color(0xFFF2BE6A), 1f to Color(0xFFFFE9BD)))
        .border(1.3.dp, Brush.verticalGradient(listOf(Color.White, Color.White.copy(alpha = 0.55f))), CircleShape)
        .clickable(onClick = onClick).padding(start = 20.dp, end = 14.dp).testTag("me_premium_banner"),
    verticalAlignment = Alignment.CenterVertically
) {
    Text("Go Premium", color = Ink, modifier = Modifier.weight(1f), style = TextStyle(fontFamily = OutfitFontFamily, fontWeight = FontWeight.Medium, fontSize = 19.sp))
    Image(rememberVectorPainter(Crown), contentDescription = null, modifier = Modifier.size(width = 46.dp, height = 42.dp).rotate(9f))
}

/** For guests: where their own card would stand. */
@Composable
private fun FreeCard(onClick: () -> Unit) = Frame(Icons.Rounded.ConfirmationNumber, "Your free Fan Card", "Sign in to get it", onClick = onClick, modifier = Modifier.padding(bottom = 12.dp).testTag("me_free_card"))

/** Go Premium in champagne gold with a full gold crown; the same in every theme. */
@Composable
private fun PremiumCard(active: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(28.dp)
    Box(
        Modifier.silk().padding(bottom = 12.dp).fillMaxWidth().clip(shape)
            .background(
                Brush.linearGradient(0f to Color(0xFFFFF6DC), 0.38f to Color(0xFFFBDDA0), 0.72f to Color(0xFFF2BE6A), 1f to Color(0xFFFFE9BD))
            )
            .background(Brush.verticalGradient(0f to Color.White.copy(alpha = 0.40f), 0.6f to Color.Transparent))
            .border(1.3.dp, Brush.verticalGradient(listOf(Color.White, Color.White.copy(alpha = 0.55f))), shape)
            .clickable(onClick = onClick).testTag("me_premium_banner")
    ) {
        Image(
            rememberVectorPainter(Crown), contentDescription = null,
            modifier = Modifier.align(Alignment.CenterEnd).padding(end = 16.dp).size(width = 116.dp, height = 106.dp).rotate(9f)
        )
        Column(Modifier.padding(start = 20.dp, top = 17.dp, end = 130.dp, bottom = 17.dp)) {
            Text(
                if (active) "Premium" else "Go Premium", color = Ink, maxLines = 1,
                style = TextStyle(fontFamily = OutfitFontFamily, fontWeight = FontWeight.Medium, fontSize = 28.sp, lineHeight = 32.sp)
            )
            Text(if (active) "On. Thank you!" else "Watch without ads", color = Ink, fontSize = 13.5.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 3.dp, bottom = 12.dp))
            Box(Modifier.clip(CircleShape).background(Color(0xFF33200A)).padding(horizontal = 20.dp, vertical = 10.dp)) {
                Text(if (active) "View" else "Upgrade", color = Color(0xFFFFE7B0), fontWeight = FontWeight.SemiBold, fontSize = 14.5.sp, lineHeight = 19.sp)
            }
        }
    }
}

private val Crown: ImageVector by lazy {
    val gold = Brush.linearGradient(
        0f to Color(0xFFFFEDB0), 0.38f to Color(0xFFFFCB55), 0.72f to Color(0xFFDC8F1C), 1f to Color(0xFFFFE29A),
        start = Offset(10f, 5f), end = Offset(80f, 98f)
    )
    fun dot(x: Float, y: Float, r: Float) = "M${x - r} ${y} a$r $r 0 1 0 ${2 * r} 0 a$r $r 0 1 0 ${-2 * r} 0Z"
    ImageVector.Builder("Crown", 118.dp, 108.dp, 118f, 108f).apply {
        // A soft shade under it first.
        val body = "M20 74 L11 33 Q10 28 15 31 L36 47 L55 17 Q59 12 63 17 L82 47 L103 31 Q108 28 107 33 L98 74 Q97 78 93 78 L25 78 Q21 78 20 74Z"
        val band = "M28.500 84 L89.500 84 Q95 84 95 89.500 Q95 95 89.500 95 L28.500 95 Q23 95 23 89.500 Q23 84 28.500 84Z"
        listOf(2f to 0.10f, 4f to 0.07f, 6f to 0.05f).forEach { (d, a) ->
            addGroup(translationY = d)
            addPath(addPathNodes("$body $band"), fill = SolidColor(Color(0xFF5A3300)), fillAlpha = a)
            clearGroup()
        }
        listOf(body, band, dot(59f, 11f, 6f), dot(10f, 26f, 5f), dot(108f, 26f, 5f)).forEach {
            addPath(addPathNodes(it), fill = gold, stroke = SolidColor(Color.White), strokeAlpha = 0.65f, strokeLineWidth = 1.2f, strokeLineJoin = StrokeJoin.Round)
        }
        addPath(addPathNodes("M59 48 L66 58 L59 68 L52 58Z"), fill = SolidColor(Color.White), fillAlpha = 0.85f)
    }.build()
}

@Composable
private fun SignInRow(doors: MeDoors) {
    val signIn = (Account.user == null || !Account.config.enabled) && (Account.config.googleReady || Account.config.emailReady)
    if (signIn) Box(
        Modifier.silk().padding(bottom = 14.dp).fillMaxWidth().height(48.dp).glassAccent(CircleShape).clickable(onClick = doors.signIn).testTag("me_sign_in"), contentAlignment = Alignment.Center
    ) { Text("Sign in", color = OnAccent, fontSize = 15.5.sp, fontWeight = FontWeight.Medium, maxLines = 1) }
}

/** Continue Watching: three small cards side by side, more by swiping; one or two fill the width. */
@Composable
private fun ContinueCards(films: List<WatchHistoryItem>, doors: MeDoors) {
    if (films.isEmpty()) return
    Column(Modifier.fillMaxWidth().padding(bottom = 14.dp).testTag("me_continue")) {
        Row(Modifier.silk().fillMaxWidth().padding(start = 4.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Continue Watching", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Row(Modifier.clip(CircleShape).clickable(onClick = doors.history).padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp).testTag("me_continue_all"), verticalAlignment = Alignment.CenterVertically) {
                Text("See all", color = TextSecondary, fontSize = 13.sp)
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = TextSecondary, modifier = Modifier.size(18.dp))
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val gap = 9.dp
            val side = films.size.coerceAtMost(3)
            // More than three: the edge of the next one shows that the row moves.
            val width = if (films.size > 3) (maxWidth - gap * 3) / 3.18f else (maxWidth - gap * (side - 1)) / side
            LazyRow(horizontalArrangement = Arrangement.spacedBy(gap)) {
                items(films, key = { it.id }) { ContinueCard(it, Modifier.width(width).animateItem(), { doors.resume(it) }) { doors.forget(it) } }
            }
        }
    }
}

@Composable
private fun ContinueCard(film: WatchHistoryItem, modifier: Modifier, onPlay: () -> Unit, onRemove: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Column(modifier.silk(SilkWay.SIDE)) {
        Box(
            Modifier.fillMaxWidth().height(92.dp).clip(shape).background(Color.Black.copy(alpha = 0.35f)).border(1.dp, Color.White.copy(alpha = 0.20f), shape)
                .clickable(onClickLabel = "Continue ${film.title}", onClick = onPlay).testTag("me_continue_card")
        ) {
            // A tall poster is cut to its upper part, where the faces are.
            AsyncImage(posterThumbUrl(film.posterUrl, 342), film.title, contentScale = ContentScale.Crop, alignment = BiasAlignment(0f, -0.35f), modifier = Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.18f), 0.55f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.62f))))
            Box(Modifier.align(Alignment.Center).size(32.dp).glassAccent(CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.PlayArrow, null, tint = OnAccent, modifier = Modifier.size(20.dp))
            }
            Box(Modifier.align(Alignment.TopEnd).size(34.dp).clip(CircleShape).clickable(onClick = onRemove).testTag("me_continue_remove"), contentAlignment = Alignment.Center) {
                Box(Modifier.size(21.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.62f)).border(0.75.dp, Color.White.copy(alpha = 0.35f), CircleShape), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Close, "Remove from Continue Watching", tint = Color.White, modifier = Modifier.size(12.dp))
                }
            }
            Box(Modifier.align(Alignment.BottomCenter).padding(horizontal = 9.dp, vertical = 8.dp).fillMaxWidth().height(3.5.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.35f))) {
                Box(Modifier.fillMaxWidth(film.progressFraction.coerceIn(0.05f, 1f)).fillMaxHeight().clip(CircleShape).background(ThemeState.current.accent))
            }
        }
        androidx.compose.material3.Text(
            film.title, color = TextPrimary, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 3.dp, end = 3.dp, top = 5.dp)
        )
    }
}

@Composable
private fun Circles(doors: MeDoors) {
    val all = listOfNotNull(
        Triple("Explore", Icons.Outlined.Explore) { doors.tab("explore") }.takeIf { RemoteConsole.on(AppSections.EXPLORE) },
        Triple("Shorts", Icons.Outlined.SmartDisplay) { doors.tab("shorts") }.takeIf { RemoteConsole.on(AppSections.SHORTS) },
        Triple("My List", Icons.Outlined.BookmarkBorder) { doors.tab("mylist") }.takeIf { RemoteConsole.on(AppSections.MY_LIST) },
        Triple("YouTube", Icons.Outlined.PlayCircle, doors.music).takeIf { RemoteConsole.on(AppSections.MUSIC) }
    )
    if (all.isEmpty()) return
    Row(Modifier.fillMaxWidth().padding(bottom = 14.dp)) {
        all.forEach { (name, icon, open) ->
            Column(
                Modifier.weight(1f).silk().clip(RoundedCornerShape(24.dp)).clickable(onClick = open).padding(vertical = 4.dp)
                    .wrapContentWidth().then(if (name == "My List") Modifier.guideSpot("me_list") else Modifier),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(Modifier.size(60.dp).glassBubble(CircleShape), contentAlignment = Alignment.Center) {
                    Icon(icon, null, tint = TextPrimary, modifier = Modifier.size(25.dp))
                }
                Text(name, color = TextPrimary, fontSize = 13.sp, maxLines = 1, modifier = Modifier.padding(top = 6.dp))
            }
        }
    }
}

/** One glass frame: a Solid glass icon, two lines of words and an arrow or a switch. */
@Composable
private fun Frame(icon: ImageVector, title: String, sub: String, onClick: () -> Unit, modifier: Modifier = Modifier, end: (@Composable () -> Unit)? = null) {
    Row(
        modifier.silk().fillMaxWidth().heightIn(min = 70.dp).glassBubble(RoundedCornerShape(26.dp)).clickable(onClick = onClick)
            .padding(start = 12.dp, end = 14.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(46.dp).glassAccent(RoundedCornerShape(17.dp)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = OnAccent, modifier = Modifier.size(23.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            // A long name gets smaller letters instead of losing its end.
            BoxWithConstraints { Text(title, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = OutfitFontFamily, fontWeight = FontWeight.Medium, fontSize = (if (title.length < 22) 17f else (maxWidth.value / title.length / 0.54f).coerceIn(12f, 17f)).sp, lineHeight = 22.sp)) }
            Text(sub, color = TextSecondary, fontSize = 13.sp, lineHeight = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (end != null) end()
        else Box(Modifier.size(32.dp).clip(CircleShape).background(TextPrimary.copy(alpha = 0.08f)), contentAlignment = Alignment.Center) {
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = TextPrimary, modifier = Modifier.size(21.dp))
        }
    }
}
