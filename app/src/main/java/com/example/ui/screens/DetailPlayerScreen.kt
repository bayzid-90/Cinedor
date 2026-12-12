package com.example.ui.screens

import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.blur
import com.example.ui.components.glassAccent
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.SkipNext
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
import androidx.compose.runtime.produceState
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
    onFetchEpisodeStreams: suspend (MediaItem, Int, Int) -> Pair<List<StreamOption>, List<CaptionTrack>> = { _, _, _ -> emptyList<StreamOption>() to emptyList() },
    /** Every copy of the title (each dub, both servers), for the Dub button. */
    onFindVersions: suspend (MediaItem) -> List<MediaItem> = { listOf(it) },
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
    var dubSheetOpen by remember { mutableStateOf(false) }
    // The episode whose own download sheet is open (download button on an episode card).
    var episodeDownload by remember { mutableStateOf<com.example.data.model.EpisodeInfo?>(null) }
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
        val dlItem = dlDetail?.item ?: item
        val dlPoster = dlItem.posterUrl.ifBlank { item.posterUrl }
        val dlSeasons = dlDetail?.seasons.orEmpty().filter { it.episodes.isNotEmpty() }
        if (dlSeasons.isNotEmpty()) {
            com.example.ui.components.EpisodeDownloadSheet(
                title = dlItem.title,
                posterUrl = dlPoster,
                seasons = dlSeasons,
                currentSeason = state.selectedSeason,
                currentEpisode = state.selectedEpisode,
                streams = state.streams,
                captions = state.captions,
                fetch = { se, ep -> onFetchEpisodeStreams(dlItem, se, ep) },
                onDismiss = { downloadSheetOpen = false }
            )
        } else {
            // Shows what is already loaded at once and asks both servers again, so the qualities
            // are listed even when the video itself didn't start.
            com.example.ui.components.SingleEpisodeDownloadSheet(
                title = dlItem.title,
                posterUrl = dlPoster,
                season = 0,
                episode = 0,
                episodeName = "",
                known = if (state.streams.isNotEmpty()) state.streams to state.captions else null,
                fetch = { _, _ -> onFetchEpisodeStreams(dlItem, 0, 0) },
                onDismiss = { downloadSheetOpen = false }
            )
        }
    }

    episodeDownload?.let { ep ->
        val dlDetail: MediaDetail? = (state.detailState as? UiState.Success)?.data
        val dlItem = dlDetail?.item ?: item
        val playing = ep.season == state.selectedSeason && ep.episode == state.selectedEpisode
        com.example.ui.components.SingleEpisodeDownloadSheet(
            title = dlItem.title,
            posterUrl = dlItem.posterUrl.ifBlank { item.posterUrl },
            season = ep.season,
            episode = ep.episode,
            episodeName = ep.title,
            known = if (playing && state.streams.isNotEmpty()) state.streams to state.captions else null,
            fetch = { se, e -> onFetchEpisodeStreams(dlItem, se, e) },
            onDismiss = { episodeDownload = null }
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

                Column(modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 4.dp)) {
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
                    val headerSynopsis = com.example.data.remote.TitleEdits.overview(displayItem.title)
                        .ifBlank { detail?.synopsis?.ifBlank { displayItem.description }.orEmpty() }
                        .ifBlank { displayItem.description }

                    // Top: poster on the left; name, small glass chips and genres beside it.
                    Row(verticalAlignment = Alignment.Top) {
                        val posterShape = RoundedCornerShape(14.dp)
                        Box(
                            modifier = Modifier
                                .width(84.dp)
                                .height(120.dp)
                                .shadow(14.dp, posterShape)
                                .glassBubble(posterShape)
                        ) {
                            val poster = displayItem.posterUrl.ifBlank { item.posterUrl }.ifBlank { displayItem.backdropUrl }
                            if (poster.isNotBlank()) AsyncImage(
                                model = poster,
                                contentDescription = displayItem.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize().clip(posterShape)
                            )
                        }
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = displayItem.title,
                                style = MaterialTheme.typography.headlineSmall.copy(
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 18.sp,
                                    lineHeight = 22.sp
                                ),
                                color = TextPrimary,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (adminCaption.isNotBlank()) {
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = adminCaption,
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = AccentBright,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(modifier = Modifier.height(7.dp))
                            val tagLang = splitTitleTag(displayItem.title).second
                            InfoChips(
                                rating = com.example.ui.components.rememberRating(displayItem),
                                parts = buildList {
                                    val langs = audioList.ifEmpty { if (tagLang.isNotBlank()) listOf(com.example.ui.components.AudioLangs.canonical(tagLang)) else emptyList() }
                                    addAll(langs.take(4))
                                    if (displayItem.year.isNotBlank()) add(displayItem.year)
                                    if (seasonCount > 0) add("$seasonCount Season${if (seasonCount > 1) "s" else ""}")
                                    else if (detail?.durationText?.isNotBlank() == true) add(detail.durationText)
                                }
                            )
                            if (displayItem.genres.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(9.dp))
                                Text(
                                    text = displayItem.genres.filter { it.isNotBlank() }.take(3).joinToString("  •  "),
                                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.5.sp, fontWeight = FontWeight.Medium),
                                    color = AccentBright,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    // Big Play / Next button, then round Download and My List buttons.
                    Spacer(modifier = Modifier.height(14.dp))
                    val seasonsSorted = detail?.seasons.orEmpty().filter { it.episodes.isNotEmpty() }.sortedBy { it.seasonNumber }
                    val nextEp = run {
                        val cur = seasonsSorted.firstOrNull { it.seasonNumber == state.selectedSeason }
                        cur?.episodes?.filter { it.episode > state.selectedEpisode }?.minByOrNull { it.episode }
                            ?: seasonsSorted.firstOrNull { it.seasonNumber > state.selectedSeason }?.episodes?.minByOrNull { it.episode }
                    }
                    val ctxShare = LocalContext.current
                    // Play lives in the video player; this button picks the dub / copy instead.
                    val versions by produceState(
                        initialValue = com.example.data.remote.TitleVersions.of(displayItem),
                        displayItem.id, displayItem.title
                    ) { value = runCatching { onFindVersions(displayItem) }.getOrDefault(value) }
                    val currentLang = com.example.data.remote.TitleVersions.languageOf(displayItem.title)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val pillShape = RoundedCornerShape(26.dp)
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                                .shadow(16.dp, pillShape, ambientColor = AccentBright, spotColor = AccentBright)
                                .glassAccent(pillShape)
                                .clickable { dubSheetOpen = true }
                                .padding(horizontal = 16.dp)
                                .testTag("detail_dub_button"),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Translate, contentDescription = null, tint = Color.White, modifier = Modifier.size(21.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = currentLang,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold, fontSize = 16.sp),
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (versions.size > 1) {
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    "${versions.size}",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, fontSize = 12.sp),
                                    color = Color.White,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(Color.White.copy(alpha = 0.22f))
                                        .padding(horizontal = 7.dp, vertical = 1.dp)
                                )
                            }
                            Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
                        }
                        if (dubSheetOpen) {
                            DubSheet(
                                versions = versions,
                                current = displayItem,
                                onPick = { v ->
                                    dubSheetOpen = false
                                    if (v.id != displayItem.id || v.source != displayItem.source) onOpenRelated(v)
                                },
                                onDismiss = { dubSheetOpen = false }
                            )
                        }
                        if (displayItem.source != "tmdb") {
                            Spacer(modifier = Modifier.width(10.dp))
                            RoundGlassButton(Icons.Rounded.Download, "Download", false, "detail_download_button") { downloadSheetOpen = true }
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        RoundGlassButton(
                            if (isInWatchlist) Icons.Rounded.Check else Icons.Rounded.Add,
                            if (isInWatchlist) "In my list" else "Add to my list",
                            isInWatchlist,
                            "detail_watchlist_button"
                        ) { onToggleWatchlist(displayItem) }
                        Spacer(modifier = Modifier.width(10.dp))
                        RoundGlassButton(Icons.Rounded.Share, "Share", false, "detail_share_button") {
                            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, "🎬 Watch \"${displayItem.title}\" free on Cinedor — movies, series & live sports in HD.\n\n📲 Download the app: https://cinedor.vercel.app")
                            }
                            ctxShare.startActivity(Intent.createChooser(sendIntent, "Share via"))
                        }
                    }

                    // Story: three lines, "Show more" opens it all.
                    if (headerSynopsis.isNotBlank()) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = headerSynopsis,
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 21.sp),
                            color = TextPrimary.copy(alpha = 0.9f),
                            maxLines = if (infoExpanded) Int.MAX_VALUE else 3,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateContentSize()
                                .clickable(
                                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                                    indication = null
                                ) { infoExpanded = !infoExpanded }
                        )
                        Text(
                            text = if (infoExpanded) "Show less" else "Show more",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold, fontSize = 14.sp),
                            color = AccentBright,
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .clickable { infoExpanded = !infoExpanded }
                                .padding(vertical = 4.dp)
                        )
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

            // Language, Subtitle and Quality are chosen in the video player itself (no buttons here).

            // Seasons & Episodes, then Cast.
            item(key = "episodes_cast") {
                val detail: MediaDetail? = (state.detailState as? UiState.Success)?.data
                val displayItem = detail?.item ?: item
                val seasonsSorted = detail?.seasons.orEmpty().filter { it.episodes.isNotEmpty() }.sortedBy { it.seasonNumber }
                Column(modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp)) {
                    // Seasons & Episodes: season pills and episode cards (series only).
                    if (seasonsSorted.isNotEmpty()) {
                        val shownSeason = seasonsSorted.firstOrNull { it.seasonNumber == state.selectedSeason } ?: seasonsSorted.first()
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            DetailSectionTitle("Seasons & Episodes")
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "${shownSeason.episodes.size} Episodes",
                                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.5.sp, fontWeight = FontWeight.Medium),
                                color = TextSecondary
                            )
                        }
                        if (seasonsSorted.size > 1) {
                            Spacer(modifier = Modifier.height(12.dp))
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(seasonsSorted, key = { it.seasonNumber }) { se ->
                                    val sel = se.seasonNumber == shownSeason.seasonNumber
                                    Row(
                                        modifier = Modifier
                                            .height(34.dp)
                                            .then(if (sel) Modifier.glassAccent(CircleShape) else Modifier.glassBubble(CircleShape))
                                            .clickable { if (!sel) onSelectEpisode(se.seasonNumber, se.episodes.minOf { it.episode }) }
                                            .padding(horizontal = 14.dp)
                                            .testTag("season_pill_${se.seasonNumber}"),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = se.title.ifBlank { "Season ${se.seasonNumber}" },
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = if (sel) FontWeight.ExtraBold else FontWeight.SemiBold, fontSize = 13.sp),
                                            color = if (sel) Color.White else TextPrimary,
                                            maxLines = 1
                                        )
                                        Spacer(modifier = Modifier.width(7.dp))
                                        Text(
                                            text = se.episodes.size.toString(),
                                            style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.5.sp),
                                            color = if (sel) Color.White.copy(alpha = 0.8f) else TextSecondary
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        val eps = shownSeason.episodes.sortedBy { it.episode }
                        val shownEps = if (allEpisodesExpanded || eps.size <= 8) eps else {
                            val head = eps.take(8)
                            val cur = eps.firstOrNull { it.episode == state.selectedEpisode && it.season == state.selectedSeason }
                            if (cur != null && cur !in head) head + cur else head
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            shownEps.forEach { ep ->
                                EpisodeGlassCard(
                                    episode = ep,
                                    fallbackImage = displayItem.backdropUrl.ifBlank { displayItem.posterUrl },
                                    selected = ep.season == state.selectedSeason && ep.episode == state.selectedEpisode,
                                    onClick = { onSelectEpisode(ep.season, ep.episode) },
                                    onDownload = { episodeDownload = ep }
                                )
                            }
                        }
                        if (eps.size > 8) {
                            Text(
                                text = if (allEpisodesExpanded) "Show less" else "Show all ${eps.size} episodes",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold, fontSize = 14.sp),
                                color = AccentBright,
                                modifier = Modifier
                                    .padding(top = 8.dp)
                                    .clip(CircleShape)
                                    .clickable { allEpisodesExpanded = !allEpisodesExpanded }
                                    .padding(vertical = 6.dp, horizontal = 4.dp)
                            )
                        }
                    }

                    // Cast: round photos with the name and role underneath.
                    AnimatedVisibility(visible = detail?.cast?.isNotEmpty() == true) {
                        if (detail != null && detail.cast.isNotEmpty()) {
                            val castList = detail.cast.distinctBy { it.id.ifBlank { it.name } }
                            Column(modifier = Modifier.fillMaxWidth().padding(top = 22.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    DetailSectionTitle("Cast")
                                    Spacer(modifier = Modifier.weight(1f))
                                    Text(
                                        text = "${castList.size}",
                                        style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp),
                                        color = TextSecondary
                                    )
                                }
                                Spacer(modifier = Modifier.height(12.dp))
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                    items(castList, key = { it.id.ifBlank { it.name } }) { member ->
                                        Column(
                                            modifier = Modifier
                                                .width(68.dp)
                                                .clip(RoundedCornerShape(14.dp))
                                                .clickable { onOpenStaff(member) },
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(58.dp)
                                                    .glassBubble(CircleShape),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                if (member.avatarUrl.isNotBlank()) {
                                                    AsyncImage(
                                                        model = member.avatarUrl,
                                                        contentDescription = member.name,
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier.fillMaxSize().padding(2.dp).clip(CircleShape)
                                                    )
                                                } else {
                                                    Icon(Icons.Rounded.Person, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(34.dp))
                                                }
                                            }
                                            Spacer(modifier = Modifier.height(7.dp))
                                            Text(
                                                text = member.name,
                                                style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                                                color = TextPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (member.role.isNotBlank()) {
                                                Text(
                                                    text = member.role,
                                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                                                    color = TextSecondary,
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

/** "★ 8.3  2023 · 2 Seasons · UK" on one line, then small outlined glass badges (HD, 3 Audio). */
/** Small glass chips: ★ rating, languages, year, seasons or length. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InfoChips(rating: String, parts: List<String>) {
    val shape = RoundedCornerShape(10.dp)
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        val r = rating.trim().toDoubleOrNull()?.takeIf { it > 0 }
        if (r != null) {
            Row(
                modifier = Modifier.glassBubble(shape).padding(horizontal = 7.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Star, contentDescription = null, tint = Color(0xFFFFC94D), modifier = Modifier.size(12.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = String.format(java.util.Locale.US, "%.1f", r),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold, fontSize = 11.5.sp),
                    color = TextPrimary
                )
            }
        }
        parts.filter { it.isNotBlank() }.distinct().forEach { p ->
            Text(
                text = p,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold, fontSize = 11.5.sp),
                color = TextPrimary.copy(alpha = 0.92f),
                maxLines = 1,
                modifier = Modifier.glassBubble(shape).padding(horizontal = 7.dp, vertical = 3.dp)
            )
        }
    }
}

/** Round glass button (Download, My List, Share) beside the big Play button. */
@Composable
private fun RoundGlassButton(icon: ImageVector, label: String, active: Boolean, tag: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(50.dp)
            .then(if (active) Modifier.glassAccent(CircleShape) else Modifier.glassBubble(CircleShape))
            .clickable(onClick = onClick)
            .testTag(tag),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = label, tint = if (active) Color.White else TextPrimary, modifier = Modifier.size(23.dp))
    }
}

/** Section title with a short accent bar in front. */
@Composable
private fun DetailSectionTitle(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(width = 3.dp, height = 16.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(AccentBright)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold, fontSize = 15.sp),
            color = TextPrimary
        )
    }
}

/** Every copy of the title: each dub on each server, one line each; the open one is ticked. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DubSheet(versions: List<MediaItem>, current: MediaItem, onPick: (MediaItem) -> Unit, onDismiss: () -> Unit) {
    val tv = com.example.data.remote.TitleVersions
    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color.Transparent,
        dragHandle = null
    ) {
        val shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        Column(
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(com.example.ui.theme.ThemeState.current.surface.copy(alpha = 0.95f))
                .glassRim(shape)
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 10.dp)
        ) {
            Box(
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .size(44.dp, 5.dp)
                    .clip(CircleShape)
                    .background(AccentBright.copy(alpha = 0.7f))
            )
            Spacer(Modifier.height(14.dp))
            Text("Dub & version", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold, fontSize = 21.sp), color = TextPrimary)
            Text(
                if (versions.size > 1) "${versions.size} copies of this title" else "Only this copy for now",
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                color = TextSecondary
            )
            Spacer(Modifier.height(12.dp))
            versions.forEach { v ->
                val sel = v.id == current.id && v.source == current.source
                val rowShape = RoundedCornerShape(18.dp)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .clip(rowShape)
                        .background(if (sel) AccentBright.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.05f))
                        .border(1.dp, if (sel) AccentBright else Color.White.copy(alpha = 0.10f), rowShape)
                        .clickable { onPick(v) }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AsyncImage(
                        model = v.posterUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(width = 38.dp, height = 56.dp).clip(RoundedCornerShape(8.dp)).background(Color.White.copy(alpha = 0.06f))
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            tv.languageOf(v.title),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, fontSize = 16.sp),
                            color = if (sel) AccentBright else TextPrimary
                        )
                        Text(
                            listOf("Server ${tv.serverOf(v)}", v.year).filter { it.isNotBlank() }.joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                            color = TextSecondary
                        )
                    }
                    if (sel) Icon(Icons.Rounded.Check, contentDescription = "Open now", tint = AccentBright, modifier = Modifier.size(22.dp))
                }
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}

/** One episode: picture on the left, number, name and length on the right, in a glass card. */
@Composable
private fun EpisodeGlassCard(
    episode: com.example.data.model.EpisodeInfo,
    fallbackImage: String,
    selected: Boolean,
    onClick: () -> Unit,
    onDownload: (() -> Unit)? = null
) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .glassFill(shape, if (selected) 0.30f else 0.20f)
            .glassRim(shape, if (selected) 1f else 0.6f)
            .then(if (selected) Modifier.border(1.5.dp, AccentBright.copy(alpha = 0.85f), shape) else Modifier)
            .clip(shape)
            .clickable(onClick = onClick)
            .padding(6.dp)
            .testTag("episode_card_${episode.season}_${episode.episode}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val thumbShape = RoundedCornerShape(14.dp)
        Box(
            modifier = Modifier
                .width(104.dp)
                .height(60.dp)
                .clip(thumbShape)
                .glassBubble(thumbShape)
        ) {
            val img = episode.thumbnailUrl.ifBlank { fallbackImage }
            if (img.isNotBlank()) AsyncImage(
                model = img,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(26.dp)
                    .glassBubble(CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    if (selected) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(15.dp)
                )
            }
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Episode ${episode.episode}",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, fontSize = 11.sp),
                color = AccentBright
            )
            val name = episode.title.takeUnless { it.isBlank() || it.equals("Episode ${episode.episode}", true) }
            if (name != null) {
                Text(
                    text = name,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, fontSize = 13.sp),
                    color = TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.height(3.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (selected) {
                    Text(
                        text = "Now playing",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 11.5.sp),
                        color = AccentBright
                    )
                    if (episode.durationText.isNotBlank()) Spacer(modifier = Modifier.width(8.dp))
                }
                if (episode.durationText.isNotBlank()) Text(
                    text = episode.durationText,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp),
                    color = TextSecondary
                )
            }
        }
        if (onDownload != null) {
            Spacer(modifier = Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .glassBubble(CircleShape)
                    .clickable(onClick = onDownload)
                    .testTag("episode_download_${episode.season}_${episode.episode}"),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Download, contentDescription = "Download episode ${episode.episode}", tint = TextPrimary, modifier = Modifier.size(20.dp))
            }
            Spacer(modifier = Modifier.width(4.dp))
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun MetaLine(rating: String, parts: List<String>, badges: List<String>) {
    androidx.compose.foundation.layout.FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        itemVerticalAlignment = Alignment.CenterVertically
    ) {
        if (rating.isNotBlank()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Star, contentDescription = null, tint = CinemaGold, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(3.dp))
                Text(rating, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold, fontSize = 14.sp), color = TextPrimary)
            }
        }
        if (parts.isNotEmpty()) {
            Text(
                parts.joinToString("  ·  "),
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium, fontSize = 14.sp),
                color = TextSecondary,
                maxLines = 1
            )
        }
        badges.forEach { b ->
            Text(
                b,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 10.5.sp),
                color = TextPrimary,
                modifier = Modifier
                    .glassBubble(RoundedCornerShape(6.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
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
