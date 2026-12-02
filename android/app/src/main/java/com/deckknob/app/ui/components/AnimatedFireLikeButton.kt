package com.deckknob.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Whatshot
import androidx.compose.material.icons.outlined.Whatshot
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.deckknob.app.ui.theme.DeckKnobYellow

private val FlameAuraOrange = Color(0xFFFF9100)

/**
 * Reusable animated Fire Like button preserving DECKKNOB's existing flame/fire icon
 * with a yellow-orange aura pulse and pop/bounce transition on activation.
 */
@Composable
fun AnimatedFireLikeButton(
    isLiked: Boolean,
    likesCount: Int,
    onToggleLike: () -> Unit,
    modifier: Modifier = Modifier,
    isPending: Boolean = false,
    showCount: Boolean = true,
    iconSize: Dp = 24.dp
) {
    val haptic = LocalHapticFeedback.current
    val scale = remember { Animatable(1f) }
    var previousLiked by remember { mutableStateOf(isLiked) }

    LaunchedEffect(isLiked) {
        if (isLiked && !previousLiked) {
            scale.snapTo(0.85f)
            scale.animateTo(
                targetValue = 1.32f,
                animationSpec = tween(durationMillis = 130, easing = FastOutSlowInEasing)
            )
            scale.animateTo(
                targetValue = 1.0f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMedium
                )
            )
        } else if (!isLiked && previousLiked) {
            scale.animateTo(
                targetValue = 0.9f,
                animationSpec = tween(durationMillis = 100)
            )
            scale.animateTo(
                targetValue = 1.0f,
                animationSpec = tween(durationMillis = 150)
            )
        }
        previousLiked = isLiked
    }

    val auraAlpha by animateFloatAsState(
        targetValue = if (isLiked) 0.55f else 0f,
        animationSpec = tween(durationMillis = 260),
        label = "FlameAuraAlpha"
    )

    val iconTint by animateColorAsState(
        targetValue = if (isLiked) DeckKnobYellow else Color.White,
        animationSpec = tween(durationMillis = 220),
        label = "FlameIconTint"
    )

    val labelText = if (isLiked) "Unlike post" else "Like post"

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .defaultMinSize(minHeight = 44.dp)
            .clickable(
                enabled = !isPending,
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onToggleLike()
            }
            .padding(horizontal = 4.dp, vertical = 6.dp)
            .semantics { contentDescription = labelText }
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(iconSize + 10.dp)
        ) {
            if (auraAlpha > 0.01f) {
                Box(
                    modifier = Modifier
                        .size(iconSize + 10.dp)
                        .alpha(auraAlpha)
                        .scale(scale.value * 1.08f)
                        .background(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    DeckKnobYellow.copy(alpha = 0.65f),
                                    FlameAuraOrange.copy(alpha = 0.35f),
                                    Color.Transparent
                                )
                            ),
                            shape = CircleShape
                        )
                )
            }

            Icon(
                imageVector = if (isLiked) Icons.Filled.Whatshot else Icons.Outlined.Whatshot,
                contentDescription = labelText,
                tint = iconTint,
                modifier = Modifier
                    .size(iconSize)
                    .scale(scale.value)
            )
        }

        if (showCount) {
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = "$likesCount",
                color = if (isLiked) DeckKnobYellow else Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp
            )
        }
    }
}
