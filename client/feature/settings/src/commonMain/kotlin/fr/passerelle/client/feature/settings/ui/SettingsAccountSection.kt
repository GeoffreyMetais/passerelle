package fr.passerelle.client.feature.settings.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import fr.passerelle.client.core.designsystem.component.PasserelleStatusPill
import fr.passerelle.client.core.designsystem.component.PasserelleStatusTone
import fr.passerelle.client.core.designsystem.component.PasserelleSurfaceCard
import fr.passerelle.client.core.designsystem.resources.Res
import fr.passerelle.client.core.designsystem.resources.action_cancel
import fr.passerelle.client.core.designsystem.resources.auth_confirm_password_label
import fr.passerelle.client.core.designsystem.resources.logout_confirm_button
import fr.passerelle.client.core.designsystem.resources.settings_account_section
import fr.passerelle.client.core.designsystem.resources.settings_change_password
import fr.passerelle.client.core.designsystem.resources.settings_current_password
import fr.passerelle.client.core.designsystem.resources.settings_new_password
import fr.passerelle.client.core.designsystem.resources.settings_role_admin
import fr.passerelle.client.core.designsystem.resources.settings_role_user
import fr.passerelle.client.core.designsystem.resources.settings_session_current
import fr.passerelle.client.core.designsystem.resources.settings_session_revoke
import fr.passerelle.client.core.designsystem.resources.settings_session_section_subtitle
import fr.passerelle.client.core.designsystem.resources.settings_session_section_title
import fr.passerelle.client.core.designsystem.resources.settings_sessions_revoke_others
import fr.passerelle.client.core.designsystem.resources.settings_sessions_section
import fr.passerelle.client.core.designsystem.theme.Spacing
import fr.passerelle.client.core.domain.model.CurrentUser
import fr.passerelle.client.core.domain.model.UserRole
import fr.passerelle.client.core.domain.model.UserSessionInfo
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun SettingsAccountCard(
    currentUser: CurrentUser?,
    onOpenChangePassword: () -> Unit,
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
                text = stringResource(Res.string.settings_account_section),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    Text(
                        text = currentUser?.username ?: "—",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (currentUser != null) {
                        PasserelleStatusPill(
                            label = if (currentUser.role == UserRole.ADMIN) {
                                stringResource(Res.string.settings_role_admin)
                            } else {
                                stringResource(Res.string.settings_role_user)
                            },
                            tone = if (currentUser.role == UserRole.ADMIN) {
                                PasserelleStatusTone.ACTIVE
                            } else {
                                PasserelleStatusTone.NEUTRAL
                            },
                        )
                    }
                }
                OutlinedButton(onClick = onOpenChangePassword) {
                    Text(text = stringResource(Res.string.settings_change_password))
                }
            }
        }
    }
}

@Composable
internal fun SettingsSessionsCard(
    sessions: List<UserSessionInfo>,
    isLoading: Boolean,
    revokingIds: Set<String>,
    isRevokingOtherSessions: Boolean,
    onRevokeSession: (String) -> Unit,
    onRevokeOtherSessions: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val hasOtherSessions = sessions.any { !it.isCurrent }
    PasserelleSurfaceCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(Spacing.md),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(Res.string.settings_sessions_section),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (hasOtherSessions) {
                    OutlinedButton(
                        onClick = onRevokeOtherSessions,
                        enabled = !isRevokingOtherSessions && !isLoading,
                    ) {
                        Text(
                            text = stringResource(
                                fr.passerelle.client.core.designsystem.resources.Res.string.settings_sessions_revoke_others,
                            ),
                        )
                    }
                }
            }

            if (isLoading || isRevokingOtherSessions) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            sessions.forEachIndexed { idx, session ->
                if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = Spacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                        ) {
                            Text(
                                text = session.deviceName,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            if (session.isCurrent) {
                                PasserelleStatusPill(
                                    label = stringResource(Res.string.settings_session_current),
                                    tone = PasserelleStatusTone.ACTIVE,
                                )
                            }
                        }
                        Text(
                            text = session.createdAt.toString().substringBefore('T'),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (!session.isCurrent) {
                        TextButton(
                            onClick = { onRevokeSession(session.id) },
                            enabled = session.id !in revokingIds && !isRevokingOtherSessions,
                        ) {
                            Text(text = stringResource(Res.string.settings_session_revoke))
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ChangePasswordDialog(
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (current: String, newPass: String, confirm: String) -> Unit,
) {
    var currentPassword by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.settings_change_password)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                OutlinedTextField(
                    value = currentPassword,
                    onValueChange = { currentPassword = it },
                    label = { Text(stringResource(Res.string.settings_current_password)) },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    enabled = !isSubmitting,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = newPassword,
                    onValueChange = { newPassword = it },
                    label = { Text(stringResource(Res.string.settings_new_password)) },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    enabled = !isSubmitting,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = confirmPassword,
                    onValueChange = { confirmPassword = it },
                    label = { Text(stringResource(Res.string.auth_confirm_password_label)) },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    enabled = !isSubmitting,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSubmit(currentPassword, newPassword, confirmPassword) },
                enabled = !isSubmitting && currentPassword.isNotEmpty() && newPassword.length >= 8,
            ) {
                Text(stringResource(Res.string.settings_change_password))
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
internal fun SettingsLogoutCard(
    onRequestLogout: () -> Unit,
    modifier: Modifier = Modifier,
) {
    PasserelleSurfaceCard(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                Text(
                    text = stringResource(Res.string.settings_session_section_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(Res.string.settings_session_section_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            OutlinedButton(
                onClick = onRequestLogout,
                shape = CircleShape,
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = MaterialTheme.colorScheme.error,
                ),
                border = BorderStroke(
                    1.dp,
                    MaterialTheme.colorScheme.error.copy(alpha = 0.6f),
                ),
                modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Logout,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.size(Spacing.xs))
                Text(stringResource(Res.string.logout_confirm_button))
            }
        }
    }
}

