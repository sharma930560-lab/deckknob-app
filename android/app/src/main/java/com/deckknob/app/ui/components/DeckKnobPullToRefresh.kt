package com.deckknob.app.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.deckknob.app.ui.theme.DeckKnobYellow
import kotlin.math.roundToInt

/**
 * DECKKNOB pull-to-refresh container compatible with all Material3 / Compose BOM versions.
 * Dragging downward at the top of a scrollable child pulls a yellow refresh indicator and triggers [onRefresh].
 */
@Composable
fun DeckKnobPullToRefreshBox(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val density = LocalDensity.current
    val thresholdPx = with(density) { 72.dp.toPx() }
    val maxPullPx = with(density) { 108.dp.toPx() }
    var rawPullOffset by remember { mutableFloatStateOf(0f) }

    val targetOffset = if (isRefreshing) thresholdPx * 0.78f else rawPullOffset
    val animatedOffset by animateFloatAsState(
        targetValue = targetOffset,
        animationSpec = tween(durationMillis = if (isRefreshing || rawPullOffset == 0f) 200 else 0),
        label = "PullOffset"
    )

    val nestedScrollConnection = remember(isRefreshing, thresholdPx, maxPullPx) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.Drag && rawPullOffset > 0f && available.y < 0f) {
                    val consumedY = available.y.coerceAtLeast(-rawPullOffset)
                    rawPullOffset = (rawPullOffset + consumedY).coerceAtLeast(0f)
                    return Offset(0f, consumedY)
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                if (isRefreshing || source != NestedScrollSource.Drag) return Offset.Zero
                if (available.y > 0f) {
                    rawPullOffset = (rawPullOffset + available.y * 0.55f).coerceAtMost(maxPullPx)
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (!isRefreshing && rawPullOffset >= thresholdPx) {
                    rawPullOffset = 0f
                    onRefresh()
                } else {
                    rawPullOffset = 0f
                }
                return Velocity.Zero
            }
        }
    }

    val progress = (animatedOffset / thresholdPx).coerceIn(0f, 1f)

    Box(
        modifier = modifier
            .fillMaxSize()
            .nestedScroll(nestedScrollConnection)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .offset { IntOffset(0, (animatedOffset * 0.35f).roundToInt()) },
            content = content
        )

        if (animatedOffset > 4f || isRefreshing) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 8.dp)
                    .offset { IntOffset(0, (animatedOffset * 0.55f).roundToInt()) }
                    .alpha(if (isRefreshing) 1f else progress)
                    .size(40.dp)
                    .shadow(8.dp, CircleShape)
                    .clip(CircleShape)
                    .background(Color(0xFF141418))
                    .border(1.dp, DeckKnobYellow.copy(alpha = 0.45f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                if (isRefreshing) {
                    CircularProgressIndicator(
                        color = DeckKnobYellow,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(20.dp)
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Pull to refresh",
                        tint = DeckKnobYellow,
                        modifier = Modifier
                            .size(20.dp)
                            .rotate(progress * 360f)
                    )
                }
            }
        }
    }
}
