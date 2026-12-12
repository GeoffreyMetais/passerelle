use super::db::{fmt_dt, parse_dt};
use crate::domain::entities::{User, UserRole, UserRootPermission};
use crate::domain::errors::DomainError;
use crate::domain::ports::{UserPatch, UserRepository};
use crate::domain::value_objects::Username;
use async_trait::async_trait;
use chrono::{DateTime, Utc};
use sqlx::{FromRow, SqlitePool};
use std::collections::HashMap;
use uuid::Uuid;

#[derive(FromRow)]
struct UserRow {
    id: String,
    username: String,
    password_hash: String,
    role: String,
    is_active: i64,
    require_2fa: i64,
    created_at: String,
    updated_at: String,
}

#[derive(FromRow)]
struct PermissionRow {
    user_id: String,
    root_name: String,
    can_write: i64,
}

impl UserRow {
    fn into_domain(self, root_permissions: Vec<UserRootPermission>) -> Result<User, DomainError> {
        let id = Uuid::parse_str(&self.id)
            .map_err(|e| DomainError::Internal(format!("Invalid user UUID: {e}")))?;
        let role = UserRole::parse(&self.role)?;
        Ok(User {
            id,
            username: Username::from_trusted(self.username),
            password_hash: self.password_hash,
            role,
            is_active: self.is_active != 0,
            require_2fa: self.require_2fa != 0,
            root_permissions,
            created_at: parse_dt(&self.created_at)?,
            updated_at: parse_dt(&self.updated_at)?,
        })
    }
}

#[derive(Clone)]
pub struct SqliteUserRepository {
    pool: SqlitePool,
}

impl SqliteUserRepository {
    pub fn new(pool: SqlitePool) -> Self {
        Self { pool }
    }

    async fn load_permissions_for_user(
        &self,
        user_id: &str,
    ) -> Result<Vec<UserRootPermission>, DomainError> {
        let rows = sqlx::query_as::<_, PermissionRow>(
            r#"
            SELECT user_id, root_name, can_write
            FROM user_root_permissions
            WHERE user_id = ?
            ORDER BY root_name ASC
            "#,
        )
        .bind(user_id)
        .fetch_all(&self.pool)
        .await
        .map_err(|e| DomainError::Internal(format!("DB load user permissions error: {e}")))?;

        Ok(rows
            .into_iter()
            .map(|r| UserRootPermission {
                root_name: r.root_name,
                can_write: r.can_write != 0,
            })
            .collect())
    }
}

#[async_trait]
impl UserRepository for SqliteUserRepository {
    async fn count(&self) -> Result<u64, DomainError> {
        let count: i64 = sqlx::query_scalar("SELECT COUNT(*) FROM users")
            .fetch_one(&self.pool)
            .await
            .map_err(|e| DomainError::Internal(format!("DB count users error: {e}")))?;
        Ok(u64::try_from(count).unwrap_or(0))
    }

    async fn count_active_admins(&self) -> Result<u64, DomainError> {
        let count: i64 =
            sqlx::query_scalar("SELECT COUNT(*) FROM users WHERE role = 'admin' AND is_active = 1")
                .fetch_one(&self.pool)
                .await
                .map_err(|e| DomainError::Internal(format!("DB count active admins error: {e}")))?;
        Ok(u64::try_from(count).unwrap_or(0))
    }

    async fn find_by_id(&self, id: Uuid) -> Result<Option<User>, DomainError> {
        let id_str = id.to_string();
        let row = sqlx::query_as::<_, UserRow>(
            r#"
            SELECT id, username, password_hash, role, is_active, require_2fa, created_at, updated_at
            FROM users
            WHERE id = ?
            "#,
        )
        .bind(&id_str)
        .fetch_optional(&self.pool)
        .await
        .map_err(|e| DomainError::Internal(format!("DB find user by id error: {e}")))?;

        match row {
            Some(r) => {
                let perms = self.load_permissions_for_user(&id_str).await?;
                Ok(Some(r.into_domain(perms)?))
            }
            None => Ok(None),
        }
    }

    async fn find_by_username(&self, username: &str) -> Result<Option<User>, DomainError> {
        let row = sqlx::query_as::<_, UserRow>(
            r#"
            SELECT id, username, password_hash, role, is_active, require_2fa, created_at, updated_at
            FROM users
            WHERE username = ?
            "#,
        )
        .bind(username)
        .fetch_optional(&self.pool)
        .await
        .map_err(|e| DomainError::Internal(format!("DB find user by username error: {e}")))?;

        match row {
            Some(r) => {
                let perms = self.load_permissions_for_user(&r.id).await?;
                Ok(Some(r.into_domain(perms)?))
            }
            None => Ok(None),
        }
    }

    async fn list_all(&self) -> Result<Vec<User>, DomainError> {
        let rows = sqlx::query_as::<_, UserRow>(
            r#"
            SELECT id, username, password_hash, role, is_active, require_2fa, created_at, updated_at
            FROM users
            ORDER BY created_at ASC
            "#,
        )
        .fetch_all(&self.pool)
        .await
        .map_err(|e| DomainError::Internal(format!("DB list users error: {e}")))?;

        let perm_rows = sqlx::query_as::<_, PermissionRow>(
            r#"
            SELECT user_id, root_name, can_write
            FROM user_root_permissions
            ORDER BY root_name ASC
            "#,
        )
        .fetch_all(&self.pool)
        .await
        .map_err(|e| DomainError::Internal(format!("DB list user permissions error: {e}")))?;

        let mut perms_by_user: HashMap<String, Vec<UserRootPermission>> = HashMap::new();
        for p in perm_rows {
            perms_by_user
                .entry(p.user_id)
                .or_default()
                .push(UserRootPermission {
                    root_name: p.root_name,
                    can_write: p.can_write != 0,
                });
        }

        rows.into_iter()
            .map(|r| {
                let perms = perms_by_user.remove(&r.id).unwrap_or_default();
                r.into_domain(perms)
            })
            .collect()
    }

    async fn create(&self, user: &User) -> Result<(), DomainError> {
        let mut tx = self
            .pool
            .begin()
            .await
            .map_err(|e| DomainError::Internal(format!("DB begin tx error: {e}")))?;

        let res = sqlx::query(
            r#"
            INSERT INTO users (id, username, password_hash, role, is_active, require_2fa, created_at, updated_at)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?)
            "#,
        )
        .bind(user.id.to_string())
        .bind(user.username.as_str())
        .bind(&user.password_hash)
        .bind(user.role.as_str())
        .bind(i64::from(user.is_active))
        .bind(i64::from(user.require_2fa))
        .bind(fmt_dt(user.created_at))
        .bind(fmt_dt(user.updated_at))
        .execute(&mut *tx)
        .await;

        match res {
            Ok(_) => {}
            Err(sqlx::Error::Database(db_err)) if db_err.is_unique_violation() => {
                return Err(DomainError::UserAlreadyExists);
            }
            Err(e) => {
                return Err(DomainError::Internal(format!("DB insert user error: {e}")));
            }
        }

        let user_id_str = user.id.to_string();
        for perm in &user.root_permissions {
            sqlx::query(
                r#"
                INSERT OR REPLACE INTO user_root_permissions (user_id, root_name, can_write)
                VALUES (?, ?, ?)
                "#,
            )
            .bind(&user_id_str)
            .bind(&perm.root_name)
            .bind(i64::from(perm.can_write))
            .execute(&mut *tx)
            .await
            .map_err(|e| DomainError::Internal(format!("DB insert permission error: {e}")))?;
        }

        tx.commit()
            .await
            .map_err(|e| DomainError::Internal(format!("DB commit tx error: {e}")))?;

        Ok(())
    }

    async fn create_first_admin_atomic(&self, user: &User) -> Result<(), DomainError> {
        let mut tx = self
            .pool
            .begin()
            .await
            .map_err(|e| DomainError::Internal(format!("DB begin tx error: {e}")))?;

        let existing_count: i64 = sqlx::query_scalar("SELECT COUNT(*) FROM users")
            .fetch_one(&mut *tx)
            .await
            .map_err(|e| DomainError::Internal(format!("DB count users error: {e}")))?;

        if existing_count > 0 {
            return Err(DomainError::SetupAlreadyCompleted);
        }

        let res = sqlx::query(
            r#"
            INSERT INTO users (id, username, password_hash, role, is_active, require_2fa, created_at, updated_at)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?)
            "#,
        )
        .bind(user.id.to_string())
        .bind(user.username.as_str())
        .bind(&user.password_hash)
        .bind(user.role.as_str())
        .bind(i64::from(user.is_active))
        .bind(i64::from(user.require_2fa))
        .bind(fmt_dt(user.created_at))
        .bind(fmt_dt(user.updated_at))
        .execute(&mut *tx)
        .await;

        match res {
            Ok(_) => {}
            Err(sqlx::Error::Database(db_err)) if db_err.is_unique_violation() => {
                return Err(DomainError::SetupAlreadyCompleted);
            }
            Err(e) => {
                return Err(DomainError::Internal(format!(
                    "DB insert first admin error: {e}"
                )));
            }
        }

        tx.commit()
            .await
            .map_err(|e| DomainError::Internal(format!("DB commit tx error: {e}")))?;

        Ok(())
    }

    async fn update(
        &self,
        id: Uuid,
        patch: UserPatch,
        now: DateTime<Utc>,
    ) -> Result<User, DomainError> {
        let existing = self.find_by_id(id).await?.ok_or(DomainError::NotFound)?;
        let new_role = patch.role.unwrap_or(existing.role);
        let new_is_active = patch.is_active.unwrap_or(existing.is_active);
        let new_require_2fa = patch.require_2fa.unwrap_or(existing.require_2fa);
        let id_str = id.to_string();

        let mut tx = self
            .pool
            .begin()
            .await
            .map_err(|e| DomainError::Internal(format!("DB begin tx error: {e}")))?;

        sqlx::query(
            r#"
            UPDATE users
            SET role = ?, is_active = ?, require_2fa = ?, updated_at = ?
            WHERE id = ?
            "#,
        )
        .bind(new_role.as_str())
        .bind(i64::from(new_is_active))
        .bind(i64::from(new_require_2fa))
        .bind(fmt_dt(now))
        .bind(&id_str)
        .execute(&mut *tx)
        .await
        .map_err(|e| DomainError::Internal(format!("DB update user error: {e}")))?;

        if let Some(perms) = patch.root_permissions {
            sqlx::query("DELETE FROM user_root_permissions WHERE user_id = ?")
                .bind(&id_str)
                .execute(&mut *tx)
                .await
                .map_err(|e| {
                    DomainError::Internal(format!("DB clear user permissions error: {e}"))
                })?;

            for perm in perms {
                sqlx::query(
                    r#"
                    INSERT OR REPLACE INTO user_root_permissions (user_id, root_name, can_write)
                    VALUES (?, ?, ?)
                    "#,
                )
                .bind(&id_str)
                .bind(&perm.root_name)
                .bind(i64::from(perm.can_write))
                .execute(&mut *tx)
                .await
                .map_err(|e| DomainError::Internal(format!("DB insert permission error: {e}")))?;
            }
        }

        tx.commit()
            .await
            .map_err(|e| DomainError::Internal(format!("DB commit tx error: {e}")))?;

        self.find_by_id(id).await?.ok_or(DomainError::NotFound)
    }

    async fn update_password(
        &self,
        id: Uuid,
        new_password_hash: &str,
        now: DateTime<Utc>,
    ) -> Result<(), DomainError> {
        let res = sqlx::query(
            r#"
            UPDATE users
            SET password_hash = ?, updated_at = ?
            WHERE id = ?
            "#,
        )
        .bind(new_password_hash)
        .bind(fmt_dt(now))
        .bind(id.to_string())
        .execute(&self.pool)
        .await
        .map_err(|e| DomainError::Internal(format!("DB update password error: {e}")))?;

        if res.rows_affected() == 0 {
            return Err(DomainError::NotFound);
        }
        Ok(())
    }

    async fn delete(&self, id: Uuid) -> Result<(), DomainError> {
        let res = sqlx::query("DELETE FROM users WHERE id = ?")
            .bind(id.to_string())
            .execute(&self.pool)
            .await
            .map_err(|e| DomainError::Internal(format!("DB delete user error: {e}")))?;

        if res.rows_affected() == 0 {
            return Err(DomainError::NotFound);
        }
        Ok(())
    }
}
