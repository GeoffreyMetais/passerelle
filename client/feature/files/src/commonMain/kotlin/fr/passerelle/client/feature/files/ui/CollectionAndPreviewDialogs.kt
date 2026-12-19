package fr.passerelle.client.feature.files.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import fr.passerelle.client.core.designsystem.component.TooltipIconButton
import fr.passerelle.client.core.designsystem.error.resolveMessage
import fr.passerelle.client.core.designsystem.resources.Res
import fr.passerelle.client.core.designsystem.resources.action_cancel
import fr.passerelle.client.core.designsystem.resources.action_close
import fr.passerelle.client.core.designsystem.resources.action_copy_link
import fr.passerelle.client.core.designsystem.resources.action_download
import fr.passerelle.client.core.designsystem.resources.action_open_in_browser
import fr.passerelle.client.core.designsystem.resources.collection_share_count
import fr.passerelle.client.core.designsystem.resources.collection_share_title
import fr.passerelle.client.core.designsystem.resources.collection_title_label
import fr.passerelle.client.core.designsystem.resources.files_create_share_button
import fr.passerelle.client.core.designsystem.resources.files_custom_slug_optional
import fr.passerelle.client.core.designsystem.resources.files_expiry_24h
import fr.passerelle.client.core.designsystem.resources.files_expiry_1h
import fr.passerelle.client.core.designsystem.resources.files_expiry_30d
import fr.passerelle.client.core.designsystem.resources.files_expiry_7d
import fr.passerelle.client.core.designsystem.resources.files_expiry_never
import fr.passerelle.client.core.designsystem.resources.files_password_optional
import fr.passerelle.client.core.designsystem.resources.files_share_created_title
import fr.passerelle.client.core.designsystem.resources.preview_open_external_hint
import fr.passerelle.client.core.designsystem.theme.Spacing
import fr.passerelle.client.feature.files.presentation.CollectionShareDialogState
import fr.passerelle.client.feature.files.presentation.ExpiryPreset
import fr.passerelle.client.feature.files.presentation.FilePreviewDialogState
import org.jetbrains.compose.resources.decodeToImageBitmap
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun CollectionShareDialog(
    state: CollectionShareDialogState,
    onDismiss: () -> Unit,
    onTitleChanged: (String) -> Unit,
    onExpiryChanged: (ExpiryPreset) -> Unit,
    onPasswordChanged: (String) -> Unit,
    onSlugChanged: (String) -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        title = { Text(stringResource(Res.string.collection_share_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                Text(
                    text = stringResource(Res.string.collection_share_count, state.paths.size),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = state.title,
                    onValueChange = onTitleChanged,
                    label = { Text(stringResource(Res.string.collection_title_label)) },
                    singleLine = true,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                ) {
                    ExpiryPreset.entries.forEach { preset ->
                        val label = when (preset) {
                            ExpiryPreset.ONE_HOUR -> stringResource(Res.string.files_expiry_1h)
                            ExpiryPreset.ONE_DAY -> stringResource(Res.string.files_expiry_24h)
                            ExpiryPreset.SEVEN_DAYS -> stringResource(Res.string.files_expiry_7d)
                            ExpiryPreset.THIRTY_DAYS -> stringResource(Res.string.files_expiry_30d)
                            ExpiryPreset.NEVER -> stringResource(Res.string.files_expiry_never)
                        }
                        ExpiryOptionChip(
                            label = label,
                            selected = state.expiryPreset == preset,
                            onClick = { onExpiryChanged(preset) },
                        )
                    }
                }
                OutlinedTextField(
                    value = state.password,
                    onValueChange = onPasswordChanged,
                    label = { Text(stringResource(Res.string.files_password_optional)) },
                    leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null) },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = state.customSlug,
                    onValueChange = onSlugChanged,
                    label = { Text(stringResource(Res.string.files_custom_slug_optional)) },
                    leadingIcon = { Icon(Icons.Default.Link, contentDescription = null) },
                    singleLine = true,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth(),
                )
                state.error?.let { uiError ->
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = uiError.resolveMessage(),
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(Spacing.sm),
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = !state.isSubmitting,
                shape = CircleShape,
            ) {
                if (state.isSubmitting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                } else {
                    Text(stringResource(Res.string.files_create_share_button))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(Res.string.action_cancel))
            }
        },
    )
}

@Composable
internal fun CreatedCollectionDialog(
    url: String,
    onCopy: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        title = { Text(stringResource(Res.string.files_share_created_title)) },
        text = {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = url,
                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                    modifier = Modifier.padding(Spacing.sm),
                )
            }
        },
        confirmButton = {
            Button(onClick = onCopy, shape = CircleShape) {
                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(Spacing.xs))
                Text(stringResource(Res.string.action_copy_link))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(Res.string.action_close))
            }
        },
    )
}

@Composable
internal fun FilePreviewDialog(
    state: FilePreviewDialogState,
    onOpenInBrowser: () -> Unit,
    onDownload: () -> Unit,
    onDismiss: () -> Unit,
) {
    val fullBitmap = remember(state.imageBytes) {
        state.imageBytes?.let { runCatching { it.decodeToImageBitmap() }.getOrNull() }
    }
    val fallbackBitmap = remember(state.thumbnailBytes) {
        state.thumbnailBytes?.let { runCatching { it.decodeToImageBitmap() }.getOrNull() }
    }
    val bitmap = fullBitmap ?: fallbackBitmap

    if (bitmap != null || state.isLoading) {
        Dialog(
            onDismissRequest = onDismiss,
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                shape = MaterialTheme.shapes.large,
                modifier = Modifier
                    .fillMaxWidth(0.94f)
                    .widthIn(max = 1280.dp)
                    .fillMaxHeight(0.90f),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(Spacing.md),
                    verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                    ) {
                        Text(
                            text = state.item.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        TooltipIconButton(
                            tooltipText = stringResource(Res.string.action_close),
                            icon = Icons.Default.Close,
                            onClick = onDismiss,
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .clip(MaterialTheme.shapes.medium)
                            .background(MaterialTheme.colorScheme.surfaceContainerLow),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (bitmap != null) {
                            Image(
                                bitmap = bitmap,
                                contentDescription = state.item.name,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(Spacing.xs),
                            )
                            if (state.isLoading) {
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.9f),
                                    shape = CircleShape,
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(Spacing.sm),
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier
                                            .padding(Spacing.xs)
                                            .size(20.dp),
                                        strokeWidth = 2.dp,
                                    )
                                }
                            }
                        } else {
                            CircularProgressIndicator()
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm, Alignment.End),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedButton(
                            onClick = onDownload,
                            shape = CircleShape,
                            modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                        ) {
                            Text(stringResource(Res.string.action_download))
                        }
                        Button(
                            onClick = onOpenInBrowser,
                            shape = CircleShape,
                            modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                        ) {
                            Text(stringResource(Res.string.action_open_in_browser))
                        }
                    }
                }
            }
        }
        return
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        title = {
            Text(
                text = state.item.name,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                Text(
                    text = stringResource(Res.string.preview_open_external_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            Button(onClick = onOpenInBrowser, shape = CircleShape) {
                Text(stringResource(Res.string.action_open_in_browser))
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                TextButton(onClick = onDownload) {
                    Text(stringResource(Res.string.action_download))
                }
                TextButton(onClick = onDismiss) {
                    Text(stringResource(Res.string.action_close))
                }
            }
        },
    )
}
