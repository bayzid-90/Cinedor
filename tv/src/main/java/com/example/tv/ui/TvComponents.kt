package com.example.tv.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.layout.onSizeChanged
import kotlinx.coroutines.launch
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.unit.TextUnit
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.model.MediaItem

/** The colours of the theme that is on ([TvLook]). */
object TvColors {
    val Background get() = TvLook.theme.background
    val Surface get() = TvLook.theme.surface
    val Card get() = TvLook.theme.card
    val Accent get() = TvLook.theme.accent
    /** The accent a little lighter, for small marks and words on the dark. */
    val Bright get() = TvLook.theme.bright
    val Text get() = TvLook.theme.text
    val TextDim get() = TvLook.theme.textDim
}

/**
 * Sizes for the screen the app is on: a phone-sized window, a tablet, a TV (about 960 dp wide)
 * or a big PC/laptop window. Everything that has a size reads it from here.
 */
data class TvDims(
    /** The room the menu takes at the left, and the menu itself. */
    val railWidth: Dp,
    val rail: Dp,
    val edge: Dp,
    val poster: Dp,
    val gridPoster: Dp,
    val channel: Dp,
    val hero: Dp,
    val heroTitle: TextUnit,
    val pageTitle: TextUnit,
    val detailTitle: TextUnit,
    val infoFraction: Float,
    val compact: Boolean
)

fun tvDimsFor(width: Dp, height: Dp): TvDims {
    val d = when {
        width < 600.dp -> TvDims(74.dp, 58.dp, 22.dp, 100.dp, 92.dp, 130.dp, 170.dp, 23.sp, 24.sp, 27.sp, 1f, true)
        width < 840.dp -> TvDims(92.dp, 70.dp, 30.dp, 108.dp, 108.dp, 145.dp, 190.dp, 29.sp, 27.sp, 34.sp, 0.85f, false)
        width < 1300.dp -> TvDims(104.dp, 78.dp, 38.dp, 116.dp, 110.dp, 165.dp, 196.dp, 35.sp, 30.sp, 44.sp, 0.6f, false)
        else -> TvDims(120.dp, 90.dp, 52.dp, 150.dp, 150.dp, 210.dp, 280.dp, 44.sp, 36.sp, 54.sp, 0.55f, false)
    }
    // A short window (a phone or laptop on its side) keeps the picture from taking the whole height.
    return d.copy(hero = minOf(d.hero, height * 0.42f))
}

val LocalTvDims = staticCompositionLocalOf { tvDimsFor(960.dp, 540.dp) }

/**
 * Which poster had focus, so Back from a title's page lands on the same poster (the lists keep
 * their scroll, and focus returns to that card) instead of jumping to the first row.
 */
object TvFocusMemory {
    var key: String? = null
    var restore by mutableStateOf(false)
}

/** Focuses [first] unless a poster is about to get its focus back after Back. */
suspend fun focusFirstUnlessRestoring(first: FocusRequester) {
    if (TvFocusMemory.restore && TvFocusMemory.key != null) {
        kotlinx.coroutines.delay(400)
        if (!TvFocusMemory.restore) return
        TvFocusMemory.restore = false
    }
    first.focusSoon()
}

/**
 * Moving with the remote scrolls so the focused card stays a full margin inside the screen
 * (it grows a little when focused, so it would otherwise be cut at the edge).
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun TvScrollMargins(content: @Composable () -> Unit) {
    val marginPx = with(androidx.compose.ui.platform.LocalDensity.current) { (LocalTvDims.current.edge + 12.dp).toPx() }
    val spec = remember(marginPx) {
        object : androidx.compose.foundation.gestures.BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
                val margin = minOf(marginPx, ((containerSize - size) / 2f).coerceAtLeast(0f))
                val before = offset - margin
                val after = offset + size + margin - containerSize
                return when {
                    before < 0f -> before
                    after > 0f -> after
                    else -> 0f
                }
            }
        }
    }
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides spec, content = content)
}

/** True while the app is used with a remote or keyboard (not touch or mouse): focus outlines show only then. */
@Composable
fun usingKeys(): Boolean = LocalInputModeManager.current.inputMode == InputMode.Keyboard

@Composable
fun CinedorTvTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = TvColors.Accent,
            onPrimary = Color.White,
            background = TvColors.Background,
            surface = TvColors.Surface,
            onBackground = TvColors.Text,
            onSurface = TvColors.Text
        ),
        typography = androidx.compose.material3.Typography().let { t ->
            t.copy(bodyLarge = t.bodyLarge.copy(fontFamily = Jakarta, fontWeight = FontWeight.Medium, letterSpacing = 0.sp))
        },
        content = content
    )
}

/**
 * Anything selectable: with a remote or keyboard it grows a little and gets a white line around it when
 * focused (OK/Enter clicks); with a mouse it lights up under the pointer; with touch it is tapped.
 */
@Composable
fun TvFocusBox(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = RoundedCornerShape(14.dp),
    focusedScale: Float = 1.07f,
    focusRequester: FocusRequester? = null,
    onFocus: () -> Unit = {},
    content: @Composable (focused: Boolean) -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val keys = usingKeys()
    val lit = (focused && keys) || hovered
    val scale by animateFloatAsState(if (lit) focusedScale else 1f, label = "focusScale")
    Box(
        modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocus()
            }
            .focusRing(lit, shape)
            .clip(shape)
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = androidx.compose.foundation.LocalIndication.current, onClick = onClick)
    ) { content(lit) }
}

@Composable
fun PosterCard(
    item: MediaItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    width: Dp = Dp.Unspecified,
    focusRequester: FocusRequester? = null,
    progress: Float? = null,
    memoryKey: String? = null,
    onFocus: () -> Unit = {}
) {
    val w = if (width == Dp.Unspecified) LocalTvDims.current.poster else width
    val fr = focusRequester ?: remember { FocusRequester() }
    if (memoryKey != null && TvFocusMemory.restore && memoryKey == TvFocusMemory.key) {
        androidx.compose.runtime.LaunchedEffect(Unit) { fr.focusSoon(); TvFocusMemory.restore = false }
    }
    Column(modifier.width(w)) {
        var lit by remember { mutableStateOf(false) }
        TvFocusBox(onClick = onClick, focusRequester = fr, onFocus = { if (memoryKey != null) TvFocusMemory.key = memoryKey; onFocus() }) { on ->
            androidx.compose.runtime.SideEffect { lit = on }
            Box(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(2f / 3f)
                    .background(TvColors.Card)
            ) {
                AsyncImage(
                    model = item.posterUrl.ifBlank { item.backdropUrl },
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                GlassEdge(RoundedCornerShape(14.dp))
                if (item.rating.isNotBlank()) PosterMark(item.rating, star = true, Modifier.align(Alignment.TopStart))
                else if (item.qualityBadge.isNotBlank()) PosterMark(item.qualityBadge, star = false, Modifier.align(Alignment.TopStart))
                if (progress != null) ProgressLine(progress, Modifier.align(Alignment.BottomStart))
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            com.example.data.remote.TitleVersions.displayTitle(item.title),
            color = if (lit) Color.White else TvColors.TextDim,
            fontSize = 12.5.sp,
            lineHeight = 17.sp,
            fontWeight = if (lit) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** A thin bright edge and a soft shine: the poster looks like it lies under glass. */
@Composable
internal fun GlassEdge(shape: RoundedCornerShape) {
    Box(
        Modifier.fillMaxSize()
            .background(Brush.linearGradient(0f to Color.White.copy(alpha = 0.18f), 0.32f to Color.Transparent))
            .border(1.dp, Brush.linearGradient(listOf(Color.White.copy(alpha = 0.42f), Color.White.copy(alpha = 0.06f), Color.White.copy(alpha = 0.2f))), shape)
    )
}

@Composable
private fun PosterMark(text: String, star: Boolean, modifier: Modifier) {
    Row(
        modifier.padding(7.dp).background(Color(0x99100A0C), RoundedCornerShape(50))
            .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(50)).padding(horizontal = 7.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        if (star) StarIcon(10.dp)
        Text(text, color = Color.White, fontSize = 10.5.sp, lineHeight = 14.sp, maxLines = 1)
    }
}

@Composable
internal fun ProgressLine(progress: Float, modifier: Modifier) {
    Box(modifier.padding(horizontal = 10.dp, vertical = 9.dp).fillMaxWidth().height(4.dp).background(Color.White.copy(alpha = 0.35f), RoundedCornerShape(50))) {
        Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).height(4.dp).background(TvColors.Bright, RoundedCornerShape(50)))
    }
}

/** A wide card (an episode, or something half watched): picture, how far it was watched, name and a small line. */
@Composable
fun WideCard(
    picture: String,
    title: String,
    line: String,
    width: Dp,
    onClick: () -> Unit,
    progress: Float? = null,
    focusRequester: FocusRequester? = null,
    memoryKey: String? = null,
    onFocus: () -> Unit = {}
) {
    val fr = focusRequester ?: remember { FocusRequester() }
    if (memoryKey != null && TvFocusMemory.restore && memoryKey == TvFocusMemory.key) {
        androidx.compose.runtime.LaunchedEffect(Unit) { fr.focusSoon(); TvFocusMemory.restore = false }
    }
    var lit by remember { mutableStateOf(false) }
    Column(Modifier.width(width)) {
        TvFocusBox(onClick = onClick, focusRequester = fr, onFocus = { if (memoryKey != null) TvFocusMemory.key = memoryKey; onFocus() }) { on ->
            androidx.compose.runtime.SideEffect { lit = on }
            Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(TvColors.Card)) {
                AsyncImage(
                    model = picture, contentDescription = title, contentScale = ContentScale.Crop,
                    // A tall poster shows its upper part, where the faces are.
                    alignment = androidx.compose.ui.BiasAlignment(0f, -0.5f), modifier = Modifier.fillMaxSize()
                )
                GlassEdge(RoundedCornerShape(14.dp))
                if (on) Box(Modifier.align(Alignment.Center).size(38.dp).redGlass(androidx.compose.foundation.shape.CircleShape), contentAlignment = Alignment.Center) {
                    Icon(TvIcons.Play, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                }
                if (progress != null) ProgressLine(progress, Modifier.align(Alignment.BottomStart))
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(title, color = TvColors.Text, fontSize = 12.5.sp, lineHeight = 17.sp, fontWeight = if (lit) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (line.isNotBlank()) Text(line, color = TvColors.TextDim, fontSize = 11.5.sp, lineHeight = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A titled horizontal shelf of posters. */
@Composable
fun MediaRow(
    title: String,
    items: List<MediaItem>,
    onClick: (MediaItem) -> Unit,
    onFocus: (MediaItem) -> Unit = {},
    firstFocusRequester: FocusRequester? = null,
    progressOf: ((MediaItem) -> Float?)? = null
) {
    if (items.isEmpty()) return
    val dims = LocalTvDims.current
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val hover = remember { MutableInteractionSource() }
    val rowHovered by hover.collectIsHoveredAsState()
    var rowWidth by remember { mutableStateOf(0) }
    Column(Modifier.padding(bottom = 8.dp)) {
        Text(
            title,
            color = TvColors.Text,
            fontFamily = Outfit,
            fontSize = if (dims.compact) 16.sp else 19.sp,
            modifier = Modifier.padding(start = dims.edge)
        )
        Box(Modifier.hoverable(hover).onSizeChanged { rowWidth = it.width }) {
            LazyRow(
                state = listState,
                contentPadding = PaddingValues(horizontal = dims.edge, vertical = 13.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                itemsIndexed(items, key = { i, it -> "${it.source}:${it.id}:$i" }) { i, item ->
                    PosterCard(
                        item = item,
                        onClick = { onClick(item) },
                        focusRequester = if (i == 0) firstFocusRequester else null,
                        progress = progressOf?.invoke(item),
                        memoryKey = "$title|${item.source}:${item.id}",
                        onFocus = { onFocus(item) }
                    )
                }
            }
            // Mouse: a vertical wheel can't move a sideways row, so arrows appear while the pointer is over it.
            if (rowHovered) {
                val step = rowWidth * 0.75f
                if (listState.canScrollBackward) RowArrow(true, Modifier.align(Alignment.CenterStart)) {
                    scope.launch { listState.animateScrollBy(-step) }
                }
                if (listState.canScrollForward) RowArrow(false, Modifier.align(Alignment.CenterEnd)) {
                    scope.launch { listState.animateScrollBy(step) }
                }
            }
        }
    }
}

@Composable
private fun RowArrow(back: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val hover = remember { MutableInteractionSource() }
    val lit by hover.collectIsHoveredAsState()
    Box(
        modifier
            .padding(horizontal = 6.dp)
            .size(44.dp)
            .clip(androidx.compose.foundation.shape.CircleShape)
            .background(if (lit) Color.White else Color.Black.copy(alpha = 0.7f))
            .focusProperties { canFocus = false }
            .hoverable(hover)
            .clickable(interactionSource = hover, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            if (back) androidx.compose.material.icons.Icons.AutoMirrored.Rounded.KeyboardArrowLeft
            else androidx.compose.material.icons.Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = if (back) "Back" else "More",
            tint = if (lit) Color.Black else Color.White,
            modifier = Modifier.size(30.dp)
        )
    }
}

/** A glass button: red ([primary]) or clear. Without a [text] it is round, and [label] says what it does. */
@Composable
fun TvButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    primary: Boolean = true,
    focusRequester: FocusRequester? = null,
    small: Boolean = false,
    label: String? = null,
    onFocus: () -> Unit = {}
) {
    val shape = RoundedCornerShape(50)
    val h = if (small) 36.dp else 42.dp
    TvFocusBox(
        onClick = onClick,
        modifier = modifier.then(if (primary && !small) Modifier.redGlow() else Modifier),
        shape = shape,
        focusedScale = 1.05f,
        focusRequester = focusRequester,
        onFocus = onFocus
    ) {
        Row(
            Modifier.height(h).then(if (text.isEmpty()) Modifier.width(h) else Modifier)
                .then(if (primary) Modifier.redGlass(shape) else Modifier.glass(shape))
                .padding(horizontal = if (text.isEmpty()) 0.dp else if (small) 16.dp else 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp, Alignment.CenterHorizontally)
        ) {
            if (icon != null) Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(18.dp))
            if (text.isNotEmpty()) Text(text, color = Color.White, fontSize = if (small) 13.5.sp else 14.5.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}

@Composable
fun CenterLoading() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = TvColors.Accent)
    }
}

@Composable
fun CenterMessage(message: String, actionText: String? = null, onAction: () -> Unit = {}) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
            Text(message, color = TvColors.TextDim, fontSize = 16.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            if (actionText != null) {
                Spacer(Modifier.height(16.dp))
                TvButton(actionText, onAction)
            }
        }
    }
}

/** Asks for focus once the target is on screen; ignores the error if it isn't attached yet. */
fun FocusRequester.tryFocus() {
    runCatching { requestFocus() }
}

/** Like [tryFocus] but retries for a moment, for targets that are still being laid out. */
suspend fun FocusRequester.focusSoon() {
    repeat(6) {
        if (runCatching { requestFocus() }.isSuccess) return
        kotlinx.coroutines.delay(60)
    }
}
