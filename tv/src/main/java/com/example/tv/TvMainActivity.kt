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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.AutoAwesome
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
import com.example.tv.ui.TvFocusBox
import com.example.tv.ui.focusSoon
import kotlinx.coroutines.launch

enum class TvTab(val label: String, val icon: ImageVector, val catalogKind: String? = null) {
    HOME("Home", Icons.Rounded.Home),
    SEARCH("Search", Icons.Rounded.Search),
    MOVIES("Movies", Icons.Rounded.Movie, "movies"),
    SERIES("Series", Icons.Rounded.Tv, "tv"),
    ANIME("Anime", Icons.Rounded.AutoAwesome, "anime"),
    LIVE("Live TV", Icons.Rounded.LiveTv),
    MY_LIST("My List", Icons.Rounded.Bookmark),
    SETTINGS("Settings", Icons.Rounded.Settings)
}

class TvMainActivity : ComponentActivity() {
    private val vm: TvViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
        LanReceiver.start(this, "Cinedor TV · " + (android.os.Build.MODEL ?: "TV"))
    }

    override fun onStop() {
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

    val savedLists = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    var openedFrom by androidx.compose.runtime.remember { mutableStateOf<String?>(null) }
    Box(Modifier.fillMaxSize().background(TvColors.Background)) {
        val cfg = console
        when {
            // Admin panel: maintenance switch and forced update apply to the TV app too.
            cfg != null && cfg.maintenanceOn -> FullNotice(
                title = "Under maintenance",
                message = cfg.maintenanceMessage.ifBlank { "Cinedor is under maintenance. Please come back in a little while." }
            )
            cfg != null && cfg.minVersionCode > BuildConfig.VERSION_CODE -> FullNotice(
                title = "Update needed",
                message = "A newer Cinedor TV is available. Please install the latest version to keep watching."
            )
            player != null -> {
                val channelInput by vm.channelInput.collectAsStateWithLifecycle()
                val channelBanner by vm.channelBanner.collectAsStateWithLifecycle()
                val playerMenu by vm.playerMenu.collectAsStateWithLifecycle()
                PlayerScreen(
                    req = player!!,
                    onProgress = { pos, dur -> player?.let { vm.saveProgress(it, pos, dur) } },
                    onClose = vm::closePlayer,
                    onControlsVisible = { vm.playerControlsVisible = it },
                    channelInput = channelInput,
                    channelBanner = channelBanner,
                    menuOpen = playerMenu,
                    onMenu = vm::setPlayerMenu,
                    onNext = vm::playNext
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
            }
            // The lists keep their scroll while a title's page is open (Back returns to the same spot).
            else -> savedLists.SaveableStateProvider("main") {
                MainLayout(vm, tab, onTab = { tab = it; com.example.tv.ui.TvFocusMemory.restore = false }, history = history, watchlist = watchlist)
            }
        }
        // Closing a title's page gives focus back to the poster it was opened from.
        val detailOpen = detail != null || player != null
        // (The poster is noted when the page opens: posters focused on the page itself don't count.)
        LaunchedEffect(detailOpen) {
            val mem = com.example.tv.ui.TvFocusMemory
            if (detailOpen) openedFrom = mem.key else { mem.key = openedFrom; mem.restore = true }
        }

        // Announcement from the Admin panel, shown once per id.
        val notice = cfg?.announcement
        if (notice != null && notice.enabled && notice.title.isNotBlank() && dismissedNotice != notice.id &&
            cfg?.maintenanceOn != true && player == null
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
    watchlist: List<com.example.data.local.WatchlistItem>
) {
    val scope = rememberCoroutineScope()
    // Back on any tab other than Home goes to Home first.
    BackHandler(enabled = tab != TvTab.HOME) { onTab(TvTab.HOME) }
    Row(Modifier.fillMaxSize()) {
        NavRail(tab, onTab)
        Box(Modifier.fillMaxSize()) {
            when (tab) {
                TvTab.HOME -> {
                    val home by vm.home.collectAsStateWithLifecycle()
                    HomeScreen(home, history, vm::openDetail, vm::resume, onRetry = { vm.loadHome(force = true) })
                }
                TvTab.SEARCH -> {
                    val results by vm.search.collectAsStateWithLifecycle()
                    SearchScreen(results, vm::search, vm::openDetail)
                }
                TvTab.MOVIES, TvTab.SERIES, TvTab.ANIME -> {
                    val kind = tab.catalogKind!!
                    LaunchedEffect(kind) { vm.loadCatalog(kind) }
                    val catalog by vm.catalog.collectAsStateWithLifecycle()
                    CatalogScreen(catalog[kind], vm::openDetail, onRetry = { vm.loadCatalog(kind, force = true) })
                }
                TvTab.LIVE -> {
                    LaunchedEffect(Unit) { vm.loadChannels() }
                    val channels by vm.channels.collectAsStateWithLifecycle()
                    LiveTvScreen(channels, vm::playChannel, onRetry = { vm.loadChannels(force = true) })
                }
                TvTab.MY_LIST -> MyListScreen(watchlist, vm::openDetail)
                TvTab.SETTINGS -> {
                    val prefs by vm.preferences.collectAsStateWithLifecycle()
                    val console by vm.console.collectAsStateWithLifecycle()
                    SettingsScreen(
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
    }
}

@Composable
internal fun NavRail(selected: TvTab, onTab: (TvTab) -> Unit) {
    val dims = com.example.tv.ui.LocalTvDims.current
    Column(
        Modifier
            .fillMaxHeight()
            .width(dims.railWidth)
            .background(TvColors.Surface)
            // A short window (laptop, phone on its side) scrolls the menu instead of cutting it off.
            .verticalScroll(androidx.compose.foundation.rememberScrollState())
            // Older TVs crop the screen edges a little, so the menu keeps clear of the top and bottom.
            .padding(vertical = if (dims.compact) 12.dp else 27.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(if (dims.compact) 2.dp else 6.dp)
    ) {
        Text("Cinedor", color = TvColors.Accent, fontWeight = FontWeight.Black, fontSize = if (dims.compact) 12.sp else 15.sp)
        Spacer(Modifier.height(if (dims.compact) 8.dp else 14.dp))
        TvTab.entries.forEach { t ->
            val active = t == selected
            TvFocusBox(
                onClick = { onTab(t) },
                focusedScale = 1.04f,
                shape = RoundedCornerShape(12.dp)
            ) { focused ->
                Column(
                    Modifier
                        .width(dims.railItem)
                        .background(
                            when {
                                focused -> Color.White
                                active -> TvColors.Accent.copy(alpha = 0.25f)
                                else -> Color.Transparent
                            }
                        )
                        .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    val fg = when {
                        focused -> Color.Black
                        active -> Color.White
                        else -> TvColors.TextDim
                    }
                    Icon(t.icon, contentDescription = t.label, tint = fg, modifier = Modifier.size(if (dims.compact) 20.dp else 22.dp))
                    Text(t.label, color = fg, fontSize = if (dims.compact) 9.sp else 11.sp, textAlign = TextAlign.Center, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun FullNotice(title: String, message: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(32.dp)) {
            Text(title, color = TvColors.Text, fontSize = 30.sp, textAlign = TextAlign.Center, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(14.dp))
            Text(message, color = TvColors.TextDim, fontSize = 18.sp, textAlign = TextAlign.Center)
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
                .background(TvColors.Surface, RoundedCornerShape(18.dp))
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(title, color = TvColors.Text, fontSize = 24.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            if (message.isNotBlank()) {
                Spacer(Modifier.height(12.dp))
                Text(message, color = TvColors.TextDim, fontSize = 16.sp, textAlign = TextAlign.Center)
            }
            Spacer(Modifier.height(22.dp))
            TvButton(button, onClick = onClose, focusRequester = focus)
        }
    }
}
