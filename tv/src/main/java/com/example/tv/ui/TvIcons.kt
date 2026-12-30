package com.example.tv.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** The phone app's line icons (Lucide, ISC licence) as solid glass: lighter at the top, with a bright edge. */
object TvIcons {
    private val glass = Brush.linearGradient(
        0f to Color.White.copy(alpha = 0.85f), 0.48f to Color.White.copy(alpha = 0.32f), 1f to Color.White.copy(alpha = 0.55f),
        start = Offset(0f, 0f), end = Offset(0f, 24f)
    )
    private val edge = Brush.linearGradient(listOf(Color.White, Color.White.copy(alpha = 0.75f)), Offset(0f, 0f), Offset(0f, 24f))

    private fun icon(name: String, vararg paths: String): ImageVector = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
        // Open lines (a plus, an arrow) have nothing to fill.
        paths.forEach {
            addPath(
                addPathNodes(it), fill = if (name in LINES) null else glass, stroke = edge,
                strokeLineWidth = if (name in LINES) 2.2f else 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round
            )
        }
    }.build()

    private val LINES get() = setOf("download", "plus", "back", "check", "rew", "fwd")

    val Home = icon("home",
        "M15 21v-8a1 1 0 0 0-1-1h-4a1 1 0 0 0-1 1v8",
        "M3 10a2 2 0 0 1 .709-1.528l7-6a2 2 0 0 1 2.582 0l7 6A2 2 0 0 1 21 10v9a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z"
    )
    val Search = icon("search",
        "M3 11a8 8 0 1 0 16 0a8 8 0 1 0-16 0",
        "m21 21-4.3-4.3"
    )
    val Movies = icon("movies",
        "M20.2 6 3 11l-.9-2.4c-.3-1.1.3-2.2 1.3-2.5l13.5-4c1.1-.3 2.2.3 2.5 1.3Z",
        "m6.2 5.3 3.1 3.9",
        "m12.4 3.4 3.1 4",
        "M3 11h18v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2Z"
    )
    val Series = icon("series",
        "M4 3h16a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2z",
        "M8 21h8",
        "M12 17v4"
    )
    val Anime = icon("anime",
        "M11.017 2.814a1 1 0 0 1 1.966 0l1.051 5.558a2 2 0 0 0 1.594 1.594l5.558 1.051a1 1 0 0 1 0 1.966l-5.558 1.051a2 2 0 0 0-1.594 1.594l-1.051 5.558a1 1 0 0 1-1.966 0l-1.051-5.558a2 2 0 0 0-1.594-1.594l-5.558-1.051a1 1 0 0 1 0-1.966l5.558-1.051a2 2 0 0 0 1.594-1.594z",
        "M20 2v4",
        "M22 4h-4",
        "M2 20a2 2 0 1 0 4 0a2 2 0 1 0-4 0"
    )
    val Live = icon("live",
        "m17 2-5 5-5-5",
        "M4 7h16a2 2 0 0 1 2 2v11a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V9a2 2 0 0 1 2-2z"
    )
    val Bookmark = icon("list",
        "m19 21-7-4-7 4V5a2 2 0 0 1 2-2h10a2 2 0 0 1 2 2v16z"
    )
    val Settings = icon("settings",
        "M20 7h-9",
        "M14 17H5",
        "M14 17a3 3 0 1 0 6 0a3 3 0 1 0-6 0",
        "M4 7a3 3 0 1 0 6 0a3 3 0 1 0-6 0"
    )
    val Palette = icon("palette",
        "M12 22a10 10 0 1 1 10-10c0 2.500-2 4-4.200 4h-2.300a2 2 0 0 0-1.500 3.300A1.650 1.650 0 0 1 12 22z",
        "M13 6.500h.01", "M17 10h.01", "M8 7.500h.01", "M6.500 12h.01"
    )
    val Snow = icon("snow",
        "M12 2v20", "M3.340 7l17.320 10", "M20.660 7L3.340 17",
        "M9 4l3 3 3-3", "M9 20l3-3 3 3", "M3.200 11l4.100-1.100L6.200 5.800", "M20.800 13l-4.100 1.100 1.100 4.100", "M6.200 18.200l1.100-4.100L3.200 13", "M17.800 5.800l-1.100 4.100 4.100 1.100"
    )
    val Play = icon("play",
        "M6 4.2v15.6a1 1 0 0 0 1.5.86l13-7.8a1 1 0 0 0 0-1.72l-13-7.8A1 1 0 0 0 6 4.2z"
    )
    val Pause = icon("pause",
        "M7 4h2.500v16H7z",
        "M14.500 4H17v16h-2.500z"
    )
    val Plus = icon("plus",
        "M5 12h14",
        "M12 5v14"
    )
    val Info = icon("info",
        "M2 12a10 10 0 1 0 20 0a10 10 0 1 0-20 0",
        "M12 16v-4",
        "M12 8h.01"
    )
    val Back = icon("back",
        "m12 19-7-7 7-7",
        "M19 12H5"
    )
    val Check = icon("check",
        "M20 6 9 17l-5-5"
    )
    val Sound = icon("sound",
        "M11 5 6 9H2v6h4l5 4z",
        "M15.500 8.500a5 5 0 0 1 0 7",
        "M19 5a10 10 0 0 1 0 14"
    )
    val Captions = icon("cc",
        "M4 5h16a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V7a2 2 0 0 1 2-2z",
        "M7 15h4",
        "M15 15h2",
        "M7 11h2",
        "M13 11h4"
    )
    val Quality = icon("hd", "M4 14h3v6H4z", "M10.5 9h3v11h-3z", "M17 4h3v16h-3z")
    val Next = icon("next",
        "m5 4 10 8-10 8z",
        "M19 5v14"
    )
    val Rewind = icon("rew",
        "m11 17-5-5 5-5",
        "m18 17-5-5 5-5"
    )
    val Forward = icon("fwd",
        "m6 17 5-5-5-5",
        "m13 17 5-5-5-5"
    )
    val Heart = icon("heart",
        "M2 9.5a5.5 5.5 0 0 1 9.591-3.676.56.56 0 0 0 .818 0A5.49 5.49 0 0 1 22 9.5c0 2.29-1.5 4-3 5.5l-5.492 5.313a2 2 0 0 1-3 .019L5 15c-1.5-1.5-3-3.2-3-5.5"
    )
    val Server = icon("server",
        "M4 3h16a2 2 0 0 1 2 2v3a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2z",
        "M4 14h16a2 2 0 0 1 2 2v3a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2v-3a2 2 0 0 1 2-2z",
        "M6 6.500h.01",
        "M6 17.500h.01"
    )
    val Globe = icon("globe",
        "M2 12a10 10 0 1 0 20 0a10 10 0 1 0-20 0",
        "M12 2a15 15 0 0 1 0 20a15 15 0 0 1 0-20",
        "M2 12h20"
    )
    val Shield = icon("shield",
        "M20 13c0 5-3.500 7.500-7.660 8.950a1 1 0 0 1-.67-.01C7.500 20.500 4 18 4 13V6a1 1 0 0 1 1-1c2 0 4.500-1.200 6.240-2.720a1.170 1.170 0 0 1 1.520 0C14.510 3.810 17 5 19 5a1 1 0 0 1 1 1z"
    )
    val Reload = icon("reload",
        "M3 12a9 9 0 0 1 15.500-6.200L21 8",
        "M21 3v5h-5",
        "M21 12a9 9 0 0 1-15.500 6.200L3 16",
        "M3 21v-5h5"
    )
    val Star = icon("star",
        "M12 2.500l2.900 6 6.600.9-4.800 4.600 1.200 6.500L12 17.400l-5.900 3.100 1.200-6.500L2.500 9.400l6.600-.9z"
    )
    val Download = icon("download", "M12 3v12", "M7 10.5l5 5 5-5", "M4 20h16")
    val Phone = icon("phone", "M7 2h10a2 2 0 0 1 2 2v16a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2z", "M12 18h.01")
}
