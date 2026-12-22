package fr.passerelle.client.feature.settings.presentation

import fr.passerelle.client.core.designsystem.error.ErrorMessageKey
import fr.passerelle.client.core.designsystem.error.UiError
import fr.passerelle.client.core.domain.error.AppError
import fr.passerelle.client.core.domain.model.ApiTokenInfo
import fr.passerelle.client.core.domain.model.AuditEvent
import fr.passerelle.client.core.domain.model.CreatedApiToken
import fr.passerelle.client.core.domain.model.CreatedInvite
import fr.passerelle.client.core.domain.model.CurrentUser
import fr.passerelle.client.core.domain.model.RootFolder
import fr.passerelle.client.core.domain.model.SecurityPolicy
import fr.passerelle.client.core.domain.model.StorageStats
import fr.passerelle.client.core.domain.model.TotpSetupData
import fr.passerelle.client.core.domain.model.TwoFactorStatus
import fr.passerelle.client.core.domain.model.UserAccount
import fr.passerelle.client.core.domain.model.UserInvite
import fr.passerelle.client.core.domain.model.UserRole
import fr.passerelle.client.core.domain.model.UserSessionInfo
import fr.passerelle.client.core.domain.model.Webhook
import fr.passerelle.client.core.platform.ThemeMode

enum class SettingsSection {
    CONNECTION,
    APPEARANCE,
    API_TOKENS,
    FOLDERS,
    USERS,
    AUDIT,
    WEBHOOKS,
    STORAGE,
}

fun availableSettingsSections(isAdmin: Boolean): List<SettingsSection> = if (isAdmin) {
    listOf(
        SettingsSection.CONNECTION,
        SettingsSection.APPEARANCE,
        SettingsSection.API_TOKENS,
        SettingsSection.FOLDERS,
        SettingsSection.USERS,
        SettingsSection.AUDIT,
        SettingsSection.WEBHOOKS,
        SettingsSection.STORAGE,
    )
} else {
    listOf(
        SettingsSection.CONNECTION,
        SettingsSection.APPEARANCE,
        SettingsSection.API_TOKENS,
    )
}

data class SettingsUiState(
    val selectedSection: SettingsSection = SettingsSection.CONNECTION,
    val isCompactDetailOpen: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val currentUser: CurrentUser? = null,
    val sessions: List<UserSessionInfo> = emptyList(),
    val isLoadingSessions: Boolean = false,
    val revokingSessionIds: Set<String> = emptySet(),
    val isRevokingOtherSessions: Boolean = false,
    val isChangePasswordOpen: Boolean = false,
    val isChangingPassword: Boolean = false,
    val twoFactorStatus: TwoFactorStatus? = null,
    val isLoadingTwoFactor: Boolean = false,
    val isSecurityKeySupported: Boolean = false,
    val isSubmittingTwoFactor: Boolean = false,
    val pendingTotpSetup: TotpSetupData? = null,
    val isDisableTotpOpen: Boolean = false,
    val isRegenerateRecoveryOpen: Boolean = false,
    val generatedRecoveryCodes: List<String>? = null,
    val isAddSecurityKeyOpen: Boolean = false,
    val deletingSecurityKeyIds: Set<String> = emptySet(),
    val securityPolicy: SecurityPolicy? = null,
    val isUpdatingSecurityPolicy: Boolean = false,
    val apiTokens: List<ApiTokenInfo> = emptyList(),
    val isLoadingApiTokens: Boolean = false,
    val isSubmittingApiToken: Boolean = false,
    val isCreateApiTokenOpen: Boolean = false,
    val createdApiToken: CreatedApiToken? = null,
    val pendingDeleteApiToken: ApiTokenInfo? = null,
    val deletingApiTokenIds: Set<String> = emptySet(),
    val rootFolders: List<RootFolder> = emptyList(),
    val isLoadingRoots: Boolean = false,
    val isSubmittingRoot: Boolean = false,
    val updatingRootIds: Set<String> = emptySet(),
    val deletingRootIds: Set<String> = emptySet(),
    val newRootName: String = "",
    val newRootPath: String = "",
    val newRootReadOnly: Boolean = false,
    val rootsError: UiError? = null,
    val pendingDeleteRoot: RootFolder? = null,
    val users: List<UserAccount> = emptyList(),
    val invites: List<UserInvite> = emptyList(),
    val isLoadingUsers: Boolean = false,
    val isSubmittingUserAction: Boolean = false,
    val isCreateUserOpen: Boolean = false,
    val editingUser: UserAccount? = null,
    val resetPasswordUser: UserAccount? = null,
    val pendingResetTwoFactorUser: UserAccount? = null,
    val pendingDeleteUser: UserAccount? = null,
    val isCreateInviteOpen: Boolean = false,
    val createdInvite: CreatedInvite? = null,
    val auditEvents: List<AuditEvent> = emptyList(),
    val auditNextCursor: String? = null,
    val auditEventTypeFilter: String? = null,
    val isLoadingAudit: Boolean = false,
    val isLoadingMoreAudit: Boolean = false,
    val auditError: UiError? = null,
    val webhooks: List<Webhook> = emptyList(),
    val isLoadingWebhooks: Boolean = false,
    val isSubmittingWebhook: Boolean = false,
    val testingWebhookIds: Set<String> = emptySet(),
    val togglingWebhookIds: Set<String> = emptySet(),
    val deletingWebhookIds: Set<String> = emptySet(),
    val isWebhookDialogOpen: Boolean = false,
    val editingWebhook: Webhook? = null,
    val pendingDeleteWebhook: Webhook? = null,
    val storageStats: StorageStats? = null,
    val isLoadingStorage: Boolean = false,
    val isCleaningStorage: Boolean = false,
    val cleanupPurgeExpiredShares: Boolean = true,
    val cleanupPurgeOrphanUploads: Boolean = true,
    val cleanupClearThumbnailCache: Boolean = false,
    val isStorageCleanupConfirmOpen: Boolean = false,
    val storageError: UiError? = null,
    val isLogoutConfirmOpen: Boolean = false,
    val isLoggingOut: Boolean = false,
    val isPullToRefreshVisible: Boolean = false,
) {
    val isAdmin: Boolean get() = currentUser?.role == UserRole.ADMIN
    val availableSections: List<SettingsSection> get() = availableSettingsSections(isAdmin)
}

sealed interface SettingsUiEvent {
    data object RootAdded : SettingsUiEvent
    data object RootUpdated : SettingsUiEvent
    data object RootDeleted : SettingsUiEvent
    data object PasswordChanged : SettingsUiEvent
    data object SessionRevoked : SettingsUiEvent
    data object OtherSessionsRevoked : SettingsUiEvent
    data object TotpEnabled : SettingsUiEvent
    data object TotpDisabled : SettingsUiEvent
    data object TotpSecretCopied : SettingsUiEvent
    data object RecoveryCodesCopied : SettingsUiEvent
    data object SecurityKeyAdded : SettingsUiEvent
    data object SecurityKeyDeleted : SettingsUiEvent
    data object SecurityPolicyUpdated : SettingsUiEvent
    data object UserCreated : SettingsUiEvent
    data object UserUpdated : SettingsUiEvent
    data object UserDeleted : SettingsUiEvent
    data object UserPasswordReset : SettingsUiEvent
    data object UserTwoFactorReset : SettingsUiEvent
    data object InviteRevoked : SettingsUiEvent
    data object InviteCopied : SettingsUiEvent
    data object WebhookCreated : SettingsUiEvent
    data object WebhookUpdated : SettingsUiEvent
    data object WebhookDeleted : SettingsUiEvent
    data class WebhookTestSucceeded(val statusCode: Int?) : SettingsUiEvent
    data class WebhookTestFailed(val statusCode: Int?, val errorMessage: String?) : SettingsUiEvent
    data class StorageCleaned(val freedBytes: Long, val removedItems: Long) : SettingsUiEvent
    data object ApiTokenCreated : SettingsUiEvent
    data object ApiTokenRevoked : SettingsUiEvent
    data object ApiTokenSecretCopied : SettingsUiEvent
    data class Error(val error: UiError) : SettingsUiEvent
}

internal fun AppError.toSettingsUiError(): UiError = when (this) {
    AppError.Unauthorized, AppError.TokenExpired -> UiError(ErrorMessageKey.UNAUTHORIZED)
    AppError.Forbidden -> UiError(ErrorMessageKey.FORBIDDEN)
    AppError.ForbiddenPath -> UiError(ErrorMessageKey.FORBIDDEN_PATH)
    is AppError.ReadOnly -> UiError(ErrorMessageKey.READ_ONLY)
    AppError.NotFound -> UiError(ErrorMessageKey.NOT_FOUND)
    is AppError.InvalidOperation -> UiError(ErrorMessageKey.INVALID_OPERATION)
    AppError.RootAlreadyExists -> UiError(ErrorMessageKey.ROOT_ALREADY_EXISTS)
    AppError.UserAlreadyExists -> UiError(ErrorMessageKey.USER_ALREADY_EXISTS)
    AppError.LastAdminProtected -> UiError(ErrorMessageKey.LAST_ADMIN_PROTECTED)
    AppError.InvalidPassword -> UiError(ErrorMessageKey.INVALID_PASSWORD)
    AppError.InvalidTwoFactorCode -> UiError(ErrorMessageKey.INVALID_TWO_FACTOR_CODE)
    AppError.TwoFactorRequired -> UiError(ErrorMessageKey.TWO_FACTOR_REQUIRED)
    AppError.TwoFactorChallengeExpired -> UiError(ErrorMessageKey.TWO_FACTOR_CHALLENGE_EXPIRED)
    AppError.SecurityKeyNotFound -> UiError(ErrorMessageKey.SECURITY_KEY_NOT_FOUND)
    AppError.SecurityKeyCancelled -> UiError(ErrorMessageKey.SECURITY_KEY_CANCELLED)
    AppError.SecurityKeyUnsupported -> UiError(ErrorMessageKey.SECURITY_KEY_UNSUPPORTED)
    AppError.SecurityKeyFailed -> UiError(ErrorMessageKey.SECURITY_KEY_FAILED)
    AppError.RateLimited -> UiError(ErrorMessageKey.RATE_LIMITED)
    AppError.NetworkError -> UiError(ErrorMessageKey.NETWORK_ERROR)
    AppError.TimeoutError -> UiError(ErrorMessageKey.TIMEOUT_ERROR)
    is AppError.ServerError -> UiError(ErrorMessageKey.SERVER_ERROR, statusCode)
    is AppError.ValidationError -> when (field) {
        "path", "name", "scopes", "expiresInSeconds" -> UiError(ErrorMessageKey.REQUIRED_FIELDS)
        "username" -> UiError(ErrorMessageKey.INVALID_USERNAME)
        "password", "newPassword" -> UiError(ErrorMessageKey.PASSWORD_TOO_SHORT)
        "code" -> UiError(ErrorMessageKey.INVALID_TWO_FACTOR_CODE)
        else -> UiError(ErrorMessageKey.GENERIC)
    }
    else -> UiError(ErrorMessageKey.GENERIC)
}
