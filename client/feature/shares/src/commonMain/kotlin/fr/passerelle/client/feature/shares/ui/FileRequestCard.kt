package fr.passerelle.client.feature.shares.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import fr.passerelle.client.core.designsystem.component.PasserelleActionStrip
import fr.passerelle.client.core.designsystem.component.PasserelleIconBadge
import fr.passerelle.client.core.designsystem.component.PasserelleNumericUnitField
import fr.passerelle.client.core.designsystem.component.PasserelleStatusPill
import fr.passerelle.client.core.designsystem.component.PasserelleStatusTone
import fr.passerelle.client.core.designsystem.component.PasserelleSurfaceCard
import fr.passerelle.client.core.designsystem.component.TooltipIconButton
import fr.passerelle.client.core.designsystem.error.resolveMessage
import fr.passerelle.client.core.designsystem.resources.Res
import fr.passerelle.client.core.designsystem.resources.action_cancel
import fr.passerelle.client.core.designsystem.resources.action_copy_link
import fr.passerelle.client.core.designsystem.resources.action_delete
import fr.passerelle.client.core.designsystem.resources.action_edit
import fr.passerelle.client.core.designsystem.resources.action_qr_code
import fr.passerelle.client.core.designsystem.resources.action_save
import fr.passerelle.client.core.designsystem.resources.action_share
import fr.passerelle.client.core.designsystem.resources.files_password_optional
import fr.passerelle.client.core.designsystem.resources.requests_allowed_ext_label
import fr.passerelle.client.core.designsystem.resources.requests_delete_confirm_message
import fr.passerelle.client.core.designsystem.resources.requests_delete_confirm_title
import fr.passerelle.client.core.designsystem.resources.requests_description_label
import fr.passerelle.client.core.designsystem.resources.requests_destination_label
import fr.passerelle.client.core.designsystem.resources.requests_edit_title
import fr.passerelle.client.core.designsystem.resources.requests_files_count
import fr.passerelle.client.core.designsystem.resources.requests_files_count_unlimited
import fr.passerelle.client.core.designsystem.resources.requests_max_file_size_label
import fr.passerelle.client.core.designsystem.resources.requests_max_files_label
import fr.passerelle.client.core.designsystem.resources.requests_revoke
import fr.passerelle.client.core.designsystem.resources.requests_status_active
import fr.passerelle.client.core.designsystem.resources.requests_status_inactive
import fr.passerelle.client.core.designsystem.resources.requests_status_revoked
import fr.passerelle.client.core.designsystem.resources.requests_title_label
import fr.passerelle.client.core.designsystem.resources.shares_protected_password
import fr.passerelle.client.core.designsystem.resources.size_unit_gb
import fr.passerelle.client.core.designsystem.resources.size_unit_kb
import fr.passerelle.client.core.designsystem.resources.size_unit_mb
import fr.passerelle.client.core.designsystem.theme.Spacing
import fr.passerelle.client.core.domain.model.FileRequest
import fr.passerelle.client.core.domain.model.FileSizeUnit
import fr.passerelle.client.feature.shares.presentation.EditFileRequestDialogState
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun FileRequestCard(
    request: FileRequest,
    onCopyLink: () -> Unit,
    onShareLink: () -> Unit,
    onOpenQr: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    PasserelleSurfaceCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(Spacing.md),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm + Spacing.xs),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                PasserelleIconBadge(
                    icon = Icons.Default.Upload,
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.tertiary,
                    size = 40.dp,
                    iconSize = 20.dp,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = request.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(Res.string.requests_destination_label, request.destinationPath),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                val (statusLabel, tone) = when {
                    request.isActive -> stringResource(Res.string.requests_status_active) to PasserelleStatusTone.ACTIVE
                    request.isRevoked -> stringResource(Res.string.requests_status_revoked) to PasserelleStatusTone.DANGER
                    else -> stringResource(Res.string.requests_status_inactive) to PasserelleStatusTone.NEUTRAL
                }
                PasserelleStatusPill(label = statusLabel, tone = tone)
            }

            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = request.publicUrl,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = Spacing.sm, vertical = Spacing.xs),
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val maxFiles = request.maxFiles
                val countLabel = if (maxFiles != null) {
                    stringResource(Res.string.requests_files_count, request.uploadedFilesCount, maxFiles)
                } else {
                    stringResource(Res.string.requests_files_count_unlimited, request.uploadedFilesCount)
                }
                PasserelleStatusPill(label = countLabel, tone = PasserelleStatusTone.PRIMARY)
                if (request.hasPassword) {
                    PasserelleStatusPill(
                        label = stringResource(Res.string.shares_protected_password),
                        tone = PasserelleStatusTone.NEUTRAL,
                    )
                }
                if (request.allowedExtensions.isNotEmpty()) {
                    PasserelleStatusPill(
                        label = request.allowedExtensions.joinToString(", "),
                        tone = PasserelleStatusTone.NEUTRAL,
                    )
                }
            }

            PasserelleActionStrip {
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    TooltipIconButton(
                        tooltipText = stringResource(Res.string.action_copy_link),
                        icon = Icons.Default.ContentCopy,
                        onClick = onCopyLink,
                    )
                    TooltipIconButton(
                        tooltipText = stringResource(Res.string.action_share),
                        icon = Icons.Default.Share,
                        onClick = onShareLink,
                    )
                    TooltipIconButton(
                        tooltipText = stringResource(Res.string.action_qr_code),
                        icon = Icons.Default.QrCode2,
                        onClick = onOpenQr,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    TooltipIconButton(
                        tooltipText = stringResource(Res.string.action_edit),
                        icon = Icons.Default.Edit,
                        onClick = onEdit,
                    )
                    TooltipIconButton(
                        tooltipText = stringResource(Res.string.action_delete),
                        icon = Icons.Default.Delete,
                        tint = MaterialTheme.colorScheme.error,
                        onClick = onDelete,
                    )
                }
            }
        }
    }
}

@Composable
internal fun EditFileRequestDialog(
    state: EditFileRequestDialogState,
    onDismiss: () -> Unit,
    onUpdate: (EditFileRequestDialogState) -> Unit,
    onSubmit: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        title = { Text(stringResource(Res.string.requests_edit_title)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                OutlinedTextField(
                    value = state.title,
                    onValueChange = { onUpdate(state.copy(title = it, error = null)) },
                    label = { Text(stringResource(Res.string.requests_title_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = state.description,
                    onValueChange = { onUpdate(state.copy(description = it)) },
                    label = { Text(stringResource(Res.string.requests_description_label)) },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(stringResource(Res.string.requests_revoke))
                    Switch(
                        checked = state.isRevoked,
                        onCheckedChange = { onUpdate(state.copy(isRevoked = it)) },
                    )
                }
                OutlinedTextField(
                    value = state.maxFilesText,
                    onValueChange = { onUpdate(state.copy(maxFilesText = it)) },
                    label = { Text(stringResource(Res.string.requests_max_files_label)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                PasserelleNumericUnitField(
                    value = state.maxFileSizeText,
                    onValueChange = { onUpdate(state.copy(maxFileSizeText = it)) },
                    label = stringResource(Res.string.requests_max_file_size_label),
                    units = FileSizeUnit.entries,
                    selectedUnit = state.maxFileSizeUnit,
                    onUnitSelected = { onUpdate(state.copy(maxFileSizeUnit = it)) },
                    unitLabel = { unit ->
                        stringResource(
                            when (unit) {
                                FileSizeUnit.KB -> Res.string.size_unit_kb
                                FileSizeUnit.MB -> Res.string.size_unit_mb
                                FileSizeUnit.GB -> Res.string.size_unit_gb
                            }
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = state.allowedExtensionsText,
                    onValueChange = { onUpdate(state.copy(allowedExtensionsText = it)) },
                    label = { Text(stringResource(Res.string.requests_allowed_ext_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = state.newPassword,
                    onValueChange = { onUpdate(state.copy(newPassword = it, clearPassword = false)) },
                    label = { Text(stringResource(Res.string.files_password_optional)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (state.request.hasPassword) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = state.clearPassword,
                            onCheckedChange = { onUpdate(state.copy(clearPassword = it, newPassword = "")) },
                        )
                        Text(
                            text = stringResource(Res.string.shares_protected_password),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                state.error?.let {
                    Text(
                        text = it.resolveMessage(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onSubmit,
                enabled = !state.isSubmitting && state.title.isNotBlank(),
                shape = CircleShape,
            ) {
                Text(stringResource(Res.string.action_save))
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
internal fun DeleteFileRequestDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        title = { Text(stringResource(Res.string.requests_delete_confirm_title)) },
        text = { Text(stringResource(Res.string.requests_delete_confirm_message)) },
        confirmButton = {
            Button(
                onClick = onConfirm,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
            ) {
                Text(stringResource(Res.string.action_delete))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(Res.string.action_cancel))
            }
        },
    )
}
