import Foundation
import PasserelleDomain

/// Incoming share sheet payload routed into `SharesViewModel`.
public enum IncomingSharePayload: Equatable, Sendable {
    case text(content: String, title: String? = nil)
    case file(pickedFile: PickedFile)
    case multipleFiles(pickedFiles: [PickedFile])
}

/// Top-level tab inside the Shares feature, synchronized 1:1 with KMP `SharesTab`.
public enum SharesTab: String, Equatable, Hashable, Sendable, CaseIterable {
    case shares
    case requests
}

/// Filter options for shares list, synchronized 1:1 with KMP `ShareFilter`.
public enum ShareFilter: String, Equatable, Hashable, Sendable, CaseIterable {
    case all
    case active
    case inactive
}

public struct EditFileRequestDialogState: Equatable, Sendable {
    public var request: FileRequest
    public var title: String
    public var description: String
    public var isRevoked: Bool
    public var maxFilesText: String
    public var maxFileSizeText: String
    public var maxFileSizeUnit: FileSizeUnit
    public var allowedExtensionsText: String
    public var newPassword: String
    public var clearPassword: Bool
    public var isSubmitting: Bool
    public var error: UiError?

    public init(
        request: FileRequest,
        title: String,
        description: String,
        isRevoked: Bool,
        maxFilesText: String,
        maxFileSizeText: String,
        maxFileSizeUnit: FileSizeUnit = .defaultUnit,
        allowedExtensionsText: String,
        newPassword: String = "",
        clearPassword: Bool = false,
        isSubmitting: Bool = false,
        error: UiError? = nil
    ) {
        self.request = request
        self.title = title
        self.description = description
        self.isRevoked = isRevoked
        self.maxFilesText = maxFilesText
        self.maxFileSizeText = maxFileSizeText
        self.maxFileSizeUnit = maxFileSizeUnit
        self.allowedExtensionsText = allowedExtensionsText
        self.newPassword = newPassword
        self.clearPassword = clearPassword
        self.isSubmitting = isSubmitting
        self.error = error
    }
}

public struct EditShareDialogState: Equatable, Sendable {
    public var share: ShareLink
    public var isRevoked: Bool
    public var maxDownloadsText: String
    public var clearMaxDownloads: Bool
    public var clearExpiration: Bool
    public var newPassword: String
    public var clearPassword: Bool
    public var allowFolderBrowse: Bool
    public var isSubmitting: Bool
    public var error: UiError?

    public init(
        share: ShareLink,
        isRevoked: Bool,
        maxDownloadsText: String,
        clearMaxDownloads: Bool,
        clearExpiration: Bool,
        newPassword: String = "",
        clearPassword: Bool = false,
        allowFolderBrowse: Bool = true,
        isSubmitting: Bool = false,
        error: UiError? = nil
    ) {
        self.share = share
        self.isRevoked = isRevoked
        self.maxDownloadsText = maxDownloadsText
        self.clearMaxDownloads = clearMaxDownloads
        self.clearExpiration = clearExpiration
        self.newPassword = newPassword
        self.clearPassword = clearPassword
        self.allowFolderBrowse = allowFolderBrowse
        self.isSubmitting = isSubmitting
        self.error = error
    }
}

/// Immutable UI state for the Shares & File Requests management feature.
public struct SharesUiState: Equatable, Sendable {
    public var activeTab: SharesTab
    public var allShares: [ShareLink]
    public var filteredShares: [ShareLink]
    public var fileRequests: [FileRequest]
    public var isLoadingRequests: Bool
    public var editingRequest: EditFileRequestDialogState?
    public var deletingRequest: FileRequest?
    public var filter: ShareFilter
    public var searchQuery: String
    public var isLoading: Bool
    public var isPullToRefreshVisible: Bool
    public var error: UiError?
    public var editingShare: EditShareDialogState?
    public var deletingShare: ShareLink?
    public var qrSvgForModal: String?
    public var qrShareTitle: String?
    // Text Share Dialog State
    public var showCreateTextDialog: Bool
    public var textContentInput: String
    public var textTitleInput: String
    public var isMarkdownInput: Bool
    public var isEncryptedInput: Bool
    public var encryptionModeInput: EncryptionMode
    public var textPassphraseInput: String
    public var burnAfterReadingInput: Bool
    public var textCustomSlugInput: String
    public var textPasswordInput: String
    public var isCreatingTextShare: Bool
    public var textShareError: UiError?
    // Upload File Dialog State
    public var showUploadFileDialog: Bool
    public var uploadFile: PickedFile?
    public var uploadCustomSlugInput: String
    public var uploadPasswordInput: String
    public var isUploadingFile: Bool
    public var uploadFileError: UiError?
    // Created Secret URL Result Dialog State
    public var createdSecretUrl: String?

    public init(
        activeTab: SharesTab = .shares,
        allShares: [ShareLink] = [],
        filteredShares: [ShareLink] = [],
        fileRequests: [FileRequest] = [],
        isLoadingRequests: Bool = false,
        editingRequest: EditFileRequestDialogState? = nil,
        deletingRequest: FileRequest? = nil,
        filter: ShareFilter = .all,
        searchQuery: String = "",
        isLoading: Bool = false,
        isPullToRefreshVisible: Bool = false,
        error: UiError? = nil,
        editingShare: EditShareDialogState? = nil,
        deletingShare: ShareLink? = nil,
        qrSvgForModal: String? = nil,
        qrShareTitle: String? = nil,
        showCreateTextDialog: Bool = false,
        textContentInput: String = "",
        textTitleInput: String = "",
        isMarkdownInput: Bool = false,
        isEncryptedInput: Bool = false,
        encryptionModeInput: EncryptionMode = .fragmentKey,
        textPassphraseInput: String = "",
        burnAfterReadingInput: Bool = false,
        textCustomSlugInput: String = "",
        textPasswordInput: String = "",
        isCreatingTextShare: Bool = false,
        textShareError: UiError? = nil,
        showUploadFileDialog: Bool = false,
        uploadFile: PickedFile? = nil,
        uploadCustomSlugInput: String = "",
        uploadPasswordInput: String = "",
        isUploadingFile: Bool = false,
        uploadFileError: UiError? = nil,
        createdSecretUrl: String? = nil
    ) {
        self.activeTab = activeTab
        self.allShares = allShares
        self.filteredShares = filteredShares
        self.fileRequests = fileRequests
        self.isLoadingRequests = isLoadingRequests
        self.editingRequest = editingRequest
        self.deletingRequest = deletingRequest
        self.filter = filter
        self.searchQuery = searchQuery
        self.isLoading = isLoading
        self.isPullToRefreshVisible = isPullToRefreshVisible
        self.error = error
        self.editingShare = editingShare
        self.deletingShare = deletingShare
        self.qrSvgForModal = qrSvgForModal
        self.qrShareTitle = qrShareTitle
        self.showCreateTextDialog = showCreateTextDialog
        self.textContentInput = textContentInput
        self.textTitleInput = textTitleInput
        self.isMarkdownInput = isMarkdownInput
        self.isEncryptedInput = isEncryptedInput
        self.encryptionModeInput = encryptionModeInput
        self.textPassphraseInput = textPassphraseInput
        self.burnAfterReadingInput = burnAfterReadingInput
        self.textCustomSlugInput = textCustomSlugInput
        self.textPasswordInput = textPasswordInput
        self.isCreatingTextShare = isCreatingTextShare
        self.textShareError = textShareError
        self.showUploadFileDialog = showUploadFileDialog
        self.uploadFile = uploadFile
        self.uploadCustomSlugInput = uploadCustomSlugInput
        self.uploadPasswordInput = uploadPasswordInput
        self.isUploadingFile = isUploadingFile
        self.uploadFileError = uploadFileError
        self.createdSecretUrl = createdSecretUrl
    }
}

/// One-off UI feedback events emitted by `SharesViewModel`.
public enum SharesEvent: Equatable, Sendable {
    public enum MessageType: Equatable, Sendable {
        case linkCopied
        case shareUpdated
        case shareDeleted
        case shareCreated
        case requestUpdated
        case requestDeleted
    }

    case showMessage(MessageType)
}

internal extension ShareOutcome {
    func toSharesMessageTypeOrNull() -> SharesEvent.MessageType? {
        switch self {
        case .copiedToClipboard:
            return .linkCopied
        case .openedNativeSheet:
            return nil
        }
    }
}
