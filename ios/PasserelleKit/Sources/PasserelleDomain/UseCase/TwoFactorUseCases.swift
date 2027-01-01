import Foundation

public enum TwoFactorValidation {
    private static let maxSecurityKeyNameLength = 64

    struct ValidatedChallengeRequest: Sendable {
        let serverUrl: String
        let challengeToken: String
    }

    static func validateChallengeRequest(
        serverUrl: String,
        challengeToken: String
    ) -> Result<ValidatedChallengeRequest, AppError> {
        guard let normalizedUrl = LoginUseCase.normalizeServerUrl(serverUrl) else {
            return .failure(.validationError(field: "serverUrl", reason: "Invalid URL scheme"))
        }
        let normalizedToken = challengeToken.trimmingCharacters(in: .whitespacesAndNewlines)
        if normalizedToken.isEmpty {
            return .failure(.validationError(field: "challengeToken", reason: "Challenge token is required"))
        }
        return .success(ValidatedChallengeRequest(serverUrl: normalizedUrl, challengeToken: normalizedToken))
    }

    static func normalizeTotpCode(_ raw: String) -> String? {
        let stripped = String(raw.unicodeScalars.filter { !CharacterSet.whitespacesAndNewlines.contains($0) })
        guard stripped.count == 6 else {
            return nil
        }
        let isAsciiDigits = stripped.unicodeScalars.allSatisfy { $0.value >= 48 && $0.value <= 57 }
        return isAsciiDigits ? stripped : nil
    }

    public static func normalizeSecurityKeyName(_ raw: String) -> String? {
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        return (!trimmed.isEmpty && trimmed.count <= maxSecurityKeyNameLength) ? trimmed : nil
    }
}

public struct ObserveTwoFactorStatusUseCase: Sendable {
    private let twoFactorRepository: TwoFactorRepository

    public init(twoFactorRepository: TwoFactorRepository) {
        self.twoFactorRepository = twoFactorRepository
    }

    public var currentValue: TwoFactorStatus? {
        twoFactorRepository.currentTwoFactorStatus
    }

    public func callAsFunction() -> AsyncStream<TwoFactorStatus?> {
        twoFactorRepository.observeTwoFactorStatus()
    }
}

public struct GetTwoFactorStatusUseCase: Sendable {
    private let twoFactorRepository: TwoFactorRepository

    public init(twoFactorRepository: TwoFactorRepository) {
        self.twoFactorRepository = twoFactorRepository
    }

    public func callAsFunction() async -> Resource<TwoFactorStatus> {
        await twoFactorRepository.getTwoFactorStatus()
    }
}

public struct ObserveSecurityPolicyUseCase: Sendable {
    private let twoFactorRepository: TwoFactorRepository

    public init(twoFactorRepository: TwoFactorRepository) {
        self.twoFactorRepository = twoFactorRepository
    }

    public var currentValue: SecurityPolicy? {
        twoFactorRepository.currentSecurityPolicy
    }

    public func callAsFunction() -> AsyncStream<SecurityPolicy?> {
        twoFactorRepository.observeSecurityPolicy()
    }
}

public struct GetSecurityPolicyUseCase: Sendable {
    private let twoFactorRepository: TwoFactorRepository

    public init(twoFactorRepository: TwoFactorRepository) {
        self.twoFactorRepository = twoFactorRepository
    }

    public func callAsFunction() async -> Resource<SecurityPolicy> {
        await twoFactorRepository.getSecurityPolicy()
    }
}

public struct UpdateSecurityPolicyUseCase: Sendable {
    private let twoFactorRepository: TwoFactorRepository

    public init(twoFactorRepository: TwoFactorRepository) {
        self.twoFactorRepository = twoFactorRepository
    }

    public func callAsFunction(requireTwoFactorGlobal: Bool) async -> Resource<SecurityPolicy> {
        await twoFactorRepository.updateSecurityPolicy(requireTwoFactorGlobal: requireTwoFactorGlobal)
    }
}

public struct VerifyTwoFactorLoginUseCase: Sendable {
    private let twoFactorRepository: TwoFactorRepository

    public init(twoFactorRepository: TwoFactorRepository) {
        self.twoFactorRepository = twoFactorRepository
    }

    public func callAsFunction(
        serverUrl: String,
        challengeToken: String,
        method: TwoFactorMethod,
        code: String
    ) async -> Resource<AuthSession> {
        let request: TwoFactorValidation.ValidatedChallengeRequest
        switch TwoFactorValidation.validateChallengeRequest(serverUrl: serverUrl, challengeToken: challengeToken) {
        case .failure(let error):
            return .error(error)
        case .success(let validated):
            request = validated
        }

        let normalizedCode: String
        switch method {
        case .totp:
            guard let totp = TwoFactorValidation.normalizeTotpCode(code) else {
                return .error(.validationError(field: "code", reason: "Invalid 6-digit TOTP code"))
            }
            normalizedCode = totp
        case .recoveryCode:
            let trimmed = code.trimmingCharacters(in: .whitespacesAndNewlines)
            if trimmed.isEmpty {
                return .error(.validationError(field: "code", reason: "Recovery code is required"))
            }
            normalizedCode = trimmed
        case .webauthn:
            return .error(.validationError(field: "method", reason: "WebAuthn requires assertion flow"))
        }

        return await twoFactorRepository.verifyLoginCode(
            serverUrl: request.serverUrl,
            challengeToken: request.challengeToken,
            method: method,
            code: normalizedCode
        )
    }
}

public struct StartWebAuthnLoginUseCase: Sendable {
    private let twoFactorRepository: TwoFactorRepository

    public init(twoFactorRepository: TwoFactorRepository) {
        self.twoFactorRepository = twoFactorRepository
    }

    public func callAsFunction(
        serverUrl: String,
        challengeToken: String
    ) async -> Resource<WebAuthnAssertionChallenge> {
        switch TwoFactorValidation.validateChallengeRequest(serverUrl: serverUrl, challengeToken: challengeToken) {
        case .failure(let error):
            return .error(error)
        case .success(let request):
            return await twoFactorRepository.startLoginWebAuthn(
                serverUrl: request.serverUrl,
                challengeToken: request.challengeToken
            )
        }
    }
}

public struct FinishWebAuthnLoginUseCase: Sendable {
    private let twoFactorRepository: TwoFactorRepository

    public init(twoFactorRepository: TwoFactorRepository) {
        self.twoFactorRepository = twoFactorRepository
    }

    public func callAsFunction(
        serverUrl: String,
        challengeToken: String,
        challengeId: String,
        credentialId: String,
        clientDataJson: String,
        authenticatorData: String,
        signature: String
    ) async -> Resource<AuthSession> {
        switch TwoFactorValidation.validateChallengeRequest(serverUrl: serverUrl, challengeToken: challengeToken) {
        case .failure(let error):
            return .error(error)
        case .success(let request):
            return await twoFactorRepository.finishLoginWebAuthn(
                serverUrl: request.serverUrl,
                challengeToken: request.challengeToken,
                challengeId: challengeId,
                credentialId: credentialId,
                clientDataJson: clientDataJson,
                authenticatorData: authenticatorData,
                signature: signature
            )
        }
    }
}

public struct OnboardingSetupTotpUseCase: Sendable {
    private let twoFactorRepository: TwoFactorRepository

    public init(twoFactorRepository: TwoFactorRepository) {
        self.twoFactorRepository = twoFactorRepository
    }

    public func callAsFunction(
        serverUrl: String,
        challengeToken: String
    ) async -> Resource<TotpSetupData> {
        switch TwoFactorValidation.validateChallengeRequest(serverUrl: serverUrl, challengeToken: challengeToken) {
        case .failure(let error):
            return .error(error)
        case .success(let request):
            return await twoFactorRepository.onboardingSetupTotp(
                serverUrl: request.serverUrl,
                challengeToken: request.challengeToken
            )
        }
    }
}

public struct OnboardingConfirmTotpUseCase: Sendable {
    private let twoFactorRepository: TwoFactorRepository

    public init(twoFactorRepository: TwoFactorRepository) {
        self.twoFactorRepository = twoFactorRepository
    }

    public func callAsFunction(
        serverUrl: String,
        challengeToken: String,
        code: String
    ) async -> Resource<OnboardingTwoFactorResult> {
        let request: TwoFactorValidation.ValidatedChallengeRequest
        switch TwoFactorValidation.validateChallengeRequest(serverUrl: serverUrl, challengeToken: challengeToken) {
        case .failure(let error):
            return .error(error)
        case .success(let validated):
            request = validated
        }
        guard let normalizedCode = TwoFactorValidation.normalizeTotpCode(code) else {
            return .error(.validationError(field: "code", reason: "Invalid 6-digit TOTP code"))
        }
        return await twoFactorRepository.onboardingConfirmTotp(
            serverUrl: request.serverUrl,
            challengeToken: request.challengeToken,
            code: normalizedCode
        )
    }
}

public struct OnboardingStartWebAuthnUseCase: Sendable {
    private let twoFactorRepository: TwoFactorRepository

    public init(twoFactorRepository: TwoFactorRepository) {
        self.twoFactorRepository = twoFactorRepository
    }

    public func callAsFunction(
        serverUrl: String,
        challengeToken: String
    ) async -> Resource<WebAuthnCreationChallenge> {
        switch TwoFactorValidation.validateChallengeRequest(serverUrl: serverUrl, challengeToken: challengeToken) {
        case .failure(let error):
            return .error(error)
        case .success(let request):
            return await twoFactorRepository.onboardingStartWebAuthn(
                serverUrl: request.serverUrl,
                challengeToken: request.challengeToken
            )
        }
    }
}

public struct OnboardingFinishWebAuthnUseCase: Sendable {
    private let twoFactorRepository: TwoFactorRepository

    public init(twoFactorRepository: TwoFactorRepository) {
        self.twoFactorRepository = twoFactorRepository
    }

    public func callAsFunction(
        serverUrl: String,
        challengeToken: String,
        challengeId: String,
        name: String,
        credentialId: String,
        clientDataJson: String,
        attestationObject: String,
        transports: [String]
    ) async -> Resource<OnboardingTwoFactorResult> {
        let request: TwoFactorValidation.ValidatedChallengeRequest
        switch TwoFactorValidation.validateChallengeRequest(serverUrl: serverUrl, challengeToken: challengeToken) {
        case .failure(let error):
            return .error(error)
        case .success(let validated):
            request = validated
        }
        guard let normalizedName = TwoFactorValidation.normalizeSecurityKeyName(name) else {
            return .error(.validationError(field: "name", reason: "Invalid security key name"))
        }
        return await twoFactorRepository.onboardingFinishWebAuthn(
            serverUrl: request.serverUrl,
            challengeToken: request.challengeToken,
            challengeId: challengeId,
            name: normalizedName,
            credentialId: credentialId,
            clientDataJson: clientDataJson,
            attestationObject: attestationObject,
            transports: transports
        )
    }
}

public struct CompleteOnboardingSessionUseCase: Sendable {
    private let twoFactorRepository: TwoFactorRepository

    public init(twoFactorRepository: TwoFactorRepository) {
        self.twoFactorRepository = twoFactorRepository
    }

    public func callAsFunction(session: AuthSession) async {
        await twoFactorRepository.completeOnboardingSession(session: session)
    }
}

public struct SetupTotpUseCase: Sendable {
    private let twoFactorRepository: TwoFactorRepository

    public init(twoFactorRepository: TwoFactorRepository) {
        self.twoFactorRepository = twoFactorRepository
    }

    public func callAsFunction() async -> Resource<TotpSetupData> {
        await twoFactorRepository.setupTotp()
    }
}

public struct ConfirmTotpUseCase: Sendable {
    private let twoFactorRepository: TwoFactorRepository

    public init(twoFactorRepository: TwoFactorRepository) {
        self.twoFactorRepository = twoFactorRepository
    }

    public func callAsFunction(code: String) async -> Resource<[String]> {
        guard let normalizedCode = TwoFactorValidation.normalizeTotpCode(code) else {
            return .error(.validationError(field: "code", reason: "Invalid 6-digit TOTP code"))
        }
        return await twoFactorRepository.confirmTotp(code: normalizedCode)
    }
}

public struct DisableTotpUseCase: Sendable {
    private let twoFactorRepository: TwoFactorRepository

    public init(twoFactorRepository: TwoFactorRepository) {
        self.twoFactorRepository = twoFactorRepository
    }

    public func callAsFunction(currentPassword: String) async -> Resource<Void> {
        if currentPassword.isEmpty {
            return .error(.validationError(field: "password", reason: "Current password is required"))
        }
        return await twoFactorRepository.disableTotp(currentPassword: currentPassword)
    }
}

public struct RegenerateRecoveryCodesUseCase: Sendable {
    private let twoFactorRepository: TwoFactorRepository

    public init(twoFactorRepository: TwoFactorRepository) {
        self.twoFactorRepository = twoFactorRepository
    }

    public func callAsFunction(currentPassword: String) async -> Resource<[String]> {
        if currentPassword.isEmpty {
            return .error(.validationError(field: "password", reason: "Current password is required"))
        }
        return await twoFactorRepository.regenerateRecoveryCodes(currentPassword: currentPassword)
    }
}

public struct StartWebAuthnRegistrationUseCase: Sendable {
    private let twoFactorRepository: TwoFactorRepository

    public init(twoFactorRepository: TwoFactorRepository) {
        self.twoFactorRepository = twoFactorRepository
    }

    public func callAsFunction() async -> Resource<WebAuthnCreationChallenge> {
        await twoFactorRepository.startWebAuthnRegistration()
    }
}

public struct FinishWebAuthnRegistrationUseCase: Sendable {
    private let twoFactorRepository: TwoFactorRepository

    public init(twoFactorRepository: TwoFactorRepository) {
        self.twoFactorRepository = twoFactorRepository
    }

    public func callAsFunction(
        challengeId: String,
        name: String,
        credentialId: String,
        clientDataJson: String,
        attestationObject: String,
        transports: [String]
    ) async -> Resource<RegisterSecurityKeyResult> {
        guard let normalizedName = TwoFactorValidation.normalizeSecurityKeyName(name) else {
            return .error(.validationError(field: "name", reason: "Invalid security key name"))
        }
        return await twoFactorRepository.finishWebAuthnRegistration(
            challengeId: challengeId,
            name: normalizedName,
            credentialId: credentialId,
            clientDataJson: clientDataJson,
            attestationObject: attestationObject,
            transports: transports
        )
    }
}

public struct DeleteSecurityKeyUseCase: Sendable {
    private let twoFactorRepository: TwoFactorRepository

    public init(twoFactorRepository: TwoFactorRepository) {
        self.twoFactorRepository = twoFactorRepository
    }

    public func callAsFunction(id: String) async -> Resource<Void> {
        let trimmedId = id.trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmedId.isEmpty {
            return .error(.validationError(field: "id", reason: "Security key ID is required"))
        }
        return await twoFactorRepository.deleteSecurityKey(id: trimmedId)
    }
}
