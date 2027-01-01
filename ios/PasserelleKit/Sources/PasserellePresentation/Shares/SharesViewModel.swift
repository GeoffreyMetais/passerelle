import Foundation
import Observation
import PasserelleDomain

/// Unidirectional Data Flow ViewModel for Shares, Text Shares, Quick Uploads, and File Requests.
@Observable
@MainActor
public final class SharesViewModel {
    public private(set) var state: SharesUiState

    public var events: AsyncStream<SharesEvent> {
        eventBroadcaster.stream()
    }

    private let observeSharesUseCase: ObserveSharesUseCase
    private let getSharesUseCase: GetSharesUseCase
    private let updateShareUseCase: UpdateShareUseCase
    private let deleteShareUseCase: DeleteShareUseCase
    private let getShareQrSvgUseCase: GetShareQrSvgUseCase
    private let createTextShareUseCase: CreateTextShareUseCase
    private let uploadAndShareFileUseCase: UploadAndShareFileUseCase
    private let textCryptoProvider: any TextCryptoProvider
    private let platformActions: any PlatformActions
    private let observeFileRequestsUseCase: ObserveFileRequestsUseCase?
    private let refreshFileRequestsUseCase: RefreshFileRequestsUseCase?
    private let updateFileRequestUseCase: UpdateFileRequestUseCase?
    private let deleteFileRequestUseCase: DeleteFileRequestUseCase?
    private let getFileRequestQrSvgUseCase: GetFileRequestQrSvgUseCase?

    private let eventBroadcaster = EventBroadcaster<SharesEvent>()
    private let observationTasks = ObservationTaskBag()

    private var loadSharesTask: Task<Void, Never>?
    private var loadRequestsTask: Task<Void, Never>?
    private var isPullRefreshingShares = false
    private var isPullRefreshingRequests = false

    public init(
        observeSharesUseCase: ObserveSharesUseCase,
        getSharesUseCase: GetSharesUseCase,
        updateShareUseCase: UpdateShareUseCase,
        deleteShareUseCase: DeleteShareUseCase,
        getShareQrSvgUseCase: GetShareQrSvgUseCase,
        createTextShareUseCase: CreateTextShareUseCase,
        uploadAndShareFileUseCase: UploadAndShareFileUseCase,
        textCryptoProvider: any TextCryptoProvider,
        platformActions: any PlatformActions,
        observeFileRequestsUseCase: ObserveFileRequestsUseCase? = nil,
        refreshFileRequestsUseCase: RefreshFileRequestsUseCase? = nil,
        updateFileRequestUseCase: UpdateFileRequestUseCase? = nil,
        deleteFileRequestUseCase: DeleteFileRequestUseCase? = nil,
        getFileRequestQrSvgUseCase: GetFileRequestQrSvgUseCase? = nil
    ) {
        self.observeSharesUseCase = observeSharesUseCase
        self.getSharesUseCase = getSharesUseCase
        self.updateShareUseCase = updateShareUseCase
        self.deleteShareUseCase = deleteShareUseCase
        self.getShareQrSvgUseCase = getShareQrSvgUseCase
        self.createTextShareUseCase = createTextShareUseCase
        self.uploadAndShareFileUseCase = uploadAndShareFileUseCase
        self.textCryptoProvider = textCryptoProvider
        self.platformActions = platformActions
        self.observeFileRequestsUseCase = observeFileRequestsUseCase
        self.refreshFileRequestsUseCase = refreshFileRequestsUseCase
        self.updateFileRequestUseCase = updateFileRequestUseCase
        self.deleteFileRequestUseCase = deleteFileRequestUseCase
        self.getFileRequestQrSvgUseCase = getFileRequestQrSvgUseCase

        let initialShares = observeSharesUseCase.currentValue
        let initialRequests = observeFileRequestsUseCase?.currentValue ?? []
        self.state = SharesUiState(
            allShares: initialShares,
            filteredShares: Self.applyFilter(shares: initialShares, filter: .all, query: ""),
            fileRequests: initialRequests
        )

        startObserving()
    }

    deinit {
        observationTasks.cancelAll()
        eventBroadcaster.finish()
    }

    public func stopObserving() {
        observationTasks.cancelAll()
        loadSharesTask?.cancel()
        loadRequestsTask?.cancel()
    }

    private func startObserving() {
        let sharesStreamTask = Task { [weak self] in
            guard let self else { return }
            for await shares in self.observeSharesUseCase() {
                guard !Task.isCancelled else { break }
                self.state.allShares = shares
                self.state.filteredShares = Self.applyFilter(
                    shares: shares,
                    filter: self.state.filter,
                    query: self.state.searchQuery
                )
            }
        }
        observationTasks.store(sharesStreamTask)

        if let observeFileRequestsUseCase {
            let requestsStreamTask = Task { [weak self] in
                guard let self else { return }
                for await requests in observeFileRequestsUseCase() {
                    guard !Task.isCancelled else { break }
                    self.state.fileRequests = requests
                }
            }
            observationTasks.store(requestsStreamTask)
        }

        loadShares()
        if refreshFileRequestsUseCase != nil {
            loadFileRequests()
        }
    }

    public func refresh(fromPullToRefresh: Bool = false) {
        if state.activeTab == .requests {
            loadFileRequests(fromPullToRefresh: fromPullToRefresh)
        } else {
            loadShares(fromPullToRefresh: fromPullToRefresh)
        }
    }

    public func loadShares(fromPullToRefresh: Bool = false) {
        loadSharesTask?.cancel()
        isPullRefreshingShares = fromPullToRefresh
        state.isLoading = true
        state.isPullToRefreshVisible = isPullRefreshingShares || isPullRefreshingRequests
        state.error = nil

        let task = Task { [weak self] in
            guard let self else { return }
            let result = await self.getSharesUseCase(path: nil, activeOnly: false)
            guard !Task.isCancelled else { return }
            self.isPullRefreshingShares = false
            self.state.isLoading = false
            self.state.isPullToRefreshVisible = self.isPullRefreshingShares || self.isPullRefreshingRequests
            switch result {
            case .success:
                self.state.error = nil
            case .error(let err):
                self.state.error = err.toSharesUiError()
            }
        }
        loadSharesTask = task
        observationTasks.store(task)
    }

    public func onFilterChanged(_ filter: ShareFilter) {
        state.filter = filter
        state.filteredShares = Self.applyFilter(
            shares: state.allShares,
            filter: filter,
            query: state.searchQuery
        )
    }

    public func onSearchQueryChanged(_ query: String) {
        state.searchQuery = query
        state.filteredShares = Self.applyFilter(
            shares: state.allShares,
            filter: state.filter,
            query: query
        )
    }

    public func copyLink(_ share: ShareLink) {
        platformActions.copyToClipboard(share.publicUrl)
        eventBroadcaster.emit(.showMessage(.linkCopied))
    }

    public func shareLink(_ share: ShareLink) {
        let task = Task { [weak self] in
            guard let self else { return }
            let outcome = await self.platformActions.shareLink(url: share.publicUrl, title: share.targetName)
            if let message = outcome.toSharesMessageTypeOrNull() {
                self.eventBroadcaster.emit(.showMessage(message))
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

    // MARK: - Incoming Share Handling

    public func onIncomingShare(_ payload: IncomingSharePayload) {
        switch payload {
        case .text(let content, let title):
            state.showCreateTextDialog = true
            state.textContentInput = content
            state.textTitleInput = title ?? ""
            state.isEncryptedInput = false
            state.burnAfterReadingInput = false
            state.textShareError = nil
        case .file(let pickedFile):
            state.showUploadFileDialog = true
            state.uploadFile = pickedFile
            state.uploadFileError = nil
        case .multipleFiles:
            break
        }
    }

    // MARK: - Text Share Dialog

    public func openCreateTextDialog() {
        state.showCreateTextDialog = true
        state.textContentInput = ""
        state.textTitleInput = ""
        state.isMarkdownInput = false
        state.isEncryptedInput = false
        state.encryptionModeInput = .fragmentKey
        state.textPassphraseInput = ""
        state.burnAfterReadingInput = false
        state.textCustomSlugInput = ""
        state.textPasswordInput = ""
        state.textShareError = nil
    }

    public func dismissCreateTextDialog() {
        state.showCreateTextDialog = false
        state.textShareError = nil
    }

    public func updateTextContent(_ content: String) {
        state.textContentInput = content
        state.textShareError = nil
    }

    public func updateTextTitle(_ title: String) {
        state.textTitleInput = title
        state.textShareError = nil
    }

    public func updateTextMarkdown(_ isMarkdown: Bool) {
        state.isMarkdownInput = isMarkdown
    }

    public func updateTextEncrypted(_ isEncrypted: Bool) {
        state.isEncryptedInput = isEncrypted
    }

    public func updateTextEncryptionMode(_ mode: EncryptionMode) {
        state.encryptionModeInput = mode
    }

    public func updateTextPassphrase(_ passphrase: String) {
        state.textPassphraseInput = passphrase
        state.textShareError = nil
    }

    public func updateTextBurnAfterReading(_ burn: Bool) {
        state.burnAfterReadingInput = burn
    }

    public func updateTextCustomSlug(_ slug: String) {
        state.textCustomSlugInput = slug
        state.textShareError = nil
    }

    public func updateTextPassword(_ password: String) {
        state.textPasswordInput = password
        state.textShareError = nil
    }

    public func createTextShare() {
        let snapshot = state
        guard !snapshot.isCreatingTextShare,
              !snapshot.textContentInput.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else {
            return
        }

        state.isCreatingTextShare = true
        state.textShareError = nil

        let content = snapshot.textContentInput
        let title = snapshot.textTitleInput.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
            ? nil
            : snapshot.textTitleInput
        let customSlug = snapshot.textCustomSlugInput.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
            ? nil
            : snapshot.textCustomSlugInput
        let password = snapshot.textPasswordInput.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
            ? nil
            : snapshot.textPasswordInput
        let maxDownloads: Int64? = snapshot.burnAfterReadingInput ? 1 : nil
        let isMarkdown = snapshot.isMarkdownInput
        let isEncrypted = snapshot.isEncryptedInput
        let encryptionMode = snapshot.encryptionModeInput
        let passphrase = snapshot.textPassphraseInput

        let task = Task { [weak self] in
            guard let self else { return }
            if isEncrypted {
                switch encryptionMode {
                case .fragmentKey:
                    do {
                        let encrypted = try await self.textCryptoProvider.encryptWithRandomKey(plaintext: content)
                        let result = await self.createTextShareUseCase(
                            content: encrypted.ciphertextBase64Url,
                            title: title,
                            isMarkdown: isMarkdown,
                            isEncrypted: true,
                            encryptionMode: .fragmentKey,
                            encryptionIv: encrypted.ivBase64Url,
                            encryptionSalt: encrypted.saltBase64Url,
                            customSlug: customSlug,
                            password: password,
                            maxDownloads: maxDownloads
                        )
                        guard !Task.isCancelled else { return }
                        switch result {
                        case .success(let share):
                            let key = encrypted.keyBase64Url ?? ""
                            let fullSecretUrl = "\(share.publicUrl)#key=\(key)"
                            self.platformActions.copyToClipboard(fullSecretUrl)
                            self.state.showCreateTextDialog = false
                            self.state.isCreatingTextShare = false
                            self.state.createdSecretUrl = fullSecretUrl
                            self.eventBroadcaster.emit(.showMessage(.linkCopied))
                        case .error(let err):
                            self.state.isCreatingTextShare = false
                            self.state.textShareError = err.toSharesUiError()
                        }
                    } catch {
                        self.state.isCreatingTextShare = false
                        self.state.textShareError = UiError(key: .generic)
                    }

                case .passphrase:
                    do {
                        let encrypted = try await self.textCryptoProvider.encryptWithPassphrase(
                            plaintext: content,
                            passphrase: passphrase
                        )
                        let result = await self.createTextShareUseCase(
                            content: encrypted.ciphertextBase64Url,
                            title: title,
                            isMarkdown: isMarkdown,
                            isEncrypted: true,
                            encryptionMode: .passphrase,
                            encryptionIv: encrypted.ivBase64Url,
                            encryptionSalt: encrypted.saltBase64Url,
                            customSlug: customSlug,
                            password: password,
                            maxDownloads: maxDownloads
                        )
                        guard !Task.isCancelled else { return }
                        switch result {
                        case .success:
                            self.state.showCreateTextDialog = false
                            self.state.isCreatingTextShare = false
                            self.eventBroadcaster.emit(.showMessage(.shareCreated))
                        case .error(let err):
                            self.state.isCreatingTextShare = false
                            self.state.textShareError = err.toSharesUiError()
                        }
                    } catch {
                        self.state.isCreatingTextShare = false
                        self.state.textShareError = UiError(key: .generic)
                    }
                }
            } else {
                let result = await self.createTextShareUseCase(
                    content: content,
                    title: title,
                    isMarkdown: isMarkdown,
                    isEncrypted: false,
                    customSlug: customSlug,
                    password: password,
                    maxDownloads: maxDownloads
                )
                guard !Task.isCancelled else { return }
                switch result {
                case .success:
                    self.state.showCreateTextDialog = false
                    self.state.isCreatingTextShare = false
                    self.eventBroadcaster.emit(.showMessage(.shareCreated))
                case .error(let err):
                    self.state.isCreatingTextShare = false
                    self.state.textShareError = err.toSharesUiError()
                }
            }
        }
        observationTasks.store(task)
    }

    // MARK: - Upload File Dialog

    public func openUploadFileDialog(file: PickedFile? = nil) {
        state.showUploadFileDialog = true
        state.uploadFile = file
        state.uploadCustomSlugInput = ""
        state.uploadPasswordInput = ""
        state.uploadFileError = nil
    }

    public func dismissUploadFileDialog() {
        state.showUploadFileDialog = false
        state.uploadFileError = nil
    }

    public func updateUploadFile(_ file: PickedFile?) {
        state.uploadFile = file
        state.uploadFileError = nil
    }

    public func updateUploadCustomSlug(_ slug: String) {
        state.uploadCustomSlugInput = slug
    }

    public func updateUploadPassword(_ password: String) {
        state.uploadPasswordInput = password
    }

    public func uploadAndShareFile(_ file: PickedFile? = nil) {
        let targetFile = file ?? state.uploadFile
        guard let targetFile, !state.isUploadingFile else { return }

        let customSlug = state.uploadCustomSlugInput.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
            ? nil
            : state.uploadCustomSlugInput
        let password = state.uploadPasswordInput.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
            ? nil
            : state.uploadPasswordInput

        state.isUploadingFile = true
        state.uploadFileError = nil

        let task = Task { [weak self] in
            guard let self else { return }
            let result = await self.uploadAndShareFileUseCase(
                fileName: targetFile.name,
                mimeType: targetFile.mimeType,
                fileBytes: targetFile.bytes,
                customSlug: customSlug,
                password: password
            )
            guard !Task.isCancelled else { return }
            switch result {
            case .success:
                self.state.showUploadFileDialog = false
                self.state.isUploadingFile = false
                self.state.uploadFile = nil
                self.eventBroadcaster.emit(.showMessage(.shareCreated))
            case .error(let err):
                self.state.isUploadingFile = false
                self.state.uploadFileError = err.toSharesUiError()
            }
        }
        observationTasks.store(task)
    }

    public func dismissCreatedSecretDialog() {
        state.createdSecretUrl = nil
    }

    public func copyCreatedSecretUrl(_ url: String) {
        platformActions.copyToClipboard(url)
        eventBroadcaster.emit(.showMessage(.linkCopied))
    }

    // MARK: - Edit & Delete Share

    public func openEditDialog(for share: ShareLink) {
        state.editingShare = EditShareDialogState(
            share: share,
            isRevoked: share.isRevoked,
            maxDownloadsText: share.maxDownloads.map(String.init) ?? "",
            clearMaxDownloads: false,
            clearExpiration: false,
            allowFolderBrowse: share.allowFolderBrowse
        )
    }

    public func dismissEditDialog() {
        state.editingShare = nil
    }

    public func onEditRevokedChanged(_ revoked: Bool) {
        state.editingShare?.isRevoked = revoked
        state.editingShare?.error = nil
    }

    public func onEditMaxDownloadsChanged(_ value: String) {
        state.editingShare?.maxDownloadsText = value.filter(\.isNumber)
        state.editingShare?.error = nil
    }

    public func onEditClearMaxDownloadsChanged(_ clear: Bool) {
        state.editingShare?.clearMaxDownloads = clear
        state.editingShare?.error = nil
    }

    public func onEditClearExpirationChanged(_ clear: Bool) {
        state.editingShare?.clearExpiration = clear
        state.editingShare?.error = nil
    }

    public func onEditNewPasswordChanged(_ password: String) {
        state.editingShare?.newPassword = password
        state.editingShare?.error = nil
    }

    public func onEditClearPasswordChanged(_ clear: Bool) {
        state.editingShare?.clearPassword = clear
        state.editingShare?.error = nil
    }

    public func onEditAllowFolderBrowseChanged(_ allow: Bool) {
        state.editingShare?.allowFolderBrowse = allow
        state.editingShare?.error = nil
    }

    public func submitEdit() {
        guard let edit = state.editingShare, !edit.isSubmitting else { return }

        let parsedQuota: Int? = if !edit.clearMaxDownloads && !edit.maxDownloadsText.isEmpty {
            Int(edit.maxDownloadsText)
        } else {
            nil
        }

        let allowBrowsePatch: Bool? = if edit.share.kind == .file && edit.share.isDirectory {
            edit.allowFolderBrowse
        } else {
            nil
        }

        state.editingShare?.isSubmitting = true
        state.editingShare?.error = nil

        let params = UpdateShareParams(
            id: edit.share.id,
            isRevoked: edit.isRevoked,
            clearExpiration: edit.clearExpiration,
            maxDownloads: parsedQuota,
            clearMaxDownloads: edit.clearMaxDownloads,
            newPassword: (!edit.clearPassword && !edit.newPassword.isEmpty) ? edit.newPassword : nil,
            clearPassword: edit.clearPassword,
            allowFolderBrowse: allowBrowsePatch
        )

        let task = Task { [weak self] in
            guard let self else { return }
            let result = await self.updateShareUseCase(params)
            guard !Task.isCancelled else { return }
            switch result {
            case .success:
                self.state.editingShare = nil
                self.eventBroadcaster.emit(.showMessage(.shareUpdated))
            case .error(let err):
                self.state.editingShare?.isSubmitting = false
                self.state.editingShare?.error = err.toSharesUiError()
            }
        }
        observationTasks.store(task)
    }

    public func requestDelete(_ share: ShareLink) {
        state.deletingShare = share
    }

    public func dismissDelete() {
        state.deletingShare = nil
    }

    public func confirmDelete() {
        guard let target = state.deletingShare else { return }
        let task = Task { [weak self] in
            guard let self else { return }
            let result = await self.deleteShareUseCase(id: target.id)
            guard !Task.isCancelled else { return }
            switch result {
            case .success:
                self.state.deletingShare = nil
                self.eventBroadcaster.emit(.showMessage(.shareDeleted))
            case .error(let err):
                self.state.deletingShare = nil
                self.state.error = err.toSharesUiError()
            }
        }
        observationTasks.store(task)
    }

    // MARK: - Tabs & File Requests

    public func onTabSelected(_ tab: SharesTab) {
        state.activeTab = tab
        if tab == .requests && state.fileRequests.isEmpty {
            loadFileRequests()
        }
    }

    public func loadFileRequests(fromPullToRefresh: Bool = false) {
        guard let refreshFileRequestsUseCase else {
            isPullRefreshingRequests = false
            state.isPullToRefreshVisible = isPullRefreshingShares
            return
        }
        loadRequestsTask?.cancel()
        isPullRefreshingRequests = fromPullToRefresh
        state.isLoadingRequests = true
        state.isPullToRefreshVisible = isPullRefreshingShares || isPullRefreshingRequests

        let task = Task { [weak self] in
            guard let self else { return }
            let result = await refreshFileRequestsUseCase()
            guard !Task.isCancelled else { return }
            self.isPullRefreshingRequests = false
            self.state.isLoadingRequests = false
            self.state.isPullToRefreshVisible = self.isPullRefreshingShares || self.isPullRefreshingRequests
            if case .error(let err) = result {
                self.state.error = err.toSharesUiError()
            }
        }
        loadRequestsTask = task
        observationTasks.store(task)
    }

    public func copyRequestLink(_ request: FileRequest) {
        platformActions.copyToClipboard(request.publicUrl)
        eventBroadcaster.emit(.showMessage(.linkCopied))
    }

    public func shareRequestLink(_ request: FileRequest) {
        let task = Task { [weak self] in
            guard let self else { return }
            let outcome = await self.platformActions.shareLink(url: request.publicUrl, title: request.title)
            if let message = outcome.toSharesMessageTypeOrNull() {
                self.eventBroadcaster.emit(.showMessage(message))
            }
        }
        observationTasks.store(task)
    }

    public func openRequestQrModal(for request: FileRequest) {
        guard let getFileRequestQrSvgUseCase else { return }
        let task = Task { [weak self] in
            guard let self else { return }
            let result = await getFileRequestQrSvgUseCase(id: request.id)
            guard !Task.isCancelled else { return }
            if case .success(let svg) = result {
                self.state.qrSvgForModal = svg
                self.state.qrShareTitle = request.title
            }
        }
        observationTasks.store(task)
    }

    public func openEditRequestDialog(for request: FileRequest) {
        let (maxFileSizeText, maxFileSizeUnit) = request.maxFileSizeBytes.map(FileSizeUnit.fromBytes)
            ?? ("", FileSizeUnit.defaultUnit)
        state.editingRequest = EditFileRequestDialogState(
            request: request,
            title: request.title,
            description: request.description ?? "",
            isRevoked: request.isRevoked,
            maxFilesText: request.maxFiles.map(String.init) ?? "",
            maxFileSizeText: maxFileSizeText,
            maxFileSizeUnit: maxFileSizeUnit,
            allowedExtensionsText: request.allowedExtensions.joined(separator: ", ")
        )
    }

    public func updateEditRequestDialog(_ updated: EditFileRequestDialogState) {
        state.editingRequest = updated
    }

    public func dismissEditRequestDialog() {
        state.editingRequest = nil
    }

    public func submitEditRequest() {
        guard let updateFileRequestUseCase,
              let edit = state.editingRequest,
              !edit.isSubmitting else { return }

        let trimmedMaxFiles = edit.maxFilesText.trimmingCharacters(in: .whitespacesAndNewlines)
        let maxFiles = trimmedMaxFiles.isEmpty ? nil : Int64(trimmedMaxFiles)
        let maxFileSizeBytes = edit.maxFileSizeUnit.parseToBytes(edit.maxFileSizeText)

        var seen = Set<String>()
        var extensions: [String] = []
        let rawTokens = edit.allowedExtensionsText.components(separatedBy: CharacterSet(charactersIn: ",; "))
        for raw in rawTokens {
            var ext = raw.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
            while ext.hasPrefix(".") {
                ext.removeFirst()
            }
            if !ext.isEmpty && seen.insert(ext).inserted {
                extensions.append(ext)
            }
        }

        state.editingRequest?.isSubmitting = true
        state.editingRequest?.error = nil

        let trimmedDesc = edit.description.trimmingCharacters(in: .whitespacesAndNewlines)
        let params = UpdateFileRequestParams(
            id: edit.request.id,
            title: edit.title.trimmingCharacters(in: .whitespacesAndNewlines),
            description: trimmedDesc.isEmpty ? nil : trimmedDesc,
            clearDescription: edit.description.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty,
            isRevoked: edit.isRevoked,
            maxFiles: maxFiles,
            clearMaxFiles: edit.maxFilesText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty,
            maxFileSizeBytes: maxFileSizeBytes,
            clearMaxFileSizeBytes: edit.maxFileSizeText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty,
            allowedExtensions: extensions.isEmpty ? nil : extensions,
            clearAllowedExtensions: extensions.isEmpty,
            newPassword: edit.newPassword.isEmpty ? nil : edit.newPassword,
            clearPassword: edit.clearPassword
        )

        let task = Task { [weak self] in
            guard let self else { return }
            let result = await updateFileRequestUseCase(params)
            guard !Task.isCancelled else { return }
            switch result {
            case .success:
                self.state.editingRequest = nil
                self.eventBroadcaster.emit(.showMessage(.requestUpdated))
            case .error(let err):
                self.state.editingRequest?.isSubmitting = false
                self.state.editingRequest?.error = err.toSharesUiError()
            }
        }
        observationTasks.store(task)
    }

    public func requestDeleteFileRequest(_ request: FileRequest) {
        state.deletingRequest = request
    }

    public func dismissDeleteFileRequest() {
        state.deletingRequest = nil
    }

    public func confirmDeleteFileRequest() {
        guard let deleteFileRequestUseCase, let target = state.deletingRequest else { return }
        let task = Task { [weak self] in
            guard let self else { return }
            let result = await deleteFileRequestUseCase(id: target.id)
            guard !Task.isCancelled else { return }
            switch result {
            case .success:
                self.state.deletingRequest = nil
                self.eventBroadcaster.emit(.showMessage(.requestDeleted))
            case .error(let err):
                self.state.deletingRequest = nil
                self.state.error = err.toSharesUiError()
            }
        }
        observationTasks.store(task)
    }

    private static func applyFilter(
        shares: [ShareLink],
        filter: ShareFilter,
        query: String
    ) -> [ShareLink] {
        let q = query.trimmingCharacters(in: .whitespacesAndNewlines)
        return shares.filter { share in
            let matchesFilter: Bool
            switch filter {
            case .all:
                matchesFilter = true
            case .active:
                matchesFilter = share.isActive
            case .inactive:
                matchesFilter = !share.isActive
            }
            let matchesQuery = q.isEmpty ||
                share.slug.localizedCaseInsensitiveContains(q) ||
                share.targetName.localizedCaseInsensitiveContains(q) ||
                share.relativePath.localizedCaseInsensitiveContains(q)
            return matchesFilter && matchesQuery
        }
    }
}
