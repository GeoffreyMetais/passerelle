import Foundation
import Observation
import PasserelleData
import PasserelleDomain
import PasserellePresentation

/// Main-actor dependency injection container assembling live or Demo Mode repositories,
/// domain use cases, and persistent feature ViewModels across adaptive posture changes.
@Observable
@MainActor
final class AppContainer {
    private(set) var isDemoMode: Bool
    private(set) var isAuthenticated: Bool = false
    private(set) var themeMode: ThemeMode = .system
    private(set) var rootFolders: [RootFolder] = []
    private(set) var authViewModel: AuthViewModel

    private var activeFilesViewModel: FilesViewModel?
    private var cachedFilesViewModelsByPath: [String: FilesViewModel] = [:]
    private var activeSharesViewModel: SharesViewModel?
    private var activeSettingsViewModel: SettingsViewModel?

    private let localCache: AppUserDefaultsKeyValueStore
    private let sessionStore: KeychainSessionStore
    private let themePreferenceStore: KeyValueThemePreferenceStore
    private let serverUrlProvider: ConfigurableServerUrlProvider
    private let platformActions: IOSPlatformActions
    private let textCryptoProvider: AppleTextCryptoProvider
    private let securityKeyProvider: IOSWebAuthnSecurityKeyProvider

    private var demoStore: DemoDataStore?
    private var authRepository: any AuthRepository
    private var twoFactorRepository: any TwoFactorRepository
    private var fileRepository: any FileRepository
    private var shareRepository: any ShareRepository
    private var rootFolderRepository: any RootFolderRepository
    private var fileRequestRepository: any FileRequestRepository
    private var userManagementRepository: any UserManagementRepository
    private var adminOpsRepository: any AdminOpsRepository
    private var apiTokenRepository: any ApiTokenRepository

    private var observationTasks: [Task<Void, Never>] = []

    init(isDemoMode: Bool = false) {
        let localCache = AppUserDefaultsKeyValueStore()
        let sessionStore = KeychainSessionStore()
        let themePreferenceStore = KeyValueThemePreferenceStore(keyValueStore: localCache)
        let serverUrlProvider = ConfigurableServerUrlProvider(keyValueStore: localCache)
        let platformActions = IOSPlatformActions(sessionStore: sessionStore)
        let textCryptoProvider = AppleTextCryptoProvider()
        let securityKeyProvider = IOSWebAuthnSecurityKeyProvider()

        self.isDemoMode = isDemoMode
        self.localCache = localCache
        self.sessionStore = sessionStore
        self.themePreferenceStore = themePreferenceStore
        self.serverUrlProvider = serverUrlProvider
        self.platformActions = platformActions
        self.textCryptoProvider = textCryptoProvider
        self.securityKeyProvider = securityKeyProvider

        let graph = Self.buildRepositories(
            isDemoMode: isDemoMode,
            localCache: localCache,
            sessionStore: sessionStore,
            serverUrlProvider: serverUrlProvider
        )
        self.demoStore = graph.demoStore
        self.authRepository = graph.authRepository
        self.twoFactorRepository = graph.twoFactorRepository
        self.fileRepository = graph.fileRepository
        self.shareRepository = graph.shareRepository
        self.rootFolderRepository = graph.rootFolderRepository
        self.fileRequestRepository = graph.fileRequestRepository
        self.userManagementRepository = graph.userManagementRepository
        self.adminOpsRepository = graph.adminOpsRepository
        self.apiTokenRepository = graph.apiTokenRepository

        self.themeMode = themePreferenceStore.currentThemeMode
        self.isAuthenticated = graph.authRepository.currentIsAuthenticated
        self.rootFolders = graph.rootFolderRepository.currentRoots
        self.authViewModel = Self.makeAuthViewModel(
            authRepository: graph.authRepository,
            twoFactorRepository: graph.twoFactorRepository,
            securityKeyProvider: securityKeyProvider,
            serverUrlProvider: serverUrlProvider,
            platformActions: platformActions
        )

        startObservingGlobalState()
        if isAuthenticated {
            ensureAuthenticatedViewModels()
        }
    }

    var filesViewModel: FilesViewModel {
        if let existing = activeFilesViewModel {
            return existing
        }
        let vm = makeFilesViewModel(initialPath: "")
        activeFilesViewModel = vm
        cachedFilesViewModelsByPath[""] = vm
        return vm
    }

    var sharesViewModel: SharesViewModel {
        if let existing = activeSharesViewModel {
            return existing
        }
        let vm = makeSharesViewModel()
        activeSharesViewModel = vm
        return vm
    }

    var settingsViewModel: SettingsViewModel {
        if let existing = activeSettingsViewModel {
            return existing
        }
        let vm = makeSettingsViewModel()
        activeSettingsViewModel = vm
        return vm
    }

    func openRootFolder(_ root: RootFolder) {
        let targetPath = root.path.trimmingCharacters(in: CharacterSet(charactersIn: "/"))
        let vm = filesViewModel
        vm.onDismissSelection()
        vm.clearSelection()
        vm.loadDirectory(path: targetPath)
        cachedFilesViewModelsByPath[targetPath] = vm
    }

    func enterDemoMode() {
        guard !isDemoMode else { return }
        switchMode(isDemoMode: true)
    }

    func exitDemoMode() {
        guard isDemoMode else { return }
        switchMode(isDemoMode: false)
    }

    func resetDemo() {
        guard isDemoMode, let demoStore else { return }
        clearAuthenticatedViewModels()
        demoStore.resetDemo()
        isAuthenticated = authRepository.currentIsAuthenticated
        rootFolders = rootFolderRepository.currentRoots
        if isAuthenticated {
            ensureAuthenticatedViewModels()
        }
    }

    func handleIncomingUrl(_ url: URL) {
        guard let token = Self.extractInviteToken(from: url) else { return }
        platformActions.updateInitialInviteToken(token)
        if let components = URLComponents(url: url, resolvingAgainstBaseURL: false),
           let scheme = components.scheme?.lowercased(),
           (scheme == "https" || scheme == "http"),
           let host = components.host {
            let portSuffix = components.port.map { ":\($0)" } ?? ""
            let origin = "\(scheme)://\(host)\(portSuffix)"
            platformActions.updateBaseUrl(origin)
            authViewModel.onServerUrlChanged(origin)
        }
        authViewModel.onInviteTokenChanged(token)
        authViewModel.switchToInviteMode()
        authViewModel.verifyInvite()
    }

    private func switchMode(isDemoMode: Bool) {
        cancelObservations()
        clearAuthenticatedViewModels()
        authViewModel.stopObserving()

        self.isDemoMode = isDemoMode
        let graph = Self.buildRepositories(
            isDemoMode: isDemoMode,
            localCache: localCache,
            sessionStore: sessionStore,
            serverUrlProvider: serverUrlProvider
        )
        self.demoStore = graph.demoStore
        self.authRepository = graph.authRepository
        self.twoFactorRepository = graph.twoFactorRepository
        self.fileRepository = graph.fileRepository
        self.shareRepository = graph.shareRepository
        self.rootFolderRepository = graph.rootFolderRepository
        self.fileRequestRepository = graph.fileRequestRepository
        self.userManagementRepository = graph.userManagementRepository
        self.adminOpsRepository = graph.adminOpsRepository
        self.apiTokenRepository = graph.apiTokenRepository

        self.isAuthenticated = graph.authRepository.currentIsAuthenticated
        self.rootFolders = graph.rootFolderRepository.currentRoots
        self.authViewModel = Self.makeAuthViewModel(
            authRepository: graph.authRepository,
            twoFactorRepository: graph.twoFactorRepository,
            securityKeyProvider: securityKeyProvider,
            serverUrlProvider: serverUrlProvider,
            platformActions: platformActions
        )

        startObservingGlobalState()
        if isAuthenticated {
            ensureAuthenticatedViewModels()
        }
    }

    private func startObservingGlobalState() {
        let themeTask = Task { [weak self] in
            guard let self else { return }
            for await mode in self.themePreferenceStore.observeThemeMode() {
                guard !Task.isCancelled else { break }
                self.themeMode = mode
            }
        }
        observationTasks.append(themeTask)

        let observeAuth = ObserveAuthStateUseCase(authRepository: authRepository)
        let authTask = Task { [weak self] in
            guard let self else { return }
            for await authenticated in observeAuth() {
                guard !Task.isCancelled else { break }
                self.handleAuthStateChanged(authenticated)
            }
        }
        observationTasks.append(authTask)

        let observeRoots = ObserveRootFoldersUseCase(rootFolderRepository: rootFolderRepository)
        let rootsTask = Task { [weak self] in
            guard let self else { return }
            for await roots in observeRoots() {
                guard !Task.isCancelled else { break }
                self.rootFolders = roots
            }
        }
        observationTasks.append(rootsTask)

        if let demoStore {
            let demoResetTask = Task { [weak self] in
                guard let self else { return }
                var isInitial = true
                for await _ in demoStore.observeResetVersion() {
                    guard !Task.isCancelled else { break }
                    if isInitial {
                        isInitial = false
                        continue
                    }
                    self.clearAuthenticatedViewModels()
                    if self.isAuthenticated {
                        self.ensureAuthenticatedViewModels()
                    }
                }
            }
            observationTasks.append(demoResetTask)
        }
    }

    private func handleAuthStateChanged(_ authenticated: Bool) {
        let wasAuthenticated = isAuthenticated
        isAuthenticated = authenticated
        if authenticated {
            ensureAuthenticatedViewModels()
        } else if wasAuthenticated {
            clearAuthenticatedViewModels()
            authViewModel.stopObserving()
            authViewModel = Self.makeAuthViewModel(
                authRepository: authRepository,
                twoFactorRepository: twoFactorRepository,
                securityKeyProvider: securityKeyProvider,
                serverUrlProvider: serverUrlProvider,
                platformActions: platformActions
            )
        }
    }

    private func ensureAuthenticatedViewModels() {
        _ = filesViewModel
        _ = sharesViewModel
        _ = settingsViewModel
    }

    private func clearAuthenticatedViewModels() {
        activeFilesViewModel?.stopObserving()
        activeFilesViewModel = nil
        for (_, vm) in cachedFilesViewModelsByPath {
            vm.stopObserving()
        }
        cachedFilesViewModelsByPath.removeAll()

        activeSharesViewModel?.stopObserving()
        activeSharesViewModel = nil

        activeSettingsViewModel?.stopObserving()
        activeSettingsViewModel = nil
    }

    private func cancelObservations() {
        for task in observationTasks {
            task.cancel()
        }
        observationTasks.removeAll()
    }

    private func makeFilesViewModel(initialPath: String) -> FilesViewModel {
        FilesViewModel(
            browseDirectoryUseCase: BrowseDirectoryUseCase(fileRepository: fileRepository),
            searchFilesUseCase: SearchFilesUseCase(fileRepository: fileRepository),
            createShareUseCase: CreateShareUseCase(shareRepository: shareRepository),
            getSharesUseCase: GetSharesUseCase(shareRepository: shareRepository),
            observeSharesUseCase: ObserveSharesUseCase(shareRepository: shareRepository),
            getShareQrSvgUseCase: GetShareQrSvgUseCase(shareRepository: shareRepository),
            fileRepository: fileRepository,
            platformActions: platformActions,
            getCachedRootDirectoryUseCase: GetCachedRootDirectoryUseCase(fileRepository: fileRepository),
            getCachedDirectoryUseCase: GetCachedDirectoryUseCase(fileRepository: fileRepository),
            observeRootFoldersUseCase: ObserveRootFoldersUseCase(rootFolderRepository: rootFolderRepository),
            getRootFoldersUseCase: GetRootFoldersUseCase(rootFolderRepository: rootFolderRepository),
            renameFileUseCase: RenameFileUseCase(fileRepository: fileRepository),
            previewDeleteFilesUseCase: PreviewDeleteFilesUseCase(fileRepository: fileRepository),
            deleteFilesUseCase: DeleteFilesUseCase(fileRepository: fileRepository),
            copyFilesUseCase: CopyFilesUseCase(fileRepository: fileRepository),
            moveFilesUseCase: MoveFilesUseCase(fileRepository: fileRepository),
            createFolderUseCase: CreateFolderUseCase(fileRepository: fileRepository),
            uploadFilesToFolderUseCase: UploadFilesToFolderUseCase(fileRepository: fileRepository),
            readTextFileUseCase: ReadTextFileUseCase(fileRepository: fileRepository),
            saveTextFileUseCase: SaveTextFileUseCase(fileRepository: fileRepository),
            createCollectionShareUseCase: CreateCollectionShareUseCase(shareRepository: shareRepository),
            createFileRequestUseCase: CreateFileRequestUseCase(repository: fileRequestRepository),
            initialPath: initialPath
        )
    }

    private func makeSharesViewModel() -> SharesViewModel {
        SharesViewModel(
            observeSharesUseCase: ObserveSharesUseCase(shareRepository: shareRepository),
            getSharesUseCase: GetSharesUseCase(shareRepository: shareRepository),
            updateShareUseCase: UpdateShareUseCase(shareRepository: shareRepository),
            deleteShareUseCase: DeleteShareUseCase(shareRepository: shareRepository),
            getShareQrSvgUseCase: GetShareQrSvgUseCase(shareRepository: shareRepository),
            createTextShareUseCase: CreateTextShareUseCase(shareRepository: shareRepository),
            uploadAndShareFileUseCase: UploadAndShareFileUseCase(shareRepository: shareRepository),
            textCryptoProvider: textCryptoProvider,
            platformActions: platformActions,
            observeFileRequestsUseCase: ObserveFileRequestsUseCase(repository: fileRequestRepository),
            refreshFileRequestsUseCase: RefreshFileRequestsUseCase(repository: fileRequestRepository),
            updateFileRequestUseCase: UpdateFileRequestUseCase(repository: fileRequestRepository),
            deleteFileRequestUseCase: DeleteFileRequestUseCase(repository: fileRequestRepository),
            getFileRequestQrSvgUseCase: GetFileRequestQrSvgUseCase(repository: fileRequestRepository)
        )
    }

    private func makeSettingsViewModel() -> SettingsViewModel {
        SettingsViewModel(
            observeRootFoldersUseCase: ObserveRootFoldersUseCase(rootFolderRepository: rootFolderRepository),
            getRootFoldersUseCase: GetRootFoldersUseCase(rootFolderRepository: rootFolderRepository),
            addRootFolderUseCase: AddRootFolderUseCase(rootFolderRepository: rootFolderRepository),
            updateRootFolderUseCase: UpdateRootFolderUseCase(rootFolderRepository: rootFolderRepository),
            deleteRootFolderUseCase: DeleteRootFolderUseCase(rootFolderRepository: rootFolderRepository),
            logoutUseCase: LogoutUseCase(authRepository: authRepository),
            observeCurrentUserUseCase: ObserveCurrentUserUseCase(authRepository: authRepository),
            refreshCurrentUserUseCase: RefreshCurrentUserUseCase(authRepository: authRepository),
            changePasswordUseCase: ChangePasswordUseCase(authRepository: authRepository),
            getSessionsUseCase: GetSessionsUseCase(authRepository: authRepository),
            revokeSessionUseCase: RevokeSessionUseCase(authRepository: authRepository),
            revokeOtherSessionsUseCase: RevokeOtherSessionsUseCase(authRepository: authRepository),
            observeUsersUseCase: ObserveUsersUseCase(userManagementRepository: userManagementRepository),
            getUsersUseCase: GetUsersUseCase(userManagementRepository: userManagementRepository),
            createUserUseCase: CreateUserUseCase(userManagementRepository: userManagementRepository),
            updateUserUseCase: UpdateUserUseCase(userManagementRepository: userManagementRepository),
            resetUserPasswordUseCase: ResetUserPasswordUseCase(userManagementRepository: userManagementRepository),
            deleteUserUseCase: DeleteUserUseCase(userManagementRepository: userManagementRepository),
            observeInvitesUseCase: ObserveInvitesUseCase(userManagementRepository: userManagementRepository),
            getInvitesUseCase: GetInvitesUseCase(userManagementRepository: userManagementRepository),
            createInviteUseCase: CreateInviteUseCase(userManagementRepository: userManagementRepository),
            deleteInviteUseCase: DeleteInviteUseCase(userManagementRepository: userManagementRepository),
            observeTwoFactorStatusUseCase: ObserveTwoFactorStatusUseCase(twoFactorRepository: twoFactorRepository),
            getTwoFactorStatusUseCase: GetTwoFactorStatusUseCase(twoFactorRepository: twoFactorRepository),
            observeSecurityPolicyUseCase: ObserveSecurityPolicyUseCase(twoFactorRepository: twoFactorRepository),
            getSecurityPolicyUseCase: GetSecurityPolicyUseCase(twoFactorRepository: twoFactorRepository),
            updateSecurityPolicyUseCase: UpdateSecurityPolicyUseCase(twoFactorRepository: twoFactorRepository),
            setupTotpUseCase: SetupTotpUseCase(twoFactorRepository: twoFactorRepository),
            confirmTotpUseCase: ConfirmTotpUseCase(twoFactorRepository: twoFactorRepository),
            disableTotpUseCase: DisableTotpUseCase(twoFactorRepository: twoFactorRepository),
            regenerateRecoveryCodesUseCase: RegenerateRecoveryCodesUseCase(twoFactorRepository: twoFactorRepository),
            startWebAuthnRegistrationUseCase: StartWebAuthnRegistrationUseCase(twoFactorRepository: twoFactorRepository),
            finishWebAuthnRegistrationUseCase: FinishWebAuthnRegistrationUseCase(twoFactorRepository: twoFactorRepository),
            deleteSecurityKeyUseCase: DeleteSecurityKeyUseCase(twoFactorRepository: twoFactorRepository),
            resetUserTwoFactorUseCase: ResetUserTwoFactorUseCase(userManagementRepository: userManagementRepository),
            getAuditEventsUseCase: GetAuditEventsUseCase(repository: adminOpsRepository),
            observeWebhooksUseCase: ObserveWebhooksUseCase(repository: adminOpsRepository),
            refreshWebhooksUseCase: RefreshWebhooksUseCase(repository: adminOpsRepository),
            createWebhookUseCase: CreateWebhookUseCase(repository: adminOpsRepository),
            updateWebhookUseCase: UpdateWebhookUseCase(repository: adminOpsRepository),
            deleteWebhookUseCase: DeleteWebhookUseCase(repository: adminOpsRepository),
            testWebhookUseCase: TestWebhookUseCase(repository: adminOpsRepository),
            getStorageStatsUseCase: GetStorageStatsUseCase(repository: adminOpsRepository),
            runStorageCleanupUseCase: RunStorageCleanupUseCase(repository: adminOpsRepository),
            observeApiTokensUseCase: ObserveApiTokensUseCase(repository: apiTokenRepository),
            refreshApiTokensUseCase: RefreshApiTokensUseCase(repository: apiTokenRepository),
            createApiTokenUseCase: CreateApiTokenUseCase(repository: apiTokenRepository),
            deleteApiTokenUseCase: DeleteApiTokenUseCase(repository: apiTokenRepository),
            securityKeyProvider: securityKeyProvider,
            themePreferenceStore: themePreferenceStore,
            platformActions: platformActions
        )
    }

    private static func makeAuthViewModel(
        authRepository: any AuthRepository,
        twoFactorRepository: any TwoFactorRepository,
        securityKeyProvider: any SecurityKeyProvider,
        serverUrlProvider: any ServerUrlProvider,
        platformActions: any PlatformActions
    ) -> AuthViewModel {
        AuthViewModel(
            loginUseCase: LoginUseCase(authRepository: authRepository),
            getAuthStatusUseCase: GetAuthStatusUseCase(authRepository: authRepository),
            setupFirstAdminUseCase: SetupFirstAdminUseCase(authRepository: authRepository),
            previewInviteUseCase: PreviewInviteUseCase(authRepository: authRepository),
            acceptInviteUseCase: AcceptInviteUseCase(authRepository: authRepository),
            verifyTwoFactorLoginUseCase: VerifyTwoFactorLoginUseCase(twoFactorRepository: twoFactorRepository),
            startWebAuthnLoginUseCase: StartWebAuthnLoginUseCase(twoFactorRepository: twoFactorRepository),
            finishWebAuthnLoginUseCase: FinishWebAuthnLoginUseCase(twoFactorRepository: twoFactorRepository),
            onboardingSetupTotpUseCase: OnboardingSetupTotpUseCase(twoFactorRepository: twoFactorRepository),
            onboardingConfirmTotpUseCase: OnboardingConfirmTotpUseCase(twoFactorRepository: twoFactorRepository),
            onboardingStartWebAuthnUseCase: OnboardingStartWebAuthnUseCase(twoFactorRepository: twoFactorRepository),
            onboardingFinishWebAuthnUseCase: OnboardingFinishWebAuthnUseCase(twoFactorRepository: twoFactorRepository),
            completeOnboardingSessionUseCase: CompleteOnboardingSessionUseCase(twoFactorRepository: twoFactorRepository),
            securityKeyProvider: securityKeyProvider,
            serverUrlProvider: serverUrlProvider,
            platformActions: platformActions
        )
    }

    private struct RepositoryGraph {
        let demoStore: DemoDataStore?
        let authRepository: any AuthRepository
        let twoFactorRepository: any TwoFactorRepository
        let fileRepository: any FileRepository
        let shareRepository: any ShareRepository
        let rootFolderRepository: any RootFolderRepository
        let fileRequestRepository: any FileRequestRepository
        let userManagementRepository: any UserManagementRepository
        let adminOpsRepository: any AdminOpsRepository
        let apiTokenRepository: any ApiTokenRepository
    }

    private static func buildRepositories(
        isDemoMode: Bool,
        localCache: AppUserDefaultsKeyValueStore,
        sessionStore: KeychainSessionStore,
        serverUrlProvider: ConfigurableServerUrlProvider
    ) -> RepositoryGraph {
        if isDemoMode {
            let demoStore = DemoDataStore(keyValueStore: localCache)
            return RepositoryGraph(
                demoStore: demoStore,
                authRepository: DemoAuthRepository(store: demoStore),
                twoFactorRepository: DemoTwoFactorRepository(store: demoStore),
                fileRepository: DemoFileRepository(store: demoStore),
                shareRepository: DemoShareRepository(store: demoStore),
                rootFolderRepository: DemoRootFolderRepository(store: demoStore),
                fileRequestRepository: DemoFileRequestRepository(store: demoStore),
                userManagementRepository: DemoUserManagementRepository(store: demoStore),
                adminOpsRepository: DemoAdminOpsRepository(store: demoStore),
                apiTokenRepository: DemoApiTokenRepository(store: demoStore)
            )
        }

        let apiClient = PasserelleAPIClient(
            serverUrlProvider: serverUrlProvider,
            sessionStore: sessionStore,
            localCache: localCache
        )
        let shareRepo = ShareRepositoryImpl(apiClient: apiClient)
        return RepositoryGraph(
            demoStore: nil,
            authRepository: AuthRepositoryImpl(
                apiClient: apiClient,
                serverUrlProvider: serverUrlProvider,
                sessionStore: sessionStore,
                localCache: localCache
            ),
            twoFactorRepository: TwoFactorRepositoryImpl(
                apiClient: apiClient,
                serverUrlProvider: serverUrlProvider,
                sessionStore: sessionStore
            ),
            fileRepository: FileRepositoryImpl(
                apiClient: apiClient,
                localCache: localCache,
                sessionStore: sessionStore,
                shareRepository: shareRepo
            ),
            shareRepository: shareRepo,
            rootFolderRepository: RootFolderRepositoryImpl(apiClient: apiClient, localCache: localCache),
            fileRequestRepository: FileRequestRepositoryImpl(apiClient: apiClient),
            userManagementRepository: UserManagementRepositoryImpl(apiClient: apiClient),
            adminOpsRepository: AdminOpsRepositoryImpl(apiClient: apiClient),
            apiTokenRepository: ApiTokenRepositoryImpl(apiClient: apiClient)
        )
    }

    private static func extractInviteToken(from url: URL) -> String? {
        if let components = URLComponents(url: url, resolvingAgainstBaseURL: false),
           let items = components.queryItems {
            if let invite = items.first(where: { $0.name == "invite" || $0.name == "token" })?.value,
               !invite.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                return invite
            }
        }
        return AcceptInviteUseCase.extractInviteToken(url.absoluteString)
    }
}
