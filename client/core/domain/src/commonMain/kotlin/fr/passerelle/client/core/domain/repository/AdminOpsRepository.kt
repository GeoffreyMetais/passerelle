package fr.passerelle.client.core.domain.repository

import fr.passerelle.client.core.domain.error.Resource
import fr.passerelle.client.core.domain.model.AuditPage
import fr.passerelle.client.core.domain.model.CreateWebhookParams
import fr.passerelle.client.core.domain.model.StorageCleanupRequest
import fr.passerelle.client.core.domain.model.StorageCleanupResult
import fr.passerelle.client.core.domain.model.StorageStats
import fr.passerelle.client.core.domain.model.UpdateWebhookParams
import fr.passerelle.client.core.domain.model.Webhook
import fr.passerelle.client.core.domain.model.WebhookTestResult
import kotlinx.coroutines.flow.StateFlow

interface AdminOpsRepository {
    suspend fun getAuditEvents(
        eventType: String? = null,
        actor: String? = null,
        limit: Int = 50,
        cursor: String? = null,
    ): Resource<AuditPage>

    fun observeWebhooks(): StateFlow<List<Webhook>>

    suspend fun getWebhooks(): Resource<List<Webhook>>

    suspend fun createWebhook(params: CreateWebhookParams): Resource<Webhook>

    suspend fun updateWebhook(params: UpdateWebhookParams): Resource<Webhook>

    suspend fun deleteWebhook(id: String): Resource<Unit>

    suspend fun testWebhook(id: String): Resource<WebhookTestResult>

    suspend fun getStorageStats(): Resource<StorageStats>

    suspend fun runStorageCleanup(request: StorageCleanupRequest): Resource<StorageCleanupResult>
}
