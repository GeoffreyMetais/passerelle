use crate::domain::errors::DomainError;
use base64::Engine;
use base64::engine::general_purpose::URL_SAFE_NO_PAD;
use qrcode::QrCode;
use qrcode::render::svg;
use rand::RngCore;
use ring::aead::{AES_256_GCM, Aad, LessSafeKey, Nonce, UnboundKey};
use ring::digest;
use ring::hmac;
use uuid::Uuid;

pub const TOTP_PERIOD_SECONDS: i64 = 30;
pub const TOTP_DIGITS: u32 = 6;
pub const RECOVERY_CODE_COUNT: usize = 8;

const BASE32_ALPHABET: &[u8; 32] = b"ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
const RECOVERY_ALPHABET: &[u8; 32] = b"ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

#[derive(Clone)]
pub struct TotpService {
    aes_key: [u8; 32],
    hmac_key: [u8; 32],
    issuer: String,
}

impl TotpService {
    pub fn new(master_secret: &[u8], issuer: impl Into<String>) -> Self {
        let aes_key = derive_subkey(b"passerelle:totp-secret-key:v1:", master_secret);
        let hmac_key = derive_subkey(b"passerelle:recovery-code-key:v1:", master_secret);
        Self {
            aes_key,
            hmac_key,
            issuer: issuer.into(),
        }
    }

    pub fn generate_secret(&self) -> Result<(String, String), DomainError> {
        let mut raw = [0u8; 20];
        rand::thread_rng().fill_bytes(&mut raw);
        let b32 = base32_encode(&raw);
        let encrypted = self.encrypt_secret(&raw)?;
        Ok((b32, encrypted))
    }

    pub fn encrypt_secret(&self, raw_secret: &[u8]) -> Result<String, DomainError> {
        let unbound = UnboundKey::new(&AES_256_GCM, &self.aes_key)
            .map_err(|_| DomainError::Internal("Failed to initialize AES-256-GCM key".into()))?;
        let key = LessSafeKey::new(unbound);

        let mut nonce_bytes = [0u8; 12];
        rand::thread_rng().fill_bytes(&mut nonce_bytes);
        let nonce = Nonce::assume_unique_for_key(nonce_bytes);

        let mut in_out = raw_secret.to_vec();
        key.seal_in_place_append_tag(nonce, Aad::empty(), &mut in_out)
            .map_err(|_| DomainError::Internal("Failed to encrypt TOTP secret".into()))?;

        Ok(format!(
            "{}.{}",
            URL_SAFE_NO_PAD.encode(nonce_bytes),
            URL_SAFE_NO_PAD.encode(in_out)
        ))
    }

    pub fn decrypt_secret(&self, encrypted: &str) -> Result<Vec<u8>, DomainError> {
        let (nonce_b64, ct_b64) = encrypted
            .split_once('.')
            .ok_or_else(|| DomainError::Internal("Malformed encrypted TOTP secret".into()))?;
        let nonce_vec = URL_SAFE_NO_PAD
            .decode(nonce_b64)
            .map_err(|_| DomainError::Internal("Invalid TOTP nonce encoding".into()))?;
        let nonce_bytes: [u8; 12] = nonce_vec
            .try_into()
            .map_err(|_| DomainError::Internal("Invalid TOTP nonce length".into()))?;
        let mut ct = URL_SAFE_NO_PAD
            .decode(ct_b64)
            .map_err(|_| DomainError::Internal("Invalid TOTP ciphertext encoding".into()))?;

        let unbound = UnboundKey::new(&AES_256_GCM, &self.aes_key)
            .map_err(|_| DomainError::Internal("Failed to initialize AES-256-GCM key".into()))?;
        let key = LessSafeKey::new(unbound);
        let nonce = Nonce::assume_unique_for_key(nonce_bytes);

        let plaintext = key
            .open_in_place(nonce, Aad::empty(), &mut ct)
            .map_err(|_| DomainError::Internal("Failed to decrypt TOTP secret".into()))?;
        Ok(plaintext.to_vec())
    }

    pub fn build_otpauth_uri(&self, username: &str, base32_secret: &str) -> String {
        let issuer_enc = urlencoding::encode(&self.issuer);
        let user_enc = urlencoding::encode(username);
        format!(
            "otpauth://totp/{issuer_enc}:{user_enc}?secret={base32_secret}&issuer={issuer_enc}&algorithm=SHA1&digits={TOTP_DIGITS}&period={TOTP_PERIOD_SECONDS}"
        )
    }

    pub fn render_qr_svg(&self, otpauth_uri: &str) -> Result<String, DomainError> {
        let code = QrCode::new(otpauth_uri.as_bytes())
            .map_err(|e| DomainError::Internal(format!("QR code generation failed: {e}")))?;
        let svg_str = code
            .render::<svg::Color>()
            .min_dimensions(200, 200)
            .dark_color(svg::Color("#000000"))
            .light_color(svg::Color("#ffffff"))
            .build();
        Ok(svg_str)
    }

    pub fn verify_code(
        &self,
        encrypted_secret: &str,
        code: &str,
        unix_timestamp: i64,
        last_used_step: Option<i64>,
    ) -> Result<Option<i64>, DomainError> {
        let normalized: String = code.chars().filter(|c| !c.is_whitespace()).collect();
        if normalized.len() != TOTP_DIGITS as usize
            || !normalized.bytes().all(|b| b.is_ascii_digit())
        {
            return Ok(None);
        }

        let raw_secret = self.decrypt_secret(encrypted_secret)?;
        let current_step = unix_timestamp.div_euclid(TOTP_PERIOD_SECONDS);

        for offset in [-1i64, 0, 1] {
            let candidate_step = current_step + offset;
            if candidate_step < 0 {
                continue;
            }
            if last_used_step.is_some_and(|last| candidate_step <= last) {
                continue;
            }
            let expected = compute_hotp(&raw_secret, candidate_step as u64)?;
            if constant_time_eq(expected.as_bytes(), normalized.as_bytes()) {
                return Ok(Some(candidate_step));
            }
        }

        Ok(None)
    }

    pub fn generate_recovery_codes(&self, user_id: Uuid, count: usize) -> Vec<(String, String)> {
        let mut rng = rand::thread_rng();
        let mut out = Vec::with_capacity(count);
        let mut buf = [0u8; 10];
        for _ in 0..count {
            rng.fill_bytes(&mut buf);
            let mut plain = String::with_capacity(11);
            for (i, b) in buf.iter().enumerate() {
                if i == 5 {
                    plain.push('-');
                }
                plain.push(RECOVERY_ALPHABET[(b & 0x1F) as usize] as char);
            }
            let hash = self.hash_recovery_code(user_id, &plain);
            out.push((plain, hash));
        }
        out
    }

    pub fn hash_recovery_code(&self, user_id: Uuid, raw_code: &str) -> String {
        let normalized: String = raw_code
            .chars()
            .filter(|c| c.is_ascii_alphanumeric())
            .map(|c| c.to_ascii_uppercase())
            .collect();
        let key = hmac::Key::new(hmac::HMAC_SHA256, &self.hmac_key);
        let mut ctx = hmac::Context::with_key(&key);
        ctx.update(user_id.as_bytes());
        ctx.update(b":");
        ctx.update(normalized.as_bytes());
        hex::encode(ctx.sign().as_ref())
    }
}

pub(crate) fn constant_time_eq(a: &[u8], b: &[u8]) -> bool {
    if a.len() != b.len() {
        return false;
    }
    let mut diff = 0u8;
    for (&x, &y) in a.iter().zip(b.iter()) {
        diff |= x ^ y;
    }
    std::hint::black_box(diff) == 0
}

fn derive_subkey(domain_sep: &[u8], master_secret: &[u8]) -> [u8; 32] {
    let mut ctx = digest::Context::new(&digest::SHA256);
    ctx.update(domain_sep);
    ctx.update(master_secret);
    let d = ctx.finish();
    let mut out = [0u8; 32];
    out.copy_from_slice(d.as_ref());
    out
}

pub fn compute_totp(raw_secret: &[u8], unix_timestamp: i64) -> Result<String, DomainError> {
    if unix_timestamp < 0 {
        return Err(DomainError::ValidationError(
            "Timestamp must be non-negative.".to_string(),
        ));
    }
    let counter = (unix_timestamp / TOTP_PERIOD_SECONDS) as u64;
    compute_hotp(raw_secret, counter)
}

fn compute_hotp(raw_secret: &[u8], counter: u64) -> Result<String, DomainError> {
    let key = hmac::Key::new(hmac::HMAC_SHA1_FOR_LEGACY_USE_ONLY, raw_secret);
    let tag = hmac::sign(&key, &counter.to_be_bytes());
    let mac = tag.as_ref();
    if mac.len() < 20 {
        return Err(DomainError::Internal("Unexpected HMAC-SHA1 length".into()));
    }
    let offset = (mac[19] & 0x0f) as usize;
    let binary = ((u32::from(mac[offset]) & 0x7f) << 24)
        | (u32::from(mac[offset + 1]) << 16)
        | (u32::from(mac[offset + 2]) << 8)
        | u32::from(mac[offset + 3]);
    let modulo = 10u32.pow(TOTP_DIGITS);
    Ok(format!(
        "{:0width$}",
        binary % modulo,
        width = TOTP_DIGITS as usize
    ))
}

pub fn base32_encode(data: &[u8]) -> String {
    let mut out = String::with_capacity((data.len() * 8).div_ceil(5));
    let mut buffer: u32 = 0;
    let mut bits_left: u32 = 0;

    for &byte in data {
        buffer = (buffer << 8) | u32::from(byte);
        bits_left += 8;
        while bits_left >= 5 {
            bits_left -= 5;
            let idx = ((buffer >> bits_left) & 0x1F) as usize;
            out.push(BASE32_ALPHABET[idx] as char);
        }
    }

    if bits_left > 0 {
        let idx = ((buffer << (5 - bits_left)) & 0x1F) as usize;
        out.push(BASE32_ALPHABET[idx] as char);
    }

    out
}

pub fn base32_decode(input: &str) -> Result<Vec<u8>, DomainError> {
    let mut out = Vec::with_capacity(input.len() * 5 / 8);
    let mut buffer: u32 = 0;
    let mut bits_left: u32 = 0;

    for ch in input.chars() {
        if ch == '=' || ch == '-' || ch.is_whitespace() {
            continue;
        }
        let val: u32 = match ch.to_ascii_uppercase() {
            'A'..='Z' => (ch.to_ascii_uppercase() as u32) - ('A' as u32),
            '2'..='7' => (ch as u32) - ('2' as u32) + 26,
            _ => {
                return Err(DomainError::ValidationError(
                    "Invalid Base32 character.".to_string(),
                ));
            }
        };
        buffer = (buffer << 5) | val;
        bits_left += 5;
        if bits_left >= 8 {
            bits_left -= 8;
            out.push(((buffer >> bits_left) & 0xFF) as u8);
        }
    }

    Ok(out)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn base32_roundtrip_and_rfc4648_vectors() {
        assert_eq!(base32_encode(b"foobar"), "MZXW6YTBOI");
        assert_eq!(base32_decode("MZXW6YTBOI").unwrap(), b"foobar");
        assert_eq!(base32_decode("mzxw6-ytboi===").unwrap(), b"foobar");
        assert!(base32_decode("INVALID!1089").is_err());
    }

    #[test]
    fn totp_matches_rfc6238_sha1_vectors() {
        // RFC 6238 Appendix B test secret for SHA-1: ASCII "12345678901234567890"
        let secret = b"12345678901234567890";
        assert_eq!(compute_totp(secret, 59).unwrap(), "287082");
        assert_eq!(compute_totp(secret, 1_111_111_109).unwrap(), "081804");
        assert_eq!(compute_totp(secret, 1_234_567_890).unwrap(), "005924");
    }

    #[test]
    fn secret_encryption_roundtrip_and_tamper_detection() {
        let svc = TotpService::new(b"super-secret-jwt-key-for-testing-123456", "Passerelle");
        let (b32, encrypted) = svc.generate_secret().unwrap();
        assert_eq!(base32_decode(&b32).unwrap().len(), 20);
        let decrypted = svc.decrypt_secret(&encrypted).unwrap();
        assert_eq!(base32_encode(&decrypted), b32);

        // Tampered ciphertext must fail
        let tampered = format!("{encrypted}A");
        assert!(svc.decrypt_secret(&tampered).is_err());

        // Different master key must fail
        let other = TotpService::new(b"different-secret-key-for-testing-654321", "Passerelle");
        assert!(other.decrypt_secret(&encrypted).is_err());
    }

    #[test]
    fn verify_code_accepts_skew_and_blocks_replay() {
        let svc = TotpService::new(b"super-secret-jwt-key-for-testing-123456", "Passerelle");
        let secret = b"12345678901234567890";
        let encrypted = svc.encrypt_secret(secret).unwrap();

        let code_at_59 = compute_totp(secret, 59).unwrap(); // step 1
        let matched = svc.verify_code(&encrypted, &code_at_59, 65, None).unwrap();
        assert_eq!(matched, Some(1));

        // Replay of step 1 must be rejected when last_used_step is 1
        let replayed = svc
            .verify_code(&encrypted, &code_at_59, 65, Some(1))
            .unwrap();
        assert_eq!(replayed, None);

        // Non-6-digit code rejected
        assert_eq!(
            svc.verify_code(&encrypted, "12345", 59, None).unwrap(),
            None
        );
    }

    #[test]
    fn otpauth_uri_and_qr_svg_render_cleanly() {
        let svc = TotpService::new(b"super-secret-jwt-key-for-testing-123456", "Passerelle");
        let uri = svc.build_otpauth_uri("alice", "JBSWY3DPEHPK3PXP");
        assert!(uri.starts_with("otpauth://totp/Passerelle:alice?"));
        assert!(uri.contains("secret=JBSWY3DPEHPK3PXP"));
        assert!(uri.contains("issuer=Passerelle"));
        let svg = svc.render_qr_svg(&uri).unwrap();
        assert!(svg.contains("<svg"));
    }

    #[test]
    fn recovery_codes_format_and_case_insensitive_hashing() {
        let svc = TotpService::new(b"super-secret-jwt-key-for-testing-123456", "Passerelle");
        let uid = Uuid::now_v7();
        let codes = svc.generate_recovery_codes(uid, RECOVERY_CODE_COUNT);
        assert_eq!(codes.len(), RECOVERY_CODE_COUNT);
        for (plain, hash) in &codes {
            assert_eq!(plain.len(), 11);
            assert_eq!(plain.as_bytes()[5], b'-');
            let normalized = plain.to_lowercase().replace('-', " ");
            assert_eq!(svc.hash_recovery_code(uid, &normalized), *hash);
            assert_ne!(svc.hash_recovery_code(Uuid::now_v7(), plain), *hash);
        }
    }
}
