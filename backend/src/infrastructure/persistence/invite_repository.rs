use super::db::{fmt_dt, parse_dt};
use crate::domain::entities::{UserInvite, UserRole, UserRootPermission};
use crate::domain::errors::DomainError;
use crate::domain::ports::InviteRepository;
use async_trait::async_trait;
use chrono::{DateTime, Utc};
use sqlx::{FromRow, SqlitePool};
use uuid::Uuid;

#[derive(FromRow)]
struct InviteRow {
    id: String,
    token_hash: String,
    role: String,
    root_permissions_json: String,
    created_by_user_id: String,
    expires_at: String,
    used_at: Option<String>,
    used_by_user_id: Option<String>,
    created_at: String,
}

impl TryFrom<InviteRow> for UserInvite {
    type Error = DomainError;

    fn try_from(r: InviteRow) -> Result<Self, Self::Error> {
        let id = Uuid::parse_str(&r.id)
            .map_err(|e| DomainError::Internal(format!("Invalid invite UUID: {e}")))?;
        let created_by_user_id = Uuid::parse_str(&r.created_by_user_id)
            .map_err(|e| DomainError::Internal(format!("Invalid creator UUID: {e}")))?;
        let used_by_user_id = r
            .used_by_user_id
            .as_deref()
            .map(Uuid::parse_str)
            .transpose()
            .map_err(|e| DomainError::Internal(format!("Invalid used_by UUID: {e}")))?;
        let role = UserRole::parse(&r.role)?;
        let root_permissions: Vec<UserRootPermission> =
            serde_json::from_str(&r.root_permissions_json).map_err(|e| {
                DomainError::Internal(format!("Invalid invite permissions JSON: {e}"))
            })?;

        Ok(UserInvite {
            id,
            token_hash: r.token_hash,
            role,
            root_permissions,
            created_by_user_id,
            expires_at: parse_dt(&r.expires_at)?,
            used_at: r.used_at.as_deref().map(parse_dt).transpose()?,
            used_by_user_id,
            created_at: parse_dt(&r.created_at)?,
        })
    }
}

#[derive(Clone)]
pub struct SqliteInviteRepository {
    pool: SqlitePool,
}

impl SqliteInviteRepository {
    pub fn new(pool: SqlitePool) -> Self {
        Self { pool }
    }
}

#[async_trait]
impl InviteRepository for SqliteInviteRepository {
    async fn create(&self, invite: &UserInvite) -> Result<(), DomainError> {
        let perms_json = serde_json::to_string(&invite.root_permissions).map_err(|e| {
            DomainError::Internal(format!("Serialize invite permissions error: {e}"))
        })?;

        sqlx::query(
            r#"
            INSERT INTO user_invites (
                id, token_hash, role, root_permissions_json,
                created_by_user_id, expires_at, used_at, used_by_user_id, created_at
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
            "#,
        )
        .bind(invite.id.to_string())
        .bind(&invite.token_hash)
        .bind(invite.role.as_str())
        .bind(perms_json)
        .bind(invite.created_by_user_id.to_string())
        .bind(fmt_dt(invite.expires_at))
        .bind(invite.used_at.map(fmt_dt))
        .bind(invite.used_by_user_id.map(|u| u.to_string()))
        .bind(fmt_dt(invite.created_at))
        .execute(&self.pool)
        .await
        .map_err(|e| DomainError::Internal(format!("DB insert invite error: {e}")))?;

        Ok(())
    }

    async fn find_by_token_hash(
        &self,
        token_hash: &str,
    ) -> Result<Option<UserInvite>, DomainError> {
        let row = sqlx::query_as::<_, InviteRow>(
            r#"
            SELECT id, token_hash, role, root_permissions_json,
                   created_by_user_id, expires_at, used_at, used_by_user_id, created_at
            FROM user_invites
            WHERE token_hash = ?
            "#,
        )
        .bind(token_hash)
        .fetch_optional(&self.pool)
        .await
        .map_err(|e| DomainError::Internal(format!("DB find invite error: {e}")))?;

        row.map(UserInvite::try_from).transpose()
    }

    async fn list_pending(&self, now: DateTime<Utc>) -> Result<Vec<UserInvite>, DomainError> {
        let rows = sqlx::query_as::<_, InviteRow>(
            r#"
            SELECT id, token_hash, role, root_permissions_json,
                   created_by_user_id, expires_at, used_at, used_by_user_id, created_at
            FROM user_invites
            WHERE used_at IS NULL AND expires_at > ?
            ORDER BY created_at DESC
            "#,
        )
        .bind(fmt_dt(now))
        .fetch_all(&self.pool)
        .await
        .map_err(|e| DomainError::Internal(format!("DB list invites error: {e}")))?;

        rows.into_iter().map(UserInvite::try_from).collect()
    }

    async fn mark_used(
        &self,
        id: Uuid,
        used_by_user_id: Uuid,
        now: DateTime<Utc>,
    ) -> Result<bool, DomainError> {
        let res = sqlx::query(
            r#"
            UPDATE user_invites
            SET used_at = ?, used_by_user_id = ?
            WHERE id = ? AND used_at IS NULL AND expires_at > ?
            "#,
        )
        .bind(fmt_dt(now))
        .bind(used_by_user_id.to_string())
        .bind(id.to_string())
        .bind(fmt_dt(now))
        .execute(&self.pool)
        .await
        .map_err(|e| DomainError::Internal(format!("DB mark invite used error: {e}")))?;

        Ok(res.rows_affected() > 0)
    }

    async fn delete(&self, id: Uuid) -> Result<bool, DomainError> {
        let res = sqlx::query("DELETE FROM user_invites WHERE id = ?")
            .bind(id.to_string())
            .execute(&self.pool)
            .await
            .map_err(|e| DomainError::Internal(format!("DB delete invite error: {e}")))?;
        Ok(res.rows_affected() > 0)
    }
}
