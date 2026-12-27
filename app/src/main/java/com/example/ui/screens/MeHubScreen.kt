package com.example.ui.screens

import com.example.ui.components.glassBubble
import com.example.ui.components.glassBackground
import android.text.format.DateUtils
import com.example.i18n.Toast
import androidx.activity.compose.BackHandler
import com.example.ui.components.AdultLock
import com.example.ui.components.AdultPinDialog
import com.example.ui.components.PinMode
import com.example.ui.components.rememberGuardedSafeModeToggle
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Check
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import com.example.i18n.Text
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
import coil.compose.AsyncImage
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
import com.example.ui.theme.SheetBg
import com.example.ui.theme.CinetorRedDark
import com.example.ui.theme.AccentBright
import com.example.ui.theme.CinetorBlush
import com.example.ui.theme.CinetorRed
import com.example.ui.theme.CinetorRedSoft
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
    posters: List<String> = emptyList(),
    /** Wide film pictures for the Settings page. */
    wideArt: List<String> = emptyList()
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
    // Kept here, so coming back from a page lands on the row it was opened from.
    val hubScroll = rememberScrollState()

    BackHandler(enabled = page != MePage.HUB) { page = MePage.HUB }

    // 18+ Zone: asks for the PIN (or to create one) every time the app has been restarted.
    var adultPin by remember { mutableStateOf<PinMode?>(null) }
    adultPin?.let { mode ->
        AdultPinDialog(
            mode = mode,
            title = if (mode == PinMode.CREATE) "Set 18+ PIN" else "18+ Zone",
            fingerprint = true,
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

    // Every page below refreshes the same way: the Admin's settings, Premium and the account's lists.
    val again = com.example.ui.components.rememberRefresher { com.example.ui.components.refreshMine(context) }
    val barTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    if (page == MePage.PREMIUM) {
        com.example.ui.components.PullRefresh(again, Modifier.fillMaxSize(), top = barTop) {
            com.example.ui.card.PremiumScreen(posters, onBack = { page = MePage.HUB }, bottom = 104.dp)
        }
        return
    }

    // Settings has its own pages, with a film picture on top.
    if (page == MePage.SETTINGS) {
        com.example.ui.components.PullRefresh(again, Modifier.fillMaxSize(), top = barTop) {
        SettingsScreen(
            preferences = preferences,
            onBack = { page = MePage.HUB },
            onUpdateLanguage = onUpdateLanguage,
            onLockNow = onUpdateSafeMode,
            onClearHistory = onClearHistory,
            modifier = modifier,
            wide = wideArt,
            tall = posters
        )
        }
        return
    }

    if (page == MePage.HUB) {
        val downloaded = remember(page) {
            DownloadStore.entries(context).count { it.state == com.example.ui.components.DownloadState.DONE }
        }
        val adminUnlocked = remember(page) {
            context.getSharedPreferences("cinedor_admin", android.content.Context.MODE_PRIVATE).getBoolean("unlocked", false)
        }
        MeHome(
            history = history,
            listCount = watchlist.size,
            downloads = downloaded,
            pics = mePictures(history, posters, wideArt),
            console = adminUnlocked,
            scroll = hubScroll,
            doors = MeDoors(
                edit = { editOpen = true }, account = { page = MePage.ACCOUNT }, signIn = { page = MePage.SIGN_IN },
                premium = { page = MePage.PREMIUM }, resume = onResumeHistory, tab = onOpenTab, music = { page = MePage.MUSIC },
                library = { page = MePage.LIBRARY }, history = { page = MePage.HISTORY }, downloads = { page = MePage.DOWNLOADS },
                adult = openAdult, ai = { page = MePage.AI }, settings = { page = MePage.SETTINGS },
                feedback = { page = MePage.FEEDBACK }, about = { page = MePage.ABOUT }, console = { page = MePage.ADMIN },
                kids = { com.example.kids.KidsMode.enter(context) }
            ),
            modifier = modifier
        )
        if (editOpen) EditProfileSheet(onDismiss = { editOpen = false })
        return
    }

    // The Console is left alone: a refresh there would throw away what is being typed.
    com.example.ui.components.PullRefresh(again.on, { if (page != MePage.ADMIN) again.start() }, Modifier.fillMaxSize(), top = barTop) {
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
            IconButton(onClick = { page = MePage.HUB }) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = TextPrimary)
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
            MePage.HUB -> Unit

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

            MePage.SETTINGS -> Unit

            MePage.ABOUT -> AboutPage(onOpenAdmin = { page = MePage.ADMIN })
            MePage.ADMIN -> AdminGate(onLeave = { page = MePage.HUB })
            MePage.FEEDBACK -> FeedbackPage()
            MePage.PREMIUM -> Unit
            MePage.AI -> Unit
            MePage.ADULT -> Unit
            MePage.MUSIC -> Unit
            MePage.ACCOUNT -> com.example.ui.account.AccountPage(onSignedOut = { page = MePage.HUB })
            MePage.SIGN_IN -> Unit
        }
    }
    }
}

@Composable
internal fun ConfirmDialog(title: String, body: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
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
            androidx.compose.material3.Text(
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
