import Foundation
import Observation
import PasserelleDomain

/// Unidirectional Data Flow ViewModel for Authentication, Onboarding, Invites, and 2FA.
@Observable
@MainActor
public final class AuthViewModel {
    public private(set) var state: AuthUiState

    public var events: AsyncStream<AuthEvent> {
        eventBroadcaster.stream()
    }

    private let loginUseCase: LoginUseCase
    private let getAuthStatusUseCase: GetAuthStatusUseCase
    private let setupFirstAdminUseCase: SetupFirstAdminUseCase
    private let previewInviteUseCase: PreviewInviteUseCase
    private let acceptInviteUseCase: AcceptInviteUseCase
    private let verifyTwoFactorLoginUseCase: VerifyTwoFactorLoginUseCase
    private let startWebAuthnLoginUseCase: StartWebAuthnLoginUseCase
    private let finishWebAuthnLoginUseCase: FinishWebAuthnLoginUseCase
    private let onboardingSetupTotpUseCase: OnboardingSetupTotpUseCase
    private let onboardingConfirmTotpUseCase: OnboardingConfirmTotpUseCase
    private let onboardingStartWebAuthnUseCase: OnboardingStartWebAuthnUseCase
    private let onboardingFinishWebAuthnUseCase: OnboardingFinishWebAuthnUseCase
    private let completeOnboardingSessionUseCase: CompleteOnboardingSessionUseCase
    private let securityKeyProvider: any SecurityKeyProvider
    private let serverUrlProvider: any ServerUrlProvider
    private let platformActions: any PlatformActions

    private let eventBroadcaster = EventBroadcaster<AuthEvent>()
    private let taskBag = ObservationTaskBag()

    public init(
        loginUseCase: LoginUseCase,
        getAuthStatusUseCase: GetAuthStatusUseCase,
        setupFirstAdminUseCase: SetupFirstAdminUseCase,
        previewInviteUseCase: PreviewInviteUseCase,
        acceptInviteUseCase: AcceptInviteUseCase,
        verifyTwoFactorLoginUseCase: VerifyTwoFactorLoginUseCase,
        startWebAuthnLoginUseCase: StartWebAuthnLoginUseCase,
        finishWebAuthnLoginUseCase: FinishWebAuthnLoginUseCase,
        onboardingSetupTotpUseCase: OnboardingSetupTotpUseCase,
        onboardingConfirmTotpUseCase: OnboardingConfirmTotpUseCase,
        onboardingStartWebAuthnUseCase: OnboardingStartWebAuthnUseCase,
        onboardingFinishWebAuthnUseCase: OnboardingFinishWebAuthnUseCase,
        completeOnboardingSessionUseCase: CompleteOnboardingSessionUseCase,
        securityKeyProvider: any SecurityKeyProvider,
        serverUrlProvider: any ServerUrlProvider,
        platformActions: any PlatformActions
    ) {
        self.loginUseCase = loginUseCase
        self.getAuthStatusUseCase = getAuthStatusUseCase
        self.setupFirstAdminUseCase = setupFirstAdminUseCase
        self.previewInviteUseCase = previewInviteUseCase
        self.acceptInviteUseCase = acceptInviteUseCase
        self.verifyTwoFactorLoginUseCase = verifyTwoFactorLoginUseCase
        self.startWebAuthnLoginUseCase = startWebAuthnLoginUseCase
        self.finishWebAuthnLoginUseCase = finishWebAuthnLoginUseCase
        self.onboardingSetupTotpUseCase = onboardingSetupTotpUseCase
        self.onboardingConfirmTotpUseCase = onboardingConfirmTotpUseCase
        self.onboardingStartWebAuthnUseCase = onboardingStartWebAuthnUseCase
        self.onboardingFinishWebAuthnUseCase = onboardingFinishWebAuthnUseCase
        self.completeOnboardingSessionUseCase = completeOnboardingSessionUseCase
        self.securityKeyProvider = securityKeyProvider
        self.serverUrlProvider = serverUrlProvider
        self.platformActions = platformActions

        self.state = AuthUiState(
            isServerUrlEditable: serverUrlProvider.isServerUrlConfigurable,
            isSecurityKeySupported: securityKeyProvider.isSupported
        )

        let task = Task { [weak self] in
            guard let self else { return }
            await self.bootstrap()
        }
        taskBag.store(task)
    }

    deinit {
        taskBag.cancelAll()
        eventBroadcaster.finish()
    }

    public func stopObserving() {
        taskBag.cancelAll()
    }

    private func bootstrap() async {
        let savedUrl = await serverUrlProvider.getServerUrl()
        let initialInvite = platformActions.initialInviteToken
        state.serverUrl = savedUrl
        state.isServerUrlEditable = serverUrlProvider.isServerUrlConfigurable
        state.isSecurityKeySupported = securityKeyProvider.isSupported
        state.mode = initialInvite != nil ? .invite : .login
        state.inviteTokenInput = initialInvite ?? ""

        let trimmed = savedUrl.trimmingCharacters(in: .whitespacesAndNewlines)
        if !trimmed.isEmpty {
            if initialInvite != nil {
                verifyInvite()
            } else {
                checkServerStatus(urlOverride: savedUrl)
            }
        }
    }

    public func checkServerStatus(urlOverride: String? = nil) {
        let targetUrl = (urlOverride ?? state.serverUrl).trimmingCharacters(in: .whitespacesAndNewlines)
        guard !targetUrl.isEmpty else { return }
        state.isCheckingStatus = true
        let task = Task { [weak self] in
            guard let self else { return }
            let result = await self.getAuthStatusUseCase(serverUrl: targetUrl)
            guard !Task.isCancelled else { return }
            switch result {
            case .success(let status):
                let nextMode: AuthMode
                if status.needsSetup {
                    nextMode = .setup
                } else if self.state.mode == .setup {
                    nextMode = .login
                } else {
                    nextMode = self.state.mode
                }
                self.state.isCheckingStatus = false
                self.state.mode = nextMode
            case .error:
                self.state.isCheckingStatus = false
            }
        }
        taskBag.store(task)
    }

    public func onServerUrlChanged(_ value: String) {
        state.serverUrl = value
        state.error = nil
    }

    public func onUsernameChanged(_ value: String) {
        state.username = value
        state.error = nil
    }

    public func onPasswordChanged(_ value: String) {
        state.password = value
        state.error = nil
    }

    public func onConfirmPasswordChanged(_ value: String) {
        state.confirmPassword = value
        state.error = nil
    }

    public func onInviteTokenChanged(_ value: String) {
        state.inviteTokenInput = value
        state.invitePreview = nil
        state.error = nil
    }

    public func onTogglePasswordVisibility() {
        state.isPasswordVisible.toggle()
    }

    public func onTwoFactorCodeChanged(_ value: String) {
        state.twoFactorCodeInput = value
        state.error = nil
    }

    public func onToggleRecoveryCodeMode() {
        state.useRecoveryCode.toggle()
        state.twoFactorCodeInput = ""
        state.error = nil
    }

    public func onOnboardingTabChanged(useSecurityKey: Bool) {
        state.onboardingUseSecurityKey = useSecurityKey
        state.error = nil
        let current = state
        if !useSecurityKey, current.onboardingTotpSetup == nil, !current.isLoading {
            let task = Task { [weak self] in
                guard let self else { return }
                let resolvedUrl = await self.resolveServerUrl(from: current.serverUrl)
                guard let challengeToken = current.twoFactorChallengeToken else { return }
                let targetUrl = LoginUseCase.normalizeServerUrl(resolvedUrl) ?? resolvedUrl
                await self.loadOnboardingTotpSetup(serverUrl: targetUrl, challengeToken: challengeToken)
            }
            taskBag.store(task)
        }
    }

    public func onOnboardingKeyNameChanged(_ value: String) {
        state.onboardingKeyName = value
        state.error = nil
    }

    public func copyOnboardingSecret() {
        guard let secret = state.onboardingTotpSetup?.secret else { return }
        platformActions.copyToClipboard(secret)
    }

    public func copyOnboardingRecoveryCodes() {
        guard let codes = state.onboardingResult?.recoveryCodes, !codes.isEmpty else { return }
        platformActions.copyToClipboard(codes.joined(separator: "\n"))
    }

    public func switchToInviteMode() {
        state.mode = .invite
        state.password = ""
        state.confirmPassword = ""
        state.error = nil
    }

    public func switchToLoginMode() {
        state.mode = .login
        state.password = ""
        state.confirmPassword = ""
        state.invitePreview = nil
        state.error = nil
        let url = state.serverUrl.trimmingCharacters(in: .whitespacesAndNewlines)
        if !url.isEmpty {
            checkServerStatus(urlOverride: url)
        }
    }

    public func cancelTwoFactor() {
        state.mode = .login
        state.twoFactorChallengeToken = nil
        state.twoFactorAvailableMethods = []
        state.useRecoveryCode = false
        state.twoFactorCodeInput = ""
        state.onboardingTotpSetup = nil
        state.onboardingUseSecurityKey = false
        state.onboardingKeyName = ""
        state.onboardingResult = nil
        state.isLoading = false
        state.error = nil
    }

    public func verifyInvite() {
        let current = state
        guard !current.isLoading else { return }
        let task = Task { [weak self] in
            guard let self else { return }
            let resolvedUrl = await self.resolveServerUrl(from: current.serverUrl)
            let normalizedUrl = LoginUseCase.normalizeServerUrl(resolvedUrl)
            if let normalizedUrl {
                self.state.serverUrl = normalizedUrl
            }
            self.state.isLoading = true
            self.state.error = nil

            let result = await self.previewInviteUseCase(
                serverUrl: normalizedUrl ?? resolvedUrl,
                rawTokenOrUrl: current.inviteTokenInput
            )
            guard !Task.isCancelled else { return }
            switch result {
            case .success(let preview):
                self.state.isLoading = false
                self.state.invitePreview = preview
                self.state.error = nil
            case .error(let err):
                self.state.isLoading = false
                self.state.invitePreview = nil
                self.state.error = err.toAuthUiError()
            }
        }
        taskBag.store(task)
    }

    public func submit() {
        let current = state
        guard !current.isLoading else { return }

        switch current.mode {
        case .login:
            submitLogin(current)
        case .setup:
            submitSetup(current)
        case .invite:
            if current.invitePreview == nil {
                verifyInvite()
            } else {
                submitAcceptInvite(current)
            }
        case .twoFactorVerify:
            submitTwoFactorVerify(current)
        case .twoFactorSetupRequired:
            if current.onboardingResult != nil {
                finishOnboarding()
            } else if current.onboardingUseSecurityKey {
                registerOnboardingSecurityKey()
            } else {
                submitOnboardingConfirmTotp(current)
            }
        }
    }

    public func authenticateWithSecurityKey() {
        let current = state
        guard !current.isLoading, let challengeToken = current.twoFactorChallengeToken else { return }
        guard securityKeyProvider.isSupported else {
            state.error = AppError.securityKeyUnsupported.toAuthUiError()
            return
        }

        let task = Task { [weak self] in
            guard let self else { return }
            let resolvedUrl = await self.resolveServerUrl(from: current.serverUrl)
            let targetUrl = LoginUseCase.normalizeServerUrl(resolvedUrl) ?? resolvedUrl
            self.state.isLoading = true
            self.state.error = nil

            let startResult = await self.startWebAuthnLoginUseCase(
                serverUrl: targetUrl,
                challengeToken: challengeToken
            )
            let started: WebAuthnAssertionChallenge
            switch startResult {
            case .success(let challenge):
                started = challenge
            case .error(let err):
                self.state.isLoading = false
                self.state.error = err.toAuthUiError()
                return
            }

            let assertionResult = await self.securityKeyProvider.getAssertion(challenge: started)
            let assertion: WebAuthnAssertionResult
            switch assertionResult {
            case .success(let value):
                assertion = value
            case .failure(let keyError):
                self.state.isLoading = false
                self.state.error = keyError.toAppError().toAuthUiError()
                return
            }

            let finishResult = await self.finishWebAuthnLoginUseCase(
                serverUrl: targetUrl,
                challengeToken: challengeToken,
                challengeId: started.challengeId,
                credentialId: assertion.credentialId,
                clientDataJson: assertion.clientDataJson,
                authenticatorData: assertion.authenticatorData,
                signature: assertion.signature
            )
            switch finishResult {
            case .success:
                self.state.isLoading = false
                self.state.error = nil
                self.eventBroadcaster.emit(.loginSucceeded)
            case .error(let err):
                self.state.isLoading = false
                self.state.error = err.toAuthUiError()
            }
        }
        taskBag.store(task)
    }

    public func registerOnboardingSecurityKey() {
        let current = state
        guard !current.isLoading, let challengeToken = current.twoFactorChallengeToken else { return }
        guard securityKeyProvider.isSupported else {
            state.error = AppError.securityKeyUnsupported.toAuthUiError()
            return
        }
        guard let normalizedName = TwoFactorValidation.normalizeSecurityKeyName(current.onboardingKeyName) else {
            state.error = UiError(key: .requiredFields)
            return
        }

        let task = Task { [weak self] in
            guard let self else { return }
            let resolvedUrl = await self.resolveServerUrl(from: current.serverUrl)
            let targetUrl = LoginUseCase.normalizeServerUrl(resolvedUrl) ?? resolvedUrl
            self.state.isLoading = true
            self.state.error = nil

            let startResult = await self.onboardingStartWebAuthnUseCase(
                serverUrl: targetUrl,
                challengeToken: challengeToken
            )
            let started: WebAuthnCreationChallenge
            switch startResult {
            case .success(let challenge):
                started = challenge
            case .error(let err):
                self.state.isLoading = false
                self.state.error = err.toAuthUiError()
                return
            }

            let createResult = await self.securityKeyProvider.createCredential(challenge: started)
            let registration: WebAuthnRegistrationResult
            switch createResult {
            case .success(let value):
                registration = value
            case .failure(let keyError):
                self.state.isLoading = false
                self.state.error = keyError.toAppError().toAuthUiError()
                return
            }

            let finishResult = await self.onboardingFinishWebAuthnUseCase(
                serverUrl: targetUrl,
                challengeToken: challengeToken,
                challengeId: started.challengeId,
                name: normalizedName,
                credentialId: registration.credentialId,
                clientDataJson: registration.clientDataJson,
                attestationObject: registration.attestationObject,
                transports: registration.transports
            )
            switch finishResult {
            case .success(let result):
                self.state.isLoading = false
                self.state.onboardingResult = result
                self.state.error = nil
            case .error(let err):
                self.state.isLoading = false
                self.state.error = err.toAuthUiError()
            }
        }
        taskBag.store(task)
    }

    public func finishOnboarding() {
        let current = state
        guard let result = current.onboardingResult, !current.isLoading else { return }
        let task = Task { [weak self] in
            guard let self else { return }
            await self.completeOnboardingSessionUseCase(session: result.session)
            self.eventBroadcaster.emit(.loginSucceeded)
        }
        taskBag.store(task)
    }

    private func resolveServerUrl(from currentUrl: String) async -> String {
        if currentUrl.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            return await serverUrlProvider.getServerUrl()
        }
        return currentUrl
    }

    private func submitLogin(_ current: AuthUiState) {
        let task = Task { [weak self] in
            guard let self else { return }
            let resolvedUrl = await self.resolveServerUrl(from: current.serverUrl)
            let normalizedUrl = LoginUseCase.normalizeServerUrl(resolvedUrl)
            let targetUrl = normalizedUrl ?? resolvedUrl
            if let normalizedUrl {
                self.state.serverUrl = normalizedUrl
            }
            self.state.isLoading = true
            self.state.error = nil

            let result = await self.loginUseCase(
                serverUrl: targetUrl,
                username: current.username,
                password: current.password,
                deviceName: self.platformActions.deviceName
            )
            guard !Task.isCancelled else { return }
            switch result {
            case .success(let loginResult):
                await self.handleLoginResult(loginResult, serverUrl: targetUrl)
            case .error(let err):
                self.state.isLoading = false
                self.state.error = err.toAuthUiError()
            }
        }
        taskBag.store(task)
    }

    private func submitSetup(_ current: AuthUiState) {
        if current.password != current.confirmPassword {
            state.error = UiError(key: .passwordMismatch)
            return
        }
        let task = Task { [weak self] in
            guard let self else { return }
            let resolvedUrl = await self.resolveServerUrl(from: current.serverUrl)
            let normalizedUrl = LoginUseCase.normalizeServerUrl(resolvedUrl)
            if let normalizedUrl {
                self.state.serverUrl = normalizedUrl
            }
            self.state.isLoading = true
            self.state.error = nil

            let result = await self.setupFirstAdminUseCase(
                serverUrl: normalizedUrl ?? resolvedUrl,
                username: current.username,
                password: current.password,
                deviceName: self.platformActions.deviceName
            )
            guard !Task.isCancelled else { return }
            switch result {
            case .success:
                self.state.isLoading = false
                self.state.error = nil
                self.eventBroadcaster.emit(.loginSucceeded)
            case .error(let err):
                self.state.isLoading = false
                self.state.error = err.toAuthUiError()
            }
        }
        taskBag.store(task)
    }

    private func submitAcceptInvite(_ current: AuthUiState) {
        if current.password != current.confirmPassword {
            state.error = UiError(key: .passwordMismatch)
            return
        }
        let task = Task { [weak self] in
            guard let self else { return }
            let resolvedUrl = await self.resolveServerUrl(from: current.serverUrl)
            let normalizedUrl = LoginUseCase.normalizeServerUrl(resolvedUrl)
            let targetUrl = normalizedUrl ?? resolvedUrl
            if let normalizedUrl {
                self.state.serverUrl = normalizedUrl
            }
            self.state.isLoading = true
            self.state.error = nil

            let result = await self.acceptInviteUseCase(
                serverUrl: targetUrl,
                rawTokenOrUrl: current.inviteTokenInput,
                username: current.username,
                password: current.password,
                deviceName: self.platformActions.deviceName
            )
            guard !Task.isCancelled else { return }
            switch result {
            case .success(let loginResult):
                self.state.inviteTokenInput = ""
                self.state.invitePreview = nil
                await self.handleLoginResult(loginResult, serverUrl: targetUrl)
            case .error(let err):
                self.state.isLoading = false
                self.state.error = err.toAuthUiError()
            }
        }
        taskBag.store(task)
    }

    private func handleLoginResult(_ result: LoginResult, serverUrl: String) async {
        switch result {
        case .authenticated:
            state.isLoading = false
            state.error = nil
            eventBroadcaster.emit(.loginSucceeded)
        case .twoFactorRequired(let challengeToken, let availableMethods):
            let defaultToRecovery = !availableMethods.contains(.totp) &&
                (!availableMethods.contains(.webauthn) || !securityKeyProvider.isSupported)
            state.mode = .twoFactorVerify
            state.twoFactorChallengeToken = challengeToken
            state.twoFactorAvailableMethods = availableMethods
            state.useRecoveryCode = defaultToRecovery
            state.twoFactorCodeInput = ""
            state.isLoading = false
            state.error = nil
        case .twoFactorSetupRequired(let challengeToken):
            state.mode = .twoFactorSetupRequired
            state.twoFactorChallengeToken = challengeToken
            state.twoFactorAvailableMethods = []
            state.useRecoveryCode = false
            state.twoFactorCodeInput = ""
            state.onboardingTotpSetup = nil
            state.onboardingUseSecurityKey = false
            state.onboardingKeyName = ""
            state.onboardingResult = nil
            state.isLoading = false
            state.error = nil
            await loadOnboardingTotpSetup(serverUrl: serverUrl, challengeToken: challengeToken)
        }
    }

    private func loadOnboardingTotpSetup(serverUrl: String, challengeToken: String) async {
        state.isLoading = true
        state.error = nil
        let result = await onboardingSetupTotpUseCase(
            serverUrl: serverUrl,
            challengeToken: challengeToken
        )
        guard !Task.isCancelled else { return }
        switch result {
        case .success(let setup):
            state.isLoading = false
            state.onboardingTotpSetup = setup
            state.error = nil
        case .error(let err):
            state.isLoading = false
            state.error = err.toAuthUiError()
        }
    }

    private func submitTwoFactorVerify(_ current: AuthUiState) {
        if current.useRecoveryCode || current.twoFactorAvailableMethods.contains(.totp) {
            guard let challengeToken = current.twoFactorChallengeToken else { return }
            let method: TwoFactorMethod = current.useRecoveryCode ? .recoveryCode : .totp
            let task = Task { [weak self] in
                guard let self else { return }
                let resolvedUrl = await self.resolveServerUrl(from: current.serverUrl)
                let targetUrl = LoginUseCase.normalizeServerUrl(resolvedUrl) ?? resolvedUrl
                self.state.isLoading = true
                self.state.error = nil

                let result = await self.verifyTwoFactorLoginUseCase(
                    serverUrl: targetUrl,
                    challengeToken: challengeToken,
                    method: method,
                    code: current.twoFactorCodeInput
                )
                guard !Task.isCancelled else { return }
                switch result {
                case .success:
                    self.state.isLoading = false
                    self.state.error = nil
                    self.eventBroadcaster.emit(.loginSucceeded)
                case .error(let err):
                    self.state.isLoading = false
                    self.state.error = err.toAuthUiError()
                }
            }
            taskBag.store(task)
        } else if current.twoFactorAvailableMethods.contains(.webauthn), securityKeyProvider.isSupported {
            authenticateWithSecurityKey()
        }
    }

    private func submitOnboardingConfirmTotp(_ current: AuthUiState) {
        guard let challengeToken = current.twoFactorChallengeToken else { return }
        let task = Task { [weak self] in
            guard let self else { return }
            let resolvedUrl = await self.resolveServerUrl(from: current.serverUrl)
            let targetUrl = LoginUseCase.normalizeServerUrl(resolvedUrl) ?? resolvedUrl
            self.state.isLoading = true
            self.state.error = nil

            let result = await self.onboardingConfirmTotpUseCase(
                serverUrl: targetUrl,
                challengeToken: challengeToken,
                code: current.twoFactorCodeInput
            )
            guard !Task.isCancelled else { return }
            switch result {
            case .success(let onboardingResult):
                self.state.isLoading = false
                self.state.onboardingResult = onboardingResult
                self.state.error = nil
            case .error(let err):
                self.state.isLoading = false
                self.state.error = err.toAuthUiError()
            }
        }
        taskBag.store(task)
    }
}
