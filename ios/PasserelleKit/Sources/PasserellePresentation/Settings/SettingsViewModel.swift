import Foundation
import Observation
import PasserelleDomain

/// Unidirectional Data Flow ViewModel for Settings, Security, API Tokens, and Admin Operations.
@Observable
@MainActor
public final class SettingsViewModel {
    private static let auditPageSize = 50

    public private(set) var state: SettingsUiState

    public var events: AsyncStream<SettingsUiEvent> {
        eventBroadcaster.stream()
    }

    private let observeRootFoldersUseCase: ObserveRootFoldersUseCase
    private let getRootFoldersUseCase: GetRootFoldersUseCase
    private let addRootFolderUseCase: AddRootFolderUseCase
    private let updateRootFolderUseCase: UpdateRootFolderUseCase
    private let deleteRootFolderUseCase: DeleteRootFolderUseCase
    private let logoutUseCase: LogoutUseCase
    private let observeCurrentUserUseCase: ObserveCurrentUserUseCase
    private let refreshCurrentUserUseCase: RefreshCurrentUserUseCase
    private let changePasswordUseCase: ChangePasswordUseCase
    private let getSessionsUseCase: GetSessionsUseCase
    private let revokeSessionUseCase: RevokeSessionUseCase
    private let revokeOtherSessionsUseCase: RevokeOtherSessionsUseCase
    private let observeUsersUseCase: ObserveUsersUseCase
    private let getUsersUseCase: GetUsersUseCase
    private let createUserUseCase: CreateUserUseCase
    private let updateUserUseCase: UpdateUserUseCase
    private let resetUserPasswordUseCase: ResetUserPasswordUseCase
    private let deleteUserUseCase: DeleteUserUseCase
    private let observeInvitesUseCase: ObserveInvitesUseCase
    private let getInvitesUseCase: GetInvitesUseCase
    private let createInviteUseCase: CreateInviteUseCase
    private let deleteInviteUseCase: DeleteInviteUseCase
    private let observeTwoFactorStatusUseCase: ObserveTwoFactorStatusUseCase
    private let getTwoFactorStatusUseCase: GetTwoFactorStatusUseCase
    private let observeSecurityPolicyUseCase: ObserveSecurityPolicyUseCase
    private let getSecurityPolicyUseCase: GetSecurityPolicyUseCase
    private let updateSecurityPolicyUseCase: UpdateSecurityPolicyUseCase
    private let setupTotpUseCase: SetupTotpUseCase
    private let confirmTotpUseCase: ConfirmTotpUseCase
    private let disableTotpUseCase: DisableTotpUseCase
    private let regenerateRecoveryCodesUseCase: RegenerateRecoveryCodesUseCase
    private let startWebAuthnRegistrationUseCase: StartWebAuthnRegistrationUseCase
    private let finishWebAuthnRegistrationUseCase: FinishWebAuthnRegistrationUseCase
    private let deleteSecurityKeyUseCase: DeleteSecurityKeyUseCase
    private let resetUserTwoFactorUseCase: ResetUserTwoFactorUseCase
    private let getAuditEventsUseCase: GetAuditEventsUseCase
    private let observeWebhooksUseCase: ObserveWebhooksUseCase
    private let refreshWebhooksUseCase: RefreshWebhooksUseCase
    private let createWebhookUseCase: CreateWebhookUseCase
    private let updateWebhookUseCase: UpdateWebhookUseCase
    private let deleteWebhookUseCase: DeleteWebhookUseCase
    private let testWebhookUseCase: TestWebhookUseCase
    private let getStorageStatsUseCase: GetStorageStatsUseCase
    private let runStorageCleanupUseCase: RunStorageCleanupUseCase
    private let observeApiTokensUseCase: ObserveApiTokensUseCase
    private let refreshApiTokensUseCase: RefreshApiTokensUseCase
    private let createApiTokenUseCase: CreateApiTokenUseCase
    private let deleteApiTokenUseCase: DeleteApiTokenUseCase
    private let securityKeyProvider: any SecurityKeyProvider
    private let themePreferenceStore: any ThemePreferenceStore
    private let platformActions: any PlatformActions

    private let eventBroadcaster = EventBroadcaster<SettingsUiEvent>()
    private let observationTasks = ObservationTaskBag()

    private var refreshRootsTask: Task<Void, Never>?
    private var refreshUsersTask: Task<Void, Never>?
    private var refreshAuditTask: Task<Void, Never>?
    private var pullToRefreshTask: Task<Void, Never>?
    private var pullToRefreshGeneration: Int64 = 0
    private var loadedAdminData = false

    public init(
        observeRootFoldersUseCase: ObserveRootFoldersUseCase,
        getRootFoldersUseCase: GetRootFoldersUseCase,
        addRootFolderUseCase: AddRootFolderUseCase,
        updateRootFolderUseCase: UpdateRootFolderUseCase,
        deleteRootFolderUseCase: DeleteRootFolderUseCase,
        logoutUseCase: LogoutUseCase,
        observeCurrentUserUseCase: ObserveCurrentUserUseCase,
        refreshCurrentUserUseCase: RefreshCurrentUserUseCase,
        changePasswordUseCase: ChangePasswordUseCase,
        getSessionsUseCase: GetSessionsUseCase,
        revokeSessionUseCase: RevokeSessionUseCase,
        revokeOtherSessionsUseCase: RevokeOtherSessionsUseCase,
        observeUsersUseCase: ObserveUsersUseCase,
        getUsersUseCase: GetUsersUseCase,
        createUserUseCase: CreateUserUseCase,
        updateUserUseCase: UpdateUserUseCase,
        resetUserPasswordUseCase: ResetUserPasswordUseCase,
        deleteUserUseCase: DeleteUserUseCase,
        observeInvitesUseCase: ObserveInvitesUseCase,
        getInvitesUseCase: GetInvitesUseCase,
        createInviteUseCase: CreateInviteUseCase,
        deleteInviteUseCase: DeleteInviteUseCase,
        observeTwoFactorStatusUseCase: ObserveTwoFactorStatusUseCase,
        getTwoFactorStatusUseCase: GetTwoFactorStatusUseCase,
        observeSecurityPolicyUseCase: ObserveSecurityPolicyUseCase,
        getSecurityPolicyUseCase: GetSecurityPolicyUseCase,
        updateSecurityPolicyUseCase: UpdateSecurityPolicyUseCase,
        setupTotpUseCase: SetupTotpUseCase,
        confirmTotpUseCase: ConfirmTotpUseCase,
        disableTotpUseCase: DisableTotpUseCase,
        regenerateRecoveryCodesUseCase: RegenerateRecoveryCodesUseCase,
        startWebAuthnRegistrationUseCase: StartWebAuthnRegistrationUseCase,
        finishWebAuthnRegistrationUseCase: FinishWebAuthnRegistrationUseCase,
        deleteSecurityKeyUseCase: DeleteSecurityKeyUseCase,
        resetUserTwoFactorUseCase: ResetUserTwoFactorUseCase,
        getAuditEventsUseCase: GetAuditEventsUseCase,
        observeWebhooksUseCase: ObserveWebhooksUseCase,
        refreshWebhooksUseCase: RefreshWebhooksUseCase,
        createWebhookUseCase: CreateWebhookUseCase,
        updateWebhookUseCase: UpdateWebhookUseCase,
        deleteWebhookUseCase: DeleteWebhookUseCase,
        testWebhookUseCase: TestWebhookUseCase,
        getStorageStatsUseCase: GetStorageStatsUseCase,
        runStorageCleanupUseCase: RunStorageCleanupUseCase,
        observeApiTokensUseCase: ObserveApiTokensUseCase,
        refreshApiTokensUseCase: RefreshApiTokensUseCase,
        createApiTokenUseCase: CreateApiTokenUseCase,
        deleteApiTokenUseCase: DeleteApiTokenUseCase,
        securityKeyProvider: any SecurityKeyProvider,
        themePreferenceStore: any ThemePreferenceStore,
        platformActions: any PlatformActions
    ) {
        self.observeRootFoldersUseCase = observeRootFoldersUseCase
        self.getRootFoldersUseCase = getRootFoldersUseCase
        self.addRootFolderUseCase = addRootFolderUseCase
        self.updateRootFolderUseCase = updateRootFolderUseCase
        self.deleteRootFolderUseCase = deleteRootFolderUseCase
        self.logoutUseCase = logoutUseCase
        self.observeCurrentUserUseCase = observeCurrentUserUseCase
        self.refreshCurrentUserUseCase = refreshCurrentUserUseCase
        self.changePasswordUseCase = changePasswordUseCase
        self.getSessionsUseCase = getSessionsUseCase
        self.revokeSessionUseCase = revokeSessionUseCase
        self.revokeOtherSessionsUseCase = revokeOtherSessionsUseCase
        self.observeUsersUseCase = observeUsersUseCase
        self.getUsersUseCase = getUsersUseCase
        self.createUserUseCase = createUserUseCase
        self.updateUserUseCase = updateUserUseCase
        self.resetUserPasswordUseCase = resetUserPasswordUseCase
        self.deleteUserUseCase = deleteUserUseCase
        self.observeInvitesUseCase = observeInvitesUseCase
        self.getInvitesUseCase = getInvitesUseCase
        self.createInviteUseCase = createInviteUseCase
        self.deleteInviteUseCase = deleteInviteUseCase
        self.observeTwoFactorStatusUseCase = observeTwoFactorStatusUseCase
        self.getTwoFactorStatusUseCase = getTwoFactorStatusUseCase
        self.observeSecurityPolicyUseCase = observeSecurityPolicyUseCase
        self.getSecurityPolicyUseCase = getSecurityPolicyUseCase
        self.updateSecurityPolicyUseCase = updateSecurityPolicyUseCase
        self.setupTotpUseCase = setupTotpUseCase
        self.confirmTotpUseCase = confirmTotpUseCase
        self.disableTotpUseCase = disableTotpUseCase
        self.regenerateRecoveryCodesUseCase = regenerateRecoveryCodesUseCase
        self.startWebAuthnRegistrationUseCase = startWebAuthnRegistrationUseCase
        self.finishWebAuthnRegistrationUseCase = finishWebAuthnRegistrationUseCase
        self.deleteSecurityKeyUseCase = deleteSecurityKeyUseCase
        self.resetUserTwoFactorUseCase = resetUserTwoFactorUseCase
        self.getAuditEventsUseCase = getAuditEventsUseCase
        self.observeWebhooksUseCase = observeWebhooksUseCase
        self.refreshWebhooksUseCase = refreshWebhooksUseCase
        self.createWebhookUseCase = createWebhookUseCase
        self.updateWebhookUseCase = updateWebhookUseCase
        self.deleteWebhookUseCase = deleteWebhookUseCase
        self.testWebhookUseCase = testWebhookUseCase
        self.getStorageStatsUseCase = getStorageStatsUseCase
        self.runStorageCleanupUseCase = runStorageCleanupUseCase
        self.observeApiTokensUseCase = observeApiTokensUseCase
        self.refreshApiTokensUseCase = refreshApiTokensUseCase
        self.createApiTokenUseCase = createApiTokenUseCase
        self.deleteApiTokenUseCase = deleteApiTokenUseCase
        self.securityKeyProvider = securityKeyProvider
        self.themePreferenceStore = themePreferenceStore
        self.platformActions = platformActions

        self.state = SettingsUiState(
            themeMode: themePreferenceStore.currentThemeMode,
            currentUser: observeCurrentUserUseCase.currentValue,
            twoFactorStatus: observeTwoFactorStatusUseCase.currentValue,
            isSecurityKeySupported: securityKeyProvider.isSupported,
            securityPolicy: observeSecurityPolicyUseCase.currentValue,
            apiTokens: observeApiTokensUseCase.currentValue,
            rootFolders: observeRootFoldersUseCase.currentValue,
            users: observeUsersUseCase.currentValue,
            invites: observeInvitesUseCase.currentValue,
            webhooks: observeWebhooksUseCase.currentValue
        )

        startObserving()
    }

    deinit {
        observationTasks.cancelAll()
        eventBroadcaster.finish()
    }

    public func stopObserving() {
        observationTasks.cancelAll()
        refreshRootsTask?.cancel()
        refreshUsersTask?.cancel()
        refreshAuditTask?.cancel()
        pullToRefreshTask?.cancel()
    }

    private func startObserving() {
        let themeTask = Task { [weak self] in
            guard let self else { return }
            for await mode in self.themePreferenceStore.observeThemeMode() {
                guard !Task.isCancelled else { break }
                self.state.themeMode = mode
            }
        }
        observationTasks.store(themeTask)

        let userTask = Task { [weak self] in
            guard let self else { return }
            for await user in self.observeCurrentUserUseCase() {
                guard !Task.isCancelled else { break }
                self.state.currentUser = user
                self.handleCurrentUserChanged(user)
            }
        }
        observationTasks.store(userTask)

        let rootsTask = Task { [weak self] in
            guard let self else { return }
            for await roots in self.observeRootFoldersUseCase() {
                guard !Task.isCancelled else { break }
                self.state.rootFolders = roots
            }
        }
        observationTasks.store(rootsTask)

        let usersTask = Task { [weak self] in
            guard let self else { return }
            for await users in self.observeUsersUseCase() {
                guard !Task.isCancelled else { break }
                self.state.users = users
            }
        }
        observationTasks.store(usersTask)

        let invitesTask = Task { [weak self] in
            guard let self else { return }
            for await invites in self.observeInvitesUseCase() {
                guard !Task.isCancelled else { break }
                self.state.invites = invites
            }
        }
        observationTasks.store(invitesTask)

        let twoFactorTask = Task { [weak self] in
            guard let self else { return }
            for await status in self.observeTwoFactorStatusUseCase() {
                guard !Task.isCancelled else { break }
                self.state.twoFactorStatus = status
            }
        }
        observationTasks.store(twoFactorTask)

        let policyTask = Task { [weak self] in
            guard let self else { return }
            for await policy in self.observeSecurityPolicyUseCase() {
                guard !Task.isCancelled else { break }
                self.state.securityPolicy = policy
            }
        }
        observationTasks.store(policyTask)

        let webhooksTask = Task { [weak self] in
            guard let self else { return }
            for await hooks in self.observeWebhooksUseCase() {
                guard !Task.isCancelled else { break }
                self.state.webhooks = hooks
            }
        }
        observationTasks.store(webhooksTask)

        let tokensTask = Task { [weak self] in
            guard let self else { return }
            for await tokens in self.observeApiTokensUseCase() {
                guard !Task.isCancelled else { break }
                self.state.apiTokens = tokens
            }
        }
        observationTasks.store(tokensTask)

        let initialUserRefresh = Task { [weak self] in
            guard let self else { return }
            _ = await self.refreshCurrentUserUseCase()
        }
        observationTasks.store(initialUserRefresh)

        refreshSessions()
        refreshTwoFactorStatus()
        refreshApiTokens()
    }

    private func handleCurrentUserChanged(_ user: CurrentUser?) {
        let isAdmin = user?.role == .admin
        let allowedSections = availableSettingsSections(isAdmin: isAdmin)
        if !allowedSections.contains(state.selectedSection) {
            state.selectedSection = .connection
        }
        state.isCompactDetailOpen = state.isCompactDetailOpen &&
            allowedSections.count > 1 &&
            allowedSections.contains(state.selectedSection)

        if !isAdmin {
            loadedAdminData = false
        } else if !loadedAdminData {
            loadedAdminData = true
            refreshRoots()
            refreshUsersAndInvites()
            refreshSecurityPolicy()
            refreshAuditEvents()
            refreshWebhooks()
            refreshStorageStats()
        }
    }

    public func setThemeMode(_ mode: ThemeMode) {
        themePreferenceStore.setThemeMode(mode)
    }

    public func selectSection(_ section: SettingsSection) {
        guard state.availableSections.contains(section) else { return }
        state.selectedSection = section
        state.isCompactDetailOpen = state.availableSections.count > 1
    }

    public func closeCompactDetail() {
        state.isCompactDetailOpen = false
    }

    public func refreshAll(fromPullToRefresh: Bool = false) {
        var tasks: [Task<Void, Never>] = [
            launchRefreshSessions(),
            launchRefreshTwoFactorStatus(),
            launchRefreshApiTokens(),
        ]
        if state.isAdmin {
            tasks.append(launchRefreshRoots())
            tasks.append(launchRefreshUsersAndInvites(silent: false))
            tasks.append(launchRefreshSecurityPolicy())
            tasks.append(launchRefreshAuditEvents())
            tasks.append(launchRefreshWebhooks())
            tasks.append(launchRefreshStorageStats())
        }
        if fromPullToRefresh {
            pullToRefreshGeneration += 1
            let generation = pullToRefreshGeneration
            pullToRefreshTask?.cancel()
            state.isPullToRefreshVisible = true
            let task = Task { [weak self] in
                for child in tasks {
                    await child.value
                }
                guard let self, self.pullToRefreshGeneration == generation else { return }
                self.state.isPullToRefreshVisible = false
            }
            pullToRefreshTask = task
            observationTasks.store(task)
        }
    }

    public func refreshTwoFactorStatus() {
        _ = launchRefreshTwoFactorStatus()
    }

    @discardableResult
    private func launchRefreshTwoFactorStatus() -> Task<Void, Never> {
        let task = Task { [weak self] in
            guard let self else { return }
            self.state.isLoadingTwoFactor = true
            _ = await self.getTwoFactorStatusUseCase()
            guard !Task.isCancelled else { return }
            self.state.isLoadingTwoFactor = false
        }
        observationTasks.store(task)
        return task
    }

    public func refreshSecurityPolicy() {
        _ = launchRefreshSecurityPolicy()
    }

    @discardableResult
    private func launchRefreshSecurityPolicy() -> Task<Void, Never> {
        let task = Task { [weak self] in
            guard let self else { return }
            _ = await self.getSecurityPolicyUseCase()
        }
        observationTasks.store(task)
        return task
    }

    public func refreshRoots() {
        _ = launchRefreshRoots()
    }

    @discardableResult
    private func launchRefreshRoots() -> Task<Void, Never> {
        refreshRootsTask?.cancel()
        let task = Task { [weak self] in
            guard let self else { return }
            self.state.isLoadingRoots = true
            self.state.rootsError = nil
            let result = await self.getRootFoldersUseCase()
            guard !Task.isCancelled else { return }
            switch result {
            case .success:
                self.state.isLoadingRoots = false
                self.state.rootsError = nil
            case .error(let err):
                self.state.isLoadingRoots = false
                self.state.rootsError = err.toSettingsUiError()
            }
        }
        refreshRootsTask = task
        observationTasks.store(task)
        return task
    }

    public func refreshSessions() {
        _ = launchRefreshSessions()
    }

    @discardableResult
    private func launchRefreshSessions() -> Task<Void, Never> {
        let task = Task { [weak self] in
            guard let self else { return }
            self.state.isLoadingSessions = true
            let result = await self.getSessionsUseCase()
            guard !Task.isCancelled else { return }
            switch result {
            case .success(let sessions):
                self.state.isLoadingSessions = false
                self.state.sessions = sessions
            case .error:
                self.state.isLoadingSessions = false
            }
        }
        observationTasks.store(task)
        return task
    }

    public func refreshUsersAndInvites(silent: Bool = false) {
        _ = launchRefreshUsersAndInvites(silent: silent)
    }

    @discardableResult
    private func launchRefreshUsersAndInvites(silent: Bool = false) -> Task<Void, Never> {
        refreshUsersTask?.cancel()
        let task = Task { [weak self] in
            guard let self else { return }
            if !silent {
                self.state.isLoadingUsers = true
            }
            _ = await self.getUsersUseCase()
            _ = await self.getInvitesUseCase()
            guard !Task.isCancelled else { return }
            if !silent {
                self.state.isLoadingUsers = false
            }
        }
        refreshUsersTask = task
        observationTasks.store(task)
        return task
    }

    public func openChangePassword() {
        state.isChangePasswordOpen = true
    }

    public func dismissChangePassword() {
        guard !state.isChangingPassword else { return }
        state.isChangePasswordOpen = false
    }

    public func submitChangePassword(currentPassword: String, newPassword: String, confirmPassword: String) {
        guard !state.isChangingPassword else { return }
        if newPassword != confirmPassword {
            eventBroadcaster.emit(.error(UiError(key: .passwordMismatch)))
            return
        }
        state.isChangingPassword = true
        let task = Task { [weak self] in
            guard let self else { return }
            let result = await self.changePasswordUseCase(currentPassword: currentPassword, newPassword: newPassword)
            guard !Task.isCancelled else { return }
            switch result {
            case .success:
                self.state.isChangingPassword = false
                self.state.isChangePasswordOpen = false
                self.eventBroadcaster.emit(.passwordChanged)
                self.refreshSessions()
            case .error(let err):
                self.state.isChangingPassword = false
                self.eventBroadcaster.emit(.error(err.toSettingsUiError()))
            }
        }
        observationTasks.store(task)
    }

    public func revokeSession(sessionId: String) {
        guard !state.revokingSessionIds.contains(sessionId) else { return }
        state.revokingSessionIds.insert(sessionId)
        let task = Task { [weak self] in
            guard let self else { return }
            let result = await self.revokeSessionUseCase(sessionId: sessionId)
            guard !Task.isCancelled else { return }
            self.state.revokingSessionIds.remove(sessionId)
            switch result {
            case .success:
                self.state.sessions.removeAll { $0.id == sessionId }
                self.eventBroadcaster.emit(.sessionRevoked)
            case .error(let err):
                self.eventBroadcaster.emit(.error(err.toSettingsUiError()))
            }
        }
        observationTasks.store(task)
    }

    public func revokeOtherSessions() {
        guard !state.isRevokingOtherSessions else { return }
        state.isRevokingOtherSessions = true
        let task = Task { [weak self] in
            guard let self else { return }
            let result = await self.revokeOtherSessionsUseCase()
            guard !Task.isCancelled else { return }
            self.state.isRevokingOtherSessions = false
            switch result {
            case .success:
                self.state.sessions = self.state.sessions.filter(\.isCurrent)
                self.eventBroadcaster.emit(.otherSessionsRevoked)
            case .error(let err):
                self.eventBroadcaster.emit(.error(err.toSettingsUiError()))
            }
        }
        observationTasks.store(task)
    }

    // MARK: - Two-Factor Authentication

    public func openTotpSetup() {
        guard !state.isSubmittingTwoFactor else { return }
        state.isSubmittingTwoFactor = true
        let task = Task { [weak self] in
            guard let self else { return }
            let result = await self.setupTotpUseCase()
            guard !Task.isCancelled else { return }
            self.state.isSubmittingTwoFactor = false
            switch result {
            case .success(let data):
                self.state.pendingTotpSetup = data
            case .error(let err):
                self.eventBroadcaster.emit(.error(err.toSettingsUiError()))
            }
        }
        observationTasks.store(task)
    }

    public func dismissTotpSetup() {
        guard !state.isSubmittingTwoFactor else { return }
        state.pendingTotpSetup = nil
    }

    public func confirmTotpSetup(code: String) {
        guard !state.isSubmittingTwoFactor else { return }
        state.isSubmittingTwoFactor = true
        let task = Task { [weak self] in
            guard let self else { return }
            let result = await self.confirmTotpUseCase(code: code)
            guard !Task.isCancelled else { return }
            switch result {
            case .success(let recoveryCodes):
                self.state.isSubmittingTwoFactor = false
                self.state.pendingTotpSetup = nil
                self.state.generatedRecoveryCodes = recoveryCodes.isEmpty ? nil : recoveryCodes
                _ = await self.getTwoFactorStatusUseCase()
                _ = await self.refreshCurrentUserUseCase()
                self.eventBroadcaster.emit(.totpEnabled)
            case .error(let err):
                self.state.isSubmittingTwoFactor = false
                self.eventBroadcaster.emit(.error(err.toSettingsUiError()))
            }
        }
        observationTasks.store(task)
    }

    public func copyTotpSecret(_ secret: String) {
        platformActions.copyToClipboard(secret)
        eventBroadcaster.emit(.totpSecretCopied)
    }

    public func openDisableTotp() {
        state.isDisableTotpOpen = true
    }

    public func dismissDisableTotp() {
        guard !state.isSubmittingTwoFactor else { return }
        state.isDisableTotpOpen = false
    }

    public func submitDisableTotp(currentPassword: String) {
        guard !state.isSubmittingTwoFactor else { return }
        state.isSubmittingTwoFactor = true
        let task = Task { [weak self] in
            guard let self else { return }
            let result = await self.disableTotpUseCase(currentPassword: currentPassword)
            guard !Task.isCancelled else { return }
            switch result {
            case .success:
                self.state.isSubmittingTwoFactor = false
                self.state.isDisableTotpOpen = false
                _ = await self.getTwoFactorStatusUseCase()
                _ = await self.refreshCurrentUserUseCase()
                self.eventBroadcaster.emit(.totpDisabled)
            case .error(let err):
                self.state.isSubmittingTwoFactor = false
                self.eventBroadcaster.emit(.error(err.toSettingsUiError()))
            }
        }
        observationTasks.store(task)
    }

    public func openRegenerateRecoveryCodes() {
        state.isRegenerateRecoveryOpen = true
    }

    public func dismissRegenerateRecoveryCodes() {
        guard !state.isSubmittingTwoFactor else { return }
        state.isRegenerateRecoveryOpen = false
    }

    public func submitRegenerateRecoveryCodes(currentPassword: String) {
        guard !state.isSubmittingTwoFactor else { return }
        state.isSubmittingTwoFactor = true
        let task = Task { [weak self] in
            guard let self else { return }
            let result = await self.regenerateRecoveryCodesUseCase(currentPassword: currentPassword)
            guard !Task.isCancelled else { return }
            switch result {
            case .success(let codes):
                self.state.isSubmittingTwoFactor = false
                self.state.isRegenerateRecoveryOpen = false
                self.state.generatedRecoveryCodes = codes
                _ = await self.getTwoFactorStatusUseCase()
                _ = await self.refreshCurrentUserUseCase()
            case .error(let err):
                self.state.isSubmittingTwoFactor = false
                self.eventBroadcaster.emit(.error(err.toSettingsUiError()))
            }
        }
        observationTasks.store(task)
    }

    public func dismissGeneratedRecoveryCodes() {
        state.generatedRecoveryCodes = nil
    }

    public func copyRecoveryCodes(_ codes: [String]) {
        platformActions.copyToClipboard(codes.joined(separator: "\n"))
        eventBroadcaster.emit(.recoveryCodesCopied)
    }

    public func openAddSecurityKey() {
        state.isAddSecurityKeyOpen = true
    }

    public func dismissAddSecurityKey() {
        guard !state.isSubmittingTwoFactor else { return }
        state.isAddSecurityKeyOpen = false
    }

    public func submitAddSecurityKey(name: String) {
        guard !state.isSubmittingTwoFactor else { return }
        guard let normalizedName = TwoFactorValidation.normalizeSecurityKeyName(name) else {
            eventBroadcaster.emit(.error(UiError(key: .requiredFields)))
            return
        }
        state.isSubmittingTwoFactor = true
        let task = Task { [weak self] in
            guard let self else { return }
            let challenge: WebAuthnCreationChallenge
            switch await self.startWebAuthnRegistrationUseCase() {
            case .success(let c):
                challenge = c
            case .error(let err):
                self.failSecurityKeyRegistration(err)
                return
            }

            let credential: WebAuthnRegistrationResult
            switch await self.securityKeyProvider.createCredential(challenge: challenge) {
            case .success(let reg):
                credential = reg
            case .failure(let keyErr):
                self.failSecurityKeyRegistration(keyErr.toAppError())
                return
            }

            switch await self.finishWebAuthnRegistrationUseCase(
                challengeId: challenge.challengeId,
                name: normalizedName,
                credentialId: credential.credentialId,
                clientDataJson: credential.clientDataJson,
                attestationObject: credential.attestationObject,
                transports: credential.transports
            ) {
            case .success(let result):
                self.state.isSubmittingTwoFactor = false
                self.state.isAddSecurityKeyOpen = false
                self.state.generatedRecoveryCodes = result.recoveryCodes.isEmpty ? nil : result.recoveryCodes
                _ = await self.getTwoFactorStatusUseCase()
                _ = await self.refreshCurrentUserUseCase()
                self.eventBroadcaster.emit(.securityKeyAdded)
            case .error(let err):
                self.failSecurityKeyRegistration(err)
            }
        }
        observationTasks.store(task)
    }

    private func failSecurityKeyRegistration(_ error: AppError) {
        state.isSubmittingTwoFactor = false
        eventBroadcaster.emit(.error(error.toSettingsUiError()))
    }

    public func deleteSecurityKey(id: String) {
        guard !state.deletingSecurityKeyIds.contains(id) else { return }
        state.deletingSecurityKeyIds.insert(id)
        let task = Task { [weak self] in
            guard let self else { return }
            let result = await self.deleteSecurityKeyUseCase(id: id)
            guard !Task.isCancelled else { return }
            self.state.deletingSecurityKeyIds.remove(id)
            switch result {
            case .success:
                _ = await self.getTwoFactorStatusUseCase()
                _ = await self.refreshCurrentUserUseCase()
                self.eventBroadcaster.emit(.securityKeyDeleted)
            case .error(let err):
                self.eventBroadcaster.emit(.error(err.toSettingsUiError()))
            }
        }
        observationTasks.store(task)
    }

    public func toggleGlobalRequireTwoFactor(_ enabled: Bool) {
        guard !state.isUpdatingSecurityPolicy else { return }
        state.isUpdatingSecurityPolicy = true
        let task = Task { [weak self] in
            guard let self else { return }
            let result = await self.updateSecurityPolicyUseCase(requireTwoFactorGlobal: enabled)
            guard !Task.isCancelled else { return }
            self.state.isUpdatingSecurityPolicy = false
            switch result {
            case .success:
                _ = await self.getTwoFactorStatusUseCase()
                _ = await self.refreshCurrentUserUseCase()
                self.eventBroadcaster.emit(.securityPolicyUpdated)
            case .error(let err):
                self.eventBroadcaster.emit(.error(err.toSettingsUiError()))
            }
        }
        observationTasks.store(task)
    }

    // MARK: - Admin User Management

    public func openCreateUser() {
        state.isCreateUserOpen = true
    }

    public func dismissCreateUser() {
        guard !state.isSubmittingUserAction else { return }
        state.isCreateUserOpen = false
    }

    public func submitCreateUser(
        username: String,
        password: String,
        role: UserRole,
        permissions: [UserRootPermission],
        requireTwoFactor: Bool = false
    ) {
        guard !state.isSubmittingUserAction else { return }
        state.isSubmittingUserAction = true
        let task = Task { [weak self] in
            guard let self else { return }
            let result = await self.createUserUseCase(
                username: username,
                password: password,
                role: role,
                rootPermissions: permissions,
                requireTwoFactor: requireTwoFactor
            )
            guard !Task.isCancelled else { return }
            self.state.isSubmittingUserAction = false
            switch result {
            case .success:
                self.state.isCreateUserOpen = false
                self.eventBroadcaster.emit(.userCreated)
            case .error(let err):
                self.eventBroadcaster.emit(.error(err.toSettingsUiError()))
            }
        }
        observationTasks.store(task)
    }

    public func openEditUser(_ user: UserAccount) {
        state.editingUser = user
    }

    public func dismissEditUser() {
        guard !state.isSubmittingUserAction else { return }
        state.editingUser = nil
    }

    public func submitEditUser(
        userId: String,
        role: UserRole,
        isActive: Bool,
        permissions: [UserRootPermission],
        requireTwoFactor: Bool? = nil
    ) {
        guard !state.isSubmittingUserAction else { return }
        state.isSubmittingUserAction = true
        let task = Task { [weak self] in
            guard let self else { return }
            let result = await self.updateUserUseCase(
                id: userId,
                role: role,
                isActive: isActive,
                rootPermissions: permissions,
                requireTwoFactor: requireTwoFactor
            )
            guard !Task.isCancelled else { return }
            self.state.isSubmittingUserAction = false
            switch result {
            case .success:
                self.state.editingUser = nil
                self.eventBroadcaster.emit(.userUpdated)
            case .error(let err):
                self.eventBroadcaster.emit(.error(err.toSettingsUiError()))
            }
        }
        observationTasks.store(task)
    }

    public func openResetPassword(for user: UserAccount) {
        state.resetPasswordUser = user
    }

    public func dismissResetPassword() {
        guard !state.isSubmittingUserAction else { return }
        state.resetPasswordUser = nil
    }

    public func submitResetPassword(userId: String, newPassword: String) {
        guard !state.isSubmittingUserAction else { return }
        state.isSubmittingUserAction = true
        let task = Task { [weak self] in
            guard let self else { return }
            let result = await self.resetUserPasswordUseCase(id: userId, newPassword: newPassword)
            guard !Task.isCancelled else { return }
            self.state.isSubmittingUserAction = false
            switch result {
            case .success:
                self.state.resetPasswordUser = nil
                self.eventBroadcaster.emit(.userPasswordReset)
            case .error(let err):
                self.eventBroadcaster.emit(.error(err.toSettingsUiError()))
            }
        }
        observationTasks.store(task)
    }

    public func requestResetUserTwoFactor(_ user: UserAccount) {
        state.pendingResetTwoFactorUser = user
    }

    public func dismissResetUserTwoFactor() {
        guard !state.isSubmittingUserAction else { return }
        state.pendingResetTwoFactorUser = nil
    }

    public func confirmResetUserTwoFactor() {
        guard let target = state.pendingResetTwoFactorUser, !state.isSubmittingUserAction else { return }
        state.isSubmittingUserAction = true
        state.pendingResetTwoFactorUser = nil
        let task = Task { [weak self] in
            guard let self else { return }
            let result = await self.resetUserTwoFactorUseCase(id: target.id)
            guard !Task.isCancelled else { return }
            self.state.isSubmittingUserAction = false
            switch result {
            case .success:
                self.eventBroadcaster.emit(.userTwoFactorReset)
            case .error(let err):
                self.eventBroadcaster.emit(.error(err.toSettingsUiError()))
            }
        }
        observationTasks.store(task)
    }

    public func requestDeleteUser(_ user: UserAccount) {
        state.pendingDeleteUser = user
    }

    public func dismissDeleteUser() {
        guard !state.isSubmittingUserAction else { return }
        state.pendingDeleteUser = nil
    }

    public func confirmDeleteUser() {
        guard let target = state.pendingDeleteUser, !state.isSubmittingUserAction else { return }
        state.isSubmittingUserAction = true
        state.pendingDeleteUser = nil
        let task = Task { [weak self] in
            guard let self else { return }
            let result = await self.deleteUserUseCase(id: target.id)
            guard !Task.isCancelled else { return }
            self.state.isSubmittingUserAction = false
            switch result {
            case .success:
                self.eventBroadcaster.emit(.userDeleted)
            case .error(let err):
                self.eventBroadcaster.emit(.error(err.toSettingsUiError()))
            }
        }
        observationTasks.store(task)
    }

    // MARK: - Admin Invitations

    public func openCreateInvite() {
        state.isCreateInviteOpen = true
    }

    public func dismissCreateInvite() {
        guard !state.isSubmittingUserAction else { return }
        state.isCreateInviteOpen = false
    }

    public func submitCreateInvite(
        role: UserRole,
        permissions: [UserRootPermission],
        expiresInSeconds: Int64
    ) {
        guard !state.isSubmittingUserAction else { return }
        state.isSubmittingUserAction = true
        let task = Task { [weak self] in
            guard let self else { return }
            let result = await self.createInviteUseCase(
                role: role,
                rootPermissions: permissions,
                expiresInSeconds: expiresInSeconds
            )
            guard !Task.isCancelled else { return }
            self.state.isSubmittingUserAction = false
            switch result {
            case .success(let created):
                self.state.isCreateInviteOpen = false
                self.state.createdInvite = created
            case .error(let err):
                self.eventBroadcaster.emit(.error(err.toSettingsUiError()))
            }
        }
        observationTasks.store(task)
    }

    public func dismissCreatedInvite() {
        state.createdInvite = nil
    }

    public func buildInviteLink(token: String) -> String {
        platformActions.buildInviteUrl(token: token)
    }

    public func copyInviteLink(token: String) {
        platformActions.copyToClipboard(platformActions.buildInviteUrl(token: token))
        eventBroadcaster.emit(.inviteCopied)
    }

    public func shareInviteLink(token: String, title: String) {
        let url = platformActions.buildInviteUrl(token: token)
        let task = Task { [weak self] in
            guard let self else { return }
            _ = await self.platformActions.shareLink(url: url, title: title)
            self.eventBroadcaster.emit(.inviteCopied)
        }
        observationTasks.store(task)
    }

    public func revokeInvite(id: String) {
        let task = Task { [weak self] in
            guard let self else { return }
            let result = await self.deleteInviteUseCase(id: id)
            guard !Task.isCancelled else { return }
            switch result {
            case .success:
                self.eventBroadcaster.emit(.inviteRevoked)
            case .error(let err):
                self.eventBroadcaster.emit(.error(err.toSettingsUiError()))
            }
        }
        observationTasks.store(task)
    }

    // MARK: - Root Folders

    public func onNewRootNameChange(_ name: String) {
        state.newRootName = name
        state.rootsError = nil
    }

    public func onNewRootPathChange(_ path: String) {
        state.newRootPath = path
        state.rootsError = nil
    }

    public func onNewRootReadOnlyChange(_ readOnly: Bool) {
        state.newRootReadOnly = readOnly
        state.rootsError = nil
    }

    public func addRoot() {
        guard !state.isSubmittingRoot else { return }
        let trimmedName = state.newRootName.trimmingCharacters(in: .whitespacesAndNewlines)
        let name: String? = trimmedName.isEmpty ? nil : trimmedName
        let path = state.newRootPath
        let isReadOnly = state.newRootReadOnly

        state.isSubmittingRoot = true
        state.rootsError = nil

        let task = Task { [weak self] in
            guard let self else { return }
            let result = await self.addRootFolderUseCase(name: name, path: path, isReadOnly: isReadOnly)
            guard !Task.isCancelled else { return }
            switch result {
            case .success:
                self.state.isSubmittingRoot = false
                self.state.newRootName = ""
                self.state.newRootPath = ""
                self.state.newRootReadOnly = false
                self.state.rootsError = nil
                self.eventBroadcaster.emit(.rootAdded)
            case .error(let err):
                self.state.isSubmittingRoot = false
                self.state.rootsError = err.toSettingsUiError()
            }
        }
        observationTasks.store(task)
    }

    public func toggleRootReadOnly(_ root: RootFolder) {
        guard !root.isStatic, !root.isOsReadOnly, let id = root.id else { return }
        guard !state.updatingRootIds.contains(id), !state.deletingRootIds.contains(id) else { return }

        state.updatingRootIds.insert(id)
        let task = Task { [weak self] in
            guard let self else { return }
            let result = await self.updateRootFolderUseCase(id: id, isReadOnly: !root.isReadOnly)
            guard !Task.isCancelled else { return }
            self.state.updatingRootIds.remove(id)
            switch result {
            case .success:
                self.eventBroadcaster.emit(.rootUpdated)
            case .error(let err):
                self.eventBroadcaster.emit(.error(err.toSettingsUiError()))
            }
        }
        observationTasks.store(task)
    }

    public func requestDeleteRoot(_ root: RootFolder) {
        guard !root.isStatic, root.id != nil else { return }
        state.pendingDeleteRoot = root
    }

    public func dismissDeleteRoot() {
        state.pendingDeleteRoot = nil
    }

    public func confirmDeleteRoot() {
        guard let target = state.pendingDeleteRoot, let id = target.id else { return }
        guard !state.deletingRootIds.contains(id) else { return }

        state.pendingDeleteRoot = nil
        state.deletingRootIds.insert(id)

        let task = Task { [weak self] in
            guard let self else { return }
            let result = await self.deleteRootFolderUseCase(id: id)
            guard !Task.isCancelled else { return }
            self.state.deletingRootIds.remove(id)
            switch result {
            case .success:
                self.eventBroadcaster.emit(.rootDeleted)
            case .error(let err):
                self.eventBroadcaster.emit(.error(err.toSettingsUiError()))
            }
        }
        observationTasks.store(task)
    }

    // MARK: - Admin Audit Log

    public func selectAuditEventTypeFilter(_ eventType: String?) {
        guard state.auditEventTypeFilter != eventType else { return }
        state.auditEventTypeFilter = eventType
        refreshAuditEvents()
    }

    public func refreshAuditEvents() {
        _ = launchRefreshAuditEvents()
    }

    @discardableResult
    private func launchRefreshAuditEvents() -> Task<Void, Never> {
        refreshAuditTask?.cancel()
        let eventType = state.auditEventTypeFilter
        let task = Task { [weak self] in
            guard let self else { return }
            self.state.isLoadingAudit = true
            self.state.auditError = nil
            let result = await self.getAuditEventsUseCase(
                eventType: eventType,
                limit: Self.auditPageSize,
                cursor: nil
            )
            guard !Task.isCancelled else { return }
            switch result {
            case .success(let page):
                self.state.isLoadingAudit = false
                self.state.auditEvents = page.events
                self.state.auditNextCursor = page.nextCursor
                self.state.auditError = nil
            case .error(let err):
                self.state.isLoadingAudit = false
                self.state.auditError = err.toSettingsUiError()
            }
        }
        refreshAuditTask = task
        observationTasks.store(task)
        return task
    }

    public func loadMoreAuditEvents() {
        guard let cursor = state.auditNextCursor,
              !state.isLoadingAudit,
              !state.isLoadingMoreAudit else { return }

        state.isLoadingMoreAudit = true
        let filter = state.auditEventTypeFilter

        let task = Task { [weak self] in
            guard let self else { return }
            let result = await self.getAuditEventsUseCase(
                eventType: filter,
                limit: Self.auditPageSize,
                cursor: cursor
            )
            guard !Task.isCancelled else { return }
            switch result {
            case .success(let page):
                let existingIds = Set(self.state.auditEvents.map(\.id))
                let merged = self.state.auditEvents + page.events.filter { !existingIds.contains($0.id) }
                self.state.isLoadingMoreAudit = false
                self.state.auditEvents = merged
                self.state.auditNextCursor = page.nextCursor
                self.state.auditError = nil
            case .error(let err):
                self.state.isLoadingMoreAudit = false
                self.eventBroadcaster.emit(.error(err.toSettingsUiError()))
            }
        }
        observationTasks.store(task)
    }

    // MARK: - Admin Webhooks

    public func refreshWebhooks() {
        _ = launchRefreshWebhooks()
    }

    @discardableResult
    private func launchRefreshWebhooks() -> Task<Void, Never> {
        let task = Task { [weak self] in
            guard let self else { return }
            self.state.isLoadingWebhooks = true
            _ = await self.refreshWebhooksUseCase()
            guard !Task.isCancelled else { return }
            self.state.isLoadingWebhooks = false
        }
        observationTasks.store(task)
        return task
    }

    public func openCreateWebhook() {
        state.isWebhookDialogOpen = true
        state.editingWebhook = nil
    }

    public func openEditWebhook(_ webhook: Webhook) {
        state.isWebhookDialogOpen = true
        state.editingWebhook = webhook
    }

    public func dismissWebhookDialog() {
        guard !state.isSubmittingWebhook else { return }
        state.isWebhookDialogOpen = false
        state.editingWebhook = nil
    }

    public func submitWebhook(
        name: String,
        preset: WebhookPreset,
        url: String,
        secret: String,
        clearSecret: Bool,
        events: [String],
        isEnabled: Bool
    ) {
        guard !state.isSubmittingWebhook else { return }
        let editing = state.editingWebhook
        state.isSubmittingWebhook = true

        let trimmedSecret = secret.trimmingCharacters(in: .whitespacesAndNewlines)
        let normalizedSecret: String? = trimmedSecret.isEmpty ? nil : secret

        let task = Task { [weak self] in
            guard let self else { return }
            if let editing {
                let result = await self.updateWebhookUseCase(
                    UpdateWebhookParams(
                        id: editing.id,
                        name: name,
                        preset: preset,
                        url: url,
                        secret: clearSecret ? nil : normalizedSecret,
                        clearSecret: clearSecret,
                        events: events,
                        isEnabled: isEnabled
                    )
                )
                guard !Task.isCancelled else { return }
                self.state.isSubmittingWebhook = false
                switch result {
                case .success:
                    self.state.isWebhookDialogOpen = false
                    self.state.editingWebhook = nil
                    self.eventBroadcaster.emit(.webhookUpdated)
                case .error(let err):
                    self.eventBroadcaster.emit(.error(err.toSettingsUiError()))
                }
            } else {
                let result = await self.createWebhookUseCase(
                    CreateWebhookParams(
                        name: name,
                        preset: preset,
                        url: url,
                        secret: normalizedSecret,
                        events: events,
                        isEnabled: isEnabled
                    )
                )
                guard !Task.isCancelled else { return }
                self.state.isSubmittingWebhook = false
                switch result {
                case .success:
                    self.state.isWebhookDialogOpen = false
                    self.state.editingWebhook = nil
                    self.eventBroadcaster.emit(.webhookCreated)
                case .error(let err):
                    self.eventBroadcaster.emit(.error(err.toSettingsUiError()))
                }
            }
        }
        observationTasks.store(task)
    }

    public func toggleWebhookEnabled(_ webhook: Webhook) {
        guard !state.togglingWebhookIds.contains(webhook.id) else { return }
        state.togglingWebhookIds.insert(webhook.id)

        let task = Task { [weak self] in
            guard let self else { return }
            let result = await self.updateWebhookUseCase(
                UpdateWebhookParams(id: webhook.id, isEnabled: !webhook.isEnabled)
            )
            guard !Task.isCancelled else { return }
            self.state.togglingWebhookIds.remove(webhook.id)
            switch result {
            case .success:
                self.eventBroadcaster.emit(.webhookUpdated)
            case .error(let err):
                self.eventBroadcaster.emit(.error(err.toSettingsUiError()))
            }
        }
        observationTasks.store(task)
    }

    public func testWebhook(_ webhook: Webhook) {
        guard !state.testingWebhookIds.contains(webhook.id) else { return }
        state.testingWebhookIds.insert(webhook.id)

        let task = Task { [weak self] in
            guard let self else { return }
            let result = await self.testWebhookUseCase(id: webhook.id)
            guard !Task.isCancelled else { return }
            self.state.testingWebhookIds.remove(webhook.id)
            switch result {
            case .success(let testResult):
                if testResult.ok {
                    self.eventBroadcaster.emit(.webhookTestSucceeded(statusCode: testResult.statusCode))
                } else {
                    self.eventBroadcaster.emit(.webhookTestFailed(statusCode: testResult.statusCode, errorMessage: testResult.error))
                }
                _ = await self.refreshWebhooksUseCase()
            case .error(let err):
                self.eventBroadcaster.emit(.error(err.toSettingsUiError()))
            }
        }
        observationTasks.store(task)
    }

    public func requestDeleteWebhook(_ webhook: Webhook) {
        state.pendingDeleteWebhook = webhook
    }

    public func dismissDeleteWebhook() {
        state.pendingDeleteWebhook = nil
    }

    public func confirmDeleteWebhook() {
        guard let target = state.pendingDeleteWebhook,
              !state.deletingWebhookIds.contains(target.id) else { return }

        state.pendingDeleteWebhook = nil
        state.deletingWebhookIds.insert(target.id)

        let task = Task { [weak self] in
            guard let self else { return }
            let result = await self.deleteWebhookUseCase(id: target.id)
            guard !Task.isCancelled else { return }
            self.state.deletingWebhookIds.remove(target.id)
            switch result {
            case .success:
                self.eventBroadcaster.emit(.webhookDeleted)
            case .error(let err):
                self.eventBroadcaster.emit(.error(err.toSettingsUiError()))
            }
        }
        observationTasks.store(task)
    }

    // MARK: - Admin Storage & Maintenance

    public func refreshStorageStats() {
        _ = launchRefreshStorageStats()
    }

    @discardableResult
    private func launchRefreshStorageStats() -> Task<Void, Never> {
        let task = Task { [weak self] in
            guard let self else { return }
            self.state.isLoadingStorage = true
            self.state.storageError = nil
            let result = await self.getStorageStatsUseCase()
            guard !Task.isCancelled else { return }
            switch result {
            case .success(let stats):
                self.state.isLoadingStorage = false
                self.state.storageStats = stats
                self.state.storageError = nil
            case .error(let err):
                self.state.isLoadingStorage = false
                self.state.storageError = err.toSettingsUiError()
            }
        }
        observationTasks.store(task)
        return task
    }

    public func setCleanupPurgeExpiredShares(_ checked: Bool) {
        state.cleanupPurgeExpiredShares = checked
    }

    public func setCleanupPurgeOrphanUploads(_ checked: Bool) {
        state.cleanupPurgeOrphanUploads = checked
    }

    public func setCleanupClearThumbnailCache(_ checked: Bool) {
        state.cleanupClearThumbnailCache = checked
    }

    public func requestStorageCleanup() {
        guard !state.isCleaningStorage else { return }
        guard state.cleanupPurgeExpiredShares ||
                state.cleanupPurgeOrphanUploads ||
                state.cleanupClearThumbnailCache else {
            return
        }
        state.isStorageCleanupConfirmOpen = true
    }

    public func dismissStorageCleanupConfirm() {
        guard !state.isCleaningStorage else { return }
        state.isStorageCleanupConfirmOpen = false
    }

    public func confirmStorageCleanup() {
        guard !state.isCleaningStorage else { return }
        let request = StorageCleanupRequest(
            purgeExpiredShares: state.cleanupPurgeExpiredShares,
            purgeOrphanUploads: state.cleanupPurgeOrphanUploads,
            clearThumbnailCache: state.cleanupClearThumbnailCache
        )
        state.isCleaningStorage = true
        state.isStorageCleanupConfirmOpen = false

        let task = Task { [weak self] in
            guard let self else { return }
            let result = await self.runStorageCleanupUseCase(request)
            guard !Task.isCancelled else { return }
            self.state.isCleaningStorage = false
            switch result {
            case .success(let cleanupResult):
                self.refreshStorageStats()
                self.eventBroadcaster.emit(
                    .storageCleaned(
                        freedBytes: cleanupResult.freedBytes,
                        removedItems: cleanupResult.removedItems
                    )
                )
            case .error(let err):
                self.eventBroadcaster.emit(.error(err.toSettingsUiError()))
            }
        }
        observationTasks.store(task)
    }

    // MARK: - Personal Access Tokens

    public func refreshApiTokens() {
        _ = launchRefreshApiTokens()
    }

    @discardableResult
    private func launchRefreshApiTokens() -> Task<Void, Never> {
        let task = Task { [weak self] in
            guard let self else { return }
            self.state.isLoadingApiTokens = true
            _ = await self.refreshApiTokensUseCase()
            guard !Task.isCancelled else { return }
            self.state.isLoadingApiTokens = false
        }
        observationTasks.store(task)
        return task
    }

    public func openCreateApiToken() {
        state.isCreateApiTokenOpen = true
    }

    public func dismissCreateApiToken() {
        guard !state.isSubmittingApiToken else { return }
        state.isCreateApiTokenOpen = false
    }

    public func submitCreateApiToken(
        name: String,
        scopes: [ApiTokenScope],
        expiresInSeconds: Int64?
    ) {
        guard !state.isSubmittingApiToken else { return }
        state.isSubmittingApiToken = true

        let task = Task { [weak self] in
            guard let self else { return }
            let result = await self.createApiTokenUseCase(
                name: name,
                scopes: scopes,
                expiresInSeconds: expiresInSeconds
            )
            guard !Task.isCancelled else { return }
            self.state.isSubmittingApiToken = false
            switch result {
            case .success(let created):
                self.state.isCreateApiTokenOpen = false
                self.state.createdApiToken = created
                self.eventBroadcaster.emit(.apiTokenCreated)
            case .error(let err):
                self.eventBroadcaster.emit(.error(err.toSettingsUiError()))
            }
        }
        observationTasks.store(task)
    }

    public func dismissCreatedApiToken() {
        state.createdApiToken = nil
    }

    public func copyApiTokenSecret(_ secret: String) {
        platformActions.copyToClipboard(secret)
        eventBroadcaster.emit(.apiTokenSecretCopied)
    }

    public func requestDeleteApiToken(_ token: ApiTokenInfo) {
        state.pendingDeleteApiToken = token
    }

    public func dismissDeleteApiToken() {
        state.pendingDeleteApiToken = nil
    }

    public func confirmDeleteApiToken() {
        guard let target = state.pendingDeleteApiToken,
              !state.deletingApiTokenIds.contains(target.id) else { return }

        state.pendingDeleteApiToken = nil
        state.deletingApiTokenIds.insert(target.id)

        let task = Task { [weak self] in
            guard let self else { return }
            let result = await self.deleteApiTokenUseCase(id: target.id)
            guard !Task.isCancelled else { return }
            self.state.deletingApiTokenIds.remove(target.id)
            switch result {
            case .success:
                self.eventBroadcaster.emit(.apiTokenRevoked)
            case .error(let err):
                self.eventBroadcaster.emit(.error(err.toSettingsUiError()))
            }
        }
        observationTasks.store(task)
    }

    // MARK: - Logout

    public func requestLogout() {
        state.isLogoutConfirmOpen = true
    }

    public func dismissLogout() {
        guard !state.isLoggingOut else { return }
        state.isLogoutConfirmOpen = false
    }

    public func confirmLogout() {
        guard !state.isLoggingOut else { return }
        state.isLoggingOut = true
        let task = Task { [weak self] in
            guard let self else { return }
            let result = await self.logoutUseCase()
            guard !Task.isCancelled else { return }
            self.state.isLoggingOut = false
            self.state.isLogoutConfirmOpen = false
            if case .error(let err) = result {
                self.eventBroadcaster.emit(.error(err.toSettingsUiError()))
            }
        }
        observationTasks.store(task)
    }
}
