package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material3.Icon
import com.example.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.ui.theme.CinetorRed
import com.example.ui.theme.TextPrimary

/** Round bell button with an unread badge (Home header). */
@Composable
fun NotificationBellButton(size: Int = 40) {
    val context = LocalContext.current
    var open by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { NotificationInbox.load(context) }
    Box {
        Box(
            modifier = Modifier
                .size(size.dp)
                .shadow(6.dp, CircleShape, ambientColor = Color.Black.copy(alpha = 0.10f), spotColor = Color.Black.copy(alpha = 0.18f))
                .glassBubble(CircleShape)
                .clickable { open = true },
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Rounded.Notifications, contentDescription = "Notifications", tint = TextPrimary, modifier = Modifier.size((size * 0.52f).dp))
        }
        val n = NotificationInbox.unread
        if (n > 0) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 2.dp, y = (-2).dp)
                    .size(18.dp)
                    .clip(CircleShape)
                    .background(CinetorRed)
                    .border(1.5.dp, Color.White, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(if (n > 9) "9+" else n.toString(), color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Black)
            }
        }
    }
    if (open) NotificationInboxDialog(onClose = { open = false })
}

private val inboxTabs = listOf("All", "Movies", "App Updates")

@Composable
private fun rimBrush() = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.22f), Color.White.copy(alpha = 0.05f)))

@Composable
private fun RoundButton(icon: ImageVector, name: String, tag: String, on: Boolean = true, onClick: () -> Unit) = Box(
    Modifier.size(44.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.08f)).border(1.dp, rimBrush(), CircleShape)
        .clickable(enabled = on, onClick = onClick).testTag(tag),
    contentAlignment = Alignment.Center
) { Icon(icon, name, tint = Color.White.copy(alpha = if (on) 0.92f else 0.35f), modifier = Modifier.size(21.dp)) }

/** A small dark menu under a button. */
@Composable
private fun SmallMenu(open: Boolean, onClose: () -> Unit, rows: List<Triple<ImageVector, String, () -> Unit>>) = DropdownMenu(
    expanded = open, onDismissRequest = onClose, shape = RoundedCornerShape(16.dp), containerColor = Color(0xFF241A1E), border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f))
) {
    rows.forEach { (icon, text, act) ->
        DropdownMenuItem(
            text = { Text(text, color = Color.White, fontSize = 15.sp) }, onClick = { onClose(); act() },
            leadingIcon = { Icon(icon, null, tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(20.dp)) }
        )
    }
}

@Composable
fun NotificationInboxDialog(onClose: () -> Unit) {
    val context = LocalContext.current
    var remote by remember { mutableStateOf<List<InboxItem>>(emptyList()) }
    // Goes up after a delete or a "read": the list is made again from what the phone keeps.
    var turn by remember { mutableIntStateOf(0) }
    val items = remember(remote, turn) { NotificationInbox.shown(context, remote) }
    val new = remember(items, turn) { NotificationInbox.newOnes(context, items) }
    var loading by remember { mutableStateOf(true) }
    var tab by rememberSaveable { mutableStateOf(inboxTabs.first()) }
    var updating by remember { mutableStateOf(false) }
    val shown = items.filter { tab == inboxTabs[0] || it.isTitle == (tab == inboxTabs[1]) }
    LaunchedEffect(Unit) {
        remote = CinedorCloud.announcements(context, maxAgeMs = 15 * 60_000L)
        loading = false
        // The dots are worked out first: opening the page only takes the number off the bell.
        NotificationInbox.newOnes(context, emptyList())
        NotificationInbox.markAllRead(context)
    }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        SilkWindow {
        DialogBackdropBlur()
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF2A0A10), Color(0xFF0E0A0C), Color(0xFF07060A)))).testTag("inbox")) {
            // soft glow behind the header
            Box(
                Modifier.size(320.dp).offset(x = (-80).dp, y = (-120).dp).clip(CircleShape)
                    .background(Brush.radialGradient(listOf(CinetorRed.copy(alpha = 0.35f), Color.Transparent)))
            )
            Column(Modifier.fillMaxSize().statusBarsPadding()) {
                Row(Modifier.silk().fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    RoundButton(Icons.AutoMirrored.Rounded.ArrowBack, "Back", "inbox_back", onClick = onClose)
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text("Notifications", color = Color.White, fontWeight = FontWeight.Black, fontSize = 23.sp, lineHeight = 28.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            if (items.isEmpty()) "You're all caught up" else "${items.size} updates from Cinedor",
                            color = Color.White.copy(alpha = 0.6f), fontSize = 12.5.sp, lineHeight = 16.sp
                        )
                    }
                    if (items.isNotEmpty()) {
                        RoundButton(Icons.Rounded.DoneAll, "Mark all as read", "inbox_read_all", on = new.isNotEmpty()) { NotificationInbox.readAll(context); turn++ }
                        Spacer(Modifier.width(9.dp))
                        Box {
                            var menu by remember { mutableStateOf(false) }
                            RoundButton(Icons.Rounded.Delete, "Clear all", "inbox_trash") { menu = true }
                            SmallMenu(menu, { menu = false }, listOf(Triple(Icons.Rounded.DeleteSweep, "Clear all") { NotificationInbox.clear(context); turn++ }))
                        }
                    }
                }
                if (items.isNotEmpty()) Row(
                    Modifier.silk().fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp).padding(top = 14.dp, bottom = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    inboxTabs.forEach { name ->
                        val on = name == tab
                        Box(
                            Modifier.height(38.dp).clip(CircleShape)
                                .then(if (on) Modifier.background(Brush.horizontalGradient(listOf(CinetorRed, ButtonEnd))) else Modifier.background(Color.White.copy(alpha = 0.08f)).border(1.dp, rimBrush(), CircleShape))
                                .clickable { tab = name }.padding(horizontal = 18.dp).testTag("inbox_tab_$name"), contentAlignment = Alignment.Center
                        ) { Text(name, color = Color.White.copy(alpha = if (on) 1f else 0.85f), fontWeight = FontWeight.SemiBold, fontSize = 14.sp) }
                    }
                }
                Spacer(Modifier.height(4.dp))
                val again = rememberRefresher {
                    remote = CinedorCloud.announcements(context, maxAgeMs = 20_000L)
                    turn++
                    NotificationInbox.markAllRead(context)
                }
                PullRefresh(again, Modifier.fillMaxSize()) {
                    if (shown.isEmpty()) Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Spacer(Modifier.height(90.dp))
                        Box(
                            Modifier.silk(SilkWay.HERO).size(96.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.06f)).border(1.dp, rimBrush(), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            if (loading) CircularProgressIndicator(color = CinetorRed, strokeWidth = 2.dp, modifier = Modifier.size(30.dp))
                            else Icon(Icons.Rounded.NotificationsNone, contentDescription = null, tint = CinetorRed, modifier = Modifier.size(44.dp))
                        }
                        Spacer(Modifier.height(18.dp))
                        Text(if (loading) "Loading…" else if (items.isEmpty()) "No notifications yet" else "Nothing here yet", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        if (!loading && items.isEmpty()) Text("New movies, episodes and news will show up here.", color = Color.White.copy(alpha = 0.55f), fontSize = 13.sp)
                    } else LazyColumn(
                        Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 30.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()),
                        verticalArrangement = Arrangement.spacedBy(11.dp)
                    ) {
                        items(shown, key = { it.key }) { n ->
                            NoticeCard(
                                n, isNew = n.key in new,
                                onOpen = { NotificationInbox.markRead(context, n); turn++; if (n.isUpdate) updating = true else if (n.link.isNotBlank()) { PushLink.pending = n.link; onClose() } },
                                onRead = { NotificationInbox.markRead(context, n); turn++ },
                                onDelete = { NotificationInbox.delete(context, n); turn++ }
                            )
                        }
                    }
                }
            }
        }
        if (updating) AppUpdatePrompt(manualCheck = true) { updating = false }
        }
    }
}

private val ButtonEnd = Color(0xFF9A0A14)

/** Small picture, name, one line and the time; the button and the ⋮ menu at the right. */
@Composable
private fun NoticeCard(n: InboxItem, isNew: Boolean, onOpen: () -> Unit, onRead: () -> Unit, onDelete: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Box(
        Modifier.silk().fillMaxWidth().clip(shape).background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.10f), Color.White.copy(alpha = 0.05f))))
            .border(1.dp, rimBrush(), shape).clickable(onClick = onOpen).testTag("notice")
    ) {
        Row(Modifier.padding(start = 12.dp, top = 12.dp, bottom = 12.dp, end = 12.dp).height(IntrinsicSize.Min), verticalAlignment = Alignment.CenterVertically) {
            if (n.image.startsWith("http")) AsyncImage(
                n.image, null, contentScale = ContentScale.Crop,
                modifier = Modifier.size(64.dp, 94.dp).clip(RoundedCornerShape(11.dp)).background(Color.White.copy(alpha = 0.06f))
            ) else Box(
                Modifier.size(46.dp).clip(RoundedCornerShape(14.dp)).background(Brush.linearGradient(listOf(CinetorRed, Color(0xFF7A0710)))), contentAlignment = Alignment.Center
            ) { Icon(Icons.Rounded.Notifications, null, tint = Color.White, modifier = Modifier.size(23.dp)) }
            Column(Modifier.padding(start = 13.dp).weight(1f).fillMaxHeight()) {
                Row(Modifier.padding(end = 30.dp)) {
                    androidx.compose.material3.Text(
                        n.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp, lineHeight = 20.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false)
                    )
                    if (isNew) Box(Modifier.padding(start = 7.dp, top = 6.dp).size(8.dp).clip(CircleShape).background(CinetorRed).testTag("notice_new"))
                }
                if (n.body.isNotBlank()) Text(
                    n.body, color = Color.White.copy(alpha = 0.66f), fontSize = 12.5.sp, lineHeight = 17.sp, maxLines = if (n.image.startsWith("http")) 1 else 3, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp, end = 26.dp)
                )
                Spacer(Modifier.weight(1f).heightIn(min = 7.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        android.text.format.DateUtils.getRelativeTimeSpanString(n.at).toString(), color = Color.White.copy(alpha = 0.52f), fontSize = 12.sp, lineHeight = 16.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
                    )
                    val action = if (n.isTitle) "Watch now" else if (n.isUpdate) "Update" else if (n.link.isNotBlank()) "Open" else ""
                    if (action.isNotEmpty()) Row(
                        Modifier.clip(CircleShape).background(Brush.horizontalGradient(listOf(CinetorRed, ButtonEnd))).clickable(onClick = onOpen).padding(horizontal = 13.dp, vertical = 6.dp).testTag("notice_go"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (n.isTitle) { Icon(Icons.Rounded.PlayArrow, null, tint = Color.White, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(3.dp)) }
                        Text(action, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp, lineHeight = 17.sp)
                    }
                }
            }
        }
        Box(Modifier.align(Alignment.TopEnd)) {
            var menu by remember { mutableStateOf(false) }
            Box(Modifier.size(42.dp).clip(CircleShape).clickable { menu = true }.testTag("notice_more"), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.MoreVert, "More", tint = Color.White.copy(alpha = 0.6f), modifier = Modifier.size(20.dp))
            }
            SmallMenu(menu, { menu = false }, listOfNotNull(
                Triple(Icons.Rounded.Done, "Mark as read", onRead).takeIf { isNew },
                Triple(Icons.Rounded.Delete, "Delete", onDelete)
            ))
        }
    }
}
