package fr.passerelle.client.core.designsystem.component

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.browser.window

private object WebBrowserBackManager {
    private var nextId = 0L

    private val historyAdapter = object : BrowserHistoryAdapter {
        override fun pushState() {
            window.history.pushState(null, "", null)
        }

        override fun go(delta: Int) {
            window.history.go(delta)
        }
    }

    val coordinator = WebBackHistoryCoordinator(historyAdapter)

    init {
        window.addEventListener("popstate") {
            coordinator.onPopState()
        }
    }

    fun nextHandlerId(): String {
        nextId += 1
        return "web-back-$nextId"
    }
}

@Composable
actual fun PlatformBackHandler(
    enabled: Boolean,
    backDepth: Int,
    onBack: () -> Unit,
) {
    val currentOnBack by rememberUpdatedState(onBack)
    val handlerId = remember { WebBrowserBackManager.nextHandlerId() }

    DisposableEffect(handlerId) {
        WebBrowserBackManager.coordinator.register(
            id = handlerId,
            enabled = enabled,
            backDepth = backDepth,
            onBack = { currentOnBack() },
        )
        onDispose {
            WebBrowserBackManager.coordinator.unregister(handlerId)
        }
    }

    SideEffect {
        WebBrowserBackManager.coordinator.update(
            id = handlerId,
            enabled = enabled,
            backDepth = backDepth,
            onBack = { currentOnBack() },
        )
    }
}

@Composable
actual fun PlatformPredictiveBackHandler(
    enabled: Boolean,
    backDepth: Int,
    onProgress: (PredictiveBackState) -> Unit,
    onBack: () -> Unit,
) {
    PlatformBackHandler(
        enabled = enabled,
        backDepth = backDepth,
        onBack = onBack,
    )
}

@Composable
actual fun PlatformNavBackHandler(
    enabled: Boolean,
    onBack: () -> Unit,
) {
    PlatformBackHandler(
        enabled = enabled,
        backDepth = 1,
        onBack = onBack,
    )
}
