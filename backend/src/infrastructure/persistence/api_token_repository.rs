use super::db::{fmt_dt, parse_dt};
use crate::domain::entities::{ApiToken, ApiTokenScope};
use crate::domain::errors::DomainError;
use crate::domain::ports::ApiTokenRepository;
use async_trait::async_trait;
use chrono::{DateTime, Utc};
use sqlx::{FromRow, SqlitePool};
use uuid::Uuid;

#[derive(FromRow)]
struct ApiTokenRow {
    id: String,
    user_id: String,
    name: String,
    token_prefix: String,
    token_hash: String,
    scopes_json: String,
    expires_at: Option<String>,
    last_used_at: Option<String>,
    created_at: String,
}

impl TryFrom<ApiTokenRow> for ApiToken {
    type Error = DomainError;

    fn try_from(r: ApiTokenRow) -> Result<Self, Self::Error> {
        let id = Uuid::parse_str(&r.id)
            .map_err(|e| DomainError::Internal(format!("Invalid API token UUID: {e}")))?;
        let user_id = Uuid::parse_str(&r.user_id)
            .map_err(|e| DomainError::Internal(format!("Invalid API token user UUID: {e}")))?;
        let scopes: Vec<ApiTokenScope> = serde_json::from_str(&r.scopes_json)
            .map_err(|e| DomainError::Internal(format!("Invalid API token scopes JSON: {e}")))?;
        let expires_at = r.expires_at.as_deref().map(parse_dt).transpose()?;
        let last_used_at = r.last_used_at.as_deref().map(parse_dt).transpose()?;
        let created_at = parse_dt(&r.created_at)?;
        Ok(ApiToken {
            id,
            user_id,
            name: r.name,
            token_prefix: r.token_prefix,
            token_hash: r.token_hash,
            scopes,
            expires_at,
            last_used_at,
            created_at,
        })
    }
}

#[derive(Clone)]
pub struct SqliteApiTokenRepository {
    pool: SqlitePool,
}

impl SqliteApiTokenRepository {
    pub fn new(pool: SqlitePool) -> Self {
        Self { pool }
    }
}

#[async_trait]
impl ApiTokenRepository for SqliteApiTokenRepository {
    async fn create(&self, token: &ApiToken) -> Result<(), DomainError> {
        let scopes_json = serde_json::to_string(&token.scopes)
            .map_err(|e| DomainError::Internal(format!("Serialize API token scopes error: {e}")))?;
        sqlx::query(
            r#"
            INSERT INTO api_tokens (id, user_id, name, token_prefix, token_hash, scopes_json, expires_at, last_used_at, created_at)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
            "#,
        )
        .bind(token.id.to_string())
        .bind(token.user_id.to_string())
        .bind(&token.name)
        .bind(&token.token_prefix)
        .bind(&token.token_hash)
        .bind(scopes_json)
        .bind(token.expires_at.map(fmt_dt))
        .bind(token.last_used_at.map(fmt_dt))
        .bind(fmt_dt(token.created_at))
        .execute(&self.pool)
        .await
        .map_err(|e| DomainError::Internal(format!("DB insert API token error: {e}")))?;
        Ok(())
    }

    async fn find_by_hash(&self, token_hash: &str) -> Result<Option<ApiToken>, DomainError> {
        let row = sqlx::query_as::<_, ApiTokenRow>(
            r#"
            SELECT id, user_id, name, token_prefix, token_hash, scopes_json, expires_at, last_used_at, created_at
            FROM api_tokens
            WHERE token_hash = ?
            "#,
        )
        .bind(token_hash)
        .fetch_optional(&self.pool)
        .await
        .map_err(|e| DomainError::Internal(format!("DB find API token by hash error: {e}")))?;
        row.map(ApiToken::try_from).transpose()
    }

    async fn find_by_id(&self, id: Uuid) -> Result<Option<ApiToken>, DomainError> {
        let row = sqlx::query_as::<_, ApiTokenRow>(
            r#"
            SELECT id, user_id, name, token_prefix, token_hash, scopes_json, expires_at, last_used_at, created_at
            FROM api_tokens
            WHERE id = ?
            "#,
        )
        .bind(id.to_string())
        .fetch_optional(&self.pool)
        .await
        .map_err(|e| DomainError::Internal(format!("DB find API token by id error: {e}")))?;
        row.map(ApiToken::try_from).transpose()
    }

    async fn list_by_user(&self, user_id: Uuid) -> Result<Vec<ApiToken>, DomainError> {
        let rows = sqlx::query_as::<_, ApiTokenRow>(
            r#"
            SELECT id, user_id, name, token_prefix, token_hash, scopes_json, expires_at, last_used_at, created_at
            FROM api_tokens
            WHERE user_id = ?
            ORDER BY created_at DESC
            "#,
        )
        .bind(user_id.to_string())
        .fetch_all(&self.pool)
        .await
        .map_err(|e| DomainError::Internal(format!("DB list API tokens error: {e}")))?;
        rows.into_iter().map(ApiToken::try_from).collect()
    }

    async fn touch_last_used(&self, id: Uuid, now: DateTime<Utc>) -> Result<(), DomainError> {
        sqlx::query("UPDATE api_tokens SET last_used_at = ? WHERE id = ?")
            .bind(fmt_dt(now))
            .bind(id.to_string())
            .execute(&self.pool)
            .await
            .map_err(|e| DomainError::Internal(format!("DB update API token usage error: {e}")))?;
        Ok(())
    }

    async fn delete_by_id(&self, id: Uuid) -> Result<(), DomainError> {
        sqlx::query("DELETE FROM api_tokens WHERE id = ?")
            .bind(id.to_string())
            .execute(&self.pool)
            .await
            .map_err(|e| DomainError::Internal(format!("DB delete API token error: {e}")))?;
        Ok(())
    }

    async fn delete_by_user(&self, user_id: Uuid) -> Result<(), DomainError> {
        sqlx::query("DELETE FROM api_tokens WHERE user_id = ?")
            .bind(user_id.to_string())
            .execute(&self.pool)
            .await
            .map_err(|e| DomainError::Internal(format!("DB delete user API tokens error: {e}")))?;
        Ok(())
    }
}
