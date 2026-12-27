package com.example.kids

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.example.data.remote.TvChannel
import com.example.data.remote.TvChannels
import com.example.data.remote.TvHealth
import com.example.i18n.Text
import com.example.ui.components.AdultPinDialog
import com.example.ui.components.AppGuide
import com.example.ui.components.AppGuideHost
import com.example.ui.components.KidsLock
import com.example.ui.components.PinMode
import com.example.ui.components.glassAccent
import com.example.ui.components.glassBackground
import com.example.ui.components.glassBubble
import com.example.ui.components.glassRim
import com.example.ui.theme.OnAccent
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ThemeState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

internal tailrec fun Context.activity(): Activity? = when (this) { is Activity -> this; is ContextWrapper -> baseContext.activity(); else -> null }

private enum class Ask { PARENTS, MORE_TIME }

// The playlists file these two under Kids, but they are not cartoons.
private val NOT_CARTOONS = listOf("VTV", "God Stands")

/** The cartoon channels of Live TV; the ones known to be off are left out. */
internal suspend fun kidsChannels(context: Context): List<TvChannel> {
    val all = TvChannels.applyOverrides(TvChannels.load(context)).filter { c -> c.group == "Kids" && c.sources.isNotEmpty() && NOT_CARTOONS.none { c.name.startsWith(it) } }
    return TvChannels.withLogos(context, TvHealth.applyKnown(context, all)).filterNot { TvHealth.isDown(it) }
}

/**
 * The whole of Kids: the house, the TV with its remote, the search and the parents' page.
 * [ready] = the app's splash is over.
 */
@Composable
fun KidsApp(ready: Boolean) {
    val context = LocalContext.current
    // The id of what is on the TV; live channels have their own remote.
    var live by rememberSaveable { mutableStateOf(false) }
    var onTv by rememberSaveable { mutableStateOf<String?>(null) }
    var shows by remember { mutableStateOf<List<KidsShow>>(emptyList()) }
    var channels by remember { mutableStateOf<List<TvChannel>>(emptyList()) }
    LaunchedEffect(Unit) { shows = KidsShows.load(context); }
    LaunchedEffect(Unit) {
        val all = runCatching { kidsChannels(context) }.getOrDefault(emptyList())
        channels = all
        // Tried in the background, so the remote soon holds only the ones that are on. Never while a channel is being watched.
        if (TvHealth.enabled && all.isNotEmpty()) {
            runCatching { TvHealth.checkMore(context, all) { _, _ -> } }
            androidx.compose.runtime.snapshotFlow { live && onTv != null }.first { !it }
            channels = TvHealth.applyKnown(context, all).filterNot { TvHealth.isDown(it) }
        }
    }
    val mine = remember(shows, KidsMode.age) { KidsShows.forAge(shows, KidsMode.age) }

    var parents by rememberSaveable { mutableStateOf(!KidsMode.ready) }
    var ask by remember { mutableStateOf<Ask?>(null) }
    var giving by remember { mutableStateOf(false) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var big by remember { mutableStateOf(false) }
    val house = rememberLazyListState()
    // Looked at every second, but the page changes only when these do.
    val night by remember { androidx.compose.runtime.derivedStateOf { KidsMode.over } }
    val spent by remember { androidx.compose.runtime.derivedStateOf { (KidsMode.spent * 60).toInt() / 60f } }

    // The clock runs only while a child has Kids open on the screen.
    val life = LocalLifecycleOwner.current
    LaunchedEffect(ready, parents) {
        if (!ready || parents) return@LaunchedEffect
        life.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var n = 0
            try { while (true) { delay(1_000); KidsMode.count(1_000); if (++n % 15 == 0) KidsMode.save(context) } } finally { KidsMode.save(context) }
        }
    }
    LaunchedEffect(night) { if (night) { onTv = null; searching = false; big = false; KidsMode.save(context) } }

    val items = remember(mine, channels, live) { if (live) channels.map { KidsItem(null, it) } else mine.map { KidsItem(it, null) } }
    val at = onTv?.let { id -> items.indexOfFirst { it.id == id } }?.takeIf { it >= 0 }
    val watching = at != null && !night && !parents

    // The house stands upright; at the TV the phone may be turned.
    DisposableEffect(watching, big) {
        val a = context.activity()
        a?.requestedOrientation = when {
            !watching -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            big -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            else -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
        onDispose { a?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
    }
    val dark = ThemeState.current.isDark
    DisposableEffect(parents, dark) {
        val w = context.activity()?.window
        if (w != null) WindowCompat.getInsetsController(w, w.decorView).isAppearanceLightStatusBars = parents && !dark
        onDispose { if (w != null) WindowCompat.getInsetsController(w, w.decorView).isAppearanceLightStatusBars = !dark }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val sideways = maxWidth > maxHeight
        DisposableEffect(sideways && watching) {
            val w = context.activity()?.window
            if (w != null && sideways && watching) {
                val c = WindowCompat.getInsetsController(w, w.decorView)
                c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                with(com.example.ui.components.PlayerWindow) { w.useWholeScreen(true) }
                c.hide(WindowInsetsCompat.Type.systemBars())
            }
            onDispose { if (w != null) { with(com.example.ui.components.PlayerWindow) { w.useWholeScreen(false) }; WindowCompat.getInsetsController(w, w.decorView).show(WindowInsetsCompat.Type.systemBars()) } }
        }
        // Going back out of Kids is the parents' too.
        BackHandler { if (parents) { if (KidsMode.ready) parents = false else KidsMode.leave(context) } else if (searching) searching = false else ask = Ask.PARENTS }
        when {
            parents -> ParentsPage(
                shows, onOpen = { KidsMode.begin(context); parents = false }, onLeave = { KidsMode.leave(context) },
                onGuide = { AppGuide.againForKids(context); KidsMode.begin(context); onTv = null; searching = false; parents = false }
            )
            watching -> androidx.compose.runtime.key(live) {
                KidsTv(items, at!!, KidsMode.sound, onHome = { onTv = null; big = false }, onLock = { ask = Ask.PARENTS }, onBig = { big = it }, onTurned = { onTv = it })
            }
            searching -> KidsSearch(mine, spent, onBack = { searching = false }, onOpen = { live = false; onTv = it.id })
            mine.isNotEmpty() -> KidsHouse(
                mine, spent, night, channels.isNotEmpty(), house, onOpen = { live = false; onTv = it.id },
                onChannels = { channels.firstOrNull()?.let { live = true; onTv = it.id } }, onSearch = { searching = true },
                onLock = { ask = Ask.PARENTS }, onMoreTime = { ask = Ask.MORE_TIME }
            )
            else -> Box(Modifier.fillMaxSize().background(Color(0xFF3FB0EE)))
        }
        val page = when {
            !ready || parents || night || ask != null || searching || sideways -> null
            watching -> AppGuide.Page.KIDS_TV
            else -> AppGuide.Page.KIDS
        }
        AppGuideHost(page, afterMs = 1200L)
    }

    ask?.let { a ->
        AdultPinDialog(
            mode = PinMode.VERIFY, title = "For parents", store = KidsLock, fingerprint = true, onDismiss = { ask = null },
            onSuccess = { ask = null; if (a == Ask.PARENTS) { parents = true; big = false } else giving = true }
        )
    }
    if (giving) MoreTime(onPick = { KidsMode.moreTime(context, it); giving = false }, onDismiss = { giving = false })
}

// ---------------------------------------------------------------------------
// Parents
// ---------------------------------------------------------------------------

private fun timeName(m: Int) = when { m == 0 -> "No limit"; m < 60 -> "$m min"; m == 60 -> "1 hour"; else -> "${m / 60} hours" }
private fun soundName(s: String) = when (s) { "bn" -> "Bangla"; "hi" -> "Hindi"; else -> "English" }

private val Big = TextStyle(fontFamily = OutfitFontFamily, fontWeight = FontWeight.Medium)

@Composable
internal fun ParentsPage(shows: List<KidsShow>, onOpen: () -> Unit, onLeave: () -> Unit, onGuide: () -> Unit) {
    val context = LocalContext.current
    var newPin by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize().glassBackground().verticalScroll(rememberScrollState()).systemBarsPadding().padding(horizontal = 16.dp).testTag("kids_parents"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(Modifier.widthIn(max = 560.dp)) {
            Row(Modifier.padding(top = 14.dp, bottom = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                DoorFace(Modifier.size(54.dp)); Spacer(Modifier.width(14.dp))
                Column {
                    androidx.compose.material3.Text("Kids", color = TextPrimary, style = Big.copy(fontSize = 27.sp, lineHeight = 32.sp))
                    Text("For parents", color = TextSecondary, fontSize = 15.sp)
                }
            }
            Card("Time a day", if (KidsMode.usedMs >= 60_000L) "${KidsMode.usedMs / 60_000L} min watched today" else "At the end it becomes night and the videos stop") {
                Choices(KidsMode.TIMES.map { timeName(it) }, KidsMode.TIMES.indexOf(KidsMode.minutes), 3) { KidsMode.chooseTime(context, KidsMode.TIMES[it]) }
            }
            Card("Age", "${KidsShows.forAge(shows, KidsMode.age).size} cartoons for this age") {
                Choices(listOf("2 to 4", "5 to 8", "9 to 12"), KidsMode.AGES.indexOf(KidsMode.age), 3) { KidsMode.chooseAge(context, KidsMode.AGES[it]) }
            }
            Card("Language", "If a cartoon doesn't have it, it plays in another one") {
                Choices(KidsMode.SOUNDS.map { soundName(it) }, KidsMode.SOUNDS.indexOf(KidsMode.sound), 3) { KidsMode.chooseSound(context, KidsMode.SOUNDS[it]) }
            }
            if (KidsMode.ready) Row(Modifier.padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Wide("Change PIN", false, Modifier.weight(1f)) { newPin = true }
                Wide("Show the guide", false, Modifier.weight(1f).testTag("kids_guide_again"), onGuide)
            }
            Text(
                "The phone's Home button still works. Whoever opens Cinedor again comes back to Kids.",
                color = TextSecondary, fontSize = 14.sp, lineHeight = 20.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 18.dp)
            )
            Wide(if (KidsMode.ready) "Back to Kids" else "Open Kids", true, Modifier.fillMaxWidth().testTag("kids_open"), onOpen)
            Spacer(Modifier.height(10.dp))
            Wide(if (KidsMode.ready) "Leave Kids" else "Not now", false, Modifier.fillMaxWidth().testTag("kids_leave"), onLeave)
            Spacer(Modifier.height(20.dp))
        }
    }
    if (newPin) AdultPinDialog(PinMode.CREATE, "New PIN", onSuccess = { newPin = false }, onDismiss = { newPin = false }, store = KidsLock, createHint = "Create a PIN for parents. A child can't leave Kids without it.")
}

@Composable
private fun Card(title: String, note: String, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(28.dp)
    val p = ThemeState.current
    Column(
        Modifier.padding(bottom = 12.dp).fillMaxWidth().clip(shape).background(if (p.isDark) Color.White.copy(alpha = 0.09f) else Color.White.copy(alpha = 0.62f)).glassRim(shape).padding(16.dp)
    ) {
        Text(title, color = TextPrimary, style = Big.copy(fontSize = 20.sp))
        Text(note, color = TextSecondary, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(top = 2.dp, bottom = 13.dp))
        content()
    }
}

@Composable
private fun Choices(names: List<String>, chosen: Int, inRow: Int, onPick: (Int) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
    names.chunked(inRow).forEachIndexed { r, row ->
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            row.forEachIndexed { c, n -> val i = r * inRow + c; Wide(n, i == chosen, Modifier.weight(1f)) { onPick(i) } }
        }
    }
}

@Composable
private fun Wide(text: String, strong: Boolean, modifier: Modifier, onClick: () -> Unit) = Box(
    modifier.heightIn(min = 48.dp).then(if (strong) Modifier.glassAccent(CircleShape) else Modifier.glassBubble(CircleShape)).clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 8.dp),
    contentAlignment = Alignment.Center
) { Text(text, color = if (strong) OnAccent else TextPrimary, textAlign = TextAlign.Center, maxLines = 2, style = Big.copy(fontSize = 16.sp, lineHeight = 21.sp)) }

@Composable
private fun MoreTime(onPick: (Int) -> Unit, onDismiss: () -> Unit) = Dialog(onDismissRequest = onDismiss) {
    val shape = RoundedCornerShape(30.dp)
    Column(Modifier.clip(shape).glassBackground().glassRim(shape).padding(22.dp).testTag("kids_give"), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("How much more?", color = TextPrimary, style = Big.copy(fontSize = 23.sp), modifier = Modifier.padding(bottom = 16.dp))
        listOf(15, 30, 60).forEach { m -> Wide("$m min", m == 15, Modifier.fillMaxWidth()) { onPick(m) }; Spacer(Modifier.height(10.dp)) }
        Wide("Not now", false, Modifier.fillMaxWidth(), onDismiss)
    }
}

// ---------------------------------------------------------------------------
// Search
// ---------------------------------------------------------------------------

@Composable
internal fun KidsSearch(shows: List<KidsShow>, spent: Float, onBack: () -> Unit, onOpen: (KidsShow) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    val found = remember(shows, text) { if (text.isBlank()) shows else KidsShows.search(shows, text) }
    val paint = remember(spent) { HousePaint(evening(spent)) }
    val focus = LocalFocusManager.current
    BoxWithConstraints(Modifier.fillMaxSize().drawBehind { drawRect(Brush.verticalGradient(0f to paint.sky[0], 0.22f to paint.sky[1], 0.23f to paint.wall)) }.testTag("kids_search_page")) {
        val u = remember(maxWidth) { U((maxWidth.value / 393f).coerceAtMost(1.5f)) }
        val snow = com.example.ui.components.WinterSnow.on
        Column(Modifier.fillMaxSize().statusBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.width(u(393)).padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                RoundGlass(Icons.AutoMirrored.Rounded.ArrowBack, "Back", u, onBack); Spacer(Modifier.width(10.dp))
                Row(Modifier.weight(1f).height(46.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.94f)).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Search, null, tint = Color(0xFF5A6472), modifier = Modifier.size(21.dp)); Spacer(Modifier.width(9.dp))
                    Box(Modifier.weight(1f)) {
                        if (text.isEmpty()) Text("Find a cartoon", color = Color(0xFF5A6472), fontSize = 17.sp, maxLines = 1)
                        BasicTextField(
                            text, { text = it }, singleLine = true, textStyle = TextStyle(color = Color(0xFF17131A), fontSize = 17.sp), cursorBrush = SolidColor(Color(0xFFE01822)),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                            modifier = Modifier.fillMaxWidth().testTag("kids_search_text")
                        )
                    }
                }
            }
            Box(Modifier.fillMaxSize().drawBehind { drawRect(paint.wall); drawRect(paint.trim, size = androidx.compose.ui.geometry.Size(size.width, 10 * u.k * density)); if (snow) snowLedge(-6f, size.width + 6f, 0f, 9 * u.k * density, paint) }.imePadding(), contentAlignment = Alignment.TopCenter) {
                if (found.isEmpty()) Text("Not found. Try another name.", color = Color.White, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 60.dp), style = Big.copy(fontSize = 19.sp))
                LazyVerticalGrid(
                    GridCells.Fixed(3), Modifier.width(u(393)).fillMaxSize().padding(top = u(10)).navigationBarsPadding(),
                    contentPadding = PaddingValues(start = u(20), end = u(20), top = u(22), bottom = u(30)), horizontalArrangement = Arrangement.spacedBy(u(15)), verticalArrangement = Arrangement.spacedBy(u(18))
                ) {
                    items(found, key = { it.id }) { s ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Window(s, u(98), u(112), true, false, u, paint, 0f, snow, true, Modifier.padding(top = u(4)), onOpen)
                            androidx.compose.material3.Text(
                                s.label, color = Color.White, textAlign = TextAlign.Center, maxLines = 2, minLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = u(20)), style = Big.copy(fontSize = u.text(13), lineHeight = u.text(17))
                            )
                        }
                    }
                }
            }
        }
    }
}
