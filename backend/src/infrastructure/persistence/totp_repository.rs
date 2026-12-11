use super::db::{fmt_dt, parse_dt};
use crate::domain::entities::TotpConfig;
use crate::domain::errors::DomainError;
use crate::domain::ports::TotpRepository;
use async_trait::async_trait;
use chrono::{DateTime, Utc};
use sqlx::{FromRow, SqlitePool};
use uuid::Uuid;

#[derive(FromRow)]
struct TotpRow {
    user_id: String,
    secret: String,
    confirmed_at: Option<String>,
    last_used_step: i64,
    created_at: String,
    updated_at: String,
}

impl TotpRow {
    fn into_domain(self) -> Result<TotpConfig, DomainError> {
        Ok(TotpConfig {
            user_id: Uuid::parse_str(&self.user_id)
                .map_err(|e| DomainError::Internal(format!("Invalid TOTP user UUID: {e}")))?,
            secret: self.secret,
            confirmed_at: self
                .confirmed_at
                .as_deref()
                .map(parse_dt)
                .transpose()?,
            last_used_step: self.last_used_step,
            created_at: parse_dt(&self.created_at)?,
            updated_at: parse_dt(&self.updated_at)?,
        })
    }
}

#[derive(Clone)]
pub struct SqliteTotpRepository {
    pool: SqlitePool,
}

impl SqliteTotpRepository {
    pub fn new(pool: SqlitePool) -> Self {
        Self { pool }
    }
}

#[async_trait]
impl TotpRepository for SqliteTotpRepository {
    async fn get(&self, user_id: Uuid) -> Result<Option<TotpConfig>, DomainError> {
        let row = sqlx::query_as::<_, TotpRow>(
            r#"
            SELECT user_id, secret, confirmed_at, last_used_step, created_at, updated_at
            FROM user_totp
            WHERE user_id = ?
            "#,
        )
        .bind(user_id.to_string())
        .fetch_optional(&self.pool)
        .await
        .map_err(|e| DomainError::Internal(format!("DB get TOTP error: {e}")))?;
        row.map(TotpRow::into_domain).transpose()
    }

    async fn upsert(&self, config: &TotpConfig) -> Result<(), DomainError> {
        sqlx::query(
            r#"
            INSERT INTO user_totp (user_id, secret, confirmed_at, last_used_step, created_at, updated_at)
            VALUES (?, ?, ?, ?, ?, ?)
            ON CONFLICT(user_id) DO UPDATE SET
                secret = excluded.secret,
                confirmed_at = excluded.confirmed_at,
                last_used_step = excluded.last_used_step,
                updated_at = excluded.updated_at
            "#,
        )
        .bind(config.user_id.to_string())
        .bind(&config.secret)
        .bind(config.confirmed_at.map(fmt_dt))
        .bind(config.last_used_step)
        .bind(fmt_dt(config.created_at))
        .bind(fmt_dt(config.updated_at))
        .execute(&self.pool)
        .await
        .map_err(|e| DomainError::Internal(format!("DB upsert TOTP error: {e}")))?;
        Ok(())
    }

    async fn confirm(
        &self,
        user_id: Uuid,
        accepted_step: i64,
        now: DateTime<Utc>,
    ) -> Result<(), DomainError> {
        let result = sqlx::query(
            r#"
            UPDATE user_totp
            SET confirmed_at = ?, last_used_step = ?, updated_at = ?
            WHERE user_id = ? AND confirmed_at IS NULL
            "#,
        )
        .bind(fmt_dt(now))
        .bind(accepted_step)
        .bind(fmt_dt(now))
        .bind(user_id.to_string())
        .execute(&self.pool)
        .await
        .map_err(|e| DomainError::Internal(format!("DB confirm TOTP error: {e}")))?;
        if result.rows_affected() == 0 {
            return Err(DomainError::TotpNotEnabled);
        }
        Ok(())
    }

    async fn set_last_used_step(
        &self,
        user_id: Uuid,
        step: i64,
        now: DateTime<Utc>,
    ) -> Result<(), DomainError> {
        sqlx::query(
            r#"
            UPDATE user_totp
            SET last_used_step = ?, updated_at = ?
            WHERE user_id = ?
            "#,
        )
        .bind(step)
        .bind(fmt_dt(now))
        .bind(user_id.to_string())
        .execute(&self.pool)
        .await
        .map_err(|e| DomainError::Internal(format!("DB update TOTP step error: {e}")))?;
        Ok(())
    }

    async fn delete(&self, user_id: Uuid) -> Result<(), DomainError> {
        sqlx::query("DELETE FROM user_totp WHERE user_id = ?")
            .bind(user_id.to_string())
            .execute(&self.pool)
            .await
            .map_err(|e| DomainError::Internal(format!("DB delete TOTP error: {e}")))?;
        sqlx::query("DELETE FROM user_recovery_codes WHERE user_id = ?")
            .bind(user_id.to_string())
            .execute(&self.pool)
            .await
            .map_err(|e| DomainError::Internal(format!("DB delete recovery codes error: {e}")))?;
        Ok(())
    }

    async fn replace_recovery_codes(
        &self,
        user_id: Uuid,
        code_hashes: &[String],
        now: DateTime<Utc>,
    ) -> Result<(), DomainError> {
        let mut tx = self
            .pool
            .begin()
            .await
            .map_err(|e| DomainError::Internal(format!("DB begin recovery codes tx error: {e}")))?;
        sqlx::query("DELETE FROM user_recovery_codes WHERE user_id = ?")
            .bind(user_id.to_string())
            .execute(&mut *tx)
            .await
            .map_err(|e| DomainError::Internal(format!("DB clear recovery codes error: {e}")))?;
        for hash in code_hashes {
            sqlx::query(
                r#"
                INSERT INTO user_recovery_codes (id, user_id, code_hash, used_at, created_at)
                VALUES (?, ?, ?, NULL, ?)
                "#,
            )
            .bind(Uuid::now_v7().to_string())
            .bind(user_id.to_string())
            .bind(hash)
            .bind(fmt_dt(now))
            .execute(&mut *tx)
            .await
            .map_err(|e| DomainError::Internal(format!("DB insert recovery code error: {e}")))?;
        }
        tx.commit()
            .await
            .map_err(|e| DomainError::Internal(format!("DB commit recovery codes error: {e}")))?;
        Ok(())
    }

    async fn consume_recovery_code(
        &self,
        user_id: Uuid,
        code_hash: &str,
        now: DateTime<Utc>,
    ) -> Result<bool, DomainError> {
        let result = sqlx::query(
            r#"
            UPDATE user_recovery_codes
            SET used_at = ?
            WHERE user_id = ? AND code_hash = ? AND used_at IS NULL
            "#,
        )
        .bind(fmt_dt(now))
        .bind(user_id.to_string())
        .bind(code_hash)
        .execute(&self.pool)
        .await
        .map_err(|e| DomainError::Internal(format!("DB consume recovery code error: {e}")))?;
        Ok(result.rows_affected() > 0)
    }

    async fn count_unused_recovery_codes(
        &self,
        user_id: Uuid,
        _now: DateTime<Utc>,
    ) -> Result<u64, DomainError> {
        let count: i64 = sqlx::query_scalar(
            "SELECT COUNT(*) FROM user_recovery_codes WHERE user_id = ? AND used_at IS NULL",
        )
        .bind(user_id.to_string())
        .fetch_one(&self.pool)
        .await
        .map_err(|e| DomainError::Internal(format!("DB count recovery codes error: {e}")))?;
        Ok(u64::try_from(count).unwrap_or(0))
    }
}
