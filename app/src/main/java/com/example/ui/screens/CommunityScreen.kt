package com.example.ui.screens

import com.example.ui.components.SilkWay
import com.example.ui.components.silk
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.remote.Community
import com.example.i18n.Text
import com.example.ui.components.MusicLook
import com.example.ui.components.RemoteConsole
import com.example.ui.components.WaveEdge
import com.example.ui.components.glassAccent
import com.example.ui.components.glassBackground
import com.example.ui.components.glassBubble
import com.example.ui.theme.OnAccent
import com.example.ui.theme.OutfitFontFamily
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.ThemeState

/** The groups, channels and the website, as the Admin panel has them now. */
internal fun communityLinks(): List<Community.Link> = RemoteConsole.config?.communityLinks ?: Community.shown(null)

/** The real logo of a service in a shiny round frame. */
@Composable
internal fun CommunityLogo(logo: String, size: Dp) {
    val (picture, fill) = when (logo) {
        "telegram" -> R.drawable.ic_brand_telegram to listOf(Color.White)
        "facebook" -> R.drawable.ic_brand_facebook to listOf(Color.White)
        "whatsapp" -> R.drawable.ic_brand_whatsapp to listOf(Color(0xFF25D366))
        "youtube" -> R.drawable.ic_brand_youtube to listOf(Color(0xFFFF0033))
        "messenger" -> R.drawable.ic_brand_messenger to listOf(Color(0xFF0A7CFF))
        "instagram" -> R.drawable.ic_brand_instagram to listOf(Color(0xFFFEDA75), Color(0xFFFA7E1E), Color(0xFFD62976), Color(0xFF962FBF), Color(0xFF4F5BD5))
        "tiktok" -> R.drawable.ic_brand_tiktok to listOf(Color(0xFF121212))
        else -> null to listOf(ThemeState.current.accent)
    }
    Box(
        Modifier.size(size).shadow(5.dp, CircleShape).clip(CircleShape)
            .background(Brush.linearGradient(if (fill.size > 1) fill else fill + fill, start = Offset(0f, Float.POSITIVE_INFINITY), end = Offset(Float.POSITIVE_INFINITY, 0f)))
            .drawWithContent {
                drawContent()
                drawRect(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.42f), Color.Transparent), Offset(this.size.width * 0.42f, -this.size.height * 0.1f), this.size.width * 0.62f))
            }.border(1.2.dp, Color.White.copy(alpha = 0.32f), CircleShape),
        Alignment.Center
    ) {
        if (picture == null) Icon(Icons.Rounded.Language, null, tint = OnAccent, modifier = Modifier.size(size * 0.58f))
        else Image(painterResource(picture), null, Modifier.size(if (fill[0] == Color.White) size else size * 0.52f))
    }
}

/** The top of Cinedor's own pages: a wave in the theme's colour with the logo and the way back. */
@Composable
internal fun LogoHeader(onBack: () -> Unit) {
    val p = ThemeState.current; val status = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    Box(Modifier.fillMaxWidth().height(status + 262.dp)) {
        Box(Modifier.fillMaxSize().padding(bottom = 4.dp).clip(WaveEdge(6.dp)).background(MusicLook.ribbon))
        val deep = if (p.isDark) listOf(lerp(p.background, p.accent, 0.52f), lerp(p.background, p.accent, 0.20f)) else listOf(lerp(Color.White, p.accent, 0.62f), lerp(Color.White, p.accent, 0.26f))
        Box(Modifier.fillMaxSize().padding(bottom = 4.dp).clip(WaveEdge()).background(Brush.radialGradient(deep, radius = 620f)))
        Box(Modifier.align(Alignment.TopCenter).silk(SilkWay.HERO).padding(top = status + 44.dp).size(118.dp).shadow(16.dp, CircleShape).clip(CircleShape).background(Brush.linearGradient(listOf(Color.White.copy(alpha = 0.6f), Color.White.copy(alpha = 0.18f)))).border(1.5.dp, Color.White.copy(alpha = 0.6f), CircleShape).padding(9.dp)) {
            Box(Modifier.fillMaxSize().clip(CircleShape).background(Color.White), Alignment.Center) { Image(painterResource(R.drawable.cinedor_logo), null, Modifier.size(66.dp)) }
        }
        Box(Modifier.padding(start = 16.dp, top = status + 10.dp).size(46.dp).glassBubble(CircleShape).clickable(onClick = onBack), Alignment.Center) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = TextPrimary) }
    }
}

/** "Cinedor Official Community": one tap opens a group, a channel or the website. */
@Composable
internal fun CommunityScreen(links: List<Community.Link>, onBack: () -> Unit) {
    val context = LocalContext.current
    fun open(url: String) {
        runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { android.widget.Toast.makeText(context, com.example.i18n.tr("Nothing on this phone can open the link"), android.widget.Toast.LENGTH_SHORT).show() }
    }
    Column(Modifier.fillMaxSize().glassBackground().verticalScroll(rememberScrollState()).testTag("community_page"), horizontalAlignment = Alignment.CenterHorizontally) {
        LogoHeader(onBack)
        androidx.compose.material3.Text("Cinedor Official\nCommunity", color = TextPrimary, fontFamily = OutfitFontFamily, fontWeight = FontWeight.Medium, fontSize = 27.sp, lineHeight = 33.sp, textAlign = TextAlign.Center)
        Text("Join us and never miss an update", color = TextSecondary, fontSize = 14.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 5.dp, bottom = 18.dp))
        Column(Modifier.padding(horizontal = 16.dp).widthIn(max = 560.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            links.forEach { l ->
                Row(Modifier.silk().fillMaxWidth().heightIn(min = 74.dp).glassBubble(CircleShape).clickable { open(l.url) }.padding(start = 10.dp, end = 14.dp, top = 9.dp, bottom = 9.dp).testTag("community_" + l.id), verticalAlignment = Alignment.CenterVertically) {
                    CommunityLogo(l.logo, 54.dp)
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(l.name, color = TextPrimary, fontFamily = OutfitFontFamily, fontWeight = FontWeight.Medium, fontSize = 17.sp, lineHeight = 21.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (l.text.isNotEmpty()) Text(l.text, color = TextSecondary, fontSize = 13.sp, lineHeight = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    Box(Modifier.height(38.dp).widthIn(min = 70.dp, max = 116.dp).glassAccent(CircleShape).padding(horizontal = 16.dp), Alignment.Center) { Text(l.button, color = OnAccent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
            }
        }
        Spacer(Modifier.height(118.dp))
    }
}
