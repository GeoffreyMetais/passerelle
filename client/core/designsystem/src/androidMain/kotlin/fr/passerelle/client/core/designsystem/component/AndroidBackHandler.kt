package fr.passerelle.client.core.designsystem.component

import androidx.activity.BackEventCompat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState

@Composable
actual fun PlatformBackHandler(
    enabled: Boolean,
    backDepth: Int,
    onBack: () -> Unit,
) {
    BackHandler(enabled = enabled, onBack = onBack)
}

@Composable
actual fun PlatformPredictiveBackHandler(
    enabled: Boolean,
    backDepth: Int,
    onProgress: (PredictiveBackState) -> Unit,
    onBack: () -> Unit,
) {
    val currentOnProgress by rememberUpdatedState(onProgress)
    val currentOnBack by rememberUpdatedState(onBack)

    DisposableEffect(enabled) {
        if (!enabled) {
            currentOnProgress(PredictiveBackState.Idle)
        }
        onDispose {
            currentOnProgress(PredictiveBackState.Idle)
        }
    }

    PredictiveBackHandler(enabled = enabled) { progressFlow ->
        try {
            progressFlow.collect { backEvent ->
                val edge = if (backEvent.swipeEdge == BackEventCompat.EDGE_RIGHT) {
                    PredictiveBackSwipeEdge.RIGHT
                } else {
                    PredictiveBackSwipeEdge.LEFT
                }
                currentOnProgress(
                    PredictiveBackState(
                        progress = backEvent.progress,
                        swipeEdge = edge,
                    ),
                )
            }
            currentOnBack()
        } finally {
            currentOnProgress(PredictiveBackState.Idle)
        }
    }
}

@Composable
actual fun PlatformNavBackHandler(
    enabled: Boolean,
    onBack: () -> Unit,
) {
    // No-op on Android: NavHost owns the back dispatcher and drives native predictive back transitions.
}
