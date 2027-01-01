import Foundation
import Testing
@testable import PasserelleDomain
@testable import PasserellePresentation

@Suite("SettingsViewModel")
@MainActor
struct SettingsViewModelTests {
    private func makeViewModel(
        authRepo: PresentationFakeAuthRepository = PresentationFakeAuthRepository(),
        rootRepo: PresentationFakeRootFolderRepository = PresentationFakeRootFolderRepository(),
        userRepo: PresentationFakeUserManagementRepository = PresentationFakeUserManagementRepository(),
        twoFactorRepo: PresentationFakeTwoFactorRepository = PresentationFakeTwoFactorRepository(),
        adminOpsRepo: PresentationFakeAdminOpsRepository = PresentationFakeAdminOpsRepository(),
        apiTokenRepo: PresentationFakeApiTokenRepository = PresentationFakeApiTokenRepository(),
        themeStore: PresentationFakeThemePreferenceStore = PresentationFakeThemePreferenceStore(),
        securityKeyProvider: PresentationFakeSecurityKeyProvider = PresentationFakeSecurityKeyProvider(),
        platformActions: PresentationFakePlatformActions = PresentationFakePlatformActions()
    ) -> SettingsViewModel {
        SettingsViewModel(
            observeRootFoldersUseCase: ObserveRootFoldersUseCase(rootFolderRepository: rootRepo),
            getRootFoldersUseCase: GetRootFoldersUseCase(rootFolderRepository: rootRepo),
            addRootFolderUseCase: AddRootFolderUseCase(rootFolderRepository: rootRepo),
            updateRootFolderUseCase: UpdateRootFolderUseCase(rootFolderRepository: rootRepo),
            deleteRootFolderUseCase: DeleteRootFolderUseCase(rootFolderRepository: rootRepo),
            logoutUseCase: LogoutUseCase(authRepository: authRepo),
            observeCurrentUserUseCase: ObserveCurrentUserUseCase(authRepository: authRepo),
            refreshCurrentUserUseCase: RefreshCurrentUserUseCase(authRepository: authRepo),
            changePasswordUseCase: ChangePasswordUseCase(authRepository: authRepo),
            getSessionsUseCase: GetSessionsUseCase(authRepository: authRepo),
            revokeSessionUseCase: RevokeSessionUseCase(authRepository: authRepo),
            revokeOtherSessionsUseCase: RevokeOtherSessionsUseCase(authRepository: authRepo),
            observeUsersUseCase: ObserveUsersUseCase(userManagementRepository: userRepo),
            getUsersUseCase: GetUsersUseCase(userManagementRepository: userRepo),
            createUserUseCase: CreateUserUseCase(userManagementRepository: userRepo),
            updateUserUseCase: UpdateUserUseCase(userManagementRepository: userRepo),
            resetUserPasswordUseCase: ResetUserPasswordUseCase(userManagementRepository: userRepo),
            deleteUserUseCase: DeleteUserUseCase(userManagementRepository: userRepo),
            observeInvitesUseCase: ObserveInvitesUseCase(userManagementRepository: userRepo),
            getInvitesUseCase: GetInvitesUseCase(userManagementRepository: userRepo),
            createInviteUseCase: CreateInviteUseCase(userManagementRepository: userRepo),
            deleteInviteUseCase: DeleteInviteUseCase(userManagementRepository: userRepo),
            observeTwoFactorStatusUseCase: ObserveTwoFactorStatusUseCase(twoFactorRepository: twoFactorRepo),
            getTwoFactorStatusUseCase: GetTwoFactorStatusUseCase(twoFactorRepository: twoFactorRepo),
            observeSecurityPolicyUseCase: ObserveSecurityPolicyUseCase(twoFactorRepository: twoFactorRepo),
            getSecurityPolicyUseCase: GetSecurityPolicyUseCase(twoFactorRepository: twoFactorRepo),
            updateSecurityPolicyUseCase: UpdateSecurityPolicyUseCase(twoFactorRepository: twoFactorRepo),
            setupTotpUseCase: SetupTotpUseCase(twoFactorRepository: twoFactorRepo),
            confirmTotpUseCase: ConfirmTotpUseCase(twoFactorRepository: twoFactorRepo),
            disableTotpUseCase: DisableTotpUseCase(twoFactorRepository: twoFactorRepo),
            regenerateRecoveryCodesUseCase: RegenerateRecoveryCodesUseCase(twoFactorRepository: twoFactorRepo),
            startWebAuthnRegistrationUseCase: StartWebAuthnRegistrationUseCase(twoFactorRepository: twoFactorRepo),
            finishWebAuthnRegistrationUseCase: FinishWebAuthnRegistrationUseCase(twoFactorRepository: twoFactorRepo),
            deleteSecurityKeyUseCase: DeleteSecurityKeyUseCase(twoFactorRepository: twoFactorRepo),
            resetUserTwoFactorUseCase: ResetUserTwoFactorUseCase(userManagementRepository: userRepo),
            getAuditEventsUseCase: GetAuditEventsUseCase(repository: adminOpsRepo),
            observeWebhooksUseCase: ObserveWebhooksUseCase(repository: adminOpsRepo),
            refreshWebhooksUseCase: RefreshWebhooksUseCase(repository: adminOpsRepo),
            createWebhookUseCase: CreateWebhookUseCase(repository: adminOpsRepo),
            updateWebhookUseCase: UpdateWebhookUseCase(repository: adminOpsRepo),
            deleteWebhookUseCase: DeleteWebhookUseCase(repository: adminOpsRepo),
            testWebhookUseCase: TestWebhookUseCase(repository: adminOpsRepo),
            getStorageStatsUseCase: GetStorageStatsUseCase(repository: adminOpsRepo),
            runStorageCleanupUseCase: RunStorageCleanupUseCase(repository: adminOpsRepo),
            observeApiTokensUseCase: ObserveApiTokensUseCase(repository: apiTokenRepo),
            refreshApiTokensUseCase: RefreshApiTokensUseCase(repository: apiTokenRepo),
            createApiTokenUseCase: CreateApiTokenUseCase(repository: apiTokenRepo),
            deleteApiTokenUseCase: DeleteApiTokenUseCase(repository: apiTokenRepo),
            securityKeyProvider: securityKeyProvider,
            themePreferenceStore: themeStore,
            platformActions: platformActions
        )
    }

    @Test("availableSettingsSections returns 8 sections for admin and 3 for regular user")
    func availableSectionsForRoles() {
        let adminSections = availableSettingsSections(isAdmin: true)
        #expect(adminSections.count == 8)
        #expect(adminSections == [.connection, .appearance, .apiTokens, .folders, .users, .audit, .webhooks, .storage])

        let userSections = availableSettingsSections(isAdmin: false)
        #expect(userSections.count == 3)
        #expect(userSections == [.connection, .appearance, .apiTokens])
    }

    @Test("Theme change updates preference store and UiState reactively")
    func themeChange() async {
        let themeStore = PresentationFakeThemePreferenceStore(initialMode: .system)
        let vm = makeViewModel(themeStore: themeStore)

        vm.setThemeMode(.dark)
        await awaitCondition { vm.state.themeMode == .dark }
        #expect(themeStore.currentThemeMode == .dark)
        #expect(vm.state.themeMode == .dark)
    }

    @Test("Root folders CRUD adds, toggles read-only, and deletes roots reactively")
    func rootFoldersCrud() async {
        let authRepo = PresentationFakeAuthRepository()
        let rootRepo = PresentationFakeRootFolderRepository()
        let vm = makeViewModel(authRepo: authRepo, rootRepo: rootRepo)
        await awaitCondition { vm.state.isAdmin }

        vm.onNewRootNameChange("Photos")
        vm.onNewRootPathChange("/mnt/photos")
        vm.onNewRootReadOnlyChange(false)
        vm.addRoot()

        await awaitCondition { vm.state.rootFolders.count == 1 && !vm.state.isSubmittingRoot }
        let added = vm.state.rootFolders[0]
        #expect(added.name == "Photos")
        #expect(added.isReadOnly == false)

        vm.toggleRootReadOnly(added)
        await awaitCondition { vm.state.rootFolders.first?.isReadOnly == true }

        vm.requestDeleteRoot(vm.state.rootFolders[0])
        vm.confirmDeleteRoot()
        await awaitCondition { vm.state.rootFolders.isEmpty }
    }

    @Test("API tokens create and revoke update state and emit events")
    func apiTokensCreateAndRevoke() async {
        let apiTokenRepo = PresentationFakeApiTokenRepository()
        let vm = makeViewModel(apiTokenRepo: apiTokenRepo)
        await awaitCondition { vm.state.isAdmin }

        vm.openCreateApiToken()
        vm.submitCreateApiToken(name: "CLI", scopes: [.filesRead, .sharesWrite], expiresInSeconds: nil)

        await awaitCondition { vm.state.createdApiToken != nil && vm.state.apiTokens.count == 1 }
        #expect(vm.state.createdApiToken?.secret == "pat_1234_secret")
        #expect(vm.state.isCreateApiTokenOpen == false)

        let token = vm.state.apiTokens[0]
        vm.requestDeleteApiToken(token)
        vm.confirmDeleteApiToken()

        await awaitCondition { vm.state.apiTokens.isEmpty }
        #expect(apiTokenRepo.lastDeletedTokenId == token.id)
    }

    @Test("Webhooks test, storage cleanup, and logout flow work end-to-end")
    func webhooksStorageCleanupAndLogout() async {
        let authRepo = PresentationFakeAuthRepository()
        let hook = Webhook(
            id: "wh-1",
            name: "Ntfy",
            preset: .ntfy,
            url: "https://ntfy.sh/passerelle",
            events: ["share.created"],
            isEnabled: true,
            createdAt: Date(timeIntervalSince1970: 1_766_145_600)
        )
        let adminOpsRepo = PresentationFakeAdminOpsRepository(initialWebhooks: [hook])
        let vm = makeViewModel(authRepo: authRepo, adminOpsRepo: adminOpsRepo)
        await awaitCondition { vm.state.isAdmin && vm.state.webhooks.count == 1 && vm.state.storageStats != nil }

        let testEvents = vm.events
        let testEventTask = Task {
            var iterator = testEvents.makeAsyncIterator()
            return await iterator.next()
        }
        vm.testWebhook(hook)
        let testEvent = await testEventTask.value
        #expect(testEvent == .webhookTestSucceeded(statusCode: 204))
        #expect(adminOpsRepo.lastTestedWebhookId == "wh-1")

        let cleanupEvents = vm.events
        let cleanupEventTask = Task {
            var iterator = cleanupEvents.makeAsyncIterator()
            return await iterator.next()
        }
        vm.requestStorageCleanup()
        #expect(vm.state.isStorageCleanupConfirmOpen == true)
        vm.confirmStorageCleanup()
        let cleanupEvent = await cleanupEventTask.value
        #expect(cleanupEvent == .storageCleaned(freedBytes: 1536, removedItems: 3))

        vm.requestLogout()
        #expect(vm.state.isLogoutConfirmOpen == true)
        vm.confirmLogout()
        await awaitCondition { !vm.state.isLoggingOut && !vm.state.isLogoutConfirmOpen && authRepo.logoutCallCount == 1 }
        #expect(authRepo.logoutCallCount == 1)
    }
}
