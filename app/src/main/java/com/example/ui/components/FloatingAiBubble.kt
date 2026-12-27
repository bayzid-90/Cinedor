package com.example.ui.components

import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.material.icons.rounded.Close
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.example.ui.theme.AccentBright
import com.example.ui.theme.CinetorRed
import com.example.ui.theme.CinetorRedDark
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** On/off for the floating bubble: drag it onto the ✕ to hide it, turn it back on from Me. */
object AiBubbleState {
    var hidden by mutableStateOf(false)
        private set
    private var loaded = false
    fun load(context: Context) {
        if (loaded) return
        loaded = true
        hidden = context.getSharedPreferences("cinedor_ai_bubble", Context.MODE_PRIVATE).getBoolean("hidden", false)
    }
    fun set(context: Context, hide: Boolean) {
        loaded = true
        hidden = hide
        context.getSharedPreferences("cinedor_ai_bubble", Context.MODE_PRIVATE).edit().putBoolean("hidden", hide).apply()
    }
}

/**
 * A round Cinedor logo that floats over the app: tap it to open Cinedor Ai, drag it anywhere with your
 * finger (it settles on the nearest side of the screen). The red dot shows until Cinedor Ai is opened once.
 */
@Composable
fun BoxScope.FloatingAiBubble(areaWidthPx: Float, areaHeightPx: Float, onOpen: () -> Unit) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val prefs = remember { context.getSharedPreferences("cinedor_ai_bubble", Context.MODE_PRIVATE) }
    val sizePx = with(density) { 58.dp.toPx() }
    val margin = with(density) { 8.dp.toPx() }
    val minY = with(density) { 90.dp.toPx() }
    val maxY = (areaHeightPx - with(density) { 170.dp.toPx() }).coerceAtLeast(minY)
    val maxX = (areaWidthPx - sizePx - margin).coerceAtLeast(margin)
    // While dragging, a ✕ appears at the bottom centre: drop the bubble on it to hide it.
    val dragMaxY = (areaHeightPx - with(density) { 120.dp.toPx() }).coerceAtLeast(maxY)
    val targetSizePx = with(density) { 64.dp.toPx() }
    val targetCx = areaWidthPx / 2f
    val targetCy = areaHeightPx - with(density) { 150.dp.toPx() }
    var dragging by remember { mutableStateOf(false) }

    val x = remember { Animatable(prefs.getFloat("x", 1f).coerceIn(0f, 1f).let { if (it >= 0.5f) maxX else margin }) }
    var y by remember { mutableStateOf((prefs.getFloat("y", 0.62f).coerceIn(0f, 1f) * areaHeightPx).coerceIn(minY, maxY)) }
    var seen by remember { mutableStateOf(prefs.getBoolean("opened", false)) }
    val scope = rememberCoroutineScope()
    // Rotating the phone or resizing: keep it on screen.
    LaunchedEffect(maxX, maxY) {
        x.snapTo(x.value.coerceIn(margin, maxX))
        y = y.coerceIn(minY, maxY)
    }

    fun overTarget(): Boolean {
        val dx = x.value + sizePx / 2f - targetCx
        val dy = y + sizePx / 2f - targetCy
        return dx * dx + dy * dy < targetSizePx * targetSizePx
    }
    if (dragging) {
        val near = overTarget()
        Box(
            Modifier
                .align(Alignment.TopStart)
                .offset { IntOffset((targetCx - targetSizePx / 2f).roundToInt(), (targetCy - targetSizePx / 2f).roundToInt()) }
                .size(if (near) 72.dp else 64.dp)
                .clip(CircleShape)
                .background(if (near) Color(0xFFE5243B) else Color.Black.copy(alpha = 0.6f))
                .border(2.dp, Color.White.copy(alpha = if (near) 0.9f else 0.5f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            androidx.compose.material3.Icon(
                androidx.compose.material.icons.Icons.Rounded.Close, contentDescription = "Remove",
                tint = Color.White, modifier = Modifier.size(30.dp)
            )
        }
    }

    Box(
        modifier = Modifier
            .align(Alignment.TopStart)
            .offset { IntOffset(x.value.roundToInt(), y.roundToInt()) }
            .size(58.dp)
            .shadow(10.dp, CircleShape, spotColor = Color.Black, ambientColor = Color.Black)
            .clip(CircleShape)
            .background(Color(0xFF14101F))
            .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape)
            .pointerInput(Unit) {
                detectTapGestures(onTap = {
                    seen = true
                    prefs.edit().putBoolean("opened", true).apply()
                    onOpen()
                })
            }
            .pointerInput(maxX, maxY) {
                detectDragGestures(
                    onDragStart = { dragging = true },
                    onDragCancel = { dragging = false; y = y.coerceIn(minY, maxY) },
                    onDragEnd = {
                        dragging = false
                        if (overTarget()) {
                            AiBubbleState.set(context, true)
                            com.example.i18n.Toast.makeText(context, "Cinedor Ai bubble hidden · turn it on again from Me", com.example.i18n.Toast.LENGTH_LONG).show()
                            return@detectDragGestures
                        }
                        y = y.coerceIn(minY, maxY)
                        scope.launch {
                            // Settle on the nearer side.
                            val target = if (x.value + sizePx / 2f < areaWidthPx / 2f) margin else maxX
                            x.animateTo(target, spring(dampingRatio = Spring.DampingRatioMediumBouncy))
                            prefs.edit().putFloat("x", if (target == margin) 0f else 1f).putFloat("y", y / areaHeightPx).apply()
                        }
                    }
                ) { change, drag ->
                    change.consume()
                    scope.launch { x.snapTo((x.value + drag.x).coerceIn(0f, areaWidthPx - sizePx)) }
                    y = (y + drag.y).coerceIn(minY, dragMaxY)
                }
            }
    ) {
        Image(
            painter = painterResource(com.example.R.drawable.cinedor_logo),
            contentDescription = "Cinedor Ai",
            modifier = Modifier.fillMaxSize().padding(10.dp)
        )
        if (!seen) {
            Box(
                Modifier.align(Alignment.TopEnd).padding(4.dp).size(13.dp)
                    .clip(CircleShape).background(Color(0xFF1A1030)).padding(2.dp).clip(CircleShape).background(Color(0xFFFF2D4F))
            )
        }
    }
}
