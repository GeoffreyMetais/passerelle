package fr.passerelle.client.core.domain.model

import kotlin.time.Instant

data class FileRequest(
    val id: String,
    val slug: String,
    val publicUrl: String,
    val title: String,
    val description: String? = null,
    val destinationPath: String,
    val hasPassword: Boolean = false,
    val expiresAt: Instant? = null,
    val maxFiles: Long? = null,
    val uploadedFilesCount: Long = 0L,
    val maxFileSizeBytes: Long? = null,
    val maxTotalBytes: Long? = null,
    val uploadedTotalBytes: Long = 0L,
    val allowedExtensions: List<String> = emptyList(),
    val isRevoked: Boolean = false,
    val isActive: Boolean = true,
    val createdAt: Instant,
    val lastUploadAt: Instant? = null,
    val createdByUsername: String? = null,
)

data class CreateFileRequestParams(
    val destinationPath: String,
    val title: String,
    val description: String? = null,
    val customSlug: String? = null,
    val password: String? = null,
    val expiresInSeconds: Long? = null,
    val maxFiles: Long? = null,
    val maxFileSizeBytes: Long? = null,
    val maxTotalBytes: Long? = null,
    val allowedExtensions: List<String> = emptyList(),
)

data class UpdateFileRequestParams(
    val id: String,
    val title: String? = null,
    val description: String? = null,
    val clearDescription: Boolean = false,
    val isRevoked: Boolean? = null,
    val expiresAt: Instant? = null,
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
