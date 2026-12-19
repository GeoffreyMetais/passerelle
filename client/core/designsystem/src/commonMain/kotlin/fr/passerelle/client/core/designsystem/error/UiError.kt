package fr.passerelle.client.core.designsystem.error

import androidx.compose.runtime.Composable
import fr.passerelle.client.core.designsystem.resources.Res
import fr.passerelle.client.core.designsystem.resources.error_account_disabled
import fr.passerelle.client.core.designsystem.resources.error_already_exists
import fr.passerelle.client.core.designsystem.resources.error_conflict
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
import fr.passerelle.client.core.designsystem.resources.error_payload_too_large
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
import org.jetbrains.compose.resources.stringResource

enum class ErrorMessageKey {
    INVALID_CREDENTIALS,
    UNAUTHORIZED,
    FORBIDDEN,
    FORBIDDEN_PATH,
    READ_ONLY,
    NOT_FOUND,
    ALREADY_EXISTS,
    CONFLICT,
    PAYLOAD_TOO_LARGE,
    INVALID_OPERATION,
    SLUG_ALREADY_EXISTS,
    RESERVED_SLUG,
    INVALID_SLUG_FORMAT,
    ROOT_ALREADY_EXISTS,
    USER_ALREADY_EXISTS,
    SETUP_ALREADY_COMPLETED,
    INVALID_INVITE,
    INVITE_EXPIRED,
    INVITE_ALREADY_USED,
    ACCOUNT_DISABLED,
    LAST_ADMIN_PROTECTED,
    INVALID_PASSWORD,
    PASSWORD_TOO_SHORT,
    PASSWORD_MISMATCH,
    INVALID_USERNAME,
    INVALID_TWO_FACTOR_CODE,
    TWO_FACTOR_REQUIRED,
    TWO_FACTOR_CHALLENGE_EXPIRED,
    SECURITY_KEY_NOT_FOUND,
    SECURITY_KEY_CANCELLED,
    SECURITY_KEY_UNSUPPORTED,
    SECURITY_KEY_FAILED,
    RATE_LIMITED,
    NETWORK_ERROR,
    TIMEOUT_ERROR,
    INVALID_SERVER_URL,
    REQUIRED_FIELDS,
    SERVER_ERROR,
    GENERIC,
}

data class UiError(
    val key: ErrorMessageKey,
    val statusCode: Int? = null,
)

fun mapErrorCodeToUiError(
    errorTypeName: String,
    field: String? = null,
    statusCode: Int? = null,
): UiError = when (errorTypeName) {
    "InvalidCredentials" -> UiError(ErrorMessageKey.INVALID_CREDENTIALS)
    "Unauthorized", "TokenExpired" -> UiError(ErrorMessageKey.UNAUTHORIZED)
    "Forbidden" -> UiError(ErrorMessageKey.FORBIDDEN)
    "ForbiddenPath" -> UiError(ErrorMessageKey.FORBIDDEN_PATH)
    "ReadOnly" -> UiError(ErrorMessageKey.READ_ONLY)
    "NotFound" -> UiError(ErrorMessageKey.NOT_FOUND)
    "AlreadyExists" -> UiError(ErrorMessageKey.ALREADY_EXISTS)
    "Conflict" -> UiError(ErrorMessageKey.CONFLICT)
    "PayloadTooLarge" -> UiError(ErrorMessageKey.PAYLOAD_TOO_LARGE)
    "InvalidOperation" -> UiError(ErrorMessageKey.INVALID_OPERATION)
    "SlugAlreadyExists" -> UiError(ErrorMessageKey.SLUG_ALREADY_EXISTS)
    "ReservedSlug" -> UiError(ErrorMessageKey.RESERVED_SLUG)
    "InvalidSlugFormat" -> UiError(ErrorMessageKey.INVALID_SLUG_FORMAT)
    "RootAlreadyExists" -> UiError(ErrorMessageKey.ROOT_ALREADY_EXISTS)
    "UserAlreadyExists" -> UiError(ErrorMessageKey.USER_ALREADY_EXISTS)
    "SetupAlreadyCompleted" -> UiError(ErrorMessageKey.SETUP_ALREADY_COMPLETED)
    "InvalidInvite" -> UiError(ErrorMessageKey.INVALID_INVITE)
    "InviteExpired" -> UiError(ErrorMessageKey.INVITE_EXPIRED)
    "InviteAlreadyUsed" -> UiError(ErrorMessageKey.INVITE_ALREADY_USED)
    "AccountDisabled" -> UiError(ErrorMessageKey.ACCOUNT_DISABLED)
    "LastAdminProtected" -> UiError(ErrorMessageKey.LAST_ADMIN_PROTECTED)
    "InvalidPassword" -> UiError(ErrorMessageKey.INVALID_PASSWORD)
    "InvalidTwoFactorCode" -> UiError(ErrorMessageKey.INVALID_TWO_FACTOR_CODE)
    "TwoFactorRequired" -> UiError(ErrorMessageKey.TWO_FACTOR_REQUIRED)
    "TwoFactorChallengeExpired" -> UiError(ErrorMessageKey.TWO_FACTOR_CHALLENGE_EXPIRED)
    "SecurityKeyNotFound" -> UiError(ErrorMessageKey.SECURITY_KEY_NOT_FOUND)
    "SecurityKeyCancelled" -> UiError(ErrorMessageKey.SECURITY_KEY_CANCELLED)
    "SecurityKeyUnsupported" -> UiError(ErrorMessageKey.SECURITY_KEY_UNSUPPORTED)
    "SecurityKeyFailed" -> UiError(ErrorMessageKey.SECURITY_KEY_FAILED)
    "RateLimited" -> UiError(ErrorMessageKey.RATE_LIMITED)
    "NetworkError" -> UiError(ErrorMessageKey.NETWORK_ERROR)
    "TimeoutError" -> UiError(ErrorMessageKey.TIMEOUT_ERROR)
    "ServerError" -> UiError(ErrorMessageKey.SERVER_ERROR, statusCode = statusCode)
    "ValidationError" -> when (field) {
        "serverUrl" -> UiError(ErrorMessageKey.INVALID_SERVER_URL)
        "username" -> UiError(ErrorMessageKey.INVALID_USERNAME)
        "password", "newPassword" -> UiError(ErrorMessageKey.PASSWORD_TOO_SHORT)
        "confirmPassword" -> UiError(ErrorMessageKey.PASSWORD_MISMATCH)
        "token" -> UiError(ErrorMessageKey.INVALID_INVITE)
        "path" -> UiError(ErrorMessageKey.REQUIRED_FIELDS)
        else -> UiError(ErrorMessageKey.GENERIC)
    }
    else -> UiError(ErrorMessageKey.GENERIC)
}

@Composable
fun UiError.resolveMessage(): String = when (key) {
    ErrorMessageKey.INVALID_CREDENTIALS -> stringResource(Res.string.error_invalid_credentials)
    ErrorMessageKey.UNAUTHORIZED -> stringResource(Res.string.error_unauthorized)
    ErrorMessageKey.FORBIDDEN -> stringResource(Res.string.error_forbidden)
    ErrorMessageKey.FORBIDDEN_PATH -> stringResource(Res.string.error_forbidden_path)
    ErrorMessageKey.READ_ONLY -> stringResource(Res.string.error_read_only)
    ErrorMessageKey.NOT_FOUND -> stringResource(Res.string.error_not_found)
    ErrorMessageKey.ALREADY_EXISTS -> stringResource(Res.string.error_already_exists)
    ErrorMessageKey.CONFLICT -> stringResource(Res.string.error_conflict)
    ErrorMessageKey.PAYLOAD_TOO_LARGE -> stringResource(Res.string.error_payload_too_large)
    ErrorMessageKey.INVALID_OPERATION -> stringResource(Res.string.error_invalid_operation)
    ErrorMessageKey.SLUG_ALREADY_EXISTS -> stringResource(Res.string.error_slug_exists)
    ErrorMessageKey.RESERVED_SLUG -> stringResource(Res.string.error_reserved_slug)
    ErrorMessageKey.INVALID_SLUG_FORMAT -> stringResource(Res.string.error_invalid_slug)
    ErrorMessageKey.ROOT_ALREADY_EXISTS -> stringResource(Res.string.error_root_already_exists)
    ErrorMessageKey.USER_ALREADY_EXISTS -> stringResource(Res.string.error_user_already_exists)
    ErrorMessageKey.SETUP_ALREADY_COMPLETED -> stringResource(Res.string.error_setup_already_completed)
    ErrorMessageKey.INVALID_INVITE -> stringResource(Res.string.error_invalid_invite)
    ErrorMessageKey.INVITE_EXPIRED -> stringResource(Res.string.error_invite_expired)
    ErrorMessageKey.INVITE_ALREADY_USED -> stringResource(Res.string.error_invite_already_used)
    ErrorMessageKey.ACCOUNT_DISABLED -> stringResource(Res.string.error_account_disabled)
    ErrorMessageKey.LAST_ADMIN_PROTECTED -> stringResource(Res.string.error_last_admin_protected)
    ErrorMessageKey.INVALID_PASSWORD -> stringResource(Res.string.error_invalid_password)
    ErrorMessageKey.PASSWORD_TOO_SHORT -> stringResource(Res.string.error_password_too_short)
    ErrorMessageKey.PASSWORD_MISMATCH -> stringResource(Res.string.error_password_mismatch)
    ErrorMessageKey.INVALID_USERNAME -> stringResource(Res.string.error_invalid_username)
    ErrorMessageKey.INVALID_TWO_FACTOR_CODE -> stringResource(Res.string.error_invalid_two_factor_code)
    ErrorMessageKey.TWO_FACTOR_REQUIRED -> stringResource(Res.string.error_two_factor_required)
    ErrorMessageKey.TWO_FACTOR_CHALLENGE_EXPIRED -> stringResource(Res.string.error_two_factor_challenge_expired)
    ErrorMessageKey.SECURITY_KEY_NOT_FOUND -> stringResource(Res.string.error_security_key_not_found)
    ErrorMessageKey.SECURITY_KEY_CANCELLED -> stringResource(Res.string.error_security_key_cancelled)
    ErrorMessageKey.SECURITY_KEY_UNSUPPORTED -> stringResource(Res.string.error_security_key_unsupported)
    ErrorMessageKey.SECURITY_KEY_FAILED -> stringResource(Res.string.error_security_key_failed)
    ErrorMessageKey.RATE_LIMITED -> stringResource(Res.string.error_rate_limited)
    ErrorMessageKey.NETWORK_ERROR -> stringResource(Res.string.error_network)
    ErrorMessageKey.TIMEOUT_ERROR -> stringResource(Res.string.error_timeout)
    ErrorMessageKey.INVALID_SERVER_URL -> stringResource(Res.string.error_invalid_server_url)
    ErrorMessageKey.REQUIRED_FIELDS -> stringResource(Res.string.error_required_fields)
    ErrorMessageKey.SERVER_ERROR -> stringResource(Res.string.error_server, statusCode ?: 500)
    ErrorMessageKey.GENERIC -> stringResource(Res.string.error_generic)
}
