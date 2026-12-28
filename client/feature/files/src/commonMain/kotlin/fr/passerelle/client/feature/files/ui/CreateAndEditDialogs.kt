package fr.passerelle.client.feature.files.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import fr.passerelle.client.core.designsystem.component.PasserelleStatusPill
import fr.passerelle.client.core.designsystem.component.PasserelleStatusTone
import fr.passerelle.client.core.designsystem.component.TooltipIconButton
import fr.passerelle.client.core.designsystem.error.resolveMessage
import fr.passerelle.client.core.designsystem.resources.Res
import fr.passerelle.client.core.designsystem.resources.action_cancel
import fr.passerelle.client.core.designsystem.resources.action_close
import fr.passerelle.client.core.designsystem.resources.action_discard
import fr.passerelle.client.core.designsystem.resources.action_force_overwrite
import fr.passerelle.client.core.designsystem.resources.action_reload
import fr.passerelle.client.core.designsystem.resources.action_save
import fr.passerelle.client.core.designsystem.resources.create_folder_confirm
import fr.passerelle.client.core.designsystem.resources.create_folder_label
import fr.passerelle.client.core.designsystem.resources.create_folder_title
import fr.passerelle.client.core.designsystem.resources.editor_character_count
import fr.passerelle.client.core.designsystem.resources.editor_conflict_banner
import fr.passerelle.client.core.designsystem.resources.editor_discard_message
import fr.passerelle.client.core.designsystem.resources.editor_discard_title
import fr.passerelle.client.core.designsystem.resources.editor_loading
import fr.passerelle.client.core.designsystem.resources.editor_mode_edit
import fr.passerelle.client.core.designsystem.resources.editor_mode_preview
import fr.passerelle.client.core.designsystem.resources.editor_mode_source
import fr.passerelle.client.core.designsystem.resources.editor_readonly_badge
import fr.passerelle.client.core.designsystem.resources.editor_unsaved_badge
import fr.passerelle.client.core.designsystem.resources.rename_invalid_name_error
import fr.passerelle.client.core.designsystem.theme.Spacing
import fr.passerelle.client.feature.files.presentation.CreateFolderDialogState
import fr.passerelle.client.feature.files.presentation.TextEditorState
import fr.passerelle.client.feature.files.presentation.TextEditorViewMode
import fr.passerelle.client.feature.files.ui.markdown.MarkdownPreview
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun CreateFolderDialog(
    state: CreateFolderDialogState,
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
                text = stringResource(Res.string.create_folder_title),
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            OutlinedTextField(
                value = state.name,
                onValueChange = onNameChange,
                label = { Text(stringResource(Res.string.create_folder_label)) },
                singleLine = true,
                enabled = !state.isSubmitting,
                isError = errorText != null,
                supportingText = errorText?.let { msg -> { Text(text = msg) } },
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = !state.isSubmitting && state.name.isNotBlank(),
                modifier = Modifier.pointerHoverIcon(
                    if (!state.isSubmitting && state.name.isNotBlank()) PointerIcon.Hand else PointerIcon.Default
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
                Text(stringResource(Res.string.create_folder_confirm))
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
internal fun TextEditorDialog(
    state: TextEditorState,
    onContentChange: (String) -> Unit,
    onViewModeChange: (TextEditorViewMode) -> Unit,
    onSave: (forceOverwrite: Boolean) -> Unit,
    onReload: () -> Unit,
    onRequestClose: () -> Unit,
    onDismissDiscardConfirm: () -> Unit,
    onConfirmDiscard: () -> Unit,
) {
    Dialog(
        onDismissRequest = onRequestClose,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            shape = MaterialTheme.shapes.large,
            modifier = Modifier
                .fillMaxSize()
                .padding(Spacing.md)
                .imePadding(),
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
                    TooltipIconButton(
                        tooltipText = stringResource(Res.string.action_close),
                        icon = Icons.Default.Close,
                        onClick = onRequestClose,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = state.item.name,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(Res.string.editor_character_count, state.content.length),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (!state.isWritable) {
                                PasserelleStatusPill(
                                    label = stringResource(Res.string.editor_readonly_badge),
                                    tone = PasserelleStatusTone.NEUTRAL,
                                )
                            } else if (state.isDirty) {
                                PasserelleStatusPill(
                                    label = stringResource(Res.string.editor_unsaved_badge),
                                    tone = PasserelleStatusTone.PRIMARY,
                                )
                            }
                        }
                    }
                    if (state.isWritable) {
                        Button(
                            onClick = { onSave(false) },
                            enabled = !state.isLoading && !state.isSaving && state.isDirty,
                            modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                        ) {
                            if (state.isSaving) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                )
                                Spacer(Modifier.width(Spacing.xs))
                            }
                            Text(stringResource(Res.string.action_save))
                        }
                    }
                }

                if (state.isMarkdown) {
                    SingleChoiceSegmentedButtonRow(
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        SegmentedButton(
                            selected = state.viewMode == TextEditorViewMode.PREVIEW,
                            onClick = { onViewModeChange(TextEditorViewMode.PREVIEW) },
                            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                            modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                        ) {
                            Text(stringResource(Res.string.editor_mode_preview))
                        }
                        SegmentedButton(
                            selected = state.viewMode == TextEditorViewMode.EDIT,
                            onClick = { onViewModeChange(TextEditorViewMode.EDIT) },
                            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                            modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                        ) {
                            Text(
                                stringResource(
                                    if (state.isWritable) {
                                        Res.string.editor_mode_edit
                                    } else {
                                        Res.string.editor_mode_source
                                    }
                                )
                            )
                        }
                    }
                }

                if (state.hasConflict) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = Spacing.sm, vertical = Spacing.xs),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                        ) {
                            Text(
                                text = stringResource(Res.string.editor_conflict_banner),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedButton(
                                onClick = onReload,
                                enabled = !state.isSaving,
                            ) {
                                Text(stringResource(Res.string.action_reload))
                            }
                            Button(
                                onClick = { onSave(true) },
                                enabled = !state.isSaving,
                            ) {
                                Text(stringResource(Res.string.action_force_overwrite))
                            }
                        }
                    }
                } else if (state.error != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = state.error.resolveMessage(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(Spacing.sm),
                        )
                    }
                }

                if (state.isLoading) {
                    Box(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                        ) {
                            CircularProgressIndicator()
                            Text(
                                text = stringResource(Res.string.editor_loading),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                } else if (state.isMarkdown && state.viewMode == TextEditorViewMode.PREVIEW) {
                    MarkdownPreview(
                        markdown = state.content,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .heightIn(min = 200.dp),
                    )
                } else {
                    OutlinedTextField(
                        value = state.content,
                        onValueChange = onContentChange,
                        readOnly = !state.isWritable || state.isSaving,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .heightIn(min = 200.dp),
                        shape = MaterialTheme.shapes.small,
                    )
                }
            }
        }
    }

    if (state.showDiscardConfirm) {
        AlertDialog(
            onDismissRequest = onDismissDiscardConfirm,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            title = { Text(stringResource(Res.string.editor_discard_title)) },
            text = { Text(stringResource(Res.string.editor_discard_message)) },
            confirmButton = {
                Button(onClick = onConfirmDiscard) {
                    Text(stringResource(Res.string.action_discard))
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissDiscardConfirm) {
                    Text(stringResource(Res.string.action_cancel))
                }
            },
        )
    }
}
