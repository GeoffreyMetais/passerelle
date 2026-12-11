package fr.passerelle.client.feature.settings.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import fr.passerelle.client.core.designsystem.component.PasserelleStatusPill
import fr.passerelle.client.core.designsystem.component.PasserelleStatusTone
import fr.passerelle.client.core.designsystem.component.PasserelleSurfaceCard
import fr.passerelle.client.core.designsystem.resources.Res
import fr.passerelle.client.core.designsystem.resources.action_cancel
import fr.passerelle.client.core.designsystem.resources.auth_totp_code_label
import fr.passerelle.client.core.designsystem.resources.settings_totp_cancel
import fr.passerelle.client.core.designsystem.resources.settings_totp_close
import fr.passerelle.client.core.designsystem.resources.settings_totp_code_label
import fr.passerelle.client.core.designsystem.resources.settings_totp_confirm_button
import fr.passerelle.client.core.designsystem.resources.settings_totp_confirm_hint
import fr.passerelle.client.core.designsystem.resources.settings_totp_disable
import fr.passerelle.client.core.designsystem.resources.settings_totp_enable
import fr.passerelle.client.core.designsystem.resources.settings_totp_password_label
import fr.passerelle.client.core.designsystem.resources.settings_totp_recovery_hint
import fr.passerelle.client.core.designsystem.resources.settings_totp_recovery_title
import fr.passerelle.client.core.designsystem.resources.settings_totp_regenerate_recovery
import fr.passerelle.client.core.designsystem.resources.settings_totp_secret_label
import fr.passerelle.client.core.designsystem.resources.settings_totp_setup_hint
import fr.passerelle.client.core.designsystem.resources.settings_totp_setup_title
import fr.passerelle.client.core.designsystem.resources.settings_totp_status_disabled
import fr.passerelle.client.core.designsystem.resources.settings_totp_status_enabled
import fr.passerelle.client.core.designsystem.resources.settings_totp_title
import fr.passerelle.client.core.designsystem.theme.Spacing
import fr.passerelle.client.core.domain.model.TotpSetup
import fr.passerelle.client.core.domain.model.TotpStatus
import fr.passerelle.client.feature.settings.presentation.TotpAction
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun SettingsTotpCard(
    totpStatus: TotpStatus?,
    isLoading: Boolean,
    onEnable: () -> Unit,
    onDisable: () -> Unit,
    onRegenerateRecoveryCodes: () -> Unit,
    modifier: Modifier = Modifier,
) {
    PasserelleSurfaceCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(Spacing.md),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            Text(
                text = stringResource(Res.string.settings_totp_title),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                if (isLoading && totpStatus == null) {
                    CircularProgressIndicator(modifier = Modifier.padding(Spacing.xs))
                }
                PasserelleStatusPill(
                    label = when {
                        totpStatus == null -> "—"
                        totpStatus.enabled -> stringResource(
                            Res.string.settings_totp_status_enabled,
                            totpStatus.unusedRecoveryCodes,
                        )
                        else -> stringResource(Res.string.settings_totp_status_disabled)
                    },
                    tone = if (totpStatus?.enabled == true) {
                        PasserelleStatusTone.ACTIVE
                    } else {
                        PasserelleStatusTone.NEUTRAL
                    },
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                if (totpStatus?.enabled == true) {
                    OutlinedButton(onClick = onDisable) {
                        Text(text = stringResource(Res.string.settings_totp_disable))
                    }
                    OutlinedButton(onClick = onRegenerateRecoveryCodes) {
                        Text(text = stringResource(Res.string.settings_totp_regenerate_recovery))
                    }
                } else {
                    Button(onClick = onEnable) {
                        Text(text = stringResource(Res.string.settings_totp_enable))
                    }
                }
            }
        }
    }
}

@Composable
internal fun TotpSetupDialog(
    setup: TotpSetup,
    confirmCode: String,
    isBusy: Boolean,
    onConfirmCodeChanged: (String) -> Unit,
    onDismiss: () -> Unit,
    onSubmit: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(Res.string.settings_totp_setup_title)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                Text(
                    text = stringResource(Res.string.settings_totp_setup_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = setup.secret.grouped(),
                    onValueChange = {},
                    readOnly = true,
                    label = { Text(text = stringResource(Res.string.settings_totp_secret_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = setup.otpauthUrl,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(Res.string.settings_totp_confirm_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = confirmCode,
                    onValueChange = onConfirmCodeChanged,
                    label = { Text(text = stringResource(Res.string.auth_totp_code_label)) },
                    singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        keyboardType = KeyboardType.NumberPassword,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(onClick = onSubmit, enabled = !isBusy && confirmCode.isNotBlank()) {
                Text(text = stringResource(Res.string.settings_totp_confirm_button))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isBusy) {
                Text(text = stringResource(Res.string.settings_totp_cancel))
            }
        },
    )
}

@Composable
internal fun TotpActionDialog(
    action: TotpAction,
    password: String,
    code: String,
    isBusy: Boolean,
    onPasswordChanged: (String) -> Unit,
    onCodeChanged: (String) -> Unit,
    onDismiss: () -> Unit,
    onSubmit: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(
                    if (action == TotpAction.DISABLE) {
                        Res.string.settings_totp_disable
                    } else {
                        Res.string.settings_totp_regenerate_recovery
                    }
                )
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                OutlinedTextField(
                    value = password,
                    onValueChange = onPasswordChanged,
                    label = { Text(text = stringResource(Res.string.settings_totp_password_label)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = code,
                    onValueChange = onCodeChanged,
                    label = { Text(text = stringResource(Res.string.settings_totp_code_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onSubmit,
                enabled = !isBusy && password.isNotEmpty() && code.isNotBlank(),
            ) {
                Text(
                    text = stringResource(
                        if (action == TotpAction.DISABLE) {
                            Res.string.settings_totp_disable
                        } else {
                            Res.string.settings_totp_regenerate_recovery
                        }
                    )
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isBusy) {
                Text(text = stringResource(Res.string.action_cancel))
            }
        },
    )
}

@Composable
internal fun RecoveryCodesDialog(
    codes: List<String>,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(Res.string.settings_totp_recovery_title)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                Text(
                    text = stringResource(Res.string.settings_totp_recovery_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                codes.forEach { code ->
                    Text(
                        text = code,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(Res.string.settings_totp_close))
            }
        },
    )
}

private fun String.grouped(): String {
    val normalized = filter { !it.isWhitespace() }
    return normalized.chunked(4).joinToString(" ")
}
