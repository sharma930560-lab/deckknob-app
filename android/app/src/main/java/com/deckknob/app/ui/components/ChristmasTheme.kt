package com.deckknob.app.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.deckknob.app.R
import kotlin.math.PI
import kotlin.math.sin

/**
 * Shared DECKKNOB × Christmas Wonderland palette tokens (mirrors website CSS vars).
 */
object DeckKnobChristmasPalette {
    val MidnightBlack = Color(0xFF08090D)
    val DeepRed = Color(0xFF8B1025)
    val VelvetRed = Color(0xFFC32135)
    val Emerald = Color(0xFF087653)
    val DeepPine = Color(0xFF063F32)
    val ChampagneGold = Color(0xFFD8B46A)
    val WarmWhite = Color(0xFFFFF8EE)
    val IceBlue = Color(0xFFBDEBFF)
    val DeckKnobYellow = Color(0xFFDFE104)

    fun storyRingBrush(): Brush = Brush.sweepGradient(
        listOf(VelvetRed, ChampagneGold, Emerald, DeckKnobYellow, VelvetRed)
    )

    fun featuredBorderBrush(): Brush = Brush.linearGradient(
        listOf(
            ChampagneGold.copy(alpha = 0.55f),
            VelvetRed.copy(alpha = 0.45f),
            Emerald.copy(alpha = 0.45f),
            ChampagneGold.copy(alpha = 0.35f)
        )
    )
}

/**
 * Animated 5-bar festival equalizer for headers, Music Studio & hero banners.
 */
@Composable
fun ChristmasEqualizerBars(
    modifier: Modifier = Modifier,
    barCount: Int = 5,
    maxHeightDp: Float = 20f
) {
    val transition = rememberInfiniteTransition(label = "xmas_eq")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "eq_phase"
    )

    Canvas(modifier = modifier.height(maxHeightDp.dp).width((barCount * 7).dp)) {
        val barW = size.width / (barCount * 1.8f)
        val gap = (size.width - barW * barCount) / (barCount - 1).coerceAtLeast(1)
        for (i in 0 until barCount) {
            val factor = 0.25f + 0.75f * ((sin(phase + i * 0.9f) + 1f) / 2f)
            val barH = size.height * factor
            val x = i * (barW + gap)
            val color = when (i % 3) {
                0 -> DeckKnobChristmasPalette.DeckKnobYellow
                1 -> DeckKnobChristmasPalette.ChampagneGold
                else -> DeckKnobChristmasPalette.IceBlue
            }
            drawRoundRect(
                color = color,
                topLeft = Offset(x, size.height - barH),
                size = Size(barW, barH),
                cornerRadius = CornerRadius(barW / 2f, barW / 2f)
            )
        }
    }
}

/**
 * Compact cinematic Christmas DJ festival hero card for the Feed header.
 */
@Composable
fun ChristmasHeroCard(
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "xmas_hero")
    val sweep by transition.animateFloat(
        initialValue = -0.3f,
        targetValue = 1.3f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "hero_sweep"
    )

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 8.dp),
        shape = RoundedCornerShape(20.dp),
        color = DeckKnobChristmasPalette.MidnightBlack,
        border = BorderStroke(1.dp, DeckKnobChristmasPalette.featuredBorderBrush()),
        shadowElevation = 6.dp
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(132.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(DeckKnobChristmasPalette.MidnightBlack)
        ) {
            // Bespoke winter DJ festival editorial artwork
            Image(
                painter = painterResource(id = R.drawable.christmas_festival_hero),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alpha = 0.62f,
                modifier = Modifier.fillMaxSize()
            )
            // Deep crimson / midnight / pine atmospheric grading
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                DeckKnobChristmasPalette.MidnightBlack.copy(alpha = 0.85f),
                                DeckKnobChristmasPalette.DeepRed.copy(alpha = 0.35f),
                                DeckKnobChristmasPalette.DeepPine.copy(alpha = 0.55f),
                                DeckKnobChristmasPalette.MidnightBlack.copy(alpha = 0.85f)
                            )
                        )
                    )
            )
            // Subtle sweeping golden stage spotlight
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cx = size.width * sweep
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            DeckKnobChristmasPalette.ChampagneGold.copy(alpha = 0.22f),
                            Color.Transparent
                        ),
                        center = Offset(cx, size.height * 0.15f),
                        radius = size.width * 0.45f
                    ),
                    radius = size.width * 0.45f,
                    center = Offset(cx, size.height * 0.15f)
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "WINTER FESTIVAL EDITION",
                        color = DeckKnobChristmasPalette.ChampagneGold,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 1.6.sp
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "FEEL THE CHRISTMAS BEAT",
                        color = DeckKnobChristmasPalette.WarmWhite,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 0.4.sp
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = "Where Christmas meets the rhythm.",
                        color = DeckKnobChristmasPalette.IceBlue.copy(alpha = 0.82f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.White.copy(alpha = 0.06f)),
                    contentAlignment = Alignment.Center
                ) {
                    ChristmasEqualizerBars(barCount = 5, maxHeightDp = 22f)
                }
            }
        }
    }
}
