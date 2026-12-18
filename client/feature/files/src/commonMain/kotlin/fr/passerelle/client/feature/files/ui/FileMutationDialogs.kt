package fr.passerelle.client.feature.files.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import fr.passerelle.client.core.designsystem.error.resolveMessage
import fr.passerelle.client.core.designsystem.resources.Res
import fr.passerelle.client.core.designsystem.resources.action_cancel
import fr.passerelle.client.core.designsystem.resources.action_overwrite
import fr.passerelle.client.core.designsystem.resources.delete_confirm_button
import fr.passerelle.client.core.designsystem.resources.delete_confirm_message_plural
import fr.passerelle.client.core.designsystem.resources.delete_confirm_message_single
import fr.passerelle.client.core.designsystem.resources.delete_confirm_recursive_warning
import fr.passerelle.client.core.designsystem.resources.delete_confirm_shares_warning_plural
import fr.passerelle.client.core.designsystem.resources.delete_confirm_shares_warning_single
import fr.passerelle.client.core.designsystem.resources.delete_confirm_title_plural
import fr.passerelle.client.core.designsystem.resources.delete_confirm_title_single
import fr.passerelle.client.core.designsystem.resources.overwrite_confirm_message
import fr.passerelle.client.core.designsystem.resources.overwrite_confirm_title
import fr.passerelle.client.core.designsystem.resources.rename_confirm_button
import fr.passerelle.client.core.designsystem.resources.rename_dialog_title
import fr.passerelle.client.core.designsystem.resources.rename_field_label
import fr.passerelle.client.core.designsystem.resources.rename_invalid_name_error
import fr.passerelle.client.core.designsystem.theme.Spacing
import fr.passerelle.client.feature.files.presentation.DeleteDialogState
import fr.passerelle.client.feature.files.presentation.OverwriteConfirmState
import fr.passerelle.client.feature.files.presentation.RenameDialogState
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun RenameFileDialog(
    state: RenameDialogState,
    onNameChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val errorText = when {
        state.validationError -> stringResource(Res.string.rename_invalid_name_error)
        state.error != null -> state.error.resolveMessage()
        else -> null
    }

    AlertDialog(
        onDismissRequest = { if (!state.isSubmitting) onDismiss() },
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        title = {
            Text(
                text = stringResource(Res.string.rename_dialog_title, state.item.name),
                style = MaterialTheme.typography.titleLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        },
        text = {
            OutlinedTextField(
                value = state.newName,
                onValueChange = onNameChange,
                label = { Text(stringResource(Res.string.rename_field_label)) },
                singleLine = true,
                enabled = !state.isSubmitting,
                isError = errorText != null,
                supportingText = errorText?.let { msg ->
                    { Text(text = msg) }
                },
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = !state.isSubmitting && state.newName.isNotBlank(),
                modifier = Modifier.pointerHoverIcon(
                    if (!state.isSubmitting && state.newName.isNotBlank()) PointerIcon.Hand else PointerIcon.Default
                ),
            ) {
                if (state.isSubmitting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(Modifier.width(Spacing.xs))
                }
                Text(stringResource(Res.string.rename_confirm_button))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !state.isSubmitting,
                modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
            ) {
                Text(stringResource(Res.string.action_cancel))
            }
        },
    )
}

@Composable
internal fun DeleteConfirmDialog(
    state: DeleteDialogState,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val count = state.items.size
    val titleText = if (count == 1) {
        stringResource(Res.string.delete_confirm_title_single, state.items.first().name)
    } else {
        stringResource(Res.string.delete_confirm_title_plural, count)
    }
    val messageText = if (count == 1) {
        stringResource(Res.string.delete_confirm_message_single)
    } else {
        stringResource(Res.string.delete_confirm_message_plural, count)
    }

    AlertDialog(
        onDismissRequest = { if (!state.isDeleting) onDismiss() },
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        title = {
            Text(
                text = titleText,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                Text(
                    text = messageText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (state.hasDirectory) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(Spacing.sm),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Warning,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = stringResource(Res.string.delete_confirm_recursive_warning),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                if (state.isLoadingPreview) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                } else if (state.affectedShareCount > 0L) {
                    val sharesWarning = if (state.affectedShareCount == 1L) {
                        stringResource(Res.string.delete_confirm_shares_warning_single)
                    } else {
                        stringResource(
                            Res.string.delete_confirm_shares_warning_plural,
                            state.affectedShareCount.toInt(),
                        )
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(Spacing.sm),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Warning,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = sharesWarning,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                        }
                    }
                }

                state.error?.let { uiError ->
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = uiError.resolveMessage(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(Spacing.sm),
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = !state.isDeleting,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
                modifier = Modifier.pointerHoverIcon(
                    if (!state.isDeleting) PointerIcon.Hand else PointerIcon.Default
                ),
            ) {
                if (state.isDeleting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onError,
                    )
                    Spacer(Modifier.width(Spacing.xs))
                }
                Text(stringResource(Res.string.delete_confirm_button))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !state.isDeleting,
                modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
            ) {
                Text(stringResource(Res.string.action_cancel))
            }
        },
    )
}

@Composable
internal fun OverwriteConfirmDialog(
    state: OverwriteConfirmState,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = { if (!state.isSubmitting) onDismiss() },
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        title = {
            Text(
                text = stringResource(Res.string.overwrite_confirm_title),
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                Text(
                    text = stringResource(Res.string.overwrite_confirm_message),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                state.error?.let { uiError ->
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = uiError.resolveMessage(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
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
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
                modifier = Modifier.pointerHoverIcon(
                    if (!state.isSubmitting) PointerIcon.Hand else PointerIcon.Default
                ),
            ) {
                if (state.isSubmitting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onError,
                    )
                    Spacer(Modifier.width(Spacing.xs))
                }
                Text(stringResource(Res.string.action_overwrite))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !state.isSubmitting,
                modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
            ) {
                Text(stringResource(Res.string.action_cancel))
            }
        },
    )
}
