package fr.passerelle.client.feature.auth.presentation

import fr.passerelle.client.core.designsystem.error.ErrorMessageKey
import fr.passerelle.client.core.designsystem.error.UiError
import fr.passerelle.client.core.domain.error.AppError
import fr.passerelle.client.core.domain.model.InvitePreview
import fr.passerelle.client.core.domain.model.OnboardingTwoFactorResult
import fr.passerelle.client.core.domain.model.TotpSetupData
import fr.passerelle.client.core.domain.model.TwoFactorMethod

enum class AuthMode {
    LOGIN,
    SETUP,
    INVITE,
    TWO_FACTOR_VERIFY,
    TWO_FACTOR_SETUP_REQUIRED,
}

internal fun AppError.toAuthUiError(): UiError = when (this) {
    AppError.InvalidCredentials -> UiError(ErrorMessageKey.INVALID_CREDENTIALS)
    AppError.Unauthorized, AppError.TokenExpired -> UiError(ErrorMessageKey.UNAUTHORIZED)
    AppError.AccountDisabled -> UiError(ErrorMessageKey.ACCOUNT_DISABLED)
    AppError.UserAlreadyExists -> UiError(ErrorMessageKey.USER_ALREADY_EXISTS)
    AppError.SetupAlreadyCompleted -> UiError(ErrorMessageKey.SETUP_ALREADY_COMPLETED)
    AppError.InvalidInvite -> UiError(ErrorMessageKey.INVALID_INVITE)
    AppError.InviteExpired -> UiError(ErrorMessageKey.INVITE_EXPIRED)
    AppError.InviteAlreadyUsed -> UiError(ErrorMessageKey.INVITE_ALREADY_USED)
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
        "serverUrl" -> UiError(ErrorMessageKey.INVALID_SERVER_URL)
        "username" -> UiError(ErrorMessageKey.INVALID_USERNAME)
        "password", "newPassword" -> UiError(ErrorMessageKey.PASSWORD_TOO_SHORT)
        "confirmPassword" -> UiError(ErrorMessageKey.PASSWORD_MISMATCH)
        "token" -> UiError(ErrorMessageKey.INVALID_INVITE)
        "code" -> UiError(ErrorMessageKey.INVALID_TWO_FACTOR_CODE)
        "name" -> UiError(ErrorMessageKey.REQUIRED_FIELDS)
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
    val isPasswordVisible: Boolean = false,
    val isLoading: Boolean = false,
    val isCheckingStatus: Boolean = false,
    val error: UiError? = null,
    val twoFactorChallengeToken: String? = null,
    val twoFactorAvailableMethods: List<TwoFactorMethod> = emptyList(),
    val useRecoveryCode: Boolean = false,
    val twoFactorCodeInput: String = "",
    val isSecurityKeySupported: Boolean = false,
    val onboardingTotpSetup: TotpSetupData? = null,
    val onboardingUseSecurityKey: Boolean = false,
    val onboardingKeyName: String = "",
    val onboardingResult: OnboardingTwoFactorResult? = null,
)

sealed interface AuthEvent {
    data object LoginSucceeded : AuthEvent
}
