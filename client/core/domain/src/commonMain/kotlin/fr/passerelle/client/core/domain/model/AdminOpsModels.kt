package fr.passerelle.client.core.domain.model

import kotlin.time.Instant

val KNOWN_AUDIT_EVENT_TYPES: List<String> = listOf(
    "auth.login",
    "auth.login_failed",
    "share.created",
    "share.downloaded",
    "share.revealed",
    "request.created",
    "request.uploaded",
    "user.created",
    "user.deleted",
    "file.deleted",
    "file.uploaded",
)

data class AuditEvent(
    val id: String,
    val createdAt: Instant,
    val eventType: String,
    val actorUserId: String? = null,
    val actorUsername: String? = null,
    val targetType: String? = null,
    val targetId: String? = null,
    val summary: String,
    val ipRedacted: String? = null,
    val metadata: Map<String, String> = emptyMap(),
)

data class AuditPage(
    val events: List<AuditEvent>,
    val nextCursor: String? = null,
)

enum class WebhookPreset(val wireValue: String) {
    GENERIC("generic"),
    NTFY("ntfy"),
    GOTIFY("gotify"),
    DISCORD("discord");

    companion object {
        fun fromWireValue(value: String): WebhookPreset =
            entries.firstOrNull { it.wireValue.equals(value, ignoreCase = true) } ?: GENERIC
    }
}

data class Webhook(
    val id: String,
    val name: String,
    val preset: WebhookPreset,
    val url: String,
    val hasSecret: Boolean = false,
    val events: List<String> = emptyList(),
    val isEnabled: Boolean = true,
    val lastStatus: Int? = null,
    val lastError: String? = null,
    val lastTriggeredAt: Instant? = null,
    val createdAt: Instant,
)

data class CreateWebhookParams(
    val name: String,
    val preset: WebhookPreset,
    val url: String,
    val secret: String? = null,
    val events: List<String>,
    val isEnabled: Boolean = true,
)

data class UpdateWebhookParams(
    val id: String,
    val name: String? = null,
    val preset: WebhookPreset? = null,
    val url: String? = null,
    val secret: String? = null,
    val clearSecret: Boolean = false,
    val events: List<String>? = null,
    val isEnabled: Boolean? = null,
)

data class WebhookTestResult(
    val ok: Boolean,
    val statusCode: Int? = null,
    val error: String? = null,
)

data class StorageStats(
    val dbBytes: Long,
    val uploadsBytes: Long,
    val thumbnailsBytes: Long,
    val expiredOrRevokedSharesCount: Long,
    val orphanUploadsCount: Long,
    val orphanUploadsBytes: Long,
)

data class StorageCleanupRequest(
    val purgeExpiredShares: Boolean = false,
    val purgeOrphanUploads: Boolean = false,
    val clearThumbnailCache: Boolean = false,
)

data class StorageCleanupResult(
    val freedBytes: Long,
    val removedItems: Long,
)
