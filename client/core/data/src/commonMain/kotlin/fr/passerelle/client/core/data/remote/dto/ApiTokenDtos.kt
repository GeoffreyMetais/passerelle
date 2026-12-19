package fr.passerelle.client.core.data.remote.dto

import fr.passerelle.client.core.domain.model.ApiTokenInfo
import fr.passerelle.client.core.domain.model.ApiTokenScope
import fr.passerelle.client.core.domain.model.CreatedApiToken
import kotlinx.serialization.Serializable
import kotlin.time.Instant

@Serializable
internal data class ApiTokenDto(
    val id: String,
    val name: String,
    val tokenPrefix: String,
    val scopes: List<String> = emptyList(),
    val expiresAt: String? = null,
    val lastUsedAt: String? = null,
    val createdAt: String,
)

@Serializable
internal data class CreateApiTokenBodyDto(
    val name: String,
    val scopes: List<String>,
    val expiresInSeconds: Long? = null,
)

@Serializable
internal data class CreatedApiTokenDto(
    val token: ApiTokenDto,
    val secret: String,
)

internal fun ApiTokenDto.toDomain(): ApiTokenInfo = ApiTokenInfo(
    id = id,
    name = name,
    tokenPrefix = tokenPrefix,
    scopes = scopes.mapNotNull { ApiTokenScope.fromWireValue(it) },
    expiresAt = expiresAt?.let { Instant.parse(it) },
    lastUsedAt = lastUsedAt?.let { Instant.parse(it) },
    createdAt = Instant.parse(createdAt),
)

internal fun CreatedApiTokenDto.toDomain(): CreatedApiToken = CreatedApiToken(
    token = token.toDomain(),
    secret = secret,
)
