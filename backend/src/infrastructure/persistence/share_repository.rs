use super::db::{fmt_dt, parse_dt};
use crate::domain::entities::{CollectionItem, EncryptionMode, ShareKind, ShareLink};
use crate::domain::errors::DomainError;
use crate::domain::ports::{SharePatch, ShareRepository};
use crate::domain::value_objects::{RelativeFilePath, Slug};
use async_trait::async_trait;
use chrono::{DateTime, Utc};
use sqlx::{FromRow, SqlitePool};
use std::collections::{HashMap, HashSet};
use uuid::Uuid;

#[derive(FromRow)]
struct ShareRow {
    id: String,
    slug: String,
    relative_path: String,
    target_name: String,
    is_directory: i64,
    kind: String,
    allow_folder_browse: i64,
    file_size_bytes: Option<i64>,
    mime_type: Option<String>,
    text_content: Option<String>,
    is_markdown: i64,
    is_encrypted: i64,
    encryption_mode: Option<String>,
    encryption_iv: Option<String>,
    encryption_salt: Option<String>,
    password_hash: Option<String>,
    expires_at: Option<String>,
    max_downloads: Option<i64>,
    download_count: i64,
    is_revoked: i64,
    created_at: String,
    last_accessed_at: Option<String>,
    created_by_user_id: Option<String>,
    created_by_username: Option<String>,
}

#[derive(FromRow)]
struct CollectionItemRow {
    share_id: String,
    relative_path: String,
    display_name: String,
    is_directory: i64,
    sort_order: i64,
}

const SHARE_SELECT_SQL: &str = r#"
    SELECT s.id, s.slug, s.relative_path, s.target_name, s.is_directory, s.kind,
           s.allow_folder_browse,
           s.file_size_bytes, s.mime_type, s.text_content, s.is_markdown, s.is_encrypted,
           s.encryption_mode, s.encryption_iv, s.encryption_salt,
           s.password_hash, s.expires_at, s.max_downloads, s.download_count,
           s.is_revoked, s.created_at, s.last_accessed_at,
           s.created_by_user_id, u.username AS created_by_username
    FROM share_links s
    LEFT JOIN users u ON u.id = s.created_by_user_id
"#;

impl TryFrom<ShareRow> for ShareLink {
    type Error = DomainError;

    fn try_from(r: ShareRow) -> Result<Self, Self::Error> {
        let id = Uuid::parse_str(&r.id)
            .map_err(|e| DomainError::Internal(format!("Invalid share UUID: {e}")))?;
        let created_at = parse_dt(&r.created_at)?;
        let expires_at = r.expires_at.as_deref().map(parse_dt).transpose()?;
        let last_accessed_at = r.last_accessed_at.as_deref().map(parse_dt).transpose()?;
        let created_by_user_id = r
            .created_by_user_id
            .as_deref()
            .map(Uuid::parse_str)
            .transpose()
            .map_err(|e| DomainError::Internal(format!("Invalid share owner UUID: {e}")))?;

        let kind = match r.kind.as_str() {
            "uploadedFile" => ShareKind::UploadedFile,
            "text" => ShareKind::Text,
            "collection" => ShareKind::Collection,
            _ => ShareKind::File,
        };

        let encryption_mode = match r.encryption_mode.as_deref() {
            Some("fragmentKey") => Some(EncryptionMode::FragmentKey),
            Some("passphrase") => Some(EncryptionMode::Passphrase),
            _ => None,
        };

        Ok(ShareLink {
            id,
            slug: Slug::from_trusted(r.slug),
            relative_path: RelativeFilePath::from_trusted(r.relative_path),
            target_name: r.target_name,
            is_directory: r.is_directory != 0,
            kind,
            allow_folder_browse: r.allow_folder_browse != 0,
            collection_items: Vec::new(),
            file_size_bytes: r.file_size_bytes.and_then(|v| u64::try_from(v).ok()),
            mime_type: r.mime_type,
            text_content: r.text_content,
            is_markdown: r.is_markdown != 0,
            is_encrypted: r.is_encrypted != 0,
            encryption_mode,
            encryption_iv: r.encryption_iv,
            encryption_salt: r.encryption_salt,
            password_hash: r.password_hash,
            expires_at,
            max_downloads: r.max_downloads.and_then(|v| u64::try_from(v).ok()),
            download_count: u64::try_from(r.download_count).unwrap_or(0),
            is_revoked: r.is_revoked != 0,
            created_at,
            last_accessed_at,
            created_by_user_id,
            created_by_username: r.created_by_username,
        })
    }
}

#[derive(Clone)]
pub struct SqliteShareRepository {
    pool: SqlitePool,
}

impl SqliteShareRepository {
    pub fn new(pool: SqlitePool) -> Self {
        Self { pool }
    }

    async fn load_collection_items_for(&self, share: &mut ShareLink) -> Result<(), DomainError> {
        if share.kind != ShareKind::Collection {
            return Ok(());
        }
        let rows = sqlx::query_as::<_, CollectionItemRow>(
            r#"
            SELECT share_id, relative_path, display_name, is_directory, sort_order
            FROM share_collection_items
            WHERE share_id = ?
            ORDER BY sort_order ASC
            "#,
        )
        .bind(share.id.to_string())
        .fetch_all(&self.pool)
        .await
        .map_err(|e| DomainError::Internal(format!("DB load collection items error: {e}")))?;
        share.collection_items = rows
            .into_iter()
            .map(|r| CollectionItem {
                relative_path: RelativeFilePath::from_trusted(r.relative_path),
                display_name: r.display_name,
                is_directory: r.is_directory != 0,
                sort_order: r.sort_order as i32,
            })
            .collect();
        Ok(())
    }

    async fn attach_collection_items(&self, shares: &mut [ShareLink]) -> Result<(), DomainError> {
        let collection_ids: HashSet<String> = shares
            .iter()
            .filter(|s| s.kind == ShareKind::Collection)
            .map(|s| s.id.to_string())
            .collect();
        if collection_ids.is_empty() {
            return Ok(());
        }
        let rows = sqlx::query_as::<_, CollectionItemRow>(
            r#"
            SELECT share_id, relative_path, display_name, is_directory, sort_order
            FROM share_collection_items
            ORDER BY sort_order ASC
            "#,
        )
        .fetch_all(&self.pool)
        .await
        .map_err(|e| DomainError::Internal(format!("DB load all collection items error: {e}")))?;

        let mut grouped: HashMap<String, Vec<CollectionItem>> = HashMap::new();
        for r in rows {
            if collection_ids.contains(&r.share_id) {
                grouped.entry(r.share_id).or_default().push(CollectionItem {
                    relative_path: RelativeFilePath::from_trusted(r.relative_path),
                    display_name: r.display_name,
                    is_directory: r.is_directory != 0,
                    sort_order: r.sort_order as i32,
                });
            }
        }
        for share in shares.iter_mut() {
            if share.kind == ShareKind::Collection {
                if let Some(items) = grouped.remove(&share.id.to_string()) {
                    share.collection_items = items;
                }
            }
        }
        Ok(())
    }
}

#[async_trait]
impl ShareRepository for SqliteShareRepository {
    async fn create(&self, share: &ShareLink) -> Result<(), DomainError> {
        let kind_str = match share.kind {
            ShareKind::File => "file",
            ShareKind::UploadedFile => "uploadedFile",
            ShareKind::Text => "text",
            ShareKind::Collection => "collection",
        };
        let mode_str = share.encryption_mode.map(|m| match m {
            EncryptionMode::FragmentKey => "fragmentKey",
            EncryptionMode::Passphrase => "passphrase",
        });

        let mut tx = self
            .pool
            .begin()
            .await
            .map_err(|e| DomainError::Internal(format!("DB begin tx error: {e}")))?;

        let res = sqlx::query(
            r#"
            INSERT INTO share_links (
                id, slug, relative_path, target_name, is_directory, kind,
                allow_folder_browse,
                file_size_bytes, mime_type, text_content, is_markdown, is_encrypted,
                encryption_mode, encryption_iv, encryption_salt,
                password_hash, expires_at, max_downloads, download_count,
                is_revoked, created_at, last_accessed_at, created_by_user_id
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            "#,
        )
        .bind(share.id.to_string())
        .bind(share.slug.as_str())
        .bind(share.relative_path.as_str())
        .bind(&share.target_name)
        .bind(i64::from(share.is_directory))
        .bind(kind_str)
        .bind(i64::from(share.allow_folder_browse))
        .bind(share.file_size_bytes.and_then(|v| i64::try_from(v).ok()))
        .bind(share.mime_type.as_deref())
        .bind(share.text_content.as_deref())
        .bind(i64::from(share.is_markdown))
        .bind(i64::from(share.is_encrypted))
        .bind(mode_str)
        .bind(share.encryption_iv.as_deref())
        .bind(share.encryption_salt.as_deref())
        .bind(&share.password_hash)
        .bind(share.expires_at.map(fmt_dt))
        .bind(share.max_downloads.and_then(|v| i64::try_from(v).ok()))
        .bind(i64::try_from(share.download_count).unwrap_or(0))
        .bind(i64::from(share.is_revoked))
        .bind(fmt_dt(share.created_at))
        .bind(share.last_accessed_at.map(fmt_dt))
        .bind(share.created_by_user_id.map(|u| u.to_string()))
        .execute(&mut *tx)
        .await;

        match res {
            Ok(_) => {}
            Err(sqlx::Error::Database(db_err)) if db_err.is_unique_violation() => {
                return Err(DomainError::SlugAlreadyExists);
            }
            Err(e) => return Err(DomainError::Internal(format!("DB insert share error: {e}"))),
        }

        if share.kind == ShareKind::Collection {
            for item in &share.collection_items {
                sqlx::query(
                    r#"
                    INSERT INTO share_collection_items (
                        share_id, relative_path, display_name, is_directory, sort_order
                    ) VALUES (?, ?, ?, ?, ?)
                    "#,
                )
                .bind(share.id.to_string())
                .bind(item.relative_path.as_str())
                .bind(&item.display_name)
                .bind(i64::from(item.is_directory))
                .bind(i64::from(item.sort_order))
                .execute(&mut *tx)
                .await
                .map_err(|e| {
                    DomainError::Internal(format!("DB insert collection item error: {e}"))
                })?;
            }
        }

        tx.commit()
            .await
            .map_err(|e| DomainError::Internal(format!("DB commit create share tx error: {e}")))?;

        Ok(())
    }

    async fn find_by_id(&self, id: Uuid) -> Result<Option<ShareLink>, DomainError> {
        let sql = format!("{SHARE_SELECT_SQL} WHERE s.id = ?");
        let row = sqlx::query_as::<_, ShareRow>(&sql)
            .bind(id.to_string())
            .fetch_optional(&self.pool)
            .await
            .map_err(|e| DomainError::Internal(format!("DB find_by_id error: {e}")))?;

        let mut share = row.map(ShareLink::try_from).transpose()?;
        if let Some(ref mut s) = share {
            self.load_collection_items_for(s).await?;
        }
        Ok(share)
    }

    async fn find_by_slug(&self, slug: &Slug) -> Result<Option<ShareLink>, DomainError> {
        let sql = format!("{SHARE_SELECT_SQL} WHERE s.slug = ?");
        let row = sqlx::query_as::<_, ShareRow>(&sql)
            .bind(slug.as_str())
            .fetch_optional(&self.pool)
            .await
            .map_err(|e| DomainError::Internal(format!("DB find_by_slug error: {e}")))?;

        let mut share = row.map(ShareLink::try_from).transpose()?;
        if let Some(ref mut s) = share {
            self.load_collection_items_for(s).await?;
        }
        Ok(share)
    }

    async fn list(
        &self,
        path_filter: Option<&RelativeFilePath>,
        owner_filter: Option<Uuid>,
        active_only: bool,
        now: DateTime<Utc>,
    ) -> Result<Vec<ShareLink>, DomainError> {
        let rows = match (path_filter, owner_filter) {
            (Some(path), Some(owner)) => {
                let sql = format!(
                    "{SHARE_SELECT_SQL} WHERE s.relative_path = ? AND s.created_by_user_id = ? ORDER BY s.created_at DESC"
                );
                sqlx::query_as::<_, ShareRow>(&sql)
                    .bind(path.as_str())
                    .bind(owner.to_string())
                    .fetch_all(&self.pool)
                    .await
                    .map_err(|e| DomainError::Internal(format!("DB list shares error: {e}")))?
            }
            (Some(path), None) => {
                let sql = format!(
                    "{SHARE_SELECT_SQL} WHERE s.relative_path = ? ORDER BY s.created_at DESC"
                );
                sqlx::query_as::<_, ShareRow>(&sql)
                    .bind(path.as_str())
                    .fetch_all(&self.pool)
                    .await
                    .map_err(|e| DomainError::Internal(format!("DB list shares error: {e}")))?
            }
            (None, Some(owner)) => {
                let sql = format!(
                    "{SHARE_SELECT_SQL} WHERE s.created_by_user_id = ? ORDER BY s.created_at DESC"
                );
                sqlx::query_as::<_, ShareRow>(&sql)
                    .bind(owner.to_string())
                    .fetch_all(&self.pool)
                    .await
                    .map_err(|e| DomainError::Internal(format!("DB list shares error: {e}")))?
            }
            (None, None) => {
                let sql = format!("{SHARE_SELECT_SQL} ORDER BY s.created_at DESC");
                sqlx::query_as::<_, ShareRow>(&sql)
                    .fetch_all(&self.pool)
                    .await
                    .map_err(|e| DomainError::Internal(format!("DB list shares error: {e}")))?
            }
        };

        let mut shares = Vec::with_capacity(rows.len());
        for row in rows {
            let share = ShareLink::try_from(row)?;
            if !active_only || share.is_active(now) {
                shares.push(share);
            }
        }
        self.attach_collection_items(&mut shares).await?;
        Ok(shares)
    }

    async fn count_active_by_paths(
        &self,
        paths: &[String],
        owner_filter: Option<Uuid>,
        now: DateTime<Utc>,
    ) -> Result<HashMap<String, u64>, DomainError> {
        if paths.is_empty() {
            return Ok(HashMap::new());
        }
        let target_set: HashSet<&str> = paths.iter().map(String::as_str).collect();
        let rows = match owner_filter {
            Some(owner) => {
                let sql = format!(
                    "{SHARE_SELECT_SQL} WHERE s.is_revoked = 0 AND s.created_by_user_id = ?"
                );
                sqlx::query_as::<_, ShareRow>(&sql)
                    .bind(owner.to_string())
                    .fetch_all(&self.pool)
                    .await
                    .map_err(|e| {
                        DomainError::Internal(format!("DB count_active_by_paths error: {e}"))
                    })?
            }
            None => {
                let sql = format!("{SHARE_SELECT_SQL} WHERE s.is_revoked = 0");
                sqlx::query_as::<_, ShareRow>(&sql)
                    .fetch_all(&self.pool)
                    .await
                    .map_err(|e| {
                        DomainError::Internal(format!("DB count_active_by_paths error: {e}"))
                    })?
            }
        };

        let mut map = HashMap::new();
        for row in rows {
            if !target_set.contains(row.relative_path.as_str()) {
                continue;
            }
            let share = ShareLink::try_from(row)?;
            if share.is_active(now) {
                *map.entry(share.relative_path.as_str().to_string())
                    .or_insert(0) += 1;
            }
        }
        Ok(map)
    }

    async fn count_affected_active(
        &self,
        paths: &[RelativeFilePath],
        now: DateTime<Utc>,
    ) -> Result<u64, DomainError> {
        if paths.is_empty() {
            return Ok(0);
        }
        let sql = format!("{SHARE_SELECT_SQL} WHERE s.is_revoked = 0");
        let rows = sqlx::query_as::<_, ShareRow>(&sql)
            .fetch_all(&self.pool)
            .await
            .map_err(|e| DomainError::Internal(format!("DB count_affected_active error: {e}")))?;

        let mut count = 0u64;
        for row in rows {
            let share = ShareLink::try_from(row)?;
            if share.is_active(now)
                && paths
                    .iter()
                    .any(|p| share.relative_path.is_same_or_descendant_of(p))
            {
                count += 1;
            }
        }
        Ok(count)
    }

    async fn revoke_by_paths(&self, paths: &[RelativeFilePath]) -> Result<u64, DomainError> {
        if paths.is_empty() {
            return Ok(0);
        }

        let mut tx = self
            .pool
            .begin_with("BEGIN IMMEDIATE")
            .await
            .map_err(|e| DomainError::Internal(format!("DB begin tx error: {e}")))?;

        let rows: Vec<(String, String, String)> =
            sqlx::query_as("SELECT id, relative_path, kind FROM share_links WHERE is_revoked = 0")
                .fetch_all(&mut *tx)
                .await
                .map_err(|e| {
                    DomainError::Internal(format!("DB select shares to revoke error: {e}"))
                })?;

        let mut revoked = 0u64;
        for (id_str, rel_str, kind_str) in rows {
            if kind_str == "collection" {
                let items: Vec<(String,)> = sqlx::query_as(
                    "SELECT relative_path FROM share_collection_items WHERE share_id = ?",
                )
                .bind(&id_str)
                .fetch_all(&mut *tx)
                .await
                .map_err(|e| {
                    DomainError::Internal(format!("DB select collection items error: {e}"))
                })?;
                let mut remaining = items.len();
                for (item_rel_str,) in items {
                    let item_rel = RelativeFilePath::from_trusted(&item_rel_str);
                    if paths.iter().any(|p| item_rel.is_same_or_descendant_of(p)) {
                        sqlx::query(
                            "DELETE FROM share_collection_items WHERE share_id = ? AND relative_path = ?",
                        )
                        .bind(&id_str)
                        .bind(&item_rel_str)
                        .execute(&mut *tx)
                        .await
                        .map_err(|e| {
                            DomainError::Internal(format!("DB delete collection item error: {e}"))
                        })?;
                        remaining = remaining.saturating_sub(1);
                    }
                }
                if remaining == 0 {
                    sqlx::query("UPDATE share_links SET is_revoked = 1 WHERE id = ?")
                        .bind(&id_str)
                        .execute(&mut *tx)
                        .await
                        .map_err(|e| {
                            DomainError::Internal(format!("DB revoke collection error: {e}"))
                        })?;
                    revoked += 1;
                }
                continue;
            }
            let rel = RelativeFilePath::from_trusted(rel_str);
            if paths.iter().any(|p| rel.is_same_or_descendant_of(p)) {
                sqlx::query("UPDATE share_links SET is_revoked = 1 WHERE id = ?")
                    .bind(&id_str)
                    .execute(&mut *tx)
                    .await
                    .map_err(|e| DomainError::Internal(format!("DB revoke share error: {e}")))?;
                revoked += 1;
            }
        }

        tx.commit()
            .await
            .map_err(|e| DomainError::Internal(format!("DB commit revoke tx error: {e}")))?;

        Ok(revoked)
    }

    async fn remap_paths(
        &self,
        mappings: &[(RelativeFilePath, RelativeFilePath)],
    ) -> Result<u64, DomainError> {
        if mappings.is_empty() {
            return Ok(0);
        }

        let mut tx = self
            .pool
            .begin_with("BEGIN IMMEDIATE")
            .await
            .map_err(|e| DomainError::Internal(format!("DB begin tx error: {e}")))?;

        let rows: Vec<(String, String, String)> =
            sqlx::query_as("SELECT id, relative_path, kind FROM share_links WHERE is_revoked = 0")
                .fetch_all(&mut *tx)
                .await
                .map_err(|e| {
                    DomainError::Internal(format!("DB select shares to remap error: {e}"))
                })?;

        let mut updated = 0u64;
        for (id_str, rel_str, kind_str) in rows {
            if kind_str == "collection" {
                let items: Vec<(String,)> = sqlx::query_as(
                    "SELECT relative_path FROM share_collection_items WHERE share_id = ?",
                )
                .bind(&id_str)
                .fetch_all(&mut *tx)
                .await
                .map_err(|e| {
                    DomainError::Internal(format!("DB select collection items to remap: {e}"))
                })?;
                let mut touched = false;
                for (item_rel_str,) in items {
                    let item_rel = RelativeFilePath::from_trusted(&item_rel_str);
                    for (old_prefix, new_prefix) in mappings {
                        if let Some(new_rel) = item_rel.replace_prefix(old_prefix, new_prefix) {
                            let new_display = if item_rel == *old_prefix {
                                new_rel.file_name().map(ToString::to_string)
                            } else {
                                None
                            };
                            if let Some(dn) = new_display {
                                sqlx::query(
                                    "UPDATE share_collection_items SET relative_path = ?, display_name = ? WHERE share_id = ? AND relative_path = ?",
                                )
                                .bind(new_rel.as_str())
                                .bind(dn)
                                .bind(&id_str)
                                .bind(&item_rel_str)
                                .execute(&mut *tx)
                                .await
                                .map_err(|e| {
                                    DomainError::Internal(format!("DB remap collection item: {e}"))
                                })?;
                            } else {
                                sqlx::query(
                                    "UPDATE share_collection_items SET relative_path = ? WHERE share_id = ? AND relative_path = ?",
                                )
                                .bind(new_rel.as_str())
                                .bind(&id_str)
                                .bind(&item_rel_str)
                                .execute(&mut *tx)
                                .await
                                .map_err(|e| {
                                    DomainError::Internal(format!("DB remap collection item: {e}"))
                                })?;
                            }
                            touched = true;
                            break;
                        }
                    }
                }
                if touched {
                    updated += 1;
                }
                continue;
            }
            let mut rel = RelativeFilePath::from_trusted(rel_str);
            let mut matched = false;
            for (old_prefix, new_prefix) in mappings {
                if let Some(new_rel) = rel.replace_prefix(old_prefix, new_prefix) {
                    let new_target_name = if rel == *old_prefix {
                        new_rel.file_name().map(ToString::to_string)
                    } else {
                        None
                    };
                    rel = new_rel;
                    matched = true;
                    if let Some(tn) = new_target_name {
                        sqlx::query("UPDATE share_links SET relative_path = ?, target_name = ? WHERE id = ?")
                            .bind(rel.as_str())
                            .bind(tn)
                            .bind(&id_str)
                            .execute(&mut *tx)
                            .await
                            .map_err(|e| DomainError::Internal(format!("DB remap share error: {e}")))?;
                    } else {
                        sqlx::query("UPDATE share_links SET relative_path = ? WHERE id = ?")
                            .bind(rel.as_str())
                            .bind(&id_str)
                            .execute(&mut *tx)
                            .await
                            .map_err(|e| {
                                DomainError::Internal(format!("DB remap share error: {e}"))
                            })?;
                    }
                    updated += 1;
                    break;
                }
            }
            if !matched {
                let _ = &matched;
            }
        }

        tx.commit()
            .await
            .map_err(|e| DomainError::Internal(format!("DB commit remap tx error: {e}")))?;

        Ok(updated)
    }

    async fn assign_orphans_to_user(&self, user_id: Uuid) -> Result<u64, DomainError> {
        let res = sqlx::query(
            "UPDATE share_links SET created_by_user_id = ? WHERE created_by_user_id IS NULL",
        )
        .bind(user_id.to_string())
        .execute(&self.pool)
        .await
        .map_err(|e| DomainError::Internal(format!("DB assign orphan shares error: {e}")))?;
        Ok(res.rows_affected())
    }

    async fn delete_by_user(&self, user_id: Uuid) -> Result<u64, DomainError> {
        let res = sqlx::query("DELETE FROM share_links WHERE created_by_user_id = ?")
            .bind(user_id.to_string())
            .execute(&self.pool)
            .await
            .map_err(|e| DomainError::Internal(format!("DB delete user shares error: {e}")))?;
        Ok(res.rows_affected())
    }

    async fn update(&self, id: Uuid, patch: SharePatch) -> Result<ShareLink, DomainError> {
        let mut tx = self
            .pool
            .begin_with("BEGIN IMMEDIATE")
            .await
            .map_err(|e| DomainError::Internal(format!("DB begin tx error: {e}")))?;

        let sql = format!("{SHARE_SELECT_SQL} WHERE s.id = ?");
        let row = sqlx::query_as::<_, ShareRow>(&sql)
            .bind(id.to_string())
            .fetch_optional(&mut *tx)
            .await
            .map_err(|e| DomainError::Internal(format!("DB find for update error: {e}")))?
            .ok_or(DomainError::NotFound)?;

        let mut share = ShareLink::try_from(row)?;

        if let Some(revoked) = patch.is_revoked {
            share.is_revoked = revoked;
        }
        if patch.clear_expiration {
            share.expires_at = None;
        } else if let Some(exp) = patch.expires_at {
            share.expires_at = Some(exp);
        }
        if patch.clear_max_downloads {
            share.max_downloads = None;
        } else if let Some(max) = patch.max_downloads {
            share.max_downloads = Some(max);
        }
        if patch.clear_password {
            share.password_hash = None;
        } else if let Some(hash) = patch.new_password_hash {
            share.password_hash = Some(hash);
        }
        if let Some(allow_browse) = patch.allow_folder_browse {
            share.allow_folder_browse = allow_browse;
        }

        sqlx::query(
            r#"
            UPDATE share_links
            SET is_revoked = ?, expires_at = ?, max_downloads = ?, password_hash = ?, allow_folder_browse = ?
            WHERE id = ?
            "#,
        )
        .bind(i64::from(share.is_revoked))
        .bind(share.expires_at.map(fmt_dt))
        .bind(share.max_downloads.and_then(|v| i64::try_from(v).ok()))
        .bind(&share.password_hash)
        .bind(i64::from(share.allow_folder_browse))
        .bind(id.to_string())
        .execute(&mut *tx)
        .await
        .map_err(|e| DomainError::Internal(format!("DB update share error: {e}")))?;

        tx.commit()
            .await
            .map_err(|e| DomainError::Internal(format!("DB commit update tx error: {e}")))?;

        self.load_collection_items_for(&mut share).await?;
        Ok(share)
    }

    async fn delete(&self, id: Uuid) -> Result<(), DomainError> {
        let res = sqlx::query("DELETE FROM share_links WHERE id = ?")
            .bind(id.to_string())
            .execute(&self.pool)
            .await
            .map_err(|e| DomainError::Internal(format!("DB delete share error: {e}")))?;

        if res.rows_affected() == 0 {
            return Err(DomainError::NotFound);
        }
        Ok(())
    }

    async fn increment_download_atomic(
        &self,
        id: Uuid,
        now: DateTime<Utc>,
    ) -> Result<bool, DomainError> {
        let mut tx = self
            .pool
            .begin_with("BEGIN IMMEDIATE")
            .await
            .map_err(|e| DomainError::Internal(format!("DB begin tx error: {e}")))?;

        let sql = format!("{SHARE_SELECT_SQL} WHERE s.id = ?");
        let row = sqlx::query_as::<_, ShareRow>(&sql)
            .bind(id.to_string())
            .fetch_optional(&mut *tx)
            .await
            .map_err(|e| DomainError::Internal(format!("DB find for increment error: {e}")))?;

        let Some(row) = row else {
            return Ok(false);
        };
        let share = ShareLink::try_from(row)?;
        if !share.is_active(now) {
            return Ok(false);
        }

        let res = sqlx::query(
            r#"
            UPDATE share_links
            SET download_count = download_count + 1, last_accessed_at = ?
            WHERE id = ? AND is_revoked = 0 AND (max_downloads IS NULL OR download_count < max_downloads)
            "#,
        )
        .bind(fmt_dt(now))
        .bind(id.to_string())
        .execute(&mut *tx)
        .await
        .map_err(|e| DomainError::Internal(format!("DB increment download error: {e}")))?;

        let success = res.rows_affected() > 0;
        tx.commit()
            .await
            .map_err(|e| DomainError::Internal(format!("DB commit increment tx error: {e}")))?;

        Ok(success)
    }
}
