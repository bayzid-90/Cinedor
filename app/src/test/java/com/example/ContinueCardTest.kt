package com.example

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.example.data.local.WatchHistoryItem
import com.example.data.model.MediaCategoryType
import com.example.ui.components.ContinueWatchingCard
import com.example.ui.theme.CinePulseTheme
import org.junit.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Continue Watching cards carry no "S1 E1", films and series alike. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ContinueCardTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private fun seen(title: String, type: MediaCategoryType, s: Int = 1, e: Int = 1) =
        WatchHistoryItem(title, title, title, mediaType = type.wireValue, season = s, episode = e, positionMs = 10, durationMs = 100)
    private fun show(vararg h: WatchHistoryItem) = rule.setContent { CinePulseTheme { Column { h.forEach { ContinueWatchingCard(it, {}) } } } }

    @Test fun noEpisodeTextOnAnyCard() {
        show(seen("King", MediaCategoryType.MOVIE), seen("Tantara", MediaCategoryType.SERIES), seen("Later", MediaCategoryType.SERIES, 2, 4))
        listOf("King", "Tantara", "Later").forEach { rule.onNodeWithText(it).assertExists() }
        rule.onNodeWithText("S1 E1").assertDoesNotExist(); rule.onNodeWithText("S2 E4").assertDoesNotExist()
    }
}
