package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.lerp
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.CinetorRed
import com.example.ui.theme.CinetorRedDark
import com.example.ui.theme.AccentBright
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Premium entry screen: rich aurora light in the theme colour slowly turns behind a large
 * glowing logo, a bold CINEDOR wordmark with a light sweep, and a glowing progress bar at the bottom.
 */
@Composable
fun CinedorSplash(onFinished: () -> Unit) {
    val accent = CinetorRed
    val accentDark = CinetorRedDark
    val bright = AccentBright
    val base = lerp(ObsidianBackground, Color.Black, 0.6f)

    val appear = remember { Animatable(0f) }
    val logoScale = remember { Animatable(0.7f) }
    val shine = remember { Animatable(-1.2f) }
    val wordAlpha = remember { Animatable(0f) }
    val wordLift = remember { Animatable(18f) }
    val badgeAlpha = remember { Animatable(0f) }
    val badgeScale = remember { Animatable(0.8f) }
    val progress = remember { Animatable(0f) }

    val loop = rememberInfiniteTransition(label = "splash")
    val turn by loop.animateFloat(0f, 360f, infiniteRepeatable(tween(9000, easing = LinearEasing)), label = "turn")
    val pulse by loop.animateFloat(0.8f, 1f, infiniteRepeatable(tween(1200, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "pulse")

    LaunchedEffect(Unit) {
        launch { appear.animateTo(1f, tween(600, easing = FastOutSlowInEasing)) }
        launch { logoScale.animateTo(1f, spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessLow)) }
        launch { progress.animateTo(1f, tween(2100, easing = FastOutSlowInEasing)) }
        delay(380)
        launch { wordAlpha.animateTo(1f, tween(550)) }
        launch { wordLift.animateTo(0f, tween(650, easing = FastOutSlowInEasing)) }
        launch { shine.animateTo(2.2f, tween(1100, easing = FastOutSlowInEasing)) }
        delay(380)
        launch { badgeAlpha.animateTo(1f, tween(450)) }
        badgeScale.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMediumLow))
        delay(800)
        onFinished()
    }

    Box(modifier = Modifier.fillMaxSize().background(base), contentAlignment = Alignment.Center) {
        // turning aurora behind the logo
        Canvas(modifier = Modifier.fillMaxSize().alpha(appear.value)) {
            val c = Offset(size.width / 2, size.height * 0.42f)
            val r = size.width * 0.62f
            // two colour lights slowly orbit the logo
            val rad = Math.toRadians(turn.toDouble())
            val o = r * 0.38f
            val b1 = Offset(c.x + (kotlin.math.cos(rad) * o).toFloat(), c.y + (kotlin.math.sin(rad) * o * 0.8f).toFloat())
            val b2 = Offset(c.x - (kotlin.math.cos(rad) * o).toFloat(), c.y - (kotlin.math.sin(rad) * o * 0.8f).toFloat())
            drawCircle(Brush.radialGradient(listOf(bright.copy(alpha = 0.42f), Color.Transparent), center = b1, radius = r * 0.8f), radius = r * 0.8f, center = b1)
            drawCircle(Brush.radialGradient(listOf(accentDark.copy(alpha = 0.50f), Color.Transparent), center = b2, radius = r * 0.85f), radius = r * 0.85f, center = b2)
            drawCircle(
                Brush.radialGradient(listOf(accent.copy(alpha = 0.35f * pulse), Color.Transparent), center = c, radius = r * 0.75f),
                radius = r * 0.75f, center = c
            )
            drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent, Color.Black.copy(alpha = 0.6f))))
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Image(
                painter = painterResource(id = R.drawable.cinedor_logo),
                contentDescription = "Cinedor",
                modifier = Modifier
                    .size(168.dp)
                    .graphicsLayer {
                        alpha = appear.value
                        scaleX = logoScale.value; scaleY = logoScale.value
                        compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen
                    }
                    .drawWithContent {
                        drawContent()
                        val x = size.width * shine.value
                        drawRect(
                            Brush.linearGradient(
                                listOf(Color.Transparent, Color.White.copy(alpha = 0.6f), Color.Transparent),
                                start = Offset(x - size.width * 0.25f, 0f),
                                end = Offset(x + size.width * 0.25f, size.height)
                            ),
                            blendMode = androidx.compose.ui.graphics.BlendMode.SrcAtop
                        )
                    }
            )
            Spacer(modifier = Modifier.height(26.dp))
            Text(
                text = "CINEDOR",
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontSize = 40.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 6.sp,
                    brush = Brush.verticalGradient(listOf(Color.White, lerp(Color.White, bright, 0.45f)))
                ),
                modifier = Modifier
                    .padding(start = 6.dp)
                    .graphicsLayer { alpha = wordAlpha.value; translationY = wordLift.value.dp.toPx() }
            )
        }

        Column(
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 46.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(Modifier.width(160.dp).height(4.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.10f))) {
                Box(
                    Modifier.fillMaxWidth(progress.value).height(4.dp).clip(CircleShape)
                        .background(Brush.horizontalGradient(listOf(accentDark, accent, bright)))
                )
            }
            Spacer(Modifier.height(12.dp))
            Text(
                text = "Movies  •  Series  •  Anime  •  Live TV",
                style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 1.sp),
                color = Color.White.copy(alpha = 0.55f),
                modifier = Modifier.alpha(badgeAlpha.value)
            )
        }
    }
}
