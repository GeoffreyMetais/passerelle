package fr.passerelle.client.core.designsystem.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import kotlin.math.roundToInt

/**
 * State holder for an enter-always collapsible header section driven by vertical nested scroll.
 *
 * Scrolling down collapses the section up to its measured height; scrolling up immediately
 * expands it back toward 0.
 */
@Stable
class CollapsibleHeaderState(
    private val canCollapse: () -> Boolean = { true },
) {
    var heightLimitPx: Float by mutableFloatStateOf(0f)
        private set

    var heightOffsetPx: Float by mutableFloatStateOf(0f)
        private set

    val visibleHeightPx: Int
        get() = (heightLimitPx + heightOffsetPx).roundToInt().coerceAtLeast(0)

    val nestedScrollConnection: NestedScrollConnection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            val deltaY = available.y
            if (deltaY == 0f || heightLimitPx <= 0f) return Offset.Zero
            if (deltaY < 0f && !canCollapse()) return Offset.Zero

            val previous = heightOffsetPx
            val updated = (previous + deltaY).coerceIn(-heightLimitPx, 0f)
            heightOffsetPx = updated
            val consumedY = updated - previous
            return if (consumedY != 0f) Offset(x = 0f, y = consumedY) else Offset.Zero
        }
    }

    fun updateHeightLimit(limitPx: Float) {
        val coercedLimit = limitPx.coerceAtLeast(0f)
        if (heightLimitPx != coercedLimit) {
            heightLimitPx = coercedLimit
        }
        val clampedOffset = heightOffsetPx.coerceIn(-coercedLimit, 0f)
        if (heightOffsetPx != clampedOffset) {
            heightOffsetPx = clampedOffset
        }
    }

    fun expand() {
        if (heightOffsetPx != 0f) {
            heightOffsetPx = 0f
        }
    }
}

@Composable
fun rememberCollapsibleHeaderState(
    canCollapse: () -> Boolean = { true },
): CollapsibleHeaderState {
    val latestCanCollapse by rememberUpdatedState(canCollapse)
    return remember { CollapsibleHeaderState(canCollapse = { latestCanCollapse() }) }
}

/**
 * Container that smoothly collapses its [content] vertically according to [state],
 * reading scroll offset only during the layout phase to avoid per-pixel recomposition.
 */
@Composable
fun PasserelleCollapsibleSection(
    state: CollapsibleHeaderState,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clipToBounds()
            .layout { measurable, constraints ->
                val placeable = measurable.measure(
                    constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity),
                )
                state.updateHeightLimit(placeable.height.toFloat())
                val offsetPx = state.heightOffsetPx
                    .roundToInt()
                    .coerceIn(-placeable.height, 0)
                val visibleHeight = (placeable.height + offsetPx).coerceAtLeast(0)
                layout(placeable.width, visibleHeight) {
                    placeable.placeRelative(0, offsetPx)
                }
            },
    ) {
        content()
    }
}
