package fr.passerelle.client.feature.settings.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Refresh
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
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import fr.passerelle.client.core.designsystem.component.PasserelleIconBadge
import fr.passerelle.client.core.designsystem.component.PasserelleStatusPill
import fr.passerelle.client.core.designsystem.component.PasserelleStatusTone
import fr.passerelle.client.core.designsystem.component.PasserelleSurfaceCard
import fr.passerelle.client.core.designsystem.component.PasserelleToolbarButton
import fr.passerelle.client.core.designsystem.error.ErrorMessageKey
import fr.passerelle.client.core.designsystem.error.UiError
import fr.passerelle.client.core.designsystem.error.resolveMessage
import fr.passerelle.client.core.designsystem.icon.PasserelleIcons
import fr.passerelle.client.core.designsystem.resources.Res
import fr.passerelle.client.core.designsystem.resources.action_cancel
import fr.passerelle.client.core.designsystem.resources.action_delete
import fr.passerelle.client.core.designsystem.resources.action_refresh
import fr.passerelle.client.core.designsystem.resources.error_already_exists
import fr.passerelle.client.core.designsystem.resources.error_forbidden_path
import fr.passerelle.client.core.designsystem.resources.error_generic
import fr.passerelle.client.core.designsystem.resources.error_invalid_credentials
import fr.passerelle.client.core.designsystem.resources.error_invalid_operation
import fr.passerelle.client.core.designsystem.resources.error_invalid_server_url
import fr.passerelle.client.core.designsystem.resources.error_invalid_slug
import fr.passerelle.client.core.designsystem.resources.error_network
import fr.passerelle.client.core.designsystem.resources.error_not_found
import fr.passerelle.client.core.designsystem.resources.error_rate_limited
import fr.passerelle.client.core.designsystem.resources.error_read_only
import fr.passerelle.client.core.designsystem.resources.error_required_fields
import fr.passerelle.client.core.designsystem.resources.error_reserved_slug
import fr.passerelle.client.core.designsystem.resources.error_root_already_exists
import fr.passerelle.client.core.designsystem.resources.error_server
import fr.passerelle.client.core.designsystem.resources.error_slug_exists
import fr.passerelle.client.core.designsystem.resources.error_timeout
import fr.passerelle.client.core.designsystem.resources.error_unauthorized
import fr.passerelle.client.core.designsystem.resources.logout_confirm_button
import fr.passerelle.client.core.designsystem.resources.logout_confirm_message
import fr.passerelle.client.core.designsystem.resources.logout_confirm_title
import fr.passerelle.client.core.designsystem.resources.roots_add_button
import fr.passerelle.client.core.designsystem.resources.roots_badge_static
import fr.passerelle.client.core.designsystem.resources.roots_delete_action
import fr.passerelle.client.core.designsystem.resources.roots_empty
import fr.passerelle.client.core.designsystem.resources.roots_field_name_label
import fr.passerelle.client.core.designsystem.resources.roots_field_name_placeholder
import fr.passerelle.client.core.designsystem.resources.roots_field_path_label
import fr.passerelle.client.core.designsystem.resources.roots_field_path_placeholder
import fr.passerelle.client.core.designsystem.resources.settings_root_os_readonly_badge
import fr.passerelle.client.core.designsystem.resources.settings_root_os_readonly_hint
import fr.passerelle.client.core.designsystem.resources.settings_root_readonly_label
import fr.passerelle.client.core.designsystem.resources.settings_root_readonly_toggle
import fr.passerelle.client.core.designsystem.resources.settings_root_readwrite_label
import fr.passerelle.client.core.designsystem.resources.settings_root_static_hint
import fr.passerelle.client.core.designsystem.resources.settings_roots_section_subtitle
import fr.passerelle.client.core.designsystem.resources.settings_roots_section_title
import fr.passerelle.client.core.designsystem.resources.settings_session_section_subtitle
import fr.passerelle.client.core.designsystem.resources.settings_session_section_title
import fr.passerelle.client.core.designsystem.resources.settings_subtitle
import fr.passerelle.client.core.designsystem.resources.settings_title
import fr.passerelle.client.core.designsystem.resources.error_account_disabled
import fr.passerelle.client.core.designsystem.resources.error_forbidden
import fr.passerelle.client.core.designsystem.resources.error_invalid_invite
import fr.passerelle.client.core.designsystem.resources.error_invalid_password
import fr.passerelle.client.core.designsystem.resources.error_invalid_two_factor_code
import fr.passerelle.client.core.designsystem.resources.error_invalid_username
import fr.passerelle.client.core.designsystem.resources.error_invite_already_used
import fr.passerelle.client.core.designsystem.resources.error_invite_expired
import fr.passerelle.client.core.designsystem.resources.error_last_admin_protected
import fr.passerelle.client.core.designsystem.resources.error_password_mismatch
import fr.passerelle.client.core.designsystem.resources.error_password_too_short
import fr.passerelle.client.core.designsystem.resources.error_security_key_cancelled
import fr.passerelle.client.core.designsystem.resources.error_security_key_failed
import fr.passerelle.client.core.designsystem.resources.error_security_key_not_found
import fr.passerelle.client.core.designsystem.resources.error_security_key_unsupported
import fr.passerelle.client.core.designsystem.resources.error_setup_already_completed
import fr.passerelle.client.core.designsystem.resources.error_two_factor_challenge_expired
import fr.passerelle.client.core.designsystem.resources.error_two_factor_required
import fr.passerelle.client.core.designsystem.resources.error_user_already_exists
import fr.passerelle.client.core.designsystem.resources.settings_2fa_key_added_snackbar
import fr.passerelle.client.core.designsystem.resources.settings_2fa_key_deleted_snackbar
import fr.passerelle.client.core.designsystem.resources.settings_2fa_policy_updated_snackbar
import fr.passerelle.client.core.designsystem.resources.settings_2fa_recovery_copied
import fr.passerelle.client.core.designsystem.resources.settings_2fa_recovery_regenerate
import fr.passerelle.client.core.designsystem.resources.settings_2fa_recovery_regenerate_body
import fr.passerelle.client.core.designsystem.resources.settings_2fa_recovery_regenerate_title
import fr.passerelle.client.core.designsystem.resources.settings_2fa_totp_disable
import fr.passerelle.client.core.designsystem.resources.settings_2fa_totp_disable_body
import fr.passerelle.client.core.designsystem.resources.settings_2fa_totp_disable_title
import fr.passerelle.client.core.designsystem.resources.settings_2fa_totp_disabled_snackbar
import fr.passerelle.client.core.designsystem.resources.settings_2fa_totp_enabled_snackbar
import fr.passerelle.client.core.designsystem.resources.settings_2fa_totp_key_copied
import fr.passerelle.client.core.designsystem.resources.settings_invite_copied
import fr.passerelle.client.core.designsystem.resources.settings_invite_created_title
import fr.passerelle.client.core.designsystem.resources.settings_invite_revoked
import fr.passerelle.client.core.designsystem.resources.settings_password_changed
import fr.passerelle.client.core.designsystem.resources.settings_session_revoked
import fr.passerelle.client.core.designsystem.resources.settings_sessions_others_revoked
import fr.passerelle.client.core.designsystem.resources.settings_user_2fa_reset_snackbar
import fr.passerelle.client.core.designsystem.resources.settings_user_created
import fr.passerelle.client.core.designsystem.resources.settings_user_deleted
import fr.passerelle.client.core.designsystem.resources.settings_user_password_reset
import fr.passerelle.client.core.designsystem.resources.settings_user_updated
import fr.passerelle.client.core.designsystem.resources.snackbar_root_added
import fr.passerelle.client.core.designsystem.resources.snackbar_root_deleted
import fr.passerelle.client.core.designsystem.resources.snackbar_root_updated
import fr.passerelle.client.core.designsystem.theme.Spacing
import fr.passerelle.client.core.domain.model.RootFolder
import fr.passerelle.client.core.domain.model.UserAccount
import fr.passerelle.client.core.domain.model.UserRole
import fr.passerelle.client.core.domain.model.UserRootPermission
import fr.passerelle.client.feature.settings.presentation.SettingsUiEvent
import fr.passerelle.client.feature.settings.presentation.SettingsUiState
import fr.passerelle.client.feature.settings.presentation.SettingsViewModel
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

@Composable
fun SettingsRoute(
    viewModel: SettingsViewModel,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val rootAddedMsg = stringResource(Res.string.snackbar_root_added)
    val rootUpdatedMsg = stringResource(Res.string.snackbar_root_updated)
    val rootDeletedMsg = stringResource(Res.string.snackbar_root_deleted)
    val passwordChangedMsg = stringResource(Res.string.settings_password_changed)
    val sessionRevokedMsg = stringResource(Res.string.settings_session_revoked)
    val otherSessionsRevokedMsg = stringResource(
        fr.passerelle.client.core.designsystem.resources.Res.string.settings_sessions_others_revoked,
    )
    val totpEnabledMsg = stringResource(Res.string.settings_2fa_totp_enabled_snackbar)
    val totpDisabledMsg = stringResource(Res.string.settings_2fa_totp_disabled_snackbar)
    val totpSecretCopiedMsg = stringResource(Res.string.settings_2fa_totp_key_copied)
    val recoveryCodesCopiedMsg = stringResource(Res.string.settings_2fa_recovery_copied)
    val securityKeyAddedMsg = stringResource(Res.string.settings_2fa_key_added_snackbar)
    val securityKeyDeletedMsg = stringResource(Res.string.settings_2fa_key_deleted_snackbar)
    val securityPolicyUpdatedMsg = stringResource(Res.string.settings_2fa_policy_updated_snackbar)
    val userCreatedMsg = stringResource(Res.string.settings_user_created)
    val userUpdatedMsg = stringResource(Res.string.settings_user_updated)
    val userDeletedMsg = stringResource(Res.string.settings_user_deleted)
    val userPasswordResetMsg = stringResource(Res.string.settings_user_password_reset)
    val userTwoFactorResetMsg = stringResource(Res.string.settings_user_2fa_reset_snackbar)
    val inviteRevokedMsg = stringResource(Res.string.settings_invite_revoked)
    val inviteCopiedMsg = stringResource(Res.string.settings_invite_copied)
    val inviteTitle = stringResource(Res.string.settings_invite_created_title)

    val lifecycleOwner = LocalLifecycleOwner.current
    val hasPendingInvites = uiState.invites.isNotEmpty()
    LaunchedEffect(lifecycleOwner, viewModel) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            viewModel.refreshAll()
        }
    }
    LaunchedEffect(lifecycleOwner, viewModel, uiState.isAdmin, hasPendingInvites) {
        if (!uiState.isAdmin) return@LaunchedEffect
        val pollIntervalMs = if (hasPendingInvites) 5_000L else 15_000L
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                delay(pollIntervalMs)
                viewModel.refreshUsersAndInvites(silent = true)
            }
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            val msg = when (event) {
                SettingsUiEvent.RootAdded -> rootAddedMsg
                SettingsUiEvent.RootUpdated -> rootUpdatedMsg
                SettingsUiEvent.RootDeleted -> rootDeletedMsg
                SettingsUiEvent.PasswordChanged -> passwordChangedMsg
                SettingsUiEvent.SessionRevoked -> sessionRevokedMsg
                SettingsUiEvent.OtherSessionsRevoked -> otherSessionsRevokedMsg
                SettingsUiEvent.TotpEnabled -> totpEnabledMsg
                SettingsUiEvent.TotpDisabled -> totpDisabledMsg
                SettingsUiEvent.TotpSecretCopied -> totpSecretCopiedMsg
                SettingsUiEvent.RecoveryCodesCopied -> recoveryCodesCopiedMsg
                SettingsUiEvent.SecurityKeyAdded -> securityKeyAddedMsg
                SettingsUiEvent.SecurityKeyDeleted -> securityKeyDeletedMsg
                SettingsUiEvent.SecurityPolicyUpdated -> securityPolicyUpdatedMsg
                SettingsUiEvent.UserCreated -> userCreatedMsg
                SettingsUiEvent.UserUpdated -> userUpdatedMsg
                SettingsUiEvent.UserDeleted -> userDeletedMsg
                SettingsUiEvent.UserPasswordReset -> userPasswordResetMsg
                SettingsUiEvent.UserTwoFactorReset -> userTwoFactorResetMsg
                SettingsUiEvent.InviteRevoked -> inviteRevokedMsg
                SettingsUiEvent.InviteCopied -> inviteCopiedMsg
                is SettingsUiEvent.Error -> event.error.getResolvedMessage()
            }
            snackbarHostState.showSnackbar(msg)
        }
    }

    SettingsScreenContent(
        uiState = uiState,
        snackbarHostState = snackbarHostState,
        onRefreshAll = viewModel::refreshAll,
        onOpenChangePassword = viewModel::openChangePassword,
        onDismissChangePassword = viewModel::dismissChangePassword,
        onSubmitChangePassword = viewModel::submitChangePassword,
        onOpenTotpSetup = viewModel::openTotpSetup,
        onDismissTotpSetup = viewModel::dismissTotpSetup,
        onConfirmTotpSetup = viewModel::confirmTotpSetup,
        onCopyTotpSecret = viewModel::copyTotpSecret,
        onOpenDisableTotp = viewModel::openDisableTotp,
        onDismissDisableTotp = viewModel::dismissDisableTotp,
        onSubmitDisableTotp = viewModel::submitDisableTotp,
        onOpenRegenerateRecoveryCodes = viewModel::openRegenerateRecoveryCodes,
        onDismissRegenerateRecoveryCodes = viewModel::dismissRegenerateRecoveryCodes,
        onSubmitRegenerateRecoveryCodes = viewModel::submitRegenerateRecoveryCodes,
        onDismissGeneratedRecoveryCodes = viewModel::dismissGeneratedRecoveryCodes,
        onCopyRecoveryCodes = viewModel::copyRecoveryCodes,
        onOpenAddSecurityKey = viewModel::openAddSecurityKey,
        onDismissAddSecurityKey = viewModel::dismissAddSecurityKey,
        onSubmitAddSecurityKey = viewModel::submitAddSecurityKey,
        onDeleteSecurityKey = viewModel::deleteSecurityKey,
        onToggleGlobalRequireTwoFactor = viewModel::toggleGlobalRequireTwoFactor,
        onRevokeSession = viewModel::revokeSession,
        onRevokeOtherSessions = viewModel::revokeOtherSessions,
        onOpenCreateUser = viewModel::openCreateUser,
        onDismissCreateUser = viewModel::dismissCreateUser,
        onSubmitCreateUser = viewModel::submitCreateUser,
        onEditUser = viewModel::openEditUser,
        onDismissEditUser = viewModel::dismissEditUser,
        onSubmitEditUser = viewModel::submitEditUser,
        onOpenResetPassword = viewModel::openResetPassword,
        onDismissResetPassword = viewModel::dismissResetPassword,
        onSubmitResetPassword = viewModel::submitResetPassword,
        onRequestResetUserTwoFactor = viewModel::requestResetUserTwoFactor,
        onDismissResetUserTwoFactor = viewModel::dismissResetUserTwoFactor,
        onConfirmResetUserTwoFactor = viewModel::confirmResetUserTwoFactor,
        onRequestDeleteUser = viewModel::requestDeleteUser,
        onDismissDeleteUser = viewModel::dismissDeleteUser,
        onConfirmDeleteUser = viewModel::confirmDeleteUser,
        onOpenCreateInvite = viewModel::openCreateInvite,
        onDismissCreateInvite = viewModel::dismissCreateInvite,
        onSubmitCreateInvite = viewModel::submitCreateInvite,
        onDismissCreatedInvite = viewModel::dismissCreatedInvite,
        buildInviteUrl = viewModel::buildInviteLink,
        onCopyInviteLink = viewModel::copyInviteLink,
        onShareInviteLink = { token -> viewModel.shareInviteLink(token, inviteTitle) },
        onRevokeInvite = viewModel::revokeInvite,
        onNewRootNameChange = viewModel::onNewRootNameChange,
        onNewRootPathChange = viewModel::onNewRootPathChange,
        onNewRootReadOnlyChange = viewModel::onNewRootReadOnlyChange,
        onAddRoot = viewModel::addRoot,
        onToggleRootReadOnly = viewModel::toggleRootReadOnly,
        onRequestDeleteRoot = viewModel::requestDeleteRoot,
        onDismissDeleteRoot = viewModel::dismissDeleteRoot,
        onConfirmDeleteRoot = viewModel::confirmDeleteRoot,
        onRequestLogout = viewModel::requestLogout,
        onDismissLogout = viewModel::dismissLogout,
        onConfirmLogout = viewModel::confirmLogout,
        modifier = modifier,
    )
}

@Composable
fun SettingsScreenContent(
    uiState: SettingsUiState,
    snackbarHostState: SnackbarHostState,
    onRefreshAll: () -> Unit,
    onOpenChangePassword: () -> Unit,
    onDismissChangePassword: () -> Unit,
    onSubmitChangePassword: (String, String, String) -> Unit,
    onOpenTotpSetup: () -> Unit,
    onDismissTotpSetup: () -> Unit,
    onConfirmTotpSetup: (String) -> Unit,
    onCopyTotpSecret: (String) -> Unit,
    onOpenDisableTotp: () -> Unit,
    onDismissDisableTotp: () -> Unit,
    onSubmitDisableTotp: (String) -> Unit,
    onOpenRegenerateRecoveryCodes: () -> Unit,
    onDismissRegenerateRecoveryCodes: () -> Unit,
    onSubmitRegenerateRecoveryCodes: (String) -> Unit,
    onDismissGeneratedRecoveryCodes: () -> Unit,
    onCopyRecoveryCodes: (List<String>) -> Unit,
    onOpenAddSecurityKey: () -> Unit,
    onDismissAddSecurityKey: () -> Unit,
    onSubmitAddSecurityKey: (String) -> Unit,
    onDeleteSecurityKey: (String) -> Unit,
    onToggleGlobalRequireTwoFactor: (Boolean) -> Unit,
    onRevokeSession: (String) -> Unit,
    onRevokeOtherSessions: () -> Unit,
    onOpenCreateUser: () -> Unit,
    onDismissCreateUser: () -> Unit,
    onSubmitCreateUser: (String, String, UserRole, List<UserRootPermission>, Boolean) -> Unit,
    onEditUser: (UserAccount) -> Unit,
    onDismissEditUser: () -> Unit,
    onSubmitEditUser: (String, UserRole, Boolean, List<UserRootPermission>, Boolean) -> Unit,
    onOpenResetPassword: (UserAccount) -> Unit,
    onDismissResetPassword: () -> Unit,
    onSubmitResetPassword: (String, String) -> Unit,
    onRequestResetUserTwoFactor: (UserAccount) -> Unit,
    onDismissResetUserTwoFactor: () -> Unit,
    onConfirmResetUserTwoFactor: () -> Unit,
    onRequestDeleteUser: (UserAccount) -> Unit,
    onDismissDeleteUser: () -> Unit,
    onConfirmDeleteUser: () -> Unit,
    onOpenCreateInvite: () -> Unit,
    onDismissCreateInvite: () -> Unit,
    onSubmitCreateInvite: (UserRole, List<UserRootPermission>, Long) -> Unit,
    onDismissCreatedInvite: () -> Unit,
    buildInviteUrl: (String) -> String,
    onCopyInviteLink: (String) -> Unit,
    onShareInviteLink: (String) -> Unit,
    onRevokeInvite: (String) -> Unit,
    onNewRootNameChange: (String) -> Unit,
    onNewRootPathChange: (String) -> Unit,
    onNewRootReadOnlyChange: (Boolean) -> Unit,
    onAddRoot: () -> Unit,
    onToggleRootReadOnly: (RootFolder) -> Unit,
    onRequestDeleteRoot: (RootFolder) -> Unit,
    onDismissDeleteRoot: () -> Unit,
    onConfirmDeleteRoot: () -> Unit,
    onRequestLogout: () -> Unit,
    onDismissLogout: () -> Unit,
    onConfirmLogout: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.surface,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState()),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 840.dp)
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.md, vertical = Spacing.md),
                verticalArrangement = Arrangement.spacedBy(Spacing.lg),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = stringResource(Res.string.settings_title),
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        PasserelleToolbarButton(
                            tooltipText = stringResource(Res.string.action_refresh),
                            icon = Icons.Default.Refresh,
                            onClick = onRefreshAll,
                            enabled = !uiState.isLoadingRoots && !uiState.isLoadingSessions,
                        )
                    }
                    Text(
                        text = stringResource(Res.string.settings_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                if (uiState.isAdmin) {
                    PasserelleSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(Spacing.md),
                            verticalArrangement = Arrangement.spacedBy(Spacing.md),
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                                Text(
                                    text = stringResource(Res.string.settings_roots_section_title),
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = stringResource(Res.string.settings_roots_section_subtitle),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }

                            if (uiState.isLoadingRoots) {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            }

                            if (uiState.rootFolders.isEmpty() && !uiState.isLoadingRoots) {
                                Text(
                                    text = stringResource(Res.string.roots_empty),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                                    uiState.rootFolders.forEach { root ->
                                        val rootId = root.id
                                        SettingsRootRow(
                                            root = root,
                                            isUpdating = rootId != null && rootId in uiState.updatingRootIds,
                                            isDeleting = rootId != null && rootId in uiState.deletingRootIds,
                                            onToggleReadOnly = { onToggleRootReadOnly(root) },
                                            onRequestDelete = { onRequestDeleteRoot(root) },
                                        )
                                    }
                                }
                            }

                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                            )

                            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                                OutlinedTextField(
                                    value = uiState.newRootPath,
                                    onValueChange = onNewRootPathChange,
                                    label = { Text(stringResource(Res.string.roots_field_path_label)) },
                                    placeholder = { Text(stringResource(Res.string.roots_field_path_placeholder)) },
                                    singleLine = true,
                                    enabled = !uiState.isSubmittingRoot,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                OutlinedTextField(
                                    value = uiState.newRootName,
                                    onValueChange = onNewRootNameChange,
                                    label = { Text(stringResource(Res.string.roots_field_name_label)) },
                                    placeholder = { Text(stringResource(Res.string.roots_field_name_placeholder)) },
                                    singleLine = true,
                                    enabled = !uiState.isSubmittingRoot,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = stringResource(Res.string.settings_root_readonly_toggle),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Switch(
                                        checked = uiState.newRootReadOnly,
                                        onCheckedChange = onNewRootReadOnlyChange,
                                        enabled = !uiState.isSubmittingRoot,
                                        modifier = Modifier.pointerHoverIcon(
                                            if (!uiState.isSubmittingRoot) PointerIcon.Hand else PointerIcon.Default,
                                        ),
                                    )
                                }

                                if (uiState.rootsError != null) {
                                    Text(
                                        text = uiState.rootsError.resolveMessage(),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End,
                                ) {
                                    FilledTonalButton(
                                        onClick = onAddRoot,
                                        enabled = !uiState.isSubmittingRoot && uiState.newRootPath.isNotBlank(),
                                        modifier = Modifier.pointerHoverIcon(
                                            if (!uiState.isSubmittingRoot && uiState.newRootPath.isNotBlank()) {
                                                PointerIcon.Hand
                                            } else {
                                                PointerIcon.Default
                                            },
                                        ),
                                    ) {
                                        if (uiState.isSubmittingRoot) {
                                            CircularProgressIndicator(
                                                modifier = Modifier
                                                    .size(16.dp)
                                                    .padding(end = Spacing.xs),
                                                strokeWidth = 2.dp,
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Default.Add,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                        Text(
                                            text = stringResource(Res.string.roots_add_button),
                                            modifier = Modifier.padding(start = Spacing.xs),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                SettingsAccountCard(
                    currentUser = uiState.currentUser,
                    onOpenChangePassword = onOpenChangePassword,
                )

                SettingsTwoFactorCard(
                    status = uiState.twoFactorStatus,
                    isLoading = uiState.isLoadingTwoFactor,
                    isSubmitting = uiState.isSubmittingTwoFactor,
                    isSecurityKeySupported = uiState.isSecurityKeySupported,
                    deletingSecurityKeyIds = uiState.deletingSecurityKeyIds,
                    onOpenTotpSetup = onOpenTotpSetup,
                    onOpenDisableTotp = onOpenDisableTotp,
                    onOpenRegenerateRecoveryCodes = onOpenRegenerateRecoveryCodes,
                    onOpenAddSecurityKey = onOpenAddSecurityKey,
                    onDeleteSecurityKey = onDeleteSecurityKey,
                )

                SettingsSessionsCard(
                    sessions = uiState.sessions,
                    isLoading = uiState.isLoadingSessions,
                    revokingIds = uiState.revokingSessionIds,
                    isRevokingOtherSessions = uiState.isRevokingOtherSessions,
                    onRevokeSession = onRevokeSession,
                    onRevokeOtherSessions = onRevokeOtherSessions,
                )

                if (uiState.isAdmin) {
                    SettingsUsersCard(
                        currentUserId = uiState.currentUser?.id,
                        users = uiState.users,
                        invites = uiState.invites,
                        isLoading = uiState.isLoadingUsers,
                        securityPolicy = uiState.securityPolicy,
                        isUpdatingSecurityPolicy = uiState.isUpdatingSecurityPolicy,
                        onToggleGlobalRequireTwoFactor = onToggleGlobalRequireTwoFactor,
                        onOpenCreateUser = onOpenCreateUser,
                        onOpenCreateInvite = onOpenCreateInvite,
                        onEditUser = onEditUser,
                        onResetPassword = onOpenResetPassword,
                        onResetTwoFactor = onRequestResetUserTwoFactor,
                        onDeleteUser = onRequestDeleteUser,
                        onRevokeInvite = onRevokeInvite,
                    )
                }

                PasserelleSurfaceCard(modifier = Modifier.fillMaxWidth()) {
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
                                imageVector = PasserelleIcons.Logout,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.size(Spacing.xs))
                            Text(stringResource(Res.string.logout_confirm_button))
                        }
                    }
                }
            }
        }
    }

    if (uiState.isChangePasswordOpen) {
        ChangePasswordDialog(
            isSubmitting = uiState.isChangingPassword,
            onDismiss = onDismissChangePassword,
            onSubmit = onSubmitChangePassword,
        )
    }

    uiState.pendingTotpSetup?.let { setupData ->
        TotpSetupDialog(
            setupData = setupData,
            isSubmitting = uiState.isSubmittingTwoFactor,
            onCopySecret = onCopyTotpSecret,
            onDismiss = onDismissTotpSetup,
            onConfirm = onConfirmTotpSetup,
        )
    }

    if (uiState.isDisableTotpOpen) {
        PasswordConfirmDialog(
            title = stringResource(Res.string.settings_2fa_totp_disable_title),
            body = stringResource(Res.string.settings_2fa_totp_disable_body),
            confirmLabel = stringResource(Res.string.settings_2fa_totp_disable),
            isDestructive = true,
            isSubmitting = uiState.isSubmittingTwoFactor,
            onDismiss = onDismissDisableTotp,
            onConfirm = onSubmitDisableTotp,
        )
    }

    if (uiState.isRegenerateRecoveryOpen) {
        PasswordConfirmDialog(
            title = stringResource(Res.string.settings_2fa_recovery_regenerate_title),
            body = stringResource(Res.string.settings_2fa_recovery_regenerate_body),
            confirmLabel = stringResource(Res.string.settings_2fa_recovery_regenerate),
            isDestructive = false,
            isSubmitting = uiState.isSubmittingTwoFactor,
            onDismiss = onDismissRegenerateRecoveryCodes,
            onConfirm = onSubmitRegenerateRecoveryCodes,
        )
    }

    uiState.generatedRecoveryCodes?.let { codes ->
        RecoveryCodesDialog(
            codes = codes,
            onCopyAll = onCopyRecoveryCodes,
            onDismiss = onDismissGeneratedRecoveryCodes,
        )
    }

    if (uiState.isAddSecurityKeyOpen) {
        AddSecurityKeyDialog(
            isSubmitting = uiState.isSubmittingTwoFactor,
            onDismiss = onDismissAddSecurityKey,
            onSubmit = onSubmitAddSecurityKey,
        )
    }

    if (uiState.isCreateUserOpen) {
        CreateUserDialog(
            allRoots = uiState.rootFolders,
            isSubmitting = uiState.isSubmittingUserAction,
            onDismiss = onDismissCreateUser,
            onSubmit = onSubmitCreateUser,
        )
    }

    uiState.editingUser?.let { user ->
        EditUserDialog(
            user = user,
            allRoots = uiState.rootFolders,
            isSubmitting = uiState.isSubmittingUserAction,
            onDismiss = onDismissEditUser,
            onSubmit = { role, isActive, perms, requireTwoFactor ->
                onSubmitEditUser(user.id, role, isActive, perms, requireTwoFactor)
            },
        )
    }

    uiState.resetPasswordUser?.let { user ->
        ResetUserPasswordDialog(
            user = user,
            isSubmitting = uiState.isSubmittingUserAction,
            onDismiss = onDismissResetPassword,
            onSubmit = { newPassword -> onSubmitResetPassword(user.id, newPassword) },
        )
    }

    uiState.pendingResetTwoFactorUser?.let { user ->
        ResetUserTwoFactorConfirmDialog(
            user = user,
            onDismiss = onDismissResetUserTwoFactor,
            onConfirm = onConfirmResetUserTwoFactor,
        )
    }

    uiState.pendingDeleteUser?.let { user ->
        DeleteUserConfirmDialog(
            user = user,
            onDismiss = onDismissDeleteUser,
            onConfirm = onConfirmDeleteUser,
        )
    }

    if (uiState.isCreateInviteOpen) {
        CreateInviteDialog(
            allRoots = uiState.rootFolders,
            isSubmitting = uiState.isSubmittingUserAction,
            onDismiss = onDismissCreateInvite,
            onSubmit = onSubmitCreateInvite,
        )
    }

    uiState.createdInvite?.let { invite ->
        CreatedInviteDialog(
            invite = invite,
            inviteUrl = buildInviteUrl(invite.token),
            onCopy = { onCopyInviteLink(invite.token) },
            onShare = { onShareInviteLink(invite.token) },
            onDismiss = onDismissCreatedInvite,
        )
    }

    uiState.pendingDeleteRoot?.let { target ->
        AlertDialog(
            onDismissRequest = onDismissDeleteRoot,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            title = { Text(stringResource(Res.string.roots_delete_action)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    Text(
                        text = target.name,
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        text = target.path,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = onConfirmDeleteRoot,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                ) {
                    Text(stringResource(Res.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = onDismissDeleteRoot,
                    modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                ) {
                    Text(stringResource(Res.string.action_cancel))
                }
            },
        )
    }

    if (uiState.isLogoutConfirmOpen) {
        AlertDialog(
            onDismissRequest = onDismissLogout,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            title = { Text(stringResource(Res.string.logout_confirm_title)) },
            text = { Text(stringResource(Res.string.logout_confirm_message)) },
            confirmButton = {
                Button(
                    onClick = onConfirmLogout,
                    enabled = !uiState.isLoggingOut,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    modifier = Modifier.pointerHoverIcon(
                        if (!uiState.isLoggingOut) PointerIcon.Hand else PointerIcon.Default,
                    ),
                ) {
                    if (uiState.isLoggingOut) {
                        CircularProgressIndicator(
                            modifier = Modifier
                                .size(16.dp)
                                .padding(end = Spacing.xs),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onError,
                        )
                    }
                    Text(stringResource(Res.string.logout_confirm_button))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = onDismissLogout,
                    enabled = !uiState.isLoggingOut,
                    modifier = Modifier.pointerHoverIcon(
                        if (!uiState.isLoggingOut) PointerIcon.Hand else PointerIcon.Default,
                    ),
                ) {
                    Text(stringResource(Res.string.action_cancel))
                }
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingsRootRow(
    root: RootFolder,
    isUpdating: Boolean,
    isDeleting: Boolean,
    onToggleReadOnly: () -> Unit,
    onRequestDelete: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.md, vertical = Spacing.sm + Spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            PasserelleIconBadge(
                icon = PasserelleIcons.Folder,
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                Text(
                    text = root.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = root.path,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                    verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                ) {
                    if (root.isStatic) {
                        PasserelleStatusPill(
                            label = stringResource(Res.string.roots_badge_static),
                            tone = PasserelleStatusTone.NEUTRAL,
                        )
                    }
                    when {
                        root.isOsReadOnly -> {
                            PasserelleStatusPill(
                                label = stringResource(Res.string.settings_root_os_readonly_badge),
                                tone = PasserelleStatusTone.NEUTRAL,
                            )
                        }
                        root.isReadOnly -> {
                            PasserelleStatusPill(
                                label = stringResource(Res.string.settings_root_readonly_label),
                                tone = PasserelleStatusTone.NEUTRAL,
                                leadingDot = true,
                            )
                        }
                        else -> {
                            PasserelleStatusPill(
                                label = stringResource(Res.string.settings_root_readwrite_label),
                                tone = PasserelleStatusTone.ACTIVE,
                                leadingDot = true,
                            )
                        }
                    }
                }
                if (root.isStatic) {
                    Text(
                        text = stringResource(Res.string.settings_root_static_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else if (root.isOsReadOnly) {
                    Text(
                        text = stringResource(Res.string.settings_root_os_readonly_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (!root.isStatic && root.id != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                ) {
                    val switchEnabled = !root.isOsReadOnly && !isUpdating && !isDeleting
                    val readOnlyToggleLabel = stringResource(Res.string.settings_root_readonly_toggle)
                    Switch(
                        checked = root.isReadOnly,
                        onCheckedChange = { onToggleReadOnly() },
                        enabled = switchEnabled,
                        modifier = Modifier
                            .semantics { contentDescription = readOnlyToggleLabel }
                            .pointerHoverIcon(
                                if (switchEnabled) PointerIcon.Hand else PointerIcon.Default,
                            ),
                    )
                    if (isDeleting) {
                        CircularProgressIndicator(
                            modifier = Modifier
                                .padding(Spacing.sm)
                                .size(20.dp),
                            strokeWidth = 2.dp,
                        )
                    } else {
                        IconButton(
                            onClick = onRequestDelete,
                            enabled = !isUpdating,
                            modifier = Modifier.pointerHoverIcon(
                                if (!isUpdating) PointerIcon.Hand else PointerIcon.Default,
                            ),
                        ) {
                            Icon(
                                imageVector = PasserelleIcons.Delete,
                                contentDescription = stringResource(Res.string.roots_delete_action),
                                tint = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }
        }
    }
}

private suspend fun UiError.getResolvedMessage(): String = when (key) {
    ErrorMessageKey.INVALID_CREDENTIALS -> getString(Res.string.error_invalid_credentials)
    ErrorMessageKey.UNAUTHORIZED -> getString(Res.string.error_unauthorized)
    ErrorMessageKey.FORBIDDEN -> getString(Res.string.error_forbidden)
    ErrorMessageKey.FORBIDDEN_PATH -> getString(Res.string.error_forbidden_path)
    ErrorMessageKey.READ_ONLY -> getString(Res.string.error_read_only)
    ErrorMessageKey.NOT_FOUND -> getString(Res.string.error_not_found)
    ErrorMessageKey.ALREADY_EXISTS -> getString(Res.string.error_already_exists)
    ErrorMessageKey.INVALID_OPERATION -> getString(Res.string.error_invalid_operation)
    ErrorMessageKey.SLUG_ALREADY_EXISTS -> getString(Res.string.error_slug_exists)
    ErrorMessageKey.RESERVED_SLUG -> getString(Res.string.error_reserved_slug)
    ErrorMessageKey.INVALID_SLUG_FORMAT -> getString(Res.string.error_invalid_slug)
    ErrorMessageKey.ROOT_ALREADY_EXISTS -> getString(Res.string.error_root_already_exists)
    ErrorMessageKey.USER_ALREADY_EXISTS -> getString(Res.string.error_user_already_exists)
    ErrorMessageKey.SETUP_ALREADY_COMPLETED -> getString(Res.string.error_setup_already_completed)
    ErrorMessageKey.INVALID_INVITE -> getString(Res.string.error_invalid_invite)
    ErrorMessageKey.INVITE_EXPIRED -> getString(Res.string.error_invite_expired)
    ErrorMessageKey.INVITE_ALREADY_USED -> getString(Res.string.error_invite_already_used)
    ErrorMessageKey.ACCOUNT_DISABLED -> getString(Res.string.error_account_disabled)
    ErrorMessageKey.LAST_ADMIN_PROTECTED -> getString(Res.string.error_last_admin_protected)
    ErrorMessageKey.INVALID_PASSWORD -> getString(Res.string.error_invalid_password)
    ErrorMessageKey.PASSWORD_TOO_SHORT -> getString(Res.string.error_password_too_short)
    ErrorMessageKey.PASSWORD_MISMATCH -> getString(Res.string.error_password_mismatch)
    ErrorMessageKey.INVALID_USERNAME -> getString(Res.string.error_invalid_username)
    ErrorMessageKey.INVALID_TWO_FACTOR_CODE -> getString(Res.string.error_invalid_two_factor_code)
    ErrorMessageKey.TWO_FACTOR_REQUIRED -> getString(Res.string.error_two_factor_required)
    ErrorMessageKey.TWO_FACTOR_CHALLENGE_EXPIRED -> getString(Res.string.error_two_factor_challenge_expired)
    ErrorMessageKey.SECURITY_KEY_NOT_FOUND -> getString(Res.string.error_security_key_not_found)
    ErrorMessageKey.SECURITY_KEY_CANCELLED -> getString(Res.string.error_security_key_cancelled)
    ErrorMessageKey.SECURITY_KEY_UNSUPPORTED -> getString(Res.string.error_security_key_unsupported)
    ErrorMessageKey.SECURITY_KEY_FAILED -> getString(Res.string.error_security_key_failed)
    ErrorMessageKey.RATE_LIMITED -> getString(Res.string.error_rate_limited)
    ErrorMessageKey.NETWORK_ERROR -> getString(Res.string.error_network)
    ErrorMessageKey.TIMEOUT_ERROR -> getString(Res.string.error_timeout)
    ErrorMessageKey.INVALID_SERVER_URL -> getString(Res.string.error_invalid_server_url)
    ErrorMessageKey.REQUIRED_FIELDS -> getString(Res.string.error_required_fields)
    ErrorMessageKey.SERVER_ERROR -> getString(Res.string.error_server, statusCode ?: 500)
    ErrorMessageKey.GENERIC -> getString(Res.string.error_generic)
}
