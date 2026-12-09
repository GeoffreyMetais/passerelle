package fr.passerelle.client.core.platform

import kotlinx.coroutines.flow.StateFlow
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
