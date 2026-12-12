package fr.passerelle.client.core.data.repository

import fr.passerelle.client.core.data.mapper.toDomain
import fr.passerelle.client.core.data.mapper.toDto
import fr.passerelle.client.core.data.remote.dto.CreateInviteRequestDto
import fr.passerelle.client.core.data.remote.dto.CreateUserRequestDto
import fr.passerelle.client.core.data.remote.dto.CreatedInviteDto
import fr.passerelle.client.core.data.remote.dto.InvitesResponseDto
import fr.passerelle.client.core.data.remote.dto.ResetPasswordRequestDto
import fr.passerelle.client.core.data.remote.dto.UpdateUserRequestDto
import fr.passerelle.client.core.data.remote.dto.UserAccountDto
import fr.passerelle.client.core.data.remote.dto.UsersResponseDto
import fr.passerelle.client.core.data.remote.safeApiCall
import fr.passerelle.client.core.domain.error.Resource
import fr.passerelle.client.core.domain.error.onSuccess
import fr.passerelle.client.core.domain.model.CreatedInvite
import fr.passerelle.client.core.domain.model.UserAccount
import fr.passerelle.client.core.domain.model.UserInvite
import fr.passerelle.client.core.domain.model.UserRole
import fr.passerelle.client.core.domain.model.UserRootPermission
import fr.passerelle.client.core.domain.repository.UserManagementRepository
import fr.passerelle.client.core.platform.ServerUrlProvider
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

internal class UserManagementRepositoryImpl(
    private val httpClient: HttpClient,
    private val serverUrlProvider: ServerUrlProvider,
) : UserManagementRepository {

    private val _users = MutableStateFlow<List<UserAccount>>(emptyList())
    private val _invites = MutableStateFlow<List<UserInvite>>(emptyList())

    override fun observeUsers(): StateFlow<List<UserAccount>> = _users.asStateFlow()
    override fun observeInvites(): StateFlow<List<UserInvite>> = _invites.asStateFlow()

    override suspend fun getUsers(): Resource<List<UserAccount>> {
        val baseUrl = serverUrlProvider.getServerUrl().trimEnd('/')
        return safeApiCall {
            httpClient.get("$baseUrl/api/v1/users").body<UsersResponseDto>().users.map { it.toDomain() }
        }.onSuccess { users ->
            _users.value = users
        }
    }

    override suspend fun createUser(
        username: String,
        password: String,
        role: UserRole,
        rootPermissions: List<UserRootPermission>,
        requireTwoFactor: Boolean,
    ): Resource<UserAccount> {
        val baseUrl = serverUrlProvider.getServerUrl().trimEnd('/')
        return safeApiCall {
            httpClient.post("$baseUrl/api/v1/users") {
                contentType(ContentType.Application.Json)
                setBody(
                    CreateUserRequestDto(
                        username = username,
                        password = password,
                        role = role.apiValue,
                        requireTwoFactor = requireTwoFactor,
                        rootPermissions = rootPermissions.map { it.toDto() },
                    )
                )
            }.body<UserAccountDto>().toDomain()
        }.onSuccess { created ->
            _users.update { current -> current + created }
        }
    }

    override suspend fun updateUser(
        id: String,
        role: UserRole?,
        isActive: Boolean?,
        rootPermissions: List<UserRootPermission>?,
        requireTwoFactor: Boolean?,
    ): Resource<UserAccount> {
        val baseUrl = serverUrlProvider.getServerUrl().trimEnd('/')
        return safeApiCall {
            httpClient.patch("$baseUrl/api/v1/users/$id") {
                contentType(ContentType.Application.Json)
                setBody(
                    UpdateUserRequestDto(
                        role = role?.apiValue,
                        isActive = isActive,
                        requireTwoFactor = requireTwoFactor,
                        rootPermissions = rootPermissions?.map { it.toDto() },
                    )
                )
            }.body<UserAccountDto>().toDomain()
        }.onSuccess { updated ->
            _users.update { current -> current.map { if (it.id == updated.id) updated else it } }
        }
    }

    override suspend fun resetUserPassword(id: String, newPassword: String): Resource<Unit> {
        val baseUrl = serverUrlProvider.getServerUrl().trimEnd('/')
        return safeApiCall {
            httpClient.post("$baseUrl/api/v1/users/$id/reset-password") {
                contentType(ContentType.Application.Json)
                setBody(ResetPasswordRequestDto(newPassword = newPassword))
            }
            Unit
        }
    }

    override suspend fun resetUserTwoFactor(id: String): Resource<Unit> {
        val baseUrl = serverUrlProvider.getServerUrl().trimEnd('/')
        return safeApiCall {
            httpClient.post("$baseUrl/api/v1/users/$id/reset-2fa")
            Unit
        }.onSuccess {
            _users.update { current ->
                current.map { user ->
                    if (user.id == id) user.copy(twoFactorEnabled = false) else user
                }
            }
        }
    }

    override suspend fun deleteUser(id: String): Resource<Unit> {
        val baseUrl = serverUrlProvider.getServerUrl().trimEnd('/')
        return safeApiCall {
            httpClient.delete("$baseUrl/api/v1/users/$id")
            Unit
        }.onSuccess {
            _users.update { current -> current.filterNot { it.id == id } }
        }
    }

    override suspend fun getInvites(): Resource<List<UserInvite>> {
        val baseUrl = serverUrlProvider.getServerUrl().trimEnd('/')
        return safeApiCall {
            httpClient.get("$baseUrl/api/v1/users/invites")
                .body<InvitesResponseDto>()
                .invites
                .map { it.toDomain() }
        }.onSuccess { invites ->
            _invites.value = invites
        }
    }

    override suspend fun createInvite(
        role: UserRole,
        rootPermissions: List<UserRootPermission>,
        expiresInSeconds: Long?,
    ): Resource<CreatedInvite> {
        val baseUrl = serverUrlProvider.getServerUrl().trimEnd('/')
        return safeApiCall {
            httpClient.post("$baseUrl/api/v1/users/invites") {
                contentType(ContentType.Application.Json)
                setBody(
                    CreateInviteRequestDto(
                        role = role.apiValue,
                        rootPermissions = rootPermissions.map { it.toDto() },
                        expiresInSeconds = expiresInSeconds,
                    )
                )
            }.body<CreatedInviteDto>().toDomain()
        }.onSuccess { created ->
            val summary = UserInvite(
                id = created.id,
                role = created.role,
                rootPermissions = created.rootPermissions,
                expiresAt = created.expiresAt,
                createdAt = created.createdAt,
            )
            _invites.update { current -> listOf(summary) + current }
        }
    }

    override suspend fun deleteInvite(id: String): Resource<Unit> {
        val baseUrl = serverUrlProvider.getServerUrl().trimEnd('/')
        return safeApiCall {
            httpClient.delete("$baseUrl/api/v1/users/invites/$id")
            Unit
        }.onSuccess {
            _invites.update { current -> current.filterNot { it.id == id } }
        }
    }
}
