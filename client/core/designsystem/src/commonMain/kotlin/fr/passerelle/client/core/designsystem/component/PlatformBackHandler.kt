package fr.passerelle.client.core.designsystem.component

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

/**
 * Edge from which an Android predictive back gesture originated.
 */
enum class PredictiveBackSwipeEdge {
    LEFT,
    RIGHT,
}

/**
 * Immutable progress snapshot of an ongoing predictive back gesture.
 */
data class PredictiveBackState(
    val progress: Float = 0f,
    val swipeEdge: PredictiveBackSwipeEdge = PredictiveBackSwipeEdge.LEFT,
) {
    val isInProgress: Boolean
        get() = progress > 0f

    companion object {
        val Idle = PredictiveBackState()
    }
}

/**
 * Normalized visual transform derived from [PredictiveBackState].
 */
data class PredictiveBackTransform(
    val scale: Float,
    val translationXFraction: Float,
    val alpha: Float,
)

/**
 * Computes Material 3 predictive back visual transform values for [state].
 */
fun calculatePredictiveBackTransform(state: PredictiveBackState): PredictiveBackTransform {
    val clampedProgress = state.progress.coerceIn(0f, 1f)
    if (clampedProgress == 0f) {
        return PredictiveBackTransform(
            scale = 1f,
            translationXFraction = 0f,
            alpha = 1f,
        )
    }
    val direction = when (state.swipeEdge) {
        PredictiveBackSwipeEdge.LEFT -> 1f
        PredictiveBackSwipeEdge.RIGHT -> -1f
    }
    return PredictiveBackTransform(
        scale = 1f - (0.08f * clampedProgress),
        translationXFraction = direction * 0.05f * clampedProgress,
        alpha = 1f - (0.12f * clampedProgress),
    )
}

/**
 * Applies a smooth, draw-phase-only predictive back transform to a composable container.
 */
fun Modifier.predictiveBackTransform(state: PredictiveBackState): Modifier {
    if (!state.isInProgress) return this
    val transform = calculatePredictiveBackTransform(state)
    val cornerRadius = (24f * state.progress.coerceIn(0f, 1f)).dp
    return this.graphicsLayer {
        scaleX = transform.scale
        scaleY = transform.scale
        translationX = size.width * transform.translationXFraction
        alpha = transform.alpha
        shape = RoundedCornerShape(cornerRadius)
        clip = true
    }
}

/**
 * Abstraction over browser session history for multiplatform unit testing.
 */
interface BrowserHistoryAdapter {
    fun pushState()
    fun go(delta: Int)
}

/**
 * Coordinates browser history entries for active [PlatformBackHandler] registrations in LIFO order.
 */
class WebBackHistoryCoordinator(
    private val history: BrowserHistoryAdapter,
) {
    private data class Entry(
        val id: String,
        var enabled: Boolean,
        var backDepth: Int,
        var onBack: () -> Unit,
    )

    private val entries = mutableListOf<Entry>()

    var pushedEntries: Int = 0
        private set

    private var pendingIgnoredPopStates: Int = 0

    fun register(
        id: String,
        enabled: Boolean,
        backDepth: Int,
        onBack: () -> Unit,
    ) {
        val existing = entries.firstOrNull { it.id == id }
        if (existing != null) {
            existing.enabled = enabled
            existing.backDepth = backDepth
            existing.onBack = onBack
        } else {
            entries.add(Entry(id = id, enabled = enabled, backDepth = backDepth, onBack = onBack))
        }
        sync()
    }

    fun update(
        id: String,
        enabled: Boolean,
        backDepth: Int,
        onBack: () -> Unit,
    ) {
        val existing = entries.firstOrNull { it.id == id }
        if (existing != null) {
            existing.enabled = enabled
            existing.backDepth = backDepth
            existing.onBack = onBack
            sync()
        } else {
            register(id = id, enabled = enabled, backDepth = backDepth, onBack = onBack)
        }
    }

    fun unregister(id: String) {
        val removed = entries.removeAll { it.id == id }
        if (removed) {
            sync()
        }
    }

    fun onPopState() {
        if (pendingIgnoredPopStates > 0) {
            pendingIgnoredPopStates -= 1
            return
        }
        if (pushedEntries > 0) {
            pushedEntries -= 1
        }
        val target = entries.lastOrNull { it.enabled } ?: return
        target.onBack()
    }

    private fun sync() {
        val targetDepth = entries
            .filter { it.enabled }
            .sumOf { it.backDepth.coerceAtLeast(1) }

        if (targetDepth > pushedEntries) {
            val toPush = targetDepth - pushedEntries
            repeat(toPush) {
                history.pushState()
            }
            pushedEntries = targetDepth
        } else if (targetDepth < pushedEntries) {
            val delta = pushedEntries - targetDepth
            pushedEntries = targetDepth
            pendingIgnoredPopStates += 1
            history.go(-delta)
        }
    }
}

/**
 * Multiplatform back navigation handler.
 *
 * On Android, delegates to `androidx.activity.compose.BackHandler`.
 * On Web (`wasmJs`), synchronizes synthetic browser history entries with [backDepth] so the
 * browser Back button invokes [onBack] in LIFO order.
 */
@Composable
expect fun PlatformBackHandler(
    enabled: Boolean = true,
    backDepth: Int = 1,
    onBack: () -> Unit,
)

/**
 * Multiplatform predictive back handler.
 *
 * On Android, delegates to `androidx.activity.compose.PredictiveBackHandler` and reports live
 * gesture progress via [onProgress].
 * On Web (`wasmJs`), falls back to [PlatformBackHandler].
 */
@Composable
expect fun PlatformPredictiveBackHandler(
    enabled: Boolean = true,
    backDepth: Int = 1,
    onProgress: (PredictiveBackState) -> Unit,
    onBack: () -> Unit,
)

/**
 * Back handler for `NavHost` destinations that require synthetic browser history on Web.
 *
 * On Android, this is a no-op so `NavHost` retains ownership of the back dispatcher and drives
 * native predictive back transitions automatically.
 * On Web (`wasmJs`), delegates to [PlatformBackHandler].
 */
@Composable
expect fun PlatformNavBackHandler(
    enabled: Boolean = true,
    onBack: () -> Unit,
)
