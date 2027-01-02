package com.example.ui.components

import androidx.compose.material.icons.rounded.Close
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.material.icons.rounded.Movie
import kotlinx.coroutines.launch
import androidx.compose.ui.graphics.lerp
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import com.example.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.WatchHistoryItem
import com.example.data.model.MediaItem
import com.example.data.model.isSeriesLike
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.Schedule
import com.example.data.model.SportsMatch
import com.example.ui.theme.ShimmerBase
import com.example.ui.theme.RankOutline
import com.example.ui.theme.ChipBorder
import com.example.ui.theme.AccentBright
import com.example.ui.theme.CinemaGold
import com.example.ui.theme.CinetorBlush
import com.example.ui.theme.CinetorRed
import com.example.ui.theme.CinetorRedDark
import com.example.ui.theme.CinetorRedSoft
import com.example.ui.theme.CrimsonPrimary
import com.example.ui.theme.MediaCardDark
import com.example.ui.theme.MediaCardDarkEnd
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianSurfaceVariant
import com.example.ui.theme.OnAccent
import com.example.ui.theme.OnMediaText
import com.example.ui.theme.OnMediaTextSecondary
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlin.math.absoluteValue
import kotlinx.coroutines.delay

/** Red gradient used by every primary "Play" style button. */
private val RedButtonBrush: Brush get() = Brush.verticalGradient(listOf(AccentBright, CinetorRedDark))

/** The title's rating; when it came without one, it is looked up by name (once) and shown when found. */
@Composable
fun rememberRating(item: MediaItem): String {
    com.example.data.remote.TitleEdits.rating(item.title).let { if (it.isNotBlank()) return it }
    if (item.rating.isNotBlank()) return item.rating
    val state = androidx.compose.runtime.produceState(
        initialValue = com.example.data.remote.RatingLookup.cached(item).orEmpty(),
        item.id, item.title
    ) {
        if (value.isBlank()) value = com.example.data.remote.RatingLookup.ratingFor(item)
    }
    return state.value
}

/** Small dark translucent pill with a red star + rating (e.g. "★ 7.9"). */
@Composable
fun RatingBadge(rating: String, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(
                Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.30f), Color.Black.copy(alpha = 0.45f)))
            )
            .border(0.8.dp, Color.White.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Rounded.Star,
            contentDescription = null,
            tint = CinetorRed,
            modifier = Modifier.size(11.dp)
        )
        Spacer(modifier = Modifier.width(3.dp))
        Text(
            text = rating,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, fontSize = 11.sp),
            color = OnMediaText,
            maxLines = 1
        )
    }
}

/**
 * Liquid-glass finish drawn over a poster: a soft diagonal light reflection, a glossy top edge
 * and a thin bright rim, like the poster sits behind curved glass.
 */
@Composable
internal fun androidx.compose.foundation.layout.BoxScope.GlassSheen(cornerRadius: androidx.compose.ui.unit.Dp = 16.dp) {
    val shape = RoundedCornerShape(cornerRadius)
    Box(
        modifier = Modifier
            .matchParentSize()
            .background(
                Brush.linearGradient(
                    0f to Color.White.copy(alpha = 0.26f),
                    0.28f to Color.White.copy(alpha = 0.06f),
                    0.29f to Color.Transparent,
                    0.78f to Color.Transparent,
                    1f to Color.Black.copy(alpha = 0.28f)
                )
            )
            .border(
                width = 1.2.dp,
                brush = Brush.linearGradient(
                    listOf(
                        Color.White.copy(alpha = 0.75f),
                        Color.White.copy(alpha = 0.12f),
                        Color.White.copy(alpha = 0.05f),
                        Color.White.copy(alpha = 0.45f)
                    )
                ),
                shape = shape
            )
    )
}

/** Translucent outlined chip drawn on top of artwork ("Action", "2022"...). */
@Composable
private fun GlassMetaChip(text: String, modifier: Modifier = Modifier, solid: Boolean = false) {
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(if (solid) Color.White.copy(alpha = 0.95f) else Color.White.copy(alpha = 0.14f))
            .border(1.dp, Color.White.copy(alpha = if (solid) 0f else 0.35f), CircleShape)
            .padding(horizontal = 9.dp, vertical = 3.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = if (solid) FontWeight.Bold else FontWeight.Medium,
                fontSize = 11.sp
            ),
            color = if (solid) Color(0xFF16090C) else OnMediaText,
            maxLines = 1
        )
    }
}

/** Colours taken from posters, kept so each poster is read only once. */
internal object PosterColors {
    private val known = java.util.concurrent.ConcurrentHashMap<String, Int>()

    fun cached(url: String): Color? = known[url]?.let { Color(it) }

    /** The poster's main colour (the strongest common hue), or null when the picture can't be read. */
    suspend fun of(context: android.content.Context, url: String): Color? {
        if (url.isBlank()) return null
        known[url]?.let { return Color(it) }
        return kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                val thumb = posterThumbUrl(url, 360)
                val req = coil.request.ImageRequest.Builder(context)
                    .data(thumb)
                    .diskCacheKey(posterCacheKey(thumb, 360))
                    .allowHardware(false)
                    .size(48, 72)
                    .build()
                val result = coil.Coil.imageLoader(context).execute(req) as? coil.request.SuccessResult ?: return@runCatching null
                val bmp = (result.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap ?: return@runCatching null
                val small = android.graphics.Bitmap.createScaledBitmap(bmp, 24, 36, true)
                // 12 hue buckets, each pixel weighted by how colourful it is; dark and grey pixels count little.
                val weight = FloatArray(12); val r = FloatArray(12); val g = FloatArray(12); val b = FloatArray(12)
                val hsv = FloatArray(3)
                for (y in 0 until small.height) for (x in 0 until small.width) {
                    val p = small.getPixel(x, y)
                    android.graphics.Color.colorToHSV(p, hsv)
                    val w = hsv[1] * hsv[1] * (0.25f + hsv[2]) + 0.02f
                    val i = ((hsv[0] / 30f).toInt()).coerceIn(0, 11)
                    weight[i] += w
                    r[i] += android.graphics.Color.red(p) * w
                    g[i] += android.graphics.Color.green(p) * w
                    b[i] += android.graphics.Color.blue(p) * w
                }
                val best = weight.indices.maxByOrNull { weight[it] } ?: return@runCatching null
                val w = weight[best].coerceAtLeast(0.0001f)
                val c = android.graphics.Color.rgb((r[best] / w).toInt(), (g[best] / w).toInt(), (b[best] / w).toInt())
                android.graphics.Color.colorToHSV(c, hsv)
                hsv[1] = hsv[1].coerceIn(0.45f, 0.85f)
                hsv[2] = hsv[2].coerceIn(0.55f, 0.85f)
                android.graphics.Color.HSVToColor(hsv)
            }.getOrNull()?.also { known[url] = it }?.let { Color(it) }
        }
    }
}

private fun MediaItem.heroImage(): String = posterUrl.ifBlank { backdropUrl }

/**
 * Hero carousel:
 * - one big card per title, the next ones peeking at the sides; the poster drifts slowly and melts
 *   into its own colour at the bottom
 * - the genre tags, the title and the Watch now / My List buttons sit inside the card
 * - a progress bar fills while the slide waits, then the next one comes (stops while you swipe)
 * - [onTint] gets the current poster's colour so the screen behind can take it too
 * - [startAt] = the page and how far past it the carousel opens (what a page left mid-slide comes back to)
 */
@Composable
fun HeroBannerCarousel(
    banners: List<MediaItem>,
    watchlistIds: Set<String>,
    onPlayClick: (MediaItem) -> Unit,
    onToggleWatchlist: (MediaItem) -> Unit,
    modifier: Modifier = Modifier,
    onTint: (Color?) -> Unit = {},
    sponsored: List<com.example.data.remote.AdItem> = emptyList(),
    startAt: Pair<Int, Float> = 0 to 0f,
    /** The title whose slide has been looked at for two seconds. */
    onLookedAt: (MediaItem) -> Unit = {}
) {
    // Sponsored posters go in after the 2nd title, then after every 5 titles.
    val ads = sponsored.filter { it.id !in SponsoredClosed.ids }
    val slides: List<Any> = remember(banners, ads) {
        if (ads.isEmpty()) banners else buildList {
            var next = 0
            banners.forEachIndexed { i, m ->
                add(m)
                if ((i == 1 || (i > 1 && (i - 1) % 5 == 0)) && next < ads.size) add(ads[next++])
            }
            if (banners.size < 2) while (next < ads.size) add(ads[next++])
        }
    }
    if (slides.isEmpty()) return
    fun imageOf(x: Any?): String = when (x) {
        is MediaItem -> x.heroImage()
        is com.example.data.remote.AdItem -> x.image
        else -> ""
    }
    val context = androidx.compose.ui.platform.LocalContext.current
    val pagerState = rememberPagerState(startAt.first, startAt.second) { slides.size }
    LaunchedEffect(pagerState.settledPage, slides) {
        val m = slides.getOrNull(pagerState.settledPage) as? MediaItem ?: return@LaunchedEffect
        kotlinx.coroutines.delay(2_000L); onLookedAt(m)
    }
    val current = slides[pagerState.currentPage.coerceIn(0, slides.lastIndex)]

    // Colours of the current poster and its neighbours.
    val tints = remember { androidx.compose.runtime.mutableStateMapOf<String, Color>() }
    LaunchedEffect(pagerState.currentPage, slides) {
        val p = pagerState.currentPage
        listOf(p, p + 1, p - 1).mapNotNull { slides.getOrNull(it) }.forEach { m ->
            val url = imageOf(m)
            if (url.isNotBlank() && url !in tints) PosterColors.of(context, url)?.let { tints[url] = it }
        }
    }
    val rawTint = tints[imageOf(current)] ?: PosterColors.cached(imageOf(current))
    val tint by animateColorAsState(rawTint ?: CinetorBlush, animationSpec = tween(700), label = "hero_tint")
    LaunchedEffect(rawTint) { onTint(rawTint) }
    if (current !is MediaItem) androidx.compose.runtime.SideEffect { WinterSnow.clearCard() }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { onTint(null) } }

    // Auto slide with a visible timer; swiping stops it until the finger is lifted.
    val progress = remember { androidx.compose.animation.core.Animatable(0f) }
    val dragging by pagerState.interactionSource.collectIsDraggedAsState()
    // Not keyed on the number of slides: a list that changes while a slide moves never stops it halfway.
    val many by androidx.compose.runtime.rememberUpdatedState(slides.size)
    LaunchedEffect(pagerState.settledPage, dragging, slides.size > 1) {
        progress.snapTo(0f)
        while (!dragging && many > 1) {
            progress.animateTo(1f, tween(5000, easing = androidx.compose.animation.core.LinearEasing))
            val next = (pagerState.settledPage + 1) % many.coerceAtLeast(1)
            // On its own: a slide that gets stopped on its way doesn't stop the timer for good.
            launch { if (next == 0) pagerState.scrollToPage(0) else pagerState.animateScrollToPage(next, animationSpec = tween(550)) }.join()
            progress.snapTo(0f)
        }
    }
    // Whatever stopped a slide on its way (another page opened, the app left, a cancelled touch):
    // a carousel that stands still between two posters goes to the nearer one.
    LaunchedEffect(pagerState) {
        fun halfway() = !dragging && !pagerState.isScrollInProgress && pagerState.currentPageOffsetFraction.absoluteValue > 0.01f
        androidx.compose.runtime.snapshotFlow { halfway() }.collect {
            while (halfway()) {
                kotlinx.coroutines.delay(80)
                if (halfway()) launch { pagerState.animateScrollToPage(pagerState.currentPage, animationSpec = tween(300)) }.join()
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 8.dp, bottom = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        HorizontalPager(
            state = pagerState,
            contentPadding = PaddingValues(horizontal = 26.dp),
            pageSpacing = 10.dp,
            beyondViewportPageCount = 1,
            // Each slide is its own title: when the list changes while Home loads, a tap never opens the
            // title that slid into its place.
            key = { i ->
                when (val x = slides.getOrNull(i)) {
                    is MediaItem -> "${x.source}:${x.id}:$i"
                    is com.example.data.remote.AdItem -> "sponsored:${x.id}"
                    else -> "hero_$i"
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(436.dp)
        ) { page ->
            val slide = slides[page]
            val signed = (pagerState.currentPage - page) + pagerState.currentPageOffsetFraction
            val off = signed.absoluteValue.coerceIn(0f, 1f)
            val focus = 1f - off
            if (slide is com.example.data.remote.AdItem) {
                SponsoredSlide(
                    ad = slide,
                    focus = focus,
                    drift = if (page == pagerState.settledPage) progress.value else 0f,
                    shift = signed.coerceIn(-1f, 1f),
                    tint = tints[slide.image] ?: tint,
                    onOpen = { openCinedorLink(context, slide.link) },
                    onClose = { SponsoredClosed.ids.add(slide.id) }
                )
                return@HorizontalPager
            }
            val item = slide as MediaItem
            val pageTint = tints[item.heroImage()] ?: tint
            val cardShape = RoundedCornerShape(28.dp)
            val ice = rememberPosterIce("hero:${item.source}:${item.id}")
            val open = iceClick(ice) { onPlayClick(item) }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(vertical = 8.dp)
                    .graphicsLayer {
                        val sc = 0.90f + 0.10f * focus
                        scaleX = sc
                        scaleY = sc
                        alpha = 0.6f + 0.4f * focus
                    }
                    .silk(SilkWay.HERO)
                    .snowCard(page == pagerState.currentPage)
                    .iceCover(ice, 28.dp, rise = 10.dp)
                    .shadow(
                        elevation = (6 + 16 * focus).dp,
                        shape = cardShape,
                        ambientColor = pageTint,
                        spotColor = pageTint
                    )
                    .clip(cardShape)
                    .background(MediaCardDark)
                    .silkSheen()
                    .iceTouch(ice)
                    .clickable { open() }
            ) {
                FastPosterImage(
                    url = item.heroImage(),
                    contentDescription = item.title,
                    thumbWidth = 720,
                    modifier = Modifier
                        .fillMaxSize()
                        // A slow drift while the slide waits makes the poster feel alive.
                        .graphicsLayer {
                            val z = 1.04f + 0.04f * (if (page == pagerState.settledPage) progress.value else 0f)
                            scaleX = z
                            scaleY = z
                            translationX = signed.coerceIn(-1f, 1f) * size.width * 0.12f
                        }
                )
                // The poster melts into its own colour at the bottom, where the words sit.
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colorStops = arrayOf(
                                    0.0f to Color.Black.copy(alpha = 0.28f),
                                    0.16f to Color.Transparent,
                                    0.46f to Color.Transparent,
                                    0.78f to lerp(pageTint, Color.Black, 0.62f).copy(alpha = 0.82f),
                                    1.0f to lerp(pageTint, Color.Black, 0.78f).copy(alpha = 0.97f)
                                )
                            )
                        )
                )
                Box(
                    Modifier
                        .fillMaxSize()
                        .border(
                            1.dp,
                            Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.40f), Color.White.copy(alpha = 0.06f), pageTint.copy(alpha = 0.45f))),
                            cardShape
                        )
                )
                Row(
                    Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopStart)
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val shownRating = rememberRating(item)
                    if (shownRating.isNotBlank()) RatingBadge(rating = shownRating)
                    Spacer(Modifier.weight(1f))
                    val lang = item.languageBadge
                    if (lang.isNotBlank()) GlassMetaChip(text = lang.take(10), solid = true)
                }
                Column(
                    Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomStart)
                        .padding(start = 18.dp, end = 18.dp, bottom = 18.dp)
                        .graphicsLayer { alpha = focus }
                ) {
                    val info = buildList {
                        if (item.year.isNotBlank()) add(item.year)
                        addAll(item.genres.filter { it.isNotBlank() }.take(3))
                    }
                    if (info.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        info.forEach { t ->
                            Text(
                                text = t,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold, fontSize = 11.sp),
                                color = Color.White.copy(alpha = 0.92f),
                                maxLines = 1,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.14f))
                                    .border(0.8.dp, Color.White.copy(alpha = 0.22f), CircleShape)
                                    .padding(horizontal = 9.dp, vertical = 3.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    androidx.compose.material3.Text(
                        text = item.title.replace(Regex("\\s*\\[[^\\]]*]"), "").trim(),
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold, fontSize = 24.sp, lineHeight = 27.sp),
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(12.dp))
                    val inWatchlist = watchlistIds.contains(item.id)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                                .snowFree(page == pagerState.currentPage)
                                .clip(CircleShape)
                                .background(Color.White)
                                .clickable { open() }
                                .then(if (page == pagerState.currentPage) Modifier.testTag("hero_play_button") else Modifier),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = stringResource(R.string.play_now),
                                tint = lerp(pageTint, Color.Black, 0.55f),
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Watch now",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.ExtraBold, fontSize = 15.sp),
                                color = Color(0xFF14090C)
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .glassBubble(CircleShape)
                                .clickable { onToggleWatchlist(item) },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (inWatchlist) Icons.Rounded.Check else Icons.Rounded.Add,
                                contentDescription = if (inWatchlist) "Remove from My List" else "Add to My List",
                                tint = Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
            }
        }

        if (slides.size > 1) {
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Up to 7 marks sliding along; the current one is a bar that fills until the next slide.
                val windowSize = minOf(7, slides.size)
                val firstDot = (pagerState.currentPage - windowSize / 2).coerceIn(0, slides.size - windowSize)
                repeat(windowSize) { i ->
                    val index = firstDot + i
                    val active = pagerState.currentPage == index
                    val w by animateDpAsState(if (active) 28.dp else 6.dp, label = "dot_w")
                    Box(
                        modifier = Modifier
                            .width(w)
                            .height(6.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = if (active) 0.22f else 0.30f))
                    ) {
                        if (active) {
                            Box(
                                Modifier
                                    .fillMaxHeight()
                                    .fillMaxWidth(progress.value.coerceIn(0.05f, 1f))
                                    .clip(CircleShape)
                                    .background(lerp(tint, Color.White, 0.25f))
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun GlassBadge(
    text: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = accent.copy(alpha = 0.18f),
        modifier = modifier.border(0.75.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = accent,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
        )
    }
}

/**
 * Poster card:
 * - Rounded 2:3 poster with a dark rating pill (red star) top-left
 *   and a white language pill top-right
 * - Title underneath on the page background
 * - Optional large outlined rank number peeking out on the left ("Top 10" rows)
 */
@Composable
fun PosterCard(
    item: MediaItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    rankNumber: Int? = null,
    /** Under the name: when it was added (else the day it came out), and on a series what came last. */
    timed: Boolean = false,
    /** "4K" / "2K" in the corner, on Cinedor Ultra. */
    sharp: String = ""
) {
    // Each title gets its own card: when a list changes under the finger while it loads (new titles
    // come in, copies fold together), a tap that began on one poster never opens the one that took its place.
    androidx.compose.runtime.key(item.source, item.id, item.title) {
        PosterCardContent(item, onClick, modifier, rankNumber, timed, sharp)
    }
}

@Composable
private fun PosterCardContent(
    item: MediaItem,
    onClick: () -> Unit,
    modifier: Modifier,
    rankNumber: Int?,
    timed: Boolean,
    sharp: String
) {
    val posterWidth = 106.dp
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val ice = rememberPosterIce("${item.source}:${item.id}")
    val open = iceClick(ice, onClick)
    Row(
        modifier = modifier
            .silk(SilkWay.SIDE)
            .clip(RoundedCornerShape(16.dp))
            .tvFocus(RoundedCornerShape(16.dp))
            .iceTouch(ice)
            .combinedClickable(onClick = open, onLongClick = {
                haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                PosterPeek.open(item)
            })
            .testTag("poster_card_${item.id.take(16)}"),
        verticalAlignment = Alignment.Bottom
    ) {
        if (rankNumber != null) {
            Box(modifier = Modifier.offset(x = 8.dp, y = (-22).dp)) {
                Text(
                    text = rankNumber.toString(),
                    style = MaterialTheme.typography.displayMedium.copy(
                        fontWeight = FontWeight.Black,
                        fontSize = 64.sp,
                        lineHeight = 64.sp,
                        brush = Brush.verticalGradient(
                            listOf(CinetorRed.copy(alpha = 0.85f), CinetorRed.copy(alpha = 0.08f))
                        )
                    )
                )
                Text(
                    text = rankNumber.toString(),
                    style = MaterialTheme.typography.displayMedium.copy(
                        fontWeight = FontWeight.Black,
                        fontSize = 64.sp,
                        lineHeight = 64.sp,
                        drawStyle = Stroke(width = 3f)
                    ),
                    color = CinetorRed.copy(alpha = 0.55f)
                )
            }
        }
        Column(modifier = Modifier.width(posterWidth)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.68f)
                    .iceCover(ice, 16.dp)
                    .shadow(4.dp, RoundedCornerShape(16.dp))
                    .clip(RoundedCornerShape(16.dp))
                    .background(ObsidianSurfaceVariant)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Movie,
                    contentDescription = null,
                    tint = TextMuted.copy(alpha = 0.5f),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(30.dp)
                )
                FastPosterImage(
                    url = item.posterUrl.ifBlank { item.backdropUrl },
                    contentDescription = item.title,
                    thumbWidth = 360,
                    modifier = Modifier.fillMaxSize()
                )
                GlassSheen()
                val episodes = if (timed && item.isSeriesLike) remember(item) { com.example.data.remote.AddedTime.episodes(item) } else ""
                val shownRating = if (episodes.isEmpty()) rememberRating(item) else ""
                if (episodes.isNotEmpty()) {
                    Text(
                        text = episodes,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, fontSize = 10.sp),
                        color = OnMediaText, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.align(Alignment.TopStart).padding(6.dp)
                            .clip(RoundedCornerShape(10.dp)).background(Color.Black.copy(alpha = 0.62f))
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
                if (shownRating.isNotBlank()) {
                    RatingBadge(
                        rating = shownRating,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(6.dp)
                    )
                }
                if (sharp.isNotBlank()) androidx.compose.material3.Text(
                    text = sharp,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, fontSize = 11.sp, lineHeight = 13.sp),
                    color = Color.White, maxLines = 1,
                    modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).clip(CircleShape).background(CinetorRed)
                        .padding(horizontal = 8.dp, vertical = 2.dp).testTag("sharp_$sharp")
                )
            }
            val (cleanTitle, tag) = remember(item.title) { splitTitleTag(item.title) }
            androidx.compose.material3.Text(
                text = cleanTitle,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    lineHeight = 16.sp
                ),
                color = TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 2.dp, end = 2.dp, top = 7.dp)
            )
            if (timed) TimeLine(item)
            val shownYear = if (timed) "" else item.year.take(4).ifBlank { yearFromTitle(item.title) }
            if (!timed && (shownYear.isNotBlank() || tag.isNotBlank())) {
                Row(
                    modifier = Modifier.padding(start = 2.dp, end = 2.dp, top = 3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (shownYear.isNotBlank()) {
                        Text(
                            text = shownYear,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, fontWeight = FontWeight.Medium),
                            color = TextMuted,
                            maxLines = 1
                        )
                    }
                    if (shownYear.isNotBlank() && tag.isNotBlank()) Spacer(modifier = Modifier.width(5.dp))
                    if (tag.isNotBlank()) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(5.dp))
                                .background(CinetorRedSoft)
                                .padding(horizontal = 5.dp, vertical = 1.dp)
                        ) {
                            Text(
                                text = tag,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                                color = CinetorRed,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
        }
    }
}

/** "2h ago" in the theme colour when the server gave the time, else the day it came out in grey. */
@Composable
private fun TimeLine(item: MediaItem) {
    val added = item.addedAt > 0
    val text = if (added) com.example.data.remote.AddedTime.ago(item.addedAt)
        else com.example.data.remote.AddedTime.day(item.releaseDate).ifBlank { item.year.take(4).ifBlank { yearFromTitle(item.title) } }
    if (text.isBlank()) return
    val ink = if (added) CinetorRed else TextMuted
    Row(Modifier.padding(start = 2.dp, end = 2.dp, top = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(
            if (added) Icons.Rounded.Schedule else Icons.Rounded.CalendarToday,
            contentDescription = if (added) "Added" else "Released", tint = ink, modifier = Modifier.size(11.dp)
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text, color = ink, maxLines = 1,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, fontWeight = if (added) FontWeight.Bold else FontWeight.Medium)
        )
    }
}

/**
 * Wide landscape "Continue Watching" card with red progress bar.
 */
@Composable
fun ContinueWatchingCard(
    history: WatchHistoryItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onRemove: (() -> Unit)? = null
) {
    val ice = rememberPosterIce("cw:${history.id}")
    val open = iceClick(ice, onClick)
    Column(
        modifier = modifier
            .silk(SilkWay.SIDE)
            .width(170.dp)
            .clip(RoundedCornerShape(16.dp))
            .iceTouch(ice)
            .tvFocus(RoundedCornerShape(16.dp)).clickable(onClick = open)
            .testTag("continue_watching_${history.id.take(16)}")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(96.dp)
                .iceCover(ice, 16.dp)
                .shadow(4.dp, RoundedCornerShape(16.dp))
                .clip(RoundedCornerShape(16.dp))
                .background(ObsidianSurfaceVariant)
        ) {
            AsyncImage(
                model = history.posterUrl,
                contentDescription = history.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.25f)),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(RedButtonBrush),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = "Resume",
                        tint = OnAccent,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
            if (onRemove != null) {
                // Remove from Continue Watching
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.65f))
                        .border(0.75.dp, Color.White.copy(alpha = 0.35f), CircleShape)
                        .clickable(onClick = onRemove),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Remove from Continue Watching",
                        tint = Color.White,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.35f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(history.progressFraction.coerceIn(0.05f, 1f))
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(CinetorRed)
                )
            }
        }

        androidx.compose.material3.Text(
            text = history.title,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
            color = TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 2.dp, vertical = 6.dp)
        )
    }
}

/**
 * Live sports card: dark rounded tile with a red "LIVE" pill and red round play button.
 */
@Composable
fun SportsMatchCard(
    match: SportsMatch,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .width(256.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(Brush.verticalGradient(listOf(MediaCardDark, MediaCardDarkEnd)))
            .border(
                1.dp,
                if (match.isLive) CinetorRed.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.06f),
                RoundedCornerShape(22.dp)
            )
            .tvFocus(RoundedCornerShape(20.dp)).clickable(onClick = onClick)
            .padding(14.dp)
    ) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = match.league.ifBlank { "Match" },
                    style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp),
                    color = OnMediaTextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (match.isLive) {
                    Spacer(modifier = Modifier.width(8.dp))
                    LivePill()
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                TeamColumn(name = match.homeTeam, logoUrl = match.homeLogo, modifier = Modifier.weight(1f))

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(horizontal = 6.dp)
                ) {
                    Text(
                        text = match.scoreText.ifBlank { "VS" },
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 22.sp
                        ),
                        color = OnMediaText
                    )
                    if (!match.isLive && match.startTime.isNotBlank()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        val formattedTime = remember(match.startTime) {
                            val raw = match.startTime.trim()
                            val numeric = raw.toLongOrNull()
                            if (numeric != null && numeric > 1_000_000_000L) {
                                val millis = if (numeric < 10_000_000_000L) numeric * 1000L else numeric
                                runCatching {
                                    java.text.SimpleDateFormat("MMM d, HH:mm", java.util.Locale.getDefault())
                                        .format(java.util.Date(millis))
                                }.getOrDefault(raw.take(12))
                            } else {
                                raw.take(14)
                            }
                        }
                        Text(
                            text = formattedTime,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = OnMediaTextSecondary
                        )
                    }
                }

                TeamColumn(name = match.awayTeam, logoUrl = match.awayLogo, modifier = Modifier.weight(1f))
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(38.dp)
                    .clip(CircleShape)
                    .background(
                        if (match.isLive) RedButtonBrush else Brush.verticalGradient(
                            listOf(Color.White.copy(alpha = 0.12f), Color.White.copy(alpha = 0.08f))
                        )
                    ),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = if (match.isLive) Icons.Rounded.PlayArrow else Icons.Rounded.NotificationsNone,
                    contentDescription = null,
                    tint = OnAccent,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = if (match.isLive) "Watch live" else "Notify Me",
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    ),
                    color = OnAccent
                )
            }
        }
    }
}

/** Red "● LIVE" pill. */
@Composable
fun LivePill(modifier: Modifier = Modifier, label: String = "LIVE") {
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(CinetorRed)
            .padding(horizontal = 9.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.85f))
        )
        Spacer(modifier = Modifier.width(5.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 11.sp),
            color = OnAccent
        )
    }
}

@Composable
private fun TeamColumn(
    name: String,
    logoUrl: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.1f)),
            contentAlignment = Alignment.Center
        ) {
            // Initials sit underneath, so a logo that fails to load never leaves an empty circle.
            Text(
                text = name.split(' ', '-').filter { it.isNotBlank() }.take(2)
                    .joinToString("") { it.take(1) }.uppercase().ifBlank { name.take(2).uppercase() },
                style = MaterialTheme.typography.labelMedium,
                color = OnMediaText
            )
            if (logoUrl.isNotBlank()) {
                AsyncImage(
                    model = logoUrl,
                    contentDescription = name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().padding(4.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(5.dp))
        Text(
            text = name,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
            color = OnMediaTextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

/**
 * Category chip with a faint poster preview behind a light rounded pill.
 * [accentColors] is kept for API compatibility.
 */
@Composable
fun CategoryBannerChip(
    label: String,
    previewImageUrl: String?,
    accentColors: List<Color>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .silk(SilkWay.SIDE)
            .height(40.dp)
            .glassBubble(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (!previewImageUrl.isNullOrBlank()) {
            AsyncImage(
                model = previewImageUrl,
                contentDescription = label,
                contentScale = ContentScale.Crop,
                alpha = 0.18f,
                modifier = Modifier.matchParentSize()
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall.copy(
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp
            ),
            color = TextPrimary,
            modifier = Modifier.padding(horizontal = 20.dp)
        )
    }
}

/**
 * Coming Soon card: rounded poster with a red date tag, reminder bell and title below.
 */
@Composable
fun UpcomingReleaseCard(
    item: MediaItem,
    isReminded: Boolean,
    onToggleReminder: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val dateTokens = item.releaseDate.trim().split(" ", "-", "/").filter { it.isNotBlank() }
    val topDateLine = dateTokens.firstOrNull()?.take(4) ?: "Soon"
    val bottomDateLine = dateTokens.getOrNull(1)?.take(4) ?: ""
    val ice = rememberPosterIce("up:${item.source}:${item.id}")
    val open = iceClick(ice, onClick)

    Column(
        modifier = modifier
            .width(106.dp)
            .clip(RoundedCornerShape(16.dp))
            .iceTouch(ice)
            .tvFocus(RoundedCornerShape(16.dp)).clickable(onClick = open)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.68f)
                .iceCover(ice, 16.dp)
                .shadow(4.dp, RoundedCornerShape(16.dp))
                .clip(RoundedCornerShape(16.dp))
                .background(ObsidianSurfaceVariant)
        ) {
            FastPosterImage(
                url = item.posterUrl.ifBlank { item.backdropUrl },
                contentDescription = item.title,
                thumbWidth = 360,
                modifier = Modifier.fillMaxSize()
            )
            GlassSheen()

            Column(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(CinetorRed)
                    .padding(horizontal = 7.dp, vertical = 3.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = topDateLine,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 11.sp),
                    color = OnAccent
                )
                if (bottomDateLine.isNotBlank()) {
                    Text(
                        text = bottomDateLine,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 11.sp),
                        color = OnAccent
                    )
                }
            }

            IconButton(
                onClick = onToggleReminder,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(if (isReminded) CinetorRed else Color.Black.copy(alpha = 0.50f))
            ) {
                Icon(
                    imageVector = if (isReminded) Icons.Rounded.NotificationsActive else Icons.Rounded.NotificationsNone,
                    contentDescription = if (isReminded) "Remove reminder" else "Remind me",
                    tint = if (isReminded) OnAccent else Color.White,
                    modifier = Modifier.size(17.dp)
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.8f))))
                    .padding(vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (isReminded) "Reminded ✓" else item.releaseDate.ifBlank { "Coming Soon" }.take(14),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                    color = OnMediaText,
                    maxLines = 1
                )
            }
        }

        androidx.compose.material3.Text(
            text = item.title,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
            color = TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp, vertical = 6.dp)
        )
    }
}

/**
 * Section header: red accent bar + bold title on the left, "See all >" on the right.
 */
@Composable
fun SectionHeaderRow(
    title: String,
    actionLabel: String? = null,
    onActionClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .silk()
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(4.dp)
                .height(16.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(CinetorRed)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = remember(title) {
                title.replace(Regex("[\\p{So}\\p{Sk}\\uD800-\\uDFFF\\u200D\\uFE0F]"), "").trim().ifBlank { title }
            },
            style = MaterialTheme.typography.titleLarge.copy(
                fontWeight = FontWeight.ExtraBold,
                fontSize = 17.sp
            ),
            color = TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (actionLabel != null && onActionClick != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(onClick = onActionClick)
                    .padding(horizontal = 6.dp, vertical = 4.dp)
            ) {
                Text(
                    text = if (actionLabel == "All") "See all" else actionLabel,
                    style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
                    color = TextSecondary
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
fun ShimmerPosterRow(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "shimmer")
    val alpha by transition.animateFloat(
        initialValue = 0.45f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "shimmer_alpha"
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        repeat(3) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .aspectRatio(0.66f)
                    .clip(RoundedCornerShape(16.dp))
                    .background(ShimmerBase.copy(alpha = alpha))
            )
        }
    }
}

@Composable
fun ApiErrorOrKeyCard(
    message: String,
    isApiKeyMissing: Boolean,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = Color.Transparent,
        modifier = modifier
            .fillMaxWidth()
            .padding(16.dp)
            .border(
                1.dp,
                if (isApiKeyMissing) CinemaGold.copy(alpha = 0.6f) else ObsidianBorder,
                RoundedCornerShape(24.dp)
            )
        .glassFill(RoundedCornerShape(24.dp), 0.32f).glassRim(RoundedCornerShape(24.dp))
    ) {
        Column(
            modifier = Modifier.padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .clip(CircleShape)
                    .background(if (isApiKeyMissing) CinemaGold.copy(alpha = 0.16f) else CinetorRedSoft),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isApiKeyMissing) Icons.Rounded.Key else Icons.Rounded.Refresh,
                    contentDescription = null,
                    tint = if (isApiKeyMissing) CinemaGold else CrimsonPrimary,
                    modifier = Modifier.size(26.dp)
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = if (isApiKeyMissing) stringResource(R.string.api_key_missing_title) else "Unable to Load Content",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = TextPrimary
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = if (isApiKeyMissing) stringResource(R.string.api_key_missing_body) else message,
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(16.dp))
            Button(
                onClick = onRetry,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(containerColor = CrimsonPrimary, contentColor = OnAccent),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("retry_api_button")
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.retry), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
fun EmptyLibraryCard(
    icon: ImageVector = Icons.Rounded.Bookmark,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = Color.Transparent,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .glassFill(RoundedCornerShape(24.dp), 0.32f).glassRim(RoundedCornerShape(24.dp))
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(58.dp)
                    .clip(CircleShape)
                    .background(CinetorRedSoft),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = CinetorRed,
                    modifier = Modifier.size(28.dp)
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            Text(text = title, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
            if (subtitle.isNotBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}


/** Splits "Masters of the Universe [Hindi]" into ("Masters of the Universe", "Hindi"). */
internal fun yearFromTitle(raw: String): String =
    Regex("\\((\\d{4})\\)").find(raw)?.groupValues?.get(1).orEmpty()

internal fun splitTitleTag(raw: String): Pair<String, String> {
    // Only language tags ("[Hindi]", "[Dual Audio]") count; "[Ep 01 Added]", "[Completed]" are not languages.
    val tags = Regex("\\[([^\\]]+)\\]").findAll(raw).map { it.groupValues[1].trim() }
        .filter { t -> t.isNotBlank() && DubKeywords.any { it in t.lowercase() } }.toList()
    val clean = raw.replace(Regex("\\s*\\[[^\\]]*\\]"), "")
        .replace(Regex("\\s*\\(\\d{4}\\)"), "")
        .trim().ifBlank { raw }
    return clean to tags.joinToString(" · ")
}


private val DubKeywords = listOf(
    "hindi", "bengali", "bangla", "tamil", "telugu", "malayalam", "kannada", "urdu", "english",
    "dub", "dubbed", "dual audio", "multi audio", "arabic", "spanish", "indonesian", "french"
)

/** (has subtitles, has a dubbed audio version) guessed from the title tag and language badge. */
internal fun subDubFlags(item: MediaItem): Pair<Boolean, Boolean> {
    val tag = splitTitleTag(item.title).second.lowercase()
    val titleLower = item.title.lowercase()
    val hasDub = (tag.isNotBlank() && DubKeywords.any { it in tag }) || "dub" in titleLower || "dual audio" in titleLower
    val hasSub = item.languageBadge.isNotBlank() || "sub" in tag
    return hasSub to hasDub
}

@Composable
internal fun SubDubPill(label: String, filled: Boolean) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(5.dp))
            .background(if (filled) CinetorRed else Color.Black.copy(alpha = 0.62f))
            .border(0.75.dp, if (filled) Color.Transparent else Color.White.copy(alpha = 0.55f), RoundedCornerShape(5.dp))
            .padding(horizontal = 5.dp, vertical = 1.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Black, fontSize = 9.sp, letterSpacing = 0.5.sp),
            color = Color.White
        )
    }
}


/**
 * Asks the image CDN for a small thumbnail instead of the full-size poster (much less data,
 * much faster), and falls back to the original image if the CDN doesn't support resizing.
 */
internal fun posterThumbUrl(url: String, width: Int): String {
    if (url.isBlank() || !url.startsWith("http")) return url
    val tmdb = Regex("(image\\.tmdb\\.org/t/p/)(original|w\\d+)(/)")
    if (tmdb.containsMatchIn(url)) {
        val size = if (width <= 360) "w342" else "w780"
        return url.replace(tmdb, "$1$size$3")
    }
    if (url.contains("x-oss-process", ignoreCase = true)) return url
    if (url.contains("aoneroom.com", ignoreCase = true)) {
        val sep = if (url.contains("?")) "&" else "?"
        return "$url${sep}x-oss-process=image/resize,w_$width/format,webp"
    }
    // Any other host: shrink big posters through a free image resizer (falls back to the
    // original if it fails), so a 1-2 MB JPG becomes a ~30 KB WebP.
    return "https://wsrv.nl/?url=" + java.net.URLEncoder.encode(url, "UTF-8") +
        "&w=$width&output=webp&q=78"
}

/**
 * Cache key that stays the same when a CDN adds changing tokens (?t=..., &sign=...) to the
 * same poster, so a poster downloaded once is never downloaded again.
 */
internal fun posterCacheKey(url: String, width: Int): String {
    val base = url.substringBefore("?").substringBefore("#")
    val original = if (url.startsWith("https://wsrv.nl/")) {
        runCatching {
            java.net.URLDecoder.decode(url.substringAfter("url=").substringBefore("&"), "UTF-8")
                .substringBefore("?")
        }.getOrDefault(base)
    } else base
    return "poster:$original@$width"
}

@Composable
internal fun FastPosterImage(
    url: String,
    contentDescription: String?,
    thumbWidth: Int,
    modifier: Modifier = Modifier
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val thumb = remember(url, thumbWidth) { posterThumbUrl(url, thumbWidth) }
    var useOriginal by remember(url) { mutableStateOf(thumb == url) }
    val request = remember(url, thumb, useOriginal) {
        val data = if (useOriginal) url else thumb
        val key = posterCacheKey(data, if (useOriginal) 0 else thumbWidth)
        coil.request.ImageRequest.Builder(context)
            .data(data)
            .diskCacheKey(key)
            .memoryCacheKey(key)
            .build()
    }
    AsyncImage(
        model = request,
        contentDescription = contentDescription,
        contentScale = ContentScale.Crop,
        onError = { if (!useOriginal) useOriginal = true },
        modifier = modifier
    )
}


/** Sponsored posters the viewer closed: hidden until the app is opened again. */
object SponsoredClosed {
    val ids = androidx.compose.runtime.mutableStateListOf<String>()
}

/** One sponsored poster in the Home slider: same card size as a title, tap opens the sponsor's link. */
@Composable
private fun SponsoredSlide(
    ad: com.example.data.remote.AdItem,
    focus: Float,
    drift: Float,
    shift: Float,
    tint: Color,
    onOpen: () -> Unit,
    onClose: () -> Unit
) {
    val cardShape = RoundedCornerShape(28.dp)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(vertical = 8.dp)
            .graphicsLayer {
                val sc = 0.90f + 0.10f * focus
                scaleX = sc
                scaleY = sc
                alpha = 0.6f + 0.4f * focus
            }
            .shadow(elevation = (6 + 16 * focus).dp, shape = cardShape, ambientColor = tint, spotColor = tint)
            .clip(cardShape)
            .background(MediaCardDark)
            .clickable(onClick = onOpen)
    ) {
        FastPosterImage(
            url = ad.image,
            contentDescription = ad.title.ifBlank { "Sponsored" },
            thumbWidth = 720,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val z = 1.02f + 0.03f * drift
                    scaleX = z
                    scaleY = z
                    translationX = shift * size.width * 0.12f
                }
        )
        Box(
            Modifier
                .fillMaxSize()
                .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.40f), Color.White.copy(alpha = 0.06f))), cardShape)
        )
        Row(
            Modifier
                .fillMaxWidth()
                .align(Alignment.TopStart)
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Sponsored",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 11.sp),
                color = Color.White,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.Black.copy(alpha = 0.62f))
                    .padding(horizontal = 9.dp, vertical = 4.dp)
            )
            Spacer(Modifier.weight(1f))
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.62f))
                    .clickable(onClick = onClose),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Hide sponsored poster",
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
