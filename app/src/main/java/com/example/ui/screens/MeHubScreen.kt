package com.example.ui.screens

import com.example.ui.components.glassBubble
import androidx.compose.ui.graphics.graphicsLayer
import com.example.ui.components.glassBackground
import android.text.format.DateUtils
import android.text.format.Formatter
import android.widget.Toast
import androidx.activity.compose.BackHandler
import com.example.ui.theme.CinedorPalettes
import com.example.ui.components.AdultLock
import com.example.ui.components.AdultPinDialog
import com.example.ui.components.PinMode
import com.example.ui.components.rememberGuardedSafeModeToggle
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.TheaterComedy
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Check
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Feedback
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.annotation.ExperimentalCoilApi
import coil.compose.AsyncImage
import coil.imageLoader
import com.example.data.local.UserPreferences
import com.example.data.local.WatchHistoryItem
import com.example.data.local.WatchlistItem
import com.example.data.model.ContentLanguage
import com.example.data.model.MediaItem
import com.example.ui.components.AppSettings
import com.example.ui.components.DownloadStore
import com.example.ui.components.DownloadsPage
import com.example.ui.components.EmptyLibraryCard
import com.example.ui.components.PosterCard
import com.example.ui.components.downloadedBytes
import com.example.ui.theme.SheetBg
import com.example.ui.theme.CinetorRedDark
import com.example.ui.theme.AccentBright
import com.example.ui.theme.CinetorBlush
import com.example.ui.theme.CinetorRed
import com.example.ui.theme.CinetorRedSoft
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianSurfaceVariant
import com.example.ui.theme.OnAccent
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlin.math.cos
import kotlin.math.sin

// ---------------------------------------------------------------------------
// Avatar shapes
// ---------------------------------------------------------------------------

private fun polygonShape(points: Int, innerRatio: Float? = null, rotationDeg: Float = -90f): Shape =
    GenericShape { size, _ ->
        val cx = size.width / 2f
        val cy = size.height / 2f
        val r = minOf(cx, cy)
        val total = if (innerRatio != null) points * 2 else points
        for (i in 0 until total) {
            val radius = if (innerRatio != null && i % 2 == 1) r * innerRatio else r
            val angle = Math.toRadians((rotationDeg + i * 360.0 / total)).toFloat()
            val p = Offset(cx + radius * cos(angle), cy + radius * sin(angle))
            if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
        }
        close()
    }

private val AvatarShapes: List<Shape> = listOf(
    CircleShape,
    RoundedCornerShape(28),
    polygonShape(6, rotationDeg = -90f),
    polygonShape(4, rotationDeg = -90f),
    polygonShape(8, innerRatio = 0.72f),
    RoundedCornerShape(topStartPercent = 50, topEndPercent = 12, bottomEndPercent = 50, bottomStartPercent = 12)
)

@Composable
fun ProfileAvatar(style: Int, name: String, size: Dp, modifier: Modifier = Modifier) {
    val shape = AvatarShapes[style.coerceIn(0, AvatarShapes.lastIndex)]
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(AccentBright, CinetorRedDark))),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = name.trim().firstOrNull()?.uppercase() ?: "M",
            style = MaterialTheme.typography.titleLarge.copy(
                fontWeight = FontWeight.Black,
                fontSize = (size.value * 0.42f).sp
            ),
            color = OnAccent
        )
    }
}

// ---------------------------------------------------------------------------
// Me hub
// ---------------------------------------------------------------------------

private enum class MePage { HUB, LIBRARY, HISTORY, DOWNLOADS, SETTINGS, ABOUT, ADMIN, FEEDBACK, PREMIUM, AI, ADULT, MUSIC, ACCOUNT, SIGN_IN }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MeHubScreen(
    preferences: UserPreferences,
    watchlist: List<WatchlistItem>,
    history: List<WatchHistoryItem>,
    onOpenMedia: (MediaItem) -> Unit,
    onResumeHistory: (WatchHistoryItem) -> Unit,
    onRemoveHistory: (String) -> Unit,
    onClearHistory: () -> Unit,
    onUpdateLanguage: (ContentLanguage) -> Unit,
    onUpdateSafeMode: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    onAdultUnlocked: () -> Unit = {},
    onOpenCollection: (String) -> Unit = {},
    onOpenTab: (String) -> Unit = {},
    /** Posters behind the sign-in page. */
    posters: List<String> = emptyList()
) {
    val context = LocalContext.current
    var page by rememberSaveable { mutableStateOf(MePage.HUB) }
    // A notification can open a page inside Me (never the PIN-locked 18+ Zone).
    val pushPage = com.example.ui.components.PushLink.mePage
    LaunchedEffect(pushPage) {
        if (pushPage != null) {
            MePage.entries.firstOrNull { it.name.equals(pushPage, ignoreCase = true) }
                ?.takeIf { it != MePage.ADULT && it != MePage.ADMIN }
                ?.let { page = it }
            com.example.ui.components.PushLink.mePage = null
        }
    }
    val adultMenuToggle = rememberGuardedSafeModeToggle { on ->
        onUpdateSafeMode(on)
        if (!on) {
            Toast.makeText(context, "18+ unlocked", Toast.LENGTH_SHORT).show()
            onAdultUnlocked()
        }
    }
    var editOpen by remember { mutableStateOf(false) }
    val guardedSafeMode = rememberGuardedSafeModeToggle(onUpdateSafeMode)

    BackHandler(enabled = page != MePage.HUB) { page = MePage.HUB }

    // 18+ Zone: asks for the PIN (or to create one) every time the app has been restarted.
    var adultPin by remember { mutableStateOf<PinMode?>(null) }
    adultPin?.let { mode ->
        AdultPinDialog(
            mode = mode,
            title = if (mode == PinMode.CREATE) "Set 18+ PIN" else "Unlock 18+",
            onSuccess = {
                adultPin = null
                AdultLock.sessionUnlocked = true
                page = MePage.ADULT
            },
            onDismiss = { adultPin = null }
        )
    }
    val openAdult = {
        if (AdultLock.sessionUnlocked && AdultLock.hasPin) page = MePage.ADULT
        else adultPin = if (AdultLock.hasPin) PinMode.VERIFY else PinMode.CREATE
    }
    if (page == MePage.ADULT) {
        if (!AdultLock.sessionUnlocked) { page = MePage.HUB; return }
        AdultScreen(
            onBack = { page = MePage.HUB },
            onLock = {
                AdultLock.sessionUnlocked = false
                page = MePage.HUB
                Toast.makeText(context, "18+ locked", Toast.LENGTH_SHORT).show()
            },
            onOpenMedia = onOpenMedia
        )
        return
    }

    // Music is its own full screen (search, favourites, player).
    if (page == MePage.MUSIC) {
        com.example.ui.screens.MusicScreen(onBack = { page = MePage.HUB })
        return
    }

    // Sign-in is a full page of its own; once it worked, the account opens.
    val account = com.example.ui.account.Account
    if (page == MePage.SIGN_IN) {
        if (account.user != null) page = MePage.ACCOUNT
        else if (!account.config.enabled) page = MePage.HUB
        else {
            com.example.ui.account.SignInScreen(posters = posters, onClose = { page = MePage.HUB })
            return
        }
    }
    if (page == MePage.ACCOUNT && !account.config.enabled) page = MePage.HUB
    LaunchedEffect(account.notice) {
        account.notice?.let { Toast.makeText(context, it, Toast.LENGTH_LONG).show(); account.notice = null }
    }

    // Cinedor Ai is a full-screen chat, not part of the scrolling Me page.
    if (page == MePage.AI) {
        com.example.ui.components.CinedorAiScreen(
            onBack = { page = MePage.HUB },
            onSearch = { q -> com.example.ui.components.CinedorAi.searcher?.invoke(q).orEmpty() },
            onOpenMedia = onOpenMedia
        )
        return
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .glassBackground()
            .background(Brush.verticalGradient(listOf(CinetorBlush.copy(alpha = 0.5f), Color.Transparent, Color.Transparent)))
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 110.dp)
    ) {
        // Page header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 8.dp, end = 16.dp, top = 8.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (page != MePage.HUB) {
                IconButton(onClick = { page = MePage.HUB }) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = TextPrimary)
                }
            } else {
                Spacer(modifier = Modifier.width(8.dp))
            }
            Text(
                text = when (page) {
                    MePage.HUB -> "Me"
                    MePage.LIBRARY -> "Library"
                    MePage.HISTORY -> "Watch history"
                    MePage.DOWNLOADS -> "Downloads"
                    MePage.SETTINGS -> "Settings"
                    MePage.ABOUT -> "About"
                    MePage.ADMIN -> "Console"
                    MePage.FEEDBACK -> "Feedback"
                    MePage.PREMIUM -> "Premium"
                    MePage.AI -> "Cinedor Ai"
                    MePage.ADULT -> "18+ Zone"
                    MePage.MUSIC -> "Music"
                    MePage.ACCOUNT, MePage.SIGN_IN -> "Account"
                },
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold, fontSize = 24.sp),
                color = TextPrimary,
                modifier = Modifier.weight(1f)
            )
            if (page == MePage.HISTORY && history.isNotEmpty()) {
                var confirm by remember { mutableStateOf(false) }
                TextButton(onClick = { confirm = true }) {
                    Text("Clear all", color = CinetorRed, fontWeight = FontWeight.SemiBold)
                }
                if (confirm) {
                    ConfirmDialog(
                        title = "Clear watch history?",
                        body = "Continue Watching and saved positions will be removed.",
                        confirm = "Clear",
                        onConfirm = { onClearHistory(); confirm = false },
                        onDismiss = { confirm = false }
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))

        when (page) {
            MePage.HUB -> {
                val signedIn = account.user.takeIf { account.config.enabled }
                if (signedIn != null) com.example.ui.account.UserIdCard(signedIn, onClick = { page = MePage.ACCOUNT })
                else ProfileCard(
                    watchlistCount = watchlist.size,
                    watchedCount = history.size,
                    onEdit = { editOpen = true }
                )
                if (signedIn == null && (account.config.googleReady || account.config.emailReady)) {
                    Spacer(modifier = Modifier.height(12.dp))
                    com.example.ui.account.SignInRow { page = MePage.SIGN_IN }
                }
                Spacer(modifier = Modifier.height(14.dp))
                // Premium first, as a card of its own.
                if (com.example.ui.components.RemoteConsole.on(com.example.data.remote.AppSections.PREMIUM)) {
                    PremiumBanner(active = com.example.ui.components.PremiumState.isActive) { page = MePage.PREMIUM }
                    Spacer(modifier = Modifier.height(14.dp))
                }
                // Quick doors: Explore / Shorts / My List / Music, four small tiles in one row.
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (com.example.ui.components.RemoteConsole.on(com.example.data.remote.AppSections.EXPLORE)) CollectionTile(
                        title = "Explore",
                        subtitle = "Find titles",
                        icon = Icons.Rounded.Explore,
                        colors = listOf(Color(0xFF8B5CF6), Color(0xFF4C1D95)),
                        onClick = { onOpenTab("explore") },
                        modifier = Modifier.weight(1f)
                    )
                    if (com.example.ui.components.RemoteConsole.on(com.example.data.remote.AppSections.SHORTS)) CollectionTile(
                        title = "Shorts",
                        subtitle = "Quick clips",
                        icon = Icons.Rounded.PlayCircle,
                        colors = listOf(Color(0xFFFF4F8B), Color(0xFFB0124F)),
                        onClick = { onOpenTab("shorts") },
                        modifier = Modifier.weight(1f)
                    )
                    if (com.example.ui.components.RemoteConsole.on(com.example.data.remote.AppSections.MY_LIST)) CollectionTile(
                        title = "My List",
                        subtitle = if (watchlist.isEmpty()) "Save titles" else "${watchlist.size} saved",
                        icon = Icons.Rounded.Bookmarks,
                        colors = listOf(Color(0xFFFF9A3D), Color(0xFFC2410C)),
                        onClick = { onOpenTab("mylist") },
                        modifier = Modifier.weight(1f)
                    )
                    if (com.example.ui.components.RemoteConsole.on(com.example.data.remote.AppSections.MUSIC)) CollectionTile(
                        title = "Music",
                        subtitle = "Free songs",
                        icon = Icons.Rounded.MusicNote,
                        colors = listOf(Color(0xFF38BDF8), Color(0xFF1D4ED8)),
                        onClick = { page = MePage.MUSIC },
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(modifier = Modifier.height(14.dp))
                val downloadedCount = remember(page) {
                    DownloadStore.entries(context).count { it.state == com.example.ui.components.DownloadState.DONE }
                }
                MenuCard {
                    MenuRow(Icons.Rounded.Bookmarks, "Library", "My List (${watchlist.size})") { page = MePage.LIBRARY }
                    MenuDivider()
                    MenuRow(Icons.Rounded.History, "Watch history", "${history.size} watched") { page = MePage.HISTORY }
                    MenuDivider()
                    if (com.example.ui.components.RemoteConsole.on(com.example.data.remote.AppSections.DOWNLOADS)) {
                        MenuRow(Icons.Rounded.Download, "Downloads", "$downloadedCount downloaded") { page = MePage.DOWNLOADS }
                        MenuDivider()
                    }
                    if (com.example.ui.components.RemoteConsole.on(com.example.data.remote.AppSections.ADULT)) {
                        AdultMenuRow(
                            unlocked = AdultLock.sessionUnlocked && AdultLock.hasPin,
                            hasPin = AdultLock.hasPin,
                            onClick = openAdult
                        )
                        MenuDivider()
                    }
                    if (com.example.ui.components.RemoteConsole.on(com.example.data.remote.AppSections.FEEDBACK)) {
                        MenuRow(Icons.Rounded.Feedback, "Feedback & help", "Report a problem or request a title") { page = MePage.FEEDBACK }
                        MenuDivider()
                    }
                    if (com.example.ui.components.RemoteConsole.on(com.example.data.remote.AppSections.AI)) {
                        // Tap the row to chat; the switch shows or hides the floating Cinedor Ai bubble.
                        val bubbleOn = !com.example.ui.components.AiBubbleState.hidden
                        MenuRow(
                            Icons.Rounded.AutoAwesome,
                            "Cinedor Ai",
                            if (bubbleOn) "Bubble on" else "Bubble off",
                            trailing = {
                                Switch(
                                    checked = bubbleOn,
                                    onCheckedChange = { on -> com.example.ui.components.AiBubbleState.set(context, !on) },
                                    // Off must stay visible: a light thumb on a see-through track with a clear rim.
                                    colors = com.example.ui.components.cinedorSwitchColors(),
                                    modifier = Modifier.testTag("ai_bubble_switch")
                                )
                            }
                        ) { page = MePage.AI }
                        MenuDivider()
                    }
                    MenuRow(Icons.Rounded.Settings, "Settings", "Player, downloads & privacy") { page = MePage.SETTINGS }
                    MenuDivider()
                    MenuRow(Icons.Rounded.Info, "About", "Cinedor · version & info") { page = MePage.ABOUT }
                    val adminUnlocked = remember(page) {
                        context.getSharedPreferences("cinedor_admin", android.content.Context.MODE_PRIVATE)
                            .getBoolean("unlocked", false)
                    }
                    if (adminUnlocked) {
                        MenuDivider()
                        MenuRow(Icons.Rounded.AdminPanelSettings, "Cinedor Console", "Admin · popups, maintenance, updates") {
                            page = MePage.ADMIN
                        }
                    }
                }
            }

            MePage.LIBRARY -> {
                if (watchlist.isEmpty()) {
                    EmptyLibraryCard(
                        icon = Icons.Rounded.Bookmarks,
                        title = "Your List is Empty",
                        subtitle = "Tap + My List on any movie or series to save it here."
                    )
                } else {
                    watchlist.chunked(3).forEach { rowItems ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 5.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            rowItems.forEach { w ->
                                PosterCard(
                                    item = w.toMediaItem(),
                                    onClick = { onOpenMedia(w.toMediaItem()) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            repeat(3 - rowItems.size) { Spacer(modifier = Modifier.weight(1f)) }
                        }
                    }
                }
            }

            MePage.HISTORY -> HistoryPage(history, onResumeHistory, onRemoveHistory)

            MePage.DOWNLOADS -> DownloadsPage()

            MePage.SETTINGS -> SettingsPage(
                preferences = preferences,
                onUpdateLanguage = onUpdateLanguage,
                onUpdateSafeMode = guardedSafeMode,
                onLockNow = onUpdateSafeMode,
                onClearHistory = onClearHistory,
                onOpenAi = { page = MePage.AI }
            )

            MePage.ABOUT -> AboutPage(onOpenAdmin = { page = MePage.ADMIN })
            MePage.ADMIN -> AdminGate(onLeave = { page = MePage.HUB })
            MePage.FEEDBACK -> FeedbackPage()
            MePage.PREMIUM -> com.example.ui.components.PremiumPage()
            MePage.AI -> Unit
            MePage.ADULT -> Unit
            MePage.MUSIC -> Unit
            MePage.ACCOUNT -> com.example.ui.account.AccountPage(onSignedOut = { page = MePage.HUB })
            MePage.SIGN_IN -> Unit
        }
    }

    if (editOpen) {
        EditProfileSheet(onDismiss = { editOpen = false })
    }
}

@Composable
private fun ProfileCard(watchlistCount: Int, watchedCount: Int, onEdit: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .glassBubble(RoundedCornerShape(24.dp))
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ProfileAvatar(style = AppSettings.avatarStyle, name = AppSettings.profileName, size = 60.dp)
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = AppSettings.profileName,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold, fontSize = 22.sp),
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "$watchlistCount in My List · $watchedCount watched",
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                color = TextSecondary
            )
        }
        Row(
            modifier = Modifier
                .clip(CircleShape)
                .border(1.dp, ObsidianBorder, CircleShape)
                .clickable(onClick = onEdit)
                .padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.Edit, contentDescription = null, tint = TextPrimary, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(5.dp))
            Text("Edit", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold), color = TextPrimary)
        }
    }
}

@Composable
private fun MenuCard(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .glassBubble(RoundedCornerShape(24.dp))
            .padding(vertical = 4.dp)
    ) { content() }
}

@Composable
private fun MenuDivider() {
    HorizontalDivider(
        color = ObsidianBorder.copy(alpha = 0.7f),
        modifier = Modifier.padding(start = 65.dp, end = 16.dp)
    )
}

@Composable
private fun MenuRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    trailing: (@Composable () -> Unit)? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        MenuIcon(icon)
        Spacer(modifier = Modifier.width(13.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, fontSize = 15.sp), color = TextPrimary)
            Text(subtitle, style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp), color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (trailing != null) trailing()
        else Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = TextMuted)
    }
}

/** The round-cornered icon of a menu row, lit in the theme colour. */
@Composable
private fun MenuIcon(icon: ImageVector) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(shape)
            .background(Brush.linearGradient(listOf(CinetorRed.copy(alpha = 0.32f), CinetorRedSoft)))
            .border(1.dp, CinetorRed.copy(alpha = 0.28f), shape),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, tint = lerp(CinetorRed, Color.White, 0.25f), modifier = Modifier.size(20.dp))
    }
}

/** Go Premium as a golden card at the top of Me. */
@Composable
private fun PremiumBanner(active: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(24.dp)
    val gold = listOf(Color(0xFFFFD86B), Color(0xFFF5A524), Color(0xFFC9731A))
    Row(
        modifier = Modifier
            .padding(horizontal = 16.dp)
            .fillMaxWidth()
            .clip(shape)
            .background(Brush.linearGradient(listOf(Color(0xFF3A2A12), Color(0xFF1E160C))))
            .border(1.2.dp, Brush.linearGradient(gold.map { it.copy(alpha = 0.8f) }), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .testTag("me_premium_banner"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(Brush.linearGradient(gold)),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Rounded.WorkspacePremium, contentDescription = null, tint = Color(0xFF3A2405), modifier = Modifier.size(28.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                if (active) "Premium · active" else "Go Premium",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold, fontSize = 18.sp),
                color = Color(0xFFFFE3A3)
            )
            Text(
                if (active) "No ads · thank you!" else "Remove ads · redeem a code",
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                color = Color(0xFFFFE3A3).copy(alpha = 0.75f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            if (active) "View" else "Upgrade",
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.ExtraBold, fontSize = 13.sp),
            color = Color(0xFF3A2405),
            modifier = Modifier
                .clip(CircleShape)
                .background(Brush.horizontalGradient(gold))
                .padding(horizontal = 14.dp, vertical = 8.dp)
        )
    }
}

@Composable
private fun ConfirmDialog(title: String, body: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(body) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirm, color = CinetorRed) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = TextSecondary) } },
        containerColor = ObsidianCard
    )
}

// ---------------------------------------------------------------------------
// Edit profile sheet
// ---------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditProfileSheet(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var name by remember { mutableStateOf(AppSettings.profileName) }
    var style by remember { mutableIntStateOf(AppSettings.avatarStyle) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = SheetBg,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ProfileAvatar(style = style, name = name, size = 58.dp)
                Spacer(modifier = Modifier.width(14.dp))
                Text(
                    "Edit profile",
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold, fontSize = 22.sp),
                    color = TextPrimary,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = {
                    AppSettings.setProfile(context, name, style)
                    onDismiss()
                }) {
                    Text("Save", color = CinetorRed, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(24) },
                label = { Text("Display name") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = CinetorRed,
                    focusedLabelColor = CinetorRed,
                    cursorColor = CinetorRed,
                    unfocusedBorderColor = ObsidianBorder,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary
                ),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(18.dp))
            Text("Choose an avatar", style = MaterialTheme.typography.labelLarge, color = TextSecondary)
            Spacer(modifier = Modifier.height(10.dp))
            AvatarShapes.indices.chunked(4).forEach { rowIdx ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    rowIdx.forEach { i ->
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(18.dp))
                                .background(if (style == i) CinetorRedSoft else Color.Transparent)
                                .border(
                                    2.dp,
                                    if (style == i) CinetorRed else Color.Transparent,
                                    RoundedCornerShape(18.dp)
                                )
                                .clickable { style = i }
                                .padding(8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            ProfileAvatar(style = i, name = name, size = 58.dp)
                        }
                    }
                    repeat(4 - rowIdx.size) { Spacer(modifier = Modifier.weight(1f)) }
                }
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Watch history page
// ---------------------------------------------------------------------------

@Composable
private fun HistoryPage(
    history: List<WatchHistoryItem>,
    onResume: (WatchHistoryItem) -> Unit,
    onRemove: (String) -> Unit
) {
    if (history.isEmpty()) {
        EmptyLibraryCard(
            icon = Icons.Rounded.History,
            title = "No Watch History Yet",
            subtitle = "Start playing anything and your progress is saved here."
        )
        return
    }
    val now = System.currentTimeMillis()
    val day = 24L * 60 * 60 * 1000
    val groups = history.sortedByDescending { it.updatedAtMillis }.groupBy {
        val age = now - it.updatedAtMillis
        when {
            age < day -> "Today"
            age < 7 * day -> "This week"
            else -> "Earlier"
        }
    }
    listOf("Today", "This week", "Earlier").forEach { label ->
        val items = groups[label].orEmpty()
        if (items.isEmpty()) return@forEach
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, fontSize = 15.sp),
            color = TextSecondary,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
        )
        items.forEach { entry -> HistoryRow(entry, onResume, onRemove) }
    }
}

@Composable
private fun HistoryRow(entry: WatchHistoryItem, onResume: (WatchHistoryItem) -> Unit, onRemove: (String) -> Unit) {
    var menuOpen by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 5.dp)
            .glassBubble(RoundedCornerShape(20.dp))
            .clickable { onResume(entry) }
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(118.dp)
                .height(68.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(ObsidianSurfaceVariant)
        ) {
            AsyncImage(
                model = entry.posterUrl,
                contentDescription = entry.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .height(3.dp)
                    .background(Color.Black.copy(alpha = 0.3f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(entry.progressFraction.coerceIn(0.04f, 1f))
                        .height(3.dp)
                        .background(CinetorRed)
                )
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = entry.title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, fontSize = 15.sp),
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val isSeries = entry.mediaType != com.example.data.model.MediaCategoryType.MOVIE.wireValue
            val ago = DateUtils.getRelativeTimeSpanString(
                entry.updatedAtMillis,
                System.currentTimeMillis(),
                DateUtils.MINUTE_IN_MILLIS,
                DateUtils.FORMAT_ABBREV_RELATIVE
            ).toString()
            Text(
                text = if (isSeries) "S${entry.season} · E${entry.episode} · $ago" else ago,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                color = TextSecondary
            )
        }
        Box {
            IconButton(onClick = { menuOpen = true }) {
                Icon(Icons.Rounded.MoreVert, contentDescription = "More", tint = TextSecondary)
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text("Resume") },
                    leadingIcon = { Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = CinetorRed) },
                    onClick = { menuOpen = false; onResume(entry) }
                )
                DropdownMenuItem(
                    text = { Text("Remove") },
                    leadingIcon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = TextSecondary) },
                    onClick = { menuOpen = false; onRemove(entry.id) }
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Settings page
// ---------------------------------------------------------------------------

@Composable
private fun SettingsCard(title: String, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .glassBubble(RoundedCornerShape(22.dp))
            .padding(16.dp)
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold, fontSize = 17.sp), color = TextPrimary)
        Spacer(modifier = Modifier.height(10.dp))
        content()
    }
}

@Composable
private fun SettingSwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onChange(!checked) }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp), color = TextPrimary)
            Text(subtitle, style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp), color = TextSecondary)
        }
        Spacer(modifier = Modifier.width(10.dp))
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = com.example.ui.components.cinedorSwitchColors()
        )
    }
}

@Composable
private fun SettingLinkRow(title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp), color = TextPrimary)
            Text(subtitle, style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp), color = TextSecondary)
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = TextMuted)
    }
}

@Composable
private fun SmallChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .height(32.dp)
            .clip(CircleShape)
            .background(if (selected) CinetorRed else ObsidianCard)
            .border(1.dp, if (selected) CinetorRed else ObsidianBorder, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                fontSize = 13.sp
            ),
            color = if (selected) OnAccent else TextPrimary
        )
    }
}

@OptIn(ExperimentalCoilApi::class)
@Composable
private fun SettingsPage(
    preferences: UserPreferences,
    onUpdateLanguage: (ContentLanguage) -> Unit,
    onUpdateSafeMode: (Boolean) -> Unit,
    onLockNow: (Boolean) -> Unit,
    onClearHistory: () -> Unit,
    onOpenAi: () -> Unit = {}
) {
    val context = LocalContext.current
    var confirmClearHistory by remember { mutableStateOf(false) }
    var confirmReset by remember { mutableStateOf(false) }
    var confirmClearImages by remember { mutableStateOf(false) }
    var storageTick by remember { mutableIntStateOf(0) }
    val downloadsSize = remember(storageTick) { downloadedBytes(context) }
    val cacheSize = remember(storageTick) {
        runCatching { context.imageLoader.diskCache?.size ?: 0L }.getOrDefault(0L)
    }

    SettingsCard("Internet speed") {
        com.example.ui.components.NetSpeedCard()
    }

    SettingsCard("Network & DNS Bypass") {
        Text("In-app DNS bypass", style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp), color = TextPrimary)
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            com.example.data.remote.SmartDns.Mode.entries.forEach { m ->
                SmallChip(m.label, AppSettings.dnsMode == m) { AppSettings.setDns(context, m) }
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            "Wi-Fi বা ISP কোনো লাইভ টিভি / ভিডিও সার্ভার ব্লক করলে DNS-over-HTTPS দিয়ে চুপচাপ পাশ কাটিয়ে যায়। " +
                "Auto সবচেয়ে দ্রুত provider নিজেই বেছে নেয়। কোনো চ্যানেল না চললে অন্য একটা দিয়ে দেখুন।",
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
            color = TextSecondary
        )
    }

    SettingsCard("Appearance") {
        CinedorPalettes.chunked(3).forEach { rowList ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                rowList.forEach { pal ->
                    val idx = CinedorPalettes.indexOf(pal)
                    ThemePreviewCard(
                        palette = pal,
                        selected = AppSettings.themeIndex == idx,
                        onClick = { AppSettings.setTheme(context, idx) },
                        modifier = Modifier.weight(1f)
                    )
                }
                repeat(3 - rowList.size) { Spacer(modifier = Modifier.weight(1f)) }
            }
            Spacer(modifier = Modifier.height(10.dp))
        }
        val cur = CinedorPalettes[AppSettings.themeIndex]
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .glassBubble(RoundedCornerShape(14.dp))
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(cur.name, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = TextPrimary)
                    Spacer(modifier = Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(CinetorRedSoft)
                            .padding(horizontal = 7.dp, vertical = 1.dp)
                    ) {
                        Text(
                            if (cur.isDark) "Dark" else "Light",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = CinetorRed
                        )
                    }
                }
                Text(cur.description, style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp), color = TextSecondary)
            }
        }
        if (com.example.ui.components.WinterSnow.allowed) {
            Spacer(modifier = Modifier.height(4.dp))
            SettingSwitchRow(
                title = "Winter snow",
                subtitle = "Snow falls on Home in your theme's colour. It rests while battery saver is on.",
                checked = AppSettings.snowOn,
                onChange = { AppSettings.setSnow(context, it) }
            )
        }
    }

    SettingsCard("Player") {
        Text("Double-tap skip", style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp), color = TextPrimary)
        Spacer(modifier = Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(5, 10, 15, 30).forEach { sec ->
                SmallChip("${sec}s", AppSettings.doubleTapSkipSec == sec) { AppSettings.setSkip(context, sec) }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        HorizontalDivider(color = ObsidianBorder.copy(alpha = 0.7f))
        SettingSwitchRow(
            title = "Hold for 2× speed",
            subtitle = "Press and hold the video to play at 2× speed",
            checked = AppSettings.holdFor2x,
            onChange = { AppSettings.setHold2x(context, it) }
        )
        HorizontalDivider(color = ObsidianBorder.copy(alpha = 0.7f))
        SettingSwitchRow(
            title = "Floating Mini-Player / PiP",
            subtitle = "Keep video playing in a small floating window when you leave the app",
            checked = AppSettings.pipEnabled,
            onChange = { AppSettings.setPip(context, it) }
        )
        HorizontalDivider(color = ObsidianBorder.copy(alpha = 0.7f))
        SettingSwitchRow(
            title = "Quick access notification",
            subtitle = "Silent notification with Top 10 Movies and Search buttons",
            checked = com.example.ui.components.QuickAccessNotification.enabled,
            onChange = { com.example.ui.components.QuickAccessNotification.setEnabled(context, it) }
        )
        HorizontalDivider(color = ObsidianBorder.copy(alpha = 0.7f))
        Spacer(modifier = Modifier.height(8.dp))
        Text("Subtitle size", style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp), color = TextPrimary)
        Spacer(modifier = Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Small", "Normal", "Large", "XL").forEachIndexed { i, lbl ->
                SmallChip(lbl, AppSettings.subtitleSize == i) { AppSettings.setSubtitleSize(context, i) }
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        Text("Subtitle position", style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp), color = TextPrimary)
        Spacer(modifier = Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppSettings.subtitlePositionLabels.forEachIndexed { i, lbl ->
                SmallChip(lbl, AppSettings.subtitlePosition == i) { AppSettings.setSubtitlePosition(context, i) }
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        SettingSwitchRow(
            title = "Subtitle background",
            subtitle = "Dark box behind subtitles for easier reading",
            checked = AppSettings.subtitleBackground,
            onChange = { AppSettings.setSubtitleBackground(context, it) }
        )
    }

    SettingsCard("Downloads") {
        SettingSwitchRow(
            title = "Download on Wi-Fi only",
            subtitle = "New downloads wait for Wi-Fi instead of using mobile data",
            checked = AppSettings.wifiOnlyDownloads,
            onChange = { AppSettings.setWifiOnly(context, it) }
        )
        HorizontalDivider(color = ObsidianBorder.copy(alpha = 0.7f))
        Column(modifier = Modifier.padding(vertical = 10.dp)) {
            Text("Downloaded media storage", style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp), color = TextPrimary)
            Text(
                "${Formatter.formatShortFileSize(context, downloadsSize)} used by Cinedor",
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                color = TextSecondary
            )
        }
        HorizontalDivider(color = ObsidianBorder.copy(alpha = 0.7f))
        Column(modifier = Modifier.padding(vertical = 10.dp)) {
            Text("Download folder", style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp), color = TextPrimary)
            Text("Internal storage (app)", style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp), color = TextSecondary)
        }
    }

    SettingsCard("Content & Privacy") {
        // 18+ titles only appear inside the PIN-locked 18+ Zone (Me page), never elsewhere.
        if (AdultLock.hasPin) {
            var pinFlow by remember { mutableStateOf<String?>(null) }
            SettingLinkRow("Change 18+ PIN", "Enter your current PIN, then choose a new one") { pinFlow = "change_verify" }
            HorizontalDivider(color = ObsidianBorder.copy(alpha = 0.7f))
            SettingLinkRow("Remove 18+ PIN", "Deletes the PIN (you will set a new one next time)") { pinFlow = "remove_verify" }
            when (pinFlow) {
                "change_verify" -> AdultPinDialog(
                    mode = PinMode.VERIFY,
                    title = "Current PIN",
                    onSuccess = { pinFlow = "change_new" },
                    onDismiss = { pinFlow = null }
                )
                "change_new" -> AdultPinDialog(
                    mode = PinMode.CREATE,
                    title = "New PIN",
                    onSuccess = {
                        pinFlow = null
                        Toast.makeText(context, "PIN changed", Toast.LENGTH_SHORT).show()
                    },
                    onDismiss = { pinFlow = null }
                )
                "remove_verify" -> AdultPinDialog(
                    mode = PinMode.VERIFY,
                    title = "Remove PIN",
                    onSuccess = {
                        pinFlow = null
                        AdultLock.removePin(context)
                        onLockNow(true)
                        Toast.makeText(context, "PIN removed", Toast.LENGTH_SHORT).show()
                    },
                    onDismiss = { pinFlow = null }
                )
            }
        }
        HorizontalDivider(color = ObsidianBorder.copy(alpha = 0.7f))
        Spacer(modifier = Modifier.height(8.dp))
        Text("Preferred language", style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp), color = TextPrimary)
        Spacer(modifier = Modifier.height(8.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(end = 8.dp)) {
            items(ContentLanguage.entries) { lang ->
                SmallChip(lang.label, preferences.language == lang) { onUpdateLanguage(lang) }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        HorizontalDivider(color = ObsidianBorder.copy(alpha = 0.7f))
        SettingLinkRow("Clear watch history", "Remove Continue Watching and saved playback positions") {
            confirmClearHistory = true
        }
        HorizontalDivider(color = ObsidianBorder.copy(alpha = 0.7f))
        SettingLinkRow(
            "Clear image cache",
            "Artwork cache · ${Formatter.formatShortFileSize(context, cacheSize)} used"
        ) {
            confirmClearImages = true
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .glassBubble(RoundedCornerShape(22.dp))
            .clickable { confirmReset = true }
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(CinetorRedSoft),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Rounded.Refresh, contentDescription = null, tint = CinetorRed, modifier = Modifier.size(20.dp))
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column {
            Text("Reset settings", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, fontSize = 15.sp), color = CinetorRed)
            Text(
                "Restore theme, player and download preferences to default. History and My List are kept.",
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                color = TextSecondary
            )
        }
    }

    if (confirmClearHistory) {
        ConfirmDialog(
            title = "Clear watch history?",
            body = "Continue Watching and saved positions will be removed.",
            confirm = "Clear",
            onConfirm = { onClearHistory(); confirmClearHistory = false },
            onDismiss = { confirmClearHistory = false }
        )
    }
    if (confirmClearImages) {
        ConfirmDialog(
            title = "Clear image cache?",
            body = "Saved posters and pictures (${Formatter.formatShortFileSize(context, cacheSize)}) will be removed. They load again when you open a page.",
            confirm = "Clear",
            onConfirm = {
                runCatching {
                    context.imageLoader.memoryCache?.clear()
                    context.imageLoader.diskCache?.clear()
                }
                storageTick++
                confirmClearImages = false
                Toast.makeText(context, "Image cache cleared", Toast.LENGTH_SHORT).show()
            },
            onDismiss = { confirmClearImages = false }
        )
    }
    if (confirmReset) {
        ConfirmDialog(
            title = "Reset settings?",
            body = "Theme, player and download preferences go back to default.",
            confirm = "Reset",
            onConfirm = {
                AppSettings.reset(context)
                confirmReset = false
                Toast.makeText(context, "Settings reset", Toast.LENGTH_SHORT).show()
            },
            onDismiss = { confirmReset = false }
        )
    }
}

// ---------------------------------------------------------------------------
// About page
// ---------------------------------------------------------------------------

@Composable
private fun AboutPage(onOpenAdmin: () -> Unit = {}) {
    var versionTaps by remember { mutableIntStateOf(0) }
    val context = LocalContext.current
    val version = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "1.0"
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .glassBubble(RoundedCornerShape(24.dp))
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        androidx.compose.foundation.Image(
            painter = androidx.compose.ui.res.painterResource(id = com.example.R.drawable.cinedor_logo),
            contentDescription = "Cinedor",
            modifier = Modifier.size(64.dp)
        )
        Spacer(modifier = Modifier.height(10.dp))
        Text("Cinedor", style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold), color = TextPrimary)
        Text(
            "Version $version",
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .clickable {
                    // Tap the version 7 times to open the admin Console.
                    versionTaps++
                    if (versionTaps >= 7) {
                        versionTaps = 0
                        context.getSharedPreferences("cinedor_admin", android.content.Context.MODE_PRIVATE)
                            .edit().putBoolean("unlocked", true).apply()
                        onOpenAdmin()
                    }
                }
                .padding(4.dp)
        )
        Spacer(modifier = Modifier.height(12.dp))
        var checkingUpdate by remember { mutableStateOf(false) }
        Spacer(modifier = Modifier.height(10.dp))
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(CinetorRed)
                .clickable(enabled = !checkingUpdate) { checkingUpdate = true }
                .padding(horizontal = 18.dp, vertical = 9.dp)
        ) {
            Text(
                if (checkingUpdate) "Checking…" else "Check for updates",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = OnAccent
            )
        }
        if (checkingUpdate) {
            com.example.ui.components.AppUpdatePrompt(manualCheck = true, onFinished = { checkingUpdate = false })
        }
        Text(
            "Movies, series, anime, dramas and live sports in one place. Download in any quality and watch offline.",
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
            color = TextSecondary,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
    }
    Spacer(modifier = Modifier.height(14.dp))
    CommunityLinksCard()
}

/**
 * "Join the Cinedor family": Telegram channel & group, Facebook page & group.
 * The links come from the Admin panel (config "social"); built-in links are used until then.
 */
@Composable
private fun CommunityLinksCard() {
    val context = LocalContext.current
    val social = com.example.ui.components.RemoteConsole.config?.social ?: com.example.data.remote.SocialLinks()
    val telegram = Color(0xFF229ED9)
    val facebook = Color(0xFF1877F2)
    fun open(url: String) {
        runCatching {
            context.startActivity(
                android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .glassBubble(RoundedCornerShape(24.dp))
            .padding(18.dp)
    ) {
        Text("Join the Cinedor family", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold), color = TextPrimary)
        Text(
            "New movies, updates and requests first — follow us.",
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
            modifier = Modifier.padding(top = 2.dp, bottom = 12.dp)
        )
        CommunityRow("Telegram Channel", "Updates & new uploads", com.example.R.drawable.ic_brand_telegram, telegram) { open(social.telegramChannel) }
        Spacer(modifier = Modifier.height(10.dp))
        CommunityRow("Telegram Group", "Chat, requests & help", com.example.R.drawable.ic_brand_telegram, telegram) { open(social.telegramGroup) }
        Spacer(modifier = Modifier.height(10.dp))
        CommunityRow("Facebook Page", "Follow Cinedor", com.example.R.drawable.ic_brand_facebook, facebook) { open(social.facebookPage) }
        Spacer(modifier = Modifier.height(10.dp))
        CommunityRow("Facebook Group", "Join the community", com.example.R.drawable.ic_brand_facebook, facebook) { open(social.facebookGroup) }
    }
}

@Composable
private fun CommunityRow(title: String, subtitle: String, logo: Int, color: Color, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(color.copy(alpha = 0.12f))
            .border(1.dp, color.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // The real Telegram / Facebook logo.
        androidx.compose.foundation.Image(
            painter = androidx.compose.ui.res.painterResource(logo),
            contentDescription = null,
            modifier = Modifier.size(40.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = TextPrimary)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        }
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(color)
                .padding(horizontal = 14.dp, vertical = 6.dp)
        ) {
            Text("Join", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
        }
    }
}


@Composable
internal fun ThemePreviewCard(
    palette: com.example.ui.theme.CinedorPalette,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .border(2.dp, if (selected) palette.accent else ObsidianBorder, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .background(palette.background)
                .padding(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.7f)
                    .height(6.dp)
                    .clip(CircleShape)
                    .background(palette.textPrimary.copy(alpha = 0.8f))
            )
            Spacer(modifier = Modifier.height(5.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.45f)
                    .height(6.dp)
                    .clip(CircleShape)
                    .background(palette.textSecondary.copy(alpha = 0.6f))
            )
            Spacer(modifier = Modifier.weight(1f))
            Row(verticalAlignment = Alignment.CenterVertically) {
                listOf(palette.surfaceVariant, palette.border, palette.accent).forEach { c ->
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(c)
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                }
                Spacer(modifier = Modifier.weight(1f))
                Box(
                    modifier = Modifier
                        .width(22.dp)
                        .height(9.dp)
                        .clip(CircleShape)
                        .background(palette.accent)
                )
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(palette.surface)
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (selected) {
                Icon(
                    androidx.compose.material.icons.Icons.Rounded.Check,
                    contentDescription = null,
                    tint = palette.accent,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(3.dp))
            }
            Text(
                text = palette.name,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, fontSize = 12.sp),
                color = palette.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}


@Composable
private fun AdultMenuRow(unlocked: Boolean, hasPin: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        MenuIcon(if (unlocked) Icons.Rounded.LockOpen else Icons.Rounded.Lock)
        Spacer(modifier = Modifier.width(13.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                "18+ Zone",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, fontSize = 15.sp),
                color = TextPrimary
            )
            Text(
                text = when {
                    unlocked -> "Unlocked · tap to open"
                    hasPin -> "Locked with PIN · tap to open"
                    else -> "Set a PIN to open the 18+ section"
                },
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                color = if (unlocked) CinetorRed else TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(CinetorRed)
                .padding(horizontal = 8.dp, vertical = 3.dp)
        ) {
            Text("18+", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Black), color = OnAccent)
        }
        Spacer(modifier = Modifier.width(6.dp))
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = TextMuted)
    }
}


@Composable
private fun CollectionTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    colors: List<Color>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .height(84.dp)
            .shadow(5.dp, RoundedCornerShape(18.dp), spotColor = colors.first())
            .clip(RoundedCornerShape(18.dp))
            .background(Brush.linearGradient(colors))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.22f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
        }
        Spacer(modifier = Modifier.weight(1f))
        Text(
            title,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold, fontSize = 14.sp),
            color = Color.White,
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
        )
        Text(
            subtitle,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
            color = Color.White.copy(alpha = 0.85f),
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
        )
    }
}


@Composable
private fun CollectionChip(
    title: String,
    icon: ImageVector,
    colors: List<Color>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .height(40.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(Brush.linearGradient(colors.map { it.copy(alpha = 0.30f) }))
            .border(1.dp, colors.first().copy(alpha = 0.55f), RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(title, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold), color = Color.White, maxLines = 1)
    }
}

/** The admin Console needs its own PIN and refuses rooted / hooked / debugged phones. */
@Composable
private fun AdminGate(onLeave: () -> Unit) {
    val context = LocalContext.current
    val safe = remember { com.example.ui.components.AppSecurity.safeForAdmin() }
    if (!safe) {
        EmptyLibraryCard(
            icon = Icons.Rounded.AdminPanelSettings,
            title = "Console blocked on this phone",
            subtitle = "For security the admin Console doesn't open on rooted phones or when hacking tools are running."
        )
        return
    }
    if (!com.example.ui.components.AdminLock.sessionUnlocked) {
        com.example.ui.components.AdultPinDialog(
            mode = if (com.example.ui.components.AdminLock.hasPin) PinMode.VERIFY else PinMode.CREATE,
            title = "Console PIN",
            onSuccess = { },
            onDismiss = onLeave,
            store = com.example.ui.components.AdminLock,
            createHint = "Create a 4-digit PIN to protect the admin Console"
        )
        return
    }
    // Screenshots are allowed here (the admin asked for it), so no SecureScreen().
    AdminConsoleScreen()
}
