use super::db::{fmt_dt, parse_dt};
use crate::domain::entities::FileRequest;
use crate::domain::errors::DomainError;
use crate::domain::ports::{FileRequestPatch, FileRequestRepository};
use crate::domain::value_objects::{RelativeFilePath, Slug};
use async_trait::async_trait;
use chrono::{DateTime, Utc};
use sqlx::{FromRow, SqlitePool};
use uuid::Uuid;

#[derive(FromRow)]
struct FileRequestRow {
    id: String,
    slug: String,
    title: String,
    description: Option<String>,
    destination_path: String,
    password_hash: Option<String>,
    expires_at: Option<String>,
    max_files: Option<i64>,
    uploaded_files_count: i64,
    max_file_size_bytes: Option<i64>,
    max_total_bytes: Option<i64>,
    uploaded_total_bytes: i64,
    allowed_extensions: Option<String>,
    is_revoked: i64,
    created_by_user_id: Option<String>,
    created_by_username: Option<String>,
    created_at: String,
    last_upload_at: Option<String>,
}

const REQUEST_SELECT_SQL: &str = r#"
    SELECT r.id, r.slug, r.title, r.description, r.destination_path,
           r.password_hash, r.expires_at, r.max_files, r.uploaded_files_count,
           r.max_file_size_bytes, r.max_total_bytes, r.uploaded_total_bytes,
           r.allowed_extensions, r.is_revoked, r.created_by_user_id,
           u.username AS created_by_username, r.created_at, r.last_upload_at
    FROM file_requests r
    LEFT JOIN users u ON u.id = r.created_by_user_id
"#;

impl TryFrom<FileRequestRow> for FileRequest {
    type Error = DomainError;

    fn try_from(r: FileRequestRow) -> Result<Self, Self::Error> {
        let id = Uuid::parse_str(&r.id)
            .map_err(|e| DomainError::Internal(format!("Invalid file request UUID: {e}")))?;
        let created_at = parse_dt(&r.created_at)?;
        let expires_at = r.expires_at.as_deref().map(parse_dt).transpose()?;
        let last_upload_at = r.last_upload_at.as_deref().map(parse_dt).transpose()?;
        let created_by_user_id = r
            .created_by_user_id
            .as_deref()
            .map(Uuid::parse_str)
            .transpose()
            .map_err(|e| DomainError::Internal(format!("Invalid request owner UUID: {e}")))?;
        let allowed_extensions: Vec<String> = r
            .allowed_extensions
            .as_deref()
            .and_then(|s| serde_json::from_str(s).ok())
            .unwrap_or_default();

        Ok(FileRequest {
            id,
            slug: Slug::from_trusted(r.slug),
            title: r.title,
            description: r.description,
            destination_path: RelativeFilePath::from_trusted(r.destination_path),
            password_hash: r.password_hash,
            expires_at,
            max_files: r.max_files.and_then(|v| u64::try_from(v).ok()),
            uploaded_files_count: u64::try_from(r.uploaded_files_count).unwrap_or(0),
            max_file_size_bytes: r.max_file_size_bytes.and_then(|v| u64::try_from(v).ok()),
            max_total_bytes: r.max_total_bytes.and_then(|v| u64::try_from(v).ok()),
            uploaded_total_bytes: u64::try_from(r.uploaded_total_bytes).unwrap_or(0),
            allowed_extensions,
            is_revoked: r.is_revoked != 0,
            created_by_user_id,
            created_by_username: r.created_by_username,
            created_at,
            last_upload_at,
        })
    }
}

#[derive(Clone)]
pub struct SqliteFileRequestRepository {
    pool: SqlitePool,
}

impl SqliteFileRequestRepository {
    pub fn new(pool: SqlitePool) -> Self {
        Self { pool }
    }
}

#[async_trait]
impl FileRequestRepository for SqliteFileRequestRepository {
    async fn create(&self, req: &FileRequest) -> Result<(), DomainError> {
        let exts_json = if req.allowed_extensions.is_empty() {
            None
        } else {
            Some(
                serde_json::to_string(&req.allowed_extensions)
                    .map_err(|e| DomainError::Internal(format!("JSON error: {e}")))?,
            )
        };

        let res = sqlx::query(
            r#"
            INSERT INTO file_requests (
                id, slug, title, description, destination_path,
                password_hash, expires_at, max_files, uploaded_files_count,
                max_file_size_bytes, max_total_bytes, uploaded_total_bytes,
                allowed_extensions, is_revoked, created_by_user_id, created_at, last_upload_at
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            "#,
        )
        .bind(req.id.to_string())
        .bind(req.slug.as_str())
        .bind(&req.title)
        .bind(req.description.as_deref())
        .bind(req.destination_path.as_str())
        .bind(req.password_hash.as_deref())
        .bind(req.expires_at.map(fmt_dt))
        .bind(req.max_files.and_then(|v| i64::try_from(v).ok()))
        .bind(i64::try_from(req.uploaded_files_count).unwrap_or(0))
        .bind(req.max_file_size_bytes.and_then(|v| i64::try_from(v).ok()))
        .bind(req.max_total_bytes.and_then(|v| i64::try_from(v).ok()))
        .bind(i64::try_from(req.uploaded_total_bytes).unwrap_or(0))
        .bind(exts_json)
        .bind(i64::from(req.is_revoked))
        .bind(req.created_by_user_id.map(|u| u.to_string()))
        .bind(fmt_dt(req.created_at))
        .bind(req.last_upload_at.map(fmt_dt))
        .execute(&self.pool)
        .await;

        match res {
            Ok(_) => Ok(()),
            Err(sqlx::Error::Database(db_err)) if db_err.is_unique_violation() => {
                Err(DomainError::SlugAlreadyExists)
            }
            Err(e) => Err(DomainError::Internal(format!(
                "DB insert file_request error: {e}"
            ))),
        }
    }

    async fn find_by_id(&self, id: Uuid) -> Result<Option<FileRequest>, DomainError> {
        let sql = format!("{REQUEST_SELECT_SQL} WHERE r.id = ?");
        let row = sqlx::query_as::<_, FileRequestRow>(&sql)
            .bind(id.to_string())
            .fetch_optional(&self.pool)
            .await
            .map_err(|e| DomainError::Internal(format!("DB find file_request by id error: {e}")))?;
        row.map(FileRequest::try_from).transpose()
    }

    async fn find_by_slug(&self, slug: &Slug) -> Result<Option<FileRequest>, DomainError> {
        let sql = format!("{REQUEST_SELECT_SQL} WHERE r.slug = ?");
        let row = sqlx::query_as::<_, FileRequestRow>(&sql)
            .bind(slug.as_str())
            .fetch_optional(&self.pool)
            .await
            .map_err(|e| {
                DomainError::Internal(format!("DB find file_request by slug error: {e}"))
            })?;
        row.map(FileRequest::try_from).transpose()
    }

    async fn list(&self, owner_filter: Option<Uuid>) -> Result<Vec<FileRequest>, DomainError> {
        let rows = match owner_filter {
            Some(owner) => {
                let sql = format!(
                    "{REQUEST_SELECT_SQL} WHERE r.created_by_user_id = ? ORDER BY r.created_at DESC"
                );
                sqlx::query_as::<_, FileRequestRow>(&sql)
                    .bind(owner.to_string())
                    .fetch_all(&self.pool)
                    .await
                    .map_err(|e| {
                        DomainError::Internal(format!("DB list file_requests error: {e}"))
                    })?
            }
            None => {
                let sql = format!("{REQUEST_SELECT_SQL} ORDER BY r.created_at DESC");
                sqlx::query_as::<_, FileRequestRow>(&sql)
                    .fetch_all(&self.pool)
                    .await
                    .map_err(|e| {
                        DomainError::Internal(format!("DB list file_requests error: {e}"))
                    })?
            }
        };
        rows.into_iter().map(FileRequest::try_from).collect()
    }

    async fn update(&self, id: Uuid, patch: FileRequestPatch) -> Result<FileRequest, DomainError> {
        let mut tx = self
            .pool
            .begin()
            .await
            .map_err(|e| DomainError::Internal(format!("DB begin tx error: {e}")))?;

        let sql = format!("{REQUEST_SELECT_SQL} WHERE r.id = ?");
        let row = sqlx::query_as::<_, FileRequestRow>(&sql)
            .bind(id.to_string())
            .fetch_optional(&mut *tx)
            .await
            .map_err(|e| DomainError::Internal(format!("DB find file_request for update: {e}")))?
            .ok_or(DomainError::NotFound)?;

        let mut req = FileRequest::try_from(row)?;
        if let Some(title) = patch.title {
            req.title = title;
        }
        if patch.clear_description {
            req.description = None;
        } else if let Some(desc) = patch.description {
            req.description = Some(desc);
        }
        if let Some(revoked) = patch.is_revoked {
            req.is_revoked = revoked;
        }
        if patch.clear_expiration {
            req.expires_at = None;
        } else if let Some(exp) = patch.expires_at {
            req.expires_at = Some(exp);
        }
        if patch.clear_max_files {
            req.max_files = None;
        } else if let Some(max) = patch.max_files {
            req.max_files = Some(max);
        }
        if patch.clear_max_file_size_bytes {
            req.max_file_size_bytes = None;
        } else if let Some(max) = patch.max_file_size_bytes {
            req.max_file_size_bytes = Some(max);
        }
        if patch.clear_max_total_bytes {
            req.max_total_bytes = None;
        } else if let Some(max) = patch.max_total_bytes {
            req.max_total_bytes = Some(max);
        }
        if patch.clear_allowed_extensions {
            req.allowed_extensions.clear();
        } else if let Some(exts) = patch.allowed_extensions {
            req.allowed_extensions = exts;
        }
        if patch.clear_password {
            req.password_hash = None;
        } else if let Some(hash) = patch.new_password_hash {
            req.password_hash = Some(hash);
        }

        let exts_json = if req.allowed_extensions.is_empty() {
            None
        } else {
            Some(
                serde_json::to_string(&req.allowed_extensions)
                    .map_err(|e| DomainError::Internal(format!("JSON error: {e}")))?,
            )
        };

        sqlx::query(
            r#"
            UPDATE file_requests
            SET title = ?, description = ?, is_revoked = ?, expires_at = ?,
                max_files = ?, max_file_size_bytes = ?, max_total_bytes = ?,
                allowed_extensions = ?, password_hash = ?
            WHERE id = ?
            "#,
        )
        .bind(&req.title)
        .bind(req.description.as_deref())
        .bind(i64::from(req.is_revoked))
        .bind(req.expires_at.map(fmt_dt))
        .bind(req.max_files.and_then(|v| i64::try_from(v).ok()))
        .bind(req.max_file_size_bytes.and_then(|v| i64::try_from(v).ok()))
        .bind(req.max_total_bytes.and_then(|v| i64::try_from(v).ok()))
        .bind(exts_json)
        .bind(req.password_hash.as_deref())
        .bind(id.to_string())
        .execute(&mut *tx)
        .await
        .map_err(|e| DomainError::Internal(format!("DB update file_request error: {e}")))?;

        tx.commit()
            .await
            .map_err(|e| DomainError::Internal(format!("DB commit file_request update: {e}")))?;
        Ok(req)
    }

    async fn delete(&self, id: Uuid) -> Result<(), DomainError> {
        let res = sqlx::query("DELETE FROM file_requests WHERE id = ?")
            .bind(id.to_string())
            .execute(&self.pool)
            .await
            .map_err(|e| DomainError::Internal(format!("DB delete file_request error: {e}")))?;
        if res.rows_affected() == 0 {
            return Err(DomainError::NotFound);
        }
        Ok(())
    }

    async fn record_upload_atomic(
        &self,
        id: Uuid,
        size_bytes: u64,
        now: DateTime<Utc>,
    ) -> Result<bool, DomainError> {
        let size_i64 = i64::try_from(size_bytes).unwrap_or(i64::MAX);
        let res = sqlx::query(
            r#"
            UPDATE file_requests
            SET uploaded_files_count = uploaded_files_count + 1,
                uploaded_total_bytes = uploaded_total_bytes + ?,
                last_upload_at = ?
            WHERE id = ?
              AND is_revoked = 0
              AND (max_files IS NULL OR uploaded_files_count < max_files)
              AND (max_total_bytes IS NULL OR uploaded_total_bytes + ? <= max_total_bytes)
            "#,
        )
        .bind(size_i64)
        .bind(fmt_dt(now))
        .bind(id.to_string())
        .bind(size_i64)
        .execute(&self.pool)
        .await
        .map_err(|e| DomainError::Internal(format!("DB atomic record_upload error: {e}")))?;
        Ok(res.rows_affected() > 0)
    }

    async fn rollback_upload_atomic(&self, id: Uuid, size_bytes: u64) -> Result<(), DomainError> {
        let size_i64 = i64::try_from(size_bytes).unwrap_or(0);
        sqlx::query(
            r#"
            UPDATE file_requests
            SET uploaded_files_count = MAX(0, uploaded_files_count - 1),
                uploaded_total_bytes = MAX(0, uploaded_total_bytes - ?)
            WHERE id = ?
            "#,
        )
        .bind(size_i64)
        .bind(id.to_string())
        .execute(&self.pool)
        .await
        .map_err(|e| DomainError::Internal(format!("DB rollback_upload error: {e}")))?;
        Ok(())
    }
}
