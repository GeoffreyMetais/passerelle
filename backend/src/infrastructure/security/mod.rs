pub mod totp;
pub mod webauthn;

use crate::domain::entities::{TwoFactorTokenClaims, TwoFactorTokenKind};
use crate::domain::errors::DomainError;
use crate::domain::ports::{
    PasswordHasher, TokenService, TwoFactorCryptoPort, VerifiedAssertionData,
    VerifiedRegistrationData,
};
use crate::infrastructure::security::totp::TotpService;
use argon2::Argon2;
use argon2::password_hash::phc::PasswordHash;
use argon2::password_hash::{PasswordHasher as _, PasswordVerifier};
use chrono::Utc;
use hmac::{Hmac, KeyInit, Mac};
use jsonwebtoken::{
    DecodingKey, EncodingKey, Header, Validation, decode, encode, errors::ErrorKind,
};
use rand::Rng;
use serde::{Deserialize, Serialize};
use sha2::{Digest, Sha256};
use uuid::Uuid;

type HmacSha256 = Hmac<Sha256>;

pub struct Argon2Hasher;

impl PasswordHasher for Argon2Hasher {
    fn hash_password(&self, password: &str) -> Result<String, DomainError> {
        let argon2 = Argon2::default();
        argon2
            .hash_password(password.as_bytes())
            .map(|h| h.to_string())
            .map_err(|e| DomainError::Internal(format!("Argon2 hash error: {e}")))
    }

    fn verify_password(&self, password: &str, hash: &str) -> Result<bool, DomainError> {
        let parsed = PasswordHash::new(hash)
            .map_err(|e| DomainError::Internal(format!("Invalid password hash: {e}")))?;
        Ok(Argon2::default()
            .verify_password(password.as_bytes(), &parsed)
            .is_ok())
    }
}

#[derive(Debug, Serialize, Deserialize)]
struct AccessClaims {
    #[serde(default = "default_access_typ")]
    typ: String,
    sub: String,
    uid: String,
    sid: String,
    role: String,
    exp: usize,
    iat: usize,
}

fn default_access_typ() -> String {
    "access".to_string()
}

#[derive(Debug, Serialize, Deserialize)]
struct TwoFactorClaims {
    jti: String,
    typ: String,
    sub: String,
    uid: String,
    #[serde(default)]
    dev: Option<String>,
    exp: usize,
    iat: usize,
}

fn two_factor_typ(kind: TwoFactorTokenKind) -> &'static str {
    match kind {
        TwoFactorTokenKind::Verify => "2fa_verify",
        TwoFactorTokenKind::Setup => "2fa_setup",
    }
}

pub struct JwtTokenService {
    secret: Vec<u8>,
    access_ttl_seconds: i64,
}

impl JwtTokenService {
    pub fn new(secret: impl Into<Vec<u8>>, access_ttl_seconds: i64) -> Self {
        Self {
            secret: secret.into(),
            access_ttl_seconds,
        }
    }
}

impl TokenService for JwtTokenService {
    fn issue_access_token(
        &self,
        session_id: Uuid,
        user_id: Uuid,
        username: &str,
        role: crate::domain::entities::UserRole,
    ) -> Result<String, DomainError> {
        let now = Utc::now().timestamp();
        let exp = now + self.access_ttl_seconds;
        let claims = AccessClaims {
            typ: "access".to_string(),
            sub: username.to_string(),
            uid: user_id.to_string(),
            sid: session_id.to_string(),
            role: role.as_str().to_string(),
            exp: usize::try_from(exp).unwrap_or(0),
            iat: usize::try_from(now).unwrap_or(0),
        };
        let key = EncodingKey::from_secret(&self.secret)
            .map_err(|e| DomainError::Internal(format!("JWT key error: {e}")))?;
        encode(&Header::default(), &claims, &key)
            .map_err(|e| DomainError::Internal(format!("JWT encode error: {e}")))
    }

    fn verify_access_token(
        &self,
        token: &str,
    ) -> Result<crate::domain::entities::AccessTokenClaims, DomainError> {
        let validation = Validation {
            leeway: 5,
            ..Default::default()
        };
        let key = DecodingKey::from_secret(&self.secret)
            .map_err(|e| DomainError::Internal(format!("JWT key error: {e}")))?;
        let data =
            decode::<AccessClaims>(token, &key, &validation).map_err(|e| match e.kind() {
                ErrorKind::ExpiredSignature => DomainError::TokenExpired,
                _ => DomainError::Unauthorized,
            })?;

        if data.claims.typ != "access" {
            return Err(DomainError::Unauthorized);
        }

        let session_id =
            Uuid::parse_str(&data.claims.sid).map_err(|_| DomainError::Unauthorized)?;
        let user_id = Uuid::parse_str(&data.claims.uid).map_err(|_| DomainError::Unauthorized)?;
        let role = crate::domain::entities::UserRole::parse(&data.claims.role)
            .map_err(|_| DomainError::Unauthorized)?;
        Ok(crate::domain::entities::AccessTokenClaims {
            session_id,
            user_id,
            username: data.claims.sub,
            role,
        })
    }

    fn issue_two_factor_token(
        &self,
        user_id: Uuid,
        username: &str,
        device_name: Option<&str>,
        kind: TwoFactorTokenKind,
        ttl_seconds: i64,
    ) -> Result<String, DomainError> {
        let now = Utc::now().timestamp();
        let exp = now + ttl_seconds;
        let claims = TwoFactorClaims {
            jti: Uuid::now_v7().to_string(),
            typ: two_factor_typ(kind).to_string(),
            sub: username.to_string(),
            uid: user_id.to_string(),
            dev: device_name.map(ToString::to_string),
            exp: usize::try_from(exp).unwrap_or(0),
            iat: usize::try_from(now).unwrap_or(0),
        };
        let key = EncodingKey::from_secret(&self.secret)
            .map_err(|e| DomainError::Internal(format!("2FA JWT key error: {e}")))?;
        encode(&Header::default(), &claims, &key)
            .map_err(|e| DomainError::Internal(format!("2FA JWT encode error: {e}")))
    }

    fn verify_two_factor_token(
        &self,
        token: &str,
        expected_kind: TwoFactorTokenKind,
    ) -> Result<TwoFactorTokenClaims, DomainError> {
        let validation = Validation {
            leeway: 5,
            ..Default::default()
        };
        let key = DecodingKey::from_secret(&self.secret)
            .map_err(|e| DomainError::Internal(format!("2FA JWT key error: {e}")))?;
        let data = decode::<TwoFactorClaims>(token, &key, &validation)
            .map_err(|_| DomainError::TwoFactorChallengeExpired)?;

        if data.claims.typ != two_factor_typ(expected_kind) {
            return Err(DomainError::TwoFactorChallengeExpired);
        }

        let jti = Uuid::parse_str(&data.claims.jti)
            .map_err(|_| DomainError::TwoFactorChallengeExpired)?;
        let user_id = Uuid::parse_str(&data.claims.uid)
            .map_err(|_| DomainError::TwoFactorChallengeExpired)?;
        let exp_ts =
            i64::try_from(data.claims.exp).map_err(|_| DomainError::TwoFactorChallengeExpired)?;
        let expires_at = chrono::DateTime::from_timestamp(exp_ts, 0)
            .ok_or(DomainError::TwoFactorChallengeExpired)?;
        Ok(TwoFactorTokenClaims {
            jti,
            user_id,
            username: data.claims.sub,
            device_name: data.claims.dev,
            kind: expected_kind,
            expires_at,
        })
    }

    fn generate_refresh_token(&self) -> String {
        let mut bytes = [0u8; 32];
        rand::rng().fill_bytes(&mut bytes);
        format!("rt_{}", hex::encode(bytes))
    }

    fn generate_invite_token(&self) -> String {
        let mut bytes = [0u8; 24];
        rand::rng().fill_bytes(&mut bytes);
        format!("inv_{}", hex::encode(bytes))
    }

    fn generate_api_token(&self) -> String {
        let mut bytes = [0u8; 32];
        rand::rng().fill_bytes(&mut bytes);
        format!("pat_{}", hex::encode(bytes))
    }

    fn hash_refresh_token(&self, token: &str) -> String {
        let mut hasher = Sha256::new();
        hasher.update(token.as_bytes());
        hex::encode(hasher.finalize())
    }

    fn sign_unlock_cookie(&self, slug: &str, ttl_seconds: i64) -> Result<String, DomainError> {
        self.sign_hmac_token(&format!("unlock:{slug}"), ttl_seconds)
    }

    fn verify_unlock_cookie(&self, cookie_value: &str, expected_slug: &str) -> bool {
        self.verify_hmac_token(cookie_value, &format!("unlock:{expected_slug}"))
    }

    fn sign_download_ticket(
        &self,
        relative_path: &str,
        ttl_seconds: i64,
    ) -> Result<String, DomainError> {
        self.sign_hmac_token(&format!("dl:{relative_path}"), ttl_seconds)
    }

    fn verify_download_ticket(&self, ticket: &str, expected_path: &str) -> bool {
        self.verify_hmac_token(ticket, &format!("dl:{expected_path}"))
    }
}

impl JwtTokenService {
    fn sign_hmac_token(&self, subject: &str, ttl_seconds: i64) -> Result<String, DomainError> {
        let exp = Utc::now().timestamp() + ttl_seconds;
        let payload = format!("{subject}:{exp}");
        let mut mac = HmacSha256::new_from_slice(&self.secret)
            .map_err(|e| DomainError::Internal(format!("HMAC init error: {e}")))?;
        mac.update(payload.as_bytes());
        let sig = hex::encode(mac.finalize().into_bytes());
        Ok(format!("{exp}.{sig}"))
    }

    fn verify_hmac_token(&self, token: &str, expected_subject: &str) -> bool {
        let Some((exp_str, sig_hex)) = token.split_once('.') else {
            return false;
        };
        let Ok(exp) = exp_str.parse::<i64>() else {
            return false;
        };
        if Utc::now().timestamp() >= exp {
            return false;
        }
        let Ok(sig_bytes) = hex::decode(sig_hex) else {
            return false;
        };
        let payload = format!("{expected_subject}:{exp}");
        let Ok(mut mac) = HmacSha256::new_from_slice(&self.secret) else {
            return false;
        };
        mac.update(payload.as_bytes());
        mac.verify_slice(&sig_bytes).is_ok()
    }
}

#[derive(Clone)]
pub struct TwoFactorCryptoAdapter {
    totp: TotpService,
    public_base_url: String,
    allowed_origins: Vec<String>,
    allow_localhost_webauthn_origins: bool,
}

impl TwoFactorCryptoAdapter {
    pub fn new(
        master_secret: &[u8],
        issuer: impl Into<String>,
        public_base_url: String,
        allowed_origins: Vec<String>,
        allow_localhost_webauthn_origins: bool,
    ) -> Self {
        Self {
            totp: TotpService::new(master_secret, issuer),
            public_base_url,
            allowed_origins,
            allow_localhost_webauthn_origins,
        }
    }
}

impl TwoFactorCryptoPort for TwoFactorCryptoAdapter {
    fn generate_totp_secret(&self) -> Result<(String, String), DomainError> {
        self.totp.generate_secret()
    }

    fn build_otpauth_uri(&self, username: &str, base32_secret: &str) -> String {
        self.totp.build_otpauth_uri(username, base32_secret)
    }

    fn render_qr_svg(&self, otpauth_uri: &str) -> Result<String, DomainError> {
        self.totp.render_qr_svg(otpauth_uri)
    }

    fn verify_totp_code(
        &self,
        encrypted_secret: &str,
        code: &str,
        unix_timestamp: i64,
        last_used_step: Option<i64>,
    ) -> Result<Option<i64>, DomainError> {
        self.totp
            .verify_code(encrypted_secret, code, unix_timestamp, last_used_step)
    }

    fn generate_recovery_codes(&self, user_id: Uuid, count: usize) -> Vec<(String, String)> {
        self.totp.generate_recovery_codes(user_id, count)
    }

    fn hash_recovery_code(&self, user_id: Uuid, raw_code: &str) -> String {
        self.totp.hash_recovery_code(user_id, raw_code)
    }

    fn generate_webauthn_challenge(&self) -> String {
        webauthn::generate_challenge()
    }

    fn resolve_rp_id_and_origin(
        &self,
        origin_header: Option<&str>,
    ) -> Result<(String, String), DomainError> {
        webauthn::resolve_rp_id_and_origin(
            origin_header,
            &self.public_base_url,
            &self.allowed_origins,
            self.allow_localhost_webauthn_origins,
        )
    }

    fn verify_webauthn_registration(
        &self,
        expected_challenge: &str,
        expected_origin: &str,
        expected_rp_id: &str,
        client_data_json_b64: &str,
        attestation_object_b64: &str,
    ) -> Result<VerifiedRegistrationData, DomainError> {
        let verified = webauthn::verify_registration(
            expected_challenge,
            expected_origin,
            expected_rp_id,
            client_data_json_b64,
            attestation_object_b64,
        )?;
        Ok(VerifiedRegistrationData {
            credential_id: verified.credential_id,
            public_key_cose: verified.public_key_cose,
            sign_count: verified.sign_count,
        })
    }

    fn verify_webauthn_assertion(
        &self,
        expected_challenge: &str,
        expected_origin: &str,
        expected_rp_id: &str,
        stored_public_key_cose: &[u8],
        stored_sign_count: u32,
        client_data_json_b64: &str,
        authenticator_data_b64: &str,
        signature_b64: &str,
    ) -> Result<VerifiedAssertionData, DomainError> {
        let verified = webauthn::verify_assertion(
            expected_challenge,
            expected_origin,
            expected_rp_id,
            stored_public_key_cose,
            stored_sign_count,
            client_data_json_b64,
            authenticator_data_b64,
            signature_b64,
        )?;
        Ok(VerifiedAssertionData {
            new_sign_count: verified.new_sign_count,
        })
    }
}

#[cfg(test)]
mod tests;
