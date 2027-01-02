package com.example.ui.screens

import com.example.ui.components.silk
import com.example.ui.components.guideSpot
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import com.example.i18n.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.TvFavorites
import com.example.data.remote.TvChannel
import com.example.data.remote.TvChannels
import com.example.ui.components.TvRemote
import com.example.ui.components.tvFocus
import com.example.data.remote.TvHealth
import com.example.data.remote.WorldTv
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.example.ui.components.glassAccent
import com.example.ui.components.glassBackground
import com.example.ui.components.glassBubble
import com.example.ui.components.liquidGlass
import com.example.ui.components.snowHeader
import com.example.ui.theme.CinetorRed
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

private val tilePalettes = listOf(
    listOf(Color(0xFFFF5A6A), Color(0xFFB0102A)), listOf(Color(0xFF4FACFE), Color(0xFF1A4F9C)),
    listOf(Color(0xFF43E97B), Color(0xFF15803D)), listOf(Color(0xFFFFB347), Color(0xFFC2410C)),
    listOf(Color(0xFFA78BFA), Color(0xFF5B21B6)), listOf(Color(0xFFF472B6), Color(0xFF9D174D)),
    listOf(Color(0xFF2DD4BF), Color(0xFF0F766E)), listOf(Color(0xFFFACC15), Color(0xFFA16207))
)

private var lastConsoleRefresh = 0L

/** Admin panel changes on top of a channel list: edited/hidden channels and the channels added by hand. */
private fun withConsole(list: List<TvChannel>): List<TvChannel> {
    val edited = TvChannels.applyOverrides(list)
    val have = edited.map { it.id }.toSet()
    return TvChannels.adminChannels.filter { it.id !in have } + edited
}

/** Live TV: Bangladeshi and other channels from the playlist, grouped, with search. */
@Composable
fun TvScreen(onPlay: (TvChannel) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var channels by remember { mutableStateOf<List<TvChannel>?>(null) }
    var group by rememberSaveable { mutableStateOf("All") }
    var query by rememberSaveable { mutableStateOf("") }
    var checking by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    remember { TvFavorites.load(context) }
    val favKeys by TvFavorites.keys.collectAsStateWithLifecycle()
    // Opening the TV tab fetches the newest Admin settings (at most once a minute), so channels added
    // in the Admin panel show up without restarting the app.
    LaunchedEffect(Unit) {
        val now = System.currentTimeMillis()
        if (now - lastConsoleRefresh > 60_000L) {
            lastConsoleRefresh = now
            runCatching { com.example.ui.components.RemoteConsole.refresh() }
        }
    }
    // Pulling down (or tapping TV again) reads the channel lists anew and tests the links once more.
    // What is on screen stays until the new list is here.
    var refreshes by remember { mutableIntStateOf(0) }
    var refreshing by remember { mutableStateOf(false) }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val refresh = { if (!refreshing && channels != null) { refreshing = true; refreshes++ } }
    com.example.ui.components.OnTabTappedAgain(listState, refresh)
    LaunchedEffect(refreshes) { if (refreshing) { kotlinx.coroutines.delay(12_000); refreshing = false } }
    // Whenever the settings change, put the Admin channels at the top of the list.
    val consoleNow = com.example.ui.components.RemoteConsole.config
    LaunchedEffect(consoleNow, channels == null) {
        val cur = channels ?: return@LaunchedEffect
        channels = withConsole(cur)
        TvRemote.setChannels(TvChannels.load(context) + TvChannels.applyOverrides(WorldTv.cached))
    }
    LaunchedEffect(refreshes) {
        val again = refreshes > 0
        checking = null
        if (again) {
            lastConsoleRefresh = System.currentTimeMillis()
            runCatching { com.example.ui.components.RemoteConsole.refresh() }
            TvHealth.testAgain()
        } else TvHealth.lastChecked?.let { checked ->
            // Channels added in the Admin panel after the last check must still show up (first, like always).
            val all = TvChannels.load(context)
            TvRemote.setChannels(all + TvChannels.applyOverrides(WorldTv.cached))
            channels = withConsole(checked)
            return@LaunchedEffect
        }
        val list = TvChannels.load(context, force = again)
        TvRemote.setChannels(if (again) list + TvChannels.applyOverrides(WorldTv.cached) else list)
        channels = TvHealth.applyKnown(context, list).let { if (again) withConsole(it) else it }
        // Official logos are filled in as soon as they are ready (first time needs a download).
        val withLogos = TvChannels.withLogos(context, list)
        channels = TvHealth.applyKnown(context, withLogos).let { if (again) withConsole(it) else it }
        if (again) {
            // Leaving the page before the test ends must not bring the old list back.
            TvHealth.lastChecked = TvHealth.applyKnown(context, withLogos)
            refreshing = false
        }
        // Only working channels are kept: every link is tested from this phone.
        if (!TvHealth.enabled) return@LaunchedEffect
        checking = 0 to withLogos.size
        val checked = TvHealth.check(context, withLogos) { done, total, current ->
            withContext(Dispatchers.Main) {
                checking = done to total
                channels = withConsole(current)
            }
        }
        channels = withConsole(checked)
        checking = null
    }

    // The rest of the world's free channels come in on their own, after the usual list is on screen.
    var world by remember { mutableStateOf(WorldTv.cached) }
    var worldTick by remember { mutableStateOf(0) }
    LaunchedEffect(channels == null) {
        if (channels == null) return@LaunchedEffect
        val base = TvChannels.load(context)
        world = WorldTv.load(context, base)
        TvRemote.setChannels(base + TvChannels.applyOverrides(world))
    }
    // Their links are tested only for the group being looked at, once the usual check is over.
    LaunchedEffect(group, world, checking == null) {
        if (group == "All" || world.isEmpty() || checking != null || !TvHealth.enabled) return@LaunchedEffect
        kotlinx.coroutines.delay(800)
        TvHealth.checkMore(context, world.filter { group in it.tags }) { _, _ ->
            withContext(Dispatchers.Main) { worldTick++ }
        }
    }
    val all by androidx.compose.runtime.produceState(channels.orEmpty(), channels, world, worldTick, consoleNow) {
        val main = channels.orEmpty()
        value = if (world.isEmpty() || main.isEmpty()) main else withContext(Dispatchers.Default) {
            val have = main.mapTo(HashSet()) { it.id }
            main + TvHealth.applyKnown(context, TvChannels.applyOverrides(world).filter { it.id !in have })
        }
    }
    val favGroup = "★ প্রিয়"
    val groups = remember(all, favKeys) {
        (if (favKeys.isNotEmpty()) listOf(favGroup) else emptyList()) +
            TvChannels.groups.filter { g -> g == "All" || all.any { g in it.tags } }
    }
    val shown = remember(all, group, query, favKeys) {
        all.filter {
            val inGroup = when (group) {
                "All" -> true
                favGroup -> TvFavorites.keyOf(it) in favKeys
                else -> group in it.tags
            }
            inGroup && (query.isBlank() || it.name.contains(query.trim(), ignoreCase = true))
        }
            // Favourite channels always come first.
            .sortedBy { if (TvFavorites.keyOf(it) in favKeys) 0 else 1 }
            .distinctBy { it.id }
    }

    val upCount = remember(all) { all.count { !TvHealth.isDown(it) } }
    val featured = remember(all, consoleNow) { com.example.ui.components.featuredIn(all) }
    Column(modifier.fillMaxSize().glassBackground()) {
        // Header: Live TV mark, channel count, search and groups.
        Column(
            Modifier
                .fillMaxWidth()
                .liquidGlass(RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp))
                .snowHeader()
                .statusBarsPadding()
                .padding(top = 8.dp, bottom = 12.dp)
        ) {
            Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.foundation.Image(
                    painter = androidx.compose.ui.res.painterResource(id = com.example.R.drawable.cinedor_logo),
                    contentDescription = "Cinedor",
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    modifier = Modifier.size(44.dp).clip(RoundedCornerShape(14.dp))
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Live TV", color = TextPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 22.sp, lineHeight = 26.sp)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        com.example.ui.components.LivePulseDot(6.dp)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            if (all.isEmpty()) "চ্যানেল আসছে…"
                            else "${upCount}টি চ্যানেল • 24/7",
                            color = TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (favKeys.isNotEmpty()) {
                    Row(
                        Modifier.clip(CircleShape).glassBubble(CircleShape).clickable { group = favGroup }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Favorite, contentDescription = null, tint = Color(0xFFFF3B5C), modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(favKeys.size.toString(), color = TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(
                Modifier.padding(horizontal = 16.dp).guideSpot("tv_search").fillMaxWidth().height(48.dp)
                    .glassBubble(RoundedCornerShape(24.dp)).padding(start = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Search, contentDescription = null, tint = TextMuted, modifier = Modifier.size(20.dp))
                TextField(
                    value = query,
                    onValueChange = { query = it.take(40) },
                    placeholder = { Text("চ্যানেল খুঁজুন…", color = TextMuted, fontSize = 14.sp) },
                    singleLine = true,
                    textStyle = androidx.compose.ui.text.TextStyle(fontSize = 14.sp),
                    modifier = Modifier.weight(1f),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                        focusedTextColor = TextPrimary, unfocusedTextColor = TextPrimary, cursorColor = CinetorRed
                    )
                )
            }
            Spacer(Modifier.height(10.dp))
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(groups, key = { it }) { g ->
                    val sel = g == group
                    Box(
                        Modifier.height(34.dp).clip(CircleShape)
                            .then(
                                if (sel) Modifier.background(Brush.horizontalGradient(listOf(Color(0xFFFF4757), Color(0xFFE50914))))
                                else Modifier.glassBubble(CircleShape)
                            )
                            .clickable { group = g }
                            .padding(horizontal = 16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(g, color = if (sel) Color.White else TextPrimary, fontSize = 13.5.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium)
                    }
                }
            }
            // Link check in progress: a thin bar instead of numbers.
            checking?.let { (d, t) ->
                if (t > 0) androidx.compose.material3.LinearProgressIndicator(
                    progress = { d.toFloat() / t },
                    color = CinetorRed,
                    trackColor = CinetorRed.copy(alpha = 0.12f),
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp).fillMaxWidth().height(3.dp).clip(CircleShape)
                )
            }
        }

        com.example.ui.components.PullRefresh(refreshing, refresh, Modifier.fillMaxSize()) {
        when {
            channels == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = CinetorRed)
            }
            shown.isEmpty() -> Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 120.dp), contentAlignment = Alignment.Center) {
                Text("কোনো চ্যানেল পাওয়া যায়নি", color = TextSecondary)
            }
            else -> androidx.compose.foundation.lazy.LazyColumn(
                state = listState,
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 14.dp, bottom = 120.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                if (featured != null && query.isBlank() && group == "All") {
                    item(key = "featured") {
                        Column {
                            com.example.ui.components.FeaturedLiveCard(featured.first, featured.second) { onPlay(featured.first) }
                            Spacer(Modifier.height(10.dp))
                        }
                    }
                }
                item(key = "title") {
                    Row(Modifier.silk().padding(start = 4.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(if (group == "All") "সব চ্যানেল" else group, color = TextPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
                        Spacer(Modifier.width(8.dp))
                        Text("${shown.size}টি", color = TextMuted, fontSize = 12.5.sp)
                    }
                }
                itemsIndexed(shown, key = { _, ch -> ch.id }) { i, ch ->
                    com.example.ui.components.LiveChannelRow(
                        ch = ch,
                        number = i + 1,
                        heartSpot = if (i == 0) "tv_heart" else "",
                        favorite = TvFavorites.keyOf(ch) in favKeys,
                        onToggleFavorite = { TvFavorites.toggle(context, ch) }
                    ) { onPlay(ch) }
                }
            }
        }
        }
    }
}
