package fr.passerelle.client.core.data.remote.dto

import kotlinx.serialization.Serializable

@Serializable
internal data class ApiErrorDto(
    val code: String,
    val message: String,
)

@Serializable
internal data class LoginRequestDto(
    val username: String,
    val password: String,
    val deviceName: String,
)

@Serializable
internal data class RefreshRequestDto(
    val refreshToken: String,
)

@Serializable
internal data class AuthStatusDto(
    val needsSetup: Boolean,
)

@Serializable
internal data class UserSummaryDto(
    val id: String,
    val username: String,
    val role: String,
)

@Serializable
internal data class UserRootPermissionDto(
    val rootName: String,
    val canWrite: Boolean,
)

@Serializable
internal data class CurrentUserDto(
    val id: String,
    val username: String,
    val role: String,
    val rootPermissions: List<UserRootPermissionDto> = emptyList(),
    val twoFactorEnabled: Boolean = false,
    val totpEnabled: Boolean = false,
    val securityKeyCount: Int = 0,
    val recoveryCodesRemaining: Int = 0,
    val requireTwoFactor: Boolean = false,
    val twoFactorEnforced: Boolean = false,
    val createdAt: String,
)

@Serializable
internal data class ChangePasswordRequestDto(
    val currentPassword: String,
    val newPassword: String,
)

@Serializable
internal data class SessionDto(
    val id: String,
    val deviceName: String,
    val createdAt: String,
    val expiresAt: String,
    val isCurrent: Boolean,
)

@Serializable
internal data class SessionsResponseDto(
    val sessions: List<SessionDto>,
)

@Serializable
internal data class InvitePreviewDto(
    val role: String,
    val rootPermissions: List<UserRootPermissionDto> = emptyList(),
    val expiresAt: String,
)

@Serializable
internal data class UserAccountDto(
    val id: String,
    val username: String,
    val role: String,
    val isActive: Boolean,
    val twoFactorEnabled: Boolean = false,
    val requireTwoFactor: Boolean = false,
    val rootPermissions: List<UserRootPermissionDto> = emptyList(),
    val createdAt: String,
)

@Serializable
internal data class UsersResponseDto(
    val users: List<UserAccountDto>,
)

@Serializable
internal data class CreateUserRequestDto(
    val username: String,
    val password: String,
    val role: String,
    val requireTwoFactor: Boolean = false,
    val rootPermissions: List<UserRootPermissionDto> = emptyList(),
)

@Serializable
internal data class UpdateUserRequestDto(
    val role: String? = null,
    val isActive: Boolean? = null,
    val requireTwoFactor: Boolean? = null,
    val rootPermissions: List<UserRootPermissionDto>? = null,
)

@Serializable
internal data class ResetPasswordRequestDto(
    val newPassword: String,
)

@Serializable
internal data class InviteDto(
    val id: String,
    val role: String,
    val rootPermissions: List<UserRootPermissionDto> = emptyList(),
    val expiresAt: String,
    val createdAt: String,
)

@Serializable
internal data class InvitesResponseDto(
    val invites: List<InviteDto>,
)

@Serializable
internal data class CreateInviteRequestDto(
    val role: String,
    val rootPermissions: List<UserRootPermissionDto> = emptyList(),
    val expiresInSeconds: Long? = null,
)

@Serializable
internal data class CreatedInviteDto(
    val id: String,
    val token: String,
    val role: String,
    val rootPermissions: List<UserRootPermissionDto> = emptyList(),
    val expiresAt: String,
    val createdAt: String,
)

@Serializable
internal data class AuthSessionDto(
    val accessToken: String,
    val refreshToken: String,
    val expiresInSeconds: Long,
    val publicBaseUrl: String,
    val user: UserSummaryDto? = null,
)

@Serializable
internal data class BreadcrumbDto(
    val name: String,
    val path: String,
)

@Serializable
internal data class FileItemDto(
    val name: String,
    val path: String,
    val isDirectory: Boolean,
    val sizeBytes: Long? = null,
    val modifiedAt: String,
    val mimeType: String? = null,
    val hasThumbnail: Boolean,
    val activeShareCount: Int,
    val isWritable: Boolean = true,
)

@Serializable
internal data class DirectoryContentDto(
    val currentPath: String,
    val parentPath: String? = null,
    val isWritable: Boolean = true,
    val breadcrumbs: List<BreadcrumbDto>,
    val entries: List<FileItemDto>,
)

@Serializable
internal data class RenameFileRequestDto(
    val path: String,
    val newName: String,
    val overwrite: Boolean = false,
)

@Serializable
internal data class FileRenameResultDto(
    val entry: FileItemDto,
    val updatedShareCount: Long,
)

@Serializable
internal data class FilePathsRequestDto(
    val paths: List<String>,
)

@Serializable
internal data class FileDeletePreviewDto(
    val affectedShareCount: Long,
)

@Serializable
internal data class FileDeleteResultDto(
    val deletedCount: Long,
    val revokedShareCount: Long,
)

@Serializable
internal data class TransferFilesRequestDto(
    val paths: List<String>,
    val destinationDir: String,
    val overwrite: Boolean = false,
)

@Serializable
internal data class FileCopyResultDto(
    val entries: List<FileItemDto>,
)

@Serializable
internal data class FileMoveResultDto(
    val entries: List<FileItemDto>,
    val updatedShareCount: Long,
)

@Serializable
internal data class CreateDirectoryRequestDto(
    val parentPath: String,
    val name: String,
)

@Serializable
internal data class SingleEntryResponseDto(
    val entry: FileItemDto,
)

@Serializable
internal data class UploadFilesResponseDto(
    val entries: List<FileItemDto>,
)

@Serializable
internal data class FileTextContentDto(
    val path: String,
    val name: String,
    val content: String,
    val sizeBytes: Long,
    val modifiedAt: String,
    val isWritable: Boolean = true,
)

@Serializable
internal data class WriteTextFileRequestDto(
    val path: String,
    val content: String,
    val expectedModifiedAt: String? = null,
)

@Serializable
internal data class SearchResponseDto(
    val query: String,
    val results: List<FileItemDto>,
    val totalCount: Int = results.size,
    val truncated: Boolean = false,
)

@Serializable
internal data class DownloadTicketRequestDto(
    val path: String,
)

@Serializable
internal data class DownloadTicketResponseDto(
    val ticket: String,
    val expiresInSeconds: Long,
)

@Serializable
internal data class ShareDto(
    val id: String,
    val slug: String,
    val publicUrl: String,
    val directDownloadUrl: String,
    val targetName: String,
    val relativePath: String,
    val isDirectory: Boolean,
    val kind: String = "file",
    val allowFolderBrowse: Boolean = true,
    val collectionItemCount: Int = 0,
    val fileSizeBytes: Long? = null,
    val mimeType: String? = null,
    val isMarkdown: Boolean = false,
    val isEncrypted: Boolean = false,
    val encryptionMode: String? = null,
    val encryptionIv: String? = null,
    val encryptionSalt: String? = null,
    val hasPassword: Boolean,
    val expiresAt: String? = null,
    val maxDownloads: Int? = null,
    val downloadCount: Int,
    val isRevoked: Boolean,
    val isActive: Boolean,
    val createdAt: String,
    val lastAccessedAt: String? = null,
    val createdByUsername: String? = null,
)

@Serializable
internal data class SharesResponseDto(
    val shares: List<ShareDto>,
)

@Serializable
internal data class CreateShareRequestDto(
    val relativePath: String,
    val customSlug: String? = null,
    val password: String? = null,
    val expiresInSeconds: Long? = null,
    val maxDownloads: Int? = null,
    val allowFolderBrowse: Boolean = true,
)

@Serializable
internal data class CreateCollectionShareRequestDto(
    val paths: List<String>,
    val title: String? = null,
    val customSlug: String? = null,
    val password: String? = null,
    val expiresInSeconds: Long? = null,
    val maxDownloads: Int? = null,
)

@Serializable
internal data class CreateTextShareRequestDto(
    val content: String,
    val title: String? = null,
    val isMarkdown: Boolean = false,
    val isEncrypted: Boolean = false,
    val encryptionMode: String? = null,
    val encryptionIv: String? = null,
    val encryptionSalt: String? = null,
    val customSlug: String? = null,
    val password: String? = null,
    val expiresInSeconds: Long? = null,
    val maxDownloads: Long? = null,
)

@Serializable
internal data class UpdateShareRequestDto(
    val isRevoked: Boolean? = null,
    val expiresAt: String? = null,
    val clearExpiration: Boolean = false,
    val maxDownloads: Int? = null,
    val clearMaxDownloads: Boolean = false,
    val newPassword: String? = null,
    val clearPassword: Boolean = false,
    val allowFolderBrowse: Boolean? = null,
)

@Serializable
internal data class RootFolderDto(
    val id: String? = null,
    val name: String,
    val path: String,
    val isStatic: Boolean,
    val isReadOnly: Boolean = false,
    val isOsReadOnly: Boolean = false,
    val createdAt: String? = null,
)

@Serializable
internal data class RootFoldersResponseDto(
    val roots: List<RootFolderDto>,
)

@Serializable
internal data class CreateRootFolderRequestDto(
    val name: String? = null,
    val path: String,
    val isReadOnly: Boolean = false,
)

@Serializable
internal data class UpdateRootFolderRequestDto(
    val isReadOnly: Boolean,
)

