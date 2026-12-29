package fr.passerelle.client.feature.files.presentation

import fr.passerelle.client.core.designsystem.error.ErrorMessageKey
import fr.passerelle.client.core.designsystem.error.UiError
import fr.passerelle.client.core.domain.error.AppError
import fr.passerelle.client.core.domain.model.Breadcrumb
import fr.passerelle.client.core.domain.model.FileCategory
import fr.passerelle.client.core.domain.model.FileItem
import fr.passerelle.client.core.domain.model.FileSizeUnit
import fr.passerelle.client.core.domain.model.RootFolder
import fr.passerelle.client.core.domain.model.ShareLink
import fr.passerelle.client.core.domain.model.SortDirection
import fr.passerelle.client.core.domain.model.SortOption
import fr.passerelle.client.core.platform.ShareOutcome

enum class FilesViewMode {
    LIST,
    GRID,
}

enum class ExpiryPreset(val seconds: Long?) {
    ONE_HOUR(3600L),
    ONE_DAY(86400L),
    SEVEN_DAYS(604800L),
    THIRTY_DAYS(2592000L),
    NEVER(null),
}

enum class QuotaPreset(val limit: Int?) {
    ONE(1),
    FIVE(5),
    TEN(10),
    UNLIMITED(null),
}

enum class TransferMode {
    COPY,
    MOVE,
}

data class CreateShareFormState(
    val expiryPreset: ExpiryPreset = ExpiryPreset.SEVEN_DAYS,
    val quotaPreset: QuotaPreset = QuotaPreset.UNLIMITED,
    val customQuotaText: String = "",
    val password: String = "",
    val customSlug: String = "",
    val allowFolderBrowse: Boolean = true,
    val isSubmitting: Boolean = false,
    val error: UiError? = null,
)

data class RenameDialogState(
    val item: FileItem,
    val newName: String,
    val isSubmitting: Boolean = false,
    val validationError: Boolean = false,
    val error: UiError? = null,
)

data class DeleteDialogState(
    val items: List<FileItem>,
    val isLoadingPreview: Boolean = true,
    val affectedShareCount: Long = 0L,
    val isDeleting: Boolean = false,
    val error: UiError? = null,
) {
    val hasDirectory: Boolean
        get() = items.any { it.isDirectory }
}

data class DestinationPickerState(
    val mode: TransferMode,
    val sourcePaths: List<String>,
    val currentPath: String = "",
    val parentPath: String? = null,
    val breadcrumbs: List<Breadcrumb> = listOf(Breadcrumb("Racine", "")),
    val directories: List<FileItem> = emptyList(),
    val isCurrentDirWritable: Boolean = false,
    val isLoading: Boolean = true,
    val isSubmitting: Boolean = false,
    val error: UiError? = null,
)

sealed interface PendingOverwriteAction {
    data class Rename(val path: String, val newName: String) : PendingOverwriteAction
    data class Copy(val paths: List<String>, val destinationDir: String) : PendingOverwriteAction
    data class Move(val paths: List<String>, val destinationDir: String) : PendingOverwriteAction
    data class Upload(
        val files: List<fr.passerelle.client.core.platform.PickedFile>,
        val destinationDir: String,
    ) : PendingOverwriteAction
}

data class CreateFolderDialogState(
    val name: String = "",
    val isSubmitting: Boolean = false,
    val validationError: Boolean = false,
    val error: UiError? = null,
)

data class UploadProgressState(
    val completedFiles: Int,
    val totalFiles: Int,
    val currentFileName: String,
    val fraction: Float = 0f,
)

enum class TextEditorViewMode {
    PREVIEW,
    EDIT,
}

data class TextEditorState(
    val item: FileItem,
    val content: String = "",
    val savedContent: String = "",
    val modifiedAt: kotlin.time.Instant? = null,
    val isWritable: Boolean = true,
    val isMarkdown: Boolean = false,
    val viewMode: TextEditorViewMode = TextEditorViewMode.EDIT,
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    val hasConflict: Boolean = false,
    val showDiscardConfirm: Boolean = false,
    val error: UiError? = null,
) {
    val isDirty: Boolean get() = !isLoading && content != savedContent
}

data class OverwriteConfirmState(
    val action: PendingOverwriteAction,
    val isSubmitting: Boolean = false,
    val error: UiError? = null,
)

data class CollectionShareDialogState(
    val paths: List<String>,
    val title: String = "",
    val expiryPreset: ExpiryPreset = ExpiryPreset.SEVEN_DAYS,
    val password: String = "",
    val customSlug: String = "",
    val isSubmitting: Boolean = false,
    val error: UiError? = null,
)

data class FilePreviewDialogState(
    val item: FileItem,
    val imageBytes: ByteArray? = null,
    val thumbnailBytes: ByteArray? = null,
    val isLoading: Boolean = false,
    val error: UiError? = null,
)

data class FileRequestDialogState(
    val destinationPath: String,
    val folderName: String,
    val title: String = "",
    val description: String = "",
    val customSlug: String = "",
    val password: String = "",
    val expiryPreset: ExpiryPreset = ExpiryPreset.SEVEN_DAYS,
    val maxFilesText: String = "",
    val maxFileSizeText: String = "",
    val maxFileSizeUnit: FileSizeUnit = FileSizeUnit.DEFAULT,
    val allowedExtensionsText: String = "",
    val isSubmitting: Boolean = false,
    val error: UiError? = null,
)

data class FilesUiState(
    val currentPath: String = "",
    val parentPath: String? = null,
    val breadcrumbs: List<Breadcrumb> = listOf(Breadcrumb("Racine", "")),
    val entries: List<FileItem> = emptyList(),
    val isCurrentDirectoryWritable: Boolean = true,
    val searchQuery: String = "",
    val isSearchActive: Boolean = false,
    val searchCategory: FileCategory? = null,
    val searchAllRoots: Boolean = false,
    val searchTotalCount: Int = 0,
    val searchTruncated: Boolean = false,
    val sortOption: SortOption = SortOption.NAME,
    val sortDirection: SortDirection = SortDirection.ASC,
    val showHidden: Boolean = false,
    val viewMode: FilesViewMode = FilesViewMode.LIST,
    val isLoading: Boolean = false,
    val isLoadingIndicatorVisible: Boolean = false,
    val isPullToRefreshVisible: Boolean = false,
    val error: UiError? = null,
    val selectedItem: FileItem? = null,
    val selectedItemShares: List<ShareLink> = emptyList(),
    val isLoadingSelectedShares: Boolean = false,
    val createShareForm: CreateShareFormState = CreateShareFormState(),
    val lastCreatedShare: ShareLink? = null,
    val thumbnails: Map<String, ByteArray> = emptyMap(),
    val qrSvgForModal: String? = null,
    val qrShareTitle: String? = null,
    val rootFolders: List<RootFolder> = emptyList(),
    val isSelectionMode: Boolean = false,
    val selectedPaths: Set<String> = emptySet(),
    val renameDialog: RenameDialogState? = null,
    val deleteDialog: DeleteDialogState? = null,
    val destinationPicker: DestinationPickerState? = null,
    val overwriteConfirm: OverwriteConfirmState? = null,
    val createFolderDialog: CreateFolderDialogState? = null,
    val uploadProgress: UploadProgressState? = null,
    val textEditor: TextEditorState? = null,
    val collectionShareDialog: CollectionShareDialogState? = null,
    val filePreviewDialog: FilePreviewDialogState? = null,
    val createdCollectionUrl: String? = null,
    val fileRequestDialog: FileRequestDialogState? = null,
    val createdFileRequestUrl: String? = null,
    val isDragOver: Boolean = false,
) {
    val hasWritableRoot: Boolean
        get() = if (rootFolders.isNotEmpty()) {
            rootFolders.any { !it.isReadOnly }
        } else {
            isCurrentDirectoryWritable || (currentPath.isEmpty() && entries.any { it.isWritable })
        }

    val selectedEntries: List<FileItem>
        get() = entries.filter { it.path in selectedPaths }

    val canCopySelected: Boolean
        get() = selectedEntries.isNotEmpty() && hasWritableRoot

    val canMoveSelected: Boolean
        get() = selectedEntries.isNotEmpty() && selectedEntries.all { canMoveItem(it) }

    val canDeleteSelected: Boolean
        get() = selectedEntries.isNotEmpty() && selectedEntries.all { canDeleteItem(it) }

    val showReadOnlyDirectoryNotice: Boolean
        get() = !isSearchActive &&
            !isCurrentDirectoryWritable &&
            !(currentPath.isEmpty() && isVirtualMultiRootTopLevel())

    fun isVirtualMultiRootTopLevel(): Boolean =
        rootFolders.size > 1 ||
            (!isSearchActive && currentPath.isEmpty() && !isCurrentDirectoryWritable && entries.any { it.isWritable })

    fun isRootFolderEntry(item: FileItem): Boolean =
        isVirtualMultiRootTopLevel() && !item.path.contains('/')

    fun canRenameItem(item: FileItem): Boolean =
        item.isWritable && !isRootFolderEntry(item)

    fun canCopyItem(item: FileItem): Boolean =
        hasWritableRoot

    fun canMoveItem(item: FileItem): Boolean =
        item.isWritable && !isRootFolderEntry(item)

    fun canDeleteItem(item: FileItem): Boolean =
        item.isWritable && !isRootFolderEntry(item)

    val localBackDepth: Int
        get() = (if (isSearchActive) 1 else 0) +
            (if (qrSvgForModal != null) 1 else 0) +
            (if (isSelectionMode) 1 else 0) +
            (if (renameDialog != null) 1 else 0) +
            (if (deleteDialog != null) 1 else 0) +
            (if (destinationPicker != null) 1 else 0) +
            (if (overwriteConfirm != null) 1 else 0) +
            (if (createFolderDialog != null) 1 else 0) +
            (if (textEditor != null) 1 else 0) +
            (if (collectionShareDialog != null) 1 else 0) +
            (if (filePreviewDialog != null) 1 else 0) +
            (if (fileRequestDialog != null) 1 else 0)

    val hasLocalBackHandler: Boolean
        get() = localBackDepth > 0

    val backDepth: Int
        get() = currentPath.split('/').count { it.isNotEmpty() } + localBackDepth

    val canHandleBack: Boolean
        get() = backDepth > 0
}

private val EDITABLE_TEXT_EXTENSIONS = setOf(
    "txt", "md", "markdown", "json", "xml", "yaml", "yml", "toml", "ini", "cfg", "conf",
    "csv", "tsv", "log", "env", "sh", "bash", "zsh", "kt", "kts", "java", "rs", "py",
    "js", "mjs", "cjs", "ts", "tsx", "jsx", "css", "scss", "html", "htm", "sql", "c",
    "h", "cpp", "hpp", "go", "rb", "php", "swift", "gradle", "properties", "dockerfile",
    "gitignore", "editorconfig",
)

fun isEditableTextFile(item: FileItem): Boolean {
    if (item.isDirectory) return false
    val mime = item.mimeType?.lowercase()?.substringBefore(';')?.trim()
    if (mime != null && (
            mime.startsWith("text/") ||
                mime == "application/json" ||
                mime == "application/xml" ||
                mime == "application/javascript" ||
                mime == "application/x-yaml" ||
                mime == "application/toml"
            )
    ) {
        return true
    }
    val lowerName = item.name.lowercase()
    val ext = lowerName.substringAfterLast('.', missingDelimiterValue = "")
    return ext in EDITABLE_TEXT_EXTENSIONS || lowerName in setOf("readme", "license", "makefile", "dockerfile")
}

fun isMarkdownFile(item: FileItem): Boolean {
    if (item.isDirectory) return false
    val mime = item.mimeType?.lowercase()?.substringBefore(';')?.trim()
    if (mime == "text/markdown" || mime == "text/x-markdown") {
        return true
    }
    val ext = item.name.substringAfterLast('.', missingDelimiterValue = "").lowercase()
    return ext == "md" || ext == "markdown"
}

fun resolveParentPath(
    currentPath: String,
    parentPath: String?,
    breadcrumbs: List<Breadcrumb>,
): String? {
    val normalizedCurrent = currentPath.trim('/')
    if (normalizedCurrent.isEmpty()) return null
    if (parentPath != null) return parentPath.trim('/')
    if (breadcrumbs.size > 1) return breadcrumbs[breadcrumbs.lastIndex - 1].path.trim('/')
    return normalizedCurrent.substringBeforeLast('/', missingDelimiterValue = "")
}

fun isPreviewableFile(item: FileItem): Boolean {
    if (item.isDirectory) return false
    val mime = item.mimeType?.lowercase()?.substringBefore(';')?.trim().orEmpty()
    val ext = item.name.substringAfterLast('.', missingDelimiterValue = "").lowercase()
    return mime.startsWith("image/") ||
        mime.startsWith("video/") ||
        mime.startsWith("audio/") ||
        mime == "application/pdf" ||
        ext in setOf("jpg", "jpeg", "png", "gif", "webp", "avif", "bmp", "mp4", "webm", "mov", "mp3", "wav", "ogg", "m4a", "flac", "pdf")
}

sealed interface FilesEvent {
    data class ShowMessage(
        val type: MessageType,
        val count: Int = 1,
        val secondaryCount: Int = 0,
    ) : FilesEvent {
        enum class MessageType {
            LINK_COPIED,
            SHARE_CREATED,
            COLLECTION_CREATED,
            REQUEST_CREATED,
            FILE_RENAMED,
            FILES_DELETED,
            FILES_COPIED,
            FILES_MOVED,
            FOLDER_CREATED,
            FILES_UPLOADED,
            FILE_SAVED,
        }
    }
    data class OpenUrl(val url: String) : FilesEvent
}

internal fun AppError.toFilesUiError(): UiError = when (this) {
    AppError.Unauthorized, AppError.TokenExpired -> UiError(ErrorMessageKey.UNAUTHORIZED)
    AppError.ForbiddenPath -> UiError(ErrorMessageKey.FORBIDDEN_PATH)
    is AppError.ReadOnly -> UiError(ErrorMessageKey.READ_ONLY)
    AppError.NotFound -> UiError(ErrorMessageKey.NOT_FOUND)
    is AppError.AlreadyExists -> UiError(ErrorMessageKey.ALREADY_EXISTS)
    is AppError.Conflict -> UiError(ErrorMessageKey.CONFLICT)
    AppError.PayloadTooLarge -> UiError(ErrorMessageKey.PAYLOAD_TOO_LARGE)
    is AppError.InvalidOperation -> UiError(ErrorMessageKey.INVALID_OPERATION)
    AppError.SlugAlreadyExists -> UiError(ErrorMessageKey.SLUG_ALREADY_EXISTS)
    AppError.ReservedSlug -> UiError(ErrorMessageKey.RESERVED_SLUG)
    AppError.InvalidSlugFormat -> UiError(ErrorMessageKey.INVALID_SLUG_FORMAT)
    AppError.RootAlreadyExists -> UiError(ErrorMessageKey.ROOT_ALREADY_EXISTS)
    AppError.RateLimited -> UiError(ErrorMessageKey.RATE_LIMITED)
    AppError.NetworkError -> UiError(ErrorMessageKey.NETWORK_ERROR)
    AppError.TimeoutError -> UiError(ErrorMessageKey.TIMEOUT_ERROR)
    is AppError.ServerError -> UiError(ErrorMessageKey.SERVER_ERROR, statusCode)
    is AppError.ValidationError -> if (field == "path") {
        UiError(ErrorMessageKey.REQUIRED_FIELDS)
    } else {
        UiError(ErrorMessageKey.GENERIC)
    }
    else -> UiError(ErrorMessageKey.GENERIC)
}

internal fun ShareOutcome.toMessageTypeOrNull(): FilesEvent.ShowMessage.MessageType? = when (this) {
    ShareOutcome.COPIED_TO_CLIPBOARD -> FilesEvent.ShowMessage.MessageType.LINK_COPIED
    ShareOutcome.OPENED_NATIVE_SHEET -> null
}
