package fr.passerelle.client.core.data

import fr.passerelle.client.core.data.remote.createPasserelleHttpClient
import fr.passerelle.client.core.data.repository.AuthRepositoryImpl
import fr.passerelle.client.core.data.repository.FileRepositoryImpl
import fr.passerelle.client.core.data.repository.ShareRepositoryImpl
import fr.passerelle.client.core.domain.error.AppError
import fr.passerelle.client.core.domain.error.Resource
import fr.passerelle.client.core.domain.model.CreateShareParams
import fr.passerelle.client.core.domain.model.SortDirection
import fr.passerelle.client.core.domain.model.SortOption
import fr.passerelle.client.core.domain.model.UpdateShareParams
import fr.passerelle.client.core.platform.ServerUrlProvider
import fr.passerelle.client.core.platform.SessionStore
import fr.passerelle.client.core.platform.StoredSession
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class InMemorySessionStore(initial: StoredSession? = null) : SessionStore {
    private val _session = MutableStateFlow(initial)
    override val session: StateFlow<StoredSession?> = _session.asStateFlow()
    override fun current(): StoredSession? = _session.value
    override fun save(session: StoredSession) { _session.value = session }
    override fun clear() { _session.value = null }
}

private class FixedServerUrlProvider(private var url: String = "https://s.domaine.fr") : ServerUrlProvider {
    override val isServerUrlConfigurable: Boolean = true
    override suspend fun getServerUrl(): String = url
    override suspend fun setServerUrl(url: String) { this.url = url }
}

class CoreDataRepositoriesTest {

    @Test
    fun `auth repository login serializes camelCase payload and stores tokens`() = runTest {
        var capturedRequest: HttpRequestData? = null
        val engine = MockEngine { request ->
            capturedRequest = request
            respond(
                content = """
                    {
                      "accessToken": "acc_123",
                      "refreshToken": "ref_456",
                      "expiresInSeconds": 900,
                      "publicBaseUrl": "https://s.domaine.fr"
                    }
                """.trimIndent(),
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
            )
        }
        val sessionStore = InMemorySessionStore()
        val urlProvider = FixedServerUrlProvider()
        val client = createPasserelleHttpClient(engine, urlProvider, sessionStore)
        val repo = AuthRepositoryImpl(client, urlProvider, sessionStore)

        val result = repo.login("https://s.domaine.fr/", "admin", "secret", "PWA Web")

        val session = assertIs<Resource.Success<*>>(result)
        assertEquals("https://s.domaine.fr/api/v1/auth/login", capturedRequest?.url.toString())
        val bodyText = (capturedRequest?.body as TextContent).text
        assertTrue(bodyText.contains(""""username":"admin""""))
        assertTrue(bodyText.contains(""""password":"secret""""))
        assertTrue(bodyText.contains(""""deviceName":"PWA Web""""))
        assertEquals("acc_123", sessionStore.current()?.accessToken)
        assertEquals("ref_456", sessionStore.current()?.refreshToken)
        assertNotNull(session.data)
    }

    @Test
    fun `auth repository maps INVALID_CREDENTIALS and RATE_LIMITED error codes`() = runTest {
        val engine = MockEngine { request ->
            val body = (request.body as TextContent).text
            if (body.contains("bad")) {
                respond(
                    content = """{"code":"INVALID_CREDENTIALS","message":"Identifiants invalides"}""",
                    status = HttpStatusCode.Unauthorized,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
            } else {
                respond(
                    content = """{"code":"RATE_LIMITED","message":"Trop de tentatives"}""",
                    status = HttpStatusCode.TooManyRequests,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
            }
        }
        val repo = AuthRepositoryImpl(
            createPasserelleHttpClient(engine, FixedServerUrlProvider(), InMemorySessionStore()),
            FixedServerUrlProvider(),
            InMemorySessionStore(),
        )

        val invalid = repo.login("https://s.domaine.fr", "bad", "pass", "Web")
        val limited = repo.login("https://s.domaine.fr", "admin", "pass", "Web")

        assertEquals(AppError.InvalidCredentials, assertIs<Resource.Error>(invalid).error)
        assertEquals(AppError.RateLimited, assertIs<Resource.Error>(limited).error)
    }

    @Test
    fun `bearer auth plugin refreshes expired access token transparently and retries`() = runTest {
        var calls = 0
        val engine = MockEngine { request ->
            calls++
            when (request.url.encodedPath) {
                "/api/v1/files" -> {
                    val authHeader = request.headers[HttpHeaders.Authorization]
                    if (authHeader == "Bearer expired_token") {
                        respond(
                            content = """{"code":"TOKEN_EXPIRED","message":"Expired"}""",
                            status = HttpStatusCode.Unauthorized,
                            headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                        )
                    } else if (authHeader == "Bearer fresh_token") {
                        respond(
                            content = """
                                {
                                  "currentPath": "",
                                  "parentPath": null,
                                  "breadcrumbs": [{"name":"Racine","path":""}],
                                  "entries": []
                                }
                            """.trimIndent(),
                            status = HttpStatusCode.OK,
                            headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                        )
                    } else {
                        respond("unauthorized", HttpStatusCode.Unauthorized)
                    }
                }
                "/api/v1/auth/refresh" -> {
                    respond(
                        content = """
                            {
                              "accessToken": "fresh_token",
                              "refreshToken": "fresh_refresh",
                              "expiresInSeconds": 900,
                              "publicBaseUrl": "https://s.domaine.fr"
                            }
                        """.trimIndent(),
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                    )
                }
                else -> respond("not found", HttpStatusCode.NotFound)
            }
        }
        val sessionStore = InMemorySessionStore(
            StoredSession("expired_token", "old_refresh", "https://s.domaine.fr")
        )
        val urlProvider = FixedServerUrlProvider()
        val fileRepo = FileRepositoryImpl(
            createPasserelleHttpClient(engine, urlProvider, sessionStore),
            urlProvider,
        )

        val result = fileRepo.browse(path = "", sortBy = SortOption.NAME, sortOrder = SortDirection.ASC)

        assertIs<Resource.Success<*>>(result)
        assertEquals("fresh_token", sessionStore.current()?.accessToken)
        assertEquals("fresh_refresh", sessionStore.current()?.refreshToken)
        assertTrue(calls >= 3)
    }

    @Test
    fun `refresh returning 401 clears stored session`() = runTest {
        val engine = MockEngine { request ->
            when (request.url.encodedPath) {
                "/api/v1/files" -> respond(
                    content = """{"code":"TOKEN_EXPIRED","message":"Expired"}""",
                    status = HttpStatusCode.Unauthorized,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
                "/api/v1/auth/refresh" -> respond(
                    content = """{"code":"UNAUTHORIZED","message":"Invalid refresh"}""",
                    status = HttpStatusCode.Unauthorized,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
                else -> respond("not found", HttpStatusCode.NotFound)
            }
        }
        val sessionStore = InMemorySessionStore(
            StoredSession("expired_token", "dead_refresh", "https://s.domaine.fr")
        )
        val urlProvider = FixedServerUrlProvider()
        val fileRepo = FileRepositoryImpl(
            createPasserelleHttpClient(engine, urlProvider, sessionStore),
            urlProvider,
        )

        val result = fileRepo.browse()

        assertIs<Resource.Error>(result)
        assertNull(sessionStore.current())
    }

    @Test
    fun `file repository parses browse search thumbnail and direct download url`() = runTest {
        val engine = MockEngine { request ->
            when (request.url.encodedPath) {
                "/api/v1/files" -> respond(
                    content = """
                        {
                          "currentPath": "Photos/Vacances",
                          "parentPath": "Photos",
                          "breadcrumbs": [
                            { "name": "Racine", "path": "" },
                            { "name": "Photos", "path": "Photos" },
                            { "name": "Vacances", "path": "Photos/Vacances" }
                          ],
                          "entries": [
                            {
                              "name": "plage.jpg",
                              "path": "Photos/Vacances/plage.jpg",
                              "isDirectory": false,
                              "sizeBytes": 3450120,
                              "modifiedAt": "2026-10-14T08:15:30Z",
                              "mimeType": "image/jpeg",
                              "hasThumbnail": true,
                              "activeShareCount": 2
                            }
                          ]
                        }
                    """.trimIndent(),
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
                "/api/v1/files/search" -> {
                    assertEquals("image", request.url.parameters["type"])
                    assertEquals("size", request.url.parameters["sortBy"])
                    assertEquals("desc", request.url.parameters["sortOrder"])
                    assertEquals("true", request.url.parameters["refresh"])
                    respond(
                        content = """{"query":"plage","totalCount":42,"truncated":true,"results":[]}""",
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                    )
                }
                "/api/v1/files/thumbnail" -> respond(
                    content = byteArrayOf(1, 2, 3, 4),
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "image/webp"),
                )
                "/api/v1/files/download-ticket" -> respond(
                    content = """{"ticket":"dl-ticket-123","expiresInSeconds":60}""",
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
                "/api/v1/files/download" -> {
                    assertEquals("Photos/Vacances/plage.jpg", request.url.parameters["path"])
                    assertEquals("true", request.url.parameters["inline"])
                    respond(
                        content = byteArrayOf(10, 20, 30, 40, 50),
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, "image/jpeg"),
                    )
                }
                else -> respond("not found", HttpStatusCode.NotFound)
            }
        }
        val sessionStore = InMemorySessionStore(StoredSession("tok", "ref", "https://s.domaine.fr"))
        val urlProvider = FixedServerUrlProvider()
        val repo = FileRepositoryImpl(createPasserelleHttpClient(engine, urlProvider, sessionStore), urlProvider)

        val browse = assertIs<Resource.Success<*>>(repo.browse("Photos/Vacances")).data as fr.passerelle.client.core.domain.model.DirectoryContent
        assertEquals("Photos", browse.parentPath)
        assertEquals(3, browse.breadcrumbs.size)
        assertEquals(2, browse.entries.first().activeShareCount)
        assertEquals(browse, repo.getCachedDirectory("Photos/Vacances"))

        val search = assertIs<Resource.Success<fr.passerelle.client.core.domain.model.SearchResult>>(
            repo.search(
                query = "plage",
                category = fr.passerelle.client.core.domain.model.FileCategory.IMAGE,
                sortBy = fr.passerelle.client.core.domain.model.SortOption.SIZE,
                sortOrder = fr.passerelle.client.core.domain.model.SortDirection.DESC,
                refresh = true,
            )
        ).data
        assertTrue(search.entries.isEmpty())
        assertEquals(42, search.totalCount)
        assertTrue(search.truncated)

        val thumb = assertIs<Resource.Success<ByteArray>>(repo.getThumbnail("Photos/Vacances/plage.jpg"))
        assertEquals(4, thumb.data.size)

        val fullBytes = assertIs<Resource.Success<ByteArray>>(repo.getFileBytes("Photos/Vacances/plage.jpg"))
        assertEquals(5, fullBytes.data.size)
        assertEquals(10.toByte(), fullBytes.data[0])

        val downloadUrl = assertIs<Resource.Success<String>>(
            repo.getDirectDownloadUrl("Photos/Vacances/plage.jpg", inline = true)
        ).data
        assertTrue(downloadUrl.contains("/api/v1/files/download"))
        assertTrue(downloadUrl.contains("ticket=dl-ticket-123"))
        assertTrue(downloadUrl.contains("inline=true"))
    }

    @Test
    fun `share repository maps create get patch delete and qr svg`() = runTest {
        val shareJson = """
            {
              "id": "01936d8a-7c10-7000-8000-000000000001",
              "slug": "vacances-ete",
              "publicUrl": "https://s.domaine.fr/vacances-ete",
              "directDownloadUrl": "https://s.domaine.fr/d/vacances-ete",
              "targetName": "Vacances",
              "relativePath": "Photos/Vacances",
              "isDirectory": true,
              "hasPassword": true,
              "expiresAt": "2026-12-04T09:30:00Z",
              "maxDownloads": 10,
              "downloadCount": 2,
              "isRevoked": false,
              "isActive": true,
              "createdAt": "2026-11-27T09:30:00Z",
              "lastAccessedAt": "2026-11-27T10:00:00Z"
            }
        """.trimIndent()
        val engine = MockEngine { request ->
            when {
                request.url.encodedPath == "/api/v1/shares" && request.method == HttpMethod.Post -> respond(
                    content = shareJson,
                    status = HttpStatusCode.Created,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
                request.url.encodedPath == "/api/v1/shares" && request.method == HttpMethod.Get -> respond(
                    content = """{"shares":[$shareJson]}""",
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
                request.url.encodedPath.startsWith("/api/v1/shares/") && request.method == HttpMethod.Patch -> respond(
                    content = shareJson.replace(""""isRevoked": false""", """"isRevoked": true""").replace(""""isActive": true""", """"isActive": false"""),
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
                request.url.encodedPath.endsWith("/qr") && request.method == HttpMethod.Get -> respond(
                    content = """<svg viewBox="0 0 21 21"><rect x="0" y="0" width="1" height="1"/></svg>""",
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "image/svg+xml"),
                )
                request.url.encodedPath.startsWith("/api/v1/shares/") && request.method == HttpMethod.Delete -> respond(
                    content = "",
                    status = HttpStatusCode.NoContent,
                )
                else -> respond("not found", HttpStatusCode.NotFound)
            }
        }
        val sessionStore = InMemorySessionStore(StoredSession("tok", "ref", "https://s.domaine.fr"))
        val urlProvider = FixedServerUrlProvider()
        val repo = ShareRepositoryImpl(createPasserelleHttpClient(engine, urlProvider, sessionStore), urlProvider)

        val created = assertIs<Resource.Success<*>>(
            repo.createShare(CreateShareParams("Photos/Vacances", customSlug = "vacances-ete", expiresInSeconds = 604800, maxDownloads = 10))
        ).data as fr.passerelle.client.core.domain.model.ShareLink
        assertEquals("vacances-ete", created.slug)
        assertTrue(created.isDirectory)

        val observedAfterCreate = (repo.observeShares() as kotlinx.coroutines.flow.StateFlow<List<fr.passerelle.client.core.domain.model.ShareLink>>).value
        assertEquals(listOf(created), observedAfterCreate)

        val list = assertIs<Resource.Success<*>>(repo.getShares(path = "Photos/Vacances", activeOnly = true)).data as List<*>
        assertEquals(1, list.size)

        val updated = assertIs<Resource.Success<*>>(repo.updateShare(UpdateShareParams(created.id, isRevoked = true))).data as fr.passerelle.client.core.domain.model.ShareLink
        assertFalse(updated.isActive)
        val observedAfterUpdate = (repo.observeShares() as kotlinx.coroutines.flow.StateFlow<List<fr.passerelle.client.core.domain.model.ShareLink>>).value
        assertFalse(observedAfterUpdate.first().isActive)

        val qr = assertIs<Resource.Success<String>>(repo.getShareQrSvg(created.id))
        assertTrue(qr.data.contains("<svg"))

        val deleted = repo.deleteShare(created.id)
        assertIs<Resource.Success<Unit>>(deleted)
        val observedAfterDelete = (repo.observeShares() as kotlinx.coroutines.flow.StateFlow<List<fr.passerelle.client.core.domain.model.ShareLink>>).value
        assertTrue(observedAfterDelete.isEmpty())
    }

    @Test
    fun `repositories support subpath baseUrl for login files shares and token refresh`() = runTest {
        val capturedUrls = mutableListOf<String>()
        val engine = MockEngine { request ->
            val fullUrl = request.url.toString()
            capturedUrls.add("${request.method.value} $fullUrl")
            when {
                fullUrl == "https://partage.exemple.fr/passerelle-api/api/v1/auth/login" &&
                    request.method == HttpMethod.Post -> respond(
                    content = """
                        {
                          "accessToken": "expired_subpath_token",
                          "refreshToken": "subpath_refresh_1",
                          "expiresInSeconds": 900,
                          "publicBaseUrl": "https://partage.exemple.fr/passerelle-api"
                        }
                    """.trimIndent(),
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
                fullUrl.startsWith("https://partage.exemple.fr/passerelle-api/api/v1/files") &&
                    request.method == HttpMethod.Get -> {
                    val authHeader = request.headers[HttpHeaders.Authorization]
                    if (authHeader == "Bearer expired_subpath_token") {
                        respond(
                            content = """{"code":"TOKEN_EXPIRED","message":"Expired"}""",
                            status = HttpStatusCode.Unauthorized,
                            headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                        )
                    } else if (authHeader == "Bearer fresh_subpath_token") {
                        respond(
                            content = """
                                {
                                  "currentPath": "",
                                  "parentPath": null,
                                  "breadcrumbs": [{"name":"Racine","path":""}],
                                  "entries": []
                                }
                            """.trimIndent(),
                            status = HttpStatusCode.OK,
                            headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                        )
                    } else {
                        respond("unauthorized", HttpStatusCode.Unauthorized)
                    }
                }
                fullUrl == "https://partage.exemple.fr/passerelle-api/api/v1/auth/refresh" &&
                    request.method == HttpMethod.Post -> respond(
                    content = """
                        {
                          "accessToken": "fresh_subpath_token",
                          "refreshToken": "subpath_refresh_2",
                          "expiresInSeconds": 900,
                          "publicBaseUrl": "https://partage.exemple.fr/passerelle-api"
                        }
                    """.trimIndent(),
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
                fullUrl == "https://partage.exemple.fr/passerelle-api/api/v1/shares" &&
                    request.method == HttpMethod.Post -> respond(
                    content = """
                        {
                          "id": "01936d8a-7c10-7000-8000-000000000009",
                          "slug": "subpath-doc",
                          "publicUrl": "https://partage.exemple.fr/passerelle-api/subpath-doc",
                          "directDownloadUrl": "https://partage.exemple.fr/passerelle-api/d/subpath-doc",
                          "targetName": "readme.txt",
                          "relativePath": "readme.txt",
                          "isDirectory": false,
                          "hasPassword": false,
                          "expiresAt": null,
                          "maxDownloads": null,
                          "downloadCount": 0,
                          "isRevoked": false,
                          "isActive": true,
                          "createdAt": "2026-11-27T09:30:00Z",
                          "lastAccessedAt": null
                        }
                    """.trimIndent(),
                    status = HttpStatusCode.Created,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
                else -> respond("not found: $fullUrl", HttpStatusCode.NotFound)
            }
        }

        val sessionStore = InMemorySessionStore()
        val urlProvider = FixedServerUrlProvider("https://partage.exemple.fr/passerelle-api")
        val client = createPasserelleHttpClient(engine, urlProvider, sessionStore)
        val authRepo = AuthRepositoryImpl(client, urlProvider, sessionStore)
        val fileRepo = FileRepositoryImpl(client, urlProvider)
        val shareRepo = ShareRepositoryImpl(client, urlProvider)

        val loginRes = authRepo.login(
            serverUrl = "https://partage.exemple.fr/passerelle-api/",
            username = "admin",
            password = "secret",
            deviceName = "PWA Web",
        )
        assertIs<Resource.Success<*>>(loginRes)

        val filesRes = fileRepo.browse(path = "", sortBy = SortOption.NAME, sortOrder = SortDirection.ASC)
        assertIs<Resource.Success<*>>(filesRes)

        val shareRes = shareRepo.createShare(CreateShareParams(relativePath = "readme.txt", customSlug = "subpath-doc"))
        val createdShare = assertIs<Resource.Success<*>>(shareRes).data as fr.passerelle.client.core.domain.model.ShareLink
        assertEquals("https://partage.exemple.fr/passerelle-api/subpath-doc", createdShare.publicUrl)

        assertTrue(capturedUrls.any { it == "POST https://partage.exemple.fr/passerelle-api/api/v1/auth/login" })
        assertTrue(capturedUrls.any { it.startsWith("GET https://partage.exemple.fr/passerelle-api/api/v1/files") })
        assertTrue(capturedUrls.any { it == "POST https://partage.exemple.fr/passerelle-api/api/v1/auth/refresh" })
        assertTrue(capturedUrls.any { it == "POST https://partage.exemple.fr/passerelle-api/api/v1/shares" })
    }

    @Test
    fun `re-login after expired session clears cached bearer tokens so subsequent requests succeed`() = runTest {
        val observedBrowseAuthHeaders = mutableListOf<String?>()
        val engine = MockEngine { request ->
            val path = request.url.encodedPath
            val authHeader = request.headers[HttpHeaders.Authorization]
            when {
                path == "/api/v1/files" && authHeader == "Bearer fresh_acc" -> {
                    observedBrowseAuthHeaders += authHeader
                    respond(
                        content = """{"currentPath":"","parentPath":null,"breadcrumbs":[],"entries":[]}""",
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                    )
                }
                path == "/api/v1/files" -> {
                    observedBrowseAuthHeaders += authHeader
                    respond(
                        content = """{"code":"UNAUTHORIZED","message":"Invalid token"}""",
                        status = HttpStatusCode.Unauthorized,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                    )
                }
                path == "/api/v1/auth/refresh" -> respond(
                    content = """{"code":"UNAUTHORIZED","message":"Refresh token revoked"}""",
                    status = HttpStatusCode.Unauthorized,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
                path == "/api/v1/auth/login" -> respond(
                    content = """
                        {
                          "accessToken": "fresh_acc",
                          "refreshToken": "fresh_ref",
                          "expiresInSeconds": 900,
                          "publicBaseUrl": "https://s.domaine.fr"
                        }
                    """.trimIndent(),
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
                else -> respond("not found: $path", HttpStatusCode.NotFound)
            }
        }

        val sessionStore = InMemorySessionStore(
            StoredSession(
                accessToken = "stale_acc",
                refreshToken = "stale_ref",
                publicBaseUrl = "https://s.domaine.fr",
            )
        )
        val urlProvider = FixedServerUrlProvider("https://s.domaine.fr")
        val client = createPasserelleHttpClient(engine, urlProvider, sessionStore)
        val authRepo = AuthRepositoryImpl(client, urlProvider, sessionStore)
        val fileRepo = FileRepositoryImpl(client, urlProvider)

        // 1. Stale session fails browse + refresh and is cleared
        val staleBrowse = fileRepo.browse("", SortOption.NAME, SortDirection.ASC)
        assertIs<Resource.Error>(staleBrowse)
        assertNull(sessionStore.current())

        // 2. User logs in again with valid credentials
        val loginRes = authRepo.login("https://s.domaine.fr", "admin", "secret", "Android")
        assertIs<Resource.Success<*>>(loginRes)
        assertEquals("fresh_acc", sessionStore.current()?.accessToken)

        // 3. Subsequent browse MUST use fresh_acc, not the stale cached token from step 1
        val freshBrowse = fileRepo.browse("", SortOption.NAME, SortDirection.ASC)
        assertIs<Resource.Success<*>>(freshBrowse)
        assertEquals("fresh_acc", sessionStore.current()?.accessToken)
        assertEquals("Bearer fresh_acc", observedBrowseAuthHeaders.last())
    }

    @Test
    fun `protected 401 clears session even when WWW-Authenticate bypasses bearer refresh`() = runTest {
        val engine = MockEngine { request ->
            when (request.url.encodedPath) {
                "/api/v1/files" -> respond(
                    content = """{"code":"UNAUTHORIZED","message":"Invalid token"}""",
                    status = HttpStatusCode.Unauthorized,
                    headers = headersOf(
                        HttpHeaders.ContentType to listOf(ContentType.Application.Json.toString()),
                        HttpHeaders.WWWAuthenticate to listOf("""Basic realm="proxy""""),
                    ),
                )
                else -> respond("not found", HttpStatusCode.NotFound)
            }
        }
        val sessionStore = InMemorySessionStore(
            StoredSession("invalid_acc", "invalid_ref", "https://s.domaine.fr")
        )
        val urlProvider = FixedServerUrlProvider()
        val fileRepo = FileRepositoryImpl(
            createPasserelleHttpClient(engine, urlProvider, sessionStore),
            urlProvider,
        )

        val result = fileRepo.browse()

        assertIs<Resource.Error>(result)
        assertNull(sessionStore.current())
    }

    @Test
    fun `protected 401 clears session when retried request after refresh remains unauthorized`() = runTest {
        val engine = MockEngine { request ->
            when (request.url.encodedPath) {
                "/api/v1/files" -> respond(
                    content = """{"code":"UNAUTHORIZED","message":"Invalid token"}""",
                    status = HttpStatusCode.Unauthorized,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
                "/api/v1/auth/refresh" -> respond(
                    content = """
                        {
                          "accessToken": "still_rejected_token",
                          "refreshToken": "new_refresh",
                          "expiresInSeconds": 900,
                          "publicBaseUrl": "https://s.domaine.fr"
                        }
                    """.trimIndent(),
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
                else -> respond("not found", HttpStatusCode.NotFound)
            }
        }
        val sessionStore = InMemorySessionStore(
            StoredSession("stale_acc", "old_ref", "https://s.domaine.fr")
        )
        val urlProvider = FixedServerUrlProvider()
        val fileRepo = FileRepositoryImpl(
            createPasserelleHttpClient(engine, urlProvider, sessionStore),
            urlProvider,
        )

        val result = fileRepo.browse()

        assertIs<Resource.Error>(result)
        assertNull(sessionStore.current())
    }

    @Test
    fun `protected 401 with blank refresh token clears stored session`() = runTest {
        val engine = MockEngine { request ->
            when (request.url.encodedPath) {
                "/api/v1/files" -> respond(
                    content = """{"code":"TOKEN_EXPIRED","message":"Expired"}""",
                    status = HttpStatusCode.Unauthorized,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
                else -> respond("not found", HttpStatusCode.NotFound)
            }
        }
        val sessionStore = InMemorySessionStore(
            StoredSession("expired_acc", "", "https://s.domaine.fr")
        )
        val urlProvider = FixedServerUrlProvider()
        val fileRepo = FileRepositoryImpl(
            createPasserelleHttpClient(engine, urlProvider, sessionStore),
            urlProvider,
        )

        val result = fileRepo.browse()

        assertIs<Resource.Error>(result)
        assertNull(sessionStore.current())
    }

    @Test
    fun `transient 503 during token refresh preserves stored session`() = runTest {
        val engine = MockEngine { request ->
            when (request.url.encodedPath) {
                "/api/v1/files" -> respond(
                    content = """{"code":"TOKEN_EXPIRED","message":"Expired"}""",
                    status = HttpStatusCode.Unauthorized,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
                "/api/v1/auth/refresh" -> respond(
                    content = """{"code":"INTERNAL_ERROR","message":"Restarting"}""",
                    status = HttpStatusCode.ServiceUnavailable,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
                else -> respond("not found", HttpStatusCode.NotFound)
            }
        }
        val sessionStore = InMemorySessionStore(
            StoredSession("expired_acc", "valid_ref", "https://s.domaine.fr")
        )
        val urlProvider = FixedServerUrlProvider()
        val fileRepo = FileRepositoryImpl(
            createPasserelleHttpClient(engine, urlProvider, sessionStore),
            urlProvider,
        )

        val result = fileRepo.browse()

        assertIs<Resource.Error>(result)
        assertNotNull(sessionStore.current())
        assertEquals("valid_ref", sessionStore.current()?.refreshToken)
    }

    @Test
    fun `auth repository exposes synchronous StateFlow true when session is already stored`() {
        val sessionStore = InMemorySessionStore(
            StoredSession("acc", "ref", "https://s.domaine.fr")
        )
        val urlProvider = FixedServerUrlProvider()
        val client = createPasserelleHttpClient(MockEngine { respond("", HttpStatusCode.OK) }, urlProvider, sessionStore)
        val repo = AuthRepositoryImpl(client, urlProvider, sessionStore)

        val stateFlow: StateFlow<Boolean> = repo.observeIsAuthenticated()

        assertTrue(stateFlow.value)
        sessionStore.clear()
        assertFalse(stateFlow.value)
    }

    @Test
    fun `expired jwt access token triggers proactive refresh without initial 401 round-trip`() = runTest {
        val requestedPaths = mutableListOf<String>()
        val authHeadersForFiles = mutableListOf<String?>()
        // JWT payload: {"sub":"admin","exp":1000} -> base64url: eyJzdWIiOiJhZG1pbiIsImV4cCI6MTAwMH0
        val expiredJwt = "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJhZG1pbiIsImV4cCI6MTAwMH0.sig"
        // JWT payload: {"sub":"admin","exp":9999999999} -> base64url: eyJzdWIiOiJhZG1pbiIsImV4cCI6OTk5OTk5OTk5OX0
        val freshJwt = "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJhZG1pbiIsImV4cCI6OTk5OTk5OTk5OX0.sig"

        val engine = MockEngine { request ->
            requestedPaths += request.url.encodedPath
            when (request.url.encodedPath) {
                "/api/v1/auth/refresh" -> respond(
                    content = """
                        {
                          "accessToken": "$freshJwt",
                          "refreshToken": "new_ref",
                          "expiresInSeconds": 900,
                          "publicBaseUrl": "https://s.domaine.fr"
                        }
                    """.trimIndent(),
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
                "/api/v1/files" -> {
                    authHeadersForFiles += request.headers[HttpHeaders.Authorization]
                    respond(
                        content = """{"currentPath":"","parentPath":null,"breadcrumbs":[{"name":"Racine","path":""}],"entries":[]}""",
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                    )
                }
                else -> respond("not found", HttpStatusCode.NotFound)
            }
        }

        val sessionStore = InMemorySessionStore(
            StoredSession(expiredJwt, "old_ref", "https://s.domaine.fr")
        )
        val urlProvider = FixedServerUrlProvider()
        val client = createPasserelleHttpClient(
            engine = engine,
            serverUrlProvider = urlProvider,
            sessionStore = sessionStore,
            nowEpochSeconds = { 2_000L },
        )
        val fileRepo = FileRepositoryImpl(client, urlProvider)

        val result = fileRepo.browse()

        assertIs<Resource.Success<*>>(result)
        assertEquals(listOf("/api/v1/auth/refresh", "/api/v1/files"), requestedPaths)
        assertEquals(listOf<String?>("Bearer $freshJwt"), authHeadersForFiles)
        assertEquals(freshJwt, sessionStore.current()?.accessToken)
    }

    @Test
    fun `file repository caches default root listing and auth logout clears it`() = runTest {
        val engine = MockEngine { request ->
            when (request.url.encodedPath) {
                "/api/v1/files" -> respond(
                    content = """
                        {
                          "currentPath": "",
                          "parentPath": null,
                          "breadcrumbs": [{"name":"Racine","path":""}],
                          "entries": [
                            {
                              "name": "Photos",
                              "path": "Photos",
                              "isDirectory": true,
                              "sizeBytes": null,
                              "modifiedAt": "2026-10-14T08:15:30Z",
                              "mimeType": null,
                              "hasThumbnail": false,
                              "activeShareCount": 0
                            }
                          ]
                        }
                    """.trimIndent(),
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
                "/api/v1/auth/logout" -> respond("", HttpStatusCode.NoContent)
                else -> respond("not found", HttpStatusCode.NotFound)
            }
        }
        val cache = object : fr.passerelle.client.core.platform.LocalKeyValueStore {
            private val map = mutableMapOf<String, String>()
            override fun getString(key: String): String? = map[key]
            override fun putString(key: String, value: String) { map[key] = value }
            override fun remove(key: String) { map.remove(key) }
        }
        val sessionStore = InMemorySessionStore(StoredSession("tok", "ref", "https://s.domaine.fr"))
        val urlProvider = FixedServerUrlProvider()
        val client = createPasserelleHttpClient(engine, urlProvider, sessionStore, localCache = cache)
        val fileRepo = FileRepositoryImpl(client, urlProvider, localCache = cache)
        val authRepo = AuthRepositoryImpl(client, urlProvider, sessionStore, localCache = cache)

        assertNull(fileRepo.getCachedRootDirectory())

        val browse = fileRepo.browse(path = "", sortBy = SortOption.NAME, sortOrder = SortDirection.ASC, showHidden = false)
        assertIs<Resource.Success<*>>(browse)

        val cached = fileRepo.getCachedRootDirectory()
        assertNotNull(cached)
        assertEquals(listOf("Photos"), cached.entries.map { it.name })

        authRepo.logout()
        assertNull(fileRepo.getCachedRootDirectory())
    }

    @Test
    fun `file and root repositories map new writable fields, error codes, and root read-only patch`() = runTest {
        val capturedBodies = mutableListOf<Pair<String, String>>()
        val engine = MockEngine { request ->
            val path = request.url.encodedPath
            val bodyText = (request.body as? TextContent)?.text ?: ""
            capturedBodies += "${request.method.value} $path" to bodyText
            when {
                path == "/api/v1/files" -> respond(
                    content = """
                        {
                          "currentPath": "Photos",
                          "parentPath": "",
                          "isWritable": false,
                          "breadcrumbs": [{"name":"Racine","path":""},{"name":"Photos","path":"Photos"}],
                          "entries": [
                            {
                              "name": "beach.jpg",
                              "path": "Photos/beach.jpg",
                              "isDirectory": false,
                              "sizeBytes": 1200,
                              "modifiedAt": "2026-10-14T08:15:30Z",
                              "mimeType": "image/jpeg",
                              "hasThumbnail": true,
                              "activeShareCount": 1,
                              "isWritable": false
                            }
                          ]
                        }
                    """.trimIndent(),
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
                path == "/api/v1/roots" && request.method == HttpMethod.Post -> respond(
                    content = """
                        {
                          "id": "root-1",
                          "name": "Archive",
                          "path": "/mnt/archive",
                          "isStatic": false,
                          "isReadOnly": true,
                          "isOsReadOnly": false,
                          "createdAt": "2026-11-27T09:30:00Z"
                        }
                    """.trimIndent(),
                    status = HttpStatusCode.Created,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
                path == "/api/v1/roots/root-1" && request.method == HttpMethod.Patch -> respond(
                    content = """
                        {
                          "id": "root-1",
                          "name": "Archive",
                          "path": "/mnt/archive",
                          "isStatic": false,
                          "isReadOnly": false,
                          "isOsReadOnly": false,
                          "createdAt": "2026-11-27T09:30:00Z"
                        }
                    """.trimIndent(),
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
                path == "/api/v1/roots/os-ro" && request.method == HttpMethod.Patch -> respond(
                    content = """{"code":"READ_ONLY","message":"Montage OS en lecture seule"}""",
                    status = HttpStatusCode.Forbidden,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
                path == "/api/v1/files/rename" -> respond(
                    content = """{"code":"ALREADY_EXISTS","message":"Existe déjà"}""",
                    status = HttpStatusCode.Conflict,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
                path == "/api/v1/files/move" -> respond(
                    content = """{"code":"INVALID_OPERATION","message":"Opération invalide"}""",
                    status = HttpStatusCode.BadRequest,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
                else -> respond("not found", HttpStatusCode.NotFound)
            }
        }
        val sessionStore = InMemorySessionStore(StoredSession("tok", "ref", "https://s.domaine.fr"))
        val urlProvider = FixedServerUrlProvider()
        val client = createPasserelleHttpClient(engine, urlProvider, sessionStore)
        val fileRepo = FileRepositoryImpl(client, urlProvider)
        val rootRepo = fr.passerelle.client.core.data.repository.RootFolderRepositoryImpl(client, urlProvider)

        val listing = assertIs<Resource.Success<fr.passerelle.client.core.domain.model.DirectoryContent>>(
            fileRepo.browse("Photos")
        ).data
        assertFalse(listing.isWritable)
        assertFalse(listing.entries.first().isWritable)

        val added = assertIs<Resource.Success<fr.passerelle.client.core.domain.model.RootFolder>>(
            rootRepo.addRoot(name = "Archive", path = "/mnt/archive", isReadOnly = true)
        ).data
        assertTrue(added.isReadOnly)
        assertFalse(added.isOsReadOnly)
        assertTrue(rootRepo.observeRoots().value.first().isReadOnly)
        assertTrue(
            capturedBodies.any { (req, body) ->
                req == "POST /api/v1/roots" && body.contains(""""isReadOnly":true""")
            }
        )

        val patched = assertIs<Resource.Success<fr.passerelle.client.core.domain.model.RootFolder>>(
            rootRepo.updateRootReadOnly("root-1", isReadOnly = false)
        ).data
        assertFalse(patched.isReadOnly)
        assertFalse(rootRepo.observeRoots().value.first().isReadOnly)
        assertTrue(
            capturedBodies.any { (req, body) ->
                req == "PATCH /api/v1/roots/root-1" && body.contains(""""isReadOnly":false""")
            }
        )

        val readOnlyErr = assertIs<Resource.Error>(rootRepo.updateRootReadOnly("os-ro", isReadOnly = false)).error
        assertIs<AppError.ReadOnly>(readOnlyErr)

        val alreadyExistsErr = assertIs<Resource.Error>(fileRepo.renameFile("Photos/beach.jpg", "dup.jpg")).error
        assertIs<AppError.AlreadyExists>(alreadyExistsErr)
        assertTrue(
            capturedBodies.any { (req, body) ->
                req == "POST /api/v1/files/rename" &&
                    body.contains(""""path":"Photos/beach.jpg"""") &&
                    body.contains(""""newName":"dup.jpg"""")
            }
        )

        val invalidOpErr = assertIs<Resource.Error>(fileRepo.moveFiles(listOf("Photos"), "Photos/Sub")).error
        assertIs<AppError.InvalidOperation>(invalidOpErr)
    }

    @Test
    fun `file mutations invalidate cache and refresh ShareRepository only when shares are affected`() = runTest {
        var shareFetchCount = 0
        val engine = MockEngine { request ->
            when (request.url.encodedPath) {
                "/api/v1/files" -> respond(
                    content = """
                        {
                          "currentPath": "",
                          "parentPath": null,
                          "isWritable": true,
                          "breadcrumbs": [{"name":"Racine","path":""}],
                          "entries": []
                        }
                    """.trimIndent(),
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
                "/api/v1/files/rename" -> respond(
                    content = """
                        {
                          "entry": {
                            "name": "sunset.jpg",
                            "path": "Photos/sunset.jpg",
                            "isDirectory": false,
                            "sizeBytes": 1200,
                            "modifiedAt": "2026-10-14T08:15:30Z",
                            "mimeType": "image/jpeg",
                            "hasThumbnail": true,
                            "activeShareCount": 1,
                            "isWritable": true
                          },
                          "updatedShareCount": 1
                        }
                    """.trimIndent(),
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
                "/api/v1/files/delete-preview" -> respond(
                    content = """{"affectedShareCount": 2}""",
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
                "/api/v1/files/delete" -> respond(
                    content = """{"deletedCount": 2, "revokedShareCount": 2}""",
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
                "/api/v1/files/copy" -> respond(
                    content = """
                        {
                          "entries": [
                            {
                              "name": "sunset.jpg",
                              "path": "Archives/sunset.jpg",
                              "isDirectory": false,
                              "sizeBytes": 1200,
                              "modifiedAt": "2026-10-14T08:15:30Z",
                              "mimeType": "image/jpeg",
                              "hasThumbnail": true,
                              "activeShareCount": 0,
                              "isWritable": true
                            }
                          ]
                        }
                    """.trimIndent(),
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
                "/api/v1/files/move" -> respond(
                    content = """
                        {
                          "entries": [
                            {
                              "name": "sunset.jpg",
                              "path": "Archives/sunset.jpg",
                              "isDirectory": false,
                              "sizeBytes": 1200,
                              "modifiedAt": "2026-10-14T08:15:30Z",
                              "mimeType": "image/jpeg",
                              "hasThumbnail": true,
                              "activeShareCount": 0,
                              "isWritable": true
                            }
                          ],
                          "updatedShareCount": 0
                        }
                    """.trimIndent(),
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
                "/api/v1/shares" -> {
                    shareFetchCount++
                    respond(
                        content = """{"shares":[]}""",
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                    )
                }
                else -> respond("not found", HttpStatusCode.NotFound)
            }
        }
        val cache = object : fr.passerelle.client.core.platform.LocalKeyValueStore {
            private val map = mutableMapOf<String, String>()
            override fun getString(key: String): String? = map[key]
            override fun putString(key: String, value: String) { map[key] = value }
            override fun remove(key: String) { map.remove(key) }
        }
        val sessionStore = InMemorySessionStore(StoredSession("tok", "ref", "https://s.domaine.fr"))
        val urlProvider = FixedServerUrlProvider()
        val client = createPasserelleHttpClient(engine, urlProvider, sessionStore, localCache = cache)
        val shareRepo = ShareRepositoryImpl(client, urlProvider)
        val fileRepo = FileRepositoryImpl(
            httpClient = client,
            serverUrlProvider = urlProvider,
            localCache = cache,
            sessionStore = sessionStore,
            shareRepository = shareRepo,
        )

        assertIs<Resource.Success<*>>(fileRepo.browse())
        assertNotNull(fileRepo.getCachedDirectory(""))

        val renameRes = assertIs<Resource.Success<fr.passerelle.client.core.domain.model.FileRenameResult>>(
            fileRepo.renameFile("Photos/beach.jpg", "sunset.jpg")
        ).data
        assertEquals(1L, renameRes.updatedShareCount)
        assertEquals(1, shareFetchCount)
        assertNull(fileRepo.getCachedDirectory(""))

        val previewRes = assertIs<Resource.Success<fr.passerelle.client.core.domain.model.FileDeletePreview>>(
            fileRepo.previewDelete(listOf("Photos/sunset.jpg"))
        ).data
        assertEquals(2L, previewRes.affectedShareCount)
        assertEquals(1, shareFetchCount)

        val deleteRes = assertIs<Resource.Success<fr.passerelle.client.core.domain.model.FileDeleteResult>>(
            fileRepo.deleteFiles(listOf("Photos/sunset.jpg", "Photos/old"))
        ).data
        assertEquals(2L, deleteRes.deletedCount)
        assertEquals(2L, deleteRes.revokedShareCount)
        assertEquals(2, shareFetchCount)

        val copyRes = assertIs<Resource.Success<List<fr.passerelle.client.core.domain.model.FileItem>>>(
            fileRepo.copyFiles(listOf("Photos/sunset.jpg"), "Archives")
        ).data
        assertEquals(1, copyRes.size)
        assertEquals(2, shareFetchCount)

        val moveRes = assertIs<Resource.Success<fr.passerelle.client.core.domain.model.FileMoveResult>>(
            fileRepo.moveFiles(listOf("Photos/sunset.jpg"), "Archives")
        ).data
        assertEquals(0L, moveRes.updatedShareCount)
        assertEquals(2, shareFetchCount)
    }

    @Test
    fun `file repository handles mkdir, upload, content get and put, and maps CONFLICT`() = runTest {
        val sampleEntryJson = """
            {
              "name": "todo.md",
              "path": "Notes/todo.md",
              "isDirectory": false,
              "sizeBytes": 12,
              "modifiedAt": "2026-11-27T09:30:00Z",
              "mimeType": "text/markdown",
              "hasThumbnail": false,
              "activeShareCount": 0,
              "isWritable": true
            }
        """.trimIndent()
        val seenRequests = mutableListOf<String>()
        var failPutWithConflict = true
        val engine = MockEngine { request ->
            seenRequests += "${request.method.value} ${request.url.encodedPath}"
            when {
                request.method == HttpMethod.Post && request.url.encodedPath == "/api/v1/files/mkdir" ->
                    respond(
                        content = """{"entry":{"name":"2026","path":"Notes/2026","isDirectory":true,"sizeBytes":null,"modifiedAt":"2026-11-27T09:30:00Z","mimeType":null,"hasThumbnail":false,"activeShareCount":0,"isWritable":true}}""",
                        status = HttpStatusCode.Created,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                    )
                request.method == HttpMethod.Post && request.url.encodedPath == "/api/v1/files/upload" ->
                    respond(
                        content = """{"entries":[$sampleEntryJson]}""",
                        status = HttpStatusCode.Created,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                    )
                request.method == HttpMethod.Get && request.url.encodedPath == "/api/v1/files/content" ->
                    respond(
                        content = """{"path":"Notes/todo.md","name":"todo.md","content":"# Hello","sizeBytes":7,"modifiedAt":"2026-11-27T09:30:00Z","isWritable":true}""",
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                    )
                request.method == HttpMethod.Put && request.url.encodedPath == "/api/v1/files/content" ->
                    if (failPutWithConflict) {
                        respond(
                            content = """{"code":"CONFLICT","message":"Modified"}""",
                            status = HttpStatusCode.Conflict,
                            headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                        )
                    } else {
                        respond(
                            content = """{"entry":$sampleEntryJson}""",
                            status = HttpStatusCode.OK,
                            headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                        )
                    }
                else -> respond("not found", HttpStatusCode.NotFound)
            }
        }
        val sessionStore = InMemorySessionStore(StoredSession("tok", "ref", "https://s.domaine.fr"))
        val urlProvider = FixedServerUrlProvider()
        val client = createPasserelleHttpClient(engine, urlProvider, sessionStore)
        val fileRepo = FileRepositoryImpl(client, urlProvider, sessionStore = sessionStore)

        val dir = assertIs<Resource.Success<fr.passerelle.client.core.domain.model.FileItem>>(
            fileRepo.createDirectory("Notes", "2026")
        ).data
        assertEquals("Notes/2026", dir.path)

        val uploaded = assertIs<Resource.Success<List<fr.passerelle.client.core.domain.model.FileItem>>>(
            fileRepo.uploadFiles(
                destinationDir = "Notes",
                files = listOf(
                    fr.passerelle.client.core.domain.model.UploadFilePayload(
                        name = "todo.md",
                        mimeType = "text/markdown",
                        bytes = "# Hello".encodeToByteArray(),
                    )
                ),
            )
        ).data
        assertEquals(1, uploaded.size)

        val text = assertIs<Resource.Success<fr.passerelle.client.core.domain.model.FileTextContent>>(
            fileRepo.readTextFile("Notes/todo.md")
        ).data
        assertEquals("# Hello", text.content)

        val conflict = assertIs<Resource.Error>(
            fileRepo.writeTextFile("Notes/todo.md", "# Stale", text.modifiedAt)
        )
        assertIs<AppError.Conflict>(conflict.error)

        failPutWithConflict = false
        val saved = assertIs<Resource.Success<fr.passerelle.client.core.domain.model.FileItem>>(
            fileRepo.writeTextFile("Notes/todo.md", "# Updated", text.modifiedAt)
        ).data
        assertEquals("Notes/todo.md", saved.path)
        assertTrue(seenRequests.contains("PUT /api/v1/files/content"))
    }

    @Test
    fun `share repository creates collection share and maps allowFolderBrowse`() = runTest {
        val mockEngine = MockEngine { request ->
            if (request.url.encodedPath == "/api/v1/shares/collection" && request.method == HttpMethod.Post) {
                respond(
                    content = """
                        {
                          "id": "col-1",
                          "slug": "my-col",
                          "publicUrl": "https://s.domaine.fr/my-col",
                          "directDownloadUrl": "https://s.domaine.fr/d/my-col",
                          "targetName": "Selection",
                          "relativePath": "",
                          "isDirectory": true,
                          "kind": "collection",
                          "allowFolderBrowse": true,
                          "collectionItemCount": 2,
                          "hasPassword": false,
                          "downloadCount": 0,
                          "isRevoked": false,
                          "isActive": true,
                          "createdAt": "2026-11-27T09:30:00Z"
                        }
                    """.trimIndent(),
                    status = HttpStatusCode.Created,
                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                )
            } else {
                respond(content = "{}", status = HttpStatusCode.NotFound)
            }
        }
        val urlProvider = FixedServerUrlProvider("https://s.domaine.fr")
        val client = createPasserelleHttpClient(
            engine = mockEngine,
            serverUrlProvider = urlProvider,
            sessionStore = InMemorySessionStore(),
        )
        val shareRepo = ShareRepositoryImpl(client, urlProvider)
        val result = assertIs<Resource.Success<fr.passerelle.client.core.domain.model.ShareLink>>(
            shareRepo.createCollectionShare(
                fr.passerelle.client.core.domain.model.CreateCollectionShareParams(
                    paths = listOf("a.jpg", "b.pdf"),
                    title = "Selection",
                )
            )
        ).data
        assertEquals(fr.passerelle.client.core.domain.model.ShareKind.COLLECTION, result.kind)
        assertEquals(2, result.collectionItemCount)
        assertTrue(result.allowFolderBrowse)
    }

    @Test
    fun `file request repository updates StateFlow SSOT on create list update delete`() = runTest {
        val sampleJson = """
            {
              "id": "fr-1",
              "slug": "drop-1",
              "publicUrl": "https://s.domaine.fr/r/drop-1",
              "title": "Invoices",
              "destinationPath": "rw/Invoices",
              "hasPassword": false,
              "uploadedFilesCount": 0,
              "uploadedTotalBytes": 0,
              "allowedExtensions": ["pdf"],
              "isRevoked": false,
              "isActive": true,
              "createdAt": "2026-12-19T10:00:00Z"
            }
        """.trimIndent()
        val revokedJson = sampleJson.replace("\"isRevoked\": false", "\"isRevoked\": true").replace("\"isActive\": true", "\"isActive\": false")
        val mockEngine = MockEngine { request ->
            when {
                request.url.encodedPath == "/api/v1/requests" && request.method == HttpMethod.Post -> respond(
                    content = sampleJson,
                    status = HttpStatusCode.Created,
                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                )
                request.url.encodedPath == "/api/v1/requests" && request.method == HttpMethod.Get -> respond(
                    content = "[$sampleJson]",
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                )
                request.url.encodedPath == "/api/v1/requests/fr-1" && request.method == HttpMethod.Patch -> respond(
                    content = revokedJson,
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                )
                request.url.encodedPath == "/api/v1/requests/fr-1" && request.method == HttpMethod.Delete -> respond(
                    content = "",
                    status = HttpStatusCode.NoContent,
                )
                else -> respond("{}", HttpStatusCode.NotFound)
            }
        }
        val urlProvider = FixedServerUrlProvider("https://s.domaine.fr")
        val client = createPasserelleHttpClient(
            engine = mockEngine,
            serverUrlProvider = urlProvider,
            sessionStore = InMemorySessionStore(),
        )
        val repo = fr.passerelle.client.core.data.repository.FileRequestRepositoryImpl(client, urlProvider)

        assertIs<Resource.Success<*>>(
            repo.createFileRequest(
                fr.passerelle.client.core.domain.model.CreateFileRequestParams(
                    destinationPath = "rw/Invoices",
                    title = "Invoices",
                    allowedExtensions = listOf("pdf"),
                )
            )
        )
        assertEquals(1, repo.observeFileRequests().value.size)

        assertIs<Resource.Success<*>>(
            repo.updateFileRequest(
                fr.passerelle.client.core.domain.model.UpdateFileRequestParams(id = "fr-1", isRevoked = true)
            )
        )
        assertTrue(repo.observeFileRequests().value.first().isRevoked)

        assertIs<Resource.Success<Unit>>(repo.deleteFileRequest("fr-1"))
        assertTrue(repo.observeFileRequests().value.isEmpty())
    }

    @Test
    fun `admin ops repository maps audit log query params and metadata`() = runTest {
        var capturedRequest: HttpRequestData? = null
        val mockEngine = MockEngine { request ->
            capturedRequest = request
            respond(
                content = """
                    {
                      "events": [
                        {
                          "id": "01936d8a-7c10-7000-8000-000000000101",
                          "createdAt": "2026-12-19T12:00:00Z",
                          "eventType": "share.created",
                          "actorUserId": "01936d8a-7c10-7000-8000-000000000001",
                          "actorUsername": "admin",
                          "targetType": "share",
                          "targetId": "01936d8a-7c10-7000-8000-000000000042",
                          "summary": "Created share 'my-slug' for Photos/beach.jpg",
                          "ipRedacted": "203.0.113.0",
                          "metadata": { "slug": "my-slug", "count": 2 }
                        }
                      ],
                      "nextCursor": "2026-12-19T12:00:00Z|01936d8a-7c10-7000-8000-000000000101"
                    }
                """.trimIndent(),
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/json"),
            )
        }
        val urlProvider = FixedServerUrlProvider("https://s.domaine.fr")
        val client = createPasserelleHttpClient(
            engine = mockEngine,
            serverUrlProvider = urlProvider,
            sessionStore = InMemorySessionStore(),
        )
        val repo = fr.passerelle.client.core.data.repository.AdminOpsRepositoryImpl(client, urlProvider)

        val res = repo.getAuditEvents(eventType = "share.created", actor = "admin", limit = 25, cursor = "cur-1")

        val page = assertIs<Resource.Success<fr.passerelle.client.core.domain.model.AuditPage>>(res).data
        assertEquals("/api/v1/admin/audit", capturedRequest?.url?.encodedPath)
        assertEquals("share.created", capturedRequest?.url?.parameters?.get("eventType"))
        assertEquals("admin", capturedRequest?.url?.parameters?.get("actor"))
        assertEquals("25", capturedRequest?.url?.parameters?.get("limit"))
        assertEquals("cur-1", capturedRequest?.url?.parameters?.get("cursor"))
        assertEquals(1, page.events.size)
        assertEquals("share.created", page.events[0].eventType)
        assertEquals("my-slug", page.events[0].metadata["slug"])
        assertEquals("2", page.events[0].metadata["count"])
        assertEquals("2026-12-19T12:00:00Z|01936d8a-7c10-7000-8000-000000000101", page.nextCursor)
    }

    @Test
    fun `admin ops repository manages webhook SSOT lifecycle and tests webhook`() = runTest {
        val sampleJson = """
            {
              "id": "wh-1",
              "name": "Homelab ntfy",
              "preset": "ntfy",
              "url": "https://ntfy.example.com/passerelle",
              "hasSecret": true,
              "events": ["share.downloaded", "request.uploaded"],
              "isEnabled": true,
              "lastStatus": 200,
              "lastError": null,
              "lastTriggeredAt": "2026-12-19T12:05:00Z",
              "createdAt": "2026-12-19T10:00:00Z"
            }
        """.trimIndent()
        val disabledJson = sampleJson.replace("\"isEnabled\": true", "\"isEnabled\": false")
        var lastCreateBody: String? = null
        var lastPatchBody: String? = null
        val mockEngine = MockEngine { request ->
            when {
                request.url.encodedPath == "/api/v1/admin/webhooks" && request.method == HttpMethod.Post -> {
                    lastCreateBody = (request.body as TextContent).text
                    respond(sampleJson, HttpStatusCode.Created, headersOf(HttpHeaders.ContentType, "application/json"))
                }
                request.url.encodedPath == "/api/v1/admin/webhooks" && request.method == HttpMethod.Get -> {
                    respond("[$sampleJson]", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
                }
                request.url.encodedPath == "/api/v1/admin/webhooks/wh-1" && request.method == HttpMethod.Patch -> {
                    lastPatchBody = (request.body as TextContent).text
                    respond(disabledJson, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
                }
                request.url.encodedPath == "/api/v1/admin/webhooks/wh-1/test" && request.method == HttpMethod.Post -> {
                    respond(
                        """{"ok":true,"statusCode":204,"error":null}""",
                        HttpStatusCode.OK,
                        headersOf(HttpHeaders.ContentType, "application/json"),
                    )
                }
                request.url.encodedPath == "/api/v1/admin/webhooks/wh-1" && request.method == HttpMethod.Delete -> {
                    respond("", HttpStatusCode.NoContent)
                }
                else -> respond("{}", HttpStatusCode.NotFound)
            }
        }
        val urlProvider = FixedServerUrlProvider("https://s.domaine.fr")
        val client = createPasserelleHttpClient(mockEngine, urlProvider, InMemorySessionStore())
        val repo = fr.passerelle.client.core.data.repository.AdminOpsRepositoryImpl(client, urlProvider)

        assertIs<Resource.Success<*>>(
            repo.createWebhook(
                fr.passerelle.client.core.domain.model.CreateWebhookParams(
                    name = "Homelab ntfy",
                    preset = fr.passerelle.client.core.domain.model.WebhookPreset.NTFY,
                    url = "https://ntfy.example.com/passerelle",
                    secret = "s3cr3t",
                    events = listOf("share.downloaded", "request.uploaded"),
                )
            )
        )
        assertTrue(lastCreateBody!!.contains(""""preset":"ntfy""""))
        assertEquals(1, repo.observeWebhooks().value.size)

        assertIs<Resource.Success<*>>(
            repo.updateWebhook(
                fr.passerelle.client.core.domain.model.UpdateWebhookParams(
                    id = "wh-1",
                    isEnabled = false,
                    clearSecret = true,
                )
            )
        )
        assertTrue(lastPatchBody!!.contains(""""clearSecret":true"""))
        assertFalse(repo.observeWebhooks().value.single().isEnabled)

        val testResult = assertIs<Resource.Success<fr.passerelle.client.core.domain.model.WebhookTestResult>>(
            repo.testWebhook("wh-1")
        ).data
        assertTrue(testResult.ok)
        assertEquals(204, testResult.statusCode)

        assertIs<Resource.Success<Unit>>(repo.deleteWebhook("wh-1"))
        assertTrue(repo.observeWebhooks().value.isEmpty())
    }

    @Test
    fun `admin ops repository reads storage stats and runs cleanup`() = runTest {
        var cleanupBody: String? = null
        val mockEngine = MockEngine { request ->
            when {
                request.url.encodedPath == "/api/v1/admin/storage" && request.method == HttpMethod.Get -> respond(
                    content = """
                        {
                          "dbBytes": 524288,
                          "uploadsBytes": 10485760,
                          "thumbnailsBytes": 2097152,
                          "expiredOrRevokedSharesCount": 4,
                          "orphanUploadsCount": 2,
                          "orphanUploadsBytes": 1048576
                        }
                    """.trimIndent(),
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                )
                request.url.encodedPath == "/api/v1/admin/storage/cleanup" && request.method == HttpMethod.Post -> {
                    cleanupBody = (request.body as TextContent).text
                    respond(
                        content = """{"freedBytes":1048576,"removedItems":3}""",
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, "application/json"),
                    )
                }
                else -> respond("{}", HttpStatusCode.NotFound)
            }
        }
        val urlProvider = FixedServerUrlProvider("https://s.domaine.fr")
        val client = createPasserelleHttpClient(mockEngine, urlProvider, InMemorySessionStore())
        val repo = fr.passerelle.client.core.data.repository.AdminOpsRepositoryImpl(client, urlProvider)

        val stats = assertIs<Resource.Success<fr.passerelle.client.core.domain.model.StorageStats>>(
            repo.getStorageStats()
        ).data
        assertEquals(524_288L, stats.dbBytes)
        assertEquals(2L, stats.orphanUploadsCount)

        val cleanup = assertIs<Resource.Success<fr.passerelle.client.core.domain.model.StorageCleanupResult>>(
            repo.runStorageCleanup(
                fr.passerelle.client.core.domain.model.StorageCleanupRequest(
                    purgeExpiredShares = true,
                    purgeOrphanUploads = true,
                    clearThumbnailCache = false,
                )
            )
        ).data
        assertTrue(cleanupBody!!.contains(""""purgeExpiredShares":true"""))
        assertTrue(cleanupBody!!.contains(""""clearThumbnailCache":false"""))
        assertEquals(1_048_576L, cleanup.freedBytes)
        assertEquals(3L, cleanup.removedItems)
    }

    @Test
    fun `api token repository lists creates and revokes tokens with reactive SSOT`() = runTest {
        val tokenJson = """
            {
              "id": "01936d8a-7c10-7000-8000-000000000301",
              "name": "Laptop CLI",
              "tokenPrefix": "pat_a1b2c3d4",
              "scopes": ["files:read", "shares:write", "requests:write"],
              "expiresAt": "2027-01-19T12:00:00Z",
              "lastUsedAt": "2026-12-19T12:05:00Z",
              "createdAt": "2026-12-19T12:00:00Z"
            }
        """.trimIndent()
        var lastCreateBody: String? = null
        val mockEngine = MockEngine { request ->
            when {
                request.url.encodedPath == "/api/v1/auth/tokens" && request.method == HttpMethod.Get -> respond(
                    content = "[$tokenJson]",
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                )
                request.url.encodedPath == "/api/v1/auth/tokens" && request.method == HttpMethod.Post -> {
                    lastCreateBody = (request.body as TextContent).text
                    respond(
                        content = """{"token":$tokenJson,"secret":"pat_a1b2c3d4_fullsecret"}""",
                        status = HttpStatusCode.Created,
                        headers = headersOf(HttpHeaders.ContentType, "application/json"),
                    )
                }
                request.url.encodedPath == "/api/v1/auth/tokens/01936d8a-7c10-7000-8000-000000000301" &&
                    request.method == HttpMethod.Delete -> respond("", HttpStatusCode.NoContent)
                else -> respond("{}", HttpStatusCode.NotFound)
            }
        }
        val urlProvider = FixedServerUrlProvider("https://s.domaine.fr")
        val client = createPasserelleHttpClient(mockEngine, urlProvider, InMemorySessionStore())
        val repo = fr.passerelle.client.core.data.repository.ApiTokenRepositoryImpl(client, urlProvider)

        assertTrue(repo.observeTokens().value.isEmpty())

        val created = assertIs<Resource.Success<fr.passerelle.client.core.domain.model.CreatedApiToken>>(
            repo.createToken(
                name = "Laptop CLI",
                scopes = listOf(
                    fr.passerelle.client.core.domain.model.ApiTokenScope.FILES_READ,
                    fr.passerelle.client.core.domain.model.ApiTokenScope.SHARES_WRITE,
                    fr.passerelle.client.core.domain.model.ApiTokenScope.REQUESTS_WRITE,
                ),
                expiresInSeconds = 2_592_000L,
            )
        ).data

        assertEquals("pat_a1b2c3d4_fullsecret", created.secret)
        assertEquals("pat_a1b2c3d4", created.token.tokenPrefix)
        assertEquals(
            listOf(
                fr.passerelle.client.core.domain.model.ApiTokenScope.FILES_READ,
                fr.passerelle.client.core.domain.model.ApiTokenScope.SHARES_WRITE,
                fr.passerelle.client.core.domain.model.ApiTokenScope.REQUESTS_WRITE,
            ),
            created.token.scopes,
        )
        assertTrue(lastCreateBody!!.contains(""""name":"Laptop CLI""""))
        assertTrue(lastCreateBody!!.contains(""""files:read""""))
        assertTrue(lastCreateBody!!.contains(""""expiresInSeconds":2592000"""))
        assertEquals(1, repo.observeTokens().value.size)

        val listed = assertIs<Resource.Success<List<fr.passerelle.client.core.domain.model.ApiTokenInfo>>>(
            repo.getTokens()
        ).data
        assertEquals(1, listed.size)
        assertEquals("01936d8a-7c10-7000-8000-000000000301", repo.observeTokens().value.single().id)

        assertIs<Resource.Success<Unit>>(repo.deleteToken("01936d8a-7c10-7000-8000-000000000301"))
        assertTrue(repo.observeTokens().value.isEmpty())
    }
}
