package com.example.ui.theme

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp

// ---------------------------------------------------------------------------
// Theme palettes. Every colour token below reads from the active palette, so
// switching ThemeState.current re-colours the whole app instantly.
// ---------------------------------------------------------------------------

data class CinedorPalette(
    val name: String,
    val description: String,
    val isDark: Boolean,
    val background: Color,
    val surface: Color,
    val surfaceVariant: Color,
    val card: Color,
    val border: Color,
    val accent: Color,
    val accentDark: Color,
    val accentSoft: Color,
    val blush: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val chipBg: Color,
    val chipBorder: Color
)

val CinedorPalettes: List<CinedorPalette> = listOf(
    CinedorPalette(
        name = "Cinema", description = "Deep black with classic cinema red", isDark = true,
        background = Color(0xFF0E0C0D), surface = Color(0xFF171415), surfaceVariant = Color(0xFF221D1E),
        card = Color(0xFF1C1819), border = Color(0xFF2F2829),
        accent = Color(0xFFE50914), accentDark = Color(0xFFB00610), accentSoft = Color(0xFF3A1416),
        blush = Color(0xFF1A1012),
        textPrimary = Color(0xFFF5F2F2), textSecondary = Color(0xFFB3AAAB), textMuted = Color(0xFF7D7476),
        chipBg = Color(0xFF221D1E), chipBorder = Color(0xFF3A3233)
    ),
    CinedorPalette(
        name = "Midnight", description = "Navy night with electric blue", isDark = true,
        background = Color(0xFF0B0F1A), surface = Color(0xFF121828), surfaceVariant = Color(0xFF1A2238),
        card = Color(0xFF161D2F), border = Color(0xFF26304A),
        accent = Color(0xFF3B82F6), accentDark = Color(0xFF1D4ED8), accentSoft = Color(0xFF14234A),
        blush = Color(0xFF0E1527),
        textPrimary = Color(0xFFEEF2FF), textSecondary = Color(0xFFA6B0C8), textMuted = Color(0xFF6F7A94),
        chipBg = Color(0xFF1A2238), chipBorder = Color(0xFF2A3552)
    ),
    CinedorPalette(
        name = "Emerald", description = "Dark forest with fresh green", isDark = true,
        background = Color(0xFF0A110E), surface = Color(0xFF101A15), surfaceVariant = Color(0xFF16241D),
        card = Color(0xFF14201A), border = Color(0xFF22342B),
        accent = Color(0xFF10B981), accentDark = Color(0xFF047857), accentSoft = Color(0xFF0F2A20),
        blush = Color(0xFF0C1712),
        textPrimary = Color(0xFFECFDF5), textSecondary = Color(0xFFA3B8AE), textMuted = Color(0xFF6B8076),
        chipBg = Color(0xFF16241D), chipBorder = Color(0xFF26392F)
    ),
    CinedorPalette(
        name = "Sunset", description = "Warm dusk with glowing orange", isDark = true,
        background = Color(0xFF120D0A), surface = Color(0xFF1B1410), surfaceVariant = Color(0xFF261C16),
        card = Color(0xFF211813), border = Color(0xFF3A2A20),
        accent = Color(0xFFF97316), accentDark = Color(0xFFC2410C), accentSoft = Color(0xFF3A1E0E),
        blush = Color(0xFF1A110B),
        textPrimary = Color(0xFFFFF4EC), textSecondary = Color(0xFFC2AFA3), textMuted = Color(0xFF8A766A),
        chipBg = Color(0xFF261C16), chipBorder = Color(0xFF3E2E24)
    ),
    CinedorPalette(
        name = "Royal", description = "Velvet dark with royal purple", isDark = true,
        background = Color(0xFF0F0B16), surface = Color(0xFF171122), surfaceVariant = Color(0xFF211932),
        card = Color(0xFF1C1529), border = Color(0xFF2F2542),
        accent = Color(0xFFA855F7), accentDark = Color(0xFF7E22CE), accentSoft = Color(0xFF2A1645),
        blush = Color(0xFF150F20),
        textPrimary = Color(0xFFF5EEFF), textSecondary = Color(0xFFB6A9C8), textMuted = Color(0xFF7D7092),
        chipBg = Color(0xFF211932), chipBorder = Color(0xFF352A4A)
    ),
    CinedorPalette(
        name = "Daylight", description = "Bright warm paper, ink text and red accents", isDark = false,
        background = Color(0xFFFBF7F6), surface = Color(0xFFFFFFFF), surfaceVariant = Color(0xFFF1EBEA),
        card = Color(0xFFFFFFFF), border = Color(0xFFE4DCDB),
        accent = Color(0xFFD70F1B), accentDark = Color(0xFFA80B14), accentSoft = Color(0xFFF9D9DB),
        blush = Color(0xFFF6E6E6),
        textPrimary = Color(0xFF16171B), textSecondary = Color(0xFF5E636E), textMuted = Color(0xFF8D919B),
        chipBg = Color(0xFFEFE8E7), chipBorder = Color(0xFFD9D0CF)
    ),
    CinedorPalette(
        name = "Ocean", description = "Deep sea dark with calm teal", isDark = true,
        background = Color(0xFF081213), surface = Color(0xFF0F1B1C), surfaceVariant = Color(0xFF152627),
        card = Color(0xFF122122), border = Color(0xFF213637),
        accent = Color(0xFF14B8A6), accentDark = Color(0xFF0F766E), accentSoft = Color(0xFF0E2B29),
        blush = Color(0xFF0B1718),
        textPrimary = Color(0xFFEBFDFB), textSecondary = Color(0xFFA2BAB8), textMuted = Color(0xFF6A817F),
        chipBg = Color(0xFF152627), chipBorder = Color(0xFF253B3C)
    ),
    CinedorPalette(
        name = "Rose", description = "Soft dark with bright rose pink", isDark = true,
        background = Color(0xFF130B10), surface = Color(0xFF1C1118), surfaceVariant = Color(0xFF281822),
        card = Color(0xFF22141D), border = Color(0xFF3A2431),
        accent = Color(0xFFEC4899), accentDark = Color(0xFFBE185D), accentSoft = Color(0xFF3D1229),
        blush = Color(0xFF1A0E15),
        textPrimary = Color(0xFFFFF0F7), textSecondary = Color(0xFFC4A9B8), textMuted = Color(0xFF8C7180),
        chipBg = Color(0xFF281822), chipBorder = Color(0xFF402937)
    ),
    CinedorPalette(
        name = "Gold", description = "Rich black with shining gold", isDark = true,
        background = Color(0xFF100E08), surface = Color(0xFF19160D), surfaceVariant = Color(0xFF242013),
        card = Color(0xFF1F1B10), border = Color(0xFF38311C),
        accent = Color(0xFFEAB308), accentDark = Color(0xFFA16207), accentSoft = Color(0xFF332A0A),
        blush = Color(0xFF17130A),
        textPrimary = Color(0xFFFFFAEB), textSecondary = Color(0xFFC2B89C), textMuted = Color(0xFF8A8066),
        chipBg = Color(0xFF242013), chipBorder = Color(0xFF3C3420)
    ),
    CinedorPalette(
        name = "Sky", description = "Night sky with bright cyan", isDark = true,
        background = Color(0xFF07111A), surface = Color(0xFF0D1A26), surfaceVariant = Color(0xFF132535),
        card = Color(0xFF10202E), border = Color(0xFF1F3447),
        accent = Color(0xFF06B6D4), accentDark = Color(0xFF0E7490), accentSoft = Color(0xFF0B2A36),
        blush = Color(0xFF0A1621),
        textPrimary = Color(0xFFECFBFF), textSecondary = Color(0xFFA2B5C2), textMuted = Color(0xFF6A7E8C),
        chipBg = Color(0xFF132535), chipBorder = Color(0xFF233A4E)
    ),
    CinedorPalette(
        name = "Indigo", description = "Ink dark with glowing indigo", isDark = true,
        background = Color(0xFF0C0C18), surface = Color(0xFF131325), surfaceVariant = Color(0xFF1C1C34),
        card = Color(0xFF17172C), border = Color(0xFF292946),
        accent = Color(0xFF6366F1), accentDark = Color(0xFF4338CA), accentSoft = Color(0xFF1E1E4A),
        blush = Color(0xFF111122),
        textPrimary = Color(0xFFF0F0FF), textSecondary = Color(0xFFAAAAC8), textMuted = Color(0xFF727294),
        chipBg = Color(0xFF1C1C34), chipBorder = Color(0xFF2E2E50)
    ),
    CinedorPalette(
        name = "Snow", description = "Clean white with cool blue accents", isDark = false,
        background = Color(0xFFF5F8FC), surface = Color(0xFFFFFFFF), surfaceVariant = Color(0xFFE9EEF5),
        card = Color(0xFFFFFFFF), border = Color(0xFFD9E1EC),
        accent = Color(0xFF2563EB), accentDark = Color(0xFF1E40AF), accentSoft = Color(0xFFDBE6FD),
        blush = Color(0xFFE6EDF9),
        textPrimary = Color(0xFF111827), textSecondary = Color(0xFF55606F), textMuted = Color(0xFF8A94A3),
        chipBg = Color(0xFFE8EDF4), chipBorder = Color(0xFFCFD8E4)
    )
)

const val DEFAULT_THEME_INDEX = 5

object ThemeState {
    var current by mutableStateOf(CinedorPalettes[DEFAULT_THEME_INDEX])
}

private val P: CinedorPalette get() = ThemeState.current

// Core accent
val CinetorRed: Color get() = P.accent
val CinetorRedDark: Color get() = P.accentDark
val CinetorRedSoft: Color get() = P.accentSoft
val CinetorBlush: Color get() = P.blush
val AccentBright: Color get() = lerp(P.accent, Color.White, 0.10f)

// Chips / sheets / misc
val ChipBg: Color get() = liquid(P.chipBg, 0.70f, 0.72f)
val ChipBorder: Color get() = P.chipBorder
val SheetBg: Color get() = if (P.isDark) P.surface else lerp(P.background, P.surfaceVariant, 0.35f)
val ShimmerBase: Color get() = if (P.isDark) P.surfaceVariant else lerp(P.surfaceVariant, P.border, 0.25f)
val RankOutline: Color get() = if (P.isDark) P.textMuted else lerp(P.textMuted, P.accentDark, 0.30f)
val NavGlassTop: Color get() = if (P.isDark) P.surface.copy(alpha = 0.97f) else Color.White.copy(alpha = 0.96f)
val NavGlassBottom: Color get() = if (P.isDark) P.background.copy(alpha = 0.95f) else P.background.copy(alpha = 0.94f)
val IsDarkTheme: Boolean get() = P.isDark

// Content drawn on top of the accent or on top of artwork/video
val OnAccent = Color.White
val OnMediaText = Color.White
val OnMediaTextSecondary = Color(0xFFE2E4EA)

// Dark "media" cards (live TV / sports tiles)
val MediaCardDark = Color(0xFF15171D)
val MediaCardDarkEnd = Color(0xFF0D0E12)

// Surface hierarchy
val ObsidianBackground: Color get() = P.background
val ObsidianSurface: Color get() = P.surface
val ObsidianSurfaceVariant: Color get() = liquid(P.surfaceVariant, 0.74f, 0.70f)
val ObsidianCard: Color get() = liquid(P.card, 0.72f, 0.66f)

/** Opaque versions, for places that must hide what is behind them (video player, sheets). */
val SolidCard: Color get() = P.card
val SolidSurfaceVariant: Color get() = P.surfaceVariant

/**
 * Liquid Glass: cards and chips are slightly see-through, so the soft colour lights of the
 * screen background glow through them like frosted glass. A touch of white keeps the glass
 * bright; alpha stays high enough that text is always easy to read.
 */
private fun liquid(c: Color, darkAlpha: Float, lightAlpha: Float): Color =
    // Solid colour that looks like the glass tint over the background. (See-through colours made
    // phones draw pale boxes where a card has a shadow, so the real glass is drawn by the
    // glass modifiers in LiquidGlass.kt instead.)
    if (P.isDark) lerp(c, Color.White, 0.04f).copy(alpha = darkAlpha).compositeOver(P.background)
    else lerp(c, Color.White, 0.35f).copy(alpha = lightAlpha).compositeOver(P.background)
val ObsidianBorder: Color get() = P.border

// Former logo gradient tokens -> accent family
val CinedorViolet: Color get() = P.accentDark
val CinedorMagenta: Color get() = P.accent
val CinedorPink: Color get() = lerp(P.accent, Color.White, 0.22f)
val CinedorGradientColors: List<Color> get() = listOf(AccentBright, P.accentDark)
val CinedorNavSurface: Color get() = P.surface
val CinedorTintedSurface: Color get() = P.accentSoft

// Semantic accents
val CrimsonPrimary: Color get() = P.accent
val CrimsonPrimaryDark: Color get() = P.accentDark
val CrimsonContainer: Color get() = P.accentSoft

val CinemaGold = Color(0xFFE0A100)
val CinemaGoldContainer: Color get() = if (P.isDark) Color(0xFF2D2206) else Color(0xFFFFF3D6)

val LiveEmerald: Color get() = P.accent
val LiveEmeraldContainer: Color get() = P.accentSoft

val ElectricCyan = Color(0xFF0E8BD1)

// Text
val TextPrimary: Color get() = P.textPrimary
val TextSecondary: Color get() = P.textSecondary
val TextMuted: Color get() = P.textMuted

val ErrorRed: Color get() = P.accent
val ErrorContainer: Color get() = P.accentSoft

// ---------------------------------------------------------------------------
// Fixed dark palette for full-screen video contexts (player, shorts feed)
// ---------------------------------------------------------------------------
val MediaBackground = Color(0xFF0B0C0F)
val MediaSurface = Color(0xFF13151A)
val MediaSurfaceVariant = Color(0xFF1A1D24)
val MediaCard = Color(0xFF1B1E23)
val MediaBorder = Color(0xFF2A2E37)
val MediaTextPrimary = Color(0xFFF6F7FA)
val MediaTextSecondary = Color(0xFFA5AAB5)
val MediaTextMuted = Color(0xFF727785)
