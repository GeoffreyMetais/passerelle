package fr.passerelle.client.core.domain.error

sealed class AppError {
    open val message: String? = null

    data object InvalidCredentials : AppError()
    data object Unauthorized : AppError()
    data object TokenExpired : AppError()
    data object Forbidden : AppError()
    data object ForbiddenPath : AppError()
    data class ReadOnly(override val message: String? = null) : AppError()
    data object NotFound : AppError()
    data class AlreadyExists(override val message: String? = null) : AppError()
    data class Conflict(override val message: String? = null) : AppError()
    data class InvalidOperation(override val message: String? = null) : AppError()
    data object SlugAlreadyExists : AppError()
    data object ReservedSlug : AppError()
    data object InvalidSlugFormat : AppError()
    data object RootAlreadyExists : AppError()
    data object UserAlreadyExists : AppError()
    data object SetupAlreadyCompleted : AppError()
    data object InvalidInvite : AppError()
    data object InviteExpired : AppError()
    data object InviteAlreadyUsed : AppError()
    data object AccountDisabled : AppError()
    data object LastAdminProtected : AppError()
    data object PayloadTooLarge : AppError()
    data object ShareExpired : AppError()
    data object ShareRevoked : AppError()
    data object QuotaExceeded : AppError()
    data object InvalidPassword : AppError()
    data object InvalidTwoFactorCode : AppError()
    data object TwoFactorRequired : AppError()
    data object TwoFactorChallengeExpired : AppError()
    data object SecurityKeyNotFound : AppError()
    data object SecurityKeyCancelled : AppError()
    data object SecurityKeyUnsupported : AppError()
    data object SecurityKeyFailed : AppError()
    data object RateLimited : AppError()
    data object NetworkError : AppError()
    data object TimeoutError : AppError()
    data class ServerError(val statusCode: Int, val serverMessage: String? = null) : AppError()
    data class ValidationError(val field: String, val reason: String) : AppError()
    data class UnexpectedError(val details: String? = null) : AppError()
}

enum class SecurityKeyErrorCode {
    UNSUPPORTED,
    CANCELLED,
    INVALID_STATE,
    FAILED,
}

class SecurityKeyException(
    val code: SecurityKeyErrorCode,
    message: String,
) : Exception(message)

fun Throwable.toSecurityKeyAppError(): AppError = when ((this as? SecurityKeyException)?.code) {
    SecurityKeyErrorCode.UNSUPPORTED -> AppError.SecurityKeyUnsupported
    SecurityKeyErrorCode.CANCELLED -> AppError.SecurityKeyCancelled
    SecurityKeyErrorCode.INVALID_STATE, SecurityKeyErrorCode.FAILED, null -> AppError.SecurityKeyFailed
}

sealed class Resource<out T> {
    data class Success<out T>(val data: T) : Resource<T>()
    data class Error(val error: AppError) : Resource<Nothing>()
}

inline fun <T> Resource<T>.onSuccess(action: (T) -> Unit): Resource<T> {
    if (this is Resource.Success) action(data)
    return this
}

inline fun <T> Resource<T>.onError(action: (AppError) -> Unit): Resource<T> {
    if (this is Resource.Error) action(error)
    return this
}

inline fun <T, R> Resource<T>.map(transform: (T) -> R): Resource<R> = when (this) {
    is Resource.Success -> Resource.Success(transform(data))
    is Resource.Error -> this
}
