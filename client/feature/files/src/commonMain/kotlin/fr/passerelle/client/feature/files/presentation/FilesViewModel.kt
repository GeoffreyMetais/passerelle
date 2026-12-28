package fr.passerelle.client.feature.files.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fr.passerelle.client.core.designsystem.error.ErrorMessageKey
import fr.passerelle.client.core.designsystem.error.UiError
import fr.passerelle.client.core.domain.error.AppError
import fr.passerelle.client.core.domain.error.Resource
import fr.passerelle.client.core.domain.error.onError
import fr.passerelle.client.core.domain.error.onSuccess
import fr.passerelle.client.core.domain.model.CreateShareParams
import fr.passerelle.client.core.domain.model.FileCategory
import fr.passerelle.client.core.domain.model.FileItem
import fr.passerelle.client.core.domain.model.ShareLink
import fr.passerelle.client.core.domain.model.SortDirection
import fr.passerelle.client.core.domain.model.SortOption
import fr.passerelle.client.core.domain.repository.FileRepository
import fr.passerelle.client.core.domain.usecase.BrowseDirectoryUseCase
import fr.passerelle.client.core.domain.usecase.CopyFilesUseCase
import fr.passerelle.client.core.domain.usecase.CreateShareUseCase
import fr.passerelle.client.core.domain.usecase.DeleteFilesUseCase
import fr.passerelle.client.core.domain.usecase.GetCachedDirectoryUseCase
import fr.passerelle.client.core.domain.usecase.GetCachedRootDirectoryUseCase
import fr.passerelle.client.core.domain.usecase.GetRootFoldersUseCase
import fr.passerelle.client.core.domain.usecase.GetShareQrSvgUseCase
import fr.passerelle.client.core.domain.usecase.GetSharesUseCase
import fr.passerelle.client.core.domain.usecase.MoveFilesUseCase
import fr.passerelle.client.core.domain.usecase.ObserveRootFoldersUseCase
import fr.passerelle.client.core.domain.usecase.ObserveSharesUseCase
import fr.passerelle.client.core.domain.usecase.PreviewDeleteFilesUseCase
import fr.passerelle.client.core.domain.usecase.RenameFileUseCase
import fr.passerelle.client.core.domain.usecase.SearchFilesUseCase
import fr.passerelle.client.core.platform.PlatformActions
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

class FilesViewModel(
    private val browseDirectoryUseCase: BrowseDirectoryUseCase,
    private val searchFilesUseCase: SearchFilesUseCase,
    private val createShareUseCase: CreateShareUseCase,
    private val getSharesUseCase: GetSharesUseCase,
    private val observeSharesUseCase: ObserveSharesUseCase,
    private val getShareQrSvgUseCase: GetShareQrSvgUseCase,
    private val fileRepository: FileRepository,
    private val platformActions: PlatformActions,
    private val getCachedRootDirectoryUseCase: GetCachedRootDirectoryUseCase? = null,
    private val getCachedDirectoryUseCase: GetCachedDirectoryUseCase? = null,
    private val observeRootFoldersUseCase: ObserveRootFoldersUseCase? = null,
    private val getRootFoldersUseCase: GetRootFoldersUseCase? = null,
    private val renameFileUseCase: RenameFileUseCase? = null,
    private val previewDeleteFilesUseCase: PreviewDeleteFilesUseCase? = null,
    private val deleteFilesUseCase: DeleteFilesUseCase? = null,
    private val copyFilesUseCase: CopyFilesUseCase? = null,
    private val moveFilesUseCase: MoveFilesUseCase? = null,
    private val createFolderUseCase: fr.passerelle.client.core.domain.usecase.CreateFolderUseCase? = null,
    private val uploadFilesToFolderUseCase: fr.passerelle.client.core.domain.usecase.UploadFilesToFolderUseCase? = null,
    private val readTextFileUseCase: fr.passerelle.client.core.domain.usecase.ReadTextFileUseCase? = null,
    private val saveTextFileUseCase: fr.passerelle.client.core.domain.usecase.SaveTextFileUseCase? = null,
    private val createCollectionShareUseCase: fr.passerelle.client.core.domain.usecase.CreateCollectionShareUseCase? = null,
    private val createFileRequestUseCase: fr.passerelle.client.core.domain.usecase.CreateFileRequestUseCase? = null,
    initialPath: String = "",
) : ViewModel() {

    private val _uiState = MutableStateFlow(FilesUiState(currentPath = initialPath))
    val uiState: StateFlow<FilesUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<FilesEvent>(replay = 0, extraBufferCapacity = 16)
    val events: SharedFlow<FilesEvent> = _events.asSharedFlow()

    private data class SearchRequest(
        val query: String,
        val path: String,
        val showHidden: Boolean,
        val category: FileCategory?,
        val sortBy: SortOption,
        val sortOrder: SortDirection,
        val refresh: Boolean,
        val immediateRefreshSpinner: Boolean,
        val generation: Long,
    )

    private val thumbnailCache = mutableMapOf<String, ByteArray>()
    private var browseJob: Job? = null
    private var selectedSharesJob: Job? = null
    private var refreshSpinnerDelayJob: Job? = null
    private var thumbnailPrefetchJob: Job? = null
    private var destinationPickerBrowseJob: Job? = null
    private var deletePreviewJob: Job? = null
    private var searchGeneration: Long = 0L
    private val searchRequests = MutableSharedFlow<SearchRequest>(
        replay = 0,
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    init {
        viewModelScope.launch {
            searchRequests
                .conflate()
                .collect { request ->
                    executeSearch(request)
                }
        }
        observeRootFoldersUseCase?.let { observeRoots ->
            viewModelScope.launch {
                observeRoots().collect { roots ->
                    _uiState.update { it.copy(rootFolders = roots) }
                }
            }
        }
        getRootFoldersUseCase?.let { fetchRoots ->
            viewModelScope.launch {
                fetchRoots()
            }
        }
        viewModelScope.launch {
            observeSharesUseCase()
                .drop(1)
                .collect { allShares ->
                    _uiState.update { state ->
                        val activeCountsByPath = allShares
                            .asSequence()
                            .filter { it.isActive }
                            .groupingBy { it.relativePath }
                            .eachCount()
                        val updatedEntries = state.entries.map { entry ->
                            entry.copy(activeShareCount = activeCountsByPath[entry.path] ?: 0)
                        }
                        val updatedSelected = state.selectedItem?.let { selected ->
                            selected.copy(activeShareCount = activeCountsByPath[selected.path] ?: 0)
                        }
                        val updatedSelectedShares = updatedSelected?.let { selected ->
                            allShares.filter { it.relativePath == selected.path && it.isActive }
                        } ?: state.selectedItemShares
                        state.copy(
                            entries = updatedEntries,
                            selectedItem = updatedSelected,
                            selectedItemShares = updatedSelectedShares,
                        )
                    }
                }
        }
        val cachedInitial = getCachedDirectoryUseCase?.invoke(initialPath)
            ?: if (initialPath.isEmpty()) getCachedRootDirectoryUseCase?.invoke() else null
        if (cachedInitial != null) {
            _uiState.update {
                it.copy(
                    currentPath = cachedInitial.currentPath,
                    parentPath = cachedInitial.parentPath,
                    breadcrumbs = cachedInitial.breadcrumbs,
                    entries = cachedInitial.entries,
                    isCurrentDirectoryWritable = cachedInitial.isWritable,
                    isLoading = false,
                    isLoadingIndicatorVisible = false,
                    error = null,
                )
            }
            prefetchThumbnails(cachedInitial.entries)
            loadDirectory(initialPath, backgroundRefresh = true)
        } else {
            loadDirectory(initialPath)
        }
        viewModelScope.launch {
            getSharesUseCase(path = null, activeOnly = false)
        }
    }

    fun loadDirectory(
        path: String = _uiState.value.currentPath,
        immediateRefreshSpinner: Boolean = false,
        backgroundRefresh: Boolean = false,
    ) {
        browseJob?.cancel()
        searchGeneration += 1
        val current = _uiState.value
        val isChangingDirectory = path.trim().trim('/') != current.currentPath.trim().trim('/')
        val cached = if (!immediateRefreshSpinner && !backgroundRefresh) {
            getCachedDirectoryUseCase?.invoke(
                path = path,
                sortBy = current.sortOption,
                sortOrder = current.sortDirection,
                showHidden = current.showHidden,
            )
        } else {
            null
        }
        val effectiveBackgroundRefresh = backgroundRefresh || cached != null
        if (cached != null) {
            refreshSpinnerDelayJob?.cancel()
            _uiState.update {
                it.copy(
                    currentPath = cached.currentPath,
                    parentPath = cached.parentPath,
                    breadcrumbs = cached.breadcrumbs,
                    entries = cached.entries,
                    isCurrentDirectoryWritable = cached.isWritable,
                    isSearchActive = false,
                    searchQuery = "",
                    searchCategory = null,
                    searchAllRoots = false,
                    searchTotalCount = 0,
                    searchTruncated = false,
                    isSelectionMode = if (isChangingDirectory) false else it.isSelectionMode,
                    selectedPaths = if (isChangingDirectory) emptySet() else it.selectedPaths,
                    isLoading = false,
                    isLoadingIndicatorVisible = false,
                    isPullToRefreshVisible = false,
                    error = null,
                )
            }
            prefetchThumbnails(cached.entries)
        }
        if (!effectiveBackgroundRefresh) {
            scheduleRefreshSpinner(immediate = immediateRefreshSpinner)
        }
        browseJob = viewModelScope.launch {
            if (!effectiveBackgroundRefresh) {
                _uiState.update {
                    it.copy(
                        currentPath = path,
                        parentPath = null,
                        isSearchActive = false,
                        searchQuery = "",
                        searchCategory = null,
                        searchAllRoots = false,
                        searchTotalCount = 0,
                        searchTruncated = false,
                        isSelectionMode = if (isChangingDirectory) false else it.isSelectionMode,
                        selectedPaths = if (isChangingDirectory) emptySet() else it.selectedPaths,
                        isLoading = true,
                        isLoadingIndicatorVisible = false,
                        isPullToRefreshVisible = immediateRefreshSpinner,
                        error = null,
                    )
                }
            }
            browseDirectoryUseCase(
                path = path,
                sortBy = current.sortOption,
                sortOrder = current.sortDirection,
                showHidden = current.showHidden,
            ).onSuccess { content ->
                refreshSpinnerDelayJob?.cancel()
                _uiState.update { state ->
                    val availablePaths = content.entries.mapTo(HashSet()) { it.path }
                    state.copy(
                        currentPath = content.currentPath,
                        parentPath = content.parentPath,
                        breadcrumbs = content.breadcrumbs,
                        entries = content.entries,
                        isCurrentDirectoryWritable = content.isWritable,
                        selectedPaths = if (state.isSelectionMode) {
                            state.selectedPaths.intersect(availablePaths)
                        } else {
                            emptySet()
                        },
                        isLoading = false,
                        isLoadingIndicatorVisible = false,
                        isPullToRefreshVisible = false,
                        error = null,
                    )
                }
                prefetchThumbnails(content.entries)
            }.onError { err ->
                refreshSpinnerDelayJob?.cancel()
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isLoadingIndicatorVisible = false,
                        isPullToRefreshVisible = false,
                        error = err.toFilesUiError(),
                    )
                }
            }
        }
    }

    fun dismissLocalBackOverlay(): Boolean {
        val state = _uiState.value
        if (state.overwriteConfirm != null) {
            dismissOverwriteConfirm()
            return true
        }
        if (state.createFolderDialog != null) {
            dismissCreateFolderDialog()
            return true
        }
        if (state.filePreviewDialog != null) {
            dismissFilePreview()
            return true
        }
        if (state.fileRequestDialog != null) {
            dismissFileRequestDialog()
            return true
        }
        if (state.collectionShareDialog != null) {
            dismissCollectionShareDialog()
            return true
        }
        if (state.textEditor != null) {
            requestCloseTextEditor()
            return true
        }
        if (state.renameDialog != null) {
            dismissRenameDialog()
            return true
        }
        if (state.deleteDialog != null) {
            dismissDeleteDialog()
            return true
        }
        if (state.destinationPicker != null) {
            dismissDestinationPicker()
            return true
        }
        if (state.qrSvgForModal != null) {
            dismissQrModal()
            return true
        }
        if (state.isSelectionMode) {
            clearSelection()
            return true
        }
        if (state.isSearchActive) {
            onClearSearch()
            return true
        }
        return false
    }

    fun navigateUp(): Boolean {
        if (dismissLocalBackOverlay()) return true
        val state = _uiState.value
        val parent = resolveParentPath(
            currentPath = state.currentPath,
            parentPath = state.parentPath,
            breadcrumbs = state.breadcrumbs,
        )
        if (parent != null) {
            loadDirectory(parent)
            return true
        }
        return false
    }

    fun refresh(fromPullToRefresh: Boolean = false) {
        val state = _uiState.value
        if (state.isSearchActive && state.searchQuery.isNotBlank()) {
            enqueueSearch(
                query = state.searchQuery,
                refreshIndex = true,
                immediateRefreshSpinner = fromPullToRefresh,
            )
        } else {
            loadDirectory(state.currentPath, immediateRefreshSpinner = fromPullToRefresh)
        }
    }

    private fun refreshAfterMutation() {
        val state = _uiState.value
        if (state.isSearchActive && state.searchQuery.isNotBlank()) {
            enqueueSearch(query = state.searchQuery, refreshIndex = true)
        } else {
            loadDirectory(state.currentPath)
        }
    }

    fun onSearchQueryChanged(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
        if (query.isBlank()) {
            searchGeneration += 1
            if (_uiState.value.isSearchActive) {
                loadDirectory(_uiState.value.currentPath)
            }
            return
        }
        enqueueSearch(query = query)
    }

    fun onSearchCategorySelected(category: FileCategory?) {
        _uiState.update { it.copy(searchCategory = category) }
        val state = _uiState.value
        if (state.isSearchActive && state.searchQuery.isNotBlank()) {
            enqueueSearch(query = state.searchQuery)
        }
    }

    fun onToggleSearchScope() {
        _uiState.update { it.copy(searchAllRoots = !it.searchAllRoots) }
        val state = _uiState.value
        if (state.isSearchActive && state.searchQuery.isNotBlank()) {
            enqueueSearch(query = state.searchQuery)
        }
    }

    fun openParentFolder(item: FileItem) {
        val normalized = item.path.trim('/')
        val parent = normalized.substringBeforeLast('/', missingDelimiterValue = "")
        _uiState.update {
            it.copy(
                selectedItem = null,
                selectedItemShares = emptyList(),
                lastCreatedShare = null,
                isSelectionMode = false,
                selectedPaths = emptySet(),
            )
        }
        loadDirectory(parent)
    }

    private fun enqueueSearch(
        query: String,
        refreshIndex: Boolean = false,
        immediateRefreshSpinner: Boolean = false,
    ) {
        val current = _uiState.value
        val generation = ++searchGeneration
        val searchPath = if (current.searchAllRoots) "" else current.currentPath
        _uiState.update {
            it.copy(
                isSearchActive = true,
                isLoading = true,
                isLoadingIndicatorVisible = false,
                isPullToRefreshVisible = immediateRefreshSpinner,
                error = null,
            )
        }
        scheduleRefreshSpinner(immediate = immediateRefreshSpinner)
        searchRequests.tryEmit(
            SearchRequest(
                query = query,
                path = searchPath,
                showHidden = current.showHidden,
                category = current.searchCategory,
                sortBy = current.sortOption,
                sortOrder = current.sortDirection,
                refresh = refreshIndex,
                immediateRefreshSpinner = immediateRefreshSpinner,
                generation = generation,
            )
        )
    }

    private suspend fun executeSearch(request: SearchRequest) {
        if (request.generation != searchGeneration) return
        searchFilesUseCase(
            query = request.query,
            path = request.path,
            showHidden = request.showHidden,
            category = request.category,
            sortBy = request.sortBy,
            sortOrder = request.sortOrder,
            refresh = request.refresh,
        ).onSuccess { result ->
            if (request.generation != searchGeneration) return
            refreshSpinnerDelayJob?.cancel()
            _uiState.update { state ->
                val availablePaths = result.entries.mapTo(HashSet()) { it.path }
                state.copy(
                    entries = result.entries,
                    searchTotalCount = result.totalCount,
                    searchTruncated = result.truncated,
                    selectedPaths = if (state.isSelectionMode) {
                        state.selectedPaths.intersect(availablePaths)
                    } else {
                        emptySet()
                    },
                    isLoading = false,
                    isLoadingIndicatorVisible = false,
                    isPullToRefreshVisible = false,
                    error = null,
                )
            }
            prefetchThumbnails(result.entries)
        }.onError { err ->
            if (request.generation != searchGeneration) return
            refreshSpinnerDelayJob?.cancel()
            _uiState.update {
                it.copy(
                    isLoading = false,
                    isLoadingIndicatorVisible = false,
                    isPullToRefreshVisible = false,
                    error = err.toFilesUiError(),
                )
            }
        }
    }

    private fun scheduleRefreshSpinner(immediate: Boolean) {
        refreshSpinnerDelayJob?.cancel()
        if (immediate) return
        refreshSpinnerDelayJob = viewModelScope.launch {
            kotlinx.coroutines.delay(NATURAL_LOAD_SPINNER_DELAY_MS)
            _uiState.update { state ->
                if (state.isLoading) {
                    state.copy(isLoadingIndicatorVisible = true)
                } else {
                    state
                }
            }
        }
    }

    companion object {
        private const val NATURAL_LOAD_SPINNER_DELAY_MS = 300L
        private const val MAX_CONCURRENT_THUMBNAILS = 4
    }

    fun onClearSearch() {
        searchGeneration += 1
        _uiState.update {
            it.copy(
                searchQuery = "",
                isSearchActive = false,
                searchCategory = null,
                searchAllRoots = false,
                searchTotalCount = 0,
                searchTruncated = false,
            )
        }
        loadDirectory(_uiState.value.currentPath)
    }

    fun onSortSelected(option: SortOption) {
        val current = _uiState.value
        val nextDirection = if (current.sortOption == option) {
            if (current.sortDirection == SortDirection.ASC) SortDirection.DESC else SortDirection.ASC
        } else {
            SortDirection.ASC
        }
        _uiState.update { it.copy(sortOption = option, sortDirection = nextDirection) }
        val updated = _uiState.value
        if (updated.isSearchActive && updated.searchQuery.isNotBlank()) {
            enqueueSearch(query = updated.searchQuery)
        } else {
            loadDirectory(updated.currentPath)
        }
    }

    fun onToggleViewMode() {
        _uiState.update {
            val next = if (it.viewMode == FilesViewMode.LIST) FilesViewMode.GRID else FilesViewMode.LIST
            it.copy(viewMode = next)
        }
    }

    fun onToggleShowHidden() {
        _uiState.update { it.copy(showHidden = !it.showHidden) }
        val updated = _uiState.value
        if (updated.isSearchActive && updated.searchQuery.isNotBlank()) {
            enqueueSearch(query = updated.searchQuery)
        } else {
            loadDirectory(updated.currentPath)
        }
    }

    fun enterSelectionMode(initialItem: FileItem? = null) {
        _uiState.update { state ->
            val nextSelected = if (initialItem != null) {
                state.selectedPaths + initialItem.path
            } else {
                state.selectedPaths
            }
            state.copy(
                isSelectionMode = true,
                selectedPaths = nextSelected,
            )
        }
    }

    fun toggleItemSelection(item: FileItem) {
        _uiState.update { state ->
            val nextSelected = if (item.path in state.selectedPaths) {
                state.selectedPaths - item.path
            } else {
                state.selectedPaths + item.path
            }
            state.copy(
                isSelectionMode = true,
                selectedPaths = nextSelected,
            )
        }
    }

    fun selectAll() {
        _uiState.update { state ->
            state.copy(
                isSelectionMode = true,
                selectedPaths = state.entries.mapTo(LinkedHashSet()) { it.path },
            )
        }
    }

    fun clearSelection() {
        _uiState.update {
            it.copy(
                isSelectionMode = false,
                selectedPaths = emptySet(),
            )
        }
    }

    fun onItemClicked(item: FileItem, openDirectoryOnClick: Boolean = true) {
        if (_uiState.value.isSelectionMode) {
            toggleItemSelection(item)
            return
        }
        if (item.isDirectory && openDirectoryOnClick) {
            loadDirectory(item.path)
        } else {
            onInspectItem(item)
        }
    }

    fun onInspectItem(item: FileItem) {
        _uiState.update {
            it.copy(
                selectedItem = item,
                selectedItemShares = emptyList(),
                createShareForm = CreateShareFormState(),
                lastCreatedShare = null,
            )
        }
        loadSharesForItem(item.path)
    }

    fun onDismissSelection() {
        selectedSharesJob?.cancel()
        _uiState.update {
            it.copy(
                selectedItem = null,
                selectedItemShares = emptyList(),
                lastCreatedShare = null,
            )
        }
    }

    private fun loadSharesForItem(path: String) {
        selectedSharesJob?.cancel()
        selectedSharesJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingSelectedShares = true) }
            getSharesUseCase(path = path, activeOnly = true)
                .onSuccess { shares ->
                    _uiState.update { it.copy(selectedItemShares = shares, isLoadingSelectedShares = false) }
                }
                .onError {
                    _uiState.update { it.copy(isLoadingSelectedShares = false) }
                }
        }
    }

    fun openRenameDialog(item: FileItem) {
        if (!_uiState.value.canRenameItem(item)) return
        _uiState.update {
            it.copy(
                renameDialog = RenameDialogState(
                    item = item,
                    newName = item.name,
                )
            )
        }
    }

    fun onRenameNameChanged(newName: String) {
        _uiState.update { state ->
            val current = state.renameDialog ?: return@update state
            state.copy(
                renameDialog = current.copy(
                    newName = newName,
                    validationError = false,
                    error = null,
                )
            )
        }
    }

    fun dismissRenameDialog() {
        _uiState.update { it.copy(renameDialog = null) }
    }

    fun confirmRename() {
        val useCase = renameFileUseCase ?: return
        val dialog = _uiState.value.renameDialog ?: return
        if (dialog.isSubmitting) return

        val trimmed = dialog.newName.trim()
        if (!isValidFileName(trimmed)) {
            _uiState.update { state ->
                state.copy(
                    renameDialog = state.renameDialog?.copy(
                        validationError = true,
                        error = null,
                    )
                )
            }
            return
        }

        _uiState.update { state ->
            state.copy(
                renameDialog = state.renameDialog?.copy(
                    isSubmitting = true,
                    validationError = false,
                    error = null,
                )
            )
        }

        viewModelScope.launch {
            useCase(path = dialog.item.path, newName = trimmed, overwrite = false)
                .onSuccess { result ->
                    onRenameSucceeded(oldPath = dialog.item.path, result = result)
                }
                .onError { err ->
                    if (err is AppError.AlreadyExists) {
                        _uiState.update { state ->
                            state.copy(
                                renameDialog = state.renameDialog?.copy(isSubmitting = false, error = null),
                                overwriteConfirm = OverwriteConfirmState(
                                    action = PendingOverwriteAction.Rename(
                                        path = dialog.item.path,
                                        newName = trimmed,
                                    )
                                ),
                            )
                        }
                    } else {
                        _uiState.update { state ->
                            state.copy(
                                renameDialog = state.renameDialog?.copy(
                                    isSubmitting = false,
                                    error = err.toFilesUiError(),
                                )
                            )
                        }
                    }
                }
        }
    }

    private suspend fun onRenameSucceeded(
        oldPath: String,
        result: fr.passerelle.client.core.domain.model.FileRenameResult,
    ) {
        val wasInspected = _uiState.value.selectedItem?.path == oldPath
        _uiState.update { state ->
            val updatedSelected = if (state.selectedItem?.path == oldPath) result.entry else state.selectedItem
            val updatedSelectedPaths = if (oldPath in state.selectedPaths) {
                (state.selectedPaths - oldPath) + result.entry.path
            } else {
                state.selectedPaths
            }
            state.copy(
                renameDialog = null,
                overwriteConfirm = null,
                selectedItem = updatedSelected,
                selectedPaths = updatedSelectedPaths,
            )
        }
        if (wasInspected) {
            loadSharesForItem(result.entry.path)
        }
        refreshAfterMutation()
        _events.emit(
            FilesEvent.ShowMessage(
                type = FilesEvent.ShowMessage.MessageType.FILE_RENAMED,
                count = 1,
                secondaryCount = result.updatedShareCount.toInt(),
            )
        )
    }

    private fun isValidFileName(name: String): Boolean =
        name.isNotEmpty() &&
            name != "." &&
            name != ".." &&
            !name.contains('/') &&
            !name.contains('\\') &&
            !name.contains('\u0000')

    fun openDeleteDialog(items: List<FileItem>) {
        val state = _uiState.value
        val targets = items.filter { state.canDeleteItem(it) }
        if (targets.isEmpty()) return

        deletePreviewJob?.cancel()
        _uiState.update {
            it.copy(
                deleteDialog = DeleteDialogState(
                    items = targets,
                    isLoadingPreview = true,
                )
            )
        }

        val previewUseCase = previewDeleteFilesUseCase ?: run {
            _uiState.update { s ->
                s.copy(deleteDialog = s.deleteDialog?.copy(isLoadingPreview = false))
            }
            return
        }

        deletePreviewJob = viewModelScope.launch {
            previewUseCase(targets.map { it.path })
                .onSuccess { preview ->
                    _uiState.update { s ->
                        s.copy(
                            deleteDialog = s.deleteDialog?.copy(
                                isLoadingPreview = false,
                                affectedShareCount = preview.affectedShareCount,
                                error = null,
                            )
                        )
                    }
                }
                .onError { err ->
                    _uiState.update { s ->
                        s.copy(
                            deleteDialog = s.deleteDialog?.copy(
                                isLoadingPreview = false,
                                error = err.toFilesUiError(),
                            )
                        )
                    }
                }
        }
    }

    fun dismissDeleteDialog() {
        deletePreviewJob?.cancel()
        _uiState.update { it.copy(deleteDialog = null) }
    }

    fun confirmDelete() {
        val useCase = deleteFilesUseCase ?: return
        val dialog = _uiState.value.deleteDialog ?: return
        if (dialog.isDeleting) return

        _uiState.update { s ->
            s.copy(deleteDialog = s.deleteDialog?.copy(isDeleting = true, error = null))
        }

        val deletedPaths = dialog.items.map { it.path }
        viewModelScope.launch {
            useCase(deletedPaths)
                .onSuccess { result ->
                    _uiState.update { state ->
                        val inspectedPath = state.selectedItem?.path
                        val inspectedDeleted = inspectedPath != null && deletedPaths.any { deleted ->
                            inspectedPath == deleted || inspectedPath.startsWith("$deleted/")
                        }
                        state.copy(
                            deleteDialog = null,
                            isSelectionMode = false,
                            selectedPaths = emptySet(),
                            selectedItem = if (inspectedDeleted) null else state.selectedItem,
                            selectedItemShares = if (inspectedDeleted) emptyList() else state.selectedItemShares,
                            lastCreatedShare = if (inspectedDeleted) null else state.lastCreatedShare,
                        )
                    }
                    refreshAfterMutation()
                    val count = result.deletedCount.toInt().takeIf { it > 0 } ?: deletedPaths.size
                    _events.emit(
                        FilesEvent.ShowMessage(
                            type = FilesEvent.ShowMessage.MessageType.FILES_DELETED,
                            count = count,
                            secondaryCount = result.revokedShareCount.toInt(),
                        )
                    )
                }
                .onError { err ->
                    _uiState.update { s ->
                        s.copy(
                            deleteDialog = s.deleteDialog?.copy(
                                isDeleting = false,
                                error = err.toFilesUiError(),
                            )
                        )
                    }
                }
        }
    }

    fun openCopyPicker(items: List<FileItem>) {
        val state = _uiState.value
        if (!state.hasWritableRoot || items.isEmpty()) return
        openDestinationPicker(mode = TransferMode.COPY, paths = items.map { it.path })
    }

    fun openMovePicker(items: List<FileItem>) {
        val state = _uiState.value
        val movable = items.filter { state.canMoveItem(it) }
        if (movable.isEmpty()) return
        openDestinationPicker(mode = TransferMode.MOVE, paths = movable.map { it.path })
    }

    private fun openDestinationPicker(mode: TransferMode, paths: List<String>) {
        val state = _uiState.value
        val initialPath = if (state.isSearchActive || !state.isCurrentDirectoryWritable) "" else state.currentPath
        _uiState.update {
            it.copy(
                destinationPicker = DestinationPickerState(
                    mode = mode,
                    sourcePaths = paths,
                    currentPath = initialPath,
                    isLoading = true,
                )
            )
        }
        navigateDestinationPicker(initialPath)
    }

    fun navigateDestinationPicker(path: String) {
        val normalized = path.trim().trim('/')
        destinationPickerBrowseJob?.cancel()
        _uiState.update { state ->
            state.copy(
                destinationPicker = state.destinationPicker?.copy(
                    isLoading = true,
                    error = null,
                )
            )
        }
        destinationPickerBrowseJob = viewModelScope.launch {
            browseDirectoryUseCase(
                path = normalized,
                sortBy = SortOption.NAME,
                sortOrder = SortDirection.ASC,
                showHidden = _uiState.value.showHidden,
            ).onSuccess { content ->
                _uiState.update { state ->
                    state.copy(
                        destinationPicker = state.destinationPicker?.copy(
                            currentPath = content.currentPath,
                            parentPath = content.parentPath,
                            breadcrumbs = content.breadcrumbs,
                            directories = content.entries.filter { it.isDirectory && it.isWritable },
                            isCurrentDirWritable = content.isWritable,
                            isLoading = false,
                            error = null,
                        )
                    )
                }
            }.onError { err ->
                _uiState.update { state ->
                    state.copy(
                        destinationPicker = state.destinationPicker?.copy(
                            isLoading = false,
                            error = err.toFilesUiError(),
                        )
                    )
                }
            }
        }
    }

    fun navigateDestinationPickerUp() {
        val picker = _uiState.value.destinationPicker ?: return
        val parent = resolveParentPath(
            currentPath = picker.currentPath,
            parentPath = picker.parentPath,
            breadcrumbs = picker.breadcrumbs,
        ) ?: return
        navigateDestinationPicker(parent)
    }

    fun dismissDestinationPicker() {
        destinationPickerBrowseJob?.cancel()
        _uiState.update { it.copy(destinationPicker = null) }
    }

    fun confirmDestinationPicker() {
        val picker = _uiState.value.destinationPicker ?: return
        if (picker.isSubmitting || !picker.isCurrentDirWritable) return

        _uiState.update { state ->
            state.copy(
                destinationPicker = state.destinationPicker?.copy(
                    isSubmitting = true,
                    error = null,
                )
            )
        }

        when (picker.mode) {
            TransferMode.COPY -> executeCopy(
                paths = picker.sourcePaths,
                destinationDir = picker.currentPath,
                overwrite = false,
            )
            TransferMode.MOVE -> executeMove(
                paths = picker.sourcePaths,
                destinationDir = picker.currentPath,
                overwrite = false,
            )
        }
    }

    private fun executeCopy(
        paths: List<String>,
        destinationDir: String,
        overwrite: Boolean,
    ) {
        val useCase = copyFilesUseCase ?: return
        viewModelScope.launch {
            useCase(paths = paths, destinationDir = destinationDir, overwrite = overwrite)
                .onSuccess { copied ->
                    _uiState.update {
                        it.copy(
                            destinationPicker = null,
                            overwriteConfirm = null,
                            isSelectionMode = false,
                            selectedPaths = emptySet(),
                        )
                    }
                    refreshAfterMutation()
                    val count = copied.size.takeIf { it > 0 } ?: paths.size
                    _events.emit(
                        FilesEvent.ShowMessage(
                            type = FilesEvent.ShowMessage.MessageType.FILES_COPIED,
                            count = count,
                            secondaryCount = 0,
                        )
                    )
                }
                .onError { err ->
                    handleTransferError(
                        err = err,
                        overwrite = overwrite,
                        conflictAction = PendingOverwriteAction.Copy(paths, destinationDir),
                    )
                }
        }
    }

    private fun executeMove(
        paths: List<String>,
        destinationDir: String,
        overwrite: Boolean,
    ) {
        val useCase = moveFilesUseCase ?: return
        viewModelScope.launch {
            useCase(paths = paths, destinationDir = destinationDir, overwrite = overwrite)
                .onSuccess { moveResult ->
                    _uiState.update { state ->
                        val inspectedPath = state.selectedItem?.path
                        val inspectedMoved = inspectedPath != null && paths.any { moved ->
                            inspectedPath == moved || inspectedPath.startsWith("$moved/")
                        }
                        state.copy(
                            destinationPicker = null,
                            overwriteConfirm = null,
                            isSelectionMode = false,
                            selectedPaths = emptySet(),
                            selectedItem = if (inspectedMoved) null else state.selectedItem,
                            selectedItemShares = if (inspectedMoved) emptyList() else state.selectedItemShares,
                            lastCreatedShare = if (inspectedMoved) null else state.lastCreatedShare,
                        )
                    }
                    refreshAfterMutation()
                    val count = moveResult.entries.size.takeIf { it > 0 } ?: paths.size
                    _events.emit(
                        FilesEvent.ShowMessage(
                            type = FilesEvent.ShowMessage.MessageType.FILES_MOVED,
                            count = count,
                            secondaryCount = moveResult.updatedShareCount.toInt(),
                        )
                    )
                }
                .onError { err ->
                    handleTransferError(
                        err = err,
                        overwrite = overwrite,
                        conflictAction = PendingOverwriteAction.Move(paths, destinationDir),
                    )
                }
        }
    }

    private fun handleTransferError(
        err: AppError,
        overwrite: Boolean,
        conflictAction: PendingOverwriteAction,
    ) {
        if (!overwrite && err is AppError.AlreadyExists) {
            _uiState.update { state ->
                state.copy(
                    destinationPicker = state.destinationPicker?.copy(isSubmitting = false, error = null),
                    overwriteConfirm = OverwriteConfirmState(action = conflictAction),
                )
            }
        } else if (overwrite) {
            _uiState.update { state ->
                state.copy(
                    overwriteConfirm = state.overwriteConfirm?.copy(
                        isSubmitting = false,
                        error = err.toFilesUiError(),
                    )
                )
            }
        } else {
            _uiState.update { state ->
                state.copy(
                    destinationPicker = state.destinationPicker?.copy(
                        isSubmitting = false,
                        error = err.toFilesUiError(),
                    )
                )
            }
        }
    }

    fun dismissOverwriteConfirm() {
        _uiState.update { it.copy(overwriteConfirm = null) }
    }

    fun confirmOverwrite() {
        val confirm = _uiState.value.overwriteConfirm ?: return
        if (confirm.isSubmitting) return

        _uiState.update { state ->
            state.copy(
                overwriteConfirm = state.overwriteConfirm?.copy(isSubmitting = true, error = null)
            )
        }

        when (val action = confirm.action) {
            is PendingOverwriteAction.Rename -> {
                val useCase = renameFileUseCase ?: return
                viewModelScope.launch {
                    useCase(path = action.path, newName = action.newName, overwrite = true)
                        .onSuccess { result ->
                            onRenameSucceeded(oldPath = action.path, result = result)
                        }
                        .onError { err ->
                            _uiState.update { state ->
                                state.copy(
                                    overwriteConfirm = state.overwriteConfirm?.copy(
                                        isSubmitting = false,
                                        error = err.toFilesUiError(),
                                    )
                                )
                            }
                        }
                }
            }
            is PendingOverwriteAction.Copy -> executeCopy(
                paths = action.paths,
                destinationDir = action.destinationDir,
                overwrite = true,
            )
            is PendingOverwriteAction.Move -> executeMove(
                paths = action.paths,
                destinationDir = action.destinationDir,
                overwrite = true,
            )
            is PendingOverwriteAction.Upload -> executeUpload(
                files = action.files,
                destinationDir = action.destinationDir,
                overwrite = true,
            )
        }
    }

    fun onExpiryPresetChanged(preset: ExpiryPreset) {
        _uiState.update {
            it.copy(createShareForm = it.createShareForm.copy(expiryPreset = preset, error = null))
        }
    }

    fun onQuotaPresetChanged(preset: QuotaPreset) {
        _uiState.update {
            it.copy(
                createShareForm = it.createShareForm.copy(
                    quotaPreset = preset,
                    customQuotaText = "",
                    error = null,
                )
            )
        }
    }

    fun onCustomQuotaChanged(value: String) {
        val digitsOnly = value.filter { it.isDigit() }
        _uiState.update {
            it.copy(createShareForm = it.createShareForm.copy(customQuotaText = digitsOnly, error = null))
        }
    }

    fun onSharePasswordChanged(value: String) {
        _uiState.update {
            it.copy(createShareForm = it.createShareForm.copy(password = value, error = null))
        }
    }

    fun onCustomSlugChanged(value: String) {
        _uiState.update {
            it.copy(createShareForm = it.createShareForm.copy(customSlug = value, error = null))
        }
    }

    fun onAllowFolderBrowseChanged(allow: Boolean) {
        _uiState.update {
            it.copy(createShareForm = it.createShareForm.copy(allowFolderBrowse = allow, error = null))
        }
    }

    fun createShare() {
        val selected = _uiState.value.selectedItem ?: return
        val form = _uiState.value.createShareForm
        if (form.isSubmitting) return

        val resolvedMaxDownloads = if (form.customQuotaText.isNotEmpty()) {
            val parsed = form.customQuotaText.toIntOrNull()
            if (parsed == null || parsed <= 0) {
                _uiState.update {
                    it.copy(createShareForm = form.copy(error = UiError(ErrorMessageKey.GENERIC)))
                }
                return
            }
            parsed
        } else {
            form.quotaPreset.limit
        }

        viewModelScope.launch {
            _uiState.update { it.copy(createShareForm = form.copy(isSubmitting = true, error = null)) }
            createShareUseCase(
                CreateShareParams(
                    relativePath = selected.path,
                    customSlug = form.customSlug.takeIf { it.isNotBlank() },
                    password = form.password.takeIf { it.isNotEmpty() },
                    expiresInSeconds = form.expiryPreset.seconds,
                    maxDownloads = resolvedMaxDownloads,
                    allowFolderBrowse = form.allowFolderBrowse,
                )
            ).onSuccess { created ->
                _uiState.update { state ->
                    state.copy(
                        lastCreatedShare = created,
                        createShareForm = CreateShareFormState(),
                    )
                }
                _events.emit(FilesEvent.ShowMessage(FilesEvent.ShowMessage.MessageType.SHARE_CREATED))
            }.onError { err ->
                _uiState.update {
                    it.copy(createShareForm = form.copy(isSubmitting = false, error = err.toFilesUiError()))
                }
            }
        }
    }

    fun createQuickShareAndTriggerNativeShare(item: FileItem) {
        viewModelScope.launch {
            createShareUseCase(
                CreateShareParams(
                    relativePath = item.path,
                    expiresInSeconds = ExpiryPreset.SEVEN_DAYS.seconds,
                )
            ).onSuccess { created ->
                _uiState.update { it.copy(lastCreatedShare = created) }
                val outcome = platformActions.shareLink(created.publicUrl, created.targetName)
                outcome.toMessageTypeOrNull()?.let { msgType ->
                    _events.emit(FilesEvent.ShowMessage(msgType))
                }
            }.onError { err ->
                _uiState.update { it.copy(error = err.toFilesUiError()) }
            }
        }
    }

    fun copyLink(url: String) {
        platformActions.copyToClipboard(url)
        viewModelScope.launch {
            _events.emit(FilesEvent.ShowMessage(FilesEvent.ShowMessage.MessageType.LINK_COPIED))
        }
    }

    fun shareLink(share: ShareLink) {
        viewModelScope.launch {
            val outcome = platformActions.shareLink(share.publicUrl, share.targetName)
            outcome.toMessageTypeOrNull()?.let { msgType ->
                _events.emit(FilesEvent.ShowMessage(msgType))
            }
        }
    }

    fun openQrModal(share: ShareLink) {
        viewModelScope.launch {
            getShareQrSvgUseCase(share.id).onSuccess { svg ->
                _uiState.update {
                    it.copy(qrSvgForModal = svg, qrShareTitle = share.targetName)
                }
            }
        }
    }

    fun dismissQrModal() {
        _uiState.update { it.copy(qrSvgForModal = null, qrShareTitle = null) }
    }

    fun downloadDirect(item: FileItem) {
        viewModelScope.launch {
            fileRepository.getDirectDownloadUrl(item.path, inline = false)
                .onSuccess { url ->
                    _events.emit(FilesEvent.OpenUrl(url))
                }
                .onError { err ->
                    _uiState.update { it.copy(error = err.toFilesUiError()) }
                }
        }
    }

    private fun prefetchThumbnails(entries: List<FileItem>) {
        thumbnailPrefetchJob?.cancel()
        val withThumbnails = entries.filter { it.hasThumbnail }
        if (withThumbnails.isEmpty()) return

        val cachedEntries = mutableMapOf<String, ByteArray>()
        val missingEntries = mutableListOf<FileItem>()
        for (item in withThumbnails) {
            val cached = thumbnailCache[item.path]
            if (cached != null) {
                cachedEntries[item.path] = cached
            } else {
                missingEntries.add(item)
            }
        }
        if (cachedEntries.isNotEmpty()) {
            _uiState.update { it.copy(thumbnails = it.thumbnails + cachedEntries) }
        }
        if (missingEntries.isEmpty()) return

        val semaphore = Semaphore(MAX_CONCURRENT_THUMBNAILS)
        thumbnailPrefetchJob = viewModelScope.launch {
            missingEntries.forEach { item ->
                launch {
                    val res = semaphore.withPermit {
                        fileRepository.getThumbnail(item.path)
                    }
                    if (res is Resource.Success) {
                        thumbnailCache[item.path] = res.data
                        _uiState.update { it.copy(thumbnails = it.thumbnails + (item.path to res.data)) }
                    }
                }
            }
        }
    }

    fun openCreateFolderDialog() {
        _uiState.update {
            it.copy(createFolderDialog = CreateFolderDialogState())
        }
    }

    fun onCreateFolderNameChanged(name: String) {
        _uiState.update { state ->
            val current = state.createFolderDialog ?: return@update state
            state.copy(
                createFolderDialog = current.copy(
                    name = name,
                    validationError = false,
                    error = null,
                )
            )
        }
    }

    fun dismissCreateFolderDialog() {
        _uiState.update { it.copy(createFolderDialog = null) }
    }

    fun confirmCreateFolder() {
        val useCase = createFolderUseCase ?: return
        val dialog = _uiState.value.createFolderDialog ?: return
        if (dialog.isSubmitting) return

        val trimmed = dialog.name.trim()
        if (!isValidFileName(trimmed)) {
            _uiState.update { state ->
                state.copy(
                    createFolderDialog = state.createFolderDialog?.copy(
                        validationError = true,
                        error = null,
                    )
                )
            }
            return
        }

        val parentPath = _uiState.value.currentPath
        _uiState.update { state ->
            state.copy(
                createFolderDialog = state.createFolderDialog?.copy(
                    isSubmitting = true,
                    validationError = false,
                    error = null,
                )
            )
        }

        viewModelScope.launch {
            useCase(parentPath = parentPath, name = trimmed)
                .onSuccess {
                    _uiState.update { it.copy(createFolderDialog = null) }
                    refreshAfterMutation()
                    _events.emit(FilesEvent.ShowMessage(FilesEvent.ShowMessage.MessageType.FOLDER_CREATED))
                }
                .onError { err ->
                    _uiState.update { state ->
                        state.copy(
                            createFolderDialog = state.createFolderDialog?.copy(
                                isSubmitting = false,
                                error = err.toFilesUiError(),
                            )
                        )
                    }
                }
        }
    }

    fun onDragOverChanged(isDragging: Boolean) {
        _uiState.update { state ->
            if (state.isDragOver == isDragging) state else state.copy(isDragOver = isDragging)
        }
    }

    fun uploadFiles(files: List<fr.passerelle.client.core.platform.PickedFile>) {
        if (files.isEmpty()) return
        val state = _uiState.value
        if (!state.isCurrentDirectoryWritable || state.isSearchActive) return
        executeUpload(files = files, destinationDir = state.currentPath, overwrite = false)
    }

    private fun executeUpload(
        files: List<fr.passerelle.client.core.platform.PickedFile>,
        destinationDir: String,
        overwrite: Boolean,
    ) {
        val useCase = uploadFilesToFolderUseCase ?: return
        val payloads = files.map { picked ->
            fr.passerelle.client.core.domain.model.UploadFilePayload(
                name = picked.name,
                mimeType = picked.mimeType,
                bytes = picked.bytes,
            )
        }

        _uiState.update {
            it.copy(
                uploadProgress = UploadProgressState(
                    completedFiles = 0,
                    totalFiles = files.size,
                    currentFileName = files.first().name,
                    fraction = 0f,
                ),
                error = null,
            )
        }

        viewModelScope.launch {
            useCase(
                destinationDir = destinationDir,
                files = payloads,
                overwrite = overwrite,
                onProgress = { progress ->
                    _uiState.update { state ->
                        state.copy(
                            uploadProgress = UploadProgressState(
                                completedFiles = progress.completedFiles,
                                totalFiles = progress.totalFiles,
                                currentFileName = progress.currentFileName,
                                fraction = progress.fraction,
                            )
                        )
                    }
                },
            ).onSuccess { entries ->
                _uiState.update { it.copy(uploadProgress = null, overwriteConfirm = null) }
                refreshAfterMutation()
                _events.emit(
                    FilesEvent.ShowMessage(
                        type = FilesEvent.ShowMessage.MessageType.FILES_UPLOADED,
                        count = entries.size,
                    )
                )
            }.onError { err ->
                if (!overwrite && err is AppError.AlreadyExists) {
                    _uiState.update { state ->
                        state.copy(
                            uploadProgress = null,
                            overwriteConfirm = OverwriteConfirmState(
                                action = PendingOverwriteAction.Upload(
                                    files = files,
                                    destinationDir = destinationDir,
                                )
                            ),
                        )
                    }
                } else if (overwrite) {
                    _uiState.update { state ->
                        state.copy(
                            uploadProgress = null,
                            overwriteConfirm = state.overwriteConfirm?.copy(
                                isSubmitting = false,
                                error = err.toFilesUiError(),
                            ),
                        )
                    }
                } else {
                    _uiState.update { state ->
                        state.copy(
                            uploadProgress = null,
                            error = err.toFilesUiError(),
                        )
                    }
                }
            }
        }
    }

    fun openTextEditor(item: FileItem) {
        val useCase = readTextFileUseCase ?: return
        val isMarkdown = isMarkdownFile(item)
        val initialViewMode = if (isMarkdown) TextEditorViewMode.PREVIEW else TextEditorViewMode.EDIT
        _uiState.update {
            it.copy(
                textEditor = TextEditorState(
                    item = item,
                    isWritable = item.isWritable,
                    isMarkdown = isMarkdown,
                    viewMode = initialViewMode,
                    isLoading = true,
                )
            )
        }
        viewModelScope.launch {
            useCase(item.path)
                .onSuccess { doc ->
                    _uiState.update { state ->
                        val currentMode = state.textEditor
                            ?.takeIf { it.item.path == item.path }
                            ?.viewMode
                            ?: initialViewMode
                        state.copy(
                            textEditor = TextEditorState(
                                item = item,
                                content = doc.content,
                                savedContent = doc.content,
                                modifiedAt = doc.modifiedAt,
                                isWritable = doc.isWritable,
                                isMarkdown = isMarkdown,
                                viewMode = currentMode,
                                isLoading = false,
                            )
                        )
                    }
                }
                .onError { err ->
                    _uiState.update { state ->
                        state.copy(
                            textEditor = state.textEditor?.copy(
                                isLoading = false,
                                error = err.toFilesUiError(),
                            )
                        )
                    }
                }
        }
    }

    fun setTextEditorViewMode(mode: TextEditorViewMode) {
        _uiState.update { state ->
            val editor = state.textEditor ?: return@update state
            if (!editor.isMarkdown) return@update state
            state.copy(textEditor = editor.copy(viewMode = mode))
        }
    }

    fun onTextEditorContentChanged(newContent: String) {
        _uiState.update { state ->
            val editor = state.textEditor ?: return@update state
            if (!editor.isWritable || editor.isLoading) return@update state
            state.copy(textEditor = editor.copy(content = newContent, error = null))
        }
    }

    fun requestCloseTextEditor() {
        val editor = _uiState.value.textEditor ?: return
        if (editor.isSaving) return
        if (editor.isDirty && !editor.showDiscardConfirm) {
            _uiState.update { state ->
                state.copy(textEditor = state.textEditor?.copy(showDiscardConfirm = true))
            }
        } else {
            _uiState.update { it.copy(textEditor = null) }
        }
    }

    fun dismissDiscardTextEditorConfirm() {
        _uiState.update { state ->
            state.copy(textEditor = state.textEditor?.copy(showDiscardConfirm = false))
        }
    }

    fun forceCloseTextEditor() {
        _uiState.update { it.copy(textEditor = null) }
    }

    fun reloadTextEditor() {
        val editor = _uiState.value.textEditor ?: return
        openTextEditor(editor.item)
    }

    fun saveTextEditor(forceOverwrite: Boolean = false) {
        val useCase = saveTextFileUseCase ?: return
        val editor = _uiState.value.textEditor ?: return
        if (!editor.isWritable || editor.isLoading || editor.isSaving) return

        val expectedModifiedAt = if (forceOverwrite) null else editor.modifiedAt
        _uiState.update { state ->
            state.copy(
                textEditor = state.textEditor?.copy(
                    isSaving = true,
                    error = null,
                )
            )
        }

        viewModelScope.launch {
            useCase(
                path = editor.item.path,
                content = editor.content,
                expectedModifiedAt = expectedModifiedAt,
            ).onSuccess { updated ->
                _uiState.update { state ->
                    state.copy(
                        textEditor = state.textEditor?.copy(
                            item = updated,
                            savedContent = editor.content,
                            modifiedAt = updated.modifiedAt,
                            isSaving = false,
                            hasConflict = false,
                            showDiscardConfirm = false,
                            error = null,
                        )
                    )
                }
                refreshAfterMutation()
                _events.emit(FilesEvent.ShowMessage(FilesEvent.ShowMessage.MessageType.FILE_SAVED))
            }.onError { err ->
                _uiState.update { state ->
                    state.copy(
                        textEditor = state.textEditor?.copy(
                            isSaving = false,
                            hasConflict = err is AppError.Conflict,
                            error = err.toFilesUiError(),
                        )
                    )
                }
            }
        }
    }

    fun openCollectionShareDialog() {
        val paths = _uiState.value.selectedPaths.toList()
        if (paths.isEmpty()) return
        _uiState.update {
            it.copy(
                collectionShareDialog = CollectionShareDialogState(paths = paths),
            )
        }
    }

    fun dismissCollectionShareDialog() {
        _uiState.update { it.copy(collectionShareDialog = null) }
    }

    fun onCollectionTitleChanged(title: String) {
        _uiState.update { it.copy(collectionShareDialog = it.collectionShareDialog?.copy(title = title, error = null)) }
    }

    fun onCollectionExpiryChanged(expiry: ExpiryPreset) {
        _uiState.update { it.copy(collectionShareDialog = it.collectionShareDialog?.copy(expiryPreset = expiry, error = null)) }
    }

    fun onCollectionPasswordChanged(password: String) {
        _uiState.update { it.copy(collectionShareDialog = it.collectionShareDialog?.copy(password = password, error = null)) }
    }

    fun onCollectionSlugChanged(slug: String) {
        _uiState.update { it.copy(collectionShareDialog = it.collectionShareDialog?.copy(customSlug = slug, error = null)) }
    }

    fun confirmCollectionShare() {
        val useCase = createCollectionShareUseCase ?: return
        val dialog = _uiState.value.collectionShareDialog ?: return
        if (dialog.isSubmitting) return
        _uiState.update { it.copy(collectionShareDialog = dialog.copy(isSubmitting = true, error = null)) }
        viewModelScope.launch {
            useCase(
                fr.passerelle.client.core.domain.model.CreateCollectionShareParams(
                    paths = dialog.paths,
                    title = dialog.title.takeIf { it.isNotBlank() },
                    customSlug = dialog.customSlug.takeIf { it.isNotBlank() },
                    password = dialog.password.takeIf { it.isNotEmpty() },
                    expiresInSeconds = dialog.expiryPreset.seconds,
                )
            ).onSuccess { created ->
                _uiState.update {
                    it.copy(
                        collectionShareDialog = null,
                        isSelectionMode = false,
                        selectedPaths = emptySet(),
                        lastCreatedShare = created,
                        createdCollectionUrl = created.publicUrl,
                    )
                }
                _events.emit(FilesEvent.ShowMessage(FilesEvent.ShowMessage.MessageType.COLLECTION_CREATED))
            }.onError { err ->
                _uiState.update {
                    it.copy(collectionShareDialog = dialog.copy(isSubmitting = false, error = err.toFilesUiError()))
                }
            }
        }
    }

    fun dismissCreatedCollectionUrl() {
        _uiState.update { it.copy(createdCollectionUrl = null) }
    }

    fun openFilePreview(item: FileItem) {
        val cached = thumbnailCache[item.path]
        val isImage = item.mimeType?.lowercase()?.startsWith("image/") == true ||
            item.name.substringAfterLast('.', "").lowercase() in setOf("jpg", "jpeg", "png", "gif", "webp", "avif", "bmp")
        val shouldFetchFull = item.sizeBytes?.let { it <= MAX_INLINE_IMAGE_PREVIEW_BYTES } ?: true
        _uiState.update {
            it.copy(
                filePreviewDialog = FilePreviewDialogState(
                    item = item,
                    imageBytes = null,
                    thumbnailBytes = cached,
                    isLoading = isImage && (shouldFetchFull || cached == null),
                )
            )
        }
        if (isImage) {
            viewModelScope.launch {
                if (shouldFetchFull) {
                    fileRepository.getFileBytes(item.path).onSuccess { fullBytes ->
                        updatePreviewState(item.path) {
                            it.copy(imageBytes = fullBytes, isLoading = false, error = null)
                        }
                    }.onError { err ->
                        if (cached != null) {
                            updatePreviewState(item.path) {
                                it.copy(thumbnailBytes = cached, isLoading = false)
                            }
                        } else {
                            fetchPreviewThumbnail(item.path, fallbackError = err.toFilesUiError())
                        }
                    }
                } else if (cached == null) {
                    fetchPreviewThumbnail(item.path)
                }
            }
        }
    }

    private suspend fun fetchPreviewThumbnail(path: String, fallbackError: UiError? = null) {
        fileRepository.getThumbnail(path).onSuccess { thumbBytes ->
            thumbnailCache[path] = thumbBytes
            updatePreviewState(path) { it.copy(thumbnailBytes = thumbBytes, isLoading = false) }
        }.onError { err ->
            updatePreviewState(path) {
                it.copy(isLoading = false, error = fallbackError ?: err.toFilesUiError())
            }
        }
    }

    private fun updatePreviewState(
        path: String,
        transform: (FilePreviewDialogState) -> FilePreviewDialogState,
    ) {
        _uiState.update { state ->
            val current = state.filePreviewDialog ?: return@update state
            if (current.item.path == path) {
                state.copy(filePreviewDialog = transform(current))
            } else {
                state
            }
        }
    }

    fun dismissFilePreview() {
        _uiState.update { it.copy(filePreviewDialog = null) }
    }

    fun openItemInlineInBrowser(item: FileItem) {
        viewModelScope.launch {
            fileRepository.getDirectDownloadUrl(item.path, inline = true).onSuccess { url ->
                _events.emit(FilesEvent.OpenUrl(url))
            }.onError { err ->
                _uiState.update { it.copy(error = err.toFilesUiError()) }
            }
        }
    }

    fun openFileRequestDialog(folder: FileItem) {
        if (!folder.isDirectory || !folder.isWritable) return
        _uiState.update {
            it.copy(
                fileRequestDialog = FileRequestDialogState(
                    destinationPath = folder.path,
                    folderName = folder.name,
                    title = folder.name,
                )
            )
        }
    }

    fun updateFileRequestDialog(updated: FileRequestDialogState) {
        _uiState.update { it.copy(fileRequestDialog = updated) }
    }

    fun dismissFileRequestDialog() {
        _uiState.update { it.copy(fileRequestDialog = null) }
    }

    fun submitFileRequest() {
        val useCase = createFileRequestUseCase ?: return
        val dialog = _uiState.value.fileRequestDialog ?: return
        if (dialog.isSubmitting) return

        val maxFiles = dialog.maxFilesText.trim().takeIf { it.isNotEmpty() }?.toLongOrNull()
        val maxFileSizeBytes = dialog.maxFileSizeUnit.parseToBytes(dialog.maxFileSizeText)
        val extensions = dialog.allowedExtensionsText
            .split(',', ';', ' ')
            .map { it.trim().trimStart('.').lowercase() }
            .filter { it.isNotEmpty() }
            .distinct()

        _uiState.update { it.copy(fileRequestDialog = dialog.copy(isSubmitting = true, error = null)) }
        viewModelScope.launch {
            useCase(
                fr.passerelle.client.core.domain.model.CreateFileRequestParams(
                    destinationPath = dialog.destinationPath,
                    title = dialog.title,
                    description = dialog.description.takeIf { it.isNotBlank() },
                    customSlug = dialog.customSlug.takeIf { it.isNotBlank() },
                    password = dialog.password.takeIf { it.isNotEmpty() },
                    expiresInSeconds = dialog.expiryPreset.seconds,
                    maxFiles = maxFiles,
                    maxFileSizeBytes = maxFileSizeBytes,
                    allowedExtensions = extensions,
                )
            ).onSuccess { created ->
                _uiState.update {
                    it.copy(
                        fileRequestDialog = null,
                        createdFileRequestUrl = created.publicUrl,
                    )
                }
                _events.emit(FilesEvent.ShowMessage(FilesEvent.ShowMessage.MessageType.REQUEST_CREATED))
            }.onError { err ->
                _uiState.update {
                    it.copy(
                        fileRequestDialog = dialog.copy(
                            isSubmitting = false,
                            error = err.toFilesUiError(),
                        )
                    )
                }
            }
        }
    }

    fun dismissCreatedFileRequestUrl() {
        _uiState.update { it.copy(createdFileRequestUrl = null) }
    }
}

internal const val MAX_INLINE_IMAGE_PREVIEW_BYTES: Long = 20L * 1024L * 1024L
