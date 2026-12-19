//! Client-side AES-256-GCM encryption compatible with `backend/templates/share.html`.

use crate::CliError;
use base64::Engine;
use base64::engine::general_purpose::URL_SAFE_NO_PAD;
use ring::aead::{AES_256_GCM, Aad, LessSafeKey, NONCE_LEN, Nonce, UnboundKey};
use ring::rand::{SecureRandom, SystemRandom};

pub const FRAGMENT_KEY_MODE: &str = "fragmentKey";
const KEY_LEN: usize = 32;

/// Encrypted text share payload ready to submit to `POST /api/v1/shares/text`.
/// The `fragment_key` MUST NEVER be sent to the server; append it as `#key=<fragment_key>`.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct EncryptedTextPayload {
    pub content: String,
    pub encryption_mode: String,
    pub encryption_iv: String,
    pub fragment_key: String,
}

/// Encrypts UTF-8 plaintext using a fresh 256-bit AES-GCM key and 96-bit nonce.
/// Outputs base64url no-pad strings matching Web Crypto decryption in `share.html`.
pub fn encrypt_fragment_key(plaintext: &str) -> Result<EncryptedTextPayload, CliError> {
    let rng = SystemRandom::new();
    let mut key_bytes = [0u8; KEY_LEN];
    let mut iv_bytes = [0u8; NONCE_LEN];
    rng.fill(&mut key_bytes)
        .map_err(|_| CliError::Crypto("Failed to generate random encryption key.".to_string()))?;
    rng.fill(&mut iv_bytes)
        .map_err(|_| CliError::Crypto("Failed to generate random encryption IV.".to_string()))?;

    let unbound = UnboundKey::new(&AES_256_GCM, &key_bytes)
        .map_err(|_| CliError::Crypto("Failed to initialize AES-256-GCM key.".to_string()))?;
    let key = LessSafeKey::new(unbound);
    let nonce = Nonce::assume_unique_for_key(iv_bytes);

    let mut buffer = plaintext.as_bytes().to_vec();
    key.seal_in_place_append_tag(nonce, Aad::empty(), &mut buffer)
        .map_err(|_| CliError::Crypto("AES-256-GCM encryption failed.".to_string()))?;

    Ok(EncryptedTextPayload {
        content: URL_SAFE_NO_PAD.encode(buffer),
        encryption_mode: FRAGMENT_KEY_MODE.to_string(),
        encryption_iv: URL_SAFE_NO_PAD.encode(iv_bytes),
        fragment_key: URL_SAFE_NO_PAD.encode(key_bytes),
    })
}

/// Decrypts a `fragmentKey` AES-256-GCM payload encoded with base64url (no padding).
pub fn decrypt_fragment_key(
    content_b64: &str,
    iv_b64: &str,
    key_b64: &str,
) -> Result<String, CliError> {
    let key_bytes = URL_SAFE_NO_PAD
        .decode(key_b64)
        .map_err(|e| CliError::Crypto(format!("Invalid key encoding: {e}")))?;
    let iv_bytes = URL_SAFE_NO_PAD
        .decode(iv_b64)
        .map_err(|e| CliError::Crypto(format!("Invalid IV encoding: {e}")))?;
    let mut cipher_bytes = URL_SAFE_NO_PAD
        .decode(content_b64)
        .map_err(|e| CliError::Crypto(format!("Invalid ciphertext encoding: {e}")))?;

    let iv_arr: [u8; NONCE_LEN] = iv_bytes
        .try_into()
        .map_err(|_| CliError::Crypto("Encryption IV must be exactly 12 bytes.".to_string()))?;
    if key_bytes.len() != KEY_LEN {
        return Err(CliError::Crypto(
            "Encryption key must be exactly 32 bytes.".to_string(),
        ));
    }

    let unbound = UnboundKey::new(&AES_256_GCM, &key_bytes)
        .map_err(|_| CliError::Crypto("Failed to initialize AES-256-GCM key.".to_string()))?;
    let key = LessSafeKey::new(unbound);
    let nonce = Nonce::assume_unique_for_key(iv_arr);

    let plaintext = key
        .open_in_place(nonce, Aad::empty(), &mut cipher_bytes)
        .map_err(|_| CliError::Crypto("AES-256-GCM decryption failed.".to_string()))?;

    String::from_utf8(plaintext.to_vec())
        .map_err(|e| CliError::Crypto(format!("Decrypted payload is not valid UTF-8: {e}")))
}

/// Appends `#key=<fragment_key>` to a public share URL, replacing any existing fragment.
pub fn append_fragment_key(public_url: &str, fragment_key: &str) -> String {
    let base = public_url.split('#').next().unwrap_or(public_url);
    format!("{base}#key={fragment_key}")
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn encrypts_and_roundtrips_matching_web_crypto_format() {
        let secret = "Top secret token: αβγ 🚀";
        let payload = match encrypt_fragment_key(secret) {
            Ok(p) => p,
            Err(e) => panic!("encryption failed: {e}"),
        };

        assert_eq!(payload.encryption_mode, "fragmentKey");
        assert!(!payload.content.contains(secret));
        assert!(!payload.content.contains('='));
        assert!(!payload.encryption_iv.contains('='));
        assert!(!payload.fragment_key.contains('='));

        let key_bytes = match URL_SAFE_NO_PAD.decode(&payload.fragment_key) {
            Ok(b) => b,
            Err(e) => panic!("invalid key base64url: {e}"),
        };
        let iv_bytes = match URL_SAFE_NO_PAD.decode(&payload.encryption_iv) {
            Ok(b) => b,
            Err(e) => panic!("invalid iv base64url: {e}"),
        };
        let cipher_bytes = match URL_SAFE_NO_PAD.decode(&payload.content) {
            Ok(b) => b,
            Err(e) => panic!("invalid content base64url: {e}"),
        };

        assert_eq!(key_bytes.len(), 32);
        assert_eq!(iv_bytes.len(), 12);
        assert_eq!(cipher_bytes.len(), secret.len() + 16);

        let recovered = decrypt_fragment_key(
            &payload.content,
            &payload.encryption_iv,
            &payload.fragment_key,
        );
        assert_eq!(recovered.ok().as_deref(), Some(secret));
    }

    #[test]
    fn rejects_wrong_key_and_tampered_ciphertext() {
        let payload = match encrypt_fragment_key("sensitive payload") {
            Ok(p) => p,
            Err(e) => panic!("encryption failed: {e}"),
        };
        let wrong_key = URL_SAFE_NO_PAD.encode([7u8; 32]);
        assert!(
            decrypt_fragment_key(&payload.content, &payload.encryption_iv, &wrong_key).is_err()
        );

        let mut cipher_bytes = match URL_SAFE_NO_PAD.decode(&payload.content) {
            Ok(b) => b,
            Err(e) => panic!("invalid base64url: {e}"),
        };
        cipher_bytes[0] ^= 0xFF;
        let tampered = URL_SAFE_NO_PAD.encode(cipher_bytes);
        assert!(
            decrypt_fragment_key(&tampered, &payload.encryption_iv, &payload.fragment_key).is_err()
        );
    }

    #[test]
    fn appends_fragment_key_to_url() {
        assert_eq!(
            append_fragment_key("https://s.example.com/abc", "xyz123"),
            "https://s.example.com/abc#key=xyz123"
        );
        assert_eq!(
            append_fragment_key("https://s.example.com/abc#old", "xyz123"),
            "https://s.example.com/abc#key=xyz123"
        );
    }
}
