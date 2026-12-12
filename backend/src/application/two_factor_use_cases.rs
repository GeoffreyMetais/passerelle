use crate::application::auth_use_cases::{AuthTokensResult, AuthUseCases};
use crate::domain::entities::{
    TwoFactorTokenKind, UserTotpConfig, WebAuthnChallenge, WebAuthnChallengePurpose,
    WebAuthnCredential,
};
use crate::domain::errors::DomainError;
use crate::domain::ports::{
    PasswordHasher, TokenService, TwoFactorCryptoPort, TwoFactorRepository, UserRepository,
};
use base64::Engine;
use base64::engine::general_purpose::URL_SAFE_NO_PAD;
use chrono::{DateTime, Duration, Utc};
use serde::{Deserialize, Serialize};
use std::sync::Arc;
use uuid::Uuid;

pub const TWO_FACTOR_VERIFY_TTL_SECONDS: i64 = 300;
pub const TWO_FACTOR_SETUP_TTL_SECONDS: i64 = 600;
pub const WEBAUTHN_CHALLENGE_TTL_SECONDS: i64 = 300;
pub const RECOVERY_CODES_COUNT: usize = 8;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub enum TwoFactorMethod {
    Totp,
    Webauthn,
    RecoveryCode,
}

#[derive(Debug, Clone, Serialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct SecurityKeyDto {
    pub id: Uuid,
    pub name: String,
    pub created_at: DateTime<Utc>,
    pub last_used_at: Option<DateTime<Utc>>,
}

impl From<WebAuthnCredential> for SecurityKeyDto {
    fn from(c: WebAuthnCredential) -> Self {
        Self {
            id: c.id,
            name: c.name,
            created_at: c.created_at,
            last_used_at: c.last_used_at,
        }
    }
}

#[derive(Debug, Clone, Serialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct TwoFactorStatusDto {
    pub two_factor_enabled: bool,
    pub totp_enabled: bool,
    pub recovery_codes_remaining: u32,
    pub require_two_factor: bool,
    pub global_require_two_factor: bool,
    pub security_keys: Vec<SecurityKeyDto>,
}

#[derive(Debug, Clone, Serialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct TotpSetupDto {
    pub secret: String,
    pub otpauth_uri: String,
    pub qr_svg: String,
}

#[derive(Debug, Clone, Serialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct RecoveryCodesDto {
    pub recovery_codes: Vec<String>,
}

#[derive(Debug, Clone, Serialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct RegisterSecurityKeyResultDto {
    pub security_key: SecurityKeyDto,
    pub recovery_codes: Vec<String>,
}

#[derive(Debug, Clone, Serialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct OnboardingCompleteDto {
    pub auth: AuthTokensResult,
    pub recovery_codes: Vec<String>,
}

#[derive(Debug, Clone, Serialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct SecurityPolicyDto {
    pub require_two_factor_global: bool,
}

#[derive(Debug, Clone, Serialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct WebAuthnRpDto {
    pub name: String,
    pub id: String,
}

#[derive(Debug, Clone, Serialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct WebAuthnUserDto {
    pub id: String,
    pub name: String,
    pub display_name: String,
}

#[derive(Debug, Clone, Serialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct WebAuthnPubKeyCredParamDto {
    #[serde(rename = "type")]
    pub kind: String,
    pub alg: i32,
}

#[derive(Debug, Clone, Serialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct WebAuthnCredentialDescriptorDto {
    #[serde(rename = "type")]
    pub kind: String,
    pub id: String,
    #[serde(default)]
    pub transports: Vec<String>,
}

#[derive(Debug, Clone, Serialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct WebAuthnAuthenticatorSelectionDto {
    pub resident_key: String,
    pub user_verification: String,
}

#[derive(Debug, Clone, Serialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct WebAuthnCreationOptionsDto {
    pub challenge: String,
    pub rp: WebAuthnRpDto,
    pub user: WebAuthnUserDto,
    pub pub_key_cred_params: Vec<WebAuthnPubKeyCredParamDto>,
    pub exclude_credentials: Vec<WebAuthnCredentialDescriptorDto>,
    pub authenticator_selection: WebAuthnAuthenticatorSelectionDto,
    pub timeout: u64,
    pub attestation: String,
}

#[derive(Debug, Clone, Serialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct WebAuthnRegisterStartDto {
    pub challenge_id: Uuid,
    pub options: WebAuthnCreationOptionsDto,
}

#[derive(Debug, Clone, Serialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct WebAuthnRequestOptionsDto {
    pub challenge: String,
    pub rp_id: String,
    pub allow_credentials: Vec<WebAuthnCredentialDescriptorDto>,
    pub timeout: u64,
    pub user_verification: String,
}

#[derive(Debug, Clone, Serialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct WebAuthnAuthenticateStartDto {
    pub challenge_id: Uuid,
    pub options: WebAuthnRequestOptionsDto,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct VerifyTwoFactorCommand {
    pub challenge_token: String,
    pub method: TwoFactorMethod,
    pub code: String,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ChallengeTokenCommand {
    pub challenge_token: String,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ConfirmTotpCommand {
    pub code: String,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct OnboardingTotpConfirmCommand {
    pub challenge_token: String,
    pub code: String,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct PasswordConfirmCommand {
    pub current_password: String,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct WebAuthnRegisterFinishCommand {
    pub challenge_id: Uuid,
    pub name: String,
    pub credential_id: String,
    pub client_data_json: String,
    pub attestation_object: String,
    #[serde(default)]
    pub transports: Vec<String>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct OnboardingWebAuthnFinishCommand {
    pub challenge_token: String,
    pub challenge_id: Uuid,
    pub name: String,
    pub credential_id: String,
    pub client_data_json: String,
    pub attestation_object: String,
    #[serde(default)]
    pub transports: Vec<String>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct WebAuthnAuthenticateFinishCommand {
    pub challenge_token: String,
    pub challenge_id: Uuid,
    pub credential_id: String,
    pub client_data_json: String,
    pub authenticator_data: String,
    pub signature: String,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct UpdateSecurityPolicyCommand {
    pub require_two_factor_global: bool,
}

#[derive(Clone)]
pub struct TwoFactorUseCases {
    user_repo: Arc<dyn UserRepository>,
    two_factor_repo: Arc<dyn TwoFactorRepository>,
    hasher: Arc<dyn PasswordHasher>,
    token_service: Arc<dyn TokenService>,
    crypto: Arc<dyn TwoFactorCryptoPort>,
    auth: AuthUseCases,
}

impl TwoFactorUseCases {
    pub fn new(
        user_repo: Arc<dyn UserRepository>,
        two_factor_repo: Arc<dyn TwoFactorRepository>,
        hasher: Arc<dyn PasswordHasher>,
        token_service: Arc<dyn TokenService>,
        crypto: Arc<dyn TwoFactorCryptoPort>,
        auth: AuthUseCases,
    ) -> Self {
        Self {
            user_repo,
            two_factor_repo,
            hasher,
            token_service,
            crypto,
            auth,
        }
    }

    pub async fn get_status(&self, user_id: Uuid) -> Result<TwoFactorStatusDto, DomainError> {
        let user = self
            .user_repo
            .find_by_id(user_id)
            .await?
            .ok_or(DomainError::NotFound)?;
        let summary = self.two_factor_repo.get_summary(user_id).await?;
        let keys = self
            .two_factor_repo
            .list_webauthn_credentials(user_id)
            .await?;
        let global_req = self.two_factor_repo.get_global_require_2fa().await?;

        Ok(TwoFactorStatusDto {
            two_factor_enabled: summary.is_enabled(),
            totp_enabled: summary.totp_enabled,
            recovery_codes_remaining: summary.recovery_codes_remaining,
            require_two_factor: user.require_2fa,
            global_require_two_factor: global_req,
            security_keys: keys.into_iter().map(SecurityKeyDto::from).collect(),
        })
    }

    pub async fn setup_totp(&self, user_id: Uuid) -> Result<TotpSetupDto, DomainError> {
        let user = self
            .user_repo
            .find_by_id(user_id)
            .await?
            .ok_or(DomainError::NotFound)?;
        if let Some(existing) = self.two_factor_repo.get_totp(user_id).await?
            && existing.is_enabled
        {
            return Err(DomainError::InvalidOperation(
                "TOTP is already enabled.".to_string(),
            ));
        }

        let (secret, encrypted) = self.crypto.generate_totp_secret()?;
        let now = Utc::now();
        self.two_factor_repo
            .upsert_pending_totp(&UserTotpConfig {
                user_id,
                secret_encrypted: encrypted,
                is_enabled: false,
                last_used_step: None,
                created_at: now,
                confirmed_at: None,
            })
            .await?;

        let otpauth_uri = self
            .crypto
            .build_otpauth_uri(user.username.as_str(), &secret);
        let qr_svg = self.crypto.render_qr_svg(&otpauth_uri)?;

        Ok(TotpSetupDto {
            secret,
            otpauth_uri,
            qr_svg,
        })
    }

    pub async fn confirm_totp(
        &self,
        user_id: Uuid,
        code: &str,
    ) -> Result<RecoveryCodesDto, DomainError> {
        let now = Utc::now();
        let pending = self
            .two_factor_repo
            .get_totp(user_id)
            .await?
            .ok_or_else(|| DomainError::InvalidOperation("No pending TOTP setup.".to_string()))?;
        if pending.is_enabled {
            return Err(DomainError::InvalidOperation(
                "TOTP is already enabled.".to_string(),
            ));
        }

        let matched_step = self
            .crypto
            .verify_totp_code(&pending.secret_encrypted, code, now.timestamp(), None)?
            .ok_or(DomainError::InvalidTwoFactorCode)?;

        let had_recovery_codes = self
            .two_factor_repo
            .count_unused_recovery_codes(user_id)
            .await?
            > 0;

        let enabled = self
            .two_factor_repo
            .enable_totp(user_id, matched_step, now)
            .await?;
        if !enabled {
            return Err(DomainError::InvalidOperation(
                "TOTP is already enabled.".to_string(),
            ));
        }

        let recovery_codes = if had_recovery_codes {
            Vec::new()
        } else {
            self.issue_fresh_recovery_codes(user_id, now).await?
        };

        Ok(RecoveryCodesDto { recovery_codes })
    }

    pub async fn disable_totp(
        &self,
        user_id: Uuid,
        current_password: &str,
    ) -> Result<(), DomainError> {
        let user = self
            .user_repo
            .find_by_id(user_id)
            .await?
            .ok_or(DomainError::NotFound)?;

        if !self
            .hasher
            .verify_password(current_password, &user.password_hash)?
        {
            return Err(DomainError::InvalidPassword);
        }

        let summary = self.two_factor_repo.get_summary(user_id).await?;
        let enforced = user.require_2fa || self.two_factor_repo.get_global_require_2fa().await?;
        if enforced && summary.security_key_count == 0 {
            return Err(DomainError::TwoFactorRequired);
        }

        self.two_factor_repo.delete_totp(user_id).await?;
        if summary.security_key_count == 0 {
            self.two_factor_repo.delete_recovery_codes(user_id).await?;
        }
        Ok(())
    }

    pub async fn regenerate_recovery_codes(
        &self,
        user_id: Uuid,
        current_password: &str,
    ) -> Result<RecoveryCodesDto, DomainError> {
        let user = self
            .user_repo
            .find_by_id(user_id)
            .await?
            .ok_or(DomainError::NotFound)?;

        if !self
            .hasher
            .verify_password(current_password, &user.password_hash)?
        {
            return Err(DomainError::InvalidPassword);
        }

        let summary = self.two_factor_repo.get_summary(user_id).await?;
        if !summary.is_enabled() {
            return Err(DomainError::InvalidOperation(
                "Two-factor authentication is not enabled.".to_string(),
            ));
        }

        let codes = self.issue_fresh_recovery_codes(user_id, Utc::now()).await?;
        Ok(RecoveryCodesDto {
            recovery_codes: codes,
        })
    }

    pub async fn start_webauthn_registration(
        &self,
        user_id: Uuid,
        origin_header: Option<&str>,
    ) -> Result<WebAuthnRegisterStartDto, DomainError> {
        let user = self
            .user_repo
            .find_by_id(user_id)
            .await?
            .ok_or(DomainError::NotFound)?;
        let (rp_id, origin) = self.crypto.resolve_rp_id_and_origin(origin_header)?;
        let existing_keys = self
            .two_factor_repo
            .list_webauthn_credentials(user_id)
            .await?;

        let now = Utc::now();
        let challenge_id = Uuid::now_v7();
        let challenge = self.crypto.generate_webauthn_challenge();

        self.two_factor_repo
            .create_webauthn_challenge(&WebAuthnChallenge {
                id: challenge_id,
                user_id,
                purpose: WebAuthnChallengePurpose::Register,
                challenge: challenge.clone(),
                rp_id: rp_id.clone(),
                origin,
                expires_at: now + Duration::seconds(WEBAUTHN_CHALLENGE_TTL_SECONDS),
                created_at: now,
            })
            .await?;

        let exclude_credentials = existing_keys
            .into_iter()
            .map(|k| WebAuthnCredentialDescriptorDto {
                kind: "public-key".to_string(),
                id: k.credential_id,
                transports: k.transports,
            })
            .collect();

        Ok(WebAuthnRegisterStartDto {
            challenge_id,
            options: WebAuthnCreationOptionsDto {
                challenge,
                rp: WebAuthnRpDto {
                    name: "Passerelle".to_string(),
                    id: rp_id,
                },
                user: WebAuthnUserDto {
                    id: URL_SAFE_NO_PAD.encode(user.id.as_bytes()),
                    name: user.username.as_str().to_string(),
                    display_name: user.username.as_str().to_string(),
                },
                pub_key_cred_params: vec![
                    WebAuthnPubKeyCredParamDto {
                        kind: "public-key".to_string(),
                        alg: -7, // ES256
                    },
                    WebAuthnPubKeyCredParamDto {
                        kind: "public-key".to_string(),
                        alg: -8, // EdDSA
                    },
                    WebAuthnPubKeyCredParamDto {
                        kind: "public-key".to_string(),
                        alg: -257, // RS256
                    },
                ],
                exclude_credentials,
                authenticator_selection: WebAuthnAuthenticatorSelectionDto {
                    resident_key: "discouraged".to_string(),
                    user_verification: "preferred".to_string(),
                },
                timeout: 60_000,
                attestation: "none".to_string(),
            },
        })
    }

    pub async fn finish_webauthn_registration(
        &self,
        user_id: Uuid,
        cmd: WebAuthnRegisterFinishCommand,
    ) -> Result<RegisterSecurityKeyResultDto, DomainError> {
        let name = validate_key_name(&cmd.name)?;
        let now = Utc::now();
        let challenge = self
            .two_factor_repo
            .consume_webauthn_challenge(
                cmd.challenge_id,
                user_id,
                WebAuthnChallengePurpose::Register,
                now,
            )
            .await?
            .ok_or(DomainError::TwoFactorChallengeExpired)?;

        let verified = self.crypto.verify_webauthn_registration(
            &challenge.challenge,
            &challenge.origin,
            &challenge.rp_id,
            &cmd.client_data_json,
            &cmd.attestation_object,
        )?;

        if !cmd.credential_id.trim().is_empty()
            && cmd.credential_id.trim().trim_end_matches('=') != verified.credential_id
        {
            return Err(DomainError::ValidationError(
                "WebAuthn credential ID mismatch.".to_string(),
            ));
        }

        let had_recovery_codes = self
            .two_factor_repo
            .count_unused_recovery_codes(user_id)
            .await?
            > 0;

        let cred = WebAuthnCredential {
            id: Uuid::now_v7(),
            user_id,
            credential_id: verified.credential_id,
            name,
            public_key_cose: verified.public_key_cose,
            sign_count: verified.sign_count,
            transports: cmd.transports,
            created_at: now,
            last_used_at: None,
        };
        self.two_factor_repo
            .create_webauthn_credential(&cred)
            .await?;

        let recovery_codes = if had_recovery_codes {
            Vec::new()
        } else {
            self.issue_fresh_recovery_codes(user_id, now).await?
        };

        Ok(RegisterSecurityKeyResultDto {
            security_key: SecurityKeyDto::from(cred),
            recovery_codes,
        })
    }

    pub async fn delete_security_key(
        &self,
        user_id: Uuid,
        key_id: Uuid,
    ) -> Result<(), DomainError> {
        let user = self
            .user_repo
            .find_by_id(user_id)
            .await?
            .ok_or(DomainError::NotFound)?;
        let summary = self.two_factor_repo.get_summary(user_id).await?;
        let enforced = user.require_2fa || self.two_factor_repo.get_global_require_2fa().await?;

        let keys = self
            .two_factor_repo
            .list_webauthn_credentials(user_id)
            .await?;
        if !keys.iter().any(|k| k.id == key_id) {
            return Err(DomainError::SecurityKeyNotFound);
        }

        let remaining_keys = keys.len().saturating_sub(1);
        if enforced && !summary.totp_enabled && remaining_keys == 0 {
            return Err(DomainError::TwoFactorRequired);
        }

        let deleted = self
            .two_factor_repo
            .delete_webauthn_credential(user_id, key_id)
            .await?;
        if !deleted {
            return Err(DomainError::SecurityKeyNotFound);
        }

        if !summary.totp_enabled && remaining_keys == 0 {
            self.two_factor_repo.delete_recovery_codes(user_id).await?;
        }
        Ok(())
    }

    pub async fn verify_login_code(
        &self,
        cmd: VerifyTwoFactorCommand,
    ) -> Result<AuthTokensResult, DomainError> {
        let claims = self
            .verify_unconsumed_token(&cmd.challenge_token, TwoFactorTokenKind::Verify)
            .await?;
        let user = self
            .user_repo
            .find_by_id(claims.user_id)
            .await?
            .ok_or(DomainError::Unauthorized)?;
        if !user.is_active {
            return Err(DomainError::AccountDisabled);
        }

        let now = Utc::now();
        match cmd.method {
            TwoFactorMethod::Totp => {
                let totp = self
                    .two_factor_repo
                    .get_totp(user.id)
                    .await?
                    .filter(|t| t.is_enabled)
                    .ok_or(DomainError::InvalidTwoFactorCode)?;
                let matched_step = self
                    .crypto
                    .verify_totp_code(
                        &totp.secret_encrypted,
                        &cmd.code,
                        now.timestamp(),
                        totp.last_used_step,
                    )?
                    .ok_or(DomainError::InvalidTwoFactorCode)?;
                let advanced = self
                    .two_factor_repo
                    .update_totp_last_used_step(user.id, matched_step)
                    .await?;
                if !advanced {
                    return Err(DomainError::InvalidTwoFactorCode);
                }
            }
            TwoFactorMethod::RecoveryCode => {
                let code_hash = self.crypto.hash_recovery_code(user.id, &cmd.code);
                let consumed = self
                    .two_factor_repo
                    .consume_recovery_code(user.id, &code_hash, now)
                    .await?;
                if !consumed {
                    return Err(DomainError::InvalidTwoFactorCode);
                }
            }
            TwoFactorMethod::Webauthn => {
                return Err(DomainError::ValidationError(
                    "Use WebAuthn endpoints to verify a security key.".to_string(),
                ));
            }
        }

        self.consume_token(&claims, now).await?;
        self.auth
            .issue_session_for_user(&user, claims.device_name)
            .await
    }

    pub async fn start_login_webauthn(
        &self,
        challenge_token: &str,
        origin_header: Option<&str>,
    ) -> Result<WebAuthnAuthenticateStartDto, DomainError> {
        let claims = self
            .verify_unconsumed_token(challenge_token, TwoFactorTokenKind::Verify)
            .await?;
        let user = self
            .user_repo
            .find_by_id(claims.user_id)
            .await?
            .ok_or(DomainError::Unauthorized)?;
        if !user.is_active {
            return Err(DomainError::AccountDisabled);
        }

        let keys = self
            .two_factor_repo
            .list_webauthn_credentials(user.id)
            .await?;
        if keys.is_empty() {
            return Err(DomainError::SecurityKeyNotFound);
        }

        let (rp_id, origin) = self.crypto.resolve_rp_id_and_origin(origin_header)?;
        let now = Utc::now();
        let challenge_id = Uuid::now_v7();
        let challenge = self.crypto.generate_webauthn_challenge();

        self.two_factor_repo
            .create_webauthn_challenge(&WebAuthnChallenge {
                id: challenge_id,
                user_id: user.id,
                purpose: WebAuthnChallengePurpose::Authenticate,
                challenge: challenge.clone(),
                rp_id: rp_id.clone(),
                origin,
                expires_at: now + Duration::seconds(WEBAUTHN_CHALLENGE_TTL_SECONDS),
                created_at: now,
            })
            .await?;

        let allow_credentials = keys
            .into_iter()
            .map(|k| WebAuthnCredentialDescriptorDto {
                kind: "public-key".to_string(),
                id: k.credential_id,
                transports: k.transports,
            })
            .collect();

        Ok(WebAuthnAuthenticateStartDto {
            challenge_id,
            options: WebAuthnRequestOptionsDto {
                challenge,
                rp_id,
                allow_credentials,
                timeout: 60_000,
                // Second-factor ceremony after password login: prefer UV when available,
                // while enforcing UP on the server so basic U2F/FIDO2 keys remain usable.
                user_verification: "preferred".to_string(),
            },
        })
    }

    pub async fn finish_login_webauthn(
        &self,
        cmd: WebAuthnAuthenticateFinishCommand,
    ) -> Result<AuthTokensResult, DomainError> {
        let claims = self
            .verify_unconsumed_token(&cmd.challenge_token, TwoFactorTokenKind::Verify)
            .await?;
        let user = self
            .user_repo
            .find_by_id(claims.user_id)
            .await?
            .ok_or(DomainError::Unauthorized)?;
        if !user.is_active {
            return Err(DomainError::AccountDisabled);
        }

        let now = Utc::now();
        let challenge = self
            .two_factor_repo
            .consume_webauthn_challenge(
                cmd.challenge_id,
                user.id,
                WebAuthnChallengePurpose::Authenticate,
                now,
            )
            .await?
            .ok_or(DomainError::TwoFactorChallengeExpired)?;

        let normalized_cred_id = cmd.credential_id.trim().trim_end_matches('=');
        let cred = self
            .two_factor_repo
            .find_webauthn_by_credential_id(user.id, normalized_cred_id)
            .await?
            .ok_or(DomainError::InvalidTwoFactorCode)?;

        let verified = self.crypto.verify_webauthn_assertion(
            &challenge.challenge,
            &challenge.origin,
            &challenge.rp_id,
            &cred.public_key_cose,
            cred.sign_count,
            &cmd.client_data_json,
            &cmd.authenticator_data,
            &cmd.signature,
        )?;

        self.two_factor_repo
            .update_webauthn_usage(cred.id, verified.new_sign_count, now)
            .await?;

        self.consume_token(&claims, now).await?;
        self.auth
            .issue_session_for_user(&user, claims.device_name)
            .await
    }

    pub async fn onboarding_setup_totp(
        &self,
        challenge_token: &str,
    ) -> Result<TotpSetupDto, DomainError> {
        let claims = self
            .verify_unconsumed_token(challenge_token, TwoFactorTokenKind::Setup)
            .await?;
        self.setup_totp(claims.user_id).await
    }

    pub async fn onboarding_confirm_totp(
        &self,
        cmd: OnboardingTotpConfirmCommand,
    ) -> Result<OnboardingCompleteDto, DomainError> {
        let claims = self
            .verify_unconsumed_token(&cmd.challenge_token, TwoFactorTokenKind::Setup)
            .await?;
        let user = self
            .user_repo
            .find_by_id(claims.user_id)
            .await?
            .ok_or(DomainError::Unauthorized)?;
        if !user.is_active {
            return Err(DomainError::AccountDisabled);
        }

        let codes = self.confirm_totp(user.id, &cmd.code).await?;
        self.consume_token(&claims, Utc::now()).await?;
        let auth = self
            .auth
            .issue_session_for_user(&user, claims.device_name)
            .await?;

        Ok(OnboardingCompleteDto {
            auth,
            recovery_codes: codes.recovery_codes,
        })
    }

    pub async fn onboarding_start_webauthn(
        &self,
        challenge_token: &str,
        origin_header: Option<&str>,
    ) -> Result<WebAuthnRegisterStartDto, DomainError> {
        let claims = self
            .verify_unconsumed_token(challenge_token, TwoFactorTokenKind::Setup)
            .await?;
        self.start_webauthn_registration(claims.user_id, origin_header)
            .await
    }

    pub async fn onboarding_finish_webauthn(
        &self,
        cmd: OnboardingWebAuthnFinishCommand,
    ) -> Result<OnboardingCompleteDto, DomainError> {
        let claims = self
            .verify_unconsumed_token(&cmd.challenge_token, TwoFactorTokenKind::Setup)
            .await?;
        let user = self
            .user_repo
            .find_by_id(claims.user_id)
            .await?
            .ok_or(DomainError::Unauthorized)?;
        if !user.is_active {
            return Err(DomainError::AccountDisabled);
        }

        let reg = self
            .finish_webauthn_registration(
                user.id,
                WebAuthnRegisterFinishCommand {
                    challenge_id: cmd.challenge_id,
                    name: cmd.name,
                    credential_id: cmd.credential_id,
                    client_data_json: cmd.client_data_json,
                    attestation_object: cmd.attestation_object,
                    transports: cmd.transports,
                },
            )
            .await?;

        self.consume_token(&claims, Utc::now()).await?;
        let auth = self
            .auth
            .issue_session_for_user(&user, claims.device_name)
            .await?;

        Ok(OnboardingCompleteDto {
            auth,
            recovery_codes: reg.recovery_codes,
        })
    }

    pub async fn get_security_policy(&self) -> Result<SecurityPolicyDto, DomainError> {
        let require_two_factor_global = self.two_factor_repo.get_global_require_2fa().await?;
        Ok(SecurityPolicyDto {
            require_two_factor_global,
        })
    }

    pub async fn update_security_policy(
        &self,
        actor_id: Uuid,
        require_two_factor_global: bool,
    ) -> Result<SecurityPolicyDto, DomainError> {
        if require_two_factor_global {
            let summary = self.two_factor_repo.get_summary(actor_id).await?;
            if !summary.is_enabled() {
                return Err(DomainError::TwoFactorRequired);
            }
        }
        self.two_factor_repo
            .set_global_require_2fa(require_two_factor_global, Utc::now())
            .await?;
        Ok(SecurityPolicyDto {
            require_two_factor_global,
        })
    }

    async fn verify_unconsumed_token(
        &self,
        token: &str,
        expected_kind: TwoFactorTokenKind,
    ) -> Result<crate::domain::entities::TwoFactorTokenClaims, DomainError> {
        let claims = self
            .token_service
            .verify_two_factor_token(token, expected_kind)?;
        if self
            .two_factor_repo
            .is_two_factor_token_consumed(claims.jti)
            .await?
        {
            return Err(DomainError::TwoFactorChallengeExpired);
        }
        Ok(claims)
    }

    async fn consume_token(
        &self,
        claims: &crate::domain::entities::TwoFactorTokenClaims,
        now: DateTime<Utc>,
    ) -> Result<(), DomainError> {
        let consumed = self
            .two_factor_repo
            .consume_two_factor_token(claims.jti, claims.expires_at, now)
            .await?;
        if !consumed {
            return Err(DomainError::TwoFactorChallengeExpired);
        }
        Ok(())
    }

    async fn issue_fresh_recovery_codes(
        &self,
        user_id: Uuid,
        now: DateTime<Utc>,
    ) -> Result<Vec<String>, DomainError> {
        let pairs = self
            .crypto
            .generate_recovery_codes(user_id, RECOVERY_CODES_COUNT);
        let hashes: Vec<String> = pairs.iter().map(|(_, h)| h.clone()).collect();
        self.two_factor_repo
            .replace_recovery_codes(user_id, &hashes, now)
            .await?;
        Ok(pairs.into_iter().map(|(p, _)| p).collect())
    }
}

fn validate_key_name(raw: &str) -> Result<String, DomainError> {
    let trimmed = raw.trim();
    if trimmed.is_empty() || trimmed.len() > 64 {
        return Err(DomainError::ValidationError(
            "Security key name must be between 1 and 64 characters.".to_string(),
        ));
    }
    Ok(trimmed.to_string())
}
