use super::db::{fmt_dt, parse_dt};
use crate::domain::entities::{
    UserTotpConfig, UserTwoFactorSummary, WebAuthnChallenge, WebAuthnChallengePurpose,
    WebAuthnCredential,
};
use crate::domain::errors::DomainError;
use crate::domain::ports::TwoFactorRepository;
use async_trait::async_trait;
use chrono::{DateTime, Utc};
use sqlx::{FromRow, SqlitePool};
use std::collections::HashSet;
use uuid::Uuid;

const SETTING_REQUIRE_2FA_GLOBAL: &str = "require_2fa_global";

#[derive(FromRow)]
struct TotpRow {
    user_id: String,
    secret_encrypted: String,
    is_enabled: i64,
    last_used_step: Option<i64>,
    created_at: String,
    confirmed_at: Option<String>,
}

#[derive(FromRow)]
struct WebAuthnCredentialRow {
    id: String,
    user_id: String,
    credential_id: String,
    name: String,
    public_key_cose: Vec<u8>,
    sign_count: i64,
    transports_json: String,
    created_at: String,
    last_used_at: Option<String>,
}

#[derive(FromRow)]
struct WebAuthnChallengeRow {
    id: String,
    user_id: String,
    purpose: String,
    challenge: String,
    rp_id: String,
    origin: String,
    expires_at: String,
    created_at: String,
}

impl TotpRow {
    fn into_domain(self) -> Result<UserTotpConfig, DomainError> {
        Ok(UserTotpConfig {
            user_id: Uuid::parse_str(&self.user_id)
                .map_err(|e| DomainError::Internal(format!("Invalid totp user UUID: {e}")))?,
            secret_encrypted: self.secret_encrypted,
            is_enabled: self.is_enabled != 0,
            last_used_step: self.last_used_step,
            created_at: parse_dt(&self.created_at)?,
            confirmed_at: self.confirmed_at.as_deref().map(parse_dt).transpose()?,
        })
    }
}

impl WebAuthnCredentialRow {
    fn into_domain(self) -> Result<WebAuthnCredential, DomainError> {
        let transports: Vec<String> =
            serde_json::from_str(&self.transports_json).unwrap_or_default();
        Ok(WebAuthnCredential {
            id: Uuid::parse_str(&self.id)
                .map_err(|e| DomainError::Internal(format!("Invalid credential UUID: {e}")))?,
            user_id: Uuid::parse_str(&self.user_id)
                .map_err(|e| DomainError::Internal(format!("Invalid user UUID: {e}")))?,
            credential_id: self.credential_id,
            name: self.name,
            public_key_cose: self.public_key_cose,
            sign_count: u32::try_from(self.sign_count).unwrap_or(0),
            transports,
            created_at: parse_dt(&self.created_at)?,
            last_used_at: self.last_used_at.as_deref().map(parse_dt).transpose()?,
        })
    }
}

impl WebAuthnChallengeRow {
    fn into_domain(self) -> Result<WebAuthnChallenge, DomainError> {
        let purpose = match self.purpose.as_str() {
            "register" => WebAuthnChallengePurpose::Register,
            "authenticate" => WebAuthnChallengePurpose::Authenticate,
            other => {
                return Err(DomainError::Internal(format!(
                    "Invalid WebAuthn challenge purpose '{other}'"
                )));
            }
        };
        Ok(WebAuthnChallenge {
            id: Uuid::parse_str(&self.id)
                .map_err(|e| DomainError::Internal(format!("Invalid challenge UUID: {e}")))?,
            user_id: Uuid::parse_str(&self.user_id)
                .map_err(|e| DomainError::Internal(format!("Invalid challenge user UUID: {e}")))?,
            purpose,
            challenge: self.challenge,
            rp_id: self.rp_id,
            origin: self.origin,
            expires_at: parse_dt(&self.expires_at)?,
            created_at: parse_dt(&self.created_at)?,
        })
    }
}

#[derive(Clone)]
pub struct SqliteTwoFactorRepository {
    pool: SqlitePool,
}

impl SqliteTwoFactorRepository {
    pub fn new(pool: SqlitePool) -> Self {
        Self { pool }
    }
}

#[async_trait]
impl TwoFactorRepository for SqliteTwoFactorRepository {
    async fn get_totp(&self, user_id: Uuid) -> Result<Option<UserTotpConfig>, DomainError> {
        let row = sqlx::query_as::<_, TotpRow>(
            r#"
            SELECT user_id, secret_encrypted, is_enabled, last_used_step, created_at, confirmed_at
            FROM user_totp
            WHERE user_id = ?
            "#,
        )
        .bind(user_id.to_string())
        .fetch_optional(&self.pool)
        .await
        .map_err(|e| DomainError::Internal(format!("DB get totp error: {e}")))?;

        row.map(TotpRow::into_domain).transpose()
    }

    async fn upsert_pending_totp(&self, config: &UserTotpConfig) -> Result<(), DomainError> {
        sqlx::query(
            r#"
            INSERT INTO user_totp (user_id, secret_encrypted, is_enabled, last_used_step, created_at, confirmed_at)
            VALUES (?, ?, 0, NULL, ?, NULL)
            ON CONFLICT(user_id) DO UPDATE SET
                secret_encrypted = excluded.secret_encrypted,
                is_enabled = 0,
                last_used_step = NULL,
                created_at = excluded.created_at,
                confirmed_at = NULL
            "#,
        )
        .bind(config.user_id.to_string())
        .bind(&config.secret_encrypted)
        .bind(fmt_dt(config.created_at))
        .execute(&self.pool)
        .await
        .map_err(|e| DomainError::Internal(format!("DB upsert pending totp error: {e}")))?;
        Ok(())
    }

    async fn enable_totp(
        &self,
        user_id: Uuid,
        last_used_step: i64,
        now: DateTime<Utc>,
    ) -> Result<bool, DomainError> {
        let res = sqlx::query(
            r#"
            UPDATE user_totp
            SET is_enabled = 1, last_used_step = ?, confirmed_at = ?
            WHERE user_id = ? AND is_enabled = 0
            "#,
        )
        .bind(last_used_step)
        .bind(fmt_dt(now))
        .bind(user_id.to_string())
        .execute(&self.pool)
        .await
        .map_err(|e| DomainError::Internal(format!("DB enable totp error: {e}")))?;

        Ok(res.rows_affected() > 0)
    }

    async fn update_totp_last_used_step(
        &self,
        user_id: Uuid,
        step: i64,
    ) -> Result<bool, DomainError> {
        let res = sqlx::query(
            r#"
            UPDATE user_totp
            SET last_used_step = ?
            WHERE user_id = ? AND is_enabled = 1 AND (last_used_step IS NULL OR last_used_step < ?)
            "#,
        )
        .bind(step)
        .bind(user_id.to_string())
        .bind(step)
        .execute(&self.pool)
        .await
        .map_err(|e| DomainError::Internal(format!("DB update totp step error: {e}")))?;
        Ok(res.rows_affected() > 0)
    }

    async fn delete_totp(&self, user_id: Uuid) -> Result<(), DomainError> {
        sqlx::query("DELETE FROM user_totp WHERE user_id = ?")
            .bind(user_id.to_string())
            .execute(&self.pool)
            .await
            .map_err(|e| DomainError::Internal(format!("DB delete totp error: {e}")))?;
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
            .map_err(|e| DomainError::Internal(format!("DB begin tx error: {e}")))?;

        let uid = user_id.to_string();
        sqlx::query("DELETE FROM user_recovery_codes WHERE user_id = ?")
            .bind(&uid)
            .execute(&mut *tx)
            .await
            .map_err(|e| DomainError::Internal(format!("DB clear recovery codes error: {e}")))?;

        let created = fmt_dt(now);
        for hash in code_hashes {
            sqlx::query(
                r#"
                INSERT INTO user_recovery_codes (id, user_id, code_hash, used_at, created_at)
                VALUES (?, ?, ?, NULL, ?)
                "#,
            )
            .bind(Uuid::now_v7().to_string())
            .bind(&uid)
            .bind(hash)
            .bind(&created)
            .execute(&mut *tx)
            .await
            .map_err(|e| DomainError::Internal(format!("DB insert recovery code error: {e}")))?;
        }

        tx.commit()
            .await
            .map_err(|e| DomainError::Internal(format!("DB commit tx error: {e}")))?;
        Ok(())
    }

    async fn count_unused_recovery_codes(&self, user_id: Uuid) -> Result<u32, DomainError> {
        let count: i64 = sqlx::query_scalar(
            "SELECT COUNT(*) FROM user_recovery_codes WHERE user_id = ? AND used_at IS NULL",
        )
        .bind(user_id.to_string())
        .fetch_one(&self.pool)
        .await
        .map_err(|e| DomainError::Internal(format!("DB count recovery codes error: {e}")))?;
        Ok(u32::try_from(count).unwrap_or(0))
    }

    async fn consume_recovery_code(
        &self,
        user_id: Uuid,
        code_hash: &str,
        now: DateTime<Utc>,
    ) -> Result<bool, DomainError> {
        let res = sqlx::query(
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
        Ok(res.rows_affected() > 0)
    }

    async fn delete_recovery_codes(&self, user_id: Uuid) -> Result<(), DomainError> {
        sqlx::query("DELETE FROM user_recovery_codes WHERE user_id = ?")
            .bind(user_id.to_string())
            .execute(&self.pool)
            .await
            .map_err(|e| DomainError::Internal(format!("DB delete recovery codes error: {e}")))?;
        Ok(())
    }

    async fn list_webauthn_credentials(
        &self,
        user_id: Uuid,
    ) -> Result<Vec<WebAuthnCredential>, DomainError> {
        let rows = sqlx::query_as::<_, WebAuthnCredentialRow>(
            r#"
            SELECT id, user_id, credential_id, name, public_key_cose, sign_count, transports_json, created_at, last_used_at
            FROM user_webauthn_credentials
            WHERE user_id = ?
            ORDER BY created_at ASC
            "#,
        )
        .bind(user_id.to_string())
        .fetch_all(&self.pool)
        .await
        .map_err(|e| DomainError::Internal(format!("DB list webauthn creds error: {e}")))?;

        rows.into_iter()
            .map(WebAuthnCredentialRow::into_domain)
            .collect()
    }

    async fn find_webauthn_by_credential_id(
        &self,
        user_id: Uuid,
        credential_id: &str,
    ) -> Result<Option<WebAuthnCredential>, DomainError> {
        let row = sqlx::query_as::<_, WebAuthnCredentialRow>(
            r#"
            SELECT id, user_id, credential_id, name, public_key_cose, sign_count, transports_json, created_at, last_used_at
            FROM user_webauthn_credentials
            WHERE user_id = ? AND credential_id = ?
            "#,
        )
        .bind(user_id.to_string())
        .bind(credential_id)
        .fetch_optional(&self.pool)
        .await
        .map_err(|e| DomainError::Internal(format!("DB find webauthn cred error: {e}")))?;

        row.map(WebAuthnCredentialRow::into_domain).transpose()
    }

    async fn create_webauthn_credential(
        &self,
        credential: &WebAuthnCredential,
    ) -> Result<(), DomainError> {
        let transports_json =
            serde_json::to_string(&credential.transports).unwrap_or_else(|_| "[]".to_string());
        let res = sqlx::query(
            r#"
            INSERT INTO user_webauthn_credentials
                (id, user_id, credential_id, name, public_key_cose, sign_count, transports_json, created_at, last_used_at)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
            "#,
        )
        .bind(credential.id.to_string())
        .bind(credential.user_id.to_string())
        .bind(&credential.credential_id)
        .bind(&credential.name)
        .bind(&credential.public_key_cose)
        .bind(i64::from(credential.sign_count))
        .bind(transports_json)
        .bind(fmt_dt(credential.created_at))
        .bind(credential.last_used_at.map(fmt_dt))
        .execute(&self.pool)
        .await;

        match res {
            Ok(_) => Ok(()),
            Err(sqlx::Error::Database(db_err)) if db_err.is_unique_violation() => Err(
                DomainError::AlreadyExists("This security key is already registered.".to_string()),
            ),
            Err(e) => Err(DomainError::Internal(format!(
                "DB insert webauthn cred error: {e}"
            ))),
        }
    }

    async fn update_webauthn_usage(
        &self,
        id: Uuid,
        new_sign_count: u32,
        now: DateTime<Utc>,
    ) -> Result<(), DomainError> {
        sqlx::query(
            r#"
            UPDATE user_webauthn_credentials
            SET sign_count = ?, last_used_at = ?
            WHERE id = ?
            "#,
        )
        .bind(i64::from(new_sign_count))
        .bind(fmt_dt(now))
        .bind(id.to_string())
        .execute(&self.pool)
        .await
        .map_err(|e| DomainError::Internal(format!("DB update webauthn usage error: {e}")))?;
        Ok(())
    }

    async fn delete_webauthn_credential(
        &self,
        user_id: Uuid,
        id: Uuid,
    ) -> Result<bool, DomainError> {
        let res = sqlx::query("DELETE FROM user_webauthn_credentials WHERE id = ? AND user_id = ?")
            .bind(id.to_string())
            .bind(user_id.to_string())
            .execute(&self.pool)
            .await
            .map_err(|e| DomainError::Internal(format!("DB delete webauthn cred error: {e}")))?;
        Ok(res.rows_affected() > 0)
    }

    async fn create_webauthn_challenge(
        &self,
        challenge: &WebAuthnChallenge,
    ) -> Result<(), DomainError> {
        // Opportunistically clean expired challenges
        let _ = sqlx::query("DELETE FROM webauthn_challenges WHERE expires_at < ?")
            .bind(fmt_dt(challenge.created_at))
            .execute(&self.pool)
            .await;

        sqlx::query(
            r#"
            INSERT INTO webauthn_challenges (id, user_id, purpose, challenge, rp_id, origin, expires_at, created_at)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?)
            "#,
        )
        .bind(challenge.id.to_string())
        .bind(challenge.user_id.to_string())
        .bind(challenge.purpose.as_str())
        .bind(&challenge.challenge)
        .bind(&challenge.rp_id)
        .bind(&challenge.origin)
        .bind(fmt_dt(challenge.expires_at))
        .bind(fmt_dt(challenge.created_at))
        .execute(&self.pool)
        .await
        .map_err(|e| DomainError::Internal(format!("DB insert webauthn challenge error: {e}")))?;
        Ok(())
    }

    async fn consume_webauthn_challenge(
        &self,
        id: Uuid,
        user_id: Uuid,
        purpose: WebAuthnChallengePurpose,
        now: DateTime<Utc>,
    ) -> Result<Option<WebAuthnChallenge>, DomainError> {
        let mut tx = self
            .pool
            .begin()
            .await
            .map_err(|e| DomainError::Internal(format!("DB begin tx error: {e}")))?;

        let row = sqlx::query_as::<_, WebAuthnChallengeRow>(
            r#"
            SELECT id, user_id, purpose, challenge, rp_id, origin, expires_at, created_at
            FROM webauthn_challenges
            WHERE id = ? AND user_id = ? AND purpose = ?
            "#,
        )
        .bind(id.to_string())
        .bind(user_id.to_string())
        .bind(purpose.as_str())
        .fetch_optional(&mut *tx)
        .await
        .map_err(|e| DomainError::Internal(format!("DB fetch webauthn challenge error: {e}")))?;

        let Some(row) = row else {
            return Ok(None);
        };

        sqlx::query("DELETE FROM webauthn_challenges WHERE id = ?")
            .bind(id.to_string())
            .execute(&mut *tx)
            .await
            .map_err(|e| {
                DomainError::Internal(format!("DB delete webauthn challenge error: {e}"))
            })?;

        tx.commit()
            .await
            .map_err(|e| DomainError::Internal(format!("DB commit tx error: {e}")))?;

        let parsed = row.into_domain()?;
        if now >= parsed.expires_at {
            return Ok(None);
        }
        Ok(Some(parsed))
    }

    async fn is_two_factor_token_consumed(&self, jti: Uuid) -> Result<bool, DomainError> {
        let count: i64 =
            sqlx::query_scalar("SELECT COUNT(*) FROM consumed_two_factor_tokens WHERE jti = ?")
                .bind(jti.to_string())
                .fetch_one(&self.pool)
                .await
                .map_err(|e| {
                    DomainError::Internal(format!("DB check consumed 2fa token error: {e}"))
                })?;
        Ok(count > 0)
    }

    async fn consume_two_factor_token(
        &self,
        jti: Uuid,
        expires_at: DateTime<Utc>,
        now: DateTime<Utc>,
    ) -> Result<bool, DomainError> {
        // Opportunistically purge expired token markers so the table stays bounded.
        let _ = sqlx::query("DELETE FROM consumed_two_factor_tokens WHERE expires_at < ?")
            .bind(fmt_dt(now))
            .execute(&self.pool)
            .await;

        let res = sqlx::query(
            r#"
            INSERT OR IGNORE INTO consumed_two_factor_tokens (jti, expires_at)
            VALUES (?, ?)
            "#,
        )
        .bind(jti.to_string())
        .bind(fmt_dt(expires_at))
        .execute(&self.pool)
        .await
        .map_err(|e| DomainError::Internal(format!("DB consume 2fa token error: {e}")))?;

        Ok(res.rows_affected() > 0)
    }

    async fn reset_all_for_user(&self, user_id: Uuid) -> Result<(), DomainError> {
        let mut tx = self
            .pool
            .begin()
            .await
            .map_err(|e| DomainError::Internal(format!("DB begin tx error: {e}")))?;
        let uid = user_id.to_string();
        sqlx::query("DELETE FROM user_totp WHERE user_id = ?")
            .bind(&uid)
            .execute(&mut *tx)
            .await
            .map_err(|e| DomainError::Internal(format!("DB reset totp error: {e}")))?;
        sqlx::query("DELETE FROM user_recovery_codes WHERE user_id = ?")
            .bind(&uid)
            .execute(&mut *tx)
            .await
            .map_err(|e| DomainError::Internal(format!("DB reset recovery codes error: {e}")))?;
        sqlx::query("DELETE FROM user_webauthn_credentials WHERE user_id = ?")
            .bind(&uid)
            .execute(&mut *tx)
            .await
            .map_err(|e| DomainError::Internal(format!("DB reset webauthn creds error: {e}")))?;
        sqlx::query("DELETE FROM webauthn_challenges WHERE user_id = ?")
            .bind(&uid)
            .execute(&mut *tx)
            .await
            .map_err(|e| DomainError::Internal(format!("DB reset challenges error: {e}")))?;
        tx.commit()
            .await
            .map_err(|e| DomainError::Internal(format!("DB commit tx error: {e}")))?;
        Ok(())
    }

    async fn get_summary(&self, user_id: Uuid) -> Result<UserTwoFactorSummary, DomainError> {
        let uid = user_id.to_string();
        let totp_enabled: i64 = sqlx::query_scalar(
            "SELECT COUNT(*) FROM user_totp WHERE user_id = ? AND is_enabled = 1",
        )
        .bind(&uid)
        .fetch_one(&self.pool)
        .await
        .map_err(|e| DomainError::Internal(format!("DB totp summary error: {e}")))?;

        let key_count: i64 =
            sqlx::query_scalar("SELECT COUNT(*) FROM user_webauthn_credentials WHERE user_id = ?")
                .bind(&uid)
                .fetch_one(&self.pool)
                .await
                .map_err(|e| DomainError::Internal(format!("DB webauthn summary error: {e}")))?;

        let recovery_count = self.count_unused_recovery_codes(user_id).await?;

        Ok(UserTwoFactorSummary {
            totp_enabled: totp_enabled > 0,
            security_key_count: u32::try_from(key_count).unwrap_or(0),
            recovery_codes_remaining: recovery_count,
        })
    }

    async fn list_enabled_user_ids(&self) -> Result<HashSet<Uuid>, DomainError> {
        let rows: Vec<String> = sqlx::query_scalar(
            r#"
            SELECT user_id FROM user_totp WHERE is_enabled = 1
            UNION
            SELECT DISTINCT user_id FROM user_webauthn_credentials
            "#,
        )
        .fetch_all(&self.pool)
        .await
        .map_err(|e| DomainError::Internal(format!("DB list 2fa enabled users error: {e}")))?;

        let mut set = HashSet::with_capacity(rows.len());
        for raw in rows {
            if let Ok(id) = Uuid::parse_str(&raw) {
                set.insert(id);
            }
        }
        Ok(set)
    }

    async fn get_global_require_2fa(&self) -> Result<bool, DomainError> {
        let val: Option<String> =
            sqlx::query_scalar("SELECT value FROM app_settings WHERE key = ?")
                .bind(SETTING_REQUIRE_2FA_GLOBAL)
                .fetch_optional(&self.pool)
                .await
                .map_err(|e| DomainError::Internal(format!("DB get app_setting error: {e}")))?;
        Ok(val.is_some_and(|v| v.eq_ignore_ascii_case("true") || v == "1"))
    }

    async fn set_global_require_2fa(
        &self,
        enabled: bool,
        now: DateTime<Utc>,
    ) -> Result<(), DomainError> {
        sqlx::query(
            r#"
            INSERT INTO app_settings (key, value, updated_at)
            VALUES (?, ?, ?)
            ON CONFLICT(key) DO UPDATE SET
                value = excluded.value,
                updated_at = excluded.updated_at
            "#,
        )
        .bind(SETTING_REQUIRE_2FA_GLOBAL)
        .bind(if enabled { "true" } else { "false" })
        .bind(fmt_dt(now))
        .execute(&self.pool)
        .await
        .map_err(|e| DomainError::Internal(format!("DB set app_setting error: {e}")))?;
        Ok(())
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::infrastructure::persistence::db::init_sqlite_pool;
    use chrono::Duration;
    use tempfile::TempDir;

    async fn setup_repo_with_user() -> (TempDir, SqlitePool, SqliteTwoFactorRepository, Uuid) {
        let dir = TempDir::new().unwrap();
        let pool = init_sqlite_pool(dir.path()).await.unwrap();
        let user_id = Uuid::now_v7();
        let now = fmt_dt(Utc::now());
        sqlx::query(
            r#"
            INSERT INTO users (id, username, password_hash, role, is_active, require_2fa, created_at, updated_at)
            VALUES (?, 'alice', 'hash', 'user', 1, 0, ?, ?)
            "#,
        )
        .bind(user_id.to_string())
        .bind(&now)
        .bind(&now)
        .execute(&pool)
        .await
        .unwrap();
        let repo = SqliteTwoFactorRepository::new(pool.clone());
        (dir, pool, repo, user_id)
    }

    #[tokio::test]
    async fn enable_totp_is_atomic_and_rejects_second_enable() {
        let (_dir, _pool, repo, user_id) = setup_repo_with_user().await;
        let now = Utc::now();
        repo.upsert_pending_totp(&UserTotpConfig {
            user_id,
            secret_encrypted: "enc".to_string(),
            is_enabled: false,
            last_used_step: None,
            created_at: now,
            confirmed_at: None,
        })
        .await
        .unwrap();

        let first = repo.enable_totp(user_id, 42, now).await.unwrap();
        let second = repo.enable_totp(user_id, 42, now).await.unwrap();
        assert!(first);
        assert!(!second);
    }

    #[tokio::test]
    async fn create_webauthn_challenge_purges_expired_rows() {
        let (_dir, pool, repo, user_id) = setup_repo_with_user().await;
        let now = Utc::now();
        let expired_id = Uuid::now_v7();
        let fresh_id = Uuid::now_v7();

        repo.create_webauthn_challenge(&WebAuthnChallenge {
            id: expired_id,
            user_id,
            purpose: WebAuthnChallengePurpose::Register,
            challenge: "old".to_string(),
            rp_id: "localhost".to_string(),
            origin: "http://localhost:3000".to_string(),
            expires_at: now - Duration::seconds(60),
            created_at: now - Duration::seconds(360),
        })
        .await
        .unwrap();

        repo.create_webauthn_challenge(&WebAuthnChallenge {
            id: fresh_id,
            user_id,
            purpose: WebAuthnChallengePurpose::Register,
            challenge: "fresh".to_string(),
            rp_id: "localhost".to_string(),
            origin: "http://localhost:3000".to_string(),
            expires_at: now + Duration::seconds(300),
            created_at: now,
        })
        .await
        .unwrap();

        let remaining: i64 = sqlx::query_scalar("SELECT COUNT(*) FROM webauthn_challenges")
            .fetch_one(&pool)
            .await
            .unwrap();
        assert_eq!(remaining, 1);
    }

    #[tokio::test]
    async fn consume_two_factor_token_is_single_use_and_purges_expired() {
        let (_dir, pool, repo, _user_id) = setup_repo_with_user().await;
        let now = Utc::now();
        let expired_jti = Uuid::now_v7();
        let active_jti = Uuid::now_v7();

        assert!(
            repo.consume_two_factor_token(
                expired_jti,
                now - Duration::seconds(10),
                now - Duration::seconds(20)
            )
            .await
            .unwrap()
        );
        assert!(
            repo.consume_two_factor_token(active_jti, now + Duration::seconds(300), now)
                .await
                .unwrap()
        );
        assert!(repo.is_two_factor_token_consumed(active_jti).await.unwrap());
        // Second consumption of same jti must fail
        assert!(
            !repo
                .consume_two_factor_token(active_jti, now + Duration::seconds(300), now)
                .await
                .unwrap()
        );

        let count: i64 = sqlx::query_scalar("SELECT COUNT(*) FROM consumed_two_factor_tokens")
            .fetch_one(&pool)
            .await
            .unwrap();
        assert_eq!(count, 1);
    }
}
