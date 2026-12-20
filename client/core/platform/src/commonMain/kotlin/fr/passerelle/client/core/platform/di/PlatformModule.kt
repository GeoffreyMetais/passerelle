package fr.passerelle.client.core.platform.di

import fr.passerelle.client.core.platform.KeyValueThemePreferenceStore
import fr.passerelle.client.core.platform.SecurityKeyProvider
import fr.passerelle.client.core.platform.TextCryptoProvider
import fr.passerelle.client.core.platform.ThemePreferenceStore
import fr.passerelle.client.core.platform.createSecurityKeyProvider
import org.koin.core.module.Module
import org.koin.dsl.module

val platformModule: Module = module {
    single { TextCryptoProvider() }
    single<SecurityKeyProvider> { createSecurityKeyProvider() }
    single<ThemePreferenceStore> { KeyValueThemePreferenceStore(get()) }
}
