package com.deckknob.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.deckknob.app.ui.navigation.Screen
import com.deckknob.app.ui.theme.DeckKnobYellow

/**
 * Floating glassmorphic bottom navigation bar for DECKKNOB's primary destinations
 * (Feed, Klyps, [+] Create, Events, Profile).
 */
@Composable
fun GlassBottomNavigationBar(
    items: List<Screen>,
    isItemSelected: (Screen) -> Boolean,
    onItemClick: (Screen) -> Unit,
    modifier: Modifier = Modifier,
    onCreateClick: (() -> Unit)? = null
) {
    val barShape = RoundedCornerShape(28.dp)
    val haptic = LocalHapticFeedback.current
    val splitIndex = items.size / 2

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .shadow(
                    elevation = 16.dp,
                    shape = barShape,
                    ambientColor = Color.Black.copy(alpha = 0.7f),
                    spotColor = Color.Black.copy(alpha = 0.7f)
                )
                .clip(barShape)
                .background(Color(0xFF121216).copy(alpha = 0.90f))
                .background(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.08f),
                            Color.Transparent
                        )
                    )
                )
                .border(
                    width = 1.dp,
                    color = Color.White.copy(alpha = 0.14f),
                    shape = barShape
                )
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            items.forEachIndexed { index, screen ->
                if (onCreateClick != null && index == splitIndex) {
                    val createInteractionSource = remember { MutableInteractionSource() }
                    val createPressed by createInteractionSource.collectIsPressedAsState()
                    val createScale by animateFloatAsState(
                        targetValue = if (createPressed) 0.88f else 1.0f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessMedium
                        ),
                        label = "NavCreateScale"
                    )
                    val createShape = RoundedCornerShape(16.dp)
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 6.dp)
                            .size(46.dp)
                            .scale(createScale)
                            .shadow(
                                elevation = 8.dp,
                                shape = createShape,
                                ambientColor = DeckKnobYellow.copy(alpha = 0.4f),
                                spotColor = DeckKnobYellow.copy(alpha = 0.4f)
                            )
                            .clip(createShape)
                            .background(DeckKnobYellow)
                            .semantics { contentDescription = "Create" }
                            .clickable(
                                interactionSource = createInteractionSource,
                                indication = null,
                                role = Role.Button
                            ) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onCreateClick()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = "Create Post or Klyp",
                            tint = Color.Black,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }

                val selected = isItemSelected(screen)
                val interactionSource = remember { MutableInteractionSource() }
                val isPressed by interactionSource.collectIsPressedAsState()

                val pressScale by animateFloatAsState(
                    targetValue = if (isPressed) 0.88f else 1.0f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMedium
                    ),
                    label = "NavPressScale"
                )
                val iconScale by animateFloatAsState(
                    targetValue = if (selected) 1.14f else 1.0f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMedium
                    ),
                    label = "NavIconScale"
                )
                val pillColor by animateColorAsState(
                    targetValue = if (selected) DeckKnobYellow.copy(alpha = 0.16f) else Color.Transparent,
                    animationSpec = tween(durationMillis = 240),
                    label = "NavPillColor"
                )
                val contentTint by animateColorAsState(
                    targetValue = if (selected) DeckKnobYellow else Color(0xFF9CA3AF),
                    animationSpec = tween(durationMillis = 240),
                    label = "NavContentTint"
                )
                val labelColor by animateColorAsState(
                    targetValue = if (selected) Color.White else Color(0xFF9CA3AF),
                    animationSpec = tween(durationMillis = 240),
                    label = "NavLabelColor"
                )

                val itemShape = RoundedCornerShape(20.dp)

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 52.dp)
                        .scale(pressScale)
                        .clip(itemShape)
                        .background(pillColor)
                        .then(
                            if (selected) {
                                Modifier.border(
                                    width = 0.75.dp,
                                    color = DeckKnobYellow.copy(alpha = 0.35f),
                                    shape = itemShape
                                )
                            } else {
                                Modifier
                            }
                        )
                        .semantics { this.selected = selected }
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            role = Role.Tab
                        ) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onItemClick(screen)
                        }
                        .padding(vertical = 6.dp, horizontal = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = screen.icon,
                            contentDescription = screen.title,
                            tint = contentTint,
                            modifier = Modifier
                                .size(22.dp)
                                .scale(iconScale)
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = screen.title,
                            color = labelColor,
                            fontSize = 11.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}
