package com.example.ui.card

import com.example.ui.components.SilkWindow
import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.example.i18n.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import com.example.i18n.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.example.data.local.WatchHistoryItem
import com.example.data.remote.CinePulseJsonParser
import com.example.ui.account.Account
import com.example.ui.account.AccountUser
import com.example.ui.account.Plans
import com.example.ui.components.Plan
import com.example.ui.components.PremiumState
import com.example.ui.components.glassAccent
import com.example.ui.components.posterThumbUrl
import com.example.ui.theme.OnAccent
import com.example.ui.theme.ThemeState
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The account's plan, whichever phones it counts on; a code from before there were accounts counts too. */
internal fun cardPlan(): Plan = Plans.owned?.takeIf { it.active }?.plan ?: PremiumState.plan

internal fun day(at: Long): String = SimpleDateFormat("d MMM yyyy", Locale.US).format(Date(at))

private fun ends(plan: Plan): String = when (plan) {
    Plan.FREE -> "Always free"
    Plan.LIFETIME -> "Never ends"
    else -> day(Plans.owned?.takeIf { it.active }?.until ?: PremiumState.until)
}

/** The last film this person watched stands on the wide card; never 18+. */
internal fun cardFilm(history: List<WatchHistoryItem>): WatchHistoryItem? =
    history.filter { it.posterUrl.isNotBlank() && !CinePulseJsonParser.isAdult(it.toMediaItem()) }.maxByOrNull { it.updatedAtMillis }

private suspend fun picture(c: Context, model: Any?, px: Int): Bitmap? {
    if (model == null) return null
    val r = c.imageLoader.execute(ImageRequest.Builder(c).data(model).size(px).allowHardware(false).build())
    return ((r as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap
}

/** null until the pictures are there; without internet the card comes without them. */
@Composable
internal fun rememberFanCard(user: AccountUser, history: List<WatchHistoryItem>): FanCard? {
    val context = LocalContext.current
    val plan = cardPlan()
    val film = remember(history) { cardFilm(history)?.posterUrl }
    val watched = remember(history, Account.savedAt) { Plans.watched(context, history) }
    val end = ends(plan)
    return produceState<FanCard?>(null, user, plan, film, watched, end) {
        val bare = FanCard(user.name, user.id, plan, watched, end, value?.photo, value?.poster)
        if (value == null) value = bare
        value = withContext(Dispatchers.IO) {
            val photo = when (user.photo) {
                "custom" -> Account.photoFile(context, user).takeIf { it.exists() }
                "google" -> user.googlePhoto.ifBlank { null }
                else -> null
            }
            bare.copy(photo = picture(context, photo, 512), poster = picture(context, film?.let { posterThumbUrl(it, 500) }, 800))
        }
    }.value
}

/** The card as a picture as wide as the space it gets. */
@Composable
internal fun FanCardPicture(card: FanCard, wide: Boolean, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val accent = ThemeState.current.accent.toArgb()
    val size = if (wide) FanCardArt.WIDE else FanCardArt.TALL
    BoxWithConstraints(modifier.aspectRatio(size.width() / size.height()).semantics { contentDescription = "Fan Card, ${card.plan.label}, ${card.id}" }) {
        val px = constraints.maxWidth.coerceIn(1, 1600)
        val art by produceState<Bitmap?>(null, card, wide, accent, px) { value = withContext(Dispatchers.Default) { FanCardArt(context, accent).draw(card, wide, px) } }
        art?.let { Image(it.asImageBitmap(), null, contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize()) }
    }
}

/** The wide card on the Me page; a tap opens it big. */
@Composable
internal fun FanCardOnMe(user: AccountUser, history: List<WatchHistoryItem>, onPlans: (() -> Unit)?, modifier: Modifier = Modifier) {
    if (user.id.isBlank()) return
    val card = rememberFanCard(user, history)
    var open by rememberSaveable { mutableStateOf(false) }
    Box(modifier.fillMaxWidth().aspectRatio(FanCardArt.WIDE.width() / FanCardArt.WIDE.height())) {
        if (card != null) FanCardPicture(
            card, true, Modifier.shadow(10.dp, RoundedCornerShape(24.dp)).clip(RoundedCornerShape(24.dp)).clickable(onClickLabel = "Open your Fan Card") { open = true }.testTag("me_fan_card")
        )
    }
    if (open && card != null) FanCardViewer(card, onPlans?.let { go -> { open = false; go() } }) { open = false }
}

/** The card in front of light of its own colour, with Save to Gallery and Share. */
@Composable
internal fun FanCardViewer(card: FanCard, onPlans: (() -> Unit)?, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val p = ThemeState.current
    var wide by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    fun save() {
        if (busy) return
        scope.launch {
            busy = true
            val ok = runCatching { FanCardFiles.save(context, card, wide, p.accent.toArgb()) }.isSuccess
            busy = false
            withContext(Dispatchers.Main) { Toast.makeText(context, if (ok) "Saved in your gallery, album Cinedor" else "Couldn't save. Is the phone full?", Toast.LENGTH_LONG).show() }
        }
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { yes ->
        if (yes) save() else Toast.makeText(context, "Allow storage to save the card", Toast.LENGTH_LONG).show()
    }
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        SilkWindow {
        WhiteClock()
        Box(Modifier.fillMaxSize().background(nightOf(p.accentDark)).testTag("fan_card_viewer")) {
            Box(Modifier.fillMaxSize().background(Brush.radialGradient(listOf(glowOf(card.plan, p.accent).copy(alpha = 0.34f), Color.Transparent))))
            BoxWithConstraints(Modifier.fillMaxSize().systemBarsPadding()) {
            // The tall card gets the height the buttons leave, so that nothing has to be scrolled on most phones.
            val room = maxHeight
            val tall = ((room - 286.dp) * (FanCardArt.TALL.width() / FanCardArt.TALL.height())).coerceIn(220.dp, 295.dp)
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
                Row(Modifier.fillMaxWidth().padding(top = 10.dp).height(44.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.12f)).padding(4.dp)) {
                        listOf("Tall" to false, "Wide" to true).forEach { (name, w) ->
                            Text(name, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.clip(CircleShape)
                                .background(if (wide == w) Color.White.copy(alpha = 0.24f) else Color.Transparent).clickable { wide = w }.padding(horizontal = 18.dp, vertical = 8.dp))
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    Box(Modifier.size(44.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.12f)).clickable(onClick = onClose), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Close, "Close", tint = Color.White, modifier = Modifier.size(22.dp))
                    }
                }
                // Card and buttons are one group in the middle, whichever way the card is turned.
                Column(
                    Modifier.fillMaxWidth().heightIn(min = room - 54.dp).padding(vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
                ) {
                FanCardPicture(card, wide, (if (wide) Modifier.fillMaxWidth() else Modifier.width(tall)).testTag("card_picture"))
                Spacer(Modifier.height(if (wide) 30.dp else 20.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button("Save to Gallery", Icons.Rounded.Download, true, busy, Modifier.weight(1.45f).testTag("card_save")) {
                        if (Build.VERSION.SDK_INT < 29 && ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED)
                            ask.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                        else save()
                    }
                    Button("Share", Icons.Rounded.Share, false, false, Modifier.weight(1f).testTag("card_share")) {
                        scope.launch {
                            runCatching { context.startActivity(FanCardFiles.share(context, card, wide, p.accent.toArgb())) }
                                .onFailure { Toast.makeText(context, "Couldn't share. Try again.", Toast.LENGTH_LONG).show() }
                        }
                    }
                }
                if (onPlans != null) PlanPill(if (card.plan == Plan.FREE) "See the plans" else "Your plan", glowOf(card.plan, p.accent), p.accent, onPlans)
                }
            }
            }
        }
        }
    }
}

/** Goes to the plans: an icon, a rim of the card's colour and an arrow, so that it is seen as a button. */
@Composable
private fun PlanPill(text: String, tone: Color, accent: Color, onClick: () -> Unit) = Row(
    Modifier.padding(top = 18.dp).heightIn(min = 46.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.09f))
        .border(1.5.dp, Brush.linearGradient(listOf(tone, tone.copy(alpha = 0.55f), accent)), CircleShape)
        .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick).padding(start = 17.dp, end = 12.dp).testTag("card_plans"),
    verticalAlignment = Alignment.CenterVertically
) {
    Icon(Icons.Rounded.WorkspacePremium, null, tint = tone, modifier = Modifier.size(22.dp))
    Text(text, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(start = 9.dp, end = 8.dp))
    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(22.dp))
}

internal fun glowOf(plan: Plan, accent: Color): Color = when (plan) {
    Plan.FREE -> accent
    Plan.BASIC -> Color(0xFFC9D1DE)
    Plan.PRO, Plan.LIFETIME -> Color(0xFFEDB740)
    Plan.PRO_MAX -> Color(0xFF9FB6FF)
}

/** Each button stands in a glass box of its own. */
@Composable
private fun Button(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector, main: Boolean, busy: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val box = RoundedCornerShape(24.dp)
    Box(Modifier.then(modifier).clip(box).background(Color.White.copy(alpha = 0.05f)).border(1.dp, Color.White.copy(alpha = 0.16f), box)) { Row(
        Modifier.padding(9.dp).fillMaxWidth().height(50.dp).then(if (main) Modifier.glassAccent(CircleShape) else Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.13f)).border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape)).clickable(enabled = !busy, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center
    ) {
        if (busy) CircularProgressIndicator(color = OnAccent, strokeWidth = 2.dp, modifier = Modifier.size(21.dp)) else {
            Icon(icon, null, tint = if (main) OnAccent else Color.White, modifier = Modifier.size(21.dp)); Spacer(Modifier.width(9.dp))
            Text(text, color = if (main) OnAccent else Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        }
    } }
}

/** The card as a file: sharp enough to print. */
internal object FanCardFiles {
    private fun png(c: Context, card: FanCard, wide: Boolean, accent: Int): Bitmap = FanCardArt(c, accent).draw(card, wide, if (wide) 2160 else 1272)

    private fun name(card: FanCard, wide: Boolean) = "Cinedor ${card.id} ${card.plan.label}${if (wide) " wide" else ""} ${System.currentTimeMillis() / 1000}.png"

    suspend fun save(c: Context, card: FanCard, wide: Boolean, accent: Int) = withContext(Dispatchers.IO) {
        val pic = png(c, card, wide, accent)
        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, name(card, wide)); put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Cinedor"); put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val uri = c.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: error("no place")
            try {
                c.contentResolver.openOutputStream(uri)!!.use { check(pic.compress(Bitmap.CompressFormat.PNG, 100, it)) }
                c.contentResolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
            } catch (e: Exception) { c.contentResolver.delete(uri, null, null); throw e }
        } else {
            @Suppress("DEPRECATION") val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "Cinedor").apply { mkdirs() }
            val file = File(dir, name(card, wide))
            file.outputStream().use { check(pic.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            MediaScannerConnection.scanFile(c, arrayOf(file.path), arrayOf("image/png"), null)
        }
        Unit
    }

    suspend fun share(c: Context, card: FanCard, wide: Boolean, accent: Int): Intent = withContext(Dispatchers.IO) {
        val dir = File(c.cacheDir, "cards").apply { mkdirs() }
        val file = File(dir, "Cinedor Fan Card.png")
        file.outputStream().use { check(png(c, card, wide, accent).compress(Bitmap.CompressFormat.PNG, 100, it)) }
        val uri = FileProvider.getUriForFile(c, c.packageName + ".cards", file)
        val send = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_TEXT, "My Cinedor Fan Card, ${card.id}\n${FanCardArt.link(card.id)}").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = android.content.ClipData.newRawUri(null, uri)
        Intent.createChooser(send, "Share your Fan Card")
    }
}
