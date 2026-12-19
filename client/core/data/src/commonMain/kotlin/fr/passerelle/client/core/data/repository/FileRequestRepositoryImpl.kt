package fr.passerelle.client.core.data.repository

import fr.passerelle.client.core.data.remote.dto.FileRequestDto
import fr.passerelle.client.core.data.remote.dto.toDomain
import fr.passerelle.client.core.data.remote.dto.toDto
import fr.passerelle.client.core.data.remote.safeApiCall
import fr.passerelle.client.core.domain.error.Resource
import fr.passerelle.client.core.domain.error.onSuccess
import fr.passerelle.client.core.domain.model.CreateFileRequestParams
import fr.passerelle.client.core.domain.model.FileRequest
import fr.passerelle.client.core.domain.model.UpdateFileRequestParams
import fr.passerelle.client.core.domain.repository.FileRequestRepository
import fr.passerelle.client.core.platform.ServerUrlProvider
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

internal class FileRequestRepositoryImpl(
    private val httpClient: HttpClient,
    private val serverUrlProvider: ServerUrlProvider,
) : FileRequestRepository {

    private val _requests = MutableStateFlow<List<FileRequest>>(emptyList())

    override fun observeFileRequests(): StateFlow<List<FileRequest>> = _requests.asStateFlow()

    override suspend fun getFileRequests(): Resource<List<FileRequest>> {
        val baseUrl = serverUrlProvider.getServerUrl().trimEnd('/')
        return safeApiCall {
            httpClient.get("$baseUrl/api/v1/requests")
                .body<List<FileRequestDto>>()
                .map { it.toDomain() }
        }.onSuccess { list ->
            _requests.value = list
        }
    }

    override suspend fun createFileRequest(params: CreateFileRequestParams): Resource<FileRequest> {
        val baseUrl = serverUrlProvider.getServerUrl().trimEnd('/')
        return safeApiCall {
            httpClient.post("$baseUrl/api/v1/requests") {
                contentType(ContentType.Application.Json)
                setBody(params.toDto())
            }.body<FileRequestDto>().toDomain()
        }.onSuccess { created ->
            _requests.update { current ->
                listOf(created) + current.filterNot { it.id == created.id }
            }
        }
    }

    override suspend fun updateFileRequest(params: UpdateFileRequestParams): Resource<FileRequest> {
        val baseUrl = serverUrlProvider.getServerUrl().trimEnd('/')
        return safeApiCall {
            httpClient.patch("$baseUrl/api/v1/requests/${params.id}") {
                contentType(ContentType.Application.Json)
                setBody(params.toDto())
            }.body<FileRequestDto>().toDomain()
        }.onSuccess { updated ->
            _requests.update { current ->
                current.map { if (it.id == updated.id) updated else it }
            }
        }
    }

    override suspend fun deleteFileRequest(id: String): Resource<Unit> {
        val baseUrl = serverUrlProvider.getServerUrl().trimEnd('/')
        return safeApiCall {
            httpClient.delete("$baseUrl/api/v1/requests/$id")
            Unit
        }.onSuccess {
            _requests.update { current -> current.filterNot { it.id == id } }
        }
    }

    override suspend fun getFileRequestQrSvg(id: String): Resource<String> {
        val baseUrl = serverUrlProvider.getServerUrl().trimEnd('/')
        return safeApiCall {
            httpClient.get("$baseUrl/api/v1/requests/$id/qr").bodyAsText()
        }
    }
}
