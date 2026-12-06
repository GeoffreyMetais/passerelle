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
}
