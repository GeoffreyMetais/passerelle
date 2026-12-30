package fr.passerelle.client.core.data.di

import fr.passerelle.client.core.data.remote.createPasserelleHttpClient
import fr.passerelle.client.core.data.repository.AuthRepositoryImpl
import fr.passerelle.client.core.data.repository.FileRepositoryImpl
import fr.passerelle.client.core.data.repository.ShareRepositoryImpl
import fr.passerelle.client.core.domain.repository.AuthRepository
import fr.passerelle.client.core.domain.repository.FileRepository
import fr.passerelle.client.core.domain.repository.ShareRepository
import fr.passerelle.client.core.domain.usecase.BrowseDirectoryUseCase
import fr.passerelle.client.core.domain.usecase.CopyFilesUseCase
import fr.passerelle.client.core.domain.usecase.CreateShareUseCase
import fr.passerelle.client.core.domain.usecase.CreateTextShareUseCase
import fr.passerelle.client.core.domain.usecase.UploadAndShareFileUseCase
import fr.passerelle.client.core.domain.usecase.DeleteFilesUseCase
import fr.passerelle.client.core.domain.usecase.DeleteShareUseCase
import fr.passerelle.client.core.domain.usecase.GetCachedDirectoryUseCase
import fr.passerelle.client.core.domain.usecase.GetCachedRootDirectoryUseCase
import fr.passerelle.client.core.domain.usecase.GetShareQrSvgUseCase
import fr.passerelle.client.core.domain.usecase.GetSharesUseCase
import fr.passerelle.client.core.domain.usecase.LoginUseCase
import fr.passerelle.client.core.domain.usecase.LogoutUseCase
import fr.passerelle.client.core.domain.usecase.MoveFilesUseCase
import fr.passerelle.client.core.domain.usecase.ObserveAuthStateUseCase
import fr.passerelle.client.core.domain.usecase.ObserveSharesUseCase
import fr.passerelle.client.core.domain.usecase.PreviewDeleteFilesUseCase
import fr.passerelle.client.core.domain.usecase.RenameFileUseCase
import fr.passerelle.client.core.domain.usecase.SearchFilesUseCase
import fr.passerelle.client.core.domain.usecase.UpdateRootFolderUseCase
import fr.passerelle.client.core.domain.usecase.UpdateShareUseCase
import fr.passerelle.client.core.data.demo.DemoAdminOpsRepository
import fr.passerelle.client.core.data.demo.DemoApiTokenRepository
import fr.passerelle.client.core.data.demo.DemoAuthRepository
import fr.passerelle.client.core.data.demo.DemoDataStore
import fr.passerelle.client.core.data.demo.DemoFileRepository
import fr.passerelle.client.core.data.demo.DemoFileRequestRepository
import fr.passerelle.client.core.data.demo.DemoModeController
import fr.passerelle.client.core.data.demo.DemoRootFolderRepository
import fr.passerelle.client.core.data.demo.DemoShareRepository
import fr.passerelle.client.core.data.demo.DemoTwoFactorRepository
import fr.passerelle.client.core.data.demo.DemoUserManagementRepository
import org.koin.dsl.bind
import org.koin.dsl.module

private val coreUseCasesModule = module {
    factory { LoginUseCase(get()) }
    factory { LogoutUseCase(get()) }
    factory { ObserveAuthStateUseCase(get()) }
    factory { fr.passerelle.client.core.domain.usecase.GetAuthStatusUseCase(get()) }
    factory { fr.passerelle.client.core.domain.usecase.SetupFirstAdminUseCase(get()) }
    factory { fr.passerelle.client.core.domain.usecase.ObserveCurrentUserUseCase(get()) }
    factory { fr.passerelle.client.core.domain.usecase.RefreshCurrentUserUseCase(get()) }
    factory { fr.passerelle.client.core.domain.usecase.ChangePasswordUseCase(get()) }
    factory { fr.passerelle.client.core.domain.usecase.GetSessionsUseCase(get()) }
    factory { fr.passerelle.client.core.domain.usecase.RevokeSessionUseCase(get()) }
    factory { fr.passerelle.client.core.domain.usecase.RevokeOtherSessionsUseCase(get()) }
    factory { fr.passerelle.client.core.domain.usecase.PreviewInviteUseCase(get()) }
    factory { fr.passerelle.client.core.domain.usecase.AcceptInviteUseCase(get()) }
    factory { fr.passerelle.client.core.domain.usecase.ObserveUsersUseCase(get()) }
    factory { fr.passerelle.client.core.domain.usecase.GetUsersUseCase(get()) }
    factory { fr.passerelle.client.core.domain.usecase.CreateUserUseCase(get()) }
    factory { fr.passerelle.client.core.domain.usecase.UpdateUserUseCase(get()) }
    factory { fr.passerelle.client.core.domain.usecase.ResetUserPasswordUseCase(get()) }
    factory { fr.passerelle.client.core.domain.usecase.ResetUserTwoFactorUseCase(get()) }
    factory { fr.passerelle.client.core.domain.usecase.DeleteUserUseCase(get()) }
    factory { fr.passerelle.client.core.domain.usecase.ObserveInvitesUseCase(get()) }
    factory { fr.passerelle.client.core.domain.usecase.GetInvitesUseCase(get()) }
    factory { fr.passerelle.client.core.domain.usecase.CreateInviteUseCase(get()) }
    factory { fr.passerelle.client.core.domain.usecase.DeleteInviteUseCase(get()) }
    factory { fr.passerelle.client.core.domain.usecase.ObserveTwoFactorStatusUseCase(get()) }
    factory { fr.passerelle.client.core.domain.usecase.GetTwoFactorStatusUseCase(get()) }
    factory { fr.passerelle.client.core.domain.usecase.ObserveSecurityPolicyUseCase(get()) }
    factory { fr.passerelle.client.core.domain.usecase.GetSecurityPolicyUseCase(get()) }
    factory { fr.passerelle.client.core.domain.usecase.UpdateSecurityPolicyUseCase(get()) }
    factory { fr.passerelle.client.core.domain.usecase.VerifyTwoFactorLoginUseCase(get()) }
    factory { fr.passerelle.client.core.domain.usecase.StartWebAuthnLoginUseCase(get()) }
    factory { fr.passerelle.client.core.domain.usecase.FinishWebAuthnLoginUseCase(get()) }
    factory { fr.passerelle.client.core.domain.usecase.OnboardingSetupTotpUseCase(get()) }
    factory { fr.passerelle.client.core.domain.usecase.OnboardingConfirmTotpUseCase(get()) }
    factory { fr.passerelle.client.core.domain.usecase.OnboardingStartWebAuthnUseCase(get()) }
    factory { fr.passerelle.client.core.domain.usecase.OnboardingFinishWebAuthnUseCase(get()) }
    factory { fr.passerelle.client.core.domain.usecase.CompleteOnboardingSessionUseCase(get()) }
    factory { fr.passerelle.client.core.domain.usecase.SetupTotpUseCase(get()) }
    factory { fr.passerelle.client.core.domain.usecase.ConfirmTotpUseCase(get()) }
    factory { fr.passerelle.client.core.domain.usecase.DisableTotpUseCase(get()) }
    factory { fr.passerelle.client.core.domain.usecase.RegenerateRecoveryCodesUseCase(get()) }
    factory { fr.passerelle.client.core.domain.usecase.StartWebAuthnRegistrationUseCase(get()) }
    factory { fr.passerelle.client.core.domain.usecase.FinishWebAuthnRegistrationUseCase(get()) }
    factory { fr.passerelle.client.core.domain.usecase.DeleteSecurityKeyUseCase(get()) }
    factory { GetCachedRootDirectoryUseCase(get()) }
    factory { GetCachedDirectoryUseCase(get()) }
    factory { BrowseDirectoryUseCase(get()) }
    factory { SearchFilesUseCase(get()) }
    factory { RenameFileUseCase(get()) }
    factory { PreviewDeleteFilesUseCase(get()) }
    factory { DeleteFilesUseCase(get()) }
    factory { CopyFilesUseCase(get()) }
    factory { MoveFilesUseCase(get()) }
    factory { fr.passerelle.client.core.domain.usecase.CreateFolderUseCase(get()) }
    factory { fr.passerelle.client.core.domain.usecase.UploadFilesToFolderUseCase(get()) }
    factory { fr.passerelle.client.core.domain.usecase.ReadTextFileUseCase(get()) }
    factory { fr.passerelle.client.core.domain.usecase.SaveTextFileUseCase(get()) }
    factory { CreateShareUseCase(get()) }
    factory { fr.passerelle.client.core.domain.usecase.CreateCollectionShareUseCase(get()) }
    factory { CreateTextShareUseCase(get()) }
    factory { UploadAndShareFileUseCase(get()) }
    factory { GetSharesUseCase(get()) }
    factory { ObserveSharesUseCase(get()) }
    factory { UpdateShareUseCase(get()) }
    factory { DeleteShareUseCase(get()) }
    factory { GetShareQrSvgUseCase(get()) }
    factory { fr.passerelle.client.core.domain.usecase.ObserveRootFoldersUseCase(get()) }
    factory { fr.passerelle.client.core.domain.usecase.GetRootFoldersUseCase(get()) }
    factory { fr.passerelle.client.core.domain.usecase.AddRootFolderUseCase(get()) }
    factory { UpdateRootFolderUseCase(get()) }
    factory { fr.passerelle.client.core.domain.usecase.DeleteRootFolderUseCase(get()) }

    factory { fr.passerelle.client.core.domain.usecase.ObserveFileRequestsUseCase(get()) }
    factory { fr.passerelle.client.core.domain.usecase.RefreshFileRequestsUseCase(get()) }
    factory { fr.passerelle.client.core.domain.usecase.CreateFileRequestUseCase(get()) }
    factory { fr.passerelle.client.core.domain.usecase.UpdateFileRequestUseCase(get()) }
    factory { fr.passerelle.client.core.domain.usecase.DeleteFileRequestUseCase(get()) }
    factory { fr.passerelle.client.core.domain.usecase.GetFileRequestQrSvgUseCase(get()) }

    factory { fr.passerelle.client.core.domain.usecase.GetAuditEventsUseCase(get()) }
    factory { fr.passerelle.client.core.domain.usecase.ObserveWebhooksUseCase(get()) }
    factory { fr.passerelle.client.core.domain.usecase.RefreshWebhooksUseCase(get()) }
    factory { fr.passerelle.client.core.domain.usecase.CreateWebhookUseCase(get()) }
    factory { fr.passerelle.client.core.domain.usecase.UpdateWebhookUseCase(get()) }
    factory { fr.passerelle.client.core.domain.usecase.DeleteWebhookUseCase(get()) }
    factory { fr.passerelle.client.core.domain.usecase.TestWebhookUseCase(get()) }
    factory { fr.passerelle.client.core.domain.usecase.GetStorageStatsUseCase(get()) }
    factory { fr.passerelle.client.core.domain.usecase.RunStorageCleanupUseCase(get()) }

    factory { fr.passerelle.client.core.domain.usecase.ObserveApiTokensUseCase(get()) }
    factory { fr.passerelle.client.core.domain.usecase.RefreshApiTokensUseCase(get()) }
    factory { fr.passerelle.client.core.domain.usecase.CreateApiTokenUseCase(get()) }
    factory { fr.passerelle.client.core.domain.usecase.DeleteApiTokenUseCase(get()) }
}

val coreDataModule = module {
    includes(coreUseCasesModule)

    single {
        createPasserelleHttpClient(
            serverUrlProvider = get(),
            sessionStore = get(),
            localCache = get(),
        )
    }

    single<AuthRepository> { AuthRepositoryImpl(get(), get(), get(), localCache = get()) }
    single<ShareRepository> { ShareRepositoryImpl(get(), get()) }
    single<FileRepository> {
        FileRepositoryImpl(
            httpClient = get(),
            serverUrlProvider = get(),
            localCache = get(),
            sessionStore = get(),
            shareRepository = get(),
        )
    }
    single<fr.passerelle.client.core.domain.repository.RootFolderRepository> {
        fr.passerelle.client.core.data.repository.RootFolderRepositoryImpl(get(), get(), localCache = get())
    }
    single<fr.passerelle.client.core.domain.repository.UserManagementRepository> {
        fr.passerelle.client.core.data.repository.UserManagementRepositoryImpl(get(), get())
    }
    single<fr.passerelle.client.core.domain.repository.TwoFactorRepository> {
        fr.passerelle.client.core.data.repository.TwoFactorRepositoryImpl(get(), get(), get())
    }
    single<fr.passerelle.client.core.domain.repository.FileRequestRepository> {
        fr.passerelle.client.core.data.repository.FileRequestRepositoryImpl(get(), get())
    }
    single<fr.passerelle.client.core.domain.repository.AdminOpsRepository> {
        fr.passerelle.client.core.data.repository.AdminOpsRepositoryImpl(get(), get())
    }
    single<fr.passerelle.client.core.domain.repository.ApiTokenRepository> {
        fr.passerelle.client.core.data.repository.ApiTokenRepositoryImpl(get(), get())
    }
}

val demoDataModule = module {
    includes(coreUseCasesModule)

    single { DemoDataStore(keyValueStore = get()) } bind DemoModeController::class

    single<AuthRepository> { DemoAuthRepository(get()) }
    single<ShareRepository> { DemoShareRepository(get()) }
    single<FileRepository> { DemoFileRepository(get()) }
    single<fr.passerelle.client.core.domain.repository.RootFolderRepository> { DemoRootFolderRepository(get()) }
    single<fr.passerelle.client.core.domain.repository.UserManagementRepository> { DemoUserManagementRepository(get()) }
    single<fr.passerelle.client.core.domain.repository.TwoFactorRepository> { DemoTwoFactorRepository(get()) }
    single<fr.passerelle.client.core.domain.repository.FileRequestRepository> { DemoFileRequestRepository(get()) }
    single<fr.passerelle.client.core.domain.repository.AdminOpsRepository> { DemoAdminOpsRepository(get()) }
    single<fr.passerelle.client.core.domain.repository.ApiTokenRepository> { DemoApiTokenRepository(get()) }
}
