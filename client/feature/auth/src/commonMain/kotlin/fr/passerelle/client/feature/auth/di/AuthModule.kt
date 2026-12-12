package fr.passerelle.client.feature.auth.di

import fr.passerelle.client.feature.auth.presentation.AuthViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

val authModule = module {
    viewModel {
        AuthViewModel(
            loginUseCase = get(),
            getAuthStatusUseCase = get(),
            setupFirstAdminUseCase = get(),
            previewInviteUseCase = get(),
            acceptInviteUseCase = get(),
            verifyTwoFactorLoginUseCase = get(),
            startWebAuthnLoginUseCase = get(),
            finishWebAuthnLoginUseCase = get(),
            onboardingSetupTotpUseCase = get(),
            onboardingConfirmTotpUseCase = get(),
            onboardingStartWebAuthnUseCase = get(),
            onboardingFinishWebAuthnUseCase = get(),
            completeOnboardingSessionUseCase = get(),
            securityKeyProvider = get(),
            serverUrlProvider = get(),
            platformActions = get(),
        )
    }
}
