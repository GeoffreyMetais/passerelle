package fr.passerelle.client.feature.files.ui.markdown

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

internal data class MermaidDisplaySize(
    val width: Float,
    val height: Float,
)

internal fun computeMermaidDisplaySize(
    naturalWidth: Float,
    naturalHeight: Float,
    availableWidth: Float,
): MermaidDisplaySize {
    if (naturalWidth <= 0f || naturalHeight <= 0f || availableWidth <= 0f) {
        return MermaidDisplaySize(width = availableWidth.coerceAtLeast(1f), height = 160f)
    }
    val scale = if (naturalWidth > availableWidth) availableWidth / naturalWidth else 1f
    return MermaidDisplaySize(
        width = naturalWidth * scale,
        height = naturalHeight * scale,
    )
}

@Composable
internal expect fun MermaidDiagramView(
    source: String,
    isDarkTheme: Boolean,
    modifier: Modifier = Modifier,
    fallback: @Composable () -> Unit,
)
