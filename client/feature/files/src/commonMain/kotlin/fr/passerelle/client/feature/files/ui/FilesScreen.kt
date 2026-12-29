package fr.passerelle.client.feature.files.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.passerelle.client.core.designsystem.component.PasserellePullToRefreshBox
import fr.passerelle.client.core.designsystem.component.PlatformBackHandler
import fr.passerelle.client.core.designsystem.component.SvgQrCodeView
import fr.passerelle.client.core.designsystem.component.rememberCollapsibleHeaderState
import fr.passerelle.client.core.designsystem.error.resolveMessage
import fr.passerelle.client.core.designsystem.resources.Res
import fr.passerelle.client.core.designsystem.resources.action_close
import fr.passerelle.client.core.designsystem.resources.action_retry
import fr.passerelle.client.core.designsystem.resources.files_empty_folder
import fr.passerelle.client.core.designsystem.resources.files_empty_search
import fr.passerelle.client.core.designsystem.resources.files_select_hint
import fr.passerelle.client.core.designsystem.resources.shares_qr_title
import fr.passerelle.client.core.designsystem.resources.snackbar_file_renamed
import fr.passerelle.client.core.designsystem.resources.snackbar_file_renamed_shares_updated
import fr.passerelle.client.core.designsystem.resources.snackbar_file_saved
import fr.passerelle.client.core.designsystem.resources.snackbar_collection_created
import fr.passerelle.client.core.designsystem.resources.snackbar_files_copied_plural
import fr.passerelle.client.core.designsystem.resources.snackbar_files_copied_single
import fr.passerelle.client.core.designsystem.resources.snackbar_files_deleted_plural
import fr.passerelle.client.core.designsystem.resources.snackbar_files_deleted_shares_revoked
import fr.passerelle.client.core.designsystem.resources.snackbar_files_deleted_single
import fr.passerelle.client.core.designsystem.resources.snackbar_files_moved_plural
import fr.passerelle.client.core.designsystem.resources.snackbar_files_moved_shares_updated
import fr.passerelle.client.core.designsystem.resources.snackbar_files_moved_single
import fr.passerelle.client.core.designsystem.resources.snackbar_files_uploaded_plural
import fr.passerelle.client.core.designsystem.resources.snackbar_files_uploaded_single
import fr.passerelle.client.core.designsystem.resources.snackbar_folder_created
import fr.passerelle.client.core.designsystem.resources.snackbar_link_copied
import fr.passerelle.client.core.designsystem.resources.snackbar_share_created
import fr.passerelle.client.core.designsystem.resources.upload_drop_hint
import fr.passerelle.client.core.designsystem.resources.snackbar_request_created
import fr.passerelle.client.core.designsystem.resources.upload_progress_label
import fr.passerelle.client.core.designsystem.theme.Spacing
import fr.passerelle.client.core.domain.model.Breadcrumb
import fr.passerelle.client.core.domain.model.FileCategory
import fr.passerelle.client.core.domain.model.FileItem
import fr.passerelle.client.core.domain.model.ShareLink
import fr.passerelle.client.core.domain.model.SortOption
import fr.passerelle.client.core.platform.platformFileDropTarget
import fr.passerelle.client.core.platform.rememberMultiFilePickerLauncher
import fr.passerelle.client.feature.files.presentation.ExpiryPreset
import fr.passerelle.client.feature.files.presentation.FilesEvent
import fr.passerelle.client.feature.files.presentation.FilesUiState
import fr.passerelle.client.feature.files.presentation.FilesViewMode
import fr.passerelle.client.feature.files.presentation.FilesViewModel
import fr.passerelle.client.feature.files.presentation.QuotaPreset
import fr.passerelle.client.feature.files.presentation.isEditableTextFile
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilesRoute(
    viewModel: FilesViewModel,
    onOpenExternalUrl: (String) -> Unit,
    onOpenDirectory: (String) -> Unit = { viewModel.loadDirectory(it) },
    onNavigateToBreadcrumb: (Breadcrumb) -> Unit = { viewModel.loadDirectory(it.path) },
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is FilesEvent.ShowMessage -> {
                    val msg = when (event.type) {
                        FilesEvent.ShowMessage.MessageType.LINK_COPIED ->
                            getString(Res.string.snackbar_link_copied)
                        FilesEvent.ShowMessage.MessageType.SHARE_CREATED ->
                            getString(Res.string.snackbar_share_created)
                        FilesEvent.ShowMessage.MessageType.FILE_RENAMED ->
                            if (event.secondaryCount > 0) {
                                getString(Res.string.snackbar_file_renamed_shares_updated, event.secondaryCount)
                            } else {
                                getString(Res.string.snackbar_file_renamed)
                            }
                        FilesEvent.ShowMessage.MessageType.FILES_DELETED ->
                            when {
                                event.secondaryCount > 0 ->
                                    getString(
                                        Res.string.snackbar_files_deleted_shares_revoked,
                                        event.count,
                                        event.secondaryCount,
                                    )
                                event.count == 1 -> getString(Res.string.snackbar_files_deleted_single)
                                else -> getString(Res.string.snackbar_files_deleted_plural, event.count)
                            }
                        FilesEvent.ShowMessage.MessageType.FILES_COPIED ->
                            if (event.count == 1) {
                                getString(Res.string.snackbar_files_copied_single)
                            } else {
                                getString(Res.string.snackbar_files_copied_plural, event.count)
                            }
                        FilesEvent.ShowMessage.MessageType.FILES_MOVED ->
                            when {
                                event.secondaryCount > 0 ->
                                    getString(
                                        Res.string.snackbar_files_moved_shares_updated,
                                        event.count,
                                        event.secondaryCount,
                                    )
                                event.count == 1 -> getString(Res.string.snackbar_files_moved_single)
                                else -> getString(Res.string.snackbar_files_moved_plural, event.count)
                            }
                        FilesEvent.ShowMessage.MessageType.FOLDER_CREATED ->
                            getString(Res.string.snackbar_folder_created)
                        FilesEvent.ShowMessage.MessageType.FILES_UPLOADED ->
                            if (event.count == 1) {
                                getString(Res.string.snackbar_files_uploaded_single)
                            } else {
                                getString(Res.string.snackbar_files_uploaded_plural, event.count)
                            }
                        FilesEvent.ShowMessage.MessageType.FILE_SAVED ->
                            getString(Res.string.snackbar_file_saved)
                        FilesEvent.ShowMessage.MessageType.COLLECTION_CREATED ->
                            getString(fr.passerelle.client.core.designsystem.resources.Res.string.snackbar_collection_created)
                        FilesEvent.ShowMessage.MessageType.REQUEST_CREATED ->
                            getString(fr.passerelle.client.core.designsystem.resources.Res.string.snackbar_request_created)
                    }
                    snackbarHostState.showSnackbar(msg)
                }
                is FilesEvent.OpenUrl -> onOpenExternalUrl(event.url)
            }
        }
    }

    val multiFilePicker = rememberMultiFilePickerLauncher(
        onFilesPicked = { files -> viewModel.uploadFiles(files) },
    )

    FilesScreenContent(
        uiState = uiState,
        snackbarHostState = snackbarHostState,
        onNavigateBack = { viewModel.dismissLocalBackOverlay() },
        onBreadcrumbClick = { breadcrumb ->
            if (uiState.isSelectionMode) {
                viewModel.clearSelection()
            }
            if (breadcrumb.path == uiState.currentPath) {
                if (uiState.isSearchActive) {
                    viewModel.onClearSearch()
                }
            } else {
                onNavigateToBreadcrumb(breadcrumb)
            }
        },
        onSearchQueryChanged = viewModel::onSearchQueryChanged,
        onClearSearch = viewModel::onClearSearch,
        onSearchCategorySelected = viewModel::onSearchCategorySelected,
        onToggleSearchScope = viewModel::onToggleSearchScope,
        onOpenParentFolder = { item ->
            val parent = item.path.trim('/').substringBeforeLast('/', missingDelimiterValue = "")
            viewModel.clearSelection()
            viewModel.onDismissSelection()
            onOpenDirectory(parent)
        },
        onSortSelected = viewModel::onSortSelected,
        onToggleViewMode = viewModel::onToggleViewMode,
        onToggleShowHidden = viewModel::onToggleShowHidden,
        onRefresh = { viewModel.refresh(fromPullToRefresh = false) },
        onPullToRefresh = { viewModel.refresh(fromPullToRefresh = true) },
        onItemClick = { item, openDir ->
            if (uiState.isSelectionMode) {
                viewModel.toggleItemSelection(item)
            } else if (item.isDirectory && openDir) {
                onOpenDirectory(item.path)
            } else {
                viewModel.onInspectItem(item)
            }
        },
        onItemLongClick = { item -> viewModel.enterSelectionMode(item) },
        onToggleItemSelection = viewModel::toggleItemSelection,
        onEnterSelectionMode = { viewModel.enterSelectionMode() },
        onSelectAll = viewModel::selectAll,
        onClearSelection = viewModel::clearSelection,
        onInspectItem = viewModel::onInspectItem,
        onQuickShare = viewModel::createQuickShareAndTriggerNativeShare,
        onDismissSelection = viewModel::onDismissSelection,
        onExpiryPresetChanged = viewModel::onExpiryPresetChanged,
        onQuotaPresetChanged = viewModel::onQuotaPresetChanged,
        onCustomQuotaChanged = viewModel::onCustomQuotaChanged,
        onSharePasswordChanged = viewModel::onSharePasswordChanged,
        onCustomSlugChanged = viewModel::onCustomSlugChanged,
        onCreateShare = viewModel::createShare,
        onCopyLink = viewModel::copyLink,
        onShareLink = viewModel::shareLink,
        onOpenQr = viewModel::openQrModal,
        onDismissQr = viewModel::dismissQrModal,
        onDownloadDirect = viewModel::downloadDirect,
        onOpenRename = viewModel::openRenameDialog,
        onRenameNameChanged = viewModel::onRenameNameChanged,
        onConfirmRename = viewModel::confirmRename,
        onDismissRename = viewModel::dismissRenameDialog,
        onOpenDelete = viewModel::openDeleteDialog,
        onConfirmDelete = viewModel::confirmDelete,
        onDismissDelete = viewModel::dismissDeleteDialog,
        onOpenCopy = viewModel::openCopyPicker,
        onOpenMove = viewModel::openMovePicker,
        onNavigatePicker = viewModel::navigateDestinationPicker,
        onNavigatePickerUp = viewModel::navigateDestinationPickerUp,
        onConfirmPicker = viewModel::confirmDestinationPicker,
        onDismissPicker = viewModel::dismissDestinationPicker,
        onConfirmOverwrite = viewModel::confirmOverwrite,
        onDismissOverwrite = viewModel::dismissOverwriteConfirm,
        onOpenCreateFolder = viewModel::openCreateFolderDialog,
        onCreateFolderNameChanged = viewModel::onCreateFolderNameChanged,
        onConfirmCreateFolder = viewModel::confirmCreateFolder,
        onDismissCreateFolder = viewModel::dismissCreateFolderDialog,
        onUploadFilesClick = multiFilePicker,
        onFilesDropped = viewModel::uploadFiles,
        onDragOverChanged = viewModel::onDragOverChanged,
        onOpenEditor = viewModel::openTextEditor,
        onEditorContentChanged = viewModel::onTextEditorContentChanged,
        onEditorViewModeChanged = viewModel::setTextEditorViewMode,
        onSaveEditor = viewModel::saveTextEditor,
        onReloadEditor = viewModel::reloadTextEditor,
        onRequestCloseEditor = viewModel::requestCloseTextEditor,
        onDismissEditorDiscard = viewModel::dismissDiscardTextEditorConfirm,
        onConfirmEditorDiscard = viewModel::forceCloseTextEditor,
        onAllowFolderBrowseChanged = viewModel::onAllowFolderBrowseChanged,
        onOpenCollectionShare = viewModel::openCollectionShareDialog,
        onDismissCollectionShare = viewModel::dismissCollectionShareDialog,
        onCollectionTitleChanged = viewModel::onCollectionTitleChanged,
        onCollectionExpiryChanged = viewModel::onCollectionExpiryChanged,
        onCollectionPasswordChanged = viewModel::onCollectionPasswordChanged,
        onCollectionSlugChanged = viewModel::onCollectionSlugChanged,
        onConfirmCollectionShare = viewModel::confirmCollectionShare,
        onDismissCreatedCollection = viewModel::dismissCreatedCollectionUrl,
        onOpenPreview = viewModel::openFilePreview,
        onDismissPreview = viewModel::dismissFilePreview,
        onOpenInlineInBrowser = viewModel::openItemInlineInBrowser,
        onOpenFileRequest = viewModel::openFileRequestDialog,
        onUpdateFileRequest = viewModel::updateFileRequestDialog,
        onDismissFileRequest = viewModel::dismissFileRequestDialog,
        onConfirmFileRequest = viewModel::submitFileRequest,
        onDismissCreatedFileRequest = viewModel::dismissCreatedFileRequestUrl,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilesScreenContent(
    uiState: FilesUiState,
    snackbarHostState: SnackbarHostState,
    onNavigateBack: () -> Unit,
    onBreadcrumbClick: (Breadcrumb) -> Unit,
    onSearchQueryChanged: (String) -> Unit,
    onClearSearch: () -> Unit,
    onSearchCategorySelected: (FileCategory?) -> Unit = {},
    onToggleSearchScope: () -> Unit = {},
    onOpenParentFolder: (FileItem) -> Unit = {},
    onSortSelected: (SortOption) -> Unit,
    onToggleViewMode: () -> Unit,
    onToggleShowHidden: () -> Unit,
    onRefresh: () -> Unit,
    onPullToRefresh: () -> Unit,
    onItemClick: (FileItem, Boolean) -> Unit,
    onItemLongClick: (FileItem) -> Unit = {},
    onToggleItemSelection: (FileItem) -> Unit = {},
    onEnterSelectionMode: () -> Unit = {},
    onSelectAll: () -> Unit = {},
    onClearSelection: () -> Unit = {},
    onInspectItem: (FileItem) -> Unit,
    onQuickShare: (FileItem) -> Unit,
    onDismissSelection: () -> Unit,
    onExpiryPresetChanged: (ExpiryPreset) -> Unit,
    onQuotaPresetChanged: (QuotaPreset) -> Unit,
    onCustomQuotaChanged: (String) -> Unit,
    onSharePasswordChanged: (String) -> Unit,
    onCustomSlugChanged: (String) -> Unit,
    onCreateShare: () -> Unit,
    onCopyLink: (String) -> Unit,
    onShareLink: (ShareLink) -> Unit,
    onOpenQr: (ShareLink) -> Unit,
    onDismissQr: () -> Unit,
    onDownloadDirect: (FileItem) -> Unit,
    onOpenRename: (FileItem) -> Unit = {},
    onRenameNameChanged: (String) -> Unit = {},
    onConfirmRename: () -> Unit = {},
    onDismissRename: () -> Unit = {},
    onOpenDelete: (List<FileItem>) -> Unit = {},
    onConfirmDelete: () -> Unit = {},
    onDismissDelete: () -> Unit = {},
    onOpenCopy: (List<FileItem>) -> Unit = {},
    onOpenMove: (List<FileItem>) -> Unit = {},
    onNavigatePicker: (String) -> Unit = {},
    onNavigatePickerUp: () -> Unit = {},
    onConfirmPicker: () -> Unit = {},
    onDismissPicker: () -> Unit = {},
    onConfirmOverwrite: () -> Unit = {},
    onDismissOverwrite: () -> Unit = {},
    onOpenCreateFolder: () -> Unit = {},
    onCreateFolderNameChanged: (String) -> Unit = {},
    onConfirmCreateFolder: () -> Unit = {},
    onDismissCreateFolder: () -> Unit = {},
    onUploadFilesClick: () -> Unit = {},
    onFilesDropped: (List<fr.passerelle.client.core.platform.PickedFile>) -> Unit = {},
    onDragOverChanged: (Boolean) -> Unit = {},
    onOpenEditor: (FileItem) -> Unit = {},
    onEditorContentChanged: (String) -> Unit = {},
    onEditorViewModeChanged: (fr.passerelle.client.feature.files.presentation.TextEditorViewMode) -> Unit = {},
    onSaveEditor: (Boolean) -> Unit = {},
    onReloadEditor: () -> Unit = {},
    onRequestCloseEditor: () -> Unit = {},
    onDismissEditorDiscard: () -> Unit = {},
    onConfirmEditorDiscard: () -> Unit = {},
    onAllowFolderBrowseChanged: (Boolean) -> Unit = {},
    onOpenCollectionShare: () -> Unit = {},
    onDismissCollectionShare: () -> Unit = {},
    onCollectionTitleChanged: (String) -> Unit = {},
    onCollectionExpiryChanged: (ExpiryPreset) -> Unit = {},
    onCollectionPasswordChanged: (String) -> Unit = {},
    onCollectionSlugChanged: (String) -> Unit = {},
    onConfirmCollectionShare: () -> Unit = {},
    onDismissCreatedCollection: () -> Unit = {},
    onOpenPreview: (FileItem) -> Unit = {},
    onDismissPreview: () -> Unit = {},
    onOpenInlineInBrowser: (FileItem) -> Unit = {},
    onOpenFileRequest: (FileItem) -> Unit = {},
    onUpdateFileRequest: (fr.passerelle.client.feature.files.presentation.FileRequestDialogState) -> Unit = {},
    onDismissFileRequest: () -> Unit = {},
    onConfirmFileRequest: () -> Unit = {},
    onDismissCreatedFileRequest: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val searchFocusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    var customPanelWidth by rememberSaveable { mutableStateOf<Float?>(null) }
    val listState = rememberLazyListState()
    val gridState = rememberLazyGridState()
    val collapsibleHeaderState = rememberCollapsibleHeaderState(
        canCollapse = {
            if (uiState.isSearchActive || uiState.isSelectionMode) {
                false
            } else if (uiState.viewMode == FilesViewMode.LIST) {
                listState.canScrollForward || listState.canScrollBackward
            } else {
                gridState.canScrollForward || gridState.canScrollBackward
            }
        },
    )

    LaunchedEffect(uiState.isSearchActive, uiState.isSelectionMode, uiState.currentPath) {
        collapsibleHeaderState.expand()
    }

    PlatformBackHandler(
        enabled = uiState.hasLocalBackHandler,
        backDepth = uiState.localBackDepth,
        onBack = onNavigateBack,
    )

    val bottomNavBarInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .platformFileDropTarget(
                enabled = uiState.isCurrentDirectoryWritable && !uiState.isSearchActive && uiState.textEditor == null,
                onDragStateChanged = onDragOverChanged,
                onFilesDropped = onFilesDropped,
            )
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown) {
                    when {
                        (event.isCtrlPressed || event.isMetaPressed) && event.key == Key.K -> {
                            collapsibleHeaderState.expand()
                            searchFocusRequester.requestFocus()
                            true
                        }
                        event.key == Key.Escape -> {
                            when {
                                uiState.overwriteConfirm != null -> {
                                    onDismissOverwrite()
                                    true
                                }
                                uiState.createFolderDialog != null -> {
                                    onDismissCreateFolder()
                                    true
                                }
                                uiState.textEditor != null -> {
                                    onRequestCloseEditor()
                                    true
                                }
                                uiState.renameDialog != null -> {
                                    onDismissRename()
                                    true
                                }
                                uiState.deleteDialog != null -> {
                                    onDismissDelete()
                                    true
                                }
                                uiState.destinationPicker != null -> {
                                    onDismissPicker()
                                    true
                                }
                                uiState.qrSvgForModal != null -> {
                                    onDismissQr()
                                    true
                                }
                                uiState.isSelectionMode -> {
                                    onClearSelection()
                                    true
                                }
                                uiState.isSearchActive -> {
                                    onClearSearch()
                                    focusManager.clearFocus()
                                    true
                                }
                                uiState.selectedItem != null -> {
                                    onDismissSelection()
                                    true
                                }
                                else -> false
                            }
                        }
                        else -> false
                    }
                } else {
                    false
                }
            },
        containerColor = MaterialTheme.colorScheme.surface,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.navigationBarsPadding(),
            )
        },
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            val isExpanded = maxWidth >= 840.dp
            val maxPanelWidth = maxWidth.value * 0.80f
            val defaultPanelWidth = (maxWidth.value * 0.34f).coerceIn(380f, 440f)

            Row(modifier = Modifier.fillMaxSize()) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .nestedScroll(collapsibleHeaderState.nestedScrollConnection),
                ) {
                    FilesHeaderToolbar(
                        uiState = uiState,
                        isExpanded = isExpanded,
                        collapsibleState = collapsibleHeaderState,
                        searchFocusRequester = searchFocusRequester,
                        onBreadcrumbClick = onBreadcrumbClick,
                        onSearchQueryChanged = onSearchQueryChanged,
                        onClearSearch = onClearSearch,
                        onSearchCategorySelected = onSearchCategorySelected,
                        onToggleSearchScope = onToggleSearchScope,
                        onSortSelected = onSortSelected,
                        onToggleViewMode = onToggleViewMode,
                        onToggleShowHidden = onToggleShowHidden,
                        onCreateFolder = onOpenCreateFolder,
                        onUploadFiles = onUploadFilesClick,
                        onEnterSelectionMode = onEnterSelectionMode,
                        onSelectAll = onSelectAll,
                        onClearSelection = onClearSelection,
                        onCopySelected = { onOpenCopy(uiState.selectedEntries) },
                        onMoveSelected = { onOpenMove(uiState.selectedEntries) },
                        onDeleteSelected = { onOpenDelete(uiState.selectedEntries) },
                        onShareSelected = onOpenCollectionShare,
                    )

                    uiState.uploadProgress?.let { progress ->
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = Spacing.md, vertical = Spacing.xs),
                                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                            ) {
                                Text(
                                    text = stringResource(
                                        Res.string.upload_progress_label,
                                        progress.completedFiles.coerceAtLeast(1),
                                        progress.totalFiles,
                                        progress.currentFileName,
                                    ),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (progress.fraction > 0f) {
                                    LinearProgressIndicator(
                                        progress = { progress.fraction },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                } else {
                                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                }
                            }
                        }
                    }

                    if (uiState.isLoadingIndicatorVisible) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }

                    PasserellePullToRefreshBox(
                        isRefreshing = uiState.isPullToRefreshVisible,
                        onRefresh = onPullToRefresh,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                    ) {
                        when {
                            uiState.error != null && uiState.entries.isEmpty() -> {
                                Column(
                                    modifier = Modifier.align(Alignment.Center).padding(Spacing.lg),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(Spacing.md),
                                ) {
                                    Text(
                                        text = uiState.error.resolveMessage(),
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                    FilledTonalButton(onClick = onRefresh) {
                                        Text(stringResource(Res.string.action_retry))
                                    }
                                }
                            }
                            !uiState.isLoading && uiState.entries.isEmpty() -> {
                                val emptyText = if (uiState.isSearchActive) {
                                    stringResource(Res.string.files_empty_search, uiState.searchQuery)
                                } else {
                                    stringResource(Res.string.files_empty_folder)
                                }
                                Text(
                                    text = emptyText,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.align(Alignment.Center).padding(Spacing.lg),
                                )
                            }
                            uiState.viewMode == FilesViewMode.LIST -> {
                                LazyColumn(
                                    state = listState,
                                    modifier = Modifier.fillMaxSize(),
                                    contentPadding = PaddingValues(
                                        start = Spacing.md,
                                        end = Spacing.md,
                                        top = Spacing.xs,
                                        bottom = Spacing.xl + bottomNavBarInset,
                                    ),
                                    verticalArrangement = Arrangement.spacedBy(Spacing.xs + 2.dp),
                                ) {
                                    items(uiState.entries, key = { it.path }) { item ->
                                        FileListRow(
                                            item = item,
                                            thumbnailBytes = uiState.thumbnails[item.path],
                                            isSelected = uiState.selectedItem?.path == item.path,
                                            isSelectionMode = uiState.isSelectionMode,
                                            isMultiSelected = item.path in uiState.selectedPaths,
                                            onClick = { onItemClick(item, true) },
                                            onLongClick = { onItemLongClick(item) },
                                            onToggleSelection = { onToggleItemSelection(item) },
                                            onShareClick = { onInspectItem(item) },
                                            onQuickShareClick = { onQuickShare(item) },
                                            canRename = uiState.canRenameItem(item),
                                            canCopy = uiState.canCopyItem(item),
                                            canMove = uiState.canMoveItem(item),
                                            canDelete = uiState.canDeleteItem(item),
                                            onRenameClick = { onOpenRename(item) },
                                            onCopyClick = { onOpenCopy(listOf(item)) },
                                            onMoveClick = { onOpenMove(listOf(item)) },
                                            onDeleteClick = { onOpenDelete(listOf(item)) },
                                            isSearchActive = uiState.isSearchActive,
                                            searchQuery = uiState.searchQuery,
                                        )
                                    }
                                }
                            }
                            else -> {
                                LazyVerticalGrid(
                                    state = gridState,
                                    columns = GridCells.Adaptive(minSize = 180.dp),
                                    modifier = Modifier.fillMaxSize(),
                                    contentPadding = PaddingValues(
                                        start = Spacing.md,
                                        end = Spacing.md,
                                        top = Spacing.md,
                                        bottom = Spacing.md + bottomNavBarInset,
                                    ),
                                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm + Spacing.xs),
                                    verticalArrangement = Arrangement.spacedBy(Spacing.sm + Spacing.xs),
                                ) {
                                    items(uiState.entries, key = { it.path }) { item ->
                                        FileGridCard(
                                            item = item,
                                            thumbnailBytes = uiState.thumbnails[item.path],
                                            isSelected = uiState.selectedItem?.path == item.path,
                                            isSelectionMode = uiState.isSelectionMode,
                                            isMultiSelected = item.path in uiState.selectedPaths,
                                            onClick = { onItemClick(item, true) },
                                            onLongClick = { onItemLongClick(item) },
                                            onToggleSelection = { onToggleItemSelection(item) },
                                            onShareClick = { onInspectItem(item) },
                                            canRename = uiState.canRenameItem(item),
                                            canCopy = uiState.canCopyItem(item),
                                            canMove = uiState.canMoveItem(item),
                                            canDelete = uiState.canDeleteItem(item),
                                            onRenameClick = { onOpenRename(item) },
                                            onCopyClick = { onOpenCopy(listOf(item)) },
                                            onMoveClick = { onOpenMove(listOf(item)) },
                                            onDeleteClick = { onOpenDelete(listOf(item)) },
                                            isSearchActive = uiState.isSearchActive,
                                            searchQuery = uiState.searchQuery,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (isExpanded) {
                    val effectivePanelWidth = (customPanelWidth ?: defaultPanelWidth).coerceIn(300f, maxPanelWidth)
                    DetailPanelDivider(
                        onDragDelta = { deltaDp ->
                            val current = (customPanelWidth ?: defaultPanelWidth).coerceIn(300f, maxPanelWidth)
                            customPanelWidth = (current - deltaDp).coerceIn(300f, maxPanelWidth)
                        },
                    )
                    Surface(
                        modifier = Modifier
                            .width(effectivePanelWidth.dp)
                            .fillMaxHeight(),
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    ) {
                        val selected = uiState.selectedItem
                        if (selected == null) {
                            Box(
                                modifier = Modifier.fillMaxSize().padding(Spacing.lg),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = stringResource(Res.string.files_select_hint),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        } else {
                            InspectorAndSharePanel(
                                item = selected,
                                thumbnailBytes = uiState.thumbnails[selected.path],
                                existingShares = uiState.selectedItemShares,
                                isLoadingShares = uiState.isLoadingSelectedShares,
                                form = uiState.createShareForm,
                                lastCreatedShare = uiState.lastCreatedShare,
                                onDismiss = onDismissSelection,
                                onDownloadDirect = { onDownloadDirect(selected) },
                                onQuickShare = { onQuickShare(selected) },
                                onExpiryPresetChanged = onExpiryPresetChanged,
                                onQuotaPresetChanged = onQuotaPresetChanged,
                                onCustomQuotaChanged = onCustomQuotaChanged,
                                onSharePasswordChanged = onSharePasswordChanged,
                                onCustomSlugChanged = onCustomSlugChanged,
                                onAllowFolderBrowseChanged = onAllowFolderBrowseChanged,
                                onPreview = { onOpenPreview(selected) },
                                onCreateShare = onCreateShare,
                                onCopyLink = onCopyLink,
                                onShareLink = onShareLink,
                                onOpenQr = onOpenQr,
                                onOpenParentFolder = if (uiState.isSearchActive) {
                                    { onOpenParentFolder(selected) }
                                } else {
                                    null
                                },
                                canRename = uiState.canRenameItem(selected),
                                canCopy = uiState.canCopyItem(selected),
                                canMove = uiState.canMoveItem(selected),
                                canDelete = uiState.canDeleteItem(selected),
                                canEditText = isEditableTextFile(selected),
                                onOpenEditor = { onOpenEditor(selected) },
                                onRename = { onOpenRename(selected) },
                                onCopy = { onOpenCopy(listOf(selected)) },
                                onMove = { onOpenMove(listOf(selected)) },
                                onDelete = { onOpenDelete(listOf(selected)) },
                                onCreateFileRequest = { onOpenFileRequest(selected) },
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .padding(Spacing.md),
                            )
                        }
                    }
                }
            }

            if (!isExpanded && uiState.selectedItem != null) {
                val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
                ModalBottomSheet(
                    onDismissRequest = onDismissSelection,
                    sheetState = sheetState,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                ) {
                    val selected = uiState.selectedItem
                    InspectorAndSharePanel(
                        item = selected,
                        thumbnailBytes = uiState.thumbnails[selected.path],
                        existingShares = uiState.selectedItemShares,
                        isLoadingShares = uiState.isLoadingSelectedShares,
                        form = uiState.createShareForm,
                        lastCreatedShare = uiState.lastCreatedShare,
                        onDismiss = onDismissSelection,
                        onDownloadDirect = { onDownloadDirect(selected) },
                        onQuickShare = { onQuickShare(selected) },
                        onExpiryPresetChanged = onExpiryPresetChanged,
                        onQuotaPresetChanged = onQuotaPresetChanged,
                        onCustomQuotaChanged = onCustomQuotaChanged,
                        onSharePasswordChanged = onSharePasswordChanged,
                        onCustomSlugChanged = onCustomSlugChanged,
                        onAllowFolderBrowseChanged = onAllowFolderBrowseChanged,
                        onPreview = { onOpenPreview(selected) },
                        onCreateShare = onCreateShare,
                        onCopyLink = onCopyLink,
                        onShareLink = onShareLink,
                        onOpenQr = onOpenQr,
                        onOpenParentFolder = if (uiState.isSearchActive) {
                            { onOpenParentFolder(selected) }
                        } else {
                            null
                        },
                        canRename = uiState.canRenameItem(selected),
                        canCopy = uiState.canCopyItem(selected),
                        canMove = uiState.canMoveItem(selected),
                        canDelete = uiState.canDeleteItem(selected),
                        canEditText = isEditableTextFile(selected),
                        onOpenEditor = { onOpenEditor(selected) },
                        onRename = { onOpenRename(selected) },
                        onCopy = { onOpenCopy(listOf(selected)) },
                        onMove = { onOpenMove(listOf(selected)) },
                        onDelete = { onOpenDelete(listOf(selected)) },
                        onCreateFileRequest = { onOpenFileRequest(selected) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .imePadding()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = Spacing.md)
                            .padding(bottom = Spacing.lg),
                    )
                }
            }

            if (uiState.isDragOver) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.88f),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                        Text(
                            text = stringResource(Res.string.upload_drop_hint),
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(Spacing.lg),
                        )
                    }
                }
            }
        }
    }

    uiState.qrSvgForModal?.let { svg ->
        AlertDialog(
            onDismissRequest = onDismissQr,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            title = {
                Text(
                    text = uiState.qrShareTitle ?: stringResource(Res.string.shares_qr_title),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            text = {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    SvgQrCodeView(svgContent = svg)
                }
            },
            confirmButton = {
                TextButton(onClick = onDismissQr) {
                    Text(stringResource(Res.string.action_close))
                }
            },
        )
    }

    uiState.renameDialog?.let { renameState ->
        RenameFileDialog(
            state = renameState,
            onNameChange = onRenameNameChanged,
            onConfirm = onConfirmRename,
            onDismiss = onDismissRename,
        )
    }

    uiState.deleteDialog?.let { deleteState ->
        DeleteConfirmDialog(
            state = deleteState,
            onConfirm = onConfirmDelete,
            onDismiss = onDismissDelete,
        )
    }

    uiState.destinationPicker?.let { pickerState ->
        DestinationPickerDialog(
            state = pickerState,
            onNavigateToDirectory = onNavigatePicker,
            onNavigateUp = onNavigatePickerUp,
            onConfirm = onConfirmPicker,
            onDismiss = onDismissPicker,
        )
    }

    uiState.overwriteConfirm?.let { overwriteState ->
        OverwriteConfirmDialog(
            state = overwriteState,
            onConfirm = onConfirmOverwrite,
            onDismiss = onDismissOverwrite,
        )
    }

    uiState.createFolderDialog?.let { folderState ->
        CreateFolderDialog(
            state = folderState,
            onNameChange = onCreateFolderNameChanged,
            onConfirm = onConfirmCreateFolder,
            onDismiss = onDismissCreateFolder,
        )
    }

    uiState.textEditor?.let { editorState ->
        TextEditorDialog(
            state = editorState,
            onContentChange = onEditorContentChanged,
            onViewModeChange = onEditorViewModeChanged,
            onSave = onSaveEditor,
            onReload = onReloadEditor,
            onRequestClose = onRequestCloseEditor,
            onDismissDiscardConfirm = onDismissEditorDiscard,
            onConfirmDiscard = onConfirmEditorDiscard,
        )
    }

    uiState.collectionShareDialog?.let { colState ->
        CollectionShareDialog(
            state = colState,
            onDismiss = onDismissCollectionShare,
            onTitleChanged = onCollectionTitleChanged,
            onExpiryChanged = onCollectionExpiryChanged,
            onPasswordChanged = onCollectionPasswordChanged,
            onSlugChanged = onCollectionSlugChanged,
            onConfirm = onConfirmCollectionShare,
        )
    }

    uiState.createdCollectionUrl?.let { url ->
        CreatedCollectionDialog(
            url = url,
            onCopy = { onCopyLink(url) },
            onDismiss = onDismissCreatedCollection,
        )
    }

    uiState.filePreviewDialog?.let { previewState ->
        FilePreviewDialog(
            state = previewState,
            onOpenInBrowser = { onOpenInlineInBrowser(previewState.item) },
            onDownload = { onDownloadDirect(previewState.item) },
            onDismiss = onDismissPreview,
        )
    }

    uiState.fileRequestDialog?.let { reqState ->
        CreateFileRequestDialog(
            state = reqState,
            onDismiss = onDismissFileRequest,
            onUpdate = onUpdateFileRequest,
            onConfirm = onConfirmFileRequest,
        )
    }

    uiState.createdFileRequestUrl?.let { url ->
        CreatedFileRequestDialog(
            url = url,
            onCopy = { onCopyLink(url) },
            onDismiss = onDismissCreatedFileRequest,
        )
    }
}
