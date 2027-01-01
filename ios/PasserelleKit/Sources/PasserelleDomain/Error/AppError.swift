import Foundation

/// Domain-level typed errors synchronized 1:1 with KMP `AppError`.
public enum AppError: Error, Equatable, Sendable {
    case invalidCredentials
    case unauthorized
    case tokenExpired
    case forbidden
    case forbiddenPath
    case readOnly(message: String? = nil)
    case notFound
    case alreadyExists(message: String? = nil)
    case conflict(message: String? = nil)
    case invalidOperation(message: String? = nil)
    case slugAlreadyExists
    case reservedSlug
    case invalidSlugFormat
    case rootAlreadyExists
    case userAlreadyExists
    case setupAlreadyCompleted
    case invalidInvite
    case inviteExpired
    case inviteAlreadyUsed
    case accountDisabled
    case lastAdminProtected
    case payloadTooLarge
    case shareExpired
    case shareRevoked
    case quotaExceeded
    case invalidPassword
    case invalidTwoFactorCode
    case twoFactorRequired
    case twoFactorChallengeExpired
    case securityKeyNotFound
    case securityKeyCancelled
    case securityKeyUnsupported
    case securityKeyFailed
    case rateLimited
    case networkError
    case timeoutError
    case serverError(statusCode: Int, serverMessage: String? = nil)
    case validationError(field: String, reason: String)
    case unexpectedError(details: String? = nil)

    public var message: String? {
        switch self {
        case .readOnly(let message),
             .alreadyExists(let message),
             .conflict(let message),
             .invalidOperation(let message):
            return message
        case .serverError(_, let serverMessage):
            return serverMessage
        case .unexpectedError(let details):
            return details
        default:
            return nil
        }
    }
}

/// Platform-neutral security key failure classification.
public enum SecurityKeyErrorCode: String, Equatable, Sendable, CaseIterable {
    case unsupported
    case cancelled
    case invalidState
    case failed
}

/// Error raised by WebAuthn/passkey platform operations.
public struct SecurityKeyError: Error, Equatable, Sendable {
    public let code: SecurityKeyErrorCode
    public let message: String

    public init(code: SecurityKeyErrorCode, message: String) {
        self.code = code
        self.message = message
    }

    public func toAppError() -> AppError {
        switch code {
        case .unsupported:
            return .securityKeyUnsupported
        case .cancelled:
            return .securityKeyCancelled
        case .invalidState, .failed:
            return .securityKeyFailed
        }
    }
}

public extension Error {
    func toSecurityKeyAppError() -> AppError {
        if let keyError = self as? SecurityKeyError {
            return keyError.toAppError()
        }
        return .securityKeyFailed
    }
}

/// Outcome wrapper representing either a domain value or a typed `AppError`.
public enum Resource<T: Sendable>: Sendable {
    case success(T)
    case error(AppError)

    @discardableResult
    public func onSuccess(_ action: (T) -> Void) -> Resource<T> {
        if case .success(let data) = self {
            action(data)
        }
        return self
    }

    @discardableResult
    public func onError(_ action: (AppError) -> Void) -> Resource<T> {
        if case .error(let err) = self {
            action(err)
        }
        return self
    }

    public func map<R: Sendable>(_ transform: (T) -> R) -> Resource<R> {
        switch self {
        case .success(let data):
            return .success(transform(data))
        case .error(let err):
            return .error(err)
        }
    }
}

extension Resource: Equatable where T: Equatable {}
