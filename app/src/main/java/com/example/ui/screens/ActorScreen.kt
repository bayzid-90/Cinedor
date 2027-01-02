package com.example.ui.screens

import com.example.ui.components.silk
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import com.example.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.model.CastMember
import com.example.data.model.MediaItem
import com.example.data.model.isSeriesLike
import com.example.data.remote.AddedTime
import com.example.data.remote.Person
import com.example.data.remote.PersonPage
import com.example.ui.components.glassAccent
import com.example.ui.theme.CinetorRed
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceVariant
import com.example.ui.theme.OnAccent
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.CancellationException

@Composable
private fun PersonPhoto(url: String, name: String, shape: Shape, modifier: Modifier) {
    Box(modifier.clip(shape).background(ObsidianSurfaceVariant), contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.Person, contentDescription = null, tint = TextMuted, modifier = Modifier.size(30.dp))
        // Faces sit in the upper part of these photos.
        if (url.isNotBlank()) AsyncImage(url, contentDescription = name, contentScale = ContentScale.Crop, alignment = BiasAlignment(0f, -0.7f), modifier = Modifier.fillMaxSize())
    }
}

/** An actor in the search results. */
@Composable
fun ActorRow(person: Person, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 6.dp).testTag("actor_${person.id}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PersonPhoto(person.photo, person.name, CircleShape, Modifier.size(62.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            androidx.compose.material3.Text(person.name, color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("Actor", color = TextSecondary, fontSize = 12.5.sp)
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(22.dp))
    }
}

/** An actor's page: photo, name, birthday, and every film under its year. */
@Composable
fun ActorScreen(
    member: CastMember,
    load: suspend (CastMember) -> PersonPage,
    onOpenFilm: (MediaItem) -> Unit,
    onBack: () -> Unit,
    grid: LazyGridState = rememberLazyGridState()
) {
    var page by remember(member) { mutableStateOf<PersonPage?>(null) }
    var failed by remember(member) { mutableStateOf(false) }
    var attempt by remember(member) { mutableIntStateOf(0) }
    LaunchedEffect(member, attempt) {
        failed = false
        try { page = load(member) } catch (e: CancellationException) { throw e } catch (e: Exception) { failed = true }
    }
    var kind by rememberSaveable(member.id, member.name) { mutableStateOf("All") }
    var newestFirst by rememberSaveable(member.id, member.name) { mutableStateOf(true) }
    val films = page?.films.orEmpty()
    val years = remember(films, kind, newestFirst) { filmYears(films, kind, newestFirst) }
    val who = page?.person

    val again = com.example.ui.components.rememberRefresher(member) { page = load(member); failed = false }
    OverPage(who?.name ?: member.name, "actor_screen", onBack) {
        com.example.ui.components.PullRefresh(again, Modifier.fillMaxSize()) {
        LazyVerticalGrid(
            state = grid,
            columns = GridCells.Adaptive(106.dp),
            modifier = Modifier.fillMaxSize().testTag("actor_films"),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 120.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "who", span = { GridItemSpan(maxLineSpan) }) {
                Column(Modifier.silk()) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        PersonPhoto(who?.photo?.ifBlank { null } ?: member.avatarUrl, member.name, RoundedCornerShape(16.dp), Modifier.size(width = 108.dp, height = 150.dp))
                        Spacer(Modifier.width(16.dp))
                        Column {
                            androidx.compose.material3.Text(who?.name ?: member.name, color = TextPrimary, fontSize = 23.sp, lineHeight = 27.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Spacer(Modifier.height(6.dp))
                            listOf("Actor", AddedTime.day(who?.born.orEmpty()).let { if (it.isBlank()) "" else "Born $it" }, who?.place.orEmpty())
                                .filter { it.isNotBlank() }.forEach { Text(it, color = TextSecondary, fontSize = 13.sp, lineHeight = 20.sp, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                        }
                    }
                    if (films.isNotEmpty()) Row(
                        Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically
                    ) {
                        for (k in listOf("All", "Movies", "Series")) PageChip(k, k == kind) { kind = k }
                        Spacer(Modifier.weight(1f))
                        Row(Modifier.clip(CircleShape).clickable { newestFirst = !newestFirst }.padding(start = 6.dp, top = 8.dp, bottom = 8.dp).testTag("actor_order"), verticalAlignment = Alignment.CenterVertically) {
                            Text(if (newestFirst) "Newest first" else "Oldest first", color = TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                            Icon(if (newestFirst) Icons.Rounded.KeyboardArrowDown else Icons.Rounded.KeyboardArrowUp, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(17.dp))
                        }
                    }
                }
            }
            years.forEach { (year, titles) -> posterSection(year, titles, onOpenFilm) }
            if (years.isEmpty()) item(key = "end", span = { GridItemSpan(maxLineSpan) }) {
                Box(Modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) {
                    when {
                        failed -> Text(
                            "Couldn't load. Tap to try again", color = TextPrimary, fontSize = 13.sp,
                            modifier = Modifier.clip(CircleShape).clickable { attempt++ }.padding(12.dp).testTag("actor_retry")
                        )
                        page == null -> CircularProgressIndicator(color = CinetorRed, strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
                        else -> Text("Nothing here yet", color = TextSecondary, fontSize = 13.sp)
                    }
                }
            }
        }
        }
    }
}

/** Films under their year. */
internal fun filmYears(films: List<MediaItem>, kind: String, newestFirst: Boolean): List<Pair<String, List<MediaItem>>> {
    val list = films.filter { kind == "All" || it.isSeriesLike == (kind == "Series") }.distinctBy { "${it.source}:${it.id}" }
        .sortedByDescending { it.releaseDate.takeIf { d -> d.length >= 10 } ?: it.year.take(4) }
    return (if (newestFirst) list else list.reversed()).groupBy { it.year.take(4).ifBlank { "Other" } }.toList()
}

/** Looking for an actor's film on the servers, and what to say when none has it. */
sealed interface FilmLookup {
    val film: MediaItem
    data class Searching(override val film: MediaItem) : FilmLookup
    data class Missing(override val film: MediaItem) : FilmLookup
}

@Composable
fun FilmLookupSheet(state: FilmLookup, onClose: () -> Unit) {
    val film = state.film
    androidx.activity.compose.BackHandler(onBack = onClose)
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)).pointerInput(Unit) { detectTapGestures { onClose() } }.testTag("film_sheet"),
        contentAlignment = Alignment.BottomCenter
    ) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)).background(ObsidianSurface)
                .pointerInput(Unit) { detectTapGestures {} }.navigationBarsPadding().padding(horizontal = 18.dp, vertical = 12.dp)
        ) {
            Box(Modifier.align(Alignment.CenterHorizontally).size(width = 38.dp, height = 4.dp).clip(CircleShape).background(TextMuted.copy(alpha = 0.5f)))
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                AsyncImage(film.posterUrl, contentDescription = film.title, contentScale = ContentScale.Crop,
                    modifier = Modifier.size(width = 92.dp, height = 138.dp).clip(RoundedCornerShape(12.dp)).background(ObsidianSurfaceVariant))
                Spacer(Modifier.width(16.dp))
                Column {
                    androidx.compose.material3.Text(film.title, color = TextPrimary, fontSize = 19.sp, lineHeight = 23.sp, fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    Text(AddedTime.day(film.releaseDate).ifBlank { film.year }, color = TextSecondary, fontSize = 13.sp)
                    Spacer(Modifier.height(12.dp))
                    if (state is FilmLookup.Searching) Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(color = CinetorRed, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(10.dp))
                        Text("Looking for it…", color = TextSecondary, fontSize = 14.sp)
                    } else {
                        Text("Not available yet", color = CinetorRed, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        Text(if (film.isSeriesLike) "This series is not on Cinedor right now." else "This movie is not on Cinedor right now.", color = TextSecondary, fontSize = 13.sp)
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
            Box(Modifier.fillMaxWidth().height(46.dp).glassAccent(CircleShape).clickable(onClick = onClose).testTag("film_sheet_close"), contentAlignment = Alignment.Center) {
                Text(if (state is FilmLookup.Searching) "Cancel" else "OK", color = OnAccent, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}
