package fr.passerelle.client.core.data.remote

import fr.passerelle.client.core.data.remote.dto.ApiErrorDto
import fr.passerelle.client.core.data.remote.dto.AuthSessionDto
import fr.passerelle.client.core.data.remote.dto.RefreshRequestDto
import fr.passerelle.client.core.domain.error.AppError
import fr.passerelle.client.core.domain.error.Resource
import fr.passerelle.client.core.platform.ServerUrlProvider
import fr.passerelle.client.core.platform.SessionStore
import fr.passerelle.client.core.platform.StoredSession
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.ClientRequestException
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.plugins.HttpResponseValidator
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.ResponseException
import io.ktor.client.plugins.ServerResponseException
import io.ktor.client.plugins.auth.Auth
import io.ktor.client.plugins.auth.authProvider
import io.ktor.client.plugins.auth.providers.BearerAuthProvider
import io.ktor.client.plugins.auth.providers.BearerTokens
import io.ktor.client.plugins.auth.providers.bearer
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.encodedPath
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json

internal val PasserelleJson = Json {
    ignoreUnknownKeys = true
    isLenient = true
    encodeDefaults = true
}

private fun isProtectedApiPath(encodedPath: String): Boolean =
    !encodedPath.endsWith("/api/v1/auth/login") &&
        !encodedPath.endsWith("/api/v1/auth/refresh") &&
        !encodedPath.endsWith("/health")

private fun invalidateSession(
    sessionStore: SessionStore,
    client: HttpClient,
) {
    sessionStore.clear()
    client.clearCachedBearerTokens()
}

internal expect fun createDefaultHttpClientEngine(): HttpClientEngine

internal fun createPasserelleHttpClient(
    engine: HttpClientEngine = createDefaultHttpClientEngine(),
    serverUrlProvider: ServerUrlProvider,
    sessionStore: SessionStore,
): HttpClient = HttpClient(engine) {
    expectSuccess = true
    var transientRefreshFailedAccessToken: String? = null

    install(ContentNegotiation) {
        json(PasserelleJson)
    }

    install(HttpTimeout) {
        requestTimeoutMillis = 30_000
        connectTimeoutMillis = 15_000
        socketTimeoutMillis = 30_000
    }

    HttpResponseValidator {
        handleResponseExceptionWithRequest { cause, request ->
            if (
                cause is ClientRequestException &&
                cause.response.status == HttpStatusCode.Unauthorized &&
                isProtectedApiPath(request.url.encodedPath)
            ) {
                val requestAccessToken = request.headers[HttpHeaders.Authorization]
                    ?.removePrefix("Bearer ")
                    ?.trim()
                val failedTransiently = requestAccessToken != null &&
                    requestAccessToken == transientRefreshFailedAccessToken
                if (!failedTransiently) {
                    transientRefreshFailedAccessToken = null
                    invalidateSession(sessionStore, cause.response.call.client)
                }
            }
        }
    }

    install(Auth) {
        bearer {
            loadTokens {
                sessionStore.current()?.let { stored ->
                    BearerTokens(stored.accessToken, stored.refreshToken)
                }
            }

            refreshTokens {
                val currentAccessToken = sessionStore.current()?.accessToken ?: oldTokens?.accessToken
                val refreshToken = (sessionStore.current()?.refreshToken ?: oldTokens?.refreshToken)
                    ?.takeIf { it.isNotBlank() }
                if (refreshToken == null) {
                    transientRefreshFailedAccessToken = null
                    invalidateSession(sessionStore, client)
                    return@refreshTokens null
                }
                val baseUrl = serverUrlProvider.getServerUrl().trimEnd('/')
                if (baseUrl.isEmpty()) {
                    transientRefreshFailedAccessToken = currentAccessToken
                    return@refreshTokens null
                }

                try {
                    val refreshed = client.post("$baseUrl/api/v1/auth/refresh") {
                        markAsRefreshTokenRequest()
                        contentType(ContentType.Application.Json)
                        setBody(RefreshRequestDto(refreshToken = refreshToken))
                    }.body<AuthSessionDto>()

                    transientRefreshFailedAccessToken = null
                    sessionStore.save(
                        StoredSession(
                            accessToken = refreshed.accessToken,
                            refreshToken = refreshed.refreshToken,
                            publicBaseUrl = refreshed.publicBaseUrl,
                        )
                    )
                    BearerTokens(refreshed.accessToken, refreshed.refreshToken)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: ClientRequestException) {
                    when (e.response.status) {
                        HttpStatusCode.Unauthorized,
                        HttpStatusCode.Forbidden,
                        HttpStatusCode.BadRequest,
                        -> {
                            transientRefreshFailedAccessToken = null
                            invalidateSession(sessionStore, client)
                        }
                        else -> transientRefreshFailedAccessToken = currentAccessToken
                    }
                    null
                } catch (_: Throwable) {
                    transientRefreshFailedAccessToken = currentAccessToken
                    null
                }
            }

            sendWithoutRequest { request ->
                isProtectedApiPath(request.url.encodedPath)
            }
        }
    }
}

internal fun HttpClient.clearCachedBearerTokens() {
    authProvider<BearerAuthProvider>()?.clearToken()
}

internal suspend fun <T> safeApiCall(block: suspend () -> T): Resource<T> {
    return try {
        Resource.Success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: ResponseException) {
        val rawBody = runCatching { e.response.bodyAsText() }.getOrNull()
        val parsed = rawBody?.let {
            runCatching { PasserelleJson.decodeFromString<ApiErrorDto>(it) }.getOrNull()
        }
        Resource.Error(mapApiError(e.response.status, parsed))
    } catch (_: HttpRequestTimeoutException) {
        Resource.Error(AppError.TimeoutError)
    } catch (e: Throwable) {
        Resource.Error(
            if (e is ServerResponseException) {
                AppError.ServerError(e.response.status.value, e.message)
            } else {
                AppError.NetworkError
            }
        )
    }
}

internal fun mapApiError(status: HttpStatusCode, dto: ApiErrorDto?): AppError {
    if (dto != null) {
        when (dto.code) {
            "INVALID_CREDENTIALS" -> return AppError.InvalidCredentials
            "UNAUTHORIZED" -> return AppError.Unauthorized
            "TOKEN_EXPIRED" -> return AppError.TokenExpired
            "FORBIDDEN_PATH" -> return AppError.ForbiddenPath
            "NOT_FOUND" -> return AppError.NotFound
            "SLUG_ALREADY_EXISTS" -> return AppError.SlugAlreadyExists
            "RESERVED_SLUG" -> return AppError.ReservedSlug
            "PAYLOAD_TOO_LARGE" -> return AppError.PayloadTooLarge
            "SHARE_EXPIRED" -> return AppError.ShareExpired
            "SHARE_REVOKED" -> return AppError.ShareRevoked
            "QUOTA_EXCEEDED" -> return AppError.QuotaExceeded
            "INVALID_PASSWORD" -> return AppError.InvalidPassword
            "RATE_LIMITED" -> return AppError.RateLimited
            "INTERNAL_ERROR" -> return AppError.ServerError(status.value, dto.message)
        }
    }
    return when (status) {
        HttpStatusCode.Unauthorized -> AppError.Unauthorized
        HttpStatusCode.Forbidden -> AppError.ForbiddenPath
        HttpStatusCode.NotFound -> AppError.NotFound
        HttpStatusCode.Conflict -> AppError.SlugAlreadyExists
        HttpStatusCode.PayloadTooLarge -> AppError.PayloadTooLarge
        HttpStatusCode.TooManyRequests -> AppError.RateLimited
        else -> AppError.ServerError(status.value, dto?.message)
    }
}
