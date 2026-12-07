package fr.passerelle.client.core.domain.model

import kotlinx.datetime.Instant

data class AuthSession(
    val accessToken: String,
    val refreshToken: String,
    val expiresInSeconds: Long,
    val publicBaseUrl: String,
)

enum class SortOption(val apiValue: String) {
    NAME("name"),
    SIZE("size"),
    MODIFIED_AT("modifiedAt"),
}

enum class SortDirection(val apiValue: String) {
    ASC("asc"),
    DESC("desc"),
}

enum class FileCategory(val apiValue: String) {
    FOLDER("folder"),
    IMAGE("image"),
    VIDEO("video"),
    AUDIO("audio"),
    DOCUMENT("document"),
    ARCHIVE("archive"),
}

data class Breadcrumb(
    val name: String,
    val path: String,
)

data class FileItem(
    val name: String,
    val path: String,
    val isDirectory: Boolean,
    val sizeBytes: Long?,
    val modifiedAt: Instant,
    val mimeType: String?,
    val hasThumbnail: Boolean,
    val activeShareCount: Int,
    val isWritable: Boolean = true,
)

data class DirectoryContent(
    val currentPath: String,
    val parentPath: String?,
    val breadcrumbs: List<Breadcrumb>,
    val entries: List<FileItem>,
    val isWritable: Boolean = true,
)

data class FileRenameResult(
    val entry: FileItem,
    val updatedShareCount: Long,
)

data class FileDeletePreview(
    val affectedShareCount: Long,
)

data class FileDeleteResult(
    val deletedCount: Long,
    val revokedShareCount: Long,
)

data class FileMoveResult(
    val entries: List<FileItem>,
    val updatedShareCount: Long,
)

data class SearchResult(
    val query: String,
    val entries: List<FileItem>,
    val totalCount: Int,
    val truncated: Boolean,
)

enum class ShareKind(val apiValue: String) {
    FILE("file"),
    UPLOADED_FILE("uploadedFile"),
    TEXT("text"),
}

enum class EncryptionMode(val apiValue: String) {
    FRAGMENT_KEY("fragmentKey"),
    PASSPHRASE("passphrase"),
}

data class ShareLink(
    val id: String,
    val slug: String,
    val publicUrl: String,
    val directDownloadUrl: String,
    val targetName: String,
    val relativePath: String,
    val isDirectory: Boolean,
    val kind: ShareKind = ShareKind.FILE,
    val fileSizeBytes: Long? = null,
    val mimeType: String? = null,
    val isMarkdown: Boolean = false,
    val isEncrypted: Boolean = false,
    val encryptionMode: EncryptionMode? = null,
    val encryptionIv: String? = null,
    val encryptionSalt: String? = null,
    val hasPassword: Boolean,
    val expiresAt: Instant?,
    val maxDownloads: Int?,
    val downloadCount: Int,
    val isRevoked: Boolean,
    val isActive: Boolean,
    val createdAt: Instant,
    val lastAccessedAt: Instant?,
)

typealias Share = ShareLink


data class CreateShareParams(
    val relativePath: String,
    val customSlug: String? = null,
    val password: String? = null,
    val expiresInSeconds: Long? = null,
    val maxDownloads: Int? = null,
)

data class UpdateShareParams(
    val id: String,
    val isRevoked: Boolean? = null,
    val expiresAt: Instant? = null,
    val clearExpiration: Boolean = false,
    val maxDownloads: Int? = null,
    val clearMaxDownloads: Boolean = false,
    val newPassword: String? = null,
    val clearPassword: Boolean = false,
)

data class RootFolder(
    val id: String?,
    val name: String,
    val path: String,
    val isStatic: Boolean,
    val createdAt: Instant? = null,
    val isReadOnly: Boolean = false,
    val isOsReadOnly: Boolean = false,
)

