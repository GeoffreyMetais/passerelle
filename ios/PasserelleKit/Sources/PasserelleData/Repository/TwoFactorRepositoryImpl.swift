import Foundation
import PasserelleDomain

public final class TwoFactorRepositoryImpl: TwoFactorRepository, @unchecked Sendable {
    private let apiClient: PasserelleAPIClient
    private let serverUrlProvider: any ServerUrlProvider
    private let sessionStore: any SessionStore
    private let twoFactorStatusBroadcaster = StateBroadcaster<TwoFactorStatus?>(nil)
    private let securityPolicyBroadcaster = StateBroadcaster<SecurityPolicy?>(nil)

    public init(
        apiClient: PasserelleAPIClient,
        serverUrlProvider: any ServerUrlProvider,
        sessionStore: any SessionStore
    ) {
        self.apiClient = apiClient
        self.serverUrlProvider = serverUrlProvider
        self.sessionStore = sessionStore
    }

    public var currentTwoFactorStatus: TwoFactorStatus? {
        twoFactorStatusBroadcaster.value
    }

    public var currentSecurityPolicy: SecurityPolicy? {
        securityPolicyBroadcaster.value
    }

    public func observeTwoFactorStatus() -> AsyncStream<TwoFactorStatus?> {
        twoFactorStatusBroadcaster.stream()
    }

    public func observeSecurityPolicy() -> AsyncStream<SecurityPolicy?> {
        securityPolicyBroadcaster.stream()
    }

    public func verifyLoginCode(
        serverUrl: String,
        challengeToken: String,
        method: TwoFactorMethod,
        code: String
    ) async -> Resource<AuthSession> {
        let normalizedUrl = Self.normalizeServerUrl(serverUrl)
        await serverUrlProvider.setServerUrl(normalizedUrl)
        let response: Resource<AuthSessionDto> = await apiClient.post(
            path: APIEndpoints.twoFactorVerify,
            body: VerifyTwoFactorRequestDto(
                challengeToken: challengeToken,
                method: method.rawValue,
                code: code
            ),
            baseUrlOverride: normalizedUrl
        )
        return response.map { $0.toDomain() }.onSuccess { session in
            persistSession(session)
        }
    }

    public func startLoginWebAuthn(
        serverUrl: String,
        challengeToken: String
    ) async -> Resource<WebAuthnAssertionChallenge> {
        let normalizedUrl = Self.normalizeServerUrl(serverUrl)
        let response: Resource<WebAuthnAuthenticateStartDto> = await apiClient.post(
            path: APIEndpoints.twoFactorWebAuthnAuthenticateStart,
            body: ChallengeTokenRequestDto(challengeToken: challengeToken),
            baseUrlOverride: normalizedUrl
        )
        return response.map { $0.toDomain() }
    }

    public func finishLoginWebAuthn(
        serverUrl: String,
        challengeToken: String,
        challengeId: String,
        credentialId: String,
        clientDataJson: String,
        authenticatorData: String,
        signature: String
    ) async -> Resource<AuthSession> {
        let normalizedUrl = Self.normalizeServerUrl(serverUrl)
        await serverUrlProvider.setServerUrl(normalizedUrl)
        let response: Resource<AuthSessionDto> = await apiClient.post(
            path: APIEndpoints.twoFactorWebAuthnAuthenticateFinish,
            body: WebAuthnAuthenticateFinishRequestDto(
                challengeToken: challengeToken,
                challengeId: challengeId,
                credentialId: credentialId,
                clientDataJson: clientDataJson,
                authenticatorData: authenticatorData,
                signature: signature
            ),
            baseUrlOverride: normalizedUrl
        )
        return response.map { $0.toDomain() }.onSuccess { session in
            persistSession(session)
        }
    }

    public func onboardingSetupTotp(
        serverUrl: String,
        challengeToken: String
    ) async -> Resource<TotpSetupData> {
        let normalizedUrl = Self.normalizeServerUrl(serverUrl)
        let response: Resource<TotpSetupDto> = await apiClient.post(
            path: APIEndpoints.twoFactorOnboardingTotpSetup,
            body: ChallengeTokenRequestDto(challengeToken: challengeToken),
            baseUrlOverride: normalizedUrl
        )
        return response.map { $0.toDomain() }
    }

    public func onboardingConfirmTotp(
        serverUrl: String,
        challengeToken: String,
        code: String
    ) async -> Resource<OnboardingTwoFactorResult> {
        let normalizedUrl = Self.normalizeServerUrl(serverUrl)
        await serverUrlProvider.setServerUrl(normalizedUrl)
        let response: Resource<OnboardingCompleteDto> = await apiClient.post(
            path: APIEndpoints.twoFactorOnboardingTotpConfirm,
            body: OnboardingTotpConfirmRequestDto(challengeToken: challengeToken, code: code),
            baseUrlOverride: normalizedUrl
        )
        return response.map { $0.toDomain() }
    }

    public func onboardingStartWebAuthn(
        serverUrl: String,
        challengeToken: String
    ) async -> Resource<WebAuthnCreationChallenge> {
        let normalizedUrl = Self.normalizeServerUrl(serverUrl)
        let response: Resource<WebAuthnRegisterStartDto> = await apiClient.post(
            path: APIEndpoints.twoFactorOnboardingWebAuthnStart,
            body: ChallengeTokenRequestDto(challengeToken: challengeToken),
            baseUrlOverride: normalizedUrl
        )
        return response.map { $0.toDomain() }
    }

    public func onboardingFinishWebAuthn(
        serverUrl: String,
        challengeToken: String,
        challengeId: String,
        name: String,
        credentialId: String,
        clientDataJson: String,
        attestationObject: String,
        transports: [String]
    ) async -> Resource<OnboardingTwoFactorResult> {
        let normalizedUrl = Self.normalizeServerUrl(serverUrl)
        await serverUrlProvider.setServerUrl(normalizedUrl)
        let response: Resource<OnboardingCompleteDto> = await apiClient.post(
            path: APIEndpoints.twoFactorOnboardingWebAuthnFinish,
            body: OnboardingWebAuthnFinishRequestDto(
                challengeToken: challengeToken,
                challengeId: challengeId,
                name: name,
                credentialId: credentialId,
                clientDataJson: clientDataJson,
                attestationObject: attestationObject,
                transports: transports
            ),
            baseUrlOverride: normalizedUrl
        )
        return response.map { $0.toDomain() }
    }

    public func completeOnboardingSession(session: AuthSession) async {
        persistSession(session)
    }

    public func getTwoFactorStatus() async -> Resource<TwoFactorStatus> {
        let response: Resource<TwoFactorStatusDto> = await apiClient.get(path: APIEndpoints.twoFactorStatus)
        return response.tryMap { try $0.toDomain() }.onSuccess { status in
            twoFactorStatusBroadcaster.set(status)
        }
    }

    public func setupTotp() async -> Resource<TotpSetupData> {
        let response: Resource<TotpSetupDto> = await apiClient.postEmptyBody(path: APIEndpoints.twoFactorTotpSetup)
        return response.map { $0.toDomain() }
    }

    public func confirmTotp(code: String) async -> Resource<[String]> {
        let response: Resource<RecoveryCodesResponseDto> = await apiClient.post(
            path: APIEndpoints.twoFactorTotpConfirm,
            body: ConfirmTotpRequestDto(code: code)
        )
        let mapped = response.map { $0.recoveryCodes }
        if case .success = mapped {
            _ = await getTwoFactorStatus()
        }
        return mapped
    }

    public func disableTotp(currentPassword: String) async -> Resource<Void> {
        let response = await apiClient.postVoid(
            path: APIEndpoints.twoFactorTotpDisable,
            body: PasswordConfirmRequestDto(currentPassword: currentPassword)
        )
        if case .success = response {
            _ = await getTwoFactorStatus()
        }
        return response
    }

    public func regenerateRecoveryCodes(currentPassword: String) async -> Resource<[String]> {
        let response: Resource<RecoveryCodesResponseDto> = await apiClient.post(
            path: APIEndpoints.twoFactorRecoveryCodesRegenerate,
            body: PasswordConfirmRequestDto(currentPassword: currentPassword)
        )
        let mapped = response.map { $0.recoveryCodes }
        if case .success = mapped {
            _ = await getTwoFactorStatus()
        }
        return mapped
    }

    public func startWebAuthnRegistration() async -> Resource<WebAuthnCreationChallenge> {
        let response: Resource<WebAuthnRegisterStartDto> = await apiClient.postEmptyBody(
            path: APIEndpoints.twoFactorWebAuthnRegisterStart
        )
        return response.map { $0.toDomain() }
    }

    public func finishWebAuthnRegistration(
        challengeId: String,
        name: String,
        credentialId: String,
        clientDataJson: String,
        attestationObject: String,
        transports: [String]
    ) async -> Resource<RegisterSecurityKeyResult> {
        let response: Resource<RegisterSecurityKeyResultDto> = await apiClient.post(
            path: APIEndpoints.twoFactorWebAuthnRegisterFinish,
            body: WebAuthnRegisterFinishRequestDto(
                challengeId: challengeId,
                name: name,
                credentialId: credentialId,
                clientDataJson: clientDataJson,
                attestationObject: attestationObject,
                transports: transports
            )
        )
        let mapped = response.tryMap { try $0.toDomain() }
        if case .success = mapped {
            _ = await getTwoFactorStatus()
        }
        return mapped
    }

    public func deleteSecurityKey(id: String) async -> Resource<Void> {
        let response = await apiClient.deleteVoid(path: APIEndpoints.twoFactorSecurityKey(id: id))
        if case .success = response {
            _ = await getTwoFactorStatus()
        }
        return response
    }

    public func getSecurityPolicy() async -> Resource<SecurityPolicy> {
        let response: Resource<SecurityPolicyDto> = await apiClient.get(path: APIEndpoints.securityPolicy)
        return response.map { $0.toDomain() }.onSuccess { policy in
            securityPolicyBroadcaster.set(policy)
        }
    }

    public func updateSecurityPolicy(requireTwoFactorGlobal: Bool) async -> Resource<SecurityPolicy> {
        let response: Resource<SecurityPolicyDto> = await apiClient.patch(
            path: APIEndpoints.securityPolicy,
            body: SecurityPolicyDto(requireTwoFactorGlobal: requireTwoFactorGlobal)
        )
        let mapped = response.map { $0.toDomain() }
        if case .success(let policy) = mapped {
            securityPolicyBroadcaster.set(policy)
            _ = await getTwoFactorStatus()
        }
        return mapped
    }

    private func persistSession(_ session: AuthSession) {
        sessionStore.save(
            StoredSession(
                accessToken: session.accessToken,
                refreshToken: session.refreshToken,
                publicBaseUrl: session.publicBaseUrl
            )
        )
    }

    private static func normalizeServerUrl(_ url: String) -> String {
        var trimmed = url.trimmingCharacters(in: .whitespacesAndNewlines)
        while trimmed.hasSuffix("/") {
            trimmed.removeLast()
        }
        return trimmed
    }
}
