package fr.passerelle.client.feature.files.ui.markdown

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@Composable
internal expect fun MermaidDiagramView(
    source: String,
    isDarkTheme: Boolean,
    modifier: Modifier = Modifier,
    fallback: @Composable () -> Unit,
)
