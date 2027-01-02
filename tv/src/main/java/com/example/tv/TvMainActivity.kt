package com.example.tv

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.tv.ui.CatalogScreen
import com.example.tv.ui.CinedorTvTheme
import com.example.tv.ui.DetailScreen
import com.example.tv.ui.HomeScreen
import com.example.tv.ui.LiveTvScreen
import com.example.tv.ui.MyListScreen
import com.example.tv.ui.PlayerScreen
import com.example.tv.ui.SearchScreen
import com.example.tv.ui.SettingsScreen
import com.example.tv.ui.TvButton
import com.example.tv.ui.TvColors
import com.example.tv.ui.TvIcons
import com.example.tv.ui.focusRing
import com.example.tv.ui.glass
import com.example.tv.ui.redGlass
import com.example.tv.ui.redGlow
import com.example.tv.ui.tvLights
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import kotlin.math.roundToInt
import androidx.compose.foundation.shape.CircleShape
import com.example.tv.ui.focusSoon
import kotlinx.coroutines.launch

enum class TvTab(val label: String, val icon: ImageVector, val catalogKind: String? = null) {
    HOME("Home", TvIcons.Home),
    SEARCH("Search", TvIcons.Search),
    MOVIES("Movies", TvIcons.Movies, "movies"),
    SERIES("Series", TvIcons.Series, "tv"),
    ANIME("Anime", TvIcons.Anime, "anime"),
    LIVE("Live TV", TvIcons.Live),
    MY_LIST("My List", TvIcons.Bookmark),
    SETTINGS("Settings", TvIcons.Settings)
}

class TvMainActivity : ComponentActivity() {
    private val vm: TvViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        com.example.tv.ui.TvLook.load(this)
        setContent {
            CinedorTvTheme {
                // Sizes follow the window: TV, TV box, tablet, laptop/PC window or a small phone-size window.
                androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
                    androidx.compose.runtime.CompositionLocalProvider(
                        com.example.tv.ui.LocalTvDims provides com.example.tv.ui.tvDimsFor(maxWidth, maxHeight)
                    ) { com.example.tv.ui.TvScrollMargins { TvRoot(vm) } }
                }
            }
        }
    }

    // "Play on TV" from the phone app: listens on the Wi-Fi while Cinedor TV is on screen.
    override fun onStart() {
        super.onStart()
        LanReceiver.onCast = { vm.playCast(it) }
        vm.onScreen(true)
        LanReceiver.start(this, "Cinedor TV · " + (android.os.Build.MODEL ?: "TV"))
    }

    override fun onResume() {
        super.onResume()
        // Back from the TV's settings with the switch on: straight on to the installer.
        if (vm.updater.recheck()) vm.updater.install(this)
    }

    override fun onStop() {
        vm.onScreen(false)
        LanReceiver.stop()
        LanReceiver.onCast = null
        super.onStop()
    }

    private val usedKeys = HashSet<Int>()

    /** Live TV: channel keys, up/down and number keys are handled here, before the video view sees them. */
    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        // Keyboards (laptop, PC, keyboard on a TV box): Esc works like the remote's Back.
        if (event.keyCode == android.view.KeyEvent.KEYCODE_ESCAPE) {
            if (event.action == android.view.KeyEvent.ACTION_UP) onBackPressedDispatcher.onBackPressed()
            return true
        }
        when (event.action) {
            android.view.KeyEvent.ACTION_DOWN -> if (event.repeatCount == 0 && vm.onPlayerKey(event.keyCode)) {
                usedKeys.add(event.keyCode)
                return true
            }
            android.view.KeyEvent.ACTION_UP -> if (usedKeys.remove(event.keyCode)) return true
        }
        return super.dispatchKeyEvent(event)
    }
}

@Composable
private fun TvRoot(vm: TvViewModel) {
    val console by vm.console.collectAsStateWithLifecycle()
    val player by vm.player.collectAsStateWithLifecycle()
    val detail by vm.detail.collectAsStateWithLifecycle()
    val history by vm.history.collectAsStateWithLifecycle()
    val watchlist by vm.watchlist.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(TvTab.HOME) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val noticePrefs = androidx.compose.runtime.remember { context.getSharedPreferences("cinedor_tv_console", android.content.Context.MODE_PRIVATE) }
    var dismissedNotice by rememberSaveable { mutableStateOf(noticePrefs.getString("announcement_id", null)) }

    val update by vm.updater.update.collectAsStateWithLifecycle()
    val updateStep by vm.updater.step.collectAsStateWithLifecycle()
    val updateHidden by vm.updateHidden.collectAsStateWithLifecycle()
    val offer = update != null && !updateHidden
    // Downloaded while hidden: ask again, now to install.
    LaunchedEffect(updateStep is UpdateStep.Ready) { if (updateStep is UpdateStep.Ready) vm.updateHidden.value = false }
    val updatePage: @Composable (Boolean) -> Unit = { forced ->
        com.example.tv.ui.UpdateScreen(
            update!!, updateStep, BuildConfig.VERSION_NAME, onUpdate = { vm.downloadUpdate() },
            onAllow = { vm.updater.askPermission(context) }, onInstall = { vm.updater.install(context) },
            onLater = if (forced) null else ({ vm.updateHidden.value = true }),
            site = console?.updateUrl.orEmpty().ifBlank { "https://cinedor.vercel.app" }
        )
    }

    val savedLists = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    var openedFrom by androidx.compose.runtime.remember { mutableStateOf<String?>(null) }
    Box(Modifier.fillMaxSize().background(TvColors.Background)) {
        val cfg = console
        // The Admin panel's "Winter snow" switch is for the TV app too.
        val snow = cfg?.sectionOn(com.example.data.remote.AppSections.SNOW) ?: true
        when {
            // Admin panel: maintenance switch and forced update apply to the TV app too.
            cfg != null && cfg.maintenanceOn -> FullNotice(
                title = "Under maintenance",
                message = cfg.maintenanceMessage.ifBlank { "Cinedor is under maintenance. Please come back in a little while." }
            )
            cfg != null && cfg.minVersionCode > BuildConfig.VERSION_CODE -> if (update != null) updatePage(true) else FullNotice(
                title = "Update needed",
                message = "A newer Cinedor TV is available. Please install the latest version to keep watching."
            )
            player != null -> {
                val channelInput by vm.channelInput.collectAsStateWithLifecycle()
                val channelBanner by vm.channelBanner.collectAsStateWithLifecycle()
                val playerMenu by vm.playerMenu.collectAsStateWithLifecycle()
                val more by vm.more.collectAsStateWithLifecycle()
                // Read again when the title's page is ready: Continue Watching starts playing before it.
                val nextLabel = androidx.compose.runtime.remember(player, detail) { player?.let(vm::nextLabel).orEmpty() }
                PlayerScreen(
                    req = player!!,
                    onProgress = { pos, dur -> player?.let { vm.saveProgress(it, pos, dur) } },
                    onClose = vm::closePlayer,
                    onControlsVisible = { vm.playerControlsVisible = it },
                    channelInput = channelInput,
                    channelBanner = channelBanner,
                    menuOpen = playerMenu,
                    onMenu = vm::setPlayerMenu,
                    onNext = vm::playNext,
                    more = more,
                    nextLabel = nextLabel,
                    onRetry = { at -> player?.let { r -> r.item?.let { vm.play(it, r.season <= 0, r.season, r.episode, at, again = true) } } },
                    findSubtitles = { r -> r.item?.let { com.example.data.remote.SubtitleServer.find(it, r.season, r.episode) }.orEmpty() }
                )
            }
            detail != null -> {
                val d = detail!!
                BackHandler(onBack = vm::closeDetail)
                DetailScreen(
                    ui = d,
                    inMyList = watchlist.any { it.contentId == d.item.id || it.title == d.item.title },
                    saved = history.firstOrNull { it.contentId == d.item.id || it.title == d.item.title },
                    onPlay = { s, e, start -> vm.play(d.item, d.isMovie, s, e, start) },
                    onToggleList = { vm.toggleWatchlist(d.item) },
                    onSeason = vm::selectSeason,
                    onPickVersion = { v -> vm.openDetail(v, d.versions) },
                    onOpenRelated = vm::openDetail,
                    onBack = vm::closeDetail
                )
                if (snow) com.example.tv.ui.TvSnow()
            }
            // The lists keep their scroll while a title's page is open (Back returns to the same spot).
            else -> savedLists.SaveableStateProvider("main") {
                MainLayout(vm, tab, onTab = { tab = it; com.example.tv.ui.TvFocusMemory.restore = false }, history = history, watchlist = watchlist, snow = snow)
            }
        }
        // Closing a title's page gives focus back to the poster it was opened from.
        val detailOpen = detail != null || player != null
        // (The poster is noted when the page opens: posters focused on the page itself don't count.)
        LaunchedEffect(detailOpen) {
            val mem = com.example.tv.ui.TvFocusMemory
            if (detailOpen) openedFrom = mem.key else { mem.key = openedFrom; mem.restore = true }
        }

        // A new version: a popup over the lists, never over a video or a title's page.
        val popup = offer && !detailOpen && cfg?.maintenanceOn != true && (cfg?.minVersionCode ?: 0) <= BuildConfig.VERSION_CODE
        if (popup) androidx.compose.ui.window.Dialog(
            onDismissRequest = { vm.updateHidden.value = true },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
        ) { updatePage(false) }

        // Announcement from the Admin panel, shown once per id.
        val notice = cfg?.announcement
        if (notice != null && notice.enabled && notice.title.isNotBlank() && dismissedNotice != notice.id &&
            cfg?.maintenanceOn != true && player == null && !popup
        ) {
            NoticeDialog(notice.title, notice.message, notice.buttonText.ifBlank { "OK" }) {
                dismissedNotice = notice.id
                noticePrefs.edit().putString("announcement_id", notice.id).apply()
            }
        }
    }
}

@Composable
private fun MainLayout(
    vm: TvViewModel,
    tab: TvTab,
    onTab: (TvTab) -> Unit,
    history: List<com.example.data.local.WatchHistoryItem>,
    watchlist: List<com.example.data.local.WatchlistItem>,
    snow: Boolean
) {
    val scope = rememberCoroutineScope()
    // Back on any tab other than Home goes to Home first.
    BackHandler(enabled = tab != TvTab.HOME) { onTab(TvTab.HOME) }
    Box(Modifier.fillMaxSize()) {
        // (The pages' pictures go under the menu, see TvBackdrop.)
        Box(Modifier.fillMaxSize().padding(start = com.example.tv.ui.LocalTvDims.current.railWidth)) {
            when (tab) {
                TvTab.HOME -> {
                    val home by vm.home.collectAsStateWithLifecycle()
                    HomeScreen(home, history, vm::openDetail, vm::resume, onRetry = { vm.loadHome(force = true) },
                        onPlay = vm::playNow, onToggleList = vm::toggleWatchlist,
                        inMyList = { m -> watchlist.any { it.contentId == m.id || it.title == m.title } })
                }
                TvTab.SEARCH -> {
                    val results by vm.search.collectAsStateWithLifecycle()
                    SearchScreen(results, vm::search, vm::openDetail)
                }
                TvTab.MOVIES, TvTab.SERIES, TvTab.ANIME -> {
                    val kind = tab.catalogKind!!
                    LaunchedEffect(kind) { vm.loadCatalog(kind) }
                    val catalog by vm.catalog.collectAsStateWithLifecycle()
                    CatalogScreen(catalog[kind], tab.label, vm::openDetail, onRetry = { vm.loadCatalog(kind, force = true) }, onEnd = { vm.moreCatalog(kind) })
                }
                TvTab.LIVE -> {
                    LaunchedEffect(Unit) { vm.loadChannels() }
                    androidx.compose.runtime.DisposableEffect(Unit) { vm.onLivePage(true); onDispose { vm.onLivePage(false) } }
                    val channels by vm.channels.collectAsStateWithLifecycle()
                    val checking by vm.channelCheck.collectAsStateWithLifecycle()
                    LiveTvScreen(channels, checking, onGroup = vm::checkGroup, onPlay = { ch, from -> vm.playChannel(ch, from) }, onRetry = { vm.loadChannels(force = true) }, numberOf = vm::numberOf)
                }
                TvTab.MY_LIST -> MyListScreen(watchlist, history, vm::openDetail, vm::resume)
                TvTab.SETTINGS -> {
                    val prefs by vm.preferences.collectAsStateWithLifecycle()
                    val console by vm.console.collectAsStateWithLifecycle()
                    val update by vm.updater.update.collectAsStateWithLifecycle()
                    val updateNote by vm.updateNote.collectAsStateWithLifecycle()
                    SettingsScreen(
                        updateLine = update?.let { "Version ${it.versionName} is ready" } ?: updateNote.ifBlank { "You have version ${BuildConfig.VERSION_NAME}" },
                        updateReady = update != null,
                        onUpdate = { if (update != null) vm.updateHidden.value = false else vm.lookForUpdate() },
                        prefs = prefs,
                        console = console,
                        versionName = BuildConfig.VERSION_NAME,
                        onSource = { vm.setSource(it) },
                        onLanguage = { vm.setLanguage(it) },
                        onSafeMode = { vm.setSafeMode(it) },
                        onReload = { scope.launch { vm.refreshConsole(); vm.loadHome(force = true) } }
                    )
                }
            }
        }
        // Over the page, under the menu.
        if (snow) com.example.tv.ui.TvSnow()
        NavRail(tab, onTab)
    }
}

// (Room for the logo over the first button.)
private val slotRoom = 80.dp

/**
 * The phone app's menu standing up: a glass bar with a wave cut in its side, and a red ball in the wave that carries
 * the open page's icon. The ball and the wave slide to the page that is chosen.
 */
@Composable
internal fun NavRail(selected: TvTab, onTab: (TvTab) -> Unit) {
    val dims = com.example.tv.ui.LocalTvDims.current
    val tabs = TvTab.entries
    val at by androidx.compose.animation.core.animateFloatAsState(
        selected.ordinal.toFloat(), androidx.compose.animation.core.tween(340, easing = androidx.compose.animation.core.FastOutSlowInEasing), label = "ball"
    )
    val ball = if (dims.compact) 42.dp else 48.dp
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxHeight().width(dims.rail + 44.dp)) {
        val room = maxHeight - 28.dp
        // A short window (laptop, phone on its side) scrolls the menu instead of cutting it off.
        val slot = ((room - slotRoom - 24.dp) / tabs.size).coerceIn(48.dp, 64.dp)
        val barHeight = maxOf(slotRoom + slot * tabs.size + 24.dp, minOf(room, slotRoom + slot * tabs.size + 48.dp))
        val left = if (dims.compact) 6.dp else 14.dp
        fun middle(i: Float) = slotRoom + slot * i + slot / 2 - 2.dp
        val path = androidx.compose.runtime.remember { androidx.compose.ui.graphics.Path() }
        val scroll = androidx.compose.foundation.rememberScrollState()
        val screen = androidx.compose.ui.platform.LocalDensity.current
        val half = maxHeight / 2
        androidx.compose.runtime.LaunchedEffect(selected, half) {
            scroll.animateScrollTo(with(screen) { (middle(selected.ordinal.toFloat()) - half).coerceAtLeast(0.dp).roundToPx() })
        }
        Box(
            Modifier.fillMaxHeight().verticalScroll(scroll)
                .padding(start = left, top = maxOf(14.dp, (maxHeight - barHeight) / 2), bottom = 14.dp)
                .width(dims.rail + 30.dp).height(barHeight)
        ) {
            androidx.compose.foundation.Canvas(Modifier.width(dims.rail).height(barHeight)) {
                railPath(path, size, middle(at).toPx(), density)
                drawPath(path, TvColors.Background.copy(alpha = 0.45f))
                drawPath(path, Brush.linearGradient(listOf(Color.White.copy(alpha = 0.19f), Color.White.copy(alpha = 0.07f), Color.White.copy(alpha = 0.12f))))
                drawPath(
                    path, Brush.linearGradient(listOf(Color.White.copy(alpha = 0.65f), Color.White.copy(alpha = 0.12f), Color.White.copy(alpha = 0.38f))),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx())
                )
            }
            androidx.compose.foundation.Image(
                androidx.compose.ui.res.painterResource(R.drawable.cinedor_logo), contentDescription = "Cinedor",
                modifier = Modifier.padding(top = 16.dp).width(dims.rail).height(34.dp)
            )
            // The ball, under the menu's buttons so its own button takes the click.
            var ballLit by androidx.compose.runtime.remember { mutableStateOf(false) }
            Box(
                Modifier.graphicsLayer {
                    translationX = (dims.rail + 2.dp - ball / 2).toPx()
                    translationY = (middle(at) - ball / 2).toPx()
                }.size(ball).redGlow(0.5f).focusRing(ballLit, CircleShape).redGlass(CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(tabs[at.roundToInt().coerceIn(tabs.indices)].icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(23.dp))
            }
            tabs.forEachIndexed { i, t ->
                val active = t == selected
                var focused by androidx.compose.runtime.remember { mutableStateOf(false) }
                val hover = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                val hovered by hover.collectIsHoveredAsState()
                val lit = focused && com.example.tv.ui.usingKeys() || hovered
                if (active) androidx.compose.runtime.SideEffect { ballLit = lit }
                Column(
                    Modifier
                        .padding(top = slotRoom + slot * i)
                        // The open page's button reaches over the ball.
                        .width(if (active) dims.rail + 28.dp else dims.rail).height(slot)
                        .onFocusChanged { focused = it.isFocused }
                        .semantics { contentDescription = t.label; this.selected = active }
                        .hoverable(hover)
                        .clickable(hover, indication = null) { onTab(t) }
                        .graphicsLayer { alpha = (kotlin.math.abs(at - i) * 1.6f).coerceIn(0f, 1f) },
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    val tile = RoundedCornerShape(11.dp)
                    Box(
                        Modifier.padding(top = 1.dp).size(32.dp).focusRing(lit, tile, gap = 0.dp).glass(tile),
                        contentAlignment = Alignment.Center
                    ) { Icon(t.icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp)) }
                    Spacer(Modifier.height(3.dp))
                    Text(
                        t.label, color = if (lit) Color.White else TvColors.TextDim, fontSize = if (dims.compact) 9.5.sp else 10.5.sp, lineHeight = 14.sp,
                        textAlign = TextAlign.Center, maxLines = 1, fontWeight = if (lit) FontWeight.SemiBold else FontWeight.Medium
                    )
                }
            }
        }
    }
}

/** The bar with a wave cut in its right side at [y] (the phone's bar, turned). */
private fun railPath(path: androidx.compose.ui.graphics.Path, size: androidx.compose.ui.geometry.Size, y: Float, dp: Float) {
    val w = size.width; val h = size.height
    val corner = 26f * dp; val half = 38f * dp; val deep = 27f * dp
    // Next to an end the wave needs the room of the corner.
    val top = minOf(corner, (y - half).coerceAtLeast(0f)); val bottom = minOf(corner, (h - y - half).coerceAtLeast(0f))
    path.reset()
    path.moveTo(corner, 0f)
    path.lineTo(w - top, 0f)
    path.quadraticTo(w, 0f, w, top)
    path.lineTo(w, y - half)
    path.cubicTo(w, y - 23f * dp, w - deep, y - 24f * dp, w - deep, y)
    path.cubicTo(w - deep, y + 24f * dp, w, y + 23f * dp, w, y + half)
    path.lineTo(w, h - bottom)
    path.quadraticTo(w, h, w - bottom, h)
    path.lineTo(corner, h)
    path.quadraticTo(0f, h, 0f, h - corner)
    path.lineTo(0f, corner)
    path.quadraticTo(0f, 0f, corner, 0f)
    path.close()
}

@Composable
private fun FullNotice(title: String, message: String) {
    Box(Modifier.fillMaxSize().tvLights(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(32.dp)) {
            Text(title, color = TvColors.Text, fontFamily = com.example.tv.ui.Outfit, fontSize = 30.sp, lineHeight = 36.sp, textAlign = TextAlign.Center, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(14.dp))
            Text(message, color = TvColors.TextDim, fontSize = 18.sp, lineHeight = 26.sp, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun NoticeDialog(title: String, message: String, button: String, onClose: () -> Unit) {
    val focus = androidx.compose.runtime.remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(Unit) { focus.focusSoon() }
    BackHandler(onBack = onClose)
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.75f)), contentAlignment = Alignment.Center) {
        Column(
            Modifier
                .fillMaxWidth(0.9f)
                .widthIn(max = 520.dp)
                .background(TvColors.Surface, RoundedCornerShape(26.dp))
                .glass(RoundedCornerShape(26.dp))
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(title, color = TvColors.Text, fontFamily = com.example.tv.ui.Outfit, fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            if (message.isNotBlank()) {
                Spacer(Modifier.height(12.dp))
                Text(message, color = TvColors.TextDim, fontSize = 16.sp, lineHeight = 23.sp, textAlign = TextAlign.Center)
            }
            Spacer(Modifier.height(22.dp))
            TvButton(button, onClick = onClose, focusRequester = focus)
        }
    }
}
