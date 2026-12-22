package com.deckknob.app.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.deckknob.app.ui.theme.DeckKnobYellow
import kotlin.math.PI
import kotlin.math.sin

private data class SnowParticle(
    val xFraction: Float,
    val yOffset: Float,
    val speed: Float,
    val radiusDp: Float,
    val swayPx: Float,
    val alpha: Float,
    val isForeground: Boolean
)

/**
 * Lightweight, non-interactive 3D-parallax Christmas overlay:
 * - Multi-depth falling snowfall with soft bokeh glow on foreground flakes.
 * - Delicate top festive fairy-light garland with staggered breathing shimmer.
 */
@Composable
fun ChristmasOverlay(
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    if (!enabled) return

    val particles = remember {
        List(32) { i ->
            val seed = ((i * 9301 + 49297) % 233280).toFloat() / 233280f
            val seed2 = (((i * 4217 + 13719) % 233280).toFloat()) / 233280f
            val isFg = i >= 24
            SnowParticle(
                xFraction = seed,
                yOffset = seed2,
                speed = if (isFg) 1.6f else if (i >= 14) 1.0f else 0.65f,
                radiusDp = if (isFg) 4.2f + seed * 2.4f else if (i >= 14) 2.2f + seed2 * 1.4f else 1.2f + seed * 1.0f,
                swayPx = if (isFg) 42f else if (i >= 14) 26f else 14f,
                alpha = if (isFg) 0.55f else if (i >= 14) 0.48f else 0.28f,
                isForeground = isFg
            )
        }
    }

    val bulbColors = remember {
        listOf(
            Color(0xFFFFE6A7), // Warm Champagne
            Color(0xFFFF6B81), // Muted Ruby
            DeckKnobYellow,    // Signature Acid Gold
            Color(0xFF6EE7B7)  // Pine Emerald
        )
    }

    val transition = rememberInfiniteTransition(label = "christmas_overlay")
    val fallPhase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 12000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "snow_fall"
    )
    val glowPhase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "bulb_glow"
    )

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height

        // 1. Subtle top festive ambient aurora
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color(0xFFFF4D6D).copy(alpha = 0.08f),
                    DeckKnobYellow.copy(alpha = 0.05f),
                    Color.Transparent
                ),
                startY = 0f,
                endY = 140.dp.toPx()
            )
        )

        // 2. Curved fairy-light wire along top edge
        val garlandY = 18.dp.toPx()
        val wirePath = Path().apply {
            moveTo(0f, garlandY - 4f)
            val segs = 6
            val segW = w / segs
            for (s in 0 until segs) {
                val startX = s * segW
                val endX = startX + segW
                quadraticBezierTo(
                    startX + segW / 2f,
                    garlandY + if (s % 2 == 0) 24f else 10f,
                    endX,
                    garlandY - 2f
                )
            }
        }
        drawPath(
            path = wirePath,
            color = Color(0xFF2D333B).copy(alpha = 0.85f),
            style = Stroke(width = 2.dp.toPx())
        )

        // 3. Glowing 3D bulbs
        val bulbCount = 11
        for (i in 0 until bulbCount) {
            val t = (i + 0.5f) / bulbCount
            val bx = t * w
            val by = garlandY + if (i % 2 == 0) 8f else 18f
            val color = bulbColors[i % bulbColors.size]
            val pulse = 0.7f + 0.3f * sin(glowPhase + i * 1.1f)
            // Soft outer halo
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(color.copy(alpha = 0.5f * pulse), Color.Transparent),
                    center = Offset(bx, by),
                    radius = 16.dp.toPx() * pulse
                ),
                radius = 16.dp.toPx() * pulse,
                center = Offset(bx, by)
            )
            // Bulb glass body
            drawCircle(
                color = color.copy(alpha = 0.92f),
                radius = 3.8.dp.toPx(),
                center = Offset(bx, by)
            )
            // 3D specular highlight dot
            drawCircle(
                color = Color.White.copy(alpha = 0.85f),
                radius = 1.3.dp.toPx(),
                center = Offset(bx - 1.dp.toPx(), by - 1.dp.toPx())
            )
        }

        // 4. Multi-depth 3D parallax snowfall
        for (p in particles) {
            val progress = (p.yOffset + fallPhase * p.speed) % 1f
            val y = -20f + progress * (h + 40f)
            val sway = sin((progress * 2f * PI + p.xFraction * 10f).toDouble()).toFloat() * p.swayPx
            val x = p.xFraction * w + sway
            val r = p.radiusDp.dp.toPx()

            if (p.isForeground) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = p.alpha),
                            Color.White.copy(alpha = p.alpha * 0.25f),
                            Color.Transparent
                        ),
                        center = Offset(x, y),
                        radius = r * 2.1f
                    ),
                    radius = r * 2.1f,
                    center = Offset(x, y)
                )
            } else {
                drawCircle(
                    color = Color(0xFFEBF4FF).copy(alpha = p.alpha),
                    radius = r,
                    center = Offset(x, y)
                )
            }
        }
    }
}
