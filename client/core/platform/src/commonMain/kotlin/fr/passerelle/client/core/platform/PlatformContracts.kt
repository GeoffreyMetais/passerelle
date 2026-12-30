package fr.passerelle.client.core.platform

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class StoredSession(
    val accessToken: String,
    val refreshToken: String,
    val publicBaseUrl: String,
)

interface SessionStore {
    val session: StateFlow<StoredSession?>
    fun current(): StoredSession?
    fun save(session: StoredSession)
    fun clear()
}

interface ServerUrlProvider {
    val isServerUrlConfigurable: Boolean
    suspend fun getServerUrl(): String
    suspend fun setServerUrl(url: String)
}

interface LocalKeyValueStore {
    fun getString(key: String): String?
    fun putString(key: String, value: String)
    fun remove(key: String)
}

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
}

interface ThemePreferenceStore {
    val themeMode: StateFlow<ThemeMode>
    fun setThemeMode(mode: ThemeMode)
}

class KeyValueThemePreferenceStore(
    private val keyValueStore: LocalKeyValueStore,
) : ThemePreferenceStore {
    private val _themeMode = MutableStateFlow(readStored())
    override val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()

    override fun setThemeMode(mode: ThemeMode) {
        keyValueStore.putString(KEY_THEME_MODE, mode.name)
        _themeMode.value = mode
    }

    private fun readStored(): ThemeMode {
        val raw = keyValueStore.getString(KEY_THEME_MODE) ?: return ThemeMode.SYSTEM
        return ThemeMode.entries.firstOrNull { it.name == raw } ?: ThemeMode.SYSTEM
    }

    private companion object {
        const val KEY_THEME_MODE = "theme_mode"
    }
}

/**
 * Coalesces concurrent async URL resolutions into a single in-flight load and caches the result.
 */
class CoalescingUrlLoader(
    private val loader: suspend () -> String,
) {
    private val mutex = Mutex()
    private var cachedValue: String? = null

    suspend fun getOrLoad(): String {
        cachedValue?.let { return it }
        return mutex.withLock {
            cachedValue?.let { return it }
            loader().also { cachedValue = it }
        }
    }

    suspend fun overrideValue(value: String) {
        mutex.withLock {
            cachedValue = value
        }
    }
}

enum class ShareOutcome {
    OPENED_NATIVE_SHEET,
    COPIED_TO_CLIPBOARD,
}

interface PlatformActions {
    val deviceName: String
    val initialInviteToken: String? get() = null
    fun buildInviteUrl(token: String): String = token
    fun copyToClipboard(text: String)
    suspend fun shareLink(url: String, title: String): ShareOutcome
    fun openExternalUrl(url: String)
}

/**
 * Coordinates browser clipboard writes and Web Share API fallback so copying remains
 * reliable across secure/non-secure origins and canvas-dispatched pointer gestures.
 */
internal class BrowserClipboardCoordinator(
    private val canUseAsyncClipboard: () -> Boolean,
    private val writeAsyncClipboard: (text: String, onFailure: () -> Unit) -> Unit,
    private val copyViaExecCommand: (text: String) -> Boolean,
    private val canNativeShare: () -> Boolean,
    private val nativeShare: suspend (title: String, url: String) -> Boolean,
) {
    fun copyToClipboard(text: String) {
        val copiedSynchronously = copyViaExecCommand(text)
        if (canUseAsyncClipboard()) {
            writeAsyncClipboard(text) {
                if (!copiedSynchronously) {
                    copyViaExecCommand(text)
                }
            }
        }
    }

    suspend fun shareLink(url: String, title: String): ShareOutcome {
        if (canNativeShare()) {
            val sharedNatively = try {
                nativeShare(title, url)
            } catch (_: Throwable) {
                false
            }
            if (sharedNatively) {
                return ShareOutcome.OPENED_NATIVE_SHEET
            }
        }
        copyToClipboard(url)
        return ShareOutcome.COPIED_TO_CLIPBOARD
    }
}
