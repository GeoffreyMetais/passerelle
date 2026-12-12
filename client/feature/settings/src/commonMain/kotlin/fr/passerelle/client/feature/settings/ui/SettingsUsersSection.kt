package fr.passerelle.client.feature.settings.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.input.PasswordVisualTransformation
import fr.passerelle.client.core.designsystem.component.PasserelleStatusPill
import fr.passerelle.client.core.designsystem.component.PasserelleStatusTone
import fr.passerelle.client.core.designsystem.component.PasserelleSurfaceCard
import fr.passerelle.client.core.designsystem.resources.Res
import fr.passerelle.client.core.designsystem.resources.action_cancel
import fr.passerelle.client.core.designsystem.resources.action_close
import fr.passerelle.client.core.designsystem.resources.action_delete
import fr.passerelle.client.core.designsystem.resources.action_save
import fr.passerelle.client.core.designsystem.resources.auth_password_label
import fr.passerelle.client.core.designsystem.resources.auth_username_label
import fr.passerelle.client.core.designsystem.resources.settings_2fa_policy_global_hint
import fr.passerelle.client.core.designsystem.resources.settings_2fa_policy_global_label
import fr.passerelle.client.core.designsystem.resources.settings_invite_copy
import fr.passerelle.client.core.designsystem.resources.settings_invite_created_body
import fr.passerelle.client.core.designsystem.resources.settings_invite_created_title
import fr.passerelle.client.core.designsystem.resources.settings_invite_expiry_24h
import fr.passerelle.client.core.designsystem.resources.settings_invite_expiry_30d
import fr.passerelle.client.core.designsystem.resources.settings_invite_expiry_7d
import fr.passerelle.client.core.designsystem.resources.settings_invite_share
import fr.passerelle.client.core.designsystem.resources.settings_invites_pending
import fr.passerelle.client.core.designsystem.resources.settings_new_password
import fr.passerelle.client.core.designsystem.resources.settings_role_admin
import fr.passerelle.client.core.designsystem.resources.settings_role_user
import fr.passerelle.client.core.designsystem.resources.settings_session_revoke
import fr.passerelle.client.core.designsystem.resources.settings_user_2fa_enabled
import fr.passerelle.client.core.designsystem.resources.settings_user_2fa_required
import fr.passerelle.client.core.designsystem.resources.settings_user_all_folders
import fr.passerelle.client.core.designsystem.resources.settings_user_can_write
import fr.passerelle.client.core.designsystem.resources.settings_user_create
import fr.passerelle.client.core.designsystem.resources.settings_user_delete
import fr.passerelle.client.core.designsystem.resources.settings_user_delete_confirm_body
import fr.passerelle.client.core.designsystem.resources.settings_user_delete_confirm_title
import fr.passerelle.client.core.designsystem.resources.settings_user_edit
import fr.passerelle.client.core.designsystem.resources.settings_user_folders_label
import fr.passerelle.client.core.designsystem.resources.settings_user_invite
import fr.passerelle.client.core.designsystem.resources.settings_user_no_folders
import fr.passerelle.client.core.designsystem.resources.settings_user_read_only
import fr.passerelle.client.core.designsystem.resources.settings_user_require_2fa_toggle
import fr.passerelle.client.core.designsystem.resources.settings_user_reset_2fa
import fr.passerelle.client.core.designsystem.resources.settings_user_reset_2fa_confirm_body
import fr.passerelle.client.core.designsystem.resources.settings_user_reset_2fa_confirm_title
import fr.passerelle.client.core.designsystem.resources.settings_user_reset_password
import fr.passerelle.client.core.designsystem.resources.settings_user_status_active
import fr.passerelle.client.core.designsystem.resources.settings_user_status_disabled
import fr.passerelle.client.core.designsystem.resources.settings_users_section
import fr.passerelle.client.core.designsystem.resources.settings_users_subtitle
import fr.passerelle.client.core.designsystem.theme.Spacing
import fr.passerelle.client.core.domain.model.CreatedInvite
import fr.passerelle.client.core.domain.model.RootFolder
import fr.passerelle.client.core.domain.model.SecurityPolicy
import fr.passerelle.client.core.domain.model.UserAccount
import fr.passerelle.client.core.domain.model.UserInvite
import fr.passerelle.client.core.domain.model.UserRole
import fr.passerelle.client.core.domain.model.UserRootPermission
import org.jetbrains.compose.resources.stringResource

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SettingsUsersCard(
    currentUserId: String?,
    users: List<UserAccount>,
    invites: List<UserInvite>,
    isLoading: Boolean,
    securityPolicy: SecurityPolicy?,
    isUpdatingSecurityPolicy: Boolean,
    onToggleGlobalRequireTwoFactor: (Boolean) -> Unit,
    onOpenCreateUser: () -> Unit,
    onOpenCreateInvite: () -> Unit,
    onEditUser: (UserAccount) -> Unit,
    onResetPassword: (UserAccount) -> Unit,
    onResetTwoFactor: (UserAccount) -> Unit,
    onDeleteUser: (UserAccount) -> Unit,
    onRevokeInvite: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    PasserelleSurfaceCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(Spacing.md),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                Text(
                    text = stringResource(Res.string.settings_users_section),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(Res.string.settings_users_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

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
                    horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                    ) {
                        Text(
                            text = stringResource(Res.string.settings_2fa_policy_global_label),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(Res.string.settings_2fa_policy_global_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    val policySwitchEnabled = !isUpdatingSecurityPolicy && securityPolicy != null
                    Switch(
                        checked = securityPolicy?.requireTwoFactorGlobal == true,
                        onCheckedChange = onToggleGlobalRequireTwoFactor,
                        enabled = policySwitchEnabled,
                        modifier = Modifier.pointerHoverIcon(
                            if (policySwitchEnabled) PointerIcon.Hand else PointerIcon.Default,
                        ),
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                Button(onClick = onOpenCreateInvite) {
                    Text(stringResource(Res.string.settings_user_invite))
                }
                FilledTonalButton(onClick = onOpenCreateUser) {
                    Text(stringResource(Res.string.settings_user_create))
                }
            }

            if (isLoading) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            users.forEachIndexed { idx, user ->
                if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = Spacing.xs),
                    verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                ) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                    ) {
                        Text(
                            text = user.username,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.align(Alignment.CenterVertically),
                        )
                        PasserelleStatusPill(
                            label = if (user.role == UserRole.ADMIN) {
                                stringResource(Res.string.settings_role_admin)
                            } else {
                                stringResource(Res.string.settings_role_user)
                            },
                            tone = if (user.role == UserRole.ADMIN) {
                                PasserelleStatusTone.ACTIVE
                            } else {
                                PasserelleStatusTone.NEUTRAL
                            },
                        )
                        if (user.twoFactorEnabled) {
                            PasserelleStatusPill(
                                label = stringResource(Res.string.settings_user_2fa_enabled),
                                tone = PasserelleStatusTone.ACTIVE,
                                leadingDot = true,
                            )
                        }
                        if (user.requireTwoFactor) {
                            PasserelleStatusPill(
                                label = stringResource(Res.string.settings_user_2fa_required),
                                tone = PasserelleStatusTone.PRIMARY,
                            )
                        }
                        if (!user.isActive) {
                            PasserelleStatusPill(
                                label = stringResource(Res.string.settings_user_status_disabled),
                                tone = PasserelleStatusTone.DANGER,
                            )
                        }
                    }

                    val foldersSummary = when {
                        user.role == UserRole.ADMIN -> stringResource(Res.string.settings_user_all_folders)
                        user.rootPermissions.isEmpty() -> stringResource(Res.string.settings_user_no_folders)
                        else -> user.rootPermissions.joinToString(", ") { perm ->
                            if (perm.canWrite) "${perm.rootName} (RW)" else "${perm.rootName} (RO)"
                        }
                    }
                    Text(
                        text = foldersSummary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                    ) {
                        TextButton(onClick = { onEditUser(user) }) {
                            Text(stringResource(Res.string.settings_user_edit))
                        }
                        TextButton(onClick = { onResetPassword(user) }) {
                            Text(stringResource(Res.string.settings_user_reset_password))
                        }
                        if (user.twoFactorEnabled && user.id != currentUserId) {
                            TextButton(onClick = { onResetTwoFactor(user) }) {
                                Text(stringResource(Res.string.settings_user_reset_2fa))
                            }
                        }
                        if (user.id != currentUserId) {
                            TextButton(
                                onClick = { onDeleteUser(user) },
                                colors = ButtonDefaults.textButtonColors(
                                    contentColor = MaterialTheme.colorScheme.error,
                                ),
                            ) {
                                Text(stringResource(Res.string.settings_user_delete))
                            }
                        }
                    }
                }
            }

            if (invites.isNotEmpty()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Text(
                    text = stringResource(Res.string.settings_invites_pending),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                invites.forEach { invite ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                        ) {
                            val roleLabel = if (invite.role == UserRole.ADMIN) {
                                stringResource(Res.string.settings_role_admin)
                            } else {
                                stringResource(Res.string.settings_role_user)
                            }
                            val folders = when {
                                invite.role == UserRole.ADMIN -> stringResource(Res.string.settings_user_all_folders)
                                invite.rootPermissions.isEmpty() -> stringResource(Res.string.settings_user_no_folders)
                                else -> invite.rootPermissions.joinToString(", ") { it.rootName }
                            }
                            Text(
                                text = "$roleLabel • $folders",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = invite.expiresAt.toString().substringBefore('T'),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(onClick = { onRevokeInvite(invite.id) }) {
                            Text(stringResource(Res.string.settings_session_revoke))
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RoleAndPermissionsPicker(
    role: UserRole,
    onRoleChange: (UserRole) -> Unit,
    allRoots: List<RootFolder>,
    selectedRoots: MutableMap<String, Boolean>,
) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            FilterChip(
                selected = role == UserRole.USER,
                onClick = { onRoleChange(UserRole.USER) },
                label = { Text(stringResource(Res.string.settings_role_user)) },
            )
            FilterChip(
                selected = role == UserRole.ADMIN,
                onClick = { onRoleChange(UserRole.ADMIN) },
                label = { Text(stringResource(Res.string.settings_role_admin)) },
            )
        }

        if (role == UserRole.USER && allRoots.isNotEmpty()) {
            Text(
                text = stringResource(Res.string.settings_user_folders_label),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            allRoots.forEach { root ->
                val isSelected = selectedRoots.containsKey(root.name)
                val canWrite = selectedRoots[root.name] == true
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = isSelected,
                            onCheckedChange = { checked ->
                                if (checked) {
                                    selectedRoots[root.name] = false
                                } else {
                                    selectedRoots.remove(root.name)
                                }
                            },
                        )
                        Text(
                            text = root.name,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    if (isSelected && !root.isReadOnly) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                        ) {
                            Text(
                                text = if (canWrite) {
                                    stringResource(Res.string.settings_user_can_write)
                                } else {
                                    stringResource(Res.string.settings_user_read_only)
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Switch(
                                checked = canWrite,
                                onCheckedChange = { selectedRoots[root.name] = it },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun CreateUserDialog(
    allRoots: List<RootFolder>,
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (
        username: String,
        password: String,
        role: UserRole,
        perms: List<UserRootPermission>,
        requireTwoFactor: Boolean,
    ) -> Unit,
) {
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var role by remember { mutableStateOf(UserRole.USER) }
    var requireTwoFactor by remember { mutableStateOf(false) }
    val selectedRoots = remember { mutableStateMapOf<String, Boolean>() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.settings_user_create)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text(stringResource(Res.string.auth_username_label)) },
                    singleLine = true,
                    enabled = !isSubmitting,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(stringResource(Res.string.auth_password_label)) },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    enabled = !isSubmitting,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(Res.string.settings_user_require_2fa_toggle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Switch(
                        checked = requireTwoFactor,
                        onCheckedChange = { requireTwoFactor = it },
                        enabled = !isSubmitting,
                    )
                }
                RoleAndPermissionsPicker(
                    role = role,
                    onRoleChange = { role = it },
                    allRoots = allRoots,
                    selectedRoots = selectedRoots,
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val perms = selectedRoots.entries.map { UserRootPermission(it.key, it.value) }
                    onSubmit(username, password, role, perms, requireTwoFactor)
                },
                enabled = !isSubmitting && username.trim().length >= 3 && password.length >= 8,
            ) {
                Text(stringResource(Res.string.settings_user_create))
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
internal fun EditUserDialog(
    user: UserAccount,
    allRoots: List<RootFolder>,
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (
        role: UserRole,
        isActive: Boolean,
        perms: List<UserRootPermission>,
        requireTwoFactor: Boolean,
    ) -> Unit,
) {
    var role by remember(user) { mutableStateOf(user.role) }
    var isActive by remember(user) { mutableStateOf(user.isActive) }
    var requireTwoFactor by remember(user) { mutableStateOf(user.requireTwoFactor) }
    val selectedRoots = remember(user) {
        mutableStateMapOf<String, Boolean>().apply {
            user.rootPermissions.forEach { put(it.rootName, it.canWrite) }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${stringResource(Res.string.settings_user_edit)} — ${user.username}") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = if (isActive) {
                            stringResource(Res.string.settings_user_status_active)
                        } else {
                            stringResource(Res.string.settings_user_status_disabled)
                        },
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Switch(checked = isActive, onCheckedChange = { isActive = it })
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(Res.string.settings_user_require_2fa_toggle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Switch(
                        checked = requireTwoFactor,
                        onCheckedChange = { requireTwoFactor = it },
                        enabled = !isSubmitting,
                    )
                }
                RoleAndPermissionsPicker(
                    role = role,
                    onRoleChange = { role = it },
                    allRoots = allRoots,
                    selectedRoots = selectedRoots,
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val perms = selectedRoots.entries.map { UserRootPermission(it.key, it.value) }
                    onSubmit(role, isActive, perms, requireTwoFactor)
                },
                enabled = !isSubmitting,
            ) {
                Text(stringResource(Res.string.action_save))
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
internal fun ResetUserPasswordDialog(
    user: UserAccount,
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (newPassword: String) -> Unit,
) {
    var newPassword by remember(user.id) { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${stringResource(Res.string.settings_user_reset_password)} — ${user.username}") },
        text = {
            OutlinedTextField(
                value = newPassword,
                onValueChange = { newPassword = it },
                label = { Text(stringResource(Res.string.settings_new_password)) },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                enabled = !isSubmitting,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            Button(
                onClick = { onSubmit(newPassword) },
                enabled = !isSubmitting && newPassword.length >= 8,
            ) {
                Text(stringResource(Res.string.action_save))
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
internal fun ResetUserTwoFactorConfirmDialog(
    user: UserAccount,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.settings_user_reset_2fa_confirm_title, user.username)) },
        text = { Text(stringResource(Res.string.settings_user_reset_2fa_confirm_body)) },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
            ) {
                Text(stringResource(Res.string.settings_user_reset_2fa))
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
internal fun DeleteUserConfirmDialog(
    user: UserAccount,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.settings_user_delete_confirm_title, user.username)) },
        text = { Text(stringResource(Res.string.settings_user_delete_confirm_body)) },
        confirmButton = {
            Button(
                onClick = onConfirm,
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CreateInviteDialog(
    allRoots: List<RootFolder>,
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (role: UserRole, perms: List<UserRootPermission>, expiresInSeconds: Long) -> Unit,
) {
    var role by remember { mutableStateOf(UserRole.USER) }
    var expiresInSeconds by remember { mutableStateOf(7L * 24 * 3600) }
    val selectedRoots = remember { mutableStateMapOf<String, Boolean>() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.settings_user_invite)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                RoleAndPermissionsPicker(
                    role = role,
                    onRoleChange = { role = it },
                    allRoots = allRoots,
                    selectedRoots = selectedRoots,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    FilterChip(
                        selected = expiresInSeconds == 24L * 3600,
                        onClick = { expiresInSeconds = 24L * 3600 },
                        label = { Text(stringResource(Res.string.settings_invite_expiry_24h)) },
                    )
                    FilterChip(
                        selected = expiresInSeconds == 7L * 24 * 3600,
                        onClick = { expiresInSeconds = 7L * 24 * 3600 },
                        label = { Text(stringResource(Res.string.settings_invite_expiry_7d)) },
                    )
                    FilterChip(
                        selected = expiresInSeconds == 30L * 24 * 3600,
                        onClick = { expiresInSeconds = 30L * 24 * 3600 },
                        label = { Text(stringResource(Res.string.settings_invite_expiry_30d)) },
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val perms = selectedRoots.entries.map { UserRootPermission(it.key, it.value) }
                    onSubmit(role, perms, expiresInSeconds)
                },
                enabled = !isSubmitting,
            ) {
                Text(stringResource(Res.string.settings_user_invite))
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
internal fun CreatedInviteDialog(
    invite: CreatedInvite,
    inviteUrl: String,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.settings_invite_created_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                Text(
                    text = stringResource(Res.string.settings_invite_created_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = inviteUrl,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(Spacing.sm),
                    )
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                OutlinedButton(onClick = onCopy) {
                    Text(stringResource(Res.string.settings_invite_copy))
                }
                Button(onClick = onShare) {
                    Text(stringResource(Res.string.settings_invite_share))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(Res.string.action_close))
            }
        },
    )
}
