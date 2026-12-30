package fr.passerelle.client.di

import fr.passerelle.client.config.DemoBuildConfig
import fr.passerelle.client.core.data.demo.DemoModeController
import fr.passerelle.client.core.domain.repository.AuthRepository
import fr.passerelle.client.core.platform.LocalKeyValueStore
import fr.passerelle.client.core.platform.PlatformActions
import fr.passerelle.client.core.platform.ServerUrlProvider
import fr.passerelle.client.core.platform.SessionStore
import fr.passerelle.client.core.platform.ShareOutcome
import fr.passerelle.client.core.platform.StoredSession
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val testPlatformModule = module {
    single<SessionStore> {
        object : SessionStore {
            override val session: StateFlow<StoredSession?> = MutableStateFlow(null)
            override fun current(): StoredSession? = null
            override fun save(session: StoredSession) = Unit
            override fun clear() = Unit
        }
    }
    single<ServerUrlProvider> {
        object : ServerUrlProvider {
            override val isServerUrlConfigurable: Boolean = false
            override suspend fun getServerUrl(): String = "https://demo.passerelle.app"
            override suspend fun setServerUrl(url: String) = Unit
        }
    }
    single<LocalKeyValueStore> {
        object : LocalKeyValueStore {
            private val values = mutableMapOf<String, String>()
            override fun getString(key: String): String? = values[key]
            override fun putString(key: String, value: String) {
                values[key] = value
            }

            override fun remove(key: String) {
                values.remove(key)
            }
        }
    }
    single<PlatformActions> {
        object : PlatformActions {
            override val deviceName: String = "Test"
            override fun copyToClipboard(text: String) = Unit
            override suspend fun shareLink(url: String, title: String): ShareOutcome = ShareOutcome.COPIED_TO_CLIPBOARD
            override fun openExternalUrl(url: String) = Unit
        }
    }
}

class DemoModeKoinSetupTest {

    @AfterTest
    fun tearDown() {
        stopKoin()
    }

    @Test
    fun defaultBuildHasDemoModeDisabled() {
        assertFalse(DemoBuildConfig.IS_DEMO_MODE)
    }

    @Test
    fun demoKoinModulesRegisterDemoModeControllerAndPreAuthenticate() {
        val koin = startKoin {
            allowOverride(true)
            modules(appModules(isDemoMode = true) + testPlatformModule)
        }.koin

        val controller = koin.getOrNull<DemoModeController>()
        val authRepo = koin.get<AuthRepository>()

        assertNotNull(controller)
        assertTrue(authRepo.observeIsAuthenticated().value)
    }

    @Test
    fun productionKoinModulesDoNotRegisterDemoModeController() {
        val koin = startKoin {
            allowOverride(true)
            modules(appModules(isDemoMode = false) + testPlatformModule)
        }.koin

        assertNull(koin.getOrNull<DemoModeController>())
    }
}
