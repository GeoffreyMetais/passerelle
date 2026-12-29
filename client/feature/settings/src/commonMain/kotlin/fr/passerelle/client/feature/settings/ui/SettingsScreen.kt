package fr.passerelle.client.feature.settings.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import fr.passerelle.client.core.designsystem.component.PasserellePullToRefreshBox
import fr.passerelle.client.core.designsystem.component.PlatformBackHandler
import fr.passerelle.client.core.designsystem.error.ErrorMessageKey
import fr.passerelle.client.core.designsystem.error.UiError
import fr.passerelle.client.core.designsystem.resources.Res
import fr.passerelle.client.core.designsystem.resources.action_cancel
import fr.passerelle.client.core.designsystem.resources.action_delete
import fr.passerelle.client.core.designsystem.resources.error_account_disabled
import fr.passerelle.client.core.designsystem.resources.error_already_exists
import fr.passerelle.client.core.designsystem.resources.error_conflict
import fr.passerelle.client.core.designsystem.resources.error_payload_too_large
import fr.passerelle.client.core.designsystem.resources.error_forbidden
import fr.passerelle.client.core.designsystem.resources.error_forbidden_path
import fr.passerelle.client.core.designsystem.resources.error_generic
import fr.passerelle.client.core.designsystem.resources.error_invalid_credentials
import fr.passerelle.client.core.designsystem.resources.error_invalid_invite
import fr.passerelle.client.core.designsystem.resources.error_invalid_operation
import fr.passerelle.client.core.designsystem.resources.error_invalid_password
import fr.passerelle.client.core.designsystem.resources.error_invalid_server_url
import fr.passerelle.client.core.designsystem.resources.error_invalid_slug
import fr.passerelle.client.core.designsystem.resources.error_invalid_two_factor_code
import fr.passerelle.client.core.designsystem.resources.error_invalid_username
import fr.passerelle.client.core.designsystem.resources.error_invite_already_used
import fr.passerelle.client.core.designsystem.resources.error_invite_expired
import fr.passerelle.client.core.designsystem.resources.error_last_admin_protected
import fr.passerelle.client.core.designsystem.resources.error_network
import fr.passerelle.client.core.designsystem.resources.error_not_found
import fr.passerelle.client.core.designsystem.resources.error_password_mismatch
import fr.passerelle.client.core.designsystem.resources.error_password_too_short
import fr.passerelle.client.core.designsystem.resources.error_rate_limited
import fr.passerelle.client.core.designsystem.resources.error_read_only
import fr.passerelle.client.core.designsystem.resources.error_required_fields
import fr.passerelle.client.core.designsystem.resources.error_reserved_slug
import fr.passerelle.client.core.designsystem.resources.error_root_already_exists
import fr.passerelle.client.core.designsystem.resources.error_security_key_cancelled
import fr.passerelle.client.core.designsystem.resources.error_security_key_failed
import fr.passerelle.client.core.designsystem.resources.error_security_key_not_found
import fr.passerelle.client.core.designsystem.resources.error_security_key_unsupported
import fr.passerelle.client.core.designsystem.resources.error_server
import fr.passerelle.client.core.designsystem.resources.error_setup_already_completed
import fr.passerelle.client.core.designsystem.resources.error_slug_exists
import fr.passerelle.client.core.designsystem.resources.error_timeout
import fr.passerelle.client.core.designsystem.resources.error_two_factor_challenge_expired
import fr.passerelle.client.core.designsystem.resources.error_two_factor_required
import fr.passerelle.client.core.designsystem.resources.error_unauthorized
import fr.passerelle.client.core.designsystem.resources.error_user_already_exists
import fr.passerelle.client.core.designsystem.resources.logout_confirm_button
import fr.passerelle.client.core.designsystem.resources.logout_confirm_message
import fr.passerelle.client.core.designsystem.resources.logout_confirm_title
import fr.passerelle.client.core.designsystem.resources.roots_delete_action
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
import fr.passerelle.client.core.designsystem.resources.settings_api_tokens_snackbar_copied
import fr.passerelle.client.core.designsystem.resources.settings_api_tokens_snackbar_created
import fr.passerelle.client.core.designsystem.resources.settings_api_tokens_snackbar_revoked
import fr.passerelle.client.core.designsystem.resources.settings_back_to_sections
import fr.passerelle.client.core.designsystem.resources.settings_invite_copied
import fr.passerelle.client.core.designsystem.resources.settings_invite_created_title
import fr.passerelle.client.core.designsystem.resources.settings_invite_revoked
import fr.passerelle.client.core.designsystem.resources.settings_password_changed
import fr.passerelle.client.core.designsystem.resources.settings_session_revoked
import fr.passerelle.client.core.designsystem.resources.settings_sessions_others_revoked
import fr.passerelle.client.core.designsystem.resources.settings_subtitle
import fr.passerelle.client.core.designsystem.resources.settings_subtitle_user
import fr.passerelle.client.core.designsystem.resources.settings_title
import fr.passerelle.client.core.designsystem.resources.settings_user_2fa_reset_snackbar
import fr.passerelle.client.core.designsystem.resources.settings_user_created
import fr.passerelle.client.core.designsystem.resources.settings_user_deleted
import fr.passerelle.client.core.designsystem.resources.settings_user_password_reset
import fr.passerelle.client.core.designsystem.resources.settings_user_updated
import fr.passerelle.client.core.designsystem.format.formatFileSize
import fr.passerelle.client.core.designsystem.resources.settings_storage_cleanup_action
import fr.passerelle.client.core.designsystem.resources.settings_storage_cleanup_confirm_message
import fr.passerelle.client.core.designsystem.resources.settings_storage_cleanup_confirm_title
import fr.passerelle.client.core.designsystem.resources.settings_storage_cleanup_snackbar
import fr.passerelle.client.core.designsystem.resources.settings_webhooks_delete_message
import fr.passerelle.client.core.designsystem.resources.settings_webhooks_delete_title
import fr.passerelle.client.core.designsystem.resources.settings_webhooks_snackbar_created
import fr.passerelle.client.core.designsystem.resources.settings_webhooks_snackbar_deleted
import fr.passerelle.client.core.designsystem.resources.settings_webhooks_snackbar_test_failed
import fr.passerelle.client.core.designsystem.resources.settings_webhooks_snackbar_test_failed_no_code
import fr.passerelle.client.core.designsystem.resources.settings_webhooks_snackbar_test_ok
import fr.passerelle.client.core.designsystem.resources.settings_webhooks_snackbar_test_ok_no_code
import fr.passerelle.client.core.designsystem.resources.settings_webhooks_snackbar_updated
import fr.passerelle.client.core.designsystem.resources.snackbar_root_added
import fr.passerelle.client.core.designsystem.resources.snackbar_root_deleted
import fr.passerelle.client.core.designsystem.resources.snackbar_root_updated
import fr.passerelle.client.core.designsystem.theme.Spacing
import fr.passerelle.client.core.domain.model.ApiTokenInfo
import fr.passerelle.client.core.domain.model.ApiTokenScope
import fr.passerelle.client.core.domain.model.RootFolder
import fr.passerelle.client.core.domain.model.UserAccount
import fr.passerelle.client.core.domain.model.UserRole
import fr.passerelle.client.core.domain.model.UserRootPermission
import fr.passerelle.client.core.domain.model.Webhook
import fr.passerelle.client.core.domain.model.WebhookPreset
import fr.passerelle.client.core.platform.ThemeMode
import fr.passerelle.client.feature.settings.presentation.SettingsSection
import fr.passerelle.client.feature.settings.presentation.SettingsUiEvent
import fr.passerelle.client.feature.settings.presentation.SettingsUiState
import fr.passerelle.client.feature.settings.presentation.SettingsViewModel
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

@Composable
fun SettingsRoute(
    viewModel: SettingsViewModel,
    useTwoPaneLayout: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val rootAddedMsg = stringResource(Res.string.snackbar_root_added)
    val rootUpdatedMsg = stringResource(Res.string.snackbar_root_updated)
    val rootDeletedMsg = stringResource(Res.string.snackbar_root_deleted)
    val passwordChangedMsg = stringResource(Res.string.settings_password_changed)
    val sessionRevokedMsg = stringResource(Res.string.settings_session_revoked)
    val otherSessionsRevokedMsg = stringResource(Res.string.settings_sessions_others_revoked)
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
    val webhookCreatedMsg = stringResource(Res.string.settings_webhooks_snackbar_created)
    val webhookUpdatedMsg = stringResource(Res.string.settings_webhooks_snackbar_updated)
    val webhookDeletedMsg = stringResource(Res.string.settings_webhooks_snackbar_deleted)
    val apiTokenCreatedMsg = stringResource(Res.string.settings_api_tokens_snackbar_created)
    val apiTokenRevokedMsg = stringResource(Res.string.settings_api_tokens_snackbar_revoked)
    val apiTokenSecretCopiedMsg = stringResource(Res.string.settings_api_tokens_snackbar_copied)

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
                SettingsUiEvent.WebhookCreated -> webhookCreatedMsg
                SettingsUiEvent.WebhookUpdated -> webhookUpdatedMsg
                SettingsUiEvent.WebhookDeleted -> webhookDeletedMsg
                SettingsUiEvent.ApiTokenCreated -> apiTokenCreatedMsg
                SettingsUiEvent.ApiTokenRevoked -> apiTokenRevokedMsg
                SettingsUiEvent.ApiTokenSecretCopied -> apiTokenSecretCopiedMsg
                is SettingsUiEvent.WebhookTestSucceeded -> {
                    if (event.statusCode != null) {
                        getString(Res.string.settings_webhooks_snackbar_test_ok, event.statusCode)
                    } else {
                        getString(Res.string.settings_webhooks_snackbar_test_ok_no_code)
                    }
                }
                is SettingsUiEvent.WebhookTestFailed -> {
                    val errorText = event.errorMessage?.takeIf { it.isNotBlank() } ?: "Error"
                    if (event.statusCode != null) {
                        getString(Res.string.settings_webhooks_snackbar_test_failed, event.statusCode, errorText)
                    } else {
                        getString(Res.string.settings_webhooks_snackbar_test_failed_no_code, errorText)
                    }
                }
                is SettingsUiEvent.StorageCleaned -> {
                    getString(
                        Res.string.settings_storage_cleanup_snackbar,
                        event.removedItems,
                        formatFileSize(event.freedBytes),
                    )
                }
                is SettingsUiEvent.Error -> event.error.getResolvedMessage()
            }
            snackbarHostState.showSnackbar(msg)
        }
    }

    SettingsScreenContent(
        uiState = uiState,
        useTwoPaneLayout = useTwoPaneLayout,
        snackbarHostState = snackbarHostState,
        onSelectSection = viewModel::selectSection,
        onCloseCompactDetail = viewModel::closeCompactDetail,
        onThemeModeSelected = viewModel::setThemeMode,
        onRefreshAll = { viewModel.refreshAll(fromPullToRefresh = true) },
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
        onSelectAuditEventType = viewModel::selectAuditEventTypeFilter,
        onLoadMoreAudit = viewModel::loadMoreAuditEvents,
        onOpenCreateWebhook = viewModel::openCreateWebhook,
        onEditWebhook = viewModel::openEditWebhook,
        onDismissWebhookDialog = viewModel::dismissWebhookDialog,
        onSubmitWebhook = viewModel::submitWebhook,
        onToggleWebhookEnabled = viewModel::toggleWebhookEnabled,
        onTestWebhook = viewModel::testWebhook,
        onRequestDeleteWebhook = viewModel::requestDeleteWebhook,
        onDismissDeleteWebhook = viewModel::dismissDeleteWebhook,
        onConfirmDeleteWebhook = viewModel::confirmDeleteWebhook,
        onPurgeExpiredSharesChange = viewModel::setCleanupPurgeExpiredShares,
        onPurgeOrphanUploadsChange = viewModel::setCleanupPurgeOrphanUploads,
        onClearThumbnailCacheChange = viewModel::setCleanupClearThumbnailCache,
        onRequestStorageCleanup = viewModel::requestStorageCleanup,
        onDismissStorageCleanupConfirm = viewModel::dismissStorageCleanupConfirm,
        onConfirmStorageCleanup = viewModel::confirmStorageCleanup,
        onOpenCreateApiToken = viewModel::openCreateApiToken,
        onDismissCreateApiToken = viewModel::dismissCreateApiToken,
        onSubmitCreateApiToken = viewModel::submitCreateApiToken,
        onCopyApiTokenSecret = viewModel::copyApiTokenSecret,
        onDismissCreatedApiToken = viewModel::dismissCreatedApiToken,
        onRequestDeleteApiToken = viewModel::requestDeleteApiToken,
        onDismissDeleteApiToken = viewModel::dismissDeleteApiToken,
        onConfirmDeleteApiToken = viewModel::confirmDeleteApiToken,
        onRequestLogout = viewModel::requestLogout,
        onDismissLogout = viewModel::dismissLogout,
        onConfirmLogout = viewModel::confirmLogout,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreenContent(
    uiState: SettingsUiState,
    useTwoPaneLayout: Boolean,
    snackbarHostState: SnackbarHostState,
    onSelectSection: (SettingsSection) -> Unit,
    onCloseCompactDetail: () -> Unit,
    onThemeModeSelected: (ThemeMode) -> Unit = {},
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
    onSelectAuditEventType: (String?) -> Unit,
    onLoadMoreAudit: () -> Unit,
    onOpenCreateWebhook: () -> Unit,
    onEditWebhook: (Webhook) -> Unit,
    onDismissWebhookDialog: () -> Unit,
    onSubmitWebhook: (String, WebhookPreset, String, String, Boolean, List<String>, Boolean) -> Unit,
    onToggleWebhookEnabled: (Webhook) -> Unit,
    onTestWebhook: (Webhook) -> Unit,
    onRequestDeleteWebhook: (Webhook) -> Unit,
    onDismissDeleteWebhook: () -> Unit,
    onConfirmDeleteWebhook: () -> Unit,
    onPurgeExpiredSharesChange: (Boolean) -> Unit,
    onPurgeOrphanUploadsChange: (Boolean) -> Unit,
    onClearThumbnailCacheChange: (Boolean) -> Unit,
    onRequestStorageCleanup: () -> Unit,
    onDismissStorageCleanupConfirm: () -> Unit,
    onConfirmStorageCleanup: () -> Unit,
    onOpenCreateApiToken: () -> Unit,
    onDismissCreateApiToken: () -> Unit,
    onSubmitCreateApiToken: (String, List<ApiTokenScope>, Long?) -> Unit,
    onCopyApiTokenSecret: (String) -> Unit,
    onDismissCreatedApiToken: () -> Unit,
    onRequestDeleteApiToken: (ApiTokenInfo) -> Unit,
    onDismissDeleteApiToken: () -> Unit,
    onConfirmDeleteApiToken: () -> Unit,
    onRequestLogout: () -> Unit,
    onDismissLogout: () -> Unit,
    onConfirmLogout: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val hasMultipleSections = uiState.availableSections.size > 1
    val showCompactBack = hasMultipleSections && !useTwoPaneLayout && uiState.isCompactDetailOpen
    val isRefreshing = uiState.isPullToRefreshVisible
    val settingsSubtitle = stringResource(
        if (uiState.isAdmin) Res.string.settings_subtitle else Res.string.settings_subtitle_user
    )

    PlatformBackHandler(
        enabled = showCompactBack,
        onBack = onCloseCompactDetail,
    )

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.surface,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.navigationBarsPadding(),
            )
        },
    ) { innerPadding ->
        val renderSectionDetail: @Composable (SettingsSection) -> Unit = { section ->
            SettingsSectionDetailContent(
                section = section,
                uiState = uiState,
                onThemeModeSelected = onThemeModeSelected,
                onOpenChangePassword = onOpenChangePassword,
                onOpenTotpSetup = onOpenTotpSetup,
                onOpenDisableTotp = onOpenDisableTotp,
                onOpenRegenerateRecoveryCodes = onOpenRegenerateRecoveryCodes,
                onOpenAddSecurityKey = onOpenAddSecurityKey,
                onDeleteSecurityKey = onDeleteSecurityKey,
                onRevokeSession = onRevokeSession,
                onRevokeOtherSessions = onRevokeOtherSessions,
                onRequestLogout = onRequestLogout,
                onOpenCreateApiToken = onOpenCreateApiToken,
                onRequestDeleteApiToken = onRequestDeleteApiToken,
                onNewRootNameChange = onNewRootNameChange,
                onNewRootPathChange = onNewRootPathChange,
                onNewRootReadOnlyChange = onNewRootReadOnlyChange,
                onAddRoot = onAddRoot,
                onToggleRootReadOnly = onToggleRootReadOnly,
                onRequestDeleteRoot = onRequestDeleteRoot,
                onToggleGlobalRequireTwoFactor = onToggleGlobalRequireTwoFactor,
                onOpenCreateUser = onOpenCreateUser,
                onOpenCreateInvite = onOpenCreateInvite,
                onEditUser = onEditUser,
                onResetPassword = onOpenResetPassword,
                onResetTwoFactor = onRequestResetUserTwoFactor,
                onDeleteUser = onRequestDeleteUser,
                onRevokeInvite = onRevokeInvite,
                onSelectAuditEventType = onSelectAuditEventType,
                onLoadMoreAudit = onLoadMoreAudit,
                onOpenCreateWebhook = onOpenCreateWebhook,
                onEditWebhook = onEditWebhook,
                onToggleWebhookEnabled = onToggleWebhookEnabled,
                onTestWebhook = onTestWebhook,
                onRequestDeleteWebhook = onRequestDeleteWebhook,
                onPurgeExpiredSharesChange = onPurgeExpiredSharesChange,
                onPurgeOrphanUploadsChange = onPurgeOrphanUploadsChange,
                onClearThumbnailCacheChange = onClearThumbnailCacheChange,
                onRequestStorageCleanup = onRequestStorageCleanup,
            )
        }

        when {
            !hasMultipleSections -> {
                PasserellePullToRefreshBox(
                    isRefreshing = isRefreshing,
                    onRefresh = onRefreshAll,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState()),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        Column(
                            modifier = Modifier
                                .widthIn(max = 840.dp)
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .padding(horizontal = Spacing.md, vertical = Spacing.md),
                            verticalArrangement = Arrangement.spacedBy(Spacing.lg),
                        ) {
                            SettingsHeader(
                                title = stringResource(Res.string.settings_title),
                                subtitle = settingsSubtitle,
                            )
                            renderSectionDetail(SettingsSection.CONNECTION)
                        }
                    }
                }
            }

            useTwoPaneLayout -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    Column(
                        modifier = Modifier
                            .widthIn(max = 1200.dp)
                            .fillMaxSize()
                            .padding(horizontal = Spacing.lg, vertical = Spacing.md),
                        verticalArrangement = Arrangement.spacedBy(Spacing.lg),
                    ) {
                        SettingsHeader(
                            title = stringResource(Res.string.settings_title),
                            subtitle = settingsSubtitle,
                        )
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(Spacing.lg),
                        ) {
                            Column(
                                modifier = Modifier
                                    .width(300.dp)
                                    .fillMaxHeight()
                                    .verticalScroll(rememberScrollState())
                                    .navigationBarsPadding()
                                    .padding(bottom = Spacing.md),
                            ) {
                                SettingsSectionList(
                                    uiState = uiState,
                                    showSelectionHighlight = true,
                                    showTrailingChevron = false,
                                    onSelectSection = onSelectSection,
                                )
                            }

                            key(uiState.selectedSection) {
                                PasserellePullToRefreshBox(
                                    isRefreshing = isRefreshing,
                                    onRefresh = onRefreshAll,
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight(),
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .verticalScroll(rememberScrollState())
                                            .navigationBarsPadding()
                                            .padding(bottom = Spacing.lg),
                                        verticalArrangement = Arrangement.spacedBy(Spacing.lg),
                                    ) {
                                        renderSectionDetail(uiState.selectedSection)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            !uiState.isCompactDetailOpen -> {
                PasserellePullToRefreshBox(
                    isRefreshing = isRefreshing,
                    onRefresh = onRefreshAll,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState()),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        Column(
                            modifier = Modifier
                                .widthIn(max = 840.dp)
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .padding(horizontal = Spacing.md, vertical = Spacing.md),
                            verticalArrangement = Arrangement.spacedBy(Spacing.lg),
                        ) {
                            SettingsHeader(
                                title = stringResource(Res.string.settings_title),
                                subtitle = settingsSubtitle,
                            )
                            SettingsSectionList(
                                uiState = uiState,
                                showSelectionHighlight = false,
                                showTrailingChevron = true,
                                onSelectSection = onSelectSection,
                            )
                        }
                    }
                }
            }

            else -> {
                key(uiState.selectedSection) {
                    PasserellePullToRefreshBox(
                        isRefreshing = isRefreshing,
                        onRefresh = onRefreshAll,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState()),
                            contentAlignment = Alignment.TopCenter,
                        ) {
                            Column(
                                modifier = Modifier
                                    .widthIn(max = 840.dp)
                                    .fillMaxWidth()
                                    .navigationBarsPadding()
                                    .padding(horizontal = Spacing.md, vertical = Spacing.md),
                                verticalArrangement = Arrangement.spacedBy(Spacing.lg),
                            ) {
                                SettingsCompactDetailHeader(
                                    title = settingsSectionTitle(uiState.selectedSection),
                                    onNavigateBack = onCloseCompactDetail,
                                )
                                renderSectionDetail(uiState.selectedSection)
                            }
                        }
                    }
                }
            }
        }
    }

    SettingsDialogs(
        uiState = uiState,
        onDismissChangePassword = onDismissChangePassword,
        onSubmitChangePassword = onSubmitChangePassword,
        onDismissTotpSetup = onDismissTotpSetup,
        onConfirmTotpSetup = onConfirmTotpSetup,
        onCopyTotpSecret = onCopyTotpSecret,
        onDismissDisableTotp = onDismissDisableTotp,
        onSubmitDisableTotp = onSubmitDisableTotp,
        onDismissRegenerateRecoveryCodes = onDismissRegenerateRecoveryCodes,
        onSubmitRegenerateRecoveryCodes = onSubmitRegenerateRecoveryCodes,
        onDismissGeneratedRecoveryCodes = onDismissGeneratedRecoveryCodes,
        onCopyRecoveryCodes = onCopyRecoveryCodes,
        onDismissAddSecurityKey = onDismissAddSecurityKey,
        onSubmitAddSecurityKey = onSubmitAddSecurityKey,
        onDismissCreateUser = onDismissCreateUser,
        onSubmitCreateUser = onSubmitCreateUser,
        onDismissEditUser = onDismissEditUser,
        onSubmitEditUser = onSubmitEditUser,
        onDismissResetPassword = onDismissResetPassword,
        onSubmitResetPassword = onSubmitResetPassword,
        onDismissResetUserTwoFactor = onDismissResetUserTwoFactor,
        onConfirmResetUserTwoFactor = onConfirmResetUserTwoFactor,
        onDismissDeleteUser = onDismissDeleteUser,
        onConfirmDeleteUser = onConfirmDeleteUser,
        onDismissCreateInvite = onDismissCreateInvite,
        onSubmitCreateInvite = onSubmitCreateInvite,
        onDismissCreatedInvite = onDismissCreatedInvite,
        buildInviteUrl = buildInviteUrl,
        onCopyInviteLink = onCopyInviteLink,
        onShareInviteLink = onShareInviteLink,
        onDismissDeleteRoot = onDismissDeleteRoot,
        onConfirmDeleteRoot = onConfirmDeleteRoot,
        onDismissWebhookDialog = onDismissWebhookDialog,
        onSubmitWebhook = onSubmitWebhook,
        onDismissDeleteWebhook = onDismissDeleteWebhook,
        onConfirmDeleteWebhook = onConfirmDeleteWebhook,
        onDismissStorageCleanupConfirm = onDismissStorageCleanupConfirm,
        onConfirmStorageCleanup = onConfirmStorageCleanup,
        onDismissCreateApiToken = onDismissCreateApiToken,
        onSubmitCreateApiToken = onSubmitCreateApiToken,
        onCopyApiTokenSecret = onCopyApiTokenSecret,
        onDismissCreatedApiToken = onDismissCreatedApiToken,
        onDismissDeleteApiToken = onDismissDeleteApiToken,
        onConfirmDeleteApiToken = onConfirmDeleteApiToken,
        onDismissLogout = onDismissLogout,
        onConfirmLogout = onConfirmLogout,
    )
}

@Composable
private fun SettingsHeader(
    title: String,
    subtitle: String,
) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SettingsCompactDetailHeader(
    title: String,
    onNavigateBack: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        IconButton(
            onClick = onNavigateBack,
            modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = stringResource(Res.string.settings_back_to_sections),
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SettingsSectionDetailContent(
    section: SettingsSection,
    uiState: SettingsUiState,
    onThemeModeSelected: (ThemeMode) -> Unit,
    onOpenChangePassword: () -> Unit,
    onOpenTotpSetup: () -> Unit,
    onOpenDisableTotp: () -> Unit,
    onOpenRegenerateRecoveryCodes: () -> Unit,
    onOpenAddSecurityKey: () -> Unit,
    onDeleteSecurityKey: (String) -> Unit,
    onRevokeSession: (String) -> Unit,
    onRevokeOtherSessions: () -> Unit,
    onRequestLogout: () -> Unit,
    onOpenCreateApiToken: () -> Unit,
    onRequestDeleteApiToken: (ApiTokenInfo) -> Unit,
    onNewRootNameChange: (String) -> Unit,
    onNewRootPathChange: (String) -> Unit,
    onNewRootReadOnlyChange: (Boolean) -> Unit,
    onAddRoot: () -> Unit,
    onToggleRootReadOnly: (RootFolder) -> Unit,
    onRequestDeleteRoot: (RootFolder) -> Unit,
    onToggleGlobalRequireTwoFactor: (Boolean) -> Unit,
    onOpenCreateUser: () -> Unit,
    onOpenCreateInvite: () -> Unit,
    onEditUser: (UserAccount) -> Unit,
    onResetPassword: (UserAccount) -> Unit,
    onResetTwoFactor: (UserAccount) -> Unit,
    onDeleteUser: (UserAccount) -> Unit,
    onRevokeInvite: (String) -> Unit,
    onSelectAuditEventType: (String?) -> Unit,
    onLoadMoreAudit: () -> Unit,
    onOpenCreateWebhook: () -> Unit,
    onEditWebhook: (Webhook) -> Unit,
    onToggleWebhookEnabled: (Webhook) -> Unit,
    onTestWebhook: (Webhook) -> Unit,
    onRequestDeleteWebhook: (Webhook) -> Unit,
    onPurgeExpiredSharesChange: (Boolean) -> Unit,
    onPurgeOrphanUploadsChange: (Boolean) -> Unit,
    onClearThumbnailCacheChange: (Boolean) -> Unit,
    onRequestStorageCleanup: () -> Unit,
) {
    when (section) {
        SettingsSection.CONNECTION -> {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.lg)) {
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
                SettingsLogoutCard(
                    onRequestLogout = onRequestLogout,
                )
            }
        }

        SettingsSection.APPEARANCE -> {
            SettingsAppearanceCard(
                themeMode = uiState.themeMode,
                onThemeModeSelected = onThemeModeSelected,
            )
        }

        SettingsSection.API_TOKENS -> {
            SettingsApiTokensCard(
                tokens = uiState.apiTokens,
                isLoading = uiState.isLoadingApiTokens,
                deletingIds = uiState.deletingApiTokenIds,
                onOpenCreate = onOpenCreateApiToken,
                onRequestDelete = onRequestDeleteApiToken,
            )
        }

        SettingsSection.FOLDERS -> {
            if (uiState.isAdmin) {
                SettingsFoldersCard(
                    rootFolders = uiState.rootFolders,
                    isLoadingRoots = uiState.isLoadingRoots,
                    updatingRootIds = uiState.updatingRootIds,
                    deletingRootIds = uiState.deletingRootIds,
                    newRootName = uiState.newRootName,
                    newRootPath = uiState.newRootPath,
                    newRootReadOnly = uiState.newRootReadOnly,
                    isSubmittingRoot = uiState.isSubmittingRoot,
                    rootsError = uiState.rootsError,
                    onNewRootNameChange = onNewRootNameChange,
                    onNewRootPathChange = onNewRootPathChange,
                    onNewRootReadOnlyChange = onNewRootReadOnlyChange,
                    onAddRoot = onAddRoot,
                    onToggleRootReadOnly = onToggleRootReadOnly,
                    onRequestDeleteRoot = onRequestDeleteRoot,
                )
            }
        }

        SettingsSection.USERS -> {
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
                    onResetPassword = onResetPassword,
                    onResetTwoFactor = onResetTwoFactor,
                    onDeleteUser = onDeleteUser,
                    onRevokeInvite = onRevokeInvite,
                )
            }
        }

        SettingsSection.AUDIT -> {
            if (uiState.isAdmin) {
                SettingsAuditCard(
                    events = uiState.auditEvents,
                    selectedEventType = uiState.auditEventTypeFilter,
                    nextCursor = uiState.auditNextCursor,
                    isLoading = uiState.isLoadingAudit,
                    isLoadingMore = uiState.isLoadingMoreAudit,
                    error = uiState.auditError,
                    onSelectEventType = onSelectAuditEventType,
                    onLoadMore = onLoadMoreAudit,
                )
            }
        }

        SettingsSection.WEBHOOKS -> {
            if (uiState.isAdmin) {
                SettingsWebhooksCard(
                    webhooks = uiState.webhooks,
                    isLoading = uiState.isLoadingWebhooks,
                    testingIds = uiState.testingWebhookIds,
                    togglingIds = uiState.togglingWebhookIds,
                    deletingIds = uiState.deletingWebhookIds,
                    onOpenCreate = onOpenCreateWebhook,
                    onEdit = onEditWebhook,
                    onToggleEnabled = onToggleWebhookEnabled,
                    onTest = onTestWebhook,
                    onRequestDelete = onRequestDeleteWebhook,
                )
            }
        }

        SettingsSection.STORAGE -> {
            if (uiState.isAdmin) {
                SettingsStorageCard(
                    stats = uiState.storageStats,
                    isLoading = uiState.isLoadingStorage,
                    isCleaning = uiState.isCleaningStorage,
                    purgeExpiredShares = uiState.cleanupPurgeExpiredShares,
                    purgeOrphanUploads = uiState.cleanupPurgeOrphanUploads,
                    clearThumbnailCache = uiState.cleanupClearThumbnailCache,
                    error = uiState.storageError,
                    onPurgeExpiredSharesChange = onPurgeExpiredSharesChange,
                    onPurgeOrphanUploadsChange = onPurgeOrphanUploadsChange,
                    onClearThumbnailCacheChange = onClearThumbnailCacheChange,
                    onRequestCleanup = onRequestStorageCleanup,
                )
            }
        }
    }
}

@Composable
private fun SettingsDialogs(
    uiState: SettingsUiState,
    onDismissChangePassword: () -> Unit,
    onSubmitChangePassword: (String, String, String) -> Unit,
    onDismissTotpSetup: () -> Unit,
    onConfirmTotpSetup: (String) -> Unit,
    onCopyTotpSecret: (String) -> Unit,
    onDismissDisableTotp: () -> Unit,
    onSubmitDisableTotp: (String) -> Unit,
    onDismissRegenerateRecoveryCodes: () -> Unit,
    onSubmitRegenerateRecoveryCodes: (String) -> Unit,
    onDismissGeneratedRecoveryCodes: () -> Unit,
    onCopyRecoveryCodes: (List<String>) -> Unit,
    onDismissAddSecurityKey: () -> Unit,
    onSubmitAddSecurityKey: (String) -> Unit,
    onDismissCreateUser: () -> Unit,
    onSubmitCreateUser: (String, String, UserRole, List<UserRootPermission>, Boolean) -> Unit,
    onDismissEditUser: () -> Unit,
    onSubmitEditUser: (String, UserRole, Boolean, List<UserRootPermission>, Boolean) -> Unit,
    onDismissResetPassword: () -> Unit,
    onSubmitResetPassword: (String, String) -> Unit,
    onDismissResetUserTwoFactor: () -> Unit,
    onConfirmResetUserTwoFactor: () -> Unit,
    onDismissDeleteUser: () -> Unit,
    onConfirmDeleteUser: () -> Unit,
    onDismissCreateInvite: () -> Unit,
    onSubmitCreateInvite: (UserRole, List<UserRootPermission>, Long) -> Unit,
    onDismissCreatedInvite: () -> Unit,
    buildInviteUrl: (String) -> String,
    onCopyInviteLink: (String) -> Unit,
    onShareInviteLink: (String) -> Unit,
    onDismissDeleteRoot: () -> Unit,
    onConfirmDeleteRoot: () -> Unit,
    onDismissWebhookDialog: () -> Unit,
    onSubmitWebhook: (String, WebhookPreset, String, String, Boolean, List<String>, Boolean) -> Unit,
    onDismissDeleteWebhook: () -> Unit,
    onConfirmDeleteWebhook: () -> Unit,
    onDismissStorageCleanupConfirm: () -> Unit,
    onConfirmStorageCleanup: () -> Unit,
    onDismissCreateApiToken: () -> Unit,
    onSubmitCreateApiToken: (String, List<ApiTokenScope>, Long?) -> Unit,
    onCopyApiTokenSecret: (String) -> Unit,
    onDismissCreatedApiToken: () -> Unit,
    onDismissDeleteApiToken: () -> Unit,
    onConfirmDeleteApiToken: () -> Unit,
    onDismissLogout: () -> Unit,
    onConfirmLogout: () -> Unit,
) {
    if (uiState.isCreateApiTokenOpen) {
        CreateApiTokenDialog(
            isSubmitting = uiState.isSubmittingApiToken,
            onDismiss = onDismissCreateApiToken,
            onSubmit = onSubmitCreateApiToken,
        )
    }

    uiState.createdApiToken?.let { created ->
        CreatedApiTokenDialog(
            createdToken = created,
            onCopySecret = onCopyApiTokenSecret,
            onDismiss = onDismissCreatedApiToken,
        )
    }

    uiState.pendingDeleteApiToken?.let { token ->
        RevokeApiTokenConfirmDialog(
            token = token,
            onDismiss = onDismissDeleteApiToken,
            onConfirm = onConfirmDeleteApiToken,
        )
    }

    if (uiState.isWebhookDialogOpen) {
        WebhookEditorDialog(
            editingWebhook = uiState.editingWebhook,
            isSubmitting = uiState.isSubmittingWebhook,
            onDismiss = onDismissWebhookDialog,
            onSubmit = onSubmitWebhook,
        )
    }

    uiState.pendingDeleteWebhook?.let { webhook ->
        AlertDialog(
            onDismissRequest = onDismissDeleteWebhook,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            title = { Text(stringResource(Res.string.settings_webhooks_delete_title)) },
            text = { Text(stringResource(Res.string.settings_webhooks_delete_message, webhook.name)) },
            confirmButton = {
                Button(
                    onClick = onConfirmDeleteWebhook,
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
                    onClick = onDismissDeleteWebhook,
                    modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                ) {
                    Text(stringResource(Res.string.action_cancel))
                }
            },
        )
    }

    if (uiState.isStorageCleanupConfirmOpen) {
        AlertDialog(
            onDismissRequest = onDismissStorageCleanupConfirm,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            title = { Text(stringResource(Res.string.settings_storage_cleanup_confirm_title)) },
            text = { Text(stringResource(Res.string.settings_storage_cleanup_confirm_message)) },
            confirmButton = {
                Button(
                    onClick = onConfirmStorageCleanup,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                ) {
                    Text(stringResource(Res.string.settings_storage_cleanup_action))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = onDismissStorageCleanupConfirm,
                    modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                ) {
                    Text(stringResource(Res.string.action_cancel))
                }
            },
        )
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

private suspend fun UiError.getResolvedMessage(): String = when (key) {
    ErrorMessageKey.INVALID_CREDENTIALS -> getString(Res.string.error_invalid_credentials)
    ErrorMessageKey.UNAUTHORIZED -> getString(Res.string.error_unauthorized)
    ErrorMessageKey.FORBIDDEN -> getString(Res.string.error_forbidden)
    ErrorMessageKey.FORBIDDEN_PATH -> getString(Res.string.error_forbidden_path)
    ErrorMessageKey.READ_ONLY -> getString(Res.string.error_read_only)
    ErrorMessageKey.NOT_FOUND -> getString(Res.string.error_not_found)
    ErrorMessageKey.ALREADY_EXISTS -> getString(Res.string.error_already_exists)
    ErrorMessageKey.CONFLICT -> getString(Res.string.error_conflict)
    ErrorMessageKey.PAYLOAD_TOO_LARGE -> getString(Res.string.error_payload_too_large)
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
