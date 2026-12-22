package fr.passerelle.client.feature.files.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import fr.passerelle.client.core.designsystem.component.PasserelleFilterPill
import fr.passerelle.client.core.designsystem.component.PasserelleNumericUnitField
import fr.passerelle.client.core.designsystem.error.resolveMessage
import fr.passerelle.client.core.designsystem.resources.Res
import fr.passerelle.client.core.designsystem.resources.action_cancel
import fr.passerelle.client.core.designsystem.resources.action_close
import fr.passerelle.client.core.designsystem.resources.action_copy_link
import fr.passerelle.client.core.designsystem.resources.files_custom_slug_optional
import fr.passerelle.client.core.designsystem.resources.files_expiry_1h
import fr.passerelle.client.core.designsystem.resources.files_expiry_24h
import fr.passerelle.client.core.designsystem.resources.files_expiry_30d
import fr.passerelle.client.core.designsystem.resources.files_expiry_7d
import fr.passerelle.client.core.designsystem.resources.files_expiry_never
import fr.passerelle.client.core.designsystem.resources.files_password_optional
import fr.passerelle.client.core.designsystem.resources.requests_allowed_ext_label
import fr.passerelle.client.core.designsystem.resources.requests_create_action
import fr.passerelle.client.core.designsystem.resources.requests_create_title
import fr.passerelle.client.core.designsystem.resources.requests_created_title
import fr.passerelle.client.core.designsystem.resources.requests_description_label
import fr.passerelle.client.core.designsystem.resources.requests_destination_label
import fr.passerelle.client.core.designsystem.resources.requests_max_file_size_label
import fr.passerelle.client.core.designsystem.resources.requests_max_files_label
import fr.passerelle.client.core.designsystem.resources.requests_title_label
import fr.passerelle.client.core.designsystem.resources.size_unit_gb
import fr.passerelle.client.core.designsystem.resources.size_unit_kb
import fr.passerelle.client.core.designsystem.resources.size_unit_mb
import fr.passerelle.client.core.designsystem.theme.Spacing
import fr.passerelle.client.core.domain.model.FileSizeUnit
import fr.passerelle.client.feature.files.presentation.ExpiryPreset
import fr.passerelle.client.feature.files.presentation.FileRequestDialogState
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun CreateFileRequestDialog(
    state: FileRequestDialogState,
    onDismiss: () -> Unit,
    onUpdate: (FileRequestDialogState) -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        title = { Text(stringResource(Res.string.requests_create_title)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                Text(
                    text = stringResource(Res.string.requests_destination_label, state.destinationPath),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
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
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                ) {
                    val presets = listOf(
                        ExpiryPreset.ONE_HOUR to Res.string.files_expiry_1h,
                        ExpiryPreset.ONE_DAY to Res.string.files_expiry_24h,
                        ExpiryPreset.SEVEN_DAYS to Res.string.files_expiry_7d,
                        ExpiryPreset.THIRTY_DAYS to Res.string.files_expiry_30d,
                        ExpiryPreset.NEVER to Res.string.files_expiry_never,
                    )
                    presets.forEach { (preset, labelRes) ->
                        PasserelleFilterPill(
                            label = stringResource(labelRes),
                            selected = state.expiryPreset == preset,
                            onClick = { onUpdate(state.copy(expiryPreset = preset)) },
                        )
                    }
                }
                OutlinedTextField(
                    value = state.customSlug,
                    onValueChange = { onUpdate(state.copy(customSlug = it, error = null)) },
                    label = { Text(stringResource(Res.string.files_custom_slug_optional)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = state.password,
                    onValueChange = { onUpdate(state.copy(password = it)) },
                    label = { Text(stringResource(Res.string.files_password_optional)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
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
                onClick = onConfirm,
                enabled = !state.isSubmitting && state.title.isNotBlank(),
                shape = CircleShape,
            ) {
                Text(stringResource(Res.string.requests_create_action))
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
internal fun CreatedFileRequestDialog(
    url: String,
    onCopy: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        title = { Text(stringResource(Res.string.requests_created_title)) },
        text = {
            OutlinedTextField(
                value = url,
                onValueChange = {},
                readOnly = true,
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            Button(onClick = onCopy, shape = CircleShape) {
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
