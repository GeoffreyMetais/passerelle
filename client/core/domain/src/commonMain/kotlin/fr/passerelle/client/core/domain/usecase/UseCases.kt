package fr.passerelle.client.core.domain.usecase

import fr.passerelle.client.core.domain.error.AppError
import fr.passerelle.client.core.domain.error.Resource
import fr.passerelle.client.core.domain.model.CreateShareParams
import fr.passerelle.client.core.domain.model.DirectoryContent
import fr.passerelle.client.core.domain.model.FileItem
import fr.passerelle.client.core.domain.model.EncryptionMode
import fr.passerelle.client.core.domain.model.LoginResult
import fr.passerelle.client.core.domain.model.Share
import fr.passerelle.client.core.domain.model.ShareLink
import fr.passerelle.client.core.domain.model.SortDirection
import fr.passerelle.client.core.domain.model.SortOption
import fr.passerelle.client.core.domain.model.UpdateShareParams
import fr.passerelle.client.core.domain.repository.AuthRepository
import fr.passerelle.client.core.domain.repository.FileRepository
import fr.passerelle.client.core.domain.repository.ShareRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

class LoginUseCase(
    private val authRepository: AuthRepository,
) {
    suspend operator fun invoke(
        serverUrl: String,
        username: String,
        password: String,
        deviceName: String,
    ): Resource<LoginResult> {
        val normalizedUrl = normalizeServerUrl(serverUrl)
            ?: return Resource.Error(AppError.ValidationError("serverUrl", "Invalid URL scheme"))
        val normalizedUser = username.trim()
        if (normalizedUser.isEmpty()) {
            return Resource.Error(AppError.ValidationError("username", "Username is required"))
        }
        if (password.isEmpty()) {
            return Resource.Error(AppError.ValidationError("password", "Password is required"))
        }
        return authRepository.login(
            serverUrl = normalizedUrl,
            username = normalizedUser,
            password = password,
            deviceName = deviceName,
        )
    }

    companion object {
        fun normalizeServerUrl(raw: String): String? {
            val trimmed = raw.trim()
            if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() }) {
                return null
            }
            val withScheme = when {
                trimmed.startsWith("https://", ignoreCase = true) ->
                    "https://" + trimmed.substring("https://".length)
                trimmed.startsWith("http://", ignoreCase = true) ->
                    "http://" + trimmed.substring("http://".length)
                trimmed.contains("://") -> return null
                trimmed.startsWith("/") || trimmed.startsWith(":") -> return null
                else -> "https://$trimmed"
            }.trimEnd('/')
            val hostPart = withScheme.substringAfter("://", missingDelimiterValue = "")
            if (hostPart.isEmpty() || hostPart.startsWith("/")) {
                return null
            }
            return withScheme
        }
    }
}

class LogoutUseCase(
    private val authRepository: AuthRepository,
) {
    suspend operator fun invoke(): Resource<Unit> = authRepository.logout()
}

class ObserveAuthStateUseCase(
    private val authRepository: AuthRepository,
) {
    operator fun invoke(): StateFlow<Boolean> = authRepository.observeIsAuthenticated()
}

class GetCachedRootDirectoryUseCase(
    private val fileRepository: FileRepository,
) {
    operator fun invoke(): DirectoryContent? = fileRepository.getCachedRootDirectory()
}

class GetCachedDirectoryUseCase(
    private val fileRepository: FileRepository,
) {
    operator fun invoke(
        path: String = "",
        sortBy: SortOption = SortOption.NAME,
        sortOrder: SortDirection = SortDirection.ASC,
        showHidden: Boolean = false,
    ): DirectoryContent? = fileRepository.getCachedDirectory(
        path = path.trim().trim('/'),
        sortBy = sortBy,
        sortOrder = sortOrder,
        showHidden = showHidden,
    )
}

class BrowseDirectoryUseCase(
    private val fileRepository: FileRepository,
) {
    suspend operator fun invoke(
        path: String = "",
        sortBy: SortOption = SortOption.NAME,
        sortOrder: SortDirection = SortDirection.ASC,
        showHidden: Boolean = false,
    ): Resource<DirectoryContent> {
        val normalizedPath = path.trim().trim('/')
        return fileRepository.browse(
            path = normalizedPath,
            sortBy = sortBy,
            sortOrder = sortOrder,
            showHidden = showHidden,
        )
    }
}

class SearchFilesUseCase(
    private val fileRepository: FileRepository,
) {
    suspend operator fun invoke(
        query: String,
        path: String = "",
        showHidden: Boolean = false,
        category: fr.passerelle.client.core.domain.model.FileCategory? = null,
        sortBy: SortOption = SortOption.NAME,
        sortOrder: SortDirection = SortDirection.ASC,
        limit: Int? = null,
        refresh: Boolean = false,
    ): Resource<fr.passerelle.client.core.domain.model.SearchResult> {
        val trimmedQuery = query.trim()
        if (trimmedQuery.isEmpty()) {
            return Resource.Error(AppError.ValidationError("query", "Search query cannot be blank"))
        }
        return fileRepository.search(
            query = trimmedQuery,
            path = path.trim().trim('/'),
            showHidden = showHidden,
            category = category,
            sortBy = sortBy,
            sortOrder = sortOrder,
            limit = limit,
            refresh = refresh,
        )
    }
}

class CreateShareUseCase(
    private val shareRepository: ShareRepository,
) {
    suspend operator fun invoke(params: CreateShareParams): Resource<ShareLink> {
        val normalizedPath = params.relativePath.trim().trim('/')
        val normalizedSlug = params.customSlug?.trim()?.takeIf { it.isNotEmpty() }
        if (normalizedSlug != null) {
            if (normalizedSlug.lowercase() in RESERVED_SLUGS) {
                return Resource.Error(AppError.ReservedSlug)
            }
            if (!SLUG_REGEX.matches(normalizedSlug)) {
                return Resource.Error(AppError.InvalidSlugFormat)
            }
        }
        if (params.expiresInSeconds != null && params.expiresInSeconds <= 0L) {
            return Resource.Error(AppError.ValidationError("expiresInSeconds", "Must be positive"))
        }
        if (params.maxDownloads != null && params.maxDownloads <= 0) {
            return Resource.Error(AppError.ValidationError("maxDownloads", "Must be positive"))
        }
        val normalizedPassword = params.password?.takeIf { it.isNotEmpty() }
        return shareRepository.createShare(
            params.copy(
                relativePath = normalizedPath,
                customSlug = normalizedSlug,
                password = normalizedPassword,
            )
        )
    }

    companion object {
        private val SLUG_REGEX = Regex("^[a-zA-Z0-9_-]{3,64}$")
        val RESERVED_SLUGS = setOf("api", "d", "r", "health", "assets", "robots.txt", "favicon.ico")
    }
}

class CreateCollectionShareUseCase(
    private val shareRepository: ShareRepository,
) {
    suspend operator fun invoke(
        params: fr.passerelle.client.core.domain.model.CreateCollectionShareParams,
    ): Resource<ShareLink> {
        val normalizedPaths = params.paths
            .map { it.trim().trim('/') }
            .filter { it.isNotEmpty() }
            .distinct()
        if (normalizedPaths.isEmpty()) {
            return Resource.Error(AppError.ValidationError("paths", "Select at least one item"))
        }
        val normalizedSlug = params.customSlug?.trim()?.takeIf { it.isNotEmpty() }
        if (normalizedSlug != null) {
            if (normalizedSlug.lowercase() in CreateShareUseCase.RESERVED_SLUGS) {
                return Resource.Error(AppError.ReservedSlug)
            }
            if (!SLUG_REGEX.matches(normalizedSlug)) {
                return Resource.Error(AppError.InvalidSlugFormat)
            }
        }
        if (params.expiresInSeconds != null && params.expiresInSeconds <= 0L) {
            return Resource.Error(AppError.ValidationError("expiresInSeconds", "Must be positive"))
        }
        if (params.maxDownloads != null && params.maxDownloads <= 0) {
            return Resource.Error(AppError.ValidationError("maxDownloads", "Must be positive"))
        }
        return shareRepository.createCollectionShare(
            params.copy(
                paths = normalizedPaths,
                title = params.title?.trim()?.takeIf { it.isNotEmpty() },
                customSlug = normalizedSlug,
                password = params.password?.takeIf { it.isNotEmpty() },
            )
        )
    }

    companion object {
        private val SLUG_REGEX = Regex("^[a-zA-Z0-9_-]{3,64}$")
    }
}

class CreateTextShareUseCase(
    private val shareRepository: ShareRepository,
) {
    suspend operator fun invoke(
        content: String,
        title: String? = null,
        isMarkdown: Boolean = false,
        isEncrypted: Boolean = false,
        encryptionMode: EncryptionMode? = null,
        encryptionIv: String? = null,
        encryptionSalt: String? = null,
        customSlug: String? = null,
        password: String? = null,
        expiresInSeconds: Long? = null,
        maxDownloads: Long? = null,
    ): Resource<Share> {
        if (content.encodeToByteArray().size > 1024 * 1024) {
            return Resource.Error(AppError.PayloadTooLarge)
        }
        val normalizedSlug = customSlug?.trim()?.takeIf { it.isNotEmpty() }
        if (normalizedSlug != null) {
            if (normalizedSlug.lowercase() in CreateShareUseCase.RESERVED_SLUGS) {
                return Resource.Error(AppError.ReservedSlug)
            }
            if (!SLUG_REGEX.matches(normalizedSlug)) {
                return Resource.Error(AppError.InvalidSlugFormat)
            }
        }
        if (expiresInSeconds != null && expiresInSeconds <= 0L) {
            return Resource.Error(AppError.ValidationError("expiresInSeconds", "Must be positive"))
        }
        if (maxDownloads != null && maxDownloads <= 0L) {
            return Resource.Error(AppError.ValidationError("maxDownloads", "Must be positive"))
        }
        val normalizedPassword = password?.takeIf { it.isNotEmpty() }
        return shareRepository.createTextShare(
            content = content,
            title = title?.trim()?.takeIf { it.isNotEmpty() },
            isMarkdown = isMarkdown,
            isEncrypted = isEncrypted,
            encryptionMode = encryptionMode,
            encryptionIv = encryptionIv,
            encryptionSalt = encryptionSalt,
            customSlug = normalizedSlug,
            password = normalizedPassword,
            expiresInSeconds = expiresInSeconds,
            maxDownloads = maxDownloads,
        )
    }

    companion object {
        private val SLUG_REGEX = Regex("^[a-zA-Z0-9_-]{3,64}$")
    }
}

class UploadAndShareFileUseCase(
    private val shareRepository: ShareRepository,
) {
    suspend operator fun invoke(
        fileName: String,
        mimeType: String? = null,
        fileBytes: ByteArray,
        customSlug: String? = null,
        password: String? = null,
        expiresInSeconds: Long? = null,
        maxDownloads: Long? = null,
    ): Resource<Share> {
        val trimmedFileName = fileName.trim()
        if (trimmedFileName.isEmpty()) {
            return Resource.Error(AppError.ValidationError("fileName", "File name is required"))
        }
        if (fileBytes.size > 1024L * 1024L * 1024L) {
            return Resource.Error(AppError.PayloadTooLarge)
        }
        val normalizedSlug = customSlug?.trim()?.takeIf { it.isNotEmpty() }
        if (normalizedSlug != null) {
            if (normalizedSlug.lowercase() in CreateShareUseCase.RESERVED_SLUGS) {
                return Resource.Error(AppError.ReservedSlug)
            }
            if (!SLUG_REGEX.matches(normalizedSlug)) {
                return Resource.Error(AppError.InvalidSlugFormat)
            }
        }
        if (expiresInSeconds != null && expiresInSeconds <= 0L) {
            return Resource.Error(AppError.ValidationError("expiresInSeconds", "Must be positive"))
        }
        if (maxDownloads != null && maxDownloads <= 0L) {
            return Resource.Error(AppError.ValidationError("maxDownloads", "Must be positive"))
        }
        val normalizedPassword = password?.takeIf { it.isNotEmpty() }
        return shareRepository.uploadAndShareFile(
            fileName = trimmedFileName,
            mimeType = mimeType?.trim()?.takeIf { it.isNotEmpty() },
            fileBytes = fileBytes,
            customSlug = normalizedSlug,
            password = normalizedPassword,
            expiresInSeconds = expiresInSeconds,
            maxDownloads = maxDownloads,
        )
    }

    companion object {
        private val SLUG_REGEX = Regex("^[a-zA-Z0-9_-]{3,64}$")
    }
}


class GetSharesUseCase(
    private val shareRepository: ShareRepository,
) {
    suspend operator fun invoke(
        path: String? = null,
        activeOnly: Boolean = false,
    ): Resource<List<ShareLink>> = shareRepository.getShares(
        path = path?.trim()?.trim('/'),
        activeOnly = activeOnly,
    )
}

class ObserveSharesUseCase(
    private val shareRepository: ShareRepository,
) {
    operator fun invoke(): Flow<List<ShareLink>> = shareRepository.observeShares()
}

class UpdateShareUseCase(
    private val shareRepository: ShareRepository,
) {
    suspend operator fun invoke(params: UpdateShareParams): Resource<ShareLink> {
        if (params.maxDownloads != null && params.maxDownloads <= 0) {
            return Resource.Error(AppError.ValidationError("maxDownloads", "Must be positive"))
        }
        return shareRepository.updateShare(params)
    }
}

class DeleteShareUseCase(
    private val shareRepository: ShareRepository,
) {
    suspend operator fun invoke(id: String): Resource<Unit> = shareRepository.deleteShare(id)
}

class GetShareQrSvgUseCase(
    private val shareRepository: ShareRepository,
) {
    suspend operator fun invoke(id: String): Resource<String> = shareRepository.getShareQrSvg(id)
}

class ObserveRootFoldersUseCase(
    private val rootFolderRepository: fr.passerelle.client.core.domain.repository.RootFolderRepository,
) {
    operator fun invoke(): StateFlow<List<fr.passerelle.client.core.domain.model.RootFolder>> =
        rootFolderRepository.observeRoots()
}

class GetRootFoldersUseCase(
    private val rootFolderRepository: fr.passerelle.client.core.domain.repository.RootFolderRepository,
) {
    suspend operator fun invoke(): Resource<List<fr.passerelle.client.core.domain.model.RootFolder>> =
        rootFolderRepository.getRoots()
}

class AddRootFolderUseCase(
    private val rootFolderRepository: fr.passerelle.client.core.domain.repository.RootFolderRepository,
) {
    suspend operator fun invoke(
        name: String? = null,
        path: String,
        isReadOnly: Boolean = false,
    ): Resource<fr.passerelle.client.core.domain.model.RootFolder> {
        val trimmedPath = path.trim()
        if (trimmedPath.isEmpty()) {
            return Resource.Error(AppError.ValidationError("path", "Path is required"))
        }
        val normalizedName = name?.trim()?.takeIf { it.isNotEmpty() }
        if (normalizedName != null) {
            if (
                normalizedName.length > 64 ||
                normalizedName == "." ||
                normalizedName == ".." ||
                normalizedName.contains('/') ||
                normalizedName.contains('\\') ||
                normalizedName.contains('\u0000')
            ) {
                return Resource.Error(AppError.ValidationError("name", "Invalid folder alias"))
            }
        }
        return rootFolderRepository.addRoot(
            name = normalizedName,
            path = trimmedPath,
            isReadOnly = isReadOnly,
        )
    }
}

class UpdateRootFolderUseCase(
    private val rootFolderRepository: fr.passerelle.client.core.domain.repository.RootFolderRepository,
) {
    suspend operator fun invoke(
        id: String,
        isReadOnly: Boolean,
    ): Resource<fr.passerelle.client.core.domain.model.RootFolder> {
        val trimmedId = id.trim()
        if (trimmedId.isEmpty()) {
            return Resource.Error(AppError.ValidationError("id", "Root ID is required"))
        }
        return rootFolderRepository.updateRootReadOnly(id = trimmedId, isReadOnly = isReadOnly)
    }
}

class DeleteRootFolderUseCase(
    private val rootFolderRepository: fr.passerelle.client.core.domain.repository.RootFolderRepository,
) {
    suspend operator fun invoke(id: String): Resource<Unit> = rootFolderRepository.deleteRoot(id)
}

class RenameFileUseCase(
    private val fileRepository: FileRepository,
) {
    suspend operator fun invoke(
        path: String,
        newName: String,
        overwrite: Boolean = false,
    ): Resource<fr.passerelle.client.core.domain.model.FileRenameResult> {
        val normalizedPath = path.trim().trim('/')
        if (normalizedPath.isEmpty()) {
            return Resource.Error(AppError.ValidationError("path", "Path is required"))
        }
        val normalizedName = newName.trim()
        if (
            normalizedName.isEmpty() ||
            normalizedName == "." ||
            normalizedName == ".." ||
            normalizedName.contains('/') ||
            normalizedName.contains('\\') ||
            normalizedName.contains('\u0000')
        ) {
            return Resource.Error(AppError.ValidationError("newName", "Invalid file name"))
        }
        return fileRepository.renameFile(
            path = normalizedPath,
            newName = normalizedName,
            overwrite = overwrite,
        )
    }
}

class PreviewDeleteFilesUseCase(
    private val fileRepository: FileRepository,
) {
    suspend operator fun invoke(
        paths: List<String>,
    ): Resource<fr.passerelle.client.core.domain.model.FileDeletePreview> {
        val normalizedPaths = paths.map { it.trim().trim('/') }.filter { it.isNotEmpty() }
        if (normalizedPaths.isEmpty()) {
            return Resource.Error(AppError.ValidationError("paths", "At least one path is required"))
        }
        return fileRepository.previewDelete(normalizedPaths)
    }
}

class DeleteFilesUseCase(
    private val fileRepository: FileRepository,
) {
    suspend operator fun invoke(
        paths: List<String>,
    ): Resource<fr.passerelle.client.core.domain.model.FileDeleteResult> {
        val normalizedPaths = paths.map { it.trim().trim('/') }.filter { it.isNotEmpty() }
        if (normalizedPaths.isEmpty()) {
            return Resource.Error(AppError.ValidationError("paths", "At least one path is required"))
        }
        return fileRepository.deleteFiles(normalizedPaths)
    }
}

class CopyFilesUseCase(
    private val fileRepository: FileRepository,
) {
    suspend operator fun invoke(
        paths: List<String>,
        destinationDir: String,
        overwrite: Boolean = false,
    ): Resource<List<FileItem>> {
        val normalizedPaths = paths.map { it.trim().trim('/') }.filter { it.isNotEmpty() }
        if (normalizedPaths.isEmpty()) {
            return Resource.Error(AppError.ValidationError("paths", "At least one path is required"))
        }
        return fileRepository.copyFiles(
            paths = normalizedPaths,
            destinationDir = destinationDir.trim().trim('/'),
            overwrite = overwrite,
        )
    }
}

class MoveFilesUseCase(
    private val fileRepository: FileRepository,
) {
    suspend operator fun invoke(
        paths: List<String>,
        destinationDir: String,
        overwrite: Boolean = false,
    ): Resource<fr.passerelle.client.core.domain.model.FileMoveResult> {
        val normalizedPaths = paths.map { it.trim().trim('/') }.filter { it.isNotEmpty() }
        if (normalizedPaths.isEmpty()) {
            return Resource.Error(AppError.ValidationError("paths", "At least one path is required"))
        }
        return fileRepository.moveFiles(
            paths = normalizedPaths,
            destinationDir = destinationDir.trim().trim('/'),
            overwrite = overwrite,
        )
    }
}

class CreateFolderUseCase(
    private val fileRepository: FileRepository,
) {
    suspend operator fun invoke(
        parentPath: String,
        name: String,
    ): Resource<FileItem> {
        val normalizedName = name.trim()
        if (
            normalizedName.isEmpty() ||
            normalizedName == "." ||
            normalizedName == ".." ||
            normalizedName.contains('/') ||
            normalizedName.contains('\\') ||
            normalizedName.contains('\u0000')
        ) {
            return Resource.Error(AppError.ValidationError("name", "Invalid folder name"))
        }
        return fileRepository.createDirectory(
            parentPath = parentPath.trim().trim('/'),
            name = normalizedName,
        )
    }
}

class UploadFilesToFolderUseCase(
    private val fileRepository: FileRepository,
) {
    suspend operator fun invoke(
        destinationDir: String,
        files: List<fr.passerelle.client.core.domain.model.UploadFilePayload>,
        overwrite: Boolean = false,
        onProgress: (fr.passerelle.client.core.domain.model.UploadProgress) -> Unit = {},
    ): Resource<List<FileItem>> {
        if (files.isEmpty()) {
            return Resource.Error(AppError.ValidationError("files", "At least one file is required"))
        }
        return fileRepository.uploadFiles(
            destinationDir = destinationDir.trim().trim('/'),
            files = files,
            overwrite = overwrite,
            onProgress = onProgress,
        )
    }
}

class ReadTextFileUseCase(
    private val fileRepository: FileRepository,
) {
    suspend operator fun invoke(
        path: String,
    ): Resource<fr.passerelle.client.core.domain.model.FileTextContent> {
        val normalizedPath = path.trim().trim('/')
        if (normalizedPath.isEmpty()) {
            return Resource.Error(AppError.ValidationError("path", "Path is required"))
        }
        return fileRepository.readTextFile(normalizedPath)
    }
}

class SaveTextFileUseCase(
    private val fileRepository: FileRepository,
) {
    suspend operator fun invoke(
        path: String,
        content: String,
        expectedModifiedAt: kotlin.time.Instant? = null,
    ): Resource<FileItem> {
        val normalizedPath = path.trim().trim('/')
        if (normalizedPath.isEmpty()) {
            return Resource.Error(AppError.ValidationError("path", "Path is required"))
        }
        return fileRepository.writeTextFile(
            path = normalizedPath,
            content = content,
            expectedModifiedAt = expectedModifiedAt,
        )
    }
}


