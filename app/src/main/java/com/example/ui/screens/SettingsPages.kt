package com.example.ui.screens

import com.example.ui.components.SilkPages
import com.example.ui.components.SilkWay
import com.example.ui.components.silk
import android.text.format.Formatter
import com.example.i18n.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import com.example.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.annotation.ExperimentalCoilApi
import coil.compose.AsyncImage
import coil.imageLoader
import com.example.data.local.UserPreferences
import com.example.data.model.ContentLanguage
import com.example.data.remote.SmartDns
import com.example.ui.components.AdultLock
import com.example.ui.components.AdultPinDialog
import com.example.ui.components.AppSettings
import com.example.ui.components.NetSpeed
import com.example.ui.components.NetSpeedCard
import com.example.ui.components.PinMode
import com.example.ui.components.QuickAccessNotification
import com.example.ui.components.WinterSnow
import com.example.ui.components.cinedorSwitchColors
import com.example.ui.components.downloadedBytes
import com.example.ui.components.glassBackground
import com.example.ui.theme.CinedorPalettes
import com.example.ui.theme.CinetorRed
import com.example.ui.theme.OnAccent
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ThemeState
import kotlin.math.abs

private enum class SetPage(val title: String) {
    MAIN("Settings"), THEME("Theme"), PLAYER("Video player"), SUBTITLES("Subtitles"), NETWORK("Internet and DNS"),
    DOWNLOADS("Downloads"), LANGUAGE("Language"), PRIVACY("Privacy and 18+ PIN")
}

private val SkipSteps = listOf(5, 10, 15, 30)
private val SubtitleSizes = listOf("Small", "Normal", "Large", "XL")

/** Settings: a big film picture on top, thin rows under it; every row opens its own page. */
@OptIn(ExperimentalCoilApi::class)
@Composable
fun SettingsScreen(
    preferences: UserPreferences,
    onBack: () -> Unit,
    onUpdateLanguage: (ContentLanguage) -> Unit,
    /** Hides 18+ again when the PIN is removed. */
    onLockNow: (Boolean) -> Unit,
    onClearHistory: () -> Unit,
    modifier: Modifier = Modifier,
    /** Wide film pictures for the card. */
    wide: List<String> = emptyList(),
    /** Tall posters for the full-screen Theme page. */
    tall: List<String> = emptyList()
) {
    val context = LocalContext.current
    var page by rememberSaveable { mutableStateOf(SetPage.MAIN) }
    // One film for the whole visit, so the picture doesn't jump from page to page.
    val cardPics = remember { (wide + tall).distinct() }
    val tallPics = remember { (tall + wide).distinct() }
    val back = { if (page == SetPage.MAIN) onBack() else page = SetPage.MAIN }
    BackHandler { back() }

    SilkPages(page, if (page == SetPage.MAIN) 0 else 1, Modifier.fillMaxSize()) {
    if (page == SetPage.THEME) {
        ThemePage(tallPics, back, modifier)
        return@SilkPages
    }

    // Every page starts at its own top.
    key(page) {
        Column(
            modifier = modifier
                .fillMaxSize()
                .glassBackground()
                .statusBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 120.dp)
        ) {
            IconButton(onClick = back, modifier = Modifier.padding(start = 8.dp, top = 4.dp)) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = TextPrimary)
            }
            when (page) {
                SetPage.MAIN -> MainPage(preferences, cardPics) { page = it }
                SetPage.PLAYER -> PlayerPage(cardPics)
                SetPage.SUBTITLES -> SubtitlePage(cardPics)
                SetPage.NETWORK -> {
                    PageTitle(page.title, "Speed test, data use and DNS")
                    Column(Modifier.padding(horizontal = 24.dp)) { NetSpeedCard() }
                    SectionLabel("DNS")
                    Rows(SmartDns.Mode.entries.map { m ->
                        { PickRow(m.label, AppSettings.dnsMode == m) { AppSettings.setDns(context, m) } }
                    })
                    Text(
                        "Wi-Fi বা ISP কোনো লাইভ টিভি / ভিডিও সার্ভার ব্লক করলে DNS-over-HTTPS দিয়ে চুপচাপ পাশ কাটিয়ে যায়। " +
                            "Auto সবচেয়ে দ্রুত provider নিজেই বেছে নেয়। কোনো চ্যানেল না চললে অন্য একটা দিয়ে দেখুন।",
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                        color = TextSecondary,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp)
                    )
                }
                SetPage.DOWNLOADS -> {
                    val size = remember { Formatter.formatShortFileSize(context, downloadedBytes(context)) }
                    PageTitle(page.title, "$size used by Cinedor")
                    Rows(listOf(
                        { SwitchRow("Download on Wi-Fi only", AppSettings.wifiOnlyDownloads) { AppSettings.setWifiOnly(context, it) } },
                        { ValueRow("Downloaded files", size) },
                        { ValueRow("Download folder", "Internal storage") }
                    ))
                }
                SetPage.LANGUAGE -> {
                    PageTitle(page.title, "The language of the app")
                    Rows(ContentLanguage.entries.map { l ->
                        { PickRow(listOfNotNull(l.label, com.example.i18n.Lang.ownName(l.code)).joinToString(" · "), (com.example.i18n.Lang.code ?: preferences.language.code) == l.code) { onUpdateLanguage(l) } }
                    })
                }
                SetPage.PRIVACY -> PrivacyPage(onLockNow, onClearHistory)
                SetPage.THEME -> Unit
            }
        }
    }
    }
}

// ---------------------------------------------------------------------------
// Pages
// ---------------------------------------------------------------------------

@Composable
private fun MainPage(preferences: UserPreferences, pics: List<String>, open: (SetPage) -> Unit) {
    val context = LocalContext.current
    var confirmReset by remember { mutableStateOf(false) }
    val downloads = remember { Formatter.formatShortFileSize(context, downloadedBytes(context)) }
    val network = remember { NetSpeed.networkName(context) }
    val theme = ThemeState.current.name

    FilmCard(pics)
    PageTitle(SetPage.MAIN.title, "$theme theme") {
        // Only for the look: the Theme row below opens the page.
        Box(Modifier.size(48.dp).testTag("palette"), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.Palette, contentDescription = null, tint = TextPrimary, modifier = Modifier.size(25.dp))
        }
    }
    val speed = NetSpeed.lastDown
    Rows(listOf(
        { OpenRow("Theme", theme) { open(SetPage.THEME) } },
        { OpenRow("Video player", "Skip ${AppSettings.doubleTapSkipSec}s") { open(SetPage.PLAYER) } },
        { OpenRow("Subtitles", SubtitleSizes[AppSettings.subtitleSize.coerceIn(0, 3)]) { open(SetPage.SUBTITLES) } },
        { OpenRow("Internet and DNS", if (speed > 0) "%.1f Mbps".format(speed * 8 / 1_000_000.0) else network) { open(SetPage.NETWORK) } },
        { OpenRow("Downloads", downloads) { open(SetPage.DOWNLOADS) } },
        { OpenRow("Language", preferences.language.label) { open(SetPage.LANGUAGE) } },
        { OpenRow("Privacy and 18+ PIN", if (AdultLock.hasPin) "PIN on" else "") { open(SetPage.PRIVACY) } },
        { OpenRow("App guide", "") {
            com.example.ui.components.AppGuide.again(context)
            Toast.makeText(context, "The guide shows again on every page", Toast.LENGTH_SHORT).show()
        } },
        { LinkRow("Reset settings", "", accent = true) { confirmReset = true } }
    ))
    if (confirmReset) {
        ConfirmDialog(
            title = "Reset settings?",
            body = "Theme, player and download preferences go back to default. History and My List are kept.",
            confirm = "Reset",
            onConfirm = {
                AppSettings.reset(context)
                confirmReset = false
                Toast.makeText(context, "Settings reset", Toast.LENGTH_SHORT).show()
            },
            onDismiss = { confirmReset = false }
        )
    }
}

/** The whole screen is the film; under it the theme's name and all the themes in one line. */
@Composable
private fun ThemePage(pics: List<String>, onBack: () -> Unit, modifier: Modifier) {
    val context = LocalContext.current
    val p = ThemeState.current
    val index = AppSettings.themeIndex
    val screen = LocalConfiguration.current.screenHeightDp.dp
    // The clock and battery sit on the film here, so they stay white in light themes too.
    val view = LocalView.current
    fun darkClock(on: Boolean) {
        val window = (view.context as? android.app.Activity)?.window ?: return
        androidx.core.view.WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = on
    }
    SideEffect { if (!p.isDark) darkClock(false) }
    DisposableEffect(Unit) { onDispose { darkClock(!ThemeState.current.isDark) } }
    Box(modifier.fillMaxSize().background(p.background)) {
        FilmPicture(pics, Modifier.fillMaxWidth().height(screen * 0.74f))
        Box(
            Modifier.fillMaxWidth().height(screen * 0.74f + 1.dp).background(
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.38f), 0.2f to Color.Transparent, 0.4f to Color.Transparent,
                    // Under the words the poster's own title must not shine through.
                    0.7f to p.background.copy(alpha = 0.9f), 0.8f to p.background, 1f to p.background
                )
            )
        )
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 122.dp)
        ) {
            Spacer(Modifier.height(screen * 0.5f))
            Column(Modifier.silk().padding(horizontal = 24.dp)) {
                Text("Theme ${index + 1} of ${CinedorPalettes.size}", style = MaterialTheme.typography.bodyMedium, color = p.textPrimary.copy(alpha = 0.75f))
                Text(
                    p.name,
                    style = TextStyle(fontFamily = OutfitFontFamily, fontWeight = FontWeight.Normal, fontSize = 52.sp, lineHeight = 58.sp, letterSpacing = (-1).sp),
                    color = p.textPrimary,
                    modifier = Modifier.testTag("theme_name")
                )
                Text(p.description, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp), color = p.textPrimary.copy(alpha = 0.82f))
                Spacer(Modifier.height(16.dp))
                Row(Modifier.fillMaxWidth().height(64.dp)) {
                    CinedorPalettes.forEachIndexed { i, pal ->
                        val on = i == index
                        val h by animateDpAsState(if (on) 60.dp else 44.dp, label = "bar")
                        // The touch area is the full slot, wider than the bar you see.
                        Box(
                            Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .selectable(selected = on, role = Role.RadioButton) { AppSettings.setTheme(context, i) }
                                .semantics { contentDescription = pal.name }
                                .testTag("theme_$i"),
                            contentAlignment = Alignment.BottomCenter
                        ) {
                            Box(
                                Modifier
                                    .padding(horizontal = 3.5.dp)
                                    .fillMaxWidth()
                                    .height(h)
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(Brush.verticalGradient(0.6f to pal.accent, 0.6f to pal.background))
                                    .border(if (on) 2.dp else 1.dp, if (on) p.textPrimary else p.textPrimary.copy(alpha = 0.22f), RoundedCornerShape(7.dp))
                            )
                        }
                    }
                }
            }
            if (WinterSnow.allowed) {
                Spacer(Modifier.height(10.dp))
                SwitchRow("Winter snow", AppSettings.snowOn) { AppSettings.setSnow(context, it) }
            }
        }
        IconButton(onClick = onBack, modifier = Modifier.statusBarsPadding().padding(start = 8.dp, top = 4.dp)) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White)
        }
    }
}

@Composable
private fun PlayerPage(pics: List<String>) {
    val context = LocalContext.current
    val skip = AppSettings.doubleTapSkipSec
    val at = SkipSteps.indices.minByOrNull { abs(SkipSteps[it] - skip) } ?: 1
    fun pick(i: Int) = AppSettings.setSkip(context, SkipSteps[i.coerceIn(SkipSteps.indices)])

    FilmCard(pics)
    PageTitle(SetPage.PLAYER.title, "Double tap jumps $skip seconds")
    StepSlider(SkipSteps.map { "${it}s" }, at, "Double-tap skip", "skip") { pick(it) }
    Row(
        Modifier.silk().fillMaxWidth().padding(top = 4.dp, bottom = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(26.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = { pick(at - 1) }, enabled = at > 0, modifier = Modifier.size(52.dp)) {
            Icon(Icons.Rounded.Remove, contentDescription = "Shorter skip", tint = TextPrimary.copy(alpha = if (at > 0) 1f else 0.3f), modifier = Modifier.size(28.dp))
        }
        Column(
            Modifier.size(72.dp).clip(CircleShape).background(CinetorRed),
            verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("$skip", style = TextStyle(fontFamily = OutfitFontFamily, fontWeight = FontWeight.Medium, fontSize = 27.sp, lineHeight = 28.sp), color = OnAccent)
            Text("sec", style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp, lineHeight = 13.sp), color = OnAccent)
        }
        IconButton(onClick = { pick(at + 1) }, enabled = at < SkipSteps.lastIndex, modifier = Modifier.size(52.dp)) {
            Icon(Icons.Rounded.Add, contentDescription = "Longer skip", tint = TextPrimary.copy(alpha = if (at < SkipSteps.lastIndex) 1f else 0.3f), modifier = Modifier.size(28.dp))
        }
    }
    Rows(listOf(
        { SwitchRow("Hold for 2× speed", AppSettings.holdFor2x) { AppSettings.setHold2x(context, it) } },
        { SwitchRow("Mini player and PiP", AppSettings.pipEnabled) { AppSettings.setPip(context, it) } },
        { SwitchRow("Quick access notification", QuickAccessNotification.enabled, "Top 10 and Search buttons, no sound") { QuickAccessNotification.setEnabled(context, it) } }
    ))
}

@Composable
private fun SubtitlePage(pics: List<String>) {
    val context = LocalContext.current
    FilmCard(pics) {
        // The same share of the picture as in the player.
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val up = maxHeight * AppSettings.subtitleBottomFraction(fullscreen = true)
            val box = AppSettings.subtitleBackground
            Text(
                "This is how subtitles look",
                color = Color.White,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = (13 * listOf(0.8f, 1f, 1.3f, 1.6f)[AppSettings.subtitleSize.coerceIn(0, 3)]).sp,
                    lineHeight = 24.sp,
                    shadow = if (box) null else Shadow(Color.Black, blurRadius = 5f)
                ),
                maxLines = 1,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = up)
                    .background(if (box) Color(0x99000000) else Color.Transparent, RoundedCornerShape(3.dp))
                    .padding(horizontal = 8.dp)
                    .testTag("sub_preview")
            )
        }
    }
    PageTitle(SetPage.SUBTITLES.title, "See how they look before you play")
    SectionLabel("Size")
    StepSlider(SubtitleSizes, AppSettings.subtitleSize, "Subtitle size", "size") { AppSettings.setSubtitleSize(context, it) }
    SectionLabel("Position")
    StepSlider(AppSettings.subtitlePositionLabels, AppSettings.subtitlePosition, "Subtitle position", "pos") { AppSettings.setSubtitlePosition(context, it) }
    Spacer(Modifier.height(6.dp))
    SwitchRow("Dark background", AppSettings.subtitleBackground) { AppSettings.setSubtitleBackground(context, it) }
}

@OptIn(ExperimentalCoilApi::class)
@Composable
private fun PrivacyPage(onLockNow: (Boolean) -> Unit, onClearHistory: () -> Unit) {
    val context = LocalContext.current
    var pinFlow by remember { mutableStateOf<String?>(null) }
    var askHistory by remember { mutableStateOf(false) }
    var askImages by remember { mutableStateOf(false) }
    var tick by remember { mutableIntStateOf(0) }
    val cache = remember(tick) {
        Formatter.formatShortFileSize(context, runCatching { context.imageLoader.diskCache?.size ?: 0L }.getOrDefault(0L))
    }
    PageTitle(SetPage.PRIVACY.title, if (AdultLock.hasPin) "PIN is on" else "No PIN yet. Open 18+ on the Me page to make one")
    Rows(buildList {
        // 18+ titles only appear inside the PIN-locked 18+ Zone (Me page), never elsewhere.
        if (AdultLock.hasPin) {
            add { LinkRow("Change 18+ PIN", "") { pinFlow = "change_verify" } }
            add { LinkRow("Remove 18+ PIN", "") { pinFlow = "remove_verify" } }
        }
        add { LinkRow("Clear watch history", "") { askHistory = true } }
        add { LinkRow("Clear image cache", cache) { askImages = true } }
    })
    when (pinFlow) {
        "change_verify" -> AdultPinDialog(
            mode = PinMode.VERIFY, title = "Current PIN",
            onSuccess = { pinFlow = "change_new" }, onDismiss = { pinFlow = null }
        )
        "change_new" -> AdultPinDialog(
            mode = PinMode.CREATE, title = "New PIN",
            onSuccess = { pinFlow = null; Toast.makeText(context, "PIN changed", Toast.LENGTH_SHORT).show() },
            onDismiss = { pinFlow = null }
        )
        "remove_verify" -> AdultPinDialog(
            mode = PinMode.VERIFY, title = "Remove PIN",
            onSuccess = {
                pinFlow = null
                AdultLock.removePin(context)
                onLockNow(true)
                Toast.makeText(context, "PIN removed", Toast.LENGTH_SHORT).show()
            },
            onDismiss = { pinFlow = null }
        )
    }
    if (askHistory) ConfirmDialog(
        title = "Clear watch history?",
        body = "Continue Watching and saved positions will be removed.",
        confirm = "Clear",
        onConfirm = { onClearHistory(); askHistory = false },
        onDismiss = { askHistory = false }
    )
    if (askImages) ConfirmDialog(
        title = "Clear image cache?",
        body = "Saved posters and pictures ($cache) will be removed. They load again when you open a page.",
        confirm = "Clear",
        onConfirm = {
            runCatching {
                context.imageLoader.memoryCache?.clear()
                context.imageLoader.diskCache?.clear()
            }
            tick++
            askImages = false
            Toast.makeText(context, "Image cache cleared", Toast.LENGTH_SHORT).show()
        },
        onDismiss = { askImages = false }
    )
}

// ---------------------------------------------------------------------------
// Pieces
// ---------------------------------------------------------------------------

/** The first picture that loads; the theme's own colours when there is none (offline). */
@Composable
private fun FilmPicture(pics: List<String>, modifier: Modifier) {
    val p = ThemeState.current
    var at by rememberSaveable { mutableIntStateOf(0) }
    Box(modifier.background(Brush.linearGradient(listOf(lerp(p.accent, Color.Black, 0.15f), p.accentDark, lerp(p.accentDark, Color.Black, 0.6f))))) {
        pics.getOrNull(at)?.let { url ->
            AsyncImage(
                model = url, contentDescription = null, contentScale = ContentScale.Crop,
                // Tall posters: the faces are in the upper part, the title at the bottom.
                alignment = BiasAlignment(0f, -0.5f),
                onError = { if (at < pics.lastIndex && at < 5) at++ },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
private fun FilmCard(pics: List<String>, over: @Composable () -> Unit = {}) {
    val shape = RoundedCornerShape(16.dp)
    Box(
        Modifier
            .silk(SilkWay.HERO)
            .padding(horizontal = 24.dp)
            .fillMaxWidth()
            .shadow(14.dp, shape)
            .clip(shape)
            .aspectRatio(16f / 9.9f)
            .testTag("film_card")
    ) {
        FilmPicture(pics, Modifier.fillMaxSize())
        over()
    }
}

@Composable
private fun PageTitle(title: String, sub: String, end: @Composable () -> Unit = {}) {
    Row(
        Modifier.silk().fillMaxWidth().padding(start = 24.dp, end = 14.dp, top = 16.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = TextStyle(fontFamily = OutfitFontFamily, fontWeight = FontWeight.Medium, fontSize = 26.sp, lineHeight = 32.sp), color = TextPrimary)
            Text(sub, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.5.sp), color = TextSecondary)
        }
        end()
    }
}

@Composable
private fun SectionLabel(text: String) = Text(
    text, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.5.sp), color = TextSecondary,
    modifier = Modifier.silk().padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 2.dp)
)

@Composable
private fun Rows(rows: List<@Composable () -> Unit>) = Column {
    rows.forEachIndexed { i, row ->
        Column(Modifier.silk()) {
            if (i > 0) HorizontalDivider(color = TextPrimary.copy(alpha = 0.1f), modifier = Modifier.padding(horizontal = 24.dp))
            row()
        }
    }
}

@Composable
private fun RowBody(title: String, modifier: Modifier, sub: String = "", color: Color = TextPrimary, end: @Composable () -> Unit) = Row(
    modifier.fillMaxWidth().heightIn(min = 50.dp).padding(horizontal = 24.dp, vertical = 7.dp),
    verticalAlignment = Alignment.CenterVertically
) {
    Column(Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.5.sp, fontWeight = FontWeight.Normal), color = color)
        if (sub.isNotEmpty()) Text(sub, style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp), color = TextSecondary)
    }
    Spacer(Modifier.width(12.dp))
    end()
}

@Composable
private fun ValueText(value: String) =
    Text(value, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp), color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)

@Composable
private fun LinkRow(title: String, value: String, accent: Boolean = false, onClick: () -> Unit) =
    RowBody(title, Modifier.clickable(onClick = onClick), color = if (accent) lerp(CinetorRed, TextPrimary, 0.25f) else TextPrimary) {
        if (value.isNotEmpty()) ValueText(value)
        if (!accent) {
            Spacer(Modifier.width(4.dp))
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = TextMuted, modifier = Modifier.size(20.dp))
        }
    }

/** Opens only by its value and arrow on the right; the name and the empty part do nothing. */
@Composable
private fun OpenRow(title: String, value: String, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().height(IntrinsicSize.Min).heightIn(min = 50.dp),
    verticalAlignment = Alignment.CenterVertically
) {
    Text(title, style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.5.sp, fontWeight = FontWeight.Normal), color = TextPrimary,
        modifier = Modifier.weight(1f).padding(start = 24.dp, top = 7.dp, bottom = 7.dp))
    Row(
        Modifier.fillMaxHeight().heightIn(min = 50.dp).clip(RoundedCornerShape(topStart = 14.dp, bottomStart = 14.dp))
            .clickable(onClickLabel = title, role = Role.Button, onClick = onClick)
            .padding(start = 12.dp, end = 24.dp).testTag("open_$title"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (value.isNotEmpty()) ValueText(value)
        Spacer(Modifier.width(4.dp))
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = title, tint = TextMuted, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun ValueRow(title: String, value: String) = RowBody(title, Modifier) { ValueText(value) }

@Composable
private fun SwitchRow(title: String, on: Boolean, sub: String = "", onChange: (Boolean) -> Unit) =
    RowBody(title, Modifier.toggleable(value = on, role = Role.Switch, onValueChange = onChange), sub) {
        Switch(checked = on, onCheckedChange = null, colors = cinedorSwitchColors())
    }

@Composable
private fun PickRow(title: String, on: Boolean, onClick: () -> Unit) =
    RowBody(title, Modifier.selectable(selected = on, role = Role.RadioButton, onClick = onClick)) {
        Icon(Icons.Rounded.Check, contentDescription = null, tint = if (on) CinetorRed else Color.Transparent, modifier = Modifier.size(22.dp))
    }

/** A thin line with a round knob that rests on fixed steps: tap a step or drag. */
@Composable
private fun StepSlider(labels: List<String>, at: Int, what: String, tag: String, onPick: (Int) -> Unit) {
    val now = at.coerceIn(labels.indices)
    val pos by animateFloatAsState(now.toFloat() / labels.lastIndex, label = "knob")
    val pick = androidx.compose.runtime.rememberUpdatedState(onPick)
    val inset: Dp = 10.dp
    BoxWithConstraints(Modifier.silk().fillMaxWidth().padding(horizontal = 14.dp)) {
        val line = maxWidth - inset * 2
        Column(
            Modifier
                .fillMaxWidth()
                .testTag("slider_$tag")
                .pointerInput(labels.size) {
                    fun step(x: Float): Int {
                        val f = (x - inset.toPx()) / (size.width - inset.toPx() * 2)
                        return Math.round(f.coerceIn(0f, 1f) * labels.lastIndex)
                    }
                    detectTapGestures { pick.value(step(it.x)) }
                }
                .pointerInput(labels.size) {
                    fun step(x: Float): Int {
                        val f = (x - inset.toPx()) / (size.width - inset.toPx() * 2)
                        return Math.round(f.coerceIn(0f, 1f) * labels.lastIndex)
                    }
                    // Only sideways movement is ours, so the page still scrolls from here.
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val start = awaitHorizontalTouchSlopOrCancellation(down.id) { c, _ -> c.consume() } ?: return@awaitEachGesture
                        pick.value(step(start.position.x))
                        horizontalDrag(start.id) { c -> pick.value(step(c.position.x)); c.consume() }
                    }
                }
        ) {
            Box(Modifier.fillMaxWidth().height(30.dp), contentAlignment = Alignment.CenterStart) {
                Box(Modifier.padding(horizontal = inset).fillMaxWidth().height(3.dp).clip(CircleShape).background(TextPrimary.copy(alpha = 0.22f)))
                Box(Modifier.padding(start = inset).width(line * pos).height(3.dp).clip(CircleShape).background(TextPrimary))
                Box(Modifier.offset(x = inset + line * pos - 8.dp).size(16.dp).clip(CircleShape).background(TextPrimary))
            }
            Box(Modifier.fillMaxWidth().height(34.dp)) {
                labels.forEachIndexed { i, l ->
                    val on = i == now
                    Box(
                        Modifier
                            // The outer words stay inside the page's margins.
                            .offset(x = inset + when (i) { 0 -> 0.dp; labels.lastIndex -> line - 68.dp; else -> line * (i.toFloat() / labels.lastIndex) - 34.dp })
                            .width(68.dp)
                            .fillMaxHeight()
                            .semantics { contentDescription = "$what $l" }
                            .selectable(selected = on, role = Role.RadioButton) { pick.value(i) }
                            .testTag("${tag}_$i"),
                        contentAlignment = when (i) {
                            0 -> BiasAlignment(-1f, -0.6f)
                            labels.lastIndex -> BiasAlignment(1f, -0.6f)
                            else -> BiasAlignment(0f, -0.6f)
                        }
                    ) {
                        Text(
                            l, maxLines = 1,
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.5.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal),
                            color = if (on) TextPrimary else TextSecondary
                        )
                    }
                }
            }
        }
    }
}
