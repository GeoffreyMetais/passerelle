import Foundation
@testable import PasserelleDomain

final class FakeAuthRepository: AuthRepository, @unchecked Sendable {
    struct LoginCall: Equatable, Sendable {
        let serverUrl: String
        let username: String
        let password: String
        let deviceName: String
    }

    private var _isAuthenticated = false
    private var _currentUser: CurrentUser?
    private var authContinuations: [UUID: AsyncStream<Bool>.Continuation] = [:]
    private var userContinuations: [UUID: AsyncStream<CurrentUser?>.Continuation] = [:]

    var lastLoginCall: LoginCall?
    var lastSetupCall: LoginCall?
    var lastChangePasswordCall: (current: String, new: String)?
    var lastInvitePreviewCall: (serverUrl: String, token: String)?
    var lastAcceptInviteCall: (serverUrl: String, token: String, username: String, password: String, deviceName: String)?
    var nextLoginResult: Resource<LoginResult> = .success(
        .authenticated(
            session: AuthSession(
                accessToken: "acc",
                refreshToken: "ref",
                expiresInSeconds: 900,
                publicBaseUrl: "https://s.domaine.fr"
            )
        )
    )

    var currentIsAuthenticated: Bool { _isAuthenticated }
    var currentUser: CurrentUser? { _currentUser }

    func observeIsAuthenticated() -> AsyncStream<Bool> {
        let id = UUID()
        return AsyncStream { continuation in
            continuation.yield(_isAuthenticated)
            authContinuations[id] = continuation
        }
    }

    func observeCurrentUser() -> AsyncStream<CurrentUser?> {
        let id = UUID()
        return AsyncStream { continuation in
            continuation.yield(_currentUser)
            userContinuations[id] = continuation
        }
    }

    private func setAuthenticated(_ value: Bool) {
        _isAuthenticated = value
        for continuation in authContinuations.values {
            continuation.yield(value)
        }
    }

    func getAuthStatus(serverUrl: String) async -> Resource<AuthStatus> {
        .success(AuthStatus(needsSetup: false))
    }

    func setupFirstAdmin(
        serverUrl: String,
        username: String,
        password: String,
        deviceName: String
    ) async -> Resource<AuthSession> {
        lastSetupCall = LoginCall(
            serverUrl: serverUrl,
            username: username,
            password: password,
            deviceName: deviceName
        )
        let session = AuthSession(
            accessToken: "acc",
            refreshToken: "ref",
            expiresInSeconds: 900,
            publicBaseUrl: serverUrl
        )
        setAuthenticated(true)
        return .success(session)
    }

    func login(
        serverUrl: String,
        username: String,
        password: String,
        deviceName: String
    ) async -> Resource<LoginResult> {
        lastLoginCall = LoginCall(
            serverUrl: serverUrl,
            username: username,
            password: password,
            deviceName: deviceName
        )
        if case .success(let result) = nextLoginResult, case .authenticated = result {
            setAuthenticated(true)
        }
        return nextLoginResult
    }

    func logout() async -> Resource<Void> {
        setAuthenticated(false)
        return .success(())
    }

    func refreshCurrentUser() async -> Resource<CurrentUser> {
        let user = CurrentUser(
            id: "u-1",
            username: "admin",
            role: .admin,
            rootPermissions: [],
            createdAt: Date(timeIntervalSince1970: 1_766_145_600)
        )
        _currentUser = user
        for continuation in userContinuations.values {
            continuation.yield(user)
        }
        return .success(user)
    }

    func changePassword(currentPassword: String, newPassword: String) async -> Resource<Void> {
        lastChangePasswordCall = (currentPassword, newPassword)
        return .success(())
    }

    func getSessions() async -> Resource<[UserSessionInfo]> {
        .success([])
    }

    func revokeSession(sessionId: String) async -> Resource<Void> {
        .success(())
    }

    func revokeOtherSessions() async -> Resource<Void> {
        .success(())
    }

    func previewInvite(serverUrl: String, token: String) async -> Resource<InvitePreview> {
        lastInvitePreviewCall = (serverUrl, token)
        return .success(
            InvitePreview(
                role: .user,
                rootPermissions: [],
                expiresAt: Date(timeIntervalSince1970: 1_766_232_000)
            )
        )
    }

    func acceptInvite(
        serverUrl: String,
        token: String,
        username: String,
        password: String,
        deviceName: String
    ) async -> Resource<LoginResult> {
        lastAcceptInviteCall = (serverUrl, token, username, password, deviceName)
        return nextLoginResult
    }
}

final class FakeFileRepository: FileRepository, @unchecked Sendable {
    var lastBrowseQuery: (path: String, sortBy: SortOption, sortOrder: SortDirection, showHidden: Bool)?
    var lastSearchQuery: (
        query: String,
        path: String,
        showHidden: Bool,
        category: FileCategory?,
        sortBy: SortOption,
        sortOrder: SortDirection,
        limit: Int?,
        refresh: Bool
    )?
    var lastRenameCall: (path: String, newName: String, overwrite: Bool)?
    var lastCreateDirCall: (parentPath: String, name: String)?
    var lastDeletePaths: [String]?
    var lastUploadCall: (destinationDir: String, files: [UploadFilePayload], overwrite: Bool)?

    func getCachedRootDirectory() -> DirectoryContent? { nil }

    func getCachedDirectory(
        path: String,
        sortBy: SortOption,
        sortOrder: SortDirection,
        showHidden: Bool
    ) -> DirectoryContent? { nil }

    func browse(
        path: String,
        sortBy: SortOption,
        sortOrder: SortDirection,
        showHidden: Bool
    ) async -> Resource<DirectoryContent> {
        lastBrowseQuery = (path, sortBy, sortOrder, showHidden)
        return .success(
            DirectoryContent(
                currentPath: path,
                parentPath: nil,
                breadcrumbs: [],
                entries: []
            )
        )
    }

    func search(
        query: String,
        path: String,
        showHidden: Bool,
        category: FileCategory?,
        sortBy: SortOption,
        sortOrder: SortDirection,
        limit: Int?,
        refresh: Bool
    ) async -> Resource<SearchResult> {
        lastSearchQuery = (query, path, showHidden, category, sortBy, sortOrder, limit, refresh)
        return .success(SearchResult(query: query, entries: [], totalCount: 0, truncated: false))
    }

    func getThumbnail(path: String) async -> Resource<Data> { .success(Data()) }
    func getFileBytes(path: String) async -> Resource<Data> { .success(Data()) }
    func getDirectDownloadUrl(path: String, inline: Bool) async -> Resource<String> {
        .success("https://s.domaine.fr/d/\(path)")
    }

    func renameFile(path: String, newName: String, overwrite: Bool) async -> Resource<FileRenameResult> {
        lastRenameCall = (path, newName, overwrite)
        return .success(
            FileRenameResult(
                entry: FileItem(
                    name: newName,
                    path: newName,
                    isDirectory: false,
                    sizeBytes: 10,
                    modifiedAt: Date(timeIntervalSince1970: 1_766_145_600),
                    mimeType: "text/plain",
                    hasThumbnail: false,
                    activeShareCount: 0
                ),
                updatedShareCount: 0
            )
        )
    }

    func previewDelete(paths: [String]) async -> Resource<FileDeletePreview> {
        .success(FileDeletePreview(affectedShareCount: 1))
    }

    func deleteFiles(paths: [String]) async -> Resource<FileDeleteResult> {
        lastDeletePaths = paths
        return .success(FileDeleteResult(deletedCount: Int64(paths.count), revokedShareCount: 0))
    }

    func copyFiles(paths: [String], destinationDir: String, overwrite: Bool) async -> Resource<[FileItem]> {
        .success([])
    }

    func moveFiles(paths: [String], destinationDir: String, overwrite: Bool) async -> Resource<FileMoveResult> {
        .success(FileMoveResult(entries: [], updatedShareCount: 0))
    }

    func createDirectory(parentPath: String, name: String) async -> Resource<FileItem> {
        lastCreateDirCall = (parentPath, name)
        let fullPath = parentPath.isEmpty ? name : "\(parentPath)/\(name)"
        return .success(
            FileItem(
                name: name,
                path: fullPath,
                isDirectory: true,
                sizeBytes: nil,
                modifiedAt: Date(timeIntervalSince1970: 1_766_145_600),
                mimeType: nil,
                hasThumbnail: false,
                activeShareCount: 0
            )
        )
    }

    func uploadFiles(
        destinationDir: String,
        files: [UploadFilePayload],
        overwrite: Bool,
        onProgress: @Sendable (UploadProgress) -> Void
    ) async -> Resource<[FileItem]> {
        lastUploadCall = (destinationDir, files, overwrite)
        onProgress(UploadProgress(completedFiles: files.count, totalFiles: files.count, currentFileName: files.first?.name ?? ""))
        return .success([])
    }

    func readTextFile(path: String) async -> Resource<FileTextContent> {
        .success(
            FileTextContent(
                path: path,
                name: "note.md",
                content: "# Note",
                sizeBytes: 6,
                modifiedAt: Date(timeIntervalSince1970: 1_766_145_600),
                isWritable: true
            )
        )
    }

    func writeTextFile(path: String, content: String, expectedModifiedAt: Date?) async -> Resource<FileItem> {
        .success(
            FileItem(
                name: "note.md",
                path: path,
                isDirectory: false,
                sizeBytes: Int64(content.utf8.count),
                modifiedAt: Date(timeIntervalSince1970: 1_766_145_600),
                mimeType: "text/markdown",
                hasThumbnail: false,
                activeShareCount: 0
            )
        )
    }
}

final class FakeShareRepository: ShareRepository, @unchecked Sendable {
    private var shares: [ShareLink] = []
    private var continuations: [UUID: AsyncStream<[ShareLink]>.Continuation] = [:]

    var lastCreateParams: CreateShareParams?
    var lastCollectionParams: CreateCollectionShareParams?
    var nextUploadError: AppError?

    var currentShares: [ShareLink] { shares }

    func observeShares() -> AsyncStream<[ShareLink]> {
        let id = UUID()
        return AsyncStream { continuation in
            continuation.yield(shares)
            continuations[id] = continuation
        }
    }

    private func updateShares(_ next: [ShareLink]) {
        shares = next
        for continuation in continuations.values {
            continuation.yield(next)
        }
    }

    func createShare(params: CreateShareParams) async -> Resource<ShareLink> {
        lastCreateParams = params
        let link = ShareLink(
            id: "s-\(shares.count + 1)",
            slug: params.customSlug ?? "auto-slug",
            publicUrl: "https://s.domaine.fr/auto-slug",
            directDownloadUrl: "https://s.domaine.fr/d/auto-slug",
            targetName: params.relativePath,
            relativePath: params.relativePath,
            isDirectory: false,
            hasPassword: params.password != nil,
            expiresAt: nil,
            maxDownloads: params.maxDownloads,
            downloadCount: 0,
            isRevoked: false,
            isActive: true,
            createdAt: Date(timeIntervalSince1970: 1_766_145_600),
            lastAccessedAt: nil
        )
        updateShares([link] + shares)
        return .success(link)
    }

    func createCollectionShare(params: CreateCollectionShareParams) async -> Resource<ShareLink> {
        lastCollectionParams = params
        let link = ShareLink(
            id: "s-col-\(shares.count + 1)",
            slug: params.customSlug ?? "col-slug",
            publicUrl: "https://s.domaine.fr/col-slug",
            directDownloadUrl: "https://s.domaine.fr/d/col-slug",
            targetName: params.title ?? "Collection",
            relativePath: "",
            isDirectory: false,
            kind: .collection,
            collectionItemCount: params.paths.count,
            hasPassword: params.password != nil,
            expiresAt: nil,
            maxDownloads: params.maxDownloads,
            downloadCount: 0,
            isRevoked: false,
            isActive: true,
            createdAt: Date(timeIntervalSince1970: 1_766_145_600),
            lastAccessedAt: nil
        )
        updateShares([link] + shares)
        return .success(link)
    }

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
    ) async -> Resource<ShareLink> {
        let link = ShareLink(
            id: "s-txt-\(shares.count + 1)",
            slug: customSlug ?? "txt-slug",
            publicUrl: "https://s.domaine.fr/txt-slug",
            directDownloadUrl: "https://s.domaine.fr/d/txt-slug",
            targetName: title ?? "Note",
            relativePath: "",
            isDirectory: false,
            kind: .text,
            isMarkdown: isMarkdown,
            isEncrypted: isEncrypted,
            encryptionMode: encryptionMode,
            encryptionIv: encryptionIv,
            encryptionSalt: encryptionSalt,
            hasPassword: password != nil,
            expiresAt: nil,
            maxDownloads: maxDownloads.map { Int($0) },
            downloadCount: 0,
            isRevoked: false,
            isActive: true,
            createdAt: Date(timeIntervalSince1970: 1_766_145_600),
            lastAccessedAt: nil
        )
        updateShares([link] + shares)
        return .success(link)
    }

    func uploadAndShareFile(
        fileName: String,
        mimeType: String?,
        fileBytes: Data,
        customSlug: String?,
        password: String?,
        expiresInSeconds: Int64?,
        maxDownloads: Int64?
    ) async -> Resource<ShareLink> {
        if let nextUploadError {
            return .error(nextUploadError)
        }
        let link = ShareLink(
            id: "s-up-\(shares.count + 1)",
            slug: customSlug ?? "up-slug",
            publicUrl: "https://s.domaine.fr/up-slug",
            directDownloadUrl: "https://s.domaine.fr/d/up-slug",
            targetName: fileName,
            relativePath: fileName,
            isDirectory: false,
            kind: .uploadedFile,
            fileSizeBytes: Int64(fileBytes.count),
            mimeType: mimeType,
            hasPassword: password != nil,
            expiresAt: nil,
            maxDownloads: maxDownloads.map { Int($0) },
            downloadCount: 0,
            isRevoked: false,
            isActive: true,
            createdAt: Date(timeIntervalSince1970: 1_766_145_600),
            lastAccessedAt: nil
        )
        updateShares([link] + shares)
        return .success(link)
    }

    func getShares(path: String?, activeOnly: Bool) async -> Resource<[ShareLink]> {
        .success(shares)
    }

    func updateShare(params: UpdateShareParams) async -> Resource<ShareLink> {
        guard let existing = shares.first(where: { $0.id == params.id }) else {
            return .error(.notFound)
        }
        let isRevoked = params.isRevoked ?? existing.isRevoked
        let updated = ShareLink(
            id: existing.id,
            slug: existing.slug,
            publicUrl: existing.publicUrl,
            directDownloadUrl: existing.directDownloadUrl,
            targetName: existing.targetName,
            relativePath: existing.relativePath,
            isDirectory: existing.isDirectory,
            kind: existing.kind,
            hasPassword: existing.hasPassword,
            expiresAt: existing.expiresAt,
            maxDownloads: existing.maxDownloads,
            downloadCount: existing.downloadCount,
            isRevoked: isRevoked,
            isActive: !isRevoked,
            createdAt: existing.createdAt,
            lastAccessedAt: existing.lastAccessedAt
        )
        updateShares(shares.map { $0.id == params.id ? updated : $0 })
        return .success(updated)
    }

    func deleteShare(id: String) async -> Resource<Void> {
        updateShares(shares.filter { $0.id != id })
        return .success(())
    }

    func getShareQrSvg(id: String) async -> Resource<String> {
        .success("<svg/>")
    }
}

final class FakeFileRequestRepository: FileRequestRepository, @unchecked Sendable {
    private var requests: [FileRequest] = []
    private var continuations: [UUID: AsyncStream<[FileRequest]>.Continuation] = [:]

    var lastCreateParams: CreateFileRequestParams?

    var currentFileRequests: [FileRequest] { requests }

    func observeFileRequests() -> AsyncStream<[FileRequest]> {
        let id = UUID()
        return AsyncStream { continuation in
            continuation.yield(requests)
            continuations[id] = continuation
        }
    }

    func getFileRequests() async -> Resource<[FileRequest]> {
        .success(requests)
    }

    func createFileRequest(params: CreateFileRequestParams) async -> Resource<FileRequest> {
        lastCreateParams = params
        let created = FileRequest(
            id: "req-\(requests.count + 1)",
            slug: params.customSlug ?? "req-slug",
            publicUrl: "https://s.domaine.fr/r/req-slug",
            title: params.title,
            description: params.description,
            destinationPath: params.destinationPath,
            hasPassword: params.password != nil,
            maxFiles: params.maxFiles,
            maxFileSizeBytes: params.maxFileSizeBytes,
            maxTotalBytes: params.maxTotalBytes,
            allowedExtensions: params.allowedExtensions,
            createdAt: Date(timeIntervalSince1970: 1_766_145_600)
        )
        requests = [created] + requests
        for continuation in continuations.values {
            continuation.yield(requests)
        }
        return .success(created)
    }

    func updateFileRequest(params: UpdateFileRequestParams) async -> Resource<FileRequest> {
        guard let existing = requests.first(where: { $0.id == params.id }) else {
            return .error(.notFound)
        }
        return .success(existing)
    }

    func deleteFileRequest(id: String) async -> Resource<Void> {
        requests.removeAll { $0.id == id }
        return .success(())
    }

    func getFileRequestQrSvg(id: String) async -> Resource<String> {
        .success("<svg/>")
    }
}

final class FakeApiTokenRepository: ApiTokenRepository, @unchecked Sendable {
    private var tokens: [ApiTokenInfo] = []
    private var continuations: [UUID: AsyncStream<[ApiTokenInfo]>.Continuation] = [:]

    var lastCreateName: String?
    var lastCreateScopes: [ApiTokenScope]?
    var lastCreateExpiresInSeconds: Int64?
    var lastDeletedId: String?

    var currentTokens: [ApiTokenInfo] { tokens }

    func observeTokens() -> AsyncStream<[ApiTokenInfo]> {
        let id = UUID()
        return AsyncStream { continuation in
            continuation.yield(tokens)
            continuations[id] = continuation
        }
    }

    func getTokens() async -> Resource<[ApiTokenInfo]> {
        .success(tokens)
    }

    func createToken(
        name: String,
        scopes: [ApiTokenScope],
        expiresInSeconds: Int64?
    ) async -> Resource<CreatedApiToken> {
        lastCreateName = name
        lastCreateScopes = scopes
        lastCreateExpiresInSeconds = expiresInSeconds
        let info = ApiTokenInfo(
            id: "pat-\(tokens.count + 1)",
            name: name,
            tokenPrefix: "pat_a1b2c3d4",
            scopes: scopes,
            expiresAt: expiresInSeconds.map { _ in Date(timeIntervalSince1970: 1_768_824_000) },
            lastUsedAt: nil,
            createdAt: Date(timeIntervalSince1970: 1_766_145_600)
        )
        tokens = [info] + tokens
        for continuation in continuations.values {
            continuation.yield(tokens)
        }
        return .success(CreatedApiToken(token: info, secret: "pat_a1b2c3d4_secret"))
    }

    func deleteToken(id: String) async -> Resource<Void> {
        lastDeletedId = id
        tokens.removeAll { $0.id == id }
        for continuation in continuations.values {
            continuation.yield(tokens)
        }
        return .success(())
    }
}

final class FakeTwoFactorRepository: TwoFactorRepository, @unchecked Sendable {
    var currentTwoFactorStatus: TwoFactorStatus?
    var currentSecurityPolicy: SecurityPolicy?

    var lastVerifyLoginCall: (serverUrl: String, challengeToken: String, method: TwoFactorMethod, code: String)?
    var lastConfirmTotpCode: String?
    var lastFinishRegistrationName: String?
    var lastDisableTotpPassword: String?
    var lastDeletedKeyId: String?

    func observeTwoFactorStatus() -> AsyncStream<TwoFactorStatus?> {
        AsyncStream { $0.yield(currentTwoFactorStatus) }
    }

    func observeSecurityPolicy() -> AsyncStream<SecurityPolicy?> {
        AsyncStream { $0.yield(currentSecurityPolicy) }
    }

    func verifyLoginCode(
        serverUrl: String,
        challengeToken: String,
        method: TwoFactorMethod,
        code: String
    ) async -> Resource<AuthSession> {
        lastVerifyLoginCall = (serverUrl, challengeToken, method, code)
        return .success(
            AuthSession(accessToken: "a", refreshToken: "r", expiresInSeconds: 900, publicBaseUrl: serverUrl)
        )
    }

    func startLoginWebAuthn(serverUrl: String, challengeToken: String) async -> Resource<WebAuthnAssertionChallenge> {
        .success(
            WebAuthnAssertionChallenge(
                challengeId: "cid",
                challenge: "chg",
                rpId: "s.domaine.fr",
                allowCredentials: [],
                timeout: 60_000,
                userVerification: "preferred"
            )
        )
    }

    func finishLoginWebAuthn(
        serverUrl: String,
        challengeToken: String,
        challengeId: String,
        credentialId: String,
        clientDataJson: String,
        authenticatorData: String,
        signature: String
    ) async -> Resource<AuthSession> {
        .success(AuthSession(accessToken: "a", refreshToken: "r", expiresInSeconds: 900, publicBaseUrl: serverUrl))
    }

    func onboardingSetupTotp(serverUrl: String, challengeToken: String) async -> Resource<TotpSetupData> {
        .success(TotpSetupData(secret: "SECRET", otpauthUri: "otpauth://totp/passerelle", qrSvg: "<svg/>"))
    }

    func onboardingConfirmTotp(
        serverUrl: String,
        challengeToken: String,
        code: String
    ) async -> Resource<OnboardingTwoFactorResult> {
        .success(
            OnboardingTwoFactorResult(
                session: AuthSession(accessToken: "a", refreshToken: "r", expiresInSeconds: 900, publicBaseUrl: serverUrl),
                recoveryCodes: ["code-1"]
            )
        )
    }

    func onboardingStartWebAuthn(
        serverUrl: String,
        challengeToken: String
    ) async -> Resource<WebAuthnCreationChallenge> {
        .success(
            WebAuthnCreationChallenge(
                challengeId: "cid",
                challenge: "chg",
                rpName: "Passerelle",
                rpId: "s.domaine.fr",
                userId: "u-1",
                userName: "admin",
                userDisplayName: "admin",
                pubKeyCredParams: [],
                excludeCredentials: [],
                residentKey: "discouraged",
                userVerification: "preferred",
                timeout: 60_000,
                attestation: "none"
            )
        )
    }

    func onboardingFinishWebAuthn(
        serverUrl: String,
        challengeToken: String,
        challengeId: String,
        name: String,
        credentialId: String,
        clientDataJson: String,
        attestationObject: String,
        transports: [String]
    ) async -> Resource<OnboardingTwoFactorResult> {
        .success(
            OnboardingTwoFactorResult(
                session: AuthSession(accessToken: "a", refreshToken: "r", expiresInSeconds: 900, publicBaseUrl: serverUrl),
                recoveryCodes: ["code-1"]
            )
        )
    }

    func completeOnboardingSession(session: AuthSession) async {}

    func getTwoFactorStatus() async -> Resource<TwoFactorStatus> {
        let status = TwoFactorStatus(
            twoFactorEnabled: false,
            totpEnabled: false,
            recoveryCodesRemaining: 0,
            requireTwoFactor: true,
            globalRequireTwoFactor: false,
            securityKeys: []
        )
        currentTwoFactorStatus = status
        return .success(status)
    }

    func setupTotp() async -> Resource<TotpSetupData> {
        .success(TotpSetupData(secret: "SECRET", otpauthUri: "otpauth://totp/passerelle", qrSvg: "<svg/>"))
    }

    func confirmTotp(code: String) async -> Resource<[String]> {
        lastConfirmTotpCode = code
        return .success(["code-1", "code-2"])
    }

    func disableTotp(currentPassword: String) async -> Resource<Void> {
        lastDisableTotpPassword = currentPassword
        return .success(())
    }

    func regenerateRecoveryCodes(currentPassword: String) async -> Resource<[String]> {
        .success(["code-3"])
    }

    func startWebAuthnRegistration() async -> Resource<WebAuthnCreationChallenge> {
        .success(
            WebAuthnCreationChallenge(
                challengeId: "cid",
                challenge: "chg",
                rpName: "Passerelle",
                rpId: "s.domaine.fr",
                userId: "u-1",
                userName: "admin",
                userDisplayName: "admin",
                pubKeyCredParams: [],
                excludeCredentials: [],
                residentKey: "discouraged",
                userVerification: "preferred",
                timeout: 60_000,
                attestation: "none"
            )
        )
    }

    func finishWebAuthnRegistration(
        challengeId: String,
        name: String,
        credentialId: String,
        clientDataJson: String,
        attestationObject: String,
        transports: [String]
    ) async -> Resource<RegisterSecurityKeyResult> {
        lastFinishRegistrationName = name
        return .success(
            RegisterSecurityKeyResult(
                securityKey: SecurityKeyInfo(
                    id: "k-1",
                    name: name,
                    createdAt: Date(timeIntervalSince1970: 1_766_145_600)
                ),
                recoveryCodes: ["code-1"]
            )
        )
    }

    func deleteSecurityKey(id: String) async -> Resource<Void> {
        lastDeletedKeyId = id
        return .success(())
    }

    func getSecurityPolicy() async -> Resource<SecurityPolicy> {
        let policy = SecurityPolicy(requireTwoFactorGlobal: false)
        currentSecurityPolicy = policy
        return .success(policy)
    }

    func updateSecurityPolicy(requireTwoFactorGlobal: Bool) async -> Resource<SecurityPolicy> {
        let policy = SecurityPolicy(requireTwoFactorGlobal: requireTwoFactorGlobal)
        currentSecurityPolicy = policy
        return .success(policy)
    }
}

final class FakeAdminOpsRepository: AdminOpsRepository, @unchecked Sendable {
    private var webhooks: [Webhook] = []
    var lastAuditQuery: (eventType: String?, actor: String?, limit: Int, cursor: String?)?
    var lastCreateWebhookParams: CreateWebhookParams?
    var lastCleanupRequest: StorageCleanupRequest?

    var currentWebhooks: [Webhook] { webhooks }

    func getAuditEvents(
        eventType: String?,
        actor: String?,
        limit: Int,
        cursor: String?
    ) async -> Resource<AuditPage> {
        lastAuditQuery = (eventType, actor, limit, cursor)
        return .success(AuditPage(events: [], nextCursor: nil))
    }

    func observeWebhooks() -> AsyncStream<[Webhook]> {
        AsyncStream { $0.yield(webhooks) }
    }

    func getWebhooks() async -> Resource<[Webhook]> { .success(webhooks) }

    func createWebhook(params: CreateWebhookParams) async -> Resource<Webhook> {
        lastCreateWebhookParams = params
        let hook = Webhook(
            id: "wh-1",
            name: params.name,
            preset: params.preset,
            url: params.url,
            hasSecret: params.secret != nil,
            events: params.events,
            isEnabled: params.isEnabled,
            createdAt: Date(timeIntervalSince1970: 1_766_145_600)
        )
        webhooks.append(hook)
        return .success(hook)
    }

    func updateWebhook(params: UpdateWebhookParams) async -> Resource<Webhook> {
        guard let existing = webhooks.first(where: { $0.id == params.id }) else {
            return .error(.notFound)
        }
        return .success(existing)
    }

    func deleteWebhook(id: String) async -> Resource<Void> {
        webhooks.removeAll { $0.id == id }
        return .success(())
    }

    func testWebhook(id: String) async -> Resource<WebhookTestResult> {
        .success(WebhookTestResult(ok: true, statusCode: 200, error: nil))
    }

    func getStorageStats() async -> Resource<StorageStats> {
        .success(
            StorageStats(
                dbBytes: 1024,
                uploadsBytes: 2048,
                thumbnailsBytes: 512,
                expiredOrRevokedSharesCount: 1,
                orphanUploadsCount: 0,
                orphanUploadsBytes: 0
            )
        )
    }

    func runStorageCleanup(request: StorageCleanupRequest) async -> Resource<StorageCleanupResult> {
        lastCleanupRequest = request
        return .success(StorageCleanupResult(freedBytes: 1024, removedItems: 1))
    }
}

final class FakeRootFolderRepository: RootFolderRepository, @unchecked Sendable {
    private var roots: [RootFolder] = []
    private var continuations: [UUID: AsyncStream<[RootFolder]>.Continuation] = [:]

    var currentRoots: [RootFolder] { roots }

    func observeRoots() -> AsyncStream<[RootFolder]> {
        let id = UUID()
        return AsyncStream { continuation in
            continuation.yield(roots)
            continuations[id] = continuation
        }
    }

    private func updateRoots(_ next: [RootFolder]) {
        roots = next
        for continuation in continuations.values {
            continuation.yield(next)
        }
    }

    func getRoots() async -> Resource<[RootFolder]> {
        .success(roots)
    }

    func addRoot(name: String?, path: String, isReadOnly: Bool) async -> Resource<RootFolder> {
        let root = RootFolder(
            id: "root-\(roots.count + 1)",
            name: name ?? "Folder",
            path: path,
            isStatic: false,
            createdAt: Date(timeIntervalSince1970: 1_766_145_600),
            isReadOnly: isReadOnly
        )
        updateRoots(roots + [root])
        return .success(root)
    }

    func updateRootReadOnly(id: String, isReadOnly: Bool) async -> Resource<RootFolder> {
        guard let existing = roots.first(where: { $0.id == id }) else {
            return .error(.notFound)
        }
        let updated = RootFolder(
            id: existing.id,
            name: existing.name,
            path: existing.path,
            isStatic: existing.isStatic,
            createdAt: existing.createdAt,
            isReadOnly: isReadOnly,
            isOsReadOnly: existing.isOsReadOnly
        )
        updateRoots(roots.map { $0.id == id ? updated : $0 })
        return .success(updated)
    }

    func deleteRoot(id: String) async -> Resource<Void> {
        updateRoots(roots.filter { $0.id != id })
        return .success(())
    }
}

final class FakeUserManagementRepository: UserManagementRepository, @unchecked Sendable {
    private var users: [UserAccount] = []
    private var invites: [UserInvite] = []
    var lastResetTwoFactorUserId: String?

    var currentUsers: [UserAccount] { users }
    var currentInvites: [UserInvite] { invites }

    func observeUsers() -> AsyncStream<[UserAccount]> {
        AsyncStream { $0.yield(users) }
    }

    func observeInvites() -> AsyncStream<[UserInvite]> {
        AsyncStream { $0.yield(invites) }
    }

    func getUsers() async -> Resource<[UserAccount]> { .success(users) }

    func createUser(
        username: String,
        password: String,
        role: UserRole,
        rootPermissions: [UserRootPermission],
        requireTwoFactor: Bool
    ) async -> Resource<UserAccount> {
        let user = UserAccount(
            id: "u-\(users.count + 1)",
            username: username,
            role: role,
            isActive: true,
            rootPermissions: rootPermissions,
            createdAt: Date(timeIntervalSince1970: 1_766_145_600),
            requireTwoFactor: requireTwoFactor
        )
        users.append(user)
        return .success(user)
    }

    func updateUser(
        id: String,
        role: UserRole?,
        isActive: Bool?,
        rootPermissions: [UserRootPermission]?,
        requireTwoFactor: Bool?
    ) async -> Resource<UserAccount> {
        guard let existing = users.first(where: { $0.id == id }) else {
            return .error(.notFound)
        }
        return .success(existing)
    }

    func resetUserPassword(id: String, newPassword: String) async -> Resource<Void> { .success(()) }

    func resetUserTwoFactor(id: String) async -> Resource<Void> {
        lastResetTwoFactorUserId = id
        return .success(())
    }

    func deleteUser(id: String) async -> Resource<Void> {
        users.removeAll { $0.id == id }
        return .success(())
    }

    func getInvites() async -> Resource<[UserInvite]> { .success(invites) }

    func createInvite(
        role: UserRole,
        rootPermissions: [UserRootPermission],
        expiresInSeconds: Int64?
    ) async -> Resource<CreatedInvite> {
        .success(
            CreatedInvite(
                id: "inv-1",
                token: "tok-1",
                role: role,
                rootPermissions: rootPermissions,
                expiresAt: Date(timeIntervalSince1970: 1_766_232_000),
                createdAt: Date(timeIntervalSince1970: 1_766_145_600)
            )
        )
    }

    func deleteInvite(id: String) async -> Resource<Void> { .success(()) }
}
