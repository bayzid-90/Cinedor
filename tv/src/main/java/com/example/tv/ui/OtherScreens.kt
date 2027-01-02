package com.example.tv.ui

import androidx.compose.foundation.background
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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.local.UserPreferences
import com.example.data.model.ContentLanguage
import com.example.data.model.ContentSource
import com.example.data.model.MediaItem
import com.example.data.remote.ConsoleConfig
import com.example.data.remote.TvChannel
import com.example.data.remote.TvChannels
import com.example.data.local.TvFavorites
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.tv.Load
import kotlinx.coroutines.delay

// ---------------------------------------------------------------- Search

@Composable
fun SearchScreen(state: Load<List<MediaItem>>?, onSearch: (String) -> Unit, onOpen: (MediaItem) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val fieldFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (state == null) fieldFocus.focusSoon() }
    LaunchedEffect(query) {
        delay(600)
        onSearch(query)
    }
    val dims = LocalTvDims.current
    val header: @Composable () -> Unit = {
        var focused by remember { mutableStateOf(false) }
        val shape = RoundedCornerShape(50)
        Row(
            Modifier.padding(start = dims.edge, end = dims.edge, top = if (dims.compact) 20.dp else 32.dp, bottom = 16.dp)
                .fillMaxWidth(if (dims.compact) 1f else 0.68f).focusRing(focused, shape).glass(shape).height(52.dp).padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp)
        ) {
            Icon(TvIcons.Search, contentDescription = null, tint = Color.White, modifier = Modifier.size(21.dp))
            androidx.compose.foundation.text.BasicTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                textStyle = androidx.compose.ui.text.TextStyle(color = TvColors.Text, fontFamily = Jakarta, fontSize = 16.5.sp, fontWeight = FontWeight.Medium),
                cursorBrush = androidx.compose.ui.graphics.SolidColor(TvColors.Bright),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearch(query) }),
                decorationBox = { field ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (query.isEmpty()) Text("Movies, series, anime, drama…", color = TvColors.TextDim, fontSize = 16.sp, maxLines = 1)
                        field()
                    }
                },
                modifier = Modifier.weight(1f).focusRequester(fieldFocus).onFocusChanged { focused = it.isFocused }
            )
        }
    }
    TvBackdrop(null, 0.dp)
    // The search box stays in one place while results change, so the keyboard isn't closed.
    Column(Modifier.fillMaxSize()) {
        header()
        when (state) {
            null -> Text(
                if (usingKeys()) "Type at least 2 letters. Press OK on the box to open the keyboard." else "Type at least 2 letters.",
                color = TvColors.TextDim,
                fontSize = 14.sp,
                modifier = Modifier.padding(start = dims.edge, end = dims.edge, top = 8.dp)
            )
            is Load.Loading -> CenterLoading()
            is Load.Failed -> CenterMessage(state.message)
            is Load.Ready ->
                if (state.data.isEmpty()) CenterMessage("No results for “$query”.")
                else {
                    Text("Results", color = TvColors.Text, fontFamily = Outfit, fontSize = 16.5.sp, modifier = Modifier.padding(start = dims.edge))
                    PosterGrid(state.data, onOpen, focusFirst = false)
                }
        }
    }
}

// ---------------------------------------------------------------- Live TV

@Composable
fun LiveTvScreen(state: Load<List<TvChannel>>, checking: String, onGroup: (String) -> Unit, onPlay: (TvChannel, List<TvChannel>) -> Unit, onRetry: () -> Unit, numberOf: (TvChannel) -> Int = { 0 }) {
    TvBackdrop(null, 0.dp)
    when (state) {
        is Load.Loading -> {
            CenterLoading()
            // The first time every channel is tested before it is listed.
            if (checking.isNotEmpty()) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(checking, color = TvColors.TextDim, fontSize = 14.sp, modifier = Modifier.padding(top = 96.dp))
            }
        }
        is Load.Failed -> CenterMessage(state.message, "Try again", onRetry)
        is Load.Ready -> {
            val all = state.data
            val context = LocalContext.current
            remember { TvFavorites.load(context) }
            val favKeys by TvFavorites.keys.collectAsStateWithLifecycle()
            val favGroup = "★ Favourites"
            // While they are being tested every group can be picked: the picked one is then tested first.
            val testing = checking.isNotEmpty()
            val groups = remember(all, favKeys, testing) {
                (if (favKeys.isNotEmpty()) listOf(favGroup) else emptyList()) +
                    TvChannels.groups.filter { g -> g == "All" || testing || all.any { g in it.tags } }
            }
            var picked by rememberSaveable { mutableStateOf("All") }
            // (A group is there only while one of its channels is on air.)
            val group = if (picked in groups) picked else "All"
            // Thousands of channels: sorted out beside the screen, not on it.
            val sorted by androidx.compose.runtime.produceState<ChannelPage?>(null, all, group, favKeys) {
                value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                    val l = when (group) {
                        "All" -> all
                        favGroup -> all.filter { TvFavorites.keyOf(it) in favKeys }
                        else -> all.filter { group in it.tags }
                    }.let { l -> if (favKeys.isEmpty()) l else l.sortedBy { if (TvFavorites.keyOf(it) in favKeys) 0 else 1 } }.distinctBy { it.id }
                    val air = l.associate { it.id to com.example.tv.TvHistory.info(it) }
                    // One heading for each kind: favourites, always live, live now, not checked yet, offline.
                    val parts = l.groupBy { ch -> if (favKeys.isNotEmpty() && group != favGroup && TvFavorites.keyOf(ch) in favKeys) FAVOURITES else titleOf(air[ch.id]!!.state) }
                        .toList().sortedBy { SECTIONS.indexOf(it.first) }
                    ChannelPage(group, parts, air, all.count { com.example.data.remote.TvHealth.isUp(it) && (group == "All" || it.id in air) })
                }
            }
            // While the remote is among the channels they keep their places; new ones join at the end.
            var inGrid by remember { mutableStateOf(false) }
            var page by remember { mutableStateOf<ChannelPage?>(null) }
            LaunchedEffect(sorted, inGrid) {
                val new = sorted ?: return@LaunchedEffect
                val old = page
                page = if (!inGrid || old == null || old.group != new.group) new else {
                    val byId = new.list.associateBy { it.id }; val have = old.list.mapTo(HashSet()) { it.id }
                    val kept = old.parts.toMap(); val added = new.parts.toMap()
                    new.copy(parts = SECTIONS.map { t -> t to (kept[t].orEmpty().mapNotNull { byId[it.id] } + added[t].orEmpty().filter { it.id !in have }) }.filter { it.second.isNotEmpty() })
                }
            }
            val shown = page?.takeIf { it.group == group }?.list.orEmpty()
            val firstFocus = remember { FocusRequester() }
            LaunchedEffect(Unit) { firstFocus.focusSoon() }
            val dims = LocalTvDims.current
            Column(Modifier.fillMaxSize()) {
                Row(
                    Modifier.fillMaxWidth().padding(start = dims.edge, end = dims.edge, top = if (dims.compact) 20.dp else 28.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PageTitle("Live TV")
                    Spacer(Modifier.width(16.dp))
                    if (shown.isNotEmpty()) {
                        GlassChip("${shown.size} channels")
                        page?.live?.takeIf { it > 0 }?.let { Spacer(Modifier.width(8.dp)); GlassChip("$it live now") }
                    }
                    if (checking.isNotEmpty()) { Spacer(Modifier.width(8.dp)); GlassChip(checking) }
                    Spacer(Modifier.weight(1f))
                    if (usingKeys() && !dims.compact) Text("Watching: ▲ ▼ or a number changes the channel", color = TvColors.TextDim, fontSize = 12.sp)
                }
                LazyRow(
                    contentPadding = PaddingValues(horizontal = dims.edge, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(groups, key = { it }) { g ->
                        TvButton(g, onClick = { picked = g; onGroup(g) }, primary = g == group, small = true,
                            focusRequester = if (g == groups.firstOrNull()) firstFocus else null)
                    }
                }
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(dims.channel),
                    contentPadding = PaddingValues(start = dims.edge, end = dims.edge, top = 12.dp, bottom = 48.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxSize().onFocusChanged { inGrid = it.hasFocus }
                ) {
                    page?.takeIf { it.group == group }?.parts.orEmpty().forEach { (title, channels) ->
                        item(key = "# $title", span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }, contentType = "title") { SectionTitle(title, channels.size) }
                        itemsIndexed(channels, key = { _, c -> c.id }, contentType = { _, _ -> "channel" }) { _, ch -> ChannelCard(
                            ch = ch,
                            section = title,
                            number = numberOf(ch),
                            air = page?.air?.get(ch.id),
                            favorite = TvFavorites.keyOf(ch) in favKeys,
                            onToggleFavorite = { TvFavorites.toggle(context, ch) }
                        ) { onPlay(ch, shown) } }
                    }
                }
            }
        }
    }
}

private const val FAVOURITES = "Favourites"
private fun titleOf(s: com.example.tv.OnAir) = when (s) {
    com.example.tv.OnAir.ALWAYS -> "Always live"
    com.example.tv.OnAir.NOW -> "Live now"
    com.example.tv.OnAir.UNKNOWN -> "Not checked yet"
    com.example.tv.OnAir.OFFLINE -> "Offline"
}
private val SECTIONS = listOf(FAVOURITES) + com.example.tv.OnAir.entries.map { titleOf(it) }

private class ChannelPage(val group: String, val parts: List<Pair<String, List<TvChannel>>>, val air: Map<String, com.example.tv.AirInfo>, val live: Int) {
    val list: List<TvChannel> = parts.flatMap { it.second }
    fun copy(parts: List<Pair<String, List<TvChannel>>>) = ChannelPage(group, parts, air, live)
}

private fun dotOf(title: String) = when (title) {
    "Always live", "Live now" -> Color(0xFFFF3B45)
    "Not checked yet" -> Color(0xFFE0B25A)
    "Offline" -> Color(0xFF8A8588)
    else -> null
}

@Composable
private fun SectionTitle(title: String, count: Int) {
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        val dot = dotOf(title)
        if (dot != null) Box(Modifier.size(8.dp).background(dot, RoundedCornerShape(50)))
        else Icon(TvIcons.Heart, contentDescription = null, tint = Color(0xFFFF2A34), modifier = Modifier.size(16.dp))
        Text(title, color = TvColors.Text, fontFamily = Outfit, fontSize = 18.sp)
        Text("$count", color = TvColors.TextDim, fontSize = 13.sp)
    }
}

@Composable
private fun ChannelCard(ch: TvChannel, section: String, number: Int, air: com.example.tv.AirInfo?, favorite: Boolean, onToggleFavorite: () -> Unit, onClick: () -> Unit) {
    val state = air?.state ?: com.example.tv.OnAir.UNKNOWN
    val down = state == com.example.tv.OnAir.OFFLINE
    Column {
        var lit by remember { mutableStateOf(false) }
        val shape = RoundedCornerShape(18.dp)
        TvFocusBox(onClick = onClick, shape = shape) { on ->
            androidx.compose.runtime.SideEffect { lit = on }
            Box(Modifier.fillMaxWidth().aspectRatio(1.65f)) {
                TvChannelLogo(ch, shape, Modifier.fillMaxSize().alpha(if (down && !on) 0.45f else 1f))
                Row(
                    Modifier.align(Alignment.TopStart).padding(9.dp).background(Color(0xB3100A0C), RoundedCornerShape(50))
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(Modifier.size(6.dp).background(dotOf(titleOf(state))!!, RoundedCornerShape(50)))
                    Text(if (number > 0) "$number" else if (down) "Offline" else "Live", color = Color.White, fontSize = 11.sp, lineHeight = 15.sp)
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    ch.name,
                    color = TvColors.Text,
                    fontSize = 12.5.sp,
                    fontWeight = if (lit) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                // What the heading already says isn't repeated: then the card names the channel's kind.
                val note = air?.note.orEmpty()
                Text(if (section != FAVOURITES && (note == section || note == "Offline now")) ch.group else note, color = TvColors.TextDim, fontSize = 11.sp, lineHeight = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            // Separate button (press down from the channel) to add/remove a favourite.
            TvFocusBox(onClick = onToggleFavorite, shape = RoundedCornerShape(50)) { focused ->
                Icon(
                    TvIcons.Heart,
                    contentDescription = if (favorite) "Remove from favourites" else "Add to favourites",
                    tint = if (favorite) Color(0xFFFF2A34) else Color.White.copy(alpha = if (focused) 1f else 0.7f),
                    modifier = Modifier
                        .padding(5.dp)
                        .size(18.dp)
                )
            }
        }
    }
}

// ---------------------------------------------------------------- Settings

@Composable
fun SettingsScreen(
    prefs: UserPreferences,
    console: ConsoleConfig?,
    versionName: String,
    onSource: (ContentSource) -> Unit,
    onLanguage: (ContentLanguage) -> Unit,
    onSafeMode: (Boolean) -> Unit,
    onReload: () -> Unit,
    updateLine: String = "",
    updateReady: Boolean = false,
    onUpdate: () -> Unit = {}
) {
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { firstFocus.focusSoon() }
    val dims = LocalTvDims.current
    val snowAllowed = console?.sectionOn(com.example.data.remote.AppSections.SNOW) ?: true
    TvBackdrop(null, 0.dp)
    val cards = listOf<@Composable (Modifier) -> Unit>(
        { m ->
            SettingCard(TvIcons.Snow, "Winter snow", if (snowAllowed) "Snow falls over the pages, never over a video" else "Off for everyone right now", m) {
                TvButton("On", onClick = { TvLook.letItSnow(true) }, primary = TvLook.snow, small = true)
                TvButton("Off", onClick = { TvLook.letItSnow(false) }, primary = !TvLook.snow, small = true)
            }
        },
        { m ->
            SettingCard(TvIcons.Server, "Server", "All of them are searched together", m) {
                // Cinedor 3, 4 and 5 can't play on a TV (web pages, or files that can only be saved): not offered.
                ContentSource.entries.filter { it != ContentSource.MOVIENEST && it != ContentSource.RTALLY && it != ContentSource.BDHD && (it != ContentSource.FILMSOO || com.example.data.remote.Server6Client.enabled) && (it != ContentSource.FMXBD || com.example.data.remote.Server7Client.enabled) }.forEach { s ->
                    TvButton(s.label, onClick = { onSource(s) }, primary = prefs.source == s, small = true)
                }
            }
        },
        { m ->
            SettingCard(TvIcons.Globe, "Language", "For titles and descriptions", m) {
                ContentLanguage.entries.forEach { l -> TvButton(l.label, onClick = { onLanguage(l) }, primary = prefs.language == l, small = true) }
            }
        },
        { m ->
            SettingCard(TvIcons.Shield, "Safe mode", "Hides 18+ titles", m) {
                TvButton("On", onClick = { onSafeMode(true) }, primary = prefs.safeMode, small = true)
                TvButton("Off", onClick = { onSafeMode(false) }, primary = !prefs.safeMode, small = true)
            }
        },
        { m ->
            SettingCard(TvIcons.Reload, "Admin panel", if (console == null) "Not loaded yet" else "Settings are up to date", m) {
                TvButton("Reload settings", primary = false, small = true, onClick = onReload)
            }
        },
        { m ->
            SettingCard(TvIcons.Download, "App update", updateLine, m) {
                TvButton(if (updateReady) "Update now" else "Check for updates", primary = updateReady, small = true, onClick = onUpdate)
            }
        },
        { m -> SettingCard(TvIcons.Phone, "Play from your phone", "Same Wi-Fi, this app open. In the Cinedor phone app tap Cast on a video and pick this TV.", m) }
    )
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = dims.edge, end = dims.edge, top = if (dims.compact) 20.dp else 28.dp, bottom = 40.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item { PageTitle("Settings") }
        item {
            SettingCard(TvIcons.Palette, "Theme", "The colour of the whole app", Modifier.fillMaxWidth()) {
                TvLook.themes.forEach { t -> ThemeBall(t, firstFocus.takeIf { t === TvLook.theme }) }
            }
        }
        val columns = if (dims.compact) 1 else 2
        cards.chunked(columns).forEach { row ->
            item {
                Row(Modifier.height(androidx.compose.foundation.layout.IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    row.forEach { it(Modifier.weight(1f).fillMaxHeight()) }
                }
            }
        }
        item { Text("Cinedor TV $versionName", color = TvColors.TextDim, fontSize = 12.5.sp) }
    }
}

/** One theme: a glossy ball in its colour with its name. The one that is on has a tick. */
@Composable
private fun ThemeBall(t: TvTheme, first: FocusRequester?) {
    val on = t === TvLook.theme
    Column(Modifier.width(62.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        TvFocusBox(
            onClick = { TvLook.choose(t) }, shape = RoundedCornerShape(50), focusRequester = first ?: remember { FocusRequester() },
            modifier = Modifier.padding(4.dp).semantics { contentDescription = t.name + " theme"; selected = on }
        ) {
            Box(
                Modifier.size(42.dp).background(t.fill).border(1.dp, Color.White.copy(alpha = 0.45f), RoundedCornerShape(50)),
                contentAlignment = Alignment.Center
            ) { if (on) Icon(TvIcons.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(21.dp)) }
        }
        Text(
            t.name, color = if (on) TvColors.Text else TvColors.TextDim, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 1,
            fontWeight = if (on) androidx.compose.ui.text.font.FontWeight.SemiBold else androidx.compose.ui.text.font.FontWeight.Medium
        )
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun SettingCard(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, line: String, modifier: Modifier, content: (@Composable () -> Unit)? = null) {
    Column(modifier.glass(RoundedCornerShape(22.dp)).padding(horizontal = 18.dp, vertical = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp)) {
            Box(Modifier.size(40.dp).glass(RoundedCornerShape(13.dp)), contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(21.dp))
            }
            Column {
                Text(title, color = TvColors.Text, fontFamily = Outfit, fontSize = 16.5.sp, lineHeight = 21.sp)
                Text(line, color = TvColors.TextDim, fontSize = 12.sp, lineHeight = 17.sp)
            }
        }
        if (content != null) {
            Spacer(Modifier.height(14.dp))
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { content() }
        }
    }
}
