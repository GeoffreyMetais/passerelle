use crate::application::two_factor_use_cases::{
    TWO_FACTOR_SETUP_TTL_SECONDS, TWO_FACTOR_VERIFY_TTL_SECONDS, TwoFactorMethod,
};
use crate::domain::entities::{
    AccessScope, ApiTokenScope, TwoFactorTokenKind, User, UserRole, UserRootPermission, UserSession,
};
use crate::domain::errors::DomainError;
use crate::domain::ports::{
    ApiTokenRepository, PasswordHasher, SessionRepository, ShareRepository, TokenService,
    TwoFactorRepository, UserRepository,
};
use crate::domain::value_objects::{Username, validate_password};
use chrono::{DateTime, Duration, Utc};
use serde::{Deserialize, Serialize};
use std::collections::HashSet;
use std::sync::Arc;
use uuid::Uuid;

pub const ACCESS_TOKEN_TTL_SECONDS: i64 = 900;
pub const REFRESH_TOKEN_TTL_DAYS: i64 = 30;
pub const DOWNLOAD_TICKET_TTL_SECONDS: i64 = 60;

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct LoginCommand {
    pub username: String,
    pub password: String,
    pub device_name: Option<String>,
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
    pub two_factor_enabled: bool,
    pub totp_enabled: bool,
    pub security_key_count: u32,
    pub recovery_codes_remaining: u32,
    pub require_two_factor: bool,
    pub two_factor_enforced: bool,
    pub created_at: DateTime<Utc>,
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

#[derive(Debug, Clone, Serialize, PartialEq, Eq)]
#[serde(tag = "status", rename_all = "camelCase")]
pub enum LoginOutcome {
    Authenticated(AuthTokensResult),
    #[serde(rename_all = "camelCase")]
    TwoFactorRequired {
        challenge_token: String,
        available_methods: Vec<TwoFactorMethod>,
    },
    #[serde(rename_all = "camelCase")]
    TwoFactorSetupRequired {
        challenge_token: String,
    },
}

#[derive(Debug, Clone)]
pub struct AuthenticatedActor {
    pub session_id: Uuid,
    pub user_id: Uuid,
    pub username: String,
    pub role: UserRole,
    pub access_scope: AccessScope,
    pub token_scopes: Option<HashSet<ApiTokenScope>>,
}

impl AuthenticatedActor {
    pub fn owner_filter(&self) -> Option<Uuid> {
        if self.role.is_admin() {
            None
        } else {
            Some(self.user_id)
        }
    }

    pub fn require_session(&self) -> Result<(), DomainError> {
        if self.token_scopes.is_some() {
            return Err(DomainError::Forbidden);
        }
        Ok(())
    }

    pub fn require_scope(&self, scope: ApiTokenScope) -> Result<(), DomainError> {
        match &self.token_scopes {
            None => Ok(()),
            Some(scopes) if scopes.contains(&scope) => Ok(()),
            Some(_) => Err(DomainError::Forbidden),
        }
    }
}

#[derive(Clone)]
pub struct AuthUseCases {
    public_base_url: String,
    user_repo: Arc<dyn UserRepository>,
    session_repo: Arc<dyn SessionRepository>,
    api_token_repo: Arc<dyn ApiTokenRepository>,
    share_repo: Arc<dyn ShareRepository>,
    two_factor_repo: Arc<dyn TwoFactorRepository>,
    hasher: Arc<dyn PasswordHasher>,
    token_service: Arc<dyn TokenService>,
}

impl AuthUseCases {
    #[allow(clippy::too_many_arguments)]
    pub fn new(
        public_base_url: String,
        user_repo: Arc<dyn UserRepository>,
        session_repo: Arc<dyn SessionRepository>,
        api_token_repo: Arc<dyn ApiTokenRepository>,
        share_repo: Arc<dyn ShareRepository>,
        two_factor_repo: Arc<dyn TwoFactorRepository>,
        hasher: Arc<dyn PasswordHasher>,
        token_service: Arc<dyn TokenService>,
    ) -> Self {
        Self {
            public_base_url,
            user_repo,
            session_repo,
            api_token_repo,
            share_repo,
            two_factor_repo,
            hasher,
            token_service,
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
            require_2fa: false,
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
            require_2fa: false,
            root_permissions: Vec::new(),
            created_at: now,
            updated_at: now,
        };

        self.user_repo.create_first_admin_atomic(&user).await?;
        self.share_repo.assign_orphans_to_user(user.id).await?;

        self.issue_session_for_user(&user, cmd.device_name).await
    }

    pub async fn login(&self, cmd: LoginCommand) -> Result<LoginOutcome, DomainError> {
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

        self.complete_login_or_challenge(&user, cmd.device_name)
            .await
    }

    pub async fn complete_login_or_challenge(
        &self,
        user: &User,
        device_name: Option<String>,
    ) -> Result<LoginOutcome, DomainError> {
        let summary = self.two_factor_repo.get_summary(user.id).await?;
        if summary.is_enabled() {
            let mut available_methods = Vec::new();
            if summary.totp_enabled {
                available_methods.push(TwoFactorMethod::Totp);
            }
            if summary.security_key_count > 0 {
                available_methods.push(TwoFactorMethod::Webauthn);
            }
            if summary.recovery_codes_remaining > 0 {
                available_methods.push(TwoFactorMethod::RecoveryCode);
            }
            let challenge_token = self.token_service.issue_two_factor_token(
                user.id,
                user.username.as_str(),
                device_name.as_deref(),
                TwoFactorTokenKind::Verify,
                TWO_FACTOR_VERIFY_TTL_SECONDS,
            )?;
            return Ok(LoginOutcome::TwoFactorRequired {
                challenge_token,
                available_methods,
            });
        }

        let enforced = user.require_2fa || self.two_factor_repo.get_global_require_2fa().await?;
        if enforced {
            let challenge_token = self.token_service.issue_two_factor_token(
                user.id,
                user.username.as_str(),
                device_name.as_deref(),
                TwoFactorTokenKind::Setup,
                TWO_FACTOR_SETUP_TTL_SECONDS,
            )?;
            return Ok(LoginOutcome::TwoFactorSetupRequired { challenge_token });
        }

        let tokens = self.issue_session_for_user(user, device_name).await?;
        Ok(LoginOutcome::Authenticated(tokens))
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
        if token.starts_with("pat_") {
            let token_hash = self.token_service.hash_refresh_token(token);
            let api_token = self
                .api_token_repo
                .find_by_hash(&token_hash)
                .await?
                .ok_or(DomainError::Unauthorized)?;

            let now = Utc::now();
            if api_token.is_expired(now) {
                return Err(DomainError::TokenExpired);
            }

            let user = self
                .user_repo
                .find_by_id(api_token.user_id)
                .await?
                .ok_or(DomainError::Unauthorized)?;

            if !user.is_active {
                return Err(DomainError::AccountDisabled);
            }

            if let Err(err) = self.api_token_repo.touch_last_used(api_token.id, now).await {
                tracing::warn!(token_id = %api_token.id, error = %err, "Failed to update API token last_used_at");
            }

            return Ok(AuthenticatedActor {
                session_id: api_token.id,
                user_id: user.id,
                username: user.username.as_str().to_string(),
                role: user.role,
                access_scope: user.access_scope(),
                token_scopes: Some(api_token.scopes.into_iter().collect()),
            });
        }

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
            token_scopes: None,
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
        let summary = self.two_factor_repo.get_summary(user_id).await?;
        let global_req = self.two_factor_repo.get_global_require_2fa().await?;
        Ok(CurrentUserDto {
            id: user.id,
            username: user.username.as_str().to_string(),
            role: user.role,
            root_permissions: user.root_permissions,
            two_factor_enabled: summary.is_enabled(),
            totp_enabled: summary.totp_enabled,
            security_key_count: summary.security_key_count,
            recovery_codes_remaining: summary.recovery_codes_remaining,
            require_two_factor: user.require_2fa,
            two_factor_enforced: user.require_2fa || global_req,
            created_at: user.created_at,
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
