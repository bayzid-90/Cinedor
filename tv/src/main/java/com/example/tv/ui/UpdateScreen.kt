package com.example.tv.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tv.R
import com.example.tv.TvUpdate
import com.example.tv.UpdateStep

private fun mb(bytes: Long) = "%.1f".format(java.util.Locale.ENGLISH, bytes / 1_000_000f)

/** "New version": what is new, the download, and on to the TV's installer. [onLater] null = it can't be skipped. */
@Composable
fun UpdateScreen(
    update: TvUpdate, step: UpdateStep, versionName: String,
    onUpdate: () -> Unit, onAllow: () -> Unit, onInstall: () -> Unit, onLater: (() -> Unit)?, site: String
) {
    val first = remember { FocusRequester() }
    // Every step has its own main button: the remote goes to it.
    LaunchedEffect(step::class, (step as? UpdateStep.Ready)?.needsOk) { first.focusSoon() }
    if (onLater != null) BackHandler(onBack = onLater)
    val narrow = LocalTvDims.current.compact
    val context = LocalContext.current
    var noBrowser by remember { mutableStateOf(false) }
    val browser = { noBrowser = runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(site))) }.isFailure }
    val card = RoundedCornerShape(30.dp)
    // As a popup the page stays in sight behind it; when it can't be skipped there is no page.
    Box(
        Modifier.fillMaxSize().then(if (onLater == null) Modifier.background(TvColors.Background).tvLights() else Modifier.background(Color(0xA6050304))),
        contentAlignment = Alignment.Center
    ) {
        Row(
            Modifier.padding(16.dp).widthIn(max = 800.dp).fillMaxWidth().height(IntrinsicSize.Min)
                .clip(card).background(TvColors.Surface.copy(alpha = 0.95f)).glass(card)
        ) {
            if (!narrow) RedSide(step, Modifier.width(230.dp).fillMaxHeight())
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = if (narrow) 22.dp else 30.dp, vertical = 26.dp)) {
                Text(if (onLater == null) "Update required" else "New update available", color = TvColors.Text, fontFamily = Outfit, fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    GlassChip(versionName)
                    Text("→", color = TvColors.TextDim, fontSize = 14.sp)
                    Box(Modifier.redGlass(CircleShape).padding(horizontal = 11.dp, vertical = 4.dp)) { Text(update.versionName, color = Color.White, fontSize = 12.sp, lineHeight = 16.sp) }
                }
                Spacer(Modifier.height(18.dp))
            when (step) {
                is UpdateStep.Offer -> {
                    Text("What's new", color = TvColors.Text, fontFamily = Outfit, fontSize = 16.sp, modifier = Modifier.padding(bottom = 4.dp))
                    (update.notes.ifEmpty { listOf("Small fixes and a smoother app") }).forEach { Line(it) }
                    Spacer(Modifier.height(18.dp))
                    Buttons {
                        TvButton("Update now", onClick = onUpdate, icon = TvIcons.Download, focusRequester = first)
                        TvButton("Update in browser", onClick = browser, icon = TvIcons.Globe, primary = false)
                        if (onLater != null) TvButton("Later", onClick = onLater, primary = false)
                    }
                }
                is UpdateStep.Loading -> {
                    val part = if (step.total > 0) (step.done.toFloat() / step.total).coerceIn(0f, 1f) else 0f
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Downloading…  ${(part * 100).toInt()}%", color = TvColors.Text, fontSize = 15.sp)
                        Text("${mb(step.done)} of ${mb(step.total)} MB", color = TvColors.TextDim, fontSize = 13.sp)
                    }
                    Spacer(Modifier.height(12.dp))
                    Box(Modifier.fillMaxWidth().height(9.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.2f))) {
                        Box(Modifier.fillMaxWidth(part).height(9.dp).background(Brush.horizontalGradient(listOf(TvColors.Bright, TvColors.Accent)), CircleShape))
                    }
                    Spacer(Modifier.height(20.dp))
                    if (onLater != null) Buttons { TvButton("Hide", onClick = onLater, primary = false, focusRequester = first) }
                }
                is UpdateStep.Ready -> if (step.needsOk) {
                    Text("One time only: allow Cinedor TV to install its update.", color = TvColors.Text, fontSize = 15.sp, lineHeight = 22.sp)
                    Spacer(Modifier.height(12.dp))
                    Line("Press Open settings", "1"); Line("Turn on Cinedor TV", "2"); Line("Press Back on the remote", "3")
                    Spacer(Modifier.height(18.dp))
                    Buttons {
                        TvButton("Open settings", onClick = onAllow, icon = TvIcons.Settings, focusRequester = first)
                        if (onLater != null) TvButton("Later", onClick = onLater, primary = false)
                    }
                } else {
                    Line("Download finished"); Line("Press Install here, then Install again on the TV's own question")
                    Spacer(Modifier.height(18.dp))
                    Buttons {
                        TvButton("Install", onClick = onInstall, icon = TvIcons.Download, focusRequester = first)
                        if (onLater != null) TvButton("Later", onClick = onLater, primary = false)
                    }
                }
                is UpdateStep.Failed -> {
                    Line(step.message, "!")
                    Spacer(Modifier.height(18.dp))
                    Buttons {
                        TvButton("Try again", onClick = onUpdate, icon = TvIcons.Reload, focusRequester = first)
                        TvButton("Update in browser", onClick = browser, icon = TvIcons.Globe, primary = false)
                        if (onLater != null) TvButton("Later", onClick = onLater, primary = false)
                    }
                }
            }
            if (step is UpdateStep.Offer || step is UpdateStep.Failed) {
                val name = site.removePrefix("https://").trimEnd('/')
                Text(
                    if (noBrowser) "This TV has no browser. Open $name on your phone or PC." else "Website: $name",
                    color = if (noBrowser) Color(0xFFFF8A90) else TvColors.TextDim, fontSize = 12.5.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 12.dp)
                )
            }
            }
        }
    }
}

/** The phone popup's red part: the logo with a ring that fills while it downloads. */
@Composable
private fun RedSide(step: UpdateStep, modifier: Modifier) {
    val part = when (step) {
        is UpdateStep.Loading -> if (step.total > 0) (step.done.toFloat() / step.total).coerceIn(0f, 1f) else 0f
        is UpdateStep.Ready -> 1f
        else -> null
    }
    Column(
        modifier.background(Brush.linearGradient(listOf(TvColors.Bright, TvColors.Accent, androidx.compose.ui.graphics.lerp(TvLook.theme.accentDark, Color.Black, 0.3f)))).drawBehind {
            drawCircle(Color.White.copy(alpha = 0.08f), size.width * 0.62f, Offset(size.width * 0.02f, size.height * 0.04f))
            drawCircle(Color.White.copy(alpha = 0.07f), size.width * 0.5f, Offset(size.width, size.height))
        },
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
    ) {
        Box(
            Modifier.size(126.dp).drawBehind {
                drawCircle(Color.White.copy(alpha = 0.22f), size.width * 0.46f)
                if (part != null) {
                    val w = 5.dp.toPx(); val o = Offset(w / 2, w / 2); val s = Size(size.width - w, size.height - w)
                    drawArc(Color.White.copy(alpha = 0.28f), 0f, 360f, false, o, s, style = Stroke(w))
                    drawArc(Color.White, -90f, 360f * part, false, o, s, style = Stroke(w, cap = StrokeCap.Round))
                }
            },
            contentAlignment = Alignment.Center
        ) {
            Box(Modifier.size(92.dp).background(Color.White, CircleShape), contentAlignment = Alignment.Center) {
                Image(painterResource(R.drawable.cinedor_logo), contentDescription = "Cinedor", modifier = Modifier.size(64.dp))
            }
        }
        Spacer(Modifier.height(14.dp))
        Text(
            if (part == null) "CINEDOR TV" else "${(part * 100).toInt()}%", color = Color.White, fontFamily = Outfit, fontSize = if (part == null) 15.sp else 20.sp,
            letterSpacing = if (part == null) 3.sp else 0.sp, fontWeight = FontWeight.SemiBold
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Buttons(content: @Composable () -> Unit) =
    FlowRow(Modifier.padding(vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { content() }

@Composable
private fun Line(text: String, mark: String? = null) {
    Row(Modifier.padding(vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(24.dp).glass(CircleShape), contentAlignment = Alignment.Center) {
            if (mark == null) Icon(TvIcons.Check, contentDescription = null, tint = TvLook.theme.soft, modifier = Modifier.size(13.dp))
            else Text(mark, color = Color.White, fontSize = 12.sp, lineHeight = 16.sp)
        }
        Text(text, color = TvColors.Text, fontSize = 14.5.sp, lineHeight = 21.sp)
    }
}
