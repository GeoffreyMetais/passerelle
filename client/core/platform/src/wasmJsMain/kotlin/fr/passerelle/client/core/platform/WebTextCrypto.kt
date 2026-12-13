@file:OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)

package fr.passerelle.client.core.platform

import kotlinx.coroutines.await
import kotlin.js.Promise

@JsFun("""
(len) => {
    const arr = new Uint8Array(len);
    crypto.getRandomValues(arr);
    let binary = '';
    for (let i = 0; i < arr.byteLength; i++) {
        binary += String.fromCharCode(arr[i]);
    }
    return btoa(binary).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}
""")
private external fun jsRandomBytesBase64(len: Int): String

@JsFun("""
async (plaintext, keyB64, ivB64) => {
    const b64ToU8 = (s) => {
        const pad = '='.repeat((4 - s.length % 4) % 4);
        const raw = atob((s + pad).replace(/-/g, '+').replace(/_/g, '/'));
        const out = new Uint8Array(raw.length);
        for (let i = 0; i < raw.length; i++) out[i] = raw.charCodeAt(i);
        return out;
    };
    const u8ToB64 = (arr) => {
        let binary = '';
        for (let i = 0; i < arr.byteLength; i++) binary += String.fromCharCode(arr[i]);
        return btoa(binary).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
    };
    const cryptoKey = await window.crypto.subtle.importKey(
        'raw',
        b64ToU8(keyB64),
        { name: 'AES-GCM', length: 256 },
        false,
        ['encrypt']
    );
    const cipherBuf = await window.crypto.subtle.encrypt(
        { name: 'AES-GCM', iv: b64ToU8(ivB64), tagLength: 128 },
        cryptoKey,
        new TextEncoder().encode(plaintext)
    );
    return u8ToB64(new Uint8Array(cipherBuf));
}
""")
private external fun jsEncryptRandom(plaintext: String, keyB64: String, ivB64: String): Promise<JsString>

@JsFun("""
async (cipherB64, keyB64, ivB64) => {
    const b64ToU8 = (s) => {
        const pad = '='.repeat((4 - s.length % 4) % 4);
        const raw = atob((s + pad).replace(/-/g, '+').replace(/_/g, '/'));
        const out = new Uint8Array(raw.length);
        for (let i = 0; i < raw.length; i++) out[i] = raw.charCodeAt(i);
        return out;
    };
    const cryptoKey = await window.crypto.subtle.importKey(
        'raw',
        b64ToU8(keyB64),
        { name: 'AES-GCM', length: 256 },
        false,
        ['decrypt']
    );
    const plainBuf = await window.crypto.subtle.decrypt(
        { name: 'AES-GCM', iv: b64ToU8(ivB64), tagLength: 128 },
        cryptoKey,
        b64ToU8(cipherB64)
    );
    return new TextDecoder().decode(plainBuf);
}
""")
private external fun jsDecryptKey(cipherB64: String, keyB64: String, ivB64: String): Promise<JsString>

@JsFun("""
async (plaintext, passphrase, saltB64, ivB64) => {
    const b64ToU8 = (s) => {
        const pad = '='.repeat((4 - s.length % 4) % 4);
        const raw = atob((s + pad).replace(/-/g, '+').replace(/_/g, '/'));
        const out = new Uint8Array(raw.length);
        for (let i = 0; i < raw.length; i++) out[i] = raw.charCodeAt(i);
        return out;
    };
    const u8ToB64 = (arr) => {
        let binary = '';
        for (let i = 0; i < arr.byteLength; i++) binary += String.fromCharCode(arr[i]);
        return btoa(binary).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
    };
    const baseKey = await window.crypto.subtle.importKey(
        'raw',
        new TextEncoder().encode(passphrase),
        'PBKDF2',
        false,
        ['deriveKey']
    );
    const cryptoKey = await window.crypto.subtle.deriveKey(
        { name: 'PBKDF2', salt: b64ToU8(saltB64), iterations: 100000, hash: 'SHA-256' },
        baseKey,
        { name: 'AES-GCM', length: 256 },
        false,
        ['encrypt']
    );
    const cipherBuf = await window.crypto.subtle.encrypt(
        { name: 'AES-GCM', iv: b64ToU8(ivB64), tagLength: 128 },
        cryptoKey,
        new TextEncoder().encode(plaintext)
    );
    return u8ToB64(new Uint8Array(cipherBuf));
}
""")
private external fun jsEncryptPassphrase(
    plaintext: String,
    passphrase: String,
    saltB64: String,
    ivB64: String,
): Promise<JsString>

@JsFun("""
async (cipherB64, passphrase, saltB64, ivB64) => {
    const b64ToU8 = (s) => {
        const pad = '='.repeat((4 - s.length % 4) % 4);
        const raw = atob((s + pad).replace(/-/g, '+').replace(/_/g, '/'));
        const out = new Uint8Array(raw.length);
        for (let i = 0; i < raw.length; i++) out[i] = raw.charCodeAt(i);
        return out;
    };
    const baseKey = await window.crypto.subtle.importKey(
        'raw',
        new TextEncoder().encode(passphrase),
        'PBKDF2',
        false,
        ['deriveKey']
    );
    const cryptoKey = await window.crypto.subtle.deriveKey(
        { name: 'PBKDF2', salt: b64ToU8(saltB64), iterations: 100000, hash: 'SHA-256' },
        baseKey,
        { name: 'AES-GCM', length: 256 },
        false,
        ['decrypt']
    );
    const plainBuf = await window.crypto.subtle.decrypt(
        { name: 'AES-GCM', iv: b64ToU8(ivB64), tagLength: 128 },
        cryptoKey,
        b64ToU8(cipherB64)
    );
    return new TextDecoder().decode(plainBuf);
}
""")
private external fun jsDecryptPassphrase(
    cipherB64: String,
    passphrase: String,
    saltB64: String,
    ivB64: String,
): Promise<JsString>

actual class TextCryptoProvider actual constructor() {
    actual suspend fun encryptWithRandomKey(plaintext: String): EncryptedPayload {
        val keyB64 = jsRandomBytesBase64(32)
        val ivB64 = jsRandomBytesBase64(12)
        val ciphertextB64 = jsEncryptRandom(plaintext, keyB64, ivB64).await<JsString>().toString()

        return EncryptedPayload(
            ciphertextBase64Url = ciphertextB64,
            ivBase64Url = ivB64,
            keyBase64Url = keyB64,
            saltBase64Url = null,
        )
    }

    actual suspend fun encryptWithPassphrase(plaintext: String, passphrase: String): EncryptedPayload {
        val saltB64 = jsRandomBytesBase64(16)
        val ivB64 = jsRandomBytesBase64(12)
        val ciphertextB64 = jsEncryptPassphrase(plaintext, passphrase, saltB64, ivB64).await<JsString>().toString()

        return EncryptedPayload(
            ciphertextBase64Url = ciphertextB64,
            ivBase64Url = ivB64,
            keyBase64Url = null,
            saltBase64Url = saltB64,
        )
    }

    actual suspend fun decryptWithKey(
        ciphertextBase64Url: String,
        ivBase64Url: String,
        keyBase64Url: String,
    ): String {
        return jsDecryptKey(ciphertextBase64Url, keyBase64Url, ivBase64Url).await<JsString>().toString()
    }

    actual suspend fun decryptWithPassphrase(
        ciphertextBase64Url: String,
        ivBase64Url: String,
        saltBase64Url: String,
        passphrase: String,
    ): String {
        return jsDecryptPassphrase(ciphertextBase64Url, passphrase, saltBase64Url, ivBase64Url).await<JsString>().toString()
    }
}
