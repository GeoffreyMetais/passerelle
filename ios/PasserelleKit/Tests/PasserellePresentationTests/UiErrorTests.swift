import Foundation
import Testing
@testable import PasserelleDomain
@testable import PasserellePresentation

@Suite("UiError")
struct UiErrorTests {
    @Test("ErrorMessageKey contains all 39 cases with non-empty error_ localization keys")
    func allErrorMessageKeysExist() {
        #expect(ErrorMessageKey.allCases.count == 39)
        for key in ErrorMessageKey.allCases {
            #expect(key.localizationKey.hasPrefix("error_"))
        }
    }

    @Test("AppError.toUiError maps general, 2FA, security key, server, and validation errors")
    func generalToUiErrorMapping() {
        #expect(AppError.invalidCredentials.toUiError() == UiError(key: .invalidCredentials))
        #expect(AppError.unauthorized.toUiError() == UiError(key: .unauthorized))
        #expect(AppError.tokenExpired.toUiError() == UiError(key: .unauthorized))
        #expect(AppError.readOnly(message: nil).toUiError() == UiError(key: .readOnly))
        #expect(AppError.alreadyExists(message: nil).toUiError() == UiError(key: .alreadyExists))
        #expect(AppError.invalidOperation(message: nil).toUiError() == UiError(key: .invalidOperation))
        #expect(AppError.invalidTwoFactorCode.toUiError() == UiError(key: .invalidTwoFactorCode))
        #expect(AppError.twoFactorRequired.toUiError() == UiError(key: .twoFactorRequired))
        #expect(AppError.twoFactorChallengeExpired.toUiError() == UiError(key: .twoFactorChallengeExpired))
        #expect(AppError.securityKeyNotFound.toUiError() == UiError(key: .securityKeyNotFound))
        #expect(AppError.securityKeyCancelled.toUiError() == UiError(key: .securityKeyCancelled))
        #expect(AppError.securityKeyUnsupported.toUiError() == UiError(key: .securityKeyUnsupported))
        #expect(AppError.securityKeyFailed.toUiError() == UiError(key: .securityKeyFailed))
        #expect(AppError.serverError(statusCode: 503, serverMessage: nil).toUiError() == UiError(key: .serverError, statusCode: 503))

        #expect(AppError.validationError(field: "serverUrl", reason: "bad").toUiError() == UiError(key: .invalidServerUrl))
        #expect(AppError.validationError(field: "username", reason: "bad").toUiError() == UiError(key: .invalidUsername))
        #expect(AppError.validationError(field: "password", reason: "bad").toUiError() == UiError(key: .passwordTooShort))
        #expect(AppError.validationError(field: "newPassword", reason: "bad").toUiError() == UiError(key: .passwordTooShort))
        #expect(AppError.validationError(field: "confirmPassword", reason: "bad").toUiError() == UiError(key: .passwordMismatch))
        #expect(AppError.validationError(field: "token", reason: "bad").toUiError() == UiError(key: .invalidInvite))
        #expect(AppError.validationError(field: "path", reason: "bad").toUiError() == UiError(key: .requiredFields))
        #expect(AppError.validationError(field: "unknown", reason: "bad").toUiError() == UiError(key: .generic))
    }

    @Test("Feature-specific AppError mappers match KMP contracts")
    func featureSpecificMappings() {
        #expect(AppError.validationError(field: "code", reason: "bad").toAuthUiError() == UiError(key: .invalidTwoFactorCode))
        #expect(AppError.validationError(field: "other", reason: "bad").toAuthUiError() == UiError(key: .requiredFields))

        #expect(AppError.payloadTooLarge.toFilesUiError() == UiError(key: .payloadTooLarge))
        #expect(AppError.validationError(field: "path", reason: "bad").toFilesUiError() == UiError(key: .requiredFields))
        #expect(AppError.validationError(field: "other", reason: "bad").toFilesUiError() == UiError(key: .generic))

        #expect(AppError.notFound.toSharesUiError() == UiError(key: .notFound))
        #expect(AppError.forbidden.toSharesUiError() == UiError(key: .generic))

        #expect(AppError.lastAdminProtected.toSettingsUiError() == UiError(key: .lastAdminProtected))
        #expect(AppError.validationError(field: "scopes", reason: "bad").toSettingsUiError() == UiError(key: .requiredFields))
        #expect(AppError.validationError(field: "code", reason: "bad").toSettingsUiError() == UiError(key: .invalidTwoFactorCode))
    }

    @Test("UiError resolves localized message including server status code")
    func resolveMessage() {
        let serverErr = UiError(key: .serverError, statusCode: 502)
        #expect(serverErr.resolveMessage(locale: "en") == "Server error (502).")
        #expect(serverErr.resolveMessage(locale: "fr") == "Erreur serveur (502).")

        let defaultServerErr = UiError(key: .serverError)
        #expect(defaultServerErr.resolveMessage(locale: "en") == "Server error (500).")
    }
}
