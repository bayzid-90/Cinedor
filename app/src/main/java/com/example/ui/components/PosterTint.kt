package com.example.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/** The main colour of a poster / channel logo, so a page can be tinted to match it. */
private object PosterTintCache {
    val colors = ConcurrentHashMap<String, Int>()
    val none = ConcurrentHashMap.newKeySet<String>()
}

@Composable
fun rememberPosterTint(url: String): Color? {
    val context = LocalContext.current
    var tint by remember(url) { mutableStateOf(PosterTintCache.colors[url]?.let { Color(it) }) }
    LaunchedEffect(url) {
        if (url.isBlank() || tint != null || url in PosterTintCache.none) return@LaunchedEffect
        val argb = withContext(Dispatchers.IO) {
            runCatching {
                val req = ImageRequest.Builder(context).data(url).size(64).allowHardware(false).build()
                val drawable = (context.imageLoader.execute(req) as? SuccessResult)?.drawable ?: return@runCatching null
                val bmp = android.graphics.Bitmap.createBitmap(48, 48, android.graphics.Bitmap.Config.ARGB_8888)
                drawable.setBounds(0, 0, 48, 48)
                drawable.draw(android.graphics.Canvas(bmp))
                var wSum = 0f; var r = 0f; var g = 0f; var b = 0f
                val hsv = FloatArray(3)
                for (x in 0 until 48) for (y in 0 until 48) {
                    val p = bmp.getPixel(x, y)
                    if (android.graphics.Color.alpha(p) < 128) continue
                    android.graphics.Color.colorToHSV(p, hsv)
                    // Colourful, not too dark / too light pixels count most (greys and white / black count ~nothing).
                    val w = hsv[1] * hsv[1] * (if (hsv[2] in 0.25f..0.95f) 1f else 0.15f)
                    r += android.graphics.Color.red(p) * w; g += android.graphics.Color.green(p) * w; b += android.graphics.Color.blue(p) * w
                    wSum += w
                }
                if (wSum < 6f) return@runCatching null   // a grey / black-white image has no colour to use
                val base = android.graphics.Color.rgb((r / wSum).toInt(), (g / wSum).toInt(), (b / wSum).toInt())
                android.graphics.Color.colorToHSV(base, hsv)
                hsv[1] = hsv[1].coerceIn(0.5f, 0.9f)
                hsv[2] = hsv[2].coerceIn(0.6f, 0.9f)
                android.graphics.Color.HSVToColor(hsv)
            }.getOrNull()
        }
        if (argb != null) {
            PosterTintCache.colors[url] = argb
            tint = Color(argb)
        } else PosterTintCache.none.add(url)
    }
    return tint
}
