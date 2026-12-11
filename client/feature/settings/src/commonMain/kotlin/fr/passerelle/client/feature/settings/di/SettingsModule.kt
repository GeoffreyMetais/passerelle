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
            observeCurrentUserUseCase = get(),
            refreshCurrentUserUseCase = get(),
            changePasswordUseCase = get(),
            getSessionsUseCase = get(),
            revokeSessionUseCase = get(),
            revokeOtherSessionsUseCase = get(),
            observeUsersUseCase = get(),
            getUsersUseCase = get(),
            createUserUseCase = get(),
            updateUserUseCase = get(),
            resetUserPasswordUseCase = get(),
            deleteUserUseCase = get(),
            observeInvitesUseCase = get(),
            getInvitesUseCase = get(),
            createInviteUseCase = get(),
            deleteInviteUseCase = get(),
            getTotpStatusUseCase = get(),
            startTotpSetupUseCase = get(),
            confirmTotpSetupUseCase = get(),
            disableTotpUseCase = get(),
            regenerateRecoveryCodesUseCase = get(),
            platformActions = get(),
        )
    }
}
