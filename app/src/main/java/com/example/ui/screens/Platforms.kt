package com.example.ui.screens

import com.example.ui.components.SilkWay
import com.example.ui.components.silk
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.example.i18n.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.MediaCategoryType
import com.example.data.model.MediaItem
import com.example.ui.components.PosterCard
import com.example.ui.components.SectionHeaderRow
import com.example.ui.components.glassBackground
import com.example.ui.components.glassBubble
import com.example.ui.theme.CinetorRed
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.CancellationException

/**
 * A streaming service on Home. Without [tmdb] the movie server has its list and [key] is the server's
 * own name for it; with [tmdb] the list comes from TMDB. [fill] colours the circle behind the logo;
 * [size] is how much of the circle the logo takes (no logo = the name is written instead).
 */
class OttPlatform(val key: String, val label: String, @DrawableRes val logo: Int?, val fill: Color, val size: Float, val tmdb: String? = null)

private fun india(provider: Int) = "watch_region=IN&with_watch_providers=$provider"
private fun madeBy(companies: String) = "with_companies=$companies"

val OTT_PLATFORMS = listOf(
    OttPlatform("Netflix", "Netflix", R.drawable.ott_netflix, Color.Black, 0.68f),
    OttPlatform("PrimeVideo", "Prime", R.drawable.ott_prime, Color(0xFF0578FF), 1f),
    OttPlatform("JioHotstar", "JioHotstar", R.drawable.ott_jiohotstar, Color.Black, 1f, india(2336)),
    OttPlatform("SonyLiv", "SonyLiv", R.drawable.ott_sonyliv, Color.Black, 1f, india(237)),
    OttPlatform("Disney", "Disney+", R.drawable.ott_disney, Color(0xFF10303A), 1f),
    OttPlatform("Zee5", "ZEE5", R.drawable.ott_zee5, Color(0xFF1A1726), 1f),
    OttPlatform("Hoichoi", "Hoichoi", R.drawable.ott_hoichoi, Color(0xFFB4072F), 1f),
    OttPlatform("Chorki", "Chorki", R.drawable.ott_chorki, Color.White, 0.76f, madeBy("157210|246792|286197")),
    OttPlatform("Bongo", "Bongo", R.drawable.ott_bongo, Color.White, 0.84f, madeBy("161019|239610")),
    OttPlatform("MXPlayer", "MX Player", R.drawable.ott_mxplayer, Color.Black, 1f, india(515)),
    OttPlatform("Crunchyroll", "Crunchyroll", R.drawable.ott_crunchyroll, Color.Black, 1f, india(283)),
    OttPlatform("Lionsgate", "Lionsgate", R.drawable.ott_lionsgate, Color.Black, 1f, india(561)),
    OttPlatform("SunNXT", "Sun NXT", R.drawable.ott_sunnxt, Color.Black, 1f, india(309)),
    OttPlatform("aha", "aha", R.drawable.ott_aha, Color.Black, 1f, india(532)),
    OttPlatform("AppleTV", "Apple TV+", R.drawable.ott_appletv, Color(0xFF111111), 1.12f),
    OttPlatform("Viu", "Viu", R.drawable.ott_viu, Color.White, 0.76f),
    OttPlatform("Hulu", "Hulu", R.drawable.ott_hulu, Color(0xFF1CE783), 1f),
    OttPlatform("Vivamax", "Vivamax", R.drawable.ott_vivamax, Color(0xFF050505), 1f),
    OttPlatform("Showmax", "Showmax", null, Color(0xFFD4145A), 1f)
)

/** A round logo inside the same colour ring the Live Now channels wear. */
@Composable
private fun OttCircle(p: OttPlatform, size: Dp, onClick: () -> Unit) {
    Column(
        modifier = Modifier.silk(SilkWay.SIDE).width(size + 4.dp).clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).testTag("platform_${p.key}"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(Modifier.width(size + 4.dp), Alignment.TopCenter) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(Brush.linearGradient(listOf(Color(0xFF4FACFE), Color(0xFFB06AB3), Color(0xFFE5578A))))
                .padding(3.dp)
                .clip(CircleShape)
                .background(p.fill),
            contentAlignment = Alignment.Center
        ) {
            if (p.logo != null) {
                Image(painterResource(p.logo), contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().scale(p.size))
            } else {
                Text(p.label.lowercase(), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Black, maxLines = 1)
            }
        }
        // How many titles it has.
        val count = PlatformCounts.of(p.key)
        if (count > 0) androidx.compose.material3.Text(
            count.toString(), color = Color.White, fontSize = 11.sp, lineHeight = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1,
            modifier = Modifier.align(Alignment.TopEnd).clip(CircleShape).background(Color(0xFFDC2430))
                .border(1.5.dp, Color(0xFFFF8088), CircleShape).padding(horizontal = 7.dp, vertical = 3.dp).testTag("platform_count_${p.key}")
        )
        }
        Spacer(Modifier.height(6.dp))
        Text(p.label, color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** "Platforms" on Home: one sideways row under Live Now. [onOpen] gets a key, or "" for all of them. */
@Composable
fun HomePlatforms(onOpen: (String) -> Unit) {
    Column(Modifier.padding(bottom = 18.dp)) {
        SectionHeaderRow(title = "Platforms", actionLabel = "See all", onActionClick = { onOpen("") })
        Spacer(Modifier.height(10.dp))
        LazyRow(
            modifier = Modifier.testTag("home_platforms"),
            contentPadding = PaddingValues(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            items(OTT_PLATFORMS, key = { it.key }) { p -> OttCircle(p, 74.dp) { onOpen(p.key) } }
        }
    }
}

/**
 * One platform's titles ([key]), or every platform to pick from (empty key). Scrolling down brings
 * older months, until a page adds nothing new.
 */
@Composable
fun PlatformScreen(
    key: String,
    load: suspend (String, Int) -> List<MediaItem>,
    onPick: (String) -> Unit,
    onOpenMedia: (MediaItem) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val platform = OTT_PLATFORMS.firstOrNull { it.key == key }
    Column(
        modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .glassBackground()
            // Nothing under this page may be tapped through it.
            .pointerInput(Unit) { detectTapGestures {} }
            .statusBarsPadding()
            .testTag("platform_screen")
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).glassBubble(CircleShape).clickable(onClick = onBack).testTag("platform_back"), contentAlignment = Alignment.Center) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = TextPrimary, modifier = Modifier.size(21.dp))
            }
            Spacer(Modifier.width(12.dp))
            Text(platform?.label ?: "Platforms", color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
        }
        if (platform == null) {
            val again = com.example.ui.components.rememberRefresher { com.example.ui.components.RemoteConsole.refresh() }
            com.example.ui.components.PullRefresh(again, Modifier.fillMaxSize()) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(96.dp),
                modifier = Modifier.fillMaxSize().testTag("platform_grid"),
                contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 120.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                items(OTT_PLATFORMS, key = { it.key }) { p ->
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) { OttCircle(p, 86.dp) { onPick(p.key) } }
                }
            }
            }
        } else {
            key(platform.key) { PlatformTitles(platform, load, onOpenMedia) }
        }
    }
}

@Composable
private fun PlatformTitles(platform: OttPlatform, load: suspend (String, Int) -> List<MediaItem>, onOpenMedia: (MediaItem) -> Unit) {
    var titles by remember { mutableStateOf(emptyList<MediaItem>()) }
    var page by remember { mutableIntStateOf(1) }
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var ended by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    var kind by remember { mutableStateOf("All") }
    val grid = rememberLazyGridState()

    LaunchedEffect(page, attempt) {
        loading = true
        failed = false
        try {
            val got = load(platform.key, page)
            val merged = (titles + got).distinctBy { "${it.source}:${it.id}" }
            // Only an answer can end the list; a failed first page is offered again.
            if (merged.size == titles.size && titles.isNotEmpty()) ended = true
            failed = merged.isEmpty()
            titles = merged
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failed = true
        }
        loading = false
    }

    // The newest titles come on top; the ones already here stay.
    val again = com.example.ui.components.rememberRefresher {
        val fresh = load(platform.key, 1)
        if (fresh.isNotEmpty()) { titles = (fresh + titles).distinctBy { "${it.source}:${it.id}" }; ended = false; failed = false; grid.scrollToItem(0) }
    }
    val shown = when (kind) {
        "Movies" -> titles.filter { it.mediaType != MediaCategoryType.SERIES }
        "Series" -> titles.filter { it.mediaType == MediaCategoryType.SERIES }
        else -> titles
    }
    val nearEnd by remember(shown.size) {
        derivedStateOf { (grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= shown.size - 6 }
    }
    LaunchedEffect(nearEnd, loading, shown.size) {
        // A filter with little to show looks further, but not for ever.
        if (nearEnd && !loading && !failed && !ended && titles.isNotEmpty() && (shown.size >= 9 || page < 8)) page++
    }

    Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (k in listOf("All", "Movies", "Series")) {
            Text(
                k,
                color = if (k == kind) Color.White else TextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(CircleShape)
                    .background(if (k == kind) CinetorRed else TextPrimary.copy(alpha = 0.10f))
                    .clickable { kind = k }
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            )
        }
    }
    com.example.ui.components.PullRefresh(again, Modifier.fillMaxSize()) {
    LazyVerticalGrid(
        state = grid,
        columns = GridCells.Adaptive(106.dp),
        modifier = Modifier.fillMaxSize().testTag("platform_titles"),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 120.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items(shown, key = { "${it.source}:${it.id}" }) { m ->
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) { PosterCard(item = m, onClick = { onOpenMedia(m) }) }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                when {
                    loading -> CircularProgressIndicator(color = CinetorRed, strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
                    failed -> Text(
                        "Couldn't load. Tap to try again", color = TextPrimary, fontSize = 13.sp,
                        modifier = Modifier.clip(CircleShape).clickable { attempt++ }.padding(12.dp).testTag("platform_retry")
                    )
                    shown.isEmpty() -> Text("Nothing here yet", color = TextSecondary, fontSize = 13.sp)
                }
            }
        }
    }
    }
}
