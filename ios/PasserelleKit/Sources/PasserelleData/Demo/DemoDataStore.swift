import Foundation
import PasserelleDomain

/// Controls lifecycle actions specific to client-side Demo Mode.
public protocol DemoModeController: Sendable {
    var currentResetVersion: Int { get }
    func observeResetVersion() -> AsyncStream<Int>
    func resetDemo()
}

/// In-memory reactive store optionally backed by `LocalKeyValueStore` powering all mocked repositories in Demo Mode.
public final class DemoDataStore: DemoModeController, @unchecked Sendable {
    private static let storageKey = "passerelle_demo_state_v1"

    private let lock = NSLock()
    private let keyValueStore: (any LocalKeyValueStore)?
    private let clock: @Sendable () -> Date
    private let uploadStepDelayNanoseconds: UInt64

    private var state: DemoPersistedState
    private var generatedImages: [String: Data] = [:]

    private let resetVersionBroadcaster = StateBroadcaster<Int>(0)
    private let isAuthenticatedBroadcaster: StateBroadcaster<Bool>
    private let currentUserBroadcaster: StateBroadcaster<CurrentUser?>
    private let rootsBroadcaster: StateBroadcaster<[RootFolder]>
    private let sharesBroadcaster: StateBroadcaster<[ShareLink]>
    private let fileRequestsBroadcaster: StateBroadcaster<[FileRequest]>
    private let usersBroadcaster: StateBroadcaster<[UserAccount]>
    private let invitesBroadcaster: StateBroadcaster<[UserInvite]>
    private let twoFactorStatusBroadcaster: StateBroadcaster<TwoFactorStatus?>
    private let securityPolicyBroadcaster: StateBroadcaster<SecurityPolicy?>
    private let webhooksBroadcaster: StateBroadcaster<[Webhook]>
    private let apiTokensBroadcaster: StateBroadcaster<[ApiTokenInfo]>

    public init(
        keyValueStore: (any LocalKeyValueStore)? = nil,
        clock: @escaping @Sendable () -> Date = { Date() },
        uploadStepDelayNanoseconds: UInt64 = 160_000_000
    ) {
        self.keyValueStore = keyValueStore
        self.clock = clock
        self.uploadStepDelayNanoseconds = uploadStepDelayNanoseconds

        let now = clock()
        let initial = Self.loadOrSeed(from: keyValueStore, now: now)
        self.state = initial
        self.isAuthenticatedBroadcaster = StateBroadcaster(initial.isAuthenticated)
        self.currentUserBroadcaster = StateBroadcaster(Self.buildCurrentUser(state: initial, now: now))
        self.rootsBroadcaster = StateBroadcaster(initial.roots.map { $0.toDomain() })
        self.sharesBroadcaster = StateBroadcaster(initial.shares.map { $0.toDomain(now: now) })
        self.fileRequestsBroadcaster = StateBroadcaster(initial.fileRequests.map { $0.toDomain(now: now) })
        self.usersBroadcaster = StateBroadcaster(initial.users.map { $0.toDomain() })
        self.invitesBroadcaster = StateBroadcaster(initial.invites.map { $0.toDomain() })
        self.twoFactorStatusBroadcaster = StateBroadcaster(Self.buildTwoFactorStatus(state: initial))
        self.securityPolicyBroadcaster = StateBroadcaster(SecurityPolicy(requireTwoFactorGlobal: initial.globalRequireTwoFactor))
        self.webhooksBroadcaster = StateBroadcaster(initial.webhooks.map { $0.toDomain() })
        self.apiTokensBroadcaster = StateBroadcaster(initial.apiTokens.map { $0.toDomain() })
    }

    // MARK: - Reactive Streams & Snapshots

    public var currentResetVersion: Int { resetVersionBroadcaster.value }
    public func observeResetVersion() -> AsyncStream<Int> { resetVersionBroadcaster.stream() }

    public var currentIsAuthenticated: Bool { isAuthenticatedBroadcaster.value }
    public func observeIsAuthenticated() -> AsyncStream<Bool> { isAuthenticatedBroadcaster.stream() }

    public var currentUser: CurrentUser? { currentUserBroadcaster.value }
    public func observeCurrentUser() -> AsyncStream<CurrentUser?> { currentUserBroadcaster.stream() }

    public var currentRoots: [RootFolder] { rootsBroadcaster.value }
    public func observeRoots() -> AsyncStream<[RootFolder]> { rootsBroadcaster.stream() }

    public var currentShares: [ShareLink] { sharesBroadcaster.value }
    public func observeShares() -> AsyncStream<[ShareLink]> { sharesBroadcaster.stream() }

    public var currentFileRequests: [FileRequest] { fileRequestsBroadcaster.value }
    public func observeFileRequests() -> AsyncStream<[FileRequest]> { fileRequestsBroadcaster.stream() }

    public var currentUsers: [UserAccount] { usersBroadcaster.value }
    public func observeUsers() -> AsyncStream<[UserAccount]> { usersBroadcaster.stream() }

    public var currentInvites: [UserInvite] { invitesBroadcaster.value }
    public func observeInvites() -> AsyncStream<[UserInvite]> { invitesBroadcaster.stream() }

    public var currentTwoFactorStatus: TwoFactorStatus? { twoFactorStatusBroadcaster.value }
    public func observeTwoFactorStatus() -> AsyncStream<TwoFactorStatus?> { twoFactorStatusBroadcaster.stream() }

    public var currentSecurityPolicy: SecurityPolicy? { securityPolicyBroadcaster.value }
    public func observeSecurityPolicy() -> AsyncStream<SecurityPolicy?> { securityPolicyBroadcaster.stream() }

    public var currentWebhooks: [Webhook] { webhooksBroadcaster.value }
    public func observeWebhooks() -> AsyncStream<[Webhook]> { webhooksBroadcaster.stream() }

    public var currentTokens: [ApiTokenInfo] { apiTokensBroadcaster.value }
    public func observeTokens() -> AsyncStream<[ApiTokenInfo]> { apiTokensBroadcaster.stream() }

    // MARK: - Reset

    public func resetDemo() {
        keyValueStore?.remove(key: Self.storageKey)
        let now = clock()
        let fresh = DemoSeedData.createInitialState(now: now)
        lock.withLock {
            persistAndSyncLocked(fresh, now: now)
        }
        resetVersionBroadcaster.update { $0 + 1 }
    }

    // MARK: - Auth & Sessions

    public func login(username: String, deviceName: String) -> Resource<AuthSession> {
        lock.withLock {
            let cleanName = username.trimmingCharacters(in: .whitespacesAndNewlines)
            let displayName = cleanName.isEmpty ? "demo" : cleanName
            let now = clock()
            let nowMs = Self.epochMs(now)
            let sessionId = "sess-\(state.nextId)"
            let cleanDevice = deviceName.trimmingCharacters(in: .whitespacesAndNewlines)
            let newSession = DemoSessionDto(
                id: sessionId,
                deviceName: cleanDevice.isEmpty ? "iPhone (Demo)" : cleanDevice,
                createdAtEpochMs: nowMs,
                expiresAtEpochMs: nowMs + 30 * 86_400_000,
                isCurrent: true
            )
            let updatedSessions = [newSession] + state.sessions.map {
                DemoSessionDto(
                    id: $0.id,
                    deviceName: $0.deviceName,
                    createdAtEpochMs: $0.createdAtEpochMs,
                    expiresAtEpochMs: $0.expiresAtEpochMs,
                    isCurrent: false
                )
            }
            var next = state
            next.nextId += 1
            next.isAuthenticated = true
            next.sessions = updatedSessions
            next = appendAudit(
                to: next,
                now: now,
                eventType: "auth.login",
                summary: "Signed in as \(displayName) in Demo Mode"
            )
            persistAndSyncLocked(next, now: now)
            return .success(
                AuthSession(
                    accessToken: "demo-access-token",
                    refreshToken: "demo-refresh-token",
                    expiresInSeconds: 3600,
                    publicBaseUrl: DemoSeedData.publicBaseUrl,
                    user: UserSummary(id: "user-demo", username: "demo", role: .admin)
                )
            )
        }
    }

    public func logout() -> Resource<Void> {
        lock.withLock {
            var next = state
            next.isAuthenticated = false
            persistAndSyncLocked(next, now: clock())
            return .success(())
        }
    }

    public func refreshCurrentUser() -> Resource<CurrentUser> {
        lock.withLock {
            guard let user = Self.buildCurrentUser(state: state, now: clock()) else {
                return .error(.unauthorized)
            }
            currentUserBroadcaster.set(user)
            return .success(user)
        }
    }

    public func getSessions() -> Resource<[UserSessionInfo]> {
        lock.withLock { .success(state.sessions.map { $0.toDomain() }) }
    }

    public func revokeSession(sessionId: String) -> Resource<Void> {
        lock.withLock {
            var next = state
            next.sessions.removeAll { $0.id == sessionId }
            persistAndSyncLocked(next, now: clock())
            return .success(())
        }
    }

    public func revokeOtherSessions() -> Resource<Void> {
        lock.withLock {
            var next = state
            next.sessions = next.sessions.filter(\.isCurrent)
            persistAndSyncLocked(next, now: clock())
            return .success(())
        }
    }

    // MARK: - Virtual Filesystem

    public func browse(
        path: String,
        sortBy: SortOption,
        sortOrder: SortDirection,
        showHidden: Bool
    ) -> Resource<DirectoryContent> {
        lock.withLock {
            let normalized = Self.normalizePath(path)
            let now = clock()
            if normalized.isEmpty {
                let rootItems = state.roots.map { root in
                    FileItem(
                        name: root.name,
                        path: root.name,
                        isDirectory: true,
                        sizeBytes: nil,
                        modifiedAt: root.createdAtEpochMs.map(Self.dateFromEpochMs) ?? now,
                        mimeType: nil,
                        hasThumbnail: false,
                        activeShareCount: activeShareCountLocked(for: root.name, now: now),
                        isWritable: !root.isReadOnly
                    )
                }
                return .success(
                    DirectoryContent(
                        currentPath: "",
                        parentPath: nil,
                        breadcrumbs: [],
                        entries: Self.sortEntries(rootItems, sortBy: sortBy, sortOrder: sortOrder),
                        isWritable: false
                    )
                )
            }

            guard let root = rootForPathLocked(normalized) else {
                return .error(.notFound)
            }
            if normalized != root.name {
                guard state.nodes.contains(where: { $0.path == normalized && $0.isDirectory }) else {
                    return .error(.notFound)
                }
            }

            let prefix = "\(normalized)/"
            let children = state.nodes
                .filter { node in
                    node.path.hasPrefix(prefix) && !node.path.dropFirst(prefix.count).contains("/")
                }
                .filter { node in
                    let name = Self.lastPathComponent(node.path)
                    return showHidden || !name.hasPrefix(".")
                }
                .map { node in
                    node.toFileItem(
                        activeShareCount: activeShareCountLocked(for: node.path, now: now),
                        isWritable: !root.isReadOnly
                    )
                }

            let parentPath = normalized.contains("/") ? Self.parentPath(of: normalized) : ""
            return .success(
                DirectoryContent(
                    currentPath: normalized,
                    parentPath: parentPath,
                    breadcrumbs: Self.buildBreadcrumbs(normalized),
                    entries: Self.sortEntries(children, sortBy: sortBy, sortOrder: sortOrder),
                    isWritable: !root.isReadOnly
                )
            )
        }
    }

    public func search(
        query: String,
        path: String,
        showHidden: Bool,
        category: FileCategory?,
        sortBy: SortOption,
        sortOrder: SortDirection,
        limit: Int?
    ) -> Resource<SearchResult> {
        lock.withLock {
            let normalizedScope = Self.normalizePath(path)
            let q = query.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
            let now = clock()
            let matched = state.nodes.filter { node in
                let inScope = normalizedScope.isEmpty || node.path.hasPrefix("\(normalizedScope)/")
                let name = Self.lastPathComponent(node.path)
                let hiddenOk = showHidden || !name.hasPrefix(".")
                let queryOk = q.isEmpty || name.lowercased().contains(q) || node.path.lowercased().contains(q)
                let categoryOk = category == nil || (category.map { Self.matchesCategory(node: node, category: $0) } ?? true)
                return inScope && hiddenOk && queryOk && categoryOk
            }.map { node in
                node.toFileItem(
                    activeShareCount: activeShareCountLocked(for: node.path, now: now),
                    isWritable: isPathWritableLocked(node.path)
                )
            }
            let sorted = Self.sortEntries(matched, sortBy: sortBy, sortOrder: sortOrder)
            let limited: [FileItem]
            if let limit, sorted.count > limit {
                limited = Array(sorted.prefix(limit))
            } else {
                limited = sorted
            }
            return .success(
                SearchResult(
                    query: query,
                    entries: limited,
                    totalCount: sorted.count,
                    truncated: limited.count < sorted.count
                )
            )
        }
    }

    public func getFileBytes(path: String) -> Resource<Data> {
        lock.withLock {
            let normalized = Self.normalizePath(path)
            guard let node = state.nodes.first(where: { $0.path == normalized && !$0.isDirectory }) else {
                return .error(.notFound)
            }
            if let b64 = node.base64Bytes, let decoded = Data(base64Encoded: b64) {
                return .success(decoded)
            }
            if let key = node.sceneKey {
                if let cached = generatedImages[key] {
                    return .success(cached)
                }
                let scene = DemoImageGenerator.Scene(rawValue: key) ?? .alps
                let bytes = DemoImageGenerator.generatePng(scene: scene)
                generatedImages[key] = bytes
                return .success(bytes)
            }
            if let text = node.textContent {
                return .success(Data(text.utf8))
            }
            return .error(.notFound)
        }
    }

    public func getDirectDownloadUrl(path: String) -> Resource<String> {
        let normalized = Self.normalizePath(path)
        let node: DemoNodeDto? = lock.withLock {
            state.nodes.first { $0.path == normalized }
        }
        guard let node else {
            return .error(.notFound)
        }
        if !node.isDirectory, case .success(let bytes) = getFileBytes(path: normalized) {
            let mime = node.mimeType ?? "application/octet-stream"
            return .success("data:\(mime);base64,\(bytes.base64EncodedString())")
        }
        return .success("\(DemoSeedData.publicBaseUrl)/d/\(normalized)")
    }

    public func readTextFile(path: String) -> Resource<FileTextContent> {
        lock.withLock {
            let normalized = Self.normalizePath(path)
            guard let node = state.nodes.first(where: { $0.path == normalized && !$0.isDirectory }) else {
                return .error(.notFound)
            }
            let content: String?
            if let text = node.textContent {
                content = text
            } else if let b64 = node.base64Bytes, let data = Data(base64Encoded: b64) {
                content = String(data: data, encoding: .utf8)
            } else {
                content = nil
            }
            guard let resolvedContent = content else {
                return .error(.validationError(field: "file", reason: "Preview is unavailable for binary demo files."))
            }
            return .success(
                FileTextContent(
                    path: node.path,
                    name: Self.lastPathComponent(node.path),
                    content: resolvedContent,
                    sizeBytes: Int64(resolvedContent.utf8.count),
                    modifiedAt: Self.dateFromEpochMs(node.modifiedAtEpochMs),
                    isWritable: isPathWritableLocked(node.path)
                )
            )
        }
    }

    public func writeTextFile(path: String, content: String) -> Resource<FileItem> {
        lock.withLock {
            let normalized = Self.normalizePath(path)
            guard isPathWritableLocked(normalized) else { return .error(.forbidden) }
            guard let idx = state.nodes.firstIndex(where: { $0.path == normalized && !$0.isDirectory }) else {
                return .error(.notFound)
            }
            let now = clock()
            var next = state
            next.nodes[idx].textContent = content
            next.nodes[idx].sizeBytes = Int64(content.utf8.count)
            next.nodes[idx].modifiedAtEpochMs = Self.epochMs(now)
            persistAndSyncLocked(next, now: now)
            return .success(
                next.nodes[idx].toFileItem(
                    activeShareCount: activeShareCountLocked(for: normalized, now: now),
                    isWritable: true
                )
            )
        }
    }

    public func createDirectory(parentPath: String, name: String) -> Resource<FileItem> {
        lock.withLock {
            let cleanParent = Self.normalizePath(parentPath)
            let cleanName = Self.normalizePath(name)
            guard !cleanName.isEmpty && !cleanName.contains("/") else {
                return .error(.validationError(field: "name", reason: "Invalid folder name"))
            }
            guard isPathWritableLocked(cleanParent) else { return .error(.forbidden) }
            let fullPath = "\(cleanParent)/\(cleanName)"
            if state.nodes.contains(where: { $0.path.caseInsensitiveCompare(fullPath) == .orderedSame }) {
                return .error(.alreadyExists(message: "A file or folder named '\(cleanName)' already exists."))
            }
            let now = clock()
            let newNode = DemoNodeDto(
                path: fullPath,
                isDirectory: true,
                sizeBytes: nil,
                modifiedAtEpochMs: Self.epochMs(now),
                mimeType: nil,
                hasThumbnail: false,
                textContent: nil,
                sceneKey: nil,
                base64Bytes: nil
            )
            var next = state
            next.nodes.append(newNode)
            persistAndSyncLocked(next, now: now)
            return .success(newNode.toFileItem(activeShareCount: 0, isWritable: true))
        }
    }

    public func uploadFiles(
        destinationDir: String,
        files: [UploadFilePayload],
        overwrite: Bool,
        onProgress: @Sendable (UploadProgress) -> Void
    ) async -> Resource<[FileItem]> {
        let cleanDir = Self.normalizePath(destinationDir)
        let precheck: Resource<[FileItem]>? = lock.withLock {
            guard isPathWritableLocked(cleanDir) else { return .error(.forbidden) }
            if files.isEmpty { return .success([]) }
            if !overwrite {
                for payload in files {
                    let target = "\(cleanDir)/\(payload.name.trimmingCharacters(in: .whitespacesAndNewlines))"
                    if state.nodes.contains(where: { $0.path == target }) {
                        return .error(.alreadyExists(message: "File '\(payload.name)' already exists."))
                    }
                }
            }
            return nil
        }
        if let precheck {
            return precheck
        }

        let totalBytes = files.reduce(Int64(0)) { $0 + max(Int64($1.bytes.count), 1) }
        var completedBytes: Int64 = 0
        for (index, payload) in files.enumerated() {
            let fileSize = max(Int64(payload.bytes.count), 1)
            for step in 1...3 {
                let stepBytes = (fileSize * Int64(step)) / 3
                onProgress(
                    UploadProgress(
                        completedFiles: step == 3 ? index + 1 : index,
                        totalFiles: files.count,
                        currentFileName: payload.name,
                        bytesSent: min(completedBytes + stepBytes, totalBytes),
                        totalBytes: totalBytes
                    )
                )
                if uploadStepDelayNanoseconds > 0 {
                    try? await Task.sleep(nanoseconds: uploadStepDelayNanoseconds)
                }
            }
            completedBytes += fileSize
        }

        return lock.withLock {
            let now = clock()
            let nowMs = Self.epochMs(now)
            var next = state
            var createdItems: [FileItem] = []

            for payload in files {
                let cleanFileName = payload.name.trimmingCharacters(in: .whitespacesAndNewlines)
                let targetPath = "\(cleanDir)/\(cleanFileName)"
                let inferredMime = (payload.mimeType?.isEmpty == false ? payload.mimeType : nil)
                    ?? Self.inferMimeType(name: cleanFileName)
                let ext = Self.fileExtension(cleanFileName)
                let isText = inferredMime.hasPrefix("text/") ||
                    inferredMime == "application/json" ||
                    ["md", "txt", "csv", "yml", "yaml", "json", "xml"].contains(ext)
                let isImage = inferredMime.hasPrefix("image/")
                let textContent = (isText && payload.bytes.count <= 256_000)
                    ? String(data: payload.bytes, encoding: .utf8)
                    : nil
                let b64Bytes = (isImage && payload.bytes.count <= 512_000)
                    ? payload.bytes.base64EncodedString()
                    : nil

                let node = DemoNodeDto(
                    path: targetPath,
                    isDirectory: false,
                    sizeBytes: Int64(payload.bytes.count),
                    modifiedAtEpochMs: nowMs,
                    mimeType: inferredMime,
                    hasThumbnail: isImage && b64Bytes != nil,
                    textContent: textContent,
                    sceneKey: nil,
                    base64Bytes: b64Bytes
                )
                next.nodes.removeAll { $0.path == targetPath }
                next.nodes.append(node)
                createdItems.append(
                    node.toFileItem(
                        activeShareCount: activeShareCountLocked(for: targetPath, now: now),
                        isWritable: true
                    )
                )
            }

            next = appendAudit(
                to: next,
                now: now,
                eventType: "file.uploaded",
                summary: "Uploaded \(files.count) file(s) to \(cleanDir)",
                targetType: "folder",
                targetId: cleanDir
            )
            persistAndSyncLocked(next, now: now)
            return .success(createdItems)
        }
    }

    public func renameFile(path: String, newName: String, overwrite: Bool) -> Resource<FileRenameResult> {
        lock.withLock {
            let normalized = Self.normalizePath(path)
            let cleanName = Self.normalizePath(newName)
            guard !cleanName.isEmpty && !cleanName.contains("/") else {
                return .error(.validationError(field: "name", reason: "Invalid name"))
            }
            guard isPathWritableLocked(normalized) else { return .error(.forbidden) }
            guard state.nodes.contains(where: { $0.path == normalized }) else {
                return .error(.notFound)
            }
            let parent = Self.parentPath(of: normalized)
            let newPath = parent.isEmpty ? cleanName : "\(parent)/\(cleanName)"
            if newPath != normalized && !overwrite && state.nodes.contains(where: { $0.path == newPath }) {
                return .error(.alreadyExists(message: "'\(cleanName)' already exists."))
            }

            let now = clock()
            let nowMs = Self.epochMs(now)
            var next = state
            next.nodes = next.nodes.filter {
                !(overwrite && newPath != normalized && ($0.path == newPath || $0.path.hasPrefix("\(newPath)/")))
            }.map { node in
                var updated = node
                if node.path == normalized {
                    updated.path = newPath
                    updated.modifiedAtEpochMs = nowMs
                } else if node.path.hasPrefix("\(normalized)/") {
                    updated.path = newPath + String(node.path.dropFirst(normalized.count))
                }
                return updated
            }

            var updatedSharesCount: Int64 = 0
            next.shares = next.shares.map { share in
                var updated = share
                if share.relativePath == normalized {
                    updatedSharesCount += 1
                    updated.relativePath = newPath
                    updated.targetName = cleanName
                } else if share.relativePath.hasPrefix("\(normalized)/") {
                    updatedSharesCount += 1
                    updated.relativePath = newPath + String(share.relativePath.dropFirst(normalized.count))
                }
                return updated
            }

            persistAndSyncLocked(next, now: now)
            guard let renamed = next.nodes.first(where: { $0.path == newPath }) else {
                return .error(.notFound)
            }
            return .success(
                FileRenameResult(
                    entry: renamed.toFileItem(
                        activeShareCount: activeShareCountLocked(for: newPath, now: now),
                        isWritable: true
                    ),
                    updatedShareCount: updatedSharesCount
                )
            )
        }
    }

    public func previewDelete(paths: [String]) -> Resource<FileDeletePreview> {
        lock.withLock {
            let normalized = paths.map(Self.normalizePath)
            let now = clock()
            let affected = state.shares.filter { share in
                share.isActive(at: now) && normalized.contains { p in
                    share.relativePath == p || share.relativePath.hasPrefix("\(p)/")
                }
            }.count
            return .success(FileDeletePreview(affectedShareCount: Int64(affected)))
        }
    }

    public func deleteFiles(paths: [String]) -> Resource<FileDeleteResult> {
        lock.withLock {
            let normalized = paths.map(Self.normalizePath)
            if normalized.contains(where: { !isPathWritableLocked($0) }) {
                return .error(.forbidden)
            }
            let hasMatches = state.nodes.contains { node in
                normalized.contains { p in node.path == p || node.path.hasPrefix("\(p)/") }
            }
            guard hasMatches else { return .error(.notFound) }

            let now = clock()
            var next = state
            next.nodes.removeAll { node in
                normalized.contains { p in node.path == p || node.path.hasPrefix("\(p)/") }
            }
            var revoked: Int64 = 0
            next.shares = next.shares.map { share in
                var updated = share
                let impacted = share.isActive(at: now) && normalized.contains { p in
                    share.relativePath == p || share.relativePath.hasPrefix("\(p)/")
                }
                if impacted {
                    revoked += 1
                    updated.isRevoked = true
                }
                return updated
            }
            next = appendAudit(
                to: next,
                now: now,
                eventType: "file.deleted",
                summary: "Deleted \(normalized.count) item(s) in Demo Mode"
            )
            persistAndSyncLocked(next, now: now)
            return .success(FileDeleteResult(deletedCount: Int64(normalized.count), revokedShareCount: revoked))
        }
    }

    public func copyFiles(paths: [String], destinationDir: String, overwrite: Bool) -> Resource<[FileItem]> {
        lock.withLock {
            let dest = Self.normalizePath(destinationDir)
            guard isPathWritableLocked(dest) else { return .error(.forbidden) }
            let normalized = paths.map(Self.normalizePath)
            let now = clock()
            let nowMs = Self.epochMs(now)
            var nextNodes = state.nodes
            var created: [FileItem] = []

            for src in normalized {
                guard let srcNode = state.nodes.first(where: { $0.path == src }) else {
                    return .error(.notFound)
                }
                let name = Self.lastPathComponent(src)
                let targetPath = "\(dest)/\(name)"
                if !overwrite && nextNodes.contains(where: { $0.path == targetPath }) {
                    return .error(.alreadyExists(message: "'\(name)' already exists in destination."))
                }
                if overwrite {
                    nextNodes.removeAll { $0.path == targetPath || $0.path.hasPrefix("\(targetPath)/") }
                }
                var copiedTop = srcNode
                copiedTop.path = targetPath
                copiedTop.modifiedAtEpochMs = nowMs
                nextNodes.append(copiedTop)
                created.append(copiedTop.toFileItem(activeShareCount: 0, isWritable: true))
                if srcNode.isDirectory {
                    for child in state.nodes where child.path.hasPrefix("\(src)/") {
                        var copiedChild = child
                        copiedChild.path = targetPath + String(child.path.dropFirst(src.count))
                        nextNodes.append(copiedChild)
                    }
                }
            }

            var next = state
            next.nodes = nextNodes
            persistAndSyncLocked(next, now: now)
            return .success(created)
        }
    }

    public func moveFiles(paths: [String], destinationDir: String, overwrite: Bool) -> Resource<FileMoveResult> {
        lock.withLock {
            let dest = Self.normalizePath(destinationDir)
            guard isPathWritableLocked(dest) else { return .error(.forbidden) }
            let normalized = paths.map(Self.normalizePath)
            if normalized.contains(where: { !isPathWritableLocked($0) }) {
                return .error(.forbidden)
            }
            let now = clock()
            let nowMs = Self.epochMs(now)
            var currentNodes = state.nodes
            var currentShares = state.shares
            var updatedShareCount: Int64 = 0
            var movedItems: [FileItem] = []

            for src in normalized {
                guard currentNodes.contains(where: { $0.path == src }) else {
                    return .error(.notFound)
                }
                let name = Self.lastPathComponent(src)
                let targetPath = "\(dest)/\(name)"
                if targetPath == src { continue }
                if !overwrite && currentNodes.contains(where: { $0.path == targetPath }) {
                    return .error(.alreadyExists(message: "'\(name)' already exists in destination."))
                }
                currentNodes = currentNodes.filter {
                    !(overwrite && ($0.path == targetPath || $0.path.hasPrefix("\(targetPath)/")))
                }.map { node in
                    var updated = node
                    if node.path == src {
                        updated.path = targetPath
                        updated.modifiedAtEpochMs = nowMs
                    } else if node.path.hasPrefix("\(src)/") {
                        updated.path = targetPath + String(node.path.dropFirst(src.count))
                    }
                    return updated
                }
                currentShares = currentShares.map { share in
                    var updated = share
                    if share.relativePath == src {
                        updatedShareCount += 1
                        updated.relativePath = targetPath
                    } else if share.relativePath.hasPrefix("\(src)/") {
                        updatedShareCount += 1
                        updated.relativePath = targetPath + String(share.relativePath.dropFirst(src.count))
                    }
                    return updated
                }
                if let moved = currentNodes.first(where: { $0.path == targetPath }) {
                    movedItems.append(
                        moved.toFileItem(
                            activeShareCount: activeShareCountLocked(for: targetPath, now: now),
                            isWritable: true
                        )
                    )
                }
            }

            var next = state
            next.nodes = currentNodes
            next.shares = currentShares
            persistAndSyncLocked(next, now: now)
            return .success(FileMoveResult(entries: movedItems, updatedShareCount: updatedShareCount))
        }
    }

    // MARK: - Shares

    public func getShares(path: String?, activeOnly: Bool) -> Resource<[ShareLink]> {
        lock.withLock {
            let now = clock()
            let normalizedPath = path.map(Self.normalizePath).flatMap { $0.isEmpty ? nil : $0 }
            let filtered = state.shares.map { $0.toDomain(now: now) }.filter { share in
                let pathOk = normalizedPath == nil || share.relativePath == normalizedPath
                let activeOk = !activeOnly || share.isActive
                return pathOk && activeOk
            }
            return .success(filtered)
        }
    }

    public func createShare(params: CreateShareParams) -> Resource<ShareLink> {
        lock.withLock {
            let normalized = Self.normalizePath(params.relativePath)
            let root = state.roots.first { $0.name == normalized }
            let node = state.nodes.first { $0.path == normalized }
            guard root != nil || node != nil else {
                return .error(.notFound)
            }
            let slug = Self.sanitizeSlug(params.customSlug) ?? "share-\(state.nextId)"
            if state.shares.contains(where: { $0.slug.caseInsensitiveCompare(slug) == .orderedSame }) {
                return .error(.slugAlreadyExists)
            }
            let now = clock()
            let nowMs = Self.epochMs(now)
            var next = state
            let id = "share-\(next.nextId)"
            next.nextId += 1
            let targetName = Self.lastPathComponent(normalized)
            let dto = DemoShareDto(
                id: id,
                slug: slug,
                targetName: targetName,
                relativePath: normalized,
                isDirectory: root != nil || (node?.isDirectory == true),
                kind: ShareKind.file.rawValue,
                allowFolderBrowse: params.allowFolderBrowse,
                collectionItemCount: 0,
                fileSizeBytes: node?.sizeBytes,
                mimeType: node?.mimeType,
                isMarkdown: false,
                isEncrypted: false,
                encryptionMode: nil,
                encryptionIv: nil,
                encryptionSalt: nil,
                hasPassword: !(params.password?.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ?? true),
                expiresAtEpochMs: params.expiresInSeconds.map { nowMs + $0 * 1000 },
                maxDownloads: params.maxDownloads,
                downloadCount: 0,
                isRevoked: false,
                createdAtEpochMs: nowMs,
                lastAccessedAtEpochMs: nil,
                createdByUsername: "demo"
            )
            next.shares = [dto] + next.shares
            next = appendAudit(
                to: next,
                now: now,
                eventType: "share.created",
                summary: "Shared \(normalized) as /\(slug)",
                targetType: "share",
                targetId: slug
            )
            persistAndSyncLocked(next, now: now)
            return .success(dto.toDomain(now: now))
        }
    }

    public func createCollectionShare(params: CreateCollectionShareParams) -> Resource<ShareLink> {
        lock.withLock {
            guard !params.paths.isEmpty else {
                return .error(.validationError(field: "paths", reason: "Select at least one item."))
            }
            let slug = Self.sanitizeSlug(params.customSlug) ?? "col-\(state.nextId)"
            if state.shares.contains(where: { $0.slug.caseInsensitiveCompare(slug) == .orderedSame }) {
                return .error(.slugAlreadyExists)
            }
            let now = clock()
            let nowMs = Self.epochMs(now)
            var next = state
            let id = "share-\(next.nextId)"
            next.nextId += 1
            let trimmedTitle = params.title?.trimmingCharacters(in: .whitespacesAndNewlines)
            let title = (trimmedTitle?.isEmpty == false ? trimmedTitle : nil) ?? "Collection (\(params.paths.count))"
            let dto = DemoShareDto(
                id: id,
                slug: slug,
                targetName: title,
                relativePath: Self.normalizePath(params.paths[0]),
                isDirectory: false,
                kind: ShareKind.collection.rawValue,
                allowFolderBrowse: true,
                collectionItemCount: params.paths.count,
                fileSizeBytes: nil,
                mimeType: nil,
                isMarkdown: false,
                isEncrypted: false,
                encryptionMode: nil,
                encryptionIv: nil,
                encryptionSalt: nil,
                hasPassword: !(params.password?.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ?? true),
                expiresAtEpochMs: params.expiresInSeconds.map { nowMs + $0 * 1000 },
                maxDownloads: params.maxDownloads,
                downloadCount: 0,
                isRevoked: false,
                createdAtEpochMs: nowMs,
                lastAccessedAtEpochMs: nil,
                createdByUsername: "demo"
            )
            next.shares = [dto] + next.shares
            next = appendAudit(
                to: next,
                now: now,
                eventType: "share.created",
                summary: "Created collection '\(title)' (\(params.paths.count) items)",
                targetType: "share",
                targetId: slug
            )
            persistAndSyncLocked(next, now: now)
            return .success(dto.toDomain(now: now))
        }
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
    ) -> Resource<ShareLink> {
        lock.withLock {
            let slug = Self.sanitizeSlug(customSlug) ?? "note-\(state.nextId)"
            if state.shares.contains(where: { $0.slug.caseInsensitiveCompare(slug) == .orderedSame }) {
                return .error(.slugAlreadyExists)
            }
            let now = clock()
            let nowMs = Self.epochMs(now)
            var next = state
            let id = "share-\(next.nextId)"
            next.nextId += 1
            let trimmedTitle = title?.trimmingCharacters(in: .whitespacesAndNewlines)
            let displayName = (trimmedTitle?.isEmpty == false ? trimmedTitle : nil) ?? "Secret note"
            let dto = DemoShareDto(
                id: id,
                slug: slug,
                targetName: displayName,
                relativePath: "",
                isDirectory: false,
                kind: ShareKind.text.rawValue,
                allowFolderBrowse: true,
                collectionItemCount: 0,
                fileSizeBytes: Int64(content.utf8.count),
                mimeType: isMarkdown ? "text/markdown" : "text/plain",
                isMarkdown: isMarkdown,
                isEncrypted: isEncrypted,
                encryptionMode: encryptionMode?.rawValue,
                encryptionIv: encryptionIv,
                encryptionSalt: encryptionSalt,
                hasPassword: !(password?.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ?? true),
                expiresAtEpochMs: expiresInSeconds.map { nowMs + $0 * 1000 },
                maxDownloads: maxDownloads.map { Int($0) },
                downloadCount: 0,
                isRevoked: false,
                createdAtEpochMs: nowMs,
                lastAccessedAtEpochMs: nil,
                createdByUsername: "demo"
            )
            next.shares = [dto] + next.shares
            next = appendAudit(
                to: next,
                now: now,
                eventType: "share.created",
                summary: "Created text share '\(displayName)' (/\(slug))",
                targetType: "share",
                targetId: slug
            )
            persistAndSyncLocked(next, now: now)
            return .success(dto.toDomain(now: now))
        }
    }

    public func uploadAndShareFile(
        fileName: String,
        mimeType: String?,
        fileBytes: Data,
        customSlug: String?,
        password: String?,
        expiresInSeconds: Int64?,
        maxDownloads: Int64?
    ) -> Resource<ShareLink> {
        lock.withLock {
            let slug = Self.sanitizeSlug(customSlug) ?? "up-\(state.nextId)"
            if state.shares.contains(where: { $0.slug.caseInsensitiveCompare(slug) == .orderedSame }) {
                return .error(.slugAlreadyExists)
            }
            let now = clock()
            let nowMs = Self.epochMs(now)
            var next = state
            let id = "share-\(next.nextId)"
            next.nextId += 1
            let cleanName = fileName.trimmingCharacters(in: .whitespacesAndNewlines)
            let resolvedName = cleanName.isEmpty ? "uploaded-file" : cleanName
            let dto = DemoShareDto(
                id: id,
                slug: slug,
                targetName: resolvedName,
                relativePath: "",
                isDirectory: false,
                kind: ShareKind.uploadedFile.rawValue,
                allowFolderBrowse: true,
                collectionItemCount: 0,
                fileSizeBytes: Int64(fileBytes.count),
                mimeType: mimeType ?? Self.inferMimeType(name: resolvedName),
                isMarkdown: false,
                isEncrypted: false,
                encryptionMode: nil,
                encryptionIv: nil,
                encryptionSalt: nil,
                hasPassword: !(password?.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ?? true),
                expiresAtEpochMs: expiresInSeconds.map { nowMs + $0 * 1000 },
                maxDownloads: maxDownloads.map { Int($0) },
                downloadCount: 0,
                isRevoked: false,
                createdAtEpochMs: nowMs,
                lastAccessedAtEpochMs: nil,
                createdByUsername: "demo"
            )
            next.shares = [dto] + next.shares
            next = appendAudit(
                to: next,
                now: now,
                eventType: "share.created",
                summary: "Uploaded and shared \(resolvedName) (/\(slug))",
                targetType: "share",
                targetId: slug
            )
            persistAndSyncLocked(next, now: now)
            return .success(dto.toDomain(now: now))
        }
    }

    public func updateShare(params: UpdateShareParams) -> Resource<ShareLink> {
        lock.withLock {
            guard let idx = state.shares.firstIndex(where: { $0.id == params.id }) else {
                return .error(.notFound)
            }
            let now = clock()
            var next = state
            var updated = next.shares[idx]
            if let isRevoked = params.isRevoked { updated.isRevoked = isRevoked }
            if params.clearExpiration {
                updated.expiresAtEpochMs = nil
            } else if let exp = params.expiresAt {
                updated.expiresAtEpochMs = Self.epochMs(exp)
            }
            if params.clearMaxDownloads {
                updated.maxDownloads = nil
            } else if let maxDl = params.maxDownloads {
                updated.maxDownloads = maxDl
            }
            if params.clearPassword {
                updated.hasPassword = false
            } else if let pw = params.newPassword, !pw.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                updated.hasPassword = true
            }
            if let allowBrowse = params.allowFolderBrowse {
                updated.allowFolderBrowse = allowBrowse
            }
            next.shares[idx] = updated
            persistAndSyncLocked(next, now: now)
            return .success(updated.toDomain(now: now))
        }
    }

    public func deleteShare(id: String) -> Resource<Void> {
        lock.withLock {
            var next = state
            next.shares.removeAll { $0.id == id }
            persistAndSyncLocked(next, now: clock())
            return .success(())
        }
    }

    public func getShareQrSvg(id: String) -> Resource<String> {
        lock.withLock {
            guard let share = state.shares.first(where: { $0.id == id }) else {
                return .error(.notFound)
            }
            return .success(DemoQrGenerator.generateSvg(seed: "\(DemoSeedData.publicBaseUrl)/\(share.slug)"))
        }
    }

    // MARK: - Root Folders

    public func addRoot(name: String?, path: String, isReadOnly: Bool) -> Resource<RootFolder> {
        lock.withLock {
            let cleanPath = path.trimmingCharacters(in: .whitespacesAndNewlines)
            guard !cleanPath.isEmpty else {
                return .error(.validationError(field: "path", reason: "Path is required"))
            }
            let trimmedName = name?.trimmingCharacters(in: .whitespacesAndNewlines)
            let fallbackName = Self.lastPathComponent(Self.normalizePath(cleanPath))
            let cleanName = (trimmedName?.isEmpty == false ? trimmedName : nil)
                ?? (fallbackName.isEmpty ? "root-\(state.nextId)" : fallbackName)
            if state.roots.contains(where: { $0.name.caseInsensitiveCompare(cleanName) == .orderedSame }) {
                return .error(.alreadyExists(message: "Root '\(cleanName)' already exists."))
            }
            let now = clock()
            var next = state
            let id = "root-\(next.nextId)"
            next.nextId += 1
            let dto = DemoRootDto(
                id: id,
                name: cleanName,
                path: cleanPath,
                isStatic: false,
                createdAtEpochMs: Self.epochMs(now),
                isReadOnly: isReadOnly,
                isOsReadOnly: false
            )
            next.roots.append(dto)
            persistAndSyncLocked(next, now: now)
            return .success(dto.toDomain())
        }
    }

    public func updateRootReadOnly(id: String, isReadOnly: Bool) -> Resource<RootFolder> {
        lock.withLock {
            guard let idx = state.roots.firstIndex(where: { $0.id == id }) else {
                return .error(.notFound)
            }
            var next = state
            next.roots[idx].isReadOnly = isReadOnly
            persistAndSyncLocked(next, now: clock())
            return .success(next.roots[idx].toDomain())
        }
    }

    public func deleteRoot(id: String) -> Resource<Void> {
        lock.withLock {
            guard let target = state.roots.first(where: { $0.id == id }) else {
                return .error(.notFound)
            }
            guard !target.isStatic else { return .error(.forbidden) }
            var next = state
            next.roots.removeAll { $0.id == id }
            next.nodes.removeAll { $0.path == target.name || $0.path.hasPrefix("\(target.name)/") }
            persistAndSyncLocked(next, now: clock())
            return .success(())
        }
    }

    // MARK: - File Requests

    public func createFileRequest(params: CreateFileRequestParams) -> Resource<FileRequest> {
        lock.withLock {
            let slug = Self.sanitizeSlug(params.customSlug) ?? "req-\(state.nextId)"
            if state.fileRequests.contains(where: { $0.slug.caseInsensitiveCompare(slug) == .orderedSame }) {
                return .error(.slugAlreadyExists)
            }
            let now = clock()
            let nowMs = Self.epochMs(now)
            var next = state
            let id = "req-\(next.nextId)"
            next.nextId += 1
            let trimmedTitle = params.title.trimmingCharacters(in: .whitespacesAndNewlines)
            let title = trimmedTitle.isEmpty ? "File request" : trimmedTitle
            let trimmedDesc = params.description?.trimmingCharacters(in: .whitespacesAndNewlines)
            let dto = DemoFileRequestDto(
                id: id,
                slug: slug,
                title: title,
                description: trimmedDesc?.isEmpty == false ? trimmedDesc : nil,
                destinationPath: Self.normalizePath(params.destinationPath),
                hasPassword: !(params.password?.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ?? true),
                expiresAtEpochMs: params.expiresInSeconds.map { nowMs + $0 * 1000 },
                maxFiles: params.maxFiles,
                uploadedFilesCount: 0,
                maxFileSizeBytes: params.maxFileSizeBytes,
                maxTotalBytes: params.maxTotalBytes,
                uploadedTotalBytes: 0,
                allowedExtensions: params.allowedExtensions,
                isRevoked: false,
                createdAtEpochMs: nowMs,
                lastUploadAtEpochMs: nil,
                createdByUsername: "demo"
            )
            next.fileRequests = [dto] + next.fileRequests
            next = appendAudit(
                to: next,
                now: now,
                eventType: "request.created",
                summary: "Created file request '\(title)' (/r/\(slug))",
                targetType: "request",
                targetId: slug
            )
            persistAndSyncLocked(next, now: now)
            return .success(dto.toDomain(now: now))
        }
    }

    public func updateFileRequest(params: UpdateFileRequestParams) -> Resource<FileRequest> {
        lock.withLock {
            guard let idx = state.fileRequests.firstIndex(where: { $0.id == params.id }) else {
                return .error(.notFound)
            }
            let now = clock()
            var next = state
            var updated = next.fileRequests[idx]
            if let title = params.title { updated.title = title }
            if params.clearDescription {
                updated.description = nil
            } else if let desc = params.description {
                updated.description = desc
            }
            if let isRevoked = params.isRevoked { updated.isRevoked = isRevoked }
            if params.clearExpiration {
                updated.expiresAtEpochMs = nil
            } else if let exp = params.expiresAt {
                updated.expiresAtEpochMs = Self.epochMs(exp)
            }
            if params.clearMaxFiles {
                updated.maxFiles = nil
            } else if let maxFiles = params.maxFiles {
                updated.maxFiles = maxFiles
            }
            if params.clearMaxFileSizeBytes {
                updated.maxFileSizeBytes = nil
            } else if let maxFileSize = params.maxFileSizeBytes {
                updated.maxFileSizeBytes = maxFileSize
            }
            if params.clearMaxTotalBytes {
                updated.maxTotalBytes = nil
            } else if let maxTotal = params.maxTotalBytes {
                updated.maxTotalBytes = maxTotal
            }
            if params.clearAllowedExtensions {
                updated.allowedExtensions = []
            } else if let allowed = params.allowedExtensions {
                updated.allowedExtensions = allowed
            }
            if params.clearPassword {
                updated.hasPassword = false
            } else if let pw = params.newPassword, !pw.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                updated.hasPassword = true
            }
            next.fileRequests[idx] = updated
            persistAndSyncLocked(next, now: now)
            return .success(updated.toDomain(now: now))
        }
    }

    public func deleteFileRequest(id: String) -> Resource<Void> {
        lock.withLock {
            var next = state
            next.fileRequests.removeAll { $0.id == id }
            persistAndSyncLocked(next, now: clock())
            return .success(())
        }
    }

    public func getFileRequestQrSvg(id: String) -> Resource<String> {
        lock.withLock {
            guard let req = state.fileRequests.first(where: { $0.id == id }) else {
                return .error(.notFound)
            }
            return .success(DemoQrGenerator.generateSvg(seed: "\(DemoSeedData.publicBaseUrl)/r/\(req.slug)"))
        }
    }

    // MARK: - Users & Invites

    public func createUser(
        username: String,
        role: UserRole,
        rootPermissions: [UserRootPermission],
        requireTwoFactor: Bool
    ) -> Resource<UserAccount> {
        lock.withLock {
            let cleanName = username.trimmingCharacters(in: .whitespacesAndNewlines)
            guard !cleanName.isEmpty else {
                return .error(.validationError(field: "username", reason: "Username is required"))
            }
            if state.users.contains(where: { $0.username.caseInsensitiveCompare(cleanName) == .orderedSame }) {
                return .error(.alreadyExists(message: "User '\(cleanName)' already exists."))
            }
            let now = clock()
            var next = state
            let id = "user-\(next.nextId)"
            next.nextId += 1
            let dto = DemoUserDto(
                id: id,
                username: cleanName,
                role: role.rawValue,
                isActive: true,
                rootPermissions: rootPermissions.map { DemoUserRootPermissionDto(rootName: $0.rootName, canWrite: $0.canWrite) },
                createdAtEpochMs: Self.epochMs(now),
                twoFactorEnabled: false,
                requireTwoFactor: requireTwoFactor
            )
            next.users.append(dto)
            next = appendAudit(
                to: next,
                now: now,
                eventType: "user.created",
                summary: "Created user account \(cleanName)",
                targetType: "user",
                targetId: id
            )
            persistAndSyncLocked(next, now: now)
            return .success(dto.toDomain())
        }
    }

    public func updateUser(
        id: String,
        role: UserRole?,
        isActive: Bool?,
        rootPermissions: [UserRootPermission]?,
        requireTwoFactor: Bool?
    ) -> Resource<UserAccount> {
        lock.withLock {
            guard let idx = state.users.firstIndex(where: { $0.id == id }) else {
                return .error(.notFound)
            }
            var next = state
            var updated = next.users[idx]
            if let role { updated.role = role.rawValue }
            if let isActive { updated.isActive = isActive }
            if let rootPermissions {
                updated.rootPermissions = rootPermissions.map {
                    DemoUserRootPermissionDto(rootName: $0.rootName, canWrite: $0.canWrite)
                }
            }
            if let requireTwoFactor { updated.requireTwoFactor = requireTwoFactor }
            next.users[idx] = updated
            persistAndSyncLocked(next, now: clock())
            return .success(updated.toDomain())
        }
    }

    public func deleteUser(id: String) -> Resource<Void> {
        lock.withLock {
            guard let target = state.users.first(where: { $0.id == id }) else {
                return .error(.notFound)
            }
            if target.id == "user-demo" {
                return .error(.forbidden)
            }
            let now = clock()
            var next = state
            next.users.removeAll { $0.id == id }
            next = appendAudit(
                to: next,
                now: now,
                eventType: "user.deleted",
                summary: "Deleted user account \(target.username)",
                targetType: "user",
                targetId: id
            )
            persistAndSyncLocked(next, now: now)
            return .success(())
        }
    }

    public func createInvite(
        role: UserRole,
        rootPermissions: [UserRootPermission],
        expiresInSeconds: Int64?
    ) -> Resource<CreatedInvite> {
        lock.withLock {
            let now = clock()
            let ttlSeconds = expiresInSeconds ?? (7 * 86_400)
            let expiresAt = Date(timeIntervalSince1970: now.timeIntervalSince1970 + TimeInterval(ttlSeconds))
            var next = state
            let id = "invite-\(next.nextId)"
            next.nextId += 1
            let dto = DemoInviteDto(
                id: id,
                role: role.rawValue,
                rootPermissions: rootPermissions.map { DemoUserRootPermissionDto(rootName: $0.rootName, canWrite: $0.canWrite) },
                expiresAtEpochMs: Self.epochMs(expiresAt),
                createdAtEpochMs: Self.epochMs(now)
            )
            next.invites = [dto] + next.invites
            persistAndSyncLocked(next, now: now)
            return .success(
                CreatedInvite(
                    id: id,
                    token: "demo-invite-\(id)",
                    role: role,
                    rootPermissions: rootPermissions,
                    expiresAt: expiresAt,
                    createdAt: now
                )
            )
        }
    }

    public func deleteInvite(id: String) -> Resource<Void> {
        lock.withLock {
            var next = state
            next.invites.removeAll { $0.id == id }
            persistAndSyncLocked(next, now: clock())
            return .success(())
        }
    }

    // MARK: - Two-Factor

    public func setupTotp() -> Resource<TotpSetupData> {
        let secret = "JBSWY3DPEHPK3PXP"
        let uri = "otpauth://totp/Passerelle%20Demo:demo?secret=\(secret)&issuer=Passerelle%20Demo"
        return .success(
            TotpSetupData(
                secret: secret,
                otpauthUri: uri,
                qrSvg: DemoQrGenerator.generateSvg(seed: uri)
            )
        )
    }

    public func confirmTotp() -> Resource<[String]> {
        lock.withLock {
            let codes = (1...8).map { "DEMO-\(1000 + $0 * 111)-\(2000 + $0 * 73)" }
            var next = state
            next.totpEnabled = true
            next.recoveryCodesRemaining = codes.count
            persistAndSyncLocked(next, now: clock())
            return .success(codes)
        }
    }

    public func disableTotp() -> Resource<Void> {
        lock.withLock {
            var next = state
            next.totpEnabled = false
            next.recoveryCodesRemaining = 0
            persistAndSyncLocked(next, now: clock())
            return .success(())
        }
    }

    public func regenerateRecoveryCodes() -> Resource<[String]> {
        lock.withLock {
            let codes = (1...8).map { "REC-\(3000 + $0 * 123)-\(4000 + $0 * 91)" }
            var next = state
            next.recoveryCodesRemaining = codes.count
            persistAndSyncLocked(next, now: clock())
            return .success(codes)
        }
    }

    public func updateSecurityPolicy(requireTwoFactorGlobal: Bool) -> Resource<SecurityPolicy> {
        lock.withLock {
            var next = state
            next.globalRequireTwoFactor = requireTwoFactorGlobal
            persistAndSyncLocked(next, now: clock())
            return .success(SecurityPolicy(requireTwoFactorGlobal: requireTwoFactorGlobal))
        }
    }

    // MARK: - Admin Ops & API Tokens

    public func getAuditEvents(eventType: String?, actor: String?, limit: Int) -> Resource<AuditPage> {
        lock.withLock {
            let cleanType = eventType?.trimmingCharacters(in: .whitespacesAndNewlines)
            let cleanActor = actor?.trimmingCharacters(in: .whitespacesAndNewlines)
            let filtered = state.auditEvents.filter { ev in
                let typeOk = (cleanType?.isEmpty != false) || ev.eventType == cleanType
                let actorOk: Bool
                if let cleanActor, !cleanActor.isEmpty {
                    actorOk = ev.actorUsername?.localizedCaseInsensitiveContains(cleanActor) == true
                } else {
                    actorOk = true
                }
                return typeOk && actorOk
            }
            let pageEvents = Array(filtered.prefix(limit)).map { $0.toDomain() }
            return .success(AuditPage(events: pageEvents, nextCursor: nil))
        }
    }

    public func createWebhook(params: CreateWebhookParams) -> Resource<Webhook> {
        lock.withLock {
            let now = clock()
            var next = state
            let id = "wh-\(next.nextId)"
            next.nextId += 1
            let dto = DemoWebhookDto(
                id: id,
                name: params.name.trimmingCharacters(in: .whitespacesAndNewlines),
                preset: params.preset.rawValue,
                url: params.url.trimmingCharacters(in: .whitespacesAndNewlines),
                hasSecret: !(params.secret?.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ?? true),
                events: params.events,
                isEnabled: params.isEnabled,
                lastStatus: nil,
                lastError: nil,
                lastTriggeredAtEpochMs: nil,
                createdAtEpochMs: Self.epochMs(now)
            )
            next.webhooks = [dto] + next.webhooks
            persistAndSyncLocked(next, now: now)
            return .success(dto.toDomain())
        }
    }

    public func updateWebhook(params: UpdateWebhookParams) -> Resource<Webhook> {
        lock.withLock {
            guard let idx = state.webhooks.firstIndex(where: { $0.id == params.id }) else {
                return .error(.notFound)
            }
            var next = state
            var updated = next.webhooks[idx]
            if let name = params.name { updated.name = name }
            if let preset = params.preset { updated.preset = preset.rawValue }
            if let url = params.url { updated.url = url }
            if params.clearSecret {
                updated.hasSecret = false
            } else if let secret = params.secret, !secret.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                updated.hasSecret = true
            }
            if let events = params.events { updated.events = events }
            if let isEnabled = params.isEnabled { updated.isEnabled = isEnabled }
            next.webhooks[idx] = updated
            persistAndSyncLocked(next, now: clock())
            return .success(updated.toDomain())
        }
    }

    public func deleteWebhook(id: String) -> Resource<Void> {
        lock.withLock {
            var next = state
            next.webhooks.removeAll { $0.id == id }
            persistAndSyncLocked(next, now: clock())
            return .success(())
        }
    }

    public func testWebhook(id: String) -> Resource<WebhookTestResult> {
        lock.withLock {
            guard let idx = state.webhooks.firstIndex(where: { $0.id == id }) else {
                return .error(.notFound)
            }
            let now = clock()
            var next = state
            next.webhooks[idx].lastStatus = 200
            next.webhooks[idx].lastError = nil
            next.webhooks[idx].lastTriggeredAtEpochMs = Self.epochMs(now)
            persistAndSyncLocked(next, now: now)
            return .success(WebhookTestResult(ok: true, statusCode: 200))
        }
    }

    public func getStorageStats() -> Resource<StorageStats> {
        lock.withLock {
            let now = clock()
            let expiredOrRevoked = Int64(state.shares.filter { !$0.isActive(at: now) }.count)
            let uploadedSharesBytes = state.shares
                .filter { $0.kind == ShareKind.uploadedFile.rawValue }
                .reduce(Int64(0)) { $0 + ($1.fileSizeBytes ?? 0) }
            return .success(
                StorageStats(
                    dbBytes: 412_672,
                    uploadsBytes: uploadedSharesBytes + state.storageOrphanUploadsBytes,
                    thumbnailsBytes: state.storageThumbnailsBytes,
                    expiredOrRevokedSharesCount: expiredOrRevoked,
                    orphanUploadsCount: state.storageOrphanUploadsCount,
                    orphanUploadsBytes: state.storageOrphanUploadsBytes
                )
            )
        }
    }

    public func runStorageCleanup(request: StorageCleanupRequest) -> Resource<StorageCleanupResult> {
        lock.withLock {
            let now = clock()
            var freed: Int64 = 0
            var removed: Int64 = 0
            var next = state

            if request.purgeExpiredShares {
                let inactiveCount = Int64(next.shares.filter { !$0.isActive(at: now) }.count)
                removed += inactiveCount
                freed += inactiveCount * 4_096
                next.shares = next.shares.filter { $0.isActive(at: now) }
            }
            if request.purgeOrphanUploads {
                removed += next.storageOrphanUploadsCount
                freed += next.storageOrphanUploadsBytes
                next.storageOrphanUploadsCount = 0
                next.storageOrphanUploadsBytes = 0
            }
            if request.clearThumbnailCache {
                freed += next.storageThumbnailsBytes
                if next.storageThumbnailsBytes > 0 {
                    removed += 1
                }
                next.storageThumbnailsBytes = 0
            }

            persistAndSyncLocked(next, now: now)
            return .success(StorageCleanupResult(freedBytes: freed, removedItems: removed))
        }
    }

    public func createApiToken(
        name: String,
        scopes: [ApiTokenScope],
        expiresInSeconds: Int64?
    ) -> Resource<CreatedApiToken> {
        lock.withLock {
            let now = clock()
            let nowMs = Self.epochMs(now)
            var next = state
            let id = "tok-\(next.nextId)"
            next.nextId += 1
            let suffix = id.split(separator: "-").last.map(String.init) ?? "0"
            let prefix = "psr_demo_\(suffix)"
            let secret = "\(prefix)_mocked_secret_token_value"
            let cleanName = name.trimmingCharacters(in: .whitespacesAndNewlines)
            let dto = DemoApiTokenDto(
                id: id,
                name: cleanName.isEmpty ? "Demo Token" : cleanName,
                tokenPrefix: prefix,
                scopes: scopes.map(\.rawValue),
                expiresAtEpochMs: expiresInSeconds.map { nowMs + $0 * 1000 },
                lastUsedAtEpochMs: nil,
                createdAtEpochMs: nowMs
            )
            next.apiTokens = [dto] + next.apiTokens
            persistAndSyncLocked(next, now: now)
            return .success(CreatedApiToken(token: dto.toDomain(), secret: secret))
        }
    }

    public func deleteApiToken(id: String) -> Resource<Void> {
        lock.withLock {
            var next = state
            next.apiTokens.removeAll { $0.id == id }
            persistAndSyncLocked(next, now: clock())
            return .success(())
        }
    }

    // MARK: - Internal Helpers

    private func persistAndSyncLocked(_ next: DemoPersistedState, now: Date) {
        state = next
        if let keyValueStore,
           let data = try? JSONEncoder().encode(next),
           let raw = String(data: data, encoding: .utf8) {
            keyValueStore.putString(key: Self.storageKey, value: raw)
        }
        isAuthenticatedBroadcaster.set(next.isAuthenticated)
        currentUserBroadcaster.set(Self.buildCurrentUser(state: next, now: now))
        rootsBroadcaster.set(next.roots.map { $0.toDomain() })
        sharesBroadcaster.set(next.shares.map { $0.toDomain(now: now) })
        fileRequestsBroadcaster.set(next.fileRequests.map { $0.toDomain(now: now) })
        usersBroadcaster.set(next.users.map { $0.toDomain() })
        invitesBroadcaster.set(next.invites.map { $0.toDomain() })
        twoFactorStatusBroadcaster.set(Self.buildTwoFactorStatus(state: next))
        securityPolicyBroadcaster.set(SecurityPolicy(requireTwoFactorGlobal: next.globalRequireTwoFactor))
        webhooksBroadcaster.set(next.webhooks.map { $0.toDomain() })
        apiTokensBroadcaster.set(next.apiTokens.map { $0.toDomain() })
    }

    private func appendAudit(
        to current: DemoPersistedState,
        now: Date,
        eventType: String,
        summary: String,
        targetType: String? = nil,
        targetId: String? = nil
    ) -> DemoPersistedState {
        var next = current
        let id = next.nextId
        next.nextId += 1
        let event = DemoAuditEventDto(
            id: "aud-\(id)",
            createdAtEpochMs: Self.epochMs(now),
            eventType: eventType,
            actorUserId: "user-demo",
            actorUsername: "demo",
            targetType: targetType,
            targetId: targetId,
            summary: summary,
            ipRedacted: "198.51.100.x"
        )
        next.auditEvents = Array(([event] + next.auditEvents).prefix(100))
        return next
    }

    private func rootForPathLocked(_ normalizedPath: String) -> DemoRootDto? {
        guard !normalizedPath.isEmpty else { return nil }
        let rootName = normalizedPath.split(separator: "/", maxSplits: 1).first.map(String.init) ?? normalizedPath
        return state.roots.first { $0.name == rootName }
    }

    private func isPathWritableLocked(_ normalizedPath: String) -> Bool {
        guard !normalizedPath.isEmpty, let root = rootForPathLocked(normalizedPath) else {
            return false
        }
        return !root.isReadOnly
    }

    private func activeShareCountLocked(for path: String, now: Date) -> Int {
        state.shares.filter { $0.relativePath == path && $0.isActive(at: now) }.count
    }

    private static func loadOrSeed(from store: (any LocalKeyValueStore)?, now: Date) -> DemoPersistedState {
        if let raw = store?.getString(key: storageKey),
           !raw.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty,
           let data = raw.data(using: .utf8),
           let decoded = try? JSONDecoder().decode(DemoPersistedState.self, from: data),
           !decoded.roots.isEmpty {
            return decoded
        }
        return DemoSeedData.createInitialState(now: now)
    }

    private static func buildCurrentUser(state: DemoPersistedState, now: Date) -> CurrentUser? {
        guard state.isAuthenticated else { return nil }
        let admin = state.users.first { $0.role == "admin" } ?? state.users.first
        let permissions = state.roots.map { UserRootPermission(rootName: $0.name, canWrite: !$0.isReadOnly) }
        return CurrentUser(
            id: admin?.id ?? "user-demo",
            username: admin?.username ?? "demo",
            role: .admin,
            rootPermissions: permissions,
            createdAt: admin.map { dateFromEpochMs($0.createdAtEpochMs) } ?? now,
            twoFactorEnabled: state.totpEnabled,
            totpEnabled: state.totpEnabled,
            securityKeyCount: 0,
            recoveryCodesRemaining: state.recoveryCodesRemaining,
            requireTwoFactor: admin?.requireTwoFactor ?? false,
            twoFactorEnforced: state.globalRequireTwoFactor || (admin?.requireTwoFactor ?? false)
        )
    }

    private static func buildTwoFactorStatus(state: DemoPersistedState) -> TwoFactorStatus {
        TwoFactorStatus(
            twoFactorEnabled: state.totpEnabled,
            totpEnabled: state.totpEnabled,
            recoveryCodesRemaining: state.recoveryCodesRemaining,
            requireTwoFactor: false,
            globalRequireTwoFactor: state.globalRequireTwoFactor,
            securityKeys: []
        )
    }

    private static func buildBreadcrumbs(_ normalizedPath: String) -> [Breadcrumb] {
        guard !normalizedPath.isEmpty else { return [] }
        let parts = normalizedPath.split(separator: "/").map(String.init)
        var result: [Breadcrumb] = []
        var acc = ""
        for part in parts {
            acc = acc.isEmpty ? part : "\(acc)/\(part)"
            result.append(Breadcrumb(name: part, path: acc))
        }
        return result
    }

    private static func sortEntries(
        _ entries: [FileItem],
        sortBy: SortOption,
        sortOrder: SortDirection
    ) -> [FileItem] {
        entries.sorted { a, b in
            if a.isDirectory != b.isDirectory {
                return a.isDirectory
            }
            let ordered: ComparisonResult
            switch sortBy {
            case .name:
                ordered = a.name.lowercased().compare(b.name.lowercased())
            case .size:
                let sa = a.sizeBytes ?? 0
                let sb = b.sizeBytes ?? 0
                if sa < sb { ordered = .orderedAscending } else if sa > sb { ordered = .orderedDescending } else { ordered = .orderedSame }
            case .modifiedAt:
                ordered = a.modifiedAt.compare(b.modifiedAt)
            }
            if sortOrder == .desc {
                return ordered == .orderedDescending
            }
            return ordered == .orderedAscending
        }
    }

    private static func matchesCategory(node: DemoNodeDto, category: FileCategory) -> Bool {
        if category == .folder { return node.isDirectory }
        if node.isDirectory { return false }
        let mime = node.mimeType?.lowercased() ?? ""
        let ext = fileExtension(node.path)
        switch category {
        case .folder:
            return false
        case .image:
            return mime.hasPrefix("image/") || ["png", "jpg", "jpeg", "webp", "gif"].contains(ext)
        case .video:
            return mime.hasPrefix("video/") || ["mp4", "mkv", "webm", "mov"].contains(ext)
        case .audio:
            return mime.hasPrefix("audio/") || ["mp3", "wav", "flac", "ogg"].contains(ext)
        case .archive:
            return ["zip", "gz", "tar", "7z", "rar"].contains(ext) || mime.contains("zip") || mime.contains("gzip")
        case .document:
            return mime.hasPrefix("text/") || mime == "application/pdf" || ["md", "txt", "pdf", "csv", "yml", "yaml", "json"].contains(ext)
        }
    }

    private static func sanitizeSlug(_ raw: String?) -> String? {
        guard let raw else { return nil }
        let lowered = raw.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        let mapped = String(lowered.map { ch -> Character in
            if ch.isASCII && (ch.isLetter || ch.isNumber || ch == "-" || ch == "_") {
                return ch
            }
            return "-"
        })
        let trimmed = mapped.trimmingCharacters(in: CharacterSet(charactersIn: "-"))
        return trimmed.isEmpty ? nil : trimmed
    }

    private static func inferMimeType(name: String) -> String {
        switch fileExtension(name) {
        case "md": return "text/markdown"
        case "txt": return "text/plain"
        case "csv": return "text/csv"
        case "json": return "application/json"
        case "yml", "yaml": return "text/yaml"
        case "pdf": return "application/pdf"
        case "png": return "image/png"
        case "jpg", "jpeg": return "image/jpeg"
        case "webp": return "image/webp"
        case "gif": return "image/gif"
        case "zip": return "application/zip"
        case "gz", "tgz": return "application/gzip"
        default: return "application/octet-stream"
        }
    }

    private static func normalizePath(_ path: String) -> String {
        path.trimmingCharacters(in: .whitespacesAndNewlines)
            .trimmingCharacters(in: CharacterSet(charactersIn: "/"))
    }

    private static func lastPathComponent(_ path: String) -> String {
        path.split(separator: "/").last.map(String.init) ?? path
    }

    private static func parentPath(of path: String) -> String {
        guard let lastSlash = path.lastIndex(of: "/") else { return "" }
        return String(path[..<lastSlash])
    }

    private static func fileExtension(_ path: String) -> String {
        let last = lastPathComponent(path)
        guard let dot = last.lastIndex(of: ".") else { return "" }
        return String(last[last.index(after: dot)...]).lowercased()
    }

    private static func epochMs(_ date: Date) -> Int64 {
        Int64(date.timeIntervalSince1970 * 1000)
    }

    private static func dateFromEpochMs(_ ms: Int64) -> Date {
        Date(timeIntervalSince1970: TimeInterval(ms) / 1000.0)
    }
}

private extension NSLock {
    func withLock<T>(_ body: () -> T) -> T {
        lock()
        defer { unlock() }
        return body()
    }
}

// MARK: - Demo DTO Mappers

private extension DemoRootDto {
    func toDomain() -> RootFolder {
        RootFolder(
            id: id,
            name: name,
            path: path,
            isStatic: isStatic,
            createdAt: createdAtEpochMs.map { Date(timeIntervalSince1970: TimeInterval($0) / 1000.0) },
            isReadOnly: isReadOnly,
            isOsReadOnly: isOsReadOnly
        )
    }
}

private extension DemoNodeDto {
    func toFileItem(activeShareCount: Int, isWritable: Boolean) -> FileItem {
        let name = path.split(separator: "/").last.map(String.init) ?? path
        return FileItem(
            name: name,
            path: path,
            isDirectory: isDirectory,
            sizeBytes: sizeBytes,
            modifiedAt: Date(timeIntervalSince1970: TimeInterval(modifiedAtEpochMs) / 1000.0),
            mimeType: mimeType,
            hasThumbnail: hasThumbnail,
            activeShareCount: activeShareCount,
            isWritable: isWritable
        )
    }
}

private typealias Boolean = Bool

private extension DemoShareDto {
    func isActive(at now: Date) -> Bool {
        if isRevoked { return false }
        let nowMs = Int64(now.timeIntervalSince1970 * 1000)
        if let exp = expiresAtEpochMs, nowMs >= exp { return false }
        if let maxDl = maxDownloads, downloadCount >= maxDl { return false }
        return true
    }

    func toDomain(now: Date) -> ShareLink {
        let parsedKind = ShareKind.allCases.first { $0.rawValue == kind } ?? .file
        let parsedEncryption = encryptionMode.flatMap { mode in
            EncryptionMode.allCases.first { $0.rawValue == mode }
        }
        return ShareLink(
            id: id,
            slug: slug,
            publicUrl: "\(DemoSeedData.publicBaseUrl)/\(slug)",
            directDownloadUrl: "\(DemoSeedData.publicBaseUrl)/d/\(slug)",
            targetName: targetName,
            relativePath: relativePath,
            isDirectory: isDirectory,
            kind: parsedKind,
            allowFolderBrowse: allowFolderBrowse,
            collectionItemCount: collectionItemCount,
            fileSizeBytes: fileSizeBytes,
            mimeType: mimeType,
            isMarkdown: isMarkdown,
            isEncrypted: isEncrypted,
            encryptionMode: parsedEncryption,
            encryptionIv: encryptionIv,
            encryptionSalt: encryptionSalt,
            hasPassword: hasPassword,
            expiresAt: expiresAtEpochMs.map { Date(timeIntervalSince1970: TimeInterval($0) / 1000.0) },
            maxDownloads: maxDownloads,
            downloadCount: downloadCount,
            isRevoked: isRevoked,
            isActive: isActive(at: now),
            createdAt: Date(timeIntervalSince1970: TimeInterval(createdAtEpochMs) / 1000.0),
            lastAccessedAt: lastAccessedAtEpochMs.map { Date(timeIntervalSince1970: TimeInterval($0) / 1000.0) },
            createdByUsername: createdByUsername
        )
    }
}

private extension DemoFileRequestDto {
    func toDomain(now: Date) -> FileRequest {
        let nowMs = Int64(now.timeIntervalSince1970 * 1000)
        let active = !isRevoked &&
            (expiresAtEpochMs == nil || nowMs < (expiresAtEpochMs ?? 0)) &&
            (maxFiles == nil || uploadedFilesCount < (maxFiles ?? 0))
        return FileRequest(
            id: id,
            slug: slug,
            publicUrl: "\(DemoSeedData.publicBaseUrl)/r/\(slug)",
            title: title,
            description: description,
            destinationPath: destinationPath,
            hasPassword: hasPassword,
            expiresAt: expiresAtEpochMs.map { Date(timeIntervalSince1970: TimeInterval($0) / 1000.0) },
            maxFiles: maxFiles,
            uploadedFilesCount: uploadedFilesCount,
            maxFileSizeBytes: maxFileSizeBytes,
            maxTotalBytes: maxTotalBytes,
            uploadedTotalBytes: uploadedTotalBytes,
            allowedExtensions: allowedExtensions,
            isRevoked: isRevoked,
            isActive: active,
            createdAt: Date(timeIntervalSince1970: TimeInterval(createdAtEpochMs) / 1000.0),
            lastUploadAt: lastUploadAtEpochMs.map { Date(timeIntervalSince1970: TimeInterval($0) / 1000.0) },
            createdByUsername: createdByUsername
        )
    }
}

private extension DemoUserDto {
    func toDomain() -> UserAccount {
        UserAccount(
            id: id,
            username: username,
            role: UserRole.fromApiValue(role),
            isActive: isActive,
            rootPermissions: rootPermissions.map { UserRootPermission(rootName: $0.rootName, canWrite: $0.canWrite) },
            createdAt: Date(timeIntervalSince1970: TimeInterval(createdAtEpochMs) / 1000.0),
            twoFactorEnabled: twoFactorEnabled,
            requireTwoFactor: requireTwoFactor
        )
    }
}

private extension DemoInviteDto {
    func toDomain() -> UserInvite {
        UserInvite(
            id: id,
            role: UserRole.fromApiValue(role),
            rootPermissions: rootPermissions.map { UserRootPermission(rootName: $0.rootName, canWrite: $0.canWrite) },
            expiresAt: Date(timeIntervalSince1970: TimeInterval(expiresAtEpochMs) / 1000.0),
            createdAt: Date(timeIntervalSince1970: TimeInterval(createdAtEpochMs) / 1000.0)
        )
    }
}

private extension DemoSessionDto {
    func toDomain() -> UserSessionInfo {
        UserSessionInfo(
            id: id,
            deviceName: deviceName,
            createdAt: Date(timeIntervalSince1970: TimeInterval(createdAtEpochMs) / 1000.0),
            expiresAt: Date(timeIntervalSince1970: TimeInterval(expiresAtEpochMs) / 1000.0),
            isCurrent: isCurrent
        )
    }
}

private extension DemoWebhookDto {
    func toDomain() -> Webhook {
        Webhook(
            id: id,
            name: name,
            preset: WebhookPreset.fromWireValue(preset),
            url: url,
            hasSecret: hasSecret,
            events: events,
            isEnabled: isEnabled,
            lastStatus: lastStatus,
            lastError: lastError,
            lastTriggeredAt: lastTriggeredAtEpochMs.map { Date(timeIntervalSince1970: TimeInterval($0) / 1000.0) },
            createdAt: Date(timeIntervalSince1970: TimeInterval(createdAtEpochMs) / 1000.0)
        )
    }
}

private extension DemoApiTokenDto {
    func toDomain() -> ApiTokenInfo {
        ApiTokenInfo(
            id: id,
            name: name,
            tokenPrefix: tokenPrefix,
            scopes: scopes.compactMap { ApiTokenScope.fromWireValue($0) },
            expiresAt: expiresAtEpochMs.map { Date(timeIntervalSince1970: TimeInterval($0) / 1000.0) },
            lastUsedAt: lastUsedAtEpochMs.map { Date(timeIntervalSince1970: TimeInterval($0) / 1000.0) },
            createdAt: Date(timeIntervalSince1970: TimeInterval(createdAtEpochMs) / 1000.0)
        )
    }
}

private extension DemoAuditEventDto {
    func toDomain() -> AuditEvent {
        AuditEvent(
            id: id,
            createdAt: Date(timeIntervalSince1970: TimeInterval(createdAtEpochMs) / 1000.0),
            eventType: eventType,
            actorUserId: actorUserId,
            actorUsername: actorUsername,
            targetType: targetType,
            targetId: targetId,
            summary: summary,
            ipRedacted: ipRedacted
        )
    }
}
