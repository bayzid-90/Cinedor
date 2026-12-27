package com.example.ui.components

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.CinetorRed
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Taps on the bottom bar's icon of the page that is already open. Only the page on screen hears them. */
object TabTaps {
    private val taps = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    fun again() { taps.tryEmit(Unit) }
    internal suspend fun listen(onTap: suspend () -> Unit) { taps.collect { onTap() } }
}

/** A page's refresh: [work] asks for everything again while the page stays as it is. */
class Refresher internal constructor(private val scope: kotlinx.coroutines.CoroutineScope) {
    var on by androidx.compose.runtime.mutableStateOf(false)
        private set
    internal var work: suspend () -> Unit = {}

    fun start() {
        if (on) return
        on = true
        scope.launch {
            val job = scope.launch { runCatching { work() }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it } }
            // Something slow goes on in the background; the mark never turns for ever.
            withTimeoutOrNull(12_000) { job.join() }
            on = false
        }
    }
}

@Composable
fun rememberRefresher(key: Any? = null, work: suspend () -> Unit): Refresher {
    val scope = rememberCoroutineScope()
    val r = remember(key) { Refresher(scope) }
    androidx.compose.runtime.SideEffect { r.work = work }
    return r
}

/** What the pages about the viewer show: the Admin panel's settings, Premium and the account with its lists. */
suspend fun refreshMine(context: android.content.Context) = kotlinx.coroutines.supervisorScope {
    val account = com.example.ui.account.Account
    launch { runCatching { RemoteConsole.refresh() } }
    launch {
        runCatching {
            if (account.user == null) CinedorCloud.refreshPremium(context, force = true)
            else if (account.config.enabled && account.phonesFull == null) account.sync(context)
        }
    }
    Unit
}

/** The open page's icon was tapped again: back to the top, or a refresh when it is already there. */
@Composable
fun OnTabTappedAgain(page: androidx.compose.foundation.ScrollState, onRefresh: () -> Unit) {
    val refresh by rememberUpdatedState(onRefresh)
    LaunchedEffect(page) { TabTaps.listen { if (page.value < 40) refresh() else page.scrollTo(0) } }
}

@Composable
fun OnTabTappedAgain(list: androidx.compose.foundation.lazy.LazyListState, onRefresh: () -> Unit) {
    val refresh by rememberUpdatedState(onRefresh)
    LaunchedEffect(list) {
        TabTaps.listen {
            if (list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset < 40) refresh()
            else list.scrollToItem(0)
        }
    }
}

@Composable
fun PullRefresh(refresher: Refresher, modifier: Modifier = Modifier, top: Dp = 0.dp, content: @Composable BoxScope.() -> Unit) =
    PullRefresh(refresher.on, refresher::start, modifier, top, content)

/** Pull down to refresh, with the same round mark as Home. [top] = height of a header lying over the page. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PullRefresh(refreshing: Boolean, onRefresh: () -> Unit, modifier: Modifier = Modifier, top: Dp = 0.dp, content: @Composable BoxScope.() -> Unit) {
    val state = rememberPullToRefreshState()
    PullToRefreshBox(
        isRefreshing = refreshing, onRefresh = onRefresh, state = state, modifier = modifier,
        indicator = {
            PullToRefreshDefaults.Indicator(
                state = state, isRefreshing = refreshing, color = CinetorRed,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = top)
            )
        },
        content = content
    )
}
