import Foundation
import Testing
@testable import PasserelleDomain
@testable import PasserellePresentation

@Suite("AuthViewModel")
@MainActor
struct AuthViewModelTests {
    private func makeViewModel(
        authRepo: PresentationFakeAuthRepository = PresentationFakeAuthRepository(),
        twoFactorRepo: PresentationFakeTwoFactorRepository = PresentationFakeTwoFactorRepository(),
        securityKeyProvider: PresentationFakeSecurityKeyProvider = PresentationFakeSecurityKeyProvider(),
        serverUrlProvider: PresentationFakeServerUrlProvider = PresentationFakeServerUrlProvider(),
        platformActions: PresentationFakePlatformActions = PresentationFakePlatformActions()
    ) -> AuthViewModel {
        AuthViewModel(
            loginUseCase: LoginUseCase(authRepository: authRepo),
            getAuthStatusUseCase: GetAuthStatusUseCase(authRepository: authRepo),
            setupFirstAdminUseCase: SetupFirstAdminUseCase(authRepository: authRepo),
            previewInviteUseCase: PreviewInviteUseCase(authRepository: authRepo),
            acceptInviteUseCase: AcceptInviteUseCase(authRepository: authRepo),
            verifyTwoFactorLoginUseCase: VerifyTwoFactorLoginUseCase(twoFactorRepository: twoFactorRepo),
            startWebAuthnLoginUseCase: StartWebAuthnLoginUseCase(twoFactorRepository: twoFactorRepo),
            finishWebAuthnLoginUseCase: FinishWebAuthnLoginUseCase(twoFactorRepository: twoFactorRepo),
            onboardingSetupTotpUseCase: OnboardingSetupTotpUseCase(twoFactorRepository: twoFactorRepo),
            onboardingConfirmTotpUseCase: OnboardingConfirmTotpUseCase(twoFactorRepository: twoFactorRepo),
            onboardingStartWebAuthnUseCase: OnboardingStartWebAuthnUseCase(twoFactorRepository: twoFactorRepo),
            onboardingFinishWebAuthnUseCase: OnboardingFinishWebAuthnUseCase(twoFactorRepository: twoFactorRepo),
            completeOnboardingSessionUseCase: CompleteOnboardingSessionUseCase(twoFactorRepository: twoFactorRepo),
            securityKeyProvider: securityKeyProvider,
            serverUrlProvider: serverUrlProvider,
            platformActions: platformActions
        )
    }

    @Test("Login success emits loginSucceeded event")
    func loginSuccessEmitsEvent() async {
        let authRepo = PresentationFakeAuthRepository()
        let vm = makeViewModel(authRepo: authRepo)
        await awaitCondition { !vm.state.serverUrl.isEmpty && !vm.state.isCheckingStatus }

        let eventsStream = vm.events
        let eventTask = Task {
            var iterator = eventsStream.makeAsyncIterator()
            return await iterator.next()
        }

        vm.onUsernameChanged("alice")
        vm.onPasswordChanged("correcthorse")
        vm.submit()

        let emitted = await eventTask.value
        #expect(emitted == .loginSucceeded)
        #expect(vm.state.isLoading == false)
        #expect(vm.state.error == nil)
        #expect(authRepo.lastLoginArgs?.username == "alice")
    }

    @Test("Two-factor challenge transitions to twoFactorVerify and verifies TOTP")
    func twoFactorChallengeAndVerify() async {
        let authRepo = PresentationFakeAuthRepository()
        let twoFactorRepo = PresentationFakeTwoFactorRepository()
        authRepo.nextLoginResult = .success(
            .twoFactorRequired(challengeToken: "chg-123", availableMethods: [.totp, .recoveryCode])
        )
        let vm = makeViewModel(authRepo: authRepo, twoFactorRepo: twoFactorRepo)
        await awaitCondition { !vm.state.serverUrl.isEmpty && !vm.state.isCheckingStatus }

        vm.onUsernameChanged("alice")
        vm.onPasswordChanged("password123")
        vm.submit()

        await awaitCondition { vm.state.mode == .twoFactorVerify }
        #expect(vm.state.twoFactorChallengeToken == "chg-123")
        #expect(vm.state.useRecoveryCode == false)

        let eventsStream = vm.events
        let eventTask = Task {
            var iterator = eventsStream.makeAsyncIterator()
            return await iterator.next()
        }

        vm.onTwoFactorCodeChanged("123456")
        vm.submit()

        let emitted = await eventTask.value
        #expect(emitted == .loginSucceeded)
        #expect(twoFactorRepo.lastVerifyLoginCall?.method == .totp)
        #expect(twoFactorRepo.lastVerifyLoginCall?.code == "123456")
    }

    @Test("Server status needsSetup switches mode to setup")
    func setupModeDetection() async {
        let authRepo = PresentationFakeAuthRepository()
        authRepo.nextAuthStatusResult = .success(AuthStatus(needsSetup: true))
        let vm = makeViewModel(authRepo: authRepo)

        await awaitCondition { vm.state.mode == .setup && !vm.state.isCheckingStatus }
        #expect(vm.state.mode == .setup)
    }

    @Test("Invite mode previews token then accepts invite and emits loginSucceeded")
    func inviteFlow() async {
        let authRepo = PresentationFakeAuthRepository()
        let platformActions = PresentationFakePlatformActions(initialInviteToken: "invite-tok-1")
        let vm = makeViewModel(authRepo: authRepo, platformActions: platformActions)

        await awaitCondition { vm.state.mode == .invite && vm.state.invitePreview != nil }
        #expect(authRepo.lastPreviewInviteArgs?.token == "invite-tok-1")

        let eventsStream = vm.events
        let eventTask = Task {
            var iterator = eventsStream.makeAsyncIterator()
            return await iterator.next()
        }

        vm.onUsernameChanged("bob")
        vm.onPasswordChanged("secret1234")
        vm.onConfirmPasswordChanged("secret1234")
        vm.submit()

        let emitted = await eventTask.value
        #expect(emitted == .loginSucceeded)
        #expect(authRepo.lastAcceptInviteArgs?.username == "bob")
    }

    @Test("Validation errors map to localized Auth UiError keys")
    func validationErrorMapping() async {
        let authRepo = PresentationFakeAuthRepository()
        let vm = makeViewModel(authRepo: authRepo)
        await awaitCondition { !vm.state.serverUrl.isEmpty && !vm.state.isCheckingStatus }

        vm.onUsernameChanged("")
        vm.onPasswordChanged("secret")
        vm.submit()

        await awaitCondition { vm.state.error != nil }
        #expect(vm.state.error == UiError(key: .invalidUsername))

        authRepo.nextLoginResult = .error(.invalidCredentials)
        vm.onUsernameChanged("alice")
        vm.onPasswordChanged("wrongpass")
        vm.submit()

        await awaitCondition { vm.state.error == UiError(key: .invalidCredentials) }
        #expect(vm.state.error?.key == .invalidCredentials)
    }
}
