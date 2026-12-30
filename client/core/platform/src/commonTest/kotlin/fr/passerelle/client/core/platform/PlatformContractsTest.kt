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

    @Test
    fun `browser clipboard uses execCommand fallback when async clipboard is unavailable`() {
        var syncCopied: String? = null
        var asyncCalled = false
        val coordinator = BrowserClipboardCoordinator(
            canUseAsyncClipboard = { false },
            writeAsyncClipboard = { _, _ -> asyncCalled = true },
            copyViaExecCommand = { text ->
                syncCopied = text
                true
            },
            canNativeShare = { false },
            nativeShare = { _, _ -> false },
        )

        coordinator.copyToClipboard("https://demo.passerelle.app/architecture-notes")

        assertEquals("https://demo.passerelle.app/architecture-notes", syncCopied)
        assertEquals(false, asyncCalled)
    }

    @Test
    fun `browser clipboard falls back to execCommand when async clipboard rejects`() {
        var syncCopyCalls = 0
        var lastSyncText: String? = null
        val coordinator = BrowserClipboardCoordinator(
            canUseAsyncClipboard = { true },
            writeAsyncClipboard = { _, onFailure -> onFailure() },
            copyViaExecCommand = { text ->
                syncCopyCalls += 1
                lastSyncText = text
                true
            },
            canNativeShare = { false },
            nativeShare = { _, _ -> false },
        )

        coordinator.copyToClipboard("https://demo.passerelle.app/rapports-q4")

        assertEquals(1, syncCopyCalls)
        assertEquals("https://demo.passerelle.app/rapports-q4", lastSyncText)
    }

    @Test
    fun `browser share skips native share when unsupported and copies immediately`() = runTest {
        var nativeShareCalls = 0
        var copiedText: String? = null
        val coordinator = BrowserClipboardCoordinator(
            canUseAsyncClipboard = { false },
            writeAsyncClipboard = { _, _ -> },
            copyViaExecCommand = { text ->
                copiedText = text
                true
            },
            canNativeShare = { false },
            nativeShare = { _, _ ->
                nativeShareCalls += 1
                false
            },
        )

        val outcome = coordinator.shareLink("https://demo.passerelle.app/kit-demo", "Kit de démonstration")

        assertEquals(ShareOutcome.COPIED_TO_CLIPBOARD, outcome)
        assertEquals(0, nativeShareCalls)
        assertEquals("https://demo.passerelle.app/kit-demo", copiedText)
    }

    @Test
    fun `browser share falls back to clipboard when native share rejects and skips clipboard when it succeeds`() = runTest {
        var copiedText: String? = null
        val failingCoordinator = BrowserClipboardCoordinator(
            canUseAsyncClipboard = { false },
            writeAsyncClipboard = { _, _ -> },
            copyViaExecCommand = { text ->
                copiedText = text
                true
            },
            canNativeShare = { true },
            nativeShare = { _, _ -> false },
        )

        val fallbackOutcome = failingCoordinator.shareLink("https://demo.passerelle.app/a", "A")
        assertEquals(ShareOutcome.COPIED_TO_CLIPBOARD, fallbackOutcome)
        assertEquals("https://demo.passerelle.app/a", copiedText)

        copiedText = null
        val succeedingCoordinator = BrowserClipboardCoordinator(
            canUseAsyncClipboard = { false },
            writeAsyncClipboard = { _, _ -> },
            copyViaExecCommand = { text ->
                copiedText = text
                true
            },
            canNativeShare = { true },
            nativeShare = { _, _ -> true },
        )

        val nativeOutcome = succeedingCoordinator.shareLink("https://demo.passerelle.app/b", "B")
        assertEquals(ShareOutcome.OPENED_NATIVE_SHEET, nativeOutcome)
        assertEquals(null, copiedText)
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

