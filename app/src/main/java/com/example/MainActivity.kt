package com.example

import com.example.ui.components.guideSpot
import androidx.compose.ui.draw.blur
import com.example.data.model.isSeriesLike
import androidx.lifecycle.lifecycleScope
import com.example.ui.components.FloatingAiBubble
import androidx.compose.material.icons.outlined.LiveTv
import androidx.compose.material.icons.rounded.LiveTv
import dev.chrisbanes.haze.hazeSource
import com.example.ui.components.glassBackground
import androidx.compose.ui.draw.drawWithContent
import android.graphics.Color
import android.app.PictureInPictureParams
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Close
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.clip
import androidx.compose.ui.zIndex
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import com.example.i18n.Text
import androidx.compose.runtime.Composable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import coil.Coil
import coil.ImageLoader
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.example.data.local.CinePulseDatabase
import com.example.data.local.LocalLibraryRepository
import com.example.data.local.UserPreferencesRepository
import com.example.data.local.sanitizeLocalDocId
import com.example.data.model.MediaItem
import com.example.data.remote.CinePulseApiClient
import com.example.ui.components.CinedorNavDestination
import com.example.ui.components.CinedorPremium3DNavBar
import com.example.ui.screens.DetailPlayerScreen
import com.example.ui.screens.ExploreScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.LibraryMode
import com.example.ui.screens.LibraryProfileScreen
import com.example.ui.screens.ReelsScreen
import com.example.ui.theme.CinetorRedSoft
import com.example.ui.theme.CinePulseTheme
import com.example.ui.theme.CrimsonPrimary
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.viewmodel.CinePulseViewModel
import com.example.ui.viewmodel.UiState

class MainActivity : ComponentActivity() {
    /** Notification taps: our own notifications send "cinedor_link"; FCM tray notifications send the data keys. */
    private fun handlePushIntent(i: android.content.Intent?) {
        if (i == null) return
        // A cinedor:// link opened from outside the app (a Telegram bot poster, a web page).
        val opened = i.data?.takeIf { it.scheme == "cinedor" }?.toString()
        val link = opened ?: i.getStringExtra("cinedor_link")?.ifBlank { null } ?: i.getStringExtra("link")?.ifBlank { null }
        val title = i.getStringExtra("title")
        if (title != null && i.getStringExtra("google.message_id") != null) {
            com.example.ui.components.NotificationInbox.add(
                applicationContext, title, i.getStringExtra("body").orEmpty(), i.getStringExtra("image"), link
            )
        }
        if (link != null) com.example.ui.components.PushLink.pending = link
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        handlePushIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        com.example.ui.components.RemoteConsole.onScreen = true
    }

    override fun onStop() {
        super.onStop()
        com.example.ui.components.RemoteConsole.onScreen = false
        // Leaving the app: save My List and watch progress to the account (if signed in and it's time).
        com.example.ui.account.Account.saveInBackground(applicationContext)
        com.example.widget.CinedorWidgets.refresh(applicationContext)
    }

    override fun onResume() {
        super.onResume()
        // Back in the app: pick up servers switched on / off in the Admin panel meanwhile.
        lifecycleScope.launch { runCatching { com.example.ui.components.RemoteConsole.refreshIfOld() } }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        handlePushIntent(intent)
        super.onCreate(savedInstanceState)
        // A fresh start shows the splash again: popups must wait for it, even if the app's
        // process was still alive from last time (the flag would otherwise still say "ready").
        if (savedInstanceState == null) {
            com.example.ui.components.AppGate.ready = false
            com.example.ui.account.LoginGate.start(byLink = com.example.ui.components.PushLink.pending != null)
        }
        com.example.ui.components.AppSettings.load(applicationContext)
        com.example.ui.components.AppGuide.load(applicationContext)
        // Silent "Top 10 / Search" shortcut notification (can be turned off in Me › Settings).
        com.example.ui.components.QuickAccessNotification.show(applicationContext)
        com.example.ui.components.AdultLock.load(applicationContext)
        com.example.ui.components.AdminLock.load(applicationContext)
        com.example.ui.components.KidsLock.load(applicationContext)
        com.example.kids.KidsMode.load(applicationContext)
        // Ask once for notification permission (Android 13+) so admin-panel pushes can be shown.
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            runCatching { requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 7001) }
        }
        // Continue downloads that were running when the app was closed.
        com.example.ui.components.CinedorDownloader.resumeInterrupted(applicationContext)
        // PiP button: Android's own floating window, over other apps too (the bar over the menu comes with Back).
        com.example.ui.components.PipState.requestPip = {
            if (com.example.ui.components.PipState.miniAllowed && !enterPipIfAllowed()) {
                com.example.i18n.Toast.makeText(this, "Picture-in-picture is off for Cinedor in the phone's settings", com.example.i18n.Toast.LENGTH_LONG).show()
            }
        }

        com.example.ui.components.PipState.refresh = { updatePipParams() }
        com.example.ui.screens.MusicPage.floating = {
            if (!enterPipIfAllowed(music = true)) com.example.i18n.Toast.makeText(this, "Picture-in-picture is off for Cinedor in the phone's settings", com.example.i18n.Toast.LENGTH_LONG).show()
        }

        // Lazy Coil ImageLoaderFactory: avoids synchronous DiskCache I/O on Main Thread during onCreate
        // Fast poster loading: many parallel image requests, large memory + disk cache,
        // RGB565 bitmaps (half the memory) and a very short fade-in.
        Coil.setImageLoader {
            val imageClient = okhttp3.OkHttpClient.Builder().dns(com.example.data.remote.SmartDns).addInterceptor(com.example.data.remote.MultiNet)
                .dispatcher(okhttp3.Dispatcher().apply {
                    maxRequests = 64
                    maxRequestsPerHost = 24
                })
                .connectionPool(com.example.data.remote.HttpPools.register(okhttp3.ConnectionPool(24, 5, java.util.concurrent.TimeUnit.MINUTES)))
                .connectTimeout(8, java.util.concurrent.TimeUnit.SECONDS)
                .readTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
                // Some image hosts (e.g. Wikipedia, where many TV logos live) refuse requests
                // without a normal browser name.
                .addInterceptor { chain ->
                    val req = chain.request()
                    chain.proceed(
                        if (req.header("User-Agent") != null) req
                        else req.newBuilder().header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36").build()
                    )
                }
                .build()
            ImageLoader.Builder(applicationContext)
                .okHttpClient(imageClient)
                .components { add(coil.decode.SvgDecoder.Factory()) }
                .memoryCache {
                    MemoryCache.Builder(applicationContext)
                        .maxSizePercent(0.30)
                        .build()
                }
                .diskCache {
                    DiskCache.Builder()
                        .directory(cacheDir.resolve("cinedor_image_cache"))
                        .maxSizeBytes(300L * 1024L * 1024L)
                        .build()
                }
                .respectCacheHeaders(false)
                .allowRgb565(true)
                .crossfade(90)
                .build()
        }

        // The app shows a black screen in the recent-apps list (nothing on screen can be seen there).
        if (android.os.Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(false)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT)
        )
        // Block modified copies of the app (re-signed APKs) and attached debuggers.
        val securityProblem = com.example.ui.components.AppSecurity.blockingProblem(applicationContext)
        setContent {
            CinePulseTheme {
                if (securityProblem != null) {
                    com.example.ui.components.SecurityBlockScreen(securityProblem)
                    return@CinePulseTheme
                }
                var showSplash by rememberSaveable { mutableStateOf(true) }
                // Popups also wait for the sign-in page.
                val loginOpen = com.example.ui.account.LoginGate.open
                val kids = com.example.kids.KidsMode.on
                LaunchedEffect(showSplash, loginOpen, kids) {
                    if (!showSplash && !kids) com.example.ui.account.LoginGate.decide(applicationContext)
                    com.example.ui.components.AppGate.ready = !showSplash && !kids && !com.example.ui.account.LoginGate.open
                }
                Box(modifier = Modifier.fillMaxSize()) {
                    // Kids stands in the place of the whole app: no popup, link or page of the app can come up in it.
                    if (kids) com.example.kids.KidsApp(ready = !showSplash) else CinedorMainShell()
                    androidx.compose.animation.AnimatedVisibility(
                        visible = showSplash,
                        enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(1)),
                        exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(450))
                    ) {
                        com.example.ui.components.CinedorSplash(onFinished = { showSplash = false })
                    }
                }
            }
        }
    }

    private val pipActionReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: android.content.Context?, intent: android.content.Intent?) {
            when (intent?.getIntExtra("pip_action", -1)) {
                0 -> com.example.ui.components.PipState.seekBy?.invoke(-10_000L)
                1 -> com.example.ui.components.PipState.togglePlay?.invoke()
                2 -> com.example.ui.components.PipState.seekBy?.invoke(10_000L)
                3 -> com.example.music.MusicPlayer.previous()
                4 -> com.example.music.MusicPlayer.toggle()
                5 -> com.example.music.MusicPlayer.next()
            }
            // Refresh the play / pause icon once the player has changed state.
            window.decorView.postDelayed({ updatePipParams() }, 250)
        }
    }
    private var pipReceiverOn = false

    /** The picture-in-picture window: back 10 s, play / pause, forward 10 s (and the system's own expand button). */
    private fun buildPipParams(): PictureInPictureParams? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return null
        return runCatching {
            fun action(code: Int, icon: Int, title: String): android.app.RemoteAction {
                val pi = android.app.PendingIntent.getBroadcast(
                    this, code,
                    android.content.Intent("com.example.PIP_CONTROL").setPackage(packageName).putExtra("pip_action", code),
                    android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
                )
                return android.app.RemoteAction(android.graphics.drawable.Icon.createWithResource(this, icon), title, title, pi)
            }
            // A free song: low and wide, with the buttons of a song.
            if (com.example.ui.components.PipState.music) return@runCatching PictureInPictureParams.Builder().setAspectRatio(Rational(2, 1)).setActions(
                listOf(
                    action(3, android.R.drawable.ic_media_previous, "Previous"),
                    if (com.example.music.MusicPlayer.isPlaying) action(4, android.R.drawable.ic_media_pause, "Pause") else action(4, android.R.drawable.ic_media_play, "Play"),
                    action(5, android.R.drawable.ic_media_next, "Next")
                )
            ).build()
            val playing = com.example.ui.components.PipState.videoPlaying
            PictureInPictureParams.Builder()
                .setAspectRatio(Rational(16, 9))
                .apply {
                    // Android 12+: the window can be pinched bigger / smaller and resizes smoothly.
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) setSeamlessResizeEnabled(true)
                }
                .setActions(
                    listOf(
                        action(0, android.R.drawable.ic_media_rew, "Back 10 seconds"),
                        action(1, if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play, if (playing) "Pause" else "Play"),
                        action(2, android.R.drawable.ic_media_ff, "Forward 10 seconds")
                    )
                )
                .build()
        }.getOrNull()
    }

    private fun updatePipParams() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val params = buildPipParams() ?: return
        runCatching { setPictureInPictureParams(params) }
    }

    /** True when the floating window opened. */
    private fun enterPipIfAllowed(music: Boolean = false): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        if (!com.example.ui.components.AppSettings.pipEnabled) return false
        com.example.ui.components.PipState.music = music
        return runCatching {
            val params = buildPipParams() ?: PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).build()
            if (!pipReceiverOn) {
                androidx.core.content.ContextCompat.registerReceiver(
                    this, pipActionReceiver, android.content.IntentFilter("com.example.PIP_CONTROL"),
                    androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED
                )
                pipReceiverOn = true
            }
            enterPictureInPictureMode(params)
        }.getOrDefault(false).also { if (!it) com.example.ui.components.PipState.music = false }
    }

    /** Remote control: channel keys / numbers on live TV, media keys and left-right seek while a video plays. */
    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        if (com.example.ui.components.TvRemote.handle(this, event)) return true
        return super.dispatchKeyEvent(event)
    }

    override fun onDestroy() {
        if (pipReceiverOn) runCatching { unregisterReceiver(pipActionReceiver) }
        pipReceiverOn = false
        super.onDestroy()
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (com.example.kids.KidsMode.on) return
        if (com.example.ui.components.PipState.videoPlaying) enterPipIfAllowed()
        else if (com.example.music.MusicPlayer.isPlaying) enterPipIfAllowed(music = true)
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        com.example.ui.components.PipState.inPip = isInPictureInPictureMode
        if (!isInPictureInPictureMode && com.example.ui.components.PipState.music) {
            com.example.ui.components.PipState.music = false
            // ✕ on the window: the song ends too. Made big again: the app is on the screen and it goes on.
            if (!lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) com.example.music.MusicPlayer.pauseFree()
        }
    }
}

/** Where a page stands in the bottom bar: going to a smaller number moves the other way. Search opens over all. */
private fun placeOf(tab: CinedorTab, collection: String?): Int = when (tab) {
    CinedorTab.HOME -> 0
    CinedorTab.TV -> 2
    CinedorTab.EXPLORE -> when (collection) { "kdrama" -> 1; "cdrama" -> 3; "anime" -> 4; else -> 7 }
    CinedorTab.ME -> 5
    CinedorTab.REELS, CinedorTab.MY_LIST -> 6
}

private enum class CinedorTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val tag: String
) {
    HOME("Home", Icons.Rounded.Home, Icons.Outlined.Home, "nav_home"),
    EXPLORE("Explore", Icons.Rounded.Explore, Icons.Outlined.Explore, "nav_explore"),
    TV("TV", Icons.Rounded.LiveTv, Icons.Outlined.LiveTv, "nav_tv"),
    REELS("Shorts", Icons.Rounded.PlayCircle, Icons.Outlined.PlayCircle, "nav_reels"),
    MY_LIST("My List", Icons.Rounded.Bookmarks, Icons.Outlined.Bookmarks, "nav_library"),
    ME("Me", Icons.Rounded.Person, Icons.Outlined.Person, "nav_me")
}

private fun CinedorTab.enabled(): Boolean = when (this) {
    CinedorTab.EXPLORE -> com.example.ui.components.RemoteConsole.on(com.example.data.remote.AppSections.EXPLORE)
    CinedorTab.TV -> com.example.ui.components.RemoteConsole.on(com.example.data.remote.AppSections.TV)
    CinedorTab.REELS -> com.example.ui.components.RemoteConsole.on(com.example.data.remote.AppSections.SHORTS)
    CinedorTab.MY_LIST -> com.example.ui.components.RemoteConsole.on(com.example.data.remote.AppSections.MY_LIST)
    else -> true
}

@Composable
fun CinedorMainShell() {
    val viewModel: CinePulseViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val db = CinePulseDatabase.getInstance(app)
                CinePulseViewModel(
                    apiClient = CinePulseApiClient(),
                    libraryRepository = LocalLibraryRepository(db.libraryDao()),
                    preferencesRepository = UserPreferencesRepository(app),
                    feedCache = com.example.data.local.HomeFeedDiskCache(app.filesDir)
                )
            }
        }
    )

    // Kids opened: nothing of the app goes on playing under it.
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose {
            if (com.example.kids.KidsMode.on) {
                viewModel.closeDetail()
                com.example.ui.components.PipState.inAppMini = false
                com.example.ui.components.TvRemote.liveChannelId = null
            }
        }
    }

    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    // A language chosen in an older version (it changed nothing then) counts from now on.
    val langContext = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(preferences.language) { com.example.i18n.Lang.takeOver(langContext, preferences.language.code) }
    val homeState by viewModel.homeState.collectAsStateWithLifecycle()
    val exploreState by viewModel.exploreState.collectAsStateWithLifecycle()
    val collectionLoadingMore by viewModel.collectionLoadingMore.collectAsStateWithLifecycle()
    val collectionRefreshing by viewModel.collectionRefreshing.collectAsStateWithLifecycle()
    val reelsState by viewModel.reelsState.collectAsStateWithLifecycle()
    val detailState by viewModel.detailState.collectAsStateWithLifecycle()
    val watchlistState by viewModel.watchlistState.collectAsStateWithLifecycle()
    val historyState by viewModel.historyState.collectAsStateWithLifecycle()
    val remindersState by viewModel.remindersState.collectAsStateWithLifecycle()
    val apiStatus by viewModel.apiStatus.collectAsStateWithLifecycle()
    val isDualSiteActive by viewModel.isDualSiteActive.collectAsStateWithLifecycle()
    val recentState by viewModel.recentState.collectAsStateWithLifecycle()
    val toastMessage by viewModel.toastMessage.collectAsStateWithLifecycle()

    val watchlist = (watchlistState as? UiState.Success)?.data.orEmpty()
    // The video page covers Home completely (not as a mini player or in picture-in-picture).
    val homeCovered by remember {
        androidx.compose.runtime.derivedStateOf {
            detailState.selectedItem != null &&
                (!com.example.ui.components.PipState.inAppMini || com.example.ui.components.PipState.inPip)
        }
    }
    // The watched time is saved every 10 seconds while a video plays. The pages behind it get the
    // new list when they are visible again, so saving never redraws the app under the video.
    val shownHistory = remember { arrayOf<List<com.example.data.local.WatchHistoryItem>>(emptyList()) }
    val history by remember {
        androidx.compose.runtime.derivedStateOf {
            val live = (historyState as? UiState.Success)?.data.orEmpty()
            if (!homeCovered) shownHistory[0] = live
            shownHistory[0]
        }
    }
    val reminders = (remindersState as? UiState.Success)?.data.orEmpty()

    // Live poster preview for the raised circular "Shorts" center button (exact MovieBox look!)
    val shortsThumbUrl = remember(reelsState.reelsState, homeState.feedState) {
        val reelThumb = (reelsState.reelsState as? UiState.Success)?.data?.firstOrNull()?.posterUrl
        val homeThumb = (homeState.feedState as? UiState.Success)?.data?.banners?.firstOrNull()?.posterUrl
            ?: (homeState.feedState as? UiState.Success)?.data?.trendingItems?.firstOrNull()?.posterUrl
        reelThumb?.ifBlank { null } ?: homeThumb
    }

    var currentTab by rememberSaveable { mutableStateOf(CinedorTab.HOME) }
    // Which of K-Drama / C-Drama / Anime in the bottom bar is lit while Explore shows that catalog.
    var collectionSel by remember { mutableStateOf<String?>(null) }
    // Search / Explore opened from the Me page keeps Me lit; opened from the Search button nothing is lit.
    var exploreFromMe by rememberSaveable { mutableStateOf(false) }
    // The platform page over Home: null = closed, "" = all platforms, else one platform.
    var platformOpen by rememberSaveable { mutableStateOf<String?>(null) }
    var platformFromAll by rememberSaveable { mutableStateOf(false) }
    // "Recently Added", over Home.
    var recentOpen by rememberSaveable { mutableStateOf(false) }
    // "Cinedor Ultra", over Home the same way.
    var ultraOpen by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(currentTab) { if (currentTab != CinedorTab.HOME) { platformOpen = null; recentOpen = false; ultraOpen = false } }
    LaunchedEffect(recentOpen) { if (recentOpen) viewModel.openRecent() }
    // An actor's page. Opened from a title's cast it lies over that title; once a film is picked there it
    // goes under the new title, so Back comes to it again.
    var actorOpen by remember { mutableStateOf<com.example.data.model.CastMember?>(null) }
    var actorOnTop by remember { mutableStateOf(false) }
    val actorGrid = remember(actorOpen) { androidx.compose.foundation.lazy.grid.LazyGridState() }
    var filmLookup by remember { mutableStateOf<com.example.ui.screens.FilmLookup?>(null) }
    // A tab the admin turned off: go back to Home.
    LaunchedEffect(currentTab, com.example.ui.components.RemoteConsole.config) {
        if (!currentTab.enabled()) currentTab = CinedorTab.HOME
    }
    // Back walks the bottom bar in the order it was used: Home → K-Drama → TV, Back → K-Drama,
    // Back → Home. Each place is kept once (the newest visit), so Back never loops.
    val tabTrail = remember { androidx.compose.runtime.mutableStateListOf<Pair<CinedorTab, String?>>() }
    var lastPlace by remember { mutableStateOf(currentTab to collectionSel) }
    var goingBack by remember { mutableStateOf(false) }
    LaunchedEffect(currentTab, collectionSel) {
        val now = currentTab to collectionSel
        if (goingBack) { goingBack = false; lastPlace = now; return@LaunchedEffect }
        if (now == lastPlace) return@LaunchedEffect
        tabTrail.remove(lastPlace); tabTrail.remove(now)
        tabTrail.add(lastPlace)
        while (tabTrail.size > 12) tabTrail.removeAt(0)
        lastPlace = now
    }
    androidx.activity.compose.BackHandler(enabled = tabTrail.isNotEmpty()) {
        val (tab, sel) = tabTrail.removeAt(tabTrail.lastIndex)
        goingBack = true
        // Coming back to K-Drama / C-Drama / Anime shows that catalog again (it is kept, so it is instant).
        if (tab == CinedorTab.EXPLORE && sel != null) viewModel.openCollection(
            when (sel) {
                "kdrama" -> com.example.data.model.ContentKind.KDRAMA
                "cdrama" -> com.example.data.model.ContentKind.CDRAMA
                else -> com.example.data.model.ContentKind.ANIME
            }
        )
        collectionSel = sel
        currentTab = tab
    }
    // Back closes the platform page first (one platform → the list it was picked from → Home).
    val closePlatform = { platformOpen = if (platformFromAll && !platformOpen.isNullOrEmpty()) "" else null; platformFromAll = false }
    androidx.activity.compose.BackHandler(enabled = platformOpen != null) { closePlatform() }
    androidx.activity.compose.BackHandler(enabled = recentOpen) { recentOpen = false }
    androidx.activity.compose.BackHandler(enabled = ultraOpen) { ultraOpen = false }
    androidx.activity.compose.BackHandler(enabled = actorOpen != null && !actorOnTop) { actorOpen = null }
    // A poster was tapped: the link the Admin panel put on it, or the title itself.
    val posterContext = androidx.compose.ui.platform.LocalContext.current
    val openPoster: (MediaItem) -> Unit = { item ->
        if (com.example.ui.components.PosterLinks.open(posterContext, item)) {
            // A page of the app: nothing may stay lying over it.
            if (com.example.ui.components.PushLink.pending != null) { viewModel.closeDetail(); platformOpen = null; recentOpen = false; ultraOpen = false; actorOpen = null }
        } else if (com.example.ui.components.PipState.inAppMini && detailState.selectedItem?.let { it.id == item.id && it.source == item.source } == true) {
            // The title in the mini player: its page comes back, the video goes on.
            com.example.ui.components.PipState.inAppMini = false
        } else viewModel.openMediaDetail(item)
    }
    // An actor's film: found on the servers it opens, else a note says it isn't here yet.
    LaunchedEffect(filmLookup) {
        val ask = filmLookup as? com.example.ui.screens.FilmLookup.Searching ?: return@LaunchedEffect
        // A film the server itself listed is opened as it is.
        val hit = if (ask.film.source != com.example.data.remote.TmdbPeople.SOURCE) ask.film else viewModel.findFilm(ask.film)
        if (hit != null) { actorOnTop = false; openPoster(hit); filmLookup = null }
        else filmLookup = com.example.ui.screens.FilmLookup.Missing(ask.film)
    }
    val openFilm: (MediaItem) -> Unit = { filmLookup = com.example.ui.screens.FilmLookup.Searching(it) }
    val actorPage: @Composable () -> Unit = {
        actorOpen?.let { who ->
            com.example.ui.screens.ActorScreen(who, load = { viewModel.actorPage(it) }, onOpenFilm = openFilm, onBack = { actorOpen = null }, grid = actorGrid)
        }
    }
    // Tapping a notification opens the movie/series it is about (falls back to search).
    val pushLink = com.example.ui.components.PushLink.pending
    val linkContext = androidx.compose.ui.platform.LocalContext.current
    // Opened in a scope of its own: clearing the link below restarts this effect, which would stop
    // a link that is still waiting for something (the watch history, a search).
    val linkScope = androidx.compose.runtime.rememberCoroutineScope()
    LaunchedEffect(pushLink) {
        if (!pushLink.isNullOrBlank()) linkScope.launch {
            com.example.ui.components.PushLink.pending = null
            val uri = runCatching { android.net.Uri.parse(pushLink) }.getOrNull()
            fun param(k: String) = runCatching { uri?.getQueryParameter(k) }.getOrNull().orEmpty()
            // App pages: cinedor://open?page=tv
            if (pushLink.startsWith("cinedor://open")) {
                // The page must not open under a title's page (a video in the bar over the menu goes on).
                if (!com.example.ui.components.PipState.inAppMini) viewModel.closeDetail()
                platformOpen = null; recentOpen = false; ultraOpen = false; actorOpen = null
                when (val page = param("page").lowercase()) {
                    "home" -> currentTab = CinedorTab.HOME
                    // Quick-access notification buttons
                    "top10", "top" -> { currentTab = CinedorTab.HOME; viewModel.selectHomeTab("All") }
                    "search" -> { exploreFromMe = false; currentTab = CinedorTab.EXPLORE }
                    "explore" -> { exploreFromMe = false; currentTab = CinedorTab.EXPLORE }
                    "tv", "live", "livetv" -> currentTab = CinedorTab.TV
                    "shorts", "reels" -> currentTab = CinedorTab.REELS
                    "mylist", "library", "list" -> currentTab = CinedorTab.MY_LIST
                    "me", "profile" -> currentTab = CinedorTab.ME
                    // Download notifications: straight to Me › Downloads, over any open title.
                    "downloads" -> {
                        viewModel.closeDetail()
                        currentTab = CinedorTab.ME
                        com.example.ui.components.PushLink.mePage = "downloads"
                    }
                    else -> { currentTab = CinedorTab.ME; com.example.ui.components.PushLink.mePage = page }
                }
                return@launch
            }
            // A live TV channel: cinedor://tv?id=tv_atnbangla_bd&t=ATN Bangla
            if (pushLink.startsWith("cinedor://tv")) {
                currentTab = CinedorTab.TV
                val id = param("id")
                val name = param("t").trim().lowercase()
                var own = com.example.data.remote.TvChannels.load(linkContext)
                fun known(l: List<com.example.data.remote.TvChannel>) = l.any { (id.isNotBlank() && it.id == id) || (name.isNotBlank() && it.name.lowercase() == name) }
                // A channel just added in the Admin panel: this phone may still have the older settings.
                if (id.startsWith("admin_") && !known(own)) {
                    runCatching { com.example.ui.components.RemoteConsole.refresh() }
                    own = com.example.data.remote.TvChannels.load(linkContext)
                }
                val list = if (known(own)) own else own + com.example.data.remote.WorldTv.load(linkContext, own)
                val ch = list.firstOrNull { id.isNotBlank() && it.id == id }
                    ?: list.firstOrNull { name.isNotBlank() && it.name.lowercase() == name }
                    ?: list.firstOrNull { name.isNotBlank() && it.name.lowercase().contains(name) }
                if (ch != null) viewModel.openTvChannel(ch)
                return@launch
            }
            // Search results: cinedor://search?q=gopal bhar
            if (pushLink.startsWith("cinedor://search")) {
                val q = param("q")
                exploreFromMe = false
                currentTab = CinedorTab.EXPLORE
                viewModel.onSearchQueryChanged(q)
                viewModel.executeSearch(q)
                return@launch
            }
            // Web links open in the browser.
            if (pushLink.startsWith("http://") || pushLink.startsWith("https://")) {
                runCatching {
                    linkContext.startActivity(
                        android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(pushLink))
                            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
                return@launch
            }
            // A widget's "go on watching": on a fresh start the watch history must be read first.
            if (param("resume") == "1") kotlinx.coroutines.withTimeoutOrNull(2_500L) { viewModel.historyState.first { it is UiState.Success } }
            val item = viewModel.findForPush(pushLink)
            if (item != null) {
                viewModel.openMediaDetail(item)
            } else {
                val q = if (pushLink.startsWith("cinedor://"))
                    runCatching { android.net.Uri.parse(pushLink).getQueryParameter("t") }.getOrNull().orEmpty()
                else pushLink
                exploreFromMe = false
                currentTab = CinedorTab.EXPLORE
                viewModel.onSearchQueryChanged(q)
                viewModel.executeSearch(q)
            }
        }
    }

    // Ask to update when a newer build is published on GitHub Releases.
    com.example.ui.components.AppUpdatePrompt()
    // Premium popup, announcements and maintenance controlled from the Cinedor Console file.
    com.example.ui.components.ConsolePrompts()
    // "Enjoying the movie?" share popup after the watch time set in the Console.
    com.example.ui.components.SharePromptHost()
    // Server 3 files: the site's download pages inside the app, saved by Cinedor's downloader.
    com.example.ui.components.SiteDownloadHost()
    // Language / country category page
    com.example.ui.components.BrowseCatalog.open?.let { target ->
        com.example.ui.components.BrowsePage(
            target = target,
            load = { type, page -> if (target.isRow) viewModel.browseRow(target, type, page) else viewModel.browse(target.kind, target.value, type, page) },
            onOpen = { item ->
                com.example.ui.components.BrowseCatalog.open = null
                openPoster(item)
            },
            onClose = { com.example.ui.components.BrowseCatalog.open = null },
            onForget = { if (target.isRow) viewModel.refreshRows(shelf = target.kind == "shelf") else viewModel.forgetLists() }
        )
    }
    // Full-screen ads before videos and the Premium page (no ads for Premium users).
    com.example.ui.components.FullscreenAdHost()
    if (com.example.ui.components.PremiumCta.open) {
        val adCtx = androidx.compose.ui.platform.LocalContext.current
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { com.example.ui.components.PremiumCta.open = false },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
        ) {
            com.example.ui.components.SilkWindow {
            val again = com.example.ui.components.rememberRefresher { com.example.ui.components.refreshMine(adCtx) }
            com.example.ui.components.PullRefresh(again, Modifier.fillMaxSize(), top = 24.dp) {
            com.example.ui.card.PremiumScreen(
                posters = remember(homeState.feedState) {
                    (homeState.feedState as? UiState.Success)?.data?.let { it.trendingItems + it.banners }.orEmpty()
                        .filter { "Adult" !in it.genres && !com.example.data.remote.CinePulseJsonParser.isAdult(it) }.map { it.posterUrl }.filter { it.isNotBlank() }.distinct().take(12)
                },
                onBack = { com.example.ui.components.PremiumCta.open = false }
            )
            }
            }
        }
    }
    // Download notifications (progress, speed, complete) while the app is open.
    val notifierContext = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(Unit) { com.example.ui.components.DownloadNotifier.run(notifierContext) }

    // 18+ titles are always hidden in the normal app; they only appear in the PIN-locked 18+ Zone.
    LaunchedEffect(preferences.safeMode) {
        if (!preferences.safeMode) viewModel.updateSafeMode(true)
    }
    androidx.compose.runtime.SideEffect {
        com.example.ui.screens.AdultSection.loader = { page -> viewModel.loadAdult(page) }
        com.example.ui.screens.AdultSection.searcher = { q -> viewModel.searchAdult(q) }
    }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(toastMessage) {
        val msg = toastMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeToast()
        }
    }

    // Full-screen offline player for downloaded videos
    val offlineRecord = com.example.ui.components.OfflinePlayback.record
    // A downloaded video has its own sound: the mini player closes.
    LaunchedEffect(offlineRecord) { if (offlineRecord != null && com.example.ui.components.PipState.inAppMini) viewModel.closeDetail() }
    val showScope = androidx.compose.runtime.rememberCoroutineScope()
    if (offlineRecord != null) {
        com.example.ui.components.OfflinePlayerScreen(
            record = offlineRecord,
            // The next episode isn't saved: the show's own page, or a search when it isn't found by name.
            onOpenShow = { show ->
                com.example.ui.components.OfflinePlayback.record = null
                showScope.launch {
                    fun norm(t: String) = t.lowercase().replace(Regex("[^\\p{L}\\p{N}]"), "")
                    val found = viewModel.findForPush(show)?.takeIf { norm(it.title).startsWith(norm(show)) || norm(show).startsWith(norm(it.title)) }
                    platformOpen = null
                    if (found != null) viewModel.openMediaDetail(found) else {
                        viewModel.closeDetail()
                        exploreFromMe = false
                        currentTab = CinedorTab.EXPLORE
                        viewModel.onSearchQueryChanged(show)
                        viewModel.executeSearch(show)
                    }
                }
            },
            onClose = { com.example.ui.components.OfflinePlayback.record = null }
        )
        return
    }

    // Online-only app: without internet only the downloaded videos are available.
    val isOnline = com.example.ui.components.rememberIsOnline()
    var wasOffline by remember { mutableStateOf(false) }
    LaunchedEffect(isOnline) {
        if (!isOnline) wasOffline = true
        else if (wasOffline) { wasOffline = false; viewModel.loadHome(forceRefresh = true) }
    }
    // Coming back to the app: if Home failed while the phone had cut the app's network, load again.
    val shellLifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    val shellScope = androidx.compose.runtime.rememberCoroutineScope()
    val appContext = androidx.compose.ui.platform.LocalContext.current.applicationContext
    androidx.compose.runtime.DisposableEffect(shellLifecycle) {
        var lastHomeRefresh = System.currentTimeMillis()
        var pausedAt = 0L
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e == androidx.lifecycle.Lifecycle.Event.ON_PAUSE) pausedAt = System.currentTimeMillis()
            if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                // After a while in the background the open connections are dead: drop them, wait for
                // the phone's internet to come back, and only then load again. This is what used to
                // show "network problem" right after reopening the app.
                val away = pausedAt > 0L && System.currentTimeMillis() - pausedAt > 20_000
                if (away) com.example.data.remote.HttpPools.evictAll()
                val stale = System.currentTimeMillis() - lastHomeRefresh > 90_000
                val homeFailed = viewModel.homeState.value.feedState is com.example.ui.viewmodel.UiState.Error
                val exploreFailed = viewModel.exploreState.value.itemsState is com.example.ui.viewmodel.UiState.Error
                if (stale || homeFailed || exploreFailed) {
                    lastHomeRefresh = System.currentTimeMillis()
                    shellScope.launch {
                        com.example.data.remote.NetworkErrors.awaitOnline(appContext)
                        if (stale || homeFailed) viewModel.loadHome(forceRefresh = true)
                        if (exploreFailed) viewModel.loadFilteredCatalog(reset = true)
                    }
                }
            }
        }
        shellLifecycle.addObserver(obs)
        onDispose { shellLifecycle.removeObserver(obs) }
    }
    // New uploads (Server 1 + Server 2) appear on their own: Home quietly refreshes every 3 minutes
    // while the app is open, and when coming back to the app after a while.
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(180_000)
            if (shellLifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) viewModel.loadHome(forceRefresh = true)
        }
    }
    if (!isOnline) {
        com.example.ui.components.OfflineOnlyScreen()
        return
    }

    // Full-screen overlay when a media detail/player is active
    Box(modifier = Modifier.fillMaxSize()) {
    // Cinedor Ai looks its suggestions up in the same catalog search as the app.
    androidx.compose.runtime.SideEffect { com.example.ui.components.CinedorAi.searcher = { q -> viewModel.searchTitles(q) } }
    // Cinedor Ai can see what this viewer watched and saved, to suggest from it.
    androidx.compose.runtime.SideEffect {
        com.example.ui.components.CinedorAi.tasteProvider = {
            val watched = history.take(25).joinToString(", ") { it.title }
            val saved = watchlist.take(15).joinToString(", ") { it.title }
            buildString {
                if (watched.isNotBlank()) append("My watch history (newest first): $watched. ")
                if (saved.isNotBlank()) append("My List (saved to watch): $saved.")
                if (isEmpty()) append("I haven't watched anything in Cinedor yet.")
            }
        }
    }
    // Liquid Glass: the floating nav bar blurs the screen content scrolling under it.
    val glassState = remember { dev.chrisbanes.haze.HazeState() }
    androidx.compose.runtime.CompositionLocalProvider(com.example.ui.components.LiquidGlass.LocalState provides glassState) {
    val peekBlur = com.example.ui.components.PosterPeek.item != null && android.os.Build.VERSION.SDK_INT >= 31
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            // Behind the video page nothing is drawn; everything stays in place for coming back.
            .drawWithContent { if (!homeCovered) drawContent() }
            .glassBackground()
            .then(if (peekBlur) Modifier.blur(16.dp) else Modifier)
    ) {
        val useNavRail = maxWidth >= 600.dp

        Scaffold(
            containerColor = androidx.compose.ui.graphics.Color.Transparent,
            snackbarHost = {
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier.padding(bottom = (if (useNavRail) 12.dp else 80.dp) + if (com.example.ui.components.PipState.inAppMini) 72.dp else 0.dp)
                )
            },
            contentWindowInsets = WindowInsets(0, 0, 0, 0)
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                Row(modifier = Modifier.fillMaxSize().hazeSource(glassState)) {
                    if (useNavRail) {
                        NavigationRail(
                            containerColor = ObsidianSurface,
                            contentColor = TextPrimary
                        ) {
                            CinedorTab.entries.filter { it.enabled() && (it == CinedorTab.HOME || it == CinedorTab.TV || it == CinedorTab.ME) }.forEach { tab ->
                                val selected = currentTab == tab
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = {
                                        if (selected && platformOpen == null && !recentOpen && !ultraOpen && actorOpen == null &&
                                            (tab == CinedorTab.TV || tab == CinedorTab.ME || tab == CinedorTab.HOME && homeState.selectedTab == "All")
                                        ) { com.example.ui.components.TabTaps.again(); return@NavigationRailItem }
                                        if (tab == CinedorTab.HOME) {
                                            viewModel.selectHomeTab("All")
                                            com.example.ui.screens.HomeReset.tick++
                                        }
                                        currentTab = tab
                                    },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = tab.label
                                        )
                                    },
                                    label = { Text(tab.label) },
                                    colors = NavigationRailItemDefaults.colors(
                                        selectedIconColor = CrimsonPrimary,
                                        selectedTextColor = TextPrimary,
                                        indicatorColor = CinetorRedSoft,
                                        unselectedIconColor = TextMuted,
                                        unselectedTextColor = TextMuted
                                    ),
                                    modifier = Modifier.guideSpot(if (tab == CinedorTab.TV) "nav_tv" else if (tab == CinedorTab.ME) "nav_me" else "nav_home").testTag(tab.tag)
                                )
                            }
                        }
                    }

                    // One soft movement for every page (Silk.kt). Shorts and YouTube play videos: those are never copied for it.
                    val place = if (currentTab == CinedorTab.EXPLORE) "EXPLORE:$collectionSel" else currentTab.name
                    com.example.ui.components.SilkPages(
                        page = place, depth = placeOf(currentTab, collectionSel), modifier = Modifier.weight(1f).fillMaxSize(),
                        film = currentTab == CinedorTab.REELS || com.example.ui.screens.MusicPage.open
                    ) {
                        val tabStates = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
                        // Winter look: posters wear clear ice on every page except Shorts, which is video.
                        androidx.compose.runtime.CompositionLocalProvider(com.example.ui.components.LocalPosterIce provides (com.example.ui.components.WinterSnow.on && currentTab != CinedorTab.REELS)) {
                        tabStates.SaveableStateProvider(if (currentTab == CinedorTab.ME) "MY_LIST" else currentTab.name) {
                        // K-Drama, C-Drama and Anime are pages of their own: each keeps its own place.
                        androidx.compose.runtime.key(collectionSel.takeIf { currentTab == CinedorTab.EXPLORE }) {
                        when (currentTab) {
                            CinedorTab.HOME -> HomeScreen(
                                onPlayChannel = { viewModel.openTvChannel(it) },
                                onOpenLiveTv = { currentTab = CinedorTab.TV },
                                onOpenPlatform = { platformFromAll = false; platformOpen = it },
                                onOpenRecent = { recentOpen = true },
                                onOpenUltra = { ultraOpen = true },
                                homeState = homeState,
                                preferences = preferences,
                                watchlist = watchlist,
                                history = history,
                                reminders = reminders,
                                onSelectTab = { viewModel.selectHomeTab(it) },
                                onCycleSource = { viewModel.updateSource(it) },
                                onOpenSearch = { exploreFromMe = false; currentTab = CinedorTab.EXPLORE },
                                onGetReady = viewModel::getReady,
                                onOpenMedia = openPoster,
                                onResumeHistory = { entry ->
                                    viewModel.openMediaDetail(
                                        item = entry.toMediaItem(),
                                        initialSeason = entry.season.coerceAtLeast(1),
                                        initialEpisode = entry.episode.coerceAtLeast(1),
                                        resumeMs = entry.positionMs
                                    )
                                },
                                onToggleWatchlist = { viewModel.toggleWatchlist(it) },
                                onRemoveHistory = { viewModel.removeHistoryItem(it) },
                                onToggleReminder = { viewModel.toggleReminder(it) },
                                onSportsClick = { match -> viewModel.openSportsMatch(match) },
                                onRetry = { viewModel.refreshHome() },
                                onLoadMoreCategory = { viewModel.loadMoreCategory() }
                            )

                            CinedorTab.EXPLORE -> if (collectionSel != null) com.example.ui.screens.CollectionHomeScreen(
                                kind = when (collectionSel) {
                                    "kdrama" -> com.example.data.model.ContentKind.KDRAMA
                                    "cdrama" -> com.example.data.model.ContentKind.CDRAMA
                                    else -> com.example.data.model.ContentKind.ANIME
                                },
                                itemsState = exploreState.itemsState,
                                history = history,
                                watchlistIds = watchlist.map { it.contentId }.toSet() + watchlist.map { it.id }.toSet(),
                                onOpenMedia = openPoster,
                                onToggleWatchlist = { viewModel.toggleWatchlist(it) },
                                onResumeHistory = { entry ->
                                    viewModel.openMediaDetail(
                                        item = entry.toMediaItem(),
                                        initialSeason = entry.season.coerceAtLeast(1),
                                        initialEpisode = entry.episode.coerceAtLeast(1),
                                        resumeMs = entry.positionMs
                                    )
                                },
                                onRemoveHistory = { viewModel.removeHistoryItem(it) },
                                onSearch = { collectionSel = null },
                                loadingMore = collectionLoadingMore || collectionRefreshing,
                                refreshing = collectionRefreshing,
                                onRefresh = { viewModel.refreshCollection() },
                                onLoadMore = { viewModel.loadMoreCollection() },
                                homeRows = remember(homeState.feedState, collectionSel) {
                                    com.example.ui.screens.HomeShelves.rows((homeState.feedState as? UiState.Success)?.data, com.example.ui.screens.HomeShelves.pageOf(
                                        when (collectionSel) {
                                            "kdrama" -> com.example.data.model.ContentKind.KDRAMA
                                            "cdrama" -> com.example.data.model.ContentKind.CDRAMA
                                            else -> com.example.data.model.ContentKind.ANIME
                                        }
                                    ))
                                },
                                onRetry = {
                                    viewModel.openCollection(
                                        when (collectionSel) {
                                            "kdrama" -> com.example.data.model.ContentKind.KDRAMA
                                            "cdrama" -> com.example.data.model.ContentKind.CDRAMA
                                            else -> com.example.data.model.ContentKind.ANIME
                                        }
                                    )
                                }
                            ) else ExploreScreen(
                                state = exploreState,
                                onQueryChanged = { viewModel.onSearchQueryChanged(it) },
                                onExecuteSearch = { viewModel.executeSearch(it) },
                                onSelectPlatform = { key, label -> viewModel.selectPlatform(key, label) },
                                onSelectCategoryChip = { viewModel.selectExploreCategoryChip(it) },
                                onUpdateFilter = { cat, genre, yr -> viewModel.updateFilter(cat, genre, yr) },
                                onLoadMore = { viewModel.loadFilteredCatalog(reset = false) },
                                onOpenMedia = openPoster,
                                onRetry = { viewModel.loadFilteredCatalog(reset = true) },
                                onOpenActor = { p -> actorOnTop = false; actorOpen = com.example.data.model.CastMember("tmdb_p_${p.id}", p.name, avatarUrl = p.photo) },
                                onOpenFilm = openFilm
                            )

                            CinedorTab.TV -> com.example.ui.screens.TvScreen(
                                onPlay = { viewModel.openTvChannel(it) }
                            )

                            CinedorTab.REELS -> ReelsScreen(
                                state = reelsState,
                                onEnsureLoaded = { viewModel.ensureReelsLoaded() },
                                onLoadMore = { viewModel.loadReels(reset = false) },
                                onOpenFullMedia = { viewModel.openMediaDetail(it) },
                                onToggleWatchlist = { viewModel.toggleWatchlist(it) },
                                onRetry = { viewModel.loadReels(reset = true) },
                                onRefresh = { viewModel.refreshReels() }
                            )

                            CinedorTab.MY_LIST, CinedorTab.ME -> LibraryProfileScreen(
                                mode = if (currentTab == CinedorTab.MY_LIST) LibraryMode.MY_LIST else LibraryMode.ME,
                                preferences = preferences,
                                watchlist = watchlist,
                                history = history,
                                reminders = reminders,
                                apiStatus = apiStatus,
                                isDualSiteActive = isDualSiteActive,
                                // The pictures behind the sign-in page: what Home shows now.
                                posters = remember(homeState.feedState) {
                                    (homeState.feedState as? UiState.Success)?.data?.let { it.trendingItems + it.banners }.orEmpty()
                                        .map { it.posterUrl }.filter { it.isNotBlank() }.distinct().take(16)
                                },
                                // Wide pictures for the Settings page (Home never holds 18+; checked again to be safe).
                                wideArt = remember(homeState.feedState) {
                                    (homeState.feedState as? UiState.Success)?.data?.banners.orEmpty()
                                        .filter { "Adult" !in it.genres && !com.example.data.remote.CinePulseJsonParser.isAdult(it) }
                                        .map { it.backdropUrl.ifBlank { it.posterUrl } }.filter { it.isNotBlank() }.distinct().take(6)
                                },
                                onOpenMedia = openPoster,
                                onResumeHistory = { entry ->
                                    viewModel.openMediaDetail(
                                        item = entry.toMediaItem(),
                                        initialSeason = entry.season.coerceAtLeast(1),
                                        initialEpisode = entry.episode.coerceAtLeast(1),
                                        resumeMs = entry.positionMs
                                    )
                                },
                                onRemoveHistory = { viewModel.removeHistoryItem(it) },
                                onClearHistory = { viewModel.clearAllHistory() },
                                onRemoveReminder = { rem ->
                                    viewModel.toggleReminder(
                                        MediaItem(
                                            id = rem.contentId,
                                            title = rem.title,
                                            posterUrl = rem.posterUrl,
                                            releaseDate = rem.releaseDate
                                        )
                                    )
                                },
                                onUpdateSource = { viewModel.updateSource(it) },
                                onUpdateLanguage = { com.example.i18n.Lang.choose(posterContext, it.code); viewModel.updateLanguage(it) },
                                onUpdateSafeMode = { viewModel.updateSafeMode(it) },
                                onSaveApiKey = { viewModel.updateCustomApiKey(it) },
                                onCheckApiStatus = { viewModel.checkApiStatus() },
                                onOpenTab = { name ->
                                    exploreFromMe = name == "explore"
                                    currentTab = when (name) {
                                        "explore" -> CinedorTab.EXPLORE
                                        "shorts" -> CinedorTab.REELS
                                        else -> CinedorTab.MY_LIST
                                    }
                                },
                                onOpenCollection = { kind ->
                                    // Only real K-Dramas / C-Dramas / anime (shared rule), never movies or clips.
                                    viewModel.openCollection(
                                        when (kind) {
                                            "kdrama" -> com.example.data.model.ContentKind.KDRAMA
                                            "cdrama" -> com.example.data.model.ContentKind.CDRAMA
                                            else -> com.example.data.model.ContentKind.ANIME
                                        }
                                    )
                                    collectionSel = kind
                                    currentTab = CinedorTab.EXPLORE
                                }
                            )
                        }
                        }
                        }
                        }
                    }
                }

                // The numbers on the platforms, when Home has long been drawn.
                val countIn = androidx.compose.ui.platform.LocalContext.current.applicationContext
                LaunchedEffect(Unit) { kotlinx.coroutines.delay(12_000); com.example.ui.screens.PlatformCounts.refresh(countIn) { key, page -> viewModel.platformTitles(key, page) } }
                val platform = platformOpen
                val actorHere = actorOpen != null && !actorOnTop
                val above = when {
                    actorHere -> "actor:${actorOpen?.id}"
                    currentTab != CinedorTab.HOME -> null
                    ultraOpen -> "ultra"
                    recentOpen -> "recent"
                    platform != null -> "platform:$platform"
                    else -> null
                }
                com.example.ui.components.SilkPages(above, when (above) { null -> 0; "platform:" -> 1; else -> 2 }, Modifier.fillMaxSize(), over = true) {
                if (platform != null && currentTab == CinedorTab.HOME) androidx.compose.runtime.CompositionLocalProvider(com.example.ui.components.LocalPosterIce provides com.example.ui.components.WinterSnow.on) {
                    com.example.ui.screens.PlatformScreen(
                        key = platform,
                        load = { key, page -> viewModel.platformTitles(key, page) },
                        onPick = { platformFromAll = true; platformOpen = it },
                        onOpenMedia = openPoster,
                        onBack = closePlatform
                    )
                }

                if ((recentOpen || ultraOpen) && currentTab == CinedorTab.HOME || actorHere) androidx.compose.runtime.CompositionLocalProvider(com.example.ui.components.LocalPosterIce provides com.example.ui.components.WinterSnow.on) {
                    if (recentOpen && currentTab == CinedorTab.HOME) com.example.ui.screens.RecentAddedScreen(
                        state = recentState,
                        onLoadMore = { viewModel.loadMoreRecent() },
                        onRefresh = { viewModel.refreshRecent() },
                        onSearch = { exploreFromMe = false; currentTab = CinedorTab.EXPLORE },
                        onOpenMedia = openPoster,
                        onBack = { recentOpen = false }
                    )
                    if (ultraOpen && currentTab == CinedorTab.HOME) com.example.ui.screens.UltraScreen(
                        onSearch = { exploreFromMe = false; currentTab = CinedorTab.EXPLORE },
                        onOpenMedia = openPoster,
                        onBack = { ultraOpen = false }
                    )
                    if (actorHere) actorPage()
                }
                }

                // Winter snow over every page: above it, under the bottom bar and the small player.
                if (currentTab != CinedorTab.REELS && !homeCovered && !com.example.ui.screens.MusicPage.playing && !com.example.ui.components.CinedorAi.overlayOpen) com.example.ui.components.WinterSnowOverlay(plain = platform != null || recentOpen || ultraOpen || actorHere)

                // Premium 3D Sculpted 5-Tab Bottom Bar with Raised Domed-Glass Center "Shorts" Orb
                if (!useNavRail && !com.example.ui.components.CinedorAi.isOpen && !com.example.ui.screens.MusicPage.open) {
                    val activeDestination = when (currentTab) {
                        CinedorTab.HOME -> CinedorNavDestination.HOME
                        CinedorTab.TV -> CinedorNavDestination.TV
                        // K-Drama / C-Drama / Anime open the catalog in Explore and stay lit there.
                        CinedorTab.EXPLORE -> when (collectionSel) {
                            "kdrama" -> CinedorNavDestination.K_DRAMA
                            "cdrama" -> CinedorNavDestination.C_DRAMA
                            "anime" -> CinedorNavDestination.ANIME
                            // Search: no tab is lit, unless it was opened from the Me page.
                            else -> if (exploreFromMe) CinedorNavDestination.ME else null
                        }
                        // Shorts / My List open from the Me page, so Me stays lit.
                        CinedorTab.REELS, CinedorTab.MY_LIST, CinedorTab.ME -> CinedorNavDestination.ME
                    }
                    CinedorPremium3DNavBar(
                        currentDestination = activeDestination,
                        shortsThumbUrl = shortsThumbUrl,
                        onSelectDestination = { dest ->
                            // The open page's own icon: back to its top, or a refresh when already there.
                            if (dest == activeDestination && platformOpen == null && !recentOpen && !ultraOpen && actorOpen == null &&
                                (dest == CinedorNavDestination.K_DRAMA || dest == CinedorNavDestination.C_DRAMA || dest == CinedorNavDestination.ANIME ||
                                    dest == CinedorNavDestination.TV || dest == CinedorNavDestination.ME && currentTab == CinedorTab.ME ||
                                    dest == CinedorNavDestination.HOME && homeState.selectedTab == "All")
                            ) { com.example.ui.components.TabTaps.again(); return@CinedorPremium3DNavBar }
                            if (dest == CinedorNavDestination.K_DRAMA || dest == CinedorNavDestination.C_DRAMA || dest == CinedorNavDestination.ANIME) {
                                collectionSel = when (dest) {
                                    CinedorNavDestination.K_DRAMA -> "kdrama"
                                    CinedorNavDestination.C_DRAMA -> "cdrama"
                                    else -> "anime"
                                }
                                viewModel.openCollection(
                                    when (dest) {
                                        CinedorNavDestination.K_DRAMA -> com.example.data.model.ContentKind.KDRAMA
                                        CinedorNavDestination.C_DRAMA -> com.example.data.model.ContentKind.CDRAMA
                                        else -> com.example.data.model.ContentKind.ANIME
                                    }
                                )
                                currentTab = CinedorTab.EXPLORE
                                actorOpen = null
                                return@CinedorPremium3DNavBar
                            }
                            collectionSel = null
                            platformOpen = null
                            recentOpen = false; ultraOpen = false
                            actorOpen = null
                            exploreFromMe = false
                            // Home always opens on "For You" at the top, whichever tab (Movies, Series…) was open.
                            if (dest == CinedorNavDestination.HOME) {
                                viewModel.selectHomeTab("All")
                                com.example.ui.screens.HomeReset.tick++
                            }
                            currentTab = when (dest) {
                                CinedorNavDestination.HOME -> CinedorTab.HOME
                                CinedorNavDestination.K_DRAMA, CinedorNavDestination.C_DRAMA, CinedorNavDestination.ANIME -> CinedorTab.EXPLORE
                                CinedorNavDestination.EXPLORE -> CinedorTab.EXPLORE
                                CinedorNavDestination.TV -> CinedorTab.TV
                                CinedorNavDestination.REELS -> CinedorTab.REELS
                                CinedorNavDestination.MY_LIST -> CinedorTab.MY_LIST
                                CinedorNavDestination.ME -> CinedorTab.ME
                            }
                        },
                        modifier = Modifier.align(Alignment.BottomCenter)
                    )
                }
            }
        }
        // Floating Cinedor button: tap = Cinedor Ai, drag = move it anywhere, drop on ✕ = hide.
        val bubbleCtx = androidx.compose.ui.platform.LocalContext.current
        androidx.compose.runtime.LaunchedEffect(Unit) { com.example.ui.components.AiBubbleState.load(bubbleCtx) }
        if (!com.example.ui.components.CinedorAi.isOpen && !com.example.ui.components.CinedorAi.overlayOpen &&
            com.example.ui.components.RemoteConsole.on(com.example.data.remote.AppSections.AI) &&
            currentTab != CinedorTab.REELS && !com.example.ui.screens.MusicPage.playing &&
            !com.example.ui.components.AiBubbleState.hidden
        ) {
            val dens = androidx.compose.ui.platform.LocalDensity.current
            FloatingAiBubble(
                areaWidthPx = with(dens) { maxWidth.toPx() },
                areaHeightPx = with(dens) { maxHeight.toPx() },
                onOpen = { com.example.ui.components.CinedorAi.overlayOpen = true }
            )
        }
        if (com.example.ui.components.CinedorAi.overlayOpen) {
            com.example.ui.components.CinedorAiScreen(
                onBack = { com.example.ui.components.CinedorAi.overlayOpen = false },
                onSearch = { q -> viewModel.searchTitles(q) },
                onOpenMedia = { item ->
                    com.example.ui.components.CinedorAi.overlayOpen = false
                    openPoster(item)
                }
            )
        }
    }
    }

    // Pieces of broken poster ice fall over whatever page opens.
    Box(Modifier.fillMaxSize().zIndex(1f)) { com.example.ui.components.IceShardsOverlay() }

    // Detail / player on top (full screen, or an in-app floating mini player)
    val selectedDetail = detailState.selectedItem
    LaunchedEffect(selectedDetail?.id) {
        // Not after changing the language from the player's Audio menu: that is the same title.
        if (selectedDetail != null && !viewModel.consumeDubSwitch()) com.example.ui.components.FullscreenAds.maybeShow()
    }
    androidx.compose.runtime.SideEffect {
        com.example.ui.components.TvRemote.liveChannelId = selectedDetail?.takeIf { it.source == "tv" }?.id
        com.example.ui.components.TvRemote.openChannel = { viewModel.openTvChannel(it) }
    }
    if (selectedDetail != null) {
        val detailDocId = sanitizeLocalDocId(selectedDetail.id, selectedDetail.title)
        val inWatchlist = watchlist.any { it.id == detailDocId || it.contentId == selectedDetail.id }

        val mini = com.example.ui.components.PipState.inAppMini && !com.example.ui.components.PipState.inPip
        val shownItem = (detailState.detailState as? UiState.Success)?.data
        // 18+ by the poster or by the details that came after it: no mini player.
        val miniAllowed = com.example.ui.components.MiniPlayer.allowed(selectedDetail) && shownItem?.item?.let { com.example.ui.components.MiniPlayer.allowed(it) } != false
        androidx.compose.runtime.SideEffect { com.example.ui.components.PipState.miniAllowed = miniAllowed && com.example.ui.account.MyControls.on("mini") }
        // Never two sounds at once: Shorts and Music close the mini player.
        val otherSound = currentTab == CinedorTab.REELS || com.example.music.MusicPlayer.isPlaying || com.example.ui.screens.MusicPage.playing || com.example.music.MusicStage.open != null
        LaunchedEffect(mini, otherSound) { if (mini && otherSound) viewModel.closeDetail() }
        // The poster preview plays its own video: the mini player waits meanwhile.
        val peeking = com.example.ui.components.PosterPeek.item != null
        androidx.compose.runtime.DisposableEffect(mini && peeking) {
            val waits = mini && peeking && com.example.ui.components.PipState.videoPlaying
            if (waits) com.example.ui.components.PipState.togglePlay?.invoke()
            onDispose {
                if (waits && com.example.ui.components.PipState.inAppMini && !com.example.ui.components.PipState.videoPlaying) com.example.ui.components.PipState.togglePlay?.invoke()
            }
        }
        Box(Modifier.fillMaxSize()) {
            com.example.ui.components.PlayerHost(
                mini = mini,
                title = shownItem?.item?.title ?: selectedDetail.title,
                episode = if (shownItem?.seasons?.isNotEmpty() == true) "S${detailState.selectedSeason} E${detailState.selectedEpisode}" else "",
                live = selectedDetail.source == "tv",
                overInput = com.example.ui.components.CinedorAi.isOpen || com.example.ui.components.CinedorAi.overlayOpen,
                onExpand = { com.example.ui.components.PipState.inAppMini = false },
                onClose = { viewModel.closeDetail() }
            ) {
                // The parts under the player settle in; the player itself is left alone.
                com.example.ui.components.SilkIn(selectedDetail.id) {
                com.example.ui.components.SilkWhen(shownItem != null)
                DetailPlayerScreen(
                    onForYou = { viewModel.forYou(it) },
                    miniMode = mini,
                    onExpandMini = { com.example.ui.components.PipState.inAppMini = false },
                    onCloseMini = { viewModel.closeDetail() },
                    state = detailState,
                    isInWatchlist = inWatchlist,
                    // Back while watching: the video goes on in the mini player.
                    onBack = { if (!com.example.ui.components.MiniPlayer.leave()) viewModel.closeDetail() },
                    onToggleWatchlist = { viewModel.toggleWatchlist(it) },
                    onSelectEpisode = { se, ep -> viewModel.selectEpisode(se, ep) },
                    onEpisodeStarted = viewModel::episodeStarted,
                    onSelectStream = { viewModel.selectStreamOption(it) },
                    onSelectCaption = { viewModel.selectCaptionTrack(it) },
                    onRetryStream = { viewModel.refreshCurrentStream() },
                    onRetryDetail = { viewModel.openMediaDetail(selectedDetail) },
                    onOpenRelated = openPoster,
                    onOpenStaff = { actorOnTop = true; actorOpen = it },
                    onProgressUpdate = { pos, dur -> com.example.ui.account.Plans.played(appContext, selectedDetail, pos, dur); viewModel.onPlaybackProgress(pos, dur) },
                    onStreamExhausted = { failed, httpCode -> viewModel.fallbackToNextStream(failed, httpCode) },
                    onFetchEpisodeStreams = { it, se, ep -> viewModel.streamsForEpisode(it, se, ep) },
                    onFetchCopyFiles = { it, copies, se, ep -> viewModel.filesOfCopies(it, copies, se, ep) },
                    onFindVersions = { viewModel.versionsOf(it) },
                    onDubsShown = viewModel::dubsShown,
                    onSwitchDub = { viewModel.switchDub(it) }
                )
                }
            }
            if (!mini) com.example.ui.components.TvRemoteOverlay()
            if (!mini) {
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
            }
        }
    }
    // The actor's page over the title it was opened from; the video there waits meanwhile.
    val actorOver = actorOpen != null && actorOnTop && selectedDetail != null
    LaunchedEffect(actorOnTop, selectedDetail == null) { if (actorOnTop && selectedDetail == null) { actorOnTop = false; actorOpen = null } }
    androidx.compose.runtime.DisposableEffect(actorOver) {
        val waits = actorOver && com.example.ui.components.PipState.videoPlaying
        if (waits) com.example.ui.components.PipState.togglePlay?.invoke()
        val id = selectedDetail?.id
        onDispose {
            // Back to the same title: it goes on. Another film was picked: nothing to resume.
            if (waits && viewModel.detailState.value.selectedItem?.id == id && !com.example.ui.components.PipState.videoPlaying) com.example.ui.components.PipState.togglePlay?.invoke()
        }
    }
    if (actorOver) {
        androidx.activity.compose.BackHandler { actorOpen = null }
        Box(Modifier.fillMaxSize()) {
            androidx.compose.runtime.CompositionLocalProvider(com.example.ui.components.LocalPosterIce provides com.example.ui.components.WinterSnow.on) { com.example.ui.components.SilkIn { actorPage() } }
            com.example.ui.components.WinterSnowOverlay(plain = true)
        }
    }
    // A YouTube song, big or as a card over any page. Shorts and the poster preview have their own sound.
    val otherVideo = currentTab == CinedorTab.REELS || com.example.ui.components.PosterPeek.item != null
    LaunchedEffect(otherVideo) { if (otherVideo) com.example.music.MusicStage.close() }
    val aiOpen = com.example.ui.components.CinedorAi.isOpen || com.example.ui.components.CinedorAi.overlayOpen
    Box(Modifier.fillMaxSize().zIndex(1f)) {
        val noMenu = selectedDetail != null && !com.example.ui.components.PipState.inAppMini || androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 600 && !com.example.ui.screens.MusicPage.open
        com.example.music.MusicStageHost(bottom = if (noMenu) 14.dp else 112.dp, atTop = aiOpen)
    }
    androidx.compose.runtime.SideEffect { com.example.ui.screens.MusicPage.openFilm = openFilm }
    filmLookup?.let { com.example.ui.screens.FilmLookupSheet(it) { filmLookup = null } }
    // Android's floating window with a free song.
    if (com.example.ui.components.PipState.music && com.example.ui.components.PipState.inPip) {
        LaunchedEffect(com.example.music.MusicPlayer.isPlaying) { com.example.ui.components.PipState.refresh?.invoke() }
        com.example.music.MusicPlayer.current?.let { t -> Box(Modifier.fillMaxSize().zIndex(5f)) { com.example.ui.screens.MusicPipCard(t) } }
    }
    // Long-press on a poster: the film plays in a pop-up card over the blurred screen.
    androidx.compose.runtime.SideEffect {
        com.example.ui.components.PosterPeek.streamsOf = { m ->
            val series = m.isSeriesLike
            viewModel.streamsForEpisode(m, if (series) 1 else 0, if (series) 1 else 0).first
        }
    }
    com.example.ui.components.PosterPeekOverlay(
        inList = { m -> val id = sanitizeLocalDocId(m.id, m.title); watchlist.any { it.id == id || it.contentId == m.id } },
        onPlay = { m, at -> viewModel.openMediaDetail(m, resumeMs = at) },
        onToggleList = { viewModel.toggleWatchlist(it) },
        onDownload = { viewModel.openMediaDetail(it) }
    )
    // The first time on a page: small tickets show what is where.
    val guidePage = when {
        !com.example.ui.components.AppGate.ready || com.example.ui.account.LoginGate.open || com.example.ui.components.PipState.inPip || com.example.ui.components.PosterPeek.item != null ||
            com.example.ui.components.CinedorAi.isOpen || com.example.ui.components.CinedorAi.overlayOpen || actorOver || filmLookup != null -> null
        selectedDetail != null -> when {
            com.example.ui.components.PipState.inAppMini || selectedDetail.source == "tv" -> null
            "player" in com.example.ui.components.AppGuide.spots -> com.example.ui.components.AppGuide.Page.PLAYER
            else -> com.example.ui.components.AppGuide.Page.TITLE
        }
        platformOpen != null || recentOpen || ultraOpen || actorOpen != null -> null
        currentTab == CinedorTab.HOME && homeState.selectedTab == "All" -> com.example.ui.components.AppGuide.Page.HOME
        currentTab == CinedorTab.TV -> com.example.ui.components.AppGuide.Page.TV
        currentTab == CinedorTab.ME -> com.example.ui.components.AppGuide.Page.ME
        else -> null
    }
    Box(Modifier.fillMaxSize().zIndex(2f)) {
        // The admin's popups come 1.8 s after the start; the guide waits for them.
        com.example.ui.components.AppGuideHost(guidePage, afterMs = if (guidePage == com.example.ui.components.AppGuide.Page.HOME) 2600L else 900L)
    }
    }
    // Over everything, menu included.
    com.example.ui.account.LoginGateHost(
        posters = remember(homeState.feedState) {
            (homeState.feedState as? UiState.Success)?.data?.let { it.trendingItems + it.banners }.orEmpty()
                .filter { "Adult" !in it.genres && !com.example.data.remote.CinePulseJsonParser.isAdult(it) }
                .map { it.posterUrl }.filter { it.isNotBlank() }.distinct().take(16)
        }
    )
}
