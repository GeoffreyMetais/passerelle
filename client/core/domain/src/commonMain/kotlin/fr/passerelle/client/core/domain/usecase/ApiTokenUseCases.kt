package fr.passerelle.client.core.domain.usecase

import fr.passerelle.client.core.domain.error.AppError
import fr.passerelle.client.core.domain.error.Resource
import fr.passerelle.client.core.domain.model.ApiTokenInfo
import fr.passerelle.client.core.domain.model.ApiTokenScope
import fr.passerelle.client.core.domain.model.CreatedApiToken
import fr.passerelle.client.core.domain.repository.ApiTokenRepository
import kotlinx.coroutines.flow.StateFlow

class ObserveApiTokensUseCase(
    private val repository: ApiTokenRepository,
) {
    operator fun invoke(): StateFlow<List<ApiTokenInfo>> = repository.observeTokens()
}

class RefreshApiTokensUseCase(
    private val repository: ApiTokenRepository,
) {
    suspend operator fun invoke(): Resource<List<ApiTokenInfo>> = repository.getTokens()
}

class CreateApiTokenUseCase(
    private val repository: ApiTokenRepository,
) {
    suspend operator fun invoke(
        name: String,
        scopes: List<ApiTokenScope>,
        expiresInSeconds: Long?,
    ): Resource<CreatedApiToken> {
        val trimmedName = name.trim()
        if (trimmedName.isEmpty()) {
            return Resource.Error(
                AppError.ValidationError("name", "Token name must not be blank")
            )
        }
        val distinctScopes = scopes.distinct()
        if (distinctScopes.isEmpty()) {
            return Resource.Error(
                AppError.ValidationError("scopes", "Select at least one scope")
            )
        }
        if (expiresInSeconds != null && expiresInSeconds <= 0L) {
            return Resource.Error(
                AppError.ValidationError("expiresInSeconds", "Expiration duration must be positive")
            )
        }
        return repository.createToken(
            name = trimmedName,
            scopes = distinctScopes,
            expiresInSeconds = expiresInSeconds,
        )
    }
}

class DeleteApiTokenUseCase(
    private val repository: ApiTokenRepository,
) {
    suspend operator fun invoke(id: String): Resource<Unit> = repository.deleteToken(id)
}
