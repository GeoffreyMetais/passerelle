package fr.passerelle.client.feature.shares.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import fr.passerelle.client.core.designsystem.error.resolveMessage
import fr.passerelle.client.core.designsystem.format.formatFileSize
import fr.passerelle.client.core.designsystem.theme.Spacing
import fr.passerelle.client.core.platform.PickedFile
import fr.passerelle.client.core.platform.rememberFilePickerLauncher
import fr.passerelle.client.feature.shares.presentation.SharesUiState

@Composable
internal fun UploadFileShareDialog(
    state: SharesUiState,
    onDismiss: () -> Unit,
    onFilePicked: (PickedFile) -> Unit,
    onCustomSlugChanged: (String) -> Unit,
    onPasswordChanged: (String) -> Unit,
    onMaxDownloadsChanged: (Long?) -> Unit,
    onSubmit: () -> Unit,
) {
    val filePickerLauncher = rememberFilePickerLauncher(
        onFilePicked = onFilePicked,
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        title = { Text("Uploader et partager un fichier") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                val file = state.uploadFile
                if (file == null) {
                    FilledTonalButton(
                        onClick = filePickerLauncher,
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.small,
                    ) {
                        Icon(imageVector = Icons.Default.Cloud, contentDescription = null)
                        Text("Sélectionner un fichier", modifier = Modifier.padding(start = Spacing.xs))
                    }
                } else {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(Spacing.sm),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Cloud,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = file.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = formatFileSize(file.bytes.size.toLong()),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            TextButton(onClick = filePickerLauncher) {
                                Text("Changer")
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = state.uploadCustomSlugInput,
                    onValueChange = onCustomSlugChanged,
                    label = { Text("Alias personnalisé (optionnel)") },
                    singleLine = true,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                    value = state.uploadPasswordInput,
                    onValueChange = onPasswordChanged,
                    label = { Text("Mot de passe (optionnel)") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth(),
                )

                if (state.isUploadingFile) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }

                state.uploadFileError?.let { err ->
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = err.resolveMessage(),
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
                onClick = onSubmit,
                enabled = !state.isUploadingFile && state.uploadFile != null,
                shape = CircleShape,
            ) {
                Text("Uploader et partager")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Annuler")
            }
        },
    )
}
