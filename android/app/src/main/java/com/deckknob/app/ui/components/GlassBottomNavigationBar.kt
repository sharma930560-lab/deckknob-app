package com.deckknob.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.deckknob.app.ui.navigation.Screen
import com.deckknob.app.ui.theme.DeckKnobYellow
import kotlin.math.roundToInt

/**
 * Floating Liquid Glass bottom navigation bar with:
 * - Touch-hold & horizontal drag-to-slide glass lens tracking finger 1:1
 * - Haptic ticks as the glass lens crosses each tab slot
 * - Spring snap to nearest destination on release
 * - 3D beveled center Create (+) button with specular highlight
 */
@Composable
fun GlassBottomNavigationBar(
    items: List<Screen>,
    isItemSelected: (Screen) -> Boolean,
    onItemClick: (Screen) -> Unit,
    modifier: Modifier = Modifier,
    onCreateClick: (() -> Unit)? = null
) {
    val barShape = RoundedCornerShape(32.dp)
    val pillShape = RoundedCornerShape(24.dp)
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val splitIndex = items.size / 2
    val hasCreate = onCreateClick != null
    val totalSlots = if (hasCreate) items.size + 1 else items.size

    val activeItemIndex = items.indexOfFirst { isItemSelected(it) }
    val activeSlotIndex = when {
        activeItemIndex < 0 -> -1
        hasCreate && activeItemIndex >= splitIndex -> activeItemIndex + 1
        else -> activeItemIndex
    }

    var isDragging by remember { mutableStateOf(false) }
    var dragOffsetPx by remember { mutableStateOf<Float?>(null) }
    var lastHapticSlot by remember { mutableStateOf(activeSlotIndex) }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .shadow(
                    elevation = if (isDragging) 28.dp else 22.dp,
                    shape = barShape,
                    ambientColor = Color.Black.copy(alpha = 0.85f),
                    spotColor = Color.Black.copy(alpha = 0.85f)
                )
                .clip(barShape)
                .background(Color(0xFF101015).copy(alpha = if (isDragging) 0.88f else 0.82f))
                .background(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = if (isDragging) 0.18f else 0.14f),
                            Color.White.copy(alpha = 0.03f),
                            Color.Black.copy(alpha = 0.18f)
                        )
                    )
                )
                .border(
                    width = 1.dp,
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = if (isDragging) 0.38f else 0.30f),
                            Color.White.copy(alpha = 0.08f),
                            Color.White.copy(alpha = 0.16f)
                        )
                    ),
                    shape = barShape
                )
                .padding(horizontal = 6.dp, vertical = 6.dp)
        ) {
            val slotWidth = if (totalSlots > 0) maxWidth / totalSlots else 0.dp
            val slotWidthPx = with(density) { slotWidth.toPx() }
            val maxDragPx = (slotWidthPx * (totalSlots - 1)).coerceAtLeast(0f)

            val restOffsetDp by animateDpAsState(
                targetValue = if (activeSlotIndex >= 0) slotWidth * activeSlotIndex else 0.dp,
                animationSpec = spring(
                    dampingRatio = 0.70f,
                    stiffness = Spring.StiffnessMediumLow
                ),
                label = "SlidingGlassPillOffset"
            )
            val lensScaleX by animateFloatAsState(
                targetValue = if (isDragging) 1.07f else 1.0f,
                animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMedium),
                label = "LensScaleX"
            )
            val lensScaleY by animateFloatAsState(
                targetValue = if (isDragging) 1.12f else 1.0f,
                animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMedium),
                label = "LensScaleY"
            )

            // Current slot being hovered during drag (or active slot at rest)
            val hoveredSlot = if (isDragging && dragOffsetPx != null && slotWidthPx > 0f) {
                ((dragOffsetPx ?: 0f) / slotWidthPx).roundToInt().coerceIn(0, totalSlots - 1)
            } else {
                activeSlotIndex
            }

            fun screenForSlot(slot: Int): Screen? {
                if (hasCreate && slot == splitIndex) return null
                val itemIdx = if (hasCreate && slot > splitIndex) slot - 1 else slot
                return items.getOrNull(itemIdx)
            }

            // Physically sliding & finger-tracking Liquid Glass lens pill
            if (activeSlotIndex >= 0 || isDragging) {
                val activePx = dragOffsetPx ?: with(density) { restOffsetDp.toPx() }
                Box(
                    modifier = Modifier
                        .offset { IntOffset(activePx.roundToInt(), 0) }
                        .width(slotWidth)
                        .height(54.dp)
                        .graphicsLayer {
                            scaleX = lensScaleX
                            scaleY = lensScaleY
                        }
                        .padding(horizontal = 2.dp)
                        .shadow(
                            elevation = if (isDragging) 16.dp else 10.dp,
                            shape = pillShape,
                            ambientColor = DeckKnobYellow.copy(alpha = if (isDragging) 0.38f else 0.25f),
                            spotColor = DeckKnobYellow.copy(alpha = if (isDragging) 0.38f else 0.25f)
                        )
                        .clip(pillShape)
                        .background(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = if (isDragging) 0.28f else 0.18f),
                                    DeckKnobYellow.copy(alpha = if (isDragging) 0.26f else 0.18f),
                                    DeckKnobYellow.copy(alpha = if (isDragging) 0.14f else 0.08f)
                                )
                            )
                        )
                        .border(
                            width = if (isDragging) 1.2.dp else 0.9.dp,
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = if (isDragging) 0.58f else 0.42f),
                                    DeckKnobYellow.copy(alpha = if (isDragging) 0.50f else 0.35f)
                                )
                            ),
                            shape = pillShape
                        )
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(items, hasCreate, slotWidthPx) {
                        detectHorizontalDragGestures(
                            onDragStart = { startOffset ->
                                if (slotWidthPx <= 0f) return@detectHorizontalDragGestures
                                isDragging = true
                                val clamped = (startOffset.x - slotWidthPx / 2f).coerceIn(0f, maxDragPx)
                                dragOffsetPx = clamped
                                val slot = (clamped / slotWidthPx).roundToInt().coerceIn(0, totalSlots - 1)
                                lastHapticSlot = slot
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            },
                            onHorizontalDrag = { change, dragAmount ->
                                change.consume()
                                if (slotWidthPx <= 0f) return@detectHorizontalDragGestures
                                val next = ((dragOffsetPx ?: 0f) + dragAmount).coerceIn(0f, maxDragPx)
                                dragOffsetPx = next
                                val slot = (next / slotWidthPx).roundToInt().coerceIn(0, totalSlots - 1)
                                if (slot != lastHapticSlot) {
                                    lastHapticSlot = slot
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            },
                            onDragEnd = {
                                val finalPx = dragOffsetPx
                                isDragging = false
                                dragOffsetPx = null
                                if (finalPx != null && slotWidthPx > 0f) {
                                    val targetSlot = (finalPx / slotWidthPx).roundToInt().coerceIn(0, totalSlots - 1)
                                    val targetScreen = screenForSlot(targetSlot)
                                    if (targetScreen != null) {
                                        onItemClick(targetScreen)
                                    } else if (hasCreate && targetSlot == splitIndex) {
                                        onCreateClick?.invoke()
                                    }
                                }
                            },
                            onDragCancel = {
                                isDragging = false
                                dragOffsetPx = null
                            }
                        )
                    },
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                items.forEachIndexed { index, screen ->
                    if (hasCreate && index == splitIndex) {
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
                        val createShape = RoundedCornerShape(18.dp)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(54.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .scale(createScale)
                                    .shadow(
                                        elevation = if (createPressed) 4.dp else 14.dp,
                                        shape = createShape,
                                        ambientColor = DeckKnobYellow.copy(alpha = 0.55f),
                                        spotColor = DeckKnobYellow.copy(alpha = 0.55f)
                                    )
                                    .clip(createShape)
                                    .background(
                                        brush = Brush.verticalGradient(
                                            colors = listOf(
                                                Color(0xFFF6F86A),
                                                DeckKnobYellow,
                                                Color(0xFFBDC000)
                                            )
                                        )
                                    )
                                    .border(
                                        width = 1.dp,
                                        brush = Brush.verticalGradient(
                                            colors = listOf(
                                                Color.White.copy(alpha = 0.78f),
                                                Color.Transparent
                                            )
                                        ),
                                        shape = createShape
                                    )
                                    .semantics { contentDescription = "Create" }
                                    .clickable(
                                        interactionSource = createInteractionSource,
                                        indication = null,
                                        role = Role.Button
                                    ) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onCreateClick?.invoke()
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Add,
                                    contentDescription = "Create Post or Klyp",
                                    tint = Color(0xFF0A0A0C),
                                    modifier = Modifier.size(27.dp)
                                )
                            }
                        }
                    }

                    val mySlot = if (hasCreate && index >= splitIndex) index + 1 else index
                    val selected = if (isDragging) hoveredSlot == mySlot else isItemSelected(screen)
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
                        targetValue = if (selected) 1.18f else 1.0f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioLowBouncy,
                            stiffness = Spring.StiffnessMedium
                        ),
                        label = "NavIconScale"
                    )
                    val contentTint by animateColorAsState(
                        targetValue = if (selected) DeckKnobYellow else Color(0xFFB0B3BE),
                        animationSpec = tween(durationMillis = 160),
                        label = "NavContentTint"
                    )
                    val labelColor by animateColorAsState(
                        targetValue = if (selected) Color.White else Color(0xFF9CA3AF),
                        animationSpec = tween(durationMillis = 160),
                        label = "NavLabelColor"
                    )

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 54.dp)
                            .scale(pressScale)
                            .clip(pillShape)
                            .semantics { this.selected = isItemSelected(screen) }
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
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = screen.title,
                                color = labelColor,
                                fontSize = 10.5.sp,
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
}
