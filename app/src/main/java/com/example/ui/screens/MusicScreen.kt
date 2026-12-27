package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.i18n.Text
import com.example.music.*
import com.example.ui.components.MusicBall
import com.example.ui.components.MusicLook
import com.example.ui.components.MusicTabItem
import com.example.ui.components.MusicWaveMenu
import com.example.ui.components.WaveEdge
import com.example.ui.theme.OutfitFontFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Big banner on the Me page that opens Music. */
@Composable
fun MusicHubBanner(onClick: () -> Unit) {
    Row(
        Modifier
            .padding(horizontal = 16.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(Brush.linearGradient(listOf(MusicLook.accent, com.example.ui.theme.CinetorRedDark)))
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(46.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.2f)), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = Color.White, modifier = Modifier.size(26.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("Cinedor Music", color = Color.White, fontWeight = FontWeight.Black, fontSize = 18.sp)
            Text(
                MusicPlayer.current?.let { "Now playing · ${it.title}" } ?: "Free songs · search · favourites",
                color = Color.White.copy(alpha = 0.85f), fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        Icon(if (MusicPlayer.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.White)
    }
}

/** What the YouTube player screen is playing. */
private data class YtOpen(val queue: List<Track>, val start: Int, val playlistId: String?, val title: String)

private val menu = listOf(
    MusicTabItem(Icons.Rounded.MusicNote, "Songs", "music_songs"), MusicTabItem(Icons.Outlined.StarOutline, "New", "music_new"),
    MusicTabItem(Icons.Rounded.Mic, "Artists", "music_artists"), MusicTabItem(Icons.Rounded.FavoriteBorder, "Favourites", "music_favourites")
)

/** The chip after the languages: the free songs, which also play with the screen off. */
private const val FREE = "free"

/** Music: songs by language, new ones, artists, favourites and search, with its own wave menu. */
@Composable
fun MusicScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    remember { MusicLibrary.load(context); MusicSource.load(context) }
    DisposableEffect(Unit) { MusicPage.open = true; onDispose { MusicPage.open = false; MusicPage.playing = false } }

    var tab by rememberSaveable { mutableIntStateOf(0) }
    var lang by rememberSaveable { mutableStateOf(SongLang.BANGLA.code) }
    var genre by rememberSaveable { mutableStateOf("All") }
    var artist by remember { mutableStateOf<Artist?>(null) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var ytOpen by remember { mutableStateOf<YtOpen?>(null) }
    var playerOpen by remember { mutableStateOf(false) }
    // YouTube songs come once the worker or the admin's key answers; until then the free ones.
    var youTube by remember { mutableStateOf(context.getSharedPreferences("cinedor_music", 0).getBoolean("yt", false)) }
    var tick by remember { mutableIntStateOf(0) }
    val lists = remember { mutableStateMapOf<String, List<Track>>() }
    SideEffect { MusicPage.playing = ytOpen != null || playerOpen }

    val config = com.example.ui.components.RemoteConsole.config
    val adminSongs = remember(config) { MusicApi.adminTracks() }
    val playlists = config?.musicPlaylists.orEmpty()

    fun play(list: List<Track>, i: Int) {
        val t = list.getOrNull(i) ?: return
        val same = list.filter { it.isYouTube == t.isYouTube }
        val at = same.indexOfFirst { it.id == t.id }.coerceAtLeast(0)
        if (t.isYouTube) ytOpen = YtOpen(same, at, null, "") else {
            if (MusicPlayer.current?.id != t.id || !MusicPlayer.isPlaying) MusicPlayer.play(context, same, at)
            playerOpen = true
        }
    }

    BackHandler { when { searching -> searching = false; artist != null -> artist = null; tab != 0 -> tab = 0; else -> onBack() } }

    suspend fun freeOf(code: String) = runCatching {
        when (code) { "bn" -> MusicApi.search("bangla song"); "hi" -> MusicApi.search("hindi song"); else -> MusicApi.trending() }
    }.getOrDefault(emptyList())

    fun keyNow() = when (tab) { 0 -> "songs_$lang"; 1 -> if (youTube && SongLang.entries.any { it.code == lang }) "new_$lang" else "week_$genre"; else -> "" }
    // Read inside the items themselves: an item that is already on the page must see the new songs.
    fun songsNow() = lists[keyNow()]
    val key = keyNow()
    suspend fun fetch(k: String, again: Boolean) {
        val code = k.substringAfter('_')
        val l = SongLang.entries.firstOrNull { it.code == code }
        var got = emptyList<Track>()
        when {
            k.startsWith("week_") -> got = runCatching { MusicApi.trending(code) }.getOrDefault(emptyList())
            k.startsWith("new_") && l != null -> got = MusicSource.fresh(l, again).ifEmpty { MusicSource.songs(l, again).drop(1) }
            l != null -> {
                got = MusicSource.songs(l, again)
                val yes = got.isNotEmpty()
                if (yes != youTube) { youTube = yes; context.getSharedPreferences("cinedor_music", 0).edit().putBoolean("yt", yes).apply() }
            }
        }
        if (got.isEmpty() && !k.startsWith("week_")) got = freeOf(code)
        if (got.isNotEmpty() || k !in lists) lists[k] = got
    }
    LaunchedEffect(key, tick) { withContext(Dispatchers.Main) { if (key.isNotEmpty() && lists[key].isNullOrEmpty()) { lists.remove(key); fetch(key, false) } } }
    LaunchedEffect(MusicPlayer.isPlaying) { while (MusicPlayer.isPlaying) { MusicPlayer.tick(); delay(500) } }

    val again = com.example.ui.components.rememberRefresher(key) {
        MusicSource.forget()
        com.example.ui.components.RemoteConsole.refresh()
        if (key.isNotEmpty()) withContext(Dispatchers.Main) { fetch(key, true) }
    }
    val bottom = (if (MusicPlayer.current != null) 196.dp else 122.dp) + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val barTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    Box(Modifier.fillMaxSize().background(MusicLook.page)) {
        when {
            searching -> MusicSearch(bottom, { searching = false }) { l, i -> play(l, i) }
            artist != null -> ArtistPage(artist!!, bottom, { artist = null }) { l, i -> play(l, i) }
            else -> com.example.ui.components.PullRefresh(again, Modifier.fillMaxSize(), top = barTop) {
                val states = List(4) { rememberLazyListState() }
                LazyColumn(Modifier.fillMaxSize().testTag("music_list"), states[tab], contentPadding = PaddingValues(bottom = bottom)) {
                    when (tab) {
                        0, 1 -> {
                            val list = lists[key]
                            item("hero") { SongHero(songsNow()?.firstOrNull(), onBack, { searching = true }) { play(songsNow().orEmpty(), 0) } }
                            item("chips") {
                                MusicChips(
                                    if (tab == 1 && !youTube) MusicApi.genres.map { it to it } else SongLang.entries.map { it.code to it.label } + (if (youTube && tab == 0) listOf(FREE to "Free songs") else emptyList()),
                                    if (tab == 1 && !youTube) genre else lang
                                ) { if (tab == 1 && !youTube) genre = it else lang = it }
                            }
                            if (tab == 0 && MusicPlayer.current != null) item("battery") { BatteryTip() }
                            when {
                                list == null -> item("wait") { Box(Modifier.fillMaxWidth().height(200.dp), Alignment.Center) { CircularProgressIndicator(color = MusicLook.accent) } }
                                list.isEmpty() -> item("none") { MusicNote("Songs are not loading", "Check your internet and try again.", "Try again") { lists.remove(key); MusicSource.forget(); tick++ } }
                                else -> songRows(list, 1) { play(songsNow() ?: list, it) }
                            }
                            if (tab == 0 && playlists.isNotEmpty()) {
                                item("pl_t") { MusicHeading("Playlists") }
                                item("pl") {
                                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                        items(playlists, key = { "pl_" + it.id }) { pl ->
                                            Column(Modifier.width(168.dp).clip(RoundedCornerShape(22.dp)).clickable {
                                                scope.launch {
                                                    val songs = MusicSource.playlist(pl.id)
                                                    ytOpen = if (songs.isNotEmpty()) YtOpen(songs, 0, null, pl.title) else YtOpen(emptyList(), 0, pl.id, pl.title)
                                                }
                                            }) {
                                                SongPicture(pl.cover, Modifier.fillMaxWidth().height(96.dp).clip(RoundedCornerShape(22.dp)))
                                                androidx.compose.material3.Text(pl.title, color = MusicLook.ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(8.dp))
                                            }
                                        }
                                    }
                                }
                            }
                            if (tab == 0 && adminSongs.isNotEmpty()) { item("ad_t") { MusicHeading("Cinedor picks") }; songRows(adminSongs, 0, "ad") { play(adminSongs, it) } }
                        }
                        2 -> {
                            item("head") { WaveHead("Artists", onBack) { searching = true } }
                            if (youTube) SongLang.entries.forEach { l ->
                                item("a_" + l.code) { MusicHeading(l.label) }
                                artistRows(MusicSource.artists.getValue(l)) { artist = it }
                            } else {
                                val from = lists.values.flatten().filter { !it.isYouTube && it.artist.isNotBlank() }.distinctBy { it.artist }.take(30).map { Artist(it.artist, it.cover) }
                                if (from.isEmpty()) item("none") { MusicNote("Songs are not loading", "Check your internet and try again.", "Try again") { tab = 0; tick++ } }
                                else artistRows(from) { artist = it }
                            }
                        }
                        else -> {
                            item("head") { WaveHead("Favourites", onBack) { searching = true } }
                            val fav = MusicLibrary.favorites; val rec = MusicLibrary.recent
                            if (fav.isEmpty()) item("nofav") { MusicNote("No favourites yet", "Tap the heart on any song to keep it here.") } else songRows(fav, 0, "f") { play(fav, it) }
                            if (rec.isNotEmpty()) {
                                item("rec_t") { MusicHeading("Recent", "Clear") { MusicLibrary.clearRecent(context) } }
                                songRows(rec, 0, "r") { play(rec, it) }
                            }
                        }
                    }
                }
            }
        }
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().imePadding().padding(bottom = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            MusicPlayer.current?.let { SmallPlayer(it) { playerOpen = true } }
            if (!searching) MusicWaveMenu(menu, tab) { artist = null; if (tab == it && it < 2) scope.launch { again.start() }; tab = it }
        }
        if (playerOpen) MusicPlayer.current?.let { BackHandler { playerOpen = false }; FreeSongPage(it) { playerOpen = false } }
        ytOpen?.let { o -> YouTubePlayerScreen(o.queue, o.start, o.playlistId, o.title) { ytOpen = null } }
    }
}

private fun LazyListScope.songRows(list: List<Track>, from: Int, tag: String = "s", onPlay: (Int) -> Unit) {
    items((from until list.size).toList(), key = { "${tag}_${it}_${list[it].id}" }) { i -> SongRow(list[i]) { onPlay(i) } }
}

private fun LazyListScope.artistRows(list: List<Artist>, onOpen: (Artist) -> Unit) {
    items(list.chunked(3), key = { "ar_" + it.first().name }) { three ->
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(12.dp)) {
            three.forEach { a ->
                Column(Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).clickable { onOpen(a) }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.fillMaxWidth().aspectRatio(1f).padding(4.dp).shadow(8.dp, CircleShape).clip(CircleShape).background(MusicLook.ribbon)) {
                        AsyncImage(a.photo, null, Modifier.fillMaxSize(), alignment = Alignment.TopCenter, contentScale = ContentScale.Crop)
                    }
                    androidx.compose.material3.Text(a.name, color = MusicLook.ink, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.padding(vertical = 5.dp))
                }
            }
            repeat(3 - three.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

/** The first song: its picture with the red wave under it and the play ball on the wave. */
@Composable
private fun SongHero(t: Track?, onBack: () -> Unit, onSearch: () -> Unit, onPlay: () -> Unit) {
    val high: Dp = (LocalConfiguration.current.screenHeightDp * 0.51f).dp.coerceIn(300.dp, 470.dp) + WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    HeroPicture(t?.cover.orEmpty(), t?.title.orEmpty(), t?.artist.orEmpty(), high, onBack, onSearch, t != null, onPlay)
}

@Composable
private fun HeroPicture(picture: String, title: String, under: String, high: Dp, onBack: () -> Unit, onSearch: (() -> Unit)?, canPlay: Boolean, onPlay: () -> Unit) {
    Box(Modifier.fillMaxWidth().height(high + 6.dp).testTag("music_hero")) {
        Box(Modifier.fillMaxWidth().height(high).clip(WaveEdge(28.dp)).background(MusicLook.ribbon))
        Box(Modifier.fillMaxWidth().height(high).clip(WaveEdge()).background(MusicLook.ribbon)) {
            if (picture.isNotBlank()) AsyncImage(picture, null, Modifier.fillMaxSize(), alignment = if (onSearch == null) Alignment.TopCenter else Alignment.Center, contentScale = ContentScale.Crop)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.55f), 0.34f to Color.Black.copy(alpha = 0.28f), 0.62f to Color.Transparent)))
        }
        Column(Modifier.statusBarsPadding().padding(horizontal = 16.dp)) {
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), Arrangement.SpaceBetween) {
                MusicGlassButton(Icons.AutoMirrored.Rounded.ArrowBack, "Back", onClick = onBack)
                if (onSearch != null) MusicGlassButton(Icons.Rounded.Search, "Search", onClick = onSearch)
            }
            val n = title.length
            androidx.compose.material3.Text(
                title, color = Color.White, fontFamily = OutfitFontFamily, fontWeight = FontWeight.SemiBold,
                fontSize = when { n <= 14 -> 42.sp; n <= 28 -> 30.sp; else -> 23.sp }, lineHeight = when { n <= 14 -> 48.sp; n <= 28 -> 36.sp; else -> 29.sp },
                maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 8.dp, top = 8.dp)
            )
            androidx.compose.material3.Text(under, color = Color.White, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 9.dp, top = 2.dp))
        }
        if (canPlay) MusicBall(Icons.Rounded.PlayArrow, "Play", 72.dp, Modifier.align(Alignment.BottomEnd).padding(end = 28.dp, bottom = 26.dp), iconSize = 40.dp, onClick = onPlay)
    }
}

/** The head of a page without a picture. */
@Composable
private fun WaveHead(title: String, onBack: () -> Unit, onSearch: (() -> Unit)?) {
    Box(Modifier.fillMaxWidth().padding(bottom = 6.dp).clip(WaveEdge(room = 14.dp)).background(MusicLook.ribbon)) {
        Row(Modifier.statusBarsPadding().fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 98.dp), verticalAlignment = Alignment.CenterVertically) {
            MusicGlassButton(Icons.AutoMirrored.Rounded.ArrowBack, "Back", onClick = onBack)
            Text(title, color = Color.White, fontFamily = OutfitFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 27.sp, maxLines = 1, modifier = Modifier.weight(1f).padding(start = 14.dp))
            if (onSearch != null) MusicGlassButton(Icons.Rounded.Search, "Search", onClick = onSearch)
        }
    }
}

@Composable
private fun MusicChips(items: List<Pair<String, String>>, on: String, onPick: (String) -> Unit) {
    LazyRow(Modifier.padding(bottom = 10.dp), contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(items, key = { it.first }) { (code, label) ->
            val sel = code == on
            Box(
                Modifier.height(42.dp).clip(CircleShape).then(if (sel) Modifier.background(MusicLook.ball) else Modifier.background(MusicLook.card)).clickable { onPick(code) }.padding(horizontal = 18.dp),
                Alignment.Center
            ) { Text(label, color = if (sel) MusicLook.onAccent else MusicLook.ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
        }
    }
}

@Composable
private fun SongRow(t: Track, onClick: () -> Unit) {
    val context = LocalContext.current
    val now = MusicPlayer.current?.id == t.id
    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 5.dp).fillMaxWidth().shadow(3.dp, RoundedCornerShape(26.dp), ambientColor = MusicLook.accent, spotColor = MusicLook.accent)
            .clip(RoundedCornerShape(26.dp)).background(MusicLook.card).clickable(onClick = onClick).padding(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SongPicture(t.cover, Modifier.size(if (t.isYouTube) 98.dp else 58.dp, 58.dp).clip(RoundedCornerShape(19.dp)))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            androidx.compose.material3.Text(t.title, color = if (now) MusicLook.accent else MusicLook.ink, fontFamily = OutfitFontFamily, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            androidx.compose.material3.Text(t.artist, color = MusicLook.sub, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        val fav = MusicLibrary.isFavorite(t)
        Box(Modifier.size(40.dp).clip(CircleShape).background(MusicLook.chip).clickable { MusicLibrary.toggleFavorite(context, t) }, Alignment.Center) {
            Icon(if (fav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, "Favourite", tint = MusicLook.accent, modifier = Modifier.size(21.dp))
        }
    }
}

@Composable
private fun MusicHeading(text: String, action: String? = null, onAction: () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, top = 14.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, color = MusicLook.ink, fontFamily = OutfitFontFamily, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        if (action != null) Text(action, color = MusicLook.accent, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.clip(CircleShape).clickable(onClick = onAction).padding(horizontal = 10.dp, vertical = 8.dp))
    }
}

@Composable
private fun MusicNote(title: String, body: String, button: String? = null, onButton: () -> Unit = {}) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 36.dp, vertical = 26.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, color = MusicLook.ink, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        Text(body, color = MusicLook.sub, fontSize = 14.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
        if (button != null) Box(Modifier.padding(top = 16.dp).height(46.dp).clip(CircleShape).background(MusicLook.ball).clickable(onClick = onButton).padding(horizontal = 26.dp), Alignment.Center) {
            Text(button, color = MusicLook.onAccent, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** Some phones stop apps in the background to save battery: said once, when a free song was started. */
@Composable
private fun BatteryTip() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("cinedor_music", 0) }
    var ok by remember {
        mutableStateOf(prefs.getBoolean("battery_tip", false) || (context.getSystemService(android.content.Context.POWER_SERVICE) as android.os.PowerManager).isIgnoringBatteryOptimizations(context.packageName))
    }
    if (ok) return
    fun done() { prefs.edit().putBoolean("battery_tip", true).apply(); ok = true }
    Row(Modifier.padding(horizontal = 16.dp, vertical = 5.dp).fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(MusicLook.card).padding(start = 18.dp, end = 8.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("If a song stops when the screen is off, set the battery to No restrictions.", color = MusicLook.ink, fontSize = 14.sp, modifier = Modifier.weight(1f))
        Text("Settings", color = MusicLook.accent, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.clip(CircleShape).clickable {
            runCatching {
                context.startActivity(
                    android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                        .setData(android.net.Uri.parse("package:" + context.packageName)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
            done()
        }.padding(10.dp))
        Box(Modifier.size(40.dp).clip(CircleShape).clickable { done() }, Alignment.Center) { Icon(Icons.Rounded.Close, "Close", tint = MusicLook.sub, modifier = Modifier.size(20.dp)) }
    }
}

/** The free song that is playing, over the menu. */
@Composable
private fun SmallPlayer(t: Track, onOpen: () -> Unit) {
    Row(
        Modifier.padding(horizontal = 16.dp).padding(bottom = 4.dp).widthIn(max = 460.dp).fillMaxWidth().shadow(10.dp, CircleShape).clip(CircleShape).background(MusicLook.card).clickable(onClick = onOpen).padding(7.dp).testTag("music_small"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SongPicture(t.cover, Modifier.size(48.dp).clip(CircleShape))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            androidx.compose.material3.Text(t.title, color = MusicLook.ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            androidx.compose.material3.Text(t.artist, color = MusicLook.sub, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        MusicBall(if (MusicPlayer.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (MusicPlayer.isPlaying) "Pause" else "Play", 44.dp, busy = MusicPlayer.isBuffering, iconSize = 24.dp) { MusicPlayer.toggle() }
        MusicBarButton(Icons.Rounded.SkipNext, "Next", 28.dp) { MusicPlayer.next() }
    }
}

@Composable
private fun ArtistPage(a: Artist, bottom: Dp, onBack: () -> Unit, onPlay: (List<Track>, Int) -> Unit) {
    var songs by remember(a.name) { mutableStateOf<List<Track>?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(a.name, tick) { withContext(Dispatchers.Main) {
        songs = null
        val yt = if (MusicSource.artists.values.any { l -> l.any { it.name == a.name } }) MusicSource.artist(a.name) else emptyList()
        songs = yt.ifEmpty { runCatching { MusicApi.search(a.name) }.getOrDefault(emptyList()) }
    } }
    val high = (LocalConfiguration.current.screenHeightDp * 0.44f).dp.coerceIn(280.dp, 420.dp) + WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    LazyColumn(Modifier.fillMaxSize().testTag("music_artist"), contentPadding = PaddingValues(bottom = bottom)) {
        val l = songs
        item("hero") { HeroPicture(a.photo, a.name, "", high, onBack, null, !songs.isNullOrEmpty()) { onPlay(songs.orEmpty(), 0) } }
        when {
            l == null -> item("wait") { Box(Modifier.fillMaxWidth().height(200.dp), Alignment.Center) { CircularProgressIndicator(color = MusicLook.accent) } }
            l.isEmpty() -> item("none") { MusicNote("Songs are not loading", "Check your internet and try again.", "Try again") { MusicSource.forget(); tick++ } }
            else -> songRows(l, 0) { onPlay(l, it) }
        }
    }
}

@Composable
private fun MusicSearch(bottom: Dp, onBack: () -> Unit, onPlay: (List<Track>, Int) -> Unit) {
    var words by rememberSaveable { mutableStateOf("") }
    var go by rememberSaveable { mutableIntStateOf(0) }
    var found by remember { mutableStateOf<List<Track>?>(emptyList()) }
    val focus = remember { FocusRequester() }
    val keys = LocalFocusManager.current
    LaunchedEffect(Unit) { if (words.isBlank()) runCatching { focus.requestFocus() } }
    LaunchedEffect(words, go) {
        val q = words.trim()
        if (q.length < 2) { found = emptyList(); return@LaunchedEffect }
        // Every new search costs one of the day's searches: wait until the writing stops.
        delay(1100)
        withContext(Dispatchers.Main) {
        found = null
        val own = MusicApi.adminTracks().filter { it.title.contains(q, true) || it.artist.contains(q, true) }
        val yt = MusicSource.search(q)
        found = own + yt
        found = own + yt + runCatching { MusicApi.search(q) }.getOrDefault(emptyList())
        }
    }
    LazyColumn(Modifier.fillMaxSize().imePadding(), contentPadding = PaddingValues(bottom = bottom)) {
        item("field") {
            Box(Modifier.fillMaxWidth().padding(bottom = 6.dp).clip(WaveEdge(room = 14.dp)).background(MusicLook.ribbon)) {
                Row(Modifier.statusBarsPadding().fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 98.dp), verticalAlignment = Alignment.CenterVertically) {
                    MusicGlassButton(Icons.AutoMirrored.Rounded.ArrowBack, "Back", onClick = onBack)
                    Row(Modifier.padding(start = 10.dp).weight(1f).height(50.dp).clip(CircleShape).background(MusicLook.card).padding(start = 18.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        BasicTextField(
                            words, { words = it.take(80) }, Modifier.weight(1f).focusRequester(focus).testTag("music_search"), singleLine = true,
                            textStyle = TextStyle(color = MusicLook.ink, fontSize = 16.sp), cursorBrush = SolidColor(MusicLook.accent),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { keys.clearFocus() }),
                            decorationBox = { inner -> if (words.isEmpty()) Text("Search songs or artists", color = MusicLook.sub, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis); inner() }
                        )
                        if (words.isNotEmpty()) Box(Modifier.size(42.dp).clip(CircleShape).clickable { words = "" }, Alignment.Center) { Icon(Icons.Rounded.Close, "Clear", tint = MusicLook.sub) }
                    }
                }
            }
        }
        val l = found
        when {
            l == null -> item("wait") { Box(Modifier.fillMaxWidth().height(200.dp), Alignment.Center) { CircularProgressIndicator(color = MusicLook.accent) } }
            l.isEmpty() && words.trim().length >= 2 -> item("none") { MusicNote("No songs found", "Try another name, or check your internet.", "Try again") { MusicSource.forget(); go++ } }
            else -> songRows(l, 0) { keys.clearFocus(); onPlay(l, it) }
        }
    }
}
