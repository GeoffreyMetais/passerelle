@file:OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)

package fr.passerelle.client.core.platform

import kotlinx.browser.window
import kotlinx.coroutines.await
import kotlin.js.Promise

@JsFun("""
    function base64UrlToUint8(b64url) {
        let padding = '='.repeat((4 - b64url.length % 4) % 4);
        let base64 = (b64url + padding).replace(/-/g, '+').replace(/_/g, '/');
        let rawData = atob(base64);
        let outputArray = new Uint8Array(rawData.length);
        for (let i = 0; i < rawData.length; ++i) {
            outputArray[i] = rawData.charCodeAt(i);
        }
        return outputArray;
    }

    function uint8ToBase64Url(u8arr) {
        let binary = '';
        let len = u8arr.byteLength;
        for (let i = 0; i < len; i++) {
            binary += String.fromCharCode(u8arr[i]);
        }
        let base64 = btoa(binary);
        return base64.replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
    }

    function stringToUtf8(str) {
        return new TextEncoder().encode(str);
    }

    function utf8ToString(buf) {
        return new TextDecoder().decode(buf);
    }

    async function webEncryptRandom(plaintext, keyB64, ivB64) {
        const u8Plain = stringToUtf8(plaintext);
        const u8Key = base64UrlToUint8(keyB64);
        const u8Iv = base64UrlToUint8(ivB64);

        const cryptoKey = await window.crypto.subtle.importKey(
            "raw",
            u8Key,
            { name: "AES-GCM", length: 256 },
            false,
            ["encrypt"]
        );

        const cipherBuf = await window.crypto.subtle.encrypt(
            { name: "AES-GCM", iv: u8Iv, tagLength: 128 },
            cryptoKey,
            u8Plain
        );

        return uint8ToBase64Url(new Uint8Array(cipherBuf));
    }

    async function webDecryptKey(cipherB64, keyB64, ivB64) {
        const u8Cipher = base64UrlToUint8(cipherB64);
        const u8Key = base64UrlToUint8(keyB64);
        const u8Iv = base64UrlToUint8(ivB64);

        const cryptoKey = await window.crypto.subtle.importKey(
            "raw",
            u8Key,
            { name: "AES-GCM", length: 256 },
            false,
            ["decrypt"]
        );

        const plainBuf = await window.crypto.subtle.decrypt(
            { name: "AES-GCM", iv: u8Iv, tagLength: 128 },
            cryptoKey,
            u8Cipher
        );

        return utf8ToString(plainBuf);
    }

    async function webEncryptPassphrase(plaintext, passphrase, saltB64, ivB64) {
        const u8Plain = stringToUtf8(plaintext);
        const u8Pass = stringToUtf8(passphrase);
        const u8Salt = base64UrlToUint8(saltB64);
        const u8Iv = base64UrlToUint8(ivB64);

        const baseKey = await window.crypto.subtle.importKey(
            "raw",
            u8Pass,
            "PBKDF2",
            false,
            ["deriveKey"]
        );

        const cryptoKey = await window.crypto.subtle.deriveKey(
            {
                name: "PBKDF2",
                salt: u8Salt,
                iterations: 100000,
                hash: "SHA-256"
            },
            baseKey,
            { name: "AES-GCM", length: 256 },
            false,
            ["encrypt"]
        );

        const cipherBuf = await window.crypto.subtle.encrypt(
            { name: "AES-GCM", iv: u8Iv, tagLength: 128 },
            cryptoKey,
            u8Plain
        );

        return uint8ToBase64Url(new Uint8Array(cipherBuf));
    }

    async function webDecryptPassphrase(cipherB64, passphrase, saltB64, ivB64) {
        const u8Cipher = base64UrlToUint8(cipherB64);
        const u8Pass = stringToUtf8(passphrase);
        const u8Salt = base64UrlToUint8(saltB64);
        const u8Iv = base64UrlToUint8(ivB64);

        const baseKey = await window.crypto.subtle.importKey(
            "raw",
            u8Pass,
            "PBKDF2",
            false,
            ["deriveKey"]
        );

        const cryptoKey = await window.crypto.subtle.deriveKey(
            {
                name: "PBKDF2",
                salt: u8Salt,
                iterations: 100000,
                hash: "SHA-256"
            },
            baseKey,
            { name: "AES-GCM", length: 256 },
            false,
            ["decrypt"]
        );

        const plainBuf = await window.crypto.subtle.decrypt(
            { name: "AES-GCM", iv: u8Iv, tagLength: 128 },
            cryptoKey,
            u8Cipher
        );

        return utf8ToString(plainBuf);
    }

    function jsRandomBytesBase64(len) {
        const arr = new Uint8Array(len);
        crypto.getRandomValues(arr);
        return uint8ToBase64Url(arr);
    }
""")
private external fun jsRandomBytesBase64(len: Int): String

@JsFun("webEncryptRandom")
private external fun jsEncryptRandom(plaintext: String, keyB64: String, ivB64: String): Promise<JsAny?>

@JsFun("webDecryptKey")
private external fun jsDecryptKey(cipherB64: String, keyB64: String, ivB64: String): Promise<JsAny?>

@JsFun("webEncryptPassphrase")
private external fun jsEncryptPassphrase(plaintext: String, passphrase: String, saltB64: String, ivB64: String): Promise<JsAny?>

@JsFun("webDecryptPassphrase")
private external fun jsDecryptPassphrase(cipherB64: String, passphrase: String, saltB64: String, ivB64: String): Promise<JsAny?>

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
