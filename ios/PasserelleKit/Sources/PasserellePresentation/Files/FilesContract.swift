import Foundation
import PasserelleDomain

/// Display layout mode for directory entries, synchronized 1:1 with KMP `FilesViewMode`.
public enum FilesViewMode: String, Equatable, Hashable, Sendable, CaseIterable {
    case list
    case grid
}

/// Share expiration duration presets synchronized 1:1 with KMP `ExpiryPreset`.
public enum ExpiryPreset: Equatable, Hashable, Sendable, CaseIterable {
    case oneHour
    case oneDay
    case sevenDays
    case thirtyDays
    case never

    public var seconds: Int64? {
        switch self {
        case .oneHour: return 3600
        case .oneDay: return 86400
        case .sevenDays: return 604800
        case .thirtyDays: return 2592000
        case .never: return nil
        }
    }
}

/// Share download quota presets synchronized 1:1 with KMP `QuotaPreset`.
public enum QuotaPreset: Equatable, Hashable, Sendable, CaseIterable {
    case one
    case five
    case ten
    case unlimited

    public var limit: Int? {
        switch self {
        case .one: return 1
        case .five: return 5
        case .ten: return 10
        case .unlimited: return nil
        }
    }
}

/// File transfer operation mode synchronized 1:1 with KMP `TransferMode`.
public enum TransferMode: String, Equatable, Hashable, Sendable, CaseIterable {
    case copy
    case move
}

/// Text/Markdown editor display mode synchronized 1:1 with KMP `TextEditorViewMode`.
public enum TextEditorViewMode: String, Equatable, Hashable, Sendable, CaseIterable {
    case preview
    case edit
}

public struct CreateShareFormState: Equatable, Sendable {
    public var expiryPreset: ExpiryPreset
    public var quotaPreset: QuotaPreset
    public var customQuotaText: String
    public var password: String
    public var customSlug: String
    public var allowFolderBrowse: Bool
    public var isSubmitting: Bool
    public var error: UiError?

    public init(
        expiryPreset: ExpiryPreset = .sevenDays,
        quotaPreset: QuotaPreset = .unlimited,
        customQuotaText: String = "",
        password: String = "",
        customSlug: String = "",
        allowFolderBrowse: Bool = true,
        isSubmitting: Bool = false,
        error: UiError? = nil
    ) {
        self.expiryPreset = expiryPreset
        self.quotaPreset = quotaPreset
        self.customQuotaText = customQuotaText
        self.password = password
        self.customSlug = customSlug
        self.allowFolderBrowse = allowFolderBrowse
        self.isSubmitting = isSubmitting
        self.error = error
    }
}

public struct RenameDialogState: Equatable, Sendable {
    public var item: FileItem
    public var newName: String
    public var isSubmitting: Bool
    public var validationError: Bool
    public var error: UiError?

    public init(
        item: FileItem,
        newName: String,
        isSubmitting: Bool = false,
        validationError: Bool = false,
        error: UiError? = nil
    ) {
        self.item = item
        self.newName = newName
        self.isSubmitting = isSubmitting
        self.validationError = validationError
        self.error = error
    }
}

public struct DeleteDialogState: Equatable, Sendable {
    public var items: [FileItem]
    public var isLoadingPreview: Bool
    public var affectedShareCount: Int64
    public var isDeleting: Bool
    public var error: UiError?

    public var hasDirectory: Bool {
        items.contains { $0.isDirectory }
    }

    public init(
        items: [FileItem],
        isLoadingPreview: Bool = true,
        affectedShareCount: Int64 = 0,
        isDeleting: Bool = false,
        error: UiError? = nil
    ) {
        self.items = items
        self.isLoadingPreview = isLoadingPreview
        self.affectedShareCount = affectedShareCount
        self.isDeleting = isDeleting
        self.error = error
    }
}

public struct DestinationPickerState: Equatable, Sendable {
    public var mode: TransferMode
    public var sourcePaths: [String]
    public var currentPath: String
    public var parentPath: String?
    public var breadcrumbs: [Breadcrumb]
    public var directories: [FileItem]
    public var isCurrentDirWritable: Bool
    public var isLoading: Bool
    public var isSubmitting: Bool
    public var error: UiError?

    public init(
        mode: TransferMode,
        sourcePaths: [String],
        currentPath: String = "",
        parentPath: String? = nil,
        breadcrumbs: [Breadcrumb] = [Breadcrumb(name: "Racine", path: "")],
        directories: [FileItem] = [],
        isCurrentDirWritable: Bool = false,
        isLoading: Bool = true,
        isSubmitting: Bool = false,
        error: UiError? = nil
    ) {
        self.mode = mode
        self.sourcePaths = sourcePaths
        self.currentPath = currentPath
        self.parentPath = parentPath
        self.breadcrumbs = breadcrumbs
        self.directories = directories
        self.isCurrentDirWritable = isCurrentDirWritable
        self.isLoading = isLoading
        self.isSubmitting = isSubmitting
        self.error = error
    }
}

public enum PendingOverwriteAction: Equatable, Sendable {
    case rename(path: String, newName: String)
    case copy(paths: [String], destinationDir: String)
    case move(paths: [String], destinationDir: String)
    case upload(files: [PickedFile], destinationDir: String)
}

public struct CreateFolderDialogState: Equatable, Sendable {
    public var name: String
    public var isSubmitting: Bool
    public var validationError: Bool
    public var error: UiError?

    public init(
        name: String = "",
        isSubmitting: Bool = false,
        validationError: Bool = false,
        error: UiError? = nil
    ) {
        self.name = name
        self.isSubmitting = isSubmitting
        self.validationError = validationError
        self.error = error
    }
}

public struct UploadProgressState: Equatable, Sendable {
    public var completedFiles: Int
    public var totalFiles: Int
    public var currentFileName: String
    public var fraction: Double

    public init(
        completedFiles: Int,
        totalFiles: Int,
        currentFileName: String,
        fraction: Double = 0.0
    ) {
        self.completedFiles = completedFiles
        self.totalFiles = totalFiles
        self.currentFileName = currentFileName
        self.fraction = fraction
    }
}

public struct TextEditorState: Equatable, Sendable {
    public var item: FileItem
    public var content: String
    public var savedContent: String
    public var modifiedAt: Date?
    public var isWritable: Bool
    public var isMarkdown: Bool
    public var viewMode: TextEditorViewMode
    public var isLoading: Bool
    public var isSaving: Bool
    public var hasConflict: Bool
    public var showDiscardConfirm: Bool
    public var error: UiError?

    public var isDirty: Bool {
        !isLoading && content != savedContent
    }

    public init(
        item: FileItem,
        content: String = "",
        savedContent: String = "",
        modifiedAt: Date? = nil,
        isWritable: Bool = true,
        isMarkdown: Bool = false,
        viewMode: TextEditorViewMode = .edit,
        isLoading: Bool = true,
        isSaving: Bool = false,
        hasConflict: Bool = false,
        showDiscardConfirm: Bool = false,
        error: UiError? = nil
    ) {
        self.item = item
        self.content = content
        self.savedContent = savedContent
        self.modifiedAt = modifiedAt
        self.isWritable = isWritable
        self.isMarkdown = isMarkdown
        self.viewMode = viewMode
        self.isLoading = isLoading
        self.isSaving = isSaving
        self.hasConflict = hasConflict
        self.showDiscardConfirm = showDiscardConfirm
        self.error = error
    }
}

public struct OverwriteConfirmState: Equatable, Sendable {
    public var action: PendingOverwriteAction
    public var isSubmitting: Bool
    public var error: UiError?

    public init(
        action: PendingOverwriteAction,
        isSubmitting: Bool = false,
        error: UiError? = nil
    ) {
        self.action = action
        self.isSubmitting = isSubmitting
        self.error = error
    }
}

public struct CollectionShareDialogState: Equatable, Sendable {
    public var paths: [String]
    public var title: String
    public var expiryPreset: ExpiryPreset
    public var password: String
    public var customSlug: String
    public var isSubmitting: Bool
    public var error: UiError?

    public init(
        paths: [String],
        title: String = "",
        expiryPreset: ExpiryPreset = .sevenDays,
        password: String = "",
        customSlug: String = "",
        isSubmitting: Bool = false,
        error: UiError? = nil
    ) {
        self.paths = paths
        self.title = title
        self.expiryPreset = expiryPreset
        self.password = password
        self.customSlug = customSlug
        self.isSubmitting = isSubmitting
        self.error = error
    }
}

public struct FilePreviewDialogState: Equatable, Sendable {
    public var item: FileItem
    public var imageBytes: Data?
    public var thumbnailBytes: Data?
    public var isLoading: Bool
    public var error: UiError?

    public init(
        item: FileItem,
        imageBytes: Data? = nil,
        thumbnailBytes: Data? = nil,
        isLoading: Bool = false,
        error: UiError? = nil
    ) {
        self.item = item
        self.imageBytes = imageBytes
        self.thumbnailBytes = thumbnailBytes
        self.isLoading = isLoading
        self.error = error
    }
}

public struct FileRequestDialogState: Equatable, Sendable {
    public var destinationPath: String
    public var folderName: String
    public var title: String
    public var description: String
    public var customSlug: String
    public var password: String
    public var expiryPreset: ExpiryPreset
    public var maxFilesText: String
    public var maxFileSizeText: String
    public var maxFileSizeUnit: FileSizeUnit
    public var allowedExtensionsText: String
    public var isSubmitting: Bool
    public var error: UiError?

    public init(
        destinationPath: String,
        folderName: String,
        title: String = "",
        description: String = "",
        customSlug: String = "",
        password: String = "",
        expiryPreset: ExpiryPreset = .sevenDays,
        maxFilesText: String = "",
        maxFileSizeText: String = "",
        maxFileSizeUnit: FileSizeUnit = .defaultUnit,
        allowedExtensionsText: String = "",
        isSubmitting: Bool = false,
        error: UiError? = nil
    ) {
        self.destinationPath = destinationPath
        self.folderName = folderName
        self.title = title
        self.description = description
        self.customSlug = customSlug
        self.password = password
        self.expiryPreset = expiryPreset
        self.maxFilesText = maxFilesText
        self.maxFileSizeText = maxFileSizeText
        self.maxFileSizeUnit = maxFileSizeUnit
        self.allowedExtensionsText = allowedExtensionsText
        self.isSubmitting = isSubmitting
        self.error = error
    }
}

/// Immutable UI state for the Files browser, inspector, and file operations.
public struct FilesUiState: Equatable, Sendable {
    public var currentPath: String
    public var parentPath: String?
    public var breadcrumbs: [Breadcrumb]
    public var entries: [FileItem]
    public var isCurrentDirectoryWritable: Bool
    public var searchQuery: String
    public var isSearchActive: Bool
    public var searchCategory: FileCategory?
    public var searchAllRoots: Bool
    public var searchTotalCount: Int
    public var searchTruncated: Bool
    public var sortOption: SortOption
    public var sortDirection: SortDirection
    public var showHidden: Bool
    public var viewMode: FilesViewMode
    public var isLoading: Bool
    public var isLoadingIndicatorVisible: Bool
    public var isPullToRefreshVisible: Bool
    public var error: UiError?
    public var selectedItem: FileItem?
    public var selectedItemShares: [ShareLink]
    public var isLoadingSelectedShares: Bool
    public var createShareForm: CreateShareFormState
    public var lastCreatedShare: ShareLink?
    public var thumbnails: [String: Data]
    public var qrSvgForModal: String?
    public var qrShareTitle: String?
    public var rootFolders: [RootFolder]
    public var isSelectionMode: Bool
    public var selectedPaths: Set<String>
    public var renameDialog: RenameDialogState?
    public var deleteDialog: DeleteDialogState?
    public var destinationPicker: DestinationPickerState?
    public var overwriteConfirm: OverwriteConfirmState?
    public var createFolderDialog: CreateFolderDialogState?
    public var uploadProgress: UploadProgressState?
    public var textEditor: TextEditorState?
    public var collectionShareDialog: CollectionShareDialogState?
    public var filePreviewDialog: FilePreviewDialogState?
    public var createdCollectionUrl: String?
    public var fileRequestDialog: FileRequestDialogState?
    public var createdFileRequestUrl: String?
    public var isDragOver: Bool

    public init(
        currentPath: String = "",
        parentPath: String? = nil,
        breadcrumbs: [Breadcrumb] = [Breadcrumb(name: "Racine", path: "")],
        entries: [FileItem] = [],
        isCurrentDirectoryWritable: Bool = true,
        searchQuery: String = "",
        isSearchActive: Bool = false,
        searchCategory: FileCategory? = nil,
        searchAllRoots: Bool = false,
        searchTotalCount: Int = 0,
        searchTruncated: Bool = false,
        sortOption: SortOption = .name,
        sortDirection: SortDirection = .asc,
        showHidden: Bool = false,
        viewMode: FilesViewMode = .list,
        isLoading: Bool = false,
        isLoadingIndicatorVisible: Bool = false,
        isPullToRefreshVisible: Bool = false,
        error: UiError? = nil,
        selectedItem: FileItem? = nil,
        selectedItemShares: [ShareLink] = [],
        isLoadingSelectedShares: Bool = false,
        createShareForm: CreateShareFormState = CreateShareFormState(),
        lastCreatedShare: ShareLink? = nil,
        thumbnails: [String: Data] = [:],
        qrSvgForModal: String? = nil,
        qrShareTitle: String? = nil,
        rootFolders: [RootFolder] = [],
        isSelectionMode: Bool = false,
        selectedPaths: Set<String> = [],
        renameDialog: RenameDialogState? = nil,
        deleteDialog: DeleteDialogState? = nil,
        destinationPicker: DestinationPickerState? = nil,
        overwriteConfirm: OverwriteConfirmState? = nil,
        createFolderDialog: CreateFolderDialogState? = nil,
        uploadProgress: UploadProgressState? = nil,
        textEditor: TextEditorState? = nil,
        collectionShareDialog: CollectionShareDialogState? = nil,
        filePreviewDialog: FilePreviewDialogState? = nil,
        createdCollectionUrl: String? = nil,
        fileRequestDialog: FileRequestDialogState? = nil,
        createdFileRequestUrl: String? = nil,
        isDragOver: Bool = false
    ) {
        self.currentPath = currentPath
        self.parentPath = parentPath
        self.breadcrumbs = breadcrumbs
        self.entries = entries
        self.isCurrentDirectoryWritable = isCurrentDirectoryWritable
        self.searchQuery = searchQuery
        self.isSearchActive = isSearchActive
        self.searchCategory = searchCategory
        self.searchAllRoots = searchAllRoots
        self.searchTotalCount = searchTotalCount
        self.searchTruncated = searchTruncated
        self.sortOption = sortOption
        self.sortDirection = sortDirection
        self.showHidden = showHidden
        self.viewMode = viewMode
        self.isLoading = isLoading
        self.isLoadingIndicatorVisible = isLoadingIndicatorVisible
        self.isPullToRefreshVisible = isPullToRefreshVisible
        self.error = error
        self.selectedItem = selectedItem
        self.selectedItemShares = selectedItemShares
        self.isLoadingSelectedShares = isLoadingSelectedShares
        self.createShareForm = createShareForm
        self.lastCreatedShare = lastCreatedShare
        self.thumbnails = thumbnails
        self.qrSvgForModal = qrSvgForModal
        self.qrShareTitle = qrShareTitle
        self.rootFolders = rootFolders
        self.isSelectionMode = isSelectionMode
        self.selectedPaths = selectedPaths
        self.renameDialog = renameDialog
        self.deleteDialog = deleteDialog
        self.destinationPicker = destinationPicker
        self.overwriteConfirm = overwriteConfirm
        self.createFolderDialog = createFolderDialog
        self.uploadProgress = uploadProgress
        self.textEditor = textEditor
        self.collectionShareDialog = collectionShareDialog
        self.filePreviewDialog = filePreviewDialog
        self.createdCollectionUrl = createdCollectionUrl
        self.fileRequestDialog = fileRequestDialog
        self.createdFileRequestUrl = createdFileRequestUrl
        self.isDragOver = isDragOver
    }

    public var hasWritableRoot: Bool {
        if !rootFolders.isEmpty {
            return rootFolders.contains { !$0.isReadOnly }
        }
        return isCurrentDirectoryWritable || (currentPath.isEmpty && entries.contains { $0.isWritable })
    }

    public var selectedEntries: [FileItem] {
        entries.filter { selectedPaths.contains($0.path) }
    }

    public var canCopySelected: Bool {
        !selectedEntries.isEmpty && hasWritableRoot
    }

    public var canMoveSelected: Bool {
        !selectedEntries.isEmpty && selectedEntries.allSatisfy { canMoveItem($0) }
    }

    public var canDeleteSelected: Bool {
        !selectedEntries.isEmpty && selectedEntries.allSatisfy { canDeleteItem($0) }
    }

    public var showReadOnlyDirectoryNotice: Bool {
        !isSearchActive &&
            !isCurrentDirectoryWritable &&
            !(currentPath.isEmpty && isVirtualMultiRootTopLevel)
    }

    public var isVirtualMultiRootTopLevel: Bool {
        rootFolders.count > 1 ||
            (!isSearchActive && currentPath.isEmpty && !isCurrentDirectoryWritable && entries.contains { $0.isWritable })
    }

    public func isRootFolderEntry(_ item: FileItem) -> Bool {
        isVirtualMultiRootTopLevel && !item.path.contains("/")
    }

    public func canRenameItem(_ item: FileItem) -> Bool {
        item.isWritable && !isRootFolderEntry(item)
    }

    public func canCopyItem(_ item: FileItem) -> Bool {
        hasWritableRoot
    }

    public func canMoveItem(_ item: FileItem) -> Bool {
        item.isWritable && !isRootFolderEntry(item)
    }

    public func canDeleteItem(_ item: FileItem) -> Bool {
        item.isWritable && !isRootFolderEntry(item)
    }

    public var localBackDepth: Int {
        (isSearchActive ? 1 : 0) +
            (qrSvgForModal != nil ? 1 : 0) +
            (isSelectionMode ? 1 : 0) +
            (renameDialog != nil ? 1 : 0) +
            (deleteDialog != nil ? 1 : 0) +
            (destinationPicker != nil ? 1 : 0) +
            (overwriteConfirm != nil ? 1 : 0) +
            (createFolderDialog != nil ? 1 : 0) +
            (textEditor != nil ? 1 : 0) +
            (collectionShareDialog != nil ? 1 : 0) +
            (filePreviewDialog != nil ? 1 : 0) +
            (fileRequestDialog != nil ? 1 : 0)
    }

    public var hasLocalBackHandler: Bool {
        localBackDepth > 0
    }

    public var backDepth: Int {
        currentPath.split(separator: "/").filter { !$0.isEmpty }.count + localBackDepth
    }

    public var canHandleBack: Bool {
        backDepth > 0
    }
}

private let editableTextExtensions: Set<String> = [
    "txt", "md", "markdown", "json", "xml", "yaml", "yml", "toml", "ini", "cfg", "conf",
    "csv", "tsv", "log", "env", "sh", "bash", "zsh", "kt", "kts", "java", "rs", "py",
    "js", "mjs", "cjs", "ts", "tsx", "jsx", "css", "scss", "html", "htm", "sql", "c",
    "h", "cpp", "hpp", "go", "rb", "php", "swift", "gradle", "properties", "dockerfile",
    "gitignore", "editorconfig",
]

private let previewableExtensions: Set<String> = [
    "jpg", "jpeg", "png", "gif", "webp", "avif", "bmp",
    "mp4", "webm", "mov", "mp3", "wav", "ogg", "m4a", "flac", "pdf",
]

private func normalizedFileExtension(from name: String) -> String {
    guard let dotIndex = name.lastIndex(of: ".") else {
        return ""
    }
    let afterDot = name.index(after: dotIndex)
    return String(name[afterDot...]).lowercased()
}

private func normalizedMimeType(from mimeType: String?) -> String? {
    guard let mimeType else { return nil }
    let base = mimeType.split(separator: ";", maxSplits: 1, omittingEmptySubsequences: false).first ?? ""
    return String(base).trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
}

public func isEditableTextFile(_ item: FileItem) -> Bool {
    if item.isDirectory { return false }
    if let mime = normalizedMimeType(from: item.mimeType) {
        if mime.hasPrefix("text/") ||
            mime == "application/json" ||
            mime == "application/xml" ||
            mime == "application/javascript" ||
            mime == "application/x-yaml" ||
            mime == "application/toml" {
            return true
        }
    }
    let lowerName = item.name.lowercased()
    let ext = normalizedFileExtension(from: lowerName)
    return editableTextExtensions.contains(ext) ||
        ["readme", "license", "makefile", "dockerfile"].contains(lowerName)
}

public func isMarkdownFile(_ item: FileItem) -> Bool {
    if item.isDirectory { return false }
    if let mime = normalizedMimeType(from: item.mimeType),
       mime == "text/markdown" || mime == "text/x-markdown" {
        return true
    }
    let ext = normalizedFileExtension(from: item.name)
    return ext == "md" || ext == "markdown"
}

public func resolveParentPath(
    currentPath: String,
    parentPath: String?,
    breadcrumbs: [Breadcrumb]
) -> String? {
    let slashSet = CharacterSet(charactersIn: "/")
    let normalizedCurrent = currentPath.trimmingCharacters(in: slashSet)
    if normalizedCurrent.isEmpty { return nil }
    if let parentPath {
        return parentPath.trimmingCharacters(in: slashSet)
    }
    if breadcrumbs.count > 1 {
        return breadcrumbs[breadcrumbs.count - 2].path.trimmingCharacters(in: slashSet)
    }
    if let lastSlash = normalizedCurrent.lastIndex(of: "/") {
        return String(normalizedCurrent[..<lastSlash])
    }
    return ""
}

public func isPreviewableFile(_ item: FileItem) -> Bool {
    if item.isDirectory { return false }
    let mime = normalizedMimeType(from: item.mimeType) ?? ""
    let ext = normalizedFileExtension(from: item.name)
    return mime.hasPrefix("image/") ||
        mime.hasPrefix("video/") ||
        mime.hasPrefix("audio/") ||
        mime == "application/pdf" ||
        previewableExtensions.contains(ext)
}

/// One-off UI feedback and navigation events emitted by `FilesViewModel`.
public enum FilesEvent: Equatable, Sendable {
    public enum MessageType: Equatable, Sendable {
        case linkCopied
        case shareCreated
        case collectionCreated
        case requestCreated
        case fileRenamed
        case filesDeleted
        case filesCopied
        case filesMoved
        case folderCreated
        case filesUploaded
        case fileSaved
    }

    case showMessage(type: MessageType, count: Int = 1, secondaryCount: Int = 0)
    case openUrl(String)
}

internal extension ShareOutcome {
    func toFilesMessageTypeOrNull() -> FilesEvent.MessageType? {
        switch self {
        case .copiedToClipboard:
            return .linkCopied
        case .openedNativeSheet:
            return nil
        }
    }
}
