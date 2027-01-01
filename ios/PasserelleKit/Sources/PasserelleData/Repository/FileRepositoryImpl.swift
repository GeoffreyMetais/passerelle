import Foundation
import PasserelleDomain

public final class FileRepositoryImpl: FileRepository, @unchecked Sendable {
    private struct DirectoryCacheKey: Hashable, Sendable {
        let path: String
        let sortBy: SortOption
        let sortOrder: SortDirection
        let showHidden: Bool
    }

    private static let maxMemoryDirectoryCacheEntries = 64

    private let apiClient: PasserelleAPIClient
    private let localCache: (any LocalKeyValueStore)?
    private let sessionStore: (any SessionStore)?
    private let shareRepository: (any ShareRepository)?
    private let cacheLock = NSLock()
    private var memoryDirectoryCache: [(key: DirectoryCacheKey, value: DirectoryContent)] = []
    private var cachedSessionRefreshToken: String?

    public init(
        apiClient: PasserelleAPIClient,
        localCache: (any LocalKeyValueStore)? = nil,
        sessionStore: (any SessionStore)? = nil,
        shareRepository: (any ShareRepository)? = nil
    ) {
        self.apiClient = apiClient
        self.localCache = localCache
        self.sessionStore = sessionStore
        self.shareRepository = shareRepository
    }

    public func getCachedRootDirectory() -> DirectoryContent? {
        guard let raw = localCache?.getString(key: rootDirectoryCacheKey),
              let data = raw.data(using: .utf8),
              let dto = try? JSONDecoder().decode(DirectoryContentDto.self, from: data),
              let domain = try? dto.toDomain() else {
            return nil
        }
        return domain
    }

    public func getCachedDirectory(
        path: String,
        sortBy: SortOption,
        sortOrder: SortDirection,
        showHidden: Bool
    ) -> DirectoryContent? {
        let normalizedPath = Self.normalizePath(path)
        let key = DirectoryCacheKey(path: normalizedPath, sortBy: sortBy, sortOrder: sortOrder, showHidden: showHidden)
        let cached: DirectoryContent? = cacheLock.withLock {
            syncMemoryCacheWithSessionLocked()
            return memoryDirectoryCache.first(where: { $0.key == key })?.value
        }
        if let cached {
            return cached
        }
        if normalizedPath.isEmpty && sortBy == .name && sortOrder == .asc && !showHidden {
            return getCachedRootDirectory()
        }
        return nil
    }

    public func browse(
        path: String,
        sortBy: SortOption,
        sortOrder: SortDirection,
        showHidden: Bool
    ) async -> Resource<DirectoryContent> {
        let normalizedPath = Self.normalizePath(path)
        let queryItems = [
            URLQueryItem(name: "path", value: normalizedPath),
            URLQueryItem(name: "sortBy", value: sortBy.rawValue),
            URLQueryItem(name: "sortOrder", value: sortOrder.rawValue),
            URLQueryItem(name: "showHidden", value: showHidden ? "true" : "false"),
        ]
        let response: Resource<DirectoryContentDto> = await apiClient.get(
            path: APIEndpoints.files,
            queryItems: queryItems
        )
        switch response {
        case .error(let err):
            return .error(err)
        case .success(let dto):
            do {
                let domain = try dto.toDomain()
                let key = DirectoryCacheKey(path: normalizedPath, sortBy: sortBy, sortOrder: sortOrder, showHidden: showHidden)
                cacheDirectoryInMemory(key: key, content: domain)
                if let localCache,
                   normalizedPath.isEmpty && sortBy == .name && sortOrder == .asc && !showHidden,
                   let data = try? JSONEncoder().encode(dto),
                   let raw = String(data: data, encoding: .utf8) {
                    localCache.putString(key: rootDirectoryCacheKey, value: raw)
                }
                return .success(domain)
            } catch {
                return .error(.unexpectedError(details: error.localizedDescription))
            }
        }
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
        var queryItems = [
            URLQueryItem(name: "q", value: query),
            URLQueryItem(name: "path", value: path),
            URLQueryItem(name: "showHidden", value: showHidden ? "true" : "false"),
            URLQueryItem(name: "sortBy", value: sortBy.rawValue),
            URLQueryItem(name: "sortOrder", value: sortOrder.rawValue),
        ]
        if let category {
            queryItems.append(URLQueryItem(name: "type", value: category.rawValue))
        }
        if let limit {
            queryItems.append(URLQueryItem(name: "limit", value: String(limit)))
        }
        if refresh {
            queryItems.append(URLQueryItem(name: "refresh", value: "true"))
        }
        let response: Resource<SearchResponseDto> = await apiClient.get(
            path: APIEndpoints.filesSearch,
            queryItems: queryItems
        )
        return response.tryMap { try $0.toDomain() }
    }

    public func getThumbnail(path: String) async -> Resource<Data> {
        await apiClient.getData(
            path: APIEndpoints.filesThumbnail,
            queryItems: [URLQueryItem(name: "path", value: path)]
        )
    }

    public func getFileBytes(path: String) async -> Resource<Data> {
        await apiClient.getData(
            path: APIEndpoints.filesDownload,
            queryItems: [
                URLQueryItem(name: "path", value: path),
                URLQueryItem(name: "inline", value: "true"),
            ]
        )
    }

    public func getDirectDownloadUrl(path: String, inline: Bool) async -> Resource<String> {
        let baseUrl = await apiClient.resolvedBaseUrl()
        let ticketResponse: Resource<DownloadTicketResponseDto> = await apiClient.post(
            path: APIEndpoints.filesDownloadTicket,
            body: DownloadTicketRequestDto(path: path)
        )
        switch ticketResponse {
        case .error(let err):
            return .error(err)
        case .success(let ticketDto):
            guard var components = URLComponents(string: "\(baseUrl)\(APIEndpoints.filesDownload)") else {
                return .error(.validationError(field: "serverUrl", reason: "Invalid URL"))
            }
            var items = [
                URLQueryItem(name: "path", value: path),
                URLQueryItem(name: "ticket", value: ticketDto.ticket),
            ]
            if inline {
                items.append(URLQueryItem(name: "inline", value: "true"))
            }
            components.queryItems = items
            guard let built = components.string else {
                return .error(.validationError(field: "serverUrl", reason: "Invalid URL"))
            }
            return .success(built)
        }
    }

    public func renameFile(path: String, newName: String, overwrite: Bool) async -> Resource<FileRenameResult> {
        let response: Resource<FileRenameResultDto> = await apiClient.post(
            path: APIEndpoints.filesRename,
            body: RenameFileRequestDto(path: path, newName: newName, overwrite: overwrite)
        )
        let mapped = response.tryMap { try $0.toDomain() }
        if case .success(let data) = mapped {
            invalidateDirectoryCaches()
            if data.updatedShareCount > 0 {
                _ = await shareRepository?.getShares(path: nil, activeOnly: false)
            }
        }
        return mapped
    }

    public func previewDelete(paths: [String]) async -> Resource<FileDeletePreview> {
        let response: Resource<FileDeletePreviewDto> = await apiClient.post(
            path: APIEndpoints.filesDeletePreview,
            body: FilePathsRequestDto(paths: paths)
        )
        return response.map { $0.toDomain() }
    }

    public func deleteFiles(paths: [String]) async -> Resource<FileDeleteResult> {
        let response: Resource<FileDeleteResultDto> = await apiClient.post(
            path: APIEndpoints.filesDelete,
            body: FilePathsRequestDto(paths: paths)
        )
        let mapped = response.map { $0.toDomain() }
        if case .success(let data) = mapped {
            invalidateDirectoryCaches()
            if data.revokedShareCount > 0 {
                _ = await shareRepository?.getShares(path: nil, activeOnly: false)
            }
        }
        return mapped
    }

    public func copyFiles(paths: [String], destinationDir: String, overwrite: Bool) async -> Resource<[FileItem]> {
        let response: Resource<FileCopyResultDto> = await apiClient.post(
            path: APIEndpoints.filesCopy,
            body: TransferFilesRequestDto(paths: paths, destinationDir: destinationDir, overwrite: overwrite)
        )
        let mapped = response.tryMap { try $0.entries.map { try $0.toDomain() } }
        if case .success = mapped {
            invalidateDirectoryCaches()
        }
        return mapped
    }

    public func moveFiles(paths: [String], destinationDir: String, overwrite: Bool) async -> Resource<FileMoveResult> {
        let response: Resource<FileMoveResultDto> = await apiClient.post(
            path: APIEndpoints.filesMove,
            body: TransferFilesRequestDto(paths: paths, destinationDir: destinationDir, overwrite: overwrite)
        )
        let mapped = response.tryMap { try $0.toDomain() }
        if case .success(let data) = mapped {
            invalidateDirectoryCaches()
            if data.updatedShareCount > 0 {
                _ = await shareRepository?.getShares(path: nil, activeOnly: false)
            }
        }
        return mapped
    }

    public func createDirectory(parentPath: String, name: String) async -> Resource<FileItem> {
        let response: Resource<SingleEntryResponseDto> = await apiClient.post(
            path: APIEndpoints.filesMkdir,
            body: CreateDirectoryRequestDto(parentPath: parentPath, name: name)
        )
        let mapped = response.tryMap { try $0.entry.toDomain() }
        if case .success = mapped {
            invalidateDirectoryCaches()
        }
        return mapped
    }

    public func uploadFiles(
        destinationDir: String,
        files: [UploadFilePayload],
        overwrite: Bool,
        onProgress: @Sendable (UploadProgress) -> Void
    ) async -> Resource<[FileItem]> {
        let totalBytes = files.reduce(Int64(0)) { $0 + Int64($1.bytes.count) }
        let firstName = files.first?.name ?? ""
        onProgress(
            UploadProgress(
                completedFiles: 0,
                totalFiles: files.count,
                currentFileName: firstName,
                bytesSent: 0,
                totalBytes: totalBytes
            )
        )

        let parts = files.map { payload in
            MultipartFilePart(
                fieldName: "file",
                fileName: payload.name,
                mimeType: payload.mimeType,
                data: payload.bytes
            )
        }
        let response: Resource<UploadFilesResponseDto> = await apiClient.uploadMultipart(
            path: APIEndpoints.filesUpload,
            fields: [
                ("destinationDir", destinationDir),
                ("overwrite", overwrite ? "true" : "false"),
            ],
            files: parts
        )
        let mapped = response.tryMap { try $0.entries.map { try $0.toDomain() } }
        if case .success = mapped {
            onProgress(
                UploadProgress(
                    completedFiles: files.count,
                    totalFiles: files.count,
                    currentFileName: files.last?.name ?? "",
                    bytesSent: totalBytes,
                    totalBytes: totalBytes
                )
            )
            invalidateDirectoryCaches()
        }
        return mapped
    }

    public func readTextFile(path: String) async -> Resource<FileTextContent> {
        let response: Resource<FileTextContentDto> = await apiClient.get(
            path: APIEndpoints.filesContent,
            queryItems: [URLQueryItem(name: "path", value: path)]
        )
        return response.tryMap { try $0.toDomain() }
    }

    public func writeTextFile(path: String, content: String, expectedModifiedAt: Date?) async -> Resource<FileItem> {
        let response: Resource<SingleEntryResponseDto> = await apiClient.put(
            path: APIEndpoints.filesContent,
            body: WriteTextFileRequestDto(
                path: path,
                content: content,
                expectedModifiedAt: expectedModifiedAt.map(PasserelleDateCodec.format)
            )
        )
        let mapped = response.tryMap { try $0.entry.toDomain() }
        if case .success = mapped {
            invalidateDirectoryCaches()
        }
        return mapped
    }

    private func syncMemoryCacheWithSessionLocked() {
        guard let sessionStore else { return }
        let currentRefreshToken = sessionStore.currentSession?.refreshToken
        if currentRefreshToken == nil || currentRefreshToken != cachedSessionRefreshToken {
            memoryDirectoryCache.removeAll()
            cachedSessionRefreshToken = currentRefreshToken
        }
    }

    private func invalidateDirectoryCaches() {
        cacheLock.withLock {
            memoryDirectoryCache.removeAll()
        }
        localCache?.remove(key: rootDirectoryCacheKey)
    }

    private func cacheDirectoryInMemory(key: DirectoryCacheKey, content: DirectoryContent) {
        cacheLock.withLock {
            syncMemoryCacheWithSessionLocked()
            if sessionStore != nil && sessionStore?.currentSession == nil {
                return
            }
            memoryDirectoryCache.removeAll { $0.key == key }
            memoryDirectoryCache.append((key, content))
            if memoryDirectoryCache.count > Self.maxMemoryDirectoryCacheEntries {
                memoryDirectoryCache.removeFirst()
            }
        }
    }

    private static func normalizePath(_ path: String) -> String {
        path.trimmingCharacters(in: .whitespacesAndNewlines)
            .trimmingCharacters(in: CharacterSet(charactersIn: "/"))
    }
}

private extension NSLock {
    func withLock<T>(_ body: () -> T) -> T {
        lock()
        defer { unlock() }
        return body()
    }
}
