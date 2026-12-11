package fr.passerelle.client.feature.auth.presentation

import fr.passerelle.client.core.designsystem.error.ErrorMessageKey
import fr.passerelle.client.core.designsystem.error.UiError
import fr.passerelle.client.core.domain.error.AppError
import fr.passerelle.client.core.domain.model.InvitePreview

enum class AuthMode {
    LOGIN,
    SETUP,
    INVITE,
}

internal fun AppError.toAuthUiError(): UiError = when (this) {
    AppError.InvalidCredentials -> UiError(ErrorMessageKey.INVALID_CREDENTIALS)
    AppError.TotpRequired -> UiError(ErrorMessageKey.TOTP_REQUIRED)
    AppError.InvalidTotpCode -> UiError(ErrorMessageKey.INVALID_TOTP_CODE)
    AppError.Unauthorized, AppError.TokenExpired -> UiError(ErrorMessageKey.UNAUTHORIZED)
    AppError.AccountDisabled -> UiError(ErrorMessageKey.ACCOUNT_DISABLED)
    AppError.UserAlreadyExists -> UiError(ErrorMessageKey.USER_ALREADY_EXISTS)
    AppError.SetupAlreadyCompleted -> UiError(ErrorMessageKey.SETUP_ALREADY_COMPLETED)
    AppError.InvalidInvite -> UiError(ErrorMessageKey.INVALID_INVITE)
    AppError.InviteExpired -> UiError(ErrorMessageKey.INVITE_EXPIRED)
    AppError.InviteAlreadyUsed -> UiError(ErrorMessageKey.INVITE_ALREADY_USED)
    AppError.RateLimited -> UiError(ErrorMessageKey.RATE_LIMITED)
    AppError.NetworkError -> UiError(ErrorMessageKey.NETWORK_ERROR)
    AppError.TimeoutError -> UiError(ErrorMessageKey.TIMEOUT_ERROR)
    is AppError.ServerError -> UiError(ErrorMessageKey.SERVER_ERROR, statusCode)
    is AppError.ValidationError -> when (field) {
        "serverUrl" -> UiError(ErrorMessageKey.INVALID_SERVER_URL)
        "username" -> UiError(ErrorMessageKey.INVALID_USERNAME)
        "password", "newPassword" -> UiError(ErrorMessageKey.PASSWORD_TOO_SHORT)
        "confirmPassword" -> UiError(ErrorMessageKey.PASSWORD_MISMATCH)
        "totpCode" -> UiError(ErrorMessageKey.INVALID_TOTP_CODE)
        "token" -> UiError(ErrorMessageKey.INVALID_INVITE)
        else -> UiError(ErrorMessageKey.REQUIRED_FIELDS)
    }
    else -> UiError(ErrorMessageKey.GENERIC)
}

data class AuthUiState(
    val mode: AuthMode = AuthMode.LOGIN,
    val serverUrl: String = "",
    val isServerUrlEditable: Boolean = true,
    val username: String = "",
    val password: String = "",
    val confirmPassword: String = "",
    val inviteTokenInput: String = "",
    val invitePreview: InvitePreview? = null,
    val totpCode: String = "",
    val useRecoveryCode: Boolean = false,
    val requiresTotp: Boolean = false,
    val isPasswordVisible: Boolean = false,
    val isLoading: Boolean = false,
    val isCheckingStatus: Boolean = false,
    val error: UiError? = null,
)

sealed interface AuthEvent {
    data object LoginSucceeded : AuthEvent
}
