package fr.passerelle.client.core.data.remote.dto

import fr.passerelle.client.core.domain.model.CreateFileRequestParams
import fr.passerelle.client.core.domain.model.FileRequest
import fr.passerelle.client.core.domain.model.UpdateFileRequestParams
import kotlinx.serialization.Serializable
import kotlin.time.Instant

@Serializable
internal data class FileRequestDto(
    val id: String,
    val slug: String,
    val publicUrl: String,
    val title: String,
    val description: String? = null,
    val destinationPath: String,
    val hasPassword: Boolean = false,
    val expiresAt: String? = null,
    val maxFiles: Long? = null,
    val uploadedFilesCount: Long = 0L,
    val maxFileSizeBytes: Long? = null,
    val maxTotalBytes: Long? = null,
    val uploadedTotalBytes: Long = 0L,
    val allowedExtensions: List<String> = emptyList(),
    val isRevoked: Boolean = false,
    val isActive: Boolean = true,
    val createdAt: String,
    val lastUploadAt: String? = null,
    val createdByUsername: String? = null,
)

@Serializable
internal data class CreateFileRequestBodyDto(
    val destinationPath: String,
    val title: String,
    val description: String? = null,
    val customSlug: String? = null,
    val password: String? = null,
    val expiresInSeconds: Long? = null,
    val maxFiles: Long? = null,
    val maxFileSizeBytes: Long? = null,
    val maxTotalBytes: Long? = null,
    val allowedExtensions: List<String>? = null,
)

@Serializable
internal data class UpdateFileRequestBodyDto(
    val title: String? = null,
    val description: String? = null,
    val clearDescription: Boolean = false,
    val isRevoked: Boolean? = null,
    val expiresAt: String? = null,
    val clearExpiration: Boolean = false,
    val maxFiles: Long? = null,
    val clearMaxFiles: Boolean = false,
    val maxFileSizeBytes: Long? = null,
    val clearMaxFileSizeBytes: Boolean = false,
    val maxTotalBytes: Long? = null,
    val clearMaxTotalBytes: Boolean = false,
    val allowedExtensions: List<String>? = null,
    val clearAllowedExtensions: Boolean = false,
    val newPassword: String? = null,
    val clearPassword: Boolean = false,
)

internal fun FileRequestDto.toDomain(): FileRequest = FileRequest(
    id = id,
    slug = slug,
    publicUrl = publicUrl,
    title = title,
    description = description,
    destinationPath = destinationPath,
    hasPassword = hasPassword,
    expiresAt = expiresAt?.let { Instant.parse(it) },
    maxFiles = maxFiles,
    uploadedFilesCount = uploadedFilesCount,
    maxFileSizeBytes = maxFileSizeBytes,
    maxTotalBytes = maxTotalBytes,
    uploadedTotalBytes = uploadedTotalBytes,
    allowedExtensions = allowedExtensions,
    isRevoked = isRevoked,
    isActive = isActive,
    createdAt = Instant.parse(createdAt),
    lastUploadAt = lastUploadAt?.let { Instant.parse(it) },
    createdByUsername = createdByUsername,
)

internal fun CreateFileRequestParams.toDto(): CreateFileRequestBodyDto = CreateFileRequestBodyDto(
    destinationPath = destinationPath,
    title = title,
    description = description,
    customSlug = customSlug,
    password = password,
    expiresInSeconds = expiresInSeconds,
    maxFiles = maxFiles,
    maxFileSizeBytes = maxFileSizeBytes,
    maxTotalBytes = maxTotalBytes,
    allowedExtensions = allowedExtensions.takeIf { it.isNotEmpty() },
)

internal fun UpdateFileRequestParams.toDto(): UpdateFileRequestBodyDto = UpdateFileRequestBodyDto(
    title = title,
    description = description,
    clearDescription = clearDescription,
    isRevoked = isRevoked,
    expiresAt = expiresAt?.toString(),
    clearExpiration = clearExpiration,
    maxFiles = maxFiles,
    clearMaxFiles = clearMaxFiles,
    maxFileSizeBytes = maxFileSizeBytes,
    clearMaxFileSizeBytes = clearMaxFileSizeBytes,
    maxTotalBytes = maxTotalBytes,
    clearMaxTotalBytes = clearMaxTotalBytes,
    allowedExtensions = allowedExtensions,
    clearAllowedExtensions = clearAllowedExtensions,
    newPassword = newPassword,
    clearPassword = clearPassword,
)
