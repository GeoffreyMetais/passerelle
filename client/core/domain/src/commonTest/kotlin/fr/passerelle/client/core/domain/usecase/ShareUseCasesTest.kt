package fr.passerelle.client.core.domain.usecase

import fr.passerelle.client.core.domain.error.AppError
import fr.passerelle.client.core.domain.error.Resource
import fr.passerelle.client.core.domain.fake.FakeShareRepository
import fr.passerelle.client.core.domain.model.CreateShareParams
import fr.passerelle.client.core.domain.model.UpdateShareParams
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ShareUseCasesTest {

    private val shareRepository = FakeShareRepository()
    private val createShareUseCase = CreateShareUseCase(shareRepository)
    private val getSharesUseCase = GetSharesUseCase(shareRepository)
    private val updateShareUseCase = UpdateShareUseCase(shareRepository)
    private val deleteShareUseCase = DeleteShareUseCase(shareRepository)

    @Test
    fun `create share rejects invalid custom slug format`() = runTest {
        val tooShort = createShareUseCase(CreateShareParams("file.jpg", customSlug = "ab"))
        val invalidChars = createShareUseCase(CreateShareParams("file.jpg", customSlug = "my slug!"))

        assertEquals(AppError.InvalidSlugFormat, assertIs<Resource.Error>(tooShort).error)
        assertEquals(AppError.InvalidSlugFormat, assertIs<Resource.Error>(invalidChars).error)
        assertNull(shareRepository.lastCreateParams)
    }

    @Test
    fun `create share rejects reserved slugs case-insensitively`() = runTest {
        for (reserved in listOf("api", "API", "d", "r", "R", "health", "assets", "robots.txt", "favicon.ico")) {
            val result = createShareUseCase(CreateShareParams("file.jpg", customSlug = reserved))
            assertEquals(AppError.ReservedSlug, assertIs<Resource.Error>(result).error)
        }
        assertNull(shareRepository.lastCreateParams)
    }

    @Test
    fun `create share rejects non positive expiresInSeconds or maxDownloads`() = runTest {
        val badExpiry = createShareUseCase(CreateShareParams("file.jpg", expiresInSeconds = 0L))
        val badQuota = createShareUseCase(CreateShareParams("file.jpg", maxDownloads = 0))

        assertIs<AppError.ValidationError>(assertIs<Resource.Error>(badExpiry).error)
        assertIs<AppError.ValidationError>(assertIs<Resource.Error>(badQuota).error)
        assertNull(shareRepository.lastCreateParams)
    }

    @Test
    fun `create share normalizes blank optional fields to null and succeeds`() = runTest {
        val result = createShareUseCase(
            CreateShareParams(
                relativePath = "/Photos/Vacances/",
                customSlug = "   ",
                password = "",
                expiresInSeconds = 3600L,
                maxDownloads = 5,
            )
        )

        val success = assertIs<Resource.Success<*>>(result)
        assertEquals("Photos/Vacances", shareRepository.lastCreateParams?.relativePath)
        assertNull(shareRepository.lastCreateParams?.customSlug)
        assertNull(shareRepository.lastCreateParams?.password)
        assertEquals(1, (getSharesUseCase() as Resource.Success).data.size)
        assertTrue(success.data != null)
    }

    @Test
    fun `update and delete share work through repository`() = runTest {
        val created = (createShareUseCase(CreateShareParams("a.txt", customSlug = "mon-lien")) as Resource.Success).data
        val updated = updateShareUseCase(UpdateShareParams(id = created.id, isRevoked = true))
        assertIs<Resource.Success<*>>(updated)
        assertFalse((updated as Resource.Success).data.isActive)

        val deleted = deleteShareUseCase(created.id)
        assertIs<Resource.Success<Unit>>(deleted)
        assertTrue((getSharesUseCase() as Resource.Success).data.isEmpty())
    }

    @Test
    fun `create text share rejects content exceeding 1MB`() = runTest {
        val createTextShareUseCase = CreateTextShareUseCase(shareRepository)
        val hugeContent = "a".repeat(1024 * 1024 + 1)
        val result = createTextShareUseCase(
            content = hugeContent,
            title = "Huge",
            isMarkdown = false,
            isEncrypted = false,
            encryptionMode = null,
            encryptionIv = null,
            encryptionSalt = null,
            customSlug = null,
            password = null,
            expiresInSeconds = null,
            maxDownloads = null,
        )
        assertEquals(AppError.PayloadTooLarge, assertIs<Resource.Error>(result).error)
    }

    @Test
    fun `upload and share file handles payload too large error from repository`() = runTest {
        shareRepository.nextUploadError = AppError.PayloadTooLarge
        val uploadAndShareFileUseCase = UploadAndShareFileUseCase(shareRepository)
        val result = uploadAndShareFileUseCase(
            fileName = "huge.iso",
            mimeType = null,
            fileBytes = ByteArray(10),
            customSlug = null,
            password = null,
            expiresInSeconds = null,
            maxDownloads = null,
        )
        assertEquals(AppError.PayloadTooLarge, assertIs<Resource.Error>(result).error)
    }

    @Test
    fun `create collection share deduplicates paths and validates empty or reserved slug`() = runTest {
        val useCase = CreateCollectionShareUseCase(shareRepository)

        val emptyErr = useCase(
            fr.passerelle.client.core.domain.model.CreateCollectionShareParams(paths = listOf("  ", "/"))
        )
        assertIs<AppError.ValidationError>(assertIs<Resource.Error>(emptyErr).error)

        val reservedErr = useCase(
            fr.passerelle.client.core.domain.model.CreateCollectionShareParams(
                paths = listOf("a.jpg"),
                customSlug = "API",
            )
        )
        assertEquals(AppError.ReservedSlug, assertIs<Resource.Error>(reservedErr).error)

        val ok = useCase(
            fr.passerelle.client.core.domain.model.CreateCollectionShareParams(
                paths = listOf("Photos/a.jpg", "/Photos/a.jpg/", "Docs/b.pdf"),
                title = "  Trip  ",
                customSlug = "trip-2026",
            )
        )
        val link = assertIs<Resource.Success<fr.passerelle.client.core.domain.model.ShareLink>>(ok).data
        assertEquals(fr.passerelle.client.core.domain.model.ShareKind.COLLECTION, link.kind)
        assertEquals(2, link.collectionItemCount)
        assertEquals("Trip", link.targetName)
        assertEquals(listOf("Photos/a.jpg", "Docs/b.pdf"), shareRepository.lastCollectionParams?.paths)
    }

    @Test
    fun `create file request validates title reserved slug and updates SSOT`() = runTest {
        val repo = fr.passerelle.client.core.domain.fake.FakeFileRequestRepository()
        val create = CreateFileRequestUseCase(repo)
        val observe = ObserveFileRequestsUseCase(repo)

        val blankTitle = create(
            fr.passerelle.client.core.domain.model.CreateFileRequestParams(
                destinationPath = "rw/Inbox",
                title = "   ",
            )
        )
        assertIs<AppError.ValidationError>(assertIs<Resource.Error>(blankTitle).error)

        val reservedSlug = create(
            fr.passerelle.client.core.domain.model.CreateFileRequestParams(
                destinationPath = "rw/Inbox",
                title = "Depot",
                customSlug = "R",
            )
        )
        assertEquals(AppError.ReservedSlug, assertIs<Resource.Error>(reservedSlug).error)

        val ok = create(
            fr.passerelle.client.core.domain.model.CreateFileRequestParams(
                destinationPath = "/rw/Inbox/",
                title = "  Photos Mariage  ",
                allowedExtensions = listOf(".JPG", "png", "jpg"),
                maxFiles = 10,
            )
        )
        val created = assertIs<Resource.Success<fr.passerelle.client.core.domain.model.FileRequest>>(ok).data
        assertEquals("rw/Inbox", created.destinationPath)
        assertEquals("Photos Mariage", created.title)
        assertEquals(listOf("jpg", "png"), created.allowedExtensions)
        assertEquals(listOf(created), observe().value)
    }
}

