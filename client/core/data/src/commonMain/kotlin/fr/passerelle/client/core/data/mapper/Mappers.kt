package fr.passerelle.client.core.data.mapper

import fr.passerelle.client.core.data.remote.dto.AuthSessionDto
import fr.passerelle.client.core.data.remote.dto.BreadcrumbDto
import fr.passerelle.client.core.data.remote.dto.CreateShareRequestDto
import fr.passerelle.client.core.data.remote.dto.DirectoryContentDto
import fr.passerelle.client.core.data.remote.dto.FileDeletePreviewDto
import fr.passerelle.client.core.data.remote.dto.FileDeleteResultDto
import fr.passerelle.client.core.data.remote.dto.FileItemDto
import fr.passerelle.client.core.data.remote.dto.FileMoveResultDto
import fr.passerelle.client.core.data.remote.dto.FileRenameResultDto
import fr.passerelle.client.core.data.remote.dto.ShareDto
import fr.passerelle.client.core.data.remote.dto.UpdateShareRequestDto
import fr.passerelle.client.core.domain.model.AuthSession
import fr.passerelle.client.core.domain.model.Breadcrumb
import fr.passerelle.client.core.domain.model.CreateShareParams
import fr.passerelle.client.core.domain.model.DirectoryContent
import fr.passerelle.client.core.domain.model.FileDeletePreview
import fr.passerelle.client.core.domain.model.FileDeleteResult
import fr.passerelle.client.core.domain.model.FileItem
import fr.passerelle.client.core.domain.model.FileMoveResult
import fr.passerelle.client.core.domain.model.FileRenameResult
import fr.passerelle.client.core.domain.model.EncryptionMode
import fr.passerelle.client.core.domain.model.ShareKind
import fr.passerelle.client.core.domain.model.ShareLink
import fr.passerelle.client.core.domain.model.UpdateShareParams
import kotlinx.datetime.Instant

internal fun AuthSessionDto.toDomain(): AuthSession = AuthSession(
    accessToken = accessToken,
    refreshToken = refreshToken,
    expiresInSeconds = expiresInSeconds,
    publicBaseUrl = publicBaseUrl,
    user = user?.toDomain(),
)

internal fun fr.passerelle.client.core.data.remote.dto.UserSummaryDto.toDomain():
    fr.passerelle.client.core.domain.model.UserSummary =
    fr.passerelle.client.core.domain.model.UserSummary(
        id = id,
        username = username,
        role = fr.passerelle.client.core.domain.model.UserRole.fromApiValue(role),
    )

internal fun fr.passerelle.client.core.data.remote.dto.UserRootPermissionDto.toDomain():
    fr.passerelle.client.core.domain.model.UserRootPermission =
    fr.passerelle.client.core.domain.model.UserRootPermission(
        rootName = rootName,
        canWrite = canWrite,
    )

internal fun fr.passerelle.client.core.domain.model.UserRootPermission.toDto():
    fr.passerelle.client.core.data.remote.dto.UserRootPermissionDto =
    fr.passerelle.client.core.data.remote.dto.UserRootPermissionDto(
        rootName = rootName,
        canWrite = canWrite,
    )

internal fun fr.passerelle.client.core.data.remote.dto.CurrentUserDto.toDomain():
    fr.passerelle.client.core.domain.model.CurrentUser =
    fr.passerelle.client.core.domain.model.CurrentUser(
        id = id,
        username = username,
        role = fr.passerelle.client.core.domain.model.UserRole.fromApiValue(role),
        rootPermissions = rootPermissions.map { it.toDomain() },
        createdAt = Instant.parse(createdAt),
        totpEnabled = totpEnabled,
    )

internal fun fr.passerelle.client.core.data.remote.dto.SessionDto.toDomain():
    fr.passerelle.client.core.domain.model.UserSessionInfo =
    fr.passerelle.client.core.domain.model.UserSessionInfo(
        id = id,
        deviceName = deviceName,
        createdAt = Instant.parse(createdAt),
        expiresAt = Instant.parse(expiresAt),
        isCurrent = isCurrent,
    )

internal fun fr.passerelle.client.core.data.remote.dto.InvitePreviewDto.toDomain():
    fr.passerelle.client.core.domain.model.InvitePreview =
    fr.passerelle.client.core.domain.model.InvitePreview(
        role = fr.passerelle.client.core.domain.model.UserRole.fromApiValue(role),
        rootPermissions = rootPermissions.map { it.toDomain() },
        expiresAt = Instant.parse(expiresAt),
    )

internal fun fr.passerelle.client.core.data.remote.dto.UserAccountDto.toDomain():
    fr.passerelle.client.core.domain.model.UserAccount =
    fr.passerelle.client.core.domain.model.UserAccount(
        id = id,
        username = username,
        role = fr.passerelle.client.core.domain.model.UserRole.fromApiValue(role),
        isActive = isActive,
        rootPermissions = rootPermissions.map { it.toDomain() },
        createdAt = Instant.parse(createdAt),
        totpEnabled = totpEnabled,
    )

internal fun fr.passerelle.client.core.data.remote.dto.InviteDto.toDomain():
    fr.passerelle.client.core.domain.model.UserInvite =
    fr.passerelle.client.core.domain.model.UserInvite(
        id = id,
        role = fr.passerelle.client.core.domain.model.UserRole.fromApiValue(role),
        rootPermissions = rootPermissions.map { it.toDomain() },
        expiresAt = Instant.parse(expiresAt),
        createdAt = Instant.parse(createdAt),
    )

internal fun fr.passerelle.client.core.data.remote.dto.CreatedInviteDto.toDomain():
    fr.passerelle.client.core.domain.model.CreatedInvite =
    fr.passerelle.client.core.domain.model.CreatedInvite(
        id = id,
        token = token,
        role = fr.passerelle.client.core.domain.model.UserRole.fromApiValue(role),
        rootPermissions = rootPermissions.map { it.toDomain() },
        expiresAt = Instant.parse(expiresAt),
        createdAt = Instant.parse(createdAt),
    )

internal fun BreadcrumbDto.toDomain(): Breadcrumb = Breadcrumb(
    name = name,
    path = path,
)

internal fun FileItemDto.toDomain(): FileItem = FileItem(
    name = name,
    path = path,
    isDirectory = isDirectory,
    sizeBytes = sizeBytes,
    modifiedAt = Instant.parse(modifiedAt),
    mimeType = mimeType,
    hasThumbnail = hasThumbnail,
    activeShareCount = activeShareCount,
    isWritable = isWritable,
)

internal fun DirectoryContentDto.toDomain(): DirectoryContent = DirectoryContent(
    currentPath = currentPath,
    parentPath = parentPath,
    breadcrumbs = breadcrumbs.map { it.toDomain() },
    entries = entries.map { it.toDomain() },
    isWritable = isWritable,
)

internal fun FileRenameResultDto.toDomain(): FileRenameResult = FileRenameResult(
    entry = entry.toDomain(),
    updatedShareCount = updatedShareCount,
)

internal fun FileDeletePreviewDto.toDomain(): FileDeletePreview = FileDeletePreview(
    affectedShareCount = affectedShareCount,
)

internal fun FileDeleteResultDto.toDomain(): FileDeleteResult = FileDeleteResult(
    deletedCount = deletedCount,
    revokedShareCount = revokedShareCount,
)

internal fun FileMoveResultDto.toDomain(): FileMoveResult = FileMoveResult(
    entries = entries.map { it.toDomain() },
    updatedShareCount = updatedShareCount,
)

internal fun fr.passerelle.client.core.data.remote.dto.SearchResponseDto.toDomain():
    fr.passerelle.client.core.domain.model.SearchResult =
    fr.passerelle.client.core.domain.model.SearchResult(
        query = query,
        entries = results.map { it.toDomain() },
        totalCount = totalCount,
        truncated = truncated,
    )

internal fun ShareDto.toDomain(): ShareLink = ShareLink(
    id = id,
    slug = slug,
    publicUrl = publicUrl,
    directDownloadUrl = directDownloadUrl,
    targetName = targetName,
    relativePath = relativePath,
    isDirectory = isDirectory,
    kind = when (kind.lowercase()) {
        "uploadedfile", "uploaded_file" -> ShareKind.UPLOADED_FILE
        "text" -> ShareKind.TEXT
        else -> ShareKind.FILE
    },
    fileSizeBytes = fileSizeBytes,
    mimeType = mimeType,
    isMarkdown = isMarkdown,
    isEncrypted = isEncrypted,
    encryptionMode = encryptionMode?.let { mode ->
        EncryptionMode.entries.find { it.apiValue.equals(mode, ignoreCase = true) }
    },
    encryptionIv = encryptionIv,
    encryptionSalt = encryptionSalt,
    hasPassword = hasPassword,
    expiresAt = expiresAt?.let(Instant::parse),
    maxDownloads = maxDownloads,
    downloadCount = downloadCount,
    isRevoked = isRevoked,
    isActive = isActive,
    createdAt = Instant.parse(createdAt),
    lastAccessedAt = lastAccessedAt?.let(Instant::parse),
    createdByUsername = createdByUsername,
)

internal fun CreateShareParams.toDto(): CreateShareRequestDto = CreateShareRequestDto(
    relativePath = relativePath,
    customSlug = customSlug,
    password = password,
    expiresInSeconds = expiresInSeconds,
    maxDownloads = maxDownloads,
)

internal fun UpdateShareParams.toDto(): UpdateShareRequestDto = UpdateShareRequestDto(
    isRevoked = isRevoked,
    expiresAt = expiresAt?.toString(),
    clearExpiration = clearExpiration,
    maxDownloads = maxDownloads,
    clearMaxDownloads = clearMaxDownloads,
    newPassword = newPassword,
    clearPassword = clearPassword,
)

internal fun fr.passerelle.client.core.data.remote.dto.RootFolderDto.toDomain():
    fr.passerelle.client.core.domain.model.RootFolder =
    fr.passerelle.client.core.domain.model.RootFolder(
        id = id,
        name = name,
        path = path,
        isStatic = isStatic,
        createdAt = createdAt?.let(Instant::parse),
        isReadOnly = isReadOnly,
        isOsReadOnly = isOsReadOnly,
    )


internal fun fr.passerelle.client.core.data.remote.dto.TotpStatusDto.toDomain():
    fr.passerelle.client.core.domain.model.TotpStatus =
    fr.passerelle.client.core.domain.model.TotpStatus(
        enabled = enabled,
        pendingSetup = pendingSetup,
        unusedRecoveryCodes = unusedRecoveryCodes,
    )

internal fun fr.passerelle.client.core.data.remote.dto.TotpSetupDto.toDomain():
    fr.passerelle.client.core.domain.model.TotpSetup =
    fr.passerelle.client.core.domain.model.TotpSetup(
        secret = secret,
        otpauthUrl = otpauthUrl,
    )
