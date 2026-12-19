package fr.passerelle.client.core.domain.model

import kotlin.time.Instant

enum class ApiTokenScope(val wireValue: String) {
    FILES_READ("files:read"),
    FILES_WRITE("files:write"),
    SHARES_READ("shares:read"),
    SHARES_WRITE("shares:write"),
    REQUESTS_WRITE("requests:write");

    companion object {
        fun fromWireValue(value: String): ApiTokenScope? =
            entries.firstOrNull { it.wireValue == value }
    }
}

data class ApiTokenInfo(
    val id: String,
    val name: String,
    val tokenPrefix: String,
    val scopes: List<ApiTokenScope>,
    val expiresAt: Instant? = null,
    val lastUsedAt: Instant? = null,
    val createdAt: Instant,
)

data class CreatedApiToken(
    val token: ApiTokenInfo,
    val secret: String,
)
