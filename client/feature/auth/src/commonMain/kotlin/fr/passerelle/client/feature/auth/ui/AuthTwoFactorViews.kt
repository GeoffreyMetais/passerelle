package fr.passerelle.client.feature.auth.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentDataType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.contentDataType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import fr.passerelle.client.core.designsystem.component.SvgQrCodeView
import fr.passerelle.client.core.designsystem.resources.Res
import fr.passerelle.client.core.designsystem.resources.auth_2fa_recovery_label
import fr.passerelle.client.core.designsystem.resources.auth_2fa_recovery_placeholder
import fr.passerelle.client.core.designsystem.resources.auth_2fa_security_key_web_only
import fr.passerelle.client.core.designsystem.resources.auth_2fa_setup_key_tab
import fr.passerelle.client.core.designsystem.resources.auth_2fa_setup_totp_tab
import fr.passerelle.client.core.designsystem.resources.auth_2fa_totp_label
import fr.passerelle.client.core.designsystem.resources.auth_2fa_use_recovery
import fr.passerelle.client.core.designsystem.resources.auth_2fa_use_security_key
import fr.passerelle.client.core.designsystem.resources.auth_2fa_use_totp
import fr.passerelle.client.core.designsystem.resources.settings_2fa_key_name_label
import fr.passerelle.client.core.designsystem.resources.settings_2fa_key_name_placeholder
import fr.passerelle.client.core.designsystem.resources.settings_2fa_recovery_copy_all
import fr.passerelle.client.core.designsystem.resources.settings_2fa_recovery_dialog_body
import fr.passerelle.client.core.designsystem.resources.settings_2fa_recovery_dialog_title
import fr.passerelle.client.core.designsystem.resources.settings_2fa_totp_copy_key
import fr.passerelle.client.core.designsystem.resources.settings_2fa_totp_manual_key
import fr.passerelle.client.core.designsystem.resources.settings_2fa_totp_setup_instructions
import fr.passerelle.client.core.designsystem.theme.Spacing
import fr.passerelle.client.core.domain.model.TwoFactorMethod
import fr.passerelle.client.feature.auth.presentation.AuthUiState
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun TwoFactorVerifyBody(
    uiState: AuthUiState,
    onTwoFactorCodeChanged: (String) -> Unit,
    onToggleRecoveryCodeMode: () -> Unit,
    onAuthenticateWithSecurityKey: () -> Unit,
    onSubmit: () -> Unit,
) {
    val hasTotp = TwoFactorMethod.TOTP in uiState.twoFactorAvailableMethods
    val hasRecovery = TwoFactorMethod.RECOVERY_CODE in uiState.twoFactorAvailableMethods
    val hasWebAuthn = TwoFactorMethod.WEBAUTHN in uiState.twoFactorAvailableMethods
    val showCodeInput = hasTotp || uiState.useRecoveryCode

    if (showCodeInput) {
        OutlinedTextField(
            value = uiState.twoFactorCodeInput,
            onValueChange = onTwoFactorCodeChanged,
            label = {
                Text(
                    text = stringResource(
                        if (uiState.useRecoveryCode) {
                            Res.string.auth_2fa_recovery_label
                        } else {
                            Res.string.auth_2fa_totp_label
                        }
                    )
                )
            },
            placeholder = if (uiState.useRecoveryCode) {
                { Text(stringResource(Res.string.auth_2fa_recovery_placeholder)) }
            } else {
                null
            },
            singleLine = true,
            enabled = !uiState.isLoading,
            shape = MaterialTheme.shapes.small,
            keyboardOptions = KeyboardOptions(
                capitalization = if (uiState.useRecoveryCode) {
                    KeyboardCapitalization.Characters
                } else {
                    KeyboardCapitalization.None
                },
                autoCorrectEnabled = false,
                keyboardType = if (uiState.useRecoveryCode) {
                    KeyboardType.Text
                } else {
                    KeyboardType.Number
                },
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = { onSubmit() }),
            modifier = Modifier
                .fillMaxWidth()
                .semantics { contentDataType = ContentDataType.None },
        )
    }

    if (hasWebAuthn) {
        if (uiState.isSecurityKeySupported) {
            OutlinedButton(
                onClick = onAuthenticateWithSecurityKey,
                enabled = !uiState.isLoading,
                shape = CircleShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .pointerHoverIcon(if (uiState.isLoading) PointerIcon.Default else PointerIcon.Hand),
            ) {
                Icon(
                    imageVector = Icons.Default.LockOpen,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.size(Spacing.sm))
                Text(text = stringResource(Res.string.auth_2fa_use_security_key))
            }
        } else if (!hasTotp) {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = stringResource(Res.string.auth_2fa_security_key_web_only),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(Spacing.sm + Spacing.xs),
                )
            }
        }
    }

    if (hasTotp && hasRecovery) {
        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            TextButton(
                onClick = onToggleRecoveryCodeMode,
                enabled = !uiState.isLoading,
                modifier = Modifier.pointerHoverIcon(
                    if (uiState.isLoading) PointerIcon.Default else PointerIcon.Hand
                ),
            ) {
                Text(
                    text = stringResource(
                        if (uiState.useRecoveryCode) {
                            Res.string.auth_2fa_use_totp
                        } else {
                            Res.string.auth_2fa_use_recovery
                        }
                    )
                )
            }
        }
    }
}

@Composable
internal fun TwoFactorSetupBody(
    uiState: AuthUiState,
    onOnboardingTabChanged: (Boolean) -> Unit,
    onTwoFactorCodeChanged: (String) -> Unit,
    onOnboardingKeyNameChanged: (String) -> Unit,
    onCopyOnboardingSecret: () -> Unit,
    onCopyOnboardingRecoveryCodes: () -> Unit,
    onSubmit: () -> Unit,
) {
    val onboardingResult = uiState.onboardingResult
    if (onboardingResult != null) {
        Surface(
            color = MaterialTheme.colorScheme.secondaryContainer,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(Spacing.md),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                Text(
                    text = stringResource(Res.string.settings_2fa_recovery_dialog_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
                Text(
                    text = stringResource(Res.string.settings_2fa_recovery_dialog_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(Spacing.sm + Spacing.xs),
                        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                    ) {
                        onboardingResult.recoveryCodes.chunked(2).forEach { pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                            ) {
                                pair.forEach { code ->
                                    Text(
                                        text = code,
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontFamily = FontFamily.Monospace
                                        ),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                if (pair.size == 1) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
                OutlinedButton(
                    onClick = onCopyOnboardingRecoveryCodes,
                    shape = CircleShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .pointerHoverIcon(PointerIcon.Hand),
                ) {
                    Icon(
                        imageVector = Icons.Default.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.size(Spacing.sm))
                    Text(text = stringResource(Res.string.settings_2fa_recovery_copy_all))
                }
            }
        }
        return
    }

    if (uiState.isSecurityKeySupported) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            FilterChip(
                selected = !uiState.onboardingUseSecurityKey,
                onClick = { onOnboardingTabChanged(false) },
                enabled = !uiState.isLoading,
                label = { Text(stringResource(Res.string.auth_2fa_setup_totp_tab)) },
                modifier = Modifier
                    .weight(1f)
                    .pointerHoverIcon(if (uiState.isLoading) PointerIcon.Default else PointerIcon.Hand),
            )
            FilterChip(
                selected = uiState.onboardingUseSecurityKey,
                onClick = { onOnboardingTabChanged(true) },
                enabled = !uiState.isLoading,
                label = { Text(stringResource(Res.string.auth_2fa_setup_key_tab)) },
                modifier = Modifier
                    .weight(1f)
                    .pointerHoverIcon(if (uiState.isLoading) PointerIcon.Default else PointerIcon.Hand),
            )
        }
    }

    if (!uiState.onboardingUseSecurityKey) {
        Text(
            text = stringResource(Res.string.settings_2fa_totp_setup_instructions),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        uiState.onboardingTotpSetup?.let { setup ->
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                SvgQrCodeView(svgContent = setup.qrSvg)
            }

            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = Spacing.sm + Spacing.xs, end = Spacing.xs, top = Spacing.xs, bottom = Spacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = stringResource(Res.string.settings_2fa_totp_manual_key),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = setup.secret,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontFamily = FontFamily.Monospace
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    IconButton(
                        onClick = onCopyOnboardingSecret,
                        modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                    ) {
                        Icon(
                            imageVector = Icons.Default.ContentCopy,
                            contentDescription = stringResource(Res.string.settings_2fa_totp_copy_key),
                        )
                    }
                }
            }
        }

        OutlinedTextField(
            value = uiState.twoFactorCodeInput,
            onValueChange = onTwoFactorCodeChanged,
            label = { Text(stringResource(Res.string.auth_2fa_totp_label)) },
            singleLine = true,
            enabled = !uiState.isLoading && uiState.onboardingTotpSetup != null,
            shape = MaterialTheme.shapes.small,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.None,
                autoCorrectEnabled = false,
                keyboardType = KeyboardType.Number,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = { onSubmit() }),
            modifier = Modifier
                .fillMaxWidth()
                .semantics { contentDataType = ContentDataType.None },
        )
    } else {
        OutlinedTextField(
            value = uiState.onboardingKeyName,
            onValueChange = onOnboardingKeyNameChanged,
            label = { Text(stringResource(Res.string.settings_2fa_key_name_label)) },
            placeholder = { Text(stringResource(Res.string.settings_2fa_key_name_placeholder)) },
            singleLine = true,
            enabled = !uiState.isLoading,
            shape = MaterialTheme.shapes.small,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Words,
                autoCorrectEnabled = false,
                keyboardType = KeyboardType.Text,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = { onSubmit() }),
            modifier = Modifier
                .fillMaxWidth()
                .semantics { contentDataType = ContentDataType.None },
        )
    }
}
