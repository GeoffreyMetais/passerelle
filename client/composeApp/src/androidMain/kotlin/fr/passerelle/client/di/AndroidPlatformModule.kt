package fr.passerelle.client.di

import android.content.Context
import fr.passerelle.client.core.platform.AndroidLocalKeyValueStore
import fr.passerelle.client.core.platform.AndroidPlatformActions
import fr.passerelle.client.core.platform.AndroidServerUrlProvider
import fr.passerelle.client.core.platform.AndroidSessionStore
import fr.passerelle.client.core.platform.LocalKeyValueStore
import fr.passerelle.client.core.platform.PlatformActions
import fr.passerelle.client.core.platform.ServerUrlProvider
import fr.passerelle.client.core.platform.SessionStore
import org.koin.core.module.Module
import org.koin.dsl.module

actual fun platformModule(): Module = module {
    single<SessionStore> { AndroidSessionStore(get<Context>()) }
    single<ServerUrlProvider> { AndroidServerUrlProvider(get<Context>()) }
    single<LocalKeyValueStore> { AndroidLocalKeyValueStore(get<Context>()) }
    single<PlatformActions> { AndroidPlatformActions(get<Context>()) }
}
