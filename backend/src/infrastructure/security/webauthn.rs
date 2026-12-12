use crate::domain::errors::DomainError;
use crate::infrastructure::config::normalize_origin;
use crate::infrastructure::security::totp::constant_time_eq;
use base64::Engine;
use base64::engine::general_purpose::URL_SAFE_NO_PAD;
use rand::RngCore;
use ring::digest;
use ring::signature::{
    ECDSA_P256_SHA256_ASN1, ED25519, RSA_PKCS1_2048_8192_SHA256, UnparsedPublicKey,
};
use serde::Deserialize;

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct VerifiedWebAuthnRegistration {
    pub credential_id: String,
    pub public_key_cose: Vec<u8>,
    pub sign_count: u32,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct VerifiedWebAuthnAssertion {
    pub new_sign_count: u32,
}

#[derive(Debug, Deserialize)]
struct ClientDataJson {
    #[serde(rename = "type")]
    kind: String,
    challenge: String,
    origin: String,
}

pub fn generate_challenge() -> String {
    let mut bytes = [0u8; 32];
    rand::thread_rng().fill_bytes(&mut bytes);
    URL_SAFE_NO_PAD.encode(bytes)
}

pub fn resolve_rp_id_and_origin(
    origin_header: Option<&str>,
    public_base_url: &str,
    allowed_origins: &[String],
    allow_localhost: bool,
) -> Result<(String, String), DomainError> {
    let public_origin = normalize_origin(public_base_url);
    let candidate = match origin_header
        .map(normalize_origin)
        .filter(|s| !s.is_empty())
    {
        Some(orig) => {
            let is_localhost_origin = allow_localhost
                && (orig.starts_with("http://") || orig.starts_with("https://"))
                && matches!(
                    extract_hostname(&orig).as_deref(),
                    Some("localhost" | "127.0.0.1" | "::1")
                );
            let is_allowed = orig.eq_ignore_ascii_case(&public_origin)
                || allowed_origins
                    .iter()
                    .any(|a| normalize_origin(a).eq_ignore_ascii_case(&orig))
                || is_localhost_origin;
            if !is_allowed {
                return Err(DomainError::ValidationError(
                    "Untrusted WebAuthn origin.".to_string(),
                ));
            }
            orig
        }
        None => {
            if public_origin.is_empty() {
                return Err(DomainError::ValidationError(
                    "Unable to determine WebAuthn origin.".to_string(),
                ));
            }
            public_origin
        }
    };

    let rp_id = extract_hostname(&candidate).ok_or_else(|| {
        DomainError::ValidationError("Invalid WebAuthn origin hostname.".to_string())
    })?;
    Ok((rp_id, candidate))
}

fn extract_hostname(origin: &str) -> Option<String> {
    let after_scheme = origin.split_once("://").map(|(_, r)| r).unwrap_or(origin);
    let authority = after_scheme.split(['/', '?', '#']).next()?;
    let host = if authority.starts_with('[') {
        let rest = authority.strip_prefix('[')?;
        let (ipv6, after_bracket) = rest.split_once(']')?;
        if !after_bracket.is_empty() {
            let port = after_bracket.strip_prefix(':')?;
            if port.is_empty() || !port.bytes().all(|b| b.is_ascii_digit()) {
                return None;
            }
        }
        ipv6
    } else {
        match authority.split_once(':') {
            // Multiple colons without brackets (e.g. an unbracketed IPv6 literal) is invalid.
            Some((_, after_colon)) if after_colon.contains(':') => return None,
            Some((h, port)) if !port.is_empty() && port.bytes().all(|b| b.is_ascii_digit()) => h,
            Some(_) => return None,
            None => authority,
        }
    };
    if host.is_empty() {
        None
    } else {
        Some(host.to_ascii_lowercase())
    }
}

pub fn verify_registration(
    expected_challenge: &str,
    expected_origin: &str,
    expected_rp_id: &str,
    client_data_json_b64: &str,
    attestation_object_b64: &str,
) -> Result<VerifiedWebAuthnRegistration, DomainError> {
    let raw_client_data = decode_b64url(client_data_json_b64, "clientDataJson")?;
    let client_data: ClientDataJson = serde_json::from_slice(&raw_client_data)
        .map_err(|_| DomainError::ValidationError("Invalid clientDataJSON.".to_string()))?;

    if client_data.kind != "webauthn.create" {
        return Err(DomainError::ValidationError(
            "Invalid WebAuthn ceremony type.".to_string(),
        ));
    }
    if !constant_time_eq(
        client_data.challenge.as_bytes(),
        expected_challenge.as_bytes(),
    ) {
        return Err(DomainError::InvalidTwoFactorCode);
    }
    if !client_data.origin.eq_ignore_ascii_case(expected_origin) {
        return Err(DomainError::ValidationError(
            "WebAuthn origin mismatch.".to_string(),
        ));
    }

    let raw_attestation = decode_b64url(attestation_object_b64, "attestationObject")?;
    let mut cursor = CborCursor::new(&raw_attestation);
    let att_obj = cursor.read_value()?;
    let auth_data = att_obj
        .map_get_text("authData")
        .and_then(CborValue::as_bytes)
        .ok_or_else(|| {
            DomainError::ValidationError("Missing authData in attestationObject.".to_string())
        })?;

    if auth_data.len() < 37 {
        return Err(DomainError::ValidationError(
            "Authenticator data too short.".to_string(),
        ));
    }

    verify_rp_id_hash(&auth_data[0..32], expected_rp_id)?;

    let flags = auth_data[32];
    let user_present = (flags & 0x01) != 0;
    let attested_cred_data_included = (flags & 0x40) != 0;
    if !user_present || !attested_cred_data_included {
        return Err(DomainError::ValidationError(
            "Authenticator data missing UP or AT flag.".to_string(),
        ));
    }

    let sign_count =
        u32::from_be_bytes([auth_data[33], auth_data[34], auth_data[35], auth_data[36]]);

    // Attested credential data: 16-byte AAGUID + 2-byte credentialIdLength + credentialId + COSE key
    if auth_data.len() < 37 + 18 {
        return Err(DomainError::ValidationError(
            "Attested credential data truncated.".to_string(),
        ));
    }
    let cred_id_len = u16::from_be_bytes([auth_data[53], auth_data[54]]) as usize;
    let cred_id_end = 55 + cred_id_len;
    if cred_id_len == 0 || auth_data.len() <= cred_id_end {
        return Err(DomainError::ValidationError(
            "Invalid attested credential ID length.".to_string(),
        ));
    }

    let credential_id = URL_SAFE_NO_PAD.encode(&auth_data[55..cred_id_end]);
    let cose_slice = &auth_data[cred_id_end..];
    let mut cose_cursor = CborCursor::new(cose_slice);
    let cose_val = cose_cursor.read_value()?;
    let cose_end = cose_cursor.position();
    let public_key_cose = cose_slice[..cose_end].to_vec();

    // Validate the COSE key is a supported public key algorithm
    parse_cose_public_key(&cose_val)?;

    Ok(VerifiedWebAuthnRegistration {
        credential_id,
        public_key_cose,
        sign_count,
    })
}

#[allow(clippy::too_many_arguments)]
pub fn verify_assertion(
    expected_challenge: &str,
    expected_origin: &str,
    expected_rp_id: &str,
    stored_public_key_cose: &[u8],
    stored_sign_count: u32,
    client_data_json_b64: &str,
    authenticator_data_b64: &str,
    signature_b64: &str,
) -> Result<VerifiedWebAuthnAssertion, DomainError> {
    let raw_client_data = decode_b64url(client_data_json_b64, "clientDataJson")?;
    let client_data: ClientDataJson =
        serde_json::from_slice(&raw_client_data).map_err(|_| DomainError::InvalidTwoFactorCode)?;

    if client_data.kind != "webauthn.get" {
        return Err(DomainError::InvalidTwoFactorCode);
    }
    if !constant_time_eq(
        client_data.challenge.as_bytes(),
        expected_challenge.as_bytes(),
    ) {
        return Err(DomainError::InvalidTwoFactorCode);
    }
    if !client_data.origin.eq_ignore_ascii_case(expected_origin) {
        return Err(DomainError::InvalidTwoFactorCode);
    }

    let auth_data = decode_b64url(authenticator_data_b64, "authenticatorData")?;
    if auth_data.len() < 37 {
        return Err(DomainError::InvalidTwoFactorCode);
    }
    verify_rp_id_hash(&auth_data[0..32], expected_rp_id)?;

    // Passerelle uses WebAuthn strictly as a second factor after password verification
    // (`userVerification: "preferred"`), so we enforce User Present (UP, bit 0) rather than
    // User Verified (UV, bit 2) to keep basic U2F/FIDO2 keys without PIN/biometrics usable.
    // Trade-off: if an attacker already has the user's password AND physical possession of an
    // unlocked key, the key can satisfy the second factor without a device PIN/biometric.
    let flags = auth_data[32];
    if (flags & 0x01) == 0 {
        return Err(DomainError::InvalidTwoFactorCode);
    }

    let new_sign_count =
        u32::from_be_bytes([auth_data[33], auth_data[34], auth_data[35], auth_data[36]]);
    if (stored_sign_count > 0 || new_sign_count > 0) && new_sign_count <= stored_sign_count {
        return Err(DomainError::InvalidTwoFactorCode);
    }

    let signature = decode_b64url(signature_b64, "signature")?;
    let client_data_hash = digest::digest(&digest::SHA256, &raw_client_data);
    let mut signed_payload = Vec::with_capacity(auth_data.len() + 32);
    signed_payload.extend_from_slice(&auth_data);
    signed_payload.extend_from_slice(client_data_hash.as_ref());

    let mut cose_cursor = CborCursor::new(stored_public_key_cose);
    let cose_val = cose_cursor.read_value()?;
    let parsed_key = parse_cose_public_key(&cose_val)?;

    let verify_res = match parsed_key {
        CosePublicKey::Es256(uncompressed) => {
            UnparsedPublicKey::new(&ECDSA_P256_SHA256_ASN1, &uncompressed)
                .verify(&signed_payload, &signature)
        }
        CosePublicKey::Ed25519(raw_pub) => {
            UnparsedPublicKey::new(&ED25519, &raw_pub).verify(&signed_payload, &signature)
        }
        CosePublicKey::Rs256(der_pub) => {
            UnparsedPublicKey::new(&RSA_PKCS1_2048_8192_SHA256, &der_pub)
                .verify(&signed_payload, &signature)
        }
    };

    verify_res.map_err(|_| DomainError::InvalidTwoFactorCode)?;

    Ok(VerifiedWebAuthnAssertion { new_sign_count })
}

fn verify_rp_id_hash(rp_id_hash: &[u8], expected_rp_id: &str) -> Result<(), DomainError> {
    let expected = digest::digest(&digest::SHA256, expected_rp_id.as_bytes());
    if constant_time_eq(rp_id_hash, expected.as_ref()) {
        Ok(())
    } else {
        Err(DomainError::InvalidTwoFactorCode)
    }
}

fn decode_b64url(input: &str, field: &str) -> Result<Vec<u8>, DomainError> {
    let trimmed = input.trim().trim_end_matches('=');
    URL_SAFE_NO_PAD
        .decode(trimmed)
        .map_err(|_| DomainError::ValidationError(format!("Invalid base64url in '{field}'.")))
}

enum CosePublicKey {
    Es256(Vec<u8>),
    Ed25519(Vec<u8>),
    Rs256(Vec<u8>),
}

fn parse_cose_public_key(val: &CoseValue) -> Result<CosePublicKey, DomainError> {
    let kty = val
        .map_get_int(1)
        .and_then(CborValue::as_int)
        .ok_or_else(|| DomainError::ValidationError("Missing COSE kty.".to_string()))?;
    let alg = val
        .map_get_int(3)
        .and_then(CborValue::as_int)
        .ok_or_else(|| DomainError::ValidationError("Missing COSE alg.".to_string()))?;

    match (kty, alg) {
        // EC2 + ES256 (P-256)
        (2, -7) => {
            let crv = val.map_get_int(-1).and_then(CborValue::as_int);
            if crv != Some(1) {
                return Err(DomainError::ValidationError(
                    "Unsupported elliptic curve.".to_string(),
                ));
            }
            let x = val
                .map_get_int(-2)
                .and_then(CborValue::as_bytes)
                .filter(|b| b.len() == 32)
                .ok_or_else(|| {
                    DomainError::ValidationError("Invalid ES256 X coordinate.".into())
                })?;
            let y = val
                .map_get_int(-3)
                .and_then(CborValue::as_bytes)
                .filter(|b| b.len() == 32)
                .ok_or_else(|| {
                    DomainError::ValidationError("Invalid ES256 Y coordinate.".into())
                })?;
            let mut uncompressed = Vec::with_capacity(65);
            uncompressed.push(0x04);
            uncompressed.extend_from_slice(x);
            uncompressed.extend_from_slice(y);
            Ok(CosePublicKey::Es256(uncompressed))
        }
        // OKP + EdDSA (Ed25519)
        (1, -8) => {
            let crv = val.map_get_int(-1).and_then(CborValue::as_int);
            if crv != Some(6) {
                return Err(DomainError::ValidationError(
                    "Unsupported OKP curve.".to_string(),
                ));
            }
            let x = val
                .map_get_int(-2)
                .and_then(CborValue::as_bytes)
                .filter(|b| b.len() == 32)
                .ok_or_else(|| {
                    DomainError::ValidationError("Invalid Ed25519 public key.".into())
                })?;
            Ok(CosePublicKey::Ed25519(x.to_vec()))
        }
        // RSA + RS256
        (3, -257) => {
            let n = val
                .map_get_int(-1)
                .and_then(CborValue::as_bytes)
                .filter(|b| !b.is_empty())
                .ok_or_else(|| DomainError::ValidationError("Invalid RSA modulus.".into()))?;
            let e = val
                .map_get_int(-2)
                .and_then(CborValue::as_bytes)
                .filter(|b| !b.is_empty())
                .ok_or_else(|| DomainError::ValidationError("Invalid RSA exponent.".into()))?;
            Ok(CosePublicKey::Rs256(encode_rsa_public_key_der(n, e)))
        }
        _ => Err(DomainError::ValidationError(format!(
            "Unsupported WebAuthn COSE key algorithm (kty={kty}, alg={alg})."
        ))),
    }
}

fn encode_rsa_public_key_der(n: &[u8], e: &[u8]) -> Vec<u8> {
    let mut seq_body = Vec::new();
    encode_der_positive_integer(&mut seq_body, n);
    encode_der_positive_integer(&mut seq_body, e);
    let mut der = Vec::with_capacity(seq_body.len() + 6);
    der.push(0x30); // SEQUENCE
    encode_der_length(&mut der, seq_body.len());
    der.extend_from_slice(&seq_body);
    der
}

fn encode_der_positive_integer(out: &mut Vec<u8>, raw: &[u8]) {
    let trimmed = raw
        .iter()
        .position(|&b| b != 0)
        .map(|i| &raw[i..])
        .unwrap_or(&[0u8]);
    let needs_pad = (trimmed[0] & 0x80) != 0;
    out.push(0x02); // INTEGER
    encode_der_length(out, trimmed.len() + usize::from(needs_pad));
    if needs_pad {
        out.push(0x00);
    }
    out.extend_from_slice(trimmed);
}

fn encode_der_length(out: &mut Vec<u8>, len: usize) {
    if len < 0x80 {
        out.push(len as u8);
    } else if len <= 0xFF {
        out.push(0x81);
        out.push(len as u8);
    } else {
        out.push(0x82);
        out.push(((len >> 8) & 0xFF) as u8);
        out.push((len & 0xFF) as u8);
    }
}

type CoseValue = CborValue;

#[derive(Debug, Clone)]
enum CborValue {
    Int(i128),
    Bytes(Vec<u8>),
    Text(String),
    Map(Vec<(CborValue, CborValue)>),
    Other,
}

impl CborValue {
    fn as_int(&self) -> Option<i128> {
        match self {
            Self::Int(v) => Some(*v),
            _ => None,
        }
    }

    fn as_bytes(&self) -> Option<&[u8]> {
        match self {
            Self::Bytes(b) => Some(b),
            _ => None,
        }
    }

    fn map_get_text(&self, key: &str) -> Option<&CborValue> {
        let Self::Map(entries) = self else {
            return None;
        };
        entries.iter().find_map(|(k, v)| match k {
            Self::Text(t) if t == key => Some(v),
            _ => None,
        })
    }

    fn map_get_int(&self, key: i128) -> Option<&CborValue> {
        let Self::Map(entries) = self else {
            return None;
        };
        entries.iter().find_map(|(k, v)| match k {
            Self::Int(i) if *i == key => Some(v),
            _ => None,
        })
    }
}

struct CborCursor<'a> {
    data: &'a [u8],
    pos: usize,
}

impl<'a> CborCursor<'a> {
    fn new(data: &'a [u8]) -> Self {
        Self { data, pos: 0 }
    }

    fn position(&self) -> usize {
        self.pos
    }

    fn read_byte(&mut self) -> Result<u8, DomainError> {
        let b = *self
            .data
            .get(self.pos)
            .ok_or_else(|| DomainError::ValidationError("Unexpected end of CBOR data.".into()))?;
        self.pos += 1;
        Ok(b)
    }

    fn read_exact(&mut self, len: usize) -> Result<&'a [u8], DomainError> {
        let end = self
            .pos
            .checked_add(len)
            .ok_or_else(|| DomainError::ValidationError("CBOR length overflow.".into()))?;
        let slice = self
            .data
            .get(self.pos..end)
            .ok_or_else(|| DomainError::ValidationError("Unexpected end of CBOR data.".into()))?;
        self.pos = end;
        Ok(slice)
    }

    fn read_argument(&mut self, additional: u8) -> Result<u64, DomainError> {
        match additional {
            0..=23 => Ok(u64::from(additional)),
            24 => Ok(u64::from(self.read_byte()?)),
            25 => {
                let b = self.read_exact(2)?;
                Ok(u64::from(u16::from_be_bytes([b[0], b[1]])))
            }
            26 => {
                let b = self.read_exact(4)?;
                Ok(u64::from(u32::from_be_bytes([b[0], b[1], b[2], b[3]])))
            }
            27 => {
                let b = self.read_exact(8)?;
                Ok(u64::from_be_bytes([
                    b[0], b[1], b[2], b[3], b[4], b[5], b[6], b[7],
                ]))
            }
            _ => Err(DomainError::ValidationError(
                "Unsupported CBOR additional info.".to_string(),
            )),
        }
    }

    fn read_value(&mut self) -> Result<CborValue, DomainError> {
        self.read_value_depth(0)
    }

    fn read_value_depth(&mut self, depth: usize) -> Result<CborValue, DomainError> {
        if depth > 16 {
            return Err(DomainError::ValidationError(
                "CBOR nesting depth exceeded.".to_string(),
            ));
        }
        let initial = self.read_byte()?;
        let major = initial >> 5;
        let additional = initial & 0x1F;

        match major {
            0 => {
                let v = self.read_argument(additional)?;
                Ok(CborValue::Int(i128::from(v)))
            }
            1 => {
                let v = self.read_argument(additional)?;
                Ok(CborValue::Int(-1 - i128::from(v)))
            }
            2 => {
                let len = usize::try_from(self.read_argument(additional)?).map_err(|_| {
                    DomainError::ValidationError("CBOR byte length overflow.".into())
                })?;
                let bytes = self.read_exact(len)?;
                Ok(CborValue::Bytes(bytes.to_vec()))
            }
            3 => {
                let len = usize::try_from(self.read_argument(additional)?).map_err(|_| {
                    DomainError::ValidationError("CBOR text length overflow.".into())
                })?;
                let bytes = self.read_exact(len)?;
                let text = std::str::from_utf8(bytes).map_err(|_| {
                    DomainError::ValidationError("Invalid UTF-8 in CBOR text.".into())
                })?;
                Ok(CborValue::Text(text.to_string()))
            }
            4 => {
                let len = usize::try_from(self.read_argument(additional)?).map_err(|_| {
                    DomainError::ValidationError("CBOR array length overflow.".into())
                })?;
                if len > 1024 {
                    return Err(DomainError::ValidationError("CBOR array too large.".into()));
                }
                for _ in 0..len {
                    let _ = self.read_value_depth(depth + 1)?;
                }
                Ok(CborValue::Other)
            }
            5 => {
                let len = usize::try_from(self.read_argument(additional)?).map_err(|_| {
                    DomainError::ValidationError("CBOR map length overflow.".into())
                })?;
                if len > 1024 {
                    return Err(DomainError::ValidationError("CBOR map too large.".into()));
                }
                let mut entries = Vec::with_capacity(len);
                for _ in 0..len {
                    let k = self.read_value_depth(depth + 1)?;
                    let v = self.read_value_depth(depth + 1)?;
                    entries.push((k, v));
                }
                Ok(CborValue::Map(entries))
            }
            6 => {
                let _tag = self.read_argument(additional)?;
                self.read_value_depth(depth + 1)
            }
            7 => {
                match additional {
                    20..=23 => {}
                    24 => {
                        let _ = self.read_byte()?;
                    }
                    25 => {
                        let _ = self.read_exact(2)?;
                    }
                    26 => {
                        let _ = self.read_exact(4)?;
                    }
                    27 => {
                        let _ = self.read_exact(8)?;
                    }
                    _ => {
                        return Err(DomainError::ValidationError(
                            "Unsupported CBOR simple value.".to_string(),
                        ));
                    }
                }
                Ok(CborValue::Other)
            }
            _ => unreachable!(),
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use base64::Engine;
    use base64::engine::general_purpose::URL_SAFE_NO_PAD;
    use ring::digest;
    use ring::rand::SystemRandom;
    use ring::signature::{ECDSA_P256_SHA256_ASN1_SIGNING, EcdsaKeyPair, Ed25519KeyPair, KeyPair};

    fn cbor_uint(n: u64) -> Vec<u8> {
        if n < 24 {
            vec![n as u8]
        } else if n <= u8::MAX as u64 {
            vec![24, n as u8]
        } else {
            let mut out = vec![25];
            out.extend_from_slice(&(n as u16).to_be_bytes());
            out
        }
    }

    fn cbor_neg(n: i64) -> Vec<u8> {
        let encoded = (-1 - n) as u64;
        if encoded < 24 {
            vec![0x20 | (encoded as u8)]
        } else {
            vec![0x38, encoded as u8]
        }
    }

    fn cbor_bytes(b: &[u8]) -> Vec<u8> {
        let mut out = if b.len() < 24 {
            vec![0x40 | (b.len() as u8)]
        } else if b.len() <= u8::MAX as usize {
            vec![0x58, b.len() as u8]
        } else {
            let mut v = vec![0x59];
            v.extend_from_slice(&(b.len() as u16).to_be_bytes());
            v
        };
        out.extend_from_slice(b);
        out
    }

    fn cbor_text(s: &str) -> Vec<u8> {
        let b = s.as_bytes();
        let mut out = vec![0x60 | (b.len() as u8)];
        out.extend_from_slice(b);
        out
    }

    fn build_es256_cose_key(uncompressed_pub: &[u8]) -> Vec<u8> {
        assert_eq!(uncompressed_pub.len(), 65);
        assert_eq!(uncompressed_pub[0], 0x04);
        let x = &uncompressed_pub[1..33];
        let y = &uncompressed_pub[33..65];
        let mut out = vec![0xa5];
        out.extend(cbor_uint(1));
        out.extend(cbor_uint(2));
        out.extend(cbor_uint(3));
        out.extend(cbor_neg(-7));
        out.extend(cbor_neg(-1));
        out.extend(cbor_uint(1));
        out.extend(cbor_neg(-2));
        out.extend(cbor_bytes(x));
        out.extend(cbor_neg(-3));
        out.extend(cbor_bytes(y));
        out
    }

    fn build_ed25519_cose_key(pub_bytes: &[u8]) -> Vec<u8> {
        assert_eq!(pub_bytes.len(), 32);
        let mut out = vec![0xa4];
        out.extend(cbor_uint(1));
        out.extend(cbor_uint(1));
        out.extend(cbor_uint(3));
        out.extend(cbor_neg(-8));
        out.extend(cbor_neg(-1));
        out.extend(cbor_uint(6));
        out.extend(cbor_neg(-2));
        out.extend(cbor_bytes(pub_bytes));
        out
    }

    fn build_attestation_object(
        rp_id: &str,
        cred_id: &[u8],
        cose_key: &[u8],
        sign_count: u32,
    ) -> Vec<u8> {
        let rp_hash = digest::digest(&digest::SHA256, rp_id.as_bytes());
        let mut auth_data = Vec::new();
        auth_data.extend_from_slice(rp_hash.as_ref());
        auth_data.push(0x41); // UP | AT
        auth_data.extend_from_slice(&sign_count.to_be_bytes());
        auth_data.extend_from_slice(&[0u8; 16]); // AAGUID
        auth_data.extend_from_slice(&(cred_id.len() as u16).to_be_bytes());
        auth_data.extend_from_slice(cred_id);
        auth_data.extend_from_slice(cose_key);

        let mut att_obj = vec![0xa3];
        att_obj.extend(cbor_text("fmt"));
        att_obj.extend(cbor_text("none"));
        att_obj.extend(cbor_text("attStmt"));
        att_obj.push(0xa0);
        att_obj.extend(cbor_text("authData"));
        att_obj.extend(cbor_bytes(&auth_data));
        att_obj
    }

    #[test]
    fn resolve_rp_id_and_origin_handles_allowed_and_localhost() {
        let allowed = vec!["https://passerelle.example.com".to_string()];
        let (rp, origin) = resolve_rp_id_and_origin(
            Some("https://passerelle.example.com"),
            "https://s.example.com",
            &allowed,
            false,
        )
        .unwrap();
        assert_eq!(rp, "passerelle.example.com");
        assert_eq!(origin, "https://passerelle.example.com");

        // Unlisted localhost origin is rejected by default (production safe)
        assert!(
            resolve_rp_id_and_origin(
                Some("http://localhost:8081"),
                "https://s.example.com",
                &allowed,
                false,
            )
            .is_err()
        );

        // Explicitly allowed localhost origin works even when allow_localhost is false
        let (rp_explicit, origin_explicit) = resolve_rp_id_and_origin(
            Some("http://localhost:8081"),
            "https://s.example.com",
            &["http://localhost:8081".to_string()],
            false,
        )
        .unwrap();
        assert_eq!(rp_explicit, "localhost");
        assert_eq!(origin_explicit, "http://localhost:8081");

        // Unlisted localhost origin is accepted only when allow_localhost is true
        let (rp_local, origin_local) = resolve_rp_id_and_origin(
            Some("http://localhost:8081"),
            "https://s.example.com",
            &allowed,
            true,
        )
        .unwrap();
        assert_eq!(rp_local, "localhost");
        assert_eq!(origin_local, "http://localhost:8081");

        // Lookalike localhost domain must be rejected even when allow_localhost is true
        assert!(
            resolve_rp_id_and_origin(
                Some("http://localhost.evil.com"),
                "https://s.example.com",
                &allowed,
                true,
            )
            .is_err()
        );

        assert!(
            resolve_rp_id_and_origin(
                Some("https://evil.attacker.com"),
                "https://s.example.com",
                &allowed,
                true,
            )
            .is_err()
        );
    }

    #[test]
    fn extract_hostname_handles_ipv6_and_rejects_malformed_authorities() {
        assert_eq!(
            extract_hostname("https://files.example.com:8443"),
            Some("files.example.com".to_string())
        );
        assert_eq!(
            extract_hostname("http://[::1]:8080"),
            Some("::1".to_string())
        );
        assert_eq!(
            extract_hostname("http://[2001:db8::1]"),
            Some("2001:db8::1".to_string())
        );
        // Unbracketed IPv6 literals and malformed authorities must be rejected
        assert_eq!(extract_hostname("http://::1"), None);
        assert_eq!(extract_hostname("http://2001:db8::1"), None);
        assert_eq!(extract_hostname("http://[::1"), None);
        assert_eq!(extract_hostname("http://[::1]extra"), None);
        assert_eq!(extract_hostname("http://example.com:notaport"), None);
    }

    #[test]
    fn es256_registration_and_assertion_roundtrip() {
        let rng = SystemRandom::new();
        let pkcs8 = EcdsaKeyPair::generate_pkcs8(&ECDSA_P256_SHA256_ASN1_SIGNING, &rng).unwrap();
        let key_pair =
            EcdsaKeyPair::from_pkcs8(&ECDSA_P256_SHA256_ASN1_SIGNING, pkcs8.as_ref(), &rng)
                .unwrap();
        let cose_key = build_es256_cose_key(key_pair.public_key().as_ref());

        let rp_id = "passerelle.example.com";
        let origin = "https://passerelle.example.com";
        let challenge = generate_challenge();
        assert!(!challenge.is_empty());

        let cred_id = b"test-credential-id-es256";
        let att_obj = build_attestation_object(rp_id, cred_id, &cose_key, 1);
        let client_data_reg = format!(
            r#"{{"type":"webauthn.create","challenge":"{challenge}","origin":"{origin}"}}"#
        );

        let verified_reg = verify_registration(
            &challenge,
            origin,
            rp_id,
            &URL_SAFE_NO_PAD.encode(client_data_reg.as_bytes()),
            &URL_SAFE_NO_PAD.encode(&att_obj),
        )
        .unwrap();
        assert_eq!(verified_reg.credential_id, URL_SAFE_NO_PAD.encode(cred_id));
        assert_eq!(verified_reg.sign_count, 1);

        let auth_challenge = generate_challenge();
        let client_data_auth = format!(
            r#"{{"type":"webauthn.get","challenge":"{auth_challenge}","origin":"{origin}"}}"#
        );
        let client_data_hash = digest::digest(&digest::SHA256, client_data_auth.as_bytes());
        let rp_hash = digest::digest(&digest::SHA256, rp_id.as_bytes());
        let mut auth_data = Vec::new();
        auth_data.extend_from_slice(rp_hash.as_ref());
        auth_data.push(0x01); // UP
        auth_data.extend_from_slice(&2u32.to_be_bytes());

        let mut signed_msg = auth_data.clone();
        signed_msg.extend_from_slice(client_data_hash.as_ref());
        let sig = key_pair.sign(&rng, &signed_msg).unwrap();

        let verified_auth = verify_assertion(
            &auth_challenge,
            origin,
            rp_id,
            &verified_reg.public_key_cose,
            verified_reg.sign_count,
            &URL_SAFE_NO_PAD.encode(client_data_auth.as_bytes()),
            &URL_SAFE_NO_PAD.encode(&auth_data),
            &URL_SAFE_NO_PAD.encode(sig.as_ref()),
        )
        .unwrap();
        assert_eq!(verified_auth.new_sign_count, 2);

        // Stale sign_count must fail
        assert!(
            verify_assertion(
                &auth_challenge,
                origin,
                rp_id,
                &verified_reg.public_key_cose,
                2,
                &URL_SAFE_NO_PAD.encode(client_data_auth.as_bytes()),
                &URL_SAFE_NO_PAD.encode(&auth_data),
                &URL_SAFE_NO_PAD.encode(sig.as_ref()),
            )
            .is_err()
        );

        // Wrong origin must fail
        assert!(
            verify_assertion(
                &auth_challenge,
                "https://other.example.com",
                rp_id,
                &verified_reg.public_key_cose,
                1,
                &URL_SAFE_NO_PAD.encode(client_data_auth.as_bytes()),
                &URL_SAFE_NO_PAD.encode(&auth_data),
                &URL_SAFE_NO_PAD.encode(sig.as_ref()),
            )
            .is_err()
        );
    }

    #[test]
    fn ed25519_registration_and_assertion_roundtrip() {
        let rng = SystemRandom::new();
        let pkcs8 = Ed25519KeyPair::generate_pkcs8(&rng).unwrap();
        let key_pair = Ed25519KeyPair::from_pkcs8(pkcs8.as_ref()).unwrap();
        let cose_key = build_ed25519_cose_key(key_pair.public_key().as_ref());

        let rp_id = "localhost";
        let origin = "http://localhost:3000";
        let challenge = generate_challenge();
        let cred_id = b"test-cred-ed25519";
        let att_obj = build_attestation_object(rp_id, cred_id, &cose_key, 0);
        let client_data_reg = format!(
            r#"{{"type":"webauthn.create","challenge":"{challenge}","origin":"{origin}"}}"#
        );
        let reg = verify_registration(
            &challenge,
            origin,
            rp_id,
            &URL_SAFE_NO_PAD.encode(client_data_reg.as_bytes()),
            &URL_SAFE_NO_PAD.encode(&att_obj),
        )
        .unwrap();

        let auth_challenge = generate_challenge();
        let client_data_auth = format!(
            r#"{{"type":"webauthn.get","challenge":"{auth_challenge}","origin":"{origin}"}}"#
        );
        let client_data_hash = digest::digest(&digest::SHA256, client_data_auth.as_bytes());
        let rp_hash = digest::digest(&digest::SHA256, rp_id.as_bytes());
        let mut auth_data = Vec::new();
        auth_data.extend_from_slice(rp_hash.as_ref());
        auth_data.push(0x01);
        auth_data.extend_from_slice(&0u32.to_be_bytes());

        let mut signed_msg = auth_data.clone();
        signed_msg.extend_from_slice(client_data_hash.as_ref());
        let sig = key_pair.sign(&signed_msg);

        let verified = verify_assertion(
            &auth_challenge,
            origin,
            rp_id,
            &reg.public_key_cose,
            reg.sign_count,
            &URL_SAFE_NO_PAD.encode(client_data_auth.as_bytes()),
            &URL_SAFE_NO_PAD.encode(&auth_data),
            &URL_SAFE_NO_PAD.encode(sig.as_ref()),
        )
        .unwrap();
        assert_eq!(verified.new_sign_count, 0);
    }
}
