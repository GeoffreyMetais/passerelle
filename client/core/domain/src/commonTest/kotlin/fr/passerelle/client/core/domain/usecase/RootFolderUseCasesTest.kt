package fr.passerelle.client.core.domain.usecase

import fr.passerelle.client.core.domain.error.AppError
import fr.passerelle.client.core.domain.error.Resource
import fr.passerelle.client.core.domain.fake.FakeRootFolderRepository
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class RootFolderUseCasesTest {

    @Test
    fun addRootFolderRejectsBlankPathAndInvalidAlias() = runTest {
        val repo = FakeRootFolderRepository()
        val addRoot = AddRootFolderUseCase(repo)

        val blankPath = addRoot(name = "Videos", path = "   ")
        assertIs<Resource.Error>(blankPath)
        assertIs<AppError.ValidationError>(blankPath.error)

        val badAlias = addRoot(name = "Bad/Alias", path = "/mnt/videos")
        assertIs<Resource.Error>(badAlias)
        assertIs<AppError.ValidationError>(badAlias.error)
    }

    @Test
    fun addAndDeleteRootFolderUpdatesReactiveSsot() = runTest {
        val repo = FakeRootFolderRepository()
        val observe = ObserveRootFoldersUseCase(repo)
        val addRoot = AddRootFolderUseCase(repo)
        val deleteRoot = DeleteRootFolderUseCase(repo)

        val added = addRoot(name = "  Videos  ", path = "  /mnt/videos  ")
        assertIs<Resource.Success<*>>(added)
        assertEquals(1, observe().value.size)
        assertEquals("Videos", observe().value.first().name)
        assertEquals("/mnt/videos", observe().value.first().path)

        val createdId = requireNotNull(observe().value.first().id)
        val deleted = deleteRoot(createdId)
        assertIs<Resource.Success<Unit>>(deleted)
        assertEquals(0, observe().value.size)
    }

    @Test
    fun addWithReadOnlyAndUpdateRootFolderUpdatesReactiveSsot() = runTest {
        val repo = FakeRootFolderRepository()
        val observe = ObserveRootFoldersUseCase(repo)
        val addRoot = AddRootFolderUseCase(repo)
        val updateRoot = UpdateRootFolderUseCase(repo)

        val blankId = updateRoot(id = "   ", isReadOnly = true)
        assertIs<AppError.ValidationError>(assertIs<Resource.Error>(blankId).error)

        val added = addRoot(name = "Archive", path = "/mnt/archive", isReadOnly = true)
        val created = assertIs<Resource.Success<fr.passerelle.client.core.domain.model.RootFolder>>(added).data
        assertEquals(true, created.isReadOnly)
        assertEquals(true, observe().value.first().isReadOnly)

        val updatedRes = updateRoot(id = requireNotNull(created.id), isReadOnly = false)
        val updated = assertIs<Resource.Success<fr.passerelle.client.core.domain.model.RootFolder>>(updatedRes).data
        assertEquals(false, updated.isReadOnly)
        assertEquals(false, observe().value.first().isReadOnly)
    }
}
