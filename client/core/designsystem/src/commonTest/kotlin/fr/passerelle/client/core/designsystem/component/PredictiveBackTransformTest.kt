package fr.passerelle.client.core.designsystem.component

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PredictiveBackTransformTest {

    @Test
    fun `idle state produces identity transform`() {
        val state = PredictiveBackState.Idle
        assertFalse(state.isInProgress)

        val transform = calculatePredictiveBackTransform(state)
        assertEquals(1f, transform.scale, absoluteTolerance = 0.0001f)
        assertEquals(0f, transform.translationXFraction, absoluteTolerance = 0.0001f)
        assertEquals(1f, transform.alpha, absoluteTolerance = 0.0001f)
    }

    @Test
    fun `left edge swipe scales down and shifts right`() {
        val state = PredictiveBackState(
            progress = 0.5f,
            swipeEdge = PredictiveBackSwipeEdge.LEFT,
        )
        assertTrue(state.isInProgress)

        val transform = calculatePredictiveBackTransform(state)
        assertEquals(0.96f, transform.scale, absoluteTolerance = 0.0001f)
        assertTrue(transform.translationXFraction > 0f)
        assertEquals(0.025f, transform.translationXFraction, absoluteTolerance = 0.0001f)
        assertEquals(0.94f, transform.alpha, absoluteTolerance = 0.0001f)
    }

    @Test
    fun `right edge swipe scales down and shifts left`() {
        val state = PredictiveBackState(
            progress = 1f,
            swipeEdge = PredictiveBackSwipeEdge.RIGHT,
        )
        assertTrue(state.isInProgress)

        val transform = calculatePredictiveBackTransform(state)
        assertEquals(0.92f, transform.scale, absoluteTolerance = 0.0001f)
        assertTrue(transform.translationXFraction < 0f)
        assertEquals(-0.05f, transform.translationXFraction, absoluteTolerance = 0.0001f)
        assertEquals(0.88f, transform.alpha, absoluteTolerance = 0.0001f)
    }

    @Test
    fun `out of range progress values are coerced into unit interval`() {
        val negative = calculatePredictiveBackTransform(
            PredictiveBackState(progress = -0.5f, swipeEdge = PredictiveBackSwipeEdge.LEFT),
        )
        assertEquals(1f, negative.scale, absoluteTolerance = 0.0001f)
        assertEquals(0f, negative.translationXFraction, absoluteTolerance = 0.0001f)
        assertEquals(1f, negative.alpha, absoluteTolerance = 0.0001f)

        val overflow = calculatePredictiveBackTransform(
            PredictiveBackState(progress = 2.0f, swipeEdge = PredictiveBackSwipeEdge.LEFT),
        )
        assertEquals(0.92f, overflow.scale, absoluteTolerance = 0.0001f)
        assertEquals(0.05f, overflow.translationXFraction, absoluteTolerance = 0.0001f)
        assertEquals(0.88f, overflow.alpha, absoluteTolerance = 0.0001f)
    }
}
