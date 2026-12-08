package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.ContentKind
import com.example.data.model.MediaItem
import com.example.data.model.kind
import com.example.data.remote.AniInfo
import com.example.data.remote.AniList
import com.example.ui.theme.TextPrimary

/**
 * AniList facts on an anime page: score, episodes, airing status, next episode, studio.
 * Shows nothing for non-anime titles or when AniList has no exact match.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AniListStrip(item: MediaItem, modifier: Modifier = Modifier) {
    val isAnime = item.source == "anilist" || item.kind == ContentKind.ANIME
    val info by produceState<AniInfo?>(null, item.title, isAnime) {
        value = if (isAnime) runCatching { AniList.find(item.title) }.getOrNull() else null
    }
    val a = info ?: return
    val tags = buildList {
        a.score?.let { add("★ ${"%.1f".format(it / 10f)} AniList") }
        a.statusLabel.takeIf { it.isNotBlank() }?.let { add(it) }
        a.episodes?.let { add("$it episodes") }
        val secs = a.nextInSeconds
        if (a.nextEpisode != null && secs != null) {
            val d = secs / 86400
            val h = (secs % 86400) / 3600
            add("Ep ${a.nextEpisode} in " + if (d > 0) "${d}d ${h}h" else "${h}h")
        }
        a.studio.takeIf { it.isNotBlank() }?.let { add(it) }
    }
    if (tags.isEmpty()) return
    Spacer(Modifier.height(10.dp))
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        tags.forEachIndexed { i, t ->
            Text(
                text = t,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = if (i == 0) FontWeight.Bold else FontWeight.Medium),
                color = TextPrimary,
                modifier = Modifier
                    .then(if (i == 0) Modifier.glassAccent(CircleShape) else Modifier.glassFill(CircleShape, 0.14f).glassRim(CircleShape, 0.7f))
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            )
        }
    }
}
