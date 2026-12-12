use crate::application::auth_use_cases::{AuthUseCases, LoginOutcome};
use crate::domain::entities::{User, UserInvite, UserRole, UserRootPermission};
use crate::domain::errors::DomainError;
use crate::domain::ports::{
    InviteRepository, PasswordHasher, SessionRepository, ShareRepository, TokenService,
    TwoFactorRepository, UserPatch, UserRepository,
};
use crate::domain::value_objects::{Username, validate_password};
use chrono::{DateTime, Duration, Utc};
use serde::{Deserialize, Serialize};
use std::sync::Arc;
use uuid::Uuid;

pub const DEFAULT_INVITE_TTL_SECONDS: i64 = 7 * 24 * 3600; // 7 days

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct CreateUserCommand {
    pub username: String,
    pub password: String,
    pub role: UserRole,
    #[serde(default)]
    pub require_two_factor: bool,
    #[serde(default)]
    pub root_permissions: Vec<UserRootPermission>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct UpdateUserCommand {
    pub role: Option<UserRole>,
    pub is_active: Option<bool>,
    pub require_two_factor: Option<bool>,
    pub root_permissions: Option<Vec<UserRootPermission>>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ResetPasswordCommand {
    pub new_password: String,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct CreateInviteCommand {
    pub role: UserRole,
    #[serde(default)]
    pub root_permissions: Vec<UserRootPermission>,
    pub expires_in_seconds: Option<i64>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct AcceptInviteCommand {
    pub username: String,
    pub password: String,
    pub device_name: Option<String>,
}

#[derive(Debug, Clone, Serialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct UserDto {
    pub id: Uuid,
    pub username: String,
    pub role: UserRole,
    pub is_active: bool,
    pub two_factor_enabled: bool,
    pub require_two_factor: bool,
    pub root_permissions: Vec<UserRootPermission>,
    pub created_at: DateTime<Utc>,
}

impl UserDto {
    fn from_user(u: User, two_factor_enabled: bool) -> Self {
        Self {
            id: u.id,
            username: u.username.as_str().to_string(),
            role: u.role,
            is_active: u.is_active,
            two_factor_enabled,
            require_two_factor: u.require_2fa,
            root_permissions: u.root_permissions,
            created_at: u.created_at,
        }
    }
}

#[derive(Debug, Clone, Serialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct InviteDto {
    pub id: Uuid,
    pub role: UserRole,
    pub root_permissions: Vec<UserRootPermission>,
    pub expires_at: DateTime<Utc>,
    pub created_at: DateTime<Utc>,
}

impl From<UserInvite> for InviteDto {
    fn from(i: UserInvite) -> Self {
        Self {
            id: i.id,
            role: i.role,
            root_permissions: i.root_permissions,
            expires_at: i.expires_at,
            created_at: i.created_at,
        }
    }
}

#[derive(Debug, Clone, Serialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct CreatedInviteDto {
    pub id: Uuid,
    pub token: String,
    pub role: UserRole,
    pub root_permissions: Vec<UserRootPermission>,
    pub expires_at: DateTime<Utc>,
    pub created_at: DateTime<Utc>,
}

#[derive(Debug, Clone, Serialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct InvitePreviewDto {
    pub role: UserRole,
    pub root_permissions: Vec<UserRootPermission>,
    pub expires_at: DateTime<Utc>,
}

#[derive(Clone)]
pub struct UserUseCases {
    user_repo: Arc<dyn UserRepository>,
    invite_repo: Arc<dyn InviteRepository>,
    session_repo: Arc<dyn SessionRepository>,
    share_repo: Arc<dyn ShareRepository>,
    two_factor_repo: Arc<dyn TwoFactorRepository>,
    hasher: Arc<dyn PasswordHasher>,
    token_service: Arc<dyn TokenService>,
    auth: AuthUseCases,
}

impl UserUseCases {
    #[allow(clippy::too_many_arguments)]
    pub fn new(
        user_repo: Arc<dyn UserRepository>,
        invite_repo: Arc<dyn InviteRepository>,
        session_repo: Arc<dyn SessionRepository>,
        share_repo: Arc<dyn ShareRepository>,
        two_factor_repo: Arc<dyn TwoFactorRepository>,
        hasher: Arc<dyn PasswordHasher>,
        token_service: Arc<dyn TokenService>,
        auth: AuthUseCases,
    ) -> Self {
        Self {
            user_repo,
            invite_repo,
            session_repo,
            share_repo,
            two_factor_repo,
            hasher,
            token_service,
            auth,
        }
    }

    pub async fn list_users(&self) -> Result<Vec<UserDto>, DomainError> {
        let users = self.user_repo.list_all().await?;
        let enabled_ids = self.two_factor_repo.list_enabled_user_ids().await?;
        Ok(users
            .into_iter()
            .map(|u| {
                let enabled = enabled_ids.contains(&u.id);
                UserDto::from_user(u, enabled)
            })
            .collect())
    }

    pub async fn create_user(&self, cmd: CreateUserCommand) -> Result<UserDto, DomainError> {
        let username = Username::parse(&cmd.username)?;
        validate_password(&cmd.password)?;
        let password_hash = self.hasher.hash_password(&cmd.password)?;
        let now = Utc::now();
        let root_permissions = if cmd.role.is_admin() {
            Vec::new()
        } else {
            normalize_permissions(cmd.root_permissions)
        };

        let user = User {
            id: Uuid::now_v7(),
            username,
            password_hash,
            role: cmd.role,
            is_active: true,
            require_2fa: cmd.require_two_factor,
            root_permissions,
            created_at: now,
            updated_at: now,
        };
        self.user_repo.create(&user).await?;
        Ok(UserDto::from_user(user, false))
    }

    pub async fn update_user(
        &self,
        actor_id: Uuid,
        target_id: Uuid,
        cmd: UpdateUserCommand,
    ) -> Result<UserDto, DomainError> {
        let target = self
            .user_repo
            .find_by_id(target_id)
            .await?
            .ok_or(DomainError::NotFound)?;

        let new_role = cmd.role.unwrap_or(target.role);
        let new_is_active = cmd.is_active.unwrap_or(target.is_active);

        let removing_admin_privileges =
            target.role.is_admin() && target.is_active && (!new_role.is_admin() || !new_is_active);
        if removing_admin_privileges {
            let active_admins = self.user_repo.count_active_admins().await?;
            if active_admins <= 1 {
                return Err(DomainError::LastAdminProtected);
            }
            if actor_id == target_id && !new_is_active {
                return Err(DomainError::InvalidOperation(
                    "Cannot disable your own account.".to_string(),
                ));
            }
        }

        let normalized_perms = if new_role.is_admin() {
            Some(Vec::new())
        } else {
            cmd.root_permissions.map(normalize_permissions)
        };

        let updated = self
            .user_repo
            .update(
                target_id,
                UserPatch {
                    role: cmd.role,
                    is_active: cmd.is_active,
                    require_2fa: cmd.require_two_factor,
                    root_permissions: normalized_perms,
                },
                Utc::now(),
            )
            .await?;

        if !updated.is_active {
            self.session_repo.delete_by_user(target_id).await?;
        }

        let summary = self.two_factor_repo.get_summary(target_id).await?;
        Ok(UserDto::from_user(updated, summary.is_enabled()))
    }

    pub async fn reset_password(
        &self,
        target_id: Uuid,
        cmd: ResetPasswordCommand,
    ) -> Result<(), DomainError> {
        validate_password(&cmd.new_password)?;
        let new_hash = self.hasher.hash_password(&cmd.new_password)?;
        self.user_repo
            .update_password(target_id, &new_hash, Utc::now())
            .await?;
        self.session_repo.delete_by_user(target_id).await?;
        Ok(())
    }

    pub async fn reset_two_factor(
        &self,
        actor_id: Uuid,
        target_id: Uuid,
    ) -> Result<(), DomainError> {
        if actor_id == target_id {
            return Err(DomainError::InvalidOperation(
                "Manage your own two-factor authentication from your account settings.".to_string(),
            ));
        }
        let _target = self
            .user_repo
            .find_by_id(target_id)
            .await?
            .ok_or(DomainError::NotFound)?;

        self.two_factor_repo.reset_all_for_user(target_id).await?;
        self.session_repo.delete_by_user(target_id).await?;
        Ok(())
    }

    pub async fn delete_user(&self, actor_id: Uuid, target_id: Uuid) -> Result<(), DomainError> {
        if actor_id == target_id {
            return Err(DomainError::InvalidOperation(
                "Cannot delete your own account.".to_string(),
            ));
        }

        let target = self
            .user_repo
            .find_by_id(target_id)
            .await?
            .ok_or(DomainError::NotFound)?;

        if target.role.is_admin() && target.is_active {
            let active_admins = self.user_repo.count_active_admins().await?;
            if active_admins <= 1 {
                return Err(DomainError::LastAdminProtected);
            }
        }

        self.session_repo.delete_by_user(target_id).await?;
        self.share_repo.delete_by_user(target_id).await?;
        self.two_factor_repo.reset_all_for_user(target_id).await?;
        self.user_repo.delete(target_id).await?;
        Ok(())
    }

    pub async fn create_invite(
        &self,
        actor_id: Uuid,
        cmd: CreateInviteCommand,
    ) -> Result<CreatedInviteDto, DomainError> {
        let ttl = cmd.expires_in_seconds.unwrap_or(DEFAULT_INVITE_TTL_SECONDS);
        if ttl <= 0 {
            return Err(DomainError::ValidationError(
                "expiresInSeconds must be positive.".to_string(),
            ));
        }

        let raw_token = self.token_service.generate_invite_token();
        let token_hash = self.token_service.hash_refresh_token(&raw_token);
        let now = Utc::now();
        let expires_at = now + Duration::seconds(ttl);
        let root_permissions = if cmd.role.is_admin() {
            Vec::new()
        } else {
            normalize_permissions(cmd.root_permissions)
        };

        let invite = UserInvite {
            id: Uuid::now_v7(),
            token_hash,
            role: cmd.role,
            root_permissions: root_permissions.clone(),
            created_by_user_id: actor_id,
            expires_at,
            used_at: None,
            used_by_user_id: None,
            created_at: now,
        };
        self.invite_repo.create(&invite).await?;

        Ok(CreatedInviteDto {
            id: invite.id,
            token: raw_token,
            role: invite.role,
            root_permissions,
            expires_at,
            created_at: now,
        })
    }

    pub async fn list_invites(&self) -> Result<Vec<InviteDto>, DomainError> {
        let invites = self.invite_repo.list_pending(Utc::now()).await?;
        Ok(invites.into_iter().map(InviteDto::from).collect())
    }

    pub async fn delete_invite(&self, id: Uuid) -> Result<(), DomainError> {
        let deleted = self.invite_repo.delete(id).await?;
        if !deleted {
            return Err(DomainError::NotFound);
        }
        Ok(())
    }

    pub async fn preview_invite(&self, raw_token: &str) -> Result<InvitePreviewDto, DomainError> {
        let trimmed = raw_token.trim();
        if trimmed.is_empty() {
            return Err(DomainError::InvalidInvite);
        }
        let token_hash = self.token_service.hash_refresh_token(trimmed);
        let invite = self
            .invite_repo
            .find_by_token_hash(&token_hash)
            .await?
            .ok_or(DomainError::InvalidInvite)?;

        invite.verify_usable(Utc::now())?;

        Ok(InvitePreviewDto {
            role: invite.role,
            root_permissions: invite.root_permissions,
            expires_at: invite.expires_at,
        })
    }

    pub async fn accept_invite(
        &self,
        raw_token: &str,
        cmd: AcceptInviteCommand,
    ) -> Result<LoginOutcome, DomainError> {
        let trimmed = raw_token.trim();
        if trimmed.is_empty() {
            return Err(DomainError::InvalidInvite);
        }
        let username = Username::parse(&cmd.username)?;
        validate_password(&cmd.password)?;

        let token_hash = self.token_service.hash_refresh_token(trimmed);
        let invite = self
            .invite_repo
            .find_by_token_hash(&token_hash)
            .await?
            .ok_or(DomainError::InvalidInvite)?;

        let now = Utc::now();
        invite.verify_usable(now)?;

        let password_hash = self.hasher.hash_password(&cmd.password)?;
        let user = User {
            id: Uuid::now_v7(),
            username,
            password_hash,
            role: invite.role,
            is_active: true,
            require_2fa: false,
            root_permissions: invite.root_permissions,
            created_at: now,
            updated_at: now,
        };

        self.user_repo.create(&user).await?;

        let consumed = self.invite_repo.mark_used(invite.id, user.id, now).await?;
        if !consumed {
            // Rollback created user if invite was raced
            let _ = self.user_repo.delete(user.id).await;
            return Err(DomainError::InviteAlreadyUsed);
        }

        self.auth
            .complete_login_or_challenge(&user, cmd.device_name)
            .await
    }
}

fn normalize_permissions(perms: Vec<UserRootPermission>) -> Vec<UserRootPermission> {
    let mut seen = std::collections::HashSet::new();
    let mut out = Vec::new();
    for p in perms {
        let trimmed = p.root_name.trim();
        if trimmed.is_empty() {
            continue;
        }
        let key = trimmed.to_ascii_lowercase();
        if seen.insert(key) {
            out.push(UserRootPermission {
                root_name: trimmed.to_string(),
                can_write: p.can_write,
            });
        }
    }
    out
}
