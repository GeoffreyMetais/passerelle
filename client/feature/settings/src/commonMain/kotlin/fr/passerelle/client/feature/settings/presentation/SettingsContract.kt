package fr.passerelle.client.feature.settings.presentation

import fr.passerelle.client.core.designsystem.error.ErrorMessageKey
import fr.passerelle.client.core.designsystem.error.UiError
import fr.passerelle.client.core.domain.error.AppError
import fr.passerelle.client.core.domain.model.CreatedInvite
import fr.passerelle.client.core.domain.model.CurrentUser
import fr.passerelle.client.core.domain.model.RootFolder
import fr.passerelle.client.core.domain.model.UserAccount
import fr.passerelle.client.core.domain.model.UserInvite
import fr.passerelle.client.core.domain.model.UserRole
import fr.passerelle.client.core.domain.model.TotpSetup
import fr.passerelle.client.core.domain.model.TotpStatus
import fr.passerelle.client.core.domain.model.UserSessionInfo

enum class TotpAction {
    DISABLE,
    REGENERATE,
}

data class SettingsUiState(
    val currentUser: CurrentUser? = null,
    val sessions: List<UserSessionInfo> = emptyList(),
    val isLoadingSessions: Boolean = false,
    val revokingSessionIds: Set<String> = emptySet(),
    val isRevokingOtherSessions: Boolean = false,
    val isChangePasswordOpen: Boolean = false,
    val isChangingPassword: Boolean = false,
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
    val pendingDeleteUser: UserAccount? = null,
    val isCreateInviteOpen: Boolean = false,
    val createdInvite: CreatedInvite? = null,
    val isLogoutConfirmOpen: Boolean = false,
    val isLoggingOut: Boolean = false,
    val totpStatus: TotpStatus? = null,
    val isLoadingTotp: Boolean = false,
    val isTotpSetupOpen: Boolean = false,
    val totpSetup: TotpSetup? = null,
    val totpConfirmCode: String = "",
    val isTotpBusy: Boolean = false,
    val totpAction: TotpAction? = null,
    val totpActionPassword: String = "",
    val totpActionCode: String = "",
    val recoveryCodes: List<String>? = null,
) {
    val isAdmin: Boolean get() = currentUser?.role == UserRole.ADMIN
}

sealed interface SettingsUiEvent {
    data object RootAdded : SettingsUiEvent
    data object RootUpdated : SettingsUiEvent
    data object RootDeleted : SettingsUiEvent
    data object PasswordChanged : SettingsUiEvent
    data object SessionRevoked : SettingsUiEvent
    data object OtherSessionsRevoked : SettingsUiEvent
    data object UserCreated : SettingsUiEvent
    data object UserUpdated : SettingsUiEvent
    data object UserDeleted : SettingsUiEvent
    data object UserPasswordReset : SettingsUiEvent
    data object InviteRevoked : SettingsUiEvent
    data object InviteCopied : SettingsUiEvent
    data object TotpSetupCompleted : SettingsUiEvent
    data object TotpDisabled : SettingsUiEvent
    data object RecoveryCodesRegenerated : SettingsUiEvent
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
    AppError.TotpRequired -> UiError(ErrorMessageKey.TOTP_REQUIRED)
    AppError.InvalidTotpCode -> UiError(ErrorMessageKey.INVALID_TOTP_CODE)
    AppError.RateLimited -> UiError(ErrorMessageKey.RATE_LIMITED)
    AppError.NetworkError -> UiError(ErrorMessageKey.NETWORK_ERROR)
    AppError.TimeoutError -> UiError(ErrorMessageKey.TIMEOUT_ERROR)
    is AppError.ServerError -> UiError(ErrorMessageKey.SERVER_ERROR, statusCode)
    is AppError.ValidationError -> when (field) {
        "path" -> UiError(ErrorMessageKey.REQUIRED_FIELDS)
        "username" -> UiError(ErrorMessageKey.INVALID_USERNAME)
        "password", "newPassword" -> UiError(ErrorMessageKey.PASSWORD_TOO_SHORT)
        "totpCode" -> UiError(ErrorMessageKey.INVALID_TOTP_CODE)
        else -> UiError(ErrorMessageKey.GENERIC)
    }
    else -> UiError(ErrorMessageKey.GENERIC)
}
