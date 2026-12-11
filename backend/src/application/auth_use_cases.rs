use crate::domain::entities::{
    AccessScope, TotpConfig, User, UserRole, UserRootPermission, UserSession,
};
use crate::domain::errors::DomainError;
use crate::domain::ports::{
    PasswordHasher, SessionRepository, ShareRepository, TokenService, TotpRepository, TotpService,
    UserRepository,
};
use crate::domain::value_objects::{Username, validate_password};
use chrono::{DateTime, Duration, Utc};
use serde::{Deserialize, Serialize};
use std::sync::Arc;
use uuid::Uuid;

pub const ACCESS_TOKEN_TTL_SECONDS: i64 = 900;
pub const REFRESH_TOKEN_TTL_DAYS: i64 = 30;
pub const DOWNLOAD_TICKET_TTL_SECONDS: i64 = 60;
pub const RECOVERY_CODE_COUNT: usize = 10;
const TOTP_VERIFY_WINDOW: i64 = 1;
const TOTP_ISSUER: &str = "Passerelle";

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct LoginCommand {
    pub username: String,
    pub password: String,
    pub device_name: Option<String>,
    #[serde(default)]
    pub totp_code: Option<String>,
    #[serde(default)]
    pub recovery_code: Option<String>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SetupCommand {
    pub username: String,
    pub password: String,
    pub device_name: Option<String>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ChangePasswordCommand {
    pub current_password: String,
    pub new_password: String,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct TotpConfirmCommand {
    pub code: String,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct TotpDisableCommand {
    pub password: String,
    #[serde(default)]
    pub totp_code: Option<String>,
    #[serde(default)]
    pub recovery_code: Option<String>,
}

#[derive(Debug, Clone, Serialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct TotpStatusDto {
    pub enabled: bool,
    pub pending_setup: bool,
    pub unused_recovery_codes: u64,
}

#[derive(Debug, Clone, Serialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct TotpSetupDto {
    pub secret: String,
    pub otpauth_url: String,
}

#[derive(Debug, Clone, Serialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct RecoveryCodesDto {
    pub recovery_codes: Vec<String>,
}

#[derive(Debug, Clone, Serialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct UserSummaryDto {
    pub id: Uuid,
    pub username: String,
    pub role: UserRole,
}

#[derive(Debug, Clone, Serialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct CurrentUserDto {
    pub id: Uuid,
    pub username: String,
    pub role: UserRole,
    pub root_permissions: Vec<UserRootPermission>,
    pub created_at: DateTime<Utc>,
    pub totp_enabled: bool,
}

#[derive(Debug, Clone, Serialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct SessionDto {
    pub id: Uuid,
    pub device_name: String,
    pub created_at: DateTime<Utc>,
    pub expires_at: DateTime<Utc>,
    pub is_current: bool,
}

#[derive(Debug, Clone, Serialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct AuthTokensResult {
    pub access_token: String,
    pub refresh_token: String,
    pub expires_in_seconds: i64,
    pub public_base_url: String,
    pub user: UserSummaryDto,
}

#[derive(Debug, Clone)]
pub struct AuthenticatedActor {
    pub session_id: Uuid,
    pub user_id: Uuid,
    pub username: String,
    pub role: UserRole,
    pub access_scope: AccessScope,
}

impl AuthenticatedActor {
    pub fn owner_filter(&self) -> Option<Uuid> {
        if self.role.is_admin() {
            None
        } else {
            Some(self.user_id)
        }
    }
}

/// Bundles the two-factor authentication dependencies of [`AuthUseCases`].
#[derive(Clone)]
pub struct TotpServices {
    pub repo: Arc<dyn TotpRepository>,
    pub service: Arc<dyn TotpService>,
}

#[derive(Clone)]
pub struct AuthUseCases {
    public_base_url: String,
    user_repo: Arc<dyn UserRepository>,
    session_repo: Arc<dyn SessionRepository>,
    share_repo: Arc<dyn ShareRepository>,
    hasher: Arc<dyn PasswordHasher>,
    token_service: Arc<dyn TokenService>,
    totp: TotpServices,
}

impl AuthUseCases {
    pub fn new(
        public_base_url: String,
        user_repo: Arc<dyn UserRepository>,
        session_repo: Arc<dyn SessionRepository>,
        share_repo: Arc<dyn ShareRepository>,
        hasher: Arc<dyn PasswordHasher>,
        token_service: Arc<dyn TokenService>,
        totp: TotpServices,
    ) -> Self {
        Self {
            public_base_url,
            user_repo,
            session_repo,
            share_repo,
            hasher,
            token_service,
            totp,
        }
    }

    pub async fn needs_setup(&self) -> Result<bool, DomainError> {
        Ok(self.user_repo.count().await? == 0)
    }

    /// Seeds the initial administrator from environment variables when the database has 0 users.
    pub async fn seed_initial_admin_if_empty(
        &self,
        username: &str,
        password: &str,
    ) -> Result<bool, DomainError> {
        if self.user_repo.count().await? > 0 {
            return Ok(false);
        }
        let parsed_username = Username::parse(username)?;
        let password_hash = self.hasher.hash_password(password)?;
        let now = Utc::now();
        let user = User {
            id: Uuid::now_v7(),
            username: parsed_username,
            password_hash,
            role: UserRole::Admin,
            is_active: true,
            root_permissions: Vec::new(),
            created_at: now,
            updated_at: now,
        };
        match self.user_repo.create_first_admin_atomic(&user).await {
            Ok(()) => {
                let _ = self.share_repo.assign_orphans_to_user(user.id).await?;
                Ok(true)
            }
            Err(DomainError::SetupAlreadyCompleted) => Ok(false),
            Err(e) => Err(e),
        }
    }

    pub async fn setup_first_admin(
        &self,
        cmd: SetupCommand,
    ) -> Result<AuthTokensResult, DomainError> {
        let username = Username::parse(&cmd.username)?;
        validate_password(&cmd.password)?;

        let password_hash = self.hasher.hash_password(&cmd.password)?;
        let now = Utc::now();
        let user = User {
            id: Uuid::now_v7(),
            username,
            password_hash,
            role: UserRole::Admin,
            is_active: true,
            root_permissions: Vec::new(),
            created_at: now,
            updated_at: now,
        };

        self.user_repo.create_first_admin_atomic(&user).await?;
        self.share_repo.assign_orphans_to_user(user.id).await?;

        self.issue_session_for_user(&user, cmd.device_name).await
    }

    pub async fn login(&self, cmd: LoginCommand) -> Result<AuthTokensResult, DomainError> {
        let user = self
            .user_repo
            .find_by_username(cmd.username.trim())
            .await?
            .ok_or(DomainError::InvalidCredentials)?;

        let valid = self
            .hasher
            .verify_password(&cmd.password, &user.password_hash)?;
        if !valid {
            return Err(DomainError::InvalidCredentials);
        }

        if !user.is_active {
            return Err(DomainError::AccountDisabled);
        }

        self.verify_second_factor(
            &user,
            cmd.totp_code.as_deref(),
            cmd.recovery_code.as_deref(),
        )
        .await?;

        self.issue_session_for_user(&user, cmd.device_name).await
    }

    /// Verifies the second factor when TOTP is enabled for the user.
    /// A valid TOTP code is single-use (anti-replay via the last accepted time-step);
    /// a recovery code is consumed on success.
    async fn verify_second_factor(
        &self,
        user: &User,
        totp_code: Option<&str>,
        recovery_code: Option<&str>,
    ) -> Result<(), DomainError> {
        let Some(config) = self.totp.repo.get(user.id).await? else {
            return Ok(());
        };
        if !config.is_confirmed() {
            return Ok(());
        }

        if let Some(code) = recovery_code.map(str::trim).filter(|c| !c.is_empty()) {
            let hash = self
                .totp
                .service
                .hash_recovery_code(&self.totp.service.normalize_recovery_code(code));
            if self
                .totp
                .repo
                .consume_recovery_code(user.id, &hash, Utc::now())
                .await?
            {
                return Ok(());
            }
            return Err(DomainError::InvalidTotpCode);
        }

        let Some(code) = totp_code.map(str::trim).filter(|c| !c.is_empty()) else {
            return Err(DomainError::TotpRequired);
        };

        let now = Utc::now();
        let step = self.totp.service.current_step(now);
        let accepted =
            self.totp
                .service
                .verify_totp(&config.secret, code, step, TOTP_VERIFY_WINDOW)?;
        match accepted {
            Some(accepted_step) if accepted_step > config.last_used_step => {
                self.totp
                    .repo
                    .set_last_used_step(user.id, accepted_step, now)
                    .await?;
                Ok(())
            }
            _ => Err(DomainError::InvalidTotpCode),
        }
    }

    pub async fn issue_session_for_user(
        &self,
        user: &User,
        device_name: Option<String>,
    ) -> Result<AuthTokensResult, DomainError> {
        let now = Utc::now();
        let session_id = Uuid::now_v7();
        let refresh_token = self.token_service.generate_refresh_token();
        let refresh_hash = self.token_service.hash_refresh_token(&refresh_token);
        let device_name = device_name
            .filter(|s| !s.trim().is_empty())
            .unwrap_or_else(|| "Unknown device".to_string());

        let session = UserSession {
            id: session_id,
            user_id: user.id,
            refresh_token_hash: refresh_hash,
            device_name,
            expires_at: now + Duration::days(REFRESH_TOKEN_TTL_DAYS),
            created_at: now,
        };
        self.session_repo.create(&session).await?;

        let access_token = self.token_service.issue_access_token(
            session_id,
            user.id,
            user.username.as_str(),
            user.role,
        )?;

        Ok(AuthTokensResult {
            access_token,
            refresh_token,
            expires_in_seconds: ACCESS_TOKEN_TTL_SECONDS,
            public_base_url: self.public_base_url.clone(),
            user: UserSummaryDto {
                id: user.id,
                username: user.username.as_str().to_string(),
                role: user.role,
            },
        })
    }

    pub async fn refresh(&self, refresh_token: &str) -> Result<AuthTokensResult, DomainError> {
        if refresh_token.trim().is_empty() {
            return Err(DomainError::Unauthorized);
        }
        let token_hash = self.token_service.hash_refresh_token(refresh_token);
        let session = self
            .session_repo
            .find_by_token_hash(&token_hash)
            .await?
            .ok_or(DomainError::Unauthorized)?;

        let now = Utc::now();
        if session.is_expired(now) {
            self.session_repo.delete_by_id(session.id).await?;
            return Err(DomainError::TokenExpired);
        }

        let user = self
            .user_repo
            .find_by_id(session.user_id)
            .await?
            .ok_or(DomainError::Unauthorized)?;

        if !user.is_active {
            self.session_repo.delete_by_user(user.id).await?;
            return Err(DomainError::AccountDisabled);
        }

        let new_refresh = self.token_service.generate_refresh_token();
        let new_hash = self.token_service.hash_refresh_token(&new_refresh);
        let new_expires_at = now + Duration::days(REFRESH_TOKEN_TTL_DAYS);

        self.session_repo
            .rotate_token(session.id, &new_hash, new_expires_at)
            .await?;

        let access_token = self.token_service.issue_access_token(
            session.id,
            user.id,
            user.username.as_str(),
            user.role,
        )?;

        Ok(AuthTokensResult {
            access_token,
            refresh_token: new_refresh,
            expires_in_seconds: ACCESS_TOKEN_TTL_SECONDS,
            public_base_url: self.public_base_url.clone(),
            user: UserSummaryDto {
                id: user.id,
                username: user.username.as_str().to_string(),
                role: user.role,
            },
        })
    }

    pub async fn authenticate_token(&self, token: &str) -> Result<AuthenticatedActor, DomainError> {
        let claims = self.token_service.verify_access_token(token)?;
        let session = self
            .session_repo
            .find_by_id(claims.session_id)
            .await?
            .ok_or(DomainError::Unauthorized)?;

        let now = Utc::now();
        if session.is_expired(now) || session.user_id != claims.user_id {
            return Err(DomainError::Unauthorized);
        }

        let user = self
            .user_repo
            .find_by_id(claims.user_id)
            .await?
            .ok_or(DomainError::Unauthorized)?;

        if !user.is_active {
            return Err(DomainError::AccountDisabled);
        }

        Ok(AuthenticatedActor {
            session_id: session.id,
            user_id: user.id,
            username: user.username.as_str().to_string(),
            role: user.role,
            access_scope: user.access_scope(),
        })
    }

    pub async fn logout(&self, session_id: Uuid) -> Result<(), DomainError> {
        self.session_repo.delete_by_id(session_id).await
    }

    pub async fn get_me(&self, user_id: Uuid) -> Result<CurrentUserDto, DomainError> {
        let user = self
            .user_repo
            .find_by_id(user_id)
            .await?
            .ok_or(DomainError::NotFound)?;
        let totp_enabled = self
            .totp
            .repo
            .get(user_id)
            .await?
            .is_some_and(|c| c.is_confirmed());
        Ok(CurrentUserDto {
            id: user.id,
            username: user.username.as_str().to_string(),
            role: user.role,
            root_permissions: user.root_permissions,
            created_at: user.created_at,
            totp_enabled,
        })
    }

    pub async fn totp_status(&self, user_id: Uuid) -> Result<TotpStatusDto, DomainError> {
        let config = self.totp.repo.get(user_id).await?;
        let unused = self
            .totp
            .repo
            .count_unused_recovery_codes(user_id, Utc::now())
            .await?;
        Ok(TotpStatusDto {
            enabled: config.as_ref().is_some_and(TotpConfig::is_confirmed),
            pending_setup: config.is_some_and(|c| !c.is_confirmed()),
            unused_recovery_codes: unused,
        })
    }

    /// Starts (or restarts) the TOTP setup: stores an unconfirmed secret and returns
    /// the provisioning data for the authenticator app.
    pub async fn start_totp_setup(
        &self,
        user_id: Uuid,
        username: &str,
    ) -> Result<TotpSetupDto, DomainError> {
        let user = self
            .user_repo
            .find_by_id(user_id)
            .await?
            .ok_or(DomainError::NotFound)?;
        let now = Utc::now();
        let secret = self.totp.service.generate_secret();
        let config = TotpConfig {
            user_id: user.id,
            secret: secret.clone(),
            confirmed_at: None,
            last_used_step: -1,
            created_at: now,
            updated_at: now,
        };
        self.totp.repo.upsert(&config).await?;
        Ok(TotpSetupDto {
            otpauth_url: self
                .totp
                .service
                .otpauth_url(TOTP_ISSUER, username, &secret),
            secret,
        })
    }

    /// Confirms a pending TOTP setup with a valid code, enables 2FA and issues recovery codes.
    pub async fn confirm_totp_setup(
        &self,
        user_id: Uuid,
        cmd: TotpConfirmCommand,
    ) -> Result<RecoveryCodesDto, DomainError> {
        let config = self
            .totp
            .repo
            .get(user_id)
            .await?
            .ok_or(DomainError::TotpNotEnabled)?;
        if config.is_confirmed() {
            return Err(DomainError::InvalidOperation(
                "Two-factor authentication is already enabled.".to_string(),
            ));
        }
        let now = Utc::now();
        let step = self.totp.service.current_step(now);
        let accepted = self
            .totp
            .service
            .verify_totp(&config.secret, &cmd.code, step, TOTP_VERIFY_WINDOW)?
            .ok_or(DomainError::InvalidTotpCode)?;
        self.totp.repo.confirm(user_id, accepted, now).await?;

        let codes = self
            .totp
            .service
            .generate_recovery_codes(RECOVERY_CODE_COUNT);
        let hashes: Vec<String> = codes
            .iter()
            .map(|c| {
                self.totp
                    .service
                    .hash_recovery_code(&self.totp.service.normalize_recovery_code(c))
            })
            .collect();
        self.totp
            .repo
            .replace_recovery_codes(user_id, &hashes, now)
            .await?;
        Ok(RecoveryCodesDto {
            recovery_codes: codes,
        })
    }

    /// Disables TOTP after re-authenticating with the password and a valid second factor.
    pub async fn disable_totp(
        &self,
        user_id: Uuid,
        cmd: TotpDisableCommand,
    ) -> Result<(), DomainError> {
        let user = self
            .user_repo
            .find_by_id(user_id)
            .await?
            .ok_or(DomainError::NotFound)?;
        let valid = self
            .hasher
            .verify_password(&cmd.password, &user.password_hash)?;
        if !valid {
            return Err(DomainError::InvalidPassword);
        }
        let config = self
            .totp
            .repo
            .get(user_id)
            .await?
            .ok_or(DomainError::TotpNotEnabled)?;
        if !config.is_confirmed() {
            return Err(DomainError::TotpNotEnabled);
        }
        self.verify_second_factor(
            &user,
            cmd.totp_code.as_deref(),
            cmd.recovery_code.as_deref(),
        )
        .await?;
        self.totp.repo.delete(user_id).await
    }

    /// Regenerates the recovery codes after re-authenticating with password + second factor.
    pub async fn regenerate_recovery_codes(
        &self,
        user_id: Uuid,
        cmd: TotpDisableCommand,
    ) -> Result<RecoveryCodesDto, DomainError> {
        let user = self
            .user_repo
            .find_by_id(user_id)
            .await?
            .ok_or(DomainError::NotFound)?;
        let valid = self
            .hasher
            .verify_password(&cmd.password, &user.password_hash)?;
        if !valid {
            return Err(DomainError::InvalidPassword);
        }
        let config = self
            .totp
            .repo
            .get(user_id)
            .await?
            .ok_or(DomainError::TotpNotEnabled)?;
        if !config.is_confirmed() {
            return Err(DomainError::TotpNotEnabled);
        }
        self.verify_second_factor(
            &user,
            cmd.totp_code.as_deref(),
            cmd.recovery_code.as_deref(),
        )
        .await?;

        let now = Utc::now();
        let codes = self
            .totp
            .service
            .generate_recovery_codes(RECOVERY_CODE_COUNT);
        let hashes: Vec<String> = codes
            .iter()
            .map(|c| {
                self.totp
                    .service
                    .hash_recovery_code(&self.totp.service.normalize_recovery_code(c))
            })
            .collect();
        self.totp
            .repo
            .replace_recovery_codes(user_id, &hashes, now)
            .await?;
        Ok(RecoveryCodesDto {
            recovery_codes: codes,
        })
    }

    pub async fn change_password(
        &self,
        user_id: Uuid,
        current_session_id: Uuid,
        cmd: ChangePasswordCommand,
    ) -> Result<(), DomainError> {
        validate_password(&cmd.new_password)?;
        let user = self
            .user_repo
            .find_by_id(user_id)
            .await?
            .ok_or(DomainError::NotFound)?;

        let valid = self
            .hasher
            .verify_password(&cmd.current_password, &user.password_hash)?;
        if !valid {
            return Err(DomainError::InvalidPassword);
        }

        let new_hash = self.hasher.hash_password(&cmd.new_password)?;
        self.user_repo
            .update_password(user_id, &new_hash, Utc::now())
            .await?;
        self.session_repo
            .delete_by_user_except(user_id, current_session_id)
            .await?;
        Ok(())
    }

    pub async fn list_sessions(
        &self,
        user_id: Uuid,
        current_session_id: Uuid,
    ) -> Result<Vec<SessionDto>, DomainError> {
        let sessions = self.session_repo.list_by_user(user_id, Utc::now()).await?;
        Ok(sessions
            .into_iter()
            .map(|s| SessionDto {
                id: s.id,
                device_name: s.device_name,
                created_at: s.created_at,
                expires_at: s.expires_at,
                is_current: s.id == current_session_id,
            })
            .collect())
    }

    pub async fn revoke_session(
        &self,
        user_id: Uuid,
        target_session_id: Uuid,
    ) -> Result<(), DomainError> {
        let session = self
            .session_repo
            .find_by_id(target_session_id)
            .await?
            .ok_or(DomainError::NotFound)?;
        if session.user_id != user_id {
            return Err(DomainError::Forbidden);
        }
        self.session_repo.delete_by_id(target_session_id).await
    }

    pub async fn revoke_other_sessions(
        &self,
        user_id: Uuid,
        current_session_id: Uuid,
    ) -> Result<(), DomainError> {
        self.session_repo
            .delete_by_user_except(user_id, current_session_id)
            .await
    }

    pub fn issue_download_ticket(&self, relative_path: &str) -> Result<(String, i64), DomainError> {
        let ticket = self
            .token_service
            .sign_download_ticket(relative_path, DOWNLOAD_TICKET_TTL_SECONDS)?;
        Ok((ticket, DOWNLOAD_TICKET_TTL_SECONDS))
    }

    pub fn verify_download_ticket(&self, ticket: &str, relative_path: &str) -> bool {
        self.token_service
            .verify_download_ticket(ticket, relative_path)
    }
}

#[cfg(test)]
mod tests;
