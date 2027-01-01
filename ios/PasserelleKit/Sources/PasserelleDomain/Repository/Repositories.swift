import Foundation

public protocol AuthRepository: Sendable {
    var currentIsAuthenticated: Bool { get }
    var currentUser: CurrentUser? { get }

    func observeIsAuthenticated() -> AsyncStream<Bool>
    func observeCurrentUser() -> AsyncStream<CurrentUser?>

    func getAuthStatus(serverUrl: String) async -> Resource<AuthStatus>
    func setupFirstAdmin(
        serverUrl: String,
        username: String,
        password: String,
        deviceName: String
    ) async -> Resource<AuthSession>
    func login(
        serverUrl: String,
        username: String,
        password: String,
        deviceName: String
    ) async -> Resource<LoginResult>
    func logout() async -> Resource<Void>
    func refreshCurrentUser() async -> Resource<CurrentUser>
    func changePassword(currentPassword: String, newPassword: String) async -> Resource<Void>
    func getSessions() async -> Resource<[UserSessionInfo]>
    func revokeSession(sessionId: String) async -> Resource<Void>
    func revokeOtherSessions() async -> Resource<Void>
    func previewInvite(serverUrl: String, token: String) async -> Resource<InvitePreview>
    func acceptInvite(
        serverUrl: String,
        token: String,
        username: String,
        password: String,
        deviceName: String
    ) async -> Resource<LoginResult>
}

public protocol TwoFactorRepository: Sendable {
    var currentTwoFactorStatus: TwoFactorStatus? { get }
    var currentSecurityPolicy: SecurityPolicy? { get }

    func observeTwoFactorStatus() -> AsyncStream<TwoFactorStatus?>
    func observeSecurityPolicy() -> AsyncStream<SecurityPolicy?>

    func verifyLoginCode(
        serverUrl: String,
        challengeToken: String,
        method: TwoFactorMethod,
        code: String
    ) async -> Resource<AuthSession>
    func startLoginWebAuthn(
        serverUrl: String,
        challengeToken: String
    ) async -> Resource<WebAuthnAssertionChallenge>
    func finishLoginWebAuthn(
        serverUrl: String,
        challengeToken: String,
        challengeId: String,
        credentialId: String,
        clientDataJson: String,
        authenticatorData: String,
        signature: String
    ) async -> Resource<AuthSession>
    func onboardingSetupTotp(
        serverUrl: String,
        challengeToken: String
    ) async -> Resource<TotpSetupData>
    func onboardingConfirmTotp(
        serverUrl: String,
        challengeToken: String,
        code: String
    ) async -> Resource<OnboardingTwoFactorResult>
    func onboardingStartWebAuthn(
        serverUrl: String,
        challengeToken: String
    ) async -> Resource<WebAuthnCreationChallenge>
    func onboardingFinishWebAuthn(
        serverUrl: String,
        challengeToken: String,
        challengeId: String,
        name: String,
        credentialId: String,
        clientDataJson: String,
        attestationObject: String,
        transports: [String]
    ) async -> Resource<OnboardingTwoFactorResult>
    func completeOnboardingSession(session: AuthSession) async

    func getTwoFactorStatus() async -> Resource<TwoFactorStatus>
    func setupTotp() async -> Resource<TotpSetupData>
    func confirmTotp(code: String) async -> Resource<[String]>
    func disableTotp(currentPassword: String) async -> Resource<Void>
    func regenerateRecoveryCodes(currentPassword: String) async -> Resource<[String]>
    func startWebAuthnRegistration() async -> Resource<WebAuthnCreationChallenge>
    func finishWebAuthnRegistration(
        challengeId: String,
        name: String,
        credentialId: String,
        clientDataJson: String,
        attestationObject: String,
        transports: [String]
    ) async -> Resource<RegisterSecurityKeyResult>
    func deleteSecurityKey(id: String) async -> Resource<Void>
    func getSecurityPolicy() async -> Resource<SecurityPolicy>
    func updateSecurityPolicy(requireTwoFactorGlobal: Bool) async -> Resource<SecurityPolicy>
}

public protocol UserManagementRepository: Sendable {
    var currentUsers: [UserAccount] { get }
    var currentInvites: [UserInvite] { get }

    func observeUsers() -> AsyncStream<[UserAccount]>
    func observeInvites() -> AsyncStream<[UserInvite]>

    func getUsers() async -> Resource<[UserAccount]>
    func createUser(
        username: String,
        password: String,
        role: UserRole,
        rootPermissions: [UserRootPermission],
        requireTwoFactor: Bool
    ) async -> Resource<UserAccount>
    func updateUser(
        id: String,
        role: UserRole?,
        isActive: Bool?,
        rootPermissions: [UserRootPermission]?,
        requireTwoFactor: Bool?
    ) async -> Resource<UserAccount>
    func resetUserPassword(id: String, newPassword: String) async -> Resource<Void>
    func resetUserTwoFactor(id: String) async -> Resource<Void>
    func deleteUser(id: String) async -> Resource<Void>

    func getInvites() async -> Resource<[UserInvite]>
    func createInvite(
        role: UserRole,
        rootPermissions: [UserRootPermission],
        expiresInSeconds: Int64?
    ) async -> Resource<CreatedInvite>
    func deleteInvite(id: String) async -> Resource<Void>
}

public protocol FileRepository: Sendable {
    func getCachedRootDirectory() -> DirectoryContent?
    func getCachedDirectory(
        path: String,
        sortBy: SortOption,
        sortOrder: SortDirection,
        showHidden: Bool
    ) -> DirectoryContent?
    func browse(
        path: String,
        sortBy: SortOption,
        sortOrder: SortDirection,
        showHidden: Bool
    ) async -> Resource<DirectoryContent>
    func search(
        query: String,
        path: String,
        showHidden: Bool,
        category: FileCategory?,
        sortBy: SortOption,
        sortOrder: SortDirection,
        limit: Int?,
        refresh: Bool
    ) async -> Resource<SearchResult>
    func getThumbnail(path: String) async -> Resource<Data>
    func getFileBytes(path: String) async -> Resource<Data>
    func getDirectDownloadUrl(path: String, inline: Bool) async -> Resource<String>
    func renameFile(path: String, newName: String, overwrite: Bool) async -> Resource<FileRenameResult>
    func previewDelete(paths: [String]) async -> Resource<FileDeletePreview>
    func deleteFiles(paths: [String]) async -> Resource<FileDeleteResult>
    func copyFiles(paths: [String], destinationDir: String, overwrite: Bool) async -> Resource<[FileItem]>
    func moveFiles(paths: [String], destinationDir: String, overwrite: Bool) async -> Resource<FileMoveResult>
    func createDirectory(parentPath: String, name: String) async -> Resource<FileItem>
    func uploadFiles(
        destinationDir: String,
        files: [UploadFilePayload],
        overwrite: Bool,
        onProgress: @Sendable (UploadProgress) -> Void
    ) async -> Resource<[FileItem]>
    func readTextFile(path: String) async -> Resource<FileTextContent>
    func writeTextFile(path: String, content: String, expectedModifiedAt: Date?) async -> Resource<FileItem>
}

public protocol ShareRepository: Sendable {
    var currentShares: [ShareLink] { get }

    func observeShares() -> AsyncStream<[ShareLink]>
    func createShare(params: CreateShareParams) async -> Resource<ShareLink>
    func createCollectionShare(params: CreateCollectionShareParams) async -> Resource<ShareLink>
    func createTextShare(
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
    ) async -> Resource<Share>
    func uploadAndShareFile(
        fileName: String,
        mimeType: String?,
        fileBytes: Data,
        customSlug: String?,
        password: String?,
        expiresInSeconds: Int64?,
        maxDownloads: Int64?
    ) async -> Resource<Share>
    func getShares(path: String?, activeOnly: Bool) async -> Resource<[ShareLink]>
    func updateShare(params: UpdateShareParams) async -> Resource<ShareLink>
    func deleteShare(id: String) async -> Resource<Void>
    func getShareQrSvg(id: String) async -> Resource<String>
}

public protocol RootFolderRepository: Sendable {
    var currentRoots: [RootFolder] { get }

    func observeRoots() -> AsyncStream<[RootFolder]>
    func getRoots() async -> Resource<[RootFolder]>
    func addRoot(name: String?, path: String, isReadOnly: Bool) async -> Resource<RootFolder>
    func updateRootReadOnly(id: String, isReadOnly: Bool) async -> Resource<RootFolder>
    func deleteRoot(id: String) async -> Resource<Void>
}

public protocol FileRequestRepository: Sendable {
    var currentFileRequests: [FileRequest] { get }

    func observeFileRequests() -> AsyncStream<[FileRequest]>
    func getFileRequests() async -> Resource<[FileRequest]>
    func createFileRequest(params: CreateFileRequestParams) async -> Resource<FileRequest>
    func updateFileRequest(params: UpdateFileRequestParams) async -> Resource<FileRequest>
    func deleteFileRequest(id: String) async -> Resource<Void>
    func getFileRequestQrSvg(id: String) async -> Resource<String>
}

public protocol AdminOpsRepository: Sendable {
    var currentWebhooks: [Webhook] { get }

    func getAuditEvents(
        eventType: String?,
        actor: String?,
        limit: Int,
        cursor: String?
    ) async -> Resource<AuditPage>
    func observeWebhooks() -> AsyncStream<[Webhook]>
    func getWebhooks() async -> Resource<[Webhook]>
    func createWebhook(params: CreateWebhookParams) async -> Resource<Webhook>
    func updateWebhook(params: UpdateWebhookParams) async -> Resource<Webhook>
    func deleteWebhook(id: String) async -> Resource<Void>
    func testWebhook(id: String) async -> Resource<WebhookTestResult>
    func getStorageStats() async -> Resource<StorageStats>
    func runStorageCleanup(request: StorageCleanupRequest) async -> Resource<StorageCleanupResult>
}

public protocol ApiTokenRepository: Sendable {
    var currentTokens: [ApiTokenInfo] { get }

    func observeTokens() -> AsyncStream<[ApiTokenInfo]>
    func getTokens() async -> Resource<[ApiTokenInfo]>
    func createToken(
        name: String,
        scopes: [ApiTokenScope],
        expiresInSeconds: Int64?
    ) async -> Resource<CreatedApiToken>
    func deleteToken(id: String) async -> Resource<Void>
}

public protocol ThemePreferenceStore: Sendable {
    var currentThemeMode: ThemeMode { get }

    func observeThemeMode() -> AsyncStream<ThemeMode>
    func setThemeMode(_ mode: ThemeMode)
}

public protocol ServerUrlProvider: Sendable {
    var isServerUrlConfigurable: Bool { get }

    func getServerUrl() async -> String
    func setServerUrl(_ url: String) async
}

public protocol SessionStore: Sendable {
    var currentSession: StoredSession? { get }

    func observeSession() -> AsyncStream<StoredSession?>
    func save(_ session: StoredSession)
    func clear()
}

public protocol PlatformActions: Sendable {
    var deviceName: String { get }
    var initialInviteToken: String? { get }

    func buildInviteUrl(token: String) -> String
    func copyToClipboard(_ text: String)
    func shareLink(url: String, title: String) async -> ShareOutcome
    func openExternalUrl(_ url: String)
}

public protocol TextCryptoProvider: Sendable {
    func encryptWithRandomKey(plaintext: String) async throws -> EncryptedPayload
    func encryptWithPassphrase(plaintext: String, passphrase: String) async throws -> EncryptedPayload
    func decryptWithKey(ciphertextBase64Url: String, ivBase64Url: String, keyBase64Url: String) async throws -> String
    func decryptWithPassphrase(
        ciphertextBase64Url: String,
        ivBase64Url: String,
        saltBase64Url: String,
        passphrase: String
    ) async throws -> String
}

public protocol SecurityKeyProvider: Sendable {
    var isSupported: Bool { get }

    func createCredential(challenge: WebAuthnCreationChallenge) async -> Result<WebAuthnRegistrationResult, SecurityKeyError>
    func getAssertion(challenge: WebAuthnAssertionChallenge) async -> Result<WebAuthnAssertionResult, SecurityKeyError>
}
