package com.deckknob.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.scale
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role

/**
 * Instagram-style tactile button modifier:
 * squishes gently on press, springs back with medium bounce on release,
 * and triggers subtle haptic feedback.
 */
fun Modifier.instaBounceClickable(
    enabled: Boolean = true,
    pressedScale: Float = 0.86f,
    hapticEnabled: Boolean = true,
    role: Role? = null,
    onClick: () -> Unit
): Modifier = composed {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val haptic = LocalHapticFeedback.current

    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled) pressedScale else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "InstaPressScale"
    )

    this
        .scale(scale)
        .clickable(
            enabled = enabled,
            interactionSource = interactionSource,
            indication = null,
            role = role
        ) {
            if (hapticEnabled) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
            onClick()
        }
}

/**
 * Instagram-style state-pop scale for toggle icons (Like, Save/Bookmark, Sound, Follow).
 */
@Composable
fun rememberInstaToggleScale(isActive: Boolean): Float {
    val scale = remember { Animatable(1f) }
    var previousActive by remember { mutableStateOf(isActive) }

    LaunchedEffect(isActive) {
        if (isActive && !previousActive) {
            scale.snapTo(0.82f)
            scale.animateTo(
                targetValue = 1.28f,
                animationSpec = tween(durationMillis = 120, easing = FastOutSlowInEasing)
            )
            scale.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMedium
                )
            )
        } else if (!isActive && previousActive) {
            scale.animateTo(
                targetValue = 0.88f,
                animationSpec = tween(durationMillis = 90)
            )
            scale.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 140)
            )
        }
        previousActive = isActive
    }

    return scale.value
}
