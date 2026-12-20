package fr.passerelle.client.feature.shares.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.passerelle.client.core.designsystem.component.PasserelleCollapsibleSection
import fr.passerelle.client.core.designsystem.component.PasserelleFilterPill
import fr.passerelle.client.core.designsystem.component.PasserellePullToRefreshBox
import fr.passerelle.client.core.designsystem.component.PasserelleSearchBar
import fr.passerelle.client.core.designsystem.component.PasserelleStatusPill
import fr.passerelle.client.core.designsystem.component.PasserelleStatusTone
import fr.passerelle.client.core.designsystem.component.PasserelleToolbarButton
import fr.passerelle.client.core.designsystem.component.SvgQrCodeView
import fr.passerelle.client.core.designsystem.component.rememberCollapsibleHeaderState
import fr.passerelle.client.core.designsystem.error.resolveMessage
import fr.passerelle.client.core.designsystem.resources.Res
import fr.passerelle.client.core.designsystem.resources.action_cancel
import fr.passerelle.client.core.designsystem.resources.action_close
import fr.passerelle.client.core.designsystem.resources.action_delete
import fr.passerelle.client.core.designsystem.resources.action_refresh
import fr.passerelle.client.core.designsystem.resources.action_retry
import fr.passerelle.client.core.designsystem.resources.files_clear_search
import fr.passerelle.client.core.designsystem.resources.requests_empty
import fr.passerelle.client.core.designsystem.resources.shares_active_count
import fr.passerelle.client.core.designsystem.resources.shares_active_count_single
import fr.passerelle.client.core.designsystem.resources.shares_delete_confirm_title
import fr.passerelle.client.core.designsystem.resources.shares_empty
import fr.passerelle.client.core.designsystem.resources.shares_filter_active
import fr.passerelle.client.core.designsystem.resources.shares_filter_all
import fr.passerelle.client.core.designsystem.resources.shares_filter_inactive
import fr.passerelle.client.core.designsystem.resources.shares_qr_title
import fr.passerelle.client.core.designsystem.resources.shares_search_placeholder
import fr.passerelle.client.core.designsystem.resources.shares_subtitle
import fr.passerelle.client.core.designsystem.resources.shares_tab_requests
import fr.passerelle.client.core.designsystem.resources.shares_tab_shares
import fr.passerelle.client.core.designsystem.resources.shares_title
import fr.passerelle.client.core.designsystem.resources.snackbar_link_copied
import fr.passerelle.client.core.designsystem.resources.snackbar_request_deleted
import fr.passerelle.client.core.designsystem.resources.snackbar_request_updated
import fr.passerelle.client.core.designsystem.resources.snackbar_share_created
import fr.passerelle.client.core.designsystem.resources.snackbar_share_deleted
import fr.passerelle.client.core.designsystem.resources.snackbar_share_updated
import fr.passerelle.client.core.designsystem.theme.Spacing
import fr.passerelle.client.core.domain.model.EncryptionMode
import fr.passerelle.client.core.domain.model.FileRequest
import fr.passerelle.client.core.domain.model.ShareLink
import fr.passerelle.client.core.platform.PickedFile
import fr.passerelle.client.feature.shares.presentation.EditFileRequestDialogState
import fr.passerelle.client.feature.shares.presentation.IncomingSharePayload
import fr.passerelle.client.feature.shares.presentation.ShareFilter
import fr.passerelle.client.feature.shares.presentation.SharesEvent
import fr.passerelle.client.feature.shares.presentation.SharesTab
import fr.passerelle.client.feature.shares.presentation.SharesUiState
import fr.passerelle.client.feature.shares.presentation.SharesViewModel
import org.jetbrains.compose.resources.stringResource

@Composable
fun SharesRoute(
    viewModel: SharesViewModel,
    incomingShare: IncomingSharePayload? = null,
    onIncomingShareConsumed: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val copiedMsg = stringResource(Res.string.snackbar_link_copied)
    val createdMsg = stringResource(Res.string.snackbar_share_created)
    val updatedMsg = stringResource(Res.string.snackbar_share_updated)
    val deletedMsg = stringResource(Res.string.snackbar_share_deleted)
    val reqUpdatedMsg = stringResource(Res.string.snackbar_request_updated)
    val reqDeletedMsg = stringResource(Res.string.snackbar_request_deleted)

    LaunchedEffect(incomingShare) {
        if (incomingShare != null) {
            viewModel.onIncomingShare(incomingShare)
            onIncomingShareConsumed()
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is SharesEvent.ShowMessage -> {
                    val msg = when (event.type) {
                        SharesEvent.ShowMessage.MessageType.LINK_COPIED -> copiedMsg
                        SharesEvent.ShowMessage.MessageType.SHARE_CREATED -> createdMsg
                        SharesEvent.ShowMessage.MessageType.SHARE_UPDATED -> updatedMsg
                        SharesEvent.ShowMessage.MessageType.SHARE_DELETED -> deletedMsg
                        SharesEvent.ShowMessage.MessageType.REQUEST_UPDATED -> reqUpdatedMsg
                        SharesEvent.ShowMessage.MessageType.REQUEST_DELETED -> reqDeletedMsg
                    }
                    snackbarHostState.showSnackbar(msg)
                }
            }
        }
    }

    SharesScreenContent(
        uiState = uiState,
        snackbarHostState = snackbarHostState,
        onRefresh = {
            if (uiState.activeTab == SharesTab.REQUESTS) viewModel.loadFileRequests() else viewModel.loadShares()
        },
        onTabSelected = viewModel::onTabSelected,
        onFilterChanged = viewModel::onFilterChanged,
        onSearchQueryChanged = viewModel::onSearchQueryChanged,
        onCopyLink = viewModel::copyLink,
        onShareLink = viewModel::shareLink,
        onOpenQr = viewModel::openQrModal,
        onDismissQr = viewModel::dismissQrModal,
        onOpenEdit = viewModel::openEditDialog,
        onDismissEdit = viewModel::dismissEditDialog,
        onEditRevokedChanged = viewModel::onEditRevokedChanged,
        onEditMaxDownloadsChanged = viewModel::onEditMaxDownloadsChanged,
        onEditClearMaxDownloadsChanged = viewModel::onEditClearMaxDownloadsChanged,
        onEditClearExpirationChanged = viewModel::onEditClearExpirationChanged,
        onEditNewPasswordChanged = viewModel::onEditNewPasswordChanged,
        onEditClearPasswordChanged = viewModel::onEditClearPasswordChanged,
        onEditAllowFolderBrowseChanged = viewModel::onEditAllowFolderBrowseChanged,
        onSubmitEdit = viewModel::submitEdit,
        onRequestDelete = viewModel::requestDelete,
        onDismissDelete = viewModel::dismissDelete,
        onConfirmDelete = viewModel::confirmDelete,
        onCopyRequestLink = viewModel::copyRequestLink,
        onShareRequestLink = viewModel::shareRequestLink,
        onOpenRequestQr = viewModel::openRequestQrModal,
        onOpenEditRequest = viewModel::openEditRequestDialog,
        onUpdateEditRequest = viewModel::updateEditRequestDialog,
        onDismissEditRequest = viewModel::dismissEditRequestDialog,
        onSubmitEditRequest = viewModel::submitEditRequest,
        onRequestDeleteFileRequest = viewModel::requestDeleteFileRequest,
        onDismissDeleteFileRequest = viewModel::dismissDeleteFileRequest,
        onConfirmDeleteFileRequest = viewModel::confirmDeleteFileRequest,
        onOpenCreateTextDialog = viewModel::openCreateTextDialog,
        onDismissCreateTextDialog = viewModel::dismissCreateTextDialog,
        onUpdateTextContent = viewModel::updateTextContent,
        onUpdateTextTitle = viewModel::updateTextTitle,
        onUpdateTextMarkdown = viewModel::updateTextMarkdown,
        onUpdateTextEncrypted = viewModel::updateTextEncrypted,
        onUpdateTextEncryptionMode = viewModel::updateTextEncryptionMode,
        onUpdateTextPassphrase = viewModel::updateTextPassphrase,
        onUpdateTextBurnAfterReading = viewModel::updateTextBurnAfterReading,
        onUpdateTextCustomSlug = viewModel::updateTextCustomSlug,
        onUpdateTextPassword = viewModel::updateTextPassword,
        onSubmitTextShare = viewModel::createTextShare,
        onOpenUploadFileDialog = viewModel::openUploadFileDialog,
        onDismissUploadFileDialog = viewModel::dismissUploadFileDialog,
        onUpdateUploadFile = viewModel::updateUploadFile,
        onUpdateUploadCustomSlug = viewModel::updateUploadCustomSlug,
        onUpdateUploadPassword = viewModel::updateUploadPassword,
        onSubmitUploadFile = viewModel::uploadAndShareFile,
        onDismissCreatedSecret = viewModel::dismissCreatedSecretDialog,
        onCopyCreatedSecret = viewModel::copyCreatedSecretUrl,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SharesScreenContent(
    uiState: SharesUiState,
    snackbarHostState: SnackbarHostState,
    onRefresh: () -> Unit,
    onTabSelected: (SharesTab) -> Unit = {},
    onFilterChanged: (ShareFilter) -> Unit,
    onSearchQueryChanged: (String) -> Unit,
    onCopyLink: (ShareLink) -> Unit,
    onShareLink: (ShareLink) -> Unit,
    onOpenQr: (ShareLink) -> Unit,
    onDismissQr: () -> Unit,
    onOpenEdit: (ShareLink) -> Unit,
    onDismissEdit: () -> Unit,
    onEditRevokedChanged: (Boolean) -> Unit,
    onEditMaxDownloadsChanged: (String) -> Unit,
    onEditClearMaxDownloadsChanged: (Boolean) -> Unit,
    onEditClearExpirationChanged: (Boolean) -> Unit,
    onEditNewPasswordChanged: (String) -> Unit,
    onEditClearPasswordChanged: (Boolean) -> Unit,
    onEditAllowFolderBrowseChanged: (Boolean) -> Unit = {},
    onSubmitEdit: () -> Unit,
    onRequestDelete: (ShareLink) -> Unit,
    onDismissDelete: () -> Unit,
    onConfirmDelete: () -> Unit,
    onCopyRequestLink: (FileRequest) -> Unit = {},
    onShareRequestLink: (FileRequest) -> Unit = {},
    onOpenRequestQr: (FileRequest) -> Unit = {},
    onOpenEditRequest: (FileRequest) -> Unit = {},
    onUpdateEditRequest: (EditFileRequestDialogState) -> Unit = {},
    onDismissEditRequest: () -> Unit = {},
    onSubmitEditRequest: () -> Unit = {},
    onRequestDeleteFileRequest: (FileRequest) -> Unit = {},
    onDismissDeleteFileRequest: () -> Unit = {},
    onConfirmDeleteFileRequest: () -> Unit = {},
    onOpenCreateTextDialog: () -> Unit,
    onDismissCreateTextDialog: () -> Unit,
    onUpdateTextContent: (String) -> Unit,
    onUpdateTextTitle: (String) -> Unit,
    onUpdateTextMarkdown: (Boolean) -> Unit,
    onUpdateTextEncrypted: (Boolean) -> Unit,
    onUpdateTextEncryptionMode: (EncryptionMode) -> Unit,
    onUpdateTextPassphrase: (String) -> Unit,
    onUpdateTextBurnAfterReading: (Boolean) -> Unit,
    onUpdateTextCustomSlug: (String) -> Unit,
    onUpdateTextPassword: (String) -> Unit,
    onSubmitTextShare: () -> Unit,
    onOpenUploadFileDialog: () -> Unit,
    onDismissUploadFileDialog: () -> Unit,
    onUpdateUploadFile: (PickedFile?) -> Unit,
    onUpdateUploadCustomSlug: (String) -> Unit,
    onUpdateUploadPassword: (String) -> Unit,
    onSubmitUploadFile: () -> Unit,
    onDismissCreatedSecret: () -> Unit,
    onCopyCreatedSecret: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val totalCount = uiState.allShares.size
    val activeCount = remember(uiState.allShares) { uiState.allShares.count { it.isActive } }
    val activeRequestsCount = remember(uiState.fileRequests) { uiState.fileRequests.count { it.isActive } }
    val inactiveCount = totalCount - activeCount
    val gridState = rememberLazyGridState()
    val requestsGridState = rememberLazyGridState()
    val collapsibleHeaderState = rememberCollapsibleHeaderState(
        canCollapse = {
            val activeGrid = if (uiState.activeTab == SharesTab.REQUESTS) requestsGridState else gridState
            uiState.searchQuery.isBlank() &&
                (activeGrid.canScrollForward || activeGrid.canScrollBackward)
        },
    )
    var showFabMenu by remember { mutableStateOf(false) }

    LaunchedEffect(uiState.searchQuery.isNotBlank()) {
        if (uiState.searchQuery.isNotBlank()) {
            collapsibleHeaderState.expand()
        }
    }

    LaunchedEffect(uiState.activeTab) {
        collapsibleHeaderState.expand()
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.surface,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            Box {
                FloatingActionButton(
                    onClick = { showFabMenu = true },
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ) {
                    Icon(imageVector = Icons.Default.Add, contentDescription = "Créer un partage")
                }
                DropdownMenu(
                    expanded = showFabMenu,
                    onDismissRequest = { showFabMenu = false },
                ) {
                    DropdownMenuItem(
                        text = { Text("Partager un texte") },
                        onClick = {
                            showFabMenu = false
                            onOpenCreateTextDialog()
                        },
                        leadingIcon = { Icon(imageVector = Icons.AutoMirrored.Filled.InsertDriveFile, contentDescription = null) },
                    )
                    DropdownMenuItem(
                        text = { Text("Uploader un fichier") },
                        onClick = {
                            showFabMenu = false
                            onOpenUploadFileDialog()
                        },
                        leadingIcon = { Icon(imageVector = Icons.Default.Cloud, contentDescription = null) },
                    )
                }
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .nestedScroll(collapsibleHeaderState.nestedScrollConnection),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = Spacing.md,
                        end = Spacing.md,
                        top = Spacing.sm + Spacing.xs,
                        bottom = Spacing.xs,
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                Text(
                    text = stringResource(Res.string.shares_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                val badgeCount = if (uiState.activeTab == SharesTab.REQUESTS) activeRequestsCount else activeCount
                val activeBadgeLabel = if (badgeCount == 1) {
                    stringResource(Res.string.shares_active_count_single)
                } else {
                    stringResource(Res.string.shares_active_count, badgeCount)
                }
                PasserelleStatusPill(
                    label = activeBadgeLabel,
                    tone = PasserelleStatusTone.PRIMARY,
                )
            }

            SingleChoiceSegmentedButtonRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.md, vertical = Spacing.xs),
            ) {
                SegmentedButton(
                    selected = uiState.activeTab == SharesTab.SHARES,
                    onClick = { onTabSelected(SharesTab.SHARES) },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                ) {
                    Text(stringResource(Res.string.shares_tab_shares))
                }
                SegmentedButton(
                    selected = uiState.activeTab == SharesTab.REQUESTS,
                    onClick = { onTabSelected(SharesTab.REQUESTS) },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                ) {
                    Text(stringResource(Res.string.shares_tab_requests))
                }
            }

            PasserelleCollapsibleSection(state = collapsibleHeaderState) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = Spacing.md,
                            end = Spacing.md,
                            bottom = Spacing.sm + Spacing.xs,
                        ),
                    verticalArrangement = Arrangement.spacedBy(Spacing.sm + Spacing.xs),
                ) {
                    Text(
                        text = stringResource(Res.string.shares_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                    ) {
                        PasserelleSearchBar(
                            query = uiState.searchQuery,
                            onQueryChange = onSearchQueryChanged,
                            placeholder = stringResource(Res.string.shares_search_placeholder),
                            clearContentDescription = stringResource(Res.string.files_clear_search),
                            modifier = Modifier.weight(1f),
                        )
                        PasserelleToolbarButton(
                            tooltipText = stringResource(Res.string.action_refresh),
                            icon = Icons.Default.Refresh,
                            onClick = onRefresh,
                        )
                    }

                    if (uiState.activeTab == SharesTab.SHARES) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                        ) {
                            PasserelleFilterPill(
                                label = stringResource(Res.string.shares_filter_all),
                                selected = uiState.filter == ShareFilter.ALL,
                                count = totalCount,
                                showCheckOnSelected = true,
                                onClick = { onFilterChanged(ShareFilter.ALL) },
                            )
                            PasserelleFilterPill(
                                label = stringResource(Res.string.shares_filter_active),
                                selected = uiState.filter == ShareFilter.ACTIVE,
                                count = activeCount,
                                showCheckOnSelected = true,
                                onClick = { onFilterChanged(ShareFilter.ACTIVE) },
                            )
                            PasserelleFilterPill(
                                label = stringResource(Res.string.shares_filter_inactive),
                                selected = uiState.filter == ShareFilter.INACTIVE,
                                count = inactiveCount,
                                showCheckOnSelected = true,
                                onClick = { onFilterChanged(ShareFilter.INACTIVE) },
                            )
                        }
                    }
                }
            }

            if (uiState.isLoading || uiState.isLoadingRequests) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            PasserellePullToRefreshBox(
                isRefreshing = uiState.isLoading || uiState.isLoadingRequests,
                onRefresh = onRefresh,
                modifier = Modifier.weight(1f).fillMaxWidth(),
            ) {
                if (uiState.activeTab == SharesTab.REQUESTS) {
                    val q = uiState.searchQuery.trim()
                    val filteredRequests = remember(uiState.fileRequests, q) {
                        if (q.isEmpty()) {
                            uiState.fileRequests
                        } else {
                            uiState.fileRequests.filter {
                                it.title.contains(q, ignoreCase = true) ||
                                    it.slug.contains(q, ignoreCase = true) ||
                                    it.destinationPath.contains(q, ignoreCase = true)
                            }
                        }
                    }
                    when {
                        uiState.requestsError != null && filteredRequests.isEmpty() -> {
                            Column(
                                modifier = Modifier.align(Alignment.Center).padding(Spacing.lg),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(Spacing.md),
                            ) {
                                Text(
                                    text = uiState.requestsError.resolveMessage(),
                                    color = MaterialTheme.colorScheme.error,
                                )
                                FilledTonalButton(onClick = onRefresh) {
                                    Text(stringResource(Res.string.action_retry))
                                }
                            }
                        }
                        !uiState.isLoadingRequests && filteredRequests.isEmpty() -> {
                            Text(
                                text = stringResource(Res.string.requests_empty),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.align(Alignment.Center).padding(Spacing.lg),
                            )
                        }
                        else -> {
                            LazyVerticalGrid(
                                state = requestsGridState,
                                columns = GridCells.Adaptive(minSize = 340.dp),
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(Spacing.md),
                                horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                                verticalArrangement = Arrangement.spacedBy(Spacing.md),
                            ) {
                                items(filteredRequests, key = { it.id }) { req ->
                                    FileRequestCard(
                                        request = req,
                                        onCopyLink = { onCopyRequestLink(req) },
                                        onShareLink = { onShareRequestLink(req) },
                                        onOpenQr = { onOpenRequestQr(req) },
                                        onEdit = { onOpenEditRequest(req) },
                                        onDelete = { onRequestDeleteFileRequest(req) },
                                    )
                                }
                            }
                        }
                    }
                } else {
                    when {
                        uiState.error != null && uiState.filteredShares.isEmpty() -> {
                            Column(
                                modifier = Modifier.align(Alignment.Center).padding(Spacing.lg),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(Spacing.md),
                            ) {
                                Text(
                                    text = uiState.error.resolveMessage(),
                                    color = MaterialTheme.colorScheme.error,
                                )
                                FilledTonalButton(onClick = onRefresh) {
                                    Text(stringResource(Res.string.action_retry))
                                }
                            }
                        }
                        !uiState.isLoading && uiState.filteredShares.isEmpty() -> {
                            Text(
                                text = stringResource(Res.string.shares_empty),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.align(Alignment.Center).padding(Spacing.lg),
                            )
                        }
                        else -> {
                            LazyVerticalGrid(
                                state = gridState,
                                columns = GridCells.Adaptive(minSize = 340.dp),
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(Spacing.md),
                                horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                                verticalArrangement = Arrangement.spacedBy(Spacing.md),
                            ) {
                                items(uiState.filteredShares, key = { it.id }) { share ->
                                    ShareCard(
                                        share = share,
                                        onCopyLink = { onCopyLink(share) },
                                        onShareLink = { onShareLink(share) },
                                        onOpenQr = { onOpenQr(share) },
                                        onEdit = { onOpenEdit(share) },
                                        onDelete = { onRequestDelete(share) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (uiState.showCreateTextDialog) {
        CreateTextShareDialog(
            state = uiState,
            onDismiss = onDismissCreateTextDialog,
            onContentChanged = onUpdateTextContent,
            onTitleChanged = onUpdateTextTitle,
            onMarkdownChanged = onUpdateTextMarkdown,
            onEncryptedChanged = onUpdateTextEncrypted,
            onEncryptionModeChanged = onUpdateTextEncryptionMode,
            onPassphraseChanged = onUpdateTextPassphrase,
            onBurnAfterReadingChanged = onUpdateTextBurnAfterReading,
            onCustomSlugChanged = onUpdateTextCustomSlug,
            onPasswordChanged = onUpdateTextPassword,
            onSubmit = onSubmitTextShare,
        )
    }

    if (uiState.showUploadFileDialog) {
        UploadFileShareDialog(
            state = uiState,
            onDismiss = onDismissUploadFileDialog,
            onFilePicked = onUpdateUploadFile,
            onCustomSlugChanged = onUpdateUploadCustomSlug,
            onPasswordChanged = onUpdateUploadPassword,
            onSubmit = onSubmitUploadFile,
        )
    }

    uiState.createdSecretUrl?.let { secretUrl ->
        CreatedSecretDialog(
            secretUrl = secretUrl,
            onCopy = { onCopyCreatedSecret(secretUrl) },
            onDismiss = onDismissCreatedSecret,
        )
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
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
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

    uiState.editingShare?.let { edit ->
        EditShareDialog(
            state = edit,
            onDismiss = onDismissEdit,
            onRevokedChanged = onEditRevokedChanged,
            onMaxDownloadsChanged = onEditMaxDownloadsChanged,
            onClearMaxDownloadsChanged = onEditClearMaxDownloadsChanged,
            onClearExpirationChanged = onEditClearExpirationChanged,
            onNewPasswordChanged = onEditNewPasswordChanged,
            onClearPasswordChanged = onEditClearPasswordChanged,
            onAllowFolderBrowseChanged = onEditAllowFolderBrowseChanged,
            onSubmit = onSubmitEdit,
        )
    }

    uiState.deletingShare?.let { deleting ->
        AlertDialog(
            onDismissRequest = onDismissDelete,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            title = { Text(stringResource(Res.string.shares_delete_confirm_title)) },
            text = { Text(stringResource(Res.string.shares_delete_confirm_title)) },
            confirmButton = {
                Button(
                    onClick = onConfirmDelete,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) {
                    Text(stringResource(Res.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissDelete) {
                    Text(stringResource(Res.string.action_cancel))
                }
            },
        )
    }

    uiState.editingRequest?.let { editReq ->
        EditFileRequestDialog(
            state = editReq,
            onDismiss = onDismissEditRequest,
            onUpdate = onUpdateEditRequest,
            onSubmit = onSubmitEditRequest,
        )
    }

    uiState.deletingRequest?.let {
        DeleteFileRequestDialog(
            onConfirm = onConfirmDeleteFileRequest,
            onDismiss = onDismissDeleteFileRequest,
        )
    }
}
