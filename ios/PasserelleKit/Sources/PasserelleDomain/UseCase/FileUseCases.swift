import Foundation

enum PathNormalizer {
    static func normalize(_ raw: String) -> String {
        raw.trimmingCharacters(in: .whitespacesAndNewlines)
            .trimmingCharacters(in: CharacterSet(charactersIn: "/"))
    }

    static func normalizeRequired(_ paths: [String]) -> Result<[String], AppError> {
        let normalized = paths.map { normalize($0) }.filter { !$0.isEmpty }
        if normalized.isEmpty {
            return .failure(.validationError(field: "paths", reason: "At least one path is required"))
        }
        return .success(normalized)
    }

    static func isValidEntryName(_ name: String) -> Bool {
        if name.isEmpty || name == "." || name == ".." {
            return false
        }
        if name.contains("/") || name.contains("\\") || name.contains("\u{0000}") {
            return false
        }
        return true
    }
}

public struct GetCachedRootDirectoryUseCase: Sendable {
    private let fileRepository: FileRepository

    public init(fileRepository: FileRepository) {
        self.fileRepository = fileRepository
    }

    public func callAsFunction() -> DirectoryContent? {
        fileRepository.getCachedRootDirectory()
    }
}

public struct GetCachedDirectoryUseCase: Sendable {
    private let fileRepository: FileRepository

    public init(fileRepository: FileRepository) {
        self.fileRepository = fileRepository
    }

    public func callAsFunction(
        path: String = "",
        sortBy: SortOption = .name,
        sortOrder: SortDirection = .asc,
        showHidden: Bool = false
    ) -> DirectoryContent? {
        fileRepository.getCachedDirectory(
            path: PathNormalizer.normalize(path),
            sortBy: sortBy,
            sortOrder: sortOrder,
            showHidden: showHidden
        )
    }
}

public struct BrowseDirectoryUseCase: Sendable {
    private let fileRepository: FileRepository

    public init(fileRepository: FileRepository) {
        self.fileRepository = fileRepository
    }

    public func callAsFunction(
        path: String = "",
        sortBy: SortOption = .name,
        sortOrder: SortDirection = .asc,
        showHidden: Bool = false
    ) async -> Resource<DirectoryContent> {
        await fileRepository.browse(
            path: PathNormalizer.normalize(path),
            sortBy: sortBy,
            sortOrder: sortOrder,
            showHidden: showHidden
        )
    }
}

public struct SearchFilesUseCase: Sendable {
    private let fileRepository: FileRepository

    public init(fileRepository: FileRepository) {
        self.fileRepository = fileRepository
    }

    public func callAsFunction(
        query: String,
        path: String = "",
        showHidden: Bool = false,
        category: FileCategory? = nil,
        sortBy: SortOption = .name,
        sortOrder: SortDirection = .asc,
        limit: Int? = nil,
        refresh: Bool = false
    ) async -> Resource<SearchResult> {
        let trimmedQuery = query.trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmedQuery.isEmpty {
            return .error(.validationError(field: "query", reason: "Search query cannot be blank"))
        }
        return await fileRepository.search(
            query: trimmedQuery,
            path: PathNormalizer.normalize(path),
            showHidden: showHidden,
            category: category,
            sortBy: sortBy,
            sortOrder: sortOrder,
            limit: limit,
            refresh: refresh
        )
    }
}

public struct RenameFileUseCase: Sendable {
    private let fileRepository: FileRepository

    public init(fileRepository: FileRepository) {
        self.fileRepository = fileRepository
    }

    public func callAsFunction(
        path: String,
        newName: String,
        overwrite: Bool = false
    ) async -> Resource<FileRenameResult> {
        let normalizedPath = PathNormalizer.normalize(path)
        if normalizedPath.isEmpty {
            return .error(.validationError(field: "path", reason: "Path is required"))
        }
        let normalizedName = newName.trimmingCharacters(in: .whitespacesAndNewlines)
        if !PathNormalizer.isValidEntryName(normalizedName) {
            return .error(.validationError(field: "newName", reason: "Invalid file name"))
        }
        return await fileRepository.renameFile(
            path: normalizedPath,
            newName: normalizedName,
            overwrite: overwrite
        )
    }
}

public struct PreviewDeleteFilesUseCase: Sendable {
    private let fileRepository: FileRepository

    public init(fileRepository: FileRepository) {
        self.fileRepository = fileRepository
    }

    public func callAsFunction(paths: [String]) async -> Resource<FileDeletePreview> {
        switch PathNormalizer.normalizeRequired(paths) {
        case .failure(let error):
            return .error(error)
        case .success(let normalized):
            return await fileRepository.previewDelete(paths: normalized)
        }
    }
}

public struct DeleteFilesUseCase: Sendable {
    private let fileRepository: FileRepository

    public init(fileRepository: FileRepository) {
        self.fileRepository = fileRepository
    }

    public func callAsFunction(paths: [String]) async -> Resource<FileDeleteResult> {
        switch PathNormalizer.normalizeRequired(paths) {
        case .failure(let error):
            return .error(error)
        case .success(let normalized):
            return await fileRepository.deleteFiles(paths: normalized)
        }
    }
}

public struct CopyFilesUseCase: Sendable {
    private let fileRepository: FileRepository

    public init(fileRepository: FileRepository) {
        self.fileRepository = fileRepository
    }

    public func callAsFunction(
        paths: [String],
        destinationDir: String,
        overwrite: Bool = false
    ) async -> Resource<[FileItem]> {
        switch PathNormalizer.normalizeRequired(paths) {
        case .failure(let error):
            return .error(error)
        case .success(let normalized):
            return await fileRepository.copyFiles(
                paths: normalized,
                destinationDir: PathNormalizer.normalize(destinationDir),
                overwrite: overwrite
            )
        }
    }
}

public struct MoveFilesUseCase: Sendable {
    private let fileRepository: FileRepository

    public init(fileRepository: FileRepository) {
        self.fileRepository = fileRepository
    }

    public func callAsFunction(
        paths: [String],
        destinationDir: String,
        overwrite: Bool = false
    ) async -> Resource<FileMoveResult> {
        switch PathNormalizer.normalizeRequired(paths) {
        case .failure(let error):
            return .error(error)
        case .success(let normalized):
            return await fileRepository.moveFiles(
                paths: normalized,
                destinationDir: PathNormalizer.normalize(destinationDir),
                overwrite: overwrite
            )
        }
    }
}

public struct CreateFolderUseCase: Sendable {
    private let fileRepository: FileRepository

    public init(fileRepository: FileRepository) {
        self.fileRepository = fileRepository
    }

    public func callAsFunction(parentPath: String, name: String) async -> Resource<FileItem> {
        let normalizedName = name.trimmingCharacters(in: .whitespacesAndNewlines)
        if !PathNormalizer.isValidEntryName(normalizedName) {
            return .error(.validationError(field: "name", reason: "Invalid folder name"))
        }
        return await fileRepository.createDirectory(
            parentPath: PathNormalizer.normalize(parentPath),
            name: normalizedName
        )
    }
}

public struct UploadFilesToFolderUseCase: Sendable {
    private let fileRepository: FileRepository

    public init(fileRepository: FileRepository) {
        self.fileRepository = fileRepository
    }

    public func callAsFunction(
        destinationDir: String,
        files: [UploadFilePayload],
        overwrite: Bool = false,
        onProgress: @Sendable (UploadProgress) -> Void = { _ in }
    ) async -> Resource<[FileItem]> {
        if files.isEmpty {
            return .error(.validationError(field: "files", reason: "At least one file is required"))
        }
        return await fileRepository.uploadFiles(
            destinationDir: PathNormalizer.normalize(destinationDir),
            files: files,
            overwrite: overwrite,
            onProgress: onProgress
        )
    }
}

public struct ReadTextFileUseCase: Sendable {
    private let fileRepository: FileRepository

    public init(fileRepository: FileRepository) {
        self.fileRepository = fileRepository
    }

    public func callAsFunction(path: String) async -> Resource<FileTextContent> {
        let normalizedPath = PathNormalizer.normalize(path)
        if normalizedPath.isEmpty {
            return .error(.validationError(field: "path", reason: "Path is required"))
        }
        return await fileRepository.readTextFile(path: normalizedPath)
    }
}

public struct SaveTextFileUseCase: Sendable {
    private let fileRepository: FileRepository

    public init(fileRepository: FileRepository) {
        self.fileRepository = fileRepository
    }

    public func callAsFunction(
        path: String,
        content: String,
        expectedModifiedAt: Date? = nil
    ) async -> Resource<FileItem> {
        let normalizedPath = PathNormalizer.normalize(path)
        if normalizedPath.isEmpty {
            return .error(.validationError(field: "path", reason: "Path is required"))
        }
        return await fileRepository.writeTextFile(
            path: normalizedPath,
            content: content,
            expectedModifiedAt: expectedModifiedAt
        )
    }
}

public struct ObserveRootFoldersUseCase: Sendable {
    private let rootFolderRepository: RootFolderRepository

    public init(rootFolderRepository: RootFolderRepository) {
        self.rootFolderRepository = rootFolderRepository
    }

    public var currentValue: [RootFolder] {
        rootFolderRepository.currentRoots
    }

    public func callAsFunction() -> AsyncStream<[RootFolder]> {
        rootFolderRepository.observeRoots()
    }
}

public struct GetRootFoldersUseCase: Sendable {
    private let rootFolderRepository: RootFolderRepository

    public init(rootFolderRepository: RootFolderRepository) {
        self.rootFolderRepository = rootFolderRepository
    }

    public func callAsFunction() async -> Resource<[RootFolder]> {
        await rootFolderRepository.getRoots()
    }
}

public struct AddRootFolderUseCase: Sendable {
    private let rootFolderRepository: RootFolderRepository

    public init(rootFolderRepository: RootFolderRepository) {
        self.rootFolderRepository = rootFolderRepository
    }

    public func callAsFunction(
        name: String? = nil,
        path: String,
        isReadOnly: Bool = false
    ) async -> Resource<RootFolder> {
        let trimmedPath = path.trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmedPath.isEmpty {
            return .error(.validationError(field: "path", reason: "Path is required"))
        }
        let trimmedName = name?.trimmingCharacters(in: .whitespacesAndNewlines)
        let normalizedName = (trimmedName?.isEmpty == false) ? trimmedName : nil
        if let normalizedName {
            if normalizedName.count > 64 || !PathNormalizer.isValidEntryName(normalizedName) {
                return .error(.validationError(field: "name", reason: "Invalid folder alias"))
            }
        }
        return await rootFolderRepository.addRoot(
            name: normalizedName,
            path: trimmedPath,
            isReadOnly: isReadOnly
        )
    }
}

public struct UpdateRootFolderUseCase: Sendable {
    private let rootFolderRepository: RootFolderRepository

    public init(rootFolderRepository: RootFolderRepository) {
        self.rootFolderRepository = rootFolderRepository
    }

    public func callAsFunction(id: String, isReadOnly: Bool) async -> Resource<RootFolder> {
        let trimmedId = id.trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmedId.isEmpty {
            return .error(.validationError(field: "id", reason: "Root ID is required"))
        }
        return await rootFolderRepository.updateRootReadOnly(id: trimmedId, isReadOnly: isReadOnly)
    }
}

public struct DeleteRootFolderUseCase: Sendable {
    private let rootFolderRepository: RootFolderRepository

    public init(rootFolderRepository: RootFolderRepository) {
        self.rootFolderRepository = rootFolderRepository
    }

    public func callAsFunction(id: String) async -> Resource<Void> {
        await rootFolderRepository.deleteRoot(id: id)
    }
}
