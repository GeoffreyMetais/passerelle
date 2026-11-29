package fr.passerelle.client.core.designsystem.component

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class PasserellePullToRefreshTest {

    @Test
    fun `blocks vertical post-scroll and post-fling by default while preserving pre-scroll and horizontal axis`() = runTest {
        val gate = TouchPullToRefreshGate()
        val connection = gate.nestedScrollConnection

        assertEquals(
            Offset.Zero,
            connection.onPreScroll(Offset(12f, 24f), NestedScrollSource.UserInput),
        )
        assertEquals(
            Offset(0f, 36f),
            connection.onPostScroll(
                consumed = Offset.Zero,
                available = Offset(14f, 36f),
                source = NestedScrollSource.UserInput,
            ),
        )
        val flingConsumed = connection.onPostFling(
            consumed = Velocity.Zero,
            available = Velocity(100f, 250f),
        )
        assertEquals(Velocity(0f, 250f), flingConsumed)
    }

    @Test
    fun `allows vertical post-scroll and post-fling after touch press`() = runTest {
        val gate = TouchPullToRefreshGate()
        val connection = gate.nestedScrollConnection

        gate.onPointerEvent(
            eventType = PointerEventType.Press,
            pointerTypes = listOf(PointerType.Touch),
        )

        assertEquals(
            Offset.Zero,
            connection.onPostScroll(
                consumed = Offset.Zero,
                available = Offset(14f, 36f),
                source = NestedScrollSource.UserInput,
            ),
        )
        val flingConsumed = connection.onPostFling(
            consumed = Velocity.Zero,
            available = Velocity(100f, 250f),
        )
        assertEquals(Velocity.Zero, flingConsumed)
    }

    @Test
    fun `re-blocks after scroll event or mouse press following a touch press`() {
        val gate = TouchPullToRefreshGate()
        val connection = gate.nestedScrollConnection

        // Touch enables pull-to-refresh
        gate.onPointerEvent(
            eventType = PointerEventType.Press,
            pointerTypes = listOf(PointerType.Touch),
        )
        assertEquals(
            Offset.Zero,
            connection.onPostScroll(Offset.Zero, Offset(0f, 20f), NestedScrollSource.UserInput),
        )

        // Mouse wheel / trackpad scroll event re-blocks it
        gate.onPointerEvent(
            eventType = PointerEventType.Scroll,
            pointerTypes = listOf(PointerType.Mouse),
        )
        assertEquals(
            Offset(0f, 20f),
            connection.onPostScroll(Offset.Zero, Offset(8f, 20f), NestedScrollSource.UserInput),
        )

        // Touch re-enables, then mouse press re-blocks
        gate.onPointerEvent(
            eventType = PointerEventType.Press,
            pointerTypes = listOf(PointerType.Touch),
        )
        gate.onPointerEvent(
            eventType = PointerEventType.Press,
            pointerTypes = listOf(PointerType.Mouse),
        )
        assertEquals(
            Offset(0f, 15f),
            connection.onPostScroll(Offset.Zero, Offset(5f, 15f), NestedScrollSource.UserInput),
        )
    }
}
