package fr.passerelle.client.core.platform

import kotlinx.browser.window
import kotlinx.coroutines.await
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.w3c.fetch.Response
import kotlin.js.Promise

private const val KEY_SERVER_URL = "passerelle_server_url"
private const val KEY_ACCESS_TOKEN = "passerelle_access_token"
private const val KEY_REFRESH_TOKEN = "passerelle_refresh_token"
private const val KEY_PUBLIC_BASE_URL = "passerelle_public_base_url"
private const val DEFAULT_LOCAL_API_URL = "http://localhost:8080"

@Serializable
private data class WebConfigJson(
    val apiBaseUrl: String? = null,
)

class WebSessionStore : SessionStore {
    private val _session = MutableStateFlow(readStored())
    override val session: StateFlow<StoredSession?> = _session.asStateFlow()

    override fun current(): StoredSession? = _session.value

    override fun save(session: StoredSession) {
        window.localStorage.setItem(KEY_ACCESS_TOKEN, session.accessToken)
        window.localStorage.setItem(KEY_REFRESH_TOKEN, session.refreshToken)
        window.localStorage.setItem(KEY_PUBLIC_BASE_URL, session.publicBaseUrl)
        _session.value = session
    }

    override fun clear() {
        window.localStorage.removeItem(KEY_ACCESS_TOKEN)
        window.localStorage.removeItem(KEY_REFRESH_TOKEN)
        window.localStorage.removeItem(KEY_PUBLIC_BASE_URL)
        _session.value = null
    }

    private fun readStored(): StoredSession? {
        val access = window.localStorage.getItem(KEY_ACCESS_TOKEN) ?: return null
        val refresh = window.localStorage.getItem(KEY_REFRESH_TOKEN) ?: return null
        val publicBaseUrl = window.localStorage.getItem(KEY_PUBLIC_BASE_URL) ?: ""
        return StoredSession(accessToken = access, refreshToken = refresh, publicBaseUrl = publicBaseUrl)
    }
}

@JsFun("() => { const p = window.__passerelleConfigPromise; window.__passerelleConfigPromise = null; return p || null; }")
private external fun takePreloadedConfigPromise(): Promise<JsString?>?

class WebServerUrlProvider : ServerUrlProvider {
    private val json = Json { ignoreUnknownKeys = true }
    private var configLoadedFromFile: Boolean = false
    private val urlLoader = CoalescingUrlLoader { resolveServerUrl() }

    override val isServerUrlConfigurable: Boolean
        get() = !configLoadedFromFile

    override suspend fun getServerUrl(): String = urlLoader.getOrLoad()

    override suspend fun setServerUrl(url: String) {
        val normalized = url.trim().trimEnd('/')
        if (normalized.isNotEmpty()) {
            urlLoader.overrideValue(normalized)
            window.localStorage.setItem(KEY_SERVER_URL, normalized)
        }
    }

    private suspend fun resolveServerUrl(): String {
        val fromConfig = fetchConfigJson()
        if (fromConfig != null) {
            configLoadedFromFile = true
            return fromConfig
        }

        val stored = window.localStorage.getItem(KEY_SERVER_URL)?.trim()?.trimEnd('/')
        if (!stored.isNullOrEmpty()) {
            return stored
        }

        return DEFAULT_LOCAL_API_URL
    }

    private suspend fun fetchConfigJson(): String? {
        return try {
            val preloaded = takePreloadedConfigPromise()
            val body: String = if (preloaded != null) {
                preloaded.await<JsString?>()?.toString() ?: return null
            } else {
                val response = window.fetch("./config.json").await<Response>()
                if (!response.ok) return null
                response.text().await<JsString>().toString()
            }
            val parsed = json.decodeFromString<WebConfigJson>(body)
            parsed.apiBaseUrl?.trim()?.trimEnd('/')?.takeIf { it.isNotEmpty() }
        } catch (_: Throwable) {
            null
        }
    }
}

class WebLocalKeyValueStore : LocalKeyValueStore {
    override fun getString(key: String): String? =
        runCatching { window.localStorage.getItem(key) }.getOrNull()

    override fun putString(key: String, value: String) {
        runCatching { window.localStorage.setItem(key, value) }
    }

    override fun remove(key: String) {
        runCatching { window.localStorage.removeItem(key) }
    }
}

@JsFun("() => typeof navigator !== 'undefined' && typeof navigator.share === 'function'")
private external fun jsCanNativeShare(): Boolean

@JsFun("(title, url) => { if (typeof navigator !== 'undefined' && typeof navigator.share === 'function') { return navigator.share({ title: title, url: url }).then(() => true).catch(() => false); } return Promise.resolve(false); }")
private external fun jsNavigatorShare(title: String, url: String): Promise<JsBoolean>

@JsFun("() => typeof window !== 'undefined' && window.isSecureContext === true && typeof navigator !== 'undefined' && !!navigator.clipboard && typeof navigator.clipboard.writeText === 'function'")
private external fun jsCanUseAsyncClipboard(): Boolean

@JsFun("(text, onFailure) => { try { navigator.clipboard.writeText(text).catch(() => { onFailure(); }); } catch (_) { onFailure(); } }")
private external fun jsWriteAsyncClipboard(text: String, onFailure: () -> Unit)

@JsFun("""
    (text) => {
        try {
            if (typeof document === 'undefined' || !document.body) return false;
            const activeEl = document.activeElement;
            const textarea = document.createElement('textarea');
            textarea.value = text;
            textarea.setAttribute('readonly', '');
            textarea.setAttribute('aria-hidden', 'true');
            textarea.inputMode = 'none';
            textarea.style.position = 'fixed';
            textarea.style.top = '0';
            textarea.style.left = '-9999px';
            textarea.style.opacity = '0';
            textarea.style.fontSize = '16px';
            textarea.style.pointerEvents = 'none';
            document.body.appendChild(textarea);
            textarea.focus({ preventScroll: true });
            textarea.select();
            textarea.setSelectionRange(0, text.length);
            const copied = document.execCommand('copy');
            document.body.removeChild(textarea);
            if (activeEl && typeof activeEl.focus === 'function') {
                activeEl.focus({ preventScroll: true });
            }
            return Boolean(copied);
        } catch (_) {
            return false;
        }
    }
""")
private external fun jsCopyViaExecCommand(text: String): Boolean

@JsFun("() => { try { const params = new URLSearchParams(window.location.search); return params.get('invite') || null; } catch (_) { return null; } }")
private external fun jsReadInviteQueryParam(): JsString?

@JsFun("(token) => { const base = window.location.origin + window.location.pathname; return base + '?invite=' + encodeURIComponent(token); }")
private external fun jsBuildInviteUrl(token: String): JsString

class WebPlatformActions : PlatformActions {
    private val clipboardCoordinator = BrowserClipboardCoordinator(
        canUseAsyncClipboard = ::jsCanUseAsyncClipboard,
        writeAsyncClipboard = ::jsWriteAsyncClipboard,
        copyViaExecCommand = ::jsCopyViaExecCommand,
        canNativeShare = ::jsCanNativeShare,
        nativeShare = { title, url ->
            jsNavigatorShare(title, url).await<JsBoolean>().toBoolean()
        },
    )

    override val deviceName: String = "PWA Web"

    override val initialInviteToken: String?
        get() = runCatching { jsReadInviteQueryParam()?.toString()?.trim()?.takeIf { it.isNotEmpty() } }.getOrNull()

    override fun buildInviteUrl(token: String): String =
        runCatching { jsBuildInviteUrl(token).toString() }.getOrDefault(token)

    override fun copyToClipboard(text: String) {
        clipboardCoordinator.copyToClipboard(text)
    }

    override suspend fun shareLink(url: String, title: String): ShareOutcome =
        clipboardCoordinator.shareLink(url = url, title = title)

    override fun openExternalUrl(url: String) {
        window.open(url, "_blank")
    }
}
