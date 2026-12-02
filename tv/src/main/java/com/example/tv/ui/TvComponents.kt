package com.example.tv.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
 * Anything selectable with the remote: grows a little and gets a white outline when focused.
 * OK/Enter on the remote triggers [onClick].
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
    val scale by animateFloatAsState(if (focused) focusedScale else 1f, label = "focusScale")
    Box(
        modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocus()
            }
            .clip(shape)
            .then(if (focused) Modifier.border(3.dp, TvColors.Focus, shape) else Modifier)
            .clickable(onClick = onClick)
    ) { content(focused) }
}

@Composable
fun PosterCard(
    item: MediaItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    width: Dp = 130.dp,
    focusRequester: FocusRequester? = null,
    progress: Float? = null,
    onFocus: () -> Unit = {}
) {
    Column(modifier.width(width)) {
        TvFocusBox(onClick = onClick, focusRequester = focusRequester, onFocus = onFocus) {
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
            item.title,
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
    Column(Modifier.padding(bottom = 18.dp)) {
        Text(
            title,
            color = TvColors.Text,
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 48.dp, bottom = 10.dp)
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 48.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            itemsIndexed(items, key = { i, it -> "${it.source}:${it.id}:$i" }) { i, item ->
                PosterCard(
                    item = item,
                    onClick = { onClick(item) },
                    focusRequester = if (i == 0) firstFocusRequester else null,
                    progress = progressOf?.invoke(item),
                    onFocus = { onFocus(item) }
                )
            }
        }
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
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(message, color = TvColors.TextDim, fontSize = 16.sp)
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
