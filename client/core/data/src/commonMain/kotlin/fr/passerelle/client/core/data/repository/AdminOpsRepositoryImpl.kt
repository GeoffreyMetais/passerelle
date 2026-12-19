package fr.passerelle.client.core.data.repository

import fr.passerelle.client.core.data.remote.dto.AuditPageDto
import fr.passerelle.client.core.data.remote.dto.StorageCleanupResultDto
import fr.passerelle.client.core.data.remote.dto.StorageStatsDto
import fr.passerelle.client.core.data.remote.dto.WebhookDto
import fr.passerelle.client.core.data.remote.dto.WebhookTestResultDto
import fr.passerelle.client.core.data.remote.dto.toDomain
import fr.passerelle.client.core.data.remote.dto.toDto
import fr.passerelle.client.core.data.remote.safeApiCall
import fr.passerelle.client.core.domain.error.Resource
import fr.passerelle.client.core.domain.error.onSuccess
import fr.passerelle.client.core.domain.model.AuditPage
import fr.passerelle.client.core.domain.model.CreateWebhookParams
import fr.passerelle.client.core.domain.model.StorageCleanupRequest
import fr.passerelle.client.core.domain.model.StorageCleanupResult
import fr.passerelle.client.core.domain.model.StorageStats
import fr.passerelle.client.core.domain.model.UpdateWebhookParams
import fr.passerelle.client.core.domain.model.Webhook
import fr.passerelle.client.core.domain.model.WebhookTestResult
import fr.passerelle.client.core.domain.repository.AdminOpsRepository
import fr.passerelle.client.core.platform.ServerUrlProvider
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

internal class AdminOpsRepositoryImpl(
    private val httpClient: HttpClient,
    private val serverUrlProvider: ServerUrlProvider,
) : AdminOpsRepository {

    private val _webhooks = MutableStateFlow<List<Webhook>>(emptyList())

    override suspend fun getAuditEvents(
        eventType: String?,
        actor: String?,
        limit: Int,
        cursor: String?,
    ): Resource<AuditPage> {
        val baseUrl = serverUrlProvider.getServerUrl().trimEnd('/')
        return safeApiCall {
            httpClient.get("$baseUrl/api/v1/admin/audit") {
                if (eventType != null) parameter("eventType", eventType)
                if (actor != null) parameter("actor", actor)
                parameter("limit", limit)
                if (cursor != null) parameter("cursor", cursor)
            }.body<AuditPageDto>().toDomain()
        }
    }

    override fun observeWebhooks(): StateFlow<List<Webhook>> = _webhooks.asStateFlow()

    override suspend fun getWebhooks(): Resource<List<Webhook>> {
        val baseUrl = serverUrlProvider.getServerUrl().trimEnd('/')
        return safeApiCall {
            httpClient.get("$baseUrl/api/v1/admin/webhooks")
                .body<List<WebhookDto>>()
                .map { it.toDomain() }
        }.onSuccess { list ->
            _webhooks.value = list
        }
    }

    override suspend fun createWebhook(params: CreateWebhookParams): Resource<Webhook> {
        val baseUrl = serverUrlProvider.getServerUrl().trimEnd('/')
        return safeApiCall {
            httpClient.post("$baseUrl/api/v1/admin/webhooks") {
                contentType(ContentType.Application.Json)
                setBody(params.toDto())
            }.body<WebhookDto>().toDomain()
        }.onSuccess { created ->
            _webhooks.update { current ->
                listOf(created) + current.filterNot { it.id == created.id }
            }
        }
    }

    override suspend fun updateWebhook(params: UpdateWebhookParams): Resource<Webhook> {
        val baseUrl = serverUrlProvider.getServerUrl().trimEnd('/')
        return safeApiCall {
            httpClient.patch("$baseUrl/api/v1/admin/webhooks/${params.id}") {
                contentType(ContentType.Application.Json)
                setBody(params.toDto())
            }.body<WebhookDto>().toDomain()
        }.onSuccess { updated ->
            _webhooks.update { current ->
                current.map { if (it.id == updated.id) updated else it }
            }
        }
    }

    override suspend fun deleteWebhook(id: String): Resource<Unit> {
        val baseUrl = serverUrlProvider.getServerUrl().trimEnd('/')
        return safeApiCall {
            httpClient.delete("$baseUrl/api/v1/admin/webhooks/$id")
            Unit
        }.onSuccess {
            _webhooks.update { current -> current.filterNot { it.id == id } }
        }
    }

    override suspend fun testWebhook(id: String): Resource<WebhookTestResult> {
        val baseUrl = serverUrlProvider.getServerUrl().trimEnd('/')
        return safeApiCall {
            httpClient.post("$baseUrl/api/v1/admin/webhooks/$id/test")
                .body<WebhookTestResultDto>()
                .toDomain()
        }
    }

    override suspend fun getStorageStats(): Resource<StorageStats> {
        val baseUrl = serverUrlProvider.getServerUrl().trimEnd('/')
        return safeApiCall {
            httpClient.get("$baseUrl/api/v1/admin/storage")
                .body<StorageStatsDto>()
                .toDomain()
        }
    }

    override suspend fun runStorageCleanup(request: StorageCleanupRequest): Resource<StorageCleanupResult> {
        val baseUrl = serverUrlProvider.getServerUrl().trimEnd('/')
        return safeApiCall {
            httpClient.post("$baseUrl/api/v1/admin/storage/cleanup") {
                contentType(ContentType.Application.Json)
                setBody(request.toDto())
            }.body<StorageCleanupResultDto>().toDomain()
        }
    }
}
