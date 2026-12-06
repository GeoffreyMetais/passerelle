use super::db::{fmt_dt, parse_dt};
use crate::domain::entities::RootFolder;
use crate::domain::errors::DomainError;
use crate::domain::ports::RootFolderRepository;
use crate::domain::value_objects::RootName;
use async_trait::async_trait;
use sqlx::{Row, SqlitePool};
use uuid::Uuid;

#[derive(Clone)]
pub struct SqliteRootFolderRepository {
    pool: SqlitePool,
}

impl SqliteRootFolderRepository {
    pub fn new(pool: SqlitePool) -> Self {
        Self { pool }
    }
}

#[async_trait]
impl RootFolderRepository for SqliteRootFolderRepository {
    async fn list(&self) -> Result<Vec<RootFolder>, DomainError> {
        let rows = sqlx::query(
            "SELECT id, name, path, is_read_only, created_at FROM root_folders ORDER BY created_at ASC",
        )
        .fetch_all(&self.pool)
        .await
        .map_err(|e| DomainError::Internal(format!("SQLite list root_folders error: {e}")))?;

        let mut out = Vec::with_capacity(rows.len());
        for row in rows {
            let id_str: String = row.get("id");
            let id = Uuid::parse_str(&id_str)
                .map_err(|e| DomainError::Internal(format!("Invalid root_folder UUID: {e}")))?;
            let name_str: String = row.get("name");
            let path: String = row.get("path");
            let is_read_only: i64 = row.get("is_read_only");
            let created_at_str: String = row.get("created_at");
            let created_at = parse_dt(&created_at_str)?;

            out.push(RootFolder {
                id: Some(id),
                name: RootName::from_trusted(name_str),
                path,
                is_static: false,
                is_read_only: is_read_only != 0,
                is_os_read_only: false,
                created_at: Some(created_at),
            });
        }

        Ok(out)
    }

    async fn find_by_id(&self, id: Uuid) -> Result<Option<RootFolder>, DomainError> {
        let row = sqlx::query(
            "SELECT id, name, path, is_read_only, created_at FROM root_folders WHERE id = ?",
        )
        .bind(id.to_string())
        .fetch_optional(&self.pool)
        .await
        .map_err(|e| DomainError::Internal(format!("SQLite find_by_id root_folder error: {e}")))?;

        let Some(row) = row else {
            return Ok(None);
        };

        let id_str: String = row.get("id");
        let parsed_id = Uuid::parse_str(&id_str)
            .map_err(|e| DomainError::Internal(format!("Invalid root_folder UUID: {e}")))?;
        let name_str: String = row.get("name");
        let path: String = row.get("path");
        let is_read_only: i64 = row.get("is_read_only");
        let created_at_str: String = row.get("created_at");
        let created_at = parse_dt(&created_at_str)?;

        Ok(Some(RootFolder {
            id: Some(parsed_id),
            name: RootName::from_trusted(name_str),
            path,
            is_static: false,
            is_read_only: is_read_only != 0,
            is_os_read_only: false,
            created_at: Some(created_at),
        }))
    }

    async fn create(&self, root: &RootFolder) -> Result<(), DomainError> {
        let id = root
            .id
            .ok_or_else(|| DomainError::Internal("Dynamic root folder missing id".to_string()))?;
        let created_at = root.created_at.ok_or_else(|| {
            DomainError::Internal("Dynamic root folder missing created_at".to_string())
        })?;

        let res = sqlx::query(
            "INSERT INTO root_folders (id, name, path, is_read_only, created_at) VALUES (?, ?, ?, ?, ?)",
        )
        .bind(id.to_string())
        .bind(root.name.as_str())
        .bind(&root.path)
        .bind(i64::from(root.is_read_only))
        .bind(fmt_dt(created_at))
        .execute(&self.pool)
        .await;

        match res {
            Ok(_) => Ok(()),
            Err(sqlx::Error::Database(db_err)) if db_err.is_unique_violation() => {
                Err(DomainError::RootAlreadyExists)
            }
            Err(e) => Err(DomainError::Internal(format!(
                "SQLite create root_folder error: {e}"
            ))),
        }
    }

    async fn update_read_only(&self, id: Uuid, is_read_only: bool) -> Result<bool, DomainError> {
        let res = sqlx::query("UPDATE root_folders SET is_read_only = ? WHERE id = ?")
            .bind(i64::from(is_read_only))
            .bind(id.to_string())
            .execute(&self.pool)
            .await
            .map_err(|e| DomainError::Internal(format!("SQLite update root_folder error: {e}")))?;

        Ok(res.rows_affected() > 0)
    }

    async fn delete(&self, id: Uuid) -> Result<bool, DomainError> {
        let res = sqlx::query("DELETE FROM root_folders WHERE id = ?")
            .bind(id.to_string())
            .execute(&self.pool)
            .await
            .map_err(|e| DomainError::Internal(format!("SQLite delete root_folder error: {e}")))?;

        Ok(res.rows_affected() > 0)
    }
}
