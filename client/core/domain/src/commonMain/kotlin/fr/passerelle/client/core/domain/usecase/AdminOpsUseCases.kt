package fr.passerelle.client.core.domain.usecase

import fr.passerelle.client.core.domain.error.AppError
import fr.passerelle.client.core.domain.error.Resource
import fr.passerelle.client.core.domain.model.AuditPage
import fr.passerelle.client.core.domain.model.CreateWebhookParams
import fr.passerelle.client.core.domain.model.StorageCleanupRequest
import fr.passerelle.client.core.domain.model.StorageCleanupResult
import fr.passerelle.client.core.domain.model.StorageStats
import fr.passerelle.client.core.domain.model.UpdateWebhookParams
import fr.passerelle.client.core.domain.model.Webhook
import fr.passerelle.client.core.domain.model.WebhookTestResult
import fr.passerelle.client.core.domain.repository.AdminOpsRepository
import kotlinx.coroutines.flow.StateFlow

private fun isValidWebhookUrl(url: String): Boolean =
    url.startsWith("https://", ignoreCase = true) || url.startsWith("http://", ignoreCase = true)

private fun normalizeEvents(events: List<String>): List<String> =
    events.map { it.trim() }.filter { it.isNotEmpty() }.distinct()

class GetAuditEventsUseCase(
    private val repository: AdminOpsRepository,
) {
    suspend operator fun invoke(
        eventType: String? = null,
        actor: String? = null,
        limit: Int = 50,
        cursor: String? = null,
    ): Resource<AuditPage> = repository.getAuditEvents(
        eventType = eventType?.trim()?.takeIf { it.isNotEmpty() },
        actor = actor?.trim()?.takeIf { it.isNotEmpty() },
        limit = limit.coerceIn(1, 200),
        cursor = cursor?.trim()?.takeIf { it.isNotEmpty() },
    )
}

class ObserveWebhooksUseCase(
    private val repository: AdminOpsRepository,
) {
    operator fun invoke(): StateFlow<List<Webhook>> = repository.observeWebhooks()
}

class RefreshWebhooksUseCase(
    private val repository: AdminOpsRepository,
) {
    suspend operator fun invoke(): Resource<List<Webhook>> = repository.getWebhooks()
}

class CreateWebhookUseCase(
    private val repository: AdminOpsRepository,
) {
    suspend operator fun invoke(params: CreateWebhookParams): Resource<Webhook> {
        val trimmedName = params.name.trim()
        if (trimmedName.isEmpty() || trimmedName.length > 100) {
            return Resource.Error(
                AppError.ValidationError("name", "Webhook name must be between 1 and 100 characters")
            )
        }
        val trimmedUrl = params.url.trim()
        if (!isValidWebhookUrl(trimmedUrl)) {
            return Resource.Error(
                AppError.ValidationError("url", "Webhook URL must start with http:// or https://")
            )
        }
        val normalizedEvents = normalizeEvents(params.events)
        if (normalizedEvents.isEmpty()) {
            return Resource.Error(
                AppError.ValidationError("events", "Select at least one event")
            )
        }
        return repository.createWebhook(
            params.copy(
                name = trimmedName,
                url = trimmedUrl,
                secret = params.secret?.trim()?.takeIf { it.isNotEmpty() },
                events = normalizedEvents,
            )
        )
    }
}

class UpdateWebhookUseCase(
    private val repository: AdminOpsRepository,
) {
    suspend operator fun invoke(params: UpdateWebhookParams): Resource<Webhook> {
        val trimmedName = params.name?.trim()
        if (trimmedName != null && (trimmedName.isEmpty() || trimmedName.length > 100)) {
            return Resource.Error(
                AppError.ValidationError("name", "Webhook name must be between 1 and 100 characters")
            )
        }
        val trimmedUrl = params.url?.trim()
        if (trimmedUrl != null && !isValidWebhookUrl(trimmedUrl)) {
            return Resource.Error(
                AppError.ValidationError("url", "Webhook URL must start with http:// or https://")
            )
        }
        val normalizedEvents = params.events?.let(::normalizeEvents)
        if (normalizedEvents != null && normalizedEvents.isEmpty()) {
            return Resource.Error(
                AppError.ValidationError("events", "Select at least one event")
            )
        }
        return repository.updateWebhook(
            params.copy(
                name = trimmedName,
                url = trimmedUrl,
                secret = params.secret?.trim()?.takeIf { it.isNotEmpty() },
                events = normalizedEvents,
            )
        )
    }
}

class DeleteWebhookUseCase(
    private val repository: AdminOpsRepository,
) {
    suspend operator fun invoke(id: String): Resource<Unit> = repository.deleteWebhook(id)
}

class TestWebhookUseCase(
    private val repository: AdminOpsRepository,
) {
    suspend operator fun invoke(id: String): Resource<WebhookTestResult> = repository.testWebhook(id)
}

class GetStorageStatsUseCase(
    private val repository: AdminOpsRepository,
) {
    suspend operator fun invoke(): Resource<StorageStats> = repository.getStorageStats()
}

class RunStorageCleanupUseCase(
    private val repository: AdminOpsRepository,
) {
    suspend operator fun invoke(request: StorageCleanupRequest): Resource<StorageCleanupResult> {
        if (!request.purgeExpiredShares && !request.purgeOrphanUploads && !request.clearThumbnailCache) {
            return Resource.Error(
                AppError.ValidationError("cleanup", "Select at least one cleanup option")
            )
        }
        return repository.runStorageCleanup(request)
    }
}
