package fr.passerelle.client.core.platform

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class PlatformContractsTest {
    @Test
    fun `stored session holds tokens and publicBaseUrl`() = runTest {
        val session = StoredSession(
            accessToken = "a",
            refreshToken = "r",
            publicBaseUrl = "https://s.domaine.fr",
        )
        assertEquals("a", session.accessToken)
        assertEquals("r", session.refreshToken)
        assertEquals("https://s.domaine.fr", session.publicBaseUrl)
    }

    @Test
    fun `coalescing url loader deduplicates concurrent loads and caches result`() = runTest {
        var loadCalls = 0
        val gate = CompletableDeferred<String>()
        val loader = CoalescingUrlLoader {
            loadCalls += 1
            gate.await()
        }

        val first = async { loader.getOrLoad() }
        val second = async { loader.getOrLoad() }
        val third = async { loader.getOrLoad() }

        gate.complete("https://s.domaine.fr")
        val results = awaitAll(first, second, third)

        assertEquals(listOf("https://s.domaine.fr", "https://s.domaine.fr", "https://s.domaine.fr"), results)
        assertEquals(1, loadCalls)
        assertEquals("https://s.domaine.fr", loader.getOrLoad())
        assertEquals(1, loadCalls)
    }

    @Test
    fun `theme preference store defaults to system, persists changes, and ignores invalid values`() {
        val backingStore = InMemoryKeyValueStore()
        val store = KeyValueThemePreferenceStore(backingStore)

        assertEquals(ThemeMode.SYSTEM, store.themeMode.value)

        store.setThemeMode(ThemeMode.DARK)
        assertEquals(ThemeMode.DARK, store.themeMode.value)
        assertEquals(ThemeMode.DARK, KeyValueThemePreferenceStore(backingStore).themeMode.value)

        store.setThemeMode(ThemeMode.LIGHT)
        assertEquals(ThemeMode.LIGHT, store.themeMode.value)
        assertEquals(ThemeMode.LIGHT, KeyValueThemePreferenceStore(backingStore).themeMode.value)

        backingStore.putString("theme_mode", "UNKNOWN_VALUE")
        assertEquals(ThemeMode.SYSTEM, KeyValueThemePreferenceStore(backingStore).themeMode.value)
    }
}

private class InMemoryKeyValueStore : LocalKeyValueStore {
    private val map = mutableMapOf<String, String>()

    override fun getString(key: String): String? = map[key]

    override fun putString(key: String, value: String) {
        map[key] = value
    }

    override fun remove(key: String) {
        map.remove(key)
    }
}

