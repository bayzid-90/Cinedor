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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.local.UserPreferences
import com.example.data.model.ContentLanguage
import com.example.data.model.ContentSource
import com.example.data.model.MediaItem
import com.example.data.remote.ConsoleConfig
import com.example.data.remote.TvChannel
import com.example.data.remote.TvChannels
import com.example.data.remote.TvHealth
import com.example.data.local.TvFavorites
import androidx.compose.foundation.layout.size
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
        Column(Modifier.padding(start = dims.edge, end = dims.edge, top = if (dims.compact) 20.dp else 36.dp, bottom = 8.dp)) {
            Text("Search", color = TvColors.Text, fontSize = dims.pageTitle, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(14.dp))
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                placeholder = { Text("Movies, series, anime, drama…") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearch(query) }),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color.White,
                    unfocusedBorderColor = TvColors.TextDim,
                    focusedTextColor = TvColors.Text,
                    unfocusedTextColor = TvColors.Text,
                    cursorColor = TvColors.Accent
                ),
                modifier = Modifier.fillMaxWidth(if (dims.compact) 1f else 0.6f).focusRequester(fieldFocus)
            )
        }
    }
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
                else PosterGrid(state.data, onOpen, showHero = false, focusFirst = false)
        }
    }
}

// ---------------------------------------------------------------- Live TV

@Composable
fun LiveTvScreen(state: Load<List<TvChannel>>, onPlay: (TvChannel) -> Unit, onRetry: () -> Unit) {
    when (state) {
        is Load.Loading -> CenterLoading()
        is Load.Failed -> CenterMessage(state.message, "Try again", onRetry)
        is Load.Ready -> {
            val all = state.data
            val context = LocalContext.current
            remember { TvFavorites.load(context) }
            val favKeys by TvFavorites.keys.collectAsStateWithLifecycle()
            val favGroup = "★ Favourites"
            val groups = remember(all, favKeys) {
                (if (favKeys.isNotEmpty()) listOf(favGroup) else emptyList()) +
                    TvChannels.groups.filter { g -> g == "All" || all.any { g in it.tags } }
            }
            var group by rememberSaveable { mutableStateOf("All") }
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
                Text(
                    "Live TV",
                    color = TvColors.Text,
                    fontSize = dims.pageTitle,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = dims.edge, top = if (dims.compact) 20.dp else 36.dp)
                )
                if (usingKeys()) Text(
                    "While watching: type a channel number · CH+ / CH− or ▲ ▼ to change channel",
                    color = TvColors.TextDim,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(start = dims.edge, end = dims.edge, bottom = 6.dp)
                )
                LazyRow(
                    contentPadding = PaddingValues(horizontal = dims.edge, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(groups, key = { it }) { g ->
                        TvButton(g, onClick = { group = g }, primary = g == group,
                            focusRequester = if (g == groups.firstOrNull()) firstFocus else null)
                    }
                }
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(dims.channel),
                    contentPadding = PaddingValues(start = dims.edge, end = dims.edge, top = 12.dp, bottom = 48.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    itemsIndexed(shown, key = { i, c -> "${c.id}_$i" }) { _, ch ->
                        ChannelCard(
                            ch = ch,
                            number = numbers[ch] ?: 0,
                            favorite = TvFavorites.keyOf(ch) in favKeys,
                            onToggleFavorite = { TvFavorites.toggle(context, ch) }
                        ) { onPlay(ch) }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChannelCard(ch: TvChannel, number: Int, favorite: Boolean, onToggleFavorite: () -> Unit, onClick: () -> Unit) {
    Column {
        TvFocusBox(onClick = onClick) {
            Box(
                Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(TvColors.Card),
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
                        modifier = Modifier.fillMaxSize().padding(16.dp)
                    )
                } else {
                    Text(ch.name, color = TvColors.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                }
                if (number > 0) {
                    Text(
                        "$number",
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Black,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(5.dp))
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
                Text(
                    "LIVE",
                    color = Color.White,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                        .background(TvColors.Accent, RoundedCornerShape(3.dp))
                        .padding(horizontal = 4.dp, vertical = 1.dp)
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                (if (number > 0) "$number. " else "") + ch.name + if (TvHealth.isDown(ch)) "  · offline?" else "",
                color = TvColors.Text,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            // Separate button (press down from the channel) to add/remove a favourite.
            TvFocusBox(onClick = onToggleFavorite, shape = RoundedCornerShape(50)) { focused ->
                Icon(
                    if (favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    contentDescription = if (favorite) "Remove from favourites" else "Add to favourites",
                    tint = if (focused) Color.Black else if (favorite) Color(0xFFFF3B5C) else TvColors.TextDim,
                    modifier = Modifier
                        .background(if (focused) Color.White else Color.Transparent)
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
    onReload: () -> Unit
) {
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { firstFocus.focusSoon() }
    val dims = LocalTvDims.current
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = dims.edge, end = dims.edge, top = if (dims.compact) 20.dp else 36.dp, bottom = 48.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp)
    ) {
        item { Text("Settings", color = TvColors.Text, fontSize = dims.pageTitle, fontWeight = FontWeight.Bold) }
        item {
            SettingGroup("Server") {
                // Server 3 plays in a web page, which the TV player doesn't have: not offered on TV.
                ContentSource.entries.filter { it != ContentSource.MOVIENEST && it != ContentSource.RTALLY && (it != ContentSource.FILMSOO || com.example.data.remote.Server6Client.enabled) && (it != ContentSource.FMXBD || com.example.data.remote.Server7Client.enabled) }.forEachIndexed { i, s ->
                    TvButton(s.label, onClick = { onSource(s) }, primary = prefs.source == s,
                        focusRequester = if (i == 0) firstFocus else null)
                }
            }
        }
        item {
            SettingGroup("Language") {
                ContentLanguage.entries.forEach { l ->
                    TvButton(l.label, onClick = { onLanguage(l) }, primary = prefs.language == l)
                }
            }
        }
        item {
            SettingGroup("Safe mode (hide 18+ titles)") {
                TvButton("On", onClick = { onSafeMode(true) }, primary = prefs.safeMode)
                TvButton("Off", onClick = { onSafeMode(false) }, primary = !prefs.safeMode)
            }
        }
        item {
            SettingGroup("Admin panel") {
                TvButton("Reload settings", icon = Icons.Rounded.Refresh, primary = false, onClick = onReload)
            }
            Spacer(Modifier.height(8.dp))
            Text(
                if (console == null) "Not loaded yet." else "Settings are up to date.",
                color = TvColors.TextDim,
                fontSize = 13.sp
            )
        }
        item {
            SettingGroup("Play from your phone") {
                Text(
                    "Keep this app open, with the phone on the same Wi-Fi. In the Cinedor phone app, tap Cast on a video and pick this TV.",
                    color = TvColors.TextDim,
                    fontSize = 13.sp
                )
            }
        }
        item { Text("Cinedor TV $versionName", color = TvColors.TextDim, fontSize = 13.sp) }
    }
}

@Composable
private fun SettingGroup(title: String, content: @Composable () -> Unit) {
    Column {
        Text(title, color = TvColors.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) { content() }
    }
}
