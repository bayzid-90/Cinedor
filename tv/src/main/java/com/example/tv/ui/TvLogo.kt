package com.example.tv.ui

import android.content.Context
import android.graphics.drawable.Drawable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.remote.HttpPools
import com.example.data.remote.MultiNet
import com.example.data.remote.SmartDns
import com.example.data.remote.TvChannel
import java.util.concurrent.ConcurrentHashMap

/** The background a channel's logo looks best on. */
internal sealed interface LogoGround {
    /** The logo is a picture with its own background: the whole card takes that colour. */
    data class Fill(val color: Color) : LogoGround
    /** Black or dark letters on nothing: they need a light card. */
    data object Light : LogoGround
    /** Dark and white letters together: a card between the two, so both can be read. */
    data object Middle : LogoGround
    /** Everything else: dark glass with a touch of the logo's own colour. */
    data class Glass(val tint: Color) : LogoGround
}

internal object TvLogos {
    val grounds = ConcurrentHashMap<String, LogoGround>()
    @Volatile private var loader: ImageLoader? = null

    /** Channel logos have their own loader: it reads SVG files and gives the app's name, which logo sites ask for. */
    fun loader(context: Context): ImageLoader = loader ?: synchronized(this) {
        loader ?: run {
            val app = context.applicationContext
            val http = okhttp3.OkHttpClient.Builder().dns(SmartDns).addInterceptor(MultiNet)
                .connectionPool(HttpPools.register(okhttp3.ConnectionPool()))
                .connectTimeout(8, java.util.concurrent.TimeUnit.SECONDS)
                .readTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
                .addInterceptor { c -> c.proceed(c.request().newBuilder().header("User-Agent", "CinedorTV/1.0 (Android TV app)").build()) }
                .build()
            ImageLoader.Builder(app)
                .okHttpClient(http)
                .components { add(coil.decode.SvgDecoder.Factory()) }
                .memoryCache { coil.memory.MemoryCache.Builder(app).maxSizePercent(0.08).build() }
                .diskCache { coil.disk.DiskCache.Builder().directory(app.cacheDir.resolve("tv_logos")).maxSizeBytes(80L * 1024 * 1024).build() }
                .respectCacheHeaders(false)
                .crossfade(120)
                .build()
        }.also { loader = it }
    }

    /** Looks at a small copy of the logo and decides its background. */
    fun groundOf(d: Drawable): LogoGround = runCatching {
        val n = 28
        val bmp = android.graphics.Bitmap.createBitmap(n, n, android.graphics.Bitmap.Config.ARGB_8888)
        val old = android.graphics.Rect(d.bounds)
        d.setBounds(0, 0, n, n); d.draw(android.graphics.Canvas(bmp)); d.bounds = old
        val px = IntArray(n * n).also { bmp.getPixels(it, 0, n, 0, 0, n, n) }
        bmp.recycle()
        groundOf(px, n)
    }.getOrDefault(LogoGround.Glass(Color.Transparent))

    fun groundOf(px: IntArray, n: Int): LogoGround {
        fun a(p: Int) = p ushr 24
        fun r(p: Int) = (p shr 16) and 255
        fun g(p: Int) = (p shr 8) and 255
        fun b(p: Int) = p and 255
        fun lum(p: Int) = (299 * r(p) + 587 * g(p) + 114 * b(p)) / 1000
        // The edge: a picture with its own background has one colour all around.
        val edge = (0 until n).flatMap { listOf(px[it], px[(n - 1) * n + it], px[it * n], px[it * n + n - 1]) }
        if (px.count { a(it) > 230 } >= px.size * 0.97) {
            val mr = edge.map(::r).average(); val mg = edge.map(::g).average(); val mb = edge.map(::b).average()
            val same = edge.count { kotlin.math.abs(r(it) - mr) + kotlin.math.abs(g(it) - mg) + kotlin.math.abs(b(it) - mb) < 48 }
            if (same >= edge.size * 0.85) return LogoGround.Fill(Color(mr.toInt(), mg.toInt(), mb.toInt()))
        }
        val seen = px.filter { a(it) > 90 }
        if (seen.isEmpty()) return LogoGround.Glass(Color.Transparent)
        val dark = seen.count { lum(it) < 62 || (lum(it) < 88 && maxOf(r(it), g(it), b(it)) < 150) }; val light = seen.count { lum(it) > 205 }
        if (dark > seen.size * 0.16) return if (light > seen.size * 0.16) LogoGround.Middle else LogoGround.Light
        // The strongest colours count most, so a red mark with grey letters gives red.
        var w = 0.0; var sr = 0.0; var sg = 0.0; var sb = 0.0
        seen.forEach { p ->
            val s = (maxOf(r(p), g(p), b(p)) - minOf(r(p), g(p), b(p))) / 255.0
            val k = s * s; w += k; sr += k * r(p); sg += k * g(p); sb += k * b(p)
        }
        if (w < seen.size * 0.02) return LogoGround.Glass(Color.Transparent)
        return LogoGround.Glass(Color((sr / w).toInt(), (sg / w).toInt(), (sb / w).toInt()))
    }

    private val plates = listOf(0xFFE5484D, 0xFF3E8BFF, 0xFF8E5BEF, 0xFF12A594, 0xFFE07B2E, 0xFFD6409F, 0xFF4E9F3D, 0xFFC79A2B).map { Color(it) }
    fun plateOf(name: String): Color = plates[(name.lowercase().hashCode() and 0x7fffffff) % plates.size]
}

/** A channel's logo filling its card. Until it is here, or when there is none anywhere, a name plate in the channel's own colour. */
@Composable
internal fun TvChannelLogo(ch: TvChannel, shape: RoundedCornerShape, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val urls = remember(ch.logo, ch.logos) { ch.logoCandidates }
    var at by remember(urls) { mutableIntStateOf(0) }
    var round by remember(urls) { mutableIntStateOf(0) }
    val url = urls.getOrNull(at)
    var ground by remember(urls) { mutableStateOf(urls.firstNotNullOfOrNull { TvLogos.grounds[it] }) }
    // All links failed: often only a slow moment, so they are tried once more.
    LaunchedEffect(url == null, round) {
        if (url == null && urls.isNotEmpty() && round == 0) { kotlinx.coroutines.delay(12_000); round = 1; at = 0 }
    }
    val plate = remember(ch.name) { TvLogos.plateOf(ch.name) }
    val g = ground
    val back = when (g) {
        is LogoGround.Fill -> Modifier.background(g.color)
        LogoGround.Light -> Modifier.background(Brush.verticalGradient(listOf(Color(0xFFFFFFFF), Color(0xFFE2DEE5))))
        LogoGround.Middle -> Modifier.background(Brush.verticalGradient(listOf(Color(0xFFB9B2C0), Color(0xFF8F8797))))
        is LogoGround.Glass -> Modifier.glass(shape).background(tinted(g.tint, 0.42f))
        null -> Modifier.glass(shape).background(tinted(plate, 0.5f))
    }
    Box(modifier.clip(shape).then(back), contentAlignment = Alignment.Center) {
        // The light of the glass lies over every card, so bright and dark ones belong together.
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.White.copy(alpha = 0.10f), 0.42f to Color.Transparent)).border(1.dp, Color.White.copy(alpha = 0.20f), shape))
        if (g == null) Text(
            ch.name, color = Color.White, fontFamily = Outfit, fontWeight = FontWeight.SemiBold, fontSize = 19.sp, lineHeight = 23.sp,
            textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 18.dp)
        )
        if (url != null) AsyncImage(
            model = remember(url, round) { ImageRequest.Builder(context).data(url).allowHardware(false).build() },
            imageLoader = TvLogos.loader(context),
            contentDescription = ch.name,
            contentScale = ContentScale.Fit,
            onSuccess = { st -> ground = TvLogos.grounds.getOrPut(url) { TvLogos.groundOf(st.result.drawable) } },
            onError = { ground = null; at += 1 },
            modifier = Modifier.fillMaxSize().padding(start = 26.dp, end = 26.dp, top = 34.dp, bottom = 18.dp)
        )
    }
}

private fun tinted(c: Color, strength: Float): Brush =
    if (c == Color.Transparent) Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent))
    else Brush.verticalGradient(listOf(c.copy(alpha = strength * 0.35f), lerp(c, Color.Black, 0.25f).copy(alpha = strength)))
