package com.example.ui.screens

import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.blur
import com.example.ui.components.glassAccent
import com.example.ui.components.glassFill
import com.example.ui.components.glassRim
import com.example.ui.components.glassSheen
import com.example.ui.components.glassBubble
import com.example.ui.components.glassBackground
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material.icons.rounded.RecordVoiceOver
import com.example.ui.components.QualityLadder
import com.example.ui.theme.CinetorRedSoft
import com.example.ui.theme.ChipBg
import com.example.ui.components.splitTitleTag
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ActivityInfo
import androidx.activity.compose.BackHandler
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.ui.draw.shadow
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.animation.animateContentSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.model.CaptionTrack
import com.example.data.model.CastMember
import com.example.data.model.CommentItem
import com.example.data.model.MediaCategoryType
import com.example.data.model.MediaDetail
import com.example.data.model.MediaItem
import com.example.data.model.StaffDetail
import com.example.data.model.StreamOption
import com.example.ui.components.ApiErrorOrKeyCard
import com.example.ui.components.CinePulseVideoPlayer
import com.example.ui.components.PosterCard
import androidx.compose.material.icons.rounded.Download
import com.example.ui.components.DownloadQualitySheet
import com.example.ui.components.PipState
import com.example.ui.theme.CinetorRedDark
import com.example.ui.theme.AccentBright
import com.example.ui.theme.OnAccent
import com.example.ui.theme.OnMediaText
import com.example.ui.theme.CinemaGold
import com.example.ui.theme.CinedorGradientColors
import com.example.ui.theme.CinedorMagenta
import com.example.ui.theme.CinedorPink
import com.example.ui.theme.CinedorTintedSurface
import com.example.ui.theme.CrimsonPrimary
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceVariant
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodel.DetailUiState
import com.example.ui.viewmodel.UiState

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * 100% MovieBox-faithful Detail & Video Player Screen (matching screenshots 132502 & 132504),
 * using Cinedor's Violet -> Magenta -> Pink logo accents.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailPlayerScreen(
    state: DetailUiState,
    isInWatchlist: Boolean,
    staffState: UiState<StaffDetail>? = null,
    onBack: () -> Unit,
    onToggleWatchlist: (MediaItem) -> Unit,
    onSelectEpisode: (season: Int, episode: Int) -> Unit,
    onSelectStream: (StreamOption) -> Unit,
    onSelectCaption: (CaptionTrack?) -> Unit,
    onRetryStream: () -> Unit,
    onRetryDetail: () -> Unit,
    onOpenRelated: (MediaItem) -> Unit,
    onOpenStaff: (CastMember) -> Unit = {},
    onCloseStaff: () -> Unit = {},
    onProgressUpdate: (positionMs: Long, durationMs: Long) -> Unit,
    onStreamExhausted: (StreamOption, Int?) -> Boolean,
    miniMode: Boolean = false,
    onExpandMini: () -> Unit = {},
    onCloseMini: () -> Unit = {}
) {
    val context = LocalContext.current
    var isFullscreen by remember { mutableStateOf(false) }
    var infoExpanded by remember { mutableStateOf(false) }
    var subtitlesExpanded by remember { mutableStateOf(false) }
    var allEpisodesExpanded by remember { mutableStateOf(false) }
    var qualityDropdownExpanded by remember { mutableStateOf(false) }
    var seasonDropdownExpanded by remember { mutableStateOf(false) }
    var selectedBottomTab by remember { mutableIntStateOf(0) }
    var downloadSheetOpen by remember { mutableStateOf(false) }
    // Audio & Dubs list and the Quality sheet open from their own buttons under the title.
    var audioOpen by remember { mutableStateOf(false) }
    var qualityOpen by remember { mutableStateOf(false) }

    DisposableEffect(isFullscreen) {
        val activity = context.findActivity()
        activity?.requestedOrientation = if (isFullscreen) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
        val window = activity?.window
        if (window != null) {
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            // Let the black player area reach every edge of the phone, including beside the camera notch.
            if (android.os.Build.VERSION.SDK_INT >= 28) {
                window.attributes = window.attributes.apply {
                    layoutInDisplayCutoutMode = if (isFullscreen) {
                        android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                    } else {
                        android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT
                    }
                }
            }
            if (isFullscreen) {
                controller.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
        onDispose {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            activity?.window?.let { w ->
                WindowCompat.getInsetsController(w, w.decorView).show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    LaunchedEffect(miniMode) { if (miniMode) isFullscreen = false }

    BackHandler(enabled = !miniMode) {
        if (isFullscreen) {
            isFullscreen = false
        } else {
            onBack()
        }
    }

    val item = state.selectedItem ?: return

    if (downloadSheetOpen) {
        val dlDetail: MediaDetail? = (state.detailState as? UiState.Success)?.data
        val dlTitle = buildString {
            append((dlDetail?.item ?: item).title)
            if (dlDetail?.seasons?.isNotEmpty() == true) {
                append(" S${state.selectedSeason}E${state.selectedEpisode}")
            }
        }
        DownloadQualitySheet(
            title = dlTitle,
            streams = state.streams,
            onDismiss = { downloadSheetOpen = false },
            posterUrl = (dlDetail?.item ?: item).posterUrl.ifBlank { item.posterUrl }
        )
    }

    if (com.example.ui.components.CastState.open) {
        val castDetail: MediaDetail? = (state.detailState as? UiState.Success)?.data
        com.example.ui.components.CastSheet(
            title = (castDetail?.item ?: item).title,
            stream = state.selectedStream,
            onDismiss = { com.example.ui.components.CastState.open = false },
            onCasted = { if (PipState.videoPlaying) PipState.togglePlay?.invoke() }
        )
    }

    // The page takes the colour of the poster (or the channel logo for a live channel).
    val posterTint = com.example.ui.components.rememberPosterTint(item.posterUrl.ifBlank { item.backdropUrl })
    Column(
        modifier = Modifier
            .fillMaxSize()
            .then(if (isFullscreen || PipState.inPip || miniMode) Modifier.background(Color.Black) else Modifier.glassBackground(posterTint))
            .then(
                if (isFullscreen || PipState.inPip || miniMode) Modifier else Modifier.statusBarsPadding().navigationBarsPadding()
            )
    ) {
        // Single unified Media3 Video Player Area — stays mounted across fullscreen toggles without reloading!
        Box(
            modifier = if (isFullscreen || PipState.inPip || miniMode) {
                Modifier
                    .fillMaxSize()
                    .background(Color.Black)
            } else {
                // 16:9 video plus a strip below it for the player buttons, so nothing covers the picture.
                Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 10.dp, top = 6.dp)
                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(22.dp))
                    .layout { measurable, constraints ->
                        val w = constraints.maxWidth
                        val h = (w * 0.5625f).toInt() + com.example.ui.components.PORTRAIT_CONTROLS_STRIP.roundToPx()
                        val placeable = measurable.measure(androidx.compose.ui.unit.Constraints.fixed(w, h))
                        layout(w, h) { placeable.place(0, 0) }
                    }
                    .background(Color.Black)
            }
        ) {
            val activeStream = state.selectedStream
            val detailForTitle: MediaDetail? = (state.detailState as? UiState.Success)?.data
            val playerTitle = buildString {
                append((detailForTitle?.item ?: item).title)
                if ((detailForTitle?.seasons?.isNotEmpty() == true) || state.selectedSeason > 1 || state.selectedEpisode > 1) {
                    append(" • S${state.selectedSeason} E${state.selectedEpisode}")
                }
            }
            // The episode after the one playing (next in this season, else the first of the next season).
            val nextEp: Pair<Int, Int>? = remember(detailForTitle, state.selectedSeason, state.selectedEpisode, state.isMovie) {
                val seasons = detailForTitle?.seasons.orEmpty().filter { it.episodes.isNotEmpty() }.sortedBy { it.seasonNumber }
                if (state.isMovie || seasons.isEmpty()) null else {
                    val all = seasons.flatMap { se -> se.episodes.sortedBy { it.episode }.map { se.seasonNumber to it.episode } }
                    val i = all.indexOf(state.selectedSeason to state.selectedEpisode)
                    if (i >= 0) all.getOrNull(i + 1) else null
                }
            }
            when {
                activeStream != null -> {
                    CinePulseVideoPlayer(
                        title = playerTitle,
                        stream = activeStream,
                        streams = state.streams,
                        caption = state.selectedCaption,
                        captions = state.captions,
                        initialPositionMs = state.resumePositionMs,
                        isFullscreen = isFullscreen,
                        onBack = {
                            if (isFullscreen) isFullscreen = false else onBack()
                        },
                        onToggleFullscreen = { isFullscreen = !isFullscreen },
                        onSelectStream = onSelectStream,
                        onSelectCaption = onSelectCaption,
                        onProgressUpdate = onProgressUpdate,
                        onStreamExhausted = onStreamExhausted,
                        onRefreshStream = onRetryStream,
                        nextEpisodeLabel = nextEp?.let { "S${it.first} E${it.second}" },
                        onNextEpisode = nextEp?.let { (se, ep) -> { onSelectEpisode(se, ep) } },
                        modifier = Modifier.fillMaxSize()
                    )
                }

                else -> {
                    AsyncImage(
                        model = item.backdropUrl.ifBlank { item.posterUrl },
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.55f)),
                        contentAlignment = Alignment.Center
                    ) {
                        if (state.isStreamLoading) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                CircularProgressIndicator(color = CinedorMagenta, strokeWidth = 3.dp)
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = "Cinedor Loading…",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = OnMediaText
                                )
                            }
                        } else if (item.source == "tmdb") {
                            // Not released yet: nothing to play, just a tag over the picture.
                            Text(
                                text = "COMING SOON",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Black, letterSpacing = 3.sp),
                                color = Color.White,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.5f))
                                    .padding(horizontal = 18.dp, vertical = 8.dp)
                            )
                        } else {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.padding(horizontal = 24.dp)
                            ) {
                                Text(
                                    text = state.streamError ?: "Tap retry to load stream",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = OnMediaText
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(Brush.horizontalGradient(CinedorGradientColors))
                                        .clickable(onClick = onRetryStream)
                                        .padding(horizontal = 18.dp, vertical = 10.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = OnAccent)
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Load Stream", style = MaterialTheme.typography.labelLarge, color = OnAccent)
                                    }
                                }
                            }
                        }
                    }

                    // Back chevron shown while stream is loading/unavailable (during playback, player overlay handles it & auto-hides cleanly)
                    IconButton(
                        onClick = {
                            if (isFullscreen) isFullscreen = false else onBack()
                        },
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(if (isFullscreen) 14.dp else 4.dp)
                            .size(48.dp)
                            .testTag("detail_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = if (isFullscreen) "Exit fullscreen" else "Back",
                            tint = Color.White
                        )
                    }
                }
            }
        }

        if (isFullscreen || PipState.inPip || miniMode) return@Column

        // Scrollable MovieBox Detail Body
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 28.dp)
        ) {
            item(key = "header_meta") {
                val detail: MediaDetail? = (state.detailState as? UiState.Success)?.data
                val displayItem = detail?.item ?: item

                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                    val seasonCount = detail?.seasons?.size ?: 0
                    val audioList = com.example.ui.components.AudioLangs.sorted(
                        detail?.audioLanguages.orEmpty().filter { it.isNotBlank() }
                            .map { com.example.ui.components.AudioLangs.canonical(it) }.distinct()
                    ) { it }
                    val adminCaption = remember(displayItem.title) {
                        com.example.data.remote.TitleEdits.caption(displayItem.title).ifBlank {
                            com.example.ui.components.RemoteConsole.config?.pinned
                                ?.firstOrNull { com.example.data.remote.TitleEdits.key(it.title) == com.example.data.remote.TitleEdits.key(displayItem.title) }
                                ?.caption.orEmpty()
                        }
                    }
                    val posterUrl = displayItem.posterUrl.ifBlank { item.posterUrl }.ifBlank { displayItem.backdropUrl }
                    val headerSynopsis = com.example.data.remote.TitleEdits.overview(displayItem.title)
                        .ifBlank { detail?.synopsis?.ifBlank { displayItem.description }.orEmpty() }
                        .ifBlank { displayItem.description }

                    // ---- Poster-tinted glass panel: the poster, blurred, glows through frosted glass ----
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(InfoCardShape)
                            .background(ObsidianSurfaceVariant)
                    ) {
                        if (posterUrl.isNotBlank()) {
                            AsyncImage(
                                model = posterUrl,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .matchParentSize()
                                    .blur(46.dp)
                                    .graphicsLayer { alpha = 0.55f; scaleX = 1.4f; scaleY = 1.4f }
                            )
                        }
                        Box(
                            Modifier
                                .matchParentSize()
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color.Black.copy(alpha = 0.18f), Color.Black.copy(alpha = 0.45f), Color.Black.copy(alpha = 0.62f))
                                    )
                                )
                                .glassSheen(1f)
                        )
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .glassRim(InfoCardShape)
                                .padding(14.dp)
                        ) {
                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                                Box(
                                    modifier = Modifier
                                        .width(108.dp)
                                        .height(158.dp)
                                        .shadow(18.dp, RoundedCornerShape(20.dp), ambientColor = Color.Black, spotColor = Color.Black)
                                        .clip(RoundedCornerShape(20.dp))
                                        .background(ObsidianSurfaceVariant)
                                ) {
                                    AsyncImage(
                                        model = posterUrl,
                                        contentDescription = displayItem.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    // glass reflection over the poster
                                    Box(Modifier.matchParentSize().glassSheen(0.9f).glassRim(RoundedCornerShape(20.dp)))
                                }
                                Spacer(modifier = Modifier.width(14.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    if (displayItem.genres.isNotEmpty()) {
                                        Text(
                                            text = displayItem.genres.filter { it.isNotBlank() }.take(3).joinToString("   ") { "#" + it.replace(" ", "") },
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, fontSize = 12.sp, letterSpacing = 0.3.sp),
                                            color = AccentBright,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Spacer(modifier = Modifier.height(6.dp))
                                    }
                                    Text(
                                        text = displayItem.title,
                                        style = MaterialTheme.typography.titleLarge.copy(
                                            fontWeight = FontWeight.Black,
                                            fontSize = 22.sp,
                                            lineHeight = 26.sp
                                        ),
                                        color = Color.White,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (adminCaption.isNotBlank()) {
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = adminCaption,
                                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                            color = AccentBright,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (audioList.isNotEmpty()) {
                                        Spacer(modifier = Modifier.height(10.dp))
                                        AudioStrip(audioList)
                                    }
                                }
                            }

                            // Stat bar: one liquid-glass strip split into cells.
                            val stats = buildList {
                                if (displayItem.rating.isNotBlank()) add(Triple(displayItem.rating, "Rating", true))
                                if (displayItem.year.isNotBlank()) add(Triple(displayItem.year, "Year", false))
                                if (seasonCount > 0) add(Triple("$seasonCount", if (seasonCount > 1) "Seasons" else "Season", false))
                                else if (detail?.durationText?.isNotBlank() == true) add(Triple(detail.durationText, "Length", false))
                                if (displayItem.country.isNotBlank()) add(Triple(displayItem.country, "Country", false))
                            }
                            if (stats.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(14.dp))
                                StatBar(stats)
                            }

                            if (headerSynopsis.isNotBlank()) {
                                Spacer(modifier = Modifier.height(12.dp))
                                // Story in an inset glass well with an accent quote line.
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(18.dp))
                                        .background(Color.Black.copy(alpha = 0.28f))
                                        .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(18.dp))
                                        .clickable { infoExpanded = !infoExpanded }
                                        .padding(12.dp)
                                ) {
                                    Box(
                                        Modifier
                                            .width(3.dp)
                                            .height(if (infoExpanded) 48.dp else 40.dp)
                                            .clip(CircleShape)
                                            .background(Brush.verticalGradient(listOf(AccentBright, Color.Transparent)))
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            text = headerSynopsis,
                                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.5.sp, lineHeight = 20.sp),
                                            color = Color.White.copy(alpha = 0.82f),
                                            maxLines = if (infoExpanded) Int.MAX_VALUE else 3,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.animateContentSize()
                                        )
                                        Spacer(Modifier.height(6.dp))
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = if (infoExpanded) "Less" else "Read more",
                                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, fontSize = 12.sp),
                                                color = AccentBright
                                            )
                                            Icon(
                                                imageVector = if (infoExpanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                                                contentDescription = null,
                                                tint = AccentBright,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // ---- Cast: glass capsules (photo + name + role), scroll sideways ----
                    AnimatedVisibility(visible = detail?.cast?.isNotEmpty() == true) {
                        if (detail != null && detail.cast.isNotEmpty()) {
                            val castList = detail.cast.distinctBy { it.id.ifBlank { it.name } }
                            Column(modifier = Modifier.fillMaxWidth().padding(top = 16.dp)) {
                                GlassSectionTitle("Cast", "${castList.size}", Modifier.padding(horizontal = 4.dp))
                                Spacer(modifier = Modifier.height(10.dp))
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(castList, key = { it.id.ifBlank { it.name } }) { member ->
                                        Row(
                                            modifier = Modifier
                                                .widthIn(max = 210.dp)
                                                .glassBubble(CircleShape)
                                                .clickable { onOpenStaff(member) }
                                                .padding(start = 4.dp, end = 14.dp, top = 4.dp, bottom = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(44.dp)
                                                    .clip(CircleShape)
                                                    .background(Brush.linearGradient(listOf(AccentBright, CinedorMagenta)))
                                                    .padding(2.dp)
                                                    .clip(CircleShape)
                                                    .background(ObsidianSurfaceVariant),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                if (member.avatarUrl.isNotBlank()) {
                                                    AsyncImage(
                                                        model = member.avatarUrl,
                                                        contentDescription = member.name,
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier.fillMaxSize()
                                                    )
                                                } else {
                                                    Text(
                                                        text = member.name.take(1).uppercase(),
                                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                                        color = TextPrimary
                                                    )
                                                }
                                            }
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Column {
                                                Text(
                                                    text = member.name,
                                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold, fontSize = 13.sp),
                                                    color = TextPrimary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                if (member.role.isNotBlank()) {
                                                    Text(
                                                        text = member.role,
                                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                                        color = TextMuted,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    com.example.ui.components.AniListStrip(displayItem)
                    if (displayItem.source == "tmdb") {
                        Spacer(modifier = Modifier.height(14.dp))
                        UpcomingReleaseBanner(
                            item = displayItem,
                            inList = isInWatchlist,
                            onToggleList = { onToggleWatchlist(displayItem) }
                        )
                    }
                    // Download, My List, Share and the watch options are one set of round buttons below.
                }
            }

            // Watch options (Language · Subtitle · Quality) and Season / Episode, all visible at once.
            if (item.source != "tmdb") item(key = "resources_section") {
                val detail: MediaDetail? = (state.detailState as? UiState.Success)?.data
                val seasons = detail?.seasons.orEmpty()
                val ctxForLock = androidx.compose.ui.platform.LocalContext.current
                val currentItem = detail?.item ?: item
                val baseTitle = splitTitleTag(currentItem.title).first
                val currentTag = splitTitleTag(currentItem.title).second
                val isOrigAudio: (com.example.data.model.StreamOption) -> Boolean = { o ->
                    val a = o.audioLanguage.lowercase()
                    a.isBlank() || "orig" in a || "japanese" in a || "korean" in a
                }
                // This title IS a dubbed version (e.g. "… [Hindi]") and its links carry no language of their own.
                val taggedOnly = currentTag.isNotBlank() && state.streams.none { !isOrigAudio(it) }
                fun langOf(o: com.example.data.model.StreamOption): String =
                    if (taggedOnly) com.example.ui.components.AudioLangs.canonical(currentTag)
                    else if (isOrigAudio(o)) "Original" else com.example.ui.components.AudioLangs.canonical(o.audioLanguage)
                val relatedVersions = detail?.related.orEmpty().filter { r ->
                    r.id != currentItem.id && splitTitleTag(r.title).first.equals(baseTitle, ignoreCase = true)
                }
                val playingLang = state.selectedStream?.let { langOf(it) }
                    ?: if (taggedOnly) com.example.ui.components.AudioLangs.canonical(currentTag) else "Original"

                // Language: each language once, in the order Original, Hindi, Tamil, Telugu, …
                val showAudio = com.example.ui.components.RemoteConsole.config?.audioDubsOn ?: true
                val languages = if (!showAudio) emptyList() else run {
                    val byName = LinkedHashMap<String, WatchChoice>()
                    state.streams.groupBy { langOf(it) }.forEach { (name, list) ->
                        byName.getOrPut(name) {
                            WatchChoice("l_$name", name, name == playingLang) {
                                val pick = list.firstOrNull { it.quality == state.selectedStream?.quality && it.url !in com.example.ui.components.SilentStreams.urls }
                                    ?: list.firstOrNull { it.url !in com.example.ui.components.SilentStreams.urls } ?: list.first()
                                if (pick.url != state.selectedStream?.url) onSelectStream(pick)
                            }
                        }
                    }
                    if (state.streams.isEmpty() && taggedOnly) {
                        val n = com.example.ui.components.AudioLangs.canonical(currentTag)
                        byName[n] = WatchChoice("l_$n", n, true) {}
                    }
                    relatedVersions.forEach { r ->
                        val tag = splitTitleTag(r.title).second
                        val name = if (tag.isBlank()) "Original" else com.example.ui.components.AudioLangs.canonical(tag)
                        if (name !in byName) byName[name] = WatchChoice("r_${r.id}", name, false) { onOpenRelated(r) }
                    }
                    com.example.ui.components.AudioLangs.sorted(byName.values.toList()) { it.label }
                }

                // Subtitle: Off + each subtitle language once (English first).
                val subtitles = if (state.captions.isEmpty()) emptyList() else buildList {
                    add(WatchChoice("off", "Off", state.selectedCaption == null) { onSelectCaption(null) })
                    state.captions
                        .distinctBy { it.label.trim().lowercase() }
                        .sortedWith(compareBy({ !(it.language.startsWith("en", true) || it.label.contains("english", true)) }, { it.label }))
                        .forEach { c ->
                            add(WatchChoice("c_${c.url.hashCode()}", c.label.ifBlank { c.language }, state.selectedCaption?.url == c.url) { onSelectCaption(c) })
                        }
                }

                // Quality: highest first (4K, 1080p, 720p, …), one chip each.
                val qualities = QualityLadder.choices(state.streams, state.selectedStream?.audioLanguage)
                    .sortedByDescending { it.step?.value ?: 0 }
                    .let { list ->
                        val selTitle = list.firstOrNull { it.stream.url == state.selectedStream?.url }?.title
                        list.distinctBy { it.title }.map { ch ->
                            val locked = com.example.ui.components.PremiumAccess.isLocked(ch.stream)
                            WatchChoice("q_${ch.title}", ch.title, ch.title == selTitle, locked) {
                                if (locked) com.example.ui.components.PremiumAccess.ask(ctxForLock)
                                else if (ch.stream.url != state.selectedStream?.url) onSelectStream(ch.stream)
                            }
                        }
                    }

                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                    WatchOptionsCard(
                        actions = listOf(
                            WatchAction(Icons.Rounded.Download, "Download", true, "detail_download_button") { downloadSheetOpen = true },
                            WatchAction(
                                if (isInWatchlist) Icons.Rounded.Check else Icons.AutoMirrored.Rounded.PlaylistAdd,
                                if (isInWatchlist) "In list" else "My List", isInWatchlist, "detail_watchlist_button"
                            ) { onToggleWatchlist(currentItem) },
                            WatchAction(Icons.Rounded.Share, ctxForLock.getString(R.string.share), false, "detail_share_button") {
                                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, "🎬 Watch \"${currentItem.title}\" free on Cinedor — movies, series & live sports in HD.\n\n📲 Download the app: https://cinedor.vercel.app")
                                }
                                ctxForLock.startActivity(Intent.createChooser(sendIntent, "Share via"))
                            }
                        ),
                        // Episode button: the chosen season's episodes, shown only when it's tapped.
                        episodes = (seasons.firstOrNull { it.seasonNumber == state.selectedSeason } ?: seasons.firstOrNull())
                            ?.episodes.orEmpty().map { ep ->
                                WatchChoice(
                                    key = "e_${ep.season}_${ep.episode}",
                                    label = ep.episode.toString().padStart(2, '0'),
                                    selected = ep.season == state.selectedSeason && ep.episode == state.selectedEpisode
                                ) { onSelectEpisode(ep.season, ep.episode) }
                            },
                        episodesTitle = (seasons.firstOrNull { it.seasonNumber == state.selectedSeason } ?: seasons.firstOrNull())
                            ?.let { "${it.title.ifBlank { "Season ${it.seasonNumber}" }} · ${it.episodes.size} episodes" } ?: "Episodes",
                        languages = languages,
                        subtitles = subtitles,
                        qualities = qualities,
                        languageTitle = com.example.ui.components.RemoteConsole.config?.audioDubsTitle?.ifBlank { null }
                            ?.takeIf { it.length <= 10 } ?: "Language",
                        seasons = seasons.filter { it.episodes.isNotEmpty() }.map { se ->
                            WatchChoice(
                                key = "se_${se.seasonNumber}",
                                label = se.title.ifBlank { "Season ${se.seasonNumber}" },
                                selected = se.seasonNumber == state.selectedSeason
                            ) { onSelectEpisode(se.seasonNumber, se.episodes.firstOrNull()?.episode ?: 1) }
                        }
                    )
                }
            }

            when (val detailState = state.detailState) {
                is UiState.Loading -> {
                    item(key = "detail_loading") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = CinedorMagenta, strokeWidth = 2.5.dp)
                        }
                    }
                }

                is UiState.Error -> {
                    item(key = "detail_error") {
                        ApiErrorOrKeyCard(
                            message = detailState.message,
                            isApiKeyMissing = detailState.isApiKeyMissing,
                            onRetry = onRetryDetail
                        )
                    }
                }

                is UiState.Success -> {
                    val detail = detailState.data

                    // Left-aligned MovieBox Tabs: "For you" (white underline) | "Comments(71)•"
                    item(key = "detail_tabs") {
                        Spacer(modifier = Modifier.height(14.dp))
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp),
                                horizontalArrangement = Arrangement.spacedBy(24.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(
                                    modifier = Modifier
                                        .clickable { selectedBottomTab = 0 }
                                        .padding(bottom = 2.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = "For you",
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontWeight = if (selectedBottomTab == 0) FontWeight.Bold else FontWeight.Medium,
                                            fontSize = 17.sp
                                        ),
                                        color = if (selectedBottomTab == 0) TextPrimary else TextSecondary
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Box(
                                        modifier = Modifier
                                            .width(54.dp)
                                            .height(3.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (selectedBottomTab == 0) CinedorMagenta else Color.Transparent
                                            )
                                    )
                                }

                            }
                            HorizontalDivider(color = ObsidianBorder.copy(alpha = 0.5f))
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                    }

                    if (selectedBottomTab == 0) {
                        if (detail.related.isEmpty()) {
                            item(key = "related_empty") {
                                Text(
                                    text = "No similar titles listed yet.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextMuted,
                                    modifier = Modifier.padding(16.dp)
                                )
                            }
                        } else {
                            items(detail.related.chunked(3)) { rowItems ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    rowItems.forEach { rel ->
                                        PosterCard(
                                            item = rel,
                                            onClick = { onOpenRelated(rel) },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    repeat(3 - rowItems.size) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    } else {
                        if (detail.comments.isEmpty()) {
                            item(key = "comments_empty") {
                                Text(
                                    text = "No viewer comments yet for this title.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextMuted,
                                    modifier = Modifier.padding(16.dp)
                                )
                            }
                        } else {
                            items(detail.comments.distinctBy { it.id }, key = { it.id }) { comment ->
                                CommentCard(comment = comment)
                            }
                        }
                    }
                }
            }
        }
    }

    if (staffState != null) {
        ModalBottomSheet(
            onDismissRequest = onCloseStaff,
            containerColor = ObsidianSurface,
            contentColor = TextPrimary
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                when (staffState) {
                    is UiState.Loading -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 32.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = CinedorMagenta)
                        }
                    }

                    is UiState.Error -> {
                        Text(
                            text = staffState.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                            modifier = Modifier.padding(vertical = 20.dp)
                        )
                    }

                    is UiState.Success -> {
                        val staff = staffState.data
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(CircleShape)
                                    .background(ObsidianCard),
                                contentAlignment = Alignment.Center
                            ) {
                                if (staff.member.avatarUrl.isNotBlank()) {
                                    AsyncImage(
                                        model = staff.member.avatarUrl,
                                        contentDescription = staff.member.name,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Text(
                                        text = staff.member.name.take(2).uppercase(),
                                        style = MaterialTheme.typography.titleMedium,
                                        color = TextSecondary
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = staff.member.name,
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = TextPrimary
                                )
                                if (staff.member.role.isNotBlank()) {
                                    Text(
                                        text = staff.member.role,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = CinedorMagenta
                                    )
                                }
                            }
                        }

                        if (staff.bio.isNotBlank()) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = staff.bio,
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = "Known For",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = TextPrimary
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        if (staff.works.isEmpty()) {
                            Text(
                                text = "No filmography titles found yet.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextMuted,
                                modifier = Modifier.padding(bottom = 16.dp)
                            )
                        } else {
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                contentPadding = PaddingValues(bottom = 16.dp)
                            ) {
                                items(staff.works.take(12), key = { "${it.source}:${it.id}:${it.title}" }) { work ->
                                    PosterCard(
                                        item = work,
                                        onClick = {
                                            onCloseStaff()
                                            onOpenRelated(work)
                                        },
                                        modifier = Modifier.width(114.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** One action as its own glass button: a coloured icon, the name, and what it is set to now. */
@Composable
internal fun DetailActionTile(
    modifier: Modifier,
    icon: ImageVector,
    title: String,
    value: String,
    active: Boolean,
    testTag: String,
    primary: Boolean = false,
    onClick: () -> Unit
) {
    // Small pill. Download (primary) is solid red; the others are dark glass, and one that's
    // switched on gets a soft red tint with a red rim instead of shouting in full red.
    val shape = RoundedCornerShape(16.dp)
    val red = AccentBright // follows the app colour theme the user picked
    Row(
        modifier = modifier
            .height(48.dp)
            .clip(shape)
            .then(
                when {
                    primary -> Modifier.glassAccent(shape)
                    active -> Modifier.background(red.copy(alpha = 0.16f)).border(1.2.dp, red.copy(alpha = 0.85f), shape)
                    else -> Modifier
                        .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.09f), Color.White.copy(alpha = 0.04f))))
                        .border(1.dp, Color.White.copy(alpha = 0.10f), shape)
                }
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            icon, contentDescription = title,
            tint = when { primary -> Color.White; active -> red; else -> Color.White.copy(alpha = 0.92f) },
            modifier = Modifier.size(19.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp, lineHeight = 14.sp),
                color = Color.White,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Text(
                value,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, lineHeight = 12.sp),
                color = when { primary -> Color.White.copy(alpha = 0.82f); active -> red.copy(alpha = 0.9f); else -> Color.White.copy(alpha = 0.5f) },
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
    }
}

internal class DetailBarItem(
    val icon: ImageVector,
    val title: String,
    val value: String,
    val active: Boolean,
    val testTag: String,
    val onClick: () -> Unit
)

/** The big Download button (app theme colour). */
@Composable
internal fun DetailDownloadButton(onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .glassAccent(shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp)
            .testTag("detail_download_button"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(Icons.Rounded.Download, contentDescription = null, tint = Color.White, modifier = Modifier.size(21.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Text("Download", color = Color.White, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, fontSize = 15.sp))
        Text("  ·  Watch offline", color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp))
    }
}

/** One slim glass bar; each part is a button: icon, name and its current setting. */
@Composable
internal fun DetailActionBar(items: List<DetailBarItem>) {
    val shape = RoundedCornerShape(18.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(66.dp)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.085f), Color.White.copy(alpha = 0.035f))))
            .border(1.dp, Color.White.copy(alpha = 0.09f), shape),
        verticalAlignment = Alignment.CenterVertically
    ) {
        items.forEachIndexed { i, it ->
            if (i > 0) Box(Modifier.width(1.dp).height(30.dp).background(Color.White.copy(alpha = 0.08f)))
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clickable(onClick = it.onClick)
                    .testTag(it.testTag),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(it.icon, contentDescription = it.title, tint = if (it.active) AccentBright else Color.White.copy(alpha = 0.92f), modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    it.title, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = if (it.active) AccentBright else Color.White,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold, fontSize = 11.sp, lineHeight = 13.sp)
                )
                Text(
                    it.value, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = if (it.active) AccentBright.copy(alpha = 0.8f) else Color.White.copy(alpha = 0.45f),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp, lineHeight = 11.sp),
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
        }
    }
}

@Composable
internal fun MovieBoxActionPill(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    // Round glass button with the label underneath (like a big icon frame). The main action
    // (Download) and anything switched on are coloured glass.
    Column(
        modifier = modifier
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp)
            .testTag(testTag),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(54.dp)
                .then(
                    if (active) Modifier.shadow(10.dp, CircleShape, ambientColor = CinedorMagenta, spotColor = CinedorMagenta).glassAccent(CircleShape)
                    else Modifier.glassBubble(CircleShape)
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (active) Color.White else TextPrimary,
                modifier = Modifier.size(24.dp)
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold, fontSize = 11.sp, letterSpacing = 0.sp),
            color = TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun CommentCard(comment: CommentItem) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = Color.Transparent,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .glassFill(RoundedCornerShape(16.dp), 0.32f).glassRim(RoundedCornerShape(16.dp))
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = comment.author,
                    style = MaterialTheme.typography.labelLarge,
                    color = TextPrimary
                )
                if (comment.timeText.isNotBlank()) {
                    Text(
                        text = comment.timeText,
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted
                    )
                }
            }
            Spacer(modifier = Modifier.height(5.dp))
            Text(
                text = comment.text,
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )
        }
    }
}


@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun DetailMetaChips(rating: String, chips: List<String>) {
    androidx.compose.foundation.layout.FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (rating.isNotBlank()) {
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Brush.verticalGradient(listOf(CinemaGold.copy(alpha = 0.30f), CinemaGold.copy(alpha = 0.12f))))
                    .glassSheen(0.8f)
                    .border(1.dp, CinemaGold.copy(alpha = 0.55f), CircleShape)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Star, contentDescription = null, tint = CinemaGold, modifier = Modifier.size(13.dp))
                Spacer(modifier = Modifier.width(3.dp))
                Text(
                    text = rating,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, fontSize = 12.sp),
                    color = TextPrimary
                )
            }
        }
        chips.forEach { c ->
            Box(
                modifier = Modifier
                    .glassBubble(CircleShape)
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    text = c,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold, fontSize = 12.sp),
                    color = TextPrimary,
                    maxLines = 1
                )
            }
        }
    }
}


/** A tidy selector card: coloured icon tile, small caption, the current choice in bold, and an arrow. */
@Composable
private fun OptionSelectorButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    value: String,
    onClick: () -> Unit,
    expanded: Boolean = false,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .glassFill(RoundedCornerShape(18.dp), 0.1f)
            .glassRim(RoundedCornerShape(18.dp), 0.6f)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.size(36.dp).glassAccent(RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center
        ) { Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(19.dp)) }
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = TextSecondary, fontSize = 11.5.sp, maxLines = 1)
            Text(value, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(
            if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
            contentDescription = null, tint = TextSecondary, modifier = Modifier.size(20.dp)
        )
    }
}

private val InfoCardShape = RoundedCornerShape(28.dp)

/** Section heading inside a glass card: a glowing accent bar, the name, and a small count pill. */
@Composable
private fun GlassSectionTitle(title: String, count: String, modifier: Modifier = Modifier) {
    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .width(4.dp)
                .height(18.dp)
                .clip(CircleShape)
                .background(Brush.verticalGradient(listOf(AccentBright, CinedorMagenta)))
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold, fontSize = 16.sp),
            color = TextPrimary
        )
        if (count.isNotBlank()) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = count,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 11.sp),
                color = TextSecondary,
                modifier = Modifier.glassBubble(CircleShape).padding(horizontal = 8.dp, vertical = 2.dp)
            )
        }
    }
}

/** Rating · Year · Seasons · Country in one liquid-glass strip, split by hairlines. */
@Composable
private fun StatBar(stats: List<Triple<String, String, Boolean>>) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(androidx.compose.foundation.layout.IntrinsicSize.Min)
            .glassBubble(RoundedCornerShape(18.dp))
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        stats.forEachIndexed { i, (value, label, star) ->
            if (i > 0) Box(Modifier.width(1.dp).fillMaxHeight().padding(vertical = 4.dp).background(Color.White.copy(alpha = 0.16f)))
            Column(
                modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (star) {
                        Icon(Icons.Rounded.Star, contentDescription = null, tint = CinemaGold, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(3.dp))
                    }
                    Text(
                        text = value,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold, fontSize = 15.sp),
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp, letterSpacing = 0.4.sp),
                    color = Color.White.copy(alpha = 0.55f),
                    maxLines = 1
                )
            }
        }
    }
}

/** Audio languages: a small headphone icon then the languages as tiny outlined tags. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun AudioStrip(langs: List<String>) {
    androidx.compose.foundation.layout.FlowRow(
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
        itemVerticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Rounded.Headphones, contentDescription = "Audio", tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(16.dp))
        langs.take(4).forEach { l ->
            Text(
                text = l,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold, fontSize = 11.sp),
                color = Color.White,
                maxLines = 1,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.White.copy(alpha = 0.10f))
                    .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 7.dp, vertical = 2.dp)
            )
        }
    }
}

/** Genres as small accent-tinted glass pills. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun GenrePills(genres: List<String>) {
    androidx.compose.foundation.layout.FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        genres.forEach { g ->
            Text(
                text = g,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold, fontSize = 12.sp),
                color = AccentBright,
                maxLines = 1,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(CinedorMagenta.copy(alpha = 0.14f))
                    .glassSheen(0.6f)
                    .border(1.dp, CinedorMagenta.copy(alpha = 0.45f), CircleShape)
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }
    }
}

/** A solid card with a liquid-glass finish: near-opaque frosted fill, top sheen and bright rim. */
private fun Modifier.solidGlassCard(shape: androidx.compose.ui.graphics.Shape): Modifier =
    this.glassFill(shape, 0.32f).glassRim(shape)

/** Quality list as a glass bottom sheet: one tile per quality and link, with a glowing badge. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun QualitySheet(
    choices: List<QualityLadder.Choice>,
    selectedUrl: String?,
    onPick: (com.example.data.model.StreamOption) -> Unit,
    onDismiss: () -> Unit
) {
    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF141017),
        shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
        dragHandle = {
            Box(Modifier.padding(top = 10.dp, bottom = 6.dp).size(42.dp, 5.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.25f)))
        }
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .glassSheen(0.5f)
                .padding(start = 16.dp, end = 16.dp, bottom = 28.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(42.dp).glassAccent(RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.HighQuality, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Video quality", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 19.sp)
                    Text("${choices.size} options · tap one to switch", color = Color.White.copy(alpha = 0.55f), fontSize = 12.5.sp)
                }
            }
            Spacer(Modifier.height(16.dp))
            Column(
                Modifier.fillMaxWidth()
                    .glassFill(RoundedCornerShape(24.dp), 0.0f)
                    .glassRim(RoundedCornerShape(24.dp), 0.7f)
                    .padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                choices.forEach { c ->
                    val sel = c.stream.url == selectedUrl
                    val badge = c.badge ?: "AUTO"
                    val badgeColors = when (badge.uppercase()) {
                        "4K" -> listOf(Color(0xFFFFD166), Color(0xFFFF9F1C))
                        "FHD" -> listOf(Color(0xFFA78BFA), Color(0xFF6D28D9))
                        "HD" -> listOf(Color(0xFF60A5FA), Color(0xFF1D4ED8))
                        "SD" -> listOf(Color(0xFF9CA3AF), Color(0xFF4B5563))
                        else -> listOf(Color(0xFF4ADE80), Color(0xFF15803D))
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (sel) Modifier.clip(RoundedCornerShape(18.dp))
                                    .background(Brush.horizontalGradient(listOf(CinedorMagenta.copy(alpha = 0.32f), CinedorMagenta.copy(alpha = 0.10f))))
                                    .border(1.dp, Brush.horizontalGradient(listOf(CinedorMagenta, CinedorMagenta.copy(alpha = 0.3f))), RoundedCornerShape(18.dp))
                                else Modifier.clip(RoundedCornerShape(18.dp)).background(Color.White.copy(alpha = 0.04f))
                            )
                            .clickable { onPick(c.stream) }
                            .padding(horizontal = 12.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            Modifier.size(width = 52.dp, height = 34.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .background(Brush.verticalGradient(badgeColors))
                                .glassSheen(1.2f)
                                .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.6f), Color.White.copy(alpha = 0.05f))), RoundedCornerShape(11.dp)),
                            contentAlignment = Alignment.Center
                        ) { Text(badge, color = Color.White, fontWeight = FontWeight.Black, fontSize = 12.sp) }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(c.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.5.sp)
                            Text(
                                if (com.example.ui.components.PremiumAccess.isLocked(c.stream)) "🔒 Premium"
                                else listOf(c.serverText, c.stream.format.uppercase()).filter { it.isNotBlank() }.joinToString(" · "),
                                color = Color.White.copy(alpha = 0.55f), fontSize = 12.sp
                            )
                        }
                        if (sel) {
                            Row(
                                Modifier.glassAccent(CircleShape).padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Playing", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                            }
                        } else {
                            Box(Modifier.size(22.dp).clip(CircleShape).border(1.5.dp, Color.White.copy(alpha = 0.25f), CircleShape))
                        }
                    }
                }
            }
        }
    }
}


/** Coming Soon: when the title comes out ("RELEASES ON 16 December 2026") and a live countdown. */
@Composable
private fun UpcomingReleaseBanner(item: MediaItem, inList: Boolean, onToggleList: () -> Unit) {
    val whenMs = remember(item.detailPath) { com.example.data.remote.TmdbUpcoming.releaseMillis(item) }
    var now by remember { androidx.compose.runtime.mutableLongStateOf(System.currentTimeMillis()) }
    androidx.compose.runtime.LaunchedEffect(whenMs) {
        while (true) { now = System.currentTimeMillis(); kotlinx.coroutines.delay(30_000) }
    }
    val dateText = remember(whenMs) {
        whenMs?.let { java.text.SimpleDateFormat("d MMMM yyyy", java.util.Locale.US).format(java.util.Date(it)) } ?: item.releaseDate
    }
    val left = whenMs?.let { it - now }
    val shape = RoundedCornerShape(20.dp)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Row(
            modifier = Modifier.weight(1f).clip(shape).background(ObsidianSurfaceVariant)
                .border(1.dp, CinedorMagenta.copy(alpha = 0.35f), shape).padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    if (left != null && left <= 0) "RELEASED ON" else "RELEASES ON",
                    color = TextMuted, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp
                )
                Text(dateText.ifBlank { "Date to be announced" }, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
            }
            if (left != null && left > 0) {
                val days = left / 86_400_000L
                val hours = (left / 3_600_000L) % 24
                val mins = (left / 60_000L) % 60
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        if (days > 0) "${days}d ${hours}h" else "${hours}h ${mins}m",
                        color = CinedorMagenta, fontSize = 22.sp, fontWeight = FontWeight.Black
                    )
                    Text(if (days > 0) "to go" else "left", color = TextMuted, fontSize = 10.5.sp)
                }
            }
        }
        Spacer(Modifier.width(10.dp))
        Box(
            modifier = Modifier.size(54.dp).clip(CircleShape).background(ObsidianSurfaceVariant)
                .border(1.dp, Color.White.copy(alpha = 0.18f), CircleShape).clickable(onClick = onToggleList),
            contentAlignment = Alignment.Center
        ) {
            Icon(if (inList) Icons.Rounded.Check else Icons.Rounded.Add, contentDescription = "Add to list", tint = TextPrimary)
        }
    }
}
