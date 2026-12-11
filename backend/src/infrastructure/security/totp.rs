use crate::domain::errors::DomainError;
use crate::domain::ports::TotpService;
use chrono::{DateTime, Utc};
use hmac::{Hmac, Mac};
use rand::RngCore;
use sha1::Sha1;
use sha2::{Digest, Sha256};

type HmacSha1 = Hmac<Sha1>;

const TOTP_PERIOD_SECONDS: i64 = 30;
const TOTP_DIGITS: u32 = 6;
const SECRET_BYTES: usize = 20;
const RECOVERY_CODE_ALPHABET: &[u8] = b"ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

const BASE32_ALPHABET: &[u8] = b"ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";

fn base32_encode(data: &[u8]) -> String {
    let mut out = String::with_capacity((data.len() * 8).div_ceil(5));
    let mut buffer: u32 = 0;
    let mut bits: u32 = 0;
    for &byte in data {
        buffer = (buffer << 8) | u32::from(byte);
        bits += 8;
        while bits >= 5 {
            bits -= 5;
            out.push(BASE32_ALPHABET[(buffer >> bits) as usize & 0x1F] as char);
        }
    }
    if bits > 0 {
        out.push(BASE32_ALPHABET[(buffer << (5 - bits)) as usize & 0x1F] as char);
    }
    out
}

fn base32_decode(input: &str) -> Result<Vec<u8>, DomainError> {
    let mut buffer: u32 = 0;
    let mut bits: u32 = 0;
    let mut out = Vec::with_capacity(input.len() * 5 / 8);
    for ch in input.chars() {
        let upper = ch.to_ascii_uppercase();
        if upper == '=' || upper == ' ' {
            continue;
        }
        let value = BASE32_ALPHABET
            .iter()
            .position(|&c| c as char == upper)
            .ok_or_else(|| {
                DomainError::Internal(format!("Invalid base32 character in TOTP secret: '{ch}'"))
            })? as u32;
        buffer = (buffer << 5) | value;
        bits += 5;
        if bits >= 8 {
            bits -= 8;
            out.push((buffer >> bits) as u8);
        }
    }
    Ok(out)
}

/// RFC 6238 TOTP with HMAC-SHA1, 6 digits and a 30-second period,
/// plus single-use recovery codes.
pub struct Rfc6238Totp;

impl TotpService for Rfc6238Totp {
    fn generate_secret(&self) -> String {
        let mut bytes = [0u8; SECRET_BYTES];
        rand::rngs::OsRng.fill_bytes(&mut bytes);
        base32_encode(&bytes)
    }

    fn totp_at_step(&self, secret_base32: &str, step: i64) -> Result<String, DomainError> {
        let key = base32_decode(secret_base32)?;
        if key.is_empty() {
            return Err(DomainError::Internal("Empty TOTP secret".to_string()));
        }
        let counter = u64::try_from(step)
            .map_err(|_| DomainError::Internal("Negative TOTP step".to_string()))?
            .to_be_bytes();
        let mut mac = HmacSha1::new_from_slice(&key)
            .map_err(|e| DomainError::Internal(format!("TOTP HMAC init error: {e}")))?;
        mac.update(&counter);
        let digest = mac.finalize().into_bytes();
        let offset = (digest[digest.len() - 1] & 0x0F) as usize;
        let binary = ((u32::from(digest[offset]) & 0x7F) << 24)
            | (u32::from(digest[offset + 1]) << 16)
            | (u32::from(digest[offset + 2]) << 8)
            | u32::from(digest[offset + 3]);
        let modulus = 10u32.pow(TOTP_DIGITS);
        Ok(format!(
            "{:0width$}",
            binary % modulus,
            width = TOTP_DIGITS as usize
        ))
    }

    fn current_step(&self, now: DateTime<Utc>) -> i64 {
        now.timestamp() / TOTP_PERIOD_SECONDS
    }

    fn verify_totp(
        &self,
        secret_base32: &str,
        code: &str,
        step: i64,
        window: i64,
    ) -> Result<Option<i64>, DomainError> {
        let normalized: String = code
            .chars()
            .filter(|c| !c.is_whitespace() && *c != '-')
            .collect();
        if normalized.len() != TOTP_DIGITS as usize
            || !normalized.chars().all(|c| c.is_ascii_digit())
        {
            return Ok(None);
        }
        for offset in -window..=window {
            let candidate_step = step + offset;
            if candidate_step < 0 {
                continue;
            }
            let expected = self.totp_at_step(secret_base32, candidate_step)?;
            if constant_time_eq(expected.as_bytes(), normalized.as_bytes()) {
                return Ok(Some(candidate_step));
            }
        }
        Ok(None)
    }

    fn generate_recovery_codes(&self, count: usize) -> Vec<String> {
        let mut codes = Vec::with_capacity(count);
        for _ in 0..count {
            let mut raw = [0u8; 10];
            rand::rngs::OsRng.fill_bytes(&mut raw);
            let mut code = String::with_capacity(11);
            for (i, &b) in raw.iter().enumerate() {
                if i == 5 {
                    code.push('-');
                }
                code.push(
                    RECOVERY_CODE_ALPHABET[(b as usize) % RECOVERY_CODE_ALPHABET.len()] as char,
                );
            }
            codes.push(code);
        }
        codes
    }

    fn normalize_recovery_code(&self, code: &str) -> String {
        code.chars()
            .filter(|c| !c.is_whitespace() && *c != '-')
            .map(|c| c.to_ascii_uppercase())
            .collect()
    }

    fn hash_recovery_code(&self, normalized_code: &str) -> String {
        hex::encode(Sha256::digest(normalized_code.as_bytes()))
    }

    fn otpauth_url(&self, issuer: &str, account_name: &str, secret_base32: &str) -> String {
        format!(
            "otpauth://totp/{}:{}?secret={}&issuer={}&algorithm=SHA1&digits={}&period={}",
            urlencoding::encode(issuer),
            urlencoding::encode(account_name),
            secret_base32,
            urlencoding::encode(issuer),
            TOTP_DIGITS,
            TOTP_PERIOD_SECONDS,
        )
    }
}

fn constant_time_eq(a: &[u8], b: &[u8]) -> bool {
    if a.len() != b.len() {
        return false;
    }
    let mut diff = 0u8;
    for (x, y) in a.iter().zip(b.iter()) {
        diff |= x ^ y;
    }
    diff == 0
}

#[cfg(test)]
mod tests {
    use super::*;

    // RFC 6238 Appendix B test vectors use an ASCII seed "12345678901234567890".
    const RFC_SEED_BASE32: &str = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ";

    #[test]
    fn base32_round_trip() {
        let data = b"Hello, Passerelle!";
        assert_eq!(base32_decode(&base32_encode(data)).unwrap(), data);
    }

    #[test]
    fn rfc6238_sha1_vectors() {
        let svc = Rfc6238Totp;
        // T=59s -> step 1 -> 94287082 (8 digits); truncated to 6 digits -> 287082
        assert_eq!(svc.totp_at_step(RFC_SEED_BASE32, 1).unwrap(), "287082");
        // T=1111111109s -> step 0x23523EC -> 07081804 -> 081804
        assert_eq!(
            svc.totp_at_step(RFC_SEED_BASE32, 0x23523EC).unwrap(),
            "081804"
        );
        // T=1111111111s -> step 0x23523ED -> 14050471 -> 050471
        assert_eq!(
            svc.totp_at_step(RFC_SEED_BASE32, 0x23523ED).unwrap(),
            "050471"
        );
        // T=1234567890s -> step 0x273EF07 -> 89005924 -> 005924
        assert_eq!(
            svc.totp_at_step(RFC_SEED_BASE32, 0x273EF07).unwrap(),
            "005924"
        );
        // T=2000000000s -> step 0x3F940AA -> 69279037 -> 279037
        assert_eq!(
            svc.totp_at_step(RFC_SEED_BASE32, 0x3F940AA).unwrap(),
            "279037"
        );
    }

    #[test]
    fn verify_accepts_window_and_rejects_wrong_code() {
        let svc = Rfc6238Totp;
        let secret = svc.generate_secret();
        let step = 1_000_000;
        let code = svc.totp_at_step(&secret, step).unwrap();
        assert_eq!(
            svc.verify_totp(&secret, &code, step, 1).unwrap(),
            Some(step)
        );
        let prev = svc.totp_at_step(&secret, step - 1).unwrap();
        assert_eq!(
            svc.verify_totp(&secret, &prev, step, 1).unwrap(),
            Some(step - 1)
        );
        assert_eq!(svc.verify_totp(&secret, "000000", step, 1).unwrap(), None);
        assert_eq!(svc.verify_totp(&secret, "abc", step, 1).unwrap(), None);
    }

    #[test]
    fn recovery_codes_are_normalized_and_hashed() {
        let svc = Rfc6238Totp;
        let codes = svc.generate_recovery_codes(10);
        assert_eq!(codes.len(), 10);
        for code in &codes {
            assert_eq!(code.len(), 11);
            assert_eq!(code.chars().nth(5), Some('-'));
            let normalized = svc.normalize_recovery_code(&code.to_lowercase());
            assert_eq!(normalized, code.replace('-', ""));
            assert_eq!(svc.hash_recovery_code(&normalized).len(), 64);
        }
    }
}
