package fr.passerelle.client.core.data.demo

import fr.passerelle.client.core.domain.error.AppError
import fr.passerelle.client.core.domain.error.Resource
import fr.passerelle.client.core.domain.model.ApiTokenScope
import fr.passerelle.client.core.domain.model.CreateFileRequestParams
import fr.passerelle.client.core.domain.model.CreateShareParams
import fr.passerelle.client.core.domain.model.CreateWebhookParams
import fr.passerelle.client.core.domain.model.FileCategory
import fr.passerelle.client.core.domain.model.SortDirection
import fr.passerelle.client.core.domain.model.SortOption
import fr.passerelle.client.core.domain.model.StorageCleanupRequest
import fr.passerelle.client.core.domain.model.UpdateShareParams
import fr.passerelle.client.core.domain.model.UploadFilePayload
import fr.passerelle.client.core.domain.model.UploadProgress
import fr.passerelle.client.core.domain.model.WebhookPreset
import fr.passerelle.client.core.platform.LocalKeyValueStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

private class InMemoryKeyValueStore : LocalKeyValueStore {
    private val map = mutableMapOf<String, String>()
    override fun getString(key: String): String? = map[key]
    override fun putString(key: String, value: String) {
        map[key] = value
    }

    override fun remove(key: String) {
        map.remove(key)
    }
}

class DemoRepositoriesTest {

    private fun createStore(
        keyValueStore: LocalKeyValueStore = InMemoryKeyValueStore(),
        uploadStepDelayMs: Long = 0L,
    ): DemoDataStore = DemoDataStore(
        keyValueStore = keyValueStore,
        uploadStepDelayMs = uploadStepDelayMs,
    )

    @Test
    fun `demo auth starts pre-authenticated as admin and supports logout and re-login`() = runTest {
        val store = createStore()
        val authRepo = DemoAuthRepository(store)

        assertTrue(authRepo.observeIsAuthenticated().value)
        val user = assertIs<Resource.Success<*>>(authRepo.refreshCurrentUser())
        assertNotNull(user.data)
        assertEquals("demo", authRepo.observeCurrentUser().value?.username)

        assertIs<Resource.Success<Unit>>(authRepo.logout())
        assertFalse(authRepo.observeIsAuthenticated().value)

        val loginResult = assertIs<Resource.Success<*>>(
            authRepo.login("https://demo.passerelle.local", "visitor", "demo", "PWA Web"),
        )
        assertNotNull(loginResult.data)
        assertTrue(authRepo.observeIsAuthenticated().value)
    }

    @Test
    fun `demo file repository seeds writable and read-only roots with browsable folders and previews`() = runTest {
        val store = createStore()
        val fileRepo = DemoFileRepository(store)

        val root = assertIs<Resource.Success<*>>(fileRepo.browse("")).data
            as fr.passerelle.client.core.domain.model.DirectoryContent
        assertEquals(2, root.entries.size)
        val docsRoot = root.entries.first { it.name == "documents" }
        val mediaRoot = root.entries.first { it.name == "media" }
        assertTrue(docsRoot.isWritable)
        assertFalse(mediaRoot.isWritable)

        val docsDir = assertIs<Resource.Success<*>>(fileRepo.browse("documents")).data
            as fr.passerelle.client.core.domain.model.DirectoryContent
        assertTrue(docsDir.entries.any { it.name == "README.md" })
        assertFalse(docsDir.entries.any { it.name.startsWith(".") })

        val docsWithHidden = assertIs<Resource.Success<*>>(
            fileRepo.browse("documents", showHidden = true),
        ).data as fr.passerelle.client.core.domain.model.DirectoryContent
        assertTrue(docsWithHidden.entries.any { it.name.startsWith(".") })

        val readme = assertIs<Resource.Success<*>>(fileRepo.readTextFile("documents/README.md")).data
            as fr.passerelle.client.core.domain.model.FileTextContent
        assertTrue(readme.content.contains("Passerelle"))

        val photoBytes = assertIs<Resource.Success<ByteArray>>(
            fileRepo.getFileBytes("media/Photos/alpes-panorama.png"),
        ).data
        // PNG magic bytes: 89 50 4E 47
        assertTrue(photoBytes.size > 32)
        assertEquals(0x89.toByte(), photoBytes[0])
        assertEquals(0x50.toByte(), photoBytes[1])
        assertEquals(0x4E.toByte(), photoBytes[2])
        assertEquals(0x47.toByte(), photoBytes[3])
    }

    @Test
    fun `demo upload reports incremental progress, enforces overwrite flag, and persists uploaded text`() = runTest {
        val store = createStore(uploadStepDelayMs = 0L)
        val fileRepo = DemoFileRepository(store)
        val progressEvents = mutableListOf<UploadProgress>()
        val payload = UploadFilePayload(
            name = "uploaded-note.md",
            mimeType = "text/markdown",
            bytes = "# Uploaded in demo\nHello world!".encodeToByteArray(),
        )

        val firstUpload = assertIs<Resource.Success<*>>(
            fileRepo.uploadFiles(
                destinationDir = "documents",
                files = listOf(payload),
                overwrite = false,
                onProgress = { progressEvents.add(it) },
            ),
        )
        assertNotNull(firstUpload.data)
        assertTrue(progressEvents.size >= 2)
        assertEquals(1f, progressEvents.last().fraction)

        val text = assertIs<Resource.Success<*>>(
            fileRepo.readTextFile("documents/uploaded-note.md"),
        ).data as fr.passerelle.client.core.domain.model.FileTextContent
        assertTrue(text.content.contains("Uploaded in demo"))

        // Duplicate without overwrite returns AlreadyExists
        val duplicate = fileRepo.uploadFiles(
            destinationDir = "documents",
            files = listOf(payload),
            overwrite = false,
        )
        assertIs<Resource.Error>(duplicate)
        assertIs<AppError.AlreadyExists>(duplicate.error)

        // Read-only root rejects upload
        val readOnlyAttempt = fileRepo.uploadFiles(
            destinationDir = "media/Photos",
            files = listOf(payload),
            overwrite = false,
        )
        assertIs<Resource.Error>(readOnlyAttempt)
        assertIs<AppError.Forbidden>(readOnlyAttempt.error)
    }

    @Test
    fun `demo share repository supports creating, updating, deleting shares, and valid QR SVGs`() = runTest {
        val store = createStore()
        val shareRepo = DemoShareRepository(store)
        val fileRepo = DemoFileRepository(store)

        val initialShares = shareRepo.observeShares().first()
        assertTrue(initialShares.size >= 4)

        val created = assertIs<Resource.Success<*>>(
            shareRepo.createShare(
                CreateShareParams(
                    relativePath = "documents/README.md",
                    customSlug = "demo-readme",
                    password = "secret",
                    expiresInSeconds = 3600L,
                    maxDownloads = 10,
                ),
            ),
        ).data as fr.passerelle.client.core.domain.model.ShareLink
        assertEquals("demo-readme", created.slug)
        assertTrue(created.hasPassword)
        assertTrue(shareRepo.observeShares().first().any { it.id == created.id })

        val qrSvg = assertIs<Resource.Success<String>>(shareRepo.getShareQrSvg(created.id)).data
        assertTrue(qrSvg.contains("<svg"))
        assertTrue(qrSvg.contains("viewBox"))

        val revoked = assertIs<Resource.Success<*>>(
            shareRepo.updateShare(UpdateShareParams(id = created.id, isRevoked = true)),
        ).data as fr.passerelle.client.core.domain.model.ShareLink
        assertTrue(revoked.isRevoked)
        assertFalse(revoked.isActive)

        // Deleting a shared file revokes its active share and removes the file
        val shareForDelete = assertIs<Resource.Success<*>>(
            shareRepo.createShare(CreateShareParams(relativePath = "documents/Notes-Reunion.txt")),
        ).data as fr.passerelle.client.core.domain.model.ShareLink
        val preview = assertIs<Resource.Success<*>>(
            fileRepo.previewDelete(listOf("documents/Notes-Reunion.txt")),
        ).data as fr.passerelle.client.core.domain.model.FileDeletePreview
        assertTrue(preview.affectedShareCount >= 1L)

        val deleteResult = assertIs<Resource.Success<*>>(
            fileRepo.deleteFiles(listOf("documents/Notes-Reunion.txt")),
        ).data as fr.passerelle.client.core.domain.model.FileDeleteResult
        assertEquals(1L, deleteResult.deletedCount)
        assertTrue(deleteResult.revokedShareCount >= 1L)
        assertTrue(
            shareRepo.observeShares().first().first { it.id == shareForDelete.id }.isRevoked,
        )

        assertIs<Resource.Success<Unit>>(shareRepo.deleteShare(created.id))
        assertFalse(shareRepo.observeShares().first().any { it.id == created.id })
    }

    @Test
    fun `demo store persists mutations across reload and resetDemo restores clean seed state`() = runTest {
        val kv = InMemoryKeyValueStore()
        val store1 = createStore(keyValueStore = kv)
        val fileRepo1 = DemoFileRepository(store1)
        val shareRepo1 = DemoShareRepository(store1)

        val initialShareCount = shareRepo1.observeShares().first().size
        assertIs<Resource.Success<*>>(fileRepo1.createDirectory("documents", "NouveauDossier"))
        assertIs<Resource.Success<*>>(
            shareRepo1.createShare(CreateShareParams(relativePath = "documents/NouveauDossier")),
        )

        // Reloading from the same LocalKeyValueStore retains mutations
        val store2 = createStore(keyValueStore = kv)
        val fileRepo2 = DemoFileRepository(store2)
        val shareRepo2 = DemoShareRepository(store2)
        val docsReloaded = assertIs<Resource.Success<*>>(fileRepo2.browse("documents")).data
            as fr.passerelle.client.core.domain.model.DirectoryContent
        assertTrue(docsReloaded.entries.any { it.name == "NouveauDossier" })
        assertEquals(initialShareCount + 1, shareRepo2.observeShares().first().size)

        // Resetting restores initial seed data and bumps resetVersion
        val versionBefore = store2.resetVersion.value
        store2.resetDemo()
        assertEquals(versionBefore + 1, store2.resetVersion.value)

        val docsAfterReset = assertIs<Resource.Success<*>>(fileRepo2.browse("documents")).data
            as fr.passerelle.client.core.domain.model.DirectoryContent
        assertFalse(docsAfterReset.entries.any { it.name == "NouveauDossier" })
        assertEquals(initialShareCount, shareRepo2.observeShares().first().size)
    }

    @Test
    fun `demo search, file requests, admin ops, and api tokens work end-to-end`() = runTest {
        val store = createStore()
        val fileRepo = DemoFileRepository(store)
        val requestRepo = DemoFileRequestRepository(store)
        val opsRepo = DemoAdminOpsRepository(store)
        val tokenRepo = DemoApiTokenRepository(store)

        val search = assertIs<Resource.Success<*>>(
            fileRepo.search(
                query = "alpes",
                category = FileCategory.IMAGE,
                sortBy = SortOption.NAME,
                sortOrder = SortDirection.ASC,
            ),
        ).data as fr.passerelle.client.core.domain.model.SearchResult
        assertEquals(1, search.totalCount)
        assertEquals("alpes-panorama.png", search.entries.first().name)

        val createdReq = assertIs<Resource.Success<*>>(
            requestRepo.createFileRequest(
                CreateFileRequestParams(
                    destinationPath = "documents/Rapports",
                    title = "Factures Q1",
                ),
            ),
        ).data as fr.passerelle.client.core.domain.model.FileRequest
        assertTrue(requestRepo.observeFileRequests().value.any { it.id == createdReq.id })

        val createdWebhook = assertIs<Resource.Success<*>>(
            opsRepo.createWebhook(
                CreateWebhookParams(
                    name = "Demo Hook",
                    preset = WebhookPreset.NTFY,
                    url = "https://ntfy.sh/passerelle-demo",
                    events = listOf("share.created"),
                ),
            ),
        ).data as fr.passerelle.client.core.domain.model.Webhook
        val testRes = assertIs<Resource.Success<*>>(opsRepo.testWebhook(createdWebhook.id)).data
            as fr.passerelle.client.core.domain.model.WebhookTestResult
        assertTrue(testRes.ok)

        val cleanup = assertIs<Resource.Success<*>>(
            opsRepo.runStorageCleanup(StorageCleanupRequest(purgeExpiredShares = true, clearThumbnailCache = true)),
        ).data as fr.passerelle.client.core.domain.model.StorageCleanupResult
        assertTrue(cleanup.freedBytes > 0L)

        val token = assertIs<Resource.Success<*>>(
            tokenRepo.createToken("Demo CLI", listOf(ApiTokenScope.FILES_READ), 86400L),
        ).data as fr.passerelle.client.core.domain.model.CreatedApiToken
        assertTrue(token.secret.startsWith("psr_demo_"))
    }
}
