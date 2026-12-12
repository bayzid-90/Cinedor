package com.example.ui.components

import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.example.ui.theme.CinetorRed
import com.example.ui.theme.OnAccent

/**
 * Switch colours for the whole app. Off must be as easy to see as on:
 * a light thumb on a faint track with a clear rim, on any theme background.
 */
@Composable
fun cinedorSwitchColors(onTrack: Color = CinetorRed): SwitchColors {
    // Light themes get the same look in dark ink, so the off switch never fades into the page.
    val ink = if (com.example.ui.theme.ThemeState.current.isDark) Color.White else Color(0xFF2A2522)
    return SwitchDefaults.colors(
        checkedThumbColor = OnAccent,
        checkedTrackColor = onTrack,
        checkedBorderColor = Color.Transparent,
        uncheckedThumbColor = if (ink == Color.White) Color.White.copy(alpha = 0.92f) else ink.copy(alpha = 0.7f),
        uncheckedTrackColor = ink.copy(alpha = if (ink == Color.White) 0.16f else 0.08f),
        uncheckedBorderColor = ink.copy(alpha = 0.55f)
    )
}
