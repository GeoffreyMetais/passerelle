package fr.passerelle.client.feature.shares.presentation

import fr.passerelle.client.core.designsystem.error.ErrorMessageKey
import fr.passerelle.client.core.designsystem.error.UiError
import fr.passerelle.client.core.domain.error.AppError
import fr.passerelle.client.core.domain.model.EncryptionMode
import fr.passerelle.client.core.domain.model.ShareLink
import fr.passerelle.client.core.platform.PickedFile
import fr.passerelle.client.core.platform.ShareOutcome

sealed interface IncomingSharePayload {
    data class Text(val content: String, val title: String? = null) : IncomingSharePayload
    data class File(val pickedFile: PickedFile) : IncomingSharePayload
    data class MultipleFiles(val pickedFiles: List<PickedFile>) : IncomingSharePayload
}

enum class SharesTab {
    SHARES,
    REQUESTS,
}

enum class ShareFilter {
    ALL,
    ACTIVE,
    INACTIVE,
}

data class EditFileRequestDialogState(
    val request: fr.passerelle.client.core.domain.model.FileRequest,
    val title: String,
    val description: String,
    val isRevoked: Boolean,
    val maxFilesText: String,
    val maxFileSizeMbText: String,
    val allowedExtensionsText: String,
    val newPassword: String = "",
    val clearPassword: Boolean = false,
    val isSubmitting: Boolean = false,
    val error: UiError? = null,
)

data class EditShareDialogState(
    val share: ShareLink,
    val isRevoked: Boolean,
    val maxDownloadsText: String,
    val clearMaxDownloads: Boolean,
    val clearExpiration: Boolean,
    val newPassword: String = "",
    val clearPassword: Boolean = false,
    val allowFolderBrowse: Boolean = true,
    val isSubmitting: Boolean = false,
    val error: UiError? = null,
)

data class SharesUiState(
    val activeTab: SharesTab = SharesTab.SHARES,
    val allShares: List<ShareLink> = emptyList(),
    val filteredShares: List<ShareLink> = emptyList(),
    val fileRequests: List<fr.passerelle.client.core.domain.model.FileRequest> = emptyList(),
    val isLoadingRequests: Boolean = false,
    val editingRequest: EditFileRequestDialogState? = null,
    val deletingRequest: fr.passerelle.client.core.domain.model.FileRequest? = null,
    val filter: ShareFilter = ShareFilter.ALL,
    val searchQuery: String = "",
    val isLoading: Boolean = false,
    val error: UiError? = null,
    val editingShare: EditShareDialogState? = null,
    val deletingShare: ShareLink? = null,
    val qrSvgForModal: String? = null,
    val qrShareTitle: String? = null,
    // Text Share Dialog State
    val showCreateTextDialog: Boolean = false,
    val textContentInput: String = "",
    val textTitleInput: String = "",
    val isMarkdownInput: Boolean = false,
    val isEncryptedInput: Boolean = false,
    val encryptionModeInput: EncryptionMode = EncryptionMode.FRAGMENT_KEY,
    val textPassphraseInput: String = "",
    val burnAfterReadingInput: Boolean = false,
    val textCustomSlugInput: String = "",
    val textPasswordInput: String = "",
    val textExpiresInSecondsInput: Long? = null,
    val textMaxDownloadsInput: Long? = null,
    val isCreatingTextShare: Boolean = false,
    val textShareError: UiError? = null,
    // Upload File Dialog State
    val showUploadFileDialog: Boolean = false,
    val uploadFile: PickedFile? = null,
    val uploadCustomSlugInput: String = "",
    val uploadPasswordInput: String = "",
    val uploadExpiresInSecondsInput: Long? = null,
    val uploadMaxDownloadsInput: Long? = null,
    val isUploadingFile: Boolean = false,
    val uploadFileError: UiError? = null,
    // Created Secret URL Result Dialog State
    val createdSecretUrl: String? = null,
)

sealed interface SharesEvent {
    data class ShowMessage(val type: MessageType) : SharesEvent {
        enum class MessageType {
            LINK_COPIED,
            SHARE_UPDATED,
            SHARE_DELETED,
            SHARE_CREATED,
            REQUEST_UPDATED,
            REQUEST_DELETED,
        }
    }
}

internal fun AppError.toSharesUiError(): UiError = when (this) {
    AppError.Unauthorized, AppError.TokenExpired -> UiError(ErrorMessageKey.UNAUTHORIZED)
    AppError.NotFound -> UiError(ErrorMessageKey.NOT_FOUND)
    AppError.RateLimited -> UiError(ErrorMessageKey.RATE_LIMITED)
    AppError.NetworkError -> UiError(ErrorMessageKey.NETWORK_ERROR)
    AppError.TimeoutError -> UiError(ErrorMessageKey.TIMEOUT_ERROR)
    is AppError.ServerError -> UiError(ErrorMessageKey.SERVER_ERROR, statusCode)
    else -> UiError(ErrorMessageKey.GENERIC)
}

internal fun ShareOutcome.toSharesMessageOrNull(): SharesEvent.ShowMessage.MessageType? = when (this) {
    ShareOutcome.COPIED_TO_CLIPBOARD -> SharesEvent.ShowMessage.MessageType.LINK_COPIED
    ShareOutcome.OPENED_NATIVE_SHEET -> null
}
