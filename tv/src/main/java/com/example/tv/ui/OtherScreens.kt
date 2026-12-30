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
fun LiveTvScreen(state: Load<List<TvChannel>>, checking: String, onGroup: (String) -> Unit, onPlay: (TvChannel, List<TvChannel>) -> Unit, onRetry: () -> Unit) {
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
            val shown = remember(all, group, favKeys) {
                when (group) {
                    "All" -> all
                    favGroup -> all.filter { TvFavorites.keyOf(it) in favKeys }
                    else -> all.filter { group in it.tags }
                }.sortedBy { if (TvFavorites.keyOf(it) in favKeys) 0 else 1 }
            }
            val firstFocus = remember { FocusRequester() }
            LaunchedEffect(Unit) { firstFocus.focusSoon() }
            // Every channel keeps one number (its place in the full list), also inside a group.
            val numbers = remember(all) { all.withIndex().associate { (i, c) -> c to i + 1 } }
            val dims = LocalTvDims.current
            Column(Modifier.fillMaxSize()) {
                Row(
                    Modifier.fillMaxWidth().padding(start = dims.edge, end = dims.edge, top = if (dims.compact) 20.dp else 28.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PageTitle("Live TV")
                    Spacer(Modifier.width(16.dp))
                    GlassChip(checking.ifEmpty { "${shown.size} on air now" })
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
                    modifier = Modifier.fillMaxSize()
                ) {
                    itemsIndexed(shown, key = { i, c -> "${c.id}_$i" }) { _, ch ->
                        ChannelCard(
                            ch = ch,
                            number = numbers[ch] ?: 0,
                            favorite = TvFavorites.keyOf(ch) in favKeys,
                            onToggleFavorite = { TvFavorites.toggle(context, ch) }
                        ) { onPlay(ch, shown) }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChannelCard(ch: TvChannel, number: Int, favorite: Boolean, onToggleFavorite: () -> Unit, onClick: () -> Unit) {
    Column {
        var lit by remember { mutableStateOf(false) }
        val shape = RoundedCornerShape(18.dp)
        TvFocusBox(onClick = onClick, shape = shape) { on ->
            androidx.compose.runtime.SideEffect { lit = on }
            Box(
                Modifier.fillMaxWidth().aspectRatio(1.65f).glass(shape),
                contentAlignment = Alignment.Center
            ) {
                val candidates = androidx.compose.runtime.remember(ch.logo, ch.logos) { ch.logoCandidates }
                var logoIndex by androidx.compose.runtime.remember(candidates) { androidx.compose.runtime.mutableIntStateOf(0) }
                if (logoIndex < candidates.size) {
                    AsyncImage(
                        model = candidates[logoIndex],
                        contentDescription = ch.name,
                        contentScale = ContentScale.Fit,
                        onError = { logoIndex += 1 },
                        modifier = Modifier.fillMaxSize().padding(horizontal = 22.dp, vertical = 20.dp)
                    )
                } else {
                    Text(ch.name, color = TvColors.Text, fontFamily = Outfit, fontSize = 18.sp, lineHeight = 23.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 12.dp))
                }
                Row(
                    Modifier.align(Alignment.TopStart).padding(8.dp).background(Color(0x99100A0C), RoundedCornerShape(50))
                        .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(50)).padding(horizontal = 8.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(Modifier.size(6.dp).background(Color(0xFFFF3B45), RoundedCornerShape(50)))
                    Text(if (number > 0) "$number" else "Live", color = Color.White, fontSize = 11.sp, lineHeight = 15.sp)
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                ch.name,
                color = TvColors.Text,
                fontSize = 12.5.sp,
                fontWeight = if (lit) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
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
