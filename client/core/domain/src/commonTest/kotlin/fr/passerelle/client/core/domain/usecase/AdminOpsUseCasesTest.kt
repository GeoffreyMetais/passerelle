package fr.passerelle.client.core.domain.usecase

import fr.passerelle.client.core.domain.error.AppError
import fr.passerelle.client.core.domain.error.Resource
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
import fr.passerelle.client.core.domain.repository.AdminOpsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

private class FakeAdminOpsRepositoryForDomainTest : AdminOpsRepository {
    private val webhooksFlow = MutableStateFlow<List<Webhook>>(emptyList())

    var lastAuditQuery: AuditQueryCall? = null
    var lastCreateWebhookParams: CreateWebhookParams? = null
    var lastUpdateWebhookParams: UpdateWebhookParams? = null
    var lastDeletedWebhookId: String? = null
    var lastTestedWebhookId: String? = null
    var lastCleanupRequest: StorageCleanupRequest? = null

    data class AuditQueryCall(
        val eventType: String?,
        val actor: String?,
        val limit: Int,
        val cursor: String?,
    )

    override suspend fun getAuditEvents(
        eventType: String?,
        actor: String?,
        limit: Int,
        cursor: String?,
    ): Resource<AuditPage> {
        lastAuditQuery = AuditQueryCall(eventType, actor, limit, cursor)
        return Resource.Success(
            AuditPage(
                events = listOf(
                    AuditEvent(
                        id = "evt-1",
                        createdAt = Instant.parse("2026-12-19T12:00:00Z"),
                        eventType = eventType ?: "share.created",
                        actorUserId = "u-1",
                        actorUsername = actor ?: "admin",
                        targetType = "share",
                        targetId = "s-1",
                        summary = "Created share",
                        ipRedacted = "203.0.113.0",
                        metadata = mapOf("slug" to "demo"),
                    )
                ),
                nextCursor = "cursor-2",
            )
        )
    }

    override fun observeWebhooks(): StateFlow<List<Webhook>> = webhooksFlow

    override suspend fun getWebhooks(): Resource<List<Webhook>> =
        Resource.Success(webhooksFlow.value)

    override suspend fun createWebhook(params: CreateWebhookParams): Resource<Webhook> {
        lastCreateWebhookParams = params
        val created = Webhook(
            id = "wh-${webhooksFlow.value.size + 1}",
            name = params.name,
            preset = params.preset,
            url = params.url,
            hasSecret = !params.secret.isNullOrEmpty(),
            events = params.events,
            isEnabled = params.isEnabled,
            createdAt = Instant.parse("2026-12-19T12:00:00Z"),
        )
        webhooksFlow.value = listOf(created) + webhooksFlow.value
        return Resource.Success(created)
    }

    override suspend fun updateWebhook(params: UpdateWebhookParams): Resource<Webhook> {
        lastUpdateWebhookParams = params
        val existing = webhooksFlow.value.firstOrNull { it.id == params.id }
            ?: return Resource.Error(AppError.NotFound)
        val updated = existing.copy(
            name = params.name ?: existing.name,
            preset = params.preset ?: existing.preset,
            url = params.url ?: existing.url,
            hasSecret = when {
                params.clearSecret -> false
                !params.secret.isNullOrEmpty() -> true
                else -> existing.hasSecret
            },
            events = params.events ?: existing.events,
            isEnabled = params.isEnabled ?: existing.isEnabled,
        )
        webhooksFlow.value = webhooksFlow.value.map { if (it.id == params.id) updated else it }
        return Resource.Success(updated)
    }

    override suspend fun deleteWebhook(id: String): Resource<Unit> {
        lastDeletedWebhookId = id
        webhooksFlow.value = webhooksFlow.value.filterNot { it.id == id }
        return Resource.Success(Unit)
    }

    override suspend fun testWebhook(id: String): Resource<WebhookTestResult> {
        lastTestedWebhookId = id
        return Resource.Success(WebhookTestResult(ok = true, statusCode = 200, error = null))
    }

    override suspend fun getStorageStats(): Resource<StorageStats> = Resource.Success(
        StorageStats(
            dbBytes = 524_288L,
            uploadsBytes = 10_485_760L,
            thumbnailsBytes = 2_097_152L,
            expiredOrRevokedSharesCount = 4L,
            orphanUploadsCount = 2L,
            orphanUploadsBytes = 1_048_576L,
        )
    )

    override suspend fun runStorageCleanup(request: StorageCleanupRequest): Resource<StorageCleanupResult> {
        lastCleanupRequest = request
        return Resource.Success(StorageCleanupResult(freedBytes = 1_048_576L, removedItems = 3L))
    }
}

class AdminOpsUseCasesTest {

    @Test
    fun `getAuditEvents trims blank filters and clamps limit`() = runTest {
        val repo = FakeAdminOpsRepositoryForDomainTest()
        val useCase = GetAuditEventsUseCase(repo)

        val result = useCase(eventType = "   ", actor = " admin ", limit = 999, cursor = "")

        assertIs<Resource.Success<AuditPage>>(result)
        val call = repo.lastAuditQuery
        assertNull(call?.eventType)
        assertEquals("admin", call?.actor)
        assertEquals(200, call?.limit)
        assertNull(call?.cursor)
    }

    @Test
    fun `createWebhook validates fields and normalizes events`() = runTest {
        val repo = FakeAdminOpsRepositoryForDomainTest()
        val useCase = CreateWebhookUseCase(repo)

        val blankName = useCase(
            CreateWebhookParams(
                name = "  ",
                preset = WebhookPreset.NTFY,
                url = "https://ntfy.example.com/topic",
                events = listOf("share.downloaded"),
            )
        )
        assertIs<Resource.Error>(blankName)
        assertEquals("name", assertIs<AppError.ValidationError>(blankName.error).field)

        val badUrl = useCase(
            CreateWebhookParams(
                name = "Alert",
                preset = WebhookPreset.GENERIC,
                url = "ftp://invalid.example.com",
                events = listOf("share.downloaded"),
            )
        )
        assertIs<Resource.Error>(badUrl)
        assertEquals("url", assertIs<AppError.ValidationError>(badUrl.error).field)

        val emptyEvents = useCase(
            CreateWebhookParams(
                name = "Alert",
                preset = WebhookPreset.DISCORD,
                url = "https://discord.com/api/webhooks/1/2",
                events = emptyList(),
            )
        )
        assertIs<Resource.Error>(emptyEvents)
        assertEquals("events", assertIs<AppError.ValidationError>(emptyEvents.error).field)

        val valid = useCase(
            CreateWebhookParams(
                name = "  Homelab ntfy ",
                preset = WebhookPreset.NTFY,
                url = " https://ntfy.example.com/passerelle ",
                secret = "  ",
                events = listOf("share.downloaded", " request.uploaded ", "share.downloaded"),
            )
        )
        assertIs<Resource.Success<Webhook>>(valid)
        assertEquals("Homelab ntfy", repo.lastCreateWebhookParams?.name)
        assertEquals("https://ntfy.example.com/passerelle", repo.lastCreateWebhookParams?.url)
        assertNull(repo.lastCreateWebhookParams?.secret)
        assertEquals(listOf("share.downloaded", "request.uploaded"), repo.lastCreateWebhookParams?.events)
        assertEquals(1, ObserveWebhooksUseCase(repo)().value.size)
    }

    @Test
    fun `updateWebhook validates optional fields and runStorageCleanup rejects empty selection`() = runTest {
        val repo = FakeAdminOpsRepositoryForDomainTest()
        val create = CreateWebhookUseCase(repo)
        val update = UpdateWebhookUseCase(repo)
        val cleanup = RunStorageCleanupUseCase(repo)

        val created = assertIs<Resource.Success<Webhook>>(
            create(
                CreateWebhookParams(
                    name = "Gotify",
                    preset = WebhookPreset.GOTIFY,
                    url = "https://gotify.example.com/message",
                    secret = "tok",
                    events = listOf("share.created"),
                )
            )
        ).data

        val badUpdate = update(UpdateWebhookParams(id = created.id, url = "not-a-url"))
        assertIs<Resource.Error>(badUpdate)
        assertEquals("url", assertIs<AppError.ValidationError>(badUpdate.error).field)

        val validUpdate = update(
            UpdateWebhookParams(
                id = created.id,
                clearSecret = true,
                isEnabled = false,
            )
        )
        assertIs<Resource.Success<Webhook>>(validUpdate)
        assertTrue(!validUpdate.data.hasSecret)
        assertTrue(!validUpdate.data.isEnabled)

        val emptyCleanup = cleanup(StorageCleanupRequest())
        assertIs<Resource.Error>(emptyCleanup)
        assertEquals("cleanup", assertIs<AppError.ValidationError>(emptyCleanup.error).field)

        val okCleanup = cleanup(StorageCleanupRequest(purgeExpiredShares = true))
        assertIs<Resource.Success<StorageCleanupResult>>(okCleanup)
        assertEquals(1_048_576L, okCleanup.data.freedBytes)
    }
}
