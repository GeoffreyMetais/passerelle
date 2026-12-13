package fr.passerelle.client.core.platform

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.await
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonElement
import kotlin.js.Promise

@JsFun("""
() => {
    try {
        return typeof window !== 'undefined'
            && window.isSecureContext === true
            && typeof PublicKeyCredential !== 'undefined'
            && !!navigator.credentials;
    } catch (_) {
        return false;
    }
}
""")
private external fun jsIsWebAuthnSupported(): Boolean

@JsFun("""
async (optionsJson) => {
    const b64ToU8 = (s) => {
        const pad = '='.repeat((4 - s.length % 4) % 4);
        const raw = atob((s + pad).replace(/-/g, '+').replace(/_/g, '/'));
        const out = new Uint8Array(raw.length);
        for (let i = 0; i < raw.length; i++) out[i] = raw.charCodeAt(i);
        return out;
    };
    const u8ToB64 = (buf) => {
        const arr = new Uint8Array(buf);
        let binary = '';
        for (let i = 0; i < arr.byteLength; i++) binary += String.fromCharCode(arr[i]);
        return btoa(binary).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
    };
    try {
        const opts = JSON.parse(optionsJson);
        const publicKey = {
            challenge: b64ToU8(opts.challenge),
            rp: {
                name: opts.rp.name,
                id: opts.rp.id
            },
            user: {
                id: b64ToU8(opts.user.id),
                name: opts.user.name,
                displayName: opts.user.displayName
            },
            pubKeyCredParams: opts.pubKeyCredParams,
            timeout: opts.timeout,
            attestation: opts.attestation,
            authenticatorSelection: opts.authenticatorSelection
        };
        if (Array.isArray(opts.excludeCredentials) && opts.excludeCredentials.length > 0) {
            publicKey.excludeCredentials = opts.excludeCredentials.map((c) => {
                const item = { type: c.type, id: b64ToU8(c.id) };
                if (Array.isArray(c.transports) && c.transports.length > 0) {
                    item.transports = c.transports;
                }
                return item;
            });
        }
        const cred = await navigator.credentials.create({ publicKey });
        if (!cred) {
            return JSON.stringify({
                ok: false,
                errorName: 'NotAllowedError',
                message: 'No credential was returned by the browser'
            });
        }
        const transports = typeof cred.response.getTransports === 'function'
            ? (cred.response.getTransports() || [])
            : [];
        return JSON.stringify({
            ok: true,
            data: {
                credentialId: u8ToB64(cred.rawId),
                clientDataJson: u8ToB64(cred.response.clientDataJSON),
                attestationObject: u8ToB64(cred.response.attestationObject),
                transports: Array.from(transports)
            }
        });
    } catch (e) {
        return JSON.stringify({
            ok: false,
            errorName: (e && e.name) ? String(e.name) : 'Error',
            message: (e && e.message) ? String(e.message) : String(e)
        });
    }
}
""")
private external fun jsCreateWebAuthnCredential(optionsJson: String): Promise<JsString>

@JsFun("""
async (optionsJson) => {
    const b64ToU8 = (s) => {
        const pad = '='.repeat((4 - s.length % 4) % 4);
        const raw = atob((s + pad).replace(/-/g, '+').replace(/_/g, '/'));
        const out = new Uint8Array(raw.length);
        for (let i = 0; i < raw.length; i++) out[i] = raw.charCodeAt(i);
        return out;
    };
    const u8ToB64 = (buf) => {
        const arr = new Uint8Array(buf);
        let binary = '';
        for (let i = 0; i < arr.byteLength; i++) binary += String.fromCharCode(arr[i]);
        return btoa(binary).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
    };
    try {
        const opts = JSON.parse(optionsJson);
        const publicKey = {
            challenge: b64ToU8(opts.challenge),
            rpId: opts.rpId,
            timeout: opts.timeout,
            userVerification: opts.userVerification
        };
        if (Array.isArray(opts.allowCredentials) && opts.allowCredentials.length > 0) {
            publicKey.allowCredentials = opts.allowCredentials.map((c) => {
                const item = { type: c.type, id: b64ToU8(c.id) };
                if (Array.isArray(c.transports) && c.transports.length > 0) {
                    item.transports = c.transports;
                }
                return item;
            });
        }
        const cred = await navigator.credentials.get({ publicKey });
        if (!cred) {
            return JSON.stringify({
                ok: false,
                errorName: 'NotAllowedError',
                message: 'No credential assertion was returned by the browser'
            });
        }
        return JSON.stringify({
            ok: true,
            data: {
                credentialId: u8ToB64(cred.rawId),
                clientDataJson: u8ToB64(cred.response.clientDataJSON),
                authenticatorData: u8ToB64(cred.response.authenticatorData),
                signature: u8ToB64(cred.response.signature)
            }
        });
    } catch (e) {
        return JSON.stringify({
            ok: false,
            errorName: (e && e.name) ? String(e.name) : 'Error',
            message: (e && e.message) ? String(e.message) : String(e)
        });
    }
}
""")
private external fun jsGetWebAuthnAssertion(optionsJson: String): Promise<JsString>

@Serializable
private data class WebAuthnBridgeEnvelope(
    val ok: Boolean,
    val data: JsonElement? = null,
    val errorName: String? = null,
    val message: String? = null,
)

private class WebSecurityKeyProvider : SecurityKeyProvider {
    override val isSupported: Boolean
        get() = runCatching { jsIsWebAuthnSupported() }.getOrDefault(false)

    override suspend fun createCredential(
        options: WebAuthnCreationOptions,
    ): Result<WebAuthnRegistrationResult> {
        if (!isSupported) {
            return Result.failure(
                SecurityKeyException(
                    code = SecurityKeyErrorCode.UNSUPPORTED,
                    message = "Security keys require HTTPS and a WebAuthn-compatible browser",
                ),
            )
        }
        return invokeBridge(
            call = { jsCreateWebAuthnCredential(WebAuthnJson.encodeToString(options)).await<JsString>().toString() },
            parseData = { raw -> parseRegistrationResultJson(raw) },
        )
    }

    override suspend fun getAssertion(
        options: WebAuthnRequestOptions,
    ): Result<WebAuthnAssertionResult> {
        if (!isSupported) {
            return Result.failure(
                SecurityKeyException(
                    code = SecurityKeyErrorCode.UNSUPPORTED,
                    message = "Security keys require HTTPS and a WebAuthn-compatible browser",
                ),
            )
        }
        return invokeBridge(
            call = { jsGetWebAuthnAssertion(WebAuthnJson.encodeToString(options)).await<JsString>().toString() },
            parseData = { raw -> parseAssertionResultJson(raw) },
        )
    }

    private inline fun <T> invokeBridge(
        call: () -> String,
        parseData: (String) -> T,
    ): Result<T> {
        return try {
            val rawEnvelope = call()
            val envelope = WebAuthnJson.decodeFromString<WebAuthnBridgeEnvelope>(rawEnvelope)
            if (envelope.ok && envelope.data != null) {
                Result.success(parseData(envelope.data.toString()))
            } else {
                Result.failure(mapWebAuthnErrorName(envelope.errorName, envelope.message))
            }
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            Result.failure(
                SecurityKeyException(
                    code = SecurityKeyErrorCode.FAILED,
                    message = t.message?.takeIf { it.isNotBlank() } ?: "WebAuthn operation failed",
                ),
            )
        }
    }
}

actual fun createSecurityKeyProvider(): SecurityKeyProvider = WebSecurityKeyProvider()
