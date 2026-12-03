package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest

/**
 * A TV channel logo on a background that suits it: white for dark or colourful logos, dark for
 * logos that are mostly white (those used to vanish on white). Initials when there is no logo.
 */
@Composable
fun ChannelLogo(urls: List<String>, name: String, modifier: Modifier = Modifier, padding: Dp = 12.dp) {
    val context = LocalContext.current
    val list = remember(urls) { urls.filter { it.isNotBlank() }.distinct() }
    var index by remember(list) { mutableStateOf(0) }
    val url = list.getOrNull(index).orEmpty()
    val failed = url.isBlank()
    var lightLogo by remember(url) { mutableStateOf(false) }
    val bg = if (lightLogo) Brush.linearGradient(listOf(Color(0xFF2B2B36), Color(0xFF15151C)))
    else Brush.linearGradient(listOf(Color.White, Color(0xFFF1F1F5)))
    Box(modifier.background(bg), contentAlignment = Alignment.Center) {
        if (!failed) {
            AsyncImage(
                model = remember(url) { ImageRequest.Builder(context).data(url).allowHardware(false).build() },
                contentDescription = name,
                contentScale = ContentScale.Fit,
                onError = { index += 1 },  // try the next logo address
                onSuccess = { st -> lightLogo = isMostlyWhite(st.result.drawable) },
                modifier = Modifier.fillMaxSize().padding(padding)
            )
        } else {
            Text(
                name.split(" ").filter { it.isNotBlank() }.take(2).joinToString("") { it.take(1) }.uppercase(),
                color = Color(0xFF3A3A44), fontWeight = FontWeight.Black, fontSize = 18.sp
            )
        }
    }
}

/** True when the visible pixels of the logo are almost all very light. */
private fun isMostlyWhite(d: android.graphics.drawable.Drawable): Boolean = runCatching {
    val bmp = android.graphics.Bitmap.createBitmap(24, 24, android.graphics.Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(bmp)
    d.setBounds(0, 0, 24, 24)
    d.draw(c)
    var seen = 0
    var light = 0
    for (x in 0 until 24) for (y in 0 until 24) {
        val p = bmp.getPixel(x, y)
        if (android.graphics.Color.alpha(p) < 60) continue
        seen++
        val lum = 0.299 * android.graphics.Color.red(p) + 0.587 * android.graphics.Color.green(p) + 0.114 * android.graphics.Color.blue(p)
        if (lum > 215) light++
    }
    // A logo on its own white square is fine on white; only see-through logos that are white need dark.
    seen in 1..(24 * 24 * 9 / 10) && light > seen * 0.7
}.getOrDefault(false)
