package fr.passerelle.client.core.domain.repository

import fr.passerelle.client.core.domain.error.Resource
import fr.passerelle.client.core.domain.model.ApiTokenInfo
import fr.passerelle.client.core.domain.model.ApiTokenScope
import fr.passerelle.client.core.domain.model.CreatedApiToken
import kotlinx.coroutines.flow.StateFlow

interface ApiTokenRepository {
    fun observeTokens(): StateFlow<List<ApiTokenInfo>>

    suspend fun getTokens(): Resource<List<ApiTokenInfo>>

    suspend fun createToken(
        name: String,
        scopes: List<ApiTokenScope>,
        expiresInSeconds: Long?,
    ): Resource<CreatedApiToken>

    suspend fun deleteToken(id: String): Resource<Unit>
}
