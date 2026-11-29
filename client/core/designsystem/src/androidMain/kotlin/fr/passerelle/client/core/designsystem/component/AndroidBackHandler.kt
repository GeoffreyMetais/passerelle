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
