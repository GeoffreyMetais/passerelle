package fr.passerelle.client.core.platform.di

import fr.passerelle.client.core.platform.TextCryptoProvider
import org.koin.core.module.Module
import org.koin.dsl.module

val platformModule: Module = module {
    single { TextCryptoProvider() }
}
