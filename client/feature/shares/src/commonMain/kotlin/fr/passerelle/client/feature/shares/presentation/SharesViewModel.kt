package fr.passerelle.client.feature.shares.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fr.passerelle.client.core.domain.error.onError
import fr.passerelle.client.core.domain.error.onSuccess
import fr.passerelle.client.core.domain.model.EncryptionMode
import fr.passerelle.client.core.domain.model.ShareLink
import fr.passerelle.client.core.domain.model.UpdateShareParams
import fr.passerelle.client.core.domain.usecase.CreateTextShareUseCase
import fr.passerelle.client.core.domain.usecase.DeleteShareUseCase
import fr.passerelle.client.core.domain.usecase.GetShareQrSvgUseCase
import fr.passerelle.client.core.domain.usecase.GetSharesUseCase
import fr.passerelle.client.core.domain.usecase.ObserveSharesUseCase
import fr.passerelle.client.core.domain.usecase.UpdateShareUseCase
import fr.passerelle.client.core.domain.usecase.UploadAndShareFileUseCase
import fr.passerelle.client.core.platform.PickedFile
import fr.passerelle.client.core.platform.PlatformActions
import fr.passerelle.client.core.platform.TextCryptoProvider
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class SharesViewModel(
    private val observeSharesUseCase: ObserveSharesUseCase,
    private val getSharesUseCase: GetSharesUseCase,
    private val updateShareUseCase: UpdateShareUseCase,
    private val deleteShareUseCase: DeleteShareUseCase,
    private val getShareQrSvgUseCase: GetShareQrSvgUseCase,
    private val createTextShareUseCase: CreateTextShareUseCase,
    private val uploadAndShareFileUseCase: UploadAndShareFileUseCase,
    private val textCryptoProvider: TextCryptoProvider,
    private val platformActions: PlatformActions,
    private val observeFileRequestsUseCase: fr.passerelle.client.core.domain.usecase.ObserveFileRequestsUseCase? = null,
    private val refreshFileRequestsUseCase: fr.passerelle.client.core.domain.usecase.RefreshFileRequestsUseCase? = null,
    private val updateFileRequestUseCase: fr.passerelle.client.core.domain.usecase.UpdateFileRequestUseCase? = null,
    private val deleteFileRequestUseCase: fr.passerelle.client.core.domain.usecase.DeleteFileRequestUseCase? = null,
    private val getFileRequestQrSvgUseCase: fr.passerelle.client.core.domain.usecase.GetFileRequestQrSvgUseCase? = null,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SharesUiState())
    val uiState: StateFlow<SharesUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<SharesEvent>(replay = 0, extraBufferCapacity = 16)
    val events: SharedFlow<SharesEvent> = _events.asSharedFlow()

    private var loadJob: Job? = null
    private var loadRequestsJob: Job? = null
    private var isPullRefreshingShares: Boolean = false
    private var isPullRefreshingRequests: Boolean = false

    init {
        viewModelScope.launch {
            observeSharesUseCase().collect { shares ->
                _uiState.update { state ->
                    state.copy(
                        allShares = shares,
                        filteredShares = applyFilter(shares, state.filter, state.searchQuery),
                    )
                }
            }
        }
        observeFileRequestsUseCase?.let { observe ->
            viewModelScope.launch {
                observe().collect { requests ->
                    _uiState.update { it.copy(fileRequests = requests) }
                }
            }
        }
        loadShares()
        if (refreshFileRequestsUseCase != null) {
            loadFileRequests()
        }
    }

    fun refresh(fromPullToRefresh: Boolean = false) {
        if (_uiState.value.activeTab == SharesTab.REQUESTS) {
            loadFileRequests(fromPullToRefresh = fromPullToRefresh)
        } else {
            loadShares(fromPullToRefresh = fromPullToRefresh)
        }
    }

    fun loadShares(fromPullToRefresh: Boolean = false) {
        loadJob?.cancel()
        isPullRefreshingShares = fromPullToRefresh
        loadJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoading = true,
                    isPullToRefreshVisible = isPullRefreshingShares || isPullRefreshingRequests,
                    error = null,
                )
            }
            getSharesUseCase(path = null, activeOnly = false)
                .onSuccess {
                    isPullRefreshingShares = false
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            isPullToRefreshVisible = isPullRefreshingShares || isPullRefreshingRequests,
                            error = null,
                        )
                    }
                }
                .onError { err ->
                    isPullRefreshingShares = false
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            isPullToRefreshVisible = isPullRefreshingShares || isPullRefreshingRequests,
                            error = err.toSharesUiError(),
                        )
                    }
                }
        }
    }

    fun onFilterChanged(filter: ShareFilter) {
        _uiState.update { state ->
            state.copy(
                filter = filter,
                filteredShares = applyFilter(state.allShares, filter, state.searchQuery),
            )
        }
    }

    fun onSearchQueryChanged(query: String) {
        _uiState.update { state ->
            state.copy(
                searchQuery = query,
                filteredShares = applyFilter(state.allShares, state.filter, query),
            )
        }
    }

    fun copyLink(share: ShareLink) {
        platformActions.copyToClipboard(share.publicUrl)
        viewModelScope.launch {
            _events.emit(SharesEvent.ShowMessage(SharesEvent.ShowMessage.MessageType.LINK_COPIED))
        }
    }

    fun shareLink(share: ShareLink) {
        viewModelScope.launch {
            platformActions.shareLink(share.publicUrl, share.targetName)
                .toSharesMessageOrNull()
                ?.let { _events.emit(SharesEvent.ShowMessage(it)) }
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

    // Incoming Share handling
    fun onIncomingShare(payload: IncomingSharePayload) {
        when (payload) {
            is IncomingSharePayload.Text -> {
                _uiState.update {
                    it.copy(
                        showCreateTextDialog = true,
                        textContentInput = payload.content,
                        textTitleInput = payload.title.orEmpty(),
                        isEncryptedInput = false,
                        burnAfterReadingInput = false,
                        textShareError = null,
                    )
                }
            }
            is IncomingSharePayload.File -> {
                _uiState.update {
                    it.copy(
                        showUploadFileDialog = true,
                        uploadFile = payload.pickedFile,
                        uploadFileError = null,
                    )
                }
            }
            is IncomingSharePayload.MultipleFiles -> Unit
        }
    }

    // Text Share Dialog methods
    fun openCreateTextDialog() {
        _uiState.update {
            it.copy(
                showCreateTextDialog = true,
                textContentInput = "",
                textTitleInput = "",
                isMarkdownInput = false,
                isEncryptedInput = false,
                encryptionModeInput = EncryptionMode.FRAGMENT_KEY,
                textPassphraseInput = "",
                burnAfterReadingInput = false,
                textCustomSlugInput = "",
                textPasswordInput = "",
                textShareError = null,
            )
        }
    }

    fun dismissCreateTextDialog() {
        _uiState.update { it.copy(showCreateTextDialog = false, textShareError = null) }
    }

    fun updateTextContent(content: String) {
        _uiState.update { it.copy(textContentInput = content, textShareError = null) }
    }

    fun updateTextTitle(title: String) {
        _uiState.update { it.copy(textTitleInput = title, textShareError = null) }
    }

    fun updateTextMarkdown(isMarkdown: Boolean) {
        _uiState.update { it.copy(isMarkdownInput = isMarkdown) }
    }

    fun updateTextEncrypted(isEncrypted: Boolean) {
        _uiState.update { it.copy(isEncryptedInput = isEncrypted) }
    }

    fun updateTextEncryptionMode(mode: EncryptionMode) {
        _uiState.update { it.copy(encryptionModeInput = mode) }
    }

    fun updateTextPassphrase(passphrase: String) {
        _uiState.update { it.copy(textPassphraseInput = passphrase, textShareError = null) }
    }

    fun updateTextBurnAfterReading(burn: Boolean) {
        _uiState.update { it.copy(burnAfterReadingInput = burn) }
    }

    fun updateTextCustomSlug(slug: String) {
        _uiState.update { it.copy(textCustomSlugInput = slug, textShareError = null) }
    }

    fun updateTextPassword(password: String) {
        _uiState.update { it.copy(textPasswordInput = password, textShareError = null) }
    }

    fun createTextShare() {
        val state = _uiState.value
        if (state.isCreatingTextShare) return
        if (state.textContentInput.isBlank()) return

        viewModelScope.launch {
            _uiState.update { it.copy(isCreatingTextShare = true, textShareError = null) }

            val content = state.textContentInput
            val isEncrypted = state.isEncryptedInput
            val encryptionMode = state.encryptionModeInput
            val maxDownloads = if (state.burnAfterReadingInput) 1L else null

            if (isEncrypted) {
                when (encryptionMode) {
                    EncryptionMode.FRAGMENT_KEY -> {
                        val encrypted = textCryptoProvider.encryptWithRandomKey(content)
                        createTextShareUseCase(
                            content = encrypted.ciphertextBase64Url,
                            title = state.textTitleInput.takeIf { it.isNotBlank() },
                            isMarkdown = state.isMarkdownInput,
                            isEncrypted = true,
                            encryptionMode = EncryptionMode.FRAGMENT_KEY,
                            encryptionIv = encrypted.ivBase64Url,
                            encryptionSalt = encrypted.saltBase64Url,
                            customSlug = state.textCustomSlugInput.takeIf { it.isNotBlank() },
                            password = state.textPasswordInput.takeIf { it.isNotBlank() },
                            maxDownloads = maxDownloads,
                        ).onSuccess { share ->
                            val fullSecretUrl = "${share.publicUrl}#key=${encrypted.keyBase64Url}"
                            platformActions.copyToClipboard(fullSecretUrl)
                            _uiState.update {
                                it.copy(
                                    showCreateTextDialog = false,
                                    isCreatingTextShare = false,
                                    createdSecretUrl = fullSecretUrl,
                                )
                            }
                            _events.emit(SharesEvent.ShowMessage(SharesEvent.ShowMessage.MessageType.LINK_COPIED))
                        }.onError { err ->
                            _uiState.update { it.copy(isCreatingTextShare = false, textShareError = err.toSharesUiError()) }
                        }
                    }
                    EncryptionMode.PASSPHRASE -> {
                        val passphrase = state.textPassphraseInput
                        val encrypted = textCryptoProvider.encryptWithPassphrase(content, passphrase)
                        createTextShareUseCase(
                            content = encrypted.ciphertextBase64Url,
                            title = state.textTitleInput.takeIf { it.isNotBlank() },
                            isMarkdown = state.isMarkdownInput,
                            isEncrypted = true,
                            encryptionMode = EncryptionMode.PASSPHRASE,
                            encryptionIv = encrypted.ivBase64Url,
                            encryptionSalt = encrypted.saltBase64Url,
                            customSlug = state.textCustomSlugInput.takeIf { it.isNotBlank() },
                            password = state.textPasswordInput.takeIf { it.isNotBlank() },
                            maxDownloads = maxDownloads,
                        ).onSuccess {
                            _uiState.update {
                                it.copy(
                                    showCreateTextDialog = false,
                                    isCreatingTextShare = false,
                                )
                            }
                            _events.emit(SharesEvent.ShowMessage(SharesEvent.ShowMessage.MessageType.SHARE_CREATED))
                        }.onError { err ->
                            _uiState.update { it.copy(isCreatingTextShare = false, textShareError = err.toSharesUiError()) }
                        }
                    }
                }
            } else {
                createTextShareUseCase(
                    content = content,
                    title = state.textTitleInput.takeIf { it.isNotBlank() },
                    isMarkdown = state.isMarkdownInput,
                    isEncrypted = false,
                    customSlug = state.textCustomSlugInput.takeIf { it.isNotBlank() },
                    password = state.textPasswordInput.takeIf { it.isNotBlank() },
                    maxDownloads = maxDownloads,
                ).onSuccess {
                    _uiState.update {
                        it.copy(
                            showCreateTextDialog = false,
                            isCreatingTextShare = false,
                        )
                    }
                    _events.emit(SharesEvent.ShowMessage(SharesEvent.ShowMessage.MessageType.SHARE_CREATED))
                }.onError { err ->
                    _uiState.update { it.copy(isCreatingTextShare = false, textShareError = err.toSharesUiError()) }
                }
            }
        }
    }

    // Upload File Dialog methods
    fun openUploadFileDialog(file: PickedFile? = null) {
        _uiState.update {
            it.copy(
                showUploadFileDialog = true,
                uploadFile = file,
                uploadCustomSlugInput = "",
                uploadPasswordInput = "",
                uploadFileError = null,
            )
        }
    }

    fun dismissUploadFileDialog() {
        _uiState.update { it.copy(showUploadFileDialog = false, uploadFileError = null) }
    }

    fun updateUploadFile(file: PickedFile?) {
        _uiState.update { it.copy(uploadFile = file, uploadFileError = null) }
    }

    fun updateUploadCustomSlug(slug: String) {
        _uiState.update { it.copy(uploadCustomSlugInput = slug) }
    }

    fun updateUploadPassword(password: String) {
        _uiState.update { it.copy(uploadPasswordInput = password) }
    }

    fun uploadAndShareFile(file: PickedFile? = _uiState.value.uploadFile) {
        if (file == null) return
        val state = _uiState.value
        if (state.isUploadingFile) return

        viewModelScope.launch {
            _uiState.update { it.copy(isUploadingFile = true, uploadFileError = null) }
            uploadAndShareFileUseCase(
                fileName = file.name,
                mimeType = file.mimeType,
                fileBytes = file.bytes,
                customSlug = state.uploadCustomSlugInput.takeIf { it.isNotBlank() },
                password = state.uploadPasswordInput.takeIf { it.isNotBlank() },
            ).onSuccess {
                _uiState.update {
                    it.copy(
                        showUploadFileDialog = false,
                        isUploadingFile = false,
                        uploadFile = null,
                    )
                }
                _events.emit(SharesEvent.ShowMessage(SharesEvent.ShowMessage.MessageType.SHARE_CREATED))
            }.onError { err ->
                _uiState.update { it.copy(isUploadingFile = false, uploadFileError = err.toSharesUiError()) }
            }
        }
    }

    fun dismissCreatedSecretDialog() {
        _uiState.update { it.copy(createdSecretUrl = null) }
    }

    fun copyCreatedSecretUrl(url: String) {
        platformActions.copyToClipboard(url)
        viewModelScope.launch {
            _events.emit(SharesEvent.ShowMessage(SharesEvent.ShowMessage.MessageType.LINK_COPIED))
        }
    }

    // Existing edit/delete/qr methods...
    fun openEditDialog(share: ShareLink) {
        _uiState.update {
            it.copy(
                editingShare = EditShareDialogState(
                    share = share,
                    isRevoked = share.isRevoked,
                    maxDownloadsText = share.maxDownloads?.toString().orEmpty(),
                    clearMaxDownloads = false,
                    clearExpiration = false,
                    allowFolderBrowse = share.allowFolderBrowse,
                )
            )
        }
    }

    fun dismissEditDialog() {
        _uiState.update { it.copy(editingShare = null) }
    }

    fun onEditRevokedChanged(revoked: Boolean) {
        _uiState.update { it.copy(editingShare = it.editingShare?.copy(isRevoked = revoked, error = null)) }
    }

    fun onEditMaxDownloadsChanged(value: String) {
        val digits = value.filter { it.isDigit() }
        _uiState.update { it.copy(editingShare = it.editingShare?.copy(maxDownloadsText = digits, error = null)) }
    }

    fun onEditClearMaxDownloadsChanged(clear: Boolean) {
        _uiState.update { it.copy(editingShare = it.editingShare?.copy(clearMaxDownloads = clear, error = null)) }
    }

    fun onEditClearExpirationChanged(clear: Boolean) {
        _uiState.update { it.copy(editingShare = it.editingShare?.copy(clearExpiration = clear, error = null)) }
    }

    fun onEditNewPasswordChanged(password: String) {
        _uiState.update { it.copy(editingShare = it.editingShare?.copy(newPassword = password, error = null)) }
    }

    fun onEditClearPasswordChanged(clear: Boolean) {
        _uiState.update { it.copy(editingShare = it.editingShare?.copy(clearPassword = clear, error = null)) }
    }

    fun onEditAllowFolderBrowseChanged(allow: Boolean) {
        _uiState.update { it.copy(editingShare = it.editingShare?.copy(allowFolderBrowse = allow, error = null)) }
    }

    fun submitEdit() {
        val edit = _uiState.value.editingShare ?: return
        if (edit.isSubmitting) return

        val parsedQuota = if (!edit.clearMaxDownloads && edit.maxDownloadsText.isNotEmpty()) {
            edit.maxDownloadsText.toIntOrNull()
        } else {
            null
        }

        val allowBrowsePatch = if (
            edit.share.kind == fr.passerelle.client.core.domain.model.ShareKind.FILE &&
            edit.share.isDirectory
        ) {
            edit.allowFolderBrowse
        } else {
            null
        }

        viewModelScope.launch {
            _uiState.update { it.copy(editingShare = edit.copy(isSubmitting = true, error = null)) }
            updateShareUseCase(
                UpdateShareParams(
                    id = edit.share.id,
                    isRevoked = edit.isRevoked,
                    clearExpiration = edit.clearExpiration,
                    maxDownloads = parsedQuota,
                    clearMaxDownloads = edit.clearMaxDownloads,
                    newPassword = if (!edit.clearPassword) edit.newPassword.takeIf { it.isNotEmpty() } else null,
                    clearPassword = edit.clearPassword,
                    allowFolderBrowse = allowBrowsePatch,
                )
            ).onSuccess {
                _uiState.update { it.copy(editingShare = null) }
                _events.emit(SharesEvent.ShowMessage(SharesEvent.ShowMessage.MessageType.SHARE_UPDATED))
            }.onError { err ->
                _uiState.update { it.copy(editingShare = edit.copy(isSubmitting = false, error = err.toSharesUiError())) }
            }
        }
    }

    fun requestDelete(share: ShareLink) {
        _uiState.update { it.copy(deletingShare = share) }
    }

    fun dismissDelete() {
        _uiState.update { it.copy(deletingShare = null) }
    }

    fun confirmDelete() {
        val target = _uiState.value.deletingShare ?: return
        viewModelScope.launch {
            deleteShareUseCase(target.id)
                .onSuccess {
                    _uiState.update { it.copy(deletingShare = null) }
                    _events.emit(SharesEvent.ShowMessage(SharesEvent.ShowMessage.MessageType.SHARE_DELETED))
                }
                .onError { err ->
                    _uiState.update { it.copy(deletingShare = null, error = err.toSharesUiError()) }
                }
        }
    }

    private fun applyFilter(
        shares: List<ShareLink>,
        filter: ShareFilter,
        query: String,
    ): List<ShareLink> {
        val q = query.trim()
        return shares.filter { share ->
            val matchesFilter = when (filter) {
                ShareFilter.ALL -> true
                ShareFilter.ACTIVE -> share.isActive
                ShareFilter.INACTIVE -> !share.isActive
            }
            val matchesQuery = q.isEmpty() ||
                share.slug.contains(q, ignoreCase = true) ||
                share.targetName.contains(q, ignoreCase = true) ||
                share.relativePath.contains(q, ignoreCase = true)
            matchesFilter && matchesQuery
        }
    }

    fun onTabSelected(tab: SharesTab) {
        _uiState.update { it.copy(activeTab = tab) }
        if (tab == SharesTab.REQUESTS && _uiState.value.fileRequests.isEmpty()) {
            loadFileRequests()
        }
    }

    fun loadFileRequests(fromPullToRefresh: Boolean = false) {
        val useCase = refreshFileRequestsUseCase ?: run {
            isPullRefreshingRequests = false
            _uiState.update { it.copy(isPullToRefreshVisible = isPullRefreshingShares) }
            return
        }
        loadRequestsJob?.cancel()
        isPullRefreshingRequests = fromPullToRefresh
        loadRequestsJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoadingRequests = true,
                    isPullToRefreshVisible = isPullRefreshingShares || isPullRefreshingRequests,
                )
            }
            useCase()
                .onSuccess {
                    isPullRefreshingRequests = false
                    _uiState.update {
                        it.copy(
                            isLoadingRequests = false,
                            isPullToRefreshVisible = isPullRefreshingShares || isPullRefreshingRequests,
                        )
                    }
                }
                .onError { err ->
                    isPullRefreshingRequests = false
                    _uiState.update {
                        it.copy(
                            isLoadingRequests = false,
                            isPullToRefreshVisible = isPullRefreshingShares || isPullRefreshingRequests,
                            error = err.toSharesUiError(),
                        )
                    }
                }
        }
    }

    fun copyRequestLink(request: fr.passerelle.client.core.domain.model.FileRequest) {
        platformActions.copyToClipboard(request.publicUrl)
        viewModelScope.launch {
            _events.emit(SharesEvent.ShowMessage(SharesEvent.ShowMessage.MessageType.LINK_COPIED))
        }
    }

    fun shareRequestLink(request: fr.passerelle.client.core.domain.model.FileRequest) {
        viewModelScope.launch {
            platformActions.shareLink(request.publicUrl, request.title)
                .toSharesMessageOrNull()
                ?.let { _events.emit(SharesEvent.ShowMessage(it)) }
        }
    }

    fun openRequestQrModal(request: fr.passerelle.client.core.domain.model.FileRequest) {
        val useCase = getFileRequestQrSvgUseCase ?: return
        viewModelScope.launch {
            useCase(request.id).onSuccess { svg ->
                _uiState.update {
                    it.copy(qrSvgForModal = svg, qrShareTitle = request.title)
                }
            }
        }
    }

    fun openEditRequestDialog(request: fr.passerelle.client.core.domain.model.FileRequest) {
        val (maxFileSizeText, maxFileSizeUnit) = request.maxFileSizeBytes
            ?.let(fr.passerelle.client.core.domain.model.FileSizeUnit::fromBytes)
            ?: ("" to fr.passerelle.client.core.domain.model.FileSizeUnit.DEFAULT)
        _uiState.update {
            it.copy(
                editingRequest = EditFileRequestDialogState(
                    request = request,
                    title = request.title,
                    description = request.description.orEmpty(),
                    isRevoked = request.isRevoked,
                    maxFilesText = request.maxFiles?.toString().orEmpty(),
                    maxFileSizeText = maxFileSizeText,
                    maxFileSizeUnit = maxFileSizeUnit,
                    allowedExtensionsText = request.allowedExtensions.joinToString(", "),
                )
            )
        }
    }

    fun updateEditRequestDialog(updated: EditFileRequestDialogState) {
        _uiState.update { it.copy(editingRequest = updated) }
    }

    fun dismissEditRequestDialog() {
        _uiState.update { it.copy(editingRequest = null) }
    }

    fun submitEditRequest() {
        val useCase = updateFileRequestUseCase ?: return
        val edit = _uiState.value.editingRequest ?: return
        if (edit.isSubmitting) return

        val maxFiles = edit.maxFilesText.trim().takeIf { it.isNotEmpty() }?.toLongOrNull()
        val maxFileSizeBytes = edit.maxFileSizeUnit.parseToBytes(edit.maxFileSizeText)
        val extensions = edit.allowedExtensionsText
            .split(',', ';', ' ')
            .map { it.trim().trimStart('.').lowercase() }
            .filter { it.isNotEmpty() }
            .distinct()

        _uiState.update { it.copy(editingRequest = edit.copy(isSubmitting = true, error = null)) }
        viewModelScope.launch {
            useCase(
                fr.passerelle.client.core.domain.model.UpdateFileRequestParams(
                    id = edit.request.id,
                    title = edit.title.trim(),
                    description = edit.description.trim().takeIf { it.isNotEmpty() },
                    clearDescription = edit.description.isBlank(),
                    isRevoked = edit.isRevoked,
                    maxFiles = maxFiles,
                    clearMaxFiles = edit.maxFilesText.isBlank(),
                    maxFileSizeBytes = maxFileSizeBytes,
                    clearMaxFileSizeBytes = edit.maxFileSizeText.isBlank(),
                    allowedExtensions = extensions.takeIf { it.isNotEmpty() },
                    clearAllowedExtensions = extensions.isEmpty(),
                    newPassword = edit.newPassword.takeIf { it.isNotEmpty() },
                    clearPassword = edit.clearPassword,
                )
            ).onSuccess {
                _uiState.update { it.copy(editingRequest = null) }
                _events.emit(SharesEvent.ShowMessage(SharesEvent.ShowMessage.MessageType.REQUEST_UPDATED))
            }.onError { err ->
                _uiState.update {
                    it.copy(editingRequest = edit.copy(isSubmitting = false, error = err.toSharesUiError()))
                }
            }
        }
    }

    fun requestDeleteFileRequest(request: fr.passerelle.client.core.domain.model.FileRequest) {
        _uiState.update { it.copy(deletingRequest = request) }
    }

    fun dismissDeleteFileRequest() {
        _uiState.update { it.copy(deletingRequest = null) }
    }

    fun confirmDeleteFileRequest() {
        val useCase = deleteFileRequestUseCase ?: return
        val target = _uiState.value.deletingRequest ?: return
        viewModelScope.launch {
            useCase(target.id)
                .onSuccess {
                    _uiState.update { it.copy(deletingRequest = null) }
                    _events.emit(SharesEvent.ShowMessage(SharesEvent.ShowMessage.MessageType.REQUEST_DELETED))
                }
                .onError { err ->
                    _uiState.update { it.copy(deletingRequest = null, error = err.toSharesUiError()) }
                }
        }
    }
}
