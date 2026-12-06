package fr.passerelle.client.feature.settings.di

import fr.passerelle.client.feature.settings.presentation.SettingsViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

val settingsModule = module {
    viewModel {
        SettingsViewModel(
            observeRootFoldersUseCase = get(),
            getRootFoldersUseCase = get(),
            addRootFolderUseCase = get(),
            updateRootFolderUseCase = get(),
            deleteRootFolderUseCase = get(),
            logoutUseCase = get(),
        )
    }
}
