import Foundation
import PasserelleDomain

/// All UI error message keys synchronized 1:1 with KMP `ErrorMessageKey` (`UiError.kt`).
public enum ErrorMessageKey: String, Equatable, Hashable, Sendable, CaseIterable {
    case invalidCredentials = "error_invalid_credentials"
    case unauthorized = "error_unauthorized"
    case forbidden = "error_forbidden"
    case forbiddenPath = "error_forbidden_path"
    case readOnly = "error_read_only"
    case notFound = "error_not_found"
    case alreadyExists = "error_already_exists"
    case conflict = "error_conflict"
    case payloadTooLarge = "error_payload_too_large"
    case invalidOperation = "error_invalid_operation"
    case slugAlreadyExists = "error_slug_exists"
    case reservedSlug = "error_reserved_slug"
    case invalidSlugFormat = "error_invalid_slug"
    case rootAlreadyExists = "error_root_already_exists"
    case userAlreadyExists = "error_user_already_exists"
    case setupAlreadyCompleted = "error_setup_already_completed"
    case invalidInvite = "error_invalid_invite"
    case inviteExpired = "error_invite_expired"
    case inviteAlreadyUsed = "error_invite_already_used"
    case accountDisabled = "error_account_disabled"
    case lastAdminProtected = "error_last_admin_protected"
    case invalidPassword = "error_invalid_password"
    case passwordTooShort = "error_password_too_short"
    case passwordMismatch = "error_password_mismatch"
    case invalidUsername = "error_invalid_username"
    case invalidTwoFactorCode = "error_invalid_two_factor_code"
    case twoFactorRequired = "error_two_factor_required"
    case twoFactorChallengeExpired = "error_two_factor_challenge_expired"
    case securityKeyNotFound = "error_security_key_not_found"
    case securityKeyCancelled = "error_security_key_cancelled"
    case securityKeyUnsupported = "error_security_key_unsupported"
    case securityKeyFailed = "error_security_key_failed"
    case rateLimited = "error_rate_limited"
    case networkError = "error_network"
    case timeoutError = "error_timeout"
    case invalidServerUrl = "error_invalid_server_url"
    case requiredFields = "error_required_fields"
    case serverError = "error_server"
    case generic = "error_generic"

    public var localizationKey: String { rawValue }
}

/// Presentation-layer representation of a domain error ready for localized rendering.
public struct UiError: Equatable, Hashable, Sendable {
    public let key: ErrorMessageKey
    public let statusCode: Int?

    public init(key: ErrorMessageKey, statusCode: Int? = nil) {
        self.key = key
        self.statusCode = statusCode
    }

    public func resolveMessage(locale: Locale = .current) -> String {
        if key == .serverError {
            return PasserelleL10n.string(
                forKey: key.localizationKey,
                locale: locale,
                arguments: [Int64(statusCode ?? 500)]
            )
        }
        return PasserelleL10n.string(forKey: key.localizationKey, locale: locale)
    }

    public func resolveMessage(locale localeCode: String) -> String {
        if key == .serverError {
            return PasserelleL10n.string(
                forKey: key.localizationKey,
                locale: localeCode,
                arguments: [Int64(statusCode ?? 500)]
            )
        }
        return PasserelleL10n.string(forKey: key.localizationKey, locale: localeCode)
    }
}

public extension AppError {
    /// General `AppError -> UiError` mapping matching KMP `mapErrorCodeToUiError` (`UiError.kt`).
    func toUiError() -> UiError {
        switch self {
        case .invalidCredentials:
            return UiError(key: .invalidCredentials)
        case .unauthorized, .tokenExpired:
            return UiError(key: .unauthorized)
        case .forbidden:
            return UiError(key: .forbidden)
        case .forbiddenPath:
            return UiError(key: .forbiddenPath)
        case .readOnly:
            return UiError(key: .readOnly)
        case .notFound:
            return UiError(key: .notFound)
        case .alreadyExists:
            return UiError(key: .alreadyExists)
        case .conflict:
            return UiError(key: .conflict)
        case .payloadTooLarge:
            return UiError(key: .payloadTooLarge)
        case .invalidOperation:
            return UiError(key: .invalidOperation)
        case .slugAlreadyExists:
            return UiError(key: .slugAlreadyExists)
        case .reservedSlug:
            return UiError(key: .reservedSlug)
        case .invalidSlugFormat:
            return UiError(key: .invalidSlugFormat)
        case .rootAlreadyExists:
            return UiError(key: .rootAlreadyExists)
        case .userAlreadyExists:
            return UiError(key: .userAlreadyExists)
        case .setupAlreadyCompleted:
            return UiError(key: .setupAlreadyCompleted)
        case .invalidInvite:
            return UiError(key: .invalidInvite)
        case .inviteExpired:
            return UiError(key: .inviteExpired)
        case .inviteAlreadyUsed:
            return UiError(key: .inviteAlreadyUsed)
        case .accountDisabled:
            return UiError(key: .accountDisabled)
        case .lastAdminProtected:
            return UiError(key: .lastAdminProtected)
        case .invalidPassword:
            return UiError(key: .invalidPassword)
        case .invalidTwoFactorCode:
            return UiError(key: .invalidTwoFactorCode)
        case .twoFactorRequired:
            return UiError(key: .twoFactorRequired)
        case .twoFactorChallengeExpired:
            return UiError(key: .twoFactorChallengeExpired)
        case .securityKeyNotFound:
            return UiError(key: .securityKeyNotFound)
        case .securityKeyCancelled:
            return UiError(key: .securityKeyCancelled)
        case .securityKeyUnsupported:
            return UiError(key: .securityKeyUnsupported)
        case .securityKeyFailed:
            return UiError(key: .securityKeyFailed)
        case .rateLimited:
            return UiError(key: .rateLimited)
        case .networkError:
            return UiError(key: .networkError)
        case .timeoutError:
            return UiError(key: .timeoutError)
        case .serverError(let statusCode, _):
            return UiError(key: .serverError, statusCode: statusCode)
        case .validationError(let field, _):
            switch field {
            case "serverUrl":
                return UiError(key: .invalidServerUrl)
            case "username":
                return UiError(key: .invalidUsername)
            case "password", "newPassword":
                return UiError(key: .passwordTooShort)
            case "confirmPassword":
                return UiError(key: .passwordMismatch)
            case "token":
                return UiError(key: .invalidInvite)
            case "path":
                return UiError(key: .requiredFields)
            default:
                return UiError(key: .generic)
            }
        case .shareExpired, .shareRevoked, .quotaExceeded, .unexpectedError:
            return UiError(key: .generic)
        }
    }

    /// Auth-scoped mapping matching KMP `AuthContract.toAuthUiError()`.
    func toAuthUiError() -> UiError {
        switch self {
        case .invalidCredentials:
            return UiError(key: .invalidCredentials)
        case .unauthorized, .tokenExpired:
            return UiError(key: .unauthorized)
        case .accountDisabled:
            return UiError(key: .accountDisabled)
        case .userAlreadyExists:
            return UiError(key: .userAlreadyExists)
        case .setupAlreadyCompleted:
            return UiError(key: .setupAlreadyCompleted)
        case .invalidInvite:
            return UiError(key: .invalidInvite)
        case .inviteExpired:
            return UiError(key: .inviteExpired)
        case .inviteAlreadyUsed:
            return UiError(key: .inviteAlreadyUsed)
        case .invalidPassword:
            return UiError(key: .invalidPassword)
        case .invalidTwoFactorCode:
            return UiError(key: .invalidTwoFactorCode)
        case .twoFactorRequired:
            return UiError(key: .twoFactorRequired)
        case .twoFactorChallengeExpired:
            return UiError(key: .twoFactorChallengeExpired)
        case .securityKeyNotFound:
            return UiError(key: .securityKeyNotFound)
        case .securityKeyCancelled:
            return UiError(key: .securityKeyCancelled)
        case .securityKeyUnsupported:
            return UiError(key: .securityKeyUnsupported)
        case .securityKeyFailed:
            return UiError(key: .securityKeyFailed)
        case .rateLimited:
            return UiError(key: .rateLimited)
        case .networkError:
            return UiError(key: .networkError)
        case .timeoutError:
            return UiError(key: .timeoutError)
        case .serverError(let statusCode, _):
            return UiError(key: .serverError, statusCode: statusCode)
        case .validationError(let field, _):
            switch field {
            case "serverUrl":
                return UiError(key: .invalidServerUrl)
            case "username":
                return UiError(key: .invalidUsername)
            case "password", "newPassword":
                return UiError(key: .passwordTooShort)
            case "confirmPassword":
                return UiError(key: .passwordMismatch)
            case "token":
                return UiError(key: .invalidInvite)
            case "code":
                return UiError(key: .invalidTwoFactorCode)
            case "name":
                return UiError(key: .requiredFields)
            default:
                return UiError(key: .requiredFields)
            }
        default:
            return UiError(key: .generic)
        }
    }

    /// Files-scoped mapping matching KMP `FilesContract.toFilesUiError()`.
    func toFilesUiError() -> UiError {
        switch self {
        case .unauthorized, .tokenExpired:
            return UiError(key: .unauthorized)
        case .forbiddenPath:
            return UiError(key: .forbiddenPath)
        case .readOnly:
            return UiError(key: .readOnly)
        case .notFound:
            return UiError(key: .notFound)
        case .alreadyExists:
            return UiError(key: .alreadyExists)
        case .conflict:
            return UiError(key: .conflict)
        case .payloadTooLarge:
            return UiError(key: .payloadTooLarge)
        case .invalidOperation:
            return UiError(key: .invalidOperation)
        case .slugAlreadyExists:
            return UiError(key: .slugAlreadyExists)
        case .reservedSlug:
            return UiError(key: .reservedSlug)
        case .invalidSlugFormat:
            return UiError(key: .invalidSlugFormat)
        case .rootAlreadyExists:
            return UiError(key: .rootAlreadyExists)
        case .rateLimited:
            return UiError(key: .rateLimited)
        case .networkError:
            return UiError(key: .networkError)
        case .timeoutError:
            return UiError(key: .timeoutError)
        case .serverError(let statusCode, _):
            return UiError(key: .serverError, statusCode: statusCode)
        case .validationError(let field, _):
            return field == "path" ? UiError(key: .requiredFields) : UiError(key: .generic)
        default:
            return UiError(key: .generic)
        }
    }

    /// Shares-scoped mapping matching KMP `SharesContract.toSharesUiError()`.
    func toSharesUiError() -> UiError {
        switch self {
        case .unauthorized, .tokenExpired:
            return UiError(key: .unauthorized)
        case .notFound:
            return UiError(key: .notFound)
        case .rateLimited:
            return UiError(key: .rateLimited)
        case .networkError:
            return UiError(key: .networkError)
        case .timeoutError:
            return UiError(key: .timeoutError)
        case .serverError(let statusCode, _):
            return UiError(key: .serverError, statusCode: statusCode)
        default:
            return UiError(key: .generic)
        }
    }

    /// Settings-scoped mapping matching KMP `SettingsContract.toSettingsUiError()`.
    func toSettingsUiError() -> UiError {
        switch self {
        case .unauthorized, .tokenExpired:
            return UiError(key: .unauthorized)
        case .forbidden:
            return UiError(key: .forbidden)
        case .forbiddenPath:
            return UiError(key: .forbiddenPath)
        case .readOnly:
            return UiError(key: .readOnly)
        case .notFound:
            return UiError(key: .notFound)
        case .invalidOperation:
            return UiError(key: .invalidOperation)
        case .rootAlreadyExists:
            return UiError(key: .rootAlreadyExists)
        case .userAlreadyExists:
            return UiError(key: .userAlreadyExists)
        case .lastAdminProtected:
            return UiError(key: .lastAdminProtected)
        case .invalidPassword:
            return UiError(key: .invalidPassword)
        case .invalidTwoFactorCode:
            return UiError(key: .invalidTwoFactorCode)
        case .twoFactorRequired:
            return UiError(key: .twoFactorRequired)
        case .twoFactorChallengeExpired:
            return UiError(key: .twoFactorChallengeExpired)
        case .securityKeyNotFound:
            return UiError(key: .securityKeyNotFound)
        case .securityKeyCancelled:
            return UiError(key: .securityKeyCancelled)
        case .securityKeyUnsupported:
            return UiError(key: .securityKeyUnsupported)
        case .securityKeyFailed:
            return UiError(key: .securityKeyFailed)
        case .rateLimited:
            return UiError(key: .rateLimited)
        case .networkError:
            return UiError(key: .networkError)
        case .timeoutError:
            return UiError(key: .timeoutError)
        case .serverError(let statusCode, _):
            return UiError(key: .serverError, statusCode: statusCode)
        case .validationError(let field, _):
            switch field {
            case "path", "name", "scopes", "expiresInSeconds":
                return UiError(key: .requiredFields)
            case "username":
                return UiError(key: .invalidUsername)
            case "password", "newPassword":
                return UiError(key: .passwordTooShort)
            case "code":
                return UiError(key: .invalidTwoFactorCode)
            default:
                return UiError(key: .generic)
            }
        default:
            return UiError(key: .generic)
        }
    }
}
