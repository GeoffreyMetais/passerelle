package fr.passerelle.client.feature.shares.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import fr.passerelle.client.core.designsystem.error.resolveMessage
import fr.passerelle.client.core.designsystem.theme.Spacing
import fr.passerelle.client.core.domain.model.EncryptionMode
import fr.passerelle.client.feature.shares.presentation.SharesUiState

@Composable
internal fun CreateTextShareDialog(
    state: SharesUiState,
    onDismiss: () -> Unit,
    onContentChanged: (String) -> Unit,
    onTitleChanged: (String) -> Unit,
    onMarkdownChanged: (Boolean) -> Unit,
    onEncryptedChanged: (Boolean) -> Unit,
    onEncryptionModeChanged: (EncryptionMode) -> Unit,
    onPassphraseChanged: (String) -> Unit,
    onBurnAfterReadingChanged: (Boolean) -> Unit,
    onCustomSlugChanged: (String) -> Unit,
    onPasswordChanged: (String) -> Unit,
    onMaxDownloadsChanged: (Long?) -> Unit,
    onSubmit: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        title = { Text("Partager un texte") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 480.dp),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                OutlinedTextField(
                    value = state.textTitleInput,
                    onValueChange = onTitleChanged,
                    label = { Text("Titre (optionnel)") },
                    singleLine = true,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                    value = state.textContentInput,
                    onValueChange = onContentChanged,
                    label = { Text("Contenu du texte *") },
                    minLines = 3,
                    maxLines = 6,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth(),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Format Markdown",
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Switch(
                        checked = state.isMarkdownInput,
                        onCheckedChange = onMarkdownChanged,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Chiffrement Zero-Knowledge (E2EE)",
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Switch(
                        checked = state.isEncryptedInput,
                        onCheckedChange = onEncryptedChanged,
                    )
                }

                if (state.isEncryptedInput) {
                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                        Text(
                            text = "Mode de chiffrement",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                        ) {
                            RadioButton(
                                selected = state.encryptionModeInput == EncryptionMode.FRAGMENT_KEY,
                                onClick = { onEncryptionModeChanged(EncryptionMode.FRAGMENT_KEY) },
                            )
                            Text("Clé dans le lien (#key)", style = MaterialTheme.typography.bodySmall)

                            RadioButton(
                                selected = state.encryptionModeInput == EncryptionMode.PASSPHRASE,
                                onClick = { onEncryptionModeChanged(EncryptionMode.PASSPHRASE) },
                            )
                            Text("Phrase secrète", style = MaterialTheme.typography.bodySmall)
                        }

                        if (state.encryptionModeInput == EncryptionMode.PASSPHRASE) {
                            OutlinedTextField(
                                value = state.textPassphraseInput,
                                onValueChange = onPassphraseChanged,
                                label = { Text("Phrase secrète de déchiffrement *") },
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Lecture unique (Burn-after-reading)",
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Switch(
                        checked = state.burnAfterReadingInput,
                        onCheckedChange = onBurnAfterReadingChanged,
                    )
                }

                OutlinedTextField(
                    value = state.textCustomSlugInput,
                    onValueChange = onCustomSlugChanged,
                    label = { Text("Alias personnalisé (optionnel)") },
                    singleLine = true,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                    value = state.textPasswordInput,
                    onValueChange = onPasswordChanged,
                    label = { Text("Mot de passe serveur (optionnel)") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth(),
                )

                if (state.isCreatingTextShare) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }

                state.textShareError?.let { err ->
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
                enabled = !state.isCreatingTextShare && state.textContentInput.isNotBlank(),
                shape = CircleShape,
            ) {
                Text("Générer le lien")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Annuler")
            }
        },
    )
}
