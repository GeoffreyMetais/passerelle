package fr.passerelle.client.di

import fr.passerelle.client.config.DemoBuildConfig
import fr.passerelle.client.core.data.di.coreDataModule
import fr.passerelle.client.core.data.di.demoDataModule
import fr.passerelle.client.core.platform.di.platformModule as corePlatformModule
import fr.passerelle.client.feature.auth.di.authModule
import fr.passerelle.client.feature.files.di.filesModule
import fr.passerelle.client.feature.settings.di.settingsModule
import fr.passerelle.client.feature.shares.di.sharesModule
import org.koin.core.context.startKoin
import org.koin.core.module.Module
import org.koin.dsl.KoinAppDeclaration

expect fun platformModule(): Module

fun appModules(isDemoMode: Boolean = DemoBuildConfig.IS_DEMO_MODE): List<Module> = listOf(
    corePlatformModule,
    platformModule(),
    if (isDemoMode) demoDataModule else coreDataModule,
    authModule,
    filesModule,
    sharesModule,
    settingsModule,
)

fun initKoin(
    isDemoMode: Boolean = DemoBuildConfig.IS_DEMO_MODE,
    appDeclaration: KoinAppDeclaration = {},
) {
    startKoin {
        appDeclaration()
        modules(appModules(isDemoMode = isDemoMode))
    }
}
