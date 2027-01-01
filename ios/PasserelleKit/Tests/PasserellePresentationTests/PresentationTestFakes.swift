import Foundation
@testable import PasserelleDomain

private extension NSLock {
    func withLock<T>(_ body: () -> T) -> T {
        lock()
        defer { unlock() }
        return body()
    }
}

final class FakeBroadcaster<Value: Sendable>: @unchecked Sendable {
    private let lock = NSLock()
    private var _value: Value
    private var continuations: [UUID: AsyncStream<Value>.Continuation] = [:]

    init(_ initial: Value) {
        self._value = initial
    }

    var value: Value {
        lock.withLock { _value }
    }

    func stream() -> AsyncStream<Value> {
        let id = UUID()
        return AsyncStream { continuation in
            let snapshot: Value = lock.withLock {
                continuations[id] = continuation
                return _value
            }
            continuation.yield(snapshot)
            continuation.onTermination = { [weak self] _ in
                self?.remove(id: id)
            }
        }
    }

    func set(_ next: Value) {
        let targets: [AsyncStream<Value>.Continuation] = lock.withLock {
            _value = next
            return Array(continuations.values)
        }
        for c in targets {
            c.yield(next)
        }
    }

    private func remove(id: UUID) {
        lock.withLock {
            _ = continuations.removeValue(forKey: id)
        }
    }
}

final class PresentationFakeAuthRepository: AuthRepository, @unchecked Sendable {
    private let lock = NSLock()
    private let isAuthenticatedBroadcaster = FakeBroadcaster(false)
    private let currentUserBroadcaster = FakeBroadcaster<CurrentUser?>(nil)

    var nextAuthStatusResult: Resource<AuthStatus> = .success(AuthStatus(needsSetup: false))
    var nextLoginResult: Resource<LoginResult> = .success(
        .authenticated(
            session: AuthSession(
                accessToken: "acc-1",
                refreshToken: "ref-1",
                expiresInSeconds: 900,
                publicBaseUrl: "https://files.example.com"
            )
        )
    )
    var nextSetupResult: Resource<AuthSession> = .success(
        AuthSession(
            accessToken: "acc-admin",
            refreshToken: "ref-admin",
            expiresInSeconds: 900,
            publicBaseUrl: "https://files.example.com"
        )
    )
    var nextPreviewInviteResult: Resource<InvitePreview> = .success(
        InvitePreview(
            role: .user,
            rootPermissions: [UserRootPermission(rootName: "Docs", canWrite: false)],
            expiresAt: Date(timeIntervalSince1970: 1_800_000_000)
        )
    )
    var nextAcceptInviteResult: Resource<LoginResult> = .success(
        .authenticated(
            session: AuthSession(
                accessToken: "acc-inv",
                refreshToken: "ref-inv",
                expiresInSeconds: 900,
                publicBaseUrl: "https://files.example.com"
            )
        )
    )
    var nextLogoutResult: Resource<Void> = .success(())
    var nextSessionsResult: Resource<[UserSessionInfo]> = .success([])
    var nextChangePasswordResult: Resource<Void> = .success(())

    private(set) var lastStatusServerUrl: String?
    private(set) var lastLoginArgs: (serverUrl: String, username: String, password: String, deviceName: String)?
    private(set) var lastSetupArgs: (serverUrl: String, username: String, password: String, deviceName: String)?
    private(set) var lastPreviewInviteArgs: (serverUrl: String, token: String)?
    private(set) var lastAcceptInviteArgs: (serverUrl: String, token: String, username: String, password: String, deviceName: String)?
    private(set) var revokedSessionIds: [String] = []
    private(set) var revokeOthersCallCount = 0
    private(set) var logoutCallCount = 0

    var currentIsAuthenticated: Bool { isAuthenticatedBroadcaster.value }
    var currentUser: CurrentUser? { currentUserBroadcaster.value }

    func setCurrentUser(_ user: CurrentUser?) {
        currentUserBroadcaster.set(user)
    }

    func setSessions(_ sessions: [UserSessionInfo]) {
        nextSessionsResult = .success(sessions)
    }

    func observeIsAuthenticated() -> AsyncStream<Bool> {
        isAuthenticatedBroadcaster.stream()
    }

    func observeCurrentUser() -> AsyncStream<CurrentUser?> {
        currentUserBroadcaster.stream()
    }

    func getAuthStatus(serverUrl: String) async -> Resource<AuthStatus> {
        lock.withLock { lastStatusServerUrl = serverUrl }
        return nextAuthStatusResult
    }

    func setupFirstAdmin(
        serverUrl: String,
        username: String,
        password: String,
        deviceName: String
    ) async -> Resource<AuthSession> {
        lock.withLock { lastSetupArgs = (serverUrl, username, password, deviceName) }
        if case .success = nextSetupResult {
            isAuthenticatedBroadcaster.set(true)
        }
        return nextSetupResult
    }

    func login(
        serverUrl: String,
        username: String,
        password: String,
        deviceName: String
    ) async -> Resource<LoginResult> {
        lock.withLock { lastLoginArgs = (serverUrl, username, password, deviceName) }
        if case .success(let result) = nextLoginResult, case .authenticated = result {
            isAuthenticatedBroadcaster.set(true)
        }
        return nextLoginResult
    }

    func logout() async -> Resource<Void> {
        lock.withLock { logoutCallCount += 1 }
        if case .success = nextLogoutResult {
            isAuthenticatedBroadcaster.set(false)
            currentUserBroadcaster.set(nil)
        }
        return nextLogoutResult
    }

    func refreshCurrentUser() async -> Resource<CurrentUser> {
        if let user = currentUserBroadcaster.value {
            return .success(user)
        }
        let defaultUser = CurrentUser(
            id: "user-1",
            username: "admin",
            role: .admin,
            rootPermissions: [],
            createdAt: Date(timeIntervalSince1970: 1_766_145_600)
        )
        currentUserBroadcaster.set(defaultUser)
        return .success(defaultUser)
    }

    func changePassword(currentPassword: String, newPassword: String) async -> Resource<Void> {
        nextChangePasswordResult
    }

    func getSessions() async -> Resource<[UserSessionInfo]> {
        nextSessionsResult
    }

    func revokeSession(sessionId: String) async -> Resource<Void> {
        lock.withLock { revokedSessionIds.append(sessionId) }
        return .success(())
    }

    func revokeOtherSessions() async -> Resource<Void> {
        lock.withLock { revokeOthersCallCount += 1 }
        return .success(())
    }

    func previewInvite(serverUrl: String, token: String) async -> Resource<InvitePreview> {
        lock.withLock { lastPreviewInviteArgs = (serverUrl, token) }
        return nextPreviewInviteResult
    }

    func acceptInvite(
        serverUrl: String,
        token: String,
        username: String,
        password: String,
        deviceName: String
    ) async -> Resource<LoginResult> {
        lock.withLock { lastAcceptInviteArgs = (serverUrl, token, username, password, deviceName) }
        return nextAcceptInviteResult
    }
}

final class PresentationFakeTwoFactorRepository: TwoFactorRepository, @unchecked Sendable {
    private let lock = NSLock()
    private let statusBroadcaster = FakeBroadcaster<TwoFactorStatus?>(nil)
    private let policyBroadcaster = FakeBroadcaster<SecurityPolicy?>(nil)

    var nextVerifyLoginResult: Resource<AuthSession> = .success(
        AuthSession(accessToken: "acc-2fa", refreshToken: "ref-2fa", expiresInSeconds: 900, publicBaseUrl: "https://files.example.com")
    )
    var nextOnboardingSetupTotpResult: Resource<TotpSetupData> = .success(
        TotpSetupData(secret: "BASE32SECRET", otpauthUri: "otpauth://totp/Passerelle:alice?secret=BASE32SECRET", qrSvg: "<svg/>")
    )
    var nextOnboardingConfirmResult: Resource<OnboardingTwoFactorResult> = .success(
        OnboardingTwoFactorResult(
            session: AuthSession(accessToken: "acc-onb", refreshToken: "ref-onb", expiresInSeconds: 900, publicBaseUrl: "https://files.example.com"),
            recoveryCodes: ["REC-1111", "REC-2222"]
        )
    )
    var nextConfirmTotpResult: Resource<[String]> = .success(["REC-A", "REC-B"])
    var nextUpdatePolicyResult: Resource<SecurityPolicy>?

    private(set) var lastVerifyLoginCall: (serverUrl: String, challengeToken: String, method: TwoFactorMethod, code: String)?
    private(set) var completedOnboardingSession: AuthSession?
    private(set) var lastDeletedKeyId: String?

    var currentTwoFactorStatus: TwoFactorStatus? { statusBroadcaster.value }
    var currentSecurityPolicy: SecurityPolicy? { policyBroadcaster.value }

    func setStatus(_ status: TwoFactorStatus?) {
        statusBroadcaster.set(status)
    }

    func setPolicy(_ policy: SecurityPolicy?) {
        policyBroadcaster.set(policy)
    }

    func observeTwoFactorStatus() -> AsyncStream<TwoFactorStatus?> {
        statusBroadcaster.stream()
    }

    func observeSecurityPolicy() -> AsyncStream<SecurityPolicy?> {
        policyBroadcaster.stream()
    }

    func verifyLoginCode(serverUrl: String, challengeToken: String, method: TwoFactorMethod, code: String) async -> Resource<AuthSession> {
        lock.withLock { lastVerifyLoginCall = (serverUrl, challengeToken, method, code) }
        return nextVerifyLoginResult
    }

    func startLoginWebAuthn(serverUrl: String, challengeToken: String) async -> Resource<WebAuthnAssertionChallenge> {
        .success(WebAuthnAssertionChallenge(challengeId: "cid-login", challenge: "chg", rpId: "files.example.com", allowCredentials: [], timeout: 60_000, userVerification: "preferred"))
    }

    func finishLoginWebAuthn(serverUrl: String, challengeToken: String, challengeId: String, credentialId: String, clientDataJson: String, authenticatorData: String, signature: String) async -> Resource<AuthSession> {
        nextVerifyLoginResult
    }

    func onboardingSetupTotp(serverUrl: String, challengeToken: String) async -> Resource<TotpSetupData> {
        nextOnboardingSetupTotpResult
    }

    func onboardingConfirmTotp(serverUrl: String, challengeToken: String, code: String) async -> Resource<OnboardingTwoFactorResult> {
        nextOnboardingConfirmResult
    }

    func onboardingStartWebAuthn(serverUrl: String, challengeToken: String) async -> Resource<WebAuthnCreationChallenge> {
        .success(
            WebAuthnCreationChallenge(
                challengeId: "cid-onb",
                challenge: "chg",
                rpName: "Passerelle",
                rpId: "files.example.com",
                userId: "u-1",
                userName: "alice",
                userDisplayName: "alice",
                pubKeyCredParams: [],
                excludeCredentials: [],
                residentKey: "discouraged",
                userVerification: "preferred",
                timeout: 60_000,
                attestation: "none"
            )
        )
    }

    func onboardingFinishWebAuthn(serverUrl: String, challengeToken: String, challengeId: String, name: String, credentialId: String, clientDataJson: String, attestationObject: String, transports: [String]) async -> Resource<OnboardingTwoFactorResult> {
        nextOnboardingConfirmResult
    }

    func completeOnboardingSession(session: AuthSession) async {
        lock.withLock { completedOnboardingSession = session }
    }

    func getTwoFactorStatus() async -> Resource<TwoFactorStatus> {
        let resolved = statusBroadcaster.value ?? TwoFactorStatus(
            twoFactorEnabled: false,
            totpEnabled: false,
            recoveryCodesRemaining: 0,
            requireTwoFactor: false,
            globalRequireTwoFactor: false,
            securityKeys: []
        )
        statusBroadcaster.set(resolved)
        return .success(resolved)
    }

    func setupTotp() async -> Resource<TotpSetupData> {
        nextOnboardingSetupTotpResult
    }

    func confirmTotp(code: String) async -> Resource<[String]> {
        if case .success(let codes) = nextConfirmTotpResult {
            let current = statusBroadcaster.value
            statusBroadcaster.set(
                TwoFactorStatus(
                    twoFactorEnabled: true,
                    totpEnabled: true,
                    recoveryCodesRemaining: codes.count,
                    requireTwoFactor: current?.requireTwoFactor ?? false,
                    globalRequireTwoFactor: current?.globalRequireTwoFactor ?? false,
                    securityKeys: current?.securityKeys ?? []
                )
            )
        }
        return nextConfirmTotpResult
    }

    func disableTotp(currentPassword: String) async -> Resource<Void> {
        let current = statusBroadcaster.value
        statusBroadcaster.set(
            TwoFactorStatus(
                twoFactorEnabled: !(current?.securityKeys.isEmpty ?? true),
                totpEnabled: false,
                recoveryCodesRemaining: 0,
                requireTwoFactor: current?.requireTwoFactor ?? false,
                globalRequireTwoFactor: current?.globalRequireTwoFactor ?? false,
                securityKeys: current?.securityKeys ?? []
            )
        )
        return .success(())
    }

    func regenerateRecoveryCodes(currentPassword: String) async -> Resource<[String]> {
        .success(["NEW-1", "NEW-2"])
    }

    func startWebAuthnRegistration() async -> Resource<WebAuthnCreationChallenge> {
        .success(
            WebAuthnCreationChallenge(
                challengeId: "cid-reg",
                challenge: "chg",
                rpName: "Passerelle",
                rpId: "files.example.com",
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

    func finishWebAuthnRegistration(challengeId: String, name: String, credentialId: String, clientDataJson: String, attestationObject: String, transports: [String]) async -> Resource<RegisterSecurityKeyResult> {
        .success(
            RegisterSecurityKeyResult(
                securityKey: SecurityKeyInfo(id: "key-1", name: name, createdAt: Date(timeIntervalSince1970: 1_766_145_600)),
                recoveryCodes: []
            )
        )
    }

    func deleteSecurityKey(id: String) async -> Resource<Void> {
        lock.withLock { lastDeletedKeyId = id }
        return .success(())
    }

    func getSecurityPolicy() async -> Resource<SecurityPolicy> {
        let policy = policyBroadcaster.value ?? SecurityPolicy(requireTwoFactorGlobal: false)
        policyBroadcaster.set(policy)
        return .success(policy)
    }

    func updateSecurityPolicy(requireTwoFactorGlobal: Bool) async -> Resource<SecurityPolicy> {
        if let nextUpdatePolicyResult {
            return nextUpdatePolicyResult
        }
        let policy = SecurityPolicy(requireTwoFactorGlobal: requireTwoFactorGlobal)
        policyBroadcaster.set(policy)
        return .success(policy)
    }
}

final class PresentationFakeFileRepository: FileRepository, @unchecked Sendable {
    private let lock = NSLock()
    var directoriesByPath: [String: DirectoryContent] = [:]
    var searchEntries: [FileItem] = []
    var textFilesByPath: [String: FileTextContent] = [:]
    var nextRenameError: AppError?
    var nextWriteTextError: AppError?
    var lastBrowseQuery: (path: String, sortBy: SortOption, sortOrder: SortDirection, showHidden: Bool)?
    var lastSearchQuery: (query: String, path: String, showHidden: Bool, category: FileCategory?, sortBy: SortOption, sortOrder: SortDirection, refresh: Bool)?
    var lastRenameCall: (path: String, newName: String, overwrite: Bool)?
    var lastDeletePaths: [String]?
    var lastCreateDirCall: (parentPath: String, name: String)?
    var lastWriteTextCall: (path: String, content: String, expectedModifiedAt: Date?)?

    func getCachedRootDirectory() -> DirectoryContent? { nil }
    func getCachedDirectory(path: String, sortBy: SortOption, sortOrder: SortDirection, showHidden: Bool) -> DirectoryContent? { nil }

    func browse(path: String, sortBy: SortOption, sortOrder: SortDirection, showHidden: Bool) async -> Resource<DirectoryContent> {
        lock.withLock { lastBrowseQuery = (path, sortBy, sortOrder, showHidden) }
        if let dir = lock.withLock({ directoriesByPath[path] }) {
            let sorted = dir.entries.sorted { lhs, rhs in
                if lhs.isDirectory != rhs.isDirectory {
                    return lhs.isDirectory
                }
                let ascending: Bool
                switch sortBy {
                case .name:
                    ascending = lhs.name.localizedCaseInsensitiveCompare(rhs.name) == .orderedAscending
                case .size:
                    ascending = (lhs.sizeBytes ?? 0) < (rhs.sizeBytes ?? 0)
                case .modifiedAt:
                    ascending = lhs.modifiedAt < rhs.modifiedAt
                }
                return sortOrder == .asc ? ascending : !ascending
            }
            return .success(
                DirectoryContent(
                    currentPath: dir.currentPath,
                    parentPath: dir.parentPath,
                    breadcrumbs: dir.breadcrumbs,
                    entries: sorted,
                    isWritable: dir.isWritable
                )
            )
        }
        return .success(DirectoryContent(currentPath: path, parentPath: nil, breadcrumbs: [Breadcrumb(name: "Racine", path: "")], entries: []))
    }

    func search(query: String, path: String, showHidden: Bool, category: FileCategory?, sortBy: SortOption, sortOrder: SortDirection, limit: Int?, refresh: Bool) async -> Resource<SearchResult> {
        lock.withLock { lastSearchQuery = (query, path, showHidden, category, sortBy, sortOrder, refresh) }
        let matched = searchEntries.filter { item in
            item.name.localizedCaseInsensitiveContains(query)
        }
        return .success(SearchResult(query: query, entries: matched, totalCount: matched.count, truncated: false))
    }

    func getThumbnail(path: String) async -> Resource<Data> { .success(Data([1, 2, 3])) }
    func getFileBytes(path: String) async -> Resource<Data> { .success(Data([4, 5, 6])) }
    func getDirectDownloadUrl(path: String, inline: Bool) async -> Resource<String> { .success("https://files.example.com/d/\(path)") }

    func renameFile(path: String, newName: String, overwrite: Bool) async -> Resource<FileRenameResult> {
        lock.withLock { lastRenameCall = (path, newName, overwrite) }
        if let err = lock.withLock({ nextRenameError }) {
            return .error(err)
        }
        let parent = path.contains("/") ? String(path.split(separator: "/").dropLast().joined(separator: "/")) : ""
        let newPath = parent.isEmpty ? newName : "\(parent)/\(newName)"
        return .success(
            FileRenameResult(
                entry: FileItem(
                    name: newName,
                    path: newPath,
                    isDirectory: false,
                    sizeBytes: 128,
                    modifiedAt: Date(timeIntervalSince1970: 1_766_145_600),
                    mimeType: "text/plain",
                    hasThumbnail: false,
                    activeShareCount: 0
                ),
                updatedShareCount: 1
            )
        )
    }

    func previewDelete(paths: [String]) async -> Resource<FileDeletePreview> {
        .success(FileDeletePreview(affectedShareCount: 1))
    }

    func deleteFiles(paths: [String]) async -> Resource<FileDeleteResult> {
        lock.withLock { lastDeletePaths = paths }
        return .success(FileDeleteResult(deletedCount: Int64(paths.count), revokedShareCount: 1))
    }

    func copyFiles(paths: [String], destinationDir: String, overwrite: Bool) async -> Resource<[FileItem]> {
        .success([])
    }

    func moveFiles(paths: [String], destinationDir: String, overwrite: Bool) async -> Resource<FileMoveResult> {
        .success(FileMoveResult(entries: [], updatedShareCount: 0))
    }

    func createDirectory(parentPath: String, name: String) async -> Resource<FileItem> {
        lock.withLock { lastCreateDirCall = (parentPath, name) }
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

    func uploadFiles(destinationDir: String, files: [UploadFilePayload], overwrite: Bool, onProgress: @Sendable (UploadProgress) -> Void) async -> Resource<[FileItem]> {
        onProgress(UploadProgress(completedFiles: files.count, totalFiles: files.count, currentFileName: files.first?.name ?? ""))
        return .success([])
    }

    func readTextFile(path: String) async -> Resource<FileTextContent> {
        if let doc = lock.withLock({ textFilesByPath[path] }) {
            return .success(doc)
        }
        return .success(
            FileTextContent(
                path: path,
                name: path.split(separator: "/").last.map(String.init) ?? path,
                content: "initial text",
                sizeBytes: 12,
                modifiedAt: Date(timeIntervalSince1970: 1_766_145_600),
                isWritable: true
            )
        )
    }

    func writeTextFile(path: String, content: String, expectedModifiedAt: Date?) async -> Resource<FileItem> {
        lock.withLock { lastWriteTextCall = (path, content, expectedModifiedAt) }
        if let err = lock.withLock({ nextWriteTextError }) {
            return .error(err)
        }
        return .success(
            FileItem(
                name: path.split(separator: "/").last.map(String.init) ?? path,
                path: path,
                isDirectory: false,
                sizeBytes: Int64(content.utf8.count),
                modifiedAt: Date(timeIntervalSince1970: 1_766_149_200),
                mimeType: "text/plain",
                hasThumbnail: false,
                activeShareCount: 0
            )
        )
    }
}

final class PresentationFakeShareRepository: ShareRepository, @unchecked Sendable {
    private let broadcaster: FakeBroadcaster<[ShareLink]>
    private let lock = NSLock()
    private(set) var lastCreateParams: CreateShareParams?

    init(initialShares: [ShareLink] = []) {
        self.broadcaster = FakeBroadcaster(initialShares)
    }

    var currentShares: [ShareLink] { broadcaster.value }

    func setShares(_ shares: [ShareLink]) {
        broadcaster.set(shares)
    }

    func observeShares() -> AsyncStream<[ShareLink]> {
        broadcaster.stream()
    }

    func createShare(params: CreateShareParams) async -> Resource<ShareLink> {
        lock.withLock { lastCreateParams = params }
        let next = ShareLink(
            id: "s-\(broadcaster.value.count + 1)",
            slug: params.customSlug ?? "slug-\(broadcaster.value.count + 1)",
            publicUrl: "https://files.example.com/\(params.customSlug ?? "slug-\(broadcaster.value.count + 1)")",
            directDownloadUrl: "https://files.example.com/d/\(params.customSlug ?? "slug-\(broadcaster.value.count + 1)")",
            targetName: params.relativePath.split(separator: "/").last.map(String.init) ?? params.relativePath,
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
        broadcaster.set([next] + broadcaster.value)
        return .success(next)
    }

    func createCollectionShare(params: CreateCollectionShareParams) async -> Resource<ShareLink> {
        let next = ShareLink(
            id: "s-col-\(broadcaster.value.count + 1)",
            slug: params.customSlug ?? "col-slug",
            publicUrl: "https://files.example.com/col-slug",
            directDownloadUrl: "https://files.example.com/d/col-slug",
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
        broadcaster.set([next] + broadcaster.value)
        return .success(next)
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
    ) async -> Resource<Share> {
        let slug = customSlug ?? "txt-\(broadcaster.value.count + 1)"
        let next = ShareLink(
            id: "s-txt-\(broadcaster.value.count + 1)",
            slug: slug,
            publicUrl: "https://files.example.com/\(slug)",
            directDownloadUrl: "https://files.example.com/d/\(slug)",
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
        broadcaster.set([next] + broadcaster.value)
        return .success(next)
    }

    func uploadAndShareFile(
        fileName: String,
        mimeType: String?,
        fileBytes: Data,
        customSlug: String?,
        password: String?,
        expiresInSeconds: Int64?,
        maxDownloads: Int64?
    ) async -> Resource<Share> {
        let slug = customSlug ?? "up-\(broadcaster.value.count + 1)"
        let next = ShareLink(
            id: "s-up-\(broadcaster.value.count + 1)",
            slug: slug,
            publicUrl: "https://files.example.com/\(slug)",
            directDownloadUrl: "https://files.example.com/d/\(slug)",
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
        broadcaster.set([next] + broadcaster.value)
        return .success(next)
    }

    func getShares(path: String?, activeOnly: Bool) async -> Resource<[ShareLink]> {
        let filtered = broadcaster.value.filter { share in
            let matchesPath = path == nil || path?.isEmpty == true || share.relativePath == path
            let matchesActive = !activeOnly || share.isActive
            return matchesPath && matchesActive
        }
        return .success(filtered)
    }

    func updateShare(params: UpdateShareParams) async -> Resource<ShareLink> {
        guard let existing = broadcaster.value.first(where: { $0.id == params.id }) else {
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
            allowFolderBrowse: params.allowFolderBrowse ?? existing.allowFolderBrowse,
            hasPassword: params.clearPassword ? false : (params.newPassword != nil || existing.hasPassword),
            expiresAt: params.clearExpiration ? nil : (params.expiresAt ?? existing.expiresAt),
            maxDownloads: params.clearMaxDownloads ? nil : (params.maxDownloads ?? existing.maxDownloads),
            downloadCount: existing.downloadCount,
            isRevoked: isRevoked,
            isActive: !isRevoked,
            createdAt: existing.createdAt,
            lastAccessedAt: existing.lastAccessedAt
        )
        broadcaster.set(broadcaster.value.map { $0.id == params.id ? updated : $0 })
        return .success(updated)
    }

    func deleteShare(id: String) async -> Resource<Void> {
        broadcaster.set(broadcaster.value.filter { $0.id != id })
        return .success(())
    }

    func getShareQrSvg(id: String) async -> Resource<String> {
        .success("<svg data-id=\"\(id)\"/>")
    }
}

final class PresentationFakeRootFolderRepository: RootFolderRepository, @unchecked Sendable {
    private let broadcaster: FakeBroadcaster<[RootFolder]>

    init(initialRoots: [RootFolder] = []) {
        self.broadcaster = FakeBroadcaster(initialRoots)
    }

    var currentRoots: [RootFolder] { broadcaster.value }

    func observeRoots() -> AsyncStream<[RootFolder]> {
        broadcaster.stream()
    }

    func getRoots() async -> Resource<[RootFolder]> {
        .success(broadcaster.value)
    }

    func addRoot(name: String?, path: String, isReadOnly: Bool) async -> Resource<RootFolder> {
        let root = RootFolder(
            id: "root-\(broadcaster.value.count + 1)",
            name: name ?? "Folder",
            path: path,
            isStatic: false,
            createdAt: Date(timeIntervalSince1970: 1_766_145_600),
            isReadOnly: isReadOnly
        )
        broadcaster.set(broadcaster.value + [root])
        return .success(root)
    }

    func updateRootReadOnly(id: String, isReadOnly: Bool) async -> Resource<RootFolder> {
        guard let existing = broadcaster.value.first(where: { $0.id == id }) else {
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
        broadcaster.set(broadcaster.value.map { $0.id == id ? updated : $0 })
        return .success(updated)
    }

    func deleteRoot(id: String) async -> Resource<Void> {
        broadcaster.set(broadcaster.value.filter { $0.id != id })
        return .success(())
    }
}

final class PresentationFakeFileRequestRepository: FileRequestRepository, @unchecked Sendable {
    private let broadcaster: FakeBroadcaster<[FileRequest]>

    init(initialRequests: [FileRequest] = []) {
        self.broadcaster = FakeBroadcaster(initialRequests)
    }

    var currentFileRequests: [FileRequest] { broadcaster.value }

    func observeFileRequests() -> AsyncStream<[FileRequest]> {
        broadcaster.stream()
    }

    func getFileRequests() async -> Resource<[FileRequest]> {
        .success(broadcaster.value)
    }

    func createFileRequest(params: CreateFileRequestParams) async -> Resource<FileRequest> {
        let created = FileRequest(
            id: "req-\(broadcaster.value.count + 1)",
            slug: params.customSlug ?? "req-slug",
            publicUrl: "https://files.example.com/r/\(params.customSlug ?? "req-slug")",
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
        broadcaster.set([created] + broadcaster.value)
        return .success(created)
    }

    func updateFileRequest(params: UpdateFileRequestParams) async -> Resource<FileRequest> {
        guard let existing = broadcaster.value.first(where: { $0.id == params.id }) else {
            return .error(.notFound)
        }
        let isRevoked = params.isRevoked ?? existing.isRevoked
        let updated = FileRequest(
            id: existing.id,
            slug: existing.slug,
            publicUrl: existing.publicUrl,
            title: params.title ?? existing.title,
            description: params.clearDescription ? nil : (params.description ?? existing.description),
            destinationPath: existing.destinationPath,
            hasPassword: params.clearPassword ? false : (params.newPassword != nil || existing.hasPassword),
            expiresAt: params.clearExpiration ? nil : (params.expiresAt ?? existing.expiresAt),
            maxFiles: params.clearMaxFiles ? nil : (params.maxFiles ?? existing.maxFiles),
            uploadedFilesCount: existing.uploadedFilesCount,
            maxFileSizeBytes: params.clearMaxFileSizeBytes ? nil : (params.maxFileSizeBytes ?? existing.maxFileSizeBytes),
            maxTotalBytes: params.clearMaxTotalBytes ? nil : (params.maxTotalBytes ?? existing.maxTotalBytes),
            uploadedTotalBytes: existing.uploadedTotalBytes,
            allowedExtensions: params.clearAllowedExtensions ? [] : (params.allowedExtensions ?? existing.allowedExtensions),
            isRevoked: isRevoked,
            isActive: !isRevoked,
            createdAt: existing.createdAt,
            lastUploadAt: existing.lastUploadAt,
            createdByUsername: existing.createdByUsername
        )
        broadcaster.set(broadcaster.value.map { $0.id == params.id ? updated : $0 })
        return .success(updated)
    }

    func deleteFileRequest(id: String) async -> Resource<Void> {
        broadcaster.set(broadcaster.value.filter { $0.id != id })
        return .success(())
    }

    func getFileRequestQrSvg(id: String) async -> Resource<String> {
        .success("<svg data-req=\"\(id)\"/>")
    }
}

final class PresentationFakeUserManagementRepository: UserManagementRepository, @unchecked Sendable {
    private let usersBroadcaster = FakeBroadcaster<[UserAccount]>([])
    private let invitesBroadcaster = FakeBroadcaster<[UserInvite]>([])

    var currentUsers: [UserAccount] { usersBroadcaster.value }
    var currentInvites: [UserInvite] { invitesBroadcaster.value }

    func observeUsers() -> AsyncStream<[UserAccount]> { usersBroadcaster.stream() }
    func observeInvites() -> AsyncStream<[UserInvite]> { invitesBroadcaster.stream() }
    func getUsers() async -> Resource<[UserAccount]> { .success(usersBroadcaster.value) }

    func createUser(username: String, password: String, role: UserRole, rootPermissions: [UserRootPermission], requireTwoFactor: Bool) async -> Resource<UserAccount> {
        let user = UserAccount(id: "u-\(usersBroadcaster.value.count + 1)", username: username, role: role, isActive: true, rootPermissions: rootPermissions, createdAt: Date(timeIntervalSince1970: 1_766_145_600), requireTwoFactor: requireTwoFactor)
        usersBroadcaster.set(usersBroadcaster.value + [user])
        return .success(user)
    }

    func updateUser(id: String, role: UserRole?, isActive: Bool?, rootPermissions: [UserRootPermission]?, requireTwoFactor: Bool?) async -> Resource<UserAccount> {
        guard let existing = usersBroadcaster.value.first(where: { $0.id == id }) else { return .error(.notFound) }
        return .success(existing)
    }

    func resetUserPassword(id: String, newPassword: String) async -> Resource<Void> { .success(()) }
    func resetUserTwoFactor(id: String) async -> Resource<Void> { .success(()) }

    func deleteUser(id: String) async -> Resource<Void> {
        usersBroadcaster.set(usersBroadcaster.value.filter { $0.id != id })
        return .success(())
    }

    func getInvites() async -> Resource<[UserInvite]> { .success(invitesBroadcaster.value) }

    func createInvite(role: UserRole, rootPermissions: [UserRootPermission], expiresInSeconds: Int64?) async -> Resource<CreatedInvite> {
        .success(CreatedInvite(id: "inv-1", token: "tok-1", role: role, rootPermissions: rootPermissions, expiresAt: Date(timeIntervalSince1970: 1_800_000_000), createdAt: Date(timeIntervalSince1970: 1_766_145_600)))
    }

    func deleteInvite(id: String) async -> Resource<Void> {
        invitesBroadcaster.set(invitesBroadcaster.value.filter { $0.id != id })
        return .success(())
    }
}

final class PresentationFakeAdminOpsRepository: AdminOpsRepository, @unchecked Sendable {
    private let lock = NSLock()
    private let webhooksBroadcaster: FakeBroadcaster<[Webhook]>

    var nextTestWebhookResult: Resource<WebhookTestResult> = .success(WebhookTestResult(ok: true, statusCode: 204, error: nil))
    var nextStorageStatsResult: Resource<StorageStats> = .success(
        StorageStats(dbBytes: 4096, uploadsBytes: 8192, thumbnailsBytes: 1024, expiredOrRevokedSharesCount: 2, orphanUploadsCount: 1, orphanUploadsBytes: 512)
    )
    var nextCleanupResult: Resource<StorageCleanupResult> = .success(StorageCleanupResult(freedBytes: 1536, removedItems: 3))
    private(set) var lastTestedWebhookId: String?
    private(set) var lastCleanupRequest: StorageCleanupRequest?

    init(initialWebhooks: [Webhook] = []) {
        self.webhooksBroadcaster = FakeBroadcaster(initialWebhooks)
    }

    var currentWebhooks: [Webhook] { webhooksBroadcaster.value }

    func getAuditEvents(eventType: String?, actor: String?, limit: Int, cursor: String?) async -> Resource<AuditPage> {
        .success(AuditPage(events: [], nextCursor: nil))
    }

    func observeWebhooks() -> AsyncStream<[Webhook]> {
        webhooksBroadcaster.stream()
    }

    func getWebhooks() async -> Resource<[Webhook]> {
        .success(webhooksBroadcaster.value)
    }

    func createWebhook(params: CreateWebhookParams) async -> Resource<Webhook> {
        let hook = Webhook(
            id: "wh-\(webhooksBroadcaster.value.count + 1)",
            name: params.name,
            preset: params.preset,
            url: params.url,
            hasSecret: params.secret != nil,
            events: params.events,
            isEnabled: params.isEnabled,
            createdAt: Date(timeIntervalSince1970: 1_766_145_600)
        )
        webhooksBroadcaster.set(webhooksBroadcaster.value + [hook])
        return .success(hook)
    }

    func updateWebhook(params: UpdateWebhookParams) async -> Resource<Webhook> {
        guard let existing = webhooksBroadcaster.value.first(where: { $0.id == params.id }) else {
            return .error(.notFound)
        }
        let updated = Webhook(
            id: existing.id,
            name: params.name ?? existing.name,
            preset: params.preset ?? existing.preset,
            url: params.url ?? existing.url,
            hasSecret: params.clearSecret ? false : (params.secret != nil || existing.hasSecret),
            events: params.events ?? existing.events,
            isEnabled: params.isEnabled ?? existing.isEnabled,
            lastStatus: existing.lastStatus,
            lastError: existing.lastError,
            lastTriggeredAt: existing.lastTriggeredAt,
            createdAt: existing.createdAt
        )
        webhooksBroadcaster.set(webhooksBroadcaster.value.map { $0.id == params.id ? updated : $0 })
        return .success(updated)
    }

    func deleteWebhook(id: String) async -> Resource<Void> {
        webhooksBroadcaster.set(webhooksBroadcaster.value.filter { $0.id != id })
        return .success(())
    }

    func testWebhook(id: String) async -> Resource<WebhookTestResult> {
        lock.withLock { lastTestedWebhookId = id }
        return nextTestWebhookResult
    }

    func getStorageStats() async -> Resource<StorageStats> {
        nextStorageStatsResult
    }

    func runStorageCleanup(request: StorageCleanupRequest) async -> Resource<StorageCleanupResult> {
        lock.withLock { lastCleanupRequest = request }
        return nextCleanupResult
    }
}

final class PresentationFakeApiTokenRepository: ApiTokenRepository, @unchecked Sendable {
    private let broadcaster = FakeBroadcaster<[ApiTokenInfo]>([])
    private(set) var lastDeletedTokenId: String?
    private let lock = NSLock()

    var currentTokens: [ApiTokenInfo] { broadcaster.value }

    func observeTokens() -> AsyncStream<[ApiTokenInfo]> {
        broadcaster.stream()
    }

    func getTokens() async -> Resource<[ApiTokenInfo]> {
        .success(broadcaster.value)
    }

    func createToken(name: String, scopes: [ApiTokenScope], expiresInSeconds: Int64?) async -> Resource<CreatedApiToken> {
        let info = ApiTokenInfo(
            id: "tok-\(broadcaster.value.count + 1)",
            name: name,
            tokenPrefix: "pat_1234",
            scopes: scopes,
            expiresAt: nil,
            lastUsedAt: nil,
            createdAt: Date(timeIntervalSince1970: 1_766_145_600)
        )
        broadcaster.set([info] + broadcaster.value)
        return .success(CreatedApiToken(token: info, secret: "pat_1234_secret"))
    }

    func deleteToken(id: String) async -> Resource<Void> {
        lock.withLock { lastDeletedTokenId = id }
        broadcaster.set(broadcaster.value.filter { $0.id != id })
        return .success(())
    }
}

final class PresentationFakeThemePreferenceStore: ThemePreferenceStore, @unchecked Sendable {
    private let broadcaster: FakeBroadcaster<ThemeMode>

    init(initialMode: ThemeMode = .system) {
        self.broadcaster = FakeBroadcaster(initialMode)
    }

    var currentThemeMode: ThemeMode { broadcaster.value }

    func observeThemeMode() -> AsyncStream<ThemeMode> {
        broadcaster.stream()
    }

    func setThemeMode(_ mode: ThemeMode) {
        broadcaster.set(mode)
    }
}

final class PresentationFakeServerUrlProvider: ServerUrlProvider, @unchecked Sendable {
    private let lock = NSLock()
    let isServerUrlConfigurable: Bool
    private var url: String

    init(initialUrl: String = "https://files.example.com", isConfigurable: Bool = true) {
        self.url = initialUrl
        self.isServerUrlConfigurable = isConfigurable
    }

    func getServerUrl() async -> String {
        lock.withLock { url }
    }

    func setServerUrl(_ url: String) async {
        lock.withLock { self.url = url }
    }
}

final class PresentationFakePlatformActions: PlatformActions, @unchecked Sendable {
    private let lock = NSLock()
    let deviceName: String
    let initialInviteToken: String?
    var nextShareOutcome: ShareOutcome = .copiedToClipboard
    private(set) var copiedTexts: [String] = []
    private(set) var sharedLinks: [(url: String, title: String)] = []
    private(set) var openedUrls: [String] = []

    init(deviceName: String = "iPhone Test", initialInviteToken: String? = nil) {
        self.deviceName = deviceName
        self.initialInviteToken = initialInviteToken
    }

    func buildInviteUrl(token: String) -> String {
        "https://files.example.com/?invite=\(token)"
    }

    func copyToClipboard(_ text: String) {
        lock.withLock { copiedTexts.append(text) }
    }

    func shareLink(url: String, title: String) async -> ShareOutcome {
        lock.withLock { sharedLinks.append((url, title)) }
        return nextShareOutcome
    }

    func openExternalUrl(_ url: String) {
        lock.withLock { openedUrls.append(url) }
    }
}

final class PresentationFakeSecurityKeyProvider: SecurityKeyProvider, @unchecked Sendable {
    let isSupported: Bool
    var nextRegistrationResult: Result<WebAuthnRegistrationResult, SecurityKeyError> = .success(
        WebAuthnRegistrationResult(credentialId: "cred-1", clientDataJson: "cdj", attestationObject: "att", transports: ["internal"])
    )
    var nextAssertionResult: Result<WebAuthnAssertionResult, SecurityKeyError> = .success(
        WebAuthnAssertionResult(credentialId: "cred-1", clientDataJson: "cdj", authenticatorData: "auth", signature: "sig")
    )

    init(isSupported: Bool = true) {
        self.isSupported = isSupported
    }

    func createCredential(challenge: WebAuthnCreationChallenge) async -> Result<WebAuthnRegistrationResult, SecurityKeyError> {
        nextRegistrationResult
    }

    func getAssertion(challenge: WebAuthnAssertionChallenge) async -> Result<WebAuthnAssertionResult, SecurityKeyError> {
        nextAssertionResult
    }
}

final class PresentationFakeTextCryptoProvider: TextCryptoProvider, @unchecked Sendable {
    func encryptWithRandomKey(plaintext: String) async throws -> EncryptedPayload {
        EncryptedPayload(
            ciphertextBase64Url: "cipher-\(plaintext)",
            ivBase64Url: "iv-123",
            keyBase64Url: "key-abc",
            saltBase64Url: nil
        )
    }

    func encryptWithPassphrase(plaintext: String, passphrase: String) async throws -> EncryptedPayload {
        EncryptedPayload(
            ciphertextBase64Url: "cipher-\(plaintext)-\(passphrase)",
            ivBase64Url: "iv-456",
            keyBase64Url: nil,
            saltBase64Url: "salt-789"
        )
    }

    func decryptWithKey(ciphertextBase64Url: String, ivBase64Url: String, keyBase64Url: String) async throws -> String {
        ciphertextBase64Url
    }

    func decryptWithPassphrase(ciphertextBase64Url: String, ivBase64Url: String, saltBase64Url: String, passphrase: String) async throws -> String {
        ciphertextBase64Url
    }
}

@MainActor
func awaitCondition(
    timeoutNanoseconds: UInt64 = 1_500_000_000,
    condition: () -> Bool
) async {
    let start = DispatchTime.now().uptimeNanoseconds
    while !condition() {
        if DispatchTime.now().uptimeNanoseconds - start > timeoutNanoseconds {
            break
        }
        try? await Task.sleep(nanoseconds: 5_000_000)
    }
}
