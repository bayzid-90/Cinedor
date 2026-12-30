package com.example.tv.ui

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance

/** One look of the app. The names and colours are the phone app's own (its dark ones: the TV's glass is made for the dark). */
class TvTheme(
    val name: String, val background: Color, val surface: Color, val card: Color,
    val accent: Color, val accentDark: Color, val text: Color, val textDim: Color
) {
    val bright = lerp(accent, Color.White, 0.27f)
    val soft = lerp(accent, Color.White, 0.40f)

    /** The glossy fill of the main buttons. Light colours (gold, cyan) are kept deeper, so white words stay easy to read. */
    val fill: Brush by lazy {
        if (accent.luminance() < 0.3f) Brush.verticalGradient(0f to soft, 0.28f to lerp(accent, Color.White, 0.08f), 0.56f to accent, 1f to lerp(accentDark, Color.Black, 0.05f))
        else Brush.verticalGradient(0f to soft, 0.24f to lerp(accent, accentDark, 0.45f), 0.56f to lerp(accent, accentDark, 0.8f), 1f to lerp(accentDark, Color.Black, 0.18f))
    }

    /** The soft colour lights behind the pages, painted once into a small picture: one cheap layer however big the screen is. */
    val lights: ImageBitmap by lazy {
        val w = 480f; val h = 270f
        ImageBitmap(w.toInt(), h.toInt()).also { b ->
            val canvas = Canvas(b)
            fun glow(k: Color, a: Float, x: Float, y: Float, r: Float) {
                canvas.drawRect(0f, 0f, w, h, Paint().apply {
                    Brush.radialGradient(listOf(k.copy(alpha = a), k.copy(alpha = a * 0.38f), Color.Transparent), Offset(w * x, h * y), w * r).applyTo(Size(w, h), this, 1f)
                })
            }
            val cinema = name == "Cinema"
            glow(accent, if (cinema) 0.34f else 0.30f, 0f, 0f, 0.62f)
            glow(if (cinema) Color(0xFF7B5CFF) else accentDark, if (cinema) 0.20f else 0.34f, 1f, 0.28f, 0.46f)
            glow(if (cinema) Color(0xFF2EA8FF) else soft, 0.12f, 0.97f, 1f, 0.42f)
            glow(if (cinema) Color(0xFFFF9A62) else accent, 0.12f, 0.12f, 1f, 0.40f)
        }
    }
}

/** The look chosen in Settings, kept on this TV. */
object TvLook {
    val themes = listOf(
        TvTheme("Cinema", Color(0xFF0B090A), Color(0xFF171415), Color(0xFF221D1E), Color(0xFFE50914), Color(0xFFB00610), Color(0xFFF7F4F4), Color(0xFFC4BCBD)),
        TvTheme("Midnight", Color(0xFF0B0F1A), Color(0xFF121828), Color(0xFF1A2238), Color(0xFF3B82F6), Color(0xFF1D4ED8), Color(0xFFEEF2FF), Color(0xFFA6B0C8)),
        TvTheme("Emerald", Color(0xFF0A110E), Color(0xFF101A15), Color(0xFF16241D), Color(0xFF10B981), Color(0xFF047857), Color(0xFFECFDF5), Color(0xFFA3B8AE)),
        TvTheme("Sunset", Color(0xFF120D0A), Color(0xFF1B1410), Color(0xFF261C16), Color(0xFFF97316), Color(0xFFC2410C), Color(0xFFFFF4EC), Color(0xFFC2AFA3)),
        TvTheme("Royal", Color(0xFF0F0B16), Color(0xFF171122), Color(0xFF211932), Color(0xFFA855F7), Color(0xFF7E22CE), Color(0xFFF5EEFF), Color(0xFFB6A9C8)),
        TvTheme("Ocean", Color(0xFF081213), Color(0xFF0F1B1C), Color(0xFF152627), Color(0xFF14B8A6), Color(0xFF0F766E), Color(0xFFEBFDFB), Color(0xFFA2BAB8)),
        TvTheme("Rose", Color(0xFF130B10), Color(0xFF1C1118), Color(0xFF281822), Color(0xFFEC4899), Color(0xFFBE185D), Color(0xFFFFF0F7), Color(0xFFC4A9B8)),
        TvTheme("Gold", Color(0xFF100E08), Color(0xFF19160D), Color(0xFF242013), Color(0xFFEAB308), Color(0xFFA16207), Color(0xFFFFFAEB), Color(0xFFC2B89C)),
        TvTheme("Sky", Color(0xFF07111A), Color(0xFF0D1A26), Color(0xFF132535), Color(0xFF06B6D4), Color(0xFF0E7490), Color(0xFFECFBFF), Color(0xFFA2B5C2)),
        TvTheme("Indigo", Color(0xFF0C0C18), Color(0xFF131325), Color(0xFF1C1C34), Color(0xFF6366F1), Color(0xFF4338CA), Color(0xFFF0F0FF), Color(0xFFAAAAC8))
    )

    var theme by mutableStateOf(themes[0])
        private set
    var snow by mutableStateOf(true)
        private set
    private var kept: SharedPreferences? = null

    fun load(context: Context) {
        val p = context.applicationContext.getSharedPreferences("cinedor_tv_look", Context.MODE_PRIVATE)
        kept = p
        theme = themes.firstOrNull { it.name == p.getString("theme", null) } ?: themes[0]
        snow = p.getBoolean("snow", true)
    }

    fun choose(t: TvTheme) { theme = t; kept?.edit()?.putString("theme", t.name)?.apply() }

    fun letItSnow(on: Boolean) { snow = on; kept?.edit()?.putBoolean("snow", on)?.apply() }
}
