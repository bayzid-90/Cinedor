package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import coil.compose.AsyncImage
import com.example.music.MusicApi
import com.example.music.MusicLibrary
import com.example.music.MusicPlayer
import com.example.music.Track
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val MusicPink: Color get() = com.example.ui.theme.CinetorRed // follows the app theme
private val MusicViolet = Color(0xFF8B5CF6)
private val MusicBg = Color(0xFF0E0A14)
private val MusicCard = Color(0xFF1A1424)
private val MusicMuted = Color(0xFFB9B2C6)

/** Big banner on the Me page that opens Music. */
@Composable
fun MusicHubBanner(onClick: () -> Unit) {
    Row(
        Modifier
            .padding(horizontal = 16.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(Brush.linearGradient(listOf(MusicPink, MusicViolet)))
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

private enum class MusicTab(val label: String) { HOME("For you"), FAVORITES("Favourites"), RECENT("Recent") }

/** What the YouTube player screen is playing. */
private data class YtOpen(val queue: List<com.example.music.YtVideo>, val start: Int, val playlistId: String?, val title: String)

/** Music: trending songs by genre, search, favourites, recently played and a full player. */
@Composable
fun MusicScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { MusicLibrary.load(context) }
    val ytAvailable = com.example.music.YouTubeMusic.enabled || com.example.music.YouTubeMusic.playlists.isNotEmpty()
    var tab by rememberSaveable { mutableStateOf(MusicTab.HOME) }
    var ytRegion by rememberSaveable { mutableStateOf("BD") }
    var ytChart by remember { mutableStateOf<List<com.example.music.YtVideo>>(emptyList()) }
    var ytLoading by remember { mutableStateOf(false) }
    var ytResults by remember { mutableStateOf<List<com.example.music.YtVideo>>(emptyList()) }
    var ytOpen by remember { mutableStateOf<YtOpen?>(null) }
    var ytShowAll by remember { mutableStateOf(false) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var genre by rememberSaveable { mutableStateOf("All") }
    var query by rememberSaveable { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var trending by remember { mutableStateOf<List<Track>>(emptyList()) }
    var results by remember { mutableStateOf<List<Track>>(emptyList()) }
    var reloadTick by remember { mutableStateOf(0) }
    var playerOpen by remember { mutableStateOf(false) }
    var batteryOk by remember {
        mutableStateOf(
            context.getSharedPreferences("cinedor_music", android.content.Context.MODE_PRIVATE).getBoolean("battery_tip", false) ||
                (android.os.Build.VERSION.SDK_INT >= 23 &&
                    (context.getSystemService(android.content.Context.POWER_SERVICE) as android.os.PowerManager)
                        .isIgnoringBatteryOptimizations(context.packageName))
        )
    }

    BackHandler { if (playerOpen) playerOpen = false else onBack() }

    LaunchedEffect(ytRegion, tab) {
        if (tab != MusicTab.HOME || !com.example.music.YouTubeMusic.enabled) return@LaunchedEffect
        ytLoading = true
        ytChart = runCatching { com.example.music.YouTubeMusic.charts(ytRegion) }.getOrDefault(emptyList())
        ytLoading = false
    }

    LaunchedEffect(genre, reloadTick) {
        loading = true
        trending = runCatching { MusicApi.trending(genre) }.getOrDefault(emptyList())
        loading = false
    }
    LaunchedEffect(query) {
        val q = query.trim()
        if (q.length < 2) { results = emptyList(); searching = false; return@LaunchedEffect }
        searching = true
        delay(450)
        val admin = MusicApi.adminTracks().filter { it.title.contains(q, true) || it.artist.contains(q, true) }
        ytResults = runCatching { com.example.music.YouTubeMusic.search(q) }.getOrDefault(emptyList())
        results = admin + runCatching { MusicApi.search(q) }.getOrDefault(emptyList())
        searching = false
    }
    // Progress bar ticker.
    LaunchedEffect(MusicPlayer.isPlaying) {
        while (MusicPlayer.isPlaying) { MusicPlayer.tick(); delay(500) }
    }

    val adminSongs = remember(com.example.ui.components.RemoteConsole.config) { MusicApi.adminTracks() }
    val searchMode = query.trim().length >= 2

    Box(Modifier.fillMaxSize().background(MusicBg)) {
        LazyColumn(
            Modifier.fillMaxSize().statusBarsPadding(),
            contentPadding = PaddingValues(bottom = if (MusicPlayer.current != null) 190.dp else 120.dp)
        ) {
            item {
                Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 16.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White) }
                    Text("Music", color = Color.White, fontWeight = FontWeight.Black, fontSize = 26.sp, modifier = Modifier.weight(1f))
                    Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = MusicPink)
                }
            }
            item {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it.take(80) },
                    placeholder = { Text(if (com.example.music.YouTubeMusic.enabled) "Search any song (YouTube + free)" else "Search songs or artists", color = MusicMuted) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = MusicMuted) },
                    trailingIcon = {
                        if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Rounded.Close, contentDescription = "Clear", tint = MusicMuted) }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(18.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White, unfocusedTextColor = Color.White,
                        focusedBorderColor = MusicPink, unfocusedBorderColor = Color.White.copy(alpha = 0.15f),
                        focusedContainerColor = MusicCard, unfocusedContainerColor = MusicCard, cursorColor = MusicPink
                    ),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
            // Some phones (Xiaomi, Oppo, Vivo…) stop apps in the background to save battery.
            // A one-time tip so music keeps playing with the screen off.
            if (!batteryOk) {
                item {
                    Row(
                        Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp)).background(MusicCard).padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("স্ক্রিন বন্ধ থাকলেও গান চলবে", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                            Text("কিছু ফোন ব্যাটারি বাঁচাতে গান থামিয়ে দেয়। Cinedor-কে \"No restrictions\" দিন।", color = MusicMuted, fontSize = 11.5.sp)
                        }
                        Spacer(Modifier.width(8.dp))
                        MusicChip("Allow", true) {
                            runCatching {
                                context.startActivity(
                                    android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                                        .setData(android.net.Uri.parse("package:" + context.packageName))
                                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }
                            context.getSharedPreferences("cinedor_music", android.content.Context.MODE_PRIVATE).edit().putBoolean("battery_tip", true).apply()
                            batteryOk = true
                        }
                    }
                }
            }
            if (searchMode) {
                item {
                    Text(
                        if (searching) "Searching…" else "${ytResults.size + results.size} songs",
                        color = MusicMuted, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp)
                    )
                }
                if (ytResults.isNotEmpty()) {
                    item { SectionLabel("From YouTube") }
                    itemsIndexed(ytResults, key = { i, v -> "ys_${i}_${v.id}" }) { i, v ->
                        YtRow(v) { ytOpen = YtOpen(ytResults, i, null, "Search: ${query.trim()}") }
                    }
                    if (results.isNotEmpty()) item { SectionLabel("Free songs") }
                }
                itemsIndexed(results, key = { i, t -> "s_${i}_${t.id}" }) { i, t ->
                    TrackRow(t, playing = MusicPlayer.current?.id == t.id) { MusicPlayer.play(context, results, i) }
                }
            } else {
                item {
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(MusicTab.entries) { t ->
                            MusicChip(t.label, tab == t) { tab = t }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
                when (tab) {
                    MusicTab.HOME -> {
                        val pls = com.example.music.YouTubeMusic.playlists
                        if (pls.isNotEmpty()) {
                            item { SectionLabel("YouTube playlists") }
                            item {
                                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    items(pls, key = { "pl_" + it.id }) { pl ->
                                        PlaylistCard(pl.title, pl.cover) {
                                            if (com.example.music.YouTubeMusic.enabled) {
                                                scope.launch {
                                                    val songs = runCatching { com.example.music.YouTubeMusic.playlist(pl.id) }.getOrDefault(emptyList())
                                                    ytOpen = if (songs.isNotEmpty()) YtOpen(songs, 0, null, pl.title) else YtOpen(emptyList(), 0, pl.id, pl.title)
                                                }
                                            } else ytOpen = YtOpen(emptyList(), 0, pl.id, pl.title)
                                        }
                                    }
                                }
                            }
                        }
                        if (com.example.music.YouTubeMusic.enabled) {
                            item {
                                SectionLabel("YouTube · Top songs")
                                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(listOf("BD" to "Bangladesh", "IN" to "India", "PK" to "Pakistan", "US" to "Global")) { (code, label) ->
                                        MusicChip(label, ytRegion == code) { ytRegion = code }
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                            }
                            if (ytLoading) {
                                item { Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = MusicPink) } }
                            } else if (ytChart.isEmpty()) {
                                item { EmptyNote("YouTube গান আসছে না", "Admin panel-এর YouTube key ঠিক আছে কিনা দেখুন।") }
                            } else {
                                itemsIndexed(if (ytShowAll) ytChart else ytChart.take(15), key = { i, v -> "yc_${i}_${v.id}" }) { i, v ->
                                    YtRow(v, rank = i + 1) { ytOpen = YtOpen(ytChart, i, null, "Top songs") }
                                }
                                if (ytChart.size > 15) item {
                                    Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                                        MusicChip(if (ytShowAll) "Show less" else "Show all ${ytChart.size}", false) { ytShowAll = !ytShowAll }
                                    }
                                }
                            }
                        }
                        if (adminSongs.isNotEmpty()) {
                            item { SectionLabel("Cinedor picks") }
                            item {
                                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    itemsIndexed(adminSongs, key = { i, t -> "a_${i}_${t.id}" }) { i, t ->
                                        CoverCard(t) { MusicPlayer.play(context, adminSongs, i) }
                                    }
                                }
                            }
                        }
                        item {
                            SectionLabel(if (ytAvailable) "Free songs · trending" else "Trending this week")
                            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(MusicApi.genres) { g -> MusicChip(g, genre == g) { genre = g } }
                            }
                            Spacer(Modifier.height(8.dp))
                        }
                        if (loading) {
                            item {
                                Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator(color = MusicPink)
                                }
                            }
                        } else if (trending.isEmpty()) {
                            item {
                                Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text("গান লোড হচ্ছে না", color = Color.White, fontWeight = FontWeight.Bold)
                                    Text("নেট চেক করে আবার চেষ্টা করুন", color = MusicMuted, fontSize = 12.sp)
                                    Spacer(Modifier.height(10.dp))
                                    MusicChip("Try again", true) { reloadTick++ }
                                }
                            }
                        } else {
                            if (trending.size >= 3) {
                                item {
                                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                        itemsIndexed(trending.take(10), key = { i, t -> "c_${i}_${t.id}" }) { i, t ->
                                            CoverCard(t, rank = i + 1) { MusicPlayer.play(context, trending, i) }
                                        }
                                    }
                                    Spacer(Modifier.height(10.dp))
                                }
                            }
                            itemsIndexed(trending, key = { i, t -> "t_${i}_${t.id}" }) { i, t ->
                                TrackRow(t, playing = MusicPlayer.current?.id == t.id) { MusicPlayer.play(context, trending, i) }
                            }
                        }
                    }
                    MusicTab.FAVORITES -> {
                        val fav = MusicLibrary.favorites
                        if (fav.isEmpty()) item { EmptyNote("No favourites yet", "Tap the heart on any song to keep it here.") }
                        else {
                            item { PlayAllRow(fav.size) { MusicPlayer.play(context, fav, 0) } }
                            itemsIndexed(fav, key = { i, t -> "f_${i}_${t.id}" }) { i, t ->
                                TrackRow(t, playing = MusicPlayer.current?.id == t.id) { MusicPlayer.play(context, fav, i) }
                            }
                        }
                    }
                    MusicTab.RECENT -> {
                        val rec = MusicLibrary.recent
                        if (rec.isEmpty()) item { EmptyNote("Nothing played yet", "Songs you play show up here.") }
                        else {
                            item {
                                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text("${rec.size} songs", color = MusicMuted, fontSize = 12.sp, modifier = Modifier.weight(1f))
                                    Text("Clear", color = MusicPink, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { MusicLibrary.clearRecent(context) }.padding(8.dp))
                                }
                            }
                            itemsIndexed(rec, key = { i, t -> "r_${i}_${t.id}" }) { i, t ->
                                TrackRow(t, playing = MusicPlayer.current?.id == t.id) { MusicPlayer.play(context, rec, i) }
                            }
                        }
                    }
                }
            }
        }

        MusicPlayer.current?.let { t ->
            MiniPlayer(t, Modifier.align(Alignment.BottomCenter)) { playerOpen = true }
        }
        if (playerOpen) MusicPlayer.current?.let { NowPlaying(it) { playerOpen = false } }
        ytOpen?.let { o ->
            com.example.music.YouTubePlayerScreen(o.queue, o.start, o.playlistId, o.title) { ytOpen = null }
        }
    }
}

@Composable
private fun YtRow(v: com.example.music.YtVideo, rank: Int? = null, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (rank != null) {
            Text("$rank", color = if (rank <= 3) MusicPink else MusicMuted, fontWeight = FontWeight.Black, fontSize = 15.sp, modifier = Modifier.width(28.dp))
        }
        Box(Modifier.width(100.dp).height(56.dp).clip(RoundedCornerShape(10.dp)).background(MusicCard)) {
            AsyncImage(model = v.thumb, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            Box(Modifier.align(Alignment.Center).size(26.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(v.title, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(v.channel, color = MusicMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun PlaylistCard(title: String, cover: String, onClick: () -> Unit) {
    Column(Modifier.width(150.dp).clickable(onClick = onClick)) {
        Box(
            Modifier.width(150.dp).height(100.dp).clip(RoundedCornerShape(16.dp))
                .background(Brush.linearGradient(listOf(Color(0xFFFF0033), Color(0xFF5B0016))))
        ) {
            if (cover.isNotBlank()) AsyncImage(model = cover, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            Box(Modifier.align(Alignment.Center).size(38.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.5f)), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(26.dp))
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(text, color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 8.dp))
}

@Composable
private fun MusicChip(text: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        text,
        color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) Brush.linearGradient(listOf(MusicPink, MusicViolet)) else Brush.linearGradient(listOf(MusicCard, MusicCard)))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp)
    )
}

@Composable
private fun EmptyNote(title: String, body: String) {
    Column(Modifier.fillMaxWidth().padding(36.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = MusicPink, modifier = Modifier.size(40.dp))
        Spacer(Modifier.height(8.dp))
        Text(title, color = Color.White, fontWeight = FontWeight.Bold)
        Text(body, color = MusicMuted, fontSize = 12.sp)
    }
}

@Composable
private fun PlayAllRow(count: Int, onPlay: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("$count songs", color = MusicMuted, fontSize = 12.sp, modifier = Modifier.weight(1f))
        Row(
            Modifier.clip(RoundedCornerShape(50)).background(MusicPink).clickable(onClick = onPlay).padding(horizontal = 14.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
            Text("Play all", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        }
    }
}

private fun fmt(sec: Int): String = if (sec <= 0) "" else "%d:%02d".format(sec / 60, sec % 60)

@Composable
private fun CoverCard(t: Track, rank: Int? = null, onClick: () -> Unit) {
    Column(Modifier.width(132.dp).clickable(onClick = onClick)) {
        Box(Modifier.size(132.dp).shadow(10.dp, RoundedCornerShape(18.dp)).clip(RoundedCornerShape(18.dp)).background(MusicCard)) {
            AsyncImage(model = t.cover, contentDescription = t.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            if (rank != null) {
                Text(
                    "#$rank", color = Color.White, fontWeight = FontWeight.Black, fontSize = 12.sp,
                    modifier = Modifier.align(Alignment.TopStart).padding(6.dp).clip(RoundedCornerShape(50)).background(MusicPink).padding(horizontal = 7.dp, vertical = 2.dp)
                )
            }
            Box(
                Modifier.align(Alignment.BottomEnd).padding(6.dp).size(30.dp).clip(CircleShape).background(Color.White),
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = MusicBg, modifier = Modifier.size(20.dp)) }
        }
        Spacer(Modifier.height(6.dp))
        Text(t.title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(t.artist, color = MusicMuted, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun TrackRow(t: Track, playing: Boolean, onClick: () -> Unit) {
    val context = LocalContext.current
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .background(if (playing) MusicPink.copy(alpha = 0.12f) else Color.Transparent)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(52.dp).clip(RoundedCornerShape(12.dp)).background(MusicCard)) {
            AsyncImage(model = t.cover, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            if (playing) {
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)), contentAlignment = Alignment.Center) {
                    Icon(if (MusicPlayer.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.White)
                }
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(t.title, color = if (playing) MusicPink else Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOf(t.artist, fmt(t.durationSec)).filter { it.isNotBlank() }.joinToString(" · "),
                color = MusicMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        val fav = MusicLibrary.isFavorite(t)
        IconButton(onClick = { MusicLibrary.toggleFavorite(context, t) }) {
            Icon(if (fav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, contentDescription = "Favourite", tint = if (fav) MusicPink else MusicMuted)
        }
    }
}

@Composable
private fun MiniPlayer(t: Track, modifier: Modifier, onOpen: () -> Unit) {
    Column(
        modifier
            .navigationBarsPadding()
            .padding(start = 12.dp, end = 12.dp, bottom = 96.dp)
            .fillMaxWidth()
            .shadow(16.dp, RoundedCornerShape(20.dp))
            .clip(RoundedCornerShape(20.dp))
            .background(Brush.linearGradient(listOf(Color(0xFF2A1630), Color(0xFF1B1430))))
            .clickable(onClick = onOpen)
    ) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(model = t.cover, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)).background(MusicCard))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(t.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(t.artist, color = MusicMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (MusicPlayer.isBuffering) CircularProgressIndicator(color = MusicPink, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
            IconButton(onClick = { MusicPlayer.toggle() }) {
                Icon(if (MusicPlayer.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, contentDescription = "Play/pause", tint = Color.White, modifier = Modifier.size(30.dp))
            }
            IconButton(onClick = { MusicPlayer.next() }) {
                Icon(Icons.Rounded.SkipNext, contentDescription = "Next", tint = Color.White)
            }
        }
        val d = MusicPlayer.durationMs
        Box(Modifier.fillMaxWidth().height(3.dp).background(Color.White.copy(alpha = 0.1f))) {
            if (d > 0) Box(Modifier.fillMaxWidth((MusicPlayer.positionMs.toFloat() / d).coerceIn(0f, 1f)).height(3.dp).background(MusicPink))
        }
    }
}

private fun fmtMs(ms: Long): String = fmt((ms / 1000).toInt()).ifBlank { "0:00" }

/** Full-screen player: big cover, progress, controls, shuffle / repeat and favourite. */
@Composable
private fun NowPlaying(t: Track, onClose: () -> Unit) {
    val context = LocalContext.current
    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF3B0F2A), MusicBg, MusicBg)))
            .clickable(enabled = false) {}
    ) {
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Close", tint = Color.White, modifier = Modifier.size(32.dp)) }
                Text("Now playing", color = MusicMuted, fontSize = 13.sp, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                Spacer(Modifier.width(48.dp))
            }
            Spacer(Modifier.height(24.dp))
            Box(
                Modifier.fillMaxWidth().aspectRatio(1f)
                    .shadow(30.dp, RoundedCornerShape(28.dp), ambientColor = MusicPink, spotColor = MusicPink)
                    .clip(RoundedCornerShape(28.dp)).background(MusicCard)
            ) {
                AsyncImage(model = t.cover, contentDescription = t.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
            Spacer(Modifier.height(28.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(t.title, color = Color.White, fontWeight = FontWeight.Black, fontSize = 22.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(t.artist, color = MusicMuted, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                val fav = MusicLibrary.isFavorite(t)
                IconButton(onClick = { MusicLibrary.toggleFavorite(context, t) }) {
                    Icon(if (fav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, contentDescription = "Favourite", tint = if (fav) MusicPink else Color.White, modifier = Modifier.size(28.dp))
                }
            }
            MusicPlayer.error?.let { Text(it, color = Color(0xFFFFB4B4), fontSize = 12.sp) }
            Spacer(Modifier.height(14.dp))
            val d = MusicPlayer.durationMs.coerceAtLeast(1L)
            var dragging by remember { mutableStateOf<Float?>(null) }
            Slider(
                value = dragging ?: (MusicPlayer.positionMs.toFloat() / d).coerceIn(0f, 1f),
                onValueChange = { dragging = it },
                onValueChangeFinished = { dragging?.let { MusicPlayer.seekTo((it * d).toLong()) }; dragging = null },
                colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = MusicPink, inactiveTrackColor = Color.White.copy(alpha = 0.15f))
            )
            Row(Modifier.fillMaxWidth()) {
                Text(fmtMs(MusicPlayer.positionMs), color = MusicMuted, fontSize = 12.sp, modifier = Modifier.weight(1f))
                Text(if (MusicPlayer.durationMs > 0) fmtMs(MusicPlayer.durationMs) else "", color = MusicMuted, fontSize = 12.sp)
            }
            Spacer(Modifier.height(18.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { MusicPlayer.toggleShuffle() }) {
                    Icon(Icons.Rounded.Shuffle, contentDescription = "Shuffle", tint = if (MusicPlayer.shuffle) MusicPink else MusicMuted)
                }
                IconButton(onClick = { MusicPlayer.previous() }) {
                    Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous", tint = Color.White, modifier = Modifier.size(38.dp))
                }
                Box(
                    Modifier.size(74.dp).shadow(18.dp, CircleShape, ambientColor = MusicPink, spotColor = MusicPink).clip(CircleShape)
                        .background(Brush.linearGradient(listOf(MusicPink, MusicViolet))).clickable { MusicPlayer.toggle() },
                    contentAlignment = Alignment.Center
                ) {
                    if (MusicPlayer.isBuffering) CircularProgressIndicator(color = Color.White, strokeWidth = 3.dp, modifier = Modifier.size(34.dp))
                    else Icon(if (MusicPlayer.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, contentDescription = "Play/pause", tint = Color.White, modifier = Modifier.size(40.dp))
                }
                IconButton(onClick = { MusicPlayer.next() }) {
                    Icon(Icons.Rounded.SkipNext, contentDescription = "Next", tint = Color.White, modifier = Modifier.size(38.dp))
                }
                IconButton(onClick = { MusicPlayer.cycleRepeat() }) {
                    Icon(
                        if (MusicPlayer.repeatMode == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                        contentDescription = "Repeat",
                        tint = if (MusicPlayer.repeatMode == Player.REPEAT_MODE_OFF) MusicMuted else MusicPink
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            val upNext = MusicPlayer.queue.drop(MusicPlayer.index + 1).take(3)
            if (upNext.isNotEmpty()) {
                Text("Up next", color = MusicMuted, fontSize = 12.sp, modifier = Modifier.fillMaxWidth())
                upNext.forEach { n ->
                    Text("${n.title} · ${n.artist}", color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
                }
            }
        }
    }
}
