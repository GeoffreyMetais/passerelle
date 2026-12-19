package fr.passerelle.client.core.data.remote

import fr.passerelle.client.core.data.remote.dto.ApiErrorDto
import fr.passerelle.client.core.data.remote.dto.AuthSessionDto
import fr.passerelle.client.core.data.remote.dto.RefreshRequestDto
import fr.passerelle.client.core.data.repository.ROOT_DIRECTORY_CACHE_KEY
import fr.passerelle.client.core.domain.error.AppError
import fr.passerelle.client.core.domain.error.Resource
import fr.passerelle.client.core.platform.LocalKeyValueStore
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
import io.ktor.client.plugins.auth.AuthCircuitBreaker
import io.ktor.client.plugins.auth.authProvider
import io.ktor.client.plugins.auth.providers.BearerAuthProvider
import io.ktor.client.plugins.auth.providers.BearerTokens
import io.ktor.client.plugins.auth.providers.bearer
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.client.statement.request
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.encodedPath
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Clock
import kotlinx.serialization.json.Json

internal val PasserelleJson = Json {
    ignoreUnknownKeys = true
    isLenient = true
    encodeDefaults = true
}

private fun isProtectedApiPath(encodedPath: String): Boolean =
    !encodedPath.endsWith("/api/v1/auth/login") &&
        !encodedPath.endsWith("/api/v1/auth/refresh") &&
        !encodedPath.endsWith("/api/v1/auth/status") &&
        !encodedPath.endsWith("/api/v1/auth/setup") &&
        !encodedPath.endsWith("/api/v1/auth/2fa/verify") &&
        !encodedPath.contains("/api/v1/auth/2fa/webauthn/authenticate/") &&
        !encodedPath.contains("/api/v1/auth/2fa/onboarding/") &&
        !encodedPath.contains("/api/v1/invites/") &&
        !encodedPath.endsWith("/health")

private fun isCredentialCheckEndpoint(encodedPath: String): Boolean =
    encodedPath.endsWith("/api/v1/auth/password") ||
        encodedPath.endsWith("/api/v1/auth/2fa/totp/confirm") ||
        encodedPath.endsWith("/api/v1/auth/2fa/totp/disable") ||
        encodedPath.endsWith("/api/v1/auth/2fa/recovery-codes/regenerate") ||
        encodedPath.endsWith("/api/v1/auth/2fa/webauthn/register/finish")

private fun invalidateSession(
    sessionStore: SessionStore,
    client: HttpClient,
    localCache: LocalKeyValueStore?,
) {
    sessionStore.clear()
    localCache?.remove(ROOT_DIRECTORY_CACHE_KEY)
    client.clearCachedBearerTokens()
}

internal expect fun createDefaultHttpClientEngine(): HttpClientEngine

internal fun createPasserelleHttpClient(
    engine: HttpClientEngine = createDefaultHttpClientEngine(),
    serverUrlProvider: ServerUrlProvider,
    sessionStore: SessionStore,
    localCache: LocalKeyValueStore? = null,
    nowEpochSeconds: () -> Long = { Clock.System.now().epochSeconds },
): HttpClient {
    var clientRef: HttpClient? = null
    val refreshMutex = Mutex()
    var transientRefreshFailedAccessToken: String? = null

    suspend fun performTokenRefresh(
        client: HttpClient,
        fallbackAccessToken: String?,
        fallbackRefreshToken: String?,
    ): BearerTokens? = refreshMutex.withLock {
        val currentSession = sessionStore.current()
        // Another concurrent caller may have already refreshed the session while we waited for the lock.
        if (
            currentSession != null &&
            fallbackAccessToken != null &&
            currentSession.accessToken != fallbackAccessToken &&
            !JwtExpiryChecker.isExpired(currentSession.accessToken, nowEpochSeconds())
        ) {
            return@withLock BearerTokens(currentSession.accessToken, currentSession.refreshToken)
        }

        val currentAccessToken = currentSession?.accessToken ?: fallbackAccessToken
        val refreshToken = (currentSession?.refreshToken ?: fallbackRefreshToken)
            ?.takeIf { it.isNotBlank() }
        if (refreshToken == null) {
            transientRefreshFailedAccessToken = null
            invalidateSession(sessionStore, client, localCache)
            return@withLock null
        }
        val baseUrl = serverUrlProvider.getServerUrl().trimEnd('/')
        if (baseUrl.isEmpty()) {
            transientRefreshFailedAccessToken = currentAccessToken
            return@withLock null
        }

        try {
            val refreshed = client.post("$baseUrl/api/v1/auth/refresh") {
                attributes.put(AuthCircuitBreaker, Unit)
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
                HttpStatusCode.RequestTimeout,
                HttpStatusCode.TooManyRequests,
                -> transientRefreshFailedAccessToken = currentAccessToken
                else -> {
                    transientRefreshFailedAccessToken = null
                    invalidateSession(sessionStore, client, localCache)
                }
            }
            null
        } catch (_: Throwable) {
            transientRefreshFailedAccessToken = currentAccessToken
            null
        }
    }

    return HttpClient(engine) {
        expectSuccess = true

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
                    isProtectedApiPath(request.url.encodedPath) &&
                    !isCredentialCheckEndpoint(request.url.encodedPath)
                ) {
                    val requestAccessToken = request.headers[HttpHeaders.Authorization]
                        ?.removePrefix("Bearer ")
                        ?.trim()
                    val failedTransiently = requestAccessToken != null &&
                        requestAccessToken == transientRefreshFailedAccessToken
                    if (!failedTransiently) {
                        transientRefreshFailedAccessToken = null
                        invalidateSession(sessionStore, cause.response.call.client, localCache)
                    }
                }
            }
        }

        install(Auth) {
            bearer {
                loadTokens {
                    val stored = sessionStore.current() ?: return@loadTokens null
                    val client = clientRef
                    if (
                        client != null &&
                        stored.refreshToken.isNotBlank() &&
                        JwtExpiryChecker.isExpired(stored.accessToken, nowEpochSeconds())
                    ) {
                        performTokenRefresh(
                            client = client,
                            fallbackAccessToken = stored.accessToken,
                            fallbackRefreshToken = stored.refreshToken,
                        ) ?: sessionStore.current()?.let { BearerTokens(it.accessToken, it.refreshToken) }
                    } else {
                        BearerTokens(stored.accessToken, stored.refreshToken)
                    }
                }

                refreshTokens {
                    if (isCredentialCheckEndpoint(response.request.url.encodedPath)) {
                        return@refreshTokens null
                    }
                    performTokenRefresh(
                        client = client,
                        fallbackAccessToken = oldTokens?.accessToken,
                        fallbackRefreshToken = oldTokens?.refreshToken,
                    )
                }

                sendWithoutRequest { request ->
                    isProtectedApiPath(request.url.encodedPath)
                }
            }
        }
    }.also { clientRef = it }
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
            "FORBIDDEN" -> return AppError.Forbidden
            "FORBIDDEN_PATH" -> return AppError.ForbiddenPath
            "READ_ONLY" -> return AppError.ReadOnly(dto.message)
            "NOT_FOUND" -> return AppError.NotFound
            "ALREADY_EXISTS" -> return AppError.AlreadyExists(dto.message)
            "CONFLICT" -> return AppError.Conflict(dto.message)
            "INVALID_OPERATION" -> return AppError.InvalidOperation(dto.message)
            "SLUG_ALREADY_EXISTS" -> return AppError.SlugAlreadyExists
            "RESERVED_SLUG" -> return AppError.ReservedSlug
            "ROOT_ALREADY_EXISTS" -> return AppError.RootAlreadyExists
            "USER_ALREADY_EXISTS" -> return AppError.UserAlreadyExists
            "SETUP_ALREADY_COMPLETED" -> return AppError.SetupAlreadyCompleted
            "INVALID_INVITE" -> return AppError.InvalidInvite
            "INVITE_EXPIRED" -> return AppError.InviteExpired
            "INVITE_ALREADY_USED" -> return AppError.InviteAlreadyUsed
            "ACCOUNT_DISABLED" -> return AppError.AccountDisabled
            "LAST_ADMIN_PROTECTED" -> return AppError.LastAdminProtected
            "VALIDATION_ERROR" -> return AppError.ValidationError("server", dto.message)
            "PAYLOAD_TOO_LARGE" -> return AppError.PayloadTooLarge
            "SHARE_EXPIRED" -> return AppError.ShareExpired
            "SHARE_REVOKED" -> return AppError.ShareRevoked
            "QUOTA_EXCEEDED" -> return AppError.QuotaExceeded
            "INVALID_PASSWORD" -> return AppError.InvalidPassword
            "INVALID_TWO_FACTOR_CODE" -> return AppError.InvalidTwoFactorCode
            "TWO_FACTOR_REQUIRED" -> return AppError.TwoFactorRequired
            "TWO_FACTOR_CHALLENGE_EXPIRED" -> return AppError.TwoFactorChallengeExpired
            "SECURITY_KEY_NOT_FOUND" -> return AppError.SecurityKeyNotFound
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
