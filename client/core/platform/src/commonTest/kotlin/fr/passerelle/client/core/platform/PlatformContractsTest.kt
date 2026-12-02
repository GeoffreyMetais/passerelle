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
}
