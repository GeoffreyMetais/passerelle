package fr.passerelle.client.core.designsystem.component

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable

@Composable
actual fun PlatformBackHandler(
    enabled: Boolean,
    backDepth: Int,
    onBack: () -> Unit,
) {
    BackHandler(enabled = enabled, onBack = onBack)
}

@Composable
actual fun PlatformNavBackHandler(
    enabled: Boolean,
    backDepth: Int,
    onBack: () -> Unit,
) {
    // No-op on Android: NavHost owns the back dispatcher and drives native predictive back transitions.
}
