package fr.passerelle.client.core.designsystem.component

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import kotlin.test.Test
import kotlin.test.assertEquals

class CollapsibleHeaderStateTest {

    @Test
    fun scrollDownCollapsesUpToHeightLimitAndConsumesExactDelta() {
        val state = CollapsibleHeaderState()
        state.updateHeightLimit(120f)

        val firstConsumed = state.nestedScrollConnection.onPreScroll(
            available = Offset(0f, -50f),
            source = NestedScrollSource.UserInput,
        )
        assertEquals(-50f, firstConsumed.y)
        assertEquals(-50f, state.heightOffsetPx)
        assertEquals(70, state.visibleHeightPx)

        val secondConsumed = state.nestedScrollConnection.onPreScroll(
            available = Offset(0f, -100f),
            source = NestedScrollSource.UserInput,
        )
        assertEquals(-70f, secondConsumed.y)
        assertEquals(-120f, state.heightOffsetPx)
        assertEquals(0, state.visibleHeightPx)
    }

    @Test
    fun scrollUpExpandsImmediatelyEnterAlwaysAndStopsAtZero() {
        val state = CollapsibleHeaderState()
        state.updateHeightLimit(100f)
        state.nestedScrollConnection.onPreScroll(
            available = Offset(0f, -100f),
            source = NestedScrollSource.UserInput,
        )

        val firstConsumed = state.nestedScrollConnection.onPreScroll(
            available = Offset(0f, 40f),
            source = NestedScrollSource.UserInput,
        )
        assertEquals(40f, firstConsumed.y)
        assertEquals(-60f, state.heightOffsetPx)

        val secondConsumed = state.nestedScrollConnection.onPreScroll(
            available = Offset(0f, 90f),
            source = NestedScrollSource.UserInput,
        )
        assertEquals(60f, secondConsumed.y)
        assertEquals(0f, state.heightOffsetPx)
        assertEquals(100, state.visibleHeightPx)
    }

    @Test
    fun canCollapseFalseBlocksCollapsingButAllowsExpanding() {
        val state = CollapsibleHeaderState(canCollapse = { false })
        state.updateHeightLimit(100f)

        val downConsumed = state.nestedScrollConnection.onPreScroll(
            available = Offset(0f, -60f),
            source = NestedScrollSource.UserInput,
        )
        assertEquals(0f, downConsumed.y)
        assertEquals(0f, state.heightOffsetPx)
    }

    @Test
    fun expandAndHeightLimitClampingKeepOffsetWithinBounds() {
        val state = CollapsibleHeaderState()
        state.updateHeightLimit(100f)
        state.nestedScrollConnection.onPreScroll(
            available = Offset(0f, -90f),
            source = NestedScrollSource.UserInput,
        )

        state.updateHeightLimit(60f)
        assertEquals(-60f, state.heightOffsetPx)
        assertEquals(0, state.visibleHeightPx)

        state.expand()
        assertEquals(0f, state.heightOffsetPx)
        assertEquals(60, state.visibleHeightPx)
    }
}
