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

object TvColors {
    val Background = Color(0xFF0E0C0D)
    val Surface = Color(0xFF171415)
    val Card = Color(0xFF221D1E)
    val Accent = Color(0xFFE50914)
    val AccentDark = Color(0xFFB00610)
    val Text = Color(0xFFF5F2F2)
    val TextDim = Color(0xFFB7AEAF)
    val Focus = Color.White
}

/**
 * Sizes for the screen the app is on: a phone-sized window, a tablet, a TV (about 960 dp wide)
 * or a big PC/laptop window. Everything that has a size reads it from here.
 */
data class TvDims(
    val railWidth: Dp,
    val railItem: Dp,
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
        width < 600.dp -> TvDims(66.dp, 56.dp, 16.dp, 104.dp, 108.dp, 140.dp, 180.dp, 22.sp, 24.sp, 26.sp, 1f, true)
        width < 840.dp -> TvDims(80.dp, 68.dp, 24.dp, 118.dp, 128.dp, 150.dp, 210.dp, 28.sp, 26.sp, 32.sp, 0.85f, false)
        width < 1300.dp -> TvDims(96.dp, 80.dp, 48.dp, 130.dp, 150.dp, 170.dp, 250.dp, 34.sp, 30.sp, 38.sp, 0.6f, false)
        else -> TvDims(112.dp, 92.dp, 64.dp, 160.dp, 180.dp, 210.dp, 340.dp, 40.sp, 34.sp, 44.sp, 0.55f, false)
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
        content = content
    )
}

/**
 * Anything selectable: with a remote or keyboard it grows a little and gets a white outline when
 * focused (OK/Enter clicks); with a mouse it lights up under the pointer; with touch it is tapped.
 */
@Composable
fun TvFocusBox(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = RoundedCornerShape(10.dp),
    focusedScale: Float = 1.08f,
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
            .clip(shape)
            .then(if (lit) Modifier.border(3.dp, TvColors.Focus, shape) else Modifier)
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
        TvFocusBox(onClick = onClick, focusRequester = fr, onFocus = { if (memoryKey != null) TvFocusMemory.key = memoryKey; onFocus() }) {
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
                if (item.qualityBadge.isNotBlank()) {
                    Text(
                        item.qualityBadge,
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(6.dp)
                            .background(TvColors.Accent, RoundedCornerShape(4.dp))
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                    )
                }
                if (progress != null) {
                    Box(
                        Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .height(4.dp)
                            .background(Color.Black.copy(alpha = 0.6f))
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth(progress.coerceIn(0f, 1f))
                                .height(4.dp)
                                .background(TvColors.Accent)
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            com.example.data.remote.TitleVersions.displayTitle(item.title),
            color = TvColors.Text,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        val sub = listOf(item.year, item.rating.takeIf { it.isNotBlank() }?.let { "★ $it" }.orEmpty())
            .filter { it.isNotBlank() }.joinToString(" · ")
        if (sub.isNotBlank()) Text(sub, color = TvColors.TextDim, fontSize = 11.sp, maxLines = 1)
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
    Column(Modifier.padding(bottom = 18.dp)) {
        Text(
            title,
            color = TvColors.Text,
            fontSize = if (dims.compact) 16.sp else 18.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = dims.edge, bottom = 10.dp)
        )
        Box(Modifier.hoverable(hover).onSizeChanged { rowWidth = it.width }) {
            LazyRow(
                state = listState,
                contentPadding = PaddingValues(horizontal = dims.edge, vertical = 8.dp),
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

@Composable
fun TvButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    primary: Boolean = true,
    focusRequester: FocusRequester? = null
) {
    TvFocusBox(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(50),
        focusedScale = 1.06f,
        focusRequester = focusRequester
    ) { focused ->
        Row(
            Modifier
                .background(
                    when {
                        focused -> Color.White
                        primary -> TvColors.Accent
                        else -> Color.White.copy(alpha = 0.12f)
                    }
                )
                .padding(horizontal = 22.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val fg = if (focused) Color.Black else Color.White
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(text, color = fg, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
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

val BottomScrim = Brush.verticalGradient(listOf(Color.Transparent, TvColors.Background))
val LeftScrim = Brush.horizontalGradient(listOf(TvColors.Background, TvColors.Background.copy(alpha = 0.6f), Color.Transparent))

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
