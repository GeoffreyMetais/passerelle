package fr.passerelle.client.core.data.remote.dto

import fr.passerelle.client.core.domain.model.AuditEvent
import fr.passerelle.client.core.domain.model.AuditPage
import fr.passerelle.client.core.domain.model.CreateWebhookParams
import fr.passerelle.client.core.domain.model.StorageCleanupRequest
import fr.passerelle.client.core.domain.model.StorageCleanupResult
import fr.passerelle.client.core.domain.model.StorageStats
import fr.passerelle.client.core.domain.model.UpdateWebhookParams
import fr.passerelle.client.core.domain.model.Webhook
import fr.passerelle.client.core.domain.model.WebhookPreset
import fr.passerelle.client.core.domain.model.WebhookTestResult
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.time.Instant

@Serializable
internal data class AuditEventDto(
    val id: String,
    val createdAt: String,
    val eventType: String,
    val actorUserId: String? = null,
    val actorUsername: String? = null,
    val targetType: String? = null,
    val targetId: String? = null,
    val summary: String,
    val ipRedacted: String? = null,
    val metadata: JsonObject? = null,
)

@Serializable
internal data class AuditPageDto(
    val events: List<AuditEventDto> = emptyList(),
    val nextCursor: String? = null,
)

@Serializable
internal data class WebhookDto(
    val id: String,
    val name: String,
    val preset: String,
    val url: String,
    val hasSecret: Boolean = false,
    val events: List<String> = emptyList(),
    val isEnabled: Boolean = true,
    val lastStatus: Int? = null,
    val lastError: String? = null,
    val lastTriggeredAt: String? = null,
    val createdAt: String,
)

@Serializable
internal data class CreateWebhookBodyDto(
    val name: String,
    val preset: String,
    val url: String,
    val secret: String? = null,
    val events: List<String>,
    val isEnabled: Boolean = true,
)

@Serializable
internal data class UpdateWebhookBodyDto(
    val name: String? = null,
    val preset: String? = null,
    val url: String? = null,
    val secret: String? = null,
    val clearSecret: Boolean = false,
    val events: List<String>? = null,
    val isEnabled: Boolean? = null,
)

@Serializable
internal data class WebhookTestResultDto(
    val ok: Boolean,
    val statusCode: Int? = null,
    val error: String? = null,
)

@Serializable
internal data class StorageStatsDto(
    val dbBytes: Long = 0L,
    val uploadsBytes: Long = 0L,
    val thumbnailsBytes: Long = 0L,
    val expiredOrRevokedSharesCount: Long = 0L,
    val orphanUploadsCount: Long = 0L,
    val orphanUploadsBytes: Long = 0L,
)

@Serializable
internal data class StorageCleanupBodyDto(
    val purgeExpiredShares: Boolean,
    val purgeOrphanUploads: Boolean,
    val clearThumbnailCache: Boolean,
)

@Serializable
internal data class StorageCleanupResultDto(
    val freedBytes: Long = 0L,
    val removedItems: Long = 0L,
)

internal fun AuditEventDto.toDomain(): AuditEvent = AuditEvent(
    id = id,
    createdAt = Instant.parse(createdAt),
    eventType = eventType,
    actorUserId = actorUserId,
    actorUsername = actorUsername,
    targetType = targetType,
    targetId = targetId,
    summary = summary,
    ipRedacted = ipRedacted,
    metadata = metadata?.entries
        ?.mapNotNull { (key, value) ->
            when (value) {
                JsonNull -> null
                is JsonPrimitive -> key to value.content
                else -> key to value.toString()
            }
        }
        ?.toMap()
        ?: emptyMap(),
)

internal fun AuditPageDto.toDomain(): AuditPage = AuditPage(
    events = events.map { it.toDomain() },
    nextCursor = nextCursor,
)

internal fun WebhookDto.toDomain(): Webhook = Webhook(
    id = id,
    name = name,
    preset = WebhookPreset.fromWireValue(preset),
    url = url,
    hasSecret = hasSecret,
    events = events,
    isEnabled = isEnabled,
    lastStatus = lastStatus,
    lastError = lastError,
    lastTriggeredAt = lastTriggeredAt?.let { Instant.parse(it) },
    createdAt = Instant.parse(createdAt),
)

internal fun CreateWebhookParams.toDto(): CreateWebhookBodyDto = CreateWebhookBodyDto(
    name = name,
    preset = preset.wireValue,
    url = url,
    secret = secret,
    events = events,
    isEnabled = isEnabled,
)

internal fun UpdateWebhookParams.toDto(): UpdateWebhookBodyDto = UpdateWebhookBodyDto(
    name = name,
    preset = preset?.wireValue,
    url = url,
    secret = secret,
    clearSecret = clearSecret,
    events = events,
    isEnabled = isEnabled,
)

internal fun WebhookTestResultDto.toDomain(): WebhookTestResult = WebhookTestResult(
    ok = ok,
    statusCode = statusCode,
    error = error,
)

internal fun StorageStatsDto.toDomain(): StorageStats = StorageStats(
    dbBytes = dbBytes,
    uploadsBytes = uploadsBytes,
    thumbnailsBytes = thumbnailsBytes,
    expiredOrRevokedSharesCount = expiredOrRevokedSharesCount,
    orphanUploadsCount = orphanUploadsCount,
    orphanUploadsBytes = orphanUploadsBytes,
)

internal fun StorageCleanupRequest.toDto(): StorageCleanupBodyDto = StorageCleanupBodyDto(
    purgeExpiredShares = purgeExpiredShares,
    purgeOrphanUploads = purgeOrphanUploads,
    clearThumbnailCache = clearThumbnailCache,
)

internal fun StorageCleanupResultDto.toDomain(): StorageCleanupResult = StorageCleanupResult(
    freedBytes = freedBytes,
    removedItems = removedItems,
)
