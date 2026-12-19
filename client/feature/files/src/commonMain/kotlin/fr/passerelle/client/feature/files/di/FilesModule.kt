package fr.passerelle.client.feature.files.di

import fr.passerelle.client.feature.files.presentation.FilesViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

val filesModule = module {
    viewModel { params ->
        FilesViewModel(
            initialPath = params.getOrNull<String>() ?: "",
            browseDirectoryUseCase = get(),
            searchFilesUseCase = get(),
            createShareUseCase = get(),
            getSharesUseCase = get(),
            observeSharesUseCase = get(),
            getShareQrSvgUseCase = get(),
            fileRepository = get(),
            platformActions = get(),
            getCachedRootDirectoryUseCase = get(),
            getCachedDirectoryUseCase = get(),
            observeRootFoldersUseCase = get(),
            getRootFoldersUseCase = get(),
            renameFileUseCase = get(),
            previewDeleteFilesUseCase = get(),
            deleteFilesUseCase = get(),
            copyFilesUseCase = get(),
            moveFilesUseCase = get(),
            createFolderUseCase = get(),
            uploadFilesToFolderUseCase = get(),
            readTextFileUseCase = get(),
            saveTextFileUseCase = get(),
            createCollectionShareUseCase = get(),
            createFileRequestUseCase = get(),
        )
    }
}
