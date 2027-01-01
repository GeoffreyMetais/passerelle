import Foundation
import Observation
import PasserelleDomain

private extension FileItem {
    func withActiveShareCount(_ count: Int) -> FileItem {
        FileItem(
            name: name,
            path: path,
            isDirectory: isDirectory,
            sizeBytes: sizeBytes,
            modifiedAt: modifiedAt,
            mimeType: mimeType,
            hasThumbnail: hasThumbnail,
            activeShareCount: count,
            isWritable: isWritable
        )
    }
}

/// Unidirectional Data Flow ViewModel for File Browsing, Inspector, Sharing, and Mutations.
@Observable
@MainActor
public final class FilesViewModel {
    private static let naturalLoadSpinnerDelayNanoseconds: UInt64 = 300_000_000
    private static let maxConcurrentThumbnails = 4
    private static let maxInlineImagePreviewBytes: Int64 = 20 * 1024 * 1024

    public private(set) var state: FilesUiState

    public var events: AsyncStream<FilesEvent> {
        eventBroadcaster.stream()
    }

    private let browseDirectoryUseCase: BrowseDirectoryUseCase
    private let searchFilesUseCase: SearchFilesUseCase
    private let createShareUseCase: CreateShareUseCase
    private let getSharesUseCase: GetSharesUseCase
    private let observeSharesUseCase: ObserveSharesUseCase
    private let getShareQrSvgUseCase: GetShareQrSvgUseCase
    private let fileRepository: any FileRepository
    private let platformActions: any PlatformActions
    private let getCachedRootDirectoryUseCase: GetCachedRootDirectoryUseCase?
    private let getCachedDirectoryUseCase: GetCachedDirectoryUseCase?
    private let observeRootFoldersUseCase: ObserveRootFoldersUseCase?
    private let getRootFoldersUseCase: GetRootFoldersUseCase?
    private let renameFileUseCase: RenameFileUseCase?
    private let previewDeleteFilesUseCase: PreviewDeleteFilesUseCase?
    private let deleteFilesUseCase: DeleteFilesUseCase?
    private let copyFilesUseCase: CopyFilesUseCase?
    private let moveFilesUseCase: MoveFilesUseCase?
    private let createFolderUseCase: CreateFolderUseCase?
    private let uploadFilesToFolderUseCase: UploadFilesToFolderUseCase?
    private let readTextFileUseCase: ReadTextFileUseCase?
    private let saveTextFileUseCase: SaveTextFileUseCase?
    private let createCollectionShareUseCase: CreateCollectionShareUseCase?
    private let createFileRequestUseCase: CreateFileRequestUseCase?

    private let eventBroadcaster = EventBroadcaster<FilesEvent>()
    private let observationTasks = ObservationTaskBag()

    private var thumbnailCache: [String: Data] = [:]
    private var browseTask: Task<Void, Never>?
    private var searchTask: Task<Void, Never>?
    private var selectedSharesTask: Task<Void, Never>?
    private var refreshSpinnerDelayTask: Task<Void, Never>?
    private var thumbnailPrefetchTask: Task<Void, Never>?
    private var destinationPickerBrowseTask: Task<Void, Never>?
    private var deletePreviewTask: Task<Void, Never>?
    private var searchGeneration: Int64 = 0

    public init(
        browseDirectoryUseCase: BrowseDirectoryUseCase,
        searchFilesUseCase: SearchFilesUseCase,
        createShareUseCase: CreateShareUseCase,
        getSharesUseCase: GetSharesUseCase,
        observeSharesUseCase: ObserveSharesUseCase,
        getShareQrSvgUseCase: GetShareQrSvgUseCase,
        fileRepository: any FileRepository,
        platformActions: any PlatformActions,
        getCachedRootDirectoryUseCase: GetCachedRootDirectoryUseCase? = nil,
        getCachedDirectoryUseCase: GetCachedDirectoryUseCase? = nil,
        observeRootFoldersUseCase: ObserveRootFoldersUseCase? = nil,
        getRootFoldersUseCase: GetRootFoldersUseCase? = nil,
        renameFileUseCase: RenameFileUseCase? = nil,
        previewDeleteFilesUseCase: PreviewDeleteFilesUseCase? = nil,
        deleteFilesUseCase: DeleteFilesUseCase? = nil,
        copyFilesUseCase: CopyFilesUseCase? = nil,
        moveFilesUseCase: MoveFilesUseCase? = nil,
        createFolderUseCase: CreateFolderUseCase? = nil,
        uploadFilesToFolderUseCase: UploadFilesToFolderUseCase? = nil,
        readTextFileUseCase: ReadTextFileUseCase? = nil,
        saveTextFileUseCase: SaveTextFileUseCase? = nil,
        createCollectionShareUseCase: CreateCollectionShareUseCase? = nil,
        createFileRequestUseCase: CreateFileRequestUseCase? = nil,
        initialPath: String = ""
    ) {
        self.browseDirectoryUseCase = browseDirectoryUseCase
        self.searchFilesUseCase = searchFilesUseCase
        self.createShareUseCase = createShareUseCase
        self.getSharesUseCase = getSharesUseCase
        self.observeSharesUseCase = observeSharesUseCase
        self.getShareQrSvgUseCase = getShareQrSvgUseCase
        self.fileRepository = fileRepository
        self.platformActions = platformActions
        self.getCachedRootDirectoryUseCase = getCachedRootDirectoryUseCase
        self.getCachedDirectoryUseCase = getCachedDirectoryUseCase
        self.observeRootFoldersUseCase = observeRootFoldersUseCase
        self.getRootFoldersUseCase = getRootFoldersUseCase
        self.renameFileUseCase = renameFileUseCase
        self.previewDeleteFilesUseCase = previewDeleteFilesUseCase
        self.deleteFilesUseCase = deleteFilesUseCase
        self.copyFilesUseCase = copyFilesUseCase
        self.moveFilesUseCase = moveFilesUseCase
        self.createFolderUseCase = createFolderUseCase
        self.uploadFilesToFolderUseCase = uploadFilesToFolderUseCase
        self.readTextFileUseCase = readTextFileUseCase
        self.saveTextFileUseCase = saveTextFileUseCase
        self.createCollectionShareUseCase = createCollectionShareUseCase
        self.createFileRequestUseCase = createFileRequestUseCase
        self.state = FilesUiState(currentPath: initialPath)

        startObserving(initialPath: initialPath)
    }

    deinit {
        observationTasks.cancelAll()
        eventBroadcaster.finish()
    }

    public func stopObserving() {
        observationTasks.cancelAll()
        browseTask?.cancel()
        searchTask?.cancel()
        selectedSharesTask?.cancel()
        refreshSpinnerDelayTask?.cancel()
        thumbnailPrefetchTask?.cancel()
        destinationPickerBrowseTask?.cancel()
        deletePreviewTask?.cancel()
    }

    private func startObserving(initialPath: String) {
        if let observeRootFoldersUseCase {
            let rootsTask = Task { [weak self] in
                for await roots in observeRootFoldersUseCase() {
                    guard let self, !Task.isCancelled else { break }
                    self.state.rootFolders = roots
                }
            }
            observationTasks.store(rootsTask)
        }

        if let getRootFoldersUseCase {
            let fetchRootsTask = Task {
                _ = await getRootFoldersUseCase()
            }
            observationTasks.store(fetchRootsTask)
        }

        let sharesObservationTask = Task { [weak self] in
            guard let self else { return }
            var skippedFirst = false
            for await allShares in self.observeSharesUseCase() {
                guard !Task.isCancelled else { break }
                if !skippedFirst {
                    skippedFirst = true
                    continue
                }
                self.applyObservedShares(allShares)
            }
        }
        observationTasks.store(sharesObservationTask)

        let cachedInitial = getCachedDirectoryUseCase?(path: initialPath)
            ?? (initialPath.isEmpty ? getCachedRootDirectoryUseCase?() : nil)

        if let cachedInitial {
            state.currentPath = cachedInitial.currentPath
            state.parentPath = cachedInitial.parentPath
            state.breadcrumbs = cachedInitial.breadcrumbs
            state.entries = cachedInitial.entries
            state.isCurrentDirectoryWritable = cachedInitial.isWritable
            state.isLoading = false
            state.isLoadingIndicatorVisible = false
            state.error = nil
            prefetchThumbnails(cachedInitial.entries)
            loadDirectory(path: initialPath, backgroundRefresh: true)
        } else {
            loadDirectory(path: initialPath)
        }

        let initialSharesTask = Task { [weak self] in
            guard let self else { return }
            _ = await self.getSharesUseCase(path: nil, activeOnly: false)
        }
        observationTasks.store(initialSharesTask)
    }

    private func applyObservedShares(_ allShares: [ShareLink]) {
        var activeCountsByPath: [String: Int] = [:]
        for share in allShares where share.isActive {
            activeCountsByPath[share.relativePath, default: 0] += 1
        }
        state.entries = state.entries.map { entry in
            entry.withActiveShareCount(activeCountsByPath[entry.path] ?? 0)
        }
        if let selected = state.selectedItem {
            let updatedSelected = selected.withActiveShareCount(activeCountsByPath[selected.path] ?? 0)
            state.selectedItem = updatedSelected
            state.selectedItemShares = allShares.filter { $0.relativePath == updatedSelected.path && $0.isActive }
        }
    }

    public func loadDirectory(
        path: String? = nil,
        immediateRefreshSpinner: Bool = false,
        backgroundRefresh: Bool = false
    ) {
        let targetPath = path ?? state.currentPath
        browseTask?.cancel()
        searchTask?.cancel()
        searchGeneration += 1

        let slashSet = CharacterSet(charactersIn: "/")
        let normalizedTarget = targetPath.trimmingCharacters(in: .whitespacesAndNewlines).trimmingCharacters(in: slashSet)
        let normalizedCurrent = state.currentPath.trimmingCharacters(in: .whitespacesAndNewlines).trimmingCharacters(in: slashSet)
        let isChangingDirectory = normalizedTarget != normalizedCurrent

        let cached: DirectoryContent? = if !immediateRefreshSpinner && !backgroundRefresh {
            getCachedDirectoryUseCase?(
                path: targetPath,
                sortBy: state.sortOption,
                sortOrder: state.sortDirection,
                showHidden: state.showHidden
            )
        } else {
            nil
        }

        let effectiveBackgroundRefresh = backgroundRefresh || cached != nil
        if let cached {
            refreshSpinnerDelayTask?.cancel()
            state.currentPath = cached.currentPath
            state.parentPath = cached.parentPath
            state.breadcrumbs = cached.breadcrumbs
            state.entries = cached.entries
            state.isCurrentDirectoryWritable = cached.isWritable
            state.isSearchActive = false
            state.searchQuery = ""
            state.searchCategory = nil
            state.searchAllRoots = false
            state.searchTotalCount = 0
            state.searchTruncated = false
            if isChangingDirectory {
                state.isSelectionMode = false
                state.selectedPaths = []
            }
            state.isLoading = false
            state.isLoadingIndicatorVisible = false
            state.isPullToRefreshVisible = false
            state.error = nil
            prefetchThumbnails(cached.entries)
        }

        if !effectiveBackgroundRefresh {
            state.currentPath = targetPath
            state.parentPath = nil
            state.isSearchActive = false
            state.searchQuery = ""
            state.searchCategory = nil
            state.searchAllRoots = false
            state.searchTotalCount = 0
            state.searchTruncated = false
            if isChangingDirectory {
                state.isSelectionMode = false
                state.selectedPaths = []
            }
            state.isLoading = true
            state.isLoadingIndicatorVisible = false
            state.isPullToRefreshVisible = immediateRefreshSpinner
            state.error = nil
            scheduleRefreshSpinner(immediate: immediateRefreshSpinner)
        }

        let sortOption = state.sortOption
        let sortDirection = state.sortDirection
        let showHidden = state.showHidden

        let task = Task { [weak self] in
            guard let self else { return }
            let result = await self.browseDirectoryUseCase(
                path: targetPath,
                sortBy: sortOption,
                sortOrder: sortDirection,
                showHidden: showHidden
            )
            guard !Task.isCancelled else { return }
            self.refreshSpinnerDelayTask?.cancel()

            switch result {
            case .success(let content):
                let availablePaths = Set(content.entries.map(\.path))
                self.state.currentPath = content.currentPath
                self.state.parentPath = content.parentPath
                self.state.breadcrumbs = content.breadcrumbs
                self.state.entries = content.entries
                self.state.isCurrentDirectoryWritable = content.isWritable
                self.state.selectedPaths = self.state.isSelectionMode
                    ? self.state.selectedPaths.intersection(availablePaths)
                    : []
                self.state.isLoading = false
                self.state.isLoadingIndicatorVisible = false
                self.state.isPullToRefreshVisible = false
                self.state.error = nil
                self.prefetchThumbnails(content.entries)
            case .error(let err):
                self.state.isLoading = false
                self.state.isLoadingIndicatorVisible = false
                self.state.isPullToRefreshVisible = false
                self.state.error = err.toFilesUiError()
            }
        }
        browseTask = task
        observationTasks.store(task)
    }

    @discardableResult
    public func dismissLocalBackOverlay() -> Bool {
        if state.overwriteConfirm != nil {
            dismissOverwriteConfirm()
            return true
        }
        if state.createFolderDialog != nil {
            dismissCreateFolderDialog()
            return true
        }
        if state.filePreviewDialog != nil {
            dismissFilePreview()
            return true
        }
        if state.fileRequestDialog != nil {
            dismissFileRequestDialog()
            return true
        }
        if state.collectionShareDialog != nil {
            dismissCollectionShareDialog()
            return true
        }
        if state.textEditor != nil {
            requestCloseTextEditor()
            return true
        }
        if state.renameDialog != nil {
            dismissRenameDialog()
            return true
        }
        if state.deleteDialog != nil {
            dismissDeleteDialog()
            return true
        }
        if state.destinationPicker != nil {
            dismissDestinationPicker()
            return true
        }
        if state.qrSvgForModal != nil {
            dismissQrModal()
            return true
        }
        if state.isSelectionMode {
            clearSelection()
            return true
        }
        if state.isSearchActive {
            onClearSearch()
            return true
        }
        return false
    }

    @discardableResult
    public func navigateUp() -> Bool {
        if dismissLocalBackOverlay() { return true }
        if let parent = resolveParentPath(
            currentPath: state.currentPath,
            parentPath: state.parentPath,
            breadcrumbs: state.breadcrumbs
        ) {
            loadDirectory(path: parent)
            return true
        }
        return false
    }

    public func refresh(fromPullToRefresh: Bool = false) {
        if state.isSearchActive, !state.searchQuery.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            enqueueSearch(
                query: state.searchQuery,
                refreshIndex: true,
                immediateRefreshSpinner: fromPullToRefresh
            )
        } else {
            loadDirectory(path: state.currentPath, immediateRefreshSpinner: fromPullToRefresh)
        }
    }

    private func refreshAfterMutation() {
        if state.isSearchActive, !state.searchQuery.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            enqueueSearch(query: state.searchQuery, refreshIndex: true)
        } else {
            loadDirectory(path: state.currentPath)
        }
    }

    public func onSearchQueryChanged(_ query: String) {
        state.searchQuery = query
        if query.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            searchTask?.cancel()
            searchGeneration += 1
            if state.isSearchActive {
                loadDirectory(path: state.currentPath)
            }
            return
        }
        enqueueSearch(query: query)
    }

    public func onSearchCategorySelected(_ category: FileCategory?) {
        state.searchCategory = category
        if state.isSearchActive, !state.searchQuery.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            enqueueSearch(query: state.searchQuery)
        }
    }

    public func onToggleSearchScope() {
        state.searchAllRoots.toggle()
        if state.isSearchActive, !state.searchQuery.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            enqueueSearch(query: state.searchQuery)
        }
    }

    public func openParentFolder(for item: FileItem) {
        let normalized = item.path.trimmingCharacters(in: CharacterSet(charactersIn: "/"))
        let parent: String
        if let lastSlash = normalized.lastIndex(of: "/") {
            parent = String(normalized[..<lastSlash])
        } else {
            parent = ""
        }
        state.selectedItem = nil
        state.selectedItemShares = []
        state.lastCreatedShare = nil
        state.isSelectionMode = false
        state.selectedPaths = []
        loadDirectory(path: parent)
    }

    private func enqueueSearch(
        query: String,
        refreshIndex: Bool = false,
        immediateRefreshSpinner: Bool = false
    ) {
        searchTask?.cancel()
        searchGeneration += 1
        let generation = searchGeneration
        let searchPath = state.searchAllRoots ? "" : state.currentPath
        let showHidden = state.showHidden
        let category = state.searchCategory
        let sortOption = state.sortOption
        let sortDirection = state.sortDirection

        state.isSearchActive = true
        state.isLoading = true
        state.isLoadingIndicatorVisible = false
        state.isPullToRefreshVisible = immediateRefreshSpinner
        state.error = nil
        scheduleRefreshSpinner(immediate: immediateRefreshSpinner)

        let task = Task { [weak self] in
            guard let self else { return }
            let result = await self.searchFilesUseCase(
                query: query,
                path: searchPath,
                showHidden: showHidden,
                category: category,
                sortBy: sortOption,
                sortOrder: sortDirection,
                refresh: refreshIndex
            )
            guard !Task.isCancelled, generation == self.searchGeneration else { return }
            self.refreshSpinnerDelayTask?.cancel()
            switch result {
            case .success(let searchResult):
                let availablePaths = Set(searchResult.entries.map(\.path))
                self.state.entries = searchResult.entries
                self.state.searchTotalCount = searchResult.totalCount
                self.state.searchTruncated = searchResult.truncated
                self.state.selectedPaths = self.state.isSelectionMode
                    ? self.state.selectedPaths.intersection(availablePaths)
                    : []
                self.state.isLoading = false
                self.state.isLoadingIndicatorVisible = false
                self.state.isPullToRefreshVisible = false
                self.state.error = nil
                self.prefetchThumbnails(searchResult.entries)
            case .error(let err):
                self.state.isLoading = false
                self.state.isLoadingIndicatorVisible = false
                self.state.isPullToRefreshVisible = false
                self.state.error = err.toFilesUiError()
            }
        }
        searchTask = task
        observationTasks.store(task)
    }

    private func scheduleRefreshSpinner(immediate: Bool) {
        refreshSpinnerDelayTask?.cancel()
        if immediate { return }
        let task = Task { [weak self] in
            try? await Task.sleep(nanoseconds: Self.naturalLoadSpinnerDelayNanoseconds)
            guard let self, !Task.isCancelled else { return }
            if self.state.isLoading {
                self.state.isLoadingIndicatorVisible = true
            }
        }
        refreshSpinnerDelayTask = task
        observationTasks.store(task)
    }

    public func onClearSearch() {
        searchTask?.cancel()
        searchGeneration += 1
        state.searchQuery = ""
        state.isSearchActive = false
        state.searchCategory = nil
        state.searchAllRoots = false
        state.searchTotalCount = 0
        state.searchTruncated = false
        loadDirectory(path: state.currentPath)
    }

    public func onSortSelected(_ option: SortOption) {
        let nextDirection: SortDirection
        if state.sortOption == option {
            nextDirection = state.sortDirection == .asc ? .desc : .asc
        } else {
            nextDirection = .asc
        }
        state.sortOption = option
        state.sortDirection = nextDirection
        if state.isSearchActive, !state.searchQuery.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            enqueueSearch(query: state.searchQuery)
        } else {
            loadDirectory(path: state.currentPath)
        }
    }

    public func onToggleViewMode() {
        state.viewMode = state.viewMode == .list ? .grid : .list
    }

    public func onToggleShowHidden() {
        state.showHidden.toggle()
        if state.isSearchActive, !state.searchQuery.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            enqueueSearch(query: state.searchQuery)
        } else {
            loadDirectory(path: state.currentPath)
        }
    }

    public func enterSelectionMode(initialItem: FileItem? = nil) {
        var nextSelected = state.selectedPaths
        if let initialItem {
            nextSelected.insert(initialItem.path)
        }
        state.isSelectionMode = true
        state.selectedPaths = nextSelected
    }

    public func toggleItemSelection(_ item: FileItem) {
        var nextSelected = state.selectedPaths
        if nextSelected.contains(item.path) {
            nextSelected.remove(item.path)
        } else {
            nextSelected.insert(item.path)
        }
        state.isSelectionMode = true
        state.selectedPaths = nextSelected
    }

    public func selectAll() {
        state.isSelectionMode = true
        state.selectedPaths = Set(state.entries.map(\.path))
    }

    public func clearSelection() {
        state.isSelectionMode = false
        state.selectedPaths = []
    }

    public func onItemClicked(_ item: FileItem, openDirectoryOnClick: Bool = true) {
        if state.isSelectionMode {
            toggleItemSelection(item)
            return
        }
        if item.isDirectory && openDirectoryOnClick {
            loadDirectory(path: item.path)
        } else {
            onInspectItem(item)
        }
    }

    public func onInspectItem(_ item: FileItem) {
        state.selectedItem = item
        state.selectedItemShares = []
        state.createShareForm = CreateShareFormState()
        state.lastCreatedShare = nil
        loadSharesForItem(path: item.path)
    }

    public func onDismissSelection() {
        selectedSharesTask?.cancel()
        state.selectedItem = nil
        state.selectedItemShares = []
        state.lastCreatedShare = nil
    }

    private func loadSharesForItem(path: String) {
        selectedSharesTask?.cancel()
        let task = Task { [weak self] in
            guard let self else { return }
            self.state.isLoadingSelectedShares = true
            let result = await self.getSharesUseCase(path: path, activeOnly: true)
            guard !Task.isCancelled else { return }
            switch result {
            case .success(let shares):
                self.state.selectedItemShares = shares
                self.state.isLoadingSelectedShares = false
            case .error:
                self.state.isLoadingSelectedShares = false
            }
        }
        selectedSharesTask = task
        observationTasks.store(task)
    }

    public func openRenameDialog(for item: FileItem) {
        guard state.canRenameItem(item) else { return }
        state.renameDialog = RenameDialogState(item: item, newName: item.name)
    }

    public func onRenameNameChanged(_ newName: String) {
        guard var current = state.renameDialog else { return }
        current.newName = newName
        current.validationError = false
        current.error = nil
        state.renameDialog = current
    }

    public func dismissRenameDialog() {
        state.renameDialog = nil
    }

    public func confirmRename() {
        guard let renameFileUseCase, var dialog = state.renameDialog, !dialog.isSubmitting else { return }
        let trimmed = dialog.newName.trimmingCharacters(in: .whitespacesAndNewlines)
        guard isValidFileName(trimmed) else {
            dialog.validationError = true
            dialog.error = nil
            state.renameDialog = dialog
            return
        }

        dialog.isSubmitting = true
        dialog.validationError = false
        dialog.error = nil
        state.renameDialog = dialog

        let task = Task { [weak self] in
            guard let self else { return }
            let result = await renameFileUseCase(path: dialog.item.path, newName: trimmed, overwrite: false)
            guard !Task.isCancelled else { return }
            switch result {
            case .success(let renameResult):
                self.onRenameSucceeded(oldPath: dialog.item.path, result: renameResult)
            case .error(let err):
                if case .alreadyExists = err {
                    if var currentDialog = self.state.renameDialog {
                        currentDialog.isSubmitting = false
                        currentDialog.error = nil
                        self.state.renameDialog = currentDialog
                    }
                    self.state.overwriteConfirm = OverwriteConfirmState(
                        action: .rename(path: dialog.item.path, newName: trimmed)
                    )
                } else if var currentDialog = self.state.renameDialog {
                    currentDialog.isSubmitting = false
                    currentDialog.error = err.toFilesUiError()
                    self.state.renameDialog = currentDialog
                }
            }
        }
        observationTasks.store(task)
    }

    private func onRenameSucceeded(oldPath: String, result: FileRenameResult) {
        let wasInspected = state.selectedItem?.path == oldPath
        if wasInspected {
            state.selectedItem = result.entry
        }
        if state.selectedPaths.contains(oldPath) {
            state.selectedPaths.remove(oldPath)
            state.selectedPaths.insert(result.entry.path)
        }
        state.renameDialog = nil
        state.overwriteConfirm = nil

        if wasInspected {
            loadSharesForItem(path: result.entry.path)
        }
        refreshAfterMutation()
        eventBroadcaster.emit(
            .showMessage(
                type: .fileRenamed,
                count: 1,
                secondaryCount: Int(result.updatedShareCount)
            )
        )
    }

    private func isValidFileName(_ name: String) -> Bool {
        !name.isEmpty &&
            name != "." &&
            name != ".." &&
            !name.contains("/") &&
            !name.contains("\\") &&
            !name.contains("\u{0000}")
    }

    public func openDeleteDialog(for items: [FileItem]) {
        let targets = items.filter { state.canDeleteItem($0) }
        guard !targets.isEmpty else { return }

        deletePreviewTask?.cancel()
        state.deleteDialog = DeleteDialogState(items: targets, isLoadingPreview: true)

        guard let previewDeleteFilesUseCase else {
            state.deleteDialog?.isLoadingPreview = false
            return
        }

        let paths = targets.map(\.path)
        let task = Task { [weak self] in
            guard let self else { return }
            let result = await previewDeleteFilesUseCase(paths: paths)
            guard !Task.isCancelled else { return }
            switch result {
            case .success(let preview):
                self.state.deleteDialog?.isLoadingPreview = false
                self.state.deleteDialog?.affectedShareCount = preview.affectedShareCount
                self.state.deleteDialog?.error = nil
            case .error(let err):
                self.state.deleteDialog?.isLoadingPreview = false
                self.state.deleteDialog?.error = err.toFilesUiError()
            }
        }
        deletePreviewTask = task
        observationTasks.store(task)
    }

    public func dismissDeleteDialog() {
        deletePreviewTask?.cancel()
        state.deleteDialog = nil
    }

    public func confirmDelete() {
        guard let deleteFilesUseCase, let dialog = state.deleteDialog, !dialog.isDeleting else { return }
        state.deleteDialog?.isDeleting = true
        state.deleteDialog?.error = nil

        let deletedPaths = dialog.items.map(\.path)
        let task = Task { [weak self] in
            guard let self else { return }
            let result = await deleteFilesUseCase(paths: deletedPaths)
            guard !Task.isCancelled else { return }
            switch result {
            case .success(let deleteResult):
                let inspectedPath = self.state.selectedItem?.path
                let inspectedDeleted = inspectedPath != nil && deletedPaths.contains { deleted in
                    inspectedPath == deleted || inspectedPath?.hasPrefix("\(deleted)/") == true
                }
                self.state.deleteDialog = nil
                self.state.isSelectionMode = false
                self.state.selectedPaths = []
                if inspectedDeleted {
                    self.state.selectedItem = nil
                    self.state.selectedItemShares = []
                    self.state.lastCreatedShare = nil
                }
                self.refreshAfterMutation()
                let deletedCount = deleteResult.deletedCount > 0 ? Int(deleteResult.deletedCount) : deletedPaths.count
                self.eventBroadcaster.emit(
                    .showMessage(
                        type: .filesDeleted,
                        count: deletedCount,
                        secondaryCount: Int(deleteResult.revokedShareCount)
                    )
                )
            case .error(let err):
                self.state.deleteDialog?.isDeleting = false
                self.state.deleteDialog?.error = err.toFilesUiError()
            }
        }
        observationTasks.store(task)
    }

    public func openCopyPicker(for items: [FileItem]) {
        guard state.hasWritableRoot, !items.isEmpty else { return }
        openDestinationPicker(mode: .copy, paths: items.map(\.path))
    }

    public func openMovePicker(for items: [FileItem]) {
        let movable = items.filter { state.canMoveItem($0) }
        guard !movable.isEmpty else { return }
        openDestinationPicker(mode: .move, paths: movable.map(\.path))
    }

    private func openDestinationPicker(mode: TransferMode, paths: [String]) {
        let initialPath = (state.isSearchActive || !state.isCurrentDirectoryWritable) ? "" : state.currentPath
        state.destinationPicker = DestinationPickerState(
            mode: mode,
            sourcePaths: paths,
            currentPath: initialPath,
            isLoading: true
        )
        navigateDestinationPicker(path: initialPath)
    }

    public func navigateDestinationPicker(path: String) {
        let normalized = path.trimmingCharacters(in: .whitespacesAndNewlines)
            .trimmingCharacters(in: CharacterSet(charactersIn: "/"))
        destinationPickerBrowseTask?.cancel()
        state.destinationPicker?.isLoading = true
        state.destinationPicker?.error = nil

        let showHidden = state.showHidden
        let task = Task { [weak self] in
            guard let self else { return }
            let result = await self.browseDirectoryUseCase(
                path: normalized,
                sortBy: .name,
                sortOrder: .asc,
                showHidden: showHidden
            )
            guard !Task.isCancelled else { return }
            switch result {
            case .success(let content):
                self.state.destinationPicker?.currentPath = content.currentPath
                self.state.destinationPicker?.parentPath = content.parentPath
                self.state.destinationPicker?.breadcrumbs = content.breadcrumbs
                self.state.destinationPicker?.directories = content.entries.filter { $0.isDirectory && $0.isWritable }
                self.state.destinationPicker?.isCurrentDirWritable = content.isWritable
                self.state.destinationPicker?.isLoading = false
                self.state.destinationPicker?.error = nil
            case .error(let err):
                self.state.destinationPicker?.isLoading = false
                self.state.destinationPicker?.error = err.toFilesUiError()
            }
        }
        destinationPickerBrowseTask = task
        observationTasks.store(task)
    }

    public func navigateDestinationPickerUp() {
        guard let picker = state.destinationPicker else { return }
        guard let parent = resolveParentPath(
            currentPath: picker.currentPath,
            parentPath: picker.parentPath,
            breadcrumbs: picker.breadcrumbs
        ) else { return }
        navigateDestinationPicker(path: parent)
    }

    public func dismissDestinationPicker() {
        destinationPickerBrowseTask?.cancel()
        state.destinationPicker = nil
    }

    public func confirmDestinationPicker() {
        guard let picker = state.destinationPicker, !picker.isSubmitting, picker.isCurrentDirWritable else { return }
        state.destinationPicker?.isSubmitting = true
        state.destinationPicker?.error = nil

        switch picker.mode {
        case .copy:
            executeCopy(paths: picker.sourcePaths, destinationDir: picker.currentPath, overwrite: false)
        case .move:
            executeMove(paths: picker.sourcePaths, destinationDir: picker.currentPath, overwrite: false)
        }
    }

    private func executeCopy(paths: [String], destinationDir: String, overwrite: Bool) {
        guard let copyFilesUseCase else { return }
        let task = Task { [weak self] in
            guard let self else { return }
            let result = await copyFilesUseCase(paths: paths, destinationDir: destinationDir, overwrite: overwrite)
            guard !Task.isCancelled else { return }
            switch result {
            case .success(let copied):
                self.state.destinationPicker = nil
                self.state.overwriteConfirm = nil
                self.state.isSelectionMode = false
                self.state.selectedPaths = []
                self.refreshAfterMutation()
                let count = !copied.isEmpty ? copied.count : paths.count
                self.eventBroadcaster.emit(.showMessage(type: .filesCopied, count: count, secondaryCount: 0))
            case .error(let err):
                self.handleTransferError(
                    err,
                    overwrite: overwrite,
                    conflictAction: .copy(paths: paths, destinationDir: destinationDir)
                )
            }
        }
        observationTasks.store(task)
    }

    private func executeMove(paths: [String], destinationDir: String, overwrite: Bool) {
        guard let moveFilesUseCase else { return }
        let task = Task { [weak self] in
            guard let self else { return }
            let result = await moveFilesUseCase(paths: paths, destinationDir: destinationDir, overwrite: overwrite)
            guard !Task.isCancelled else { return }
            switch result {
            case .success(let moveResult):
                let inspectedPath = self.state.selectedItem?.path
                let inspectedMoved = inspectedPath != nil && paths.contains { moved in
                    inspectedPath == moved || inspectedPath?.hasPrefix("\(moved)/") == true
                }
                self.state.destinationPicker = nil
                self.state.overwriteConfirm = nil
                self.state.isSelectionMode = false
                self.state.selectedPaths = []
                if inspectedMoved {
                    self.state.selectedItem = nil
                    self.state.selectedItemShares = []
                    self.state.lastCreatedShare = nil
                }
                self.refreshAfterMutation()
                let count = !moveResult.entries.isEmpty ? moveResult.entries.count : paths.count
                self.eventBroadcaster.emit(
                    .showMessage(
                        type: .filesMoved,
                        count: count,
                        secondaryCount: Int(moveResult.updatedShareCount)
                    )
                )
            case .error(let err):
                self.handleTransferError(
                    err,
                    overwrite: overwrite,
                    conflictAction: .move(paths: paths, destinationDir: destinationDir)
                )
            }
        }
        observationTasks.store(task)
    }

    private func handleTransferError(
        _ err: AppError,
        overwrite: Bool,
        conflictAction: PendingOverwriteAction
    ) {
        if !overwrite, case .alreadyExists = err {
            state.destinationPicker?.isSubmitting = false
            state.destinationPicker?.error = nil
            state.overwriteConfirm = OverwriteConfirmState(action: conflictAction)
        } else if overwrite {
            state.overwriteConfirm?.isSubmitting = false
            state.overwriteConfirm?.error = err.toFilesUiError()
        } else {
            state.destinationPicker?.isSubmitting = false
            state.destinationPicker?.error = err.toFilesUiError()
        }
    }

    public func dismissOverwriteConfirm() {
        state.overwriteConfirm = nil
    }

    public func confirmOverwrite() {
        guard let confirm = state.overwriteConfirm, !confirm.isSubmitting else { return }
        state.overwriteConfirm?.isSubmitting = true
        state.overwriteConfirm?.error = nil

        switch confirm.action {
        case .rename(let path, let newName):
            guard let renameFileUseCase else { return }
            let task = Task { [weak self] in
                guard let self else { return }
                let result = await renameFileUseCase(path: path, newName: newName, overwrite: true)
                guard !Task.isCancelled else { return }
                switch result {
                case .success(let renameResult):
                    self.onRenameSucceeded(oldPath: path, result: renameResult)
                case .error(let err):
                    self.state.overwriteConfirm?.isSubmitting = false
                    self.state.overwriteConfirm?.error = err.toFilesUiError()
                }
            }
            observationTasks.store(task)
        case .copy(let paths, let destinationDir):
            executeCopy(paths: paths, destinationDir: destinationDir, overwrite: true)
        case .move(let paths, let destinationDir):
            executeMove(paths: paths, destinationDir: destinationDir, overwrite: true)
        case .upload(let files, let destinationDir):
            executeUpload(files: files, destinationDir: destinationDir, overwrite: true)
        }
    }

    public func onExpiryPresetChanged(_ preset: ExpiryPreset) {
        state.createShareForm.expiryPreset = preset
        state.createShareForm.error = nil
    }

    public func onQuotaPresetChanged(_ preset: QuotaPreset) {
        state.createShareForm.quotaPreset = preset
        state.createShareForm.customQuotaText = ""
        state.createShareForm.error = nil
    }

    public func onCustomQuotaChanged(_ value: String) {
        state.createShareForm.customQuotaText = value.filter(\.isNumber)
        state.createShareForm.error = nil
    }

    public func onSharePasswordChanged(_ value: String) {
        state.createShareForm.password = value
        state.createShareForm.error = nil
    }

    public func onCustomSlugChanged(_ value: String) {
        state.createShareForm.customSlug = value
        state.createShareForm.error = nil
    }

    public func onAllowFolderBrowseChanged(_ allow: Bool) {
        state.createShareForm.allowFolderBrowse = allow
        state.createShareForm.error = nil
    }

    public func createShare() {
        guard let selected = state.selectedItem else { return }
        let form = state.createShareForm
        guard !form.isSubmitting else { return }

        let resolvedMaxDownloads: Int?
        if !form.customQuotaText.isEmpty {
            guard let parsed = Int(form.customQuotaText), parsed > 0 else {
                state.createShareForm.error = UiError(key: .generic)
                return
            }
            resolvedMaxDownloads = parsed
        } else {
            resolvedMaxDownloads = form.quotaPreset.limit
        }

        state.createShareForm.isSubmitting = true
        state.createShareForm.error = nil

        let trimmedSlug = form.customSlug.trimmingCharacters(in: .whitespacesAndNewlines)
        let params = CreateShareParams(
            relativePath: selected.path,
            customSlug: trimmedSlug.isEmpty ? nil : form.customSlug,
            password: form.password.isEmpty ? nil : form.password,
            expiresInSeconds: form.expiryPreset.seconds,
            maxDownloads: resolvedMaxDownloads,
            allowFolderBrowse: form.allowFolderBrowse
        )

        let task = Task { [weak self] in
            guard let self else { return }
            let result = await self.createShareUseCase(params)
            guard !Task.isCancelled else { return }
            switch result {
            case .success(let created):
                self.state.lastCreatedShare = created
                self.state.createShareForm = CreateShareFormState()
                self.eventBroadcaster.emit(.showMessage(type: .shareCreated))
            case .error(let err):
                self.state.createShareForm.isSubmitting = false
                self.state.createShareForm.error = err.toFilesUiError()
            }
        }
        observationTasks.store(task)
    }

    public func createQuickShareAndTriggerNativeShare(for item: FileItem) {
        let task = Task { [weak self] in
            guard let self else { return }
            let result = await self.createShareUseCase(
                CreateShareParams(
                    relativePath: item.path,
                    expiresInSeconds: ExpiryPreset.sevenDays.seconds
                )
            )
            guard !Task.isCancelled else { return }
            switch result {
            case .success(let created):
                self.state.lastCreatedShare = created
                let outcome = await self.platformActions.shareLink(url: created.publicUrl, title: created.targetName)
                if let msgType = outcome.toFilesMessageTypeOrNull() {
                    self.eventBroadcaster.emit(.showMessage(type: msgType))
                }
            case .error(let err):
                self.state.error = err.toFilesUiError()
            }
        }
        observationTasks.store(task)
    }

    public func copyLink(_ url: String) {
        platformActions.copyToClipboard(url)
        eventBroadcaster.emit(.showMessage(type: .linkCopied))
    }

    public func shareLink(_ share: ShareLink) {
        let task = Task { [weak self] in
            guard let self else { return }
            let outcome = await self.platformActions.shareLink(url: share.publicUrl, title: share.targetName)
            if let msgType = outcome.toFilesMessageTypeOrNull() {
                self.eventBroadcaster.emit(.showMessage(type: msgType))
            }
        }
        observationTasks.store(task)
    }

    public func openQrModal(for share: ShareLink) {
        let task = Task { [weak self] in
            guard let self else { return }
            let result = await self.getShareQrSvgUseCase(id: share.id)
            guard !Task.isCancelled else { return }
            if case .success(let svg) = result {
                self.state.qrSvgForModal = svg
                self.state.qrShareTitle = share.targetName
            }
        }
        observationTasks.store(task)
    }

    public func dismissQrModal() {
        state.qrSvgForModal = nil
        state.qrShareTitle = nil
    }

    public func downloadDirect(_ item: FileItem) {
        let task = Task { [weak self] in
            guard let self else { return }
            let result = await self.fileRepository.getDirectDownloadUrl(path: item.path, inline: false)
            guard !Task.isCancelled else { return }
            switch result {
            case .success(let url):
                self.eventBroadcaster.emit(.openUrl(url))
            case .error(let err):
                self.state.error = err.toFilesUiError()
            }
        }
        observationTasks.store(task)
    }

    private func prefetchThumbnails(_ entries: [FileItem]) {
        thumbnailPrefetchTask?.cancel()
        let withThumbnails = entries.filter(\.hasThumbnail)
        guard !withThumbnails.isEmpty else { return }

        var cachedEntries: [String: Data] = [:]
        var missingEntries: [FileItem] = []
        for item in withThumbnails {
            if let cached = thumbnailCache[item.path] {
                cachedEntries[item.path] = cached
            } else {
                missingEntries.append(item)
            }
        }
        if !cachedEntries.isEmpty {
            state.thumbnails.merge(cachedEntries) { _, new in new }
        }
        guard !missingEntries.isEmpty else { return }

        let repo = fileRepository
        let task = Task { [weak self] in
            await withTaskGroup(of: (String, Data?).self) { group in
                var iterator = missingEntries.makeIterator()
                for _ in 0..<Self.maxConcurrentThumbnails {
                    guard let item = iterator.next() else { break }
                    group.addTask {
                        let res = await repo.getThumbnail(path: item.path)
                        if case .success(let data) = res {
                            return (item.path, data)
                        }
                        return (item.path, nil)
                    }
                }

                for await (path, data) in group {
                    if Task.isCancelled { break }
                    if let data, let self {
                        self.thumbnailCache[path] = data
                        self.state.thumbnails[path] = data
                    }
                    if let next = iterator.next() {
                        group.addTask {
                            let res = await repo.getThumbnail(path: next.path)
                            if case .success(let data) = res {
                                return (next.path, data)
                            }
                            return (next.path, nil)
                        }
                    }
                }
            }
        }
        thumbnailPrefetchTask = task
        observationTasks.store(task)
    }

    public func openCreateFolderDialog() {
        state.createFolderDialog = CreateFolderDialogState()
    }

    public func onCreateFolderNameChanged(_ name: String) {
        guard var current = state.createFolderDialog else { return }
        current.name = name
        current.validationError = false
        current.error = nil
        state.createFolderDialog = current
    }

    public func dismissCreateFolderDialog() {
        state.createFolderDialog = nil
    }

    public func confirmCreateFolder() {
        guard let createFolderUseCase, var dialog = state.createFolderDialog, !dialog.isSubmitting else { return }
        let trimmed = dialog.name.trimmingCharacters(in: .whitespacesAndNewlines)
        guard isValidFileName(trimmed) else {
            dialog.validationError = true
            dialog.error = nil
            state.createFolderDialog = dialog
            return
        }

        let parentPath = state.currentPath
        dialog.isSubmitting = true
        dialog.validationError = false
        dialog.error = nil
        state.createFolderDialog = dialog

        let task = Task { [weak self] in
            guard let self else { return }
            let result = await createFolderUseCase(parentPath: parentPath, name: trimmed)
            guard !Task.isCancelled else { return }
            switch result {
            case .success:
                self.state.createFolderDialog = nil
                self.refreshAfterMutation()
                self.eventBroadcaster.emit(.showMessage(type: .folderCreated))
            case .error(let err):
                self.state.createFolderDialog?.isSubmitting = false
                self.state.createFolderDialog?.error = err.toFilesUiError()
            }
        }
        observationTasks.store(task)
    }

    public func onDragOverChanged(_ isDragging: Bool) {
        if state.isDragOver != isDragging {
            state.isDragOver = isDragging
        }
    }

    public func uploadFiles(_ files: [PickedFile]) {
        guard !files.isEmpty, state.isCurrentDirectoryWritable, !state.isSearchActive else { return }
        executeUpload(files: files, destinationDir: state.currentPath, overwrite: false)
    }

    private func executeUpload(files: [PickedFile], destinationDir: String, overwrite: Bool) {
        guard let uploadFilesToFolderUseCase, let firstFile = files.first else { return }
        let payloads = files.map { picked in
            UploadFilePayload(name: picked.name, mimeType: picked.mimeType, bytes: picked.bytes)
        }

        state.uploadProgress = UploadProgressState(
            completedFiles: 0,
            totalFiles: files.count,
            currentFileName: firstFile.name,
            fraction: 0.0
        )
        state.error = nil

        let task = Task { [weak self] in
            guard let self else { return }
            let result = await uploadFilesToFolderUseCase(
                destinationDir: destinationDir,
                files: payloads,
                overwrite: overwrite,
                onProgress: { [weak self] progress in
                    Task { @MainActor [weak self] in
                        self?.state.uploadProgress = UploadProgressState(
                            completedFiles: progress.completedFiles,
                            totalFiles: progress.totalFiles,
                            currentFileName: progress.currentFileName,
                            fraction: progress.fraction
                        )
                    }
                }
            )
            guard !Task.isCancelled else { return }
            switch result {
            case .success(let entries):
                self.state.uploadProgress = nil
                self.state.overwriteConfirm = nil
                self.refreshAfterMutation()
                self.eventBroadcaster.emit(.showMessage(type: .filesUploaded, count: entries.count))
            case .error(let err):
                if !overwrite, case .alreadyExists = err {
                    self.state.uploadProgress = nil
                    self.state.overwriteConfirm = OverwriteConfirmState(
                        action: .upload(files: files, destinationDir: destinationDir)
                    )
                } else if overwrite {
                    self.state.uploadProgress = nil
                    self.state.overwriteConfirm?.isSubmitting = false
                    self.state.overwriteConfirm?.error = err.toFilesUiError()
                } else {
                    self.state.uploadProgress = nil
                    self.state.error = err.toFilesUiError()
                }
            }
        }
        observationTasks.store(task)
    }

    public func openTextEditor(for item: FileItem) {
        guard let readTextFileUseCase else { return }
        let isMarkdown = isMarkdownFile(item)
        let initialViewMode: TextEditorViewMode = isMarkdown ? .preview : .edit
        state.textEditor = TextEditorState(
            item: item,
            isWritable: item.isWritable,
            isMarkdown: isMarkdown,
            viewMode: initialViewMode,
            isLoading: true
        )

        let task = Task { [weak self] in
            guard let self else { return }
            let result = await readTextFileUseCase(path: item.path)
            guard !Task.isCancelled else { return }
            switch result {
            case .success(let doc):
                let currentMode = (self.state.textEditor?.item.path == item.path)
                    ? (self.state.textEditor?.viewMode ?? initialViewMode)
                    : initialViewMode
                self.state.textEditor = TextEditorState(
                    item: item,
                    content: doc.content,
                    savedContent: doc.content,
                    modifiedAt: doc.modifiedAt,
                    isWritable: doc.isWritable,
                    isMarkdown: isMarkdown,
                    viewMode: currentMode,
                    isLoading: false
                )
            case .error(let err):
                self.state.textEditor?.isLoading = false
                self.state.textEditor?.error = err.toFilesUiError()
            }
        }
        observationTasks.store(task)
    }

    public func setTextEditorViewMode(_ mode: TextEditorViewMode) {
        guard let editor = state.textEditor, editor.isMarkdown else { return }
        state.textEditor?.viewMode = mode
    }

    public func onTextEditorContentChanged(_ newContent: String) {
        guard let editor = state.textEditor, editor.isWritable, !editor.isLoading else { return }
        state.textEditor?.content = newContent
        state.textEditor?.error = nil
    }

    public func requestCloseTextEditor() {
        guard let editor = state.textEditor, !editor.isSaving else { return }
        if editor.isDirty && !editor.showDiscardConfirm {
            state.textEditor?.showDiscardConfirm = true
        } else {
            state.textEditor = nil
        }
    }

    public func dismissDiscardTextEditorConfirm() {
        state.textEditor?.showDiscardConfirm = false
    }

    public func forceCloseTextEditor() {
        state.textEditor = nil
    }

    public func reloadTextEditor() {
        guard let editor = state.textEditor else { return }
        openTextEditor(for: editor.item)
    }

    public func saveTextEditor(forceOverwrite: Bool = false) {
        guard let saveTextFileUseCase,
              let editor = state.textEditor,
              editor.isWritable,
              !editor.isLoading,
              !editor.isSaving else { return }

        let expectedModifiedAt = forceOverwrite ? nil : editor.modifiedAt
        state.textEditor?.isSaving = true
        state.textEditor?.error = nil

        let task = Task { [weak self] in
            guard let self else { return }
            let result = await saveTextFileUseCase(
                path: editor.item.path,
                content: editor.content,
                expectedModifiedAt: expectedModifiedAt
            )
            guard !Task.isCancelled else { return }
            switch result {
            case .success(let updated):
                self.state.textEditor?.item = updated
                self.state.textEditor?.savedContent = editor.content
                self.state.textEditor?.modifiedAt = updated.modifiedAt
                self.state.textEditor?.isSaving = false
                self.state.textEditor?.hasConflict = false
                self.state.textEditor?.showDiscardConfirm = false
                self.state.textEditor?.error = nil
                self.refreshAfterMutation()
                self.eventBroadcaster.emit(.showMessage(type: .fileSaved))
            case .error(let err):
                let isConflict: Bool
                if case .conflict = err {
                    isConflict = true
                } else {
                    isConflict = false
                }
                self.state.textEditor?.isSaving = false
                self.state.textEditor?.hasConflict = isConflict
                self.state.textEditor?.error = err.toFilesUiError()
            }
        }
        observationTasks.store(task)
    }

    public func openCollectionShareDialog() {
        let paths = Array(state.selectedPaths)
        guard !paths.isEmpty else { return }
        state.collectionShareDialog = CollectionShareDialogState(paths: paths)
    }

    public func dismissCollectionShareDialog() {
        state.collectionShareDialog = nil
    }

    public func onCollectionTitleChanged(_ title: String) {
        state.collectionShareDialog?.title = title
        state.collectionShareDialog?.error = nil
    }

    public func onCollectionExpiryChanged(_ expiry: ExpiryPreset) {
        state.collectionShareDialog?.expiryPreset = expiry
        state.collectionShareDialog?.error = nil
    }

    public func onCollectionPasswordChanged(_ password: String) {
        state.collectionShareDialog?.password = password
        state.collectionShareDialog?.error = nil
    }

    public func onCollectionSlugChanged(_ slug: String) {
        state.collectionShareDialog?.customSlug = slug
        state.collectionShareDialog?.error = nil
    }

    public func confirmCollectionShare() {
        guard let createCollectionShareUseCase,
              let dialog = state.collectionShareDialog,
              !dialog.isSubmitting else { return }

        state.collectionShareDialog?.isSubmitting = true
        state.collectionShareDialog?.error = nil

        let trimmedTitle = dialog.title.trimmingCharacters(in: .whitespacesAndNewlines)
        let trimmedSlug = dialog.customSlug.trimmingCharacters(in: .whitespacesAndNewlines)
        let params = CreateCollectionShareParams(
            paths: dialog.paths,
            title: trimmedTitle.isEmpty ? nil : dialog.title,
            customSlug: trimmedSlug.isEmpty ? nil : dialog.customSlug,
            password: dialog.password.isEmpty ? nil : dialog.password,
            expiresInSeconds: dialog.expiryPreset.seconds
        )

        let task = Task { [weak self] in
            guard let self else { return }
            let result = await createCollectionShareUseCase(params)
            guard !Task.isCancelled else { return }
            switch result {
            case .success(let created):
                self.state.collectionShareDialog = nil
                self.state.isSelectionMode = false
                self.state.selectedPaths = []
                self.state.lastCreatedShare = created
                self.state.createdCollectionUrl = created.publicUrl
                self.eventBroadcaster.emit(.showMessage(type: .collectionCreated))
            case .error(let err):
                self.state.collectionShareDialog?.isSubmitting = false
                self.state.collectionShareDialog?.error = err.toFilesUiError()
            }
        }
        observationTasks.store(task)
    }

    public func dismissCreatedCollectionUrl() {
        state.createdCollectionUrl = nil
    }

    public func openFilePreview(for item: FileItem) {
        let cached = thumbnailCache[item.path]
        let mimeIsImage = item.mimeType?.lowercased().hasPrefix("image/") == true
        let ext: String
        if let dotIndex = item.name.lastIndex(of: ".") {
            ext = String(item.name[item.name.index(after: dotIndex)...]).lowercased()
        } else {
            ext = ""
        }
        let isImage = mimeIsImage || ["jpg", "jpeg", "png", "gif", "webp", "avif", "bmp"].contains(ext)
        let shouldFetchFull = item.sizeBytes.map { $0 <= Self.maxInlineImagePreviewBytes } ?? true

        state.filePreviewDialog = FilePreviewDialogState(
            item: item,
            imageBytes: nil,
            thumbnailBytes: cached,
            isLoading: isImage && (shouldFetchFull || cached == nil)
        )

        if isImage {
            let task = Task { [weak self] in
                guard let self else { return }
                if shouldFetchFull {
                    let result = await self.fileRepository.getFileBytes(path: item.path)
                    guard !Task.isCancelled else { return }
                    switch result {
                    case .success(let fullBytes):
                        self.updatePreviewState(path: item.path) { current in
                            var updated = current
                            updated.imageBytes = fullBytes
                            updated.isLoading = false
                            updated.error = nil
                            return updated
                        }
                    case .error(let err):
                        if let cached {
                            self.updatePreviewState(path: item.path) { current in
                                var updated = current
                                updated.thumbnailBytes = cached
                                updated.isLoading = false
                                return updated
                            }
                        } else {
                            await self.fetchPreviewThumbnail(path: item.path, fallbackError: err.toFilesUiError())
                        }
                    }
                } else if cached == nil {
                    await self.fetchPreviewThumbnail(path: item.path)
                }
            }
            observationTasks.store(task)
        }
    }

    private func fetchPreviewThumbnail(path: String, fallbackError: UiError? = nil) async {
        let result = await fileRepository.getThumbnail(path: path)
        guard !Task.isCancelled else { return }
        switch result {
        case .success(let thumbBytes):
            thumbnailCache[path] = thumbBytes
            updatePreviewState(path: path) { current in
                var updated = current
                updated.thumbnailBytes = thumbBytes
                updated.isLoading = false
                return updated
            }
        case .error(let err):
            updatePreviewState(path: path) { current in
                var updated = current
                updated.isLoading = false
                updated.error = fallbackError ?? err.toFilesUiError()
                return updated
            }
        }
    }

    private func updatePreviewState(
        path: String,
        transform: (FilePreviewDialogState) -> FilePreviewDialogState
    ) {
        guard let current = state.filePreviewDialog, current.item.path == path else { return }
        state.filePreviewDialog = transform(current)
    }

    public func dismissFilePreview() {
        state.filePreviewDialog = nil
    }

    public func openItemInlineInBrowser(_ item: FileItem) {
        let task = Task { [weak self] in
            guard let self else { return }
            let result = await self.fileRepository.getDirectDownloadUrl(path: item.path, inline: true)
            guard !Task.isCancelled else { return }
            switch result {
            case .success(let url):
                self.eventBroadcaster.emit(.openUrl(url))
            case .error(let err):
                self.state.error = err.toFilesUiError()
            }
        }
        observationTasks.store(task)
    }

    public func openFileRequestDialog(for folder: FileItem) {
        guard folder.isDirectory, folder.isWritable else { return }
        state.fileRequestDialog = FileRequestDialogState(
            destinationPath: folder.path,
            folderName: folder.name,
            title: folder.name
        )
    }

    public func updateFileRequestDialog(_ updated: FileRequestDialogState) {
        state.fileRequestDialog = updated
    }

    public func dismissFileRequestDialog() {
        state.fileRequestDialog = nil
    }

    public func submitFileRequest() {
        guard let createFileRequestUseCase,
              let dialog = state.fileRequestDialog,
              !dialog.isSubmitting else { return }

        let trimmedMaxFiles = dialog.maxFilesText.trimmingCharacters(in: .whitespacesAndNewlines)
        let maxFiles = trimmedMaxFiles.isEmpty ? nil : Int64(trimmedMaxFiles)
        let maxFileSizeBytes = dialog.maxFileSizeUnit.parseToBytes(dialog.maxFileSizeText)

        var seen = Set<String>()
        var extensions: [String] = []
        let rawTokens = dialog.allowedExtensionsText.components(separatedBy: CharacterSet(charactersIn: ",; "))
        for raw in rawTokens {
            var ext = raw.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
            while ext.hasPrefix(".") {
                ext.removeFirst()
            }
            if !ext.isEmpty && seen.insert(ext).inserted {
                extensions.append(ext)
            }
        }

        state.fileRequestDialog?.isSubmitting = true
        state.fileRequestDialog?.error = nil

        let trimmedDesc = dialog.description.trimmingCharacters(in: .whitespacesAndNewlines)
        let trimmedSlug = dialog.customSlug.trimmingCharacters(in: .whitespacesAndNewlines)
        let params = CreateFileRequestParams(
            destinationPath: dialog.destinationPath,
            title: dialog.title,
            description: trimmedDesc.isEmpty ? nil : dialog.description,
            customSlug: trimmedSlug.isEmpty ? nil : dialog.customSlug,
            password: dialog.password.isEmpty ? nil : dialog.password,
            expiresInSeconds: dialog.expiryPreset.seconds,
            maxFiles: maxFiles,
            maxFileSizeBytes: maxFileSizeBytes,
            allowedExtensions: extensions
        )

        let task = Task { [weak self] in
            guard let self else { return }
            let result = await createFileRequestUseCase(params)
            guard !Task.isCancelled else { return }
            switch result {
            case .success(let created):
                self.state.fileRequestDialog = nil
                self.state.createdFileRequestUrl = created.publicUrl
                self.eventBroadcaster.emit(.showMessage(type: .requestCreated))
            case .error(let err):
                self.state.fileRequestDialog?.isSubmitting = false
                self.state.fileRequestDialog?.error = err.toFilesUiError()
            }
        }
        observationTasks.store(task)
    }

    public func dismissCreatedFileRequestUrl() {
        state.createdFileRequestUrl = nil
    }
}
