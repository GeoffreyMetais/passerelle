package fr.passerelle.client.core.domain.model

import kotlin.time.Instant

enum class UserRole(val apiValue: String) {
    ADMIN("admin"),
    USER("user"),
    ;

    val isAdmin: Boolean get() = this == ADMIN

    companion object {
        fun fromApiValue(raw: String): UserRole = when (raw.lowercase()) {
            "admin" -> ADMIN
            else -> USER
        }
    }
}

data class UserRootPermission(
    val rootName: String,
    val canWrite: Boolean,
)

data class UserSummary(
    val id: String,
    val username: String,
    val role: UserRole,
)

data class CurrentUser(
    val id: String,
    val username: String,
    val role: UserRole,
    val rootPermissions: List<UserRootPermission>,
    val createdAt: Instant,
    val twoFactorEnabled: Boolean = false,
    val totpEnabled: Boolean = false,
    val securityKeyCount: Int = 0,
    val recoveryCodesRemaining: Int = 0,
    val requireTwoFactor: Boolean = false,
    val twoFactorEnforced: Boolean = false,
)

data class AuthStatus(
    val needsSetup: Boolean,
)

data class UserAccount(
    val id: String,
    val username: String,
    val role: UserRole,
    val isActive: Boolean,
    val rootPermissions: List<UserRootPermission>,
    val createdAt: Instant,
    val twoFactorEnabled: Boolean = false,
    val requireTwoFactor: Boolean = false,
)

data class UserInvite(
    val id: String,
    val role: UserRole,
    val rootPermissions: List<UserRootPermission>,
    val expiresAt: Instant,
    val createdAt: Instant,
)

data class CreatedInvite(
    val id: String,
    val token: String,
    val role: UserRole,
    val rootPermissions: List<UserRootPermission>,
    val expiresAt: Instant,
    val createdAt: Instant,
)

data class InvitePreview(
    val role: UserRole,
    val rootPermissions: List<UserRootPermission>,
    val expiresAt: Instant,
)

data class UserSessionInfo(
    val id: String,
    val deviceName: String,
    val createdAt: Instant,
    val expiresAt: Instant,
    val isCurrent: Boolean,
)

data class AuthSession(
    val accessToken: String,
    val refreshToken: String,
    val expiresInSeconds: Long,
    val publicBaseUrl: String,
    val user: UserSummary? = null,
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

data class FileTextContent(
    val path: String,
    val name: String,
    val content: String,
    val sizeBytes: Long,
    val modifiedAt: Instant,
    val isWritable: Boolean,
)

data class UploadFilePayload(
    val name: String,
    val mimeType: String?,
    val bytes: ByteArray,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is UploadFilePayload) return false
        return name == other.name &&
            mimeType == other.mimeType &&
            bytes.contentEquals(other.bytes)
    }

    override fun hashCode(): Int {
        var result = name.hashCode()
        result = 31 * result + (mimeType?.hashCode() ?: 0)
        result = 31 * result + bytes.contentHashCode()
        return result
    }
}

data class UploadProgress(
    val completedFiles: Int,
    val totalFiles: Int,
    val currentFileName: String,
    val bytesSent: Long = 0L,
    val totalBytes: Long = 0L,
) {
    val fraction: Float
        get() = if (totalBytes > 0L) {
            (bytesSent.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
        } else if (totalFiles > 0) {
            (completedFiles.toFloat() / totalFiles.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
}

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
    COLLECTION("collection"),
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
    val allowFolderBrowse: Boolean = true,
    val collectionItemCount: Int = 0,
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
    val createdByUsername: String? = null,
)

typealias Share = ShareLink


data class CreateShareParams(
    val relativePath: String,
    val customSlug: String? = null,
    val password: String? = null,
    val expiresInSeconds: Long? = null,
    val maxDownloads: Int? = null,
    val allowFolderBrowse: Boolean = true,
)

data class CreateCollectionShareParams(
    val paths: List<String>,
    val title: String? = null,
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
    val allowFolderBrowse: Boolean? = null,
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

