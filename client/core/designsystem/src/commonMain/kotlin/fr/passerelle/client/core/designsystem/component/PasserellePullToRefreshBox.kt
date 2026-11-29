package fr.passerelle.client.core.designsystem.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults.Indicator
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Velocity

/**
 * Gates vertical nested scroll leftovers from reaching [PullToRefreshBox] unless the active
 * interaction started with a touch press. This prevents mouse wheel and trackpad scroll events
 * from triggering pull-to-refresh when reaching the top of a scrollable container.
 */
internal class TouchPullToRefreshGate {
    private var allowTouchPull by mutableStateOf(false)

    val nestedScrollConnection: NestedScrollConnection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset = Offset.Zero

        override fun onPostScroll(
            consumed: Offset,
            available: Offset,
            source: NestedScrollSource,
        ): Offset = if (!allowTouchPull) Offset(x = 0f, y = available.y) else Offset.Zero

        override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity =
            if (!allowTouchPull) Velocity(x = 0f, y = available.y) else Velocity.Zero
    }

    fun onPointerEvent(
        eventType: PointerEventType,
        pointerTypes: List<PointerType>,
    ) {
        when (eventType) {
            PointerEventType.Scroll -> allowTouchPull = false
            PointerEventType.Press -> {
                allowTouchPull = pointerTypes.any { it == PointerType.Touch }
            }
            else -> Unit
        }
    }
}

/**
 * Material 3 [PullToRefreshBox] wrapper that only engages pull-to-refresh for touch input,
 * blocking mouse-wheel and trackpad scroll overscroll from triggering refresh on desktop/Web.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PasserellePullToRefreshBox(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    state: PullToRefreshState = rememberPullToRefreshState(),
    contentAlignment: Alignment = Alignment.TopStart,
    indicator: @Composable BoxScope.() -> Unit = {
        Indicator(
            modifier = Modifier.align(Alignment.TopCenter),
            isRefreshing = isRefreshing,
            state = state,
        )
    },
    content: @Composable BoxScope.() -> Unit,
) {
    val gate = remember { TouchPullToRefreshGate() }

    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        modifier = modifier.pointerInput(gate) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                    gate.onPointerEvent(
                        eventType = event.type,
                        pointerTypes = event.changes.map { it.type },
                    )
                }
            }
        },
        state = state,
        contentAlignment = contentAlignment,
        indicator = indicator,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(gate.nestedScrollConnection),
            contentAlignment = contentAlignment,
            content = content,
        )
    }
}
