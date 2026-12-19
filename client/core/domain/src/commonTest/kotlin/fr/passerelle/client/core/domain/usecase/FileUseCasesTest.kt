package fr.passerelle.client.core.domain.usecase

import fr.passerelle.client.core.domain.error.AppError
import fr.passerelle.client.core.domain.error.Resource
import fr.passerelle.client.core.domain.fake.FakeFileRepository
import fr.passerelle.client.core.domain.model.SortDirection
import fr.passerelle.client.core.domain.model.SortOption
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FileUseCasesTest {

    private val fileRepository = FakeFileRepository()
    private val browseDirectoryUseCase = BrowseDirectoryUseCase(fileRepository)
    private val searchFilesUseCase = SearchFilesUseCase(fileRepository)

    @Test
    fun `browse delegates normalized path and options`() = runTest {
        val result = browseDirectoryUseCase(
            path = "/Photos/Vacances/",
            sortBy = SortOption.SIZE,
            sortOrder = SortDirection.DESC,
            showHidden = true,
        )

        assertIs<Resource.Success<*>>(result)
        assertEquals("Photos/Vacances", fileRepository.lastBrowseQuery?.path)
        assertEquals(SortOption.SIZE, fileRepository.lastBrowseQuery?.sortBy)
        assertEquals(SortDirection.DESC, fileRepository.lastBrowseQuery?.sortOrder)
        assertTrue(fileRepository.lastBrowseQuery?.showHidden == true)
    }

    @Test
    fun `search rejects blank query before calling repository`() = runTest {
        val result = searchFilesUseCase(query = "   ")

        val error = assertIs<Resource.Error>(result)
        assertIs<AppError.ValidationError>(error.error)
        assertNull(fileRepository.lastSearchQuery)
    }

    @Test
    fun `search trims query and delegates category, sort, and refresh options`() = runTest {
        val result = searchFilesUseCase(
            query = " plage ",
            path = "/Photos/",
            showHidden = true,
            category = fr.passerelle.client.core.domain.model.FileCategory.IMAGE,
            sortBy = SortOption.SIZE,
            sortOrder = SortDirection.DESC,
            limit = 50,
            refresh = true,
        )

        assertIs<Resource.Success<*>>(result)
        assertEquals("plage", fileRepository.lastSearchQuery?.query)
        assertEquals("Photos", fileRepository.lastSearchQuery?.path)
        assertTrue(fileRepository.lastSearchQuery?.showHidden == true)
        assertEquals(
            fr.passerelle.client.core.domain.model.FileCategory.IMAGE,
            fileRepository.lastSearchQuery?.category,
        )
        assertEquals(SortOption.SIZE, fileRepository.lastSearchQuery?.sortBy)
        assertEquals(SortDirection.DESC, fileRepository.lastSearchQuery?.sortOrder)
        assertEquals(50, fileRepository.lastSearchQuery?.limit)
        assertTrue(fileRepository.lastSearchQuery?.refresh == true)
    }

    @Test
    fun `rename rejects invalid names and delegates normalized path`() = runTest {
        val renameUseCase = RenameFileUseCase(fileRepository)

        val blankPath = renameUseCase(path = " / ", newName = "sunset.jpg")
        assertIs<AppError.ValidationError>(assertIs<Resource.Error>(blankPath).error)

        for (badName in listOf("", "   ", ".", "..", "a/b", "a\\b", "bad\u0000name")) {
            val bad = renameUseCase(path = "Photos/beach.jpg", newName = badName)
            assertIs<AppError.ValidationError>(assertIs<Resource.Error>(bad).error)
        }
        assertNull(fileRepository.lastRenameCall)

        val result = renameUseCase(
            path = "/Photos/beach.jpg/",
            newName = " sunset.jpg ",
            overwrite = true,
        )
        val success = assertIs<Resource.Success<*>>(result)
        assertEquals("Photos/beach.jpg", fileRepository.lastRenameCall?.path)
        assertEquals("sunset.jpg", fileRepository.lastRenameCall?.newName)
        assertTrue(fileRepository.lastRenameCall?.overwrite == true)
        assertEquals("sunset.jpg", (success.data as fr.passerelle.client.core.domain.model.FileRenameResult).entry.name)
    }

    @Test
    fun `previewDelete and deleteFiles reject empty paths and delegate normalized paths`() = runTest {
        val previewUseCase = PreviewDeleteFilesUseCase(fileRepository)
        val deleteUseCase = DeleteFilesUseCase(fileRepository)

        assertIs<AppError.ValidationError>(assertIs<Resource.Error>(previewUseCase(emptyList())).error)
        assertIs<AppError.ValidationError>(assertIs<Resource.Error>(deleteUseCase(listOf(" / ", ""))).error)
        assertNull(fileRepository.lastPreviewDeletePaths)
        assertNull(fileRepository.lastDeletePaths)

        val preview = assertIs<Resource.Success<*>>(previewUseCase(listOf("/Photos/a.jpg/", "Docs")))
        assertEquals(listOf("Photos/a.jpg", "Docs"), fileRepository.lastPreviewDeletePaths)
        assertEquals(1L, (preview.data as fr.passerelle.client.core.domain.model.FileDeletePreview).affectedShareCount)

        val deleted = assertIs<Resource.Success<*>>(deleteUseCase(listOf("/Photos/a.jpg/", "Docs")))
        assertEquals(listOf("Photos/a.jpg", "Docs"), fileRepository.lastDeletePaths)
        assertEquals(2L, (deleted.data as fr.passerelle.client.core.domain.model.FileDeleteResult).deletedCount)
    }

    @Test
    fun `copyFiles and moveFiles reject empty paths and allow root destinationDir`() = runTest {
        val copyUseCase = CopyFilesUseCase(fileRepository)
        val moveUseCase = MoveFilesUseCase(fileRepository)

        assertIs<AppError.ValidationError>(
            assertIs<Resource.Error>(copyUseCase(emptyList(), destinationDir = "Archives")).error
        )
        assertIs<AppError.ValidationError>(
            assertIs<Resource.Error>(moveUseCase(listOf("  "), destinationDir = "Archives")).error
        )
        assertNull(fileRepository.lastCopyCall)
        assertNull(fileRepository.lastMoveCall)

        val copyResult = assertIs<Resource.Success<*>>(
            copyUseCase(
                paths = listOf("/Photos/beach.jpg/"),
                destinationDir = "/",
                overwrite = true,
            )
        )
        assertEquals(listOf("Photos/beach.jpg"), fileRepository.lastCopyCall?.paths)
        assertEquals("", fileRepository.lastCopyCall?.destinationDir)
        assertTrue(fileRepository.lastCopyCall?.overwrite == true)
        assertEquals(1, (copyResult.data as List<*>).size)

        val moveResult = assertIs<Resource.Success<*>>(
            moveUseCase(
                paths = listOf("/Photos/beach.jpg/"),
                destinationDir = "/Archives/2026/",
                overwrite = false,
            )
        )
        assertEquals(listOf("Photos/beach.jpg"), fileRepository.lastMoveCall?.paths)
        assertEquals("Archives/2026", fileRepository.lastMoveCall?.destinationDir)
        assertEquals(false, fileRepository.lastMoveCall?.overwrite)
        assertEquals(1, (moveResult.data as fr.passerelle.client.core.domain.model.FileMoveResult).entries.size)
    }

    @Test
    fun `createFolder validates entry name and delegates normalized parentPath`() = runTest {
        val useCase = CreateFolderUseCase(fileRepository)

        for (badName in listOf("", "   ", ".", "..", "a/b", "a\\b", "bad\u0000name")) {
            val bad = useCase(parentPath = "Photos", name = badName)
            assertIs<AppError.ValidationError>(assertIs<Resource.Error>(bad).error)
        }
        assertNull(fileRepository.lastCreateDirCall)

        val result = assertIs<Resource.Success<*>>(
            useCase(parentPath = "/Photos/Trips/", name = " 2026 ")
        )
        assertEquals("Photos/Trips", fileRepository.lastCreateDirCall?.parentPath)
        assertEquals("2026", fileRepository.lastCreateDirCall?.name)
        assertEquals("Photos/Trips/2026", (result.data as fr.passerelle.client.core.domain.model.FileItem).path)
    }

    @Test
    fun `uploadFiles rejects empty list and delegates normalized destinationDir`() = runTest {
        val useCase = UploadFilesToFolderUseCase(fileRepository)

        val empty = useCase(destinationDir = "Photos", files = emptyList())
        assertIs<AppError.ValidationError>(assertIs<Resource.Error>(empty).error)
        assertNull(fileRepository.lastUploadCall)

        val progressValues = mutableListOf<Float>()
        val result = assertIs<Resource.Success<*>>(
            useCase(
                destinationDir = "/Photos/",
                files = listOf(
                    fr.passerelle.client.core.domain.model.UploadFilePayload(
                        name = "note.txt",
                        mimeType = "text/plain",
                        bytes = "hello".encodeToByteArray(),
                    )
                ),
                overwrite = true,
                onProgress = { p -> progressValues += p.fraction },
            )
        )
        assertEquals("Photos", fileRepository.lastUploadCall?.destinationDir)
        assertTrue(fileRepository.lastUploadCall?.overwrite == true)
        assertEquals(1, (result.data as List<*>).size)
    }

    @Test
    fun `readTextFile and saveTextFile validate path and delegate cleanly`() = runTest {
        val readUseCase = ReadTextFileUseCase(fileRepository)
        val saveUseCase = SaveTextFileUseCase(fileRepository)

        assertIs<AppError.ValidationError>(assertIs<Resource.Error>(readUseCase(" / ")).error)
        assertIs<AppError.ValidationError>(assertIs<Resource.Error>(saveUseCase(" / ", "x")).error)

        val content = assertIs<Resource.Success<fr.passerelle.client.core.domain.model.FileTextContent>>(
            readUseCase("/Notes/todo.md/")
        ).data
        assertEquals("Notes/todo.md", fileRepository.lastReadTextPath)
        assertEquals("Notes/todo.md", content.path)

        val saved = assertIs<Resource.Success<fr.passerelle.client.core.domain.model.FileItem>>(
            saveUseCase(
                path = "/Notes/todo.md/",
                content = "# Updated",
                expectedModifiedAt = content.modifiedAt,
            )
        ).data
        assertEquals("Notes/todo.md", fileRepository.lastWriteTextCall?.path)
        assertEquals("# Updated", fileRepository.lastWriteTextCall?.content)
        assertEquals(content.modifiedAt, fileRepository.lastWriteTextCall?.expectedModifiedAt)
        assertEquals("Notes/todo.md", saved.path)
    }
}

