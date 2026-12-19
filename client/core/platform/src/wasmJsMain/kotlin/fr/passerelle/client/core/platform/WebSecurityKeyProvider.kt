package fr.passerelle.client.core.platform

import fr.passerelle.client.core.domain.error.SecurityKeyErrorCode
import fr.passerelle.client.core.domain.error.SecurityKeyException
import fr.passerelle.client.core.domain.model.WebAuthnAssertionChallenge
import fr.passerelle.client.core.domain.model.WebAuthnCreationChallenge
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
async (operation, optionsJson) => {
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
    const failure = (errorName, message) => JSON.stringify({ ok: false, errorName, message });
    const toDescriptor = (c) => {
        const item = { type: c.type, id: b64ToU8(c.id) };
        if (Array.isArray(c.transports) && c.transports.length > 0) {
            item.transports = c.transports;
        }
        return item;
    };
    try {
        const opts = JSON.parse(optionsJson);
        const creating = operation === 'create';
        const publicKey = creating ? {
            challenge: b64ToU8(opts.challenge),
            rp: { name: opts.rp.name, id: opts.rp.id },
            user: {
                id: b64ToU8(opts.user.id),
                name: opts.user.name,
                displayName: opts.user.displayName
            },
            pubKeyCredParams: opts.pubKeyCredParams,
            timeout: opts.timeout,
            attestation: opts.attestation,
            authenticatorSelection: opts.authenticatorSelection
        } : {
            challenge: b64ToU8(opts.challenge),
            rpId: opts.rpId,
            timeout: opts.timeout,
            userVerification: opts.userVerification
        };
        const credentialsKey = creating ? 'excludeCredentials' : 'allowCredentials';
        const descriptors = opts[credentialsKey];
        if (Array.isArray(descriptors) && descriptors.length > 0) {
            publicKey[credentialsKey] = descriptors.map(toDescriptor);
        }
        const cred = creating
            ? await navigator.credentials.create({ publicKey })
            : await navigator.credentials.get({ publicKey });
        if (!cred) {
            return failure(
                'NotAllowedError',
                creating
                    ? 'No credential was returned by the browser'
                    : 'No credential assertion was returned by the browser'
            );
        }
        if (!creating) {
            return JSON.stringify({
                ok: true,
                data: {
                    credentialId: u8ToB64(cred.rawId),
                    clientDataJson: u8ToB64(cred.response.clientDataJSON),
                    authenticatorData: u8ToB64(cred.response.authenticatorData),
                    signature: u8ToB64(cred.response.signature)
                }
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
        return failure(
            (e && e.name) ? String(e.name) : 'Error',
            (e && e.message) ? String(e.message) : String(e)
        );
    }
}
""")
private external fun jsWebAuthnOperation(operation: String, optionsJson: String): Promise<JsString>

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
        challenge: WebAuthnCreationChallenge,
    ): Result<WebAuthnRegistrationResult> = invokeBridge("create", challenge.toCreationOptions())

    override suspend fun getAssertion(
        challenge: WebAuthnAssertionChallenge,
    ): Result<WebAuthnAssertionResult> = invokeBridge("get", challenge.toRequestOptions())

    private suspend inline fun <reified O, reified T> invokeBridge(
        operation: String,
        options: O,
    ): Result<T> {
        if (!isSupported) {
            return Result.failure(
                SecurityKeyException(
                    code = SecurityKeyErrorCode.UNSUPPORTED,
                    message = "Security keys require HTTPS and a WebAuthn-compatible browser",
                ),
            )
        }
        return try {
            val rawEnvelope = jsWebAuthnOperation(
                operation,
                WebAuthnJson.encodeToString(options),
            ).await<JsString>().toString()
            val envelope = WebAuthnJson.decodeFromString<WebAuthnBridgeEnvelope>(rawEnvelope)
            if (envelope.ok && envelope.data != null) {
                Result.success(WebAuthnJson.decodeFromString<T>(envelope.data.toString()))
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
