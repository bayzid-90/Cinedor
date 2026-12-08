package com.example.ui.screens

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

                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                    // Poster + title + info chips
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Box(
                            modifier = Modifier
                                .width(92.dp)
                                .height(134.dp)
                                .shadow(6.dp, RoundedCornerShape(14.dp))
                                .clip(RoundedCornerShape(14.dp))
                                .background(ObsidianSurfaceVariant)
                        ) {
                            AsyncImage(
                                model = displayItem.posterUrl.ifBlank { item.posterUrl }.ifBlank { displayItem.backdropUrl },
                                contentDescription = displayItem.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = displayItem.title,
                                style = MaterialTheme.typography.titleLarge.copy(
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 19.sp,
                                    lineHeight = 23.sp
                                ),
                                color = TextPrimary,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                            // Caption line written in the Admin app for this title.
                            val adminCaption = remember(displayItem.title) {
                                com.example.data.remote.TitleEdits.caption(displayItem.title).ifBlank {
                                    com.example.ui.components.RemoteConsole.config?.pinned
                                        ?.firstOrNull { com.example.data.remote.TitleEdits.key(it.title) == com.example.data.remote.TitleEdits.key(displayItem.title) }
                                        ?.caption.orEmpty()
                                }
                            }
                            if (adminCaption.isNotBlank()) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = adminCaption,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = com.example.ui.theme.CinedorMagenta,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            val seasonCount = detail?.seasons?.size ?: 0
                            DetailMetaChips(
                                rating = displayItem.rating,
                                chips = buildList {
                                    if (displayItem.year.isNotBlank()) add(displayItem.year)
                                    if (displayItem.country.isNotBlank()) add(displayItem.country)
                                    if (seasonCount > 0) {
                                        add("$seasonCount Season${if (seasonCount > 1) "s" else ""}")
                                    } else if (detail?.durationText?.isNotBlank() == true) {
                                        add(detail.durationText)
                                    }
                                    detail?.audioLanguages.orEmpty().filter { it.isNotBlank() }.take(3).forEach { add(it) }
                                }
                            )
                            if (displayItem.genres.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = displayItem.genres.filter { it.isNotBlank() }.take(4).joinToString("  •  "),
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold, fontSize = 13.sp),
                                    color = CinedorMagenta,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    // Synopsis with Show more / less
                    val headerSynopsis = com.example.data.remote.TitleEdits.overview(displayItem.title)
                        .ifBlank { detail?.synopsis?.ifBlank { displayItem.description }.orEmpty() }
                        .ifBlank { displayItem.description }
                    if (headerSynopsis.isNotBlank()) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = headerSynopsis,
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 20.sp),
                            color = TextSecondary,
                            maxLines = if (infoExpanded) Int.MAX_VALUE else 3,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (infoExpanded) "Show less" else "Show more",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = CinedorMagenta,
                            modifier = Modifier
                                .padding(top = 4.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { infoExpanded = !infoExpanded }
                                .padding(vertical = 2.dp)
                        )
                    }

                    // Expandable Info Drawer (Synopsis + Cast, hidden by default just like MovieBox!)
                    // Cast & stars: always shown (tap a face to see their other titles)
                    AnimatedVisibility(visible = detail?.cast?.isNotEmpty() == true) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 12.dp)
                        ) {
                            if (detail != null && detail.cast.isNotEmpty()) {
                                Text(
                                    text = "Cast",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold, fontSize = 15.sp),
                                    color = TextPrimary
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    items(detail.cast.distinctBy { it.id.ifBlank { it.name } }, key = { it.id.ifBlank { it.name } }) { member ->
                                        Column(
                                            modifier = Modifier
                                                .width(76.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .clickable { onOpenStaff(member) }
                                                .padding(vertical = 4.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(62.dp)
                                                    .clip(CircleShape)
                                                    .border(2.dp, CinedorMagenta.copy(alpha = 0.5f), CircleShape)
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
                                                        text = member.name.take(2).uppercase(),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = TextSecondary
                                                    )
                                                }
                                            }
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Text(
                                                text = member.name,
                                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                                                color = TextPrimary,
                                                maxLines = 2,
                                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (member.role.isNotBlank()) {
                                                Text(
                                                    text = member.role,
                                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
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

                    if (displayItem.source == "tmdb") {
                        Spacer(modifier = Modifier.height(14.dp))
                        UpcomingReleaseBanner(
                            item = displayItem,
                            inList = isInWatchlist,
                            onToggleList = { onToggleWatchlist(displayItem) }
                        )
                    }
                    // Exact MovieBox Horizontal Rounded Action Pills Row
                    Spacer(modifier = Modifier.height(12.dp))
                    if (displayItem.source != "tmdb") {
                        // Every action is its own button: Download, My List, Share, Audio, Quality, Subtitles.
                        val audioValue = state.selectedStream?.audioLanguage?.ifBlank { null } ?: "Original"
                        val qualityValue = if (state.streams.isEmpty()) "Loading…" else
                            QualityLadder.choices(state.streams, state.selectedStream?.audioLanguage)
                                .firstOrNull { it.stream.url == state.selectedStream?.url }?.title?.ifBlank { null } ?: "Auto"
                        // Same round buttons as before, one for each: Download, My List, Share, Audio, Quality, Subtitles.
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            MovieBoxActionPill(Icons.Rounded.Download, "Download", true, { downloadSheetOpen = true }, "detail_download_button", Modifier.weight(1f))
                            MovieBoxActionPill(
                                if (isInWatchlist) Icons.Rounded.Check else Icons.AutoMirrored.Rounded.PlaylistAdd,
                                if (isInWatchlist) "In list" else "My List", isInWatchlist,
                                { onToggleWatchlist(displayItem) }, "detail_watchlist_button", Modifier.weight(1f)
                            )
                            MovieBoxActionPill(Icons.Rounded.Share, stringResource(R.string.share), false, {
                                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, "🎬 Watch \"${displayItem.title}\" free on Cinedor — movies, series & live sports in HD.\n\n📲 Download the app: https://cinedor.vercel.app")
                                }
                                context.startActivity(Intent.createChooser(sendIntent, "Share via"))
                            }, "detail_share_button", Modifier.weight(1f))
                            MovieBoxActionPill(Icons.Rounded.Translate, audioValue.takeIf { it != "Original" } ?: "Audio", audioOpen,
                                { audioOpen = !audioOpen }, "detail_audio_button", Modifier.weight(1f))
                            MovieBoxActionPill(Icons.Rounded.HighQuality, qualityValue.takeIf { it != "Auto" && it != "Loading…" } ?: "Quality", false,
                                { if (state.streams.isNotEmpty()) qualityOpen = true }, "detail_quality_button", Modifier.weight(1f))
                            if (state.captions.isNotEmpty()) MovieBoxActionPill(Icons.Rounded.ClosedCaption,
                                if (state.selectedCaption != null) "CC on" else "Subtitles", state.selectedCaption != null,
                                { subtitlesExpanded = !subtitlesExpanded }, "detail_subtitles_toggle", Modifier.weight(1f))
                        }
                    }
                }
            }

            // MovieBox "Resources" Section (Quality/Audio dropdown + Season dropdown + Subtitles + Episode Squares!)
            if (item.source != "tmdb") item(key = "resources_section") {
                val detail: MediaDetail? = (state.detailState as? UiState.Success)?.data
                val seasons = detail?.seasons.orEmpty()
                val currentSeason = seasons.firstOrNull { it.seasonNumber == state.selectedSeason }
                    ?: seasons.firstOrNull()

                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                  // The Audio list and subtitle chips open here, under the buttons (the card only shows while open).
                  Column(
                      modifier = Modifier
                          .fillMaxWidth()
                          .then(
                              if (audioOpen || (subtitlesExpanded && state.captions.isNotEmpty()))
                                  Modifier.solidGlassCard(RoundedCornerShape(24.dp)).padding(12.dp)
                              else Modifier
                          )
                  ) {
                    androidx.compose.animation.AnimatedVisibility(visible = audioOpen) {
                        Column {
                    // SUB / DUB switch + dub language chips
                    run {
                        val currentItem = detail?.item ?: item
                        val baseTitle = splitTitleTag(currentItem.title).first
                        val currentTag = splitTitleTag(currentItem.title).second
                        val isOrigAudio: (com.example.data.model.StreamOption) -> Boolean = { o ->
                            val a = o.audioLanguage.lowercase()
                            a.isBlank() || "orig" in a || "japanese" in a || "korean" in a
                        }
                        val origStreams = state.streams.filter(isOrigAudio)
                        val dubStreams = state.streams.filterNot(isOrigAudio)
                        val dubLangs = dubStreams.map { it.audioLanguage }.filter { it.isNotBlank() }.distinct()
                        val relatedVersions = detail?.related.orEmpty().filter { r ->
                            r.id != currentItem.id && splitTitleTag(r.title).first.equals(baseTitle, ignoreCase = true)
                        }
                        val relatedDubs = relatedVersions.filter { splitTitleTag(it.title).second.isNotBlank() }
                        val relatedOriginal = relatedVersions.firstOrNull { splitTitleTag(it.title).second.isBlank() }
                        val canSub = state.captions.isNotEmpty() || origStreams.isNotEmpty() || relatedOriginal != null
                        val canDub = dubStreams.isNotEmpty() || relatedDubs.isNotEmpty() || currentTag.isNotBlank()
                        if (canSub || canDub) {
                            val selectedIsDub = (state.selectedStream?.let { !isOrigAudio(it) } == true) ||
                                (currentTag.isNotBlank() && dubStreams.isEmpty() && origStreams.size == state.streams.size && state.selectedStream != null && relatedOriginal != null)
                            val dubMode = selectedIsDub || (currentTag.isNotBlank() && dubStreams.isEmpty())
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 12.dp)
                                    .glassFill(CircleShape, 0.1f)
                                    .glassRim(CircleShape, 0.7f)
                                    .padding(4.dp)
                            ) {
                                listOf(false, true).forEach { dub ->
                                    val enabled = if (dub) canDub else canSub
                                    val sel = dub == dubMode
                                    Row(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(38.dp)
                                            .then(if (sel) Modifier.glassAccent(CircleShape) else Modifier.clip(CircleShape))
                                            .clickable(enabled = enabled && !sel) {
                                                if (dub) {
                                                    val target = dubStreams.firstOrNull { it.quality == state.selectedStream?.quality }
                                                        ?: dubStreams.firstOrNull()
                                                    if (target != null) onSelectStream(target)
                                                    else relatedDubs.firstOrNull()?.let { onOpenRelated(it) }
                                                } else {
                                                    val target = origStreams.firstOrNull { it.quality == state.selectedStream?.quality }
                                                        ?: origStreams.firstOrNull()
                                                    if (currentTag.isNotBlank() && relatedOriginal != null && dubStreams.isEmpty()) {
                                                        onOpenRelated(relatedOriginal)
                                                    } else {
                                                        if (target != null && target.url != state.selectedStream?.url) onSelectStream(target)
                                                        if (state.selectedCaption == null && state.captions.isNotEmpty()) {
                                                            val cc = state.captions.firstOrNull {
                                                                it.language.startsWith("en", ignoreCase = true) ||
                                                                    it.label.contains("english", ignoreCase = true)
                                                            } ?: state.captions.first()
                                                            onSelectCaption(cc)
                                                        }
                                                    }
                                                }
                                            }
                                            .padding(horizontal = 18.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center
                                    ) {
                                        Icon(
                                            imageVector = if (dub) Icons.Rounded.RecordVoiceOver else Icons.Rounded.ClosedCaption,
                                            contentDescription = null,
                                            tint = when {
                                                sel -> Color.White
                                                enabled -> TextPrimary
                                                else -> TextMuted
                                            },
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = if (dub) "Dubbed" else "Subtitles",
                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Black, fontSize = 13.sp),
                                            color = when {
                                                sel -> Color.White
                                                enabled -> TextPrimary
                                                else -> TextMuted
                                            }
                                        )
                                    }
                                }
                            }
                            // Audio & Dubs: original audio, every dubbed audio track of this title and
                            // other dubbed versions of the same title (can be turned off from the Console).
                            val audioCfg = com.example.ui.components.RemoteConsole.config
                            val showAudioSection = audioCfg?.audioDubsOn ?: true
                            data class AudioOpt(val key: String, val name: String, val note: String, val selected: Boolean, val onPick: () -> Unit)
                            val audioOpts = buildList {
                                if (origStreams.isNotEmpty() || relatedOriginal != null) {
                                    add(
                                        AudioOpt(
                                            key = "orig",
                                            name = "Original",
                                            note = if (state.captions.isNotEmpty()) "${state.captions.size} subtitles" else "Original audio",
                                            selected = !dubMode,
                                            onPick = {
                                                if (currentTag.isNotBlank() && relatedOriginal != null && dubStreams.isEmpty()) onOpenRelated(relatedOriginal)
                                                else {
                                                    val t = origStreams.firstOrNull { it.quality == state.selectedStream?.quality } ?: origStreams.firstOrNull()
                                                    if (t != null && t.url != state.selectedStream?.url) onSelectStream(t)
                                                }
                                            }
                                        )
                                    )
                                }
                                if (currentTag.isNotBlank() && dubStreams.isEmpty()) {
                                    add(AudioOpt("cur_$currentTag", currentTag, "Dubbed · playing", true) {})
                                }
                                dubLangs.forEach { lang ->
                                    add(
                                        AudioOpt(
                                            key = "dl_$lang",
                                            name = lang,
                                            note = "Dubbed audio",
                                            selected = state.selectedStream?.audioLanguage == lang,
                                            onPick = {
                                                val t = dubStreams.filter { it.audioLanguage == lang }
                                                val pick = t.firstOrNull { it.quality == state.selectedStream?.quality } ?: t.firstOrNull()
                                                if (pick != null) onSelectStream(pick)
                                            }
                                        )
                                    )
                                }
                                relatedDubs.forEach { r ->
                                    add(AudioOpt("rd_${r.id}", splitTitleTag(r.title).second, "Dubbed version", false) { onOpenRelated(r) })
                                }
                            }.distinctBy { it.name.lowercase() }
                            if (showAudioSection && audioOpts.size > 1) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(bottom = 8.dp)
                                ) {
                                    Icon(Icons.Rounded.RecordVoiceOver, contentDescription = null, tint = CinedorMagenta, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        audioCfg?.audioDubsTitle?.ifBlank { null } ?: "Audio & Dubs",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold, fontSize = 15.sp),
                                        color = TextPrimary
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        "${audioOpts.size} languages",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextMuted
                                    )
                                }
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(bottom = 12.dp)
                                ) {
                                  audioOpts.chunked(2).forEach { pair ->
                                   Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    pair.forEach { opt ->
                                        Row(
                                            modifier = Modifier
                                                .weight(1f)
                                                .then(
                                                    if (opt.selected) Modifier.glassAccent(RoundedCornerShape(16.dp))
                                                    else Modifier.glassFill(RoundedCornerShape(16.dp), 0.12f).glassRim(RoundedCornerShape(16.dp), 0.6f)
                                                )
                                                .clickable(enabled = !opt.selected) { opt.onPick() }
                                                .padding(start = 8.dp, end = 14.dp, top = 8.dp, bottom = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(30.dp)
                                                    .clip(CircleShape)
                                                    .background(if (opt.selected) Color.White.copy(alpha = 0.22f) else CinetorRedSoft),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    opt.name.filter { it.isLetter() }.take(2).uppercase().ifBlank { "♪" },
                                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Black, fontSize = 11.sp),
                                                    color = if (opt.selected) Color.White else CinedorMagenta
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Column {
                                                Text(
                                                    opt.name,
                                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold, fontSize = 13.sp),
                                                    color = if (opt.selected) Color.White else TextPrimary,
                                                    maxLines = 1
                                                )
                                                Text(
                                                    opt.note,
                                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                                    color = if (opt.selected) Color.White.copy(alpha = 0.85f) else TextMuted,
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                    }
                                    if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
                                   }
                                  }
                                }
                            }
                        }
                    }

                        }
                    }

                    // Quality: one compact selector; all resolutions and servers in its list.
                    if (state.streams.isNotEmpty()) {
                        val ctxForLock = androidx.compose.ui.platform.LocalContext.current
                        val choices = QualityLadder.choices(state.streams, state.selectedStream?.audioLanguage)
                        Box {
                            if (qualityOpen) QualitySheet(
                                choices = choices,
                                selectedUrl = state.selectedStream?.url,
                                onPick = { st ->
                                    qualityOpen = false
                                    if (com.example.ui.components.PremiumAccess.isLocked(st)) com.example.ui.components.PremiumAccess.ask(ctxForLock)
                                    else if (st.url != state.selectedStream?.url) onSelectStream(st)
                                },
                                onDismiss = { qualityOpen = false }
                            )
                        }
                    }

                    // Expandable Subtitles Pill Strip
                    AnimatedVisibility(visible = subtitlesExpanded && state.captions.isNotEmpty()) {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(top = 10.dp)
                        ) {
                            item {
                                FilterChip(
                                    selected = state.selectedCaption == null,
                                    onClick = { onSelectCaption(null) },
                                    label = { Text("Off", style = MaterialTheme.typography.labelMedium) }
                                )
                            }
                            items(state.captions.distinctBy { it.url }, key = { it.url }) { track ->
                                FilterChip(
                                    selected = state.selectedCaption?.url == track.url,
                                    onClick = { onSelectCaption(track) },
                                    label = { Text(track.label, style = MaterialTheme.typography.labelMedium) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = CinedorTintedSurface,
                                        selectedLabelColor = CinedorMagenta,
                                        containerColor = ObsidianCard,
                                        labelColor = TextSecondary
                                    )
                                )
                            }
                        }
                    }

                  }

                  // Episodes: season picker, episode numbers and the full list, in one glass card.
                  if (currentSeason != null && currentSeason.episodes.isNotEmpty()) {
                  Spacer(modifier = Modifier.height(12.dp))
                  Column(
                      modifier = Modifier
                          .fillMaxWidth()
                          .solidGlassCard(RoundedCornerShape(24.dp))
                          .padding(12.dp)
                  ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            modifier = Modifier.size(6.dp, 18.dp).clip(RoundedCornerShape(3.dp))
                                .background(Brush.verticalGradient(listOf(AccentBright, CinedorMagenta)))
                        )
                        Text("Episodes", fontWeight = FontWeight.Bold, fontSize = 17.sp, color = TextPrimary)
                        Text("${currentSeason.title} · ${currentSeason.episodes.size} episodes", fontSize = 12.sp, color = TextMuted, maxLines = 1)
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    // Season picker: every season as a glass chip in one swipeable row (no dropdown).
                    if (seasons.size > 1 && currentSeason != null) {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(bottom = 10.dp)
                        ) {
                            items(seasons, key = { "season_" + it.seasonNumber }) { se ->
                                val sel = se.seasonNumber == currentSeason.seasonNumber
                                val shape = RoundedCornerShape(16.dp)
                                Column(
                                    modifier = Modifier
                                        .then(if (sel) Modifier.glassAccent(shape) else Modifier.glassFill(shape, 0.12f).glassRim(shape, 0.6f))
                                        .clickable(enabled = !sel) {
                                            val firstEp = se.episodes.firstOrNull()?.episode ?: 1
                                            onSelectEpisode(se.seasonNumber, firstEp)
                                        }
                                        .padding(horizontal = 16.dp, vertical = 8.dp)
                                        .testTag("season_chip_${se.seasonNumber}"),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = se.title.ifBlank { "Season ${se.seasonNumber}" },
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold, fontSize = 13.5.sp),
                                        color = if (sel) Color.White else TextPrimary,
                                        maxLines = 1
                                    )
                                    Text(
                                        text = "${se.episodes.size} episodes",
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                        color = if (sel) Color.White.copy(alpha = 0.85f) else TextMuted,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }

                    // Exact MovieBox Square Episode Row ("All" | "01" | "02" | "03"...) + Expandable Full Episode Grid
                    run {
                        Spacer(modifier = Modifier.height(4.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            item {
                                Box(
                                    modifier = Modifier
                                        .size(width = 54.dp, height = 48.dp)
                                        .glassFill(RoundedCornerShape(14.dp), 0.12f)
                                        .glassRim(RoundedCornerShape(14.dp), 0.6f)
                                        .then(
                                            if (allEpisodesExpanded) {
                                                Modifier.border(
                                                    1.dp,
                                                    CinedorMagenta.copy(alpha = 0.55f),
                                                    RoundedCornerShape(8.dp)
                                                )
                                            } else {
                                                Modifier
                                            }
                                        )
                                        .clickable { allEpisodesExpanded = !allEpisodesExpanded }
                                        .testTag("episodes_all_toggle"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = if (allEpisodesExpanded) "Hide" else "All",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (allEpisodesExpanded) CinedorMagenta else TextPrimary
                                    )
                                }
                            }
                            items(currentSeason.episodes, key = { "${it.season}_${it.episode}" }) { ep ->
                                val selected = state.selectedSeason == ep.season && state.selectedEpisode == ep.episode
                                Box(
                                    modifier = Modifier
                                        .size(width = 54.dp, height = 48.dp)
                                        .then(
                                            if (selected) Modifier.glassAccent(RoundedCornerShape(14.dp))
                                            else Modifier.glassFill(RoundedCornerShape(14.dp), 0.12f).glassRim(RoundedCornerShape(14.dp), 0.6f)
                                        )
                                        .clickable { onSelectEpisode(ep.season, ep.episode) }
                                        .testTag("episode_chip_${ep.season}_${ep.episode}"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = ep.episode.toString().padStart(2, '0'),
                                        style = MaterialTheme.typography.titleSmall.copy(
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                        ),
                                        color = if (selected) Color.White else TextPrimary
                                    )
                                }
                            }
                        }

                        AnimatedVisibility(visible = allEpisodesExpanded) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 10.dp)
                                    .glassFill(RoundedCornerShape(18.dp), 0.08f)
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "${currentSeason.title} • ${currentSeason.episodes.size} Episodes",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = TextSecondary
                                )
                                currentSeason.episodes.chunked(6).forEach { rowEps ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        rowEps.forEach { ep ->
                                            val selected = state.selectedSeason == ep.season && state.selectedEpisode == ep.episode
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(44.dp)
                                                    .then(
                                                        if (selected) Modifier.glassAccent(RoundedCornerShape(12.dp))
                                                        else Modifier.glassBubble(RoundedCornerShape(12.dp))
                                                    )
                                                    .clickable {
                                                        onSelectEpisode(ep.season, ep.episode)
                                                        allEpisodesExpanded = false
                                                    },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = ep.episode.toString().padStart(2, '0'),
                                                    style = MaterialTheme.typography.labelLarge.copy(
                                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                                    ),
                                                    color = if (selected) Color.White else TextPrimary
                                                )
                                            }
                                        }
                                        repeat(6 - rowEps.size) {
                                            Spacer(modifier = Modifier.weight(1f))
                                        }
                                    }
                                }
                            }
                        }
                    }
                  }
                  }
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
                .size(50.dp)
                .then(if (active) Modifier.glassAccent(CircleShape) else Modifier.glassFill(CircleShape, 0.28f).glassRim(CircleShape)),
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
        color = ObsidianCard,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .border(1.dp, ObsidianBorder, RoundedCornerShape(16.dp))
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
                    .glassBubble(RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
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
                    .glassBubble(RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp)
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
