import Foundation
import PasserelleDomain

public final class DemoAuthRepository: AuthRepository, Sendable {
    private let store: DemoDataStore

    public init(store: DemoDataStore) {
        self.store = store
    }

    public var currentIsAuthenticated: Bool { store.currentIsAuthenticated }
    public var currentUser: CurrentUser? { store.currentUser }

    public func observeIsAuthenticated() -> AsyncStream<Bool> { store.observeIsAuthenticated() }
    public func observeCurrentUser() -> AsyncStream<CurrentUser?> { store.observeCurrentUser() }

    public func getAuthStatus(serverUrl: String) async -> Resource<AuthStatus> {
        .success(AuthStatus(needsSetup: false))
    }

    public func setupFirstAdmin(
        serverUrl: String,
        username: String,
        password: String,
        deviceName: String
    ) async -> Resource<AuthSession> {
        store.login(username: username, deviceName: deviceName)
    }

    public func login(
        serverUrl: String,
        username: String,
        password: String,
        deviceName: String
    ) async -> Resource<LoginResult> {
        store.login(username: username, deviceName: deviceName).map { .authenticated(session: $0) }
    }

    public func logout() async -> Resource<Void> { store.logout() }
    public func refreshCurrentUser() async -> Resource<CurrentUser> { store.refreshCurrentUser() }
    public func changePassword(currentPassword: String, newPassword: String) async -> Resource<Void> { .success(()) }
    public func getSessions() async -> Resource<[UserSessionInfo]> { store.getSessions() }
    public func revokeSession(sessionId: String) async -> Resource<Void> { store.revokeSession(sessionId: sessionId) }
    public func revokeOtherSessions() async -> Resource<Void> { store.revokeOtherSessions() }

    public func previewInvite(serverUrl: String, token: String) async -> Resource<InvitePreview> {
        .error(.notFound)
    }

    public func acceptInvite(
        serverUrl: String,
        token: String,
        username: String,
        password: String,
        deviceName: String
    ) async -> Resource<LoginResult> {
        await login(serverUrl: serverUrl, username: username, password: password, deviceName: deviceName)
    }
}

public final class DemoFileRepository: FileRepository, Sendable {
    private let store: DemoDataStore

    public init(store: DemoDataStore) {
        self.store = store
    }

    public func getCachedRootDirectory() -> DirectoryContent? {
        if case .success(let content) = store.browse(path: "", sortBy: .name, sortOrder: .asc, showHidden: false) {
            return content
        }
        return nil
    }

    public func getCachedDirectory(
        path: String,
        sortBy: SortOption,
        sortOrder: SortDirection,
        showHidden: Bool
    ) -> DirectoryContent? {
        if case .success(let content) = store.browse(path: path, sortBy: sortBy, sortOrder: sortOrder, showHidden: showHidden) {
            return content
        }
        return nil
    }

    public func browse(
        path: String,
        sortBy: SortOption,
        sortOrder: SortDirection,
        showHidden: Bool
    ) async -> Resource<DirectoryContent> {
        store.browse(path: path, sortBy: sortBy, sortOrder: sortOrder, showHidden: showHidden)
    }

    public func search(
        query: String,
        path: String,
        showHidden: Bool,
        category: FileCategory?,
        sortBy: SortOption,
        sortOrder: SortDirection,
        limit: Int?,
        refresh: Bool
    ) async -> Resource<SearchResult> {
        store.search(
            query: query,
            path: path,
            showHidden: showHidden,
            category: category,
            sortBy: sortBy,
            sortOrder: sortOrder,
            limit: limit
        )
    }

    public func getThumbnail(path: String) async -> Resource<Data> { store.getFileBytes(path: path) }
    public func getFileBytes(path: String) async -> Resource<Data> { store.getFileBytes(path: path) }

    public func getDirectDownloadUrl(path: String, inline: Bool) async -> Resource<String> {
        store.getDirectDownloadUrl(path: path)
    }

    public func renameFile(path: String, newName: String, overwrite: Bool) async -> Resource<FileRenameResult> {
        store.renameFile(path: path, newName: newName, overwrite: overwrite)
    }

    public func previewDelete(paths: [String]) async -> Resource<FileDeletePreview> {
        store.previewDelete(paths: paths)
    }

    public func deleteFiles(paths: [String]) async -> Resource<FileDeleteResult> {
        store.deleteFiles(paths: paths)
    }

    public func copyFiles(paths: [String], destinationDir: String, overwrite: Bool) async -> Resource<[FileItem]> {
        store.copyFiles(paths: paths, destinationDir: destinationDir, overwrite: overwrite)
    }

    public func moveFiles(paths: [String], destinationDir: String, overwrite: Bool) async -> Resource<FileMoveResult> {
        store.moveFiles(paths: paths, destinationDir: destinationDir, overwrite: overwrite)
    }

    public func createDirectory(parentPath: String, name: String) async -> Resource<FileItem> {
        store.createDirectory(parentPath: parentPath, name: name)
    }

    public func uploadFiles(
        destinationDir: String,
        files: [UploadFilePayload],
        overwrite: Bool,
        onProgress: @Sendable (UploadProgress) -> Void
    ) async -> Resource<[FileItem]> {
        await store.uploadFiles(destinationDir: destinationDir, files: files, overwrite: overwrite, onProgress: onProgress)
    }

    public func readTextFile(path: String) async -> Resource<FileTextContent> { store.readTextFile(path: path) }

    public func writeTextFile(path: String, content: String, expectedModifiedAt: Date?) async -> Resource<FileItem> {
        store.writeTextFile(path: path, content: content)
    }
}

public final class DemoShareRepository: ShareRepository, Sendable {
    private let store: DemoDataStore

    public init(store: DemoDataStore) {
        self.store = store
    }

    public var currentShares: [ShareLink] { store.currentShares }
    public func observeShares() -> AsyncStream<[ShareLink]> { store.observeShares() }

    public func createShare(params: CreateShareParams) async -> Resource<ShareLink> {
        store.createShare(params: params)
    }

    public func createCollectionShare(params: CreateCollectionShareParams) async -> Resource<ShareLink> {
        store.createCollectionShare(params: params)
    }

    public func createTextShare(
        content: String,
        title: String?,
        isMarkdown: Bool,
        isEncrypted: Bool,
        encryptionMode: EncryptionMode?,
        encryptionIv: String?,
        encryptionSalt: String?,
        customSlug: String?,
        password: String?,
        expiresInSeconds: Int64?,
        maxDownloads: Int64?
    ) async -> Resource<Share> {
        store.createTextShare(
            content: content,
            title: title,
            isMarkdown: isMarkdown,
            isEncrypted: isEncrypted,
            encryptionMode: encryptionMode,
            encryptionIv: encryptionIv,
            encryptionSalt: encryptionSalt,
            customSlug: customSlug,
            password: password,
            expiresInSeconds: expiresInSeconds,
            maxDownloads: maxDownloads
        )
    }

    public func uploadAndShareFile(
        fileName: String,
        mimeType: String?,
        fileBytes: Data,
        customSlug: String?,
        password: String?,
        expiresInSeconds: Int64?,
        maxDownloads: Int64?
    ) async -> Resource<Share> {
        store.uploadAndShareFile(
            fileName: fileName,
            mimeType: mimeType,
            fileBytes: fileBytes,
            customSlug: customSlug,
            password: password,
            expiresInSeconds: expiresInSeconds,
            maxDownloads: maxDownloads
        )
    }

    public func getShares(path: String?, activeOnly: Bool) async -> Resource<[ShareLink]> {
        store.getShares(path: path, activeOnly: activeOnly)
    }

    public func updateShare(params: UpdateShareParams) async -> Resource<ShareLink> {
        store.updateShare(params: params)
    }

    public func deleteShare(id: String) async -> Resource<Void> { store.deleteShare(id: id) }
    public func getShareQrSvg(id: String) async -> Resource<String> { store.getShareQrSvg(id: id) }
}

public final class DemoRootFolderRepository: RootFolderRepository, Sendable {
    private let store: DemoDataStore

    public init(store: DemoDataStore) {
        self.store = store
    }

    public var currentRoots: [RootFolder] { store.currentRoots }
    public func observeRoots() -> AsyncStream<[RootFolder]> { store.observeRoots() }
    public func getRoots() async -> Resource<[RootFolder]> { .success(store.currentRoots) }

    public func addRoot(name: String?, path: String, isReadOnly: Bool) async -> Resource<RootFolder> {
        store.addRoot(name: name, path: path, isReadOnly: isReadOnly)
    }

    public func updateRootReadOnly(id: String, isReadOnly: Bool) async -> Resource<RootFolder> {
        store.updateRootReadOnly(id: id, isReadOnly: isReadOnly)
    }

    public func deleteRoot(id: String) async -> Resource<Void> { store.deleteRoot(id: id) }
}

public final class DemoFileRequestRepository: FileRequestRepository, Sendable {
    private let store: DemoDataStore

    public init(store: DemoDataStore) {
        self.store = store
    }

    public var currentFileRequests: [FileRequest] { store.currentFileRequests }
    public func observeFileRequests() -> AsyncStream<[FileRequest]> { store.observeFileRequests() }
    public func getFileRequests() async -> Resource<[FileRequest]> { .success(store.currentFileRequests) }

    public func createFileRequest(params: CreateFileRequestParams) async -> Resource<FileRequest> {
        store.createFileRequest(params: params)
    }

    public func updateFileRequest(params: UpdateFileRequestParams) async -> Resource<FileRequest> {
        store.updateFileRequest(params: params)
    }

    public func deleteFileRequest(id: String) async -> Resource<Void> { store.deleteFileRequest(id: id) }
    public func getFileRequestQrSvg(id: String) async -> Resource<String> { store.getFileRequestQrSvg(id: id) }
}

public final class DemoUserManagementRepository: UserManagementRepository, Sendable {
    private let store: DemoDataStore

    public init(store: DemoDataStore) {
        self.store = store
    }

    public var currentUsers: [UserAccount] { store.currentUsers }
    public var currentInvites: [UserInvite] { store.currentInvites }

    public func observeUsers() -> AsyncStream<[UserAccount]> { store.observeUsers() }
    public func observeInvites() -> AsyncStream<[UserInvite]> { store.observeInvites() }

    public func getUsers() async -> Resource<[UserAccount]> { .success(store.currentUsers) }

    public func createUser(
        username: String,
        password: String,
        role: UserRole,
        rootPermissions: [UserRootPermission],
        requireTwoFactor: Bool
    ) async -> Resource<UserAccount> {
        store.createUser(username: username, role: role, rootPermissions: rootPermissions, requireTwoFactor: requireTwoFactor)
    }

    public func updateUser(
        id: String,
        role: UserRole?,
        isActive: Bool?,
        rootPermissions: [UserRootPermission]?,
        requireTwoFactor: Bool?
    ) async -> Resource<UserAccount> {
        store.updateUser(id: id, role: role, isActive: isActive, rootPermissions: rootPermissions, requireTwoFactor: requireTwoFactor)
    }

    public func resetUserPassword(id: String, newPassword: String) async -> Resource<Void> { .success(()) }
    public func resetUserTwoFactor(id: String) async -> Resource<Void> { .success(()) }
    public func deleteUser(id: String) async -> Resource<Void> { store.deleteUser(id: id) }
    public func getInvites() async -> Resource<[UserInvite]> { .success(store.currentInvites) }

    public func createInvite(
        role: UserRole,
        rootPermissions: [UserRootPermission],
        expiresInSeconds: Int64?
    ) async -> Resource<CreatedInvite> {
        store.createInvite(role: role, rootPermissions: rootPermissions, expiresInSeconds: expiresInSeconds)
    }

    public func deleteInvite(id: String) async -> Resource<Void> { store.deleteInvite(id: id) }
}

public final class DemoTwoFactorRepository: TwoFactorRepository, Sendable {
    private let store: DemoDataStore

    public init(store: DemoDataStore) {
        self.store = store
    }

    public var currentTwoFactorStatus: TwoFactorStatus? { store.currentTwoFactorStatus }
    public var currentSecurityPolicy: SecurityPolicy? { store.currentSecurityPolicy }

    public func observeTwoFactorStatus() -> AsyncStream<TwoFactorStatus?> { store.observeTwoFactorStatus() }
    public func observeSecurityPolicy() -> AsyncStream<SecurityPolicy?> { store.observeSecurityPolicy() }

    public func verifyLoginCode(
        serverUrl: String,
        challengeToken: String,
        method: TwoFactorMethod,
        code: String
    ) async -> Resource<AuthSession> {
        store.login(username: "demo", deviceName: "iOS (Demo)")
    }

    public func startLoginWebAuthn(
        serverUrl: String,
        challengeToken: String
    ) async -> Resource<WebAuthnAssertionChallenge> {
        .error(.securityKeyUnsupported)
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
        store.login(username: "demo", deviceName: "iOS (Demo)")
    }

    public func onboardingSetupTotp(serverUrl: String, challengeToken: String) async -> Resource<TotpSetupData> {
        store.setupTotp()
    }

    public func onboardingConfirmTotp(
        serverUrl: String,
        challengeToken: String,
        code: String
    ) async -> Resource<OnboardingTwoFactorResult> {
        let codesRes = store.confirmTotp()
        let sessionRes = store.login(username: "demo", deviceName: "iOS (Demo)")
        guard case .success(let codes) = codesRes, case .success(let session) = sessionRes else {
            return .error(.unexpectedError(details: "Demo onboarding failed"))
        }
        return .success(OnboardingTwoFactorResult(session: session, recoveryCodes: codes))
    }

    public func onboardingStartWebAuthn(
        serverUrl: String,
        challengeToken: String
    ) async -> Resource<WebAuthnCreationChallenge> {
        .error(.securityKeyUnsupported)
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
        .error(.securityKeyUnsupported)
    }

    public func completeOnboardingSession(session: AuthSession) async {}

    public func getTwoFactorStatus() async -> Resource<TwoFactorStatus> {
        .success(
            store.currentTwoFactorStatus ?? TwoFactorStatus(
                twoFactorEnabled: false,
                totpEnabled: false,
                recoveryCodesRemaining: 0,
                requireTwoFactor: false,
                globalRequireTwoFactor: false,
                securityKeys: []
            )
        )
    }

    public func setupTotp() async -> Resource<TotpSetupData> { store.setupTotp() }
    public func confirmTotp(code: String) async -> Resource<[String]> { store.confirmTotp() }
    public func disableTotp(currentPassword: String) async -> Resource<Void> { store.disableTotp() }
    public func regenerateRecoveryCodes(currentPassword: String) async -> Resource<[String]> {
        store.regenerateRecoveryCodes()
    }
    public func startWebAuthnRegistration() async -> Resource<WebAuthnCreationChallenge> {
        .error(.securityKeyUnsupported)
    }
    public func finishWebAuthnRegistration(
        challengeId: String,
        name: String,
        credentialId: String,
        clientDataJson: String,
        attestationObject: String,
        transports: [String]
    ) async -> Resource<RegisterSecurityKeyResult> {
        .error(.securityKeyUnsupported)
    }
    public func deleteSecurityKey(id: String) async -> Resource<Void> { .success(()) }

    public func getSecurityPolicy() async -> Resource<SecurityPolicy> {
        .success(store.currentSecurityPolicy ?? SecurityPolicy(requireTwoFactorGlobal: false))
    }

    public func updateSecurityPolicy(requireTwoFactorGlobal: Bool) async -> Resource<SecurityPolicy> {
        store.updateSecurityPolicy(requireTwoFactorGlobal: requireTwoFactorGlobal)
    }
}

public final class DemoAdminOpsRepository: AdminOpsRepository, Sendable {
    private let store: DemoDataStore

    public init(store: DemoDataStore) {
        self.store = store
    }

    public var currentWebhooks: [Webhook] { store.currentWebhooks }

    public func getAuditEvents(
        eventType: String?,
        actor: String?,
        limit: Int,
        cursor: String?
    ) async -> Resource<AuditPage> {
        store.getAuditEvents(eventType: eventType, actor: actor, limit: limit)
    }

    public func observeWebhooks() -> AsyncStream<[Webhook]> { store.observeWebhooks() }
    public func getWebhooks() async -> Resource<[Webhook]> { .success(store.currentWebhooks) }
    public func createWebhook(params: CreateWebhookParams) async -> Resource<Webhook> {
        store.createWebhook(params: params)
    }
    public func updateWebhook(params: UpdateWebhookParams) async -> Resource<Webhook> {
        store.updateWebhook(params: params)
    }
    public func deleteWebhook(id: String) async -> Resource<Void> { store.deleteWebhook(id: id) }
    public func testWebhook(id: String) async -> Resource<WebhookTestResult> { store.testWebhook(id: id) }
    public func getStorageStats() async -> Resource<StorageStats> { store.getStorageStats() }
    public func runStorageCleanup(request: StorageCleanupRequest) async -> Resource<StorageCleanupResult> {
        store.runStorageCleanup(request: request)
    }
}

public final class DemoApiTokenRepository: ApiTokenRepository, Sendable {
    private let store: DemoDataStore

    public init(store: DemoDataStore) {
        self.store = store
    }

    public var currentTokens: [ApiTokenInfo] { store.currentTokens }
    public func observeTokens() -> AsyncStream<[ApiTokenInfo]> { store.observeTokens() }
    public func getTokens() async -> Resource<[ApiTokenInfo]> { .success(store.currentTokens) }

    public func createToken(
        name: String,
        scopes: [ApiTokenScope],
        expiresInSeconds: Int64?
    ) async -> Resource<CreatedApiToken> {
        store.createApiToken(name: name, scopes: scopes, expiresInSeconds: expiresInSeconds)
    }

    public func deleteToken(id: String) async -> Resource<Void> { store.deleteApiToken(id: id) }
}
