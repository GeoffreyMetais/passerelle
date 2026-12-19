package fr.passerelle.client.core.data.repository

import fr.passerelle.client.core.data.remote.dto.ApiTokenDto
import fr.passerelle.client.core.data.remote.dto.CreateApiTokenBodyDto
import fr.passerelle.client.core.data.remote.dto.CreatedApiTokenDto
import fr.passerelle.client.core.data.remote.dto.toDomain
import fr.passerelle.client.core.data.remote.safeApiCall
import fr.passerelle.client.core.domain.error.Resource
import fr.passerelle.client.core.domain.error.onSuccess
import fr.passerelle.client.core.domain.model.ApiTokenInfo
import fr.passerelle.client.core.domain.model.ApiTokenScope
import fr.passerelle.client.core.domain.model.CreatedApiToken
import fr.passerelle.client.core.domain.repository.ApiTokenRepository
import fr.passerelle.client.core.platform.ServerUrlProvider
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

internal class ApiTokenRepositoryImpl(
    private val httpClient: HttpClient,
    private val serverUrlProvider: ServerUrlProvider,
) : ApiTokenRepository {

    private val _tokens = MutableStateFlow<List<ApiTokenInfo>>(emptyList())

    override fun observeTokens(): StateFlow<List<ApiTokenInfo>> = _tokens.asStateFlow()

    override suspend fun getTokens(): Resource<List<ApiTokenInfo>> {
        val baseUrl = serverUrlProvider.getServerUrl().trimEnd('/')
        return safeApiCall {
            httpClient.get("$baseUrl/api/v1/auth/tokens")
                .body<List<ApiTokenDto>>()
                .map { it.toDomain() }
        }.onSuccess { list ->
            _tokens.value = list
        }
    }

    override suspend fun createToken(
        name: String,
        scopes: List<ApiTokenScope>,
        expiresInSeconds: Long?,
    ): Resource<CreatedApiToken> {
        val baseUrl = serverUrlProvider.getServerUrl().trimEnd('/')
        return safeApiCall {
            httpClient.post("$baseUrl/api/v1/auth/tokens") {
                contentType(ContentType.Application.Json)
                setBody(
                    CreateApiTokenBodyDto(
                        name = name,
                        scopes = scopes.map { it.wireValue },
                        expiresInSeconds = expiresInSeconds,
                    )
                )
            }.body<CreatedApiTokenDto>().toDomain()
        }.onSuccess { created ->
            _tokens.update { current ->
                listOf(created.token) + current.filterNot { it.id == created.token.id }
            }
        }
    }

    override suspend fun deleteToken(id: String): Resource<Unit> {
        val baseUrl = serverUrlProvider.getServerUrl().trimEnd('/')
        return safeApiCall {
            httpClient.delete("$baseUrl/api/v1/auth/tokens/$id")
            Unit
        }.onSuccess {
            _tokens.update { current -> current.filterNot { it.id == id } }
        }
    }
}
