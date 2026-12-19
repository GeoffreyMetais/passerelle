package fr.passerelle.client.core.domain.usecase

import fr.passerelle.client.core.domain.error.AppError
import fr.passerelle.client.core.domain.error.Resource
import fr.passerelle.client.core.domain.model.ApiTokenInfo
import fr.passerelle.client.core.domain.model.ApiTokenScope
import fr.passerelle.client.core.domain.model.CreatedApiToken
import fr.passerelle.client.core.domain.repository.ApiTokenRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

private class FakeApiTokenRepositoryForDomainTest : ApiTokenRepository {
    private val tokensFlow = MutableStateFlow<List<ApiTokenInfo>>(emptyList())

    var lastCreateName: String? = null
    var lastCreateScopes: List<ApiTokenScope>? = null
    var lastCreateExpiresInSeconds: Long? = null
    var lastDeletedId: String? = null

    override fun observeTokens(): StateFlow<List<ApiTokenInfo>> = tokensFlow

    override suspend fun getTokens(): Resource<List<ApiTokenInfo>> =
        Resource.Success(tokensFlow.value)

    override suspend fun createToken(
        name: String,
        scopes: List<ApiTokenScope>,
        expiresInSeconds: Long?,
    ): Resource<CreatedApiToken> {
        lastCreateName = name
        lastCreateScopes = scopes
        lastCreateExpiresInSeconds = expiresInSeconds
        val created = ApiTokenInfo(
            id = "pat-${tokensFlow.value.size + 1}",
            name = name,
            tokenPrefix = "pat_a1b2c3d4",
            scopes = scopes,
            expiresAt = expiresInSeconds?.let { Instant.parse("2027-01-19T12:00:00Z") },
            lastUsedAt = null,
            createdAt = Instant.parse("2026-12-19T12:00:00Z"),
        )
        tokensFlow.value = listOf(created) + tokensFlow.value
        return Resource.Success(
            CreatedApiToken(
                token = created,
                secret = "pat_a1b2c3d4_secretvalue",
            )
        )
    }

    override suspend fun deleteToken(id: String): Resource<Unit> {
        lastDeletedId = id
        tokensFlow.value = tokensFlow.value.filterNot { it.id == id }
        return Resource.Success(Unit)
    }
}

class ApiTokenUseCasesTest {

    @Test
    fun `createToken rejects blank name empty scopes and non-positive expiry`() = runTest {
        val repo = FakeApiTokenRepositoryForDomainTest()
        val createToken = CreateApiTokenUseCase(repo)

        val blankName = createToken(
            name = "   ",
            scopes = listOf(ApiTokenScope.FILES_READ),
            expiresInSeconds = null,
        )
        assertIs<Resource.Error>(blankName)
        assertEquals("name", assertIs<AppError.ValidationError>(blankName.error).field)

        val emptyScopes = createToken(
            name = "Laptop CLI",
            scopes = emptyList(),
            expiresInSeconds = null,
        )
        assertIs<Resource.Error>(emptyScopes)
        assertEquals("scopes", assertIs<AppError.ValidationError>(emptyScopes.error).field)

        val nonPositiveExpiry = createToken(
            name = "Laptop CLI",
            scopes = listOf(ApiTokenScope.SHARES_WRITE),
            expiresInSeconds = 0L,
        )
        assertIs<Resource.Error>(nonPositiveExpiry)
        assertEquals("expiresInSeconds", assertIs<AppError.ValidationError>(nonPositiveExpiry.error).field)

        assertTrue(ObserveApiTokensUseCase(repo)().value.isEmpty())
    }

    @Test
    fun `createToken trims name deduplicates scopes updates SSOT and deleteToken removes token`() = runTest {
        val repo = FakeApiTokenRepositoryForDomainTest()
        val observe = ObserveApiTokensUseCase(repo)
        val refresh = RefreshApiTokensUseCase(repo)
        val create = CreateApiTokenUseCase(repo)
        val delete = DeleteApiTokenUseCase(repo)

        val created = assertIs<Resource.Success<CreatedApiToken>>(
            create(
                name = "  Laptop CLI  ",
                scopes = listOf(
                    ApiTokenScope.FILES_READ,
                    ApiTokenScope.SHARES_WRITE,
                    ApiTokenScope.FILES_READ,
                ),
                expiresInSeconds = 2_592_000L,
            )
        ).data

        assertEquals("Laptop CLI", repo.lastCreateName)
        assertEquals(
            listOf(ApiTokenScope.FILES_READ, ApiTokenScope.SHARES_WRITE),
            repo.lastCreateScopes,
        )
        assertEquals(2_592_000L, repo.lastCreateExpiresInSeconds)
        assertEquals("pat_a1b2c3d4_secretvalue", created.secret)
        assertEquals(listOf(created.token), observe().value)

        val refreshed = assertIs<Resource.Success<List<ApiTokenInfo>>>(refresh()).data
        assertEquals(1, refreshed.size)

        val permanent = assertIs<Resource.Success<CreatedApiToken>>(
            create(
                name = "CI Bot",
                scopes = listOf(ApiTokenScope.REQUESTS_WRITE),
                expiresInSeconds = null,
            )
        ).data
        assertNull(repo.lastCreateExpiresInSeconds)
        assertNull(permanent.token.expiresAt)
        assertEquals(2, observe().value.size)

        assertIs<Resource.Success<Unit>>(delete(created.token.id))
        assertEquals(created.token.id, repo.lastDeletedId)
        assertEquals(listOf(permanent.token.id), observe().value.map { it.id })
    }
}
