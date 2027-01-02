package com.example.ui.screens

import com.example.ui.components.silk
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChildCare
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SlowMotionVideo
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.remote.AppSections
import com.example.i18n.Text
import com.example.i18n.tr
import com.example.ui.account.MyControls
import com.example.ui.components.RemoteConsole
import com.example.ui.components.glassAccent
import com.example.ui.components.glassBackground
import com.example.ui.components.glassBubble
import com.example.ui.theme.OnAccent
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private const val SITE = "https://cinedor.vercel.app"
private val Round = RoundedCornerShape(26.dp)

/** What the phone itself says about the installed app. */
internal class AppFacts(context: Context) {
    private val info = runCatching { context.packageManager.getPackageInfo(context.packageName, 0) }.getOrNull()
    val version: String = info?.versionName ?: "1.0"
    val build: String = info?.let { androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(it).toString() }.orEmpty()
    val updated: String = info?.lastUpdateTime?.takeIf { it > 0 }?.let { SimpleDateFormat("d MMM yyyy", Locale.ENGLISH).format(Date(it)) }.orEmpty()
    val size: String = runCatching { java.io.File(context.applicationInfo.sourceDir).length() }.getOrDefault(0L).let { if (it > 0) "${(it + 524_288) / 1_048_576} MB" else "" }
}

private class Ability(val icon: ImageVector, val name: String, val text: String)

/** Only what is switched on for this viewer. */
private fun abilities(): List<Ability> = listOfNotNull(
    Ability(Icons.Rounded.Movie, "Movies & series", "New titles every day"),
    Ability(Icons.Rounded.LiveTv, "Live TV", "Sports, news and more").takeIf { RemoteConsole.on(AppSections.TV) },
    Ability(Icons.Rounded.Download, "Downloads", "Watch without internet").takeIf { RemoteConsole.on(AppSections.DOWNLOADS) && MyControls.on("download") },
    Ability(Icons.Rounded.SlowMotionVideo, "YouTube & Music", "Videos and songs").takeIf { RemoteConsole.on(AppSections.MUSIC) },
    Ability(Icons.Rounded.ChildCare, "Kids Mode", "Safe for children").takeIf { MyControls.on("kids") },
    Ability(Icons.Rounded.AutoAwesome, "Cinedor Ai", "Finds a film for you").takeIf { RemoteConsole.on(AppSections.AI) }
)

/** Everything official about Cinedor on one page. */
@Composable
internal fun AboutScreen(onBack: () -> Unit, onOpenAdmin: () -> Unit) {
    val context = LocalContext.current
    val facts = remember { AppFacts(context) }
    var taps by remember { mutableIntStateOf(0) }
    var checking by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().glassBackground().verticalScroll(rememberScrollState()).testTag("about_page"), horizontalAlignment = Alignment.CenterHorizontally) {
        LogoHeader(onBack)
        androidx.compose.material3.Text("Cinedor", color = TextPrimary, fontFamily = OutfitFontFamily, fontWeight = FontWeight.Medium, fontSize = 32.sp, lineHeight = 38.sp)
        Text("Movies, series, dramas and live TV in one place", color = TextSecondary, fontSize = 14.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 14.dp))
        Box(
            Modifier.silk().glassBubble(CircleShape).clickable {
                // Tap the version 7 times to open the admin Console.
                taps++
                if (taps >= 7) {
                    taps = 0
                    context.getSharedPreferences("cinedor_admin", Context.MODE_PRIVATE).edit().putBoolean("unlocked", true).apply()
                    onOpenAdmin()
                }
            }.padding(horizontal = 18.dp, vertical = 8.dp).testTag("about_version")
        ) { Text("Version ${facts.version}", color = TextPrimary, fontSize = 14.sp) }
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp).widthIn(max = 560.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(Modifier.silk().fillMaxWidth().heightIn(min = 52.dp).glassAccent(CircleShape).clickable(enabled = !checking) { checking = true }.padding(horizontal = 18.dp, vertical = 12.dp), Arrangement.Center, Alignment.CenterVertically) {
                Icon(Icons.Rounded.SystemUpdate, null, tint = OnAccent, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(9.dp))
                Text(if (checking) "Checking…" else "Check for updates", color = OnAccent, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            }
            Column(Modifier.silk().fillMaxWidth().glassBubble(Round).padding(20.dp)) {
                Title("About Cinedor")
                Text("Cinedor brings movies, web series, anime, K-Drama, C-Drama and live TV together in one simple app. Watch in many languages, pick the quality you like, and save titles to watch offline.", color = TextSecondary, fontSize = 14.5.sp, lineHeight = 21.sp, modifier = Modifier.padding(top = 8.dp))
            }
            Column(Modifier.silk().fillMaxWidth().glassBubble(Round).padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 10.dp)) {
                Title("App details"); Spacer(Modifier.height(4.dp))
                val rows = listOf("Version" to facts.version, "Build" to facts.build, "Last updated" to facts.updated, "App size" to facts.size,
                    "Works on" to "Android 7.0 and newer", "Languages" to com.example.i18n.Lang.count.toString()).filter { it.second.isNotEmpty() }
                rows.forEachIndexed { i, (name, value) ->
                    if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(TextPrimary.copy(alpha = 0.10f)))
                    Row(Modifier.fillMaxWidth().padding(vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(name, color = TextSecondary, fontSize = 14.5.sp); Spacer(Modifier.width(12.dp))
                        Text(value, color = TextPrimary, fontSize = 14.5.sp, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
                    }
                }
            }
            Box(Modifier.silk().padding(start = 6.dp, top = 6.dp)) { Title("What you can do") }
            abilities().chunked(2).forEach { pair ->
                Row(Modifier.silk().fillMaxWidth().height(IntrinsicSize.Max), Arrangement.spacedBy(10.dp)) {
                    pair.forEach { a ->
                        Column(Modifier.weight(1f).fillMaxHeight().glassBubble(Round).padding(14.dp)) {
                            Tile(a.icon, 42.dp)
                            Text(a.name, color = TextPrimary, fontFamily = OutfitFontFamily, fontWeight = FontWeight.Medium, fontSize = 15.5.sp, lineHeight = 19.sp, modifier = Modifier.padding(top = 11.dp, bottom = 3.dp))
                            Text(a.text, color = TextSecondary, fontSize = 12.5.sp, lineHeight = 16.sp)
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
            Row(
                Modifier.silk().fillMaxWidth().glassBubble(Round).clickable {
                    val text = tr("Cinedor: movies, series, dramas and live TV in one app") + "\n" + SITE
                    runCatching { context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        .onFailure { Toast.makeText(context, tr("Nothing on this phone can open the link"), Toast.LENGTH_SHORT).show() }
                }.padding(12.dp).testTag("about_share"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Tile(Icons.Rounded.Share, 46.dp)
                Column(Modifier.weight(1f).padding(horizontal = 13.dp)) {
                    Text("Share Cinedor", color = TextPrimary, fontFamily = OutfitFontFamily, fontWeight = FontWeight.Medium, fontSize = 16.5.sp)
                    Text("Send the app to your friends", color = TextSecondary, fontSize = 13.sp)
                }
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = TextPrimary, modifier = Modifier.size(30.dp).background(TextPrimary.copy(alpha = 0.10f), CircleShape).padding(4.dp))
            }
        }
        Text("Made with care by the Cinedor Team", color = TextSecondary, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 22.dp))
        androidx.compose.material3.Text("© ${maxOf(2026, Calendar.getInstance().get(Calendar.YEAR))} Cinedor. " + tr("All rights reserved."), color = TextSecondary, fontSize = 12.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 3.dp))
        Spacer(Modifier.height(118.dp))
    }
    if (checking) com.example.ui.components.AppUpdatePrompt(manualCheck = true, onFinished = { checking = false })
}

@Composable
private fun Title(text: String) = Text(text, color = TextPrimary, fontFamily = OutfitFontFamily, fontWeight = FontWeight.Medium, fontSize = 18.5.sp)

@Composable
private fun Tile(icon: ImageVector, size: Dp) = Box(Modifier.size(size).glassAccent(RoundedCornerShape(14.dp)), Alignment.Center) { Icon(icon, null, tint = OnAccent, modifier = Modifier.size(size * 0.55f)) }
