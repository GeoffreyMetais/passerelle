package fr.passerelle.client.feature.settings.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import fr.passerelle.client.core.designsystem.component.PasserelleIconBadge
import fr.passerelle.client.core.designsystem.component.PasserelleStatusPill
import fr.passerelle.client.core.designsystem.component.PasserelleStatusTone
import fr.passerelle.client.core.designsystem.component.PasserelleSurfaceCard
import fr.passerelle.client.core.designsystem.component.SvgQrCodeView
import fr.passerelle.client.core.designsystem.resources.Res
import fr.passerelle.client.core.designsystem.resources.action_cancel
import fr.passerelle.client.core.designsystem.resources.action_close
import fr.passerelle.client.core.designsystem.resources.action_delete
import fr.passerelle.client.core.designsystem.resources.auth_2fa_totp_label
import fr.passerelle.client.core.designsystem.resources.settings_2fa_badge_enforced
import fr.passerelle.client.core.designsystem.resources.settings_2fa_key_add
import fr.passerelle.client.core.designsystem.resources.settings_2fa_key_name_label
import fr.passerelle.client.core.designsystem.resources.settings_2fa_key_name_placeholder
import fr.passerelle.client.core.designsystem.resources.settings_2fa_key_register_action
import fr.passerelle.client.core.designsystem.resources.settings_2fa_keys_empty
import fr.passerelle.client.core.designsystem.resources.settings_2fa_keys_title
import fr.passerelle.client.core.designsystem.resources.settings_2fa_keys_web_only_hint
import fr.passerelle.client.core.designsystem.resources.settings_2fa_recovery_copy_all
import fr.passerelle.client.core.designsystem.resources.settings_2fa_recovery_dialog_body
import fr.passerelle.client.core.designsystem.resources.settings_2fa_recovery_dialog_title
import fr.passerelle.client.core.designsystem.resources.settings_2fa_recovery_regenerate
import fr.passerelle.client.core.designsystem.resources.settings_2fa_recovery_remaining
import fr.passerelle.client.core.designsystem.resources.settings_2fa_recovery_title
import fr.passerelle.client.core.designsystem.resources.settings_2fa_section
import fr.passerelle.client.core.designsystem.resources.settings_2fa_status_disabled
import fr.passerelle.client.core.designsystem.resources.settings_2fa_status_enabled
import fr.passerelle.client.core.designsystem.resources.settings_2fa_subtitle
import fr.passerelle.client.core.designsystem.resources.settings_2fa_totp_confirm_button
import fr.passerelle.client.core.designsystem.resources.settings_2fa_totp_copy_key
import fr.passerelle.client.core.designsystem.resources.settings_2fa_totp_disable
import fr.passerelle.client.core.designsystem.resources.settings_2fa_totp_enable
import fr.passerelle.client.core.designsystem.resources.settings_2fa_totp_manual_key
import fr.passerelle.client.core.designsystem.resources.settings_2fa_totp_setup_instructions
import fr.passerelle.client.core.designsystem.resources.settings_2fa_totp_setup_title
import fr.passerelle.client.core.designsystem.resources.settings_2fa_totp_title
import fr.passerelle.client.core.designsystem.resources.settings_current_password
import fr.passerelle.client.core.designsystem.theme.Spacing
import fr.passerelle.client.core.domain.model.SecurityKeyInfo
import fr.passerelle.client.core.domain.model.TotpSetupData
import fr.passerelle.client.core.domain.model.TwoFactorStatus
import org.jetbrains.compose.resources.stringResource

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SettingsTwoFactorCard(
    status: TwoFactorStatus?,
    isLoading: Boolean,
    isSubmitting: Boolean,
    isSecurityKeySupported: Boolean,
    deletingSecurityKeyIds: Set<String>,
    onOpenTotpSetup: () -> Unit,
    onOpenDisableTotp: () -> Unit,
    onOpenRegenerateRecoveryCodes: () -> Unit,
    onOpenAddSecurityKey: () -> Unit,
    onDeleteSecurityKey: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isEnabled = status?.twoFactorEnabled == true
    val isTotpEnabled = status?.totpEnabled == true

    PasserelleSurfaceCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(Spacing.md),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                ) {
                    Text(
                        text = stringResource(Res.string.settings_2fa_section),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(Res.string.settings_2fa_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                    verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                ) {
                    if (status != null) {
                        PasserelleStatusPill(
                            label = stringResource(
                                if (isEnabled) {
                                    Res.string.settings_2fa_status_enabled
                                } else {
                                    Res.string.settings_2fa_status_disabled
                                },
                            ),
                            tone = if (isEnabled) {
                                PasserelleStatusTone.ACTIVE
                            } else {
                                PasserelleStatusTone.NEUTRAL
                            },
                            leadingDot = true,
                        )
                        if (status.isEnforced) {
                            PasserelleStatusPill(
                                label = stringResource(Res.string.settings_2fa_badge_enforced),
                                tone = PasserelleStatusTone.PRIMARY,
                            )
                        }
                    }
                }
            }

            if (isLoading || isSubmitting) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            // TOTP Authenticator row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                ) {
                    Text(
                        text = stringResource(Res.string.settings_2fa_totp_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    PasserelleStatusPill(
                        label = stringResource(
                            if (isTotpEnabled) {
                                Res.string.settings_2fa_status_enabled
                            } else {
                                Res.string.settings_2fa_status_disabled
                            },
                        ),
                        tone = if (isTotpEnabled) {
                            PasserelleStatusTone.ACTIVE
                        } else {
                            PasserelleStatusTone.NEUTRAL
                        },
                    )
                }

                if (isTotpEnabled) {
                    OutlinedButton(
                        onClick = onOpenDisableTotp,
                        enabled = !isSubmitting,
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.error,
                        ),
                        modifier = Modifier.pointerHoverIcon(
                            if (!isSubmitting) PointerIcon.Hand else PointerIcon.Default,
                        ),
                    ) {
                        Text(stringResource(Res.string.settings_2fa_totp_disable))
                    }
                } else {
                    FilledTonalButton(
                        onClick = onOpenTotpSetup,
                        enabled = !isSubmitting,
                        modifier = Modifier.pointerHoverIcon(
                            if (!isSubmitting) PointerIcon.Hand else PointerIcon.Default,
                        ),
                    ) {
                        Text(stringResource(Res.string.settings_2fa_totp_enable))
                    }
                }
            }

            // Recovery Codes row (visible when 2FA is active)
            if (status != null && status.twoFactorEnabled) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                    ) {
                        Text(
                            text = stringResource(Res.string.settings_2fa_recovery_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(
                                Res.string.settings_2fa_recovery_remaining,
                                status.recoveryCodesRemaining,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    OutlinedButton(
                        onClick = onOpenRegenerateRecoveryCodes,
                        enabled = !isSubmitting,
                        modifier = Modifier.pointerHoverIcon(
                            if (!isSubmitting) PointerIcon.Hand else PointerIcon.Default,
                        ),
                    ) {
                        Text(stringResource(Res.string.settings_2fa_recovery_regenerate))
                    }
                }
            }

            // WebAuthn Security Keys section
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(Res.string.settings_2fa_keys_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (isSecurityKeySupported) {
                        FilledTonalButton(
                            onClick = onOpenAddSecurityKey,
                            enabled = !isSubmitting,
                            modifier = Modifier.pointerHoverIcon(
                                if (!isSubmitting) PointerIcon.Hand else PointerIcon.Default,
                            ),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.size(Spacing.xs))
                            Text(stringResource(Res.string.settings_2fa_key_add))
                        }
                    }
                }

                if (!isSecurityKeySupported) {
                    Text(
                        text = stringResource(Res.string.settings_2fa_keys_web_only_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                val keys = status?.securityKeys.orEmpty()
                if (keys.isEmpty()) {
                    Text(
                        text = stringResource(Res.string.settings_2fa_keys_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        keys.forEach { key ->
                            SecurityKeyRow(
                                securityKey = key,
                                isDeleting = key.id in deletingSecurityKeyIds,
                                onDelete = { onDeleteSecurityKey(key.id) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SecurityKeyRow(
    securityKey: SecurityKeyInfo,
    isDeleting: Boolean,
    onDelete: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.md, vertical = Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            PasserelleIconBadge(
                icon = Icons.Default.Lock,
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                Text(
                    text = securityKey.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = securityKey.createdAt.toString().substringBefore('T'),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (isDeleting) {
                CircularProgressIndicator(
                    modifier = Modifier
                        .padding(Spacing.sm)
                        .size(20.dp),
                    strokeWidth = 2.dp,
                )
            } else {
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                ) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = stringResource(Res.string.action_delete),
                        tint = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}

@Composable
internal fun TotpSetupDialog(
    setupData: TotpSetupData,
    isSubmitting: Boolean,
    onCopySecret: (String) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var code by remember(setupData.secret) { mutableStateOf("") }
    val digitsCount = code.count { it.isDigit() }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        title = { Text(stringResource(Res.string.settings_2fa_totp_setup_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Spacing.md),
            ) {
                Text(
                    text = stringResource(Res.string.settings_2fa_totp_setup_instructions),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    SvgQrCodeView(svgContent = setupData.qrSvg)
                }

                Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    Text(
                        text = stringResource(Res.string.settings_2fa_totp_manual_key),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = Spacing.sm, vertical = Spacing.xs),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = setupData.secret,
                                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(
                                onClick = { onCopySecret(setupData.secret) },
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
                    value = code,
                    onValueChange = { input ->
                        if (input.length <= 8) code = input
                    },
                    label = { Text(stringResource(Res.string.auth_2fa_totp_label)) },
                    singleLine = true,
                    enabled = !isSubmitting,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Done,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(code) },
                enabled = !isSubmitting && digitsCount == 6,
                shape = CircleShape,
                modifier = Modifier.pointerHoverIcon(
                    if (!isSubmitting && digitsCount == 6) PointerIcon.Hand else PointerIcon.Default,
                ),
            ) {
                if (isSubmitting) {
                    CircularProgressIndicator(
                        modifier = Modifier
                            .size(16.dp)
                            .padding(end = Spacing.xs),
                        strokeWidth = 2.dp,
                    )
                }
                Text(stringResource(Res.string.settings_2fa_totp_confirm_button))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isSubmitting) {
                Text(stringResource(Res.string.action_cancel))
            }
        },
    )
}

@Composable
internal fun PasswordConfirmDialog(
    title: String,
    body: String,
    confirmLabel: String,
    isDestructive: Boolean,
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var password by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(stringResource(Res.string.settings_current_password)) },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    enabled = !isSubmitting,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(password) },
                enabled = !isSubmitting && password.isNotEmpty(),
                shape = CircleShape,
                colors = if (isDestructive) {
                    ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    )
                } else {
                    ButtonDefaults.buttonColors()
                },
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isSubmitting) {
                Text(stringResource(Res.string.action_cancel))
            }
        },
    )
}

@Composable
internal fun RecoveryCodesDialog(
    codes: List<String>,
    onCopyAll: (List<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        title = { Text(stringResource(Res.string.settings_2fa_recovery_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                Text(
                    text = stringResource(Res.string.settings_2fa_recovery_dialog_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(Spacing.md),
                        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                    ) {
                        codes.chunked(2).forEach { pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                            ) {
                                pair.forEach { code ->
                                    Text(
                                        text = code,
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontFamily = FontFamily.Monospace,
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
            }
        },
        confirmButton = {
            Button(
                onClick = { onCopyAll(codes) },
                shape = CircleShape,
            ) {
                Icon(
                    imageVector = Icons.Default.ContentCopy,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.size(Spacing.xs))
                Text(stringResource(Res.string.settings_2fa_recovery_copy_all))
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
internal fun AddSecurityKeyDialog(
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (String) -> Unit,
) {
    var name by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        title = { Text(stringResource(Res.string.settings_2fa_key_add)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { if (it.length <= 64) name = it },
                label = { Text(stringResource(Res.string.settings_2fa_key_name_label)) },
                placeholder = { Text(stringResource(Res.string.settings_2fa_key_name_placeholder)) },
                singleLine = true,
                enabled = !isSubmitting,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            Button(
                onClick = { onSubmit(name) },
                enabled = !isSubmitting && name.trim().isNotEmpty(),
                shape = CircleShape,
            ) {
                if (isSubmitting) {
                    CircularProgressIndicator(
                        modifier = Modifier
                            .size(16.dp)
                            .padding(end = Spacing.xs),
                        strokeWidth = 2.dp,
                    )
                }
                Text(stringResource(Res.string.settings_2fa_key_register_action))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isSubmitting) {
                Text(stringResource(Res.string.action_cancel))
            }
        },
    )
}
